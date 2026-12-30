package io.github.mpdairy.monopaint;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.os.SystemClock;
import android.view.View;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Captures timelapse frames for the active painting session into an app-private scratch folder.
 * All scratch files are deleted immediately after export completes or when the recording is
 * canceled/discarded, and any leftover scratch folders from an abrupt crash are swept at startup.
 */
final class TimelapseRecorder {
    private static final String SCRATCH_ROOT = "timelapse_scratch";
    private static final int MAX_CAPTURE_EDGE = 1920;
    private static final long WET_TICK_MS = 300L;
    private static final long VIEWPORT_TICK_MS = 250L;
    private static final int SURROUND_GRAY = 0xFFE6E6E6;

    private final PaintActivity app;
    private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "MonoPaint-Timelapse");
        t.setDaemon(true);
        return t;
    });

    private volatile boolean recording;
    private volatile boolean cancelled;
    private TimelapsePlan.Mode mode = TimelapsePlan.Mode.CANVAS_ONLY;
    private boolean dithered;
    private int startRotation;
    private File sessionDir;
    private final ArrayList<File> frames = new ArrayList<>();
    private int sourceWidth, sourceHeight;
    private long lastCapturedRevision = -1L;
    private long lastWetCaptureMs;
    private long lastViewportCaptureMs;
    private int frameSequence;

    TimelapseRecorder(PaintActivity app) {
        this.app = app;
    }

    /** Removes any orphaned scratch directories left behind by a previous crashed session. */
    static void cleanupStaleScratch(Context context) {
        File root = new File(context.getCacheDir(), SCRATCH_ROOT);
        if (root.exists()) deleteRecursively(root);
    }

    boolean isRecording() { return recording; }
    TimelapsePlan.Mode mode() { return mode; }
    int startRotation() { return startRotation; }
    boolean isDithered() { return dithered; }

    synchronized int frameCount() { return frames.size(); }

    /** Starts a fresh recording session and captures the initial canvas/screen state. */
    void start(TimelapsePlan.Mode chosenMode, boolean useDithered) {
        if (recording) return;
        mode = chosenMode == null ? TimelapsePlan.Mode.CANVAS_ONLY : chosenMode;
        dithered = useDithered;
        startRotation = app.appRotation;
        lastCapturedRevision = -1L;
        lastWetCaptureMs = 0L;
        lastViewportCaptureMs = 0L;
        frameSequence = 0;
        synchronized (this) {
            frames.clear();
            sourceWidth = 0;
            sourceHeight = 0;
        }
        File root = new File(app.getCacheDir(), SCRATCH_ROOT);
        sessionDir = new File(root, UUID.randomUUID().toString());
        if (!sessionDir.mkdirs() && !sessionDir.isDirectory()) {
            app.message("Could not start timelapse recording");
            sessionDir = null;
            return;
        }
        recording = true;
        cancelled = false;
        captureNow(true);
    }

    /** Called after committed edits (strokes, fills, shapes, layers, undo/redo, imports). */
    void onDocumentChanged() {
        if (!recording || app.pad == null || app.pad.document == null) return;
        captureNow(false);
    }

    /** Called on wet watercolor animation ticks when wet paint visibly advances. */
    void onWetTick() {
        if (!recording) return;
        if (mode != TimelapsePlan.Mode.CANVAS_WET && mode != TimelapsePlan.Mode.VIEWPORT && mode != TimelapsePlan.Mode.FULL_UI) {
            return;
        }
        long now = SystemClock.uptimeMillis();
        if (now - lastWetCaptureMs < WET_TICK_MS) return;
        lastWetCaptureMs = now;
        captureNow(true);
    }

    /** Called when zoom/pan/rotation navigation finishes. */
    void onViewportChanged() {
        if (!recording) return;
        if (mode != TimelapsePlan.Mode.VIEWPORT && mode != TimelapsePlan.Mode.FULL_UI) return;
        long now = SystemClock.uptimeMillis();
        if (now - lastViewportCaptureMs < VIEWPORT_TICK_MS) return;
        lastViewportCaptureMs = now;
        captureNow(true);
    }

    private void captureNow(boolean force) {
        if (!recording || sessionDir == null || app.pad == null || app.pad.document == null) return;
        ToneDocument doc = app.pad.document;
        long rev = doc.revision();
        if (!force && (mode == TimelapsePlan.Mode.CANVAS_ONLY || mode == TimelapsePlan.Mode.CANVAS_WET)
                && rev == lastCapturedRevision) {
            return;
        }
        lastCapturedRevision = rev;

        final File targetDir = sessionDir;
        final int seq = ++frameSequence;
        final int rot = startRotation;

        if (mode == TimelapsePlan.Mode.FULL_UI) {
            Bitmap uiCapture = captureUiBitmap();
            if (uiCapture == null) return;
            worker.execute(() -> {
                try {
                    if (cancelled || sessionDir != targetDir) return;
                    // app.root is already upright inside orientationFrame.
                    writeScratchFrame(targetDir, seq, uiCapture);
                } finally {
                    uiCapture.recycle();
                }
            });
            return;
        }

        // Canvas-only, Canvas+Wet, and Viewport all read from a cheap copy-on-write Snapshot.
        final ToneDocument.Snapshot snapshot = doc.layerSnapshot();
        final boolean useDots = dithered;

        if (mode == TimelapsePlan.Mode.VIEWPORT) {
            final int vw = app.pad.getWidth();
            final int vh = app.pad.getHeight();
            if (vw <= 0 || vh <= 0) return;
            final Matrix pageToView = new Matrix(app.pad.pageToView);
            worker.execute(() -> {
                if (cancelled || sessionDir != targetDir) return;
                Bitmap pageBmp = renderSnapshot(snapshot, useDots);
                Bitmap viewBmp = Bitmap.createBitmap(vw, vh, Bitmap.Config.ARGB_8888);
                try {
                    Canvas c = new Canvas(viewBmp);
                    c.drawColor(SURROUND_GRAY);
                    Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
                    c.drawBitmap(pageBmp, pageToView, p);
                    // DrawingPad and pageToView are already upright inside orientationFrame.
                    writeScratchFrame(targetDir, seq, viewBmp);
                } finally {
                    pageBmp.recycle();
                    viewBmp.recycle();
                }
            });
            return;
        }

        // CANVAS_ONLY or CANVAS_WET
        worker.execute(() -> {
            if (cancelled || sessionDir != targetDir) return;
            Bitmap pageBmp = renderSnapshot(snapshot, useDots);
            Bitmap upright = PageOverview.turned(pageBmp, rot);
            try {
                writeScratchFrame(targetDir, seq, upright);
            } finally {
                if (upright != pageBmp) upright.recycle();
                pageBmp.recycle();
            }
        });
    }

    /** Captures the main PaintActivity stage (canvas + UI, excluding the REC badge) on the UI thread. */
    private Bitmap captureUiBitmap() {
        View target = app.stage != null ? app.stage : app.root;
        if (target == null || target.getWidth() <= 0 || target.getHeight() <= 0) return null;
        int w = target.getWidth();
        int h = target.getHeight();
        float scale = Math.min(1f, MAX_CAPTURE_EDGE / (float) Math.max(w, h));
        int bw = Math.max(16, Math.round(w * scale));
        int bh = Math.max(16, Math.round(h * scale));
        Bitmap bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bmp);
        canvas.scale(bw / (float) w, bh / (float) h);

        View badge = app.timelapseBadge;
        int prevVis = badge != null ? badge.getVisibility() : View.GONE;
        if (badge != null && prevVis == View.VISIBLE) badge.setVisibility(View.INVISIBLE);
        try {
            target.draw(canvas);
        } finally {
            if (badge != null && prevVis == View.VISIBLE) badge.setVisibility(View.VISIBLE);
        }
        return bmp;
    }

    private static Bitmap renderSnapshot(ToneDocument.Snapshot snap, boolean useDithered) {
        int w = snap.width;
        int h = snap.height;
        int[] pixels = new int[w * h];
        ArrayList<ToneDocument.Layer> layers = snap.layers;
        int layerCount = layers.size();
        for (int y = 0; y < h; y++) {
            int row = y * w;
            for (int x = 0; x < w; x++) {
                int i = row + x;
                int tone = 255;
                for (int n = 0; n < layerCount; n++) {
                    ToneDocument.Layer layer = layers.get(n);
                    if (!layer.visible) continue;
                    int a = ((layer.alpha[i] & 255) * layer.opacity + 50) / 100;
                    tone = ((layer.tones[i] & 255) * a + tone * (255 - a) + 127) / 255;
                }
                if (useDithered) {
                    pixels[i] = DotPattern.pixel(tone, x, y);
                } else {
                    int g = DotPattern.exportGray(tone);
                    pixels[i] = 0xFF000000 | (g << 16) | (g << 8) | g;
                }
            }
        }
        return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888);
    }

    @SuppressWarnings("deprecation")
    private void writeScratchFrame(File dir, int seq, Bitmap bitmap) {
        if (!dir.isDirectory()) return;
        Bitmap toWrite = bitmap;
        int w = bitmap.getWidth();
        int h = bitmap.getHeight();
        int longEdge = Math.max(w, h);
        if (longEdge > MAX_CAPTURE_EDGE) {
            float scale = MAX_CAPTURE_EDGE / (float) longEdge;
            int sw = Math.max(16, Math.round(w * scale));
            int sh = Math.max(16, Math.round(h * scale));
            toWrite = Bitmap.createScaledBitmap(bitmap, sw, sh, true);
        }
        File outFile = new File(dir, String.format(Locale.US, "frame_%06d.tmp", seq));
        try (OutputStream out = new BufferedOutputStream(new FileOutputStream(outFile), 16384)) {
            if (!toWrite.compress(Bitmap.CompressFormat.WEBP, 90, out)) {
                outFile.delete();
                return;
            }
            out.flush();
            synchronized (this) {
                if (sessionDir == dir) {
                    frames.add(outFile);
                    if (sourceWidth == 0) {
                        sourceWidth = toWrite.getWidth();
                        sourceHeight = toWrite.getHeight();
                    }
                } else {
                    outFile.delete();
                }
            }
        } catch (IOException ignored) {
            outFile.delete();
        } finally {
            if (toWrite != bitmap) toWrite.recycle();
        }
    }

    /** Immutable handoff of a stopped recording session ready for export or discard. */
    static final class Session {
        final File scratchDir;
        final List<File> frames;
        final int sourceWidth, sourceHeight;
        final int startRotation;
        final TimelapsePlan.Mode mode;

        Session(File scratchDir, List<File> frames, int sourceWidth, int sourceHeight,
                int startRotation, TimelapsePlan.Mode mode) {
            this.scratchDir = scratchDir;
            this.frames = frames;
            this.sourceWidth = sourceWidth;
            this.sourceHeight = sourceHeight;
            this.startRotation = startRotation;
            this.mode = mode;
        }

        /** Deletes every internal scratch file and the session directory. */
        void cleanup() {
            if (scratchDir != null && scratchDir.exists()) {
                deleteRecursively(scratchDir);
            }
        }
    }

    interface StoppedCallback {
        void onStopped(Session session);
    }

    /**
     * Stops capturing new frames, waits for any in-flight background frame writes to finish,
     * and invokes {@code callback} on the UI thread with the completed {@link Session}.
     */
    void stop(StoppedCallback callback) {
        if (!recording) return;
        // Force-capture the finished artwork before stopping, and let all queued frames drain.
        captureNow(true);
        recording = false;
        final File dir = sessionDir;
        final int rot = startRotation;
        final TimelapsePlan.Mode recordedMode = mode;
        worker.execute(() -> {
            List<File> copy;
            int sw, sh;
            synchronized (this) {
                copy = new ArrayList<>(frames);
                sw = sourceWidth;
                sh = sourceHeight;
                frames.clear();
                sessionDir = null;
                sourceWidth = 0;
                sourceHeight = 0;
            }
            Session session = new Session(dir, copy, sw, sh, rot, recordedMode);
            app.runOnUiThread(() -> {
                if (app.isDestroyed()) {
                    session.cleanup();
                } else {
                    callback.onStopped(session);
                }
            });
        });
    }

    /** Immediately stops recording and deletes all internal scratch files. */
    void cancelAndCleanup() {
        recording = false;
        cancelled = true;
        final File dir;
        synchronized (this) {
            dir = sessionDir;
            sessionDir = null;
            frames.clear();
            sourceWidth = 0;
            sourceHeight = 0;
        }
        if (dir != null) {
            worker.execute(() -> deleteRecursively(dir));
        }
    }

    void shutdown() {
        cancelAndCleanup();
        worker.shutdown();
    }

    static void deleteRecursively(File file) {
        if (file == null || !file.exists()) return;
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children != null) {
                for (File child : children) deleteRecursively(child);
            }
        }
        file.delete();
    }
}
