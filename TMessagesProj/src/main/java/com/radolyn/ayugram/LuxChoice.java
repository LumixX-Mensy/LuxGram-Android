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

    SEEK("seekStep", 1,
        new String[]{"Double tap on a video skips", "Перемотка видео двойным нажатием"},
        new String[]{"5 s", "5 сек."}, new String[]{"10 s", "10 сек."}, new String[]{"15 s", "15 сек."}, new String[]{"30 s", "30 сек."}),

    /** The order is the one of lux::Voice. */
    VOICE("voiceChanger", 0,
        new String[]{"Change my voice", "Подменить голос"},
        new String[]{"My own voice", "Свой голос"}, new String[]{"Child", "Ребёнок"}, new String[]{"Girl", "Девушка"},
        new String[]{"Man", "Мужчина"}, new String[]{"Rough man", "Грубый мужчина"}, new String[]{"Demon", "Демон"});

    private static final int[] SEEK_SECONDS = {5, 10, 15, 30};

    private final String key;
    private final String[] title;
    private final String[][] names;
    public volatile int value;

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
    }

    public static int seekMs() {
        return SEEK_SECONDS[SEEK.value] * 1000;
    }
}
