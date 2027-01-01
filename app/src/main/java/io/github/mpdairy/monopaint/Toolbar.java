package io.github.mpdairy.monopaint;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.view.Gravity;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The side toolbar: configurable brush slots, utility tools (Fill, Shapes, Eraser,
 * Blending stump, Lasso), Layers, Zoom, and the sidebar palette in the user's saved order.
 * Tapping an inactive brush slot selects it; tapping an active slot opens Brush Attributes;
 * tapping a slot's edge chevron opens its quick-access sub-brush popover.
 */
final class Toolbar {
    /** Utility tools offered in the toolbar (brush tools are managed by {@link BrushSlots}). */
    static final ToolSettings.Tool[] TOOLS = {
            ToolSettings.Tool.FILL, ToolSettings.Tool.SHAPES,
            ToolSettings.Tool.ERASER, ToolSettings.Tool.SOFTEN, ToolSettings.Tool.LASSO};
    /** Toolbar entries that are not individual utility tools. */
    static final String BRUSHES = "BRUSHES", TEXT = "TEXT", LAYERS = "LAYERS", GRID = "GRID", ZOOM = "ZOOM", PALETTE = "PALETTE";

    private final PaintActivity app;
    final ToolRail toolRail;
    /** Portrait container holding the scrollable tool rail and pinned page number at the bottom. */
    final LinearLayout sidePanel;
    /** Portrait column and landscape row that scroll the rail. */
    final ScrollView toolScroll;
    final HorizontalScrollView landscapeTools;
    final TextView sidePageLabel;
    /** Selectable buttons by key: {@code slot:<index>} for brush slots, {@code tool:<TOOL>} for utility tools. */
    final Map<String, ToolButton> selectionButtons = new LinkedHashMap<>();
    ToolButton textButton, layersButton, gridButton, zoomButton, lassoButton;
    LinearLayout sidebarPalette;
    final ArrayList<PaletteSwatch> sidebarSwatches = new ArrayList<>();
    /** Progress text for long operations such as fills. */
    TextView operationStatus;

    Toolbar(PaintActivity app) {
        this.app = app;
        toolRail = new ToolRail(app); toolRail.setOrientation(LinearLayout.VERTICAL);
        toolScroll = new ScrollView(app); toolScroll.addView(toolRail);
        sidePageLabel = new TextView(app);
        sidePageLabel.setText("Pg 1");
        sidePageLabel.setTextColor(Color.BLACK);
        sidePageLabel.setTextSize(14);
        sidePageLabel.setTypeface(null, android.graphics.Typeface.BOLD);
        sidePageLabel.setGravity(Gravity.CENTER);
        sidePageLabel.setPadding(app.dp(2), app.dp(6), app.dp(2), app.dp(8));
        sidePageLabel.setContentDescription("Page 1. Tap to browse all pages.");
        sidePageLabel.setClickable(true);
        sidePageLabel.setFocusable(true);
        sidePageLabel.setOnClickListener(v -> app.showPageOverview());
        Tooltips.set(sidePageLabel, "header.page_number");
        sidePanel = new LinearLayout(app);
        sidePanel.setOrientation(LinearLayout.VERTICAL);
        sidePanel.setBackgroundColor(Color.WHITE);
        sidePanel.addView(toolScroll, new LinearLayout.LayoutParams(-1, 0, 1));
        sidePanel.addView(sidePageLabel, new LinearLayout.LayoutParams(-1, -2));
        landscapeTools = new HorizontalScrollView(app);
    }
    void updatePageLabel(int pageNumber) {
        sidePageLabel.setText("Pg " + pageNumber);
        sidePageLabel.setContentDescription("Page " + pageNumber + ". Tap to browse all pages.");
    }
    private int dp(float value) { return app.dp(value); }
    private boolean landscape() { return app.landscape; }
    private ToolLibrary library() { return app.library; }

    /** Moves the rail into the portrait column or the landscape row. Call {@link #rebuildTools} afterwards. */
    void orient(boolean landscape) {
        Ui.detach(toolRail);
        toolRail.setOrientation(landscape ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        if (landscape) landscapeTools.addView(toolRail, new android.widget.FrameLayout.LayoutParams(-2, -1));
        else toolScroll.addView(toolRail, new android.widget.FrameLayout.LayoutParams(-1, -2));
    }

    String selectedKey() {
        int activeSlot = app.brushSlots.activeSlot();
        if (activeSlot >= 0) return "slot:" + activeSlot;
        return "tool:" + library().current().tool;
    }
    /** Selects the brush slot last in use again. */
    void returnToBrush() {
        app.selectBrushSlot(app.brushSlots.lastActiveSlot());
    }
    boolean shapeChosen() {
        return app.prefs.shapeChosen(!library().builtin(ToolSettings.Tool.SHAPES).equals(ToolSettings.defaults(ToolSettings.Tool.SHAPES)));
    }
    private boolean isUtilityTool(String key) {
        return !key.equals(BRUSHES) && !key.equals(TEXT) && !key.equals(LAYERS) && !key.equals(GRID) && !key.equals(ZOOM) && !key.equals(PALETTE);
    }

    /** All entries in the saved order, with any new entries placed in their default spot. */
    ArrayList<String> toolbarOrder() {
        ArrayList<String> defaults = new ArrayList<>(), order = new ArrayList<>();
        defaults.add(BRUSHES);
        for (ToolSettings.Tool tool : TOOLS) defaults.add(tool.name());
        defaults.add(TEXT); defaults.add(LAYERS); defaults.add(GRID); defaults.add(ZOOM); defaults.add(PALETTE);
        for (String key : app.prefs.toolbarOrder()) if (defaults.contains(key) && !order.contains(key)) order.add(key);
        for (int i = 0; i < defaults.size(); i++) if (!order.contains(defaults.get(i)))
            order.add(i == 0 ? 0 : order.indexOf(defaults.get(i - 1)) + 1, defaults.get(i));
        return order;
    }
    void move(String key, int direction) {
        ArrayList<String> order = toolbarOrder(); int from = order.indexOf(key), to = from+direction;
        if (from < 0 || to < 0 || to >= order.size()) return;
        java.util.Collections.swap(order, from, to);
        app.prefs.setToolbarOrder(order); rebuildTools();
    }
    /** Tools left out of {@link #TOOLS} are never shown as standalone utility buttons. */
    boolean toolVisible(ToolSettings.Tool tool) {
        return java.util.Arrays.asList(TOOLS).contains(tool) && app.prefs.toolbarItemVisible(tool.name());
    }
    /** Shows or hides an entry. At least brushes or one utility tool stays visible. */
    boolean setVisible(String key, boolean visible) {
        if (!visible && (key.equals(BRUSHES) || isUtilityTool(key))) {
            boolean another = key.equals(BRUSHES) ? false : app.prefs.toolbarItemVisible(BRUSHES);
            for (ToolSettings.Tool candidate : TOOLS) if (!candidate.name().equals(key) && toolVisible(candidate)) another = true;
            if (!another) return false;
        }
        app.prefs.setToolbarItemVisible(key, visible);
        rebuildTools();
        if (key.equals(BRUSHES) || isUtilityTool(key)) app.saveToolState();
        return true;
    }

    /** Recreates every toolbar button from the brush slots, library, and preferences. */
    void rebuildTools() {
        ToolLibrary library = library();
        if (app.brushSlots.activeSlot() >= 0 && !app.prefs.toolbarItemVisible(BRUSHES)) {
            app.brushSlots.clearActiveSlot();
            for (String key : toolbarOrder()) {
                if (!isUtilityTool(key) || !toolVisible(ToolSettings.Tool.valueOf(key))) continue;
                library.select(ToolSettings.Tool.valueOf(key)); break;
            }
        } else if (app.brushSlots.activeSlot() < 0 && !toolVisible(library.current().tool)) {
            if (app.prefs.toolbarItemVisible(BRUSHES)) {
                app.syncActiveBrushToLibrary();
                app.brushSlots.selectSlot(app.brushSlots.lastActiveSlot());
            } else {
                for (String key : toolbarOrder()) {
                    if (!isUtilityTool(key) || !toolVisible(ToolSettings.Tool.valueOf(key))) continue;
                    library.select(ToolSettings.Tool.valueOf(key)); break;
                }
            }
        }
        textButton = null; layersButton = null; gridButton = null; zoomButton = null;
        sidebarPalette = null; sidebarSwatches.clear();
        toolRail.removeAllViews(); selectionButtons.clear();
        for (String key : toolbarOrder()) {
            if (!app.prefs.toolbarItemVisible(key)) continue;
            if (key.equals(BRUSHES)) addBrushSlots();
            else if (key.equals(TEXT)) addText();
            else if (key.equals(PALETTE)) addSidebarPalette();
            else if (key.equals(ZOOM)) addZoom();
            else if (key.equals(LAYERS)) addLayers();
            else if (key.equals(GRID)) addGrid();
            else addTool(ToolSettings.Tool.valueOf(key));
        }
        app.refreshEraseControl();
        operationStatus = new TextView(app); operationStatus.setPadding(dp(8), dp(4), dp(4), dp(4)); toolRail.addView(operationStatus);
    }

    private ToolButton railButton(String title, int icon, Runnable action) {
        ToolButton button = app.iconButton(title, icon, action);
        button.iconHalf = 18;
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(60), dp(60));
        params.gravity = Gravity.CENTER_HORIZONTAL; params.setMargins(dp(2), dp(2), dp(2), dp(2));
        toolRail.addView(button, params);
        return button;
    }

    private void addBrushSlots() {
        int count = app.brushSlots.visibleCount();
        boolean landscape = landscape();
        for (int i = 0; i < count; i++) {
            final int slotIndex = i;
            String key = "slot:" + i;
            BrushCatalog.BrushEntry entry = app.brushEntryForSlot(i);
            ToolButton button = railButton(entry.name, ToolIcons.of(entry), () -> {
                if (!selectedKey().equals(key)) app.selectBrushSlot(slotIndex);
                else app.showToolSettings();
            });
            button.settingsArrow = app.getDrawable(R.drawable.ic_chevron);
            button.arrowBottom = landscape;
            button.arrowAction = () -> app.showBrushSlotPopover(slotIndex, button);
            if (app.tooltips != null) {
                app.tooltips.attachBrushHover(button, () -> app.brushEntryForSlot(slotIndex).name);
            }
            button.selectionOutline = true;
            button.iconOffset = landscape ? 0 : -6;
            selectionButtons.put(key, button);
            button.marked = selectedKey().equals(key);
            markActive(button, button.marked);
            presentSlot(button, slotIndex, entry);
        }
    }

    private void addText() {
        textButton = railButton("Text", R.drawable.ic_text, () -> app.showTextPanel(null));
        Tooltips.set(textButton, "toolbar.text");
        textButton.selectionOutline = true;
        textButton.press.feedback = app.selectionFeedback;
        markActive(textButton, false);
    }

    private void addLayers() {
        layersButton = railButton("Layers", R.drawable.ic_layers, () -> app.showLayers(layersButton));
        Tooltips.set(layersButton, "toolbar.layers");
        layersButton.selectionOutline = true; layersButton.press.feedback = app.selectionFeedback;
        markActive(layersButton, false); refreshLayers();
    }
    private void addGrid() {
        boolean landscape = landscape();
        gridButton = railButton("Guide grid", R.drawable.ic_grid, app::toggleGuideVisible);
        Tooltips.set(gridButton, "toolbar.grid");
        gridButton.iconHalf = 15;
        gridButton.iconOffset = landscape ? 0 : -6;
        gridButton.selectionOutline = true;
        gridButton.settingsArrow = app.getDrawable(R.drawable.ic_chevron);
        gridButton.arrowBottom = landscape;
        gridButton.arrowAction = () -> app.showGrid(gridButton);
        gridButton.cornerAction = app::toggleGuideLock;
        gridButton.press.feedback = app.selectionFeedback;
        gridButton.overlay = (canvas, button) -> drawGridLock(canvas, button, app.isGuideLocked());
        markActive(gridButton, false);
        refreshGrid();
    }
    private void addZoom() {
        zoomButton = railButton("Zoom", R.drawable.ic_zoom, app::toggleNavigationLock);
        Tooltips.set(zoomButton, "toolbar.zoom");
        zoomButton.setOnTouchListener(new ZoomButtonTouch(app, zoomButton));
        zoomButton.iconHalf = 16;
        zoomButton.overlay = (canvas, button) -> drawLock(canvas, button, app.navigationLocked);
        markActive(zoomButton, false); refreshZoom();
    }
    /** A selectable utility tool: tap selects, tapping again opens its settings if it has any. */
    private ToolButton selectable(String key, String name, int icon, boolean settings, Runnable select) {
        ToolButton control = railButton(name, icon, () -> {
            if (key.equals("tool:FILL") && app.pad.hasSelection()) select.run();
            else if (key.equals("tool:SHAPES") && !shapeChosen()) { select.run(); app.showToolSettings(); }
            else if (!selectedKey().equals(key)) select.run();
            else if (settings) app.showToolSettings();
            else if (key.equals("tool:LASSO") && app.pad.hasClipboard()) app.showLassoActions();
        });
        if (settings) control.settingsArrow = app.getDrawable(R.drawable.ic_chevron);
        control.selectionOutline = true;
        control.iconOffset = -4;
        control.setContentDescription(name + (settings ? ". Tap to select; tap again for settings." : ". Tap to select."));
        selectionButtons.put(key, control);
        control.marked = selectedKey().equals(key); markActive(control, control.marked);
        return control;
    }
    private void addTool(ToolSettings.Tool tool) {
        String key = "tool:" + tool;
        ToolSettings remembered = library().builtin(tool);
        boolean settings = !tool.selects;
        ToolButton button = selectable(key, remembered.label(), ToolIcons.of(remembered), settings, () -> {
            app.selectUtilityTool(tool);
        });
        Tooltips.set(button, toolTooltipKey(tool));
        if (tool == ToolSettings.Tool.LASSO) {
            lassoButton = button;
            button.arrowBottom = landscape();
            button.overlay = (canvas, btn) -> {
                if (app.pad != null && app.pad.hasClipboard()) drawClipboardBadge(canvas, btn);
            };
        }
        presentTool(button, remembered);
        if (tool == ToolSettings.Tool.LASSO) refreshLasso();
    }
    private static String toolTooltipKey(ToolSettings.Tool tool) {
        switch (tool) {
            case FILL: return "tool.fill";
            case SHAPES: return "tool.shapes";
            case ERASER: return "tool.eraser";
            case SOFTEN: return "tool.soften";
            case LASSO: return "tool.lasso";
            default: return null;
        }
    }

    /** Updates icons, descriptions, dynamic tooltips, and the selection marker after a change. */
    void refreshToolSelection() {
        app.refreshEraseControl();
        int count = app.brushSlots.visibleCount();
        for (int i = 0; i < count; i++) {
            ToolButton button = selectionButtons.get("slot:" + i);
            if (button != null) presentSlot(button, i, app.brushEntryForSlot(i));
        }
        for (ToolSettings.Tool tool : TOOLS) {
            ToolButton button = selectionButtons.get("tool:" + tool);
            if (button != null) presentTool(button, library().builtin(tool));
        }
        if (app.brushSizeSliders != null) app.brushSizeSliders.syncFromTool();
        String selected = selectedKey();
        for (Map.Entry<String, ToolButton> entry : selectionButtons.entrySet())
            entry.getValue().mark(entry.getKey().equals(selected));
    }

    private void presentSlot(ToolButton button, int slotIndex, BrushCatalog.BrushEntry entry) {
        button.iconOnly(ToolIcons.of(entry));
        String caption = entry.noteProfile != null ? entry.noteProfile.widthCaption()
                : entry.technicalPencil ? BrushCatalog.technicalWidthCaption(entry.settings.maximum)
                : entry.technicalFineliner ? BrushCatalog.finelinerCode(entry.settings.maximum) : null;
        if (!java.util.Objects.equals(button.caption, caption)) {
            button.caption = caption;
            button.invalidate();
        }
        String details = entry.summary();
        String baseTip = app.tooltips == null ? null : app.tooltips.catalog.text("toolbar.brush_slot");
        String header = "Slot " + (slotIndex + 1) + ": " + entry.name + " (" + details + ")";
        Tooltips.setDynamic(button, baseTip == null ? header : header + "\n" + baseTip);
        button.setContentDescription("Brush slot " + (slotIndex + 1) + ", " + entry.name + ", " + details
                + ". Tap to select; tap again for brush attributes; tap arrow for quick list and all brushes.");
    }

    private void presentTool(ToolButton button, ToolSettings settings) {
        boolean unchosenShapes = settings.tool == ToolSettings.Tool.SHAPES && !shapeChosen();
        if (settings.tool == ToolSettings.Tool.SHAPES && !unchosenShapes) {
            if (app.activeCustomShape != null) {
                boolean filled = app.activeCustomShape.kind == CustomShape.Kind.VECTOR && !app.customShapeOutlineOnly;
                String key = "custom:" + app.activeCustomShape.id + ":" + filled;
                button.iconDrawable(ShapeRenderer.customShapeIconDrawable(app.activeCustomShape, Color.BLACK, filled), key);
            } else {
                boolean filled = settings.shape.fillable && settings.filled;
                String key = settings.shape.name() + ":" + filled;
                button.iconDrawable(ShapeRenderer.shapeIconDrawable(settings.shape, Color.BLACK, filled), key);
            }
        } else {
            button.iconOnly(unchosenShapes ? R.drawable.ic_shapes : ToolIcons.of(settings));
        }
        button.setContentDescription(unchosenShapes ? "Shapes. Tap to choose a shape."
                : settings.tool == ToolSettings.Tool.LASSO
                        ? lassoDescription(app.pad != null && app.pad.hasClipboard())
                        : settings.description() + ". Tap to select; tap again for settings.");
    }

    /** Updates the Lasso button's clipboard indicator badge and one-tap paste chevron. */
    void refreshLasso() {
        if (lassoButton == null) return;
        boolean hasClip = app.pad != null && app.pad.hasClipboard();
        boolean landscape = landscape();
        Runnable change = () -> {
            lassoButton.arrowBottom = landscape;
            lassoButton.settingsArrow = hasClip ? app.getDrawable(R.drawable.ic_chevron) : null;
            lassoButton.arrowAction = hasClip ? app::showLassoActions : null;
            lassoButton.iconOffset = hasClip ? (landscape ? 0 : -6) : -4;
            lassoButton.setContentDescription(lassoDescription(hasClip));
        };
        if (lassoButton.getWidth() > 0 && app.selectionFeedback != null) {
            app.selectionFeedback.update(lassoButton, change);
        } else {
            change.run();
            lassoButton.invalidate();
        }
    }

    private static String lassoDescription(boolean hasClipboard) {
        return hasClipboard
                ? "Lasso, selection copied to clipboard. Tap to select; tap arrow or tap again to paste or clear."
                : "Lasso. Tap to select.";
    }

    /** Static background for a toolbar control; the outline shows selection only without fast feedback. */
    void markActive(ToolButton button, boolean selected) {
        boolean outline = selected && !app.selectionFeedback.enabled && !button.selectionOutline;
        button.setBackground(Ui.outline(outline ? dp(2) : 1, outline ? Color.BLACK : 0xffaaaaaa, dp(4)));
        button.setSelected(selected);
    }

    void refreshLayers() {
        if (layersButton == null) return;
        ToneDocument doc = app.pad == null ? null : app.pad.document;
        int count = doc == null ? 1 : doc.layerCount();
        String caption = count > 1 ? (doc.activeLayer() + 1) + " of " + count : null;
        if (java.util.Objects.equals(layersButton.caption, caption)) return;
        layersButton.caption = caption;
        layersButton.setContentDescription(caption == null ? "Layers" : "Layers, " + caption);
        layersButton.invalidate();
    }

    void refreshGrid() {
        refreshGrid(null);
    }

    /**
     * Updates the Grid button's outline, padlock, and caption. When {@code mutation} is non-null,
     * runs it inside {@link SelectionFeedback#update} so fast e-ink sees the exact before/after diff.
     */
    void refreshGrid(Runnable mutation) {
        if (gridButton == null) {
            if (mutation != null) mutation.run();
            return;
        }
        Runnable change = () -> {
            if (mutation != null) mutation.run();
            ToneDocument doc = app.pad == null ? null : app.pad.document;
            DrawingGuide.Config g = doc == null ? DrawingGuide.Config.NONE : doc.guide();
            boolean visible = g.visible;
            boolean locked = g.locked;
            gridButton.marked = visible;
            gridButton.caption = null;
            String desc = "Guide grid, " + g.type.label
                    + (visible ? ", shown" : ", hidden")
                    + (locked ? ", guided drawing locked on" : ", guided drawing off")
                    + ". Tap to toggle grid; tap lock to toggle guided drawing; tap arrow for grid settings.";
            gridButton.setContentDescription(desc);
        };
        if (gridButton.getWidth() > 0 && app.selectionFeedback != null) {
            app.selectionFeedback.update(gridButton, change);
        } else {
            change.run();
            gridButton.invalidate();
        }
    }

    void refreshZoom() {
        if (zoomButton == null) return;
        int pct = app.pad == null ? 100 : app.pad.viewport.percent();
        int deg = app.pad == null ? 0 : app.pad.viewport.degrees();
        String caption = deg == 0 ? pct + "%" : pct + "% " + deg + "°";
        if (caption.equals(zoomButton.caption)) return;
        Runnable change = () -> { zoomButton.caption = caption; describeNavigation(); };
        if (app.pad != null && app.pad.navigating && zoomButton.getWidth() > 0) app.selectionFeedback.update(zoomButton, change);
        else { change.run(); zoomButton.invalidate(); }
    }
    void describeNavigation() {
        if (zoomButton == null) return;
        int deg = app.pad == null ? 0 : app.pad.viewport.degrees();
        String rot = deg == 0 ? "" : ", rotated " + deg + " degrees";
        zoomButton.setContentDescription("Zoom " + zoomButton.caption + rot + ". Zoom, pan and rotation "
                + (app.navigationLocked ? "locked. Tap to unlock." : "unlocked. Tap to lock.")
                + " Double-tap for 100 percent.");
    }
    /** The padlock in the Zoom button's corner; open when pinch and pan are allowed. */
    private static void drawLock(Canvas canvas, ToolButton button, boolean locked) {
        drawCornerLock(canvas, button, button.getWidth() - dp(button, 16), dp(button, 4), locked);
    }
    /** Small clipboard badge in the Lasso button's top-left corner while a copied selection is ready to paste. */
    private static void drawClipboardBadge(Canvas canvas, ToolButton button) {
        Paint paint = new Paint();
        float left = dp(button, 4), top = dp(button, 4);
        float w = dp(button, 12), h = dp(button, 15);
        paint.setColor(Color.WHITE);
        canvas.drawRect(left - dp(button, 2), top - dp(button, 1), left + w + dp(button, 2), top + h + dp(button, 2), paint);
        // Board outline
        paint.setColor(Color.BLACK);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(button, 1.8f));
        paint.setAntiAlias(true);
        canvas.drawRoundRect(left, top + dp(button, 2.5f), left + w, top + h, dp(button, 1.5f), dp(button, 1.5f), paint);
        // Clip tab at top center
        paint.setStyle(Paint.Style.FILL);
        canvas.drawRoundRect(left + dp(button, 3), top, left + w - dp(button, 3), top + dp(button, 4.5f), dp(button, 1), dp(button, 1), paint);
        // Content lines
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(button, 1.4f));
        canvas.drawLine(left + dp(button, 3), top + dp(button, 8), left + w - dp(button, 3), top + dp(button, 8), paint);
        canvas.drawLine(left + dp(button, 3), top + dp(button, 11.5f), left + w - dp(button, 3), top + dp(button, 11.5f), paint);
    }
    /** The guided-drawing padlock in the Grid button's top-left corner; closed when guided drawing is active. */
    private static void drawGridLock(Canvas canvas, ToolButton button, boolean locked) {
        drawCornerLock(canvas, button, dp(button, 4), dp(button, 4), locked);
    }
    private static void drawCornerLock(Canvas canvas, ToolButton button, float left, float top, boolean locked) {
        Paint paint = new Paint();
        float right = left + dp(button, 12);
        paint.setColor(Color.WHITE);
        canvas.drawRect(left - dp(button, 2), top - dp(button, 1), right + dp(button, 2), top + dp(button, 19), paint);
        paint.setColor(Color.BLACK); paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(button, 2)); paint.setAntiAlias(true);
        canvas.save();
        if (!locked) canvas.rotate(-35, left + dp(button, 2), top + dp(button, 8));
        canvas.drawArc(left + dp(button, 2), top, right - dp(button, 2), top + dp(button, 12), 180, 180, false, paint);
        canvas.drawLine(left + dp(button, 2), top + dp(button, 6), left + dp(button, 2), top + dp(button, 9), paint);
        canvas.drawLine(right - dp(button, 2), top + dp(button, 6), right - dp(button, 2), top + dp(button, 9), paint);
        canvas.restore();
        paint.setStyle(Paint.Style.FILL);
        canvas.drawRoundRect(left, top + dp(button, 8), right, top + dp(button, 17), dp(button, 2), dp(button, 2), paint);
        paint.setColor(Color.WHITE);
        canvas.drawCircle(left + dp(button, 6), top + dp(button, 12), dp(button, 1), paint);
    }
    private static int dp(View view, float value) { return Ui.dp(view.getContext(), value); }

    // Palette strip

    private void addSidebarPalette() {
        boolean landscape = landscape();
        sidebarPalette = new LinearLayout(app);
        sidebarPalette.setOrientation(landscape ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        sidebarPalette.setBackgroundColor(Color.WHITE);
        LinearLayout.LayoutParams block = new LinearLayout.LayoutParams(landscape ? -2 : dp(60), landscape ? dp(60) : -2);
        block.setMargins(dp(2), dp(2), dp(2), dp(2));
        toolRail.addView(sidebarPalette, block);
        ToolButton settings = app.iconButton("Palette settings", R.drawable.ic_palette, app::paletteSettings);
        Tooltips.set(settings, "toolbar.palette");
        settings.settingsArrow = app.getDrawable(R.drawable.ic_chevron);
        markActive(settings, false);
        sidebarPalette.addView(settings, new LinearLayout.LayoutParams(dp(landscape ? 44 : 60), dp(landscape ? 60 : 44)));
        addSidebarSwatches(app.prefs.paletteShades());
    }
    /** The palette icon, which anchors the palette editor. */
    View paletteAnchor() { return sidebarPalette.getChildAt(0); }
    private void addSidebarSwatches(List<Integer> shades) {
        boolean landscape = landscape();
        sidebarSwatches.clear();
        for (int i = 0; i < shades.size(); i += 2) {
            LinearLayout pair = new LinearLayout(app);
            pair.setOrientation(landscape ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
            sidebarPalette.addView(pair, new LinearLayout.LayoutParams(dp(landscape ? 40 : 60), dp(landscape ? 60 : 40)));
            for (int j = i; j < Math.min(i+2, shades.size()); j++) {
                PaletteSwatch swatch = new PaletteSwatch(app, shades.get(j), false);
                Tooltips.set(swatch, "toolbar.palette_swatch");
                sidebarSwatches.add(swatch); describe(swatch, j);
                swatch.setOnTouchListener((v, event) -> { app.paintRub.track(event); return false; });
                swatch.setOnClickListener(v -> {
                    if (app.busy()) return;
                    app.hideGradientHint(); app.selectShade(swatch.tone); app.pad.applyGradient(); app.saveToolState();
                });
                pair.addView(swatch, new LinearLayout.LayoutParams(dp(landscape ? 40 : 30), dp(landscape ? 30 : 40)));
            }
        }
    }
    /** Shows changed palette shades without rebuilding the toolbar when only tones changed. */
    void showPaletteShades(List<Integer> shades) {
        if (sidebarPalette == null) return;
        if (sidebarSwatches.size() != shades.size()) {
            while (sidebarPalette.getChildCount() > 1) sidebarPalette.removeViewAt(1);
            addSidebarSwatches(shades);
            return;
        }
        for (int i = 0; i < shades.size(); i++) {
            PaletteSwatch swatch = sidebarSwatches.get(i);
            swatch.presentTone(shades.get(i), app.selectionFeedback, app.hasWindowFocus());
            describe(swatch, i);
        }
    }
    private static void describe(PaletteSwatch swatch, int index) {
        swatch.setContentDescription("Palette shade " + (index+1) + ": " + Math.round(swatch.tone*100f/255) + "% brightness");
    }
}
