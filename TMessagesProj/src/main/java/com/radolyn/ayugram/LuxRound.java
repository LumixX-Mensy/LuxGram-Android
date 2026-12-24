/*
 * LuxGram. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

import static com.radolyn.ayugram.LuxFragment.t;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ChatObject;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.MediaController;
import org.telegram.messenger.SendMessagesHelper;
import org.telegram.messenger.Utilities;
import org.telegram.messenger.VideoEditedInfo;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.utils.recorder.round.RoundVideoFitter;

/** Sends a video of the gallery as a round one: the middle of the picture, no more than a minute. */
public final class LuxRound {

    private static final long LONGEST_MS = 60_000;

    private LuxRound() {}

    public static String title() {
        return t("Send as a circle", "Отправить кружочком");
    }

    public static boolean isPossible(BaseFragment fragment, Object entry) {
        if (!(fragment instanceof ChatActivity) || !(entry instanceof MediaController.PhotoEntry)) return false;
        final ChatActivity chat = (ChatActivity) fragment;
        final MediaController.PhotoEntry video = (MediaController.PhotoEntry) entry;
        return video.isVideo && video.path != null && !chat.isInScheduleMode()
                && !DialogObject.isEncryptedDialog(chat.getDialogId()) && (chat.getCurrentChat() == null || ChatObject.canSendRoundVideo(chat.getCurrentChat()));
    }

    public static void send(ChatActivity chat, MediaController.PhotoEntry video) {
        Utilities.globalQueue.postRunnable(() -> {
            final VideoEditedInfo info = describe(video.path);
            AndroidUtilities.runOnUIThread(() -> {
                if (chat.getParentActivity() == null) return;
                if (info == null) {
                    BulletinFactory.of(chat).createErrorBulletin(t("This video can't be made round.", "Из этого видео кружочек не получился.")).show();
                    return;
                }
                final MediaController.PhotoEntry entry = new MediaController.PhotoEntry(0, 0, 0, video.path, 0, true, 0, 0, 0);
                chat.sendMedia(entry, info, true, 0, 0, false, 0);
            });
        });
    }

    private static VideoEditedInfo describe(String path) {
        final VideoEditedInfo info = SendMessagesHelper.createCompressionSettings(path, 0);
        if (info == null || info.originalWidth <= 0 || info.originalHeight <= 0 || info.estimatedDuration <= 0) return null;
        final boolean lies = info.rotationValue == 90 || info.rotationValue == 270;
        final float width = lies ? info.originalHeight : info.originalWidth, height = lies ? info.originalWidth : info.originalHeight;
        final float shortest = Math.min(width, height);
        final int side = Math.max(240, (int) Math.min(shortest, Math.min(RoundVideoFitter.getSideLimit(), RoundVideoFitter.MAXIMUM_DECLARED_SIDE))) / 16 * 16;

        final long duration = Math.min(LONGEST_MS, info.estimatedDuration);
        if (info.estimatedDuration > LONGEST_MS) {
            info.startTime = 0;
            info.endTime = LONGEST_MS * 1000;
            info.estimatedDuration = duration;
        }
        info.resultWidth = Math.round(info.originalWidth * side / shortest / 2) * 2;
        info.resultHeight = Math.round(info.originalHeight * side / shortest / 2) * 2;
        final MediaController.CropState crop = new MediaController.CropState();
        crop.cropPw = shortest / width;
        crop.cropPh = shortest / height;
        crop.transformWidth = crop.transformHeight = side;
        info.cropState = crop;
        info.roundVideo = true;
        // Telegram keeps a circle only up to 12 MB: the sound needs its part, and encoders take a little more than they are told.
        final long fits = (long) (RoundVideoFitter.sentSize(Long.MAX_VALUE) * 8 / (duration / 1000.0) * 0.88) - 160_000;
        info.bitrate = (int) Math.max(300_000, Math.min(Math.min(3_000_000, fits), info.bitrate > 0 ? Math.max(1_000_000, info.bitrate) : 2_000_000));
        info.estimatedSize = Math.max(1, (long) ((info.bitrate + 128_000) / 8.0 * duration / 1000.0));
        return info;
    }
}
