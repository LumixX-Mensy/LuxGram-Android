/*
 * AyuGram features ported to Telegram for Android 13.4.6.
 * Based on AyuGram4A (c) Radolyn, 2023. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.StyleSpan;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ChatActivity;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/** AyuGram items of the message menu. */
public final class AyuMessageMenu {

    public static final int OPTION_HISTORY = 133801;
    public static final int OPTION_READ_UNTIL = 133803;
    public static final int OPTION_REMOVE = 133804;
    public static final int OPTION_COPY_PHOTO = 133805;
    public static final int OPTION_DETAILS = 133806;
    public static final int OPTION_BURN = 133807;
    public static final int OPTION_ONCE_SAVE = 133808;

    /** what still works for a message the server no longer has */
    private static final Set<Integer> LOCAL_OPTIONS = new HashSet<>(Arrays.asList(
        ChatActivity.OPTION_COPY,
        OPTION_COPY_PHOTO,
        OPTION_ONCE_SAVE,
        ChatActivity.OPTION_SAVE_TO_GALLERY,
        ChatActivity.OPTION_SAVE_TO_GALLERY2,
        ChatActivity.OPTION_SAVE_TO_DOWNLOADS_OR_MUSIC,
        ChatActivity.OPTION_SHARE
    ));

    private AyuMessageMenu() {}

    public static void fill(int account, MessageObject message, boolean usualChat, ArrayList<Integer> icons, ArrayList<CharSequence> items, ArrayList<Integer> options) {
        add(account, message, usualChat, icons, items, options);
        LuxMenu.hide(message, icons, items, options);
    }

    private static void add(int account, MessageObject message, boolean usualChat, ArrayList<Integer> icons, ArrayList<CharSequence> items, ArrayList<Integer> options) {
        if (!usualChat || message == null || message.messageOwner == null || message.isSponsored() || message.getId() <= 0) {
            return;
        }
        final boolean deleted = message.messageOwner.ayuDeleted;
        // the app offers saving only where the chat allows copying
        final int save = Math.max(options.indexOf(ChatActivity.OPTION_SAVE_TO_GALLERY), options.indexOf(ChatActivity.OPTION_SAVE_TO_GALLERY2));
        if (message.isPhoto() && save >= 0) {
            options.add(save, OPTION_COPY_PHOTO);
            items.add(save, AyuStrings.get(AyuStrings.MENU_COPY_PHOTO));
            icons.add(save, R.drawable.msg_copy);
        }
        if (LuxOnce.canSave(message)) {
            options.add(0, OPTION_ONCE_SAVE);
            items.add(0, LocaleController.getString(R.string.SaveToGallery));
            icons.add(0, R.drawable.msg_gallery);
        }
        if (LuxOnce.canBurn(message)) {
            options.add(0, OPTION_BURN);
            items.add(0, AyuStrings.get(AyuStrings.MENU_BURN));
            icons.add(0, R.drawable.lux_burn);
        }
        if (deleted) {
            for (int i = options.size() - 1; i >= 0; i--) {
                if (!LOCAL_OPTIONS.contains(options.get(i))) {
                    options.remove(i);
                    items.remove(i);
                    icons.remove(i);
                }
            }
        }
        if ((deleted || message.isEdited()) && !AyuHistory.getInstance().getRevisions(account, message.getDialogId(), message.getId()).isEmpty()) {
            options.add(OPTION_HISTORY);
            items.add(AyuStrings.get(AyuStrings.MENU_HISTORY));
            icons.add(R.drawable.msg_recent);
        }
        if (!deleted && LuxChatRules.hidesRead(message.getDialogId()) && !message.isOutOwner()) {
            options.add(OPTION_READ_UNTIL);
            items.add(AyuStrings.get(AyuStrings.MENU_READ_UNTIL));
            icons.add(R.drawable.msg_markread);
        }
        options.add(OPTION_DETAILS);
        items.add(AyuStrings.get(AyuStrings.MENU_DETAILS));
        icons.add(R.drawable.msg_info);
        if (deleted) {
            options.add(OPTION_REMOVE);
            items.add(AyuStrings.get(AyuStrings.MENU_REMOVE));
            icons.add(R.drawable.msg_delete);
        }
    }

    public static void showHistory(BaseFragment fragment, MessageObject message) {
        if (fragment.getParentActivity() == null) {
            return;
        }
        final SpannableStringBuilder text = new SpannableStringBuilder();
        for (AyuHistory.Revision revision : AyuHistory.getInstance().getRevisions(fragment.getCurrentAccount(), message.getDialogId(), message.getId())) {
            if (text.length() > 0) {
                text.append("\n\n");
            }
            final int start = text.length();
            text.append(LocaleController.formatDateTime(revision.date, true));
            text.setSpan(new StyleSpan(android.graphics.Typeface.BOLD), start, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            if (revision.media != null) {
                text.append("\n[").append(revision.media).append("]");
            }
            if (!TextUtils.isEmpty(revision.text)) {
                text.append("\n").append(revision.text);
            }
        }
        final AlertDialog.Builder builder = new AlertDialog.Builder(fragment.getParentActivity(), fragment.getResourceProvider());
        builder.setTitle(AyuStrings.get(AyuStrings.MENU_HISTORY));
        builder.setMessage(text);
        builder.setPositiveButton(LocaleController.getString(R.string.OK), null);
        builder.setNeutralButton(LocaleController.getString(R.string.Copy), (dialog, which) -> AndroidUtilities.addToClipboard(text.toString()));
        fragment.showDialog(builder.create());
    }
}
