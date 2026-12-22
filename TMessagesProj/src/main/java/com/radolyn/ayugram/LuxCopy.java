/*
 * LuxGram. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

import android.graphics.Bitmap;
import android.text.TextUtils;
import android.widget.Toast;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.ImageLoader;
import org.telegram.messenger.ImageLocation;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessageSuggestionParams;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.SendMessagesHelper;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.SerializedData;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;

import java.io.File;
import java.util.ArrayList;

/**
 * Forwarding from chats that forbid it. The server refuses a real forward from them, so the message goes as a new one:
 * the text as it is, a photo or a file after it has been downloaded, one after another and in the same order.
 * The mark "forwarded from" belongs to real forwards only, so the author is written as the first line of the copy.
 */
public final class LuxCopy implements NotificationCenter.NotificationCenterDelegate {

    /** Where the copies go and how: the same answers that a usual forward gets. */
    public static final class Target {
        public final long peer;
        public final boolean showAuthor, hideCaption, notify;
        public final int scheduleDate, scheduleRepeatPeriod;
        public final MessageObject topic;
        public final long payStars, monoForumPeer;
        public final MessageSuggestionParams suggestion;

        public Target(long peer, boolean showAuthor, boolean hideCaption, boolean notify, int scheduleDate, int scheduleRepeatPeriod, MessageObject topic,
                      long payStars, long monoForumPeer, MessageSuggestionParams suggestion) {
            this.peer = peer;
            this.showAuthor = showAuthor;
            this.hideCaption = hideCaption;
            this.notify = notify;
            this.scheduleDate = scheduleDate;
            this.scheduleRepeatPeriod = scheduleRepeatPeriod;
            this.topic = topic;
            this.payStars = payStars;
            this.monoForumPeer = monoForumPeer;
            this.suggestion = suggestion;
        }
    }

    private final int account;
    private final ArrayList<MessageObject> queue;
    private final Target target;
    private String waiting;
    /** the album that has the name of its author already */
    private long signed;
    private int failed;

    private LuxCopy(int account, ArrayList<MessageObject> queue, Target target) {
        this.account = account;
        this.queue = queue;
        this.target = target;
    }

    /** The author forbade to forward it, and it is something that can be sent anew. */
    public static boolean needed(int account, MessageObject message) {
        if (!ExtraOption.NO_FORWARD_LIMITS.on || message == null || message.messageOwner == null || message.getId() <= 0 || message.needDrawBluredPreview()) {
            return false;
        }
        return (message.messageOwner.noforwards || protectedChat(account, message.getDialogId())) && (isText(message) || attachment(message) != null);
    }

    private static boolean protectedChat(int account, long dialogId) {
        final MessagesController controller = MessagesController.getInstance(account);
        if (dialogId < 0) {
            final TLRPC.Chat chat = controller.getChat(-dialogId);
            return chat != null && chat.noforwards;
        }
        final TLRPC.UserFull user = controller.getUserFull(dialogId);
        return user != null && (user.noforwards_peer_enabled || user.noforwards_my_enabled);
    }

    private static boolean isText(MessageObject message) {
        final TLRPC.MessageMedia media = MessageObject.getMedia(message.messageOwner);
        return (media == null || media instanceof TLRPC.TL_messageMediaEmpty || media instanceof TLRPC.TL_messageMediaWebPage)
                && !TextUtils.isEmpty(message.messageOwner.message);
    }

    /** The photo or the document of the message, null when there is neither. */
    private static TLObject attachment(MessageObject message) {
        final TLRPC.MessageMedia media = MessageObject.getMedia(message.messageOwner);
        if (media instanceof TLRPC.TL_messageMediaPhoto && media.photo instanceof TLRPC.TL_photo) return media.photo;
        if (media instanceof TLRPC.TL_messageMediaDocument && media.document instanceof TLRPC.TL_document) return media.document;
        return null;
    }

    public static void send(int account, ArrayList<MessageObject> messages, Target target) {
        for (MessageObject message : messages) {
            if (!isText(message) && file(account, message) == null) {
                toast(AyuStrings.COPY_LOADING);
                break;
            }
        }
        new LuxCopy(account, new ArrayList<>(messages), target).next();
    }

    private static void toast(String[] text) {
        Toast.makeText(ApplicationLoader.applicationContext, AyuStrings.get(text), Toast.LENGTH_LONG).show();
    }

    private static TLRPC.PhotoSize largest(TLRPC.Photo photo) {
        return FileLoader.getClosestPhotoSizeWithSize(photo.sizes, AndroidUtilities.getPhotoSize(true), false, null, true);
    }

    /** The whole file on the phone, null when it has to be downloaded. */
    private static File file(int account, MessageObject message) {
        final String attach = message.messageOwner.attachPath;
        if (!TextUtils.isEmpty(attach)) {
            final File sent = new File(attach);
            if (sent.isFile() && sent.length() > 0) return sent;
        }
        for (int i = 0; i < 2; i++) {
            final File found = FileLoader.getInstance(account).getPathToMessage(message.messageOwner, i == 1, true);
            if (found != null && found.isFile() && found.length() > 0) return found;
        }
        return null;
    }

    private void next() {
        if (queue.isEmpty()) {
            if (failed > 0) toast(AyuStrings.COPY_FAILED);
            return;
        }
        final MessageObject message = queue.get(0);
        try {
            if (isText(message)) {
                final TLRPC.MessageMedia media = MessageObject.getMedia(message.messageOwner);
                sendText(new Words(author(message), message.messageOwner.message, message.messageOwner.entities), media instanceof TLRPC.TL_messageMediaWebPage ? media.webpage : null);
                done(true);
                return;
            }
            final File file = file(account, message);
            if (file != null) {
                sendFile(message, file);
            } else {
                load(message);
            }
        } catch (Throwable e) {
            FileLog.e(e);
            done(false);
        }
    }

    private void done(boolean success) {
        if (!success) failed++;
        queue.remove(0);
        next();
    }

    // ---- download

    private void load(MessageObject message) {
        final TLObject attachment = attachment(message);
        final FileLoader loader = FileLoader.getInstance(account);
        if (attachment instanceof TLRPC.Photo) {
            final TLRPC.PhotoSize size = largest((TLRPC.Photo) attachment);
            waiting = FileLoader.getAttachFileName(size);
            listen(true);
            loader.loadFile(ImageLocation.getForPhoto(size, (TLRPC.Photo) attachment), message, "jpg", FileLoader.PRIORITY_HIGH, 0);
        } else {
            waiting = FileLoader.getAttachFileName(attachment);
            listen(true);
            loader.loadFile((TLRPC.Document) attachment, message, FileLoader.PRIORITY_HIGH, 0);
        }
    }

    private void listen(boolean on) {
        final NotificationCenter center = NotificationCenter.getInstance(account);
        for (int event : new int[]{NotificationCenter.fileLoaded, NotificationCenter.fileLoadFailed}) {
            if (on) center.addObserver(this, event); else center.removeObserver(this, event);
        }
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        if (waiting == null || !waiting.equals(args[0])) return;
        waiting = null;
        listen(false);
        final MessageObject message = queue.get(0);
        final File file = id == NotificationCenter.fileLoaded ? args.length > 1 && args[1] instanceof File ? (File) args[1] : file(this.account, message) : null;
        if (file != null && file.isFile()) {
            sendFile(message, file);
        } else {
            done(false);
        }
    }

    // ---- send

    private void sendText(Words words, TLRPC.WebPage page) {
        final int limit = MessagesController.getInstance(account).maxMessageLength;
        if (words.author != null && words.length() > limit) {
            sendText(new Words(words.author, null, null), null);
            words = new Words(null, words.text, words.entities);
        }
        send(SendMessagesHelper.SendMessageParams.of(words.whole(), target.peer, null, target.topic, page, page != null,
                words.wholeEntities(), null, null, target.notify, target.scheduleDate, target.scheduleRepeatPeriod, null, false));
    }

    private void sendFile(MessageObject message, File file) {
        final Words words = new Words(author(message), target.hideCaption ? null : message.messageOwner.message, message.messageOwner.entities);
        final boolean wordless = message.isAnyKindOfSticker() || message.isRoundVideo();
        final boolean apart = wordless || words.length() > MessagesController.getInstance(account).getCaptionMaxLengthLimit();
        if (apart && words.author != null) {
            sendText(new Words(words.author, null, null), null);
        }
        final Words caption = apart ? new Words(null, null, null) : words;
        Utilities.globalQueue.postRunnable(() -> {
            SendMessagesHelper.SendMessageParams params = null;
            try {
                params = attachment(message) instanceof TLRPC.Photo ? photo(message, file, caption) : document(message, file, caption);
            } catch (Throwable e) {
                FileLog.e(e);
            }
            final SendMessagesHelper.SendMessageParams ready = params;
            AndroidUtilities.runOnUIThread(() -> {
                if (ready != null) send(ready);
                if (ready != null && apart && !TextUtils.isEmpty(words.text)) sendText(new Words(null, words.text, words.entities), null);
                done(ready != null);
            });
        });
    }

    private void send(SendMessagesHelper.SendMessageParams params) {
        params.payStars = target.payStars;
        params.monoForumPeer = target.monoForumPeer;
        params.suggestionParams = target.suggestion;
        SendMessagesHelper.getInstance(account).sendMessage(params);
    }

    private SendMessagesHelper.SendMessageParams photo(MessageObject message, File file, Words caption) {
        final TLRPC.PhotoSize size = largest((TLRPC.Photo) attachment(message));
        final boolean large = size != null && Math.max(size.w, size.h) > AndroidUtilities.getPhotoSize(false);
        final TLRPC.TL_photo photo = SendMessagesHelper.getInstance(account).generatePhotoSizes(null, file.getAbsolutePath(), null, large);
        return photo == null ? null : SendMessagesHelper.SendMessageParams.of(photo, null, target.peer, null, target.topic, caption.whole(), caption.wholeEntities(),
                null, null, target.notify, target.scheduleDate, target.scheduleRepeatPeriod, 0, null, false, message.hasMediaSpoilers());
    }

    private SendMessagesHelper.SendMessageParams document(MessageObject message, File file, Words caption) throws java.io.IOException {
        final TLRPC.Document source = (TLRPC.Document) attachment(message);
        // the file of a sent message is moved to its new place, so the original has to stay where it is
        final String name = file.getName();
        final int dot = name.lastIndexOf('.');
        final File copy = new File(FileLoader.getDirectory(FileLoader.MEDIA_DIR_CACHE), "lux_copy_" + Math.abs(Utilities.random.nextLong()) + (dot < 0 ? "" : name.substring(dot)));
        if (!AndroidUtilities.copyFile(file, copy)) {
            return null;
        }
        final TLRPC.TL_document document = new TLRPC.TL_document();
        document.file_reference = new byte[0];
        document.date = (int) (System.currentTimeMillis() / 1000);
        document.mime_type = source.mime_type == null ? "" : source.mime_type;
        document.size = copy.length();
        document.attributes = new ArrayList<>(source.attributes);
        if (document.mime_type.startsWith("video/")) {
            final Bitmap frame = SendMessagesHelper.createVideoThumbnailAtTime(copy.getAbsolutePath(), 0);
            final TLRPC.PhotoSize thumb = frame == null ? null : ImageLoader.scaleAndSaveImage(frame, 320, 320, 80, false);
            if (thumb != null) {
                document.thumbs.add(thumb);
                document.flags |= 1;
            }
        }
        return SendMessagesHelper.SendMessageParams.of(document, null, copy.getAbsolutePath(), target.peer, null, target.topic, caption.whole(), caption.wholeEntities(),
                null, null, target.notify, target.scheduleDate, target.scheduleRepeatPeriod, 0, null, null, false, message.hasMediaSpoilers());
    }

    // ---- the author

    /** "Forwarded from" for the first line, null when it must not be there: the sender chose to hide it or the album has it already. */
    private String[] author(MessageObject message) {
        final long album = message.getGroupId();
        if (!target.showAuthor || album != 0 && album == signed) {
            return null;
        }
        final String original = message.getForwardedName();
        final long from = message.getFromChatId(), chat = message.getDialogId();
        String name = !TextUtils.isEmpty(original) ? original : DialogObject.getName(account, from != 0 ? from : chat);
        if (TextUtils.isEmpty(name)) {
            return null;
        }
        signed = album;
        final boolean place = TextUtils.isEmpty(original) && chat < 0 && from != 0 && from != chat;
        return new String[]{name, place ? DialogObject.getName(account, chat) : ""};
    }

    /** The text of a copy: the line about the author, then what was written. */
    private static final class Words {
        final String[] author;
        final String text, line;
        final ArrayList<TLRPC.MessageEntity> entities;

        Words(String[] author, String text, ArrayList<TLRPC.MessageEntity> entities) {
            this.author = author;
            this.text = text;
            this.entities = entities;
            this.line = author == null ? "" : AyuStrings.get(AyuStrings.FORWARDED_FROM) + " " + author[0] + (TextUtils.isEmpty(author[1]) ? "" : " · " + author[1]);
        }

        private String gap() {
            return line.isEmpty() || TextUtils.isEmpty(text) ? "" : "\n\n";
        }

        String whole() {
            return line + gap() + (text == null ? "" : text);
        }

        int length() {
            return whole().length();
        }

        ArrayList<TLRPC.MessageEntity> wholeEntities() {
            final ArrayList<TLRPC.MessageEntity> result = new ArrayList<>();
            if (author != null) {
                final TLRPC.TL_messageEntityBold bold = new TLRPC.TL_messageEntityBold();
                bold.offset = AyuStrings.get(AyuStrings.FORWARDED_FROM).length() + 1;
                bold.length = author[0].length();
                result.add(bold);
            }
            if (entities == null || TextUtils.isEmpty(text)) {
                return result;
            }
            final int shift = line.length() + gap().length();
            for (TLRPC.MessageEntity entity : entities) {
                // links, names and tags are found by the server itself
                if (entity instanceof TLRPC.TL_messageEntityBold || entity instanceof TLRPC.TL_messageEntityItalic || entity instanceof TLRPC.TL_messageEntityUnderline
                        || entity instanceof TLRPC.TL_messageEntityStrike || entity instanceof TLRPC.TL_messageEntitySpoiler || entity instanceof TLRPC.TL_messageEntityCode
                        || entity instanceof TLRPC.TL_messageEntityPre || entity instanceof TLRPC.TL_messageEntityBlockquote || entity instanceof TLRPC.TL_messageEntityTextUrl
                        || entity instanceof TLRPC.TL_messageEntityCustomEmoji) {
                    final SerializedData data = new SerializedData();
                    entity.serializeToStream(data);
                    final SerializedData read = new SerializedData(data.toByteArray());
                    final TLRPC.MessageEntity moved = TLRPC.MessageEntity.TLdeserialize(read, read.readInt32(false), false);
                    data.cleanup();
                    read.cleanup();
                    if (moved != null) {
                        moved.offset += shift;
                        result.add(moved);
                    }
                }
            }
            return result;
        }
    }
}
