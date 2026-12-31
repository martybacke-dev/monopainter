package io.github.mpdairy.monopaint;

import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.text.InputFilter;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.EditText;
import android.widget.PopupWindow;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import io.github.mpdairy.fasteink.PanelCoordinates;

/**
 * The Layers popup: list with visibility toggles, plus add, reorder, opacity, rename,
 * merge, and delete for the selected layer. Stays open until the user taps "Done".
 * Every edit is one undoable document change.
 */
final class LayersPanel {
    private final PaintActivity app;
    private final ToolButton trigger;
    private final ToneDocument document;
    final PopupWindow popup;
    private boolean reopening;

    LayersPanel(PaintActivity app, ToolButton trigger) {
        this.app = app; this.trigger = trigger; document = app.pad.document;
        LinearLayout rows = new LinearLayout(app); rows.setOrientation(LinearLayout.VERTICAL);
        rows.setPadding(dp(8), dp(8), dp(8), dp(8));
        rows.setBackground(Ui.outline(dp(2), Color.BLACK, 0));
        TextView title = new TextView(app); title.setText("Layers · " + document.layerCount() + " / " + ToneDocument.MAX_LAYERS);
        title.setTextColor(Color.BLACK); title.setTextSize(18); title.setPadding(dp(8), dp(4), 0, dp(4));
        title.setTypeface(null, Typeface.BOLD); rows.addView(title);
        TextView hint = SettingsForm.hintText(app, "Top layers cover the ones below. Tap a name to draw on it.");
        hint.setPadding(dp(8), 0, dp(8), dp(8)); rows.addView(hint);
        LinearLayout actions = new LinearLayout(app); rows.addView(actions);
        Tooltips.set(action(actions, "Add layer", () -> { change(document::addLayer); reopen(); }, document.layerCount() < ToneDocument.MAX_LAYERS), "layers.add");
        Tooltips.set(action(actions, "Done", this::dismiss, true), "layers.done");
        ScrollView list = new ScrollView(app);
        LinearLayout items = new LinearLayout(app); items.setOrientation(LinearLayout.VERTICAL); list.addView(items);
        rows.addView(list, new LinearLayout.LayoutParams(-1, dp(document.layerCount()*56)));
        for (int i = document.layerCount()-1; i >= 0; i--) items.addView(layerRow(i), new LinearLayout.LayoutParams(-1, dp(56)));
        int active = document.activeLayer();
        TextView editing = new TextView(app); editing.setText("Editing: " + document.layerName(active));
        editing.setTextSize(14); editing.setTextColor(Color.BLACK); editing.setPadding(dp(8), dp(8), 0, 0); rows.addView(editing);
        addOpacity(rows, active);
        LinearLayout order = new LinearLayout(app); rows.addView(order);
        Tooltips.set(action(order, "Move up", () -> { change(() -> document.moveLayer(document.activeLayer()+1)); reopen(); }, active+1 < document.layerCount()), "layers.move_up");
        Tooltips.set(action(order, "Move down", () -> { change(() -> document.moveLayer(document.activeLayer()-1)); reopen(); }, active > 0), "layers.move_down");
        LinearLayout manage = new LinearLayout(app); rows.addView(manage);
        Tooltips.set(action(manage, "Rename", this::rename, true), "layers.rename");
        Tooltips.set(action(manage, "Merge…", this::merge, document.layerCount() > 1), "layers.merge");
        Tooltips.set(action(manage, "Delete", this::delete, document.layerCount() > 1), "layers.delete");
        LinearLayout surface = new LinearLayout(app); rows.addView(surface);
        Tooltips.set(action(surface, "Paper: " + document.paperTexture().type.label, () -> {
            reopenAfterSubDialog();
            new PaperTextureDialog(app, this::reopenIfAlive);
        }, true), "layers.paper");
        SettingsForm.style(rows, app.prefs.largeSettingsText());

        ScrollView scroll = new ScrollView(app); scroll.addView(rows);
        popup = Popups.create(scroll, app.appTurn(), false, Color.WHITE);
        popup.setOutsideTouchable(false);
        popup.setTouchInterceptor((panel, event) -> {
            Ui.notePress(event);
            if (event.getActionMasked() == MotionEvent.ACTION_OUTSIDE
                    || event.getX() < 0 || event.getY() < 0
                    || event.getX() >= panel.getWidth() || event.getY() >= panel.getHeight()) {
                return true;
            }
            return Tooltips.onWindowTouch(panel, event, null);
        });
        RectF anchor = Popups.bounds(app.root, trigger);
        int rootWidth = app.root.getWidth(), rootHeight = app.root.getHeight();
        int width = Math.min(dp(app.prefs.largeSettingsText() ? 400 : 360), rootWidth);
        int height = Math.min(Popups.measuredHeight(scroll, width, 0), rootHeight);
        float left = app.toolboxRight && !app.landscape ? anchor.left-width : anchor.right;
        float top = app.landscape ? anchor.bottom : anchor.top;
        RectF bounds = Popups.rect(Popups.clamp(left, 0, rootWidth-width), Popups.clamp(top, 0, rootHeight-height), width, height);
        app.selectionFeedback.update(trigger, trigger.markerArea(), () -> trigger.marked = true);
        RectF panelArea = new RectF(bounds); PanelCoordinates.fromView(app.root).mapRect(panelArea);
        popup.setOnDismissListener(() -> {
            if (app.layersPopup == popup) app.layersPopup = null;
            if (!reopening) {
                // Erase the whole panel with its fast ink, so taps don't vanish before the rest.
                if (!app.layerFeedback.takeFastInk().isEmpty()) app.pad.eraseFastInk(panelArea);
                app.layerFeedback.close();
                app.selectionFeedback.update(trigger, trigger.markerArea(), () -> trigger.marked = false);
            }
        });
        app.layersPopup = popup;
        Popups.show(popup, app.root, bounds);
    }
    private int dp(float value) { return app.dp(value); }
    private void dismiss() { if (app.layersPopup != null) app.layersPopup.dismiss(); }
    private void change(Runnable edit) { app.layerChange(edit); }
    /** Rebuilds the panel after a change to the layer list. */
    private void reopen() { reopening = true; dismiss(); new LayersPanel(app, trigger); }
    private void reopenAfterSubDialog() { reopening = true; dismiss(); }
    private void reopenIfAlive() {
        if (!app.destroyed && app.layersPopup == null && app.pad != null && app.pad.document == document) {
            app.root.post(() -> {
                if (!app.destroyed && app.layersPopup == null) new LayersPanel(app, trigger);
            });
        }
    }

    private LinearLayout layerRow(int index) {
        boolean selected = index == document.activeLayer();
        LinearLayout row = new LinearLayout(app); row.setGravity(Gravity.CENTER_VERTICAL);
        ToolButton name = textButton(document.layerName(index) + (selected ? "  ✓" : ""));
        name.setTextSize(15); name.setSingleLine(true); name.setEllipsize(TextUtils.TruncateAt.END);
        name.setTypeface(null, selected ? Typeface.BOLD : Typeface.NORMAL);
        app.toolbar.markActive(name, selected);
        name.setOnClickListener(v -> { change(() -> document.selectLayer(index)); reopen(); });
        Tooltips.set(name, "layers.select");
        row.addView(name, new LinearLayout.LayoutParams(0, dp(52), 1));
        ToolButton visible = new ToolButton(app, app); visible.press.feedback = app.layerFeedback; visible.iconHalf = 16;
        Tooltips.set(visible, "layers.visibility");
        visible.setBackgroundColor(Color.WHITE); visible.setPadding(dp(10), dp(10), dp(10), dp(10));
        Runnable describe = () -> {
            boolean shown = document.layerVisible(index);
            visible.iconOnly(shown ? R.drawable.ic_layer_visible : R.drawable.ic_layer_hidden);
            visible.setContentDescription((shown ? "Hide " : "Show ") + document.layerName(index));
            name.setContentDescription(document.layerName(index) + (selected ? ", selected" : "") + ", " + (shown ? "visible" : "hidden"));
        };
        describe.run();
        visible.setOnClickListener(view -> {
            change(() -> document.setLayerVisible(index, !document.layerVisible(index)));
            app.layerFeedback.update(visible, describe);
        });
        row.addView(visible, new LinearLayout.LayoutParams(dp(52), dp(52)));
        return row;
    }
    private void addOpacity(LinearLayout rows, int active) {
        TextView label = new TextView(app); label.setText("Opacity\n" + document.layerOpacity(active) + "%");
        SeekBar opacity = new SeekBar(app); opacity.setContentDescription("Layer opacity");
        opacity.setMax(100); opacity.setProgress(document.layerOpacity(active));
        SettingsForm.sliderRow(rows, label, opacity, app.prefs.largeSettingsText());
        Tooltips.set(rows.getChildAt(rows.getChildCount() - 1), "layers.opacity");
        Tooltips.set(opacity, "layers.opacity");
        // One undo step per drag: apply the opacity when the pen lifts.
        opacity.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int value, boolean user) { label.setText("Opacity\n" + value + "%"); }
            @Override public void onStartTrackingTouch(SeekBar bar) { }
            @Override public void onStopTrackingTouch(SeekBar bar) {
                change(() -> document.setLayerOpacity(document.activeLayer(), bar.getProgress()));
            }
        });
    }
    private ToolButton textButton(String label) {
        ToolButton button = new ToolButton(app, app); button.press.feedback = app.layerFeedback;
        button.setText(label); button.setAllCaps(false);
        return button;
    }
    private ToolButton action(LinearLayout row, String label, Runnable action, boolean enabled) {
        ToolButton button = textButton(label);
        button.setTextSize(14); button.setPadding(dp(4), 0, dp(4), 0);
        button.setContentDescription(label); button.setEnabled(enabled);
        button.setOnClickListener(v -> action.run());
        row.addView(button, new LinearLayout.LayoutParams(0, dp(48), 1));
        return button;
    }
    private void rename() {
        reopenAfterSubDialog();
        EditText name = new EditText(app); name.setSingleLine(true);
        name.setFilters(new InputFilter[]{new InputFilter.LengthFilter(40)});
        name.setText(document.layerName(document.activeLayer())); name.selectAll();
        AlertDialog dialog = app.showDialog(new AlertDialog.Builder(app).setTitle("Layer name").setView(name)
                .setPositiveButton("Save", (d, which) -> change(() -> document.renameLayer(name.getText().toString())))
                .setNegativeButton("Cancel", null));
        dialog.setOnDismissListener(d -> reopenIfAlive());
    }
    private void delete() {
        reopenAfterSubDialog();
        AlertDialog dialog = app.showDialog(new AlertDialog.Builder(app).setTitle("Delete " + document.layerName(document.activeLayer()) + "?")
                .setMessage("Other layers stay as they are. You can undo this.")
                .setPositiveButton("Delete", (d, which) -> change(document::removeLayer))
                .setNegativeButton("Cancel", null));
        dialog.setOnDismissListener(d -> reopenIfAlive());
    }
    private void merge() {
        reopenAfterSubDialog();
        int count = document.layerCount();
        int active = document.activeLayer();
        int visibleCount = 0;
        for (int i = 0; i < count; i++) if (document.layerVisible(i)) visibleCount++;

        LinearLayout content = new LinearLayout(app);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(8), dp(16), dp(8));

        final AlertDialog[] holder = new AlertDialog[1];

        // Quick merge actions
        String downLabel = active > 0
                ? "Merge \"" + document.layerName(active) + "\" down into \"" + document.layerName(active - 1) + "\""
                : "Merge down (no layer below)";
        Button mergeDownBtn = dialogButton(downLabel, active > 0, () -> {
            change(document::mergeLayerDown);
            if (holder[0] != null) holder[0].dismiss();
        });
        content.addView(mergeDownBtn, buttonParams());

        Button mergeVisibleBtn = dialogButton(
                "Merge visible (" + visibleCount + " layers)", visibleCount >= 2, () -> {
                    change(document::mergeVisibleLayers);
                    if (holder[0] != null) holder[0].dismiss();
                });
        content.addView(mergeVisibleBtn, buttonParams());

        Button mergeAllBtn = dialogButton(
                "Merge all (" + count + " layers)", count >= 2, () -> {
                    change(document::mergeAllLayers);
                    if (holder[0] != null) holder[0].dismiss();
                });
        content.addView(mergeAllBtn, buttonParams());

        View divider = new View(app);
        divider.setBackgroundColor(0xffcccccc);
        LinearLayout.LayoutParams divParams = new LinearLayout.LayoutParams(-1, dp(1));
        divParams.setMargins(0, dp(8), 0, dp(8));
        content.addView(divider, divParams);

        TextView pickLabel = new TextView(app);
        pickLabel.setText("Or choose layers to merge");
        pickLabel.setTextColor(Color.BLACK);
        pickLabel.setTypeface(null, Typeface.BOLD);
        pickLabel.setTextSize(14);
        pickLabel.setPadding(0, 0, 0, dp(4));
        content.addView(pickLabel);

        boolean[] checked = new boolean[count];
        checked[active] = true;
        if (active > 0) checked[active - 1] = true;
        else if (count > 1) checked[1] = true;

        Button mergeSelectedBtn = new Button(app);
        mergeSelectedBtn.setAllCaps(false);
        mergeSelectedBtn.setTextColor(Color.BLACK);
        mergeSelectedBtn.setStateListAnimator(null);
        Runnable syncSelectedBtn = () -> {
            int sel = 0;
            for (boolean c : checked) if (c) sel++;
            mergeSelectedBtn.setEnabled(sel >= 2);
            mergeSelectedBtn.setAlpha(sel >= 2 ? 1f : 0.4f);
            mergeSelectedBtn.setText("Merge selected (" + sel + ")");
        };

        for (int i = count - 1; i >= 0; i--) {
            final int idx = i;
            CheckBox cb = new CheckBox(app);
            StringBuilder label = new StringBuilder(document.layerName(i));
            if (!document.layerVisible(i)) label.append(" (hidden)");
            int op = document.layerOpacity(i);
            if (op < 100) label.append(" · ").append(op).append("%");
            cb.setText(label.toString());
            cb.setTextColor(Color.BLACK);
            cb.setChecked(checked[i]);
            cb.setOnCheckedChangeListener((btn, isChecked) -> {
                checked[idx] = isChecked;
                syncSelectedBtn.run();
            });
            content.addView(cb, new LinearLayout.LayoutParams(-1, -2));
        }

        mergeSelectedBtn.setBackground(Ui.outline(Color.WHITE, dp(1), Color.BLACK, dp(4)));
        mergeSelectedBtn.setOnClickListener(v -> {
            change(() -> document.mergeLayers(checked));
            if (holder[0] != null) holder[0].dismiss();
        });
        LinearLayout.LayoutParams selParams = buttonParams();
        selParams.topMargin = dp(8);
        content.addView(mergeSelectedBtn, selParams);
        syncSelectedBtn.run();

        TextView hint = SettingsForm.hintText(app,
                "Merged layers keep the bottom-most selected layer's name and position. You can undo this.");
        hint.setPadding(0, dp(8), 0, 0);
        content.addView(hint);

        SettingsForm.style(content, app.prefs.largeSettingsText());
        ScrollView scroll = new ScrollView(app);
        scroll.addView(content);
        AlertDialog dialog = app.showDialog(new AlertDialog.Builder(app)
                .setTitle("Merge layers")
                .setView(scroll)
                .setNegativeButton("Cancel", null));
        holder[0] = dialog;
        dialog.setOnDismissListener(d -> reopenIfAlive());
    }
    private Button dialogButton(String label, boolean enabled, Runnable action) {
        Button b = new Button(app);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextColor(Color.BLACK);
        b.setStateListAnimator(null);
        b.setEnabled(enabled);
        b.setAlpha(enabled ? 1f : 0.4f);
        b.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        b.setPadding(dp(12), dp(6), dp(12), dp(6));
        b.setBackground(Ui.outline(Color.WHITE, dp(1), enabled ? Color.BLACK : 0xffaaaaaa, dp(4)));
        b.setOnClickListener(v -> action.run());
        return b;
    }
    private LinearLayout.LayoutParams buttonParams() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(6);
        return lp;
    }
}
