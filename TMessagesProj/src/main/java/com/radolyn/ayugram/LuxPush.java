package com.radolyn.ayugram;

import static com.radolyn.ayugram.LuxFragment.t;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.Log;
import android.util.SparseArray;

import com.google.android.gms.cloudmessaging.Rpc;
import com.google.firebase.FirebaseApp;
import com.google.firebase.messaging.RemoteMessage;

import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.PushListenerController;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.Map;
import java.util.UUID;

/**
 * Messages for a closed LuxGram without an own project at Google.
 *
 * Google Play on the phone gives out an address for Web Push, the same thing a browser asks it for. Telegram sends
 * the message to that address, encrypted for the key of this phone, and Google Play wakes LuxGram up with it.
 * So there is no connection of LuxGram's own to keep open. With a real google-services.json the usual address of Google is taken.
 * Either way Telegram accepts the address only when the key of a Google project is uploaded for this app at my.telegram.org.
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
        Boolean answer = needed;
        if (answer == null) {
            try {
                final FirebaseApp app = FirebaseApp.initializeApp(ApplicationLoader.applicationContext);
                answer = app == null || TextUtils.isEmpty(app.getOptions().getGcmSenderId()) || NO_PROJECT.equals(app.getOptions().getGcmSenderId());
            } catch (Throwable e) {
                answer = true;
            }
            needed = answer;
        }
        return answer;
    }

    private static volatile Boolean needed;

    public static void connect() {
        if (isNeeded()) {
            Utilities.globalQueue.postRunnable(() -> ask(0));
        } else {
            PushListenerController.GooglePushListenerServiceProvider.INSTANCE.onRequestPushToken();
        }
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

    /** What Telegram said to the address of one account. One that was refused must not hide behind another that was not. */
    public static void answered(int account, String error) {
        Log.i(TAG, "account " + account + (error == null ? ": registered at Telegram" : ": Telegram refused: " + error));
        synchronized (refused) {
            if (error == null) {
                refused.remove(account);
            } else {
                refused.put(account, error);
            }
            for (int a = refused.size() - 1; a >= 0; a--) {
                if (!UserConfig.getInstance(refused.keyAt(a)).isClientActivated()) refused.removeAt(a);
            }
            setState(refused.size() == 0 ? WORKS : REFUSED, refused.size() == 0 ? null : refused.valueAt(0));
        }
    }

    private static final SparseArray<String> refused = new SparseArray<>();

    // ---- a key of its own for each account

    /** Made of the common key, so nothing more has to be kept. */
    public static byte[] secret(int account) {
        final byte[] common = SharedConfig.pushAuthKey;
        final long user = UserConfig.getInstance(account).getClientUserId();
        if (common == null || user == 0) {
            return common;
        }
        try {
            final MessageDigest digest = MessageDigest.getInstance("SHA-256");
            final byte[] key = new byte[256];
            for (int part = 0; part < 8; part++) {
                digest.update(common);
                for (int i = 0; i < 8; i++) {
                    digest.update((byte) (user >>> (8 * i)));
                }
                digest.update((byte) part);
                System.arraycopy(digest.digest(), 0, key, part * 32, 32);
            }
            return key;
        } catch (GeneralSecurityException e) {
            return common;
        }
    }

    /** @return the account whose key a message was locked with, -1 when it is none of them */
    public static int accountOf(byte[] keyId) {
        for (int a = 0; a < UserConfig.MAX_ACCOUNT_COUNT; a++) {
            if (!UserConfig.getInstance(a).isClientActivated()) continue;
            final byte[] key = secret(a);
            if (key == null) continue;
            final byte[] hash = Utilities.computeSHA1(key);
            boolean same = true;
            for (int i = 0; i < 8; i++) {
                same &= hash[hash.length - 8 + i] == keyId[i];
            }
            if (same) return a;
        }
        return -1;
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
        final long now = System.currentTimeMillis(), sent = message.getSentTime();
        store().edit().putLong("last", now).putInt("count", store().getInt("count", 0) + 1).apply();
        if (body == null && !headers.containsKey("crypto-key") && !headers.containsKey("content-encoding")) {
            Log.i(TAG, "message of Google's usual way, priority " + message.getOriginalPriority() + " -> " + message.getPriority()
                    + (sent > 0 ? ", on the way " + (now - sent) + " ms" : ""));
            return false;
        }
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

    static boolean works() {
        return store().getInt("state", OFF) == WORKS;
    }

    private static void setState(int state, String why) {
        final boolean worked = works();
        store().edit().putInt("state", state).putString("why", why).apply();
        AndroidUtilities.runOnUIThread(() -> {
            if (worked != works()) LuxWatch.plan(); // with Google's way LuxGram does not have to look itself, and the other way round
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
                return (UserConfig.getActivatedAccountsCount() > 1
                        ? t("Not connected for all accounts: Telegram refused the address. Tap to try again.",
                        "Подключены не для всех аккаунтов: Telegram не принял адрес. Нажми, чтобы попробовать ещё раз.")
                        : t("Not connected: Telegram refused the address. Tap to try again.",
                        "Не подключены: Telegram не принял адрес. Нажми, чтобы попробовать ещё раз.")) + reason(why);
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
