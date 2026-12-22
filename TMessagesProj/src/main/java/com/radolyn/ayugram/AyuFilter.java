/*
 * AyuGram features ported to Telegram for Android 13.4.6.
 * Based on AyuGram4A (c) Radolyn, 2023. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

import android.text.TextUtils;

import org.telegram.messenger.FileLog;
import org.telegram.messenger.MessageObject;

import java.util.ArrayList;
import java.util.regex.Pattern;

/** Hides messages that match the user's regular expressions. The verdict is cached in the message. */
public final class AyuFilter {

    /** adapter view type of a hidden message: an empty view without height */
    public static final int VIEW_TYPE = 1338;

    private static volatile ArrayList<Pattern> patterns;
    private static volatile int version = 1;

    private AyuFilter() {}

    public static void invalidate() {
        patterns = null;
        version++;
    }

    public static boolean isValid(String regex) {
        try {
            Pattern.compile(regex);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private static ArrayList<Pattern> getPatterns() {
        ArrayList<Pattern> result = patterns;
        if (result == null) {
            result = new ArrayList<>();
            final int flags = Pattern.MULTILINE | (AyuConfig.regexFiltersCaseInsensitive ? Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE : 0);
            for (String regex : AyuConfig.getRegexFilters()) {
                try {
                    result.add(Pattern.compile(regex, flags));
                } catch (Exception e) {
                    FileLog.e(e);
                }
            }
            patterns = result;
        }
        return result;
    }

    public static boolean isFiltered(MessageObject message, MessageObject.GroupedMessages group, boolean isChannel) {
        if (!AyuConfig.regexFiltersEnabled || message == null || !isChannel && !AyuConfig.regexFiltersInChats) {
            return false;
        }
        if (group != null) {
            // an album is hidden as a whole
            for (int i = 0; i < group.messages.size(); i++) {
                if (isFiltered(group.messages.get(i))) {
                    return true;
                }
            }
        }
        return isFiltered(message);
    }

    private static boolean isFiltered(MessageObject message) {
        if (message.messageOwner == null || message.isOutOwner() || message.isSponsored() || message.isDateObject) {
            return false;
        }
        final int currentVersion = version;
        if (message.ayuFilterVersion != currentVersion) {
            boolean filtered = false;
            final String text = message.messageOwner.message;
            if (!TextUtils.isEmpty(text)) {
                for (Pattern pattern : getPatterns()) {
                    if (pattern.matcher(text).find()) {
                        filtered = true;
                        break;
                    }
                }
            }
            message.ayuFiltered = filtered;
            message.ayuFilterVersion = currentVersion;
        }
        return message.ayuFiltered;
    }
}
