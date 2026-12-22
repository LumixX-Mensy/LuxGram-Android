/*
 * LuxGram. Licensed under GNU GPL v. 2 or later.
 */
package org.telegram.utils.recorder.audio;

import androidx.annotation.NonNull;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;

/**
 * The sound of a recording that isn't sent yet, only in memory. With it the whole recording can be spoken by another voice,
 * from its beginning, and also by the own voice again. A long recording isn't kept: its voice can't be changed any more.
 */
final class RecordedSound {

    /** 29 MB */
    private static final int MAXIMUM_SAMPLES = AudioCapture.SAMPLE_RATE * 60 * 5;
    private static final int PART_BYTES = AudioCapture.SAMPLE_RATE * 2;

    private final ArrayList<ByteBuffer> parts = new ArrayList<>();
    private int bytes;
    private boolean complete = true, held;

    synchronized boolean isComplete() {
        return complete;
    }

    /** It is needed whole for a moment, however long it gets. */
    synchronized boolean hold() {
        return held = complete;
    }

    synchronized void letGo() {
        held = false;
    }

    synchronized int samples() {
        return bytes / 2;
    }

    /** @param pcm a direct buffer, read from its beginning */
    synchronized void add(@NonNull ByteBuffer pcm, int byteCount) {
        if (!complete) return;
        if (!held && (bytes + byteCount) / 2 > MAXIMUM_SAMPLES) {
            clear();
            complete = false;
            return;
        }
        final ByteBuffer source = pcm.duplicate();
        for (int from = 0; from < byteCount; ) {
            final int offset = bytes % PART_BYTES;
            if (offset == 0) parts.add(ByteBuffer.allocateDirect(PART_BYTES).order(ByteOrder.nativeOrder()));
            final int count = Math.min(PART_BYTES - offset, byteCount - from);
            source.limit(from + count);
            source.position(from);
            final ByteBuffer to = parts.get(parts.size() - 1).duplicate();
            to.position(offset);
            to.put(source);
            source.limit(source.capacity());
            from += count;
            bytes += count;
        }
    }

    /** @return how many bytes there were, 0 at the end */
    synchronized int read(int fromSample, @NonNull ByteBuffer pcm, int byteCount) {
        final int from = fromSample * 2;
        final int count = Math.min(byteCount, bytes - from);
        if (count <= 0) return 0;
        final ByteBuffer to = pcm.duplicate();
        to.clear();
        for (int done = 0; done < count; ) {
            final int offset = (from + done) % PART_BYTES;
            final int length = Math.min(PART_BYTES - offset, count - done);
            final ByteBuffer source = parts.get((from + done) / PART_BYTES).duplicate();
            source.limit(offset + length);
            source.position(offset);
            to.put(source);
            done += length;
        }
        return count;
    }

    /** Only this range stays. */
    synchronized void trim(long fromSample, long tillSample) {
        if (!complete) return;
        final int from = (int) Math.max(0, Math.min(fromSample, samples()));
        final int till = (int) Math.max(from, Math.min(tillSample, samples()));
        if (from == 0 && till == samples()) return;
        final RecordedSound kept = new RecordedSound();
        final ByteBuffer frame = ByteBuffer.allocateDirect(PART_BYTES).order(ByteOrder.nativeOrder());
        for (int at = from; at < till; ) {
            final int count = read(at, frame, Math.min(PART_BYTES, (till - at) * 2));
            if (count == 0) break;
            kept.add(frame, count);
            at += count / 2;
        }
        parts.clear();
        parts.addAll(kept.parts);
        bytes = kept.bytes;
    }

    synchronized void clear() {
        parts.clear();
        bytes = 0;
    }
}
