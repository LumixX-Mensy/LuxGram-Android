/*
 * LuxGram. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

import android.widget.Toast;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.Utilities;

import java.io.File;
import java.util.Locale;
import java.util.regex.Pattern;

/** Original photos and videos leave the phone without the date, the place and the name of the camera. See {@link MediaCleaner}. */
public final class SafeMedia {

    private static final String FOLDER = "lux_clean_";
    private static final long KEEP_MS = 2L * 24 * 60 * 60 * 1000;

    /** 20261222_014300.jpg, IMG-20261222-WA0001.jpg, 2026-12-22 01.43.jpg, 1766364180000.jpg: the name tells the date too. */
    private static final Pattern DATE = Pattern.compile(
            "(?<!\\d)(19|20)\\d\\d[-_. ]?(0[1-9]|1[0-2])[-_. ]?(0[1-9]|[12]\\d|3[01])(?!\\d)|(?<!\\d)20\\d{12}(?!\\d)|(?<!\\d)1[3-9]\\d{8}(\\d{3})?(?!\\d)");

    private static final java.util.concurrent.atomic.AtomicInteger NEXT = new java.util.concurrent.atomic.AtomicInteger();

    private SafeMedia() {}

    /**
     * Not for the UI thread: a long video is copied.
     * @return the file that may be sent: a cleaned copy or the same file when there was nothing to remove.
     *         null when it could not be cleaned: it stays on the phone, and the user is told so.
     */
    public static String prepare(String path) {
        if (path == null || !AyuConfig.removeMetadata) {
            return path;
        }
        final File source = new File(path);
        if (!source.isFile()) {
            return path;
        }
        final File cache = FileLoader.getDirectory(FileLoader.MEDIA_DIR_CACHE);
        if (source.getParentFile() != null && source.getParentFile().getName().startsWith(FOLDER)) {
            return path;
        }
        // the same source gives the same file: a second chat gets it without a second upload
        final String key = FOLDER + Utilities.MD5(path + "|" + source.length() + "|" + source.lastModified());
        synchronized (key.intern()) { // and both may ask at the same time
            return prepare(path, source, cache, new File(cache, key));
        }
    }

    private static String prepare(String path, File source, File cache, File folder) {
        final String name = name(source.getName());
        final File target = new File(folder, name);
        if (target.isFile()) {
            folder.setLastModified(System.currentTimeMillis());
            return target.getAbsolutePath();
        }
        removeOld(cache);
        final File part = new File(folder, "part");
        try {
            if (!folder.isDirectory() && !folder.mkdirs()) {
                throw new java.io.IOException("folder");
            }
            if (!MediaCleaner.clean(source, part)) {
                if (name.equals(source.getName())) {
                    folder.delete();
                    return path;
                }
                MediaCleaner.copy(source, part, source.length());
            }
            if (!part.renameTo(target)) {
                throw new java.io.IOException("rename");
            }
            return target.getAbsolutePath();
        } catch (Throwable e) {
            FileLog.e(e);
            part.delete();
            folder.delete();
            AndroidUtilities.runOnUIThread(() -> Toast.makeText(ApplicationLoader.applicationContext,
                    AyuStrings.get(AyuStrings.CLEAN_FAILED), Toast.LENGTH_LONG).show());
            return null;
        }
    }

    /** For a file made by the app itself, such as the video part of a live photo. */
    public static void cleanInPlace(File file) throws java.io.IOException {
        if (!AyuConfig.removeMetadata) return;
        final File part = new File(file.getPath() + ".part");
        try {
            if (MediaCleaner.clean(file, part) && !part.renameTo(file)) {
                throw new java.io.IOException("rename");
            }
        } finally {
            part.delete();
        }
    }

    /** What is read when a file is uploaded. */
    public static java.io.RandomAccessFile open(File file) throws java.io.IOException {
        return AyuConfig.removeMetadata ? MediaCleaner.open(file) : new java.io.RandomAccessFile(file, "r");
    }

    static void forgetSent() {
        for (int account = 0; account < org.telegram.messenger.UserConfig.MAX_ACCOUNT_COUNT; account++) {
            if (org.telegram.messenger.UserConfig.getInstance(account).isClientActivated()) {
                org.telegram.messenger.MessagesStorage.getInstance(account).clearSentMedia();
            }
        }
    }

    public static String name(String name) {
        final int dot = name.lastIndexOf('.');
        final String extension = dot >= 0 ? name.substring(dot).toLowerCase(Locale.ROOT) : "";
        final boolean photo = ".jpg.jpeg.heic.heif.png.webp.avif.dng.tif.tiff".contains(extension) && extension.length() > 1;
        final boolean video = ".mp4.mov.3gp.mkv.webm.m4v".contains(extension) && extension.length() > 1;
        if (!photo && !video || !DATE.matcher(name).find()) {
            return name;
        }
        return (photo ? "photo" : "video") + extension;
    }

    /** The same picture, called just "photo.jpg", for one that the app has drawn itself. */
    public static String unnamed(String path) {
        try {
            final File source = new File(path);
            final int dot = path.lastIndexOf('.');
            final String extension = dot > path.lastIndexOf('/') ? path.substring(dot).toLowerCase(Locale.ROOT) : ".jpg";
            final File target = new File(newFolder(), "photo" + extension);
            MediaCleaner.copy(source, target, source.length());
            return target.getAbsolutePath();
        } catch (Throwable e) {
            FileLog.e(e);
            return path;
        }
    }

    /** A new folder for a file the app makes to send it. It is emptied together with the cleaned copies. */
    static File newFolder() throws java.io.IOException {
        final File cache = FileLoader.getDirectory(FileLoader.MEDIA_DIR_CACHE);
        removeOld(cache);
        final File folder = new File(cache, FOLDER + "file_" + System.currentTimeMillis() + "_" + NEXT.incrementAndGet()); // photos of an album are made at once
        if (!folder.isDirectory() && !folder.mkdirs()) {
            throw new java.io.IOException("folder");
        }
        return folder;
    }

    private static void removeOld(File cache) {
        final File[] folders = cache.listFiles((dir, name) -> name.startsWith(FOLDER));
        if (folders == null) return;
        for (File folder : folders) {
            if (System.currentTimeMillis() - folder.lastModified() < KEEP_MS) continue;
            final File[] files = folder.listFiles();
            if (files != null) for (File file : files) file.delete();
            folder.delete();
        }
    }
}
