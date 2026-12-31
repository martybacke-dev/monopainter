package io.github.mpdairy.monopaint;

import java.io.ByteArrayInputStream;
import java.io.FileInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/** Validates {@code app/src/main/assets/tooltips.properties} and {@link TooltipCatalog}. */
public final class TooltipCatalogChecks {
    private static final String[] EXPECTED_KEYS = {
        // Header & Color Bar
        "header.menu", "header.undo", "header.redo", "header.rotate",
        "header.masking_fluid", "header.peel_mask", "header.watercolor", "header.wetness",
        "header.eyedropper", "header.shade_picker", "header.erase_mode",
        "header.transparent", "header.opaque",
        "header.previous_page", "header.next_page", "header.page_number",
        "header.page_actions", "header.pages_compact",
        // Page Actions Panel
        "page.add", "page.duplicate", "page.delete", "page.clear", "page.clear_layer",
        // Main File Menu
        "menu.new", "menu.open", "menu.save_as", "menu.import_image",
        "menu.export_png", "menu.fullscreen", "menu.settings", "menu.users_guide",
        // Side Toolbar
        "tool.brush", "tool.brush_pen", "tool.pencil", "tool.airbrush",
        "tool.fill", "tool.shapes", "tool.eraser", "tool.soften", "tool.lasso",
        "toolbar.layers", "toolbar.grid", "toolbar.zoom", "toolbar.palette", "toolbar.palette_swatch", "toolbar.preset",
        // Tool Settings Variants & Controls
        "variant.brush_pen.dry", "variant.brush_pen.wet",
        "variant.head.round", "variant.head.flat", "variant.head.filbert",
        "variant.fill.flat", "variant.fill.linear", "variant.fill.circular",
        "variant.shape.line", "variant.shape.rectangle", "variant.shape.square",
        "variant.shape.oval", "variant.shape.circle",
        "tool_setting.min_size", "tool_setting.max_size", "tool_setting.brush_height",
        "tool_setting.pressure_response", "tool_setting.oil_paint",
        "tool_setting.loading_speed", "tool_setting.minimum_load",
        "tool_setting.hardness", "tool_setting.broaden_tilt", "tool_setting.upright_tip",
        "tool_setting.softness", "tool_setting.strength", "tool_setting.carry",
        "tool_setting.hold_ink", "tool_setting.coverage", "tool_setting.flow",
        "tool_setting.tolerance", "tool_setting.shape_outline", "tool_setting.shape_filled",
        "tool_setting.outline_width", "tool_setting.add_to_toolbar",
        "tool_setting.delete_preset", "tool_setting.close",
        "tool_setting.texture_preview", "tool_setting.reset_fill",
        "tool_setting.brush_cursor", "tool_setting.ignore_system_cursor",
        "toolbar.brush_slot", "brush_slot.add", "brush_slot.browse", "brush_slot.remove",
        "brush_dialog.favorite", "brush_dialog.delete",
        "tool_setting.brush_favorite", "tool_setting.copy_brush", "tool_setting.reset_brush",
        "settings.brush_slots",
        // Layers Panel
        "layers.add", "layers.done", "layers.select", "layers.visibility",
        "layers.opacity", "layers.move_up", "layers.move_down",
        "layers.rename", "layers.merge", "layers.delete", "layers.paper",
        // Palette Editor
        "palette.close", "palette.cell", "palette.add_cell", "palette.trash",
        // Settings Dialog
        "settings.hand_right", "settings.hand_left", "settings.rotate",
        "settings.text_medium", "settings.text_large", "settings.tooltip_duration",
        "settings.wet_gravity", "settings.smooth_edges",
        "settings.brush_cursor_off", "settings.brush_cursor_hover", "settings.brush_cursor_drawing",
        "settings.brush_cursor_thickness", "settings.brush_cursor_thickness_reset",
        "settings.drawing_fast", "settings.drawing_android", "settings.simulate",
        "settings.toolbar_visible", "settings.toolbar_move_up", "settings.toolbar_move_down",
        // Paper Texture Dialog
        "paper.sample", "paper.type.none", "paper.type.cold_press",
        "paper.type.rough_watercolor", "paper.type.canvas_weave", "paper.type.laid_paper",
        "paper.strength", "paper.scale", "paper.default",
        // Fullscreen & Canvas Choice
        "fullscreen.all", "fullscreen.colors_only", "fullscreen.tools_only",
        "fullscreen.canvas_only", "fullscreen.keep_size", "fullscreen.expand_canvas",
        // File Browser, Image Import & PNG Export
        "browser.up", "browser.new_folder", "browser.name",
        "import.turn_left", "import.turn_right", "import.current_layer",
        "import.new_layer", "import.fit_page", "import.actual_size",
        "export.this_page", "export.all_pages", "export.format_png", "export.format_pdf",
        "export.format_zip", "export.name", "export.dithered",
        "export.size_preset", "export.size_custom", "export.change_folder", "export.include_guide",
        // Guide Grid Panel
        "grid.done", "grid.visible", "grid.lock", "grid.edit_handles",
        "grid.type.orthogonal", "grid.type.isometric", "grid.type.curvilinear",
        "grid.type.perspective_1pt", "grid.type.perspective_2pt", "grid.type.perspective_3pt",
        "grid.style_lines", "grid.style_dots", "grid.spacing", "grid.spacing_preset", "grid.angle",
        "grid.iso_angle", "grid.iso_verticals",
        "grid.curvilinear.5pt", "grid.curvilinear.4pt_v", "grid.curvilinear.4pt_h",
        "grid.density", "grid.radius", "grid.vp_spread", "grid.vp3_offset",
        "grid.horizon", "grid.lock_horizon", "grid.above", "grid.below",
        "grid.opacity", "grid.opacity_set_default", "grid.opacity_reset_default",
        "grid.thickness", "grid.thickness_set_default", "grid.thickness_reset_default", "grid.reset"
    };

    public static void main(String[] args) throws Exception {
        TooltipCatalog catalog;
        try (InputStream in = new FileInputStream("app/src/main/assets/" + TooltipCatalog.ASSET_NAME)) {
            catalog = TooltipCatalog.load(in);
        }

        check(catalog.holdDelayMs() == 1000, "hold_delay_ms should default to 1000");
        check(catalog.dismissDelayMs() == 5000, "dismiss_delay_ms should default to 5000");
        check(catalog.defaultDismissSeconds() == 5, "defaultDismissSeconds should be 5");
        check(catalog.text("nonexistent.key") == null, "Missing key must return null");
        check(catalog.text(null) == null, "Null key must return null");

        for (String key : EXPECTED_KEYS) {
            String value = catalog.text(key);
            check(value != null && !value.isEmpty(), "Missing tooltip key: " + key);
            check(value.length() >= 15, "Tooltip text looks too short/generic for " + key + ": " + value);
        }

        // Verify multi-line \n parsing and custom timing overrides.
        String sample = "hold_delay_ms = 1200\ndismiss_delay_ms = 7000\nsample.tip = Line one\\nLine two\n";
        TooltipCatalog parsed = TooltipCatalog.load(new ByteArrayInputStream(sample.getBytes(StandardCharsets.UTF_8)));
        check(parsed.holdDelayMs() == 1200, "Custom hold_delay_ms failed");
        check(parsed.dismissDelayMs() == 7000, "Custom dismiss_delay_ms failed");
        check(parsed.defaultDismissSeconds() == 7, "Custom defaultDismissSeconds failed");
        check("Line one\nLine two".equals(parsed.text("sample.tip")), "Multi-line parsing failed");
        check(parsed.keys().size() == 1 && parsed.keys().contains("sample.tip"), "keys() should exclude timing keys");

        System.out.println("PASS: TooltipCatalogChecks (" + EXPECTED_KEYS.length + " required keys verified)");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
