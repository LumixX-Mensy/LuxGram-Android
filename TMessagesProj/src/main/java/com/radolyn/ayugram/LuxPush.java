package com.radolyn.ayugram;

import static com.radolyn.ayugram.LuxFragment.t;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.Log;

import com.google.android.gms.cloudmessaging.Rpc;
import com.google.firebase.FirebaseApp;
import com.google.firebase.messaging.RemoteMessage;

import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.PushListenerController;
import org.telegram.messenger.Utilities;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Map;
import java.util.UUID;

/**
 * Messages for a closed LuxGram without an own project at Google.
 *
 * Google Play on the phone gives out an address for Web Push, the same thing a browser asks it for. Telegram sends
 * the message to that address, encrypted for the key of this phone, and Google Play wakes LuxGram up with it.
 * So there is no connection of LuxGram's own to keep open. With a real google-services.json this is not used.
 */
public final class LuxPush {

    private static final String TAG = "LuxPush";
    /** The public key of the server that sends Web Push for Telegram: only it can write to the address. */
    private static final String TELEGRAM_KEY = "BHEbKOXt-GD8MCTTYiAYT3I5R4MB0epIE7Tbbymj1uR0xJRE_7m27eXTVAC_P19TeZnO9413lRz-0oZ87JRPKPM";
    private static final String ADDRESS = "https://fcm.googleapis.com/fcm/send/";
    private static final String NO_PROJECT = "000000000000";
    private static final long[] RETRY = {15_000, 60_000, 5 * 60_000};

    private static final int OFF = 0, ASKED = 1, NO_ADDRESS = 2, REFUSED = 3, WORKS = 4;

    private LuxPush() {}

    private static SharedPreferences store() {
        return ApplicationLoader.applicationContext.getSharedPreferences("lux_push", Context.MODE_PRIVATE);
    }

    // ---- the address

    /** Whether Google's own way cannot work because the app has no project there. */
    public static boolean isNeeded() {
        try {
            final FirebaseApp app = FirebaseApp.initializeApp(ApplicationLoader.applicationContext);
            return app == null || TextUtils.isEmpty(app.getOptions().getGcmSenderId()) || NO_PROJECT.equals(app.getOptions().getGcmSenderId());
        } catch (Throwable e) {
            return true;
        }
    }

    public static void connect() {
        Utilities.globalQueue.postRunnable(() -> ask(0));
    }

    /** The user asks: the row shows how it goes now, not that it worked yesterday. */
    public static void connectAgain() {
        setState(ASKED, null);
        connect();
    }

    private static void ask(int attempt) {
        try {
            final String channel = channel();
            final String mark = "0:" + channel;
            final Bundle data = new Bundle();
            data.putString("scope", "GCM");
            data.putString("sender", TELEGRAM_KEY);
            data.putString("subscription", TELEGRAM_KEY);
            data.putString("X-subscription", TELEGRAM_KEY);
            data.putString("subtype", "wp:" + channel);
            data.putString("X-subtype", "wp:" + channel);
            data.putString("kid", mark);
            new Rpc(ApplicationLoader.applicationContext).send(data).addOnCompleteListener(task -> {
                final Bundle result = task.isSuccessful() ? task.getResult() : null;
                final String token = result == null ? null : token(result.getString("registration_id"), mark);
                if (!TextUtils.isEmpty(token)) {
                    Log.i(TAG, "address received");
                    Utilities.globalQueue.postRunnable(() -> register(token));
                } else {
                    failed(attempt, result != null ? result.getString("error") : String.valueOf(task.getException()));
                }
            });
        } catch (Throwable e) {
            failed(attempt, e.toString());
        }
    }

    private static void failed(int attempt, String why) {
        Log.w(TAG, "no address: " + why);
        if (!works()) setState(NO_ADDRESS, why); // without internet the address of the last time is still good
        if (attempt < RETRY.length) {
            Utilities.globalQueue.postRunnable(() -> ask(attempt + 1), RETRY[attempt]);
        }
    }

    /** Google Play puts the mark of the question in front of the answer. */
    static String token(String id, String mark) {
        if (id == null) return null;
        if (id.startsWith(mark + ":")) return id.substring(mark.length() + 1);
        if (id.startsWith("|ID|")) {
            final int end = id.indexOf("|:");
            return end < 0 ? null : id.substring(end + 2);
        }
        return id;
    }

    private static void register(String token) {
        try {
            final LuxWebPush keys = keys();
            // Written by hand: the text has to stay the same, or Telegram takes it for another phone.
            final String subscription = "{\"endpoint\":\"" + ADDRESS + token + "\",\"expirationTime\":null,\"keys\":{\"p256dh\":\""
                    + LuxWebPush.encode(keys.publicPoint) + "\",\"auth\":\"" + LuxWebPush.encode(keys.auth) + "\"},\"vapid\":true}";
            if (!works()) setState(ASKED, null);
            PushListenerController.sendRegistrationToServer(PushListenerController.PUSH_TYPE_WEB, subscription);
        } catch (Throwable e) {
            failed(RETRY.length, e.toString());
        }
    }

    /** What Telegram said to the address. */
    public static void answered(String error) {
        Log.i(TAG, error == null ? "registered at Telegram" : "Telegram refused: " + error);
        setState(error == null ? WORKS : REFUSED, error);
    }

    private static synchronized String channel() {
        String channel = store().getString("channel", null);
        if (channel == null) {
            channel = UUID.randomUUID().toString();
            store().edit().putString("channel", channel).commit();
        }
        return channel;
    }

    private static synchronized LuxWebPush keys() throws GeneralSecurityException {
        final SharedPreferences store = store();
        final String mine = store.getString("private", null), point = store.getString("public", null), auth = store.getString("auth", null);
        if (mine != null && point != null && auth != null) {
            return new LuxWebPush(LuxWebPush.decode(mine), LuxWebPush.decode(point), LuxWebPush.decode(auth));
        }
        final LuxWebPush keys = LuxWebPush.generate();
        store.edit().putString("private", LuxWebPush.encode(keys.privateKey)).putString("public", LuxWebPush.encode(keys.publicPoint))
                .putString("auth", LuxWebPush.encode(keys.auth)).commit();
        return keys;
    }

    // ---- a message

    /** @return false when it did not come by this way */
    public static boolean receive(RemoteMessage message) {
        final byte[] body = message.getRawData();
        final Map<String, String> headers = message.getData();
        if (body == null && !headers.containsKey("crypto-key") && !headers.containsKey("content-encoding")) {
            return false;
        }
        final long now = System.currentTimeMillis(), sent = message.getSentTime();
        store().edit().putLong("last", now).putInt("count", store().getInt("count", 0) + 1).apply();
        String text = null;
        try {
            final byte[] plain = keys().decrypt(body == null ? new byte[0] : body,
                    headers.get("content-encoding"), headers.get("encryption"), headers.get("crypto-key"));
            text = new JSONObject(new String(plain, StandardCharsets.UTF_8)).optString("p", null);
        } catch (Throwable e) {
            Log.w(TAG, "not readable: " + e.getClass().getSimpleName());
        }
        Log.i(TAG, "message, priority " + message.getOriginalPriority() + " -> " + message.getPriority()
                + (sent > 0 ? ", on the way " + (now - sent) + " ms" : "") + (TextUtils.isEmpty(text) ? ", only a call" : ""));
        if (TextUtils.isEmpty(text)) {
            PushListenerController.wakeUp(); // LuxGram connects and takes the message itself
        } else {
            PushListenerController.processRemoteMessage(PushListenerController.PUSH_TYPE_WEB, text, sent > 0 ? sent : now);
        }
        return true;
    }

    // ---- the row in the settings

    private static boolean works() {
        return store().getInt("state", OFF) == WORKS;
    }

    private static void setState(int state, String why) {
        store().edit().putInt("state", state).putString("why", why).apply();
        AndroidUtilities.runOnUIThread(() -> {
            if (listener != null) listener.run();
        });
    }

    private static Runnable listener;

    public static void setListener(Runnable value) {
        listener = value;
    }

    public static String text() {
        final SharedPreferences store = store();
        final String why = store.getString("why", null);
        final long last = store.getLong("last", 0);
        switch (store.getInt("state", OFF)) {
            case WORKS:
                return t("Come through Google Play, LuxGram itself does not work in the background.",
                        "Приходят через Google Play, сам LuxGram в фоне не работает.") + (last == 0
                        ? t(" None has come yet.", " Пока ни одно не пришло.")
                        : t(" Last: ", " Последнее: ") + LocaleController.formatDateTime(last / 1000, true) + ".");
            case ASKED:
                return t("Connecting…", "Подключаю…");
            case NO_ADDRESS:
                return t("Not connected: Google Play did not give an address. Tap to try again.",
                        "Не подключены: Google Play не дал адрес. Нажми, чтобы попробовать ещё раз.") + reason(why);
            case REFUSED:
                return t("Not connected: Telegram refused the address. Tap to try again.",
                        "Не подключены: Telegram не принял адрес. Нажми, чтобы попробовать ещё раз.") + reason(why);
            default:
                return isNeeded()
                        ? t("Not connected yet. Tap to connect.", "Ещё не подключены. Нажми, чтобы подключить.")
                        : t("Come through Google Play.", "Приходят через Google Play.");
        }
    }

    private static String reason(String why) {
        return TextUtils.isEmpty(why) ? "" : " (" + (why.length() > 80 ? why.substring(0, 80) + "…" : why) + ")";
    }
}
