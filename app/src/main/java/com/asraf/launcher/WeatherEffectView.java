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
 * Tasteful OLED weather ambiance (rain, dual-depth snow, layered clouds, sunbeams + dust motes,
 * wind ribbons, and twinkling night stars with occasional shooting star).
 * ~30fps throttled, zero per-frame allocations, automatically pauses when hidden.
 */
public class WeatherEffectView extends View {

    private static final int PARTICLE_COUNT = 56;
    private static final int WIND_COUNT = 20;
    private static final int CLOUD_COUNT = 6;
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
            pSpeed[i] = 0.55f + rnd.nextFloat() * 0.95f;
            pSize[i] = 0.6f + rnd.nextFloat() * 1.25f;
            pPhase[i] = rnd.nextFloat() * 6.283f;
            pAlpha[i] = 32 + rnd.nextInt(44);
        }
        for (int i = 0; i < WIND_COUNT; i++) {
            wx[i] = rnd.nextFloat();
            wy[i] = 0.06f + rnd.nextFloat() * 0.84f;
            wLen[i] = 0.09f + rnd.nextFloat() * 0.16f;
            wSpeed[i] = 0.18f + rnd.nextFloat() * 0.20f;
            wAlpha[i] = 22 + rnd.nextInt(28);
        }
        for (int i = 0; i < CLOUD_COUNT; i++) {
            cx[i] = i * 0.22f;
            cy[i] = 0.06f + (i % 3) * 0.09f;
            cRadius[i] = 0.28f + (i % 3) * 0.08f;
            cSpeed[i] = 0.010f + (i % 3) * 0.004f;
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
            float drift = windy ? 0.19f : 0.075f;
            for (int i = 0; i < PARTICLE_COUNT; i++) {
                py[i] += pSpeed[i] * 0.58f * dt;
                px[i] += drift * pSpeed[i] * dt;
                if (py[i] > 1.05f) {
                    py[i] = -0.05f;
                    px[i] = (px[i] + 0.37f) % 1.0f;
                }
                if (px[i] > 1.05f) px[i] -= 1.05f;
            }
        } else if (condition == WeatherManager.Condition.SNOW) {
            float windPush = windy ? 0.085f : 0.018f;
            for (int i = 0; i < PARTICLE_COUNT; i++) {
                py[i] += pSpeed[i] * 0.062f * dt;
                px[i] += (windPush + (float) Math.sin(elapsedSec * 1.2f + pPhase[i]) * 0.018f) * dt;
                if (py[i] > 1.04f) py[i] = -0.04f;
                if (px[i] > 1.04f) px[i] -= 1.04f;
                if (px[i] < -0.04f) px[i] += 1.04f;
            }
        } else if (condition == WeatherManager.Condition.CLOUDY) {
            for (int i = 0; i < CLOUD_COUNT; i++) {
                cx[i] += cSpeed[i] * dt;
                if (cx[i] > 1.38f) cx[i] = -0.38f;
            }
        } else if (condition == WeatherManager.Condition.SUN) {
            // Gentle floating sunlit dust motes
            for (int i = 0; i < 24; i++) {
                py[i] -= pSpeed[i] * 0.014f * dt;
                px[i] += (float) Math.sin(elapsedSec * 0.8f + pPhase[i]) * 0.008f * dt;
                if (py[i] < -0.04f) py[i] = 0.72f;
            }
        }

        if (condition == WeatherManager.Condition.WIND || windy) {
            float speedMul = (condition == WeatherManager.Condition.WIND) ? 1.30f : 0.90f;
            for (int i = 0; i < WIND_COUNT; i++) {
                wx[i] += wSpeed[i] * speedMul * dt;
                if (wx[i] > 1.28f) wx[i] = -0.28f;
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
                0f, 0f, maxDim * 0.48f,
                new int[]{0x3EFDE68A, 0x1CF59E0B, 0x00F59E0B},
                new float[]{0f, 0.46f, 1f},
                Shader.TileMode.CLAMP);
        sunPaint.setShader(sunGradient);

        cloudGradient = new RadialGradient(
                0f, 0f, maxDim * 0.34f,
                new int[]{0x28CBD5E1, 0x1294A3B8, 0x0094A3B8},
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
            drawWind(canvas, w, h, 0.72f);
        }
    }

    private void drawRain(Canvas canvas, int w, int h) {
        float dx = (windy ? 12f : 5.5f);
        for (int i = 0; i < PARTICLE_COUNT; i++) {
            float x = px[i] * w;
            float y = py[i] * h;
            float len = 24f + pSize[i] * 18f;
            strokePaint.setStrokeWidth(1.3f + pSize[i] * 0.65f);
            strokePaint.setColor(Color.argb(pAlpha[i], 190, 224, 255));
            canvas.drawLine(x, y, x + dx, y + len, strokePaint);
        }
    }

    private void drawSnow(Canvas canvas, int w, int h) {
        for (int i = 0; i < PARTICLE_COUNT; i++) {
            float x = px[i] * w;
            float y = py[i] * h;
            boolean foreground = (i % 4 == 0);
            float r = foreground ? (3.2f + pSize[i] * 2.2f) : (1.7f + pSize[i] * 1.4f);
            int alpha = Math.min(110, pAlpha[i] + (foreground ? 26 : 12));
            fillPaint.setColor(Color.argb(alpha, 232, 242, 255));
            canvas.drawCircle(x, y, r, fillPaint);
        }
    }

    private void drawClouds(Canvas canvas, int w, int h) {
        for (int i = 0; i < CLOUD_COUNT; i++) {
            float x = cx[i] * w;
            float y = cy[i] * h;
            float scaleX = 1.55f * (cRadius[i] / 0.30f);
            float scaleY = 0.58f * (cRadius[i] / 0.30f);
            shaderMatrix.reset();
            shaderMatrix.setScale(scaleX, scaleY);
            shaderMatrix.postTranslate(x, y);
            cloudGradient.setLocalMatrix(shaderMatrix);
            canvas.drawRect(0, 0, w, h * 0.54f, cloudPaint);
        }
    }

    private void drawSun(Canvas canvas, int w, int h) {
        float pulse = 1.0f + 0.06f * (float) Math.sin(elapsedSec * 0.7f);
        shaderMatrix.reset();
        shaderMatrix.setScale(pulse, pulse);
        shaderMatrix.postTranslate(w * 0.88f, h * 0.06f);
        sunGradient.setLocalMatrix(shaderMatrix);
        canvas.drawRect(0, 0, w, h * 0.72f, sunPaint);

        // Three warm diagonal sunbeams
        strokePaint.setStrokeWidth(w * 0.062f);
        strokePaint.setColor(Color.argb(18, 253, 224, 138));
        canvas.drawLine(w * 0.94f, -h * 0.05f, w * 0.58f, h * 0.54f, strokePaint);
        strokePaint.setStrokeWidth(w * 0.042f);
        strokePaint.setColor(Color.argb(14, 253, 224, 138));
        canvas.drawLine(w * 0.82f, -h * 0.05f, w * 0.42f, h * 0.46f, strokePaint);
        strokePaint.setStrokeWidth(w * 0.028f);
        strokePaint.setColor(Color.argb(11, 253, 224, 138));
        canvas.drawLine(w * 0.72f, -h * 0.05f, w * 0.30f, h * 0.36f, strokePaint);

        // Floating golden sunlit motes
        for (int i = 0; i < 24; i++) {
            float twinkle = 0.45f + 0.55f * (float) Math.sin(elapsedSec * 1.1f + pPhase[i]);
            int a = (int) (36 * twinkle);
            fillPaint.setColor(Color.argb(a, 253, 230, 138));
            canvas.drawCircle(px[i] * w, py[i] * h, 1.3f + pSize[i] * 1.0f, fillPaint);
        }
    }

    private void drawStars(Canvas canvas, int w, int h) {
        for (int i = 0; i < 36; i++) {
            float x = px[i] * w;
            float y = py[i] * h * 0.48f;
            float twinkle = 0.45f + 0.55f * (float) Math.sin(elapsedSec * 1.35f + pPhase[i]);
            int alpha = (int) ((20 + pAlpha[i] * 0.85f) * twinkle);
            fillPaint.setColor(Color.argb(Math.min(96, alpha), 232, 238, 248));
            canvas.drawCircle(x, y, 1.1f + pSize[i] * 0.9f, fillPaint);
        }

        // Occasional gentle shooting star every 9 seconds
        float cycle = elapsedSec % 9.0f;
        if (cycle < 0.75f) {
            float t = cycle / 0.75f;
            float startX = w * 0.72f - t * w * 0.24f;
            float startY = h * 0.07f + t * h * 0.14f;
            float fade = (float) Math.sin(t * Math.PI);
            strokePaint.setStrokeWidth(2.0f);
            strokePaint.setColor(Color.argb((int) (90 * fade), 244, 243, 248));
            canvas.drawLine(startX, startY, startX + w * 0.055f, startY - h * 0.032f, strokePaint);
        }
    }

    private void drawWind(Canvas canvas, int w, int h, float alphaMul) {
        strokePaint.setStrokeWidth(1.8f);
        for (int i = 0; i < WIND_COUNT; i++) {
            float x = wx[i] * w;
            float y = wy[i] * h + (float) Math.sin(elapsedSec * 1.6f + i) * 7f;
            float len = wLen[i] * w;
            int a = Math.max(10, (int) (wAlpha[i] * alphaMul));
            strokePaint.setColor(Color.argb(a, 212, 222, 236));
            canvas.drawLine(x, y, x + len, y - 4f, strokePaint);
        }
    }
}
