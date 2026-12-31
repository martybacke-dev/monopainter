package io.github.mpdairy.monopaint;

import android.content.Context;
import android.content.res.AssetManager;
import android.graphics.Typeface;
import android.os.Environment;
import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Discovers and caches all available scalable fonts: 32 curated open-source fonts bundled in
 * {@code assets/fonts/}, Android system fonts, and user-added {@code .ttf}/{@code .otf} files
 * from {@code Document/MonoPaint/Fonts}. Also manages persisted favorites.
 */
final class FontCatalog {
    enum Category {
        FAVORITES("★ Favorites"),
        ALL("All"),
        SANS("Sans"),
        SERIF("Serif"),
        SCRIPT("Script"),
        DISPLAY("Display"),
        MONO("Mono"),
        SYSTEM("System"),
        CUSTOM("Custom");

        final String label;
        Category(String label) { this.label = label; }
    }

    static final class FontEntry {
        final String id;
        final String name;
        final Category category;
        final String assetPath; // non-null for bundled fonts
        final File file;        // non-null for system / custom file fonts
        final Typeface builtin; // non-null for Android default families

        FontEntry(String id, String name, Category category, String assetPath, File file, Typeface builtin) {
            this.id = id;
            this.name = name;
            this.category = category;
            this.assetPath = assetPath;
            this.file = file;
            this.builtin = builtin;
        }
    }

    private final Context context;
    private final PaintPreferences prefs;
    private final Map<String, FontEntry> byId = new LinkedHashMap<>();
    private final Map<String, Typeface> cache = new HashMap<>();
    private final Set<String> favorites = new HashSet<>();

    FontCatalog(Context context, PaintPreferences prefs) {
        this.context = context.getApplicationContext();
        this.prefs = prefs;
        favorites.addAll(prefs.textFavoriteFonts());
        loadBundled();
        loadSystem();
        loadCustom();
    }

    /** Re-scans custom font folder in case the user dropped new TTF/OTF files. */
    void refreshCustom() {
        loadCustom();
    }

    private void addBundled(String key, String name, Category cat, String file) {
        String id = "bundled:" + key;
        byId.put(id, new FontEntry(id, name, cat, "fonts/" + file, null, null));
    }

    private void loadBundled() {
        // Sans-serif
        addBundled("Inter", "Inter", Category.SANS, "Inter.ttf");
        addBundled("Montserrat", "Montserrat", Category.SANS, "Montserrat.ttf");
        addBundled("Oswald", "Oswald", Category.SANS, "Oswald.ttf");
        addBundled("Quicksand", "Quicksand", Category.SANS, "Quicksand.ttf");
        addBundled("SpaceGrotesk", "Space Grotesk", Category.SANS, "SpaceGrotesk.ttf");
        addBundled("BebasNeue", "Bebas Neue", Category.SANS, "BebasNeue.ttf");
        // Serif & Slab
        addBundled("PlayfairDisplay", "Playfair Display", Category.SERIF, "PlayfairDisplay.ttf");
        addBundled("Lora", "Lora", Category.SERIF, "Lora.ttf");
        addBundled("Cinzel", "Cinzel", Category.SERIF, "Cinzel.ttf");
        addBundled("AbrilFatface", "Abril Fatface", Category.SERIF, "AbrilFatface.ttf");
        addBundled("Arvo", "Arvo Slab", Category.SERIF, "Arvo.ttf");
        addBundled("AlfaSlabOne", "Alfa Slab One", Category.SERIF, "AlfaSlabOne.ttf");
        // Handwriting & Script
        addBundled("Pacifico", "Pacifico", Category.SCRIPT, "Pacifico.ttf");
        addBundled("DancingScript", "Dancing Script", Category.SCRIPT, "DancingScript.ttf");
        addBundled("Caveat", "Caveat", Category.SCRIPT, "Caveat.ttf");
        addBundled("GreatVibes", "Great Vibes", Category.SCRIPT, "GreatVibes.ttf");
        addBundled("Sacramento", "Sacramento", Category.SCRIPT, "Sacramento.ttf");
        addBundled("Satisfy", "Satisfy", Category.SCRIPT, "Satisfy.ttf");
        addBundled("ShadowsIntoLight", "Shadows Into Light", Category.SCRIPT, "ShadowsIntoLight.ttf");
        addBundled("AmaticSC", "Amatic SC", Category.SCRIPT, "AmaticSC.ttf");
        // Display, Brush & Art
        addBundled("PermanentMarker", "Permanent Marker", Category.DISPLAY, "PermanentMarker.ttf");
        addBundled("Bangers", "Bangers", Category.DISPLAY, "Bangers.ttf");
        addBundled("Lobster", "Lobster", Category.DISPLAY, "Lobster.ttf");
        addBundled("Righteous", "Righteous", Category.DISPLAY, "Righteous.ttf");
        addBundled("PoiretOne", "Poiret One", Category.DISPLAY, "PoiretOne.ttf");
        addBundled("Monoton", "Monoton", Category.DISPLAY, "Monoton.ttf");
        addBundled("BlackOpsOne", "Black Ops One", Category.DISPLAY, "BlackOpsOne.ttf");
        addBundled("UnifrakturMaguntia", "Gothic Blackletter", Category.DISPLAY, "UnifrakturMaguntia.ttf");
        addBundled("PressStart2P", "Press Start Pixel", Category.DISPLAY, "PressStart2P.ttf");
        // Monospace
        addBundled("JetBrainsMono", "JetBrains Mono", Category.MONO, "JetBrainsMono.ttf");
        addBundled("SpecialElite", "Special Elite Typewriter", Category.MONO, "SpecialElite.ttf");
        addBundled("CourierPrime", "Courier Prime", Category.MONO, "CourierPrime.ttf");
    }

    private void loadSystem() {
        byId.put("sys:sans", new FontEntry("sys:sans", "Android Sans", Category.SYSTEM, null, null, Typeface.SANS_SERIF));
        byId.put("sys:serif", new FontEntry("sys:serif", "Android Serif", Category.SYSTEM, null, null, Typeface.SERIF));
        byId.put("sys:mono", new FontEntry("sys:mono", "Android Monospace", Category.SYSTEM, null, null, Typeface.MONOSPACE));

        File sysDir = new File("/system/fonts");
        File[] files = sysDir.listFiles();
        if (files == null) return;
        List<File> sorted = new ArrayList<>();
        for (File f : files) {
            if (!f.isFile()) continue;
            String n = f.getName();
            String lower = n.toLowerCase(Locale.ROOT);
            if (!lower.endsWith(".ttf") && !lower.endsWith(".otf")) continue;
            // Skip emoji, symbols, math, and secondary weight/italic variants to keep the system list clean.
            if (lower.contains("emoji") || lower.contains("symbol") || lower.contains("clock")
                    || lower.contains("italic") || lower.contains("bold") || lower.contains("thin")
                    || lower.contains("light") || lower.contains("medium") || lower.contains("black")
                    || lower.contains("condensed") || lower.contains("fallback")
                    || lower.startsWith("noto") && !lower.contains("serif-regular") && !lower.contains("sans-regular")
                    && !lower.contains("cjk")) {
                continue;
            }
            sorted.add(f);
        }
        Collections.sort(sorted, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
        for (File f : sorted) {
            String base = stripExtension(f.getName()).replace("-Regular", "").replace("_Regular", "");
            String pretty = prettifyFontName(base);
            String id = "sysfile:" + f.getName();
            if (!byId.containsKey(id)) {
                byId.put(id, new FontEntry(id, pretty, Category.SYSTEM, null, f, null));
            }
        }
    }

    private void loadCustom() {
        File ext = Environment.getExternalStorageDirectory();
        if (ext == null) return;
        File[] dirs = {
                new File(ext, "Document/MonoPaint/Fonts"),
                new File(ext, "Documents/MonoPaint/Fonts")
        };
        for (File dir : dirs) {
            if (!dir.isDirectory()) continue;
            File[] files = dir.listFiles();
            if (files == null) continue;
            List<File> sorted = new ArrayList<>();
            for (File f : files) {
                if (!f.isFile()) continue;
                String lower = f.getName().toLowerCase(Locale.ROOT);
                if (lower.endsWith(".ttf") || lower.endsWith(".otf")) sorted.add(f);
            }
            Collections.sort(sorted, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
            for (File f : sorted) {
                String id = "custom:" + f.getName();
                if (!byId.containsKey(id)) {
                    byId.put(id, new FontEntry(id, prettifyFontName(stripExtension(f.getName())),
                            Category.CUSTOM, null, f, null));
                }
            }
        }
    }

    FontEntry byId(String id) {
        if (id != null && byId.containsKey(id)) return byId.get(id);
        FontEntry fallback = byId.get(TextSettings.DEFAULT_FONT_ID);
        return fallback != null ? fallback : byId.values().iterator().next();
    }

    List<FontEntry> all() {
        return new ArrayList<>(byId.values());
    }

    /** Returns entries matching {@code category}, with favorites pinned at the top for {@link Category#ALL}. */
    List<FontEntry> list(Category category) {
        List<FontEntry> result = new ArrayList<>();
        if (category == Category.FAVORITES) {
            for (FontEntry e : byId.values()) if (favorites.contains(e.id)) result.add(e);
            return result;
        }
        if (category == Category.ALL) {
            for (FontEntry e : byId.values()) if (favorites.contains(e.id)) result.add(e);
            for (FontEntry e : byId.values()) if (!favorites.contains(e.id)) result.add(e);
            return result;
        }
        for (FontEntry e : byId.values()) if (e.category == category) result.add(e);
        return result;
    }

    boolean isFavorite(String id) { return favorites.contains(id); }

    boolean toggleFavorite(String id) {
        boolean nowFav;
        if (favorites.contains(id)) {
            favorites.remove(id);
            nowFav = false;
        } else {
            favorites.add(id);
            nowFav = true;
        }
        prefs.setTextFavoriteFonts(favorites);
        return nowFav;
    }

    boolean hasCustomFonts() {
        for (FontEntry e : byId.values()) if (e.category == Category.CUSTOM) return true;
        return false;
    }

    Typeface typeface(String id) {
        FontEntry entry = byId(id);
        Typeface cached = cache.get(entry.id);
        if (cached != null) return cached;
        Typeface loaded = null;
        try {
            if (entry.assetPath != null) {
                AssetManager assets = context.getAssets();
                loaded = Typeface.createFromAsset(assets, entry.assetPath);
            } else if (entry.file != null && entry.file.canRead()) {
                loaded = Typeface.createFromFile(entry.file);
            } else if (entry.builtin != null) {
                loaded = entry.builtin;
            }
        } catch (RuntimeException ignored) {
            loaded = null;
        }
        if (loaded == null) loaded = Typeface.SANS_SERIF;
        cache.put(entry.id, loaded);
        return loaded;
    }

    private static String stripExtension(String name) {
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    private static String prettifyFontName(String raw) {
        String s = raw.replace('_', ' ').replace('-', ' ').trim();
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (i > 0 && Character.isUpperCase(c) && Character.isLowerCase(s.charAt(i - 1))) {
                out.append(' ');
            }
            out.append(c);
        }
        return out.toString().replaceAll("\\s+", " ").trim();
    }
}
