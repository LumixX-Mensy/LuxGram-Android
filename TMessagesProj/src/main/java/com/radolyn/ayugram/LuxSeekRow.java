/*
 * LuxGram. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.ui.Components.ScaleStateListAnimator;

import static org.telegram.messenger.AndroidUtilities.dp;

/** In the menu of the gear: how far the buttons under the video move it. */
public final class LuxSeekRow extends LinearLayout {

    private static final String[] SHOWN = {"5", "10", "15", "30", "60"};

    private final TextView[] steps = new TextView[SHOWN.length];

    public LuxSeekRow(Context context, Runnable changed) {
        super(context);
        setOrientation(VERTICAL);
        setPadding(dp(12), dp(8), dp(12), dp(8));
        final TextView title = new TextView(context);
        title.setText(AyuStrings.get(new String[]{"Buttons skip by, seconds", "Кнопки перематывают, сек."}));
        title.setTextColor(0xB3FFFFFF);
        title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
        title.setPadding(dp(6), 0, dp(6), dp(6));
        addView(title, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        final LinearLayout row = new LinearLayout(context);
        for (int i = 0; i < SHOWN.length; i++) {
            final int index = i;
            final TextView step = steps[i] = new TextView(context);
            step.setText(SHOWN[i]);
            step.setContentDescription(LuxChoice.SEEK.name(i));
            step.setGravity(Gravity.CENTER);
            step.setTextColor(0xFFFFFFFF);
            step.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
            step.setTypeface(AndroidUtilities.bold());
            ScaleStateListAnimator.apply(step, 0.1f, 1.5f);
            step.setOnClickListener(v -> {
                LuxChoice.SEEK.set(index);
                update();
                changed.run();
            });
            row.addView(step, new LayoutParams(0, dp(36), 1));
        }
        addView(row, new LayoutParams(LayoutParams.MATCH_PARENT, dp(36)));
        update();
    }

    private void update() {
        for (int i = 0; i < steps.length; i++) {
            final boolean chosen = LuxChoice.SEEK.value == i;
            GradientDrawable pill = null;
            if (chosen) {
                pill = new GradientDrawable();
                pill.setColor(0x33FFFFFF);
                pill.setCornerRadius(dp(18));
            }
            steps[i].setBackground(pill);
            steps[i].setSelected(chosen);
            steps[i].setAlpha(chosen ? 1f : 0.75f);
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        update(); // it may have been changed in the settings
    }
}
