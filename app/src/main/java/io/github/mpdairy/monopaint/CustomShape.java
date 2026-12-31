package io.github.mpdairy.monopaint;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * A user-created custom shape stored in the Shapes panel's Custom tab.
 * Supports two representations:
 * <ul>
 *   <li>{@link Kind#VECTOR}: normalized {@code [0..1] x [0..1]} closed contours (outer + holes,
 *       rendered with EVEN_ODD fill) that scale infinitely and work with outline, filled, line
 *       styles, and active color-bar shade.</li>
 *   <li>{@link Kind#STAMP}: high-resolution logical grayscale {@code (tones, alpha)} raster for
 *       shaded artwork, photos, or detailed PNG/GIF imports.</li>
 * </ul>
 * Pure Java (no Android imports) so all image processing, tracing, and canvas lifting are
 * unit-testable on the host JVM.
 */
final class CustomShape {
    enum Kind { VECTOR, STAMP }

    /** Maximum grid dimension used when vector-tracing custom shapes. */
    private static final int TRACE_MAX_GRID = 256;
    private static final int TRACE_MAX_LOOPS = 64;
    private static final int[] DX = {1, 0, -1, 0};
    private static final int[] DY = {0, 1, 0, -1};
    private static final int EAST = 1, SOUTH = 2, WEST = 4, NORTH = 8;

    /** Raw grayscale + alpha pixel buffer (used during lasso capture, import preview, and stamps). */
    static final class Raster {
        final int width, height;
        final byte[] tones, alpha;
        final boolean hadTransparency;

        Raster(int width, int height, byte[] tones, byte[] alpha, boolean hadTransparency) {
            this.width = width;
            this.height = height;
            this.tones = tones;
            this.alpha = alpha;
            this.hadTransparency = hadTransparency;
        }

        Raster copy() {
            return new Raster(width, height,
                    Arrays.copyOf(tones, tones.length),
                    Arrays.copyOf(alpha, alpha.length),
                    hadTransparency);
        }
    }

    final String id;
    String name;
    final Kind kind;
    /** Width / height aspect ratio, clamped to [0.1, 10]. */
    final float aspect;
    /** For VECTOR: closed loops of flat {x0, y0, x1, y1, ...} in [0..1] x [0..1]. Null for STAMP. */
    final float[][] contours;
    /** For STAMP: logical grayscale tones & alpha. 0/null for VECTOR. */
    final int width, height;
    final byte[] tones, alpha;

    static CustomShape vector(String id, String name, float aspect, float[][] contours) {
        return new CustomShape(id, name, Kind.VECTOR, clampAspect(aspect), contours, 0, 0, null, null);
    }

    static CustomShape stamp(String id, String name, int width, int height, byte[] tones, byte[] alpha) {
        float asp = height > 0 ? (float) width / height : 1f;
        return new CustomShape(id, name, Kind.STAMP, clampAspect(asp), null, width, height, tones, alpha);
    }

    private CustomShape(String id, String name, Kind kind, float aspect, float[][] contours,
                        int width, int height, byte[] tones, byte[] alpha) {
        this.id = id;
        this.name = name == null || name.trim().isEmpty() ? "Shape" : name.trim();
        this.kind = kind;
        this.aspect = aspect;
        this.contours = contours;
        this.width = width;
        this.height = height;
        this.tones = tones;
        this.alpha = alpha;
    }

    private static float clampAspect(float a) {
        if (!Float.isFinite(a) || a <= 0f) return 1f;
        return Math.max(0.1f, Math.min(10f, a));
    }

    /**
     * Composites all visible layers of {@code document} inside the closed {@code lassoLoop}
     * (flat page-coordinate {@code x, y} pairs) without modifying the document.
     * Returns null if no non-transparent pixels exist inside the loop.
     */
    static Raster liftFromCanvas(ToneDocument document, float[] lassoLoop) {
        if (document == null || lassoLoop == null || lassoLoop.length < 6) return null;
        int count = lassoLoop.length / 2;
        float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
        for (int i = 0; i < count; i++) {
            float x = lassoLoop[2 * i], y = lassoLoop[2 * i + 1];
            if (x < minX) minX = x;
            if (y < minY) minY = y;
            if (x > maxX) maxX = x;
            if (y > maxY) maxY = y;
        }
        int left = Math.max(0, (int) Math.floor(minX));
        int top = Math.max(0, (int) Math.floor(minY));
        int right = Math.min(document.width, (int) Math.ceil(maxX));
        int bottom = Math.min(document.height, (int) Math.ceil(maxY));
        if (left >= right || top >= bottom) return null;

        int w = right - left, h = bottom - top;
        byte[] tones = new byte[w * h];
        byte[] alpha = new byte[w * h];
        Arrays.fill(tones, (byte) 255);

        // Composite all visible layers using source-over blending.
        ToneDocument.Snapshot snap = document.layerSnapshot();
        for (ToneDocument.Layer layer : snap.layers) {
            if (!layer.visible || layer.opacity <= 0) continue;
            float layerOp = Math.min(1f, layer.opacity / 100f);
            for (int row = 0; row < h; row++) {
                int srcRow = (top + row) * document.width + left;
                int dstRow = row * w;
                for (int col = 0; col < w; col++) {
                    int saRaw = layer.alpha[srcRow + col] & 0xFF;
                    if (saRaw == 0) continue;
                    float sa = (saRaw / 255f) * layerOp;
                    int st = layer.tones[srcRow + col] & 0xFF;
                    int idx = dstRow + col;
                    float da = (alpha[idx] & 0xFF) / 255f;
                    int dt = tones[idx] & 0xFF;
                    float outA = sa + da * (1f - sa);
                    if (outA <= 1e-4f) continue;
                    float outT = (st * sa + dt * da * (1f - sa)) / outA;
                    tones[idx] = (byte) Math.max(0, Math.min(255, Math.round(outT)));
                    alpha[idx] = (byte) Math.max(1, Math.min(255, Math.round(outA * 255f)));
                }
            }
        }

        // Mask to inside the closed lasso loop using even-odd scanline crossings.
        float[] crossings = new float[count];
        boolean any = false;
        for (int row = 0; row < h; row++) {
            float y = top + row + 0.5f;
            int found = 0;
            for (int i = 0, j = count - 1; i < count; j = i++) {
                float y0 = lassoLoop[2 * j + 1], y1 = lassoLoop[2 * i + 1];
                if ((y0 <= y) == (y1 <= y)) continue;
                float x0 = lassoLoop[2 * j], x1 = lassoLoop[2 * i];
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
                    tones[idx] = (byte) 255;
                } else if (alpha[idx] != 0) {
                    any = true;
                }
            }
        }
        if (!any) return null;
        return cropToOpaque(new Raster(w, h, tones, alpha, true));
    }

    /**
     * Removes white / near-white pixels by converting their alpha to transparent with a smooth
     * anti-aliased ramp between {@code softStart} (230) and {@code whiteCut} (248).
     * Returns a tightly-cropped raster, or null if no non-white pixels remain.
     */
    static Raster removeWhiteBackground(Raster src) {
        if (src == null) return null;
        int n = src.width * src.height;
        byte[] tones = Arrays.copyOf(src.tones, n);
        byte[] alpha = Arrays.copyOf(src.alpha, n);
        final int softStart = 228;
        final int whiteCut = 248;
        for (int i = 0; i < n; i++) {
            int a = alpha[i] & 0xFF;
            if (a == 0) continue;
            int t = tones[i] & 0xFF;
            if (t >= whiteCut) {
                alpha[i] = 0;
                tones[i] = (byte) 255;
            } else if (t > softStart) {
                float keep = (float) (whiteCut - t) / (whiteCut - softStart);
                int newA = Math.round(a * keep);
                alpha[i] = (byte) newA;
                if (newA == 0) tones[i] = (byte) 255;
            }
        }
        return cropToOpaque(new Raster(src.width, src.height, tones, alpha, true));
    }

    /** Tightly crops transparent margins (alpha <= 2) from {@code src}. Returns null if empty. */
    static Raster cropToOpaque(Raster src) {
        if (src == null || src.width <= 0 || src.height <= 0) return null;
        int w = src.width, h = src.height;
        int l = w, t = h, r = 0, b = 0;
        for (int y = 0; y < h; y++) {
            int row = y * w;
            for (int x = 0; x < w; x++) {
                if ((src.alpha[row + x] & 0xFF) > 2) {
                    if (x < l) l = x;
                    if (x + 1 > r) r = x + 1;
                    if (y < t) t = y;
                    if (y + 1 > b) b = y + 1;
                }
            }
        }
        if (l >= r || t >= b) return null;
        if (l == 0 && t == 0 && r == w && b == h) return src;
        int cw = r - l, ch = b - t;
        byte[] tones = new byte[cw * ch];
        byte[] alpha = new byte[cw * ch];
        for (int y = 0; y < ch; y++) {
            System.arraycopy(src.tones, (t + y) * w + l, tones, y * cw, cw);
            System.arraycopy(src.alpha, (t + y) * w + l, alpha, y * cw, cw);
        }
        return new Raster(cw, ch, tones, alpha, src.hadTransparency);
    }

    /**
     * Analyzes tonal variety in {@code src} to recommend {@link Kind#VECTOR} (flat silhouettes,
     * icons, high-contrast line art) or {@link Kind#STAMP} (shaded drawings, photos, gradients).
     */
    static Kind recommendKind(Raster src) {
        if (src == null) return Kind.VECTOR;
        int[] hist = new int[16];
        int opaqueCount = 0;
        int midToneCount = 0;
        int n = src.width * src.height;
        for (int i = 0; i < n; i++) {
            int a = src.alpha[i] & 0xFF;
            if (a < 160) continue; // ignore anti-aliased fringe
            int t = src.tones[i] & 0xFF;
            opaqueCount++;
            hist[t >> 4]++;
            if (t >= 48 && t <= 208) midToneCount++;
        }
        if (opaqueCount == 0) return Kind.VECTOR;

        // Count how many 16-shade buckets carry >= 4% of opaque pixels.
        int significantBuckets = 0;
        int maxBucket = 0;
        for (int c : hist) {
            if (c > maxBucket) maxBucket = c;
            if (c * 25 >= opaqueCount) significantBuckets++;
        }
        // Flat / monochrome / 2-tone silhouettes have 1-2 dominant buckets and few midtones.
        if (significantBuckets <= 2 && maxBucket * 100 >= opaqueCount * 68) {
            return Kind.VECTOR;
        }
        if (midToneCount * 100 < opaqueCount * 18) {
            return Kind.VECTOR;
        }
        return Kind.STAMP;
    }

    /**
     * Traces closed vector contours (outer boundaries + interior holes) from {@code src} into
     * normalized {@code [0..1] x [0..1]} coordinates suitable for EVEN_ODD rendering.
     * Returns an empty array if no pixels are above the opacity threshold.
     */
    static float[][] traceVector(Raster src) {
        if (src == null || src.width <= 0 || src.height <= 0) return new float[0][];
        int w = src.width, h = src.height;
        int cell = Math.max(1, (Math.max(w, h) + TRACE_MAX_GRID - 1) / TRACE_MAX_GRID);
        int gw = (w + cell - 1) / cell;
        int gh = (h + cell - 1) / cell;

        // Majority-vote downsample into a crisp binary ink mask so anti-aliased fringes don't bloat.
        boolean[] filled = new boolean[gw * gh];
        boolean any = false;
        for (int gy = 0; gy < gh; gy++) {
            int y0 = gy * cell, y1 = Math.min(h, y0 + cell);
            for (int gx = 0; gx < gw; gx++) {
                int x0 = gx * cell, x1 = Math.min(w, x0 + cell);
                int hits = 0, total = 0;
                for (int y = y0; y < y1; y++) {
                    int row = y * w;
                    for (int x = x0; x < x1; x++) {
                        total++;
                        int a = src.alpha[row + x] & 0xFF;
                        int t = src.tones[row + x] & 0xFF;
                        // Ink pixel: opaque enough AND not pure white (unless already transparent-cropped)
                        if (a >= 96 && t < 245) hits++;
                    }
                }
                if (hits * 2 >= total) {
                    filled[gy * gw + gx] = true;
                    any = true;
                }
            }
        }
        if (!any) {
            // Fallback: include any opaque pixel (e.g. an all-white silhouette on transparent background).
            for (int gy = 0; gy < gh; gy++) {
                int y0 = gy * cell, y1 = Math.min(h, y0 + cell);
                for (int gx = 0; gx < gw; gx++) {
                    int x0 = gx * cell, x1 = Math.min(w, x0 + cell);
                    int hits = 0, total = 0;
                    for (int y = y0; y < y1; y++) {
                        int row = y * w;
                        for (int x = x0; x < x1; x++) {
                            total++;
                            if ((src.alpha[row + x] & 0xFF) >= 96) hits++;
                        }
                    }
                    if (hits * 2 >= total) {
                        filled[gy * gw + gx] = true;
                        any = true;
                    }
                }
            }
        }
        if (!any) return new float[0][];

        int vw = gw + 1, vh = gh + 1;
        byte[] out = new byte[vw * vh];
        for (int cy = 0; cy < gh; cy++) {
            for (int cx = 0; cx < gw; cx++) {
                if (!filled[cy * gw + cx]) continue;
                if (cy == 0 || !filled[(cy - 1) * gw + cx]) out[cy * vw + cx] |= EAST;
                if (cx == gw - 1 || !filled[cy * gw + cx + 1]) out[cy * vw + cx + 1] |= SOUTH;
                if (cy == gh - 1 || !filled[(cy + 1) * gw + cx]) out[(cy + 1) * vw + cx + 1] |= WEST;
                if (cx == 0 || !filled[cy * gw + cx - 1]) out[(cy + 1) * vw + cx] |= NORTH;
            }
        }

        List<TracedLoop> loops = new ArrayList<>();
        float eps = Math.max(0.85f, Math.min(gw, gh) * 0.008f);
        for (int sy = 0; sy < vh; sy++) {
            for (int sx = 0; sx < vw; sx++) {
                while (out[sy * vw + sx] != 0) {
                    int dir = Integer.numberOfTrailingZeros(out[sy * vw + sx] & 0xFF);
                    List<Integer> gxList = new ArrayList<>();
                    List<Integer> gyList = new ArrayList<>();
                    List<Integer> dList = new ArrayList<>();
                    int x = sx, y = sy, d = dir;
                    while (true) {
                        out[y * vw + x] &= ~(1 << d);
                        gxList.add(x);
                        gyList.add(y);
                        dList.add(d);
                        x += DX[d];
                        y += DY[d];
                        if (x == sx && y == sy) break;
                        int avail = out[y * vw + x] & 0xFF;
                        if (avail == 0) break;
                        int next = -1;
                        int[] order = {(d + 1) & 3, d, (d + 3) & 3, (d + 2) & 3};
                        for (int cand : order) {
                            if ((avail & (1 << cand)) != 0) { next = cand; break; }
                        }
                        if (next < 0) break;
                        d = next;
                    }
                    int rawCount = gxList.size();
                    if (rawCount < 4) continue;
                    // Keep direction-change corners only.
                    float[] pts = new float[rawCount * 2];
                    int k = 0;
                    for (int i = 0; i < rawCount; i++) {
                        int prev = dList.get((i + rawCount - 1) % rawCount);
                        if (prev != dList.get(i)) {
                            pts[2 * k] = gxList.get(i);
                            pts[2 * k + 1] = gyList.get(i);
                            k++;
                        }
                    }
                    if (k < 3) continue;
                    float[] trimmed = Arrays.copyOf(pts, k * 2);
                    float[] simplified = simplifyClosed(trimmed, eps);
                    if (simplified.length < 6) continue;
                    // One pass of gentle corner-preserving smoothing to remove staircase jaggies.
                    float[] smooth = smoothClosedPreservingCorners(simplified);
                    float area = Math.abs(signedArea(smooth));
                    if (area < 1.5f) continue;
                    loops.add(new TracedLoop(smooth, area));
                }
            }
        }
        if (loops.isEmpty()) return new float[0][];

        Collections.sort(loops, (a, b) -> Float.compare(b.area, a.area));
        int keep = Math.min(loops.size(), TRACE_MAX_LOOPS);

        // Normalize all retained loops tightly into [0..1] x [0..1].
        float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
        for (int i = 0; i < keep; i++) {
            float[] pts = loops.get(i).pts;
            for (int j = 0; j < pts.length; j += 2) {
                if (pts[j] < minX) minX = pts[j];
                if (pts[j] > maxX) maxX = pts[j];
                if (pts[j + 1] < minY) minY = pts[j + 1];
                if (pts[j + 1] > maxY) maxY = pts[j + 1];
            }
        }
        float spanX = Math.max(1e-4f, maxX - minX);
        float spanY = Math.max(1e-4f, maxY - minY);
        float[][] result = new float[keep][];
        for (int i = 0; i < keep; i++) {
            float[] pts = loops.get(i).pts;
            float[] norm = new float[pts.length];
            for (int j = 0; j < pts.length; j += 2) {
                norm[j] = (pts[j] - minX) / spanX;
                norm[j + 1] = (pts[j + 1] - minY) / spanY;
            }
            result[i] = norm;
        }
        return result;
    }

    /** Serializes normalized contours into a compact text format for .vec files. */
    static String serializeContours(float[][] contours) {
        StringBuilder sb = new StringBuilder();
        if (contours == null) return "";
        for (int i = 0; i < contours.length; i++) {
            float[] loop = contours[i];
            if (loop == null || loop.length < 6) continue;
            if (sb.length() > 0) sb.append('\n');
            for (int j = 0; j < loop.length; j++) {
                if (j > 0) sb.append(',');
                sb.append(Math.round(loop[j] * 10000f) / 10000f);
            }
        }
        return sb.toString();
    }

    /** Parses normalized contours from {@link #serializeContours(float[][])}. */
    static float[][] parseContours(String text) {
        if (text == null || text.trim().isEmpty()) return new float[0][];
        String[] lines = text.split("\n");
        List<float[]> out = new ArrayList<>();
        for (String raw : lines) {
            String line = raw.trim();
            if (line.isEmpty()) continue;
            String[] parts = line.split(",");
            if (parts.length < 6 || (parts.length & 1) != 0) continue;
            float[] pts = new float[parts.length];
            boolean ok = true;
            for (int i = 0; i < parts.length; i++) {
                try {
                    pts[i] = Float.parseFloat(parts[i].trim());
                } catch (NumberFormatException e) {
                    ok = false;
                    break;
                }
            }
            if (ok) out.add(pts);
        }
        return out.toArray(new float[0][]);
    }

    private static final class TracedLoop {
        final float[] pts;
        final float area;
        TracedLoop(float[] pts, float area) { this.pts = pts; this.area = area; }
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

    /** Douglas-Peucker simplification for a closed polygon. */
    private static float[] simplifyClosed(float[] pts, float epsilon) {
        int n = pts.length / 2;
        if (n <= 4) return pts;
        // Split closed loop at the two vertices farthest apart.
        int a = 0, b = n / 2;
        float bestDistSq = -1f;
        for (int i = 0; i < n; i++) {
            float dx = pts[2 * i] - pts[0], dy = pts[2 * i + 1] - pts[1];
            float d = dx * dx + dy * dy;
            if (d > bestDistSq) { bestDistSq = d; b = i; }
        }
        if (b == a) return pts;
        boolean[] keep = new boolean[n];
        keep[a] = true;
        keep[b] = true;
        dpRange(pts, a, b, epsilon, keep);
        dpRange(pts, b, a + n, epsilon, keep);
        int count = 0;
        for (boolean k : keep) if (k) count++;
        if (count < 3) return pts;
        float[] out = new float[count * 2];
        int idx = 0;
        for (int i = 0; i < n; i++) {
            if (keep[i]) {
                out[2 * idx] = pts[2 * i];
                out[2 * idx + 1] = pts[2 * i + 1];
                idx++;
            }
        }
        return out;
    }

    private static void dpRange(float[] pts, int start, int end, float eps, boolean[] keep) {
        if (end - start <= 1) return;
        int n = pts.length / 2;
        int s = start % n, e = end % n;
        float ax = pts[2 * s], ay = pts[2 * s + 1];
        float bx = pts[2 * e], by = pts[2 * e + 1];
        float dx = bx - ax, dy = by - ay;
        float lenSq = dx * dx + dy * dy;
        float maxD = -1f;
        int best = -1;
        for (int i = start + 1; i < end; i++) {
            int idx = i % n;
            float px = pts[2 * idx], py = pts[2 * idx + 1];
            float d;
            if (lenSq < 1e-6f) {
                d = (float) Math.hypot(px - ax, py - ay);
            } else {
                float t = Math.max(0f, Math.min(1f, ((px - ax) * dx + (py - ay) * dy) / lenSq));
                d = (float) Math.hypot(px - (ax + t * dx), py - (ay + t * dy));
            }
            if (d > maxD) { maxD = d; best = i; }
        }
        if (maxD > eps && best >= 0) {
            keep[best % n] = true;
            dpRange(pts, start, best, eps, keep);
            dpRange(pts, best, end, eps, keep);
        }
    }

    /** Single gentle Chaikin pass that pins sharp corners (>= 50 deg) and smooths curved runs. */
    private static float[] smoothClosedPreservingCorners(float[] pts) {
        int n = pts.length / 2;
        if (n < 4) return pts;
        double sharpRad = Math.toRadians(50.0);
        boolean[] sharp = new boolean[n];
        for (int i = 0; i < n; i++) {
            int p = (i - 1 + n) % n, nx = (i + 1) % n;
            float ax = pts[2 * i] - pts[2 * p], ay = pts[2 * i + 1] - pts[2 * p + 1];
            float bx = pts[2 * nx] - pts[2 * i], by = pts[2 * nx + 1] - pts[2 * i + 1];
            double la = Math.hypot(ax, ay), lb = Math.hypot(bx, by);
            if (la < 1e-4 || lb < 1e-4) continue;
            double cos = Math.max(-1.0, Math.min(1.0, (ax * bx + ay * by) / (la * lb)));
            sharp[i] = Math.acos(cos) >= sharpRad;
        }
        List<Float> out = new ArrayList<>(n * 4);
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            float x0 = pts[2 * i], y0 = pts[2 * i + 1];
            float x1 = pts[2 * j], y1 = pts[2 * j + 1];
            if (sharp[i] && sharp[j]) {
                out.add(x0); out.add(y0);
            } else if (sharp[i]) {
                out.add(x0); out.add(y0);
                out.add(0.25f * x0 + 0.75f * x1); out.add(0.25f * y0 + 0.75f * y1);
            } else if (sharp[j]) {
                out.add(0.75f * x0 + 0.25f * x1); out.add(0.75f * y0 + 0.25f * y1);
            } else {
                out.add(0.75f * x0 + 0.25f * x1); out.add(0.75f * y0 + 0.25f * y1);
                out.add(0.25f * x0 + 0.75f * x1); out.add(0.25f * y0 + 0.75f * y1);
            }
        }
        float[] res = new float[out.size()];
        for (int i = 0; i < res.length; i++) res[i] = out.get(i);
        return res;
    }
}
