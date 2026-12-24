/*
 * LuxGram. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.R;

import java.util.ArrayList;

/**
 * Santa flies over the screen in his sleigh and pulls an arc by the hand. Everything here is known from the time alone, and everything is
 * measured in units: 360 of them are the width of a phone. The drawing itself is in res/raw/lux_santa.txt, the same for all versions of LuxGram.
 */
final class LuxSanta {

    /** In seconds: when he is gone, and when the last snow has fallen. */
    static final float DONE = 0.94f, ALL = 1.3f;
    /** The hand of Santa pulls the middle of the arc over the whole height of the screen: the ends of it stay behind. */
    private static final float START = -236, RISE = 0.13f, SAG = 175, GALLOP = 5.2f, BIG = 1.12f, TUG = 0.6f, PULL = 3;
    /** Two pairs of deer: how far ahead, how high, and at which moment of a leap. */
    private static final float[][] TEAM = {{62, 0, 0}, {113, -3, 0.16f}};
    private static final int RATE = 760, FLAKES = 54;

    private final float w, h, end, speed;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint puff = new Paint(Paint.ANTI_ALIAS_FLAG), speck = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final Shape[] near, far, red, dark, santa;
    private final ArrayList<float[]> trail = new ArrayList<>();
    private final float[] point = new float[2];

    /** Where the hand is at the moment, how far the ends of the arc are behind it, and which part of the way is done. */
    float handX, handY, sag, done;
    private float x, y, angle, sin, cos;

    LuxSanta(float w, float h) {
        this.w = w;
        this.h = h;
        end = w + 262;
        speed = (end - START) / DONE;
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeJoin(Paint.Join.ROUND);
        puff.setShader(new RadialGradient(0, 0, 1, new int[]{0xF2FFFFFF, 0x8CE2F0FF, 0x00C8E1FF}, new float[]{0, 0.45f, 1}, Shader.TileMode.CLAMP));
        speck.setShader(new RadialGradient(0, 0, 1, new int[]{0xFFFFFFFF, 0xFFF6FBFF, 0x9EBEDCFA, 0x0096C3F0}, new float[]{0, 0.3f, 0.6f, 1}, Shader.TileMode.CLAMP));
        final String all = AndroidUtilities.readRes(R.raw.lux_santa);
        near = shapes(all, "deer", 0xFFA5693A, 0xFF7D4B27, 0xFFE9CB97);
        far = shapes(all, "deer", 0xFF7A4D2B, 0xFF5E3A20, 0xFFC9A676);
        red = shapes(all, "red", 0, 0, 0);
        dark = shapes(all, "dark", 0, 0, 0);
        santa = shapes(all, "santa", 0, 0, 0);
        for (int i = 0; i < RATE * 0.75f; i++) { // the snow that flies up from the hooves and from under the sleigh
            final float t = i / (float) RATE;
            sleigh(t);
            if (x - 70 > w) {
                break;
            }
            if (rnd(i, 1) < 0.42f) {
                at(TEAM[i % 2][0] - 14 + 30 * rnd(i, 2), TEAM[i % 2][1] + 24);
            } else {
                at(-36 + 34 * rnd(i, 2), 24);
            }
            final float size = rnd(i, 6);
            trail.add(new float[]{t, point[0], point[1], 40 - 190 * rnd(i, 3), -70 + 120 * rnd(i, 4), 0.3f + 0.55f * rnd(i, 5), 1.1f + 2.3f * size * size, rnd(i, 7) < 0.13f ? 1 : 0, rnd(i, 8)});
        }
    }

    static float part(float value) {
        return Math.max(0, Math.min(1, value));
    }

    private static float smooth(float value) {
        value = part(value);
        return value * value * (3 - 2 * value);
    }

    private static float mix(float a, float b, float k) {
        return a + (b - a) * k;
    }

    /** Always the same for a number, but not in a row. */
    private static float rnd(int i, int k) {
        final double value = Math.sin(i * 127.1 + k * 311.7) * 43758.5453;
        return (float) (value - Math.floor(value));
    }

    private static float wave(float t, float k) {
        return (float) Math.sin((t * GALLOP + k) * 2 * Math.PI);
    }

    /** One speed from the first moment to the last. */
    void course(float t) {
        final float way = START + speed * t;
        handX = way;
        handY = h * 0.60f - (way > 0 ? RISE : 0.1f) * way;
        sag = way > 0 ? SAG * (1 - (float) Math.exp(-way / 235)) : 0;
        done = part(way / end);
    }

    private void sleigh(float t) {
        course(t);
        angle = -0.09f - RISE * smooth(handX / 120) * 0.5f + 0.03f * wave(t, 0.1f);
        x = handX + (51 + 7 * TUG) * BIG;
        y = handY + 6 + 2 * wave(t, 0);
        sin = (float) Math.sin(angle) * BIG;
        cos = (float) Math.cos(angle) * BIG;
    }

    /** A place of the sleigh on the screen. */
    private void at(float px, float py) {
        point[0] = x + px * cos - py * sin;
        point[1] = y + px * sin + py * cos;
    }

    void draw(Canvas canvas, float t) {
        if (t <= 0 || t >= ALL) {
            return;
        }
        drawClouds(canvas, t);
        drawTrail(canvas, t, 1);
        sleigh(t);
        if (x - 60 <= w + 30) {
            drawTeam(canvas, t);
        }
        drawTrail(canvas, t, 0);
        final float seen = smooth(t / 0.15f) * (1 - smooth((t - ALL + 0.4f) / 0.4f));
        for (int i = 0; i < FLAKES; i++) { // a quiet fall over all of it
            final float deep = 0.45f + 0.55f * rnd(i, 13), fy = (rnd(i, 11) * (h + 40) + t * 190 * deep) % (h + 40) - 20, fx = rnd(i, 12) * w + 12 * (float) Math.sin(t * 1.6f + i);
            if (i % 6 != 0) {
                blot(canvas, speck, fx, fy, 4.2f * deep, seen * deep * 0.9f);
            } else {
                flake(canvas, fx, fy, 7 * deep, t + i, 0xB5D6F7, seen * deep * 0.9f);
            }
        }
    }

    private void drawTeam(Canvas canvas, float t) {
        for (float[] d : TEAM) {
            deer(canvas, t, d[0] + 9, d[1] - 8, d[2] + 0.31f, true, false);
        }
        for (float[] d : TEAM) { // the reins
            at(25, -17);
            path.rewind();
            path.moveTo(point[0], point[1]);
            at((25 + d[0] + 18) / 2, d[1] - 8 + 2 * wave(t, 0.3f));
            final float mx = point[0], my = point[1];
            at(d[0] + PULL + 18, d[1] - 9);
            path.quadTo(mx, my, point[0], point[1]);
            line(canvas, 0xFF5C3417, 1.5f);
        }
        canvas.save();
        canvas.translate(x, y);
        canvas.rotate((float) Math.toDegrees(angle));
        canvas.scale(BIG, BIG);
        draw(canvas, santa, 2.4f * wave(t * 1.35f, 0));
        canvas.restore();
        for (float[] d : TEAM) {
            deer(canvas, t, d[0], d[1], d[2], false, d == TEAM[1]);
        }
        // the arm that pulls the arc
        at(-5, -21);
        final float ax = point[0], ay = point[1], hx = handX - (handX > 0 ? 3 : 0), hy = handY - 1;
        final float ex = mix(ax, hx, 0.5f), ey = mix(ay, hy, 0.5f) + 5 * (1 - TUG), kx = mix(ax, hx, 0.8f), ky = mix(ay, hy, 0.8f);
        path.rewind();
        path.moveTo(ax, ay);
        path.quadTo(ex, ey, kx, ky);
        line(canvas, 0xFF8F0F1C, 9.2f);
        line(canvas, 0xFFE2323D, 7.5f);
        path.rewind();
        path.moveTo(kx, ky);
        path.lineTo(mix(ax, hx, 0.86f), mix(ay, hy, 0.86f));
        line(canvas, 0xFFFFFFFF, 9);
        mitten(canvas, hx + 2, hy, 6.2f, 5, (float) Math.toDegrees(Math.atan2(ay - hy, ax - hx)), 0xFF2F7D46, 0.8f);
        mitten(canvas, hx + 1, hy + 3.2f, 3.9f, 2.1f, 28.6f, 0xFF3B9656, 0.6f);
    }

    private void mitten(Canvas canvas, float mx, float my, float rx, float ry, float turn, int color, float width) {
        canvas.save();
        canvas.translate(mx, my);
        canvas.rotate(turn);
        fill.setShader(null);
        fill.setColor(color);
        canvas.drawOval(-rx, -ry, rx, ry, fill);
        stroke.setColor(0xFF1F5A31);
        stroke.setStrokeWidth(width);
        canvas.drawOval(-rx, -ry, rx, ry, stroke);
        canvas.restore();
    }

    private void line(Canvas canvas, int color, float width) {
        stroke.setColor(color);
        stroke.setStrokeWidth(width);
        canvas.drawPath(path, stroke);
    }

    private void deer(Canvas canvas, float t, float dx, float dy, float k, boolean isFar, boolean nose) {
        final float p = (t * GALLOP + k) * 2 * (float) Math.PI, big = isFar ? BIG * 0.93f : BIG;
        final int coat = isFar ? 0xFF7A4D2B : 0xFFA5693A, deep = isFar ? 0xFF5E3A20 : 0xFF7D4B27;
        at(dx + PULL, dy - 3 * Math.abs(wave(t * 0.5f, k / 2)));
        canvas.save();
        canvas.translate(point[0], point[1]);
        canvas.rotate((float) Math.toDegrees(angle + 0.07f * Math.sin(p + 0.8f)));
        canvas.scale(big, big);
        leg(canvas, -14, 4, p + 2.6f, true, deep);
        leg(canvas, 12, 5, p + 0.5f, false, deep);
        draw(canvas, isFar ? far : near, 0);
        draw(canvas, nose ? red : dark, 0);
        leg(canvas, -16, 4, p + 2, true, coat);
        leg(canvas, 15, 5, p - 0.1f, false, coat);
        canvas.restore();
    }

    private void leg(Canvas canvas, float lx, float ly, float step, boolean back, int color) {
        final float lift = Math.max(0, (float) Math.cos(step)), a = 0.85f * (float) Math.sin(step) + (back ? 0.1f : -0.05f), b = a - 1.25f * lift - (back ? 0.12f : 0);
        final float kx = lx + (float) Math.sin(a) * 11, ky = ly + (float) Math.cos(a) * 11, fx = kx + (float) Math.sin(b) * 12, fy = ky + (float) Math.cos(b) * 12;
        stroke.setColor(color);
        stroke.setStrokeWidth(5.4f);
        canvas.drawLine(lx, ly, mix(lx, kx, 0.8f), mix(ly, ky, 0.8f), stroke);
        stroke.setStrokeWidth(3.1f);
        canvas.drawLine(lx, ly, kx, ky, stroke);
        canvas.drawLine(kx, ky, fx, fy, stroke);
        stroke.setColor(0xFF33231A);
        stroke.setStrokeWidth(3.6f);
        canvas.drawLine(mix(kx, fx, 0.86f), mix(ky, fy, 0.86f), fx, fy, stroke);
    }

    /** Two beats in every leap, and with each of them a cloud of snow under the hooves. */
    private void drawClouds(Canvas canvas, float t) {
        for (int j = 0; j / 2 / GALLOP < 0.8f; j++) {
            final float then = j / 2 / GALLOP + (j % 2 == 0 ? 0.01f : 0.075f), age = t - then;
            if (age < 0 || age > 0.45f) {
                continue;
            }
            sleigh(then);
            if (x > w + 20) {
                continue;
            }
            for (int i = 0; i < 4; i++) {
                at(TEAM[i % 2][0] - 12 + 22 * rnd(j * 9 + i, 1), TEAM[i % 2][1] + 24);
                blot(canvas, puff, point[0] - 46 * age, point[1] + 10 * age, 8 + 38 * (float) Math.sqrt(age) * (0.6f + rnd(j * 9 + i, 2)), 0.8f * (float) Math.pow(1 - age / 0.45f, 1.5));
            }
        }
    }

    private void drawTrail(Canvas canvas, float t, int from) {
        for (int i = from; i < trail.size(); i += 2) {
            final float[] p = trail.get(i);
            final float age = t - p[0];
            if (age < 0) {
                break;
            }
            if (age > p[5]) {
                continue;
            }
            final float slow = (1 - (float) Math.exp(-2.2f * age)) / 2.2f, k = age / p[5], alpha = (1 - k * k) * 0.95f;
            final float px = p[1] + p[3] * slow + 5 * (float) Math.sin(age * 5 + p[8] * 6), py = p[2] + p[4] * slow + 90 * age * age;
            if (p[7] == 1) {
                flake(canvas, px, py, p[6] * 2.4f + 2, p[8] * 6 + age * 2, 0xA9CFF5, alpha);
            } else {
                blot(canvas, speck, px, py, p[6] * 1.7f, alpha);
            }
        }
    }

    private void flake(Canvas canvas, float fx, float fy, float r, float turn, int color, float alpha) {
        if (alpha <= 0) {
            return;
        }
        path.rewind();
        for (int i = 0; i < 6; i++) {
            final double a = turn + i * Math.PI / 3;
            final float c = (float) Math.cos(a) * r, s = (float) Math.sin(a) * r;
            path.moveTo(fx, fy);
            path.lineTo(fx + c, fy + s);
            for (int j = -1; j <= 1; j += 2) {
                path.moveTo(fx + c * 0.55f, fy + s * 0.55f);
                path.lineTo(fx + c * 0.55f + (float) Math.cos(a + j * 0.6) * r * 0.36f, fy + s * 0.55f + (float) Math.sin(a + j * 0.6) * r * 0.36f);
            }
        }
        line(canvas, color | (int) (255 * part(alpha)) << 24, Math.max(0.7f, r * 0.11f));
    }

    private static void blot(Canvas canvas, Paint of, float px, float py, float radius, float alpha) {
        if (alpha <= 0 || radius <= 0) {
            return;
        }
        of.setAlpha((int) (255 * part(alpha)));
        canvas.save();
        canvas.translate(px, py);
        canvas.scale(radius, radius);
        canvas.drawCircle(0, 0, 1, of);
        canvas.restore();
    }

    // ---- the drawing out of the file

    private static final class Shape {
        int fill, stroke;
        float width;
        Shader shader;
        String[] steps;
        final Path path = new Path();
        boolean moves;

        void build(float flap) {
            path.rewind();
            int i = 0;
            while (i < steps.length) {
                final String step = steps[i];
                final int count = "ML".contains(step) ? 2 : "C".equals(step) ? 6 : "Q".equals(step) ? 4 : "Z".equals(step) ? 0 : 5;
                final float[] n = new float[6];
                for (int k = 0; k < count; k++) {
                    n[k] = number(steps[i + 1 + k], flap);
                }
                switch (step) {
                    case "M": path.moveTo(n[0], n[1]); break;
                    case "L": path.lineTo(n[0], n[1]); break;
                    case "C": path.cubicTo(n[0], n[1], n[2], n[3], n[4], n[5]); break;
                    case "Q": path.quadTo(n[0], n[1], n[2], n[3]); break;
                    case "Z": path.close(); break;
                    case "R": path.addRoundRect(new RectF(n[0], n[1], n[0] + n[2], n[1] + n[3]), n[4], n[4], Path.Direction.CW); break;
                    case "E": {
                        final Path oval = new Path();
                        oval.addOval(new RectF(-n[2], -n[3], n[2], n[3]), Path.Direction.CW);
                        final android.graphics.Matrix turned = new android.graphics.Matrix();
                        turned.setRotate((float) Math.toDegrees(n[4]));
                        turned.postTranslate(n[0], n[1]);
                        path.addPath(oval, turned);
                        break;
                    }
                }
                i += 1 + count;
            }
        }

        private float number(String text, float flap) {
            final char last = text.charAt(text.length() - 1);
            if (last != 'f' && last != 'g') {
                return Float.parseFloat(text);
            }
            moves = true;
            return Float.parseFloat(text.substring(0, text.length() - 1)) + (last == 'f' ? flap : flap * 0.3f);
        }
    }

    private static Shape[] shapes(String all, String name, int coat, int deep, int horn) {
        final ArrayList<Shape> shapes = new ArrayList<>();
        boolean here = false;
        for (String line : all.split("\n")) {
            line = line.trim();
            if (line.startsWith("= ")) {
                here = line.substring(2).equals(name);
                continue;
            }
            final String[] parts = line.split("\\|");
            if (!here || parts.length != 4) {
                continue;
            }
            final Shape shape = new Shape();
            final String[] paint = parts[0].split(" ");
            if (paint.length == 5 && paint[0].equals("r")) {
                final int color = color(paint[4], coat, deep, horn);
                shape.shader = new RadialGradient(Float.parseFloat(paint[1]), Float.parseFloat(paint[2]), Float.parseFloat(paint[3]), color, color & 0xFFFFFF, Shader.TileMode.CLAMP);
            } else if (paint.length > 4) {
                final int[] colors = new int[paint.length - 4];
                for (int i = 0; i < colors.length; i++) {
                    colors[i] = color(paint[4 + i], coat, deep, horn);
                }
                shape.shader = new LinearGradient(Float.parseFloat(paint[0]), Float.parseFloat(paint[1]), Float.parseFloat(paint[2]), Float.parseFloat(paint[3]), colors, null, Shader.TileMode.CLAMP);
            } else {
                shape.fill = color(paint[0], coat, deep, horn);
            }
            shape.stroke = color(parts[1], coat, deep, horn);
            shape.width = Float.parseFloat(parts[2]);
            shape.steps = parts[3].split(" ");
            shape.build(0);
            shapes.add(shape);
        }
        return shapes.toArray(new Shape[0]);
    }

    private static int color(String text, int coat, int deep, int horn) {
        switch (text) {
            case "-": return 0;
            case "coat": return coat;
            case "deep": return deep;
            case "horn": return horn;
            default: return Color.parseColor(text);
        }
    }

    private void draw(Canvas canvas, Shape[] shapes, float flap) {
        for (Shape shape : shapes) {
            if (shape.moves) {
                shape.build(flap);
            }
            if (shape.shader != null || shape.fill != 0) {
                fill.setColor(shape.fill == 0 ? 0xFF000000 : shape.fill);
                fill.setShader(shape.shader);
                canvas.drawPath(shape.path, fill);
            }
            if (shape.stroke != 0) {
                stroke.setColor(shape.stroke);
                stroke.setStrokeWidth(shape.width);
                canvas.drawPath(shape.path, stroke);
            }
        }
    }
}
