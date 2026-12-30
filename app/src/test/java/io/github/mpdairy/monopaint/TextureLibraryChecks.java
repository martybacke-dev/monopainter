package io.github.mpdairy.monopaint;

/** Pure-Java host checks for {@link TextureLibrary} and shared texture modulation. */
public final class TextureLibraryChecks {
    public static void main(String[] args) {
        checkAllSelectableTextures();
        checkScaleInvertRotationAndStrength();
        checkDenimiteMicroFiberTile();
        checkSharedTextureOnAirbrushAndPencil();
        System.out.println("PASS: TextureLibraryChecks (24 seamless textures, Denimite tile, scale/invert/rotate/strength, shared brush modulation)");
    }

    private static void checkAllSelectableTextures() {
        TextureLibrary.Texture[] selectable = TextureLibrary.selectable();
        check(selectable.length == 24, "Expected 24 curated e-ink textures, got " + selectable.length);
        check(TextureLibrary.sample(TextureLibrary.Texture.NONE, 12.3f, 45.6f, 100, false) == 1f,
                "NONE texture must always sample as 1.0");
        for (TextureLibrary.Texture tex : selectable) {
            byte[] tile = TextureLibrary.tile(tex);
            check(tile.length == TextureLibrary.TILE * TextureLibrary.TILE, "Tile size for " + tex);
            int min = 255, max = 0;
            for (byte b : tile) {
                int v = b & 255;
                if (v < min) min = v;
                if (v > max) max = v;
            }
            check(max - min >= 140, "Texture must have strong e-ink contrast: " + tex + " (" + min + ".." + max + ")");
            // Periodic wrap-around must match seamlessly across tile multiples.
            float a = TextureLibrary.sample(tex, 17.5f, 93.25f, 100, false);
            float b = TextureLibrary.sample(tex, 17.5f + TextureLibrary.TILE, 93.25f - TextureLibrary.TILE * 2, 100, false);
            check(Math.abs(a - b) < 1e-4f, "Texture must wrap seamlessly: " + tex);
        }
    }

    private static void checkScaleInvertRotationAndStrength() {
        float raw = TextureLibrary.sample(TextureLibrary.Texture.BRICK, 20f, 12f, 100, false);
        float inv = TextureLibrary.sample(TextureLibrary.Texture.BRICK, 20f, 12f, 100, true);
        check(Math.abs((raw + inv) - 1f) < 1e-4f, "Invert must complement sample value");

        float halfScale = TextureLibrary.sample(TextureLibrary.Texture.CHECKER, 10f, 4f, 50, false);
        float doubleScale = TextureLibrary.sample(TextureLibrary.Texture.CHECKER, 10f, 4f, 200, false);
        check(Math.abs(halfScale - doubleScale) > 0.5f, "Texture scale must rescale pattern coordinates");

        float unrot = TextureLibrary.sample(TextureLibrary.Texture.VERTICAL_RIBS, 4f, 12f, 100, false, 1f, 0f);
        float rot90 = TextureLibrary.sample(TextureLibrary.Texture.VERTICAL_RIBS, 4f, 12f, 100, false, 0f, 1f);
        check(Math.abs(unrot - rot90) > 0.25f, "Rotation matrix must rotate canvas-anchored texture");

        check(TextureLibrary.applyStrength(0f, 0) == 1f, "0% strength yields full 1.0");
        check(TextureLibrary.applyStrength(0f, 100) == 0f, "100% strength preserves 0.0 open gaps");
        check(Math.abs(TextureLibrary.applyStrength(0f, 50) - 0.5f) < 1e-4f, "50% strength lifts valleys halfway");
    }

    private static void checkDenimiteMicroFiberTile() {
        byte[] cov = TextureLibrary.denimiteCoverage();
        byte[] pri = TextureLibrary.denimitePriority();
        check(cov.length == TextureLibrary.TILE * TextureLibrary.TILE && pri.length == cov.length,
                "Denimite coverage and priority tiles must be 256×256");
        int covered = 0, open = 0, lowPri = 0, highPri = 0;
        for (int i = 0; i < cov.length; i++) {
            int c = cov[i] & 255;
            if (c > 80) {
                covered++;
                int p = pri[i] & 255;
                if (p < 80) lowPri++;
                else if (p > 170) highPri++;
            } else {
                open++;
            }
        }
        check(covered > 8000 && open > 8000, "Denimite tile must contain crisp fibers and open gaps (" + covered + " vs " + open + ")");
        check(lowPri > 1000 && highPri > 1000, "Denimite fibers must span priority range for clean edge scatter");
    }

    private static void checkSharedTextureOnAirbrushAndPencil() {
        ToolSettings plainAir = ToolSettings.defaults(ToolSettings.Tool.AIRBRUSH).size(48).minimum(48).softness(20).strength(90);
        ToolSettings texAir = plainAir.texture(TextureLibrary.Texture.CHECKER).textureScale(100).textureStrength(100);
        ToneDocument d1 = new ToneDocument(120, 80);
        ToneDocument d2 = new ToneDocument(120, 80);
        ToolStroke s1 = new ToolStroke(d1, plainAir, 0, false);
        ToolStroke s2 = new ToolStroke(d2, texAir, 0, false);
        for (int x = 24; x <= 96; x += 6) {
            s1.sample(x, 40f, 0.42f, 0f, 0f);
            s2.sample(x, 40f, 0.42f, 0f, 0f);
        }
        s1.finish();
        s2.finish();
        int diff = 0;
        for (int y = 0; y < 80; y++) {
            for (int x = 0; x < 120; x++) if (d1.compositeTone(x, y) != d2.compositeTone(x, y)) diff++;
        }
        check(diff > 400, "Shared texture must modulate standard Airbrush (" + diff + ")");

        ToolSettings plainPencil = ToolSettings.defaults(ToolSettings.Tool.PENCIL).size(40).minimum(40).hardness(20);
        ToolSettings texPencil = plainPencil.texture(TextureLibrary.Texture.CHECKER).textureScale(100).textureStrength(100);
        ToneDocument p1 = new ToneDocument(120, 80);
        ToneDocument p2 = new ToneDocument(120, 80);
        ToolStroke sp1 = new ToolStroke(p1, plainPencil, 0, false);
        ToolStroke sp2 = new ToolStroke(p2, texPencil, 0, false);
        for (int x = 24; x <= 96; x += 6) {
            sp1.sample(x, 40f, 0.42f, 0f, 0f);
            sp2.sample(x, 40f, 0.42f, 0f, 0f);
        }
        sp1.finish();
        sp2.finish();
        int pDiff = 0;
        for (int y = 0; y < 80; y++) {
            for (int x = 0; x < 120; x++) if (p1.compositeTone(x, y) != p2.compositeTone(x, y)) pDiff++;
        }
        check(pDiff > 400, "Shared texture must modulate Pencil (" + pDiff + ")");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
