/*
 * LuxGram. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

/** What the encoder really gives while a video message is being recorded: frames and bits of the last two seconds. */
public final class LuxRecordMeter {

    private static final int SIZE = 256; // more than two seconds at 60 frames
    private static final long WINDOW_US = 2_000_000, ENOUGH_US = 700_000;

    private static final long[] times = new long[SIZE];
    private static final int[] sizes = new int[SIZE];
    private static int count;
    /** everything that has been put into the file: the picture, the sound and what the file needs to list them */
    private static long total;

    /** The camera driver or the gyroscope steadies the picture now; checked by the answer of the camera, not by the setting. */
    public static volatile boolean steady;

    private static final int LONGEST_S = 60, SPEND_S = 8, SOUND_BITS = 170_000, EVEN_BITS = 1_100_000, LEAST_BITS = 300_000;

    /** How big the file may become, 0 when it does not matter. */
    public static volatile long limit;

    private LuxRecordMeter() {}

    /**
     * The bitrate that keeps the whole minute within the limit, so nothing has to be encoded again before sending.
     * A short recording gets nearly all of what was chosen, a long one gets less towards its end.
     */
    public static int allowed(int chosen, long recordedUs) {
        final long most = limit;
        return most <= 0 ? chosen : allowed(chosen, most, total(), recordedUs / 1e6);
    }

    static int allowed(int chosen, long most, long written, double seconds) {
        // EVEN_BITS are kept back for every second to come, what is left above them is spent early: a minute ends as sharp as it
        // is in the middle (measured on the phone with tools/tests/rate)
        final double left = Math.max(1, LONGEST_S - seconds);
        final double spare = (most * 0.95 - written) * 8 - (EVEN_BITS + SOUND_BITS) * left;
        final double bits = EVEN_BITS + spare / Math.min(spare > 0 ? SPEND_S : 15, left);
        return (int) Math.min(chosen, Math.max(LEAST_BITS, bits));
    }

    public static synchronized void reset() {
        count = 0;
        total = 0;
        steady = false;
    }

    /** One encoded frame, called by the thread of the encoder. */
    public static synchronized void frame(long timeUs, int bytes) {
        final long gap = count == 0 ? 0 : timeUs - times[(count - 1) % SIZE];
        if (count > 0 && (gap <= 0 || gap > 500_000)) count = 0; // a new piece after a pause
        times[count % SIZE] = timeUs;
        sizes[count % SIZE] = bytes;
        count++;
    }

    /** One piece of the picture or of the sound has gone into the file. */
    public static synchronized void written(int bytes) {
        total += bytes + 24;
    }

    /** How big the file is by now. */
    public static synchronized long total() {
        return total;
    }

    /** Frames per second and bits per second, or null while there is too little to judge. */
    public static synchronized float[] read() {
        if (count < 2) return null;
        final long last = times[(count - 1) % SIZE];
        long first = last, bytes = 0;
        int frames = 0;
        for (int i = count - 1; i >= Math.max(0, count - SIZE) && last - times[i % SIZE] <= WINDOW_US; i--) {
            first = times[i % SIZE];
            bytes += sizes[i % SIZE];
            frames++;
        }
        final long span = last - first;
        if (span < ENOUGH_US) return null;
        final float seconds = span / 1_000_000f * frames / (frames - 1); // the last frame lasts too
        return new float[]{frames / seconds, bytes * 8 / seconds};
    }
}
