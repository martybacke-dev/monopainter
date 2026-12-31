package io.github.mpdairy.monopaint;

/** Pure-Java unit checks for TextSettings and TextPath (curve & closed lasso wrap geometry). */
public final class TextChecks {
    public static void main(String[] args) {
        checkSettingsDefaultsAndCopy();
        checkOpenCurvePath();
        checkClosedLassoPathWrapAndDrag();
        System.out.println("PASS: TextChecks (TextSettings and TextPath curve/lasso wrap verified)");
    }

    private static void checkSettingsDefaultsAndCopy() {
        TextSettings s = new TextSettings();
        check(!s.newLayer, "Default placement must be current layer (newLayer=false)");
        check(!s.isMultiLine(), "Single-line default text is not multi-line");
        s.text = "Line one\nLine two";
        check(s.isMultiLine(), "Multi-line text must be detected");
        s.allCaps = true;
        check("LINE ONE\nLINE TWO".equals(s.effectiveText()), "allCaps must uppercase text");

        s.fontSize = 9999f;
        s.opacity = 1;
        s.effectAngle = -45;
        s.slantAngle = 90;
        s.pathClosed = true;
        s.pathStartFraction = 1.25f;
        s.clamp();
        check(s.fontSize == TextSettings.MAX_FONT_SIZE, "fontSize must clamp to max");
        check(s.opacity == 5, "opacity must clamp to 5%");
        check(s.effectAngle == 315, "effectAngle must normalize to 0..359");
        check(s.slantAngle == 45, "slantAngle must clamp to 45");
        check(Math.abs(s.pathStartFraction - 0.25f) < 1e-4f, "closed pathStartFraction must wrap modulo 1");

        s.pathPoints = new float[]{0, 0, 100, 0, 100, 100};
        s.warp = TextSettings.Warp.LASSO_WRAP;
        TextSettings copy = s.copy();
        copy.pathPoints[0] = 55f;
        check(s.pathPoints[0] == 0f, "copy() must deep-copy pathPoints");
        check(s.hasCustomPath(), "hasCustomPath must be true for LASSO_WRAP with 3+ points");
    }

    private static void checkOpenCurvePath() {
        float[] raw = {0f, 100f, 100f, 100f, 200f, 100f};
        TextPath path = TextPath.fromRaw(raw, false, false);
        check(path != null, "Open curve path must build");
        check(!path.closed, "Open curve must not be closed");
        check(Math.abs(path.totalLength - 200f) < 2f, "Horizontal line length should be ~200");

        float[] mid = path.sample(100f, 0f);
        check(Math.abs(mid[0] - 100f) < 2f && Math.abs(mid[1] - 100f) < 2f, "Midpoint sample must be ~(100, 100)");
        check(Math.abs(mid[2]) < 0.05f, "Horizontal rightward tangent angle should be ~0 rad");

        // Positive offset pushes along outward normal (upward in Y-down screen coords).
        float[] offset = path.sample(100f, 20f);
        check(offset[1] < 85f, "Positive offset on rightward line should move upward (smaller Y)");

        float frac = path.nearestFraction(150f, 110f);
        check(Math.abs(frac - 0.75f) < 0.04f, "nearestFraction at x=150 should be ~0.75, got " + frac);
    }

    private static void checkClosedLassoPathWrapAndDrag() {
        // Counter-clockwise square in Y-down coords: fromRaw must normalize to clockwise so outward normals point out!
        float[] ccwSquare = {
                100f, 100f,
                100f, 300f,
                300f, 300f,
                300f, 100f
        };
        TextPath loop = TextPath.fromRaw(ccwSquare, true, false);
        check(loop != null && loop.closed, "Closed lasso loop must build");
        check(loop.totalLength > 500f, "Closed square perimeter should be >500");

        // Wrapping beyond totalLength must match modulo distance.
        float[] a = loop.sample(40f, 10f);
        float[] b = loop.sample(40f + loop.totalLength, 10f);
        check(Math.hypot(a[0] - b[0], a[1] - b[1]) < 0.5f, "Closed loop sampling must wrap seamlessly");

        // Positive offset must push outward away from the square's center (200, 200).
        float[] onContour = loop.sample(loop.totalLength * 0.25f, 0f);
        float[] outward = loop.sample(loop.totalLength * 0.25f, 25f);
        double d0 = Math.hypot(onContour[0] - 200f, onContour[1] - 200f);
        double d1 = Math.hypot(outward[0] - 200f, outward[1] - 200f);
        check(d1 > d0 + 15f, "Positive offset on closed lasso loop must push outward from enclosed area");

        // Dragging start point to opposite side of the loop must change nearestFraction cleanly.
        float fTop = loop.nearestFraction(200f, 95f);
        float fBottom = loop.nearestFraction(200f, 305f);
        check(Math.abs(fTop - fBottom) > 0.25f, "Dragging across lasso loop must move start fraction");
    }

    private static void check(boolean ok, String msg) {
        if (!ok) throw new AssertionError(msg);
    }
}
