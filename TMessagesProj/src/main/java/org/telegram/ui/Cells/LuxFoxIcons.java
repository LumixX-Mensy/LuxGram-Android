package org.telegram.ui.Cells;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.text.TextPaint;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;

import androidx.recyclerview.widget.RecyclerView;

import com.radolyn.ayugram.AyuStrings;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.LauncherIconController;

/** The icons of LuxGram, and under them the backgrounds while a fox is chosen. */
@SuppressLint("ViewConstructor")
public class LuxFoxIcons extends LinearLayout {
    private static final int[][] COLORS = {
            {0xFF8E54FF, 0xFF3A0F8F}, {0xFF2C3E8F, 0xFF0D1030}, {0xFF45B6FF, 0xFF0B4FC4},
            {0xFF35E07C, 0xFF04693C}, {0xFFFF6FB5, 0xFFB0126E}, {0xFFFFB03A, 0xFFE04A0B},
            {0xFFFF6A5E, 0xFFA80F1F}, {0xFF2B2D33, 0xFF0B0C0E}, {0xFFFFFFFF, 0xFFE7E9F1}};
    private static final String[][] NAMES = {
            AyuStrings.ICON_VIOLET, AyuStrings.ICON_NIGHT, AyuStrings.ICON_BLUE,
            AyuStrings.ICON_GREEN, AyuStrings.ICON_PINK, AyuStrings.ICON_ORANGE,
            AyuStrings.ICON_RED, AyuStrings.ICON_BLACK, AyuStrings.ICON_WHITE};

    public final AppIconsSelectorCell list;
    private final Dots dots;

    public LuxFoxIcons(Context context, BaseFragment fragment, int account) {
        super(context);
        setOrientation(VERTICAL);
        setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        list = new AppIconsSelectorCell(context, fragment, account);
        addView(list, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        dots = new Dots(context);
        addView(dots, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 68));
        list.setOnIconChanged(this::update);
        update();
    }

    private void update() {
        dots.chosen = list.getEnabledIcon();
        dots.setVisibility(dots.chosen.fox != 0 ? VISIBLE : GONE);
        dots.invalidate();
    }

    /** The place of an icon among the backgrounds of its fox. */
    private static int index(LauncherIconController.LauncherIcon icon) {
        int result = 0;
        for (LauncherIconController.LauncherIcon other : LauncherIconController.LauncherIcon.values()) {
            if (other == icon) {
                return result;
            } else if (other.fox == icon.fox) {
                result++;
            }
        }
        return 0;
    }

    private class Dots extends View {
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final Shader[] shaders = new Shader[COLORS.length];
        private LauncherIconController.LauncherIcon chosen = LauncherIconController.LauncherIcon.DEFAULT;
        private int pressed = -1;

        Dots(Context context) {
            super(context);
            ring.setStyle(Paint.Style.STROKE);
            text.setTextSize(AndroidUtilities.dp(13));
            float r = AndroidUtilities.dp(13);
            for (int i = 0; i < COLORS.length; i++) {
                shaders[i] = new LinearGradient(-r, -r, r, r, COLORS[i][0], COLORS[i][1], Shader.TileMode.CLAMP);
            }
        }

        private float step() {
            return (getWidth() - AndroidUtilities.dp(24)) / (float) COLORS.length;
        }

        private int at(float x) {
            int i = (int) Math.floor((x - AndroidUtilities.dp(12)) / step());
            return i >= 0 && i < COLORS.length ? i : -1;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int now = index(chosen);
            float r = Math.min(AndroidUtilities.dp(13), step() / 2f - AndroidUtilities.dp(4));
            for (int i = 0; i < COLORS.length; i++) {
                canvas.save();
                canvas.translate(AndroidUtilities.dp(12) + step() * (i + 0.5f), AndroidUtilities.dp(18));
                fill.setShader(shaders[i]);
                canvas.drawCircle(0, 0, r, fill);
                ring.setColor(Theme.getColor(i == now ? Theme.key_windowBackgroundWhiteValueText : Theme.key_divider));
                ring.setStrokeWidth(i == now ? AndroidUtilities.dp(2) : Math.max(1, AndroidUtilities.dp(0.7f)));
                canvas.drawCircle(0, 0, i == now ? r + AndroidUtilities.dp(3) : r, ring);
                canvas.restore();
            }
            text.setColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText));
            String name = AyuStrings.get(AyuStrings.ICON_BACKGROUND) + ": " + AyuStrings.get(NAMES[now]).toLowerCase();
            canvas.drawText(name, AndroidUtilities.dp(18), AndroidUtilities.dp(54), text);
        }

        @SuppressLint("ClickableViewAccessibility")
        @Override
        public boolean onTouchEvent(MotionEvent event) {
            switch (event.getAction()) {
                case MotionEvent.ACTION_DOWN:
                    pressed = event.getY() < AndroidUtilities.dp(40) ? at(event.getX()) : -1;
                    return pressed >= 0;
                case MotionEvent.ACTION_UP:
                    if (pressed >= 0 && pressed == at(event.getX())) {
                        int i = 0;
                        for (LauncherIconController.LauncherIcon icon : LauncherIconController.LauncherIcon.values()) {
                            if (icon.fox == chosen.fox && i++ == pressed) {
                                performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                                list.setFox(icon);
                                break;
                            }
                        }
                    }
                    // fall through
                case MotionEvent.ACTION_CANCEL:
                    pressed = -1;
                    return true;
            }
            return true;
        }
    }
}
