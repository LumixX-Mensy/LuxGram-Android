/*
 * LuxGram. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

import android.content.Context;
import android.content.SharedPreferences;

import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.R;

/**
 * Options for the look and the chats, in the spirit of exteraGram but written anew for this version.
 * Everything that changes the official behaviour is off until the user turns it on.
 */
public enum ExtraOption {

    HIDE_PHONE("hidePhone", R.drawable.msg_calls, "Hide my phone number", "Скрыть мой номер телефона",
        "Your number disappears from this phone's screen, in case somebody looks over your shoulder. Who sees it in Telegram is set in Privacy.",
        "Номер исчезнет с экрана этого телефона, если кто-то смотрит через плечо. Кому он виден в самом Telegram, выбирается в «Конфиденциальности»."),
    SHOW_ID("showId", R.drawable.msg_contacts, "Show ID in profiles", "Показывать ID в профилях",
        "The number Telegram gives to every person, group and channel. A username can be changed, an ID cannot.",
        "Номер, который Telegram даёт каждому человеку, группе и каналу. Имя пользователя можно сменить, а ID остаётся навсегда."),

    SHOW_BADGES("showBadges", R.drawable.msg_openprofile, "Show who has LuxGram", "Показывать, у кого LuxGram",
        "The icon next to the names of those who switched it on: in the list of chats, in chats and in profiles.",
        "Значок возле имени тех, кто его включил: в списке чатов, в переписке и в профиле.", true),
    RELATIVE_ONLINE("relativeOnline", R.drawable.msg_contacts_time, "“Last seen 5 min ago”", "«Был(а) 5 мин назад»",
        "Shows how long ago a person was online instead of the exact time. Works for the last 24 hours.",
        "Вместо точного времени показывает, сколько прошло с тех пор, как человек был в сети. Работает для последних суток."),
    WATCH("watch", R.drawable.msg_notifications, "Look for messages while LuxGram is closed", "Проверять сообщения, когда LuxGram закрыт",
        "About every 15 minutes, when Android allows it, LuxGram connects for some seconds and shows what is new. It does not stay in the background. When messages come through Google Play, this isn't needed and does nothing.",
        "Примерно раз в 15 минут, когда разрешит Android, LuxGram на несколько секунд выходит на связь и показывает новое. Постоянно в фоне он не работает. Если сообщения приходят через Google Play, проверка не нужна и не запускается.", true),
    NOTIFY_NOW("notifyNow", R.drawable.msg_notifications, "Notifications without a delay", "Уведомления без задержки",
        "Telegram waits up to 3 seconds in case you read the message on another device. With this on, the notification comes at once.",
        "Telegram ждёт до 3 секунд: вдруг ты прочитаешь сообщение на другом устройстве. С этой настройкой уведомление приходит сразу."),
    HIDE_ARCHIVE("hideArchive", R.drawable.msg_archive_hide, "Hide the archive", "Скрыть архив",
        "The archive is no longer above the chats. You can still open it from the ⋮ menu of the main screen.",
        "Строка «Архив» пропадёт из списка чатов. Открыть его по-прежнему можно через меню ⋮ на главном экране."),
    KEEP_ARCHIVED("keepArchived", R.drawable.msg_archive, "Don't unarchive by a swipe", "Не возвращать из архива свайпом",
        "A swipe inside the archive no longer brings a chat back to the main list by accident.",
        "Случайный свайп внутри архива больше не вернёт чат в общий список."),

    HIDE_WRITE_BUTTON("hideWriteButton", R.drawable.floating_pencil, "Hide the write button", "Скрыть кнопку с карандашом",
        "Removes the round button in the corner of the chat list. A new chat can be started from the search.",
        "Убирает круглую кнопку в углу списка чатов. Начать новый чат можно через поиск."),
    HIDE_TAB_COUNTERS("hideTabCounters", R.drawable.msg_folders_read, "Hide counters on folders", "Скрыть счётчики на папках",
        "The names of the folders stay without the number of unread chats.",
        "На папках останутся только названия, без числа непрочитанных чатов."),
    SNOW("snow", R.drawable.lux_snow, "Snow above the chat list", "Снег над списком чатов",
        "Like in the official app at New Year, but all year round. It is drawn only while the chat list is open and uses a little more battery then.",
        "Как в обычном Telegram под Новый год, только круглый год. Рисуется, пока открыт список чатов, и в это время тратит чуть больше батареи."),
    DRIFTS("drifts", R.drawable.lux_snow, "Snow falls on the chats", "Снег ложится на чаты",
        "Flakes fall over the list of chats and pile up on every row. Run a finger over them and the snow is wiped away. Uses battery while the list is open; it rests when nobody touches the screen for 45 seconds and stops when the battery is low.",
        "Снежинки падают на список чатов и копятся сугробами на каждой строке. Проведи пальцем, и снег сотрётся. Тратит батарею, пока открыт список: если 45 секунд не трогать экран, снег замирает, а при энергосбережении не идёт."),
    LOCAL_PREMIUM("localPremium", R.drawable.msg_premium_liststar, "Local Premium", "Локальный Premium",
        "Opens what Telegram locks only in the app: as many folders as you like, more pinned chats, more stickers and GIFs, any order of folders, translation of whole chats. It works on this phone only and nobody sees it. What Telegram's server checks itself stays closed: Premium stickers and emoji in messages to others, files over 2 GB. Folders and pins above the usual number live on this phone only.",
        "Открывает то, что Telegram закрывает только в приложении: сколько угодно папок и в любом порядке, больше закреплённых чатов, стикеров и GIF, перевод целых чатов. Действует только на этом телефоне, другие этого не видят. Что проверяет сам сервер Telegram, останется закрытым: Premium-стикеры и эмодзи в сообщениях другим, файлы больше 2 ГБ. Папки и закрепы сверх обычного числа хранятся только на этом телефоне."),
    LIQUID_GLASS("liquidGlass", R.drawable.msg_theme, "Liquid glass in any style", "Жидкое стекло в любом стиле",
        "The panels, the menus and the bottom tabs become see-through glass. In dark themes soft lights shine through the cards of the settings, the buttons and the profile. Hold a bottom tab and slide to another one: the drop shows what is under it enlarged and bent, like on an iPhone. Uses a little more battery while the chats are open.",
        "Панели, меню и нижние вкладки становятся прозрачным стеклом. В тёмных темах сквозь карточки настроек, кнопки и профиль мягко светит фон. Зажми нижнюю вкладку и веди к другой: капля увеличивает и преломляет всё, что под ней, как на iPhone. Пока открыт список чатов, тратит чуть больше батареи."),
    SLEIGH("sleigh", R.drawable.lux_sleigh, "Santa's sleigh between accounts", "Сани Деда Мороза при смене аккаунта",
        "Santa flies by in his sleigh and pulls an arc of liquid glass over the screen: before it is the old account, behind it the new one. The phone trembles a little. Two quick taps on the “Profile” tab go to the next account.",
        "Дед Мороз пролетает на санях и тянет за собой дугу жидкого стекла: перед ней старый аккаунт, за ней уже новый. Телефон слегка вибрирует. Два быстрых нажатия на вкладку «Профиль» переключают на следующий аккаунт.", true),
    COOL_DOWN("coolDown", R.drawable.msg2_battery, "Let the phone cool down", "Остужать телефон",
        "When Android reports that the phone is getting hot, the heaviest effects switch off: first the bending of the glass, then blur and moving backgrounds, and automatic playback last. A minute after it has cooled down they come back.",
        "Когда Android сообщает, что телефон нагревается, самые тяжёлые эффекты выключаются: сначала преломление стекла, потом размытие и движущийся фон, в последнюю очередь автозапуск видео. Через минуту после остывания всё возвращается.", true),
    NO_TAILS("noTails", R.drawable.msg_discussion, "Messages without tails", "Сообщения без хвостиков",
        "Bubbles become even rounded rectangles.",
        "Пузыри сообщений станут ровными скруглёнными прямоугольниками."),
    SYSTEM_EMOJI("systemEmoji", R.drawable.msg_emoji_smiles, "Emoji of the phone", "Эмодзи как в телефоне",
        "The emoji of your Samsung instead of the ones Telegram brings.",
        "Вместо эмодзи Telegram будут те, что стоят в твоём телефоне."),

    HIDE_REACTIONS("hideReactions", R.drawable.msg_reactions, "Hide reactions", "Скрыть реакции",
        "Reactions under messages are not shown. You can still send yours from the menu of a message, a double tap doesn't send any.",
        "Реакции под сообщениями не показываются. Свою можно поставить через меню сообщения, двойное нажатие её не ставит."),
    EDITED_ICON("editedIcon", R.drawable.msg_edit, "A pencil instead of “edited”", "Карандаш вместо «изменено»",
        "A small ✎ next to the time takes less room than the word.",
        "Рядом со временем будет маленький значок ✎: он занимает меньше места, чем слово."),
    MENTION_COMMA("mentionComma", R.drawable.msg_mention, "Comma after a mention", "Запятая после упоминания",
        "Pick a person from the list after @ and get “Anna, ” ready to go on writing.",
        "Выбираешь человека из списка после @, и сразу получается «Аня, »: можно писать дальше."),
    NO_SEND_AS("noSendAs", R.drawable.msg_channel, "Hide “Send as”", "Скрыть «Отправить как»",
        "In some groups the input field has a round button that chooses who writes: you or your channel. This removes it.",
        "В некоторых группах у поля ввода есть кружок с выбором, от чьего имени писать: от себя или от своего канала. Он исчезнет."),
    NO_SWIPE_REPLY("noSwipeReply", R.drawable.input_reply, "Don't reply by a swipe", "Не отвечать свайпом",
        "A swipe on a message to the left does nothing. Reply from the message menu.",
        "Свайп по сообщению влево перестанет открывать ответ. Ответить можно через меню сообщения."),
    MORE_RECENT_STICKERS("moreRecentStickers", R.drawable.msg_recent, "200 recent stickers", "200 недавних стикеров",
        "The “Recent” tab remembers up to 200 stickers instead of 20.",
        "Вкладка «Недавние» запомнит до 200 стикеров вместо 20."),
    HIDE_GALLERY_CAMERA("hideGalleryCamera", R.drawable.msg_photos, "No camera in the gallery", "Не показывать камеру в галерее",
        "The live camera picture no longer takes a place among the photos under the paper clip and doesn't use the battery. The camera has its own button in the row below.",
        "Живая картинка камеры больше не занимает место среди фото под скрепкой и не тратит батарею. Камера открывается отдельной кнопкой «Камера» в нижнем ряду.", true),
    PHONE_CAMERA("phoneCamera", R.drawable.msg_camera, "Take pictures with the phone's camera", "Снимать родной камерой телефона",
        "The camera button in the attachment menu opens the Samsung camera with all its modes. The live picture in the menu is off, which saves battery.",
        "Кнопка камеры в меню вложений откроет камеру Samsung со всеми её режимами. Живая картинка в самом меню не включается, и это бережёт батарею."),
    FAST_DOWNLOADS("fastDownloads", R.drawable.msg_speed, "No limits", "Без ограничений",
        "LuxGram takes the whole channel your internet gives: files load in dozens of parts at a time, and a video is sent in several streams. Telegram's own server limits still apply, especially without Premium. On a weak connection a video may start a little slower \u2014 turn it off then.",
        "LuxGram занимает весь канал, который даёт интернет: файлы качаются десятками кусков сразу, а видео отправляется в несколько потоков. Ограничения самих серверов Telegram всё равно действуют, особенно без Premium. На слабом интернете видео может начинаться чуть дольше — тогда выключи."),

    STORIES_ASK("storiesAsk", R.drawable.msg_stories_stealth2, "Ask before opening stories", "Спрашивать перед чужими историями",
        "Before a story opens, the app asks whether to watch it unnoticed or as usual.",
        "Перед открытием истории появится вопрос: посмотреть незаметно или как обычно."),
    KEEP_ONCE("keepOnce", R.drawable.msg_views, "Keep disappearing photos", "Не сжигать исчезающие фото",
        "Photos and videos for one view, 3 or 10 seconds stay in the chat, and you can open them again. The sender does not see that you opened them until you hold the photo and choose “Burn”.",
        "Фото и видео на один просмотр, на 3 или 10 секунд остаются в чате, их можно открывать снова. Отправитель не узнает, что ты смотрел(а), пока ты не удержишь фото и не выберешь «Сжечь».", true),
    BURN_ONCE("burnOnce", R.drawable.lux_burn, "Burn after viewing", "Сжигать после просмотра",
        "As soon as you open such a photo, it burns for the sender, as in the usual Telegram. With you it stays: faded and with the mark “burned”.",
        "Как только откроешь такое фото, у отправителя оно сгорит, как в обычном Telegram. А у тебя останется: потускнеет и получит отметку «сожжено»."),
    SAVE_ONCE("saveOnce", R.drawable.msg_gallery, "Save them to the gallery", "Сохранять их в галерею",
        "A disappearing photo or video that you open is also saved to the gallery of the phone.",
        "Когда откроешь исчезающее фото или видео, его копия появится в галерее телефона."),
    DELETED_FADED("deletedFaded", R.drawable.msg_spoiler, "Translucent deleted messages", "Полупрозрачные удалённые",
        "A deleted message fades a little, so you notice it at once.",
        "Удалённое сообщение немного бледнеет, и его видно с первого взгляда."),

    HIDE_STORIES("hideStories", R.drawable.msg_stories_myhide, "Hide stories", "Скрыть истории",
        "The circles with stories disappear from the main screen. In the profile of a person they stay.",
        "Кружочки с историями пропадут с главного экрана. В профиле человека они останутся."),
    HIDE_ALL_CHATS("hideAllChats", R.drawable.msg_folders, "Hide the “All Chats” folder", "Скрыть папку «Все чаты»",
        "Only your own folders stay. The archive is then opened from the ⋮ menu.",
        "Останутся только твои папки. Архив тогда открывается через меню ⋮."),

    HIDE_TABS_BAR("hideTabsBar", R.drawable.msg_archive_hide, "Hide the tabs bar", "Скрыть панель вкладок",
        "The folder tabs at the top disappear completely \u2014 only the chat list stays. Folders still open from the \u22ee menu.",
        "Полоса вкладок сверху полностью исчезает \u2014 остаётся только список чатов. Папки всё равно открываются через меню \u22ee."),

    SECONDS("secondsInTime", R.drawable.msg_autodelete, "Seconds in message time", "Секунды во времени сообщений",
        "14:05:32 instead of 14:05 on every message.",
        "У каждого сообщения будет 14:05:32 вместо 14:05."),
    EXACT_NUMBERS("exactNumbers", R.drawable.msg_views, "Exact numbers", "Точные числа",
        "12 437 instead of 12.4K: views, members, reactions.",
        "12 437 вместо 12,4K: просмотры, участники, реакции."),
    HIDE_SHARE("hideShareButton", R.drawable.msg_shareout, "Hide the share button", "Скрыть кнопку «Поделиться»",
        "The round arrow next to posts of channels disappears. Forwarding stays in the message menu.",
        "Пропадёт круглая стрелка рядом с записями каналов. Переслать можно через меню сообщения."),
    NO_NEXT_CHANNEL("noNextChannel", R.drawable.msg_channel, "Don't jump to the next channel", "Не переходить к следующему каналу",
        "Pulling up at the end of a channel no longer opens the next one with unread posts.",
        "Если потянуть вверх в конце канала, следующий непрочитанный канал больше не откроется."),
    NO_GREETING("noGreeting", R.drawable.msg_sticker, "No greeting sticker", "Без стикера-приветствия",
        "An empty chat opens without the large sticker that offers to say hello.",
        "Пустой чат откроется без большого стикера, который предлагает поздороваться."),
    HIDE_KEYBOARD("hideKeyboardOnScroll", R.drawable.input_keyboard, "Hide the keyboard when scrolling", "Прятать клавиатуру при прокрутке",
        "Scroll the messages and the keyboard goes away by itself.",
        "Начинаешь листать сообщения, и клавиатура сама убирается."),

    HIDE_STICKER_TIME("hideStickerTime", R.drawable.msg_recent, "Hide time on stickers", "Скрыть время на стикерах",
        "The dark plate with the time and ticks no longer covers the picture.",
        "Тёмная плашка со временем и галочками больше не закрывает картинку."),

    ROUND_REAR("roundRearCamera", R.drawable.msg_photo_switch2, "Start with the rear camera", "Начинать с основной камеры",
        "Video messages are recorded with the rear camera at first. You can still switch while recording.",
        "Кружочки сразу снимаются на основную камеру. Во время записи её можно переключить."),
    CONFIRM_CALL("confirmCall", R.drawable.msg_calls_regular, "Ask before calling", "Спрашивать перед звонком",
        "An accidental tap on the handset won't call anybody: first the app asks.",
        "Случайное нажатие на трубку никому не позвонит: сначала появится вопрос."),
    NO_PROXIMITY("noProximity", R.drawable.msg_voice_phone, "Voice messages only from the speaker", "Голосовые только через динамик",
        "If you raise the phone to your ear or cover the sensor, the sound won't move to the earpiece and the screen won't go dark.",
        "Если поднести телефон к уху или закрыть датчик, звук не уйдёт в разговорный динамик и экран не погаснет."),

    NO_FORWARD_LIMITS("noForwardLimits", R.drawable.msg_share, "Allow forwarding and copying everywhere", "Разрешить пересылку и копирование везде",
        "Select, copy, save and forward even where the author forbade it, your own groups included. Telegram refuses a real forward from such a chat, so LuxGram sends a copy with the name of the author in the first line.",
        "Выделяй, копируй, сохраняй и пересылай даже там, где автор это запретил, в том числе в своих группах. Настоящую пересылку из такого чата Telegram не пропускает, поэтому LuxGram отправляет копию и пишет имя автора первой строкой.", true),

    SYSTEM_FONT("systemFont", R.drawable.msg_photo_text_regular, "System font for bold text", "Системный шрифт для жирного текста",
        "Names and headings use the font of the phone. It changes after the app is restarted.",
        "Имена и заголовки будут написаны шрифтом телефона. Меняется после перезапуска приложения.");

    public static final int DOUBLE_TAP_REACTION = 0;
    public static final int DOUBLE_TAP_NONE = 1;
    public static final int DOUBLE_TAP_REPLY = 2;
    public static final int DOUBLE_TAP_COPY = 3;
    public static final int DOUBLE_TAP_EDIT = 4;

    public static final int STICKER_SIZE_DEFAULT = 50;

    private static final class Store {
        static final SharedPreferences preferences =
                ApplicationLoader.applicationContext.getSharedPreferences("ayuconfig", Context.MODE_PRIVATE);
    }

    /** Percent of the chat's width. */
    public static volatile int stickerSize = Store.preferences.getInt("stickerSize", STICKER_SIZE_DEFAULT);
    public static volatile int doubleTap = Store.preferences.getInt("doubleTapAction", DOUBLE_TAP_REACTION);

    private final String key;
    private final String[] title;
    private final String[] info;
    public final int icon;
    public volatile boolean on;

    ExtraOption(String key, int icon, String en, String ru, String enInfo, String ruInfo) {
        this(key, icon, en, ru, enInfo, ruInfo, false);
    }

    ExtraOption(String key, int icon, String en, String ru, String enInfo, String ruInfo, boolean byDefault) {
        this.key = key;
        this.icon = icon;
        this.title = new String[]{en, ru};
        this.info = new String[]{enInfo, ruInfo};
        this.on = Store.preferences.getBoolean(key, byDefault);
    }

    static boolean has(String key) {
        for (ExtraOption option : values()) {
            if (option.key.equals(key)) return true;
        }
        return false;
    }

    public String title() {
        return AyuStrings.get(title);
    }

    /** What it does, in a sentence or two. */
    public String info() {
        return AyuStrings.get(info);
    }

    /** The author forbade to forward and copy this message, and LuxGram was told to respect that. */
    public static boolean banned(org.telegram.tgnet.TLRPC.Message message) {
        return message != null && message.noforwards && !NO_FORWARD_LIMITS.on;
    }

    /** The same for the whole chat. */
    public static boolean banned(org.telegram.tgnet.TLRPC.Chat chat) {
        return chat != null && chat.noforwards && !NO_FORWARD_LIMITS.on;
    }

    public void toggle() {
        on = !on;
        Store.preferences.edit().putBoolean(key, on).apply();
    }

    public static void setStickerSize(int value) {
        stickerSize = value;
        Store.preferences.edit().putInt("stickerSize", value).apply();
    }

    public static void setDoubleTap(int value) {
        doubleTap = value;
        Store.preferences.edit().putInt("doubleTapAction", value).apply();
    }
}
