package io.github.mpdairy.monopaint;

import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Settings panel for the active brush slot or utility tool.
 * When a brush slot is active, shows the brush name, favorite toggle, live dithered
 * stroke preview, the existing {@link ToolControls}, and Copy / Reset / Close actions.
 */
final class ToolSettingsPanel extends SidePanel {
    private final boolean isBrushSlot;
    private final int slotIndex;
    private final ToolSettings.Tool tool;
    private ImageView previewView;
    private Button resetButton;

    ToolSettingsPanel(PaintActivity app, View anchor) {
        super(app, anchor, width(app));
        slotIndex = app.brushSlots.activeSlot();
        isBrushSlot = slotIndex >= 0;
        tool = app.library.current().tool;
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
        previewView = null;
        resetButton = null;
        ToolSettings current = library().current();

        BrushCatalog.BrushEntry activeEntry = isBrushSlot ? app.brushEntryForSlot(slotIndex) : null;
        if (activeEntry != null) {
            panel.addView(brushHeader(activeEntry));
            previewView = new ImageView(app);
            previewView.setImageBitmap(BrushPreview.render(current));
            previewView.setScaleType(ImageView.ScaleType.FIT_CENTER);
            previewView.setBackground(Ui.outline(1, 0xffcccccc, app.dp(4)));
            previewView.setContentDescription(activeEntry.name + " stroke sample");
            LinearLayout.LayoutParams prevParams = new LinearLayout.LayoutParams(-1, app.dp(48));
            prevParams.setMargins(0, app.dp(4), 0, app.dp(8));
            panel.addView(previewView, prevParams);
        }

        boolean hideHeadVariants = activeEntry != null && BrushCatalog.CATEGORY_SUPERNOTE_NOTE.equals(activeEntry.category);
        LinearLayout variants = hideHeadVariants ? null : ToolControls.variants(app, current, shapeChosen(),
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
                        if (previewView != null) previewView.setImageBitmap(BrushPreview.render(library().current()));
                        if (resetButton != null) {
                            BrushCatalog.BrushEntry e = app.brushEntryForSlot(slotIndex);
                            resetButton.setEnabled(e.isModified());
                            resetButton.setAlpha(e.isModified() ? 1f : 0.4f);
                        }
                    } else {
                        library().edit(changed);
                        app.saveToolState();
                        app.toolbar.refreshToolSelection();
                    }
                }
            });
            form.resized = this::position;
            ToolControls.add(form, current, SettingsForm.textSize(app.prefs.largeSettingsText()),
                    activeEntry != null && activeEntry.monoline);
        }

        boolean controls = form != null && form.content.getChildCount() > 0;
        if (variants != null && (controls || tool == ToolSettings.Tool.SHAPES)) {
            View divider = new View(app); divider.setBackgroundColor(0xffcccccc);
            LinearLayout.LayoutParams line = new LinearLayout.LayoutParams(-1, app.dp(1));
            line.setMargins(app.dp(2), app.dp(12), app.dp(2), 0); panel.addView(divider, line);
        }
        if (controls) panel.addView(form.content);
        panel.addView(actions());
        SettingsForm.style(panel, app.prefs.largeSettingsText());
        if (popup.isShowing()) position();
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

    private LinearLayout actions() {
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
            resetButton.setText("Reset");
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
