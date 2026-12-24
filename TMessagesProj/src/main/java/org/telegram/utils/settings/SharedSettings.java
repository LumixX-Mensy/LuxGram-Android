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

    public static int getRoundVideoBitrate() {
        final int value = roundVideoVideoBitrate.get();
        return value > 0 ? value : RoundVideoSession.getSourceBitrate(
            roundVideoOutputResolution.get(), roundVideoFrameRate.get());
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
