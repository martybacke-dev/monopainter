package io.github.mpdairy.monopaint;

/**
 * Pure-Java state, range, and layout math for the pen-only quick brush-size sliders
 * that sit beside the left/right control panel (or snap to the screen edge when hidden).
 *
 * <p>Kept free of Android imports so host unit checks can verify every mode, clamping,
 * value-to-position, and visibility rule directly.
 */
final class BrushSizeSliders {
    static final boolean DEFAULT_ENABLED = true;
    static final boolean DEFAULT_HOVER_ONLY = true;
    static final int MIN_OPACITY = 15;
    static final int MAX_OPACITY = 100;
    static final int DEFAULT_OPACITY = 25;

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

    /** Whether the slider view should be visible right now. */
    static boolean shouldShow(boolean enabled, boolean hoverOnly, Mode mode,
                              boolean penHovering, boolean dragging,
                              boolean canvasCovered, boolean strokeActive) {
        if (!enabled || mode == Mode.HIDDEN || canvasCovered) return false;
        if (dragging) return true;
        if (strokeActive) return !hoverOnly;
        return !hoverOnly || penHovering;
    }

    /**
     * Effective alpha (0–255) for drawing the slider tracks and thumbs.
     * When the pen hovers directly over the sliders or drags a thumb, they darken to full opacity.
     */
    static int effectiveAlpha(int idleOpacityPercent, boolean penOverSlider, boolean dragging) {
        if (dragging || penOverSlider) return 255;
        return Math.round(255f * clampOpacity(idleOpacityPercent) / 100f);
    }

    /**
     * Normalized position in [0, 1] where 0 is furthest down (smallest size) and 1 is furthest up (largest size).
     */
    static float fractionForValue(int value, int min, int max) {
        if (max <= min) return 0f;
        int clamped = Math.max(min, Math.min(max, value));
        return (clamped - min) / (float) (max - min);
    }

    /**
     * Maps a vertical coordinate {@code y} along a track from {@code trackTop} (largest)
     * to {@code trackBottom} (smallest) back to an integer value in {@code [min, max]}.
     */
    static int valueForY(float y, float trackTop, float trackBottom, int min, int max) {
        if (max <= min || trackBottom <= trackTop) return min;
        float fraction = (trackBottom - y) / (trackBottom - trackTop);
        fraction = Math.max(0f, Math.min(1f, fraction));
        return Math.max(min, Math.min(max, min + Math.round(fraction * (max - min))));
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

    /** Applies a new maximum size to {@code base}, clamping minimum down if max drops below min. */
    static ToolSettings applyMax(ToolSettings base, int value) {
        if (base == null) return null;
        int limit = ToolSettings.sizeLimit(base.head);
        int newMax = Math.max(2, Math.min(limit, value));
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
