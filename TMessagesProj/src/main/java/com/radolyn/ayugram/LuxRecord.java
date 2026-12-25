/*
 * LuxGram. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.os.SystemClock;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.LiteMode;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

/** The button of a voice message while it is recorded: how it looks and how it is locked. */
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
}
