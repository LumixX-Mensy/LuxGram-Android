/*
 * LuxGram. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

import android.app.Activity;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageInstaller;
import android.os.Build;

import androidx.annotation.RequiresApi;
import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.NotificationsController;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.ui.LaunchActivity;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Gives a new version to Android together with the list of the methods to compile, which lies inside the APK. Then the
 * new version is compiled while it is being installed. Opened as a file it would run uncompiled until the phone finds
 * time for it at night on the charger, and that is slow, warm and hungry. Android asks the user in both cases.
 */
public final class LuxInstall {

    private static final String ACTION = "com.radolyn.ayugram.INSTALL";
    private static final String BY_SESSION = "luxUpdatedBySession";
    private static final int NOTIFICATION = 744_001;

    private static int session = -1;
    private static BroadcastReceiver receiver;
    private static Activity activity;
    private static Runnable otherWay;

    private LuxInstall() {}

    /** @param plain opens the APK as a file, for the case that this way is closed */
    static void start(Activity on, File apk, Runnable plain) {
        if (Build.VERSION.SDK_INT < 28 || !ApplicationLoader.applicationContext.getPackageManager().canRequestPackageInstalls()) {
            plain.run();
            return;
        }
        activity = on;
        otherWay = plain;
        Utilities.globalQueue.postRunnable(() -> {
            try {
                send(apk);
            } catch (Throwable e) {
                FileLog.e(e);
                AndroidUtilities.runOnUIThread(LuxInstall::useOtherWay);
            }
        });
    }

    private static void useOtherWay() {
        final Runnable way = otherWay;
        otherWay = null;
        activity = null;
        if (way != null) {
            way.run();
        }
    }

    @RequiresApi(28)
    private static void send(File apk) throws IOException {
        final Context context = ApplicationLoader.applicationContext;
        final PackageInstaller installer = context.getPackageManager().getPackageInstaller();
        session = -1;
        for (PackageInstaller.SessionInfo old : installer.getMySessions()) {
            try {
                installer.abandonSession(old.getSessionId());
            } catch (Exception e) {
                FileLog.e(e);
            }
        }
        try (ZipFile zip = new ZipFile(apk)) {
            final ZipEntry methods = zip.getEntry("assets/luxgram-" + (Build.VERSION.SDK_INT >= 31 ? 31 : 28) + ".dm");
            if (methods == null) {
                throw new IOException("no list of methods in " + apk.getName());
            }
            final PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
            params.setAppPackageName(context.getPackageName());
            params.setSize(apk.length() + methods.getSize());
            final int id = installer.createSession(params);
            try (PackageInstaller.Session open = installer.openSession(id)) {
                try (InputStream in = new FileInputStream(apk)) {
                    write(open, "base.apk", in, apk.length());
                }
                try (InputStream in = zip.getInputStream(methods)) {
                    write(open, "base.dm", in, methods.getSize());
                }
                listen(context);
                session = id;
                context.getSharedPreferences("luxupdate", Context.MODE_PRIVATE).edit().putBoolean(BY_SESSION, true).commit();
                final Intent answer = new Intent(ACTION).setPackage(context.getPackageName());
                open.commit(PendingIntent.getBroadcast(context, id, answer,
                        PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0)).getIntentSender());
            } catch (Throwable e) {
                installer.abandonSession(id);
                throw e;
            }
        }
    }

    private static void write(PackageInstaller.Session session, String name, InputStream in, long size) throws IOException {
        try (OutputStream out = session.openWrite(name, 0, size)) {
            final byte[] part = new byte[256 * 1024];
            for (int read; (read = in.read(part)) > 0; ) {
                out.write(part, 0, read);
            }
            session.fsync(out);
        }
    }

    private static void listen(Context context) {
        if (receiver != null) {
            return;
        }
        receiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                if (intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1) != session) {
                    return;
                }
                final int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
                if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                    final Intent question = intent.getParcelableExtra(Intent.EXTRA_INTENT);
                    try {
                        activity.startActivity(question);
                    } catch (Exception e) {
                        FileLog.e(e);
                        useOtherWay();
                    }
                } else if (status == PackageInstaller.STATUS_FAILURE_ABORTED) { // the user said no
                    otherWay = null;
                    activity = null;
                } else if (status != PackageInstaller.STATUS_SUCCESS) {
                    FileLog.e("cannot install: " + status + " " + intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE));
                    useOtherWay();
                }
            }
        };
        ContextCompat.registerReceiver(context, receiver, new IntentFilter(ACTION), ContextCompat.RECEIVER_NOT_EXPORTED);
    }

    /** The new version is there. Android closed the app for it and offers no button to open it again, so this is one. */
    public static void onReplaced(Context context) {
        try {
            final SharedPreferences preferences = context.getSharedPreferences("luxupdate", Context.MODE_PRIVATE);
            if (!preferences.getBoolean(BY_SESSION, false)) {
                return;
            }
            preferences.edit().remove(BY_SESSION).apply();
            NotificationsController.checkOtherNotificationsChannel();
            final Intent open = new Intent(context, LaunchActivity.class).setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            final Notification notification = new NotificationCompat.Builder(context, NotificationsController.OTHER_NOTIFICATIONS_CHANNEL)
                    .setSmallIcon(R.drawable.notification)
                    .setContentTitle(LuxFragment.t("LuxGram is updated", "LuxGram обновлён"))
                    .setContentText(LuxFragment.t("Tap to open it", "Нажми, чтобы открыть"))
                    .setContentIntent(PendingIntent.getActivity(context, 0, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT))
                    .setAutoCancel(true)
                    .setTimeoutAfter(30 * 60 * 1000L)
                    .build();
            ((NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE)).notify(NOTIFICATION, notification);
        } catch (Exception e) {
            FileLog.e(e);
        }
    }
}
