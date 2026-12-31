package io.github.mpdairy.monopaint;

/** Pure-Java unit checks for TextSettings and TextPath (curve & closed lasso wrap geometry). */
public final class TextChecks {
    public static void main(String[] args) {
        checkSettingsDefaultsAndCopy();
        checkOpenCurvePath();
        checkClosedLassoPathWrapAndDrag();
        checkLassoShrinkAndSharpCorners();
        checkTightPathClearance();
        System.out.println("PASS: TextChecks (TextSettings and TextPath curve/lasso shrink, sharp-corner wrap & tight clearance verified)");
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

    private static void checkLassoShrinkAndSharpCorners() {
        // Paint a crisp 80x60 rectangle at (100, 100)..(180, 160) on a 300x300 document.
        ToneDocument doc = new ToneDocument(300, 300);
        doc.beginLayer();
        for (int y = 100; y < 160; y++) {
            for (int x = 100; x < 180; x++) {
                doc.paintTone(x, y, 0);
            }
        }
        doc.finish();

        // Draw a loose lasso loop well outside the rectangle: (40, 40)..(260, 240).
        float[] looseLoop = {40f, 40f, 260f, 40f, 260f, 240f, 40f, 240f};
        float[] shrunk = TextPath.shrinkLassoToObject(doc, looseLoop);
        check(shrunk != looseLoop, "Lasso must shrink onto the painted object");

        TextPath contour = TextPath.fromRaw(shrunk, true, false);
        check(contour != null && contour.closed, "Shrunk contour must form a valid closed TextPath");
        check(Math.abs(contour.minX - 100f) <= 3f && Math.abs(contour.maxX - 180f) <= 3f,
                "Shrunk contour X bounds must hug object [100..180], got [" + contour.minX + ".." + contour.maxX + "]");
        check(Math.abs(contour.minY - 100f) <= 3f && Math.abs(contour.maxY - 160f) <= 3f,
                "Shrunk contour Y bounds must hug object [100..160], got [" + contour.minY + ".." + contour.maxY + "]");

        // Sharp 90-degree corners must stay pinned (perimeter should remain ~2*(80+60) = 280, not rounded down).
        check(Math.abs(contour.totalLength - 280f) < 16f,
                "Sharp 90-degree rectangle corners must be preserved, got perimeter " + contour.totalLength);

        // Outward offset of 16px around the sharp rectangle must expand bounds by ~16px on every side.
        TextPath expanded = contour.offset(16f);
        check(Math.abs(expanded.minX - (contour.minX - 16f)) <= 2f
                && Math.abs(expanded.maxX - (contour.maxX + 16f)) <= 2f,
                "Offset path around 90-degree corners must stay at exact offset distance");

        // L-shape with both convex 90-degree corners and a concave 90-degree inner corner must offset cleanly.
        float[] lShape = {50f, 50f, 150f, 50f, 150f, 110f, 220f, 110f, 220f, 200f, 50f, 200f};
        TextPath lPath = TextPath.fromRaw(lShape, true, false);
        TextPath lOffset = lPath.offset(14f);
        check(lOffset != null && lOffset.totalLength > lPath.totalLength,
                "Offset around L-shape with concave and convex 90-degree corners must succeed");
    }

    private static void checkTightPathClearance() {
        // Horizontal rightward open curve: outward normal is (0, -1) (upward in Y-down screen coords).
        TextPath flat = TextPath.fromRaw(new float[]{0f, 200f, 200f, 200f, 400f, 200f}, false, false);
        float[] widths = {30f, 30f, 30f, 30f};

        TextSettings s = new TextSettings();
        s.outlineWidth = 0;
        s.effect3D = TextSettings.Effect3D.NONE;

        // 1. No descenders, no outline, no effect => 0px clearance (sits flush on the curve).
        float c0 = flat.computeBottomClearance(s, widths, 0f, 100f);
        check(Math.abs(c0) < 1e-4f, "Descender-free text with no effects must have 0 clearance, got " + c0);

        // 2. With descenders => exact glyph bottom clearance.
        float cDesc = flat.computeBottomClearance(s, widths, 22f, 100f);
        check(Math.abs(cDesc - 22f) < 1e-4f, "Descender clearance must match glyph bottom (22px), got " + cDesc);

        // 3. Outline adds exact outlineWidth below glyph bottom.
        s.outlineWidth = 6;
        float cOutline = flat.computeBottomClearance(s, widths, 0f, 100f);
        check(Math.abs(cOutline - 6f) < 1e-4f, "Outline must add outlineWidth clearance (6px), got " + cOutline);
        s.outlineWidth = 0;

        // 4. Drop shadow pointing DOWN (90 deg) pushes clear by depth + blurPad.
        s.effect3D = TextSettings.Effect3D.DROP_SHADOW;
        s.effectDepth = 16;
        s.effectSoftness = 4;
        s.effectAngle = 90;
        float cShadowDown = flat.computeBottomClearance(s, widths, 0f, 100f);
        check(cShadowDown >= 22f, "Downward drop shadow with blur must clear depth+blur (>=22px), got " + cShadowDown);

        // 5. Drop shadow pointing UP (270 deg, away from curve) adds zero gap when depth > blurPad.
        s.effectAngle = 270;
        float cShadowUp = flat.computeBottomClearance(s, widths, 0f, 100f);
        check(Math.abs(cShadowUp) < 1e-4f, "Upward drop shadow away from curve must not add gap, got " + cShadowUp);

        // 6. Drop shadow pointing RIGHT (0 deg) with 0 softness adds 0 gap; with softness adds blurPad.
        s.effectAngle = 0;
        s.effectSoftness = 0;
        float cShadowRightHard = flat.computeBottomClearance(s, widths, 0f, 100f);
        check(Math.abs(cShadowRightHard) < 1e-4f, "Hard horizontal drop shadow must add 0 clearance, got " + cShadowRightHard);
        s.effectSoftness = 4;
        float cShadowRightSoft = flat.computeBottomClearance(s, widths, 0f, 100f);
        check(cShadowRightSoft >= 6f, "Soft horizontal drop shadow must clear blur halo, got " + cShadowRightSoft);

        // 7. Long shadow pointing DOWN pushes clear by 2.2 * depth.
        s.effect3D = TextSettings.Effect3D.LONG_SHADOW;
        s.effectDepth = 10;
        s.effectAngle = 90;
        float cLong = flat.computeBottomClearance(s, widths, 0f, 100f);
        check(Math.abs(cLong - 22f) < 0.1f, "Downward long shadow must clear 2.2*depth (22px), got " + cLong);

        // 8. Closed lasso loop wrapped all the way around: any fixed shadow angle opposes at least one side.
        TextPath loop = TextPath.fromRaw(new float[]{100f, 100f, 200f, 100f, 200f, 200f, 100f, 200f}, true, false);
        float[] wrapWidths = new float[16];
        java.util.Arrays.fill(wrapWidths, 28f); // 448px > 400px perimeter
        s.effect3D = TextSettings.Effect3D.EXTRUDE_SOLID;
        s.effectDepth = 14;
        s.effectAngle = 270; // upward in page space, which points INTO the bottom edge of the lasso!
        float cLoop = loop.computeBottomClearance(s, wrapWidths, 0f, 100f);
        check(cLoop >= 13.5f, "Closed lasso wrap with 3D extrusion must clear full depth on opposing edge, got " + cLoop);
    }

    private static void check(boolean ok, String msg) {
        if (!ok) throw new AssertionError(msg);
    }
}
