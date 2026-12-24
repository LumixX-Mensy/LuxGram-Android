/*
 * LuxGram. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.view.Gravity;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.CheckBox2;
import org.telegram.ui.Components.LayoutHelper;

/** A small tick with a few words, for something that belongs to the switch above it. */
final class LuxTick extends LinearLayout {

    private final CheckBox2 box;
    private final TextView text;
    private final Theme.ResourcesProvider resources;

    LuxTick(Context context, Theme.ResourcesProvider resources, String title, boolean checked, Utilities.Callback<Boolean> changed) {
        super(context);
        this.resources = resources;
        setGravity(Gravity.CENTER_VERTICAL);
        setMinimumHeight(dp(44));
        setPadding(dp(21), 0, dp(21), 0);
        box = new CheckBox2(context, 21, resources);
        box.setDrawUnchecked(true);
        box.setDrawBackgroundAsArc(10);
        box.setChecked(checked, false);
        addView(box, LayoutHelper.createLinear(24, 24));
        text = LuxRow.text(context, 15);
        text.setText(title);
        addView(text, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, 14, 0, 0, 0));
        setContentDescription(title);
        setOnClickListener(v -> {
            box.setChecked(!box.isChecked(), true);
            changed.run(box.isChecked());
        });
        updateColors();
    }

    void updateColors() {
        setBackground(Theme.createSelectorDrawable(Theme.getColor(Theme.key_listSelector, resources), Theme.RIPPLE_MASK_ALL));
        box.setColor(Theme.key_featuredStickers_addButton, Theme.key_checkboxSquareUnchecked, Theme.key_checkboxCheck);
        text.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resources));
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setClassName("android.widget.CheckBox");
        info.setCheckable(true);
        info.setChecked(box.isChecked());
    }
}
