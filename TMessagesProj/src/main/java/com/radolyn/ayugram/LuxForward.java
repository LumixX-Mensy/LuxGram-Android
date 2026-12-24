/*
 * LuxGram. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

import static com.radolyn.ayugram.LuxFragment.t;

import android.content.Context;
import android.text.TextUtils;
import android.view.View;

import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagePreviewParams;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.ui.ActionBar.ActionBarMenuSubItem;
import org.telegram.ui.ActionBar.ActionBarPopupWindow;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.ItemOptions;
import org.telegram.ui.Components.LayoutHelper;

import java.util.ArrayList;

import static org.telegram.messenger.AndroidUtilities.dp;

/**
 * "Hide the sender's name" and "Hide the caption" in the menu of a held "Send" button. Telegram has them only in the
 * preview that opens from the panel over the text field.
 */
public final class LuxForward {

    private static final int NAME_ICON = R.drawable.msg_contacts_name, CAPTION_ICON = R.drawable.msg_photo_text_regular;

    private final ActionBarMenuSubItem name, caption;

    /** Two rows on top of a menu that is made once and opened many times. */
    public LuxForward(Context context, ActionBarPopupWindow.ActionBarPopupWindowLayout menu, Theme.ResourcesProvider resources) {
        name = new ActionBarMenuSubItem(context, true, false, resources);
        caption = new ActionBarMenuSubItem(context, false, false, resources);
        for (ActionBarMenuSubItem row : new ActionBarMenuSubItem[]{name, caption}) {
            row.setMinimumWidth(dp(196));
            row.setVisibility(View.GONE);
            menu.addView(row, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 48));
        }
    }

    /** The menu stays open after a tap: both can be chosen, and "Send" sends as always. */
    public void bind(int account, MessagePreviewParams params, Runnable changed) {
        final boolean shown = possible(account, params);
        name.setVisibility(shown ? View.VISIBLE : View.GONE);
        caption.setVisibility(shown && params.hasCaption ? View.VISIBLE : View.GONE);
        if (!shown) {
            return;
        }
        update(params);
        name.setOnClickListener(v -> {
            toggleName(params);
            update(params);
            if (changed != null) changed.run();
        });
        caption.setOnClickListener(v -> {
            toggleCaption(params);
            update(params);
            if (changed != null) changed.run();
        });
    }

    private void update(MessagePreviewParams params) {
        name.setTextAndIcon(nameText(params.hideForwardSendersName, params.multipleUsers), NAME_ICON);
        caption.setTextAndIcon(captionText(params.hideCaption), CAPTION_ICON);
    }

    /** The same two for a menu that closes after a tap. */
    public static void add(ItemOptions options, int account, MessagePreviewParams params, Runnable changed) {
        if (!possible(account, params)) {
            return;
        }
        options.add(NAME_ICON, nameText(params.hideForwardSendersName, params.multipleUsers), () -> {
            toggleName(params);
            changed.run();
        });
        if (params.hasCaption) {
            options.add(CAPTION_ICON, captionText(params.hideCaption), () -> {
                toggleCaption(params);
                changed.run();
            });
        }
    }

    /** And for several chats at once, where there is no preview yet. hide: [0] the name, [1] the caption. */
    public static void add(ItemOptions options, boolean[] hide, Runnable changed) {
        options.add(NAME_ICON, nameText(hide[0], false), () -> {
            hide[0] = !hide[0];
            hide[1] &= hide[0];
            changed.run();
        });
        options.add(CAPTION_ICON, captionText(hide[1]), () -> {
            hide[1] = !hide[1];
            hide[0] |= hide[1];
            changed.run();
        });
    }

    public static CharSequence state(boolean[] hide) {
        return hide[1] ? t("The name and the caption will not be sent", "Имя и подпись не отправятся")
                : hide[0] ? t("The sender's name will not be shown", "Имя отправителя не будет видно")
                : t("The sender's name will be shown", "Имя отправителя будет видно");
    }

    public static boolean hasCaption(ArrayList<MessageObject> messages) {
        if (messages != null) {
            for (MessageObject message : messages) {
                if (message != null && !TextUtils.isEmpty(message.caption)) return true;
            }
        }
        return false;
    }

    private static boolean possible(int account, MessagePreviewParams params) {
        if (params == null || params.isSecret || params.forwardMessages == null || params.forwardMessages.messages == null || params.forwardMessages.messages.isEmpty()) {
            return false;
        }
        if (!UserConfig.getInstance(account).isRealPremium()) {
            for (MessageObject message : params.forwardMessages.messages) {
                if (message.type == MessageObject.TYPE_ARTICLE) return false; // the server does not take such a copy
            }
        }
        return true;
    }

    /** A caption can't be hidden under a name that is shown: the server takes away both or the name alone. */
    private static void toggleName(MessagePreviewParams params) {
        params.hideForwardSendersName = !params.hideForwardSendersName;
        params.hideCaption &= params.hideForwardSendersName;
    }

    private static void toggleCaption(MessagePreviewParams params) {
        params.hideCaption = !params.hideCaption;
        params.hideForwardSendersName |= params.hideCaption;
    }

    private static CharSequence nameText(boolean hidden, boolean several) {
        return LocaleController.getString(hidden ? several ? R.string.ShowSenderNames : R.string.ShowSendersName
                : several ? R.string.HideSenderNames : R.string.HideSendersName);
    }

    private static CharSequence captionText(boolean hidden) {
        return LocaleController.getString(hidden ? R.string.ShowCaption : R.string.HideCaption);
    }
}
