package com.asraf.launcher.airplay;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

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

import java.util.Locale;
import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;

/**
 * Pure fullscreen OLED-black AirPlay player hosted inside Modern TV Launcher.
 * Supports both H.264/H.265 Screen Mirroring and live/VOD AirPlay Video (HLS / LL-HLS via Media3 ExoPlayer),
 * with an auto-hiding frosted-glass HUD and Chromecast remote controls (Play/Pause, ±10s seek, Live Edge).
 */
public final class AirPlayPlayerActivity extends Activity implements SurfaceHolder.Callback {

    private static final String TAG = "AirPlayPlayer";
    private static final long HUD_HIDE_DELAY_MS = 3500L;
    private static final long SEEK_STEP_MS = 10_000L;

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

    // Auto-hiding frosted-glass HUD
    private LinearLayout hudContainer;
    private TextView hudStateView;
    private TextView hudBadgeView;
    private TextView hudTimeView;
    private View progressTrack;
    private View progressFill;
    private TextView hudHintView;
    private String transientActionLabel = null;
    private long transientActionUntilMs = 0L;

    private final Handler handler = new Handler(Looper.getMainLooper());

    private final Runnable hideHudRunnable = () -> {
        if (hudContainer != null) {
            hudContainer.animate()
                    .alpha(0f)
                    .setDuration(260)
                    .withEndAction(() -> hudContainer.setVisibility(View.GONE))
                    .start();
        }
    };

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

                    if (hudContainer != null && hudContainer.getVisibility() == View.VISIBLE) {
                        updateHudContent();
                    }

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
                                    showHud(null);
                                }
                            } else {
                                exoPlayer.setPlaybackParameters(new PlaybackParameters(Math.max(0.1f, rate)));
                                exoPlayer.setPlayWhenReady(true);
                                showHud(null);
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

        buildHudOverlay();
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

    private void buildHudOverlay() {
        Typeface tfMed = Typeface.create("sans-serif-medium", Typeface.NORMAL);
        Typeface tfReg = Typeface.create("sans-serif", Typeface.NORMAL);

        hudContainer = new LinearLayout(this);
        hudContainer.setOrientation(LinearLayout.VERTICAL);
        hudContainer.setPadding(dp(26), dp(18), dp(26), dp(16));

        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xD60B0D14);
        bg.setCornerRadius(dp(18));
        bg.setStroke(dp(1), 0x33FFFFFF);
        hudContainer.setBackground(bg);

        // Top row: State + Live/Quality badge + Time
        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        hudStateView = new TextView(this);
        hudStateView.setTextColor(0xFFF8FAFC);
        hudStateView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        hudStateView.setTypeface(tfMed);
        topRow.addView(hudStateView);

        hudBadgeView = new TextView(this);
        hudBadgeView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        hudBadgeView.setTypeface(tfMed);
        hudBadgeView.setPadding(dp(9), dp(3), dp(9), dp(3));
        LinearLayout.LayoutParams badgeLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        badgeLp.leftMargin = dp(12);
        topRow.addView(hudBadgeView, badgeLp);

        View spacer = new View(this);
        topRow.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));

        hudTimeView = new TextView(this);
        hudTimeView.setTextColor(0xCCCBD5E1);
        hudTimeView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        hudTimeView.setTypeface(tfReg);
        topRow.addView(hudTimeView);

        hudContainer.addView(topRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Progress bar (shown for VOD, hidden for Live / Mirroring)
        FrameLayout barHolder = new FrameLayout(this);
        progressTrack = new View(this);
        GradientDrawable trackBg = new GradientDrawable();
        trackBg.setColor(0x33FFFFFF);
        trackBg.setCornerRadius(dp(3));
        progressTrack.setBackground(trackBg);
        barHolder.addView(progressTrack, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, dp(5), Gravity.CENTER_VERTICAL));

        progressFill = new View(this);
        GradientDrawable fillBg = new GradientDrawable();
        fillBg.setColor(0xFFF8FAFC);
        fillBg.setCornerRadius(dp(3));
        progressFill.setBackground(fillBg);
        barHolder.addView(progressFill, new FrameLayout.LayoutParams(
                0, dp(5), Gravity.START | Gravity.CENTER_VERTICAL));

        LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(12));
        barLp.topMargin = dp(10);
        hudContainer.addView(barHolder, barLp);

        // Subtle bottom remote hint
        hudHintView = new TextView(this);
        hudHintView.setTextColor(0x80CBD5E1);
        hudHintView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        hudHintView.setTypeface(tfReg);
        LinearLayout.LayoutParams hintLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hintLp.topMargin = dp(6);
        hudContainer.addView(hudHintView, hintLp);

        FrameLayout.LayoutParams hudLp = new FrameLayout.LayoutParams(
                dp(620), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        hudLp.bottomMargin = dp(42);
        hudContainer.setAlpha(0f);
        hudContainer.setVisibility(View.GONE);
        root.addView(hudContainer, hudLp);
    }

    private void showHud(String actionToast) {
        if (actionToast != null) {
            transientActionLabel = actionToast;
            transientActionUntilMs = System.currentTimeMillis() + 1400L;
        }
        updateHudContent();
        handler.removeCallbacks(hideHudRunnable);
        hudContainer.animate().cancel();
        if (hudContainer.getVisibility() != View.VISIBLE) {
            hudContainer.setAlpha(0f);
            hudContainer.setVisibility(View.VISIBLE);
        }
        hudContainer.animate().alpha(1f).setDuration(160).start();
        handler.postDelayed(hideHudRunnable, HUD_HIDE_DELAY_MS);
    }

    private void updateHudContent() {
        if (hudContainer == null) return;
        boolean showToast = transientActionLabel != null && System.currentTimeMillis() < transientActionUntilMs;
        String resBadge = formatResolutionBadge(videoH);

        if (exoPlayer != null) {
            boolean isLive = exoPlayer.isCurrentMediaItemLive();
            int state = exoPlayer.getPlaybackState();
            boolean playing = exoPlayer.getPlayWhenReady() && state != Player.STATE_ENDED;

            if (showToast) {
                hudStateView.setText(transientActionLabel);
            } else if (state == Player.STATE_BUFFERING) {
                hudStateView.setText("Buffering…");
            } else {
                hudStateView.setText(playing ? "▶  Playing" : "⏸  Paused");
            }

            if (isLive) {
                GradientDrawable liveBg = new GradientDrawable();
                liveBg.setColor(0x38F43F5E);
                liveBg.setCornerRadius(dp(6));
                hudBadgeView.setBackground(liveBg);
                hudBadgeView.setTextColor(0xFFFDA4AF);
                hudBadgeView.setText("● LIVE" + (resBadge.isEmpty() ? "" : "  ·  " + resBadge));
                hudTimeView.setText("AirPlay");
                ((View) progressTrack.getParent()).setVisibility(View.GONE);
                hudHintView.setText("OK Play/Pause  ·  ▶ Live Edge  ·  Back Exit");
            } else {
                GradientDrawable vodBg = new GradientDrawable();
                vodBg.setColor(0x26FFFFFF);
                vodBg.setCornerRadius(dp(6));
                hudBadgeView.setBackground(vodBg);
                hudBadgeView.setTextColor(0xFFE2E8F0);
                hudBadgeView.setText(resBadge.isEmpty() ? "AIRPLAY" : "AIRPLAY  ·  " + resBadge);

                long posMs = Math.max(0L, exoPlayer.getCurrentPosition());
                long durMs = exoPlayer.getDuration();
                if (durMs != C.TIME_UNSET && durMs > 0) {
                    hudTimeView.setText(formatMs(posMs) + " / " + formatMs(durMs));
                    ((View) progressTrack.getParent()).setVisibility(View.VISIBLE);
                    float frac = Math.max(0f, Math.min(1f, (float) posMs / (float) durMs));
                    int trackW = progressTrack.getWidth();
                    if (trackW > 0) {
                        ViewGroup.LayoutParams lp = progressFill.getLayoutParams();
                        lp.width = Math.round(trackW * frac);
                        progressFill.setLayoutParams(lp);
                    }
                } else {
                    hudTimeView.setText(formatMs(posMs));
                    ((View) progressTrack.getParent()).setVisibility(View.GONE);
                }
                hudHintView.setText("OK Play/Pause  ·  ◀ / ▶ ±10s  ·  Back Exit");
            }
        } else {
            // Screen Mirroring mode
            hudStateView.setText("AirPlay Mirroring");
            GradientDrawable mBg = new GradientDrawable();
            mBg.setColor(0x26FFFFFF);
            mBg.setCornerRadius(dp(6));
            hudBadgeView.setBackground(mBg);
            hudBadgeView.setTextColor(0xFFE2E8F0);
            hudBadgeView.setText(resBadge.isEmpty() ? "MIRROR" : resBadge);
            hudTimeView.setText("Live");
            ((View) progressTrack.getParent()).setVisibility(View.GONE);
            hudHintView.setText("Press Back to return to Home");
        }
    }

    private static String formatResolutionBadge(int h) {
        if (h >= 2000) return "4K";
        if (h >= 1000) return "1080p";
        if (h >= 700) return "720p";
        return "";
    }

    private static String formatMs(long ms) {
        long totalSec = ms / 1000L;
        long hrs = totalSec / 3600L;
        long mins = (totalSec % 3600L) / 60L;
        long secs = totalSec % 60L;
        if (hrs > 0) {
            return String.format(Locale.US, "%d:%02d:%02d", hrs, mins, secs);
        }
        return String.format(Locale.US, "%d:%02d", mins, secs);
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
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
        if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER
                || keyCode == KeyEvent.KEYCODE_ENTER
                || keyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
                || keyCode == KeyEvent.KEYCODE_SPACE) {
            if (exoPlayer != null) {
                boolean next = !exoPlayer.getPlayWhenReady();
                exoPlayer.setPlayWhenReady(next);
                showHud(next ? "▶  Playing" : "⏸  Paused");
            } else {
                showHud(null);
            }
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT || keyCode == KeyEvent.KEYCODE_MEDIA_REWIND) {
            if (exoPlayer != null) {
                if (exoPlayer.isCurrentMediaItemLive()) {
                    showHud("●  Live Stream");
                } else {
                    long target = Math.max(0L, exoPlayer.getCurrentPosition() - SEEK_STEP_MS);
                    exoPlayer.seekTo(target);
                    showHud("↺  -10s");
                }
            } else {
                showHud(null);
            }
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT || keyCode == KeyEvent.KEYCODE_MEDIA_FAST_FORWARD) {
            if (exoPlayer != null) {
                if (exoPlayer.isCurrentMediaItemLive()) {
                    exoPlayer.seekToDefaultPosition();
                    exoPlayer.setPlayWhenReady(true);
                    showHud("●  Live Edge");
                } else {
                    long dur = exoPlayer.getDuration();
                    long target = exoPlayer.getCurrentPosition() + SEEK_STEP_MS;
                    if (dur != C.TIME_UNSET && dur > 0) target = Math.min(dur, target);
                    exoPlayer.seekTo(target);
                    showHud("+10s  ↻");
                }
            } else {
                showHud(null);
            }
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_DPAD_UP || keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
            showHud(null);
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacks(hideHudRunnable);
        try { unregisterReceiver(controlReceiver); } catch (Exception ignored) {}
        stopExoPlayer();
        if (activeHolder != null) {
            EmbeddedAirPlayService.detachMirrorSurface(activeHolder.getSurface());
            activeHolder = null;
        }
        super.onDestroy();
    }
}
