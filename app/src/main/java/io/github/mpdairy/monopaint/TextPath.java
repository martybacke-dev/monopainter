package io.github.mpdairy.monopaint;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Arc-length parameterized polyline for following a freehand curve or wrapping text around
 * a lasso-shrunk object contour. Preserves sharp 90°+ corners while smoothing gentle organic
 * curves, and builds exact corner-aware outward/inward offset paths so text wraps cleanly
 * around both smooth and sharp-cornered objects.
 */
final class TextPath {
    /** Turn angle (radians) at or above which a vertex is treated as a crisp sharp corner (~32°). */
    private static final double SHARP_CORNER_RAD = Math.toRadians(32.0);

    final float[] points;
    final int count;
    final boolean closed;
    final float[] cumLen;
    final float totalLength;
    final float minX, minY, maxX, maxY;
    /** Per-vertex flag: true when the turn at vertex i is a sharp corner. */
    private final boolean[] sharpVertex;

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
        sharpVertex = computeSharpVertices(points, closed);
    }

    /**
     * Shrinks a user-drawn closed lasso loop to hug the non-transparent artwork inside it,
     * using the same scanline mask and {@link SelectionContour} tracing as the regular Lasso.
     * Checks the active layer first, then all visible layers if the active layer is empty inside
     * the loop. Falls back to {@code rawLoop} if no artwork exists inside the loop.
     */
    static float[] shrinkLassoToObject(ToneDocument document, float[] rawLoop) {
        if (document == null || rawLoop == null || rawLoop.length < 6) return rawLoop;
        int count = rawLoop.length / 2;
        float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
        for (int i = 0; i < count; i++) {
            float x = rawLoop[2 * i], y = rawLoop[2 * i + 1];
            if (x < minX) minX = x;
            if (y < minY) minY = y;
            if (x > maxX) maxX = x;
            if (y > maxY) maxY = y;
        }
        int left = Math.max(0, (int) Math.floor(minX));
        int top = Math.max(0, (int) Math.floor(minY));
        int right = Math.min(document.width, (int) Math.ceil(maxX));
        int bottom = Math.min(document.height, (int) Math.ceil(maxY));
        if (left >= right || top >= bottom) return rawLoop;

        int w = right - left, h = bottom - top;
        byte[] tones = new byte[w * h];
        byte[] alpha = new byte[w * h];
        document.copyLayer(left, top, w, h, tones, alpha);

        // Try active layer first; if empty inside loop, check all visible layers combined.
        int[] crop = maskInsideLoop(alpha, w, h, left, top, rawLoop, count);
        if (crop == null) {
            Arrays.fill(alpha, (byte) 0);
            ToneDocument.Snapshot snap = document.layerSnapshot();
            for (ToneDocument.Layer layer : snap.layers) {
                if (!layer.visible || layer.opacity <= 0) continue;
                for (int row = 0; row < h; row++) {
                    int srcRow = (top + row) * document.width + left;
                    int dstRow = row * w;
                    for (int col = 0; col < w; col++) {
                        if (layer.alpha[srcRow + col] != 0) alpha[dstRow + col] = (byte) 255;
                    }
                }
            }
            crop = maskInsideLoop(alpha, w, h, left, top, rawLoop, count);
        }
        if (crop == null) return rawLoop;

        int l = crop[0], t = crop[1], r = crop[2], b = crop[3];
        int cw = r - l, ch = b - t;
        byte[] trimmed = new byte[cw * ch];
        for (int row = 0; row < ch; row++) {
            System.arraycopy(alpha, (t + row) * w + l, trimmed, row * cw, cw);
        }

        float[][] loops = SelectionContour.trace(trimmed, cw, ch);
        if (loops.length == 0 || loops[0].length < 6) return rawLoop;

        // Translate the largest outer contour back into page coordinates.
        float[] outer = loops[0];
        float[] pageContour = new float[outer.length];
        float ox = left + l, oy = top + t;
        for (int i = 0; i < outer.length; i += 2) {
            pageContour[i] = outer[i] + ox;
            pageContour[i + 1] = outer[i + 1] + oy;
        }
        return pageContour;
    }

    /** Zeroes pixels outside the loop and returns tight non-zero bounds {l, t, r, b}, or null if empty. */
    private static int[] maskInsideLoop(byte[] alpha, int w, int h, int left, int top,
                                        float[] loop, int count) {
        float[] crossings = new float[count];
        int l = w, t = h, r = 0, b = 0;
        for (int row = 0; row < h; row++) {
            float y = top + row + 0.5f;
            int found = 0;
            for (int i = 0, j = count - 1; i < count; j = i++) {
                float y0 = loop[2 * j + 1], y1 = loop[2 * i + 1];
                if ((y0 <= y) == (y1 <= y)) continue;
                float x0 = loop[2 * j], x1 = loop[2 * i];
                crossings[found++] = x0 + (y - y0) / (y1 - y0) * (x1 - x0);
            }
            Arrays.sort(crossings, 0, found);
            int pair = 0;
            int rowOff = row * w;
            for (int col = 0; col < w; col++) {
                float x = left + col + 0.5f;
                while (pair < found && crossings[pair] <= x) pair++;
                int idx = rowOff + col;
                if ((pair & 1) == 0) {
                    alpha[idx] = 0;
                } else if (alpha[idx] != 0) {
                    if (col < l) l = col;
                    if (col + 1 > r) r = col + 1;
                    if (row < t) t = row;
                    if (row + 1 > b) b = row + 1;
                }
            }
        }
        return l < r ? new int[]{l, t, r, b} : null;
    }

    /**
     * Builds a {@link TextPath} from page points. For closed loops, normalizes winding to
     * clockwise in Y-down screen coordinates so outward normals always point away from the
     * enclosed object. Smooths gentle curves while preserving sharp 90°+ corners.
     */
    static TextPath fromRaw(float[] raw, boolean closed, boolean reverse) {
        if (raw == null || raw.length < (closed ? 6 : 4)) return null;
        int n = raw.length / 2;
        float[] pts = new float[n * 2];
        System.arraycopy(raw, 0, pts, 0, n * 2);

        pts = dedupe(pts, closed, 2.0f);
        if (pts.length < (closed ? 6 : 4)) return null;

        if (closed && signedArea(pts) < 0) {
            pts = reversePoints(pts);
        }
        if (reverse) {
            pts = reversePoints(pts);
        }

        // Corner-preserving smoothing: smooth gentle organic curves, pin sharp corners (>= 32°).
        for (int pass = 0; pass < 2; pass++) {
            if (pts.length / 2 > 400) break;
            pts = smoothPreservingCorners(pts, closed);
        }

        TextPath path = new TextPath(pts, closed);
        return path.totalLength < 4f ? null : path;
    }

    /**
     * Builds an exact offset path at distance {@code offsetPx} along the outward normal.
     * Convex sharp corners (such as 90°+ box corners or star tips) receive a clean circular
     * fillet arc of radius {@code |offsetPx|} so text turns smoothly around sharp corners
     * without overlapping glyphs; concave corners miter cleanly without self-intersecting.
     */
    TextPath offset(float offsetPx) {
        if (Math.abs(offsetPx) < 0.5f || count < 2) return this;
        int segs = closed ? count : count - 1;
        float[] tx = new float[segs], ty = new float[segs];
        float[] nx = new float[segs], ny = new float[segs];
        for (int i = 0; i < segs; i++) {
            int j = (i + 1) % count;
            float dx = points[2 * j] - points[2 * i];
            float dy = points[2 * j + 1] - points[2 * i + 1];
            float len = (float) Math.hypot(dx, dy);
            if (len < 1e-4f) { tx[i] = 1f; ty[i] = 0f; }
            else { tx[i] = dx / len; ty[i] = dy / len; }
            nx[i] = ty[i];
            ny[i] = -tx[i];
        }

        List<Float> out = new ArrayList<>(count * 4);
        if (!closed) {
            out.add(points[0] + nx[0] * offsetPx);
            out.add(points[1] + ny[0] * offsetPx);
        }

        int startV = closed ? 0 : 1;
        int endV = closed ? count : count - 1;
        for (int v = startV; v < endV; v++) {
            int prevSeg = (v - 1 + segs) % segs;
            int nextSeg = v % segs;
            float vx = points[2 * v], vy = points[2 * v + 1];
            float p1x = vx + nx[prevSeg] * offsetPx, p1y = vy + ny[prevSeg] * offsetPx;
            float p2x = vx + nx[nextSeg] * offsetPx, p2y = vy + ny[nextSeg] * offsetPx;

            float cross = tx[prevSeg] * ty[nextSeg] - ty[prevSeg] * tx[nextSeg];
            float dot = tx[prevSeg] * tx[nextSeg] + ty[prevSeg] * ty[nextSeg];
            double turn = Math.acos(Math.max(-1.0, Math.min(1.0, dot)));

            if (turn < 0.04) {
                // Nearly collinear: single offset vertex.
                out.add(p2x); out.add(p2y);
            } else if (cross * offsetPx > 0f) {
                // Convex corner relative to offset direction: insert circular arc around vertex V.
                double a0 = Math.atan2(ny[prevSeg] * Math.signum(offsetPx), nx[prevSeg] * Math.signum(offsetPx));
                double a1 = Math.atan2(ny[nextSeg] * Math.signum(offsetPx), nx[nextSeg] * Math.signum(offsetPx));
                double sweep = a1 - a0;
                if (cross > 0f) {
                    while (sweep < 0) sweep += 2.0 * Math.PI;
                    while (sweep > Math.PI * 1.99) sweep -= 2.0 * Math.PI;
                } else {
                    while (sweep > 0) sweep -= 2.0 * Math.PI;
                    while (sweep < -Math.PI * 1.99) sweep += 2.0 * Math.PI;
                }
                int arcSteps = Math.max(2, (int) Math.ceil(Math.abs(sweep) / Math.toRadians(12.0)));
                float r = Math.abs(offsetPx);
                for (int k = 0; k <= arcSteps; k++) {
                    double a = a0 + sweep * ((double) k / arcSteps);
                    out.add(vx + (float) Math.cos(a) * r);
                    out.add(vy + (float) Math.sin(a) * r);
                }
            } else {
                // Concave corner: miter intersection of the two offset lines (clamped to avoid spikes).
                float denom = tx[prevSeg] * ty[nextSeg] - ty[prevSeg] * tx[nextSeg];
                if (Math.abs(denom) > 1e-4f) {
                    float dx = p2x - p1x, dy = p2y - p1y;
                    float u = (dx * ty[nextSeg] - dy * tx[nextSeg]) / denom;
                    float mx = p1x + tx[prevSeg] * u;
                    float my = p1y + ty[prevSeg] * u;
                    if (Math.hypot(mx - vx, my - vy) <= Math.abs(offsetPx) * 2.5f) {
                        out.add(mx); out.add(my);
                    } else {
                        out.add((p1x + p2x) * 0.5f); out.add((p1y + p2y) * 0.5f);
                    }
                } else {
                    out.add((p1x + p2x) * 0.5f); out.add((p1y + p2y) * 0.5f);
                }
            }
        }

        if (!closed) {
            int last = segs - 1;
            out.add(points[2 * (count - 1)] + nx[last] * offsetPx);
            out.add(points[2 * (count - 1) + 1] + ny[last] * offsetPx);
        }

        float[] arr = new float[out.size()];
        for (int i = 0; i < arr.length; i++) arr[i] = out.get(i);
        arr = dedupe(arr, closed, 1.5f);
        if (arr.length < (closed ? 6 : 4)) return this;
        TextPath shifted = new TextPath(arr, closed);
        return shifted.totalLength < 4f ? this : shifted;
    }

    /**
     * Samples the path at arc-length {@code dist} (wrapped modulo {@link #totalLength} when closed),
     * offset along the outward normal by {@code offsetPx}.
     * Returns {@code {x, y, tangentAngleRadians, tx, ty, nx, ny}}.
     */
    float[] sample(float dist, float offsetPx) {
        if (Math.abs(offsetPx) >= 0.5f) {
            TextPath shifted = offset(offsetPx);
            // Map proportional arc distance onto the offset path so start fraction stays aligned.
            float mapped = totalLength > 1e-4f ? (dist / totalLength) * shifted.totalLength : dist;
            return shifted.sampleOnPath(mapped);
        }
        return sampleOnPath(dist);
    }

    /** Samples directly on this path (offsetPx = 0), using crisp segment tangents near sharp corners. */
    float[] sampleOnPath(float dist) {
        if (totalLength <= 1e-4f) {
            return new float[]{points[0], points[1], 0f, 1f, 0f, 0f, -1f};
        }
        float d = closed ? ((dist % totalLength) + totalLength) % totalLength
                : Math.max(0f, Math.min(totalLength, dist));

        int seg = findSegment(d);
        float segStart = cumLen[seg];
        float segLen = Math.max(1e-5f, cumLen[seg + 1] - segStart);
        float t = Math.max(0f, Math.min(1f, (d - segStart) / segLen));

        int i0 = seg % count;
        int i1 = (seg + 1) % count;
        float x0 = points[2 * i0], y0 = points[2 * i0 + 1];
        float x1 = points[2 * i1], y1 = points[2 * i1 + 1];
        float x = x0 + (x1 - x0) * t;
        float y = y0 + (y1 - y0) * t;

        // If either endpoint of this segment is a sharp corner, keep the crisp segment tangent
        // so letters align cleanly with straight edges right up to a 90°+ corner.
        float tx, ty;
        boolean nearSharp = (sharpVertex[i0] && (d - segStart) < 12f)
                || (sharpVertex[i1] && (cumLen[seg + 1] - d) < 12f);
        if (nearSharp) {
            tx = x1 - x0;
            ty = y1 - y0;
        } else {
            float eps = Math.min(5f, segLen * 0.4f);
            float[] pBack = rawPointAt(d - eps);
            float[] pAhead = rawPointAt(d + eps);
            tx = pAhead[0] - pBack[0];
            ty = pAhead[1] - pBack[1];
        }
        float tLen = (float) Math.hypot(tx, ty);
        if (tLen < 1e-4f) { tx = 1f; ty = 0f; }
        else { tx /= tLen; ty /= tLen; }

        float nx = ty;
        float ny = -tx;
        float angle = (float) Math.atan2(ty, tx);
        return new float[]{x, y, angle, tx, ty, nx, ny};
    }

    private int findSegment(float d) {
        int lo = 0, hi = cumLen.length - 2;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (cumLen[mid + 1] < d) lo = mid + 1;
            else hi = mid;
        }
        return lo;
    }

    private float[] rawPointAt(float dist) {
        float d = closed ? ((dist % totalLength) + totalLength) % totalLength
                : Math.max(0f, Math.min(totalLength, dist));
        int seg = findSegment(d);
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
     * normalized arc-length fraction in {@code [0, 1)}.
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

    /**
     * Computes the minimum outward clearance (in page pixels) required so that neither the
     * rendered glyphs (given their measured bottom extent {@code glyphBottomPagePx} below the
     * baseline), nor any outline, drop shadow, or 3D effect covers or extends below this path.
     *
     * <p>For effects with a fixed page-space direction (drop shadow, extrusions, long shadow,
     * bevel, echo), the outward normals along the actually occupied span of this path are
     * evaluated so effects pointing away from the path add no unnecessary gap while effects
     * pointing toward the path (or wrapping around a closed lasso) are pushed fully clear.</p>
     */
    float computeBottomClearance(TextSettings s, float[] charWidthsPagePx,
                                 float glyphBottomPagePx, float fontSizePagePx) {
        float glyphBottom = Math.max(0f, glyphBottomPagePx);
        float strokeW = Math.max(0f, s.outlineWidth);
        float faceBottom = glyphBottom + strokeW;
        if (s.effect3D == TextSettings.Effect3D.NONE) return faceBottom;

        double rad = Math.toRadians(s.effectAngle);
        float dirX = (float) Math.cos(rad);
        float dirY = (float) Math.sin(rad);

        // Evaluate inward normal projection -(dir . outwardNormal) along the occupied span.
        float maxInward = Float.NEGATIVE_INFINITY;
        float maxAbsDot = 0f;
        boolean sampledAny = false;
        if (charWidthsPagePx != null && charWidthsPagePx.length > 0) {
            float cursor = s.pathStartFraction * totalLength;
            for (int i = 0; i < charWidthsPagePx.length; i++) {
                float chW = charWidthsPagePx[i];
                float dist = cursor + chW * 0.5f;
                if (!closed && dist > totalLength) break;
                float[] sample = sampleOnPath(dist);
                float nx = sample[5], ny = sample[6];
                float inward = -(dirX * nx + dirY * ny);
                if (inward > maxInward) maxInward = inward;
                float absDot = Math.abs(inward);
                if (absDot > maxAbsDot) maxAbsDot = absDot;
                sampledAny = true;
                cursor += chW;
            }
        }
        if (!sampledAny) {
            float[] sample = sampleOnPath(s.pathStartFraction * totalLength);
            float inward = -(dirX * sample[5] + dirY * sample[6]);
            maxInward = inward;
            maxAbsDot = Math.abs(inward);
        }

        float depth = Math.max(0f, s.effectDepth);
        float effectBottom = faceBottom;
        switch (s.effect3D) {
            case DROP_SHADOW:
                if (depth > 0f) {
                    float blurPad = s.effectSoftness > 0 ? Math.max(1f, s.effectSoftness) * 1.5f + 1f : 0f;
                    effectBottom = glyphBottom + maxInward * depth + blurPad;
                }
                break;
            case EXTRUDE_SOLID:
            case EXTRUDE_SHADED:
            case EXTRUDE_STEPPED:
            case LONG_SHADOW:
                if (depth > 0f) {
                    float totalDepth = (s.effect3D == TextSettings.Effect3D.LONG_SHADOW) ? depth * 2.2f : depth;
                    float extrudePush = Math.max(0f, maxInward) * totalDepth;
                    effectBottom = glyphBottom + 0.5f * strokeW + extrudePush;
                }
                break;
            case BEVEL_EMBOSS: {
                float bDist = Math.max(1.5f, Math.min(12f, depth * 0.25f));
                effectBottom = glyphBottom + maxAbsDot * bDist;
                break;
            }
            case DOUBLE_ECHO:
                if (depth > 0f) {
                    float echoHalf = 0.5f * Math.max(2f, strokeW > 0f ? strokeW : fontSizePagePx * 0.045f);
                    effectBottom = glyphBottom + echoHalf + maxInward * depth;
                }
                break;
            default:
                break;
        }
        return Math.max(faceBottom, effectBottom);
    }

    private static boolean[] computeSharpVertices(float[] pts, boolean closed) {
        int n = pts.length / 2;
        boolean[] sharp = new boolean[n];
        for (int i = 0; i < n; i++) {
            if (!closed && (i == 0 || i == n - 1)) {
                sharp[i] = true;
                continue;
            }
            int prev = (i - 1 + n) % n;
            int next = (i + 1) % n;
            float ax = pts[2 * i] - pts[2 * prev], ay = pts[2 * i + 1] - pts[2 * prev + 1];
            float bx = pts[2 * next] - pts[2 * i], by = pts[2 * next + 1] - pts[2 * i + 1];
            double la = Math.hypot(ax, ay), lb = Math.hypot(bx, by);
            if (la < 1e-4 || lb < 1e-4) continue;
            double cos = Math.max(-1.0, Math.min(1.0, (ax * bx + ay * by) / (la * lb)));
            sharp[i] = Math.acos(cos) >= SHARP_CORNER_RAD;
        }
        return sharp;
    }

    /**
     * Smooths gentle curve segments with Chaikin subdivision while keeping sharp corners
     * (turn angle >= 32°, such as 90° box corners or star points) pinned in place.
     */
    private static float[] smoothPreservingCorners(float[] pts, boolean closed) {
        int n = pts.length / 2;
        if (n < 3) return pts;
        boolean[] sharp = computeSharpVertices(pts, closed);
        List<Float> out = new ArrayList<>(n * 4);
        int segs = closed ? n : n - 1;
        if (!closed) {
            out.add(pts[0]); out.add(pts[1]);
        }
        for (int i = 0; i < segs; i++) {
            int j = (i + 1) % n;
            float x0 = pts[2 * i], y0 = pts[2 * i + 1];
            float x1 = pts[2 * j], y1 = pts[2 * j + 1];
            if (sharp[i] && sharp[j]) {
                // Crisp straight edge between two sharp corners: preserve exact corner.
                if (closed || i > 0) { out.add(x0); out.add(y0); }
            } else if (sharp[i]) {
                if (closed || i > 0) { out.add(x0); out.add(y0); }
                out.add(0.25f * x0 + 0.75f * x1);
                out.add(0.25f * y0 + 0.75f * y1);
            } else if (sharp[j]) {
                out.add(0.75f * x0 + 0.25f * x1);
                out.add(0.75f * y0 + 0.25f * y1);
            } else {
                out.add(0.75f * x0 + 0.25f * x1);
                out.add(0.75f * y0 + 0.25f * y1);
                out.add(0.25f * x0 + 0.75f * x1);
                out.add(0.25f * y0 + 0.75f * y1);
            }
        }
        if (!closed) {
            out.add(pts[2 * (n - 1)]); out.add(pts[2 * (n - 1) + 1]);
        }
        float[] res = new float[out.size()];
        for (int i = 0; i < res.length; i++) res[i] = out.get(i);
        return dedupe(res, closed, 1.5f);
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
}
