/*
 * LuxGram. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.LiteMode;
import org.telegram.ui.ActionBar.Theme;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

/**
 * Liquid glass over any style: the panels of Telegram get see-through, their edges shine and the mark of the bottom tabs
 * becomes a drop, see {@link LuxLens}. The style "Liquid glass" has all this without the switch.
 */
public final class LuxLiquid {

    static final String CLEAR = "liquidClear";
    private static final String ADDED_FLAGS = "luxStyleFlags";
    public static final int CLEAR_DEFAULT = 62;

    private static final class Store {
        static final SharedPreferences preferences =
                ApplicationLoader.applicationContext.getSharedPreferences("ayuconfig", Context.MODE_PRIVATE);
    }

    /** How clear the glass is, in percent. */
    private static volatile int clear = Store.preferences.getInt(CLEAR, CLEAR_DEFAULT);

    private LuxLiquid() {}

    public static boolean on() {
        return ExtraOption.LIQUID_GLASS.on || LuxScene.glass();
    }

    public static int clear() {
        return clear;
    }

    static void setClear(int value) {
        clear = value;
        Store.preferences.edit().putInt(CLEAR, value).apply();
    }

    /** The lens of Telegram's own glass comes with the switch or with the style and leaves with them, unless it had been on before. */
    static void sync(boolean style) {
        final int added = Store.preferences.getInt(ADDED_FLAGS, 0);
        if (style || ExtraOption.LIQUID_GLASS.on) {
            final int missing = (LiteMode.FLAG_LIQUID_GLASS | LiteMode.FLAG_CHAT_BLUR) & ~LiteMode.getValue(true);
            if (missing != 0) {
                LiteMode.toggleFlag(missing, true);
                Store.preferences.edit().putInt(ADDED_FLAGS, added | missing).apply();
            }
        } else if (added != 0) {
            LiteMode.toggleFlag(added, false);
            Store.preferences.edit().remove(ADDED_FLAGS).apply();
        }
    }

    /** The colour poured into a panel of blurred glass: much thinner than Telegram has it. */
    public static int tint(int color) {
        final int alpha = Color.alpha(color);
        if (!on() || alpha == 0 || alpha == 255) {
            return color;
        }
        final int most = 0xB0 + (0x20 - 0xB0) * clear / 100;
        return ColorUtils.setAlphaComponent(ColorUtils.blendARGB(color | 0xFF000000, 0xFFFFFFFF, 0.10f), Math.min(alpha, most));
    }

    /**
     * The bar above a chat and its round buttons lie on pictures and bubbles of any colour, so their glass is smoked:
     * darker and thicker than the other panels, but still see-through.
     * @param color what {@link #tint} gave
     */
    public static int smoke(int color) {
        final int alpha = Color.alpha(color);
        if (!on() || alpha == 0 || alpha == 255) {
            return color;
        }
        return ColorUtils.setAlphaComponent(ColorUtils.blendARGB(color | 0xFF000000, 0xFF000000, isDark(color | 0xFF000000) ? 0.45f : 0.12f), Math.min(0xE6, alpha + 0x36));
    }

    /** The rim of a glass panel. The grey line that light themes have below stays: white alone can't be seen on white. */
    public static int rim(int color, boolean top) {
        if (color == 0 || !on()) {
            return color;
        }
        return top ? 0x73FFFFFF : (color & 0xFFFFFF) == 0 ? color : 0x33FFFFFF;
    }

    // ---- cards and switches: they stay solid, because text lies on them, and get the light of a glass

    private static final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG), edge = new Paint(Paint.ANTI_ALIAS_FLAG), knob = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Path shape = new Path();
    private static final float[] corners = new float[8];
    private static final Matrix matrix = new Matrix();
    private static final RectF line = new RectF();
    private static Shader glowShader, darkEdge, lightEdge;
    private static int glowColor;

    static boolean isDark(int color) {
        return AndroidUtilities.computePerceivedBrightness(color) < 0.5f;
    }

    /**
     * Pours the light over a card that is already painted: a breath of the accent colour from the top and a shining rim.
     * @param topRadius 0 when the top of the card is not on the screen, the same for the bottom
     */
    public static void card(Canvas canvas, RectF rect, float topRadius, float bottomRadius, float alpha, int color) {
        if (!on() || rect.isEmpty() || alpha <= 0) {
            return;
        }
        final boolean dark = isDark(color);
        final int accent = ColorUtils.setAlphaComponent(Theme.getColor(Theme.key_featuredStickers_addButton), dark ? 0x26 : 0x17);
        if (topRadius > 0) {
            if (glowShader == null || glowColor != accent) {
                glowColor = accent;
                glowShader = new LinearGradient(0, 0, 0.35f, 1, new int[]{accent, Theme.multAlpha(accent, 0.38f), accent & 0xFFFFFF}, new float[]{0, 0.4f, 1}, Shader.TileMode.CLAMP);
                glow.setShader(glowShader);
            }
            matrix.setScale(rect.width(), dp(150));
            matrix.postTranslate(rect.left, rect.top);
            glowShader.setLocalMatrix(matrix);
            glow.setAlpha((int) (255 * alpha));
            round(rect, topRadius, bottomRadius);
            canvas.save();
            canvas.clipRect(rect.left, rect.top, rect.right, Math.min(rect.bottom, rect.top + dp(170)));
            canvas.drawPath(shape, glow);
            canvas.restore();
        }

        Shader shader = dark ? darkEdge : lightEdge;
        if (shader == null) {
            shader = new LinearGradient(0, 0, 0, 1, dark ? new int[]{0x66FFFFFF, 0x17FFFFFF, 0x30FFFFFF} : new int[]{0x0D000000, 0x12000000, 0x2E000000},
                    new float[]{0, 0.5f, 1}, Shader.TileMode.CLAMP);
            if (dark) darkEdge = shader; else lightEdge = shader;
        }
        final float width = dpf2(0.9f);
        matrix.setScale(1, Math.max(1, rect.height()));
        matrix.postTranslate(0, rect.top);
        shader.setLocalMatrix(matrix);
        edge.setStyle(Paint.Style.STROKE);
        edge.setStrokeWidth(width);
        edge.setShader(shader);
        edge.setAlpha((int) (255 * alpha));
        line.set(rect);
        line.inset(width / 2, width / 2);
        round(line, Math.max(0, topRadius - width / 2), Math.max(0, bottomRadius - width / 2));
        canvas.drawPath(shape, edge);
    }

    private static void round(RectF rect, float topRadius, float bottomRadius) {
        shape.rewind();
        corners[0] = corners[1] = corners[2] = corners[3] = topRadius;
        corners[4] = corners[5] = corners[6] = corners[7] = bottomRadius;
        shape.addRoundRect(rect, corners, Path.Direction.CW);
    }

    /** Half of the way of a switch's knob, and the size of the whole switch. */
    public static final float SWITCH_WIDTH = 36, SWITCH_HEIGHT = 18, SWITCH_KNOB = 21;

    /** The drop of a switch: a white pill that swells and lets the colour through on its way to the other side. */
    public static void knob(Canvas canvas, float x, float y, float progress) {
        final float way = 4 * Math.max(0, Math.min(1, progress)) * (1 - Math.max(0, Math.min(1, progress)));
        final float w = dpf2(SWITCH_KNOB + 3 * way) / 2, h = dpf2(SWITCH_HEIGHT - 4 + 3.5f * way) / 2;
        knob.setStyle(Paint.Style.FILL);
        knob.setColor(0x1F000000);
        line.set(x - w - dpf2(0.33f), y - h, x + w + dpf2(0.33f), y + h + dpf2(0.8f));
        canvas.drawRoundRect(line, line.height() / 2, line.height() / 2, knob);
        knob.setColor(ColorUtils.setAlphaComponent(0xFFFFFFFF, (int) (0xFF - 0x66 * way)));
        line.set(x - w, y - h, x + w, y + h);
        canvas.drawRoundRect(line, h, h, knob);
        if (way > 0.02f) {
            knob.setStyle(Paint.Style.STROKE);
            knob.setStrokeWidth(dpf2(1));
            knob.setColor(ColorUtils.setAlphaComponent(0xFFFFFFFF, (int) (0xFF * way)));
            line.inset(dpf2(0.5f), dpf2(0.5f));
            canvas.drawRoundRect(line, h, h, knob);
        }
    }

    /** What a popup menu is filled with where no style gives it a colour. */
    static int menu(int color, boolean blind) {
        // text lies on it, so it is never as clear as a panel
        return ColorUtils.setAlphaComponent(color, blind ? 0xF2 : Math.max(0x80, 0xD8 - clear));
    }
}
