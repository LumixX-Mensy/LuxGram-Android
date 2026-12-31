/*
 * LuxGram. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.os.SystemClock;
import android.util.LongSparseArray;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.LiteMode;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.DialogCell;

import java.util.Random;

/**
 * Snow that falls over the list of chats and stays lying on the rows until a finger wipes it away. The flakes are a view of
 * their own, drawn 24 times a second; what lies is drawn by the list itself, so it moves with the rows, and the list is
 * drawn anew for it at most four times a second. When nobody touches the screen both rest.
 */
public class LuxDrifts extends View {

    private static final int COUNT = 40, CELLS = 48, KEEP = 120;
    private static final long REST_AFTER = LuxRest.MOTION_AFTER, LIE_EVERY = 250;

    private final ViewGroup list;
    /** The height of the snow along the upper edge of every chat, in pixels. */
    private final LongSparseArray<float[]> lying = new LongSparseArray<>();
    private final float[] x = new float[COUNT], y = new float[COUNT], size = new float[COUNT], sway = new float[COUNT], push = new float[COUNT];
    private final boolean[] falling = new boolean[COUNT];
    private final Random random = new Random();
    private final Paint flake = new Paint(Paint.ANTI_ALIAS_FLAG), heap = new Paint(Paint.ANTI_ALIAS_FLAG), edge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final int[] at = new int[2], listAt = new int[2];
    private long lastFrame, lastTouch = SystemClock.uptimeMillis(), lastLaid;
    private float touchX, touchY;
    private boolean scheduled, changed, dark, painted;

    private final Runnable frame = () -> {
        scheduled = false;
        invalidate();
    };

    public LuxDrifts(Context context, ViewGroup list) {
        super(context);
        this.list = list;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        setClickable(false);
        setFocusable(false);
        heap.setStyle(Paint.Style.FILL);
        edge.setStyle(Paint.Style.STROKE);
        edge.setStrokeWidth(dpf2(0.8f));
        edge.setStrokeJoin(Paint.Join.ROUND);
    }

    private static boolean snows() {
        return ExtraOption.DRIFTS.on && !LiteMode.isPowerSaverApplied();
    }

    private static float most() {
        return dpf2(9);
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        removeCallbacks(frame);
        scheduled = false;
        lastFrame = 0;
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) wake();
    }

    @Override
    protected void onVisibilityChanged(View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        if (visibility == VISIBLE) wake();
    }

    private void wake() {
        lastTouch = SystemClock.uptimeMillis();
        if (!scheduled && snows()) invalidate();
    }

    private void start(int i, boolean anywhere) {
        final float near = random.nextFloat();
        size[i] = dpf2(1.2f + 1.9f * near * near);
        x[i] = random.nextFloat() * getWidth();
        y[i] = anywhere ? random.nextFloat() * getHeight() : -random.nextFloat() * dp(50);
        sway[i] = random.nextFloat() * 6.28f;
        push[i] = 0;
        falling[i] = true;
    }

    private void paints() {
        final boolean now = ColorUtils.calculateLuminance(Theme.getColor(Theme.key_windowBackgroundWhite)) < 0.4;
        if (painted && now == dark) return;
        painted = true;
        dark = now;
        // on a white list white snow is seen by its blue shade only
        flake.setColor(dark ? 0xE6FFFFFF : 0xFFA9C8EA);
        heap.setShader(new LinearGradient(0, -most(), 0, dpf2(1.5f), dark ? 0xFFFFFFFF : 0xFFF4F9FF, dark ? 0xFFBFD3EA : 0xFFBDD6F0, Shader.TileMode.CLAMP));
        edge.setColor(dark ? 0x40FFFFFF : 0xFF9DBFE3);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (!snows() || getWidth() == 0 || !hasWindowFocus()) {
            lastFrame = 0;
            return;
        }
        final long now = SystemClock.uptimeMillis();
        final boolean first = lastFrame == 0, resting = now - lastTouch > REST_AFTER;
        final float seconds = first ? 0 : Math.min(0.1f, (now - lastFrame) / 1000f);
        lastFrame = now;
        paints();
        getLocationInWindow(at);
        list.getLocationInWindow(listAt);
        final float shift = listAt[1] - at[1];
        boolean any = false;
        for (int i = 0; i < COUNT; i++) {
            if (first && !falling[i]) start(i, true);
            if (!falling[i]) {
                if (resting) continue;
                start(i, false);
            }
            final float near = size[i] / dpf2(3.1f), before = y[i];
            sway[i] += seconds * (0.8f + near);
            y[i] += seconds * dpf2(42 + 64 * near);
            x[i] += seconds * (dpf2(13) * (float) Math.sin(sway[i]) + push[i]);
            push[i] *= 0.93f;
            if (y[i] > getHeight() + size[i] || land(x[i], before - shift, y[i] - shift, size[i])) {
                falling[i] = false;
                any |= !resting;
                continue;
            }
            any = true;
            canvas.drawCircle(x[i], y[i], size[i], flake);
        }
        if (changed && now - lastLaid >= LIE_EVERY) {
            changed = false;
            lastLaid = now;
            list.invalidate();
        }
        if (any && !scheduled) {
            scheduled = true;
            postDelayed(frame, LuxRest.untilStep());
        }
    }

    /** Every third flake that crosses the upper edge of a row stays there. */
    private boolean land(float atX, float from, float to, float radius) {
        if (to <= 0) return false;
        for (int i = 0, count = list.getChildCount(); i < count; i++) {
            final View row = list.getChildAt(i);
            if (!(row instanceof DialogCell) || row.getY() < from || row.getY() >= to) continue;
            if (random.nextInt(3) != 0) return false;
            final float[] heights = of((DialogCell) row);
            final int cell = cell(atX, row.getWidth());
            final float more = radius * 0.75f;
            for (int k = -2; k <= 2; k++) {
                if (cell + k < 0 || cell + k >= CELLS) continue;
                final float full = most() * (0.72f + 0.28f * (float) Math.sin((cell + k) * 0.9f + ((DialogCell) row).getDialogId() % 7));
                heights[cell + k] = Math.min(Math.max(full, heights[cell + k]), heights[cell + k] + more * (1 - Math.abs(k) * 0.3f));
            }
            changed = true;
            return true;
        }
        return false;
    }

    private float[] of(DialogCell row) {
        float[] heights = lying.get(row.getDialogId());
        if (heights == null) {
            if (lying.size() > KEEP) lying.clear();
            lying.put(row.getDialogId(), heights = new float[CELLS]);
        }
        return heights;
    }

    private static int cell(float x, int width) {
        return Math.max(0, Math.min(CELLS - 1, (int) (x / Math.max(1, width) * CELLS)));
    }

    /** Called by the list when it has drawn its rows. */
    public void drawLying(Canvas canvas) {
        if (!ExtraOption.DRIFTS.on || lying.size() == 0) return;
        paints();
        for (int i = 0, count = list.getChildCount(); i < count; i++) {
            final View row = list.getChildAt(i);
            if (!(row instanceof DialogCell)) continue;
            final float[] heights = lying.get(((DialogCell) row).getDialogId());
            if (heights == null) continue;
            final float step = row.getWidth() / (float) (CELLS - 1);
            canvas.save();
            canvas.translate(row.getX(), row.getY());
            int cell = 0;
            while (cell < CELLS) {
                if (heights[cell] < 1) {
                    cell++;
                    continue;
                }
                int end = cell;
                while (end + 1 < CELLS && heights[end + 1] >= 1) end++;
                float px = (cell - 0.7f) * step, py = 0;
                path.rewind();
                path.moveTo(px, 0);
                for (int k = cell; k <= end + 1; k++) {
                    final float nx = k <= end ? k * step : (end + 0.7f) * step, ny = k <= end ? -heights[k] : 0;
                    path.quadTo(px, py, (px + nx) / 2, (py + ny) / 2);
                    px = nx;
                    py = ny;
                }
                path.lineTo(px, py);
                canvas.drawPath(path, edge);
                path.lineTo(px, dpf2(1.5f));
                path.lineTo((cell - 0.7f) * step, dpf2(1.5f));
                path.close();
                canvas.drawPath(path, heap);
                cell = end + 1;
            }
            canvas.restore();
        }
    }

    /** Every touch of the list, in its coordinates: the finger wipes what it passes. */
    public void touched(MotionEvent e) {
        if (!ExtraOption.DRIFTS.on) return;
        wake();
        final int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            touchX = e.getX();
            touchY = e.getY();
        } else if (action == MotionEvent.ACTION_MOVE) {
            final float dx = e.getX() - touchX, dy = e.getY() - touchY;
            final int steps = Math.max(1, (int) (Math.max(Math.abs(dx), Math.abs(dy)) / dp(12)));
            boolean wiped = false;
            for (int i = 1; i <= steps; i++) {
                wiped |= wipe(touchX + dx * i / steps, touchY + dy * i / steps, dx);
            }
            touchX = e.getX();
            touchY = e.getY();
            if (wiped) list.invalidate();
        }
    }

    private boolean wipe(float atX, float atY, float dx) {
        boolean wiped = false;
        for (int i = 0, count = list.getChildCount(); i < count; i++) {
            final View row = list.getChildAt(i);
            if (!(row instanceof DialogCell) || Math.abs(row.getY() - dp(4) - atY) > dp(26)) continue;
            final float[] heights = lying.get(((DialogCell) row).getDialogId());
            if (heights == null) continue;
            float gone = 0;
            for (int k = cell(atX - dp(20), row.getWidth()), end = cell(atX + dp(20), row.getWidth()); k <= end; k++) {
                gone += heights[k];
                heights[k] = 0;
            }
            if (gone < 1) continue;
            wiped = true;
            // some of it flies away from under the finger
            for (int thrown = 0, k = 0; k < COUNT && thrown < 3 && gone > dp(5); k++) {
                if (falling[k] && y[k] > 0 && random.nextInt(4) != 0) continue;
                start(k, false);
                x[k] = atX + (random.nextFloat() - 0.5f) * dp(30);
                y[k] = row.getY() + listAt[1] - at[1] + dp(1);
                push[k] = Math.signum(dx) * dpf2(60 + 80 * random.nextFloat());
                thrown++;
            }
        }
        return wiped;
    }
}
