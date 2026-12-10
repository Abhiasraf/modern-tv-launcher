package com.asraf.launcher;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

/**
 * Refractive Cinema glass surface drawable:
 * - Deep translucent obsidian fill + optional HomeTone radial wash
 * - Studio Glass upper-left caustic specular sheen
 * - Hairline 1dp resting border vs. 21st.dev directional masked gradient focus rim
 * - Optional Astryx inset status ring (emerald/coral/amber)
 * Caches shaders per size so draw() allocates nothing per frame.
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
    private int insetRingColor = 0;

    private final RectF boundsF = new RectF();
    private final RectF strokeF = new RectF();
    private final RectF insetF = new RectF();

    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint washPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint insetPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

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
        borderPaint.setStyle(Paint.Style.STROKE);
        insetPaint.setStyle(Paint.Style.STROKE);
        insetPaint.setStrokeWidth(restingStrokePx * 1.25f);
    }

    public void setFocused(boolean focused) {
        if (this.focused != focused) {
            this.focused = focused;
            invalidateSelf();
        }
    }

    public void setInsetRingColor(int color) {
        if (this.insetRingColor != color) {
            this.insetRingColor = color;
            invalidateSelf();
        }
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
                        focused ? 0x26FFFFFF : 0x1AFFFFFF,
                        0x05FFFFFF,
                        0x00FFFFFF
                },
                new float[]{0f, 0.38f, 1f},
                Shader.TileMode.CLAMP));

        if (hasWash && toneColor != 0) {
            int r = Color.red(toneColor);
            int g = Color.green(toneColor);
            int b = Color.blue(toneColor);
            int highAlpha = focused ? 132 : 76;
            int midAlpha = focused ? 46 : 22;
            washPaint.setShader(new RadialGradient(
                    w * 0.18f, h * 0.14f, Math.max(w, h) * 1.05f,
                    new int[]{Color.argb(highAlpha, r, g, b), Color.argb(midAlpha, r, g, b), 0x0006070B},
                    new float[]{0f, 0.45f, 1f},
                    Shader.TileMode.CLAMP));
        }

        if (focused) {
            int midRim = (toneColor != 0) ? (0xFF000000 | (toneColor & 0x00FFFFFF)) : 0xFFD0BCFF;
            borderPaint.setShader(new LinearGradient(
                    0f, 0f, w, h,
                    new int[]{0xF5FFFFFF, midRim, 0x44FFFFFF},
                    new float[]{0f, 0.52f, 1f},
                    Shader.TileMode.CLAMP));
        } else {
            borderPaint.setShader(null);
            borderPaint.setColor(0x1EFFFFFF); // Hairline 12% white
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

        // 4. Optional Astryx inset status ring (when unfocused)
        if (!focused && insetRingColor != 0) {
            float insetOff = restingStrokePx * 1.5f;
            insetF.set(r.left + insetOff, r.top + insetOff, r.right - insetOff, r.bottom - insetOff);
            insetPaint.setColor(insetRingColor);
            canvas.drawRoundRect(insetF, Math.max(0f, radius - insetOff), Math.max(0f, radius - insetOff), insetPaint);
        }

        // 5. Hairline resting border OR directional masked gradient focus rim
        float strokeW = focused ? focusStrokePx : restingStrokePx;
        borderPaint.setStrokeWidth(strokeW);
        float half = strokeW * 0.5f;
        strokeF.set(r.left + half, r.top + half, r.right - half, r.bottom - half);
        canvas.drawRoundRect(strokeF, Math.max(0f, radius - half), Math.max(0f, radius - half), borderPaint);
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
