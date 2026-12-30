package io.github.mpdairy.monopaint;

import java.util.Locale;

/**
 * Pure-Java configuration, frame sampling, and output dimension logic for timelapse recording
 * and MP4 export. Kept Android-free so host unit tests can verify all pacing and sizing rules.
 */
final class TimelapsePlan {
    static final int DEFAULT_FPS = 24;
    static final int[] FPS_OPTIONS = {15, 24, 30};
    static final int[] HOLD_SECONDS_OPTIONS = {0, 2, 3, 5};
    static final int DEFAULT_HOLD_SECONDS = 2;
    /** Maximum long edge when encoding Native resolution so hardware H.264 encoders stay within limits. */
    static final int MAX_NATIVE_EDGE = 2560;
    /** Minimum valid H.264 output side (multiple of 16). */
    static final int MIN_SIDE = 16;

    enum Mode {
        CANVAS_ONLY("Canvas only",
                "Fixed full-page view of your artwork. Ignores zoom, pan, and toolbars."),
        CANVAS_WET("Canvas + wet watercolor",
                "Fixed full-page view that also captures wet watercolor flowing and settling."),
        VIEWPORT("Viewport (zoom & pan)",
                "Follows your live zoom, pan, and canvas rotation as you work."),
        FULL_UI("Full UI",
                "Captures the canvas along with toolbars, color bar, and header controls.");

        final String label;
        final String description;

        Mode(String label, String description) {
            this.label = label;
            this.description = description;
        }

        static Mode fromName(String name) {
            if (name == null) return CANVAS_ONLY;
            try { return valueOf(name); }
            catch (IllegalArgumentException ignored) { return CANVAS_ONLY; }
        }
    }

    enum DurationPreset {
        FULL("Full speed", 0),
        SEC_15("Fit to 15 s", 15),
        SEC_30("Fit to 30 s", 30),
        SEC_60("Fit to 60 s", 60);

        final String label;
        final int targetSeconds;

        DurationPreset(String label, int targetSeconds) {
            this.label = label;
            this.targetSeconds = targetSeconds;
        }

        static DurationPreset fromName(String name) {
            if (name == null) return FULL;
            try { return valueOf(name); }
            catch (IllegalArgumentException ignored) { return FULL; }
        }
    }

    enum ResolutionPreset {
        P720("720p", 1280),
        P1080("1080p", 1920),
        NATIVE("Native", MAX_NATIVE_EDGE);

        final String label;
        final int maxLongEdge;

        ResolutionPreset(String label, int maxLongEdge) {
            this.label = label;
            this.maxLongEdge = maxLongEdge;
        }

        static ResolutionPreset fromName(String name) {
            if (name == null) return P1080;
            try { return valueOf(name); }
            catch (IllegalArgumentException ignored) { return P1080; }
        }
    }

    private TimelapsePlan() { }

    static int clampFps(int fps) {
        for (int allowed : FPS_OPTIONS) if (allowed == fps) return fps;
        return DEFAULT_FPS;
    }

    static int clampHoldSeconds(int seconds) {
        for (int allowed : HOLD_SECONDS_OPTIONS) if (allowed == seconds) return seconds;
        return DEFAULT_HOLD_SECONDS;
    }

    /**
     * Selects ordered 0-based frame indices to include in the exported video.
     * When {@code preset} has a target duration shorter than the full sequence, frames are
     * uniformly sampled while always preserving the first and last frame.
     */
    static int[] selectFrameIndices(int capturedCount, DurationPreset preset, int fps) {
        if (capturedCount <= 0) return new int[0];
        int safeFps = clampFps(fps);
        if (preset == null || preset.targetSeconds <= 0) {
            int[] all = new int[capturedCount];
            for (int i = 0; i < capturedCount; i++) all[i] = i;
            return all;
        }
        int targetFrames = Math.max(2, preset.targetSeconds * safeFps);
        if (capturedCount <= targetFrames) {
            int[] all = new int[capturedCount];
            for (int i = 0; i < capturedCount; i++) all[i] = i;
            return all;
        }
        int[] selected = new int[targetFrames];
        for (int i = 0; i < targetFrames; i++) {
            int idx = (int) Math.round((double) i * (capturedCount - 1) / (targetFrames - 1));
            selected[i] = Math.max(0, Math.min(capturedCount - 1, idx));
        }
        selected[0] = 0;
        selected[targetFrames - 1] = capturedCount - 1;
        return selected;
    }

    /** Number of extra final frames appended to hold the finished artwork on screen. */
    static int holdFrameCount(int holdSeconds, int fps) {
        return Math.max(0, clampHoldSeconds(holdSeconds)) * clampFps(fps);
    }

    /**
     * Computes H.264-friendly output dimensions (multiples of 16, preserving aspect ratio)
     * fitting inside the preset's maximum long edge.
     */
    static int[] outputDimensions(int srcWidth, int srcHeight, ResolutionPreset preset) {
        int w = Math.max(1, srcWidth);
        int h = Math.max(1, srcHeight);
        int limit = (preset == null ? ResolutionPreset.P1080 : preset).maxLongEdge;
        int longEdge = Math.max(w, h);
        double scale = longEdge > limit ? (double) limit / longEdge : 1.0;
        int outW = roundTo16(w * scale);
        int outH = roundTo16(h * scale);
        return new int[]{outW, outH};
    }

    private static int roundTo16(double value) {
        int rounded = ((int) Math.round(value / 16.0)) * 16;
        return Math.max(MIN_SIDE, rounded);
    }

    /** Human-readable estimated video duration and frame count summary for the export dialog. */
    static String formatSummary(int capturedCount, DurationPreset preset, int fps, int holdSeconds) {
        int safeFps = clampFps(fps);
        int[] selected = selectFrameIndices(capturedCount, preset, safeFps);
        int hold = selected.length > 0 ? holdFrameCount(holdSeconds, safeFps) : 0;
        int totalFrames = selected.length + hold;
        double seconds = totalFrames / (double) safeFps;
        if (seconds < 60.0) {
            return String.format(Locale.US, "~%.1f s (%d frames at %d fps)", seconds, totalFrames, safeFps);
        }
        int mins = (int) (seconds / 60.0);
        int secs = (int) Math.round(seconds - mins * 60.0);
        if (secs == 60) { mins++; secs = 0; }
        return String.format(Locale.US, "~%d:%02d (%d frames at %d fps)", mins, secs, totalFrames, safeFps);
    }
}
