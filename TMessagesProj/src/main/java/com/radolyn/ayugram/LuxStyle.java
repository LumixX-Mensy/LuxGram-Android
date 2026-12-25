/*
 * LuxGram. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.util.SparseIntArray;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;

import java.util.Set;

/**
 * "Change style": ten looks, one tap each. Five are the themes of Telegram as they are; the other five stand on one of them
 * and bring their own accent, bubbles, a tone for everything that is grey and a scene behind every screen, see {@link LuxScene}.
 */
public final class LuxStyle {

    private static final String CURRENT = "luxStyle", ACCENT = "luxAccent_", ADDED_SNOW = "luxStyleSnow";

    public static final class Style {
        private final String en, ru;
        /** key of the theme below */
        final String base;
        /** the picture in the list: chat background, two colours of my bubble, their bubble */
        final int[] background;
        final int out1, out2, in;

        /** 0: the theme stays as it is */
        int accent;
        /** the tone of greys: hue, how strong it is on dark colours and on light ones */
        float hue, dark, light;
        /** the picture behind the screens, one of LuxScene; the plain colour of a page, a see-through card and the light on its edge */
        int scene, page, card, edge;
        /** how much lighter grey text gets: a picture behind it takes contrast away */
        float lift;

        Style(String en, String ru, String base, int out1, int out2, int in, int... background) {
            this.en = en;
            this.ru = ru;
            this.base = base;
            this.out1 = out1;
            this.out2 = out2;
            this.in = in;
            this.background = background;
        }

        Style own(int accent, float hue, float dark, float light) {
            this.accent = accent;
            this.hue = hue;
            this.dark = dark;
            this.light = light;
            return this;
        }

        Style scene(int scene, int page, int card, int edge, float lift) {
            this.scene = scene;
            this.page = page;
            this.card = card;
            this.edge = edge;
            this.lift = lift;
            return this;
        }

        /** the colour of a card in the theme, for {@link #light}; 0: it comes from the page and the card */
        int plain;

        /** What a card looks like where it can't be see-through. */
        int solid() {
            return plain != 0 ? plain : ColorUtils.compositeColors(card, page);
        }

        public String name() {
            return AyuStrings.get(new String[]{en, ru});
        }
    }

    public static final Style[] STYLES = {
        new Style("Classic", "Классика", "Blue", 0xFFE3FEE0, 0xFFE3FEE0, 0xFFFFFFFF, 0xFFDBDDBB, 0xFF6BA587, 0xFFD5D88D, 0xFF88B884),
        new Style("Bright day", "Светлый день", "Day", 0xFF5CA0F0, 0xFF4C91DF, 0xFFEBEEF4, 0xFFFFFFFF, 0xFFFFFFFF),
        new Style("Night", "Ночь", "Night", 0xFF258DE5, 0xFF8146D7, 0xFF2A2D31, 0xFF0D0E17, 0xFF181C28),
        new Style("Dark blue", "Тёмно-синий", "Dark Blue", 0xFF3E6FA8, 0xFF3E6FA8, 0xFF223040, 0xFF0E141A, 0xFF172431),
        new Style("Arctic", "Арктика", "Arctic Blue", 0xFF6CA1EB, 0xFF6CA1EB, 0xFFFFFFFF, 0xFFE0E7ED, 0xFFBED7F3),

        new Style("Hacker", "Хакер", "Night", 0xFF0A5A1E, 0xFF0F8A32, 0xFF0C1F10, 0xFF010401, 0xFF052410, 0xFF000000, 0xFF04160A)
                .own(0xFF22E05A, 132, 0.62f, 0.42f).scene(LuxScene.MATRIX, 0xFF030A05, 0xC4051108, 0x6622E05A, 0.10f),
        new Style("Snowfall", "Снежок", "Night", 0xFF3E86D8, 0xFF5CB8F2, 0xFF1D3A5A, 0xFF0A1B33, 0xFF143458, 0xFF2A5E8E, 0xFF5B93C2)
                .own(0xFF6CC2FF, 212, 0.52f, 0.06f).scene(LuxScene.WINTER, 0xFF15304F, 0x940E2745, 0x73CFE8FF, 0.35f),
        new Style("Sunset", "Закат", "Day", 0xFFFF8A3D, 0xFFEE3F78, 0xFFFFF6EE, 0xFFFFD3A6, 0xFFFFA98C, 0xFFFFE7BF, 0xFFF58FA6)
                .own(0xFFE8551C, 24, 0.50f, 0.065f).scene(LuxScene.SUNSET, 0xFFFFDDC4, 0xC7FFF8F1, 0xF2FFFFFF, 0),
        new Style("GTA 6", "GTA 6", "Night", 0xFFFF3D8F, 0xFFFF8A45, 0xFF35124F, 0xFF180A3A, 0xFF6B1F78, 0xFFB02A86, 0xFFFF5E78)
                .own(0xFFFF7ABB, 284, 0.58f, 0.10f).scene(LuxScene.VICE, 0xFF2A0F45, 0xA61A0833, 0x80FF9ACB, 0.40f),
        new Style("Liquid glass", "Жидкое стекло", "Night", 0xFF2FA4FF, 0xFF0A74FF, 0xFF4A4470, 0xFF0B2A6B, 0xFF5B1F63, 0xFF33217A, 0xFF2A1748)
                .own(0xFF7CC4FF, 248, 0.34f, 0.02f).scene(LuxScene.GLASS, 0xFF2C2557, 0x2EFFFFFF, 0x99FFFFFF, 0.62f),
    };

    private LuxStyle() {}

    private static SharedPreferences prefs() {
        return ApplicationLoader.applicationContext.getSharedPreferences("ayuconfig", Context.MODE_PRIVATE);
    }

    private static int ownAccent(String base) {
        return prefs().getInt(ACCENT + base, -1);
    }

    /** Only the "Blue" theme has the default accent under the number 99, in the others the first one is 0. */
    private static int firstAccent(Theme.ThemeInfo theme) {
        return theme.firstAccentIsDefault ? Theme.DEFALT_THEME_ACCENT_ID : 0;
    }

    /** The place of the style that is on the screen now, -1 when another theme was chosen since. */
    public static int current() {
        final int index = prefs().getInt(CURRENT, -1);
        final Theme.ThemeInfo theme = Theme.getActiveTheme();
        if (index < 0 || index >= STYLES.length || theme == null || !STYLES[index].base.equals(theme.name)) {
            return -1;
        }
        return theme.currentAccentId == (STYLES[index].accent == 0 ? firstAccent(theme) : ownAccent(theme.name)) ? index : -1;
    }

    /** @return false when the style could not be put on; what was on the screen stays then */
    public static boolean apply(BaseFragment fragment, int index) {
        if (index < 0 || index >= STYLES.length) {
            return false;
        }
        final Style style = STYLES[index];
        final Theme.ThemeInfo theme = Theme.getTheme(style.base);
        if (theme == null || theme.themeAccentsMap == null) {
            return false;
        }
        try {
            theme.setCurrentAccentId(firstAccent(theme));
            if (style.accent != 0) {
                Theme.ThemeAccent accent = theme.themeAccentsMap.get(ownAccent(style.base));
                if (accent != null) {
                    theme.setCurrentAccentId(accent.id);
                } else {
                    accent = theme.getAccent(true); // the new one becomes current
                    prefs().edit().putInt(ACCENT + style.base, accent.id).apply();
                }
                if (theme.overrideWallpaper != null) {
                    theme.setOverrideWallpaper(null); // the copy made for this accent, the picture of the user's own theme stays
                }
                paint(accent, style);
            }
            prefs().edit().putInt(CURRENT, index).apply();
            effects(style);

            Theme.saveThemeAccents(theme, true, false, false, false);
            Theme.turnOffAutoNight(fragment);
            Theme.applyTheme(theme);
            ApplicationLoader.applicationContext.getSharedPreferences("themeconfig", Context.MODE_PRIVATE).edit()
                    .putString(theme.isDark() ? "lastDarkTheme" : "lastDayTheme", theme.getKey()).apply();
            if (fragment.getParentLayout() != null) {
                fragment.getParentLayout().rebuildAllFragmentViews(true, true);
            }
            return true;
        } catch (Throwable e) {
            FileLog.e(e);
            return false;
        }
    }

    private static void paint(Theme.ThemeAccent accent, Style style) {
        accent.accentColor = style.accent;
        accent.accentColor2 = 0;
        accent.myMessagesAccentColor = style.out1;
        accent.myMessagesGradientAccentColor1 = style.out2;
        accent.myMessagesGradientAccentColor2 = 0;
        accent.myMessagesGradientAccentColor3 = 0;
        accent.myMessagesAnimated = false;
        accent.backgroundOverrideColor = style.background[0];
        accent.backgroundGradientOverrideColor1 = style.background[1];
        accent.backgroundGradientOverrideColor2 = style.background[2];
        accent.backgroundGradientOverrideColor3 = style.background[3];
        accent.backgroundRotation = 45;
        accent.patternSlug = "";
        accent.patternIntensity = 0;
        accent.patternMotion = false;
    }

    /** The liquid glass of Telegram comes with its style and leaves with it, unless it had been on before. */
    private static void effects(Style style) {
        final SharedPreferences prefs = prefs();
        if (prefs.getBoolean(ADDED_SNOW, false)) { // "Snowfall" used to turn on the snow over the chat list only
            if (ExtraOption.SNOW.on) ExtraOption.SNOW.toggle();
            prefs.edit().remove(ADDED_SNOW).apply();
        }

        LuxLiquid.sync(style.scene == LuxScene.GLASS);
    }

    /**
     * Called by the theme when its table of colours is ready: gives the tone of the style to everything grey, white and black.
     * @param excluded the colours that no accent touches: the chat background, statistics and so on
     */
    public static void tone(Theme.ThemeInfo theme, SparseIntArray colors, int[] defaults, SparseIntArray fallbacks, Set<Integer> excluded) {
        final int index = prefs().getInt(CURRENT, -1);
        final Style style = index < 0 || index >= STYLES.length ? null : STYLES[index];
        if (style == null || style.accent == 0 || !style.base.equals(theme.name) || theme.currentAccentId != ownAccent(theme.name)) {
            LuxScene.set(light(theme, colors, defaults));
            return;
        }
        final float[] hsv = new float[3];
        for (int key = 0; key < defaults.length; key++) {
            if (key == Theme.key_avatar_text || excluded.contains(key)) {
                continue;
            }
            final int at = colors.indexOfKey(key);
            if (at < 0) {
                final int fallback = fallbacks.get(key, -1);
                if (fallback >= 0 && colors.indexOfKey(fallback) >= 0) {
                    continue; // it takes the colour that has the tone already
                }
            }
            final int color = at >= 0 ? colors.valueAt(at) : defaults[key];
            final int toned = tone(style, color, theme.isDark(), hsv);
            if (toned != color) {
                colors.put(key, toned);
            }
        }
        colors.put(Theme.key_windowBackgroundGray, style.page);
        colors.put(Theme.key_windowBackgroundWhite, style.solid());
        colors.put(Theme.key_actionBarDefault, style.solid());
        // the bubbles of the other side: smoked glass in the glass style
        final int bubble = style.scene == LuxScene.GLASS ? 0xA62B2650 : style.in;
        colors.put(Theme.key_chat_inBubble, bubble);
        colors.put(Theme.key_chat_inBubbleSelected, ColorUtils.blendARGB(bubble, style.accent, 0.22f));
        LuxScene.set(style);
    }

    private static Style light;

    /**
     * Liquid glass over a dark theme that has no scene of its own: the colours stay, but soft lights lie behind the screens
     * and shine through the cards and the buttons a little. Black behind a glass is nothing but black.
     */
    private static Style light(Theme.ThemeInfo theme, SparseIntArray colors, int[] defaults) {
        if (!ExtraOption.LIQUID_GLASS.on || !theme.isDark()) {
            return null;
        }
        final int page = colors.get(Theme.key_windowBackgroundGray, defaults[Theme.key_windowBackgroundGray]) | 0xFF000000;
        final int plain = colors.get(Theme.key_windowBackgroundWhite, defaults[Theme.key_windowBackgroundWhite]) | 0xFF000000;
        final int hue = LuxLiquid.hue();
        final int accent = hue != 0 ? hue : colors.get(Theme.key_featuredStickers_addButton, defaults[Theme.key_featuredStickers_addButton]) | 0xFF000000;
        if (luma(plain) > 128) {
            return null;
        }
        colors.put(Theme.key_actionBarDefault, plain);
        if (light == null || light.page != page || light.plain != plain || light.accent != accent) { // the same one keeps its picture
            final Style style = new Style("", "", theme.name, 0, 0, 0, page)
                    .scene(LuxScene.LIGHT, page, ColorUtils.setAlphaComponent(ColorUtils.blendARGB(plain, 0xFFFFFFFF, 0.05f), 0x9C), 0x66FFFFFF, 0);
            style.plain = plain;
            style.accent = accent;
            light = style;
        }
        return light;
    }

    private static float luma(int color) {
        return 0.299f * Color.red(color) + 0.587f * Color.green(color) + 0.114f * Color.blue(color);
    }

    static int tone(Style style, int color, boolean onDark, float[] hsv) {
        final int r = Color.red(color), g = Color.green(color), b = Color.blue(color);
        final int max = Math.max(r, Math.max(g, b));
        if (Color.alpha(color) == 0 || max - Math.min(r, Math.min(g, b)) > 30) {
            return color; // a real colour
        }
        Color.colorToHSV(color, hsv);
        final float value = hsv[2], lightness = Math.max(0, Math.min(1, (value - 0.35f) / 0.45f));
        hsv[0] = style.hue;
        hsv[1] = style.dark + (style.light - style.dark) * lightness;
        final int toned = Color.HSVToColor(Color.alpha(color), hsv);
        // a tone takes light away: grey text on a dark background gets it back, or it could not be read
        final float keep = onDark ? Math.max(0, Math.min(1, Math.min((value - 0.2f) / 0.15f, (0.9f - value) / 0.25f))) : 0;
        final float before = luma(color), after = luma(toned);
        final int even = keep == 0 || after >= before ? toned : ColorUtils.setAlphaComponent(ColorUtils.blendARGB(toned, 0xFFFFFFFF, keep * (before - after) / (255f - after)), Color.alpha(color));
        // over a picture it has to be lighter still
        return keep == 0 || style.lift == 0 ? even : ColorUtils.setAlphaComponent(ColorUtils.blendARGB(even, 0xFFFFFFFF, keep * style.lift), Color.alpha(color));
    }
}
