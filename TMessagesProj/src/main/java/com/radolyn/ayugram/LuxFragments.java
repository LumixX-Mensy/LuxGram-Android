package com.radolyn.ayugram;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.util.ArrayList;

/**
 * Finds the places a fragmented MP4 can be played from. Such a file often has no index, and then the player starts it over
 * whatever place it is asked for. Only the headers of the fragments are read, not the video itself.
 */
public final class LuxFragments {

    private static final int MOOV = 0x6d6f6f76, TRAK = 0x7472616b, TKHD = 0x746b6864, MDIA = 0x6d646961, MDHD = 0x6d646864, HDLR = 0x68646c72, VIDE = 0x76696465;
    private static final int MVEX = 0x6d766578, TREX = 0x74726578, MOOF = 0x6d6f6f66, TRAF = 0x74726166, TFHD = 0x74666864, TFDT = 0x74666474, TRUN = 0x7472756e;
    private static final int BIGGEST = 32 << 20;

    public final long[] positions, timesUs;
    public final long durationUs;

    private LuxFragments(long[] positions, long[] timesUs, long durationUs) {
        this.positions = positions;
        this.timesUs = timesUs;
        this.durationUs = durationUs;
    }

    /** @return null when it is another kind of file or nothing can be found in it. */
    public static LuxFragments read(File file) {
        try (RandomAccessFile in = new RandomAccessFile(file, "r")) {
            return new Reader().read(in);
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    private static final class Reader {
        private int track = -1, usual, usualFlags;
        private long scale, end;

        LuxFragments read(RandomAccessFile in) throws IOException {
            final ArrayList<long[]> points = new ArrayList<>();
            final long length = in.length();
            final byte[] head = new byte[16];
            long at = 0;
            while (at + 16 <= length) {
                in.seek(at);
                in.readFully(head);
                final ByteBuffer h = ByteBuffer.wrap(head);
                long size = h.getInt() & 0xffffffffL;
                final int type = h.getInt();
                int skip = 8;
                if (size == 1) {
                    size = h.getLong();
                    skip = 16;
                } else if (size == 0) {
                    size = length - at;
                }
                if (size < skip) break;
                if (type == MOOV || type == MOOF) {
                    if (size > BIGGEST || at + size > length) break;
                    final byte[] body = new byte[(int) size - skip];
                    in.seek(at + skip);
                    in.readFully(body);
                    if (type == MOOV) {
                        moov(ByteBuffer.wrap(body));
                        if (track < 0 || scale <= 0) return null;
                    } else if (track >= 0) {
                        final long time = moof(ByteBuffer.wrap(body));
                        if (time >= 0) points.add(new long[]{at, time});
                    }
                }
                at += size;
            }
            if (points.isEmpty()) return null;
            final long[] positions = new long[points.size()], times = new long[points.size()];
            for (int i = 0; i < positions.length; i++) {
                positions[i] = points.get(i)[0];
                times[i] = us(points.get(i)[1]);
                if (i > 0 && times[i] <= times[i - 1]) return null;
            }
            return new LuxFragments(positions, times, us(end));
        }

        private long us(long time) {
            return time / scale * 1_000_000L + time % scale * 1_000_000L / scale;
        }

        /** The next box in the parent, which moves behind it. Its type is in the first four bytes. */
        private static ByteBuffer box(ByteBuffer in) {
            if (in.remaining() < 8) return null;
            final int start = in.position(), size = in.getInt(start);
            if (size < 8 || size > in.remaining()) return null;
            final ByteBuffer box = in.duplicate();
            box.position(start + 4).limit(start + size);
            in.position(start + size);
            return box;
        }

        private void moov(ByteBuffer in) {
            final ArrayList<int[]> usuals = new ArrayList<>();
            for (ByteBuffer b; (b = box(in)) != null; ) {
                final int type = b.getInt();
                if (type == TRAK && track < 0) {
                    trak(b);
                } else if (type == MVEX) {
                    for (ByteBuffer t; (t = box(b)) != null; ) {
                        if (t.getInt() != TREX) continue;
                        t.getInt();
                        final int id = t.getInt();
                        t.getInt();
                        final int duration = t.getInt();
                        t.getInt();
                        usuals.add(new int[]{id, duration, t.getInt()});
                    }
                }
            }
            for (int[] u : usuals) {
                if (u[0] == track) {
                    usual = u[1];
                    usualFlags = u[2];
                }
            }
        }

        private void trak(ByteBuffer in) {
            int id = -1;
            long units = 0;
            boolean video = false;
            for (ByteBuffer b; (b = box(in)) != null; ) {
                final int type = b.getInt();
                if (type == TKHD) {
                    final boolean wide = b.getInt() >>> 24 == 1;
                    b.position(b.position() + (wide ? 16 : 8));
                    id = b.getInt();
                } else if (type == MDIA) {
                    for (ByteBuffer m; (m = box(b)) != null; ) {
                        final int inner = m.getInt();
                        if (inner == MDHD) {
                            final boolean wide = m.getInt() >>> 24 == 1;
                            m.position(m.position() + (wide ? 16 : 8));
                            units = m.getInt() & 0xffffffffL;
                        } else if (inner == HDLR) {
                            m.getLong();
                            video = m.getInt() == VIDE;
                        }
                    }
                }
            }
            if (video) {
                track = id;
                scale = units;
            }
        }

        /** @return when the fragment begins, -1 if the picture can't be started from it. */
        private long moof(ByteBuffer in) {
            for (ByteBuffer b; (b = box(in)) != null; ) {
                if (b.getInt() != TRAF) continue;
                int duration = usual, flags = usualFlags;
                long time = -1, length = 0;
                boolean first = true, key = false, mine = false;
                for (ByteBuffer t; (t = box(b)) != null; ) {
                    final int type = t.getInt();
                    if (type == TFHD) {
                        final int has = t.getInt();
                        mine = t.getInt() == track;
                        if (!mine) break;
                        if ((has & 1) != 0) t.getLong();
                        if ((has & 2) != 0) t.getInt();
                        if ((has & 8) != 0) duration = t.getInt();
                        if ((has & 16) != 0) t.getInt();
                        if ((has & 32) != 0) flags = t.getInt();
                    } else if (type == TFDT) {
                        time = t.getInt() >>> 24 == 1 ? t.getLong() : t.getInt() & 0xffffffffL;
                    } else if (type == TRUN) {
                        final int has = t.getInt(), count = t.getInt();
                        if ((has & 1) != 0) t.getInt();
                        int firstFlags = flags;
                        final boolean own = (has & 4) != 0;
                        if (own) firstFlags = t.getInt();
                        for (int i = 0; i < count; i++) {
                            length += ((has & 0x100) != 0 ? t.getInt() : duration) & 0xffffffffL;
                            if ((has & 0x200) != 0) t.getInt();
                            if ((has & 0x400) != 0) {
                                final int f = t.getInt();
                                if (i == 0 && !own) firstFlags = f;
                            }
                            if ((has & 0x800) != 0) t.getInt();
                        }
                        if (first && count > 0) {
                            first = false;
                            key = (firstFlags & 0x10000) == 0;
                        }
                    }
                }
                if (!mine || time < 0) continue;
                end = Math.max(end, time + length);
                return key ? time : -1;
            }
            return -1;
        }
    }
}
