package com.asraf.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;

import java.util.Calendar;
import java.util.Random;

/**
 * 1-1 living sky & weather engine matching the SylvaHero TV Launcher mockup:
 * - Time-of-day Sun Arc (sunrise left -> midday overhead -> golden sunset right) with feathered volumetric god-rays
 * - Astronomically accurate Lunar Phase Moon (waxing/waning crescent, quarter, gibbous, full) along nighttime arc
 * - 64 shiny twinkling stars with 4-point diamond sparkle glints + periodic shooting star
 * - Prominent sculpted multi-lobe drifting clouds (day & night lighting)
 * - Thunderstorm with driving rain + forked glowing lightning bolts + 3D forest flash callback
 * - 3-depth parallax snowfall + subtle icy horizon frost mist
 * - Curved translucent wind ribbons + swirling forest motes + 3D forest breeze callback
 */
public class WeatherEffectView extends View {

    public interface AtmosphereCallback {
        void onLightningFlash(float alpha);
        void onBreezeSway(float nx, float ny);
    }

    private static final int PARTICLE_COUNT = 72;
    private static final int CLOUD_COUNT = 5;
    private static final long FRAME_DELAY_MS = 33L; // ~30 fps

    private static final float[] RAY_OFFSETS = new float[]{-0.42f, -0.22f, -0.04f, 0.15f, 0.34f};
    private static final float[] RAY_SPREADS = new float[]{0.085f, 0.070f, 0.105f, 0.075f, 0.090f};
    private static final float[] RAY_ALPHAS = new float[]{0.075f, 0.062f, 0.100f, 0.062f, 0.075f};

    // Multi-lobe cloud definitions: {dx, dy, radiusScale}
    private static final float[][][] CLOUD_LOBES = new float[][][]{
            {{0f, 0f, 1.00f}, {-0.70f, 0.18f, 0.68f}, {0.72f, 0.14f, 0.75f}, {-1.25f, 0.28f, 0.48f}, {1.28f, 0.26f, 0.52f}},
            {{0f, 0f, 1.05f}, {-0.82f, 0.16f, 0.78f}, {0.80f, 0.20f, 0.72f}, {-1.45f, 0.30f, 0.50f}, {1.42f, 0.28f, 0.55f}},
            {{0f, 0f, 0.95f}, {-0.68f, 0.18f, 0.70f}, {0.68f, 0.18f, 0.66f}, {1.22f, 0.28f, 0.48f}},
            {{0f, 0f, 0.90f}, {-0.65f, 0.15f, 0.65f}, {0.68f, 0.16f, 0.62f}},
            {{0f, 0f, 0.96f}, {-0.72f, 0.14f, 0.68f}, {0.70f, 0.16f, 0.68f}}
    };

    private final float[] px = new float[PARTICLE_COUNT];
    private final float[] py = new float[PARTICLE_COUNT];
    private final float[] pSpeed = new float[PARTICLE_COUNT];
    private final float[] pSize = new float[PARTICLE_COUNT];
    private final float[] pPhase = new float[PARTICLE_COUNT];

    private final float[] cx = new float[]{0.08f, 0.44f, 0.78f, 0.24f, 0.66f};
    private final float[] cy = new float[]{0.12f, 0.09f, 0.16f, 0.23f, 0.25f};
    private final float[] cScale = new float[]{1.15f, 1.35f, 1.05f, 0.92f, 1.00f};
    private final float[] cSpeed = new float[]{0.0055f, 0.0040f, 0.0068f, 0.0085f, 0.0074f};

    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Paint rayPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Paint boltPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path wedgePath = new Path();
    private final Path windPath = new Path();
    private final Path moonPath = new Path();
    private final Path boltPath = new Path();
    private final RectF ovalF = new RectF();
    private final Random random = new Random(42L);

    private WeatherManager.Condition condition = null;
    private boolean windy = false;
    private boolean effectEnabled = true;
    private boolean active = false;
    private long lastFrameMs = 0L;
    private float elapsedSec = 0f;
    private float lastBreezeSec = 0f;

    // Storm lightning state
    private float lightningAlpha = 0f;
    private float nextLightningAt = 6.5f;
    private final float[] boltX = new float[9];
    private final float[] boltY = new float[9];
    private boolean hasBolt = false;

    private AtmosphereCallback callback;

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
        rayPaint.setStyle(Paint.Style.FILL);
        rayPaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SCREEN));

        boltPaint.setStyle(Paint.Style.STROKE);
        boltPaint.setStrokeCap(Paint.Cap.ROUND);
        boltPaint.setStrokeJoin(Paint.Join.ROUND);

        initParticles();
    }

    public void setAtmosphereCallback(AtmosphereCallback cb) {
        this.callback = cb;
    }

    private void initParticles() {
        for (int i = 0; i < PARTICLE_COUNT; i++) {
            px[i] = random.nextFloat();
            py[i] = random.nextFloat();
            pSpeed[i] = 0.45f + random.nextFloat() * 0.90f;
            pSize[i] = 0.6f + random.nextFloat() * 1.4f;
            pPhase[i] = random.nextFloat() * 6.283f;
        }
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

    private static float getCurrentHourFloat() {
        Calendar cal = Calendar.getInstance();
        return cal.get(Calendar.HOUR_OF_DAY) + cal.get(Calendar.MINUTE) / 60f;
    }

    private boolean isNight(float hour) {
        return condition == WeatherManager.Condition.CLEAR_NIGHT || hour < 6.0f || hour >= 19.5f;
    }

    private void stepAnimation() {
        long now = SystemClock.uptimeMillis();
        float dt = Math.min(0.08f, (now - lastFrameMs) / 1000f);
        lastFrameMs = now;
        elapsedSec += dt;

        // Autonomous 3D forest breeze sway during Wind / Storm / Rain / Snow
        if (callback != null && (condition == WeatherManager.Condition.WIND
                || condition == WeatherManager.Condition.STORM
                || condition == WeatherManager.Condition.RAIN
                || condition == WeatherManager.Condition.SNOW
                || windy) && (elapsedSec - lastBreezeSec) > 0.12f) {
            lastBreezeSec = elapsedSec;
            boolean strong = (condition == WeatherManager.Condition.WIND || condition == WeatherManager.Condition.STORM);
            float gust = strong ? 0.34f : 0.12f;
            float freq = (condition == WeatherManager.Condition.WIND) ? 1.7f : (condition == WeatherManager.Condition.STORM ? 2.1f : 0.75f);
            float swayX = 0.50f + (float) Math.sin(elapsedSec * freq) * gust
                    + (float) Math.sin(elapsedSec * freq * 2.3f) * (gust * 0.28f);
            float swayY = 0.45f + (float) Math.cos(elapsedSec * 0.8f) * 0.07f;
            callback.onBreezeSway(swayX, swayY);
        }

        // Advance clouds
        float cloudMul = (condition == WeatherManager.Condition.WIND || condition == WeatherManager.Condition.STORM) ? 2.4f : 1.0f;
        for (int i = 0; i < CLOUD_COUNT; i++) {
            cx[i] += cSpeed[i] * dt * cloudMul;
            if (cx[i] > 1.32f) cx[i] = -0.32f;
        }

        if (condition == WeatherManager.Condition.STORM) {
            for (int i = 0; i < PARTICLE_COUNT; i++) {
                py[i] += pSpeed[i] * 0.84f * dt;
                px[i] += pSpeed[i] * 0.19f * dt;
                if (py[i] > 1.06f) { py[i] = -0.06f; px[i] = random.nextFloat(); }
                if (px[i] > 1.06f) px[i] -= 1.06f;
            }
            if (elapsedSec >= nextLightningAt && getWidth() > 0 && getHeight() > 0) {
                triggerLightning(getWidth(), getHeight());
            }
            if (lightningAlpha > 0.01f) {
                lightningAlpha *= 0.78f;
                if (callback != null) callback.onLightningFlash(lightningAlpha > 0.02f ? lightningAlpha : 0f);
                if (lightningAlpha <= 0.01f) lightningAlpha = 0f;
            }
        } else if (condition == WeatherManager.Condition.RAIN) {
            float drift = windy ? 0.16f : 0.08f;
            for (int i = 0; i < PARTICLE_COUNT; i++) {
                py[i] += pSpeed[i] * 0.62f * dt;
                px[i] += pSpeed[i] * drift * dt;
                if (py[i] > 1.06f) { py[i] = -0.06f; px[i] = random.nextFloat(); }
                if (px[i] > 1.06f) px[i] -= 1.06f;
            }
        } else if (condition == WeatherManager.Condition.SNOW) {
            for (int i = 0; i < PARTICLE_COUNT; i++) {
                int depth = (i % 6 == 0) ? 2 : (i % 3 == 0 ? 1 : 0);
                float vy = (depth == 2) ? 0.125f : (depth == 1 ? 0.078f : 0.042f);
                py[i] += pSpeed[i] * vy * dt;
                px[i] += ((float) Math.sin(elapsedSec * (0.9f + depth * 0.3f) + pPhase[i]) * (0.015f + depth * 0.012f) + 0.012f) * dt;
                if (py[i] > 1.04f) { py[i] = -0.04f; px[i] = random.nextFloat(); }
                if (px[i] > 1.04f) px[i] -= 1.04f;
                if (px[i] < -0.04f) px[i] += 1.04f;
            }
        } else if (condition == WeatherManager.Condition.WIND) {
            for (int i = 0; i < 52; i++) {
                px[i] += pSpeed[i] * (i < 24 ? 0.44f : 0.34f) * dt;
                if (i >= 24) {
                    py[i] += (float) Math.sin(elapsedSec * 2.8f + pPhase[i]) * 0.085f * dt;
                }
                if (px[i] > 1.24f) {
                    px[i] = -0.24f;
                    py[i] = 0.08f + random.nextFloat() * 0.80f;
                }
            }
        } else if (condition == WeatherManager.Condition.SUN) {
            for (int i = 0; i < 30; i++) {
                py[i] -= pSpeed[i] * 0.014f * dt;
                px[i] += (float) Math.sin(elapsedSec * 0.7f + pPhase[i]) * 0.006f * dt;
                if (py[i] < -0.04f) py[i] = 0.78f;
            }
        }
    }

    private void triggerLightning(int w, int h) {
        lightningAlpha = 1.0f;
        nextLightningAt = elapsedSec + 9.0f + random.nextFloat() * 9.0f;
        float bx = w * (0.20f + random.nextFloat() * 0.60f);
        float by = 0f;
        boltX[0] = bx;
        boltY[0] = by;
        for (int s = 1; s < boltX.length; s++) {
            bx += (random.nextFloat() * 2f - 1f) * w * 0.042f;
            by += h * (0.045f + random.nextFloat() * 0.045f);
            boltX[s] = bx;
            boltY[s] = by;
        }
        hasBolt = true;
        if (callback != null) callback.onLightningFlash(lightningAlpha);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (!effectEnabled || condition == null) return;
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        float hour = getCurrentHourFloat();
        boolean night = isNight(hour);

        if (night) {
            drawNightSky(canvas, w, h, hour,
                    condition != WeatherManager.Condition.RAIN
                            && condition != WeatherManager.Condition.STORM
                            && condition != WeatherManager.Condition.SNOW);
        } else if (condition == WeatherManager.Condition.SUN || condition == WeatherManager.Condition.WIND) {
            drawDynamicSun(canvas, w, h, hour);
        }

        if (condition == WeatherManager.Condition.CLOUDY) {
            drawProminentClouds(canvas, w, h, night, 0.80f);
        } else if (condition == WeatherManager.Condition.STORM) {
            drawProminentClouds(canvas, w, h, true, 0.85f);
            drawRainLines(canvas, w, h, 11f, 20f, 12f, true);
            drawLightning(canvas, w, h);
        } else if (condition == WeatherManager.Condition.RAIN) {
            drawProminentClouds(canvas, w, h, night, 0.65f);
            drawRainLines(canvas, w, h, windy ? 9f : 6f, 18f, 10f, false);
        } else if (condition == WeatherManager.Condition.SNOW) {
            drawProminentClouds(canvas, w, h, night, 0.55f);
            drawSnow(canvas, w, h);
        } else if (condition == WeatherManager.Condition.WIND) {
            drawProminentClouds(canvas, w, h, night, 0.45f);
            drawWind(canvas, w, h);
        }
    }

    private void drawDynamicSun(Canvas canvas, int w, int h, float hour) {
        float dayT = Math.max(0f, Math.min(1f, (hour - 6.0f) / 13.5f));
        float sunX = w * (0.08f + dayT * 0.84f);
        float arc = (float) Math.sin(dayT * Math.PI);
        float sunY = h * (0.24f - arc * 0.28f);
        float maxD = Math.max(w, h);
        float pulse = 1.0f + 0.04f * (float) Math.sin(elapsedSec * 0.65f);

        float goldenFactor = Math.max(0f, 1f - arc * 1.45f);
        int rC = 254;
        int gC = Math.round(244 - goldenFactor * 52);
        int bC = Math.round(206 - goldenFactor * 96);

        // 1. Warm atmospheric sun bloom (subtle)
        fillPaint.setShader(new RadialGradient(
                sunX, sunY, maxD * 0.50f * pulse,
                new int[]{
                        Color.argb(54, rC, gC, bC),
                        Color.argb(24, rC, Math.round(gC * 0.92f), Math.round(bC * 0.72f)),
                        Color.argb(6, 245, 158, 11),
                        0x00F59E0B
                },
                new float[]{0f, 0.28f, 0.65f, 1f},
                Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, w, h, fillPaint);
        fillPaint.setShader(null);

        // 2. Feathered conical crepuscular god-rays aimed downward toward center forest
        float baseAngle = (float) Math.atan2(h * 0.78f - sunY, w * 0.50f - sunX);
        for (int s = 0; s < RAY_OFFSETS.length; s++) {
            float sway = (float) Math.sin(elapsedSec * 0.32f + s * 1.3f) * 0.020f;
            float breathe = 0.78f + 0.22f * (float) Math.sin(elapsedSec * 0.52f + s * 1.7f);
            float a = baseAngle + RAY_OFFSETS[s] + sway;
            float len = maxD * (0.82f + (s % 2) * 0.12f);
            float gx = sunX + (float) Math.cos(a) * len;
            float gy = sunY + (float) Math.sin(a) * len;

            for (int k = 0; k < 3; k++) {
                float sp = RAY_SPREADS[s] * (1.0f - k * 0.28f);
                float al = RAY_ALPHAS[s] * breathe * (k == 0 ? 0.32f : (k == 1 ? 0.42f : 0.48f));
                int a0 = Math.min(255, Math.round(al * 255f));
                int a1 = Math.min(255, Math.round(al * 0.46f * 255f));
                rayPaint.setShader(new LinearGradient(
                        sunX, sunY, gx, gy,
                        new int[]{
                                Color.argb(a0, rC, gC, bC),
                                Color.argb(a1, rC, Math.round(gC * 0.94f), Math.round(bC * 0.78f)),
                                0x00FDE047
                        },
                        new float[]{0f, 0.48f, 1f},
                        Shader.TileMode.CLAMP));

                wedgePath.reset();
                wedgePath.moveTo(sunX, sunY);
                wedgePath.lineTo(sunX + (float) Math.cos(a - sp) * len, sunY + (float) Math.sin(a - sp) * len);
                wedgePath.lineTo(sunX + (float) Math.cos(a + sp) * len, sunY + (float) Math.sin(a + sp) * len);
                wedgePath.close();
                canvas.drawPath(wedgePath, rayPaint);
            }
        }
        rayPaint.setShader(null);

        // 3. Sunlit floating golden dust motes
        for (int i = 0; i < 20; i++) {
            float tw = 0.45f + 0.55f * (float) Math.sin(elapsedSec * 1.1f + pPhase[i]);
            fillPaint.setColor(Color.argb(Math.round(40 * tw), rC, gC, bC));
            canvas.drawCircle(px[i] * w, py[i] * h, 1.1f + pSize[i] * 0.9f, fillPaint);
        }
    }

    private void drawNightSky(Canvas canvas, int w, int h, float hour, boolean showMoon) {
        // 1. 64 shiny twinkling stars with 4-point diamond glints on brightest stars
        for (int i = 0; i < 64; i++) {
            float sx = px[i] * w;
            float sy = py[i] * h * 0.54f;
            float rawSin = 0.5f + 0.5f * (float) Math.sin(elapsedSec * (1.2f + (i % 4) * 0.45f) + pPhase[i]);
            float tw = 0.35f + 0.65f * (float) Math.pow(rawSin, 1.6);
            boolean bright = (i < 12);
            float r = bright ? (1.8f + pSize[i] * 1.0f) : (0.9f + pSize[i] * 0.75f);
            int alpha = Math.min(255, Math.round((bright ? (0.30f + 0.46f * tw) : (0.14f + 0.36f * tw)) * 255f));
            fillPaint.setColor((i % 5 == 0)
                    ? Color.argb(alpha, 219, 234, 254)
                    : Color.argb(alpha, 255, 252, 240));
            canvas.drawCircle(sx, sy, r, fillPaint);

            if (bright && tw > 0.55f) {
                float fl = r * (3.4f + tw * 2.6f);
                strokePaint.setStrokeWidth(1.0f);
                strokePaint.setColor(Color.argb(Math.round(alpha * 0.62f), 244, 248, 255));
                canvas.drawLine(sx - fl, sy, sx + fl, sy, strokePaint);
                canvas.drawLine(sx, sy - fl, sx, sy + fl, strokePaint);
            }
        }

        // 2. Periodic shooting star
        float cyc = elapsedSec % 8.5f;
        if (cyc < 0.75f) {
            float u = cyc / 0.75f;
            float sx2 = w * 0.76f - u * w * 0.28f;
            float sy2 = h * 0.06f + u * h * 0.15f;
            float fade = (float) Math.sin(u * Math.PI);
            strokePaint.setStrokeWidth(2.2f);
            strokePaint.setShader(new LinearGradient(
                    sx2, sy2, sx2 + w * 0.075f, sy2 - h * 0.042f,
                    Color.argb(Math.round(218 * fade), 255, 255, 255),
                    0x00BAE6FD,
                    Shader.TileMode.CLAMP));
            canvas.drawLine(sx2, sy2, sx2 + w * 0.075f, sy2 - h * 0.042f, strokePaint);
            strokePaint.setShader(null);
        }

        if (!showMoon) return;

        // 3. Real Astronomical Lunar Phase Moon moving across nighttime arc
        float nightH = (hour >= 19.5f) ? (hour - 19.5f) : (hour + 4.5f);
        float nightT = Math.max(0f, Math.min(1f, nightH / 10.5f));
        float mx = w * (0.14f + nightT * 0.72f);
        float my = h * (0.20f - (float) Math.sin(nightT * Math.PI) * 0.09f);
        float mr = Math.min(w, h) * 0.036f;

        double phase = WeatherManager.getMoonPhase();
        float illum = (float) (0.5 * (1.0 - Math.cos(phase * Math.PI * 2.0)));

        // Moonlit atmospheric halo
        fillPaint.setShader(new RadialGradient(
                mx, my, mr * (4.6f + illum * 2.8f),
                new int[]{
                        Color.argb(Math.round((0.08f + 0.18f * illum) * 255f), 226, 238, 255),
                        Color.argb(Math.round((0.03f + 0.07f * illum) * 255f), 186, 214, 255),
                        0x0094B8F0
                },
                new float[]{0f, 0.35f, 1f},
                Shader.TileMode.CLAMP));
        canvas.drawCircle(mx, my, mr * 9f, fillPaint);
        fillPaint.setShader(null);

        // Clip to circular moon disc
        canvas.save();
        moonPath.reset();
        moonPath.addCircle(mx, my, mr, Path.Direction.CW);
        canvas.clipPath(moonPath);

        // Earthshine base
        fillPaint.setColor(0x8C121A28);
        canvas.drawCircle(mx, my, mr, fillPaint);

        // Accurate illuminated crescent / quarter / gibbous / full shape
        boolean waxing = phase <= 0.5;
        float k = (float) Math.cos(phase * Math.PI * 2.0); // +1 new, 0 quarter, -1 full
        float absK = Math.abs(k);
        fillPaint.setColor(0xFFF6F4EA);

        ovalF.set(mx - mr, my - mr, mx + mr, my + mr);
        if (waxing) {
            // Right half lit base
            canvas.drawArc(ovalF, -90f, 180f, true, fillPaint);
            ovalF.set(mx - absK * mr, my - mr, mx + absK * mr, my + mr);
            if (k < 0f) {
                // Waxing gibbous: add left ellipse
                canvas.drawOval(ovalF, fillPaint);
            } else {
                // Waxing crescent: carve out shadow ellipse
                fillPaint.setColor(0xFF121A28);
                canvas.drawOval(ovalF, fillPaint);
            }
        } else {
            // Left half lit base
            canvas.drawArc(ovalF, 90f, 180f, true, fillPaint);
            ovalF.set(mx - absK * mr, my - mr, mx + absK * mr, my + mr);
            if (k < 0f) {
                // Waning gibbous: add right ellipse
                canvas.drawOval(ovalF, fillPaint);
            } else {
                // Waning crescent: carve out shadow ellipse
                fillPaint.setColor(0xFF121A28);
                canvas.drawOval(ovalF, fillPaint);
            }
        }

        // Subtle lunar maria
        fillPaint.setColor(0x2494A3B8);
        canvas.drawCircle(mx - mr * 0.22f, my - mr * 0.15f, mr * 0.30f, fillPaint);
        canvas.drawCircle(mx + mr * 0.18f, my + mr * 0.20f, mr * 0.24f, fillPaint);
        canvas.restore();
    }

    private void drawProminentClouds(Canvas canvas, int w, int h, boolean night, float densityMul) {
        float baseR = Math.min(w, h) * 0.095f;
        for (int i = 0; i < CLOUD_COUNT; i++) {
            float x = cx[i] * w;
            float y = cy[i] * h;
            float sc = cScale[i] * baseR;
            float[][] lobes = CLOUD_LOBES[i];
            for (float[] lb : lobes) {
                float lx = x + lb[0] * sc;
                float ly = y + lb[1] * sc;
                float lr = lb[2] * sc * 1.18f;
                int aTop = Math.min(255, Math.round((night ? 0.10f : 0.14f) * densityMul * 255f));
                int aMid = Math.min(255, Math.round((night ? 0.045f : 0.065f) * densityMul * 255f));
                fillPaint.setShader(new RadialGradient(
                        lx, ly - lr * 0.22f, lr,
                        night
                                ? new int[]{Color.argb(aTop, 186, 206, 230), Color.argb(aMid, 110, 134, 162), 0x003C4C62}
                                : new int[]{Color.argb(aTop, 236, 242, 248), Color.argb(aMid, 196, 208, 222), 0x0094A3B8},
                        new float[]{0f, 0.52f, 1f},
                        Shader.TileMode.CLAMP));
                canvas.drawCircle(lx, ly, lr, fillPaint);
            }
        }
        fillPaint.setShader(null);
    }

    private void drawRainLines(Canvas canvas, int w, int h, float dx, float baseLen, float varLen, boolean storm) {
        int count = storm ? 46 : 36;
        for (int i = 0; i < count; i++) {
            float x = px[i] * w;
            float y = py[i] * h;
            float len = baseLen + pSize[i] * varLen;
            int alpha = Math.min(255, Math.round(((storm ? 0.10f : 0.085f) + (i % 5) * 0.020f) * 255f));
            strokePaint.setStrokeWidth(0.85f + pSize[i] * 0.32f);
            strokePaint.setColor(Color.argb(alpha, 198, 226, 255));
            canvas.drawLine(x, y, x + dx, y + len, strokePaint);
        }
    }

    private void drawLightning(Canvas canvas, int w, int h) {
        if (lightningAlpha <= 0.01f) return;
        fillPaint.setColor(Color.argb(Math.round(lightningAlpha * 24f), 212, 230, 255));
        canvas.drawRect(0, 0, w, h, fillPaint);

        if (hasBolt) {
            boltPath.reset();
            boltPath.moveTo(boltX[0], boltY[0]);
            for (int i = 1; i < boltX.length; i++) {
                boltPath.lineTo(boltX[i], boltY[i]);
            }
            // Soft distant blue-white glow
            boltPaint.setStrokeWidth(4.5f);
            boltPaint.setColor(Color.argb(Math.round(lightningAlpha * 42f), 147, 197, 253));
            canvas.drawPath(boltPath, boltPaint);
            // Subtle crisp core
            boltPaint.setStrokeWidth(1.6f);
            boltPaint.setColor(Color.argb(Math.round(lightningAlpha * 128f), 240, 248, 255));
            canvas.drawPath(boltPath, boltPaint);
        }
    }

    private void drawSnow(Canvas canvas, int w, int h) {
        // Subtle icy horizon frost mist
        fillPaint.setShader(new LinearGradient(
                0f, h * 0.76f, 0f, h,
                0x00DBEAFE, 0x14DBEAFE, Shader.TileMode.CLAMP));
        canvas.drawRect(0f, h * 0.76f, w, h, fillPaint);
        fillPaint.setShader(null);

        for (int i = 0; i < 44; i++) {
            int depth = (i % 6 == 0) ? 2 : (i % 3 == 0 ? 1 : 0);
            float rad = (depth == 2) ? (3.2f + pSize[i] * 1.6f) : (depth == 1 ? (1.8f + pSize[i] * 0.9f) : (1.0f + pSize[i] * 0.5f));
            float sx = px[i] * w;
            float sy = py[i] * h;
            if (depth == 2) {
                fillPaint.setShader(new RadialGradient(
                        sx, sy, rad * 1.4f,
                        new int[]{0x68F8FCFF, 0x30E2F0FF, 0x00E2F0FF},
                        new float[]{0f, 0.55f, 1f},
                        Shader.TileMode.CLAMP));
                canvas.drawCircle(sx, sy, rad * 1.4f, fillPaint);
                fillPaint.setShader(null);
            } else {
                fillPaint.setColor(Color.argb(depth == 1 ? 86 : 46, 238, 246, 255));
                canvas.drawCircle(sx, sy, rad, fillPaint);
            }
        }
    }

    private void drawWind(Canvas canvas, int w, int h) {
        // Subtle curved translucent wind ribbons
        strokePaint.setStrokeWidth(1.4f);
        for (int i = 0; i < 14; i++) {
            float rx = px[i] * w;
            float ry = py[i] * h + (float) Math.sin(elapsedSec * 2.0f + pPhase[i]) * 12f;
            float len = w * (0.09f + pSize[i] * 0.06f);
            strokePaint.setShader(new LinearGradient(
                    rx, ry, rx + len, ry,
                    new int[]{0x00E2F2E8, 0x26E2F2E8, 0x00E2F2E8},
                    new float[]{0f, 0.45f, 1f},
                    Shader.TileMode.CLAMP));
            windPath.reset();
            windPath.moveTo(rx, ry);
            windPath.quadTo(rx + len * 0.5f, ry - 10f * (float) Math.sin(elapsedSec * 2.2f + i), rx + len, ry - 4f);
            canvas.drawPath(windPath, strokePaint);
        }
        strokePaint.setShader(null);

        // Gentle swirling wind-carried motes
        fillPaint.setColor(0x34D9F99D);
        for (int j = 24; j < 40; j++) {
            float mx = px[j] * w;
            float my = py[j] * h;
            canvas.save();
            canvas.rotate((float) Math.toDegrees(Math.sin(elapsedSec * 3.0f + j)), mx, my);
            ovalF.set(mx - (2.2f + pSize[j] * 0.8f), my - (1.1f + pSize[j] * 0.35f),
                    mx + (2.2f + pSize[j] * 0.8f), my + (1.1f + pSize[j] * 0.35f));
            canvas.drawOval(ovalF, fillPaint);
            canvas.restore();
        }
    }
}
