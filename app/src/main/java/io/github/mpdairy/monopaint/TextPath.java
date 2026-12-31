package io.github.mpdairy.monopaint;

/**
 * Arc-length parameterized polyline for following a freehand curve or wrapping text around
 * a closed lasso contour. Pure Java so geometry and start-point projection are unit-testable.
 */
final class TextPath {
    final float[] points;
    final int count;
    final boolean closed;
    final float[] cumLen;
    final float totalLength;
    final float minX, minY, maxX, maxY;

    private TextPath(float[] points, boolean closed) {
        this.points = points;
        this.count = points.length / 2;
        this.closed = closed;
        int segs = closed ? count : count - 1;
        cumLen = new float[segs + 1];
        float len = 0f;
        float lx = Float.MAX_VALUE, ly = Float.MAX_VALUE, rx = -Float.MAX_VALUE, ry = -Float.MAX_VALUE;
        for (int i = 0; i < count; i++) {
            float x = points[2 * i], y = points[2 * i + 1];
            if (x < lx) lx = x;
            if (y < ly) ly = y;
            if (x > rx) rx = x;
            if (y > ry) ry = y;
        }
        minX = lx; minY = ly; maxX = rx; maxY = ry;
        for (int i = 0; i < segs; i++) {
            int j = (i + 1) % count;
            float dx = points[2 * j] - points[2 * i];
            float dy = points[2 * j + 1] - points[2 * i + 1];
            len += (float) Math.hypot(dx, dy);
            cumLen[i + 1] = len;
        }
        totalLength = len;
    }

    /**
     * Builds a smoothed {@link TextPath} from raw captured page points.
     * For closed lasso loops, ensures clockwise screen-space winding (positive signed area in Y-down)
     * so outward normals always point away from the enclosed selection.
     */
    static TextPath fromRaw(float[] raw, boolean closed, boolean reverse) {
        if (raw == null || raw.length < (closed ? 6 : 4)) return null;
        int n = raw.length / 2;
        float[] pts = new float[n * 2];
        System.arraycopy(raw, 0, pts, 0, n * 2);

        // Deduplicate near-identical consecutive points.
        pts = dedupe(pts, closed, 2.0f);
        if (pts.length < (closed ? 6 : 4)) return null;

        // Ensure consistent winding for closed loops (clockwise in Y-down screen coords: signedArea > 0).
        if (closed && signedArea(pts) < 0) {
            pts = reversePoints(pts);
        }
        if (reverse) {
            pts = reversePoints(pts);
        }

        // Apply 2 passes of Chaikin corner-cutting for smooth glyph tangent transitions.
        for (int pass = 0; pass < 2; pass++) {
            if (pts.length / 2 > 400) break;
            pts = chaikin(pts, closed);
        }

        TextPath path = new TextPath(pts, closed);
        return path.totalLength < 4f ? null : path;
    }

    /**
     * Samples the path at arc-length {@code dist} (wrapped modulo {@link #totalLength} when closed),
     * offset along the outward/left normal by {@code offsetPx}.
     * Returns {@code {x, y, tangentAngleRadians, tx, ty, nx, ny}}.
     */
    float[] sample(float dist, float offsetPx) {
        if (totalLength <= 1e-4f) {
            return new float[]{points[0], points[1], 0f, 1f, 0f, 0f, -1f};
        }
        float d = dist;
        if (closed) {
            d = ((d % totalLength) + totalLength) % totalLength;
        } else {
            d = Math.max(0f, Math.min(totalLength, d));
        }

        // Binary search segment index.
        int lo = 0, hi = cumLen.length - 2;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (cumLen[mid + 1] < d) lo = mid + 1;
            else hi = mid;
        }
        int seg = lo;
        float segStart = cumLen[seg];
        float segLen = Math.max(1e-5f, cumLen[seg + 1] - segStart);
        float t = Math.max(0f, Math.min(1f, (d - segStart) / segLen));

        int i0 = seg % count;
        int i1 = (seg + 1) % count;
        float x0 = points[2 * i0], y0 = points[2 * i0 + 1];
        float x1 = points[2 * i1], y1 = points[2 * i1 + 1];
        float x = x0 + (x1 - x0) * t;
        float y = y0 + (y1 - y0) * t;

        // Smooth tangent by sampling slightly behind and ahead along the path.
        float eps = Math.min(6f, totalLength * 0.04f);
        float[] pBack = rawPointAt(d - eps);
        float[] pAhead = rawPointAt(d + eps);
        float tx = pAhead[0] - pBack[0];
        float ty = pAhead[1] - pBack[1];
        float tLen = (float) Math.hypot(tx, ty);
        if (tLen < 1e-4f) {
            tx = x1 - x0;
            ty = y1 - y0;
            tLen = (float) Math.hypot(tx, ty);
        }
        if (tLen < 1e-4f) { tx = 1f; ty = 0f; }
        else { tx /= tLen; ty /= tLen; }

        // In Y-down screen coordinates, for clockwise traversal around a region,
        // the outward normal (pointing "up" relative to reading direction) is (ty, -tx).
        float nx = ty;
        float ny = -tx;
        float ox = x + nx * offsetPx;
        float oy = y + ny * offsetPx;
        float angle = (float) Math.atan2(ty, tx);
        return new float[]{ox, oy, angle, tx, ty, nx, ny};
    }

    private float[] rawPointAt(float dist) {
        float d = closed ? ((dist % totalLength) + totalLength) % totalLength
                : Math.max(0f, Math.min(totalLength, dist));
        int lo = 0, hi = cumLen.length - 2;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (cumLen[mid + 1] < d) lo = mid + 1;
            else hi = mid;
        }
        int seg = lo;
        float segStart = cumLen[seg];
        float segLen = Math.max(1e-5f, cumLen[seg + 1] - segStart);
        float t = Math.max(0f, Math.min(1f, (d - segStart) / segLen));
        int i0 = seg % count, i1 = (seg + 1) % count;
        return new float[]{
                points[2 * i0] + (points[2 * i1] - points[2 * i0]) * t,
                points[2 * i0 + 1] + (points[2 * i1 + 1] - points[2 * i0 + 1]) * t
        };
    }

    /**
     * Projects page point {@code (px, py)} onto the nearest point on the path and returns its
     * normalized arc-length fraction in {@code [0, 1)}. Used for dragging the text's start point
     * around a lasso contour or along a freehand curve.
     */
    float nearestFraction(float px, float py) {
        if (totalLength <= 1e-4f) return 0f;
        int segs = closed ? count : count - 1;
        float bestDistSq = Float.MAX_VALUE;
        float bestArc = 0f;
        for (int i = 0; i < segs; i++) {
            int j = (i + 1) % count;
            float ax = points[2 * i], ay = points[2 * i + 1];
            float bx = points[2 * j], by = points[2 * j + 1];
            float dx = bx - ax, dy = by - ay;
            float lenSq = dx * dx + dy * dy;
            float t = lenSq < 1e-6f ? 0f : Math.max(0f, Math.min(1f, ((px - ax) * dx + (py - ay) * dy) / lenSq));
            float cx = ax + t * dx, cy = ay + t * dy;
            float dSq = (px - cx) * (px - cx) + (py - cy) * (py - cy);
            if (dSq < bestDistSq) {
                bestDistSq = dSq;
                bestArc = cumLen[i] + t * (cumLen[i + 1] - cumLen[i]);
            }
        }
        float frac = bestArc / totalLength;
        return closed ? ((frac % 1f) + 1f) % 1f : Math.max(0f, Math.min(1f, frac));
    }

    /** Returns the minimum distance from {@code (px, py)} to this path. */
    float distanceTo(float px, float py) {
        int segs = closed ? count : count - 1;
        float bestDistSq = Float.MAX_VALUE;
        for (int i = 0; i < segs; i++) {
            int j = (i + 1) % count;
            float ax = points[2 * i], ay = points[2 * i + 1];
            float bx = points[2 * j], by = points[2 * j + 1];
            float dx = bx - ax, dy = by - ay;
            float lenSq = dx * dx + dy * dy;
            float t = lenSq < 1e-6f ? 0f : Math.max(0f, Math.min(1f, ((px - ax) * dx + (py - ay) * dy) / lenSq));
            float cx = ax + t * dx, cy = ay + t * dy;
            float dSq = (px - cx) * (px - cx) + (py - cy) * (py - cy);
            if (dSq < bestDistSq) bestDistSq = dSq;
        }
        return (float) Math.sqrt(bestDistSq);
    }

    private static float signedArea(float[] pts) {
        int n = pts.length / 2;
        double sum = 0;
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            sum += (double) pts[2 * i] * pts[2 * j + 1] - (double) pts[2 * j] * pts[2 * i + 1];
        }
        return (float) (sum * 0.5);
    }

    private static float[] reversePoints(float[] pts) {
        int n = pts.length / 2;
        float[] out = new float[pts.length];
        for (int i = 0; i < n; i++) {
            int src = n - 1 - i;
            out[2 * i] = pts[2 * src];
            out[2 * i + 1] = pts[2 * src + 1];
        }
        return out;
    }

    private static float[] dedupe(float[] pts, boolean closed, float minStep) {
        int n = pts.length / 2;
        float[] out = new float[pts.length];
        int k = 0;
        for (int i = 0; i < n; i++) {
            float x = pts[2 * i], y = pts[2 * i + 1];
            if (k == 0 || Math.hypot(x - out[2 * k - 2], y - out[2 * k - 1]) >= minStep) {
                out[2 * k] = x;
                out[2 * k + 1] = y;
                k++;
            }
        }
        if (closed && k > 2 && Math.hypot(out[0] - out[2 * k - 2], out[1] - out[2 * k - 1]) < minStep) {
            k--;
        }
        float[] trimmed = new float[k * 2];
        System.arraycopy(out, 0, trimmed, 0, k * 2);
        return trimmed;
    }

    private static float[] chaikin(float[] pts, boolean closed) {
        int n = pts.length / 2;
        if (n < 3) return pts;
        if (closed) {
            float[] out = new float[n * 4];
            for (int i = 0; i < n; i++) {
                int j = (i + 1) % n;
                float x0 = pts[2 * i], y0 = pts[2 * i + 1];
                float x1 = pts[2 * j], y1 = pts[2 * j + 1];
                out[4 * i] = 0.75f * x0 + 0.25f * x1;
                out[4 * i + 1] = 0.75f * y0 + 0.25f * y1;
                out[4 * i + 2] = 0.25f * x0 + 0.75f * x1;
                out[4 * i + 3] = 0.25f * y0 + 0.75f * y1;
            }
            return out;
        } else {
            float[] out = new float[(2 * (n - 1) + 2) * 2];
            int k = 0;
            out[k++] = pts[0]; out[k++] = pts[1];
            for (int i = 0; i < n - 1; i++) {
                float x0 = pts[2 * i], y0 = pts[2 * i + 1];
                float x1 = pts[2 * i + 2], y1 = pts[2 * i + 3];
                out[k++] = 0.75f * x0 + 0.25f * x1;
                out[k++] = 0.75f * y0 + 0.25f * y1;
                out[k++] = 0.25f * x0 + 0.75f * x1;
                out[k++] = 0.25f * y0 + 0.75f * y1;
            }
            out[k++] = pts[2 * n - 2]; out[k++] = pts[2 * n - 1];
            return out;
        }
    }
}
