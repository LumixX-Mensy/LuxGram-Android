/*
 * LuxGram. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.WindowManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.telegram.messenger.AndroidUtilities;

import androidx.core.graphics.ColorUtils;

import java.util.Collections;

import static org.telegram.messenger.AndroidUtilities.dp;

/**
 * The background of a popup menu in the styles with a scene and wherever {@link LuxLiquid} is on: glass that shows what is behind it out of focus. The picture
 * behind is taken once, when the menu opens. In the other styles it is the plain background that Telegram draws.
 */
public final class LuxGlass extends Drawable implements View.OnAttachStateChangeListener {

    private static final int DOWNSCALE = 10;

    private final Drawable plain;
    private final View owner;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Matrix matrix = new Matrix();
    private final RectF shape = new RectF();
    private final Path path = new Path();
    private final Rect padding = new Rect();
    private final int[] at = new int[2];
    private Bitmap behind;
    private BitmapShader shader;
    private int alpha = 255;
    private int ground;

    private LuxGlass(Drawable plain, View owner) {
        this.plain = plain;
        this.owner = owner;
        owner.addOnAttachStateChangeListener(this);
    }

    public static Drawable wrap(Drawable plain, View owner) {
        return plain == null || LuxStyle.current() < 0 && !LuxLiquid.on() ? plain : new LuxGlass(plain, owner);
    }

    private static boolean seen() {
        return LuxScene.on() || LuxLiquid.on();
    }

    @Override
    public void onViewAttachedToWindow(@NonNull View view) {
        if (!seen()) {
            return;
        }
        final View root = view.getRootView();
        final Object params = root.getLayoutParams();
        if (params instanceof WindowManager.LayoutParams && ((WindowManager.LayoutParams) params).type >= WindowManager.LayoutParams.FIRST_SUB_WINDOW) {
            AndroidUtilities.makeGlobalBlurBitmap(this::show, DOWNSCALE, DOWNSCALE, null, Collections.singletonList(root));
        }
        if (behind == null && LuxScene.picture() != null) { // a menu inside the window itself: the scene alone
            final Bitmap picture = LuxScene.picture();
            show(Bitmap.createScaledBitmap(picture, Math.max(1, picture.getWidth() / 6), Math.max(1, picture.getHeight() / 6), true));
        }
    }

    /** The colour that the menu was given: the viewer has dark menus with white text in light styles too. */
    public void setGround(int color) {
        ground = color;
        invalidateSelf();
    }

    private void show(Bitmap bitmap) {
        behind = bitmap;
        shader = bitmap == null ? null : new BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        invalidateSelf();
    }

    @Override
    public void onViewDetachedFromWindow(@NonNull View view) {
        behind = null;
        shader = null;
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        if (!seen()) {
            plain.draw(canvas);
            return;
        }
        shape.set(getBounds());
        plain.getPadding(padding);
        shape.left += padding.left;
        shape.top += padding.top;
        shape.right -= padding.right;
        shape.bottom -= padding.bottom;
        if (shape.width() <= 0 || shape.height() <= 0) {
            return;
        }
        final float radius = Math.min(dp(14), Math.min(shape.width(), shape.height()) / 2);
        path.rewind();
        path.addRoundRect(shape, radius, radius, Path.Direction.CW);

        canvas.save(); // the shadow stays outside of the glass
        canvas.clipOutPath(path);
        plain.draw(canvas);
        canvas.restore();

        final int own = LuxScene.menuGround(ground);
        if (shader != null) {
            // a playing video leaves a hole in the picture, there the text of the menu would lie on the bare video
            paint.setShader(null);
            paint.setColor(ColorUtils.setAlphaComponent(own, 0xE8 * alpha / 255));
            canvas.drawPath(path, paint);
            owner.getLocationOnScreen(at);
            matrix.setScale(AndroidUtilities.displaySize.x / (float) behind.getWidth(), AndroidUtilities.displaySize.x / (float) behind.getWidth());
            matrix.postTranslate(-at[0], -at[1]);
            shader.setLocalMatrix(matrix);
            paint.setShader(shader);
            paint.setAlpha(alpha);
            canvas.drawPath(path, paint);
        }
        LuxScene.menu(canvas, shape, radius, alpha / 255f, shader == null, own);
    }

    @Override
    public boolean getPadding(@NonNull Rect rect) {
        return plain.getPadding(rect);
    }

    @Override
    protected void onBoundsChange(@NonNull Rect bounds) {
        plain.setBounds(bounds);
    }

    @Override
    public void setAlpha(int alpha) {
        this.alpha = alpha;
        plain.setAlpha(alpha);
        invalidateSelf();
    }

    @Override
    public int getAlpha() {
        return alpha;
    }

    @Override
    public void setColorFilter(@Nullable ColorFilter filter) {
        plain.setColorFilter(filter);
        invalidateSelf();
    }

    @Override
    public int getIntrinsicWidth() {
        return plain.getIntrinsicWidth();
    }

    @Override
    public int getIntrinsicHeight() {
        return plain.getIntrinsicHeight();
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
