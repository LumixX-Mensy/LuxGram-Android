/*
 * LuxGram: based on AyuGram4A (c) Radolyn, 2023. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.collection.LongSparseArray;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.BuildConfig;
import org.telegram.messenger.BuildVars;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BottomSheet;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AlertsCreator;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.EditTextBoldCursor;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.ShareAlert;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

import static com.radolyn.ayugram.AyuStrings.get;

/** One section of the settings of LuxGram. */
public class LuxPageActivity extends LuxFragment {

    public static final int GHOST = 1;
    public static final int HISTORY = 2;
    public static final int FILTERS = 3;
    public static final int GENERAL = 4;
    public static final int LOOK = 5;
    public static final int CHATS = 6;
    public static final int MEDIA = 7;
    public static final int OTHER = 8;
    public static final int STYLE = 9;
    public static final int MENU = 10;
    /** The tabs at the bottom of the main screen. */
    public static final int TABS = 100;

    /** How voice messages sound here. */
    public static final int EQUALIZER = 101;

    private static final int ROW_GHOST_ALL = 11;
    private static final int ROW_GHOST_READ = 12;
    private static final int ROW_GHOST_ONLINE = 13;
    private static final int ROW_GHOST_TYPING = 14;
    private static final int ROW_GHOST_STORIES = 15;
    private static final int ROW_GHOST_READ_AFTER_SEND = 16;
    private static final int ROW_SAVE_DELETED = 20;
    private static final int ROW_SAVE_EDITS = 21;
    private static final int ROW_CLEAR_EDITS = 22;
    private static final int ROW_COLOR_NAME = 23;
    private static final int ROW_ADS = 30;
    private static final int ROW_FILTERS = 31;
    private static final int ROW_FILTERS_IN_CHATS = 32;
    private static final int ROW_FILTERS_CASE = 33;
    private static final int ROW_FILTERS_EDIT = 34;
    private static final int ROW_ORIGINAL = 40;
    private static final int ROW_EXPORT = 50;
    private static final int ROW_IMPORT = 51;
    private static final int ROW_RESET = 52;
    private static final int ROW_UPDATE = 53;
    private static final int ROW_UPDATE_AUTO = 54;
    private static final int ROW_CHANNEL_TAB = 55;
    private static final int ROW_PUSH = 56;
    private static final int ROW_DEVICE = 57;
    private static final int ROW_SYSTEM = 58;
    private static final int ROW_MOTION = 59;
    private static final int ROW_TABS_SETUP = 60;
    private static final int ROW_STYLE_PAGE = 61;
    private static final int ROW_MENU_PAGE = 62;
    private static final int ROW_MENU_ALL = 63;
    private static final int ROW_BOTTOM_TABS = 64;
    private static final int ROW_BOTTOM_TABS_RESET = 65;
    private static final int ROW_BADGE = 66;
    private static final int ROW_GLASS_TINT = 67;
    private static final int ROW_SEND_COLOR = 68;
    private static final int ROW_EQUALIZER = 69;
    private static final int ROW_CRASHES = 70;
    private static final int ROW_CRASHES_AUTO = 71;
    private static final int OPTIONS = 1000;

    private static final int REQUEST_EXPORT = 7301;
    private static final int REQUEST_IMPORT = 7302;

    private final int page;

    public LuxPageActivity(int page) {
        this.page = page;
    }

    private LuxPreview preview, messages;
    private LuxTick metadata;
    private LuxTiles silent, mark, doubleTap, seek, voices;
    private LuxColors colors, drops, sends;
    private LuxTiles presets;
    private LuxEqualizer.Sliders sliders;
    private LuxStyles styles;
    private LuxMenuEditor menu;
    private LuxTabsEditor tabs;

    public static String title(int page) {
        switch (page) {
            case GHOST: return t("Ghost mode", "Режим призрака");
            case HISTORY: return t("Spy", "Шпион");
            case FILTERS: return t("Filters", "Фильтры");
            case GENERAL: return t("General", "Основные");
            case LOOK: return t("Appearance", "Внешний вид");
            case CHATS: return t("Chats", "Чаты");
            case MEDIA: return t("Photos and videos", "Фото и видео");
            case STYLE: return t("Change style", "Изменить стиль");
            case MENU: return t("Menu of a message", "Меню сообщения");
            case TABS: return t("Bottom tabs", "Нижние вкладки");
            case EQUALIZER: return LuxEqualizer.title();
            default: return t("Other", "Другое");
        }
    }

    @Override
    protected CharSequence getTitle() {
        return title(page);
    }

    // ---- pictures and pickers

    @Override
    protected void createViews(Context context) {
        final Theme.ResourcesProvider resources = getResourceProvider();
        switch (page) {
            case GHOST:
                preview = own(new LuxPreview.Ghost(context, resources));
                silent = own(tiles(context, LuxChoice.SILENT, t("The other person gets your message, but their phone stays quiet.",
                        "Собеседник получит сообщение, но его телефон не зазвонит и не завибрирует."), 3)
                        .fill(new int[]{R.drawable.msg_unmute, R.drawable.lux_settings_ghost, R.drawable.msg_mute}, null, LuxChoice.SILENT.names(), null, pick(LuxChoice.SILENT)));
                break;
            case HISTORY:
                preview = messages = own(new LuxMessages(context, resources, this::spyMessages));
                mark = own(tiles(context, LuxChoice.DELETED_MARK, t("It stands next to the time of a message that was deleted.",
                        "Стоит рядом со временем у сообщения, которое удалили."), 5)
                        .fill(new int[]{0, LuxLook.markIcon(1), LuxLook.markIcon(2), R.drawable.msg_block2, LuxLook.markIcon(4)},
                                new String[]{t("abc", "абв"), null, null, null, null}, LuxChoice.DELETED_MARK.names(), new int[]{1, 2, 4, 0, 3}, pick(LuxChoice.DELETED_MARK)));
                colors = own(new LuxColors(context, resources, LuxChoice.DELETED_COLOR, LuxLook.MARK_COLORS, LuxLook.MARK_ORDER, pick(LuxChoice.DELETED_COLOR)));
                break;
            case FILTERS:
                preview = own(new LuxPreview.Filters(context, resources));
                break;
            case GENERAL:
                preview = own(new LuxPreview.Profile(context, resources));
                break;
            case LOOK:
                preview = own(new LuxPreview.ChatList(context, resources));
                messages = own(new LuxMessages(context, resources, this::lookMessages));
                drops = own(new LuxColors(context, resources, LuxChoice.GLASS_TINT, LuxLiquid.HUES, new int[]{0, 1, 7, 2, 4, 5, 3, 6}, this::pickGlass));
                sends = own(new LuxColors(context, resources, LuxChoice.SEND_COLOR, LuxSend.COLORS, new int[]{0, 1, 2, 3, 6, 4, 5}, color -> {
                    LuxChoice.SEND_COLOR.set(color);
                    repaintGlass.run(); // the open chats below have the button already
                    changed();
                }));
                break;
            case STYLE:
                preview = messages = own(new LuxMessages(context, resources, this::lookMessages));
                styles = own(new LuxStyles(context, resources, index -> {
                    if (!LuxStyle.apply(this, index)) {
                        BulletinFactory.of(this).createErrorBulletin(t("This style could not be applied", "Не получилось включить этот стиль")).show();
                    }
                }));
                break;
            case MENU:
                menu = own(new LuxMenuEditor(context, resources, this::changed));
                break;
            case TABS:
                tabs = own(new LuxTabsEditor(context, resources, currentAccount, this::changed,
                        () -> BulletinFactory.of(this).createImageBulletin(R.drawable.msg_info, get(AyuStrings.TAB_STAYS)).show()));
                break;
            case EQUALIZER:
                presets = own(new LuxTiles(context, resources, t("Ready settings", "Готовые настройки"), null, 2, LuxEqualizer::preset)
                        .fill(null, LuxEqualizer.presetNames(), null, null, index -> {
                            LuxEqualizer.setPreset(index);
                            sliders.update();
                        }));
                sliders = own(new LuxEqualizer.Sliders(context, resources, () -> presets.update()));
                break;
            case CHATS:
                preview = own(new LuxPreview.Sticker(context, resources));
                messages = own(new LuxMessages(context, resources, this::chatMessages));
                doubleTap = own(new LuxTiles(context, resources, get(AyuStrings.EXTRA_DOUBLE_TAP), t("What happens when you tap a message twice.",
                        "Что произойдёт, если быстро нажать на сообщение два раза."), 3, () -> ExtraOption.doubleTap)
                        .fill(new int[]{R.drawable.msg_reactions, R.drawable.msg_block2, R.drawable.input_reply, R.drawable.msg_copy, R.drawable.msg_edit}, null, doubleTapNames(), null, answer -> {
                            ExtraOption.setDoubleTap(answer);
                            changed();
                        }));
                break;
            case MEDIA:
                metadata = own(new LuxTick(context, resources, t("Remove metadata", "Удалять метаданные"), AyuConfig.removeMetadata, on -> {
                    AyuConfig.setRemoveMetadata(on);
                    changed();
                }));
                seek = own(tiles(context, LuxChoice.SEEK, t("How far the round buttons under a video and a double tap on its edge move it. The gear under a video has the same.",
                        "На сколько перескочит видео от круглых кнопок под ним и от двойного нажатия у края. То же самое есть в шестерёнке под видео."), 5)
                        .fill(null, new String[]{"5", "10", "15", "30", "60"}, LuxChoice.SEEK.names(), null, pick(LuxChoice.SEEK)));
                voices = own(tiles(context, LuxChoice.VOICE, t("For voice messages and video messages. The other person hears an artificial voice that speaks your words. The same choice is next to the microphone while you record.",
                        "Для голосовых и кружков. Собеседник услышит искусственный голос, который говорит твои слова. Тот же выбор есть рядом с микрофоном во время записи."), 3)
                        .fill(LuxVoices.icons(), null, LuxChoice.VOICE.names(), null, pick(LuxChoice.VOICE)));
                break;
            default:
                preview = own(new LuxPreview.Summary(context, resources));
                break;
        }
    }

    private LuxTiles tiles(Context context, LuxChoice choice, String about, int columns) {
        return new LuxTiles(context, getResourceProvider(), choice.title(), about, columns, () -> choice.value);
    }

    private java.util.function.IntConsumer pick(LuxChoice choice) {
        return answer -> {
            choice.set(answer);
            changed();
        };
    }

    private void spyMessages(List<LuxMessages.Line> lines) {
        final String name = t("Anna", "Аня");
        lines.add(LuxMessages.Line.in(name, 6, 34, t("I have a secret, only don't tell anyone 🤫", "У меня секрет, только никому 🤫")));
        if (AyuConfig.saveDeletedMessages) {
            lines.add(LuxMessages.Line.in(name, 6, 33, t("I'm preparing a surprise for Friday, act as if you don't know", "Готовлю сюрприз на пятницу, сделай вид, что не знаешь")).deleted());
        }
        lines.add(LuxMessages.Line.in(name, 6, 31, t("Never mind, wrong chat!", "Ой, не туда написала!")).edited());
    }

    private void lookMessages(List<LuxMessages.Line> lines) {
        lines.add(LuxMessages.Line.in(t("Max", "Макс"), 3, 12, t("Shall we go to the sea? 🏖😎🍉", "Махнём на море? 🏖😎🍉")));
        lines.add(LuxMessages.Line.out(10, t("I've already packed! 🧳🔥", "Уже собираю чемодан! 🧳🔥")));
    }

    private void chatMessages(List<LuxMessages.Line> lines) {
        lines.add(LuxMessages.Line.in(t("Anna", "Аня"), 6, 12, t("Who's coming tonight?", "Кто идёт сегодня вечером?")).edited().reactions("👍", "❤"));
        lines.add(LuxMessages.Line.out(10, "@anna" + LuxLook.afterMention() + t("I am! 👻", "я иду! 👻")));
    }

    // ---- rows

    private static void options(ArrayList<UItem> items, ExtraOption... options) {
        for (ExtraOption option : options) {
            items.add(LuxRow.check(OPTIONS + option.ordinal(), option.icon, option.title(), option.info(), option.on));
        }
    }

    @Override
    protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        switch (page) {
            case GHOST: fillGhost(items); break;
            case HISTORY: fillHistory(items); break;
            case FILTERS: fillFilters(items); break;
            case GENERAL: fillGeneral(items); break;
            case LOOK: fillLook(items); break;
            case CHATS: fillChats(items); break;
            case MEDIA: fillMedia(items); break;
            case STYLE: fillStyle(items); break;
            case MENU: fillMenu(items); break;
            case TABS: fillTabs(items); break;
            case EQUALIZER: fillEqualizer(items); break;
            default: fillOther(items); break;
        }
    }

    private void fillGhost(ArrayList<UItem> items) {
        items.add(card(preview));
        gap(items);

        items.add(LuxRow.check(ROW_GHOST_ALL, R.drawable.lux_settings_ghost, get(AyuStrings.GHOST_ALL),
                t("Everything below at once. The same switch is on the main screen, to the right of the name.",
                        "Всё, что ниже, одним нажатием. Такой же переключатель есть на главном экране."), AyuConfig.isGhostModeActive()));
        gap(items);

        header(items, "What to hide", "Что скрывать");
        items.add(LuxRow.check(ROW_GHOST_READ, R.drawable.lux_ghost_read, get(AyuStrings.GHOST_READ),
                t("You read a message, and the other person still sees one tick. To mark a chat as read, hold a message and choose “Mark as read up to here”.",
                        "Ты прочитал(а) сообщение, а у собеседника по-прежнему одна галочка. Чтобы отметить прочитанным, удерживай сообщение и выбери «Прочитать до этого места»."), !AyuConfig.sendReadPackets));
        items.add(LuxRow.check(ROW_GHOST_ONLINE, R.drawable.lux_ghost_online, get(AyuStrings.GHOST_ONLINE),
                t("Instead of “online” people see when you were last seen.", "Вместо «в сети» люди видят, когда ты был(а) в последний раз."), !AyuConfig.sendOnlinePackets));
        items.add(LuxRow.check(ROW_GHOST_TYPING, R.drawable.lux_ghost_typing, get(AyuStrings.GHOST_TYPING),
                t("Neither “typing…” nor “sending a photo” nor “recording a voice message” is shown.", "Не будет ни «печатает…», ни «отправляет фото», ни «записывает голосовое»."), !AyuConfig.sendUploadProgress));
        items.add(LuxRow.check(ROW_GHOST_STORIES, R.drawable.msg_stories_stealth2, get(AyuStrings.GHOST_STORIES),
                t("The author won't find you among the viewers of a story.", "Автор не увидит тебя в списке посмотревших историю."), !AyuConfig.sendReadStories));
        gap(items);

        header(items, "When I act", "Когда я что-то делаю");
        items.add(LuxRow.check(ROW_GHOST_READ_AFTER_SEND, R.drawable.msg_markread, get(AyuStrings.GHOST_READ_AFTER_SEND),
                t("An answer shows anyway that you have seen the chat, so it becomes read.", "Ответ и так выдаёт, что ты видел(а) переписку, поэтому чат станет прочитанным."), AyuConfig.markReadAfterSend));
        options(items, ExtraOption.STORIES_ASK);
        items.add(card(silent));
        gap(items);
    }

    private void fillHistory(ArrayList<UItem> items) {
        items.add(card(preview));
        gap(items);

        header(items, "What to keep", "Что сохранять");
        items.add(LuxRow.check(ROW_SAVE_DELETED, R.drawable.msg_delete, get(AyuStrings.SAVE_DELETED),
                t("Somebody deletes a message, and it stays in your chat, even after the app is closed.",
                        "Кто-то удалит сообщение, а у тебя в чате оно останется, даже если закрыть приложение."), AyuConfig.saveDeletedMessages));
        items.add(LuxRow.check(ROW_SAVE_EDITS, R.drawable.msg_edit, get(AyuStrings.SAVE_EDITS),
                t("Hold an edited message and choose “Edit history” to see what it was like before.",
                        "Удерживай изменённое сообщение и выбери «История изменений», чтобы увидеть, что было написано раньше."), AyuConfig.saveMessagesHistory));
        info(items, "Only what this phone has already received is kept. Clearing the local database in the storage settings also removes the deleted messages.",
                "Сохраняется только то, что телефон уже получил. Очистка локальной базы в настройках хранилища сотрёт и удалённые сообщения.");

        header(items, "Disappearing photos and videos", "Исчезающие фото и видео");
        options(items, ExtraOption.KEEP_ONCE);
        if (ExtraOption.KEEP_ONCE.on) {
            options(items, ExtraOption.BURN_ONCE);
        }
        options(items, ExtraOption.SAVE_ONCE);
        info(items, "Secret chats keep their own timers. A photo that burned before stays burned: the server no longer has it.",
                "В секретных чатах таймеры работают как прежде. То, что сгорело раньше, вернуть нельзя: на сервере его уже нет.");

        header(items, "How deleted messages look", "Как выглядят удалённые");
        options(items, ExtraOption.DELETED_FADED);
        items.add(card(mark));
        if (LuxChoice.DELETED_MARK.value != 3) {
            items.add(LuxRow.value(ROW_COLOR_NAME, 0, LuxChoice.DELETED_COLOR.title(), null, LuxChoice.DELETED_COLOR.name(LuxChoice.DELETED_COLOR.value)));
            items.add(card(colors));
        }
        info(items, "A chat that is already open changes when you open it again.", "Уже открытый чат изменится, когда откроешь его снова.");

        items.add(LuxRow.value(ROW_CLEAR_EDITS, R.drawable.msg_clear, get(AyuStrings.CLEAR_EDITS),
                t("Removes the old versions of edited messages from this phone.", "Удалит с телефона прежние версии изменённых сообщений."), null).red());
        gap(items);
    }

    private void fillFilters(ArrayList<UItem> items) {
        items.add(card(preview));
        gap(items);

        items.add(LuxRow.check(ROW_ADS, R.drawable.msg_premium_ads, get(AyuStrings.DISABLE_ADS),
                t("Removes the ads that Telegram puts into large channels.", "Убирает рекламу, которую Telegram вставляет в большие каналы."), AyuConfig.disableAds));
        items.add(LuxRow.check(ROW_FILTERS, R.drawable.msg_archive_hide, get(AyuStrings.FILTERS),
                t("Hides messages with the words from your list: ads of casinos, giveaways, spoilers. Your own messages are never hidden.",
                        "Прячет сообщения со словами из твоего списка: казино, розыгрыши, спойлеры. Твои собственные сообщения не скрываются."), AyuConfig.regexFiltersEnabled));
        gap(items);
        if (AyuConfig.regexFiltersEnabled) {
            header(items, "Words and places", "Слова и чаты");
            items.add(LuxRow.value(ROW_FILTERS_EDIT, R.drawable.msg_list, get(AyuStrings.FILTERS_EDIT),
                    t("One word or expression per line.", "По одному слову или выражению в строке."), String.valueOf(AyuConfig.getRegexFilters().size())));
            items.add(LuxRow.check(ROW_FILTERS_IN_CHATS, R.drawable.msg_groups, get(AyuStrings.FILTERS_IN_CHATS),
                    t("Without this the filters work only in channels.", "Без этого фильтры работают только в каналах."), AyuConfig.regexFiltersInChats));
            items.add(LuxRow.check(ROW_FILTERS_CASE, R.drawable.msg_photo_text_regular, get(AyuStrings.FILTERS_CASE),
                    t("“Casino”, “CASINO” and “casino” are the same word.", "«Казино», «КАЗИНО» и «казино» считаются одним словом."), AyuConfig.regexFiltersCaseInsensitive));
            info(items, "Regular expressions work too: “loan|credit” hides both words, “\\d+% off” hides any discount.",
                    "Можно писать и регулярные выражения: «кредит|займ» скроет оба слова, «скидка \\d+%» скроет любую скидку.");
        }
    }

    private void fillGeneral(ArrayList<UItem> items) {
        items.add(card(preview));
        gap(items);

        header(items, "Profile", "Профиль");
        options(items, ExtraOption.HIDE_PHONE, ExtraOption.SHOW_ID, ExtraOption.RELATIVE_ONLINE);
        gap(items);

        header(items, "Premium", "Premium");
        options(items, ExtraOption.LOCAL_PREMIUM);
        gap(items);

        header(items, "LuxGram sign", "Значок LuxGram");
        items.add(LuxRow.check(ROW_BADGE, R.drawable.msg_contacts, t("Sign next to my name", "Значок возле моего имени"),
                t("Others with LuxGram will see its icon next to your name. In other apps the name looks as before.",
                        "Люди с LuxGram увидят возле твоего имени его значок. В других приложениях имя выглядит как раньше."), LuxBadge.isOn(currentAccount)));
        options(items, ExtraOption.SHOW_BADGES);
        info(items, "The sign works through an invisible mark at the end of your name and bio. For your contacts it is found in the bio, after the chat or the profile was opened.",
                "Значок держится на невидимой метке в конце имени и раздела «О себе». У твоих контактов он находится по разделу «О себе», после того как открыт чат или профиль.");

        header(items, "In the list of devices", "В списке устройств");
        items.add(LuxRow.value(ROW_DEVICE, R.drawable.msg_contacts, t("Phone", "Телефон"), null, device(LuxDevice.NAME)));
        items.add(LuxRow.value(ROW_SYSTEM, 0, t("System", "Система"), null, device(LuxDevice.SYSTEM)));
        info(items, "Telegram shows these names in âDevicesâ, in this account and nowhere else. They change after LuxGram is closed and opened again.",
                "Под этими названиями телефон виден в разделе «Устройства» твоего аккаунта, больше нигде. Поменяются, когда закроешь и снова откроешь LuxGram.");

        header(items, "Numbers and time", "Числа и время");
        options(items, ExtraOption.EXACT_NUMBERS, ExtraOption.SECONDS);
        gap(items);

        header(items, "Notifications and archive", "Уведомления и архив");
        if (!LuxPush.works()) { // with Google's push there is nothing to look for
            options(items, ExtraOption.WATCH);
        }
        items.add(LuxRow.value(ROW_PUSH, R.drawable.msg_info, t("How messages come now", "Как сейчас приходят сообщения"), LuxWatch.text(), null));
        options(items, ExtraOption.NOTIFY_NOW, ExtraOption.HIDE_ARCHIVE, ExtraOption.KEEP_ARCHIVED);
        gap(items);

        header(items, "Calls and voice messages", "Звонки и голосовые");
        options(items, ExtraOption.CONFIRM_CALL, ExtraOption.NO_PROXIMITY);
        items.add(LuxRow.value(ROW_EQUALIZER, R.drawable.msg_customize, LuxEqualizer.title(),
                t("Low, middle and high tones of the voice messages you listen to.", "Низкие, средние и высокие в голосовых, которые ты слушаешь."), LuxEqualizer.name()));
        gap(items);
    }

    private void fillEqualizer(ArrayList<UItem> items) {
        items.add(card(presets));
        gap(items);
        items.add(card(sliders));
        info(items, "Works for all voice messages, only on this phone and only while you listen: the messages don't change, the others hear them as before. Start a voice message and move a slider to hear the difference at once.",
                "Действует на все голосовые, только на этом телефоне и только когда ты слушаешь: сами сообщения не меняются, другие слышат их как раньше. Включи голосовое и подвигай ползунок, разница слышна сразу.");
    }

    private void fillLook(ArrayList<UItem> items) {
        items.add(card(preview));
        gap(items);

        header(items, "Corners of avatars", "Закругление аватарок");
        items.add(UItem.asIntSlideView(1, 0, LuxLook.avatarCorners, 100,
                value -> value == 0 ? t("Square", "Квадрат") : value == 100 ? t("Circle", "Круг") : value + "%", value -> {
                    LuxLook.setAvatarCorners(value);
                    preview.update();
                    messages.update();
                    refreshLists();
                }));
        info(items, "One shape for all avatars: in the list of chats, in chats, in profiles, in groups with topics and for the ring of stories.",
                "Одна форма для всех аватарок: в списке чатов, в переписке, в профиле, в группах с темами и у кольца историй.");

        header(items, "Main screen", "Главный экран");
        options(items, ExtraOption.HIDE_STORIES, ExtraOption.HIDE_WRITE_BUTTON, ExtraOption.SNOW, ExtraOption.DRIFTS);
        items.add(LuxRow.value(ROW_MOTION, R.drawable.msg_theme, LuxChoice.MOTION.title(),
                t("Lights, petals or a neon frame over the whole app. It rests when the screen isn't touched for 45 seconds, and when the battery is low or the phone is hot.",
                        "Огни, лепестки или неоновая рамка поверх всего приложения. Замирает, если 45 секунд не трогать экран, а также при слабой батарее и нагреве."),
                LuxChoice.MOTION.name(LuxChoice.MOTION.value)));
        gap(items);

        header(items, "Style", "Стиль");
        items.add(LuxRow.value(ROW_STYLE_PAGE, R.drawable.msg_theme, t("Change style", "Изменить стиль"),
                t("Ten ready looks in one tap", "Десять готовых оформлений в один тап"), null));
        gap(items);

        header(items, "Send button", "Кнопка отправки");
        items.add(LuxRow.value(ROW_SEND_COLOR, 0, LuxChoice.SEND_COLOR.title(), null, LuxChoice.SEND_COLOR.name(LuxChoice.SEND_COLOR.value)));
        items.add(card(sends));
        gap(items);

        header(items, "Liquid glass", "Жидкое стекло");
        options(items, ExtraOption.LIQUID_GLASS);
        if (LuxLiquid.on()) {
            items.add(UItem.asIntSlideView(1, 0, LuxLiquid.clear(), 100,
                    value -> value == 0 || value == 100 ? value + "%" : t("Clear by ", "Прозрачность ") + value + "%", value -> { // the ends have no room for the word
                        LuxLiquid.setClear(value);
                        AndroidUtilities.cancelRunOnUIThread(repaintGlass);
                        AndroidUtilities.runOnUIThread(repaintGlass, 300);
                    }));
            items.add(LuxRow.value(ROW_GLASS_TINT, 0, LuxChoice.GLASS_TINT.title(), null, LuxChoice.GLASS_TINT.name(LuxChoice.GLASS_TINT.value)));
            items.add(card(drops));
        }
        options(items, ExtraOption.SLEIGH);
        options(items, ExtraOption.COOL_DOWN);
        gap(items);

        header(items, "Bottom tabs", "Нижние вкладки");
        items.add(LuxRow.value(ROW_BOTTOM_TABS, R.drawable.tabs_reorder, get(AyuStrings.TABS_SET_UP),
                t("News, chats, calls, settings: change their order or remove what you don't need. Holding a tab opens the same.",
                        "Новости, чаты, звонки, настройки: поменяй местами или убери лишнее. То же самое откроется, если удержать вкладку."), null));
        gap(items);

        header(items, "Chat tabs", "Вкладки чатов");
        items.add(LuxRow.value(ROW_TABS_SETUP, R.drawable.msg_list, t("Set up folders", "Настроить папки"),
                t("Add, remove, rename and reorder them", "Добавить, убрать, переименовать, поменять порядок"), null));
        options(items, ExtraOption.HIDE_ALL_CHATS, ExtraOption.HIDE_TAB_COUNTERS, ExtraOption.HIDE_TABS_BAR);
        if (LuxChannel.exists()) {
            items.add(LuxRow.check(ROW_CHANNEL_TAB, R.drawable.msg_channel, t("LuxGram tab", "Вкладка LuxGram"),
                    t("The last tab opens the channel with news and new versions", "Последняя вкладка открывает канал с новостями и новыми версиями"),
                    AyuConfig.channelTab));
        }
        info(items, "The tabs above the chats are your folders: add one and it gets a tab.",
                "Вкладки над чатами это твои папки: добавь папку, и для неё появится вкладка.");
        gap(items);

        items.add(card(messages));
        gap(items);
        header(items, "Messages and text", "Сообщения и текст");
        options(items, ExtraOption.NO_TAILS, ExtraOption.SYSTEM_EMOJI, ExtraOption.SYSTEM_FONT);
        gap(items);
    }

    private void fillTabs(ArrayList<UItem> items) {
        items.add(card(tabs));
        info(items, "A tick shows a tab or removes it. Drag a tab by the lines on the right to move it. If you remove Settings, they open from the menu with three dots above the chats.",
                "Галочка показывает вкладку или убирает её. Чтобы переставить, потяни за полоски справа. Если убрать «Настройки», они откроются из меню с тремя точками над чатами.");
        if (LuxTabs.isChosen()) {
            items.add(LuxRow.value(ROW_BOTTOM_TABS_RESET, R.drawable.msg_reset, t("As it was in the beginning", "Вернуть как было"), null, null));
            gap(items);
        }
    }

    private void fillStyle(ArrayList<UItem> items) {
        items.add(card(messages));
        gap(items);
        header(items, "Styles", "Стили");
        items.add(card(styles));
        info(items, "Tap a style \u2014 the whole app changes at once.",
                "Нажми на стиль \u2014 всё приложение меняется сразу.");
    }

    private void fillMenu(ArrayList<UItem> items) {
        items.add(card(menu));
        info(items, "Take a tick away, and the item leaves the menu that opens when you tap a message. An item with a tick is shown only where it fits: “Edit” for your own messages, “Copy photo” for photos. What you hid can still be done by holding a message and using the buttons at the top.",
                "Убери галочку, и пункт исчезнет из меню, которое открывается по нажатию на сообщение. Пункт с галочкой виден там, где он подходит: «Изменить» у твоих сообщений, «Копировать фото» у фотографий. Скрытое действие остаётся доступным: выдели сообщение удержанием, и кнопки появятся сверху.");
        if (LuxMenu.shown() < LuxMenu.values().length) {
            items.add(LuxRow.value(ROW_MENU_ALL, R.drawable.msg_reset, t("Show all items", "Показать все пункты"), null, null));
            gap(items);
        }
    }

    private void fillChats(ArrayList<UItem> items) {
        items.add(card(preview));
        gap(items);
        header(items, "Sticker size", "Размер стикеров");
        items.add(UItem.asIntSlideView(1, 25, ExtraOption.stickerSize, 70, value -> value + "%", value -> {
            ExtraOption.setStickerSize(value);
            preview.update();
        }));
        options(items, ExtraOption.HIDE_STICKER_TIME, ExtraOption.MORE_RECENT_STICKERS);
        gap(items);

        items.add(card(messages));
        gap(items);
        header(items, "Messages", "Сообщения");
        options(items, ExtraOption.EDITED_ICON, ExtraOption.HIDE_REACTIONS, ExtraOption.HIDE_SHARE, ExtraOption.NO_GREETING);
        gap(items);

        header(items, "Typing", "Ввод сообщения");
        options(items, ExtraOption.MENTION_COMMA, ExtraOption.HIDE_KEYBOARD, ExtraOption.NO_SEND_AS);
        gap(items);

        header(items, "Gestures", "Жесты");
        items.add(card(doubleTap));
        options(items, ExtraOption.NO_SWIPE_REPLY, ExtraOption.NO_NEXT_CHANNEL);
        gap(items);

        header(items, "In the menu of a message", "В меню сообщения");
        items.add(LuxRow.value(ROW_MENU_PAGE, R.drawable.msg_list, t("Choose the items", "Выбрать пункты меню"),
                t("Reply, copy, forward, pin, edit, delete, details: keep only what you need.", "Ответить, копировать, переслать, закрепить, изменить, удалить, подробности: оставь только нужное."),
                LuxMenu.shown() + t(" of ", " из ") + LuxMenu.values().length));
        gap(items);

        header(items, "Forwarding", "Пересылка");
        options(items, ExtraOption.NO_FORWARD_LIMITS);
        info(items, "Lets you copy, save and forward even where the author turned it off \u2014 your own groups too.",
                "Позволяет копировать, сохранять и пересылать даже там, где автор это запретил \u2014 и в твоих группах тоже.");
    }

    private void fillMedia(ArrayList<UItem> items) {
        header(items, "Sending", "Отправка");
        items.add(LuxRow.check(ROW_ORIGINAL, R.drawable.msg_photos, get(AyuStrings.SEND_ORIGINAL), get(AyuStrings.SEND_ORIGINAL_INFO), AyuConfig.sendOriginalQuality));
        items.add(card(metadata));
        if (AyuConfig.removeMetadata) {
            info(items, "The date, the place and the phone model go away, also from files. The picture stays untouched.",
                    "Дата, место съёмки и модель телефона удаляются, из файлов тоже. Сама картинка не меняется.");
        } else {
            info(items, "Now the people you write to can see when, where and with what phone it was taken, if it goes as a file.",
                    "Сейчас в файле видно, когда, где и на какой телефон снято фото или видео.");
        }

        header(items, "Voice", "Голос");
        items.add(card(voices));
        info(items, "Your own voice isn't in the message at all, so no program can bring it back. The words, the accent and the way you speak stay, people who know you well may guess.",
                "Твоего настоящего голоса в сообщении нет совсем, поэтому его не вернуть никакой программой. Слова, акцент и манера речи остаются, близкие могут догадаться.");

        header(items, "Camera", "Камера");
        options(items, ExtraOption.HIDE_GALLERY_CAMERA, ExtraOption.PHONE_CAMERA);
        gap(items);

        header(items, "Watching and downloads", "Просмотр и загрузка");
        items.add(card(seek));
        gap(items);

        header(items, "Speed", "Скорость");
        options(items, ExtraOption.FAST_DOWNLOADS);
        info(items, "A measurement on this phone with the switch on will tell the real speed \u2014 server limits may be lower than your internet.",
                "Реальную скорость покажет замер на этом телефоне с включённым переключателем — лимиты серверов могут быть ниже твоего интернета.");
        gap(items);
    }

    private static String installed() {
        return BuildVars.BUILD_VERSION_STRING + " (" + BuildConfig.LUXGRAM_BUILD + ")";
    }

    private static String checked() {
        final long time = LuxUpdate.checkedAt();
        return LuxUpdate.isChecking() ? t("Checking…", "Проверяю…") : time == 0 ? ""
                : t("Checked: ", "Проверено: ") + LocaleController.formatDateTime(time / 1000, true) + ".";
    }

    private void checkUpdate() {
        if (LuxUpdate.get() != null) {
            LuxUpdate.show(getParentActivity());
            return;
        }
        LuxUpdate.check(known -> {
            if (getParentActivity() == null || listView == null) return;
            changed();
            if (LuxUpdate.get() != null) {
                LuxUpdate.show(getParentActivity());
            } else if (known) {
                BulletinFactory.of(this).createSimpleBulletin(R.raw.done, t("You have the newest version", "Стоит самая новая версия")).show();
            } else {
                BulletinFactory.of(this).createErrorBulletin(t("Could not check. Is there internet?", "Не получилось проверить. Есть ли интернет?")).show();
            }
        });
        changed();
    }

    private void fillOther(ArrayList<UItem> items) {
        items.add(card(preview));
        gap(items);

        if (LuxUpdate.isAvailable()) {
            final LuxUpdate.Version version = LuxUpdate.get();
            header(items, "New versions", "Новые версии");
            items.add(version == null
                    ? LuxRow.value(ROW_UPDATE, R.drawable.msg_download, t("Check for a new version", "Проверить обновление"),
                            t("Installed: ", "Стоит версия ") + installed() + ". " + checked() + "\n" + LuxUpdate.released(), null)
                    : LuxRow.value(ROW_UPDATE, R.drawable.msg_download, t("A new LuxGram is out", "Вышел новый LuxGram"),
                            t("Installed: ", "Стоит версия ") + installed() + t(", new: ", ", новая ") + version.title() + ".\n" + LuxUpdate.released(), version.size()));
            items.add(LuxRow.check(ROW_UPDATE_AUTO, R.drawable.msg_recent, t("Tell me about new versions", "Сообщать о новых версиях"),
                    t("LuxGram looks at its page on GitHub twice a day, only while it is open. Nothing about you is sent.",
                            "LuxGram два раза в день заглядывает на свою страницу на GitHub, и только пока открыт. О тебе ничего не отправляется."), AyuConfig.checkUpdates));
            gap(items);
        }

        header(items, "If something breaks", "Если что-то сломалось");
        items.add(LuxRow.value(ROW_CRASHES, R.drawable.msg_report, LuxCrash.title(),
                t("Crashes and freezes are written down on this phone only. The report has the place of the error, the model of the phone and the version, no chats and no account.",
                        "Вылеты и зависания записываются только на этом телефоне. В отчёте место ошибки, модель телефона и версия, переписок и аккаунта там нет."),
                LuxCrash.isEmpty() ? t("Empty", "Пусто") : null));
        items.add(LuxRow.check(ROW_CRASHES_AUTO, R.drawable.msg_recent, LuxCrash.automaticTitle(),
                t("After a crash the report goes to the group about LuxGram as a message from you, and you join the group if you are not in it. Its members see your name.",
                        "После вылета отчёт уйдёт в группу LuxGram сообщением от тебя, а если тебя в ней нет, ты вступишь. Участники увидят твоё имя."), LuxCrash.isAutomatic()));
        gap(items);

        header(items, "Settings of LuxGram", "Настройки LuxGram");
        items.add(LuxRow.value(ROW_EXPORT, R.drawable.msg_share, t("Share or save the settings", "Поделиться или сохранить"),
                t("Send your settings to a friend or to Saved Messages right in LuxGram, or keep the file on the phone. Accounts and chats are not in it.",
                        "Отправь свои настройки другу или в «Избранное» прямо в LuxGram либо сохрани файл на телефон. Аккаунтов и переписки в нём нет."), null));
        items.add(LuxRow.value(ROW_IMPORT, R.drawable.msg_retry, t("Restore from a file", "Восстановить из файла"),
                t("Choose a file on the phone. A file that came in a chat only has to be tapped.",
                        "Выбери файл на телефоне. Если файл прислали в чат, просто нажми на него там."), null));
        gap(items);
        items.add(LuxRow.value(ROW_RESET, R.drawable.msg_reset, t("Reset", "Сбросить настройки"),
                t("Everything returns to how it was after installation. Saved deleted messages and the edit history stay.",
                        "Всё вернётся к виду после установки. Сохранённые удалённые сообщения и история изменений останутся."), null).red());
        gap(items);
    }

    private static String[] doubleTapNames() {
        return new String[]{
                get(AyuStrings.DOUBLE_TAP_REACTION), get(AyuStrings.DOUBLE_TAP_NONE), get(AyuStrings.DOUBLE_TAP_REPLY),
                get(AyuStrings.DOUBLE_TAP_COPY), get(AyuStrings.DOUBLE_TAP_EDIT)
        };
    }

    // ---- actions

    @Override
    public void onResume() {
        super.onResume();
        if (page == GENERAL) {
            LuxPush.setListener(this::changed);
            // The bio of this account is needed for the sign.
            getMessagesController().loadFullUser(getUserConfig().getCurrentUser(), classGuid, false);
        }
    }

    @Override
    public void onPause() {
        super.onPause();
        if (page == GENERAL) LuxPush.setListener(null);
    }

    @Override
    protected void onClick(UItem item, View view, int position, float x, float y) {
        if (item.id >= OPTIONS && item.id < OPTIONS + ExtraOption.values().length) {
            final ExtraOption option = ExtraOption.values()[item.id - OPTIONS];
            option.toggle();
            apply(option);
            changed();
            return;
        }
        switch (item.id) {
            case ROW_GHOST_ALL: AyuConfig.toggleGhostMode(); break;
            case ROW_GHOST_READ: AyuConfig.setSendReadPackets(!AyuConfig.sendReadPackets); break;
            case ROW_GHOST_ONLINE: AyuConfig.setSendOnlinePackets(!AyuConfig.sendOnlinePackets); break;
            case ROW_GHOST_TYPING: AyuConfig.setSendUploadProgress(!AyuConfig.sendUploadProgress); break;
            case ROW_GHOST_STORIES: AyuConfig.setSendReadStories(!AyuConfig.sendReadStories); break;
            case ROW_GHOST_READ_AFTER_SEND: AyuConfig.setMarkReadAfterSend(!AyuConfig.markReadAfterSend); break;
            case ROW_SAVE_DELETED: AyuConfig.setSaveDeletedMessages(!AyuConfig.saveDeletedMessages); break;
            case ROW_SAVE_EDITS: AyuConfig.setSaveMessagesHistory(!AyuConfig.saveMessagesHistory); break;
            case ROW_CLEAR_EDITS: confirmClear(); return;
            case ROW_ORIGINAL: AyuConfig.setSendOriginalQuality(!AyuConfig.sendOriginalQuality); break;
            case ROW_ADS: AyuConfig.setDisableAds(!AyuConfig.disableAds); break;
            case ROW_FILTERS: AyuConfig.setRegexFiltersEnabled(!AyuConfig.regexFiltersEnabled); break;
            case ROW_FILTERS_IN_CHATS: AyuConfig.setRegexFiltersInChats(!AyuConfig.regexFiltersInChats); break;
            case ROW_FILTERS_CASE: AyuConfig.setRegexFiltersCaseInsensitive(!AyuConfig.regexFiltersCaseInsensitive); break;
            case ROW_FILTERS_EDIT: editFilters(); return;
            case ROW_TABS_SETUP: presentFragment(new org.telegram.ui.FiltersSetupActivity()); return;
            case ROW_DEVICE: editDevice(LuxDevice.NAME); return;
            case ROW_SYSTEM: editDevice(LuxDevice.SYSTEM); return;
            case ROW_MOTION: chooseMotion(); return;
            case ROW_STYLE_PAGE: presentFragment(new LuxPageActivity(STYLE)); return;
            case ROW_EQUALIZER: presentFragment(new LuxPageActivity(EQUALIZER)); return;
            case ROW_MENU_PAGE: presentFragment(new LuxPageActivity(MENU)); return;
            case ROW_MENU_ALL: LuxMenu.showAll(); menu.update(); break;
            case ROW_BOTTOM_TABS: presentFragment(new LuxPageActivity(TABS)); return;
            case ROW_BADGE: turnBadge(); return;
            case ROW_BOTTOM_TABS_RESET: LuxTabs.reset(); tabs.update(); break;
            case ROW_CRASHES: LuxCrash.send(this); return;
            case ROW_CRASHES_AUTO: LuxCrash.setAutomatic(!LuxCrash.isAutomatic()); break;
            case ROW_EXPORT: share(null); return;
            case ROW_IMPORT: chooseFile(false); return;
            case ROW_RESET: confirmReset(); return;
            case ROW_UPDATE: checkUpdate(); return;
            case ROW_UPDATE_AUTO: AyuConfig.setCheckUpdates(!AyuConfig.checkUpdates); break;
            case ROW_PUSH:
                LuxPush.connectAgain();
                BulletinFactory.of(this).createSimpleBulletin(R.raw.done, t("Asked Google Play once more", "Ещё раз спросил у Google Play")).show();
                return;
            case ROW_CHANNEL_TAB:
                AyuConfig.setChannelTab(!AyuConfig.channelTab);
                getNotificationCenter().postNotificationName(NotificationCenter.dialogFiltersUpdated);
                break;
            default: return;
        }
        changed();
    }

    /** Most options are read when something is drawn; these need a push. */
    private void apply(ExtraOption option) {
        switch (option) {
            case SHOW_BADGES:
                getNotificationCenter().postNotificationName(NotificationCenter.updateInterfaces, MessagesController.UPDATE_MASK_NAME);
                break;
            case HIDE_STORIES:
                getNotificationCenter().postNotificationName(NotificationCenter.storiesUpdated);
                break;
            case HIDE_ALL_CHATS:
            case HIDE_TAB_COUNTERS:
            case HIDE_TABS_BAR:
                getNotificationCenter().postNotificationName(NotificationCenter.dialogFiltersUpdated);
                break;
            case HIDE_ARCHIVE:
                for (int account = 0; account < UserConfig.MAX_ACCOUNT_COUNT; account++) {
                    if (UserConfig.getInstance(account).isClientActivated()) {
                        MessagesController.getInstance(account).sortDialogs(null);
                        NotificationCenter.getInstance(account).postNotificationName(NotificationCenter.dialogsNeedReload);
                    }
                }
                break;
            case LIQUID_GLASS:
                LuxLiquid.sync(LuxScene.glass());
                Theme.refreshThemeColors(); // the lights behind the screens come and go with the glass
                repaintGlass.run();
                break;
            case LOCAL_PREMIUM:
                LuxPremium.changed();
                break;
            case WATCH:
                LuxWatch.plan();
                break;
            case SLEIGH: // it shows itself at once
                if (option.on && getParentActivity() instanceof org.telegram.ui.LaunchActivity) {
                    ((org.telegram.ui.LaunchActivity) getParentActivity()).luxSleigh(() -> {});
                }
                break;
            case COOL_DOWN:
                LuxHeat.refresh();
                break;
            case SYSTEM_FONT:
                AndroidUtilities.resetBoldTypeface();
                break;
            case SYSTEM_EMOJI:
                SharedConfig.useSystemEmoji = option.on;
                MessagesController.getGlobalMainSettings().edit().putBoolean("useSystemEmoji", option.on).apply();
                refreshLists();
                break;
            default:
                break;
        }
    }

    /** The screens below take the colours of their glass when they are made. */
    private final Runnable repaintGlass = () -> {
        if (getParentLayout() != null) {
            getParentLayout().rebuildAllFragmentViews(false, false);
        }
    };

    private void pickGlass(int tint) {
        LuxChoice.GLASS_TINT.set(tint);
        Theme.refreshThemeColors(); // the lights behind the screens take the shade too
        repaintGlass.run();
        changed();
    }

    private void refreshLists() {
        getNotificationCenter().postNotificationName(NotificationCenter.updateInterfaces, MessagesController.UPDATE_MASK_AVATAR);
    }

    private void chooseMotion() {
        final AlertDialog.Builder builder = new AlertDialog.Builder(getParentActivity(), getResourceProvider());
        builder.setTitle(LuxChoice.MOTION.title());
        builder.setItems(LuxChoice.MOTION.names(), (dialog, which) -> {
            LuxChoice.MOTION.set(which);
            changed();
        });
        showDialog(builder.create());
    }

    private static String device(String key) {
        final String own = LuxDevice.own(key);
        return TextUtils.isEmpty(own) ? t("as it is", "как есть") : own;
    }

    private void editDevice(String key) {
        final EditTextBoldCursor input = new EditTextBoldCursor(getParentActivity());
        input.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 17);
        input.setTextColor(Theme.getColor(Theme.key_dialogTextBlack, getResourceProvider()));
        input.setHintTextColor(Theme.getColor(Theme.key_dialogTextHint, getResourceProvider()));
        input.setHint(LuxDevice.real(key));
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(LuxDevice.LONGEST)});
        input.setBackground(null);
        input.setText(LuxDevice.own(key));
        input.setSelection(input.length());
        final FrameLayout container = new FrameLayout(getParentActivity());
        container.addView(input, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP, 24, 6, 24, 6));
        final AlertDialog.Builder builder = new AlertDialog.Builder(getParentActivity(), getResourceProvider());
        builder.setTitle(LuxDevice.NAME.equals(key) ? t("Phone", "Телефон") : t("System", "Система"));
        builder.setMessage(t("An empty field brings back the real one.", "Пустое поле вернёт настоящее."));
        builder.setView(container);
        builder.setPositiveButton(LocaleController.getString(R.string.Save), (dialog, which) -> {
            LuxDevice.set(key, input.getText().toString());
            AndroidUtilities.hideKeyboard(input);
            changed();
        });
        builder.setNeutralButton(t("Save and restart", "Сохранить и перезапустить"), (dialog, which) -> {
            LuxDevice.set(key, input.getText().toString());
            LuxBackup.restart(getParentActivity());
        });
        builder.setNegativeButton(LocaleController.getString(R.string.Cancel), null);
        showDialog(builder.create());
    }

    private void confirmClear() {
        final AlertDialog.Builder builder = new AlertDialog.Builder(getParentActivity(), getResourceProvider());
        builder.setTitle(get(AyuStrings.CLEAR_EDITS));
        builder.setMessage(get(AyuStrings.CLEAR_EDITS) + "?");
        builder.setPositiveButton(LocaleController.getString(R.string.Delete), (dialog, which) -> {
            AyuHistory.getInstance().clear();
            BulletinFactory.of(this).createSimpleBulletin(R.raw.done, get(AyuStrings.CLEARED)).show();
        });
        builder.setNegativeButton(LocaleController.getString(R.string.Cancel), null);
        showDialog(builder.create());
    }

    private void turnBadge() {
        final boolean on = !LuxBadge.isOn(currentAccount);
        final Runnable turn = () -> LuxBadge.turn(currentAccount, on, done -> {
            if (!done && getParentActivity() != null) {
                BulletinFactory.of(this).createErrorBulletin(t("Telegram didn't accept the change. Try again a little later.", "Telegram не принял изменение. Попробуй чуть позже.")).show();
            }
            changed();
        });
        if (!on) {
            turn.run();
            return;
        }
        final AlertDialog.Builder builder = new AlertDialog.Builder(getParentActivity(), getResourceProvider());
        builder.setTitle(t("Show the sign?", "Показывать значок?"));
        builder.setMessage(t("LuxGram adds an invisible mark to your name and bio in Telegram. Everybody with LuxGram will see that you use it. The switch takes the mark away again.",
                "LuxGram добавит невидимую метку к твоему имени и разделу «О себе» в Telegram. Все, у кого есть LuxGram, увидят, что ты им пользуешься. Выключишь, и метка исчезнет."));
        builder.setPositiveButton(t("Show", "Показывать"), (dialog, which) -> turn.run());
        builder.setNegativeButton(LocaleController.getString(R.string.Cancel), null);
        showDialog(builder.create());
    }

    private void confirmReset() {
        final AlertDialog.Builder builder = new AlertDialog.Builder(getParentActivity(), getResourceProvider());
        builder.setTitle(t("Reset", "Сбросить настройки"));
        builder.setMessage(t("All sections of LuxGram return to how they were after installation, the filter list included. The app will restart.",
                "Все разделы LuxGram вернутся к виду после установки, вместе со списком фильтров. Приложение перезапустится."));
        builder.setPositiveButton(t("Reset", "Сбросить"), (dialog, which) -> {
            LuxBackup.reset();
            MessagesController.getGlobalMainSettings().edit().remove("useSystemEmoji").commit();
            LuxBackup.restart(getParentActivity());
        });
        builder.setNegativeButton(LocaleController.getString(R.string.Cancel), null);
        showDialog(builder.create());
    }

    /** To a chat or to the phone. */
    private void share(String password) {
        final Context context = getParentActivity();
        if (context == null) return;
        sealWith = password;
        final BottomSheet sheet = new BottomSheet(context, false, getResourceProvider());
        final LinearLayout list = new LinearLayout(context);
        list.setOrientation(LinearLayout.VERTICAL);
        final TextView title = LuxRow.text(context, 20);
        title.setTypeface(AndroidUtilities.bold());
        title.setTextColor(Theme.getColor(Theme.key_dialogTextBlack, getResourceProvider()));
        title.setText(password == null ? t("Settings of LuxGram", "Настройки LuxGram") : t("Settings of LuxGram, with a password", "Настройки LuxGram под паролем"));
        list.addView(title, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 18, 18, 18, 8));
        final int words = AyuConfig.getRegexFilters().size();
        list.addView(LuxRow.view(context, getResourceProvider(), R.drawable.msg_share, t("Send in LuxGram", "Отправить в LuxGram"),
                t("Choose a friend, a group or Saved Messages. A tap on the file there applies the settings.",
                        "Выбери друга, группу или «Избранное». Настройки включатся там нажатием на файл.")
                        + (words == 0 ? "" : " " + t("Your filter list goes along, words in it: ", "Вместе с ними уйдёт твой список фильтров, слов в нём: ") + words + "."), () -> {
                    sheet.dismiss();
                    sendToChat();
                }), LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        list.addView(LuxRow.view(context, getResourceProvider(), R.drawable.msg_download, t("Save to the phone", "Сохранить на устройство"),
                t("Choose a folder for the file.", "Выбери папку, в которой будет лежать файл."), () -> {
                    sheet.dismiss();
                    chooseFile(true);
                }), LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, password == null ? 0 : 8));
        if (password == null) {
            list.addView(LuxRow.view(context, getResourceProvider(), R.drawable.msg_pin_code, t("Close the file with a password", "Закрыть файл паролем"),
                    t("Without the password nobody can look into it. It can't be restored.", "Без пароля никто не посмотрит, что внутри. Восстановить его нельзя."), () -> {
                        sheet.dismiss();
                        LuxPassword.create(getParentActivity(), getResourceProvider(), t("Password of the file", "Пароль файла"),
                                t("It will be needed to restore the settings.", "Он понадобится, чтобы восстановить настройки."), this::share);
                    }), LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 8));
        }
        sheet.setCustomView(list);
        showDialog(sheet);
    }

    /** What the file with the settings is closed with, null when it is open. */
    private String sealWith;

    private void sendToChat() {
        final String password = sealWith;
        org.telegram.messenger.Utilities.globalQueue.postRunnable(() -> {
            final File file = LuxBackup.saveToSend(password);
            AndroidUtilities.runOnUIThread(() -> sendToChat(file));
        });
    }

    private void sendToChat(File file) {
        if (file == null || getParentActivity() == null) {
            BulletinFactory.of(this).createErrorBulletin(t("Could not write the file", "Не получилось записать файл")).show();
            return;
        }
        final ShareAlert alert = new ShareAlert(getParentActivity(), null, file.getName(), false, null, false, getResourceProvider()) {
            @Override
            protected void onSend(LongSparseArray<TLRPC.Dialog> chats, int count, TLRPC.TL_forumTopic topic, boolean showToast) {
                final boolean saved = chats.size() == 1 && chats.keyAt(0) == getUserConfig().getClientUserId();
                BulletinFactory.of(LuxPageActivity.this).createSimpleBulletin(saved ? R.raw.saved_messages : R.raw.forward,
                        saved ? t("Settings are in Saved Messages", "Настройки в «Избранном»") : t("Settings are sent", "Настройки отправлены")).show();
            }
        };
        alert.sendingFile = file;
        showDialog(alert);
    }

    private void chooseFile(boolean save) {
        final Intent intent = new Intent(save ? Intent.ACTION_CREATE_DOCUMENT : Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType(save ? "application/json" : "*/*");
        if (save) {
            intent.putExtra(Intent.EXTRA_TITLE, LuxBackup.NAME + ".json");
        }
        try {
            startActivityForResult(intent, save ? REQUEST_EXPORT : REQUEST_IMPORT);
        } catch (Exception e) {
            BulletinFactory.of(this).createErrorBulletin(t("No app to choose a file", "Нет приложения для выбора файла")).show();
        }
    }

    @Override
    public void onActivityResultFragment(int requestCode, int resultCode, Intent data) {
        if (requestCode != REQUEST_EXPORT && requestCode != REQUEST_IMPORT || resultCode != Activity.RESULT_OK || data == null || data.getData() == null) {
            return;
        }
        if (requestCode == REQUEST_EXPORT) {
            final String password = sealWith;
            final android.net.Uri uri = data.getData();
            org.telegram.messenger.Utilities.globalQueue.postRunnable(() -> {
                final boolean saved = LuxBackup.save(uri, password);
                AndroidUtilities.runOnUIThread(() -> {
                    if (saved) {
                        BulletinFactory.of(this).createSimpleBulletin(R.raw.done, t("Settings are saved", "Настройки сохранены")).show();
                    } else {
                        BulletinFactory.of(this).createErrorBulletin(t("Could not write the file", "Не получилось записать файл")).show();
                    }
                });
            });
        } else if (!LuxBackup.offer(data.getData(), getParentActivity(), getResourceProvider())) {
            BulletinFactory.of(this).createErrorBulletin(t("This is not a settings file of LuxGram", "Это не файл настроек LuxGram")).show();
        }
    }

    private void editFilters() {
        final EditTextBoldCursor input = new EditTextBoldCursor(getParentActivity());
        input.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
        input.setTextColor(Theme.getColor(Theme.key_dialogTextBlack, getResourceProvider()));
        input.setHintTextColor(Theme.getColor(Theme.key_dialogTextHint, getResourceProvider()));
        input.setHint(get(AyuStrings.FILTERS_HINT));
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setGravity(Gravity.TOP | Gravity.START);
        input.setMinLines(4);
        input.setMaxLines(10);
        input.setBackground(null);
        input.setText(TextUtils.join("\n", AyuConfig.getRegexFilters()));
        final FrameLayout container = new FrameLayout(getParentActivity());
        container.addView(input, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP, 24, 6, 24, 6));

        final AlertDialog.Builder builder = new AlertDialog.Builder(getParentActivity(), getResourceProvider());
        builder.setTitle(get(AyuStrings.FILTERS_EDIT));
        builder.setView(container);
        builder.setPositiveButton(LocaleController.getString(R.string.Save), (dialog, which) -> {
            final ArrayList<String> filters = new ArrayList<>();
            String bad = null;
            for (String line : input.getText().toString().split("\n")) {
                if (TextUtils.isEmpty(line.trim())) {
                    continue;
                }
                if (AyuFilter.isValid(line)) {
                    filters.add(line);
                } else if (bad == null) {
                    bad = line;
                }
            }
            AyuConfig.setRegexFilters(filters);
            AndroidUtilities.hideKeyboard(input);
            listView.adapter.update(true);
            if (bad != null) {
                BulletinFactory.of(this).createErrorBulletin(get(AyuStrings.FILTERS_BAD) + bad).show();
            }
        });
        builder.setNegativeButton(LocaleController.getString(R.string.Cancel), null);
        showDialog(builder.create());
    }
}
