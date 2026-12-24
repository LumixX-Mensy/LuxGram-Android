/*
 * LuxGram. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextPaint;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;

import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AnimatedFloat;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.utils.wallpaper.drawable.MotionBackgroundDrawable;
import org.telegram.ui.Components.SnowflakesEffect;
import org.telegram.ui.Stories.recorder.StoryEntry;

import java.util.HashMap;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

/** A picture at the top of a section that shows at once what the switches under it do. Nothing on it can be pressed. */
@SuppressLint("ViewConstructor")
public abstract class LuxPreview extends FrameLayout {

    protected final Theme.ResourcesProvider resources;
    protected final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    protected final TextPaint textPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    protected final RectF rect = new RectF();
    private final HashMap<Integer, Drawable> icons = new HashMap<>();
    private final Path path = new Path();
    private final int height;

    protected static String t(String en, String ru) {
        return AyuStrings.get(new String[]{en, ru});
    }

    /** @param height in dp, 0 when the contents decide */
    protected LuxPreview(Context context, Theme.ResourcesProvider resources, int height) {
        super(context);
        this.resources = resources;
        this.height = height;
        setWillNotDraw(false);
        setClipToOutline(true);
        setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(16));
            }
        });
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
    }

    /** An option has changed. */
    public void update() {
        invalidate();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        super.onMeasure(widthMeasureSpec, height == 0 ? heightMeasureSpec : MeasureSpec.makeMeasureSpec(dp(height), MeasureSpec.EXACTLY));
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        return false;
    }

    // ---- drawing

    protected AnimatedFloat animated() {
        return new AnimatedFloat(this, 0, 320, CubicBezierInterpolator.EASE_OUT_QUINT);
    }

    protected int color(int key) {
        return Theme.getColor(key, resources);
    }

    protected int black() { return color(Theme.key_windowBackgroundWhiteBlackText); }
    protected int grey() { return color(Theme.key_windowBackgroundWhiteGrayText2); }
    protected int accent() { return color(Theme.key_featuredStickers_addButton); }
    protected int soft() { return Theme.multAlpha(black(), 0.06f); }

    /** Text that gets smaller instead of being cut. @return its width */
    protected float text(Canvas canvas, String text, float x, float baseline, float size, int color, boolean bold, float room) {
        textPaint.setTypeface(bold ? AndroidUtilities.bold() : null);
        textPaint.setTextSize(dpf2(size));
        textPaint.setColor(color);
        float width = textPaint.measureText(text);
        if (width > room && room > 0) {
            textPaint.setTextSize(dpf2(size) * room / width);
            width = room;
        }
        canvas.drawText(text, x, baseline, textPaint);
        return width;
    }

    protected float width(String text, float size, boolean bold) {
        textPaint.setTypeface(bold ? AndroidUtilities.bold() : null);
        textPaint.setTextSize(dpf2(size));
        return textPaint.measureText(text);
    }

    /** One text turns into another. */
    protected void flip(Canvas canvas, float second, String a, String b, float x, float baseline, float size, int colorA, int colorB, boolean bold, float room) {
        if (second < 1f) text(canvas, a, x, baseline - dp(6) * second, size, Theme.multAlpha(colorA, 1f - second), bold, room);
        if (second > 0f) text(canvas, b, x, baseline + dp(6) * (1f - second), size, Theme.multAlpha(colorB, second), bold, room);
    }

    protected void round(Canvas canvas, float left, float top, float right, float bottom, float radius, int color) {
        paint.setShader(null);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        rect.set(left, top, right, bottom);
        canvas.drawRoundRect(rect, radius, radius, paint);
    }

    protected void dashed(Canvas canvas, float left, float top, float right, float bottom, float radius, int color) {
        paint.setShader(null);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dpf2(1.2f));
        paint.setPathEffect(new DashPathEffect(new float[]{dp(5), dp(4)}, 0));
        paint.setColor(color);
        rect.set(left, top, right, bottom);
        canvas.drawRoundRect(rect, radius, radius, paint);
        paint.setPathEffect(null);
    }

    protected void icon(Canvas canvas, int res, float cx, float cy, float size, int color) {
        Drawable drawable = icons.get(res);
        if (drawable == null) {
            drawable = ContextCompat.getDrawable(getContext(), res).mutate();
            icons.put(res, drawable);
        }
        final int half = (int) (dpf2(size) / 2f);
        drawable.setColorFilter(new PorterDuffColorFilter(color | 0xFF000000, PorterDuff.Mode.SRC_IN));
        drawable.setAlpha(color >>> 24);
        drawable.setBounds((int) cx - half, (int) cy - half, (int) cx + half, (int) cy + half);
        drawable.draw(canvas);
    }

    /** With the corners chosen in “Appearance”. */
    protected void avatar(Canvas canvas, float left, float top, float size, int index, String letter, float alpha) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFF000000);
        paint.setShader(new LinearGradient(0, top, 0, top + size,
                Theme.multAlpha(color(Theme.keys_avatar_background[index]), alpha), Theme.multAlpha(color(Theme.keys_avatar_background2[index]), alpha), Shader.TileMode.CLAMP));
        rect.set(left, top, left + size, top + size);
        final float radius = LuxShape.radius(size);
        canvas.drawRoundRect(rect, radius, radius, paint);
        paint.setShader(null);
        final float letterSize = size * 0.42f / AndroidUtilities.density;
        final float width = width(letter, letterSize, true);
        text(canvas, letter, left + (size - width) / 2f, top + size / 2f - (textPaint.ascent() + textPaint.descent()) / 2f, letterSize, Theme.multAlpha(0xFFFFFFFF, alpha), true, 0);
    }

    protected void ghost(Canvas canvas, float cx, float cy, float size, int color) {
        icon(canvas, R.drawable.lux_settings_ghost, cx, cy, size, color);
    }

    /** One tick, or two when `second` is 1. */
    protected void ticks(Canvas canvas, float right, float baseline, float second, int color) {
        paint.setShader(null);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dpf2(1.5f));
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        for (int i = 0; i < 2; i++) {
            paint.setColor(i == 0 ? color : Theme.multAlpha(color, second));
            final float x = right - dp(12) + (i == 0 ? 0 : dpf2(4.5f));
            path.rewind();
            path.moveTo(x - dpf2(2.5f), baseline - dpf2(3.6f));
            path.lineTo(x + dpf2(0.2f), baseline - dpf2(0.8f));
            path.lineTo(x + dpf2(6f), baseline - dpf2(7.6f));
            canvas.drawPath(path, paint);
        }
        paint.setStrokeCap(Paint.Cap.BUTT);
    }

    /** The user's own chat wallpaper. */
    protected void wallpaper(Canvas canvas) {
        final Drawable drawable = SharedConfig.compactMode ? new ColorDrawable(color(Theme.key_chat_compact_background)) : Theme.getCachedWallpaperNonBlocking();
        if (Theme.wallpaperLoadTask != null) {
            invalidate();
        }
        if (drawable == null) {
            canvas.drawColor(soft());
            return;
        }
        drawable.setAlpha(255);
        if (drawable instanceof ColorDrawable || drawable instanceof GradientDrawable || drawable instanceof MotionBackgroundDrawable) {
            drawable.setBounds(0, 0, getWidth(), getHeight());
            drawable.draw(canvas);
        } else if (drawable instanceof BitmapDrawable) {
            final BitmapDrawable bitmap = (BitmapDrawable) drawable;
            canvas.save();
            if (bitmap.getTileModeX() == Shader.TileMode.REPEAT) {
                final float scale = 2f / AndroidUtilities.density;
                canvas.scale(scale, scale);
                drawable.setBounds(0, 0, (int) Math.ceil(getWidth() / scale), (int) Math.ceil(getHeight() / scale));
            } else {
                final float scale = Math.max(getWidth() / (float) drawable.getIntrinsicWidth(), getHeight() / (float) drawable.getIntrinsicHeight());
                final int w = (int) Math.ceil(drawable.getIntrinsicWidth() * scale), h = (int) Math.ceil(drawable.getIntrinsicHeight() * scale);
                drawable.setBounds((getWidth() - w) / 2, (getHeight() - h) / 2, (getWidth() + w) / 2, (getHeight() + h) / 2);
            }
            drawable.draw(canvas);
            canvas.restore();
        } else {
            StoryEntry.drawBackgroundDrawable(canvas, drawable, getWidth(), getHeight());
        }
    }

    // ---- the main screen

    public static class ChatList extends LuxPreview {

        private final AnimatedFloat stories = animated(), allChats = animated(), counters = animated(), write = animated(), snow = animated();
        private SnowflakesEffect flakes;

        public ChatList(Context context, Theme.ResourcesProvider resources) {
            super(context, resources, 292);
        }

        private float tab(Canvas canvas, String name, String counter, float x, float shown, float chosen, float counted) {
            final float nameWidth = width(name, 14, true), counterWidth = Math.max(dp(18), width(counter, 11, true) + dp(10));
            final float full = dp(24) + nameWidth + (counterWidth + dp(6)) * counted;
            if (shown <= 0.01f) return 0;
            final int color = ColorUtils.blendARGB(grey(), accent(), chosen);
            round(canvas, x, dp(58), x + full, dp(88), dp(15), Theme.multAlpha(Theme.multAlpha(accent(), 0.12f), chosen * shown));
            text(canvas, name, x + dp(12), dp(78), 14, Theme.multAlpha(color, shown), true, 0);
            if (counted > 0.01f) {
                final float left = x + dp(18) + nameWidth;
                round(canvas, left, dp(64), left + counterWidth, dp(82), dp(9), Theme.multAlpha(color, shown * counted));
                text(canvas, counter, left + (counterWidth - width(counter, 11, true)) / 2f, dp(77), 11, Theme.multAlpha(0xFFFFFFFF, shown * counted), true, 0);
            }
            return full * shown;
        }

        private void chat(Canvas canvas, int line, int color, String letter, String name, String message, String time, String unread, float ring) {
            final float top = dp(98) + line * dp(64), size = dp(48), left = dp(16);
            if (ring > 0.01f) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(dpf2(2f));
                paint.setColor(0xFF000000);
                paint.setShader(new LinearGradient(left, top, left + size, top + size, Theme.multAlpha(0xFF39DF3C, ring), Theme.multAlpha(0xFF4DBBFF, ring), Shader.TileMode.CLAMP));
                rect.set(left, top + dp(4), left + size, top + dp(4) + size);
                rect.inset(dp(1), dp(1));
                final float radius = LuxShape.ring(rect.width(), dp(3));
                canvas.drawRoundRect(rect, radius, radius, paint);
                paint.setShader(null);
            }
            final float inset = dp(4) * ring;
            avatar(canvas, left + inset, top + dp(4) + inset, size - 2 * inset, color, letter, 1f);
            final float x = left + size + dp(12), right = getWidth() - dp(16);
            final float timeWidth = width(time, 12, false);
            text(canvas, name, x, top + dp(23), 16, black(), true, right - x - timeWidth - dp(8));
            text(canvas, time, right - timeWidth, top + dp(22), 12, grey(), false, 0);
            final float badge = unread == null ? 0 : Math.max(dp(20), width(unread, 12, true) + dp(12));
            text(canvas, message, x, top + dp(44), 14, grey(), false, right - x - badge - dp(10));
            if (unread != null) {
                round(canvas, right - badge, top + dp(30), right, top + dp(50), dp(10), line == 1 ? Theme.multAlpha(grey(), 0.55f) : accent());
                text(canvas, unread, right - badge + (badge - width(unread, 12, true)) / 2f, top + dpf2(44.3f), 12, 0xFFFFFFFF, true, 0);
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            final float story = stories.set(!ExtraOption.HIDE_STORIES.on), all = allChats.set(!ExtraOption.HIDE_ALL_CHATS.on);
            final float count = counters.set(!ExtraOption.HIDE_TAB_COUNTERS.on), button = write.set(!ExtraOption.HIDE_WRITE_BUTTON.on), snowing = snow.set(ExtraOption.SNOW.on);

            for (int i = 2; i >= 0 && story > 0.01f; i--) {
                final float size = dp(28) * (0.6f + 0.4f * story), cx = dp(30) + i * dp(17), cy = dp(30);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(color(Theme.key_windowBackgroundWhite));
                canvas.drawCircle(cx, cy, size / 2f + dp(2), paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(dpf2(1.8f));
                paint.setColor(0xFF000000);
                paint.setShader(new LinearGradient(cx - size / 2f, cy, cx + size / 2f, cy, Theme.multAlpha(0xFF39DF3C, story), Theme.multAlpha(0xFF4DBBFF, story), Shader.TileMode.CLAMP));
                canvas.drawCircle(cx, cy, size / 2f, paint);
                paint.setShader(null);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(Theme.multAlpha(color(Theme.keys_avatar_background2[new int[]{4, 6, 1}[i]]), story));
                canvas.drawCircle(cx, cy, size / 2f - dpf2(2.6f), paint);
            }
            text(canvas, "LuxGram", dp(18) + dp(66) * story, dp(37), 20, black(), true, 0);
            icon(canvas, R.drawable.msg_search, getWidth() - dp(28), dp(30), 24, grey());
            ghost(canvas, getWidth() - dp(66), dp(30), 24, AyuConfig.isGhostModeActive() ? accent() : grey());

            float x = dp(8);
            x += tab(canvas, t("All", "Все чаты"), "12", x, all, 1f, count);
            x += tab(canvas, t("Personal", "Личные"), "3", x, 1f, 1f - all, count);
            tab(canvas, t("Work", "Работа"), "9", x, 1f, 0f, count);

            chat(canvas, 0, 5, t("A", "А"), t("Anna", "Аня"), t("Look what I found 👀", "Смотри, что я нашла 👀"), "14:05", "2", 1f);
            chat(canvas, 1, 1, t("W", "Р"), t("Work", "Рабочий чат"), t("The mockup is ready", "Макет готов, гляньте"), "13:48", "9", 0);
            chat(canvas, 2, 3, t("M", "М"), t("Mom", "Мама"), t("Are you coming for dinner?", "Приедешь на ужин?"), "12:30", null, 0);

            if (button > 0.01f) {
                final float cx = getWidth() - dp(44), cy = getHeight() - dp(42);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(Theme.multAlpha(accent(), button));
                canvas.drawCircle(cx, cy, dp(26) * (0.5f + 0.5f * button), paint);
                icon(canvas, R.drawable.floating_pencil, cx, cy, 24 * (0.5f + 0.5f * button), Theme.multAlpha(0xFFFFFFFF, button));
            }
            if (snowing > 0.01f) {
                if (flakes == null) flakes = new SnowflakesEffect(0);
                flakes.setForcedColor(Theme.multAlpha(ColorUtils.blendARGB(accent(), 0xFF9FC7E8, 0.6f), 1f));
                canvas.saveLayerAlpha(0, 0, getWidth(), getHeight(), (int) (255 * snowing));
                flakes.onDraw(this, canvas);
                canvas.restore();
            }
        }
    }

    // ---- what the other person sees

    public static class Ghost extends LuxPreview {

        private final AnimatedFloat online = animated(), typing = animated(), read = animated(), story = animated();

        public Ghost(Context context, Theme.ResourcesProvider resources) {
            super(context, resources, 236);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            final float seen = online.set(AyuConfig.sendOnlinePackets), types = typing.set(AyuConfig.sendUploadProgress);
            final float ticked = read.set(AyuConfig.sendReadPackets), watched = story.set(AyuConfig.sendReadStories);
            final int white = color(Theme.key_windowBackgroundWhite);
            wallpaper(canvas);

            // the header of the chat with me
            round(canvas, 0, 0, getWidth(), dp(62), 0, white);
            avatar(canvas, dp(16), dp(10), dp(42), 4, t("Y", "Т"), 1f);
            final float room = getWidth() - dp(70) - dp(16);
            text(canvas, t("You, on the other person's phone", "Ты на экране собеседника"), dp(70), dp(28), 15.5f, black(), true, room);
            flip(canvas, seen, t("last seen recently", "был(а) недавно"), t("online", "в сети"), dp(70), dp(48), 13.5f, grey(), accent(), false, room);

            // a message to me
            final String message = t("Hi! Are you there?", "Привет! Ты тут?");
            final int out = color(Theme.key_chat_outBubble), outText = color(Theme.key_chat_messageTextOut), outTime = color(Theme.key_chat_outTimeText);
            final float w = width(message, 15.5f, false) + dp(12) * 2 + dp(58), right = getWidth() - dp(12), top = dp(76);
            round(canvas, right - w, top, right, top + dp(38), dp(16), out);
            text(canvas, message, right - w + dp(13), top + dp(25), 15.5f, outText, false, 0);
            text(canvas, "14:05", right - dp(56), top + dp(27), 11.5f, outTime, false, 0);
            ticks(canvas, right - dp(6), top + dp(27), ticked, color(Theme.key_chat_outSentCheckRead));

            // typing
            final float bubble = dp(122);
            if (types > 0.01f) {
                round(canvas, dp(12), bubble, dp(12) + dp(64), bubble + dp(36), dp(16), Theme.multAlpha(color(Theme.key_chat_inBubble), types));
                for (int i = 0; i < 3; i++) {
                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor(Theme.multAlpha(accent(), types * (0.45f + 0.25f * i)));
                    canvas.drawCircle(dp(30) + i * dp(14), bubble + dp(18), dpf2(3.6f), paint);
                }
                text(canvas, t("typing…", "печатает…"), dp(86), bubble + dp(23), 13, Theme.multAlpha(color(Theme.key_chat_serviceText), types), true, 0);
            }
            if (types < 0.99f) {
                pill(canvas, t("They don't see that you are typing", "Не видно, что ты печатаешь"), dp(12), bubble + dp(4), 1f - types);
            }

            // stories
            final float bottom = getHeight() - dp(52), cy = bottom + dp(26);
            round(canvas, 0, bottom, getWidth(), getHeight(), 0, white);
            icon(canvas, R.drawable.msg_views, dp(37), cy, 24, watched > 0.5f ? accent() : grey());
            flip(canvas, watched, t("Their story: you are not among the viewers", "Их история: тебя нет в просмотрах"), t("Their story: you have watched it", "Их история: видно, что ты смотрел(а)"),
                    dp(70), cy + dp(5), 14.5f, black(), black(), false, room);
        }

        private void pill(Canvas canvas, String label, float x, float y, float alpha) {
            final float w = width(label, 13, true) + dp(20);
            round(canvas, x, y, x + w, y + dp(28), dp(14), Theme.multAlpha(0x59000000, alpha));
            text(canvas, label, x + dp(10), y + dp(19), 13, Theme.multAlpha(0xFFFFFFFF, alpha), true, 0);
        }
    }

    // ---- a profile, numbers, time

    public static class Profile extends LuxPreview {

        private final AnimatedFloat relative = animated(), id = animated(), phone = animated(), exact = animated(), seconds = animated();

        public Profile(Context context, Theme.ResourcesProvider resources) {
            super(context, resources, 226);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            final float ago = relative.set(ExtraOption.RELATIVE_ONLINE.on), number = id.set(ExtraOption.SHOW_ID.on), hidden = phone.set(ExtraOption.HIDE_PHONE.on);
            final float precise = exact.set(ExtraOption.EXACT_NUMBERS.on), second = seconds.set(ExtraOption.SECONDS.on);
            final float right = getWidth() - dp(16);
            avatar(canvas, dp(16), dp(16), dp(60), 5, t("A", "А"), 1f);
            text(canvas, t("Anna", "Аня"), dp(90), dp(41) - dp(8) * number, 19, black(), true, 0);
            flip(canvas, ago, t("last seen today at 14:05", "был(а) сегодня в 14:05"), t("last seen 5 min ago", "был(а) 5 мин назад"),
                    dp(90), dp(63) - dp(9) * number, 14, grey(), accent(), false, right - dp(90));
            text(canvas, "ID 123456789", dp(90), dp(74), 13, Theme.multAlpha(grey(), number), false, 0);

            line(canvas, dp(92));
            icon(canvas, R.drawable.msg_calls, dp(37), dp(116), 24, grey());
            text(canvas, t("My phone number", "Мой номер телефона"), dp(70), dp(111), 12.5f, grey(), false, 0);
            flip(canvas, hidden, "+7 900 123-45-67", t("The number is hidden", "Номер скрыт"), dp(70), dp(131), 15.5f, black(), black(), false, right - dp(70));

            line(canvas, dp(144));
            avatar(canvas, dp(19), dp(166), dp(36), 3, t("C", "К"), 1f);
            text(canvas, t("A post in a channel", "Запись в канале"), dp(70), dp(178), 15.5f, black(), false, 0);
            icon(canvas, R.drawable.msg_views, dp(77), dp(195), 17, grey());
            flip(canvas, precise, t("12.4K", "12,4K"), "12 437", dp(90), dp(200), 13.5f, grey(), accent(), false, 0);
            final float timeWidth = width("14:05:32", 13.5f, false);
            flip(canvas, second, "14:05", "14:05:32", right - timeWidth, dp(200), 13.5f, grey(), accent(), false, 0);
        }

        private void line(Canvas canvas, float y) {
            canvas.drawRect(dp(70), y, getWidth() - dp(16), y + 1, Theme.dividerPaint);
        }
    }

    // ---- what is cut out of a photo

    public static class Sending extends LuxPreview {

        private final AnimatedFloat original = animated();

        public Sending(Context context, Theme.ResourcesProvider resources) {
            super(context, resources, 206);
        }

        private void fact(Canvas canvas, int line, int icon, String name, String result, int color, float x) {
            final float y = dp(52) + line * dp(28);
            icon(canvas, icon, x + dp(9), y - dp(5), 18, grey());
            final float right = getWidth() - dp(16), resultWidth = width(result, 14, true);
            text(canvas, name, x + dp(26), y, 14, black(), false, right - x - dp(34) - resultWidth);
            text(canvas, result, right - resultWidth, y, 14, color, true, 0);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            final float os = original.set(AyuConfig.sendOriginalQuality);
            // the photo
            final float side = dp(92), left = dp(16), top = dp(20);
            canvas.save();
            rect.set(left, top, left + side, top + dp(116));
            final Path clip = new Path();
            clip.addRoundRect(rect, dp(14), dp(14), Path.Direction.CW);
            canvas.clipPath(clip);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xFF000000);
            paint.setShader(new LinearGradient(0, top, 0, top + dp(116), new int[]{0xFF4B6CF5, 0xFFC46EF4, 0xFFFFB067}, null, Shader.TileMode.CLAMP));
            canvas.drawRect(rect, paint);
            paint.setShader(null);
            paint.setColor(0xFFFFF1C9);
            canvas.drawCircle(left + dp(64), top + dp(44), dp(13), paint);
            paint.setColor(0xFF3A2A6B);
            final Path hills = new Path();
            hills.moveTo(left, top + dp(92));
            hills.lineTo(left + dp(30), top + dp(58));
            hills.lineTo(left + dp(54), top + dp(86));
            hills.lineTo(left + dp(70), top + dp(70));
            hills.lineTo(left + side, top + dp(94));
            hills.lineTo(left + side, top + dp(116));
            hills.lineTo(left, top + dp(116));
            canvas.drawPath(hills, paint);
            canvas.restore();
            final String label = os > 0.5f ? "OS" : "HD";
            final float badge = width(label, 12, true) + dp(12);
            round(canvas, left + dp(6), top + dp(6), left + dp(6) + badge, top + dp(26), dp(10), 0x73000000);
            text(canvas, label, left + dp(12), top + dp(20), 12, 0xFFFFFFFF, true, 0);

            final float x = left + side + dp(14);
            final int green = 0xFF34A853;
            text(canvas, t("How your photo leaves", "Каким уйдёт твоё фото"), x, dp(28), 13, grey(), false, getWidth() - dp(16) - x);
            fact(canvas, 0, R.drawable.msg_calendar2, t("Date", "Дата"), t("removed", "удалена"), green, x);
            fact(canvas, 1, R.drawable.msg_location, t("Place", "Место"), t("removed", "удалено"), green, x);
            fact(canvas, 2, R.drawable.msg_camera, t("Phone", "Телефон"), t("removed", "удалён"), green, x);
            final float y = dp(52) + 3 * dp(28), right = getWidth() - dp(16);
            icon(canvas, R.drawable.msg_photos, x + dp(9), y - dp(5), 18, grey());
            text(canvas, t("Picture", "Картинка"), x + dp(26), y, 14, black(), false, 0);
            final String a = t("compressed", "сжата"), b = t("untouched", "без сжатия");
            if (os < 1f) text(canvas, a, right - width(a, 14, true), y, 14, Theme.multAlpha(0xFFE07A1F, 1f - os), true, 0);
            if (os > 0f) text(canvas, b, right - width(b, 14, true), y, 14, Theme.multAlpha(green, os), true, 0);

            // the name of the file tells the date too
            canvas.drawRect(dp(16), dp(154), right, dp(154) + 1, Theme.dividerPaint);
            final String before = "20261222_104512.jpg", after = "photo.jpg";
            final float w = text(canvas, before, dp(16), dp(184), 13.5f, grey(), false, 0);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dpf2(1.3f));
            paint.setColor(color(Theme.key_text_RedRegular));
            canvas.drawLine(dp(14), dp(179), dp(18) + w, dp(179), paint);
            text(canvas, "→  " + after, dp(28) + w, dp(184), 13.5f, black(), true, right - dp(28) - w);
        }
    }

    // ---- filters

    public static class Filters extends LuxPreview {

        private final AnimatedFloat ads = animated(), words = animated();

        public Filters(Context context, Theme.ResourcesProvider resources) {
            super(context, resources, 214);
        }

        private void post(Canvas canvas, float top, String title, String message, String hidden, float gone) {
            final float left = dp(12), right = getWidth() - dp(40), bottom = top + dp(54);
            if (gone < 0.99f) {
                round(canvas, left, top, right, bottom, dp(14), Theme.multAlpha(color(Theme.key_chat_inBubble), 1f - gone));
                text(canvas, title, left + dp(13), top + dp(22), 14, Theme.multAlpha(accent(), 1f - gone), true, right - left - dp(26));
                text(canvas, message, left + dp(13), top + dp(42), 14.5f, Theme.multAlpha(color(Theme.key_chat_messageTextIn), 1f - gone), false, right - left - dp(26));
            }
            if (gone > 0.01f) {
                round(canvas, left, top, right, bottom, dp(14), Theme.multAlpha(0x40000000, gone));
                dashed(canvas, left, top, right, bottom, dp(14), Theme.multAlpha(0xB3FFFFFF, gone));
                icon(canvas, R.drawable.msg_archive_hide, left + dp(26), top + dp(27), 22, Theme.multAlpha(0xFFFFFFFF, gone));
                text(canvas, hidden, left + dp(48), top + dp(32), 14, Theme.multAlpha(0xFFFFFFFF, gone), true, right - left - dp(60));
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            wallpaper(canvas);
            post(canvas, dp(14), t("City news", "Новости города"), t("A new park opens on Saturday", "В субботу откроют новый парк"), "", 0f);
            post(canvas, dp(78), t("Ad", "Реклама"), t("Loans in 5 minutes!", "Кредит за 5 минут!"), t("The ad is hidden", "Реклама скрыта"), ads.set(AyuConfig.disableAds));
            post(canvas, dp(142), t("City news", "Новости города"), t("Giveaway! Subscribe now", "Розыгрыш! Подпишись скорее"),
                    t("Hidden by the word “giveaway”", "Скрыто по слову «розыгрыш»"), words.set(AyuConfig.regexFiltersEnabled));
        }
    }

    // ---- stickers

    public static class Sticker extends LuxPreview {

        private final AnimatedFloat time = animated();

        public Sticker(Context context, Theme.ResourcesProvider resources) {
            super(context, resources, 0);
        }

        private float side() {
            return Math.min(getMeasuredWidth() - dp(48), dp(300)) * ExtraOption.stickerSize / 70f;
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            final int width = MeasureSpec.getSize(widthMeasureSpec);
            setMeasuredDimension(width, 0);
            // the height of the largest one, so that the slider under the picture stays where it is
            setMeasuredDimension(width, dp(230));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            wallpaper(canvas);
            final float shown = time.set(!ExtraOption.HIDE_STICKER_TIME.on);
            final float side = dp(210) * ExtraOption.stickerSize / 70f, right = getWidth() - dp(14), cy = getHeight() / 2f;
            final float cx = right - side / 2f;
            paint.setStyle(Paint.Style.FILL);
            // a white edge, like stickers have
            for (int i = 0; i < 12; i++) {
                final double angle = Math.PI * 2 * i / 12;
                ghost(canvas, cx + (float) Math.cos(angle) * side * 0.022f, cy + (float) Math.sin(angle) * side * 0.022f, side / AndroidUtilities.density, 0xFFFFFFFF);
            }
            ghost(canvas, cx, cy, side / AndroidUtilities.density, 0xFF7C5CF0);
            if (shown > 0.01f) {
                final String label = "14:05";
                final float w = width(label, 12, false) + dp(30), bottom = cy + side * 0.36f + dp(14);
                round(canvas, right - w, bottom - dp(20), right, bottom, dp(10), Theme.multAlpha(0x66000000, shown));
                text(canvas, label, right - w + dp(8), bottom - dp(6), 12, Theme.multAlpha(0xFFFFFFFF, shown), false, 0);
                ticks(canvas, right - dp(5), bottom - dp(6), 1f, Theme.multAlpha(0xFFFFFFFF, shown));
            }
            final String size = ExtraOption.stickerSize + "%";
            round(canvas, dp(14), dp(14), dp(14) + width(size, 14, true) + dp(20), dp(42), dp(14), 0x59000000);
            text(canvas, size, dp(24), dp(33), 14, 0xFFFFFFFF, true, 0);
        }
    }

    // ---- how much is switched on

    public static class Summary extends LuxPreview {

        private final AnimatedFloat part = animated();

        public Summary(Context context, Theme.ResourcesProvider resources) {
            super(context, resources, 116);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int on = 0;
            for (ExtraOption option : ExtraOption.values()) if (option.on) on++;
            final int all = ExtraOption.values().length;
            final float progress = part.set(on / (float) all), cx = dp(58), cy = getHeight() / 2f, radius = dp(34);
            paint.setShader(null);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(6));
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setColor(soft());
            canvas.drawCircle(cx, cy, radius, paint);
            paint.setColor(accent());
            rect.set(cx - radius, cy - radius, cx + radius, cy + radius);
            canvas.drawArc(rect, -90, 360 * progress, false, paint);
            paint.setStrokeCap(Paint.Cap.BUTT);
            ghost(canvas, cx, cy, 34, accent());
            final float x = dp(112), room = getWidth() - x - dp(16);
            text(canvas, t(on + " of " + all + " extras are on", "Включено: " + on + " из " + all), x, cy - dp(4), 18, black(), true, room);
            text(canvas, t("Extra switches of all sections", "Переключатели из всех разделов"), x, cy + dp(18), 13.5f, grey(), false, room);
        }
    }

    // ---- video messages

    public static class Camera extends LuxPreview {

        public boolean square, steady, info, exposure, zoom, smoothZoom;
        public String quality = "", frames = "", bitrate = "", result = "";
        /** what the seven seconds of the picture would weigh */
        public long weight;
        private final LuxRecordInfo.Painter painter;
        private final LuxExposure.Suns light = new LuxExposure.Suns();
        private final LuxZoom.Glasses closer = new LuxZoom.Glasses();
        private final AnimatedFloat corners = animated(), stable = animated(), detailed = animated(), adjustable = animated(), zoomable = animated();

        public Camera(Context context, Theme.ResourcesProvider resources) {
            super(context, resources, 348 + LuxSlider.NEXT);
            painter = new LuxRecordInfo.Painter(context);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            wallpaper(canvas);
            final float box = corners.set(square), steadied = stable.set(steady), details = detailed.set(info), plain = 1f - details, adjusted = adjustable.set(exposure), zoomed = zoomable.set(zoom);
            final float side = dp(176), left = (getWidth() - side) / 2f, top = dp(58) + dp(24) * details + dp(20) * (2f - adjusted - zoomed), radius = side / 2f + (dp(14) - side / 2f) * box;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xFF000000);
            paint.setShader(new LinearGradient(left, top, left + side, top + side, 0xFF8E6BFF, 0xFF3BA7F0, Shader.TileMode.CLAMP));
            rect.set(left, top, left + side, top + side);
            canvas.drawRoundRect(rect, radius, radius, paint);
            paint.setShader(null);
            ghost(canvas, left + side / 2f, top + side / 2f, 124, 0xFFFFFFFF);
            light.draw(canvas, getWidth() / 2f, top + side + dp(8 + 18), -0.45f, 2f, adjusted);
            closer.speed = smoothZoom;
            closer.draw(canvas, getWidth() / 2f, top + side + dp(8 + 18) + dp(LuxSlider.NEXT) * adjusted, 2f, 0.6f, 10f, zoomed);
            // the time of the recording, then what is above the video
            round(canvas, left + side / 2f - dp(27), top + dp(12), left + side / 2f + dp(27), top + dp(32), dp(10), Theme.multAlpha(0x73000000, plain));
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Theme.multAlpha(0xFFFF4B4B, plain));
            canvas.drawCircle(left + side / 2f - dp(16), top + dp(22), dpf2(3.5f), paint);
            text(canvas, "0:07", left + side / 2f - dp(8), top + dpf2(26.5f), 12, Theme.multAlpha(0xFFFFFFFF, plain), true, 0);

            chip(canvas, quality, dp(12), dp(18), plain);
            chip(canvas, frames, dp(12), dp(52), plain);
            final String label = t("Steady", "Ровно");
            chip(canvas, label, getWidth() - dp(12) - chipWidth(label), dp(18), steadied * plain);
            painter.draw(canvas, getWidth() / 2f, top - dp(9), getWidth() - dp(24), "0:07", new String[]{quality, frames, bitrate, LuxRecordInfo.size(weight)}, steadied, details);

            final float w = Math.min(width(result, 13, true) + dp(24), getWidth() - dp(24)), x = (getWidth() - w) / 2f;
            round(canvas, x, getHeight() - dp(38), x + w, getHeight() - dp(10), dp(14), 0x73000000);
            text(canvas, result, x + dp(12), getHeight() - dpf2(19.5f), 13, 0xFFFFFFFF, true, w - dp(24));
        }

        private float chipWidth(String label) {
            return width(label, 13, true) + dp(20);
        }

        private void chip(Canvas canvas, String label, float x, float y, float alpha) {
            if (alpha < 0.01f || label.isEmpty()) return;
            round(canvas, x, y, x + chipWidth(label), y + dp(28), dp(14), Theme.multAlpha(0x66000000, alpha));
            text(canvas, label, x + dp(10), y + dp(19), 13, Theme.multAlpha(0xFFFFFFFF, alpha), true, 0);
        }
    }
}
