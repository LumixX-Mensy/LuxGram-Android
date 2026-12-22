/*
 * LuxGram. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.R;

import static org.telegram.messenger.AndroidUtilities.dp;

/** What the ghost hides now, next to its switch: not online (a spy), not typing (a crossed pen), not reading (a crossed eye). */
public final class LuxGhostIcons extends Drawable {

    private static final int SIDE = 19, GAP = 8, EDGE = 10;

    private final Drawable online, typing, read;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int color;

    public LuxGhostIcons(Context context) {
        online = icon(context, R.drawable.lux_ghost_online);
        typing = icon(context, R.drawable.lux_ghost_typing);
        read = icon(context, R.drawable.lux_ghost_read);
    }

    private static Drawable icon(Context context, int id) {
        return ContextCompat.getDrawable(context, id).mutate();
    }

    public void setColor(int value) {
        if (color == value) return;
        color = value;
        final ColorFilter filter = new PorterDuffColorFilter(value, PorterDuff.Mode.SRC_IN);
        online.setColorFilter(filter);
        typing.setColorFilter(filter);
        read.setColorFilter(filter);
        paint.setColor(ColorUtils.setAlphaComponent(value, 0x1C));
        invalidateSelf();
    }

    /** How many functions are hidden now; with none there is nothing to show. */
    public static int count() {
        return (AyuConfig.sendOnlinePackets ? 0 : 1) + (AyuConfig.sendUploadProgress ? 0 : 1) + (AyuConfig.sendReadPackets ? 0 : 1);
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        final Rect bounds = getBounds();
        canvas.drawRoundRect(bounds.left, bounds.top, bounds.right, bounds.bottom, bounds.height() / 2f, bounds.height() / 2f, paint);
        int x = bounds.left + dp(EDGE);
        if (!AyuConfig.sendOnlinePackets) x = draw(canvas, online, x);
        if (!AyuConfig.sendUploadProgress) x = draw(canvas, typing, x);
        if (!AyuConfig.sendReadPackets) draw(canvas, read, x);
    }

    private int draw(Canvas canvas, Drawable icon, int x) {
        final int top = getBounds().centerY() - dp(SIDE) / 2;
        icon.setBounds(x, top, x + dp(SIDE), top + dp(SIDE));
        icon.draw(canvas);
        return x + dp(SIDE) + dp(GAP);
    }

    @Override
    public int getIntrinsicWidth() {
        final int count = count();
        return count == 0 ? 0 : dp(EDGE) * 2 + dp(SIDE) * count + dp(GAP) * (count - 1);
    }

    @Override
    public int getIntrinsicHeight() {
        return dp(AyuGhostSwitch.HEIGHT);
    }

    /** The same icons next to the title that the main screen draws while somebody has stories. */
    @SuppressLint("ViewConstructor")
    public static final class Row extends View {

        private final LuxGhostIcons icons;

        public Row(Context context) {
            super(context);
            icons = new LuxGhostIcons(context);
        }

        public void setColor(int value) {
            icons.setColor(value);
            invalidate();
        }

        /** The settings of the ghost may have changed. */
        public void update() {
            if (getMeasuredWidth() != icons.getIntrinsicWidth()) {
                AndroidUtilities.runOnUIThread(this::requestLayout);
            }
            invalidate();
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            setMeasuredDimension(icons.getIntrinsicWidth(), dp(44));
        }

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            if (count() == 0) return;
            final int height = icons.getIntrinsicHeight(), top = (getHeight() - height) / 2;
            icons.setBounds(0, top, icons.getIntrinsicWidth(), top + height);
            icons.draw(canvas);
        }
    }

    @Override public void setAlpha(int alpha) {}
    @Override public void setColorFilter(@Nullable ColorFilter colorFilter) {}
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
