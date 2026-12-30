package io.github.mpdairy.monopaint;

import android.graphics.Bitmap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Renders and caches compact calibrated dithered stroke sample bitmaps for
 * brush attributes and the brush selection dialog.
 */
final class BrushPreview {
    static final int WIDTH = 220;
    static final int HEIGHT = 48;
    private static final int MAX_CACHE = 96;

    private static final LinkedHashMap<String, Bitmap> CACHE =
            new LinkedHashMap<String, Bitmap>(48, 0.75f, true) {
                @Override protected boolean removeEldestEntry(Map.Entry<String, Bitmap> eldest) {
                    return size() > MAX_CACHE;
                }
            };

    private BrushPreview() { }

    static Bitmap render(BrushCatalog.BrushEntry entry) {
        if (entry == null) return render((ToolSettings) null);
        boolean calligraphy = entry.directionalCalligraphy
                || (entry.noteProfile != null && entry.noteProfile.kind == NotePenProfile.Kind.CALLIGRAPHY_PEN);
        return render(entry.settings, calligraphy, entry.defaultMedium, entry.smoothEdges, entry.dryMode, entry.tiltPencil);
    }

    static Bitmap render(ToolSettings settings) {
        return render(settings, false, BrushCatalog.MediumMode.NONE, false, BrushCatalog.DryMode.BRISTLE);
    }

    static Bitmap render(ToolSettings settings, boolean directionalCalligraphy) {
        return render(settings, directionalCalligraphy, BrushCatalog.MediumMode.NONE, false, BrushCatalog.DryMode.BRISTLE);
    }

    static Bitmap render(ToolSettings settings, boolean directionalCalligraphy,
                         BrushCatalog.MediumMode medium, boolean smoothEdges) {
        return render(settings, directionalCalligraphy, medium, smoothEdges, BrushCatalog.DryMode.BRISTLE);
    }

    static Bitmap render(ToolSettings settings, boolean directionalCalligraphy,
                         BrushCatalog.MediumMode medium, boolean smoothEdges,
                         BrushCatalog.DryMode dryMode) {
        return render(settings, directionalCalligraphy, medium, smoothEdges, dryMode, false);
    }

    static Bitmap render(ToolSettings settings, boolean directionalCalligraphy,
                         BrushCatalog.MediumMode medium, boolean smoothEdges,
                         BrushCatalog.DryMode dryMode, boolean tiltPencil) {
        if (settings == null) settings = ToolSettings.defaults(ToolSettings.Tool.BRUSH);
        if (medium == null) medium = BrushCatalog.MediumMode.NONE;
        if (dryMode == null) dryMode = BrushCatalog.DryMode.BRISTLE;
        String key = settings.hashCode() + ":" + settings.tool + ":" + settings.head + ":"
                + settings.minimum + ":" + settings.maximum + ":" + settings.headThickness + ":"
                + settings.angle + ":" + settings.tilt + ":" + settings.bristles + ":"
                + settings.grain + ":" + settings.scatter + ":" + settings.spacing + ":"
                + settings.pattern.ordinal() + ":" + settings.patternStyle + ":"
                + settings.texture.ordinal() + ":" + settings.textureScale + ":"
                + settings.textureStrength + ":" + settings.textureInvert + ":"
                + settings.pressureResponse + ":" + settings.hardness + ":" + settings.softness + ":"
                + settings.strength + ":" + settings.limitsPaint() + ":" + directionalCalligraphy
                + ":" + medium.ordinal() + ":" + smoothEdges + ":" + dryMode.ordinal() + ":" + tiltPencil;
        synchronized (CACHE) {
            Bitmap cached = CACHE.get(key);
            if (cached != null && !cached.isRecycled()) return cached;
        }
        Bitmap bitmap = drawSample(settings, directionalCalligraphy, medium, smoothEdges, dryMode, tiltPencil);
        synchronized (CACHE) {
            CACHE.put(key, bitmap);
        }
        return bitmap;
    }

    private static Bitmap drawSample(ToolSettings raw, boolean directionalCalligraphy,
                                     BrushCatalog.MediumMode medium, boolean smoothEdges,
                                     BrushCatalog.DryMode dryMode, boolean tiltPencil) {
        // Scale overly large brushes down slightly so the S-curve silhouette remains readable.
        int capMax = Math.min(raw.maximum, 32);
        int capMin = Math.min(raw.minimum, capMax);
        ToolSettings settings = raw;
        if (capMax != raw.maximum || capMin != raw.minimum) {
            settings = raw.size(capMax).minimum(capMin);
        }

        ToneDocument doc = new ToneDocument(WIDTH, HEIGHT);
        boolean isWater = settings.tool.water;
        boolean transparent = medium == BrushCatalog.MediumMode.TRANSPARENT
                || medium == BrushCatalog.MediumMode.WATERCOLOR;
        WetWatercolor wet = settings.tool.flowing || medium == BrushCatalog.MediumMode.WATERCOLOR
                ? new WetWatercolor(doc) : null;
        BrushInk ink = settings.holdsInk() || (transparent && wet != null) ? new BrushInk() : null;
        if (ink != null) ink.load(0);

        // Seed a light reference band under dry brush pen, glazes, and watercolors so
        // lifting, transparency, and wet bleeding read clearly on 8x8 dither.
        if ((isWater && !settings.tool.flowing) || transparent || (settings.tool.flowing && settings.clearWater)) {
            doc.begin();
            int bandTop = 10, bandBottom = HEIGHT - 10;
            int bandLeft = transparent ? 82 : 14;
            int bandRight = transparent ? 138 : 78;
            int shade = transparent ? 175 : 72;
            for (int y = bandTop; y < bandBottom; y++) {
                for (int x = bandLeft; x < bandRight; x++) {
                    doc.setTone(x, y, shade);
                }
            }
            doc.finish();
        }

        ToolSettings strokeSettings = settings;
        boolean widePatternPreview = false;
        if (settings.tool == ToolSettings.Tool.AIRBRUSH && settings.pattern == ToolSettings.Pattern.GRID) {
            // Use a tighter cell size and stronger flow so the grid reads clearly in the 48px thumbnail.
            strokeSettings = settings.size(Math.min(44, Math.max(28, raw.maximum)))
                    .minimum(Math.min(28, Math.max(16, raw.minimum)))
                    .spacing(Math.min(settings.spacing, 14))
                    .strength(Math.max(settings.strength, 65));
            widePatternPreview = true;
        } else if (settings.tool == ToolSettings.Tool.AIRBRUSH
                && (settings.pattern == ToolSettings.Pattern.DASH_45
                || settings.pattern == ToolSettings.Pattern.DENIMITE
                || settings.pattern == ToolSettings.Pattern.TONE_SHADER
                || settings.pattern == ToolSettings.Pattern.TEXTURE)) {
            strokeSettings = settings.size(Math.min(44, Math.max(30, raw.maximum)))
                    .minimum(Math.min(26, Math.max(16, raw.minimum)))
                    .strength(Math.max(settings.strength, settings.pattern == ToolSettings.Pattern.TONE_SHADER ? 48 : 75));
            if (settings.pattern == ToolSettings.Pattern.TEXTURE) {
                strokeSettings = strokeSettings.textureScale(Math.min(settings.textureScale, 65));
            }
            widePatternPreview = true;
        }
        DrawingStroke stroke = ToolStrokes.create(doc, strokeSettings, 0, wet, transparent, false, smoothEdges, ink,
                directionalCalligraphy, 0f, 1f, dryMode, tiltPencil);
        if (widePatternPreview) {
            for (int i = 0; i <= 24; i++) {
                float t = i / 24f;
                float x = 22f + (WIDTH - 44f) * t;
                float y = HEIGHT * 0.5f - (float)Math.sin(t * Math.PI * 2.0) * 6f;
                stroke.sample(x, y, 0.15f + 0.30f * (float)Math.sin(t * Math.PI), 0f, 0f);
            }
            stroke.finish();
        } else if (settings.tool == ToolSettings.Tool.AIRBRUSH && settings.pattern == ToolSettings.Pattern.RIBBON) {
            // Draw a folded Z-ribbon so both dark front and light back sides are visible in the preview.
            float[][] pts = {
                {24f, 12f, 0.20f}, {92f, 11f, 0.36f}, {168f, 12f, 0.38f}, {182f, 18f, 0.36f},
                {150f, 25f, 0.36f}, {72f, 27f, 0.36f}, {44f, 32f, 0.34f},
                {78f, 37f, 0.36f}, {154f, 37f, 0.34f}, {194f, 36f, 0.16f}
            };
            for (int i = 0; i < pts.length; i++) {
                stroke.sample(pts[i][0], pts[i][1], pts[i][2], 0f, 0f);
            }
            stroke.finish();
        } else {
            int steps = 28;
            float startX = 18f, endX = WIDTH - 18f;
            float midY = HEIGHT / 2f;
            float amp = HEIGHT * 0.22f;
            for (int i = 0; i <= steps; i++) {
                float t = i / (float) steps;
                float x = startX + (endX - startX) * t;
                float y = midY - (float) Math.sin(t * Math.PI * 2.0) * amp;
                // Pressure ramps from light (.08) to firm (.44) and back to light (.08).
                float envelope = (float) Math.sin(t * Math.PI);
                float pressure = 0.08f + 0.36f * envelope;
                float tiltX = tiltPencil ? (15f + 45f * t) : (settings.followsTilt() ? 18f : 0f);
                float tiltY = tiltPencil ? 0f : (settings.followsTilt() ? -12f : 0f);
                stroke.sample(x, y, pressure, tiltX, tiltY);
            }
            stroke.finish();
        }
        if (wet != null) {
            for (int step = 0; step < 3; step++) if (!wet.advance(false)) break;
        }

        int[] pixels = new int[WIDTH * HEIGHT];
        for (int y = 0; y < HEIGHT; y++) {
            for (int x = 0; x < WIDTH; x++) {
                int tone = doc.compositeTone(x, y);
                pixels[y * WIDTH + x] = DotPattern.pixel(tone, x, y);
            }
        }
        Bitmap bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888);
        bitmap.setPixels(pixels, 0, WIDTH, 0, 0, WIDTH, HEIGHT);
        return bitmap;
    }
}
