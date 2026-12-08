package com.asraf.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;

import java.util.Random;

/**
 * Ultra-subtle ambient weather hints (rain, snow, cloud mist, sun rays, wind wisps, clear night stars).
 * Designed for OLED TVs: low alpha, ~30fps throttled, zero per-frame allocations, pauses when hidden.
 */
public class WeatherEffectView extends View {

    private static final int PARTICLE_COUNT = 34;
    private static final int WIND_COUNT = 12;
    private static final int CLOUD_COUNT = 4;
    private static final long FRAME_DELAY_MS = 33L; // ~30 fps

    private final float[] px = new float[PARTICLE_COUNT];
    private final float[] py = new float[PARTICLE_COUNT];
    private final float[] pSpeed = new float[PARTICLE_COUNT];
    private final float[] pSize = new float[PARTICLE_COUNT];
    private final float[] pPhase = new float[PARTICLE_COUNT];
    private final int[] pAlpha = new int[PARTICLE_COUNT];

    private final float[] wx = new float[WIND_COUNT];
    private final float[] wy = new float[WIND_COUNT];
    private final float[] wLen = new float[WIND_COUNT];
    private final float[] wSpeed = new float[WIND_COUNT];
    private final int[] wAlpha = new int[WIND_COUNT];

    private final float[] cx = new float[CLOUD_COUNT];
    private final float[] cy = new float[CLOUD_COUNT];
    private final float[] cRadius = new float[CLOUD_COUNT];
    private final float[] cSpeed = new float[CLOUD_COUNT];

    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sunPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint cloudPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix shaderMatrix = new Matrix();

    private RadialGradient sunGradient;
    private RadialGradient cloudGradient;
    private int cachedW = -1;
    private int cachedH = -1;

    private WeatherManager.Condition condition = null;
    private boolean windy = false;
    private boolean effectEnabled = true;
    private boolean active = false;
    private boolean initialized = false;
    private long lastFrameMs = 0L;
    private float elapsedSec = 0f;

    private final Runnable frameRunnable = new Runnable() {
        @Override
        public void run() {
            if (!active || !effectEnabled || condition == null) return;
            stepAnimation();
            invalidate();
            postDelayed(this, FRAME_DELAY_MS);
        }
    };

    public WeatherEffectView(Context context) {
        super(context);
        setWillNotDraw(false);
        setClickable(false);
        setFocusable(false);

        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeCap(Paint.Cap.ROUND);
        fillPaint.setStyle(Paint.Style.FILL);
        initRandomState();
    }

    private void initRandomState() {
        Random rnd = new Random(42L);
        for (int i = 0; i < PARTICLE_COUNT; i++) {
            px[i] = rnd.nextFloat();
            py[i] = rnd.nextFloat();
            pSpeed[i] = 0.55f + rnd.nextFloat() * 0.9f;
            pSize[i] = 0.6f + rnd.nextFloat() * 1.1f;
            pPhase[i] = rnd.nextFloat() * 6.283f;
            pAlpha[i] = 18 + rnd.nextInt(28);
        }
        for (int i = 0; i < WIND_COUNT; i++) {
            wx[i] = rnd.nextFloat();
            wy[i] = 0.08f + rnd.nextFloat() * 0.80f;
            wLen[i] = 0.08f + rnd.nextFloat() * 0.14f;
            wSpeed[i] = 0.16f + rnd.nextFloat() * 0.18f;
            wAlpha[i] = 12 + rnd.nextInt(18);
        }
        for (int i = 0; i < CLOUD_COUNT; i++) {
            cx[i] = i * 0.30f;
            cy[i] = 0.08f + (i % 2) * 0.10f;
            cRadius[i] = 0.28f + (i % 3) * 0.07f;
            cSpeed[i] = 0.008f + (i % 2) * 0.004f;
        }
        initialized = true;
    }

    public void setWeather(WeatherManager.Condition condition, boolean windy) {
        this.condition = condition;
        this.windy = windy;
        restartLoopIfNeeded();
        invalidate();
    }

    public void setEffectEnabled(boolean enabled) {
        this.effectEnabled = enabled;
        setVisibility(enabled ? VISIBLE : GONE);
        restartLoopIfNeeded();
        invalidate();
    }

    public void setActive(boolean active) {
        this.active = active;
        restartLoopIfNeeded();
    }

    private void restartLoopIfNeeded() {
        removeCallbacks(frameRunnable);
        if (active && effectEnabled && condition != null) {
            lastFrameMs = SystemClock.uptimeMillis();
            postDelayed(frameRunnable, FRAME_DELAY_MS);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(frameRunnable);
        super.onDetachedFromWindow();
    }

    private void stepAnimation() {
        long now = SystemClock.uptimeMillis();
        float dt = Math.min(0.08f, (now - lastFrameMs) / 1000f);
        lastFrameMs = now;
        elapsedSec += dt;

        if (condition == WeatherManager.Condition.RAIN) {
            float drift = windy ? 0.16f : 0.06f;
            for (int i = 0; i < PARTICLE_COUNT; i++) {
                py[i] += pSpeed[i] * 0.52f * dt;
                px[i] += drift * pSpeed[i] * dt;
                if (py[i] > 1.05f) {
                    py[i] = -0.05f;
                    px[i] = (px[i] + 0.37f) % 1.0f;
                }
                if (px[i] > 1.05f) px[i] -= 1.05f;
            }
        } else if (condition == WeatherManager.Condition.SNOW) {
            float windPush = windy ? 0.07f : 0.015f;
            for (int i = 0; i < PARTICLE_COUNT; i++) {
                py[i] += pSpeed[i] * 0.055f * dt;
                px[i] += (windPush + (float) Math.sin(elapsedSec * 1.1f + pPhase[i]) * 0.014f) * dt;
                if (py[i] > 1.04f) py[i] = -0.04f;
                if (px[i] > 1.04f) px[i] -= 1.04f;
                if (px[i] < -0.04f) px[i] += 1.04f;
            }
        } else if (condition == WeatherManager.Condition.CLOUDY) {
            for (int i = 0; i < CLOUD_COUNT; i++) {
                cx[i] += cSpeed[i] * dt;
                if (cx[i] > 1.35f) cx[i] = -0.35f;
            }
        }

        if (condition == WeatherManager.Condition.WIND || windy) {
            float speedMul = (condition == WeatherManager.Condition.WIND) ? 1.25f : 0.85f;
            for (int i = 0; i < WIND_COUNT; i++) {
                wx[i] += wSpeed[i] * speedMul * dt;
                if (wx[i] > 1.25f) wx[i] = -0.25f;
            }
        }
    }

    private void ensureShaders(int w, int h) {
        if (w == cachedW && h == cachedH && sunGradient != null && cloudGradient != null) {
            return;
        }
        cachedW = w;
        cachedH = h;
        float maxDim = Math.max(w, h);
        sunGradient = new RadialGradient(
                0f, 0f, maxDim * 0.42f,
                new int[]{0x26FDE68A, 0x10F59E0B, 0x00F59E0B},
                new float[]{0f, 0.45f, 1f},
                Shader.TileMode.CLAMP);
        sunPaint.setShader(sunGradient);

        cloudGradient = new RadialGradient(
                0f, 0f, maxDim * 0.30f,
                new int[]{0x18CBD5E1, 0x0994A3B8, 0x0094A3B8},
                new float[]{0f, 0.55f, 1f},
                Shader.TileMode.CLAMP);
        cloudPaint.setShader(cloudGradient);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (!effectEnabled || condition == null || !initialized) return;
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        ensureShaders(w, h);

        switch (condition) {
            case RAIN:
                drawRain(canvas, w, h);
                break;
            case SNOW:
                drawSnow(canvas, w, h);
                break;
            case CLOUDY:
                drawClouds(canvas, w, h);
                break;
            case SUN:
                drawSun(canvas, w, h);
                break;
            case CLEAR_NIGHT:
                drawStars(canvas, w, h);
                break;
            case WIND:
                drawWind(canvas, w, h, 1.0f);
                return;
        }

        if (windy) {
            drawWind(canvas, w, h, 0.65f);
        }
    }

    private void drawRain(Canvas canvas, int w, int h) {
        float dx = (windy ? 9f : 4f);
        strokePaint.setStrokeWidth(1.6f);
        for (int i = 0; i < PARTICLE_COUNT; i++) {
            float x = px[i] * w;
            float y = py[i] * h;
            float len = 18f + pSize[i] * 14f;
            strokePaint.setColor(Color.argb(pAlpha[i], 186, 220, 255));
            canvas.drawLine(x, y, x + dx, y + len, strokePaint);
        }
    }

    private void drawSnow(Canvas canvas, int w, int h) {
        for (int i = 0; i < PARTICLE_COUNT; i++) {
            float x = px[i] * w;
            float y = py[i] * h;
            float r = 1.8f + pSize[i] * 2.2f;
            fillPaint.setColor(Color.argb(pAlpha[i] + 10, 226, 238, 255));
            canvas.drawCircle(x, y, r, fillPaint);
        }
    }

    private void drawClouds(Canvas canvas, int w, int h) {
        for (int i = 0; i < CLOUD_COUNT; i++) {
            float x = cx[i] * w;
            float y = cy[i] * h;
            float scaleX = 1.45f * (cRadius[i] / 0.30f);
            float scaleY = 0.55f * (cRadius[i] / 0.30f);
            shaderMatrix.reset();
            shaderMatrix.setScale(scaleX, scaleY);
            shaderMatrix.postTranslate(x, y);
            cloudGradient.setLocalMatrix(shaderMatrix);
            canvas.drawRect(0, 0, w, h * 0.45f, cloudPaint);
        }
    }

    private void drawSun(Canvas canvas, int w, int h) {
        float pulse = 1.0f + 0.05f * (float) Math.sin(elapsedSec * 0.7f);
        shaderMatrix.reset();
        shaderMatrix.setScale(pulse, pulse);
        shaderMatrix.postTranslate(w * 0.88f, h * 0.06f);
        sunGradient.setLocalMatrix(shaderMatrix);
        canvas.drawRect(0, 0, w, h * 0.65f, sunPaint);

        // Two very subtle warm diagonal sunbeams
        strokePaint.setStrokeWidth(w * 0.055f);
        strokePaint.setColor(Color.argb(11, 253, 224, 138));
        canvas.drawLine(w * 0.92f, -h * 0.05f, w * 0.60f, h * 0.48f, strokePaint);
        strokePaint.setStrokeWidth(w * 0.035f);
        strokePaint.setColor(Color.argb(8, 253, 224, 138));
        canvas.drawLine(w * 0.80f, -h * 0.05f, w * 0.44f, h * 0.42f, strokePaint);
    }

    private void drawStars(Canvas canvas, int w, int h) {
        for (int i = 0; i < 20; i++) {
            float x = px[i] * w;
            float y = py[i] * h * 0.42f;
            float twinkle = 0.55f + 0.45f * (float) Math.sin(elapsedSec * 1.2f + pPhase[i]);
            int alpha = (int) ((12 + pAlpha[i] * 0.65f) * twinkle);
            fillPaint.setColor(Color.argb(alpha, 226, 232, 240));
            canvas.drawCircle(x, y, 1.0f + pSize[i] * 0.7f, fillPaint);
        }
    }

    private void drawWind(Canvas canvas, int w, int h, float alphaMul) {
        strokePaint.setStrokeWidth(1.5f);
        for (int i = 0; i < WIND_COUNT; i++) {
            float x = wx[i] * w;
            float y = wy[i] * h + (float) Math.sin(elapsedSec * 1.5f + i) * 6f;
            float len = wLen[i] * w;
            int a = Math.max(6, (int) (wAlpha[i] * alphaMul));
            strokePaint.setColor(Color.argb(a, 203, 213, 225));
            canvas.drawLine(x, y, x + len, y - 3f, strokePaint);
        }
    }
}
