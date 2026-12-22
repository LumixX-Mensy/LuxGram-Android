/*
 * LuxGram. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

import java.io.EOFException;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.CRC32;

/**
 * Removes the date, the place, the device and every other note of the camera from a photo or a video.
 * Nothing is recompressed: only the service fields of a copy are overwritten, at the same size, so that
 * all offsets inside the file stay right and the picture and the sound keep every byte.
 */
public final class MediaCleaner {

    /** What has to be written over the copy. */
    private static final class Patch {
        final long offset;
        final long zeros;
        final byte[] bytes;

        Patch(long offset, long zeros) { this.offset = offset; this.zeros = zeros; this.bytes = null; }
        Patch(long offset, byte[] bytes) { this.offset = offset; this.zeros = 0; this.bytes = bytes; }
    }

    private final RandomAccessFile in;
    private final long length;
    private final List<Patch> patches = new ArrayList<>();
    private long newLength;

    private MediaCleaner(RandomAccessFile in) throws IOException {
        this.in = in;
        this.length = in.length();
        this.newLength = length;
    }

    /**
     * @return true when `target` is a cleaned copy, false when the file has nothing to remove or is neither a photo nor a video
     * @throws IOException the file is damaged or the copy cannot be written: such a file must not leave the phone
     */
    public static boolean clean(File source, File target) throws IOException {
        final MediaCleaner cleaner;
        try (RandomAccessFile file = new RandomAccessFile(source, "r")) {
            cleaner = new MediaCleaner(file);
            cleaner.scan();
        } catch (RuntimeException e) {
            throw new IOException("damaged file", e);
        }
        if (cleaner.patches.isEmpty() && cleaner.newLength == cleaner.length) {
            return false;
        }
        copy(source, target, cleaner.newLength);
        try (RandomAccessFile out = new RandomAccessFile(target, "rw")) {
            final byte[] zeros = new byte[64 * 1024];
            for (Patch patch : cleaner.patches) {
                if (patch.offset >= cleaner.newLength) continue;
                out.seek(patch.offset);
                if (patch.bytes != null) {
                    out.write(patch.bytes, 0, (int) Math.min(patch.bytes.length, cleaner.newLength - patch.offset));
                } else {
                    for (long left = Math.min(patch.zeros, cleaner.newLength - patch.offset); left > 0; ) {
                        final int part = (int) Math.min(left, zeros.length);
                        out.write(zeros, 0, part);
                        left -= part;
                    }
                }
            }
        }
        return true;
    }

    /**
     * The file as it may leave the phone: everything that clean() would overwrite is changed while it is read, without a copy.
     * @throws IOException the file is damaged and must not leave the phone
     */
    public static RandomAccessFile open(File source) throws IOException {
        final MediaCleaner cleaner;
        try (RandomAccessFile file = new RandomAccessFile(source, "r")) {
            cleaner = new MediaCleaner(file);
            cleaner.scan();
        } catch (RuntimeException e) {
            throw new IOException("damaged file", e);
        }
        return new CleanFile(source, cleaner);
    }

    private static final class CleanFile extends RandomAccessFile {

        private final List<Patch> patches;
        private final long end;
        private final boolean cut;

        CleanFile(File source, MediaCleaner cleaner) throws IOException {
            super(source, "r");
            patches = cleaner.patches;
            end = cleaner.newLength;
            cut = cleaner.newLength != cleaner.length;
        }

        @Override
        public long length() throws IOException {
            return cut ? end : super.length();
        }

        @Override
        public int read(byte[] buffer) throws IOException {
            return read(buffer, 0, buffer.length);
        }

        @Override
        public int read(byte[] buffer, int start, int count) throws IOException {
            final long position = getFilePointer();
            if (cut) {
                if (position >= end) return -1;
                count = (int) Math.min(count, end - position);
            }
            final int done = super.read(buffer, start, count);
            for (Patch patch : patches) {
                final long size = patch.bytes != null ? patch.bytes.length : patch.zeros;
                final long from = Math.max(patch.offset, position), to = Math.min(patch.offset + size, position + done);
                if (from >= to) continue;
                final int at = start + (int) (from - position), length = (int) (to - from);
                if (patch.bytes != null) {
                    System.arraycopy(patch.bytes, (int) (from - patch.offset), buffer, at, length);
                } else {
                    java.util.Arrays.fill(buffer, at, at + length, (byte) 0);
                }
            }
            return done;
        }
    }

    public static void copy(File source, File target, long size) throws IOException {
        try (FileInputStream input = new FileInputStream(source); FileOutputStream output = new FileOutputStream(target)) {
            final FileChannel from = input.getChannel(), to = output.getChannel();
            for (long done = 0; done < size; ) {
                final long part = from.transferTo(done, Math.min(size - done, 32L << 20), to);
                if (part <= 0) throw new EOFException();
                done += part;
            }
        }
    }

    // ---- reading

    private byte[] read(long offset, int count) throws IOException {
        if (offset < 0 || count < 0 || offset + count > length) throw new EOFException();
        final byte[] result = new byte[count];
        in.seek(offset);
        in.readFully(result);
        return result;
    }

    private static int u8(byte[] b, int i) { return b[i] & 0xFF; }
    private static int u16(byte[] b, int i) { return u8(b, i) << 8 | u8(b, i + 1); }
    private static long u32(byte[] b, int i) { return (long) u16(b, i) << 16 | u16(b, i + 2); }
    private static long u64(byte[] b, int i) { return u32(b, i) << 32 | u32(b, i + 4); }
    private static String ascii(byte[] b, int i, int count) { return new String(b, i, count, StandardCharsets.ISO_8859_1); }
    private static boolean starts(byte[] b, String prefix) {
        return b.length >= prefix.length() && ascii(b, 0, prefix.length()).equals(prefix);
    }

    private void zero(long offset, long count) {
        if (count > 0) patches.add(new Patch(offset, count));
    }

    private void put(long offset, byte[] bytes) {
        patches.add(new Patch(offset, bytes));
    }

    private void scan() throws IOException {
        if (length < 16) return;
        final byte[] head = read(0, 16);
        final String type = ascii(head, 4, 4);
        if (u8(head, 0) == 0xFF && u8(head, 1) == 0xD8 && u8(head, 2) == 0xFF) {
            jpegFile();
        } else if (u32(head, 0) == 0x89504E47L) {
            png();
        } else if (starts(head, "RIFF") && ascii(head, 8, 4).equals("WEBP")) {
            webp();
        } else if (starts(head, "II*\0") || starts(head, "MM\0*")) {
            tiff(0, length);
        } else if (u32(head, 0) == 0x1A45DFA3L) {
            matroska();
        } else if (type.equals("ftyp")) {
            final byte[] brands = read(8, (int) Math.min(Math.max(u32(head, 0) - 8, 4), Math.min(256, length - 8)));
            if (Pattern.compile("mif1|msf1|hei[cxms]|hev[cxms]|avi[fs]").matcher(ascii(brands, 0, brands.length)).find()) {
                heif();
            } else {
                mp4();
            }
        } else if (type.equals("moov") || type.equals("mdat") || type.equals("wide")) {
            mp4();
        }
    }

    // ---- JPEG

    private void jpegFile() throws IOException {
        long position = 0;
        while (true) {
            position = jpeg(position);
            // a picture may be followed by its HDR map, one more JPEG
            long next = position;
            final long limit = Math.min(length, position + 64 * 1024);
            while (next < limit && read(next, 1)[0] == 0) next++;
            if (next + 3 > length) break;
            final byte[] start = read(next, 3);
            if (u8(start, 0) != 0xFF || u8(start, 1) != 0xD8 || u8(start, 2) != 0xFF) break;
            position = next;
        }
        // what cameras add after the pictures: the time, the country, a short video of the moment
        newLength = position;
    }

    /** @return where this picture ends */
    private long jpeg(final long start) throws IOException {
        long p = start + 2;
        while (true) {
            byte[] marker = read(p, 2);
            if (u8(marker, 0) != 0xFF) throw new IOException("JPEG marker");
            while (u8(marker, 1) == 0xFF) marker = read(++p, 2);
            final int type = u8(marker, 1);
            if (type == 0xD9) return p + 2;
            if (type == 0x01 || type >= 0xD0 && type <= 0xD8) {
                p += 2;
                continue;
            }
            final int size = u16(read(p + 2, 2), 0);
            if (size < 2) throw new IOException("JPEG segment");
            if (type >= 0xE0 && type <= 0xEF || type == 0xFE) segment(p, type, size - 2);
            p += 2 + size;
            if (type == 0xDA) p = endOfScan(p);
        }
    }

    private void segment(long p, int type, int size) throws IOException {
        final byte[] data = read(p + 4, size);
        if (type == 0xE0 && starts(data, "JFIF\0") || type == 0xEE && starts(data, "Adobe")
                || type == 0xE2 && (starts(data, "ICC_PROFILE\0") || starts(data, "MPF\0") || starts(data, "urn:iso:std:iso:ts:21496"))) {
            return; // colours, parts of the picture, HDR
        }
        if (type == 0xE1 && starts(data, "Exif\0")) {
            final byte[] exif = new byte[size];
            if (size >= 32) {
                final byte[] turn = minimalExif(orientation(data, 6));
                System.arraycopy(data, 0, exif, 0, 6);
                System.arraycopy(turn, 0, exif, 6, turn.length);
            }
            put(p + 4, exif);
            return;
        }
        final String xmp = "http://ns.adobe.com/xap/1.0/\0";
        if (type == 0xE1 && starts(data, xmp)) {
            final byte[] kept = hdrPacket(new String(data, xmp.length(), size - xmp.length(), StandardCharsets.UTF_8), size - xmp.length());
            if (kept != null) {
                put(p + 4 + xmp.length(), kept);
                return;
            }
        }
        // an empty private segment of the same size
        put(p + 1, new byte[]{(byte) 0xEF});
        zero(p + 4, size);
    }

    private static final Pattern PRIVATE = Pattern.compile("(?i)date|time|gps|location|city|country|creator|author|serial|owner|motionphoto|microvideo|history|document");
    private static final Pattern GAIN_MAP_LENGTH = Pattern.compile("<[^<>]*Semantic=\"GainMap\"[^<>]*>");

    /** The parameters of HDR live in XMP next to the notes of the camera. @return null when there is nothing to keep */
    private static byte[] hdrPacket(String packet, int size) {
        if (!packet.contains("hdrgm")) return null;
        String result = null;
        if (!PRIVATE.matcher(packet).find()) {
            result = packet;
        } else {
            final Matcher item = GAIN_MAP_LENGTH.matcher(packet);
            final StringBuilder body = new StringBuilder();
            if (item.find()) {
                final Matcher count = Pattern.compile("Length=\"(\\d+)\"").matcher(item.group());
                if (!count.find()) return null;
                body.append("<rdf:Description xmlns:Container=\"http://ns.google.com/photos/1.0/container/\" xmlns:Item=\"http://ns.google.com/photos/1.0/container/item/\" xmlns:hdrgm=\"http://ns.adobe.com/hdr-gain-map/1.0/\" hdrgm:Version=\"1.0\"><Container:Directory><rdf:Seq>"
                        + "<rdf:li rdf:parseType=\"Resource\"><Container:Item Item:Semantic=\"Primary\" Item:Mime=\"image/jpeg\"/></rdf:li>"
                        + "<rdf:li rdf:parseType=\"Resource\"><Container:Item Item:Semantic=\"GainMap\" Item:Mime=\"image/jpeg\" Item:Length=\"").append(count.group(1))
                        .append("\"/></rdf:li></rdf:Seq></Container:Directory></rdf:Description>");
            } else {
                body.append("<rdf:Description xmlns:hdrgm=\"http://ns.adobe.com/hdr-gain-map/1.0/\"");
                final Matcher value = Pattern.compile("hdrgm:\\w+=\"[-0-9.eEA-Za-z, ]*\"").matcher(packet);
                while (value.find()) body.append(' ').append(value.group());
                body.append("/>");
            }
            result = "<x:xmpmeta xmlns:x=\"adobe:ns:meta/\"><rdf:RDF xmlns:rdf=\"http://www.w3.org/1999/02/22-rdf-syntax-ns#\">" + body + "</rdf:RDF></x:xmpmeta>";
        }
        final byte[] bytes = result.getBytes(StandardCharsets.UTF_8);
        if (bytes.length > size) return null;
        final byte[] padded = new byte[size];
        java.util.Arrays.fill(padded, (byte) ' ');
        System.arraycopy(bytes, 0, padded, 0, bytes.length);
        return padded;
    }

    private long endOfScan(long p) throws IOException {
        in.seek(p);
        final byte[] buffer = new byte[256 * 1024];
        boolean marker = false;
        while (true) {
            final int count = in.read(buffer);
            if (count <= 0) throw new EOFException();
            for (int i = 0; i < count; i++) {
                final int b = buffer[i] & 0xFF;
                if (marker && b != 0 && b != 0xFF && !(b >= 0xD0 && b <= 0xD7)) return p + i - 1;
                marker = b == 0xFF;
            }
            p += count;
        }
    }

    /** Only how the picture is turned. */
    private static byte[] minimalExif(int orientation) {
        return new byte[]{'I', 'I', '*', 0, 8, 0, 0, 0, 1, 0, 0x12, 1, 3, 0, 1, 0, 0, 0, (byte) orientation, 0, 0, 0, 0, 0, 0, 0};
    }

    private static int orientation(byte[] b, int start) {
        try {
            final boolean little = b[start] == 'I';
            final int directory = start + (int) number(b, start + 4, 4, little);
            final int count = (int) number(b, directory, 2, little);
            for (int i = 0; i < count; i++) {
                final int entry = directory + 2 + i * 12;
                if (number(b, entry, 2, little) == 0x0112) {
                    final int value = (int) number(b, entry + 8, 2, little);
                    return value >= 1 && value <= 8 ? value : 1;
                }
            }
        } catch (RuntimeException ignore) {
            // a damaged note says nothing about the turn
        }
        return 1;
    }

    private static long number(byte[] b, int at, int size, boolean little) {
        long result = 0;
        for (int i = 0; i < size; i++) {
            result = result << 8 | b[little ? at + size - 1 - i : at + i] & 0xFF;
        }
        return result;
    }

    // ---- PNG and WebP

    private void png() throws IOException {
        for (long p = 8; p + 12 <= length; ) {
            final byte[] head = read(p, 8);
            final long size = u32(head, 0);
            final String type = ascii(head, 4, 4);
            if (p + 12 + size > length) throw new EOFException();
            if (type.equals("eXIf") || type.equals("tEXt") || type.equals("zTXt") || type.equals("iTXt") || type.equals("tIME")) {
                // a private chunk without contents that every reader skips
                final byte[] chunk = new byte[(int) size + 8];
                System.arraycopy(new byte[]{'l', 'u', 'X', 'x'}, 0, chunk, 0, 4);
                final CRC32 crc = new CRC32();
                crc.update(chunk, 0, 4 + (int) size);
                final long sum = crc.getValue();
                for (int i = 0; i < 4; i++) chunk[4 + (int) size + i] = (byte) (sum >> (24 - 8 * i));
                put(p + 4, chunk);
            }
            p += 12 + size;
            if (type.equals("IEND")) {
                newLength = p;
                return;
            }
        }
    }

    private void webp() throws IOException {
        long flags = -1;
        boolean found = false;
        for (long p = 12; p + 8 <= length; ) {
            final byte[] head = read(p, 8);
            final String type = ascii(head, 0, 4);
            final long size = number(head, 4, 4, true);
            if (type.equals("VP8X")) flags = p + 8;
            if (type.equals("EXIF") || type.equals("XMP ")) {
                put(p, new byte[]{'J', 'U', 'N', 'K'});
                zero(p + 8, Math.min(size, length - p - 8));
                found = true;
            }
            p += 8 + size + (size & 1);
        }
        if (found && flags >= 0) put(flags, new byte[]{(byte) (read(flags, 1)[0] & ~0x0C)});
    }

    // ---- TIFF and DNG

    private void tiff(long start, long end) throws IOException {
        final byte[] head = read(start, 8);
        final boolean little = head[0] == 'I';
        final long first = number(head, 4, 4, little);
        final int count = (int) number(read(start + first, 2), 0, 2, little);
        final byte[] entries = read(start + first + 2, count * 12);
        for (int i = 0; i < count; i++) {
            raw |= number(entries, i * 12, 2, little) == 0xC612;
        }
        directory(start, end, first, little, 0);
        dates(start, end);
    }

    /** Programs leave old copies of the notes that nothing points to any more. A date written as text is found anywhere. */
    private void dates(long start, long end) throws IOException {
        final byte[] buffer = new byte[1 << 20];
        for (long p = start; p + 19 <= end; p += buffer.length - 18) {
            final int count = (int) Math.min(buffer.length, end - p);
            in.seek(p);
            in.readFully(buffer, 0, count);
            for (int i = 4; i + 15 <= count; i++) {
                if (buffer[i] == ':' && buffer[i + 3] == ':' && buffer[i + 6] == ' ' && buffer[i + 9] == ':' && buffer[i + 12] == ':'
                        && buffer[i - 4] >= '0' && buffer[i - 4] <= '9' && buffer[i + 14] >= '0' && buffer[i + 14] <= '9') {
                    zero(p + i - 4, 19);
                }
            }
        }
    }

    /** A DNG: its colours are worked out by the name of the camera, so the name stays there. */
    private boolean raw;

    private void directory(long start, long end, long offset, boolean little, int depth) throws IOException {
        for (int chain = 0; offset != 0 && depth < 5; chain++) {
            if (chain > 64 || start + offset + 2 > end) throw new IOException("TIFF");
            final int count = (int) number(read(start + offset, 2), 0, 2, little);
            final byte[] entries = read(start + offset + 2, count * 12 + 4);
            for (int i = 0; i < count; i++) {
                final int tag = (int) number(entries, i * 12, 2, little), type = (int) number(entries, i * 12 + 2, 2, little);
                final long items = number(entries, i * 12 + 4, 4, little), value = number(entries, i * 12 + 8, 4, little);
                final long at = start + offset + 2 + i * 12L + 8;
                if (tag == 0x8769 || tag == 0x014A && items == 1) {
                    directory(start, end, value, little, depth + 1);
                } else if (tag == 0x014A && items <= 32) {
                    final byte[] list = read(start + value, (int) items * 4);
                    for (int k = 0; k < items; k++) directory(start, end, number(list, k * 4, 4, little), little, depth + 1);
                } else if (tag == 0x8825) {
                    // the place: the directory itself becomes empty, and so do the values it pointed to
                    final int inside = (int) number(read(start + value, 2), 0, 2, little);
                    final byte[] list = read(start + value + 2, inside * 12);
                    for (int k = 0; k < inside; k++) {
                        final long size = sizeOf((int) number(list, k * 12 + 2, 2, little)) * number(list, k * 12 + 4, 4, little);
                        if (size > 4) zeroInside(start + number(list, k * 12 + 8, 4, little), size, end);
                    }
                    zero(start + value, 2 + inside * 12L);
                } else if (!raw && (tag == 0x010F || tag == 0x0110) || tag == 0x0131 || tag == 0x0132 || tag == 0x013B || tag == 0x02BC || tag == 0x83BB || tag == 0x9003 || tag == 0x9004
                        || tag >= 0x9010 && tag <= 0x9012 || tag >= 0x9290 && tag <= 0x9292 || tag == 0x927C || tag == 0x9286
                        || tag == 0xA420 || tag == 0xA430 || tag == 0xA431 || tag == 0xA435 || tag == 0xC62F || tag == 0xC634) {
                    final long size = sizeOf(type) * items;
                    if (size > 4) zeroInside(start + value, size, end); else zero(at, 4);
                }
            }
            offset = number(entries, count * 12, 4, little);
        }
    }

    private void zeroInside(long offset, long count, long end) throws IOException {
        if (offset < 0 || offset + count > end) throw new IOException("TIFF value");
        zero(offset, count);
    }

    private static long sizeOf(int type) {
        switch (type) {
            case 3: case 8: return 2;
            case 4: case 9: case 11: case 13: return 4;
            case 5: case 10: case 12: return 8;
            default: return 1;
        }
    }

    // ---- MP4, MOV, HEIF: boxes

    private static final class Box {
        long start, data, end;
        String type;
    }

    private Box box(long p, long limit) throws IOException {
        final byte[] head = read(p, 8);
        final Box box = new Box();
        box.start = p;
        box.type = ascii(head, 4, 4);
        long size = u32(head, 0);
        box.data = p + 8;
        if (size == 1) {
            size = u64(read(p + 8, 8), 0);
            box.data = p + 16;
        } else if (size == 0) {
            size = limit - p;
        }
        box.end = p + size;
        if (size < box.data - p || box.end > limit) throw new IOException("box " + box.type);
        return box;
    }

    private List<Box> boxes(long from, long to) throws IOException {
        final List<Box> result = new ArrayList<>();
        for (long p = from; p + 8 <= to; ) {
            final Box box = box(p, to);
            result.add(box);
            p = box.end;
        }
        return result;
    }

    /** An empty box of the same size that every player skips. */
    private void free(Box box) {
        put(box.start + 4, new byte[]{'f', 'r', 'e', 'e'});
        zero(box.data, box.end - box.data);
    }

    private static final String TOP_LEVEL = "ftyp styp moov moof mdat mfra sidx ssix prft free skip wide pnot meta idat emsg ";

    /** The boxes of the file; the notes of the camera among them and after them are removed. */
    private List<Box> topBoxes() throws IOException {
        final List<Box> result = new ArrayList<>();
        long p = 0;
        while (p + 8 <= length) {
            final Box box;
            try {
                box = box(p, length);
            } catch (IOException e) {
                // a cut film still tells where it was made; anything else here is a tail of the camera
                if (result.isEmpty() || p + 8 <= length && "moov meta ".contains(ascii(read(p + 4, 4), 0, 4) + " ")) throw e;
                break;
            }
            if (TOP_LEVEL.contains(box.type + " ")) {
                result.add(box);
            } else if (box.end < length) {
                free(box);
            } else {
                newLength = box.start;
                return result;
            }
            p = box.end;
        }
        if (p < length) newLength = p;
        return result;
    }

    private void mp4() throws IOException {
        final List<Box> top = topBoxes();
        boolean video = false;
        for (Box box : top) {
            if (!box.type.equals("moov")) continue;
            for (Box track : boxes(box.data, box.end)) {
                video |= track.type.equals("trak") && "vide".equals(handler(track));
            }
        }
        if (!video) { // music keeps its title and its author
            patches.clear();
            newLength = length;
            return;
        }
        for (Box box : top) {
            if (box.type.equals("moov")) {
                movie(box);
            } else if (box.type.equals("meta")) {
                free(box);
            }
        }
    }

    private void movie(Box movie) throws IOException {
        for (Box box : boxes(movie.data, movie.end)) {
            switch (box.type) {
                case "mvhd": times(box); break;
                case "udta": case "meta": case "uuid": free(box); break;
                case "trak": track(box); break;
            }
        }
    }

    private void track(Box track) throws IOException {
        final String handler = handler(track);
        if (handler != null && !"vide soun text sbtl subt clcp auxv pict ".contains(handler + " ")) {
            samples(track); // the place second by second, the clock of the camera
            free(track);
            return;
        }
        for (Box box : boxes(track.data, track.end)) {
            switch (box.type) {
                case "tkhd": times(box); break;
                case "udta": case "meta": case "uuid": case "tref": free(box); break;
                case "mdia":
                    for (Box inner : boxes(box.data, box.end)) {
                        if (inner.type.equals("mdhd")) times(inner);
                        else if (inner.type.equals("udta") || inner.type.equals("meta")) free(inner);
                    }
                    break;
            }
        }
    }

    /** When it was made and changed. */
    private void times(Box box) throws IOException {
        zero(box.data + 4, read(box.data, 1)[0] == 1 ? 16 : 8);
    }

    private Box find(Box parent, String... path) throws IOException {
        Box box = parent;
        for (String type : path) {
            Box next = null;
            for (Box child : boxes(box.data, box.end)) {
                if (child.type.equals(type)) { next = child; break; }
            }
            if (next == null) return null;
            box = next;
        }
        return box;
    }

    private String handler(Box track) throws IOException {
        final Box box = find(track, "mdia", "hdlr");
        return box == null ? null : ascii(read(box.data + 8, 4), 0, 4);
    }

    private void samples(Box track) throws IOException {
        final Box table = find(track, "mdia", "minf", "stbl");
        if (table == null) return;
        final Box sizes = find(table, "stsz"), chunks = find(table, "stsc");
        Box offsets = find(table, "stco");
        final boolean wide = offsets == null;
        if (wide) offsets = find(table, "co64");
        if (sizes == null || chunks == null || offsets == null) return;
        final long same = u32(read(sizes.data + 4, 4), 0), total = u32(read(sizes.data + 8, 4), 0);
        final byte[] each = same == 0 ? read(sizes.data + 12, Math.toIntExact(total * 4)) : null;
        final byte[] runs = read(chunks.data + 8, Math.toIntExact(chunks.end - chunks.data - 8));
        final int runCount = (int) u32(read(chunks.data + 4, 4), 0), chunkCount = (int) u32(read(offsets.data + 4, 4), 0);
        final byte[] places = read(offsets.data + 8, chunkCount * (wide ? 8 : 4));
        int run = 0;
        long sample = 0;
        for (int chunk = 0; chunk < chunkCount && sample < total; chunk++) {
            while (run + 1 < runCount && u32(runs, (run + 1) * 12) <= chunk + 1) run++;
            long size = 0;
            for (long i = u32(runs, run * 12 + 4); i > 0 && sample < total; i--, sample++) {
                size += same != 0 ? same : u32(each, (int) sample * 4);
            }
            final long at = wide ? u64(places, chunk * 8) : u32(places, chunk * 4);
            if (at + size > length) throw new EOFException();
            zero(at, size);
        }
    }

    private void heif() throws IOException {
        for (Box box : topBoxes()) {
            if (box.type.equals("meta")) items(box);
            else if (box.type.equals("moov")) movie(box); // a sequence of pictures
        }
    }

    private void items(Box meta) throws IOException {
        Box locations = null, info = null, idat = null;
        for (Box box : boxes(meta.data + 4, meta.end)) {
            if (box.type.equals("iloc")) locations = box;
            if (box.type.equals("iinf")) info = box;
            if (box.type.equals("idat")) idat = box;
            if (box.type.equals("udta") || box.type.equals("uuid")) free(box);
        }
        if (locations == null || info == null) return;
        final java.util.Map<Long, String> types = new java.util.HashMap<>();
        for (Box entry : boxes(info.data + (read(info.data, 1)[0] == 0 ? 6 : 8), info.end)) {
            final byte[] b = read(entry.data, (int) Math.min(64, entry.end - entry.data));
            if (!entry.type.equals("infe") || b[0] < 2) continue;
            final int at = b[0] == 2 ? 6 : 8;
            types.put(b[0] == 2 ? (long) u16(b, 4) : u32(b, 4), ascii(b, at + 2, 4));
        }
        final byte[] b = read(locations.data, (int) (locations.end - locations.data));
        final int version = b[0], offsetSize = u8(b, 4) >> 4, lengthSize = u8(b, 4) & 15, baseSize = u8(b, 5) >> 4, indexSize = version > 0 ? u8(b, 5) & 15 : 0;
        int p = 6;
        final long count = version < 2 ? u16(b, p) : u32(b, p);
        p += version < 2 ? 2 : 4;
        for (long i = 0; i < count; i++) {
            final long id = version < 2 ? u16(b, p) : u32(b, p);
            p += version < 2 ? 2 : 4;
            final int method = version > 0 ? u16(b, p) & 15 : 0;
            p += version > 0 ? 4 : 2;
            final long base = number(b, p, baseSize, false);
            p += baseSize;
            final int extents = u16(b, p);
            p += 2;
            final String type = types.get(id);
            for (int e = 0; e < extents; e++) {
                p += indexSize;
                final long offset = number(b, p, offsetSize, false), size = number(b, p + offsetSize, lengthSize, false);
                p += offsetSize + lengthSize;
                if (!"Exif".equals(type) && !"mime".equals(type) && !"uri ".equals(type)) continue;
                if (method > 1 || method == 1 && idat == null) throw new IOException("HEIF item");
                final long at = (method == 1 ? idat.data : 0) + base + offset;
                if (at + size > length || size > 16 << 20) throw new EOFException();
                final byte[] blank = new byte[(int) size];
                if ("Exif".equals(type)) { // the turn of the picture is kept in another place
                    final byte[] empty = {0, 0, 0, 0, 'I', 'I', '*', 0, 8};
                    System.arraycopy(empty, 0, blank, 0, Math.min(empty.length, blank.length));
                } else {
                    final byte[] packet = hdrPacket(new String(read(at, (int) size), StandardCharsets.UTF_8), (int) size);
                    java.util.Arrays.fill(blank, (byte) ' ');
                    if (packet != null) System.arraycopy(packet, 0, blank, 0, blank.length);
                }
                put(at, blank);
            }
        }
    }

    // ---- Matroska and WebM

    private int width(long p) throws IOException {
        final int first = u8(read(p, 1), 0);
        if (first == 0) throw new IOException("EBML");
        return Integer.numberOfLeadingZeros(first) - 23;
    }

    private void matroska() throws IOException {
        elements(0, length, 0);
    }

    private void elements(long p, long end, int depth) throws IOException {
        while (p + 2 <= end) {
            final int idWidth = width(p);
            final long id = number(read(p, idWidth), 0, idWidth, false);
            final int sizeWidth = width(p + idWidth);
            final long value = number(read(p + idWidth, sizeWidth), 0, sizeWidth, false), mask = (1L << 7 * sizeWidth) - 1;
            final long data = p + idWidth + sizeWidth;
            final boolean open = (value & mask) == mask;
            final long next = open ? end : data + (value & mask);
            if (next > end) throw new EOFException();
            if (id == 0x18538067L || id == 0x1549A966L) {
                elements(data, next, depth + 1);
            } else if (id == 0x4461 || id == 0x7BA9) { // the date, the title
                zero(data, next - data);
            } else if (id == 0x1254C367L && idWidth + sizeWidth - 1 <= 8) { // tags, the place is one of them
                final int voidWidth = idWidth + sizeWidth - 1;
                final long size = next - data;
                final byte[] head = new byte[1 + voidWidth];
                head[0] = (byte) 0xEC;
                for (int i = 0; i < voidWidth; i++) head[voidWidth - i] = (byte) (size >> 8 * i);
                head[1] |= (byte) (1 << (8 - voidWidth));
                put(p, head);
                zero(data, size);
            } else if (id == 0x1F43B675L && open) {
                return; // a live recording: pictures and sound till the end
            }
            p = next;
        }
    }
}
