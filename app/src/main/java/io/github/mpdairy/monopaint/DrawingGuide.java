package io.github.mpdairy.monopaint;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Pure-Java parametric model and geometry helpers for MonoPaint's drawing guide grids:
 * 2D Grid (lines or dots), Isometric, Curvilinear (5-point fisheye, 4-point vertical,
 * 4-point horizontal), and 1/2/3-point perspective.
 *
 * <p>Kept free of Android imports so host unit checks can validate every grid mode,
 * handle edit, persistence round-trip, and stroke projection directly.
 */
final class DrawingGuide {
    static final int MIN_SPACING = 16;
    static final int MAX_SPACING = 300;
    static final int DEFAULT_SPACING = 75;

    static final int MIN_OPACITY = 5;
    static final int MAX_OPACITY = 100;
    static final int DEFAULT_OPACITY = 50;

    static final int MIN_LINE_THICKNESS = 1;
    static final int MAX_LINE_THICKNESS = 8;
    static final int DEFAULT_LINE_THICKNESS = 2;

    static final int MIN_DENSITY = 4;
    static final int MAX_DENSITY = 48;
    static final int DEFAULT_PERSPECTIVE_RAYS = 16;
    static final int DEFAULT_CURVILINEAR_BANDS = 8;

    static final float MIN_ISO_ANGLE = 15f;
    static final float MAX_ISO_ANGLE = 45f;
    static final float DEFAULT_ISO_ANGLE = 30f;

    static final float MIN_RADIUS = 80f;

    enum Type {
        ORTHOGONAL("Grid", "Grid"),
        ISOMETRIC("Isometric", "Iso"),
        CURVILINEAR("Curvilinear", "Curve"),
        PERSPECTIVE_1PT("1-Point", "1-Pt"),
        PERSPECTIVE_2PT("2-Point", "2-Pt"),
        PERSPECTIVE_3PT("3-Point", "3-Pt");

        final String label;
        final String shortLabel;

        Type(String label, String shortLabel) {
            this.label = label;
            this.shortLabel = shortLabel;
        }
    }

    enum CurvilinearVariant {
        FISHEYE_5PT("5-Point Fisheye", "5-Pt"),
        CYLINDER_4PT_V("4-Point Vertical", "4-Pt V"),
        CYLINDER_4PT_H("4-Point Horizontal", "4-Pt H");

        final String label;
        final String shortLabel;

        CurvilinearVariant(String label, String shortLabel) {
            this.label = label;
            this.shortLabel = shortLabel;
        }
    }

    /** Interactive handle identifiers used in on-canvas Edit Grid mode. */
    static final int HANDLE_NONE = -1;
    static final int HANDLE_ORIGIN = 0;
    static final int HANDLE_RADIUS = 1;
    static final int HANDLE_VP1 = 2;
    static final int HANDLE_VP2 = 3;
    static final int HANDLE_VP3 = 4;
    static final int HANDLE_HORIZON = 5;

    static final class Handle {
        final int id;
        final float x, y;
        final String label;

        Handle(int id, float x, float y, String label) {
            this.id = id;
            this.x = x;
            this.y = y;
            this.label = label;
        }
    }

    /** Immutable per-page guide configuration. */
    static final class Config {
        /** Default unconfigured state; pages with this config stay in legacy TSM3/4/5 format. */
        static final Config NONE = new Config(
                false, Type.ORTHOGONAL, false, false, true, DEFAULT_OPACITY,
                false, DEFAULT_SPACING, 0f, true, DEFAULT_ISO_ANGLE,
                CurvilinearVariant.FISHEYE_5PT, DEFAULT_CURVILINEAR_BANDS, DEFAULT_PERSPECTIVE_RAYS,
                true, true,
                Float.NaN, Float.NaN, Float.NaN,
                Float.NaN, Float.NaN, Float.NaN, Float.NaN, Float.NaN, Float.NaN
        );

        final boolean configured;
        final Type type;
        final boolean visible;
        final boolean locked;
        final boolean aboveArtwork;
        final int opacity;
        final int lineThickness;

        // Orthogonal & Isometric options
        final boolean dots;
        final int spacing;
        final float angleDeg;
        final boolean isoVerticals;
        final float isoAngleDeg;

        // Curvilinear & Perspective options
        final CurvilinearVariant curvilinearVariant;
        final int curvilinearBands;
        final int perspectiveRays;
        final boolean showHorizon;
        final boolean lockHorizon;

        // Control points in page pixel coordinates (NaN until materialized for page size)
        final float originX, originY;
        final float radius;
        final float vp1X, vp1Y;
        final float vp2X, vp2Y;
        final float vp3X, vp3Y;

        Config(boolean configured, Type type, boolean visible, boolean locked, boolean aboveArtwork, int opacity,
               boolean dots, int spacing, float angleDeg, boolean isoVerticals, float isoAngleDeg,
               CurvilinearVariant curvilinearVariant, int curvilinearBands, int perspectiveRays,
               boolean showHorizon, boolean lockHorizon,
               float originX, float originY, float radius,
               float vp1X, float vp1Y, float vp2X, float vp2Y, float vp3X, float vp3Y) {
            this(configured, type, visible, locked, aboveArtwork, opacity, DEFAULT_LINE_THICKNESS,
                    dots, spacing, angleDeg, isoVerticals, isoAngleDeg,
                    curvilinearVariant, curvilinearBands, perspectiveRays,
                    showHorizon, lockHorizon,
                    originX, originY, radius, vp1X, vp1Y, vp2X, vp2Y, vp3X, vp3Y);
        }

        Config(boolean configured, Type type, boolean visible, boolean locked, boolean aboveArtwork, int opacity,
               int lineThickness,
               boolean dots, int spacing, float angleDeg, boolean isoVerticals, float isoAngleDeg,
               CurvilinearVariant curvilinearVariant, int curvilinearBands, int perspectiveRays,
               boolean showHorizon, boolean lockHorizon,
               float originX, float originY, float radius,
               float vp1X, float vp1Y, float vp2X, float vp2Y, float vp3X, float vp3Y) {
            this.configured = configured;
            this.type = type == null ? Type.ORTHOGONAL : type;
            this.visible = visible;
            this.locked = locked;
            this.aboveArtwork = aboveArtwork;
            this.opacity = clamp(opacity, MIN_OPACITY, MAX_OPACITY);
            this.lineThickness = clamp(lineThickness, MIN_LINE_THICKNESS, MAX_LINE_THICKNESS);
            this.dots = dots;
            this.spacing = clamp(spacing, MIN_SPACING, MAX_SPACING);
            this.angleDeg = normalizeAngle(angleDeg);
            this.isoVerticals = isoVerticals;
            this.isoAngleDeg = clamp(isoAngleDeg, MIN_ISO_ANGLE, MAX_ISO_ANGLE);
            this.curvilinearVariant = curvilinearVariant == null ? CurvilinearVariant.FISHEYE_5PT : curvilinearVariant;
            this.curvilinearBands = clamp(curvilinearBands, MIN_DENSITY, 24);
            this.perspectiveRays = clamp(perspectiveRays, 6, MAX_DENSITY);
            this.showHorizon = showHorizon;
            this.lockHorizon = lockHorizon;
            this.originX = originX;
            this.originY = originY;
            this.radius = radius;
            this.vp1X = vp1X;
            this.vp1Y = vp1Y;
            this.vp2X = vp2X;
            this.vp2Y = vp2Y;
            this.vp3X = vp3X;
            this.vp3Y = vp3Y;
        }

        /** True when this page has non-default guide metadata worth saving in TSM6. */
        boolean isStored() {
            return configured || visible || locked;
        }

        /** Ensures all control points are finite for a page of {@code width} × {@code height}. */
        Config materialize(int width, int height) {
            float cx = width * 0.5f, cy = height * 0.5f;
            float r = Math.max(MIN_RADIUS, Math.min(width, height) * 0.44f);
            float ox = Float.isFinite(originX) ? originX : cx;
            float oy = Float.isFinite(originY) ? originY : cy;
            float rad = Float.isFinite(radius) ? Math.max(MIN_RADIUS, radius) : r;
            float p1x = Float.isFinite(vp1X) ? vp1X : (type == Type.PERSPECTIVE_1PT ? cx : width * 0.12f);
            float p1y = Float.isFinite(vp1Y) ? vp1Y : height * 0.45f;
            float p2x = Float.isFinite(vp2X) ? vp2X : width * 0.88f;
            float p2y = Float.isFinite(vp2Y) ? vp2Y : height * 0.45f;
            float p3x = Float.isFinite(vp3X) ? vp3X : cx;
            float p3y = Float.isFinite(vp3Y) ? vp3Y : height * 0.92f;
            if (configured && ox == originX && oy == originY && rad == radius
                    && p1x == vp1X && p1y == vp1Y && p2x == vp2X && p2y == vp2Y
                    && p3x == vp3X && p3y == vp3Y) {
                return this;
            }
            return new Config(true, type, visible, locked, aboveArtwork, opacity, lineThickness,
                    dots, spacing, angleDeg, isoVerticals, isoAngleDeg,
                    curvilinearVariant, curvilinearBands, perspectiveRays,
                    showHorizon, lockHorizon,
                    ox, oy, rad, p1x, p1y, p2x, p2y, p3x, p3y);
        }

        /** Resets control points for the active grid type back to clean defaults for this page. */
        Config resetGeometry(int width, int height) {
            float cx = width * 0.5f, cy = height * 0.5f;
            float r = Math.max(MIN_RADIUS, Math.min(width, height) * 0.44f);
            float p1x = type == Type.PERSPECTIVE_1PT ? cx : width * 0.12f;
            float p1y = height * 0.45f;
            float p2x = width * 0.88f;
            float p2y = height * 0.45f;
            float p3x = cx;
            float p3y = height * 0.92f;
            return new Config(true, type, visible, locked, aboveArtwork, opacity, lineThickness,
                    dots, DEFAULT_SPACING, 0f, isoVerticals, DEFAULT_ISO_ANGLE,
                    curvilinearVariant, curvilinearBands, perspectiveRays,
                    showHorizon, lockHorizon,
                    cx, cy, r, p1x, p1y, p2x, p2y, p3x, p3y);
        }

        /** Translates control points when blank margins are added around the page. */
        Config translate(float dx, float dy) {
            if (!isStored() || (dx == 0f && dy == 0f)) return this;
            return new Config(configured, type, visible, locked, aboveArtwork, opacity, lineThickness,
                    dots, spacing, angleDeg, isoVerticals, isoAngleDeg,
                    curvilinearVariant, curvilinearBands, perspectiveRays,
                    showHorizon, lockHorizon,
                    shift(originX, dx), shift(originY, dy), radius,
                    shift(vp1X, dx), shift(vp1Y, dy),
                    shift(vp2X, dx), shift(vp2Y, dy),
                    shift(vp3X, dx), shift(vp3Y, dy));
        }

        private static float shift(float v, float delta) {
            return Float.isFinite(v) ? v + delta : v;
        }

        String shortBadge() {
            if (type == Type.CURVILINEAR) return curvilinearVariant.shortLabel;
            return type.shortLabel;
        }

        /** Returns the active type with sensible VP layout when switching between 1-Pt and 2/3-Pt. */
        Config withType(Type nextType, int width, int height) {
            boolean wasConfigured = configured;
            Config base = materialize(width, height);
            if (base.type == nextType && wasConfigured) return base;
            float p1x = base.vp1X, p1y = base.vp1Y;
            float p2x = base.vp2X, p2y = base.vp2Y;
            float p3x = base.vp3X, p3y = base.vp3Y;
            if (nextType == Type.PERSPECTIVE_1PT && (!wasConfigured || base.type != Type.PERSPECTIVE_1PT)) {
                p1x = width * 0.5f;
                p1y = (base.vp1Y + base.vp2Y) * 0.5f;
            } else if ((nextType == Type.PERSPECTIVE_2PT || nextType == Type.PERSPECTIVE_3PT)
                    && base.type == Type.PERSPECTIVE_1PT) {
                float horizonY = base.vp1Y;
                p1x = width * 0.12f;
                p1y = horizonY;
                p2x = width * 0.88f;
                p2y = horizonY;
                if (nextType == Type.PERSPECTIVE_3PT) {
                    p3x = width * 0.5f;
                    p3y = horizonY < height * 0.5f ? height * 0.92f : height * 0.08f;
                }
            }
            return new Config(true, nextType, base.visible, base.locked, base.aboveArtwork, base.opacity, base.lineThickness,
                    base.dots, base.spacing, base.angleDeg, base.isoVerticals, base.isoAngleDeg,
                    base.curvilinearVariant, base.curvilinearBands, base.perspectiveRays,
                    base.showHorizon, base.lockHorizon,
                    base.originX, base.originY, base.radius,
                    p1x, p1y, p2x, p2y, p3x, p3y);
        }

        Config withVisible(boolean value, int width, int height) {
            Config base = materialize(width, height);
            return new Config(true, base.type, value, base.locked, base.aboveArtwork, base.opacity, base.lineThickness,
                    base.dots, base.spacing, base.angleDeg, base.isoVerticals, base.isoAngleDeg,
                    base.curvilinearVariant, base.curvilinearBands, base.perspectiveRays,
                    base.showHorizon, base.lockHorizon,
                    base.originX, base.originY, base.radius,
                    base.vp1X, base.vp1Y, base.vp2X, base.vp2Y, base.vp3X, base.vp3Y);
        }

        Config withLocked(boolean value, int width, int height) {
            Config base = materialize(width, height);
            return new Config(true, base.type, base.visible, value, base.aboveArtwork, base.opacity, base.lineThickness,
                    base.dots, base.spacing, base.angleDeg, base.isoVerticals, base.isoAngleDeg,
                    base.curvilinearVariant, base.curvilinearBands, base.perspectiveRays,
                    base.showHorizon, base.lockHorizon,
                    base.originX, base.originY, base.radius,
                    base.vp1X, base.vp1Y, base.vp2X, base.vp2Y, base.vp3X, base.vp3Y);
        }

        Config withAboveArtwork(boolean value) {
            return new Config(true, type, visible, locked, value, opacity, lineThickness,
                    dots, spacing, angleDeg, isoVerticals, isoAngleDeg,
                    curvilinearVariant, curvilinearBands, perspectiveRays,
                    showHorizon, lockHorizon,
                    originX, originY, radius, vp1X, vp1Y, vp2X, vp2Y, vp3X, vp3Y);
        }

        Config withOpacity(int value) {
            return new Config(true, type, visible, locked, aboveArtwork, value, lineThickness,
                    dots, spacing, angleDeg, isoVerticals, isoAngleDeg,
                    curvilinearVariant, curvilinearBands, perspectiveRays,
                    showHorizon, lockHorizon,
                    originX, originY, radius, vp1X, vp1Y, vp2X, vp2Y, vp3X, vp3Y);
        }

        Config withLineThickness(int value) {
            return new Config(true, type, visible, locked, aboveArtwork, opacity, value,
                    dots, spacing, angleDeg, isoVerticals, isoAngleDeg,
                    curvilinearVariant, curvilinearBands, perspectiveRays,
                    showHorizon, lockHorizon,
                    originX, originY, radius, vp1X, vp1Y, vp2X, vp2Y, vp3X, vp3Y);
        }

        Config withDots(boolean value) {
            return new Config(true, type, visible, locked, aboveArtwork, opacity, lineThickness,
                    value, spacing, angleDeg, isoVerticals, isoAngleDeg,
                    curvilinearVariant, curvilinearBands, perspectiveRays,
                    showHorizon, lockHorizon,
                    originX, originY, radius, vp1X, vp1Y, vp2X, vp2Y, vp3X, vp3Y);
        }

        Config withSpacing(int value) {
            return new Config(true, type, visible, locked, aboveArtwork, opacity, lineThickness,
                    dots, value, angleDeg, isoVerticals, isoAngleDeg,
                    curvilinearVariant, curvilinearBands, perspectiveRays,
                    showHorizon, lockHorizon,
                    originX, originY, radius, vp1X, vp1Y, vp2X, vp2Y, vp3X, vp3Y);
        }

        Config withAngleDeg(float value) {
            return new Config(true, type, visible, locked, aboveArtwork, opacity, lineThickness,
                    dots, spacing, value, isoVerticals, isoAngleDeg,
                    curvilinearVariant, curvilinearBands, perspectiveRays,
                    showHorizon, lockHorizon,
                    originX, originY, radius, vp1X, vp1Y, vp2X, vp2Y, vp3X, vp3Y);
        }

        Config withIsoVerticals(boolean value) {
            return new Config(true, type, visible, locked, aboveArtwork, opacity, lineThickness,
                    dots, spacing, angleDeg, value, isoAngleDeg,
                    curvilinearVariant, curvilinearBands, perspectiveRays,
                    showHorizon, lockHorizon,
                    originX, originY, radius, vp1X, vp1Y, vp2X, vp2Y, vp3X, vp3Y);
        }

        Config withIsoAngleDeg(float value) {
            return new Config(true, type, visible, locked, aboveArtwork, opacity, lineThickness,
                    dots, spacing, angleDeg, isoVerticals, value,
                    curvilinearVariant, curvilinearBands, perspectiveRays,
                    showHorizon, lockHorizon,
                    originX, originY, radius, vp1X, vp1Y, vp2X, vp2Y, vp3X, vp3Y);
        }

        Config withCurvilinearVariant(CurvilinearVariant variant) {
            return new Config(true, type, visible, locked, aboveArtwork, opacity, lineThickness,
                    dots, spacing, angleDeg, isoVerticals, isoAngleDeg,
                    variant, curvilinearBands, perspectiveRays,
                    showHorizon, lockHorizon,
                    originX, originY, radius, vp1X, vp1Y, vp2X, vp2Y, vp3X, vp3Y);
        }

        Config withCurvilinearBands(int value) {
            return new Config(true, type, visible, locked, aboveArtwork, opacity, lineThickness,
                    dots, spacing, angleDeg, isoVerticals, isoAngleDeg,
                    curvilinearVariant, value, perspectiveRays,
                    showHorizon, lockHorizon,
                    originX, originY, radius, vp1X, vp1Y, vp2X, vp2Y, vp3X, vp3Y);
        }

        Config withPerspectiveRays(int value) {
            return new Config(true, type, visible, locked, aboveArtwork, opacity, lineThickness,
                    dots, spacing, angleDeg, isoVerticals, isoAngleDeg,
                    curvilinearVariant, curvilinearBands, value,
                    showHorizon, lockHorizon,
                    originX, originY, radius, vp1X, vp1Y, vp2X, vp2Y, vp3X, vp3Y);
        }

        Config withShowHorizon(boolean value) {
            return new Config(true, type, visible, locked, aboveArtwork, opacity, lineThickness,
                    dots, spacing, angleDeg, isoVerticals, isoAngleDeg,
                    curvilinearVariant, curvilinearBands, perspectiveRays,
                    value, lockHorizon,
                    originX, originY, radius, vp1X, vp1Y, vp2X, vp2Y, vp3X, vp3Y);
        }

        Config withLockHorizon(boolean value) {
            float y2 = value ? vp1Y : vp2Y;
            return new Config(true, type, visible, locked, aboveArtwork, opacity, lineThickness,
                    dots, spacing, angleDeg, isoVerticals, isoAngleDeg,
                    curvilinearVariant, curvilinearBands, perspectiveRays,
                    showHorizon, value,
                    originX, originY, radius, vp1X, vp1Y, vp2X, y2, vp3X, vp3Y);
        }

        /** Moves VP1 and VP2 symmetrically apart or closer along the horizon line. */
        Config withVpSpread(float halfSpread) {
            float clamped = Math.max(40f, halfSpread);
            float mx = (vp1X + vp2X) * 0.5f;
            float my = (vp1Y + vp2Y) * 0.5f;
            float dx = vp2X - vp1X, dy = vp2Y - vp1Y;
            float len = (float) Math.hypot(dx, dy);
            float ux = len > 1e-3f ? dx / len : 1f;
            float uy = len > 1e-3f ? dy / len : 0f;
            return new Config(true, type, visible, locked, aboveArtwork, opacity, lineThickness,
                    dots, spacing, angleDeg, isoVerticals, isoAngleDeg,
                    curvilinearVariant, curvilinearBands, perspectiveRays,
                    showHorizon, lockHorizon,
                    originX, originY, radius,
                    mx - ux * clamped, my - uy * clamped,
                    mx + ux * clamped, my + uy * clamped,
                    vp3X, vp3Y);
        }

        /** Moves VP3 vertically relative to the horizon midpoint (negative = above / zenith, positive = below / nadir). */
        Config withVp3Offset(float signedDistance) {
            float mx = (vp1X + vp2X) * 0.5f;
            float my = (vp1Y + vp2Y) * 0.5f;
            float[] vert = verticalAxis();
            float dist = Math.abs(signedDistance) < 60f ? (signedDistance < 0 ? -60f : 60f) : signedDistance;
            return new Config(true, type, visible, locked, aboveArtwork, opacity, lineThickness,
                    dots, spacing, angleDeg, isoVerticals, isoAngleDeg,
                    curvilinearVariant, curvilinearBands, perspectiveRays,
                    showHorizon, lockHorizon,
                    originX, originY, radius,
                    vp1X, vp1Y, vp2X, vp2Y,
                    mx + vert[0] * dist, my + vert[1] * dist);
        }

        /** Adjusts the curvilinear radius (distance from center to perimeter vanishing points). */
        Config withRadius(float value) {
            return new Config(true, type, visible, locked, aboveArtwork, opacity, lineThickness,
                    dots, spacing, angleDeg, isoVerticals, isoAngleDeg,
                    curvilinearVariant, curvilinearBands, perspectiveRays,
                    showHorizon, lockHorizon,
                    originX, originY, Math.max(MIN_RADIUS, value),
                    vp1X, vp1Y, vp2X, vp2Y, vp3X, vp3Y);
        }

        /** Unit vector along the horizon (left-to-right). */
        float[] horizonAxis() {
            if (type == Type.PERSPECTIVE_2PT || type == Type.PERSPECTIVE_3PT) {
                if (!lockHorizon) {
                    float dx = vp2X - vp1X, dy = vp2Y - vp1Y;
                    float len = (float) Math.hypot(dx, dy);
                    if (len > 1e-3f) return new float[]{dx / len, dy / len};
                }
                return new float[]{1f, 0f};
            }
            if (type == Type.PERSPECTIVE_1PT) {
                if (!lockHorizon) {
                    double rad = Math.toRadians(angleDeg);
                    return new float[]{(float) Math.cos(rad), (float) Math.sin(rad)};
                }
                return new float[]{1f, 0f};
            }
            double rad = Math.toRadians(angleDeg);
            return new float[]{(float) Math.cos(rad), (float) Math.sin(rad)};
        }

        /** Unit vector perpendicular to the horizon (downward). */
        float[] verticalAxis() {
            float[] h = horizonAxis();
            return new float[]{-h[1], h[0]};
        }

        /** Lists interactive on-canvas handles for Edit Grid mode, in page coordinates. */
        List<Handle> handles(int width, int height) {
            Config c = materialize(width, height);
            ArrayList<Handle> list = new ArrayList<>();
            switch (c.type) {
                case ORTHOGONAL:
                case ISOMETRIC:
                    list.add(new Handle(HANDLE_ORIGIN, c.originX, c.originY, "Origin"));
                    break;
                case CURVILINEAR: {
                    list.add(new Handle(HANDLE_ORIGIN, c.originX, c.originY, "Center"));
                    double rad = Math.toRadians(c.angleDeg);
                    float rx = c.originX + (float) Math.cos(rad) * c.radius;
                    float ry = c.originY + (float) Math.sin(rad) * c.radius;
                    list.add(new Handle(HANDLE_RADIUS, rx, ry, "Size"));
                    break;
                }
                case PERSPECTIVE_1PT:
                    list.add(new Handle(HANDLE_VP1, c.vp1X, c.vp1Y, "VP1"));
                    if (!c.lockHorizon) {
                        float[] h = c.horizonAxis();
                        float dist = Math.min(width, height) * 0.25f;
                        list.add(new Handle(HANDLE_HORIZON, c.vp1X + h[0] * dist, c.vp1Y + h[1] * dist, "Tilt"));
                    }
                    break;
                case PERSPECTIVE_2PT:
                    list.add(new Handle(HANDLE_VP1, c.vp1X, c.vp1Y, "VP1"));
                    list.add(new Handle(HANDLE_VP2, c.vp2X, c.vp2Y, "VP2"));
                    break;
                case PERSPECTIVE_3PT:
                    list.add(new Handle(HANDLE_VP1, c.vp1X, c.vp1Y, "VP1"));
                    list.add(new Handle(HANDLE_VP2, c.vp2X, c.vp2Y, "VP2"));
                    list.add(new Handle(HANDLE_VP3, c.vp3X, c.vp3Y, "VP3"));
                    break;
            }
            return list;
        }

        /** Finds the handle within {@code reach} page pixels of {@code (x, y)}, or {@link #HANDLE_NONE}. */
        int hitHandle(float x, float y, float reach, int width, int height) {
            int best = HANDLE_NONE;
            float bestDist = reach;
            for (Handle h : handles(width, height)) {
                float d = (float) Math.hypot(x - h.x, y - h.y);
                if (d <= bestDist) {
                    bestDist = d;
                    best = h.id;
                }
            }
            return best;
        }

        /** Returns an updated config after dragging {@code handleId} to page point {@code (x, y)}. */
        Config moveHandle(int handleId, float x, float y, int width, int height) {
            Config c = materialize(width, height);
            switch (handleId) {
                case HANDLE_ORIGIN:
                    return new Config(true, c.type, c.visible, c.locked, c.aboveArtwork, c.opacity, c.lineThickness,
                            c.dots, c.spacing, c.angleDeg, c.isoVerticals, c.isoAngleDeg,
                            c.curvilinearVariant, c.curvilinearBands, c.perspectiveRays,
                            c.showHorizon, c.lockHorizon,
                            x, y, c.radius, c.vp1X, c.vp1Y, c.vp2X, c.vp2Y, c.vp3X, c.vp3Y);
                case HANDLE_RADIUS: {
                    float dx = x - c.originX, dy = y - c.originY;
                    float r = Math.max(MIN_RADIUS, (float) Math.hypot(dx, dy));
                    float deg = c.lockHorizon ? c.angleDeg : (float) Math.toDegrees(Math.atan2(dy, dx));
                    return new Config(true, c.type, c.visible, c.locked, c.aboveArtwork, c.opacity, c.lineThickness,
                            c.dots, c.spacing, deg, c.isoVerticals, c.isoAngleDeg,
                            c.curvilinearVariant, c.curvilinearBands, c.perspectiveRays,
                            c.showHorizon, c.lockHorizon,
                            c.originX, c.originY, r, c.vp1X, c.vp1Y, c.vp2X, c.vp2Y, c.vp3X, c.vp3Y);
                }
                case HANDLE_HORIZON: {
                    float dx = x - c.vp1X, dy = y - c.vp1Y;
                    if (Math.hypot(dx, dy) < 8f) return c;
                    float deg = (float) Math.toDegrees(Math.atan2(dy, dx));
                    return c.withAngleDeg(deg);
                }
                case HANDLE_VP1: {
                    float y2 = (c.lockHorizon && (c.type == Type.PERSPECTIVE_2PT || c.type == Type.PERSPECTIVE_3PT)) ? y : c.vp2Y;
                    return new Config(true, c.type, c.visible, c.locked, c.aboveArtwork, c.opacity, c.lineThickness,
                            c.dots, c.spacing, c.angleDeg, c.isoVerticals, c.isoAngleDeg,
                            c.curvilinearVariant, c.curvilinearBands, c.perspectiveRays,
                            c.showHorizon, c.lockHorizon,
                            c.originX, c.originY, c.radius, x, y, c.vp2X, y2, c.vp3X, c.vp3Y);
                }
                case HANDLE_VP2: {
                    float y1 = (c.lockHorizon && (c.type == Type.PERSPECTIVE_2PT || c.type == Type.PERSPECTIVE_3PT)) ? y : c.vp1Y;
                    return new Config(true, c.type, c.visible, c.locked, c.aboveArtwork, c.opacity, c.lineThickness,
                            c.dots, c.spacing, c.angleDeg, c.isoVerticals, c.isoAngleDeg,
                            c.curvilinearVariant, c.curvilinearBands, c.perspectiveRays,
                            c.showHorizon, c.lockHorizon,
                            c.originX, c.originY, c.radius, c.vp1X, y1, x, y, c.vp3X, c.vp3Y);
                }
                case HANDLE_VP3:
                    return new Config(true, c.type, c.visible, c.locked, c.aboveArtwork, c.opacity, c.lineThickness,
                            c.dots, c.spacing, c.angleDeg, c.isoVerticals, c.isoAngleDeg,
                            c.curvilinearVariant, c.curvilinearBands, c.perspectiveRays,
                            c.showHorizon, c.lockHorizon,
                            c.originX, c.originY, c.radius, c.vp1X, c.vp1Y, c.vp2X, c.vp2Y, x, y);
                default:
                    return c;
            }
        }

        /**
         * Key characterizing only the visual appearance of the grid (excluding {@code locked}
         * and {@code aboveArtwork}), so toggling guided lock doesn't re-rasterize the guide mask.
         */
        boolean sameRaster(Config other) {
            if (other == null) return false;
            return type == other.type && lineThickness == other.lineThickness
                    && dots == other.dots && spacing == other.spacing
                    && floatEq(angleDeg, other.angleDeg)
                    && isoVerticals == other.isoVerticals && floatEq(isoAngleDeg, other.isoAngleDeg)
                    && curvilinearVariant == other.curvilinearVariant
                    && curvilinearBands == other.curvilinearBands
                    && perspectiveRays == other.perspectiveRays
                    && showHorizon == other.showHorizon
                    && floatEq(originX, other.originX) && floatEq(originY, other.originY)
                    && floatEq(radius, other.radius)
                    && floatEq(vp1X, other.vp1X) && floatEq(vp1Y, other.vp1Y)
                    && floatEq(vp2X, other.vp2X) && floatEq(vp2Y, other.vp2Y)
                    && floatEq(vp3X, other.vp3X) && floatEq(vp3Y, other.vp3Y);
        }

        @Override public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof Config)) return false;
            Config other = (Config) o;
            return configured == other.configured && type == other.type
                    && visible == other.visible && locked == other.locked
                    && aboveArtwork == other.aboveArtwork && opacity == other.opacity
                    && lockHorizon == other.lockHorizon && sameRaster(other);
        }

        @Override public int hashCode() {
            return Objects.hash(configured, type, visible, locked, aboveArtwork, opacity, lineThickness,
                    dots, spacing, Float.floatToIntBits(angleDeg), isoVerticals,
                    Float.floatToIntBits(isoAngleDeg), curvilinearVariant, curvilinearBands,
                    perspectiveRays, showHorizon, lockHorizon,
                    Float.floatToIntBits(originX), Float.floatToIntBits(originY),
                    Float.floatToIntBits(radius),
                    Float.floatToIntBits(vp1X), Float.floatToIntBits(vp1Y),
                    Float.floatToIntBits(vp2X), Float.floatToIntBits(vp2Y),
                    Float.floatToIntBits(vp3X), Float.floatToIntBits(vp3Y));
        }
    }

    /**
     * Computes the circle {@code (cx, cy, r)} in local curvilinear coordinates passing through
     * {@code (-R, 0)}, {@code (+R, 0)}, and {@code (u0, v0)}, or {@code null} when degenerate
     * (straight horizon line {@code v = 0}).
     */
    static float[] horizontalCurvilinearCircle(float R, float u0, float v0) {
        if (Math.abs(v0) < 1e-3f * R) return null;
        double k = ((double) u0 * u0 + (double) v0 * v0 - (double) R * R) / (2.0 * v0);
        double r = Math.hypot(R, k);
        if (!Double.isFinite(k) || !Double.isFinite(r) || r > 1e6 * R) return null;
        return new float[]{0f, (float) k, (float) r};
    }

    /**
     * Computes the circle {@code (cx, cy, r)} in local curvilinear coordinates passing through
     * {@code (0, -R)}, {@code (0, +R)}, and {@code (u0, v0)}, or {@code null} when degenerate
     * (straight meridian line {@code u = 0}).
     */
    static float[] verticalCurvilinearCircle(float R, float u0, float v0) {
        if (Math.abs(u0) < 1e-3f * R) return null;
        double h = ((double) u0 * u0 + (double) v0 * v0 - (double) R * R) / (2.0 * u0);
        double r = Math.hypot(R, h);
        if (!Double.isFinite(h) || !Double.isFinite(r) || r > 1e6 * R) return null;
        return new float[]{(float) h, 0f, (float) r};
    }

    private static boolean floatEq(float a, float b) {
        return (Float.isNaN(a) && Float.isNaN(b)) || Float.floatToIntBits(a) == Float.floatToIntBits(b);
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static float clamp(float value, float min, float max) {
        if (!Float.isFinite(value)) return min;
        return Math.max(min, Math.min(max, value));
    }

    private static float normalizeAngle(float deg) {
        if (!Float.isFinite(deg)) return 0f;
        float a = deg % 180f;
        if (a > 90f) a -= 180f;
        if (a <= -90f) a += 180f;
        return a;
    }

    private DrawingGuide() {}
}
