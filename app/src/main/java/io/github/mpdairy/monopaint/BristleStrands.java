package io.github.mpdairy.monopaint;

import java.util.Arrays;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Stroke-following multi-bristle strand rasterizer.
 *
 * Each stroke starts with a fresh random arrangement of bristle tufts across the brush
 * cross-section. As the pen moves, each strand flows smoothly along the movement direction
 * as a continuous tapered capsule directly into a reusable alpha mask (avoiding per-dab
 * Bitmap/Canvas/getPixels round-trips and per-pixel noise hashing).
 */
final class BristleStrands {
    private static final AtomicInteger SEED_COUNTER = new AtomicInteger(1);
    private static final float MAX_CHUNK = 32f;
    private static final float MIN_MOVE_FOR_DIR = 1.0f;

    /** Produces a fresh non-repeating seed for each user stroke. */
    static int nextStrokeSeed() {
        long t = System.nanoTime();
        int n = SEED_COUNTER.getAndIncrement();
        int h = (int) (t ^ (t >>> 32)) ^ (n * 0x9e3779b9);
        h ^= h >>> 16;
        h *= 0x45d9f3b;
        h ^= h >>> 16;
        return h;
    }

    /** Receives each rasterized chunk mask in document coordinates. */
    interface MaskSink {
        void commit(int[] mask, int stride, int left, int top, int width, int height,
                    float pressure, float travelDistance, float averageRadius);
    }

    private final ToolSettings settings;
    private final int docWidth, docHeight;
    private final boolean smooth;
    private final BrushCatalog.DryMode dryMode;
    private final float amount;
    private final int seed;
    private final int grainOffX, grainOffY;
    private final PaperTexture.Config pageTexture;

    // Pre-allocated per-strand geometry & state (zero allocations during sample()).
    private final int count;
    private final float[] u;            // Normalized cross-section coordinate in [-1, 1]
    private final float[] baseHalf;     // Base normalized half-width relative to spanN
    private final float[] skipBias;     // Individual strand dryness bias
    private final float[] dryPhase;     // Longitudinal dry-brush phase
    private final float[] dryFreq;      // Longitudinal dry-brush frequency
    private final float[] wanderPhase;  // Subtle lateral drift phase
    private final float[] prevSX, prevSY, prevSR;
    private final float[] currSX, currSY, currSR;
    private final boolean[] prevActive, currActive;

    // Reusable chunk mask buffer.
    private int[] buffer = new int[0];

    // Stroke kinematics.
    private boolean hasStart, hasDirection;
    private float startX, startY, startRadius, startAngle, startPressure;
    private float prevX, prevY, prevRadius, prevAngle, prevPressure;
    private float tx, ty;   // Smoothed movement tangent
    private float nx, ny;   // Continuous cross-section normal (avoids bowtie flips on reversal)
    private float arcLength;
    private float speedFactor;

    BristleStrands(ToolSettings settings, int docWidth, int docHeight, boolean smooth, int seed) {
        this(settings, docWidth, docHeight, smooth, seed, PaperTexture.Config.NONE, BrushCatalog.DryMode.BRISTLE);
    }

    BristleStrands(ToolSettings settings, int docWidth, int docHeight, boolean smooth, int seed,
                   PaperTexture.Config pageTexture) {
        this(settings, docWidth, docHeight, smooth, seed, pageTexture, BrushCatalog.DryMode.BRISTLE);
    }

    BristleStrands(ToolSettings settings, int docWidth, int docHeight, boolean smooth, int seed,
                   PaperTexture.Config pageTexture, BrushCatalog.DryMode dryMode) {
        this.settings = settings;
        this.docWidth = docWidth;
        this.docHeight = docHeight;
        this.smooth = smooth;
        this.dryMode = dryMode == null ? BrushCatalog.DryMode.BRISTLE : dryMode;
        int raw = this.dryMode == BrushCatalog.DryMode.BRISTLE
                ? settings.bristles : Math.min(DryNibTexture.MAX_DRYNESS, settings.bristles);
        this.amount = Math.max(0f, Math.min(1f, raw / 100f));
        this.seed = seed;
        this.grainOffX = seed & 255;
        this.grainOffY = (seed >>> 8) & 255;
        this.pageTexture = pageTexture == null ? PaperTexture.Config.NONE : pageTexture;

        int maxWidth = Math.max(4, settings.maximum);
        this.count = this.dryMode == BrushCatalog.DryMode.BRISTLE
                ? Math.max(7, Math.min(32, Math.round(maxWidth * 0.28f) + 4))
                : Math.max(9, Math.min(36, Math.round(maxWidth * 0.38f) + 5));

        this.u = new float[count];
        this.baseHalf = new float[count];
        this.skipBias = new float[count];
        this.dryPhase = new float[count];
        this.dryFreq = new float[count];
        this.wanderPhase = new float[count];
        this.prevSX = new float[count];
        this.prevSY = new float[count];
        this.prevSR = new float[count];
        this.currSX = new float[count];
        this.currSY = new float[count];
        this.currSR = new float[count];
        this.prevActive = new boolean[count];
        this.currActive = new boolean[count];

        initStrands(maxWidth);
    }

    private void initStrands(int maxWidth) {
        boolean isBristle = dryMode == BrushCatalog.DryMode.BRISTLE;
        boolean isFelt = dryMode == BrushCatalog.DryMode.DRY_FELT;
        // Build random clump attractors for bristles; felt/dry nib fibers stay straight and un-clumped.
        int clumps = Math.max(3, count / 5);
        float[] attractors = isBristle ? new float[clumps] : null;
        if (isBristle) {
            for (int c = 0; c < clumps; c++) {
                attractors[c] = -0.88f + 1.76f * ((c + 0.15f + 0.7f * rand(c, 11)) / clumps);
            }
        }

        float step = 1.92f / count;
        float clumpPull = isBristle ? (0.16f + 0.20f * amount) : 0f;
        float widthScale = isBristle
                ? (1.45f - 1.02f * (float) Math.pow(amount, 0.82))
                : (1.55f - 0.90f * (float) Math.pow(amount, 0.85));
        float lengthScale = isBristle
                ? Math.max(14f, maxWidth * 0.9f)
                : Math.max(16f, maxWidth * 0.75f);

        for (int i = 0; i < count; i++) {
            float jitterScale = isBristle ? 0.85f : 0.45f;
            float pos = -0.96f + (i + 0.5f) * step + (rand(i, 1) - 0.5f) * step * jitterScale;
            if (isBristle) {
                float nearest = attractors[0];
                float bestDist = Math.abs(pos - nearest);
                for (int c = 1; c < clumps; c++) {
                    float d = Math.abs(pos - attractors[c]);
                    if (d < bestDist) { bestDist = d; nearest = attractors[c]; }
                }
                pos += (nearest - pos) * clumpPull * (0.4f + 0.6f * rand(i, 2));
            }
            pos = Math.max(-0.98f, Math.min(0.98f, pos));
            u[i] = pos;

            // Vary strand width organically (bristles vary widely; felt/dry-nib fibers are finer and tighter).
            float sizeJitter = isBristle ? (0.50f + 0.85f * rand(i, 3)) : (0.72f + 0.42f * rand(i, 3));
            float edgeTaper = settings.head == ToolSettings.Head.ROUND ? (1f - 0.25f * pos * pos)
                    : settings.head == ToolSettings.Head.FILBERT ? (1f - 0.15f * pos * pos) : 1f;
            baseHalf[i] = (1.0f / count) * widthScale * sizeJitter * edgeTaper;

            if (isBristle) {
                // Outer hairs fray and dry slightly faster than core hairs.
                skipBias[i] = rand(i, 4) + 0.28f * pos * pos;
            } else if (isFelt) {
                // Drying felt/chisel markers starve in the middle while outer edges still catch ink.
                float absP = Math.abs(pos);
                float edgeBonus = absP > 0.72f ? -0.26f * ((absP - 0.72f) / 0.28f) : 0f;
                skipBias[i] = rand(i, 4) * 0.85f + edgeBonus;
            } else {
                // Broad dry ink nibs starve evenly across the nib with crisp longitudinal skips.
                skipBias[i] = rand(i, 4) * 0.90f;
            }
            dryPhase[i] = rand(i, 5) * 512f;
            dryFreq[i] = (0.65f + 1.15f * rand(i, 6)) / lengthScale;
            wanderPhase[i] = rand(i, 7) * 512f;
        }
    }

    /** Advances the bristle stroke to a new sample position. */
    void sample(float x, float y, float radius, float headAngle, float pressure, MaskSink sink) {
        if (!hasStart) {
            startX = prevX = x;
            startY = prevY = y;
            startRadius = prevRadius = radius;
            startAngle = prevAngle = headAngle;
            startPressure = prevPressure = pressure;
            hasStart = true;
            return;
        }

        float dx = x - prevX, dy = y - prevY;
        float dist = (float) Math.hypot(dx, dy);

        if (!hasDirection) {
            float fromStartX = x - startX, fromStartY = y - startY;
            float fromStart = (float) Math.hypot(fromStartX, fromStartY);
            if (fromStart < MIN_MOVE_FOR_DIR) {
                // Keep updating latest sample until we have a dependable initial heading.
                prevX = x; prevY = y; prevRadius = radius; prevAngle = headAngle; prevPressure = pressure;
                return;
            }
            tx = fromStartX / fromStart;
            ty = fromStartY / fromStart;
            nx = -ty;
            ny = tx;
            hasDirection = true;
            arcLength = 0f;
            speedFactor = 0f;
            placeStrands(startX, startY, startRadius, startAngle, arcLength, startPressure, prevSX, prevSY, prevSR, prevActive);
            // Draw from the true landing point to the current point.
            prevX = startX; prevY = startY; prevRadius = startRadius; prevAngle = startAngle; prevPressure = startPressure;
            dx = x - prevX; dy = y - prevY;
            dist = fromStart;
        }

        if (dist < 0.15f) {
            // Stationary pressure/tilt adjustment: keep state current without smearing.
            prevRadius = radius; prevAngle = headAngle; prevPressure = pressure;
            return;
        }

        float targetSpeed = Math.max(0f, Math.min(1f, (dist - 2.0f) / 22.0f));
        speedFactor += (targetSpeed - speedFactor) * 0.35f;

        float angleTurn = BrushDirection.delta(prevAngle, headAngle);
        int chunks = Math.max(1, (int) Math.ceil(dist / MAX_CHUNK));
        float chunkDist = dist / chunks;
        float ux = dx / dist, uy = dy / dist;

        for (int c = 1; c <= chunks; c++) {
            float f = (float) c / chunks;
            float cx = prevX + dx * f;
            float cy = prevY + dy * f;
            float cr = prevRadius + (radius - prevRadius) * f;
            float ca = prevAngle + angleTurn * f;
            float cp = prevPressure + (pressure - prevPressure) * f;
            float prevR = prevRadius + (radius - prevRadius) * ((c - 1f) / chunks);

            advanceTangent(ux, uy, chunkDist, cr);
            arcLength += chunkDist;

            placeStrands(cx, cy, cr, ca, arcLength, cp, currSX, currSY, currSR, currActive);
            rasterizeChunk(cp, chunkDist, (prevR + cr) * 0.5f, sink);
            copyCurrentToPrevious();
        }

        prevX = x;
        prevY = y;
        prevRadius = radius;
        prevAngle = headAngle;
        prevPressure = pressure;
    }

    /** Stamps a bristle tap if the pen was lifted without ever moving. */
    void finish(MaskSink sink) {
        if (!hasStart || hasDirection) return;
        // Fallback direction perpendicular to the brush head angle.
        double rad = Math.toRadians(startAngle);
        nx = (float) Math.cos(rad);
        ny = (float) Math.sin(rad);
        tx = ny;
        ty = -nx;
        hasDirection = true;
        float tapRadius = Math.max(startRadius, prevRadius);
        float tapPressure = Math.max(startPressure, prevPressure);
        placeStrands(startX, startY, tapRadius, startAngle, 0f, tapPressure, prevSX, prevSY, prevSR, prevActive);
        System.arraycopy(prevSX, 0, currSX, 0, count);
        System.arraycopy(prevSY, 0, currSY, 0, count);
        System.arraycopy(prevSR, 0, currSR, 0, count);
        System.arraycopy(prevActive, 0, currActive, 0, count);
        rasterizeChunk(Math.max(startPressure, prevPressure), 0f, tapRadius, sink);
    }

    /**
     * Smoothly steers tangent T toward motion (ux, uy) and keeps normal N continuous
     * across hairpin reversals so bristles don't cross through the center in a bowtie twist.
     */
    private void advanceTangent(float ux, float uy, float segDist, float radius) {
        float dot = tx * ux + ty * uy;
        if (dot < -0.35f) {
            // Sharp reversal (>~110 deg): adopt new heading immediately, keeping N on the same side.
            tx = ux;
            ty = uy;
        } else {
            float smoothDist = Math.max(4f, radius * 0.32f);
            float blend = 1f - (float) Math.exp(-segDist / smoothDist);
            float bx = tx + (ux - tx) * blend;
            float by = ty + (uy - ty) * blend;
            float len = (float) Math.hypot(bx, by);
            if (len > 1e-4f) {
                tx = bx / len;
                ty = by / len;
            } else {
                tx = ux;
                ty = uy;
            }
        }
        // Choose the perpendicular to T that agrees with previous N so left stays left.
        float candNx = -ty, candNy = tx;
        if (candNx * nx + candNy * ny < 0f) {
            candNx = -candNx;
            candNy = -candNy;
        }
        nx = candNx;
        ny = candNy;
    }

    /** Cross-section half-width projected perpendicular to movement direction N. */
    private float projectedSpan(float radius, float headAngleDeg) {
        if (settings.head == ToolSettings.Head.ROUND) return radius;
        double rad = Math.toRadians(headAngleDeg);
        float hx = (float) Math.cos(rad), hy = (float) Math.sin(rad);
        float cosA = Math.abs(hx * nx + hy * ny);
        float sinA = Math.abs(-hy * nx + hx * ny);
        if (settings.head == ToolSettings.Head.FLAT) {
            float minor = Math.max(0.5f, settings.flatHeight(radius * 2f) * 0.5f);
            return radius * cosA + minor * sinA;
        }
        float minor = Math.max(0.75f, radius * settings.headAspectRatio());
        return (float) Math.hypot(radius * cosA, minor * sinA);
    }

    private void placeStrands(float cx, float cy, float radius, float headAngle, float s, float pressure,
                              float[] outX, float[] outY, float[] outR, boolean[] outActive) {
        float span = projectedSpan(radius, headAngle);
        float p = Math.max(0f, Math.min(1f, Float.isFinite(pressure) ? pressure : 0.5f));
        boolean isBristle = dryMode == BrushCatalog.DryMode.BRISTLE;
        // Speed increases dry breakup; firmer pressure pushes more fibers/hairs into contact.
        float baseSkip = isBristle
                ? Math.max(0f, (amount - 0.18f) * 0.72f) - 0.14f + speedFactor * 0.20f * amount - p * 0.12f * amount
                : Math.max(0f, (amount - 0.05f) * 0.88f) - 0.06f + speedFactor * 0.26f * amount - p * 0.16f * amount;
        float distFray = isBristle ? Math.min(0.18f, s / 900f) * amount : 0f;
        // Very narrow tips keep core hairs active so light strokes don't disappear.
        boolean tinyTip = span < 2.2f;

        for (int i = 0; i < count; i++) {
            float wander = isBristle
                    ? (valueNoise1D(s * 0.014f + wanderPhase[i], seed ^ 0x1357) - 0.5f) * 0.06f * amount
                    : 0f;
            float uEff = Math.max(-1f, Math.min(1f, u[i] + wander));
            outX[i] = cx + nx * (uEff * span);
            outY[i] = cy + ny * (uEff * span);

            float n1 = valueNoise1D(s * dryFreq[i] + dryPhase[i], seed ^ (i * 0x45d9f3b));
            float n2 = valueNoise1D(s * dryFreq[i] * 0.35f + dryPhase[i] * 1.7f, seed ^ 0x7b1d);
            float wetness = 0.65f * n1 + 0.35f * n2;
            float threshold = baseSkip + skipBias[i] * amount * (isBristle ? 0.36f : 0.42f) + distFray * u[i] * u[i];

            // Keep the innermost hair anchored on hairline tips.
            if (tinyTip && Math.abs(u[i]) < 0.20f) threshold = Math.min(threshold, 0.35f);

            if (wetness <= threshold) {
                outActive[i] = false;
                outR[i] = 0f;
            } else {
                outActive[i] = true;
                float taper = Math.min(1f, (wetness - threshold) / 0.18f);
                float widthMod = 0.75f + 0.38f * n1;
                float r = baseHalf[i] * span * widthMod * taper;
                // Keep active hairs wide enough to cover at least one pixel center (sqrt(2)/2 ≈ 0.71) when crisp.
                float floor = (smooth ? 0.55f : 0.72f) * taper;
                outR[i] = Math.max(floor, r);
            }
        }
    }

    private void rasterizeChunk(float pressure, float travelDist, float avgRadius, MaskSink sink) {
        float minX = Float.POSITIVE_INFINITY, minY = Float.POSITIVE_INFINITY;
        float maxX = Float.NEGATIVE_INFINITY, maxY = Float.NEGATIVE_INFINITY;
        float pad = smooth ? 1.0f : 0.5f;
        boolean any = false;

        for (int i = 0; i < count; i++) {
            if (!prevActive[i] && !currActive[i]) continue;
            float r = Math.max(prevSR[i], currSR[i]) + pad;
            float x0 = prevSX[i], y0 = prevSY[i], x1 = currSX[i], y1 = currSY[i];
            minX = Math.min(minX, Math.min(x0, x1) - r);
            minY = Math.min(minY, Math.min(y0, y1) - r);
            maxX = Math.max(maxX, Math.max(x0, x1) + r);
            maxY = Math.max(maxY, Math.max(y0, y1) + r);
            any = true;
        }
        if (!any) return;

        int left = Math.max(0, (int) Math.floor(minX));
        int top = Math.max(0, (int) Math.floor(minY));
        int right = Math.min(docWidth, (int) Math.ceil(maxX));
        int bottom = Math.min(docHeight, (int) Math.ceil(maxY));
        int w = right - left, h = bottom - top;
        if (w <= 0 || h <= 0) return;

        int area = w * h;
        if (buffer.length < area) buffer = new int[area];
        Arrays.fill(buffer, 0, area, 0);

        for (int i = 0; i < count; i++) {
            boolean pA = prevActive[i], cA = currActive[i];
            if (!pA && !cA) continue;
            float r0 = pA ? prevSR[i] : 0f;
            float r1 = cA ? currSR[i] : 0f;
            rasterizeCapsule(left, top, w, h, prevSX[i], prevSY[i], r0, currSX[i], currSY[i], r1);
        }

        // Crisp paper-valley dry skipping on higher dryness/bristle settings and fast strokes.
        // Uses a per-stroke grain offset on smooth pages so repeated passes always fill in.
        if (amount > 0.25f) {
            float p = Math.max(0f, Math.min(1f, Float.isFinite(pressure) ? pressure : 0.5f));
            float valleyThresh = (amount - 0.25f) * (0.24f + 0.24f * speedFactor) * (1f - 0.45f * p);
            if (valleyThresh > 0.02f) {
                boolean usePage = pageTexture.isActive();
                float soft = 0.14f, invSoft = 1f / soft;
                for (int row = 0; row < h; row++) {
                    int py = top + row;
                    int rowBase = row * w;
                    for (int col = 0; col < w; col++) {
                        int idx = rowBase + col;
                        int a = buffer[idx] >>> 24;
                        if (a == 0) continue;
                        float hVal = usePage ? pageTexture.height(left + col, py)
                                : DryNibTexture.coarseGrain(left + col + grainOffX, py + grainOffY);
                        float keep = (hVal - valleyThresh + soft) * invSoft;
                        if (keep <= 0f) buffer[idx] = 0;
                        else if (keep < 1f) buffer[idx] = Math.round(a * keep) << 24;
                    }
                }
            }
        }

        sink.commit(buffer, w, left, top, w, h, pressure, travelDist, avgRadius);
    }

    /** Tight scanline-interval rasterizer for one tapered capsule into {@link #buffer}. */
    private void rasterizeCapsule(int left, int top, int w, int h,
                                  float x0, float y0, float r0, float x1, float y1, float r1) {
        float maxR = Math.max(r0, r1);
        if (maxR <= 0f) return;
        float aaPad = smooth ? 0.5f : 0f;
        float effMaxR = maxR + aaPad;

        int rowMin = Math.max(0, (int) Math.floor(Math.min(y0, y1) - effMaxR) - top);
        int rowMax = Math.min(h - 1, (int) Math.ceil(Math.max(y0, y1) + effMaxR) - top);
        if (rowMin > rowMax) return;

        float dx = x1 - x0, dy = y1 - y0;
        float lenSq = dx * dx + dy * dy;
        float invLenSq = lenSq > 1e-6f ? 1f / lenSq : 0f;
        float dr = r1 - r0;
        boolean nearlyHorizontal = Math.abs(dy) < 1e-4f;
        float horizMinX = Math.min(x0, x1) - effMaxR;
        float horizMaxX = Math.max(x0, x1) + effMaxR;

        for (int row = rowMin; row <= rowMax; row++) {
            float py = top + row + 0.5f;
            float xMin, xMax;
            if (nearlyHorizontal) {
                xMin = horizMinX;
                xMax = horizMaxX;
            } else {
                float tA = (py - y0 - effMaxR) / dy;
                float tB = (py - y0 + effMaxR) / dy;
                float tLo = Math.max(0f, Math.min(tA, tB));
                float tHi = Math.min(1f, Math.max(tA, tB));
                if (tLo > tHi) continue;
                float xA = x0 + dx * tLo;
                float xB = x0 + dx * tHi;
                xMin = Math.min(xA, xB) - effMaxR;
                xMax = Math.max(xA, xB) + effMaxR;
            }

            int colMin = Math.max(0, (int) Math.floor(xMin) - left);
            int colMax = Math.min(w - 1, (int) Math.ceil(xMax) - left);
            int rowBase = row * w;

            for (int col = colMin; col <= colMax; col++) {
                int idx = rowBase + col;
                if (!smooth && buffer[idx] == 0xFF000000) continue;

                float px = left + col + 0.5f;
                float t = invLenSq == 0f ? 0f : ((px - x0) * dx + (py - y0) * dy) * invLenSq;
                if (t < 0f) t = 0f;
                else if (t > 1f) t = 1f;

                float r = r0 + dr * t;
                if (r <= 0f) continue;

                float ex = px - (x0 + dx * t);
                float ey = py - (y0 + dy * t);
                float d2 = ex * ex + ey * ey;

                if (!smooth) {
                    if (d2 <= r * r) buffer[idx] = 0xFF000000;
                } else {
                    float outer = r + 0.5f;
                    if (d2 >= outer * outer) continue;
                    float inner = r - 0.5f;
                    int a;
                    if (inner > 0f && d2 <= inner * inner) {
                        a = 255;
                    } else {
                        a = Math.round((outer - (float) Math.sqrt(d2)) * 255f);
                        if (a <= 0) continue;
                        if (a > 255) a = 255;
                    }
                    int prev = buffer[idx] >>> 24;
                    if (a > prev) buffer[idx] = a << 24;
                }
            }
        }
    }

    private void copyCurrentToPrevious() {
        System.arraycopy(currSX, 0, prevSX, 0, count);
        System.arraycopy(currSY, 0, prevSY, 0, count);
        System.arraycopy(currSR, 0, prevSR, 0, count);
        System.arraycopy(currActive, 0, prevActive, 0, count);
    }

    private float rand(int x, int y) {
        return hash(x, y, seed);
    }

    private static float valueNoise1D(float v, int seed) {
        int i = (int) Math.floor(v);
        float t = v - i;
        t = t * t * (3f - 2f * t);
        float a = hash(i, 0, seed);
        float b = hash(i + 1, 0, seed);
        return a + (b - a) * t;
    }

    private static float hash(int x, int y, int seed) {
        int h = x * 0x1f123bb5 + y * 0x05491333 + seed;
        h ^= h >>> 16;
        h *= 0x45d9f3b;
        h ^= h >>> 16;
        return (h & 65535) / 65536f;
    }
}
