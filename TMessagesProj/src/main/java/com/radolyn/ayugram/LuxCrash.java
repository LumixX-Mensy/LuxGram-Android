/*
 * LuxGram. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

import static com.radolyn.ayugram.LuxFragment.t;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.ApplicationExitInfo;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import androidx.annotation.RequiresApi;
import androidx.collection.LongSparseArray;

import org.telegram.messenger.AccountInstance;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.BuildConfig;
import org.telegram.messenger.BuildVars;
import org.telegram.messenger.ChatObject;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationsController;
import org.telegram.messenger.R;
import org.telegram.messenger.SendMessagesHelper;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.ShareAlert;
import org.telegram.ui.LaunchActivity;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The journal of crashes and freezes. It has places in the program, the phone's model and the last steps with the camera, nothing about
 * chats or accounts. It lies in the app's folder, where a computer can read it over USB, and goes to nobody unless the user sends it.
 */
public final class LuxCrash {

    private static final String NAME = "crashes.txt";
    private static final int MAXIMUM_FILE = 256 * 1024, MAXIMUM_REPORT = 48 * 1024, MAXIMUM_TRACE = 4 * 1024 * 1024;
    private static final int STEPS = 12;
    /** Android's own limit for the note that it keeps when a program ends. */
    private static final int MAXIMUM_NOTE = 128;
    private static final long AUTOMATIC_EVERY_MS = 60 * 60_000;
    private static final long FREEZE_MS = 3_000, LOOK_EVERY_MS = 1_000, AFTER_RECORDING_MS = 15_000;

    private static final Pattern PRIVATE = Pattern.compile("\"[^\"]*\"|'[^']*'|\\S+@\\S+|@\\w+|\\w+://\\S+|\\+?\\d[\\d ()-]{5,}\\d");
    private static final Pattern NATIVE_PLACE = Pattern.compile("[\\w./-]{3,120}\\.so|_Z\\w{4,200}|Java_\\w{4,200}|SIG[A-Z]{3,6}");

    /** The invite link of the group about LuxGram, t.me/+… */
    private static final String GROUP = "a6KUegUvW95lZmYy";

    private static final String[] steps = new String[STEPS];
    private static int stepCount;

    private LuxCrash() {}

    private static SharedPreferences store() {
        return ApplicationLoader.applicationContext.getSharedPreferences("lux_crash", Context.MODE_PRIVATE);
    }

    private static File file() {
        final File folder = ApplicationLoader.applicationContext.getExternalFilesDir(null);
        return new File(folder != null ? folder : ApplicationLoader.applicationContext.getFilesDir(), NAME);
    }

    // ---- what is written

    /** Called once, when the app starts. */
    public static void start() {
        final Thread.UncaughtExceptionHandler past = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            try {
                write("CRASH in " + thread.getName(), steps() + describe(error));
                store().edit().putBoolean("new", true).commit();
            } catch (Throwable ignore) {
                // the first error matters more
            }
            if (past != null) past.uncaughtException(thread, error);
        });
        if (Build.VERSION.SDK_INT >= 30) {
            // the first seconds belong to the chats
            Utilities.globalQueue.postRunnable(LuxCrash::readExits, 4_000);
        }
    }

    /** What the camera is doing: only fixed words of the program. */
    public static void step(String what) {
        final String line = new SimpleDateFormat("HH:mm:ss.SSS ", Locale.US).format(new Date()) + what;
        final StringBuilder note = new StringBuilder();
        synchronized (steps) {
            steps[stepCount++ % STEPS] = line;
            // the newest steps that fit
            for (int i = stepCount - 1; i >= Math.max(0, stepCount - STEPS); i--) {
                if (note.length() + steps[i % STEPS].length() + 1 > MAXIMUM_NOTE) break;
                note.insert(0, steps[i % STEPS] + "\n");
            }
        }
        if (Build.VERSION.SDK_INT < 30) return;
        Utilities.globalQueue.postRunnable(() -> {
            try {
                ((ActivityManager) ApplicationLoader.applicationContext.getSystemService(Context.ACTIVITY_SERVICE))
                        .setProcessStateSummary(note.toString().getBytes(StandardCharsets.US_ASCII));
            } catch (Throwable e) {
                FileLog.e(e);
            }
        });
    }

    private static String steps() {
        final StringBuilder result = new StringBuilder();
        synchronized (steps) {
            for (int i = Math.max(0, stepCount - STEPS); i < stepCount; i++) result.append("step ").append(steps[i % STEPS]).append('\n');
        }
        return result.toString();
    }

    private static String describe(Throwable error) {
        final StringBuilder result = new StringBuilder();
        for (int depth = 0; error != null && depth < 6; depth++, error = error.getCause()) {
            if (depth > 0) result.append("caused by ");
            result.append(error.getClass().getName());
            if (error.getMessage() != null) result.append(": ").append(clean(error.getMessage(), 300));
            result.append('\n');
            places(result, error.getStackTrace(), 60);
        }
        return result.toString();
    }

    private static void places(StringBuilder result, StackTraceElement[] trace, int most) {
        for (int i = 0; i < Math.min(trace.length, most); i++) result.append("\tat ").append(trace[i]).append('\n');
    }

    /** The words of an error can have a name, a number or an address in them. */
    static String clean(String text, int most) {
        text = PRIVATE.matcher(text.length() > 2000 ? text.substring(0, 2000) : text).replaceAll("…");
        return (text.length() > most ? text.substring(0, most) + "…" : text).replace('\n', ' ');
    }

    private static synchronized void write(String title, String text) {
        write(title, text, System.currentTimeMillis());
    }

    private static synchronized void write(String title, String text, long time) {
        final String report = "=== " + new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date(time)) + " " + title + "\n"
                + "LuxGram " + BuildVars.BUILD_VERSION_STRING + " (" + BuildConfig.LUXGRAM_BUILD + "), " + Build.MANUFACTURER + " " + Build.MODEL
                + ", Android " + Build.VERSION.RELEASE + "\n" + (text.length() > MAXIMUM_REPORT ? text.substring(0, MAXIMUM_REPORT) + "…\n" : text) + "\n";
        try {
            final File file = file();
            byte[] old = new byte[0];
            if (file.length() > MAXIMUM_FILE) { // the newer half stays
                final String all = read(file);
                final int from = all.indexOf("\n=== ", all.length() / 2);
                old = from < 0 ? old : all.substring(from + 1).getBytes(StandardCharsets.UTF_8);
            }
            try (FileOutputStream out = new FileOutputStream(file, file.length() <= MAXIMUM_FILE)) {
                out.write(old);
                out.write(report.getBytes(StandardCharsets.UTF_8));
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
    }

    private static String read(File file) throws Exception {
        try (FileInputStream in = new FileInputStream(file)) {
            return new String(all(in), StandardCharsets.UTF_8);
        }
    }

    private static byte[] all(InputStream in) throws Exception {
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        final byte[] buffer = new byte[32 * 1024];
        for (int read; out.size() < MAXIMUM_TRACE && (read = in.read(buffer)) > 0; ) out.write(buffer, 0, read);
        return out.toByteArray();
    }

    // ---- what Android remembers: freezes and errors outside of Java

    @RequiresApi(30)
    private static void readExits() {
        try {
            final Context context = ApplicationLoader.applicationContext;
            final long seen = store().getLong("seen", 0);
            long newest = seen;
            final List<ApplicationExitInfo> exits = ((ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE))
                    .getHistoricalProcessExitReasons(context.getPackageName(), 0, 16);
            boolean found = false;
            for (int i = exits.size() - 1; i >= 0; i--) {
                final ApplicationExitInfo exit = exits.get(i);
                if (exit.getTimestamp() <= seen) continue;
                newest = Math.max(newest, exit.getTimestamp());
                if (!context.getPackageName().equals(exit.getProcessName())) continue; // the engine of widgets ends on its own
                final String title;
                switch (exit.getReason()) {
                    case ApplicationExitInfo.REASON_ANR: title = "FREEZE, Android closed the app"; break;
                    case ApplicationExitInfo.REASON_CRASH_NATIVE: title = "NATIVE CRASH"; break;
                    case ApplicationExitInfo.REASON_LOW_MEMORY:
                        if (exit.getImportance() > ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND) continue;
                        title = "CLOSED, the phone had no memory left";
                        break;
                    default: continue; // a crash in Java is in the journal already, the rest is not an error
                }
                final StringBuilder text = new StringBuilder();
                final byte[] note = exit.getProcessStateSummary();
                if (note != null) text.append("steps ").append(new String(note, StandardCharsets.US_ASCII)).append('\n');
                text.append("status ").append(exit.getStatus()).append(", memory ").append(exit.getRss() >> 10).append(" MB\n");
                try (InputStream trace = exit.getTraceInputStream()) {
                    if (trace != null) text.append(exit.getReason() == ApplicationExitInfo.REASON_ANR ? threads(all(trace)) : nativePlaces(all(trace)));
                }
                write(title, text.toString(), exit.getTimestamp());
                found = true;
            }
            final SharedPreferences.Editor editor = store().edit().putLong("seen", newest);
            if (found) editor.putBoolean("new", true);
            editor.apply();
        } catch (Throwable e) {
            FileLog.e(e);
        }
    }

    /** Of all threads the main one and those of the camera come first, they are the ones that wait for each other. */
    static String threads(byte[] trace) {
        final StringBuilder first = new StringBuilder(), others = new StringBuilder();
        for (String thread : new String(trace, StandardCharsets.UTF_8).split("\n\n")) {
            if (!thread.startsWith("\"")) continue;
            if (thread.startsWith("\"main\"")) first.insert(0, thread + "\n\n");
            else if (thread.contains("RoundVideo") || thread.contains("recorder.round")) first.append(thread).append("\n\n");
            else if (thread.contains("org.telegram") || thread.contains("com.radolyn")) others.append(thread).append("\n\n");
        }
        return first.append(others).toString();
    }

    /** A native report also has pieces of the memory, so only the names of libraries and functions are taken out of it. */
    static String nativePlaces(byte[] trace) {
        final Set<String> places = new LinkedHashSet<>();
        final Matcher matcher = NATIVE_PLACE.matcher(new String(trace, StandardCharsets.ISO_8859_1));
        while (places.size() < 80 && matcher.find()) places.add(matcher.group());
        final StringBuilder result = new StringBuilder();
        for (String place : places) result.append('\t').append(place).append('\n');
        return result.toString();
    }

    // ---- while a video message is being recorded

    private static Thread guard;
    private static volatile boolean recording;
    private static volatile long recordingEnded;

    /** A freeze that Android does not notice is written down too. Nothing runs outside of recording. */
    public static void guard(boolean on) {
        recording = on;
        recordingEnded = SystemClock.elapsedRealtime();
        if (!on) return;
        synchronized (LuxCrash.class) {
            if (guard != null) return;
            guard = new Thread(LuxCrash::watch, "LuxCrashGuard");
            guard.setDaemon(true);
            guard.start();
        }
    }

    private static void watch() {
        final Handler main = new Handler(Looper.getMainLooper());
        final long[] answered = {SystemClock.uptimeMillis()};
        final Runnable answer = () -> {
            synchronized (answered) {
                answered[0] = SystemClock.uptimeMillis();
            }
        };
        boolean written = false;
        while (true) {
            synchronized (LuxCrash.class) {
                if (!recording && SystemClock.elapsedRealtime() - recordingEnded > AFTER_RECORDING_MS) {
                    guard = null;
                    return;
                }
            }
            main.removeCallbacks(answer);
            main.post(answer);
            SystemClock.sleep(LOOK_EVERY_MS);
            final long silent;
            synchronized (answered) {
                silent = SystemClock.uptimeMillis() - answered[0];
            }
            if (silent < FREEZE_MS) {
                written = false;
            } else if (!written) {
                written = true;
                writeFreeze(silent);
            }
        }
    }

    private static void writeFreeze(long silent) {
        final StringBuilder text = new StringBuilder(steps());
        final Thread main = Looper.getMainLooper().getThread();
        text.append("main ").append(main.getState()).append('\n');
        places(text, main.getStackTrace(), 60);
        for (Map.Entry<Thread, StackTraceElement[]> entry : Thread.getAllStackTraces().entrySet()) {
            boolean ours = false;
            for (StackTraceElement place : entry.getValue()) ours |= place.getClassName().startsWith("org.telegram.utils.recorder");
            if (entry.getKey() == main || !ours && !entry.getKey().getName().contains("RoundVideo")) continue;
            text.append(entry.getKey().getName()).append(' ').append(entry.getKey().getState()).append('\n');
            places(text, entry.getValue(), 40);
        }
        write("FREEZE while recording, the screen did not answer for " + silent + " ms", text.toString());
        store().edit().putBoolean("new", true).apply();
    }

    // ---- sending

    public static String title() {
        return t("Send the crash report", "Отправить отчёт о вылетах");
    }

    public static boolean isEmpty() {
        return file().length() == 0;
    }

    /** After a crash the next start asks once whether to send the report. */
    public static void onOpen(Activity activity) {
        // later than the reading of what Android remembers
        AndroidUtilities.runOnUIThread(() -> {
            if (!store().getBoolean("new", false) || isEmpty() || activity.isFinishing() || ApplicationLoader.mainInterfacePaused
                    || SharedConfig.appLocked || SharedConfig.isWaitingForPasscodeEnter) return;
            final BaseFragment fragment = LaunchActivity.getLastFragment();
            if (fragment == null || fragment.getParentActivity() != activity || fragment.getVisibleDialog() != null) return;
            if (isAutomatic()) {
                // a program that crashes again and again does not fill the group
                if (Math.abs(System.currentTimeMillis() - store().getLong("sentAt", 0)) > AUTOMATIC_EVERY_MS) {
                    prepare(true, file -> sendToGroup(fragment, file, true));
                }
                return;
            }
            store().edit().putBoolean("new", false).apply();
            offerAutomatic(fragment);
        }, 7_000);
    }

    /** Only after the user has agreed once: the group sees who sends. */
    static boolean isAutomatic() {
        return store().getBoolean("auto", false);
    }

    static void setAutomatic(boolean on) {
        store().edit().putBoolean("auto", on).remove("joined").apply();
    }

    static String automaticTitle() {
        return t("Send reports by itself", "Отправлять отчёты автоматически");
    }

    /** What everybody has to know before the first report goes out. */
    private static String about() {
        return t("The report has the place of the error, the model of the phone and the version. No chats and no account are in it.\n\nIt goes to the group about LuxGram as a message from you, so its members will see your name. If you are not in the group yet, you will join it.",
                "В отчёте место ошибки, модель телефона и версия. Переписок и аккаунта в нём нет.\n\nОн уйдёт в группу LuxGram сообщением от тебя, и её участники увидят твоё имя. Если тебя ещё нет в группе, ты вступишь в неё.");
    }

    private static void offerAutomatic(BaseFragment fragment) {
        fragment.showDialog(new AlertDialog.Builder(fragment.getParentActivity(), fragment.getResourceProvider())
                .setTitle(t("LuxGram crashed or froze. Send reports by itself?", "LuxGram вылетел или завис. Отправлять отчёты автоматически?"))
                .setMessage(about() + "\n\n" + t("It can be turned off in the settings of LuxGram, “Other”.", "Выключить можно в «Настройки LuxGram», «Другое»."))
                .setPositiveButton(t("Send by itself", "Отправлять автоматически"), (d, which) -> {
                    setAutomatic(true);
                    prepare(true, file -> sendToGroup(fragment, file, true));
                })
                .setNeutralButton(t("Only this one", "Только этот"), (d, which) -> prepare(true, file -> sendToGroup(fragment, file, false)))
                .setNegativeButton(t("Don't send", "Не отправлять"), null)
                .create());
    }

    public static void send(BaseFragment fragment) {
        if (isEmpty()) {
            BulletinFactory.of(fragment).createSimpleBulletin(R.raw.done, t("There were no crashes", "Вылетов не было")).show();
            return;
        }
        fragment.showDialog( new AlertDialog.Builder(fragment.getParentActivity(), fragment.getResourceProvider())
                .setTitle(title())
                .setMessage(about())
                .setPositiveButton(t("Send to the group", "Отправить в группу"), (d, which) -> prepare(false, file -> sendToGroup(fragment, file, false)))
                .setNeutralButton(t("To another chat", "В другой чат"), (d, which) -> prepare(false, file -> choose(fragment, file)))
                .setNegativeButton(t("Not now", "Не сейчас"), null)
                .create());
    }

    /** The reports that have not been in the group yet, everything if there is no telling. */
    static String unsent(String all, String last) {
        final int found = last == null ? -1 : all.lastIndexOf(last);
        final int next = found < 0 ? -1 : all.indexOf("\n=== ", found);
        return next < 0 ? all : all.substring(next + 1);
    }

    private static String lastTitle(String all) {
        final int from = all.lastIndexOf("=== ");
        final int to = from < 0 ? -1 : all.indexOf('\n', from);
        return to < 0 ? null : all.substring(from, to);
    }

    private static void prepare(boolean onlyNew, Utilities.Callback<File> then) {
        Utilities.globalQueue.postRunnable(() -> {
            File copy = null;
            try {
                copy = new File(SafeMedia.newFolder(), "LuxGram-crashes.txt");
                try (FileOutputStream out = new FileOutputStream(copy)) {
                    final String all = read(file());
                    out.write((onlyNew ? unsent(all, store().getString("sentTitle", null)) : all).getBytes(StandardCharsets.UTF_8));
                }
            } catch (Exception e) {
                FileLog.e(e);
                copy = null;
            }
            final File ready = copy;
            AndroidUtilities.runOnUIThread(() -> then.run(ready));
        });
    }

    /** What goes by itself also fails without a word and is tried again at the next start. */
    private static void failed(BaseFragment fragment, boolean automatic) {
        if (automatic || fragment.getParentActivity() == null) return;
        BulletinFactory.of(fragment).createErrorBulletin(t("The report did not go to the group. Choose “To another chat”.", "Отчёт не ушёл в группу. Выбери «В другой чат».")).show();
    }

    private static void sendToGroup(BaseFragment fragment, File file, boolean automatic) {
        if (file == null) {
            failed(fragment, automatic);
            return;
        }
        final int account = fragment.getCurrentAccount();
        final TLRPC.TL_messages_checkChatInvite check = new TLRPC.TL_messages_checkChatInvite();
        check.hash = GROUP;
        ConnectionsManager.getInstance(account).sendRequest(check, (response, error) -> AndroidUtilities.runOnUIThread(() -> {
            if (response instanceof TLRPC.TL_chatInviteAlready && ((TLRPC.TL_chatInviteAlready) response).chat != null) {
                final ArrayList<TLRPC.Chat> chats = new ArrayList<>();
                chats.add(((TLRPC.TL_chatInviteAlready) response).chat);
                MessagesController.getInstance(account).putChats(chats, false);
                deliver(fragment, account, chats.get(0), file, automatic);
            } else if (response instanceof TLRPC.ChatInvite) {
                if (automatic && store().getBoolean("joined", false)) {
                    setAutomatic(false); // the user has left the group and is not brought back
                } else {
                    join(fragment, account, file, automatic);
                }
            } else {
                failed(fragment, automatic);
            }
        }), ConnectionsManager.RequestFlagFailOnServerErrors);
    }

    private static void join(BaseFragment fragment, int account, File file, boolean automatic) {
        final TLRPC.TL_messages_importChatInvite request = new TLRPC.TL_messages_importChatInvite();
        request.hash = GROUP;
        ConnectionsManager.getInstance(account).sendRequest(request, (response, error) -> {
            final TLRPC.Updates updates = response instanceof TLRPC.TL_chatInviteJoinResultOk ? ((TLRPC.TL_chatInviteJoinResultOk) response).updates : null;
            if (updates != null) MessagesController.getInstance(account).processUpdates(updates, false);
            AndroidUtilities.runOnUIThread(() -> {
                if (updates == null || updates.chats.isEmpty()) {
                    failed(fragment, automatic);
                    return;
                }
                MessagesController.getInstance(account).putUsers(updates.users, false);
                MessagesController.getInstance(account).putChats(updates.chats, false);
                // who only came to send a report is not disturbed by the talk there
                NotificationsController.getInstance(account).muteDialog(-updates.chats.get(0).id, 0, true);
                deliver(fragment, account, updates.chats.get(0), file, automatic);
            });
        }, ConnectionsManager.RequestFlagFailOnServerErrors);
    }

    private static void deliver(BaseFragment fragment, int account, TLRPC.Chat chat, File file, boolean automatic) {
        if (!ChatObject.canSendDocument(chat)) {
            failed(fragment, automatic);
            return;
        }
        store().edit().putBoolean("joined", true).putBoolean("new", false).putLong("sentAt", System.currentTimeMillis()).apply();
        Utilities.globalQueue.postRunnable(() -> {
            try {
                store().edit().putString("sentTitle", lastTitle(read(file))).apply();
            } catch (Exception e) {
                FileLog.e(e);
            }
        });
        final ArrayList<String> paths = new ArrayList<>();
        paths.add(file.getAbsolutePath());
        SendMessagesHelper.prepareSendingDocuments(AccountInstance.getInstance(account), paths, new ArrayList<>(paths), null, null, null, null,
                -chat.id, null, null, null, null, null, true, 0, 0, null, null, 0, false, 0, 0, null);
        if (fragment.getParentActivity() != null) {
            BulletinFactory.of(fragment).createSimpleBulletin(R.raw.forward, t("The report is on its way to the group", "Отчёт отправляется в группу")).show();
        }
    }

    private static void choose(BaseFragment fragment, File file) {
        if (fragment.getParentActivity() == null) return;
        if (file == null) {
            BulletinFactory.of(fragment).createErrorBulletin(t("Could not write the file", "Не получилось записать файл")).show();
            return;
        }
        final ShareAlert alert = new ShareAlert(fragment.getParentActivity(), null, file.getName(), false, null, false, fragment.getResourceProvider()) {
            @Override
            protected void onSend(LongSparseArray<TLRPC.Dialog> chats, int count, TLRPC.TL_forumTopic topic, boolean showToast) {
                BulletinFactory.of(fragment).createSimpleBulletin(R.raw.forward, t("The report is sent", "Отчёт отправлен")).show();
            }
        };
        alert.sendingFile = file;
        fragment.showDialog(alert);
    }
}
