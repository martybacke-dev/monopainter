package io.github.mpdairy.monopaint;

import java.util.Arrays;

/**
 * Pure-Java state machine for two- and three-finger hold + stylus horizontal drag
 * brush-size and nib-angle configuration.
 *
 * <p>On Supernote tablets, capacitive touch and EMR stylus are separate input devices:
 * when 2 or 3 fingers are held on the canvas and the pen enters hover range, Android
 * cancels the finger stream ({@code ACTION_CANCEL}) 1 ms before delivering
 * {@code ACTION_HOVER_ENTER} for the stylus. This state machine handles both:
 * <ul>
 *   <li>Holding 2 or 3 stationary fingers for {@link #HOLD_MS} ms arms immediately so
 *       the on-screen graphics appear before the pen approaches.</li>
 *   <li>Bringing the pen in faster than {@link #HOLD_MS} ms while 2 or 3 stationary
 *       fingers are down latches across the {@code ACTION_CANCEL} → pen arrival
 *       transition.</li>
 * </ul>
 *
 * <p>When opened with a 2-finger hold on a shaped nib (Flat or Filbert), the overlay also
 * exposes a Rotate Nib control: tapping it toggles between size and nib-angle adjustment
 * (keeping the overlay open), or pressing and dragging directly from it rotates live and
 * commits on pen-up.
 */
final class BrushSizeGesture {
    /** Hold duration distinguishing a size-config press from a quick Undo/Redo tap. */
    static final long HOLD_MS = 280L;
    /** Max gap between finger ACTION_CANCEL and stylus hover/down arrival. */
    static final long CANCEL_TO_PEN_MS = 180L;
    /** Inactivity auto-dismiss timeout once the configuration box is open. */
    static final long IDLE_DISMISS_MS = 6000L;

    // Android MotionEvent masked action constants (kept pure-Java for host unit checks).
    static final int ACTION_DOWN = 0;
    static final int ACTION_UP = 1;
    static final int ACTION_MOVE = 2;
    static final int ACTION_CANCEL = 3;
    static final int ACTION_POINTER_DOWN = 5;
    static final int ACTION_POINTER_UP = 6;

    enum State {
        IDLE,
        TRACKING,
        PENDING_PEN,
        ARMED,
        DRAGGING
    }

    enum Target {
        NONE,
        MINIMUM,
        MAXIMUM,
        SINGLE_WIDTH
    }

    enum UpResult {
        COMMIT_AND_CLOSE,
        STAY_OPEN
    }

    private final float[] startX = new float[32];
    private final float[] startY = new float[32];
    private final boolean[] seen = new boolean[32];

    private State state = State.IDLE;
    private Target target = Target.NONE;
    private int fingerCount;
    private boolean rejected;
    private boolean fingersDown;
    private boolean initialHoldLifted;
    private long holdStartMs;
    private long canceledAtMs;
    private long lastActivityMs;

    private float fingersMinX, fingersMinY, fingersMaxX, fingersMaxY;
    private boolean hasFingerBounds;

    private float dragStartX;
    private int initialValue;
    private int dragStartValue;
    private int currentValue;
    private int minValue;
    private int maxValue;

    private boolean canRotateNib;
    private boolean rotatingNib;
    private boolean startedOnRotateButton;
    private boolean wasRotatingBeforePress;
    private boolean movedDuringDrag;
    private int initialAngle;
    private int dragStartAngle;
    private int currentAngle;

    State state() { return state; }
    Target target() { return target; }
    int fingerCount() { return fingerCount; }
    int currentValue() { return currentValue; }
    int initialValue() { return initialValue; }
    int currentAngle() { return currentAngle; }
    int initialAngle() { return initialAngle; }
    boolean canRotateNib() { return canRotateNib; }
    boolean isRotatingNib() { return rotatingNib; }
    long holdStartMs() { return holdStartMs; }
    long idleDismissMs() { return IDLE_DISMISS_MS; }
    boolean hasFingerBounds() { return hasFingerBounds; }
    float fingersMinX() { return fingersMinX; }
    float fingersMinY() { return fingersMinY; }
    float fingersMaxX() { return fingersMaxX; }
    float fingersMaxY() { return fingersMaxY; }
    boolean isOverlayVisible() { return state == State.ARMED || state == State.DRAGGING; }
    boolean isDragging() { return state == State.DRAGGING; }
    boolean isArmedOrDragging() { return state == State.ARMED || state == State.DRAGGING; }
    boolean hasSizeChanged() { return currentValue != initialValue; }
    boolean hasAngleChanged() { return canRotateNib && currentAngle != initialAngle; }
    boolean hasChanged() { return hasSizeChanged() || hasAngleChanged(); }

    /**
     * Resolves which size dimension {@code fingers} (2 or 3) adjusts for the active brush.
     * Variable-width brushes map 2 fingers → minimum, 3 fingers → maximum.
     * Single-width brushes (monoline or Note pens with width controls) map 2 fingers → width
     * and leave 3 fingers unused.
     */
    static Target resolveTarget(int fingers, ToolSettings settings, boolean monoline, NotePenProfile noteProfile) {
        if (settings == null || !settings.supportsCursor()) return Target.NONE;
        if (noteProfile != null) {
            if (!noteProfile.hasWidthControls()) return Target.NONE;
            return fingers == 2 ? Target.SINGLE_WIDTH : Target.NONE;
        }
        if (monoline) {
            return fingers == 2 ? Target.SINGLE_WIDTH : Target.NONE;
        }
        if (fingers == 2) return Target.MINIMUM;
        if (fingers == 3) return Target.MAXIMUM;
        return Target.NONE;
    }

    /** Returns a copy of {@code base} with only the targeted size dimension updated. */
    static ToolSettings applyValue(ToolSettings base, Target target, int value) {
        if (base == null || target == Target.NONE) return base;
        int limit = ToolSettings.sizeLimit(base.head);
        switch (target) {
            case MINIMUM: {
                int v = clamp(value, 1, base.maximum);
                return v == base.minimum ? base : base.minimum(v);
            }
            case MAXIMUM: {
                int v = clamp(value, Math.max(2, base.minimum), limit);
                return v == base.maximum ? base : base.size(v);
            }
            case SINGLE_WIDTH: {
                int v = clamp(value, 2, limit);
                return (v == base.maximum && v == base.minimum) ? base : base.size(v).minimum(v);
            }
            default:
                return base;
        }
    }

    /** Applies optional size and/or nib-angle adjustments to {@code base}. */
    static ToolSettings applySizeAndAngle(ToolSettings base, Target target, int value, boolean applySize,
                                          int angle, boolean applyAngle) {
        if (base == null) return null;
        ToolSettings result = applySize ? applyValue(base, target, value) : base;
        if (applyAngle && result.head != ToolSettings.Head.ROUND) {
            int clamped = clamp(angle, 0, 180);
            if (result.tilt || result.angle != clamped) {
                result = result.tilt(false).angle(clamped);
            }
        }
        return result;
    }

    static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    void reset() {
        state = State.IDLE;
        target = Target.NONE;
        fingerCount = 0;
        rejected = false;
        fingersDown = false;
        initialHoldLifted = false;
        holdStartMs = 0;
        canceledAtMs = 0;
        lastActivityMs = 0;
        hasFingerBounds = false;
        canRotateNib = false;
        rotatingNib = false;
        startedOnRotateButton = false;
        wasRotatingBeforePress = false;
        movedDuringDrag = false;
        Arrays.fill(seen, false);
    }

    /**
     * Feeds a fingers-only touch event.
     *
     * @return true if the gesture is currently ARMED (overlay shown) and this finger event
     *         should be consumed rather than passed to tap/navigation handlers.
     */
    boolean onFingerEvent(int action, long time, int[] ids, float[] xs, float[] ys, float slop) {
        if (state == State.DRAGGING) return true;

        if (action == ACTION_DOWN) {
            // A fresh finger touch after the initial hold fingers lifted dismisses the open box.
            if (state == State.ARMED && initialHoldLifted) {
                reset();
                return true;
            }
            reset();
            state = State.TRACKING;
            fingersDown = true;
            recordPointers(ids, xs, ys, slop);
            fingerCount = ids.length;
            return false;
        }

        if (state == State.IDLE || state == State.PENDING_PEN) {
            return false;
        }

        if (action == ACTION_CANCEL) {
            fingersDown = false;
            if (state == State.ARMED) {
                initialHoldLifted = true;
                canceledAtMs = time;
                lastActivityMs = time;
                return true;
            }
            if (state == State.TRACKING && !rejected && (fingerCount == 2 || fingerCount == 3)) {
                state = State.PENDING_PEN;
                canceledAtMs = time;
                return false;
            }
            reset();
            return false;
        }

        if (action == ACTION_UP) {
            fingersDown = false;
            if (state == State.ARMED) {
                // Keep the box open after the initial 2/3-finger hold lifts so the user
                // can comfortably bring the pen down without the box vanishing.
                initialHoldLifted = true;
                lastActivityMs = time;
                return true;
            }
            reset();
            return false;
        }

        if (action == ACTION_POINTER_UP) {
            if (state == State.ARMED) {
                if (ids.length - 1 <= 0) {
                    fingersDown = false;
                    initialHoldLifted = true;
                    lastActivityMs = time;
                }
                return true;
            }
            rejected = true;
            return false;
        }

        if (state == State.ARMED) {
            return true;
        }

        // State == TRACKING (ACTION_POINTER_DOWN or ACTION_MOVE)
        if (ids.length > 3) {
            rejected = true;
            return false;
        }
        recordPointers(ids, xs, ys, slop);
        if (rejected) return false;

        int prevCount = fingerCount;
        fingerCount = ids.length;
        if (fingerCount >= 2 && prevCount < 2) {
            holdStartMs = time;
        }
        return false;
    }

    private void recordPointers(int[] ids, float[] xs, float[] ys, float slop) {
        float minX = Float.POSITIVE_INFINITY, minY = Float.POSITIVE_INFINITY;
        float maxX = Float.NEGATIVE_INFINITY, maxY = Float.NEGATIVE_INFINITY;
        for (int i = 0; i < ids.length; i++) {
            int id = ids[i];
            if (id < 0 || id >= 32) {
                rejected = true;
                continue;
            }
            if (xs[i] < minX) minX = xs[i];
            if (ys[i] < minY) minY = ys[i];
            if (xs[i] > maxX) maxX = xs[i];
            if (ys[i] > maxY) maxY = ys[i];
            if (!seen[id]) {
                seen[id] = true;
                startX[id] = xs[i];
                startY[id] = ys[i];
            } else if (Math.hypot(xs[i] - startX[id], ys[i] - startY[id]) > slop) {
                rejected = true;
            }
        }
        if (minX <= maxX && minY <= maxY) {
            fingersMinX = minX;
            fingersMinY = minY;
            fingersMaxX = maxX;
            fingersMaxY = maxY;
            hasFingerBounds = true;
        }
    }

    /**
     * Checks whether the stationary 2- or 3-finger hold has crossed {@link #HOLD_MS}.
     *
     * @return true if this call transitioned the gesture into {@link State#ARMED}.
     */
    boolean onHoldTimeout(long now, ToolSettings settings, boolean monoline, NotePenProfile noteProfile) {
        if (state != State.TRACKING || rejected || !fingersDown) return false;
        if (fingerCount != 2 && fingerCount != 3) return false;
        if (now - holdStartMs < HOLD_MS) return false;
        return arm(now, settings, monoline, noteProfile);
    }

    /**
     * Notifies that the stylus entered or moved in hover range.
     *
     * @return true if this call transitioned {@code PENDING_PEN} → {@code ARMED}.
     */
    boolean onPenHover(long now, ToolSettings settings, boolean monoline, NotePenProfile noteProfile) {
        if (state == State.PENDING_PEN) {
            if (now - canceledAtMs <= CANCEL_TO_PEN_MS) {
                if (arm(now, settings, monoline, noteProfile)) {
                    initialHoldLifted = true;
                    return true;
                }
            }
            reset();
            return false;
        }
        if (state == State.ARMED) {
            lastActivityMs = now;
        }
        return false;
    }

    /** Notifies that the stylus left hover range. */
    void onPenHoverExit(long now) {
        if (state == State.ARMED) {
            lastActivityMs = now;
        }
    }

    /**
     * Checks whether a pending or idle armed gesture should expire.
     *
     * @return true if the gesture expired and was reset to {@link State#IDLE}.
     */
    boolean onIdleTimeout(long now) {
        if (state == State.PENDING_PEN && now - canceledAtMs > CANCEL_TO_PEN_MS) {
            reset();
            return true;
        }
        if (state == State.ARMED && !fingersDown
                && lastActivityMs > 0 && now - lastActivityMs >= IDLE_DISMISS_MS) {
            reset();
            return true;
        }
        return false;
    }

    /** Handles stylus touch-down without hitting the rotate button. */
    boolean onPenDown(float viewX, long now, ToolSettings settings, boolean monoline, NotePenProfile noteProfile) {
        return onPenDown(viewX, false, now, settings, monoline, noteProfile);
    }

    /**
     * Handles stylus touch-down, optionally on the Rotate Nib button.
     *
     * @return true if the pen-down is consumed to start dragging or toggle rotate mode.
     */
    boolean onPenDown(float viewX, boolean hitRotateButton, long now,
                      ToolSettings settings, boolean monoline, NotePenProfile noteProfile) {
        if (state == State.PENDING_PEN) {
            if (now - canceledAtMs <= CANCEL_TO_PEN_MS) {
                if (!arm(now, settings, monoline, noteProfile)) {
                    reset();
                    return false;
                }
                initialHoldLifted = true;
            } else {
                reset();
                return false;
            }
        }
        if (state != State.ARMED) return false;
        state = State.DRAGGING;
        lastActivityMs = now;
        dragStartX = viewX;
        dragStartValue = currentValue;
        dragStartAngle = currentAngle;
        movedDuringDrag = false;
        startedOnRotateButton = hitRotateButton && canRotateNib;
        wasRotatingBeforePress = rotatingNib;
        if (startedOnRotateButton && !rotatingNib) {
            rotatingNib = true;
        }
        return true;
    }

    /** Convenience overload for size-only horizontal drag (used by tests). */
    boolean onPenMove(float viewX, float pxPerStep) {
        return onPenMove(viewX, pxPerStep, pxPerStep, 0f);
    }

    /**
     * Handles horizontal stylus drag while {@link State#DRAGGING}.
     *
     * @param viewX         current stylus X in upright view coordinates
     * @param pxPerSizeStep screen pixels of horizontal movement per 1 unit of size (or 1 Note step)
     * @param pxPerDeg      screen pixels of horizontal movement per 1 degree of nib rotation
     * @param tapSlop       movement threshold distinguishing a tap on the Rotate button from a drag
     * @return true if the live size or nib angle changed
     */
    boolean onPenMove(float viewX, float pxPerSizeStep, float pxPerDeg, float tapSlop) {
        if (state != State.DRAGGING) return false;
        float dx = viewX - dragStartX;
        if (Math.abs(dx) > tapSlop) {
            movedDuringDrag = true;
        }
        if (startedOnRotateButton && !movedDuringDrag) {
            return false;
        }
        if (rotatingNib) {
            if (pxPerDeg <= 0f) return false;
            int delta = Math.round(dx / pxPerDeg);
            int next = clamp(dragStartAngle + delta, 0, 180);
            if (next == currentAngle) return false;
            currentAngle = next;
            return true;
        }
        if (pxPerSizeStep <= 0f) return false;
        int delta = Math.round(dx / pxPerSizeStep);
        int next = clamp(dragStartValue + delta, minValue, maxValue);
        if (next == currentValue) return false;
        currentValue = next;
        return true;
    }

    /**
     * Finishes stylus touch. If the user tapped the Rotate button without dragging, toggles
     * rotate mode and stays {@link State#ARMED} ({@link UpResult#STAY_OPEN}); otherwise
     * resets to {@link State#IDLE} ({@link UpResult#COMMIT_AND_CLOSE}).
     */
    UpResult onPenUp(long now) {
        if (state == State.DRAGGING && startedOnRotateButton && !movedDuringDrag) {
            rotatingNib = !wasRotatingBeforePress;
            startedOnRotateButton = false;
            lastActivityMs = now;
            state = State.ARMED;
            return UpResult.STAY_OPEN;
        }
        reset();
        return UpResult.COMMIT_AND_CLOSE;
    }

    UpResult onPenUp() {
        return onPenUp(lastActivityMs);
    }

    private boolean arm(long now, ToolSettings settings, boolean monoline, NotePenProfile noteProfile) {
        Target resolved = resolveTarget(fingerCount, settings, monoline, noteProfile);
        if (resolved == Target.NONE) {
            reset();
            return false;
        }
        this.target = resolved;
        this.lastActivityMs = now;
        this.canRotateNib = (fingerCount == 2 && noteProfile == null && settings.head != ToolSettings.Head.ROUND);
        this.rotatingNib = false;
        this.initialAngle = settings.angle;
        this.dragStartAngle = settings.angle;
        this.currentAngle = settings.angle;
        if (noteProfile != null) {
            int[] steps = NotePenProfile.allowedSteps(noteProfile.kind);
            this.minValue = 0;
            this.maxValue = Math.max(0, steps.length - 1);
            this.initialValue = noteProfile.activeStepIndex();
            this.dragStartValue = this.initialValue;
            this.currentValue = this.initialValue;
        } else {
            int limit = ToolSettings.sizeLimit(settings.head);
            switch (resolved) {
                case MINIMUM:
                    this.minValue = 1;
                    this.maxValue = settings.maximum;
                    this.initialValue = settings.minimum;
                    break;
                case MAXIMUM:
                    this.minValue = Math.max(2, settings.minimum);
                    this.maxValue = limit;
                    this.initialValue = settings.maximum;
                    break;
                case SINGLE_WIDTH:
                default:
                    this.minValue = 2;
                    this.maxValue = limit;
                    this.initialValue = settings.maximum;
                    break;
            }
            this.dragStartValue = this.initialValue;
            this.currentValue = this.initialValue;
        }
        this.state = State.ARMED;
        return true;
    }
}
