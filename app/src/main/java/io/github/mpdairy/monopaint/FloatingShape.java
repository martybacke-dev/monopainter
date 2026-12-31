package io.github.mpdairy.monopaint;

/**
 * A newly drawn shape held live on the canvas after pen-up so the artist can adjust its
 * position, size, and rotation (or endpoints for a line) before tapping outside to commit it.
 */
final class FloatingShape {
    static final int NONE = -1, MOVE = 0, ROTATE = 1, SCALE = 2;
    static final int END_A = 2, END_B = 3;
    /** Turns within this many degrees of a quarter turn settle on it. */
    private static final double SNAP = 4;

    final ToolSettings settings;
    /** Optional custom vector shape; null for built-in geometric shapes. */
    final CustomShape customShape;
    /** When {@link #customShape} is a vector, true renders it filled (default) and false strokes its outline. */
    final boolean customFilled;
    private final int pageWidth, pageHeight;
    // Line endpoints (used when settings.shape == LINE).
    float x0, y0, x1, y1;
    // Centered box pose (used for Rectangle, Square, Oval, Circle, and other box shapes).
    float centerX, centerY, halfW, halfH;
    /** Radians, clockwise on the page. */
    double angle;
    /** When true, corner scaling maintains {@code settings.shape.defaultAspect}. */
    boolean lockProportion;

    // Drag start state
    private float startX, startY, startX1, startY1, startHalfW, startHalfH, anchorX, anchorY;
    private double startAngle;
    private int knobEdge = -1;
    private boolean knobInside, turning;

    private FloatingShape(ToolSettings settings, CustomShape customShape, boolean customFilled, int pageWidth, int pageHeight) {
        this.settings = settings;
        this.customShape = customShape;
        this.customFilled = customFilled;
        this.pageWidth = pageWidth;
        this.pageHeight = pageHeight;
    }

    /** Creates a live adjustable shape from the initial drag, or null if the drag was too tiny. */
    static FloatingShape fromDrag(ToolSettings settings, int pageWidth, int pageHeight,
                                  float startX, float startY, float endX, float endY) {
        return fromDrag(settings, null, true, pageWidth, pageHeight, startX, startY, endX, endY, settings.shape.uniformAspect);
    }

    /** Creates a live adjustable shape, optionally locking to {@code settings.shape.defaultAspect}. */
    static FloatingShape fromDrag(ToolSettings settings, int pageWidth, int pageHeight,
                                  float startX, float startY, float endX, float endY, boolean lockProportion) {
        return fromDrag(settings, null, true, pageWidth, pageHeight, startX, startY, endX, endY, lockProportion);
    }

    /** Creates a live adjustable built-in or custom vector shape. */
    static FloatingShape fromDrag(ToolSettings settings, CustomShape customShape, boolean customFilled,
                                  int pageWidth, int pageHeight,
                                  float startX, float startY, float endX, float endY, boolean lockProportion) {
        FloatingShape shape = new FloatingShape(settings, customShape, customFilled, pageWidth, pageHeight);
        if (customShape == null && settings.shape.endpointLine) {
            float sx = clamp(startX, 0, pageWidth), sy = clamp(startY, 0, pageHeight);
            float ex = clamp(endX, 0, pageWidth), ey = clamp(endY, 0, pageHeight);
            if (Math.hypot(ex - sx, ey - sy) < 2) return null;
            shape.x0 = sx; shape.y0 = sy; shape.x1 = ex; shape.y1 = ey;
            return shape;
        }
        boolean locked = lockProportion || (customShape == null && settings.shape.uniformAspect);
        shape.lockProportion = locked;
        if (customShape == null && (settings.shape == ToolSettings.Shape.CIRCLE
                || settings.shape == ToolSettings.Shape.REGULAR_SPHERE)) {
            float radius = (float)Math.hypot(endX - startX, endY - startY);
            if (radius < 1) return null;
            shape.centerX = startX; shape.centerY = startY;
            shape.halfW = radius; shape.halfH = radius;
            return shape;
        }
        float ex = clamp(endX, 0, pageWidth), ey = clamp(endY, 0, pageHeight);
        if (locked) {
            float aspect = shape.defaultAspect();
            float dx = ex - startX, dy = ey - startY;
            float h = Math.max(Math.abs(dy), Math.abs(dx) / aspect);
            float w = h * aspect;
            ex = startX + Math.copySign(w, dx == 0 ? 1f : dx);
            ey = startY + Math.copySign(h, dy == 0 ? 1f : dy);
        }
        float left = Math.min(startX, ex), right = Math.max(startX, ex);
        float top = Math.min(startY, ey), bottom = Math.max(startY, ey);
        if (right - left < 2 || bottom - top < 2) return null;
        shape.centerX = (left + right) / 2f;
        shape.centerY = (top + bottom) / 2f;
        shape.halfW = (right - left) / 2f;
        shape.halfH = (bottom - top) / 2f;
        return shape;
    }

    float defaultAspect() {
        return customShape != null ? customShape.aspect : settings.shape.defaultAspect;
    }

    boolean isLine() { return customShape == null && settings.shape.endpointLine; }
    boolean isProportionLocked() { return !isLine() && lockProportion; }

    /**
     * Toggles between default-proportion scaling and freestyle scaling before commit.
     * When re-locking, snaps width and height to {@link #defaultAspect()} around the
     * current center while preserving overall visual size.
     */
    void toggleProportionLock() {
        if (isLine()) return;
        lockProportion = !lockProportion;
        if (lockProportion) {
            double aspect = defaultAspect();
            double geoMean = Math.sqrt(Math.max(4.0, (double)halfW * halfH));
            double sqrtAspect = Math.sqrt(aspect);
            halfW = (float)Math.max(2.0, geoMean * sqrtAspect);
            halfH = (float)Math.max(2.0, geoMean / sqrtAspect);
        }
    }

    /** Position {x, y} of the proportion-lock badge beside the rotate knob, or null for lines. */
    float[] lockBadge(float[] knob, float spacing) {
        if (isLine() || knob == null) return null;
        float nx = knob[0] - knob[2], ny = knob[1] - knob[3];
        float len = (float)Math.hypot(nx, ny);
        if (len < 1e-4f) return new float[]{knob[0] + spacing, knob[1]};
        float tx = -ny / len, ty = nx / len;
        return new float[]{knob[0] + tx * spacing, knob[1] + ty * spacing};
    }

    /** Endpoints of a line: {x0, y0, x1, y1}. */
    float[] endpoints() { return new float[]{x0, y0, x1, y1}; }

    /** Four corners of the rotated bounding box, clockwise from top-left: x, y pairs. */
    float[] corners() {
        float[] corners = new float[8];
        double c = Math.cos(angle), s = Math.sin(angle);
        float dxw = (float)(c * halfW), dyw = (float)(s * halfW);
        float dxh = (float)(-s * halfH), dyh = (float)(c * halfH);
        corners[0] = centerX - dxw - dxh; corners[1] = centerY - dyw - dyh;
        corners[2] = centerX + dxw - dxh; corners[3] = centerY + dyw - dyh;
        corners[4] = centerX + dxw + dxh; corners[5] = centerY + dyw + dyh;
        corners[6] = centerX - dxw + dxh; corners[7] = centerY - dyw + dyh;
        return corners;
    }

    /**
     * The turning knob beside the top-facing edge (same placement rules as FloatingSelection).
     * Returns null for a line (lines rotate by dragging either endpoint).
     */
    float[] knob(float upX, float upY, float distance, float[] visible) {
        if (isLine()) return null;
        float[] c = corners();
        if (knobEdge < 0) {
            float best = -Float.MAX_VALUE;
            for (int i = 0; i < 4; i++) {
                float[] normal = outward(c, i);
                float facing = normal[0] * upX + normal[1] * upY;
                if (facing > best) { best = facing; knobEdge = i; }
            }
        }
        float[] knob = knobAt(c, knobEdge, distance, false);
        if (!turning && !inside(knob, visible)) {
            int opposite = (knobEdge + 2) % 4;
            float[] flipped = knobAt(c, opposite, distance, false);
            if (inside(flipped, visible)) {
                knobEdge = opposite;
                knobInside = false;
                return flipped;
            }
            knobInside = true;
        }
        return knobInside ? knobAt(c, knobEdge, distance, true) : knob;
    }
    private static boolean inside(float[] point, float[] visible) {
        return point[0] >= visible[0] && point[1] >= visible[1]
                && point[0] <= visible[2] && point[1] <= visible[3];
    }

    private float[] knobAt(float[] c, int edge, float distance, boolean inside) {
        float[] normal = outward(c, edge);
        int next = (edge + 1) % 4;
        float midX = (c[2 * edge] + c[2 * next]) / 2f, midY = (c[2 * edge + 1] + c[2 * next + 1]) / 2f;
        if (inside) distance = -Math.min(distance, (edge % 2 == 0 ? halfH : halfW));
        return new float[]{midX + normal[0] * distance, midY + normal[1] * distance, midX, midY};
    }

    private static float[] outward(float[] c, int i) {
        int next = (i + 1) % 4;
        float dx = c[2 * next] - c[2 * i], dy = c[2 * next + 1] - c[2 * i + 1];
        float length = (float)Math.hypot(dx, dy);
        return length == 0 ? new float[]{0, -1} : new float[]{dy / length, -dx / length};
    }

    /** What a pen-down at (x, y) grabs, mirroring Lasso's controls, or {@link #NONE} outside. */
    int hit(float x, float y, float[] knob, float reach) {
        if (isLine()) {
            double da = Math.hypot(x - x0, y - y0), db = Math.hypot(x - x1, y - y1);
            if (da <= reach || db <= reach) return da <= db ? END_A : END_B;
            return pointToSegment(x, y, x0, y0, x1, y1) <= Math.max(reach, settings.outlineWidth / 2f + reach * 0.5f)
                    ? MOVE : NONE;
        }
        if (knob != null && Math.hypot(x - knob[0], y - knob[1]) <= reach) return ROTATE;
        float[] local = toLocal(x, y);
        boolean inside = Math.abs(local[0]) <= halfW && Math.abs(local[1]) <= halfH;
        if (inside && Math.min(halfW, halfH) * 2 < 3 * reach) return MOVE;
        float[] c = corners();
        int nearest = NONE;
        double best = reach;
        for (int i = 0; i < 4; i++) {
            double dist = Math.hypot(x - c[2 * i], y - c[2 * i + 1]);
            if (dist <= best) { best = dist; nearest = SCALE + i; }
        }
        if (nearest != NONE) return nearest;
        return inside ? MOVE : NONE;
    }

    private float[] toLocal(float x, float y) {
        double c = Math.cos(-angle), s = Math.sin(-angle);
        double dx = x - centerX, dy = y - centerY;
        return new float[]{(float)(c * dx - s * dy), (float)(s * dx + c * dy)};
    }

    void grab(int handle) {
        if (isLine()) {
            startX = x0; startY = y0; startX1 = x1; startY1 = y1;
            return;
        }
        startX = centerX; startY = centerY; startHalfW = halfW; startHalfH = halfH; startAngle = angle;
        turning = handle == ROTATE;
        if (handle >= SCALE) {
            float[] c = corners();
            int opposite = (handle - SCALE + 2) % 4;
            anchorX = c[2 * opposite]; anchorY = c[2 * opposite + 1];
        }
    }

    void drag(int handle, float fromX, float fromY, float x, float y) {
        if (isLine()) {
            float dx = x - fromX, dy = y - fromY;
            if (handle == MOVE) {
                x0 = startX + Math.round(dx); y0 = startY + Math.round(dy);
                x1 = startX1 + Math.round(dx); y1 = startY1 + Math.round(dy);
            } else if (handle == END_A) {
                x0 = clamp(startX + dx, 0, pageWidth); y0 = clamp(startY + dy, 0, pageHeight);
            } else if (handle == END_B) {
                x1 = clamp(startX1 + dx, 0, pageWidth); y1 = clamp(startY1 + dy, 0, pageHeight);
            }
            return;
        }
        if (handle == MOVE) {
            centerX = startX + Math.round(x - fromX);
            centerY = startY + Math.round(y - fromY);
        } else if (handle == ROTATE) {
            double turned = startAngle + Math.atan2(y - startY, x - startX) - Math.atan2(fromY - startY, fromX - startX);
            double quarter = Math.PI / 2, nearest = Math.round(turned / quarter) * quarter;
            angle = Math.abs(turned - nearest) <= Math.toRadians(SNAP) ? nearest : turned;
            angle = Math.IEEEremainder(angle, 2 * Math.PI);
            if (Math.abs(angle) < 1e-9) angle = 0;
        } else if (handle >= SCALE) {
            int corner = handle - SCALE;
            // Local axis signs for each corner (0: TL, 1: TR, 2: BR, 3: BL) relative to opposite anchor.
            float sx = (corner == 1 || corner == 2) ? 1f : -1f;
            float sy = (corner == 2 || corner == 3) ? 1f : -1f;
            double c = Math.cos(angle), s = Math.sin(angle);
            double dx = x - anchorX, dy = y - anchorY;
            // Project pointer offset onto the shape's rotated local axes.
            double u = (dx * c + dy * s) * sx;
            double v = (-dx * s + dy * c) * sy;
            double maxDim = 2.0 * Math.max(pageWidth, pageHeight);
            double minDim = 4.0;
            if (lockProportion) {
                double aspect = defaultAspect();
                double h = Math.max(minDim, Math.min(maxDim, Math.max(v, u / aspect)));
                double w = Math.max(minDim, Math.min(maxDim, h * aspect));
                h = w / aspect;
                halfW = (float)(w / 2.0);
                halfH = (float)(h / 2.0);
            } else {
                halfW = (float)(Math.max(minDim, Math.min(maxDim, u)) / 2.0);
                halfH = (float)(Math.max(minDim, Math.min(maxDim, v)) / 2.0);
            }
            // Center lies halfW along sx*localX and halfH along sy*localY from the anchored opposite corner.
            double ox = sx * halfW, oy = sy * halfH;
            centerX = (float)(anchorX + c * ox - s * oy);
            centerY = (float)(anchorY + s * ox + c * oy);
        }
    }

    void release() { turning = false; }

    /** Rasters this shape's current pose into {@code spans}. */
    void raster(int[] spans, int width, int height) {
        if (isLine()) ShapeGeometry.rasterLine(settings, width, height, x0, y0, x1, y1, spans);
        else ShapeGeometry.rasterPose(settings, width, height, centerX, centerY, halfW, halfH, angle, spans);
    }

    /**
     * Conservative integer document bounding box {@code [left, top, right, bottom]}
     * covering the rotated shape, arrowheads/waves, and stroke width, clamped to the page.
     */
    int[] bounds(int extraPad) {
        int strokePad = Math.max(4, settings.outlineWidth + 4) + Math.max(0, extraPad);
        float minX, minY, maxX, maxY;
        if (isLine()) {
            float len = (float)Math.hypot(x1 - x0, y1 - y0);
            int featurePad = settings.shape == ToolSettings.Shape.LINE ? 0
                    : Math.max(24, (int)Math.ceil(Math.min(len * 0.25f, 64f)));
            int pad = strokePad + featurePad;
            minX = Math.min(x0, x1) - pad;
            minY = Math.min(y0, y1) - pad;
            maxX = Math.max(x0, x1) + pad;
            maxY = Math.max(y0, y1) + pad;
        } else {
            float[] c = corners();
            minX = Math.min(Math.min(c[0], c[2]), Math.min(c[4], c[6]));
            maxX = Math.max(Math.max(c[0], c[2]), Math.max(c[4], c[6]));
            minY = Math.min(Math.min(c[1], c[3]), Math.min(c[5], c[7]));
            maxY = Math.max(Math.max(c[1], c[3]), Math.max(c[5], c[7]));
            int featurePad = (settings.shape == ToolSettings.Shape.CURVY_ARROW
                    || settings.shape == ToolSettings.Shape.BIDIRECTIONAL_CURVY_ARROW
                    || settings.shape == ToolSettings.Shape.AXIS
                    || settings.shape == ToolSettings.Shape.THREE_DIMENSIONAL_COORDINATE)
                    ? Math.max(20, settings.outlineWidth * 3) : 0;
            int pad = strokePad + featurePad;
            minX -= pad; minY -= pad; maxX += pad; maxY += pad;
        }
        int left = Math.max(0, (int)Math.floor(minX));
        int top = Math.max(0, (int)Math.floor(minY));
        int right = Math.min(pageWidth, (int)Math.ceil(maxX));
        int bottom = Math.min(pageHeight, (int)Math.ceil(maxY));
        if (right <= left || bottom <= top) return new int[]{0, 0, 0, 0};
        return new int[]{left, top, right, bottom};
    }

    private static float clamp(float value, float low, float high) { return Math.max(low, Math.min(high, value)); }

    private static double pointToSegment(float px, float py, float ax, float ay, float bx, float by) {
        double dx = bx - ax, dy = by - ay, len2 = dx * dx + dy * dy;
        double t = len2 == 0 ? 0 : Math.max(0, Math.min(1, ((px - ax) * dx + (py - ay) * dy) / len2));
        return Math.hypot(px - (ax + t * dx), py - (ay + t * dy));
    }
}
