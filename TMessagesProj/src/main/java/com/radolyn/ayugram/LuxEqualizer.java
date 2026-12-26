/*
 * LuxGram. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Bundle;
import android.text.TextPaint;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.LinearLayout;

import androidx.annotation.OptIn;
import androidx.media3.common.C;
import androidx.media3.common.audio.BaseAudioProcessor;
import androidx.media3.common.util.UnstableApi;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;

import java.nio.ByteBuffer;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

/** How voice messages sound when they are played here. The messages themselves stay as they are. */
public final class LuxEqualizer {

    /** decibels, in both directions */
    static final int MOST = 12;
    private static final String[] KEYS = {"voiceBass", "voiceMiddle", "voiceTreble"};
    /** As it is, clearer words, more low tones, more high tones. */
    private static final int[][] PRESETS = {{0, 0, 0}, {-4, 6, 2}, {8, 0, 0}, {0, 0, 8}};

    /** Replaced as a whole: the player reads it from its own thread. */
    private static volatile int[] values = load();

    private LuxEqualizer() {}

    private static SharedPreferences preferences() {
        return ApplicationLoader.applicationContext.getSharedPreferences("ayuconfig", Context.MODE_PRIVATE);
    }

    private static int[] load() {
        final int[] result = new int[KEYS.length];
        for (int i = 0; i < KEYS.length; i++) {
            result[i] = Math.max(-MOST, Math.min(MOST, preferences().getInt(KEYS[i], 0)));
        }
        return result;
    }

    static boolean has(String key) {
        for (String one : KEYS) {
            if (one.equals(key)) return true;
        }
        return false;
    }

    private static void set(int[] chosen) {
        values = chosen;
        final SharedPreferences.Editor editor = preferences().edit();
        for (int i = 0; i < KEYS.length; i++) {
            editor.putInt(KEYS[i], chosen[i]);
        }
        editor.apply();
    }

    private static String t(String en, String ru) {
        return AyuStrings.get(new String[]{en, ru});
    }

    public static String title() {
        return t("Equalizer for voice messages", "Эквалайзер голосовых");
    }

    static String[] presetNames() {
        return new String[]{t("Default", "По умолчанию"), t("Clearer voice", "Усиление голоса"), t("More bass", "Больше баса"), t("More treble", "Больше высоких")};
    }

    /** @return -1 when the sliders were moved by hand */
    static int preset() {
        for (int i = 0; i < PRESETS.length; i++) {
            if (java.util.Arrays.equals(PRESETS[i], values)) return i;
        }
        return -1;
    }

    static void setPreset(int index) {
        set(PRESETS[index].clone());
    }

    static String name() {
        final int preset = preset();
        return preset < 0 ? t("My own", "Своя настройка") : presetNames()[preset];
    }

    // ---- the sound

    /** Stands in the player of voice messages. A change is heard at once, also in a message that is being played. */
    @OptIn(markerClass = UnstableApi.class)
    public static final class Processor extends BaseAudioProcessor {

        private LuxBands bands;

        @Override
        protected AudioFormat onConfigure(AudioFormat format) {
            return format.encoding == C.ENCODING_PCM_16BIT ? format : AudioFormat.NOT_SET;
        }

        @Override
        public void queueInput(ByteBuffer input) {
            if (!input.hasRemaining()) return;
            final int[] now = values;
            if (bands == null) {
                bands = new LuxBands(inputAudioFormat.sampleRate, inputAudioFormat.channelCount, now[0], now[1], now[2]);
            }
            final ByteBuffer output = replaceOutputBuffer(input.remaining());
            bands.process(input, output, now[0], now[1], now[2]);
            input.position(input.limit());
            output.flip();
        }

        @Override
        protected void onFlush() {
            bands = null; // the format may be another one now
        }

        @Override
        protected void onReset() {
            bands = null;
        }
    }

    // ---- the sliders

    /** Three sliders, the middle of each is the sound as it was recorded. */
    static final class Sliders extends LinearLayout {

        private final Runnable changed;

        Sliders(Context context, Theme.ResourcesProvider resources, Runnable changed) {
            super(context);
            this.changed = changed;
            setOrientation(VERTICAL);
            setPadding(0, dp(8), 0, dp(8));
            final String[] names = {t("Low tones (bass)", "Низкие (бас)"), t("Middle tones (voice)", "Средние (голос)"), t("High tones (treble)", "Высокие")};
            for (int i = 0; i < names.length; i++) {
                addView(new Band(context, resources, i, names[i]), LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 64));
            }
        }

        void update() {
            for (int i = 0; i < getChildCount(); i++) getChildAt(i).invalidate();
        }

        private final class Band extends View {

            private final Theme.ResourcesProvider resources;
            private final int band, slop;
            private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG);
            private float startX, startY;
            private boolean dragging;

            Band(Context context, Theme.ResourcesProvider resources, int band, String name) {
                super(context);
                this.resources = resources;
                this.band = band;
                slop = ViewConfiguration.get(context).getScaledTouchSlop();
                text.setTextSize(dp(15));
                paint.setStrokeCap(Paint.Cap.ROUND);
                setContentDescription(name);
                setFocusable(true);
            }

            private String label() {
                final int value = values[band];
                return (value > 0 ? "+" : value < 0 ? "−" : "") + Math.abs(value) + t(" dB", " дБ");
            }

            private float left() {
                return dp(28);
            }

            private float track() {
                return Math.max(1, getWidth() - 2 * left());
            }

            private void move(int value) {
                final int limited = Math.max(-MOST, Math.min(MOST, value));
                if (limited == values[band]) return;
                final int[] chosen = values.clone();
                chosen[band] = limited;
                set(chosen);
                if (limited == 0) performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                invalidate();
                changed.run();
            }

            private void moveTo(float x) {
                move(Math.round((x - left()) / track() * 2 * MOST) - MOST);
            }

            @Override
            public boolean onTouchEvent(MotionEvent event) {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        startX = event.getX();
                        startY = event.getY();
                        dragging = false;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        // a finger that goes up or down scrolls the page
                        if (!dragging && Math.abs(event.getX() - startX) > slop && Math.abs(event.getX() - startX) > Math.abs(event.getY() - startY)) {
                            dragging = true;
                            getParent().requestDisallowInterceptTouchEvent(true);
                        }
                        if (dragging) moveTo(event.getX());
                        return true;
                    case MotionEvent.ACTION_UP:
                        if (!dragging) moveTo(event.getX());
                        dragging = false;
                        return true;
                    case MotionEvent.ACTION_CANCEL:
                        dragging = false;
                        return true;
                    default:
                        return true;
                }
            }

            @Override
            protected void onDraw(Canvas canvas) {
                final int accent = Theme.getColor(Theme.key_windowBackgroundWhiteBlueText, resources);
                final float left = left(), track = track(), y = dp(44), middle = left + track / 2f, thumb = left + track * (values[band] + MOST) / (2f * MOST);
                final String label = label();
                text.setTypeface(null);
                text.setColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resources));
                canvas.drawText(getContentDescription().toString(), dp(18), dp(22), text);
                text.setTypeface(AndroidUtilities.bold());
                text.setColor(values[band] == 0 ? Theme.getColor(Theme.key_windowBackgroundWhiteGrayText2, resources) : accent);
                canvas.drawText(label, getWidth() - dp(18) - text.measureText(label), dp(22), text);
                paint.setStrokeWidth(dpf2(3));
                paint.setColor(Theme.getColor(Theme.key_switchTrack, resources));
                canvas.drawLine(left, y, left + track, y, paint);
                canvas.drawLine(middle, y - dp(5), middle, y + dp(5), paint);
                paint.setColor(accent);
                if (values[band] != 0) canvas.drawLine(middle, y, thumb, y, paint);
                canvas.drawCircle(thumb, y, dp(8), paint);
            }

            @Override
            public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo node) {
                super.onInitializeAccessibilityNodeInfo(node);
                node.setClassName("android.widget.SeekBar");
                node.setContentDescription(getContentDescription() + " " + label());
                node.addAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD);
                node.addAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD);
            }

            @Override
            public boolean performAccessibilityAction(int action, Bundle arguments) {
                if (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD || action == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) {
                    move(values[band] + (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD ? 1 : -1));
                    return true;
                }
                return super.performAccessibilityAction(action, arguments);
            }
        }
    }
}
