/*
 * LuxGram. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.RectF;

/** The one shape of all avatars and of what is drawn around them: rings of stories, cut-outs, marks. Called while drawing, by one thread. */
public final class LuxShape {

    private static final Path outline = new Path(), part = new Path();
    private static final PathMeasure measure = new PathMeasure();
    private static final RectF corner = new RectF(), rect = new RectF();

    private LuxShape() {}

    public static boolean circle() {
        return LuxLook.avatarCorners >= 100;
    }

    /** The corner radius of an avatar with this side. */
    public static float radius(float side) {
        return side / 2f * Math.min(LuxLook.avatarCorners, 100) / 100f;
    }

    /** The corner radius of a ring with this side whose avatar lies the gap inside it, so that both run side by side. */
    public static float ring(float side, float gap) {
        return circle() ? side / 2f : Math.min(radius(side - gap * 2) + gap, side / 2f);
    }

    /** The shape of an avatar with this centre, grown on all sides: a hole or a mark around it. */
    public static void around(Canvas canvas, float cx, float cy, float avatarSide, float half, Paint paint) {
        if (circle()) {
            canvas.drawCircle(cx, cy, half, paint);
            return;
        }
        rect.set(cx - half, cy - half, cx + half, cy + half);
        final float radius = Math.max(0, Math.min(radius(avatarSide) + half - avatarSide / 2f, half));
        canvas.drawRoundRect(rect, radius, radius, paint);
    }

    /** Canvas.drawArc for a rounded square: the angles are the same, 0 is on the right and they grow clockwise. */
    public static void arc(Canvas canvas, RectF oval, float radius, float start, float sweep, Paint paint) {
        final float half = Math.min(oval.width(), oval.height()) / 2f;
        if (radius >= half - 0.5f) {
            canvas.drawArc(oval, start, sweep, false, paint);
            return;
        }
        if (Math.abs(sweep) >= 360) {
            canvas.drawRoundRect(oval, radius, radius, paint);
            return;
        }
        if (sweep == 0) return;
        if (sweep < 0) {
            start += sweep;
            sweep = -sweep;
        }
        // from the middle of the top side around: so quarters of the way are quarters of the angle
        final float r = Math.max(radius, 0.01f), d = r * 2;
        outline.rewind();
        outline.moveTo(oval.centerX(), oval.top);
        corner.set(oval.right - d, oval.top, oval.right, oval.top + d);
        outline.arcTo(corner, -90, 90, false);
        corner.set(oval.right - d, oval.bottom - d, oval.right, oval.bottom);
        outline.arcTo(corner, 0, 90, false);
        corner.set(oval.left, oval.bottom - d, oval.left + d, oval.bottom);
        outline.arcTo(corner, 90, 90, false);
        corner.set(oval.left, oval.top, oval.left + d, oval.top + d);
        outline.arcTo(corner, 180, 90, false);
        outline.lineTo(oval.centerX(), oval.top);
        measure.setPath(outline, false);
        final float length = measure.getLength();
        float from = (start + 90) % 360;
        if (from < 0) from += 360;
        from = from / 360 * length;
        final float to = from + sweep / 360 * length;
        part.rewind();
        measure.getSegment(from, Math.min(to, length), part, true);
        if (to > length) {
            measure.getSegment(0, to - length, part, false);
        }
        canvas.drawPath(part, paint);
    }
}
