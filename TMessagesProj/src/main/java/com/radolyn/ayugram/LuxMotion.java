/*
 * LuxGram. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;

import org.telegram.messenger.LiteMode;

import java.util.Random;

/**
 * The moving backgrounds, drawn over the whole app below the snow. To spare the battery 30 pictures a second are drawn and not
 * 120, and when nobody has touched the screen for a while it fades away and nothing is drawn at all.
 */
public class LuxMotion extends View {

    static final int OFF = 0, AURORA = 1, NEON = 2, OCEAN = 3, FIREFLIES = 4, STARDUST = 5, SAKURA = 6, GRID = 7;

    private static final int FRAME = 33;
    private static final long REST_AFTER = 45_000;
    private static final int[] AURORA_COLORS = {0x2DFFB3, 0x35C9FF, 0xA66BFF}, OCEAN_COLORS = {0x0F7BFF, 0x16D5E8, 0x1B4BD1};

    private final Random random = new Random();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF rect = new RectF();
    private float[] x = {}, y = {}, size = {}, turn = {}, age = {}, life = {};
    private Bitmap picture, light, frameA, frameB;
    private Shader fade;
    private int made = OFF, madeWidth, madeHeight;
    private long lastFrame, lastTouch, clock;
    private float shown;
    private boolean scheduled, focused = true;

    private final Runnable frame = () -> {
        scheduled = false;
        invalidate();
    };

    public LuxMotion(Context context) {
        super(context);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        setClickable(false);
        setFocusable(false);
        lastTouch = SystemClock.uptimeMillis();
        LuxChoice.MOTION.changed = this::wake;
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        removeCallbacks(frame);
        scheduled = false;
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        focused = hasFocus;
        if (hasFocus) wake();
    }

    /** Somebody is here: it moves on. */
    public void wake() {
        lastTouch = SystemClock.uptimeMillis();
        if (!scheduled && (kind() != OFF || made != OFF)) {
            invalidate();
        }
    }

    private static int kind() {
        return LiteMode.isPowerSaverApplied() || LuxHeat.leave(LiteMode.FLAG_CHAT_BACKGROUND) == 0 ? OFF : LuxChoice.MOTION.value;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        final int kind = kind(), width = getWidth(), height = getHeight();
        if (kind == OFF || width == 0 || height == 0) {
            forget();
            return;
        }
        final long now = SystemClock.uptimeMillis();
        final boolean resting = now - lastTouch > REST_AFTER;
        final long passed = lastFrame == 0 ? 0 : Math.min(100, now - lastFrame);
        lastFrame = now;
        clock += passed;
        final float seconds = passed / 1000f;
        if (made != kind || madeWidth != width || madeHeight != height) make(kind, width, height);
        shown = Math.max(0f, Math.min(1f, shown + (resting ? -seconds / 1.5f : seconds / 0.8f)));

        switch (kind) {
            case AURORA: drawLights(canvas, AURORA_COLORS, -0.05f); break;
            case OCEAN: drawLights(canvas, OCEAN_COLORS, 0.62f); drawParticles(canvas, kind, seconds); break;
            case NEON: drawFrame(canvas); break;
            case GRID: drawGrid(canvas); break;
            default: drawParticles(canvas, kind, seconds); break;
        }
        if (resting && shown == 0f) {
            lastFrame = 0; // it stands still until the next touch
            return;
        }
        if (focused && !scheduled) {
            scheduled = true;
            postDelayed(frame, FRAME);
        }
    }

    private void forget() {
        made = OFF;
        lastFrame = 0;
        shown = 0f;
        picture = light = frameA = frameB = null;
        fade = null;
    }

    private void make(int kind, int width, int height) {
        forget();
        made = kind;
        madeWidth = width;
        madeHeight = height;
        lastFrame = SystemClock.uptimeMillis();
        final float area = Math.min(2f, width * (float) height / (dpf2(400) * dpf2(850)));
        int count = 0;
        switch (kind) {
            case OCEAN: count = (int) (14 * area); picture = bubble(); break;
            case FIREFLIES: count = (int) (18 * area); picture = glow(dp(22)); break;
            case STARDUST: count = (int) (52 * area); picture = glow(dp(12)); break;
            case SAKURA: count = (int) (22 * area); picture = petal(); break;
            case NEON: frameA = outline(width, height, 0xFFFF2FD0); frameB = outline(width, height, 0xFF23E7FF); break;
            case GRID: fade = new LinearGradient(0, height * 0.64f, 0, height * 0.9f, 0x00FF4FD8, 0x66FF4FD8, Shader.TileMode.CLAMP); break;
        }
        if (kind == AURORA || kind == OCEAN) light = glow(256);
        x = new float[count];
        y = new float[count];
        size = new float[count];
        turn = new float[count];
        age = new float[count];
        life = new float[count];
        for (int i = 0; i < count; i++) start(i, kind, true);
    }

    private void start(int i, int kind, boolean anywhere) {
        final int width = madeWidth, height = madeHeight;
        x[i] = random.nextFloat() * width;
        turn[i] = random.nextFloat() * 6.28f;
        switch (kind) {
            case FIREFLIES:
                y[i] = height * (0.12f + 0.85f * random.nextFloat());
                size[i] = dpf2(4f + 5f * random.nextFloat());
                life[i] = 6f;
                break;
            case STARDUST:
                y[i] = random.nextFloat() * height;
                size[i] = dpf2(1f + 2f * random.nextFloat());
                life[i] = 3f + 2f * random.nextFloat();
                break;
            case SAKURA:
                x[i] = width * (0.05f + 1.25f * random.nextFloat());
                y[i] = anywhere ? random.nextFloat() * height : -dpf2(16);
                size[i] = dpf2(4f + 5f * random.nextFloat());
                life[i] = 1_000f; // until it has fallen
                break;
            default:
                y[i] = anywhere ? height * (0.5f + 0.5f * random.nextFloat()) : height + dpf2(12);
                size[i] = dpf2(2f + 7f * random.nextFloat());
                life[i] = 9f;
                break;
        }
        age[i] = anywhere && life[i] < 100f ? random.nextFloat() * life[i] : 0f;
    }

    private void drawParticles(Canvas canvas, int kind, float seconds) {
        for (int i = 0; i < x.length; i++) {
            age[i] += seconds;
            final float part = age[i] / life[i];
            float alpha;
            switch (kind) {
                case FIREFLIES:
                    turn[i] += seconds * (random.nextFloat() - 0.5f) * 3f;
                    x[i] += seconds * dpf2(14) * (float) Math.cos(turn[i]);
                    y[i] += seconds * dpf2(14) * (float) Math.sin(turn[i]);
                    alpha = (float) Math.sin(Math.PI * Math.min(1f, part));
                    break;
                case STARDUST:
                    y[i] -= seconds * dpf2(6);
                    alpha = 0.8f * (float) Math.sin(Math.PI * Math.min(1f, part));
                    break;
                case SAKURA:
                    turn[i] += seconds * (0.4f + size[i] / dpf2(9));
                    y[i] += seconds * dpf2(40 + 24 * size[i] / dpf2(9));
                    x[i] -= seconds * dpf2(14 + 8 * (float) Math.sin(turn[i]));
                    alpha = 0.85f;
                    break;
                default:
                    y[i] -= seconds * dpf2(30 + 26 * size[i] / dpf2(9));
                    x[i] += seconds * dpf2(6) * (float) Math.sin(turn[i] + age[i]);
                    alpha = 0.7f * (1f - Math.min(1f, part));
                    break;
            }
            if (part >= 1f || y[i] > madeHeight + dpf2(20) || y[i] < -dpf2(20)) {
                start(i, kind, false);
                continue;
            }
            paint.setAlpha((int) (255 * alpha * shown));
            rect.set(x[i] - size[i], y[i] - size[i], x[i] + size[i], y[i] + size[i]);
            if (kind == SAKURA) {
                canvas.save();
                canvas.rotate(turn[i] * 57f, x[i], y[i]);
                canvas.drawBitmap(picture, null, rect, paint);
                canvas.restore();
            } else {
                if (kind == FIREFLIES) paint.setColorFilter(yellow);
                canvas.drawBitmap(picture, null, rect, paint);
                paint.setColorFilter(null);
            }
        }
    }

    private static final PorterDuffColorFilter yellow = new PorterDuffColorFilter(0xFFFFE066, PorterDuff.Mode.SRC_IN);
    private final PorterDuffColorFilter[] tints = new PorterDuffColorFilter[3];
    private int[] tinted;

    private void drawLights(Canvas canvas, int[] colors, float top) {
        if (tinted != colors) {
            tinted = colors;
            for (int i = 0; i < 3; i++) tints[i] = new PorterDuffColorFilter(0xFF000000 | colors[i], PorterDuff.Mode.SRC_IN);
        }
        final float time = clock / 1000f;
        for (int i = 0; i < 3; i++) {
            final float period = 11f + 4f * i;
            final float cx = madeWidth * (0.5f + 0.42f * (i % 2 == 0 ? -1 : 1) * (float) Math.cos(Math.PI * time / period));
            final float cy = madeHeight * (top + 0.12f + 0.1f * i);
            final float half = madeHeight * 0.18f * (1f + 0.25f * (float) Math.sin(Math.PI * time / (period * 0.6f)));
            rect.set(cx - madeWidth * 0.75f, cy - half, cx + madeWidth * 0.75f, cy + half);
            paint.setColorFilter(tints[i]);
            paint.setAlpha((int) (255 * 0.2f * shown));
            canvas.drawBitmap(light, null, rect, paint);
        }
        paint.setColorFilter(null);
    }

    private void drawFrame(Canvas canvas) {
        final float time = clock / 1000f;
        rect.set(0, 0, madeWidth, madeHeight);
        final double beat = Math.PI * time / 3.2;
        paint.setAlpha((int) (255 * 0.8f * shown * Math.pow(Math.sin(beat), 2)));
        canvas.drawBitmap(frameA, null, rect, paint);
        paint.setAlpha((int) (255 * 0.8f * shown * Math.pow(Math.cos(beat), 2)));
        canvas.drawBitmap(frameB, null, rect, paint);
    }

    /** The floor runs towards the viewer. */
    private void drawGrid(Canvas canvas) {
        final float horizon = madeHeight * 0.64f, depth = madeHeight - horizon, middle = madeWidth / 2f;
        paint.setShader(fade);
        paint.setStrokeWidth(dpf2(1.2f));
        paint.setAlpha((int) (255 * shown));
        for (int i = -14; i <= 14; i++) {
            canvas.drawLine(middle + i * dpf2(7), horizon, middle + i * dpf2(70), madeHeight, paint);
        }
        final float run = clock % 1800 / 1800f;
        for (int i = 0; i < 12; i++) {
            final float near = 1f / (1f + (i + 1 - run) * 0.42f);
            final float line = horizon + depth * near;
            canvas.drawLine(0, line, madeWidth, line, paint);
        }
        paint.setShader(null);
    }

    // ---- pictures, each is drawn once

    private static Bitmap glow(int side) {
        final Bitmap bitmap = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888);
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        final float c = side / 2f;
        p.setShader(new RadialGradient(c, c, c, new int[]{0xFFFFFFFF, 0x73FFFFFF, 0x00FFFFFF}, new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
        new Canvas(bitmap).drawCircle(c, c, c, p);
        return bitmap;
    }

    private static Bitmap petal() {
        final int side = dp(20);
        final Bitmap bitmap = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888);
        final Path path = new Path();
        path.moveTo(side * 0.5f, side * 0.96f);
        path.cubicTo(side * 0.02f, side * 0.7f, side * 0.1f, side * 0.2f, side * 0.34f, side * 0.06f);
        path.lineTo(side * 0.5f, side * 0.2f);
        path.lineTo(side * 0.66f, side * 0.06f);
        path.cubicTo(side * 0.9f, side * 0.2f, side * 0.98f, side * 0.7f, side * 0.5f, side * 0.96f);
        path.close();
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new LinearGradient(0, 0, 0, side, 0xFFFFD9E8, 0xFFFF8FB8, Shader.TileMode.CLAMP));
        new Canvas(bitmap).drawPath(path, p);
        return bitmap;
    }

    private static Bitmap bubble() {
        final int side = dp(24);
        final Bitmap bitmap = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888);
        final Canvas canvas = new Canvas(bitmap);
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0xBFFFFFFF);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(dpf2(1.2f));
        canvas.drawCircle(side / 2f, side / 2f, side / 2f - dpf2(1.5f), p);
        p.setStyle(Paint.Style.FILL);
        canvas.drawCircle(side * 0.36f, side * 0.32f, side * 0.08f, p);
        return bitmap;
    }

    /** A quarter of the size is enough for a glow. */
    private static Bitmap outline(int width, int height, int color) {
        final int part = 4;
        final Bitmap bitmap = Bitmap.createBitmap(width / part, height / part, Bitmap.Config.ARGB_8888);
        final Canvas canvas = new Canvas(bitmap);
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.STROKE);
        final float corner = Math.min(dpf2(52), width * 0.13f) / part;
        final RectF box = new RectF(0, 0, bitmap.getWidth(), bitmap.getHeight());
        for (int i = 6; i >= 0; i--) { // wide and weak outside, thin and bright at the edge
            p.setColor((color & 0xFFFFFF) | (i == 0 ? 0xFF : 0x20) << 24);
            p.setStrokeWidth(Math.max(1f, dpf2(i == 0 ? 3f : 6f * i) / part));
            canvas.drawRoundRect(box, corner, corner, p);
        }
        return bitmap;
    }
}
