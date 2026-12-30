package com.radolyn.ayugram;

import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.media3.common.C;
import androidx.media3.extractor.DefaultExtractorsFactory;
import androidx.media3.extractor.Extractor;
import androidx.media3.extractor.ExtractorInput;
import androidx.media3.extractor.ExtractorOutput;
import androidx.media3.extractor.ExtractorsFactory;
import androidx.media3.extractor.IndexSeekMap;
import androidx.media3.extractor.PositionHolder;
import androidx.media3.extractor.SeekMap;
import androidx.media3.extractor.TrackOutput;
import androidx.media3.extractor.mp4.FragmentedMp4Extractor;

import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.Map;

/** The usual readers of video files; a fragmented MP4 on the phone that has no index gets one, see LuxFragments. */
public final class LuxExtractors implements ExtractorsFactory {

    private final DefaultExtractorsFactory usual = new DefaultExtractorsFactory();

    @NonNull
    @Override
    public Extractor[] createExtractors() {
        return usual.createExtractors();
    }

    @NonNull
    @Override
    public Extractor[] createExtractors(@NonNull Uri uri, @NonNull Map<String, List<String>> headers) {
        final Extractor[] all = usual.createExtractors(uri, headers);
        final String path = uri.getPath();
        if (path != null && (uri.getScheme() == null || "file".equals(uri.getScheme()))) {
            for (int i = 0; i < all.length; i++) {
                if (all[i].getUnderlyingImplementation() instanceof FragmentedMp4Extractor) {
                    all[i] = new Indexed(all[i], new File(path));
                }
            }
        }
        return all;
    }

    private static final class Indexed implements Extractor {
        private final Extractor real;
        private final File file;

        Indexed(Extractor real, File file) {
            this.real = real;
            this.file = file;
        }

        @Override
        public boolean sniff(@NonNull ExtractorInput input) throws IOException {
            return real.sniff(input);
        }

        @Override
        public void init(@NonNull ExtractorOutput output) {
            real.init(new ExtractorOutput() {
                @NonNull
                @Override
                public TrackOutput track(int id, int type) {
                    return output.track(id, type);
                }

                @Override
                public void endTracks() {
                    output.endTracks();
                }

                @Override
                public void seekMap(@NonNull SeekMap map) {
                    final LuxFragments found = map.isSeekable() ? null : LuxFragments.read(file);
                    if (found == null) {
                        output.seekMap(map);
                    } else {
                        final long known = map.getDurationUs();
                        output.seekMap(new IndexSeekMap(found.positions, found.timesUs, known == C.TIME_UNSET || known <= 0 ? found.durationUs : known));
                    }
                }
            });
        }

        @Override
        public int read(@NonNull ExtractorInput input, @NonNull PositionHolder seekPosition) throws IOException {
            return real.read(input, seekPosition);
        }

        @Override
        public void seek(long position, long timeUs) {
            real.seek(position, timeUs);
        }

        @Override
        public void release() {
            real.release();
        }

        @NonNull
        @Override
        public Extractor getUnderlyingImplementation() {
            return real.getUnderlyingImplementation();
        }
    }
}
