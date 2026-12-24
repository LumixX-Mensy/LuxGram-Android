/*
 * LuxGram. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;

import org.telegram.ui.Components.CubicBezierInterpolator;

import java.util.Locale;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

/**
 * How close a video message is while it is recorded. The mark on the line is 1×, to the left of it is the wide lens, if
 * the camera has one. Every part of the line makes the picture the same number of times larger, as in a camera.
 * With the smooth zoom it stands in the middle instead: the further it is pulled, the faster the picture comes closer or
 * goes away, and when it is let go it returns to the middle and the zoom stays.
 */
public final class LuxZoom extends LuxSlider {

    /** a tap on a picture goes to the next of these */
    private static final float[] PLACES = {0.6f, 1f, 2f, 3f, 5f, 10f};
    /** a smaller difference can't be seen */
    private static final float SAME = 0.005f;

    /** how fast the picture grows when it is pulled to the end: from 1× to 5× in a second */
    private static final float FASTEST = 1.6f;
    /** seconds it takes to pick up the speed and to lose it */
    private static final float INERTIA = 0.12f;

    private final Runnable changed;
    private final Glasses glasses;
    private boolean smooth;
    /** from -1, away as fast as it can, to 1 */
    private float pull;
    private float speed;
    private long tickedAt;
    private boolean ticking;
    private final Runnable tick = this::tick;
    private float value = 1f, least = 1f, most = 4f;
    private boolean pinched;
    private ValueAnimator glide;

    /** @param changed the user has moved the slider, see {@link #getValue()} */
    public LuxZoom(Context context, Runnable changed) {
        this(context, new Glasses(), changed);
    }

    private LuxZoom(Context context, Glasses glasses, Runnable changed) {
        super(context, glasses, AyuStrings.get(new String[]{"Zoom", "Зум"}));
        this.glasses = glasses;
        this.changed = changed;
    }

    /** How many times closer, 1 is what the camera shows itself. */
    public float getValue() {
        return value;
    }

    /** Another camera or a new recording. */
    public void reset() {
        stop();
        value = 1f;
        pinched = false;
        release();
        glasses.speed = smooth = org.telegram.utils.settings.SharedSettings.roundVideoSmoothZoom.get();
        invalidate();
    }

    private void pullTo(float wanted) {
        pull = Math.max(-1f, Math.min(1f, wanted));
        invalidate();
        if (ticking || pull == 0f) return;
        ticking = true;
        tickedAt = System.nanoTime();
        postOnAnimation(tick);
    }

    private void tick() {
        if (!ticking) return;
        final long now = System.nanoTime();
        final float seconds = Math.min(0.05f, (now - tickedAt) / 1_000_000_000f);
        tickedAt = now;
        final float wanted = pull * Math.abs(pull) * FASTEST;
        speed += (wanted - speed) * (1f - (float) Math.exp(-seconds / INERTIA));
        if (pull == 0f && Math.abs(speed) < 0.02f) {
            halt();
            return;
        }
        position = Math.max(Math.log(least), Math.min(Math.log(most), position + speed * seconds));
        change((float) Math.exp(position));
        postOnAnimation(tick);
    }

    /** the logarithm of the zoom; the shown value sticks to 1×, this one doesn't */
    private double position;

    private void halt() {
        ticking = false;
        speed = 0f;
        removeCallbacks(tick);
    }

    @Override
    protected void release() {
        super.release();
        pull = 0f;
    }

    @Override
    protected boolean isChanged() {
        return value != 1f;
    }

    /** What this camera can do, 1 and 1 when it has no zoom. */
    public void setRange(float least, float most) {
        this.least = Math.min(1f, least);
        this.most = Math.max(1f, most);
        invalidate();
    }

    /** Two fingers on the video do the same as the slider. */
    public void pinch(float value) {
        stop();
        pinched = true;
        change(Math.abs(value - 1f) < 0.04f ? 1f : value);
    }

    public void finishPinch() {
        pinched = false;
    }

    private void stop() {
        halt();
        if (glide != null) glide.cancel();
        glide = null;
    }

    /** The picture comes closer smoothly, it is in the video. */
    private void glideTo(float wanted) {
        stop();
        final float from = (float) Math.log(value), to = (float) Math.log(Math.max(least, Math.min(most, wanted)));
        final ValueAnimator animator = glide = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration((long) Math.min(600, 200 + 220 * Math.abs(to - from)));
        animator.setInterpolator(CubicBezierInterpolator.EASE_BOTH);
        animator.addUpdateListener(animation -> {
            if (animation != glide) return;
            final float part = (float) animation.getAnimatedValue();
            change((float) Math.exp(part == 1f ? to : from + (to - from) * part));
            if (part == 1f) glide = null;
        });
        animator.start();
    }

    private void change(float wanted) {
        final float limited = Math.max(least, Math.min(most, wanted)), now = Math.abs(limited - 1f) < SAME ? 1f : limited;
        if (now == value) return;
        value = now;
        invalidate();
        changed.run();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        stop();
    }

    @Override
    public void setActive(boolean value) {
        super.setActive(value);
        if (!value) stop();
    }

    @Override
    protected boolean isMoving() {
        return super.isMoving() || !smooth && (pinched || glide != null);
    }

    @Override
    protected float position() {
        return smooth ? 0.5f + pull / 2f : position(value, least, most);
    }

    @Override
    protected float origin() {
        return smooth ? 0.5f : position(1f, least, most);
    }

    @Override
    protected void moveTo(float position, boolean byTap) {
        if (smooth) {
            if (!byTap) {
                if (!ticking) {
                    stop();
                    this.position = Math.log(value);
                }
                pullTo(position * 2f - 1f);
            } else if (position == origin()) {
                glideTo(1f);
            } else {
                step(position > origin());
            }
            return;
        }
        final float wanted = position == origin() ? 1f : (float) (least * Math.pow(most / least, position));
        if (byTap) {
            glideTo(wanted);
        } else {
            stop();
            change(wanted);
        }
    }

    @Override
    protected void step(boolean more) {
        float wanted = more ? most : least;
        for (float place : PLACES) {
            if (more && place > value * 1.03f) wanted = Math.min(wanted, place);
            if (!more && place < value * 0.97f) wanted = Math.max(wanted, place);
        }
        glideTo(wanted);
    }

    @Override
    protected String label() {
        return label(value);
    }

    @Override
    protected boolean isSupported() {
        return most / least > 1.05f;
    }

    private static float position(float value, float least, float most) {
        return most <= least ? 0f : (float) (Math.log(value / least) / Math.log(most / least));
    }

    static String label(float value) {
        final String exact = String.format(Locale.US, "%.1f", value), number = exact.endsWith(".0") ? exact.substring(0, exact.length() - 2) : exact;
        return AyuStrings.get(new String[]{number, number.replace('.', ',')}) + "×";
    }

    /** A magnifying glass with a minus and one with a plus. */
    static final class Glasses extends Painter {

        private static final int BARS = 6;

        /** It shows how fast the picture comes closer, not how close it is. */
        boolean speed;

        /** Little bars, higher towards the ends, light up as far as it is pulled. */
        @Override
        protected void scale(Canvas canvas, float left, float track, float standard, float thumb, float cy, float alpha) {
            if (!speed) {
                super.scale(canvas, left, track, standard, thumb, cy, alpha);
                return;
            }
            final float pulled = thumb - standard, wide = dpf2(2.4f);
            for (int i = -BARS; i <= BARS; i++) {
                final float part = Math.abs(i) / (float) BARS, x = standard + (track / 2f - wide / 2f) * i / BARS;
                final float high = i == 0 ? dpf2(2.5f) : dpf2(2f + 6f * part);
                final float lit = i * pulled <= 0 ? 0f : Math.max(0f, Math.min(1f, (Math.abs(pulled) - Math.abs(x - standard)) / dpf2(7f) + 0.5f));
                fill(androidx.core.graphics.ColorUtils.blendARGB(WHITE, ACCENT, lit), (int) (0x66 + 0x99 * lit), alpha);
                canvas.drawRoundRect(x - wide / 2f, cy - high, x + wide / 2f, cy + high, wide / 2f, wide / 2f, paint);
            }
            final float strength = Math.min(1f, Math.abs(pulled) / (track / 2f)), half = dpf2(4.5f), high = dpf2(10f + 2f * strength);
            fill(androidx.core.graphics.ColorUtils.blendARGB(WHITE, ACCENT, strength), 0xFF, alpha);
            canvas.drawRoundRect(thumb - half, cy - high, thumb + half, cy + high, half, half, paint);
        }

        /** For the picture in the settings. */
        void draw(Canvas canvas, float cx, float cy, float value, float least, float most, float alpha) {
            if (speed) {
                draw(canvas, cx, cy, dp(WIDTH), 0.78f, 0.5f, label(value), value != 1f, alpha);
                return;
            }
            draw(canvas, cx, cy, dp(WIDTH), position(value, least, most), position(1f, least, most), label(value), value != 1f, alpha);
        }

        @Override
        protected void picture(Canvas canvas, float cx, float cy, boolean more, int color, float alpha) {
            final float radius = dpf2(more ? 5.6f : 4.6f), handle = dpf2(more ? 3.8f : 3f), sign = radius * 0.45f;
            final float x = cx - handle / 2.6f, y = cy - handle / 2.6f, corner = radius * 0.7071f;
            line(color, dpf2(1.6f), alpha);
            canvas.drawCircle(x, y, radius, paint);
            canvas.drawLine(x + corner, y + corner, x + corner + handle, y + corner + handle, paint);
            paint.setStrokeWidth(dpf2(1.4f));
            canvas.drawLine(x - sign, y, x + sign, y, paint);
            if (more) canvas.drawLine(x, y - sign, x, y + sign, paint);
        }
    }
}
