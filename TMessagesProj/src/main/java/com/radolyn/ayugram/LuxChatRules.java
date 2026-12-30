/*
 * LuxGram. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

import static com.radolyn.ayugram.LuxFragment.t;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * What is different in a single chat: its own ghost mode and its password. It stays on this phone: it is not in the file with
 * the settings, because the numbers of chats would be in it, and a reset does not touch it.
 */
public final class LuxChatRules {

    /** The ghost mode of the chat follows the common settings. */
    static final int COMMON = -1;
    static final int NEVER = 0;
    static final int ALWAYS = 1;

    private static final String GHOST = "ghost_", LOCK = "lock_";
    private static final int TRIES = 5;

    private static final Map<Long, Boolean> ghosts = new ConcurrentHashMap<>();
    private static final Map<Long, JSONObject> locks = new ConcurrentHashMap<>();
    /** Whose password was typed since the app was opened. */
    private static final Set<Long> opened = java.util.Collections.newSetFromMap(new ConcurrentHashMap<>());

    static {
        for (Map.Entry<String, ?> entry : store().getAll().entrySet()) {
            final String key = entry.getKey();
            try {
                if (key.startsWith(GHOST)) {
                    ghosts.put(Long.parseLong(key.substring(GHOST.length())), (Boolean) entry.getValue());
                } else if (key.startsWith(LOCK)) {
                    locks.put(Long.parseLong(key.substring(LOCK.length())), new JSONObject((String) entry.getValue()));
                }
            } catch (Exception e) {
                FileLog.e(e);
            }
        }
    }

    private LuxChatRules() {}

    private static SharedPreferences store() {
        return ApplicationLoader.applicationContext.getSharedPreferences("lux_chats", Context.MODE_PRIVATE);
    }

    public static String title() {
        return t("Ghost and password", "Призрак и пароль");
    }

    // ---- ghost mode. Being online is told to everybody at once, so it has no part here.

    static int ghost(long dialogId) {
        final Boolean own = ghosts.isEmpty() ? null : ghosts.get(dialogId);
        return own == null ? COMMON : own ? ALWAYS : NEVER;
    }

    static boolean anyGhost() {
        return !ghosts.isEmpty();
    }

    static void setGhost(long dialogId, int value) {
        if (value == COMMON) {
            ghosts.remove(dialogId);
            store().edit().remove(GHOST + dialogId).apply();
        } else {
            ghosts.put(dialogId, value == ALWAYS);
            store().edit().putBoolean(GHOST + dialogId, value == ALWAYS).apply();
        }
    }

    private static boolean hides(long dialogId, boolean common) {
        final int own = ghost(dialogId);
        return own == COMMON ? common : own == ALWAYS;
    }

    public static boolean hidesRead(long dialogId) {
        return hides(dialogId, !AyuConfig.sendReadPackets);
    }

    public static boolean hidesTyping(long dialogId) {
        return hides(dialogId, !AyuConfig.sendUploadProgress);
    }

    public static boolean hidesStories(long dialogId) {
        return hides(dialogId, !AyuConfig.sendReadStories);
    }

    // ---- passwords

    public static boolean hasPassword(long dialogId) {
        return !locks.isEmpty() && locks.containsKey(dialogId);
    }

    /** There is a password, and it has not been typed since the app was opened. */
    public static boolean isLocked(long dialogId) {
        return hasPassword(dialogId) && !opened.contains(dialogId);
    }

    /** Files of a closed chat are not shown among the downloads either. */
    public static void withoutLocked(java.util.ArrayList<org.telegram.messenger.MessageObject> messages) {
        if (!locks.isEmpty()) messages.removeIf(message -> isLocked(message.getDialogId()));
    }

    /** What stands in the list of chats and in a notification instead of the message. */
    public static String hidden() {
        return t("New message", "Новое сообщение");
    }

    public static String covered() {
        return t("Closed with a password", "Закрыто паролем");
    }

    /** The app went to the background. @return true when something was open */
    public static boolean lockAll() {
        final boolean any = !opened.isEmpty();
        opened.clear();
        return any;
    }

    /** Takes a noticeable moment, so not on the main thread. */
    static boolean setPassword(long dialogId, String password) {
        try {
            final byte[] salt = LuxSecret.salt();
            final JSONObject lock = new JSONObject();
            lock.put("salt", LuxSecret.text(salt));
            lock.put("rounds", LuxSecret.ROUNDS);
            lock.put("hash", LuxSecret.text(LuxSecret.derive(password, salt, LuxSecret.ROUNDS)));
            opened.add(dialogId); // whoever sets it is in the chat right now
            save(dialogId, lock);
            return true;
        } catch (Exception e) {
            FileLog.e(e);
            return false;
        }
    }

    static void removePassword(long dialogId) {
        locks.remove(dialogId);
        opened.remove(dialogId);
        store().edit().remove(LOCK + dialogId).commit();
    }

    private static void save(long dialogId, JSONObject lock) {
        locks.put(dialogId, lock);
        store().edit().putString(LOCK + dialogId, lock.toString()).commit();
    }

    /** Takes a noticeable moment, so not on the main thread. @return null when it is right, otherwise what to tell the user */
    static String open(long dialogId, String password) {
        final JSONObject lock = locks.get(dialogId);
        if (lock == null) return null;
        final long now = System.currentTimeMillis(), until = lock.optLong("until");
        if (until > now && until < now + 3_600_000) { // a clock that was turned back must not close the chat for years
            return pause((until - now + 999) / 1000);
        }
        try {
            final JSONObject next = new JSONObject(lock.toString());
            if (LuxSecret.same(LuxSecret.derive(password, LuxSecret.bytes(lock.getString("salt")), lock.getInt("rounds")), LuxSecret.bytes(lock.getString("hash")))) {
                next.remove("misses");
                next.remove("until");
                save(dialogId, next);
                opened.add(dialogId);
                return null;
            }
            final int misses = lock.optInt("misses") + 1;
            // The first pause is half a minute, every following one twice as long, up to half an hour.
            final long pause = misses < TRIES ? 0 : Math.min(1800, 30L << Math.min(10, misses - TRIES));
            next.put("misses", misses);
            next.put("until", pause == 0 ? 0 : now + pause * 1000);
            save(dialogId, next);
            return pause > 0 ? pause(pause) : t("Wrong password. Tries before a pause: ", "Неверный пароль. Попыток до паузы: ") + (TRIES - misses) + ".";
        } catch (Exception e) {
            FileLog.e(e);
            return t("Did not work. Try again.", "Не получилось. Попробуй ещё раз.");
        }
    }

    private static String pause(long seconds) {
        return t("Too many wrong tries. Wait ", "Слишком много неверных попыток. Подожди ")
                + (seconds < 60 ? seconds + t(" s", " сек.") : (seconds + 59) / 60 + t(" min", " мин."));
    }
}
