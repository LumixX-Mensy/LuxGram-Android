/*
 * AyuGram features ported to Telegram for Android 13.4.6.
 * Based on AyuGram4A (c) Radolyn, 2023. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

import androidx.collection.LongSparseArray;

import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.MessagesStorage;
import org.telegram.tgnet.TLRPC;

import java.util.ArrayList;
import java.util.HashSet;

/** Messages deleted on the server and kept on this device: how they survive a reset of the local history. */
public final class AyuDeleted {

    // custom_params starts with two little-endian ints, version and flags. The mark is bit 30 of the flags,
    // so it is in the first hex digit of byte 8. No params: the digit is empty.
    private static final String MARK = "substr(hex(substr(custom_params, 8, 1)), 1, 1)";
    private static final String DIGITS = " ('4','5','6','7','C','D','E','F')";
    /** condition for rows that carry the mark */
    public static final String KEPT = MARK + " IN" + DIGITS;
    /** condition for rows that may be erased when Telegram drops its copy of a chat */
    public static final String NOT_KEPT = MARK + " NOT IN" + DIGITS;

    private AyuDeleted() {}

    /**
     * The server answers with a page of history that has no kept messages: put them back in their places.
     * @param objects the page, newest first
     * @return users and chats of the added messages, null when nothing was added
     */
    public static TLRPC.messages_Messages addToServerPage(
        int account, ArrayList<MessageObject> objects, LongSparseArray<TLRPC.User> users, LongSparseArray<TLRPC.Chat> chats,
        long dialogId, long topicId, int loadType, int resCount, int count, int maxId, int lastMessageId
    ) {
        int newest = 0, oldest = Integer.MAX_VALUE;
        final HashSet<Integer> ids = new HashSet<>();
        for (int i = 0; i < objects.size(); i++) {
            final int id = objects.get(i).getId();
            if (isServerId(id)) {
                newest = Math.max(newest, id);
                oldest = Math.min(oldest, id);
                ids.add(id);
            }
        }
        final boolean older = loadType == 0, newer = loadType == 1, fromUnread = loadType == MessagesController.LOAD_FROM_UNREAD;
        if (ids.isEmpty() && !older && !newer && !fromUnread) {
            return null;
        }
        // Pages must meet without gaps, so that a message between two of them is not lost. Both bounds are exclusive.
        final int after, before;
        if (newer) {
            after = maxId;
        } else if (ids.isEmpty() || (older || fromUnread) && resCount < count) {
            after = 0;
        } else {
            after = oldest - 1;
        }
        final boolean reachedNewest;
        if (older) {
            reachedNewest = maxId <= 0;
        } else if (newer) {
            reachedNewest = resCount < count;
        } else {
            reachedNewest = ids.isEmpty() || (lastMessageId == 0 ? maxId == 0 : newest >= lastMessageId);
        }
        if (reachedNewest) {
            before = Integer.MAX_VALUE;
        } else if (older) {
            before = maxId;
        } else {
            before = newest + 1;
        }

        final TLRPC.messages_Messages kept = MessagesStorage.getInstance(account).ayuGetKeptMessagesSync(dialogId, topicId, after, before);
        if (kept.messages.isEmpty()) {
            return null;
        }
        for (TLRPC.User user : kept.users) {
            if (users.get(user.id) == null) {
                users.put(user.id, user);
            }
        }
        for (TLRPC.Chat chat : kept.chats) {
            if (chats.get(chat.id) == null) {
                chats.put(chat.id, chat);
            }
        }
        for (TLRPC.Message message : kept.messages) {
            if (ids.contains(message.id)) {
                continue;
            }
            int index = objects.size();
            for (int i = 0; i < objects.size(); i++) {
                final int id = objects.get(i).getId();
                if (isServerId(id) && id < message.id) {
                    index = i;
                    break;
                }
            }
            objects.add(index, new MessageObject(account, message, users, chats, true, false));
        }
        return kept;
    }

    private static boolean isServerId(int id) {
        return id > 0 && !MessageObject.isEphemeralMessageId(id);
    }
}
