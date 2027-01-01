package io.github.mpdairy.monopaint;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * Regression guard that verifies no existing tools, brushes, toolbar entries,
 * or core features are accidentally removed by future updates.
 */
public final class FeatureGuardChecks {
    private static final String[] REQUIRED_TOOLBAR_TOOLS = {
            "ToolSettings.Tool.FILL",
            "ToolSettings.Tool.SHAPES",
            "ToolSettings.Tool.ERASER",
            "ToolSettings.Tool.SOFTEN",
            "ToolSettings.Tool.LASSO"
    };

    private static final String[] REQUIRED_TOOLBAR_ENTRIES = {
            "BRUSHES", "TEXT", "LAYERS", "GRID", "ZOOM", "PALETTE"
    };

    private static final String[] REQUIRED_BRUSH_IDS = {
            // Inking & Pens
            BrushCatalog.ID_INK_TECHNICAL, BrushCatalog.ID_INK_MONOLINE,
            BrushCatalog.ID_INK_GPEN, BrushCatalog.ID_INK_DIP,
            BrushCatalog.ID_INK_ITALIC, BrushCatalog.ID_INK_BRUSH,
            // Pencils & Dry Media
            BrushCatalog.ID_DRY_4H, BrushCatalog.ID_DRY_2H,
            BrushCatalog.ID_DRY_H, BrushCatalog.ID_DRY_HB,
            BrushCatalog.ID_DRY_B, BrushCatalog.ID_DRY_2B,
            BrushCatalog.ID_DRY_4B, BrushCatalog.ID_DRY_6B,
            BrushCatalog.ID_DRY_8B, BrushCatalog.ID_DRY_TECHNICAL,
            BrushCatalog.ID_DRY_CHARCOAL, BrushCatalog.ID_DRY_PASTEL,
            // Markers & Highlighters
            BrushCatalog.ID_MARKER_CHISEL, BrushCatalog.ID_MARKER_ALCOHOL,
            BrushCatalog.ID_MARKER_FELT, BrushCatalog.ID_MARKER_HIGHLIGHTER,
            // Paint & Bristle
            BrushCatalog.ID_PAINT_FLAT_BRISTLE, BrushCatalog.ID_PAINT_DRY_BRUSH,
            BrushCatalog.ID_PAINT_GOUACHE, BrushCatalog.ID_PAINT_ACRYLIC,
            BrushCatalog.ID_PAINT_SUMIE,
            // Watercolor & Washes
            BrushCatalog.ID_WC_WET_WASH, BrushCatalog.ID_WC_FLAT_WASH,
            BrushCatalog.ID_WC_BLOOM, BrushCatalog.ID_WC_BLENDER,
            // Airbrush, Stipple & Texture
            BrushCatalog.ID_TEX_FINE_AIRBRUSH, BrushCatalog.ID_TEX_GRAIN_SHADER,
            BrushCatalog.ID_TEX_STIPPLE, BrushCatalog.ID_TEX_SPLATTER,
            BrushCatalog.ID_TEX_SPRAY, BrushCatalog.ID_TEX_CROSS_HATCH_1,
            BrushCatalog.ID_TEX_CROSS_HATCH_2, BrushCatalog.ID_TEX_DOODLE_DOTS,
            BrushCatalog.ID_TEX_CUT_OUT, BrushCatalog.ID_TEX_RIBBON,
            BrushCatalog.ID_TEX_GRID, BrushCatalog.ID_TEX_TUBE,
            BrushCatalog.ID_TEX_DASH_45, BrushCatalog.ID_TEX_DENIMITE,
            BrushCatalog.ID_TEX_TONE_SHADER, BrushCatalog.ID_TEX_TEXTURE,
            // Supernote Note
            BrushCatalog.ID_NOTE_NEEDLE_PEN, BrushCatalog.ID_NOTE_INK_PEN,
            BrushCatalog.ID_NOTE_CALLIGRAPHY_PEN, BrushCatalog.ID_NOTE_MARKER,
            // Legacy
            BrushCatalog.ID_ROUND_BRUSH, BrushCatalog.ID_FLAT_BRUSH,
            BrushCatalog.ID_FILBERT_BRUSH, BrushCatalog.ID_OIL_FILBERT,
            BrushCatalog.ID_DRY_BRUSH_PEN, BrushCatalog.ID_WET_BRUSH_PEN,
            BrushCatalog.ID_PENCIL, BrushCatalog.ID_AIRBRUSH
    };

    public static void main(String[] args) throws Exception {
        checkToolsAndVariants();
        checkBrushCatalog();
        checkToolbarAndControlsSource();
        checkBlendingStumpBehavior();
        System.out.println("PASS: FeatureGuardChecks (all tools, brushes, toolbar entries, and controls verified)");
    }

    private static void checkToolsAndVariants() {
        check(ToolSettings.Tool.SOFTEN.label.equals("Blending stump"), "SOFTEN must be labeled 'Blending stump'");
        check(ToolSettings.Tool.values().length >= 13, "No ToolSettings.Tool enum constants may be removed");
        check(ToolSettings.Head.values().length >= 3, "All 3 brush heads (Round, Flat, Filbert) must exist");
        check(ToolSettings.Gradient.values().length >= 3, "All 3 fill modes (Flat, Linear, Circular) must exist");
        check(ToolSettings.Shape.values().length >= 36, "All 36 shapes must exist");
        check(ToolSettings.LineStyle.values().length >= 7, "All 7 line styles must exist");
        check(ToolSettings.Pattern.values().length >= 12, "All airbrush patterns (including Dash 45, Denimite, Tone Shader, Texture) must exist");
        check(TextureLibrary.Texture.values().length >= 25, "Shared TextureLibrary must retain all 24 curated textures plus None");
        check(ToolSettings.CursorMode.values().length >= 3, "All 3 brush cursor modes (Off, Hover, Drawing) must exist");
    }

    private static void checkBrushCatalog() {
        BrushCatalog catalog = new BrushCatalog();
        for (String id : REQUIRED_BRUSH_IDS) {
            check(catalog.byId(id) != null, "Required built-in brush missing from catalog: " + id);
        }
    }

    private static void checkToolbarAndControlsSource() throws Exception {
        Path root = Paths.get("app/src/main/java/io/github/mpdairy/monopaint");
        String toolbarSrc = new String(Files.readAllBytes(root.resolve("Toolbar.java")), StandardCharsets.UTF_8);
        for (String tool : REQUIRED_TOOLBAR_TOOLS) {
            check(toolbarSrc.contains(tool), "Toolbar.java is missing required utility tool: " + tool);
        }
        for (String entry : REQUIRED_TOOLBAR_ENTRIES) {
            check(toolbarSrc.contains("\"" + entry + "\""), "Toolbar.java is missing required entry: " + entry);
        }
        check(toolbarSrc.contains("refreshLayers()"), "Toolbar.java must maintain the active layer indicator");
        check(toolbarSrc.contains("refreshGrid()"), "Toolbar.java must maintain the guide grid control");
        check(toolbarSrc.contains("refreshLasso()"), "Toolbar.java must maintain the Lasso clipboard indicator");
        check(Files.exists(Paths.get("app/src/main/res/drawable/ic_grid.xml")), "Drawable ic_grid.xml must exist");
        check(Files.exists(root.resolve("DrawingGuide.java")) && Files.exists(root.resolve("StrokeGuide.java"))
                && Files.exists(root.resolve("DrawingGuideRenderer.java")) && Files.exists(root.resolve("GridPanel.java")),
                "Guide grid classes must exist");
        check(Files.exists(Paths.get("app/src/main/res/drawable/ic_text.xml")), "Drawable ic_text.xml must exist");
        check(Files.exists(root.resolve("TextSettings.java")) && Files.exists(root.resolve("TextPath.java"))
                && Files.exists(root.resolve("FontCatalog.java")) && Files.exists(root.resolve("TextRenderer.java"))
                && Files.exists(root.resolve("FloatingText.java")) && Files.exists(root.resolve("FontPickerDialog.java"))
                && Files.exists(root.resolve("TextPanelDialog.java")),
                "Text tool classes must exist");
        check(Files.exists(root.resolve("PageDialogs.java")) && Files.exists(root.resolve("PageOverview.java")),
                "Page overview and add-pages dialog classes must exist");
        String brushSlotsSrc = new String(Files.readAllBytes(root.resolve("BrushSlots.java")), StandardCharsets.UTF_8);
        check(brushSlotsSrc.contains("moveSlot(") && brushSlotsSrc.contains("moveSubBrush("),
                "BrushSlots.java must support reordering brush slots and sub-brushes within a slot");
        check(Files.isDirectory(Paths.get("app/src/main/assets/fonts")), "Bundled fonts directory must exist");
        String controlsSrc = new String(Files.readAllBytes(root.resolve("ToolControls.java")), StandardCharsets.UTF_8);
        for (String branch : new String[]{"case BRUSH:", "case PENCIL:", "case ERASER:", "case SOFTEN:",
                "case AIRBRUSH:", "case BRUSH_PEN:", "case FILL:", "case SHAPES:"}) {
            check(controlsSrc.contains(branch), "ToolControls.java is missing settings handler: " + branch);
        }
        String iconsSrc = new String(Files.readAllBytes(root.resolve("ToolIcons.java")), StandardCharsets.UTF_8);
        check(iconsSrc.contains("case SOFTEN: return R.drawable.ic_soften;"), "ToolIcons.java must map SOFTEN to ic_soften");
        check(Files.exists(Paths.get("app/src/main/res/drawable/ic_soften.xml")), "Drawable ic_soften.xml must exist");

        String deviceSrc = new String(Files.readAllBytes(root.resolve("Device.java")), StandardCharsets.UTF_8);
        for (String model : new String[]{"MANTA", "NOMAD", "OTHER"}) {
            check(deviceSrc.contains(model), "Device.java is missing hardware profile: " + model);
        }
        String paintSrc = new String(Files.readAllBytes(root.resolve("PaintActivity.java")), StandardCharsets.UTF_8);
        check(paintSrc.contains("GuideViewerDialog.show") && paintSrc.contains("Open User's Guide")
                        && !paintSrc.contains("Open User's Guide (PDF)"),
                "PaintActivity.java must provide access to Open User's Guide in the main menu without (PDF)");
        check(Files.exists(Paths.get("app/src/main/assets/Monopainter_Users_Guide.pdf")), "Bundled User's Guide PDF asset must exist");
        check(Files.exists(Paths.get("app/src/main/res/drawable/ic_guide.xml")), "Drawable ic_guide.xml must exist");
        check(paintSrc.contains("Record timelapse…") && paintSrc.contains("Stop timelapse…"),
                "PaintActivity.java must expose Record/Stop timelapse in the file menu");
        check(paintSrc.contains("Export painting…") && paintSrc.contains("About this painting"),
                "PaintActivity.java must expose Export painting and About this painting in the file menu");
        String docSrc = new String(Files.readAllBytes(root.resolve("ToneDocument.java")), StandardCharsets.UTF_8);
        check(docSrc.contains("mergeLayerDown()") && docSrc.contains("mergeLayers("),
                "ToneDocument.java must support merging layers");
        String guideSrc = new String(Files.readAllBytes(root.resolve("DrawingGuide.java")), StandardCharsets.UTF_8);
        check(guideSrc.contains("lineThickness") && DrawingGuide.MIN_OPACITY <= 5,
                "DrawingGuide must support lineThickness and fainter opacity down to 5%");
        check(Files.exists(root.resolve("TimelapseRecorder.java")) && Files.exists(root.resolve("TimelapseEncoder.java")),
                "TimelapseRecorder and TimelapseEncoder must exist");
        check(Files.exists(root.resolve("TextureLibrary.java")) && Files.exists(root.resolve("TexturePickerDialog.java")),
                "TextureLibrary and TexturePickerDialog must exist");
        check(Files.exists(root.resolve("BrushSizeSliders.java")) && Files.exists(root.resolve("BrushSizeSliderView.java")),
                "BrushSizeSliders and BrushSizeSliderView must exist");
        check(Files.exists(Paths.get("app/src/main/res/drawable/ic_timelapse.xml")), "Drawable ic_timelapse.xml must exist");
    }

    private static void checkBlendingStumpBehavior() {
        ToneDocument doc = new ToneDocument(80, 40);
        doc.begin();
        for (int y = 0; y < 40; y++) {
            for (int x = 0; x < 40; x++) doc.setTone(x, y, 0);
        }
        doc.finish();
        ToolStroke stump = new ToolStroke(doc, ToolSettings.defaults(ToolSettings.Tool.SOFTEN), 0);
        for (int x = 25; x <= 55; x += 3) stump.sample(x, 20f, 0.35f, 0f, 0f);
        check(stump.finish(), "Blending stump stroke must modify boundary pixels");
        check(doc.tone(42, 20) < 255, "Blending stump must carry dark tone across the edge");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
