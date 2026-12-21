package com.asraf.launcher;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.view.Surface;

/**
 * Gapless looping video on a Surface, using the hardware decoder directly.
 *
 * MediaPlayer.setLooping() seeks and restarts its pipeline at the end of the file, which on many TV
 * boxes shows as a visible freeze or jump. Here the extractor is rewound as soon as it runs out of
 * samples and the start of the file is fed straight back into the same running decoder, with
 * timestamps shifted by one loop length, so to the decoder it is one endless stream.
 */
final class LoopingVideoPlayer {
    private static final long TIMEOUT_US = 10_000;

    private final Context context;
    private final int rawRes;
    private final Surface surface;
    private final Object lock = new Object();
    private volatile boolean running;
    private boolean paused = true;
    private Thread thread;

    LoopingVideoPlayer(Context context, int rawRes, Surface surface) {
        this.context = context.getApplicationContext();
        this.rawRes = rawRes;
        this.surface = surface;
    }

    void start() {
        if (thread != null) return;
        running = true;
        thread = new Thread(this::run, "sylva-video");
        thread.setPriority(Thread.NORM_PRIORITY - 1);
        thread.start();
    }

    void setPaused(boolean p) {
        synchronized (lock) {
            paused = p;
            lock.notifyAll();
        }
    }

    void release() {
        running = false;
        synchronized (lock) {
            lock.notifyAll();
        }
        Thread t = thread;
        thread = null;
        if (t != null) {
            t.interrupt();
            try {
                t.join(500);
            } catch (InterruptedException ignored) {
            }
        }
    }

    private void run() {
        MediaExtractor extractor = new MediaExtractor();
        MediaCodec codec = null;
        try (AssetFileDescriptor afd = context.getResources().openRawResourceFd(rawRes)) {
            extractor.setDataSource(afd.getFileDescriptor(), afd.getStartOffset(), afd.getLength());
            MediaFormat format = null;
            for (int i = 0; i < extractor.getTrackCount(); i++) {
                MediaFormat f = extractor.getTrackFormat(i);
                String mime = f.getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("video/")) {
                    extractor.selectTrack(i);
                    format = f;
                    break;
                }
            }
            if (format == null) return;
            long frameUs = 33_333;
            if (format.containsKey(MediaFormat.KEY_FRAME_RATE)) {
                int fps = format.getInteger(MediaFormat.KEY_FRAME_RATE);
                if (fps > 0) frameUs = 1_000_000L / fps;
            }

            codec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME));
            codec.configure(format, surface, null, 0);
            codec.setVideoScalingMode(MediaCodec.VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING);
            codec.start();

            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            long loopOffsetUs = 0;
            long lastSampleUs = 0;
            long clockBaseNs = -1;   // System.nanoTime() at which output pts 0 is due
            long lastShownPtsUs = 0;

            while (running) {
                // Hold here while Home is not visible; re-anchor the clock on resume so playback
                // continues from where it stopped instead of racing to catch up.
                synchronized (lock) {
                    if (paused) {
                        while (paused && running) lock.wait();
                        clockBaseNs = -1;
                    }
                }
                if (!running) break;

                int in = codec.dequeueInputBuffer(TIMEOUT_US);
                if (in >= 0) {
                    int size = extractor.readSampleData(codec.getInputBuffer(in), 0);
                    if (size < 0) {
                        loopOffsetUs += lastSampleUs + frameUs;
                        lastSampleUs = 0;
                        extractor.seekTo(0, MediaExtractor.SEEK_TO_CLOSEST_SYNC);
                        size = extractor.readSampleData(codec.getInputBuffer(in), 0);
                    }
                    if (size >= 0) {
                        long t = extractor.getSampleTime();
                        lastSampleUs = Math.max(lastSampleUs, t);
                        codec.queueInputBuffer(in, 0, size, t + loopOffsetUs, 0);
                        extractor.advance();
                    } else {
                        codec.queueInputBuffer(in, 0, 0, 0, 0);
                    }
                }

                int out = codec.dequeueOutputBuffer(info, TIMEOUT_US);
                if (out >= 0) {
                    long now = System.nanoTime();
                    if (clockBaseNs < 0) clockBaseNs = now - lastShownPtsUs * 1000L;
                    long dueNs = clockBaseNs + info.presentationTimeUs * 1000L;
                    // Hand the frame over a little early with its due time; SurfaceFlinger then
                    // latches it on the matching vsync, so frames land evenly instead of whenever
                    // this thread happens to wake.
                    long waitMs = (dueNs - now) / 1_000_000L - 20;
                    if (waitMs > 0) {
                        synchronized (lock) {
                            if (!paused && running) lock.wait(waitMs);
                        }
                    }
                    lastShownPtsUs = info.presentationTimeUs;
                    if (running) {
                        codec.releaseOutputBuffer(out, Math.max(dueNs, System.nanoTime()));
                    } else {
                        codec.releaseOutputBuffer(out, false);
                    }
                }
            }
        } catch (InterruptedException ignored) {
        } catch (Exception ignored) {
            // A decoder failure just leaves the plain backdrop showing.
        } finally {
            if (codec != null) {
                try { codec.stop(); } catch (Exception ignored) { }
                try { codec.release(); } catch (Exception ignored) { }
            }
            extractor.release();
        }
    }
}
