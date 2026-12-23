package io.github.mpdairy.monopaint;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Resolution presets and bounds for new paintings.
 *
 * <p>All upper bounds derive from {@link #MAX_LONG_SIDE} and {@link ToneDocument#MAX_PIXELS} so
 * tuning the ceiling down for performance requires changing only those constants.
 */
final class PagePresets {
    /** Largest allowed side for a new painting (easy to tune). */
    static final int MAX_LONG_SIDE = 4000;
    /** Largest allowed total pixel count (matches {@link ToneDocument#MAX_PIXELS}). */
    static final int MAX_PIXELS = ToneDocument.MAX_PIXELS;

    static final String KEY_SCREEN = "screen";
    static final String KEY_MEDIUM = "medium";
    static final String KEY_LARGE = "large";
    static final String KEY_LARGEST = "largest";
    static final String KEY_CUSTOM = "custom";

    static final class Preset {
        final String key;
        final String label;
        final int width;
        final int height;

        Preset(String key, String label, int width, int height) {
            this.key = key; this.label = label; this.width = width; this.height = height;
        }

        String summary() {
            double mp = (double)width * height / 1_000_000.0;
            return String.format(Locale.US, "%s — %d × %d (%.1f MP)", label, width, height, mp);
        }
    }

    /**
     * Builds ordered presets from the tablet's full screen size (smallest allowed) up to the
     * largest supported size in the same orientation, with two evenly spaced presets in between.
     */
    static List<Preset> forScreen(int screenWidth, int screenHeight) {
        int sw = Math.max(1, screenWidth), sh = Math.max(1, screenHeight);
        ArrayList<Preset> list = new ArrayList<>();
        list.add(new Preset(KEY_SCREEN, "Screen size", sw, sh));

        int longSide = Math.max(sw, sh);
        double maxBySide = (double)MAX_LONG_SIDE / longSide;
        double maxByArea = Math.sqrt((double)MAX_PIXELS / ((double)sw * sh));
        double maxScale = Math.min(maxBySide, maxByArea);
        if (maxScale <= 1.05) return list;

        int maxW = clampMax(round8(sw * maxScale), sw);
        int maxH = clampMax(round8(sh * maxScale), sh);
        while ((long)maxW * maxH > MAX_PIXELS || maxW > MAX_LONG_SIDE || maxH > MAX_LONG_SIDE) {
            if (maxW > sw) maxW = Math.max(sw, maxW - 8);
            if (maxH > sh) maxH = Math.max(sh, maxH - 8);
            if (maxW == sw && maxH == sh) break;
        }

        double mid1 = 1.0 + (maxScale - 1.0) / 3.0;
        double mid2 = 1.0 + (maxScale - 1.0) * 2.0 / 3.0;
        addIfDistinct(list, KEY_MEDIUM, "Medium", round8(sw * mid1), round8(sh * mid1), sw, sh, maxW, maxH);
        addIfDistinct(list, KEY_LARGE, "Large", round8(sw * mid2), round8(sh * mid2), sw, sh, maxW, maxH);
        if (maxW > sw || maxH > sh) list.add(new Preset(KEY_LARGEST, "Largest", maxW, maxH));
        return list;
    }

    private static void addIfDistinct(List<Preset> list, String key, String label,
                                      int w, int h, int minW, int minH, int maxW, int maxH) {
        w = Math.max(minW, Math.min(maxW, w));
        h = Math.max(minH, Math.min(maxH, h));
        if ((long)w * h > MAX_PIXELS) return;
        Preset prev = list.get(list.size() - 1);
        if ((w == prev.width && h == prev.height) || (w == maxW && h == maxH)) return;
        list.add(new Preset(key, label, w, h));
    }

    private static int round8(double value) { return Math.max(8, (int)(Math.round(value / 8.0) * 8)); }
    private static int clampMax(int value, int min) { return Math.max(min, Math.min(MAX_LONG_SIDE, value)); }

    /** Validates custom upright dimensions: at least the full screen size, at most the configured ceiling. */
    static String validate(int width, int height, int minWidth, int minHeight) {
        int minShort = Math.min(minWidth, minHeight), minLong = Math.max(minWidth, minHeight);
        int shortSide = Math.min(width, height), longSide = Math.max(width, height);
        if (width <= 0 || height <= 0) return "Enter positive pixel dimensions.";
        if (shortSide < minShort || longSide < minLong) {
            return "Smallest allowed size is the screen size (" + minWidth + " × " + minHeight + ").";
        }
        if (longSide > MAX_LONG_SIDE) {
            return "Each side can be at most " + MAX_LONG_SIDE + " pixels.";
        }
        if ((long)width * height > MAX_PIXELS || !ToneDocument.validSize(width, height)) {
            return String.format(Locale.US, "Total area can be at most %.1f million pixels.", MAX_PIXELS / 1_000_000.0);
        }
        return null;
    }

    private PagePresets() {}
}
