package org.telegram.ui.Components;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.RectF;
import android.widget.FrameLayout;

import org.telegram.messenger.AndroidUtilities;

/** Draws the legacy-style round-video recording progress. */
public final class RoundVideoProgressView extends FrameLayout {
    private final Paint backgroundPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint progressPaint = new Paint(Paint.ANTI_ALIAS_FLAG) {
        @Override
        public void setAlpha(int alpha) {
            super.setAlpha(alpha);
            backgroundPaint.setAlpha(Math.round(alpha * 0.20f));
            invalidate();
        }
    };
    private final RectF arcBounds = new RectF();
    private final float strokeWidth;
    private final float ringInset;

    private final Path outline = new Path();
    private final Path progressPath = new Path();
    private final PathMeasure outlineMeasure = new PathMeasure();

    private float progress;
    private float cornerRadius = -1f;

    /** Creates a round-video progress view matching the legacy camera ring. */
    public RoundVideoProgressView(Context context) {
        super(context);
        strokeWidth = AndroidUtilities.dp(3);
        ringInset = AndroidUtilities.dp(5) + strokeWidth * 0.5f;
        configureStroke(backgroundPaint, 0.20f);
        configureStroke(progressPaint, 1f);
        setWillNotDraw(false);
    }

    /** Returns the paint controlling the whole ring opacity. */
    public Paint getPaint() {
        return progressPaint;
    }

    /** LuxGram: a square with the given corners in place of the ring, -1 for the ring. */
    public void setCornerRadius(float radius) {
        if (cornerRadius == radius) return;
        cornerRadius = radius;
        invalidate();
    }

    /** Sets normalized recorded progress. */
    public void setProgress(float progress) {
        float value = clamp(progress, 0f, 1f);
        if (this.progress == value) return;
        this.progress = value;
        invalidate();
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        super.dispatchDraw(canvas);
        arcBounds.set(
                ringInset,
                ringInset,
                getWidth() - ringInset,
                getHeight() - ringInset
        );
        if (cornerRadius >= 0) {
            drawSquare(canvas);
            return;
        }
        canvas.drawOval(arcBounds, backgroundPaint);
        canvas.drawArc(arcBounds, -90f, progress * 360f, false, progressPaint);
    }

    /** The line starts in the middle of the top side and goes clockwise, like the ring does. */
    private void drawSquare(Canvas canvas) {
        final float radius = cornerRadius + strokeWidth;
        final float left = arcBounds.left, top = arcBounds.top, right = arcBounds.right, bottom = arcBounds.bottom;
        final float d = radius * 2f;
        outline.rewind();
        outline.moveTo(arcBounds.centerX(), top);
        outline.lineTo(right - radius, top);
        outline.arcTo(right - d, top, right, top + d, -90f, 90f, false);
        outline.lineTo(right, bottom - radius);
        outline.arcTo(right - d, bottom - d, right, bottom, 0f, 90f, false);
        outline.lineTo(left + radius, bottom);
        outline.arcTo(left, bottom - d, left + d, bottom, 90f, 90f, false);
        outline.lineTo(left, top + radius);
        outline.arcTo(left, top, left + d, top + d, 180f, 90f, false);
        outline.close();
        canvas.drawPath(outline, backgroundPaint);
        if (progress <= 0f) return;
        outlineMeasure.setPath(outline, false);
        progressPath.rewind();
        outlineMeasure.getSegment(0f, outlineMeasure.getLength() * progress, progressPath, true);
        canvas.drawPath(progressPath, progressPaint);
    }

    private static void configureStroke(Paint paint, float alpha) {
        paint.setColor(Color.WHITE);
        paint.setAlpha(Math.round(255f * alpha));
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(AndroidUtilities.dp(3));
        paint.setStrokeCap(Paint.Cap.ROUND);
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }
}
