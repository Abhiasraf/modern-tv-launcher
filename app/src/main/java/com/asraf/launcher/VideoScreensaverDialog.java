package com.asraf.launcher;

import android.app.Dialog;
import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.graphics.Color;
import android.graphics.SurfaceTexture;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.TextureView;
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
 * Full-screen hardware-accelerated looping MP4 screensaver with subtle burn-in-safe drifting clock.
 * Volume keys pass through to Android TV; any other key press dismisses the screensaver.
 */
public class VideoScreensaverDialog extends Dialog implements TextureView.SurfaceTextureListener {

    private static final Typeface TF_LIGHT = Typeface.create("sans-serif-light", Typeface.NORMAL);
    private static final Typeface TF_REGULAR = Typeface.create("sans-serif", Typeface.NORMAL);
    private static final long DRIFT_INTERVAL_MS = 45000L;

    private final LauncherPrefs prefs;
    private final WeatherManager.WeatherData weather;
    private final int rawVideoResId;
    private final boolean playAudio;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Random random = new Random();

    private MediaPlayer mediaPlayer;
    private Surface videoSurface;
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
            if (clockBlock != null) {
                float tx = (random.nextFloat() * 2f - 1f) * dp(44);
                float ty = (random.nextFloat() * 2f - 1f) * dp(18);
                clockBlock.animate().translationX(tx).translationY(ty).setDuration(1500).start();
            }
            handler.postDelayed(this, DRIFT_INTERVAL_MS);
        }
    };

    public VideoScreensaverDialog(Context context, LauncherPrefs prefs,
                                  WeatherManager.WeatherData weather,
                                  int rawVideoResId, boolean playAudio) {
        super(context, android.R.style.Theme_DeviceDefault_NoActionBar);
        this.prefs = prefs;
        this.weather = weather;
        this.rawVideoResId = rawVideoResId;
        this.playAudio = playAudio;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(Window.FEATURE_NO_TITLE);

        FrameLayout root = new FrameLayout(getContext());
        root.setBackgroundColor(Color.BLACK);

        TextureView textureView = new TextureView(getContext());
        textureView.setSurfaceTextureListener(this);
        root.addView(textureView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Subtle drifting corner clock + weather
        clockBlock = new LinearLayout(getContext());
        clockBlock.setOrientation(LinearLayout.VERTICAL);
        clockBlock.setGravity(Gravity.END);

        timeView = new TextView(getContext());
        timeView.setTextColor(0x99F8FAFC);
        timeView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 34);
        timeView.setTypeface(TF_LIGHT);
        timeView.setShadowLayer(8f, 0f, 2f, 0xCC000000);
        clockBlock.addView(timeView);

        infoView = new TextView(getContext());
        infoView.setTextColor(0x77E2E8F0);
        infoView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        infoView.setLetterSpacing(0.10f);
        infoView.setTypeface(TF_REGULAR);
        infoView.setShadowLayer(6f, 0f, 1f, 0xCC000000);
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
    public void onSurfaceTextureAvailable(SurfaceTexture surfaceTexture, int width, int height) {
        releasePlayer();
        videoSurface = new Surface(surfaceTexture);
        try (AssetFileDescriptor afd = getContext().getResources().openRawResourceFd(rawVideoResId)) {
            if (afd == null) return;
            MediaPlayer mp = new MediaPlayer();
            mp.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                    .build());
            mp.setDataSource(afd.getFileDescriptor(), afd.getStartOffset(), afd.getLength());
            mp.setSurface(videoSurface);
            mp.setLooping(true);
            mp.setVolume(playAudio ? 0.65f : 0f, playAudio ? 0.65f : 0f);
            mp.setOnPreparedListener(MediaPlayer::start);
            mp.prepareAsync();
            mediaPlayer = mp;
        } catch (Exception ignored) {
        }
    }

    @Override
    public void onSurfaceTextureSizeChanged(SurfaceTexture surface, int width, int height) {
    }

    @Override
    public boolean onSurfaceTextureDestroyed(SurfaceTexture surface) {
        releasePlayer();
        return true;
    }

    @Override
    public void onSurfaceTextureUpdated(SurfaceTexture surface) {
    }

    private void releasePlayer() {
        if (mediaPlayer != null) {
            try {
                mediaPlayer.stop();
            } catch (Exception ignored) {
            }
            try {
                mediaPlayer.release();
            } catch (Exception ignored) {
            }
            mediaPlayer = null;
        }
        if (videoSurface != null) {
            try {
                videoSurface.release();
            } catch (Exception ignored) {
            }
            videoSurface = null;
        }
    }

    @Override
    protected void onStop() {
        handler.removeCallbacksAndMessages(null);
        releasePlayer();
        super.onStop();
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        int code = event.getKeyCode();
        if (code == KeyEvent.KEYCODE_VOLUME_UP
                || code == KeyEvent.KEYCODE_VOLUME_DOWN
                || code == KeyEvent.KEYCODE_VOLUME_MUTE) {
            return super.dispatchKeyEvent(event);
        }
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
}
