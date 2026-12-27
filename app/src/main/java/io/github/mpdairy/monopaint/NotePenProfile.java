package io.github.mpdairy.monopaint;

import java.util.Arrays;
import java.util.Locale;

/**
 * Pure-Java preset and attribute state for Supernote Note-style pens:
 * Needle-point Pen, Ink Pen, Calligraphy Pen, and Marker.
 * Each preset stores its own thickness (in tenths of mm) and shade (0..255).
 */
final class NotePenProfile {
    enum Kind {
        NEEDLE_POINT, INK_PEN, CALLIGRAPHY_PEN, MARKER
    }

    /** Four shades matching MonoPaint's default palette: White, Light grey, Dark grey, Black. */
    static final int[] SHADES = {255, 225, 162, 0};

    private static final int[] NEEDLE_STEPS = {1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 15, 20};
    private static final int[] INK_STEPS = {3, 4, 5, 6, 7, 8, 9, 10, 15, 20};
    private static final int[] CALLIGRAPHY_STEPS = {5, 6, 7, 8, 9, 10, 15, 20};
    private static final int[] MARKER_STEPS = {};

    final Kind kind;
    private int activeIndex;
    private int[] widthsTenths;
    private int[] shades;

    private NotePenProfile(Kind kind, int activeIndex, int[] widthsTenths, int[] shades) {
        this.kind = kind;
        this.activeIndex = activeIndex;
        this.widthsTenths = widthsTenths;
        this.shades = shades;
    }

    static NotePenProfile defaults(Kind kind) {
        switch (kind) {
            case NEEDLE_POINT:
                return new NotePenProfile(kind, 1, new int[]{1, 3, 10, 20}, new int[]{0, 0, 0, 0});
            case INK_PEN:
                return new NotePenProfile(kind, 0, new int[]{8, 15, 20}, new int[]{0, 0, 0});
            case CALLIGRAPHY_PEN:
                return new NotePenProfile(kind, 1, new int[]{5, 7, 10}, new int[]{0, 0, 0});
            case MARKER:
                return new NotePenProfile(kind, 0, new int[]{44}, new int[]{162});
            default:
                throw new IllegalArgumentException("Unknown Note pen kind: " + kind);
        }
    }

    static NotePenProfile restore(Kind kind, int activeIndex, int[] widths, int[] shades) {
        NotePenProfile base = defaults(kind);
        if (widths == null || shades == null || widths.length != base.widthsTenths.length || shades.length != base.shades.length) {
            return base;
        }
        int[] cleanWidths = new int[widths.length];
        int[] cleanShades = new int[shades.length];
        int[] allowed = allowedSteps(kind);
        for (int i = 0; i < widths.length; i++) {
            cleanWidths[i] = allowed.length == 0 ? base.widthsTenths[i] : nearestAllowed(allowed, widths[i]);
            cleanShades[i] = nearestShade(shades[i]);
        }
        int idx = Math.max(0, Math.min(cleanWidths.length - 1, activeIndex));
        return new NotePenProfile(kind, idx, cleanWidths, cleanShades);
    }

    static int[] allowedSteps(Kind kind) {
        switch (kind) {
            case NEEDLE_POINT: return NEEDLE_STEPS;
            case INK_PEN: return INK_STEPS;
            case CALLIGRAPHY_PEN: return CALLIGRAPHY_STEPS;
            case MARKER: return MARKER_STEPS;
            default: return MARKER_STEPS;
        }
    }

    static String shadeName(int shade) {
        switch (nearestShade(shade)) {
            case 255: return "White";
            case 225: return "Light grey";
            case 162: return "Dark grey";
            default: return "Black";
        }
    }

    static int nearestShade(int shade) {
        int best = SHADES[0];
        int bestDist = Math.abs(shade - best);
        for (int candidate : SHADES) {
            int dist = Math.abs(shade - candidate);
            if (dist < bestDist) {
                best = candidate;
                bestDist = dist;
            }
        }
        return best;
    }

    private static int nearestAllowed(int[] allowed, int value) {
        int best = allowed[0];
        int bestDist = Math.abs(value - best);
        for (int candidate : allowed) {
            int dist = Math.abs(value - candidate);
            if (dist < bestDist) {
                best = candidate;
                bestDist = dist;
            }
        }
        return best;
    }

    boolean hasWidthControls() {
        return kind != Kind.MARKER;
    }

    int presetCount() {
        return widthsTenths.length;
    }

    int activeIndex() {
        return activeIndex;
    }

    int widthTenths(int index) {
        return widthsTenths[index];
    }

    int activeWidthTenths() {
        return widthsTenths[activeIndex];
    }

    int shade(int index) {
        return shades[index];
    }

    int activeShade() {
        return shades[activeIndex];
    }

    void selectPreset(int index) {
        if (index < 0 || index >= widthsTenths.length) {
            throw new IllegalArgumentException("Invalid preset index: " + index);
        }
        activeIndex = index;
    }

    boolean canStepWidth(int delta) {
        int[] allowed = allowedSteps(kind);
        if (allowed.length == 0) return false;
        int pos = stepIndex(allowed, widthsTenths[activeIndex]);
        int next = pos + delta;
        return next >= 0 && next < allowed.length;
    }

    boolean stepWidth(int delta) {
        int[] allowed = allowedSteps(kind);
        if (allowed.length == 0) return false;
        int pos = stepIndex(allowed, widthsTenths[activeIndex]);
        int next = pos + delta;
        if (next < 0 || next >= allowed.length) return false;
        widthsTenths[activeIndex] = allowed[next];
        return true;
    }

    int activeStepIndex() {
        int[] allowed = allowedSteps(kind);
        if (allowed.length == 0) return 0;
        return stepIndex(allowed, widthsTenths[activeIndex]);
    }

    boolean setActiveStepIndex(int index) {
        int[] allowed = allowedSteps(kind);
        if (allowed.length == 0) return false;
        int clamped = Math.max(0, Math.min(allowed.length - 1, index));
        if (widthsTenths[activeIndex] == allowed[clamped]) return false;
        widthsTenths[activeIndex] = allowed[clamped];
        return true;
    }

    private static int stepIndex(int[] allowed, int value) {
        for (int i = 0; i < allowed.length; i++) {
            if (allowed[i] == value) return i;
        }
        return 0;
    }

    void setActiveShade(int shade) {
        shades[activeIndex] = nearestShade(shade);
    }

    void restoreDefaults() {
        NotePenProfile d = defaults(kind);
        this.activeIndex = d.activeIndex;
        this.widthsTenths = d.widthsTenths;
        this.shades = d.shades;
    }

    boolean isModified() {
        NotePenProfile d = defaults(kind);
        return activeIndex != d.activeIndex
                || !Arrays.equals(widthsTenths, d.widthsTenths)
                || !Arrays.equals(shades, d.shades);
    }

    NotePenProfile copy() {
        return new NotePenProfile(kind, activeIndex,
                Arrays.copyOf(widthsTenths, widthsTenths.length),
                Arrays.copyOf(shades, shades.length));
    }

    static String formatMm(int tenths) {
        return String.format(Locale.US, "%.1f", tenths / 10f);
    }

    String widthCaption() {
        return hasWidthControls() ? formatMm(activeWidthTenths()) : null;
    }

    /** Converts the active preset into MonoPaint's underlying {@link ToolSettings}. */
    ToolSettings toToolSettings() {
        int tenths = activeWidthTenths();
        switch (kind) {
            case NEEDLE_POINT: {
                // Fixed width, non-pressure-sensitive round pen.
                int px = Math.max(2, Math.round(tenths * 1.1811f));
                return ToolSettings.defaults(ToolSettings.Tool.BRUSH, ToolSettings.Head.ROUND)
                        .size(px).minimum(px);
            }
            case INK_PEN: {
                // Pressure-sensitive variable width pen that tapers cleanly at start.
                int maxPx = Math.max(4, Math.round(tenths * 1.55f));
                int minPx = Math.max(1, Math.round(maxPx * 0.18f));
                return ToolSettings.defaults(ToolSettings.Tool.BRUSH, ToolSettings.Head.ROUND)
                        .size(maxPx).minimum(minPx).pressureResponse(35);
            }
            case CALLIGRAPHY_PEN: {
                // Directional calligraphy pen: thick downstrokes, medium upstrokes, thin cross-strokes + pressure.
                int maxPx = Math.max(10, Math.round(tenths * 2.5f));
                int minPx = Math.max(2, Math.round(maxPx * 0.12f));
                return ToolSettings.defaults(ToolSettings.Tool.BRUSH, ToolSettings.Head.ROUND)
                        .size(maxPx).minimum(minPx).pressureResponse(40);
            }
            case MARKER: {
                // Pressure-sensitive flat marker with squared start and end strokes.
                return ToolSettings.defaults(ToolSettings.Tool.BRUSH, ToolSettings.Head.FLAT)
                        .size(56).minimum(24).headThickness(20).pressureResponse(40);
            }
            default:
                return ToolSettings.defaults(ToolSettings.Tool.BRUSH, ToolSettings.Head.ROUND);
        }
    }

    /**
     * Directional width multiplier for the Calligraphy Pen given stroke movement (dx, dy)
     * and the upright screen's physical "down" unit vector (downX, downY) in page space.
     * Downstrokes are heaviest (1.0), upstrokes are medium (0.55), and horizontal
     * cross-strokes are thinnest (0.22), transitioning smoothly with dot^2.
     */
    static float calligraphyDirectionFactor(float dx, float dy, float downX, float downY) {
        float len = (float) Math.hypot(dx, dy);
        if (len < 1e-4f) return 0.55f;
        float dot = (dx * downX + dy * downY) / len;
        dot = Math.max(-1f, Math.min(1f, dot));
        float sq = dot * dot;
        return dot >= 0f ? 0.22f + 0.78f * sq : 0.22f + 0.33f * sq;
    }
}
