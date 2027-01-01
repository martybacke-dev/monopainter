package io.github.mpdairy.monopaint;

import android.content.SharedPreferences;
import java.util.ArrayList;
import java.util.List;

/**
 * Typed access to the app's saved settings. Every read goes to {@link SharedPreferences},
 * so values written elsewhere are always current. Key names are part of the installed
 * app's saved state; keep them unchanged.
 */
final class PaintPreferences {
    static final String FILE = "painting";
    final SharedPreferences store;
    PaintPreferences(SharedPreferences store) { this.store = store; }

    private boolean flag(String key, boolean fallback) { return store.getBoolean(key, fallback); }
    private void setFlag(String key, boolean value) { store.edit().putBoolean(key, value).apply(); }

    /** Left-handed layout: the toolbar sits on the right. */
    boolean toolboxRight() { return flag("toolbox_right", false); }
    void setToolboxRight(boolean value) { setFlag("toolbox_right", value); }
    boolean largeSettingsText() { return flag("large_settings_text", false); }
    void setLargeSettingsText(boolean value) { setFlag("large_settings_text", value); }
    /** How long a tooltip stays visible after releasing the pen or finger, in seconds. */
    int tooltipDismissSeconds(int fallbackSeconds) {
        int clampedFallback = Math.max(TooltipCatalog.MIN_DISMISS_SECONDS,
                Math.min(TooltipCatalog.MAX_DISMISS_SECONDS, fallbackSeconds));
        int saved = store.getInt("tooltip_dismiss_seconds", clampedFallback);
        return Math.max(TooltipCatalog.MIN_DISMISS_SECONDS, Math.min(TooltipCatalog.MAX_DISMISS_SECONDS, saved));
    }
    void setTooltipDismissSeconds(int seconds) {
        int clamped = Math.max(TooltipCatalog.MIN_DISMISS_SECONDS, Math.min(TooltipCatalog.MAX_DISMISS_SECONDS, seconds));
        store.edit().putInt("tooltip_dismiss_seconds", clamped).apply();
    }
    int tooltipDismissMs(int fallbackMs) {
        return tooltipDismissSeconds(Math.max(1, Math.round(fallbackMs / 1000f))) * 1000;
    }
    /** Preview a smaller tablet's layout (on a Manta, the Nomad's). The key predates other tablets. */
    boolean simulateSmallerPanel() { return flag("nomad_mode", false); }
    void setSimulateSmallerPanel(boolean value) { setFlag("nomad_mode", value); }
    /** Wet paint runs toward whichever page edge the tablet tilts down. */
    boolean wetGravity() { return flag("wet_gravity", true); }
    void setWetGravity(boolean value) { setFlag("wet_gravity", value); }
    /** Dry brush strokes anti-alias their edges, for cleaner exports. */
    boolean smoothEdges() { return flag("smooth_edges", false); }
    void setSmoothEdges(boolean value) { setFlag("smooth_edges", value); }
    /** Selecting a brush applies its natural paint mode (opaque, transparent glaze, watercolor, smooth edges). */
    boolean autoSwitchBrushMedium() { return flag("auto_switch_brush_medium", true); }
    void setAutoSwitchBrushMedium(boolean value) { setFlag("auto_switch_brush_medium", value); }
    /** Global brush cursor mode: off, hover only, or while drawing. */
    ToolSettings.CursorMode brushCursorMode() {
        String saved = store.getString("brush_cursor_mode", ToolSettings.CursorMode.OFF.name());
        try { return ToolSettings.CursorMode.valueOf(saved); }
        catch (IllegalArgumentException unknown) { return ToolSettings.CursorMode.OFF; }
    }
    void setBrushCursorMode(ToolSettings.CursorMode mode) {
        store.edit().putString("brush_cursor_mode", (mode == null ? ToolSettings.CursorMode.OFF : mode).name()).apply();
    }
    /** Brush cursor outline stroke thickness in pixels (1-6, default 1). */
    int brushCursorThickness() {
        return BrushCursor.clampThickness(store.getInt("brush_cursor_thickness", BrushCursor.DEFAULT_THICKNESS));
    }
    void setBrushCursorThickness(int px) {
        store.edit().putInt("brush_cursor_thickness", BrushCursor.clampThickness(px)).apply();
    }
    /** Whether the pen-only quick brush-size sliders beside the side panel are active. */
    boolean brushSizeSlidersEnabled() { return flag("brush_size_sliders_enabled", BrushSizeSliders.DEFAULT_ENABLED); }
    void setBrushSizeSlidersEnabled(boolean value) { setFlag("brush_size_sliders_enabled", value); }
    /** Whether the quick brush-size sliders appear only when the pen is within hover range. */
    boolean brushSizeSlidersHoverOnly() { return flag("brush_size_sliders_hover_only", BrushSizeSliders.DEFAULT_HOVER_ONLY); }
    void setBrushSizeSlidersHoverOnly(boolean value) { setFlag("brush_size_sliders_hover_only", value); }
    /** Resting opacity of the quick brush-size sliders (15-100%, default 25% faint). */
    int brushSizeSlidersOpacity() {
        return BrushSizeSliders.clampOpacity(store.getInt("brush_size_sliders_opacity", BrushSizeSliders.DEFAULT_OPACITY));
    }
    void setBrushSizeSlidersOpacity(int percent) {
        store.edit().putInt("brush_size_sliders_opacity", BrushSizeSliders.clampOpacity(percent)).apply();
    }
    /** Default paper texture for new blank drawings; None by default. */
    PaperTexture.Config defaultPaperTexture() {
        String name = store.getString("paper_texture", PaperTexture.Type.NONE.name());
        PaperTexture.Type type;
        try { type = PaperTexture.Type.valueOf(name); }
        catch (IllegalArgumentException unknown) { type = PaperTexture.Type.NONE; }
        int strength = Math.max(0, Math.min(100, store.getInt("paper_texture_strength", PaperTexture.DEFAULT_STRENGTH)));
        int scale = Math.max(PaperTexture.MIN_SCALE, Math.min(PaperTexture.MAX_SCALE, store.getInt("paper_texture_scale", PaperTexture.DEFAULT_SCALE)));
        return new PaperTexture.Config(type, strength, scale);
    }
    void setDefaultPaperTexture(PaperTexture.Config config) {
        store.edit().putString("paper_texture", config.type.name())
                .putInt("paper_texture_strength", config.strength)
                .putInt("paper_texture_scale", config.scale).apply();
    }
    /** Draw through Android instead of MonoPaint's fast e-ink path, for firmware that breaks it. */
    boolean androidDrawing() { return flag("android_drawing", false); }
    void setAndroidDrawing(boolean value) { setFlag("android_drawing", value); }
    /** The untested firmware build the user was last told about; empty before any. */
    String untestedFirmwareNoticed() { return store.getString("untested_firmware_noticed", ""); }
    void setUntestedFirmwareNoticed(String build) { store.edit().putString("untested_firmware_noticed", build).apply(); }
    /** The shared-storage folder the last imported picture came from. */
    String importFolder() { return store.getString("import_folder", "Download"); }
    void setImportFolder(String folder) { store.edit().putString("import_folder", folder).apply(); }
    /** Whether the last imported picture went on a new layer; the current layer at first. */
    boolean importNewLayer() { return flag("import_new_layer", false); }
    void setImportNewLayer(boolean value) { setFlag("import_new_layer", value); }
    /** Folder chosen for PNG exports, as a document-tree URI; empty means Pictures/MonoPaint. */
    String exportFolder() { return store.getString("export_folder", ""); }
    void setExportFolder(String uri) { store.edit().putString("export_folder", uri).apply(); }
    /** PNG exports use the screen's black and white dots instead of smooth grays. */
    boolean exportDithered() { return flag("export_dithered", false); }
    void setExportDithered(boolean value) { setFlag("export_dithered", value); }
    /** Dithered PNG size: "page", a Supernote's name to fill its screen, or "custom:" and a width. */
    String exportSize() { return store.getString("export_size", "page"); }
    void setExportSize(String size) { store.edit().putString("export_size", size).apply(); }
    /** Preferred format when exporting a single page: "png" or "pdf". */
    String exportSingleFormat() { return store.getString("export_single_format", "png"); }
    void setExportSingleFormat(String format) { store.edit().putString("export_single_format", format).apply(); }
    /** Preferred format when exporting all pages: "pdf" or "zip". */
    String exportAllFormat() { return store.getString("export_all_format", "pdf"); }
    void setExportAllFormat(String format) { store.edit().putString("export_all_format", format).apply(); }
    /** Last chosen preset key in the New Painting dialog ("screen" on first use). */
    String newPagePreset() { return store.getString("new_page_preset", PagePresets.KEY_SCREEN); }
    void setNewPagePreset(String key) { store.edit().putString("new_page_preset", key).apply(); }
    int newPageCustomWidth(int fallback) { return store.getInt("new_page_custom_w", fallback); }
    int newPageCustomHeight(int fallback) { return store.getInt("new_page_custom_h", fallback); }
    void setNewPageCustom(int width, int height) {
        store.edit().putInt("new_page_custom_w", width).putInt("new_page_custom_h", height).apply();
    }
    boolean navigationLocked() { return flag("navigation_locked", true); }
    void setNavigationLocked(boolean value) { setFlag("navigation_locked", value); }
    /** Whether the user has picked a shape, so Shapes shows that shape's icon. */
    boolean shapeChosen(boolean fallback) { return flag("shape_chosen", fallback); }
    /** Whether the toolbar's Brush pen selects the wet brush pen; the dry one at first. */
    boolean wetBrushPen() { return flag("wet_brush_pen", false); }
    void setWetBrushPen(boolean value) { setFlag("wet_brush_pen", value); }
    void setShapeChosen() { setFlag("shape_chosen", true); }

    /** Toolbar entries are {@code BRUSHES}, utility tool names plus {@code LAYERS}, {@code ZOOM} and {@code PALETTE}. */
    boolean toolbarItemVisible(String key) { return flag("tool_visible_" + key, true); }
    void setToolbarItemVisible(String key, boolean visible) { setFlag("tool_visible_" + key, visible); }
    /** Saved toolbar order, possibly missing newer entries or containing removed ones. */
    String[] toolbarOrder() { return store.getString("toolbar_order", "").split(","); }
    void setToolbarOrder(List<String> keys) { store.edit().putString("toolbar_order", String.join(",", keys)).apply(); }

    /** Number of brush slots shown on the toolbar, clamped to {@link BrushSlots#MIN_SLOTS}–{@link BrushSlots#MAX_SLOTS}. */
    boolean hasBrushSlotCountOverride() { return store.contains("brush_slot_count"); }
    int brushSlotCount(int fallback) {
        return BrushSlots.clampSlotCount(store.getInt("brush_slot_count", fallback));
    }
    void setBrushSlotCount(int count) {
        store.edit().putInt("brush_slot_count", BrushSlots.clampSlotCount(count)).apply();
    }

    static final int MAX_PALETTE_SHADES = 16;
    /** Saved palette shades; never empty unless the user deleted every shade. */
    ArrayList<Integer> paletteShades() {
        ArrayList<Integer> shades = new ArrayList<>();
        String saved = store.getString("palette_shades", "0,162,225,255");
        if (saved.isEmpty()) return shades;
        for (String item : saved.split(",")) {
            try {
                int value = Integer.parseInt(item);
                if (value >= 0 && value <= 255 && shades.size() < MAX_PALETTE_SHADES) shades.add(value);
            } catch (NumberFormatException ignored) { }
        }
        if (shades.isEmpty()) shades.add(0);
        return shades;
    }
    void setPaletteShades(List<Integer> shades) {
        StringBuilder value = new StringBuilder();
        for (int shade : shades) { if (value.length() > 0) value.append(','); value.append(shade); }
        store.edit().putString("palette_shades", value.toString()).apply();
    }

    /** Restores the saved color and canvas modes. */
    void loadPaint(PaintState state) {
        state.wetCanvas = flag("wet_canvas", false);
        state.transparentPaint = flag("transparent_paint", false);
        state.watercolor = flag("watercolor", false);
        state.eraseMode = flag("erase_mode", false);
        state.maskingFluid = flag("masking_fluid", false);
        state.wetness = Math.max(0, Math.min(100, store.getInt("canvas_wetness", 65)));
        // The slider alone wets the canvas: a dry one shows it at zero.
        if (state.wetness == 0 || !state.wetCanvas) { state.wetCanvas = false; state.wetness = 0; }
        state.gray = Math.max(0, Math.min(255, store.getInt("gray", 0)));
        state.brushInk.restore(store.getFloat("brush_ink", 0), 0);
        state.brushLoad.restore(store.getFloat("brush_load_ink", 0), store.getFloat("brush_load_tint", 1 - state.gray / 255f));
    }

    /** Saved tools and favorites, or a fresh library. Unreadable data is kept in a backup key. */
    ToolLibrary toolLibrary(Runnable unreadable) {
        ToolLibrary library = new ToolLibrary();
        library.edit(library.current().size(Math.max(2, Math.min(128, store.getInt("diameter", 64)))));
        String saved = store.getString("tools", null);
        if (saved == null) return library;
        try { return ToolLibrary.decode(java.util.Base64.getDecoder().decode(saved)); }
        catch (Exception error) {
            store.edit().putString("tools_unreadable_backup", saved).apply();
            unreadable.run();
            return library;
        }
    }

    void savePaint(PaintState state, ToolLibrary library) throws java.io.IOException {
        // "diameter" also seeds the brush size if the tool library is ever missing.
        store.edit().putInt("gray", state.gray).putInt("diameter", library.current().maximum)
                .putBoolean("wet_canvas", state.wetCanvas).putBoolean("transparent_paint", state.transparentPaint).putBoolean("watercolor", state.watercolor)
                .putBoolean("erase_mode", state.eraseMode).putBoolean("masking_fluid", state.maskingFluid).putFloat("brush_ink", state.brushInk.fullness())
                .putFloat("brush_load_ink", state.brushLoad.fullness()).putFloat("brush_load_tint", state.brushLoad.tint()).putInt("canvas_wetness", state.wetness)
                .putString("tools", java.util.Base64.getEncoder().encodeToString(library.encode())).apply();
    }

    /** Loads the brush catalog and slot layout, migrating legacy brush favorites on first run. */
    BrushSystemCodec.Decoded loadBrushSystem(ToolLibrary legacy, int defaultSlots, Runnable unreadable) {
        String saved = store.getString("brush_system_v1", null);
        if (saved == null) {
            BrushCatalog catalog = new BrushCatalog();
            catalog.migrateLegacyPresets(legacy);
            BrushSlots slots = new BrushSlots(brushSlotCount(defaultSlots));
            // Seed the built-in Legacy entries with the user's previous brush adjustments when present.
            if (legacy != null) {
                ToolSettings brushRound = legacy.builtin(ToolSettings.Tool.BRUSH);
                if (BrushCatalog.isBrushTool(brushRound.tool) && brushRound.head == ToolSettings.Head.ROUND) {
                    catalog.edit(BrushCatalog.ID_ROUND_BRUSH, brushRound);
                }
                ToolSettings dryPen = legacy.builtin(ToolSettings.Tool.BRUSH_PEN);
                if (BrushCatalog.isBrushTool(dryPen.tool)) catalog.edit(BrushCatalog.ID_DRY_BRUSH_PEN, dryPen);
                ToolSettings wetPen = legacy.builtin(ToolSettings.Tool.WET_BRUSH_PEN);
                if (BrushCatalog.isBrushTool(wetPen.tool)) catalog.edit(BrushCatalog.ID_WET_BRUSH_PEN, wetPen);
                ToolSettings pencil = legacy.builtin(ToolSettings.Tool.PENCIL);
                if (BrushCatalog.isBrushTool(pencil.tool)) catalog.edit(BrushCatalog.ID_PENCIL, pencil);
                ToolSettings airbrush = legacy.builtin(ToolSettings.Tool.AIRBRUSH);
                if (BrushCatalog.isBrushTool(airbrush.tool)) catalog.edit(BrushCatalog.ID_AIRBRUSH, airbrush);
                if (BrushCatalog.isBrushTool(legacy.current().tool)) {
                    ToolSettings.Tool t = legacy.current().tool;
                    if (t == ToolSettings.Tool.BRUSH_PEN || t == ToolSettings.Tool.WET_BRUSH_PEN) slots.selectSlot(1);
                    else if (t == ToolSettings.Tool.PENCIL) slots.selectSlot(2);
                    else if (t == ToolSettings.Tool.AIRBRUSH) slots.selectSlot(3);
                    else slots.selectSlot(0);
                } else {
                    slots.clearActiveSlot();
                }
            }
            return new BrushSystemCodec.Decoded(catalog, slots);
        }
        try {
            BrushSystemCodec.Decoded decoded = BrushSystemCodec.decode(java.util.Base64.getDecoder().decode(saved));
            decoded.slots.setVisibleCount(brushSlotCount(decoded.slots.visibleCount()));
            return decoded;
        } catch (Exception error) {
            store.edit().putString("brush_system_unreadable_backup", saved).apply();
            unreadable.run();
            BrushCatalog catalog = new BrushCatalog();
            BrushSlots slots = new BrushSlots(brushSlotCount(defaultSlots));
            return new BrushSystemCodec.Decoded(catalog, slots);
        }
    }

    void saveBrushSystem(BrushCatalog catalog, BrushSlots slots) throws java.io.IOException {
        store.edit().putString("brush_system_v1",
                java.util.Base64.getEncoder().encodeToString(BrushSystemCodec.encode(catalog, slots))).apply();
    }

    TimelapsePlan.Mode timelapseMode() {
        return TimelapsePlan.Mode.fromName(store.getString("timelapse_mode", TimelapsePlan.Mode.CANVAS_ONLY.name()));
    }
    void setTimelapseMode(TimelapsePlan.Mode mode) {
        store.edit().putString("timelapse_mode", (mode == null ? TimelapsePlan.Mode.CANVAS_ONLY : mode).name()).apply();
    }
    boolean timelapseDithered() { return flag("timelapse_dithered", false); }
    void setTimelapseDithered(boolean value) { setFlag("timelapse_dithered", value); }
    TimelapsePlan.DurationPreset timelapseDuration() {
        return TimelapsePlan.DurationPreset.fromName(store.getString("timelapse_duration", TimelapsePlan.DurationPreset.FULL.name()));
    }
    void setTimelapseDuration(TimelapsePlan.DurationPreset preset) {
        store.edit().putString("timelapse_duration", (preset == null ? TimelapsePlan.DurationPreset.FULL : preset).name()).apply();
    }
    int timelapseFps() { return TimelapsePlan.clampFps(store.getInt("timelapse_fps", TimelapsePlan.DEFAULT_FPS)); }
    void setTimelapseFps(int fps) { store.edit().putInt("timelapse_fps", TimelapsePlan.clampFps(fps)).apply(); }
    int timelapseHoldSeconds() {
        return TimelapsePlan.clampHoldSeconds(store.getInt("timelapse_hold_seconds", TimelapsePlan.DEFAULT_HOLD_SECONDS));
    }
    void setTimelapseHoldSeconds(int seconds) {
        store.edit().putInt("timelapse_hold_seconds", TimelapsePlan.clampHoldSeconds(seconds)).apply();
    }
    TimelapsePlan.ResolutionPreset timelapseResolution() {
        return TimelapsePlan.ResolutionPreset.fromName(store.getString("timelapse_resolution", TimelapsePlan.ResolutionPreset.P1080.name()));
    }
    void setTimelapseResolution(TimelapsePlan.ResolutionPreset preset) {
        store.edit().putString("timelapse_resolution", (preset == null ? TimelapsePlan.ResolutionPreset.P1080 : preset).name()).apply();
    }
    /** Whether newly drawn box-based shapes start locked to their default aspect ratio. */
    boolean shapeLockProportion() { return flag("shape_lock_proportion", false); }
    void setShapeLockProportion(boolean value) { setFlag("shape_lock_proportion", value); }
    /** Default guide grid darkness percentage (5–100%). */
    int defaultGridOpacity() {
        return Math.max(DrawingGuide.MIN_OPACITY, Math.min(DrawingGuide.MAX_OPACITY,
                store.getInt("default_grid_opacity", DrawingGuide.DEFAULT_OPACITY)));
    }
    void setDefaultGridOpacity(int value) {
        int clamped = Math.max(DrawingGuide.MIN_OPACITY, Math.min(DrawingGuide.MAX_OPACITY, value));
        store.edit().putInt("default_grid_opacity", clamped).apply();
    }
    /** Default guide grid line thickness in pixels (1–8 px). */
    int defaultGridLineThickness() {
        return Math.max(DrawingGuide.MIN_LINE_THICKNESS, Math.min(DrawingGuide.MAX_LINE_THICKNESS,
                store.getInt("default_grid_line_thickness", DrawingGuide.DEFAULT_LINE_THICKNESS)));
    }
    void setDefaultGridLineThickness(int value) {
        int clamped = Math.max(DrawingGuide.MIN_LINE_THICKNESS, Math.min(DrawingGuide.MAX_LINE_THICKNESS, value));
        store.edit().putInt("default_grid_line_thickness", clamped).apply();
    }
    /** Saved favorite font IDs for the Text tool. */
    java.util.Set<String> textFavoriteFonts() {
        java.util.Set<String> saved = store.getStringSet("text_favorite_fonts", null);
        return saved == null ? new java.util.HashSet<>() : new java.util.HashSet<>(saved);
    }
    void setTextFavoriteFonts(java.util.Set<String> ids) {
        store.edit().putStringSet("text_favorite_fonts", new java.util.HashSet<>(ids)).apply();
    }
    /** Last font chosen in the Text tool. */
    String lastTextFontId() {
        return store.getString("text_last_font_id", TextSettings.DEFAULT_FONT_ID);
    }
    void setLastTextFontId(String id) {
        store.edit().putString("text_last_font_id", id == null ? TextSettings.DEFAULT_FONT_ID : id).apply();
    }
    /** Whether the Text tool defaults to placing text on a new layer (false = current layer). */
    boolean textNewLayerDefault() { return flag("text_new_layer_default", false); }
    void setTextNewLayerDefault(boolean value) { setFlag("text_new_layer_default", value); }
}
