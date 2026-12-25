/*
 * LuxGram. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.LiteMode;

import java.util.Random;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

/** The button of a voice message while it is recorded: how it looks, how it is locked and what is left when the recording is deleted. */
public class LuxRecord {

    /** As far as the lock is from the button. */
    private static final int LOCK = 57, FLICK = 26;
    private static final long QUICK = 600;

    /** The finger has gone up to the lock. A quick move may lean to the side: nobody aims in a third of a second. */
    public static boolean reachedLock(float left, float up, long time) {
        return up >= dp(LOCK) && up > Math.abs(left) * (time < QUICK ? 1.3f : 2.2f);
    }

    /** The finger was lifted on its way up, right after the press: that is a throw to the lock too. */
    public static boolean flicked(float left, float up, long time) {
        return time < QUICK && up >= dp(FLICK) && up > Math.abs(left) * 1.5f;
    }

    // --- the button

    private static final int SMALL = 19;
    private final Paint body = new Paint(Paint.ANTI_ALIAS_FLAG), ring = new Paint(Paint.ANTI_ALIAS_FLAG), wave = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int color;
    private long last;
    private float turn, travel, loud;

    public LuxRecord() {
        ring.setStyle(Paint.Style.STROKE);
        wave.setStyle(Paint.Style.STROKE);
    }

    /** Glass when it is big, the usual solid circle when it is as small as the button it comes from. */
    public void draw(Canvas canvas, float x, float y, float radius, float big, Paint solid, float level) {
        if (radius <= 0) return;
        final float glass = Math.max(0, Math.min(1, (radius - dpf2(SMALL)) / Math.max(1, big - dpf2(SMALL))));
        final int alpha = solid.getAlpha();
        if (glass < 1) {
            solid.setAlpha((int) (alpha * (1 - glass)));
            canvas.drawCircle(x, y, radius, solid);
            solid.setAlpha(alpha);
        }
        if (glass <= 0) return;

        final int now = solid.getColor() | 0xFF000000;
        if (color != now || body.getShader() == null) {
            color = now;
            final int light = ColorUtils.blendARGB(now, 0xFFFFFFFF, 0.22f);
            // in units of the radius, lit from above
            body.setShader(new RadialGradient(0, -0.25f, 1.25f,
                    new int[]{ColorUtils.setAlphaComponent(light, 140), ColorUtils.setAlphaComponent(now, 160), ColorUtils.setAlphaComponent(now, 225)},
                    new float[]{0, 0.55f, 1}, Shader.TileMode.CLAMP));
            ring.setShader(new SweepGradient(0, 0,
                    new int[]{0x26FFFFFF, 0xE6FFFFFF, 0x26FFFFFF, 0x1AFFFFFF, 0x8CFFFFFF, 0x26FFFFFF},
                    new float[]{0, 0.16f, 0.34f, 0.5f, 0.68f, 1}));
            wave.setColor(light);
        }
        final boolean moves = LiteMode.isEnabled(LiteMode.FLAGS_CHAT);
        final long time = SystemClock.uptimeMillis();
        final float seconds = Math.min(0.05f, (time - last) / 1000f);
        last = time;
        final float visible = glass * alpha / 255f;
        if (moves) {
            loud += (level - loud) * Math.min(1, seconds * 9);
            turn = (turn + seconds * (50 + 260 * loud)) % 360;
            travel = (travel + seconds * (0.45f + 0.5f * loud)) % 1;
            // rings run away from the voice, in silence there are none
            for (int i = 0; i < 2; i++) {
                final float way = (travel + i * 0.5f) % 1;
                final float seen = Math.min(1, loud * 2.2f) * Math.min(1, way * 5) * (1 - way) * visible;
                if (seen < 0.02f) continue;
                wave.setAlpha((int) (190 * seen));
                wave.setStrokeWidth(dpf2(2.4f - 1.6f * way));
                canvas.drawCircle(x, y, radius * (1 + 0.62f * way), wave);
            }
        }
        canvas.save();
        canvas.translate(x, y);
        canvas.scale(radius, radius);
        body.setAlpha((int) (255 * visible));
        canvas.drawCircle(0, 0, 1, body);
        canvas.rotate(turn - 90);
        final float width = dpf2(1.6f) / radius;
        ring.setStrokeWidth(width);
        ring.setAlpha((int) (255 * visible));
        canvas.drawCircle(0, 0, 1 - width / 2, ring);
        canvas.restore();
    }

    // --- the grains of a deleted recording: they burn first and are ice when they get to the bin

    private static final int[] FIRE = {0xFFFF5A1F, 0xFFFF7A24, 0xFFFF9430, 0xFFFFAA3C, 0xFFFFBE50, 0xFFFFD06A, 0xFFFFE08C, 0xFFFFF0BE};
    private static final int[] ICE_NIGHT = {0xFF6FC0FF, 0xFF86CCFF, 0xFF9BD6FF, 0xFFB0E0FF, 0xFFC4E9FF, 0xFFD6F1FF, 0xFFE8F8FF, 0xFFFFFFFF};
    private static final int[] ICE_DAY = {0xFF2F9BEA, 0xFF3DA5F0, 0xFF4CAEF4, 0xFF5BB7F7, 0xFF6BC0F9, 0xFF7BC8FA, 0xFF8CD1FB, 0xFF9DD9FC};

    /** The colours of the grains {@code ms} after the recording was deleted. */
    public static void burn(int[] palette, float ms, boolean dark) {
        final float cold = Math.max(0, Math.min(1, (ms - 170) / 300f));
        final int[] ice = dark ? ICE_NIGHT : ICE_DAY;
        for (int i = 0; i < palette.length; i++) {
            palette[i] = ColorUtils.blendARGB(FIRE[i], ice[i], cold);
        }
    }

    // --- the flash and the snowflakes

    /** Flashes at {@code place} (in the coordinates of {@code host}) and falls apart into snowflakes. Goes away by itself. */
    public static void burst(@Nullable View host, RectF place, boolean dark) {
        if (host == null || host.getWidth() == 0 || !LiteMode.isEnabled(LiteMode.FLAGS_CHAT)) return;
        final Frost frost = new Frost(host, place, dark);
        frost.setBounds(0, 0, host.getWidth(), host.getHeight());
        host.getOverlay().add(frost);
        host.invalidate();
    }

    private static Bitmap crystal;

    private static class Frost extends Drawable {
        private static final int COUNT = 30;
        private static final float FLASH = 0.36f, RING = 0.5f, SLOW = 0.26f;

        private final View host;
        private final RectF place, rect = new RectF();
        private final boolean round;
        private final int ice;
        private final long started = SystemClock.uptimeMillis();
        private final float[] x = new float[COUNT], y = new float[COUNT], vx = new float[COUNT], vy = new float[COUNT];
        private final float[] size = new float[COUNT], born = new float[COUNT], life = new float[COUNT], sway = new float[COUNT];
        private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG), ring = new Paint(Paint.ANTI_ALIAS_FLAG), flake = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private float end;
        private boolean gone;

        Frost(View host, RectF place, boolean dark) {
            this.host = host;
            this.place = new RectF(place);
            round = place.width() < place.height() * 1.5f;
            ice = dark ? 0xFFEAF8FF : 0xFF4AAAF0;
            glow.setShader(new RadialGradient(0, 0, 1, new int[]{0xFFFFFFFF, 0xF2FFEDB0, 0xB3FF9A2E, 0x00FF5A1A}, new float[]{0, 0.28f, 0.6f, 1}, Shader.TileMode.CLAMP));
            ring.setStyle(Paint.Style.STROKE);
            ring.setColor(ice);
            if (crystal == null) crystal = makeCrystal();
            final Random random = new Random();
            final float cx = place.centerX(), cy = place.centerY();
            for (int i = 0; i < COUNT; i++) {
                final double angle = random.nextFloat() * Math.PI * 2;
                final float far = 0.35f + 0.6f * random.nextFloat();
                x[i] = cx + place.width() / 2 * far * (float) Math.cos(angle);
                y[i] = cy + place.height() / 2 * far * (float) Math.sin(angle);
                final float speed = dpf2(120 + 330 * random.nextFloat());
                vx[i] = speed * (float) Math.cos(angle);
                vy[i] = speed * (float) Math.sin(angle) * 0.8f - dpf2(170);
                if (vx[i] > 0 && cx > host.getWidth() * 0.7f && random.nextFloat() < 0.75f) vx[i] = -vx[i]; // there is no room on that side
                size[i] = dpf2(3.2f + 5.8f * random.nextFloat() * random.nextFloat());
                born[i] = 0.06f + 0.16f * random.nextFloat();
                life[i] = 0.95f + 0.6f * random.nextFloat();
                sway[i] = random.nextFloat() * 6.28f;
                end = Math.max(end, born[i] + life[i]);
            }
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            if (gone) return;
            final float t = (SystemClock.uptimeMillis() - started) / 1000f;
            if (t >= end) {
                gone = true;
                host.post(() -> host.getOverlay().remove(this));
                return;
            }
            final float cx = place.centerX(), cy = place.centerY();
            if (t < FLASH) {
                final float k = t / FLASH, light = Math.min(1, k * 6) * (1 - k) * (1 - k * 0.4f);
                final float grow = 0.95f + 1.0f * (1 - (1 - k) * (1 - k));
                canvas.save();
                canvas.translate(cx, cy);
                canvas.scale(Math.max(1, place.width() / 2 * (round ? grow : 0.95f + 0.2f * k)), Math.max(1, place.height() / 2 * (round ? grow : grow * 1.6f)));
                glow.setAlpha((int) (255 * light));
                canvas.drawCircle(0, 0, 1, glow);
                canvas.restore();
            }
            if (round && t > 0.05f && t < RING) {
                final float k = (t - 0.05f) / (RING - 0.05f), way = 1 - (1 - k) * (1 - k) * (1 - k);
                ring.setAlpha((int) (200 * (1 - k)));
                ring.setStrokeWidth(dpf2(3f * (1 - k) + 0.4f));
                canvas.drawCircle(cx, cy, place.width() / 2 * (0.9f + 1.1f * way), ring);
            }
            for (int i = 0; i < COUNT; i++) {
                final float age = t - born[i];
                if (age <= 0 || age >= life[i]) continue;
                final float u = age / life[i], thrown = SLOW * (1 - (float) Math.exp(-age / SLOW));
                final float fx = x[i] + vx[i] * thrown + dpf2(9) * Math.min(1, age * 2) * (float) Math.sin(sway[i] + age * 3.2f);
                final float fy = y[i] + vy[i] * thrown + dpf2(150) * age * age / (age + 0.55f);
                final float half = size[i] * Math.min(1, 0.3f + age * 6);
                flake.setColor(ColorUtils.blendARGB(0xFFFFB347, ice, Math.min(1, age / 0.3f)));
                flake.setAlpha((int) (255 * Math.min(1, age * 12) * Math.min(1, (1 - u) / 0.4f)));
                rect.set(fx - half, fy - half, fx + half, fy + half);
                canvas.save();
                canvas.rotate((sway[i] * 57) + (vx[i] > 0 ? 130 : -130) * age, fx, fy);
                canvas.drawBitmap(crystal, null, rect, flake);
                canvas.restore();
            }
            host.postInvalidateOnAnimation();
        }

        /** Only its shape is kept, the colour comes with the paint. */
        private static Bitmap makeCrystal() {
            final int side = dp(18);
            final float c = side / 2f;
            final Bitmap bitmap = Bitmap.createBitmap(side, side, Bitmap.Config.ALPHA_8);
            final Canvas canvas = new Canvas(bitmap);
            final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeWidth(side * 0.07f);
            for (int i = 0; i < 6; i++) {
                canvas.save();
                canvas.rotate(60 * i, c, c);
                canvas.drawLine(c, c, c, side * 0.06f, p);
                for (int way = -1; way <= 1; way += 2) {
                    canvas.drawLine(c, side * 0.22f, c + way * side * 0.12f, side * 0.1f, p);
                    canvas.drawLine(c, side * 0.35f, c + way * side * 0.08f, side * 0.27f, p);
                }
                canvas.restore();
            }
            return bitmap;
        }

        @Override
        public void setAlpha(int alpha) {}

        @Override
        public void setColorFilter(@Nullable ColorFilter colorFilter) {}

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}
