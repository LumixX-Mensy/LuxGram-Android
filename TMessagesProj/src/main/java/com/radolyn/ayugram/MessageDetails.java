/*
 * LuxGram. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.BitmapFactory;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;
import android.text.TextUtils;

import androidx.core.content.FileProvider;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Components.BulletinFactory;

import java.io.File;
import java.util.Locale;

import static com.radolyn.ayugram.AyuStrings.get;

/** What a message and its file really are: the resolution and bitrate are read from the file itself. */
public final class MessageDetails {

    private MessageDetails() {}

    public static void copyPhoto(BaseFragment fragment, MessageObject message) {
        final File file = findFile(fragment, message);
        try {
            if (file == null) {
                throw new IllegalStateException("not downloaded");
            }
            final Context context = ApplicationLoader.applicationContext;
            final Uri uri = FileProvider.getUriForFile(context, ApplicationLoader.getApplicationId() + ".provider", file);
            ((ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE))
                    .setPrimaryClip(ClipData.newUri(context.getContentResolver(), "photo", uri));
            BulletinFactory.of(fragment).createCopyBulletin(get(AyuStrings.PHOTO_COPIED)).show();
        } catch (Exception e) {
            FileLog.e(e);
            BulletinFactory.of(fragment).createErrorBulletin(get(AyuStrings.PHOTO_NOT_COPIED)).show();
        }
    }

    public static void show(BaseFragment fragment, MessageObject message) {
        final StringBuilder text = new StringBuilder();
        line(text, "ID", String.valueOf(message.getId()));
        line(text, get(AyuStrings.DETAIL_CHAT), String.valueOf(message.getDialogId()));
        if (message.getSenderId() != 0 && message.getSenderId() != message.getDialogId()) {
            line(text, get(AyuStrings.DETAIL_SENDER), String.valueOf(message.getSenderId()));
        }
        line(text, get(AyuStrings.DETAIL_SENT), date(message.messageOwner.date));
        if (message.messageOwner.edit_date != 0 && !message.messageOwner.edit_hide) {
            line(text, get(AyuStrings.DETAIL_EDITED), date(message.messageOwner.edit_date));
        }
        if (message.messageOwner.fwd_from != null) {
            line(text, get(AyuStrings.DETAIL_ORIGINAL), date(message.messageOwner.fwd_from.date));
        }
        final TLRPC.Document document = message.getDocument();
        final TLRPC.MessageMedia media = MessageObject.getMedia(message.messageOwner);
        if (document != null) {
            final String name = FileLoader.getDocumentFileName(document);
            if (!TextUtils.isEmpty(name)) {
                line(text, get(AyuStrings.DETAIL_FILE), name);
            }
            line(text, get(AyuStrings.DETAIL_TYPE), document.mime_type);
            line(text, get(AyuStrings.DETAIL_SIZE), AndroidUtilities.formatFileSize(document.size));
            if (document.dc_id > 0) {
                line(text, "DC", String.valueOf(document.dc_id));
            }
        } else if (media != null && media.photo != null && media.photo.dc_id > 0) {
            line(text, "DC", String.valueOf(media.photo.dc_id));
        }
        final File file = findFile(fragment, message);
        if (file == null || !message.isVideo() && !message.isRoundVideo() && !message.isPhoto() && !message.isGif()) {
            open(fragment, text);
            return;
        }
        Utilities.globalQueue.postRunnable(() -> {
            try {
                if (message.isPhoto()) {
                    readPhoto(text, file);
                } else {
                    readVideo(text, file);
                }
            } catch (Exception e) {
                FileLog.e(e);
            }
            AndroidUtilities.runOnUIThread(() -> open(fragment, text));
        });
    }

    private static void readPhoto(StringBuilder text, File file) {
        final BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(file.getAbsolutePath(), options);
        line(text, get(AyuStrings.DETAIL_RESOLUTION), options.outWidth + " × " + options.outHeight);
        line(text, get(AyuStrings.DETAIL_SIZE), AndroidUtilities.formatFileSize(file.length()));
    }

    private static void readVideo(StringBuilder text, File file) throws Exception {
        final MediaExtractor extractor = new MediaExtractor();
        try {
            extractor.setDataSource(file.getAbsolutePath());
            for (int track = 0; track < extractor.getTrackCount(); track++) {
                final MediaFormat format = extractor.getTrackFormat(track);
                final String mime = format.getString(MediaFormat.KEY_MIME);
                if (mime == null || !mime.startsWith("video/")) {
                    continue;
                }
                extractor.selectTrack(track);
                long bytes = 0, first = Long.MAX_VALUE, last = Long.MIN_VALUE;
                int frames = 0;
                while (extractor.getSampleTime() >= 0) {
                    bytes += extractor.getSampleSize();
                    first = Math.min(first, extractor.getSampleTime());
                    last = Math.max(last, extractor.getSampleTime());
                    frames++;
                    if (!extractor.advance()) {
                        break;
                    }
                }
                line(text, get(AyuStrings.DETAIL_RESOLUTION),
                        format.getInteger(MediaFormat.KEY_WIDTH) + " × " + format.getInteger(MediaFormat.KEY_HEIGHT));
                line(text, get(AyuStrings.DETAIL_CODEC), mime.substring(6).toUpperCase(Locale.US));
                if (frames > 1 && last > first) {
                    final double seconds = (last - first) / 1e6 * frames / (frames - 1);
                    line(text, get(AyuStrings.DETAIL_FRAMES), String.format(Locale.US, "%.1f", frames / seconds));
                    line(text, get(AyuStrings.DETAIL_BITRATE),
                            String.format(Locale.US, "%.1f ", bytes * 8 / seconds / 1e6) + get(AyuStrings.MEGABITS));
                }
                return;
            }
        } finally {
            extractor.release();
        }
    }

    private static File findFile(BaseFragment fragment, MessageObject message) {
        if (!TextUtils.isEmpty(message.messageOwner.attachPath)) {
            final File file = new File(message.messageOwner.attachPath);
            if (file.exists()) {
                return file;
            }
        }
        final File file = FileLoader.getInstance(fragment.getCurrentAccount()).getPathToMessage(message.messageOwner);
        return file != null && file.exists() && file.length() > 0 ? file : null;
    }

    private static void line(StringBuilder text, String name, String value) {
        if (TextUtils.isEmpty(value)) {
            return;
        }
        if (text.length() > 0) {
            text.append('\n');
        }
        text.append(name).append(": ").append(value);
    }

    private static String date(int date) {
        final LocaleController locale = LocaleController.getInstance();
        final long time = date * 1000L;
        return locale.getFormatterYearMax().format(time) + " " + locale.getFormatterDayWithSeconds().format(time);
    }

    private static void open(BaseFragment fragment, CharSequence text) {
        if (fragment.getParentActivity() == null || fragment.isFinished) {
            return;
        }
        final AlertDialog.Builder builder = new AlertDialog.Builder(fragment.getParentActivity(), fragment.getResourceProvider());
        builder.setTitle(get(AyuStrings.MENU_DETAILS));
        builder.setMessage(text);
        builder.setPositiveButton(LocaleController.getString(R.string.OK), null);
        builder.setNeutralButton(LocaleController.getString(R.string.Copy), (dialog, which) -> AndroidUtilities.addToClipboard(text));
        fragment.showDialog(builder.create());
    }
}
