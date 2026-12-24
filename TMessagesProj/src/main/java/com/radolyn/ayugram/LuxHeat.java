/*
 * LuxGram. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

import android.content.Context;
import android.os.Build;
import android.os.PowerManager;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LiteMode;

/**
 * Takes the heavy effects away while the phone is warm. Android tells by itself when the heat changes, so nothing is
 * asked again and again. The settings of the user stay as they are: {@link LiteMode} only leaves these flags out.
 */
public final class LuxHeat {

    private static final int WARM = LiteMode.FLAG_LIQUID_GLASS;
    private static final int HOT = WARM | LiteMode.FLAG_CHAT_BLUR | LiteMode.FLAG_CHAT_BACKGROUND | LiteMode.FLAG_PARTICLES | LiteMode.FLAGS_ANIMATED_EMOJI;
    private static final int VERY_HOT = -1;

    private static final long BACK_AFTER = 60_000;

    /** What is off now. Read for every drawn thing, so it is a plain number. */
    private static volatile int off;
    private static int status;

    private LuxHeat() {}

    /** What stays of these flags now. */
    public static int leave(int flags) {
        return flags & ~off;
    }

    public static void start() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return;
        }
        try {
            final PowerManager power = (PowerManager) ApplicationLoader.applicationContext.getSystemService(Context.POWER_SERVICE);
            if (power != null) {
                power.addThermalStatusListener(value -> AndroidUtilities.runOnUIThread(() -> {
                    status = value;
                    refresh();
                }));
            }
        } catch (Throwable e) {
            FileLog.e(e);
        }
    }

    private static int wanted() {
        if (!ExtraOption.COOL_DOWN.on || Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || status < PowerManager.THERMAL_STATUS_LIGHT) return 0;
        return status == PowerManager.THERMAL_STATUS_LIGHT ? WARM : status == PowerManager.THERMAL_STATUS_MODERATE ? HOT : VERY_HOT;
    }

    private static final Runnable back = () -> set(wanted());

    /** Effects go at once and come back only when it stays cool for a while, or they would blink. */
    static void refresh() {
        AndroidUtilities.cancelRunOnUIThread(back);
        final int wanted = wanted();
        if ((wanted & ~off) != 0 || !ExtraOption.COOL_DOWN.on) {
            set(wanted);
        } else if (wanted != off) {
            AndroidUtilities.runOnUIThread(back, BACK_AFTER);
        }
    }

    private static void set(int value) {
        if (off != value) {
            final int before = LiteMode.getValue();
            off = value;
            LiteMode.onHeatChanged(before);
        }
    }
}
