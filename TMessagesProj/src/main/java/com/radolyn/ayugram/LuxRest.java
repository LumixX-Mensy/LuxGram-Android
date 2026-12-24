/*
 * LuxGram. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.view.MotionEvent;

import org.telegram.messenger.utils.Choreographer60FpsContent;

import me.vkryl.core.reference.ReferenceList;

/**
 * The points that dance over hidden texts and photos draw the whole screen again with every step, for as long as one of them is
 * seen. So they dance slower, and stand still when nobody has touched the screen for a while: what is hidden stays hidden.
 */
public final class LuxRest {

    public static final int FPS = 20;
    private static final long AFTER = 6_000;

    private static volatile long touched = SystemClock.uptimeMillis();
    private static final ReferenceList<Drawable> resting = new ReferenceList<>();

    /** Every touch of the main window. */
    public static void touched(MotionEvent event) {
        final boolean rested = resting();
        touched = SystemClock.uptimeMillis();
        if (rested && !resting.isEmpty()) {
            for (Drawable drawable : resting) {
                drawable.invalidateSelf();
            }
            resting.clear();
        }
    }

    /** From any thread. */
    public static boolean resting() {
        return SystemClock.uptimeMillis() - touched > AFTER;
    }

    /**
     * Call when the drawable has been drawn.
     *
     * @param again draws it again, the drawable has to keep it
     * @return false when it stands still until the next touch
     */
    public static boolean next(Drawable drawable, Runnable again) {
        if (resting()) {
            resting.add(drawable);
            return false;
        }
        Choreographer60FpsContent.getInstance().addFrameCallbackOnce(again, FPS);
        return true;
    }
}
