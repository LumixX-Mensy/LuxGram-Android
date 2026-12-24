/*
 * LuxGram. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

import org.telegram.messenger.MessagesController;
import org.telegram.messenger.MessagesStorage;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.Theme;

/**
 * Folder tags for everyone. The server keeps them only for Premium, so without it the switch and the colours live on the phone.
 */
public final class LuxTags {

    private static final int FLAG_COLOR = 1 << 27;

    /** The server's word about the switch counts only with Premium: otherwise it would turn the tags off again. */
    public static boolean serverDecides(int account) {
        return UserConfig.getInstance(account).isRealPremium();
    }

    /** The colour of a folder that came from the server; without one the colour chosen on the phone stays. */
    public static int color(int account, TLRPC.DialogFilter remote, int saved) {
        if ((remote.flags & FLAG_COLOR) != 0) return remote.color;
        return serverDecides(account) ? -1 : saved;
    }

    /** Turns the tags on or off on the phone. When no folder has a colour yet, each gets its own. */
    public static void toggle(int account) {
        final MessagesController controller = MessagesController.getInstance(account);
        controller.setFolderTags(!controller.folderTags);
        if (controller.folderTags) {
            boolean coloured = false;
            for (MessagesController.DialogFilter filter : controller.dialogFilters) {
                coloured |= !filter.isDefault() && filter.color >= 0;
            }
            int next = 0;
            for (MessagesController.DialogFilter filter : controller.dialogFilters) {
                if (coloured || filter.isDefault()) continue;
                filter.color = next++ % Theme.keys_avatar_nameInMessage.length;
                MessagesStorage.getInstance(account).saveDialogFilter(filter, false, false);
            }
        }
        NotificationCenter.getInstance(account).postNotificationName(NotificationCenter.dialogFiltersUpdated);
    }
}
