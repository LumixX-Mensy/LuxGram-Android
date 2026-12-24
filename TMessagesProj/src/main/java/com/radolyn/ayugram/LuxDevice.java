/*
 * LuxGram. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.text.TextUtils;

import org.telegram.messenger.ApplicationLoader;

/** What Telegram writes about this phone in the list of sessions. It stays on this phone: it is not in the file with the settings. */
public final class LuxDevice {

    static final String NAME = "name", SYSTEM = "system";
    static final int LONGEST = 64;

    private LuxDevice() {}

    private static SharedPreferences store() {
        return ApplicationLoader.applicationContext.getSharedPreferences("lux_device", Context.MODE_PRIVATE);
    }

    /** Empty while it is as it is. */
    static String own(String key) {
        return store().getString(key, "");
    }

    static void set(String key, String value) {
        store().edit().putString(key, value.trim()).commit();
    }

    static String real(String key) {
        return NAME.equals(key) ? Build.MANUFACTURER + " " + Build.MODEL : "SDK " + Build.VERSION.SDK_INT;
    }

    private static String or(String key, String real) {
        final String own = own(key);
        return TextUtils.isEmpty(own) ? real : own;
    }

    public static String name(String real) {
        return or(NAME, real);
    }

    public static String system(String real) {
        return or(SYSTEM, real);
    }
}
