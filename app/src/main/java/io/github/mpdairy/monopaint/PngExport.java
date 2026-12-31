package io.github.mpdairy.monopaint;

import android.app.AlertDialog;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.UriPermission;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.SystemClock;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Exports the current page (as PNG or PDF) or all pages (as a streaming multi-page PDF or a
 * level-0 ZIP archive of numbered PNGs) in smooth calibrated grayscale or 1-bit screen dots.
 */
final class PngExport {
    static final String FOLDER = Environment.DIRECTORY_PICTURES + "/" + BuildConfig.LIBRARY_FOLDER;
    static final String DOC_FOLDER = Environment.DIRECTORY_DOCUMENTS + "/" + BuildConfig.LIBRARY_FOLDER;
    static final String SUPERNOTE_FOLDER = "EXPORT/" + BuildConfig.LIBRARY_FOLDER;

    enum Format {
        PNG(".png", "image/png", "PNG"),
        PDF(".pdf", "application/pdf", "PDF"),
        ZIP(".zip", "application/zip", "ZIP");

        final String extension, mimeType, label;
        Format(String extension, String mimeType, String label) {
            this.extension = extension; this.mimeType = mimeType; this.label = label;
        }
    }

    private static final class CancelledException extends IOException {
        CancelledException() { super("Export canceled"); }
    }

    // One queue so overlapping exports never interleave writes to the same names.
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();
    private final PaintActivity app;
    private final DrawingBook.Snapshot book;
    private final int rotation;
    /**
     * The chosen SAF folder, else a folder written as plain files ({@link #SUPERNOTE_FOLDER}),
     * else null for MediaStore; {@link #folder} is its display name for UI and messages.
     */
    private Uri tree;
    private File directory;
    private String folder;
    /** The size of dithered pages, or null for smooth grays at each page's native size. */
    private ExportSize dotSize;
    /** Whether to include visible page guide grids in the exported image/PDF (always false for hidden grids). */
    private boolean includeGuide;

    private PngExport(PaintActivity app, DrawingBook.Snapshot book, int rotation) {
        this.app = app; this.book = book; this.rotation = rotation;
        String saved = app.prefs.exportFolder();
        useFolder(saved.isEmpty() ? null : Uri.parse(saved));
    }

    /** Opens the Export Drawing dialog for the current book snapshot. */
    static void show(PaintActivity app, DrawingBook.Snapshot book, String drawingName) {
        new PngExport(app, book, app.appRotation).ask(drawingName.isEmpty() ? "painting" : DrawingFiles.name(drawingName));
    }

    private int dp(float value) { return Ui.dp(app, value); }

    private void ask(String defaultName) {
        boolean multiPage = book.count() > 1;
        LinearLayout content = new LinearLayout(app);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(20), dp(12), dp(20), dp(12));

        // 1. Pages scope (only shown when the drawing has multiple pages)
        RadioGroup scope = new RadioGroup(app);
        scope.setOrientation(LinearLayout.HORIZONTAL);
        RadioButton current = new RadioButton(app);
        current.setId(View.generateViewId());
        current.setText("This page (" + (book.index + 1) + ")");
        Tooltips.set(current, "export.this_page");
        RadioButton all = new RadioButton(app);
        all.setId(View.generateViewId());
        all.setText("All " + book.count() + " pages");
        Tooltips.set(all, "export.all_pages");
        LinearLayout.LayoutParams half = new LinearLayout.LayoutParams(0, -2, 1f);
        scope.addView(current, half);
        scope.addView(all, new LinearLayout.LayoutParams(0, -2, 1f));
        scope.check(current.getId());
        if (multiPage) {
            sectionHeader(content, "Pages", false);
            content.addView(scope);
            divider(content);
        }

        // 2. Format selector (PNG / PDF for single page; PDF / ZIP for all pages)
        sectionHeader(content, "Format", false);
        RadioGroup formatGroup = new RadioGroup(app);
        formatGroup.setOrientation(LinearLayout.HORIZONTAL);
        RadioButton formatFirst = new RadioButton(app);
        formatFirst.setId(View.generateViewId());
        RadioButton formatSecond = new RadioButton(app);
        formatSecond.setId(View.generateViewId());
        formatGroup.addView(formatFirst, new LinearLayout.LayoutParams(0, -2, 1f));
        formatGroup.addView(formatSecond, new LinearLayout.LayoutParams(0, -2, 1f));
        content.addView(formatGroup);
        TextView formatHint = SettingsForm.hintText(app, "");
        formatHint.setPadding(0, dp(2), 0, 0);
        content.addView(formatHint);

        // Remember format independently for single-page vs all-pages while the dialog is open.
        final Format[] singleFormat = {"pdf".equals(app.prefs.exportSingleFormat()) ? Format.PDF : Format.PNG};
        final Format[] allFormat = {"zip".equals(app.prefs.exportAllFormat()) ? Format.ZIP : Format.PDF};
        final boolean[] updatingFormat = {false};

        divider(content);

        // 3. File name input with clear label and live extension badge
        sectionHeader(content, "File name", false);
        TextView nameHint = SettingsForm.hintText(app, "Type the file name below (the extension is added automatically):");
        nameHint.setPadding(0, 0, 0, dp(6));
        content.addView(nameHint);

        LinearLayout nameRow = new LinearLayout(app);
        nameRow.setOrientation(LinearLayout.HORIZONTAL);
        nameRow.setGravity(Gravity.CENTER_VERTICAL);
        String pageName = multiPage ? ExportNaming.pageBase(defaultName, book.index) : defaultName;
        EditText name = new EditText(app);
        name.setSingleLine(true);
        name.setText(pageName);
        name.setHint("Enter file name");
        name.setContentDescription("File name");
        name.setSelection(name.length());
        name.setBackground(Ui.outline(dp(1), Color.BLACK, dp(4)));
        name.setPadding(dp(10), dp(8), dp(10), dp(8));
        Tooltips.set(name, "export.name");
        TextView extBadge = new TextView(app);
        extBadge.setTextColor(Color.BLACK);
        extBadge.setTypeface(Typeface.DEFAULT_BOLD);
        extBadge.setPadding(dp(8), 0, 0, 0);
        nameRow.addView(name, new LinearLayout.LayoutParams(0, -2, 1f));
        nameRow.addView(extBadge, new LinearLayout.LayoutParams(-2, -2));
        content.addView(nameRow);

        divider(content);

        // 4. Appearance (smooth grayscale vs. 1-bit e-ink dot pattern)
        sectionHeader(content, "Appearance", false);
        CheckBox dots = new CheckBox(app);
        dots.setText("Use e-ink dot pattern (for Supernote viewing)");
        dots.setChecked(app.prefs.exportDithered());
        Tooltips.set(dots, "export.dithered");
        content.addView(dots);
        TextView dotsHint = SettingsForm.hintText(app,
                "Off: smooth grayscale (best for sharing, printing, or editing). "
                        + "On: 1-bit black & white screen dots (best for viewing 1:1 on Supernote).");
        dotsHint.setPadding(dp(4), dp(2), 0, dp(4));
        content.addView(dotsHint);

        // Target size controls for dithered export
        int[] page = upright(book.activePage.width, book.activePage.height);
        LinearLayout ditherOptions = new LinearLayout(app);
        ditherOptions.setOrientation(LinearLayout.VERTICAL);
        ditherOptions.setPadding(dp(16), dp(4), 0, 0);
        TextView sizeLabel = SettingsForm.hintText(app, "Dot pattern resolution:");
        sizeLabel.setTypeface(Typeface.DEFAULT_BOLD);
        ditherOptions.addView(sizeLabel);

        RadioGroup sizes = new RadioGroup(app);
        RadioButton pageSize = sizeChoice(sizes, "page", "Page size", page);
        for (Device device : Device.SUPERNOTES) {
            if (!java.util.Arrays.equals(preset(device.name).of(page[0], page[1]), page)) {
                sizeChoice(sizes, device.name, device.name + " screen", page);
            }
        }
        RadioButton custom = new RadioButton(app);
        custom.setText("Custom size");
        Tooltips.set(custom, "export.size_custom");
        custom.setId(View.generateViewId());
        sizes.addView(custom);
        ditherOptions.addView(sizes);

        LinearLayout customRow = new LinearLayout(app);
        customRow.setGravity(Gravity.CENTER_VERTICAL);
        customRow.setPadding(dp(12), dp(4), 0, dp(4));
        EditText wide = sizeField("Width"), high = sizeField("Height");
        Tooltips.set(wide, "export.size_custom");
        Tooltips.set(high, "export.size_custom");
        TextView by = new TextView(app);
        by.setText(" × ");
        by.setTextColor(Color.BLACK);
        customRow.addView(wide);
        customRow.addView(by);
        customRow.addView(high);
        ditherOptions.addView(customRow);
        content.addView(ditherOptions);

        String savedSize = app.prefs.exportSize();
        String customWidth = savedSize.startsWith("custom:") ? savedSize.substring(7) : Integer.toString(page[0]);
        sizes.check(savedSize.startsWith("custom:") ? custom.getId() : pageSize.getId());
        for (int i = 0; i < sizes.getChildCount(); i++) {
            if (savedSize.equals(sizes.getChildAt(i).getTag())) sizes.check(sizes.getChildAt(i).getId());
        }
        boolean[] syncing = {false};
        linkSides(wide, high, syncing, typed -> ExportSize.width(typed, page[0]).of(page[0], page[1])[1]);
        linkSides(high, wide, syncing, typed -> ExportSize.height(typed, page[1]).of(page[0], page[1])[0]);
        wide.setText(customWidth);

        Runnable showSizes = () -> {
            ditherOptions.setVisibility(dots.isChecked() ? View.VISIBLE : View.GONE);
            customRow.setVisibility(dots.isChecked() && custom.isChecked() ? View.VISIBLE : View.GONE);
        };
        showSizes.run();
        dots.setOnCheckedChangeListener((box, checked) -> showSizes.run());
        sizes.setOnCheckedChangeListener((group, id) -> showSizes.run());

        boolean activeGuideVisible = book.activePage.guide != null && book.activePage.guide.visible;
        CheckBox guideBox = new CheckBox(app);
        guideBox.setText("Include visible guide grid");
        guideBox.setChecked(false);
        Tooltips.set(guideBox, "export.include_guide");
        if (activeGuideVisible || multiPage) {
            content.addView(guideBox);
            guideBox.setVisibility(activeGuideVisible ? View.VISIBLE : View.GONE);
        }

        divider(content);

        // 5. Destination folder + live file path preview
        sectionHeader(content, "Destination", false);
        LinearLayout destRow = new LinearLayout(app);
        destRow.setOrientation(LinearLayout.HORIZONTAL);
        destRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView where = SettingsForm.hintText(app, "");
        Button change = new Button(app);
        change.setText("Change…");
        Tooltips.set(change, "export.change_folder");
        LinearLayout.LayoutParams whereLp = new LinearLayout.LayoutParams(0, -2, 1f);
        whereLp.rightMargin = dp(8);
        destRow.addView(where, whereLp);
        destRow.addView(change, new LinearLayout.LayoutParams(-2, -2));
        content.addView(destRow);

        Runnable describe = () -> {
            boolean every = multiPage && all.isChecked();
            if (activeGuideVisible || multiPage) {
                guideBox.setVisibility(activeGuideVisible || every ? View.VISIBLE : View.GONE);
                if (guideBox.getVisibility() != View.VISIBLE) guideBox.setChecked(false);
            }
            Format fmt = every ? allFormat[0] : singleFormat[0];
            String base = ExportNaming.stripExtension(name.getText().toString());
            String displayBase = base.isEmpty() ? "<name>" : base;
            extBadge.setText(fmt.extension);
            where.setText("Saves to " + displayFolder(fmt) + "/" + displayBase + fmt.extension);
            if (fmt == Format.PDF) {
                formatHint.setText(every
                        ? "Single multi-page PDF — fastest, smallest, and opens directly on Supernote."
                        : "Single-page PDF document — opens directly on Supernote and any PDF viewer.");
            } else if (fmt == Format.ZIP) {
                formatHint.setText("One ZIP file containing " + book.count() + " numbered PNG images ("
                        + ExportNaming.numberedPng(displayBase, 0) + " … "
                        + ExportNaming.numberedPng(displayBase, book.count() - 1) + ").");
            } else {
                formatHint.setText("Standard lossless PNG image file.");
            }
        };

        Runnable syncFormatRadios = () -> {
            updatingFormat[0] = true;
            try {
                boolean every = multiPage && all.isChecked();
                if (every) {
                    formatFirst.setText("PDF (.pdf)");
                    Tooltips.set(formatFirst, "export.format_pdf");
                    formatSecond.setText("ZIP of PNGs (.zip)");
                    Tooltips.set(formatSecond, "export.format_zip");
                    formatGroup.check(allFormat[0] == Format.ZIP ? formatSecond.getId() : formatFirst.getId());
                } else {
                    formatFirst.setText("PNG (.png)");
                    Tooltips.set(formatFirst, "export.format_png");
                    formatSecond.setText("PDF (.pdf)");
                    Tooltips.set(formatSecond, "export.format_pdf");
                    formatGroup.check(singleFormat[0] == Format.PDF ? formatSecond.getId() : formatFirst.getId());
                }
            } finally {
                updatingFormat[0] = false;
            }
            describe.run();
        };

        formatGroup.setOnCheckedChangeListener((group, checkedId) -> {
            if (updatingFormat[0]) return;
            boolean every = multiPage && all.isChecked();
            if (every) {
                allFormat[0] = (checkedId == formatSecond.getId()) ? Format.ZIP : Format.PDF;
            } else {
                singleFormat[0] = (checkedId == formatSecond.getId()) ? Format.PDF : Format.PNG;
            }
            describe.run();
        });

        scope.setOnCheckedChangeListener((group, id) -> {
            String unedited = all.isChecked() ? pageName : defaultName;
            if (name.getText().toString().equals(unedited)) {
                name.setText(all.isChecked() ? defaultName : pageName);
                name.setSelection(name.length());
            }
            syncFormatRadios.run();
        });

        name.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable s) { describe.run(); }
        });

        syncFormatRadios.run();

        change.setOnClickListener(v -> app.pickFolder(picked -> {
            app.prefs.setExportFolder(picked.toString());
            useFolder(picked);
            describe.run();
        }));

        SettingsForm.style(content, app.prefs.largeSettingsText());
        SettingsScroller scroll = new SettingsScroller(app, content);
        AlertDialog dialog = new AlertDialog.Builder(app)
                .setTitle("Export painting")
                .setView(scroll)
                .setPositiveButton("Export", null)
                .setNegativeButton("Cancel", null)
                .create();
        dialog.show();
        app.compactDialog(dialog, 520);

        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String base = ExportNaming.stripExtension(name.getText().toString());
            if (!ExportNaming.validBase(base)) {
                name.setError("Use 1–100 characters without / or \\ or a leading .");
                return;
            }
            String sizeKey = "page";
            dotSize = null;
            if (dots.isChecked() && custom.isChecked()) {
                int width = number(wide);
                dotSize = width > 0 ? ExportSize.width(width, page[0]) : null;
                int[] size = dotSize == null ? null : dotSize.of(page[0], page[1]);
                if (size == null || !ToneDocument.validSize(size[0], size[1])) {
                    wide.setError("Use 1 to 4096 pixels a side, at most " + ToneDocument.MAX_PIXELS / 1000000 + " million in all");
                    return;
                }
                sizeKey = "custom:" + width;
            } else if (dots.isChecked()) {
                View chosen = sizes.findViewById(sizes.getCheckedRadioButtonId());
                sizeKey = (String)chosen.getTag();
                dotSize = preset(sizeKey);
            }
            boolean every = multiPage && all.isChecked();
            includeGuide = guideBox.getVisibility() == View.VISIBLE && guideBox.isChecked();
            Format fmt = every ? allFormat[0] : singleFormat[0];
            dialog.dismiss();
            app.prefs.setExportDithered(dots.isChecked());
            if (dots.isChecked()) app.prefs.setExportSize(sizeKey);
            if (every) app.prefs.setExportAllFormat(fmt == Format.ZIP ? "zip" : "pdf");
            else app.prefs.setExportSingleFormat(fmt == Format.PDF ? "pdf" : "png");
            int first = every ? 0 : book.index;
            int last = every ? book.count() - 1 : book.index;
            confirmAndExport(base, fmt, first, last);
        });
    }

    private void sectionHeader(LinearLayout parent, String title, boolean topSpace) {
        TextView heading = new TextView(app);
        heading.setText(title);
        heading.setTextColor(Color.BLACK);
        heading.setTypeface(Typeface.DEFAULT_BOLD);
        heading.setPadding(0, topSpace ? dp(10) : dp(2), 0, dp(4));
        parent.addView(heading);
    }

    private void divider(LinearLayout parent) {
        View line = new View(app);
        line.setBackgroundColor(0xFFCCCCCC);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, Math.max(1, dp(1)));
        lp.topMargin = dp(10);
        lp.bottomMargin = dp(8);
        parent.addView(line, lp);
    }

    /** The page's own size, or filling the screen of the Supernote with that name. */
    private static ExportSize preset(String key) {
        for (Device device : Device.SUPERNOTES)
            if (device.name.equals(key)) return ExportSize.screen(device.panelWidth, device.panelHeight);
        return ExportSize.PAGE;
    }

    /** A preset option labeled with the current page's size, tagged with its saved key. */
    private RadioButton sizeChoice(RadioGroup group, String key, String label, int[] page) {
        int[] pixels = preset(key).of(page[0], page[1]);
        RadioButton choice = new RadioButton(app);
        choice.setId(View.generateViewId());
        choice.setText(label + ", " + pixels[0] + " × " + pixels[1]);
        choice.setTag(key);
        Tooltips.set(choice, "export.size_preset");
        group.addView(choice);
        return choice;
    }

    private EditText sizeField(String hint) {
        EditText field = new EditText(app);
        field.setSingleLine(true);
        field.setInputType(InputType.TYPE_CLASS_NUMBER);
        field.setHint(hint);
        field.setContentDescription(hint);
        field.setEms(4);
        field.setBackground(Ui.outline(dp(1), Color.BLACK, dp(4)));
        field.setPadding(dp(8), dp(6), dp(8), dp(6));
        return field;
    }

    /** Typing in {@code from} sets {@code to} to the matching side. */
    private static void linkSides(EditText from, EditText to, boolean[] syncing, java.util.function.IntUnaryOperator other) {
        from.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable s) {
                int typed = number(from);
                if (syncing[0] || typed <= 0) return;
                syncing[0] = true;
                to.setText(Integer.toString(other.applyAsInt(typed)));
                to.setError(null);
                syncing[0] = false;
            }
        });
    }

    private static int number(EditText field) {
        try { return Integer.parseInt(field.getText().toString().trim()); }
        catch (NumberFormatException none) { return 0; }
    }

    /** A page's size as exported, turned like the app. */
    private int[] upright(int width, int height) {
        return rotation % 2 == 0 ? new int[]{width, height} : new int[]{height, width};
    }

    static String base(String name) { return ExportNaming.stripExtension(name); }
    static boolean validName(String base) { return ExportNaming.validBase(base); }
    static String numbered(String base, int page) { return ExportNaming.numberedPng(base, page); }
    static String pageBase(String base, int page) { return ExportNaming.pageBase(base, page); }

    /** Checks if the output file already exists; if so, offers Overwrite or Keep Both. */
    private void confirmAndExport(String base, Format format, int first, int last) {
        String desiredFile = base + format.extension;
        WORKER.execute(() -> {
            boolean conflict;
            String alternateFile = desiredFile;
            try {
                conflict = exists(desiredFile, format);
                if (conflict) {
                    alternateFile = ExportNaming.uniqueFileName(base, format.extension, candidate -> {
                        try { return exists(candidate, format); }
                        catch (IOException | RuntimeException ignored) { return false; }
                    });
                }
            } catch (RuntimeException | IOException error) {
                finishMessage("Export failed: " + error.getMessage());
                return;
            }
            boolean hasConflict = conflict;
            String keepBothFile = alternateFile;
            app.runOnUiThread(() -> {
                if (app.isDestroyed()) return;
                if (!hasConflict) {
                    runExport(desiredFile, base, format, first, last);
                    return;
                }
                app.showDialog(new AlertDialog.Builder(app)
                        .setTitle("File already exists")
                        .setMessage("“" + desiredFile + "” already exists in " + displayFolder(format)
                                + ".\n\nOverwrite the existing file, or keep both by saving as “" + keepBothFile + "”?")
                        .setPositiveButton("Overwrite", (d, w) -> runExport(desiredFile, base, format, first, last))
                        .setNeutralButton("Keep Both", (d, w) -> runExport(keepBothFile, base, format, first, last))
                        .setNegativeButton("Cancel", null));
            });
        });
    }

    /** Shows a progress dialog with ETA and Cancel, then runs the streaming export on {@link #WORKER}. */
    private void runExport(String fileName, String innerBase, Format format, int first, int last) {
        int total = last - first + 1;
        AtomicBoolean cancelled = new AtomicBoolean(false);

        LinearLayout box = new LinearLayout(app);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(22), dp(16), dp(22), dp(10));

        TextView statusView = new TextView(app);
        statusView.setTextColor(Color.BLACK);
        statusView.setText(total == 1 ? "Exporting " + fileName + "…" : "Exporting page 1 of " + total + "…");
        box.addView(statusView);

        ProgressBar bar = new ProgressBar(app, null, android.R.attr.progressBarStyleHorizontal);
        bar.setIndeterminate(total == 1);
        bar.setMax(total);
        bar.setProgress(0);
        LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(-1, -2);
        barLp.topMargin = dp(12);
        barLp.bottomMargin = dp(8);
        box.addView(bar, barLp);

        TextView etaView = SettingsForm.hintText(app, total > 1 ? "Estimating time remaining…" : "Preparing " + format.label + "…");
        box.addView(etaView);

        SettingsForm.style(box, app.prefs.largeSettingsText());
        AlertDialog progressDialog = new AlertDialog.Builder(app)
                .setTitle("Exporting " + format.label)
                .setView(box)
                .setCancelable(false)
                .setNegativeButton("Cancel", null)
                .create();
        progressDialog.show();
        app.compactDialog(progressDialog, 460);

        Button cancelButton = progressDialog.getButton(AlertDialog.BUTTON_NEGATIVE);
        cancelButton.setOnClickListener(v -> {
            if (cancelled.compareAndSet(false, true)) {
                cancelButton.setEnabled(false);
                statusView.setText("Canceling export…");
                etaView.setText("Cleaning up partial file…");
            }
        });

        long startMs = SystemClock.elapsedRealtime();
        ProgressCallback progress = (completed, totalPages, phaseText) -> app.runOnUiThread(() -> {
            if (app.isDestroyed() || !progressDialog.isShowing() || cancelled.get()) return;
            if (phaseText != null) {
                statusView.setText(phaseText);
            } else if (totalPages > 1) {
                int next = Math.min(completed + 1, totalPages);
                statusView.setText(completed < totalPages
                        ? "Exporting page " + next + " of " + totalPages + "…"
                        : "Finalizing " + format.label + "…");
            }
            if (totalPages > 1) {
                bar.setProgress(completed);
                String eta = ExportNaming.formatEta(SystemClock.elapsedRealtime() - startMs, completed, totalPages);
                if (!eta.isEmpty()) etaView.setText(eta);
                else if (completed >= totalPages) etaView.setText("Writing final file…");
            }
        });

        WORKER.execute(() -> {
            try {
                writeToDestination(fileName, format, output -> {
                    switch (format) {
                        case PNG:
                            writeSinglePng(output, first, fileName, cancelled);
                            break;
                        case PDF:
                            writePdf(output, first, last, cancelled, progress);
                            break;
                        case ZIP:
                            writeZip(output, innerBase, first, last, cancelled, progress);
                            break;
                    }
                });
                dismissAndMessage(progressDialog, "Exported " + displayFolder(format) + "/" + fileName);
            } catch (CancelledException stop) {
                dismissAndMessage(progressDialog, "Export canceled");
            } catch (RuntimeException | IOException error) {
                android.util.Log.e(ProbeActivity.TAG, "Drawing export failed", error);
                dismissAndMessage(progressDialog, "Export failed: " + error.getMessage());
            }
        });
    }

    private interface StreamWriter {
        void write(OutputStream output) throws IOException;
    }

    private interface ProgressCallback {
        void onProgress(int completed, int total, String phaseText);
    }

    private void dismissAndMessage(AlertDialog dialog, String text) {
        app.runOnUiThread(() -> {
            if (!app.isDestroyed()) {
                if (dialog.isShowing()) dialog.dismiss();
                app.message(text);
            }
        });
    }

    private void finishMessage(String text) {
        app.runOnUiThread(() -> { if (!app.isDestroyed()) app.message(text); });
    }

    private Bitmap renderPageBitmap(int index) throws IOException {
        ToneDocument page = book.page(index);
        boolean drawGuide = includeGuide && page.guide().visible;
        Bitmap image;
        if (dotSize != null) {
            int[] upright = upright(page.width, page.height);
            int[] turned = dotSize.of(upright[0], upright[1]);
            int[] size = upright(turned[0], turned[1]); // back to the page's own orientation
            if (!ToneDocument.validSize(size[0], size[1])) {
                throw new IOException("Page " + (index + 1) + " is too large at that size");
            }
            image = ViewportBitmap.dithered(page, size[0], size[1], drawGuide);
        } else {
            int[] pixels = page.exportPixels(true);
            if (drawGuide) DrawingGuideRenderer.applyToExportPixels(page, pixels, true);
            image = Bitmap.createBitmap(pixels, page.width, page.height, Bitmap.Config.ARGB_8888);
        }
        Bitmap upright = PageOverview.turned(image, rotation);
        if (upright != image) image.recycle();
        return upright;
    }

    private void writeSinglePng(OutputStream output, int index, String fileName, AtomicBoolean cancelled) throws IOException {
        if (cancelled.get()) throw new CancelledException();
        Bitmap upright = renderPageBitmap(index);
        try {
            if (cancelled.get()) throw new CancelledException();
            encodePng(upright, output, fileName);
        } finally {
            upright.recycle();
        }
    }

    private void writePdf(OutputStream output, int first, int last, AtomicBoolean cancelled, ProgressCallback progress) throws IOException {
        int total = last - first + 1;
        StreamingPdfWriter pdf = new StreamingPdfWriter(output);
        for (int i = first; i <= last; i++) {
            if (cancelled.get()) throw new CancelledException();
            if (dotSize != null) {
                Bitmap upright = renderPageBitmap(i);
                int w = upright.getWidth(), h = upright.getHeight();
                int[] pixels = new int[w * h];
                try {
                    upright.getPixels(pixels, 0, w, 0, 0, w, h);
                } finally {
                    upright.recycle();
                }
                if (cancelled.get()) throw new CancelledException();
                byte[] packed = StreamingPdfWriter.packMonoBits(pixels, w, h);
                pixels = null;
                pdf.addMonoPage(w, h, packed);
            } else {
                ToneDocument page = book.page(i);
                int[] outSize = upright(page.width, page.height);
                byte[] gray;
                if (includeGuide && page.guide().visible) {
                    Bitmap upright = renderPageBitmap(i);
                    int w = upright.getWidth(), h = upright.getHeight();
                    int[] pixels = new int[w * h];
                    try { upright.getPixels(pixels, 0, w, 0, 0, w, h); }
                    finally { upright.recycle(); }
                    gray = new byte[w * h];
                    for (int k = 0; k < pixels.length; k++) gray[k] = (byte) (pixels[k] & 0xff);
                } else {
                    gray = StreamingPdfWriter.extractCalibratedGray(page, rotation);
                }
                if (cancelled.get()) throw new CancelledException();
                pdf.addGrayPage(outSize[0], outSize[1], gray);
            }
            progress.onProgress(i - first + 1, total, null);
        }
        if (cancelled.get()) throw new CancelledException();
        progress.onProgress(total, total, "Finalizing PDF…");
        pdf.finish();
    }

    private void writeZip(OutputStream output, String innerBase, int first, int last, AtomicBoolean cancelled, ProgressCallback progress) throws IOException {
        int total = last - first + 1;
        ZipOutputStream zip = new ZipOutputStream(new BufferedOutputStream(output, 32768));
        // PNGs are already zlib-compressed; level 0 streams without wasting CPU re-compressing them.
        zip.setLevel(Deflater.NO_COMPRESSION);
        for (int i = first; i <= last; i++) {
            if (cancelled.get()) throw new CancelledException();
            String entryName = ExportNaming.numberedPng(innerBase, i);
            Bitmap upright = renderPageBitmap(i);
            try {
                if (cancelled.get()) throw new CancelledException();
                zip.putNextEntry(new ZipEntry(entryName));
                encodePng(upright, zip, entryName);
                zip.closeEntry();
            } finally {
                upright.recycle();
            }
            progress.onProgress(i - first + 1, total, null);
        }
        if (cancelled.get()) throw new CancelledException();
        progress.onProgress(total, total, "Finalizing ZIP…");
        zip.finish();
        zip.flush();
    }

    private static void encodePng(Bitmap image, OutputStream output, String file) throws IOException {
        if (!image.compress(Bitmap.CompressFormat.PNG, 100, output)) {
            throw new IOException("Could not encode " + file);
        }
    }

    // Storage: a chosen SAF folder, Supernote's EXPORT folder as plain files, shared MediaStore,
    // or app-private external files before Android 10.

    private String displayFolder(Format format) {
        if (tree != null || directory != null || Build.VERSION.SDK_INT < 29) return folder;
        return format == Format.PNG ? FOLDER : DOC_FOLDER;
    }

    /** Uses a chosen folder while the app still has access to it; otherwise the default folder. */
    private void useFolder(Uri chosen) {
        tree = null;
        boolean supernote = Device.supernote() && DrawingStorage.sharedAllowed(app);
        directory = supernote ? new File(Environment.getExternalStorageDirectory(), SUPERNOTE_FOLDER) : null;
        folder = supernote ? SUPERNOTE_FOLDER : FOLDER;
        if (chosen == null) return;
        for (UriPermission permission : app.getContentResolver().getPersistedUriPermissions()) {
            if (!permission.getUri().equals(chosen) || !permission.isWritePermission()) continue;
            Uri root = DocumentsContract.buildDocumentUriUsingTree(chosen, DocumentsContract.getTreeDocumentId(chosen));
            try (Cursor cursor = app.getContentResolver().query(root,
                    new String[]{DocumentsContract.Document.COLUMN_DISPLAY_NAME}, null, null, null)) {
                if (cursor == null || !cursor.moveToFirst()) return;
                tree = chosen; directory = null; folder = cursor.getString(0);
            } catch (RuntimeException missing) { return; }
        }
    }

    private File plainFile(String file, Format format) throws IOException {
        File dir = directory != null ? directory
                : new File(app.getExternalFilesDir(format == Format.PNG ? Environment.DIRECTORY_PICTURES : Environment.DIRECTORY_DOCUMENTS),
                        BuildConfig.LIBRARY_FOLDER);
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("Cannot create export folder");
        return new File(dir, file);
    }

    private boolean exists(String file, Format format) throws IOException {
        if (tree != null) return treeFile(file) != null;
        return directory != null || Build.VERSION.SDK_INT < 29 ? plainFile(file, format).exists() : shared(file, format) != null;
    }

    private void writeToDestination(String file, Format format, StreamWriter writer) throws IOException {
        if (tree != null) {
            writeTree(file, format, writer);
        } else if (directory != null || Build.VERSION.SDK_INT < 29) {
            writePlainAtomic(plainFile(file, format), writer);
        } else {
            writeShared(file, format, writer);
        }
    }

    /** Writes to a sibling temp file first so canceling or failing never corrupts an existing export. */
    private static void writePlainAtomic(File target, StreamWriter writer) throws IOException {
        File temp = new File(target.getParentFile(), "." + target.getName() + ".tmp");
        try {
            try (OutputStream output = new FileOutputStream(temp)) {
                writer.write(output);
                output.flush();
            }
            if (target.exists() && !target.delete()) {
                throw new IOException("Could not replace " + target.getName());
            }
            if (!temp.renameTo(target)) {
                throw new IOException("Could not finalize " + target.getName());
            }
        } catch (IOException | RuntimeException error) {
            temp.delete();
            throw error;
        }
    }

    private Uri mediaCollection(Format format) {
        if (format == Format.PNG) return MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
        return MediaStore.Files.getContentUri("external");
    }

    private String mediaRelativePath(Format format) {
        return (format == Format.PNG ? FOLDER : DOC_FOLDER) + "/";
    }

    /** This app's earlier export with that name. */
    private Uri shared(String file, Format format) {
        Uri collection = mediaCollection(format);
        try (Cursor cursor = app.getContentResolver().query(collection,
                new String[]{MediaStore.MediaColumns._ID},
                MediaStore.MediaColumns.RELATIVE_PATH + "=? AND " + MediaStore.MediaColumns.DISPLAY_NAME + "=?",
                new String[]{mediaRelativePath(format), file}, null)) {
            if (cursor == null || !cursor.moveToFirst()) return null;
            return Uri.withAppendedPath(collection, Long.toString(cursor.getLong(0)));
        }
    }

    private void writeShared(String file, Format format, StreamWriter writer) throws IOException {
        ContentResolver resolver = app.getContentResolver();
        Uri collection = mediaCollection(format);
        Uri uri = shared(file, format);
        boolean created = uri == null;
        if (created) {
            ContentValues values = new ContentValues();
            values.put(MediaStore.MediaColumns.DISPLAY_NAME, file);
            values.put(MediaStore.MediaColumns.MIME_TYPE, format.mimeType);
            values.put(MediaStore.MediaColumns.RELATIVE_PATH, mediaRelativePath(format));
            values.put(MediaStore.MediaColumns.IS_PENDING, 1);
            uri = resolver.insert(collection, values);
            if (uri == null) throw new IOException("Cannot create " + file);
        }
        try (OutputStream output = resolver.openOutputStream(uri, "wt")) {
            if (output == null) throw new IOException("Cannot write " + file);
            writer.write(output);
            output.flush();
        } catch (IOException | RuntimeException error) {
            if (created) resolver.delete(uri, null, null);
            throw error;
        }
        if (created) {
            ContentValues values = new ContentValues();
            values.put(MediaStore.MediaColumns.IS_PENDING, 0);
            resolver.update(uri, values, null, null);
        }
    }

    /** The chosen SAF folder's file with that name, if any. */
    private Uri treeFile(String file) {
        String parent = DocumentsContract.getTreeDocumentId(tree);
        try (Cursor cursor = app.getContentResolver().query(DocumentsContract.buildChildDocumentsUriUsingTree(tree, parent),
                new String[]{DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME},
                null, null, null)) {
            while (cursor != null && cursor.moveToNext()) {
                if (file.equals(cursor.getString(1))) {
                    return DocumentsContract.buildDocumentUriUsingTree(tree, cursor.getString(0));
                }
            }
        }
        return null;
    }

    private void writeTree(String file, Format format, StreamWriter writer) throws IOException {
        ContentResolver resolver = app.getContentResolver();
        Uri uri = treeFile(file);
        boolean created = uri == null;
        if (created) {
            Uri parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree));
            uri = DocumentsContract.createDocument(resolver, parent, format.mimeType, file);
            if (uri == null) throw new IOException("Cannot create " + file);
        }
        try (OutputStream output = resolver.openOutputStream(uri, "wt")) {
            if (output == null) throw new IOException("Cannot write " + file);
            writer.write(output);
            output.flush();
        } catch (IOException | RuntimeException error) {
            if (created) {
                try { DocumentsContract.deleteDocument(resolver, uri); } catch (IOException | RuntimeException ignored) { }
            }
            throw error;
        }
    }
}
