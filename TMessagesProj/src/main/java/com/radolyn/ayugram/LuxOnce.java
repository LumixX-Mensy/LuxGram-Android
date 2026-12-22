/*
 * LuxGram. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.ImageLocation;
import org.telegram.messenger.MediaController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesStorage;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.messenger.secretmedia.EncryptedFileInputStream;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Components.BulletinFactory;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;

/**
 * Photos and videos that disappear after one view or after a few seconds.
 * They stay on this phone. The sender learns that one was opened only when the user burns it, by hand or with the option for that;
 * the picture stays here even then, faded and with a mark. Secret chats keep their own rules.
 */
public final class LuxOnce implements NotificationCenter.NotificationCenterDelegate {

    // ---- what a message is

    /** The server's answer for a photo that is no longer there: a timer and nothing else. */
    public static boolean isEmpty(TLRPC.Message message) {
        final TLRPC.MessageMedia media = message == null ? null : MessageObject.getMedia(message);
        if (media == null || media.ttl_seconds == 0) {
            return false;
        }
        if (media instanceof TLRPC.TL_messageMediaPhoto) {
            return media.photo == null || media.photo instanceof TLRPC.TL_photoEmpty;
        }
        return media instanceof TLRPC.TL_messageMediaDocument && (media.document == null || media.document instanceof TLRPC.TL_documentEmpty);
    }

    public static boolean isOnce(TLRPC.Message message) {
        return message != null && !(message instanceof TLRPC.TL_message_secret) && MessageObject.isSecretMedia(message) && !isEmpty(message);
    }

    /** It stays here, whatever happens to it on the server. */
    public static boolean keeps(MessageObject message) {
        return ExtraOption.KEEP_ONCE.on && message != null && isOnce(message.messageOwner);
    }

    /** The sender knows that it was opened; only this phone still has it. */
    public static boolean burnt(MessageObject message) {
        return message != null && message.messageOwner != null && message.messageOwner.luxBurnt && keeps(message);
    }

    /** Blurred until it is opened. A photo that burned has nothing to hide any more. */
    public static boolean covered(MessageObject message) {
        return message.needDrawBluredPreview() && !(message.type == MessageObject.TYPE_PHOTO && burnt(message));
    }

    static boolean canBurn(MessageObject message) {
        return keeps(message) && !message.isOutOwner() && message.getId() > 0 && !message.scheduled && !message.messageOwner.luxBurnt;
    }

    static boolean canSave(MessageObject message) {
        return message != null && isOnce(message.messageOwner) && !message.isVoice() && !message.isRoundVideo() && message.getId() > 0;
    }

    /** Those of the list the server sent without their photo, null when there are none. */
    public static ArrayList<TLRPC.Message> emptied(ArrayList<TLRPC.Message> messages) {
        if (messages == null || !ExtraOption.KEEP_ONCE.on) {
            return null;
        }
        ArrayList<TLRPC.Message> found = null;
        for (int i = 0; i < messages.size(); i++) {
            final TLRPC.Message message = messages.get(i);
            if (message != null && message.media != null && message.media.ttl_seconds != 0 && isEmpty(message)) {
                if (found == null) {
                    found = new ArrayList<>();
                }
                found.add(message);
            }
        }
        return found;
    }

    // ---- opening

    /** Called when the user opens it. */
    public static void saveOpened(BaseFragment fragment, MessageObject message) {
        if (ExtraOption.SAVE_ONCE.on && canSave(message) && !message.isOutOwner() && !store().getBoolean(key(message), false)) {
            save(fragment, message, false);
        }
    }

    /** What has to run once it is on the screen, null for nothing. */
    public static Runnable burnOpened(BaseFragment fragment, MessageObject message) {
        return ExtraOption.BURN_ONCE.on && canBurn(message) ? () -> burn(fragment, message, false) : null;
    }

    // ---- burning

    /** Tells the sender that it was opened. The server deletes it then, so it has to be on this phone before. */
    public static void burn(BaseFragment fragment, MessageObject message, boolean byHand) {
        if (!canBurn(message)) {
            return;
        }
        if (file(message) == null) {
            load(fragment, message, () -> burn(fragment, message, byHand));
            return;
        }
        final int account = message.currentAccount;
        final long dialogId = message.getDialogId();
        final ArrayList<Integer> ids = new ArrayList<>();
        ids.add(message.getId());
        message.messageOwner.luxBurnt = true;
        MessagesStorage.getInstance(account).markMessagesContentAsRead(dialogId, ids, 0, 0);
        NotificationCenter.getInstance(account).postNotificationName(NotificationCenter.messagesReadContent, dialogId, ids);
        AyuGhost.readContents(account, dialogId, message.getId());
        if (byHand && fragment != null && fragment.getParentActivity() != null) {
            BulletinFactory.of(fragment).createImageBulletin(R.drawable.lux_burn, AyuStrings.get(AyuStrings.BURNT_DONE)).show();
        }
    }

    /** The server or another device of the user says that it was opened. */
    public static boolean contentRead(MessageObject message) {
        if (!keeps(message)) {
            return false;
        }
        message.messageOwner.luxBurnt = true;
        message.forceUpdate = true;
        return true;
    }

    // ---- the gallery

    public static void save(BaseFragment fragment, MessageObject message, boolean byHand) {
        if (!canSave(message)) {
            return;
        }
        final File source = file(message);
        if (source == null) {
            load(fragment, message, () -> save(fragment, message, byHand));
            return;
        }
        final Activity activity = fragment == null ? null : fragment.getParentActivity();
        final Context context = activity != null ? activity : ApplicationLoader.applicationContext;
        final boolean video = message.getDocument() != null && !message.isPhoto();
        Utilities.globalQueue.postRunnable(() -> {
            File plain = null;
            try {
                plain = plain(source);
            } catch (Exception e) {
                FileLog.e(e);
            }
            final File ready = plain;
            AndroidUtilities.runOnUIThread(() -> {
                if (ready == null) {
                    if (byHand && fragment != null && fragment.getParentActivity() != null) {
                        BulletinFactory.of(fragment).createErrorBulletin(AyuStrings.get(AyuStrings.ONCE_NOT_SAVED)).show();
                    }
                    return;
                }
                MediaController.saveFile(ready.getAbsolutePath(), context, video ? 1 : 0, null, null, uri -> {
                    forget(source, ready);
                    store().edit().putBoolean(key(message), true).apply();
                    if (fragment != null && fragment.getParentActivity() != null) {
                        BulletinFactory.createSaveToGalleryBulletin(fragment, video, fragment.getResourceProvider()).show();
                    }
                }, false);
                AndroidUtilities.runOnUIThread(() -> forget(source, ready), 120_000);
            });
        });
    }

    private static void forget(File source, File copy) {
        if (copy != source && copy.exists() && !copy.delete()) {
            copy.deleteOnExit();
        }
    }

    private static SharedPreferences store() {
        return ApplicationLoader.applicationContext.getSharedPreferences("luxonce", Context.MODE_PRIVATE);
    }

    private static String key(MessageObject message) {
        return message.currentAccount + "_" + message.getDialogId() + "_" + message.getId();
    }

    // ---- the file

    /** The file on this phone, encrypted or not; null when it was not downloaded. */
    private static File file(MessageObject message) {
        final String attach = message.messageOwner.attachPath;
        if (!TextUtils.isEmpty(attach)) {
            final File sent = new File(attach);
            if (sent.isFile() && sent.length() > 0) return sent;
        }
        for (int i = 0; i < 2; i++) {
            final File file = FileLoader.getInstance(message.currentAccount).getPathToMessage(message.messageOwner, i == 1, true);
            if (file == null || TextUtils.isEmpty(file.getPath())) continue;
            final File encrypted = new File(file.getAbsolutePath() + ".enc");
            if (encrypted.length() > 0 && keyFile(encrypted).length() > 0) return encrypted;
            if (file.isFile() && file.length() > 0) return file;
        }
        return null;
    }

    private static File keyFile(File encrypted) {
        return new File(FileLoader.getInternalCacheDir(), encrypted.getName() + ".key");
    }

    /** The file itself, or a readable copy of an encrypted one. */
    private static File plain(File source) throws Exception {
        final String name = source.getName();
        if (!name.endsWith(".enc")) {
            return source;
        }
        final String usual = name.substring(0, name.length() - 4);
        final int dot = usual.lastIndexOf('.');
        final File copy = new File(FileLoader.getDirectory(FileLoader.MEDIA_DIR_CACHE),
                "lux_once_" + Math.abs(Utilities.random.nextInt()) + (dot < 0 ? ".jpg" : usual.substring(dot)));
        try (EncryptedFileInputStream in = new EncryptedFileInputStream(source, keyFile(source)); FileOutputStream out = new FileOutputStream(copy)) {
            final byte[] buffer = new byte[64 * 1024];
            int count;
            while ((count = in.read(buffer, 0, buffer.length)) > 0) {
                out.write(buffer, 0, count);
            }
        }
        return copy;
    }

    // ---- downloading before something that needs the file

    private final int account;
    private final String name;
    private final Runnable then;

    private LuxOnce(int account, String name, Runnable then) {
        this.account = account;
        this.name = name;
        this.then = then;
    }

    private static void load(BaseFragment fragment, MessageObject message, Runnable then) {
        final FileLoader loader = FileLoader.getInstance(message.currentAccount);
        final TLRPC.Document document = message.getDocument();
        final TLRPC.PhotoSize photo = document != null ? null : FileLoader.getClosestPhotoSizeWithSize(message.photoThumbs, AndroidUtilities.getPhotoSize(true));
        final String name = document != null ? FileLoader.getAttachFileName(document) : photo != null ? FileLoader.getAttachFileName(photo) : null;
        if (TextUtils.isEmpty(name)) {
            return;
        }
        final LuxOnce waiting = new LuxOnce(message.currentAccount, name, then);
        waiting.listen(true);
        if (document != null) {
            loader.loadFile(document, message, FileLoader.PRIORITY_HIGH, message.shouldEncryptPhotoOrVideo() ? 2 : 0);
        } else {
            loader.loadFile(ImageLocation.getForObject(photo, message.photoThumbsObject), message, null, FileLoader.PRIORITY_HIGH, message.shouldEncryptPhotoOrVideo() ? 2 : 0);
        }
        if (fragment != null && fragment.getParentActivity() != null) {
            BulletinFactory.of(fragment).createImageBulletin(R.drawable.lux_burn, AyuStrings.get(AyuStrings.ONCE_LOADING)).show();
        }
    }

    private void listen(boolean on) {
        final NotificationCenter center = NotificationCenter.getInstance(account);
        for (int event : new int[]{NotificationCenter.fileLoaded, NotificationCenter.fileLoadFailed}) {
            if (on) center.addObserver(this, event); else center.removeObserver(this, event);
        }
    }

    private boolean tried;

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        if (tried || !name.equals(args[0])) {
            return;
        }
        tried = true;
        AndroidUtilities.runOnUIThread(() -> {
            listen(false);
            if (id == NotificationCenter.fileLoaded) {
                then.run();
            }
        });
    }
}
