package io.github.mpdairy.monopaint;

import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.RadioGroup;
import android.widget.SeekBar;
import android.widget.TextView;
import java.util.ArrayList;

/** The Settings dialog: drawing hand, rotation, sizes, wet gravity, smooth edges, screen drawing, tablet simulation and toolbar contents. */
final class AppSettingsDialog {
    private final PaintActivity app;
    private final PaintPreferences prefs;
    private final LinearLayout content;
    AlertDialog dialog;

    AppSettingsDialog(PaintActivity app) {
        this.app = app; prefs = app.prefs;
        content = new LinearLayout(app); content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(20), dp(8), dp(20), dp(8));
        label("Drawing hand");
        RadioGroup hand = SettingsForm.pair(app, "Right-handed", "Left-handed", prefs.toolboxRight(),
                left -> { prefs.setToolboxRight(left); app.applyToolboxSide(); });
        Tooltips.set(hand.getChildAt(0), "settings.hand_right");
        Tooltips.set(hand.getChildAt(1), "settings.hand_left");
        content.addView(hand);
        Button manualRotation = new Button(app);
        manualRotation.setText(app.landscape ? "Turn to portrait" : "Turn to landscape");
        Tooltips.set(manualRotation, "settings.rotate");
        content.addView(manualRotation);
        label("Settings text size");
        RadioGroup textSizes = SettingsForm.pair(app, "Medium", "Large", prefs.largeSettingsText(), large -> {
            prefs.setLargeSettingsText(large);
            SettingsForm.style(dialog.getWindow().getDecorView(), large); content.requestLayout();
        });
        textSizes.getChildAt(0).setContentDescription("Medium settings text");
        textSizes.getChildAt(1).setContentDescription("Large settings text");
        Tooltips.set(textSizes.getChildAt(0), "settings.text_medium");
        Tooltips.set(textSizes.getChildAt(1), "settings.text_large");
        content.addView(textSizes);
        int tooltipSeconds = prefs.tooltipDismissSeconds(app.tooltips.catalog.defaultDismissSeconds());
        TextView tooltipLabel = new TextView(app);
        tooltipLabel.setText("Tooltip display\n" + tooltipSeconds + " s");
        SeekBar tooltipBar = new SeekBar(app);
        tooltipBar.setContentDescription("Tooltip display duration");
        tooltipBar.setMax(TooltipCatalog.MAX_DISMISS_SECONDS - TooltipCatalog.MIN_DISMISS_SECONDS);
        tooltipBar.setProgress(tooltipSeconds - TooltipCatalog.MIN_DISMISS_SECONDS);
        SettingsForm.sliderRow(content, tooltipLabel, tooltipBar, prefs.largeSettingsText());
        View tooltipRow = content.getChildAt(content.getChildCount() - 1);
        Tooltips.set(tooltipRow, "settings.tooltip_duration");
        Tooltips.set(tooltipBar, "settings.tooltip_duration");
        Ui.onProgress(tooltipBar, progress -> {
            int seconds = TooltipCatalog.MIN_DISMISS_SECONDS + progress;
            tooltipLabel.setText("Tooltip display\n" + seconds + " s");
            prefs.setTooltipDismissSeconds(seconds);
        });
        CheckBox gravity = new CheckBox(app);
        gravity.setText("Watercolor uses gravity"); gravity.setContentDescription("Watercolor uses gravity");
        gravity.setChecked(prefs.wetGravity());
        gravity.setOnCheckedChangeListener((button, checked) -> prefs.setWetGravity(checked));
        Tooltips.set(gravity, "settings.wet_gravity");
        content.addView(gravity);
        CheckBox smooth = new CheckBox(app);
        smooth.setText("Smooth brush edges (better for PNG exports; adds a tiny bit of lag)"); smooth.setContentDescription("Smooth brush edges");
        smooth.setChecked(prefs.smoothEdges());
        smooth.setOnCheckedChangeListener((button, checked) -> prefs.setSmoothEdges(checked));
        Tooltips.set(smooth, "settings.smooth_edges");
        content.addView(smooth);
        CheckBox autoMedium = new CheckBox(app);
        autoMedium.setText("Auto-switch paint mode for brushes (opaque, transparent, watercolor)");
        autoMedium.setContentDescription("Auto-switch paint mode for brushes");
        autoMedium.setChecked(prefs.autoSwitchBrushMedium());
        autoMedium.setOnCheckedChangeListener((button, checked) -> prefs.setAutoSwitchBrushMedium(checked));
        Tooltips.set(autoMedium, "settings.auto_brush_medium");
        content.addView(autoMedium);
        label("Brush cursor");
        RadioGroup cursor = new RadioGroup(app);
        cursor.setOrientation(LinearLayout.HORIZONTAL);
        cursor.setBaselineAligned(false);
        cursor.setGravity(Gravity.CENTER_VERTICAL);
        ToolSettings.CursorMode currentCursor = prefs.brushCursorMode();
        for (ToolSettings.CursorMode mode : ToolSettings.CursorMode.values()) {
            android.widget.RadioButton choice = new android.widget.RadioButton(app);
            choice.setId(View.generateViewId());
            choice.setText(mode.label);
            choice.setTextColor(Color.BLACK);
            choice.setGravity(Gravity.CENTER_VERTICAL);
            choice.setMinHeight(dp(48));
            choice.setPadding(choice.getPaddingLeft(), dp(4), dp(4), dp(4));
            choice.setTag(mode);
            choice.setContentDescription("Brush cursor " + mode.label.toLowerCase(java.util.Locale.ROOT));
            Tooltips.set(choice, mode == ToolSettings.CursorMode.OFF ? "settings.brush_cursor_off"
                    : mode == ToolSettings.CursorMode.HOVER ? "settings.brush_cursor_hover"
                    : "settings.brush_cursor_drawing");
            cursor.addView(choice, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
            choice.setChecked(mode == currentCursor);
        }
        cursor.setOnCheckedChangeListener((g, id) -> {
            View choice = g.findViewById(id);
            if (choice != null && choice.getTag() instanceof ToolSettings.CursorMode) {
                prefs.setBrushCursorMode((ToolSettings.CursorMode) choice.getTag());
            }
        });
        content.addView(cursor);
        content.addView(SettingsForm.hintText(app,
                "Hover shows min and max size; while drawing tracks live pressure and tilt. Per-brush settings can override this."));
        int cursorThickness = prefs.brushCursorThickness();
        TextView cursorThicknessLabel = new TextView(app);
        cursorThicknessLabel.setText("Cursor outline\n" + cursorThickness + " px");
        SeekBar cursorThicknessBar = new SeekBar(app);
        cursorThicknessBar.setContentDescription("Brush cursor outline thickness");
        cursorThicknessBar.setMax(BrushCursor.MAX_THICKNESS - BrushCursor.MIN_THICKNESS);
        cursorThicknessBar.setProgress(cursorThickness - BrushCursor.MIN_THICKNESS);
        SettingsForm.sliderRow(content, cursorThicknessLabel, cursorThicknessBar, prefs.largeSettingsText());
        View cursorThicknessRow = content.getChildAt(content.getChildCount() - 1);
        Tooltips.set(cursorThicknessRow, "settings.brush_cursor_thickness");
        Tooltips.set(cursorThicknessBar, "settings.brush_cursor_thickness");

        LinearLayout cursorPreviewRow = new LinearLayout(app);
        cursorPreviewRow.setOrientation(LinearLayout.HORIZONTAL);
        cursorPreviewRow.setGravity(Gravity.CENTER_VERTICAL);
        cursorPreviewRow.setPadding(0, dp(4), 0, dp(8));
        View cursorPreview = new View(app) {
            @Override protected void onDraw(android.graphics.Canvas canvas) {
                BrushCursor.drawPreview(canvas, getWidth(), getHeight(), prefs.brushCursorThickness());
            }
        };
        cursorPreview.setContentDescription("Brush cursor outline preview");
        Tooltips.set(cursorPreview, "settings.brush_cursor_thickness");
        LinearLayout.LayoutParams previewParams = new LinearLayout.LayoutParams(0, dp(64), 1);
        previewParams.setMargins(0, 0, dp(12), 0);
        cursorPreviewRow.addView(cursorPreview, previewParams);

        Button resetCursorThickness = new Button(app);
        resetCursorThickness.setText("Reset");
        resetCursorThickness.setAllCaps(false);
        resetCursorThickness.setTextColor(Color.BLACK);
        resetCursorThickness.setBackground(Ui.outline(1, Color.BLACK, dp(4)));
        resetCursorThickness.setStateListAnimator(null);
        resetCursorThickness.setContentDescription("Reset cursor outline thickness");
        Tooltips.set(resetCursorThickness, "settings.brush_cursor_thickness_reset");
        Ui.setDimmed(resetCursorThickness, cursorThickness != BrushCursor.DEFAULT_THICKNESS, 0.35f);
        cursorPreviewRow.addView(resetCursorThickness, new LinearLayout.LayoutParams(dp(84), dp(44)));
        content.addView(cursorPreviewRow);

        Ui.onProgress(cursorThicknessBar, progress -> {
            int px = BrushCursor.MIN_THICKNESS + progress;
            prefs.setBrushCursorThickness(px);
            cursorThicknessLabel.setText("Cursor outline\n" + px + " px");
            cursorPreview.invalidate();
            Ui.setDimmed(resetCursorThickness, px != BrushCursor.DEFAULT_THICKNESS, 0.35f);
        });
        resetCursorThickness.setOnClickListener(v -> {
            prefs.setBrushCursorThickness(BrushCursor.DEFAULT_THICKNESS);
            cursorThicknessBar.setProgress(BrushCursor.DEFAULT_THICKNESS - BrushCursor.MIN_THICKNESS);
            cursorThicknessLabel.setText("Cursor outline\n" + BrushCursor.DEFAULT_THICKNESS + " px");
            cursorPreview.invalidate();
            Ui.setDimmed(resetCursorThickness, false, 0.35f);
        });
        quickBrushSizeSlidersSection();
        if (Device.supernote()) screenDrawing();
        CheckBox simulate = new CheckBox(app);
        if (app.canSimulate()) {
            String label = app.device.simulates.name + " Simulation Mode";
            simulate.setText(label); simulate.setContentDescription(label);
            simulate.setChecked(app.simulating());
            Tooltips.set(simulate, "settings.simulate");
            content.addView(simulate);
        }
        label("Toolbar");
        LinearLayout brushSlotOrderList = new LinearLayout(app);
        brushSlotOrderList.setOrientation(LinearLayout.VERTICAL);
        content.addView(brushSlotStepper(() -> renderBrushSlotOrder(brushSlotOrderList)));
        content.addView(brushSlotOrderList);
        renderBrushSlotOrder(brushSlotOrderList);
        LinearLayout toolsList = new LinearLayout(app); toolsList.setOrientation(LinearLayout.VERTICAL);
        content.addView(toolsList); renderToolbarSettings(toolsList);
        content.addView(SettingsForm.hintText(app,
                "Monopainter " + BuildConfig.VERSION_NAME + " (build " + BuildConfig.VERSION_CODE + ")"));
        SettingsForm.style(content, prefs.largeSettingsText());
        SettingsScroller scroll = new SettingsScroller(app, content);
        dialog = new AlertDialog.Builder(app).setTitle("Settings").setView(scroll).setPositiveButton("Done", null).create();
        dialog.show(); app.compactDialog(dialog, 520);
        simulate.setOnCheckedChangeListener((button, checked) -> { dialog.dismiss(); app.setSimulating(checked); });
        manualRotation.setOnClickListener(v -> { dialog.dismiss(); app.requestQuarter(app.landscape ? 0 : 3); });
    }
    private int dp(float value) { return app.dp(value); }
    /** Pen-only min/max brush-size sliders beside the side panel. */
    private void quickBrushSizeSlidersSection() {
        label("Quick brush size sliders");
        CheckBox enabled = new CheckBox(app);
        enabled.setText("Show pen-only size sliders");
        enabled.setContentDescription("Show pen-only brush size sliders");
        enabled.setChecked(prefs.brushSizeSlidersEnabled());
        Tooltips.set(enabled, "settings.size_sliders_enabled");
        content.addView(enabled);

        RadioGroup activation = SettingsForm.pair(app, "On pen hover", "Always on",
                !prefs.brushSizeSlidersHoverOnly(), alwaysOn -> {
                    prefs.setBrushSizeSlidersHoverOnly(!alwaysOn);
                    if (app.brushSizeSliders != null) app.brushSizeSliders.refreshSettings();
                });
        activation.getChildAt(0).setContentDescription("Show size sliders only on pen hover");
        activation.getChildAt(1).setContentDescription("Always show size sliders");
        Tooltips.set(activation.getChildAt(0), "settings.size_sliders_hover");
        Tooltips.set(activation.getChildAt(1), "settings.size_sliders_always");
        content.addView(activation);

        int currentOpacity = prefs.brushSizeSlidersOpacity();
        TextView opacityLabel = new TextView(app);
        opacityLabel.setText("Slider opacity\n" + BrushSizeSliders.opacityDescription(currentOpacity));
        SeekBar opacityBar = new SeekBar(app);
        opacityBar.setContentDescription("Brush size slider opacity");
        opacityBar.setMax(BrushSizeSliders.MAX_OPACITY - BrushSizeSliders.MIN_OPACITY);
        opacityBar.setProgress(currentOpacity - BrushSizeSliders.MIN_OPACITY);
        SettingsForm.sliderRow(content, opacityLabel, opacityBar, prefs.largeSettingsText());
        View opacityRow = content.getChildAt(content.getChildCount() - 1);
        Tooltips.set(opacityRow, "settings.size_sliders_opacity");
        Tooltips.set(opacityBar, "settings.size_sliders_opacity");
        Ui.onProgress(opacityBar, progress -> {
            int pct = BrushSizeSliders.MIN_OPACITY + progress;
            prefs.setBrushSizeSlidersOpacity(pct);
            opacityLabel.setText("Slider opacity\n" + BrushSizeSliders.opacityDescription(pct));
            if (app.brushSizeSliders != null) app.brushSizeSliders.refreshSettings();
        });

        Runnable syncEnabled = () -> {
            boolean on = prefs.brushSizeSlidersEnabled();
            Ui.setDimmed(activation, on, 0.35f);
            Ui.setDimmed(opacityRow, on, 0.35f);
            opacityBar.setEnabled(on);
            for (int i = 0; i < activation.getChildCount(); i++) activation.getChildAt(i).setEnabled(on);
        };
        syncEnabled.run();
        enabled.setOnCheckedChangeListener((button, checked) -> {
            prefs.setBrushSizeSlidersEnabled(checked);
            syncEnabled.run();
            if (app.brushSizeSliders != null) app.brushSizeSliders.refreshSettings();
        });
        content.addView(SettingsForm.hintText(app,
                "Minimal pen-only min/max sliders along the side panel for brushes, eraser, and blending stump. Ignores fingers."));
    }
    /** Fast e-ink or Android drawing, with the firmware build so a report can name it. */
    private void screenDrawing() {
        label("Screen drawing");
        RadioGroup drawing = SettingsForm.pair(app, "Fast e-ink", "Standard Android", prefs.androidDrawing(),
                app::setAndroidDrawing);
        drawing.getChildAt(0).setContentDescription("Fast e-ink drawing");
        drawing.getChildAt(1).setContentDescription("Standard Android drawing");
        Tooltips.set(drawing.getChildAt(0), "settings.drawing_fast");
        Tooltips.set(drawing.getChildAt(1), "settings.drawing_android");
        content.addView(drawing);
        String tested = app.device.firmwareTested() ? "tested on this tablet"
                : "not yet tested on this tablet. If the screen misbehaves, try Standard Android.";
        content.addView(SettingsForm.hintText(app, "Firmware " + Device.firmware() + ": " + tested));
    }
    private void label(String text) {
        TextView label = new TextView(app); label.setText(text); content.addView(label);
    }

    /** One row per toolbar entry: visibility checkbox and move up/down buttons. */
    private void renderToolbarSettings(LinearLayout list) {
        list.removeAllViews();
        ArrayList<String> order = app.toolbar.toolbarOrder();
        for (int index = 0; index < order.size(); index++) {
            String key = order.get(index);
            LinearLayout row = new LinearLayout(app); row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, dp(4), 0, dp(4)); list.addView(row, new LinearLayout.LayoutParams(-1, dp(56)));
            String name = entryName(key);
            CheckBox visible = new CheckBox(app); visible.setText(name); visible.setTextColor(Color.BLACK); visible.setTextSize(15);
            Drawable icon = app.getDrawable(entryIcon(key));
            icon.setBounds(0, 0, dp(28), dp(28));
            visible.setCompoundDrawables(icon, null, null, null); visible.setCompoundDrawablePadding(dp(12));
            visible.setPadding(dp(4), 0, dp(8), 0);
            visible.setChecked(prefs.toolbarItemVisible(key));
            Tooltips.set(visible, "settings.toolbar_visible");
            row.addView(visible, new LinearLayout.LayoutParams(0, -1, 1));
            visible.setOnCheckedChangeListener((button, checked) -> {
                if (!app.toolbar.setVisible(key, checked)) {
                    button.setChecked(true); app.message("Keep at least one regular tool visible.");
                }
            });
            for (int direction : new int[]{-1, 1}) {
                ImageButton move = new ImageButton(app);
                move.setImageResource(direction < 0 ? R.drawable.ic_move_up : R.drawable.ic_move_down);
                move.setContentDescription("Move " + name + (direction < 0 ? " up" : " down"));
                Tooltips.set(move, direction < 0 ? "settings.toolbar_move_up" : "settings.toolbar_move_down");
                move.setBackgroundColor(Color.WHITE); move.setPadding(dp(12), dp(12), dp(12), dp(12));
                Ui.setDimmed(move, index+direction >= 0 && index+direction < order.size(), .25f);
                row.addView(move, new LinearLayout.LayoutParams(dp(48), dp(48)));
                move.setOnClickListener(v -> { app.toolbar.move(key, direction); renderToolbarSettings(list); });
            }
            if (index+1 < order.size()) {
                View divider = new View(app); divider.setBackgroundColor(0xffdddddd);
                list.addView(divider, new LinearLayout.LayoutParams(-1, dp(1)));
            }
        }
        SettingsForm.style(list, prefs.largeSettingsText());
    }
    private LinearLayout brushSlotStepper(Runnable onCountChanged) {
        LinearLayout row = new LinearLayout(app);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(4), 0, dp(6));
        int defaultCount = app.layoutDevice().defaultBrushSlots;
        TextView title = new TextView(app);
        title.setText("Brush slots (default " + defaultCount + ")");
        title.setTextColor(Color.BLACK);
        title.setTextSize(15);
        row.addView(title, new LinearLayout.LayoutParams(0, -2, 1));

        TextView value = new TextView(app);
        value.setText(String.valueOf(app.brushSlots.visibleCount()));
        value.setTextColor(Color.BLACK);
        value.setTextSize(16);
        value.setGravity(Gravity.CENTER);
        value.setPadding(dp(8), 0, dp(8), 0);

        Button minus = new Button(app);
        minus.setText("−");
        minus.setTextColor(Color.BLACK);
        minus.setBackground(Ui.outline(1, Color.BLACK, dp(4)));
        minus.setStateListAnimator(null);
        minus.setContentDescription("Decrease brush slots");
        Tooltips.set(minus, "settings.brush_slots");

        Button plus = new Button(app);
        plus.setText("+");
        plus.setTextColor(Color.BLACK);
        plus.setBackground(Ui.outline(1, Color.BLACK, dp(4)));
        plus.setStateListAnimator(null);
        plus.setContentDescription("Increase brush slots");
        Tooltips.set(plus, "settings.brush_slots");

        Runnable updateButtons = () -> {
            int count = app.brushSlots.visibleCount();
            value.setText(String.valueOf(count));
            Ui.setDimmed(minus, count > BrushSlots.MIN_SLOTS, .25f);
            Ui.setDimmed(plus, count < BrushSlots.MAX_SLOTS, .25f);
        };
        minus.setOnClickListener(v -> {
            app.setBrushSlotCount(app.brushSlots.visibleCount() - 1);
            updateButtons.run();
            if (onCountChanged != null) onCountChanged.run();
        });
        plus.setOnClickListener(v -> {
            app.setBrushSlotCount(app.brushSlots.visibleCount() + 1);
            updateButtons.run();
            if (onCountChanged != null) onCountChanged.run();
        });
        updateButtons.run();

        row.addView(minus, new LinearLayout.LayoutParams(dp(44), dp(40)));
        row.addView(value, new LinearLayout.LayoutParams(dp(36), -2));
        row.addView(plus, new LinearLayout.LayoutParams(dp(44), dp(40)));
        Tooltips.set(row, "settings.brush_slots");
        return row;
    }

    /** Reorderable list of visible brush slots inside Settings -> Toolbar. */
    private void renderBrushSlotOrder(LinearLayout list) {
        list.removeAllViews();
        int count = app.brushSlots.visibleCount();
        for (int i = 0; i < count; i++) {
            final int slotIndex = i;
            BrushCatalog.BrushEntry entry = app.brushEntryForSlot(i);
            int subCount = app.brushSlots.slot(i).brushIds().size();
            LinearLayout row = new LinearLayout(app);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(12), dp(2), 0, dp(2));
            list.addView(row, new LinearLayout.LayoutParams(-1, dp(48)));

            android.widget.ImageView icon = new android.widget.ImageView(app);
            icon.setImageResource(ToolIcons.of(entry));
            LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(dp(24), dp(24));
            iconParams.rightMargin = dp(10);
            row.addView(icon, iconParams);

            String slotLabel = "Slot " + (i + 1) + ": " + entry.name
                    + (subCount > 1 ? " (+" + (subCount - 1) + ")" : "");
            TextView name = new TextView(app);
            name.setText(slotLabel);
            name.setTextColor(Color.BLACK);
            name.setTextSize(14);
            name.setSingleLine(true);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            row.addView(name, new LinearLayout.LayoutParams(0, -2, 1));

            for (int direction : new int[]{-1, 1}) {
                ImageButton move = new ImageButton(app);
                move.setImageResource(direction < 0 ? R.drawable.ic_move_up : R.drawable.ic_move_down);
                move.setContentDescription("Move brush slot " + (i + 1) + (direction < 0 ? " up" : " down"));
                Tooltips.set(move, direction < 0 ? "settings.brush_slot_move_up" : "settings.brush_slot_move_down");
                move.setBackgroundColor(Color.WHITE);
                move.setPadding(dp(12), dp(12), dp(12), dp(12));
                boolean canMove = slotIndex + direction >= 0 && slotIndex + direction < count;
                Ui.setDimmed(move, canMove, .25f);
                row.addView(move, new LinearLayout.LayoutParams(dp(44), dp(44)));
                move.setOnClickListener(v -> {
                    if (app.moveBrushSlot(slotIndex, slotIndex + direction)) {
                        renderBrushSlotOrder(list);
                    }
                });
            }
            if (i + 1 < count) {
                View divider = new View(app);
                divider.setBackgroundColor(0xffeeeeee);
                LinearLayout.LayoutParams dpParams = new LinearLayout.LayoutParams(-1, dp(1));
                dpParams.leftMargin = dp(12);
                list.addView(divider, dpParams);
            }
        }
        View bottomSep = new View(app);
        bottomSep.setBackgroundColor(0xffcccccc);
        LinearLayout.LayoutParams sepParams = new LinearLayout.LayoutParams(-1, dp(1));
        sepParams.topMargin = dp(4);
        sepParams.bottomMargin = dp(4);
        list.addView(bottomSep, sepParams);
        SettingsForm.style(list, prefs.largeSettingsText());
    }
    private String entryName(String key) {
        switch (key) {
            case Toolbar.BRUSHES: return "Brush slots";
            case Toolbar.TEXT: return "Text";
            case Toolbar.LAYERS: return "Layers";
            case Toolbar.GRID: return "Guide grid";
            case Toolbar.ZOOM: return "Zoom";
            case Toolbar.PALETTE: return "Palette";
            default: return app.library.builtin(ToolSettings.Tool.valueOf(key)).label();
        }
    }
    private int entryIcon(String key) {
        switch (key) {
            case Toolbar.BRUSHES: return R.drawable.ic_brush;
            case Toolbar.TEXT: return R.drawable.ic_text;
            case Toolbar.LAYERS: return R.drawable.ic_layers;
            case Toolbar.GRID: return R.drawable.ic_grid;
            case Toolbar.ZOOM: return R.drawable.ic_zoom;
            case Toolbar.PALETTE: return R.drawable.ic_palette;
            default:
                ToolSettings settings = app.library.builtin(ToolSettings.Tool.valueOf(key));
                return settings.tool == ToolSettings.Tool.SHAPES ? R.drawable.ic_shapes : ToolIcons.of(settings);
        }
    }
}
