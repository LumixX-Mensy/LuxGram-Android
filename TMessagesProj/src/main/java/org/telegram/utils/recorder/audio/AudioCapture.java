package org.telegram.utils.recorder.audio;

import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Process;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Captures microphone PCM and encodes it into one Ogg/Opus output.
 *
 * <p>Capture and encoding run on separate threads, so the microphone starts immediately while
 * the encoder is still re-encoding a retained prefix. Captured chunks queue up on the encoder
 * thread until it is ready.</p>
 */
final class AudioCapture {

    interface Callback {
        /** Called when the microphone is recording; the encoder may still be preparing. */
        void onStarted();

        /** Called with the raw microphone RMS amplitude at most every 32 ms. */
        void onProgress(long capturedSamples, double amplitude);

        /** Called when the output file has been flushed up to the given size. */
        void onOutputCommitted(long committedFileSize);

        void onStopped(long capturedSamples, long finalFileSize);

        void onError(@NonNull Exception error);
    }

    static final int SAMPLE_RATE = 48_000;
    static final int FRAME_SAMPLES = 960;
    static final int FRAME_BYTES = FRAME_SAMPLES * 2;

    private static final long OUTPUT_FLUSH_INTERVAL_MS = 100L;
    private static final long PROGRESS_INTERVAL_MS = 32L;

    private File outputFile;
    private final File prefixFile;
    private final long prefixStartMs;
    private final long prefixEndMs;
    private final AudioRecordingSession.NoiseSuppression noiseSuppression;
    private final AudioRecorderDiagnostics diagnostics;
    private volatile Callback callback;
    private final VoiceChanger.Keeper voice;
    private final RecordedSound sound;
    private final HandlerThread captureThread;
    private final Handler captureHandler;
    private final HandlerThread encoderThread;
    private final Handler encoderHandler;
    private final ConcurrentLinkedQueue<ByteBuffer> chunkPool = new ConcurrentLinkedQueue<>();
    private final AtomicInteger queuedChunks = new AtomicInteger();

    private volatile boolean stopRequested;
    private volatile boolean captureStopped;

    // Capture thread.
    private AudioRecord audioRecord;
    private long capturedSamples;
    private long lastProgressMs;

    // Encoder thread.
    private final ByteBuffer frameBuffer = ByteBuffer.allocateDirect(FRAME_BYTES)
            .order(ByteOrder.nativeOrder());
    private AudioRecorderNative encoder;
    private AudioNoiseSuppressor noiseSuppressor;
    /** LuxGram: null for the own voice. */
    private VoiceChanger changer;
    /** What goes to the encoder next, only whole frames until the end. */
    private final ByteBuffer outputBuffer = ByteBuffer.allocateDirect(FRAME_BYTES)
            .order(ByteOrder.nativeOrder());
    private Exception encoderFailure;
    private boolean encodingFinished;
    private long lastFlushMs;
    private int maximumQueuedChunks;
    private long noiseProcessingCount;
    private long noiseProcessingTotalNs;
    private long noiseProcessingMaxNs;

    /**
     * @param prefixFile    previous output whose range is re-encoded before the new samples
     * @param prefixStartMs start of the retained prefix range
     * @param prefixEndMs   end of the retained prefix range, or a negative value for the whole file
     */
    AudioCapture(
            @NonNull File outputFile,
            @Nullable File prefixFile,
            long prefixStartMs,
            long prefixEndMs,
            @NonNull AudioRecordingSession.NoiseSuppression noiseSuppression,
            @NonNull VoiceChanger.Keeper voice,
            @NonNull RecordedSound sound,
            @NonNull AudioRecorderDiagnostics diagnostics,
            @NonNull Callback callback
    ) {
        this.voice = voice;
        this.sound = sound;
        this.outputFile = outputFile;
        this.prefixFile = prefixFile;
        this.prefixStartMs = prefixStartMs;
        this.prefixEndMs = prefixEndMs;
        this.noiseSuppression = noiseSuppression;
        this.diagnostics = diagnostics;
        this.callback = callback;
        captureThread = new HandlerThread("AudioRecorderCapture", Process.THREAD_PRIORITY_AUDIO);
        captureThread.start();
        captureHandler = new Handler(captureThread.getLooper());
        encoderThread = new HandlerThread("AudioRecorderEncoder", Process.THREAD_PRIORITY_DEFAULT);
        encoderThread.start();
        encoderHandler = new Handler(encoderThread.getLooper());
    }

    void start() {
        encoderHandler.post(this::startEncoder);
        captureHandler.post(this::startCapture);
    }

    void stop() {
        stopRequested = true;
        if (!captureStopped) {
            captureHandler.postAtFrontOfQueue(() -> stopCapture(null));
        }
    }

    /**
     * LuxGram: the microphone goes on, but everything recorded so far is spoken anew by the voice that was just chosen,
     * into another file. The file with the voice before is deleted.
     */
    void changeVoice(@NonNull File newFile, @NonNull Callback newCallback) {
        encoderHandler.post(() -> {
            callback = newCallback;
            if (encoderFailure != null || encodingFinished) {
                sound.letGo();
                return;
            }
            try {
                long startedAtMs = SystemClock.elapsedRealtime();
                closeEncoder();
                if (outputFile.exists() && !outputFile.delete()) {
                    diagnostics.log("the file with the other voice was not deleted");
                }
                outputFile = newFile;
                openEncoder(null, 0L, -1L);
                speakRecorded();
                diagnostics.log("voice changed: samples=" + sound.samples()
                        + ", elapsedMs=" + (SystemClock.elapsedRealtime() - startedAtMs));
            } catch (Throwable error) {
                failEncoder(error);
            } finally {
                sound.letGo();
            }
        });
    }

    /** LuxGram: the same for a recording that is paused. Not on the main thread. */
    static void speak(
            @NonNull File file,
            @NonNull VoiceChanger.Keeper voice,
            @NonNull RecordedSound sound,
            @NonNull AudioRecorderDiagnostics diagnostics
    ) {
        final AudioCapture speaker = new AudioCapture(file, voice, sound, diagnostics);
        try {
            speaker.openEncoder(null, 0L, -1L);
            speaker.speakRecorded();
            speaker.finishVoice();
            if (!speaker.encoder.finish()) {
                throw new IllegalStateException("Unable to finalize native Opus recorder");
            }
        } finally {
            speaker.closeEncoder();
        }
    }

    private AudioCapture(
            @NonNull File file,
            @NonNull VoiceChanger.Keeper voice,
            @NonNull RecordedSound sound,
            @NonNull AudioRecorderDiagnostics diagnostics
    ) {
        outputFile = file;
        this.voice = voice;
        this.sound = sound;
        this.diagnostics = diagnostics;
        prefixFile = null;
        prefixStartMs = 0L;
        prefixEndMs = -1L;
        noiseSuppression = AudioRecordingSession.NoiseSuppression.DISABLED;
        captureThread = encoderThread = null;
        captureHandler = encoderHandler = null;
    }

    private void speakRecorded() {
        final ByteBuffer pcm = ByteBuffer.allocateDirect(FRAME_BYTES).order(ByteOrder.nativeOrder());
        int count;
        for (int at = 0; (count = sound.read(at, pcm, FRAME_BYTES)) > 0; at += count / 2) {
            write(pcm, count);
        }
    }

    private void openEncoder(@Nullable File prefix, long prefixStartMs, long prefixEndMs) {
        encoder = AudioRecorderNative.create(
                outputFile,
                SAMPLE_RATE,
                prefix,
                prefixStartMs,
                prefixEndMs
        );
        if (encoder == null) {
            throw new IllegalStateException("Unable to initialize native Opus recorder");
        }
        outputBuffer.clear();
        changer = voice.next(SAMPLE_RATE);
    }

    private void closeEncoder() {
        if (changer != null) {
            changer.recycle();
            changer = null;
        }
        if (encoder != null) {
            encoder.recycle();
            encoder = null;
        }
    }

    /** Through the chosen voice to the encoder. */
    private void write(@NonNull ByteBuffer pcm, int byteCount) {
        if (changer != null) {
            changer.push(pcm, byteCount / 2);
            while (changer.ready() >= FRAME_SAMPLES) {
                writeToEncoder(changer.pull(outputBuffer, FRAME_SAMPLES) * 2);
            }
            return;
        }
        final ByteBuffer source = pcm.duplicate();
        source.position(0);
        source.limit(byteCount);
        while (source.hasRemaining()) {
            source.limit(Math.min(byteCount, source.position() + outputBuffer.remaining()));
            outputBuffer.put(source);
            source.limit(byteCount);
            if (!outputBuffer.hasRemaining()) {
                writeToEncoder(FRAME_BYTES);
                outputBuffer.clear();
            }
        }
    }

    /** The last moment of the recording. */
    private void finishVoice() {
        if (changer != null) {
            changer.finish();
            while (changer.ready() > 0) {
                writeToEncoder(changer.pull(outputBuffer, FRAME_SAMPLES) * 2);
            }
            voice.keep(changer);
        } else if (outputBuffer.position() > 0) {
            writeToEncoder(outputBuffer.position());
        }
        outputBuffer.clear();
    }

    private void writeToEncoder(int byteCount) {
        outputBuffer.position(0);
        outputBuffer.limit(byteCount);
        if (encoder == null || encoder.writeFrame(outputBuffer, byteCount) == 0) {
            throw new IllegalStateException("Native Opus encoding failed");
        }
        outputBuffer.clear();
    }

    private void startCapture() {
        try {
            if (stopRequested) {
                stopCapture(null);
                return;
            }
            int minimumBufferSize = AudioRecord.getMinBufferSize(
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
            );
            if (minimumBufferSize <= 0) {
                minimumBufferSize = FRAME_BYTES * 4;
            }
            int audioRecordBufferSize = Math.max(minimumBufferSize * 2, FRAME_BYTES * 4);
            audioRecord = new AudioRecord(
                    MediaRecorder.AudioSource.DEFAULT,
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    audioRecordBufferSize
            );
            if (audioRecord.getState() != AudioRecord.STATE_INITIALIZED) {
                throw new IllegalStateException("Unable to initialize AudioRecord");
            }
            audioRecord.startRecording();
            if (audioRecord.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING) {
                throw new IllegalStateException("Unable to start AudioRecord");
            }
            diagnostics.log("AudioRecord started: minBufferBytes=" + minimumBufferSize
                    + ", bufferBytes=" + audioRecordBufferSize
                    + ", sessionId=" + audioRecord.getAudioSessionId());
            lastProgressMs = SystemClock.elapsedRealtime();
            callback.onStarted();
            captureHandler.post(this::readOnce);
        } catch (Throwable error) {
            stopCapture(asException(error));
        }
    }

    private void readOnce() {
        if (captureStopped) return;
        if (stopRequested) {
            stopCapture(null);
            return;
        }
        ByteBuffer chunk = obtainChunk();
        boolean queued = false;
        try {
            int bytesRead = audioRecord.read(chunk, chunk.capacity());
            if (bytesRead <= 0) {
                throw new IllegalStateException("AudioRecord read failed: " + bytesRead);
            }
            chunk.limit(bytesRead);
            org.telegram.messenger.VoiceLiveTap.feed(chunk, bytesRead, SAMPLE_RATE, org.telegram.messenger.VoiceLiveTap.SOURCE_V2); // [VOICE-LIVE] live transcript tap (no-op without a sink)
            long sum = 0L;
            int sampleCount = bytesRead / 2;
            for (int offset = 0; offset + 1 < bytesRead; offset += 2) {
                int sample = chunk.getShort(offset);
                sum += (long) sample * sample;
            }
            capturedSamples += sampleCount;
            queuedChunks.incrementAndGet();
            encoderHandler.post(() -> encodeChunk(chunk));
            queued = true;

            long nowMs = SystemClock.elapsedRealtime();
            if (nowMs - lastProgressMs >= PROGRESS_INTERVAL_MS) {
                double amplitude = sampleCount == 0 ? 0d : Math.sqrt((double) sum / sampleCount);
                callback.onProgress(capturedSamples, amplitude);
                lastProgressMs = nowMs;
            }
            captureHandler.post(this::readOnce);
        } catch (Throwable error) {
            if (!queued) recycleChunk(chunk);
            stopCapture(stopRequested ? null : asException(error));
        }
    }

    private void stopCapture(@Nullable Exception failure) {
        if (captureStopped) return;
        captureStopped = true;
        stopRequested = true;
        if (failure != null) {
            diagnostics.error("capture failed", failure);
        }
        if (audioRecord != null) {
            try {
                if (audioRecord.getRecordingState() == AudioRecord.RECORDSTATE_RECORDING) {
                    audioRecord.stop();
                }
            } catch (Throwable error) {
                if (failure == null) failure = asException(error);
            } finally {
                audioRecord.release();
                audioRecord = null;
            }
        }
        long samples = capturedSamples;
        Exception captureFailure = failure;
        encoderHandler.post(() -> finishEncoding(samples, captureFailure));
        captureThread.quitSafely();
    }

    private void startEncoder() {
        try {
            long startedAtMs = SystemClock.elapsedRealtime();
            openEncoder(prefixFile, prefixStartMs, prefixEndMs);
            if (noiseSuppression == AudioRecordingSession.NoiseSuppression.RNNOISE) {
                noiseSuppressor = AudioNoiseSuppressor.create();
                if (noiseSuppressor == null) {
                    diagnostics.log("RNNoise unavailable; recording unprocessed PCM");
                } else {
                    diagnostics.log("RNNoise started: sampleRate=" + SAMPLE_RATE
                            + ", captureFrameSamples=" + FRAME_SAMPLES);
                }
            }
            long initialFileSize = encoder.flush();
            diagnostics.log("Opus encoder started: prefix="
                    + (prefixFile == null ? "none" : prefixFile.getName()
                    + " " + prefixStartMs + ".." + prefixEndMs)
                    + ", initialBytes=" + initialFileSize
                    + ", queuedChunks=" + queuedChunks.get()
                    + ", elapsedMs=" + (SystemClock.elapsedRealtime() - startedAtMs));
            lastFlushMs = SystemClock.elapsedRealtime();
            if (initialFileSize > 0L) {
                callback.onOutputCommitted(initialFileSize);
            }
        } catch (Throwable error) {
            failEncoder(error);
        }
    }

    private void encodeChunk(@NonNull ByteBuffer chunk) {
        int queued = queuedChunks.getAndDecrement();
        try {
            if (encoderFailure != null || encodingFinished) return;
            maximumQueuedChunks = Math.max(maximumQueuedChunks, queued);
            copyAndEncode(chunk);
            long nowMs = SystemClock.elapsedRealtime();
            if (nowMs - lastFlushMs >= OUTPUT_FLUSH_INTERVAL_MS) {
                long committedFileSize = encoder.flush();
                lastFlushMs = nowMs;
                if (committedFileSize >= 0L) {
                    callback.onOutputCommitted(committedFileSize);
                }
            }
        } catch (Throwable error) {
            failEncoder(error);
        } finally {
            recycleChunk(chunk);
        }
    }

    private void failEncoder(@NonNull Throwable error) {
        if (encoderFailure != null) return;
        diagnostics.error("encoding failed", error);
        encoderFailure = asException(error);
        stopRequested = true;
    }

    private void copyAndEncode(@NonNull ByteBuffer chunk) {
        chunk.position(0);
        while (chunk.hasRemaining()) {
            int byteCount = Math.min(chunk.remaining(), frameBuffer.remaining());
            int previousLimit = chunk.limit();
            chunk.limit(chunk.position() + byteCount);
            frameBuffer.put(chunk);
            chunk.limit(previousLimit);
            if (!frameBuffer.hasRemaining()) {
                encodeFrame(FRAME_BYTES);
                frameBuffer.clear();
            }
        }
    }

    private void encodeFrame(int byteCount) {
        frameBuffer.position(0);
        frameBuffer.limit(byteCount);
        if (noiseSuppressor != null) {
            long startedAtNs = System.nanoTime();
            boolean processed = noiseSuppressor.process(frameBuffer, byteCount / 2);
            long elapsedNs = System.nanoTime() - startedAtNs;
            noiseProcessingCount++;
            noiseProcessingTotalNs += elapsedNs;
            noiseProcessingMaxNs = Math.max(noiseProcessingMaxNs, elapsedNs);
            if (!processed) {
                diagnostics.log("RNNoise processing failed; recording unprocessed PCM");
                noiseSuppressor.recycle();
                noiseSuppressor = null;
            } else if (noiseProcessingCount % 100L == 0L) {
                diagnostics.log("RNNoise processing: averageMs="
                        + nsToMs(noiseProcessingTotalNs / noiseProcessingCount)
                        + ", maxMs=" + nsToMs(noiseProcessingMaxNs));
            }
            frameBuffer.position(0);
            frameBuffer.limit(byteCount);
        }
        sound.add(frameBuffer, byteCount);
        write(frameBuffer, byteCount);
    }

    private void finishEncoding(long samples, @Nullable Exception captureFailure) {
        if (encodingFinished) return;
        encodingFinished = true;
        Exception failure = encoderFailure != null ? encoderFailure : captureFailure;
        try {
            if (failure == null && encoder != null && frameBuffer.position() > 0) {
                encodeFrame(frameBuffer.position());
                frameBuffer.clear();
            }
            if (failure == null && encoder != null) {
                finishVoice();
            }
        } catch (Throwable error) {
            failure = asException(error);
        } finally {
            if (noiseSuppressor != null) {
                noiseSuppressor.recycle();
                noiseSuppressor = null;
            }
            if (changer != null) {
                changer.recycle();
                changer = null;
            }
            if (encoder != null) {
                try {
                    if (!encoder.finish() && failure == null) {
                        failure = new IllegalStateException("Unable to finalize native Opus recorder");
                    }
                } catch (Throwable error) {
                    if (failure == null) failure = asException(error);
                }
                encoder.recycle();
                encoder = null;
            }
        }

        long finalSize = outputFile.isFile() ? outputFile.length() : 0L;
        if (noiseProcessingCount > 0L) {
            diagnostics.log("RNNoise summary: frames=" + noiseProcessingCount
                    + ", averageMs=" + nsToMs(noiseProcessingTotalNs / noiseProcessingCount)
                    + ", maxMs=" + nsToMs(noiseProcessingMaxNs));
        }
        diagnostics.log("capture stopped: samples=" + samples
                + ", durationMs=" + samplesToMs(samples)
                + ", bytes=" + finalSize
                + ", maxQueuedChunks=" + maximumQueuedChunks);
        if (failure == null) {
            callback.onStopped(samples, finalSize);
        } else {
            callback.onError(failure);
        }
        encoderThread.quitSafely();
        chunkPool.clear();
    }

    @NonNull
    private ByteBuffer obtainChunk() {
        ByteBuffer chunk = chunkPool.poll();
        if (chunk == null) {
            chunk = ByteBuffer.allocateDirect(FRAME_BYTES).order(ByteOrder.nativeOrder());
        }
        chunk.clear();
        return chunk;
    }

    private void recycleChunk(@NonNull ByteBuffer chunk) {
        if (!encodingFinished) {
            chunkPool.offer(chunk);
        }
    }

    private static long samplesToMs(long samples) {
        return samples * 1000L / SAMPLE_RATE;
    }

    private static double nsToMs(long durationNs) {
        return durationNs / 1_000_000d;
    }

    private static Exception asException(@NonNull Throwable error) {
        return error instanceof Exception ? (Exception) error : new RuntimeException(error);
    }
}
