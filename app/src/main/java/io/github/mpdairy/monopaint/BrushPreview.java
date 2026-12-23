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
    private static final int MAX_CACHE = 64;

    private static final LinkedHashMap<String, Bitmap> CACHE =
            new LinkedHashMap<String, Bitmap>(32, 0.75f, true) {
                @Override protected boolean removeEldestEntry(Map.Entry<String, Bitmap> eldest) {
                    return size() > MAX_CACHE;
                }
            };

    private BrushPreview() { }

    static Bitmap render(BrushCatalog.BrushEntry entry) {
        boolean calligraphy = entry != null && entry.noteProfile != null
                && entry.noteProfile.kind == NotePenProfile.Kind.CALLIGRAPHY_PEN;
        return render(entry == null ? null : entry.settings, calligraphy);
    }

    static Bitmap render(ToolSettings settings) {
        return render(settings, false);
    }

    static Bitmap render(ToolSettings settings, boolean directionalCalligraphy) {
        if (settings == null) settings = ToolSettings.defaults(ToolSettings.Tool.BRUSH);
        String key = settings.hashCode() + ":" + settings.tool + ":" + settings.head + ":"
                + settings.minimum + ":" + settings.maximum + ":" + settings.headThickness + ":"
                + settings.pressureResponse + ":" + settings.hardness + ":" + settings.softness + ":"
                + settings.strength + ":" + settings.limitsPaint() + ":" + directionalCalligraphy;
        synchronized (CACHE) {
            Bitmap cached = CACHE.get(key);
            if (cached != null && !cached.isRecycled()) return cached;
        }
        Bitmap bitmap = drawSample(settings, directionalCalligraphy);
        synchronized (CACHE) {
            CACHE.put(key, bitmap);
        }
        return bitmap;
    }

    private static Bitmap drawSample(ToolSettings raw, boolean directionalCalligraphy) {
        // Scale overly large brushes down slightly so the S-curve silhouette remains readable.
        int capMax = Math.min(raw.maximum, 32);
        int capMin = Math.min(raw.minimum, capMax);
        ToolSettings settings = raw;
        if (capMax != raw.maximum || capMin != raw.minimum) {
            settings = raw.size(capMax).minimum(capMin);
        }

        ToneDocument doc = new ToneDocument(WIDTH, HEIGHT);
        boolean isWater = settings.tool.water;
        WetWatercolor wet = settings.tool.flowing ? new WetWatercolor(doc) : null;
        BrushInk ink = settings.holdsInk() ? new BrushInk() : null;
        if (ink != null) ink.load(0);

        // Seed a light gray swatch under dry brush pen so its pulling action is visible.
        if (isWater && !settings.tool.flowing) {
            doc.begin();
            for (int y = 8; y < HEIGHT - 8; y++) {
                for (int x = 14; x < 72; x++) {
                    doc.setTone(x, y, 72);
                }
            }
            doc.finish();
        }

        DrawingStroke stroke = ToolStrokes.create(doc, settings, 0, wet, false, false, false, ink,
                directionalCalligraphy, 0f, 1f);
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
            float tiltX = settings.followsTilt() ? 18f : 0f;
            float tiltY = settings.followsTilt() ? -12f : 0f;
            stroke.sample(x, y, pressure, tiltX, tiltY);
        }
        stroke.finish();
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
