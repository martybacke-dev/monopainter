package io.github.mpdairy.monopaint;

import java.util.Arrays;

/**
 * Shared library of seamlessly tileable 256 × 256 grayscale textures tuned for
 * crisp monochrome e-ink rendering. Used by the Texture brush, Tone Shader,
 * Paint Bucket (Fill), and optionally any standard Brush, Pencil, or Airbrush.
 * Pure Java so host unit checks run without Android.
 */
final class TextureLibrary {
    static final int TILE = 256;
    static final int MASK = TILE - 1;
    static final int MIN_SCALE = 25;
    static final int MAX_SCALE = 250;
    static final int DEFAULT_SCALE = 100;
    static final int DEFAULT_STRENGTH = 75;

    /**
     * Curated e-ink texture presets. Ordinals are stored in {@link ToolLibrary};
     * append new textures only and never reorder existing constants.
     */
    enum Texture {
        NONE("None"),
        FINE_TOOTH("Fine Tooth"),
        LINEN("Linen Weave"),
        BURLAP("Burlap Canvas"),
        TWILL("Diagonal Twill"),
        POLKA_DOTS("Polka Dots"),
        LARGE_DOTS("Bold Dots"),
        CHECKER("Checkerboard"),
        GRAPH_GRID("Graph Grid"),
        ISOMETRIC("Isometric Grid"),
        STARS("Scattered Stars"),
        VERTICAL_RIBS("Vertical Stripes"),
        HORIZONTAL_RIBS("Horizontal Stripes"),
        BRICK("Brick Wall"),
        STACKED_STONE("Stacked Slate"),
        CRACKLE("Crackle Mosaic"),
        WOOD_PLANKS("Wood Planks"),
        TREE_BARK("Tree Bark"),
        CRUMPLED_PAPER("Crumpled Paper"),
        STONE_STUCCO("Rough Stucco"),
        GRAVEL("Pebbles & Gravel"),
        WATERCOLOR_BLOOM("Cloud Mottle"),
        CAMO("Organic Blotches"),
        CHEVRON("Bold Chevron"),
        SAND_GRAIN("Fine Stipple Grain");

        final String label;

        Texture(String label) {
            this.label = label;
        }
    }

    private static final byte[][] TILES = new byte[Texture.values().length][];

    private TextureLibrary() { }

    /** All selectable textures (excluding {@link Texture#NONE}). */
    static Texture[] selectable() {
        Texture[] all = Texture.values();
        return Arrays.copyOfRange(all, 1, all.length);
    }

    /** Returns the lazily generated, seamlessly tileable 256 × 256 unsigned-byte map (0 = paper gap, 255 = full ink). */
    static byte[] tile(Texture texture) {
        if (texture == null) texture = Texture.NONE;
        byte[] cached = TILES[texture.ordinal()];
        if (cached != null) return cached;
        byte[] built = generate(texture);
        TILES[texture.ordinal()] = built;
        return built;
    }

    /**
     * Bilinearly samples {@code texture} at canvas coordinates {@code (x, y)}.
     *
     * @param scalePct texture scale percentage (25–250; 100 = native 1:1)
     * @param invert   when true, flips dark features and light gaps
     * @param cosA     cosine of canvas rotation angle (1 when unrotated)
     * @param sinA     sine of canvas rotation angle (0 when unrotated)
     * @return value in {@code [0, 1]} where 1 deposits full ink and 0 leaves paper open
     */
    static float sample(Texture texture, float x, float y, int scalePct, boolean invert, float cosA, float sinA) {
        if (texture == null || texture == Texture.NONE) return 1f;
        byte[] data = tile(texture);
        float rx = (sinA == 0f && cosA == 1f) ? x : (x * cosA + y * sinA);
        float ry = (sinA == 0f && cosA == 1f) ? y : (-x * sinA + y * cosA);
        float invScale = 100f / Math.max(MIN_SCALE, Math.min(MAX_SCALE, scalePct));
        float u = rx * invScale;
        float v = ry * invScale;
        int x0 = (int) Math.floor(u);
        int y0 = (int) Math.floor(v);
        float fx = u - x0;
        float fy = v - y0;
        int ix0 = x0 & MASK, ix1 = (ix0 + 1) & MASK;
        int iy0 = y0 & MASK, iy1 = (iy0 + 1) & MASK;
        int r0 = iy0 * TILE, r1 = iy1 * TILE;
        float v00 = (data[r0 + ix0] & 255);
        float v10 = (data[r0 + ix1] & 255);
        float v01 = (data[r1 + ix0] & 255);
        float v11 = (data[r1 + ix1] & 255);
        float a = v00 + (v10 - v00) * fx;
        float b = v01 + (v11 - v01) * fx;
        float val = (a + (b - a) * fy) * (1f / 255f);
        return invert ? (1f - val) : val;
    }

    /** Fast unrotated convenience overload for Fill and standard brushes. */
    static float sample(Texture texture, float x, float y, int scalePct, boolean invert) {
        return sample(texture, x, y, scalePct, invert, 1f, 0f);
    }

    /**
     * Applies a 0–100% strength to a sampled texture value.
     * At 0% strength returns 1.0 (no modulation); at 100% returns {@code sample} verbatim.
     */
    static float applyStrength(float sample, int strengthPct) {
        if (strengthPct <= 0) return 1f;
        float s = Math.min(1f, strengthPct / 100f);
        return 1f - s * (1f - sample);
    }

    // -------------------------------------------------------------------------
    // Seamless 256×256 procedural tile generators
    // -------------------------------------------------------------------------

    private static byte[] generate(Texture texture) {
        byte[] data = new byte[TILE * TILE];
        if (texture == Texture.NONE) {
            Arrays.fill(data, (byte) 255);
            return data;
        }
        if (texture == Texture.STARS) return generateStars();
        if (texture == Texture.CRACKLE) return generateVoronoi(6, 0x31a9, 0);
        if (texture == Texture.CRUMPLED_PAPER) return generateVoronoi(6, 0x52c7, 1);
        if (texture == Texture.GRAVEL) return generateVoronoi(8, 0x74e1, 2);

        float[] raw = new float[TILE * TILE];
        boolean normalize = true;
        for (int y = 0; y < TILE; y++) {
            for (int x = 0; x < TILE; x++) {
                float v;
                switch (texture) {
                    case FINE_TOOTH:
                        v = fineTooth(x, y);
                        break;
                    case LINEN:
                        v = linenWeave(x, y);
                        break;
                    case BURLAP:
                        v = burlapWeave(x, y);
                        break;
                    case TWILL:
                        v = diagonalTwill(x, y);
                        break;
                    case POLKA_DOTS:
                        v = polkaDots(x, y, 8, 0.25f);
                        normalize = false;
                        break;
                    case LARGE_DOTS:
                        v = polkaDots(x, y, 3, 0.30f);
                        normalize = false;
                        break;
                    case CHECKER:
                        v = checkerboard(x, y, 16);
                        normalize = false;
                        break;
                    case GRAPH_GRID:
                        v = graphGrid(x, y, 32f, 1.35f);
                        normalize = false;
                        break;
                    case ISOMETRIC:
                        v = isometricGrid(x, y);
                        normalize = false;
                        break;
                    case VERTICAL_RIBS:
                        v = ribbedStripes(x, y, true);
                        normalize = false;
                        break;
                    case HORIZONTAL_RIBS:
                        v = ribbedStripes(x, y, false);
                        normalize = false;
                        break;
                    case BRICK:
                        v = brickWall(x, y);
                        normalize = false;
                        break;
                    case STACKED_STONE:
                        v = stackedStone(x, y);
                        normalize = false;
                        break;
                    case WOOD_PLANKS:
                        v = woodPlanks(x, y);
                        normalize = false;
                        break;
                    case TREE_BARK:
                        v = treeBark(x, y);
                        break;
                    case STONE_STUCCO:
                        v = stoneStucco(x, y);
                        break;
                    case WATERCOLOR_BLOOM:
                        v = watercolorBloom(x, y);
                        break;
                    case CAMO:
                        v = organicCamo(x, y);
                        normalize = false;
                        break;
                    case CHEVRON:
                        v = boldChevron(x, y);
                        normalize = false;
                        break;
                    case SAND_GRAIN:
                        v = sandGrain(x, y);
                        break;
                    default:
                        v = 1f;
                }
                raw[y * TILE + x] = v;
            }
        }
        if (normalize) {
            float min = Float.MAX_VALUE, max = -Float.MAX_VALUE;
            for (float v : raw) {
                if (v < min) min = v;
                if (v > max) max = v;
            }
            float span = Math.max(1e-5f, max - min);
            for (int i = 0; i < data.length; i++) {
                float n = (raw[i] - min) / span;
                data[i] = toByte(n);
            }
        } else {
            for (int i = 0; i < data.length; i++) {
                data[i] = toByte(raw[i]);
            }
        }
        return data;
    }

    private static byte toByte(float v) {
        return (byte) Math.max(0, Math.min(255, Math.round(v * 255f)));
    }

    /** Fine woven paper/cloth grain (Tone Shader signature surface). */
    private static float fineTooth(int x, int y) {
        float warp = 0.5f + 0.5f * (float) Math.sin(2.0 * Math.PI * 44.0 * x / TILE);
        float weft = 0.5f + 0.5f * (float) Math.sin(2.0 * Math.PI * 44.0 * y / TILE);
        float weave = 0.5f * warp + 0.5f * weft;
        float tooth = 0.45f * fbm(x, y, 64, 0x1145)
                + 0.35f * fbm(x, y, 128, 0x2267)
                + 0.20f * fbm(x, y, 32, 0x3389);
        return 0.32f * weave + 0.68f * tooth;
    }

    /** Slubbed vertical linen fabric texture. */
    private static float linenWeave(int x, int y) {
        // High-frequency vertical threads with slubbed length variation
        float vThread = 0.5f + 0.5f * (float) Math.sin(2.0 * Math.PI * 46.0 * x / TILE);
        float hThread = 0.5f + 0.5f * (float) Math.sin(2.0 * Math.PI * 34.0 * y / TILE);
        float vSlub = fbmRect(x, y, 64, 8, 0x4123);
        float hSlub = fbmRect(x, y, 8, 48, 0x5234);
        float raw = 0.48f * vThread * (0.45f + 0.55f * vSlub)
                + 0.32f * hThread * (0.45f + 0.55f * hSlub)
                + 0.20f * fbm(x, y, 32, 0x6345);
        return smoothstep(0.18f, 0.82f, raw);
    }

    /** Bold woven burlap / canvas cross-weave. */
    private static float burlapWeave(int x, int y) {
        final float threads = 20f;
        float u = x * threads / TILE;
        float v = y * threads / TILE;
        int ui = (int) Math.floor(u), vi = (int) Math.floor(v);
        float fu = u - ui, fv = v - vi;
        float warp = (float) Math.sin(Math.PI * fu);
        float weft = (float) Math.sin(Math.PI * fv);
        boolean warpOver = ((ui + vi) & 1) == 0;
        float over = warpOver
                ? warp * (0.35f + 0.65f * weft)
                : weft * (0.35f + 0.65f * warp);
        float fiber = 0.20f * fbm(x, y, 48, 0x77ab);
        return smoothstep(0.10f, 0.90f, 0.80f * over + fiber);
    }

    /** Classic 45° diagonal twill / denim fabric weave. */
    private static float diagonalTwill(int x, int y) {
        float diag = (float) Math.sin(2.0 * Math.PI * 26.0 * (x + y) / TILE);
        float counter = (float) Math.sin(2.0 * Math.PI * 52.0 * (x - y) / TILE);
        float grain = fbm(x, y, 64, 0x89cd);
        float val = 0.52f * (0.5f + 0.5f * diag)
                + 0.24f * (0.5f + 0.5f * counter)
                + 0.24f * grain;
        return smoothstep(0.18f, 0.82f, val);
    }

    /** Staggered halftone polka dots. */
    private static float polkaDots(int x, int y, int cells, float radiusFrac) {
        float cellSize = TILE / (float) cells;
        float radius = cellSize * radiusFrac;
        float py = (y + 0.5f) / cellSize;
        int row = (int) Math.floor(py);
        float shift = (row & 1) != 0 ? 0.5f : 0f;
        float px = (x + 0.5f) / cellSize + shift;
        float best = Float.MAX_VALUE;
        for (int dr = -1; dr <= 1; dr++) {
            int r = row + dr;
            float rShift = (r & 1) != 0 ? 0.5f : 0f;
            float cxBase = (x + 0.5f) / cellSize + rShift;
            int col = (int) Math.floor(cxBase);
            for (int dc = -1; dc <= 1; dc++) {
                float dx = (cxBase - (col + dc + 0.5f)) * cellSize;
                float dy = (py - (r + 0.5f)) * cellSize;
                float d = (float) Math.hypot(dx, dy);
                if (d < best) best = d;
            }
        }
        return clamp01(radius + 0.75f - best);
    }

    /** Crisp checkerboard tile. */
    private static float checkerboard(int x, int y, int cellPx) {
        int gx = x / cellPx;
        int gy = y / cellPx;
        return ((gx + gy) & 1) == 0 ? 1f : 0f;
    }

    /** Clean graph-paper square grid. */
    private static float graphGrid(int x, int y, float cell, float halfW) {
        float dx = periodDist(x + 0.5f, cell);
        float dy = periodDist(y + 0.5f, cell);
        float d = Math.min(dx, dy);
        return clamp01(halfW + 0.5f - d);
    }

    /** Seamless 58° triangular isometric lattice (periodic over 256×256 with zero seams). */
    private static float isometricGrid(int x, int y) {
        // 8 horizontal periods (32 px) and 5 vertical periods (51.2 px): atan(51.2/32) = 58.0°.
        float px = TILE / 8f;
        float py = TILE / 5f;
        float halfW = 1.15f;
        float fx = x + 0.5f, fy = y + 0.5f;
        float dHoriz = periodDist(fy, py * 0.5f);
        float normLen = (float) Math.hypot(1f / px, 1f / py);
        float d1 = periodDist(fx / px + fy / py, 1f) / normLen;
        float d2 = periodDist(fx / px - fy / py, 1f) / normLen;
        float d = Math.min(dHoriz, Math.min(d1, d2));
        return clamp01(halfW + 0.5f - d);
    }

    /** Soft vertical or horizontal corduroy/ribbed stripes. */
    private static float ribbedStripes(int x, int y, boolean vertical) {
        float coord = vertical ? x : y;
        float wave = 0.5f + 0.5f * (float) Math.sin(2.0 * Math.PI * 16.0 * coord / TILE);
        float tooth = fbm(x, y, 48, vertical ? 0x1a2b : 0x2b3c);
        return clamp01(smoothstep(0.18f, 0.82f, wave) * (0.82f + 0.18f * tooth));
    }

    /** Running-bond masonry brick wall with varied brick shading and open mortar joints. */
    private static float brickWall(int x, int y) {
        int rows = 8;
        int cols = 4;
        float rowH = TILE / (float) rows; // 32 px
        float colW = TILE / (float) cols; // 64 px
        int row = (int) Math.floor(y / rowH);
        float ly = y - row * rowH;
        float xShifted = (x + ((row & 1) != 0 ? colW * 0.5f : 0f)) % TILE;
        int col = (int) Math.floor(xShifted / colW);
        float lx = xShifted - col * colW;
        float mortar = 2.8f;
        float edgeX = Math.min(lx, colW - lx);
        float edgeY = Math.min(ly, rowH - ly);
        float joint = clamp01(Math.min(edgeX, edgeY) - mortar * 0.5f + 0.6f);
        if (joint <= 0.001f) return 0f;
        float brickTone = 0.52f + 0.44f * hash(col, row, 0x3b71);
        float rough = 0.80f + 0.20f * fbm(x, y, 48, 0x4c82);
        return clamp01(joint * brickTone * rough);
    }

    /** Thin horizontal stacked slate stone courses. */
    private static float stackedStone(int x, int y) {
        int rows = 16;
        float rowH = TILE / (float) rows; // 16 px
        int row = (int) Math.floor(y / rowH);
        float ly = y - row * rowH;
        float rowShift = hash(row, 11, 0x5d93) * 128f;
        float stoneW = 42.6667f; // 6 stones per row
        float xs = (x + rowShift) % TILE;
        int col = (int) Math.floor(xs / stoneW);
        float lx = xs - col * stoneW;
        float edgeY = Math.min(ly, rowH - ly);
        float edgeX = Math.min(lx, stoneW - lx);
        float joint = clamp01(Math.min(edgeY - 0.8f, edgeX - 0.9f) + 0.6f);
        if (joint <= 0.001f) return 0f;
        float tone = 0.38f + 0.58f * hash(col, row, 0x6ea4);
        float grain = 0.82f + 0.18f * fbmRect(x, y, 16, 64, 0x7fb5);
        return clamp01(joint * tone * grain);
    }

    /** Vertical weathered wood planks with seams and elongated grain. */
    private static float woodPlanks(int x, int y) {
        int planks = 4;
        float plankW = TILE / (float) planks; // 64 px
        int plank = (int) Math.floor(x / plankW);
        float lx = x - plank * plankW;
        float seamDist = Math.min(lx, plankW - lx);
        float seam = clamp01((seamDist - 1.4f) * 0.9f);
        float offsetY = hash(plank, 3, 0x9123) * 128f;
        int sy = ((int) Math.floor(y + offsetY)) & MASK;
        float grain = fbmRect(x, sy, 32, 6, 0x9234);
        float fine = fbmRect(x, sy, 96, 12, 0x9345);
        float ring = 0.5f + 0.5f * (float) Math.sin((grain * 14.0 + lx * 0.25) * Math.PI);
        float baseTone = 0.58f + 0.28f * hash(plank, 7, 0x9456);
        float val = baseTone * (0.45f + 0.35f * ring + 0.20f * fine);
        // Dark plank seams give bold board separation on e-ink
        return clamp01(seam * val + (1f - seam) * 0.08f);
    }

    /** Horizontally furrowed tree bark ridges. */
    private static float treeBark(int x, int y) {
        float n1 = fbmRect(x, y, 8, 32, 0xa111);
        float n2 = fbmRect(x, y, 16, 64, 0xa222);
        float n3 = fbmRect(x, y, 32, 128, 0xa333);
        float ridge1 = 1f - Math.abs(2f * n1 - 1f);
        float ridge2 = 1f - Math.abs(2f * n2 - 1f);
        float raw = 0.52f * ridge1 * ridge1 + 0.33f * ridge2 + 0.15f * n3;
        return smoothstep(0.12f, 0.86f, raw);
    }

    /** Rough high-contrast stone / stucco wall grain. */
    private static float stoneStucco(int x, int y) {
        float v = 0.38f * fbm(x, y, 16, 0xb101)
                + 0.34f * fbm(x, y, 32, 0xb202)
                + 0.28f * fbm(x, y, 64, 0xb303);
        return smoothstep(0.22f, 0.78f, v);
    }

    /** Domain-warped mottled watercolor cloud texture. */
    private static float watercolorBloom(int x, int y) {
        float wx = (fbm(x, y, 8, 0xc101) - 0.5f) * 44f;
        float wy = (fbm(x, y, 8, 0xc202) - 0.5f) * 44f;
        int sx = ((int) Math.floor(x + wx)) & MASK;
        int sy = ((int) Math.floor(y + wy)) & MASK;
        float base = 0.50f * fbm(sx, sy, 6, 0xc303)
                + 0.32f * fbm(sx, sy, 14, 0xc404)
                + 0.18f * fbm(sx, sy, 32, 0xc505);
        return smoothstep(0.18f, 0.82f, base);
    }

    /** Bold high-contrast graphic organic camo / cow-print blotches. */
    private static float organicCamo(int x, int y) {
        float wx = (fbm(x, y, 4, 0xd101) - 0.5f) * 64f;
        float wy = (fbm(x, y, 4, 0xd202) - 0.5f) * 64f;
        int sx = ((int) Math.floor(x + wx)) & MASK;
        int sy = ((int) Math.floor(y + wy)) & MASK;
        float n = 0.65f * fbm(sx, sy, 4, 0xd303) + 0.35f * fbm(sx, sy, 8, 0xd404);
        return smoothstep(0.46f, 0.54f, n);
    }

    /** Bold diagonal chevron / herringbone stripes. */
    private static float boldChevron(int x, int y) {
        float px = (x * 4f / TILE) % 1f;
        float py = (y * 4f / TILE) % 1f;
        float tri = Math.abs(px * 2f - 1f); // 0..1 triangle wave
        float band = (py + tri * 0.5f) % 1f;
        float d = Math.min(band, 1f - band);
        return smoothstep(0.22f, 0.27f, d);
    }

    /** Crisp fine speckled sand / film grain. */
    private static float sandGrain(int x, int y) {
        float fine = hash(x, y, 0xe101);
        float med = fbm(x, y, 64, 0xe202);
        return 0.65f * fine + 0.35f * med;
    }

    /** Toroidal scattered 5-point stars (9 stars with varied radius and rotation). */
    private static byte[] generateStars() {
        byte[] data = new byte[TILE * TILE];
        final float[][] stars = {
            {34f, 32f, 15f, 0.15f},
            {118f, 44f, 11f, 0.62f},
            {210f, 38f, 17f, 0.34f},
            {76f, 112f, 18f, 0.90f},
            {168f, 102f, 13f, 0.22f},
            {238f, 138f, 11f, 0.51f},
            {36f, 198f, 14f, 0.78f},
            {126f, 188f, 17f, 0.08f},
            {208f, 220f, 15f, 0.44f}
        };
        for (int y = 0; y < TILE; y++) {
            for (int x = 0; x < TILE; x++) {
                float cov = 0f;
                for (float[] s : stars) {
                    float dx = wrapDelta(x + 0.5f - s[0]);
                    float dy = wrapDelta(y + 0.5f - s[1]);
                    float r = (float) Math.hypot(dx, dy);
                    if (r > s[2] + 2f) continue;
                    float ang = (float) Math.atan2(dy, dx) + s[3];
                    float sector = (float) (Math.PI * 2.0 / 5.0);
                    float a = posMod(ang, sector) - sector * 0.5f;
                    // Exact 5-point star polygon boundary via linear segment between outer tip and inner valley.
                    float innerR = s[2] * 0.42f;
                    float halfSec = sector * 0.5f;
                    float t = Math.abs(a) / halfSec;
                    float x0 = s[2], y0 = 0f;
                    float x1 = innerR * (float) Math.cos(halfSec), y1 = innerR * (float) Math.sin(halfSec);
                    float px = r * (float) Math.cos(Math.abs(a));
                    float py = r * (float) Math.sin(Math.abs(a));
                    // Signed distance to segment (x0,y0)-(x1,y1)
                    float ex = x1 - x0, ey = y1 - y0;
                    float eLen = (float) Math.hypot(ex, ey);
                    float nx = ey / eLen, ny = -ex / eLen;
                    float sd = (px - x0) * nx + (py - y0) * ny; // positive inside
                    float c = clamp01(sd + 0.65f);
                    if (c > cov) cov = c;
                    if (t < 0f) cov = Math.max(cov, 0f);
                }
                data[y * TILE + x] = toByte(cov);
            }
        }
        return data;
    }

    /**
     * Periodic toroidal Voronoi generator shared by:
     * {@code mode == 0}: Crackle Mosaic (bold dark islands separated by crisp white cracks),
     * {@code mode == 1}: Crumpled Paper (faceted shaded origami creases),
     * {@code mode == 2}: Pebbles & Gravel (rounded stones with varied shading and dark gaps).
     */
    private static byte[] generateVoronoi(int grid, int seed, int mode) {
        float cell = TILE / (float) grid;
        int n = grid * grid;
        float[] px = new float[n];
        float[] py = new float[n];
        float[] shade = new float[n];
        for (int gy = 0; gy < grid; gy++) {
            for (int gx = 0; gx < grid; gx++) {
                int idx = gy * grid + gx;
                px[idx] = (gx + 0.14f + 0.72f * hash(gx, gy, seed)) * cell;
                py[idx] = (gy + 0.14f + 0.72f * hash(gx, gy, seed + 17)) * cell;
                shade[idx] = hash(gx, gy, seed + 37);
            }
        }
        byte[] data = new byte[TILE * TILE];
        for (int y = 0; y < TILE; y++) {
            int cy = (int) Math.floor(y / cell);
            for (int x = 0; x < TILE; x++) {
                int cx = (int) Math.floor(x / cell);
                float d1 = Float.MAX_VALUE, d2 = Float.MAX_VALUE;
                int bestIdx = 0;
                float bestDx = 0f, bestDy = 0f;
                for (int dy = -1; dy <= 1; dy++) {
                    int ny = Math.floorMod(cy + dy, grid);
                    for (int dx = -1; dx <= 1; dx++) {
                        int nx = Math.floorMod(cx + dx, grid);
                        int idx = ny * grid + nx;
                        float vx = wrapDelta(x + 0.5f - px[idx]);
                        float vy = wrapDelta(y + 0.5f - py[idx]);
                        float dist = (float) Math.hypot(vx, vy);
                        if (dist < d1) {
                            d2 = d1;
                            d1 = dist;
                            bestIdx = idx;
                            bestDx = vx;
                            bestDy = vy;
                        } else if (dist < d2) {
                            d2 = dist;
                        }
                    }
                }
                float border = d2 - d1;
                float val;
                if (mode == 0) { // Crackle Mosaic
                    float edge = smoothstep(2.4f, 4.6f, border);
                    float grain = 0.78f + 0.22f * fbm(x, y, 48, seed + 91);
                    val = edge * grain;
                } else if (mode == 1) { // Crumpled Paper
                    // Each facet has a tilted plane normal shaded by directional light + crisp crease lines
                    float ang = shade[bestIdx] * (float) (Math.PI * 2.0);
                    float facet = 0.25f + 0.55f * (0.5f + 0.5f * (float) Math.cos(ang + 0.7f));
                    float slope = ((bestDx * (float) Math.cos(ang) + bestDy * (float) Math.sin(ang)) / cell) * 0.35f;
                    float crease = 1f - smoothstep(0.6f, 2.6f, border);
                    val = clamp01(facet + slope + 0.28f * crease);
                } else { // Pebbles & Gravel
                    float pebbleEdge = smoothstep(1.2f, 4.2f, border);
                    float dome = clamp01(1f - (d1 / (cell * 0.72f)) * 0.55f);
                    float stoneShade = 0.32f + 0.68f * shade[bestIdx];
                    float speck = 0.85f + 0.15f * fbm(x, y, 64, seed + 53);
                    // Crisp dark crevices between lighter/darker pebbles
                    val = clamp01(pebbleEdge * stoneShade * dome * speck);
                }
                data[y * TILE + x] = toByte(val);
            }
        }
        return data;
    }

    // -------------------------------------------------------------------------
    // Seamless 256×256 micro-fiber tile for the Denimite brush
    // -------------------------------------------------------------------------

    private static byte[] denimiteCoverage;
    private static byte[] denimitePriority;

    /**
     * Lazily generates a toroidal 256 × 256 field of ~2,600 crisp randomly-angled short
     * line segments (5–11 px long) plus per-fiber priority (0..255) for clean edge scatter.
     */
    static byte[] denimiteCoverage() {
        ensureDenimite();
        return denimiteCoverage;
    }

    static byte[] denimitePriority() {
        ensureDenimite();
        return denimitePriority;
    }

    private static void ensureDenimite() {
        if (denimiteCoverage != null) return;
        byte[] cov = new byte[TILE * TILE];
        byte[] pri = new byte[TILE * TILE];
        Arrays.fill(pri, (byte) 255);

        final int fibers = 2600;
        for (int i = 0; i < fibers; i++) {
            float cx = hash(i, 1, 0x517cc1) * TILE;
            float cy = hash(i, 2, 0x517cc2) * TILE;
            float angle = hash(i, 3, 0x517cc3) * (float) Math.PI;
            float halfLen = 2.6f + 3.0f * hash(i, 4, 0x517cc4); // 5.2..11.2 px total length
            float halfW = 0.42f + 0.22f * hash(i, 5, 0x517cc5);
            int priority = Math.max(0, Math.min(254, Math.round(hash(i, 6, 0x517cc6) * 254f)));
            float tx = (float) Math.cos(angle);
            float ty = (float) Math.sin(angle);
            float nx = -ty, ny = tx;
            int pad = (int) Math.ceil(halfLen + halfW + 1.5f);
            int x0 = (int) Math.floor(cx) - pad;
            int x1 = (int) Math.ceil(cx) + pad;
            int y0 = (int) Math.floor(cy) - pad;
            int y1 = (int) Math.ceil(cy) + pad;
            for (int y = y0; y <= y1; y++) {
                float dy = (y + 0.5f) - cy;
                int py = y & MASK;
                int rowOff = py * TILE;
                for (int x = x0; x <= x1; x++) {
                    float dx = (x + 0.5f) - cx;
                    float u = Math.abs(dx * tx + dy * ty);
                    if (u >= halfLen + 0.5f) continue;
                    float v = Math.abs(dx * nx + dy * ny);
                    if (v >= halfW + 0.6f) continue;
                    float endCap = clamp01(halfLen + 0.5f - u);
                    float edge = clamp01(halfW + 0.55f - v);
                    int alpha = Math.round(endCap * edge * 255f);
                    if (alpha <= 0) continue;
                    int idx = rowOff + (x & MASK);
                    int prevCov = cov[idx] & 255;
                    int prevPri = pri[idx] & 255;
                    // Keep the earliest-appearing (lowest priority) fiber at overlap points so density sweeps cleanly.
                    if (priority < prevPri || (priority == prevPri && alpha > prevCov)) {
                        cov[idx] = (byte) Math.max(prevCov, alpha);
                        pri[idx] = (byte) Math.min(prevPri, priority);
                    } else if (alpha > prevCov) {
                        cov[idx] = (byte) alpha;
                    }
                }
            }
        }
        denimitePriority = pri;
        denimiteCoverage = cov;
    }

    // -------------------------------------------------------------------------
    // Math & periodic noise helpers
    // -------------------------------------------------------------------------

    private static float fbm(int x, int y, int cells, int seed) {
        return fbmRect(x, y, cells, cells, seed);
    }

    private static float fbmRect(int x, int y, int cellsX, int cellsY, int seed) {
        float fx = x * (float) cellsX / TILE;
        float fy = y * (float) cellsY / TILE;
        int x0 = (int) Math.floor(fx), y0 = (int) Math.floor(fy);
        float tx = fx - x0, ty = fy - y0;
        tx = tx * tx * (3f - 2f * tx);
        ty = ty * ty * (3f - 2f * ty);
        int ix0 = Math.floorMod(x0, cellsX), ix1 = (ix0 + 1) % cellsX;
        int iy0 = Math.floorMod(y0, cellsY), iy1 = (iy0 + 1) % cellsY;
        float v00 = hash(ix0, iy0, seed), v10 = hash(ix1, iy0, seed);
        float v01 = hash(ix0, iy1, seed), v11 = hash(ix1, iy1, seed);
        float a = v00 + (v10 - v00) * tx;
        float b = v01 + (v11 - v01) * tx;
        return a + (b - a) * ty;
    }

    private static float wrapDelta(float d) {
        if (d > TILE * 0.5f) return d - TILE;
        if (d < -TILE * 0.5f) return d + TILE;
        return d;
    }

    private static float posMod(float val, float period) {
        float m = val % period;
        return m < 0f ? m + period : m;
    }

    private static float periodDist(float val, float period) {
        float m = posMod(val, period);
        return Math.min(m, period - m);
    }

    private static float smoothstep(float edge0, float edge1, float x) {
        float t = clamp01((x - edge0) / Math.max(1e-5f, edge1 - edge0));
        return t * t * (3f - 2f * t);
    }

    private static float clamp01(float v) {
        return v <= 0f ? 0f : v >= 1f ? 1f : v;
    }

    private static float hash(int x, int y, int seed) {
        int h = x * 0x1f123bb5 + y * 0x05491333 + seed * 0x27d4eb2d;
        h ^= h >>> 16;
        h *= 0x45d9f3b;
        h ^= h >>> 16;
        return (h & 65535) / 65535f;
    }
}
