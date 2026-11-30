package com.temzit.music;

import android.content.Context;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;

/**
 * Finds the silent stretches of one file by decoding it in the background (faster than playback).
 * The player jumps over a stretch when it reaches it.
 */
final class Silence {
    private static final int MIN_RUN_MS = 900;      // shorter pauses are left alone
    private static final int KEEP_START_MS = 250;   // a short pause is kept before skipping
    private static final int KEEP_END_MS = 100;
    private static final double LIMIT = 150;        // RMS under this (of 32768) counts as silence, about -47 dB

    private final ArrayList<long[]> ranges = new ArrayList<>();
    private volatile boolean cancel;

    void cancel() { cancel = true; }

    /** Position to jump to when {@code posMs} lies inside a silent stretch, or -1. */
    synchronized long target(long posMs) {
        for (long[] r : ranges) if (posMs >= r[0] && posMs < r[1]) return r[1];
        return -1;
    }

    private synchronized void add(long a, long b) { if (b - a > 300) ranges.add(new long[]{a, b}); }

    void start(final Context c, final Uri uri) {
        Thread t = new Thread(() -> {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
            try { run(c, uri); } catch (Throwable ignored) {}
        });
        t.setDaemon(true);
        t.start();
    }

    private void run(Context c, Uri uri) throws Exception {
        MediaExtractor ex = new MediaExtractor();
        MediaCodec codec = null;
        try {
            ex.setDataSource(c, uri, null);
            MediaFormat fmt = null;
            for (int i = 0; i < ex.getTrackCount(); i++) {
                MediaFormat f = ex.getTrackFormat(i);
                String m = f.getString(MediaFormat.KEY_MIME);
                if (m != null && m.startsWith("audio/")) { ex.selectTrack(i); fmt = f; break; }
            }
            if (fmt == null) return;
            codec = MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME));
            codec.configure(fmt, null, null, 0);
            codec.start();
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            int channels = fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT) ? fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT) : 2;
            int rate = fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE) ? fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE) : 44100;
            boolean flt = false;
            boolean inEos = false;
            long frames = 0;          // decoded frames so far
            double sumSq = 0;         // current 40 ms window
            long winFrames = 0, winStart = 0;
            long runStart = -1;
            while (!cancel) {
                if (!inEos) {
                    int ii = codec.dequeueInputBuffer(10000);
                    if (ii >= 0) {
                        ByteBuffer ib = codec.getInputBuffer(ii);
                        int n = ex.readSampleData(ib, 0);
                        if (n < 0) { codec.queueInputBuffer(ii, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); inEos = true; }
                        else { codec.queueInputBuffer(ii, 0, n, ex.getSampleTime(), 0); ex.advance(); }
                    }
                }
                int oi = codec.dequeueOutputBuffer(info, 10000);
                if (oi == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    MediaFormat of = codec.getOutputFormat();
                    if (of.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) channels = Math.max(1, of.getInteger(MediaFormat.KEY_CHANNEL_COUNT));
                    if (of.containsKey(MediaFormat.KEY_SAMPLE_RATE)) rate = Math.max(8000, of.getInteger(MediaFormat.KEY_SAMPLE_RATE));
                    if (of.containsKey("pcm-encoding")) flt = of.getInteger("pcm-encoding") == 4;
                } else if (oi >= 0) {
                    ByteBuffer ob = codec.getOutputBuffer(oi);
                    if (ob != null && info.size > 0) {
                        ob.position(info.offset);
                        ob.limit(info.offset + info.size);
                        ob.order(ByteOrder.nativeOrder());
                        int step = flt ? 4 : 2;
                        int total = info.size / step;
                        long winLen = Math.max(1, rate * 40L / 1000);
                        for (int s = 0; s + channels <= total; s += channels) {
                            double mono = 0;
                            for (int ch = 0; ch < channels; ch++) {
                                double v = flt ? ob.getFloat() * 32768.0 : ob.getShort();
                                mono += v;
                            }
                            mono /= channels;
                            sumSq += mono * mono;
                            winFrames++;
                            frames++;
                            if (winFrames >= winLen) {
                                boolean silent = Math.sqrt(sumSq / winFrames) < LIMIT;
                                long endMs = frames * 1000L / rate;
                                if (silent) { if (runStart < 0) runStart = winStart; }
                                else if (runStart >= 0) {
                                    if (winStart - runStart >= MIN_RUN_MS) add(runStart + KEEP_START_MS, winStart - KEEP_END_MS);
                                    runStart = -1;
                                }
                                winStart = endMs;
                                sumSq = 0; winFrames = 0;
                            }
                        }
                    }
                    boolean eos = (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
                    codec.releaseOutputBuffer(oi, false);
                    if (eos) {
                        long endMs = frames * 1000L / rate;
                        if (runStart >= 0 && endMs - runStart >= MIN_RUN_MS) add(runStart + KEEP_START_MS, endMs);
                        break;
                    }
                }
            }
        } finally {
            try { if (codec != null) { codec.stop(); codec.release(); } } catch (Exception ignored) {}
            try { ex.release(); } catch (Exception ignored) {}
        }
    }
}
