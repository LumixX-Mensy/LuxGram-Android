/*
 * LuxGram. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

import static com.radolyn.ayugram.LuxFragment.t;

import android.app.AlarmManager;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.SystemClock;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.AppStartReceiver;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.PushListenerController;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.ConnectionsManager;

import java.util.ArrayList;

/**
 * New messages for a closed LuxGram while Google's way is not there: Telegram sends through Google only for an app that has given it a
 * key of its own Google project.
 *
 * Nothing stays in the background. About every fifteen minutes, when it suits Android, the system starts this job; LuxGram connects,
 * takes what is new and stops after some seconds. With Google's way it is not planned at all.
 */
public final class LuxWatch extends JobService {

    private static final int JOB = 7711;
    /** Android allows no shorter pause. */
    private static final long EVERY = 15 * 60_000;
    /** The state of the connection is an old one at first, and a slow network has to come to an end too. */
    private static final long AT_LEAST = 6_000, AT_MOST = 25_000;
    /** Telegram holds a notification back for up to three seconds. */
    private static final long FOR_THE_NOTIFICATION = 4_000;

    private JobParameters parameters;
    private long started, connected;
    private final Runnable look = this::look;

    private static SharedPreferences store() {
        return ApplicationLoader.applicationContext.getSharedPreferences("lux_watch", Context.MODE_PRIVATE);
    }

    /** Whether LuxGram has to look for messages itself. */
    static boolean isWanted() {
        return ExtraOption.WATCH.on && !LuxPush.works() && UserConfig.getActivatedAccountsCount() > 0;
    }

    /** Asks Android for the job, or takes the request back. */
    public static void plan() {
        final Context context = ApplicationLoader.applicationContext;
        try {
            forgetOldWay(context);
            final JobScheduler jobs = (JobScheduler) context.getSystemService(Context.JOB_SCHEDULER_SERVICE);
            if (!isWanted()) {
                jobs.cancel(JOB);
                return;
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && jobs.getPendingJob(JOB) != null) {
                return; // asked for again, the fifteen minutes would begin anew
            }
            jobs.schedule(new JobInfo.Builder(JOB, new ComponentName(context, LuxWatch.class))
                    .setPeriodic(EVERY)
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPersisted(true)
                    .build());
        } catch (Throwable e) {
            FileLog.e(e);
        }
    }

    /** Until build 44 a service with a line among the notifications and an alarm kept a connection open. */
    private static void forgetOldWay(Context context) {
        if (store().getBoolean("clean", false)) return;
        final PendingIntent tick = PendingIntent.getBroadcast(context, JOB, new Intent(context, AppStartReceiver.class).setAction("app.luxgram.watch.TICK"),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_NO_CREATE);
        if (tick != null) {
            ((AlarmManager) context.getSystemService(Context.ALARM_SERVICE)).cancel(tick);
            tick.cancel();
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.getSystemService(NotificationManager.class).deleteNotificationChannel("lux_watch");
        }
        store().edit().putBoolean("clean", true).apply();
    }

    // ---- the job

    @Override
    public boolean onStartJob(JobParameters params) {
        ApplicationLoader.postInitApplication(); // after a start of the phone the accounts are not read yet
        if (!isWanted() || !ApplicationLoader.mainInterfacePaused) {
            return false;
        }
        parameters = params;
        started = SystemClock.elapsedRealtime();
        connected = 0;
        PushListenerController.wakeUp(); // as if Google had sent a call without a text
        AndroidUtilities.runOnUIThread(look, AT_LEAST);
        return true;
    }

    private void look() {
        if (parameters == null) return;
        final long now = SystemClock.elapsedRealtime();
        if (!isConnected()) {
            connected = 0;
        } else if (connected == 0) {
            connected = now;
        }
        if (now - started < AT_MOST && (connected == 0 || now - connected < FOR_THE_NOTIFICATION)) {
            AndroidUtilities.runOnUIThread(look, 1_000);
            return;
        }
        final JobParameters done = parameters;
        parameters = null;
        jobFinished(done, false);
    }

    private static boolean isConnected() {
        for (int a = 0; a < UserConfig.MAX_ACCOUNT_COUNT; a++) {
            if (UserConfig.getInstance(a).isClientActivated()
                    && ConnectionsManager.getInstance(a).getConnectionState() != ConnectionsManager.ConnectionStateConnected) {
                return false;
            }
        }
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        parameters = null;
        AndroidUtilities.cancelRunOnUIThread(look);
        return true; // the system needed the moment for something else or the network was gone: soon once more
    }

    // ---- what the user sees

    /** Messages that are about to be shown. Only when they came and how long they were on the way is kept. */
    public static void arrived(int account, ArrayList<MessageObject> messages) {
        if (!ApplicationLoader.mainInterfacePaused || !isWanted()) return;
        int newest = 0;
        for (int i = 0; i < messages.size(); i++) {
            final MessageObject message = messages.get(i);
            if (message != null && message.messageOwner != null && !message.isOutOwner()) {
                newest = Math.max(newest, message.messageOwner.date);
            }
        }
        if (newest == 0) return;
        final int late = Math.max(0, ConnectionsManager.getInstance(account).getCurrentTime() - newest);
        store().edit().putLong("last", System.currentTimeMillis()).putInt("late", late).apply();
    }

    /** The row under the setting. */
    static String text() {
        if (!isWanted()) {
            return ExtraOption.WATCH.on || LuxPush.works() ? LuxPush.text() : t("Only when LuxGram is open.", "Только когда LuxGram открыт.");
        }
        final long last = store().getLong("last", 0);
        final int late = store().getInt("late", 0);
        return t("With a delay: LuxGram looks for them itself, because Telegram has no Google key of this version yet. Tap to ask again.",
                "С задержкой: LuxGram проверяет сам, потому что у Telegram пока нет ключа Google для этой версии. Нажми, чтобы спросить ещё раз.") + (last == 0 ? ""
                : t(" Last: ", " Последнее: ") + LocaleController.formatDateTime(last / 1000, true)
                + (late < 60 ? t(", " + late + " s after it was sent.", ", через " + late + " с после отправки.")
                : t(", " + late / 60 + " min after it was sent.", ", через " + late / 60 + " мин после отправки.")));
    }
}
