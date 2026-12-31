package io.github.mpdairy.monopaint;

import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Scrollable font browser where every entry renders its specimen in the actual typeface,
 * with category filtering, persisted star favorites, and bundled + system + custom fonts.
 */
final class FontPickerDialog {
    private FontPickerDialog() { }

    static void show(PaintActivity app, FontCatalog catalog, String selectedId,
                     String sampleText, Consumer<FontCatalog.FontEntry> onChoose) {
        catalog.refreshCustom();
        final String previewLine = buildPreviewLine(sampleText);

        LinearLayout root = new LinearLayout(app);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.WHITE);
        int pad = app.dp(12);
        root.setPadding(pad, pad, pad, pad);

        // Header row
        LinearLayout header = new LinearLayout(app);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(app);
        title.setText("Choose Font");
        title.setTextColor(Color.BLACK);
        title.setTextSize(19);
        title.setTypeface(null, Typeface.BOLD);
        header.addView(title, new LinearLayout.LayoutParams(0, -2, 1));

        TextView closeBtn = new TextView(app);
        closeBtn.setText("Close");
        closeBtn.setTextColor(Color.BLACK);
        closeBtn.setTextSize(14);
        closeBtn.setTypeface(null, Typeface.BOLD);
        closeBtn.setPadding(app.dp(12), app.dp(6), app.dp(12), app.dp(6));
        closeBtn.setBackground(chipBg(app, false));
        header.addView(closeBtn);
        root.addView(header, new LinearLayout.LayoutParams(-1, -2));

        // Category chips bar
        HorizontalScrollView catScroll = new HorizontalScrollView(app);
        catScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout catRow = new LinearLayout(app);
        catRow.setOrientation(LinearLayout.HORIZONTAL);
        catRow.setPadding(0, app.dp(8), 0, app.dp(8));
        catScroll.addView(catRow);
        root.addView(catScroll, new LinearLayout.LayoutParams(-1, -2));

        List<FontCatalog.Category> categories = new ArrayList<>();
        categories.add(FontCatalog.Category.ALL);
        categories.add(FontCatalog.Category.FAVORITES);
        categories.add(FontCatalog.Category.SANS);
        categories.add(FontCatalog.Category.SERIF);
        categories.add(FontCatalog.Category.SCRIPT);
        categories.add(FontCatalog.Category.DISPLAY);
        categories.add(FontCatalog.Category.MONO);
        categories.add(FontCatalog.Category.SYSTEM);
        if (catalog.hasCustomFonts()) categories.add(FontCatalog.Category.CUSTOM);

        final FontCatalog.Category[] activeCat = {FontCatalog.Category.ALL};
        final List<FontCatalog.FontEntry> shown = new ArrayList<>(catalog.list(activeCat[0]));
        final TextView[] chipViews = new TextView[categories.size()];

        ListView list = new ListView(app);
        list.setDivider(new android.graphics.drawable.ColorDrawable(Color.rgb(210, 210, 210)));
        list.setDividerHeight(app.dp(1));

        TextView emptyNote = new TextView(app);
        emptyNote.setText("No favorite fonts yet. Tap ☆ on any font to pin it to Favorites.");
        emptyNote.setTextColor(Color.DKGRAY);
        emptyNote.setTextSize(14);
        emptyNote.setGravity(Gravity.CENTER);
        emptyNote.setPadding(app.dp(16), app.dp(24), app.dp(16), app.dp(24));
        emptyNote.setVisibility(View.GONE);

        AlertDialog dialog = new AlertDialog.Builder(app).setView(root).create();
        closeBtn.setOnClickListener(v -> dialog.dismiss());

        BaseAdapter adapter = new BaseAdapter() {
            @Override public int getCount() { return shown.size(); }
            @Override public FontCatalog.FontEntry getItem(int position) { return shown.get(position); }
            @Override public long getItemId(int position) { return position; }

            @Override public View getView(int position, View convertView, ViewGroup parent) {
                LinearLayout row;
                TextView specimen, meta, star;
                if (convertView instanceof LinearLayout) {
                    row = (LinearLayout) convertView;
                    LinearLayout col = (LinearLayout) row.getChildAt(0);
                    specimen = (TextView) col.getChildAt(0);
                    meta = (TextView) col.getChildAt(1);
                    star = (TextView) row.getChildAt(1);
                } else {
                    row = new LinearLayout(app);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    row.setGravity(Gravity.CENTER_VERTICAL);
                    row.setPadding(app.dp(10), app.dp(10), app.dp(8), app.dp(10));

                    LinearLayout col = new LinearLayout(app);
                    col.setOrientation(LinearLayout.VERTICAL);

                    specimen = new TextView(app);
                    specimen.setTextColor(Color.BLACK);
                    specimen.setTextSize(22);
                    specimen.setSingleLine(true);
                    specimen.setEllipsize(android.text.TextUtils.TruncateAt.END);
                    col.addView(specimen, new LinearLayout.LayoutParams(-1, -2));

                    meta = new TextView(app);
                    meta.setTextColor(Color.rgb(80, 80, 80));
                    meta.setTextSize(12);
                    col.addView(meta, new LinearLayout.LayoutParams(-1, -2));

                    row.addView(col, new LinearLayout.LayoutParams(0, -2, 1));

                    star = new TextView(app);
                    star.setTextSize(22);
                    star.setTextColor(Color.BLACK);
                    star.setGravity(Gravity.CENTER);
                    star.setPadding(app.dp(12), app.dp(8), app.dp(12), app.dp(8));
                    row.addView(star, new LinearLayout.LayoutParams(-2, -2));
                }

                FontCatalog.FontEntry entry = shown.get(position);
                boolean isSelected = entry.id.equals(selectedId);
                boolean isFav = catalog.isFavorite(entry.id);

                Typeface tf = catalog.typeface(entry.id);
                specimen.setTypeface(tf);
                specimen.setText(previewLine);
                meta.setText(entry.name + "  ·  " + entry.category.label);
                star.setText(isFav ? "★" : "☆");
                star.setContentDescription((isFav ? "Remove " : "Add ") + entry.name + " favorite");

                if (isSelected) {
                    GradientDrawable sel = new GradientDrawable();
                    sel.setColor(Color.rgb(235, 235, 235));
                    sel.setStroke(app.dp(2), Color.BLACK);
                    row.setBackground(sel);
                } else {
                    row.setBackgroundColor(Color.WHITE);
                }

                star.setOnClickListener(v -> {
                    catalog.toggleFavorite(entry.id);
                    if (activeCat[0] == FontCatalog.Category.FAVORITES) {
                        shown.clear();
                        shown.addAll(catalog.list(activeCat[0]));
                        emptyNote.setVisibility(shown.isEmpty() ? View.VISIBLE : View.GONE);
                    }
                    notifyDataSetChanged();
                });

                row.setOnClickListener(v -> {
                    dialog.dismiss();
                    onChoose.accept(entry);
                });
                return row;
            }
        };
        list.setAdapter(adapter);

        Runnable refreshList = () -> {
            shown.clear();
            shown.addAll(catalog.list(activeCat[0]));
            emptyNote.setVisibility(shown.isEmpty() ? View.VISIBLE : View.GONE);
            list.setVisibility(shown.isEmpty() ? View.GONE : View.VISIBLE);
            adapter.notifyDataSetChanged();
            for (int i = 0; i < categories.size(); i++) {
                boolean on = categories.get(i) == activeCat[0];
                chipViews[i].setBackground(chipBg(app, on));
                chipViews[i].setTextColor(on ? Color.WHITE : Color.BLACK);
            }
        };

        for (int i = 0; i < categories.size(); i++) {
            FontCatalog.Category cat = categories.get(i);
            TextView chip = new TextView(app);
            chip.setText(cat.label);
            chip.setTextSize(13);
            chip.setTypeface(null, Typeface.BOLD);
            chip.setPadding(app.dp(10), app.dp(6), app.dp(10), app.dp(6));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.setMargins(0, 0, app.dp(6), 0);
            chip.setOnClickListener(v -> {
                activeCat[0] = cat;
                refreshList.run();
                list.setSelection(0);
            });
            chipViews[i] = chip;
            catRow.addView(chip, lp);
        }

        LinearLayout.LayoutParams listLp = new LinearLayout.LayoutParams(-1, app.dp(420));
        root.addView(emptyNote, new LinearLayout.LayoutParams(-1, app.dp(420)));
        root.addView(list, listLp);

        TextView footer = new TextView(app);
        footer.setText("Tip: Drop custom .ttf or .otf fonts into Document/MonoPaint/Fonts.");
        footer.setTextColor(Color.rgb(90, 90, 90));
        footer.setTextSize(12);
        footer.setPadding(0, app.dp(8), 0, 0);
        root.addView(footer, new LinearLayout.LayoutParams(-1, -2));

        refreshList.run();
        dialog.show();
        app.orientDialog(dialog, 520);
    }

    private static String buildPreviewLine(String sampleText) {
        if (sampleText != null) {
            String trimmed = sampleText.replace('\n', ' ').trim();
            if (!trimmed.isEmpty()) {
                return trimmed.length() > 36 ? trimmed.substring(0, 36) + "…" : trimmed;
            }
        }
        return "The quick brown fox 123";
    }

    private static GradientDrawable chipBg(PaintActivity app, boolean active) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(active ? Color.BLACK : Color.WHITE);
        bg.setStroke(app.dp(1.5f), Color.BLACK);
        bg.setCornerRadius(app.dp(4));
        return bg;
    }
}
