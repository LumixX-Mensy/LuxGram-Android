/*
 * LuxGram. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;

import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.ItemOptions;

import java.util.function.IntConsumer;

/** Whose voice speaks in voice messages and video messages: the own one or one of five artificial ones, see jni/lux/lux_voice.h. */
public final class LuxVoices {

    private static final int[] ICONS = {
        R.drawable.lux_voice_own, R.drawable.lux_voice_child, R.drawable.lux_voice_girl,
        R.drawable.lux_voice_man, R.drawable.lux_voice_rough, R.drawable.lux_voice_demon
    };

    public static int[] icons() {
        return ICONS.clone();
    }

    /** The mask is the button itself, while nobody else speaks. */
    public static int buttonIcon(int voice) {
        return voice == 0 ? R.drawable.lux_voice : ICONS[voice];
    }

    public static String describe() {
        final int voice = LuxChoice.VOICE.value;
        return voice == 0 ? LuxChoice.VOICE.title() : LuxChoice.VOICE.title() + ": " + LuxChoice.VOICE.name(voice);
    }

    public static String tooLong() {
        return AyuStrings.get(new String[]{"The recording is longer than 5 minutes, its voice can't be changed any more.",
            "Запись длиннее 5 минут, голос у неё уже не сменить."});
    }

    public static String notNow() {
        return AyuStrings.get(new String[]{"The voice can't be changed right now.", "Сейчас голос не сменить."});
    }

    public static String startedAnew() {
        return AyuStrings.get(new String[]{"The recording began anew, with the other voice.", "Запись началась заново, уже с другим голосом."});
    }

    public static String anewTitle() {
        return AyuStrings.get(new String[]{"Start the video again?", "Начать кружок заново?"});
    }

    public static String anewText() {
        return AyuStrings.get(new String[]{"Its beginning is already recorded with the voice before. For the other voice the video has to begin again.",
            "Начало уже записано с прежним голосом. С другим голосом кружок придётся начать сначала."});
    }

    public static String anew() {
        return AyuStrings.get(new String[]{"Start again", "Начать заново"});
    }

    public static ItemOptions show(ViewGroup container, Theme.ResourcesProvider resources, View anchor, IntConsumer picked) {
        final ItemOptions options = ItemOptions.makeOptions(container, resources, anchor);
        for (int i = 0; i < ICONS.length; i++) {
            final int voice = i;
            options.addChecked(LuxChoice.VOICE.value == i, ICONS[i], LuxChoice.VOICE.name(i), () -> picked.accept(voice));
        }
        options.setGravity(Gravity.RIGHT).setDrawScrim(false).setDimAlpha(0).show();
        return options;
    }
}
