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

    /** The snow and the moving backgrounds: one step takes this long, and they stand still so long after the last touch. */
    static final int STEP = 41;
    static final long MOTION_AFTER = 12_000;

    /** Until the next common step, so everything that moves is drawn in the same frame and not each in its own. */
    static long untilStep() {
        return STEP - SystemClock.uptimeMillis() % STEP;
    }

    private static volatile long touched = SystemClock.uptimeMillis();
    private static final ReferenceList<Drawable> resting = new ReferenceList<>();

    /** True when the snow of Telegram itself has to stop: it was drawn again with every frame of the screen, without an end. */
    public static boolean motionless() {
        return SystemClock.uptimeMillis() - touched > MOTION_AFTER;
    }

    private static final java.util.ArrayList<java.lang.ref.WeakReference<android.view.View>> still = new java.util.ArrayList<>();

    /** Draws the view again at the next step. */
    public static void step(android.view.View view, Runnable before) {
        org.telegram.messenger.AndroidUtilities.runOnUIThread(() -> {
            before.run();
            view.invalidate();
        }, untilStep());
    }

    /** Draws the view again after the next touch. */
    public static void wait(android.view.View view) {
        for (java.lang.ref.WeakReference<android.view.View> one : still) {
            if (one.get() == view) return;
        }
        still.add(new java.lang.ref.WeakReference<>(view));
    }

    /** Every touch of the main window. */
    public static void touched(MotionEvent event) {
        if (!still.isEmpty()) {
            for (java.lang.ref.WeakReference<android.view.View> one : still) {
                final android.view.View view = one.get();
                if (view != null) view.invalidate();
            }
            still.clear();
        }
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
