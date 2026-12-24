/*
 * LuxGram. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.RuntimeShader;
import android.os.Build;
import android.view.View;
import android.view.animation.AnimationUtils;

import androidx.annotation.RequiresApi;
import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.Theme;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;
import static org.telegram.messenger.AndroidUtilities.lerp;

/**
 * The drop of liquid glass on the tab bar; without the glass the plain mark, which goes with the finger in the same way. At rest it is the plain mark of the chosen tab and nothing is drawn here. When
 * a finger drags it or another tab is chosen, it rises, runs there on a spring, gets longer with the speed and shows the
 * bar under it enlarged and bent at the edge. Between two touches it costs nothing.
 */
public final class LuxLens {

    /** How wide the mark is at this place of the bar. */
    public interface Width {
        float at(float x);
    }

    private static final float REST = 0.09f;

    private final View host;
    private final Width width;
    private final Runnable settled;

    private float x, speed, target;
    /** 0: the flat mark, 1: a drop above the bar; it swings a little past both. */
    private float lift, liftSpeed;
    private boolean held, moving;
    private long last;

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), edge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final Path hole = new Path();
    private Object glass;
    private boolean noGlass;

    public LuxLens(View host, Width width, Runnable settled) {
        this.host = host;
        this.width = width;
        this.settled = settled;
        edge.setStyle(Paint.Style.STROKE);
    }

    public boolean isMoving() {
        return moving;
    }

    /** A finger took the mark that is at this place. */
    public void take(float from) {
        if (!moving) {
            x = target = from;
            speed = lift = liftSpeed = 0;
            last = 0;
            moving = true;
        }
        held = true;
        host.invalidate();
    }

    public void follow(float to) {
        target = to;
        host.invalidate();
    }

    /** It goes to this place by itself and lies down there. */
    public void release(float to) {
        held = false;
        target = to;
        host.invalidate();
    }

    private void step() {
        final long now = AnimationUtils.currentAnimationTimeMillis();
        float left = last == 0 ? 0.008f : Math.min(0.05f, (now - last) / 1000f);
        last = now;
        final float hard = held ? 1100 : 340, brake = 2 * (float) Math.sqrt(hard) * (held ? 0.95f : 0.74f);
        while (left > 0) {
            final float part = Math.min(left, 0.004f);
            left -= part;
            speed += ((target - x) * hard - speed * brake) * part;
            x += speed * part;
            final float goal = held || Math.abs(target - x) > dp(9) ? 1 : 0;
            liftSpeed += ((goal - lift) * 460 - liftSpeed * 27) * part;
            lift += liftSpeed * part;
        }
        if (!held && Math.abs(target - x) < 0.5f && Math.abs(speed) < dp(4) && Math.abs(lift) < 0.012f && Math.abs(liftSpeed) < 0.15f) {
            moving = false;
        }
    }

    /**
     * @param top   the place of the flat mark
     * @param tabs  draws the tabs without the mark
     * @param under draws the bar and its tabs, the picture for the glass
     */
    public void draw(Canvas canvas, float top, float bottom, int color, Utilities.Callback<Canvas> tabs, Utilities.Callback<Canvas> under) {
        if (!moving) {
            return;
        }
        step();
        final float up = Math.max(0, Math.min(1.15f, lift)), bright = Math.min(1, up);
        final float stretch = Math.min(0.30f, Math.abs(speed) / dp(3600));
        final boolean flat = !LuxLiquid.on();
        final float h = (bottom - top + dp(flat ? 2 : 9) * lift) * (1 - (flat ? 0.12f : 0.32f) * stretch);
        final float w = Math.max(h, (width.at(x) + dp(flat ? 5 : 12) * lift) * (1 + stretch));
        final float y = (top + bottom) / 2;
        final int tint = ColorUtils.blendARGB(Theme.multAlpha(color, REST), 0x14FFFFFF, bright);

        boolean drawn = false;
        if (Build.VERSION.SDK_INT >= 33 && !flat && !noGlass && canvas.isHardwareAccelerated()) {
            try {
                if (glass == null) {
                    glass = new Glass();
                }
                ((Glass) glass).record(x, y, w / 2, h / 2, up, bright, tint, under);
                drawn = true;
            } catch (Throwable e) { // a phone that does not take the shader: the plain drop is still there
                noGlass = true;
                FileLog.e(e);
            }
        }
        rect.set(x - w / 2, y - h / 2, x + w / 2, y + h / 2);
        if (drawn) {
            // what the glass shows moved must not be seen under it at its old place as well
            hole.rewind();
            hole.addRoundRect(rect, h / 2, h / 2, Path.Direction.CW);
            canvas.save();
            canvas.clipOutPath(hole);
            tabs.run(canvas);
            canvas.restore();
            ((Glass) glass).draw(canvas);
        } else {
            fill.setColor(ColorUtils.blendARGB(Theme.multAlpha(color, REST), Theme.multAlpha(color, REST * 1.8f), bright));
            canvas.drawRoundRect(rect, h / 2, h / 2, fill);
            final float line = dpf2(1);
            rect.inset(line / 2, line / 2);
            edge.setStrokeWidth(line);
            if (!flat) {
                edge.setColor(ColorUtils.setAlphaComponent(Color.WHITE, (int) (0x8C * bright)));
                canvas.drawRoundRect(rect, h / 2, h / 2, edge);
            }
            tabs.run(canvas);
        }

        if (moving) {
            host.postInvalidateOnAnimation();
        } else {
            host.post(() -> {
                if (!moving) {
                    settled.run();
                }
            });
        }
    }

    @RequiresApi(33)
    private static final class Glass {

        private final RenderNode node = new RenderNode("LuxLens");
        private final RuntimeShader shader = new RuntimeShader(AndroidUtilities.readRes(R.raw.lux_lens));

        private int left, top;

        void record(float x, float y, float halfWidth, float halfHeight, float up, float bright, int tint, Utilities.Callback<Canvas> under) {
            final float bend = dpf2(15) * up;
            final int margin = (int) Math.ceil(bend * 1.2f) + 2;
            left = (int) Math.floor(x - halfWidth) - margin;
            top = (int) Math.floor(y - halfHeight) - margin;
            final int w = (int) Math.ceil(x + halfWidth) + margin - left, h = (int) Math.ceil(y + halfHeight) + margin - top;

            shader.setFloatUniform("center", x - left, y - top);
            shader.setFloatUniform("extent", halfWidth, halfHeight);
            shader.setFloatUniform("depth", Math.max(1, Math.min(dpf2(15), halfHeight * 0.7f)));
            shader.setFloatUniform("bend", bend);
            shader.setFloatUniform("zoom", lerp(1f, 1.13f, up));
            shader.setFloatUniform("spread", 0.16f);
            shader.setFloatUniform("shine", bright);
            final float alpha = Color.alpha(tint) / 255f;
            shader.setFloatUniform("tint", Color.red(tint) / 255f * alpha, Color.green(tint) / 255f * alpha, Color.blue(tint) / 255f * alpha, alpha);

            node.setPosition(0, 0, w, h);
            node.setRenderEffect(RenderEffect.createRuntimeShaderEffect(shader, "img"));
            final Canvas inside = node.beginRecording(w, h);
            try {
                inside.translate(-left, -top);
                under.run(inside);
            } finally {
                node.endRecording();
            }
        }

        void draw(Canvas canvas) {
            canvas.save();
            canvas.translate(left, top);
            canvas.drawRenderNode(node);
            canvas.restore();
        }
    }
}
