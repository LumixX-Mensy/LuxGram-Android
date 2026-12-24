/*
 * LuxGram. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.drawable.Drawable;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AnimatedFloat;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.LayoutHelper;

import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

/** One of several answers, each with its own picture, all of them in sight. */
public class LuxTiles extends LinearLayout {

    private final Theme.ResourcesProvider resources;
    private final IntSupplier selected;
    private final TextView info;
    private Tile[] tiles;

    /** @param columns how many tiles stand in a line */
    public LuxTiles(Context context, Theme.ResourcesProvider resources, String title, String about, int columns, IntSupplier selected) {
        super(context);
        this.resources = resources;
        this.selected = selected;
        this.columns = columns;
        setOrientation(VERTICAL);
        setPadding(dp(16), dp(12), dp(16), dp(12));
        final TextView name = LuxRow.text(context, 16);
        name.setText(title);
        name.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resources));
        addView(name, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 2, 0, 2, 0));
        info = LuxRow.text(context, 13);
        info.setLineSpacing(dp(1), 1f);
        info.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText2, resources));
        addView(info, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 2, 3, 2, 0));
        setInfo(about);
    }

    private final int columns;
    private int best = -1;

    /** The recommended answer is green when it is chosen, not blue. To be called before fill(). */
    public LuxTiles best(int answer) {
        best = answer;
        return this;
    }

    public void setInfo(String about) {
        info.setText(about);
        info.setVisibility(TextUtils.isEmpty(about) ? GONE : VISIBLE);
    }

    /** `pictures` are icons; where there is none the tile shows its text from `texts`. `order` says where each answer stands. */
    public LuxTiles fill(int[] pictures, String[] texts, String[] labels, int[] order, IntConsumer picked) {
        final int count = order != null ? order.length : labels != null ? labels.length : texts.length;
        tiles = new Tile[count];
        LinearLayout line = null;
        for (int i = 0; i < count; i++) {
            final int answer = order != null ? order[i] : i;
            if (i % columns == 0) {
                line = new LinearLayout(getContext());
                line.setBaselineAligned(false);
                addView(line, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 10, 0, 0));
            }
            final Tile tile = new Tile(getContext(), answer, pictures == null ? 0 : pictures[answer], texts == null ? null : texts[answer], labels == null ? null : labels[answer]);
            tile.setOnClickListener(v -> {
                if (selected.getAsInt() == answer) return;
                picked.accept(answer);
                for (Tile other : tiles) other.update();
            });
            tiles[i] = tile;
            line.addView(tile, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, i % columns == 0 ? 0 : 8, 0, 0, 0));
        }
        for (int i = count; i % columns != 0; i++) {
            line.addView(new View(getContext()), LayoutHelper.createLinear(0, 1, 1f, 8, 0, 0, 0));
        }
        return this;
    }

    public void update() {
        for (Tile tile : tiles) tile.update();
    }

    private class Tile extends LinearLayout {

        private final int answer;
        private final Box box;
        private final TextView label;

        Tile(Context context, int answer, int picture, String text, String name) {
            super(context);
            this.answer = answer;
            setOrientation(VERTICAL);
            box = new Box(context, answer, picture, text);
            addView(box, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 52));
            label = LuxRow.text(context, 12);
            label.setGravity(Gravity.CENTER_HORIZONTAL);
            label.setText(name);
            label.setVisibility(name == null ? GONE : VISIBLE);
            addView(label, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 5, 0, 0));
            setContentDescription(name != null ? name : text);
            update();
        }

        void update() {
            final boolean chosen = selected.getAsInt() == answer;
            setSelected(chosen);
            label.setTextColor(Theme.getColor(chosen ? answer == best ? Theme.key_color_green : Theme.key_windowBackgroundWhiteBlueText : Theme.key_windowBackgroundWhiteGrayText2, resources));
            box.invalidate();
        }

        @Override
        public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo node) {
            super.onInitializeAccessibilityNodeInfo(node);
            node.setClassName("android.widget.RadioButton");
            node.setCheckable(true);
            node.setChecked(selected.getAsInt() == answer);
        }
    }

    private class Box extends View {

        private final int answer;
        private final Drawable picture;
        private final String text;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint textPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final AnimatedFloat chosen = new AnimatedFloat(this, 0, 220, CubicBezierInterpolator.EASE_OUT_QUINT);

        Box(Context context, int answer, int picture, String text) {
            super(context);
            this.answer = answer;
            this.picture = picture == 0 ? null : ContextCompat.getDrawable(context, picture).mutate();
            this.text = text;
            textPaint.setTypeface(AndroidUtilities.bold());
            textPaint.setTextAlign(Paint.Align.CENTER);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            final float on = chosen.set(selected.getAsInt() == answer);
            final int accent = Theme.getColor(answer == best ? Theme.key_color_green : Theme.key_featuredStickers_addButton, resources);
            final int grey = Theme.getColor(Theme.key_windowBackgroundWhiteGrayIcon, resources);
            final int black = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resources);
            final float line = dpf2(1.8f), radius = dp(12);
            AndroidUtilities.rectTmp.set(0, 0, getWidth(), getHeight());
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(ColorUtils.blendARGB(Theme.multAlpha(black, 0.05f), Theme.multAlpha(accent, 0.12f), on));
            canvas.drawRoundRect(AndroidUtilities.rectTmp, radius, radius, paint);
            if (on > 0) {
                AndroidUtilities.rectTmp.inset(line / 2, line / 2);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(line);
                paint.setColor(Theme.multAlpha(accent, on));
                canvas.drawRoundRect(AndroidUtilities.rectTmp, radius - line / 2, radius - line / 2, paint);
            }
            final int color = ColorUtils.blendARGB(grey, accent, on);
            final float cx = getWidth() / 2f, cy = getHeight() / 2f;
            if (picture != null) {
                final int half = dp(12);
                picture.setColorFilter(new PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN));
                picture.setBounds((int) cx - half, (int) cy - half, (int) cx + half, (int) cy + half);
                picture.draw(canvas);
            } else if (text != null) {
                textPaint.setColor(color);
                float size = dp(16);
                textPaint.setTextSize(size);
                final float room = getWidth() - dp(8), width = textPaint.measureText(text);
                if (width > room) textPaint.setTextSize(size * room / width);
                canvas.drawText(text, cx, cy - (textPaint.ascent() + textPaint.descent()) / 2f, textPaint);
            }
        }
    }
}
