/*
 * LuxGram. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Bundle;
import android.text.TextPaint;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.accessibility.AccessibilityNodeInfo;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.ui.Components.AnimatedFloat;
import org.telegram.ui.Components.CubicBezierInterpolator;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

/**
 * A slider under a video message while it is recorded: a dark pill with a picture on both sides of the line and a number
 * at the end. All of them look and behave the same, see {@link LuxExposure} and {@link LuxZoom}.
 */
public abstract class LuxSlider extends View {

    public static final int WIDTH = 272, HEIGHT = 52;
    /** from the middle of one slider to the middle of the next one */
    public static final int NEXT = 44;
    /** so close to the standard place it is the standard place */
    private static final float MAGNET = 0.025f;

    private final Painter painter;
    private final AnimatedFloat shownPosition = new AnimatedFloat(this, 0, 220, CubicBezierInterpolator.EASE_OUT_QUINT);
    private final AnimatedFloat shownOrigin = new AnimatedFloat(this, 0, 220, CubicBezierInterpolator.EASE_OUT_QUINT);
    private final AnimatedFloat usable = new AnimatedFloat(this, 0, 220, CubicBezierInterpolator.EASE_OUT_QUINT);
    private final int slop;
    private boolean active = true, room = true;
    private boolean held, dragging;
    private float startX, startPosition;

    LuxSlider(Context context, Painter painter, String name) {
        super(context);
        this.painter = painter;
        slop = ViewConfiguration.get(context).getScaledTouchSlop();
        setContentDescription(name);
    }

    /** Where it stands, from 0 to 1. */
    protected abstract float position();

    /** The standard place, there is a mark on the line. */
    protected abstract float origin();

    /** The finger has moved it there, or has touched the line there. */
    protected abstract void moveTo(float position, boolean byTap);

    /** One of the pictures was touched: less or more. */
    protected abstract void step(boolean more);

    protected abstract String label();

    /** This camera can do it. */
    protected abstract boolean isSupported();

    /** The number is not the standard one. */
    protected boolean isChanged() {
        return position() != origin();
    }

    /** It follows the value at once and doesn't catch up with it. */
    protected boolean isMoving() {
        return dragging;
    }

    /** Only while the camera works. */
    public void setActive(boolean value) {
        if (active == value) return;
        active = value;
        if (!value) release();
        invalidate();
    }

    /** On a small or turned screen there is no place for it. */
    public void setRoom(boolean value) {
        if (room == value) return;
        room = value;
        invalidate();
    }

    public boolean isUsable() {
        return getVisibility() == VISIBLE && active && room && isSupported();
    }

    /** The finger, if there is one, holds nothing any more. */
    protected void release() {
        held = dragging = false;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        final float track = Painter.track(getWidth());
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (!isUsable() || getAlpha() < 0.5f) return false;
                held = true;
                dragging = false;
                startX = event.getX();
                startPosition = position();
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!held) return true;
                if (!dragging && Math.abs(event.getX() - startX) > slop) {
                    dragging = true;
                    startX = event.getX();
                    startPosition = position();
                }
                if (dragging) {
                    moveTo(magnet(startPosition + (event.getX() - startX) / track), false);
                }
                return true;
            case MotionEvent.ACTION_UP:
                if (held && !dragging) tap(event.getX(), track);
                release();
                invalidate();
                return true;
            case MotionEvent.ACTION_CANCEL:
                release();
                invalidate();
                return true;
            default:
                return true;
        }
    }

    private float magnet(float position) {
        return Math.abs(position - origin()) < MAGNET ? origin() : Math.max(0f, Math.min(1f, position));
    }

    /** A picture: one step. The number at the end: the standard. The line: that place. */
    private void tap(float x, float track) {
        final float left = Painter.trackLeft(getWidth());
        if (x < left - dp(4)) {
            step(false);
        } else if (x <= left + track + dp(4)) {
            moveTo(magnet((x - left) / track), true);
        } else if (x <= left + track + dp(34)) {
            step(true);
        } else {
            moveTo(origin(), true);
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        final float shown = usable.set(isUsable());
        painter.draw(canvas, getWidth() / 2f, getHeight() / 2f, getWidth(), shownPosition.set(position(), isMoving()),
                shownOrigin.set(origin()), label(), isChanged(), shown);
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo node) {
        super.onInitializeAccessibilityNodeInfo(node);
        node.setClassName("android.widget.SeekBar");
        node.setEnabled(isUsable());
        node.setContentDescription(getContentDescription() + " " + label());
        if (isUsable()) {
            node.addAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD);
            node.addAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD);
        }
    }

    @Override
    public boolean performAccessibilityAction(int action, Bundle arguments) {
        if (isUsable() && (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD || action == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)) {
            step(action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD);
            return true;
        }
        return super.performAccessibilityAction(action, arguments);
    }

    /** Draws the slider; the settings show the same one on their picture. */
    abstract static class Painter {

        private static final int SIDE = 36, END = 46;
        protected static final int WHITE = 0xFFFFFFFF, ACCENT = 0xFFFFC83D;

        protected final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG);

        Painter() {
            text.setTypeface(AndroidUtilities.bold());
            text.setTextSize(dp(13));
            text.setFontFeatureSettings("tnum");
        }

        /** The picture on the left, of less, or on the right, of more. */
        protected abstract void picture(Canvas canvas, float cx, float cy, boolean more, int color, float alpha);

        private static float pill(float width) {
            return Math.min(width, dp(WIDTH));
        }

        static float trackLeft(float width) {
            return (width - pill(width)) / 2f + dp(42);
        }

        static float track(float width) {
            return pill(width) - dp(42 + 36 + END);
        }

        void draw(Canvas canvas, float cx, float cy, float width, float position, float origin, String label, boolean changed, float alpha) {
            if (alpha <= 0.01f) return;
            final float full = pill(width), x = cx - full / 2f, half = dpf2(SIDE / 2f);
            fill(0xFF000000, 0x80, alpha);
            canvas.drawRoundRect(x, cy - half, x + full, cy + half, half, half, paint);
            final float left = x + dp(42), track = track(width), standard = left + track * origin, thumb = left + track * position;
            picture(canvas, x + dp(22), cy, false, position < origin - 0.01f ? ACCENT : WHITE, alpha);
            picture(canvas, left + track + dp(18), cy, true, position > origin + 0.01f ? ACCENT : WHITE, alpha);
            scale(canvas, left, track, standard, thumb, cy, alpha);
            text.setColor(changed ? ACCENT : WHITE);
            text.setAlpha((int) (255 * alpha));
            final float room = dp(END - 10), wide = text.measureText(label), center = x + full - dp(END) / 2f - dp(1);
            canvas.save();
            if (wide > room) canvas.scale(room / wide, room / wide, center, cy);
            canvas.drawText(label, center - wide / 2f, cy - (text.ascent() + text.descent()) / 2f, text);
            canvas.restore();
        }

        /** The line, the mark on it and what the finger moves. */
        protected void scale(Canvas canvas, float left, float track, float standard, float thumb, float cy, float alpha) {
            final float thick = dpf2(1.5f);
            fill(WHITE, 0x55, alpha);
            canvas.drawRoundRect(left, cy - thick, left + track, cy + thick, thick, thick, paint);
            canvas.drawRoundRect(standard - thick / 2f, cy - dp(5), standard + thick / 2f, cy + dp(5), thick, thick, paint);
            fill(ACCENT, 0xFF, alpha);
            canvas.drawRoundRect(Math.min(standard, thumb), cy - thick, Math.max(standard, thumb), cy + thick, thick, thick, paint);
            fill(WHITE, 0xFF, alpha);
            canvas.drawCircle(thumb, cy, dpf2(8f), paint);
        }

        protected final void fill(int color, int opacity, float alpha) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(color);
            paint.setAlpha((int) (opacity * alpha));
        }

        protected final void line(int color, float width, float alpha) {
            fill(color, 0xFF, alpha);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeWidth(width);
        }
    }
}
