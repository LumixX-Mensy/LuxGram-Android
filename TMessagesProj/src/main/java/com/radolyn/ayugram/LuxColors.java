/*
 * LuxGram. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.View;

import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AnimatedFloat;
import org.telegram.ui.Components.CubicBezierInterpolator;

import java.util.function.IntConsumer;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

/** The colours of the mark of deleted messages, in one line. */
@SuppressLint("ViewConstructor")
public class LuxColors extends View {

    private final Theme.ResourcesProvider resources;
    private final IntConsumer picked;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final AnimatedFloat[] rings = new AnimatedFloat[LuxLook.MARK_ORDER.length];

    public LuxColors(Context context, Theme.ResourcesProvider resources, IntConsumer picked) {
        super(context);
        this.resources = resources;
        this.picked = picked;
        for (int i = 0; i < rings.length; i++) rings[i] = new AnimatedFloat(this, 0, 220, CubicBezierInterpolator.EASE_OUT_QUINT);
        describe();
    }

    private void describe() {
        setContentDescription(LuxChoice.DELETED_COLOR.title() + ": " + LuxChoice.DELETED_COLOR.name(LuxChoice.DELETED_COLOR.value));
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), dp(60));
    }

    private float step() {
        return (getWidth() - 2f * dp(12)) / rings.length;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        final float step = step(), radius = Math.min(dp(13), step / 2f - dp(5)), cy = getHeight() / 2f - dp(2);
        for (int i = 0; i < rings.length; i++) {
            final int answer = LuxLook.MARK_ORDER[i];
            final int color = answer == 0 ? Theme.getColor(Theme.key_windowBackgroundWhiteGrayIcon, resources) : LuxLook.MARK_COLORS[answer];
            final float cx = dp(12) + step * (i + 0.5f), on = rings[i].set(LuxChoice.DELETED_COLOR.value == answer);
            paint.setColor(color);
            paint.setStyle(Paint.Style.FILL);
            canvas.drawCircle(cx, cy, radius * (1f - 0.12f * on), paint);
            if (on > 0) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(dpf2(2f));
                paint.setAlpha((int) (255 * on));
                canvas.drawCircle(cx, cy, radius + dpf2(3.2f) * on, paint);
            }
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (event.getAction() == MotionEvent.ACTION_DOWN) return true;
        if (event.getAction() != MotionEvent.ACTION_UP) return super.onTouchEvent(event);
        choose((int) Math.floor((event.getX() - dp(12)) / step()));
        performClick();
        return true;
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }

    @Override
    public boolean performAccessibilityAction(int action, Bundle arguments) {
        if (action == android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK) {
            int place = 0;
            while (LuxLook.MARK_ORDER[place] != LuxChoice.DELETED_COLOR.value) place++;
            choose((place + 1) % rings.length);
            return true;
        }
        return super.performAccessibilityAction(action, arguments);
    }

    private void choose(int place) {
        if (place < 0 || place >= rings.length || LuxChoice.DELETED_COLOR.value == LuxLook.MARK_ORDER[place]) return;
        picked.accept(LuxLook.MARK_ORDER[place]);
        describe();
        invalidate();
    }
}
