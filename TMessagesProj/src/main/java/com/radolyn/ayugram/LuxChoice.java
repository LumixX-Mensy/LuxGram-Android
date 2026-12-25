/*
 * LuxGram. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

import android.content.Context;
import android.content.SharedPreferences;

import org.telegram.messenger.ApplicationLoader;

/** Options with several answers. The first answer that is chosen by default keeps the official behaviour. */
public enum LuxChoice {

    SILENT("sendSilent", 0,
        new String[]{"Send without sound", "Отправлять сообщения без звука"},
        new String[]{"Never", "Никогда"}, new String[]{"In ghost mode", "В режиме призрака"}, new String[]{"Always", "Всегда"}),

    DELETED_MARK("deletedMark", 0,
        new String[]{"Mark of deleted messages", "Метка удалённых"},
        new String[]{"The word “deleted”", "Слово"}, new String[]{"Trash bin", "Корзина"}, new String[]{"Cross", "Крестик"}, new String[]{"None", "Без метки"}, new String[]{"Ghost", "Призрак"}),

    DELETED_COLOR("deletedColor", 0,
        new String[]{"Colour of the mark", "Цвет метки"},
        new String[]{"Like the time", "Как у времени"}, new String[]{"Red", "Красный"}, new String[]{"Orange", "Оранжевый"},
        new String[]{"Pink", "Розовый"}, new String[]{"Purple", "Фиолетовый"}, new String[]{"Blue", "Синий"}, new String[]{"Dark red", "Тёмно-красный"}, new String[]{"Indigo", "Индиго"}),

    SEEK("seekStep", 2,
        new String[]{"Videos skip by", "Шаг перемотки видео"},
        new String[]{"5 s", "5 сек."}, new String[]{"10 s", "10 сек."}, new String[]{"15 s", "15 сек."}, new String[]{"30 s", "30 сек."}, new String[]{"1 min", "1 мин."}),

    /** The order is the one of lux::Voice. */
    VOICE("voiceChanger", 0,
        new String[]{"Change my voice", "Подменить голос"},
        new String[]{"My own voice", "Свой голос"}, new String[]{"Child", "Ребёнок"}, new String[]{"Girl", "Девушка"},
        new String[]{"Man", "Мужчина"}, new String[]{"Rough man", "Грубый мужчина"}, new String[]{"Demon", "Демон"}),

    /** The order is the one of {@link LuxMotion}. */
    MOTION("motion", 0,
        new String[]{"Moving background", "Анимированный фон"},
        new String[]{"Off", "Выключен"}, new String[]{"Northern lights", "Северное сияние"}, new String[]{"Neon pulse", "Неоновый пульс"},
        new String[]{"Ocean", "Океан"}, new String[]{"Fireflies", "Светлячки"}, new String[]{"Stardust", "Звёздная пыль"},
        new String[]{"Sakura", "Сакура"}, new String[]{"Cyber grid", "Кибер-сетка"}),

    /** The colours are {@link LuxLiquid#HUES}. */
    GLASS_TINT("liquidTint", 0,
        new String[]{"Shade of the glass", "Оттенок стекла"},
        new String[]{"Clear", "Прозрачное"}, new String[]{"Green", "Зелёное"}, new String[]{"Blue", "Синее"}, new String[]{"Red", "Красное"},
        new String[]{"Purple", "Фиолетовое"}, new String[]{"Pink", "Розовое"}, new String[]{"Amber", "Янтарное"}, new String[]{"Turquoise", "Бирюзовое"}),

    /** The colours are {@link LuxSend#COLORS}. */
    SEND_COLOR("sendColor", 0,
        new String[]{"Colour of the send button", "Цвет кнопки отправки"},
        new String[]{"Blue", "Синий"}, new String[]{"Purple", "Фиолетовый"}, new String[]{"Turquoise", "Бирюзовый"}, new String[]{"Green", "Зелёный"},
        new String[]{"Red", "Красный"}, new String[]{"Pink", "Розовый"}, new String[]{"Orange", "Оранжевый"});

    private static final int[] SEEK_SECONDS = {5, 10, 15, 30, 60};

    private final String key;
    private final String[] title;
    private final String[][] names;
    public volatile int value;
    /** For what is on the screen all the time. */
    Runnable changed;

    LuxChoice(String key, int byDefault, String[] title, String[]... names) {
        this.key = key;
        this.title = title;
        this.names = names;
        final int stored = preferences().getInt(key, byDefault);
        this.value = stored >= 0 && stored < names.length ? stored : byDefault;
    }

    private static SharedPreferences preferences() {
        return ApplicationLoader.applicationContext.getSharedPreferences("ayuconfig", Context.MODE_PRIVATE);
    }

    static boolean has(String key) {
        for (LuxChoice choice : values()) {
            if (choice.key.equals(key)) return true;
        }
        return false;
    }

    public String title() {
        return AyuStrings.get(title);
    }

    public String[] names() {
        final String[] result = new String[names.length];
        for (int i = 0; i < names.length; i++) {
            result[i] = AyuStrings.get(names[i]);
        }
        return result;
    }

    public String name(int index) {
        return AyuStrings.get(names[index]);
    }

    public void set(int value) {
        this.value = value;
        preferences().edit().putInt(key, value).apply();
        if (changed != null) changed.run();
    }

    public static int seekMs() {
        return SEEK_SECONDS[SEEK.value] * 1000;
    }
}
