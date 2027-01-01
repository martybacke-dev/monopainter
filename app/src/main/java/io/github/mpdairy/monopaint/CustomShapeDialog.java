package io.github.mpdairy.monopaint;

import android.app.AlertDialog;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Dialogs for creating, importing, exporting, and managing {@link CustomShape} items:
 * canvas lasso capture, PNG/GIF import, native SVG import, Monopainter {@code .zip} packs
 * (preserving groups), portable SVG/PNG {@code .zip} archives, and Supernote {@code .snstk}
 * sticker packs.
 */
final class CustomShapeDialog {
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();

    private CustomShapeDialog() { }

    /** Enters canvas lasso-capture mode to turn any drawn region into a custom shape. */
    static void startLassoCapture(PaintActivity app) {
        app.dismissPanels();
        app.pad.beginLassoCapture("Draw a lasso loop around the artwork to save as a custom shape.", loop -> {
            if (loop == null || loop.length < 6) {
                app.message("Lasso cancelled");
                return;
            }
            CustomShape.Raster lifted = CustomShape.liftFromCanvas(app.pad.document, loop);
            if (lifted == null) {
                app.message("No artwork found inside the lasso");
                return;
            }
            showAddPreviewDialog(app, lifted, app.customShapes.nextDefaultName(), true);
        });
    }

    /** Opens the Add/Import preview dialog with live Bézier Vector vs. Picture Stamp toggle and white removal. */
    static void showAddPreviewDialog(PaintActivity app, CustomShape.Raster rawRaster,
                                     String defaultName, boolean defaultRemoveWhite) {
        if (rawRaster == null) {
            app.message("Could not read image");
            return;
        }
        int pad = app.dp(16);
        LinearLayout content = new LinearLayout(app);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(pad, app.dp(8), pad, app.dp(8));

        ImageView preview = new ImageView(app);
        preview.setScaleType(ImageView.ScaleType.FIT_CENTER);
        preview.setPadding(app.dp(8), app.dp(8), app.dp(8), app.dp(8));
        preview.setBackground(Ui.outline(Color.WHITE, app.dp(1), 0xffcccccc, app.dp(8)));
        content.addView(preview, new LinearLayout.LayoutParams(-1, app.dp(180)));

        TextView modeHint = SettingsForm.hintText(app, "");
        modeHint.setPadding(0, app.dp(6), 0, app.dp(4));
        content.addView(modeHint);

        EditText nameInput = new EditText(app);
        nameInput.setSingleLine(true);
        nameInput.setHint("Shape name");
        nameInput.setText(defaultName != null && !defaultName.trim().isEmpty()
                ? defaultName.trim() : app.customShapes.nextDefaultName());
        content.addView(nameInput, new LinearLayout.LayoutParams(-1, -2));

        CheckBox removeWhite = new CheckBox(app);
        removeWhite.setText("Remove white background (transparent)");
        removeWhite.setChecked(defaultRemoveWhite);
        content.addView(removeWhite);

        CustomShape.Raster initialProcessed = defaultRemoveWhite
                ? CustomShape.removeWhiteBackground(rawRaster) : rawRaster;
        if (initialProcessed == null) initialProcessed = rawRaster;
        CustomShape.Kind recommended = CustomShape.recommendKind(initialProcessed);

        RadioGroup kindGroup = new RadioGroup(app);
        RadioButton rbVector = new RadioButton(app);
        rbVector.setId(View.generateViewId());
        rbVector.setText("Vector shape (smooth Bézier curves, outline/fill/color)");
        RadioButton rbStamp = new RadioButton(app);
        rbStamp.setId(View.generateViewId());
        rbStamp.setText("Picture stamp (preserves shading & detail)");
        kindGroup.addView(rbVector);
        kindGroup.addView(rbStamp);
        kindGroup.check(recommended == CustomShape.Kind.VECTOR ? rbVector.getId() : rbStamp.getId());
        content.addView(kindGroup);

        final CustomShape.Raster[] processedHolder = {initialProcessed};
        final String[] tracedPathHolder = {null};
        final Bitmap[] prevBmp = {null};

        Runnable refreshPreview = () -> {
            CustomShape.Raster cur = removeWhite.isChecked()
                    ? CustomShape.removeWhiteBackground(rawRaster) : rawRaster;
            if (cur == null) {
                processedHolder[0] = null;
                tracedPathHolder[0] = null;
                preview.setImageDrawable(null);
                modeHint.setText("No visible pixels remain after removing white.");
                return;
            }
            processedHolder[0] = cur;
            boolean wantVector = kindGroup.getCheckedRadioButtonId() == rbVector.getId();
            if (wantVector) {
                String pathData = CustomShape.traceVectorPath(cur);
                tracedPathHolder[0] = pathData;
                if (pathData == null || pathData.isEmpty()) {
                    preview.setImageDrawable(null);
                    modeHint.setText("Could not trace vector outline; try Picture stamp.");
                } else {
                    float asp = (float) cur.width / Math.max(1, cur.height);
                    CustomShape temp = CustomShape.vectorPath("preview", "Preview", CustomShape.DEFAULT_GROUP, asp, pathData);
                    preview.setImageDrawable(ShapeRenderer.customShapeIconDrawable(temp, Color.BLACK, true));
                    int contours = CustomShape.countPathContours(pathData);
                    modeHint.setText("Vector (" + contours + (contours == 1 ? " contour" : " contours")
                            + ") · Scales smoothly to any size with outline, fill, and color.");
                }
            } else {
                tracedPathHolder[0] = null;
                Bitmap next = CustomShapeLibrary.rasterToPreviewBitmap(cur, 320, true);
                preview.setImageBitmap(next);
                if (prevBmp[0] != null && prevBmp[0] != next) prevBmp[0].recycle();
                prevBmp[0] = next;
                modeHint.setText("Picture stamp (" + cur.width + "×" + cur.height + " px) · Preserves grayscale shading.");
            }
        };

        removeWhite.setOnCheckedChangeListener((b, c) -> refreshPreview.run());
        kindGroup.setOnCheckedChangeListener((g, id) -> refreshPreview.run());
        refreshPreview.run();

        ScrollView scroll = new ScrollView(app);
        scroll.addView(content);
        app.showDialog(new AlertDialog.Builder(app)
                .setTitle("Add custom shape")
                .setView(scroll)
                .setPositiveButton("Save", (d, w) -> {
                    CustomShape.Raster cur = processedHolder[0];
                    if (cur == null) {
                        app.message("Nothing to save");
                        return;
                    }
                    String name = nameInput.getText().toString().trim();
                    if (name.isEmpty()) name = app.customShapes.nextDefaultName();
                    String group = app.customShapes.targetGroupForAutoAdd();
                    boolean wantVector = kindGroup.getCheckedRadioButtonId() == rbVector.getId();
                    CustomShape created;
                    if (wantVector) {
                        String pathData = tracedPathHolder[0] != null ? tracedPathHolder[0] : CustomShape.traceVectorPath(cur);
                        if (pathData == null || pathData.isEmpty()) {
                            app.message("No vector contours found; saved as picture stamp instead");
                            created = CustomShape.stamp(CustomShapeLibrary.newId(), name, group,
                                    cur.width, cur.height, cur.tones, cur.alpha);
                        } else {
                            float asp = (float) cur.width / Math.max(1, cur.height);
                            created = CustomShape.vectorPath(CustomShapeLibrary.newId(), name, group, asp, pathData);
                        }
                    } else {
                        created = CustomShape.stamp(CustomShapeLibrary.newId(), name, group,
                                cur.width, cur.height, cur.tones, cur.alpha);
                    }
                    try {
                        app.customShapes.add(created);
                        app.activeCustomShape = created;
                        app.prefs.setShapeChosen();
                        app.toolbar.refreshToolSelection();
                        app.message("Saved \"" + created.name + "\"");
                        app.showToolSettings();
                    } catch (IOException e) {
                        app.message("Could not save custom shape");
                    }
                })
                .setNegativeButton("Cancel", null));
    }

    /** Opens the preview dialog for a natively parsed SVG vector shape (zero tracing loss). */
    private static void showSvgPreviewDialog(PaintActivity app, SvgCodec.ParsedSvg svg, String defaultName) {
        if (svg == null || svg.pathData == null || svg.pathData.isEmpty()) {
            app.message("No vector paths found in SVG");
            return;
        }
        int pad = app.dp(16);
        LinearLayout content = new LinearLayout(app);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(pad, app.dp(8), pad, app.dp(8));

        CustomShape previewShape = CustomShape.vectorPath("preview", "Preview",
                CustomShape.DEFAULT_GROUP, svg.aspect, svg.pathData);
        ImageView preview = new ImageView(app);
        preview.setScaleType(ImageView.ScaleType.FIT_CENTER);
        preview.setPadding(app.dp(8), app.dp(8), app.dp(8), app.dp(8));
        preview.setBackground(Ui.outline(Color.WHITE, app.dp(1), 0xffcccccc, app.dp(8)));
        preview.setImageDrawable(ShapeRenderer.customShapeIconDrawable(previewShape, Color.BLACK, true));
        content.addView(preview, new LinearLayout.LayoutParams(-1, app.dp(180)));

        int contours = CustomShape.countPathContours(svg.pathData);
        TextView hint = SettingsForm.hintText(app, "Native SVG vector (" + contours
                + (contours == 1 ? " path" : " paths") + ") · Full mathematical precision at any size.");
        hint.setPadding(0, app.dp(6), 0, app.dp(6));
        content.addView(hint);

        EditText nameInput = new EditText(app);
        nameInput.setSingleLine(true);
        nameInput.setHint("Shape name");
        nameInput.setText(defaultName != null && !defaultName.trim().isEmpty()
                ? defaultName.trim() : app.customShapes.nextDefaultName());
        content.addView(nameInput, new LinearLayout.LayoutParams(-1, -2));

        app.showDialog(new AlertDialog.Builder(app)
                .setTitle("Import SVG vector")
                .setView(content)
                .setPositiveButton("Save", (d, w) -> {
                    String name = nameInput.getText().toString().trim();
                    if (name.isEmpty()) name = app.customShapes.nextDefaultName();
                    String group = app.customShapes.targetGroupForAutoAdd();
                    CustomShape created = CustomShape.vectorPath(
                            CustomShapeLibrary.newId(), name, group, svg.aspect, svg.pathData);
                    try {
                        app.customShapes.add(created);
                        app.activeCustomShape = created;
                        app.prefs.setShapeChosen();
                        app.toolbar.refreshToolSelection();
                        app.message("Saved SVG \"" + created.name + "\"");
                        app.showToolSettings();
                    } catch (IOException e) {
                        app.message("Could not save SVG shape");
                    }
                })
                .setNegativeButton("Cancel", null));
    }

    /** Shows the Import chooser: PNG/GIF, SVG vector, Monopainter .zip pack, or Supernote .snstk pack. */
    static void showImportChooser(PaintActivity app) {
        String[] options = {
                "PNG or GIF image",
                "SVG vector (.svg)",
                "Monopainter shape pack (.zip)",
                "Supernote stickers (.snstk)",
                "Browse all files\u2026"
        };
        app.showDialog(new AlertDialog.Builder(app)
                .setTitle("Import custom shapes")
                .setItems(options, (d, which) -> {
                    if (which == 0) {
                        browseImages(app);
                    } else if (which == 1) {
                        pickLocalFile(app, CustomShapeLibrary.zipExportDir(app), ".svg",
                                "SVG vector shapes (.svg)");
                    } else if (which == 2) {
                        pickLocalFile(app, CustomShapeLibrary.zipExportDir(app), ".zip",
                                "Monopainter shape packs (.zip)");
                    } else if (which == 3) {
                        pickLocalFile(app, CustomShapeLibrary.snstkDir(), ".snstk",
                                "Supernote sticker packs (.snstk)");
                    } else {
                        app.pickCustomShapeFile();
                    }
                })
                .setNegativeButton("Cancel", null));
    }

    private static void browseImages(PaintActivity app) {
        if (!DrawingStorage.sharedAllowed(app)) {
            app.pickCustomShapeFile();
            return;
        }
        PictureFiles pictures = new PictureFiles(app.dp(120));
        String folder = app.prefs.importFolder();
        if (!pictures.folderExists(folder)) folder = "";
        DrawingBrowser.pictures(app, pictures, folder, (path, replace) -> {
            app.prefs.setImportFolder(DrawingFiles.parent(path));
            importFile(app, pictures.file(path));
        });
    }

    private static void pickLocalFile(PaintActivity app, File dir, String ext, String title) {
        List<File> matches = new ArrayList<>();
        File[] files = dir.listFiles();
        if (files != null) {
            Arrays.sort(files, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
            for (File f : files) {
                if (f.isFile() && f.getName().toLowerCase(Locale.ROOT).endsWith(ext)) {
                    matches.add(f);
                }
            }
        }
        if (matches.isEmpty()) {
            app.showDialog(new AlertDialog.Builder(app)
                    .setTitle(title)
                    .setMessage("No " + ext + " files found in " + dir.getName() + "/.")
                    .setPositiveButton("Browse files\u2026", (d, w) -> app.pickCustomShapeFile())
                    .setNegativeButton("Close", null));
            return;
        }
        String[] labels = new String[matches.size() + 1];
        for (int i = 0; i < matches.size(); i++) labels[i] = matches.get(i).getName();
        labels[matches.size()] = "Browse other folders\u2026";
        app.showDialog(new AlertDialog.Builder(app)
                .setTitle(title)
                .setItems(labels, (d, which) -> {
                    if (which == matches.size()) app.pickCustomShapeFile();
                    else importFile(app, matches.get(which));
                })
                .setNegativeButton("Cancel", null));
    }

    /** Imports a file from local storage (PNG, GIF, SVG, .zip, or .snstk). */
    static void importFile(PaintActivity app, File file) {
        if (file == null || !file.exists()) {
            app.message("File not found");
            return;
        }
        String name = file.getName();
        String lower = name.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".snstk")) {
            importSnstkAsync(app, stripExt(name), () -> new FileInputStream(file));
        } else if (lower.endsWith(".zip")) {
            importZipAsync(app, () -> new FileInputStream(file));
        } else if (lower.endsWith(".svg")) {
            importSvgAsync(app, stripExt(name), () -> CustomShapeLibrary.decodeSvgFile(file));
        } else {
            importImageAsync(app, stripExt(name), () -> CustomShapeLibrary.decodeImageFile(file));
        }
    }

    /** Handles a file URI picked via Android's document picker. */
    static void handlePickedUri(PaintActivity app, Uri uri) {
        String name = displayName(app, uri);
        String lower = name.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".snstk")) {
            importSnstkAsync(app, stripExt(name), () -> app.getContentResolver().openInputStream(uri));
        } else if (lower.endsWith(".zip")) {
            importZipAsync(app, () -> app.getContentResolver().openInputStream(uri));
        } else if (lower.endsWith(".svg")) {
            importSvgAsync(app, stripExt(name), () -> CustomShapeLibrary.decodeSvgUri(app, uri));
        } else {
            importImageAsync(app, stripExt(name), () -> CustomShapeLibrary.decodeImageUri(app, uri));
        }
    }

    private interface StreamSupplier { InputStream open() throws IOException; }
    private interface RasterSupplier { CustomShape.Raster load() throws IOException; }
    private interface SvgSupplier { SvgCodec.ParsedSvg load() throws IOException; }

    private static void importSvgAsync(PaintActivity app, String baseName, SvgSupplier loader) {
        app.message("Reading SVG\u2026");
        WORKER.execute(() -> {
            SvgCodec.ParsedSvg svg = null;
            try { svg = loader.load(); } catch (IOException | RuntimeException ignored) { }
            SvgCodec.ParsedSvg result = svg;
            app.runOnUiThread(() -> {
                if (app.destroyed) return;
                if (result == null || result.pathData == null || result.pathData.isEmpty()) {
                    app.message("Could not parse SVG vector paths");
                    return;
                }
                showSvgPreviewDialog(app, result, baseName);
            });
        });
    }

    private static void importImageAsync(PaintActivity app, String baseName, RasterSupplier loader) {
        app.message("Loading image\u2026");
        WORKER.execute(() -> {
            CustomShape.Raster raster = null;
            try { raster = loader.load(); } catch (IOException | RuntimeException | OutOfMemoryError ignored) { }
            CustomShape.Raster result = raster;
            app.runOnUiThread(() -> {
                if (app.destroyed) return;
                if (result == null) {
                    app.message("Could not decode image (PNG, GIF, or SVG expected)");
                    return;
                }
                showAddPreviewDialog(app, result, baseName, !result.hadTransparency);
            });
        });
    }

    private static void importZipAsync(PaintActivity app, StreamSupplier opener) {
        app.message("Importing shape pack\u2026");
        WORKER.execute(() -> {
            int added = -1;
            String err = null;
            try (InputStream in = opener.open()) {
                if (in != null) added = app.customShapes.importZip(in);
            } catch (IOException e) {
                err = e.getMessage();
            }
            int count = added;
            String error = err;
            app.runOnUiThread(() -> {
                if (app.destroyed) return;
                if (count < 0) {
                    app.message(error != null ? error : "Could not import shape pack");
                } else if (count == 0) {
                    app.message("All shapes in this pack are already imported");
                } else {
                    app.message("Imported " + count + (count == 1 ? " custom shape" : " custom shapes"));
                    app.showToolSettings();
                }
            });
        });
    }

    private static void importSnstkAsync(PaintActivity app, String packName, StreamSupplier opener) {
        app.message("Reading Supernote stickers\u2026");
        WORKER.execute(() -> {
            List<SnstkCodec.StickerEntry> entries = null;
            try (InputStream in = opener.open()) {
                if (in != null) entries = SnstkCodec.decode(in);
            } catch (IOException | RuntimeException ignored) { }
            List<SnstkCodec.StickerEntry> decoded = entries;
            app.runOnUiThread(() -> {
                if (app.destroyed) return;
                if (decoded == null || decoded.isEmpty()) {
                    app.message("No stickers found in this .snstk file");
                    return;
                }
                if (decoded.size() == 1) {
                    SnstkCodec.StickerEntry only = decoded.get(0);
                    showAddPreviewDialog(app, only.raster, only.name, false);
                } else {
                    showSnstkBatchPicker(app, packName, decoded);
                }
            });
        });
    }

    /** Multi-sticker selector for Supernote .snstk packs, placing all imported stickers into one named group tab. */
    private static void showSnstkBatchPicker(PaintActivity app, String packName,
                                             List<SnstkCodec.StickerEntry> entries) {
        int pad = app.dp(14);
        LinearLayout content = new LinearLayout(app);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(pad, app.dp(8), pad, app.dp(4));

        TextView summary = SettingsForm.hintText(app, entries.size() + " stickers found. Group tab name:");
        content.addView(summary);

        EditText groupInput = new EditText(app);
        groupInput.setSingleLine(true);
        groupInput.setHint("Group tab name");
        groupInput.setText(packName != null && !packName.trim().isEmpty() ? packName.trim() : "Stickers");
        content.addView(groupInput, new LinearLayout.LayoutParams(-1, -2));

        EditText filterInput = new EditText(app);
        filterInput.setSingleLine(true);
        filterInput.setHint("Filter stickers by name\u2026");
        content.addView(filterInput, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout controls = new LinearLayout(app);
        controls.setGravity(Gravity.CENTER_VERTICAL);
        Button selectAll = new Button(app);
        selectAll.setText("Select visible");
        Button selectNone = new Button(app);
        selectNone.setText("Clear");
        controls.addView(selectAll, new LinearLayout.LayoutParams(0, app.dp(40), 1f));
        controls.addView(selectNone, new LinearLayout.LayoutParams(0, app.dp(40), 1f));
        content.addView(controls);

        CheckBox asVector = new CheckBox(app);
        asVector.setText("Convert monochrome stickers to smooth Bézier vectors");
        asVector.setChecked(true);
        content.addView(asVector);

        boolean[] checked = new boolean[entries.size()];
        if (entries.size() <= 24) Arrays.fill(checked, true);

        LinearLayout listLayout = new LinearLayout(app);
        listLayout.setOrientation(LinearLayout.VERTICAL);
        ScrollView listScroll = new ScrollView(app);
        listScroll.addView(listLayout);
        content.addView(listScroll, new LinearLayout.LayoutParams(-1, app.dp(270)));

        Runnable[] rebuild = {null};
        rebuild[0] = () -> {
            listLayout.removeAllViews();
            String q = filterInput.getText().toString().trim().toLowerCase(Locale.ROOT);
            int shown = 0;
            for (int i = 0; i < entries.size(); i++) {
                SnstkCodec.StickerEntry e = entries.get(i);
                if (!q.isEmpty() && !e.name.toLowerCase(Locale.ROOT).contains(q)) continue;
                shown++;
                final int idx = i;
                LinearLayout row = new LinearLayout(app);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(app.dp(2), app.dp(3), app.dp(2), app.dp(3));

                CheckBox cb = new CheckBox(app);
                cb.setChecked(checked[idx]);
                cb.setOnCheckedChangeListener((b, isChecked) -> checked[idx] = isChecked);
                row.addView(cb);

                ImageView thumb = new ImageView(app);
                thumb.setScaleType(ImageView.ScaleType.FIT_CENTER);
                Bitmap bmp = CustomShapeLibrary.rasterToPreviewBitmap(e.raster, 48, false);
                if (bmp != null) thumb.setImageBitmap(bmp);
                LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(app.dp(34), app.dp(34));
                tlp.setMargins(app.dp(4), 0, app.dp(8), 0);
                row.addView(thumb, tlp);

                TextView label = new TextView(app);
                label.setText(e.name);
                label.setTextColor(Color.BLACK);
                row.addView(label, new LinearLayout.LayoutParams(0, -2, 1f));

                row.setOnClickListener(v -> cb.toggle());
                listLayout.addView(row);
            }
            if (shown == 0) {
                listLayout.addView(SettingsForm.hintText(app, "No matching stickers"));
            }
        };

        selectAll.setOnClickListener(v -> {
            String q = filterInput.getText().toString().trim().toLowerCase(Locale.ROOT);
            for (int i = 0; i < entries.size(); i++) {
                if (q.isEmpty() || entries.get(i).name.toLowerCase(Locale.ROOT).contains(q)) {
                    checked[i] = true;
                }
            }
            rebuild[0].run();
        });
        selectNone.setOnClickListener(v -> {
            Arrays.fill(checked, false);
            rebuild[0].run();
        });
        filterInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) { rebuild[0].run(); }
        });
        rebuild[0].run();

        app.showDialog(new AlertDialog.Builder(app)
                .setTitle("Import " + packName)
                .setView(content)
                .setPositiveButton("Import selected", (d, w) -> {
                    List<SnstkCodec.StickerEntry> chosen = new ArrayList<>();
                    for (int i = 0; i < entries.size(); i++) {
                        if (checked[i]) chosen.add(entries.get(i));
                    }
                    if (chosen.isEmpty()) {
                        app.message("No stickers selected");
                        return;
                    }
                    String targetGroup = groupInput.getText().toString().trim();
                    if (targetGroup.isEmpty()) targetGroup = packName != null && !packName.trim().isEmpty()
                            ? packName.trim() : "Stickers";
                    final String groupName = targetGroup;
                    boolean vectorize = asVector.isChecked();
                    app.message("Tracing " + chosen.size() + " stickers\u2026");
                    WORKER.execute(() -> {
                        List<CustomShape> batch = new ArrayList<>();
                        for (SnstkCodec.StickerEntry e : chosen) {
                            CustomShape.Raster r = e.raster;
                            if (vectorize && CustomShape.recommendKind(r) == CustomShape.Kind.VECTOR) {
                                String pathData = CustomShape.traceVectorPath(r);
                                if (pathData != null && !pathData.isEmpty()) {
                                    float asp = (float) r.width / Math.max(1, r.height);
                                    batch.add(CustomShape.vectorPath(
                                            CustomShapeLibrary.newId(), e.name, groupName, asp, pathData));
                                    continue;
                                }
                            }
                            batch.add(CustomShape.stamp(CustomShapeLibrary.newId(), e.name, groupName,
                                    r.width, r.height, r.tones, r.alpha));
                        }
                        boolean ok = false;
                        try {
                            app.customShapes.addAll(batch);
                            ok = true;
                        } catch (IOException ignored) { }
                        boolean saved = ok;
                        int count = batch.size();
                        app.runOnUiThread(() -> {
                            if (app.destroyed) return;
                            if (saved) {
                                if (!batch.isEmpty()) {
                                    app.activeCustomShape = batch.get(0);
                                    app.prefs.setShapeChosen();
                                    app.toolbar.refreshToolSelection();
                                }
                                app.message("Imported " + count + (count == 1 ? " sticker" : " stickers")
                                        + " into \"" + groupName + "\"");
                                app.showToolSettings();
                            } else {
                                app.message("Could not save imported stickers");
                            }
                        });
                    });
                })
                .setNegativeButton("Cancel", null));
    }

    /** Export dialog: Monopainter .zip (with groups), Portable SVG/PNG .zip, or Supernote .snstk. */
    static void showExportDialog(PaintActivity app) {
        showExportDialog(app, null);
    }

    /** Export dialog with optional pre-selected shape IDs (from bulk Select mode). */
    static void showExportDialog(PaintActivity app, Set<String> preselectedIds) {
        List<CustomShape> all = app.customShapes.all();
        if (all.isEmpty()) {
            app.message("No custom shapes to export");
            return;
        }
        boolean hasPreselection = preselectedIds != null && !preselectedIds.isEmpty();

        int pad = app.dp(16);
        LinearLayout content = new LinearLayout(app);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(pad, app.dp(8), pad, app.dp(8));

        TextView fmtLabel = SettingsForm.hintText(app, "Export format:");
        content.addView(fmtLabel);

        RadioGroup fmtGroup = new RadioGroup(app);
        RadioButton rbZip = new RadioButton(app);
        rbZip.setId(View.generateViewId());
        rbZip.setText("Monopainter pack (.zip) \u2014 lossless with groups for Manta \u2194 Nomad");
        RadioButton rbPortable = new RadioButton(app);
        rbPortable.setId(View.generateViewId());
        rbPortable.setText("Portable SVG & PNG (.zip) \u2014 for Inkscape, Illustrator & other apps");
        RadioButton rbSnstk = new RadioButton(app);
        rbSnstk.setId(View.generateViewId());
        rbSnstk.setText("Supernote stickers (.snstk) \u2014 saved to EXPORT/");
        fmtGroup.addView(rbZip);
        fmtGroup.addView(rbPortable);
        fmtGroup.addView(rbSnstk);
        fmtGroup.check(rbZip.getId());
        content.addView(fmtGroup);

        String stamp = new SimpleDateFormat("yyyyMMdd", Locale.US).format(new Date());
        EditText fileInput = new EditText(app);
        fileInput.setSingleLine(true);
        fileInput.setText("Monopainter_Shapes_" + stamp);
        fileInput.setHint("File name");
        content.addView(fileInput, new LinearLayout.LayoutParams(-1, -2));

        CheckBox exportAllBox = new CheckBox(app);
        exportAllBox.setText("Export ALL custom shapes (" + all.size() + " shapes across "
                + app.customShapes.groups().size() + (app.customShapes.groups().size() == 1 ? " group)" : " groups)"));
        exportAllBox.setChecked(!hasPreselection);
        content.addView(exportAllBox);

        boolean[] selected = new boolean[all.size()];
        for (int i = 0; i < all.size(); i++) {
            selected[i] = !hasPreselection || preselectedIds.contains(all.get(i).id);
        }

        LinearLayout checklist = new LinearLayout(app);
        checklist.setOrientation(LinearLayout.VERTICAL);
        checklist.setVisibility(hasPreselection ? View.VISIBLE : View.GONE);
        if (all.size() <= 120) {
            for (int i = 0; i < all.size(); i++) {
                final int idx = i;
                CustomShape s = all.get(i);
                CheckBox cb = new CheckBox(app);
                cb.setText("[" + s.group + "] " + s.name
                        + (s.kind == CustomShape.Kind.VECTOR ? " (Vector)" : " (Stamp)"));
                cb.setChecked(selected[i]);
                cb.setOnCheckedChangeListener((b, c) -> selected[idx] = c);
                checklist.addView(cb);
            }
        } else {
            int selCount = 0;
            for (boolean b : selected) if (b) selCount++;
            checklist.addView(SettingsForm.hintText(app,
                    selCount + " selected shapes will be exported. Use Select mode in the Custom tab to pick specific shapes."));
        }
        content.addView(checklist);
        exportAllBox.setOnCheckedChangeListener((b, c) -> checklist.setVisibility(c ? View.GONE : View.VISIBLE));

        ScrollView scroll = new ScrollView(app);
        scroll.addView(content);
        app.showDialog(new AlertDialog.Builder(app)
                .setTitle("Export custom shapes")
                .setView(scroll)
                .setPositiveButton("Export", (d, w) -> {
                    List<CustomShape> chosen = new ArrayList<>();
                    if (exportAllBox.isChecked()) {
                        chosen.addAll(all);
                    } else {
                        for (int i = 0; i < all.size(); i++) if (selected[i]) chosen.add(all.get(i));
                    }
                    if (chosen.isEmpty()) {
                        app.message("Select at least one shape to export");
                        return;
                    }
                    int checkedId = fmtGroup.getCheckedRadioButtonId();
                    boolean asSnstk = checkedId == rbSnstk.getId();
                    boolean asPortable = checkedId == rbPortable.getId();
                    String rawName = fileInput.getText().toString().trim();
                    if (rawName.isEmpty()) rawName = "Monopainter_Shapes_" + stamp;
                    rawName = rawName.replaceAll("[\\\\/:*?\"<>|]", "_");
                    String ext = asSnstk ? ".snstk" : ".zip";
                    if (!rawName.toLowerCase(Locale.ROOT).endsWith(ext)) rawName += ext;

                    File dir = asSnstk ? CustomShapeLibrary.snstkDir() : CustomShapeLibrary.zipExportDir(app);
                    File target = new File(dir, rawName);
                    app.message("Exporting " + chosen.size() + " shapes\u2026");
                    WORKER.execute(() -> {
                        boolean ok = false;
                        try (FileOutputStream fos = new FileOutputStream(target)) {
                            if (asSnstk) app.customShapes.exportSnstk(chosen, fos);
                            else if (asPortable) app.customShapes.exportPortableZip(chosen, fos);
                            else app.customShapes.exportZip(chosen, fos);
                            ok = true;
                        } catch (IOException ignored) { }
                        boolean saved = ok;
                        app.runOnUiThread(() -> {
                            if (app.destroyed) return;
                            if (saved) {
                                app.message("Exported to " + dir.getName() + "/" + target.getName());
                            } else {
                                app.message("Export failed (check storage permissions)");
                            }
                        });
                    });
                })
                .setNegativeButton("Cancel", null));
    }

    /** Long-press menu to rename, move to group, or delete a single custom shape. */
    static void showManageDialog(PaintActivity app, CustomShape shape, Runnable onChanged) {
        String[] actions = {"Rename", "Move to group\u2026", "Delete"};
        app.showDialog(new AlertDialog.Builder(app)
                .setTitle(shape.name)
                .setItems(actions, (d, which) -> {
                    if (which == 0) {
                        EditText input = new EditText(app);
                        input.setSingleLine(true);
                        input.setText(shape.name);
                        app.showDialog(new AlertDialog.Builder(app)
                                .setTitle("Rename shape")
                                .setView(input)
                                .setPositiveButton("Rename", (d2, w2) -> {
                                    String next = input.getText().toString().trim();
                                    if (!next.isEmpty() && app.customShapes.rename(shape.id, next)) {
                                        if (onChanged != null) onChanged.run();
                                    }
                                })
                                .setNegativeButton("Cancel", null));
                    } else if (which == 1) {
                        showMoveToGroupDialog(app, Collections.singleton(shape.id), onChanged);
                    } else {
                        app.showDialog(new AlertDialog.Builder(app)
                                .setTitle("Delete \"" + shape.name + "\"?")
                                .setPositiveButton("Delete", (d2, w2) -> {
                                    if (app.activeCustomShape != null && app.activeCustomShape.id.equals(shape.id)) {
                                        app.activeCustomShape = null;
                                    }
                                    app.customShapes.delete(shape.id);
                                    app.toolbar.refreshToolSelection();
                                    if (onChanged != null) onChanged.run();
                                })
                                .setNegativeButton("Cancel", null));
                    }
                })
                .setNegativeButton("Cancel", null));
    }

    /** Moves one or more custom shapes into an existing or newly created group. */
    static void showMoveToGroupDialog(PaintActivity app, Set<String> ids, Runnable onChanged) {
        if (ids == null || ids.isEmpty()) return;
        List<String> groups = app.customShapes.groups();
        String[] labels = new String[groups.size() + 1];
        for (int i = 0; i < groups.size(); i++) labels[i] = groups.get(i);
        labels[groups.size()] = "+ New group\u2026";
        app.showDialog(new AlertDialog.Builder(app)
                .setTitle("Move " + ids.size() + (ids.size() == 1 ? " shape" : " shapes") + " to group")
                .setItems(labels, (d, which) -> {
                    if (which < groups.size()) {
                        int moved = app.customShapes.moveToGroup(ids, groups.get(which));
                        app.message(moved > 0 ? "Moved to \"" + groups.get(which) + "\"" : "Already in that group");
                        if (onChanged != null) onChanged.run();
                    } else {
                        EditText input = new EditText(app);
                        input.setSingleLine(true);
                        input.setHint("New group name");
                        app.showDialog(new AlertDialog.Builder(app)
                                .setTitle("New group")
                                .setView(input)
                                .setPositiveButton("Move", (d2, w2) -> {
                                    String g = input.getText().toString().trim();
                                    if (!g.isEmpty()) {
                                        app.customShapes.moveToGroup(ids, g);
                                        app.message("Moved to \"" + g + "\"");
                                        if (onChanged != null) onChanged.run();
                                    }
                                })
                                .setNegativeButton("Cancel", null));
                    }
                })
                .setNegativeButton("Cancel", null));
    }

    /** Long-press menu on a group tab to rename or delete the entire group. */
    static void showGroupManageDialog(PaintActivity app, String groupName, Runnable onChanged) {
        int count = app.customShapes.countInGroup(groupName);
        String[] actions = {"Rename group", "Delete group (" + count + (count == 1 ? " shape)" : " shapes)")};
        app.showDialog(new AlertDialog.Builder(app)
                .setTitle("Group: " + groupName)
                .setItems(actions, (d, which) -> {
                    if (which == 0) {
                        EditText input = new EditText(app);
                        input.setSingleLine(true);
                        input.setText(groupName);
                        app.showDialog(new AlertDialog.Builder(app)
                                .setTitle("Rename group")
                                .setView(input)
                                .setPositiveButton("Rename", (d2, w2) -> {
                                    String next = input.getText().toString().trim();
                                    if (!next.isEmpty() && app.customShapes.renameGroup(groupName, next)) {
                                        app.message("Renamed group to \"" + next + "\"");
                                        if (onChanged != null) onChanged.run();
                                    }
                                })
                                .setNegativeButton("Cancel", null));
                    } else {
                        app.showDialog(new AlertDialog.Builder(app)
                                .setTitle("Delete \"" + groupName + "\"?")
                                .setMessage("This will permanently delete all " + count
                                        + (count == 1 ? " shape" : " shapes") + " in this group.")
                                .setPositiveButton("Delete all", (d2, w2) -> {
                                    if (app.activeCustomShape != null
                                            && CustomShape.normalizeGroup(app.activeCustomShape.group).equals(groupName)) {
                                        app.activeCustomShape = null;
                                    }
                                    app.customShapes.deleteGroup(groupName);
                                    app.toolbar.refreshToolSelection();
                                    app.message("Deleted group \"" + groupName + "\"");
                                    if (onChanged != null) onChanged.run();
                                })
                                .setNegativeButton("Cancel", null));
                    }
                })
                .setNegativeButton("Cancel", null));
    }

    private static String displayName(PaintActivity app, Uri uri) {
        try (Cursor c = app.getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME},
                null, null, null)) {
            if (c != null && c.moveToFirst()) {
                String n = c.getString(0);
                if (n != null && !n.trim().isEmpty()) return n.trim();
            }
        } catch (RuntimeException ignored) { }
        String last = uri.getLastPathSegment();
        return last != null ? last : "Shape";
    }

    private static String stripExt(String name) {
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }
}
