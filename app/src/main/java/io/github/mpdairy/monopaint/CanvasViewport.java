package io.github.mpdairy.monopaint;

/** Bounded page magnification, free rotation, translation, and quick-pinch fit toggle in view pixels. */
final class CanvasViewport {
    private static final float SNAP_DEGREES = 4f;
    float zoom = 1, fitScale = 1, x, y;
    /** Current canvas rotation in degrees, normalized to (-180, 180], with magnetic snapping near quarter turns. */
    float angle;
    private float rawAngle;
    private boolean heldLayout, opening, untouched;
    private float width, height, pageWidth, pageHeight;
    /** Saved viewport state for the quick-pinch toggle to fit-to-screen and back. */
    private boolean quickFitted;
    private float savedScale, savedX, savedY, savedAngle;

    void configure(float width, float height, float pageWidth, float pageHeight) {
        float heldScale = scale();
        this.width = width; this.height = height;
        this.pageWidth = pageWidth; this.pageHeight = pageHeight;
        fitScale = Math.min(1, Math.min(width / pageWidth, height / pageHeight));
        zoom = heldLayout ? heldScale / fitScale : Math.max(1, Math.min(8 / fitScale, zoom));
        if (!heldLayout) clamp();
    }
    float scale() { return fitScale * zoom; }
    int percent() { return Math.round(scale() * 100); }
    int degrees() {
        int d = Math.round(angle);
        if (d == -180) return 180;
        return d == 0 ? 0 : d;
    }
    boolean isRotated() { return Math.abs(angle) > 0.01f; }
    boolean isQuickFitted() { return quickFitted; }

    void reset() {
        heldLayout = false; zoom = 1; x = y = 0; angle = rawAngle = 0;
        quickFitted = false; opening = untouched = true;
    }
    /** True once after each reset, for the first layout to choose where the page opens. */
    boolean opening() { boolean first = opening; opening = false; return first; }
    /** Still where the page opened: no pan, zoom, rotation or chrome change since the reset. */
    boolean untouched() { return untouched; }
    /** Open at 100% rather than fitted, for a page that fits the screen under the bars. */
    void openActualSize(boolean leftHanded) { actualSize(leftHanded); untouched = true; }
    /** 100% placement centered on the full screen, independent of control panels. */
    float homeX(boolean leftHanded) { return (width - pageWidth) / 2f; }
    float homeY() { return (height - pageHeight) / 2f; }
    void actualSize(boolean leftHanded) {
        angle = rawAngle = 0; quickFitted = false;
        hold(1, homeX(leftHanded), homeY());
        clamp();
    }
    /** Retain the exact view while chrome changes around it. */
    void hold(float scale, float x, float y) {
        heldLayout = true; untouched = false; zoom = scale / fitScale; this.x = x; this.y = y;
    }
    /** Restores an exact scale, translation, and rotation snapshot. */
    void restore(float scale, float x, float y, float angle) {
        this.angle = this.rawAngle = normalizeAngle(angle);
        quickFitted = false;
        hold(scale, x, y);
        if (Math.abs(scale - fitScale) < 0.001f && !isRotated()) heldLayout = false;
        clamp();
    }
    /** Resets canvas rotation to 0 degrees while keeping the viewport center and zoom intact. */
    void resetRotation() {
        if (!isRotated()) return;
        float cx = width / 2f, cy = height / 2f;
        float oldAngle = angle;
        angle = rawAngle = 0;
        quickFitted = false; untouched = false;
        double rad = Math.toRadians(-oldAngle);
        float c = (float)Math.cos(rad), s = (float)Math.sin(rad);
        float dx = cx - x, dy = cy - y;
        x = cx - (dx * c - dy * s);
        y = cy - (dx * s + dy * c);
        clamp();
    }
    /**
     * Quick-pinch toggle: snaps from the current zoomed/rotated view to full-page fit (0 degrees),
     * or returns to the previously saved zoom, pan, and rotation on a second quick pinch.
     */
    boolean quickPinchToggle() { return quickPinchToggle(quickFitted); }
    boolean quickPinchToggle(boolean wasQuickFitted) {
        if (wasQuickFitted) {
            float s = savedScale, sx = savedX, sy = savedY, sa = savedAngle;
            quickFitted = false;
            restore(s, sx, sy, sa);
            return true;
        }
        boolean alreadyFitted = !heldLayout && Math.abs(zoom - 1f) < 0.03f && !isRotated();
        if (alreadyFitted) return false;
        savedScale = scale(); savedX = x; savedY = y; savedAngle = angle;
        heldLayout = false; zoom = 1; angle = rawAngle = 0;
        x = Math.max(0, (width - pageWidth * fitScale) / 2f);
        y = Math.max(0, (height - pageHeight * fitScale) / 2f);
        quickFitted = true; untouched = false;
        clamp();
        return true;
    }

    void gesture(float factor, float oldX, float oldY, float newX, float newY) {
        gesture(factor, 0, oldX, oldY, newX, newY);
    }
    void gesture(float factor, float deltaDegrees, float oldX, float oldY, float newX, float newY) {
        if (!Float.isFinite(factor) || factor <= 0 || !Float.isFinite(deltaDegrees)) return;
        // A hidden bar may leave a previously fitted page below the new fit scale.
        // Panning must not unexpectedly magnify it; pinch out or reset to adopt the new fit.
        float next = Math.max(Math.min(1, zoom), Math.min(8 / fitScale, zoom * factor));
        heldLayout = next < 1; untouched = false; quickFitted = false;
        float ratio = next / zoom;
        float oldAngle = angle;
        if (deltaDegrees != 0) {
            rawAngle = normalizeAngle(rawAngle + deltaDegrees);
            angle = snapAngle(rawAngle);
        }
        float dAngle = angle - oldAngle;
        float dx = oldX - x, dy = oldY - y;
        if (Math.abs(dAngle) > 1e-5f) {
            double rad = Math.toRadians(dAngle);
            float c = (float)Math.cos(rad), s = (float)Math.sin(rad);
            float rx = (dx * c - dy * s) * ratio;
            float ry = (dx * s + dy * c) * ratio;
            x = newX - rx; y = newY - ry;
        } else {
            x = newX - dx * ratio; y = newY - dy * ratio;
        }
        zoom = next;
        clamp();
    }

    static float normalizeAngle(float deg) {
        float a = deg % 360f;
        if (a <= -180f) a += 360f;
        else if (a > 180f) a -= 360f;
        return a == -0.0f ? 0f : a;
    }
    static float snapAngle(float deg) {
        float a = normalizeAngle(deg);
        float[] targets = {0f, 90f, -90f, 180f, -180f};
        for (float t : targets) {
            if (Math.abs(a - t) <= SNAP_DEGREES) return t == -180f ? 180f : t;
        }
        return a;
    }

    private void clamp() {
        float s = scale(), w = pageWidth * s, h = pageHeight * s;
        if (!isRotated()) {
            x = Math.max(Math.min(0, width - w), Math.min(Math.max(0, width - w), x));
            y = Math.max(Math.min(0, height - h), Math.min(Math.max(0, height - h), y));
            return;
        }
        double rad = Math.toRadians(angle);
        float c = (float)Math.cos(rad), sn = (float)Math.sin(rad);
        float x1 = w * c, y1 = w * sn;
        float x2 = -h * sn, y2 = h * c;
        float x3 = x1 + x2, y3 = y1 + y2;
        float minX = Math.min(0, Math.min(x1, Math.min(x2, x3)));
        float maxX = Math.max(0, Math.max(x1, Math.max(x2, x3)));
        float minY = Math.min(0, Math.min(y1, Math.min(y2, y3)));
        float maxY = Math.max(0, Math.max(y1, Math.max(y2, y3)));
        float lowX = Math.min(-minX, width - maxX), highX = Math.max(-minX, width - maxX);
        float lowY = Math.min(-minY, height - maxY), highY = Math.max(-minY, height - maxY);
        x = Math.max(lowX, Math.min(highX, x));
        y = Math.max(lowY, Math.min(highY, y));
    }
}
