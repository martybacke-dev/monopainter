package io.github.mpdairy.monopaint;

/**
 * Pure-Java state, non-linear relative range math, and visibility rules for the pen-only
 * quick brush-size sliders that sit beside the side control panel (or snap to the screen
 * edge when hidden).
 *
 * <p>Kept free of Android imports so host unit checks can verify every mode, clamping,
 * non-linear curve, relative fine-tuning, and visibility rule directly.
 */
final class BrushSizeSliders {
    static final boolean DEFAULT_ENABLED = true;
    static final boolean DEFAULT_HOVER_ONLY = true;
    static final int MIN_OPACITY = 15;
    static final int MAX_OPACITY = 100;
    static final int DEFAULT_OPACITY = 25;

    /** Fraction of track travel dedicated to fine adjustment (~bottom 1/3rd). */
    static final float FINE_FRACTION = 1f / 3f;
    /** Visual non-linear breakpoint for Min slider (bottom 1/3rd = 1..10). */
    static final int MIN_FINE_BREAK = 10;
    /** Visual non-linear breakpoint for Max slider (wider fine range in bottom 1/3rd = 2..25). */
    static final int MAX_FINE_BREAK = 25;
    /** Relative fine-tuning span (+/- px) over the first 1/3rd of drag travel for Min/Single. */
    static final int MIN_RELATIVE_FINE_SPAN = 5;
    /** Relative fine-tuning span (+/- px) over the first 1/3rd of drag travel for Max. */
    static final int MAX_RELATIVE_FINE_SPAN = 10;

    enum Mode {
        /** Tool has no brush size (Fill, Shapes, Lasso, or Note marker without width steps). */
        HIDDEN,
        /** Single-width brush (Monoline, Technical Pencil, Technical Fineliner, or Note pen). */
        SINGLE,
        /** Variable-width brush, eraser, or blending stump: top slider = min, bottom slider = max. */
        DUAL
    }

    enum Slider {
        NONE,
        MIN,
        MAX,
        SINGLE
    }

    static int clampOpacity(int percent) {
        return Math.max(MIN_OPACITY, Math.min(MAX_OPACITY, percent));
    }

    static String opacityDescription(int percent) {
        int clamped = clampOpacity(percent);
        String word = clamped <= 35 ? "Faint" : clamped < 75 ? "Medium" : "Dark";
        return clamped + "% (" + word + ")";
    }

    /**
     * Resolves whether the sliders are active for the current tool.
     * Active only for brushes, eraser, and blending stump ({@link ToolSettings#supportsCursor()}).
     */
    static Mode resolveMode(ToolSettings settings, boolean monoline, NotePenProfile noteProfile,
                            boolean technicalPencil, boolean technicalFineliner) {
        if (settings == null || !settings.supportsCursor()) return Mode.HIDDEN;
        if (noteProfile != null) {
            return noteProfile.hasWidthControls() ? Mode.SINGLE : Mode.HIDDEN;
        }
        if (monoline || technicalPencil || technicalFineliner) {
            return Mode.SINGLE;
        }
        return Mode.DUAL;
    }

    /**
     * Whether the slider view should be visible right now.
     * In hover-only mode, visibility only triggers when the pen is within a few pixels of
     * the slider ({@code penNearSlider}) or actively dragging it.
     */
    static boolean shouldShow(boolean enabled, boolean hoverOnly, Mode mode,
                              boolean penNearSlider, boolean dragging,
                              boolean canvasCovered, boolean strokeActive) {
        if (!enabled || mode == Mode.HIDDEN || canvasCovered) return false;
        if (dragging) return true;
        if (strokeActive) return !hoverOnly;
        return !hoverOnly || penNearSlider;
    }

    /**
     * Effective alpha (0–255) for drawing the slider tracks and thumbs.
     * Darkens to full opacity only when the pen is within proximity of the slider or dragging it.
     */
    static int effectiveAlpha(int idleOpacityPercent, boolean penNearSlider, boolean dragging) {
        if (dragging || penNearSlider) return 255;
        return Math.round(255f * clampOpacity(idleOpacityPercent) / 100f);
    }

    /**
     * Non-linear normalized thumb position in [0, 1] where 0 is furthest down (smallest size)
     * and 1 is furthest up (largest size).
     *
     * <p>The bottom 1/3rd covers {@code min..fineBreak} for fine resolution; the top 2/3rds
     * covers {@code fineBreak..max}. Discrete step ranges (span <= 15) stay linear.
     */
    static float fractionForValue(int value, int min, int max, int fineBreak) {
        if (max <= min) return 0f;
        int clamped = Math.max(min, Math.min(max, value));
        if (max - min <= 15 || fineBreak <= min || fineBreak >= max) {
            return (clamped - min) / (float) (max - min);
        }
        if (clamped <= fineBreak) {
            return FINE_FRACTION * (clamped - min) / (float) (fineBreak - min);
        }
        return FINE_FRACTION + (1f - FINE_FRACTION) * (clamped - fineBreak) / (float) (max - fineBreak);
    }

    /**
     * Computes a new brush size relative to {@code anchor} (the last-set size) from vertical
     * drag distance {@code dy = dragStartY - currentY} (positive = dragging up / larger,
     * negative = dragging down / smaller).
     *
     * <p>The first 1/3rd of track travel adjusts finely by {@code +/- fineSpan} pixels
     * ({@code +/-5} for Min, {@code +/-10} for Max). Dragging beyond 1/3rd smoothly traverses
     * the remaining range to {@code min} or {@code max}. Discrete step ranges (span <= 15)
     * adjust linearly.
     */
    static int relativeValue(int anchor, float dy, float trackHeight, int min, int max, int fineSpan) {
        if (max <= min || trackHeight <= 0f) return Math.max(min, Math.min(max, anchor));
        int base = Math.max(min, Math.min(max, anchor));
        float norm = dy / trackHeight;
        if (max - min <= 15) {
            int val = base + Math.round(norm * (max - min));
            return Math.max(min, Math.min(max, val));
        }
        float absNorm = Math.abs(norm);
        int sign = norm >= 0f ? 1 : -1;
        int span = Math.max(1, fineSpan);
        float delta;
        if (absNorm <= FINE_FRACTION) {
            delta = sign * (absNorm / FINE_FRACTION) * span;
        } else {
            float coarseT = Math.min(1f, (absNorm - FINE_FRACTION) / (1f - FINE_FRACTION));
            if (sign > 0) {
                int remainingUp = Math.max(0, max - (base + span));
                delta = span + coarseT * remainingUp;
            } else {
                int remainingDown = Math.max(0, (base - span) - min);
                delta = -(span + coarseT * remainingDown);
            }
        }
        int result = base + Math.round(delta);
        return Math.max(min, Math.min(max, result));
    }

    /** Applies a new minimum size to {@code base}, pushing maximum up if min exceeds max. */
    static ToolSettings applyMin(ToolSettings base, int value) {
        if (base == null) return null;
        int limit = ToolSettings.sizeLimit(base.head);
        int newMin = Math.max(1, Math.min(limit, value));
        int newMax = Math.max(2, Math.max(base.maximum, newMin));
        if (newMin == base.minimum && newMax == base.maximum) return base;
        ToolSettings updated = newMax != base.maximum ? base.size(newMax) : base;
        return updated.minimum(newMin);
    }

    /** Applies a new maximum size to {@code base}, clamping at current minimum so minimum never changes. */
    static ToolSettings applyMax(ToolSettings base, int value) {
        if (base == null) return null;
        int limit = ToolSettings.sizeLimit(base.head);
        int floor = Math.max(2, base.minimum);
        int newMax = Math.max(floor, Math.min(limit, value));
        if (newMax == base.maximum) return base;
        return base.size(newMax);
    }

    /** Applies a single fixed width (monoline) to {@code base}. */
    static ToolSettings applySingleWidth(ToolSettings base, int value) {
        if (base == null) return null;
        int limit = ToolSettings.sizeLimit(base.head);
        int width = Math.max(2, Math.min(limit, value));
        if (width == base.maximum && width == base.minimum) return base;
        return base.size(width).minimum(width);
    }
}
