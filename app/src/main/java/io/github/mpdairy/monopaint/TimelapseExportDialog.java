package io.github.mpdairy.monopaint;

import android.app.AlertDialog;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.UriPermission;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.SystemClock;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import android.text.Editable;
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
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * UI dialogs for starting a timelapse recording (choosing modes 1–4) and exporting the finished
 * recording to an H.264 MP4 video. Guarantees that all internal scratch files are deleted after
 * export completes or if the user cancels/discards the recording.
 */
final class TimelapseExportDialog {
    static final String VIDEO_FOLDER = Environment.DIRECTORY_MOVIES + "/" + BuildConfig.LIBRARY_FOLDER;
    static final String SUPERNOTE_FOLDER = PngExport.SUPERNOTE_FOLDER;
    private static final String MIME_MP4 = "video/mp4";

    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "MonoPaint-TimelapseExport");
        t.setDaemon(true);
        return t;
    });

    private final PaintActivity app;
    private final TimelapseRecorder.Session session;
    private Uri tree;
    private File directory;
    private String folder;

    private TimelapseExportDialog(PaintActivity app, TimelapseRecorder.Session session) {
        this.app = app;
        this.session = session;
        String saved = app.prefs.exportFolder();
        useFolder(saved.isEmpty() ? null : Uri.parse(saved));
    }

    /** Shows the "Record Timelapse" start dialog allowing the user to pick Options 1–4. */
    static void showStart(PaintActivity app) {
        LinearLayout content = new LinearLayout(app);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(Ui.dp(app, 20), Ui.dp(app, 12), Ui.dp(app, 20), Ui.dp(app, 12));

        sectionHeader(app, content, "Timelapse type", false);
        RadioGroup modeGroup = new RadioGroup(app);
        modeGroup.setOrientation(LinearLayout.VERTICAL);
        TimelapsePlan.Mode savedMode = app.prefs.timelapseMode();
        TimelapsePlan.Mode[] modes = TimelapsePlan.Mode.values();
        RadioButton[] modeButtons = new RadioButton[modes.length];
        for (int i = 0; i < modes.length; i++) {
            RadioButton rb = new RadioButton(app);
            rb.setId(View.generateViewId());
            rb.setText((i + 1) + ". " + modes[i].label);
            rb.setTag(modes[i]);
            Tooltips.set(rb, "timelapse.mode");
            modeGroup.addView(rb);
            modeButtons[i] = rb;
            if (modes[i] == savedMode) modeGroup.check(rb.getId());
        }
        content.addView(modeGroup);

        TextView modeHint = SettingsForm.hintText(app, savedMode.description);
        modeHint.setPadding(Ui.dp(app, 4), Ui.dp(app, 4), 0, Ui.dp(app, 6));
        content.addView(modeHint);

        divider(app, content);

        CheckBox dots = new CheckBox(app);
        dots.setText("Use e-ink dot pattern (instead of smooth grayscale)");
        dots.setChecked(app.prefs.timelapseDithered());
        Tooltips.set(dots, "timelapse.dithered");
        content.addView(dots);

        TextView dotsHint = SettingsForm.hintText(app,
                "Off (recommended): smooth grayscale video for phones and monitors. "
                        + "On: 1-bit e-ink dot pattern.");
        dotsHint.setPadding(Ui.dp(app, 4), Ui.dp(app, 2), 0, Ui.dp(app, 4));
        content.addView(dotsHint);

        Runnable syncMode = () -> {
            View checked = modeGroup.findViewById(modeGroup.getCheckedRadioButtonId());
            TimelapsePlan.Mode selected = checked != null ? (TimelapsePlan.Mode) checked.getTag() : TimelapsePlan.Mode.CANVAS_ONLY;
            modeHint.setText(selected.description);
            boolean showDots = selected != TimelapsePlan.Mode.FULL_UI;
            dots.setVisibility(showDots ? View.VISIBLE : View.GONE);
            dotsHint.setVisibility(showDots ? View.VISIBLE : View.GONE);
        };
        syncMode.run();
        modeGroup.setOnCheckedChangeListener((g, id) -> syncMode.run());

        SettingsForm.style(content, app.prefs.largeSettingsText());
        SettingsScroller scroll = new SettingsScroller(app, content);
        AlertDialog dialog = new AlertDialog.Builder(app)
                .setTitle("Record timelapse")
                .setView(scroll)
                .setPositiveButton("Start Recording", (d, w) -> {
                    View checked = modeGroup.findViewById(modeGroup.getCheckedRadioButtonId());
                    TimelapsePlan.Mode selected = checked != null ? (TimelapsePlan.Mode) checked.getTag() : TimelapsePlan.Mode.CANVAS_ONLY;
                    app.prefs.setTimelapseMode(selected);
                    app.prefs.setTimelapseDithered(dots.isChecked());
                    app.startTimelapse(selected, dots.isChecked());
                })
                .setNegativeButton("Cancel", null)
                .create();
        dialog.show();
        app.compactDialog(dialog, 520);
    }

    /** Shows the Export Timelapse dialog for a stopped recording session. */
    static void showExport(PaintActivity app, TimelapseRecorder.Session session, String drawingName) {
        if (session == null || session.frames.isEmpty()) {
            if (session != null) session.cleanup();
            app.message("No timelapse frames were captured");
            return;
        }
        String base = drawingName == null || drawingName.isEmpty()
                ? "painting_timelapse"
                : DrawingFiles.name(drawingName) + "_timelapse";
        new TimelapseExportDialog(app, session).ask(base);
    }

    private int dp(float value) { return Ui.dp(app, value); }

    private void ask(String defaultBase) {
        int captured = session.frames.size();
        LinearLayout content = new LinearLayout(app);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(20), dp(12), dp(20), dp(12));

        TextView headerInfo = SettingsForm.hintText(app,
                "Captured " + captured + (captured == 1 ? " frame" : " frames")
                        + " (" + session.mode.label + ").");
        headerInfo.setPadding(0, 0, 0, dp(6));
        content.addView(headerInfo);

        // 1. File name
        sectionHeader(app, content, "File name", false);
        LinearLayout nameRow = new LinearLayout(app);
        nameRow.setOrientation(LinearLayout.HORIZONTAL);
        nameRow.setGravity(Gravity.CENTER_VERTICAL);
        EditText name = new EditText(app);
        name.setSingleLine(true);
        name.setText(defaultBase);
        name.setHint("Enter file name");
        name.setContentDescription("File name");
        name.setSelection(name.length());
        name.setBackground(Ui.outline(dp(1), Color.BLACK, dp(4)));
        name.setPadding(dp(10), dp(8), dp(10), dp(8));
        Tooltips.set(name, "timelapse.name");
        TextView extBadge = new TextView(app);
        extBadge.setText(".mp4");
        extBadge.setTextColor(Color.BLACK);
        extBadge.setTypeface(Typeface.DEFAULT_BOLD);
        extBadge.setPadding(dp(8), 0, 0, 0);
        nameRow.addView(name, new LinearLayout.LayoutParams(0, -2, 1f));
        nameRow.addView(extBadge, new LinearLayout.LayoutParams(-2, -2));
        content.addView(nameRow);

        divider(app, content);

        // 2. Target length / pacing
        sectionHeader(app, content, "Duration & pacing", false);
        RadioGroup durationGroup = new RadioGroup(app);
        durationGroup.setOrientation(LinearLayout.VERTICAL);
        TimelapsePlan.DurationPreset savedDuration = app.prefs.timelapseDuration();
        for (TimelapsePlan.DurationPreset preset : TimelapsePlan.DurationPreset.values()) {
            RadioButton rb = new RadioButton(app);
            rb.setId(View.generateViewId());
            rb.setText(preset.label);
            rb.setTag(preset);
            Tooltips.set(rb, "timelapse.duration");
            durationGroup.addView(rb);
            if (preset == savedDuration) durationGroup.check(rb.getId());
        }
        content.addView(durationGroup);

        // Frame rate row
        TextView fpsLabel = SettingsForm.hintText(app, "Frame rate:");
        fpsLabel.setTypeface(Typeface.DEFAULT_BOLD);
        fpsLabel.setPadding(0, dp(6), 0, dp(2));
        content.addView(fpsLabel);
        RadioGroup fpsGroup = new RadioGroup(app);
        fpsGroup.setOrientation(LinearLayout.HORIZONTAL);
        int savedFps = app.prefs.timelapseFps();
        for (int fpsOpt : TimelapsePlan.FPS_OPTIONS) {
            RadioButton rb = new RadioButton(app);
            rb.setId(View.generateViewId());
            rb.setText(fpsOpt + " fps");
            rb.setTag(fpsOpt);
            Tooltips.set(rb, "timelapse.fps");
            fpsGroup.addView(rb, new LinearLayout.LayoutParams(0, -2, 1f));
            if (fpsOpt == savedFps) fpsGroup.check(rb.getId());
        }
        content.addView(fpsGroup);

        // Final-frame hold row
        TextView holdLabel = SettingsForm.hintText(app, "Hold finished artwork at end:");
        holdLabel.setTypeface(Typeface.DEFAULT_BOLD);
        holdLabel.setPadding(0, dp(6), 0, dp(2));
        content.addView(holdLabel);
        RadioGroup holdGroup = new RadioGroup(app);
        holdGroup.setOrientation(LinearLayout.HORIZONTAL);
        int savedHold = app.prefs.timelapseHoldSeconds();
        for (int sec : TimelapsePlan.HOLD_SECONDS_OPTIONS) {
            RadioButton rb = new RadioButton(app);
            rb.setId(View.generateViewId());
            rb.setText(sec == 0 ? "Off" : sec + " s");
            rb.setTag(sec);
            Tooltips.set(rb, "timelapse.hold");
            holdGroup.addView(rb, new LinearLayout.LayoutParams(0, -2, 1f));
            if (sec == savedHold) holdGroup.check(rb.getId());
        }
        content.addView(holdGroup);

        TextView summaryView = SettingsForm.hintText(app, "");
        summaryView.setPadding(0, dp(6), 0, 0);
        content.addView(summaryView);

        divider(app, content);

        // 3. Resolution & orientation
        sectionHeader(app, content, "Resolution & orientation", false);
        RadioGroup resGroup = new RadioGroup(app);
        resGroup.setOrientation(LinearLayout.VERTICAL);
        TimelapsePlan.ResolutionPreset savedRes = app.prefs.timelapseResolution();
        RadioButton[] resButtons = new RadioButton[TimelapsePlan.ResolutionPreset.values().length];
        TimelapsePlan.ResolutionPreset[] resPresets = TimelapsePlan.ResolutionPreset.values();
        for (int i = 0; i < resPresets.length; i++) {
            RadioButton rb = new RadioButton(app);
            rb.setId(View.generateViewId());
            rb.setTag(resPresets[i]);
            Tooltips.set(rb, "timelapse.resolution");
            resGroup.addView(rb);
            resButtons[i] = rb;
            if (resPresets[i] == savedRes) resGroup.check(rb.getId());
        }
        content.addView(resGroup);

        int deltaTurns = ((app.appRotation - session.startRotation) % 4 + 4) % 4;
        CheckBox matchOrientation = new CheckBox(app);
        matchOrientation.setText("Rotate video to match current tablet orientation");
        matchOrientation.setChecked(false);
        Tooltips.set(matchOrientation, "timelapse.orientation");
        if (deltaTurns != 0) {
            content.addView(matchOrientation);
        }

        divider(app, content);

        // 4. Destination folder
        sectionHeader(app, content, "Destination", false);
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

        Runnable updatePreview = () -> {
            TimelapsePlan.DurationPreset dur = selectedDuration(durationGroup);
            int fps = selectedInt(fpsGroup, TimelapsePlan.DEFAULT_FPS);
            int hold = selectedInt(holdGroup, TimelapsePlan.DEFAULT_HOLD_SECONDS);
            summaryView.setText("Output: " + TimelapsePlan.formatSummary(captured, dur, fps, hold));

            int turns = (deltaTurns != 0 && matchOrientation.isChecked()) ? deltaTurns : 0;
            int srcW = (turns & 1) == 0 ? session.sourceWidth : session.sourceHeight;
            int srcH = (turns & 1) == 0 ? session.sourceHeight : session.sourceWidth;
            for (int i = 0; i < resPresets.length; i++) {
                int[] dims = TimelapsePlan.outputDimensions(srcW, srcH, resPresets[i]);
                resButtons[i].setText(resPresets[i].label + " (" + dims[0] + " × " + dims[1] + ")");
            }

            String base = ExportNaming.stripExtension(name.getText().toString());
            String displayBase = base.isEmpty() ? "<name>" : base;
            where.setText("Saves to " + displayFolder() + "/" + displayBase + ".mp4");
        };

        durationGroup.setOnCheckedChangeListener((g, id) -> updatePreview.run());
        fpsGroup.setOnCheckedChangeListener((g, id) -> updatePreview.run());
        holdGroup.setOnCheckedChangeListener((g, id) -> updatePreview.run());
        matchOrientation.setOnCheckedChangeListener((b, c) -> updatePreview.run());
        name.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable s) { updatePreview.run(); }
        });
        change.setOnClickListener(v -> app.pickFolder(picked -> {
            app.prefs.setExportFolder(picked.toString());
            useFolder(picked);
            updatePreview.run();
        }));

        updatePreview.run();

        SettingsForm.style(content, app.prefs.largeSettingsText());
        SettingsScroller scroll = new SettingsScroller(app, content);
        AlertDialog dialog = new AlertDialog.Builder(app)
                .setTitle("Export timelapse")
                .setView(scroll)
                .setCancelable(false)
                .setPositiveButton("Export MP4", null)
                .setNegativeButton("Discard", (d, w) -> {
                    session.cleanup();
                    app.message("Timelapse recording discarded");
                })
                .create();
        dialog.show();
        app.compactDialog(dialog, 520);

        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String base = ExportNaming.stripExtension(name.getText().toString());
            if (!ExportNaming.validBase(base)) {
                name.setError("Use 1–100 characters without / or \\ or a leading .");
                return;
            }
            TimelapsePlan.DurationPreset dur = selectedDuration(durationGroup);
            int fps = selectedInt(fpsGroup, TimelapsePlan.DEFAULT_FPS);
            int hold = selectedInt(holdGroup, TimelapsePlan.DEFAULT_HOLD_SECONDS);
            TimelapsePlan.ResolutionPreset res = selectedResolution(resGroup);
            int extraTurns = (deltaTurns != 0 && matchOrientation.isChecked()) ? deltaTurns : 0;

            app.prefs.setTimelapseDuration(dur);
            app.prefs.setTimelapseFps(fps);
            app.prefs.setTimelapseHoldSeconds(hold);
            app.prefs.setTimelapseResolution(res);

            dialog.dismiss();
            confirmAndExport(base, dur, fps, hold, res, extraTurns);
        });
    }

    private static TimelapsePlan.DurationPreset selectedDuration(RadioGroup group) {
        View v = group.findViewById(group.getCheckedRadioButtonId());
        return v != null ? (TimelapsePlan.DurationPreset) v.getTag() : TimelapsePlan.DurationPreset.FULL;
    }

    private static TimelapsePlan.ResolutionPreset selectedResolution(RadioGroup group) {
        View v = group.findViewById(group.getCheckedRadioButtonId());
        return v != null ? (TimelapsePlan.ResolutionPreset) v.getTag() : TimelapsePlan.ResolutionPreset.P1080;
    }

    private static int selectedInt(RadioGroup group, int fallback) {
        View v = group.findViewById(group.getCheckedRadioButtonId());
        return v != null && v.getTag() instanceof Integer ? (Integer) v.getTag() : fallback;
    }

    private void confirmAndExport(
            String base,
            TimelapsePlan.DurationPreset dur,
            int fps,
            int hold,
            TimelapsePlan.ResolutionPreset res,
            int extraTurns) {
        String desiredFile = base + ".mp4";
        WORKER.execute(() -> {
            boolean conflict;
            String alternateFile = desiredFile;
            try {
                conflict = exists(desiredFile);
                if (conflict) {
                    alternateFile = ExportNaming.uniqueFileName(base, ".mp4", candidate -> {
                        try { return exists(candidate); }
                        catch (IOException | RuntimeException ignored) { return false; }
                    });
                }
            } catch (RuntimeException | IOException error) {
                session.cleanup();
                finishMessage("Timelapse export failed: " + error.getMessage());
                return;
            }
            boolean hasConflict = conflict;
            String keepBothFile = alternateFile;
            app.runOnUiThread(() -> {
                if (app.isDestroyed()) {
                    session.cleanup();
                    return;
                }
                if (!hasConflict) {
                    runExport(desiredFile, dur, fps, hold, res, extraTurns);
                    return;
                }
                AlertDialog conflictDialog = new AlertDialog.Builder(app)
                        .setTitle("File already exists")
                        .setCancelable(false)
                        .setMessage("“" + desiredFile + "” already exists in " + displayFolder()
                                + ".\n\nOverwrite the existing file, or keep both by saving as “" + keepBothFile + "”?")
                        .setPositiveButton("Overwrite", (d, w) -> runExport(desiredFile, dur, fps, hold, res, extraTurns))
                        .setNeutralButton("Keep Both", (d, w) -> runExport(keepBothFile, dur, fps, hold, res, extraTurns))
                        .setNegativeButton("Discard", (d, w) -> {
                            session.cleanup();
                            app.message("Timelapse recording discarded");
                        })
                        .create();
                conflictDialog.show();
                app.compactDialog(conflictDialog, 480);
            });
        });
    }

    private void runExport(
            String fileName,
            TimelapsePlan.DurationPreset dur,
            int fps,
            int hold,
            TimelapsePlan.ResolutionPreset res,
            int extraTurns) {
        int[] selected = TimelapsePlan.selectFrameIndices(session.frames.size(), dur, fps);
        int holdFrames = TimelapsePlan.holdFrameCount(hold, fps);
        int totalFrames = selected.length + holdFrames;
        int srcW = (extraTurns & 1) == 0 ? session.sourceWidth : session.sourceHeight;
        int srcH = (extraTurns & 1) == 0 ? session.sourceHeight : session.sourceWidth;
        int[] dims = TimelapsePlan.outputDimensions(srcW, srcH, res);

        AtomicBoolean cancelled = new AtomicBoolean(false);
        LinearLayout box = new LinearLayout(app);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(22), dp(16), dp(22), dp(10));

        TextView statusView = new TextView(app);
        statusView.setTextColor(Color.BLACK);
        statusView.setText("Encoding frame 1 of " + totalFrames + "…");
        box.addView(statusView);

        ProgressBar bar = new ProgressBar(app, null, android.R.attr.progressBarStyleHorizontal);
        bar.setIndeterminate(false);
        bar.setMax(Math.max(1, totalFrames));
        bar.setProgress(0);
        LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(-1, -2);
        barLp.topMargin = dp(12);
        barLp.bottomMargin = dp(8);
        box.addView(bar, barLp);

        TextView etaView = SettingsForm.hintText(app, "Estimating time remaining…");
        box.addView(etaView);

        SettingsForm.style(box, app.prefs.largeSettingsText());
        AlertDialog progressDialog = new AlertDialog.Builder(app)
                .setTitle("Exporting timelapse MP4")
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
                etaView.setText("Cleaning up temporary files…");
            }
        });

        long startMs = SystemClock.elapsedRealtime();
        TimelapseEncoder.ProgressCallback progress = (completed, total, phaseText) -> app.runOnUiThread(() -> {
            if (app.isDestroyed() || !progressDialog.isShowing() || cancelled.get()) return;
            if (phaseText != null) {
                statusView.setText(phaseText);
            } else {
                int next = Math.min(completed + 1, total);
                statusView.setText(completed < total
                        ? "Encoding frame " + next + " of " + total + "…"
                        : "Saving MP4…");
            }
            bar.setProgress(completed);
            String eta = ExportNaming.formatEta(SystemClock.elapsedRealtime() - startMs, completed, total);
            if (!eta.isEmpty()) etaView.setText(eta);
        });

        WORKER.execute(() -> {
            File tempMp4 = new File(session.scratchDir, "export_temp.mp4");
            try {
                TimelapseEncoder.encodeMp4(
                        tempMp4,
                        session.frames,
                        selected,
                        holdFrames,
                        dims[0],
                        dims[1],
                        fps,
                        extraTurns,
                        cancelled,
                        progress);
                if (cancelled.get()) throw new TimelapseEncoder.CancelledException();
                progress.onProgress(totalFrames, totalFrames, "Saving " + fileName + "…");
                writeToDestination(fileName, output -> copyFile(tempMp4, output));
                dismissAndMessage(progressDialog, "Exported " + displayFolder() + "/" + fileName);
            } catch (TimelapseEncoder.CancelledException stop) {
                dismissAndMessage(progressDialog, "Timelapse export canceled");
            } catch (RuntimeException | IOException error) {
                android.util.Log.e(ProbeActivity.TAG, "Timelapse export failed", error);
                dismissAndMessage(progressDialog, "Timelapse export failed: " + error.getMessage());
            } finally {
                tempMp4.delete();
                // Always clear all internal scratch files after export completes, cancels, or fails.
                session.cleanup();
            }
        });
    }

    private static void copyFile(File source, OutputStream dest) throws IOException {
        byte[] buf = new byte[32768];
        try (InputStream in = new FileInputStream(source)) {
            int n;
            while ((n = in.read(buf)) >= 0) dest.write(buf, 0, n);
        }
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

    private static void sectionHeader(PaintActivity app, LinearLayout parent, String title, boolean topSpace) {
        TextView heading = new TextView(app);
        heading.setText(title);
        heading.setTextColor(Color.BLACK);
        heading.setTypeface(Typeface.DEFAULT_BOLD);
        heading.setPadding(0, topSpace ? Ui.dp(app, 10) : Ui.dp(app, 2), 0, Ui.dp(app, 4));
        parent.addView(heading);
    }

    private static void divider(PaintActivity app, LinearLayout parent) {
        View line = new View(app);
        line.setBackgroundColor(0xFFCCCCCC);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, Math.max(1, Ui.dp(app, 1)));
        lp.topMargin = Ui.dp(app, 10);
        lp.bottomMargin = Ui.dp(app, 8);
        parent.addView(line, lp);
    }

    // Storage helpers matching PngExport (SAF folder, Supernote EXPORT/, or MediaStore.Video).

    private interface StreamWriter {
        void write(OutputStream output) throws IOException;
    }

    private String displayFolder() {
        if (tree != null || directory != null || Build.VERSION.SDK_INT < 29) return folder;
        return VIDEO_FOLDER;
    }

    private void useFolder(Uri chosen) {
        tree = null;
        boolean supernote = Device.supernote() && DrawingStorage.sharedAllowed(app);
        directory = supernote ? new File(Environment.getExternalStorageDirectory(), SUPERNOTE_FOLDER) : null;
        folder = supernote ? SUPERNOTE_FOLDER : VIDEO_FOLDER;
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

    private File plainFile(String file) throws IOException {
        File dir = directory != null ? directory
                : new File(app.getExternalFilesDir(Environment.DIRECTORY_MOVIES), BuildConfig.LIBRARY_FOLDER);
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("Cannot create export folder");
        return new File(dir, file);
    }

    private boolean exists(String file) throws IOException {
        if (tree != null) return treeFile(file) != null;
        return directory != null || Build.VERSION.SDK_INT < 29 ? plainFile(file).exists() : shared(file) != null;
    }

    private void writeToDestination(String file, StreamWriter writer) throws IOException {
        if (tree != null) {
            writeTree(file, writer);
        } else if (directory != null || Build.VERSION.SDK_INT < 29) {
            File target = plainFile(file);
            writePlainAtomic(target, writer);
            // Notify Android MediaScanner so the new MP4 appears immediately over USB MTP.
            MediaScannerConnection.scanFile(app, new String[]{target.getAbsolutePath()}, new String[]{MIME_MP4}, null);
        } else {
            writeShared(file, writer);
        }
    }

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

    private Uri shared(String file) {
        Uri collection = MediaStore.Video.Media.EXTERNAL_CONTENT_URI;
        try (Cursor cursor = app.getContentResolver().query(collection,
                new String[]{MediaStore.MediaColumns._ID},
                MediaStore.MediaColumns.RELATIVE_PATH + "=? AND " + MediaStore.MediaColumns.DISPLAY_NAME + "=?",
                new String[]{VIDEO_FOLDER + "/", file}, null)) {
            if (cursor == null || !cursor.moveToFirst()) return null;
            return Uri.withAppendedPath(collection, Long.toString(cursor.getLong(0)));
        }
    }

    private void writeShared(String file, StreamWriter writer) throws IOException {
        ContentResolver resolver = app.getContentResolver();
        Uri collection = MediaStore.Video.Media.EXTERNAL_CONTENT_URI;
        Uri uri = shared(file);
        boolean created = uri == null;
        if (created) {
            ContentValues values = new ContentValues();
            values.put(MediaStore.MediaColumns.DISPLAY_NAME, file);
            values.put(MediaStore.MediaColumns.MIME_TYPE, MIME_MP4);
            values.put(MediaStore.MediaColumns.RELATIVE_PATH, VIDEO_FOLDER + "/");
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

    private void writeTree(String file, StreamWriter writer) throws IOException {
        ContentResolver resolver = app.getContentResolver();
        Uri uri = treeFile(file);
        boolean created = uri == null;
        if (created) {
            Uri parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree));
            uri = DocumentsContract.createDocument(resolver, parent, MIME_MP4, file);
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
