package io.github.mpdairy.monopaint;

import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Settings panel for the active brush slot or utility tool.
 * Legacy brushes show their existing {@link ToolControls} form; Supernote Note pens
 * render a dedicated Note-style attribute panel with per-preset widths, live S-curve
 * width stepper, and 4 preset shade swatches.
 */
final class ToolSettingsPanel extends SidePanel {
    private final boolean isBrushSlot;
    private final int slotIndex;
    private final ToolSettings.Tool tool;
    private boolean customShapesTab;
    private String activeCustomGroup;
    private String customSearchQuery = "";
    private boolean customSelectMode;
    private final java.util.LinkedHashSet<String> selectedCustomIds = new java.util.LinkedHashSet<>();
    private final java.util.List<TextView> invertedTexts = new java.util.ArrayList<>();
    private final java.util.List<TextView> compactLabels = new java.util.ArrayList<>();
    private ImageView previewView;
    private Button resetButton;

    ToolSettingsPanel(PaintActivity app, View anchor) {
        super(app, anchor, width(app));
        slotIndex = app.brushSlots.activeSlot();
        isBrushSlot = slotIndex >= 0;
        tool = app.library.current().tool;
        customShapesTab = app.activeCustomShape != null;
        if (app.activeCustomShape != null) {
            activeCustomGroup = CustomShape.normalizeGroup(app.activeCustomShape.group);
        }
        popup.setOnDismissListener(() -> {
            if (app.toolPicker == popup) app.toolPicker = null;
            if (app.toolbar != null) app.toolbar.refreshToolSelection();
        });
        render();
    }

    private static int width(PaintActivity app) {
        boolean large = app.prefs.largeSettingsText();
        return app.library.current().tool == ToolSettings.Tool.SHAPES ? (large ? 560 : 520) : (large ? 448 : 400);
    }

    private ToolLibrary library() { return app.library; }
    private boolean shapeChosen() { return app.toolbar.shapeChosen(); }

    void render() {
        panel.removeAllViews();
        invertedTexts.clear();
        compactLabels.clear();
        previewView = null;
        resetButton = null;
        ToolSettings current = library().current();

        BrushCatalog.BrushEntry activeEntry = isBrushSlot ? app.brushEntryForSlot(slotIndex) : null;
        if (activeEntry != null && activeEntry.noteProfile != null) {
            renderNotePenPanel(activeEntry);
            SettingsForm.style(panel, app.prefs.largeSettingsText());
            onStyled();
            if (popup.isShowing()) position();
            return;
        }
        if (tool == ToolSettings.Tool.SHAPES) {
            renderShapesPanel(current);
            SettingsForm.style(panel, app.prefs.largeSettingsText());
            onStyled();
            if (popup.isShowing()) position();
            return;
        }

        if (activeEntry != null) {
            panel.addView(brushHeader(activeEntry));
            previewView = new ImageView(app);
            previewView.setImageBitmap(BrushPreview.render(activeEntry));
            previewView.setScaleType(ImageView.ScaleType.FIT_CENTER);
            previewView.setBackground(Ui.outline(1, 0xffcccccc, app.dp(4)));
            previewView.setContentDescription(activeEntry.name + " stroke sample");
            LinearLayout.LayoutParams prevParams = new LinearLayout.LayoutParams(-1, app.dp(48));
            prevParams.setMargins(0, app.dp(4), 0, app.dp(8));
            panel.addView(previewView, prevParams);
        }

        boolean allowHeadChoice = activeEntry == null || !activeEntry.fixedHead();
        LinearLayout variants = ToolControls.variants(app, current, shapeChosen(), allowHeadChoice,
                head -> {
                    if (isBrushSlot) {
                        app.editActiveBrush(current.head(head).automaticHead());
                    } else {
                        library().selectHead(head);
                    }
                    variantChosen();
                },
                pen -> {
                    if (isBrushSlot) {
                        app.editActiveBrush(ToolSettings.defaults(pen));
                    } else {
                        library().select(pen);
                    }
                    variantChosen();
                },
                type -> { library().edit(library().current().gradient(type)); variantChosen(); },
                shape -> {
                    library().edit(library().current().shape(shape));
                    app.prefs.setShapeChosen();
                    variantChosen();
                });
        if (variants != null) panel.addView(variants);

        SettingsForm form = null;
        if (tool != ToolSettings.Tool.SHAPES || shapeChosen()) {
            form = new SettingsForm(app, app.prefs.largeSettingsText(), new SettingsForm.Editor() {
                @Override public ToolSettings current() { return library().current(); }
                @Override public void edit(ToolSettings changed) {
                    if (isBrushSlot) {
                        app.editActiveBrush(changed);
                        BrushCatalog.BrushEntry e = app.brushEntryForSlot(slotIndex);
                        if (previewView != null) previewView.setImageBitmap(BrushPreview.render(e));
                        if (resetButton != null) {
                            resetButton.setEnabled(e.isModified());
                            resetButton.setAlpha(e.isModified() ? 1f : 0.4f);
                        }
                    } else {
                        library().edit(changed);
                        app.saveToolState();
                        app.toolbar.refreshToolSelection();
                        if (tool == ToolSettings.Tool.FILL && resetButton != null) {
                            boolean mod = !changed.equals(ToolSettings.defaults(ToolSettings.Tool.FILL));
                            resetButton.setEnabled(mod);
                            resetButton.setAlpha(mod ? 1f : 0.4f);
                        }
                    }
                }
            });
            form.resized = this::position;
            ToolControls.add(form, current, SettingsForm.textSize(app.prefs.largeSettingsText()),
                    activeEntry != null && activeEntry.monoline,
                    activeEntry != null ? activeEntry.dryMode : BrushCatalog.DryMode.BRISTLE,
                    activeEntry != null && activeEntry.tiltPencil,
                    activeEntry != null && activeEntry.technicalPencil,
                    activeEntry == null || activeEntry.supportsOilPaint(),
                    activeEntry != null && activeEntry.technicalFineliner);
        }

        boolean controls = form != null && form.content.getChildCount() > 0;
        if (variants != null && (controls || tool == ToolSettings.Tool.SHAPES)) {
            addDivider();
        }
        if (controls) panel.addView(form.content);
        panel.addView(actions("Reset"));
        SettingsForm.style(panel, app.prefs.largeSettingsText());
        onStyled();
        if (popup.isShowing()) position();
    }

    /** Dedicated Shapes panel with Built-in (6x6 grid) & Custom tabs, line styles, outline width, and filled toggle. */
    private void renderShapesPanel(ToolSettings current) {
        boolean chosen = shapeChosen();
        CustomShape activeCustom = app.activeCustomShape;
        String activeName = activeCustom != null ? activeCustom.name : current.shape.label;

        // Header: "Shapes · <Name>" + close button
        LinearLayout header = new LinearLayout(app);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(app.dp(2), app.dp(4), app.dp(2), app.dp(4));
        TextView title = new TextView(app);
        title.setText("Shapes \u00B7 " + activeName);
        title.setTextColor(Color.BLACK);
        header.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        header.addView(closeButton("Close shapes"), new LinearLayout.LayoutParams(app.dp(44), app.dp(44)));
        panel.addView(header);

        // Built-in | Custom tab strip
        LinearLayout tabs = new LinearLayout(app);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabs.setPadding(app.dp(2), 0, app.dp(2), app.dp(6));
        int customCount = app.customShapes != null ? app.customShapes.count() : 0;
        Button tabBuiltin = shapeTabButton("Built-in", !customShapesTab, () -> {
            if (customShapesTab) { customShapesTab = false; render(); }
        });
        Button tabCustom = shapeTabButton("Custom" + (customCount > 0 ? " (" + customCount + ")" : ""),
                customShapesTab, () -> {
            if (!customShapesTab) { customShapesTab = true; render(); }
        });
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, app.dp(38), 1f);
        tlp.setMargins(app.dp(2), 0, app.dp(2), 0);
        tabs.addView(tabBuiltin, tlp);
        tabs.addView(tabCustom, tlp);
        panel.addView(tabs);

        if (customShapesTab) {
            renderCustomShapesTab(activeCustom);
        } else {
            // 6-column x 6-row icon grid of all 36 built-in shapes
            ToolSettings.Shape[] shapes = ToolSettings.Shape.DISPLAY_ORDER;
            final int cols = 6;
            int rows = (shapes.length + cols - 1) / cols;
            for (int r = 0; r < rows; r++) {
                LinearLayout row = new LinearLayout(app);
                row.setOrientation(LinearLayout.HORIZONTAL);
                for (int c = 0; c < cols; c++) {
                    int idx = r * cols + c;
                    if (idx < shapes.length) {
                        final ToolSettings.Shape shape = shapes[idx];
                        boolean active = chosen && activeCustom == null && current.shape == shape;
                        ImageView tile = new ImageView(app);
                        tile.setContentDescription(shape.label + " shape");
                        tile.setScaleType(ImageView.ScaleType.FIT_CENTER);
                        int pad = app.dp(5);
                        tile.setPadding(pad, pad, pad, pad);
                        tile.setBackground(Ui.outline(
                                active ? Color.BLACK : Color.WHITE,
                                app.dp(active ? 2 : 1),
                                active ? Color.BLACK : 0xffcccccc,
                                app.dp(6)));
                        tile.setImageDrawable(ShapeRenderer.shapeIconDrawable(
                                shape, active ? Color.WHITE : Color.BLACK));
                        tile.setSelected(active);
                        Tooltips.set(tile, "variant.shape." + shape.name().toLowerCase(java.util.Locale.ROOT));
                        tile.setOnClickListener(v -> {
                            app.activeCustomShape = null;
                            library().edit(library().current().shape(shape));
                            app.prefs.setShapeChosen();
                            variantChosen();
                        });
                        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, app.dp(44), 1f);
                        lp.setMargins(app.dp(2), app.dp(2), app.dp(2), app.dp(2));
                        row.addView(tile, lp);
                    } else {
                        View spacer = new View(app);
                        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, app.dp(44), 1f);
                        lp.setMargins(app.dp(2), app.dp(2), app.dp(2), app.dp(2));
                        row.addView(spacer, lp);
                    }
                }
                panel.addView(row);
            }
        }

        boolean isStamp = activeCustom != null && activeCustom.kind == CustomShape.Kind.STAMP;
        boolean isCustomVector = activeCustom != null && activeCustom.kind == CustomShape.Kind.VECTOR;
        boolean isEndpointLine = activeCustom == null && current.shape.endpointLine;
        boolean showStrokeControls = !isStamp && (!isCustomVector || app.customShapeOutlineOnly);

        if (isCustomVector) {
            android.widget.CheckBox outlineOnlyBox = new android.widget.CheckBox(app);
            outlineOnlyBox.setText("Outline only");
            outlineOnlyBox.setContentDescription("Outline only");
            outlineOnlyBox.setChecked(app.customShapeOutlineOnly);
            outlineOnlyBox.setOnCheckedChangeListener((btn, checked) -> {
                app.customShapeOutlineOnly = checked;
                app.toolbar.refreshToolSelection();
                render();
            });
            panel.addView(outlineOnlyBox);
        }

        if (showStrokeControls) {
            // 7 line styles row
            TextView styleHint = SettingsForm.hintText(app, "Line style: " + current.lineStyle.label);
            styleHint.setPadding(app.dp(2), app.dp(8), app.dp(2), app.dp(2));
            panel.addView(styleHint);

            LinearLayout styleRow = new LinearLayout(app);
            styleRow.setOrientation(LinearLayout.HORIZONTAL);
            for (ToolSettings.LineStyle ls : ToolSettings.LineStyle.values()) {
                final ToolSettings.LineStyle chosenStyle = ls;
                boolean active = current.lineStyle == ls;
                ImageView tile = new ImageView(app);
                tile.setContentDescription(ls.label);
                tile.setScaleType(ImageView.ScaleType.FIT_CENTER);
                tile.setPadding(app.dp(3), app.dp(6), app.dp(3), app.dp(6));
                tile.setBackground(Ui.outline(
                        active ? Color.BLACK : Color.WHITE,
                        app.dp(active ? 2 : 1),
                        active ? Color.BLACK : 0xffcccccc,
                        app.dp(5)));
                tile.setImageDrawable(ShapeRenderer.lineStyleIconDrawable(
                        ls, active ? Color.WHITE : Color.BLACK));
                tile.setSelected(active);
                tile.setOnClickListener(v -> {
                    library().edit(library().current().lineStyle(chosenStyle));
                    app.prefs.setShapeChosen();
                    variantChosen();
                });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, app.dp(36), 1f);
                lp.setMargins(app.dp(2), app.dp(2), app.dp(2), app.dp(2));
                styleRow.addView(tile, lp);
            }
            panel.addView(styleRow);

            // Outline width row: - / SeekBar (1..128 px) / +
            String widthPrefix = isEndpointLine ? "Line width: " : "Outline width: ";
            TextView widthLabel = new TextView(app);
            widthLabel.setText(widthPrefix + current.outlineWidth + " px");
            widthLabel.setPadding(app.dp(2), app.dp(8), app.dp(2), app.dp(2));
            panel.addView(widthLabel);

            LinearLayout widthRow = new LinearLayout(app);
            widthRow.setGravity(Gravity.CENTER_VERTICAL);

            android.widget.SeekBar widthBar = new android.widget.SeekBar(app);
            widthBar.setContentDescription("Shape outline width");
            widthBar.setMax(127);
            widthBar.setProgress(Math.max(0, Math.min(127, current.outlineWidth - 1)));
            Tooltips.set(widthBar, "tool_setting.outline_width");
            Ui.onProgress(widthBar, progress -> {
                int w = Math.max(1, Math.min(128, progress + 1));
                if (library().current().outlineWidth != w) {
                    library().edit(library().current().outlineWidth(w));
                    app.saveToolState();
                    app.toolbar.refreshToolSelection();
                }
                widthLabel.setText(widthPrefix + w + " px");
            });

            Button minusBtn = shapeStepButton("\u2212", "Decrease outline width", () -> {
                int w = Math.max(1, library().current().outlineWidth - 1);
                library().edit(library().current().outlineWidth(w));
                widthBar.setProgress(w - 1);
                widthLabel.setText(widthPrefix + w + " px");
                app.saveToolState();
                app.toolbar.refreshToolSelection();
            });
            Button plusBtn = shapeStepButton("+", "Increase outline width", () -> {
                int w = Math.min(128, library().current().outlineWidth + 1);
                library().edit(library().current().outlineWidth(w));
                widthBar.setProgress(w - 1);
                widthLabel.setText(widthPrefix + w + " px");
                app.saveToolState();
                app.toolbar.refreshToolSelection();
            });

            widthRow.addView(minusBtn, new LinearLayout.LayoutParams(app.dp(40), app.dp(40)));
            widthRow.addView(widthBar, new LinearLayout.LayoutParams(0, app.dp(44), 1f));
            widthRow.addView(plusBtn, new LinearLayout.LayoutParams(app.dp(40), app.dp(40)));
            panel.addView(widthRow);

            if (activeCustom == null && current.shape.fillable) {
                android.widget.CheckBox filledBox = new android.widget.CheckBox(app);
                filledBox.setText("Filled shape");
                filledBox.setContentDescription("Filled shape");
                filledBox.setChecked(current.filled);
                Tooltips.set(filledBox, "tool_setting.shape_filled");
                filledBox.setOnCheckedChangeListener((btn, checked) -> {
                    library().edit(library().current().filled(checked));
                    app.saveToolState();
                    app.toolbar.refreshToolSelection();
                });
                panel.addView(filledBox);
            }
        }

        if (!isEndpointLine) {
            android.widget.CheckBox lockBox = new android.widget.CheckBox(app);
            lockBox.setText("Lock default proportion");
            lockBox.setContentDescription("Lock default proportion");
            lockBox.setChecked(app.prefs.shapeLockProportion());
            Tooltips.set(lockBox, "tool_setting.shape_lock_proportion");
            lockBox.setOnCheckedChangeListener((btn, checked) -> app.prefs.setShapeLockProportion(checked));
            panel.addView(lockBox);
        }

        boolean centerDrag = activeCustom == null && (current.shape == ToolSettings.Shape.CIRCLE
                || current.shape == ToolSettings.Shape.REGULAR_SPHERE);
        TextView hint = SettingsForm.hintText(app, isStamp
                ? "Picture stamp \u00B7 drag to size \u00B7 move, resize, or rotate \u00B7 tap outside to place"
                : (centerDrag
                ? "Start at the center \u00B7 drag to set radius \u00B7 adjust handles \u00B7 tap outside to finish"
                : "Drag to size \u00B7 adjust handles \u00B7 tap outside to finish"));
        hint.setPadding(app.dp(2), app.dp(4), app.dp(2), app.dp(2));
        panel.addView(hint);
    }

    @Override protected void onStyled() {
        for (TextView tv : invertedTexts) tv.setTextColor(Color.WHITE);
        for (TextView tv : compactLabels) tv.setTextSize(11f);
    }

    private Button shapeTabButton(String label, boolean active, Runnable action) {
        Button btn = new Button(app);
        btn.setText(label);
        btn.setAllCaps(false);
        btn.setTextColor(active ? Color.WHITE : Color.BLACK);
        if (active) invertedTexts.add(btn);
        btn.setPadding(app.dp(6), 0, app.dp(6), 0);
        btn.setBackground(Ui.outline(
                active ? Color.BLACK : Color.WHITE,
                app.dp(active ? 2 : 1),
                active ? Color.BLACK : 0xff888888,
                app.dp(6)));
        btn.setOnClickListener(v -> action.run());
        return btn;
    }

    private void renderCustomShapesTab(CustomShape activeCustom) {
        // Action row: + Lasso | + Import | Export | Select
        LinearLayout actions = new LinearLayout(app);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setPadding(app.dp(2), 0, app.dp(2), app.dp(6));
        Button lassoBtn = shapeTabButton("+ Lasso", false, () -> CustomShapeDialog.startLassoCapture(app));
        lassoBtn.setContentDescription("Lasso artwork on canvas to add custom shape");
        Button importBtn = shapeTabButton("+ Import", false, () -> CustomShapeDialog.showImportChooser(app));
        importBtn.setContentDescription("Import PNG, GIF, SVG, zip pack, or Supernote stickers");
        Button exportBtn = shapeTabButton("Export", false, () -> CustomShapeDialog.showExportDialog(app));
        exportBtn.setContentDescription("Export custom shapes to zip, portable SVG/PNG, or Supernote stickers");
        Button selectBtn = shapeTabButton(customSelectMode ? "Done" : "Select", customSelectMode, () -> {
            customSelectMode = !customSelectMode;
            if (!customSelectMode) selectedCustomIds.clear();
            render();
        });
        selectBtn.setContentDescription("Select multiple custom shapes to delete, move, or export");

        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(0, app.dp(38), 1f);
        alp.setMargins(app.dp(2), 0, app.dp(2), 0);
        actions.addView(lassoBtn, alp);
        actions.addView(importBtn, alp);
        actions.addView(exportBtn, alp);
        actions.addView(selectBtn, alp);
        panel.addView(actions);

        java.util.List<CustomShape> allShapes = app.customShapes != null
                ? app.customShapes.all() : java.util.Collections.emptyList();
        if (allShapes.isEmpty()) {
            customSelectMode = false;
            selectedCustomIds.clear();
            TextView empty = SettingsForm.hintText(app,
                    "No custom shapes yet. Tap + Lasso to capture artwork from the canvas, or + Import to load PNG, GIF, SVG, .zip, or Supernote .snstk stickers.");
            empty.setPadding(app.dp(6), app.dp(18), app.dp(6), app.dp(18));
            panel.addView(empty);
            return;
        }

        // Group tabs strip (named .snstk groups + auto-split General groups)
        java.util.List<String> groups = app.customShapes.groups();
        if (activeCustomGroup == null || !groups.contains(activeCustomGroup)) {
            activeCustomGroup = groups.get(0);
        }
        if (groups.size() > 1 || !CustomShape.DEFAULT_GROUP.equals(groups.get(0))) {
            android.widget.HorizontalScrollView groupScroll = new android.widget.HorizontalScrollView(app);
            groupScroll.setHorizontalScrollBarEnabled(false);
            LinearLayout groupRow = new LinearLayout(app);
            groupRow.setOrientation(LinearLayout.HORIZONTAL);
            groupRow.setPadding(app.dp(2), 0, app.dp(2), app.dp(6));
            for (final String g : groups) {
                boolean active = g.equals(activeCustomGroup);
                int cnt = app.customShapes.countInGroup(g);
                Button gBtn = shapeTabButton(g + " (" + cnt + ")", active, () -> {
                    if (!g.equals(activeCustomGroup)) {
                        activeCustomGroup = g;
                        selectedCustomIds.clear();
                        render();
                    }
                });
                gBtn.setTextSize(12f);
                gBtn.setPadding(app.dp(10), 0, app.dp(10), 0);
                gBtn.setOnLongClickListener(v -> {
                    CustomShapeDialog.showGroupManageDialog(app, g, () -> {
                        selectedCustomIds.clear();
                        render();
                    });
                    return true;
                });
                LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(-2, app.dp(34));
                glp.setMargins(app.dp(2), 0, app.dp(2), 0);
                groupRow.addView(gBtn, glp);
            }
            groupScroll.addView(groupRow);
            panel.addView(groupScroll, new LinearLayout.LayoutParams(-1, -2));
        }

        final java.util.List<CustomShape> groupList = app.customShapes.inGroup(activeCustomGroup);

        // Compact search bar (stays focused while updating only gridHost)
        LinearLayout searchRow = new LinearLayout(app);
        searchRow.setOrientation(LinearLayout.HORIZONTAL);
        searchRow.setGravity(Gravity.CENTER_VERTICAL);
        searchRow.setPadding(app.dp(2), 0, app.dp(2), app.dp(4));

        android.widget.EditText searchInput = new android.widget.EditText(app);
        searchInput.setSingleLine(true);
        searchInput.setTextSize(13f);
        searchInput.setTextColor(Color.BLACK);
        searchInput.setHintTextColor(0xff777777);
        searchInput.setHint("Search " + activeCustomGroup + "\u2026");
        searchInput.setText(customSearchQuery);
        searchInput.setSelection(customSearchQuery.length());
        searchInput.setPadding(app.dp(8), app.dp(4), app.dp(8), app.dp(4));
        searchInput.setBackground(Ui.outline(Color.WHITE, app.dp(1), 0xff888888, app.dp(6)));
        searchRow.addView(searchInput, new LinearLayout.LayoutParams(0, app.dp(36), 1f));

        Button clearSearch = shapeStepButton("\u00d7", "Clear search", () -> {
            if (!searchInput.getText().toString().isEmpty()) searchInput.setText("");
        });
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(app.dp(36), app.dp(36));
        clp.setMargins(app.dp(4), 0, 0, 0);
        searchRow.addView(clearSearch, clp);
        panel.addView(searchRow);

        // Dynamic container for bulk toolbar + filtered shape grid (avoids losing search focus)
        LinearLayout gridHost = new LinearLayout(app);
        gridHost.setOrientation(LinearLayout.VERTICAL);
        panel.addView(gridHost, new LinearLayout.LayoutParams(-1, -2));

        Runnable[] rebuildGrid = {null};
        rebuildGrid[0] = () -> {
            gridHost.removeAllViews();
            String q = customSearchQuery != null ? customSearchQuery.trim().toLowerCase(java.util.Locale.ROOT) : "";
            java.util.List<CustomShape> visible = new java.util.ArrayList<>();
            for (CustomShape cs : groupList) {
                if (q.isEmpty() || cs.name.toLowerCase(java.util.Locale.ROOT).contains(q)) {
                    visible.add(cs);
                }
            }

            if (customSelectMode) {
                LinearLayout bulk = new LinearLayout(app);
                bulk.setOrientation(LinearLayout.HORIZONTAL);
                bulk.setPadding(app.dp(2), 0, app.dp(2), app.dp(6));

                Button selAllBtn = shapeTabButton("Select All", false, () -> {
                    for (CustomShape cs : visible) selectedCustomIds.add(cs.id);
                    rebuildGrid[0].run();
                });
                Button clearSelBtn = shapeTabButton("Clear", false, () -> {
                    selectedCustomIds.clear();
                    rebuildGrid[0].run();
                });
                int selCount = selectedCustomIds.size();
                Button moveBtn = shapeTabButton("Move", false, () -> {
                    if (selectedCustomIds.isEmpty()) { app.message("Select shapes first"); return; }
                    CustomShapeDialog.showMoveToGroupDialog(app, new java.util.LinkedHashSet<>(selectedCustomIds), () -> {
                        selectedCustomIds.clear();
                        render();
                    });
                });
                Button expSelBtn = shapeTabButton("Export", false, () -> {
                    if (selectedCustomIds.isEmpty()) { app.message("Select shapes first"); return; }
                    CustomShapeDialog.showExportDialog(app, new java.util.LinkedHashSet<>(selectedCustomIds));
                });
                Button delBtn = shapeTabButton(selCount > 0 ? "Delete (" + selCount + ")" : "Delete", selCount > 0, () -> {
                    if (selectedCustomIds.isEmpty()) { app.message("Select shapes to delete"); return; }
                    final int n = selectedCustomIds.size();
                    app.showDialog(new android.app.AlertDialog.Builder(app)
                            .setTitle("Delete " + n + (n == 1 ? " custom shape?" : " custom shapes?"))
                            .setMessage("This cannot be undone.")
                            .setPositiveButton("Delete", (d, w) -> {
                                if (app.activeCustomShape != null && selectedCustomIds.contains(app.activeCustomShape.id)) {
                                    app.activeCustomShape = null;
                                }
                                app.customShapes.deleteAll(selectedCustomIds);
                                selectedCustomIds.clear();
                                app.toolbar.refreshToolSelection();
                                app.message("Deleted " + n + (n == 1 ? " shape" : " shapes"));
                                render();
                            })
                            .setNegativeButton("Cancel", null));
                });

                LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0, app.dp(34), 1f);
                blp.setMargins(app.dp(2), 0, app.dp(2), 0);
                for (Button b : new Button[]{selAllBtn, clearSelBtn, moveBtn, expSelBtn, delBtn}) {
                    b.setTextSize(11f);
                    b.setPadding(app.dp(2), 0, app.dp(2), 0);
                    bulk.addView(b, blp);
                }
                gridHost.addView(bulk);
            }

            if (visible.isEmpty()) {
                TextView none = SettingsForm.hintText(app, "No matching shapes in \"" + activeCustomGroup + "\".");
                none.setPadding(app.dp(6), app.dp(14), app.dp(6), app.dp(14));
                gridHost.addView(none);
                return;
            }

            LinearLayout grid = new LinearLayout(app);
            grid.setOrientation(LinearLayout.VERTICAL);
            final int cols = 5;
            int rows = (visible.size() + cols - 1) / cols;
            for (int r = 0; r < rows; r++) {
                LinearLayout row = new LinearLayout(app);
                row.setOrientation(LinearLayout.HORIZONTAL);
                for (int c = 0; c < cols; c++) {
                    int idx = r * cols + c;
                    if (idx < visible.size()) {
                        final CustomShape cs = visible.get(idx);
                        boolean active = customSelectMode
                                ? selectedCustomIds.contains(cs.id)
                                : (activeCustom != null && activeCustom.id.equals(cs.id));
                        LinearLayout cell = new LinearLayout(app);
                        cell.setOrientation(LinearLayout.VERTICAL);
                        cell.setGravity(Gravity.CENTER_HORIZONTAL);
                        cell.setPadding(app.dp(3), app.dp(4), app.dp(3), app.dp(3));
                        cell.setBackground(Ui.outline(
                                active ? Color.BLACK : Color.WHITE,
                                app.dp(active ? 2 : 1),
                                active ? Color.BLACK : 0xffcccccc,
                                app.dp(6)));

                        ImageView icon = new ImageView(app);
                        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
                        boolean fillIcon = cs.kind == CustomShape.Kind.VECTOR;
                        int tint = (active && cs.kind == CustomShape.Kind.VECTOR) ? Color.WHITE : Color.BLACK;
                        if (active && cs.kind == CustomShape.Kind.STAMP) {
                            icon.setBackgroundColor(Color.WHITE);
                        }
                        icon.setImageDrawable(ShapeRenderer.customShapeIconDrawable(cs, tint, fillIcon));
                        cell.addView(icon, new LinearLayout.LayoutParams(app.dp(44), app.dp(44)));

                        TextView label = new TextView(app);
                        label.setText((customSelectMode && active ? "\u2713 " : "") + cs.name);
                        label.setSingleLine(true);
                        label.setEllipsize(android.text.TextUtils.TruncateAt.END);
                        label.setTextSize(11f);
                        label.setGravity(Gravity.CENTER);
                        label.setTextColor(active ? Color.WHITE : Color.BLACK);
                        compactLabels.add(label);
                        if (active) invertedTexts.add(label);
                        cell.addView(label, new LinearLayout.LayoutParams(-1, -2));

                        cell.setContentDescription(cs.name + " custom shape");
                        cell.setOnClickListener(v -> {
                            if (customSelectMode) {
                                if (!selectedCustomIds.remove(cs.id)) selectedCustomIds.add(cs.id);
                                rebuildGrid[0].run();
                            } else {
                                app.activeCustomShape = cs;
                                app.prefs.setShapeChosen();
                                variantChosen();
                            }
                        });
                        cell.setOnLongClickListener(v -> {
                            CustomShapeDialog.showManageDialog(app, cs, this::render);
                            return true;
                        });

                        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
                        lp.setMargins(app.dp(2), app.dp(2), app.dp(2), app.dp(2));
                        row.addView(cell, lp);
                    } else {
                        View spacer = new View(app);
                        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, app.dp(60), 1f);
                        lp.setMargins(app.dp(2), app.dp(2), app.dp(2), app.dp(2));
                        row.addView(spacer, lp);
                    }
                }
                grid.addView(row);
            }

            if (rows > 4) {
                android.widget.ScrollView scroller = new android.widget.ScrollView(app);
                scroller.addView(grid);
                gridHost.addView(scroller, new LinearLayout.LayoutParams(-1, app.dp(252)));
            } else {
                gridHost.addView(grid);
            }
        };

        searchInput.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(android.text.Editable s) {
                customSearchQuery = s != null ? s.toString() : "";
                rebuildGrid[0].run();
            }
        });
        rebuildGrid[0].run();

        TextView manageHint = SettingsForm.hintText(app,
                customSelectMode
                        ? "Tap shapes to select, or tap Select All to select this tab then uncheck any to keep."
                        : "Long-press a shape or group tab to rename, move, or delete.");
        manageHint.setPadding(app.dp(2), app.dp(4), app.dp(2), 0);
        panel.addView(manageHint);
    }

    private Button shapeStepButton(String symbol, String description, Runnable action) {
        Button b = new Button(app);
        b.setText(symbol);
        b.setAllCaps(false);
        b.setTextColor(Color.BLACK);
        b.setBackground(Ui.outline(Color.WHITE, app.dp(1), 0xff888888, app.dp(6)));
        b.setStateListAnimator(null);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setPadding(0, 0, 0, 0);
        b.setContentDescription(description);
        b.setOnClickListener(v -> action.run());
        return b;
    }

    /** Dedicated Supernote Note-style attribute panel: presets, (−) preview (+), 4 shades, Restore Defaults. */
    private void renderNotePenPanel(BrushCatalog.BrushEntry entry) {
        NotePenProfile profile = entry.noteProfile;
        boolean large = app.prefs.largeSettingsText();
        panel.addView(brushHeader(entry));
        addDivider();

        if (profile.hasWidthControls()) {
            // Row 1: Definable width presets (4 for Needle-point, 3 for Ink / Calligraphy).
            LinearLayout presetRow = new LinearLayout(app);
            presetRow.setOrientation(LinearLayout.HORIZONTAL);
            presetRow.setGravity(Gravity.CENTER);
            presetRow.setPadding(0, app.dp(8), 0, app.dp(6));
            int iconRes = ToolIcons.of(entry);
            for (int i = 0; i < profile.presetCount(); i++) {
                final int presetIdx = i;
                boolean selected = i == profile.activeIndex();
                LinearLayout col = new LinearLayout(app);
                col.setOrientation(LinearLayout.VERTICAL);
                col.setGravity(Gravity.CENTER_HORIZONTAL);
                col.setClickable(true);
                col.setFocusable(true);
                col.setOnClickListener(v -> {
                    profile.selectPreset(presetIdx);
                    entry.settings = profile.toToolSettings().cursor(entry.settings.cursorMode, entry.settings.ignoreSystemCursor);
                    app.syncActiveBrushToLibrary();
                    app.selectShade(profile.activeShade());
                    app.saveToolState();
                    app.toolbar.refreshToolSelection();
                    render();
                });

                FrameLayout circle = new FrameLayout(app);
                circle.setBackground(circleDrawable(Color.WHITE, selected ? Color.BLACK : 0xff888888, selected ? app.dp(2) : app.dp(1)));
                ImageView icon = new ImageView(app);
                icon.setImageResource(iconRes);
                icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
                FrameLayout.LayoutParams iconParams = new FrameLayout.LayoutParams(app.dp(24), app.dp(24), Gravity.CENTER);
                circle.addView(icon, iconParams);
                col.addView(circle, new LinearLayout.LayoutParams(app.dp(48), app.dp(48)));

                TextView mm = new TextView(app);
                mm.setText(NotePenProfile.formatMm(profile.widthTenths(i)));
                mm.setTextColor(Color.BLACK);
                mm.setTypeface(null, selected ? Typeface.BOLD : Typeface.NORMAL);
                mm.setTextSize(large ? 14 : 13);
                mm.setGravity(Gravity.CENTER);
                mm.setPadding(0, app.dp(4), 0, 0);
                col.addView(mm);

                col.setContentDescription(entry.name + " preset " + (i + 1) + ": "
                        + NotePenProfile.formatMm(profile.widthTenths(i)) + " mm");
                presetRow.addView(col, new LinearLayout.LayoutParams(0, -2, 1));
            }
            panel.addView(presetRow);
            addDivider();

            // Row 2: (−) [Live S-curve Stroke Preview] (+) width stepper.
            LinearLayout stepperRow = new LinearLayout(app);
            stepperRow.setOrientation(LinearLayout.HORIZONTAL);
            stepperRow.setGravity(Gravity.CENTER_VERTICAL);
            stepperRow.setPadding(app.dp(4), app.dp(8), app.dp(4), app.dp(8));

            Button minus = circleStepButton("−", "Decrease pen width", profile.canStepWidth(-1), () -> {
                if (profile.stepWidth(-1)) {
                    entry.settings = profile.toToolSettings().cursor(entry.settings.cursorMode, entry.settings.ignoreSystemCursor);
                    app.syncActiveBrushToLibrary();
                    app.saveToolState();
                    app.toolbar.refreshToolSelection();
                    render();
                }
            });
            stepperRow.addView(minus, new LinearLayout.LayoutParams(app.dp(40), app.dp(40)));

            previewView = new ImageView(app);
            previewView.setImageBitmap(BrushPreview.render(entry));
            previewView.setScaleType(ImageView.ScaleType.FIT_CENTER);
            previewView.setContentDescription(entry.name + " stroke sample");
            LinearLayout.LayoutParams prevParams = new LinearLayout.LayoutParams(0, app.dp(48), 1);
            prevParams.setMargins(app.dp(8), 0, app.dp(8), 0);
            stepperRow.addView(previewView, prevParams);

            Button plus = circleStepButton("+", "Increase pen width", profile.canStepWidth(1), () -> {
                if (profile.stepWidth(1)) {
                    entry.settings = profile.toToolSettings().cursor(entry.settings.cursorMode, entry.settings.ignoreSystemCursor);
                    app.syncActiveBrushToLibrary();
                    app.saveToolState();
                    app.toolbar.refreshToolSelection();
                    render();
                }
            });
            stepperRow.addView(plus, new LinearLayout.LayoutParams(app.dp(40), app.dp(40)));
            panel.addView(stepperRow);
            addDivider();
        }

        // Color row: active shade name + 4 circular shade buttons (White, Light grey, Dark grey, Black).
        TextView shadeLabel = new TextView(app);
        shadeLabel.setText(NotePenProfile.shadeName(profile.activeShade()));
        shadeLabel.setTextColor(Color.BLACK);
        shadeLabel.setTypeface(null, Typeface.BOLD);
        shadeLabel.setTextSize(large ? 16 : 14);
        shadeLabel.setPadding(app.dp(6), app.dp(8), app.dp(6), app.dp(6));
        panel.addView(shadeLabel);

        LinearLayout colorRow = new LinearLayout(app);
        colorRow.setOrientation(LinearLayout.HORIZONTAL);
        colorRow.setGravity(Gravity.CENTER);
        colorRow.setPadding(0, app.dp(2), 0, app.dp(8));
        for (int shade : NotePenProfile.SHADES) {
            final int chosenShade = shade;
            boolean selected = chosenShade == profile.activeShade();

            FrameLayout slot = new FrameLayout(app);
            FrameLayout ring = new FrameLayout(app);
            ring.setBackground(circleDrawable(Color.WHITE, selected ? Color.BLACK : 0xff999999,
                    selected ? app.dp(2) : app.dp(1)));
            ring.setClickable(true);
            ring.setFocusable(true);
            ring.setContentDescription(NotePenProfile.shadeName(chosenShade));
            ring.setOnClickListener(v -> {
                profile.setActiveShade(chosenShade);
                app.selectShade(chosenShade);
                app.saveToolState();
                app.toolbar.refreshToolSelection();
                render();
            });

            View dot = new View(app);
            int rgb = DotPattern.exportGray(chosenShade);
            int fill = Color.rgb(rgb, rgb, rgb);
            int dotBorder = chosenShade >= 240 ? 0xff999999 : Color.TRANSPARENT;
            dot.setBackground(circleDrawable(fill, dotBorder, app.dp(1)));
            ring.addView(dot, new FrameLayout.LayoutParams(app.dp(28), app.dp(28), Gravity.CENTER));

            slot.addView(ring, new FrameLayout.LayoutParams(app.dp(44), app.dp(44), Gravity.CENTER));
            colorRow.addView(slot, new LinearLayout.LayoutParams(0, app.dp(48), 1));
        }
        panel.addView(colorRow);
        addDivider();

        TextView cursorLabel = new TextView(app);
        cursorLabel.setText("Brush cursor");
        cursorLabel.setTextColor(Color.BLACK);
        cursorLabel.setTypeface(null, Typeface.BOLD);
        cursorLabel.setTextSize(large ? 15 : 14);
        cursorLabel.setPadding(app.dp(6), app.dp(6), app.dp(6), 0);
        panel.addView(cursorLabel);

        android.widget.RadioGroup cursorGroup = new android.widget.RadioGroup(app);
        cursorGroup.setOrientation(LinearLayout.HORIZONTAL);
        cursorGroup.setBaselineAligned(false);
        cursorGroup.setGravity(Gravity.CENTER_VERTICAL);
        for (ToolSettings.CursorMode mode : ToolSettings.CursorMode.values()) {
            android.widget.RadioButton choice = new android.widget.RadioButton(app);
            choice.setId(View.generateViewId());
            choice.setText(mode.label);
            choice.setTextColor(Color.BLACK);
            choice.setGravity(Gravity.CENTER_VERTICAL);
            choice.setMinHeight(app.dp(48));
            choice.setPadding(choice.getPaddingLeft(), app.dp(4), app.dp(4), app.dp(4));
            choice.setTag(mode);
            choice.setContentDescription("Brush cursor: " + mode.label);
            Tooltips.set(choice, "tool_setting.brush_cursor");
            cursorGroup.addView(choice, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
            choice.setChecked(mode == entry.settings.cursorMode);
        }
        cursorGroup.setOnCheckedChangeListener((g, id) -> {
            View choice = g.findViewById(id);
            if (choice != null && choice.getTag() instanceof ToolSettings.CursorMode) {
                entry.settings = entry.settings.cursorMode((ToolSettings.CursorMode) choice.getTag());
                app.syncActiveBrushToLibrary();
                app.saveToolState();
                updateResetButton(entry);
            }
        });
        panel.addView(cursorGroup);

        android.widget.CheckBox ignoreDefault = new android.widget.CheckBox(app);
        ignoreDefault.setText("Ignore System Default");
        ignoreDefault.setContentDescription("Ignore System Default");
        ignoreDefault.setChecked(entry.settings.ignoreSystemCursor);
        Tooltips.set(ignoreDefault, "tool_setting.ignore_system_cursor");
        ignoreDefault.setOnCheckedChangeListener((button, checked) -> {
            entry.settings = entry.settings.ignoreSystemCursor(checked);
            app.syncActiveBrushToLibrary();
            app.saveToolState();
            updateResetButton(entry);
        });
        panel.addView(ignoreDefault);
        addDivider();

        panel.addView(actions("Restore Defaults"));
    }

    private void updateResetButton(BrushCatalog.BrushEntry entry) {
        if (resetButton == null) return;
        boolean modified = entry.isModified();
        resetButton.setEnabled(modified);
        resetButton.setAlpha(modified ? 1f : 0.4f);
    }

    private Button circleStepButton(String symbol, String description, boolean enabled, Runnable action) {
        Button b = new Button(app);
        b.setText(symbol);
        b.setTextSize(18);
        b.setTypeface(null, Typeface.BOLD);
        b.setTextColor(Color.BLACK);
        b.setBackground(circleDrawable(Color.WHITE, Color.BLACK, app.dp(1)));
        b.setStateListAnimator(null);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setPadding(0, 0, 0, 0);
        b.setContentDescription(description);
        Ui.setDimmed(b, enabled, 0.25f);
        b.setOnClickListener(v -> action.run());
        return b;
    }

    private GradientDrawable circleDrawable(int fillColor, int strokeColor, int strokePx) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(fillColor);
        if (strokePx > 0 && strokeColor != Color.TRANSPARENT) d.setStroke(strokePx, strokeColor);
        return d;
    }

    private void addDivider() {
        View divider = new View(app);
        divider.setBackgroundColor(0xffcccccc);
        LinearLayout.LayoutParams line = new LinearLayout.LayoutParams(-1, app.dp(1));
        line.setMargins(app.dp(2), app.dp(4), app.dp(2), app.dp(2));
        panel.addView(divider, line);
    }

    private LinearLayout brushHeader(BrushCatalog.BrushEntry entry) {
        LinearLayout header = new LinearLayout(app);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(app.dp(2), app.dp(4), app.dp(2), app.dp(2));

        TextView title = new TextView(app);
        title.setText(entry.name);
        title.setTextColor(Color.BLACK);
        title.setTypeface(null, Typeface.BOLD);
        title.setTextSize(app.prefs.largeSettingsText() ? 18 : 16);
        header.addView(title, new LinearLayout.LayoutParams(0, -2, 1));

        Button fav = new Button(app);
        fav.setText(entry.favorite ? "★" : "☆");
        fav.setTextSize(18);
        fav.setTextColor(Color.BLACK);
        fav.setBackgroundColor(Color.WHITE);
        fav.setStateListAnimator(null);
        fav.setMinWidth(0);
        fav.setMinimumWidth(0);
        fav.setPadding(0, 0, 0, 0);
        fav.setContentDescription((entry.favorite ? "Unfavorite " : "Favorite ") + entry.name);
        Tooltips.set(fav, "tool_setting.brush_favorite");
        fav.setOnClickListener(v -> {
            app.brushCatalog.setFavorite(entry.id, !entry.favorite);
            app.saveToolState();
            fav.setText(entry.favorite ? "★" : "☆");
            fav.setContentDescription((entry.favorite ? "Unfavorite " : "Favorite ") + entry.name);
        });
        header.addView(fav, new LinearLayout.LayoutParams(app.dp(40), app.dp(40)));
        return header;
    }

    private LinearLayout actions(String resetLabel) {
        LinearLayout actions = new LinearLayout(app);
        actions.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);

        if (isBrushSlot) {
            BrushCatalog.BrushEntry entry = app.brushEntryForSlot(slotIndex);

            Button copy = new Button(app);
            copy.setText("Copy");
            copy.setAllCaps(false);
            copy.setTextColor(Color.BLACK);
            copy.setBackgroundColor(Color.WHITE);
            copy.setStateListAnimator(null);
            Tooltips.set(copy, "tool_setting.copy_brush");
            copy.setOnClickListener(v -> promptCopyBrush(entry));
            actions.addView(copy, new LinearLayout.LayoutParams(0, app.dp(48), 1));

            resetButton = new Button(app);
            resetButton.setText(resetLabel);
            resetButton.setAllCaps(false);
            resetButton.setTextColor(Color.BLACK);
            resetButton.setBackgroundColor(Color.WHITE);
            resetButton.setStateListAnimator(null);
            resetButton.setEnabled(entry.isModified());
            resetButton.setAlpha(entry.isModified() ? 1f : 0.4f);
            Tooltips.set(resetButton, "tool_setting.reset_brush");
            resetButton.setOnClickListener(v -> {
                app.brushCatalog.reset(entry.id);
                app.syncActiveBrushToLibrary();
                app.applyNotePenShade(entry);
                app.saveToolState();
                app.toolbar.refreshToolSelection();
                render();
            });
            actions.addView(resetButton, new LinearLayout.LayoutParams(0, app.dp(48), 1));
        } else if (tool == ToolSettings.Tool.FILL) {
            boolean modified = !library().current().equals(ToolSettings.defaults(ToolSettings.Tool.FILL));
            resetButton = new Button(app);
            resetButton.setText(resetLabel);
            resetButton.setAllCaps(false);
            resetButton.setTextColor(Color.BLACK);
            resetButton.setBackgroundColor(Color.WHITE);
            resetButton.setStateListAnimator(null);
            resetButton.setEnabled(modified);
            resetButton.setAlpha(modified ? 1f : 0.4f);
            Tooltips.set(resetButton, "tool_setting.reset_fill");
            resetButton.setOnClickListener(v -> {
                library().edit(ToolSettings.defaults(ToolSettings.Tool.FILL));
                app.saveToolState();
                app.toolbar.refreshToolSelection();
                render();
            });
            actions.addView(resetButton, new LinearLayout.LayoutParams(0, app.dp(48), 1));
        }

        String close = tool == ToolSettings.Tool.SHAPES ? "Close shapes"
                : isBrushSlot ? "Close brush" : "Close tool settings";
        actions.addView(closeButton(close), new LinearLayout.LayoutParams(app.dp(48), app.dp(48)));
        return actions;
    }

    private void promptCopyBrush(BrushCatalog.BrushEntry source) {
        EditText input = new EditText(app);
        input.setSingleLine(true);
        input.setText(source.name + " Copy");
        input.setSelection(input.getText().length());
        AlertDialog dialog = new AlertDialog.Builder(app)
                .setTitle("Copy brush as")
                .setView(input)
                .setPositiveButton("Save", (d, w) -> {
                    try {
                        BrushCatalog.BrushEntry created = app.brushCatalog.copy(source.id, input.getText().toString());
                        app.brushSlots.setActiveBrush(slotIndex, created.id);
                        app.syncActiveBrushToLibrary();
                        app.saveToolState();
                        app.toolbar.refreshToolSelection();
                        render();
                    } catch (IllegalArgumentException | IllegalStateException error) {
                        app.message(error.getMessage());
                    }
                })
                .setNegativeButton("Cancel", null)
                .create();
        dialog.show();
        app.orientDialog(dialog, 400);
    }

    private void variantChosen() {
        app.saveToolState();
        app.toolbar.refreshToolSelection();
        render();
    }
}
