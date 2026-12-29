package io.github.mpdairy.monopaint;

import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Typeface;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Full-screen grayscale PDF viewer for the bundled Monopainter User's Guide.
 * Renders crisp pages via {@link PdfRenderer}, supports clickable internal hyperlinks
 * (TOC, Index, cross-references) via companion metadata, provides a Contents jump drawer
 * and Back history stack, and keeps a copy updated in {@code Document/Monopainter/}
 * so the guide can also be read and annotated in Supernote's built-in Document Reader.
 */
final class GuideViewerDialog {
    static final String ASSET_PDF = "Monopainter_Users_Guide.pdf";
    static final String ASSET_LINKS = "Monopainter_Users_Guide.links.json";
    static final String PUBLIC_FILENAME = "Monopainter_Users_Guide.pdf";

    private final PaintActivity app;
    private Dialog dialog;
    private ParcelFileDescriptor pfd;
    private PdfRenderer renderer;
    private int pageIndex;
    private int pageCount;
    private final ArrayDeque<Integer> history = new ArrayDeque<>();
    private final List<OutlineItem> outline = new ArrayList<>();
    private final Map<Integer, List<LinkRect>> linksByPage = new HashMap<>();

    private ImageView pageView;
    private TextView pageLabel;
    private Button backBtn, prevBtn, nextBtn;
    private Bitmap currentBitmap;
    private float downX, downY;
    private long downTime;
    private float lastPageW = 1f, lastPageH = 1f;

    private GuideViewerDialog(PaintActivity app) {
        this.app = app;
    }

    /** Copies the bundled guide to shared storage (when permitted) and opens the interactive viewer. */
    static void show(PaintActivity app) {
        GuideViewerDialog viewer = new GuideViewerDialog(app);
        viewer.open();
    }

    /** Saves or updates the bundled PDF in {@code Document/Monopainter/} (or app storage fallback). */
    static File exportToSharedDocument(PaintActivity app) throws IOException {
        File dir = DrawingStorage.sharedAllowed(app) ? DrawingStorage.shared() : DrawingStorage.appPrivate(app);
        if (!dir.exists() && !dir.mkdirs()) throw new IOException("Cannot create folder: " + dir);
        File target = new File(dir, PUBLIC_FILENAME);
        copyAssetIfChanged(app, ASSET_PDF, target);
        return target;
    }

    private static File copyAssetToCache(PaintActivity app) throws IOException {
        File cacheFile = new File(app.getCacheDir(), PUBLIC_FILENAME);
        copyAssetIfChanged(app, ASSET_PDF, cacheFile);
        return cacheFile;
    }

    private static void copyAssetIfChanged(PaintActivity app, String assetName, File dest) throws IOException {
        byte[] data = readAssetBytes(app, assetName);
        if (dest.exists() && dest.length() == data.length) {
            // Also check header/tail bytes for version updates of equal length
            if (matchesBytes(dest, data)) return;
        }
        File tmp = new File(dest.getParentFile(), dest.getName() + ".tmp");
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            out.write(data);
            out.getFD().sync();
        }
        if (dest.exists() && !dest.delete()) {
            // Overwrite directly if delete fails on external storage
            try (FileOutputStream out = new FileOutputStream(dest)) {
                out.write(data);
            }
            tmp.delete();
            return;
        }
        if (!tmp.renameTo(dest)) {
            try (FileOutputStream out = new FileOutputStream(dest)) {
                out.write(data);
            }
            tmp.delete();
        }
    }

    private static boolean matchesBytes(File file, byte[] expected) {
        try (InputStream in = new java.io.FileInputStream(file)) {
            byte[] buf = new byte[8192];
            int offset = 0, read;
            while ((read = in.read(buf)) > 0) {
                if (offset + read > expected.length) return false;
                for (int i = 0; i < read; i++) {
                    if (buf[i] != expected[offset + i]) return false;
                }
                offset += read;
            }
            return offset == expected.length;
        } catch (IOException e) {
            return false;
        }
    }

    private static byte[] readAssetBytes(PaintActivity app, String assetName) throws IOException {
        try (InputStream in = app.getAssets().open(assetName)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream(Math.max(8192, in.available()));
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return out.toByteArray();
        }
    }

    private void loadMetadata() {
        outline.clear();
        linksByPage.clear();
        try {
            String json = new String(readAssetBytes(app, ASSET_LINKS), StandardCharsets.UTF_8);
            JSONObject root = new JSONObject(json);
            JSONArray outArr = root.optJSONArray("outline");
            if (outArr != null) {
                for (int i = 0; i < outArr.length(); i++) {
                    JSONObject o = outArr.getJSONObject(i);
                    outline.add(new OutlineItem(o.optInt("level", 1), o.optString("title", ""), o.optInt("page", 0)));
                }
            }
            JSONObject linksObj = root.optJSONObject("links");
            if (linksObj != null) {
                java.util.Iterator<String> keys = linksObj.keys();
                while (keys.hasNext()) {
                    String key = keys.next();
                    int p = Integer.parseInt(key);
                    JSONArray arr = linksObj.optJSONArray(key);
                    if (arr == null) continue;
                    List<LinkRect> list = new ArrayList<>(arr.length());
                    for (int i = 0; i < arr.length(); i++) {
                        JSONObject item = arr.getJSONObject(i);
                        list.add(new LinkRect(
                                (float) item.optDouble("l", 0),
                                (float) item.optDouble("t", 0),
                                (float) item.optDouble("r", 0),
                                (float) item.optDouble("b", 0),
                                item.optInt("page", 0)));
                    }
                    linksByPage.put(p, list);
                }
            }
        } catch (Exception ignored) {
            // Viewer still renders cleanly even without link metadata.
        }
    }

    private void open() {
        try {
            File cacheFile = copyAssetToCache(app);
            // Quietly keep an up-to-date copy in Document/Monopainter/ for Supernote's native Reader
            if (DrawingStorage.sharedAllowed(app)) {
                try { exportToSharedDocument(app); } catch (IOException ignored) { }
            }
            pfd = ParcelFileDescriptor.open(cacheFile, ParcelFileDescriptor.MODE_READ_ONLY);
            renderer = new PdfRenderer(pfd);
            pageCount = renderer.getPageCount();
            if (pageCount <= 0) {
                closeResources();
                app.message("User's Guide PDF is empty.");
                return;
            }
            loadMetadata();
        } catch (IOException e) {
            closeResources();
            app.message("Could not open User's Guide: " + e.getMessage());
            return;
        }

        LinearLayout root = new LinearLayout(app);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.WHITE);

        // Top navigation bar
        LinearLayout bar = new LinearLayout(app);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(0xfff4f4f4);
        bar.setPadding(dp(8), dp(6), dp(8), dp(6));

        Button contentsBtn = navButton("Contents", "Jump to chapter or section", this::showContentsDrawer);
        backBtn = navButton("\u21A9 Back", "Return to previous page", this::goBack);
        prevBtn = navButton("\u25C0", "Previous page", () -> goToPage(pageIndex - 1, false));
        nextBtn = navButton("\u25B6", "Next page", () -> goToPage(pageIndex + 1, false));

        pageLabel = new TextView(app);
        pageLabel.setTextColor(Color.BLACK);
        pageLabel.setTypeface(null, Typeface.BOLD);
        pageLabel.setTextSize(app.prefs.largeSettingsText() ? 16 : 14);
        pageLabel.setGravity(Gravity.CENTER);
        pageLabel.setPadding(dp(8), dp(6), dp(8), dp(6));
        pageLabel.setOnClickListener(v -> showContentsDrawer());

        Button saveBtn = navButton("Save PDF", "Save copy to Document folder", this::savePublicCopy);
        Button closeBtn = navButton("\u00D7", "Close User's Guide", () -> { if (dialog != null) dialog.dismiss(); });

        bar.addView(contentsBtn, wrapParams(dp(4)));
        bar.addView(backBtn, wrapParams(dp(4)));
        bar.addView(new View(app), new LinearLayout.LayoutParams(0, 1, 1f));
        bar.addView(prevBtn, fixedParams(dp(44), dp(40), dp(2)));
        bar.addView(pageLabel, wrapParams(dp(4)));
        bar.addView(nextBtn, fixedParams(dp(44), dp(40), dp(2)));
        bar.addView(new View(app), new LinearLayout.LayoutParams(0, 1, 1f));
        bar.addView(saveBtn, wrapParams(dp(4)));
        bar.addView(closeBtn, fixedParams(dp(44), dp(40), dp(4)));

        View divider = new View(app);
        divider.setBackgroundColor(Color.BLACK);

        pageView = new ImageView(app);
        pageView.setBackgroundColor(Color.WHITE);
        pageView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        pageView.setOnTouchListener(this::onPageTouch);

        root.addView(bar, new LinearLayout.LayoutParams(-1, -2));
        root.addView(divider, new LinearLayout.LayoutParams(-1, Math.max(1, dp(1))));
        root.addView(pageView, new LinearLayout.LayoutParams(-1, 0, 1f));

        dialog = new Dialog(app, android.R.style.Theme_DeviceDefault_Light_NoActionBar_Fullscreen);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        View content = root;
        if (app.appTurn() != 0) {
            QuarterTurnLayout rotated = new QuarterTurnLayout(app);
            rotated.setTurn(app.appTurn());
            rotated.addView(root, new ViewGroup.LayoutParams(-1, -1));
            content = rotated;
        }
        dialog.setContentView(content);
        dialog.setOnDismissListener(d -> closeResources());
        dialog.show();
        Window w = dialog.getWindow();
        if (w != null) w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);

        pageView.post(() -> goToPage(0, false));
    }

    private Button navButton(String label, String desc, Runnable action) {
        Button b = new Button(app);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextColor(Color.BLACK);
        b.setTypeface(null, Typeface.BOLD);
        b.setTextSize(app.prefs.largeSettingsText() ? 15 : 13);
        b.setBackground(Ui.outline(Color.WHITE, dp(1), 0xff444444, dp(4)));
        b.setStateListAnimator(null);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setPadding(dp(10), dp(4), dp(10), dp(4));
        b.setContentDescription(desc);
        b.setOnClickListener(v -> action.run());
        return b;
    }

    private LinearLayout.LayoutParams wrapParams(int marginH) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, dp(40));
        lp.setMargins(marginH, 0, marginH, 0);
        return lp;
    }

    private LinearLayout.LayoutParams fixedParams(int w, int h, int marginH) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(w, h);
        lp.setMargins(marginH, 0, marginH, 0);
        return lp;
    }

    private void goToPage(int target, boolean pushHistory) {
        if (renderer == null || pageCount <= 0) return;
        int clamped = Math.max(0, Math.min(pageCount - 1, target));
        if (pushHistory && clamped != pageIndex) {
            history.push(pageIndex);
            if (history.size() > 32) history.removeLast();
        }
        pageIndex = clamped;
        renderCurrentPage();
        updateNavState();
    }

    private void goBack() {
        if (history.isEmpty()) return;
        int prev = history.pop();
        goToPage(prev, false);
    }

    private void updateNavState() {
        pageLabel.setText((pageIndex + 1) + " / " + pageCount);
        pageLabel.setContentDescription("Page " + (pageIndex + 1) + " of " + pageCount);
        Ui.setDimmed(prevBtn, pageIndex > 0, 0.3f);
        Ui.setDimmed(nextBtn, pageIndex < pageCount - 1, 0.3f);
        Ui.setDimmed(backBtn, !history.isEmpty(), 0.3f);
    }

    private void renderCurrentPage() {
        if (renderer == null || pageView == null) return;
        int vw = Math.max(600, pageView.getWidth());
        int vh = Math.max(800, pageView.getHeight());
        try (PdfRenderer.Page page = renderer.openPage(pageIndex)) {
            int pw = page.getWidth();
            int ph = page.getHeight();
            lastPageW = pw;
            lastPageH = ph;
            float scale = Math.min((float) vw / pw, (float) vh / ph);
            int bw = Math.max(1, Math.round(pw * scale));
            int bh = Math.max(1, Math.round(ph * scale));
            Bitmap next = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(next);
            c.drawColor(Color.WHITE);
            page.render(next, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
            Bitmap old = currentBitmap;
            currentBitmap = next;
            pageView.setImageBitmap(next);
            if (old != null && !old.isRecycled()) old.recycle();
        }
    }

    private boolean onPageTouch(View v, MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            downX = event.getX();
            downY = event.getY();
            downTime = event.getEventTime();
            return true;
        }
        if (action == MotionEvent.ACTION_UP) {
            float dx = event.getX() - downX;
            float dy = event.getY() - downY;
            float dist = (float) Math.hypot(dx, dy);
            if (dist >= dp(48) && Math.abs(dx) > Math.abs(dy) * 1.4f) {
                if (dx < 0) goToPage(pageIndex + 1, false);
                else goToPage(pageIndex - 1, false);
                return true;
            }
            if (dist < dp(24) && event.getEventTime() - downTime < 700) {
                handlePageTap(event.getX(), event.getY());
            }
            return true;
        }
        return false;
    }

    private void handlePageTap(float viewX, float viewY) {
        // Map ImageView tap to normalized [0..1] PDF page coordinates
        Matrix inverse = new Matrix();
        if (currentBitmap == null || !pageView.getImageMatrix().invert(inverse)) return;
        float[] pt = {viewX - pageView.getPaddingLeft(), viewY - pageView.getPaddingTop()};
        inverse.mapPoints(pt);
        float nx = pt[0] / currentBitmap.getWidth();
        float ny = pt[1] / currentBitmap.getHeight();
        if (nx < 0f || nx > 1f || ny < 0f || ny > 1f) return;

        List<LinkRect> links = linksByPage.get(pageIndex);
        if (links != null) {
            float pad = 0.008f; // generous touch slop for e-ink stylus/finger
            for (LinkRect link : links) {
                if (nx >= link.l - pad && nx <= link.r + pad && ny >= link.t - pad && ny <= link.b + pad) {
                    goToPage(link.page, true);
                    return;
                }
            }
        }
        // Edge tap page turning when not hitting a hyperlink
        if (nx < 0.14f && pageIndex > 0) goToPage(pageIndex - 1, false);
        else if (nx > 0.86f && pageIndex < pageCount - 1) goToPage(pageIndex + 1, false);
    }

    private void showContentsDrawer() {
        LinearLayout list = new LinearLayout(app);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(12), dp(8), dp(12), dp(8));

        final AlertDialog[] holder = new AlertDialog[1];
        if (outline.isEmpty()) {
            TextView empty = new TextView(app);
            empty.setText("Use Prev/Next or swipe horizontally to browse pages.");
            list.addView(empty);
        } else {
            for (OutlineItem item : outline) {
                LinearLayout row = new LinearLayout(app);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                int indent = dp(item.level <= 1 ? 4 : item.level == 2 ? 20 : 34);
                row.setPadding(indent, dp(8), dp(8), dp(8));
                row.setClickable(true);

                TextView title = new TextView(app);
                title.setText(item.title);
                title.setTextColor(Color.BLACK);
                title.setTypeface(null, item.level <= 1 ? Typeface.BOLD : Typeface.NORMAL);
                title.setTextSize(item.level <= 1 ? 15 : 14);

                TextView pg = new TextView(app);
                pg.setText("p. " + (item.page + 1));
                pg.setTextColor(0xff444444);
                pg.setTextSize(13);
                pg.setPadding(dp(8), 0, 0, 0);

                row.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));
                row.addView(pg, new LinearLayout.LayoutParams(-2, -2));
                row.setOnClickListener(v -> {
                    if (holder[0] != null) holder[0].dismiss();
                    goToPage(item.page, true);
                });
                list.addView(row);

                View sep = new View(app);
                sep.setBackgroundColor(0xffe0e0e0);
                list.addView(sep, new LinearLayout.LayoutParams(-1, Math.max(1, dp(1))));
            }
        }

        ScrollView scroll = new ScrollView(app);
        scroll.addView(list);
        AlertDialog toc = new AlertDialog.Builder(app)
                .setTitle("Table of Contents")
                .setView(scroll)
                .setNegativeButton("Close", null)
                .create();
        holder[0] = toc;
        toc.show();
        app.orientDialog(toc, 480);
    }

    private void savePublicCopy() {
        try {
            File saved = exportToSharedDocument(app);
            String location = DrawingStorage.sharedAllowed(app)
                    ? DrawingStorage.SHARED_NAME + "/" + PUBLIC_FILENAME
                    : saved.getAbsolutePath();
            app.message("Saved User's Guide to " + location + " (open anytime in Supernote Files → Document)");
        } catch (IOException e) {
            app.message("Could not save User's Guide: " + e.getMessage());
        }
    }

    private void closeResources() {
        if (currentBitmap != null && !currentBitmap.isRecycled()) {
            currentBitmap.recycle();
            currentBitmap = null;
        }
        if (renderer != null) {
            try { renderer.close(); } catch (Exception ignored) { }
            renderer = null;
        }
        if (pfd != null) {
            try { pfd.close(); } catch (Exception ignored) { }
            pfd = null;
        }
    }

    private int dp(float value) { return app.dp(value); }

    private static final class OutlineItem {
        final int level;
        final String title;
        final int page;
        OutlineItem(int level, String title, int page) {
            this.level = level; this.title = title; this.page = page;
        }
    }

    private static final class LinkRect {
        final float l, t, r, b;
        final int page;
        LinkRect(float l, float t, float r, float b, int page) {
            this.l = l; this.t = t; this.r = r; this.b = b; this.page = page;
        }
    }
}
