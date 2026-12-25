/*
 * AyuGram features ported to Telegram for Android 13.4.6.
 * Based on AyuGram4A (c) Radolyn, 2023. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

import org.telegram.messenger.LocaleController;

/** Own texts in English and Russian: the app keeps only cloud translations, so values-ru would not reach the APK. */
public final class AyuStrings {

    public static final String[] CAMERA = {"Camera", "Камера"};
    public static final String[] SETTINGS_TITLE = {"LuxGram settings", "Настройки LuxGram"};
    public static final String[] SETTINGS_INFO = {"Ghost, spy, appearance, chats, camera", "Призрак, шпион, внешний вид, чаты, камера"};
    public static final String[] GHOST_HEADER = {"Ghost mode", "Режим призрака"};
    public static final String[] GHOST_ALL = {"Ghost mode", "Режим призрака"};
    public static final String[] GHOST_READ = {"Don't send read receipts", "Не отправлять прочтение"};
    public static final String[] GHOST_ONLINE = {"Don't show me online", "Не показывать, что я в сети"};
    public static final String[] GHOST_TYPING = {"Don't show typing and uploads", "Не показывать, что я печатаю"};
    public static final String[] GHOST_STORIES = {"Don't send story views", "Не отправлять просмотр историй"};
    public static final String[] GHOST_READ_AFTER_SEND = {"Read the chat when I reply", "Отмечать прочитанным после ответа"};
    public static final String[] GHOST_ON = {"Ghost mode is on", "Режим призрака включён"};
    public static final String[] GHOST_ON_INFO = {
        "Nobody sees that you are online, reading, typing or watching stories.",
        "Никто не видит, что ты в сети, читаешь, печатаешь или смотришь истории."};
    public static final String[] GHOST_OFF = {"Ghost mode is off", "Режим призрака выключен"};
    public static final String[] GHOST_OFF_INFO = {"Everything works as usual again.", "Всё снова работает как обычно."};
    public static final String[] COPY_LOADING = {"Forwarding is forbidden here, so LuxGram downloads the media and sends a copy.", "Здесь пересылка запрещена, поэтому LuxGram скачает медиа и отправит копию."};
    public static final String[] COPY_FAILED = {"Some media could not be downloaded and was not sent.", "Часть медиа не удалось скачать, она не отправлена."};
    public static final String[] FORWARDED_FROM = {"Forwarded from", "Переслано от"};
    public static final String[] STYLE_INFO = {"Ten ready looks in one tap", "Десять готовых оформлений в один тап"};
    public static final String[] GHOST_INFO = {
        "In ghost mode you can still mark messages as read by hand: hold a message and choose “Mark as read up to here”.",
        "В режиме призрака чат можно отметить прочитанным вручную: удерживайте сообщение и выберите «Прочитать до этого места»."};
    public static final String[] HISTORY_HEADER = {"Message history", "История сообщений"};
    public static final String[] SAVE_DELETED = {"Keep deleted messages", "Сохранять удалённые сообщения"};
    public static final String[] SAVE_EDITS = {"Keep edit history", "Сохранять историю изменений"};
    public static final String[] CLEAR_EDITS = {"Clear edit history", "Очистить историю изменений"};
    public static final String[] CLEARED = {"Edit history cleared", "История изменений очищена"};
    public static final String[] HISTORY_INFO = {
        "Only messages this phone has already received are kept. Clearing the local database in storage settings also removes deleted messages.",
        "Сохраняются только сообщения, которые телефон уже получил. Очистка локальной базы в настройках хранилища сотрёт и удалённые сообщения."};
    public static final String[] ADS_HEADER = {"Ads and filters", "Реклама и фильтры"};
    public static final String[] DISABLE_ADS = {"Hide sponsored messages", "Скрывать рекламные сообщения"};
    public static final String[] FILTERS = {"Message filters", "Фильтры сообщений"};
    public static final String[] FILTERS_IN_CHATS = {"Filter groups and private chats too", "Фильтровать также группы и личные чаты"};
    public static final String[] FILTERS_CASE = {"Ignore letter case", "Не учитывать регистр букв"};
    public static final String[] FILTERS_EDIT = {"Filter list", "Список фильтров"};
    public static final String[] FILTERS_HINT = {"One regular expression per line", "По одному регулярному выражению в строке"};
    public static final String[] FILTERS_BAD = {"This line is not a valid expression: ", "Ошибка в выражении: "};
    public static final String[] FILTERS_INFO = {
        "Messages that match a filter are hidden in channels. Your own messages are never hidden.",
        "Сообщения, подходящие под фильтр, скрываются в каналах. Ваши собственные сообщения не скрываются."};
    public static final String[] ICON_VIOLET = {"Violet", "Фиолетовый"};
    public static final String[] ICON_PLANE = {"Paper plane", "Самолётик"};
    public static final String[] ICON_SPY = {"Spy", "Шпион"};
    public static final String[] ICON_BANDIT = {"Bandit", "Бандит"};
    public static final String[] ICON_SIGN = {"Sign", "Знак"};
    public static final String[] ICON_NIGHT = {"Night", "Ночь"};
    public static final String[] ICON_BACKGROUND = {"Background", "Фон"};
    public static final String[] ICON_BLUE = {"Blue", "Синий"};
    public static final String[] ICON_GREEN = {"Green", "Зелёный"};
    public static final String[] ICON_PINK = {"Pink", "Розовый"};
    public static final String[] ICON_ORANGE = {"Orange", "Оранжевый"};
    public static final String[] ICON_RED = {"Red", "Красный"};
    public static final String[] ICON_BLACK = {"Black", "Чёрный"};
    public static final String[] ICON_WHITE = {"White", "Белый"};
    public static final String[] DELETED = {"deleted", "удалено"};
    public static final String[] BURNT = {"burned", "сожжено"};
    public static final String[] TABS_SET_UP = {"Set up tabs", "Настроить вкладки"};
    public static final String[] TAB_STAYS = {"At least two tabs have to stay, and Chats are one of them", "Хотя бы две вкладки должны остаться, и одна из них «Чаты»"};
    public static final String[] LUX_SETTINGS = {"LuxGram settings", "Настройки LuxGram"};
    public static final String[] MENU_BURN = {"Burn", "Сжечь"};
    public static final String[] BURNT_DONE = {"Burned: the sender sees that you opened it. It stays with you.", "Сожжено: отправитель видит, что ты открыл(а). У тебя всё осталось."};
    public static final String[] ONCE_LOADING = {"Downloading it first, so that it stays with you", "Сначала скачиваю, чтобы осталось у тебя"};
    public static final String[] ONCE_NOT_SAVED = {"It could not be saved to the gallery", "Не получилось сохранить в галерею"};
    public static final String[] MEDIA = {"media", "медиа"};
    public static final String[] MENU_HISTORY = {"Edit history", "История изменений"};
    public static final String[] MENU_READ_UNTIL = {"Mark as read up to here", "Прочитать до этого места"};
    public static final String[] MENU_REMOVE = {"Remove from this phone", "Убрать с этого телефона"};

    public static final String[] SEND_HEADER = {"Photos and videos", "Фото и видео"};
    public static final String[] SEND_ORIGINAL = {"Always send in OS quality", "Всегда отправлять в качестве OS"};
    public static final String[] SEND_ORIGINAL_INFO = {
        "The original goes without any compression. A photo then arrives as a file, because Telegram always recompresses pictures sent the usual way. HD or SD can be chosen for a photo with the button in the viewer: the next photos then go the same way.",
        "Уходит исходный файл без сжатия. Фото при этом приходит файлом: обычные фотографии сервер Telegram всегда пережимает. Для фото можно выбрать HD или SD кнопкой при просмотре: следующие фото пойдут так же."};
    public static final String[] CLEAN_FAILED = {
        "The date and the place could not be removed from this file, so it was not sent.",
        "Не получилось убрать из файла дату и место съёмки, поэтому он не отправлен."};
    public static final String[] ORIGINAL_PHOTO_HINT = {"The original photo will be sent as a file.", "Отправится исходное фото без сжатия, файлом."};
    public static final String[] ORIGINAL_VIDEO = {"OS (original)", "OS (исходное)"};

    public static final String[] EXTRA_TITLE = {"More settings", "Дополнительные настройки"};
    public static final String[] EXTRA_INFO = {"Profile, chats, stickers, menu", "Профиль, чаты, стикеры, меню"};
    public static final String[] EXTRA_PROFILE = {"Profile", "Профиль"};
    public static final String[] EXTRA_PROFILE_INFO = {
        "The number is hidden only on this phone, so that nobody sees it on your screen. Who can see it in Telegram is set in Privacy.",
        "Номер скрывается только на экране этого телефона. Кому он виден в самом Telegram, выбирается в разделе «Конфиденциальность»."};
    public static final String[] EXTRA_MAIN = {"Main screen", "Главный экран"};
    public static final String[] EXTRA_MAIN_INFO = {
        "With “All Chats” hidden, the archive is opened from the ⋮ menu.",
        "Если скрыть «Все чаты», архив открывается через меню ⋮."};
    public static final String[] EXTRA_CHATS = {"Chats", "Чаты"};
    public static final String[] EXTRA_DOUBLE_TAP = {"Double tap", "Двойное нажатие"};
    public static final String[] DOUBLE_TAP_REACTION = {"Reaction", "Реакция"};
    public static final String[] DOUBLE_TAP_NONE = {"Nothing", "Ничего"};
    public static final String[] DOUBLE_TAP_REPLY = {"Reply", "Ответить"};
    public static final String[] DOUBLE_TAP_COPY = {"Copy text", "Копировать текст"};
    public static final String[] DOUBLE_TAP_EDIT = {"Edit mine, reply to others", "Своё изменить, на чужое ответить"};
    public static final String[] EXTRA_STICKERS = {"Sticker size", "Размер стикеров"};
    public static final String[] EXTRA_MENU = {"Message menu", "Меню сообщения"};
    public static final String[] EXTRA_MENU_INFO = {
        "The details show the real resolution, frame rate and bitrate of a video or video message.",
        "В подробностях видны настоящие разрешение, частота кадров и битрейт видео и кружочков."};
    public static final String[] EXTRA_DEVICE = {"Camera, calls, font", "Камера, звонки, шрифт"};
    public static final String[] EXTRA_FONT_INFO = {"The font changes after the app is restarted.", "Шрифт меняется после перезапуска приложения."};
    public static final String[] MENU_COPY_PHOTO = {"Copy photo", "Копировать фото"};
    public static final String[] MENU_DETAILS = {"Details", "Подробности"};
    public static final String[] PHOTO_COPIED = {"Photo copied", "Фото скопировано"};
    public static final String[] PHOTO_NOT_COPIED = {"The photo is not downloaded yet", "Фото ещё не загружено"};
    public static final String[] DETAIL_CHAT = {"Chat", "Чат"};
    public static final String[] DETAIL_SENDER = {"From", "От"};
    public static final String[] DETAIL_SENT = {"Sent", "Отправлено"};
    public static final String[] DETAIL_EDITED = {"Edited", "Изменено"};
    public static final String[] DETAIL_ORIGINAL = {"Original from", "Оригинал от"};
    public static final String[] DETAIL_FILE = {"File", "Файл"};
    public static final String[] DETAIL_TYPE = {"Type", "Тип"};
    public static final String[] DETAIL_SIZE = {"Size", "Размер"};
    public static final String[] DETAIL_RESOLUTION = {"Resolution", "Разрешение"};
    public static final String[] DETAIL_CODEC = {"Codec", "Кодек"};
    public static final String[] DETAIL_FRAMES = {"Frames per second", "Кадров в секунду"};
    public static final String[] DETAIL_BITRATE = {"Bitrate", "Битрейт"};
    public static final String[] MEGABITS = {"Mbps", "Мбит/с"};
    public static final String[] CALL_QUESTION = {"Call %s?", "Позвонить %s?"};

    public static final String[] ROUND_ULTRA = {"Ultra", "Сверхвысокое"};
    public static final String[] ROUND_SOURCE = {"Original", "Исходный"};
    public static final String[] ROUND_LIMIT = {
        "Telegram keeps a video message round only up to 640p, whatever the app. LuxGram records in the chosen quality and makes the picture smaller just before sending, with the highest bitrate Telegram takes. To send the recording untouched, turn on \"Send as a square video\".",
        "Telegram оставляет видеосообщение круглым, только если оно не больше 640p, в любом приложении. LuxGram снимает в выбранном качестве и уменьшает картинку прямо перед отправкой, с самым высоким битрейтом, какой принимает Telegram. Чтобы запись ушла нетронутой, включи «Отправлять кружочки в квадратном виде»."};
    public static final String[] ROUND_SQUARE = {"Send as a square video", "Отправлять кружочки в квадратном виде"};
    public static final String[] ROUND_SQUARE_INFO = {
        "A recording is sent as an ordinary square video, exactly as recorded: no compression and no 12 MB limit. The picture is not cut by the circle and has no logo.",
        "Запись уходит обычным квадратным видео точно как снята: без сжатия и без предела в 12 МБ. Картинка не обрезается по кругу, логотипа Telegram на ней нет."};
    public static final String[] ROUND_PROBE = {"Check what Telegram accepts", "Проверить, что принимает Telegram"};
    public static final String[] ROUND_PROBE_INFO = {
        "%1$d test clips, about %2$s, will be uploaded to the Telegram server from your account. Nothing is sent to any chat. It takes a couple of minutes, keep LuxGram open. The best accepted quality will be used for your video messages.",
        "С твоего аккаунта на сервер Telegram загрузятся пробные ролики: %1$d шт., около %2$s. В чаты ничего не отправится. Это займёт пару минут, не закрывай LuxGram. Лучшее принятое качество сразу применится к твоим кружочкам."};
    public static final String[] ROUND_REFUSED = {
        "It came out square. The next one will be %dp.",
        "Вышел квадрат. Следующий кружочек уменьшу до %dp."};
    public static final String[] ROUND_SIZE = {"10 seconds take about %s.", "10 секунд записи займут около %s."};
    public static final String[] ROUND_STABILIZATION = {"Stabilization", "Стабилизация"};
    public static final String[] ROUND_STABILIZATION_INFO = {
        "Stabilization: the rear camera uses the one built into the phone. Phones give other apps none for the front camera, so there LuxGram steadies the picture by the gyroscope and crops the edges by 10%.",
        "Стабилизация: на основной камере работает встроенная в телефон. Для фронтальной телефон её приложениям не даёт, поэтому LuxGram выравнивает картинку сам по гироскопу и обрезает края на 10 %."};
    public static final String[] ROUND_4K = {
        "4K is recorded at 30 FPS: phones do not give other apps 4K at 60 FPS.",
        "4K записывается при 30 кадрах: телефон не отдаёт сторонним приложениям 4K при 60 кадрах."};

    public static final String[] SEEN_NOW = {"last seen just now", "был(а) только что"};
    public static final String[] SEEN_MINUTES = {"last seen %d min ago", "был(а) %d мин назад"};
    public static final String[] SEEN_HOURS = {"last seen %d h ago", "был(а) %d ч назад"};
    public static final String[] STORIES_ASK_TITLE = {"Watch unnoticed?", "Посмотреть незаметно?"};
    public static final String[] STORIES_ASK_TEXT = {
        "Otherwise the author will see that you have watched the story. “Unnoticed” stays on until you turn it off in ghost mode.",
        "Иначе автор увидит, что ты посмотрел историю. «Незаметно» останется включённым, пока не выключишь его в режиме призрака."};
    public static final String[] STORIES_ASK_HIDDEN = {"Unnoticed", "Незаметно"};
    public static final String[] STORIES_ASK_USUAL = {"As usual", "Обычно"};

    private AyuStrings() {}

    public static String get(String[] text) {
        final LocaleController.LocaleInfo info = LocaleController.getInstance().getCurrentLocaleInfo();
        final String lang = info == null ? null : info.getLangCode();
        return text[lang != null && lang.startsWith("ru") ? 1 : 0];
    }
}
