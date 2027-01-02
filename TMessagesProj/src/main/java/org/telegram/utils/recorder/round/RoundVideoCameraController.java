package org.telegram.utils.recorder.round;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Matrix;
import android.graphics.Rect;
import android.graphics.SurfaceTexture;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.CaptureResult;
import android.hardware.camera2.TotalCaptureResult;
import android.hardware.camera2.params.OutputConfiguration;
import android.hardware.camera2.params.SessionConfiguration;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;
import android.util.Range;
import android.util.Size;
import android.view.Display;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Locale;
import java.util.Set;

final class RoundVideoCameraController {

    interface Callback {
        void onConfigured(@NonNull CameraInfo info, boolean cameraSwitch);

        void onRecordingStarted();

        /** LuxGram: the camera's first picture is on the screen, a moment before the recording itself begins. */
        void onFirstPicture();

        void onCameraSwitchStarted(@NonNull RoundVideoSession.CameraFacing facing);

        void onCameraSwitchFirstFrame();

        void onRecordingStopped();

        /** The active segment cannot continue, but the samples written so far stay valid. */
        void onSegmentInterrupted(@NonNull Exception error);

        void onError(@NonNull Exception error);
    }

    static final class CameraInfo {
        final RoundVideoSession.CameraFacing facing;
        final RoundVideoSession.CameraResolution cameraResolution;
        final RoundVideoSession.FrameRate frameRate;
        final Size recordingSize;
        final float maximumZoomRatio;
        /** LuxGram: below 1 when there is a wide lens. */
        final float minimumZoomRatio;
        final boolean torchAvailable;
        /** LuxGram: how many times twice darker or brighter the picture can be made, 0 when it cannot. */
        final float exposureStops;

        CameraInfo(
                RoundVideoSession.CameraFacing facing,
                RoundVideoSession.CameraResolution cameraResolution,
                RoundVideoSession.FrameRate frameRate,
                Size recordingSize,
                float maximumZoomRatio,
                float minimumZoomRatio,
                boolean torchAvailable,
                float exposureStops
        ) {
            this.facing = facing;
            this.cameraResolution = cameraResolution;
            this.frameRate = frameRate;
            this.recordingSize = recordingSize;
            this.maximumZoomRatio = maximumZoomRatio;
            this.minimumZoomRatio = minimumZoomRatio;
            this.torchAvailable = torchAvailable;
            this.exposureStops = exposureStops;
        }
    }

    /** What the controller does after the devices it is closing are gone. */
    private enum AfterClose {
        NONE,
        /** Open the camera for {@link #requestedFacing} again (sequential switch, recovery). */
        REOPEN,
        /** Create the single-camera session on the still open active device. */
        RETRY_SESSION,
        /** Continue a camera switch sequentially after a dual-active fallback. */
        CONTINUE_SWITCH,
        /** Submit the active repeating request (zoom) once the standby camera is gone. */
        APPLY_REQUEST
    }

    private static final class CameraSelection {
        final String id;
        final RoundVideoSession.CameraFacing facing;
        final CameraCharacteristics characteristics;
        final Size recordingSize;
        final int sourceCropSize;
        final RoundVideoSession.CameraResolution cameraResolution;
        final RoundVideoSession.FrameRate frameRate;
        final Range<Integer> fpsRange;
        final OutputPair regularFallbackPair;
        final float maximumZoomRatio;

        CameraSelection(
                String id,
                RoundVideoSession.CameraFacing facing,
                CameraCharacteristics characteristics,
                Size recordingSize,
                int sourceCropSize,
                RoundVideoSession.CameraResolution cameraResolution,
                RoundVideoSession.FrameRate frameRate,
                Range<Integer> fpsRange,
                OutputPair regularFallbackPair,
                float maximumZoomRatio
        ) {
            this.id = id;
            this.facing = facing;
            this.characteristics = characteristics;
            this.recordingSize = recordingSize;
            this.sourceCropSize = sourceCropSize;
            this.cameraResolution = cameraResolution;
            this.frameRate = frameRate;
            this.fpsRange = fpsRange;
            this.regularFallbackPair = regularFallbackPair;
            this.maximumZoomRatio = maximumZoomRatio;
        }
    }

    private static final int PREVIEW_SHORT_SIDE = 720;
    // LuxGram: limits of HD output
    private static final int PREVIEW_SHORT_SIDE_HD = 1080;
    private static final int MAXIMUM_HD_SOURCE_SHORT_SIDE = 3072;
    private static final int MAXIMUM_HD_SOURCE_LONG_SIDE = 4096;
    /** The square is scaled down by at most this factor: more would need mipmaps to stay clean. */
    private static final float MAXIMUM_HD_DOWNSCALE = 2.3f;
    private static final int MAXIMUM_SOURCE_SHORT_SIDE = 1088;
    private static final int MAXIMUM_SOURCE_LONG_SIDE = 1920;
    private static final int MAXIMUM_CROP_OVERSIZE_PERCENT = 15;
    private static final float MAXIMUM_UI_ZOOM_RATIO = 4f;
    /** LuxGram: when the camera has several lenses, the distant one keeps the picture clear. */
    private static final float MAXIMUM_LENS_ZOOM_RATIO = 10f;
    private static final long FRAME_METRICS_PERIOD_NS = 5_000_000_000L;
    private static final long FRAME_GAP_WARNING_NS = 50_000_000L;
    private static final long FRAME_GAP_SEVERE_NS = 100_000_000L;
    private static final int TORCH_VERIFICATION_RETRY_FRAME = 3;
    private static final int TORCH_VERIFICATION_FAILURE_FRAME = 6;
    private static final long COMMON_START_TIMEOUT_MS = 3_000L;
    private static final long FIRST_FRAME_TIMEOUT_MS = 2_000L;

    private final Context context;
    private final CameraManager cameraManager;
    private final TextureView previewView;
    private final RoundVideoSession.OutputResolution outputResolution;
    private final int outputSize;
    private final int videoBitrate;
    private final RoundVideoSession.CameraResolution requestedCameraResolution;
    private final RoundVideoSession.FrameRate requestedFrameRate;
    private final boolean compositionEnabled;
    private final RoundVideoDiagnostics diagnostics;
    private final Callback callback;
    private final Rect zoomCropRect = new Rect();

    private HandlerThread cameraThread;
    private Handler cameraHandler;
    private String cameraId;
    private CameraCharacteristics characteristics;
    private volatile Size recordingSize;
    private volatile int sourceCropSize;
    private Surface previewSurface;
    private Surface recordingSurface;
    private Surface secondaryRecordingSurface;
    private RoundVideoGlProcessor glProcessor;
    private RoundVideoCodecRecorder recorder;
    private RoundVideoCodecRecorder commonStartRecorder;
    private CameraDevice cameraDevice;
    private CameraCaptureSession captureSession;
    private CameraCaptureSession warmCaptureSession;
    private CaptureRequest.Builder repeatingBuilder;
    private CaptureRequest.Builder warmRepeatingBuilder;
    private RoundVideoMp4Writer writer;
    private volatile RoundVideoSession.CameraFacing requestedFacing;
    private RoundVideoSession.CameraFacing activeFacing;
    private RoundVideoSession.CameraFacing selectedFacing;
    private RoundVideoSession.CameraResolution activeCameraResolution;
    private RoundVideoSession.FrameRate activeFrameRate;
    private Range<Integer> activeFpsRange;
    private OutputPair regularFallbackPair;
    private long timelineOffsetUs;
    /** LuxGram: a ratio and not a progress, so it can be below 1. */
    private volatile float zoomRatio = 1f;
    private float maximumZoomRatio = 1f;
    /** LuxGram: chosen while recording, from -1, the darkest, to 1, the brightest; 0 is what the camera chooses. */
    private volatile float exposure;
    private int appliedExposure;
    private boolean torchEnabled;
    private boolean torchVerificationPending;
    private int torchVerificationFrames;
    private int torchVerificationRetries;
    private int requestGeneration;
    private int torchVerificationGeneration;
    private volatile boolean active;
    private boolean switchingCamera;
    private boolean notifySwitchCompletion;
    private volatile boolean awaitingSwitchPreviewFrame;
    private volatile boolean stopping;
    private volatile boolean previewTransformEnabled;
    private boolean frontConfigurationLogged;
    private boolean backConfigurationLogged;
    private boolean frameRateFallbackAttempted;
    /** The GL processor reported the segment's first active camera frame; set on the GL thread. */
    private volatile boolean firstFrameReceived;
    private boolean firstFrameRecoveryAttempted;
    /** LuxGram: the camera refused the session tuned for quality, so a plain one is used. */
    private boolean tunedSessionRejected;
    private boolean tunedSessionPending;
    private boolean frameRatePolicyResolved;
    private boolean force30Fps;
    private int encoderFrameRate;
    private CameraSelection frontSelection;
    private CameraSelection backSelection;
    /** Both cameras of the session form an advertised concurrent pair; kept across segments. */
    private boolean dualPairSupported;
    /** Dual-active was given up for this session after a failure; never retried. */
    private boolean dualDisabled;
    /** The current segment streams both cameras, so a switch only swaps roles. */
    private volatile boolean dualActiveMode;
    private volatile boolean activeDualSessionConfigured;
    private volatile boolean warmDualSessionConfigured;
    private boolean activeInputSecondary;
    private CameraDevice warmCameraDevice;
    private CameraSelection warmCameraSelection;
    private RoundVideoSession.CameraFacing pendingWarmSwitchFacing;
    /**
     * Every device handed to the controller by a current open request, until its onClosed.
     * Closing goes through {@link #closeDevice}, so no role field can leak a device.
     */
    private final ArrayList<CameraDevice> ownedDevices = new ArrayList<>();
    /** Owned devices whose close() was issued; their callbacks are ignored until onClosed. */
    private final ArrayList<CameraDevice> closingDevices = new ArrayList<>();
    /** Continuation run once every closing device has reported onClosed. */
    private AfterClose afterClose = AfterClose.NONE;
    /** Set on the main thread by {@link #release()}; the controller is not reusable after it. */
    private volatile boolean released;
    /** The main and warm open requests whose result may still be adopted; camera thread only. */
    private OpenRequest mainOpenRequest;
    private OpenRequest warmOpenRequest;
    /** Open requests without a first result yet; camera thread only. */
    private int unsettledOpenRequests;
    /** Camera thread to quit once {@link #unsettledOpenRequests} drops to zero after release. */
    private HandlerThread quitWhenOpensSettle;
    private long warmCameraOpenRequestedNs;
    private long cameraCloseRequestedNs;
    private long switchSelectionStartedNs;
    /** Display rotation the GL processor currently compensates; camera thread only. */
    private int appliedDisplayRotation;
    private long segmentStartedNs;
    private long cameraOpenRequestedNs;
    private long captureSessionRequestedNs;
    private long cameraSwitchStartedNs;
    private long previewFpsStartedNs;
    private long previewFrames;
    private long previewLastCallbackNs;
    private long previewLastTimestampNs;
    private long previewIntervalCount;
    private long previewIntervalTotalNs;
    private double previewIntervalSquaredTotalNs;
    private long previewIntervalMinimumNs;
    private long previewIntervalMaximumNs;
    private long previewGapsOver50Ms;
    private long previewGapsOver100Ms;
    private long previewTimestampFrames;
    private long previewTimestampFirstNs;
    private long previewTimestampLastNs;
    private long previewTimestampNonMonotonic;
    private long captureFpsFirstTimestampNs;
    private long captureFpsLastTimestampNs;
    private long captureFrames;
    private long captureLastCallbackNs;
    private long captureSensorIntervalCount;
    private long captureSensorIntervalTotalNs;
    private double captureSensorIntervalSquaredTotalNs;
    private long captureSensorIntervalMinimumNs;
    private long captureSensorIntervalMaximumNs;
    private long captureSensorGapsOver50Ms;
    private long captureSensorGapsOver100Ms;
    private long captureCallbackIntervalCount;
    private long captureCallbackIntervalTotalNs;
    private long captureCallbackIntervalMaximumNs;

    private final View.OnLayoutChangeListener layoutChangeListener = (
            view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom
    ) -> updatePreviewTransform();

    private final Runnable commonStartTimeoutRunnable = () -> {
        RoundVideoCodecRecorder pendingRecorder = commonStartRecorder;
        if (!active || stopping || pendingRecorder == null || recorder != pendingRecorder) return;
        commonStartRecorder = null;
        reportError(new IllegalStateException(
                "Timed out waiting for synchronized audio and video start"
        ));
    };

    private final Runnable firstFrameTimeoutRunnable = this::onFirstFrameTimeout;

    /**
     * Some HALs (OnePlus) occasionally stream only the standby camera of a concurrent pair, so
     * the active one never delivers a frame and the recording cannot start. The camera is then
     * reopened alone once.
     */
    private void onFirstFrameTimeout() {
        if (!active || stopping || firstFrameReceived || captureSession == null) return;
        diagnostics.log("active camera first frame timeout: dualActive=" + dualActiveMode
                + ", captureFrames=" + captureFrames
                + ", retried=" + firstFrameRecoveryAttempted
                + ", segmentElapsedMs=" + elapsedMs(segmentStartedNs));
        if (firstFrameRecoveryAttempted) return;
        firstFrameRecoveryAttempted = true;
        if (dualActiveMode) {
            fallbackFromDualMode("active camera delivered no frames", null, false);
        } else {
            closeAllAndReopen("active camera delivered no frames", null);
        }
    }

    /** LuxGram: read once, a change applies to the next recording. */
    private final boolean stabilizationEnabled =
            org.telegram.utils.settings.SharedSettings.roundVideoStabilization.get();
    @Nullable
    private final RoundVideoStabilizer stabilizer;
    /** Cameras that promise stabilization and then report that it is off. */
    private static final Set<String> stabilizationNotApplied =
            java.util.Collections.synchronizedSet(new java.util.HashSet<>());
    private int stabilizationCheckFrames;

    /*
     * LuxGram: 4K at 60 frames. Samsung's cameras can do it (their own list has 3840x2160 60-60), but tell other
     * apps that 4K takes 1/30 s. So it is asked for anyway and the frames are counted before the recording starts:
     * first with the stabilization of the driver, then without it, then 30 frames as before. The answer is remembered.
     */
    private static final int HIDDEN_NEW = 0, HIDDEN_WORKS = 1, HIDDEN_NEW_UNSTEADY = 2, HIDDEN_WORKS_UNSTEADY = 3, HIDDEN_NO = 4,
            HIDDEN_TEST = 5, HIDDEN_TEST_UNSTEADY = 6;
    private static final int HIDDEN_SKIP = 10, HIDDEN_COUNT = 20;
    private static final long HIDDEN_TIMEOUT_MS = 1_500L;

    private boolean hiddenTesting;
    private int hiddenFrames;
    private long hiddenStartNs;
    private final Runnable hiddenTimeoutRunnable = () -> {
        if (hiddenTesting && active && !stopping) fallbackTo30Fps("4K 60: no answer from the camera", null);
    };

    private static String hiddenKey(@NonNull String id) {
        return "lux_camera_4k60_" + id + "_" + Build.VERSION.SDK_INT;
    }

    private static int hiddenState(@NonNull String id) {
        return org.telegram.utils.settings.SettingsPreferences.get().getInt(hiddenKey(id), HIDDEN_NEW);
    }

    private void setHiddenState(@NonNull String id, int state) {
        diagnostics.log("4K 60: camera=" + id + ", state=" + state);
        org.telegram.utils.settings.SettingsPreferences.get().edit().putInt(hiddenKey(id), state).apply();
    }

    private static boolean isHidden60(@NonNull CameraSelection selection) {
        return selection.characteristics != null && selection.recordingSize != null
                && selection.frameRate == RoundVideoSession.FrameRate.FPS_60
                && shortSide(selection.recordingSize) == 2160
                && getMinimumFrameDurationNs(selection.characteristics, selection.recordingSize) > 20_000_000L;
    }

    /** The plan for 4K at 60 frames that the camera does not promise, or null where it is not worth trying. */
    @Nullable
    private FrameRatePlan hidden60(
            @NonNull String id,
            @NonNull CameraCharacteristics camera,
            @NonNull Size[] sizes,
            @Nullable Range<Integer>[] ranges
    ) {
        if (outputResolution != RoundVideoSession.OutputResolution.P2160 || ranges == null) return null;
        int state = hiddenState(id);
        if (!hiddenTesting && (state == HIDDEN_TEST || state == HIDDEN_TEST_UNSTEADY)) {
            // the app was closed in the middle of the check
            state = state == HIDDEN_TEST ? HIDDEN_NEW_UNSTEADY : HIDDEN_NO;
            setHiddenState(id, state);
        }
        if (state == HIDDEN_NO) return null;
        if (state != HIDDEN_WORKS && state != HIDDEN_WORKS_UNSTEADY) {
            // Nothing can be checked while the recording is going on.
            final Integer lens = camera.get(CameraCharacteristics.LENS_FACING);
            final int wanted = requestedFacing == RoundVideoSession.CameraFacing.FRONT
                    ? CameraCharacteristics.LENS_FACING_FRONT : CameraCharacteristics.LENS_FACING_BACK;
            if (lens == null || lens != wanted || encoderFrameRate != 0 || recorder != null && recorder.isStarted()) return null;
        }
        final Range<Integer> locked = new Range<>(60, 60);
        final Size size = new Size(3840, 2160);
        if (!Arrays.asList(ranges).contains(locked) || !Arrays.asList(sizes).contains(size)) return null;
        try {
            if (new android.media.MediaCodecList(android.media.MediaCodecList.REGULAR_CODECS).findEncoderForFormat(
                    RoundVideoCodecRecorder.createVideoEncoderFormat(outputSize, videoBitrate, 60)) == null) {
                return null;
            }
        } catch (RuntimeException e) {
            return null;
        }
        return new FrameRatePlan(RoundVideoSession.FrameRate.FPS_60, locked, new OutputPair(size, requestedCameraResolution, 2160));
    }

    private void startHiddenTest() {
        stopHiddenTest(false);
        final CameraSelection selection = captureSelection();
        if (!isHidden60(selection) || recorder != null && recorder.isStarted()) return;
        final int state = hiddenState(selection.id);
        if (state == HIDDEN_WORKS || state == HIDDEN_WORKS_UNSTEADY || state == HIDDEN_NO) return;
        final boolean unsteady = systemStabilizationMode(selection) == CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_OFF;
        setHiddenState(selection.id, unsteady ? HIDDEN_TEST_UNSTEADY : HIDDEN_TEST);
        hiddenTesting = true;
        hiddenFrames = 0;
        final Handler handler = cameraHandler;
        if (handler != null) handler.postDelayed(hiddenTimeoutRunnable, HIDDEN_TIMEOUT_MS);
    }

    /** @param undecided the recording was ended before the answer: next time from the same place */
    private void stopHiddenTest(boolean undecided) {
        final Handler handler = cameraHandler;
        if (handler != null) handler.removeCallbacks(hiddenTimeoutRunnable);
        if (hiddenTesting && undecided && cameraId != null) {
            setHiddenState(cameraId, hiddenState(cameraId) == HIDDEN_TEST ? HIDDEN_NEW : HIDDEN_NEW_UNSTEADY);
        }
        hiddenTesting = false;
    }

    private void checkHiddenFrame(@Nullable Long timestampNs) {
        if (!hiddenTesting || timestampNs == null || stopping) return;
        hiddenFrames++;
        if (hiddenFrames == HIDDEN_SKIP) hiddenStartNs = timestampNs;
        if (hiddenFrames != HIDDEN_SKIP + HIDDEN_COUNT) return;
        final float fps = HIDDEN_COUNT * 1_000_000_000f / Math.max(1L, timestampNs - hiddenStartNs);
        diagnostics.log("4K 60: measured=" + fps);
        if (fps < 50f) {
            fallbackTo30Fps("4K 60: the camera gives " + fps, null);
            return;
        }
        setHiddenState(cameraId, hiddenState(cameraId) == HIDDEN_TEST ? HIDDEN_WORKS : HIDDEN_WORKS_UNSTEADY);
        stopHiddenTest(false);
        if (firstFrameReceived) startRecordingAfterFirstFrame();
    }

    /** The camera has refused. Returns whether it is worth asking again without the stabilization of the driver. */
    private boolean refuseHidden() {
        final CameraSelection selection = captureSelection();
        if (!isHidden60(selection)) return false;
        final int state = hiddenState(selection.id);
        stopHiddenTest(false);
        if (state == HIDDEN_WORKS || state == HIDDEN_WORKS_UNSTEADY) return false; // it did work, so only this time
        final boolean again = systemStabilizationMode(selection) != CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_OFF;
        setHiddenState(selection.id, again ? HIDDEN_NEW_UNSTEADY : HIDDEN_NO);
        return again;
    }

    private final org.telegram.utils.recorder.audio.VoiceChanger.Keeper voice;

    RoundVideoCameraController(
            @NonNull Context context,
            @NonNull TextureView previewView,
            @NonNull RoundVideoSession.OutputResolution outputResolution,
            int videoBitrate,
            @NonNull RoundVideoSession.CameraResolution cameraResolution,
            @NonNull RoundVideoSession.FrameRate frameRate,
            boolean compositionEnabled,
            @NonNull org.telegram.utils.recorder.audio.VoiceChanger.Keeper voice,
            @NonNull RoundVideoDiagnostics diagnostics,
            @NonNull Callback callback
    ) {
        this.voice = voice;
        this.context = context.getApplicationContext();
        this.cameraManager = (CameraManager) context.getSystemService(Context.CAMERA_SERVICE);
        this.previewView = previewView;
        this.outputResolution = outputResolution;
        this.outputSize = outputResolution.getSize();
        this.videoBitrate = videoBitrate;
        this.requestedCameraResolution = cameraResolution;
        this.twoCameras = org.telegram.utils.settings.SharedSettings.roundVideoTwoCameras.get()
                && outputSize <= 1080
                && dualFailures < MAXIMUM_DUAL_FAILURES
                // The chosen frames go first. At 60 a Galaxy S25 Ultra gives only 30 as soon as the second camera is open, even if it
                // takes no pictures, and trying it out spoils the beginning of a recording. Google's phones may hang (bug 68725)
                && frameRate != RoundVideoSession.FrameRate.FPS_60
                && hasConcurrentPair(context);
        this.requestedFrameRate = frameRate;
        this.compositionEnabled = compositionEnabled;
        this.diagnostics = diagnostics;
        this.callback = callback;
        RoundVideoStabilizer gyroscope = stabilizationEnabled
                ? new RoundVideoStabilizer(this.context, diagnostics)
                : null;
        this.stabilizer = gyroscope != null && gyroscope.isAvailable() ? gyroscope : null;
        previewView.addOnLayoutChangeListener(layoutChangeListener);
    }

    void startSegment(
            @NonNull RoundVideoMp4Writer writer,
            long timelineOffsetUs,
            @NonNull RoundVideoSession.CameraFacing facing
    ) {
        if (released) {
            diagnostics.log("camera segment start ignored: controller released");
            return;
        }
        ensureThread();
        this.writer = writer;
        this.timelineOffsetUs = timelineOffsetUs;
        requestedFacing = facing;
        active = true;
        stopping = false;
        frameRateFallbackAttempted = false;
        firstFrameReceived = false;
        firstFrameRecoveryAttempted = false;
        commonStartRecorder = null;
        focusHeld = true;
        focusWritten = false;
        focusFrames = 0;
        firstPictureMs = 0;
        previewTransformEnabled = true;
        segmentStartedNs = SystemClock.elapsedRealtimeNanos();
        resetPreviewFrameMetrics();
        resetCaptureFpsMeasurement();
        diagnostics.log("camera segment start: facing=" + facing
                + ", timelineOffsetUs=" + timelineOffsetUs
                + ", textureAvailable=" + previewView.isAvailable());
        previewView.setSurfaceTextureListener(previewListener);
        maybeOpenCamera();
    }

    boolean setCameraFacing(@NonNull RoundVideoSession.CameraFacing facing) {
        requestedFacing = facing;
        Handler handler = cameraHandler;
        if (!active || handler == null) return false;
        handler.post(() -> switchCameraIfNeeded(facing));
        return true;
    }

    boolean setZoom(float ratio) {
        zoomRatio = ratio;
        Handler handler = cameraHandler;
        if (!active || handler == null) return false;
        handler.removeCallbacks(applyZoomRunnable);
        handler.post(applyZoomRunnable);
        return true;
    }

    private volatile boolean square;

    void setSquare(boolean square) {
        this.square = square;
        final RoundVideoGlProcessor processor = glProcessor;
        if (processor != null) processor.setSquare(square);
    }

    /** LuxGram: it is kept for the next segment of the same recording, until another camera is chosen. */
    boolean setExposure(float value) {
        exposure = clamp(value, -1f, 1f);
        Handler handler = cameraHandler;
        if (!active || handler == null) return false;
        handler.removeCallbacks(applyExposureRunnable);
        handler.post(applyExposureRunnable);
        return true;
    }

    boolean setTorchEnabled(boolean enabled) {
        Handler handler = cameraHandler;
        if (!active || handler == null) return false;
        handler.post(() -> {
            torchEnabled = enabled;
            torchVerificationPending = isTorchAvailable();
            torchVerificationFrames = 0;
            torchVerificationRetries = 0;
            diagnostics.log("torch requested: enabled=" + enabled
                    + ", available=" + isTorchAvailable()
                    + ", cameraId=" + cameraId
                    + ", facing=" + activeFacing);
            applyRepeatingRequest();
        });
        return true;
    }

    boolean stopSegment() {
        Handler handler = cameraHandler;
        if (!active || stopping || handler == null) return false;
        stopping = true;
        previewTransformEnabled = false;
        diagnostics.log("camera segment stop requested");
        handler.post(() -> {
            active = false;
            cancelCommonStartWait();
            if (recorder != null) {
                long stopPresentationTimeUs = recorder.requestStop();
                if (glProcessor != null && stopPresentationTimeUs != Long.MAX_VALUE) {
                    glProcessor.stopRecordingAt(stopPresentationTimeUs);
                }
            }
            closeCameraAndSurfaces();
            if (recorder != null) {
                recorder.stop();
                recorder = null;
            }
            stopping = false;
            callback.onRecordingStopped();
        });
        return true;
    }

    void release() {
        released = true;
        active = false;
        previewView.setSurfaceTextureListener(null);
        previewView.removeOnLayoutChangeListener(layoutChangeListener);
        Handler handler = cameraHandler;
        HandlerThread thread = cameraThread;
        cameraHandler = null;
        cameraThread = null;
        if (handler == null || thread == null) return;
        handler.post(() -> {
            cancelCommonStartWait();
            if (recorder != null) {
                long stopPresentationTimeUs = recorder.requestStop();
                if (glProcessor != null && stopPresentationTimeUs != Long.MAX_VALUE) {
                    glProcessor.stopRecordingAt(stopPresentationTimeUs);
                }
            }
            closeCameraAndSurfaces();
            if (recorder != null) {
                recorder.stop();
                recorder = null;
            }
            if (unsettledOpenRequests > 0) {
                // A result posted to a quit looper is dropped and its device never closed, so
                // the thread lives until every open request has answered.
                diagnostics.log("release waits for camera open results: pending="
                        + unsettledOpenRequests);
                quitWhenOpensSettle = thread;
            } else {
                thread.quitSafely();
            }
        });
    }

    /**
     * Issues one camera open with its own callback. Only the request still current for its role
     * when the device opens may hand it to the controller; a released, stopped or superseded
     * request closes the device it receives.
     */
    @SuppressLint("MissingPermission")
    private void openCameraTracked(@NonNull String id, boolean warm) throws CameraAccessException {
        OpenRequest request = new OpenRequest(warm ? warmDeviceCallback : deviceCallback, warm);
        if (warm) {
            warmOpenRequest = request;
        } else {
            mainOpenRequest = request;
        }
        try {
            cameraManager.openCamera(id, request, cameraHandler);
        } catch (CameraAccessException | RuntimeException e) {
            request.settle();
            if (warm ? warmOpenRequest == request : mainOpenRequest == request) {
                if (warm) warmOpenRequest = null; else mainOpenRequest = null;
            }
            throw e;
        }
    }

    private final class OpenRequest extends CameraDevice.StateCallback {
        private final CameraDevice.StateCallback delegate;
        private final boolean warm;
        private boolean settled;
        /** The delegate received the opened device and owns it from then on. */
        private boolean adopted;
        /** Any callback reached the delegate, so it also expects the device's onClosed. */
        private boolean delivered;

        OpenRequest(@NonNull CameraDevice.StateCallback delegate, boolean warm) {
            this.delegate = delegate;
            this.warm = warm;
            unsettledOpenRequests++;
        }

        void settle() {
            if (settled) return;
            settled = true;
            unsettledOpenRequests--;
            HandlerThread thread = quitWhenOpensSettle;
            if (unsettledOpenRequests <= 0 && thread != null) {
                quitWhenOpensSettle = null;
                diagnostics.log("camera open results settled after release; quitting thread");
                thread.quitSafely();
            }
        }

        private boolean isCurrent() {
            return !released && (warm ? warmOpenRequest : mainOpenRequest) == this;
        }

        private void detach() {
            if (warm ? warmOpenRequest == this : mainOpenRequest == this) {
                if (warm) warmOpenRequest = null; else mainOpenRequest = null;
            }
        }

        @Override
        public void onOpened(@NonNull CameraDevice device) {
            boolean current = isCurrent();
            detach();
            settle();
            if (!current) {
                diagnostics.log("stale camera open closed: id=" + device.getId()
                        + ", warm=" + warm + ", released=" + released);
                device.close();
                return;
            }
            adopted = true;
            delivered = true;
            ownedDevices.add(device);
            delegate.onOpened(device);
        }

        @Override
        public void onDisconnected(@NonNull CameraDevice device) {
            boolean current = isCurrent();
            settle();
            if (released || !adopted && !current) {
                device.close();
                return;
            }
            detach();
            delivered = true;
            delegate.onDisconnected(device);
        }

        @Override
        public void onError(@NonNull CameraDevice device, int error) {
            boolean current = isCurrent();
            settle();
            if (released || !adopted && !current) {
                diagnostics.log("stale camera error ignored: id=" + device.getId()
                        + ", error=" + cameraErrorName(error) + ", warm=" + warm);
                device.close();
                return;
            }
            detach();
            delivered = true;
            delegate.onError(device, error);
        }

        @Override
        public void onClosed(@NonNull CameraDevice device) {
            // A device that failed before opening is still closed by the delegate and tracked in
            // closingDevices until this callback, so it is forwarded after any delivery.
            if (delivered && !released) delegate.onClosed(device);
        }
    }

    private void ensureThread() {
        if (cameraThread != null) return;
        cameraThread = new HandlerThread("RoundVideoCamera2");
        cameraThread.start();
        cameraHandler = new Handler(cameraThread.getLooper());
    }

    private final Runnable applyZoomRunnable = this::applyZoomRequest;
    private final Runnable applyExposureRunnable = () -> {
        // a finger moves more often than the camera has steps
        if (exposureCompensation() != appliedExposure) applyRepeatingRequest();
    };

    /**
     * Some HALs (Oppo) reject or crash on a zoom change while the other camera streams
     * concurrently, so the first zoom ends dual-active and is applied once the standby closed.
     */
    private void applyZoomRequest() {
        if (dualActiveMode && zoomRatio != 1f) {
            if (!active || switchingCamera || captureSession == null
                    || !activeDualSessionConfigured) {
                return;
            }
            disableDualActive("zoom requested", null, AfterClose.APPLY_REQUEST);
            return;
        }
        applyRepeatingRequest();
    }

    private final TextureView.SurfaceTextureListener previewListener =
            new TextureView.SurfaceTextureListener() {
                @Override
                public void onSurfaceTextureAvailable(
                        @NonNull SurfaceTexture surfaceTexture,
                        int width,
                        int height
                ) {
                    diagnostics.log("preview surface available: view=" + width + "x" + height);
                    maybeOpenCamera();
                }

                @Override
                public void onSurfaceTextureSizeChanged(
                        @NonNull SurfaceTexture surfaceTexture,
                        int width,
                        int height
                ) {
                    diagnostics.log("preview surface size changed: view=" + width + "x" + height);
                    updatePreviewTransform();
                }

                @Override
                public boolean onSurfaceTextureDestroyed(@NonNull SurfaceTexture surfaceTexture) {
                    diagnostics.log("preview surface destroyed: active=" + active);
                    if (active) {
                        reportError(new IllegalStateException("Preview SurfaceTexture was destroyed"));
                    }
                    return true;
                }

                @Override
                public void onSurfaceTextureUpdated(@NonNull SurfaceTexture surfaceTexture) {
                    if (awaitingSwitchPreviewFrame) {
                        awaitingSwitchPreviewFrame = false;
                        RoundVideoFitter.writeLog("camera switched in " + elapsedMs(cameraSwitchStartedNs) + " ms, one after the other");
                        diagnostics.log("camera switch first preview frame: path="
                                + (dualActiveMode ? "DUAL_ACTIVE" : "SEQUENTIAL")
                                + ", totalElapsedMs=" + elapsedMs(cameraSwitchStartedNs));
                        callback.onCameraSwitchFirstFrame();
                    }
                    long now = SystemClock.elapsedRealtimeNanos();
                    long timestampNs = surfaceTexture.getTimestamp();
                    if (previewFpsStartedNs == 0L) {
                        previewFpsStartedNs = now;
                        diagnostics.log("preview frame delivery started: thread="
                                + Thread.currentThread().getName()
                                + ", view=" + previewView.getWidth() + "x" + previewView.getHeight()
                                + ", buffer=" + glPreviewBufferSize()
                                + ", attached=" + previewView.isAttachedToWindow()
                                + ", shown=" + previewView.isShown()
                                + ", alpha=" + previewView.getAlpha()
                                + ", hardwareAccelerated=" + previewView.isHardwareAccelerated()
                                + ", displayRefreshRate=" + (previewView.getDisplay() == null
                                ? "unknown" : previewView.getDisplay().getRefreshRate()));
                    }
                    if (previewLastCallbackNs != 0L) {
                        recordPreviewInterval(now - previewLastCallbackNs);
                    }
                    previewLastCallbackNs = now;
                    if (timestampNs > previewLastTimestampNs) {
                        if (previewTimestampFirstNs == 0L) previewTimestampFirstNs = timestampNs;
                        previewTimestampLastNs = timestampNs;
                        previewTimestampFrames++;
                    } else if (previewLastTimestampNs != 0L) {
                        previewTimestampNonMonotonic++;
                    }
                    previewLastTimestampNs = timestampNs;
                    previewFrames++;
                    long elapsedNs = now - previewFpsStartedNs;
                    if (elapsedNs >= FRAME_METRICS_PERIOD_NS) {
                        logPreviewFrameMetrics(now, elapsedNs);
                    }
                }
            };

    private void maybeOpenCamera() {
        Handler handler = cameraHandler;
        if (!active || handler == null || !previewView.isAvailable()) return;
        handler.post(this::openCameraIfReady);
    }

    @SuppressLint("MissingPermission")
    private void openCameraIfReady() {
        if (!active || isOpening() || cameraDevice != null) return;
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA)
                != PackageManager.PERMISSION_GRANTED) {
            reportError(new SecurityException("Camera permission is not granted"));
            return;
        }
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            reportError(new SecurityException("Audio recording permission is not granted"));
            return;
        }
        try {
            switchSelectionStartedNs = SystemClock.elapsedRealtimeNanos();
            selectCameraAndSizes(requestedFacing);
            long selectionElapsedMs = elapsedMs(switchSelectionStartedNs);
            if (cameraDevice == null && recorder == null) {
                prepareDualActiveSupport();
            }
            SurfaceTexture previewTexture = previewView.getSurfaceTexture();
            if (previewTexture == null) return;
            configurePreviewBuffer(previewTexture);
            if (previewSurface == null) previewSurface = new Surface(previewTexture);
            boolean openRequested = false;
            if (recorder == null) {
                // LuxGram: the encoders are prepared while the cameras open, not before it
                prepareRecorderAhead();
                openStandbyCameraIfNeeded();
                cameraOpenRequestedNs = SystemClock.elapsedRealtimeNanos();
                openCameraTracked(cameraId, false);
                openRequested = true;
                createRecordingPipelineWithFallback();
            } else if (glProcessor != null) {
                glProcessor.updateInputConfiguration(
                        recordingSize,
                        sourceCropSize,
                        isCameraTimestampRealtime()
                );
                glProcessor.setStabilizerGeometry(false, stabilizerGeometry(captureSelection()));
                if (!dualActiveMode && activeInputSecondary) {
                    activeInputSecondary = false;
                    glProcessor.setSecondaryInputActive(false);
                }
                recordingSurface = glProcessor.getCameraSurface();
                secondaryRecordingSurface = dualActiveMode
                        ? glProcessor.getSecondaryCameraSurface()
                        : null;
            }
            if (!openRequested) {
                openStandbyCameraIfNeeded();
                cameraOpenRequestedNs = SystemClock.elapsedRealtimeNanos();
            }
            diagnostics.log("camera open requested: id=" + cameraId
                    + ", recording=" + recordingSize
                    + ", crop=" + sourceCropSize
                    + ", selectionElapsedMs=" + selectionElapsedMs
                    + ", dualActive=" + dualActiveMode);
            if (!openRequested) openCameraTracked(cameraId, false);
        } catch (Exception e) {
            dropRecorderAhead();
            reportError(e);
        }
    }

    @Nullable
    private java.util.concurrent.FutureTask<RoundVideoCodecRecorder> recorderAhead;
    private int recorderAheadRate;

    private int recorderRate() {
        return encoderFrameRate > 0 ? encoderFrameRate : activeFrameRate.getValue();
    }

    private void prepareRecorderAhead() {
        dropRecorderAhead();
        final int rate = recorderRate();
        final RoundVideoCodecRecorder ahead = newRecorder(rate);
        recorderAheadRate = rate;
        recorderAhead = new java.util.concurrent.FutureTask<>(() -> {
            ahead.prepare();
            return ahead;
        });
        new Thread(recorderAhead, "RoundVideoPrepare").start();
    }

    /** The prepared recorder, or null when there is none for these frames: it is made the usual way then. */
    @Nullable
    private RoundVideoCodecRecorder takeRecorderAhead() {
        final java.util.concurrent.FutureTask<RoundVideoCodecRecorder> task = recorderAhead;
        recorderAhead = null;
        if (task == null) return null;
        try {
            final RoundVideoCodecRecorder ready = task.get();
            if (recorderAheadRate == recorderRate()) return ready;
            ready.stop();
        } catch (InterruptedException | java.util.concurrent.ExecutionException e) {
            diagnostics.log("recorder was not prepared ahead: " + e);
        }
        return null;
    }

    private void dropRecorderAhead() {
        final java.util.concurrent.FutureTask<RoundVideoCodecRecorder> task = recorderAhead;
        recorderAhead = null;
        if (task == null) return;
        try {
            task.get().stop();
        } catch (InterruptedException | java.util.concurrent.ExecutionException ignore) {
        }
    }

    @NonNull
    private RoundVideoCodecRecorder newRecorder(int rate) {
        final RoundVideoCodecRecorder made = new RoundVideoCodecRecorder(
                writer,
                timelineOffsetUs,
                outputSize,
                videoBitrate,
                rate,
                diagnostics,
                callback::onError,
                callback::onSegmentInterrupted
        );
        made.setVoice(voice);
        return made;
    }

    private boolean isOpening() {
        return mainOpenRequest != null;
    }

    private boolean isStandbyOpening() {
        return warmOpenRequest != null;
    }

    /**
     * The preview is always rendered by the GL processor from the single camera stream, so the
     * camera has one output in every mode and the preview shows exactly the recorded crop.
     */
    private void configurePreviewBuffer(@NonNull SurfaceTexture previewTexture) {
        int glPreviewSize = glPreviewBufferSize();
        previewTexture.setDefaultBufferSize(glPreviewSize, glPreviewSize);
    }

    /** Side of the square buffer the GL processor renders the preview into. */
    private int glPreviewBufferSize() {
        return Math.max(
                1,
                Math.min(
                        outputSize > 720 ? PREVIEW_SHORT_SIDE_HD : PREVIEW_SHORT_SIDE,
                        Math.min(previewView.getWidth(), previewView.getHeight())
                )
        );
    }

    private void createRecordingPipeline() throws IOException {
        // Later segments keep the first segment's encoder configuration: a different frame rate
        // can change the SPS, which cannot be appended to the same MP4 track.
        recorder = takeRecorderAhead();
        if (recorder == null) recorder = newRecorder(recorderRate());
        Surface encoderSurface = recorder.prepare();
        glProcessor = new RoundVideoGlProcessor(
                recordingSize,
                encoderSurface,
                previewSurface,
                dualActiveMode,
                outputSize,
                sourceCropSize,
                isCameraTimestampRealtime(),
                compositionEnabled,
                diagnostics,
                0,
                recorder,
                callback::onError
        );
        glProcessor.setFirstFrameListener(() -> {
            firstFrameReceived = true;
            firstPictureMs = Math.round(elapsedMs(segmentStartedNs));
            Handler handler = cameraHandler;
            if (handler != null) handler.post(this::startRecordingAfterFirstFrame);
            if (!hiddenTesting) callback.onFirstPicture();
        });
        appliedDisplayRotation = displayRotationDegrees();
        glProcessor.setDisplayRotation(appliedDisplayRotation);
        glProcessor.setStabilizer(stabilizer);
        glProcessor.setSquare(square);
        glProcessor.setGain(lightGain());
        recordingSurface = glProcessor.start();
        glProcessor.setStabilizerGeometry(false, stabilizerGeometry(captureSelection()));
        if (dualActiveMode) {
            CameraSelection secondarySelection = selectionForFacing(
                    selectedFacing == RoundVideoSession.CameraFacing.FRONT
                            ? RoundVideoSession.CameraFacing.BACK
                            : RoundVideoSession.CameraFacing.FRONT
            );
            if (secondarySelection == null) {
                throw new IllegalStateException("Secondary camera selection is unavailable");
            }
            glProcessor.configureSecondaryInput(
                    secondarySelection.recordingSize,
                    secondarySelection.sourceCropSize,
                    isCameraTimestampRealtime(secondarySelection.characteristics)
            );
            glProcessor.setStabilizerGeometry(true, stabilizerGeometry(secondarySelection));
            secondaryRecordingSurface = glProcessor.getSecondaryCameraSurface();
        } else {
            secondaryRecordingSurface = null;
        }
    }

    private void createRecordingPipelineWithFallback() throws IOException {
        try {
            createRecordingPipeline();
        } catch (IOException | RuntimeException e) {
            if (!dualActiveMode) throw e;
            diagnostics.log("camera dual-active fallback: reason=GL pipeline initialization failed"
                    + ", error=" + e);
            if (glProcessor != null) {
                glProcessor.stop();
                glProcessor = null;
            }
            if (recorder != null) {
                recorder.stop();
                recorder = null;
            }
            recordingSurface = null;
            secondaryRecordingSurface = null;
            dualActiveMode = false;
            dualPairSupported = false;
            dualDisabled = true;
            createRecordingPipeline();
        }
    }

    private void switchCameraIfNeeded(@NonNull RoundVideoSession.CameraFacing facing) {
        if (!active || switchingCamera || facing == activeFacing) return;
        switchingCamera = true;
        notifySwitchCompletion = true;
        torchEnabled = false;
        torchVerificationPending = false;
        zoomRatio = 1f;
        exposure = 0f;
        callback.onCameraSwitchStarted(facing);
        cameraSwitchStartedNs = SystemClock.elapsedRealtimeNanos();
        diagnostics.log("camera device switch started: from=" + activeFacing + ", to=" + facing);
        if (switchDualActiveCamera(facing)) {
            return;
        }
        if (dualActiveMode) {
            pendingWarmSwitchFacing = facing;
            diagnostics.log("camera switch path: waiting for DUAL_ACTIVE standby session");
            return;
        }
        if (glProcessor != null) glProcessor.beginCameraSwitch(activeFacing, facing);
        continueSequentialSwitch();
    }

    private boolean switchDualActiveCamera(
            @NonNull RoundVideoSession.CameraFacing facing
    ) {
        if (!dualActiveMode
                || !activeDualSessionConfigured
                || !warmDualSessionConfigured
                || cameraDevice == null
                || warmCameraDevice == null
                || captureSession == null
                || warmCaptureSession == null
                || warmCameraSelection == null
                || warmCameraSelection.facing != facing
                || glProcessor == null) {
            return false;
        }

        CameraDevice previousDevice = cameraDevice;
        cameraDevice = warmCameraDevice;
        warmCameraDevice = previousDevice;

        CameraCaptureSession previousSession = captureSession;
        captureSession = warmCaptureSession;
        warmCaptureSession = previousSession;
        stabilizationCheckFrames = 0;

        CaptureRequest.Builder previousBuilder = repeatingBuilder;
        repeatingBuilder = warmRepeatingBuilder;
        warmRepeatingBuilder = previousBuilder;

        Surface previousSurface = recordingSurface;
        recordingSurface = secondaryRecordingSurface;
        secondaryRecordingSurface = previousSurface;

        CameraSelection previousSelection = selectionForFacing(activeFacing);
        CameraSelection targetSelection = warmCameraSelection;
        warmCameraSelection = previousSelection;
        applySelection(targetSelection);
        activeFacing = facing;
        try {
            repeatingBuilder = createRepeatingRequestBuilder(
                    cameraDevice,
                    recordingSurface,
                    targetSelection,
                    true,
                    false
            );
            captureSession.setRepeatingRequest(
                    repeatingBuilder.build(),
                    captureCallback,
                    cameraHandler
            );
            if (warmCameraSelection != null) {
                warmRepeatingBuilder = createRepeatingRequestBuilder(
                        warmCameraDevice,
                        secondaryRecordingSurface,
                        warmCameraSelection,
                        false,
                        false
                );
                warmCaptureSession.setRepeatingRequest(
                        warmRepeatingBuilder.build(),
                        captureCallback,
                        cameraHandler
                );
            }
        } catch (CameraAccessException | IllegalArgumentException | IllegalStateException e) {
            fallbackFromDualMode("role switch request failed", e, false);
            return true;
        }
        activeInputSecondary = !activeInputSecondary;
        long switchStartedNs = cameraSwitchStartedNs;
        RoundVideoSession.CameraFacing switchedFacing = facing;
        glProcessor.setSecondaryInputActive(activeInputSecondary, () -> previewView.post(() -> {
            if (!active || activeFacing != switchedFacing) return;
            RoundVideoFitter.writeLog("camera switched in " + elapsedMs(switchStartedNs) + " ms, both were working");
            diagnostics.log("camera switch first preview frame: path=DUAL_ACTIVE"
                    + ", totalElapsedMs=" + elapsedMs(switchStartedNs));
            callback.onCameraSwitchFirstFrame();
        }));

        activeDualSessionConfigured = true;
        warmDualSessionConfigured = true;
        notifySwitchCompletion = false;
        switchingCamera = false;
        awaitingSwitchPreviewFrame = false;
        resetCaptureFpsMeasurement();

        diagnostics.log("camera switch path: DUAL_ACTIVE, activeId=" + cameraDevice.getId()
                + ", standbyId=" + warmCameraDevice.getId()
                + ", input=" + (activeInputSecondary ? 1 : 0)
                + ", elapsedMs=" + elapsedMs(cameraSwitchStartedNs));
        previewView.post(RoundVideoCameraController.this::updatePreviewTransform);
        callback.onConfigured(
                new CameraInfo(
                        activeFacing,
                        activeCameraResolution,
                        activeFrameRate,
                        recordingSize,
                        maximumZoomRatio,
                        minimumZoomRatio(),
                        isTorchAvailable(),
                        exposureStops()
                ),
                true
        );
        return true;
    }

    private void completePendingDualSwitchIfReady() {
        RoundVideoSession.CameraFacing pending = pendingWarmSwitchFacing;
        if (pending == null
                || !dualActiveMode
                || !activeDualSessionConfigured
                || !warmDualSessionConfigured) {
            return;
        }
        pendingWarmSwitchFacing = null;
        if (!switchDualActiveCamera(pending)) {
            switchingCamera = false;
            switchCameraIfNeeded(pending);
        }
    }

    private void continueSequentialSwitch() {
        pendingWarmSwitchFacing = null;
        diagnostics.log("camera switch path: sequential"
                + (dualPairSupported
                ? ", reason=standby session not ready"
                : ", reason=concurrent pair unavailable"));
        closeCaptureSession();
        if (cameraDevice != null) {
            CameraDevice device = cameraDevice;
            cameraDevice = null;
            cameraCloseRequestedNs = SystemClock.elapsedRealtimeNanos();
            closeDevice(device, AfterClose.REOPEN);
        } else if (!isOpening()) {
            switchingCamera = false;
            openCameraIfReady();
        }
        // Otherwise an open for the previous facing is in flight: its result arrives while
        // switchingCamera is set, is closed, and the target is opened after that.
    }

    /**
     * Issues the only close() the controller ever calls on a device it owns. The device stays
     * in {@link #closingDevices} until onClosed, so its late callbacks are ignored, and the
     * continuation runs once nothing is closing any more.
     */
    private void closeDevice(@NonNull CameraDevice device, @NonNull AfterClose action) {
        if (!closingDevices.contains(device)) closingDevices.add(device);
        if (action != AfterClose.NONE) afterClose = action;
        device.close();
    }

    private boolean isClosing(@NonNull CameraDevice device) {
        return closingDevices.contains(device);
    }

    private void onOwnedDeviceClosed(@NonNull CameraDevice device) {
        ownedDevices.remove(device);
        closingDevices.remove(device);
        if (device == cameraDevice) cameraDevice = null;
        if (device == warmCameraDevice) warmCameraDevice = null;
        diagnostics.log("camera device closed: id=" + device.getId()
                + ", owned=" + ownedDevices.size()
                + ", closing=" + closingDevices.size()
                + ", afterClose=" + afterClose
                + ", closeElapsedMs=" + elapsedMs(cameraCloseRequestedNs));
        if (!closingDevices.isEmpty()) return;
        AfterClose action = afterClose;
        afterClose = AfterClose.NONE;
        if (!active || stopping || action == AfterClose.NONE) return;
        switch (action) {
            case REOPEN:
                switchingCamera = false;
                openCameraIfReady();
                break;
            case RETRY_SESSION:
                if (cameraDevice != null && captureSession == null) {
                    diagnostics.log("retrying capture session after standby camera closed");
                    createCaptureSession();
                }
                break;
            case CONTINUE_SWITCH:
                diagnostics.log("continuing pending switch after DUAL_ACTIVE fallback");
                continueSequentialSwitch();
                break;
            case APPLY_REQUEST:
                applyRepeatingRequest();
                break;
            default:
                break;
        }
    }

    /** Closes every owned device and opens the requested camera again once all are gone. */
    private void closeAllAndReopen(@NonNull String reason, @Nullable Exception error) {
        dualDisabled = true;
        dualPairSupported = false;
        dualActiveMode = false;
        pendingWarmSwitchFacing = null;
        closeCaptureSession();
        closeWarmCaptureSession();
        cameraDevice = null;
        warmCameraDevice = null;
        warmCameraSelection = null;
        // Opens still in flight are superseded: their devices are closed when they arrive.
        mainOpenRequest = null;
        warmOpenRequest = null;
        diagnostics.log("camera recovery: reason=" + reason
                + ", target=" + requestedFacing
                + ", devices=" + ownedDevices.size()
                + ", switchElapsedMs=" + elapsedMs(cameraSwitchStartedNs)
                + (error == null ? "" : ", error=" + error));
        if (ownedDevices.isEmpty()) {
            switchingCamera = false;
            if (active && !stopping) openCameraIfReady();
            return;
        }
        cameraCloseRequestedNs = SystemClock.elapsedRealtimeNanos();
        for (CameraDevice device : new ArrayList<>(ownedDevices)) {
            closeDevice(device, AfterClose.REOPEN);
        }
    }

    private final CameraDevice.StateCallback deviceCallback = new CameraDevice.StateCallback() {
        @Override
        public void onOpened(@NonNull CameraDevice device) {
            diagnostics.log("camera opened: id=" + device.getId()
                    + ", elapsedMs=" + elapsedMs(cameraOpenRequestedNs)
                    + (notifySwitchCompletion ? ", switchElapsedMs="
                    + elapsedMs(cameraSwitchStartedNs) : ""));
            if (!active || switchingCamera) {
                closeDevice(device, switchingCamera ? AfterClose.REOPEN : AfterClose.NONE);
                return;
            }
            cameraDevice = device;
            if (dualActiveMode) {
                if (isStandbyOpening() || warmCameraDevice == null) {
                    diagnostics.log("active camera opened; waiting for dual peer before sessions");
                } else {
                    createDualCaptureSessions();
                }
            } else {
                createCaptureSession();
            }
        }

        @Override
        public void onDisconnected(@NonNull CameraDevice device) {
            diagnostics.log("camera disconnected: id=" + device.getId()
                    + ", closing=" + isClosing(device));
            if (isClosing(device)) {
                device.close();
                return;
            }
            if (device == warmCameraDevice) {
                handleStandbyDeviceFailure(device, "disconnected", null);
                return;
            }
            boolean unexpected = active && !stopping && !switchingCamera;
            if (cameraDevice == device) {
                closeCaptureSession();
                cameraDevice = null;
            }
            closeDevice(device, AfterClose.NONE);
            if (unexpected) {
                reportCameraLoss(new IllegalStateException("Camera device disconnected"));
            }
        }

        @Override
        public void onError(@NonNull CameraDevice device, int error) {
            diagnostics.log("camera error: id=" + device.getId()
                    + ", error=" + cameraErrorName(error) + " (" + error + ")"
                    + ", closing=" + isClosing(device));
            if (isClosing(device)) {
                device.close();
                return;
            }
            if (device == warmCameraDevice) {
                handleStandbyDeviceFailure(
                        device,
                        "error=" + cameraErrorName(error) + " (" + error + ")",
                        null
                );
                return;
            }
            if (hiddenTesting && active && !stopping && cameraDevice == device) {
                refuseHidden();
                frontSelection = null;
                backSelection = null;
                closeAllAndReopen("4K 60 broke the camera", null);
                return;
            }
            if (cameraDevice == device) {
                closeCaptureSession();
                cameraDevice = null;
            }
            closeDevice(device, AfterClose.NONE);
            reportCameraLoss(new IllegalStateException("Camera device error: "
                    + cameraErrorName(error) + " (" + error + ")"));
        }

        @Override
        public void onClosed(@NonNull CameraDevice device) {
            onOwnedDeviceClosed(device);
        }
    };

    /** Callback of the standby camera opened for dual-active; roles may swap after a switch. */
    private final CameraDevice.StateCallback warmDeviceCallback =
            new CameraDevice.StateCallback() {
                @Override
                public void onOpened(@NonNull CameraDevice device) {
                    if (!active || stopping || !dualActiveMode
                            || warmCameraSelection == null
                            || !device.getId().equals(warmCameraSelection.id)) {
                        diagnostics.log("stale warm camera open ignored: id=" + device.getId());
                        closeDevice(device, AfterClose.NONE);
                        return;
                    }
                    warmCameraDevice = device;
                    diagnostics.log("warm camera opened: id=" + device.getId()
                            + ", facing=" + warmCameraSelection.facing
                            + ", elapsedMs=" + elapsedMs(warmCameraOpenRequestedNs));
                    if (cameraDevice != null && captureSession == null && !switchingCamera) {
                        diagnostics.log("both camera devices opened; configuring dual sessions");
                        createDualCaptureSessions();
                    }
                }

                @Override
                public void onDisconnected(@NonNull CameraDevice device) {
                    diagnostics.log("warm camera disconnected: id=" + device.getId()
                            + ", closing=" + isClosing(device));
                    if (isClosing(device)) {
                        device.close();
                        return;
                    }
                    handleStandbyDeviceFailure(device, "disconnected", null);
                }

                @Override
                public void onError(@NonNull CameraDevice device, int error) {
                    diagnostics.log("warm camera error: id=" + device.getId()
                            + ", error=" + cameraErrorName(error) + " (" + error + ")"
                            + ", closing=" + isClosing(device));
                    if (isClosing(device)) {
                        device.close();
                        return;
                    }
                    handleStandbyDeviceFailure(
                            device,
                            "error=" + cameraErrorName(error) + " (" + error + ")",
                            new IllegalStateException("Warm camera device error: "
                                    + cameraErrorName(error) + " (" + error + ")")
                    );
                }

                @Override
                public void onClosed(@NonNull CameraDevice device) {
                    onOwnedDeviceClosed(device);
                }
            };

    private void openStandbyCameraIfNeeded() {
        if (!dualActiveMode || dualDisabled
                || isStandbyOpening() || warmCameraDevice != null) {
            return;
        }
        CameraSelection selection = selectionForFacing(
                selectedFacing == RoundVideoSession.CameraFacing.FRONT
                        ? RoundVideoSession.CameraFacing.BACK
                        : RoundVideoSession.CameraFacing.FRONT
        );
        if (selection == null) return;
        try {
            warmCameraSelection = selection;
            warmCameraOpenRequestedNs = SystemClock.elapsedRealtimeNanos();
            diagnostics.log("warm camera open requested: id=" + selection.id
                    + ", facing=" + selection.facing);
            openCameraTracked(selection.id, true);
        } catch (Exception e) {
            disableDualActive("standby open request failed", e);
        }
    }

    /**
     * A device opened as the standby failed. If it has become the active device through a
     * dual role switch the active segment is lost; otherwise dual-active ends and the session
     * continues on the active device alone.
     */
    private void handleStandbyDeviceFailure(
            @NonNull CameraDevice device,
            @NonNull String reason,
            @Nullable Exception error
    ) {
        if (device == cameraDevice) {
            closeCaptureSession();
            cameraDevice = null;
            closeDevice(device, AfterClose.NONE);
            reportCameraLoss(error != null
                    ? error
                    : new IllegalStateException("Active camera " + reason));
            return;
        }
        if (device == warmCameraDevice) warmCameraDevice = null;
        if (!dualActiveMode) {
            closeDevice(device, AfterClose.NONE);
            return;
        }
        dualFailed("second camera " + reason);
        diagnostics.log("camera dual-active fallback: reason=standby device " + reason
                + (error == null ? "" : ", error=" + error));
        dualActiveMode = false;
        dualPairSupported = false;
        dualDisabled = true;
        warmCameraSelection = null;
        closeWarmCaptureSession();
        boolean retrySession = active
                && cameraDevice != null
                && captureSession == null
                && !switchingCamera;
        boolean continueSwitch = switchingCamera && pendingWarmSwitchFacing != null;
        closeDevice(
                device,
                retrySession
                        ? AfterClose.RETRY_SESSION
                        : continueSwitch ? AfterClose.CONTINUE_SWITCH : AfterClose.NONE
        );
    }

    private void disableDualActive(@NonNull String reason, @Nullable Exception error) {
        disableDualActive(reason, error, AfterClose.NONE);
    }

    private void disableDualActive(
            @NonNull String reason,
            @Nullable Exception error,
            @NonNull AfterClose afterStandbyClose
    ) {
        if (dualActiveMode) dualFailed(reason);
        dualDisabled = true;
        dualPairSupported = false;
        dualActiveMode = false;
        diagnostics.log("camera dual-active disabled: reason=" + reason
                + (error == null ? "" : ", error=" + error));
        closeWarmCaptureSession();
        CameraDevice warm = warmCameraDevice;
        warmCameraDevice = null;
        warmCameraSelection = null;
        // A standby open still in flight is superseded and closed on arrival.
        warmOpenRequest = null;
        if (warm != null && warm != cameraDevice) {
            closeDevice(warm, afterStandbyClose);
        } else if (afterStandbyClose == AfterClose.APPLY_REQUEST) {
            applyRepeatingRequest();
        }
    }

    private void createDualCaptureSessions() {
        CameraDevice activeDevice = cameraDevice;
        CameraDevice standbyDevice = warmCameraDevice;
        if (!dualActiveMode
                || activeDevice == null
                || standbyDevice == null
                || recordingSurface == null
                || secondaryRecordingSurface == null
                || captureSession != null
                || warmCaptureSession != null) {
            return;
        }
        activeDualSessionConfigured = false;
        warmDualSessionConfigured = false;
        try {
            captureSessionRequestedNs = SystemClock.elapsedRealtimeNanos();
            diagnostics.log("dual capture sessions requested: activeId="
                    + activeDevice.getId() + ", standbyId=" + standbyDevice.getId()
                    + ", input=" + recordingSize + ", fpsRange=" + activeFpsRange);
            createActiveDualSession();
            createStandbyDualSession();
        } catch (CameraAccessException | IllegalArgumentException e) {
            fallbackFromDualMode("session request failed", e, false);
        }
    }

    private boolean activeDualTuned, warmDualTuned, dualTuningRejected;

    private void createActiveDualSession() throws CameraAccessException {
        activeDualTuned = createDualSession(cameraDevice, recordingSurface, captureSelection(), true, sessionCallback);
    }

    private void createStandbyDualSession() throws CameraAccessException {
        warmDualTuned = createDualSession(warmCameraDevice, secondaryRecordingSurface, warmCameraSelection, false, warmSessionCallback);
    }

    /**
     * LuxGram: a camera that learns only from the first request how it has to work sets itself up twice, which costs a
     * Galaxy S25 125 ms. So it is told when the session is made.
     */
    private boolean createDualSession(
            @NonNull CameraDevice device,
            @NonNull Surface surface,
            @NonNull CameraSelection selection,
            boolean activeControls,
            @NonNull CameraCaptureSession.StateCallback stateCallback
    ) throws CameraAccessException {
        final Handler handler = cameraHandler;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && !dualTuningRejected && handler != null) {
            try {
                final SessionConfiguration configuration = new SessionConfiguration(
                        SessionConfiguration.SESSION_REGULAR,
                        java.util.Collections.singletonList(new OutputConfiguration(surface)),
                        handler::post,
                        stateCallback
                );
                configuration.setSessionParameters(
                        createRepeatingRequestBuilder(device, surface, selection, activeControls, false).build());
                device.createCaptureSession(configuration);
                return true;
            } catch (CameraAccessException | RuntimeException e) {
                dualTuningRejected = true;
                diagnostics.log("tuned dual session rejected: " + e);
            }
        }
        device.createCaptureSession(Arrays.asList(surface), stateCallback, handler);
        return false;
    }

    /** A session that was refused together with its settings is asked for once more without them. */
    private boolean retryDualSessionPlain(boolean standby) {
        if (!(standby ? warmDualTuned : activeDualTuned)) return false;
        dualTuningRejected = true;
        try {
            if (standby) createStandbyDualSession(); else createActiveDualSession();
            return true;
        } catch (CameraAccessException | RuntimeException e) {
            return false;
        }
    }

    private final CameraCaptureSession.StateCallback warmSessionCallback =
            new CameraCaptureSession.StateCallback() {
                @Override
                public void onConfigured(@NonNull CameraCaptureSession session) {
                    if (!active || !dualActiveMode || warmCameraDevice == null
                            || session.getDevice() != warmCameraDevice
                            || secondaryRecordingSurface == null
                            || warmCameraSelection == null) {
                        diagnostics.log("stale standby capture session ignored: id="
                                + session.getDevice().getId());
                        session.close();
                        return;
                    }
                    try {
                        warmCaptureSession = session;
                        warmRepeatingBuilder = createRepeatingRequestBuilder(
                                warmCameraDevice,
                                secondaryRecordingSurface,
                                warmCameraSelection,
                                false,
                                true
                        );
                        session.setRepeatingRequest(
                                warmRepeatingBuilder.build(),
                                captureCallback,
                                cameraHandler
                        );
                        warmDualSessionConfigured = true;
                        diagnostics.log("standby capture session configured: id="
                                + session.getDevice().getId()
                                + ", elapsedMs=" + elapsedMs(captureSessionRequestedNs));
                        completePendingDualSwitchIfReady();
                    } catch (Exception e) {
                        fallbackFromDualMode("standby request submission failed", e, true);
                    }
                }

                @Override
                public void onConfigureFailed(@NonNull CameraCaptureSession session) {
                    session.close();
                    if (!dualActiveMode || warmCameraDevice == null
                            || session.getDevice() != warmCameraDevice) {
                        return;
                    }
                    if (retryDualSessionPlain(true)) return;
                    fallbackFromDualMode("standby session configuration failed", null, true);
                }

                @Override
                public void onClosed(@NonNull CameraCaptureSession session) {
                    if (warmCaptureSession == session) {
                        warmCaptureSession = null;
                        warmRepeatingBuilder = null;
                        warmDualSessionConfigured = false;
                    }
                }
            };

    private void fallbackFromDualMode(
            @NonNull String reason,
            @Nullable Exception error,
            boolean keepActiveSession
    ) {
        if (!dualActiveMode) return;
        dualFailed(reason + (error == null ? "" : ", " + error.getClass().getSimpleName()));
        diagnostics.log("camera dual-active fallback: reason=" + reason
                + ", keepActive=" + keepActiveSession
                + (error == null ? "" : ", error=" + error));
        dualActiveMode = false;
        dualPairSupported = false;
        dualDisabled = true;
        activeDualSessionConfigured = false;
        warmDualSessionConfigured = false;
        if (!keepActiveSession || captureSession == null) {
            closeAllAndReopen("DUAL_ACTIVE " + reason, error);
            return;
        }
        closeWarmCaptureSession();
        CameraDevice standby = warmCameraDevice;
        warmCameraDevice = null;
        warmCameraSelection = null;
        boolean continueSwitch = switchingCamera && pendingWarmSwitchFacing != null;
        if (standby != null) {
            closeDevice(
                    standby,
                    continueSwitch ? AfterClose.CONTINUE_SWITCH : AfterClose.NONE
            );
        } else if (continueSwitch) {
            continueSequentialSwitch();
        }
    }

    private void createCaptureSession() {
        CameraDevice device = cameraDevice;
        if (device == null || previewSurface == null || recordingSurface == null) return;
        try {
            captureSessionRequestedNs = SystemClock.elapsedRealtimeNanos();
            diagnostics.log("capture session requested: recording=" + recordingSize
                    + ", fpsRange=" + activeFpsRange);
            if (createTunedCaptureSession(device)) return;
            device.createCaptureSession(
                    Arrays.asList(recordingSurface),
                    sessionCallback,
                    cameraHandler
            );
        } catch (CameraAccessException | IllegalArgumentException e) {
            if (activeFrameRate == RoundVideoSession.FrameRate.FPS_60) {
                fallbackTo30Fps("60 fps session creation rejected", e);
            } else {
                reportError(e);
            }
        }
    }

    /**
     * LuxGram: tells the camera from the start that this is a video recording with stabilization,
     * so it sets up the same processing as for its own camera app.
     */
    private boolean createTunedCaptureSession(@NonNull CameraDevice device) {
        tunedSessionPending = false;
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P || tunedSessionRejected || dualActiveMode) {
            return false;
        }
        try {
            OutputConfiguration output = new OutputConfiguration(recordingSurface);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                    && activeCameraResolution == RoundVideoSession.CameraResolution.ULTRA) {
                long[] useCases = characteristics.get(CameraCharacteristics.SCALER_AVAILABLE_STREAM_USE_CASES);
                if (useCases != null) {
                    for (long useCase : useCases) {
                        if (useCase == CameraCharacteristics.SCALER_AVAILABLE_STREAM_USE_CASES_VIDEO_RECORD) {
                            output.setStreamUseCase(useCase);
                            break;
                        }
                    }
                }
            }
            Handler handler = cameraHandler;
            SessionConfiguration configuration = new SessionConfiguration(
                    SessionConfiguration.SESSION_REGULAR,
                    java.util.Collections.singletonList(output),
                    command -> {
                        if (handler != null) handler.post(command);
                    },
                    sessionCallback
            );
            configuration.setSessionParameters(createRepeatingRequestBuilder(false).build());
            device.createCaptureSession(configuration);
            tunedSessionPending = true;
            return true;
        } catch (CameraAccessException | RuntimeException e) {
            tunedSessionRejected = true;
            diagnostics.log("tuned capture session rejected: " + e);
            return false;
        }
    }

    private final CameraCaptureSession.StateCallback sessionCallback =
            new CameraCaptureSession.StateCallback() {
                @Override
                public void onConfigured(@NonNull CameraCaptureSession session) {
                    if (!active || cameraDevice == null
                            || session.getDevice() != cameraDevice) {
                        diagnostics.log("stale capture session ignored: deviceId="
                                + session.getDevice().getId());
                        session.close();
                        return;
                    }
                    captureSession = session;
                    stabilizationCheckFrames = 0;
                    tunedSessionPending = false;
                    startHiddenTest();
                    try {
                        activeFacing = selectedFacing;
                        repeatingBuilder = createRepeatingRequestBuilder(true);
                        if (glProcessor != null) glProcessor.onCameraSessionConfigured();
                        boolean pendingDualSwitch = dualActiveMode
                                && pendingWarmSwitchFacing != null;
                        boolean wasSwitch = notifySwitchCompletion && !pendingDualSwitch;
                        submitRepeatingRequest();
                        if (!firstFrameReceived) {
                            cameraHandler.removeCallbacks(firstFrameTimeoutRunnable);
                            cameraHandler.postDelayed(
                                    firstFrameTimeoutRunnable,
                                    FIRST_FRAME_TIMEOUT_MS
                            );
                        } else {
                            // A first frame that raced a recovery was dropped with its session.
                            startRecordingAfterFirstFrame();
                        }
                        if (dualActiveMode) activeDualSessionConfigured = true;
                        if (!pendingDualSwitch) notifySwitchCompletion = false;
                        if (wasSwitch) switchingCamera = false;
                        awaitingSwitchPreviewFrame = wasSwitch;
                        diagnostics.log("capture session configured: facing=" + activeFacing
                                + ", fpsRange=" + activeFpsRange
                                + ", elapsedMs=" + elapsedMs(captureSessionRequestedNs)
                                + ", segmentElapsedMs=" + elapsedMs(segmentStartedNs)
                                + (wasSwitch ? ", switchPath=SEQUENTIAL"
                                + ", switchElapsedMs=" + elapsedMs(cameraSwitchStartedNs) : ""));
                        previewView.post(RoundVideoCameraController.this::updatePreviewTransform);
                        callback.onConfigured(
                                new CameraInfo(
                                        activeFacing,
                                        activeCameraResolution,
                                        activeFrameRate,
                                        recordingSize,
                                        maximumZoomRatio,
                                        minimumZoomRatio(),
                                        isTorchAvailable(),
                                        exposureStops()
                                ),
                                wasSwitch
                        );
                        if (pendingDualSwitch) {
                            completePendingDualSwitchIfReady();
                        } else if (requestedFacing != activeFacing) {
                            switchCameraIfNeeded(requestedFacing);
                        }
                    } catch (Exception e) {
                        if (dualActiveMode) {
                            fallbackFromDualMode("active request submission failed", e, false);
                        } else if (activeFrameRate == RoundVideoSession.FrameRate.FPS_60) {
                            fallbackTo30Fps("60 fps request submission rejected", e);
                        } else {
                            reportError(e);
                        }
                    }
                }

                @Override
                public void onConfigureFailed(@NonNull CameraCaptureSession session) {
                    session.close();
                    if (cameraDevice == null || session.getDevice() != cameraDevice) {
                        diagnostics.log("stale capture session configuration failure ignored: id="
                                + session.getDevice().getId());
                        return;
                    }
                    if (captureSession == session) {
                        captureSession = null;
                        repeatingBuilder = null;
                    }
                    if (!active || cameraDevice == null || stopping) {
                        diagnostics.log("stale capture session configuration failure ignored");
                        return;
                    }
                    if (tunedSessionPending) {
                        tunedSessionPending = false;
                        tunedSessionRejected = true;
                        diagnostics.log("tuned capture session failed, using a plain one");
                        createCaptureSession();
                        return;
                    }
                    if (dualActiveMode) {
                        if (retryDualSessionPlain(false)) return;
                        fallbackFromDualMode(
                                "active session configuration failed",
                                null,
                                false
                        );
                        return;
                    }
                    if (activeFrameRate == RoundVideoSession.FrameRate.FPS_60) {
                        fallbackTo30Fps("60 fps session configuration failed", null);
                    } else {
                        reportError(new IllegalStateException(
                                "Camera capture session configuration failed"
                        ));
                    }
                }

                @Override
                public void onClosed(@NonNull CameraCaptureSession session) {
                    if (captureSession != session) return;
                    captureSession = null;
                    repeatingBuilder = null;
                    torchVerificationPending = false;
                    diagnostics.log("capture session closed");
                }
            };

    private void startRecordingAfterFirstFrame() {
        if (hiddenTesting || !active || captureSession == null || recorder == null || recorder.isStarted()) return;
        try {
            RoundVideoCodecRecorder currentRecorder = recorder;
            commonStartRecorder = currentRecorder;
            Handler handler = cameraHandler;
            if (handler != null) {
                handler.removeCallbacks(commonStartTimeoutRunnable);
                handler.postDelayed(commonStartTimeoutRunnable, COMMON_START_TIMEOUT_MS);
            }
            currentRecorder.startRecording(
                    () -> postToCameraThread(
                            () -> startVideoAfterAudioReady(currentRecorder)
                    ),
                    () -> postToCameraThread(
                            () -> announceRecordingStarted(currentRecorder)
                    )
            );
            diagnostics.log("first camera frame received; audio startup requested: segmentElapsedMs="
                    + elapsedMs(segmentStartedNs));
        } catch (RuntimeException e) {
            cancelCommonStartWait();
            reportError(e);
        }
    }

    private void startVideoAfterAudioReady(
            @NonNull RoundVideoCodecRecorder expectedRecorder
    ) {
        if (!active || stopping || recorder != expectedRecorder
                || captureSession == null || glProcessor == null) {
            return;
        }
        try {
            glProcessor.startRecording(expectedRecorder.getTimeOriginNs());
            diagnostics.log("common A/V start armed; waiting for next camera frame: segmentElapsedMs="
                    + elapsedMs(segmentStartedNs));
        } catch (RuntimeException e) {
            cancelCommonStartWait();
            reportError(e);
        }
    }

    private void announceRecordingStarted(
            @NonNull RoundVideoCodecRecorder expectedRecorder
    ) {
        if (!active || stopping || recorder != expectedRecorder) return;
        cancelCommonStartWait();
        if (encoderFrameRate == 0) encoderFrameRate = expectedRecorder.getVideoFrameRate();
        diagnostics.log("common A/V start completed: segmentElapsedMs="
                + elapsedMs(segmentStartedNs));
        callback.onRecordingStarted();
        RoundVideoFitter.writeLog("circle started in " + Math.round(elapsedMs(segmentStartedNs)) + " ms, first picture after " + firstPictureMs
                + " ms, " + (dualActiveMode ? "two cameras" : "one camera"));
    }

    /*
     * LuxGram: the lens begins every recording far from where it is needed and looks for the focus for more than half a
     * second. So it is put at once where it was sharp last time, and after a few frames the camera follows by itself.
     */
    private static final String FOCUS = "lux_round_focus_";
    private static final int HELD_FRAMES = 4;
    private static final java.util.concurrent.ConcurrentHashMap<String, Float> lastFocus = new java.util.concurrent.ConcurrentHashMap<>();
    private volatile boolean focusHeld;
    private boolean focusWritten;
    private int focusFrames;
    private volatile int firstPictureMs;

    private void holdLastFocus(@NonNull CaptureRequest.Builder builder, @NonNull CameraSelection selection) {
        if (!focusHeld) return;
        final Float nearest = selection.characteristics.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE);
        Float distance = lastFocus.get(selection.id);
        if (distance == null) {
            distance = org.telegram.utils.settings.SettingsPreferences.get().getFloat(FOCUS + selection.id, -1f);
        }
        if (nearest == null || nearest <= 0f || distance < 0f || !contains(
                selection.characteristics.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES), CaptureRequest.CONTROL_AF_MODE_OFF)) {
            focusHeld = false;
            return;
        }
        builder.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_OFF);
        builder.set(CaptureRequest.LENS_FOCUS_DISTANCE, Math.min(distance, nearest));
    }

    private void followFocus(@NonNull TotalCaptureResult result) {
        if (focusHeld) {
            if (++focusFrames >= HELD_FRAMES) {
                focusHeld = false;
                applyRepeatingRequest();
            }
            return;
        }
        final Integer state = result.get(CaptureResult.CONTROL_AF_STATE);
        if (cameraId == null || state == null || state != CaptureResult.CONTROL_AF_STATE_PASSIVE_FOCUSED) return;
        final Float distance = result.get(CaptureResult.LENS_FOCUS_DISTANCE);
        if (distance != null && distance >= 0f) lastFocus.put(cameraId, distance);
        if (!focusWritten) {
            focusWritten = true;
            RoundVideoFitter.writeLog("sharp after " + Math.round(elapsedMs(segmentStartedNs)) + " ms"
                    + (focusFrames > 0 ? ", began from the last focus" : ""));
        }
    }

    private void keepFocus() {
        if (lastFocus.isEmpty()) return;
        final android.content.SharedPreferences.Editor editor = org.telegram.utils.settings.SettingsPreferences.get().edit();
        for (java.util.Map.Entry<String, Float> one : lastFocus.entrySet()) editor.putFloat(FOCUS + one.getKey(), one.getValue());
        editor.apply();
    }

    private void postToCameraThread(@NonNull Runnable runnable) {
        Handler handler = cameraHandler;
        if (handler != null) handler.post(runnable);
    }

    private void cancelCommonStartWait() {
        Handler handler = cameraHandler;
        if (handler != null) handler.removeCallbacks(commonStartTimeoutRunnable);
        commonStartRecorder = null;
    }

    private void applyRepeatingRequest() {
        CameraCaptureSession session = captureSession;
        if (!active || session == null || cameraDevice == null) return;
        try {
            repeatingBuilder = createRepeatingRequestBuilder(false);
            submitRepeatingRequest();
        } catch (IllegalStateException e) {
            if (dualActiveMode) {
                fallbackFromDualMode("active repeating request rejected", e, false);
            } else {
                recoverFromClosedCamera(session, e);
            }
        } catch (CameraAccessException | IllegalArgumentException e) {
            if (dualActiveMode) {
                fallbackFromDualMode("active repeating request failed", e, false);
            } else if (activeFrameRate == RoundVideoSession.FrameRate.FPS_60) {
                fallbackTo30Fps("60 fps updated request rejected", e);
            } else {
                reportError(e);
            }
        }
    }

    private void recoverFromClosedCamera(
            @NonNull CameraCaptureSession session,
            @NonNull IllegalStateException error
    ) {
        if (!active || stopping || session != captureSession) {
            diagnostics.log("stale repeating request rejection ignored: " + error.getMessage());
            return;
        }

        diagnostics.log("repeating request rejected by closed camera; reopening device: "
                + error.getMessage());
        closeCaptureSession();
        CameraDevice device = cameraDevice;
        cameraDevice = null;
        if (device != null) {
            cameraCloseRequestedNs = SystemClock.elapsedRealtimeNanos();
            closeDevice(device, AfterClose.REOPEN);
        } else {
            openCameraIfReady();
        }
    }

    @NonNull
    private CaptureRequest.Builder createRepeatingRequestBuilder(boolean logConfiguration)
            throws CameraAccessException {
        CameraDevice device = cameraDevice;
        if (device == null || recordingSurface == null) {
            throw new IllegalStateException("Camera request surfaces are unavailable");
        }
        CameraSelection selection = captureSelection();
        return createRepeatingRequestBuilder(
                device,
                recordingSurface,
                selection,
                true,
                logConfiguration
        );
    }

    @NonNull
    private CaptureRequest.Builder createRepeatingRequestBuilder(
            @NonNull CameraDevice device,
            @NonNull Surface cameraInputSurface,
            @NonNull CameraSelection selection,
            boolean activeControls,
            boolean logConfiguration
    ) throws CameraAccessException {
        CaptureRequest.Builder builder = device.createCaptureRequest(CameraDevice.TEMPLATE_RECORD);
        builder.addTarget(cameraInputSurface);
        builder.set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO);
        builder.set(
                CaptureRequest.CONTROL_CAPTURE_INTENT,
                CaptureRequest.CONTROL_CAPTURE_INTENT_VIDEO_RECORD
        );
        setContinuousVideoAf(builder, selection.characteristics);
        applyStabilization(builder, selection);
        if (selection.cameraResolution == RoundVideoSession.CameraResolution.ULTRA) {
            applyBestProcessing(builder, selection);
        }
        if (selection.fpsRange != null) {
            builder.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, selection.fpsRange);
            if (logConfiguration) {
                diagnostics.log("capture FPS range selected: " + selection.fpsRange
                        + ", cameraId=" + selection.id
                        + ", active=" + activeControls);
            }
        }
        if (activeControls) {
            holdLastFocus(builder, selection);
            applyZoom(builder);
            applyTorch(builder);
            applyExposure(builder);
        } else {
            int[] aeModes = selection.characteristics.get(
                    CameraCharacteristics.CONTROL_AE_AVAILABLE_MODES
            );
            if (contains(aeModes, CaptureRequest.CONTROL_AE_MODE_ON)) {
                builder.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON);
            }
            builder.set(CaptureRequest.FLASH_MODE, CaptureRequest.FLASH_MODE_OFF);
        }
        requestGeneration++;
        builder.setTag(requestGeneration);
        if (torchVerificationPending) torchVerificationGeneration = requestGeneration;
        return builder;
    }

    /**
     * LuxGram: the stabilization of the camera driver, the same one the phone's own camera app
     * is built on. The stronger mode covers every stream, the older one only the recorded ones.
     */
    private int systemStabilizationMode(@NonNull CameraSelection selection) {
        if (!stabilizationEnabled || stabilizationNotApplied.contains(stabilizationKey(selection))
                || isHidden60(selection) && isUnsteady(hiddenState(selection.id))) {
            return CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_OFF;
        }
        final int[] modes = selection.characteristics.get(
                CameraCharacteristics.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && contains(modes, CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_PREVIEW_STABILIZATION)) {
            return CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_PREVIEW_STABILIZATION;
        }
        return contains(modes, CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_ON)
                ? CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_ON
                : CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_OFF;
    }

    private static boolean isUnsteady(int state) {
        return state == HIDDEN_NEW_UNSTEADY || state == HIDDEN_WORKS_UNSTEADY || state == HIDDEN_TEST_UNSTEADY;
    }

    private String stabilizationKey(@NonNull CameraSelection selection) {
        return selection.id + "/" + selection.recordingSize + "/" + selection.frameRate + (dualActiveMode ? "/2" : "");
    }

    private void applyStabilization(
            @NonNull CaptureRequest.Builder builder,
            @NonNull CameraSelection selection
    ) {
        final int mode = systemStabilizationMode(selection);
        final int[] modes = selection.characteristics.get(
                CameraCharacteristics.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES);
        if (contains(modes, mode)) builder.set(CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE, mode);
    }

    /** Correction by the gyroscope, only where the driver gives no stabilization. */
    @Nullable
    private RoundVideoStabilizerCore.Geometry stabilizerGeometry(@NonNull CameraSelection selection) {
        if (stabilizer == null || selection.characteristics == null || selection.recordingSize == null
                || systemStabilizationMode(selection) != CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_OFF) {
            return null;
        }
        return RoundVideoStabilizer.geometryOf(selection.characteristics, selection.recordingSize);
    }

    /** The driver may ignore the request, for example at 60 fps. Then the gyroscope takes over. */
    private void checkStabilization(@NonNull TotalCaptureResult result) {
        if (stabilizer != null) {
            stabilizer.setCaptureState(
                    result.get(CaptureResult.SENSOR_EXPOSURE_TIME),
                    result.get(CaptureResult.SENSOR_ROLLING_SHUTTER_SKEW),
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
                            ? result.get(CaptureResult.CONTROL_ZOOM_RATIO)
                            : null
            );
        }
        if (!stabilizationEnabled || stabilizationCheckFrames > 5
                || ++stabilizationCheckFrames != 5) {
            return;
        }
        final CameraSelection selection = captureSelection();
        final int requested = systemStabilizationMode(selection);
        final Integer actual = result.get(CaptureResult.CONTROL_VIDEO_STABILIZATION_MODE);
        diagnostics.log("stabilization: camera=" + selection.id + ", requested=" + requested
                + ", actual=" + actual + ", gyroscope=" + (stabilizer != null
                && requested == CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_OFF));
        if (requested != CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_OFF
                && actual != null && actual == CaptureResult.CONTROL_VIDEO_STABILIZATION_MODE_OFF) {
            stabilizationNotApplied.add(stabilizationKey(selection));
            if (glProcessor != null) {
                glProcessor.setStabilizerGeometry(activeInputSecondary, stabilizerGeometry(selection));
            }
        }
        com.radolyn.ayugram.LuxRecordMeter.steady =
                systemStabilizationMode(selection) != CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_OFF
                        || stabilizerGeometry(selection) != null;
    }

    /**
     * LuxGram: what the phone's own camera app turns on for video. High-quality noise reduction
     * and sharpening may lower the frame rate, so at 60 fps the fast versions stay.
     */
    private static void applyBestProcessing(
            @NonNull CaptureRequest.Builder builder,
            @NonNull CameraSelection selection
    ) {
        final CameraCharacteristics camera = selection.characteristics;
        final boolean fast = selection.frameRate == RoundVideoSession.FrameRate.FPS_60;
        int[] modes = camera.get(CameraCharacteristics.NOISE_REDUCTION_AVAILABLE_NOISE_REDUCTION_MODES);
        int mode = fast ? CaptureRequest.NOISE_REDUCTION_MODE_FAST : CaptureRequest.NOISE_REDUCTION_MODE_HIGH_QUALITY;
        if (contains(modes, mode)) builder.set(CaptureRequest.NOISE_REDUCTION_MODE, mode);
        modes = camera.get(CameraCharacteristics.EDGE_AVAILABLE_EDGE_MODES);
        mode = fast ? CaptureRequest.EDGE_MODE_FAST : CaptureRequest.EDGE_MODE_HIGH_QUALITY;
        if (contains(modes, mode)) builder.set(CaptureRequest.EDGE_MODE, mode);
        modes = camera.get(CameraCharacteristics.TONEMAP_AVAILABLE_TONE_MAP_MODES);
        mode = fast ? CaptureRequest.TONEMAP_MODE_FAST : CaptureRequest.TONEMAP_MODE_HIGH_QUALITY;
        if (contains(modes, mode)) builder.set(CaptureRequest.TONEMAP_MODE, mode);
    }

    private void submitRepeatingRequest() throws CameraAccessException {
        CameraCaptureSession session = captureSession;
        CaptureRequest.Builder builder = repeatingBuilder;
        if (session == null || builder == null) return;
        CaptureRequest request = builder.build();
        session.setRepeatingRequest(request, captureCallback, cameraHandler);
    }

    private final CameraCaptureSession.CaptureCallback captureCallback =
            new CameraCaptureSession.CaptureCallback() {
                @Override
                public void onCaptureCompleted(
                        @NonNull CameraCaptureSession session,
                        @NonNull CaptureRequest request,
                        @NonNull TotalCaptureResult result
                ) {
                    if (session != captureSession) return;
                    checkStabilization(result);
                    checkLens(result);
                    followFocus(result);
                    if (session != captureSession) return;
                    verifyTorchResult(request, result);
                    Long timestampNs = result.get(CaptureResult.SENSOR_TIMESTAMP);
                    checkHiddenFrame(timestampNs);
                    if (session != captureSession) return;
                    if (timestampNs == null || timestampNs <= captureFpsLastTimestampNs) return;
                    long callbackNs = SystemClock.elapsedRealtimeNanos();
                    if (captureFpsFirstTimestampNs == 0L) {
                        captureFpsFirstTimestampNs = timestampNs;
                        captureFrames = 1L;
                    } else {
                        recordCaptureSensorInterval(timestampNs - captureFpsLastTimestampNs);
                        captureFrames++;
                    }
                    if (captureLastCallbackNs != 0L) {
                        long callbackIntervalNs = callbackNs - captureLastCallbackNs;
                        captureCallbackIntervalCount++;
                        captureCallbackIntervalTotalNs += callbackIntervalNs;
                        captureCallbackIntervalMaximumNs = Math.max(
                                captureCallbackIntervalMaximumNs,
                                callbackIntervalNs
                        );
                    }
                    captureLastCallbackNs = callbackNs;
                    captureFpsLastTimestampNs = timestampNs;
                    long durationNs = timestampNs - captureFpsFirstTimestampNs;
                    if (durationNs < 1_200_000_000L) return;
                    float measuredFps = (captureFrames - 1L) * 1_000_000_000f / durationNs;
                    writeRate(measuredFps);
                    if (durationNs < 3_000_000_000L) return;
                    int expectedFps = activeFrameRate == null
                            ? 0
                            : activeFrameRate.getValue();
                    diagnostics.log("camera capture rate: measuredFps=" + measuredFps
                            + ", requestedFps=" + requestedFrameRate.getValue()
                            + ", activeFps=" + (expectedFps == 0 ? "unknown" : expectedFps)
                            + ", targetMet=" + (expectedFps == 0
                            || measuredFps >= expectedFps * 0.85f)
                            + ", fpsRange=" + activeFpsRange
                            + ", sensorIntervalMs={avg="
                            + averageMs(captureSensorIntervalTotalNs, captureSensorIntervalCount)
                            + ", min=" + nanosToMs(captureSensorIntervalMinimumNs)
                            + ", max=" + nanosToMs(captureSensorIntervalMaximumNs)
                            + ", jitter=" + standardDeviationMs(
                            captureSensorIntervalTotalNs,
                            captureSensorIntervalSquaredTotalNs,
                            captureSensorIntervalCount)
                            + "}, sensorGaps={over50ms=" + captureSensorGapsOver50Ms
                            + ", over100ms=" + captureSensorGapsOver100Ms
                            + "}, callbackIntervalMs={avg="
                            + averageMs(captureCallbackIntervalTotalNs, captureCallbackIntervalCount)
                            + ", max=" + nanosToMs(captureCallbackIntervalMaximumNs) + "}");
                    resetCaptureFpsMeasurement();
                    captureFpsFirstTimestampNs = timestampNs;
                    captureFpsLastTimestampNs = timestampNs;
                    captureFrames = 1L;
                    captureLastCallbackNs = callbackNs;
                    checkTwoCameraRate(measuredFps);
                }
            };

    private void verifyTorchResult(
            @NonNull CaptureRequest request,
            @NonNull TotalCaptureResult result
    ) {
        if (!torchVerificationPending) return;
        Object tag = request.getTag();
        if (!(tag instanceof Integer) || (Integer) tag != torchVerificationGeneration) return;
        torchVerificationFrames++;
        Integer resultMode = result.get(CaptureResult.FLASH_MODE);
        Integer flashState = result.get(CaptureResult.FLASH_STATE);
        boolean modeMatches = torchEnabled
                ? resultMode != null && resultMode == CaptureResult.FLASH_MODE_TORCH
                : resultMode == null || resultMode == CaptureResult.FLASH_MODE_OFF;
        boolean stateMatches = !torchEnabled
                || flashState == null
                || flashState == CaptureResult.FLASH_STATE_FIRED
                || flashState == CaptureResult.FLASH_STATE_PARTIAL;
        if (modeMatches && stateMatches) {
            diagnostics.log("torch result confirmed: enabled=" + torchEnabled
                    + ", resultMode=" + resultMode
                    + ", flashState=" + flashState
                    + ", frames=" + torchVerificationFrames
                    + ", retries=" + torchVerificationRetries);
            torchVerificationPending = false;
            return;
        }
        if (torchVerificationFrames == TORCH_VERIFICATION_RETRY_FRAME
                && torchVerificationRetries == 0) {
            torchVerificationRetries++;
            torchVerificationFrames = 0;
            diagnostics.log("torch result not applied; rebuilding request: enabled="
                    + torchEnabled
                    + ", resultMode=" + resultMode
                    + ", flashState=" + flashState);
            applyRepeatingRequest();
        } else if (torchVerificationFrames >= TORCH_VERIFICATION_FAILURE_FRAME) {
            diagnostics.log("torch result failed: enabled=" + torchEnabled
                    + ", resultMode=" + resultMode
                    + ", flashState=" + flashState
                    + ", retries=" + torchVerificationRetries);
            torchVerificationPending = false;
        }
    }

    private void recordPreviewInterval(long intervalNs) {
        previewIntervalCount++;
        previewIntervalTotalNs += intervalNs;
        previewIntervalSquaredTotalNs += (double) intervalNs * intervalNs;
        if (previewIntervalMinimumNs == 0L || intervalNs < previewIntervalMinimumNs) {
            previewIntervalMinimumNs = intervalNs;
        }
        previewIntervalMaximumNs = Math.max(previewIntervalMaximumNs, intervalNs);
        if (intervalNs > FRAME_GAP_WARNING_NS) previewGapsOver50Ms++;
        if (intervalNs > FRAME_GAP_SEVERE_NS) previewGapsOver100Ms++;
    }

    private void logPreviewFrameMetrics(long nowNs, long elapsedNs) {
        long timestampDurationNs = previewTimestampLastNs - previewTimestampFirstNs;
        float timestampFps = timestampDurationNs > 0L && previewTimestampFrames > 1L
                ? (previewTimestampFrames - 1L) * 1_000_000_000f / timestampDurationNs
                : 0f;
        diagnostics.log("preview frame delivery: callbackFps="
                + previewFrames * 1_000_000_000f / elapsedNs
                + ", timestampFps=" + timestampFps
                + ", callbackIntervalMs={avg="
                + averageMs(previewIntervalTotalNs, previewIntervalCount)
                + ", min=" + nanosToMs(previewIntervalMinimumNs)
                + ", max=" + nanosToMs(previewIntervalMaximumNs)
                + ", jitter=" + standardDeviationMs(
                previewIntervalTotalNs,
                previewIntervalSquaredTotalNs,
                previewIntervalCount)
                + "}, gaps={over50ms=" + previewGapsOver50Ms
                + ", over100ms=" + previewGapsOver100Ms
                + "}, nonMonotonicTimestamps=" + previewTimestampNonMonotonic
                + ", viewState={shown=" + previewView.isShown()
                + ", alpha=" + previewView.getAlpha()
                + ", windowVisibility=" + previewView.getWindowVisibility() + "}");
        resetPreviewFrameMetrics();
        previewFpsStartedNs = nowNs;
    }

    private void recordCaptureSensorInterval(long intervalNs) {
        captureSensorIntervalCount++;
        captureSensorIntervalTotalNs += intervalNs;
        captureSensorIntervalSquaredTotalNs += (double) intervalNs * intervalNs;
        if (captureSensorIntervalMinimumNs == 0L
                || intervalNs < captureSensorIntervalMinimumNs) {
            captureSensorIntervalMinimumNs = intervalNs;
        }
        captureSensorIntervalMaximumNs = Math.max(captureSensorIntervalMaximumNs, intervalNs);
        if (intervalNs > FRAME_GAP_WARNING_NS) captureSensorGapsOver50Ms++;
        if (intervalNs > FRAME_GAP_SEVERE_NS) captureSensorGapsOver100Ms++;
    }

    private void resetPreviewFrameMetrics() {
        previewFpsStartedNs = 0L;
        previewFrames = 0L;
        previewLastCallbackNs = 0L;
        previewLastTimestampNs = 0L;
        previewIntervalCount = 0L;
        previewIntervalTotalNs = 0L;
        previewIntervalSquaredTotalNs = 0d;
        previewIntervalMinimumNs = 0L;
        previewIntervalMaximumNs = 0L;
        previewGapsOver50Ms = 0L;
        previewGapsOver100Ms = 0L;
        previewTimestampFrames = 0L;
        previewTimestampFirstNs = 0L;
        previewTimestampLastNs = 0L;
        previewTimestampNonMonotonic = 0L;
    }

    private void applyZoom(@NonNull CaptureRequest.Builder builder) {
        // Zoom is applied only after dual-active ended, see applyZoomRequest().
        float ratio = dualActiveMode ? 1f : clamp(zoomRatio, minimumZoomRatio(), maximumZoomRatio);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Range<Float> range = characteristics == null
                    ? null
                    : characteristics.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE);
            if (range != null) {
                builder.set(CaptureRequest.CONTROL_ZOOM_RATIO, clamp(ratio, range.getLower(), range.getUpper()));
                return;
            }
        }
        Rect activeArray = characteristics == null
                ? null
                : characteristics.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE);
        if (activeArray == null) return;
        int cropWidth = Math.max(1, Math.round(activeArray.width() / ratio));
        int cropHeight = Math.max(1, Math.round(activeArray.height() / ratio));
        int left = activeArray.centerX() - cropWidth / 2;
        int top = activeArray.centerY() - cropHeight / 2;
        zoomCropRect.set(left, top, left + cropWidth, top + cropHeight);
        builder.set(CaptureRequest.SCALER_CROP_REGION, zoomCropRect);
    }

    /** The lens that gives the picture without zoom, for each camera. */
    private final java.util.HashMap<String, String> usualLens = new java.util.HashMap<>();
    /** The driver shifts the exposure only for the usual lens, so with the others the picture itself is made lighter or darker. */
    private volatile boolean otherLens;
    private int otherLensFrames;

    private void checkLens(@NonNull TotalCaptureResult result) {
        boolean other = false;
        if (cameraId != null) {
            final float ratio = clamp(zoomRatio, minimumZoomRatio(), maximumZoomRatio);
            final String lens = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
                    ? result.get(CaptureResult.LOGICAL_MULTI_CAMERA_ACTIVE_PHYSICAL_ID)
                    : null;
            if (lens != null && ratio >= 1f && ratio <= 1.4f && !otherLens) usualLens.put(cameraId, lens);
            final String usual = usualLens.get(cameraId);
            other = lens != null && usual != null
                    ? !lens.equals(usual)
                    : ratio < 0.99f || ratio >= 2.9f;
        }
        if (other == otherLens) {
            otherLensFrames = 0;
        } else if (++otherLensFrames >= 3) {
            otherLensFrames = 0;
            otherLens = other;
            diagnostics.log("lens: other=" + other + ", zoom=" + zoomRatio);
        }
        final RoundVideoGlProcessor processor = glProcessor;
        if (processor != null) processor.setGain(lightGain());
        if (exposureCompensation() != appliedExposure) applyRepeatingRequest();
    }

    private float lightGain() {
        if (!otherLens || exposure == 0f) return 1f;
        final float stops = exposureStops();
        return (float) Math.pow(2, exposure * Math.min(stops > 0f ? stops : 2f, 3f));
    }

    /** LuxGram: in the steps of this camera. */
    private int exposureCompensation() {
        if (otherLens) return 0;
        final Range<Integer> range = characteristics == null
                ? null
                : characteristics.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_RANGE);
        if (range == null) return 0;
        return Math.round(exposure < 0f ? -exposure * Math.min(0, range.getLower()) : exposure * Math.max(0, range.getUpper()));
    }

    private float exposureStops() {
        final Range<Integer> range = characteristics == null
                ? null
                : characteristics.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_RANGE);
        final android.util.Rational step = characteristics == null
                ? null
                : characteristics.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_STEP);
        if (range == null || step == null) return 0f;
        final float stops = Math.min(-range.getLower(), range.getUpper()) * step.floatValue();
        return Float.isNaN(stops) || stops < 0f ? 0f : stops;
    }

    /** The camera still measures the light itself, only the result is shifted. */
    private void applyExposure(@NonNull CaptureRequest.Builder builder) {
        appliedExposure = exposureCompensation();
        builder.set(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, appliedExposure);
    }

    private void applyTorch(@NonNull CaptureRequest.Builder builder) {
        boolean enabled = torchEnabled && isTorchAvailable();
        int[] aeModes = characteristics == null
                ? null
                : characteristics.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_MODES);
        if (contains(aeModes, CaptureRequest.CONTROL_AE_MODE_ON)) {
            builder.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON);
        }
        builder.set(
                CaptureRequest.FLASH_MODE,
                enabled
                        ? CaptureRequest.FLASH_MODE_TORCH
                        : CaptureRequest.FLASH_MODE_OFF
        );
        if (torchVerificationPending) {
            diagnostics.log("torch request configured: requested=" + torchEnabled
                    + ", applied=" + enabled
                    + ", aeMode=" + builder.get(CaptureRequest.CONTROL_AE_MODE)
                    + ", flashMode=" + builder.get(CaptureRequest.FLASH_MODE)
                    + ", cameraId=" + cameraId);
        }
    }

    private void selectCameraAndSizes(@NonNull RoundVideoSession.CameraFacing facing)
            throws CameraAccessException {
        CameraSelection cached = selectionForFacing(facing);
        if (cached != null) {
            applySelection(cached);
            diagnostics.log("camera outputs restored from cache: id=" + cached.id
                    + ", facing=" + facing
                    + ", recording=" + cached.recordingSize
                    + ", fps=" + cached.frameRate.getValue());
            return;
        }
        resolveSessionFrameRatePolicy();
        int requiredFacing = facing == RoundVideoSession.CameraFacing.FRONT
                ? CameraCharacteristics.LENS_FACING_FRONT
                : CameraCharacteristics.LENS_FACING_BACK;
        CameraCandidate fallbackCandidate = null;
        CameraCandidate selectedCandidate = null;
        for (String id : cameraManager.getCameraIdList()) {
            CameraCharacteristics candidate = cameraManager.getCameraCharacteristics(id);
            Integer candidateFacing = candidate.get(CameraCharacteristics.LENS_FACING);
            if (candidateFacing == null || candidateFacing != requiredFacing) continue;
            StreamConfigurationMap candidateMap = candidate.get(
                    CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP
            );
            if (candidateMap == null) {
                diagnostics.log("camera candidate rejected: id=" + id + ", reason=no stream map");
                continue;
            }
            Size[] candidateSizes = candidateMap.getOutputSizes(SurfaceTexture.class);
            if (candidateSizes == null || candidateSizes.length == 0) {
                diagnostics.log("camera candidate rejected: id=" + id
                        + ", reason=no SurfaceTexture outputs");
                continue;
            }
            try {
                OutputPair regularPair = chooseOutputPair(
                        candidateSizes,
                        sensorAspectRatio(candidate),
                        outputResolution,
                        requestedCameraResolution,
                        twoCameras
                );
                FrameRatePlan frameRatePlan = resolveFrameRate(
                        id,
                        candidate,
                        candidateMap,
                        candidateSizes,
                        regularPair
                );
                CameraCandidate cameraCandidate = new CameraCandidate(
                        id,
                        candidate,
                        candidateSizes,
                        regularPair,
                        frameRatePlan
                );
                diagnostics.log("camera candidate accepted: id=" + id
                        + ", facing=" + facing
                        + ", flashAvailable=" + hasFlashUnit(candidate)
                        + ", fps=" + frameRatePlan.frameRate.getValue()
                        + ", recording=" + frameRatePlan.outputPair.recording
                        + ", crop=" + frameRatePlan.outputPair.cropSize);
                if (fallbackCandidate == null
                        || isPreferredCameraCandidate(
                                cameraCandidate,
                                fallbackCandidate,
                                facing
                        )) {
                    fallbackCandidate = cameraCandidate;
                }
                if (requestedFrameRate == RoundVideoSession.FrameRate.FPS_30
                        || frameRatePlan.frameRate == requestedFrameRate) {
                    if (selectedCandidate == null
                            || isPreferredCameraCandidate(
                                    cameraCandidate,
                                    selectedCandidate,
                                    facing
                            )) {
                        selectedCandidate = cameraCandidate;
                    }
                }
            } catch (RuntimeException e) {
                diagnostics.log("camera candidate rejected: id=" + id
                        + ", reason=" + e);
            }
        }
        if (selectedCandidate == null) selectedCandidate = fallbackCandidate;
        if (selectedCandidate == null) {
            throw new IllegalStateException("Requested camera is not available");
        }
        String selectedId = selectedCandidate.id;
        CameraCharacteristics selectedCharacteristics = selectedCandidate.characteristics;
        Size[] sizes = selectedCandidate.sizes;
        OutputPair regularPair = selectedCandidate.regularPair;
        FrameRatePlan frameRatePlan = selectedCandidate.frameRatePlan;
        OutputPair pair = frameRatePlan.outputPair;
        cameraId = selectedId;
        selectedFacing = facing;
        characteristics = selectedCharacteristics;
        activeFrameRate = frameRatePlan.frameRate;
        activeFpsRange = frameRatePlan.fpsRange;
        frameRateFallbackAttempted = false;
        regularFallbackPair = regularPair;
        resetCaptureFpsMeasurement();
        recordingSize = pair.recording;
        sourceCropSize = pair.cropSize;
        activeCameraResolution = pair.cameraResolution;
        maximumZoomRatio = readMaximumZoomRatio(selectedCharacteristics);
        long recordingMinFrameDurationNs = getMinimumFrameDurationNs(
                selectedCharacteristics,
                recordingSize
        );
        diagnostics.log("camera outputs selected: output=" + outputSize + "x" + outputSize
                + ", displayRotation=" + displayRotationDegrees()
                + ", cameraMode=" + activeCameraResolution
                + (activeCameraResolution != requestedCameraResolution
                ? " (fallback from " + requestedCameraResolution + ")" : "")
                + ", crop=" + sourceCropSize
                + ", recording=" + recordingSize
                + ", sensorAspect=" + sensorAspectRatio(selectedCharacteristics)
                + ", recordingMinFrameDurationNs=" + recordingMinFrameDurationNs
                + ", fps=" + activeFrameRate.getValue()
                + ", fpsRange=" + activeFpsRange
                + ", timestampSource="
                + (isCameraTimestampRealtime() ? "REALTIME" : "UNKNOWN")
                + (activeFrameRate != requestedFrameRate
                ? " (fallback from " + requestedFrameRate.getValue() + ")" : ""));
        logCameraConfigurationOnce(facing, selectedId, selectedCharacteristics, sizes);
        cacheSelection(captureSelection());
    }

    @Nullable
    private CameraSelection selectionForFacing(@NonNull RoundVideoSession.CameraFacing facing) {
        return facing == RoundVideoSession.CameraFacing.FRONT
                ? frontSelection
                : backSelection;
    }

    private void cacheSelection(@NonNull CameraSelection selection) {
        if (selection.facing == RoundVideoSession.CameraFacing.FRONT) {
            frontSelection = selection;
        } else {
            backSelection = selection;
        }
    }

    @NonNull
    private CameraSelection captureSelection() {
        return new CameraSelection(
                cameraId,
                selectedFacing,
                characteristics,
                recordingSize,
                sourceCropSize,
                activeCameraResolution,
                activeFrameRate,
                activeFpsRange,
                regularFallbackPair,
                maximumZoomRatio
        );
    }

    private void applySelection(@NonNull CameraSelection selection) {
        cameraId = selection.id;
        selectedFacing = selection.facing;
        characteristics = selection.characteristics;
        recordingSize = selection.recordingSize;
        sourceCropSize = selection.sourceCropSize;
        activeCameraResolution = selection.cameraResolution;
        activeFrameRate = selection.frameRate;
        activeFpsRange = selection.fpsRange;
        regularFallbackPair = selection.regularFallbackPair;
        maximumZoomRatio = selection.maximumZoomRatio;
        frameRateFallbackAttempted = false;
        resetCaptureFpsMeasurement();
    }

    private void prepareDualActiveSupport() {
        if (!twoCameras) dualDisabled = true;
        if (dualDisabled) {
            return;
        }
        if (dualPairSupported) {
            dualActiveMode = true;
            return;
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            dualDisabled = true;
            diagnostics.log("camera dual-active capability: supported=false, reason=API<30");
            return;
        }
        if (isSamsungExynos()) {
            dualDisabled = true;
            diagnostics.log("camera dual-active capability: supported=false, reason=Samsung Exynos");
            return;
        }
        CameraSelection initial = captureSelection();
        RoundVideoSession.CameraFacing otherFacing = initial.facing
                == RoundVideoSession.CameraFacing.FRONT
                ? RoundVideoSession.CameraFacing.BACK
                : RoundVideoSession.CameraFacing.FRONT;
        try {
            selectCameraAndSizes(otherFacing);
            CameraSelection other = captureSelection();
            dualPairSupported = isConcurrentPair(initial.id, other.id);
            if (dualPairSupported && !isDualConfigurationCompatible(initial, other)) {
                dualPairSupported = false;
                diagnostics.log("camera dual-active capability rejected: incompatible frame rate, "
                        + "first=" + initial.recordingSize + "/" + initial.sourceCropSize
                        + ", second=" + other.recordingSize + "/" + other.sourceCropSize
                        + ", firstFps=" + initial.frameRate.getValue()
                        + ", secondFps=" + other.frameRate.getValue());
            }
            if (!dualPairSupported) {
                dualDisabled = true;
                dualFailed("sizes " + initial.recordingSize + " and " + other.recordingSize);
            }
            dualActiveMode = dualPairSupported;
            diagnostics.log("camera dual-active capability: supported="
                    + dualPairSupported
                    + ", pair=" + initial.id + "+" + other.id
                    + (dualPairSupported ? "" : ", reason=pair not advertised"));
        } catch (Exception e) {
            dualDisabled = true;
            diagnostics.log("camera dual-active capability unavailable: " + e);
        } finally {
            applySelection(initial);
        }
    }

    /**
     * The Exynos ISP driver (fimc_is) panics the kernel when a logical rear camera switches
     * physical sensors after the concurrent front camera was closed (bug 68614).
     */
    private static boolean isSamsungExynos() {
        if (!"samsung".equalsIgnoreCase(Build.MANUFACTURER)) return false;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            return "Samsung".equalsIgnoreCase(Build.SOC_MANUFACTURER);
        }
        String hardware = Build.HARDWARE == null ? "" : Build.HARDWARE.toLowerCase(Locale.US);
        return hardware.contains("exynos") || hardware.startsWith("s5e")
                || hardware.startsWith("universal");
    }

    /**
     * Concurrent streaming is only guaranteed at regular frame rates: the Pixel 11 HAL fails
     * both devices with CAMERA_DEVICE or hangs the camera service when the pair streams at
     * 60 fps (bug 68725).
     */
    private static boolean isDualConfigurationCompatible(
            @NonNull CameraSelection first,
            @NonNull CameraSelection second
    ) {
        // LuxGram: two cameras at once are only guaranteed small streams, quality goes first.
        if (shortSide(first.recordingSize) > MAXIMUM_SOURCE_SHORT_SIDE
                || shortSide(second.recordingSize) > MAXIMUM_SOURCE_SHORT_SIDE) {
            return false;
        }
        return first.frameRate != RoundVideoSession.FrameRate.FPS_60 && first.frameRate == second.frameRate;
    }

    private boolean isConcurrentPair(@NonNull String first, @NonNull String second)
            throws CameraAccessException {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false;
        Set<Set<String>> concurrentSets = cameraManager.getConcurrentCameraIds();
        for (Set<String> ids : concurrentSets) {
            if (ids.contains(first) && ids.contains(second)) return true;
        }
        return false;
    }

    private void resolveSessionFrameRatePolicy() throws CameraAccessException {
        if (frameRatePolicyResolved) return;
        frameRatePolicyResolved = true;
        if (requestedFrameRate != RoundVideoSession.FrameRate.FPS_60) return;
        boolean front = supports60FpsForFacing(RoundVideoSession.CameraFacing.FRONT);
        boolean back = supports60FpsForFacing(RoundVideoSession.CameraFacing.BACK);
        // LuxGram: 4K at 60 is so rare that one camera is enough, the other one goes on at 30.
        force30Fps = outputResolution == RoundVideoSession.OutputResolution.P2160 ? !front && !back : !front || !back;
        diagnostics.log("60 fps session capability: front=" + front
                + ", back=" + back
                + ", selected=" + (force30Fps ? 30 : 60));
    }

    private boolean supports60FpsForFacing(@NonNull RoundVideoSession.CameraFacing facing)
            throws CameraAccessException {
        int requiredFacing = facing == RoundVideoSession.CameraFacing.FRONT
                ? CameraCharacteristics.LENS_FACING_FRONT
                : CameraCharacteristics.LENS_FACING_BACK;
        for (String id : cameraManager.getCameraIdList()) {
            CameraCharacteristics candidate = cameraManager.getCameraCharacteristics(id);
            Integer candidateFacing = candidate.get(CameraCharacteristics.LENS_FACING);
            if (candidateFacing == null || candidateFacing != requiredFacing) continue;
            StreamConfigurationMap map = candidate.get(
                    CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP
            );
            if (map == null) continue;
            Size[] sizes = map.getOutputSizes(SurfaceTexture.class);
            if (sizes == null || sizes.length == 0) continue;
            try {
                OutputPair regularPair = chooseOutputPair(
                        sizes,
                        sensorAspectRatio(candidate),
                        outputResolution,
                        requestedCameraResolution,
                        twoCameras
                );
                if (resolveFrameRate(id, candidate, map, sizes, regularPair).frameRate
                        == RoundVideoSession.FrameRate.FPS_60) {
                    return true;
                }
            } catch (RuntimeException ignore) {
            }
        }
        return false;
    }

    /** LuxGram: older phones only crop the picture, so there is nothing below 1. */
    private float minimumZoomRatio() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || characteristics == null) return 1f;
        final Range<Float> range = characteristics.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE);
        return range == null ? 1f : clamp(range.getLower(), 0.1f, 1f);
    }

    private static boolean hasSeveralLenses(@NonNull CameraCharacteristics cameraCharacteristics) {
        final int[] capabilities = cameraCharacteristics.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES);
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || capabilities == null) return false;
        for (int capability : capabilities) {
            if (capability == CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_LOGICAL_MULTI_CAMERA) return true;
        }
        return false;
    }

    private float readMaximumZoomRatio(@NonNull CameraCharacteristics cameraCharacteristics) {
        float maximum = 1f;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Range<Float> range = cameraCharacteristics.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE);
            if (range != null) maximum = range.getUpper();
        } else {
            Float value = cameraCharacteristics.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM);
            if (value != null) maximum = value;
        }
        return clamp(maximum, 1f, hasSeveralLenses(cameraCharacteristics) ? MAXIMUM_LENS_ZOOM_RATIO : MAXIMUM_UI_ZOOM_RATIO);
    }

    private boolean isTorchAvailable() {
        return activeFacing == RoundVideoSession.CameraFacing.BACK
                && characteristics != null
                && hasFlashUnit(characteristics);
    }

    private boolean isCameraTimestampRealtime() {
        return isCameraTimestampRealtime(characteristics);
    }

    private static boolean isCameraTimestampRealtime(
            @Nullable CameraCharacteristics cameraCharacteristics
    ) {
        if (cameraCharacteristics == null) return false;
        Integer source = cameraCharacteristics.get(
                CameraCharacteristics.SENSOR_INFO_TIMESTAMP_SOURCE
        );
        return source != null
                && source == CameraCharacteristics.SENSOR_INFO_TIMESTAMP_SOURCE_REALTIME;
    }

    private static boolean isPreferredCameraCandidate(
            @NonNull CameraCandidate candidate,
            @NonNull CameraCandidate current,
            @NonNull RoundVideoSession.CameraFacing facing
    ) {
        return facing == RoundVideoSession.CameraFacing.BACK
                && hasFlashUnit(candidate.characteristics)
                && !hasFlashUnit(current.characteristics);
    }

    private static boolean hasFlashUnit(@NonNull CameraCharacteristics characteristics) {
        return Boolean.TRUE.equals(
                characteristics.get(CameraCharacteristics.FLASH_INFO_AVAILABLE)
        );
    }

    private void setContinuousVideoAf(@NonNull CaptureRequest.Builder builder) {
        setContinuousVideoAf(builder, characteristics);
    }

    private static void setContinuousVideoAf(
            @NonNull CaptureRequest.Builder builder,
            @Nullable CameraCharacteristics cameraCharacteristics
    ) {
        int[] modes = cameraCharacteristics == null
                ? null
                : cameraCharacteristics.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES);
        if (contains(modes, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO)) {
            builder.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO);
        }
    }

    @NonNull
    private FrameRatePlan resolveFrameRate(
            @NonNull String id,
            @NonNull CameraCharacteristics cameraCharacteristics,
            @NonNull StreamConfigurationMap map,
            @NonNull Size[] sizes,
            @NonNull OutputPair regularPair
    ) {
        Range<Integer>[] ranges = cameraCharacteristics.get(
                CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES
        );
        if (requestedFrameRate == RoundVideoSession.FrameRate.FPS_30 || force30Fps) {
            Range<Integer> range = findBestFpsRange(ranges, 30);
            diagnostics.log("fps selection: id=" + id
                    + ", requested=" + requestedFrameRate.getValue()
                    + ", mode=REGULAR, range=" + range
                    + (force30Fps ? ", reason=session-wide fallback" : ""));
            return new FrameRatePlan(
                    RoundVideoSession.FrameRate.FPS_30,
                    range,
                    regularPair
            );
        }
        final int targetFps = requestedFrameRate.getValue();
        Range<Integer> normalRange = findBestFpsRange(ranges, targetFps);
        if (normalRange != null) {
            Size[] fastSizes = filterSizesForFrameRate(map, sizes, targetFps);
            try {
                OutputPair pair = chooseOutputPair(
                        fastSizes,
                        sensorAspectRatio(cameraCharacteristics),
                        outputResolution,
                        requestedCameraResolution,
                        twoCameras
                );
                if (outputSize > 480 && shortSide(pair.recording) < outputSize
                        && shortSide(regularPair.recording) > shortSide(pair.recording)) {
                    // LuxGram: real 4K at 30 fps instead of a stretched picture at 60 fps.
                    throw new IllegalStateException("60 fps streams are smaller than the output");
                }
                diagnostics.log("fps selection: id=" + id
                        + ", requested=" + targetFps
                        + ", mode=REGULAR, range=" + normalRange
                        + ", compatibleSizes=" + Arrays.toString(fastSizes));
                return new FrameRatePlan(
                        RoundVideoSession.FrameRate.FPS_60,
                        normalRange,
                        pair
                );
            } catch (RuntimeException e) {
                diagnostics.log("fps selection: id=" + id
                        + ", regular " + targetFps + " fps rejected: no compatible output pair"
                        + ", compatibleSizes=" + Arrays.toString(fastSizes));
            }
        } else {
            diagnostics.log("fps selection: id=" + id
                    + ", regular " + targetFps + " fps rejected: advertisedRanges="
                    + Arrays.toString(ranges));
        }

        final FrameRatePlan hidden = hidden60(id, cameraCharacteristics, sizes, ranges);
        if (hidden != null) {
            diagnostics.log("fps selection: id=" + id + ", 4K 60 without a promise, state=" + hiddenState(id));
            return hidden;
        }

        Range<Integer> fallbackRange = findBestFpsRange(ranges, 30);
        diagnostics.log("fps selection: id=" + id
                + ", requested=" + targetFps
                + ", fallback=30, range=" + fallbackRange);
        return new FrameRatePlan(
                RoundVideoSession.FrameRate.FPS_30,
                fallbackRange,
                regularPair
        );
    }

    private static boolean supportsFrameDuration(
            @NonNull StreamConfigurationMap map,
            @NonNull Size size,
            int targetFps
    ) {
        long minimumDurationNs = map.getOutputMinFrameDuration(SurfaceTexture.class, size);
        return minimumDurationNs <= 0L || minimumDurationNs <= 1_000_000_000L / targetFps;
    }

    private static long getMinimumFrameDurationNs(
            @NonNull CameraCharacteristics cameraCharacteristics,
            @NonNull Size size
    ) {
        StreamConfigurationMap map = cameraCharacteristics.get(
                CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP
        );
        if (map == null) return -1L;
        try {
            return map.getOutputMinFrameDuration(SurfaceTexture.class, size);
        } catch (RuntimeException e) {
            return -1L;
        }
    }

    private void fallbackTo30Fps(
            @NonNull String reason,
            @Nullable Exception error
    ) {
        if (recorder != null && recorder.isStarted()) {
            reportError(new IllegalStateException(
                    "Unable to apply 30 fps fallback after recording started: " + reason,
                    error
            ));
            return;
        }
        if (refuseHidden()) {
            diagnostics.log("4K 60: once more without the stabilization of the driver, reason=" + reason);
            closeCaptureSession();
            if (glProcessor != null) glProcessor.setStabilizerGeometry(false, stabilizerGeometry(captureSelection()));
            final Handler handler = cameraHandler;
            if (active && handler != null) handler.post(this::createCaptureSession);
            return;
        }
        if (frameRateFallbackAttempted) {
            reportError(error != null
                    ? error
                    : new IllegalStateException("30 fps fallback session failed"));
            return;
        }
        frameRateFallbackAttempted = true;
        firstFrameReceived = false; // the pipeline is made anew and will tell about its own
        force30Fps = true;
        closeCaptureSession();
        OutputPair pair = regularFallbackPair;
        if (pair == null) {
            reportError(new IllegalStateException("Regular camera fallback is unavailable", error));
            return;
        }
        activeFrameRate = RoundVideoSession.FrameRate.FPS_30;
        Range<Integer>[] ranges = characteristics == null
                ? null
                : characteristics.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES);
        activeFpsRange = findBestFpsRange(ranges, 30);
        recordingSize = pair.recording;
        sourceCropSize = pair.cropSize;
        activeCameraResolution = pair.cameraResolution;
        frontSelection = null;
        backSelection = null;
        disableDualActive("frame-rate fallback changed stream configuration", error);
        if (glProcessor != null) {
            glProcessor.stop();
            glProcessor = null;
        }
        if (recorder != null) {
            recorder.stop();
            recorder = null;
        }
        recordingSurface = null;
        try {
            createRecordingPipeline();
        } catch (Exception pipelineError) {
            reportError(pipelineError);
            return;
        }
        resetCaptureFpsMeasurement();
        diagnostics.log("60 fps fallback: reason=" + reason
                + (error == null ? "" : ", error=" + error)
                + ", recording=" + recordingSize
                + ", crop=" + sourceCropSize
                + ", fpsRange=" + activeFpsRange);
        Handler handler = cameraHandler;
        if (active && handler != null) handler.post(this::createCaptureSession);
    }

    /**
     * Picks the AE target range for the requested frame rate. A range topping out at the target
     * that may drop to half of it is preferred, so auto exposure lengthens the exposure in low
     * light instead of underexposing at a locked rate, without dropping to a choppy rate like
     * 8 fps of [8,30]. Weak front sensors often advertise only [10,30]-like ranges besides a
     * locked [30,30], so at 30 fps a range dropping lower is accepted next, the one with the
     * highest lower bound. The narrowest range containing the target is only the fallback.
     */
    @Nullable
    private static Range<Integer> findBestFpsRange(
            @Nullable Range<Integer>[] ranges,
            int targetFps
    ) {
        if (ranges == null) return null;
        int minimumFps = targetFps / 2;
        Range<Integer> variable = null;
        Range<Integer> lowVariable = null;
        Range<Integer> narrowest = null;
        for (Range<Integer> range : ranges) {
            if (!range.contains(targetFps)) continue;
            if (range.getUpper() == targetFps
                    && range.getLower() >= minimumFps
                    && (variable == null || range.getLower() < variable.getLower())) {
                variable = range;
            }
            if (targetFps <= 30
                    && range.getUpper() == targetFps
                    && range.getLower() < minimumFps
                    && (lowVariable == null || range.getLower() > lowVariable.getLower())) {
                lowVariable = range;
            }
            if (narrowest == null
                    || range.getLower() > narrowest.getLower()
                    || range.getLower().equals(narrowest.getLower())
                    && range.getUpper() < narrowest.getUpper()) {
                narrowest = range;
            }
        }
        if (variable != null) return variable;
        return lowVariable != null ? lowVariable : narrowest;
    }

    @NonNull
    private static Size[] filterSizesForFrameRate(
            @NonNull StreamConfigurationMap map,
            @NonNull Size[] sizes,
            int targetFps
    ) {
        ArrayList<Size> result = new ArrayList<>(sizes.length);
        for (Size size : sizes) {
            if (supportsFrameDuration(map, size, targetFps)) result.add(size);
        }
        return result.toArray(new Size[0]);
    }

    private void resetCaptureFpsMeasurement() {
        captureFpsFirstTimestampNs = 0L;
        captureFpsLastTimestampNs = 0L;
        captureFrames = 0L;
        captureLastCallbackNs = 0L;
        captureSensorIntervalCount = 0L;
        captureSensorIntervalTotalNs = 0L;
        captureSensorIntervalSquaredTotalNs = 0d;
        captureSensorIntervalMinimumNs = 0L;
        captureSensorIntervalMaximumNs = 0L;
        captureSensorGapsOver50Ms = 0L;
        captureSensorGapsOver100Ms = 0L;
        captureCallbackIntervalCount = 0L;
        captureCallbackIntervalTotalNs = 0L;
        captureCallbackIntervalMaximumNs = 0L;
    }

    private static float averageMs(long totalNs, long count) {
        return count == 0L ? 0f : totalNs / (float) count / 1_000_000f;
    }

    private static float nanosToMs(long valueNs) {
        return valueNs / 1_000_000f;
    }

    private static float standardDeviationMs(long totalNs, double squaredTotalNs, long count) {
        if (count == 0L) return 0f;
        double averageNs = totalNs / (double) count;
        double varianceNs = Math.max(0d, squaredTotalNs / count - averageNs * averageNs);
        return (float) (Math.sqrt(varianceNs) / 1_000_000d);
    }

    private void updatePreviewTransform() {
        if (!previewTransformEnabled) return;
        // The GL processor renders the preview already cropped and oriented.
        previewView.setTransform(new Matrix());
        int rotation = displayRotationDegrees();
        if (rotation != appliedDisplayRotation) postToCameraThread(this::applyDisplayRotation);
    }

    /** Rotation of the display from the device's natural orientation, in degrees. */
    private int displayRotationDegrees() {
        Display display = previewView.getDisplay();
        if (display == null) return 0;
        switch (display.getRotation()) {
            case Surface.ROTATION_90:
                return 90;
            case Surface.ROTATION_180:
                return 180;
            case Surface.ROTATION_270:
                return 270;
            default:
                return 0;
        }
    }

    private void applyDisplayRotation() {
        int rotation = displayRotationDegrees();
        if (rotation == appliedDisplayRotation || glProcessor == null) return;
        appliedDisplayRotation = rotation;
        glProcessor.setDisplayRotation(rotation);
        diagnostics.log("display rotation applied: degrees=" + rotation);
    }

    private void closeCameraAndSurfaces() {
        cancelCommonStartWait();
        Handler handler = cameraHandler;
        if (handler != null) handler.removeCallbacks(firstFrameTimeoutRunnable);
        stopHiddenTest(true);
        keepFocus();
        switchingCamera = false;
        afterClose = AfterClose.NONE;
        // Opens still in flight are superseded: their devices are closed when they arrive.
        mainOpenRequest = null;
        warmOpenRequest = null;
        previewTransformEnabled = false;
        notifySwitchCompletion = false;
        awaitingSwitchPreviewFrame = false;
        repeatingBuilder = null;
        torchVerificationPending = false;
        pendingWarmSwitchFacing = null;
        closeCaptureSession();
        closeWarmCaptureSession();
        cameraDevice = null;
        warmCameraDevice = null;
        warmCameraSelection = null;
        if (!ownedDevices.isEmpty()) {
            cameraCloseRequestedNs = SystemClock.elapsedRealtimeNanos();
            diagnostics.log("closing camera devices: count=" + ownedDevices.size());
            for (CameraDevice device : new ArrayList<>(ownedDevices)) {
                closeDevice(device, AfterClose.NONE);
            }
        }
        if (glProcessor != null) {
            glProcessor.stop();
            glProcessor = null;
        }
        if (previewSurface != null) {
            previewSurface.release();
            previewSurface = null;
        }
        recordingSurface = null;
        secondaryRecordingSurface = null;
        dualActiveMode = false;
        activeDualSessionConfigured = false;
        warmDualSessionConfigured = false;
        activeInputSecondary = false;
    }

    private void closeCaptureSession() {
        if (captureSession != null) {
            captureSession.close();
            captureSession = null;
        }
        repeatingBuilder = null;
    }

    /*
     * LuxGram: both cameras work from the start, a switch only chooses whose picture is taken. It is a choice in the
     * settings: the phone promises it only for 30 frames and streams up to 1440p, and it gets warmer.
     */
    private static final int MAXIMUM_DUAL_FAILURES = 2;
    /** Recordings in which the phone gave the second camera up, since the app was started. */
    private static volatile int dualFailures;
    private static volatile Boolean concurrentPair;
    private boolean rateWritten;

    /** The switch was touched in the settings: the phone is asked again. */
    public static void forgetTwoCameraFailures() {
        dualFailures = 0;
    }

    /** What the camera really gives, measured over three seconds. */
    private void writeRate(float measured) {
        if (!rateWritten) {
            rateWritten = true;
            RoundVideoFitter.writeLog(String.format(Locale.US, "camera gives %.1f frames of %d, %s", measured,
                    activeFrameRate == null ? 0 : activeFrameRate.getValue(), dualActiveMode ? "two cameras" : "one camera"));
        }
    }

    private void checkTwoCameraRate(float measured) {
        // The range is locked at 60, so darkness is not the reason for fewer frames.
        if (dualActiveMode && !switchingCamera && activeFrameRate == RoundVideoSession.FrameRate.FPS_60
                && activeFpsRange != null && activeFpsRange.getLower() >= 60 && measured < 50f) {
            fallbackFromDualMode("only " + Math.round(measured) + " frames of 60", null, true);
        }
    }
    private final boolean twoCameras;

    static boolean hasConcurrentPair(@NonNull Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || isSamsungExynos()) return false;
        Boolean known = concurrentPair;
        if (known != null) return known;
        try {
            final CameraManager manager = (CameraManager) context.getSystemService(Context.CAMERA_SERVICE);
            boolean found = false;
            for (Set<String> ids : manager.getConcurrentCameraIds()) {
                boolean front = false, back = false;
                for (String id : ids) {
                    final Integer facing = manager.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING);
                    front |= facing != null && facing == CameraCharacteristics.LENS_FACING_FRONT;
                    back |= facing != null && facing == CameraCharacteristics.LENS_FACING_BACK;
                }
                found |= front && back;
            }
            concurrentPair = found;
            return found;
        } catch (Exception e) {
            return false;
        }
    }

    boolean isSwitchInstant() {
        return dualActiveMode && activeDualSessionConfigured && warmDualSessionConfigured;
    }

    /** The recording goes on with one camera. The reason is kept in the journal on the phone. */
    private void dualFailed(@NonNull String reason) {
        dualFailures++;
        RoundVideoFitter.writeLog("two cameras gave up: " + reason);
    }

    private void closeWarmCaptureSession() {
        if (warmCaptureSession != null) {
            warmCaptureSession.close();
            warmCaptureSession = null;
        }
        warmRepeatingBuilder = null;
        warmDualSessionConfigured = false;
    }

    private void reportError(@NonNull Exception error) {
        diagnostics.error("camera error", error);
        callback.onError(error);
    }

    /**
     * Losing the camera after recording started, for example on eviction when the host goes to
     * the background, ends only the active segment so the recorded part can still be previewed.
     */
    private void reportCameraLoss(@NonNull Exception error) {
        if (recorder == null || !recorder.isStarted()) {
            reportError(error);
            return;
        }
        diagnostics.error("camera lost while recording", error);
        callback.onSegmentInterrupted(error);
    }

    private void logCameraConfigurationOnce(
            @NonNull RoundVideoSession.CameraFacing facing,
            @NonNull String id,
            @NonNull CameraCharacteristics cameraCharacteristics,
            @NonNull Size[] sizes
    ) {
        if (facing == RoundVideoSession.CameraFacing.FRONT) {
            if (frontConfigurationLogged) return;
            frontConfigurationLogged = true;
        } else {
            if (backConfigurationLogged) return;
            backConfigurationLogged = true;
        }
        Integer hardwareLevel = cameraCharacteristics.get(
                CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL
        );
        Integer sensorOrientation = cameraCharacteristics.get(
                CameraCharacteristics.SENSOR_ORIENTATION
        );
        Range<Integer>[] fpsRanges = cameraCharacteristics.get(
                CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES
        );
        int[] aeModes = cameraCharacteristics.get(
                CameraCharacteristics.CONTROL_AE_AVAILABLE_MODES
        );
        Boolean flashAvailable = cameraCharacteristics.get(
                CameraCharacteristics.FLASH_INFO_AVAILABLE
        );
        Rect activeArray = cameraCharacteristics.get(
                CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE
        );
        diagnostics.log("camera capabilities: id=" + id
                + ", facing=" + facing
                + ", hardwareLevel=" + hardwareLevelName(hardwareLevel)
                + ", sensorOrientation=" + sensorOrientation
                + ", activeArray=" + activeArray
                + ", flashAvailable=" + flashAvailable
                + ", aeModes=" + Arrays.toString(aeModes)
                + ", fpsRanges=" + Arrays.toString(fpsRanges)
                + ", outputSizes=" + Arrays.toString(sizes));
    }

    @NonNull
    private static String hardwareLevelName(@Nullable Integer level) {
        if (level == null) return "unknown";
        if (level == CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LEGACY) return "LEGACY";
        if (level == CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LIMITED) return "LIMITED";
        if (level == CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_FULL) return "FULL";
        if (level == CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_3) return "LEVEL_3";
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
                && level == CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_EXTERNAL) {
            return "EXTERNAL";
        }
        return String.valueOf(level);
    }

    @NonNull
    private static String cameraErrorName(int error) {
        switch (error) {
            case CameraDevice.StateCallback.ERROR_CAMERA_IN_USE:
                return "CAMERA_IN_USE";
            case CameraDevice.StateCallback.ERROR_MAX_CAMERAS_IN_USE:
                return "MAX_CAMERAS_IN_USE";
            case CameraDevice.StateCallback.ERROR_CAMERA_DISABLED:
                return "CAMERA_DISABLED";
            case CameraDevice.StateCallback.ERROR_CAMERA_DEVICE:
                return "CAMERA_DEVICE";
            case CameraDevice.StateCallback.ERROR_CAMERA_SERVICE:
                return "CAMERA_SERVICE";
            default:
                return "UNKNOWN";
        }
    }

    private static long elapsedMs(long startedNs) {
        return startedNs == 0
                ? -1
                : (SystemClock.elapsedRealtimeNanos() - startedNs) / 1_000_000L;
    }

    /**
     * Picks the single camera stream the GL processor crops the square from. Within a tier every
     * size whose short side fits the crop is a candidate; the one whose centre square keeps the
     * widest field of view wins. A stream wider than the sensor (16:9 off a 4:3 sensor) loses
     * rows top and bottom, and a short side above the crop loses the oversize, so a 4:3 or square
     * stream whose short side equals the crop keeps the whole sensor height, like the old
     * recorder did. Ties go to the smaller stream.
     */
    @NonNull
    private static OutputPair chooseOutputPair(
            @NonNull Size[] sizes,
            float sensorAspectRatio,
            @NonNull RoundVideoSession.OutputResolution outputResolution,
            @NonNull RoundVideoSession.CameraResolution requestedResolution,
            boolean two
    ) {
        if (requestedResolution == RoundVideoSession.CameraResolution.ULTRA
                || outputResolution.getSize() > 480) {
            return chooseHdPair(sizes, sensorAspectRatio, outputResolution.getSize(), requestedResolution, two);
        }
        int preferredCrop = getSourceCropSize(outputResolution, requestedResolution);
        OutputPair preferred = chooseTierPair(
                sizes,
                sensorAspectRatio,
                preferredCrop,
                requestedResolution
        );
        if (preferred != null) return preferred;

        if (outputResolution == RoundVideoSession.OutputResolution.P360
                && requestedResolution == RoundVideoSession.CameraResolution.MEDIUM) {
            OutputPair mediumFallback = chooseTierPair(
                    sizes,
                    sensorAspectRatio,
                    480,
                    RoundVideoSession.CameraResolution.MEDIUM
            );
            if (mediumFallback != null) return mediumFallback;
        }

        int lowCrop = outputResolution.getSize();
        if (requestedResolution != RoundVideoSession.CameraResolution.LOW) {
            OutputPair low = chooseTierPair(
                    sizes,
                    sensorAspectRatio,
                    lowCrop,
                    RoundVideoSession.CameraResolution.LOW
            );
            if (low != null) return low;
        }

        Size recording = chooseFallbackRecordingSize(sizes, outputResolution.getSize());
        int cropSize = Math.min(shortSide(recording), MAXIMUM_SOURCE_SHORT_SIDE);
        return new OutputPair(
                recording,
                RoundVideoSession.CameraResolution.LOW,
                cropSize
        );
    }

    /**
     * LuxGram: picks the stream for HD output. The square takes the whole short side of the
     * stream. The widest field of view wins, then the side closest to the tier's wish: as large
     * as possible for ULTRA, twice, one and a half or exactly the output side for the others.
     */
    @NonNull
    private static OutputPair chooseHdPair(
            @NonNull Size[] sizes,
            float sensorAspectRatio,
            int outputSize,
            @NonNull RoundVideoSession.CameraResolution resolution,
            boolean two
    ) {
        final int longestShort = two ? MAXIMUM_SOURCE_SHORT_SIDE : MAXIMUM_HD_SOURCE_SHORT_SIDE;
        final int longestLong = two ? 1920 : MAXIMUM_HD_SOURCE_LONG_SIDE;
        float wanted;
        switch (resolution) {
            case ULTRA:  wanted = MAXIMUM_HD_DOWNSCALE; break;
            case HIGH:   wanted = 2f; break;
            case MEDIUM: wanted = 1.5f; break;
            default:     wanted = 1f; break;
        }
        Size best = null;
        float bestCoverage = 0f;
        float bestDistance = 0f;
        for (int pass = 0; pass < 2 && best == null; pass++) {
            for (Size size : sizes) {
                int side = shortSide(size);
                if (side > longestShort
                        || Math.max(size.getWidth(), size.getHeight()) > longestLong) {
                    continue;
                }
                // The second pass is for cameras without a stream as large as the output.
                if (pass == 0 && side < outputSize) continue;
                if (side > outputSize * MAXIMUM_HD_DOWNSCALE) continue;
                float coverage = Math.round(squareFieldCoverage(size, side, sensorAspectRatio) * 20f) / 20f;
                float distance = pass == 0
                        ? Math.abs(side - outputSize * wanted)
                        : -side;
                if (best == null
                        || (pass == 0 && coverage > bestCoverage)
                        || (pass == 1 || coverage == bestCoverage)
                        && (distance < bestDistance
                        || distance == bestDistance && area(size) < area(best))) {
                    best = size;
                    bestCoverage = coverage;
                    bestDistance = distance;
                }
            }
        }
        if (best == null) throw new IllegalStateException("Camera has no suitable output");
        return new OutputPair(best, resolution, shortSide(best));
    }

    @Nullable
    private static OutputPair chooseTierPair(
            @NonNull Size[] sizes,
            float sensorAspectRatio,
            int cropSize,
            @NonNull RoundVideoSession.CameraResolution resolution
    ) {
        OutputPair best = null;
        float bestCoverage = 0f;
        for (Size recording : sizes) {
            if (!isValidTierSize(recording, cropSize)) continue;
            float coverage = squareFieldCoverage(recording, cropSize, sensorAspectRatio);
            if (best == null
                    || coverage > bestCoverage
                    || coverage == bestCoverage && area(recording) < area(best.recording)) {
                best = new OutputPair(recording, resolution, cropSize);
                bestCoverage = coverage;
            }
        }
        return best;
    }

    /**
     * Fraction of the sensor's short side that the centre {@code cropSize} square of
     * {@code stream} covers. Camera2 crops a stream to its own aspect ratio inside the crop
     * region, so a stream wider than the sensor keeps only {@code sensorAspect / streamAspect}
     * of the sensor height; a narrower or square stream keeps all of it.
     */
    private static float squareFieldCoverage(
            @NonNull Size stream,
            int cropSize,
            float sensorAspectRatio
    ) {
        float streamAspect = Math.max(stream.getWidth(), stream.getHeight())
                / (float) shortSide(stream);
        float heightFraction = Math.min(1f, sensorAspectRatio / streamAspect);
        return heightFraction * cropSize / shortSide(stream);
    }

    /** Long side over short side of the active sensor area; 4:3 when unknown. */
    private static float sensorAspectRatio(@Nullable CameraCharacteristics cameraCharacteristics) {
        Rect activeArray = cameraCharacteristics == null
                ? null
                : cameraCharacteristics.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE);
        if (activeArray == null || activeArray.width() <= 0 || activeArray.height() <= 0) {
            return 4f / 3f;
        }
        return Math.max(activeArray.width(), activeArray.height())
                / (float) Math.min(activeArray.width(), activeArray.height());
    }

    @NonNull
    private static Size chooseFallbackRecordingSize(@NonNull Size[] sizes, int outputSize) {
        Size best = null;
        for (Size size : sizes) {
            if (!isWithinAbsoluteLimit(size) || shortSide(size) < outputSize) continue;
            if (best == null || area(size) < area(best)) best = size;
        }
        if (best != null) return best;
        for (Size size : sizes) {
            if (!isWithinAbsoluteLimit(size)) continue;
            if (best == null
                    || shortSide(size) > shortSide(best)
                    || shortSide(size) == shortSide(best) && area(size) < area(best)) {
                best = size;
            }
        }
        if (best != null) return best;
        throw new IllegalStateException("Camera has no output at or below the bandwidth cap");
    }

    private static int getSourceCropSize(
            @NonNull RoundVideoSession.OutputResolution outputResolution,
            @NonNull RoundVideoSession.CameraResolution cameraResolution
    ) {
        if (cameraResolution == RoundVideoSession.CameraResolution.LOW) {
            return outputResolution.getSize();
        }
        if (outputResolution == RoundVideoSession.OutputResolution.P480) {
            return cameraResolution == RoundVideoSession.CameraResolution.HIGH ? 960 : 720;
        }
        return cameraResolution == RoundVideoSession.CameraResolution.HIGH ? 720 : 540;
    }

    private static boolean isValidTierSize(@NonNull Size size, int cropSize) {
        int maximumShortSide = cropSize
                + cropSize * MAXIMUM_CROP_OVERSIZE_PERCENT / 100;
        int maximumLongSide = Math.min(MAXIMUM_SOURCE_LONG_SIDE, cropSize * 2);
        int shortSide = shortSide(size);
        int longSide = Math.max(size.getWidth(), size.getHeight());
        return shortSide >= cropSize
                && shortSide <= maximumShortSide
                && longSide <= maximumLongSide;
    }

    private static boolean isWithinAbsoluteLimit(@NonNull Size size) {
        return shortSide(size) <= MAXIMUM_SOURCE_SHORT_SIDE
                && Math.max(size.getWidth(), size.getHeight()) <= MAXIMUM_SOURCE_LONG_SIDE;
    }

    private static int shortSide(Size size) {
        return Math.min(size.getWidth(), size.getHeight());
    }

    private static long area(Size size) {
        return (long) size.getWidth() * size.getHeight();
    }

    private static boolean contains(@Nullable int[] values, int target) {
        if (values == null) return false;
        for (int value : values) if (value == target) return true;
        return false;
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }

    private static final class FrameRatePlan {
        final RoundVideoSession.FrameRate frameRate;
        final Range<Integer> fpsRange;
        final OutputPair outputPair;

        FrameRatePlan(
                @NonNull RoundVideoSession.FrameRate frameRate,
                @Nullable Range<Integer> fpsRange,
                @NonNull OutputPair outputPair
        ) {
            this.frameRate = frameRate;
            this.fpsRange = fpsRange;
            this.outputPair = outputPair;
        }
    }

    private static final class CameraCandidate {
        final String id;
        final CameraCharacteristics characteristics;
        final Size[] sizes;
        final OutputPair regularPair;
        final FrameRatePlan frameRatePlan;

        CameraCandidate(
                @NonNull String id,
                @NonNull CameraCharacteristics characteristics,
                @NonNull Size[] sizes,
                @NonNull OutputPair regularPair,
                @NonNull FrameRatePlan frameRatePlan
        ) {
            this.id = id;
            this.characteristics = characteristics;
            this.sizes = sizes;
            this.regularPair = regularPair;
            this.frameRatePlan = frameRatePlan;
        }
    }

    private static final class OutputPair {
        final Size recording;
        final RoundVideoSession.CameraResolution cameraResolution;
        final int cropSize;

        OutputPair(
                Size recording,
                RoundVideoSession.CameraResolution cameraResolution,
                int cropSize
        ) {
            this.recording = recording;
            this.cameraResolution = cameraResolution;
            this.cropSize = cropSize;
        }
    }
}
