package org.telegram.utils.settings;

import org.telegram.messenger.BuildConfig;
import org.telegram.ui.ActionBar.SimpleActionBarDoneButton;
import org.telegram.utils.recorder.round.RoundVideoSession;
import org.telegram.utils.recorder.audio.AudioRecordingSession;

public final class SharedSettings {

    public static final BooleanSetting audioRecorderV2Enabled =
        BooleanSetting.of("audio_recorder_v2_enabled", BuildConfig.DEBUG_VERSION);

    public static final EnumSetting<AudioRecordingSession.NoiseSuppression> audioRecorderNoiseSuppression =
        EnumSetting.of("audio_recorder_noise_suppression", AudioRecordingSession.NoiseSuppression.DISABLED);

    public static final EnumSetting<RoundVideoSession.OutputResolution> roundVideoOutputResolution =
        EnumSetting.of("lux_round_output_resolution", RoundVideoSession.OutputResolution.P640);

    public static final EnumSetting<RoundVideoSession.CameraResolution> roundVideoCameraResolution =
        EnumSetting.of("lux_round_camera_resolution", RoundVideoSession.CameraResolution.ULTRA);

    public static final EnumSetting<RoundVideoSession.FrameRate> roundVideoFrameRate =
        EnumSetting.of("lux_round_frame_rate", RoundVideoSession.FrameRate.FPS_60);

    /** LuxGram: 0 is the bitrate of the phone's own camera, see RoundVideoSession.getSourceBitrate(). */
    public static final IntSetting roundVideoVideoBitrate =
        IntSetting.of("lux_round_video_bitrate", 4_000_000);

    /** LuxGram: squares have their own quality, nothing makes them smaller before sending. */
    public static final EnumSetting<RoundVideoSession.OutputResolution> squareVideoOutputResolution =
        EnumSetting.of("lux_square_output_resolution", RoundVideoSession.OutputResolution.P1080);

    public static final IntSetting squareVideoBitrate =
        IntSetting.of("lux_square_video_bitrate", 12_000_000);

    /** Who recorded squares before they had their own quality keeps the chosen one. */
    private static void splitQuality() {
        final android.content.SharedPreferences store = SettingsPreferences.get();
        if (store.contains("lux_square_output_resolution")) {
            // who has 720 from the time when 8 Mbps was the default keeps the size of the files
            if (!store.contains("lux_square_video_bitrate") && squareVideoOutputResolution.get() == RoundVideoSession.OutputResolution.P720) {
                squareVideoBitrate.set(8_000_000);
            }
            return;
        }
        if (roundVideoSquare.get() && store.contains("lux_round_output_resolution")) {
            squareVideoOutputResolution.set(roundVideoOutputResolution.get());
            squareVideoBitrate.set(roundVideoVideoBitrate.get());
        } else {
            squareVideoOutputResolution.set(RoundVideoSession.OutputResolution.P1080);
        }
    }

    public static RoundVideoSession.OutputResolution getVideoResolution(boolean square) {
        splitQuality();
        if (square) return squareVideoOutputResolution.get();
        final RoundVideoSession.OutputResolution value = roundVideoOutputResolution.get();
        // 720 is left from old versions; a circle would only be made smaller again
        return value == RoundVideoSession.OutputResolution.P720 ? RoundVideoSession.OutputResolution.P640 : value;
    }

    /**
     * What is really recorded. A circle that the server would not take in the chosen size is recorded in the largest size it
     * takes: it can go while it is recorded and nothing is encoded twice. A secret chat has no such limit.
     */
    public static RoundVideoSession.OutputResolution getRecordedResolution(boolean square, boolean secret) {
        final RoundVideoSession.OutputResolution chosen = getVideoResolution(square);
        if (square || secret) return chosen;
        final int limit = org.telegram.utils.recorder.round.RoundVideoFitter.getSideLimit();
        if (chosen.getSize() <= limit) return chosen;
        return limit >= RoundVideoSession.OutputResolution.P640.getSize()
                ? RoundVideoSession.OutputResolution.P640 : RoundVideoSession.OutputResolution.P480;
    }

    public static int getVideoBitrate(boolean square) {
        splitQuality();
        final int value = (square ? squareVideoBitrate : roundVideoVideoBitrate).get();
        return value > 0 ? value : RoundVideoSession.getSourceBitrate(
            getVideoResolution(square), roundVideoFrameRate.get());
    }

    /** LuxGram: stabilization of the camera driver, or by the gyroscope where there is none. */
    public static final BooleanSetting roundVideoStabilization =
        BooleanSetting.of("lux_round_stabilization", true);

    /** LuxGram: a recording goes as an ordinary square video, exactly as it was recorded. */
    public static final BooleanSetting roundVideoSquare =
        BooleanSetting.of("lux_round_square", false);

    /** LuxGram: the line with the time, quality, frames and bitrate above the video while it is recorded. */
    public static final BooleanSetting roundVideoInfo =
        BooleanSetting.of("lux_round_info", true);

    /** LuxGram: the slider under the video that makes the picture darker or brighter while it is recorded. */
    public static final BooleanSetting roundVideoExposure =
        BooleanSetting.of("lux_round_exposure", true);

    /** LuxGram: the slider below it that brings the picture closer while it is recorded. */
    public static final BooleanSetting roundVideoZoom =
        BooleanSetting.of("lux_round_zoom", true);

    /** LuxGram: that slider sets how fast the picture comes closer and returns to the middle. */
    public static final BooleanSetting roundVideoSmoothZoom =
        BooleanSetting.of("lux_round_smooth_zoom", false);

    /** LuxGram: both cameras work while a circle is recorded, so the other one is there at once. */
    public static final BooleanSetting roundVideoTwoCameras =
        BooleanSetting.of("lux_round_two_cameras", false);

    public static final BooleanSetting roundVideoComposition =
        BooleanSetting.of("round_video_composition", true);

    public static final EnumSetting<RoundVideoSession.CameraFacing> roundVideoLastCamera =
        EnumSetting.of("round_video_last_camera", RoundVideoSession.CameraFacing.FRONT);

    public static final EnumSetting<SimpleActionBarDoneButton.Style> headerDoneButtonStyle =
        EnumSetting.of("header_done_button_style", SimpleActionBarDoneButton.Style.GLASS);

    public static final EnumSetting<SimpleActionBarDoneButton.Shape> headerDoneButtonShape =
        EnumSetting.of("header_done_button_shape", SimpleActionBarDoneButton.Shape.TEXT);

    private SharedSettings() {
    }
}
