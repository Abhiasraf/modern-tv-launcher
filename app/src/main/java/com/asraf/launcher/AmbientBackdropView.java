package com.asraf.launcher;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

public class AmbientBackdropView extends View {
    private static final int BASE_COLOR = 0xFF06070B;
    private static final float[] PRIMARY_STOPS = new float[]{0f, 0.45f, 1f};
    private static final int[] SECONDARY_COLORS = new int[]{0x221E293B, 0x0006070B};
    private static final float[] SECONDARY_STOPS = new float[]{0f, 1f};

    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint secondaryPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int[] primaryColors = new int[]{0, 0, 0x0006070B};
    private final Matrix secondaryMatrix = new Matrix();
    private final DecelerateInterpolator interpolator = new DecelerateInterpolator();

    private int currentColor = 0xFFB91C1C;
    private float focalX = 0.22f;
    private boolean glowEnabled = true;
    private ValueAnimator animator;

    private int cachedW = -1;
    private int cachedH = -1;
    private int cachedColor = Integer.MIN_VALUE;
    private float cachedFocalX = Float.NaN;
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

    public void animateTo(int targetColor, float targetFocalX) {
        if (!glowEnabled) {
            currentColor = targetColor;
            focalX = targetFocalX;
            return;
        }
        if (targetColor == currentColor && Math.abs(targetFocalX - focalX) < 0.001f) {
            return;
        }
        final int startColor = currentColor;
        final float startX = focalX;
        if (animator != null) {
            animator.cancel();
        }
        animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(380);
        animator.setInterpolator(interpolator);
        animator.addUpdateListener(anim -> {
            float f = (float) anim.getAnimatedValue();
            currentColor = blendColor(startColor, targetColor, f);
            focalX = startX + (targetFocalX - startX) * f;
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

        // Deep OLED obsidian base
        canvas.drawColor(BASE_COLOR);
        if (!glowEnabled) return;

        float radius = Math.max(w, h) * 0.68f;
        boolean sizeChanged = (w != cachedW || h != cachedH);

        // Rebuild primary shader only when size, color, or focal point changed
        if (sizeChanged || currentColor != cachedColor || focalX != cachedFocalX) {
            float cx = w * focalX;
            float cy = h * 0.36f;
            int r = Color.red(currentColor);
            int g = Color.green(currentColor);
            int b = Color.blue(currentColor);
            primaryColors[0] = Color.argb(95, r, g, b);
            primaryColors[1] = Color.argb(32, r, g, b);
            glowPaint.setShader(new RadialGradient(
                    cx, cy, radius,
                    primaryColors,
                    PRIMARY_STOPS,
                    Shader.TileMode.CLAMP));

            if (sizeChanged || secondaryGradient == null) {
                secondaryGradient = new RadialGradient(
                        0f, 0f, radius * 0.65f,
                        SECONDARY_COLORS,
                        SECONDARY_STOPS,
                        Shader.TileMode.CLAMP);
                secondaryPaint.setShader(secondaryGradient);
            }
            secondaryMatrix.setTranslate(w * (1f - focalX), h * 0.92f);
            secondaryGradient.setLocalMatrix(secondaryMatrix);

            cachedW = w;
            cachedH = h;
            cachedColor = currentColor;
            cachedFocalX = focalX;
        }

        // Primary ambient aura centered over the focused hero card
        canvas.drawRect(0, 0, w, h, glowPaint);

        // Subtle opposite-corner cool depth vignette
        canvas.drawRect(0, 0, w, h, secondaryPaint);
    }
}
