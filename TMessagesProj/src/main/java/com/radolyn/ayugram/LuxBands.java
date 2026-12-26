/*
 * LuxGram. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

import java.nio.ByteBuffer;

/**
 * Three bands of a 16-bit sound: low, middle and high tones, each louder or quieter by some decibels. A limiter keeps
 * what became too loud from crackling. Knows nothing of Android, so tools/tests/equalizer measures the very same code.
 */
public final class LuxBands {

    /** Under the first one are the low tones of a voice, around the second its words, over the third the hissing sounds. */
    private static final double LOW = 220, MIDDLE = 1600, HIGH = 4500;
    /** The sound changes in small steps, so that a moved slider does not click. */
    private static final int STEP = 48;
    /** So many steps after all bands came back to zero the filters have nothing left of what sounded before. */
    private static final int QUIET_STEPS = 200;
    private static final float DECIBELS_PER_STEP = 0.1f, LOUDEST = 0.93f * 32768f;

    private final int channels, rate;
    private final float[] now = new float[3];
    private final double[][] filters = new double[3][5];
    private final double[][] memory;
    private final float[] frame;
    private final float release;
    private float limit = 1f;
    private int still = QUIET_STEPS;

    public LuxBands(int rate, int channels, float low, float middle, float high) {
        this.rate = rate;
        this.channels = channels;
        memory = new double[3 * channels][2];
        frame = new float[channels];
        release = (float) (1 - Math.exp(-1 / (0.15 * rate)));
        now[0] = low;
        now[1] = middle;
        now[2] = high;
        tune();
    }

    private void tune() {
        // the cookbook of Robert Bristow-Johnson
        for (int i = 0; i < 3; i++) {
            final double a = Math.pow(10, now[i] / 40);
            final double w = 2 * Math.PI * Math.min(i == 0 ? LOW : i == 1 ? MIDDLE : HIGH, rate * 0.4) / rate, cos = Math.cos(w);
            final double b0, b1, b2, a0, a1, a2;
            if (i == 1) {
                final double alpha = Math.sin(w) / (2 * 0.7);
                b0 = 1 + alpha * a;
                b1 = a1 = -2 * cos;
                b2 = 1 - alpha * a;
                a0 = 1 + alpha / a;
                a2 = 1 - alpha / a;
            } else {
                final double root = 2 * Math.sqrt(a) * Math.sin(w) / Math.sqrt(2), side = i == 0 ? 1 : -1;
                b0 = a * ((a + 1) - side * (a - 1) * cos + root);
                b1 = side * 2 * a * ((a - 1) - side * (a + 1) * cos);
                b2 = a * ((a + 1) - side * (a - 1) * cos - root);
                a0 = (a + 1) + side * (a - 1) * cos + root;
                a1 = -side * 2 * ((a - 1) + side * (a + 1) * cos);
                a2 = (a + 1) + side * (a - 1) * cos - root;
            }
            filters[i][0] = b0 / a0;
            filters[i][1] = b1 / a0;
            filters[i][2] = b2 / a0;
            filters[i][3] = a1 / a0;
            filters[i][4] = a2 / a0;
        }
    }

    private boolean approach(int band, float target) {
        final float distance = target - now[band];
        if (distance == 0) return false;
        now[band] = Math.abs(distance) <= DECIBELS_PER_STEP ? target : now[band] + Math.signum(distance) * DECIBELS_PER_STEP;
        return true;
    }

    /** Takes everything from one buffer into the other; both have the byte order of the device. */
    public void process(ByteBuffer from, ByteBuffer to, float low, float middle, float high) {
        while (from.remaining() >= 2 * channels) {
            final int count = Math.min(STEP, from.remaining() / (2 * channels));
            if (approach(0, low) | approach(1, middle) | approach(2, high)) tune();
            if (now[0] != 0 || now[1] != 0 || now[2] != 0) still = 0;
            else if (still < QUIET_STEPS) still++;
            final boolean plain = still == QUIET_STEPS && limit > 0.9999f;
            if (plain) {
                for (int i = 0; i < count * channels; i++) to.putShort(from.getShort());
                continue;
            }
            for (int i = 0; i < count; i++) {
                float peak = 0;
                for (int c = 0; c < channels; c++) {
                    double value = from.getShort();
                    for (int band = 0; band < 3; band++) {
                        final double[] f = filters[band], m = memory[band * channels + c];
                        final double out = f[0] * value + m[0];
                        m[0] = f[1] * value - f[3] * out + m[1];
                        m[1] = f[2] * value - f[4] * out;
                        value = out;
                    }
                    frame[c] = (float) value;
                    peak = Math.max(peak, Math.abs(frame[c]));
                }
                limit += (1f - limit) * release;
                if (peak * limit > LOUDEST) limit = LOUDEST / peak;
                for (int c = 0; c < channels; c++) {
                    to.putShort((short) Math.round(frame[c] * limit));
                }
            }
        }
    }
}
