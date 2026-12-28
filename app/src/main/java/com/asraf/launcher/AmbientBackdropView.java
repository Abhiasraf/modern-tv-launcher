package com.asraf.launcher;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

public class AmbientBackdropView extends View {
    private static final int BASE_COLOR = 0xFF06070B;
    private static final float[] PRIMARY_STOPS = new float[]{0f, 0.30f, 0.62f, 1f};
    private static final int[] SECONDARY_COLORS = new int[]{0x1E1E293B, 0x0A1E293B, 0x0006070B};
    private static final float[] SECONDARY_STOPS = new float[]{0f, 0.50f, 1f};

    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Paint secondaryPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Paint bitmapPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
    private final RectF dstRect = new RectF();
    private final int[] primaryColors = new int[]{0, 0, 0, 0x0006070B};
    private final Matrix secondaryMatrix = new Matrix();
    private final DecelerateInterpolator interpolator = new DecelerateInterpolator();

    private static final int CACHE_W = 240;
    private static final int CACHE_H = 135;
    private Bitmap cachedBitmap;
    private Canvas cachedCanvas;
    private boolean cachedTransparentBase = false;
    private boolean cachedGlowEnabled = true;

    private int currentColor = 0xFFB91C1C;
    private float focalX = 0.22f;
    private float focalY = 0.38f;
    private boolean glowEnabled = true;
    private boolean transparentBase = false;
    private ValueAnimator animator;

    private int cachedW = -1;
    private int cachedH = -1;
    private int cachedColor = Integer.MIN_VALUE;
    private float cachedFocalX = Float.NaN;
    private float cachedFocalY = Float.NaN;
    private RadialGradient secondaryGradient;

    public AmbientBackdropView(Context context) {
        super(context);
        setWillNotDraw(false);
    }

    public void setGlowEnabled(boolean enabled) {
        if (this.glowEnabled == enabled) return;
        this.glowEnabled = enabled;
        if (!enabled && animator != null) {
            animator.cancel();
        }
        invalidate();
    }

    public void setTransparentBase(boolean transparent) {
        if (this.transparentBase == transparent) return;
        this.transparentBase = transparent;
        invalidate();
    }

    public void animateTo(int targetColor, float targetFocalX) {
        animateTo(targetColor, targetFocalX, 0.38f);
    }

    public void animateTo(int targetColor, float targetFocalX, float targetFocalY) {
        if (!glowEnabled) {
            currentColor = targetColor;
            focalX = targetFocalX;
            focalY = targetFocalY;
            return;
        }
        if (targetColor == currentColor
                && Math.abs(targetFocalX - focalX) < 0.001f
                && Math.abs(targetFocalY - focalY) < 0.001f) {
            return;
        }
        final int startColor = currentColor;
        final float startX = focalX;
        final float startY = focalY;
        if (animator != null) {
            animator.cancel();
        }
        animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(360);
        animator.setInterpolator(interpolator);
        animator.addUpdateListener(anim -> {
            float f = (float) anim.getAnimatedValue();
            currentColor = blendColor(startColor, targetColor, f);
            focalX = startX + (targetFocalX - startX) * f;
            focalY = startY + (targetFocalY - startY) * f;
            invalidate();
        });
        animator.start();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (animator != null) {
            animator.cancel();
            animator = null;
        }
        if (cachedBitmap != null) {
            cachedBitmap.recycle();
            cachedBitmap = null;
            cachedCanvas = null;
        }
        super.onDetachedFromWindow();
    }

    private static int blendColor(int c1, int c2, float ratio) {
        float inv = 1f - ratio;
        int r = (int) (Color.red(c1) * inv + Color.red(c2) * ratio);
        int g = (int) (Color.green(c1) * inv + Color.green(c2) * ratio);
        int b = (int) (Color.blue(c1) * inv + Color.blue(c2) * ratio);
        return Color.rgb(r, g, b);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        if (!glowEnabled) {
            canvas.drawColor(transparentBase ? 0x46050A07 : BASE_COLOR);
            return;
        }

        // Pre-render the smooth radial backdrop into a tiny 240x135 bitmap and blit it once
        // per frame instead of running two full-screen 1080p RadialGradient shaders every frame.
        if (cachedBitmap == null) {
            cachedBitmap = Bitmap.createBitmap(CACHE_W, CACHE_H, Bitmap.Config.ARGB_8888);
            cachedCanvas = new Canvas(cachedBitmap);
            cachedW = -1;
        }

        boolean needsBake = (cachedW != CACHE_W || cachedH != CACHE_H
                || currentColor != cachedColor
                || focalX != cachedFocalX || focalY != cachedFocalY
                || transparentBase != cachedTransparentBase
                || glowEnabled != cachedGlowEnabled);

        if (needsBake) {
            cachedBitmap.eraseColor(0);
            cachedCanvas.drawColor(transparentBase ? 0x46050A07 : BASE_COLOR);

            float radius = Math.max(CACHE_W, CACHE_H) * 0.72f;
            float cx = CACHE_W * focalX;
            float cy = CACHE_H * focalY;
            int r = Color.red(currentColor);
            int g = Color.green(currentColor);
            int b = Color.blue(currentColor);
            primaryColors[0] = Color.argb(104, r, g, b);
            primaryColors[1] = Color.argb(52, r, g, b);
            primaryColors[2] = Color.argb(16, r, g, b);
            glowPaint.setShader(new RadialGradient(
                    cx, cy, radius,
                    primaryColors,
                    PRIMARY_STOPS,
                    Shader.TileMode.CLAMP));

            if (secondaryGradient == null) {
                secondaryGradient = new RadialGradient(
                        0f, 0f, radius * 0.65f,
                        SECONDARY_COLORS,
                        SECONDARY_STOPS,
                        Shader.TileMode.CLAMP);
                secondaryPaint.setShader(secondaryGradient);
            }
            secondaryMatrix.setTranslate(CACHE_W * (1f - focalX), CACHE_H * (1f - focalY * 0.6f));
            secondaryGradient.setLocalMatrix(secondaryMatrix);

            cachedCanvas.drawRect(0, 0, CACHE_W, CACHE_H, glowPaint);
            cachedCanvas.drawRect(0, 0, CACHE_W, CACHE_H, secondaryPaint);

            cachedW = CACHE_W;
            cachedH = CACHE_H;
            cachedColor = currentColor;
            cachedFocalX = focalX;
            cachedFocalY = focalY;
            cachedTransparentBase = transparentBase;
            cachedGlowEnabled = glowEnabled;
        }

        dstRect.set(0f, 0f, w, h);
        canvas.drawBitmap(cachedBitmap, null, dstRect, bitmapPaint);
    }
}
