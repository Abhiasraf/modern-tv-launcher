package com.asraf.launcher;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.Random;

/**
 * Cozy OLED Fireplace screensaver with procedural flickering flames, glowing ember bed,
 * rising sparks, and a subtle burn-in-safe drifting clock. Dismissed by any key press.
 */
public class FireplaceScreensaverDialog extends Dialog {

    private static final Typeface TF_LIGHT = Typeface.create("sans-serif-light", Typeface.NORMAL);
    private static final Typeface TF_REGULAR = Typeface.create("sans-serif", Typeface.NORMAL);
    private static final long DRIFT_INTERVAL_MS = 45000L;

    private final LauncherPrefs prefs;
    private final WeatherManager.WeatherData weather;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Random random = new Random();

    private FireplaceView fireView;
    private LinearLayout clockBlock;
    private TextView timeView;
    private TextView infoView;

    private final Runnable tickRunnable = new Runnable() {
        @Override
        public void run() {
            updateClockText();
            long delay = 60000L - (System.currentTimeMillis() % 60000L) + 50L;
            handler.postDelayed(this, delay);
        }
    };

    private final Runnable driftRunnable = new Runnable() {
        @Override
        public void run() {
            float tx = (random.nextFloat() * 2f - 1f) * dp(48);
            float ty = (random.nextFloat() * 2f - 1f) * dp(20);
            clockBlock.animate().translationX(tx).translationY(ty).setDuration(1500).start();
            handler.postDelayed(this, DRIFT_INTERVAL_MS);
        }
    };

    public FireplaceScreensaverDialog(Context context, LauncherPrefs prefs, WeatherManager.WeatherData weather) {
        super(context, android.R.style.Theme_DeviceDefault_NoActionBar);
        this.prefs = prefs;
        this.weather = weather;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(Window.FEATURE_NO_TITLE);

        FrameLayout root = new FrameLayout(getContext());
        root.setBackgroundColor(Color.BLACK);

        fireView = new FireplaceView(getContext());
        root.addView(fireView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Subtle warm corner clock
        clockBlock = new LinearLayout(getContext());
        clockBlock.setOrientation(LinearLayout.VERTICAL);
        clockBlock.setGravity(Gravity.END);

        timeView = new TextView(getContext());
        timeView.setTextColor(0x66FDE68A);
        timeView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 32);
        timeView.setTypeface(TF_LIGHT);
        clockBlock.addView(timeView);

        infoView = new TextView(getContext());
        infoView.setTextColor(0x4DFDBA74);
        infoView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        infoView.setLetterSpacing(0.10f);
        infoView.setTypeface(TF_REGULAR);
        clockBlock.addView(infoView);

        FrameLayout.LayoutParams cbLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cbLp.gravity = Gravity.TOP | Gravity.END;
        cbLp.topMargin = dp(32);
        cbLp.rightMargin = dp(48);
        root.addView(clockBlock, cbLp);

        setContentView(root);

        Window window = getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.BLACK));
            window.setLayout(WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT);
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }

        updateClockText();
        handler.postDelayed(tickRunnable, 60000L - (System.currentTimeMillis() % 60000L) + 50L);
        handler.postDelayed(driftRunnable, DRIFT_INTERVAL_MS);
    }

    @Override
    protected void onStop() {
        handler.removeCallbacksAndMessages(null);
        if (fireView != null) fireView.stop();
        super.onStop();
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (event.getAction() == KeyEvent.ACTION_DOWN) {
            dismiss();
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (event.getAction() == MotionEvent.ACTION_DOWN) {
            dismiss();
            return true;
        }
        return super.onTouchEvent(event);
    }

    private void updateClockText() {
        Locale locale = Locale.getDefault();
        int clockMode = prefs.getClockMode();
        boolean is24Hour = (clockMode == LauncherPrefs.CLOCK_24H)
                || (clockMode == LauncherPrefs.CLOCK_AUTO && DateFormat.is24HourFormat(getContext()));
        Date now = new Date();
        timeView.setText(new SimpleDateFormat(is24Hour ? "HH:mm" : "h:mm a", locale).format(now));
        String dateStr = new SimpleDateFormat("EEE, MMM d", locale).format(now).toUpperCase(locale);
        if (weather != null && prefs.isShowWeather()) {
            dateStr += "  ·  " + weather.getSymbol() + " " + weather.formatTemp(prefs.isUseFahrenheit());
            if (!TextUtils.isEmpty(weather.city)) {
                dateStr += " " + weather.city;
            }
        }
        infoView.setText(dateStr);
    }

    private int dp(int value) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value, getContext().getResources().getDisplayMetrics()));
    }

    /**
     * Smooth ~30fps procedural fireplace canvas with layered flame tongues, glowing logs, and sparks.
     */
    private static class FireplaceView extends View {
        private static final int FLAME_COUNT = 26;
        private static final int SPARK_COUNT = 34;
        private static final int EMBER_COUNT = 18;
        private static final long FRAME_MS = 33L;

        private final float[] fx = new float[FLAME_COUNT];
        private final float[] fHeight = new float[FLAME_COUNT];
        private final float[] fWidth = new float[FLAME_COUNT];
        private final float[] fSpeed = new float[FLAME_COUNT];
        private final float[] fPhase = new float[FLAME_COUNT];
        private final int[] fLayer = new int[FLAME_COUNT]; // 0=outer red, 1=mid orange, 2=inner yellow

        private final float[] sx = new float[SPARK_COUNT];
        private final float[] sy = new float[SPARK_COUNT];
        private final float[] sSpeed = new float[SPARK_COUNT];
        private final float[] sPhase = new float[SPARK_COUNT];
        private final float[] sSize = new float[SPARK_COUNT];

        private final float[] ex = new float[EMBER_COUNT];
        private final float[] ey = new float[EMBER_COUNT];
        private final float[] ePhase = new float[EMBER_COUNT];

        private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint flamePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint sparkPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint logPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint logEdgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path flamePath = new Path();
        private final Matrix matrix = new Matrix();

        private RadialGradient hearthGlow;
        private RadialGradient bedGlow;
        private int cachedW = -1;
        private int cachedH = -1;

        private float time = 0f;
        private long lastMs = SystemClock.uptimeMillis();
        private boolean running = true;

        private final Runnable loop = new Runnable() {
            @Override
            public void run() {
                if (!running) return;
                long now = SystemClock.uptimeMillis();
                float dt = Math.min(0.06f, (now - lastMs) / 1000f);
                lastMs = now;
                time += dt;
                stepSparks(dt);
                invalidate();
                postDelayed(this, FRAME_MS);
            }
        };

        FireplaceView(Context context) {
            super(context);
            setWillNotDraw(false);
            logPaint.setColor(0xFF120806);
            logEdgePaint.setStyle(Paint.Style.STROKE);
            logEdgePaint.setStrokeCap(Paint.Cap.ROUND);

            Random r = new Random(1337L);
            for (int i = 0; i < FLAME_COUNT; i++) {
                int layer = (i < 10) ? 0 : (i < 20 ? 1 : 2);
                fLayer[i] = layer;
                float spread = (layer == 0) ? 0.34f : (layer == 1 ? 0.26f : 0.18f);
                fx[i] = 0.50f + (r.nextFloat() * 2f - 1f) * spread;
                float distFromCenter = Math.abs(fx[i] - 0.50f) / Math.max(0.01f, spread);
                float centerBoost = 1.0f - distFromCenter * 0.45f;
                fHeight[i] = ((layer == 0 ? 0.38f : (layer == 1 ? 0.28f : 0.19f))
                        + r.nextFloat() * 0.12f) * centerBoost;
                fWidth[i] = (layer == 0 ? 0.085f : (layer == 1 ? 0.065f : 0.045f))
                        + r.nextFloat() * 0.03f;
                fSpeed[i] = 2.4f + r.nextFloat() * 2.8f;
                fPhase[i] = r.nextFloat() * 6.283f;
            }

            for (int i = 0; i < SPARK_COUNT; i++) {
                sx[i] = 0.50f + (r.nextFloat() * 2f - 1f) * 0.28f;
                sy[i] = 0.20f + r.nextFloat() * 0.68f;
                sSpeed[i] = 0.09f + r.nextFloat() * 0.14f;
                sPhase[i] = r.nextFloat() * 6.283f;
                sSize[i] = 1.4f + r.nextFloat() * 2.4f;
            }

            for (int i = 0; i < EMBER_COUNT; i++) {
                ex[i] = 0.24f + r.nextFloat() * 0.52f;
                ey[i] = 0.84f + r.nextFloat() * 0.10f;
                ePhase[i] = r.nextFloat() * 6.283f;
            }

            postDelayed(loop, FRAME_MS);
        }

        void stop() {
            running = false;
            removeCallbacks(loop);
        }

        @Override
        protected void onDetachedFromWindow() {
            stop();
            super.onDetachedFromWindow();
        }

        private void stepSparks(float dt) {
            for (int i = 0; i < SPARK_COUNT; i++) {
                sy[i] -= sSpeed[i] * dt;
                sx[i] += (float) Math.sin(time * 2.2f + sPhase[i]) * 0.035f * dt;
                if (sy[i] < 0.06f) {
                    sy[i] = 0.82f + (i % 5) * 0.015f;
                    sx[i] = 0.50f + (float) Math.sin(time * 3.7f + i * 1.9f) * 0.24f;
                }
            }
        }

        private void ensureShaders(int w, int h) {
            if (w == cachedW && h == cachedH && hearthGlow != null) return;
            cachedW = w;
            cachedH = h;
            hearthGlow = new RadialGradient(
                    0f, 0f, Math.max(w, h) * 0.62f,
                    new int[]{0x55EA580C, 0x269A3412, 0x08431407, 0x00000000},
                    new float[]{0f, 0.35f, 0.70f, 1f},
                    Shader.TileMode.CLAMP);
            bedGlow = new RadialGradient(
                    0f, 0f, w * 0.40f,
                    new int[]{0xB8F97316, 0x66DC2626, 0x00000000},
                    new float[]{0f, 0.50f, 1f},
                    Shader.TileMode.CLAMP);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;

            ensureShaders(w, h);
            canvas.drawColor(0xFF040202);

            // Flickering warm ambient hearth glow
            float flicker = 0.94f + 0.06f * (float) Math.sin(time * 5.3f)
                    + 0.04f * (float) Math.sin(time * 11.7f);
            matrix.reset();
            matrix.setScale(flicker, flicker * 0.85f);
            matrix.postTranslate(w * 0.50f, h * 0.78f);
            hearthGlow.setLocalMatrix(matrix);
            glowPaint.setShader(hearthGlow);
            canvas.drawRect(0, 0, w, h, glowPaint);

            // Draw layered flame tongues (outer crimson -> mid orange -> bright golden core)
            float baseY = h * 0.87f;
            for (int layer = 0; layer <= 2; layer++) {
                for (int i = 0; i < FLAME_COUNT; i++) {
                    if (fLayer[i] != layer) continue;
                    float wave1 = (float) Math.sin(time * fSpeed[i] + fPhase[i]);
                    float wave2 = (float) Math.cos(time * (fSpeed[i] * 1.6f) + fPhase[i] * 1.3f);
                    float cx = fx[i] * w;
                    float fw = fWidth[i] * w * (0.92f + 0.12f * wave2);
                    float fh = fHeight[i] * h * (0.86f + 0.18f * wave1);
                    float tipX = cx + wave1 * fw * 0.45f + wave2 * fw * 0.2f;
                    float tipY = baseY - fh;

                    flamePath.reset();
                    flamePath.moveTo(cx - fw, baseY);
                    flamePath.cubicTo(
                            cx - fw * 1.05f, baseY - fh * 0.42f,
                            tipX - fw * 0.35f, tipY + fh * 0.25f,
                            tipX, tipY);
                    flamePath.cubicTo(
                            tipX + fw * 0.35f, tipY + fh * 0.25f,
                            cx + fw * 1.05f, baseY - fh * 0.42f,
                            cx + fw, baseY);
                    flamePath.close();

                    if (layer == 0) {
                        flamePaint.setColor(Color.argb(115, 220, 38, 38));
                    } else if (layer == 1) {
                        flamePaint.setColor(Color.argb(145, 249, 115, 22));
                    } else {
                        flamePaint.setColor(Color.argb(165, 253, 224, 71));
                    }
                    canvas.drawPath(flamePath, flamePaint);
                }
            }

            // Glowing ember bed at base
            matrix.reset();
            matrix.setScale(1.0f, 0.32f);
            matrix.postTranslate(w * 0.50f, h * 0.89f);
            bedGlow.setLocalMatrix(matrix);
            glowPaint.setShader(bedGlow);
            canvas.drawRect(0, h * 0.72f, w, h, glowPaint);

            // Silhouetted charred logs with warm ember highlights
            drawLog(canvas, w * 0.22f, h * 0.90f, w * 0.56f, h * 0.84f, h * 0.048f, flicker);
            drawLog(canvas, w * 0.78f, h * 0.91f, w * 0.42f, h * 0.83f, h * 0.044f, flicker);
            drawLog(canvas, w * 0.28f, h * 0.93f, w * 0.72f, h * 0.92f, h * 0.052f, flicker);

            // Pulsing coals/embers along log bed
            for (int i = 0; i < EMBER_COUNT; i++) {
                float pulse = 0.55f + 0.45f * (float) Math.sin(time * 2.1f + ePhase[i]);
                sparkPaint.setColor(Color.argb((int) (175 * pulse), 255, (int) (90 + 80 * pulse), 20));
                canvas.drawCircle(ex[i] * w, ey[i] * h, 3.5f + pulse * 3f, sparkPaint);
            }

            // Rising sparks
            for (int i = 0; i < SPARK_COUNT; i++) {
                float heightRatio = Math.max(0f, Math.min(1f, (sy[i] - 0.08f) / 0.76f));
                int alpha = (int) (210 * heightRatio);
                if (alpha <= 8) continue;
                sparkPaint.setColor(Color.argb(alpha, 255, (int) (185 + 55 * heightRatio), 75));
                canvas.drawCircle(sx[i] * w, sy[i] * h, sSize[i], sparkPaint);
            }
        }

        private void drawLog(Canvas canvas, float x1, float y1, float x2, float y2,
                             float thickness, float flicker) {
            logEdgePaint.setStrokeWidth(thickness + 5f);
            logEdgePaint.setColor(Color.argb((int) (120 * flicker), 234, 88, 12));
            canvas.drawLine(x1, y1 - 2f, x2, y2 - 2f, logEdgePaint);

            logPaint.setStyle(Paint.Style.STROKE);
            logPaint.setStrokeCap(Paint.Cap.ROUND);
            logPaint.setStrokeWidth(thickness);
            canvas.drawLine(x1, y1, x2, y2, logPaint);
        }
    }
}
