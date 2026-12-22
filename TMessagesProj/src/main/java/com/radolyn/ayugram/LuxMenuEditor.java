/*
 * LuxGram. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.Gravity;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import org.telegram.messenger.LocaleController;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AnimatedFloat;
import org.telegram.ui.Components.LayoutHelper;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

/** Ticks on one side, the menu of a message on the other. What loses its tick leaves the menu at once. */
@SuppressLint("ViewConstructor")
public final class LuxMenuEditor extends FrameLayout {

    private static final int ROW = 40, EDGE = 8;

    private final Picture picture;
    private final LinearLayout ticks;

    public LuxMenuEditor(Context context, Theme.ResourcesProvider resources, Runnable changed) {
        super(context);
        ticks = new LinearLayout(context);
        ticks.setOrientation(LinearLayout.VERTICAL);
        ticks.setPadding(0, dp(EDGE), 0, dp(EDGE));
        for (LuxMenu item : LuxMenu.values()) {
            final Tick tick = new Tick(context, resources, item);
            tick.setOnClickListener(v -> {
                item.toggle();
                update();
                changed.run();
            });
            ticks.addView(tick, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, ROW));
        }
        addView(ticks, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        picture = new Picture(context, resources);
        addView(picture, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
    }

    public void update() {
        picture.update();
        for (int i = 0; i < ticks.getChildCount(); i++) {
            ticks.getChildAt(i).invalidate();
        }
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        final int width = MeasureSpec.getSize(widthMeasureSpec), height = dp(ROW) * LuxMenu.values().length + dp(EDGE) * 2;
        final int left = Math.round(width * 0.5f);
        place(ticks, left, LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT, 0);
        place(picture, width - left - dp(EDGE), LocaleController.isRTL ? Gravity.LEFT : Gravity.RIGHT, dp(EDGE));
        super.onMeasure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY));
    }

    private static void place(View view, int width, int gravity, int margin) {
        final LayoutParams params = (LayoutParams) view.getLayoutParams();
        params.width = width;
        params.gravity = gravity | Gravity.TOP;
        params.topMargin = params.bottomMargin = margin;
        params.leftMargin = gravity == Gravity.LEFT ? margin : 0;
        params.rightMargin = gravity == Gravity.RIGHT ? margin : 0;
    }

    /** One name with its tick. */
    private static final class Tick extends LuxPreview {

        private final LuxMenu item;
        private final AnimatedFloat ticked = animated();
        private final Path mark = new Path();

        Tick(Context context, Theme.ResourcesProvider resources, LuxMenu item) {
            super(context, resources, ROW);
            this.item = item;
            setClipToOutline(false);
            setBackground(Theme.createSelectorDrawable(color(Theme.key_listSelector), Theme.RIPPLE_MASK_ALL));
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
            ticked.set(item.on, true);
        }

        @Override
        public boolean dispatchTouchEvent(android.view.MotionEvent event) {
            return onTouchEvent(event);
        }

        @Override
        public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo node) {
            super.onInitializeAccessibilityNodeInfo(node);
            node.setClassName("android.widget.CheckBox");
            node.setCheckable(true);
            node.setChecked(item.on);
            node.setContentDescription(item.title());
        }

        @Override
        protected void onDraw(Canvas canvas) {
            final float on = ticked.set(item.on), side = dp(20), top = (getHeight() - side) / 2f;
            final float left = LocaleController.isRTL ? getWidth() - dp(16) - side : dp(16);
            paint.setShader(null);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dpf2(1.8f));
            paint.setColor(Theme.multAlpha(grey(), 1f - on));
            rect.set(left + dp(1), top + dp(1), left + side - dp(1), top + side - dp(1));
            canvas.drawRoundRect(rect, dp(6), dp(6), paint);
            if (on > 0.01f) {
                final float cut = side / 2f * (1f - on);
                round(canvas, left + cut, top + cut, left + side - cut, top + side - cut, dp(6), accent());
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(dpf2(2f));
                paint.setStrokeCap(Paint.Cap.ROUND);
                paint.setStrokeJoin(Paint.Join.ROUND);
                paint.setColor(Theme.multAlpha(color(Theme.key_featuredStickers_buttonText), on));
                mark.rewind();
                mark.moveTo(left + side * 0.28f, top + side * 0.52f);
                mark.lineTo(left + side * 0.44f, top + side * 0.67f);
                mark.lineTo(left + side * 0.73f, top + side * 0.35f);
                canvas.drawPath(mark, paint);
                paint.setStrokeCap(Paint.Cap.BUTT);
            }
            final String name = item.title();
            final float room = getWidth() - dp(16 + 20 + 12 + 6);
            final float x = LocaleController.isRTL ? left - dp(12) - Math.min(room, width(name, 14.5f, false)) : left + side + dp(12);
            text(canvas, name, x, getHeight() / 2f + dpf2(5), 14.5f, Theme.multAlpha(black(), 0.55f + 0.45f * on), false, room);
        }
    }

    /** The menu as it opens over a chat. */
    private static final class Picture extends LuxPreview {

        private static final int LINE = 36, BUBBLE = 36;

        private final LuxMenu[] items = LuxMenu.values();
        private final AnimatedFloat[] shown = new AnimatedFloat[items.length];
        private final AnimatedFloat empty = animated();
        private final RectF menu = new RectF();
        private final Paint back = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path clip = new Path();

        Picture(Context context, Theme.ResourcesProvider resources) {
            super(context, resources, 0);
            for (int i = 0; i < items.length; i++) {
                shown[i] = animated();
                shown[i].set(items[i].on, true);
            }
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), MeasureSpec.getSize(heightMeasureSpec));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            wallpaper(canvas);
            final String message = t("To the sea? 🏖", "На море? 🏖");
            final float wide = Math.min(width(message, 14, false), getWidth() - dp(40)) + dp(22);
            round(canvas, getWidth() - dp(10) - wide, dp(10), getWidth() - dp(10), dp(10 + BUBBLE), dp(15), color(Theme.key_chat_outBubble));
            text(canvas, message, getWidth() - dp(10) - wide + dp(11), dp(10) + dpf2(BUBBLE / 2f + 5), 14, color(Theme.key_chat_messageTextOut), false, wide - dp(22));

            float lines = 0;
            for (int i = 0; i < items.length; i++) {
                lines += shown[i].set(items[i].on);
            }
            final float nothing = empty.set(LuxMenu.shown() == 0), room = getHeight() - dp(10 + BUBBLE + 8 + 10 + 12);
            final float line = Math.min(dp(LINE), room / items.length);
            menu.set(dp(10), dp(10 + BUBBLE + 8), getWidth() - dp(10), dp(10 + BUBBLE + 8 + 12) + lines * line);
            if (lines > 0.01f) {
                final float alpha = Math.min(1f, lines);
                back.setColor(Theme.multAlpha(color(Theme.key_actionBarDefaultSubmenuBackground), alpha));
                back.setShadowLayer(dp(5), 0, dp(1), Theme.multAlpha(0x38000000, alpha));
                canvas.drawRoundRect(menu, dp(12), dp(12), back);
                canvas.save();
                clip.rewind();
                clip.addRoundRect(menu, dp(12), dp(12), Path.Direction.CW);
                canvas.clipPath(clip);
                float y = menu.top + dp(6);
                final int words = color(Theme.key_actionBarDefaultSubmenuItem), signs = color(Theme.key_actionBarDefaultSubmenuItemIcon);
                for (int i = 0; i < items.length; i++) {
                    final float part = shown[i].get();
                    if (part <= 0.01f) continue;
                    final float middle = y + line * part / 2f;
                    canvas.save();
                    canvas.clipRect(menu.left, y, menu.right, y + line * part);
                    icon(canvas, items[i].icon, menu.left + dp(22), middle, 20, Theme.multAlpha(signs, part));
                    text(canvas, items[i].title(), menu.left + dp(42), middle + dpf2(4.8f), 14, Theme.multAlpha(words, part), false, menu.width() - dp(42 + 10));
                    canvas.restore();
                    y += line * part;
                }
                canvas.restore();
            }
            if (nothing > 0.01f) {
                final String[] about = {t("Nothing is left,", "Пунктов не осталось,"), t("the menu won't open", "меню не откроется")};
                for (int i = 0; i < about.length; i++) {
                    final float w = Math.min(width(about[i], 13, true), getWidth() - dp(40)) + dp(20), x = (getWidth() - w) / 2f, top = getHeight() / 2f + dp(30) * (i - 1);
                    round(canvas, x, top, x + w, top + dp(26), dp(13), Theme.multAlpha(0x73000000, nothing));
                    text(canvas, about[i], x + dp(10), top + dpf2(17.5f), 13, Theme.multAlpha(0xFFFFFFFF, nothing), true, w - dp(20));
                }
            }
        }
    }
}
