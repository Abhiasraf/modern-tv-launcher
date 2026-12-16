package com.asraf.launcher.airplay;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Color;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;

/**
 * Pure fullscreen OLED-black AirPlay player hosted inside Modern TV Launcher.
 * Automatically opens on AirPlay connect and finishes straight back to the launcher on disconnect.
 */
public final class AirPlayPlayerActivity extends Activity implements SurfaceHolder.Callback {

    private static final String TAG = "AirPlayPlayer";

    public static final String ACTION_CLOSE = "com.asraf.launcher.airplay.CLOSE";
    public static final String ACTION_VIDEO_SIZE = "com.asraf.launcher.airplay.VIDEO_SIZE";
    public static final String ACTION_VIDEO_PLAY = "com.asraf.launcher.airplay.VIDEO_PLAY";
    public static final String ACTION_VIDEO_SCRUB = "com.asraf.launcher.airplay.VIDEO_SCRUB";
    public static final String ACTION_VIDEO_RATE = "com.asraf.launcher.airplay.VIDEO_RATE";
    public static final String ACTION_VIDEO_STOP = "com.asraf.launcher.airplay.VIDEO_STOP";

    public static final String EXTRA_WIDTH = "width";
    public static final String EXTRA_HEIGHT = "height";
    public static final String EXTRA_URL = "url";
    public static final String EXTRA_POSITION = "position";
    public static final String EXTRA_RATE = "rate";

    private FrameLayout root;
    private SurfaceView surfaceView;
    private SurfaceHolder activeHolder;
    private MediaPlayer mediaPlayer;
    private boolean mediaPlayerPrepared = false;
    private float pendingStartPosSec = 0f;
    private String pendingVideoUrl = null;
    private int videoW = 1920;
    private int videoH = 1080;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable playbackPollRunnable = new Runnable() {
        @Override
        public void run() {
            if (mediaPlayer != null && mediaPlayerPrepared) {
                try {
                    float pos = mediaPlayer.getCurrentPosition() / 1000f;
                    float dur = Math.max(0f, mediaPlayer.getDuration() / 1000f);
                    float rate = mediaPlayer.isPlaying() ? 1f : 0f;
                    EmbeddedAirPlayService.updatePlaybackInfo(pos, dur, rate, true);
                } catch (Exception ignored) {}
                handler.postDelayed(this, 500);
            }
        }
    };

    private final BroadcastReceiver controlReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null || intent.getAction() == null) return;
            switch (intent.getAction()) {
                case ACTION_CLOSE:
                    stopMediaPlayer();
                    finish();
                    overridePendingTransition(0, 0);
                    break;
                case ACTION_VIDEO_SIZE:
                    int w = intent.getIntExtra(EXTRA_WIDTH, 0);
                    int h = intent.getIntExtra(EXTRA_HEIGHT, 0);
                    if (w > 0 && h > 0) {
                        videoW = w;
                        videoH = h;
                        updateSurfaceLayout();
                    }
                    break;
                case ACTION_VIDEO_PLAY:
                    String url = intent.getStringExtra(EXTRA_URL);
                    float startPos = intent.getFloatExtra(EXTRA_POSITION, 0f);
                    if (url != null) {
                        startMediaPlayer(url, startPos);
                    }
                    break;
                case ACTION_VIDEO_SCRUB:
                    float pos = intent.getFloatExtra(EXTRA_POSITION, 0f);
                    if (mediaPlayer != null && mediaPlayerPrepared) {
                        try { mediaPlayer.seekTo((int) (pos * 1000f)); } catch (Exception ignored) {}
                    }
                    break;
                case ACTION_VIDEO_RATE:
                    float rate = intent.getFloatExtra(EXTRA_RATE, 1f);
                    if (mediaPlayer != null && mediaPlayerPrepared) {
                        try {
                            if (rate <= 0.01f && mediaPlayer.isPlaying()) {
                                mediaPlayer.pause();
                            } else if (rate > 0.01f && !mediaPlayer.isPlaying()) {
                                mediaPlayer.start();
                            }
                        } catch (Exception ignored) {}
                    }
                    break;
                case ACTION_VIDEO_STOP:
                    stopMediaPlayer();
                    break;
            }
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON |
                WindowManager.LayoutParams.FLAG_FULLSCREEN
        );
        hideSystemUi();

        root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);

        surfaceView = new SurfaceView(this);
        surfaceView.getHolder().addCallback(this);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
                Gravity.CENTER
        );
        root.addView(surfaceView, lp);
        setContentView(root);

        IntentFilter filter = new IntentFilter();
        filter.addAction(ACTION_CLOSE);
        filter.addAction(ACTION_VIDEO_SIZE);
        filter.addAction(ACTION_VIDEO_PLAY);
        filter.addAction(ACTION_VIDEO_SCRUB);
        filter.addAction(ACTION_VIDEO_RATE);
        filter.addAction(ACTION_VIDEO_STOP);
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(controlReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(controlReceiver, filter);
        }

        handleIntent(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIntent(intent);
    }

    private void handleIntent(Intent intent) {
        if (intent == null) return;
        String url = intent.getStringExtra(EXTRA_URL);
        if (url != null && !url.isEmpty()) {
            float pos = intent.getFloatExtra(EXTRA_POSITION, 0f);
            startMediaPlayer(url, pos);
        } else {
            int w = EmbeddedAirPlayService.getLastVideoWidth();
            int h = EmbeddedAirPlayService.getLastVideoHeight();
            if (w > 0 && h > 0) {
                videoW = w;
                videoH = h;
                updateSurfaceLayout();
            }
        }
    }

    private void hideSystemUi() {
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                        | View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
        );
    }

    private void updateSurfaceLayout() {
        root.post(() -> {
            int rootW = root.getWidth();
            int rootH = root.getHeight();
            if (rootW <= 0 || rootH <= 0 || videoW <= 0 || videoH <= 0) return;

            float videoAspect = (float) videoW / (float) videoH;
            float screenAspect = (float) rootW / (float) rootH;
            int targetW;
            int targetH;
            if (videoAspect > screenAspect) {
                targetW = rootW;
                targetH = Math.round(rootW / videoAspect);
            } else {
                targetH = rootH;
                targetW = Math.round(rootH * videoAspect);
            }
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(targetW, targetH, Gravity.CENTER);
            surfaceView.setLayoutParams(lp);
        });
    }

    private void startMediaPlayer(String url, float startPosSec) {
        stopMediaPlayer();
        EmbeddedAirPlayService.clearMirrorSurface();
        pendingVideoUrl = url;
        pendingStartPosSec = startPosSec;
        if (activeHolder == null || !activeHolder.getSurface().isValid()) {
            return;
        }
        try {
            MediaPlayer mp = new MediaPlayer();
            mp.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                    .build());
            mp.setDisplay(activeHolder);
            mp.setDataSource(url);
            mp.setOnVideoSizeChangedListener((p, w, h) -> {
                if (w > 0 && h > 0) {
                    videoW = w;
                    videoH = h;
                    updateSurfaceLayout();
                }
            });
            mp.setOnPreparedListener(p -> {
                mediaPlayerPrepared = true;
                if (pendingStartPosSec > 0.5f) {
                    try { p.seekTo((int) (pendingStartPosSec * 1000f)); } catch (Exception ignored) {}
                }
                p.start();
                handler.removeCallbacks(playbackPollRunnable);
                handler.post(playbackPollRunnable);
            });
            mp.setOnCompletionListener(p -> {
                stopMediaPlayer();
                EmbeddedAirPlayService.notifyVideoPlaybackEnded();
            });
            mp.setOnErrorListener((p, what, extra) -> {
                Log.w(TAG, "MediaPlayer error: " + what + "/" + extra);
                stopMediaPlayer();
                EmbeddedAirPlayService.notifyVideoPlaybackEnded();
                return true;
            });
            mediaPlayer = mp;
            mp.prepareAsync();
            pendingVideoUrl = null;
        } catch (Exception e) {
            Log.e(TAG, "Failed to start AirPlay HLS/video playback", e);
            stopMediaPlayer();
        }
    }

    private void stopMediaPlayer() {
        handler.removeCallbacks(playbackPollRunnable);
        mediaPlayerPrepared = false;
        pendingVideoUrl = null;
        if (mediaPlayer != null) {
            try { mediaPlayer.stop(); } catch (Exception ignored) {}
            try { mediaPlayer.release(); } catch (Exception ignored) {}
            mediaPlayer = null;
        }
    }

    @Override
    public void surfaceCreated(SurfaceHolder holder) {
        activeHolder = holder;
        if (pendingVideoUrl != null) {
            startMediaPlayer(pendingVideoUrl, pendingStartPosSec);
        } else if (mediaPlayer == null) {
            EmbeddedAirPlayService.attachMirrorSurface(holder.getSurface());
        }
    }

    @Override
    public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {
        activeHolder = holder;
        if (mediaPlayer == null) {
            EmbeddedAirPlayService.attachMirrorSurface(holder.getSurface());
        }
    }

    @Override
    public void surfaceDestroyed(SurfaceHolder holder) {
        if (activeHolder == holder) {
            activeHolder = null;
        }
        EmbeddedAirPlayService.detachMirrorSurface(holder.getSurface());
        stopMediaPlayer();
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_ESCAPE) {
            stopMediaPlayer();
            finish();
            overridePendingTransition(0, 0);
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE && mediaPlayer != null && mediaPlayerPrepared) {
            try {
                if (mediaPlayer.isPlaying()) mediaPlayer.pause();
                else mediaPlayer.start();
            } catch (Exception ignored) {}
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    protected void onDestroy() {
        try { unregisterReceiver(controlReceiver); } catch (Exception ignored) {}
        stopMediaPlayer();
        if (activeHolder != null) {
            EmbeddedAirPlayService.detachMirrorSurface(activeHolder.getSurface());
            activeHolder = null;
        }
        super.onDestroy();
    }
}
