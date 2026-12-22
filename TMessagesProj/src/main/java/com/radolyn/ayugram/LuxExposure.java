/*
 * LuxGram. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

import android.content.Context;
import android.graphics.Canvas;

import java.util.Locale;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

/**
 * The light of a video message while it is recorded. To the left the camera takes less light, so a lamp or a window
 * is no longer a white spot; to the right a dark picture gets brighter. In the middle the camera decides itself.
 */
public final class LuxExposure extends LuxSlider {

    /** what a tap on one of the suns adds */
    private static final float STEP = 0.2f;

    private final Runnable changed;
    private float value, stops = 2f;
    private boolean supported = true;

    /** @param changed the user has moved the slider, see {@link #getValue()} */
    public LuxExposure(Context context, Runnable changed) {
        super(context, new Suns(), AyuStrings.get(new String[]{"Exposure", "Яркость съёмки"}));
        this.changed = changed;
    }

    /** From -1, the darkest, to 1, the brightest. */
    public float getValue() {
        return value;
    }

    /** Another camera or a new recording: the camera decides itself again. */
    public void reset() {
        value = 0f;
        release();
        invalidate();
    }

    /** @param value how many times twice darker or brighter this camera can go; 0 when it cannot */
    public void setStops(float value) {
        supported = value > 0.1f;
        if (supported) stops = value;
        invalidate();
    }

    private void change(float wanted) {
        final float now = Math.abs(wanted) < 0.05f ? 0f : Math.max(-1f, Math.min(1f, wanted));
        if (now == value) return;
        value = now;
        invalidate();
        changed.run();
    }

    @Override
    protected float position() {
        return (value + 1f) / 2f;
    }

    @Override
    protected float origin() {
        return 0.5f;
    }

    @Override
    protected void moveTo(float position, boolean byTap) {
        change(position * 2f - 1f);
    }

    @Override
    protected void step(boolean more) {
        change(value + (more ? STEP : -STEP));
    }

    @Override
    protected String label() {
        return label(value, stops);
    }

    @Override
    protected boolean isSupported() {
        return supported;
    }

    static String label(float value, float stops) {
        if (value == 0f) return AyuStrings.get(new String[]{"Auto", "Авто"});
        final String number = String.format(Locale.US, "%.1f", Math.abs(value) * stops);
        return (value < 0 ? "−" : "+") + AyuStrings.get(new String[]{number, number.replace('.', ',')});
    }

    /** A small sun on the left, a big one on the right. */
    static final class Suns extends Painter {

        /** For the picture in the settings. */
        void draw(Canvas canvas, float cx, float cy, float value, float stops, float alpha) {
            draw(canvas, cx, cy, dp(WIDTH), (value + 1f) / 2f, 0.5f, label(value, stops), value != 0f, alpha);
        }

        @Override
        protected void picture(Canvas canvas, float cx, float cy, boolean more, int color, float alpha) {
            final float body = dpf2(more ? 4f : 2.6f), reach = dpf2(more ? 8f : 5.2f), ray = dpf2(more ? 2.6f : 1.3f);
            fill(color, 0xFF, alpha);
            canvas.drawCircle(cx, cy, body, paint);
            line(color, dpf2(1.5f), alpha);
            for (int i = 0; i < 8; i++) {
                final double angle = Math.PI * i / 4;
                final float dx = (float) Math.cos(angle), dy = (float) Math.sin(angle);
                canvas.drawLine(cx + dx * (reach - ray + dpf2(1)), cy + dy * (reach - ray + dpf2(1)), cx + dx * (reach + dpf2(1)), cy + dy * (reach + dpf2(1)), paint);
            }
        }
    }
}
