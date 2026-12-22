package org.telegram.utils.recorder.round;

import android.content.Context;
import android.graphics.Rect;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.hardware.camera2.CameraCharacteristics;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;
import android.util.Size;
import android.util.SizeF;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * LuxGram: feeds {@link RoundVideoStabilizerCore} with the gyroscope. The sensor runs only while
 * a camera without its own stabilization is open.
 */
final class RoundVideoStabilizer implements SensorEventListener {

    private static final int GYROSCOPE_PERIOD_US = 5_000;

    private final RoundVideoStabilizerCore core = new RoundVideoStabilizerCore();
    private final RoundVideoDiagnostics diagnostics;
    @Nullable
    private final SensorManager sensorManager;
    @Nullable
    private final Sensor gyroscope;
    private HandlerThread thread;

    private volatile long exposureNs;
    private volatile long readoutNs;
    private volatile float zoom = 1f;

    RoundVideoStabilizer(@NonNull Context context, @NonNull RoundVideoDiagnostics diagnostics) {
        this.diagnostics = diagnostics;
        sensorManager = (SensorManager) context.getSystemService(Context.SENSOR_SERVICE);
        gyroscope = sensorManager == null ? null : sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE);
    }

    boolean isAvailable() {
        return gyroscope != null;
    }

    /** null turns the correction and the sensor off. */
    synchronized void setGeometry(@Nullable RoundVideoStabilizerCore.Geometry geometry) {
        if (geometry == core.getGeometry()) return;
        core.setGeometry(geometry);
        diagnostics.log("gyroscope stabilization: " + (geometry == null ? "off" : "on"));
        if (geometry != null && thread == null && gyroscope != null) {
            thread = new HandlerThread("RoundVideoStabilizer");
            thread.start();
            sensorManager.registerListener(
                    this, gyroscope, GYROSCOPE_PERIOD_US, new Handler(thread.getLooper()));
        } else if (geometry == null) {
            stopSensor();
        }
    }

    synchronized void release() {
        core.setGeometry(null);
        stopSensor();
    }

    private void stopSensor() {
        if (thread == null) return;
        sensorManager.unregisterListener(this);
        thread.quitSafely();
        thread = null;
    }

    void setCaptureState(@Nullable Long exposure, @Nullable Long readout, @Nullable Float zoomRatio) {
        if (exposure != null) exposureNs = exposure;
        if (readout != null) readoutNs = readout;
        if (zoomRatio != null && zoomRatio > 0f) zoom = zoomRatio;
    }

    /** cropSize is the side of the square taken from the camera picture. */
    void apply(@NonNull float[] textureMatrix, long timestampNs, @NonNull Size input, int cropSize) {
        if (core.getGeometry() == null) return;
        final double crop = Math.min(cropSize, Math.min(input.getWidth(), input.getHeight()));
        core.apply(
                textureMatrix,
                toElapsedRealtime(timestampNs) + (exposureNs + readoutNs) / 2,
                zoom,
                crop / (2.0 * input.getWidth()),
                crop / (2.0 * input.getHeight())
        );
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        core.addGyroscope(toElapsedRealtime(event.timestamp), event.values[0], event.values[1], event.values[2]);
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
    }

    /** Some drivers count without the time in deep sleep, both clocks are told apart by the gap. */
    private static long toElapsedRealtime(long timestampNs) {
        final long elapsed = SystemClock.elapsedRealtimeNanos();
        final long uptime = System.nanoTime();
        return Math.abs(elapsed - timestampNs) <= Math.abs(uptime - timestampNs)
                ? timestampNs
                : timestampNs + (elapsed - uptime);
    }

    @Nullable
    static RoundVideoStabilizerCore.Geometry geometryOf(
            @NonNull CameraCharacteristics camera,
            @NonNull Size buffer
    ) {
        final Rect array = camera.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE);
        final Integer orientation = camera.get(CameraCharacteristics.SENSOR_ORIENTATION);
        final Integer facing = camera.get(CameraCharacteristics.LENS_FACING);
        if (array == null || orientation == null || facing == null || array.isEmpty()) return null;
        final int width = array.width();
        final int height = array.height();

        double focal = 0;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            final float[] lens = camera.get(CameraCharacteristics.LENS_INTRINSIC_CALIBRATION);
            if (lens != null && lens.length >= 4) focal = (lens[0] + lens[1]) / 2.0;
        }
        if (focal < width * 0.2 || focal > width * 8.0) {
            final SizeF size = camera.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE);
            final float[] lengths = camera.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS);
            final Size pixels = camera.get(CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE);
            if (size == null || lengths == null || lengths.length == 0 || pixels == null || size.getWidth() <= 0) {
                return null;
            }
            focal = lengths[0] / size.getWidth() * pixels.getWidth();
        }
        return new RoundVideoStabilizerCore.Geometry(
                focal, focal, width / 2.0, height / 2.0,
                width, height, buffer.getWidth(), buffer.getHeight(),
                orientation, facing == CameraCharacteristics.LENS_FACING_FRONT);
    }
}
