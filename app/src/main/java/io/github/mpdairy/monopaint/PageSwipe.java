package io.github.mpdairy.monopaint;

/**
 * One-finger long horizontal swipe across the canvas to turn pages like a book:
 * start near the far right and swipe left for the next page (adding a new page if on the last page);
 * start near the far left and swipe right for the previous page.
 * Pure Java so host tests can exercise it without Android.
 */
final class PageSwipe {
    static final int NONE = 0, PREVIOUS = -1, NEXT = 1;

    private int direction = NONE;
    private float startX, startY, travel, crossSlop, maxProgress;
    private long down;
    private boolean active, rejected;

    void start(float padLeft, float padWidth, float x, float y, long time,
               float minTravel, float crossTolerance) {
        float rel = (x - padLeft) / Math.max(1f, padWidth);
        if (rel >= 0.65f) {
            direction = NEXT;
        } else if (rel <= 0.35f) {
            direction = PREVIOUS;
        } else {
            direction = NONE;
            active = false;
            return;
        }
        startX = x;
        startY = y;
        down = time;
        travel = Math.max(minTravel, padWidth * 0.40f);
        crossSlop = crossTolerance;
        maxProgress = 0;
        active = true;
        rejected = false;
    }

    void reset() { active = false; direction = NONE; }

    int event(int action, long time, int pointers, boolean finger, float x, float y) {
        if (!active) return NONE;
        if (!finger || pointers != 1 || action == 3 || action == 5) { reset(); return NONE; }

        float progress = direction == NEXT ? startX - x : x - startX;
        float across = Math.abs(y - startY);
        float reverseSlop = Math.max(1f, crossSlop * 0.5f);

        if (time - down > 1800
                || progress < -reverseSlop
                || across > Math.max(crossSlop, Math.abs(progress) * 0.35f)
                || maxProgress - progress > reverseSlop) {
            rejected = true;
        }
        maxProgress = Math.max(maxProgress, progress);

        if (!rejected && progress >= travel && (action == 2 || action == 1)) {
            int result = direction;
            reset();
            return result;
        }
        if (action == 1) {
            reset();
        }
        return NONE;
    }
}
