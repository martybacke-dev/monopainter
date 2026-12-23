package io.github.mpdairy.monopaint;

/** Host checks for FloatingShape handles (move, resize, rotate) and rotated ShapeGeometry scanlines. */
final class FloatingShapeChecks {
    public static void main(String[] args) {
        rectangleMoveResizeRotate();
        squareAndCircleStayUniform();
        lineEndpointsAndMove();
        rotatedHollowScanlines();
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

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
