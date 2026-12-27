package io.github.mpdairy.monopaint;

import java.util.Arrays;

/**
 * Pure-Java state machine for two- and three-finger hold + stylus horizontal drag
 * brush-size adjustment.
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
 */
final class BrushSizeGesture {
    /** Hold duration distinguishing a size-config press from a quick Undo/Redo tap. */
    static final long HOLD_MS = 280L;
    /** Max gap between finger ACTION_CANCEL and stylus hover/down arrival. */
    static final long CANCEL_TO_PEN_MS = 180L;
    /** Max gap between stylus ACTION_HOVER_EXIT and stylus ACTION_DOWN when touching glass. */
    static final long HOVER_EXIT_TO_DOWN_MS = 200L;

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

    private final float[] startX = new float[32];
    private final float[] startY = new float[32];
    private final boolean[] seen = new boolean[32];

    private State state = State.IDLE;
    private Target target = Target.NONE;
    private int fingerCount;
    private boolean rejected;
    private boolean fingersDown;
    private boolean penHovering;
    private long holdStartMs;
    private long canceledAtMs;
    private long hoverExitAtMs;

    private float dragStartX;
    private int initialValue;
    private int currentValue;
    private int minValue;
    private int maxValue;

    State state() { return state; }
    Target target() { return target; }
    int fingerCount() { return fingerCount; }
    int currentValue() { return currentValue; }
    int initialValue() { return initialValue; }
    long holdStartMs() { return holdStartMs; }
    boolean isOverlayVisible() { return state == State.ARMED || state == State.DRAGGING; }
    boolean isDragging() { return state == State.DRAGGING; }
    boolean isArmedOrDragging() { return state == State.ARMED || state == State.DRAGGING; }
    boolean hasChanged() { return currentValue != initialValue; }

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

    static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    void reset() {
        state = State.IDLE;
        target = Target.NONE;
        fingerCount = 0;
        rejected = false;
        fingersDown = false;
        penHovering = false;
        holdStartMs = 0;
        canceledAtMs = 0;
        hoverExitAtMs = 0;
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
            // A fresh finger touch while armed after pen canceled previous fingers restarts cleanly.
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
                canceledAtMs = time;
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
                // User lifted fingers without ever bringing the pen in → exit cleanly.
                reset();
                return true;
            }
            reset();
            return false;
        }

        if (action == ACTION_POINTER_UP) {
            int remaining = ids.length - 1;
            if (state == State.ARMED) {
                if (remaining <= 0) {
                    reset();
                }
                return true;
            }
            // Lifting a finger during tracking ends hold detection (lets quick taps fire Undo/Redo).
            rejected = true;
            return false;
        }

        if (state == State.ARMED) {
            // Allow a 3rd finger to land briefly right after arming if not yet hovering? No:
            // once armed at 280 ms, keep the armed target steady while fingers remain held.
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
        for (int i = 0; i < ids.length; i++) {
            int id = ids[i];
            if (id < 0 || id >= 32) {
                rejected = true;
                continue;
            }
            if (!seen[id]) {
                seen[id] = true;
                startX[id] = xs[i];
                startY[id] = ys[i];
            } else if (Math.hypot(xs[i] - startX[id], ys[i] - startY[id]) > slop) {
                rejected = true;
            }
        }
    }

    /**
     * Checks whether the stationary 2- or 3-finger hold has crossed {@link #HOLD_MS}.
     * Call from a delayed timer posted when {@code fingerCount} reaches 2.
     *
     * @return true if this call transitioned the gesture into {@link State#ARMED}.
     */
    boolean onHoldTimeout(long now, ToolSettings settings, boolean monoline, NotePenProfile noteProfile) {
        if (state != State.TRACKING || rejected || !fingersDown) return false;
        if (fingerCount != 2 && fingerCount != 3) return false;
        if (now - holdStartMs < HOLD_MS) return false;
        return arm(settings, monoline, noteProfile);
    }

    /**
     * Notifies that the stylus entered or moved in hover range.
     *
     * @return true if this call transitioned {@code PENDING_PEN} → {@code ARMED}.
     */
    boolean onPenHover(long now, ToolSettings settings, boolean monoline, NotePenProfile noteProfile) {
        if (state == State.PENDING_PEN) {
            if (now - canceledAtMs <= CANCEL_TO_PEN_MS) {
                if (arm(settings, monoline, noteProfile)) {
                    penHovering = true;
                    return true;
                }
            }
            reset();
            return false;
        }
        if (state == State.ARMED) {
            penHovering = true;
            hoverExitAtMs = 0;
        }
        return false;
    }

    /** Notifies that the stylus left hover range. */
    void onPenHoverExit(long now) {
        penHovering = false;
        if (state == State.ARMED && !fingersDown) {
            hoverExitAtMs = now;
        }
    }

    /**
     * Checks whether an armed gesture whose fingers were canceled and whose pen exited hover
     * should expire because the user pulled the pen away without touching down.
     *
     * @return true if the gesture expired and was reset to {@link State#IDLE}.
     */
    boolean onHoverExitTimeout(long now) {
        if (state == State.PENDING_PEN && now - canceledAtMs > CANCEL_TO_PEN_MS) {
            reset();
            return true;
        }
        if (state == State.ARMED && !fingersDown && !penHovering
                && hoverExitAtMs > 0 && now - hoverExitAtMs >= HOVER_EXIT_TO_DOWN_MS) {
            reset();
            return true;
        }
        return false;
    }

    /**
     * Handles stylus touch-down.
     *
     * @return true if the pen-down is consumed to start brush-size dragging.
     */
    boolean onPenDown(float viewX, long now, ToolSettings settings, boolean monoline, NotePenProfile noteProfile) {
        if (state == State.PENDING_PEN) {
            if (now - canceledAtMs <= CANCEL_TO_PEN_MS) {
                if (!arm(settings, monoline, noteProfile)) {
                    reset();
                    return false;
                }
            } else {
                reset();
                return false;
            }
        }
        if (state != State.ARMED) return false;
        state = State.DRAGGING;
        hoverExitAtMs = 0;
        dragStartX = viewX;
        return true;
    }

    /**
     * Handles horizontal stylus drag while {@link State#DRAGGING}.
     *
     * @param viewX     current stylus X in upright view coordinates
     * @param pxPerStep screen pixels of horizontal movement per 1 unit of size (or 1 Note step)
     * @return true if {@link #currentValue()} changed
     */
    boolean onPenMove(float viewX, float pxPerStep) {
        if (state != State.DRAGGING || pxPerStep <= 0f) return false;
        int delta = Math.round((viewX - dragStartX) / pxPerStep);
        int next = clamp(initialValue + delta, minValue, maxValue);
        if (next == currentValue) return false;
        currentValue = next;
        return true;
    }

    /** Finishes dragging on stylus lift. Caller reads {@link #currentValue()} / {@link #target()} before calling. */
    void onPenUp() {
        reset();
    }

    private boolean arm(ToolSettings settings, boolean monoline, NotePenProfile noteProfile) {
        Target resolved = resolveTarget(fingerCount, settings, monoline, noteProfile);
        if (resolved == Target.NONE) {
            reset();
            return false;
        }
        this.target = resolved;
        if (noteProfile != null) {
            int[] steps = NotePenProfile.allowedSteps(noteProfile.kind);
            this.minValue = 0;
            this.maxValue = Math.max(0, steps.length - 1);
            this.initialValue = noteProfile.activeStepIndex();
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
            this.currentValue = this.initialValue;
        }
        this.state = State.ARMED;
        return true;
    }
}
