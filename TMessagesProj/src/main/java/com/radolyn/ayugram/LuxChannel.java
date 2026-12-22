package com.radolyn.ayugram;

import org.telegram.messenger.BuildConfig;
import org.telegram.messenger.browser.Browser;
import org.telegram.ui.ActionBar.BaseFragment;

/**
 * The channel of LuxGram: a tab after the folders and a row in the settings.
 * Without LUXGRAM_CHANNEL in local.properties there is neither.
 */
public final class LuxChannel {

    public static final String TITLE = "LuxGram";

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
}
