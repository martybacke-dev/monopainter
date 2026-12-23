package io.github.mpdairy.monopaint;

import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.List;

/**
 * Scrollable dialog for choosing a brush from {@link BrushCatalog}.
 * Favorited brushes always appear pinned at the top, followed by category sections.
 */
final class BrushSelectionDialog {
    private final PaintActivity app;
    private final int slotIndex;
    private final boolean addSubBrush;
    private final LinearLayout list;
    private final AlertDialog dialog;

    static void show(PaintActivity app, int slotIndex, boolean addSubBrush) {
        new BrushSelectionDialog(app, slotIndex, addSubBrush).open();
    }

    private BrushSelectionDialog(PaintActivity app, int slotIndex, boolean addSubBrush) {
        this.app = app;
        this.slotIndex = slotIndex;
        this.addSubBrush = addSubBrush;

        list = new LinearLayout(app);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(app.dp(10), app.dp(6), app.dp(10), app.dp(10));

        ScrollView scroll = new ScrollView(app);
        scroll.addView(list);

        String title = addSubBrush
                ? "Add Brush to Slot " + (slotIndex + 1)
                : "Choose Brush for Slot " + (slotIndex + 1);
        dialog = new AlertDialog.Builder(app)
                .setTitle(title)
                .setView(scroll)
                .setNegativeButton("Close", null)
                .create();
    }

    private void open() {
        render();
        app.pad.suspend();
        dialog.setOnDismissListener(d -> app.pad.post(app.pad::connectDisplay));
        dialog.show();
        app.orientDialog(dialog, app.prefs.largeSettingsText() ? 560 : 500);
    }

    private void render() {
        list.removeAllViews();
        List<BrushCatalog.BrushEntry> favorites = app.brushCatalog.favorites();
        if (!favorites.isEmpty()) {
            addSectionHeader("Favorites");
            for (BrushCatalog.BrushEntry entry : favorites) addBrushRow(entry);
        }
        for (String category : app.brushCatalog.categories()) {
            List<BrushCatalog.BrushEntry> items = app.brushCatalog.inCategory(category);
            if (items.isEmpty()) continue;
            addSectionHeader(category);
            for (BrushCatalog.BrushEntry entry : items) addBrushRow(entry);
        }
    }

    private void addSectionHeader(String title) {
        boolean large = app.prefs.largeSettingsText();
        TextView header = new TextView(app);
        header.setText(title);
        header.setTextColor(Color.BLACK);
        header.setTypeface(null, Typeface.BOLD);
        header.setTextSize(large ? 16 : 14);
        header.setPadding(app.dp(2), app.dp(10), app.dp(2), app.dp(4));
        list.addView(header);

        View divider = new View(app);
        divider.setBackgroundColor(0xffcccccc);
        LinearLayout.LayoutParams line = new LinearLayout.LayoutParams(-1, app.dp(1));
        line.setMargins(0, 0, 0, app.dp(4));
        list.addView(divider, line);
    }

    private void addBrushRow(BrushCatalog.BrushEntry entry) {
        boolean large = app.prefs.largeSettingsText();
        String activeId = app.brushSlots.activeBrushId(slotIndex);
        boolean isCurrent = !addSubBrush && entry.id.equals(activeId);

        LinearLayout row = new LinearLayout(app);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(app.dp(6), app.dp(6), app.dp(6), app.dp(6));
        row.setBackground(Ui.outline(isCurrent ? app.dp(2) : 1, isCurrent ? Color.BLACK : 0xffbbbbbb, app.dp(4)));
        row.setClickable(true);
        row.setFocusable(true);
        row.setOnClickListener(v -> {
            app.assignBrushToSlot(slotIndex, entry.id, addSubBrush);
            dialog.dismiss();
        });

        ImageView preview = new ImageView(app);
        preview.setImageBitmap(BrushPreview.render(entry.settings));
        preview.setScaleType(ImageView.ScaleType.FIT_CENTER);
        preview.setBackground(Ui.outline(1, 0xffdddddd, app.dp(2)));
        preview.setContentDescription(entry.name + " stroke sample");
        row.addView(preview, new LinearLayout.LayoutParams(app.dp(116), app.dp(36)));

        LinearLayout info = new LinearLayout(app);
        info.setOrientation(LinearLayout.VERTICAL);
        info.setPadding(app.dp(10), 0, app.dp(6), 0);

        TextView name = new TextView(app);
        name.setText(entry.name + (entry.isModified() ? " *" : ""));
        name.setTextColor(Color.BLACK);
        name.setTypeface(null, isCurrent ? Typeface.BOLD : Typeface.NORMAL);
        name.setTextSize(large ? 16 : 14);
        info.addView(name);

        TextView summary = new TextView(app);
        summary.setText(entry.summary());
        summary.setTextColor(0xff444444);
        summary.setTextSize(large ? 13 : 11);
        info.addView(summary);
        row.addView(info, new LinearLayout.LayoutParams(0, -2, 1));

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
        Tooltips.set(fav, "brush_dialog.favorite");
        fav.setOnClickListener(v -> {
            app.brushCatalog.setFavorite(entry.id, !entry.favorite);
            app.saveToolState();
            render();
        });
        row.addView(fav, new LinearLayout.LayoutParams(app.dp(40), app.dp(40)));

        if (!entry.builtin) {
            Button delete = new Button(app);
            delete.setBackgroundColor(Color.WHITE);
            delete.setStateListAnimator(null);
            delete.setMinWidth(0);
            delete.setMinimumWidth(0);
            delete.setPadding(0, 0, 0, 0);
            delete.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_trash, 0, 0, 0);
            delete.setContentDescription("Delete " + entry.name);
            Tooltips.set(delete, "brush_dialog.delete");
            delete.setOnClickListener(v -> confirmDelete(entry));
            row.addView(delete, new LinearLayout.LayoutParams(app.dp(40), app.dp(40)));
        }

        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(-1, -2);
        rowParams.setMargins(0, app.dp(2), 0, app.dp(5));
        list.addView(row, rowParams);
    }

    private void confirmDelete(BrushCatalog.BrushEntry entry) {
        AlertDialog confirm = new AlertDialog.Builder(app)
                .setTitle("Delete \"" + entry.name + "\"?")
                .setMessage("Slots using this custom brush will switch back to their default brush.")
                .setPositiveButton("Delete", (d, w) -> {
                    app.deleteCustomBrush(entry.id);
                    render();
                })
                .setNegativeButton("Cancel", null)
                .create();
        confirm.show();
        app.orientDialog(confirm, 400);
    }
}
