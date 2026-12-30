package com.radolyn.ayugram;

import static com.radolyn.ayugram.LuxFragment.t;

import androidx.collection.LongSparseArray;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.BuildConfig;
import org.telegram.messenger.R;
import org.telegram.messenger.browser.Browser;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.ShareAlert;

/**
 * The channel of LuxGram: rows in the settings to open it and to tell friends about it, and a tab after the folders for who wants it.
 * LUXGRAM_CHANNEL in local.properties can name another one.
 */
public final class LuxChannel {

    public static final String TITLE = "LuxGram";
    private static final String PAGE = "https://github.com/LumixX-Mensy";

    private LuxChannel() {}

    public static boolean exists() {
        return !BuildConfig.LUXGRAM_CHANNEL.isEmpty();
    }

    public static boolean hasTab() {
        return exists() && AyuConfig.channelTab;
    }

    /** A name of a channel and an invitation are both opened inside of the app. */
    public static void open(BaseFragment fragment) {
        if (fragment.getParentActivity() != null) {
            Browser.openUrl(fragment.getParentActivity(), BuildConfig.LUXGRAM_CHANNEL);
        }
    }

    /** Where the program itself lies, for the phone and for the computer. */
    public static void openPage(BaseFragment fragment) {
        if (fragment.getParentActivity() != null) {
            Browser.openUrl(fragment.getParentActivity(), PAGE);
        }
    }

    public static void copyLink(BaseFragment fragment) {
        if (AndroidUtilities.addToClipboard(BuildConfig.LUXGRAM_CHANNEL)) {
            BulletinFactory.of(fragment).createCopyLinkBulletin().show();
        }
    }

    /** The list of chats, with a button that copies the link. */
    public static void share(BaseFragment fragment) {
        if (fragment.getParentActivity() == null) return;
        final String text = t("LuxGram is Telegram with more features, free, for Android and Windows. Download it here: ",
                "LuxGram это Telegram с дополнительными функциями, бесплатно, для Android и Windows. Скачать можно здесь: ") + BuildConfig.LUXGRAM_CHANNEL;
        fragment.showDialog(new ShareAlert(fragment.getParentActivity(), null, text, false, BuildConfig.LUXGRAM_CHANNEL, false, fragment.getResourceProvider()) {
            @Override
            protected void onSend(LongSparseArray<TLRPC.Dialog> chats, int count, TLRPC.TL_forumTopic topic, boolean showToast) {
                BulletinFactory.of(fragment).createSimpleBulletin(R.raw.forward, t("The link is sent", "Ссылка отправлена")).show();
            }
        });
    }
}
