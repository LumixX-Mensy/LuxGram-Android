/*
 * LuxGram: based on AyuGram4A (c) Radolyn, 2023. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;
import androidx.core.graphics.PathParser;

import org.telegram.ui.Components.AnimatedFloat;
import org.telegram.ui.Components.CubicBezierInterpolator;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;
import static org.telegram.messenger.AndroidUtilities.lerp;

/** The ghost switch in place of the app name: a ghost that slides like the thumb of a switch. */
public final class AyuGhostSwitch extends Drawable {

    public static final int WIDTH = 50;
    public static final int HEIGHT = 26;

    /** The app icon's ghost: x 296..728, y 246..792. */
    private static final Path GHOST = PathParser.createPathFromPathData(
            "M512,246C378,246 296,346 296,478V742C296,782 338,790 362,762C384,736 416,736 438,762C474,802 550,802 586,762"
            + "C608,736 640,736 662,762C686,790 728,782 728,742V478C728,346 646,246 512,246Z"
            + "M396,474A38,52 0 1 0 472,474A38,52 0 1 0 396,474ZM552,474A38,52 0 1 0 628,474A38,52 0 1 0 552,474Z"
            + "M448,570Q512,652 576,570Q512,612 448,570Z");

    static {
        GHOST.setFillType(Path.FillType.EVEN_ODD);
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final AnimatedFloat progress;
    private int color;
    private int background;
    private int alpha = 255;

    /** @param invalidate redraws the view when it does not listen to its drawable. */
    public AyuGhostSwitch(@Nullable Runnable invalidate) {
        progress = new AnimatedFloat(invalidate != null ? invalidate : (Runnable) this::invalidateSelf, 0, 260, CubicBezierInterpolator.EASE_OUT_QUINT);
    }

    public void setColors(int color, int background) {
        if (this.color != color || this.background != background) {
            this.color = color;
            this.background = background;
            invalidateSelf();
        }
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        final Rect bounds = getBounds();
        final float on = progress.set(AyuConfig.isGhostModeActive() ? 1f : 0f);
        final float centerY = bounds.exactCenterY();
        final float halfWidth = dpf2(WIDTH) / 2f, halfHeight = dpf2(HEIGHT) / 2f;
        final float left = bounds.exactCenterX() - halfWidth, right = bounds.exactCenterX() + halfWidth;

        setPaintColor(ColorUtils.blendARGB(ColorUtils.setAlphaComponent(color, 0x2E), color, on));
        canvas.drawRoundRect(left, centerY - halfHeight, right, centerY + halfHeight, halfHeight, halfHeight, paint);

        final float scale = dpf2(18) / 546f;
        canvas.save();
        canvas.translate(lerp(left + halfHeight, right - halfHeight, on), centerY);
        canvas.scale(scale, scale);
        canvas.translate(-512, -519);
        setPaintColor(ColorUtils.blendARGB(color, background, on));
        canvas.drawPath(GHOST, paint);
        canvas.restore();
    }

    private void setPaintColor(int value) {
        paint.setColor(value);
        paint.setAlpha(paint.getAlpha() * alpha / 255);
    }

    @Override
    public int getIntrinsicWidth() {
        return dp(WIDTH);
    }

    @Override
    public int getIntrinsicHeight() {
        return dp(HEIGHT);
    }

    @Override
    public void setAlpha(int alpha) {
        this.alpha = alpha;
    }

    @Override
    public void setColorFilter(@Nullable ColorFilter colorFilter) {}

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
