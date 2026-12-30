/*
 * AyuGram features ported to Telegram for Android 13.4.6.
 * Based on AyuGram4A (c) Radolyn, 2023. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.SharedConfig;

import java.util.ArrayList;
import java.util.List;

/**
 * Settings only. Nothing here starts services, alarms or connections: background work stays the official client's.
 */
public final class AyuConfig {

    private static final SharedPreferences preferences =
            ApplicationLoader.applicationContext.getSharedPreferences("ayuconfig", Context.MODE_PRIVATE);

    // ghost mode
    public static volatile boolean sendReadPackets = preferences.getBoolean("sendReadPackets", true);
    public static volatile boolean sendOnlinePackets = preferences.getBoolean("sendOnlinePackets", true);
    public static volatile boolean sendUploadProgress = preferences.getBoolean("sendUploadProgress", true);
    public static volatile boolean sendReadStories = preferences.getBoolean("sendReadStories", true);
    public static volatile boolean markReadAfterSend = preferences.getBoolean("markReadAfterSend", true);

    // history
    public static volatile boolean saveDeletedMessages = preferences.getBoolean("saveDeletedMessages", true);
    public static volatile boolean saveMessagesHistory = preferences.getBoolean("saveMessagesHistory", true);

    // ads and filters
    public static volatile boolean disableAds = preferences.getBoolean("disableAds", true);
    public static volatile boolean regexFiltersEnabled = preferences.getBoolean("regexFiltersEnabled", false);
    public static volatile boolean regexFiltersInChats = preferences.getBoolean("regexFiltersInChats", false);
    public static volatile boolean regexFiltersCaseInsensitive = preferences.getBoolean("regexFiltersCaseInsensitive", true);

    // sending
    /** "OS": photos and videos leave the phone as the original file unless SD or HD is chosen. */
    public static volatile boolean sendOriginalQuality = preferences.getBoolean("sendOriginalQuality", true);

    /** The last choice made for a photo: 1 is "OS", 0 is SD or HD, -1 means that nothing was chosen since the setting above was changed. */
    private static volatile int photoOriginal = preferences.getInt("photoOriginal", -1);

    /** The date, the place and the name of the phone stay here, see {@link SafeMedia}. */
    public static volatile boolean removeMetadata = preferences.getBoolean("removeMetadata", true);

    /** Looks for a new LuxGram when the app is opened, see {@link LuxUpdate}. */
    public static volatile boolean checkUpdates = preferences.getBoolean("checkUpdates", true);

    /** The channel of LuxGram as the last tab above the chats, see {@link LuxChannel}. */
    public static volatile boolean channelTab = preferences.getBoolean("channelTab", false);

    private AyuConfig() {}

    private static boolean save(String key, boolean value) {
        preferences.edit().putBoolean(key, value).apply();
        return value;
    }

    public static boolean isGhostModeActive() {
        return !sendReadPackets && !sendOnlinePackets && !sendUploadProgress && !sendReadStories;
    }

    public static void setGhostMode(boolean enabled) {
        setSendReadPackets(!enabled);
        setSendOnlinePackets(!enabled);
        setSendUploadProgress(!enabled);
        setSendReadStories(!enabled);
    }

    /** One tap on the main screen: also takes the account offline at once, not at the next status update. */
    public static boolean toggleGhostMode() {
        final boolean enabled = !isGhostModeActive();
        setGhostMode(enabled);
        if (enabled) {
            AyuGhost.goOffline();
        }
        return enabled;
    }

    public static void setSendReadPackets(boolean value) { sendReadPackets = save("sendReadPackets", value); }
    public static void setSendOnlinePackets(boolean value) { sendOnlinePackets = save("sendOnlinePackets", value); }
    public static void setSendUploadProgress(boolean value) { sendUploadProgress = save("sendUploadProgress", value); }
    public static void setSendReadStories(boolean value) { sendReadStories = save("sendReadStories", value); }
    public static void setMarkReadAfterSend(boolean value) { markReadAfterSend = save("markReadAfterSend", value); }
    public static void setSaveDeletedMessages(boolean value) { saveDeletedMessages = save("saveDeletedMessages", value); }
    public static void setSaveMessagesHistory(boolean value) { saveMessagesHistory = save("saveMessagesHistory", value); }
    public static void setSendOriginalQuality(boolean value) {
        sendOriginalQuality = save("sendOriginalQuality", value);
        photoOriginal = -1;
        preferences.edit().remove("photoOriginal").apply();
    }

    /** Whether the next photo goes as the original file. */
    public static boolean isPhotoOriginal() {
        return photoOriginal < 0 ? sendOriginalQuality : photoOriginal == 1;
    }

    /** SD, HD or "OS" chosen for a photo: the next photos start with it. */
    public static void rememberPhotoQuality(boolean original, boolean high) {
        photoOriginal = original ? 1 : 0;
        preferences.edit().putInt("photoOriginal", photoOriginal).apply();
        if (!original) {
            SharedConfig.photoHighQualityDefault = high;
            ApplicationLoader.applicationContext.getSharedPreferences("mainconfig", Context.MODE_PRIVATE)
                    .edit().putBoolean("photoHighQualityDefault", high).apply();
        }
    }
    public static void setRemoveMetadata(boolean value) {
        removeMetadata = save("removeMetadata", value);
        SafeMedia.forgetSent(); // a file that has gone the other way is not used again
    }
    public static void setDisableAds(boolean value) { disableAds = save("disableAds", value); }
    public static void setCheckUpdates(boolean value) { checkUpdates = save("checkUpdates", value); }
    public static void setChannelTab(boolean value) { channelTab = save("channelTab", value); }

    public static void setRegexFiltersEnabled(boolean value) {
        regexFiltersEnabled = save("regexFiltersEnabled", value);
        AyuFilter.invalidate();
    }

    public static void setRegexFiltersInChats(boolean value) {
        regexFiltersInChats = save("regexFiltersInChats", value);
        AyuFilter.invalidate();
    }

    public static void setRegexFiltersCaseInsensitive(boolean value) {
        regexFiltersCaseInsensitive = save("regexFiltersCaseInsensitive", value);
        AyuFilter.invalidate();
    }

    public static ArrayList<String> getRegexFilters() {
        final ArrayList<String> result = new ArrayList<>();
        try {
            final JSONArray array = new JSONArray(preferences.getString("regexFilters", "[]"));
            for (int i = 0; i < array.length(); i++) {
                result.add(array.getString(i));
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
        return result;
    }

    public static void setRegexFilters(List<String> filters) {
        preferences.edit().putString("regexFilters", new JSONArray(filters).toString()).apply();
        AyuFilter.invalidate();
    }
}
