/*
 * LuxGram. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.util.TypedValue;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.R;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.ActionBarMenuItem;
import org.telegram.ui.ActionBar.ActionBarMenuSubItem;
import org.telegram.ui.ActionBar.ActionBarPopupWindow;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;

import java.io.File;
import java.util.ArrayList;
import java.util.Objects;

/**
 * In which quality photos are looked at. Telegram's servers keep every photo in several sizes, and the viewer always takes the
 * largest one; here the user chooses. A video has a choice only when the server has several files of it, else its menu says
 * what there is.
 */
public final class LuxQuality {

    private static final SharedPreferences preferences = ApplicationLoader.applicationContext.getSharedPreferences("ayuconfig", Context.MODE_PRIVATE);
    private static final String KEY = "luxPhotoSide";
    /** The longer side a photo may have, 0 for the best there is. */
    private static int side = preferences.getInt(KEY, 0);

    private static String tr(String en, String ru) {
        return AyuStrings.get(new String[]{en, ru});
    }

    private static int side(TLRPC.PhotoSize size) {
        return Math.max(size.w, size.h);
    }

    /** Only photos of messages: those that disappear and live photos keep their own way. */
    public static boolean has(MessageObject message) {
        if (message == null || message.messageOwner == null || message.isLivePhoto() || message.isGif()) {
            return false;
        }
        final TLRPC.MessageMedia media = MessageObject.getMedia(message.messageOwner);
        return media instanceof TLRPC.TL_messageMediaPhoto && media.photo != null && media.ttl_seconds == 0 && message.photoThumbs != null && !sizes(message).isEmpty();
    }

    /** What the server has of it, the largest first. */
    private static ArrayList<TLRPC.PhotoSize> sizes(MessageObject message) {
        final ArrayList<TLRPC.PhotoSize> result = new ArrayList<>();
        for (TLRPC.PhotoSize size : message.photoThumbs) {
            if (size == null || size.location == null || size instanceof TLRPC.TL_photoStrippedSize || size instanceof TLRPC.TL_photoPathSize
                    || size instanceof TLRPC.TL_photoSizeEmpty || size.location.dc_id == Integer.MIN_VALUE || side(size) < 200) {
                continue;
            }
            int at = 0;
            while (at < result.size() && side(result.get(at)) > side(size)) {
                at++;
            }
            if (at == result.size() || side(result.get(at)) != side(size)) {
                result.add(at, size);
            }
        }
        return result;
    }

    /** The size the viewer shows, null when it is to choose as always. */
    public static TLRPC.PhotoSize shown(MessageObject message) {
        if (side == 0 || !has(message)) {
            return null;
        }
        final ArrayList<TLRPC.PhotoSize> sizes = sizes(message);
        for (TLRPC.PhotoSize size : sizes) {
            if (side(size) <= side) {
                return size;
            }
        }
        return sizes.get(sizes.size() - 1);
    }

    /** The file of what is shown. */
    public static File file(int account, MessageObject message) {
        final TLRPC.PhotoSize size = shown(message);
        return size == null ? FileLoader.getInstance(account).getPathToMessage(message.messageOwner) : FileLoader.getInstance(account).getPathToAttach(size, false);
    }

    /** The file for saving and sharing: the best one if it is here already, else what is shown. */
    public static File best(int account, MessageObject message) {
        final File file = FileLoader.getInstance(account).getPathToMessage(message.messageOwner);
        return file != null && file.exists() ? file : file(account, message);
    }

    /** A few letters for the button. */
    public static String label(MessageObject message) {
        if (!has(message)) {
            return "";
        }
        final TLRPC.PhotoSize shown = shown(message);
        final int now = side(shown == null ? sizes(message).get(0) : shown);
        return now >= 2000 ? "HD" : String.valueOf(now);
    }

    private static String name(int side) {
        return side >= 2000 ? tr("Highest", "Максимум") : side >= 1200 ? tr("High", "Высокое")
                : side >= 700 ? tr("Medium", "Среднее") : tr("Low", "Низкое");
    }

    private static CharSequence title(String name, String detail) {
        final SpannableStringBuilder title = new SpannableStringBuilder(name).append(" ");
        final int start = title.length();
        title.append(detail);
        title.setSpan(new ForegroundColorSpan(0x80FFFFFF), start, title.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return title;
    }

    private static String weight(long size) {
        return size <= 0 ? "" : AndroidUtilities.formatFileSize(size);
    }

    /** Fills the menu for a photo. */
    public static void fill(LinearLayout layout, MessageObject message, Runnable changed) {
        layout.removeAllViews();
        if (!has(message)) {
            return;
        }
        header(layout, tr("Photo quality", "Качество фото"));
        final ArrayList<TLRPC.PhotoSize> sizes = sizes(message);
        final TLRPC.PhotoSize best = sizes.get(0), shown = shown(message);
        row(layout, title(tr("Auto", "Авто"), tr("the best", "лучшее")), weight(best.size), side == 0, () -> choose(0, changed));
        for (TLRPC.PhotoSize size : sizes) {
            row(layout, title(name(side(size)), size.w + "×" + size.h), weight(size.size), size == shown, () -> choose(side(size), changed));
        }
        note(layout, tr("Remembered for all photos. A smaller one opens faster and uses less data.", "Запомнится для всех фото. Чем меньше, тем быстрее откроется и меньше трафика."));
    }

    /** Fills the menu for a video of which there is one file only. */
    public static void fillSingle(LinearLayout layout, MessageObject message) {
        final TLRPC.Document document = message == null ? null : message.getDocument();
        final int lines = lines(document);
        final Long id = lines == 0 ? null : document.id;
        if (Objects.equals(layout.getTag(), id)) {
            return; // the player asks for it again and again
        }
        layout.setTag(id);
        layout.removeAllViews();
        if (lines == 0) {
            return;
        }
        header(layout, tr("Video quality", "Качество видео"));
        row(layout, title(tr("Original", "Оригинал"), lines + "p"), weight(document.size), true, null);
        note(layout, tr("Telegram has this video in one quality only.", "Это видео есть в Telegram только в одном качестве."));
        final ActionBarPopupWindow.GapView gap = new ActionBarPopupWindow.GapView(layout.getContext(), null, Theme.key_actionBarDefaultSubmenuSeparator);
        gap.setTag(R.id.fit_width_tag, 1);
        gap.setColor(0xff181818);
        layout.addView(gap, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 8));
    }

    public static String labelSingle(MessageObject message) {
        final int lines = lines(message == null ? null : message.getDocument());
        return lines == 0 ? "" : lines >= 2000 ? "4K" : lines >= 700 ? "HD" : lines + "p";
    }

    private static int lines(TLRPC.Document document) {
        if (document != null) {
            for (TLRPC.DocumentAttribute attribute : document.attributes) {
                if (attribute instanceof TLRPC.TL_documentAttributeVideo) {
                    return Math.min(attribute.w, attribute.h);
                }
            }
        }
        return 0;
    }

    private static void choose(int value, Runnable changed) {
        side = value;
        preferences.edit().putInt(KEY, value).apply();
        changed.run();
    }

    private static void header(LinearLayout layout, String text) {
        final TextView view = new TextView(layout.getContext());
        view.setText(text);
        view.setTypeface(AndroidUtilities.bold());
        view.setPadding(dp(16), dp(9), dp(16), dp(8));
        view.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        view.setTextColor(0xFFFFFFFF);
        layout.addView(view, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
    }

    private static void row(LinearLayout layout, CharSequence title, String weight, boolean checked, Runnable click) {
        final ActionBarMenuSubItem item = ActionBarMenuItem.addItem(layout, 0, title, true, null);
        item.setSubtext(weight);
        item.setChecked(checked);
        item.setColors(0xfffafafa, 0xfffafafa);
        item.setSubtextColor(0x80FFFFFF);
        item.setSelectorColor(0x0fffffff);
        if (click != null) {
            item.setOnClickListener(view -> click.run());
        }
    }

    private static void note(LinearLayout layout, String text) {
        final TextView view = new TextView(layout.getContext());
        view.setText(text);
        view.setMaxWidth(dp(230));
        view.setPadding(dp(16), dp(6), dp(16), dp(12));
        view.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
        view.setTextColor(0x80FFFFFF);
        layout.addView(view, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));
    }
}
