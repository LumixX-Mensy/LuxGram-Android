package org.telegram.utils.recorder.round;

/**
 * LuxGram: gyroscope stabilization for cameras whose driver gives other apps none, which is the
 * front camera on most phones. Pure math without Android classes, so it can be checked on a PC.
 *
 * <p>The gyroscope gives the real orientation of the camera, a low-pass filter gives a calm
 * virtual one, and each frame is reprojected from the first to the second. The margin comes from
 * a small zoom and from the part of the sensor outside the circle.
 */
final class RoundVideoStabilizerCore {

    /** Part of the picture that stays visible, the rest is the margin for the movement. */
    static final double VISIBLE = 0.90;
    private static final int CAPACITY = 1024;
    private static final double CALM_TIME_CONSTANT_S = 0.9;
    private static final double EDGE_TIME_CONSTANT_S = 0.12;
    private static final double SOFT_LIMIT_START = 0.35;
    private static final long RESET_GAP_NS = 500_000_000L;
    private static final long MAX_EXTRAPOLATION_NS = 30_000_000L;
    private static final int LIMIT_POINTS = 16;

    /** Lens and sensor, in parts of the camera buffer. */
    static final class Geometry {
        final double focalX;
        final double focalY;
        final double centerX;
        final double centerY;
        /** Rows are the axes of the camera buffer (right, down, forward) in device coordinates. */
        final double[] deviceToCamera;

        /**
         * @param focalPxX, focalPxY, centerPxX, centerPxY lens in pixels of the sensor array
         */
        Geometry(
                double focalPxX, double focalPxY, double centerPxX, double centerPxY,
                int arrayWidth, int arrayHeight, int bufferWidth, int bufferHeight,
                int sensorOrientation, boolean front
        ) {
            double cropWidth = arrayWidth;
            double cropHeight = arrayHeight;
            if ((long) bufferWidth * arrayHeight > (long) arrayWidth * bufferHeight) {
                cropHeight = (double) arrayWidth * bufferHeight / bufferWidth;
            } else {
                cropWidth = (double) arrayHeight * bufferWidth / bufferHeight;
            }
            focalX = focalPxX / cropWidth;
            focalY = focalPxY / cropHeight;
            centerX = 0.5 + (centerPxX - arrayWidth / 2.0) / cropWidth;
            centerY = 0.5 + (centerPxY - arrayHeight / 2.0) / cropHeight;
            deviceToCamera = axes(sensorOrientation, front);
        }

        /** The buffer turned clockwise by the sensor orientation is the upright picture. */
        private static double[] axes(int sensorOrientation, boolean front) {
            final double cos = Math.round(Math.cos(Math.toRadians(sensorOrientation)));
            final double sin = Math.round(Math.sin(Math.toRadians(sensorOrientation)));
            final double right = front ? -1 : 1; // the front camera looks from the other side
            final double down = -1;
            final double[] x = {cos * right, sin * down, 0};
            final double[] y = {-sin * right, cos * down, 0};
            return new double[]{
                    x[0], x[1], 0,
                    y[0], y[1], 0,
                    0, 0, x[0] * y[1] - x[1] * y[0]
            };
        }
    }

    private final long[] times = new long[CAPACITY];
    /** Camera orientation at each gyroscope sample, w x y z. */
    private final double[][] orientations = new double[CAPACITY][4];
    private int count;
    private int newest = -1;
    private final double[] lastRate = new double[3];

    private Geometry geometry;
    private final double[] virtual = {1, 0, 0, 0};
    private long lastFrameNs;
    private boolean hasVirtual;

    synchronized void setGeometry(Geometry value) {
        if (geometry == value) return;
        geometry = value;
        count = 0;
        newest = -1;
        hasVirtual = false;
    }

    synchronized Geometry getGeometry() {
        return geometry;
    }

    /** Rates in rad/s around the device axes, as Android reports them. */
    synchronized void addGyroscope(long timeNs, double x, double y, double z) {
        if (geometry == null) return;
        final double[] m = geometry.deviceToCamera;
        final double cx = m[0] * x + m[1] * y + m[2] * z;
        final double cy = m[3] * x + m[4] * y + m[5] * z;
        final double cz = m[6] * x + m[7] * y + m[8] * z;
        final int next = (newest + 1) % CAPACITY;
        if (newest < 0) {
            set(orientations[next], 1, 0, 0, 0);
        } else {
            final long deltaNs = timeNs - times[newest];
            if (deltaNs <= 0) return;
            final double half = deltaNs * 1e-9 * 0.5;
            final double[] step = exp((cx + lastRate[0]) * half, (cy + lastRate[1]) * half, (cz + lastRate[2]) * half);
            multiply(orientations[newest], step, orientations[next]);
            normalize(orientations[next]);
        }
        times[next] = timeNs;
        newest = next;
        count = Math.min(count + 1, CAPACITY);
        lastRate[0] = cx;
        lastRate[1] = cy;
        lastRate[2] = cz;
    }

    /**
     * Puts the correction of this frame in front of the texture matrix of the camera (4x4, by
     * columns). The result needs a division by w.
     *
     * @param frameNs    the middle of the exposure
     * @param zoom       digital zoom of the camera
     * @param halfWidth  half of the visible circle in parts of the buffer width
     * @param halfHeight the same in parts of the buffer height
     */
    synchronized boolean apply(float[] matrix, long frameNs, double zoom, double halfWidth, double halfHeight) {
        final Geometry g = geometry;
        if (g == null) return false;
        final double fx = g.focalX * zoom;
        final double fy = g.focalY * zoom;
        final double cx = 0.5 + (g.centerX - 0.5) * zoom;
        final double cy = 0.5 + (g.centerY - 0.5) * zoom;

        double[] correction = {1, 0, 0, 0};
        final double[] camera = orientationAt(frameNs);
        if (camera != null) {
            final long gapNs = frameNs - lastFrameNs;
            if (!hasVirtual || gapNs <= 0 || gapNs > RESET_GAP_NS) {
                copy(camera, virtual);
                hasVirtual = true;
            } else {
                final double[] lag = log(relative(virtual, camera));
                final double used = usedMargin(log(relative(camera, virtual)), fx, fy, cx, cy, halfWidth, halfHeight);
                final double t = smooth((used - SOFT_LIMIT_START) / (1 - SOFT_LIMIT_START));
                final double timeConstant = CALM_TIME_CONSTANT_S * Math.pow(EDGE_TIME_CONSTANT_S / CALM_TIME_CONSTANT_S, t);
                final double part = 1 - Math.exp(-gapNs * 1e-9 / timeConstant);
                final double[] moved = new double[4];
                multiply(virtual, exp(lag[0] * part, lag[1] * part, lag[2] * part), moved);
                normalize(moved);
                copy(moved, virtual);
                final double[] vector = log(relative(camera, virtual));
                final double after = usedMargin(vector, fx, fy, cx, cy, halfWidth, halfHeight);
                if (after > 1) {
                    multiply(camera, exp(vector[0] / after, vector[1] / after, vector[2] / after), moved);
                    normalize(moved);
                    copy(moved, virtual);
                }
            }
            lastFrameNs = frameNs;
            correction = relative(camera, virtual);
        } else {
            hasVirtual = false;
        }

        final double[] h = homography(correction, fx, fy, cx, cy);
        final float[] source = matrix.clone();
        for (int column = 0; column < 4; column++) {
            final double x = source[column * 4];
            final double y = source[column * 4 + 1];
            final double w = source[column * 4 + 3];
            matrix[column * 4] = (float) (h[0] * x + h[1] * y + h[2] * w);
            matrix[column * 4 + 1] = (float) (h[3] * x + h[4] * y + h[5] * w);
            matrix[column * 4 + 3] = (float) (h[6] * x + h[7] * y + h[8] * w);
        }
        return camera != null;
    }

    /** From a point of the output to the point of the camera buffer, both in parts of the buffer. */
    private static double[] homography(double[] rotation, double fx, double fy, double cx, double cy) {
        final double[] r = matrix(rotation);
        final double sx = VISIBLE / fx;
        final double sy = VISIBLE / fy;
        final double[] h = new double[9];
        for (int row = 0; row < 3; row++) {
            final double a = r[row * 3] * sx;
            final double b = r[row * 3 + 1] * sy;
            h[row * 3] = a;
            h[row * 3 + 1] = b;
            h[row * 3 + 2] = r[row * 3 + 2] - a * cx - b * cy;
        }
        for (int column = 0; column < 3; column++) {
            h[column] = fx * h[column] + cx * h[6 + column];
            h[3 + column] = fy * h[3 + column] + cy * h[6 + column];
        }
        return h;
    }

    /** 1 means that this correction touches the edge of the camera picture, 0 that there is none. */
    private static double usedMargin(
            double[] vector, double fx, double fy, double cx, double cy, double halfWidth, double halfHeight
    ) {
        if (length(vector) < 1e-9) return 0;
        double low = 0;
        double high = 16;
        if (fits(vector, high, fx, fy, cx, cy, halfWidth, halfHeight)) return 1 / high;
        for (int i = 0; i < 18; i++) {
            final double middle = (low + high) / 2;
            if (fits(vector, middle, fx, fy, cx, cy, halfWidth, halfHeight)) {
                low = middle;
            } else {
                high = middle;
            }
        }
        return low <= 0 ? 16 : Math.min(16, 1 / low);
    }

    private static boolean fits(
            double[] vector, double scale, double fx, double fy, double cx, double cy,
            double halfWidth, double halfHeight
    ) {
        final double[] h = homography(exp(vector[0] * scale, vector[1] * scale, vector[2] * scale), fx, fy, cx, cy);
        for (int i = 0; i < LIMIT_POINTS; i++) {
            final double angle = 2 * Math.PI * i / LIMIT_POINTS;
            final double x = 0.5 + halfWidth * Math.cos(angle);
            final double y = 0.5 + halfHeight * Math.sin(angle);
            final double w = h[6] * x + h[7] * y + h[8];
            if (w <= 0.1) return false;
            final double u = (h[0] * x + h[1] * y + h[2]) / w;
            final double v = (h[3] * x + h[4] * y + h[5]) / w;
            if (u < 0 || u > 1 || v < 0 || v > 1) return false;
        }
        return true;
    }

    private double[] orientationAt(long timeNs) {
        if (count < 2) return null;
        if (timeNs >= times[newest]) {
            final long aheadNs = timeNs - times[newest];
            if (aheadNs > RESET_GAP_NS) return null;
            final double s = Math.min(aheadNs, MAX_EXTRAPOLATION_NS) * 1e-9;
            final double[] result = new double[4];
            multiply(orientations[newest], exp(lastRate[0] * s, lastRate[1] * s, lastRate[2] * s), result);
            return result;
        }
        int after = newest;
        for (int i = 1; i < count; i++) {
            final int before = (newest - i + CAPACITY) % CAPACITY;
            if (times[before] <= timeNs) {
                final double part = (double) (timeNs - times[before]) / (times[after] - times[before]);
                final double[] step = log(relative(orientations[before], orientations[after]));
                final double[] result = new double[4];
                multiply(orientations[before], exp(step[0] * part, step[1] * part, step[2] * part), result);
                return result;
            }
            after = before;
        }
        return null;
    }

    private static double smooth(double value) {
        final double t = Math.max(0, Math.min(1, value));
        return t * t * (3 - 2 * t);
    }

    private static double length(double[] v) {
        return Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
    }

    private static void set(double[] q, double w, double x, double y, double z) {
        q[0] = w;
        q[1] = x;
        q[2] = y;
        q[3] = z;
    }

    private static void copy(double[] from, double[] to) {
        System.arraycopy(from, 0, to, 0, 4);
    }

    private static void normalize(double[] q) {
        final double n = Math.sqrt(q[0] * q[0] + q[1] * q[1] + q[2] * q[2] + q[3] * q[3]);
        for (int i = 0; i < 4; i++) q[i] /= n;
    }

    private static void multiply(double[] a, double[] b, double[] out) {
        set(out,
                a[0] * b[0] - a[1] * b[1] - a[2] * b[2] - a[3] * b[3],
                a[0] * b[1] + a[1] * b[0] + a[2] * b[3] - a[3] * b[2],
                a[0] * b[2] - a[1] * b[3] + a[2] * b[0] + a[3] * b[1],
                a[0] * b[3] + a[1] * b[2] - a[2] * b[1] + a[3] * b[0]);
    }

    /** a^-1 * b */
    private static double[] relative(double[] a, double[] b) {
        final double[] result = new double[4];
        multiply(new double[]{a[0], -a[1], -a[2], -a[3]}, b, result);
        return result;
    }

    private static double[] exp(double x, double y, double z) {
        final double angle = Math.sqrt(x * x + y * y + z * z);
        final double s = angle < 1e-9 ? 0.5 : Math.sin(angle / 2) / angle;
        return new double[]{Math.cos(angle / 2), x * s, y * s, z * s};
    }

    private static double[] log(double[] q) {
        final double sign = q[0] < 0 ? -1 : 1;
        final double n = Math.sqrt(q[1] * q[1] + q[2] * q[2] + q[3] * q[3]);
        final double s = n < 1e-9 ? 2 : 2 * Math.atan2(n, Math.abs(q[0])) / n;
        return new double[]{q[1] * s * sign, q[2] * s * sign, q[3] * s * sign};
    }

    private static double[] matrix(double[] q) {
        final double w = q[0], x = q[1], y = q[2], z = q[3];
        return new double[]{
                1 - 2 * (y * y + z * z), 2 * (x * y - z * w), 2 * (x * z + y * w),
                2 * (x * y + z * w), 1 - 2 * (x * x + z * z), 2 * (y * z - x * w),
                2 * (x * z - y * w), 2 * (y * z + x * w), 1 - 2 * (x * x + y * y)
        };
    }
}
