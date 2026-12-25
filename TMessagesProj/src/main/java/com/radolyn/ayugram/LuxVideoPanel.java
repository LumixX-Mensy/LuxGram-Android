/*
 * LuxGram. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.SystemClock;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.PixelCopy;
import android.view.SurfaceView;
import android.view.TextureView;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.ScaleStateListAnimator;

import java.util.Locale;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

/**
 * The bar under a video, as in Telegram for iOS: a long piece of glass with the time at both ends, and under it forwarding,
 * going back, the small window with the settings, going forward and deleting. In a wide window all of it is one row.
 * The line between the times is drawn by the viewer itself, over this view.
 */
@SuppressLint("ViewConstructor")
public final class LuxVideoPanel extends FrameLayout {

    public static final int SHARE = 0, BACK = 1, WINDOW = 2, SETTINGS = 3, FORWARD = 4, DELETE = 5, NARROW = 6;

    /** Shorter videos show no pause in the middle when they have begun by themselves. */
    public static final long SHORTEST = 5_000;

    public interface Host {
        void pressed(int button, View view);

        /** @return false if there is nothing left in this direction */
        boolean seek(boolean forward);

        /** A button is held: the video runs at double speed or smoothly back until it is released. */
        void hold(boolean forward, boolean held);

        /** The buttons are being used, so they must stay. */
        void used();

        /** The view with the video, null if there is none whose picture can be taken; its place in the window goes to `place`. */
        View video(RectF place);

        boolean playing();

        /** The line has to be placed anew. */
        void moved();
    }

    private static final int TOP = 4, BAR = 44, GAP = 10, BUTTON = 46, BOTTOM = 10, NEAR = 8;

    private final Host host;
    private final Pane bar, share, middle, delete, narrow;
    private final Seek back, forward;
    private final ImageView window, settings;
    private final Behind behind = new Behind();
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private boolean wide;
    private String now = "0:00", left = "0:00";
    private int seconds = -1, total = -1;
    private float side;

    public static int height(boolean wide) {
        return dp(wide ? TOP + BUTTON + BOTTOM : TOP + BAR + GAP + BUTTON + BOTTOM);
    }

    public LuxVideoPanel(Context context, Host host) {
        super(context);
        this.host = host;
        setClipChildren(false);
        text.setColor(0xFFFFFFFF);
        text.setTextSize(dpf2(13.5f));
        text.setTypeface(AndroidUtilities.bold());
        text.setFontFeatureSettings("tnum");

        addView(bar = new Pane(context) {
            @Override
            protected void onDraw(Canvas canvas) {
                super.onDraw(canvas);
                final float y = getHeight() / 2f - (text.ascent() + text.descent()) / 2;
                text.setTextAlign(Paint.Align.LEFT);
                canvas.drawText(now, dp(14), y, text);
                text.setTextAlign(Paint.Align.RIGHT);
                canvas.drawText(left, getWidth() - dp(14), y, text);
            }
        });
        share = button(SHARE, R.drawable.msg_header_share, LocaleController.getString(R.string.Forward));
        addView(back = new Seek(context, false));
        addView(middle = new Pane(context));
        window = icon(R.drawable.menu_video_pip, LocaleController.getString(R.string.PipMinimize));
        settings = icon(R.drawable.video_settings, LocaleController.getString(R.string.Settings));
        for (ImageView view : new ImageView[]{window, settings}) {
            final int id = view == window ? WINDOW : SETTINGS;
            view.setBackground(Theme.createSelectorDrawable(0x1FFFFFFF, Theme.RIPPLE_MASK_CIRCLE_20DP));
            view.setOnClickListener(v -> press(id, v));
            middle.addView(view);
        }
        addView(forward = new Seek(context, true));
        delete = button(DELETE, R.drawable.msg_delete, LocaleController.getString(R.string.Delete));
        narrow = button(NARROW, R.drawable.msg_minvideo, LocaleController.getString(R.string.AccExitFullscreen));
        for (int i = SHARE; i <= NARROW; i++) {
            view(i).setVisibility(GONE);
        }
        middle.setVisibility(GONE);
    }

    private ImageView icon(int picture, String name) {
        final ImageView view = new ImageView(getContext());
        view.setScaleType(ImageView.ScaleType.CENTER);
        view.setImageResource(picture);
        view.setColorFilter(new PorterDuffColorFilter(0xFFFFFFFF, PorterDuff.Mode.SRC_IN));
        view.setContentDescription(name);
        return view;
    }

    private Pane button(int id, int picture, String name) {
        final Pane pane = new Pane(getContext());
        final ImageView view = icon(picture, null);
        view.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        pane.addView(view, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        pane.setContentDescription(name);
        pane.setOnClickListener(v -> press(id, v));
        ScaleStateListAnimator.apply(pane, 0.08f, 1.5f);
        addView(pane);
        return pane;
    }

    private void press(int id, View view) {
        host.used();
        host.pressed(id, view);
    }

    /** The gear shows the quality that plays, it is the one of the menu. */
    public ImageView gear() {
        return settings;
    }

    public void setGear(Drawable drawable) {
        settings.clearColorFilter();
        settings.setImageDrawable(drawable);
    }

    private View view(int id) {
        switch (id) {
            case SHARE:
                return share;
            case BACK:
                return back;
            case WINDOW:
                return window;
            case SETTINGS:
                return settings;
            case FORWARD:
                return forward;
            case DELETE:
                return delete;
            default:
                return narrow;
        }
    }

    public void show(int id, boolean shown) {
        final View view = view(id);
        if ((view.getVisibility() == VISIBLE) != shown) {
            view.setVisibility(shown ? VISIBLE : GONE);
            middle.setVisibility(window.getVisibility() == VISIBLE || settings.getVisibility() == VISIBLE ? VISIBLE : GONE);
        }
    }

    /** Another step was chosen. */
    public void stepChanged() {
        back.describe();
        forward.describe();
    }

    public void setWindowEnabled(boolean enabled) {
        window.setAlpha(enabled ? 1f : 0.45f);
    }

    public void setWide(boolean wide) {
        if (this.wide != wide) {
            this.wide = wide;
            requestLayout();
        }
        show(NARROW, wide);
    }

    private static String format(int seconds) {
        return seconds >= 3600
            ? String.format(Locale.ROOT, "%d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60)
            : String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60);
    }

    /** @return false if nothing has changed */
    public boolean setTime(int seconds, int total) {
        if (this.seconds == seconds && this.total == total) {
            return false;
        }
        this.seconds = seconds;
        this.total = total;
        now = format(seconds);
        left = format(Math.max(0, total - seconds));
        // the line must not move while the time goes, so there is room for the longest one
        final float wanted = text.measureText(format(total).replaceAll("\\d", "0"));
        bar.invalidate();
        if (side != wanted) {
            side = wanted;
            host.moved();
        }
        return true;
    }

    public int barTop() {
        return bar.getTop();
    }

    public int barHeight() {
        return bar.getMeasuredHeight();
    }

    /** Where the line begins and ends. */
    public float lineLeft() {
        return bar.getLeft() + dp(14 + 12) + side;
    }

    public float lineRight() {
        return bar.getRight() - dp(14 + 12) - side;
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        final int width = MeasureSpec.getSize(widthSpec);
        final int size = dp(BUTTON), both = window.getVisibility() == VISIBLE && settings.getVisibility() == VISIBLE ? dp(96) : size;
        for (View view : new View[]{share, back, forward, delete, narrow}) {
            exactly(view, size, size);
        }
        exactly(middle, both, size);
        int line = width - 2 * margin(width);
        if (wide) {
            for (View view : new View[]{share, back, middle, forward, delete, narrow}) {
                if (view.getVisibility() != GONE) {
                    line -= view.getMeasuredWidth() + dp(NEAR);
                }
            }
        }
        exactly(bar, Math.max(0, line), dp(wide ? BUTTON : BAR));
        setMeasuredDimension(width, MeasureSpec.getSize(heightSpec));
    }

    private static void exactly(View view, int width, int height) {
        view.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY));
    }

    private static int margin(int width) {
        return dp(width < dp(350) ? 8 : 16);
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        final int width = r - l, margin = margin(width), near = dp(NEAR);
        final int half = middle.getMeasuredWidth() / (window.getVisibility() == VISIBLE && settings.getVisibility() == VISIBLE ? 2 : 1);
        if (wide) {
            int x = margin;
            for (View view : new View[]{share, bar, back, middle, forward, delete, narrow}) {
                if (view.getVisibility() != GONE) {
                    at(view, x, dp(TOP));
                    x += view.getMeasuredWidth() + near;
                }
            }
        } else {
            final int y = dp(TOP + BAR + GAP), begin = (width - middle.getMeasuredWidth()) / 2;
            at(bar, margin, dp(TOP));
            at(share, margin, y);
            at(middle, begin, y);
            at(back, begin - near - back.getMeasuredWidth(), y);
            at(forward, begin + middle.getMeasuredWidth() + near, y);
            at(delete, width - margin - delete.getMeasuredWidth(), y);
            at(narrow, width - margin - delete.getMeasuredWidth(), y);
        }
        int x = 0;
        for (View view : new View[]{window, settings}) {
            if (view.getVisibility() != GONE) {
                exactly(view, half, middle.getMeasuredHeight());
                at(view, x, 0);
                x += half;
            }
        }
        host.moved();
    }

    private static void at(View view, int x, int y) {
        view.layout(x, y, x + view.getMeasuredWidth(), y + view.getMeasuredHeight());
    }

    @Override
    public void setAlpha(float alpha) {
        super.setAlpha(alpha);
        behind.start();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        behind.start();
    }

    @Override
    public void onVisibilityAggregated(boolean visible) {
        super.onVisibilityAggregated(visible);
        if (visible) {
            behind.start();
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        behind.forget();
    }

    /**
     * What lies under the glass, out of focus: a tiny picture of the video, taken again and again while the bar is seen. If
     * the video does not reach the bar, nothing is taken at all.
     */
    private final class Behind implements Runnable {
        private static final int WIDTH = 40, OFTEN = 66, SELDOM = 300;

        private final RectF place = new RectF();
        private final int[] at = new int[2];
        private final Paint smooth = new Paint(Paint.FILTER_BITMAP_FLAG);
        private Bitmap video, picture;
        private int[] pixels, blurred;
        private boolean running, asked;
        /** Nothing but black is under the bar. */
        private boolean empty = true;
        BitmapShader shader;
        float cell;

        void start() {
            if (!running && getAlpha() > 0 && isAttachedToWindow() && getWindowVisibility() == VISIBLE) {
                running = true;
                post(this);
            }
        }

        void forget() {
            running = false;
            removeCallbacks(this);
            set(null, true);
            video = picture = null;
        }

        @Override
        public void run() {
            if (getAlpha() <= 0 || !isShown() || getWindowVisibility() != VISIBLE) { // isShown knows nothing of an app that has left the screen
                running = false;
                return;
            }
            final View source = host.video(place);
            getLocationInWindow(at);
            place.offset(-at[0], -at[1]);
            if (source == null) {
                set(null, false);
            } else if (place.isEmpty() || place.bottom <= dp(TOP) || place.top >= getHeight()) {
                set(null, true);
            } else if (!asked) {
                take(source);
            }
            postDelayed(this, host.playing() && !empty ? OFTEN : SELDOM);
        }

        private void take(View source) {
            final int height = Math.max(8, Math.min(100, Math.round(WIDTH * place.height() / place.width())));
            if (video == null || video.getHeight() != height) {
                video = Bitmap.createBitmap(WIDTH, height, Bitmap.Config.ARGB_8888);
            }
            try {
                if (source instanceof TextureView) {
                    if (((TextureView) source).isAvailable()) {
                        ((TextureView) source).getBitmap(video);
                        ready();
                    }
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && ((SurfaceView) source).getHolder().getSurface().isValid()) {
                    asked = true;
                    PixelCopy.request((SurfaceView) source, video, result -> {
                        asked = false;
                        if (!running) {
                            return;
                        }
                        if (result == PixelCopy.SUCCESS) {
                            ready();
                        } else { // such a video cannot be copied: the glass stays clear
                            set(null, false);
                        }
                    }, ApplicationLoader.applicationHandler);
                } else {
                    set(null, false);
                }
            } catch (Throwable ignore) { // the surface is just being changed
                asked = false;
                set(null, false);
            }
        }

        private void ready() {
            if (video == null || getWidth() == 0 || getHeight() == 0) {
                return;
            }
            final int step = dp(6), width = Math.max(1, (getWidth() + step - 1) / step), height = Math.max(1, (getHeight() + step - 1) / step);
            if (picture == null || picture.getWidth() != width || picture.getHeight() != height) {
                picture = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
                pixels = new int[width * height];
                blurred = new int[width * height];
                shader = null;
            }
            picture.eraseColor(0xFF000000);
            final Canvas canvas = new Canvas(picture);
            canvas.scale(1f / step, 1f / step);
            canvas.drawBitmap(video, null, place, smooth);
            picture.getPixels(pixels, 0, width, 0, 0, width, height);
            blur(pixels, blurred, width, height, 1);
            blur(blurred, pixels, height, width, 1);
            picture.setPixels(pixels, 0, width, 0, 0, width, height);
            cell = step;
            set(new BitmapShader(picture, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP), false);
        }

        /** Along the rows, and the picture is turned over: two such passes give the whole. */
        private void blur(int[] from, int[] to, int width, int height, int radius) {
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    int r = 0, g = 0, b = 0, count = 0;
                    for (int i = Math.max(0, x - radius); i <= Math.min(width - 1, x + radius); i++) {
                        final int color = from[y * width + i];
                        r += color >> 16 & 0xFF;
                        g += color >> 8 & 0xFF;
                        b += color & 0xFF;
                        count++;
                    }
                    to[x * height + y] = 0xFF000000 | r / count << 16 | g / count << 8 | b / count;
                }
            }
        }

        private void set(BitmapShader shader, boolean empty) {
            if (this.shader == null && shader == null && this.empty == empty) {
                return;
            }
            this.shader = shader;
            this.empty = empty;
            for (int i = 0; i < getChildCount(); i++) {
                getChildAt(i).invalidate();
            }
        }
    }

    /** A piece of glass. */
    private class Pane extends FrameLayout {
        private final Paint glass = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG), edge = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Paint tone = new Paint(Paint.ANTI_ALIAS_FLAG), rim = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Matrix matrix = new Matrix();
        private final RectF shape = new RectF();
        private final Path path = new Path();

        Pane(Context context) {
            super(context);
            setWillNotDraw(false);
            final ColorMatrix livelier = new ColorMatrix();
            livelier.setSaturation(1.35f);
            glass.setColorFilter(new ColorMatrixColorFilter(livelier));
            edge.setColorFilter(glass.getColorFilter());
            edge.setStyle(Paint.Style.STROKE);
            edge.setStrokeWidth(dpf2(9));
            rim.setStyle(Paint.Style.STROKE);
            rim.setStrokeWidth(dpf2(0.9f));
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldWidth, int oldHeight) {
            // light comes from the upper left and comes out at the lower right
            rim.setShader(new LinearGradient(w / 2f - h / 2f, 0, w / 2f + h / 2f, h,
                new int[]{0x7DFFFFFF, 0x2EFFFFFF, 0x1AFFFFFF, 0x52FFFFFF}, new float[]{0, 0.35f, 0.65f, 1}, Shader.TileMode.CLAMP));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            final float width = getWidth(), height = getHeight(), radius = height / 2;
            shape.set(0, 0, width, height);
            final BitmapShader shader = behind.shader;
            if (shader != null) {
                matrix.setScale(behind.cell, behind.cell);
                matrix.postTranslate(-getLeft(), -getTop());
                shader.setLocalMatrix(matrix);
                glass.setShader(shader);
                canvas.drawRoundRect(shape, radius, radius, glass);
                // a thick edge bends the light: there one sees what lies farther outside
                path.rewind();
                path.addRoundRect(shape, radius, radius, Path.Direction.CW);
                canvas.save();
                canvas.clipPath(path);
                matrix.postScale(0.8f, 0.55f, width / 2, height / 2);
                shader.setLocalMatrix(matrix);
                edge.setShader(shader);
                edge.setAlpha(150);
                canvas.drawRoundRect(shape, radius, radius, edge);
                canvas.restore();
                tone.setColor(0x5C000000);
            } else {
                tone.setColor(behind.empty ? 0x5C000000 : 0x80000000);
            }
            canvas.drawRoundRect(shape, radius, radius, tone);
            tone.setColor(0x1CFFFFFF);
            canvas.drawRoundRect(shape, radius, radius, tone);
            shape.inset(dpf2(0.45f), dpf2(0.45f));
            canvas.drawRoundRect(shape, radius, radius, rim);
        }
    }

    /** Back or forward by {@link LuxChoice#SEEK}: every tap counts at once, a held button plays fast or backwards. */
    private final class Seek extends Pane implements Runnable {
        private static final int HOLD = 320, AGAIN = 1000, SUM = 900;
        private static final float RING = 11.5f;

        private final boolean ahead;
        private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG), head = new Paint(Paint.ANTI_ALIAS_FLAG), number = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path arrow = new Path();
        private final RectF circle = new RectF();
        private float press;
        private int sum;
        private long last, drawn;
        private boolean held, repeated;

        Seek(Context context, boolean ahead) {
            super(context);
            this.ahead = ahead;
            setClickable(true);
            describe();
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeWidth(dpf2(1.7f));
            line.setStrokeCap(Paint.Cap.ROUND);
            line.setColor(0xFFFFFFFF);
            head.setColor(0xFFFFFFFF);
            number.setColor(0xFFFFFFFF);
            number.setTextAlign(Paint.Align.CENTER);
            number.setTypeface(AndroidUtilities.bold());
            final float r = dpf2(RING);
            circle.set(-r, -r, r, r);
            arrow.moveTo(dpf2(5), -r);
            arrow.lineTo(-dpf2(1.2f), -r - dpf2(4));
            arrow.lineTo(-dpf2(1.2f), -r + dpf2(4));
            arrow.close();
        }

        void describe() {
            sum = 0;
            setContentDescription(AyuStrings.get(ahead ? new String[]{"Forward by ", "Вперёд на "} : new String[]{"Back by ", "Назад на "}) + LuxChoice.SEEK.name(LuxChoice.SEEK.value));
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            final long time = SystemClock.elapsedRealtime();
            final float step = Math.min(32, time - drawn) / 170f, to = held ? 1 : 0;
            drawn = time;
            if (press != to) {
                press = to > press ? Math.min(to, press + step) : Math.max(to, press - step);
                invalidate();
            }
            if (sum != 0) {
                if (time - last > SUM && !held) {
                    sum = 0;
                } else {
                    postInvalidateDelayed(100);
                }
            }
            final float p = press * press * (3 - 2 * press);
            canvas.save();
            canvas.translate(getWidth() / 2f, getHeight() / 2f + dpf2(0.8f));
            canvas.save();
            if (!ahead) {
                canvas.scale(-1, 1);
            }
            canvas.rotate(58 * p);
            canvas.drawArc(circle, -56, 318, false, line);
            canvas.drawPath(arrow, head);
            canvas.restore();
            final String written = Integer.toString(Math.max(1, sum) * LuxChoice.seekMs() / 1000);
            number.setTextSize(dpf2(written.length() > 2 ? 8.5f : 10.5f));
            canvas.drawText(written, 0, -(number.ascent() + number.descent()) / 2, number);
            canvas.restore();
        }

        private boolean go() {
            host.used();
            final long time = SystemClock.elapsedRealtime();
            if (time - last > SUM) {
                sum = 0;
            }
            (ahead ? back : forward).sum = 0;
            last = time;
            final boolean moved = host.seek(ahead);
            if (moved) {
                sum++;
            }
            invalidate();
            (ahead ? back : forward).invalidate();
            return moved;
        }

        @Override
        public void run() {
            if (held) {
                if (!repeated) {
                    repeated = true;
                    sum = 0;
                    performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                    host.hold(ahead, true);
                }
                host.used();
                postDelayed(this, AGAIN);
            }
        }

        private void release() {
            final boolean winding = held && repeated;
            held = false;
            removeCallbacks(this);
            invalidate();
            if (winding) {
                host.hold(ahead, false);
                host.used();
            }
        }

        @Override
        public boolean performClick() {
            super.performClick();
            go();
            return true;
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            final int action = e.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                held = true;
                repeated = false;
                host.used();
                performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                postDelayed(this, HOLD);
                invalidate();
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                final boolean tap = held && !repeated && action == MotionEvent.ACTION_UP
                    && e.getX() > -dp(12) && e.getY() > -dp(12) && e.getX() < getWidth() + dp(12) && e.getY() < getHeight() + dp(12);
                release();
                if (tap) {
                    performClick();
                }
            }
            return true;
        }

        @Override
        protected void onDetachedFromWindow() {
            super.onDetachedFromWindow();
            held = false;
            removeCallbacks(this);
        }
    }
}
