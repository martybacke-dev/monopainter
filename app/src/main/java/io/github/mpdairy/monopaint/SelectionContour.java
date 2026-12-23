package io.github.mpdairy.monopaint;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * Extracts closed vector contours hugging the non-transparent pixels of a selection mask.
 * Pure Java (no Android imports) so host unit checks compile and run it directly.
 */
final class SelectionContour {
    private static final int MAX_GRID = 180;
    private static final int MAX_LOOPS = 24;
    // Direction indices: 0=East, 1=South, 2=West, 3=North.
    private static final int[] DX = {1, 0, -1, 0};
    private static final int[] DY = {0, 1, 0, -1};
    private static final int EAST = 1, SOUTH = 2, WEST = 4, NORTH = 8;

    private SelectionContour() {}

    /**
     * Traces closed boundary loops around non-zero pixels in {@code alpha} (row-major,
     * {@code width * height}). Each returned array contains flat {@code x, y} pairs in piece
     * pixel coordinates {@code [0..width] × [0..height]}.
     */
    static float[][] trace(byte[] alpha, int width, int height) {
        if (width <= 0 || height <= 0 || alpha == null || alpha.length < width * height) {
            return new float[0][];
        }
        int cell = Math.max(1, (Math.max(width, height) + MAX_GRID - 1) / MAX_GRID);
        int gw = (width + cell - 1) / cell;
        int gh = (height + cell - 1) / cell;

        boolean[] filled = new boolean[gw * gh];
        boolean anyFilled = false;
        for (int y = 0; y < height; y++) {
            int gy = y / cell;
            int rowOff = y * width;
            int gridRow = gy * gw;
            for (int x = 0; x < width; x++) {
                if (alpha[rowOff + x] != 0) {
                    filled[gridRow + (x / cell)] = true;
                    anyFilled = true;
                }
            }
        }
        if (!anyFilled) {
            return new float[][]{rect(width, height)};
        }

        // Build directed boundary edges keeping filled cells on the right (clockwise around islands).
        int vw = gw + 1;
        byte[] out = new byte[vw * (gh + 1)];
        for (int cy = 0; cy < gh; cy++) {
            for (int cx = 0; cx < gw; cx++) {
                if (!filled[cy * gw + cx]) continue;
                if (cy == 0 || !filled[(cy - 1) * gw + cx]) out[cy * vw + cx] |= EAST;
                if (cx == gw - 1 || !filled[cy * gw + cx + 1]) out[cy * vw + cx + 1] |= SOUTH;
                if (cy == gh - 1 || !filled[(cy + 1) * gw + cx]) out[(cy + 1) * vw + cx + 1] |= WEST;
                if (cx == 0 || !filled[cy * gw + cx - 1]) out[(cy + 1) * vw + cx] |= NORTH;
            }
        }

        float epsilon = Math.max(1.25f, cell * 0.75f);
        float minPerimeter = Math.max(16f, cell * 6f);
        List<Loop> loops = new ArrayList<>();

        int vh = gh + 1;
        for (int sy = 0; sy < vh; sy++) {
            for (int sx = 0; sx < vw; sx++) {
                while (out[sy * vw + sx] != 0) {
                    int startMask = out[sy * vw + sx] & 0xFF;
                    int dir = Integer.numberOfTrailingZeros(startMask);
                    List<Integer> gx = new ArrayList<>();
                    List<Integer> gy = new ArrayList<>();
                    List<Integer> dirs = new ArrayList<>();

                    int x = sx, y = sy;
                    int d = dir;
                    while (true) {
                        out[y * vw + x] &= ~(1 << d);
                        gx.add(x);
                        gy.add(y);
                        dirs.add(d);
                        x += DX[d];
                        y += DY[d];
                        if (x == sx && y == sy) break;
                        int avail = out[y * vw + x] & 0xFF;
                        if (avail == 0) break;
                        // Prefer rightmost turn, then straight, left, back so loops never cross.
                        int next = -1;
                        int[] order = {(d + 1) & 3, d, (d + 3) & 3, (d + 2) & 3};
                        for (int candidate : order) {
                            if ((avail & (1 << candidate)) != 0) { next = candidate; break; }
                        }
                        if (next < 0) break;
                        d = next;
                    }

                    int rawCount = gx.size();
                    if (rawCount < 4) continue;

                    // Keep only corners where direction changes (merges collinear runs including wrap-around).
                    int[] cxArr = new int[rawCount];
                    int[] cyArr = new int[rawCount];
                    int cornerCount = 0;
                    for (int i = 0; i < rawCount; i++) {
                        int prevDir = dirs.get((i + rawCount - 1) % rawCount);
                        int curDir = dirs.get(i);
                        if (prevDir != curDir) {
                            cxArr[cornerCount] = gx.get(i);
                            cyArr[cornerCount] = gy.get(i);
                            cornerCount++;
                        }
                    }
                    if (cornerCount < 3) continue;

                    float[] pts = new float[cornerCount * 2];
                    for (int i = 0; i < cornerCount; i++) {
                        pts[2 * i] = Math.min(width, cxArr[i] * cell);
                        pts[2 * i + 1] = Math.min(height, cyArr[i] * cell);
                    }
                    if (cornerCount > 4) {
                        pts = simplifyClosed(pts, epsilon);
                    }
                    if (pts.length / 2 < 3) continue;
                    loops.add(new Loop(pts, perimeter(pts)));
                }
            }
        }

        if (loops.isEmpty()) {
            return new float[][]{rect(width, height)};
        }

        Collections.sort(loops, new Comparator<Loop>() {
            @Override public int compare(Loop a, Loop b) {
                return Float.compare(b.perimeter, a.perimeter);
            }
        });

        List<float[]> kept = new ArrayList<>();
        for (int i = 0; i < loops.size() && kept.size() < MAX_LOOPS; i++) {
            Loop loop = loops.get(i);
            if (i == 0 || loop.perimeter >= minPerimeter) {
                kept.add(loop.points);
            }
        }
        return kept.toArray(new float[0][]);
    }

    private static float[] rect(int width, int height) {
        return new float[]{0, 0, width, 0, width, height, 0, height};
    }

    private static float perimeter(float[] pts) {
        int n = pts.length / 2;
        float total = 0f;
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            total += (float)Math.hypot(pts[2 * j] - pts[2 * i], pts[2 * j + 1] - pts[2 * i + 1]);
        }
        return total;
    }

    private static float[] simplifyClosed(float[] pts, float epsilon) {
        int n = pts.length / 2;
        if (n <= 4) return pts;

        int far = 1;
        float maxDistSq = -1f;
        float x0 = pts[0], y0 = pts[1];
        for (int i = 1; i < n; i++) {
            float dx = pts[2 * i] - x0, dy = pts[2 * i + 1] - y0;
            float d2 = dx * dx + dy * dy;
            if (d2 > maxDistSq) { maxDistSq = d2; far = i; }
        }

        boolean[] keep = new boolean[n];
        keep[0] = true;
        keep[far] = true;
        douglasPeucker(pts, 0, far, n, epsilon * epsilon, keep);
        douglasPeucker(pts, far, n, n, epsilon * epsilon, keep);

        int count = 0;
        for (boolean k : keep) if (k) count++;
        if (count < 3) return pts;

        float[] out = new float[count * 2];
        int at = 0;
        for (int i = 0; i < n; i++) {
            if (!keep[i]) continue;
            out[2 * at] = pts[2 * i];
            out[2 * at + 1] = pts[2 * i + 1];
            at++;
        }
        return out;
    }

    private static void douglasPeucker(float[] pts, int start, int end, int n, float epsSq, boolean[] keep) {
        if (end - start <= 1) return;
        float ax = pts[2 * (start % n)], ay = pts[2 * (start % n) + 1];
        float bx = pts[2 * (end % n)], by = pts[2 * (end % n) + 1];
        float abx = bx - ax, aby = by - ay;
        float abLenSq = abx * abx + aby * aby;

        int bestIdx = -1;
        float bestDistSq = epsSq;
        for (int i = start + 1; i < end; i++) {
            int idx = i % n;
            float px = pts[2 * idx], py = pts[2 * idx + 1];
            float d2;
            if (abLenSq <= 1e-6f) {
                float dx = px - ax, dy = py - ay;
                d2 = dx * dx + dy * dy;
            } else {
                float t = ((px - ax) * abx + (py - ay) * aby) / abLenSq;
                if (t < 0f) t = 0f;
                else if (t > 1f) t = 1f;
                float projX = ax + t * abx, projY = ay + t * aby;
                float dx = px - projX, dy = py - projY;
                d2 = dx * dx + dy * dy;
            }
            if (d2 > bestDistSq) { bestDistSq = d2; bestIdx = i; }
        }
        if (bestIdx >= 0) {
            keep[bestIdx % n] = true;
            douglasPeucker(pts, start, bestIdx, n, epsSq, keep);
            douglasPeucker(pts, bestIdx, end, n, epsSq, keep);
        }
    }

    private static final class Loop {
        final float[] points;
        final float perimeter;
        Loop(float[] points, float perimeter) { this.points = points; this.perimeter = perimeter; }
    }
}
