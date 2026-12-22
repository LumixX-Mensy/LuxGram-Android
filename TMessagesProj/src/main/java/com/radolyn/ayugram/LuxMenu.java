/*
 * LuxGram. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

import android.content.Context;
import android.content.SharedPreferences;

import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.R;
import org.telegram.ui.ChatActivity;

import java.util.ArrayList;

/** Items of the menu of a message that can be hidden, in the order they have there. All are shown until the user hides them. */
public enum LuxMenu {

    BURN("menuBurn", R.drawable.lux_burn, 0, AyuStrings.MENU_BURN, AyuMessageMenu.OPTION_BURN),
    REPLY("menuReply", R.drawable.menu_reply, R.string.Reply, null, ChatActivity.OPTION_REPLY),
    COPY("menuCopy", R.drawable.msg_copy, R.string.Copy, null, ChatActivity.OPTION_COPY, ChatActivity.OPTION_COPY_PHONE_NUMBER),
    THREAD("menuThread", R.drawable.msg_viewreplies, R.string.ViewThread, null, ChatActivity.OPTION_VIEW_REPLIES_OR_THREAD, ChatActivity.OPTION_VIEW_IN_TOPIC),
    COPY_LINK("menuCopyLink", R.drawable.msg_link, R.string.CopyLink, null, ChatActivity.OPTION_COPY_LINK),
    COPY_PHOTO("menuCopyPhoto", R.drawable.msg_copy, 0, AyuStrings.MENU_COPY_PHOTO, AyuMessageMenu.OPTION_COPY_PHOTO),
    SAVE("menuSave", R.drawable.msg_gallery, R.string.SaveToGallery, null, ChatActivity.OPTION_SAVE_TO_GALLERY, ChatActivity.OPTION_SAVE_TO_GALLERY2,
            ChatActivity.OPTION_SAVE_TO_DOWNLOADS_OR_MUSIC, ChatActivity.OPTION_ADD_TO_GIFS, AyuMessageMenu.OPTION_ONCE_SAVE),
    SHARE("menuShare", R.drawable.msg_shareout, R.string.ShareFile, null, ChatActivity.OPTION_SHARE),
    STICKERS("menuStickers", R.drawable.msg_sticker, R.string.AddToStickers, null, ChatActivity.OPTION_ADD_TO_STICKERS_OR_MASKS,
            ChatActivity.OPTION_ADD_STICKER_TO_FAVORITES, ChatActivity.OPTION_DELETE_STICKER_FROM_FAVORITES),
    FORWARD("menuForward", R.drawable.msg_forward, R.string.Forward, null, ChatActivity.OPTION_FORWARD),
    PIN("menuPin", R.drawable.msg_pin, R.string.PinMessage, null, ChatActivity.OPTION_PIN, ChatActivity.OPTION_UNPIN),
    TRANSLATE("menuTranslate", R.drawable.msg_translate, R.string.TranslateMessage, null, ChatActivity.OPTION_TRANSLATE),
    EDIT("menuEdit", R.drawable.msg_edit, R.string.Edit, null, ChatActivity.OPTION_EDIT),
    REPORT("menuReport", R.drawable.msg_report, R.string.ReportChat, null, ChatActivity.OPTION_REPORT_CHAT),
    DELETE("menuDelete", R.drawable.msg_delete, R.string.Delete, null, ChatActivity.OPTION_DELETE),
    HISTORY("menuHistory", R.drawable.msg_recent, 0, AyuStrings.MENU_HISTORY, AyuMessageMenu.OPTION_HISTORY),
    READ_UNTIL("menuReadUntil", R.drawable.msg_markread, 0, AyuStrings.MENU_READ_UNTIL, AyuMessageMenu.OPTION_READ_UNTIL),
    DETAILS("menuDetails", R.drawable.msg_info, 0, AyuStrings.MENU_DETAILS, AyuMessageMenu.OPTION_DETAILS);

    private static final class Store {
        static final SharedPreferences preferences =
                ApplicationLoader.applicationContext.getSharedPreferences("ayuconfig", Context.MODE_PRIVATE);
    }

    private final String key;
    public final int icon;
    private final int name;
    private final String[] ownName;
    private final int[] options;
    public volatile boolean on;

    LuxMenu(String key, int icon, int name, String[] ownName, int... options) {
        this.key = key;
        this.icon = icon;
        this.name = name;
        this.ownName = ownName;
        this.options = options;
        this.on = Store.preferences.getBoolean(key, true);
    }

    static boolean has(String key) {
        for (LuxMenu item : values()) {
            if (item.key.equals(key)) return true;
        }
        return false;
    }

    /** The same words as in the menu itself. */
    public String title() {
        return name == 0 ? AyuStrings.get(ownName) : LocaleController.getString(name);
    }

    public void toggle() {
        on = !on;
        Store.preferences.edit().putBoolean(key, on).apply();
    }

    public static int shown() {
        int count = 0;
        for (LuxMenu item : values()) {
            if (item.on) count++;
        }
        return count;
    }

    public static void showAll() {
        final SharedPreferences.Editor editor = Store.preferences.edit();
        for (LuxMenu item : values()) {
            item.on = true;
            editor.remove(item.key);
        }
        editor.apply();
    }

    private static boolean isHidden(int option) {
        for (LuxMenu item : values()) {
            for (int own : item.options) {
                if (own == option) return !item.on;
            }
        }
        return false;
    }

    /** A message that is not sent yet, and an ad, keep their whole menu: there is no other way to cancel or repeat. */
    static void hide(MessageObject message, ArrayList<Integer> icons, ArrayList<CharSequence> items, ArrayList<Integer> options) {
        if (message == null || message.isSponsored() || !message.isSent() || message.isSendError()) {
            return;
        }
        for (int i = options.size() - 1; i >= 0; i--) {
            if (isHidden(options.get(i))) {
                options.remove(i);
                items.remove(i);
                icons.remove(i);
            }
        }
    }
}
