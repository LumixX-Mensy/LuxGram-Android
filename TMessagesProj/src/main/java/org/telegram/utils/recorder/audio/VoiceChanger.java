/*
 * LuxGram. Licensed under GNU GPL v. 2 or later.
 */
package org.telegram.utils.recorder.audio;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.nio.ByteBuffer;

/**
 * Speaks what it hears with an artificial voice, see jni/lux/lux_voice.h. The sound comes out a moment later, but sample
 * number N that comes out always belongs to sample number N that went in. Used by one thread at a time.
 */
public final class VoiceChanger {

    /** What a recording keeps while it lasts, so all of its parts are spoken by the same person. Never written anywhere. */
    public static final class Keeper {
        private int voice;
        private float[] character;

        public Keeper(int voice) {
            this.voice = voice;
        }

        public synchronized int getVoice() {
            return voice;
        }

        /** Everything has to be recorded or spoken anew after this. */
        public synchronized void setVoice(int voice) {
            this.voice = voice;
            character = null;
        }

        /** @return null for the own voice */
        @Nullable
        public synchronized VoiceChanger next(int sampleRate) {
            return voice == 0 ? null : new VoiceChanger(voice, sampleRate, character);
        }

        /** Call it when a part has ended. */
        public synchronized void keep(@NonNull VoiceChanger changer) {
            if (changer.handle != 0L && changer.voice == voice) character = nCharacter(changer.handle);
        }
    }

    private final int voice;
    private long handle;

    /** It must not go on without the changer: the own voice would be in the recording. */
    private VoiceChanger(int voice, int sampleRate, @Nullable float[] character) {
        this.voice = voice;
        handle = nCreate(voice, sampleRate, character);
        if (handle == 0L) throw new IllegalStateException("This voice doesn't exist: " + voice);
    }

    /** @param pcm a direct buffer, read from its beginning */
    public void push(@NonNull ByteBuffer pcm, int samples) {
        nPush(handle(), pcm, 0, samples);
    }

    /** Gives out the rest. */
    public void finish() {
        nFinish(handle());
    }

    /** How many samples can be taken. */
    public int ready() {
        return nReady(handle());
    }

    /** @param pcm a direct buffer, written from its beginning */
    public int pull(@NonNull ByteBuffer pcm, int samples) {
        return nPull(handle(), pcm, 0, samples);
    }

    public void recycle() {
        final long old = handle;
        handle = 0L;
        if (old != 0L) nDestroy(old);
    }

    private long handle() {
        if (handle == 0L) throw new IllegalStateException("The voice changer is already released");
        return handle;
    }

    private static native long nCreate(int voice, int sampleRate, float[] character);

    private static native void nDestroy(long handle);

    private static native void nPush(long handle, ByteBuffer pcm, int offset, int samples);

    private static native void nFinish(long handle);

    private static native int nReady(long handle);

    private static native int nPull(long handle, ByteBuffer pcm, int offset, int samples);

    private static native float[] nCharacter(long handle);
}
