/*
 * LuxGram. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

import android.app.Activity;
import android.text.TextUtils;
import android.view.Gravity;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.widget.NestedScrollView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.Emoji;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.BottomSheet;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.LaunchActivity;
import org.telegram.ui.Stories.recorder.ButtonWithCounterView;

import static com.radolyn.ayugram.LuxFragment.t;
import static org.telegram.messenger.AndroidUtilities.dp;

/** “A new LuxGram is out”: what is new in it and a button. */
final class LuxUpdateSheet extends BottomSheet {

    LuxUpdateSheet(Activity activity, LuxUpdate.Version version) {
        super(activity, false);
        fixNavigationBar();
        final LinearLayout list = new LinearLayout(activity);
        list.setOrientation(LinearLayout.VERTICAL);

        final ImageView icon = new ImageView(activity);
        icon.setImageDrawable(activity.getApplicationInfo().loadIcon(activity.getPackageManager()));
        list.addView(icon, LayoutHelper.createLinear(80, 80, Gravity.CENTER_HORIZONTAL, 0, 22, 0, 12));

        final TextView title = LuxRow.text(activity, 20);
        title.setTypeface(AndroidUtilities.bold());
        title.setGravity(Gravity.CENTER);
        title.setTextColor(Theme.getColor(Theme.key_dialogTextBlack));
        title.setText(t("A new LuxGram is out", "Вышел новый LuxGram"));
        list.addView(title, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 24, 0, 24, 4));

        final TextView about = LuxRow.text(activity, 14);
        about.setGravity(Gravity.CENTER);
        about.setTextColor(Theme.getColor(Theme.key_dialogTextGray3));
        about.setText(t("Version ", "Версия ") + version.title() + " • " + version.size());
        list.addView(about, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 24, 0, 24, 0));

        if (!TextUtils.isEmpty(version.news)) {
            final TextView news = LuxRow.text(activity, 15);
            news.setLineSpacing(dp(2), 1f);
            news.setTextColor(Theme.getColor(Theme.key_dialogTextBlack));
            news.setText(Emoji.replaceEmoji(version.news, news.getPaint().getFontMetricsInt(), false));
            NotificationCenter.listenEmojiLoading(news);
            final NestedScrollView scroll = new NestedScrollView(activity) {
                @Override
                protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                    // long news scroll, the buttons always stay in sight
                    super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(AndroidUtilities.displaySize.y * 2 / 5, MeasureSpec.AT_MOST));
                }
            };
            scroll.addView(news, new android.widget.FrameLayout.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT));
            list.addView(scroll, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 24, 18, 24, 0));
        }

        final ButtonWithCounterView update = new ButtonWithCounterView(activity, null);
        update.setText(LuxUpdate.file() != null ? t("Install", "Установить") : t("Download and install", "Скачать и установить"), false);
        update.setOnClickListener(v -> {
            dismiss();
            LuxUpdate.start(activity);
        });
        list.addView(update, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 48, 16, 20, 16, 0));

        final ButtonWithCounterView later = new ButtonWithCounterView(activity, false, null);
        later.setText(t("Later", "Позже"), false);
        later.setOnClickListener(v -> dismiss());
        list.addView(later, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 48, 16, 4, 16, 8));
        setCustomView(list);
    }

    /** One line over whatever is open. */
    static void say(String text) {
        final BaseFragment fragment = LaunchActivity.getSafeLastFragment();
        if (fragment != null && fragment.getParentActivity() != null) {
            BulletinFactory.of(fragment).createSimpleBulletin(R.raw.error, text).show();
        }
    }
}
