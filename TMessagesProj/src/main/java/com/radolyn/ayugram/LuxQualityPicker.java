/*
 * LuxGram. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.text.TextPaint;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.ui.Components.AnimatedFloat;
import org.telegram.ui.Components.AnimatedTextView;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.IntSeekBarAccessibilityDelegate;

import java.util.ArrayList;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

/**
 * In which quality a video is sent: a piece of glass with a thick coloured line and a stop for every size, the last one is the
 * file as it is. Under it, between "Cancel" and "Done", stand SD, HD and OS: a touch goes to the stops of that kind.
 */
@SuppressLint("ViewConstructor")
public class LuxQualityPicker extends View {

    /** The whole of it, and how much of that belongs to the row with "Cancel" and "Done". */
    public static final int HEIGHT = 218, ROW = 48, WIDTH = 480;
    /** How far the glass is from the edges, below as well. */
    public static final int SIDE = 10;

    private static final int SD = 0, HD = 1, OS = 2;
    private static final String[] KINDS = {"SD", "HD", "OS"};
    /** From the smallest file to the original one. */
    private static final int[] COLORS = {0xFF37D3F7, 0xFF2F86FF, 0xFF8B5CFF, 0xFFFF4F9E, 0xFFFFB938};
    private static final int LINE = 30, KNOB = 36;

    /** One stop. */
    public static final class Level {
        /** Lines as they are usually named: 240, 480, 720, 1080 and so on. */
        final int lines, width, height;
        final boolean original;
        /** Bytes, 0 while it is being found out. */
        long weight;

        public Level(int width, int height, boolean original) {
            this.width = width;
            this.height = height;
            this.original = original;
            lines = lines(Math.min(width, height));
        }

        public void setWeight(long weight) {
            this.weight = weight;
        }

        int kind() {
            return original ? OS : lines >= 720 ? HD : SD;
        }

        String name() {
            return original ? AyuStrings.get(new String[]{"Original", "Исходное"}) : lines == 2160 ? "4K" : lines == 1440 ? "2K" : lines + "p";
        }

        private static int lines(int side) {
            int found = side;
            for (int usual : new int[]{144, 240, 360, 480, 720, 1080, 1440, 2160}) {
                if (side >= usual) {
                    found = usual;
                }
            }
            return found;
        }
    }

    public interface Host {
        void choose(int index);

        /** The finger has gone and another stop was chosen. */
        void chosen();

        /** Draws the picture under the glass, out of focus; the canvas is that of the window. */
        void behind(Canvas canvas);
    }

    private final Host host;
    private final ArrayList<Level> levels = new ArrayList<>();
    private int index, before;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG), rim = new Paint(Paint.ANTI_ALIAS_FLAG), knob = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final AnimatedTextView.AnimatedTextDrawable title, weight;
    private final AnimatedFloat place = new AnimatedFloat(this, 0, 380, CubicBezierInterpolator.EASE_OUT_QUINT);
    private final AnimatedFloat grip = new AnimatedFloat(this, 0, 240, CubicBezierInterpolator.EASE_OUT_QUINT);
    private final AnimatedFloat stretch = new AnimatedFloat(this, 0, 260, CubicBezierInterpolator.EASE_OUT_QUINT);
    private final AnimatedFloat[] kinds = new AnimatedFloat[KINDS.length];
    private final AnimatedFloat known = new AnimatedFloat(this, 0, 300, CubicBezierInterpolator.EASE_OUT_QUINT);
    private AnimatedFloat[] stops = new AnimatedFloat[0];
    private final RectF card = new RectF(), shape = new RectF();
    private final RectF[] badges = {new RectF(), new RectF(), new RectF()};
    private final Path path = new Path();
    private boolean held;
    private int pressed = -1;
    private float finger;

    public LuxQualityPicker(Context context, Host host) {
        super(context);
        this.host = host;
        title = number(24, Gravity.LEFT);
        weight = number(18, Gravity.RIGHT);
        for (int i = 0; i < kinds.length; i++) {
            kinds[i] = new AnimatedFloat(this, 0, 280, CubicBezierInterpolator.EASE_OUT_QUINT);
        }
        rim.setStyle(Paint.Style.STROKE);
        rim.setStrokeWidth(dpf2(1));
        knob.setColor(0xFFFFFFFF);
        knob.setShadowLayer(dpf2(6), 0, dpf2(2), 0x66000000);
        setFocusable(true);
        setAccessibilityDelegate(new IntSeekBarAccessibilityDelegate() {
            @Override
            protected int getProgress() {
                return index;
            }

            @Override
            protected void setProgress(int progress) {
                before = index;
                select(progress);
                finish();
            }

            @Override
            protected int getMaxValue() {
                return Math.max(0, levels.size() - 1);
            }

            @Override
            protected CharSequence getContentDescription(View view) {
                final String what = AyuStrings.get(new String[]{"Video quality", "Качество видео"});
                return levels.isEmpty() ? what : what + ", " + levels.get(index).name() + ", " + weight(levels.get(index));
            }
        });
    }

    private AnimatedTextView.AnimatedTextDrawable number(int size, int gravity) {
        final AnimatedTextView.AnimatedTextDrawable drawable = new AnimatedTextView.AnimatedTextDrawable(true, true, true);
        drawable.setAnimationProperties(0.35f, 0, 320, CubicBezierInterpolator.EASE_OUT_QUINT);
        drawable.setTypeface(AndroidUtilities.bold());
        drawable.setTextSize(dp(size));
        drawable.setTextColor(0xFFFFFFFF);
        drawable.setGravity(gravity);
        drawable.setCallback(this);
        return drawable;
    }

    /** What there is to choose from, and what is chosen now. */
    public void set(ArrayList<Level> levels, int index) {
        this.levels.clear();
        this.levels.addAll(levels);
        this.index = this.before = Math.max(0, Math.min(levels.size() - 1, index));
        held = false;
        pressed = -1;
        if (stops.length != levels.size()) {
            stops = new AnimatedFloat[levels.size()];
            for (int i = 0; i < stops.length; i++) {
                stops[i] = new AnimatedFloat(this, 0, 260, CubicBezierInterpolator.EASE_OUT_QUINT);
            }
        }
        place.set(share(this.index), true);
        known.set(0, true);
        stretch.set(0, true);
        write(false);
        invalidate();
    }

    /** The sizes of the files are known now. */
    public void weighed() {
        write(true);
        invalidate();
    }

    private String weight(Level level) {
        return level.weight <= 0 ? "" : (level.original ? "" : "≈ ") + AndroidUtilities.formatFileSize(level.weight);
    }

    private void write(boolean animated) {
        if (!levels.isEmpty()) {
            title.setText(levels.get(index).name(), animated);
            weight.setText(weight(levels.get(index)), animated);
        }
    }

    private float share(int index) {
        return levels.size() < 2 ? 1 : index / (float) (levels.size() - 1);
    }

    private void select(int to) {
        to = Math.max(0, Math.min(levels.size() - 1, to));
        if (levels.isEmpty() || to == index) {
            return;
        }
        index = to;
        try {
            performHapticFeedback(to == levels.size() - 1 ? HapticFeedbackConstants.KEYBOARD_TAP : HapticFeedbackConstants.CLOCK_TICK);
        } catch (Exception ignore) {
        }
        host.choose(to);
        write(true);
        invalidate();
    }

    private void finish() {
        if (index != before) {
            before = index;
            host.chosen();
        }
    }

    private float lineLeft() {
        return card.left + dp(16);
    }

    private float lineRight() {
        return card.right - dp(16);
    }

    /** Where the middle of the knob stands. */
    private float x(float share) {
        return AndroidUtilities.lerp(lineLeft() + dpf2(KNOB / 2f), lineRight() - dpf2(KNOB / 2f), share);
    }

    private float lineY() {
        return card.top + dp(86);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldWidth, int oldHeight) {
        card.set(dp(SIDE), dp(4), w - dp(SIDE), h - dp(SIDE));
        line.setShader(new LinearGradient(x(0), 0, x(1), 0, COLORS, null, Shader.TileMode.CLAMP));
        rim.setShader(new LinearGradient(card.left, card.top, card.left + card.height(), card.bottom,
            new int[]{0x80FFFFFF, 0x2BFFFFFF, 0x17FFFFFF, 0x4DFFFFFF}, new float[]{0, 0.35f, 0.65f, 1}, Shader.TileMode.CLAMP));
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent event) {
        final float x = event.getX(), y = event.getY();
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (levels.isEmpty() || !card.contains(x, y)) {
                    return false;
                }
                before = index;
                pressed = -1;
                if (y > card.bottom - dp(ROW)) {
                    for (int i = 0; i < badges.length; i++) {
                        if (!badges[i].isEmpty() && x > badges[i].left - dp(5) && x < badges[i].right + dp(5)) {
                            pressed = i;
                        }
                    }
                } else if (y > lineY() - dp(30)) {
                    held = true;
                    finger = finger(x);
                    select(near(finger));
                }
                if (getParent() != null) {
                    getParent().requestDisallowInterceptTouchEvent(true);
                }
                invalidate();
                return true;
            case MotionEvent.ACTION_MOVE:
                if (held) {
                    finger = finger(x);
                    select(near(finger));
                    invalidate();
                }
                return true;
            case MotionEvent.ACTION_UP:
                if (pressed >= 0 && badges[pressed].contains(Math.max(badges[pressed].left, Math.min(badges[pressed].right - 1, x)), badges[pressed].centerY())
                        && y > card.bottom - dp(ROW + 12) && Math.abs(x - badges[pressed].centerX()) < badges[pressed].width() / 2 + dp(12)) {
                    kind(pressed);
                }
            case MotionEvent.ACTION_CANCEL:
                held = false;
                pressed = -1;
                finish();
                invalidate();
                return true;
            default:
                return true;
        }
    }

    private float finger(float x) {
        final float from = x(0), to = x(1);
        return to <= from ? 1 : Math.max(0, Math.min(1, (x - from) / (to - from)));
    }

    private int near(float share) {
        return Math.round(share * (levels.size() - 1));
    }

    /** The best stop of this kind; touched once more, the next smaller one of the same kind, and round again. */
    private void kind(int kind) {
        int best = -1;
        for (int i = 0; i < levels.size(); i++) {
            if (levels.get(i).kind() == kind) {
                best = i;
            }
        }
        if (best < 0) {
            return;
        }
        final boolean again = levels.get(index).kind() == kind && index > 0 && levels.get(index - 1).kind() == kind;
        select(again ? index - 1 : best);
    }

    private boolean has(int kind) {
        for (Level level : levels) {
            if (level.kind() == kind) {
                return true;
            }
        }
        return false;
    }

    private static int color(float share) {
        final float at = Math.max(0, Math.min(1, share)) * (COLORS.length - 1);
        final int from = Math.min(COLORS.length - 2, (int) at);
        return ColorUtils.blendARGB(COLORS[from], COLORS[from + 1], at - from);
    }

    @Override
    protected boolean verifyDrawable(@NonNull Drawable who) {
        return who == title || who == weight || super.verifyDrawable(who);
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        final float radius = dpf2(28);
        path.rewind();
        path.addRoundRect(card, radius, radius, Path.Direction.CW);
        canvas.save();
        canvas.clipPath(path);
        canvas.translate(-getX(), -getY());
        host.behind(canvas);
        canvas.restore();
        paint.setColor(0x6B0B0B10);
        canvas.drawRoundRect(card, radius, radius, paint);
        shape.set(card);
        shape.inset(dpf2(0.5f), dpf2(0.5f));
        canvas.drawRoundRect(shape, radius, radius, rim);
        if (levels.isEmpty()) {
            return;
        }
        final float shown = place.set(held ? finger : share(index), held);
        drawNumbers(canvas, color(shown));
        drawLine(canvas, shown);
        drawStops(canvas);
        drawBadges(canvas, color(share(index)));
    }

    private void drawNumbers(Canvas canvas, int color) {
        final Level level = levels.get(index), best = levels.get(levels.size() - 1);
        final int left = (int) card.left + dp(20), right = (int) card.right - dp(20), top = (int) card.top + dp(11);
        title.setBounds(left, top, right, top + dp(30));
        title.draw(canvas);
        weight.setTextColor(color);
        weight.setBounds(left, top, right, top + dp(30));
        weight.draw(canvas);
        text.setTypeface(null);
        text.setTextSize(dpf2(12.5f));
        text.setColor(0x99FFFFFF);
        text.setTextAlign(Paint.Align.LEFT);
        final float y = top + dp(43);
        canvas.drawText(level.width + "×" + level.height, left, y, text);
        final String note = level.original ? AyuStrings.get(new String[]{"not compressed", "без сжатия"})
                : best.original && best.weight > 0 ? AyuStrings.get(new String[]{"of ", "из "}) + AndroidUtilities.formatFileSize(best.weight) : "";
        text.setTextAlign(Paint.Align.RIGHT);
        canvas.drawText(note, right, y, text);
    }

    private void drawLine(Canvas canvas, float shown) {
        final float y = lineY(), half = dpf2(LINE / 2f), press = grip.set(held);
        final float left = lineLeft(), right = lineRight(), middle = x(shown);
        final int color = color(shown);
        shape.set(left, y - half, right, y + half);
        paint.setColor(0x26FFFFFF);
        canvas.drawRoundRect(shape, half, half, paint);
        // the coloured part ends in the middle of the knob, which is a bit larger than the line is high
        shape.right = Math.min(right, middle + half);
        canvas.drawRoundRect(shape, half, half, line);
        shape.set(left + half, y - half + dpf2(2.5f), Math.max(left + half, middle), y - half + dpf2(4));
        paint.setColor(0x40FFFFFF);
        canvas.drawRoundRect(shape, dpf2(1), dpf2(1), paint);
        for (int i = 0; i < levels.size(); i++) {
            final float at = x(share(i));
            paint.setColor(at < middle ? 0xB3FFFFFF : 0x73FFFFFF);
            canvas.drawCircle(at, y, dpf2(2.6f), paint);
        }
        // while it moves it is drawn out like a drop
        final float drop = stretch.set(held ? Math.min(1, Math.abs(finger - share(index)) * (levels.size() - 1) * 2) : Math.min(1, Math.abs(share(index) - shown) * 6));
        final float size = dpf2(KNOB / 2f) * (1 + 0.16f * press), wide = size * (1 + 0.22f * drop), high = size * (1 - 0.1f * drop);
        paint.setColor(ColorUtils.setAlphaComponent(color, 0x4D));
        final float glow = dpf2(5) * press;
        shape.set(middle - wide - glow, y - high - glow, middle + wide + glow, y + high + glow);
        canvas.drawRoundRect(shape, high + glow, high + glow, paint);
        shape.inset(glow, glow);
        canvas.drawRoundRect(shape, high, high, knob);
        paint.setColor(color);
        canvas.drawCircle(middle, y, dpf2(6.5f) + dpf2(1.5f) * press, paint);
    }

    private void drawStops(Canvas canvas) {
        final float y = lineY() + dp(36);
        final float seen = known.set(levels.get(levels.size() - 1).weight > 0);
        text.setTextAlign(Paint.Align.LEFT);
        for (int i = 0; i < levels.size(); i++) {
            final Level level = levels.get(i);
            final float active = stops[i].set(i == index);
            text.setTypeface(AndroidUtilities.bold());
            text.setTextSize(dpf2(12.5f));
            text.setColor(ColorUtils.blendARGB(0x8CFFFFFF, 0xFFFFFFFF, active));
            middle(canvas, level.name(), x(share(i)), y);
            if (level.weight > 0) {
                text.setTypeface(null);
                text.setTextSize(dpf2(10.5f));
                final int color = ColorUtils.blendARGB(0x66FFFFFF, 0xE6FFFFFF, active);
                text.setColor(ColorUtils.setAlphaComponent(color, (int) ((color >>> 24) * seen)));
                middle(canvas, AndroidUtilities.formatFileSize(level.weight), x(share(i)), y + dp(14));
            }
        }
    }

    /** In the middle under its stop, but never outside the glass. */
    private void middle(Canvas canvas, String written, float x, float y) {
        final float wide = text.measureText(written);
        canvas.drawText(written, Math.max(lineLeft(), Math.min(lineRight() - wide, x - wide / 2)), y, text);
    }

    private void drawBadges(Canvas canvas, int color) {
        final int now = levels.get(index).kind();
        final float y = card.bottom - dp(ROW) / 2f - dp(1), half = dp(14), gap = dp(6);
        text.setTypeface(AndroidUtilities.bold());
        text.setTextSize(dpf2(13));
        text.setTextAlign(Paint.Align.CENTER);
        float all = 0;
        final float[] wide = new float[KINDS.length];
        for (int i = 0; i < KINDS.length; i++) {
            if (has(i)) {
                wide[i] = AndroidUtilities.lerp(dp(40), dp(46), kinds[i].set(i == now));
                all += wide[i] + (all > 0 ? gap : 0);
            }
        }
        float x = card.centerX() - all / 2;
        for (int i = 0; i < KINDS.length; i++) {
            if (wide[i] == 0) {
                badges[i].setEmpty();
                continue;
            }
            badges[i].set(x, y - half, x + wide[i], y + half);
            x += wide[i] + gap;
            final float active = kinds[i].get();
            paint.setColor(ColorUtils.blendARGB(pressed == i ? 0x40FFFFFF : 0x1FFFFFFF, color, active));
            canvas.drawRoundRect(badges[i], dp(9), dp(9), paint);
            text.setColor(ColorUtils.blendARGB(0xB3FFFFFF, 0xFFFFFFFF, active));
            canvas.drawText(KINDS[i], badges[i].centerX(), y - (text.ascent() + text.descent()) / 2, text);
        }
    }
}
