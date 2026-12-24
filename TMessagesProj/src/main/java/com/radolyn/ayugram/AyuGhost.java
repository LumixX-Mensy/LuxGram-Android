/*
 * AyuGram features ported to Telegram for Android 13.4.6.
 * Based on AyuGram4A (c) Radolyn, 2023. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

import org.telegram.messenger.ChatObject;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.RequestDelegate;
import org.telegram.tgnet.RequestDelegateTimestamp;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_account;
import org.telegram.tgnet.tl.TL_stories;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

/** Ghost mode: decides which requests must not reach the server. Called for every request, so it only checks types. */
public final class AyuGhost {

    /** Read requests the user asked for explicitly: they go through even in ghost mode. */
    private static final Set<TLObject> allowed = Collections.synchronizedSet(Collections.newSetFromMap(new IdentityHashMap<>()));

    /** Which chat a request is about when it does not say so itself. */
    private static final java.util.Map<TLObject, Long> chats = Collections.synchronizedMap(new IdentityHashMap<>());

    private AyuGhost() {}

    /** "This voice message was heard" carries only the number of the message. */
    public static void about(TLObject request, long dialogId) {
        chats.put(request, dialogId);
    }

    /** @return 0 when the request does not say which chat it is about */
    private static long dialogOf(TLObject request) {
        final Long known = chats.remove(request);
        if (known != null) return known;
        final TLRPC.InputPeer peer;
        if (request instanceof TLRPC.TL_messages_setTyping) peer = ((TLRPC.TL_messages_setTyping) request).peer;
        else if (request instanceof TLRPC.TL_messages_readHistory) peer = ((TLRPC.TL_messages_readHistory) request).peer;
        else if (request instanceof TLRPC.TL_messages_readDiscussion) peer = ((TLRPC.TL_messages_readDiscussion) request).peer;
        else if (request instanceof TLRPC.TL_messages_readSavedHistory) peer = ((TLRPC.TL_messages_readSavedHistory) request).parent_peer;
        else if (request instanceof TL_stories.TL_stories_readStories) peer = ((TL_stories.TL_stories_readStories) request).peer;
        else if (request instanceof TL_stories.TL_stories_incrementStoryViews) peer = ((TL_stories.TL_stories_incrementStoryViews) request).peer;
        else if (request instanceof TLRPC.TL_messages_setEncryptedTyping) return secret(((TLRPC.TL_messages_setEncryptedTyping) request).peer);
        else if (request instanceof TLRPC.TL_messages_readEncryptedHistory) return secret(((TLRPC.TL_messages_readEncryptedHistory) request).peer);
        else if (request instanceof TLRPC.TL_channels_readHistory) return channel(((TLRPC.TL_channels_readHistory) request).channel);
        else if (request instanceof TLRPC.TL_channels_readMessageContents) return channel(((TLRPC.TL_channels_readMessageContents) request).channel);
        else return 0;
        return peer == null ? 0 : DialogObject.getPeerDialogId(peer);
    }

    private static long secret(TLRPC.TL_inputEncryptedChat chat) {
        return chat == null ? 0 : DialogObject.makeEncryptedDialogId(chat.chat_id);
    }

    private static long channel(TLRPC.InputChannel channel) {
        return channel == null ? 0 : -channel.channel_id;
    }

    /** @return true when the request must not be sent; its callback gets a harmless answer instead. */
    public static boolean intercept(int account, TLObject request, RequestDelegate onComplete, RequestDelegateTimestamp onCompleteTimestamp) {
        if (request instanceof TL_account.updateStatus) {
            if (!AyuConfig.sendOnlinePackets) {
                ((TL_account.updateStatus) request).offline = true;
            }
            return false;
        }
        if (!isBlocked(request)) {
            return false;
        }
        final TLObject response = fakeResponse(request);
        Utilities.stageQueue.postRunnable(() -> {
            if (onComplete != null) {
                onComplete.run(response, null);
            } else if (onCompleteTimestamp != null) {
                onCompleteTimestamp.run(response, null, ConnectionsManager.getInstance(account).getCurrentTime());
            }
        });
        return true;
    }

    private static boolean isBlocked(TLObject request) {
        if (request instanceof TLRPC.TL_messages_setTyping || request instanceof TLRPC.TL_messages_setEncryptedTyping) {
            return LuxChatRules.hidesTyping(dialogOf(request));
        }
        if (request instanceof TL_stories.TL_stories_readStories || request instanceof TL_stories.TL_stories_incrementStoryViews) {
            return LuxChatRules.hidesStories(dialogOf(request));
        }
        if (request instanceof TLRPC.TL_messages_readHistory ||
            request instanceof TLRPC.TL_messages_readEncryptedHistory ||
            request instanceof TLRPC.TL_messages_readDiscussion ||
            request instanceof TLRPC.TL_messages_readSavedHistory ||
            request instanceof TLRPC.TL_messages_readMessageContents ||
            request instanceof TLRPC.TL_channels_readHistory ||
            request instanceof TLRPC.TL_channels_readMessageContents) {
            final long dialogId = dialogOf(request);
            return !allowed.remove(request) && LuxChatRules.hidesRead(dialogId);
        }
        return false;
    }

    private static TLObject fakeResponse(TLObject request) {
        if (request instanceof TLRPC.TL_messages_readHistory || request instanceof TLRPC.TL_messages_readMessageContents) {
            // pts = -1: processNewDifferenceParams ignores it
            final TLRPC.TL_messages_affectedMessages response = new TLRPC.TL_messages_affectedMessages();
            response.pts = -1;
            response.pts_count = 0;
            return response;
        }
        return new TLRPC.TL_boolTrue();
    }

    /** After a message is sent: the server shows us online and the chat stays unread for the other side; fix both. */
    public static void onRequestDone(int account, TLObject request, TLRPC.TL_error error) {
        if (error != null || AyuConfig.sendOnlinePackets && AyuConfig.sendReadPackets && !LuxChatRules.anyGhost()) {
            return;
        }
        final TLRPC.InputPeer peer;
        final int scheduleDate;
        if (request instanceof TLRPC.TL_messages_sendMessage) {
            peer = ((TLRPC.TL_messages_sendMessage) request).peer;
            scheduleDate = ((TLRPC.TL_messages_sendMessage) request).schedule_date;
        } else if (request instanceof TLRPC.TL_messages_sendMedia) {
            peer = ((TLRPC.TL_messages_sendMedia) request).peer;
            scheduleDate = ((TLRPC.TL_messages_sendMedia) request).schedule_date;
        } else if (request instanceof TLRPC.TL_messages_sendMultiMedia) {
            peer = ((TLRPC.TL_messages_sendMultiMedia) request).peer;
            scheduleDate = ((TLRPC.TL_messages_sendMultiMedia) request).schedule_date;
        } else {
            return;
        }
        if (scheduleDate != 0) {
            return;
        }
        final long dialogId = peer == null ? 0 : DialogObject.getPeerDialogId(peer);
        if (dialogId != 0 && AyuConfig.markReadAfterSend && LuxChatRules.hidesRead(dialogId)) {
            // only what was really opened on this device
            final Integer maxId = MessagesController.getInstance(account).dialogs_read_inbox_max.get(dialogId);
            if (maxId != null && maxId > 0) {
                markReadOnServer(account, dialogId, 0, maxId);
            }
        }
        if (!AyuConfig.sendOnlinePackets) {
            final TL_account.updateStatus status = new TL_account.updateStatus();
            status.offline = true;
            ConnectionsManager.getInstance(account).sendRequest(status, (response, err) -> {});
        }
    }

    public static void goOffline() {
        for (int account = 0; account < UserConfig.MAX_ACCOUNT_COUNT; account++) {
            if (UserConfig.isValidAccount(account)) {
                final TL_account.updateStatus status = new TL_account.updateStatus();
                status.offline = true;
                ConnectionsManager.getInstance(account).sendRequest(status, (response, error) -> {});
            }
        }
    }

    /** Tells the sender on purpose that a voice message was heard or a disappearing photo was opened. */
    static void readContents(int account, long dialogId, int id) {
        final MessagesController controller = MessagesController.getInstance(account);
        final TLRPC.InputChannel channel = DialogObject.isChatDialog(dialogId) && ChatObject.isChannel(controller.getChat(-dialogId)) ? controller.getInputChannel(-dialogId) : null;
        final TLObject request;
        if (channel != null) {
            final TLRPC.TL_channels_readMessageContents req = new TLRPC.TL_channels_readMessageContents();
            req.channel = channel;
            req.id.add(id);
            request = req;
        } else {
            final TLRPC.TL_messages_readMessageContents req = new TLRPC.TL_messages_readMessageContents();
            req.id.add(id);
            request = req;
        }
        allowed.add(request);
        ConnectionsManager.getInstance(account).sendRequest(request, (response, error) -> {
            if (response instanceof TLRPC.TL_messages_affectedMessages) {
                final TLRPC.TL_messages_affectedMessages res = (TLRPC.TL_messages_affectedMessages) response;
                controller.processNewDifferenceParams(-1, res.pts, -1, res.pts_count);
            }
        });
    }

    /** Sends a read receipt on purpose, whatever ghost mode says. */
    public static void markReadOnServer(int account, long dialogId, long topicId, int maxId) {
        if (DialogObject.isEncryptedDialog(dialogId)) {
            return;
        }
        final MessagesController controller = MessagesController.getInstance(account);
        final TLRPC.InputPeer peer = controller.getInputPeer(dialogId);
        final TLObject request;
        if (topicId != 0) {
            final TLRPC.TL_messages_readDiscussion req = new TLRPC.TL_messages_readDiscussion();
            req.peer = peer;
            req.msg_id = (int) topicId;
            req.read_max_id = maxId;
            request = req;
        } else if (peer instanceof TLRPC.TL_inputPeerChannel) {
            final TLRPC.TL_channels_readHistory req = new TLRPC.TL_channels_readHistory();
            req.channel = controller.getInputChannel(-dialogId);
            req.max_id = maxId;
            request = req;
        } else {
            final TLRPC.TL_messages_readHistory req = new TLRPC.TL_messages_readHistory();
            req.peer = peer;
            req.max_id = maxId;
            request = req;
        }
        allowed.add(request);
        ConnectionsManager.getInstance(account).sendRequest(request, (response, error) -> {
            if (response instanceof TLRPC.TL_messages_affectedMessages) {
                final TLRPC.TL_messages_affectedMessages res = (TLRPC.TL_messages_affectedMessages) response;
                controller.processNewDifferenceParams(-1, res.pts, -1, res.pts_count);
            }
        });
    }
}
