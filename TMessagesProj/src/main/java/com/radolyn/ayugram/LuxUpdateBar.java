/*
 * LuxGram: the bar of the beta version of Telegram for Android. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

import android.app.Activity;
import android.graphics.Canvas;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AnimatedTextView;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.MediaActionDrawable;
import org.telegram.ui.Components.RadialProgress2;
import org.telegram.ui.IUpdateLayout;

import static org.telegram.messenger.AndroidUtilities.dp;

/** The bar below the chats while there is a newer LuxGram. */
public class LuxUpdateBar extends IUpdateLayout {

    private final Activity activity;
    private final ViewGroup container;
    private FrameLayout bar;
    private AnimatedTextView text;
    private RadialProgress2 icon;
    private boolean visible;

    public LuxUpdateBar(Activity activity, ViewGroup container) {
        super(activity, container);
        this.activity = activity;
        this.container = container;
    }

    private void create() {
        if (bar != null) {
            return;
        }
        bar = new FrameLayout(activity);
        bar.setVisibility(View.INVISIBLE);
        bar.setTranslationY(dp(44));
        bar.setBackground(Theme.getSelectorDrawable(0x40ffffff, false));
        bar.setOnClickListener(v -> {
            if (LuxUpdate.isChecking()) {
                return;
            }
            if (LuxUpdate.isDownloading()) {
                LuxUpdate.cancel();
            } else if (LuxUpdate.file() != null) {
                LuxUpdate.install(activity);
            } else {
                LuxUpdate.show(activity);
            }
        });
        text = new AnimatedTextView(activity, true, true, true) {
            @Override
            protected void onDraw(Canvas canvas) {
                canvas.save();
                canvas.translate(dp(15), 0);
                super.onDraw(canvas);
                canvas.translate((getMeasuredWidth() - width()) / 2f - dp(30), dp(11));
                icon.draw(canvas);
                canvas.restore();
            }
        };
        text.setTextSize(dp(15));
        text.setTypeface(AndroidUtilities.bold());
        text.setTextColor(Theme.getColor(Theme.key_featuredStickers_buttonText));
        text.setGravity(Gravity.CENTER);
        bar.addView(text, LayoutHelper.createFrameMatchParent());
        icon = new RadialProgress2(text);
        final int front = Theme.getColor(Theme.key_featuredStickers_buttonText), back = Theme.getColor(Theme.key_featuredStickers_addButton);
        icon.setColors(front, front, back, back);
        icon.setProgressRect(0, 0, dp(22), dp(22));
        icon.setCircleRadius(dp(11));
        icon.setAsMini();
        container.addView(bar, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 44, Gravity.LEFT | Gravity.BOTTOM));
    }

    @Override
    public void updateFileProgress(Object[] args) {
        if (bar != null && LuxUpdate.isDownloading()) {
            icon.setProgress(LuxUpdate.progress(), true);
            text.setText(percent());
            bar.invalidate();
        }
    }

    private static String percent() {
        return LuxFragment.t("Downloading ", "Загрузка ") + (int) (LuxUpdate.progress() * 100) + " %";
    }

    @Override
    public void createUpdateUI(int currentAccount) {
        create();
    }

    @Override
    public void updateAppUpdateViews(int currentAccount, boolean animated) {
        final boolean show = LuxUpdate.get() != null;
        if (show) {
            create();
            if (LuxUpdate.isDownloading()) {
                icon.setIcon(MediaActionDrawable.ICON_CANCEL, true, animated);
                icon.setProgress(LuxUpdate.progress(), true);
                text.setText(percent(), animated);
            } else if (LuxUpdate.isChecking()) {
                text.setText(LuxFragment.t("Checking…", "Проверяю…"), animated);
            } else if (LuxUpdate.file() != null) {
                icon.setIcon(MediaActionDrawable.ICON_UPDATE, true, animated);
                text.setText(LuxFragment.t("Install the new LuxGram", "Установить новый LuxGram"), animated);
            } else {
                icon.setIcon(MediaActionDrawable.ICON_DOWNLOAD, true, animated);
                text.setText(LuxFragment.t("Update LuxGram", "Обновить LuxGram"), animated);
            }
        }
        if (bar == null || visible == show) {
            return;
        }
        visible = show;
        bar.animate().cancel();
        final float y = show ? 0 : dp(44);
        if (show) {
            bar.setVisibility(View.VISIBLE);
        }
        if (animated) {
            bar.animate().translationY(y).setInterpolator(CubicBezierInterpolator.EASE_OUT).setDuration(180).withEndAction(this::hide).start();
        } else {
            bar.setTranslationY(y);
            hide();
        }
    }

    private void hide() {
        if (!visible) {
            bar.setVisibility(View.INVISIBLE);
            container.requestLayout();
        }
    }
}
