/*
 * LuxGram. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.IconBackgroundColors;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.RecyclerListView;
import org.telegram.ui.Components.Switch;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.Components.UniversalRecyclerView;

import static org.telegram.messenger.AndroidUtilities.dp;

/** A row of the settings: an icon, a name and what it does. The text takes as many lines as it needs and is never cut. */
public class LuxRow extends LinearLayout {

    private static final int SWITCH = 0, VALUE = 1;

    private final Theme.ResourcesProvider resources;
    private final FrameLayout badge;
    private final ImageView icon;
    private final TextView title, info, value;
    private final Switch check;
    private int boundId = -1;
    private boolean divider;

    public LuxRow(Context context, Theme.ResourcesProvider resources) {
        super(context);
        this.resources = resources;
        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);
        setMinimumHeight(dp(56));
        setWillNotDraw(false);

        badge = new FrameLayout(context);
        icon = new ImageView(context);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        badge.addView(icon, LayoutHelper.createFrame(22, 22, Gravity.CENTER));
        addView(badge, LayoutHelper.createLinear(30, 30, Gravity.CENTER_VERTICAL, 16, 0, 16, 0));

        final LinearLayout texts = new LinearLayout(context);
        texts.setOrientation(VERTICAL);
        title = text(context, 16);
        info = text(context, 13);
        info.setLineSpacing(dp(1), 1f);
        texts.addView(title, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        texts.addView(info, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 3, 0, 0));
        addView(texts, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, Gravity.CENTER_VERTICAL, 0, 11, 14, 12));

        value = text(context, 15);
        value.setGravity(Gravity.END);
        value.setMaxWidth(dp(120));
        addView(value, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_VERTICAL, 0, 0, 18, 0));

        check = new Switch(context, resources);
        check.setColors(Theme.key_switchTrack, Theme.key_switchTrackChecked, Theme.key_windowBackgroundWhite, Theme.key_windowBackgroundWhite);
        check.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        addView(check, LayoutHelper.createLinear(37, 20, Gravity.CENTER_VERTICAL, 0, 0, 18, 0));
    }

    static TextView text(Context context, int size) {
        final TextView view = new TextView(context);
        view.setTextSize(TypedValue.COMPLEX_UNIT_DIP, size);
        return view;
    }

    private int color(int key) {
        return Theme.getColor(key, resources);
    }

    private void bind(UItem item, boolean divider) {
        final boolean sameRow = boundId == item.id && isAttachedToWindow();
        boundId = item.id;
        this.divider = divider;
        final boolean coloured = item.object instanceof IconBackgroundColors;
        badge.setVisibility(item.iconResId == 0 ? GONE : VISIBLE);
        if (item.iconResId != 0) {
            icon.setImageResource(item.iconResId);
            icon.setColorFilter(new PorterDuffColorFilter(coloured ? 0xFFFFFFFF
                    : color(item.red ? Theme.key_text_RedRegular : Theme.key_windowBackgroundWhiteGrayIcon), PorterDuff.Mode.SRC_IN));
            final int side = coloured ? 20 : 24;
            icon.setLayoutParams(LayoutHelper.createFrame(side, side, Gravity.CENTER));
        }
        if (coloured) {
            final IconBackgroundColors colors = (IconBackgroundColors) item.object;
            final GradientDrawable back = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{colors.top, colors.bottom});
            back.setCornerRadius(dp(9));
            badge.setBackground(back);
        } else {
            badge.setBackground(null);
        }
        ((MarginLayoutParams) title.getLayoutParams()).leftMargin = item.iconResId == 0 ? dp(18) : 0;
        ((MarginLayoutParams) info.getLayoutParams()).leftMargin = item.iconResId == 0 ? dp(18) : 0;

        title.setText(item.text);
        title.setTextColor(color(item.red ? Theme.key_text_RedRegular : Theme.key_windowBackgroundWhiteBlackText));
        info.setText(item.subtext);
        info.setVisibility(TextUtils.isEmpty(item.subtext) ? GONE : VISIBLE);
        info.setTextColor(color(Theme.key_windowBackgroundWhiteGrayText2));
        value.setText(item.textValue);
        value.setTextColor(color(Theme.key_windowBackgroundWhiteValueText));
        value.setVisibility(TextUtils.isEmpty(item.textValue) ? GONE : VISIBLE);
        check.setVisibility(item.intValue == SWITCH ? VISIBLE : GONE);
        check.setChecked(item.checked, sameRow);
        invalidate();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        super.onMeasure(MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(widthMeasureSpec), MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (divider) {
            final int left = badge.getVisibility() == VISIBLE ? dp(62) : dp(18);
            canvas.drawRect(left, getHeight() - 1, getWidth() - dp(18), getHeight(), Theme.dividerPaint);
        }
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo node) {
        super.onInitializeAccessibilityNodeInfo(node);
        if (check.getVisibility() == VISIBLE) {
            node.setClassName("android.widget.Switch");
            node.setCheckable(true);
            node.setChecked(check.isChecked());
        }
        node.setContentDescription(title.getText() + ". " + info.getText() + " " + value.getText());
    }

    /** The same row outside a list, such as in a sheet. */
    public static LuxRow view(Context context, Theme.ResourcesProvider resources, int icon, CharSequence title, CharSequence info, Runnable open) {
        final LuxRow view = new LuxRow(context, resources);
        view.bind(value(0, icon, title, info, null), false);
        view.setBackground(Theme.getSelectorDrawable(false));
        view.setOnClickListener(v -> open.run());
        return view;
    }

    public static class Factory extends UItem.UItemFactory<LuxRow> {
        static { setup(new Factory()); }

        /** Has to be a method of this class: only calling one runs the block above. */
        static UItem item() {
            return UItem.ofFactory(Factory.class);
        }

        @Override
        public LuxRow createView(Context context, RecyclerListView listView, int currentAccount, int classGuid, Theme.ResourcesProvider resourcesProvider) {
            return new LuxRow(context, resourcesProvider);
        }

        @Override
        public void bindView(View view, UItem item, boolean divider, UniversalAdapter adapter, UniversalRecyclerView listView) {
            ((LuxRow) view).bind(item, divider);
        }

        @Override
        public boolean equals(UItem a, UItem b) {
            return a.id == b.id;
        }

        @Override
        public boolean contentsEquals(UItem a, UItem b) {
            return a.checked == b.checked && a.red == b.red && TextUtils.equals(a.text, b.text)
                    && TextUtils.equals(a.subtext, b.subtext) && TextUtils.equals(a.textValue, b.textValue);
        }
    }

    private static UItem row(int id, int kind, int icon, CharSequence title, CharSequence info) {
        final UItem item = Factory.item();
        item.id = id;
        item.intValue = kind;
        item.iconResId = icon;
        item.text = title;
        item.subtext = info;
        return item;
    }

    public static UItem check(int id, int icon, CharSequence title, CharSequence info, boolean checked) {
        return row(id, SWITCH, icon, title, info).setChecked(checked);
    }

    public static UItem value(int id, int icon, CharSequence title, CharSequence info, CharSequence value) {
        final UItem item = row(id, VALUE, icon, title, info);
        item.textValue = value;
        return item;
    }

    /** A section of the menu with a coloured icon. */
    public static UItem section(int id, IconBackgroundColors colors, int icon, CharSequence title, CharSequence info, CharSequence value) {
        final UItem item = value(id, icon, title, info, value);
        item.object = colors;
        return item;
    }
}
