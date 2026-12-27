package io.github.mpdairy.monopaint;

/**
 * Pure-Java dry-nib and dry-felt ink starvation shader for non-bristle brushes
 * (pens, fineliners, markers, highlighters).
 *
 * <p>Preserves the tool's true solid nib silhouette while breaking up coverage using
 * crisp paper-tooth skipping, stroke speed sensitivity, pressure recovery, and
 * (for felt/chisel markers) fine felt-fiber streaks with subtle edge ink catch.
 */
final class DryNibTexture {
    static final int MAX_DRYNESS = 80;
    private static final int TILE = 256, MASK = TILE - 1;
    private static final int FELT_SAMPLES = 32;

    private static byte[] fineTile;
    private static byte[] coarseTile;

    private final BrushCatalog.DryMode mode;
    private final ToolSettings settings;
    private final float dryness;
    private final int seed;
    private final int grainOffX, grainOffY;
    private final float[] feltProfile;

    private boolean hasPrev;
    private float prevX, prevY;
    private float segX, segY;
    private float tx = 1f, ty = 0f;
    private float nx = 0f, ny = 1f;
    private float span = 8f;
    private float arcLength;
    private float speedFactor;

    DryNibTexture(BrushCatalog.DryMode mode, ToolSettings settings, int seed) {
        this.mode = mode == null ? BrushCatalog.DryMode.DRY_NIB : mode;
        this.settings = settings;
        this.dryness = Math.max(0f, Math.min(MAX_DRYNESS, settings.bristles)) / 100f;
        this.seed = seed;
        this.grainOffX = seed & MASK;
        this.grainOffY = (seed >>> 8) & MASK;
        if (this.mode == BrushCatalog.DryMode.DRY_FELT) {
            this.feltProfile = new float[FELT_SAMPLES];
            initFeltProfile();
        } else {
            this.feltProfile = null;
        }
    }

    private void initFeltProfile() {
        // High-frequency straight felt-fiber profile across the nib cross-section [-1, 1].
        for (int i = 0; i < FELT_SAMPLES; i++) {
            float a = hash(i, 1, seed) - 0.5f;
            float b = hash(i * 2 + 1, 2, seed) - 0.5f;
            feltProfile[i] = (0.65f * a + 0.35f * b) * 0.26f;
        }
    }

    /** Updates stroke speed, arc length, and cross-section frame from a new sample point. */
    void advanceSample(float x, float y, float radius, float angleDeg) {
        if (!hasPrev) {
            hasPrev = true;
            prevX = segX = x;
            prevY = segY = y;
            double rad = Math.toRadians(angleDeg);
            nx = (float) Math.cos(rad);
            ny = (float) Math.sin(rad);
            tx = ny;
            ty = -nx;
            span = Math.max(1f, projectedSpan(radius, angleDeg));
            return;
        }
        float dx = x - prevX, dy = y - prevY;
        float dist = (float) Math.hypot(dx, dy);
        // On ~240 Hz digitizers and previews: <=1.5 px/sample is slow, >=22 px/sample is fast.
        float targetSpeed = clamp01((dist - 1.5f) / 20.5f);
        speedFactor += (targetSpeed - speedFactor) * 0.35f;
        arcLength += dist;
        if (dist >= 0.5f) {
            float ux = dx / dist, uy = dy / dist;
            float blend = Math.min(1f, dist / Math.max(4f, radius * 0.4f));
            float bx = tx + (ux - tx) * blend;
            float by = ty + (uy - ty) * blend;
            float len = (float) Math.hypot(bx, by);
            if (len > 1e-4f) {
                tx = bx / len;
                ty = by / len;
            }
            float candNx = -ty, candNy = tx;
            if (candNx * nx + candNy * ny < 0f) {
                candNx = -candNx;
                candNy = -candNy;
            }
            nx = candNx;
            ny = candNy;
        }
        segX = (prevX + x) * 0.5f;
        segY = (prevY + y) * 0.5f;
        span = Math.max(1f, projectedSpan(radius, angleDeg));
        prevX = x;
        prevY = y;
    }

    /** Updates local segment center and nib span for an individual dab or chunk. */
    void setSegment(float x, float y, float radius, float angleDeg) {
        segX = x;
        segY = y;
        span = Math.max(1f, projectedSpan(radius, angleDeg));
    }

    float speedFactor() { return speedFactor; }

    /** Applies dry-nib or dry-felt ink starvation directly to an alpha mask buffer in-place. */
    void apply(int[] maskBuf, int stride, int left, int top, int w, int h,
               float pressure, PaperTexture.Config pageTexture, byte[] hits) {
        if (dryness <= 0f) return;
        float p = clamp01(Float.isFinite(pressure) ? pressure : 0.5f);
        boolean usePageTexture = pageTexture != null && pageTexture.isActive();
        byte[] grain = usePageTexture ? null : fineTile();

        // Speed increases starvation; firmer pressure squeezes more ink into paper valleys.
        float baseThresh = dryness * (0.70f + 0.28f * speedFactor - 0.20f * p);
        boolean isFelt = mode == BrushCatalog.DryMode.DRY_FELT;
        float invSpan = 1f / Math.max(1f, span);
        float soft = 0.14f;
        float invSoft = 1f / soft;

        for (int row = 0; row < h; row++) {
            int py = top + row;
            int rowBase = row * stride;
            int gy = ((py + grainOffY) & MASK) * TILE;
            float dy = py + 0.5f - segY;
            for (int col = 0; col < w; col++) {
                int i = rowBase + col;
                int a = maskBuf[i] >>> 24;
                if (a == 0) continue;

                int px = left + col;
                float height = usePageTexture
                        ? pageTexture.height(px, py)
                        : (grain[gy + ((px + grainOffX) & MASK)] & 255) / 255f;

                float thresh = baseThresh;
                if (isFelt) {
                    float dx = px + 0.5f - segX;
                    float u = (dx * nx + dy * ny) * invSpan;
                    if (u < -1f) u = -1f;
                    else if (u > 1f) u = 1f;
                    float absU = Math.abs(u);
                    float edgeCatch = absU > 0.72f ? 0.13f * dryness * ((absU - 0.72f) / 0.28f) : 0f;
                    thresh += sampleFelt(u) * dryness - edgeCatch;
                } else {
                    // Longitudinal ink-flow sputtering along the stroke (fresh per stroke so re-tracing fills in).
                    float dx = px + 0.5f - segX;
                    float sAlong = arcLength + dx * tx + dy * ty;
                    float flow = 0.65f * valueNoise1D(sAlong * 0.055f, seed ^ 0x51a7)
                            + 0.35f * valueNoise1D(sAlong * 0.14f, seed ^ 0x3c91);
                    thresh += (0.5f - flow) * 0.48f * dryness;
                }

                float keep = (height - thresh + soft) * invSoft;
                if (keep <= 0f) {
                    maskBuf[i] = 0;
                    if (hits != null) hits[i] = 0;
                } else if (keep < 1f) {
                    int out = Math.round(a * keep);
                    maskBuf[i] = out << 24;
                    if (hits != null && out == 0) hits[i] = 0;
                }
            }
        }
    }

    private float sampleFelt(float u) {
        float pos = (u + 1f) * 0.5f * (FELT_SAMPLES - 1);
        int i0 = (int) pos;
        if (i0 < 0) return feltProfile[0];
        if (i0 >= FELT_SAMPLES - 1) return feltProfile[FELT_SAMPLES - 1];
        float f = pos - i0;
        return feltProfile[i0] + (feltProfile[i0 + 1] - feltProfile[i0]) * f;
    }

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

    /** Seamless fine paper-tooth heightmap (0..1) for dry nibs and markers on smooth pages. */
    static float fineGrain(int x, int y) {
        byte[] tile = fineTile();
        return (tile[((y & MASK) * TILE) + (x & MASK)] & 255) / 255f;
    }

    /** Seamless medium-scale paper-valley heightmap (0..1) for dry-brush bristle skipping. */
    static float coarseGrain(int x, int y) {
        byte[] tile = coarseTile();
        return (tile[((y & MASK) * TILE) + (x & MASK)] & 255) / 255f;
    }

    private static byte[] fineTile() {
        byte[] cached = fineTile;
        if (cached != null) return cached;
        byte[] built = generateTile(true);
        fineTile = built;
        return built;
    }

    private static byte[] coarseTile() {
        byte[] cached = coarseTile;
        if (cached != null) return cached;
        byte[] built = generateTile(false);
        coarseTile = built;
        return built;
    }

    private static byte[] generateTile(boolean fine) {
        float[] raw = new float[TILE * TILE];
        float min = Float.MAX_VALUE, max = -Float.MAX_VALUE;
        for (int y = 0; y < TILE; y++) {
            for (int x = 0; x < TILE; x++) {
                float v = fine
                        ? 0.45f * fbm(x, y, 32, 0x2a1d)
                        + 0.35f * fbm(x, y, 64, 0x5c3e)
                        + 0.20f * fbm(x, y, 128, 0x7f19)
                        : 0.55f * fbm(x, y, 16, 0x3b71)
                        + 0.30f * fbm(x, y, 32, 0x6d93)
                        + 0.15f * fbm(x, y, 64, 0x91b5);
                raw[y * TILE + x] = v;
                if (v < min) min = v;
                if (v > max) max = v;
            }
        }
        byte[] data = new byte[TILE * TILE];
        float range = Math.max(1e-5f, max - min);
        for (int i = 0; i < raw.length; i++) {
            float n = (raw[i] - min) / range;
            data[i] = (byte) Math.round(clamp01(n) * 255f);
        }
        return data;
    }

    private static float fbm(int x, int y, int period, int seed) {
        float fx = (x / (float) TILE) * period;
        float fy = (y / (float) TILE) * period;
        int x0 = (int) Math.floor(fx);
        int y0 = (int) Math.floor(fy);
        float sx = fx - x0;
        float sy = fy - y0;
        sx = sx * sx * (3f - 2f * sx);
        sy = sy * sy * (3f - 2f * sy);
        int x1 = (x0 + 1) % period;
        int y1 = (y0 + 1) % period;
        x0 = Math.floorMod(x0, period);
        y0 = Math.floorMod(y0, period);
        float a = hash(x0, y0, seed);
        float b = hash(x1, y0, seed);
        float c = hash(x0, y1, seed);
        float d = hash(x1, y1, seed);
        float top = a + (b - a) * sx;
        float bot = c + (d - c) * sx;
        return top + (bot - top) * sy;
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

    private static float clamp01(float v) {
        return v < 0f ? 0f : Math.min(1f, v);
    }
}
