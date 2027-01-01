package io.github.mpdairy.monopaint;

/** Host unit checks for {@link BrushSizeSliders}. */
public final class BrushSizeSlidersChecks {
    public static void main(String[] args) {
        checkDefaults();
        checkModes();
        checkVisibility();
        checkOpacityAndAlpha();
        checkValueMapping();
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
        // Disabled always hides
        check(!BrushSizeSliders.shouldShow(false, false, BrushSizeSliders.Mode.DUAL, true, false, false, false),
                "Disabled sliders must never show");
        // Hidden tool always hides
        check(!BrushSizeSliders.shouldShow(true, false, BrushSizeSliders.Mode.HIDDEN, true, false, false, false),
                "HIDDEN mode must never show");
        // Hover-only mode
        check(!BrushSizeSliders.shouldShow(true, true, BrushSizeSliders.Mode.DUAL, false, false, false, false),
                "Hover-only hides when pen is away");
        check(BrushSizeSliders.shouldShow(true, true, BrushSizeSliders.Mode.DUAL, true, false, false, false),
                "Hover-only shows when pen is within hover range");
        check(!BrushSizeSliders.shouldShow(true, true, BrushSizeSliders.Mode.DUAL, true, false, false, true),
                "Hover-only hides while actively drawing a canvas stroke");
        check(BrushSizeSliders.shouldShow(true, true, BrushSizeSliders.Mode.DUAL, false, true, false, false),
                "Hover-only stays visible while dragging a slider");
        // Always-on mode
        check(BrushSizeSliders.shouldShow(true, false, BrushSizeSliders.Mode.DUAL, false, false, false, false),
                "Always-on stays visible when pen is away");
        check(BrushSizeSliders.shouldShow(true, false, BrushSizeSliders.Mode.DUAL, false, false, false, true),
                "Always-on stays visible during canvas strokes");
        // Covered canvas hides
        check(!BrushSizeSliders.shouldShow(true, false, BrushSizeSliders.Mode.DUAL, true, false, true, false),
                "Covered canvas must hide sliders");
    }

    private static void checkOpacityAndAlpha() {
        check(BrushSizeSliders.clampOpacity(0) == BrushSizeSliders.MIN_OPACITY, "Opacity clamps at min");
        check(BrushSizeSliders.clampOpacity(150) == BrushSizeSliders.MAX_OPACITY, "Opacity clamps at max");
        int idle = BrushSizeSliders.effectiveAlpha(25, false, false);
        check(idle >= 60 && idle <= 68, "25% idle alpha should be ~64, got " + idle);
        check(BrushSizeSliders.effectiveAlpha(25, true, false) == 255, "Hovering over slider darkens to 255");
        check(BrushSizeSliders.effectiveAlpha(25, false, true) == 255, "Dragging slider darkens to 255");
    }

    private static void checkValueMapping() {
        // Furthest down = smallest size (fraction 0); furthest up = largest size (fraction 1).
        check(Math.abs(BrushSizeSliders.fractionForValue(1, 1, 128) - 0f) < 1e-5f, "Min value maps to bottom (0)");
        check(Math.abs(BrushSizeSliders.fractionForValue(128, 1, 128) - 1f) < 1e-5f, "Max value maps to top (1)");
        check(BrushSizeSliders.valueForY(500f, 100f, 500f, 1, 128) == 1, "Bottom of track maps to smallest size");
        check(BrushSizeSliders.valueForY(100f, 100f, 500f, 1, 128) == 128, "Top of track maps to largest size");
        check(BrushSizeSliders.valueForY(600f, 100f, 500f, 1, 128) == 1, "Below track clamps to smallest size");
        check(BrushSizeSliders.valueForY(20f, 100f, 500f, 1, 128) == 128, "Above track clamps to largest size");
        int mid = BrushSizeSliders.valueForY(300f, 100f, 500f, 1, 128);
        check(mid >= 64 && mid <= 65, "Midpoint maps to midpoint value, got " + mid);
    }

    private static void checkApplyMinAndMax() {
        ToolSettings base = ToolSettings.defaults(ToolSettings.Tool.BRUSH).size(40).minimum(10);
        ToolSettings raisedMin = BrushSizeSliders.applyMin(base, 60);
        check(raisedMin.minimum == 60 && raisedMin.maximum == 60, "Raising min past max should push max up");
        ToolSettings loweredMax = BrushSizeSliders.applyMax(raisedMin, 20);
        check(loweredMax.maximum == 20 && loweredMax.minimum == 20, "Lowering max below min should pull min down");
        ToolSettings single = BrushSizeSliders.applySingleWidth(base, 16);
        check(single.minimum == 16 && single.maximum == 16, "Single width sets both min and max");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
