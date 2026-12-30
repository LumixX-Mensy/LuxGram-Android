/*
 * LuxGram. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.Shader;
import android.graphics.drawable.GradientDrawable;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.telegram.messenger.BuildConfig;
import org.telegram.messenger.BuildVars;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.IconBackgroundColors;
import org.telegram.ui.Components.LayoutHelper;

import static com.radolyn.ayugram.LuxFragment.t;
import static org.telegram.messenger.AndroidUtilities.dp;

/** The button of the settings that looks for a new LuxGram, with a line that fills while it is being downloaded. */
@SuppressLint("ViewConstructor")
final class LuxUpdateCard extends LinearLayout implements NotificationCenter.NotificationCenterDelegate {

    private final BaseFragment fragment;
    private final TextView title, info;
    private final Line line;

    LuxUpdateCard(Context context, BaseFragment fragment) {
        super(context);
        this.fragment = fragment;
        setOrientation(VERTICAL);
        setBackground(Theme.getSelectorDrawable(false));
        setOnClickListener(v -> pressed());

        final LinearLayout row = new LinearLayout(context);
        row.setGravity(Gravity.CENTER_VERTICAL);
        final FrameLayout badge = new FrameLayout(context);
        final GradientDrawable back = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{IconBackgroundColors.BLUE.top, IconBackgroundColors.BLUE.bottom});
        back.setCornerRadius(dp(9));
        badge.setBackground(back);
        final ImageView icon = new ImageView(context);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        icon.setImageResource(R.drawable.msg_download);
        icon.setColorFilter(new PorterDuffColorFilter(0xFFFFFFFF, PorterDuff.Mode.SRC_IN));
        badge.addView(icon, LayoutHelper.createFrame(20, 20, Gravity.CENTER));
        row.addView(badge, LayoutHelper.createLinear(30, 30, Gravity.CENTER_VERTICAL, 16, 0, 16, 0));

        final LinearLayout texts = new LinearLayout(context);
        texts.setOrientation(VERTICAL);
        title = LuxRow.text(context, 16);
        info = LuxRow.text(context, 13);
        texts.addView(title, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        texts.addView(info, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 3, 0, 0));
        row.addView(texts, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, Gravity.CENTER_VERTICAL, 0, 11, 16, 12));
        addView(row, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        line = new Line(context);
        addView(line, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 6, 16, 0, 16, 14));
        update();
    }

    private void pressed() {
        if (LuxUpdate.isChecking()) {
            return;
        }
        if (LuxUpdate.isDownloading()) {
            LuxUpdate.cancel();
        } else if (LuxUpdate.file() != null) {
            LuxUpdate.install(fragment.getParentActivity());
        } else if (LuxUpdate.get() != null) {
            LuxUpdate.show(fragment.getParentActivity());
        } else {
            LuxUpdate.check(this::checked);
        }
        update();
    }

    private void checked(boolean known) {
        update();
        if (fragment.getParentActivity() == null || !isAttachedToWindow()) {
            return;
        }
        if (LuxUpdate.get() != null) {
            LuxUpdate.show(fragment.getParentActivity());
        } else if (known) {
            BulletinFactory.of(fragment).createSimpleBulletin(R.raw.done, t("You have the newest version", "Стоит самая новая версия")).show();
        } else {
            BulletinFactory.of(fragment).createErrorBulletin(t("Could not check. Is there internet?", "Не получилось проверить. Есть ли интернет?")).show();
        }
    }

    void update() {
        title.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
        info.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText2));
        final LuxUpdate.Version version = LuxUpdate.get();
        final String installed = t("Installed: ", "Стоит версия ") + BuildVars.BUILD_VERSION_STRING + " (" + BuildConfig.LUXGRAM_BUILD + ")";
        if (LuxUpdate.isChecking()) {
            title.setText(t("Checking…", "Проверяю…"));
            info.setText(installed);
            line.set(true, 0);
        } else if (version == null) {
            title.setText(t("Check for a new version", "Проверить обновление"));
            final long time = LuxUpdate.checkedAt();
            info.setText(installed + "\n" + LuxUpdate.released() + (time == 0 ? "" : "\n" + t("Checked: ", "Проверено: ") + LocaleController.formatDateTime(time / 1000, true)));
            line.set(false, -1);
        } else if (LuxUpdate.isDownloading()) {
            final float progress = LuxUpdate.progress();
            title.setText(t("Updating: ", "Обновляется: ") + (int) (progress * 100) + " %");
            info.setText(version.title() + ", " + version.size() + ". " + t("Tap to stop", "Нажми, чтобы остановить"));
            line.set(false, progress);
        } else if (LuxUpdate.file() != null) {
            title.setText(t("Install the new LuxGram", "Установить новый LuxGram"));
            info.setText(version.title() + ". " + t("It is downloaded", "Уже скачан"));
            line.set(false, 1);
        } else {
            title.setText(t("Update LuxGram", "Обновить LuxGram"));
            info.setText(t("A new version is out: ", "Вышла новая версия ") + version.title() + ", " + version.size() + "\n" + LuxUpdate.released());
            line.set(false, -1);
        }
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        update();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        NotificationCenter.getGlobalInstance().addObserver(this, NotificationCenter.appUpdateAvailable);
        NotificationCenter.getGlobalInstance().addObserver(this, NotificationCenter.appUpdateLoading);
        update();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        NotificationCenter.getGlobalInstance().removeObserver(this, NotificationCenter.appUpdateAvailable);
        NotificationCenter.getGlobalInstance().removeObserver(this, NotificationCenter.appUpdateLoading);
    }

    /** Draws again and again only while it runs to and fro, that is while LuxGram asks GitHub. */
    private static final class Line extends View {

        private final Paint back = new Paint(Paint.ANTI_ALIAS_FLAG), front = new Paint(Paint.ANTI_ALIAS_FLAG);
        private boolean running;
        private float progress = -1;

        Line(Context context) {
            super(context);
            setVisibility(GONE);
        }

        /** progress: from 0 to 1, or -1 to hide the line. */
        void set(boolean running, float progress) {
            if (this.running == running && this.progress == progress) {
                return;
            }
            this.running = running;
            this.progress = progress;
            setVisibility(running || progress >= 0 ? VISIBLE : GONE);
            invalidate();
        }

        @Override
        protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
            front.setShader(new LinearGradient(0, 0, Math.max(1, width), 0, new int[]{0xff37d3f7, 0xff2f86ff, 0xff8b5cff}, null, Shader.TileMode.CLAMP));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            final float width = getWidth(), height = getHeight(), radius = height / 2f;
            back.setColor(Theme.multAlpha(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText2), .2f));
            canvas.drawRoundRect(0, 0, width, height, radius, radius, back);
            float left = 0, right = Math.max(height, width * Math.min(1, progress));
            if (running) {
                final float part = width * .3f;
                left = (width - part) * (.5f - .5f * (float) Math.cos(SystemClock.uptimeMillis() % 1600 / 1600f * 2 * Math.PI));
                right = left + part;
                postInvalidateOnAnimation();
            }
            canvas.drawRoundRect(left, 0, right, height, radius, radius, front);
        }
    }
}
