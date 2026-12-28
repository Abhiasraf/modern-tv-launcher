package com.asraf.launcher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ComposeShader;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.provider.Settings;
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
    private static final long FRAME_DELAY_FAST_MS = 50L; // ~20 fps for smooth rain/snow/wind/storm without GPU backlog
    private static final long FRAME_DELAY_SLOW_MS = 100L; // ~10 fps for slow ambient sun/clouds/stars

    // High-Horizon Soft-Focus Overcast Diffusion (Combined Option 1 + 2)
    private float cloudDrift = 0f;

    private static final int FIREFLY_COUNT = 16;
    private final float[] ffX = new float[FIREFLY_COUNT];
    private final float[] ffY = new float[FIREFLY_COUNT];
    private final float[] ffVx = new float[FIREFLY_COUNT];
    private final float[] ffVy = new float[FIREFLY_COUNT];
    private final float[] ffAge = new float[FIREFLY_COUNT];
    private final float[] ffLife = new float[FIREFLY_COUNT];
    private final float[] ffPhase = new float[FIREFLY_COUNT];
    private final float[] ffPulseFreq = new float[FIREFLY_COUNT];
    private final float[] ffSize = new float[FIREFLY_COUNT];

    private final float[] px = new float[PARTICLE_COUNT];
    private final float[] py = new float[PARTICLE_COUNT];
    private final float[] pSpeed = new float[PARTICLE_COUNT];
    private final float[] pSize = new float[PARTICLE_COUNT];
    private final float[] pPhase = new float[PARTICLE_COUNT];

    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Paint rayPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Paint cloudFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Paint bitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
    private final Paint boltPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path wedgePath = new Path();
    private final Path windPath = new Path();
    private final Path moonPath = new Path();
    private final Path boltPath = new Path();
    private final Path cloudPath = new Path();
    private final RectF ovalF = new RectF();
    private final RectF dstRect = new RectF();
    private final Bitmap[] cloudBitmaps = new Bitmap[3];
    private int cachedCloudPaletteKey = Integer.MIN_VALUE;
    private Shader cachedSkyWashShader;
    private int cachedSkyWashKey = Integer.MIN_VALUE;
    private Bitmap sunCoronaBitmap;
    private Bitmap sunBodyBitmap;
    private Bitmap sunRimBitmap;
    private Bitmap sunWispBitmap;
    private int cachedSunPaletteKey = Integer.MIN_VALUE;
    private final Random random = new Random(42L);

    private WeatherManager.Condition condition = null;
    private boolean windy = false;
    private float cloudIntensity = 0.5f; // 0.0 (clear) .. 1.0 (heavy overcast), driven by real cloud_cover %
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

    private long getFrameDelayMs() {
        if (condition == WeatherManager.Condition.RAIN
                || condition == WeatherManager.Condition.STORM
                || condition == WeatherManager.Condition.SNOW
                || condition == WeatherManager.Condition.WIND) {
            return FRAME_DELAY_FAST_MS;
        }
        return FRAME_DELAY_SLOW_MS;
    }

    private final Runnable frameRunnable = new Runnable() {
        @Override
        public void run() {
            if (!active || !effectEnabled || condition == null) return;
            stepAnimation();
            invalidate();
            postDelayed(this, getFrameDelayMs());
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

        cloudFillPaint.setStyle(Paint.Style.FILL);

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
        for (int i = 0; i < FIREFLY_COUNT; i++) {
            spawnFirefly(i, true);
        }
    }

    private void spawnFirefly(int i, boolean staggerAge) {
        ffX[i] = 0.08f + random.nextFloat() * 0.84f;
        ffY[i] = 0.16f + random.nextFloat() * 0.72f;
        // Slow, lazy upward + sideways drift
        ffVx[i] = (random.nextFloat() - 0.5f) * 0.012f;
        ffVy[i] = -(0.004f + random.nextFloat() * 0.009f);
        ffLife[i] = 9.0f + random.nextFloat() * 8.0f;
        ffAge[i] = staggerAge ? random.nextFloat() * ffLife[i] : 0f;
        ffPhase[i] = random.nextFloat() * 6.283f;
        ffPulseFreq[i] = 0.45f + random.nextFloat() * 0.50f;
        ffSize[i] = random.nextFloat();
    }

    private static float smoothstep(float edge0, float edge1, float x) {
        float t = Math.max(0f, Math.min(1f, (x - edge0) / (edge1 - edge0)));
        return t * t * (3f - 2f * t);
    }

    public void setWeather(WeatherManager.Condition condition, boolean windy) {
        setWeather(condition, windy, -1);
    }

    public void setWeather(WeatherManager.Condition condition, boolean windy, int cloudCoverPct) {
        this.condition = condition;
        this.windy = windy;
        if (cloudCoverPct >= 0 && cloudCoverPct <= 100) {
            this.cloudIntensity = cloudCoverPct / 100f;
        } else if (condition == WeatherManager.Condition.STORM) {
            this.cloudIntensity = 1.0f;
        } else if (condition == WeatherManager.Condition.CLOUDY
                || condition == WeatherManager.Condition.RAIN
                || condition == WeatherManager.Condition.SNOW) {
            this.cloudIntensity = 0.78f;
        } else {
            this.cloudIntensity = 0.0f;
        }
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

    /** Temporarily yields GPU to D-pad focus/navigation animations for snappy input. */
    public void pauseBriefly(long ms) {
        if (!active || !effectEnabled || condition == null) return;
        removeCallbacks(frameRunnable);
        lastFrameMs = SystemClock.uptimeMillis() + ms;
        postDelayed(frameRunnable, ms);
    }

    private void restartLoopIfNeeded() {
        removeCallbacks(frameRunnable);
        if (active && effectEnabled && condition != null && !isReducedMotion()) {
            lastFrameMs = SystemClock.uptimeMillis();
            postDelayed(frameRunnable, getFrameDelayMs());
        }
    }

    private boolean isReducedMotion() {
        try {
            return Settings.Global.getFloat(
                    getContext().getContentResolver(),
                    Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f;
        } catch (Exception e) {
            return false;
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(frameRunnable);
        releaseCachedBitmaps();
        super.onDetachedFromWindow();
    }

    private void releaseCachedBitmaps() {
        for (int i = 0; i < cloudBitmaps.length; i++) {
            if (cloudBitmaps[i] != null) {
                cloudBitmaps[i].recycle();
                cloudBitmaps[i] = null;
            }
        }
        cachedCloudPaletteKey = Integer.MIN_VALUE;
        cachedSkyWashShader = null;
        cachedSkyWashKey = Integer.MIN_VALUE;
        if (sunCoronaBitmap != null) { sunCoronaBitmap.recycle(); sunCoronaBitmap = null; }
        if (sunBodyBitmap != null) { sunBodyBitmap.recycle(); sunBodyBitmap = null; }
        if (sunRimBitmap != null) { sunRimBitmap.recycle(); sunRimBitmap = null; }
        if (sunWispBitmap != null) { sunWispBitmap.recycle(); sunWispBitmap = null; }
        cachedSunPaletteKey = Integer.MIN_VALUE;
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
        float dt = Math.max(0f, Math.min(0.12f, (now - lastFrameMs) / 1000f));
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

        // Advance slow majestic volumetric cloud drift
        float cloudMul = (condition == WeatherManager.Condition.WIND || condition == WeatherManager.Condition.STORM) ? 2.2f : 1.0f;
        cloudDrift += 0.0065f * dt * cloudMul;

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
            stepFireflies(dt);
        }
        if (condition == WeatherManager.Condition.WIND) {
            stepFireflies(dt);
        }
    }

    private void stepFireflies(float dt) {
        for (int i = 0; i < FIREFLY_COUNT; i++) {
            ffAge[i] += dt;
            if (ffAge[i] >= ffLife[i]) {
                spawnFirefly(i, false);
                continue;
            }
            float p = ffPhase[i];
            // Gentle curved wander layered on top of slow base drift
            float wanderX = (float) Math.sin(elapsedSec * 0.52f + p) * 0.007f
                    + (float) Math.cos(elapsedSec * 0.29f + p * 1.7f) * 0.004f;
            float wanderY = (float) Math.cos(elapsedSec * 0.41f + p * 1.3f) * 0.005f;
            ffX[i] += (ffVx[i] + wanderX) * dt;
            ffY[i] += (ffVy[i] + wanderY) * dt;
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
        } else if (condition == WeatherManager.Condition.SUN
                || condition == WeatherManager.Condition.WIND) {
            drawDynamicSun(canvas, w, h, hour);
        }

        if (condition == WeatherManager.Condition.CLOUDY) {
            drawProminentClouds(canvas, w, h, night, Math.max(0.28f, cloudIntensity));
        } else if (condition == WeatherManager.Condition.STORM) {
            drawProminentClouds(canvas, w, h, true, Math.max(0.85f, cloudIntensity));
            drawRainLines(canvas, w, h, 11f, 20f, 12f, true);
            drawLightning(canvas, w, h);
        } else if (condition == WeatherManager.Condition.RAIN) {
            drawProminentClouds(canvas, w, h, night, Math.max(0.65f, cloudIntensity));
            drawRainLines(canvas, w, h, windy ? 9f : 6f, 18f, 10f, false);
        } else if (condition == WeatherManager.Condition.SNOW) {
            drawProminentClouds(canvas, w, h, night, Math.max(0.55f, cloudIntensity));
            drawSnow(canvas, w, h);
        } else if (condition == WeatherManager.Condition.WIND) {
            if (cloudIntensity >= 0.18f) {
                drawProminentClouds(canvas, w, h, night, cloudIntensity * 0.75f);
            }
            drawWind(canvas, w, h);
        } else if (cloudIntensity >= 0.18f) {
            // Mostly clear / scattered clouds: whisper-soft mist layered gently with sun or moon
            drawProminentClouds(canvas, w, h, night, cloudIntensity * 0.68f);
        }
    }

    private void ensureSunBitmaps(int rLimb, int gLimb, int bLimb,
                                  int rWarm, int gWarm, int bWarm,
                                  int rDeep, int gDeep, int bDeep) {
        int key = (rLimb << 16) ^ (gLimb << 8) ^ bLimb ^ (gWarm << 12) ^ (bWarm << 4);
        if (key == cachedSunPaletteKey && sunCoronaBitmap != null && sunBodyBitmap != null
                && sunRimBitmap != null && sunWispBitmap != null) {
            return;
        }
        cachedSunPaletteKey = key;

        // 1. Pre-baked outer atmospheric corona (256x256)
        if (sunCoronaBitmap == null) {
            sunCoronaBitmap = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888);
        } else {
            sunCoronaBitmap.eraseColor(0);
        }
        Canvas c = new Canvas(sunCoronaBitmap);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        p.setShader(new RadialGradient(
                128f, 128f, 128f,
                new int[]{
                        Color.argb(105, rLimb, gLimb, bLimb),
                        Color.argb(54, rWarm, gWarm, bWarm),
                        Color.argb(18, rDeep, gDeep, bDeep),
                        0x00000000
                },
                new float[]{0.30f, 0.50f, 0.74f, 1.0f},
                Shader.TileMode.CLAMP));
        c.drawCircle(128f, 128f, 128f, p);

        // 2. Pre-baked single feathered solar wisp (96x192)
        if (sunWispBitmap == null) {
            sunWispBitmap = Bitmap.createBitmap(96, 192, Bitmap.Config.ARGB_8888);
        } else {
            sunWispBitmap.eraseColor(0);
        }
        c.setBitmap(sunWispBitmap);
        Shader lengthGrad = new LinearGradient(
                0f, 0f, 0f, 192f,
                new int[]{
                        Color.argb(255, rLimb, gLimb, bLimb),
                        Color.argb(115, rWarm, gWarm, bWarm),
                        0x00000000
                },
                new float[]{0f, 0.48f, 1f},
                Shader.TileMode.CLAMP);
        Shader crossGrad = new LinearGradient(
                0f, 0f, 96f, 0f,
                new int[]{0x00FFFFFF, 0x44FFFFFF, 0xFFFFFFFF, 0x44FFFFFF, 0x00FFFFFF},
                new float[]{0f, 0.24f, 0.50f, 0.76f, 1f},
                Shader.TileMode.CLAMP);
        p.setShader(new ComposeShader(lengthGrad, crossGrad, PorterDuff.Mode.MULTIPLY));
        c.drawRect(0f, 0f, 96f, 192f, p);

        // 3. Pre-baked solar body disc (256x256)
        if (sunBodyBitmap == null) {
            sunBodyBitmap = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888);
        } else {
            sunBodyBitmap.eraseColor(0);
        }
        c.setBitmap(sunBodyBitmap);
        p.setShader(new RadialGradient(
                128f - 128f * 0.12f, 128f + 128f * 0.10f, 128f,
                new int[]{
                        Color.argb(235, 214, 134, 52),
                        Color.argb(242, 232, 162, 74),
                        Color.argb(248, rLimb, gLimb, bLimb),
                        Color.argb(0, rWarm, gWarm, bWarm)
                },
                new float[]{0f, 0.62f, 0.94f, 1.0f},
                Shader.TileMode.CLAMP));
        c.drawCircle(128f, 128f, 128f, p);

        // 4. Pre-baked luminous solar rim glow (256x256)
        if (sunRimBitmap == null) {
            sunRimBitmap = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888);
        } else {
            sunRimBitmap.eraseColor(0);
        }
        c.setBitmap(sunRimBitmap);
        p.setShader(new RadialGradient(
                128f, 128f, 128f,
                new int[]{
                        0x00000000,
                        Color.argb(88, 255, 224, 158),
                        Color.argb(42, rWarm, gWarm, bWarm),
                        0x00000000
                },
                new float[]{0.76f, 0.82f, 0.91f, 1.0f},
                Shader.TileMode.CLAMP));
        c.drawCircle(128f, 128f, 128f, p);
    }

    private void drawDynamicSun(Canvas canvas, int w, int h, float hour) {
        float dayT = Math.max(0f, Math.min(1f, (hour - 6.0f) / 13.5f));
        float arc = (float) Math.sin(dayT * Math.PI);
        float minD = Math.min(w, h);

        // Architectural bezel-cropped solar placement in the top-right corner (Design 1 composition)
        float sunX = w * 0.945f;
        float sunY = h * (0.145f - arc * 0.025f);
        float sunR = minD * 0.265f;
        float breathe = 1.0f + 0.022f * (float) Math.sin(elapsedSec * 0.55f);

        // Rich OLED-friendly molten gold palette (warmer amber near sunrise/sunset, champagne-gold midday)
        float golden = Math.max(0f, 1f - arc * 1.35f);
        int rLimb = 248;
        int gLimb = Math.round(206 - golden * 34);
        int bLimb = Math.round(126 - golden * 48);
        int rWarm = 224;
        int gWarm = Math.round(142 - golden * 28);
        int bWarm = Math.round(58 - golden * 24);
        int rDeep = 168;
        int gDeep = Math.round(84 - golden * 20);
        int bDeep = Math.round(26 - golden * 12);

        ensureSunBitmaps(rLimb, gLimb, bLimb, rWarm, gWarm, bWarm, rDeep, gDeep, bDeep);

        // 1. Wide outer atmospheric corona (pre-baked bitmap blit)
        float coronaR = sunR * 3.1f * breathe;
        bitmapPaint.setAlpha(255);
        dstRect.set(sunX - coronaR, sunY - coronaR, sunX + coronaR, sunY + coronaR);
        canvas.drawBitmap(sunCoronaBitmap, null, dstRect, bitmapPaint);

        // 2. Animated silky solar corona wisps (pre-baked feathered wisp bitmap blits)
        for (int i = 0; i < 10; i++) {
            float baseDeg = 102f + i * 17.5f;
            float swayDeg = (float) Math.sin(elapsedSec * (0.28f + (i % 3) * 0.09f) + i * 1.4f) * 6.5f;
            float angleDeg = baseDeg + swayDeg;
            float wispPulse = 0.62f + 0.38f * (float) Math.sin(elapsedSec * (0.48f + (i % 4) * 0.12f) + i * 1.9f);

            float len = sunR * (0.85f + (i % 3) * 0.28f) * (0.94f + 0.06f * wispPulse);
            float halfW = sunR * (0.24f + (i % 2) * 0.11f);
            int aPeak = Math.min(255, Math.round((34 + (i % 3) * 8) * wispPulse));

            bitmapPaint.setAlpha(aPeak);
            dstRect.set(-halfW, sunR * 0.85f, halfW, sunR + len);
            canvas.save();
            canvas.translate(sunX, sunY);
            canvas.rotate(angleDeg - 90f);
            canvas.drawBitmap(sunWispBitmap, null, dstRect, bitmapPaint);
            canvas.restore();
        }

        // 3. Luminous golden-amber solar body (pre-baked bitmap blit)
        float bodyR = sunR * 1.02f;
        bitmapPaint.setAlpha(255);
        dstRect.set(sunX - bodyR, sunY - bodyR, sunX + bodyR, sunY + bodyR);
        canvas.drawBitmap(sunBodyBitmap, null, dstRect, bitmapPaint);

        // 4. Soft breathing luminous solar rim glow (pre-baked bitmap blit)
        float rimPulse = 0.80f + 0.20f * (float) Math.sin(elapsedSec * 0.75f);
        float rimR = sunR * 1.24f;
        bitmapPaint.setAlpha(Math.round(255f * rimPulse));
        dstRect.set(sunX - rimR, sunY - rimR, sunX + rimR, sunY + rimR);
        canvas.drawBitmap(sunRimBitmap, null, dstRect, bitmapPaint);
        bitmapPaint.setAlpha(255);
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

            if (bright && tw > 0.50f) {
                float glintT = (tw - 0.50f) / 0.50f;
                glintT = glintT * glintT;
                float fl = r * (2.6f + glintT * 3.4f);
                strokePaint.setStrokeWidth(1.0f);
                strokePaint.setColor(Color.argb(Math.round(alpha * 0.62f * glintT), 244, 248, 255));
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
            strokePaint.setAlpha(255); // gradient alphas are absolute; don't inherit a leftover paint alpha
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
        fillPaint.setAlpha(255); // gradient alphas are absolute; don't inherit a leftover paint alpha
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

    /**
     * Sculpted, soft-focus Apple-Weather-style clouds confined strictly to the upper ~30% sky,
     * scaled dynamically by real Open-Meteo cloud_cover intensity (0..1):
     * - Draws a subtle atmospheric overcast horizon wash behind the top bar
     * - Draws 2..5 cohesive, flat-bottomed billowing cumulus cloud silhouettes (unified Path +
     *   top-lit silver -> slate LinearGradient + GPU BlurMaskFilter) drifting slowly across the top sky
     * - Zero overlapping circle rings, zero distraction behind the Watch Now cards
     */
    private void ensureCloudBitmaps(int paletteKey,
                                    int rTop, int gTop, int bTop,
                                    int rMid, int gMid, int bMid,
                                    int rBot, int gBot, int bBot) {
        if (paletteKey == cachedCloudPaletteKey && cloudBitmaps[0] != null) {
            return;
        }
        cachedCloudPaletteKey = paletteKey;

        // Pre-bake each sculpted cumulus variant into a compact 256x128 bitmap with the
        // BlurMaskFilter and top-lit gradient baked in once (avoids 6 live GPU blurs/frame).
        final int bmpW = 256;
        final int bmpH = 128;
        final float pad = 22f;
        final float cw = bmpW - pad * 2f;
        final float ch = (bmpH - pad * 2f) / 1.24f;
        final float cx = bmpW * 0.5f;
        final float baseY = pad + ch;

        cloudFillPaint.setMaskFilter(new BlurMaskFilter(11f, BlurMaskFilter.Blur.NORMAL));
        cloudFillPaint.setAlpha(255);
        cloudFillPaint.setShader(new LinearGradient(
                cx, baseY - ch * 0.95f,
                cx, baseY + ch * 0.28f,
                new int[]{
                        Color.argb(255, rTop, gTop, bTop),
                        Color.argb(158, rMid, gMid, bMid),
                        Color.argb(31, rBot, gBot, bBot),
                        0x00000000
                },
                new float[]{0f, 0.45f, 0.84f, 1f},
                Shader.TileMode.CLAMP));

        Canvas c = new Canvas();
        for (int v = 0; v < 3; v++) {
            if (cloudBitmaps[v] == null) {
                cloudBitmaps[v] = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888);
            } else {
                cloudBitmaps[v].eraseColor(0);
            }
            c.setBitmap(cloudBitmaps[v]);
            buildSculptedCloudPath(cloudPath, cx, baseY, cw, ch, v);
            c.drawPath(cloudPath, cloudFillPaint);
        }
        cloudFillPaint.setShader(null);
        cloudFillPaint.setMaskFilter(null);
    }

    private void drawProminentClouds(Canvas canvas, int w, int h, boolean night, float intensity) {
        float cov = Math.max(0.18f, Math.min(1.0f, intensity));
        boolean storm = (condition == WeatherManager.Condition.STORM);
        boolean rain = (condition == WeatherManager.Condition.RAIN);
        float heavy = smoothstep(0.55f, 1.0f, cov);

        // Top-lit cloud ridge & cool slate underbelly colors
        int rTop, gTop, bTop, rMid, gMid, bMid, rBot, gBot, bBot;
        if (storm) {
            rTop = 148; gTop = 166; bTop = 196;
            rMid = 72;  gMid = 88;  bMid = 118;
            rBot = 28;  gBot = 38;  bBot = 58;
        } else if (night) {
            rTop = 176; gTop = 196; bTop = 228;
            rMid = 82;  gMid = 102; bMid = 136;
            rBot = 26;  gBot = 38;  bBot = 62;
        } else if (rain) {
            rTop = 186; gTop = 200; bTop = 220;
            rMid = 96;  gMid = 112; bMid = 136;
            rBot = 38;  gBot = 48;  bBot = 66;
        } else {
            // Crisp daylight silver-white cloud tops over cool slate-blue underbellies
            rTop = Math.round(226 - heavy * 24); gTop = Math.round(234 - heavy * 22); bTop = Math.round(246 - heavy * 18);
            rMid = Math.round(126 - heavy * 22); gMid = Math.round(142 - heavy * 20); bMid = Math.round(166 - heavy * 18);
            rBot = 44; gBot = 56; bBot = 78;
        }

        int paletteKey = (rTop << 16) ^ (gTop << 8) ^ bTop ^ (rMid << 4) ^ (bBot << 2);

        // 1. Soft atmospheric overcast wash fading smoothly across the upper-to-mid sky (cached shader)
        float skyH = h * (0.48f + cov * 0.16f);
        int washTop = Math.min(255, Math.round((night ? 0.20f : 0.28f) * (0.55f + 0.45f * cov) * 255f));
        int skyWashKey = paletteKey ^ (washTop << 20) ^ (Math.round(skyH) << 2);
        if (cachedSkyWashShader == null || skyWashKey != cachedSkyWashKey) {
            cachedSkyWashKey = skyWashKey;
            cachedSkyWashShader = new LinearGradient(
                    0f, 0f, 0f, skyH,
                    new int[]{
                            Color.argb(washTop, rMid, gMid, bMid),
                            Color.argb(Math.round(washTop * 0.45f), rBot, gBot, bBot),
                            0x00000000
                    },
                    new float[]{0f, 0.55f, 1f},
                    Shader.TileMode.CLAMP);
        }
        fillPaint.setAlpha(255);
        fillPaint.setShader(cachedSkyWashShader);
        canvas.drawRect(0f, 0f, w, skyH, fillPaint);
        fillPaint.setShader(null);

        // 2. Unified soft-focus sculpted cumulus clouds (pre-baked blurred bitmaps)
        ensureCloudBitmaps(paletteKey, rTop, gTop, bTop, rMid, gMid, bMid, rBot, gBot, bBot);

        // Cloud definitions: {startX, baseY, widthFrac, heightFrac, speed, opacityWeight, variant}
        final float[][] clouds = new float[][]{
                {0.14f, 0.15f, 0.29f, 0.110f, 0.0085f, 0.92f, 0f}, // upper-left
                {0.62f, 0.13f, 0.33f, 0.118f, 0.0068f, 1.00f, 1f}, // upper-right
                {0.34f, 0.36f, 0.38f, 0.135f, 0.0054f, 0.62f, 2f}, // mid-left soft depth
                {0.82f, 0.44f, 0.36f, 0.130f, 0.0062f, 0.56f, 0f}, // mid-right soft depth
                {0.05f, 0.26f, 0.31f, 0.112f, 0.0076f, 0.78f, 1f}, // upper-mid drift
                {0.56f, 0.54f, 0.40f, 0.135f, 0.0046f, 0.46f, 2f}  // lower-mid distant veil
        };

        int activeCount = (cov < 0.30f) ? 2 : (cov < 0.55f ? 3 : 4);
        float speedMul = (storm || condition == WeatherManager.Condition.WIND) ? 2.0f : 1.0f;
        float baseOpacity = (night ? 0.38f : 0.48f) * (0.62f + 0.38f * cov);

        for (int i = 0; i < activeCount; i++) {
            float[] c = clouds[i];
            float cw = w * c[2] * (0.90f + cov * 0.18f);
            float ch = h * c[3] * (0.88f + cov * 0.22f);
            float span = w + cw * 1.4f;
            float cxPos = ((c[0] * span + elapsedSec * c[4] * speedMul * w) % span) - cw * 0.7f;
            float cyPos = h * c[1] + (float) Math.sin(elapsedSec * 0.25f + i * 1.6f) * h * 0.006f;

            // Map the padded 256x128 pre-baked bitmap back onto the exact cloud bounds
            float padX = cw * (22f / 212f);
            float padY = ch * (22f / 67.74f);
            dstRect.set(
                    cxPos - cw * 0.5f - padX,
                    cyPos - ch - padY,
                    cxPos + cw * 0.5f + padX,
                    cyPos + ch * 0.24f + padY);

            int aTop = Math.min(255, Math.round(baseOpacity * c[5] * 255f));
            bitmapPaint.setAlpha(aTop);
            canvas.drawBitmap(cloudBitmaps[(int) c[6]], null, dstRect, bitmapPaint);
        }
        bitmapPaint.setAlpha(255);
    }

    /**
     * Builds a cohesive, flat-bottomed billowing cumulus cloud silhouette as a single Path
     * (no overlapping internal stroke/gradient seams).
     */
    private void buildSculptedCloudPath(Path path, float cx, float baseY, float cw, float ch, int variant) {
        path.reset();
        float halfW = cw * 0.5f;
        // Flat soft cloud base
        ovalF.set(cx - halfW, baseY - ch * 0.34f, cx + halfW, baseY + ch * 0.24f);
        path.addOval(ovalF, Path.Direction.CW);

        if (variant == 0) {
            // Classic asymmetric cumulus: tall center-left dome + right shoulder + outer wisps
            ovalF.set(cx - cw * 0.30f, baseY - ch * 0.96f, cx + cw * 0.12f, baseY + ch * 0.08f);
            path.addOval(ovalF, Path.Direction.CW);
            ovalF.set(cx - cw * 0.04f, baseY - ch * 0.74f, cx + cw * 0.32f, baseY + ch * 0.12f);
            path.addOval(ovalF, Path.Direction.CW);
            ovalF.set(cx - cw * 0.44f, baseY - ch * 0.56f, cx - cw * 0.14f, baseY + ch * 0.14f);
            path.addOval(ovalF, Path.Direction.CW);
        } else if (variant == 1) {
            // Wide twin-peak bank
            ovalF.set(cx - cw * 0.14f, baseY - ch * 1.00f, cx + cw * 0.26f, baseY + ch * 0.08f);
            path.addOval(ovalF, Path.Direction.CW);
            ovalF.set(cx - cw * 0.36f, baseY - ch * 0.78f, cx + cw * 0.02f, baseY + ch * 0.12f);
            path.addOval(ovalF, Path.Direction.CW);
            ovalF.set(cx + cw * 0.12f, baseY - ch * 0.58f, cx + cw * 0.44f, baseY + ch * 0.14f);
            path.addOval(ovalF, Path.Direction.CW);
        } else {
            // Sleek elongated high-altitude cumulus
            ovalF.set(cx - cw * 0.22f, baseY - ch * 0.84f, cx + cw * 0.22f, baseY + ch * 0.10f);
            path.addOval(ovalF, Path.Direction.CW);
            ovalF.set(cx - cw * 0.42f, baseY - ch * 0.54f, cx - cw * 0.06f, baseY + ch * 0.14f);
            path.addOval(ovalF, Path.Direction.CW);
            ovalF.set(cx + cw * 0.08f, baseY - ch * 0.58f, cx + cw * 0.42f, baseY + ch * 0.14f);
            path.addOval(ovalF, Path.Direction.CW);
        }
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
        fillPaint.setColor(0x0CDBEAFE);
        canvas.drawRect(0f, h * 0.80f, w, h, fillPaint);

        for (int i = 0; i < 44; i++) {
            int depth = (i % 6 == 0) ? 2 : (i % 3 == 0 ? 1 : 0);
            float rad = (depth == 2) ? (3.2f + pSize[i] * 1.6f) : (depth == 1 ? (1.8f + pSize[i] * 0.9f) : (1.0f + pSize[i] * 0.5f));
            float sx = px[i] * w;
            float sy = py[i] * h;
            if (depth == 2) {
                fillPaint.setColor(0x28E2F0FF);
                canvas.drawCircle(sx, sy, rad * 1.4f, fillPaint);
                fillPaint.setColor(0x64F8FCFF);
                canvas.drawCircle(sx, sy, rad * 0.75f, fillPaint);
            } else {
                fillPaint.setColor(Color.argb(depth == 1 ? 86 : 46, 238, 246, 255));
                canvas.drawCircle(sx, sy, rad, fillPaint);
            }
        }
    }

    private void drawWind(Canvas canvas, int w, int h) {
        // Subtle curved translucent wind ribbons (no per-frame LinearGradient allocations)
        strokePaint.setStrokeWidth(1.4f);
        strokePaint.setShader(null);
        strokePaint.setColor(0x24E2F2E8);
        for (int i = 0; i < 14; i++) {
            float rx = px[i] * w;
            float ry = py[i] * h + (float) Math.sin(elapsedSec * 2.0f + pPhase[i]) * 12f;
            float len = w * (0.09f + pSize[i] * 0.06f);
            windPath.reset();
            windPath.moveTo(rx, ry);
            windPath.quadTo(rx + len * 0.5f, ry - 10f * (float) Math.sin(elapsedSec * 2.2f + i), rx + len, ry - 4f);
            canvas.drawPath(windPath, strokePaint);
        }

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
