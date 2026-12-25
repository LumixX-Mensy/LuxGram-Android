/*
 * LuxGram. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;

import androidx.core.graphics.ColorUtils;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

/** The "Send" button in the colours of the LuxGram icon and the glass strip of a recorded voice message. */
public final class LuxSend {

    /** The order is the one of {@link LuxChoice#SEND_COLOR}. */
    static final int[] COLORS = {0xFF3F97FF, 0xFF9A5CFF, 0xFF22C3C9, 0xFF35C46A, 0xFFF5505F, 0xFFFF6BB5, 0xFFFF9F2E};
    private static final int[] BOTTOMS = {0xFF1560D8, 0xFF4A1FB0, 0xFF0A7F8C, 0xFF117F3F, 0xFFB91A31, 0xFFC02A78, 0xFFD96A0B};

    private final Matrix matrix = new Matrix();
    private final RectF line = new RectF();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG), edge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private Shader drop, rim, light;
    private int chosen = -1;

    public LuxSend() {
        edge.setStyle(Paint.Style.STROKE);
    }

    /** Fills with the chosen colour; the circle is in the right bottom corner of a view. */
    public void fill(Paint background, int width, int height) {
        if (chosen != LuxChoice.SEND_COLOR.value) {
            chosen = LuxChoice.SEND_COLOR.value;
            drop = new LinearGradient(0, 0, 1, 1, COLORS[chosen], BOTTOMS[chosen], Shader.TileMode.CLAMP);
        }
        final float size = dp(44);
        matrix.setScale(size, size);
        matrix.postTranslate(width - size, height - size);
        drop.setLocalMatrix(matrix);
        background.setShader(drop);
    }

    /** The shining edge of a drop of glass. */
    public void rim(Canvas canvas, RectF rect, float alpha) {
        if (alpha <= 0 || rect.isEmpty()) return;
        if (rim == null) {
            rim = new LinearGradient(0, 0, 0, 1, new int[]{0xBFFFFFFF, 0x26FFFFFF, 0x1FFFFFFF, 0x66FFFFFF}, new float[]{0, 0.4f, 0.7f, 1}, Shader.TileMode.CLAMP);
        }
        final float width = dpf2(1.1f);
        matrix.setScale(1, rect.height());
        matrix.postTranslate(0, rect.top);
        rim.setLocalMatrix(matrix);
        edge.setShader(rim);
        edge.setStrokeWidth(width);
        edge.setAlpha((int) (255 * Math.min(1, alpha)));
        line.set(rect);
        line.inset(width / 2, width / 2);
        canvas.drawRoundRect(line, line.height() / 2, line.height() / 2, edge);
    }

    /**
     * The strip under the wave, the canvas is clipped to its shape already.
     * @param from what is chosen of the recording, the rest is darker
     * @param glass 0 for a solid strip that still looks like the button it comes from, 1 for glass
     */
    public void strip(Canvas canvas, RectF rect, float from, float till, int color, int panel, float glass) {
        final boolean dark = LuxLiquid.isDark(panel | 0xFF000000);
        glass = Math.max(0, Math.min(1, glass));
        paint.setShader(null);
        // on a white panel white dots need a deeper colour below
        paint.setColor(ColorUtils.setAlphaComponent(color, (int) (255 * (1 - glass * (dark ? 0.6f : 0.2f)))));
        canvas.drawRect(rect, paint);
        paint.setColor(ColorUtils.setAlphaComponent(0xFF000000, (int) (52 * glass)));
        canvas.drawRect(rect.left, rect.top, from, rect.bottom, paint);
        canvas.drawRect(till, rect.top, rect.right, rect.bottom, paint);
        if (light == null) {
            light = new LinearGradient(0, 0, 0, 1, new int[]{0x57FFFFFF, 0x1AFFFFFF, 0x05FFFFFF, 0x05FFFFFF, 0x33FFFFFF}, new float[]{0, 0.28f, 0.5f, 0.75f, 1}, Shader.TileMode.CLAMP);
        }
        matrix.setScale(1, Math.max(1, rect.height()));
        matrix.postTranslate(0, rect.top);
        light.setLocalMatrix(matrix);
        paint.setShader(light);
        paint.setAlpha((int) (255 * glass));
        canvas.drawRect(rect, paint);
        rim(canvas, rect, glass);
    }

    /** The drop with the play button and the time. */
    public void badge(Canvas canvas, RectF rect, float alpha) {
        paint.setShader(null);
        paint.setColor(ColorUtils.setAlphaComponent(0xFF000000, (int) (140 * alpha)));
        canvas.drawRoundRect(rect, rect.height() / 2, rect.height() / 2, paint);
        paint.setColor(ColorUtils.setAlphaComponent(0xFFFFFFFF, (int) (30 * alpha)));
        canvas.drawRoundRect(rect, rect.height() / 2, rect.height() / 2, paint);
        rim(canvas, rect, alpha * 0.8f);
    }
}
