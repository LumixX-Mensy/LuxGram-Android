/*
 * LuxGram. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;

import org.telegram.messenger.LiteMode;
import org.telegram.messenger.NotificationCenter;

import java.util.Random;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

/**
 * Snow over the whole app in the "Snowfall" style: the chat list, the chats, the settings. To spare the battery it is drawn
 * 30 times a second instead of 120, and when nobody has touched the screen for a while the last flakes fall down and it rests.
 */
public class LuxSnow extends View implements NotificationCenter.NotificationCenterDelegate {

    private static final int COUNT = 64;
    private static final long REST_AFTER = LuxRest.MOTION_AFTER;

    private final float[] x = new float[COUNT], y = new float[COUNT], size = new float[COUNT], sway = new float[COUNT];
    private final boolean[] falling = new boolean[COUNT];
    private final Random random = new Random();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF rect = new RectF();
    private Bitmap soft, crystal;
    private long lastFrame, lastTouch;
    private boolean scheduled, focused = true;

    private final Runnable frame = () -> {
        scheduled = false;
        invalidate();
    };

    public LuxSnow(Context context) {
        super(context);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        setClickable(false);
        setFocusable(false);
        lastTouch = SystemClock.uptimeMillis();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        NotificationCenter.getGlobalInstance().addObserver(this, NotificationCenter.didSetNewTheme);
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        NotificationCenter.getGlobalInstance().removeObserver(this, NotificationCenter.didSetNewTheme);
        removeCallbacks(frame);
        scheduled = false;
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        wake();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        focused = hasFocus;
        if (hasFocus) wake();
    }

    /** Somebody is here: the snow goes on. */
    public void wake() {
        lastTouch = SystemClock.uptimeMillis();
        if (!scheduled && snows()) {
            invalidate();
        }
    }

    private static boolean snows() {
        return LuxScene.snows() && !LiteMode.isPowerSaverApplied();
    }

    private void start(int i, boolean anywhere) {
        // small ones are far away: slower and more of them
        final float near = random.nextFloat() * random.nextFloat();
        size[i] = dpf2(1.6f + 5.4f * near);
        x[i] = random.nextFloat() * getWidth();
        y[i] = anywhere ? random.nextFloat() * getHeight() : -size[i] * 2 - random.nextFloat() * dp(60);
        sway[i] = random.nextFloat() * 6.28f;
        falling[i] = true;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (!snows() || getWidth() == 0) {
            lastFrame = 0;
            return;
        }
        final long now = SystemClock.uptimeMillis();
        final boolean first = lastFrame == 0, resting = now - lastTouch > REST_AFTER;
        final float seconds = first ? 0 : Math.min(0.1f, (now - lastFrame) / 1000f);
        lastFrame = now;
        if (soft == null) makeFlakes();

        boolean any = false;
        for (int i = 0; i < COUNT; i++) {
            if (first) start(i, true);
            if (!falling[i]) {
                if (resting) continue;
                start(i, false);
            }
            final float near = size[i] / dpf2(7f);
            sway[i] += seconds * (0.7f + near);
            y[i] += seconds * dpf2(34 + 78 * near);
            x[i] += seconds * dpf2(12) * (float) Math.sin(sway[i]);
            if (y[i] > getHeight() + size[i]) {
                falling[i] = false;
                any = !resting;
                continue;
            }
            any = true;
            final float half = size[i];
            rect.set(x[i] - half, y[i] - half, x[i] + half, y[i] + half);
            paint.setAlpha((int) (255 * (0.55f + 0.45f * near)));
            if (near > 0.5f) {
                canvas.save();
                canvas.rotate(sway[i] * 20, x[i], y[i]);
                canvas.drawBitmap(crystal, null, rect, paint);
                canvas.restore();
            } else {
                canvas.drawBitmap(soft, null, rect, paint);
            }
        }
        if (any && focused && !scheduled) {
            scheduled = true;
            postDelayed(frame, LuxRest.untilStep());
        }
    }

    private void makeFlakes() {
        final int side = dp(14);
        final float c = side / 2f;
        soft = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888);
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new RadialGradient(c, c, c, new int[]{0xFFFFFFFF, 0xF2FFFFFF, 0x00FFFFFF}, new float[]{0, 0.42f, 1}, Shader.TileMode.CLAMP));
        new Canvas(soft).drawCircle(c, c, c, p);

        crystal = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888);
        final Canvas canvas = new Canvas(crystal);
        p.setShader(null);
        p.setColor(0xFFFFFFFF);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(side * 0.075f);
        for (int i = 0; i < 6; i++) {
            canvas.save();
            canvas.rotate(60 * i, c, c);
            canvas.drawLine(c, c, c, side * 0.06f, p);
            canvas.drawLine(c, side * 0.25f, c - side * 0.12f, side * 0.13f, p);
            canvas.drawLine(c, side * 0.25f, c + side * 0.12f, side * 0.13f, p);
            canvas.restore();
        }
    }
}
