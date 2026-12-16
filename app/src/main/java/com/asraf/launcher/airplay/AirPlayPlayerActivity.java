package com.asraf.launcher.airplay;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Color;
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

import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.PlaybackParameters;
import androidx.media3.common.Player;
import androidx.media3.common.VideoSize;
import androidx.media3.datasource.okhttp.OkHttpDataSource;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector;
import androidx.media3.exoplayer.upstream.DefaultBandwidthMeter;

import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;

/**
 * Pure fullscreen OLED-black AirPlay player hosted inside Modern TV Launcher.
 * Supports both H.264/H.265 Screen Mirroring and live/VOD AirPlay Video (HLS / LL-HLS via Media3 ExoPlayer).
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
    private ExoPlayer exoPlayer;
    private String activeVideoUrl;
    private long bufferingSinceMs = 0L;
    private long playbackStartedAtMs = 0L;
    private int videoW = 1920;
    private int videoH = 1080;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable playbackPollRunnable = new Runnable() {
        @Override
        public void run() {
            if (exoPlayer != null) {
                try {
                    boolean isLive = exoPlayer.isCurrentMediaItemLive();
                    long durMs = exoPlayer.getDuration();
                    float pos = Math.max(0f, exoPlayer.getCurrentPosition() / 1000f);
                    float dur = (isLive || durMs == C.TIME_UNSET || durMs < 0) ? 0f : (durMs / 1000f);
                    int state = exoPlayer.getPlaybackState();
                    boolean ready = (state == Player.STATE_READY);
                    float rate = (ready && exoPlayer.getPlayWhenReady())
                            ? exoPlayer.getPlaybackParameters().speed : 0f;
                    EmbeddedAirPlayService.updatePlaybackInfo(pos, dur, rate, ready);

                    // Auto-recover if a live LL-HLS stream stalls buffering for > 6 seconds
                    if (isLive && state == Player.STATE_BUFFERING && exoPlayer.getPlayWhenReady()) {
                        long now = System.currentTimeMillis();
                        if (bufferingSinceMs == 0L) {
                            bufferingSinceMs = now;
                        } else if (now - bufferingSinceMs > 6000L) {
                            Log.w(TAG, "Live HLS stalled buffering >6s, snapping to live edge");
                            bufferingSinceMs = 0L;
                            exoPlayer.seekToDefaultPosition();
                            exoPlayer.prepare();
                        }
                    } else {
                        bufferingSinceMs = 0L;
                    }
                } catch (Exception ignored) {}
                handler.postDelayed(this, 250);
            }
        }
    };

    private final BroadcastReceiver controlReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null || intent.getAction() == null) return;
            switch (intent.getAction()) {
                case ACTION_CLOSE:
                    stopExoPlayer();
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
                        startExoPlayer(url, startPos);
                    }
                    break;
                case ACTION_VIDEO_SCRUB:
                    float pos = intent.getFloatExtra(EXTRA_POSITION, 0f);
                    if (exoPlayer != null && !exoPlayer.isCurrentMediaItemLive()) {
                        try { exoPlayer.seekTo((long) (pos * 1000f)); } catch (Exception ignored) {}
                    }
                    break;
                case ACTION_VIDEO_RATE:
                    float rate = intent.getFloatExtra(EXTRA_RATE, 1f);
                    Log.i(TAG, "ACTION_VIDEO_RATE=" + rate);
                    if (exoPlayer != null) {
                        try {
                            if (rate <= 0.01f) {
                                if (System.currentTimeMillis() - playbackStartedAtMs < 3500L) {
                                    Log.i(TAG, "Ignoring initial iOS AirPlay handoff rate=0.0");
                                } else {
                                    exoPlayer.setPlayWhenReady(false);
                                }
                            } else {
                                exoPlayer.setPlaybackParameters(new PlaybackParameters(Math.max(0.1f, rate)));
                                exoPlayer.setPlayWhenReady(true);
                            }
                        } catch (Exception ignored) {}
                    }
                    break;
                case ACTION_VIDEO_STOP:
                    stopExoPlayer();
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
            startExoPlayer(url, pos);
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

    private void startExoPlayer(String url, float startPosSec) {
        if (url != null && url.equals(activeVideoUrl) && exoPlayer != null) {
            return;
        }
        stopExoPlayer();
        activeVideoUrl = url;
        bufferingSinceMs = 0L;
        playbackStartedAtMs = System.currentTimeMillis();
        EmbeddedAirPlayService.clearMirrorSurface();
        try {
            // OkHttp HTTP/2 + connection pooling (required for Low-Latency HLS blocking playlist reloads)
            OkHttpClient okClient = new OkHttpClient.Builder()
                    .followRedirects(true)
                    .followSslRedirects(true)
                    .connectTimeout(12, TimeUnit.SECONDS)
                    .readTimeout(15, TimeUnit.SECONDS)
                    .retryOnConnectionFailure(true)
                    .build();

            OkHttpDataSource.Factory httpFactory = new OkHttpDataSource.Factory(okClient)
                    .setUserAgent("AppleCoreMedia/1.0.0.21G80 (Apple TV; U; CPU OS 17_6 like Mac OS X; en_us)");

            DefaultTrackSelector trackSelector = new DefaultTrackSelector(this);
            trackSelector.setParameters(
                    trackSelector.buildUponParameters()
                            .setMaxVideoSize(1920, 1080)
                            .setForceHighestSupportedBitrate(true)
            );
            DefaultBandwidthMeter bandwidthMeter = new DefaultBandwidthMeter.Builder(this)
                    .setInitialBitrateEstimate(25_000_000L)
                    .build();
            DefaultLoadControl loadControl = new DefaultLoadControl.Builder()
                    .setBufferDurationsMs(15_000, 50_000, 1_500, 3_000)
                    .build();

            ExoPlayer player = new ExoPlayer.Builder(this)
                    .setTrackSelector(trackSelector)
                    .setBandwidthMeter(bandwidthMeter)
                    .setLoadControl(loadControl)
                    .setMediaSourceFactory(new DefaultMediaSourceFactory(httpFactory))
                    .build();

            player.addListener(new Player.Listener() {
                @Override
                public void onVideoSizeChanged(VideoSize size) {
                    if (size.width > 0 && size.height > 0) {
                        videoW = Math.round(size.width * size.pixelWidthHeightRatio);
                        videoH = size.height;
                        Log.i(TAG, "VideoSize: " + videoW + "x" + videoH);
                        updateSurfaceLayout();
                    }
                }

                @Override
                public void onPlaybackStateChanged(int state) {
                    Log.i(TAG, "ExoPlayer state=" + state + " live=" + player.isCurrentMediaItemLive() + " pwr=" + player.getPlayWhenReady());
                    if (state == Player.STATE_READY && playbackStartedAtMs == 0L) {
                        playbackStartedAtMs = System.currentTimeMillis();
                    }
                    if (state == Player.STATE_ENDED) {
                        stopExoPlayer();
                        EmbeddedAirPlayService.notifyVideoPlaybackEnded();
                    }
                }

                @Override
                public void onPlayerError(PlaybackException error) {
                    Log.w(TAG, "ExoPlayer error: " + error.getErrorCodeName(), error);
                    if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW && exoPlayer != null) {
                        Log.i(TAG, "Recovering from BehindLiveWindowException");
                        exoPlayer.seekToDefaultPosition();
                        exoPlayer.prepare();
                        return;
                    }
                    stopExoPlayer();
                    EmbeddedAirPlayService.notifyVideoPlaybackEnded();
                }
            });

            if (activeHolder != null && activeHolder.getSurface().isValid()) {
                player.setVideoSurfaceView(surfaceView);
            }

            MediaItem item = MediaItem.fromUri(url);
            if (startPosSec > 1.0f && !url.contains("llhls") && !url.contains("live")) {
                player.setMediaItem(item, (long) (startPosSec * 1000f));
            } else {
                player.setMediaItem(item);
            }
            player.setPlayWhenReady(true);
            player.prepare();
            exoPlayer = player;

            EmbeddedAirPlayService.updatePlaybackInfo(startPosSec, 0f, 0f, false);
            handler.removeCallbacks(playbackPollRunnable);
            handler.postDelayed(playbackPollRunnable, 250);
        } catch (Exception e) {
            Log.e(TAG, "Failed to start ExoPlayer AirPlay playback", e);
            stopExoPlayer();
            EmbeddedAirPlayService.notifyVideoPlaybackEnded();
        }
    }

    private void stopExoPlayer() {
        handler.removeCallbacks(playbackPollRunnable);
        activeVideoUrl = null;
        bufferingSinceMs = 0L;
        if (exoPlayer != null) {
            try { exoPlayer.stop(); } catch (Exception ignored) {}
            try { exoPlayer.release(); } catch (Exception ignored) {}
            exoPlayer = null;
            EmbeddedAirPlayService.updatePlaybackInfo(0f, -1f, 0f, false);
        }
    }

    @Override
    public void surfaceCreated(SurfaceHolder holder) {
        activeHolder = holder;
        if (exoPlayer != null) {
            exoPlayer.setVideoSurfaceView(surfaceView);
        } else {
            EmbeddedAirPlayService.attachMirrorSurface(holder.getSurface());
        }
    }

    @Override
    public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {
        activeHolder = holder;
        if (exoPlayer != null) {
            exoPlayer.setVideoSurfaceView(surfaceView);
        } else {
            EmbeddedAirPlayService.attachMirrorSurface(holder.getSurface());
        }
    }

    @Override
    public void surfaceDestroyed(SurfaceHolder holder) {
        if (activeHolder == holder) {
            activeHolder = null;
        }
        if (exoPlayer != null) {
            try { exoPlayer.clearVideoSurfaceView(surfaceView); } catch (Exception ignored) {}
        }
        EmbeddedAirPlayService.detachMirrorSurface(holder.getSurface());
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_ESCAPE) {
            stopExoPlayer();
            finish();
            overridePendingTransition(0, 0);
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE && exoPlayer != null) {
            try { exoPlayer.setPlayWhenReady(!exoPlayer.getPlayWhenReady()); } catch (Exception ignored) {}
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    protected void onDestroy() {
        try { unregisterReceiver(controlReceiver); } catch (Exception ignored) {}
        stopExoPlayer();
        if (activeHolder != null) {
            EmbeddedAirPlayService.detachMirrorSurface(activeHolder.getSurface());
            activeHolder = null;
        }
        super.onDestroy();
    }
}
