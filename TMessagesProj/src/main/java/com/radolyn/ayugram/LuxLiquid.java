/*
 * LuxGram. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.LiteMode;
import org.telegram.ui.ActionBar.Theme;

/**
 * Liquid glass over any style: the panels of Telegram get see-through, their edges shine and the mark of the bottom tabs
 * becomes a drop, see {@link LuxLens}. The style "Liquid glass" has all this without the switch.
 */
public final class LuxLiquid {

    static final String CLEAR = "liquidClear";
    private static final String ADDED_FLAGS = "luxStyleFlags";
    public static final int CLEAR_DEFAULT = 62;

    private static final class Store {
        static final SharedPreferences preferences =
                ApplicationLoader.applicationContext.getSharedPreferences("ayuconfig", Context.MODE_PRIVATE);
    }

    /** How clear the glass is, in percent. */
    private static volatile int clear = Store.preferences.getInt(CLEAR, CLEAR_DEFAULT);

    private LuxLiquid() {}

    public static boolean on() {
        return ExtraOption.LIQUID_GLASS.on || LuxScene.glass();
    }

    public static int clear() {
        return clear;
    }

    static void setClear(int value) {
        clear = value;
        Store.preferences.edit().putInt(CLEAR, value).apply();
    }

    /** The lens of Telegram's own glass comes with the switch or with the style and leaves with them, unless it had been on before. */
    static void sync(boolean style) {
        final int added = Store.preferences.getInt(ADDED_FLAGS, 0);
        if (style || ExtraOption.LIQUID_GLASS.on) {
            final int missing = (LiteMode.FLAG_LIQUID_GLASS | LiteMode.FLAG_CHAT_BLUR) & ~LiteMode.getValue(true);
            if (missing != 0) {
                LiteMode.toggleFlag(missing, true);
                Store.preferences.edit().putInt(ADDED_FLAGS, added | missing).apply();
            }
        } else if (added != 0) {
            LiteMode.toggleFlag(added, false);
            Store.preferences.edit().remove(ADDED_FLAGS).apply();
        }
    }

    /** The colour poured into a panel of blurred glass: much thinner than Telegram has it. */
    public static int tint(int color) {
        final int alpha = Color.alpha(color);
        if (!on() || alpha == 0 || alpha == 255) {
            return color;
        }
        final int most = 0xB0 + (0x20 - 0xB0) * clear / 100;
        return ColorUtils.setAlphaComponent(ColorUtils.blendARGB(color | 0xFF000000, 0xFFFFFFFF, 0.10f), Math.min(alpha, most));
    }

    /** The rim of a glass panel. The grey line that light themes have below stays: white alone can't be seen on white. */
    public static int rim(int color, boolean top) {
        if (color == 0 || !on()) {
            return color;
        }
        return top ? 0x73FFFFFF : (color & 0xFFFFFF) == 0 ? color : 0x33FFFFFF;
    }

    /** What a popup menu is filled with where no style gives it a colour. */
    static int menu(boolean blind) {
        final int color = Theme.getColor(Theme.key_actionBarDefaultSubmenuBackground);
        // text lies on it, so it is never as clear as a panel
        return ColorUtils.setAlphaComponent(color, blind ? 0xF2 : Math.max(0x80, 0xD8 - clear));
    }
}
