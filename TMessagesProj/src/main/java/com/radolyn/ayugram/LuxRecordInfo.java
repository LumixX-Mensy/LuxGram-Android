/*
 * LuxGram. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.text.TextPaint;
import android.view.View;

import androidx.core.content.ContextCompat;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.R;
import org.telegram.utils.recorder.round.RoundVideoFitter;
import org.telegram.utils.recorder.round.RoundVideoSession;

import java.util.Locale;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

/** The line above a video message while it is recorded: time, quality, frames, bitrate, how much will be sent and whether the picture is steadied. Only on this screen, not in the video. */
public final class LuxRecordInfo extends View {

    public static final int HEIGHT = 60;

    private final Painter painter;
    private String time = "0:00";
    private String[] parts = {};
    private boolean steady;
    private long shownAt = -1;
    private boolean room = true;

    public LuxRecordInfo(Context context) {
        super(context);
        painter = new Painter(context);
    }

    /** On a small or turned screen the line would not fit above the video. */
    public void setRoom(boolean value) {
        if (room == value) return;
        room = value;
        invalidate();
    }

    /** A new recording: nothing is measured yet. */
    public void reset() {
        LuxRecordMeter.reset();
        shownAt = -1;
        time = "0:00";
        parts = new String[0];
        steady = false;
        invalidate();
    }

    /**
     * Called for every frame of the screen, but the text changes only twice a second.
     * @param fitted a circle: what is over the limit of Telegram is squeezed before sending; a square goes as it is
     */
    public void update(RoundVideoSession session, long durationMs, boolean fitted) {
        if (session == null || shownAt == durationMs / 500) return;
        shownAt = durationMs / 500;
        final float[] real = LuxRecordMeter.read();
        final RoundVideoSession.FrameRate active = session.getActiveFrameRate();
        final int promised = (active != null ? active : session.getRequestedFrameRate()).getValue();
        final int frames = real == null || Math.abs(real[0] - promised) < 1.5f ? promised : Math.round(real[0]);
        time = time(durationMs);
        parts = new String[]{quality(session.getOutputResolution()), frames(frames), bitrate(real == null ? session.getVideoBitrate() : real[1]),
                size(fitted ? RoundVideoFitter.sentSize(LuxRecordMeter.total()) : LuxRecordMeter.total())};
        steady = LuxRecordMeter.steady;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (!room) return;
        painter.draw(canvas, getWidth() / 2f, getHeight(), getWidth() - dp(16), time, parts, steady ? 1f : 0f, 1f);
    }

    static String time(long ms) {
        return String.format(Locale.US, "%d:%02d", ms / 60_000, ms / 1000 % 60);
    }

    static String quality(RoundVideoSession.OutputResolution resolution) {
        return resolution == RoundVideoSession.OutputResolution.P2160 ? "4K" : resolution.getSize() + "p";
    }

    static String frames(int frames) {
        return frames + AyuStrings.get(new String[]{" FPS", " к/с"});
    }

    static String bitrate(float bits) {
        final float mega = bits / 1_000_000f;
        final String number = mega >= 9.95f || Math.abs(mega - Math.round(mega)) < 0.05f ? String.valueOf(Math.round(mega)) : String.format(Locale.US, "%.1f", mega);
        return number + AyuStrings.get(new String[]{" Mbps", " Мбит/с"});
    }

    /** About how much will be sent. */
    static String size(long bytes) {
        final float mega = bytes / 1048576f;
        return "≈ " + (mega >= 99.95f ? String.valueOf(Math.round(mega)) : String.format(Locale.US, "%.1f", mega)) + AyuStrings.get(new String[]{" MB", " МБ"});
    }

    /** Draws the line; the settings show the same one on their picture. */
    static final class Painter {

        private static final int ROW = 27, GAP = 5, EDGE = 12, SPACE = 9;

        private final Paint back = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final Drawable icon;

        Painter(Context context) {
            text.setTypeface(AndroidUtilities.bold());
            text.setTextSize(dp(13));
            text.setFontFeatureSettings("tnum");
            icon = ContextCompat.getDrawable(context, R.drawable.msg_photo_cropfix).mutate();
            icon.setTint(0xFFFFFFFF);
        }

        /** @param bottom where the lowest line ends; the word about steadiness is above it */
        void draw(Canvas canvas, float cx, float bottom, float room, String time, String[] parts, float steady, float alpha) {
            if (alpha <= 0.01f) return;
            float width = dp(EDGE) * 2 + dp(13) + text.measureText(time);
            for (String part : parts) width += dp(SPACE) * 2 + text.measureText(part);
            canvas.save();
            if (width > room) canvas.scale(room / width, room / width, cx, bottom);
            float x = cx - width / 2f;
            final float middle = bottom - dpf2(ROW / 2f), line = middle - (text.ascent() + text.descent()) / 2f;
            pill(canvas, x, bottom - dp(ROW), x + width, bottom, alpha);
            x += dp(EDGE);
            back.setColor(0xFFFF4B4B);
            back.setAlpha((int) (255 * alpha));
            canvas.drawCircle(x + dp(4), middle, dpf2(3.5f), back);
            x += dp(13);
            text.setColor(0xFFFFFFFF);
            text.setAlpha((int) (255 * alpha));
            canvas.drawText(time, x, line, text);
            x += text.measureText(time);
            for (String part : parts) {
                x += dp(SPACE);
                back.setColor(0xFFFFFFFF);
                back.setAlpha((int) (80 * alpha));
                canvas.drawRect(x - dpf2(0.5f), middle - dp(6), x + dpf2(0.5f), middle + dp(6), back);
                x += dp(SPACE);
                canvas.drawText(part, x, line, text);
                x += text.measureText(part);
            }
            if (steady > 0.01f) {
                final String label = AyuStrings.get(new String[]{"Stabilization is on", "Стабилизация включена"});
                final float full = dp(EDGE) * 2 + dp(22) + text.measureText(label), left = cx - full / 2f;
                final float low = bottom - dp(ROW) - dp(GAP), center = low - dpf2(ROW / 2f);
                pill(canvas, left, low - dp(ROW), left + full, low, alpha * steady);
                icon.setBounds((int) left + dp(EDGE) - dp(2), (int) center - dp(9), (int) left + dp(EDGE) + dp(16), (int) center + dp(9));
                icon.setAlpha((int) (255 * alpha * steady));
                icon.draw(canvas);
                text.setAlpha((int) (255 * alpha * steady));
                canvas.drawText(label, left + dp(EDGE) + dp(22), center - (text.ascent() + text.descent()) / 2f, text);
            }
            canvas.restore();
        }

        private void pill(Canvas canvas, float left, float top, float right, float bottom, float alpha) {
            back.setColor(0xFF000000);
            back.setAlpha((int) (0x80 * alpha));
            canvas.drawRoundRect(left, top, right, bottom, dpf2(ROW / 2f), dpf2(ROW / 2f), back);
        }
    }
}
