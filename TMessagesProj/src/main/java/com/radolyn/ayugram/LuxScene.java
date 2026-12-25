/*
 * LuxGram. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.Theme;

import java.util.Random;

import static org.telegram.messenger.AndroidUtilities.dpf2;

/**
 * The picture behind every screen of a style, and the see-through cards on it. The picture is painted once into a small
 * bitmap and stays still, so it costs no more than a plain background.
 */
public final class LuxScene {

    public static final int GLASS = 1, WINTER = 2, SUNSET = 3, VICE = 4, MATRIX = 5, LIGHT = 6;

    /** The style on the screen when it has a scene; kept by {@link LuxStyle#tone}. */
    private static volatile LuxStyle.Style active;
    private static boolean wasOn;

    private static Bitmap picture;
    private static LuxStyle.Style pictureOf;

    private static final Paint bitmapPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private static final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), edge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Rect from = new Rect();
    private static final RectF to = new RectF(), line = new RectF();
    private static final Path path = new Path();
    private static final float[] corners = new float[8];
    private static final Matrix edgeMatrix = new Matrix();
    private static Shader edgeShader;
    private static int edgeColor;

    private LuxScene() {}

    static void set(LuxStyle.Style style) {
        active = style != null && style.scene != 0 ? style : null;
        wasOn |= active != null;
    }

    public static boolean on() {
        return active != null;
    }

    public static boolean glass() {
        final LuxStyle.Style style = active;
        return style != null && style.scene == GLASS;
    }

    public static boolean snows() {
        final LuxStyle.Style style = active;
        return style != null && style.scene == WINTER;
    }

    /** It is the colour of a page or of a card, the ones that let the scene through. */
    public static boolean isGround(int color) {
        final LuxStyle.Style style = active;
        return style != null && ((color & 0xFFFFFF) == (style.page & 0xFFFFFF) || (color & 0xFFFFFF) == (style.solid() & 0xFFFFFF));
    }

    // ---- behind the screens

    /** The picture of the scene for the whole display. */
    public static synchronized Bitmap picture() {
        final LuxStyle.Style style = active;
        if (style == null) {
            return null;
        }
        if (picture == null || pictureOf != style) {
            final int x = Math.min(AndroidUtilities.displaySize.x, AndroidUtilities.displaySize.y), y = Math.max(AndroidUtilities.displaySize.x, AndroidUtilities.displaySize.y);
            final int w = Math.max(1, Math.min(620, x / 2)), h = Math.max(1, (int) (w * Math.max(1.9f, y / (float) Math.max(1, x))));
            try {
                final Bitmap bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                paint(new Canvas(bitmap), style, w, h);
                bitmap.setHasAlpha(false);
                picture = bitmap;
                pictureOf = style;
            } catch (Throwable e) {
                FileLog.e(e);
                return null;
            }
        }
        return picture;
    }

    /** The picture for the chats. The soft lights of the glass leave them the wallpaper that the user has chosen. */
    public static Bitmap wallpaper() {
        final LuxStyle.Style style = active;
        return style == null || style.scene == LIGHT ? null : picture();
    }

    /** The part of the scene that lies under this rectangle of the screen. */
    public static void draw(Canvas canvas, float left, float top, float right, float bottom) {
        final LuxStyle.Style style = active;
        final Bitmap bitmap = picture();
        if (style == null || bitmap == null) {
            return;
        }
        final float w = AndroidUtilities.displaySize.x, h = Math.max(AndroidUtilities.displaySize.y + AndroidUtilities.statusBarHeight + AndroidUtilities.navigationBarHeight, bottom);
        final float scale = Math.max(w / bitmap.getWidth(), h / bitmap.getHeight());
        final float dx = (w - bitmap.getWidth() * scale) / 2f, dy = h - bitmap.getHeight() * scale;
        canvas.save();
        canvas.clipRect(left, top, right, bottom);
        from.set(0, 0, bitmap.getWidth(), bitmap.getHeight());
        to.set(dx, dy, dx + bitmap.getWidth() * scale, dy + bitmap.getHeight() * scale);
        canvas.drawBitmap(bitmap, from, to, bitmapPaint);
        canvas.restore();
    }

    /** For a screen that paints its own plain background, as the profile does: the light lies on it. */
    public static void over(Canvas canvas, int color, float right, float bottom, float alpha) {
        if (alpha <= 0 || !isGround(color)) {
            return;
        }
        bitmapPaint.setAlpha((int) (255 * Math.min(1, alpha)));
        draw(canvas, 0, 0, right, bottom);
        bitmapPaint.setAlpha(255);
    }

    /** Paints what is behind the screens of a layout and takes away the plain backgrounds that would hide it. */
    public static void behind(Canvas canvas, ViewGroup container, boolean floating) {
        final LuxStyle.Style style = active;
        if (style == null) {
            if (wasOn && !floating) { // a screen that was made for a scene may have no background of its own
                canvas.drawColor(Theme.getColor(Theme.key_windowBackgroundGray));
            }
            return;
        }
        if (floating) {
            return; // a chat held open in the air keeps its plain background
        }
        for (int i = 0; i < container.getChildCount(); i++) {
            final View child = container.getChildAt(i);
            if (child instanceof ActionBar) {
                final Drawable background = child.getBackground();
                if (background instanceof ColorDrawable) background.setAlpha(0);
            } else {
                open(child);
            }
        }
        draw(canvas, 0, 0, container.getWidth(), container.getHeight());
    }

    /** Takes the plain background from a screen, if it has one. */
    public static void open(View view) {
        final Drawable background = view == null || active == null ? null : view.getBackground();
        if (background instanceof ColorDrawable && Color.alpha(((ColorDrawable) background).getColor()) != 0 && isGround(((ColorDrawable) background).getColor())) {
            background.setAlpha(0);
        }
    }

    // ---- cards

    public static void card(Canvas canvas, RectF rect, float topRadius, float bottomRadius, float alpha) {
        final LuxStyle.Style style = active;
        if (style == null || rect.isEmpty()) {
            return;
        }
        fill.setColor(Theme.multAlpha(style.card, alpha));
        shape(rect, topRadius, bottomRadius);
        canvas.drawPath(path, fill);

        final float width = dpf2(0.9f);
        line.set(rect);
        line.inset(width / 2, width / 2);
        shape(line, Math.max(0, topRadius - width / 2), Math.max(0, bottomRadius - width / 2));
        edgePaint(style.edge, line, alpha, width);
        canvas.drawPath(path, edge);
    }

    /** The light that runs along the edge of a glass: bright above, gone in the middle, weak below. */
    private static void edgePaint(int color, RectF rect, float alpha, float width) {
        if (edgeShader == null || edgeColor != color) {
            edgeColor = color;
            edgeShader = new LinearGradient(0, 0, 0, 1, new int[]{edgeColor, Theme.multAlpha(edgeColor, 0.28f), Theme.multAlpha(edgeColor, 0.55f)}, new float[]{0, 0.45f, 1}, Shader.TileMode.CLAMP);
        }
        edgeMatrix.setScale(1, Math.max(1, rect.height()));
        edgeMatrix.postTranslate(0, rect.top);
        edgeShader.setLocalMatrix(edgeMatrix);
        edge.setStyle(Paint.Style.STROKE);
        edge.setStrokeWidth(width);
        edge.setShader(edgeShader);
        edge.setAlpha((int) (255 * alpha));
    }

    private static void shape(RectF rect, float topRadius, float bottomRadius) {
        path.rewind();
        corners[0] = corners[1] = corners[2] = corners[3] = topRadius;
        corners[4] = corners[5] = corners[6] = corners[7] = bottomRadius;
        path.addRoundRect(rect, corners, Path.Direction.CW);
    }

    /** The colour of a popup menu: the one of the style, unless the menu was made for white text and the style is light. */
    static int menuGround(int given) {
        final LuxStyle.Style style = active;
        final int usual = (style == null ? Theme.getColor(Theme.key_actionBarDefaultSubmenuBackground) : style.solid()) | 0xFF000000;
        return Color.alpha(given) > 0x80 && LuxLiquid.isDark(given | 0xFF000000) && !LuxLiquid.isDark(usual) ? given | 0xFF000000 : usual;
    }

    /** What is poured over the blurred picture behind a popup menu, and its edge. */
    static void menu(Canvas canvas, RectF rect, float radius, float alpha, boolean blind, int ground) {
        final LuxStyle.Style style = active;
        if (style == null && !LuxLiquid.on()) {
            return;
        }
        fill.setColor(Theme.multAlpha(style == null ? LuxLiquid.menu(ground, blind)
                : LuxLiquid.shade(ColorUtils.setAlphaComponent(ground, blind ? 0xF2 : LuxLiquid.on() ? 0x80 : 0xC4)), alpha));
        canvas.drawRoundRect(rect, radius, radius, fill);
        final float width = dpf2(0.9f);
        line.set(rect);
        line.inset(width / 2, width / 2);
        edgePaint(LuxLiquid.light(style == null ? 0x99FFFFFF : style.edge), line, alpha, width);
        canvas.drawRoundRect(line, radius - width / 2, radius - width / 2, edge);
    }

    /** The colour poured into a panel of blurred glass: much thinner in the glass style than Telegram has it. */
    public static int tint(int color) {
        return LuxLiquid.tint(color);
    }

    /** The rim of a glass panel. */
    public static int rim(int color, boolean top) {
        return LuxLiquid.rim(color, top);
    }

    /** A plain fade under a header or over the tabs: only a breath of it, or it would lie on the scene as a stripe. */
    public static float fade(int color) {
        return isGround(color) ? 0.42f : 1f;
    }

    // ---- the pictures

    /** Draws the scene of a style into w by h: the same code makes the big picture and the small ones in the list of styles. */
    static void paint(Canvas canvas, LuxStyle.Style style, float w, float h) {
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        final Random random = new Random(7);
        switch (style.scene) {
            case GLASS: glass(canvas, paint, w, h); break;
            case WINTER: winter(canvas, paint, random, w, h); break;
            case SUNSET: sunset(canvas, paint, random, w, h); break;
            case VICE: vice(canvas, paint, random, w, h); break;
            case MATRIX: matrix(canvas, paint, random, w, h); break;
            case LIGHT: light(canvas, paint, style, w, h); break;
        }
    }

    private static void sky(Canvas canvas, Paint paint, float w, float bottom, int[] colors, float[] stops) {
        gradient(canvas, paint, 0, 0, w, bottom, colors, stops);
    }

    private static void gradient(Canvas canvas, Paint paint, float left, float top, float right, float bottom, int[] colors, float[] stops) {
        paint.setColor(0xFF000000); // the paint may be half transparent from the last thing
        paint.setShader(new LinearGradient(0, top, 0, bottom, colors, stops, Shader.TileMode.CLAMP));
        canvas.drawRect(left, top, right, bottom, paint);
        paint.setShader(null);
    }

    private static void glow(Canvas canvas, Paint paint, float x, float y, float radius, int color) {
        paint.setColor(0xFF000000);
        paint.setShader(new RadialGradient(x, y, radius, new int[]{color, Theme.multAlpha(color, 0.55f), color & 0xFFFFFF}, new float[]{0, 0.45f, 1}, Shader.TileMode.CLAMP));
        canvas.drawCircle(x, y, radius, paint);
        paint.setShader(null);
    }

    /** Big soft lights, as a wallpaper behind the control centre of an iPhone. */
    private static void glass(Canvas canvas, Paint paint, float w, float h) {
        final float r = Math.max(w, h * 0.42f);
        sky(canvas, paint, w, h, new int[]{0xFF0B2A6B, 0xFF33217A, 0xFF5B1F63, 0xFF2A1748}, null);
        glow(canvas, paint, w * 0.08f, h * 0.10f, r * 0.80f, 0xE02E86FF);
        glow(canvas, paint, w * 1.00f, h * 0.24f, r * 0.72f, 0xD9A24BFF);
        glow(canvas, paint, w * 0.00f, h * 0.50f, r * 0.68f, 0xCCFF4F87);
        glow(canvas, paint, w * 1.00f, h * 0.66f, r * 0.70f, 0xCCFF8B3A);
        glow(canvas, paint, w * 0.20f, h * 0.93f, r * 0.72f, 0xD914B8C4);
        canvas.drawColor(0x3D05060F);
    }

    /** The colour of the page with a few weak lights in it, one of them in the accent of the theme. */
    private static void light(Canvas canvas, Paint paint, LuxStyle.Style style, float w, float h) {
        final float r = Math.max(w, h * 0.42f);
        canvas.drawColor(style.page);
        glow(canvas, paint, w * 0.05f, h * 0.05f, r * 0.80f, ColorUtils.setAlphaComponent(style.accent, 0x6B));
        glow(canvas, paint, w * 1.02f, h * 0.27f, r * 0.72f, 0x528A5BFF);
        glow(canvas, paint, w * -0.02f, h * 0.52f, r * 0.70f, 0x4214B8C4);
        glow(canvas, paint, w * 1.00f, h * 0.76f, r * 0.76f, ColorUtils.setAlphaComponent(style.accent, 0x57));
        glow(canvas, paint, w * 0.12f, h * 0.99f, r * 0.66f, 0x47B04BFF);
    }

    private static void fir(Canvas canvas, Paint paint, float x, float ground, float height) {
        for (int i = 0; i < 4; i++) {
            final float top = ground - height + height * 0.19f * i, half = height * (0.10f + 0.055f * i), low = top + height * 0.36f;
            path.rewind();
            path.moveTo(x, top);
            path.quadTo(x + half * 0.45f, low - height * 0.10f, x + half, low);
            path.quadTo(x, low - height * 0.055f, x - half, low);
            path.quadTo(x - half * 0.45f, low - height * 0.10f, x, top);
            path.close();
            canvas.drawPath(path, paint);
        }
    }

    private static void hills(Canvas canvas, Paint paint, float w, float h, float base, float rise, float phase) {
        path.rewind();
        path.moveTo(0, h);
        for (int i = 0; i <= 24; i++) {
            final float x = w * i / 24f;
            path.lineTo(x, base - rise * (float) (0.5 + 0.35 * Math.sin(phase + i * 0.42) + 0.15 * Math.sin(phase * 2 + i * 0.95)));
        }
        path.lineTo(w, h);
        path.close();
        canvas.drawPath(path, paint);
    }

    /** A winter evening: the moon, a forest and snowdrifts below. */
    private static void winter(Canvas canvas, Paint paint, Random random, float w, float h) {
        final float unit = Math.min(w, h);
        sky(canvas, paint, w, h, new int[]{0xFF0A1B33, 0xFF143458, 0xFF2A5E8E, 0xFF5B93C2}, new float[]{0, 0.38f, 0.72f, 1});
        paint.setColor(0xFFFFFFFF);
        for (int i = 0; i < 70; i++) {
            paint.setAlpha(40 + random.nextInt(140));
            canvas.drawCircle(random.nextFloat() * w, random.nextFloat() * h * 0.6f, unit * (0.0012f + random.nextFloat() * 0.0022f), paint);
        }
        glow(canvas, paint, w * 0.80f, h * 0.15f, unit * 0.42f, 0x59BFE3FF);
        paint.setColor(0xFFEAF5FF);
        canvas.drawCircle(w * 0.80f, h * 0.15f, unit * 0.075f, paint);

        paint.setColor(0xFF1E4A74);
        hills(canvas, paint, w, h, h * 0.86f, h * 0.13f, 0.6f);
        paint.setColor(0xFF163B5F);
        for (int i = 0; i < 17; i++) fir(canvas, paint, w * (i + random.nextFloat() * 0.8f) / 17f, h * 0.90f, h * (0.07f + random.nextFloat() * 0.05f));
        paint.setColor(0xFF7FAFD6);
        hills(canvas, paint, w, h, h * 0.92f, h * 0.045f, 2.1f);
        paint.setColor(0xFF0E2A47);
        fir(canvas, paint, w * 0.10f, h * 0.965f, h * 0.20f);
        fir(canvas, paint, w * 0.27f, h * 0.975f, h * 0.13f);
        fir(canvas, paint, w * 0.93f, h * 0.970f, h * 0.17f);
        paint.setColor(0xFFCFE4F5);
        hills(canvas, paint, w, h, h * 0.985f, h * 0.04f, 4.0f);
    }

    /** The sun going down into the sea. */
    private static void sunset(Canvas canvas, Paint paint, Random random, float w, float h) {
        final float unit = Math.min(w, h), sea = h * 0.70f;
        sky(canvas, paint, w, sea, new int[]{0xFFFFE9CF, 0xFFFFD2A8, 0xFFFFAE8A, 0xFFFF8E7E}, new float[]{0, 0.40f, 0.78f, 1});
        glow(canvas, paint, w * 0.5f, sea - unit * 0.05f, unit * 0.75f, 0x99FFF0C0);
        paint.setColor(0xFFFFF4D2);
        canvas.drawCircle(w * 0.5f, sea - unit * 0.04f, unit * 0.17f, paint);
        for (int i = 0; i < 6; i++) { // long clouds
            final float x = w * (random.nextFloat() * 1.1f - 0.2f), y = sea * (0.30f + 0.11f * i), length = w * (0.35f + random.nextFloat() * 0.4f);
            paint.setColor(i % 2 == 0 ? 0x59FFFFFF : 0x40FF7F78);
            to.set(x, y, x + length, y + unit * 0.022f);
            canvas.drawRoundRect(to, unit * 0.02f, unit * 0.02f, paint);
            to.set(x + length * 0.2f, y - unit * 0.018f, x + length * 0.7f, y + unit * 0.01f);
            canvas.drawRoundRect(to, unit * 0.02f, unit * 0.02f, paint);
        }
        gradient(canvas, paint, 0, sea, w, h, new int[]{0xFFFFA184, 0xFFF58C8C, 0xFFE3809B}, null);
        for (int i = 0; i < 46; i++) { // the path of light on the water
            final float depth = random.nextFloat(), half = unit * (0.05f + 0.22f * depth) * random.nextFloat();
            final float x = w * 0.5f + (random.nextFloat() - 0.5f) * unit * (0.24f + 0.35f * depth), y = sea + (h - sea) * depth;
            paint.setColor(Theme.multAlpha(0xFFFFF0CF, 0.65f * (1 - depth * 0.7f)));
            to.set(x - half, y, x + half, y + unit * (0.004f + 0.006f * depth));
            canvas.drawRoundRect(to, unit * 0.005f, unit * 0.005f, paint);
        }
    }

    private static void palm(Canvas canvas, Paint paint, float x, float ground, float height, float lean) {
        final float topX = x + lean, topY = ground - height, thick = height * 0.024f;
        path.rewind();
        path.moveTo(x - thick * 1.5f, ground);
        path.quadTo(x - thick + lean * 0.15f, ground - height * 0.55f, topX - thick * 0.45f, topY);
        path.lineTo(topX + thick * 0.45f, topY);
        path.quadTo(x + thick + lean * 0.15f, ground - height * 0.55f, x + thick * 1.5f, ground);
        path.close();
        canvas.drawPath(path, paint);
        final float[][] leaves = {{-1.00f, 0.42f}, {-0.98f, 0.06f}, {-0.70f, -0.32f}, {-0.22f, -0.50f}, {0.28f, -0.48f}, {0.74f, -0.28f}, {1.00f, 0.10f}, {0.96f, 0.46f}, {-0.55f, 0.62f}, {0.52f, 0.64f}};
        final float size = height * 0.36f;
        for (float[] leaf : leaves) { // a leaf: a bent spine with teeth hanging from it
            final float endX = topX + leaf[0] * size, endY = topY + leaf[1] * size, midX = topX + leaf[0] * size * 0.52f, midY = topY + Math.min(leaf[1], 0) * size * 0.9f - size * 0.20f;
            path.rewind();
            path.moveTo(topX, topY);
            path.quadTo(midX, midY, endX, endY);
            for (int i = 10; i >= 1; i--) {
                final float t = i / 10f, u = 1 - t;
                final float sx = u * u * topX + 2 * u * t * midX + t * t * endX, sy = u * u * topY + 2 * u * t * midY + t * t * endY;
                path.lineTo(sx, sy);
                path.lineTo(sx - leaf[0] * size * 0.05f, sy + size * 0.20f * (float) Math.sin(Math.PI * Math.min(0.95f, t * 0.85f + 0.12f)));
            }
            path.close();
            canvas.drawPath(path, paint);
        }
    }

    /** An evening by the ocean in a southern city: palms, neon windows and a pink sun. */
    private static void vice(Canvas canvas, Paint paint, Random random, float w, float h) {
        final float unit = Math.min(w, h), sea = h * 0.70f;
        sky(canvas, paint, w, sea, new int[]{0xFF180A3A, 0xFF4A1678, 0xFFB02A86, 0xFFFF5E78, 0xFFFFA45C}, new float[]{0, 0.34f, 0.64f, 0.86f, 1});
        final float sunX = w * 0.52f, sunY = sea - unit * 0.20f, sun = unit * 0.27f;
        glow(canvas, paint, sunX, sunY, unit * 0.62f, 0x80FF7AA8);
        canvas.save();
        for (int i = 0; i < 5; i++) { // the slits get wider towards the water
            final float y = sunY + sun * (0.10f + 0.19f * i);
            canvas.clipOutRect(0f, y, w, y + sun * (0.030f + 0.018f * i));
        }
        paint.setShader(new LinearGradient(0, sunY - sun, 0, sunY + sun, 0xFFFFE27A, 0xFFFF4F93, Shader.TileMode.CLAMP));
        canvas.drawCircle(sunX, sunY, sun, paint);
        paint.setShader(null);
        canvas.restore();

        gradient(canvas, paint, 0, sea, w, h, new int[]{0xFFD4447F, 0xFF6B1F78, 0xFF1D0B3E}, null);
        for (int i = 0; i < 60; i++) {
            final float depth = random.nextFloat(), half = unit * 0.16f * random.nextFloat() * (0.4f + depth);
            final float x = sunX + (random.nextFloat() - 0.5f) * unit * (0.55f + 0.5f * depth), y = sea + (h - sea) * depth;
            paint.setColor(Theme.multAlpha(i % 4 == 0 ? 0xFF35E0D0 : 0xFFFFB07A, 0.60f * (1 - depth * 0.75f)));
            to.set(x - half, y, x + half, y + unit * (0.004f + 0.005f * depth));
            canvas.drawRoundRect(to, unit * 0.004f, unit * 0.004f, paint);
        }

        for (float x = -unit * 0.02f; x < w; ) { // the city along the water
            final float width = unit * (0.045f + random.nextFloat() * 0.055f), near = Math.abs(x + width / 2 - sunX) / (w * 0.5f);
            final float height = unit * (0.05f + 0.24f * near * (0.45f + 0.55f * random.nextFloat()));
            paint.setColor(0xFF2B0F4E);
            canvas.drawRect(x, sea - height, x + width, sea, paint);
            final float cell = unit * 0.012f;
            for (float wy = sea - height + cell; wy < sea - cell; wy += cell * 1.7f) {
                for (float wx = x + cell * 0.7f; wx < x + width - cell; wx += cell * 1.5f) {
                    if (random.nextFloat() < 0.36f) {
                        final int pick = random.nextInt(3);
                        paint.setColor(pick == 0 ? 0xCC35E0D0 : pick == 1 ? 0xCCFFD27A : 0xCCFF7AB8);
                        canvas.drawRect(wx, wy, wx + cell * 0.6f, wy + cell * 0.75f, paint);
                    }
                }
            }
            x += width + unit * 0.004f;
        }

        paint.setColor(0xFF10041F);
        palm(canvas, paint, w * 0.02f, h * 1.02f, h * 0.60f, w * 0.17f);
        palm(canvas, paint, w * 0.20f, h * 1.02f, h * 0.40f, w * 0.09f);
        palm(canvas, paint, w * 1.00f, h * 1.02f, h * 0.50f, -w * 0.12f);
    }

    /** Columns of green signs on black. */
    private static void matrix(Canvas canvas, Paint paint, Random random, float w, float h) {
        final String signs = "01001101ABCDEF<>/{}[]#$%&*+=:;アイウエオカキクケコサシスセソタチツテト";
        canvas.drawColor(0xFF010502);
        glow(canvas, paint, w * 0.5f, h * 0.35f, Math.max(w, h * 0.5f), 0x2622E05A);
        final float step = Math.max(6f, w / 27f), row = step * 1.22f;
        paint.setTypeface(Typeface.MONOSPACE);
        paint.setTextSize(step);
        paint.setTextAlign(Paint.Align.CENTER);
        for (float x = step / 2; x < w; x += step) {
            for (int drop = 0; drop < 3; drop++) {
                final int length = 7 + random.nextInt(20);
                final float head = random.nextFloat() * h * 1.25f;
                for (int i = 0; i < length; i++) {
                    final float y = head - i * row;
                    if (y < 0 || y > h + row) continue;
                    final float light = 1f - i / (float) length;
                    paint.setColor(i == 0 ? 0xE6D8FFE4 : ColorUtils.setAlphaComponent(0xFF22E05A, (int) (150 * light * light) + 10));
                    final int sign = random.nextInt(signs.length());
                    canvas.drawText(signs, sign, sign + 1, x, y, paint);
                }
            }
        }
        paint.setTypeface(null);
    }
}
