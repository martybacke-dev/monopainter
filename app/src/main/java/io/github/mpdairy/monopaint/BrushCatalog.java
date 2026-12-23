package io.github.mpdairy.monopaint;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.UUID;

/**
 * Shared catalog of built-in and user-created brushes.
 * Pure Java so host unit checks can exercise catalog, favorite, copy, reset,
 * and migration logic without Android.
 */
final class BrushCatalog {
    static final String CATEGORY_LEGACY = "Legacy";
    static final String CATEGORY_SUPERNOTE_NOTE = "Supernote Note";
    static final String CATEGORY_CUSTOM = "Custom";
    static final int MAX_CUSTOM_BRUSHES = 200;

    enum IconKind {
        DEFAULT, NEEDLE_PEN, INK_PEN, CALLIGRAPHY_PEN, MARKER
    }

    static final String ID_ROUND_BRUSH = "builtin:round_brush";
    static final String ID_FLAT_BRUSH = "builtin:flat_brush";
    static final String ID_FILBERT_BRUSH = "builtin:filbert_brush";
    static final String ID_OIL_FILBERT = "builtin:oil_filbert";
    static final String ID_DRY_BRUSH_PEN = "builtin:dry_brush_pen";
    static final String ID_WET_BRUSH_PEN = "builtin:wet_brush_pen";
    static final String ID_PENCIL = "builtin:pencil";
    static final String ID_AIRBRUSH = "builtin:airbrush";

    static final String ID_NOTE_NEEDLE_PEN = "builtin:note_needle_pen";
    static final String ID_NOTE_INK_PEN = "builtin:note_ink_pen";
    static final String ID_NOTE_CALLIGRAPHY_PEN = "builtin:note_calligraphy_pen";
    static final String ID_NOTE_MARKER = "builtin:note_marker";

    private final LinkedHashMap<String, BrushEntry> entries = new LinkedHashMap<>();

    BrushCatalog() {
        addBuiltin(ID_ROUND_BRUSH, "Round Brush", CATEGORY_LEGACY,
                ToolSettings.defaults(ToolSettings.Tool.BRUSH, ToolSettings.Head.ROUND));
        addBuiltin(ID_FLAT_BRUSH, "Flat Brush", CATEGORY_LEGACY,
                ToolSettings.defaults(ToolSettings.Tool.BRUSH, ToolSettings.Head.FLAT));
        addBuiltin(ID_FILBERT_BRUSH, "Filbert Brush", CATEGORY_LEGACY,
                ToolSettings.defaults(ToolSettings.Tool.BRUSH, ToolSettings.Head.FILBERT));
        addBuiltin(ID_OIL_FILBERT, "Oil Filbert", CATEGORY_LEGACY,
                ToolSettings.defaults(ToolSettings.Tool.BRUSH, ToolSettings.Head.FILBERT).oilPaint(true));
        addBuiltin(ID_DRY_BRUSH_PEN, "Dry Brush Pen", CATEGORY_LEGACY,
                ToolSettings.defaults(ToolSettings.Tool.BRUSH_PEN));
        addBuiltin(ID_WET_BRUSH_PEN, "Wet Brush Pen", CATEGORY_LEGACY,
                ToolSettings.defaults(ToolSettings.Tool.WET_BRUSH_PEN));
        addBuiltin(ID_PENCIL, "Graphite Pencil", CATEGORY_LEGACY,
                ToolSettings.defaults(ToolSettings.Tool.PENCIL));
        addBuiltin(ID_AIRBRUSH, "Soft Airbrush", CATEGORY_LEGACY,
                ToolSettings.defaults(ToolSettings.Tool.AIRBRUSH));

        addNoteBuiltin(ID_NOTE_NEEDLE_PEN, "Needle-point Pen",
                NotePenProfile.defaults(NotePenProfile.Kind.NEEDLE_POINT), IconKind.NEEDLE_PEN, true);
        addNoteBuiltin(ID_NOTE_INK_PEN, "Ink Pen",
                NotePenProfile.defaults(NotePenProfile.Kind.INK_PEN), IconKind.INK_PEN, false);
        addNoteBuiltin(ID_NOTE_CALLIGRAPHY_PEN, "Calligraphy Pen",
                NotePenProfile.defaults(NotePenProfile.Kind.CALLIGRAPHY_PEN), IconKind.CALLIGRAPHY_PEN, false);
        addNoteBuiltin(ID_NOTE_MARKER, "Marker",
                NotePenProfile.defaults(NotePenProfile.Kind.MARKER), IconKind.MARKER, false);
    }

    private void addBuiltin(String id, String name, String category, ToolSettings defaults) {
        addBuiltin(id, name, category, defaults, IconKind.DEFAULT, false);
    }

    private void addBuiltin(String id, String name, String category, ToolSettings defaults,
                            IconKind iconKind, boolean monoline) {
        entries.put(id, new BrushEntry(id, name, category, true, false, defaults, defaults, iconKind, monoline, null));
    }

    private void addNoteBuiltin(String id, String name, NotePenProfile profile,
                                IconKind iconKind, boolean monoline) {
        ToolSettings defaults = profile.toToolSettings();
        entries.put(id, new BrushEntry(id, name, CATEGORY_SUPERNOTE_NOTE, true, false, defaults, defaults,
                iconKind, monoline, profile));
    }

    static boolean isBrushTool(ToolSettings.Tool tool) {
        return tool != null && (tool.brush || tool.water
                || tool == ToolSettings.Tool.PENCIL || tool == ToolSettings.Tool.AIRBRUSH);
    }

    List<BrushEntry> entries() {
        return Collections.unmodifiableList(new ArrayList<>(entries.values()));
    }

    List<BrushEntry> favorites() {
        ArrayList<BrushEntry> list = new ArrayList<>();
        for (BrushEntry entry : entries.values()) {
            if (entry.favorite) list.add(entry);
        }
        return list;
    }

    List<String> categories() {
        LinkedHashSet<String> cats = new LinkedHashSet<>();
        for (BrushEntry entry : entries.values()) cats.add(entry.category);
        return new ArrayList<>(cats);
    }

    List<BrushEntry> inCategory(String category) {
        ArrayList<BrushEntry> list = new ArrayList<>();
        for (BrushEntry entry : entries.values()) {
            if (entry.category.equals(category)) list.add(entry);
        }
        return list;
    }

    BrushEntry byId(String id) {
        return id == null ? null : entries.get(id);
    }

    BrushEntry require(String id) {
        BrushEntry entry = byId(id);
        if (entry == null) throw new IllegalArgumentException("Brush no longer exists");
        return entry;
    }

    int customCount() {
        int count = 0;
        for (BrushEntry entry : entries.values()) if (!entry.builtin) count++;
        return count;
    }

    void edit(String id, ToolSettings settings) {
        BrushEntry entry = require(id);
        settings = settings.automaticHead();
        if (!isBrushTool(settings.tool)) throw new IllegalArgumentException("Not a brush tool: " + settings.tool);
        entry.settings = settings;
    }

    void reset(String id) {
        BrushEntry entry = require(id);
        if (entry.noteProfile != null) {
            entry.noteProfile.restoreDefaults();
            entry.settings = entry.noteProfile.toToolSettings();
        } else {
            entry.settings = entry.defaultSettings;
        }
    }

    void setFavorite(String id, boolean favorite) {
        require(id).favorite = favorite;
    }

    BrushEntry copy(String sourceId, String newName) {
        BrushEntry source = require(sourceId);
        NotePenProfile clonedProfile = source.noteProfile != null ? source.noteProfile.copy() : null;
        return addCustom(UUID.randomUUID().toString(), validName(newName), CATEGORY_CUSTOM, true,
                source.settings, source.settings, source.iconKind, source.monoline, clonedProfile);
    }

    BrushEntry addCustom(String id, String name, String category, boolean favorite,
                         ToolSettings defaults, ToolSettings current) {
        return addCustom(id, name, category, favorite, defaults, current, IconKind.DEFAULT, false, null);
    }

    BrushEntry addCustom(String id, String name, String category, boolean favorite,
                         ToolSettings defaults, ToolSettings current, IconKind iconKind, boolean monoline) {
        return addCustom(id, name, category, favorite, defaults, current, iconKind, monoline, null);
    }

    BrushEntry addCustom(String id, String name, String category, boolean favorite,
                         ToolSettings defaults, ToolSettings current, IconKind iconKind, boolean monoline,
                         NotePenProfile noteProfile) {
        if (customCount() >= MAX_CUSTOM_BRUSHES) {
            throw new IllegalStateException("The brush library is full (" + MAX_CUSTOM_BRUSHES + " custom brushes)");
        }
        if (entries.containsKey(id)) throw new IllegalArgumentException("Duplicate brush ID: " + id);
        if (!isBrushTool(defaults.tool) || !isBrushTool(current.tool)) {
            throw new IllegalArgumentException("Not a brush tool");
        }
        BrushEntry entry = new BrushEntry(id, validName(name),
                category == null || category.trim().isEmpty() ? CATEGORY_CUSTOM : category.trim(),
                false, favorite, defaults.automaticHead(), current.automaticHead(),
                iconKind == null ? IconKind.DEFAULT : iconKind, monoline, noteProfile);
        entries.put(id, entry);
        return entry;
    }

    void rename(String id, String newName) {
        BrushEntry entry = require(id);
        if (entry.builtin) throw new IllegalArgumentException("Built-in brushes cannot be renamed");
        entry.name = validName(newName);
    }

    void delete(String id) {
        BrushEntry entry = require(id);
        if (entry.builtin) throw new IllegalArgumentException("Built-in brushes cannot be deleted");
        entries.remove(id);
    }

    /**
     * Imports any brush/brush-pen/pencil/airbrush custom presets from a legacy
     * {@link ToolLibrary} into the Custom category as favorites.
     */
    int migrateLegacyPresets(ToolLibrary legacy) {
        if (legacy == null) return 0;
        int imported = 0;
        for (ToolLibrary.Preset preset : legacy.presets()) {
            if (!isBrushTool(preset.settings.tool)) continue;
            if (entries.containsKey(preset.id)) continue;
            if (customCount() >= MAX_CUSTOM_BRUSHES) break;
            ToolSettings normalized = preset.settings.isBrush() ? preset.settings.asBrush() : preset.settings;
            addCustom(preset.id, preset.name, CATEGORY_CUSTOM, true, normalized, normalized);
            imported++;
        }
        return imported;
    }

    static String validName(String name) {
        return ToolLibrary.validName(name);
    }

    static final class BrushEntry {
        final String id;
        String name;
        final String category;
        final boolean builtin;
        boolean favorite;
        final ToolSettings defaultSettings;
        ToolSettings settings;
        final IconKind iconKind;
        final boolean monoline;
        NotePenProfile noteProfile;

        BrushEntry(String id, String name, String category, boolean builtin, boolean favorite,
                   ToolSettings defaultSettings, ToolSettings settings) {
            this(id, name, category, builtin, favorite, defaultSettings, settings, IconKind.DEFAULT, false, null);
        }

        BrushEntry(String id, String name, String category, boolean builtin, boolean favorite,
                   ToolSettings defaultSettings, ToolSettings settings, IconKind iconKind, boolean monoline,
                   NotePenProfile noteProfile) {
            this.id = id;
            this.name = name;
            this.category = category;
            this.builtin = builtin;
            this.favorite = favorite;
            this.defaultSettings = defaultSettings;
            this.settings = settings;
            this.iconKind = iconKind == null ? IconKind.DEFAULT : iconKind;
            this.monoline = monoline;
            this.noteProfile = noteProfile;
        }

        boolean isModified() {
            return noteProfile != null ? noteProfile.isModified() : !settings.equals(defaultSettings);
        }

        String summary() {
            if (noteProfile != null) {
                String shade = NotePenProfile.shadeName(noteProfile.activeShade());
                switch (noteProfile.kind) {
                    case MARKER:
                        return shade + " · Pressure-sensitive flat";
                    case NEEDLE_POINT:
                        return NotePenProfile.formatMm(noteProfile.activeWidthTenths()) + " mm · " + shade + " · Fixed width";
                    case INK_PEN:
                        return NotePenProfile.formatMm(noteProfile.activeWidthTenths()) + " mm · " + shade + " · Pressure-sensitive";
                    case CALLIGRAPHY_PEN:
                        return NotePenProfile.formatMm(noteProfile.activeWidthTenths()) + " mm · " + shade + " · Broad nib";
                    default:
                        break;
                }
            }
            ToolSettings s = settings;
            StringBuilder out = new StringBuilder();
            if (monoline || s.minimum == s.maximum) {
                out.append(String.format(java.util.Locale.US, "%d px (%.1f mm) · Constant", s.maximum, s.maximum / 11.811f));
                if (s.isBrush() && s.head == ToolSettings.Head.FLAT) out.append(" · Flat");
                if (s.isBrush() && s.limitsPaint()) out.append(" · Oil");
                return out.toString();
            }
            out.append(s.minimum).append("–").append(s.maximum).append(" px");
            if (s.isBrush()) {
                out.append(" · ").append(s.head.label);
                if (s.limitsPaint()) out.append(" · Oil");
            } else if (s.tool == ToolSettings.Tool.PENCIL) {
                out.append(" · Hardness ").append(s.hardness).append("%");
            } else if (s.tool == ToolSettings.Tool.AIRBRUSH) {
                out.append(" · Soft ").append(s.softness).append("% · Flow ").append(s.strength).append("%");
            } else if (s.tool.water) {
                out.append(" · Pull ").append(s.strength).append("%");
                if (s.tool.flowing && s.clearWater) out.append(" · Water only");
            }
            return out.toString();
        }
    }
}
