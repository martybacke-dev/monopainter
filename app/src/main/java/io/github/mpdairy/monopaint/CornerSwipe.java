package io.github.mpdairy.monopaint;

/**
 * One-finger diagonal swipe to or from an upper corner to hide or restore both control panels.
 * Pure Java so host tests can exercise it without Android.
 */
final class CornerSwipe {
    static final int HIDE = 0, SHOW = 1;
    private static final float INV_SQRT2 = 0.70710678f;

    private int mode;
    private boolean rightCorner;
    private float width, startX, startY, startZone, slop, travel, reach, band;
    private long down, lastTime, lastMotion;
    private float lastDist, maxProgress, velocity, contactRadius;
    private boolean active, rejected;

    /** Starts tracking a diagonal swipe up toward the upper corner ({@code rightCorner ? (width,0) : (0,0)}). */
    void startHide(boolean rightCorner, float width, float x, float y, long time,
                   float slop, float travel, float reach, float band) {
        this.mode = HIDE;
        this.rightCorner = rightCorner;
        this.width = width;
        this.startX = x;
        this.startY = y;
        this.down = time;
        this.lastTime = time;
        this.lastMotion = time;
        this.slop = slop;
        this.travel = travel;
        this.reach = reach;
        this.band = band;
        float cornerX = rightCorner ? width : 0;
        float startDist = (float)Math.hypot(x - cornerX, y);
        this.lastDist = startDist;
        this.maxProgress = 0;
        this.velocity = 0;
        this.contactRadius = 0;
        this.active = true;
        this.rejected = startDist < travel + slop;
    }

    /** Starts tracking a diagonal swipe down from the upper corner to restore both panels. */
    void startShow(boolean rightCorner, float width, float x, float y, long time,
                   float startZone, float travel) {
        this.mode = SHOW;
        this.rightCorner = rightCorner;
        this.width = width;
        this.startX = x;
        this.startY = y;
        this.down = time;
        this.lastTime = time;
        this.lastMotion = time;
        this.startZone = startZone;
        this.travel = travel;
        this.maxProgress = 0;
        this.velocity = 0;
        this.contactRadius = 0;
        float cornerX = rightCorner ? width : 0;
        this.active = true;
        this.rejected = Math.abs(x - cornerX) > startZone || y > startZone;
    }

    void reset() { active = false; }

    /** Finger centers can disappear before reaching the bezel; retain their contact footprint. */
    void contact(float radius) {
        if (Float.isFinite(radius)) contactRadius = Math.max(contactRadius, Math.max(0, radius));
    }

    boolean event(int action, long time, int pointers, boolean finger, float x, float y) {
        if (!active) return false;
        if (!finger || pointers != 1 || action == 3 || action == 5) { reset(); return false; }

        float ux, uy;
        if (mode == HIDE) {
            ux = rightCorner ? INV_SQRT2 : -INV_SQRT2;
            uy = -INV_SQRT2;
        } else {
            ux = rightCorner ? -INV_SQRT2 : INV_SQRT2;
            uy = INV_SQRT2;
        }
        float dx = x - startX, dy = y - startY;
        float progress = dx * ux + dy * uy;
        float perp = Math.abs(dx * (-uy) + dy * ux);
        float motionSlop = Math.max(1f, travel / 2f);

        if (time - down > 1800
                || progress < -motionSlop
                || perp > Math.max(travel * 0.6f, Math.abs(progress) * 0.50f)
                || maxProgress - progress > motionSlop) {
            rejected = true;
        }
        maxProgress = Math.max(maxProgress, progress);

        if (mode == HIDE) {
            float cornerX = rightCorner ? width : 0;
            float dist = (float)Math.hypot(x - cornerX, y);
            if (time > lastTime && Math.abs(dist - lastDist) > 0.01f) {
                velocity = (lastDist - dist) / (time - lastTime);
                lastMotion = time;
            }
            float target = Math.max(reach, contactRadius);
            boolean reached = dist <= target && progress >= travel;
            lastDist = dist;
            lastTime = time;
            if (action == 2 && reached && !rejected) { active = false; return true; }
            if (action != 1) return false;
            active = false;
            boolean exiting = velocity >= travel / 120f && time - lastMotion <= 32 && dist <= target + band;
            return !rejected && progress >= travel && (reached || exiting);
        } else {
            if (action == 2 && !rejected && progress >= travel) { active = false; return true; }
            if (action != 1) return false;
            active = false;
            return !rejected && progress >= travel * 0.8f;
        }
    }
}
