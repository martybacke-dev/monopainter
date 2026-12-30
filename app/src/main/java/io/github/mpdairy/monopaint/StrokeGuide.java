package io.github.mpdairy.monopaint;

import java.util.ArrayList;

/**
 * Pure-Java stroke direction-locking and orthogonal projection filter for guided drawing.
 *
 * <p>On pen-down at any point on the canvas (not restricted to visible grid lines), computes
 * the exact candidate guide trajectories passing through that starting point. Once the pen
 * moves past a small direction-detection threshold, locks onto the candidate whose tangent
 * best aligns with the pen's motion, replays the buffered start cleanly, and projects all
 * subsequent samples onto that locked line, ray, or circular arc while preserving pressure
 * and tilt.
 */
final class StrokeGuide {
    interface SampleSink {
        void sample(float x, float y, float pressure, float tiltX, float tiltY);
    }

    private static final class BufferedSample {
        final float x, y, pressure, tiltX, tiltY;

        BufferedSample(float x, float y, float pressure, float tiltX, float tiltY) {
            this.x = x;
            this.y = y;
            this.pressure = pressure;
            this.tiltX = tiltX;
            this.tiltY = tiltY;
        }
    }

    /** A candidate 1D trajectory passing through the pen-down anchor. */
    private interface PathCandidate {
        /** Unit tangent vector at the pen-down anchor (direction sign doesn't matter). */
        float tangentX();
        float tangentY();
        /** Projects page point {@code (x, y)} orthogonally onto this path into {@code out[0..1]}. */
        void project(float x, float y, float[] out);
    }

    private static final class StraightLine implements PathCandidate {
        final float ax, ay;
        final float ux, uy;

        StraightLine(float ax, float ay, float ux, float uy) {
            this.ax = ax;
            this.ay = ay;
            float len = (float) Math.hypot(ux, uy);
            if (len > 1e-6f) {
                this.ux = ux / len;
                this.uy = uy / len;
            } else {
                this.ux = 1f;
                this.uy = 0f;
            }
        }

        @Override public float tangentX() { return ux; }
        @Override public float tangentY() { return uy; }

        @Override public void project(float x, float y, float[] out) {
            float t = (x - ax) * ux + (y - ay) * uy;
            out[0] = ax + ux * t;
            out[1] = ay + uy * t;
        }
    }

    private static final class CircleArc implements PathCandidate {
        final float cx, cy, r;
        final float tx, ty;

        CircleArc(float cx, float cy, float r, float anchorX, float anchorY) {
            this.cx = cx;
            this.cy = cy;
            this.r = r;
            float rx = anchorX - cx, ry = anchorY - cy;
            float len = (float) Math.hypot(rx, ry);
            if (len > 1e-6f) {
                this.tx = -ry / len;
                this.ty = rx / len;
            } else {
                this.tx = 1f;
                this.ty = 0f;
            }
        }

        @Override public float tangentX() { return tx; }
        @Override public float tangentY() { return ty; }

        @Override public void project(float x, float y, float[] out) {
            float dx = x - cx, dy = y - cy;
            float len = (float) Math.hypot(dx, dy);
            if (len > 1e-4f) {
                out[0] = cx + dx * (r / len);
                out[1] = cy + dy * (r / len);
            } else {
                out[0] = cx + r;
                out[1] = cy;
            }
        }
    }

    private final ArrayList<PathCandidate> candidates = new ArrayList<>(4);
    private final ArrayList<BufferedSample> buffer = new ArrayList<>(32);
    private final float[] projected = new float[2];
    private boolean active;
    private float anchorX, anchorY;
    private float lockDistance;
    private PathCandidate locked;
    private float lastX, lastY;

    boolean isActive() { return active; }
    boolean isLocked() { return locked != null; }
    float lastX() { return lastX; }
    float lastY() { return lastY; }

    /** Starts a guided stroke anchored at {@code (x0, y0)} in page coordinates. */
    void begin(DrawingGuide.Config config, int width, int height, float x0, float y0, float lockDistancePx) {
        reset();
        if (config == null || !config.locked) return;
        DrawingGuide.Config c = config.materialize(width, height);
        buildCandidates(c, x0, y0);
        if (candidates.isEmpty()) return;
        active = true;
        anchorX = x0;
        anchorY = y0;
        lastX = x0;
        lastY = y0;
        lockDistance = Math.max(4f, lockDistancePx);
    }

    /** Feeds one raw pen sample; emits guided samples to {@code sink}. */
    void feed(float x, float y, float pressure, float tiltX, float tiltY, SampleSink sink) {
        if (!active) {
            lastX = x;
            lastY = y;
            sink.sample(x, y, pressure, tiltX, tiltY);
            return;
        }
        if (locked == null) {
            buffer.add(new BufferedSample(x, y, pressure, tiltX, tiltY));
            float dx = x - anchorX, dy = y - anchorY;
            float dist = (float) Math.hypot(dx, dy);
            if (dist < lockDistance) {
                lastX = x;
                lastY = y;
                return;
            }
            float mx = dx / dist, my = dy / dist;
            PathCandidate best = candidates.get(0);
            float bestScore = -1f;
            for (PathCandidate cand : candidates) {
                float score = Math.abs(mx * cand.tangentX() + my * cand.tangentY());
                if (score > bestScore) {
                    bestScore = score;
                    best = cand;
                }
            }
            locked = best;
            for (BufferedSample s : buffer) {
                locked.project(s.x, s.y, projected);
                lastX = projected[0];
                lastY = projected[1];
                sink.sample(lastX, lastY, s.pressure, s.tiltX, s.tiltY);
            }
            buffer.clear();
            return;
        }
        locked.project(x, y, projected);
        lastX = projected[0];
        lastY = projected[1];
        sink.sample(lastX, lastY, pressure, tiltX, tiltY);
    }

    /** Flushes short taps that lifted before moving past the direction-lock threshold. */
    void finish(SampleSink sink) {
        if (active && locked == null && !buffer.isEmpty()) {
            for (BufferedSample s : buffer) {
                lastX = s.x;
                lastY = s.y;
                sink.sample(s.x, s.y, s.pressure, s.tiltX, s.tiltY);
            }
        }
        reset();
    }

    void reset() {
        active = false;
        locked = null;
        candidates.clear();
        buffer.clear();
    }

    private void buildCandidates(DrawingGuide.Config c, float x0, float y0) {
        candidates.clear();
        switch (c.type) {
            case ORTHOGONAL: {
                double rad = Math.toRadians(c.angleDeg);
                float cos = (float) Math.cos(rad), sin = (float) Math.sin(rad);
                candidates.add(new StraightLine(x0, y0, cos, sin));
                candidates.add(new StraightLine(x0, y0, -sin, cos));
                break;
            }
            case ISOMETRIC: {
                double rad = Math.toRadians(c.isoAngleDeg);
                float cos = (float) Math.cos(rad), sin = (float) Math.sin(rad);
                candidates.add(new StraightLine(x0, y0, cos, sin));
                candidates.add(new StraightLine(x0, y0, -cos, sin));
                if (c.isoVerticals) {
                    candidates.add(new StraightLine(x0, y0, 0f, 1f));
                }
                break;
            }
            case PERSPECTIVE_1PT: {
                float[] h = c.horizonAxis();
                float[] v = c.verticalAxis();
                candidates.add(new StraightLine(x0, y0, h[0], h[1]));
                candidates.add(new StraightLine(x0, y0, v[0], v[1]));
                addRayTo(x0, y0, c.vp1X, c.vp1Y);
                break;
            }
            case PERSPECTIVE_2PT: {
                float[] v = c.verticalAxis();
                candidates.add(new StraightLine(x0, y0, v[0], v[1]));
                addRayTo(x0, y0, c.vp1X, c.vp1Y);
                addRayTo(x0, y0, c.vp2X, c.vp2Y);
                break;
            }
            case PERSPECTIVE_3PT: {
                addRayTo(x0, y0, c.vp1X, c.vp1Y);
                addRayTo(x0, y0, c.vp2X, c.vp2Y);
                addRayTo(x0, y0, c.vp3X, c.vp3Y);
                break;
            }
            case CURVILINEAR: {
                buildCurvilinearCandidates(c, x0, y0);
                break;
            }
        }
    }

    private void addRayTo(float x0, float y0, float vpX, float vpY) {
        float dx = vpX - x0, dy = vpY - y0;
        if (Math.hypot(dx, dy) > 2f) {
            candidates.add(new StraightLine(x0, y0, dx, dy));
        }
    }

    private void buildCurvilinearCandidates(DrawingGuide.Config c, float x0, float y0) {
        double rad = Math.toRadians(c.angleDeg);
        float cos = (float) Math.cos(rad), sin = (float) Math.sin(rad);
        float dx = x0 - c.originX, dy = y0 - c.originY;
        float u0 = dx * cos + dy * sin;
        float v0 = -dx * sin + dy * cos;
        float R = c.radius;

        switch (c.curvilinearVariant) {
            case FISHEYE_5PT: {
                addHorizontalArcOrLine(c, cos, sin, R, u0, v0, x0, y0);
                addVerticalArcOrLine(c, cos, sin, R, u0, v0, x0, y0);
                addRayTo(x0, y0, c.originX, c.originY);
                break;
            }
            case CYLINDER_4PT_V: {
                // Straight horizontal parallel to rotated horizon + curved vertical arc.
                candidates.add(new StraightLine(x0, y0, cos, sin));
                addVerticalArcOrLine(c, cos, sin, R, u0, v0, x0, y0);
                break;
            }
            case CYLINDER_4PT_H: {
                // Curved horizontal arc + straight vertical perpendicular to rotated horizon.
                addHorizontalArcOrLine(c, cos, sin, R, u0, v0, x0, y0);
                candidates.add(new StraightLine(x0, y0, -sin, cos));
                break;
            }
        }
    }

    private void addHorizontalArcOrLine(DrawingGuide.Config c, float cos, float sin,
                                        float R, float u0, float v0, float x0, float y0) {
        float[] circle = DrawingGuide.horizontalCurvilinearCircle(R, u0, v0);
        if (circle == null) {
            candidates.add(new StraightLine(x0, y0, cos, sin));
        } else {
            // Local center (0, k) -> page space
            float k = circle[1];
            float pcx = c.originX - k * sin;
            float pcy = c.originY + k * cos;
            candidates.add(new CircleArc(pcx, pcy, circle[2], x0, y0));
        }
    }

    private void addVerticalArcOrLine(DrawingGuide.Config c, float cos, float sin,
                                      float R, float u0, float v0, float x0, float y0) {
        float[] circle = DrawingGuide.verticalCurvilinearCircle(R, u0, v0);
        if (circle == null) {
            candidates.add(new StraightLine(x0, y0, -sin, cos));
        } else {
            // Local center (h, 0) -> page space
            float h = circle[0];
            float pcx = c.originX + h * cos;
            float pcy = c.originY + h * sin;
            candidates.add(new CircleArc(pcx, pcy, circle[2], x0, y0));
        }
    }
}
