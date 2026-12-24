/*
 * LuxGram. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.Dialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.LinearInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;

import static com.radolyn.ayugram.LuxFragment.t;
import static org.telegram.messenger.AndroidUtilities.dp;

/** “LuxGram is being updated”: can't be closed, stays until Android closes the app to put the new version in. */
public final class LuxRenewing {

    private static final String ACTION = "app.luxgram.RENEWING";
    /** Only Android itself and a computer that the phone trusts over USB have it, no app from a store does. */
    private static final String SENDER = "android.permission.DUMP";
    private static final long USUAL = 6_000, LONGEST = 45_000;

    private static BroadcastReceiver receiver;
    private static Dialog dialog;
    private static ValueAnimator progress;

    private LuxRenewing() {}

    /** While LuxGram is on the screen, a computer that puts a new version in can say so first. */
    public static void listen(Activity activity) {
        stop(activity);
        receiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                show(activity);
            }
        };
        try {
            ContextCompat.registerReceiver(activity, receiver, new IntentFilter(ACTION), SENDER, null, ContextCompat.RECEIVER_EXPORTED);
        } catch (Exception e) {
            receiver = null;
            FileLog.e(e);
        }
    }

    public static void stop(Activity activity) {
        if (receiver != null) {
            try {
                activity.unregisterReceiver(receiver);
            } catch (Exception ignore) { // of the activity before
            }
            receiver = null;
        }
    }

    static void show(Activity activity) {
        if (dialog != null || activity.isFinishing()) {
            return;
        }
        final LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Theme.createRoundRectDrawable(dp(24), Theme.getColor(Theme.key_dialogBackground)));

        final ImageView icon = new ImageView(activity);
        icon.setImageDrawable(activity.getApplicationInfo().loadIcon(activity.getPackageManager()));
        card.addView(icon, LayoutHelper.createLinear(80, 80, Gravity.CENTER_HORIZONTAL, 0, 24, 0, 14));

        final TextView title = LuxRow.text(activity, 20);
        title.setTypeface(AndroidUtilities.bold());
        title.setGravity(Gravity.CENTER);
        title.setTextColor(Theme.getColor(Theme.key_dialogTextBlack));
        title.setText(t("LuxGram is being updated", "LuxGram обновляется"));
        card.addView(title, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 20, 0, 20, 6));

        final TextView about = LuxRow.text(activity, 15);
        about.setGravity(Gravity.CENTER);
        about.setTextColor(Theme.getColor(Theme.key_dialogTextGray3));
        about.setText(t("It will close and open again by itself", "Сейчас закроется и откроется снова сам"));
        card.addView(about, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 20, 0, 20, 0));

        final Line line = new Line(activity);
        card.addView(line, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 6, 28, 22, 28, 28));

        final FrameLayout all = new FrameLayout(activity);
        all.addView(card, LayoutHelper.createFrame(300, LayoutHelper.WRAP_CONTENT, Gravity.CENTER));

        dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setCancelable(false);
        dialog.setContentView(all, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        final Window window = dialog.getWindow();
        window.setBackgroundDrawable(new ColorDrawable(0));
        window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        window.setDimAmount(0.72f);
        try {
            dialog.show();
        } catch (Exception e) {
            dialog = null;
            FileLog.e(e);
            return;
        }
        progress = ValueAnimator.ofFloat(0, 0.95f);
        progress.setDuration(USUAL);
        progress.setInterpolator(new LinearInterpolator());
        progress.addUpdateListener(a -> line.set((float) a.getAnimatedValue()));
        progress.start();
        AndroidUtilities.runOnUIThread(LuxRenewing::hide, LONGEST); // no new version came
    }

    private static void hide() {
        if (progress != null) {
            progress.cancel();
            progress = null;
        }
        if (dialog != null) {
            try {
                dialog.dismiss();
            } catch (Exception ignore) { // its activity is gone
            }
            dialog = null;
        }
    }

    private static final class Line extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float ready;

        Line(Context context) {
            super(context);
        }

        void set(float value) {
            ready = value;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            final float w = getWidth(), h = getHeight(), r = h / 2;
            final int color = Theme.getColor(Theme.key_featuredStickers_addButton);
            paint.setColor(Theme.multAlpha(color, 0.2f));
            canvas.drawRoundRect(0, 0, w, h, r, r, paint);
            paint.setColor(color);
            canvas.drawRoundRect(0, 0, Math.max(h, w * ready), h, r, r, paint);
        }
    }
}
