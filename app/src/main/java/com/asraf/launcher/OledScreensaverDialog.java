package com.asraf.launcher;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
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
 * Pure OLED black screensaver with gently drifting clock, date, and weather for burn-in protection.
 * Any remote key press dismisses it immediately.
 */
public class OledScreensaverDialog extends Dialog {

    private static final Typeface TF_LIGHT = Typeface.create("sans-serif-light", Typeface.NORMAL);
    private static final Typeface TF_REGULAR = Typeface.create("sans-serif", Typeface.NORMAL);
    private static final long DRIFT_INTERVAL_MS = 45000L;

    private final LauncherPrefs prefs;
    private final WeatherManager.WeatherData weather;
    private final boolean ambientMode;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Random random = new Random();

    private FrameLayout root;
    private AmbientBackdropView ambientBackdrop;
    private WeatherEffectView weatherEffectView;
    private LinearLayout clockBlock;
    private TextView timeView;
    private TextView dateView;
    private TextView weatherView;
    private int auraIndex = 0;

    private static final int[] AMBIENT_AURAS = new int[]{
            0xFF312E81, // Deep Indigo
            0xFF0F766E, // Ocean Teal
            0xFF581C87, // Twilight Plum
            0xFF1E3A8A, // Midnight Blue
            0xFF7C2D12  // Warm Dusk
    };

    private final Runnable auraRunnable = new Runnable() {
        @Override
        public void run() {
            if (ambientBackdrop != null) {
                auraIndex = (auraIndex + 1) % AMBIENT_AURAS.length;
                float fx = 0.25f + random.nextFloat() * 0.50f;
                ambientBackdrop.animateTo(AMBIENT_AURAS[auraIndex], fx);
                handler.postDelayed(this, 12000L);
            }
        }
    };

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
            driftClockBlock();
            handler.postDelayed(this, DRIFT_INTERVAL_MS);
        }
    };

    public OledScreensaverDialog(Context context, LauncherPrefs prefs,
                                 WeatherManager.WeatherData weather, boolean ambientMode) {
        super(context, android.R.style.Theme_DeviceDefault_NoActionBar);
        this.prefs = prefs;
        this.weather = weather;
        this.ambientMode = ambientMode;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(Window.FEATURE_NO_TITLE);

        root = new FrameLayout(getContext());
        root.setBackgroundColor(ambientMode ? 0xFF06070B : 0xFF000000);

        if (ambientMode) {
            ambientBackdrop = new AmbientBackdropView(getContext());
            ambientBackdrop.animateTo(AMBIENT_AURAS[0], 0.50f);
            root.addView(ambientBackdrop, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            if (weather != null) {
                weatherEffectView = new WeatherEffectView(getContext());
                weatherEffectView.setEffectEnabled(true);
                weatherEffectView.setWeather(weather.condition, weather.windy);
                weatherEffectView.setActive(true);
                root.addView(weatherEffectView, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            }
        }

        clockBlock = new LinearLayout(getContext());
        clockBlock.setOrientation(LinearLayout.VERTICAL);
        clockBlock.setGravity(Gravity.CENTER_HORIZONTAL);

        timeView = new TextView(getContext());
        timeView.setTextColor(0xBBF8FAFC);
        timeView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 68);
        timeView.setTypeface(TF_LIGHT);
        clockBlock.addView(timeView);

        dateView = new TextView(getContext());
        dateView.setTextColor(0x66CBD5E1);
        dateView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        dateView.setLetterSpacing(0.14f);
        dateView.setTypeface(TF_REGULAR);
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dLp.topMargin = dp(4);
        clockBlock.addView(dateView, dLp);

        if (weather != null && prefs.isShowWeather()) {
            weatherView = new TextView(getContext());
            String txt = weather.getSymbol() + "  " + weather.formatTemp(prefs.isUseFahrenheit())
                    + "  ·  " + weather.getLabel();
            if (!TextUtils.isEmpty(weather.city)) {
                txt += " · " + weather.city;
            }
            weatherView.setText(txt);
            weatherView.setTextColor(0x6694A3B8);
            weatherView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            weatherView.setTypeface(TF_REGULAR);
            LinearLayout.LayoutParams wLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            wLp.topMargin = dp(12);
            clockBlock.addView(weatherView, wLp);
        }

        FrameLayout.LayoutParams blockLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blockLp.gravity = Gravity.CENTER;
        root.addView(clockBlock, blockLp);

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
        if (ambientMode) {
            handler.postDelayed(auraRunnable, 12000L);
        }

        int durationMins = prefs.getScreensaverDurationMinutes();
        if (durationMins > 0) {
            handler.postDelayed(() -> {
                if (!isShowing()) return;
                Window w = getWindow();
                if (w != null) w.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                dismiss();
                HomeButtonService.triggerSleep();
            }, durationMins * 60_000L);
        }
    }

    @Override
    protected void onStop() {
        handler.removeCallbacksAndMessages(null);
        if (weatherEffectView != null) weatherEffectView.setActive(false);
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
        dateView.setText(new SimpleDateFormat("EEEE, MMMM d", locale).format(now).toUpperCase(locale));
    }

    private void driftClockBlock() {
        int maxX = Math.max(1, root.getWidth() / 4);
        int maxY = Math.max(1, root.getHeight() / 4);
        float tx = (random.nextFloat() * 2f - 1f) * maxX;
        float ty = (random.nextFloat() * 2f - 1f) * maxY;
        clockBlock.animate()
                .translationX(tx)
                .translationY(ty)
                .setDuration(1400)
                .start();
    }

    private int dp(int value) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value, getContext().getResources().getDisplayMetrics()));
    }
}
