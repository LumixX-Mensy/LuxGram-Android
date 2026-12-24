/*
 * LuxGram. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RenderEffect;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.media.AudioAttributes;
import android.os.Build;
import android.os.VibrationAttributes;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.AnimationUtils;
import android.widget.FrameLayout;

import androidx.annotation.RequiresApi;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;

import java.lang.ref.WeakReference;

/**
 * Another account comes with Santa: he flies over the screen in his sleigh and pulls an arc of liquid glass by the hand. Before the arc is
 * the old account, behind it the new one, which is alive already. For a moment nothing is seen yet and the old account goes on
 * living; then a picture of it is taken and the account changes under it. The snow of the style falls over all of it and never stops.
 */
public final class LuxSleigh extends View {

    /** The flight was drawn for a second and a half, it goes by this much faster. */
    private static final float SPEED = 1.3f;
    /** For so long nothing happens: what was moving when the user touched the screen comes to rest. */
    private static final float PAUSE = 0.10f;
    /** A frame that comes late moves the sleigh on by no more than this: it goes slower for a moment, but doesn't jump. */
    private static final int LONGEST = 24;
    /** The sleigh shakes the phone in the hand four times: when, and how strongly. */
    private static final float[][] SHAKES = {{0.07f, 0.62f}, {0.40f, 0.80f}, {0.73f, 0.78f}, {1.08f, 1}};

    /** What is going on: nothing yet, one frame for the picture, the first frames of the new account under it, the flight. */
    private static final int WAIT = 0, CATCH = 1, COVER = 2, FLY = 3;

    private static WeakReference<LuxSleigh> shown;

    private final Activity activity;
    private final View screen, snow;
    private final float unit;
    private final LuxSanta santa;
    private Runnable change;
    private int state = WAIT, covered;
    private long last;
    private float at = -PAUSE;
    private Bitmap old;
    private Object glass;
    private final Path arc = new Path(), back = new Path();
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Runnable step = this::step, late = this::finish;

    /**
     * @param snow what falls over the whole app and goes on falling over the sleigh
     * @param change shows the other account; it always runs, before the sleigh comes or at once when there is no sleigh
     */
    public static void show(Activity activity, FrameLayout over, View snow, Runnable change) {
        final LuxSleigh before = shown == null ? null : shown.get();
        if (before != null) {
            before.finish();
        }
        if (ExtraOption.SLEIGH.on && SharedConfig.animationsEnabled() && ValueAnimator.areAnimatorsEnabled() && over != null && over.isAttachedToWindow() && over.getWidth() > 0) {
            final LuxSleigh sleigh = new LuxSleigh(activity, over, snow, change);
            over.addView(sleigh, snow == null ? -1 : over.indexOfChild(snow), new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            shown = new WeakReference<>(sleigh);
            sleigh.postOnAnimation(sleigh.step);
            AndroidUtilities.runOnUIThread(sleigh.late, 3500); // no frames come when the app has gone to the background
            shake(activity);
        } else {
            change.run();
        }
    }

    private LuxSleigh(Activity activity, FrameLayout over, View snow, Runnable change) {
        super(activity);
        this.activity = activity;
        this.screen = over.getChildAt(0);
        this.snow = snow;
        this.change = change;
        // on a tablet Santa is larger, but not as much as the screen is
        unit = Math.min(over.getWidth(), over.getHeight()) / 360f / Math.max(1, Math.min(over.getWidth(), over.getHeight()) / AndroidUtilities.density / 520f);
        santa = new LuxSanta(over.getWidth() / unit, over.getHeight() / unit);
        line.setStyle(Paint.Style.STROKE);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    private void step() {
        if (!isAttachedToWindow()) {
            return;
        }
        final long now = AnimationUtils.currentAnimationTimeMillis();
        final float passed = last == 0 ? 0 : Math.min(LONGEST, now - last) * SPEED / 1000f;
        last = now;
        switch (state) {
            case WAIT:
                at = Math.min(0, at + passed);
                if (at >= 0) { // this one frame is without the snow, the next one takes the picture of it
                    state = CATCH;
                    if (snow != null) snow.setVisibility(INVISIBLE);
                }
                break;
            case CATCH:
                takeOld();
                if (snow != null) snow.setVisibility(VISIBLE);
                if (old == null) { // no memory for the picture: the account just changes
                    finish();
                    return;
                }
                state = COVER;
                cover();
                run();
                break;
            case COVER: // the new account makes itself ready under the picture of the old one
                if (++covered >= 3) state = FLY;
                break;
            case FLY:
                at += passed;
                cover();
                break;
        }
        if (at >= LuxSanta.ALL) {
            finish();
            return;
        }
        invalidate();
        postOnAnimation(step);
    }

    private void takeOld() {
        try {
            old = AndroidUtilities.getBitmapFromWindow(activity.getWindow());
            if (old == null && getParent() instanceof View) {
                old = AndroidUtilities.snapshotView((View) getParent());
            }
            if (old != null && Build.VERSION.SDK_INT >= 33) {
                glass = new Glass(new BitmapShader(old, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP), unit, getWidth() / unit, getHeight() / unit);
            }
        } catch (Throwable e) { // a phone that does not take the shader gets a plain arc
            FileLog.e(e);
        }
    }

    /** Puts the old account over the new one, as far as Santa has not pulled it away. */
    private void cover() {
        santa.course(at);
        if (Build.VERSION.SDK_INT >= 33 && glass != null && screen != null) {
            try {
                screen.setRenderEffect(at >= LuxSanta.DONE ? null : ((Glass) glass).at(santa));
            } catch (Throwable e) {
                FileLog.e(e);
                glass = null;
            }
        }
    }

    private void run() {
        final Runnable now = change;
        change = null;
        if (now != null) now.run();
    }

    private void finish() {
        AndroidUtilities.cancelRunOnUIThread(late);
        removeCallbacks(step);
        if (snow != null) snow.setVisibility(VISIBLE);
        if (Build.VERSION.SDK_INT >= 33 && glass != null && screen != null) {
            screen.setRenderEffect(null);
        }
        shown = null;
        if (getParent() instanceof ViewGroup) {
            ((ViewGroup) getParent()).removeView(this);
        }
        run();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        removeCallbacks(step);
    }

    /** The old account is about to go: a tap on it would open something that is gone in a moment. The new one takes taps at once. */
    @Override
    public boolean onTouchEvent(MotionEvent event) {
        return change != null;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (old == null) {
            return;
        }
        santa.course(at);
        if (glass == null && at < LuxSanta.DONE) {
            drawPlain(canvas);
        }
        if (at > 0) {
            canvas.save();
            canvas.scale(unit, unit);
            santa.draw(canvas, at);
            canvas.restore();
        }
    }

    /** For phones before Android 13: the same arc, but it only shines and doesn't bend what is under it. */
    private void drawPlain(Canvas canvas) {
        final float w = getWidth(), h = getHeight();
        if (santa.handX <= 0) {
            canvas.drawBitmap(old, 0, 0, null);
            return;
        }
        arc.rewind();
        for (int i = 0; i <= 40; i++) {
            final float y = h * i / 40, u = (y / unit - santa.handY) / (h / unit), x = (santa.handX - 24 - santa.sag * ((float) Math.sqrt(1 + 9 * u * u) - 1)) * unit;
            if (i == 0) {
                arc.moveTo(x, y);
            } else {
                arc.lineTo(x, y);
            }
        }
        back.set(arc);
        back.lineTo(w + 1, h);
        back.lineTo(w + 1, 0);
        back.close();
        canvas.save();
        canvas.clipPath(back);
        canvas.drawBitmap(old, 26 * santa.done * unit, 0, null);
        canvas.restore();
        final int[] colors = {0x24000000, 0x30DDEEFF, 0x30FFFFFF, 0xC0FFFFFF};
        final float[] widths = {84, 62, 40, 3};
        for (int i = 0; i < colors.length; i++) {
            line.setColor(colors[i]);
            line.setStrokeWidth(widths[i] * unit);
            canvas.drawPath(arc, line);
        }
    }

    @RequiresApi(33)
    private static final class Glass {

        private final RuntimeShader shader = new RuntimeShader(AndroidUtilities.readRes(R.raw.lux_sleigh));

        Glass(BitmapShader old, float unit, float w, float h) {
            shader.setInputShader("old", old);
            shader.setFloatUniform("unit", unit);
            shader.setFloatUniform("size", w, h);
        }

        RenderEffect at(LuxSanta santa) {
            shader.setFloatUniform("hand", santa.handX, santa.handY);
            shader.setFloatUniform("sag", santa.sag);
            shader.setFloatUniform("done", santa.done);
            return RenderEffect.createRuntimeShaderEffect(shader, "fresh");
        }
    }

    // ---- the phone in the hand

    /** The phone trembles a little, as if the sleigh went by in the hand. It obeys the setting of the phone for touches. */
    private static void shake(Context context) {
        try {
            final Vibrator vibrator = (Vibrator) context.getSystemService(Context.VIBRATOR_SERVICE);
            if (vibrator == null || !vibrator.hasVibrator()) {
                return;
            }
            VibrationEffect effect = null;
            if (Build.VERSION.SDK_INT >= 30 && vibrator.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_TICK)) {
                final VibrationEffect.Composition all = VibrationEffect.startComposition();
                int gap = 0;
                float before = 0;
                for (float[] shake : SHAKES) {
                    gap = (int) ((shake[0] - before) * 1000 / SPEED) + (before == 0 ? 0 : -190);
                    all.addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.70f * shake[1], Math.max(0, gap));
                    all.addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.45f * shake[1], 45);
                    all.addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.32f * shake[1], 45);
                    all.addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.20f * shake[1], 45);
                    before = shake[0];
                }
                effect = all.compose();
            } else if (Build.VERSION.SDK_INT >= 26 && vibrator.hasAmplitudeControl()) {
                final int[] on = {14, 10, 9, 8}, off = {38, 40, 42, 0};
                final float[] strong = {105, 66, 46, 30};
                final long[] times = new long[SHAKES.length * 8];
                final int[] levels = new int[times.length];
                float now = 0;
                for (int i = 0; i < SHAKES.length; i++) {
                    float moment = SHAKES[i][0] / SPEED;
                    for (int k = 0; k < 4; k++) {
                        final int n = i * 8 + k * 2;
                        times[n] = Math.max(1, Math.round((moment - now) * 1000));
                        times[n + 1] = on[k];
                        levels[n + 1] = Math.max(1, Math.round(strong[k] * SHAKES[i][1]));
                        now = moment + on[k] / 1000f;
                        moment = now + off[k] / 1000f;
                    }
                }
                effect = VibrationEffect.createWaveform(times, levels, -1);
            }
            if (effect == null) { // a simple motor would only buzz
                return;
            }
            if (Build.VERSION.SDK_INT >= 33) {
                vibrator.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH));
            } else {
                vibrator.vibrate(effect, new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION).build());
            }
        } catch (Throwable e) {
            FileLog.e(e);
        }
    }
}
