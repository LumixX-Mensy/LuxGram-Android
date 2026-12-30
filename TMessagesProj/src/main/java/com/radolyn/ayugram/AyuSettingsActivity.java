/*
 * LuxGram: based on AyuGram4A (c) Radolyn, 2023. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

import android.content.Context;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.BuildVars;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.IconBackgroundColors;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.RoundVideoSettingsActivity;

import java.util.ArrayList;

import static org.telegram.messenger.AndroidUtilities.dp;

/** The settings of LuxGram: what is on now and the list of sections. */
public class AyuSettingsActivity extends LuxFragment {

    private static final int CAMERA = 100;
    private static final int CHANNEL = 101;
    private static final int SHARE = 102;
    private static final int COPY = 103;
    private static final int PAGE = 104;

    private LinearLayout header;
    private Status ghost, quality, privacy;
    private LuxUpdateCard update;

    @Override
    protected void createViews(Context context) {
        header = new LinearLayout(context);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setGravity(Gravity.CENTER_HORIZONTAL);
        final ImageView icon = new ImageView(context);
        icon.setImageDrawable(context.getApplicationInfo().loadIcon(context.getPackageManager()));
        header.addView(icon, LayoutHelper.createLinear(88, 88, Gravity.CENTER_HORIZONTAL, 0, 0, 0, 10));
        final TextView name = LuxRow.text(context, 22);
        name.setText("LuxGram");
        name.setTypeface(AndroidUtilities.bold());
        name.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteBlackText));
        header.addView(name, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL));
        final TextView version = LuxRow.text(context, 14);
        version.setText(t("version ", "версия ") + BuildVars.BUILD_VERSION_STRING + " (" + org.telegram.messenger.BuildConfig.LUXGRAM_BUILD + ")");
        version.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteGrayText));
        header.addView(version, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL, 0, 2, 0, 0));

        final LinearLayout line = new LinearLayout(context);
        line.setBaselineAligned(false);
        ghost = new Status(context, R.drawable.lux_settings_ghost, () -> {
            AyuConfig.toggleGhostMode();
            changed();
        });
        quality = new Status(context, R.drawable.msg_photos, () -> presentFragment(new LuxPageActivity(LuxPageActivity.MEDIA)));
        privacy = new Status(context, R.drawable.msg_location, () -> presentFragment(new LuxPageActivity(LuxPageActivity.MEDIA)));
        line.addView(ghost, LayoutHelper.createLinear(0, LayoutHelper.MATCH_PARENT, 1f, 0, 0, 8, 0));
        line.addView(quality, LayoutHelper.createLinear(0, LayoutHelper.MATCH_PARENT, 1f, 0, 0, 8, 0));
        line.addView(privacy, LayoutHelper.createLinear(0, LayoutHelper.MATCH_PARENT, 1f, 0, 0, 0, 0));
        header.addView(line, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 12, 18, 12, 14));
        updateStatus();
        update = own(new LuxUpdateCard(context, this));
    }

    private void updateStatus() {
        final boolean hidden = AyuConfig.isGhostModeActive();
        ghost.set(t("Ghost", "Призрак"), hidden ? t("on", "включён") : t("off", "выключен"), hidden);
        quality.set(t("Photos and videos", "Фото и видео"), AyuConfig.sendOriginalQuality ? t("OS, original", "OS, без сжатия") : t("compressed", "со сжатием"), AyuConfig.sendOriginalQuality);
        privacy.set(t("Date and place", "Дата и место"), AyuConfig.removeMetadata ? t("are removed", "удаляются") : t("stay", "остаются"), AyuConfig.removeMetadata);
    }

    /** A small card with something important that is on or off. */
    private class Status extends LinearLayout {

        private final ImageView icon;
        private final TextView title, state;

        Status(Context context, int picture, Runnable open) {
            super(context);
            setOrientation(VERTICAL);
            setGravity(Gravity.CENTER_HORIZONTAL);
            setPadding(dp(6), dp(12), dp(6), dp(12));
            setBackground(Theme.createSimpleSelectorRoundRectDrawable(dp(16), getThemedColor(Theme.key_windowBackgroundWhite),
                    getThemedColor(Theme.key_settings_listSelector)));
            setOnClickListener(v -> open.run());
            icon = new ImageView(context);
            icon.setImageResource(picture);
            addView(icon, LayoutHelper.createLinear(26, 26, Gravity.CENTER_HORIZONTAL));
            title = LuxRow.text(context, 13);
            title.setGravity(Gravity.CENTER_HORIZONTAL);
            title.setTypeface(AndroidUtilities.bold());
            addView(title, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 7, 0, 0));
            state = LuxRow.text(context, 12);
            state.setGravity(Gravity.CENTER_HORIZONTAL);
            addView(state, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 2, 0, 0));
        }

        void set(String name, String value, boolean on) {
            title.setText(name);
            title.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteBlackText));
            state.setText(value);
            state.setTextColor(getThemedColor(on ? Theme.key_windowBackgroundWhiteBlueText : Theme.key_windowBackgroundWhiteGrayText2));
            icon.setColorFilter(new PorterDuffColorFilter(getThemedColor(on ? Theme.key_featuredStickers_addButton : Theme.key_windowBackgroundWhiteGrayIcon), PorterDuff.Mode.SRC_IN));
        }
    }

    @Override
    protected CharSequence getTitle() {
        return "";
    }

    private static UItem page(int page, IconBackgroundColors color, int icon, String en, String ru, String value) {
        return LuxRow.section(page, color, icon, LuxPageActivity.title(page), t(en, ru), value);
    }

    @Override
    protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        updateStatus();
        items.add(UItem.asCustomShadow(header, LayoutHelper.WRAP_CONTENT));

        if (LuxUpdate.isAvailable()) {
            items.add(card(update));
            gap(items);
        }

        items.add(page(LuxPageActivity.GHOST, IconBackgroundColors.PURPLE, R.drawable.lux_settings_ghost,
                "Read, be online, type and watch stories unnoticed", "Читать, быть в сети, печатать и смотреть истории незаметно",
                AyuConfig.isGhostModeActive() ? t("On", "Вкл.") : t("Off", "Выкл.")));
        items.add(page(LuxPageActivity.HISTORY, IconBackgroundColors.RED, R.drawable.settings_privacy,
                "Deleted and edited messages stay with you", "Удалённые и изменённые сообщения остаются у тебя", null));
        items.add(page(LuxPageActivity.FILTERS, IconBackgroundColors.GREEN, R.drawable.settings_policy,
                "No ads and no messages with words you don't want", "Без рекламы и сообщений с ненужными словами", null));
        gap(items);

        items.add(page(LuxPageActivity.GENERAL, IconBackgroundColors.BLUE, R.drawable.settings_account,
                "Profile, numbers and time, notifications, archive, calls", "Профиль, числа и время, уведомления, архив, звонки", null));
        items.add(page(LuxPageActivity.LOOK, IconBackgroundColors.ORANGE, R.drawable.settings_features,
                "Shape of avatars, main screen, folders, bubbles, font", "Форма аватарок, главный экран, папки, пузыри, шрифт", null));
        items.add(page(LuxPageActivity.CHATS, IconBackgroundColors.CYAN, R.drawable.settings_chat,
                "Stickers, reactions, gestures, typing, message menu", "Стикеры, реакции, жесты, ввод, меню сообщения", null));
        gap(items);

        items.add(LuxRow.section(CAMERA, IconBackgroundColors.ORANGE_DEEP, R.drawable.lux_settings_camera, t("Video messages", "Кружочки и квадраты"),
                t("Shape, quality up to 4K, stabilization", "Форма, качество до 4K, стабилизация"), null));
        items.add(page(LuxPageActivity.MEDIA, IconBackgroundColors.BLUE_DEEP, R.drawable.settings_data,
                "OS quality, removing the date and place, camera, downloads", "Качество OS, удаление даты и места, камера, загрузка", null));
        items.add(page(LuxPageActivity.OTHER, IconBackgroundColors.GRAY, R.drawable.lux_settings_backup,
                "New versions, saving and resetting the settings", "Обновления, перенос и сброс настроек",
                LuxUpdate.get() == null ? null : t("New", "Новая")));
        gap(items);

        if (LuxChannel.exists()) {
            items.add(LuxRow.section(CHANNEL, IconBackgroundColors.PURPLE, R.drawable.settings_channel, t("LuxGram channel", "Канал LuxGram"),
                    t("News, new versions and the app to download", "Новости, новые версии и приложение для скачивания"), null));
            items.add(LuxRow.section(SHARE, IconBackgroundColors.GREEN, R.drawable.msg_share, t("Share with friends", "Поделиться с друзьями"),
                    t("Choose chats and the link to LuxGram goes there", "Выбери чаты, и туда уйдёт ссылка на LuxGram"), null));
            items.add(LuxRow.section(COPY, IconBackgroundColors.BLUE, R.drawable.msg_copy, t("Copy the link", "Скопировать ссылку"),
                    org.telegram.messenger.BuildConfig.LUXGRAM_CHANNEL.replace("https://", ""), null));
            items.add(LuxRow.section(PAGE, IconBackgroundColors.GRAY, R.drawable.msg_link, t("LuxGram page", "Страница LuxGram"),
                    t("GitHub: versions for Android and Windows, source code", "GitHub: версии для Android и Windows, исходный код"), null));
            gap(items);
        }
    }

    @Override
    protected void onClick(UItem item, View view, int position, float x, float y) {
        if (item.id == CAMERA) {
            presentFragment(new RoundVideoSettingsActivity());
        } else if (item.id == CHANNEL) {
            LuxChannel.open(this);
        } else if (item.id == SHARE) {
            LuxChannel.share(this);
        } else if (item.id == COPY) {
            LuxChannel.copyLink(this);
        } else if (item.id == PAGE) {
            LuxChannel.openPage(this);
        } else if (item.id >= LuxPageActivity.GHOST && item.id <= LuxPageActivity.OTHER) {
            presentFragment(new LuxPageActivity(item.id));
        }
    }
}
