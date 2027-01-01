package io.github.mpdairy.monopaint;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A user-created custom shape stored in the Shapes panel's Custom tab.
 * Supports two representations:
 * <ul>
 *   <li>{@link Kind#VECTOR}: normalized {@code [0..1] x [0..1]} closed paths (true cubic Bézier
 *       {@code M/L/C/Z} commands and/or legacy polygon contours, rendered with EVEN_ODD fill) that
 *       scale infinitely and work with outline, filled, line styles, and active color-bar shade.</li>
 *   <li>{@link Kind#STAMP}: high-resolution logical grayscale {@code (tones, alpha)} raster for
 *       shaded artwork, photos, or detailed PNG/GIF imports.</li>
 * </ul>
 * Pure Java (no Android imports) so all image processing, tracing, and canvas lifting are
 * unit-testable on the host JVM.
 */
final class CustomShape {
    enum Kind { VECTOR, STAMP }

    static final String DEFAULT_GROUP = "General";
    private static final String PATH_HEADER = "#PATH\n";

    /** Target grid dimension for sub-pixel Marching Squares + Bézier tracing. */
    private static final int TRACE_MIN_GRID = 320;
    private static final int TRACE_MAX_GRID = 512;
    private static final int TRACE_MAX_LOOPS = 96;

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
    String group;
    final Kind kind;
    /** Width / height aspect ratio, clamped to [0.1, 10]. */
    final float aspect;
    /** For VECTOR: normalized {@code [0..1]} SVG-style M/L/C/Z path data (preferred). */
    final String pathData;
    /** For legacy VECTOR: closed loops of flat {x0, y0, x1, y1, ...} in [0..1] x [0..1]. */
    final float[][] contours;
    /** For STAMP: logical grayscale tones & alpha. 0/null for VECTOR. */
    final int width, height;
    final byte[] tones, alpha;

    static CustomShape vector(String id, String name, float aspect, float[][] contours) {
        return new CustomShape(id, name, DEFAULT_GROUP, Kind.VECTOR, clampAspect(aspect),
                null, contours, 0, 0, null, null);
    }

    static CustomShape vector(String id, String name, String group, float aspect, float[][] contours) {
        return new CustomShape(id, name, group, Kind.VECTOR, clampAspect(aspect),
                null, contours, 0, 0, null, null);
    }

    static CustomShape vectorPath(String id, String name, String group, float aspect, String pathData) {
        return new CustomShape(id, name, group, Kind.VECTOR, clampAspect(aspect),
                pathData, null, 0, 0, null, null);
    }

    static CustomShape stamp(String id, String name, int width, int height, byte[] tones, byte[] alpha) {
        return stamp(id, name, DEFAULT_GROUP, width, height, tones, alpha);
    }

    static CustomShape stamp(String id, String name, String group,
                             int width, int height, byte[] tones, byte[] alpha) {
        float asp = height > 0 ? (float) width / height : 1f;
        return new CustomShape(id, name, group, Kind.STAMP, clampAspect(asp),
                null, null, width, height, tones, alpha);
    }

    private CustomShape(String id, String name, String group, Kind kind, float aspect,
                        String pathData, float[][] contours,
                        int width, int height, byte[] tones, byte[] alpha) {
        this.id = id;
        this.name = name == null || name.trim().isEmpty() ? "Shape" : name.trim();
        this.group = normalizeGroup(group);
        this.kind = kind;
        this.aspect = aspect;
        this.pathData = pathData;
        this.contours = contours;
        this.width = width;
        this.height = height;
        this.tones = tones;
        this.alpha = alpha;
    }

    static String normalizeGroup(String group) {
        if (group == null || group.trim().isEmpty()) return DEFAULT_GROUP;
        return group.trim();
    }

    boolean hasVectorGeometry() {
        return kind == Kind.VECTOR
                && ((pathData != null && !pathData.isEmpty())
                || (contours != null && contours.length > 0));
    }

    /** Returns normalized {@code M/L/C/Z} path data, converting legacy polygon contours on demand. */
    String effectivePathData() {
        if (pathData != null && !pathData.isEmpty()) return pathData;
        if (contours == null || contours.length == 0) return "";
        StringBuilder sb = new StringBuilder();
        for (float[] loop : contours) {
            if (loop == null || loop.length < 6) continue;
            if (sb.length() > 0) sb.append(' ');
            sb.append('M').append(fmt4(loop[0])).append(' ').append(fmt4(loop[1]));
            for (int i = 2; i < loop.length; i += 2) {
                sb.append(" L").append(fmt4(loop[i])).append(' ').append(fmt4(loop[i + 1]));
            }
            sb.append(" Z");
        }
        return sb.toString();
    }

    /** Serializes a vector CustomShape's geometry to text for {@code .vec} storage. */
    static String serializeVector(CustomShape s) {
        if (s == null || s.kind != Kind.VECTOR) return "";
        if (s.pathData != null && !s.pathData.isEmpty()) {
            return PATH_HEADER + s.pathData;
        }
        return serializeContours(s.contours);
    }

    static boolean isPathSerialized(String text) {
        return text != null && text.startsWith(PATH_HEADER);
    }

    static String parsePathSerialized(String text) {
        if (!isPathSerialized(text)) return null;
        return text.substring(PATH_HEADER.length()).trim();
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
     * anti-aliased ramp between {@code softStart} (228) and {@code whiteCut} (248).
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
            if (a < 160) continue;
            int t = src.tones[i] & 0xFF;
            opaqueCount++;
            hist[t >> 4]++;
            if (t >= 48 && t <= 208) midToneCount++;
        }
        if (opaqueCount == 0) return Kind.VECTOR;

        int significantBuckets = 0;
        int maxBucket = 0;
        for (int c : hist) {
            if (c > maxBucket) maxBucket = c;
            if (c * 25 >= opaqueCount) significantBuckets++;
        }
        if (significantBuckets <= 2 && maxBucket * 100 >= opaqueCount * 68) {
            return Kind.VECTOR;
        }
        if (midToneCount * 100 < opaqueCount * 18) {
            return Kind.VECTOR;
        }
        return Kind.STAMP;
    }

    /**
     * Traces {@code src} into smooth, normalized {@code [0..1] x [0..1]} cubic-Bézier SVG-style
     * path commands ({@code M/L/C/Z}) using sub-pixel Marching Squares contour extraction,
     * local-window corner detection, and Schneider least-squares cubic Bézier curve fitting.
     * Returns empty string if no ink is found.
     */
    static String traceVectorPath(Raster src) {
        List<TracedLoop> loops = extractSubpixelLoops(src);
        if (loops.isEmpty()) return "";

        float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE;
        float maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
        for (TracedLoop loop : loops) {
            float[] pts = loop.pts;
            for (int i = 0; i < pts.length; i += 2) {
                if (pts[i] < minX) minX = pts[i];
                if (pts[i] > maxX) maxX = pts[i];
                if (pts[i + 1] < minY) minY = pts[i + 1];
                if (pts[i + 1] > maxY) maxY = pts[i + 1];
            }
        }
        float spanX = Math.max(1e-4f, maxX - minX);
        float spanY = Math.max(1e-4f, maxY - minY);
        float maxSpan = Math.max(spanX, spanY);
        // Curve fit tolerance ~0.12% of shape size (crisp at 20x enlargement without over-fitting noise).
        double fitTol = Math.max(0.28, maxSpan * 0.0012);
        double lineTol = Math.max(0.22, maxSpan * 0.0009);

        StringBuilder sb = new StringBuilder(loops.size() * 128);
        for (TracedLoop loop : loops) {
            String sub = fitLoopToBezier(loop.pts, minX, minY, spanX, spanY, fitTol, lineTol);
            if (!sub.isEmpty()) {
                if (sb.length() > 0) sb.append(' ');
                sb.append(sub);
            }
        }
        return sb.toString();
    }

    /** Counts closed sub-paths ({@code M} commands) in a normalized path string. */
    static int countPathContours(String pathData) {
        if (pathData == null || pathData.isEmpty()) return 0;
        int count = 0;
        for (int i = 0; i < pathData.length(); i++) {
            if (pathData.charAt(i) == 'M') count++;
        }
        return count;
    }

    /**
     * Traces closed polygon contours (outer boundaries + interior holes) from {@code src} into
     * normalized {@code [0..1] x [0..1]} coordinates. Retained for compatibility; prefer
     * {@link #traceVectorPath(Raster)} for smooth cubic-Bézier curves.
     */
    static float[][] traceVector(Raster src) {
        List<TracedLoop> loops = extractSubpixelLoops(src);
        if (loops.isEmpty()) return new float[0][];

        float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE;
        float maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
        for (TracedLoop loop : loops) {
            float[] pts = loop.pts;
            for (int j = 0; j < pts.length; j += 2) {
                if (pts[j] < minX) minX = pts[j];
                if (pts[j] > maxX) maxX = pts[j];
                if (pts[j + 1] < minY) minY = pts[j + 1];
                if (pts[j + 1] > maxY) maxY = pts[j + 1];
            }
        }
        float spanX = Math.max(1e-4f, maxX - minX);
        float spanY = Math.max(1e-4f, maxY - minY);
        float eps = Math.max(0.35f, Math.max(spanX, spanY) * 0.002f);

        float[][] result = new float[loops.size()][];
        for (int i = 0; i < loops.size(); i++) {
            float[] simp = simplifyClosed(loops.get(i).pts, eps);
            float[] norm = new float[simp.length];
            for (int j = 0; j < simp.length; j += 2) {
                norm[j] = (simp[j] - minX) / spanX;
                norm[j + 1] = (simp[j + 1] - minY) / spanY;
            }
            result[i] = norm;
        }
        return result;
    }

    /**
     * Builds a smooth continuous ink-density field (upscaling small rasters like 96x96 stickers
     * to >= 320px with gentle Gaussian smoothing) and extracts sub-pixel Marching Squares loops.
     */
    private static List<TracedLoop> extractSubpixelLoops(Raster src) {
        if (src == null || src.width <= 0 || src.height <= 0) return Collections.emptyList();
        int sw = src.width, sh = src.height;

        // First compute raw continuous ink density [0..1] in source pixel space.
        float[] raw = new float[sw * sh];
        boolean anyInk = false;
        for (int i = 0; i < raw.length; i++) {
            int a = src.alpha[i] & 0xFF;
            int t = src.tones[i] & 0xFF;
            if (a > 8 && t < 248) {
                // Boost crisp ink while keeping anti-aliased fringe continuous.
                float af = a / 255f;
                float darkness = Math.min(1f, (248f - t) / 140f);
                float d = af * darkness;
                raw[i] = d;
                if (d >= 0.45f) anyInk = true;
            }
        }
        if (!anyInk) {
            // Fallback for all-white silhouettes on transparent background.
            for (int i = 0; i < raw.length; i++) {
                float d = (src.alpha[i] & 0xFF) / 255f;
                raw[i] = d;
                if (d >= 0.45f) anyInk = true;
            }
        }
        if (!anyInk) return Collections.emptyList();

        // Choose working grid size: upscale small rasters for smooth sub-pixel contours, cap large ones.
        int maxSrc = Math.max(sw, sh);
        int targetMax = maxSrc < TRACE_MIN_GRID ? TRACE_MIN_GRID
                : Math.min(maxSrc, TRACE_MAX_GRID);
        float scale = (float) targetMax / maxSrc;
        int gw = Math.max(4, Math.round(sw * scale));
        int gh = Math.max(4, Math.round(sh * scale));

        // Add 2-pixel transparent padding border so all contours close cleanly inside the grid.
        int fw = gw + 4, fh = gh + 4;
        float[] field = new float[fw * fh];
        for (int y = 0; y < gh; y++) {
            float sy = (y + 0.5f) / scale - 0.5f;
            int y0 = Math.max(0, Math.min(sh - 1, (int) Math.floor(sy)));
            int y1 = Math.max(0, Math.min(sh - 1, y0 + 1));
            float fy = Math.max(0f, Math.min(1f, sy - y0));
            for (int x = 0; x < gw; x++) {
                float sx = (x + 0.5f) / scale - 0.5f;
                int x0 = Math.max(0, Math.min(sw - 1, (int) Math.floor(sx)));
                int x1 = Math.max(0, Math.min(sw - 1, x0 + 1));
                float fx = Math.max(0f, Math.min(1f, sx - x0));
                float v00 = raw[y0 * sw + x0], v10 = raw[y0 * sw + x1];
                float v01 = raw[y1 * sw + x0], v11 = raw[y1 * sw + x1];
                float top = v00 + (v10 - v00) * fx;
                float bot = v01 + (v11 - v01) * fx;
                field[(y + 2) * fw + (x + 2)] = top + (bot - top) * fy;
            }
        }

        // Gentle separable [1, 2, 1]/4 blur (more passes when upscaled from tiny 96x96 bitmaps
        // to eliminate pixel-staircase harmonics before Marching Squares).
        int blurPasses = scale > 2.2f ? 2 : (scale > 1.2f ? 1 : 0);
        for (int p = 0; p < blurPasses; p++) {
            field = blurSeparable(field, fw, fh);
        }

        // Sub-pixel Marching Squares at iso = 0.5.
        List<float[]> rawLoops = marchingSquares(field, fw, fh, 0.5f);
        if (rawLoops.isEmpty()) return Collections.emptyList();

        float minArea = Math.max(4f, (gw * gh) * 0.00015f);
        List<TracedLoop> loops = new ArrayList<>();
        for (float[] loop : rawLoops) {
            if (loop.length < 8) continue;
            float area = Math.abs(signedArea(loop));
            if (area < minArea) continue;
            // Light corner-preserving Taubin smoothing removes grid quantization wobble without shrinking.
            float[] smooth = taubinSmoothClosed(loop, 2);
            loops.add(new TracedLoop(smooth, area));
        }
        if (loops.isEmpty()) return Collections.emptyList();

        Collections.sort(loops, (a, b) -> Float.compare(b.area, a.area));
        if (loops.size() > TRACE_MAX_LOOPS) {
            loops = new ArrayList<>(loops.subList(0, TRACE_MAX_LOOPS));
        }
        return loops;
    }

    private static float[] blurSeparable(float[] src, int w, int h) {
        float[] tmp = new float[w * h];
        float[] dst = new float[w * h];
        for (int y = 0; y < h; y++) {
            int row = y * w;
            for (int x = 1; x < w - 1; x++) {
                tmp[row + x] = 0.25f * src[row + x - 1] + 0.5f * src[row + x] + 0.25f * src[row + x + 1];
            }
        }
        for (int y = 1; y < h - 1; y++) {
            int row = y * w;
            for (int x = 0; x < w; x++) {
                dst[row + x] = 0.25f * tmp[row - w + x] + 0.5f * tmp[row + x] + 0.25f * tmp[row + w + x];
            }
        }
        return dst;
    }

    /**
     * Sub-pixel Marching Squares iso-contour extractor.
     * Edge key encodes grid vertex + orientation (horizontal edge = 0, vertical edge = 1)
     * so adjacent cells stitch together in O(1) hash lookups into closed loops.
     */
    private static List<float[]> marchingSquares(float[] f, int w, int h, float iso) {
        // Map directed edge startKey -> endKey, plus interpolated (x, y) per edgeKey.
        Map<Long, Long> nextEdge = new HashMap<>();
        Map<Long, float[]> edgePos = new HashMap<>();

        for (int y = 0; y < h - 1; y++) {
            int row0 = y * w, row1 = (y + 1) * w;
            for (int x = 0; x < w - 1; x++) {
                float v0 = f[row0 + x];         // TL
                float v1 = f[row0 + x + 1];     // TR
                float v2 = f[row1 + x + 1];     // BR
                float v3 = f[row1 + x];         // BL
                int mask = (v0 >= iso ? 8 : 0) | (v1 >= iso ? 4 : 0)
                        | (v2 >= iso ? 2 : 0) | (v3 >= iso ? 1 : 0);
                if (mask == 0 || mask == 15) continue;

                // Edge IDs for this cell:
                // top (0): horiz edge at (x, y)
                // right (1): vert edge at (x+1, y)
                // bottom (2): horiz edge at (x, y+1)
                // left (3): vert edge at (x, y)
                long eTop = edgeKey(x, y, 0);
                long eRight = edgeKey(x + 1, y, 1);
                long eBottom = edgeKey(x, y + 1, 0);
                long eLeft = edgeKey(x, y, 1);

                // Emit oriented segments keeping filled region to the right (CW outer, CCW hole).
                switch (mask) {
                    case 1:  addSeg(nextEdge, edgePos, eLeft, eBottom, x, y, v0, v1, v2, v3, iso); break;
                    case 2:  addSeg(nextEdge, edgePos, eBottom, eRight, x, y, v0, v1, v2, v3, iso); break;
                    case 3:  addSeg(nextEdge, edgePos, eLeft, eRight, x, y, v0, v1, v2, v3, iso); break;
                    case 4:  addSeg(nextEdge, edgePos, eRight, eTop, x, y, v0, v1, v2, v3, iso); break;
                    case 5: {
                        float center = 0.25f * (v0 + v1 + v2 + v3);
                        if (center >= iso) {
                            addSeg(nextEdge, edgePos, eLeft, eTop, x, y, v0, v1, v2, v3, iso);
                            addSeg(nextEdge, edgePos, eRight, eBottom, x, y, v0, v1, v2, v3, iso);
                        } else {
                            addSeg(nextEdge, edgePos, eLeft, eBottom, x, y, v0, v1, v2, v3, iso);
                            addSeg(nextEdge, edgePos, eRight, eTop, x, y, v0, v1, v2, v3, iso);
                        }
                        break;
                    }
                    case 6:  addSeg(nextEdge, edgePos, eBottom, eTop, x, y, v0, v1, v2, v3, iso); break;
                    case 7:  addSeg(nextEdge, edgePos, eLeft, eTop, x, y, v0, v1, v2, v3, iso); break;
                    case 8:  addSeg(nextEdge, edgePos, eTop, eLeft, x, y, v0, v1, v2, v3, iso); break;
                    case 9:  addSeg(nextEdge, edgePos, eTop, eBottom, x, y, v0, v1, v2, v3, iso); break;
                    case 10: {
                        float center = 0.25f * (v0 + v1 + v2 + v3);
                        if (center >= iso) {
                            addSeg(nextEdge, edgePos, eTop, eRight, x, y, v0, v1, v2, v3, iso);
                            addSeg(nextEdge, edgePos, eBottom, eLeft, x, y, v0, v1, v2, v3, iso);
                        } else {
                            addSeg(nextEdge, edgePos, eTop, eLeft, x, y, v0, v1, v2, v3, iso);
                            addSeg(nextEdge, edgePos, eBottom, eRight, x, y, v0, v1, v2, v3, iso);
                        }
                        break;
                    }
                    case 11: addSeg(nextEdge, edgePos, eTop, eRight, x, y, v0, v1, v2, v3, iso); break;
                    case 12: addSeg(nextEdge, edgePos, eRight, eLeft, x, y, v0, v1, v2, v3, iso); break;
                    case 13: addSeg(nextEdge, edgePos, eRight, eBottom, x, y, v0, v1, v2, v3, iso); break;
                    case 14: addSeg(nextEdge, edgePos, eBottom, eLeft, x, y, v0, v1, v2, v3, iso); break;
                }
            }
        }

        List<float[]> loops = new ArrayList<>();
        while (!nextEdge.isEmpty()) {
            Long start = nextEdge.keySet().iterator().next();
            List<Float> coords = new ArrayList<>();
            Long cur = start;
            int guard = 0;
            while (cur != null && guard++ < 200000) {
                Long nxt = nextEdge.remove(cur);
                float[] pt = edgePos.get(cur);
                if (pt != null) {
                    // Avoid zero-length duplicate points.
                    int sz = coords.size();
                    if (sz < 2 || Math.hypot(pt[0] - coords.get(sz - 2), pt[1] - coords.get(sz - 1)) > 1e-3) {
                        coords.add(pt[0]);
                        coords.add(pt[1]);
                    }
                }
                if (nxt == null || nxt.equals(start)) break;
                cur = nxt;
            }
            if (coords.size() >= 6) {
                float[] arr = new float[coords.size()];
                for (int i = 0; i < arr.length; i++) arr[i] = coords.get(i);
                loops.add(arr);
            }
        }
        return loops;
    }

    private static long edgeKey(int x, int y, int dir) {
        return (((long) y) << 20) | (((long) x) << 1) | (dir & 1L);
    }

    private static void addSeg(Map<Long, Long> nextEdge, Map<Long, float[]> edgePos,
                               long from, long to, int x, int y,
                               float v0, float v1, float v2, float v3, float iso) {
        nextEdge.put(from, to);
        if (!edgePos.containsKey(from)) edgePos.put(from, interpEdge(from, x, y, v0, v1, v2, v3, iso));
        if (!edgePos.containsKey(to)) edgePos.put(to, interpEdge(to, x, y, v0, v1, v2, v3, iso));
    }

    private static float[] interpEdge(long key, int x, int y,
                                      float v0, float v1, float v2, float v3, float iso) {
        int dir = (int) (key & 1L);
        int ex = (int) ((key >>> 1) & 0x7FFFFL);
        int ey = (int) (key >>> 20);
        if (dir == 0) {
            // Horizontal edge at ey: either top (ey == y) or bottom (ey == y+1)
            float a = (ey == y) ? v0 : v3;
            float b = (ey == y) ? v1 : v2;
            float t = (Math.abs(b - a) > 1e-6f) ? Math.max(0f, Math.min(1f, (iso - a) / (b - a))) : 0.5f;
            return new float[]{ex + t, ey};
        } else {
            // Vertical edge at ex: either left (ex == x) or right (ex == x+1)
            float a = (ex == x) ? v0 : v1;
            float b = (ex == x) ? v3 : v2;
            float t = (Math.abs(b - a) > 1e-6f) ? Math.max(0f, Math.min(1f, (iso - a) / (b - a))) : 0.5f;
            return new float[]{ex, ey + t};
        }
    }

    /** Corner-preserving Taubin (lambda/mu) smoothing removes grid ripple without shrinking circles. */
    private static float[] taubinSmoothClosed(float[] pts, int passes) {
        int n = pts.length / 2;
        if (n < 8) return pts;
        boolean[] pinned = detectCorners(pts);
        float[] cur = Arrays.copyOf(pts, pts.length);
        float[] tmp = new float[pts.length];
        final float lambda = 0.45f;
        final float mu = -0.47f;
        for (int p = 0; p < passes; p++) {
            laplaceStep(cur, tmp, pinned, lambda);
            laplaceStep(tmp, cur, pinned, mu);
        }
        return cur;
    }

    private static void laplaceStep(float[] src, float[] dst, boolean[] pinned, float weight) {
        int n = src.length / 2;
        for (int i = 0; i < n; i++) {
            if (pinned[i]) {
                dst[2 * i] = src[2 * i];
                dst[2 * i + 1] = src[2 * i + 1];
            } else {
                int prev = (i - 1 + n) % n, next = (i + 1) % n;
                float mx = 0.5f * (src[2 * prev] + src[2 * next]);
                float my = 0.5f * (src[2 * prev + 1] + src[2 * next + 1]);
                dst[2 * i] = src[2 * i] + weight * (mx - src[2 * i]);
                dst[2 * i + 1] = src[2 * i + 1] + weight * (my - src[2 * i + 1]);
            }
        }
    }

    /**
     * Detects genuine sharp corners along a dense closed contour using a multi-step chord window
     * (so single-pixel jitter doesn't trigger false corners) and non-maximum suppression.
     */
    private static boolean[] detectCorners(float[] pts) {
        int n = pts.length / 2;
        boolean[] corners = new boolean[n];
        if (n < 8) return corners;
        int win = Math.max(2, Math.min(5, n / 12));
        double[] angles = new double[n];
        double threshold = Math.toRadians(48.0);
        for (int i = 0; i < n; i++) {
            int p = (i - win + n) % n;
            int q = (i + win) % n;
            double ax = pts[2 * i] - pts[2 * p], ay = pts[2 * i + 1] - pts[2 * p + 1];
            double bx = pts[2 * q] - pts[2 * i], by = pts[2 * q + 1] - pts[2 * i + 1];
            double la = Math.hypot(ax, ay), lb = Math.hypot(bx, by);
            if (la < 1e-4 || lb < 1e-4) continue;
            double cos = Math.max(-1.0, Math.min(1.0, (ax * bx + ay * by) / (la * lb)));
            angles[i] = Math.acos(cos);
        }
        // Non-maximum suppression within +/- win so each corner gets a single crisp vertex.
        for (int i = 0; i < n; i++) {
            if (angles[i] < threshold) continue;
            boolean isPeak = true;
            for (int k = -win; k <= win; k++) {
                if (k == 0) continue;
                int j = (i + k + n) % n;
                if (angles[j] > angles[i] || (angles[j] == angles[i] && j < i)) {
                    isPeak = false;
                    break;
                }
            }
            if (isPeak) corners[i] = true;
        }
        return corners;
    }

    /**
     * Converts a closed sub-pixel loop into normalized {@code M/L/C/Z} commands by splitting at
     * sharp corners and fitting lines or cubic Bézier curves (Schneider's algorithm) between them.
     */
    private static String fitLoopToBezier(float[] pts, float minX, float minY, float spanX, float spanY,
                                          double fitTol, double lineTol) {
        int n = pts.length / 2;
        if (n < 3) return "";
        boolean[] cornerFlags = detectCorners(pts);
        List<Integer> corners = new ArrayList<>();
        for (int i = 0; i < n; i++) if (cornerFlags[i]) corners.add(i);

        StringBuilder sb = new StringBuilder(n * 8);
        if (corners.isEmpty()) {
            // Smooth closed loop (e.g., circle or oval): split into two halves at farthest points.
            int a = 0, b = n / 2;
            double bestD = -1;
            for (int i = 0; i < n; i++) {
                double dx = pts[2 * i] - pts[0], dy = pts[2 * i + 1] - pts[1];
                double d = dx * dx + dy * dy;
                if (d > bestD) { bestD = d; b = i; }
            }
            double[] half1 = extractSlice(pts, a, b, true);
            double[] half2 = extractSlice(pts, b, a, true);
            sb.append('M').append(fmt4((half1[0] - minX) / spanX))
                    .append(' ').append(fmt4((half1[1] - minY) / spanY));
            fitSegmentChain(half1, true, minX, minY, spanX, spanY, fitTol, lineTol, sb);
            fitSegmentChain(half2, true, minX, minY, spanX, spanY, fitTol, lineTol, sb);
            sb.append(" Z");
            return sb.toString();
        }

        int firstCorner = corners.get(0);
        sb.append('M').append(fmt4((pts[2 * firstCorner] - minX) / spanX))
                .append(' ').append(fmt4((pts[2 * firstCorner + 1] - minY) / spanY));
        for (int c = 0; c < corners.size(); c++) {
            int s = corners.get(c);
            int e = corners.get((c + 1) % corners.size());
            double[] slice = extractSlice(pts, s, e, false);
            fitSegmentChain(slice, false, minX, minY, spanX, spanY, fitTol, lineTol, sb);
        }
        sb.append(" Z");
        return sb.toString();
    }

    private static double[] extractSlice(float[] pts, int start, int end, boolean allowFull) {
        int n = pts.length / 2;
        int steps = (end - start + n) % n;
        if (steps == 0 && allowFull) steps = n;
        double[] out = new double[(steps + 1) * 2];
        for (int i = 0; i <= steps; i++) {
            int idx = (start + i) % n;
            out[2 * i] = pts[2 * idx];
            out[2 * i + 1] = pts[2 * idx + 1];
        }
        return out;
    }

    /** Fits an open polyline {@code d} into lines ({@code L}) and cubic Béziers ({@code C}). */
    private static void fitSegmentChain(double[] d, boolean smoothEnds,
                                        float minX, float minY, float spanX, float spanY,
                                        double fitTol, double lineTol, StringBuilder sb) {
        int count = d.length / 2;
        if (count < 2) return;
        double x0 = d[0], y0 = d[1], xN = d[2 * (count - 1)], yN = d[2 * (count - 1) + 1];
        if (count <= 2 || maxPerpDist(d, 0, count - 1) <= lineTol) {
            sb.append(" L").append(fmt4((xN - minX) / spanX))
                    .append(' ').append(fmt4((yN - minY) / spanY));
            return;
        }
        double[] tHat1 = leftTangent(d, 0, count - 1);
        double[] tHat2 = rightTangent(d, 0, count - 1);
        fitCubicRecursive(d, 0, count - 1, tHat1, tHat2, minX, minY, spanX, spanY, fitTol, lineTol, 0, sb);
    }

    private static void fitCubicRecursive(double[] d, int first, int last,
                                          double[] tHat1, double[] tHat2,
                                          float minX, float minY, float spanX, float spanY,
                                          double fitTol, double lineTol, int depth, StringBuilder sb) {
        int nPts = last - first + 1;
        if (nPts <= 2 || maxPerpDist(d, first, last) <= lineTol) {
            sb.append(" L").append(fmt4((d[2 * last] - minX) / spanX))
                    .append(' ').append(fmt4((d[2 * last + 1] - minY) / spanY));
            return;
        }
        double[] u = chordLengthParameterize(d, first, last);
        double[] bez = generateBezier(d, first, last, u, tHat1, tHat2);

        double maxErr = 0.0;
        int splitIdx = (first + last) / 2;
        for (int i = first + 1; i < last; i++) {
            double t = u[i - first];
            double[] p = evalCubic(bez, t);
            double err = Math.hypot(p[0] - d[2 * i], p[1] - d[2 * i + 1]);
            if (err > maxErr) {
                maxErr = err;
                splitIdx = i;
            }
        }

        if (maxErr <= fitTol || depth >= 7 || nPts <= 4) {
            sb.append(" C")
                    .append(fmt4((bez[2] - minX) / spanX)).append(' ')
                    .append(fmt4((bez[3] - minY) / spanY)).append(' ')
                    .append(fmt4((bez[4] - minX) / spanX)).append(' ')
                    .append(fmt4((bez[5] - minY) / spanY)).append(' ')
                    .append(fmt4((bez[6] - minX) / spanX)).append(' ')
                    .append(fmt4((bez[7] - minY) / spanY));
            return;
        }

        if (splitIdx <= first) splitIdx = first + 1;
        if (splitIdx >= last) splitIdx = last - 1;
        double[] tCenter = centerTangent(d, splitIdx);
        double[] tCenterNeg = {-tCenter[0], -tCenter[1]};
        fitCubicRecursive(d, first, splitIdx, tHat1, tCenterNeg, minX, minY, spanX, spanY, fitTol, lineTol, depth + 1, sb);
        fitCubicRecursive(d, splitIdx, last, tCenter, tHat2, minX, minY, spanX, spanY, fitTol, lineTol, depth + 1, sb);
    }

    /** Philip Schneider's least-squares cubic Bézier fitter for digitized curves. */
    private static double[] generateBezier(double[] d, int first, int last, double[] u,
                                           double[] tHat1, double[] tHat2) {
        double p0x = d[2 * first], p0y = d[2 * first + 1];
        double p3x = d[2 * last], p3y = d[2 * last + 1];
        double c00 = 0, c01 = 0, c11 = 0, x0 = 0, x1 = 0;

        for (int i = first; i <= last; i++) {
            double t = u[i - first], mt = 1.0 - t;
            double b0 = mt * mt * mt;
            double b1 = 3 * mt * mt * t;
            double b2 = 3 * mt * t * t;
            double b3 = t * t * t;
            double a1x = tHat1[0] * b1, a1y = tHat1[1] * b1;
            double a2x = tHat2[0] * b2, a2y = tHat2[1] * b2;

            c00 += a1x * a1x + a1y * a1y;
            c01 += a1x * a2x + a1y * a2y;
            c11 += a2x * a2x + a2y * a2y;

            double tmpX = d[2 * i] - (p0x * (b0 + b1) + p3x * (b2 + b3));
            double tmpY = d[2 * i + 1] - (p0y * (b0 + b1) + p3y * (b2 + b3));
            x0 += a1x * tmpX + a1y * tmpY;
            x1 += a2x * tmpX + a2y * tmpY;
        }

        double detC0C1 = c00 * c11 - c01 * c01;
        double detC0X = c00 * x1 - c01 * x0;
        double detXC1 = x0 * c11 - x1 * c01;

        double alphaL = Math.abs(detC0C1) > 1e-9 ? detXC1 / detC0C1 : 0.0;
        double alphaR = Math.abs(detC0C1) > 1e-9 ? detC0X / detC0C1 : 0.0;

        double segLen = Math.hypot(p3x - p0x, p3y - p0y);
        double eps = 1e-6 * segLen;
        if (alphaL < eps || alphaR < eps || alphaL > segLen * 1.5 || alphaR > segLen * 1.5) {
            double dist = segLen / 3.0;
            alphaL = dist;
            alphaR = dist;
        }
        return new double[]{
                p0x, p0y,
                p0x + tHat1[0] * alphaL, p0y + tHat1[1] * alphaL,
                p3x + tHat2[0] * alphaR, p3y + tHat2[1] * alphaR,
                p3x, p3y
        };
    }

    private static double[] chordLengthParameterize(double[] d, int first, int last) {
        int n = last - first + 1;
        double[] u = new double[n];
        u[0] = 0.0;
        for (int i = 1; i < n; i++) {
            double dx = d[2 * (first + i)] - d[2 * (first + i - 1)];
            double dy = d[2 * (first + i) + 1] - d[2 * (first + i - 1) + 1];
            u[i] = u[i - 1] + Math.hypot(dx, dy);
        }
        double total = u[n - 1];
        if (total > 1e-9) {
            for (int i = 1; i < n; i++) u[i] /= total;
        } else {
            for (int i = 1; i < n; i++) u[i] = (double) i / (n - 1);
        }
        return u;
    }

    private static double[] evalCubic(double[] b, double t) {
        double mt = 1.0 - t;
        double x = mt * mt * mt * b[0] + 3 * mt * mt * t * b[2] + 3 * mt * t * t * b[4] + t * t * t * b[6];
        double y = mt * mt * mt * b[1] + 3 * mt * mt * t * b[3] + 3 * mt * t * t * b[5] + t * t * t * b[7];
        return new double[]{x, y};
    }

    private static double[] leftTangent(double[] d, int first, int last) {
        int k = Math.min(last, first + Math.max(1, Math.min(3, (last - first) / 3)));
        return unitVec(d[2 * k] - d[2 * first], d[2 * k + 1] - d[2 * first + 1]);
    }

    private static double[] rightTangent(double[] d, int first, int last) {
        int k = Math.max(first, last - Math.max(1, Math.min(3, (last - first) / 3)));
        return unitVec(d[2 * k] - d[2 * last], d[2 * k + 1] - d[2 * last + 1]);
    }

    private static double[] centerTangent(double[] d, int idx) {
        int p = Math.max(0, idx - 1);
        int q = Math.min(d.length / 2 - 1, idx + 1);
        return unitVec(d[2 * q] - d[2 * p], d[2 * q + 1] - d[2 * p + 1]);
    }

    private static double[] unitVec(double x, double y) {
        double len = Math.hypot(x, y);
        return len > 1e-9 ? new double[]{x / len, y / len} : new double[]{1.0, 0.0};
    }

    private static double maxPerpDist(double[] d, int first, int last) {
        double ax = d[2 * first], ay = d[2 * first + 1];
        double bx = d[2 * last], by = d[2 * last + 1];
        double dx = bx - ax, dy = by - ay;
        double lenSq = dx * dx + dy * dy;
        double maxD = 0.0;
        for (int i = first + 1; i < last; i++) {
            double px = d[2 * i], py = d[2 * i + 1];
            double dist;
            if (lenSq < 1e-9) {
                dist = Math.hypot(px - ax, py - ay);
            } else {
                double t = Math.max(0.0, Math.min(1.0, ((px - ax) * dx + (py - ay) * dy) / lenSq));
                dist = Math.hypot(px - (ax + t * dx), py - (ay + t * dy));
            }
            if (dist > maxD) maxD = dist;
        }
        return maxD;
    }

    private static String fmt4(double v) {
        double r = Math.round(v * 10000.0) / 10000.0;
        if (r == 0.0) return "0";
        if (Math.abs(r - Math.rint(r)) < 1e-6) return Long.toString(Math.round(r));
        return Double.toString(r);
    }

    /** Serializes normalized contours into a compact text format for legacy .vec files. */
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
            if (line.isEmpty() || line.startsWith("#")) continue;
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
}
