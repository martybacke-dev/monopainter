package io.github.mpdairy.monopaint;

/**
 * Seamlessly tileable surface heightmaps (paper and canvas grain) that drawing tools
 * interact with in logical tone space. Each tile is 256 × 256 bytes (64 KB), lazily
 * generated once and shared across all pages and layers.
 */
final class PaperTexture {
    static final int TILE = 256, MASK = TILE - 1;
    static final int DEFAULT_STRENGTH = 60, DEFAULT_SCALE = 100;
    static final int MIN_SCALE = 50, MAX_SCALE = 200;

    /**
     * Surface presets. Ordinals are stored in TSM5 pages; append new presets only,
     * never reorder existing constants.
     */
    enum Type {
        NONE("None (Smooth)"),
        COLD_PRESS("Cold-Press Paper"),
        ROUGH_PAPER("Rough Watercolor"),
        CANVAS("Canvas Weave"),
        LAID("Laid Paper");

        final String label;
        Type(String label) { this.label = label; }
    }

    /** Immutable per-page texture configuration. */
    static final class Config {
        static final Config NONE = new Config(Type.NONE, DEFAULT_STRENGTH, DEFAULT_SCALE);
        final Type type;
        /** Surface tooth strength, 0–100. */
        final int strength;
        /** Surface scale percentage, 50–200 (100 = native 1:1 tile). */
        final int scale;

        Config(Type type, int strength, int scale) {
            if (type == null || strength < 0 || strength > 100 || scale < MIN_SCALE || scale > MAX_SCALE)
                throw new IllegalArgumentException("Invalid paper texture");
            this.type = type;
            this.strength = strength;
            this.scale = scale;
        }

        boolean isActive() { return type != Type.NONE && strength > 0; }
        Config withType(Type next) { return new Config(next, strength, scale); }
        Config withStrength(int next) { return new Config(type, next, scale); }
        Config withScale(int next) { return new Config(type, strength, next); }

        /** Height at page pixel (x, y): 0 = deep valley, 1 = raised peak. */
        float height(int x, int y) {
            if (type == Type.NONE) return 1f;
            byte[] tile = tile(type);
            int tx = scale == 100 ? (x & MASK) : (Math.floorDiv(x * 100, scale) & MASK);
            int ty = scale == 100 ? (y & MASK) : (Math.floorDiv(y * 100, scale) & MASK);
            return (tile[ty * TILE + tx] & 255) / 255f;
        }

        /**
         * Effective brush contact (0..1) at page pixel (x, y) for normalized pen pressure (0..1).
         * Light pressure skims raised peaks and skips valleys; firm pressure pushes into valleys.
         */
        float contact(int x, int y, float pressure) {
            if (!isActive()) return 1f;
            float p = Math.max(0f, Math.min(1f, Float.isFinite(pressure) ? pressure : 0.5f));
            float s = strength / 100f;
            float h = height(x, y);
            float relief = s * (1f - 0.65f * p);
            float threshold = 0.62f * relief;
            float softness = 0.38f;
            float tooth = Math.max(0f, Math.min(1f, (h - threshold + softness) / softness));
            return 1f - s * (1f - tooth);
        }

        /** Modulates an 8-bit mask coverage value (0..255) by {@link #contact}. */
        int modulate(int coverage, int x, int y, float pressure) {
            if (coverage <= 0 || !isActive()) return coverage;
            return Math.round(coverage * contact(x, y, pressure));
        }

        String summary() {
            if (type == Type.NONE) return type.label;
            return type.label + " (" + strength + "%, " + scale + "%)";
        }

        @Override public boolean equals(Object other) {
            if (!(other instanceof Config)) return false;
            Config o = (Config)other;
            if (type == Type.NONE && o.type == Type.NONE) return true;
            return type == o.type && strength == o.strength && scale == o.scale;
        }
        @Override public int hashCode() {
            return type == Type.NONE ? 0 : java.util.Objects.hash(type, strength, scale);
        }
    }

    private static final byte[][] TILES = new byte[Type.values().length][];

    static byte[] tile(Type type) {
        byte[] cached = TILES[type.ordinal()];
        if (cached != null) return cached;
        byte[] built = generate(type);
        TILES[type.ordinal()] = built;
        return built;
    }

    private static byte[] generate(Type type) {
        byte[] data = new byte[TILE * TILE];
        if (type == Type.NONE) { java.util.Arrays.fill(data, (byte)255); return data; }
        float[] raw = new float[TILE * TILE];
        float min = Float.MAX_VALUE, max = -Float.MAX_VALUE;
        for (int y = 0; y < TILE; y++) {
            for (int x = 0; x < TILE; x++) {
                float v;
                switch (type) {
                    case COLD_PRESS:
                        // Organic ~10-16 px watercolor paper tooth.
                        v = 0.45f * fbm(x, y, 16, 0x1357)
                          + 0.35f * fbm(x, y, 32, 0x2468)
                          + 0.20f * fbm(x, y, 64, 0x369c);
                        break;
                    case ROUGH_PAPER:
                        // Deeper, bolder ~16-32 px paper hills and valleys.
                        float base = 0.55f * fbm(x, y, 8, 0x4123)
                                   + 0.30f * fbm(x, y, 16, 0x5234)
                                   + 0.15f * fbm(x, y, 32, 0x6345);
                        // Sharpen valleys/peaks slightly so dry-brush reads crisply on e-ink.
                        v = base * base * (3f - 2f * base);
                        break;
                    case CANVAS:
                        // Plain-weave threads (~11.6 px pitch = 256/22, non-harmonic with 8 px dither).
                        v = canvasWeave(x, y);
                        break;
                    case LAID:
                        // Horizontal laid ribs (~6.4 px pitch = 256/40) + vertical chain lines (64 px apart).
                        v = laidPaper(x, y);
                        break;
                    default:
                        v = 1f;
                }
                raw[y * TILE + x] = v;
                if (v < min) min = v;
                if (v > max) max = v;
            }
        }
        float span = Math.max(1e-5f, max - min);
        for (int i = 0; i < data.length; i++) {
            int level = Math.round(((raw[i] - min) / span) * 255f);
            data[i] = (byte)Math.max(0, Math.min(255, level));
        }
        return data;
    }

    /** Seamless value noise on a {@code cells} × {@code cells} periodic lattice over {@link #TILE}. */
    private static float fbm(int x, int y, int cells, int seed) {
        float fx = x * (float)cells / TILE;
        float fy = y * (float)cells / TILE;
        int x0 = (int)Math.floor(fx), y0 = (int)Math.floor(fy);
        float tx = fx - x0, ty = fy - y0;
        tx = tx * tx * (3f - 2f * tx);
        ty = ty * ty * (3f - 2f * ty);
        int ix0 = Math.floorMod(x0, cells), ix1 = (ix0 + 1) % cells;
        int iy0 = Math.floorMod(y0, cells), iy1 = (iy0 + 1) % cells;
        float v00 = hash(ix0, iy0, seed), v10 = hash(ix1, iy0, seed);
        float v01 = hash(ix0, iy1, seed), v11 = hash(ix1, iy1, seed);
        float a = v00 + (v10 - v00) * tx;
        float b = v01 + (v11 - v01) * tx;
        return a + (b - a) * ty;
    }

    private static float canvasWeave(int x, int y) {
        // 22 threads across 256 px (~11.6 px pitch) avoids 8x8 dither resonance.
        final float threads = 22f;
        float u = x * threads / TILE;
        float v = y * threads / TILE;
        int ui = (int)Math.floor(u), vi = (int)Math.floor(v);
        float fu = u - ui, fv = v - vi;
        // Rounded thread cross-section across each warp/weft strand.
        float warpProfile = (float)Math.sin(Math.PI * fu);
        float weftProfile = (float)Math.sin(Math.PI * fv);
        // Plain weave: alternating cells raise warp over weft and vice versa.
        boolean warpOver = ((ui + vi) & 1) == 0;
        float over = warpOver ? warpProfile * (0.45f + 0.55f * weftProfile)
                              : weftProfile * (0.45f + 0.55f * warpProfile);
        // Subtle fiber irregularity so the weave feels woven rather than mechanical.
        float grain = 0.18f * fbm(x, y, 32, 0x77aa);
        return 0.82f * over + grain;
    }

    private static float laidPaper(int x, int y) {
        // 40 horizontal laid ribs across 256 px (~6.4 px pitch) + 4 vertical chain lines (64 px apart).
        float ribPhase = (float)(2.0 * Math.PI * 40.0 * y / TILE);
        float ribs = 0.5f + 0.5f * (float)Math.sin(ribPhase);
        float chainPhase = (float)(2.0 * Math.PI * 4.0 * x / TILE);
        float chain = (float)Math.pow(0.5f + 0.5f * (float)Math.cos(chainPhase), 10.0);
        float tooth = fbm(x, y, 32, 0x99cc);
        return 0.52f * ribs + 0.22f * (1f - chain) + 0.26f * tooth;
    }

    private static float hash(int x, int y, int seed) {
        int h = x * 0x1f123bb5 + y * 0x05491333 + seed * 0x27d4eb2d;
        h ^= h >>> 16;
        h *= 0x45d9f3b;
        h ^= h >>> 16;
        return (h & 65535) / 65535f;
    }

    private PaperTexture() { }
}
