package io.github.mpdairy.monopaint;

import android.content.Context;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import java.util.function.Consumer;

/**
 * The rows each tool shows in its settings panel. A tool's panel is: its variant
 * choices (brush tip, fill type or shape), then {@link #add its controls}, then the
 * Add to Toolbar / delete row supplied by {@link ToolSettingsPanel}.
 */
final class ToolControls {
    private ToolControls() { }

    /** Adds the controls for the current tool. {@code textSize} sizes preview captions. */
    static void add(SettingsForm form, ToolSettings current, float textSize) {
        add(form, current, textSize, false, BrushCatalog.DryMode.BRISTLE);
    }

    /** Adds the controls for the current tool, optionally locking brushes to a single monoline width slider. */
    static void add(SettingsForm form, ToolSettings current, float textSize, boolean monoline) {
        add(form, current, textSize, monoline, BrushCatalog.DryMode.BRISTLE);
    }

    /** Adds the controls for the current tool with explicit monoline and dryness control style. */
    static void add(SettingsForm form, ToolSettings current, float textSize, boolean monoline,
                    BrushCatalog.DryMode dryMode) {
        add(form, current, textSize, monoline, dryMode, false);
    }

    /** Adds the controls for the current tool with explicit monoline, dryness, and tilt-pencil style. */
    static void add(SettingsForm form, ToolSettings current, float textSize, boolean monoline,
                    BrushCatalog.DryMode dryMode, boolean tiltPencil) {
        add(form, current, textSize, monoline, dryMode, tiltPencil, false);
    }

    /** Adds the controls for the current tool with full brush-style flags. */
    static void add(SettingsForm form, ToolSettings current, float textSize, boolean monoline,
                    BrushCatalog.DryMode dryMode, boolean tiltPencil, boolean technicalPencil) {
        add(form, current, textSize, monoline, dryMode, tiltPencil, technicalPencil, true);
    }

    /** Adds the controls for the current tool with full brush-style flags. */
    static void add(SettingsForm form, ToolSettings current, float textSize, boolean monoline,
                    BrushCatalog.DryMode dryMode, boolean tiltPencil, boolean technicalPencil,
                    boolean allowOilPaint) {
        add(form, current, textSize, monoline, dryMode, tiltPencil, technicalPencil, allowOilPaint, false);
    }

    /** Adds the controls for the current tool with full brush-style flags. */
    static void add(SettingsForm form, ToolSettings current, float textSize, boolean monoline,
                    BrushCatalog.DryMode dryMode, boolean tiltPencil, boolean technicalPencil,
                    boolean allowOilPaint, boolean technicalFineliner) {
        if (dryMode == null) dryMode = BrushCatalog.DryMode.BRISTLE;
        switch (current.tool) {
            case BRUSH: case WATERCOLOR: case WET_WATERCOLOR: case FLAT_WASH:
                brush(form, current, textSize, monoline, dryMode, allowOilPaint, technicalFineliner); break;
            case PENCIL: pencil(form, textSize, tiltPencil, technicalPencil); break;
            case ERASER: eraser(form, textSize); break;
            case SOFTEN: soften(form, textSize); break;
            case AIRBRUSH: airbrush(form, current, textSize, monoline); break;
            case BRUSH_PEN: case WET_BRUSH_PEN: brushPen(form, current, textSize); break;
            case FILL: fill(form, current); break;
            case SHAPES: shapes(form, current); break;
            default: throw new IllegalArgumentException("No controls for " + current.tool);
        }
        if (current.supportsCursor()) cursorControls(form);
    }

    private static void cursorControls(SettingsForm form) {
        android.widget.TextView label = new android.widget.TextView(form.context);
        label.setText("Brush cursor");
        label.setTextColor(android.graphics.Color.BLACK);
        label.setPadding(0, Ui.dp(form.context, 8), 0, 0);
        form.content.addView(label);
        android.widget.RadioGroup group = form.radio(
                m -> m.label,
                m -> "Brush cursor: " + m.label,
                s -> s.cursorMode,
                ToolSettings::cursorMode,
                ToolSettings.CursorMode.OFF,
                ToolSettings.CursorMode.HOVER,
                ToolSettings.CursorMode.DRAWING);
        for (int i = 0; i < group.getChildCount(); i++) {
            Tooltips.set(group.getChildAt(i), "tool_setting.brush_cursor");
        }
        Tooltips.set(form.check("Ignore System Default", s -> s.ignoreSystemCursor, ToolSettings::ignoreSystemCursor),
                "tool_setting.ignore_system_cursor");
    }

    private static void brush(SettingsForm form, ToolSettings current, float textSize, boolean monoline,
                              BrushCatalog.DryMode dryMode, boolean allowOilPaint, boolean technicalFineliner) {
        ToolSettings.Head head = current.head;
        form.hint(technicalFineliner
                ? "Fixed-width technical fineliner · no pressure variation"
                : monoline
                ? (head == ToolSettings.Head.FLAT ? "Constant-width flat edge" : "Constant-width line · no pressure variation")
                : head == ToolSettings.Head.ROUND ? "Even in every direction"
                : head == ToolSettings.Head.FLAT ? "Fine, straight edge · follows tilt" : "Full, rounded edge · follows tilt");
        form.footprint(technicalFineliner ? 64 : 112, textSize);
        if (technicalFineliner) {
            android.widget.TextView sizeLabel = new android.widget.TextView(form.context);
            sizeLabel.setText("Nib size");
            sizeLabel.setTextColor(android.graphics.Color.BLACK);
            sizeLabel.setPadding(0, Ui.dp(form.context, 6), 0, 0);
            form.content.addView(sizeLabel);
            Integer[] sizeIndices = new Integer[BrushCatalog.FINELINER_CODES.length];
            for (int i = 0; i < sizeIndices.length; i++) sizeIndices[i] = i;
            LinearLayout sizeGrid = form.radioGrid(2,
                    i -> BrushCatalog.FINELINER_CODES[i] + " \u00B7 " + BrushCatalog.FINELINER_MM[i] + " mm",
                    i -> "Fineliner size " + BrushCatalog.FINELINER_CODES[i] + " (" + BrushCatalog.FINELINER_MM[i] + " mm)",
                    s -> BrushCatalog.finelinerWidthIndex(s.maximum),
                    (s, i) -> {
                        int px = BrushCatalog.finelinerWidthPx(i);
                        return s.size(px).minimum(px);
                    },
                    sizeIndices);
            Tooltips.set(sizeGrid, "tool_setting.fineliner_size");
        } else if (monoline) {
            tagSlider(form.slider("Width",
                    s -> String.format(java.util.Locale.US, "Width\n%d px (%.1f mm)", s.maximum, s.maximum / 11.811f),
                    s -> 2, s -> ToolSettings.sizeLimit(head), s -> s.maximum,
                    (s, v) -> s.size(v).minimum(v)), "tool_setting.max_size");
        } else {
            sizes(form, head == ToolSettings.Head.ROUND ? "diameter" : "width", ToolSettings.sizeLimit(head));
        }
        if (head == ToolSettings.Head.FLAT) {
            SeekBar height = form.slider("Brush height", s -> "Height\n" + (s.headThickness == 0 ? "1 px" : s.headThickness + "% width"),
                    s -> 0, s -> ToolSettings.MAX_FLAT_HEIGHT, s -> s.headThickness, ToolSettings::headThickness);
            tagSlider(height, "tool_setting.brush_height");
            form.hint("1 px minimum; up to 20% of the " + (monoline ? "width." : "pressure-sized width."));
        }
        if (head != ToolSettings.Head.ROUND) {
            Tooltips.set(form.check("Follow pen tilt", s -> s.tilt, ToolSettings::tilt), "tool_setting.follow_tilt");
            SeekBar angle = form.slider("Nib angle", s -> "Nib angle\n" + s.angle + "°",
                    s -> 0, s -> 180, s -> s.angle, ToolSettings::angle);
            tagSlider(angle, "tool_setting.nib_angle");
            form.visibleWhen((View) angle.getParent(), s -> !s.tilt);
        }
        if (dryMode == BrushCatalog.DryMode.BRISTLE) {
            tagSlider(form.percent("Bristles", s -> s.bristles, ToolSettings::bristles), "tool_setting.bristles");
        } else {
            SeekBar dryness = form.slider("Dryness",
                    s -> "Dryness\n" + Math.min(DryNibTexture.MAX_DRYNESS, s.bristles) + "%",
                    s -> 0, s -> DryNibTexture.MAX_DRYNESS,
                    s -> Math.min(DryNibTexture.MAX_DRYNESS, s.bristles),
                    (s, v) -> s.bristles(Math.min(DryNibTexture.MAX_DRYNESS, v)));
            tagSlider(dryness, "tool_setting.dryness");
            form.hint("0% = full ink. Higher values skip over paper grain, especially on fast strokes.");
        }
        if (!monoline) {
            tagSlider(form.percent("Pressure response", "Pressure", s -> s.pressureResponse, ToolSettings::pressureResponse), "tool_setting.pressure_response");
        }
        if (allowOilPaint) {
            Tooltips.set(form.check("Oil paint mode when opaque", ToolSettings::limitsPaint, ToolSettings::oilPaint), "tool_setting.oil_paint");
            SeekBar loadSpeed = form.percent("Loading speed", s -> s.loadingSpeed, ToolSettings::loadingSpeed);
            tagSlider(loadSpeed, "tool_setting.loading_speed");
            form.visibleWhen((View)loadSpeed.getParent(), ToolSettings::limitsPaint);
            SeekBar minLoad = form.percent("Minimum load", s -> s.minimumLoad, ToolSettings::minimumLoad);
            tagSlider(minLoad, "tool_setting.minimum_load");
            form.visibleWhen((View)minLoad.getParent(), ToolSettings::limitsPaint);
            form.hint("Rub your pen in the color selector to pick up more paint.");
        }
        if (!technicalFineliner) {
            textureControls(form, true, false, false);
        }
        if (current.tool == ToolSettings.Tool.WATERCOLOR) form.hint("Black dots; white adds no ink.");
        else if (current.tool == ToolSettings.Tool.FLAT_WASH) form.hint("Even gray; darker marks stay.");
        else if (current.tool == ToolSettings.Tool.WET_WATERCOLOR)
            form.hint("Colors mingle while wet. White adds water; use the dryer to set.");
    }

    private static void pencil(SettingsForm form, float textSize, boolean tiltPencil, boolean technicalPencil) {
        if (technicalPencil) {
            form.footprint(64, textSize);
            form.hint("Fixed-width mechanical pencil with subtle pressure darkening.");
            android.widget.TextView sizeLabel = new android.widget.TextView(form.context);
            sizeLabel.setText("Lead size");
            sizeLabel.setTextColor(android.graphics.Color.BLACK);
            sizeLabel.setPadding(0, Ui.dp(form.context, 6), 0, 0);
            form.content.addView(sizeLabel);
            Integer[] sizeIndices = new Integer[BrushCatalog.TECH_WIDTHS_TENTHS.length];
            for (int i = 0; i < sizeIndices.length; i++) sizeIndices[i] = i;
            LinearLayout sizeGrid = form.radioGrid(3,
                    i -> NotePenProfile.formatMm(BrushCatalog.TECH_WIDTHS_TENTHS[i]) + " mm",
                    i -> "Lead size: " + NotePenProfile.formatMm(BrushCatalog.TECH_WIDTHS_TENTHS[i]) + " mm",
                    s -> BrushCatalog.technicalWidthIndex(s.maximum),
                    (s, i) -> {
                        int px = BrushCatalog.technicalWidthPx(i);
                        return s.size(px).minimum(px).options(px, true, false);
                    },
                    sizeIndices);
            Tooltips.set(sizeGrid, "tool_setting.tech_lead_size");

            android.widget.TextView gradeLabel = new android.widget.TextView(form.context);
            gradeLabel.setText("Hardness");
            gradeLabel.setTextColor(android.graphics.Color.BLACK);
            gradeLabel.setPadding(0, Ui.dp(form.context, 8), 0, 0);
            form.content.addView(gradeLabel);
            Integer[] gradeIndices = new Integer[BrushCatalog.TECH_GRADE_LABELS.length];
            for (int i = 0; i < gradeIndices.length; i++) gradeIndices[i] = i;
            android.widget.RadioGroup gradeRow = form.radio(
                    i -> BrushCatalog.TECH_GRADE_LABELS[i],
                    i -> "Hardness: " + BrushCatalog.TECH_GRADE_LABELS[i],
                    s -> BrushCatalog.technicalGradeIndex(s.hardness),
                    (s, i) -> s.hardness(BrushCatalog.TECH_GRADE_HARDNESS[i]),
                    gradeIndices);
            for (int i = 0; i < gradeRow.getChildCount(); i++) {
                Tooltips.set(gradeRow.getChildAt(i), "tool_setting.tech_hardness");
            }
            return;
        }
        form.footprint(84, textSize);
        sizes(form, "diameter", 128);
        tagSlider(form.percent("Hardness", s -> s.hardness, ToolSettings::hardness), "tool_setting.hardness");
        form.hint("Soft = darker. Hard = lighter.");
        tagSlider(form.percent("Grain", s -> s.grain, ToolSettings::grain), "tool_setting.grain");
        form.hint("Low = smooth graphite. High = coarse charcoal or chalk.");
        if (tiltPencil) {
            tagSlider(form.percent("Pressure sensitivity", "Pressure", s -> s.pressureResponse, ToolSettings::pressureResponse), "tool_setting.pressure_response");
            form.hint("Higher pressure darkens the stroke without changing width.");
        }
        Tooltips.set(form.check("Broaden with tilt", s -> s.tilt, (s, tilt) -> s.options(s.tip, s.soft, tilt)), "tool_setting.broaden_tilt");
        if (tiltPencil) {
            SeekBar tiltFade = form.percent("Tilt fade", s -> s.strength, ToolSettings::strength);
            tagSlider(tiltFade, "tool_setting.tilt_fade");
            form.visibleWhen((View) tiltFade.getParent(), s -> s.tilt);
            form.hint("Lightens broad tilted strokes so you press harder or layer passes to darken.");
        } else {
            tagSlider(form.slider("Upright tip at full pressure", s -> "Upright tip\n" + s.tip + " px",
                    s -> s.minimum, s -> s.maximum, s -> s.tip, (s, tip) -> s.options(tip, s.soft, s.tilt)), "tool_setting.upright_tip");
        }
        textureControls(form, true, false, false);
    }

    /** The eraser and airbrush share a soft round footprint sized by pressure. */
    private static void softRound(SettingsForm form, float textSize) {
        form.footprint(84, textSize);
        sizes(form, "diameter", 128);
        tagSlider(form.percent("Softness", s -> s.softness, ToolSettings::softness), "tool_setting.softness");
    }

    private static void eraser(SettingsForm form, float textSize) {
        softRound(form, textSize);
        form.hint("0% erases cleanly. Higher values fade with rubbing.");
    }

    private static void soften(SettingsForm form, float textSize) {
        form.footprint(84, textSize);
        sizes(form, "diameter", 128);
        tagSlider(form.percent("Strength", s -> s.strength, ToolSettings::strength), "tool_setting.strength");
        form.hint("Pull shading in the direction you rub. Lower strength blends gently; repeat passes to build it up.");
    }

    private static void brushPen(SettingsForm form, ToolSettings current, float textSize) {
        form.footprint(84, textSize);
        sizes(form, "diameter", 128);
        tagSlider(form.percent("Strength", s -> s.strength, ToolSettings::strength), "tool_setting.strength");
        tagSlider(form.percent("Pressure response", "Pressure", s -> s.pressureResponse, ToolSettings::pressureResponse), "tool_setting.pressure_response");
        if (!current.tool.flowing) tagSlider(form.percent("Carry original paint", s -> s.carry, ToolSettings::carry), "tool_setting.carry");
        else {
            form.hint("Pressure sets the size; tilt points the way it spreads from the tip.");
            Tooltips.set(form.check("Hold ink between strokes", ToolSettings::holdsInk, (s, holds) -> s.clearWater(!holds)), "tool_setting.hold_ink");
            form.hint("Off: clear water only. It lifts what it touches and lets it run out through the water.");
            tagSlider(form.percent("Coverage", s -> s.coverage, ToolSettings::coverage), "tool_setting.coverage");
            form.hint("With opaque paint: how much of what's beneath each stroke covers with its color.");
        }
    }

    private static void airbrush(SettingsForm form, ToolSettings current, float textSize, boolean monoline) {
        if (current.pattern == ToolSettings.Pattern.DOODLE_DOTS) {
            form.footprint(84, textSize);
            android.widget.TextView shapeLabel = new android.widget.TextView(form.context);
            shapeLabel.setText("Dot shape");
            shapeLabel.setTextColor(android.graphics.Color.BLACK);
            shapeLabel.setPadding(0, Ui.dp(form.context, 6), 0, 0);
            form.content.addView(shapeLabel);
            Integer[] shapes = new Integer[ToolSettings.DOODLE_DOT_SHAPES.length];
            for (int i = 0; i < shapes.length; i++) shapes[i] = i;
            LinearLayout shapeGrid = form.radioGrid(3,
                    i -> ToolSettings.DOODLE_DOT_SHAPES[i],
                    i -> "Dot shape: " + ToolSettings.DOODLE_DOT_SHAPES[i],
                    s -> Math.min(s.patternStyle, ToolSettings.DOODLE_DOT_SHAPES.length - 1),
                    ToolSettings::patternStyle,
                    shapes);
            Tooltips.set(shapeGrid, "tool_setting.dot_shape");
            tagSlider(form.slider("Size",
                    s -> String.format(java.util.Locale.US, "Size\n%d px (%.1f mm)", s.maximum, s.maximum / 11.811f),
                    s -> 3, s -> 64, s -> s.maximum,
                    (s, v) -> s.size(v).minimum(v)), "tool_setting.max_size");
            tagSlider(form.percent("Spacing", s -> s.spacing, ToolSettings::spacing), "tool_setting.spacing");
            tagSlider(form.percent("Irregularity", s -> s.scatter, ToolSettings::scatter), "tool_setting.irregularity");
            tagSlider(form.percent("Flow", s -> s.strength, ToolSettings::strength), "tool_setting.flow");
            form.hint("Raise irregularity for playful hand-drawn size and position wobble.");
            return;
        }
        if (current.pattern == ToolSettings.Pattern.CUT_OUT) {
            form.footprint(84, textSize);
            android.widget.TextView dashLabel = new android.widget.TextView(form.context);
            dashLabel.setText("Dash style");
            dashLabel.setTextColor(android.graphics.Color.BLACK);
            dashLabel.setPadding(0, Ui.dp(form.context, 6), 0, 0);
            form.content.addView(dashLabel);
            Integer[] dashes = new Integer[ToolSettings.CUT_OUT_STYLES.length];
            for (int i = 0; i < dashes.length; i++) dashes[i] = i;
            LinearLayout dashGrid = form.radioGrid(2,
                    i -> ToolSettings.CUT_OUT_STYLES[i],
                    i -> "Dash style: " + ToolSettings.CUT_OUT_STYLES[i],
                    s -> Math.min(s.patternStyle, ToolSettings.CUT_OUT_STYLES.length - 1),
                    ToolSettings::patternStyle,
                    dashes);
            Tooltips.set(dashGrid, "tool_setting.dash_style");
            tagSlider(form.slider("Width",
                    s -> String.format(java.util.Locale.US, "Width\n%d px (%.1f mm)", s.maximum, s.maximum / 11.811f),
                    s -> 2, s -> 64, s -> s.maximum,
                    (s, v) -> s.size(v).minimum(v)), "tool_setting.max_size");
            tagSlider(form.percent("Spacing", s -> s.spacing, ToolSettings::spacing), "tool_setting.spacing");
            tagSlider(form.percent("Flow", s -> s.strength, ToolSettings::strength), "tool_setting.flow");
            form.hint("Dashes curve smoothly along your stroke. Spacing adjusts the gap between dashes.");
            return;
        }
        if (current.pattern == ToolSettings.Pattern.RIBBON) {
            form.footprint(84, textSize);
            android.widget.TextView ribbonLabel = new android.widget.TextView(form.context);
            ribbonLabel.setText("Ribbon style");
            ribbonLabel.setTextColor(android.graphics.Color.BLACK);
            ribbonLabel.setPadding(0, Ui.dp(form.context, 6), 0, 0);
            form.content.addView(ribbonLabel);
            Integer[] styles = new Integer[ToolSettings.RIBBON_STYLES.length];
            for (int i = 0; i < styles.length; i++) styles[i] = i;
            LinearLayout styleGrid = form.radioGrid(2,
                    i -> ToolSettings.RIBBON_STYLES[i],
                    i -> "Ribbon style: " + ToolSettings.RIBBON_STYLES[i],
                    s -> Math.min(s.patternStyle, ToolSettings.RIBBON_STYLES.length - 1),
                    ToolSettings::patternStyle,
                    styles);
            Tooltips.set(styleGrid, "tool_setting.ribbon_style");
            sizes(form, "width", 128);
            Tooltips.set(form.check("Follow pen tilt", s -> s.tilt, ToolSettings::tilt), "tool_setting.follow_tilt");
            SeekBar angle = form.slider("Nib angle", s -> "Nib angle\n" + s.angle + "°",
                    s -> 0, s -> 180, s -> s.angle, ToolSettings::angle);
            tagSlider(angle, "tool_setting.nib_angle");
            form.visibleWhen((View) angle.getParent(), s -> !s.tilt);
            tagSlider(form.percent("Flow", s -> s.strength, ToolSettings::strength), "tool_setting.flow");
            form.hint("Reversing stroke direction folds the ribbon to reveal its lighter back side.");
            return;
        }
        if (current.pattern == ToolSettings.Pattern.GRID) {
            form.footprint(84, textSize);
            android.widget.TextView geomLabel = new android.widget.TextView(form.context);
            geomLabel.setText("Grid geometry");
            geomLabel.setTextColor(android.graphics.Color.BLACK);
            geomLabel.setPadding(0, Ui.dp(form.context, 6), 0, 0);
            form.content.addView(geomLabel);
            Integer[] geoms = new Integer[ToolSettings.GRID_GEOMETRIES.length];
            for (int i = 0; i < geoms.length; i++) geoms[i] = i;
            LinearLayout geomGrid = form.radioGrid(2,
                    i -> ToolSettings.GRID_GEOMETRIES[i],
                    i -> "Grid geometry: " + ToolSettings.GRID_GEOMETRIES[i],
                    s -> Math.min(s.patternStyle, ToolSettings.GRID_GEOMETRIES.length - 1),
                    ToolSettings::patternStyle,
                    geoms);
            Tooltips.set(geomGrid, "tool_setting.grid_geometry");
            sizes(form, "brush size", 128);
            tagSlider(form.percent("Cell size", s -> s.spacing, ToolSettings::spacing), "tool_setting.grid_cell_size");
            tagSlider(form.percent("Line thickness", s -> s.grain, ToolSettings::grain), "tool_setting.grid_thickness");
            tagSlider(form.slider("Grid angle", s -> "Grid angle\n" + s.angle + "°",
                    s -> 0, s -> 180, s -> s.angle, ToolSettings::angle), "tool_setting.grid_angle");
            tagSlider(form.percent("Softness", s -> s.softness, ToolSettings::softness), "tool_setting.softness");
            tagSlider(form.percent("Flow", s -> s.strength, ToolSettings::strength), "tool_setting.flow");
            form.hint("Canvas-anchored grid that aligns across strokes. Press lightly to build up gradually.");
            return;
        }
        if (current.pattern == ToolSettings.Pattern.TUBE) {
            form.footprint(84, textSize);
            android.widget.TextView shapeLabel = new android.widget.TextView(form.context);
            shapeLabel.setText("Tube shape");
            shapeLabel.setTextColor(android.graphics.Color.BLACK);
            shapeLabel.setPadding(0, Ui.dp(form.context, 6), 0, 0);
            form.content.addView(shapeLabel);
            Integer[] shapes = new Integer[ToolSettings.TUBE_SHAPES.length];
            for (int i = 0; i < shapes.length; i++) shapes[i] = i;
            LinearLayout shapeGrid = form.radioGrid(3,
                    i -> ToolSettings.TUBE_SHAPES[i],
                    i -> "Tube shape: " + ToolSettings.TUBE_SHAPES[i],
                    s -> Math.min(s.patternStyle, ToolSettings.TUBE_SHAPES.length - 1),
                    ToolSettings::patternStyle,
                    shapes);
            Tooltips.set(shapeGrid, "tool_setting.tube_shape");

            android.widget.TextView styleLabel = new android.widget.TextView(form.context);
            styleLabel.setText("Tube style");
            styleLabel.setTextColor(android.graphics.Color.BLACK);
            styleLabel.setPadding(0, Ui.dp(form.context, 8), 0, 0);
            form.content.addView(styleLabel);
            Integer[] styles = new Integer[ToolSettings.TUBE_STYLES.length];
            for (int i = 0; i < styles.length; i++) styles[i] = i;
            LinearLayout styleGrid = form.radioGrid(3,
                    i -> ToolSettings.TUBE_STYLES[i],
                    i -> "Tube style: " + ToolSettings.TUBE_STYLES[i],
                    s -> Math.min(s.grain, ToolSettings.TUBE_STYLES.length - 1),
                    ToolSettings::grain,
                    styles);
            Tooltips.set(styleGrid, "tool_setting.tube_style");

            sizes(form, "diameter", 128);
            SeekBar lightAngle = form.slider("Light angle", s -> "Light angle\n" + ((s.angle * 2) % 360) + "°",
                    s -> 0, s -> 180, s -> s.angle, ToolSettings::angle);
            tagSlider(lightAngle, "tool_setting.tube_light_angle");
            form.visibleWhen((View) lightAngle.getParent(), s -> s.grain != 4);
            tagSlider(form.percent("Flow", s -> s.strength, ToolSettings::strength), "tool_setting.flow");
            form.hint("Draws a 3D shaded or wireframe tube that coils over itself as you stroke.");
            return;
        }
        if (current.pattern == ToolSettings.Pattern.DASH_45) {
            form.footprint(84, textSize);
            sizes(form, "brush size", 128);
            tagSlider(form.slider("Dash angle", s -> "Dash angle\n" + s.angle + "°",
                    s -> 0, s -> 180, s -> s.angle, ToolSettings::angle), "tool_setting.dash_angle");
            tagSlider(form.percent("Dash size", s -> s.spacing, ToolSettings::spacing), "tool_setting.dash_size");
            tagSlider(form.percent("Density", s -> s.grain, ToolSettings::grain), "tool_setting.dash_density");
            tagSlider(form.percent("Softness", s -> s.softness, ToolSettings::softness), "tool_setting.softness");
            tagSlider(form.percent("Flow", s -> s.strength, ToolSettings::strength), "tool_setting.flow");
            form.hint("Canvas-anchored parallel diagonal dashes. Lighter pressure lays finer pale dashes; layer passes to darken.");
            return;
        }
        if (current.pattern == ToolSettings.Pattern.DENIMITE) {
            form.footprint(84, textSize);
            sizes(form, "brush size", 128);
            tagSlider(form.percent("Fiber size", s -> s.spacing, ToolSettings::spacing), "tool_setting.fiber_size");
            tagSlider(form.percent("Density", s -> s.grain, ToolSettings::grain), "tool_setting.fiber_density");
            tagSlider(form.percent("Softness", s -> s.softness, ToolSettings::softness), "tool_setting.softness");
            tagSlider(form.percent("Flow", s -> s.strength, ToolSettings::strength), "tool_setting.flow");
            form.hint("Tangled short woven micro-fibers that build crisp fibrous shading without muddying.");
            return;
        }
        if (current.pattern == ToolSettings.Pattern.TONE_SHADER) {
            form.footprint(84, textSize);
            textureControls(form, false, false, true);
            sizes(form, "diameter", 128);
            tagSlider(form.percent("Softness", s -> s.softness, ToolSettings::softness), "tool_setting.softness");
            tagSlider(form.percent("Flow", s -> s.strength, ToolSettings::strength), "tool_setting.flow");
            form.hint("Soft velvety shader with fixed paper tooth. Light strokes reveal the grain; firm or layered strokes build deep solid tone.");
            return;
        }
        if (current.pattern == ToolSettings.Pattern.TEXTURE) {
            form.footprint(84, textSize);
            textureControls(form, false, true, false);
            sizes(form, "brush size", 128);
            tagSlider(form.percent("Softness", s -> s.softness, ToolSettings::softness), "tool_setting.softness");
            tagSlider(form.percent("Flow", s -> s.strength, ToolSettings::strength), "tool_setting.flow");
            form.hint("Paints any seamless texture from the Texture Library in canvas-anchored alignment.");
            return;
        }
        if (current.pattern != ToolSettings.Pattern.NONE) {
            form.footprint(84, textSize);
            if (monoline) {
                tagSlider(form.slider("Thickness",
                        s -> String.format(java.util.Locale.US, "Thickness\n%d px (%.1f mm)", s.maximum, s.maximum / 11.811f),
                        s -> 8, s -> 128, s -> s.maximum,
                        (s, v) -> s.size(v).minimum(v)), "tool_setting.max_size");
            } else {
                sizes(form, "thickness", 128);
            }
            tagSlider(form.percent("Flow", s -> s.strength, ToolSettings::strength), "tool_setting.flow");
            tagSlider(form.percent("Spacing", s -> s.spacing, ToolSettings::spacing), "tool_setting.spacing");
            form.hint("Thickness scales both line width and hatch spacing.");
            return;
        }
        softRound(form, textSize);
        tagSlider(form.percent("Flow", s -> s.strength, ToolSettings::strength), "tool_setting.flow");
        tagSlider(form.percent("Scatter", s -> s.scatter, ToolSettings::scatter), "tool_setting.scatter");
        tagSlider(form.percent("Spacing", s -> s.spacing, ToolSettings::spacing), "tool_setting.spacing");
        textureControls(form, true, false, false);
        form.hint("Pressure sets the size. Raise scatter and spacing for stipple, spray or splatter.");
    }

    private static void fill(SettingsForm form, ToolSettings current) {
        if (current.gradient != ToolSettings.Gradient.FLAT) {
            tagSlider(form.percent("Tolerance", s -> s.tolerance, ToolSettings::tolerance), "tool_setting.tolerance");
            form.hint(current.gradient == ToolSettings.Gradient.CIRCULAR
                    ? "Drag from center to edge, then choose a second color."
                    : "Drag along the gradient, then choose a second color.");
        }
        textureControls(form, true, true, false, true);
    }

    /**
     * Shared Texture Library selector row + Scale, Depth/Strength, optional Angle, and Invert controls.
     * When {@code allowNone} is true, the detail sliders stay hidden until a texture is selected.
     */
    private static void textureControls(SettingsForm form, boolean allowNone, boolean showAngle, boolean toneShaderDefault) {
        textureControls(form, allowNone, showAngle, toneShaderDefault, false);
    }

    private static void textureControls(SettingsForm form, boolean allowNone, boolean showAngle, boolean toneShaderDefault, boolean showPreview) {
        LinearLayout row = new LinearLayout(form.context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(form.context, 6), Ui.dp(form.context, 6), Ui.dp(form.context, 6), Ui.dp(form.context, 6));
        row.setBackground(Ui.outline(android.graphics.Color.WHITE, Ui.dp(form.context, 1), 0xffbbbbbb, Ui.dp(form.context, 6)));
        row.setClickable(true);
        row.setFocusable(true);

        android.widget.ImageView thumb = new android.widget.ImageView(form.context);
        thumb.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
        thumb.setBackground(Ui.outline(1, 0xffcccccc, Ui.dp(form.context, 3)));
        row.addView(thumb, new LinearLayout.LayoutParams(Ui.dp(form.context, 40), Ui.dp(form.context, 40)));

        android.widget.TextView label = new android.widget.TextView(form.context);
        label.setTextColor(android.graphics.Color.BLACK);
        label.setPadding(Ui.dp(form.context, 10), 0, Ui.dp(form.context, 6), 0);
        row.addView(label, new LinearLayout.LayoutParams(0, -2, 1f));

        android.widget.TextView action = new android.widget.TextView(form.context);
        action.setText("Choose\u2026");
        action.setTextColor(0xff444444);
        row.addView(action);

        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(-1, -2);
        rowLp.setMargins(0, Ui.dp(form.context, 6), 0, Ui.dp(form.context, 4));
        form.content.addView(row, rowLp);
        Tooltips.set(row, "tool_setting.texture_pick");

        java.util.function.Function<ToolSettings, TextureLibrary.Texture> resolved = s -> {
            if (s.texture != TextureLibrary.Texture.NONE) return s.texture;
            if (allowNone) return TextureLibrary.Texture.NONE;
            return toneShaderDefault ? TextureLibrary.Texture.FINE_TOOTH : TextureLibrary.Texture.CRACKLE;
        };

        Runnable syncRow = () -> {
            ToolSettings s = form.current();
            TextureLibrary.Texture tex = resolved.apply(s);
            thumb.setImageBitmap(TexturePickerDialog.thumbnail(tex, s.textureInvert));
            String prefix = allowNone ? "Texture: " : "";
            label.setText(prefix + (tex == TextureLibrary.Texture.NONE ? "None" : tex.label));
            row.setContentDescription("Texture: " + tex.label + ". Tap to choose.");
        };
        form.addRefresher(syncRow);
        syncRow.run();

        row.setOnClickListener(v -> {
            if (!(form.context instanceof PaintActivity)) return;
            PaintActivity app = (PaintActivity) form.context;
            ToolSettings s = form.current();
            TexturePickerDialog.show(app, resolved.apply(s), allowNone, s.textureInvert,
                    picked -> form.apply(cur -> cur.texture(picked)));
        });

        SeekBar scale = form.slider("Texture scale", s -> "Scale\n" + s.textureScale + "%",
                s -> TextureLibrary.MIN_SCALE, s -> TextureLibrary.MAX_SCALE,
                s -> s.textureScale, ToolSettings::textureScale);
        tagSlider(scale, "tool_setting.texture_scale");

        String depthName = allowNone ? "Texture strength" : "Depth";
        SeekBar strength = form.percent("Texture depth", depthName,
                s -> s.textureStrength, ToolSettings::textureStrength);
        tagSlider(strength, "tool_setting.texture_strength");

        SeekBar angle = null;
        if (showAngle) {
            angle = form.slider("Texture angle", s -> "Angle\n" + s.angle + "°",
                    s -> 0, s -> 180, s -> s.angle, ToolSettings::angle);
            tagSlider(angle, "tool_setting.texture_angle");
        }

        android.widget.CheckBox invert = form.check("Invert texture",
                s -> s.textureInvert, ToolSettings::textureInvert);
        Tooltips.set(invert, "tool_setting.texture_invert");

        android.widget.ImageView preview = null;
        if (showPreview) {
            preview = new android.widget.ImageView(form.context);
            preview.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
            preview.setBackground(Ui.outline(1, 0xff888888, Ui.dp(form.context, 4)));
            preview.setPadding(Ui.dp(form.context, 1), Ui.dp(form.context, 1), Ui.dp(form.context, 1), Ui.dp(form.context, 1));
            preview.setContentDescription("Fill texture preview");
            Tooltips.set(preview, "tool_setting.texture_preview");
            LinearLayout.LayoutParams prevLp = new LinearLayout.LayoutParams(-1, Ui.dp(form.context, 84));
            prevLp.setMargins(0, Ui.dp(form.context, 6), 0, Ui.dp(form.context, 4));
            form.content.addView(preview, prevLp);
            final android.widget.ImageView previewRef = preview;
            final String[] lastKey = {""};
            final android.graphics.Bitmap[] lastBitmap = {null};
            int prevW = Ui.dp(form.context, 320);
            int prevH = Ui.dp(form.context, 84);
            Runnable syncPreview = () -> {
                ToolSettings s = form.current();
                TextureLibrary.Texture tex = resolved.apply(s);
                int ang = showAngle ? s.angle : 0;
                String key = tex.ordinal() + ":" + s.textureScale + ":" + s.textureStrength + ":" + ang + ":" + s.textureInvert;
                if (key.equals(lastKey[0])) return;
                lastKey[0] = key;
                android.graphics.Bitmap next = TexturePickerDialog.preview(tex, s.textureScale, s.textureStrength, ang, s.textureInvert, prevW, prevH);
                previewRef.setImageBitmap(next);
                if (lastBitmap[0] != null && lastBitmap[0] != next && !lastBitmap[0].isRecycled()) {
                    lastBitmap[0].recycle();
                }
                lastBitmap[0] = next;
            };
            form.addRefresher(syncPreview);
            syncPreview.run();
        }

        if (allowNone) {
            java.util.function.Predicate<ToolSettings> active = s -> s.texture != TextureLibrary.Texture.NONE;
            form.visibleWhen((View) scale.getParent(), active);
            form.visibleWhen((View) strength.getParent(), active);
            if (angle != null) form.visibleWhen((View) angle.getParent(), active);
            form.visibleWhen(invert, active);
            if (preview != null) form.visibleWhen(preview, active);
        }
    }

    private static void shapes(SettingsForm form, ToolSettings current) {
        boolean line = current.shape == ToolSettings.Shape.LINE;
        android.widget.RadioGroup fillChoice = form.radio(filled -> filled ? "Filled" : "Outline", filled -> filled ? "Filled shape" : "Outline shape",
                s -> s.filled, ToolSettings::filled, false, true);
        Tooltips.set(fillChoice.getChildAt(0), "tool_setting.shape_outline");
        Tooltips.set(fillChoice.getChildAt(1), "tool_setting.shape_filled");
        form.visibleWhen(fillChoice, s -> !line);
        String caption = line ? "Line width" : "Outline width";
        SeekBar width = form.slider("Shape outline width", s -> caption + "\n" + s.outlineWidth + " px",
                s -> 1, s -> 128, s -> s.outlineWidth, ToolSettings::outlineWidth);
        tagSlider(width, "tool_setting.outline_width");
        form.visibleWhen((View)width.getParent(), s -> line || !s.filled);
        form.hint(current.shape == ToolSettings.Shape.CIRCLE
                ? "Start at the center · drag to set radius · adjust handles · tap outside to finish"
                : "Drag to size · adjust handles · tap outside to finish");
    }

    /** Linked minimum/maximum size sliders: raising min past max raises max; lowering max stops at min. */
    private static void sizes(SettingsForm form, String dimension, int limit) {
        tagSlider(form.slider("Minimum " + dimension, s -> "Min " + dimension + "\n" + s.minimum + " px",
                s -> 1, s -> limit, s -> s.minimum, BrushSizeSliders::applyMin), "tool_setting.min_size");
        tagSlider(form.slider("Maximum " + dimension, s -> "Max " + dimension + "\n" + s.maximum + " px",
                s -> 2, s -> limit, s -> s.maximum, BrushSizeSliders::applyMax), "tool_setting.max_size");
    }
    private static void tagSlider(SeekBar bar, String key) {
        Tooltips.set(bar, key);
        if (bar.getParent() instanceof View) Tooltips.set((View)bar.getParent(), key);
    }

    /** The variant row above a tool's controls, or null for tools without variants. */
    static LinearLayout variants(Context context, ToolSettings current, boolean shapeChosen, boolean allowHeadChoice,
                                 Consumer<ToolSettings.Head> head, Consumer<ToolSettings.Tool> pen,
                                 Consumer<ToolSettings.Gradient> fill, Consumer<ToolSettings.Shape> shape) {
        LinearLayout row = new LinearLayout(context);
        if (current.tool.water) {
            row.setContentDescription("Brush pens");
            for (ToolSettings.Tool choice : new ToolSettings.Tool[]{ToolSettings.Tool.BRUSH_PEN, ToolSettings.Tool.WET_BRUSH_PEN}) {
                String label = choice.flowing ? "Wet" : "Dry";
                Button button = SettingsForm.choice(context, label, ToolIcons.of(choice), current.tool == choice, () -> pen.accept(choice));
                button.setContentDescription(label + " brush pen");
                Tooltips.set(button, choice.flowing ? "variant.brush_pen.wet" : "variant.brush_pen.dry");
                SettingsForm.addChoice(row, button, 84);
            }
        } else if (current.isBrush()) {
            if (!allowHeadChoice) return null;
            row.setContentDescription("Brush tips");
            for (ToolSettings.Head choice : ToolSettings.Head.values()) {
                Button button = SettingsForm.choice(context, choice.label, ToolIcons.tip(choice), current.head == choice, () -> head.accept(choice));
                button.setContentDescription(choice.label + " " + current.label());
                Tooltips.set(button, choice == ToolSettings.Head.ROUND ? "variant.head.round"
                        : choice == ToolSettings.Head.FLAT ? "variant.head.flat" : "variant.head.filbert");
                SettingsForm.addChoice(row, button, 84);
            }
        } else if (current.tool == ToolSettings.Tool.FILL) {
            row.setBaselineAligned(false); row.setContentDescription("Fill choices");
            for (ToolSettings.Gradient type : new ToolSettings.Gradient[]{ToolSettings.Gradient.FLAT, ToolSettings.Gradient.LINEAR, ToolSettings.Gradient.CIRCULAR}) {
                String label = type == ToolSettings.Gradient.FLAT ? "Flat fill" : type.label + " gradient";
                Button button = SettingsForm.choice(context, label, ToolIcons.fill(type), current.gradient == type, () -> fill.accept(type));
                button.setContentDescription(label);
                Tooltips.set(button, type == ToolSettings.Gradient.FLAT ? "variant.fill.flat"
                        : type == ToolSettings.Gradient.LINEAR ? "variant.fill.linear" : "variant.fill.circular");
                SettingsForm.addChoice(row, button, 112);
            }
        } else if (current.tool == ToolSettings.Tool.SHAPES) {
            row.setContentDescription("Shape choices");
            for (ToolSettings.Shape choice : ToolSettings.Shape.values()) {
                Button button = SettingsForm.choice(context, choice.label, ToolIcons.shape(choice),
                        current.shape == choice && shapeChosen, () -> shape.accept(choice));
                button.setContentDescription(choice.label + " shape");
                Tooltips.set(button, "variant.shape." + choice.name().toLowerCase(java.util.Locale.ROOT));
                SettingsForm.addChoice(row, button, 84);
            }
        } else return null;
        return row;
    }
}
