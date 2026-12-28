package io.github.mpdairy.monopaint;

import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.Locale;

/**
 * High-contrast e-ink numeric keypad dialog for entering an exact brush size (px)
 * or nib rotation angle (0–180°), launched by tapping the upper-right readout in
 * {@link BrushSizeOverlay}.
 */
final class BrushValueKeypadDialog {
    private BrushValueKeypadDialog() { }

    static void showSize(PaintActivity app, BrushSizeGesture.Target target,
                         ToolSettings current, NotePenProfile noteProfile,
                         boolean technicalPencil, boolean technicalFineliner) {
        if (current == null || target == BrushSizeGesture.Target.NONE) return;

        final int minPx;
        final int maxPx;
        final int initialPx;
        if (noteProfile != null && noteProfile.hasWidthControls()) {
            int[] steps = NotePenProfile.allowedSteps(noteProfile.kind);
            minPx = noteStepPx(noteProfile, 0);
            maxPx = noteStepPx(noteProfile, steps.length - 1);
            initialPx = current.maximum;
        } else if (technicalPencil) {
            minPx = BrushCatalog.TECH_WIDTHS_PX[0];
            maxPx = BrushCatalog.TECH_WIDTHS_PX[BrushCatalog.TECH_WIDTHS_PX.length - 1];
            initialPx = current.maximum;
        } else if (technicalFineliner) {
            minPx = BrushCatalog.FINELINER_WIDTHS_PX[0];
            maxPx = BrushCatalog.FINELINER_WIDTHS_PX[BrushCatalog.FINELINER_WIDTHS_PX.length - 1];
            initialPx = current.maximum;
        } else {
            int limit = ToolSettings.sizeLimit(current.head);
            switch (target) {
                case MINIMUM:
                    minPx = 1;
                    maxPx = current.maximum;
                    initialPx = current.minimum;
                    break;
                case MAXIMUM:
                    minPx = Math.max(2, current.minimum);
                    maxPx = limit;
                    initialPx = current.maximum;
                    break;
                case SINGLE_WIDTH:
                default:
                    minPx = 2;
                    maxPx = limit;
                    initialPx = current.maximum;
                    break;
            }
        }

        String title = target == BrushSizeGesture.Target.MINIMUM ? "Minimum size"
                : target == BrushSizeGesture.Target.MAXIMUM ? "Maximum size" : "Brush size";
        String rangeHint = String.format(Locale.US, "Enter %d–%d px", minPx, maxPx);

        showKeypad(app, title, rangeHint, " px", initialPx, minPx, maxPx,
                noteProfile != null && noteProfile.hasWidthControls()
                        ? px -> {
                            int step = nearestNoteStep(noteProfile, px);
                            int[] steps = NotePenProfile.allowedSteps(noteProfile.kind);
                            return String.format(Locale.US, "Snaps to %s mm (%d px)",
                                    NotePenProfile.formatMm(steps[step]), noteStepPx(noteProfile, step));
                        }
                        : technicalPencil
                        ? px -> {
                            int idx = BrushCatalog.technicalWidthIndex(px);
                            return String.format(Locale.US, "Snaps to %s mm (%d px)",
                                    NotePenProfile.formatMm(BrushCatalog.TECH_WIDTHS_TENTHS[idx]),
                                    BrushCatalog.TECH_WIDTHS_PX[idx]);
                        }
                        : technicalFineliner
                        ? px -> {
                            int idx = BrushCatalog.finelinerWidthIndex(px);
                            return String.format(Locale.US, "Snaps to %s \u00B7 %s mm (%d px)",
                                    BrushCatalog.FINELINER_CODES[idx],
                                    BrushCatalog.FINELINER_MM[idx],
                                    BrushCatalog.FINELINER_WIDTHS_PX[idx]);
                        }
                        : null,
                enteredPx -> {
                    int commitVal = enteredPx;
                    if (noteProfile != null && noteProfile.hasWidthControls()) {
                        commitVal = nearestNoteStep(noteProfile, enteredPx);
                    } else if (technicalPencil) {
                        commitVal = BrushCatalog.technicalWidthIndex(enteredPx);
                    } else if (technicalFineliner) {
                        commitVal = BrushCatalog.finelinerWidthIndex(enteredPx);
                    }
                    app.commitBrushSizeAdjustment(target, commitVal, true, current.angle, false);
                });
    }

    static void showAngle(PaintActivity app, BrushSizeGesture.Target target, int currentAngle) {
        int clamped = BrushSizeGesture.clamp(currentAngle, 0, 180);
        showKeypad(app, "Nib angle", "Enter 0–180\u00B0", "\u00B0", clamped, 0, 180, null,
                enteredAngle -> app.commitBrushSizeAdjustment(
                        target == BrushSizeGesture.Target.NONE ? BrushSizeGesture.Target.MINIMUM : target,
                        0, false, enteredAngle, true));
    }

    private static int noteStepPx(NotePenProfile profile, int stepIndex) {
        NotePenProfile copy = profile.copy();
        copy.setActiveStepIndex(stepIndex);
        return copy.toToolSettings().maximum;
    }

    private static int nearestNoteStep(NotePenProfile profile, int px) {
        int[] steps = NotePenProfile.allowedSteps(profile.kind);
        int best = 0;
        int bestDist = Math.abs(noteStepPx(profile, 0) - px);
        for (int i = 1; i < steps.length; i++) {
            int d = Math.abs(noteStepPx(profile, i) - px);
            if (d < bestDist) {
                best = i;
                bestDist = d;
            }
        }
        return best;
    }

    private interface HintFormatter {
        String format(int value);
    }

    private interface IntConsumer {
        void accept(int value);
    }

    private static void showKeypad(PaintActivity app, String titleText, String rangeHint, String unitSuffix,
                                   int initialValue, int minValue, int maxValue,
                                   HintFormatter dynamicHint, IntConsumer onApply) {
        boolean large = app.prefs.largeSettingsText();
        int pad = app.dp(14);
        int gap = app.dp(6);

        LinearLayout root = new LinearLayout(app);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.WHITE);
        root.setPadding(pad, pad, pad, pad);

        TextView title = new TextView(app);
        title.setText(titleText);
        title.setTextColor(Color.BLACK);
        title.setTypeface(null, Typeface.BOLD);
        title.setTextSize(large ? 20 : 18);
        root.addView(title);

        TextView subtitle = new TextView(app);
        subtitle.setText(rangeHint);
        subtitle.setTextColor(0xff444444);
        subtitle.setTextSize(large ? 15 : 14);
        subtitle.setPadding(0, app.dp(2), 0, app.dp(10));
        root.addView(subtitle);

        TextView readout = new TextView(app);
        readout.setTextColor(Color.BLACK);
        readout.setTypeface(null, Typeface.BOLD);
        readout.setTextSize(large ? 30 : 26);
        readout.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        readout.setPadding(app.dp(12), app.dp(10), app.dp(12), app.dp(10));
        readout.setBackground(Ui.outline(Color.WHITE, app.dp(2), Color.BLACK, app.dp(6)));
        LinearLayout.LayoutParams readoutParams = new LinearLayout.LayoutParams(-1, -2);
        readoutParams.bottomMargin = app.dp(10);
        root.addView(readout, readoutParams);

        final StringBuilder digits = new StringBuilder(Integer.toString(initialValue));
        final boolean[] replaceOnFirstDigit = {true};

        final Button applyBtn = actionButton(app, "Apply", true, large);
        final Button cancelBtn = actionButton(app, "Cancel", false, large);

        Runnable refresh = () -> {
            String raw = digits.toString();
            if (raw.isEmpty()) {
                readout.setText("—" + unitSuffix);
                subtitle.setText(rangeHint);
                subtitle.setTextColor(0xff444444);
                Ui.setDimmed(applyBtn, false, 0.35f);
                return;
            }
            int parsed;
            try {
                parsed = Integer.parseInt(raw);
            } catch (NumberFormatException overflow) {
                parsed = Integer.MAX_VALUE;
            }
            readout.setText(raw + unitSuffix);
            boolean valid = parsed >= minValue && parsed <= maxValue;
            Ui.setDimmed(applyBtn, valid, 0.35f);
            if (!valid) {
                subtitle.setText("Out of range · " + rangeHint);
                subtitle.setTextColor(Color.BLACK);
            } else if (dynamicHint != null) {
                subtitle.setText(dynamicHint.format(parsed));
                subtitle.setTextColor(0xff444444);
            } else {
                subtitle.setText(rangeHint);
                subtitle.setTextColor(0xff444444);
            }
        };

        String[][] rows = {
                {"1", "2", "3"},
                {"4", "5", "6"},
                {"7", "8", "9"},
                {"Clear", "0", "\u232B"}
        };
        int maxDigits = Math.max(3, Integer.toString(maxValue).length());
        int keyHeight = app.dp(large ? 58 : 52);

        for (String[] rowKeys : rows) {
            LinearLayout row = new LinearLayout(app);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(-1, -2);
            rowParams.bottomMargin = gap;
            for (int c = 0; c < rowKeys.length; c++) {
                final String key = rowKeys[c];
                Button btn = new Button(app);
                btn.setText(key);
                btn.setAllCaps(false);
                btn.setTextColor(Color.BLACK);
                btn.setTypeface(null, Typeface.BOLD);
                btn.setTextSize(key.length() > 1 ? (large ? 16 : 14) : (large ? 22 : 20));
                btn.setBackground(Ui.outline(Color.WHITE, app.dp(1), Color.BLACK, app.dp(6)));
                btn.setStateListAnimator(null);
                btn.setMinWidth(0);
                btn.setMinimumWidth(0);
                btn.setPadding(0, 0, 0, 0);
                btn.setContentDescription("Clear".equals(key) ? "Clear"
                        : "\u232B".equals(key) ? "Backspace" : "Digit " + key);
                btn.setOnClickListener(v -> {
                    if ("Clear".equals(key)) {
                        digits.setLength(0);
                        replaceOnFirstDigit[0] = false;
                    } else if ("\u232B".equals(key)) {
                        replaceOnFirstDigit[0] = false;
                        if (digits.length() > 0) digits.deleteCharAt(digits.length() - 1);
                    } else {
                        if (replaceOnFirstDigit[0]) {
                            digits.setLength(0);
                            replaceOnFirstDigit[0] = false;
                        }
                        if (digits.length() == 1 && digits.charAt(0) == '0') {
                            digits.setLength(0);
                        }
                        if (digits.length() < maxDigits) {
                            digits.append(key);
                        }
                    }
                    refresh.run();
                });
                LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(0, keyHeight, 1);
                if (c > 0) bp.leftMargin = gap;
                row.addView(btn, bp);
            }
            root.addView(row, rowParams);
        }

        LinearLayout actions = new LinearLayout(app);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams actionsParams = new LinearLayout.LayoutParams(-1, -2);
        actionsParams.topMargin = app.dp(4);
        LinearLayout.LayoutParams cancelParams = new LinearLayout.LayoutParams(0, app.dp(48), 1);
        cancelParams.rightMargin = gap;
        actions.addView(cancelBtn, cancelParams);
        actions.addView(applyBtn, new LinearLayout.LayoutParams(0, app.dp(48), 1));
        root.addView(actions, actionsParams);

        AlertDialog dialog = new AlertDialog.Builder(app).setView(root).create();
        cancelBtn.setOnClickListener(v -> dialog.dismiss());
        applyBtn.setOnClickListener(v -> {
            if (digits.length() == 0) return;
            try {
                int parsed = Integer.parseInt(digits.toString());
                if (parsed < minValue || parsed > maxValue) return;
                dialog.dismiss();
                onApply.accept(parsed);
            } catch (NumberFormatException ignored) { }
        });

        refresh.run();
        dialog.show();
        app.orientDialog(dialog, large ? 380 : 340);
    }

    private static Button actionButton(PaintActivity app, String label, boolean primary, boolean large) {
        Button b = new Button(app);
        b.setText(label);
        b.setAllCaps(false);
        b.setTypeface(null, Typeface.BOLD);
        b.setTextSize(large ? 17 : 15);
        b.setTextColor(primary ? Color.WHITE : Color.BLACK);
        b.setBackground(Ui.outline(primary ? Color.BLACK : Color.WHITE, app.dp(primary ? 2 : 1), Color.BLACK, app.dp(6)));
        b.setStateListAnimator(null);
        b.setContentDescription(label);
        return b;
    }
}
