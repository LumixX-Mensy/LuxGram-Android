/*
 * LuxGram. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.TextUtils;
import android.text.style.ReplacementSpan;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.MessagesStorage;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_account;

import java.util.HashSet;
import java.util.Set;

/**
 * The sign of LuxGram next to the name of those who switched it on. Telegram has no place for it, so they carry an invisible mark at
 * the end of the name and of the bio. Other apps show both the way they were.
 */
public final class LuxBadge {

    private static final String MARK = "\u2063\u2064\u2063";
    private static final int NAME_LIMIT = 64, BIO_LIMIT = 70, PREMIUM_BIO_LIMIT = 140;
    private static final String KEY = "people";

    private static final class Store {
        static final SharedPreferences preferences =
                ApplicationLoader.applicationContext.getSharedPreferences("luxbadge", Context.MODE_PRIVATE);
        /** Those with the mark in the bio. A contact has the name this user gave, there is no mark in it. */
        static final Set<String> people = new HashSet<>(preferences.getStringSet(KEY, new HashSet<>()));
    }

    private LuxBadge() {
    }

    private static boolean marked(String text) {
        return text != null && text.contains(MARK);
    }

    private static String without(String text) {
        return text == null ? "" : text.replace("\u2063", "").replace("\u2064", "");
    }

    private static String with(String text, int limit) {
        final String plain = without(text);
        return plain.isEmpty() || plain.length() + MARK.length() > limit ? plain : plain + MARK;
    }

    private static boolean carries(TLRPC.User user) {
        return marked(user.last_name) || marked(user.first_name);
    }

    public static boolean shows(TLRPC.User user) {
        if (user == null || user.bot || user.deleted || !ExtraOption.SHOW_BADGES.on) return false;
        if (carries(user)) return true;
        synchronized (Store.people) {
            return !Store.people.isEmpty() && Store.people.contains(String.valueOf(user.id));
        }
    }

    /** The bio of a person has arrived. */
    public static void learn(int account, long userId, String about) {
        final boolean marked = marked(about);
        synchronized (Store.people) {
            final String id = String.valueOf(userId);
            if (!(marked ? Store.people.add(id) : Store.people.remove(id))) return;
            Store.preferences.edit().putStringSet(KEY, new HashSet<>(Store.people)).apply();
        }
        AndroidUtilities.runOnUIThread(() -> refresh(account));
    }

    private static void refresh(int account) {
        NotificationCenter.getInstance(account).postNotificationName(NotificationCenter.updateInterfaces, MessagesController.UPDATE_MASK_NAME);
    }

    // ---- this account

    static boolean isOn(int account) {
        final TLRPC.User user = UserConfig.getInstance(account).getCurrentUser();
        return user != null && carries(user);
    }

    /** Puts the mark at the end of the name and of the bio of this account or takes it away. False when Telegram refused. */
    static void turn(int account, boolean on, Utilities.Callback<Boolean> done) {
        final UserConfig config = UserConfig.getInstance(account);
        final TLRPC.User self = config.getCurrentUser();
        if (self == null) {
            done.run(false);
            return;
        }
        String first = without(self.first_name), last = without(self.last_name);
        if (on && last.isEmpty()) {
            first = with(first, NAME_LIMIT);
        } else if (on) {
            last = with(last, NAME_LIMIT);
        }
        final TL_account.updateProfile request = new TL_account.updateProfile();
        request.flags = 3;
        request.first_name = first;
        request.last_name = last;
        final TLRPC.UserFull full = MessagesController.getInstance(account).getUserFull(self.id);
        if (full != null && !TextUtils.isEmpty(full.about)) {
            final String about = on ? with(full.about, config.isRealPremium() ? PREMIUM_BIO_LIMIT : BIO_LIMIT) : without(full.about);
            if (!about.equals(full.about)) {
                request.flags |= 4;
                request.about = about;
            }
        }
        ConnectionsManager.getInstance(account).sendRequest(request, (response, error) -> AndroidUtilities.runOnUIThread(() -> {
            if (error != null) {
                done.run(false);
                return;
            }
            final TLRPC.User shown = MessagesController.getInstance(account).getUser(self.id);
            for (TLRPC.User user : new TLRPC.User[]{self, shown}) {
                if (user == null) continue;
                user.first_name = request.first_name;
                user.last_name = request.last_name;
            }
            config.saveConfig(true);
            if (request.about != null) {
                full.about = request.about;
                MessagesStorage.getInstance(account).updateUserInfo(full, false);
            }
            NotificationCenter.getInstance(account).postNotificationName(NotificationCenter.mainUserInfoChanged);
            refresh(account);
            done.run(true);
        }), ConnectionsManager.RequestFlagFailOnServerErrors);
    }

    // ---- next to a name

    public static CharSequence add(CharSequence name, TLRPC.User user) {
        return add(name, user, null, 0);
    }

    /** The name with the sign behind it. A long name is cut before the sign when the paint and the width are given. */
    public static CharSequence add(CharSequence name, TLRPC.User user, TextPaint paint, float width) {
        if (TextUtils.isEmpty(name) || !shows(user)) return name;
        final Sign sign = new Sign();
        CharSequence text = name;
        if (paint != null) {
            text = TextUtils.ellipsize(name, paint, Math.max(0, width - sign.width(paint)), TextUtils.TruncateAt.END);
        }
        final SpannableStringBuilder result = new SpannableStringBuilder(text);
        final int start = result.length();
        result.append(" ");
        result.setSpan(sign, start, result.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return result;
    }

    private static final class Sign extends ReplacementSpan {

        private final Drawable icon = ApplicationLoader.applicationContext.getDrawable(R.drawable.lux_badge);

        int width(Paint paint) {
            return Math.round(paint.getTextSize() * 1.36f);
        }

        @Override
        public int getSize(Paint paint, CharSequence text, int start, int end, Paint.FontMetricsInt metrics) {
            return width(paint);
        }

        @Override
        public void draw(Canvas canvas, CharSequence text, int start, int end, float x, int top, int y, int bottom, Paint paint) {
            if (icon == null) return;
            final float size = paint.getTextSize() * 1.1f;
            final float left = x + width(paint) - size;
            // The middle of a capital letter.
            final float middle = y - paint.getTextSize() * 0.355f;
            icon.setBounds(Math.round(left), Math.round(middle - size / 2f), Math.round(left + size), Math.round(middle + size / 2f));
            icon.setAlpha(paint.getAlpha());
            icon.draw(canvas);
        }
    }
}
