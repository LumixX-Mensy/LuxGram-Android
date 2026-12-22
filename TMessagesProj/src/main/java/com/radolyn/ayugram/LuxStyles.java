/*
 * LuxGram. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.Gravity;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AnimatedFloat;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.LayoutHelper;

import java.util.function.IntConsumer;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

/** The ten styles as small pictures of a chat, two in a line. */
@SuppressLint("ViewConstructor")
public class LuxStyles extends LinearLayout {

    private static final int COLUMNS = 2;

    private final Theme.ResourcesProvider resources;
    private final Tile[] tiles = new Tile[LuxStyle.STYLES.length];

    public LuxStyles(Context context, Theme.ResourcesProvider resources, IntConsumer picked) {
        super(context);
        this.resources = resources;
        setOrientation(VERTICAL);
        setPadding(dp(16), dp(4), dp(16), dp(14));
        LinearLayout line = null;
        for (int i = 0; i < tiles.length; i++) {
            if (i % COLUMNS == 0) {
                line = new LinearLayout(context);
                addView(line, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 10, 0, 0));
            }
            final int index = i;
            tiles[i] = new Tile(context, i);
            tiles[i].setOnClickListener(v -> picked.accept(index));
            line.addView(tiles[i], LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, i % COLUMNS == 0 ? 0 : 12, 0, 0, 0));
        }
    }

    public void update() {
        for (Tile tile : tiles) tile.update();
    }

    private class Tile extends LinearLayout {

        private final int index;
        private final Picture picture;
        private final TextView label;

        Tile(Context context, int index) {
            super(context);
            this.index = index;
            setOrientation(VERTICAL);
            picture = new Picture(context, index);
            addView(picture, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 84));
            label = LuxRow.text(context, 13);
            label.setGravity(Gravity.CENTER_HORIZONTAL);
            label.setText(LuxStyle.STYLES[index].name());
            addView(label, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 6, 0, 0));
            setContentDescription(LuxStyle.STYLES[index].name());
            update();
        }

        void update() {
            final boolean chosen = LuxStyle.current() == index;
            setSelected(chosen);
            label.setTypeface(chosen ? AndroidUtilities.bold() : null);
            label.setTextColor(Theme.getColor(chosen ? Theme.key_windowBackgroundWhiteBlueText : Theme.key_windowBackgroundWhiteBlackText, resources));
            picture.invalidate();
        }

        @Override
        public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo node) {
            super.onInitializeAccessibilityNodeInfo(node);
            node.setClassName("android.widget.RadioButton");
            node.setCheckable(true);
            node.setChecked(isSelected());
        }
    }

    private class Picture extends View {

        private final int index;
        private final LuxStyle.Style style;
        private final Paint back = new Paint(Paint.ANTI_ALIAS_FLAG), mine = new Paint(Paint.ANTI_ALIAS_FLAG), paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final AnimatedFloat chosen = new AnimatedFloat(this, 0, 220, CubicBezierInterpolator.EASE_OUT_QUINT);

        Picture(Context context, int index) {
            super(context);
            this.index = index;
            this.style = LuxStyle.STYLES[index];
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            if (style.scene != 0 && w > 0 && h > 0) { // the scene itself, as it will stand behind the screens
                final Bitmap scene = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                LuxScene.paint(new Canvas(scene), style, w, h);
                back.setShader(new BitmapShader(scene, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
            } else {
                back.setShader(new LinearGradient(0, 0, w, h, style.background, null, Shader.TileMode.CLAMP));
            }
            mine.setShader(new LinearGradient(w * 0.35f, 0, w, 0, style.out1, style.out2, Shader.TileMode.CLAMP));
        }

        private void bubble(Canvas canvas, float left, float top, float right, float bottom, Paint fill, int line, float share) {
            rect.set(left, top, right, bottom);
            canvas.drawRoundRect(rect, dp(9), dp(9), fill);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(line);
            rect.set(left + dp(9), (top + bottom) / 2f - dpf2(1.75f), left + dp(9) + (right - left - dp(18)) * share, (top + bottom) / 2f + dpf2(1.75f));
            canvas.drawRoundRect(rect, dp(2), dp(2), paint);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            final float w = getWidth(), h = getHeight(), on = chosen.set(LuxStyle.current() == index), radius = dp(14);
            rect.set(0, 0, w, h);
            canvas.drawRoundRect(rect, radius, radius, back);

            paint.setStyle(Paint.Style.FILL);
            paint.setColor(style.scene != 0 ? style.card : style.in);
            final boolean darkBubble = AndroidUtilities.computePerceivedBrightness(style.in) < 0.5f;
            final boolean darkOut = AndroidUtilities.computePerceivedBrightness(style.out1) < 0.8f;
            final Paint theirs = new Paint(paint);
            bubble(canvas, dp(10), dp(12), w * 0.62f, dp(36), theirs, darkBubble ? 0x73FFFFFF : 0x40000000, 0.8f);
            bubble(canvas, w * 0.36f, dp(46), w - dp(10), dp(70), mine, darkOut ? 0xCCFFFFFF : 0x59000000, 0.7f);

            if (style.scene == LuxScene.WINTER) {
                paint.setColor(0xFFFFFFFF);
                for (int i = 1; i < 17; i++) { // the same flakes every time, none in the round corner
                    canvas.drawCircle((i * 61 % 100) / 100f * w, (i * 37 % 100) / 100f * h, dpf2(1f + i % 3 * 0.6f), paint);
                }
            }
            if (style.scene != 0) { // the light along the edge of the card
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(dpf2(1f));
                paint.setColor(style.edge);
                rect.set(dp(10), dp(12), w * 0.62f, dp(36));
                canvas.drawRoundRect(rect, dp(9), dp(9), paint);
            }

            final float line = on > 0 ? dpf2(1f + 1.6f * on) : dpf2(1f);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(line);
            paint.setColor(on > 0 ? Theme.multAlpha(Theme.getColor(Theme.key_featuredStickers_addButton, resources), 0.3f + 0.7f * on)
                    : Theme.multAlpha(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resources), 0.14f));
            rect.set(line / 2, line / 2, w - line / 2, h - line / 2);
            canvas.drawRoundRect(rect, radius - line / 2, radius - line / 2, paint);
        }
    }
}
