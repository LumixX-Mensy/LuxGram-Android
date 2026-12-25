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

/** Colours to choose from, in one line. */
@SuppressLint("ViewConstructor")
public class LuxColors extends View {

    private final Theme.ResourcesProvider resources;
    private final IntConsumer picked;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final LuxChoice choice;
    private final int[] colors, order;
    private final AnimatedFloat[] rings;

    public LuxColors(Context context, Theme.ResourcesProvider resources, LuxChoice choice, int[] colors, int[] order, IntConsumer picked) {
        super(context);
        this.choice = choice;
        this.colors = colors;
        this.order = order;
        rings = new AnimatedFloat[order.length];
        this.resources = resources;
        this.picked = picked;
        for (int i = 0; i < rings.length; i++) rings[i] = new AnimatedFloat(this, 0, 220, CubicBezierInterpolator.EASE_OUT_QUINT);
        describe();
    }

    private void describe() {
        setContentDescription(choice.title() + ": " + choice.name(choice.value));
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
            final int answer = order[i];
            final int color = answer == 0 && colors[0] == 0 ? Theme.getColor(Theme.key_windowBackgroundWhiteGrayIcon, resources) : colors[answer];
            final float cx = dp(12) + step * (i + 0.5f), on = rings[i].set(choice.value == answer);
            paint.setColor(color);
            paint.setStyle(Paint.Style.FILL);
            final float size = radius * (1f - 0.12f * on);
            if (choice == LuxChoice.GLASS_TINT) { // drops of glass
                paint.setAlpha(answer == 0 ? 0x40 : 0xB0);
                canvas.drawCircle(cx, cy, size, paint);
                paint.setColor(0x73FFFFFF);
                canvas.drawOval(cx - size * 0.55f, cy - size * 0.85f, cx + size * 0.55f, cy - size * 0.2f, paint);
                paint.setColor(color);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(dpf2(1f));
                canvas.drawCircle(cx, cy, size - dpf2(0.5f), paint);
            } else {
                canvas.drawCircle(cx, cy, size, paint);
            }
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
            while (order[place] != choice.value) place++;
            choose((place + 1) % rings.length);
            return true;
        }
        return super.performAccessibilityAction(action, arguments);
    }

    private void choose(int place) {
        if (place < 0 || place >= rings.length || choice.value == order[place]) return;
        picked.accept(order[place]);
        describe();
        invalidate();
    }
}
