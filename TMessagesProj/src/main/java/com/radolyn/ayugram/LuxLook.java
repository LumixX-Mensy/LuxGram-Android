/*
 * LuxGram. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.drawable.Drawable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.ReplacementSpan;

import androidx.core.content.ContextCompat;

import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;

import java.util.ArrayList;

/** What the options change on the screen. Called while drawing, so nothing here reads files or allocates without need. */
public final class LuxLook {

    /** 100 is a circle, 0 is a square. */
    public static volatile int avatarCorners = preferences().getInt("avatarCorners", 100);

    /** By the answers of DELETED_COLOR; the first is the colour of the time. */
    static final int[] MARK_COLORS = {0, 0xFFFF3B30, 0xFFFF9500, 0xFFFF2D75, 0xFFAF52DE, 0xFF2F7CF6, 0xFFB3261E, 0xFF5856D6};
    /** How they stand in the settings. */
    static final int[] MARK_ORDER = {0, 1, 6, 2, 3, 4, 7, 5};
    /** Takes the room of one letter; an icon is drawn over it. */
    private static final String ICON_PLACE = "\u2003 ";
    private static final float DELETED_ALPHA = 0.55f;
    private static final float BURNT_ALPHA = 0.6f;

    private static boolean storiesConfirmed;

    private LuxLook() {}

    private static SharedPreferences preferences() {
        return ApplicationLoader.applicationContext.getSharedPreferences("ayuconfig", Context.MODE_PRIVATE);
    }

    public static void setAvatarCorners(int value) {
        avatarCorners = value;
        preferences().edit().putInt("avatarCorners", value).apply();
    }

    // ---- messages

    /** The icon of an answer of DELETED_MARK, 0 for the word and for none. */
    static int markIcon(int answer) {
        switch (answer) {
            case 1: return R.drawable.lux_mark_trash;
            case 2: return R.drawable.lux_mark_cross;
            case 4: return R.drawable.lux_settings_ghost;
            default: return 0;
        }
    }

    /** In front of the time of a deleted message. */
    public static String deletedMark() {
        switch (LuxChoice.DELETED_MARK.value) {
            case 0: return AyuStrings.get(AyuStrings.DELETED) + " ";
            case 3: return "";
            default: return ICON_PLACE;
        }
    }

    /** In front of the time of a disappearing photo that was opened. */
    public static String burntMark() {
        return ICON_PLACE + AyuStrings.get(AyuStrings.BURNT) + " ";
    }

    public static CharSequence colorDeletedMark(MessageObject message, CharSequence time) {
        if (time != null && LuxOnce.burnt(message)) {
            final int at = time.toString().indexOf(burntMark());
            if (at >= 0) {
                final SpannableString result = new SpannableString(time);
                result.setSpan(new MarkSpan(R.drawable.lux_mark_burn, 0xFFFF9500), at, at + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                return result;
            }
        }
        if (time == null || message == null || message.messageOwner == null || !message.messageOwner.ayuDeleted) {
            return time;
        }
        final int color = MARK_COLORS[LuxChoice.DELETED_COLOR.value], icon = markIcon(LuxChoice.DELETED_MARK.value);
        final String mark = deletedMark();
        final int start = mark.isEmpty() || color == 0 && icon == 0 ? -1 : time.toString().indexOf(mark);
        if (start < 0) {
            return time;
        }
        final SpannableString result = new SpannableString(time);
        result.setSpan(icon == 0 ? new ForegroundColorSpan(color) : new MarkSpan(icon, color),
                start, start + mark.length() - 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return result;
    }

    /** An icon exactly as wide as the letter it stands for, so that the measured width of the time stays right. */
    private static final class MarkSpan extends ReplacementSpan {

        private final Drawable icon;
        private final int color;
        private int drawnColor;

        MarkSpan(int icon, int color) {
            this.icon = ContextCompat.getDrawable(ApplicationLoader.applicationContext, icon).mutate();
            this.color = color;
        }

        @Override
        public int getSize(Paint paint, CharSequence text, int start, int end, Paint.FontMetricsInt metrics) {
            if (metrics != null) {
                paint.getFontMetricsInt(metrics);
            }
            return Math.round(paint.measureText(text, start, end));
        }

        @Override
        public void draw(Canvas canvas, CharSequence text, int start, int end, float x, int top, int y, int bottom, Paint paint) {
            final int current = color == 0 ? paint.getColor() : Theme.multAlpha(color, paint.getAlpha() / 255f);
            if (current != drawnColor) {
                drawnColor = current;
                icon.setColorFilter(new PorterDuffColorFilter(current | 0xFF000000, PorterDuff.Mode.SRC_IN));
                icon.setAlpha(current >>> 24);
            }
            final float size = paint.getTextSize() * 1.12f;
            final float left = x + (getSize(paint, text, start, end, null) - size) / 2f - size * 0.04f;
            final float middle = y - paint.getTextSize() * 0.36f;
            icon.setBounds(Math.round(left), Math.round(middle - size / 2f), Math.round(left + size), Math.round(middle + size / 2f));
            icon.draw(canvas);
        }
    }

    public static float messageAlpha(MessageObject message) {
        if (LuxOnce.burnt(message)) {
            return BURNT_ALPHA;
        }
        return ExtraOption.DELETED_FADED.on && message != null && message.messageOwner != null && message.messageOwner.ayuDeleted
                ? DELETED_ALPHA : 1f;
    }

    public static String editedLabel() {
        return ExtraOption.EDITED_ICON.on ? "\u270E" : LocaleController.getString(R.string.EditedMessage);
    }

    /** What follows a mention picked from the list. */
    public static String afterMention() {
        return ExtraOption.MENTION_COMMA.on ? ", " : " ";
    }

    public static boolean notify(boolean notify, long dialogId) {
        switch (LuxChoice.SILENT.value) {
            case 1:
                final int own = LuxChatRules.ghost(dialogId);
                return notify && !(own == LuxChatRules.COMMON ? AyuConfig.isGhostModeActive() : own == LuxChatRules.ALWAYS);
            case 2: return false;
            default: return notify;
        }
    }

    // ---- profile

    /** @return null when the usual text should be shown */
    public static String relativeOnline(long date) {
        if (!ExtraOption.RELATIVE_ONLINE.on) {
            return null;
        }
        final long passed = ConnectionsManager.getInstance(UserConfig.selectedAccount).getCurrentTime() - date;
        if (passed < 0 || passed >= 24 * 60 * 60) {
            return null;
        }
        if (passed < 60) {
            return AyuStrings.get(AyuStrings.SEEN_NOW);
        }
        return passed < 60 * 60
                ? String.format(AyuStrings.get(AyuStrings.SEEN_MINUTES), passed / 60)
                : String.format(AyuStrings.get(AyuStrings.SEEN_HOURS), passed / 3600);
    }

    // ---- stories

    /**
     * Asks once before the stories of other people are opened while their authors would see it.
     * @return true when the question is on the screen: `open` is called after the answer
     */
    public static boolean askBeforeStories(Context context, int account, ArrayList<Long> peers, Runnable open) {
        if (!ExtraOption.STORIES_ASK.on || !AyuConfig.sendReadStories
                || peers != null && peers.size() == 1 && LuxChatRules.ghost(peers.get(0)) != LuxChatRules.COMMON) { // decided for this person already
            return false;
        }
        if (storiesConfirmed) {
            storiesConfirmed = false;
            return false;
        }
        if (peers != null && peers.size() == 1 && peers.get(0) == UserConfig.getInstance(account).getClientUserId()) {
            return false;
        }
        new AlertDialog.Builder(context)
                .setTitle(AyuStrings.get(AyuStrings.STORIES_ASK_TITLE))
                .setMessage(AyuStrings.get(AyuStrings.STORIES_ASK_TEXT))
                .setPositiveButton(AyuStrings.get(AyuStrings.STORIES_ASK_HIDDEN), (dialog, which) -> {
                    AyuConfig.setSendReadStories(false);
                    open.run();
                })
                .setNegativeButton(AyuStrings.get(AyuStrings.STORIES_ASK_USUAL), (dialog, which) -> {
                    storiesConfirmed = true;
                    open.run();
                })
                .show();
        return true;
    }

    /**
     * A round avatar for a notification: the person's own colour and initials.
     * Used when the real photo is not cached, so the app icon never appears instead of the sender.
     */
    public static android.graphics.Bitmap notificationAvatar(long dialogId, String name) {
        try {
            int size = org.telegram.messenger.AndroidUtilities.dp(54);
            if (size <= 0) {
                size = 108;
            }
            org.telegram.ui.Components.AvatarDrawable avatarDrawable = new org.telegram.ui.Components.AvatarDrawable();
            avatarDrawable.setAlwaysCircle();
            avatarDrawable.setInfo(dialogId, name, null);
            android.graphics.Bitmap bitmap = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bitmap);
            avatarDrawable.setBounds(0, 0, size, size);
            avatarDrawable.draw(canvas);
            return bitmap;
        } catch (Throwable e) {
            return null;
        }
    }
}
