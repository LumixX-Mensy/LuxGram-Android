/*
 * LuxGram. Licensed under GNU GPL v. 2 or later.
 */
package org.telegram.utils.recorder.round;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * Telegram keeps a video round only while it follows two rules, both written in TDLib: the
 * declared side is at most 640 and the file is at most 12 MB. It must also be uploaded as a small
 * file, although other files become "big" after 10 MB. The real picture must not be larger than
 * 640 either: the server answers with messageMediaUnsupported then. A short recording goes as it is; a longer one is encoded once more, with
 * exactly the bitrate that fills the 12 MB.
 */
public final class RoundVideoFitter {

    public static final long SERVER_LIMIT = 12L * 1024 * 1024;
    public static final int MAXIMUM_DECLARED_SIDE = 640;
    /** Checked with RoundVideoProbe: 640 stays round at 10.7 MB, 720 is refused at any size. */
    private static final int MAXIMUM_REAL_SIDE = 640;

    private static final long SAFE_SIZE = SERVER_LIMIT - 96 * 1024;
    private static final int MINIMUM_SIDE = 480;
    private static final int MAXIMUM_PASSES = 3;
    private static final String SIZE_LIMIT_KEY = "roundSizeLimit";
    private static final String SIDE_LIMIT_KEY = "roundSideLimit2";

    public interface Cancellation {
        boolean isCanceled();
    }

    private RoundVideoFitter() {}

    public static boolean isNeeded(long fileSize, int side) {
        return fileSize > getSizeLimit() || side > getSideLimit();
    }

    /** LuxGram: about how much of a recording of this size is sent as a round video. */
    public static long sentSize(long recorded) {
        return Math.min(recorded, getSizeLimit());
    }

    /** The largest file, SAFE_SIZE unless RoundVideoProbe has found that the server takes less. */
    private static long getSizeLimit() {
        return Math.min(SAFE_SIZE, preferences().getLong(SIZE_LIMIT_KEY, SAFE_SIZE));
    }

    static void setLimits(int side, long size) {
        preferences().edit().putInt(SIDE_LIMIT_KEY, side).putLong(SIZE_LIMIT_KEY, size).apply();
    }

    /** The largest real side the server has not refused so far. */
    public static int getSideLimit() {
        return preferences().getInt(SIDE_LIMIT_KEY, MAXIMUM_REAL_SIDE);
    }

    /**
     * Writes a version of {@code source} that the server accepts as a round video.
     *
     * @return false when it could not be made, {@code output} is not usable then
     */
    public static boolean fit(@NonNull File source, @NonNull File output, @NonNull Cancellation cancellation) {
        final long startedAt = System.currentTimeMillis();
        try {
            final Source info = Source.read(source);
            if (!isNeeded(source.length(), info.side)) {
                copy(source, output);
                return true;
            }
            // sample tables take up to 24 bytes for a sample
            final long videoBudget = getSizeLimit() - info.audioBytes - (info.frames + info.audioSamples) * 24L - 8 * 1024;
            if (videoBudget <= 0) return false;
            final double sourceBitrate = info.videoBytes * 8 / info.seconds;
            double bitrate = Math.min(videoBudget * 8 / info.seconds, sourceBitrate);
            RoundVideoTranscoder.CollectingSink best = null;
            long bestSize = 0;
            int bestSide = 0;
            for (int pass = 0; pass < MAXIMUM_PASSES; pass++) {
                final int side = chooseSide(info, bitrate);
                final RoundVideoTranscoder.CollectingSink sink = new RoundVideoTranscoder.CollectingSink();
                RoundVideoTranscoder.transcodeWhole(source, info.side, side, (int) bitrate, info.frameRate, sink, cancellation);
                if (cancellation.isCanceled()) return false;
                long size = 0;
                for (MediaCodec.BufferInfo sample : sink.infos) size += sample.size;
                if (sink.format == null || size == 0) return false;
                FileLog.d("RoundVideoFitter: pass=" + pass + ", side=" + info.side + "->" + side
                        + ", bitrate=" + (long) sourceBitrate + "->" + (long) bitrate
                        + ", size=" + size + " of " + videoBudget);
                final double filled = size / (double) videoBudget;
                if (filled <= 1 && size > bestSize) {
                    best = sink;
                    bestSize = size;
                    bestSide = side;
                }
                if (filled > 1) {
                    if (best != null) break;
                    bitrate *= 0.95 / filled;
                } else if (filled < 0.88 && pass == 0 && bitrate < sourceBitrate * 0.9) {
                    bitrate = Math.min(sourceBitrate, bitrate * Math.min(1.3, 0.96 / filled));
                } else {
                    break;
                }
            }
            if (best == null) return false;
            mux(source, best, output, cancellation);
            if (cancellation.isCanceled() || output.length() > SERVER_LIMIT) return false;
            writeLog(String.format(Locale.US, "fit %.1f s: %d px %.1f MB -> %d px %.2f MB, %d ms",
                    info.seconds, info.side, source.length() / 1048576.0,
                    bestSide, output.length() / 1048576.0, System.currentTimeMillis() - startedAt));
            return true;
        } catch (Throwable e) {
            FileLog.e(e);
            writeLog("fit failed: " + e);
            return false;
        }
    }

    /** A smaller sharp picture looks better than a large one that falls apart into blocks. */
    private static int chooseSide(@NonNull Source info, double bitrate) {
        final double bitsPerPixel = info.frameRate > 40 ? 0.046 : 0.065;
        final int side = (int) Math.sqrt(bitrate / info.frameRate / bitsPerPixel) & ~15;
        return Math.min(Math.min(info.side, getSideLimit()), Math.max(MINIMUM_SIDE, side));
    }

    /** The encoder setup for a file that is not live: more effort for every bit. */
    static void configureEncoder(@NonNull MediaCodec codec, int side, int bitrate, int frameRate) {
        boolean high = false;
        for (MediaCodecInfo.CodecProfileLevel level : codec.getCodecInfo()
                .getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC).profileLevels) {
            high |= level.profile == MediaCodecInfo.CodecProfileLevel.AVCProfileHigh;
        }
        for (int attempt = 0; ; attempt++) {
            final MediaFormat format = RoundVideoCodecRecorder.createVideoEncoderFormat(side, bitrate, frameRate);
            format.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 3);
            format.setInteger(MediaFormat.KEY_COLOR_STANDARD, MediaFormat.COLOR_STANDARD_BT709);
            format.setInteger(MediaFormat.KEY_COLOR_TRANSFER, MediaFormat.COLOR_TRANSFER_SDR_VIDEO);
            format.setInteger(MediaFormat.KEY_COLOR_RANGE, MediaFormat.COLOR_RANGE_LIMITED);
            if (attempt < 3) {
                format.setInteger(MediaFormat.KEY_BITRATE_MODE, MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR);
            }
            if (attempt < 2 && high && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                format.setInteger(MediaFormat.KEY_PROFILE, MediaCodecInfo.CodecProfileLevel.AVCProfileHigh);
            }
            if (attempt < 1 && high && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                format.setInteger(MediaFormat.KEY_MAX_B_FRAMES, 1);
                format.setInteger(MediaFormat.KEY_PRIORITY, 1);
            }
            try {
                codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
                return;
            } catch (RuntimeException e) {
                if (attempt == 3) throw e;
                codec.reset();
            }
        }
    }

    private static void mux(
            @NonNull File source,
            @NonNull RoundVideoTranscoder.CollectingSink video,
            @NonNull File output,
            @NonNull Cancellation cancellation
    ) throws IOException {
        final MediaExtractor extractor = new MediaExtractor();
        MediaMuxer muxer = null;
        boolean started = false;
        try {
            extractor.setDataSource(source.getAbsolutePath());
            final int sourceAudio = findTrack(extractor, "audio/");
            muxer = new MediaMuxer(output.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            final int videoTrack = muxer.addTrack(video.format);
            int audioTrack = -1;
            ByteBuffer buffer = null;
            if (sourceAudio >= 0) {
                final MediaFormat format = extractor.getTrackFormat(sourceAudio);
                audioTrack = muxer.addTrack(format);
                extractor.selectTrack(sourceAudio);
                buffer = ByteBuffer.allocateDirect(Math.max(64 * 1024, getInteger(format, MediaFormat.KEY_MAX_INPUT_SIZE, 0)));
            }
            muxer.start();
            started = true;
            final MediaCodec.BufferInfo audioInfo = new MediaCodec.BufferInfo();
            for (int i = 0; i <= video.samples.size(); i++) {
                final boolean end = i == video.samples.size();
                final long until = end ? Long.MAX_VALUE : video.infos.get(i).presentationTimeUs;
                while (audioTrack >= 0 && extractor.getSampleTime() >= 0 && extractor.getSampleTime() <= until) {
                    final int size = extractor.readSampleData(buffer, 0);
                    if (size < 0) break;
                    audioInfo.set(0, size, extractor.getSampleTime(), MediaCodec.BUFFER_FLAG_KEY_FRAME);
                    muxer.writeSampleData(audioTrack, buffer, audioInfo);
                    if (!extractor.advance()) break;
                }
                if (cancellation.isCanceled()) return;
                if (!end) muxer.writeSampleData(videoTrack, video.samples.get(i), video.infos.get(i));
            }
            started = false;
            muxer.stop();
        } finally {
            extractor.release();
            if (muxer != null) {
                if (started) {
                    try {
                        muxer.stop();
                    } catch (IllegalStateException ignore) {}
                }
                muxer.release();
            }
        }
    }

    private static final class Source {
        int side;
        int frameRate;
        int frames;
        int audioSamples;
        long videoBytes;
        long audioBytes;
        double seconds;

        @NonNull
        static Source read(@NonNull File file) throws IOException {
            final Source result = new Source();
            final MediaExtractor extractor = new MediaExtractor();
            try {
                extractor.setDataSource(file.getAbsolutePath());
                final int video = findTrack(extractor, "video/");
                if (video < 0) throw new IOException("no video track");
                final MediaFormat format = extractor.getTrackFormat(video);
                result.side = Math.max(format.getInteger(MediaFormat.KEY_WIDTH), format.getInteger(MediaFormat.KEY_HEIGHT));
                extractor.selectTrack(video);
                final int audio = findTrack(extractor, "audio/");
                if (audio >= 0) extractor.selectTrack(audio);
                long first = Long.MAX_VALUE, last = Long.MIN_VALUE;
                while (extractor.getSampleTime() >= 0) {
                    if (extractor.getSampleTrackIndex() == video) {
                        result.videoBytes += extractor.getSampleSize();
                        result.frames++;
                        first = Math.min(first, extractor.getSampleTime());
                        last = Math.max(last, extractor.getSampleTime());
                    } else {
                        result.audioBytes += extractor.getSampleSize();
                        result.audioSamples++;
                    }
                    if (!extractor.advance()) break;
                }
                if (result.frames < 2 || last <= first) throw new IOException("too few frames");
                result.seconds = (last - first) / 1e6 * result.frames / (result.frames - 1);
                result.frameRate = Math.max(1, (int) Math.round(result.frames / result.seconds));
                return result;
            } finally {
                extractor.release();
            }
        }
    }

    private static int findTrack(@NonNull MediaExtractor extractor, @NonNull String prefix) {
        for (int i = 0; i < extractor.getTrackCount(); i++) {
            final String mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME);
            if (mime != null && mime.startsWith(prefix)) return i;
        }
        return -1;
    }

    private static int getInteger(@NonNull MediaFormat format, @NonNull String key, int byDefault) {
        return format.containsKey(key) ? format.getInteger(key) : byDefault;
    }

    private static void copy(@NonNull File source, @NonNull File output) throws IOException {
        try (FileInputStream in = new FileInputStream(source); FileOutputStream out = new FileOutputStream(output)) {
            final byte[] buffer = new byte[256 * 1024];
            for (int read; (read = in.read(buffer)) > 0; ) out.write(buffer, 0, read);
        }
    }

    /**
     * Notes what the server made of a sent round video. If one that follows both rules still came
     * back square, its real side was too large, so the next ones are made smaller.
     *
     * @return the new limit of the side, or 0 if nothing had to change
     */
    public static int onSent(@Nullable String path, int declaredSide, boolean round, int serverWidth, int serverHeight, long serverSize) {
        int side = 0;
        try {
            if (path != null && new File(path).exists()) side = Source.read(new File(path)).side;
        } catch (Exception e) {
            FileLog.e(e);
        }
        writeLog("sent: real " + side + " px, declared " + declaredSide + ", server says " + (round ? "round " : "SQUARE ")
                + serverWidth + "x" + serverHeight + ", " + serverSize + " bytes");
        if (round || side <= MINIMUM_SIDE || declaredSide > MAXIMUM_DECLARED_SIDE || serverSize > SERVER_LIMIT) return 0;
        final int limit = side > 1080 ? 1080 : side > 720 ? 720 : side > 640 ? 640 : MINIMUM_SIDE;
        if (limit >= getSideLimit()) return 0;
        preferences().edit().putInt(SIDE_LIMIT_KEY, limit).apply();
        return limit;
    }

    private static SharedPreferences preferences() {
        return ApplicationLoader.applicationContext.getSharedPreferences("ayuconfig", Context.MODE_PRIVATE);
    }

    /** The server's answer had no video in it. */
    public static void onSentWithoutVideo(@NonNull String answer) {
        writeLog("sent: server says " + answer);
    }

    /** Only sizes and times, nothing about chats. */
    public static synchronized void writeLog(@NonNull String line) {
        try {
            final File folder = ApplicationLoader.applicationContext.getExternalFilesDir(null);
            if (folder == null) return;
            final File file = new File(folder, "round.txt");
            try (FileOutputStream out = new FileOutputStream(file, file.length() < 64 * 1024)) {
                out.write((new java.text.SimpleDateFormat("MM-dd HH:mm:ss ", Locale.US).format(new java.util.Date()) + line + "\n")
                        .getBytes(StandardCharsets.UTF_8));
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
    }
}
