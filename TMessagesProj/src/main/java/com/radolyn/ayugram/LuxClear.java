/*
 * LuxGram. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

import static com.radolyn.ayugram.LuxFragment.t;

import android.os.Bundle;
import android.util.SparseArray;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ChatObject;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.MessagesStorage;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_forum;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.Components.BulletinFactory;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;

/**
 * Empties a group, a channel or a discussion for everybody, as if it had just been created. Only messages are deleted here:
 * nothing in this class leaves a chat, deletes it or changes who owns it.
 */
public final class LuxClear {

    private static final int PAGE = 100;
    /** So many refused messages mean that the right to delete is missing. */
    private static final int TOO_MANY_REFUSED = 200;

    private static final Map<String, LuxClear> running = new HashMap<>();

    /** Whether the user may delete the messages of others here. */
    public static boolean allowed(TLRPC.Chat chat) {
        return chat != null && !ChatObject.isMonoForum(chat) && !ChatObject.isNotInChat(chat)
                && ChatObject.canUserDoAdminAction(chat, ChatObject.ACTION_DELETE_MESSAGES);
    }

    /** @param onlyMe clears the history on this account only, null where Telegram has no such thing. */
    public static void ask(BaseFragment fragment, TLRPC.Chat chat, TLRPC.ChatFull info, Runnable onlyMe) {
        if (fragment.getParentActivity() == null) return;
        final LuxClear now = running.get(key(fragment.getCurrentAccount(), chat.id));
        if (now != null) {
            now.show(fragment);
            return;
        }
        final boolean channel = ChatObject.isChannelAndNotMegaGroup(chat);
        final AlertDialog.Builder builder = new AlertDialog.Builder(fragment.getParentActivity(), fragment.getResourceProvider());
        builder.setTitle(t("Clear history", "Очистить историю"));
        builder.setMessage(channel
                ? t("Delete all posts of “" + chat.title + "” for all subscribers?\n\nThe channel itself, its subscribers, admins, rights and link stay.",
                        "Удалить все посты в канале «" + chat.title + "» у всех подписчиков?\n\nСам канал, подписчики, админы, права и ссылка останутся.")
                : t("Delete all messages of “" + chat.title + "” for all members?\n\nThe group itself, its members, admins, rights and link stay.",
                        "Удалить все сообщения в группе «" + chat.title + "» у всех участников?\n\nСама группа, участники, админы, права и ссылка останутся."));
        final CharSequence[] names = {t("Clear for everyone", "Очистить у всех"), t("Clear, except…", "Очистить, кроме…"), t("Only for me", "Только у меня")};
        final int[] icons = {R.drawable.msg_delete, R.drawable.outline_shield_check, R.drawable.msg_clear};
        final int count = onlyMe == null ? 2 : 3;
        builder.setItems(java.util.Arrays.copyOf(names, count), java.util.Arrays.copyOf(icons, count), (dialog, which) -> {
            if (which == 0) {
                askAgain(fragment, new LuxClear(fragment.getCurrentAccount(), chat, info));
            } else if (which == 1) {
                chooseExceptions(fragment, chat);
            } else {
                onlyMe.run();
            }
        });
        builder.setNegativeButton(LocaleController.getString(R.string.Cancel), null);
        final AlertDialog dialog = builder.create();
        fragment.showDialog(dialog);
        final int red = Theme.getColor(Theme.key_text_RedBold, fragment.getResourceProvider());
        dialog.setItemColor(0, red, red);
    }

    // ---- what is not to be deleted

    /** Opens the chat so that the messages which stay can be marked in it. */
    private static void chooseExceptions(BaseFragment fragment, TLRPC.Chat chat) {
        final Bundle args = new Bundle();
        args.putLong("chat_id", chat.id);
        args.putString("reportTitle", t("Exceptions", "Исключения"));
        args.putBoolean("luxExceptions", true);
        fragment.presentFragment(new ChatActivity(args));
    }

    public static String hint() {
        return t("Mark what will not be deleted", "Отметь, что не удалится");
    }

    public static String button(int count) {
        return count == 0 ? t("Clear, except…", "Очистить, кроме…") : t("Clear, except " + number(count), "Очистить, кроме " + number(count));
    }

    /** @param marked messages of this chat, @param old those from before the group became a supergroup */
    public static void askExcept(BaseFragment fragment, TLRPC.Chat chat, TLRPC.ChatFull info, SparseArray<MessageObject> marked, SparseArray<MessageObject> old) {
        if (fragment.getParentActivity() == null || marked.size() + old.size() == 0) return;
        final LuxClear now = running.get(key(fragment.getCurrentAccount(), chat.id));
        if (now != null) {
            now.show(fragment);
            return;
        }
        final LuxClear clear = new LuxClear(fragment.getCurrentAccount(), chat, info);
        clear.except = true;
        for (int i = 0; i < marked.size(); i++) {
            clear.keep.add(marked.keyAt(i));
            clear.keepTopics.add((int) MessageObject.getTopicId(clear.account, marked.valueAt(i).messageOwner, true));
        }
        for (int i = 0; i < old.size(); i++) {
            clear.keepOld.add(old.keyAt(i));
        }
        askAgain(fragment, clear);
    }

    private static void askAgain(BaseFragment fragment, LuxClear clear) {
        clear.history(0, 1, (messages, error) -> {
            if (fragment.getParentActivity() == null) return;
            if (messages == null) {
                BulletinFactory.of(fragment).createErrorBulletin(t("Telegram answered: ", "Telegram ответил: ") + error).show();
                return;
            }
            clear.total = Math.max(0, Math.max(messages.count, messages.messages.size()) - clear.keep.size());
            final AlertDialog.Builder builder = new AlertDialog.Builder(fragment.getParentActivity(), fragment.getResourceProvider());
            builder.setTitle(t("Delete for everyone?", "Точно удалить у всех?"));
            final int kept = clear.keep.size() + clear.keepOld.size();
            builder.setMessage(t("About " + number(clear.total) + " messages will be deleted. They can't be brought back.",
                    "Будет удалено примерно " + number(clear.total) + " сообщений. Вернуть их нельзя.")
                    + (kept == 0 ? "" : "\n\n" + t("Exceptions: " + number(kept) + ". They will not be deleted.", "Исключения: " + number(kept) + ". Они не удалятся.")));
            builder.setPositiveButton(LocaleController.getString(R.string.Delete), (dialog, which) -> clear.start(fragment));
            builder.setNegativeButton(LocaleController.getString(R.string.Cancel), null);
            builder.makeRed(AlertDialog.BUTTON_POSITIVE);
            fragment.showDialog(builder.create());
        });
    }

    private static String key(int account, long chatId) {
        return account + "_" + chatId;
    }

    private static String number(int value) {
        return LocaleController.formatNumber(value, ' ');
    }

    // ---- the work

    private interface OnHistory {
        void run(TLRPC.messages_Messages messages, String error);
    }

    private final int account;
    private final TLRPC.Chat chat;
    private final long oldGroup;
    /** Numbers of the messages that stay, in this chat and in the group it was before, and the topics they are in. */
    private final HashSet<Integer> keep = new HashSet<>(), keepOld = new HashSet<>(), keepTopics = new HashSet<>();
    private boolean except;

    private TLRPC.InputPeer peer;
    private boolean channel;
    private long dialogId;

    private int total, removed, removedBefore, refused, offset, pass;
    private boolean stopped;
    private AlertDialog progress;
    private BaseFragment fragment;

    private LuxClear(int account, TLRPC.Chat chat, TLRPC.ChatFull info) {
        this.account = account;
        this.chat = chat;
        oldGroup = info == null ? 0 : info.migrated_from_chat_id;
        target(chat.id, ChatObject.isChannel(chat));
    }

    private MessagesController controller() {
        return MessagesController.getInstance(account);
    }

    private void target(long chatId, boolean isChannel) {
        dialogId = -chatId;
        channel = isChannel;
        if (isChannel) {
            peer = controller().getInputPeer(dialogId);
        } else {
            // A group that became a supergroup is no longer among the chats, its number is enough.
            peer = new TLRPC.TL_inputPeerChat();
            peer.chat_id = chatId;
        }
        offset = pass = 0;
        removedBefore = removed;
    }

    private void start(BaseFragment fragment) {
        running.put(key(account, chat.id), this);
        show(fragment);
        if (!channel || !chat.creator || except) {
            page();
            return;
        }
        // Telegram does it at once for a chat that is not too large. Whatever is left goes in parts.
        final TLRPC.TL_channels_deleteHistory request = new TLRPC.TL_channels_deleteHistory();
        request.for_everyone = true;
        request.channel = controller().getInputChannel(chat.id);
        request.max_id = Integer.MAX_VALUE;
        send(request, (response, error) -> {
            if (response instanceof TLRPC.Updates) {
                controller().processUpdates((TLRPC.Updates) response, false);
            }
            page();
        });
    }

    private void page() {
        if (stopped) return;
        history(offset, PAGE, (messages, error) -> {
            if (stopped) return;
            if (messages == null) {
                if (dialogId != -chat.id) {
                    // The part from before the group became a supergroup can be out of reach.
                    finish(null);
                } else {
                    finish(error);
                }
                return;
            }
            if (messages.messages.isEmpty()) {
                pass++;
                if (offset != 0 && removed > removedBefore && pass < 3) {
                    // Something could be written meanwhile.
                    offset = 0;
                    removedBefore = removed;
                    page();
                } else if (oldGroup != 0 && dialogId == -chat.id) {
                    target(oldGroup, false);
                    page();
                } else {
                    finish(null);
                }
                return;
            }
            final ArrayList<Integer> ids = new ArrayList<>(), topics = new ArrayList<>();
            int lowest = Integer.MAX_VALUE;
            final HashSet<Integer> stay = dialogId == -chat.id ? keep : keepOld;
            for (TLRPC.Message message : messages.messages) {
                lowest = Math.min(lowest, message.id);
                if (stay.contains(message.id)) {
                    continue;
                }
                if (message.action instanceof TLRPC.TL_messageActionTopicCreate) {
                    if (!keepTopics.contains(message.id)) {
                        topics.add(message.id);
                    }
                } else if (!(message instanceof TLRPC.TL_messageEmpty) && !isRoot(message.action)) {
                    ids.add(message.id);
                }
            }
            offset = lowest;
            delete(ids, () -> deleteTopics(topics, this::page));
        });
    }

    /** The line that a chat begins with: Telegram never deletes it. */
    private static boolean isRoot(TLRPC.MessageAction action) {
        return action instanceof TLRPC.TL_messageActionChannelCreate || action instanceof TLRPC.TL_messageActionChannelMigrateFrom
                || action instanceof TLRPC.TL_messageActionChatMigrateTo || action instanceof TLRPC.TL_messageActionHistoryClear;
    }

    private void delete(ArrayList<Integer> ids, Runnable then) {
        if (stopped) return;
        if (ids.isEmpty()) {
            then.run();
            return;
        }
        final TLObject request;
        if (channel) {
            final TLRPC.TL_channels_deleteMessages r = new TLRPC.TL_channels_deleteMessages();
            r.channel = controller().getInputChannel(chat.id);
            r.id = ids;
            request = r;
        } else {
            final TLRPC.TL_messages_deleteMessages r = new TLRPC.TL_messages_deleteMessages();
            r.revoke = true;
            r.id = ids;
            request = r;
        }
        final boolean inChannel = channel;
        send(request, (response, error) -> {
            if (response instanceof TLRPC.TL_messages_affectedMessages) {
                final TLRPC.TL_messages_affectedMessages result = (TLRPC.TL_messages_affectedMessages) response;
                if (inChannel) {
                    controller().processNewChannelDifferenceParams(result.pts, result.pts_count, chat.id);
                } else {
                    controller().processNewDifferenceParams(-1, result.pts, -1, result.pts_count);
                }
                controller().deleteMessages(ids, null, null, dialogId, 0, true, 0, true);
                removed += ids.size();
                update();
                then.run();
            } else if (error != null && (error.contains("DELETE_FORBIDDEN") || error.contains("ID_INVALID") && !error.contains("CHANNEL"))) {
                if (ids.size() == 1) {
                    if (++refused > TOO_MANY_REFUSED) {
                        finish(error);
                    } else {
                        then.run();
                    }
                    return;
                }
                // One of them can't be deleted, the others can.
                final int half = ids.size() / 2;
                final ArrayList<Integer> first = new ArrayList<>(ids.subList(0, half)), second = new ArrayList<>(ids.subList(half, ids.size()));
                delete(first, () -> delete(second, then));
            } else {
                finish(error);
            }
        });
    }

    /** A topic goes together with the line it begins with. */
    private void deleteTopics(ArrayList<Integer> ids, Runnable then) {
        if (stopped) return;
        if (ids.isEmpty()) {
            then.run();
            return;
        }
        final TL_forum.TL_messages_deleteTopicHistory request = new TL_forum.TL_messages_deleteTopicHistory();
        request.peer = peer;
        request.top_msg_id = ids.get(ids.size() - 1);
        send(request, (response, error) -> {
            if (response instanceof TLRPC.TL_messages_affectedHistory) {
                final TLRPC.TL_messages_affectedHistory result = (TLRPC.TL_messages_affectedHistory) response;
                controller().processNewChannelDifferenceParams(result.pts, result.pts_count, chat.id);
                if (result.offset > 0) {
                    deleteTopics(ids, then);
                    return;
                }
                final ArrayList<Integer> line = new ArrayList<>();
                line.add(ids.get(ids.size() - 1));
                controller().deleteMessages(line, null, null, dialogId, 0, true, 0, true);
                removed++;
                update();
            } else if (++refused > TOO_MANY_REFUSED) {
                finish(error);
                return;
            }
            ids.remove(ids.size() - 1);
            deleteTopics(ids, then);
        });
    }

    private void history(int from, int limit, OnHistory done) {
        final TLRPC.TL_messages_getHistory request = new TLRPC.TL_messages_getHistory();
        request.peer = peer;
        request.offset_id = from;
        request.limit = limit;
        send(request, (response, error) -> done.run(response instanceof TLRPC.messages_Messages ? (TLRPC.messages_Messages) response : null, error));
    }

    private interface OnAnswer {
        void run(TLObject response, String error);
    }

    private void send(TLObject request, OnAnswer done) {
        ConnectionsManager.getInstance(account).sendRequest(request, (response, error) -> AndroidUtilities.runOnUIThread(() -> {
            final String text = error == null ? null : error.text == null ? "" : error.text;
            if (text != null && text.startsWith("FLOOD_WAIT_")) {
                int seconds = 30;
                try {
                    seconds = Integer.parseInt(text.substring("FLOOD_WAIT_".length()));
                } catch (NumberFormatException ignore) {}
                AndroidUtilities.runOnUIThread(() -> {
                    if (!stopped) send(request, done);
                }, (seconds + 1) * 1000L);
                return;
            }
            done.run(response, text);
        }));
    }

    private void finish(String error) {
        if (stopped) return;
        stopped = true;
        running.remove(key(account, chat.id));
        if (progress != null) {
            progress.dismiss();
        }
        if (error == null && except) {
            forgetKept(-chat.id, keep);
            if (oldGroup != 0) {
                forgetKept(-oldGroup, keepOld);
            }
            if (ChatObject.isForum(chat)) {
                controller().getTopicsController().reloadTopics(chat.id);
            }
            final int kept = keep.size() + keepOld.size();
            report(true, t("Cleared for everyone, exceptions: " + number(kept), "Очищено у всех, исключения остались: " + number(kept))
                    + (refused == 0 ? "" : t(". Telegram refused to delete " + number(refused), ". Telegram не дал удалить " + number(refused))));
        } else if (error == null) {
            // What this phone keeps goes too, also the messages others had deleted before.
            final long did = -chat.id;
            if (oldGroup != 0) {
                MessagesStorage.getInstance(account).deleteDialog(-oldGroup, 1);
            }
            controller().deleteDialog(did, 1, ChatObject.isChannel(chat) && chat.creator);
            if (ChatObject.isForum(chat)) {
                MessagesStorage.getInstance(account).removeAllTopics(did);
                controller().getTopicsController().reloadTopics(chat.id);
            }
            report(true, refused == 0 ? t("The history is cleared for everyone", "История очищена у всех")
                    : t("Cleared for everyone. Telegram refused to delete " + number(refused), "Очищено у всех. Telegram не дал удалить " + number(refused)));
        } else {
            report(false, t("Stopped at " + number(removed) + ". Telegram answered: ", "Остановилось на " + number(removed) + ". Telegram ответил: ") + error);
        }
    }

    /** What others had deleted before and this phone has kept goes too, except what was marked. */
    private void forgetKept(long dialog, HashSet<Integer> stay) {
        Utilities.globalQueue.postRunnable(() -> {
            final ArrayList<Integer> ids = new ArrayList<>();
            for (TLRPC.Message message : MessagesStorage.getInstance(account).ayuGetKeptMessagesSync(dialog, 0, 0, Integer.MAX_VALUE).messages) {
                if (!stay.contains(message.id)) {
                    ids.add(message.id);
                }
            }
            if (!ids.isEmpty()) {
                AndroidUtilities.runOnUIThread(() -> controller().deleteMessages(ids, null, null, dialog, 0, true, 0, true));
            }
        });
    }

    // ---- what the user sees meanwhile

    private void show(BaseFragment fragment) {
        this.fragment = fragment;
        final AlertDialog.Builder builder = new AlertDialog.Builder(fragment.getParentActivity(), fragment.getResourceProvider());
        builder.setTitle(t("Clearing for everyone", "Очищаю у всех"));
        builder.setMessage(status());
        builder.setPositiveButton(t("Hide", "Скрыть"), null);
        builder.setNegativeButton(t("Stop", "Остановить"), (dialog, which) -> {
            if (stopped) return;
            stopped = true;
            running.remove(key(account, chat.id));
            report(true, t("Stopped. Deleted: " + number(removed), "Остановлено. Удалено: " + number(removed)));
        });
        progress = builder.create();
        progress.setCanceledOnTouchOutside(false);
        if (except && fragment instanceof ChatActivity && ((ChatActivity) fragment).isReport()) {
            // there is nothing more to mark, so one goes back to the chat
            this.fragment = null;
            fragment.showDialog(progress, dialog -> fragment.finishFragment());
            return;
        }
        fragment.showDialog(progress);
    }

    private String status() {
        return t("Deleted " + number(removed) + " of about " + number(Math.max(total, removed)) + ".\n\nDon't close LuxGram until it is done.",
                "Удалено " + number(removed) + " примерно из " + number(Math.max(total, removed)) + ".\n\nНе закрывай LuxGram, пока не закончится.");
    }

    private void update() {
        if (progress != null && progress.isShowing()) {
            progress.setMessage(status());
        }
    }

    private void report(boolean fine, String text) {
        if (except && fragment == null) {
            // the screen with the marks is just being closed
            AndroidUtilities.runOnUIThread(() -> {
                if (BulletinFactory.global() != null) {
                    BulletinFactory.global().createSimpleBulletin(fine ? R.raw.ic_delete : R.raw.error, text).show();
                }
            }, 450);
            return;
        }
        final BulletinFactory factory = fragment != null && fragment.getParentActivity() != null && !fragment.isPaused() ? BulletinFactory.of(fragment) : BulletinFactory.global();
        if (factory == null) return;
        if (fine) {
            factory.createSimpleBulletin(R.raw.ic_delete, text).show();
        } else {
            factory.createErrorBulletin(text).show();
        }
    }
}
