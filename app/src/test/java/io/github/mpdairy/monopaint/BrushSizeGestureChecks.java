package io.github.mpdairy.monopaint;

/** Pure-Java checks for {@link BrushSizeGesture} and Note-pen step indexing. */
public final class BrushSizeGestureChecks {
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        targetResolution();
        twoFingerHoldAdjustsMinimumOnly();
        threeFingerHoldAdjustsMaximumOnly();
        monolineAndNotePenRules();
        fastCancelThenPenHoverArms();
        quickTapAndDragDoNotArm();
        liftAndHoverExitCancelCleanly();
        nibRotationViaRotateControl();
        System.out.println("BrushSizeGestureChecks OK");
    }

    private static void targetResolution() {
        ToolSettings brush = ToolSettings.defaults(ToolSettings.Tool.BRUSH);
        check(BrushSizeGesture.resolveTarget(2, brush, false, null) == BrushSizeGesture.Target.MINIMUM,
                "2 fingers on variable brush -> MINIMUM");
        check(BrushSizeGesture.resolveTarget(3, brush, false, null) == BrushSizeGesture.Target.MAXIMUM,
                "3 fingers on variable brush -> MAXIMUM");
        check(BrushSizeGesture.resolveTarget(1, brush, false, null) == BrushSizeGesture.Target.NONE,
                "1 finger -> NONE");

        check(BrushSizeGesture.resolveTarget(2, brush, true, null) == BrushSizeGesture.Target.SINGLE_WIDTH,
                "2 fingers on monoline -> SINGLE_WIDTH");
        check(BrushSizeGesture.resolveTarget(3, brush, true, null) == BrushSizeGesture.Target.NONE,
                "3 fingers on monoline -> NONE (reserved)");

        NotePenProfile needle = NotePenProfile.defaults(NotePenProfile.Kind.NEEDLE_POINT);
        check(BrushSizeGesture.resolveTarget(2, needle.toToolSettings(), true, needle) == BrushSizeGesture.Target.SINGLE_WIDTH,
                "2 fingers on Note needle pen -> SINGLE_WIDTH");
        check(BrushSizeGesture.resolveTarget(3, needle.toToolSettings(), true, needle) == BrushSizeGesture.Target.NONE,
                "3 fingers on Note needle pen -> NONE (reserved)");

        NotePenProfile marker = NotePenProfile.defaults(NotePenProfile.Kind.MARKER);
        check(BrushSizeGesture.resolveTarget(2, marker.toToolSettings(), true, marker) == BrushSizeGesture.Target.NONE,
                "2 fingers on fixed Marker -> NONE");

        ToolSettings fill = ToolSettings.defaults(ToolSettings.Tool.FILL);
        check(BrushSizeGesture.resolveTarget(2, fill, false, null) == BrushSizeGesture.Target.NONE,
                "Fill tool does not support brush size gesture");
    }

    private static void twoFingerHoldAdjustsMinimumOnly() {
        ToolSettings brush = ToolSettings.defaults(ToolSettings.Tool.BRUSH).size(60).minimum(20);
        BrushSizeGesture g = new BrushSizeGesture();
        int[] ids1 = {0}; float[] x1 = {100}; float[] y1 = {200};
        int[] ids2 = {0, 1}; float[] x2 = {100, 140}; float[] y2 = {200, 320};

        check(!g.onFingerEvent(BrushSizeGesture.ACTION_DOWN, 1000, ids1, x1, y1, 24), "1st finger down");
        check(!g.onFingerEvent(BrushSizeGesture.ACTION_POINTER_DOWN, 1010, ids2, x2, y2, 24), "2nd finger down");
        check(!g.onHoldTimeout(1200, brush, false, null), "should not arm before HOLD_MS");
        check(g.onHoldTimeout(1010 + BrushSizeGesture.HOLD_MS, brush, false, null), "should arm at HOLD_MS");
        check(g.state() == BrushSizeGesture.State.ARMED, "state ARMED");
        check(g.target() == BrushSizeGesture.Target.MINIMUM, "target MINIMUM");
        check(g.currentValue() == 20, "starts at current minimum");

        // Pen arrives and cancels fingers, then touches down and drags right/left.
        check(g.onFingerEvent(BrushSizeGesture.ACTION_CANCEL, 1400, ids2, x2, y2, 24), "cancel consumed while armed");
        g.onPenHover(1401, brush, false, null);
        check(g.onPenDown(500f, 1500, brush, false, null), "pen down enters drag");
        check(g.isDragging(), "state DRAGGING");

        // Drag right +40 px at 4 px/step -> +10 -> 30
        check(g.onPenMove(540f, 4f), "value changed right");
        check(g.currentValue() == 30, "min increased to 30");

        // Drag far right -> allowed past current maximum (60) up to brush limit (128)
        check(g.onPenMove(1000f, 4f), "clamped to brush limit");
        check(g.currentValue() == 128, "min clamped at brush limit 128");

        // Drag far left -> clamped to 1
        check(g.onPenMove(100f, 4f), "clamped to 1");
        check(g.currentValue() == 1, "min clamped at 1");

        ToolSettings applied = BrushSizeGesture.applyValue(brush, g.target(), 35);
        check(applied.minimum == 35 && applied.maximum == 60, "only minimum changed when <= max");
        ToolSettings raised = BrushSizeGesture.applyValue(brush, g.target(), 80);
        check(raised.minimum == 80 && raised.maximum == 80, "raising minimum past max raises max to match");
    }

    private static void threeFingerHoldAdjustsMaximumOnly() {
        ToolSettings brush = ToolSettings.defaults(ToolSettings.Tool.BRUSH).size(60).minimum(25);
        BrushSizeGesture g = new BrushSizeGesture();
        int[] ids1 = {0}; float[] x1 = {100}; float[] y1 = {200};
        int[] ids2 = {0, 1}; float[] x2 = {100, 140}; float[] y2 = {200, 320};
        int[] ids3 = {0, 1, 2}; float[] x3 = {100, 140, 120}; float[] y3 = {200, 320, 440};

        g.onFingerEvent(BrushSizeGesture.ACTION_DOWN, 2000, ids1, x1, y1, 24);
        g.onFingerEvent(BrushSizeGesture.ACTION_POINTER_DOWN, 2005, ids2, x2, y2, 24);
        g.onFingerEvent(BrushSizeGesture.ACTION_POINTER_DOWN, 2008, ids3, x3, y3, 24);
        check(g.onHoldTimeout(2005 + BrushSizeGesture.HOLD_MS, brush, false, null), "3-finger hold arms");
        check(g.target() == BrushSizeGesture.Target.MAXIMUM, "target MAXIMUM");
        check(g.currentValue() == 60, "starts at current maximum");

        check(g.onPenDown(400f, 2400, brush, false, null), "pen down enters drag");
        // Drag far left -> clamped at minimum (25), never reducing minimum!
        check(g.onPenMove(0f, 4f), "drag left clamps at minimum");
        check(g.currentValue() == 25, "max clamped to current minimum 25");

        // Drag far right -> clamped to 128 for round brush
        check(g.onPenMove(1200f, 4f), "drag right clamps at 128");
        check(g.currentValue() == 128, "max clamped to 128");

        ToolSettings applied = BrushSizeGesture.applyValue(brush, g.target(), 95);
        check(applied.maximum == 95 && applied.minimum == 25, "only maximum changed");
    }

    private static void monolineAndNotePenRules() {
        ToolSettings mono = ToolSettings.defaults(ToolSettings.Tool.BRUSH).size(18).minimum(18);
        ToolSettings applied = BrushSizeGesture.applyValue(mono, BrushSizeGesture.Target.SINGLE_WIDTH, 42);
        check(applied.minimum == 42 && applied.maximum == 42, "single width updates both min and max");

        NotePenProfile ink = NotePenProfile.defaults(NotePenProfile.Kind.INK_PEN);
        int startIdx = ink.activeStepIndex();
        BrushSizeGesture g = new BrushSizeGesture();
        int[] ids2 = {0, 1}; float[] x2 = {100, 120}; float[] y2 = {200, 300};
        g.onFingerEvent(BrushSizeGesture.ACTION_DOWN, 3000, new int[]{0}, new float[]{100}, new float[]{200}, 24);
        g.onFingerEvent(BrushSizeGesture.ACTION_POINTER_DOWN, 3005, ids2, x2, y2, 24);
        check(g.onHoldTimeout(3005 + BrushSizeGesture.HOLD_MS, ink.toToolSettings(), true, ink), "Note pen 2-finger arms");
        check(g.target() == BrushSizeGesture.Target.SINGLE_WIDTH, "Note pen target SINGLE_WIDTH");
        check(g.onPenDown(300f, 3400, ink.toToolSettings(), true, ink), "Note pen down");
        check(g.onPenMove(336f, 18f), "drag +2 steps");
        check(g.currentValue() == startIdx + 2, "step index incremented by 2");
        check(ink.setActiveStepIndex(g.currentValue()), "NotePenProfile applies step index");
        check(ink.activeStepIndex() == startIdx + 2, "NotePenProfile step index persisted");
    }

    private static void fastCancelThenPenHoverArms() {
        // Simulates Nomad log: 3 fingers down -> 50 ms later pen enters hover -> ACTION_CANCEL -> HOVER_ENTER
        ToolSettings brush = ToolSettings.defaults(ToolSettings.Tool.BRUSH).size(80).minimum(10);
        BrushSizeGesture g = new BrushSizeGesture();
        int[] ids3 = {0, 1, 2}; float[] x3 = {486, 500, 444}; float[] y3 = {1566, 1214, 918};
        g.onFingerEvent(BrushSizeGesture.ACTION_DOWN, 5000, new int[]{0}, new float[]{486}, new float[]{1566}, 24);
        g.onFingerEvent(BrushSizeGesture.ACTION_POINTER_DOWN, 5001, new int[]{0, 1}, new float[]{486, 500}, new float[]{1566, 1214}, 24);
        g.onFingerEvent(BrushSizeGesture.ACTION_POINTER_DOWN, 5002, ids3, x3, y3, 24);
        // Pen enters hover before HOLD_MS elapses -> ACTION_CANCEL on fingers
        g.onFingerEvent(BrushSizeGesture.ACTION_CANCEL, 5050, ids3, x3, y3, 24);
        check(g.state() == BrushSizeGesture.State.PENDING_PEN, "entered PENDING_PEN on fast cancel");
        // 1 ms later HOVER_ENTER arrives
        check(g.onPenHover(5051, brush, false, null), "HOVER_ENTER arms from PENDING_PEN");
        check(g.state() == BrushSizeGesture.State.ARMED && g.target() == BrushSizeGesture.Target.MAXIMUM,
                "armed as MAXIMUM for 3 fingers");
        check(g.onPenDown(670f, 5400, brush, false, null), "pen down starts drag");
        check(g.isDragging(), "dragging after fast cancel");
    }

    private static void quickTapAndDragDoNotArm() {
        ToolSettings brush = ToolSettings.defaults(ToolSettings.Tool.BRUSH);
        BrushSizeGesture g = new BrushSizeGesture();
        int[] ids2 = {0, 1}; float[] x2 = {100, 200}; float[] y2 = {100, 200};
        // Quick tap lifts before HOLD_MS
        g.onFingerEvent(BrushSizeGesture.ACTION_DOWN, 6000, new int[]{0}, new float[]{100}, new float[]{100}, 24);
        g.onFingerEvent(BrushSizeGesture.ACTION_POINTER_DOWN, 6010, ids2, x2, y2, 24);
        g.onFingerEvent(BrushSizeGesture.ACTION_POINTER_UP, 6080, ids2, x2, y2, 24);
        g.onFingerEvent(BrushSizeGesture.ACTION_UP, 6090, new int[]{0}, new float[]{100}, new float[]{100}, 24);
        check(g.state() == BrushSizeGesture.State.IDLE, "quick tap returns to IDLE");

        // Pinch/pan drag > slop rejects hold
        g.onFingerEvent(BrushSizeGesture.ACTION_DOWN, 7000, new int[]{0}, new float[]{100}, new float[]{100}, 24);
        g.onFingerEvent(BrushSizeGesture.ACTION_POINTER_DOWN, 7010, ids2, x2, y2, 24);
        g.onFingerEvent(BrushSizeGesture.ACTION_MOVE, 7100, ids2, new float[]{100, 260}, new float[]{100, 200}, 24);
        check(!g.onHoldTimeout(7400, brush, false, null), "moved fingers must not arm");
    }

    private static void liftAndHoverExitCancelCleanly() {
        ToolSettings brush = ToolSettings.defaults(ToolSettings.Tool.BRUSH);
        BrushSizeGesture g = new BrushSizeGesture();
        int[] ids2 = {0, 1}; float[] x2 = {100, 200}; float[] y2 = {100, 200};
        g.onFingerEvent(BrushSizeGesture.ACTION_DOWN, 8000, new int[]{0}, new float[]{100}, new float[]{100}, 24);
        g.onFingerEvent(BrushSizeGesture.ACTION_POINTER_DOWN, 8005, ids2, x2, y2, 24);
        check(g.onHoldTimeout(8005 + BrushSizeGesture.HOLD_MS, brush, false, null), "arms");
        check(g.hasFingerBounds() && g.fingersMinX() == 100 && g.fingersMaxX() == 200, "tracks finger bounds");
        // Lifting the initial hold fingers keeps the box open so pen can still arrive cleanly.
        check(g.onFingerEvent(BrushSizeGesture.ACTION_UP, 8400, new int[]{0}, new float[]{100}, new float[]{100}, 24),
                "consumed initial lift keeps box open");
        check(g.state() == BrushSizeGesture.State.ARMED, "stays ARMED after initial hold lifts");
        // A palm landing right before the pen arrives (ACTION_DOWN -> ACTION_CANCEL) must NOT dismiss the box.
        check(g.onFingerEvent(BrushSizeGesture.ACTION_DOWN, 8500, new int[]{0}, new float[]{300}, new float[]{300}, 24),
                "palm down consumed without dismissing");
        check(g.state() == BrushSizeGesture.State.ARMED, "stays ARMED when palm touches before pen");
        check(g.onFingerEvent(BrushSizeGesture.ACTION_CANCEL, 8520, new int[]{0}, new float[]{300}, new float[]{300}, 24),
                "palm canceled by pen arrival");
        check(g.state() == BrushSizeGesture.State.ARMED, "stays ARMED after palm canceled by pen");
        // A clean finger tap (ACTION_DOWN -> ACTION_UP without pen) dismisses the box cleanly.
        check(g.onFingerEvent(BrushSizeGesture.ACTION_DOWN, 8600, new int[]{0}, new float[]{300}, new float[]{300}, 24),
                "fresh finger down consumed");
        check(g.state() == BrushSizeGesture.State.ARMED, "waits for ACTION_UP before dismissing");
        check(g.onFingerEvent(BrushSizeGesture.ACTION_UP, 8660, new int[]{0}, new float[]{300}, new float[]{300}, 24),
                "fresh finger tap up dismisses");
        check(g.state() == BrushSizeGesture.State.IDLE, "reset to IDLE after fresh finger tap");

        // Armed -> fingers canceled by pen hover -> stays open briefly, expires after IDLE_DISMISS_MS
        g.onFingerEvent(BrushSizeGesture.ACTION_DOWN, 9000, new int[]{0}, new float[]{100}, new float[]{100}, 24);
        g.onFingerEvent(BrushSizeGesture.ACTION_POINTER_DOWN, 9005, ids2, x2, y2, 24);
        check(g.onHoldTimeout(9005 + BrushSizeGesture.HOLD_MS, brush, false, null), "arms again");
        g.onFingerEvent(BrushSizeGesture.ACTION_CANCEL, 9400, ids2, x2, y2, 24);
        g.onPenHover(9401, brush, false, null);
        g.onPenHoverExit(9600);
        check(!g.onIdleTimeout(9900), "does not flicker away on brief hover exit");
        check(g.onIdleTimeout(9600 + BrushSizeGesture.IDLE_DISMISS_MS), "expires cleanly after idle timeout");
        check(g.state() == BrushSizeGesture.State.IDLE, "reset to IDLE after idle timeout");
    }

    private static void nibRotationViaRotateControl() {
        ToolSettings flat = ToolSettings.defaults(ToolSettings.Tool.BRUSH, ToolSettings.Head.FLAT).angle(30);
        ToolSettings round = ToolSettings.defaults(ToolSettings.Tool.BRUSH, ToolSettings.Head.ROUND);
        BrushSizeGesture g = new BrushSizeGesture();
        int[] ids2 = {0, 1}; float[] x2 = {100, 200}; float[] y2 = {100, 200};

        // Round brush does not expose nib rotation
        g.onFingerEvent(BrushSizeGesture.ACTION_DOWN, 10000, new int[]{0}, new float[]{100}, new float[]{100}, 24);
        g.onFingerEvent(BrushSizeGesture.ACTION_POINTER_DOWN, 10005, ids2, x2, y2, 24);
        check(g.onHoldTimeout(10005 + BrushSizeGesture.HOLD_MS, round, false, null), "round arms");
        check(!g.canRotateNib(), "round brush cannot rotate nib");
        g.reset();

        // Flat brush with 2-finger hold exposes nib rotation
        g.onFingerEvent(BrushSizeGesture.ACTION_DOWN, 11000, new int[]{0}, new float[]{100}, new float[]{100}, 24);
        g.onFingerEvent(BrushSizeGesture.ACTION_POINTER_DOWN, 11005, ids2, x2, y2, 24);
        check(g.onHoldTimeout(11005 + BrushSizeGesture.HOLD_MS, flat, false, null), "flat arms");
        check(g.canRotateNib() && !g.isRotatingNib(), "flat brush can rotate nib, starts in size mode");
        check(g.currentAngle() == 30, "starts at current angle 30");

        // Grab the circular rotate knob at top (pivot=(500,500), start=(500,400) -> -90 deg)
        check(g.onPenDown(500f, 400f, true, 500f, 500f, 11400, flat, false, null), "grab rotate knob");
        check(g.isDragging() && g.isRotatingNib(), "immediately rotating nib");

        // Drag 60 deg clockwise around pivot -> 30 + 60 = 90 deg (snaps cleanly to 90)
        float rad60 = (float) Math.toRadians(-90.0 + 60.0);
        check(g.onPenMove(500f + (float) Math.cos(rad60) * 100f, 500f + (float) Math.sin(rad60) * 100f, 4f),
                "angle changed to 90");
        check(g.currentAngle() == 90, "snapped to 90 deg");

        // Drag 58 deg clockwise -> 30 + 58 = 88 deg, within 4 deg of 90 -> still snaps to 90!
        float rad58 = (float) Math.toRadians(-90.0 + 58.0);
        g.onPenMove(500f + (float) Math.cos(rad58) * 100f, 500f + (float) Math.sin(rad58) * 100f, 4f);
        check(g.currentAngle() == 90, "within 4 deg snaps to 90 deg");

        // Drag 25 deg clockwise -> 30 + 25 = 55 deg (outside snap zone)
        float rad25 = (float) Math.toRadians(-90.0 + 25.0);
        check(g.onPenMove(500f + (float) Math.cos(rad25) * 100f, 500f + (float) Math.sin(rad25) * 100f, 4f),
                "angle changed to 55");
        check(g.currentAngle() == 55, "angle is 55");

        ToolSettings updated = BrushSizeGesture.applySizeAndAngle(flat, g.target(), g.currentValue(),
                g.hasSizeChanged(), g.currentAngle(), g.hasAngleChanged());
        check(updated.angle == 55 && !updated.tilt, "angle committed and follow-tilt turned off");
        check(g.onPenUp() == BrushSizeGesture.UpResult.COMMIT_AND_CLOSE, "lift commits and closes");

        // Continuous 360° orbit across 6 o'clock (180° -> 188°) and 12 o'clock (0° -> 352°) without 180° knob jump
        ToolSettings at170 = ToolSettings.defaults(ToolSettings.Tool.BRUSH, ToolSettings.Head.FLAT).angle(170);
        g.onFingerEvent(BrushSizeGesture.ACTION_DOWN, 12000, new int[]{0}, new float[]{100}, new float[]{100}, 24);
        g.onFingerEvent(BrushSizeGesture.ACTION_POINTER_DOWN, 12005, ids2, x2, y2, 24);
        check(g.onHoldTimeout(12005 + BrushSizeGesture.HOLD_MS, at170, false, null), "arm at 170");
        float startRad = (float) Math.toRadians(170.0 - 90.0);
        check(g.onPenDown(500f + (float) Math.cos(startRad) * 100f, 500f + (float) Math.sin(startRad) * 100f,
                true, 500f, 500f, 12400, at170, false, null), "grab knob at 170");
        // Move clockwise past 6 o'clock to 188°
        float past6Rad = (float) Math.toRadians(188.0 - 90.0);
        check(g.onPenMove(500f + (float) Math.cos(past6Rad) * 100f, 500f + (float) Math.sin(past6Rad) * 100f, 4f),
                "past 6 o'clock moves smoothly");
        check(g.knobAngle() == 188 && g.currentAngle() == 8,
                "knob stays at 188° (no 180° jump to 12 o'clock), nib angle wraps to 8° (got knob="
                        + g.knobAngle() + ", angle=" + g.currentAngle() + ")");
        g.reset();

        ToolSettings at10 = ToolSettings.defaults(ToolSettings.Tool.BRUSH, ToolSettings.Head.FLAT).angle(10);
        g.onFingerEvent(BrushSizeGesture.ACTION_DOWN, 13000, new int[]{0}, new float[]{100}, new float[]{100}, 24);
        g.onFingerEvent(BrushSizeGesture.ACTION_POINTER_DOWN, 13005, ids2, x2, y2, 24);
        check(g.onHoldTimeout(13005 + BrushSizeGesture.HOLD_MS, at10, false, null), "arm at 10");
        float start10Rad = (float) Math.toRadians(10.0 - 90.0);
        check(g.onPenDown(500f + (float) Math.cos(start10Rad) * 100f, 500f + (float) Math.sin(start10Rad) * 100f,
                true, 500f, 500f, 13400, at10, false, null), "grab knob at 10");
        // Move counter-clockwise past 12 o'clock to 352° (-8°)
        float past12Rad = (float) Math.toRadians(-8.0 - 90.0);
        check(g.onPenMove(500f + (float) Math.cos(past12Rad) * 100f, 500f + (float) Math.sin(past12Rad) * 100f, 4f),
                "past 12 o'clock moves smoothly");
        check(g.knobAngle() == 352 && g.currentAngle() == 172,
                "knob stays at 352° (no 180° jump to 6 o'clock), nib angle wraps to 172° (got knob="
                        + g.knobAngle() + ", angle=" + g.currentAngle() + ")");
    }
}
