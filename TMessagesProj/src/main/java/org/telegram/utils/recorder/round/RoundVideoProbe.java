/*
 * LuxGram. Licensed under GNU GPL v. 2 or later.
 */
package org.telegram.utils.recorder.round;

import androidx.annotation.NonNull;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.NotificationCenter;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds out which files the server takes as round videos. It uploads ready test clips and asks the
 * server what they are; nothing is sent to any chat. Started only by the user, on the UI thread.
 */
public final class RoundVideoProbe implements NotificationCenter.NotificationCenterDelegate {

    /** order_side_kind[_dDECLARED].mp4, the kind is s for a small and b for a big upload. */
    private static final Pattern NAME = Pattern.compile("\\d+_(\\d+)_([sb])(?:_d(\\d+))?\\.mp4");
    private static final double DURATION = 10;

    public interface Listener {
        void onProgress(int done, int total);
        void onFinished(@NonNull String report);
    }

    private static RoundVideoProbe running;

    private final int account;
    private final Listener listener;
    private final List<File> files;
    private final StringBuilder report = new StringBuilder();
    private int index = -1;
    private int refused;
    private double bestScore;
    private int bestSide;
    private long bestSize;

    private RoundVideoProbe(int account, List<File> files, Listener listener) {
        this.account = account;
        this.files = files;
        this.listener = listener;
    }

    @NonNull
    public static List<File> getClips() {
        final File folder = ApplicationLoader.applicationContext.getExternalFilesDir("probe");
        final File[] found = folder == null ? null : folder.listFiles((dir, name) -> NAME.matcher(name).matches());
        if (found == null) return Collections.emptyList();
        Arrays.sort(found);
        return new ArrayList<>(Arrays.asList(found));
    }

    public static boolean isRunning() {
        return running != null;
    }

    public static void start(int account, @NonNull Listener listener) {
        final List<File> clips = getClips();
        if (running != null || clips.isEmpty()) return;
        running = new RoundVideoProbe(account, clips, listener);
        NotificationCenter.getInstance(account).addObserver(running, NotificationCenter.fileUploaded);
        NotificationCenter.getInstance(account).addObserver(running, NotificationCenter.fileUploadFailed);
        RoundVideoFitter.writeLog("probe: started");
        running.next();
    }

    private void next() {
        index++;
        listener.onProgress(index, files.size());
        if (index < files.size()) {
            FileLoader.getInstance(account).uploadFile(files.get(index).getAbsolutePath(), false, false, 0,
                    ConnectionsManager.FileTypeVideo, !match().group(2).equals("b"));
            return;
        }
        NotificationCenter.getInstance(account).removeObserver(this, NotificationCenter.fileUploaded);
        NotificationCenter.getInstance(account).removeObserver(this, NotificationCenter.fileUploadFailed);
        running = null;
        // when nothing was refused the server does not judge the files at this step
        if (bestScore > 0 && refused > 0) {
            RoundVideoFitter.setLimits(bestSide, bestSize);
            report.append("\n= ").append(bestSide).append("p, ").append(AndroidUtilities.formatFileSize(bestSize));
        }
        RoundVideoFitter.writeLog("probe: finished, best " + bestSide + " px, " + bestSize + " bytes, refused " + refused);
        listener.onFinished(report.toString());
    }

    private Matcher match() {
        final Matcher matcher = NAME.matcher(files.get(index).getName());
        matcher.matches();
        return matcher;
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        if (index >= files.size() || !files.get(index).getAbsolutePath().equals(args[0])) return;
        if (id == NotificationCenter.fileUploadFailed) {
            add("upload failed", false);
            return;
        }
        final int side = Integer.parseInt(match().group(1));
        final String declared = match().group(3);
        final TLRPC.TL_documentAttributeVideo attribute = new TLRPC.TL_documentAttributeVideo();
        attribute.round_message = true;
        attribute.supports_streaming = true;
        attribute.duration = DURATION;
        attribute.w = attribute.h = declared != null ? Integer.parseInt(declared) : Math.min(side, RoundVideoFitter.MAXIMUM_DECLARED_SIDE);
        final TLRPC.TL_inputMediaUploadedDocument media = new TLRPC.TL_inputMediaUploadedDocument();
        media.file = (TLRPC.InputFile) args[1];
        media.mime_type = "video/mp4";
        media.attributes.add(attribute);
        final TLRPC.TL_messages_uploadMedia request = new TLRPC.TL_messages_uploadMedia();
        request.peer = new TLRPC.TL_inputPeerSelf();
        request.media = media;
        ConnectionsManager.getInstance(account).sendRequest(request, (response, error) -> AndroidUtilities.runOnUIThread(() -> {
            if (error != null) {
                add("error " + error.text, false);
                return;
            }
            final TLRPC.MessageMedia result = response instanceof TLRPC.MessageMedia ? (TLRPC.MessageMedia) response : null;
            if (result == null || result.document == null) {
                add(response == null ? "nothing" : response.getClass().getSimpleName(), false);
                return;
            }
            for (TLRPC.DocumentAttribute a : result.document.attributes) {
                if (a instanceof TLRPC.TL_documentAttributeVideo) {
                    add((a.round_message ? "ROUND " : "square ") + a.w + "x" + a.h, a.round_message);
                    return;
                }
            }
            add("not a video", false);
        }));
    }

    private void add(String answer, boolean round) {
        final File file = files.get(index);
        final int side = Integer.parseInt(match().group(1));
        if (round) {
            final double score = file.length() * Math.sqrt(side);
            if (score > bestScore) {
                bestScore = score;
                bestSide = side;
                bestSize = file.length();
            }
        } else {
            refused++;
        }
        RoundVideoFitter.writeLog("probe: " + file.getName() + ", " + file.length() + " bytes: " + answer);
        report.append(String.format(Locale.US, "%s  %dp, %.1f MB%s%s\n", round ? "\u25CF" : "\u25A0", side, file.length() / 1048576.0,
                match().group(2).equals("b") ? ", big" : "", match().group(3) != null ? ", d" + match().group(3) : ""));
        next();
    }
}
