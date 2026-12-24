/*
 * LuxGram. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.UserConfig;

import java.util.HashSet;
import java.util.Set;

/**
 * The local Premium: {@link UserConfig#isPremium()} says yes, so the locks of the app itself open. Whatever goes through the
 * server asks {@link UserConfig#isRealPremium()}. Folders that the server refuses live on this phone.
 */
public final class LuxPremium {

    private static final int MANY = 100;

    private LuxPremium() {}

    public static int limit(int usual) {
        return ExtraOption.LOCAL_PREMIUM.on ? Math.max(usual, MANY) : usual;
    }

    private static String key(int account) {
        return "luxLocalFolders" + UserConfig.getInstance(account).getClientUserId();
    }

    private static Set<String> folders(int account) {
        return MessagesController.getGlobalMainSettings().getStringSet(key(account), new HashSet<>());
    }

    public static synchronized boolean isLocalFolder(int account, int id) {
        return folders(account).contains(Integer.toString(id));
    }

    /** @param local the server didn't take this folder */
    public static synchronized void folder(int account, int id, boolean local) {
        final Set<String> kept = new HashSet<>(folders(account));
        if (local ? kept.add(Integer.toString(id)) : kept.remove(Integer.toString(id))) {
            MessagesController.getGlobalMainSettings().edit().putStringSet(key(account), kept).apply();
        }
    }

    static void changed() {
        for (int account = 0; account < UserConfig.MAX_ACCOUNT_COUNT; account++) {
            final UserConfig config = UserConfig.getInstance(account);
            if (!config.isClientActivated()) continue;
            final MessagesController controller = MessagesController.getInstance(account);
            controller.updatePremium(config.isPremium());
            NotificationCenter.getInstance(account).postNotificationName(NotificationCenter.currentUserPremiumStatusChanged);
            NotificationCenter.getInstance(account).postNotificationName(NotificationCenter.dialogFiltersUpdated);
        }
        NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.premiumStatusChangedGlobal);
    }
}
