package com.asraf.launcher;

import android.animation.ValueAnimator;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.LinearInterpolator;

/**
 * Refractive Cinema glass surface drawable with Motion Edition upgrades:
 * - Deep translucent obsidian fill + optional HomeTone radial wash
 * - Studio Glass upper-left caustic specular sheen + brushed liquid-metal focus sweep (Libraries.dev)
 * - Travelling orbiting Border Beam light comet when focused (Libraries.dev), zero overhead when unfocused
 * - Optional Astryx inset status ring (emerald/coral/amber)
 */
public class RefractiveGlassDrawable extends Drawable {

    private final float cornerRadius;
    private final float restingStrokePx;
    private final float focusStrokePx;
    private final int baseFillResting;
    private final int baseFillFocused;
    private final int toneColor;
    private final boolean hasWash;

    private boolean focused = false;
    private boolean borderBeamEnabled = false;
    private int insetRingColor = 0;

    private final RectF boundsF = new RectF();
    private final RectF strokeF = new RectF();
    private final RectF insetF = new RectF();

    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint washPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint metalSweepPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint beamPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint beamGlowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint insetPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private SweepGradient beamSweep;
    private final Matrix beamMatrix = new Matrix();
    private float beamAngle = 0f;
    private long lastBeamInvalidateMs = 0L;
    private ValueAnimator beamAnimator;

    private LinearGradient metalSweepShader;
    private final Matrix metalMatrix = new Matrix();
    private float sheenProgress = 1f;
    private ValueAnimator sheenAnimator;

    private int cachedW = -1;
    private int cachedH = -1;
    private boolean cachedFocused = false;
    private int cachedTone = 0;

    public RefractiveGlassDrawable(float cornerRadius, float restingStrokePx, float focusStrokePx,
                                   int baseFillResting, int baseFillFocused,
                                   int toneColor, boolean hasWash) {
        this.cornerRadius = cornerRadius;
        this.restingStrokePx = restingStrokePx;
        this.focusStrokePx = focusStrokePx;
        this.baseFillResting = baseFillResting;
        this.baseFillFocused = baseFillFocused;
        this.toneColor = toneColor;
        this.hasWash = hasWash;

        fillPaint.setStyle(Paint.Style.FILL);
        washPaint.setStyle(Paint.Style.FILL);
        sheenPaint.setStyle(Paint.Style.FILL);
        metalSweepPaint.setStyle(Paint.Style.FILL);
        borderPaint.setStyle(Paint.Style.STROKE);
        beamPaint.setStyle(Paint.Style.STROKE);
        beamPaint.setStrokeCap(Paint.Cap.ROUND);
        beamGlowPaint.setStyle(Paint.Style.STROKE);
        beamGlowPaint.setStrokeCap(Paint.Cap.ROUND);
        insetPaint.setStyle(Paint.Style.STROKE);
        insetPaint.setStrokeWidth(restingStrokePx * 1.25f);
    }

    public void setBorderBeamEnabled(boolean enabled) {
        this.borderBeamEnabled = enabled;
        if (!enabled) {
            stopBeamAnimator();
        } else if (focused) {
            startBeamAnimator();
        }
        invalidateSelf();
    }

    public void setFocused(boolean focused) {
        if (this.focused != focused) {
            this.focused = focused;
            if (focused) {
                if (borderBeamEnabled) {
                    startBeamAnimator();
                }
                if (hasWash) {
                    startSheenSweep();
                }
            } else {
                stopBeamAnimator();
                stopSheenSweep();
            }
            invalidateSelf();
        }
    }

    public void setInsetRingColor(int color) {
        if (this.insetRingColor != color) {
            this.insetRingColor = color;
            invalidateSelf();
        }
    }

    private void startBeamAnimator() {
        stopBeamAnimator();
        lastBeamInvalidateMs = 0L;
        beamAnimator = ValueAnimator.ofFloat(0f, 360f);
        beamAnimator.setDuration(6500L);
        beamAnimator.setRepeatCount(ValueAnimator.INFINITE);
        beamAnimator.setRepeatMode(ValueAnimator.RESTART);
        beamAnimator.setInterpolator(new LinearInterpolator());
        beamAnimator.addUpdateListener(a -> {
            long now = SystemClock.uptimeMillis();
            if (now - lastBeamInvalidateMs < 42L) return; // ~24 fps for slow 6.5s orbit
            lastBeamInvalidateMs = now;
            beamAngle = (Float) a.getAnimatedValue();
            invalidateSelf();
        });
        beamAnimator.start();
    }

    private void stopBeamAnimator() {
        if (beamAnimator != null) {
            beamAnimator.cancel();
            beamAnimator = null;
        }
    }

    private void startSheenSweep() {
        stopSheenSweep();
        sheenProgress = 0f;
        sheenAnimator = ValueAnimator.ofFloat(0f, 1f);
        sheenAnimator.setDuration(850L);
        sheenAnimator.setInterpolator(new DecelerateInterpolator(2.0f));
        sheenAnimator.addUpdateListener(a -> {
            sheenProgress = (Float) a.getAnimatedValue();
            invalidateSelf();
        });
        sheenAnimator.start();
    }

    private void stopSheenSweep() {
        if (sheenAnimator != null) {
            sheenAnimator.cancel();
            sheenAnimator = null;
        }
        sheenProgress = 1f;
    }

    private void ensureShaders(int w, int h) {
        if (w == cachedW && h == cachedH && focused == cachedFocused && toneColor == cachedTone) {
            return;
        }
        cachedW = w;
        cachedH = h;
        cachedFocused = focused;
        cachedTone = toneColor;

        // Studio Glass upper-left caustic sheen
        sheenPaint.setShader(new LinearGradient(
                0f, 0f, w * 0.65f, h * 0.65f,
                new int[]{
                        focused ? 0x28FFFFFF : 0x18FFFFFF,
                        0x05FFFFFF,
                        0x00FFFFFF
                },
                new float[]{0f, 0.38f, 1f},
                Shader.TileMode.CLAMP));

        // Brushed liquid-metal diagonal specular ribbon (animates across on focus)
        metalSweepShader = new LinearGradient(
                0f, 0f, w * 0.45f, h * 0.45f,
                new int[]{0x00FFFFFF, 0x26FFFFFF, 0x00FFFFFF},
                new float[]{0f, 0.5f, 1f},
                Shader.TileMode.CLAMP);
        metalSweepPaint.setShader(metalSweepShader);

        if (hasWash && toneColor != 0) {
            int r = Color.red(toneColor);
            int g = Color.green(toneColor);
            int b = Color.blue(toneColor);
            int highAlpha = focused ? 138 : 68;
            int midAlpha = focused ? 48 : 20;
            washPaint.setShader(new RadialGradient(
                    w * 0.18f, h * 0.14f, Math.max(w, h) * 1.05f,
                    new int[]{Color.argb(highAlpha, r, g, b), Color.argb(midAlpha, r, g, b), 0x0006070B},
                    new float[]{0f, 0.45f, 1f},
                    Shader.TileMode.CLAMP));
        }

        if (focused) {
            int accent = (toneColor != 0) ? (0xFF000000 | (toneColor & 0x00FFFFFF)) : 0xFFD0BCFF;
            int ar = Color.red(accent);
            int ag = Color.green(accent);
            int ab = Color.blue(accent);
            // 100% app-color-matched luminous tint (no hardcoded cyan!)
            int accentRim = Color.argb(148, ar, ag, ab);
            int accentMid = Color.argb(215, ar, ag, ab);
            int accentBright = Color.argb(245,
                    Math.min(255, ar + Math.round((255 - ar) * 0.58f)),
                    Math.min(255, ag + Math.round((255 - ag) * 0.58f)),
                    Math.min(255, ab + Math.round((255 - ab) * 0.58f)));
            int accentPeak = Color.argb(255,
                    Math.min(255, ar + Math.round((255 - ar) * 0.85f)),
                    Math.min(255, ag + Math.round((255 - ag) * 0.85f)),
                    Math.min(255, ab + Math.round((255 - ab) * 0.85f)));

            // Full app-color-matched resting focus rim underneath the slow liquid-silk beam
            borderPaint.setShader(new LinearGradient(
                    0f, 0f, w, h,
                    new int[]{accentBright, accentRim, Color.argb(95, ar, ag, ab)},
                    new float[]{0f, 0.52f, 1f},
                    Shader.TileMode.CLAMP));

            beamSweep = new SweepGradient(
                    w * 0.5f, h * 0.5f,
                    new int[]{
                            0x00000000,
                            0x00000000,
                            accentRim,
                            accentMid,
                            accentBright,
                            accentPeak,
                            accentMid,
                            0x00000000
                    },
                    new float[]{0f, 0.52f, 0.68f, 0.80f, 0.89f, 0.94f, 0.98f, 1f});
            beamPaint.setShader(beamSweep);
            beamGlowPaint.setShader(beamSweep);
        } else {
            borderPaint.setShader(null);
            borderPaint.setColor(0x1CFFFFFF); // Hairline 11% white
            beamSweep = null;
            beamPaint.setShader(null);
            beamGlowPaint.setShader(null);
        }
    }

    @Override
    public void draw(Canvas canvas) {
        Rect r = getBounds();
        int w = r.width();
        int h = r.height();
        if (w <= 0 || h <= 0) return;

        ensureShaders(w, h);
        boundsF.set(r);

        float radius = Math.min(cornerRadius, Math.min(w, h) * 0.5f);

        // 1. Deep obsidian glass fill
        fillPaint.setColor(focused ? baseFillFocused : baseFillResting);
        canvas.drawRoundRect(boundsF, radius, radius, fillPaint);

        // 2. Optional HomeTone radial color wash
        if (hasWash && toneColor != 0) {
            canvas.drawRoundRect(boundsF, radius, radius, washPaint);
        }

        // 3. Upper-left caustic specular sheen
        canvas.drawRoundRect(boundsF, radius, radius, sheenPaint);

        // 3b. Brushed liquid-metal focus sweep (runs once on focus gain)
        if (focused && hasWash && sheenProgress < 0.99f && metalSweepShader != null) {
            float tx = -w * 0.5f + sheenProgress * (w * 1.6f);
            metalMatrix.setTranslate(tx, 0f);
            metalSweepShader.setLocalMatrix(metalMatrix);
            metalSweepPaint.setAlpha(Math.round((1f - sheenProgress) * 235f));
            canvas.drawRoundRect(boundsF, radius, radius, metalSweepPaint);
        }

        // 4. Optional Astryx inset status ring (when unfocused)
        if (!focused && insetRingColor != 0) {
            float insetOff = restingStrokePx * 1.5f;
            insetF.set(r.left + insetOff, r.top + insetOff, r.right - insetOff, r.bottom - insetOff);
            insetPaint.setColor(insetRingColor);
            canvas.drawRoundRect(insetF, Math.max(0f, radius - insetOff), Math.max(0f, radius - insetOff), insetPaint);
        }

        // 5. Hairline resting border OR orbiting Border Beam focus rim
        float strokeW = focused ? focusStrokePx : restingStrokePx;
        borderPaint.setStrokeWidth(focused ? restingStrokePx : strokeW);
        float half = strokeW * 0.5f;
        strokeF.set(r.left + half, r.top + half, r.right - half, r.bottom - half);
        float strokeRadius = Math.max(0f, radius - half);
        canvas.drawRoundRect(strokeF, strokeRadius, strokeRadius, borderPaint);

        if (focused && borderBeamEnabled && beamSweep != null) {
            beamMatrix.setRotate(beamAngle, r.left + w * 0.5f, r.top + h * 0.5f);
            beamSweep.setLocalMatrix(beamMatrix);

            // Soft outer halo stroke in app's own color
            beamGlowPaint.setStrokeWidth(strokeW * 2.6f);
            beamGlowPaint.setAlpha(64);
            canvas.drawRoundRect(strokeF, strokeRadius, strokeRadius, beamGlowPaint);

            // Crisp specular silk comet stroke
            beamPaint.setStrokeWidth(strokeW * 1.05f);
            beamPaint.setAlpha(235);
            canvas.drawRoundRect(strokeF, strokeRadius, strokeRadius, beamPaint);
        }
    }

    @Override
    public void setAlpha(int alpha) {
        fillPaint.setAlpha(alpha);
    }

    @Override
    public void setColorFilter(ColorFilter colorFilter) {
        fillPaint.setColorFilter(colorFilter);
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
