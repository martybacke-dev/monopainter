package io.github.mpdairy.monopaint;

/** Host unit checks for {@link BrushSizeSliders}. */
public final class BrushSizeSlidersChecks {
    public static void main(String[] args) {
        checkDefaults();
        checkModes();
        checkVisibility();
        checkOpacityAndAlpha();
        checkNonLinearFraction();
        checkRelativeDrag();
        checkApplyMinAndMax();
        System.out.println("BrushSizeSlidersChecks passed");
    }

    private static void checkDefaults() {
        check(BrushSizeSliders.DEFAULT_ENABLED, "Sliders must be active by default");
        check(BrushSizeSliders.DEFAULT_HOVER_ONLY, "Sliders must default to hover-only");
        check(BrushSizeSliders.DEFAULT_OPACITY == 25, "Sliders must default to faint (25%) opacity");
        check(BrushSizeSliders.opacityDescription(25).contains("Faint"), "Default opacity label should say Faint");
        check(BrushSizeSliders.opacityDescription(55).contains("Medium"), "Mid opacity label should say Medium");
        check(BrushSizeSliders.opacityDescription(90).contains("Dark"), "High opacity label should say Dark");
    }

    private static void checkModes() {
        check(BrushSizeSliders.resolveMode(ToolSettings.defaults(ToolSettings.Tool.BRUSH), false, null, false, false)
                == BrushSizeSliders.Mode.DUAL, "Regular brush should use dual min/max sliders");
        check(BrushSizeSliders.resolveMode(ToolSettings.defaults(ToolSettings.Tool.PENCIL), false, null, false, false)
                == BrushSizeSliders.Mode.DUAL, "Pencil should use dual min/max sliders");
        check(BrushSizeSliders.resolveMode(ToolSettings.defaults(ToolSettings.Tool.AIRBRUSH), false, null, false, false)
                == BrushSizeSliders.Mode.DUAL, "Airbrush should use dual min/max sliders");
        check(BrushSizeSliders.resolveMode(ToolSettings.defaults(ToolSettings.Tool.BRUSH_PEN), false, null, false, false)
                == BrushSizeSliders.Mode.DUAL, "Brush pen should use dual min/max sliders");
        check(BrushSizeSliders.resolveMode(ToolSettings.defaults(ToolSettings.Tool.ERASER), false, null, false, false)
                == BrushSizeSliders.Mode.DUAL, "Eraser should use dual min/max sliders");
        check(BrushSizeSliders.resolveMode(ToolSettings.defaults(ToolSettings.Tool.SOFTEN), false, null, false, false)
                == BrushSizeSliders.Mode.DUAL, "Blending stump should use dual min/max sliders");

        check(BrushSizeSliders.resolveMode(ToolSettings.defaults(ToolSettings.Tool.FILL), false, null, false, false)
                == BrushSizeSliders.Mode.HIDDEN, "Fill must hide sliders");
        check(BrushSizeSliders.resolveMode(ToolSettings.defaults(ToolSettings.Tool.SHAPES), false, null, false, false)
                == BrushSizeSliders.Mode.HIDDEN, "Shapes must hide sliders");
        check(BrushSizeSliders.resolveMode(ToolSettings.defaults(ToolSettings.Tool.LASSO), false, null, false, false)
                == BrushSizeSliders.Mode.HIDDEN, "Lasso must hide sliders");

        check(BrushSizeSliders.resolveMode(ToolSettings.defaults(ToolSettings.Tool.BRUSH), true, null, false, false)
                == BrushSizeSliders.Mode.SINGLE, "Monoline brush should use single width slider");
        check(BrushSizeSliders.resolveMode(ToolSettings.defaults(ToolSettings.Tool.PENCIL), false, null, true, false)
                == BrushSizeSliders.Mode.SINGLE, "Technical pencil should use single width slider");
        check(BrushSizeSliders.resolveMode(ToolSettings.defaults(ToolSettings.Tool.BRUSH), false, null, false, true)
                == BrushSizeSliders.Mode.SINGLE, "Technical fineliner should use single width slider");
        NotePenProfile ink = NotePenProfile.defaults(NotePenProfile.Kind.INK_PEN);
        check(BrushSizeSliders.resolveMode(ink.toToolSettings(), false, ink, false, false)
                == BrushSizeSliders.Mode.SINGLE, "Note pen with width controls should use single slider");
        NotePenProfile marker = NotePenProfile.defaults(NotePenProfile.Kind.MARKER);
        check(BrushSizeSliders.resolveMode(marker.toToolSettings(), false, marker, false, false)
                == BrushSizeSliders.Mode.HIDDEN, "Note marker without width controls should hide sliders");
    }

    private static void checkVisibility() {
        check(!BrushSizeSliders.shouldShow(false, false, BrushSizeSliders.Mode.DUAL, true, false, false, false),
                "Disabled sliders must never show");
        check(!BrushSizeSliders.shouldShow(true, false, BrushSizeSliders.Mode.HIDDEN, true, false, false, false),
                "HIDDEN mode must never show");
        check(!BrushSizeSliders.shouldShow(true, true, BrushSizeSliders.Mode.DUAL, false, false, false, false),
                "Hover-only hides when pen is not near sliders");
        check(BrushSizeSliders.shouldShow(true, true, BrushSizeSliders.Mode.DUAL, true, false, false, false),
                "Hover-only shows when pen is within slider proximity");
        check(!BrushSizeSliders.shouldShow(true, true, BrushSizeSliders.Mode.DUAL, true, false, false, true),
                "Hover-only hides while actively drawing a canvas stroke");
        check(BrushSizeSliders.shouldShow(true, true, BrushSizeSliders.Mode.DUAL, false, true, false, false),
                "Hover-only stays visible while dragging a slider");
        check(BrushSizeSliders.shouldShow(true, false, BrushSizeSliders.Mode.DUAL, false, false, false, false),
                "Always-on stays visible when pen is away");
        check(BrushSizeSliders.shouldShow(true, false, BrushSizeSliders.Mode.DUAL, false, false, false, true),
                "Always-on stays visible during canvas strokes");
        check(!BrushSizeSliders.shouldShow(true, false, BrushSizeSliders.Mode.DUAL, true, false, true, false),
                "Covered canvas must hide sliders");
    }

    private static void checkOpacityAndAlpha() {
        check(BrushSizeSliders.clampOpacity(0) == BrushSizeSliders.MIN_OPACITY, "Opacity clamps at min");
        check(BrushSizeSliders.clampOpacity(150) == BrushSizeSliders.MAX_OPACITY, "Opacity clamps at max");
        int idle = BrushSizeSliders.effectiveAlpha(25, false, false);
        check(idle >= 60 && idle <= 68, "25% idle alpha should be ~64, got " + idle);
        check(BrushSizeSliders.effectiveAlpha(25, true, false) == 255, "Proximity hover darkens to 255");
        check(BrushSizeSliders.effectiveAlpha(25, false, true) == 255, "Dragging slider darkens to 255");
    }

    private static void checkNonLinearFraction() {
        // Min slider: bottom 1/3rd covers 1..10, top 2/3rds covers 10..128.
        check(Math.abs(BrushSizeSliders.fractionForValue(1, 1, 128, 10) - 0f) < 1e-5f, "Min value maps to bottom (0)");
        check(Math.abs(BrushSizeSliders.fractionForValue(10, 1, 128, 10) - (1f / 3f)) < 1e-5f, "Value 10 maps to 1/3rd");
        check(Math.abs(BrushSizeSliders.fractionForValue(128, 1, 128, 10) - 1f) < 1e-5f, "Max value maps to top (1)");
        // Max slider: wider fine range in bottom 1/3rd (2..25), top 2/3rds covers 25..128.
        check(Math.abs(BrushSizeSliders.fractionForValue(25, 2, 128, 25) - (1f / 3f)) < 1e-5f, "Max breakpoint 25 maps to 1/3rd");
        // Discrete step ranges stay linear.
        check(Math.abs(BrushSizeSliders.fractionForValue(4, 0, 8, 10) - 0.5f) < 1e-5f, "Discrete steps stay linear");
    }

    private static void checkRelativeDrag() {
        float trackH = 300f;
        // Zero movement keeps anchor unchanged.
        check(BrushSizeSliders.relativeValue(20, 0f, trackH, 1, 128, 5) == 20, "Zero drag preserves anchor");
        // 1/3rd of track height up/down adjusts finely by +/- 5 px for Min.
        check(BrushSizeSliders.relativeValue(20, 100f, trackH, 1, 128, 5) == 25, "+1/3 track adds +5 px for Min");
        check(BrushSizeSliders.relativeValue(20, -100f, trackH, 1, 128, 5) == 15, "-1/3 track subtracts -5 px for Min");
        // Full track travel reaches the top and bottom bounds smoothly.
        check(BrushSizeSliders.relativeValue(20, 300f, trackH, 1, 128, 5) == 128, "Full upward drag reaches max");
        check(BrushSizeSliders.relativeValue(20, -300f, trackH, 1, 128, 5) == 1, "Full downward drag reaches min");
        // Max slider uses wider fine span (+/- 10 px over 1/3rd track).
        check(BrushSizeSliders.relativeValue(40, 100f, trackH, 2, 128, 10) == 50, "+1/3 track adds +10 px for Max");
        check(BrushSizeSliders.relativeValue(40, -100f, trackH, 2, 128, 10) == 30, "-1/3 track subtracts -10 px for Max");
        // Discrete step range (0..8) scales linearly.
        check(BrushSizeSliders.relativeValue(4, 150f, trackH, 0, 8, 5) == 8, "Discrete step drag reaches upper bound");
    }

    private static void checkApplyMinAndMax() {
        ToolSettings base = ToolSettings.defaults(ToolSettings.Tool.BRUSH).size(40).minimum(10);
        ToolSettings raisedMin = BrushSizeSliders.applyMin(base, 60);
        check(raisedMin.minimum == 60 && raisedMin.maximum == 60, "Raising min past max should push max up");
        ToolSettings loweredMin = BrushSizeSliders.applyMin(raisedMin, 30);
        check(loweredMin.minimum == 30 && loweredMin.maximum == 60, "Lowering min should leave max unchanged");
        ToolSettings loweredMaxAboveMin = BrushSizeSliders.applyMax(loweredMin, 45);
        check(loweredMaxAboveMin.maximum == 45 && loweredMaxAboveMin.minimum == 30, "Lowering max above min changes max only");
        ToolSettings loweredMaxBelowMin = BrushSizeSliders.applyMax(loweredMaxAboveMin, 20);
        check(loweredMaxBelowMin.maximum == 30 && loweredMaxBelowMin.minimum == 30,
                "Lowering max below min must clamp max at min and never change min");
        ToolSettings minOne = ToolSettings.defaults(ToolSettings.Tool.BRUSH).size(20).minimum(1);
        ToolSettings maxAtFloor = BrushSizeSliders.applyMax(minOne, 1);
        check(maxAtFloor.maximum == 2 && maxAtFloor.minimum == 1,
                "Lowering max when min is 1 clamps max at 2 and preserves min 1");
        ToolSettings single = BrushSizeSliders.applySingleWidth(base, 16);
        check(single.minimum == 16 && single.maximum == 16, "Single width sets both min and max");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
