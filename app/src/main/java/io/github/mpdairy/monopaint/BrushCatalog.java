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
    static final String CATEGORY_INKING = "Inking & Pens";
    static final String CATEGORY_DRY_MEDIA = "Pencils & Dry Media";
    static final String CATEGORY_MARKERS = "Markers & Highlighters";
    static final String CATEGORY_PAINT = "Paint & Bristle";
    static final String CATEGORY_WATERCOLOR = "Watercolor & Washes";
    static final String CATEGORY_TEXTURE = "Airbrush, Stipple & Texture";
    static final String CATEGORY_SUPERNOTE_NOTE = "Supernote Note";
    static final String CATEGORY_LEGACY = "Legacy";
    static final String CATEGORY_CUSTOM = "Custom";
    static final int MAX_CUSTOM_BRUSHES = 200;

    enum IconKind {
        DEFAULT, NEEDLE_PEN, INK_PEN, CALLIGRAPHY_PEN, MARKER
    }

    /** Optional default canvas paint mode applied when selecting a brush. */
    enum MediumMode {
        NONE, OPAQUE, TRANSPARENT, WATERCOLOR
    }

    /** How the brush's dryness / bristle slider is labeled and rendered. */
    enum DryMode {
        /** Flowing multi-bristle strands (Paint & Bristle, Legacy, Watercolor). */
        BRISTLE,
        /** Porous paper-tooth + speed/pressure skipping for solid nibs (Inking & Pens). */
        DRY_NIB,
        /** Fine felt-fiber streaks + paper-tooth skipping + edge catch (Markers & Highlighters). */
        DRY_FELT
    }

    static DryMode defaultDryMode(String category) {
        if (CATEGORY_INKING.equals(category)) return DryMode.DRY_NIB;
        if (CATEGORY_MARKERS.equals(category)) return DryMode.DRY_FELT;
        return DryMode.BRISTLE;
    }

    static final String ID_INK_TECHNICAL = "builtin:ink_technical";
    static final String ID_INK_MONOLINE = "builtin:ink_monoline";
    static final String ID_INK_GPEN = "builtin:ink_gpen";
    static final String ID_INK_DIP = "builtin:ink_dip";
    static final String ID_INK_ITALIC = "builtin:ink_italic";
    static final String ID_INK_BRUSH = "builtin:ink_brush";

    static final String ID_DRY_4H = "builtin:dry_4h";
    static final String ID_DRY_2H = "builtin:dry_2h";
    static final String ID_DRY_H = "builtin:dry_h";
    static final String ID_DRY_HB = "builtin:dry_hb";
    static final String ID_DRY_B = "builtin:dry_b";
    static final String ID_DRY_2B = "builtin:dry_2b";
    static final String ID_DRY_4B = "builtin:dry_4b";
    static final String ID_DRY_6B = "builtin:dry_6b";
    static final String ID_DRY_8B = "builtin:dry_8b";
    static final String ID_DRY_TECHNICAL = "builtin:dry_technical";
    static final String ID_DRY_CHARCOAL = "builtin:dry_charcoal";
    static final String ID_DRY_PASTEL = "builtin:dry_pastel";

    /** Technical Fineliner discrete Micron nib sizes (code, nominal mm, and 300 DPI pixels). */
    static final String[] FINELINER_CODES = {"003", "005", "01", "02", "03", "04", "05", "08", "10", "12"};
    static final String[] FINELINER_MM    = {"0.15", "0.20", "0.25", "0.30", "0.35", "0.40", "0.45", "0.50", "0.60", "0.70"};
    static final int[] FINELINER_WIDTHS_PX = {2, 3, 4, 5, 6, 7, 8, 9, 11, 13};

    static int finelinerWidthIndex(int px) {
        int best = 0, bestDist = Math.abs(px - FINELINER_WIDTHS_PX[0]);
        for (int i = 1; i < FINELINER_WIDTHS_PX.length; i++) {
            int d = Math.abs(px - FINELINER_WIDTHS_PX[i]);
            if (d < bestDist) { best = i; bestDist = d; }
        }
        return best;
    }

    static int finelinerWidthPx(int index) {
        return FINELINER_WIDTHS_PX[Math.max(0, Math.min(FINELINER_WIDTHS_PX.length - 1, index))];
    }

    static String finelinerCode(int px) {
        return FINELINER_CODES[finelinerWidthIndex(px)];
    }

    static String finelinerMm(int px) {
        return FINELINER_MM[finelinerWidthIndex(px)];
    }

    static String finelinerLabel(int px) {
        int idx = finelinerWidthIndex(px);
        return FINELINER_CODES[idx] + " \u00B7 " + FINELINER_MM[idx] + " mm";
    }

    /** Technical Pencil discrete lead sizes in tenths of mm and 300 DPI pixels. */
    static final int[] TECH_WIDTHS_TENTHS = {2, 3, 4, 5, 7, 9, 10, 12, 20};
    static final int[] TECH_WIDTHS_PX     = {2, 4, 5, 6, 8, 11, 12, 14, 24};
    static final String[] TECH_GRADE_LABELS = {"H", "HB", "B", "2B", "4B"};
    static final int[] TECH_GRADE_HARDNESS  = {70, 58, 48, 38, 26};
    static final int TECH_PRESSURE_SENSITIVITY = 25;

    static int technicalWidthIndex(int px) {
        int best = 0, bestDist = Math.abs(px - TECH_WIDTHS_PX[0]);
        for (int i = 1; i < TECH_WIDTHS_PX.length; i++) {
            int d = Math.abs(px - TECH_WIDTHS_PX[i]);
            if (d < bestDist) { best = i; bestDist = d; }
        }
        return best;
    }

    static int technicalWidthPx(int index) {
        return TECH_WIDTHS_PX[Math.max(0, Math.min(TECH_WIDTHS_PX.length - 1, index))];
    }

    static String technicalWidthCaption(int px) {
        return NotePenProfile.formatMm(TECH_WIDTHS_TENTHS[technicalWidthIndex(px)]);
    }

    static int technicalGradeIndex(int hardness) {
        int best = 0, bestDist = Math.abs(hardness - TECH_GRADE_HARDNESS[0]);
        for (int i = 1; i < TECH_GRADE_HARDNESS.length; i++) {
            int d = Math.abs(hardness - TECH_GRADE_HARDNESS[i]);
            if (d < bestDist) { best = i; bestDist = d; }
        }
        return best;
    }

    static String technicalGradeLabel(int hardness) {
        return TECH_GRADE_LABELS[technicalGradeIndex(hardness)];
    }

    static final String ID_MARKER_CHISEL = "builtin:marker_chisel";
    static final String ID_MARKER_ALCOHOL = "builtin:marker_alcohol";
    static final String ID_MARKER_FELT = "builtin:marker_felt";
    static final String ID_MARKER_HIGHLIGHTER = "builtin:marker_highlighter";

    static final String ID_PAINT_FLAT_BRISTLE = "builtin:paint_flat_bristle";
    static final String ID_PAINT_DRY_BRUSH = "builtin:paint_dry_brush";
    static final String ID_PAINT_GOUACHE = "builtin:paint_gouache";
    static final String ID_PAINT_ACRYLIC = "builtin:paint_acrylic";
    static final String ID_PAINT_SUMIE = "builtin:paint_sumie";

    static final String ID_WC_WET_WASH = "builtin:wc_wet_wash";
    static final String ID_WC_FLAT_WASH = "builtin:wc_flat_wash";
    static final String ID_WC_BLOOM = "builtin:wc_bloom";
    static final String ID_WC_BLENDER = "builtin:wc_blender";

    static final String ID_TEX_FINE_AIRBRUSH = "builtin:tex_fine_airbrush";
    static final String ID_TEX_GRAIN_SHADER = "builtin:tex_grain_shader";
    static final String ID_TEX_STIPPLE = "builtin:tex_stipple";
    static final String ID_TEX_SPLATTER = "builtin:tex_splatter";
    static final String ID_TEX_SPRAY = "builtin:tex_spray";
    static final String ID_TEX_CROSS_HATCH_1 = "builtin:tex_cross_hatch_1";
    static final String ID_TEX_CROSS_HATCH_2 = "builtin:tex_cross_hatch_2";
    static final String ID_TEX_DOODLE_DOTS = "builtin:tex_doodle_dots";
    static final String ID_TEX_CUT_OUT = "builtin:tex_cut_out";
    static final String ID_TEX_RIBBON = "builtin:tex_ribbon";
    static final String ID_TEX_GRID = "builtin:tex_grid";
    static final String ID_TEX_TUBE = "builtin:tex_tube";
    static final String ID_TEX_DASH_45 = "builtin:tex_dash_45";
    static final String ID_TEX_DENIMITE = "builtin:tex_denimite";
    static final String ID_TEX_TONE_SHADER = "builtin:tex_tone_shader";
    static final String ID_TEX_TEXTURE = "builtin:tex_texture";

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
        // 1. Inking & Pens (6) — derived from MyPaint pen/pointy_ink/slow_ink & ISO nib widths.
        addBuiltin(ID_INK_TECHNICAL, "Technical Fineliner", CATEGORY_INKING,
                ToolSettings.defaults(ToolSettings.Tool.BRUSH, ToolSettings.Head.ROUND).size(4).minimum(4),
                IconKind.NEEDLE_PEN, true, MediumMode.OPAQUE, true, false,
                defaultDryMode(CATEGORY_INKING), false, false, true);
        addBuiltin(ID_INK_MONOLINE, "Monoline Ink", CATEGORY_INKING,
                ToolSettings.defaults(ToolSettings.Tool.BRUSH, ToolSettings.Head.ROUND).size(10).minimum(10),
                IconKind.NEEDLE_PEN, true, MediumMode.OPAQUE, true, false);
        addBuiltin(ID_INK_GPEN, "Manga G-Pen", CATEGORY_INKING,
                ToolSettings.defaults(ToolSettings.Tool.BRUSH, ToolSettings.Head.ROUND).size(16).minimum(1).pressureResponse(60),
                IconKind.INK_PEN, false, MediumMode.OPAQUE, true, false);
        addBuiltin(ID_INK_DIP, "Flex Dip Pen", CATEGORY_INKING,
                ToolSettings.defaults(ToolSettings.Tool.BRUSH, ToolSettings.Head.ROUND).size(26).minimum(1).pressureResponse(45),
                IconKind.CALLIGRAPHY_PEN, false, MediumMode.OPAQUE, true, true);
        addBuiltin(ID_INK_ITALIC, "Italic Fountain Pen", CATEGORY_INKING,
                ToolSettings.defaults(ToolSettings.Tool.BRUSH, ToolSettings.Head.FLAT).size(28).minimum(6)
                        .headThickness(15).tilt(false).angle(40).pressureResponse(40),
                IconKind.CALLIGRAPHY_PEN, false, MediumMode.OPAQUE, true, false);
        addBuiltin(ID_INK_BRUSH, "Sumi Ink Brush", CATEGORY_INKING,
                ToolSettings.defaults(ToolSettings.Tool.BRUSH, ToolSettings.Head.ROUND).size(44).minimum(2).pressureResponse(35),
                IconKind.INK_PEN, false, MediumMode.OPAQUE, true, false);

        // 2. Pencils & Dry Media (12) — 9 tilt-driven drawing pencils (4H–8B), Technical Pencil, Charcoal & Pastel.
        addBuiltin(ID_DRY_4H, "4H Pencil", CATEGORY_DRY_MEDIA,
                ToolSettings.defaults(ToolSettings.Tool.PENCIL).size(24).minimum(2).options(2, true, true)
                        .hardness(90).grain(0).pressureResponse(40).strength(55),
                IconKind.DEFAULT, false, MediumMode.NONE, false, false, DryMode.BRISTLE, true, false);
        addBuiltin(ID_DRY_2H, "2H Pencil", CATEGORY_DRY_MEDIA,
                ToolSettings.defaults(ToolSettings.Tool.PENCIL).size(28).minimum(3).options(3, true, true)
                        .hardness(80).grain(0).pressureResponse(45).strength(58),
                IconKind.DEFAULT, false, MediumMode.NONE, false, false, DryMode.BRISTLE, true, false);
        addBuiltin(ID_DRY_H, "H Pencil", CATEGORY_DRY_MEDIA,
                ToolSettings.defaults(ToolSettings.Tool.PENCIL).size(34).minimum(3).options(3, true, true)
                        .hardness(70).grain(2).pressureResponse(48).strength(60),
                IconKind.DEFAULT, false, MediumMode.NONE, false, false, DryMode.BRISTLE, true, false);
        addBuiltin(ID_DRY_HB, "HB Pencil", CATEGORY_DRY_MEDIA,
                ToolSettings.defaults(ToolSettings.Tool.PENCIL).size(42).minimum(4).options(4, true, true)
                        .hardness(58).grain(5).pressureResponse(50).strength(65),
                IconKind.DEFAULT, false, MediumMode.NONE, false, false, DryMode.BRISTLE, true, false);
        addBuiltin(ID_DRY_B, "B Pencil", CATEGORY_DRY_MEDIA,
                ToolSettings.defaults(ToolSettings.Tool.PENCIL).size(48).minimum(4).options(4, true, true)
                        .hardness(48).grain(8).pressureResponse(52).strength(65),
                IconKind.DEFAULT, false, MediumMode.NONE, false, false, DryMode.BRISTLE, true, false);
        addBuiltin(ID_DRY_2B, "2B Pencil", CATEGORY_DRY_MEDIA,
                ToolSettings.defaults(ToolSettings.Tool.PENCIL).size(56).minimum(5).options(5, true, true)
                        .hardness(38).grain(10).pressureResponse(55).strength(68),
                IconKind.DEFAULT, false, MediumMode.NONE, false, false, DryMode.BRISTLE, true, false);
        addBuiltin(ID_DRY_4B, "4B Pencil", CATEGORY_DRY_MEDIA,
                ToolSettings.defaults(ToolSettings.Tool.PENCIL).size(64).minimum(6).options(6, true, true)
                        .hardness(26).grain(14).pressureResponse(58).strength(70),
                IconKind.DEFAULT, false, MediumMode.NONE, false, false, DryMode.BRISTLE, true, false);
        addBuiltin(ID_DRY_6B, "6B Pencil", CATEGORY_DRY_MEDIA,
                ToolSettings.defaults(ToolSettings.Tool.PENCIL).size(76).minimum(7).options(7, true, true)
                        .hardness(16).grain(18).pressureResponse(60).strength(72),
                IconKind.DEFAULT, false, MediumMode.NONE, false, false, DryMode.BRISTLE, true, false);
        addBuiltin(ID_DRY_8B, "8B Pencil", CATEGORY_DRY_MEDIA,
                ToolSettings.defaults(ToolSettings.Tool.PENCIL).size(88).minimum(8).options(8, true, true)
                        .hardness(8).grain(24).pressureResponse(62).strength(75),
                IconKind.DEFAULT, false, MediumMode.NONE, false, false, DryMode.BRISTLE, true, false);
        addBuiltin(ID_DRY_TECHNICAL, "Technical Pencil", CATEGORY_DRY_MEDIA,
                ToolSettings.defaults(ToolSettings.Tool.PENCIL).size(6).minimum(6).options(6, true, false)
                        .hardness(58).grain(0).pressureResponse(TECH_PRESSURE_SENSITIVITY).strength(0),
                IconKind.DEFAULT, true, MediumMode.NONE, false, false, DryMode.BRISTLE, true, true);
        addBuiltin(ID_DRY_CHARCOAL, "Vine Charcoal", CATEGORY_DRY_MEDIA,
                ToolSettings.defaults(ToolSettings.Tool.PENCIL).size(96).minimum(6).options(12, true, true)
                        .hardness(12).grain(70),
                IconKind.DEFAULT, false, MediumMode.NONE, false, false);
        addBuiltin(ID_DRY_PASTEL, "Soft Chalk Pastel", CATEGORY_DRY_MEDIA,
                ToolSettings.defaults(ToolSettings.Tool.PENCIL).size(112).minimum(10).options(18, true, true)
                        .hardness(22).grain(92),
                IconKind.DEFAULT, false, MediumMode.NONE, false, false);

        // 3. Markers & Highlighters (4) — derived from MyPaint marker_fat/Marker/marker-01.
        addBuiltin(ID_MARKER_CHISEL, "Chisel Marker", CATEGORY_MARKERS,
                ToolSettings.defaults(ToolSettings.Tool.BRUSH, ToolSettings.Head.FLAT).size(54).minimum(54)
                        .headThickness(20).tilt(false).angle(35),
                IconKind.MARKER, true, MediumMode.TRANSPARENT, false, false);
        addBuiltin(ID_MARKER_ALCOHOL, "Round Alcohol Marker", CATEGORY_MARKERS,
                ToolSettings.defaults(ToolSettings.Tool.BRUSH, ToolSettings.Head.ROUND).size(44).minimum(44),
                IconKind.MARKER, true, MediumMode.TRANSPARENT, false, false);
        addBuiltin(ID_MARKER_FELT, "Flat Felt Marker", CATEGORY_MARKERS,
                ToolSettings.defaults(ToolSettings.Tool.BRUSH, ToolSettings.Head.FLAT).size(38).minimum(38)
                        .headThickness(18).tilt(true),
                IconKind.MARKER, true, MediumMode.TRANSPARENT, false, false);
        addBuiltin(ID_MARKER_HIGHLIGHTER, "Wide Highlighter", CATEGORY_MARKERS,
                ToolSettings.defaults(ToolSettings.Tool.BRUSH, ToolSettings.Head.FLAT).size(48).minimum(48)
                        .headThickness(20).tilt(false).angle(0),
                IconKind.MARKER, true, MediumMode.TRANSPARENT, false, false);

        // 4. Paint & Bristle (5) — derived from MyPaint acrylic/oil/dry_brush.
        addBuiltin(ID_PAINT_FLAT_BRISTLE, "Flat Bristle", CATEGORY_PAINT,
                ToolSettings.defaults(ToolSettings.Tool.BRUSH, ToolSettings.Head.FLAT).size(72).minimum(20)
                        .headThickness(16).bristles(55).tilt(true),
                IconKind.DEFAULT, false, MediumMode.OPAQUE, false, false);
        addBuiltin(ID_PAINT_DRY_BRUSH, "Dry Brush", CATEGORY_PAINT,
                ToolSettings.defaults(ToolSettings.Tool.BRUSH, ToolSettings.Head.FLAT).size(68).minimum(18)
                        .headThickness(14).bristles(78).oilPaint(true).paintLoad(32).tilt(true),
                IconKind.DEFAULT, false, MediumMode.OPAQUE, false, false);
        addBuiltin(ID_PAINT_GOUACHE, "Opaque Gouache", CATEGORY_PAINT,
                ToolSettings.defaults(ToolSettings.Tool.BRUSH, ToolSettings.Head.FILBERT).size(64).minimum(16)
                        .bristles(22).tilt(true).pressureResponse(40),
                IconKind.DEFAULT, false, MediumMode.OPAQUE, false, false);
        addBuiltin(ID_PAINT_ACRYLIC, "Heavy Acrylic", CATEGORY_PAINT,
                ToolSettings.defaults(ToolSettings.Tool.BRUSH, ToolSettings.Head.FILBERT).size(88).minimum(24)
                        .bristles(40).oilPaint(true).paintLoad(48).tilt(true),
                IconKind.DEFAULT, false, MediumMode.OPAQUE, false, false);
        addBuiltin(ID_PAINT_SUMIE, "Sumi-e Dry Bristle", CATEGORY_PAINT,
                ToolSettings.defaults(ToolSettings.Tool.BRUSH, ToolSettings.Head.ROUND).size(56).minimum(6)
                        .bristles(68).oilPaint(true).paintLoad(36).pressureResponse(35),
                IconKind.DEFAULT, false, MediumMode.OPAQUE, false, false);

        // 5. Watercolor & Washes (4) — leveraging MonoPaint's native WetWatercolor engine.
        addBuiltin(ID_WC_WET_WASH, "Wet Wash", CATEGORY_WATERCOLOR,
                ToolSettings.defaults(ToolSettings.Tool.BRUSH, ToolSettings.Head.ROUND).size(84).minimum(18)
                        .pressureResponse(35),
                IconKind.DEFAULT, false, MediumMode.WATERCOLOR, false, false);
        addBuiltin(ID_WC_FLAT_WASH, "Flat Wash", CATEGORY_WATERCOLOR,
                ToolSettings.defaults(ToolSettings.Tool.BRUSH, ToolSettings.Head.FLAT).size(128).minimum(36)
                        .headThickness(18).tilt(true),
                IconKind.DEFAULT, false, MediumMode.WATERCOLOR, false, false);
        addBuiltin(ID_WC_BLOOM, "Bloom & Bleed", CATEGORY_WATERCOLOR,
                ToolSettings.defaults(ToolSettings.Tool.WET_BRUSH_PEN).size(64).minimum(12)
                        .strength(75).coverage(40),
                IconKind.DEFAULT, false, MediumMode.WATERCOLOR, false, false);
        addBuiltin(ID_WC_BLENDER, "Clear Water Blender", CATEGORY_WATERCOLOR,
                ToolSettings.defaults(ToolSettings.Tool.WET_BRUSH_PEN).size(68).minimum(14)
                        .clearWater(true).strength(70),
                IconKind.DEFAULT, false, MediumMode.WATERCOLOR, false, false);

        // 6. Airbrush, Stipple & Texture (5) — derived from MyPaint airbrush/spray/splatter.
        addBuiltin(ID_TEX_FINE_AIRBRUSH, "Fine Airbrush", CATEGORY_TEXTURE,
                ToolSettings.defaults(ToolSettings.Tool.AIRBRUSH).size(44).minimum(10)
                        .softness(85).strength(14).scatter(0).spacing(0),
                IconKind.DEFAULT, false, MediumMode.NONE, false, false);
        addBuiltin(ID_TEX_GRAIN_SHADER, "Grain Shader", CATEGORY_TEXTURE,
                ToolSettings.defaults(ToolSettings.Tool.AIRBRUSH).size(76).minimum(20)
                        .softness(65).strength(28).scatter(45).spacing(22),
                IconKind.DEFAULT, false, MediumMode.NONE, false, false);
        addBuiltin(ID_TEX_STIPPLE, "Fine Stipple", CATEGORY_TEXTURE,
                ToolSettings.defaults(ToolSettings.Tool.AIRBRUSH).size(14).minimum(4)
                        .softness(10).strength(85).scatter(55).spacing(65),
                IconKind.DEFAULT, false, MediumMode.NONE, false, false);
        addBuiltin(ID_TEX_SPLATTER, "Ink Splatter", CATEGORY_TEXTURE,
                ToolSettings.defaults(ToolSettings.Tool.AIRBRUSH).size(28).minimum(6)
                        .softness(8).strength(90).scatter(90).spacing(80),
                IconKind.DEFAULT, false, MediumMode.NONE, false, false);
        addBuiltin(ID_TEX_SPRAY, "Coarse Spray", CATEGORY_TEXTURE,
                ToolSettings.defaults(ToolSettings.Tool.AIRBRUSH).size(56).minimum(14)
                        .softness(35).strength(55).scatter(75).spacing(45),
                IconKind.DEFAULT, false, MediumMode.NONE, false, false);
        addBuiltin(ID_TEX_CROSS_HATCH_1, "Cross Hatch 1", CATEGORY_TEXTURE,
                ToolSettings.defaults(ToolSettings.Tool.AIRBRUSH).size(64).minimum(64)
                        .softness(0).strength(100).scatter(0).spacing(50)
                        .pattern(ToolSettings.Pattern.CROSS_HATCH_1),
                IconKind.DEFAULT, true, MediumMode.NONE, false, false);
        addBuiltin(ID_TEX_CROSS_HATCH_2, "Cross Hatch 2", CATEGORY_TEXTURE,
                ToolSettings.defaults(ToolSettings.Tool.AIRBRUSH).size(48).minimum(48)
                        .softness(0).strength(100).scatter(0).spacing(50)
                        .pattern(ToolSettings.Pattern.CROSS_HATCH_2),
                IconKind.DEFAULT, true, MediumMode.NONE, false, false);
        addBuiltin(ID_TEX_DOODLE_DOTS, "Doodle Dots", CATEGORY_TEXTURE,
                ToolSettings.defaults(ToolSettings.Tool.AIRBRUSH).size(10).minimum(10)
                        .softness(0).strength(100).scatter(35).spacing(45)
                        .pattern(ToolSettings.Pattern.DOODLE_DOTS).patternStyle(0),
                IconKind.DEFAULT, true, MediumMode.NONE, false, false);
        addBuiltin(ID_TEX_CUT_OUT, "Cut Out", CATEGORY_TEXTURE,
                ToolSettings.defaults(ToolSettings.Tool.AIRBRUSH).size(7).minimum(7)
                        .softness(0).strength(100).scatter(0).spacing(50)
                        .pattern(ToolSettings.Pattern.CUT_OUT).patternStyle(0),
                IconKind.DEFAULT, true, MediumMode.NONE, false, false);
        addBuiltin(ID_TEX_RIBBON, "Ribbon", CATEGORY_TEXTURE,
                ToolSettings.defaults(ToolSettings.Tool.AIRBRUSH).size(56).minimum(10)
                        .softness(0).strength(100).angle(55).tilt(false)
                        .pattern(ToolSettings.Pattern.RIBBON).patternStyle(0),
                IconKind.DEFAULT, false, MediumMode.NONE, false, false);
        addBuiltin(ID_TEX_GRID, "Grid", CATEGORY_TEXTURE,
                ToolSettings.defaults(ToolSettings.Tool.AIRBRUSH).size(96).minimum(24)
                        .softness(75).strength(30).spacing(30).grain(20).angle(0)
                        .pattern(ToolSettings.Pattern.GRID).patternStyle(0),
                IconKind.DEFAULT, false, MediumMode.NONE, false, false);
        addBuiltin(ID_TEX_TUBE, "Tube", CATEGORY_TEXTURE,
                ToolSettings.defaults(ToolSettings.Tool.AIRBRUSH).size(56).minimum(10)
                        .softness(0).strength(100).angle(135).grain(0)
                        .pattern(ToolSettings.Pattern.TUBE).patternStyle(0),
                IconKind.DEFAULT, false, MediumMode.NONE, false, false);
        addBuiltin(ID_TEX_DASH_45, "Dash 45", CATEGORY_TEXTURE,
                ToolSettings.defaults(ToolSettings.Tool.AIRBRUSH).size(64).minimum(18)
                        .softness(55).strength(55).spacing(35).grain(55).angle(45)
                        .pattern(ToolSettings.Pattern.DASH_45),
                IconKind.DEFAULT, false, MediumMode.NONE, false, false);
        addBuiltin(ID_TEX_DENIMITE, "Denimite", CATEGORY_TEXTURE,
                ToolSettings.defaults(ToolSettings.Tool.AIRBRUSH).size(58).minimum(18)
                        .softness(50).strength(65).spacing(45).grain(60)
                        .pattern(ToolSettings.Pattern.DENIMITE),
                IconKind.DEFAULT, false, MediumMode.NONE, false, false);
        addBuiltin(ID_TEX_TONE_SHADER, "Tone Shader", CATEGORY_TEXTURE,
                ToolSettings.defaults(ToolSettings.Tool.AIRBRUSH).size(88).minimum(24)
                        .softness(82).strength(34)
                        .pattern(ToolSettings.Pattern.TONE_SHADER)
                        .texture(TextureLibrary.Texture.FINE_TOOTH)
                        .textureScale(100).textureStrength(75),
                IconKind.DEFAULT, false, MediumMode.NONE, false, false);
        addBuiltin(ID_TEX_TEXTURE, "Texture", CATEGORY_TEXTURE,
                ToolSettings.defaults(ToolSettings.Tool.AIRBRUSH).size(84).minimum(24)
                        .softness(45).strength(65).angle(0)
                        .pattern(ToolSettings.Pattern.TEXTURE)
                        .texture(TextureLibrary.Texture.CRACKLE)
                        .textureScale(100).textureStrength(95),
                IconKind.DEFAULT, false, MediumMode.NONE, false, false);

        // 7. Supernote Note (4) — unchanged.
        addNoteBuiltin(ID_NOTE_NEEDLE_PEN, "Needle-point Pen",
                NotePenProfile.defaults(NotePenProfile.Kind.NEEDLE_POINT), IconKind.NEEDLE_PEN, true);
        addNoteBuiltin(ID_NOTE_INK_PEN, "Ink Pen",
                NotePenProfile.defaults(NotePenProfile.Kind.INK_PEN), IconKind.INK_PEN, false);
        addNoteBuiltin(ID_NOTE_CALLIGRAPHY_PEN, "Calligraphy Pen",
                NotePenProfile.defaults(NotePenProfile.Kind.CALLIGRAPHY_PEN), IconKind.CALLIGRAPHY_PEN, false);
        addNoteBuiltin(ID_NOTE_MARKER, "Marker",
                NotePenProfile.defaults(NotePenProfile.Kind.MARKER), IconKind.MARKER, false);

        // 8. Legacy (8) — unchanged.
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
    }

    private void addBuiltin(String id, String name, String category, ToolSettings defaults) {
        addBuiltin(id, name, category, defaults, IconKind.DEFAULT, false, MediumMode.NONE, false, false);
    }

    private void addBuiltin(String id, String name, String category, ToolSettings defaults,
                            IconKind iconKind, boolean monoline, MediumMode defaultMedium,
                            boolean smoothEdges, boolean directionalCalligraphy) {
        addBuiltin(id, name, category, defaults, iconKind, monoline, defaultMedium,
                smoothEdges, directionalCalligraphy, defaultDryMode(category));
    }

    private void addBuiltin(String id, String name, String category, ToolSettings defaults,
                            IconKind iconKind, boolean monoline, MediumMode defaultMedium,
                            boolean smoothEdges, boolean directionalCalligraphy, DryMode dryMode) {
        addBuiltin(id, name, category, defaults, iconKind, monoline, defaultMedium,
                smoothEdges, directionalCalligraphy, dryMode, false);
    }

    private void addBuiltin(String id, String name, String category, ToolSettings defaults,
                            IconKind iconKind, boolean monoline, MediumMode defaultMedium,
                            boolean smoothEdges, boolean directionalCalligraphy, DryMode dryMode,
                            boolean tiltPencil) {
        addBuiltin(id, name, category, defaults, iconKind, monoline, defaultMedium,
                smoothEdges, directionalCalligraphy, dryMode, tiltPencil, false);
    }

    private void addBuiltin(String id, String name, String category, ToolSettings defaults,
                            IconKind iconKind, boolean monoline, MediumMode defaultMedium,
                            boolean smoothEdges, boolean directionalCalligraphy, DryMode dryMode,
                            boolean tiltPencil, boolean technicalPencil) {
        addBuiltin(id, name, category, defaults, iconKind, monoline, defaultMedium,
                smoothEdges, directionalCalligraphy, dryMode, tiltPencil, technicalPencil, false);
    }

    private void addBuiltin(String id, String name, String category, ToolSettings defaults,
                            IconKind iconKind, boolean monoline, MediumMode defaultMedium,
                            boolean smoothEdges, boolean directionalCalligraphy, DryMode dryMode,
                            boolean tiltPencil, boolean technicalPencil, boolean technicalFineliner) {
        entries.put(id, new BrushEntry(id, name, category, true, false, defaults, defaults,
                iconKind, monoline, null, defaultMedium, smoothEdges, directionalCalligraphy, dryMode,
                tiltPencil, technicalPencil, technicalFineliner));
    }

    private void addNoteBuiltin(String id, String name, NotePenProfile profile,
                                IconKind iconKind, boolean monoline) {
        ToolSettings defaults = profile.toToolSettings();
        entries.put(id, new BrushEntry(id, name, CATEGORY_SUPERNOTE_NOTE, true, false, defaults, defaults,
                iconKind, monoline, profile, MediumMode.NONE, false,
                profile.kind == NotePenProfile.Kind.CALLIGRAPHY_PEN, DryMode.BRISTLE));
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
        if (entry.technicalPencil) {
            int px = technicalWidthPx(technicalWidthIndex(settings.maximum));
            int h = TECH_GRADE_HARDNESS[technicalGradeIndex(settings.hardness)];
            settings = settings.size(px).minimum(px).options(px, true, false)
                    .hardness(h).grain(0).pressureResponse(TECH_PRESSURE_SENSITIVITY).strength(0);
        } else if (entry.technicalFineliner) {
            int px = finelinerWidthPx(finelinerWidthIndex(settings.maximum));
            settings = settings.head(ToolSettings.Head.ROUND).size(px).minimum(px)
                    .pressureResponse(entry.defaultSettings.pressureResponse);
        } else if (entry.monoline && entry.noteProfile == null && settings.minimum != settings.maximum) {
            settings = settings.minimum(settings.maximum);
        }
        if (!entry.supportsOilPaint() && settings.limitsPaint()) {
            settings = settings.oilPaint(false);
        }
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
                source.settings, source.settings, source.iconKind, source.monoline, clonedProfile,
                source.defaultMedium, source.smoothEdges, source.directionalCalligraphy, source.dryMode,
                source.tiltPencil, source.technicalPencil, source.technicalFineliner);
    }

    BrushEntry addCustom(String id, String name, String category, boolean favorite,
                         ToolSettings defaults, ToolSettings current) {
        return addCustom(id, name, category, favorite, defaults, current, IconKind.DEFAULT, false, null,
                MediumMode.NONE, false, false);
    }

    BrushEntry addCustom(String id, String name, String category, boolean favorite,
                         ToolSettings defaults, ToolSettings current, IconKind iconKind, boolean monoline) {
        return addCustom(id, name, category, favorite, defaults, current, iconKind, monoline, null,
                MediumMode.NONE, false, false);
    }

    BrushEntry addCustom(String id, String name, String category, boolean favorite,
                         ToolSettings defaults, ToolSettings current, IconKind iconKind, boolean monoline,
                         NotePenProfile noteProfile) {
        return addCustom(id, name, category, favorite, defaults, current, iconKind, monoline, noteProfile,
                MediumMode.NONE, false, noteProfile != null && noteProfile.kind == NotePenProfile.Kind.CALLIGRAPHY_PEN);
    }

    BrushEntry addCustom(String id, String name, String category, boolean favorite,
                         ToolSettings defaults, ToolSettings current, IconKind iconKind, boolean monoline,
                         NotePenProfile noteProfile, MediumMode defaultMedium, boolean smoothEdges,
                         boolean directionalCalligraphy) {
        return addCustom(id, name, category, favorite, defaults, current, iconKind, monoline, noteProfile,
                defaultMedium, smoothEdges, directionalCalligraphy, DryMode.BRISTLE);
    }

    BrushEntry addCustom(String id, String name, String category, boolean favorite,
                         ToolSettings defaults, ToolSettings current, IconKind iconKind, boolean monoline,
                         NotePenProfile noteProfile, MediumMode defaultMedium, boolean smoothEdges,
                         boolean directionalCalligraphy, DryMode dryMode) {
        return addCustom(id, name, category, favorite, defaults, current, iconKind, monoline, noteProfile,
                defaultMedium, smoothEdges, directionalCalligraphy, dryMode, false);
    }

    BrushEntry addCustom(String id, String name, String category, boolean favorite,
                         ToolSettings defaults, ToolSettings current, IconKind iconKind, boolean monoline,
                         NotePenProfile noteProfile, MediumMode defaultMedium, boolean smoothEdges,
                         boolean directionalCalligraphy, DryMode dryMode, boolean tiltPencil) {
        return addCustom(id, name, category, favorite, defaults, current, iconKind, monoline, noteProfile,
                defaultMedium, smoothEdges, directionalCalligraphy, dryMode, tiltPencil, false);
    }

    BrushEntry addCustom(String id, String name, String category, boolean favorite,
                         ToolSettings defaults, ToolSettings current, IconKind iconKind, boolean monoline,
                         NotePenProfile noteProfile, MediumMode defaultMedium, boolean smoothEdges,
                         boolean directionalCalligraphy, DryMode dryMode, boolean tiltPencil,
                         boolean technicalPencil) {
        return addCustom(id, name, category, favorite, defaults, current, iconKind, monoline, noteProfile,
                defaultMedium, smoothEdges, directionalCalligraphy, dryMode, tiltPencil, technicalPencil, false);
    }

    BrushEntry addCustom(String id, String name, String category, boolean favorite,
                         ToolSettings defaults, ToolSettings current, IconKind iconKind, boolean monoline,
                         NotePenProfile noteProfile, MediumMode defaultMedium, boolean smoothEdges,
                         boolean directionalCalligraphy, DryMode dryMode, boolean tiltPencil,
                         boolean technicalPencil, boolean technicalFineliner) {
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
                iconKind == null ? IconKind.DEFAULT : iconKind, monoline, noteProfile,
                defaultMedium == null ? MediumMode.NONE : defaultMedium, smoothEdges, directionalCalligraphy,
                dryMode == null ? DryMode.BRISTLE : dryMode, tiltPencil, technicalPencil, technicalFineliner);
        if (!entry.supportsOilPaint() && entry.settings.limitsPaint()) {
            entry.settings = entry.settings.oilPaint(false);
        }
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
        final MediumMode defaultMedium;
        final boolean smoothEdges;
        final boolean directionalCalligraphy;
        final DryMode dryMode;
        final boolean tiltPencil;
        final boolean technicalPencil;
        final boolean technicalFineliner;

        BrushEntry(String id, String name, String category, boolean builtin, boolean favorite,
                   ToolSettings defaultSettings, ToolSettings settings) {
            this(id, name, category, builtin, favorite, defaultSettings, settings,
                    IconKind.DEFAULT, false, null, MediumMode.NONE, false, false, DryMode.BRISTLE, false, false, false);
        }

        BrushEntry(String id, String name, String category, boolean builtin, boolean favorite,
                   ToolSettings defaultSettings, ToolSettings settings, IconKind iconKind, boolean monoline,
                   NotePenProfile noteProfile, MediumMode defaultMedium, boolean smoothEdges,
                   boolean directionalCalligraphy, DryMode dryMode) {
            this(id, name, category, builtin, favorite, defaultSettings, settings, iconKind, monoline,
                    noteProfile, defaultMedium, smoothEdges, directionalCalligraphy, dryMode, false, false, false);
        }

        BrushEntry(String id, String name, String category, boolean builtin, boolean favorite,
                   ToolSettings defaultSettings, ToolSettings settings, IconKind iconKind, boolean monoline,
                   NotePenProfile noteProfile, MediumMode defaultMedium, boolean smoothEdges,
                   boolean directionalCalligraphy, DryMode dryMode, boolean tiltPencil) {
            this(id, name, category, builtin, favorite, defaultSettings, settings, iconKind, monoline,
                    noteProfile, defaultMedium, smoothEdges, directionalCalligraphy, dryMode, tiltPencil, false, false);
        }

        BrushEntry(String id, String name, String category, boolean builtin, boolean favorite,
                   ToolSettings defaultSettings, ToolSettings settings, IconKind iconKind, boolean monoline,
                   NotePenProfile noteProfile, MediumMode defaultMedium, boolean smoothEdges,
                   boolean directionalCalligraphy, DryMode dryMode, boolean tiltPencil, boolean technicalPencil) {
            this(id, name, category, builtin, favorite, defaultSettings, settings, iconKind, monoline,
                    noteProfile, defaultMedium, smoothEdges, directionalCalligraphy, dryMode, tiltPencil, technicalPencil, false);
        }

        BrushEntry(String id, String name, String category, boolean builtin, boolean favorite,
                   ToolSettings defaultSettings, ToolSettings settings, IconKind iconKind, boolean monoline,
                   NotePenProfile noteProfile, MediumMode defaultMedium, boolean smoothEdges,
                   boolean directionalCalligraphy, DryMode dryMode, boolean tiltPencil, boolean technicalPencil,
                   boolean technicalFineliner) {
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
            this.defaultMedium = defaultMedium == null ? MediumMode.NONE : defaultMedium;
            this.smoothEdges = smoothEdges;
            this.directionalCalligraphy = directionalCalligraphy;
            this.dryMode = dryMode == null ? DryMode.BRISTLE : dryMode;
            this.tiltPencil = tiltPencil;
            this.technicalPencil = technicalPencil;
            this.technicalFineliner = technicalFineliner;
        }

        boolean fixedHead() {
            return CATEGORY_MARKERS.equals(category) || CATEGORY_INKING.equals(category) || technicalFineliner;
        }

        boolean supportsOilPaint() {
            return !CATEGORY_INKING.equals(category)
                    && !CATEGORY_MARKERS.equals(category)
                    && !CATEGORY_WATERCOLOR.equals(category)
                    && !technicalFineliner
                    && dryMode == DryMode.BRISTLE
                    && defaultMedium != MediumMode.WATERCOLOR;
        }

        boolean isModified() {
            return noteProfile != null
                    ? noteProfile.isModified() || settings.cursorMode != ToolSettings.CursorMode.OFF || settings.ignoreSystemCursor
                    : !settings.equals(defaultSettings);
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
            if (technicalPencil) {
                return technicalWidthCaption(settings.maximum) + " mm · " + technicalGradeLabel(settings.hardness) + " · Fixed width";
            }
            if (technicalFineliner) {
                String base = finelinerCode(settings.maximum) + " (" + finelinerMm(settings.maximum) + " mm) · Fixed width";
                if (settings.bristles > 0) {
                    base += " · Dry " + Math.min(DryNibTexture.MAX_DRYNESS, settings.bristles) + "%";
                }
                return base;
            }
            ToolSettings s = settings;
            StringBuilder out = new StringBuilder();
            if (monoline || s.minimum == s.maximum) {
                out.append(String.format(java.util.Locale.US, "%d px (%.1f mm) · Constant", s.maximum, s.maximum / 11.811f));
                if (s.isBrush() && s.head == ToolSettings.Head.FLAT) out.append(" · Flat");
                if (s.isBrush() && s.head != ToolSettings.Head.ROUND && !s.tilt) out.append(" · Fixed ").append(s.angle).append("°");
                if (s.isBrush() && s.bristles > 0) {
                    out.append(dryMode == DryMode.BRISTLE ? " · Bristles " : " · Dry ")
                            .append(dryMode == DryMode.BRISTLE ? s.bristles : Math.min(DryNibTexture.MAX_DRYNESS, s.bristles))
                            .append("%");
                }
                if (s.isBrush() && s.limitsPaint()) out.append(" · Oil");
            } else {
                out.append(s.minimum).append("–").append(s.maximum).append(" px");
                if (s.isBrush()) {
                    out.append(" · ").append(s.head.label);
                    if (s.head != ToolSettings.Head.ROUND && !s.tilt) out.append(" ").append(s.angle).append("°");
                    if (s.bristles > 0) {
                        out.append(dryMode == DryMode.BRISTLE ? " · Bristles " : " · Dry ")
                                .append(dryMode == DryMode.BRISTLE ? s.bristles : Math.min(DryNibTexture.MAX_DRYNESS, s.bristles))
                                .append("%");
                    }
                    if (s.limitsPaint()) out.append(" · Oil");
                } else if (s.tool == ToolSettings.Tool.PENCIL) {
                    out.append(" · Hard ").append(s.hardness).append("%");
                    if (s.grain > 0) out.append(" · Grain ").append(s.grain).append("%");
                } else if (s.tool == ToolSettings.Tool.AIRBRUSH) {
                    if (s.pattern == ToolSettings.Pattern.DASH_45) {
                        out.append(" · ").append(s.angle).append("° dashes · Flow ").append(s.strength).append("%");
                    } else if (s.pattern == ToolSettings.Pattern.DENIMITE) {
                        out.append(" · Micro-fibers · Density ").append(s.grain).append("%");
                    } else if (s.pattern == ToolSettings.Pattern.TONE_SHADER) {
                        TextureLibrary.Texture tex = s.texture == TextureLibrary.Texture.NONE
                                ? TextureLibrary.Texture.FINE_TOOTH : s.texture;
                        out.append(" · ").append(tex.label).append(" · Soft ").append(s.softness).append("%");
                    } else if (s.pattern == ToolSettings.Pattern.TEXTURE) {
                        TextureLibrary.Texture tex = s.texture == TextureLibrary.Texture.NONE
                                ? TextureLibrary.Texture.CRACKLE : s.texture;
                        out.append(" · ").append(tex.label).append(" · ").append(s.textureScale).append("%");
                    } else {
                        out.append(" · Soft ").append(s.softness).append("% · Flow ").append(s.strength).append("%");
                        if (s.scatter > 0) out.append(" · Scatter ").append(s.scatter).append("%");
                    }
                } else if (s.tool.water) {
                    out.append(" · Pull ").append(s.strength).append("%");
                    if (s.tool.flowing && s.clearWater) out.append(" · Water only");
                }
            }
            if (s.hasTexture() && s.pattern != ToolSettings.Pattern.TONE_SHADER && s.pattern != ToolSettings.Pattern.TEXTURE) {
                out.append(" · ").append(s.texture.label);
            }
            if (defaultMedium == MediumMode.TRANSPARENT) out.append(" · Glaze");
            else if (defaultMedium == MediumMode.WATERCOLOR) out.append(" · Watercolor");
            return out.toString();
        }
    }
}
