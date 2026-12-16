package com.asraf.launcher.airplay;

import android.media.MediaCodec;
import android.media.MediaFormat;
import android.os.Build;
import android.util.Log;
import android.view.Surface;

import java.nio.ByteBuffer;

/**
 * Lightweight hardware MediaCodec decoder for AirPlay H.264 / H.265 mirroring frames.
 */
public final class SimpleAirPlayVideoDecoder {

    private static final String TAG = "AirPlayDecoder";
    private static final String MIME_AVC = "video/avc";
    private static final String MIME_HEVC = "video/hevc";

    private final Object lock = new Object();
    private MediaCodec codec;
    private Surface surface;
    private int width = 1920;
    private int height = 1080;
    private boolean currentH265 = false;
    private boolean firstFrameQueued = false;

    // Buffer the most recent keyframe (SPS/PPS + IDR) in case it arrives before SurfaceView is ready
    private byte[] pendingKeyframe;
    private long pendingKeyframeNtpNs;
    private boolean pendingKeyframeH265;

    public void setSurface(Surface newSurface) {
        synchronized (lock) {
            if (this.surface == newSurface) return;
            stopCodecLocked();
            this.surface = newSurface;
            if (this.surface != null && this.surface.isValid() && pendingKeyframe != null) {
                byte[] kf = pendingKeyframe;
                long ntp = pendingKeyframeNtpNs;
                boolean h265 = pendingKeyframeH265;
                pendingKeyframe = null;
                feedFrameLocked(kf, ntp, h265);
            }
        }
    }

    public void clearSurface(Surface oldSurface) {
        synchronized (lock) {
            if (this.surface != oldSurface) return;
            stopCodecLocked();
            this.surface = null;
        }
    }

    public void setResolution(int w, int h) {
        synchronized (lock) {
            if (w <= 0 || h <= 0) return;
            if (w == width && h == height) return;
            width = w;
            height = h;
            stopCodecLocked();
        }
    }

    public void resetSession() {
        synchronized (lock) {
            pendingKeyframe = null;
            stopCodecLocked();
        }
    }

    public void feedFrame(byte[] data, long ntpTimeNs, boolean isH265) {
        if (data == null || data.length == 0) return;
        synchronized (lock) {
            feedFrameLocked(data, ntpTimeNs, isH265);
        }
    }

    private void feedFrameLocked(byte[] data, long ntpTimeNs, boolean isH265) {
        boolean keyframe = isKeyframe(data, isH265);
        if (keyframe) {
            pendingKeyframe = data.clone();
            pendingKeyframeNtpNs = ntpTimeNs;
            pendingKeyframeH265 = isH265;
        }

        if (surface == null || !surface.isValid()) {
            return;
        }

        if (codec == null || isH265 != currentH265) {
            if (!keyframe) {
                if (codec != null) stopCodecLocked();
                return;
            }
            stopCodecLocked();
        }

        try {
            if (codec == null) {
                startCodecLocked(isH265);
            }
            queueInputLocked(data, ntpTimeNs);
            drainOutputLocked();
        } catch (Exception e) {
            Log.w(TAG, "Codec error, resetting", e);
            stopCodecLocked();
        }
    }

    private void startCodecLocked(boolean isH265) throws Exception {
        String mime = isH265 ? MIME_HEVC : MIME_AVC;
        int w = Math.max(width, 64);
        int h = Math.max(height, 64);
        MediaFormat format = MediaFormat.createVideoFormat(mime, w, h);
        format.setInteger(MediaFormat.KEY_FRAME_RATE, 60);
        format.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, Math.max(w * h * 3 / 4, 1024 * 1024));
        if (Build.VERSION.SDK_INT >= 29) {
            format.setInteger(MediaFormat.KEY_ALLOW_FRAME_DROP, 1);
        }

        MediaCodec c = MediaCodec.createDecoderByType(mime);
        try {
            c.configure(format, surface, null, 0);
            c.start();
        } catch (Exception e) {
            try { c.release(); } catch (Exception ignored) {}
            throw e;
        }
        codec = c;
        currentH265 = isH265;
        firstFrameQueued = false;
        Log.i(TAG, "Started " + mime + " decoder " + w + "x" + h);
    }

    private void queueInputLocked(byte[] data, long ntpTimeNs) {
        if (codec == null) return;
        int retries = firstFrameQueued ? 10 : 40;
        for (int i = 0; i < retries; i++) {
            int idx = codec.dequeueInputBuffer(15_000L);
            if (idx >= 0) {
                ByteBuffer buf = codec.getInputBuffer(idx);
                if (buf == null) return;
                buf.clear();
                buf.put(data);
                codec.queueInputBuffer(idx, 0, data.length, ntpTimeNs / 1000L, 0);
                firstFrameQueued = true;
                return;
            }
            drainOutputLocked();
        }
    }

    private void drainOutputLocked() {
        if (codec == null) return;
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        while (true) {
            int idx = codec.dequeueOutputBuffer(info, 0);
            if (idx < 0) break;
            codec.releaseOutputBuffer(idx, true);
        }
    }

    private void stopCodecLocked() {
        if (codec != null) {
            try { codec.stop(); } catch (Exception ignored) {}
            try { codec.release(); } catch (Exception ignored) {}
            codec = null;
        }
        firstFrameQueued = false;
    }

    private static boolean isKeyframe(byte[] data, boolean isH265) {
        if (data.length < 5) return false;
        for (int i = 0; i <= data.length - 5; i++) {
            if (data[i] == 0 && data[i + 1] == 0 && data[i + 2] == 0 && data[i + 3] == 1) {
                int nal = data[i + 4] & 0xFF;
                if (isH265) {
                    int type = (nal >> 1) & 0x3F;
                    if (type == 19 || type == 20 || type == 21 || type == 32 || type == 33) {
                        return true;
                    }
                } else {
                    int type = nal & 0x1F;
                    if (type == 5 || type == 7) {
                        return true;
                    }
                }
            }
        }
        return false;
    }
}
