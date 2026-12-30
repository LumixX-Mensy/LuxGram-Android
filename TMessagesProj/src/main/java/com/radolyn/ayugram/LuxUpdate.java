/*
 * LuxGram. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.os.Build;
import android.text.TextUtils;

import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.BuildConfig;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.SharedConfig;
import org.telegram.ui.LaunchActivity;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;

/**
 * New versions of LuxGram. What the newest one is stands in one small file next to the APK.
 * It is read at most twice a day and only while the app is on the screen. Nothing about the user is sent.
 */
public final class LuxUpdate {

    private static final String LIST = "update.json";
    private static final int LIST_LIMIT = 64 * 1024;
    private static final long PERIOD = 12 * 60 * 60 * 1000L;
    private static final long RETRY = 60 * 60 * 1000L;
    private static final long REMIND = 3 * 24 * 60 * 60 * 1000L;
    /** an answer that fresh is not asked for again when a button is pressed */
    private static final long FRESH = 60 * 1000L;
    private static final int TIMEOUT = 20_000;
    private static final int TRIES = 4;

    /** How a check ended. */
    public interface Answer {
        void run(boolean known);
    }

    /** What has changed since the installed version, instead of the whole APK. */
    private static final class Patch {

        final String file, sha256;
        final long size;

        private Patch(JSONObject json) {
            file = json.optString("file");
            sha256 = json.optString("sha256").toLowerCase(Locale.US);
            size = json.optLong("size");
        }

        /** @return null when there is none for this very APK */
        static Patch find(JSONObject json, long whole) {
            final org.json.JSONArray all = json.optJSONArray("patches");
            for (int i = 0; all != null && i < all.length(); i++) {
                final JSONObject one = all.optJSONObject(i);
                if (one == null || one.optInt("from") != BuildConfig.LUXGRAM_BUILD || one.optLong("from_size") != LuxPatch.installed().length()) {
                    continue;
                }
                final Patch patch = new Patch(one);
                if (patch.size > 0 && patch.size < whole && patch.file.matches("[A-Za-z0-9._-]{1,80}\\.patch") && patch.sha256.matches("[0-9a-f]{64}")) {
                    return patch;
                }
            }
            return null;
        }
    }

    public static final class Version {

        public final int build;
        public final String name;
        final String file, sha256, news;
        final long size;
        final Patch patch;

        private Version(JSONObject json) throws Exception {
            build = json.getInt("build");
            name = json.getString("version");
            file = json.getString("file");
            sha256 = json.getString("sha256").toLowerCase(Locale.US);
            size = json.getLong("size");
            patch = Patch.find(json, size);
            final String english = json.optString("news_en"), russian = json.optString("news");
            final String missed = missed(json);
            news = missed != null ? missed : LuxFragment.t(TextUtils.isEmpty(english) ? russian : english, russian).trim();
            // only a file of the same folder: the list cannot send anybody to another site
            if (build <= 0 || size <= 0 || !file.matches("[A-Za-z0-9._-]{1,80}\\.apk") || !sha256.matches("[0-9a-f]{64}")) {
                throw new IOException("a wrong list of versions");
            }
        }

        /** What is new in this version and in all others that came after the installed one. */
        private static String missed(JSONObject json) {
            final org.json.JSONArray history = json.optJSONArray("history");
            if (history == null) {
                return null;
            }
            final String latest = json.optString("latest").trim();
            final StringBuilder older = new StringBuilder();
            for (int i = 0; i < history.length(); i++) {
                final JSONObject one = history.optJSONObject(i);
                if (one != null && one.optInt("build") > BuildConfig.LUXGRAM_BUILD) {
                    older.append("\n\n").append(heading(one.optInt("build"))).append(one.optString("news").trim());
                }
            }
            if (older.length() == 0) {
                return latest;
            }
            return ((latest.isEmpty() ? "" : heading(json.optInt("build")) + latest) + older).trim();
        }

        private static String heading(int build) {
            return LuxFragment.t("Build ", "Сборка ") + build + ":\n";
        }

        public String title() {
            return name + " (" + build + ")";
        }

        /** how much has to be downloaded */
        public String size() {
            return AndroidUtilities.formatFileSize(patch != null ? patch.size : size);
        }
    }

    private static final SharedPreferences preferences =
            ApplicationLoader.applicationContext.getSharedPreferences("luxupdate", Context.MODE_PRIVATE);

    // everything below belongs to the main thread
    private static Version found = load();
    private static boolean checking;
    private static final java.util.ArrayList<Answer> waiting = new java.util.ArrayList<>();
    private static long lastTry, lastAnswer;
    private static Download download;

    private LuxUpdate() {}

    /** Who builds LuxGram with another key gives no address, because such an app cannot be updated with our APK. */
    public static boolean isAvailable() {
        return !TextUtils.isEmpty(BuildConfig.LUXGRAM_UPDATES);
    }

    /** @return the version that can be installed, or null when this one is the newest */
    public static Version get() {
        return found;
    }

    public static boolean isChecking() {
        return checking;
    }

    public static long checkedAt() {
        return preferences.getLong("checkedAt", 0);
    }

    /** When the newest published version came out, in words. */
    public static String released() {
        // the lists of build 61 and older ones have no date
        final long at = Math.max(preferences.getLong("releasedAt", 0), 1798305014L);
        return LuxFragment.t("Last update came out: ", "Последнее обновление вышло: ") + org.telegram.messenger.LocaleController.formatDateTime(at, true);
    }

    private static Version load() {
        final String list = preferences.getString("list", null);
        if (list == null) {
            return null;
        }
        try {
            final JSONObject json = new JSONObject(list);
            final Version version = new Version(json);
            if (isNewer(json)) {
                return version;
            }
            // it is installed now
            delete(new File(folder(), version.file));
        } catch (Exception e) {
            FileLog.e(e);
        }
        preferences.edit().remove("list").apply();
        return null;
    }

    private static boolean isNewer(JSONObject json) {
        return json.optInt("build") > BuildConfig.LUXGRAM_BUILD && json.optInt("min_sdk") <= Build.VERSION.SDK_INT;
    }

    // ---- looking for a new version

    /** The app has come to the screen. */
    public static void onOpen(Activity activity) {
        if (!isAvailable()) {
            return;
        }
        final long now = System.currentTimeMillis();
        final boolean time = AyuConfig.checkUpdates && Math.abs(now - checkedAt()) > PERIOD && Math.abs(now - lastTry) > RETRY;
        if (!time && found == null) {
            return;
        }
        // the first seconds belong to the chats
        AndroidUtilities.runOnUIThread(() -> {
            if (time) {
                check(known -> offer(activity));
            } else {
                offer(activity);
            }
        }, 3000);
    }

    private static void offer(Activity activity) {
        final Version version = found;
        if (version == null || !AyuConfig.checkUpdates || isDownloading() || ApplicationLoader.mainInterfacePaused || activity.isFinishing()
                || SharedConfig.appLocked || SharedConfig.isWaitingForPasscodeEnter
                || !(activity instanceof LaunchActivity) || ((LaunchActivity) activity).getMainFragmentsStackSize() != 1) {
            return;
        }
        final long now = System.currentTimeMillis();
        if (preferences.getInt("shownBuild", 0) == version.build && Math.abs(now - preferences.getLong("shownAt", 0)) < REMIND) {
            return;
        }
        preferences.edit().putInt("shownBuild", version.build).putLong("shownAt", now).apply();
        show(activity);
    }

    /**
     * What was found some hours ago may be not the newest any more, and nobody wants to update twice in a row. So every
     * button asks GitHub first; without an answer it goes on with what is known.
     */
    private static void fresh(Runnable then) {
        if (Math.abs(System.currentTimeMillis() - lastAnswer) < FRESH) {
            then.run();
        } else {
            check(known -> then.run());
        }
    }

    private static boolean isGone(Activity activity) {
        return activity == null || activity.isFinishing() || activity.isDestroyed() || ApplicationLoader.mainInterfacePaused;
    }

    public static void show(Activity activity) {
        fresh(() -> {
            if (found == null || isDownloading() || isGone(activity)) {
                return;
            }
            try {
                new LuxUpdateSheet(activity, found).show();
            } catch (Exception e) {
                FileLog.e(e);
            }
        });
    }

    public static void check(Answer answer) {
        if (!isAvailable()) {
            return;
        }
        if (answer != null) {
            waiting.add(answer);
        }
        if (checking) {
            return;
        }
        checking = true;
        lastTry = System.currentTimeMillis();
        if (found != null) {
            NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.appUpdateAvailable);
        }
        new Thread(() -> {
            JSONObject list = null;
            Version version = null;
            try {
                list = new JSONObject(readList());
                version = new Version(list);
            } catch (Exception e) {
                FileLog.e(e);
            }
            final JSONObject json = list;
            final Version newest = version;
            AndroidUtilities.runOnUIThread(() -> {
                checking = false;
                if (newest != null) {
                    lastAnswer = System.currentTimeMillis();
                    set(newest, json);
                } else if (found != null) {
                    NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.appUpdateAvailable);
                }
                final Answer[] answers = waiting.toArray(new Answer[0]);
                waiting.clear();
                for (Answer one : answers) {
                    one.run(newest != null);
                }
            });
        }, "luxUpdateCheck").start();
    }

    private static void set(Version newest, JSONObject json) {
        final boolean newer = isNewer(json);
        final SharedPreferences.Editor editor = preferences.edit().putLong("checkedAt", System.currentTimeMillis());
        if (json.optLong("date") > 0) {
            editor.putLong("releasedAt", json.optLong("date"));
        }
        if (newer) {
            editor.putString("list", json.toString());
        } else {
            editor.remove("list");
        }
        editor.apply();
        if (found != null && !(newer && found.file.equals(newest.file) && found.sha256.equals(newest.sha256))) {
            cancel();
            delete(new File(folder(), found.file));
            delete(part(found));
            delete(patchFile(found));
        }
        found = newer ? newest : null;
        NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.appUpdateAvailable);
    }

    private static HttpURLConnection open(String name, long from) throws IOException {
        final HttpURLConnection connection = (HttpURLConnection) new URL(BuildConfig.LUXGRAM_UPDATES + name).openConnection();
        connection.setConnectTimeout(TIMEOUT);
        connection.setReadTimeout(TIMEOUT);
        connection.setUseCaches(false);
        connection.setRequestProperty("User-Agent", "LuxGram");
        connection.setRequestProperty("Accept-Encoding", "identity");
        if (from > 0) {
            connection.setRequestProperty("Range", "bytes=" + from + "-");
        }
        return connection;
    }

    private static String readList() throws IOException {
        final HttpURLConnection connection = open(LIST, 0);
        try (InputStream stream = connection.getInputStream()) {
            final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            final byte[] buffer = new byte[8192];
            int read;
            while ((read = stream.read(buffer)) > 0) {
                bytes.write(buffer, 0, read);
                if (bytes.size() > LIST_LIMIT) {
                    throw new IOException("the list of versions is too big");
                }
            }
            return new String(bytes.toByteArray(), StandardCharsets.UTF_8);
        } finally {
            connection.disconnect();
        }
    }

    // ---- getting it

    private static File folder() {
        return FileLoader.getDirectory(FileLoader.MEDIA_DIR_CACHE);
    }

    private static File part(Version version) {
        return new File(folder(), version.file + "." + version.sha256.substring(0, 8) + ".part");
    }

    private static File patchFile(Version version) {
        return new File(folder(), version.file + "." + version.sha256.substring(0, 8) + ".patch");
    }

    private static void delete(File file) {
        if (file.exists() && !file.delete()) {
            FileLog.e("cannot delete " + file.getName());
        }
    }

    /** @return the APK that is ready to be installed */
    public static File file() {
        if (found == null) {
            return null;
        }
        final File file = new File(folder(), found.file);
        return file.length() == found.size ? file : null;
    }

    public static boolean isDownloading() {
        return download != null;
    }

    public static float progress() {
        final Download now = download;
        return now == null || now.whole == 0 ? 0 : Math.min(1f, (float) now.ready / now.whole);
    }

    /** Gets the APK and hands it to Android, which asks the user once more. What was already received is not received again. */
    public static void start(Activity activity) {
        fresh(() -> begin(activity));
    }

    private static void begin(Activity activity) {
        if (found == null || download != null) {
            return;
        }
        if (file() != null) {
            open(activity);
            return;
        }
        download = new Download(found);
        download.start();
        NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.appUpdateLoading);
    }

    public static void cancel() {
        if (download != null) {
            download.cancelled = true;
            download = null;
            NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.appUpdateAvailable);
        }
    }

    /** When a newer one has come out since it was downloaded, that one is downloaded and installed instead. */
    public static void install(Activity activity) {
        start(activity);
    }

    private static void open(Activity activity) {
        final File file = file();
        if (file == null || isGone(activity)) {
            return;
        }
        LuxInstall.start(activity, file, () -> {
            try {
                AndroidUtilities.openForView(file, file.getName(), "application/vnd.android.package-archive", activity, null, false);
            } catch (Exception e) {
                FileLog.e(e);
            }
        });
    }

    private static final class Download extends Thread {

        final Version version;
        final File part, file;
        volatile boolean cancelled;
        volatile long ready, whole;
        private int shown = -1;

        Download(Version version) {
            super("luxUpdateDownload");
            this.version = version;
            part = part(version);
            file = new File(folder(), version.file);
            final boolean small = version.patch != null && part.length() == 0;
            ready = small ? patchFile(version).length() : part.length();
            whole = small ? version.patch.size : version.size;
        }

        /** The new APK out of the installed one. When anything at all goes wrong with it, the whole APK is downloaded as before. */
        private void change() {
            final File patch = patchFile(version);
            // it cannot be stopped halfway, so what a cancelled download makes must not get into the file of the next one
            final File made = new File(patch.getPath() + "." + getId());
            try {
                if (get(version.patch.file, patch, version.patch.size) && version.patch.sha256.equals(sha256(patch))
                        && LuxPatch.apply(patch, made) && made.length() == version.size && version.sha256.equals(sha256(made))
                        && !cancelled && made.renameTo(part)) {
                    delete(patch);
                    return;
                }
                FileLog.e("the small update did not work, the whole one is taken");
            } catch (Throwable e) {
                FileLog.e(e);
            }
            delete(made);
            if (!cancelled) {
                delete(patch);
            }
        }

        private boolean get(String name, File to, long size) {
            for (int i = 0; i < TRIES && !cancelled; i++) {
                try {
                    if (i > 0) {
                        Thread.sleep(2000L * i);
                    }
                    receive(name, to, size);
                    if (to.length() == size) {
                        return true;
                    }
                } catch (Exception e) {
                    FileLog.e(e);
                }
            }
            return false;
        }

        @Override
        public void run() {
            String problem = LuxFragment.t("The new version could not be downloaded. Try again a bit later.", "Не получилось скачать обновление. Попробуй чуть позже.");
            if (version.patch != null && part.length() == 0) {
                change();
                if (part.length() == 0) {
                    whole = version.size;
                    ready = 0;
                }
            }
            boolean done = !cancelled && get(version.file, part, version.size);
            if (done && !cancelled) {
                done = false;
                try {
                    if (!version.sha256.equals(sha256(part))) {
                        problem = LuxFragment.t("The file arrived damaged. Try again.", "Файл пришёл повреждённым. Попробуй ещё раз.");
                    } else if (!isOurs(part)) {
                        problem = LuxFragment.t("This file was not made by the author of LuxGram, so it will not be installed.",
                                "Этот файл подписан не автором LuxGram, поэтому он не будет установлен.");
                    } else {
                        delete(file);
                        done = part.renameTo(file);
                    }
                } catch (Exception e) {
                    FileLog.e(e);
                }
                if (!done) {
                    delete(part);
                }
            }
            final boolean ok = done;
            final String text = problem;
            AndroidUtilities.runOnUIThread(() -> {
                if (cancelled || download != this) {
                    return;
                }
                download = null;
                NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.appUpdateAvailable);
                final LaunchActivity activity = LaunchActivity.instance;
                if (activity == null || ApplicationLoader.mainInterfacePaused) {
                    return; // the bar below the chats stays and says that it can be installed
                }
                if (ok) {
                    install(activity);
                    return;
                }
                // the file goes away when the next version is published
                check(known -> {
                    if (found != null && !found.sha256.equals(version.sha256)) {
                        begin(LaunchActivity.instance);
                    } else {
                        LuxUpdateSheet.say(text);
                    }
                });
            });
        }

        private void receive(String name, File to, long size) throws IOException {
            long from = to.length();
            if (from > size) {
                delete(to);
                from = 0;
            } else if (from == size) {
                return;
            }
            final HttpURLConnection connection = open(name, from);
            try {
                final int code = connection.getResponseCode();
                final boolean more = code == HttpURLConnection.HTTP_PARTIAL;
                if (!more && code != HttpURLConnection.HTTP_OK) {
                    throw new IOException("answer " + code);
                }
                ready = more ? from : 0;
                try (InputStream stream = connection.getInputStream(); FileOutputStream output = new FileOutputStream(to, more)) {
                    final byte[] buffer = new byte[64 * 1024];
                    int read;
                    while (!cancelled && (read = stream.read(buffer)) > 0) {
                        output.write(buffer, 0, read);
                        ready += read;
                        if (ready > size) {
                            throw new IOException("the file is longer than it should be");
                        }
                        final int percent = (int) (ready * 100 / size);
                        if (percent != shown) {
                            shown = percent;
                            AndroidUtilities.runOnUIThread(() -> {
                                if (download == this) {
                                    NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.appUpdateLoading);
                                }
                            });
                        }
                    }
                }
            } finally {
                connection.disconnect();
            }
        }
    }

    private static String sha256(File file) throws Exception {
        final MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (InputStream stream = new FileInputStream(file)) {
            final byte[] buffer = new byte[64 * 1024];
            int read;
            while ((read = stream.read(buffer)) > 0) {
                digest.update(buffer, 0, read);
            }
        }
        final StringBuilder text = new StringBuilder();
        for (byte b : digest.digest()) {
            text.append(String.format(Locale.US, "%02x", b));
        }
        return text.toString();
    }

    /** Android would refuse an APK with another signature anyway, but without saying why. */
    @SuppressWarnings("deprecation")
    private static boolean isOurs(File apk) throws Exception {
        final PackageManager manager = ApplicationLoader.applicationContext.getPackageManager();
        final String name = ApplicationLoader.applicationContext.getPackageName();
        final PackageInfo own = manager.getPackageInfo(name, PackageManager.GET_SIGNATURES);
        final PackageInfo other = manager.getPackageArchiveInfo(apk.getPath(), PackageManager.GET_SIGNATURES);
        if (other == null || !name.equals(other.packageName)) {
            return false;
        }
        final Signature[] mine = own.signatures, theirs = other.signatures;
        return mine == null || theirs == null || new HashSet<>(Arrays.asList(mine)).equals(new HashSet<>(Arrays.asList(theirs)));
    }
}
