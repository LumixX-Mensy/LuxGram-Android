/*
 * LuxGram. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.utils.settings.SettingsPreferences;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** The settings of LuxGram in a file of the user's choice. Accounts, chats and keys are never in it. */
public final class LuxBackup {

    private static final int MAXIMUM_SIZE = 1024 * 1024;
    private static final String FORMAT = "luxgram-settings";
    /** A file in a chat is recognised by it. */
    static final String NAME = "LuxGram-settings";
    private static final String FILTERS = "regexFilters";
    private static final List<String> SWITCHES = Arrays.asList(
            "sendReadPackets", "sendOnlinePackets", "sendUploadProgress", "sendReadStories", "markReadAfterSend",
            "saveDeletedMessages", "saveMessagesHistory", "disableAds", "regexFiltersEnabled", "regexFiltersInChats",
            "regexFiltersCaseInsensitive", "sendOriginalQuality", "removeMetadata", "checkUpdates", "channelTab",
            "lux_round_stabilization", "lux_round_square", "lux_round_info", "lux_round_exposure", "lux_round_zoom", "lux_round_smooth_zoom", "lux_round_two_cameras", "round_video_composition");
    private static final List<String> NAMES = Arrays.asList(
            "lux_round_output_resolution", "lux_round_camera_resolution", "lux_round_frame_rate", "round_video_last_camera");

    private LuxBackup() {}

    private static SharedPreferences own() {
        return ApplicationLoader.applicationContext.getSharedPreferences("ayuconfig", Context.MODE_PRIVATE);
    }

    /** What was measured on this phone is not a setting. */
    private static boolean isOwn(String key) {
        return !key.startsWith("roundSideLimit") && !key.startsWith("roundSizeLimit");
    }

    private static boolean isRound(String key) {
        return key.startsWith("lux_") || key.startsWith("round_video_");
    }

    private static JSONObject collect(SharedPreferences preferences, boolean round) throws Exception {
        final JSONObject result = new JSONObject();
        for (Map.Entry<String, ?> entry : preferences.getAll().entrySet()) {
            final Object value = entry.getValue();
            if ((round ? isRound(entry.getKey()) : isOwn(entry.getKey()))
                    && (value instanceof Boolean || value instanceof Integer || value instanceof String)) {
                result.put(entry.getKey(), value);
            }
        }
        return result;
    }

    /** With a password it takes a noticeable moment, so not on the main thread. */
    public static boolean save(Uri uri, String password) {
        try (OutputStream stream = ApplicationLoader.applicationContext.getContentResolver().openOutputStream(uri, "wt")) {
            write(stream, password);
            return true;
        } catch (Exception e) {
            FileLog.e(e);
            return false;
        }
    }

    /** @return a new file with the settings, to be sent to a chat, or null */
    public static File saveToSend(String password) {
        try {
            final File file = new File(SafeMedia.newFolder(), NAME + ".json");
            try (OutputStream stream = new FileOutputStream(file)) {
                write(stream, password);
            }
            return file;
        } catch (Exception e) {
            FileLog.e(e);
            return null;
        }
    }

    private static void write(OutputStream stream, String password) throws Exception {
        final JSONObject inside = new JSONObject();
        inside.put("format", FORMAT);
        inside.put("version", 1);
        inside.put("options", collect(own(), false));
        inside.put("camera", collect(SettingsPreferences.get(), true));
        JSONObject file = inside;
        if (password != null) {
            file = new JSONObject();
            file.put("format", FORMAT);
            file.put("version", 1);
            file.put("sealed", LuxSecret.seal(inside.toString().getBytes(StandardCharsets.UTF_8), password));
        }
        stream.write(file.toString(2).getBytes(StandardCharsets.UTF_8));
    }

    /** @return null for a wrong password and for a damaged file */
    private static JSONObject unseal(JSONObject file, String password) {
        final byte[] inside = LuxSecret.open(file.optJSONObject("sealed"), password);
        try {
            final JSONObject result = inside == null ? null : new JSONObject(new String(inside, StandardCharsets.UTF_8));
            return result != null && FORMAT.equals(result.optString("format")) ? result : null;
        } catch (Exception e) {
            return null;
        }
    }

    /** @return null when it is not a file with the settings of LuxGram */
    private static JSONObject read(InputStream stream) {
        try {
            final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            final byte[] buffer = new byte[8192];
            int read;
            while ((read = stream.read(buffer)) > 0) {
                bytes.write(buffer, 0, read);
                if (bytes.size() > MAXIMUM_SIZE) return null;
            }
            final JSONObject file = new JSONObject(new String(bytes.toByteArray(), StandardCharsets.UTF_8));
            return FORMAT.equals(file.optString("format")) ? file : null;
        } catch (Exception e) {
            FileLog.e(e);
            return null;
        }
    }

    /** A file in a chat was tapped. @return true when it is ours and the question is on the screen */
    public static boolean offer(File file, String name, Activity activity, Theme.ResourcesProvider resources) {
        if (activity == null || file == null || name == null || !file.isFile()
                || !name.toLowerCase(Locale.ROOT).startsWith(NAME.toLowerCase(Locale.ROOT)) || !name.toLowerCase(Locale.ROOT).endsWith(".json")) {
            return false;
        }
        try (InputStream stream = new FileInputStream(file)) {
            return ask(read(stream), activity, resources);
        } catch (Exception e) {
            FileLog.e(e);
            return false;
        }
    }

    /** A file on the phone was chosen. */
    public static boolean offer(Uri uri, Activity activity, Theme.ResourcesProvider resources) {
        try (InputStream stream = ApplicationLoader.applicationContext.getContentResolver().openInputStream(uri)) {
            return ask(read(stream), activity, resources);
        } catch (Exception e) {
            FileLog.e(e);
            return false;
        }
    }

    /** The file may come from anybody, so first it is said what will change. */
    private static boolean ask(JSONObject file, Activity activity, Theme.ResourcesProvider resources) {
        if (file == null || activity == null) {
            return false;
        }
        if (file.optJSONObject("sealed") != null) {
            final JSONObject[] opened = new JSONObject[1];
            LuxPassword.ask(activity, resources, t("Password of the file", "Пароль файла"), t("The settings in this file are closed with a password.", "Настройки в этом файле закрыты паролем."),
                    t("Open", "Открыть"), password -> {
                        opened[0] = unseal(file, password);
                        return opened[0] == null ? t("Wrong password, or the file is damaged.", "Неверный пароль, или файл повреждён.") : null;
                    }, () -> ask(opened[0], activity, resources));
            return true;
        }
        int on = 0, words = -1;
        final JSONObject options = file.optJSONObject("options");
        if (options != null) {
            for (Iterator<String> keys = options.keys(); keys.hasNext(); ) {
                final String key = keys.next();
                if (ExtraOption.has(key) && options.optBoolean(key)) on++;
            }
            if (isValid(FILTERS, options.opt(FILTERS))) {
                try {
                    words = new JSONArray(options.getString(FILTERS)).length();
                } catch (Exception ignore) {}
            }
        }
        new AlertDialog.Builder(activity, resources)
                .setTitle(t("Apply these settings?", "Применить настройки из файла?"))
                .setMessage(t("Your settings of LuxGram will be replaced with the ones from the file.", "Твои настройки LuxGram заменятся на те, что в файле.")
                        + "\n\n" + t("Extra features switched on: ", "Дополнительных функций включено: ") + on
                        + "\n" + (words < 0 ? t("No filter list in the file, yours stays", "Списка фильтров в файле нет, твой останется") : t("Words in the filters: ", "Слов в фильтрах: ") + words)
                        + "\n\n" + t("Accounts and chats don't change. The app will restart.", "Аккаунты и переписка не изменятся. Приложение перезапустится."))
                .setPositiveButton(t("Apply", "Применить"), (dialog, which) -> {
                    load(file);
                    restart(activity);
                })
                .setNegativeButton(LocaleController.getString(R.string.Cancel), null)
                .show();
        return true;
    }

    private static String t(String en, String ru) {
        return AyuStrings.get(new String[]{en, ru});
    }

    /** What is not in the file is at its default there. */
    private static void load(JSONObject file) {
        final JSONObject options = file.optJSONObject("options"), camera = file.optJSONObject("camera");
        if (options != null) {
            apply(own(), options, false);
        }
        if (camera != null) {
            apply(SettingsPreferences.get(), camera, true);
        }
        MessagesController.getGlobalMainSettings().edit().putBoolean("useSystemEmoji", isOn("systemEmoji")).commit();
    }

    private static void apply(SharedPreferences preferences, JSONObject values, boolean round) {
        final SharedPreferences.Editor editor = preferences.edit();
        for (String key : preferences.getAll().keySet()) {
            if ((round ? isRound(key) : isOwn(key)) && !(FILTERS.equals(key) && !isValid(key, values.opt(key)))) {
                editor.remove(key);
            }
        }
        for (Iterator<String> keys = values.keys(); keys.hasNext(); ) {
            final String key = keys.next();
            final Object value = values.opt(key);
            if (!(round ? isRound(key) : isOwn(key)) || !isValid(key, value)) continue;
            if (value instanceof Boolean) editor.putBoolean(key, (Boolean) value);
            else if (value instanceof Integer) editor.putInt(key, (Integer) value);
            else if (value instanceof String) editor.putString(key, (String) value);
        }
        editor.commit();
    }

    /** An unknown key, a value of another type or out of its range could crash the app at every start. */
    private static boolean isValid(String key, Object value) {
        if (value instanceof Boolean) {
            return SWITCHES.contains(key) || ExtraOption.has(key) || LuxMenu.has(key);
        }
        if (value instanceof Integer) {
            final int number = (Integer) value;
            switch (key) {
                case "stickerSize": return number >= 25 && number <= 70;
                case LuxLiquid.CLEAR: return number >= 0 && number <= 100;
                case "avatarCorners": return number >= 0 && number <= 100;
                case "doubleTapAction": return number >= ExtraOption.DOUBLE_TAP_REACTION && number <= ExtraOption.DOUBLE_TAP_EDIT;
                case "lux_round_video_bitrate": return number == 0 || number >= 500_000 && number <= 20_000_000;
                default: return LuxChoice.has(key) || LuxEqualizer.has(key) && Math.abs(number) <= LuxEqualizer.MOST;
            }
        }
        if (value instanceof String) {
            if (LuxTabs.KEY.equals(key)) return LuxTabs.isValid((String) value);
            if (NAMES.contains(key)) return true; // an unknown name is read as the default one
            if (!FILTERS.equals(key)) return false;
            try {
                new JSONArray((String) value);
                return true;
            } catch (Exception e) {
                return false;
            }
        }
        return false;
    }

    public static void reset() {
        remove(own(), false);
        remove(SettingsPreferences.get(), true);
    }

    private static void remove(SharedPreferences preferences, boolean round) {
        final SharedPreferences.Editor editor = preferences.edit();
        for (String key : preferences.getAll().keySet()) {
            if (round ? isRound(key) : isOwn(key)) editor.remove(key);
        }
        editor.commit();
    }

    static boolean isOn(String key) {
        return own().getBoolean(key, false);
    }

    /** The options are read once, when the app starts. */
    public static void restart(Activity activity) {
        final Intent launch = activity.getPackageManager().getLaunchIntentForPackage(activity.getPackageName());
        if (launch == null || launch.getComponent() == null) return;
        activity.startActivity(Intent.makeRestartActivityTask(launch.getComponent()));
        Runtime.getRuntime().exit(0);
    }
}
