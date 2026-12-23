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
 * Two-pane dialog for choosing a brush from {@link BrushCatalog}.
 * The left pane lists Favorites (when non-empty) and each category with its count;
 * the right pane renders only the brushes in the selected category for fast e-ink updates.
 */
final class BrushSelectionDialog {
    private static final String KEY_FAVORITES = "__favorites__";

    private final PaintActivity app;
    private final int slotIndex;
    private final boolean addSubBrush;
    private final LinearLayout categoryList;
    private final LinearLayout brushList;
    private final ScrollView brushScroll;
    private final AlertDialog dialog;
    private String selectedCategory;

    static void show(PaintActivity app, int slotIndex, boolean addSubBrush) {
        new BrushSelectionDialog(app, slotIndex, addSubBrush).open();
    }

    private BrushSelectionDialog(PaintActivity app, int slotIndex, boolean addSubBrush) {
        this.app = app;
        this.slotIndex = slotIndex;
        this.addSubBrush = addSubBrush;

        selectedCategory = initialCategory();

        LinearLayout root = new LinearLayout(app);
        root.setOrientation(LinearLayout.HORIZONTAL);
        root.setPadding(app.dp(6), app.dp(6), app.dp(6), app.dp(6));

        categoryList = new LinearLayout(app);
        categoryList.setOrientation(LinearLayout.VERTICAL);
        categoryList.setPadding(0, 0, app.dp(6), app.dp(6));
        ScrollView categoryScroll = new ScrollView(app);
        categoryScroll.addView(categoryList);
        int paneWidth = app.dp(app.prefs.largeSettingsText() ? 186 : 168);
        root.addView(categoryScroll, new LinearLayout.LayoutParams(paneWidth, app.dp(420)));

        View separator = new View(app);
        separator.setBackgroundColor(0xffcccccc);
        LinearLayout.LayoutParams sepParams = new LinearLayout.LayoutParams(app.dp(1), -1);
        sepParams.setMargins(0, 0, app.dp(8), 0);
        root.addView(separator, sepParams);

        brushList = new LinearLayout(app);
        brushList.setOrientation(LinearLayout.VERTICAL);
        brushList.setPadding(0, 0, app.dp(4), app.dp(8));
        brushScroll = new ScrollView(app);
        brushScroll.addView(brushList);
        root.addView(brushScroll, new LinearLayout.LayoutParams(0, app.dp(420), 1));

        String title = addSubBrush
                ? "Add Brush to Slot " + (slotIndex + 1)
                : "Choose Brush for Slot " + (slotIndex + 1);
        dialog = new AlertDialog.Builder(app)
                .setTitle(title)
                .setView(root)
                .setNegativeButton("Close", null)
                .create();
    }

    private String initialCategory() {
        String activeId = app.brushSlots.activeBrushId(slotIndex);
        BrushCatalog.BrushEntry active = app.brushCatalog.byId(activeId);
        if (active != null) return active.category;
        if (!app.brushCatalog.favorites().isEmpty()) return KEY_FAVORITES;
        List<String> cats = app.brushCatalog.categories();
        return cats.isEmpty() ? BrushCatalog.CATEGORY_LEGACY : cats.get(0);
    }

    private void open() {
        render();
        app.pad.suspend();
        dialog.setOnDismissListener(d -> app.pad.post(app.pad::connectDisplay));
        dialog.show();
        app.orientDialog(dialog, app.prefs.largeSettingsText() ? 660 : 580);
    }

    private void render() {
        List<BrushCatalog.BrushEntry> favorites = app.brushCatalog.favorites();
        List<String> categories = app.brushCatalog.categories();
        if (KEY_FAVORITES.equals(selectedCategory) && favorites.isEmpty()) {
            selectedCategory = categories.isEmpty() ? BrushCatalog.CATEGORY_LEGACY : categories.get(0);
        } else if (!KEY_FAVORITES.equals(selectedCategory) && !categories.contains(selectedCategory)) {
            selectedCategory = !favorites.isEmpty() ? KEY_FAVORITES
                    : categories.isEmpty() ? BrushCatalog.CATEGORY_LEGACY : categories.get(0);
        }

        categoryList.removeAllViews();
        if (!favorites.isEmpty()) {
            addCategoryButton(KEY_FAVORITES, "★ Favorites", favorites.size());
        }
        for (String category : categories) {
            List<BrushCatalog.BrushEntry> items = app.brushCatalog.inCategory(category);
            if (items.isEmpty()) continue;
            addCategoryButton(category, category, items.size());
        }

        brushList.removeAllViews();
        if (KEY_FAVORITES.equals(selectedCategory)) {
            addSectionHeader("★ Favorites");
            for (BrushCatalog.BrushEntry entry : favorites) addBrushRow(entry);
        } else {
            List<BrushCatalog.BrushEntry> items = app.brushCatalog.inCategory(selectedCategory);
            addSectionHeader(selectedCategory);
            for (BrushCatalog.BrushEntry entry : items) addBrushRow(entry);
        }
    }

    private void addCategoryButton(String key, String label, int count) {
        boolean large = app.prefs.largeSettingsText();
        boolean selected = key.equals(selectedCategory);

        LinearLayout item = new LinearLayout(app);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setPadding(app.dp(8), app.dp(8), app.dp(6), app.dp(8));
        item.setBackground(Ui.outline(selected ? app.dp(2) : 1, selected ? Color.BLACK : 0xffbbbbbb, app.dp(4)));
        item.setClickable(true);
        item.setFocusable(true);
        item.setOnClickListener(v -> {
            if (!key.equals(selectedCategory)) {
                selectedCategory = key;
                render();
                brushScroll.scrollTo(0, 0);
            }
        });

        TextView text = new TextView(app);
        text.setText(label + " (" + count + ")");
        text.setTextColor(Color.BLACK);
        text.setTypeface(null, selected ? Typeface.BOLD : Typeface.NORMAL);
        text.setTextSize(large ? 14 : 12);
        text.setMaxLines(2);
        item.addView(text);

        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.setMargins(0, 0, 0, app.dp(5));
        categoryList.addView(item, params);
    }

    private void addSectionHeader(String title) {
        boolean large = app.prefs.largeSettingsText();
        TextView header = new TextView(app);
        header.setText(title);
        header.setTextColor(Color.BLACK);
        header.setTypeface(null, Typeface.BOLD);
        header.setTextSize(large ? 16 : 14);
        header.setPadding(app.dp(2), app.dp(2), app.dp(2), app.dp(4));
        brushList.addView(header);

        View divider = new View(app);
        divider.setBackgroundColor(0xffcccccc);
        LinearLayout.LayoutParams line = new LinearLayout.LayoutParams(-1, app.dp(1));
        line.setMargins(0, 0, 0, app.dp(6));
        brushList.addView(divider, line);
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
        preview.setImageBitmap(BrushPreview.render(entry));
        preview.setScaleType(ImageView.ScaleType.FIT_CENTER);
        preview.setBackground(Ui.outline(1, 0xffdddddd, app.dp(2)));
        preview.setContentDescription(entry.name + " stroke sample");
        row.addView(preview, new LinearLayout.LayoutParams(app.dp(108), app.dp(36)));

        LinearLayout info = new LinearLayout(app);
        info.setOrientation(LinearLayout.VERTICAL);
        info.setPadding(app.dp(8), 0, app.dp(4), 0);

        TextView name = new TextView(app);
        name.setText(entry.name + (entry.isModified() ? " *" : ""));
        name.setTextColor(Color.BLACK);
        name.setTypeface(null, isCurrent ? Typeface.BOLD : Typeface.NORMAL);
        name.setTextSize(large ? 15 : 13);
        info.addView(name);

        TextView summary = new TextView(app);
        summary.setText(entry.summary());
        summary.setTextColor(0xff444444);
        summary.setTextSize(large ? 12 : 11);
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
        row.addView(fav, new LinearLayout.LayoutParams(app.dp(38), app.dp(38)));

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
            row.addView(delete, new LinearLayout.LayoutParams(app.dp(38), app.dp(38)));
        }

        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(-1, -2);
        rowParams.setMargins(0, app.dp(2), 0, app.dp(5));
        brushList.addView(row, rowParams);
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
