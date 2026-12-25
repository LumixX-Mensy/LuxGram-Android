/*
 * LuxGram. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

import android.view.View;

import androidx.recyclerview.widget.RecyclerView;

import org.telegram.messenger.MediaController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.NotificationCenter;
import org.telegram.ui.Cells.ChatMessageCell;

import java.util.ArrayList;

/**
 * Voice messages and music can be listened to in the windows that show how forwarded messages will arrive. What plays
 * there is a copy, so the author of a voice message does not see that it was listened to. It stops with the window.
 */
public final class LuxListen implements NotificationCenter.NotificationCenterDelegate {

    private static final int[] EVENTS = {
            NotificationCenter.messagePlayingDidStart, NotificationCenter.messagePlayingPlayStateChanged,
            NotificationCenter.messagePlayingDidReset, NotificationCenter.messagePlayingProgressDidChanged
    };

    private final int account;
    private final RecyclerView list;
    private MessageObject started;

    /** It works while the list is on the screen. */
    public LuxListen(int account, RecyclerView list) {
        this.account = account;
        this.list = list;
        list.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(View v) {
                watch();
            }

            @Override
            public void onViewDetachedFromWindow(View v) {
                for (int event : EVENTS) {
                    NotificationCenter.getInstance(account).removeObserver(LuxListen.this, event);
                }
                final MessageObject message = started;
                started = null;
                if (message != null && MediaController.getInstance().getPlayingMessageObject() == message) {
                    MediaController.getInstance().cleanupPlayer(true, true);
                }
            }
        });
        if (list.isAttachedToWindow()) {
            watch();
        }
    }

    private void watch() {
        for (int event : EVENTS) {
            NotificationCenter.getInstance(account).addObserver(this, event);
        }
    }

    public static boolean possible(ChatMessageCell cell) {
        final MessageObject message = cell.getMessageObject();
        return message != null && (message.isVoice() && !message.isVoiceOnce() || message.isMusic());
    }

    /** Whether a tap there belongs to the player. */
    public static boolean over(View view, float x) {
        return view instanceof ChatMessageCell && possible((ChatMessageCell) view)
                && x >= ((ChatMessageCell) view).getBackgroundDrawableLeft() && x <= ((ChatMessageCell) view).getBackgroundDrawableRight();
    }

    public boolean play(ChatMessageCell cell, MessageObject message, boolean muted) {
        if (!possible(cell)) {
            return false;
        }
        started = message;
        if (message.isMusic()) {
            final ArrayList<MessageObject> one = new ArrayList<>();
            one.add(message);
            return MediaController.getInstance().setPlaylist(one, message, 0, false, null);
        }
        final boolean result = MediaController.getInstance().playMessage(message, muted);
        MediaController.getInstance().setVoiceMessagesPlaylist(null, false);
        return result;
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        for (int i = 0; i < list.getChildCount(); i++) {
            if (!(list.getChildAt(i) instanceof ChatMessageCell)) {
                continue;
            }
            final ChatMessageCell cell = (ChatMessageCell) list.getChildAt(i);
            if (!possible(cell)) {
                continue;
            }
            if (id != NotificationCenter.messagePlayingProgressDidChanged) {
                cell.updateButtonState(false, true, false);
                continue;
            }
            final MessageObject message = cell.getMessageObject(), player = MediaController.getInstance().getPlayingMessageObject();
            if (message.getId() == (Integer) args[0] && player != null) {
                message.audioProgress = player.audioProgress;
                message.audioProgressSec = player.audioProgressSec;
                message.audioPlayerDuration = player.audioPlayerDuration;
                cell.updatePlayingMessageProgress();
            }
        }
    }
}
