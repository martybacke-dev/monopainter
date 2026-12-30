package io.github.mpdairy.monopaint;

/** Host checks for FloatingShape handles (move, resize, rotate) and rotated ShapeGeometry scanlines. */
final class FloatingShapeChecks {
    public static void main(String[] args) {
        rectangleMoveResizeRotate();
        squareAndCircleStayUniform();
        lineEndpointsAndMove();
        rotatedHollowScanlines();
        allShapesAndLineStyles();
        defaultProportionLockAndToggle();
        System.out.println("Floating shape checks passed");
    }

    private static void rectangleMoveResizeRotate() {
        ToolSettings rect = ToolSettings.defaults(ToolSettings.Tool.SHAPES).shape(ToolSettings.Shape.RECTANGLE).filled(true);
        FloatingShape s = FloatingShape.fromDrag(rect, 400, 400, 100, 100, 200, 160);
        check(s != null, "Created rectangle");
        check(Math.abs(s.centerX - 150) < 0.1f && Math.abs(s.centerY - 130) < 0.1f, "Initial center");
        check(Math.abs(s.halfW - 50) < 0.1f && Math.abs(s.halfH - 30) < 0.1f, "Initial half sizes");

        float[] knob = s.knob(0, -1, 40, new float[]{0, 0, 400, 400});
        check(knob != null, "Has rotation knob");
        check(s.hit(knob[0], knob[1], knob, 16) == FloatingShape.ROTATE, "Hit knob");
        check(s.hit(150, 130, knob, 16) == FloatingShape.MOVE, "Hit center moves");
        check(s.hit(175, 130, knob, 16) == FloatingShape.MOVE, "Inside off-center also moves (mirrors Lasso)");
        check(s.hit(200, 160, knob, 16) == FloatingShape.SCALE + 2, "Hit bottom-right corner");
        check(s.hit(350, 350, knob, 16) == FloatingShape.NONE, "Outside returns NONE");

        // Rotation knob flips to the opposite edge when top edge is off-screen.
        float[] flipped = s.knob(0, -1, 40, new float[]{0, 120, 400, 400});
        check(flipped[1] > s.centerY + s.halfH, "Knob flips to opposite edge when top is off-screen");

        // Move
        s.grab(FloatingShape.MOVE);
        s.drag(FloatingShape.MOVE, 150, 130, 180, 150);
        s.release();
        check(Math.abs(s.centerX - 180) < 0.1f && Math.abs(s.centerY - 150) < 0.1f, "Moved center");

        // Resize bottom-right corner independently
        float[] c = s.corners();
        s.grab(FloatingShape.SCALE + 2);
        s.drag(FloatingShape.SCALE + 2, c[4], c[5], c[4] + 40, c[5] + 20);
        s.release();
        check(Math.abs(s.halfW - 70) < 0.5f && Math.abs(s.halfH - 40) < 0.5f, "Independent resize");

        // Rotate 45 degrees
        s.grab(FloatingShape.ROTATE);
        float cx = s.centerX, cy = s.centerY;
        s.drag(FloatingShape.ROTATE, cx, cy - 50, cx + 50, cy - 50);
        s.release();
        check(Math.abs(Math.toDegrees(s.angle) - 45) < 1.0, "Rotated ~45 deg");

        // Snap near 90 degrees
        s.grab(FloatingShape.ROTATE);
        s.drag(FloatingShape.ROTATE, cx + 50, cy - 50, cx + 50, cy - 1);
        s.release();
        check(Math.abs(Math.toDegrees(s.angle) - 90) < 0.01, "Snapped to 90 deg");
    }

    private static void squareAndCircleStayUniform() {
        ToolSettings sq = ToolSettings.defaults(ToolSettings.Tool.SHAPES).shape(ToolSettings.Shape.SQUARE).filled(false);
        FloatingShape s = FloatingShape.fromDrag(sq, 400, 400, 100, 100, 180, 150);
        check(s != null && Math.abs(s.halfW - s.halfH) < 0.01f, "Square starts uniform");
        float[] c = s.corners();
        s.grab(FloatingShape.SCALE + 2);
        s.drag(FloatingShape.SCALE + 2, c[4], c[5], c[4] + 60, c[5] + 10);
        s.release();
        check(Math.abs(s.halfW - s.halfH) < 0.01f, "Square stays uniform after resize");

        ToolSettings circle = ToolSettings.defaults(ToolSettings.Tool.SHAPES).shape(ToolSettings.Shape.CIRCLE).filled(true);
        FloatingShape ci = FloatingShape.fromDrag(circle, 400, 400, 200, 200, 250, 200);
        check(ci != null && Math.abs(ci.halfW - 50) < 0.1f && Math.abs(ci.halfH - 50) < 0.1f, "Circle starts uniform");
    }

    private static void defaultProportionLockAndToggle() {
        // Creating a non-uniform shape (Cone, defaultAspect=0.8) with lockProportion=true locks to 0.8.
        ToolSettings cone = ToolSettings.defaults(ToolSettings.Tool.SHAPES).shape(ToolSettings.Shape.CONE);
        FloatingShape locked = FloatingShape.fromDrag(cone, 600, 600, 100, 100, 220, 200, true);
        check(locked != null && locked.isProportionLocked(), "Cone starts locked when lockProportion=true");
        check(Math.abs((locked.halfW / locked.halfH) - cone.shape.defaultAspect) < 0.02f,
                "Cone initial aspect matches defaultAspect");

        // Resizing while locked maintains defaultAspect.
        float[] c = locked.corners();
        locked.grab(FloatingShape.SCALE + 2);
        locked.drag(FloatingShape.SCALE + 2, c[4], c[5], c[4] + 80, c[5] + 10);
        locked.release();
        check(Math.abs((locked.halfW / locked.halfH) - cone.shape.defaultAspect) < 0.02f,
                "Cone keeps defaultAspect during locked corner resize");

        // Toggling lock off allows freestyle resizing.
        locked.toggleProportionLock();
        check(!locked.isProportionLocked(), "Cone unlocked to freestyle");
        c = locked.corners();
        locked.grab(FloatingShape.SCALE + 2);
        locked.drag(FloatingShape.SCALE + 2, c[4], c[5], c[4] + 120, c[5] - 20);
        locked.release();
        check(Math.abs((locked.halfW / locked.halfH) - cone.shape.defaultAspect) > 0.2f,
                "Cone stretches freestyle once unlocked");

        // Toggling lock back on snaps back to defaultAspect around the current center.
        float cx = locked.centerX, cy = locked.centerY;
        locked.toggleProportionLock();
        check(locked.isProportionLocked(), "Cone re-locked");
        check(Math.abs((locked.halfW / locked.halfH) - cone.shape.defaultAspect) < 0.02f,
                "Re-locking snaps back to defaultAspect");
        check(Math.abs(locked.centerX - cx) < 0.1f && Math.abs(locked.centerY - cy) < 0.1f,
                "Re-locking preserves center");

        // Lock badge sits beside the rotate knob for box shapes and is null for lines.
        float[] knob = locked.knob(0, -1, 40, new float[]{0, 0, 600, 600});
        float[] badge = locked.lockBadge(knob, 36);
        check(badge != null && Math.abs(Math.hypot(badge[0] - knob[0], badge[1] - knob[1]) - 36f) < 0.5f,
                "Lock badge positioned at expected offset from rotate knob");

        // Even Square (uniformAspect=true) can be unlocked to freestyle before commit.
        ToolSettings sq = ToolSettings.defaults(ToolSettings.Tool.SHAPES).shape(ToolSettings.Shape.SQUARE);
        FloatingShape s = FloatingShape.fromDrag(sq, 400, 400, 100, 100, 180, 150, false);
        check(s != null && s.isProportionLocked(), "Square still starts locked by default");
        s.toggleProportionLock();
        check(!s.isProportionLocked(), "Square can unlock to freestyle");
    }

    private static void lineEndpointsAndMove() {
        ToolSettings line = ToolSettings.defaults(ToolSettings.Tool.SHAPES).shape(ToolSettings.Shape.LINE).outlineWidth(6);
        FloatingShape s = FloatingShape.fromDrag(line, 400, 400, 50, 50, 150, 50);
        check(s != null && s.isLine(), "Created line");
        check(s.hit(50, 50, null, 16) == FloatingShape.END_A, "Hit start endpoint");
        check(s.hit(150, 50, null, 16) == FloatingShape.END_B, "Hit end endpoint");
        check(s.hit(100, 50, null, 16) == FloatingShape.MOVE, "Hit line middle moves");
        check(s.hit(75, 50, null, 16) == FloatingShape.MOVE, "On line off-center also moves");
        check(s.hit(100, 200, null, 16) == FloatingShape.NONE, "Outside line returns NONE");

        s.grab(FloatingShape.END_B);
        s.drag(FloatingShape.END_B, 150, 50, 150, 150);
        s.release();
        check(Math.abs(s.x1 - 150) < 0.1f && Math.abs(s.y1 - 150) < 0.1f, "Moved line endpoint");

        s.grab(FloatingShape.MOVE);
        s.drag(FloatingShape.MOVE, 100, 100, 120, 110);
        s.release();
        check(Math.abs(s.x0 - 70) < 0.1f && Math.abs(s.y0 - 60) < 0.1f, "Translated line start");
        check(Math.abs(s.x1 - 170) < 0.1f && Math.abs(s.y1 - 160) < 0.1f, "Translated line end");
    }

    private static void rotatedHollowScanlines() {
        int w = 200, h = 200;
        int[] spans = new int[h * 4];
        ToolSettings rect = ToolSettings.defaults(ToolSettings.Tool.SHAPES).shape(ToolSettings.Shape.RECTANGLE)
                .filled(false).outlineWidth(8);
        ShapeGeometry.rasterPose(rect, w, h, 100, 100, 50, 30, Math.toRadians(30), spans);
        // Center row y=100 must have two separated intervals (left wall and right wall, hollow interior).
        check(spans[100 * 4] < spans[100 * 4 + 1] && spans[100 * 4 + 2] < spans[100 * 4 + 3],
                "Rotated hollow rectangle has two spans at center row");
        check(spans[100 * 4 + 1] < spans[100 * 4 + 2], "Rotated hollow rectangle has empty center");

        ToolSettings oval = ToolSettings.defaults(ToolSettings.Tool.SHAPES).shape(ToolSettings.Shape.OVAL)
                .filled(false).outlineWidth(8);
        ShapeGeometry.rasterPose(oval, w, h, 100, 100, 50, 30, Math.toRadians(35), spans);
        check(spans[100 * 4] < spans[100 * 4 + 1] && spans[100 * 4 + 2] < spans[100 * 4 + 3],
                "Rotated hollow oval has two spans at center row");
        check(spans[100 * 4 + 1] < spans[100 * 4 + 2], "Rotated hollow oval has empty center");
    }

    private static void allShapesAndLineStyles() {
        check(ToolSettings.Shape.values().length == 36, "Expected 36 shapes");
        check(ToolSettings.Shape.DISPLAY_ORDER.length == 36, "Expected 36 shapes in DISPLAY_ORDER");
        check(ToolSettings.LineStyle.values().length == 7, "Expected 7 line styles");
        // First 5 ordinals must remain fixed for saved preset compatibility.
        check(ToolSettings.Shape.LINE.ordinal() == 0
                && ToolSettings.Shape.RECTANGLE.ordinal() == 1
                && ToolSettings.Shape.SQUARE.ordinal() == 2
                && ToolSettings.Shape.OVAL.ordinal() == 3
                && ToolSettings.Shape.CIRCLE.ordinal() == 4, "First 5 shape ordinals preserved");

        java.util.HashSet<ToolSettings.Shape> seen = new java.util.HashSet<>();
        for (ToolSettings.Shape sh : ToolSettings.Shape.DISPLAY_ORDER) {
            check(seen.add(sh), "Duplicate shape in DISPLAY_ORDER: " + sh);
            ToolSettings ts = ToolSettings.defaults(ToolSettings.Tool.SHAPES).shape(sh).outlineWidth(6);
            FloatingShape fs = FloatingShape.fromDrag(ts, 400, 400, 60, 60, 180, 140);
            check(fs != null, "Shape created: " + sh.name());
            check(fs.isLine() == sh.endpointLine, "isLine matches endpointLine: " + sh.name());
            int[] b = fs.bounds(4);
            check(b[2] > b[0] && b[3] > b[1], "Shape bounds non-empty: " + sh.name());
            if (sh.uniformAspect) {
                check(Math.abs(fs.halfW - fs.halfH) < 1e-4f, "Uniform aspect enforced: " + sh.name());
            }
        }
        for (ToolSettings.LineStyle style : ToolSettings.LineStyle.values()) {
            float[] iv = style.scaledIntervals(6f, 1f);
            if (style == ToolSettings.LineStyle.SOLID) {
                check(iv == null && !style.isDashed(), "Solid style has no dash intervals");
            } else {
                check(iv != null && iv.length >= 2 && iv.length % 2 == 0 && style.isDashed(),
                        "Dashed style has valid even intervals: " + style.name());
            }
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
