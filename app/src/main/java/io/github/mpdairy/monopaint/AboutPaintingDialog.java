package io.github.mpdairy.monopaint;

import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.Locale;

/** Shows canvas size, page count, layers, view transform, and memory usage for the open painting. */
final class AboutPaintingDialog {
    static void show(PaintActivity app) {
        if (app.book == null || app.pad == null || app.pad.document == null) return;
        DrawingBook book = app.book;
        ToneDocument page = app.pad.document;

        int pad = app.dp(20);
        LinearLayout content = new LinearLayout(app);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(pad, app.dp(10), pad, app.dp(8));

        String title = app.drawingName.isEmpty() ? "Unsaved painting" : app.drawingName;
        if (book.unsaved()) title += " (unsaved changes)";
        row(app, content, "Painting", title);

        int uprightW = app.landscape ? page.height : page.width;
        int uprightH = app.landscape ? page.width : page.height;
        double mp = (double)page.width * page.height / 1_000_000.0;
        row(app, content, "Canvas size", String.format(Locale.US, "%d × %d px (%.2f MP)", uprightW, uprightH, mp));

        row(app, content, "Pages", (book.index() + 1) + " of " + book.count() + " (max " + DrawingBook.MAX_PAGES + ")");

        String layerDetail = page.layerCount() + " of " + ToneDocument.MAX_LAYERS
                + (page.hasMask() ? " + masking fluid" : "");
        row(app, content, "Layers (this page)", layerDetail);

        row(app, content, "Paper texture", page.paperTexture().summary());

        int pct = app.pad.viewport.percent();
        int deg = app.pad.viewport.degrees();
        row(app, content, "Current view", pct + "% zoom · " + deg + "° rotation");

        section(app, content, "Memory & Storage");
        long pageLayers = page.layerMemoryBytes();
        long undoBytes = page.historyBytes();
        long cachedTotal = book.cachedMemoryBytes();
        long offloadedBytes = book.offloadedBytes();
        int offloadedPages = book.offloadedPageCount();
        long displayRaster = (long)page.width * page.height * 4L;
        if (app.pad.viewport.isRotated() || app.pad.viewport.scale() != 1f || app.pad.viewport.x != 0 || app.pad.viewport.y != 0) {
            displayRaster += (long)app.pad.getWidth() * app.pad.getHeight() * 4L;
        }
        Runtime rt = Runtime.getRuntime();
        long usedHeap = rt.totalMemory() - rt.freeMemory();
        long maxHeap = rt.maxMemory();

        long savedBytes = app.store != null ? app.store.savedFileBytes(app.drawingName) : 0;
        long freeStorage = app.store != null ? app.store.availableStorageBytes() : 0;

        row(app, content, "Active page layers", mb(pageLayers));
        row(app, content, "Active page undo", mb(undoBytes));
        row(app, content, "Decoded pages in RAM", book.cachedPageCount() + " (" + mb(cachedTotal) + ")");
        row(app, content, "Offloaded pages cache", offloadedPages + " (" + mb(offloadedBytes) + " compressed)");
        row(app, content, "Saved drawing on disk", savedBytes > 0 ? mb(savedBytes) : "Not yet saved");
        row(app, content, "Device free space", freeStorage > 0 ? gb(freeStorage) : "Unavailable");
        row(app, content, "Display raster (native)", mb(displayRaster));
        row(app, content, "App Java heap", mb(usedHeap) + " / " + mb(maxHeap));

        ScrollView scroll = new ScrollView(app);
        scroll.addView(content);
        app.showDialog(new AlertDialog.Builder(app)
                .setTitle("About this painting")
                .setView(scroll)
                .setPositiveButton("Close", null));
    }

    private static void section(PaintActivity app, LinearLayout parent, String heading) {
        TextView view = new TextView(app);
        view.setText(heading);
        view.setTextColor(Color.BLACK);
        view.setTypeface(null, Typeface.BOLD);
        view.setPadding(0, app.dp(12), 0, app.dp(4));
        parent.addView(view);
    }

    private static void row(PaintActivity app, LinearLayout parent, String label, String value) {
        LinearLayout line = new LinearLayout(app);
        line.setOrientation(LinearLayout.VERTICAL);
        line.setPadding(0, app.dp(4), 0, app.dp(4));
        TextView k = new TextView(app);
        k.setText(label);
        k.setTextColor(Color.DKGRAY);
        k.setTypeface(null, Typeface.BOLD);
        TextView v = new TextView(app);
        v.setText(value);
        v.setTextColor(Color.BLACK);
        line.addView(k);
        line.addView(v);
        parent.addView(line);
    }

    private static String mb(long bytes) {
        if (bytes < 1024 * 1024) return String.format(Locale.US, "%.1f KB", bytes / 1024.0);
        return String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0));
    }
    private static String gb(long bytes) {
        if (bytes >= 1024L * 1024 * 1024) return String.format(Locale.US, "%.2f GB available", bytes / (1024.0 * 1024.0 * 1024.0));
        return mb(bytes) + " available";
    }

    private AboutPaintingDialog() {}
}
