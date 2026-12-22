/*
 * LuxGram. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.drawable.InsetDrawable;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AnimatedFloat;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.glass.GlassTabView;
import org.telegram.ui.DialogsActivity;
import org.telegram.ui.MainTabsLayout;

import java.util.ArrayList;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

/** The bar with the tabs as it will be, and under it the list: a tick shows or hides a tab, the handle moves it. */
@SuppressLint("ViewConstructor")
public final class LuxTabsEditor extends LinearLayout {

    private static final int ROW = 52, HANDLE = 64;

    private final int account;
    private final Runnable changed, refused;
    private final Bar bar;
    private final Rows rows;

    /** @param refused the last tabs that have to stay were tapped */
    public LuxTabsEditor(Context context, Theme.ResourcesProvider resources, int account, Runnable changed, Runnable refused) {
        super(context);
        this.account = account;
        this.changed = changed;
        this.refused = refused;
        setOrientation(VERTICAL);
        bar = new Bar(context, resources);
        addView(bar, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 112, 8, 8, 8, 4));
        rows = new Rows(context, resources);
        addView(rows, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 4, 0, 4));
        update();
    }

    public void update() {
        bar.arrange();
        rows.arrange(true);
    }

    /** The real tabs over the wallpaper. */
    private final class Bar extends LuxPreview {

        private final MainTabsLayout tabs;
        private final GlassTabView[] views = new GlassTabView[LuxTabs.COUNT];
        private boolean arranged;

        Bar(Context context, Theme.ResourcesProvider resources) {
            super(context, resources, 112);
            tabs = new MainTabsLayout(context, resources);
            tabs.setClipChildren(false);
            final int edge = dp(DialogsActivity.MAIN_TABS_MARGIN + 4);
            tabs.setPadding(edge, edge, edge, edge);
            tabs.setBackground(new InsetDrawable(Theme.createRoundRectDrawable(dp(DialogsActivity.MAIN_TABS_HEIGHT / 2f),
                    Theme.multAlpha(color(Theme.key_windowBackgroundWhite), 0.92f)), dp(DialogsActivity.MAIN_TABS_MARGIN)));
            for (int tab = 0; tab < views.length; tab++) {
                views[tab] = LuxTabs.view(context, resources, account, tab);
                views[tab].setSelected(tab == LuxTabs.CHATS, false);
                tabs.addView(views[tab]);
            }
            addView(tabs, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, DialogsActivity.MAIN_TABS_HEIGHT_WITH_MARGINS, Gravity.CENTER));
        }

        void arrange() {
            final int[] shown = LuxTabs.shown(account);
            for (int tab : shown) {
                views[tab].bringToFront();
            }
            for (int tab = 0; tab < views.length; tab++) {
                boolean on = false;
                for (int one : shown) on |= one == tab;
                tabs.setViewVisible(views[tab], on, arranged);
            }
            arranged = true;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            wallpaper(canvas);
        }
    }

    /** The list. A row follows the finger, the others make room. */
    private final class Rows extends FrameLayout {

        private final Row[] views = new Row[LuxTabs.COUNT];
        private ArrayList<Integer> order = new ArrayList<>();
        private Row dragged;
        private float grab;

        Rows(Context context, Theme.ResourcesProvider resources) {
            super(context);
            for (int tab = 0; tab < views.length; tab++) {
                final Row row = views[tab] = new Row(context, resources, tab);
                row.setOnClickListener(v -> {
                    if (!LuxTabs.turn(account, row.tab, !LuxTabs.isShown(account, row.tab))) {
                        AndroidUtilities.shakeViewSpring(row, 4);
                        refused.run();
                        return;
                    }
                    bar.arrange();
                    arrange(true);
                    changed.run();
                });
                addView(row, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, ROW));
            }
        }

        void arrange(boolean animated) {
            order = LuxTabs.all(account);
            for (Row row : views) {
                final int place = order.indexOf(row.tab);
                row.setVisibility(place < 0 ? GONE : VISIBLE);
                if (place >= 0) move(row, place, animated && row.placed);
                row.placed = place >= 0;
                row.invalidate();
            }
            requestLayout();
        }

        private void move(Row row, int place, boolean animated) {
            row.animate().cancel();
            if (animated) {
                row.animate().translationY(dp(ROW) * place).translationZ(0).setDuration(280).setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT).start();
            } else {
                row.setTranslationY(dp(ROW) * place);
            }
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(dp(ROW) * Math.max(1, order.size()), MeasureSpec.EXACTLY));
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent event) {
            if (event.getActionMasked() != MotionEvent.ACTION_DOWN) return dragged != null;
            final boolean onHandle = LocaleController.isRTL ? event.getX() < dp(HANDLE) : event.getX() > getWidth() - dp(HANDLE);
            final int place = (int) (event.getY() / dp(ROW));
            if (!onHandle || place < 0 || place >= order.size()) return false;
            dragged = views[order.get(place)];
            grab = event.getY() - dragged.getTranslationY();
            dragged.animate().cancel();
            dragged.setTranslationZ(dp(6));
            dragged.invalidate();
            getParent().requestDisallowInterceptTouchEvent(true);
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS, HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING);
            return true;
        }

        @SuppressLint("ClickableViewAccessibility")
        @Override
        public boolean onTouchEvent(MotionEvent event) {
            if (dragged == null) return super.onTouchEvent(event);
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_MOVE: {
                    final float y = Math.max(0, Math.min(dp(ROW) * (order.size() - 1), event.getY() - grab));
                    dragged.setTranslationY(y);
                    final int place = Math.round(y / dp(ROW));
                    if (order.indexOf(dragged.tab) != place) {
                        order.remove((Integer) dragged.tab);
                        order.add(place, dragged.tab);
                        LuxTabs.setOrder(account, order);
                        for (int i = 0; i < order.size(); i++) {
                            if (views[order.get(i)] != dragged) move(views[order.get(i)], i, true);
                        }
                        bar.arrange();
                        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    }
                    break;
                }
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL: {
                    final Row row = dragged;
                    dragged = null;
                    move(row, order.indexOf(row.tab), true);
                    row.invalidate();
                    changed.run();
                    break;
                }
            }
            return true;
        }

        boolean isDragged(Row row) {
            return row == dragged;
        }
    }

    /** A tick, the sign and the name of a tab, and three lines to hold it by. */
    private final class Row extends LuxPreview {

        final int tab;
        boolean placed;
        private final AnimatedFloat ticked = animated(), held = animated();
        private final Path mark = new Path();

        Row(Context context, Theme.ResourcesProvider resources, int tab) {
            super(context, resources, ROW);
            this.tab = tab;
            setBackground(Theme.createSelectorDrawable(color(Theme.key_listSelector), Theme.RIPPLE_MASK_ALL));
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
            ticked.set(LuxTabs.isShown(account, tab), true);
        }

        @Override
        public boolean dispatchTouchEvent(MotionEvent event) {
            return onTouchEvent(event);
        }

        @Override
        public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo node) {
            super.onInitializeAccessibilityNodeInfo(node);
            node.setClassName("android.widget.CheckBox");
            node.setCheckable(true);
            node.setChecked(LuxTabs.isShown(account, tab));
            node.setContentDescription(LuxTabs.title(tab));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            final float on = ticked.set(LuxTabs.isShown(account, tab)), lifted = held.set(rows != null && rows.isDragged(this));
            final boolean fixed = tab == LuxTabs.CHATS, right = LocaleController.isRTL;
            if (lifted > 0.01f) {
                round(canvas, dp(4), dp(2), getWidth() - dp(4), getHeight() - dp(2), dp(14), Theme.multAlpha(color(Theme.key_windowBackgroundWhite), lifted));
                round(canvas, dp(4), dp(2), getWidth() - dp(4), getHeight() - dp(2), dp(14), Theme.multAlpha(accent(), 0.10f * lifted));
            }
            final float middle = getHeight() / 2f, side = dp(20), top = middle - side / 2f, left = right ? getWidth() - dp(18) - side : dp(18);
            paint.setShader(null);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dpf2(1.8f));
            paint.setColor(Theme.multAlpha(grey(), 1f - on));
            rect.set(left + dp(1), top + dp(1), left + side - dp(1), top + side - dp(1));
            canvas.drawRoundRect(rect, dp(6), dp(6), paint);
            if (on > 0.01f) {
                final float cut = side / 2f * (1f - on);
                round(canvas, left + cut, top + cut, left + side - cut, top + side - cut, dp(6), fixed ? Theme.multAlpha(grey(), 0.6f) : accent());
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
            final float alpha = 0.45f + 0.55f * on;
            icon(canvas, LuxTabs.icon(tab), right ? getWidth() - dp(66) : dp(66), middle, 24, Theme.multAlpha(color(Theme.key_windowBackgroundWhiteGrayIcon), alpha));
            final String name = LuxTabs.title(tab), note = fixed ? t("always here", "всегда на месте") : null;
            final float room = getWidth() - dp(94 + HANDLE);
            final float wide = Math.min(room, width(name, 16, false));
            text(canvas, name, right ? getWidth() - dp(94) - wide : dp(94), middle + dpf2(note == null ? 5.6f : -1.5f), 16, Theme.multAlpha(black(), alpha), false, room);
            if (note != null) {
                text(canvas, note, right ? getWidth() - dp(94) - Math.min(room, width(note, 13, false)) : dp(94), middle + dpf2(15), 13, grey(), false, room);
            }
            icon(canvas, R.drawable.list_reorder, right ? dp(30) : getWidth() - dp(30), middle, 24, Theme.multAlpha(lifted > 0.5f ? accent() : grey(), 0.9f));
        }
    }
}
