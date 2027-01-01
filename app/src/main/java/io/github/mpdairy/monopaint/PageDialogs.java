package io.github.mpdairy.monopaint;

import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.RadioGroup;
import android.widget.TextView;
import java.io.IOException;
import java.util.Locale;

/**
 * Dialogs for managing pages:
 * <ul>
 *   <li>{@link #showPageOverview(PaintActivity)}: thumbnail grid with drag-and-drop reordering,
 *       keypad move (before/after page X), multi-select delete, duplicate, and add pages.</li>
 *   <li>{@link #showAddPages(PaintActivity)}: add one or more blank pages before or after the
 *       current page (default: 1 page after current).</li>
 *   <li>{@link #showMovePageKeypad(PaintActivity, int, int, MoveCallback)}: numeric keypad to
 *       move a page before or after a chosen page number.</li>
 * </ul>
 */
final class PageDialogs {
    private PageDialogs() { }

    interface MoveCallback {
        void onMove(int targetIndex);
    }

    private interface IntCallback {
        void onValue(int value);
    }

    /** Opens the Pages overview dialog with reordering, multi-delete, duplicate, and add actions. */
    static void showPageOverview(PaintActivity app) {
        if (app.busy() || app.pageOverview != null) return;
        app.dismissPanels();
        app.hideGradientHint();
        app.pad.suspend();

        final DrawingBook source = app.book;
        boolean large = app.prefs.largeSettingsText();

        LinearLayout container = new LinearLayout(app);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setBackgroundColor(Color.WHITE);

        // Top action bar: Select | Move… | Duplicate | Delete
        LinearLayout actionBar = new LinearLayout(app);
        actionBar.setOrientation(LinearLayout.HORIZONTAL);
        actionBar.setGravity(Gravity.CENTER_VERTICAL);
        actionBar.setPadding(app.dp(12), app.dp(8), app.dp(12), app.dp(4));

        Button selectBtn = barButton(app, "Select", large);
        Tooltips.set(selectBtn, "page_overview.select");
        Button moveBtn = barButton(app, "Move…", large);
        Tooltips.set(moveBtn, "page_overview.move");
        Button dupBtn = barButton(app, "Duplicate", large);
        Tooltips.set(dupBtn, "page_overview.duplicate");
        Button deleteBtn = barButton(app, "Delete", large);
        Tooltips.set(deleteBtn, "page_overview.delete");

        int gap = app.dp(6);
        addBarButton(actionBar, selectBtn, 0);
        addBarButton(actionBar, moveBtn, gap);
        addBarButton(actionBar, dupBtn, gap);
        addBarButton(actionBar, deleteBtn, gap);
        container.addView(actionBar, new LinearLayout.LayoutParams(-1, -2));

        // Secondary info / selection bar
        LinearLayout infoRow = new LinearLayout(app);
        infoRow.setOrientation(LinearLayout.HORIZONTAL);
        infoRow.setGravity(Gravity.CENTER_VERTICAL);
        infoRow.setPadding(app.dp(14), app.dp(2), app.dp(14), app.dp(6));

        TextView statusText = new TextView(app);
        statusText.setTextColor(0xff444444);
        statusText.setTextSize(large ? 14 : 13);
        infoRow.addView(statusText, new LinearLayout.LayoutParams(0, -2, 1));

        Button allNoneBtn = new Button(app);
        allNoneBtn.setAllCaps(false);
        allNoneBtn.setTextColor(Color.BLACK);
        allNoneBtn.setTextSize(large ? 14 : 13);
        allNoneBtn.setBackground(Ui.outline(1, Color.BLACK, app.dp(4)));
        allNoneBtn.setStateListAnimator(null);
        allNoneBtn.setPadding(app.dp(10), 0, app.dp(10), 0);
        allNoneBtn.setMinWidth(0);
        allNoneBtn.setMinimumWidth(0);
        allNoneBtn.setVisibility(View.GONE);
        infoRow.addView(allNoneBtn, new LinearLayout.LayoutParams(-2, app.dp(34)));
        container.addView(infoRow, new LinearLayout.LayoutParams(-1, -2));

        View divider = new View(app);
        divider.setBackgroundColor(0xffcccccc);
        container.addView(divider, new LinearLayout.LayoutParams(-1, app.dp(1)));

        PageOverview grid = new PageOverview(app, source.snapshot(), app.appRotation);
        int gridHeight = Math.max(app.dp(160), Math.min(app.dp(500), app.root.getHeight() - app.dp(240)));
        container.addView(grid, new LinearLayout.LayoutParams(-1, gridHeight));

        AlertDialog dialog = new AlertDialog.Builder(app)
                .setTitle("Pages (" + source.count() + ")")
                .setView(container)
                .setNeutralButton("+ Add pages…", null)
                .setNegativeButton("Close", null)
                .create();
        app.pageOverview = dialog;

        Runnable refreshControls = () -> {
            int total = source.count();
            boolean selecting = grid.isSelectionMode();
            int selCount = grid.selectedCount();

            dialog.setTitle("Pages (" + total + ")");
            styleToggleButton(app, selectBtn, selecting, selecting ? "Done" : "Select");

            boolean canMove = total > 1 && (!selecting || selCount == 1);
            boolean canDup = total < DrawingBook.MAX_PAGES && (!selecting || selCount == 1);
            boolean canDelete = total > 1 && (selecting ? (selCount >= 1 && selCount < total) : true);

            Ui.setDimmed(moveBtn, canMove, 0.3f);
            Ui.setDimmed(dupBtn, canDup, 0.3f);
            Ui.setDimmed(deleteBtn, canDelete, 0.3f);
            deleteBtn.setText(selecting && selCount > 0 ? "Delete (" + selCount + ")" : "Delete");

            if (selecting) {
                allNoneBtn.setVisibility(View.VISIBLE);
                boolean allSelected = selCount == total;
                allNoneBtn.setText(allSelected ? "Clear" : "Select all");
                if (selCount == 0) {
                    statusText.setText("Tap pages to select");
                } else if (selCount == total) {
                    statusText.setText(selCount + " selected (keep at least 1 page)");
                } else {
                    statusText.setText(selCount + " of " + total + " selected");
                }
            } else {
                allNoneBtn.setVisibility(View.GONE);
                statusText.setText(total > 1
                        ? "Tap to open · Hold & drag to reorder"
                        : "Page 1 of 1");
            }
        };

        Runnable commitBookVisuals = () -> {
            app.pad.showPage(source.current());
            app.updatePages();
            app.recovery();
            app.fullscreen.pageChanged();
        };

        grid.setListener(new PageOverview.Listener() {
            @Override
            public void onPageTap(int index) {
                dialog.dismiss();
                if (app.book == source && index != app.book.index()) app.changePage(index);
            }

            @Override
            public void onSelectionChanged() {
                refreshControls.run();
            }

            @Override
            public void onPageDragMoved(int from, int to) {
                if (app.book != source || from == to) return;
                app.pad.finishStroke();
                app.pad.dryWet();
                if (source.movePage(from, to)) {
                    grid.onPageMoved(from, to, source.snapshot());
                    app.updatePages();
                    app.recovery();
                    app.fullscreen.pageChanged();
                    refreshControls.run();
                }
            }
        });

        selectBtn.setOnClickListener(v -> grid.setSelectionMode(!grid.isSelectionMode()));

        allNoneBtn.setOnClickListener(v -> {
            if (grid.selectedCount() == source.count()) grid.clearSelection();
            else grid.selectAll();
        });

        moveBtn.setOnClickListener(v -> {
            if (source.count() <= 1) return;
            int fromIndex;
            if (grid.isSelectionMode()) {
                int[] sel = grid.selectedIndices();
                if (sel.length != 1) return;
                fromIndex = sel[0];
            } else {
                fromIndex = source.index();
            }
            showMovePageKeypad(app, fromIndex, source.count(), targetIndex -> {
                if (app.book != source || fromIndex == targetIndex) return;
                app.pad.finishStroke();
                app.pad.dryWet();
                if (source.movePage(fromIndex, targetIndex)) {
                    grid.onPageMoved(fromIndex, targetIndex, source.snapshot());
                    app.updatePages();
                    app.recovery();
                    app.fullscreen.pageChanged();
                    refreshControls.run();
                }
            });
        });

        dupBtn.setOnClickListener(v -> {
            if (source.count() >= DrawingBook.MAX_PAGES) return;
            int srcIndex;
            if (grid.isSelectionMode()) {
                int[] sel = grid.selectedIndices();
                if (sel.length != 1) return;
                srcIndex = sel[0];
            } else {
                srcIndex = source.index();
            }
            app.pad.finishStroke();
            app.pad.dryWet();
            if (srcIndex == source.index()) app.rememberCurrentPageTools();
            try {
                source.duplicatePageAt(srcIndex);
                grid.onPageDuplicated(srcIndex, source.snapshot());
                app.updatePages();
                app.recovery();
                app.fullscreen.pageChanged();
                refreshControls.run();
            } catch (IOException error) {
                app.message("Could not duplicate page: " + error.getMessage());
            }
        });

        deleteBtn.setOnClickListener(v -> {
            if (source.count() <= 1) return;
            final int[] targets;
            if (grid.isSelectionMode()) {
                targets = grid.selectedIndices();
                if (targets.length == 0) return;
                if (targets.length >= source.count()) {
                    app.message("A painting keeps at least one page.");
                    return;
                }
            } else {
                targets = new int[]{source.index()};
            }
            String title = targets.length == 1
                    ? "Delete page " + (targets[0] + 1) + "?"
                    : "Delete " + targets.length + " pages?";
            AlertDialog confirm = app.showDialog(new AlertDialog.Builder(app)
                    .setTitle(title)
                    .setMessage("You can't undo this.")
                    .setPositiveButton("Delete", (d, which) -> {
                        if (app.book != source) return;
                        app.pad.finishStroke();
                        app.pad.dryWet();
                        app.rememberCurrentPageTools();
                        try {
                            source.deletePages(targets);
                            grid.onPagesDeleted(targets, source.snapshot());
                            if (grid.isSelectionMode() && source.count() <= 1) {
                                grid.setSelectionMode(false);
                            }
                            app.restoreCurrentPageTools();
                            commitBookVisuals.run();
                            refreshControls.run();
                        } catch (IOException error) {
                            app.message("Could not delete page: " + error.getMessage());
                        }
                    })
                    .setNegativeButton("Cancel", null));
            app.pageConfirmation = confirm;
            confirm.setOnDismissListener(unused -> {
                if (app.pageConfirmation == confirm) app.pageConfirmation = null;
            });
        });

        dialog.setOnDismissListener(unused -> {
            grid.close();
            if (app.pageOverview == dialog) app.pageOverview = null;
            app.pad.post(app.pad::connectDisplay);
        });

        dialog.show();
        Button addNeutral = dialog.getButton(AlertDialog.BUTTON_NEUTRAL);
        if (addNeutral != null) {
            addNeutral.setOnClickListener(v -> {
                if (source.count() >= DrawingBook.MAX_PAGES) {
                    app.message("This painting has " + DrawingBook.MAX_PAGES + " pages.");
                    return;
                }
                showAddPages(app, (before, count) -> {
                    if (app.book != source) return;
                    int insertPos = before ? source.index() : source.index() + 1;
                    app.pad.finishStroke();
                    app.pad.dryWet();
                    app.rememberCurrentPageTools();
                    try {
                        source.addPages(before, count);
                        grid.onPagesInserted(insertPos, count, source.snapshot());
                        app.restoreCurrentPageTools();
                        commitBookVisuals.run();
                        refreshControls.run();
                    } catch (IOException error) {
                        app.message("Could not add pages: " + error.getMessage());
                    }
                });
            });
        }
        refreshControls.run();
        app.compactDialog(dialog, 620);
        grid.setSelection(source.index());
    }

    /** Opens the Add Pages dialog from the top-right page controls. */
    static void showAddPages(PaintActivity app) {
        if (app.busy() || app.book == null) return;
        if (app.book.count() >= DrawingBook.MAX_PAGES) {
            app.message("This painting has " + DrawingBook.MAX_PAGES + " pages. Start a new painting for more pages.");
            return;
        }
        showAddPages(app, app::addPages);
    }

    interface AddPagesCallback {
        void onAdd(boolean before, int count);
    }

    private static void showAddPages(PaintActivity app, AddPagesCallback callback) {
        boolean large = app.prefs.largeSettingsText();
        int currentPage = app.book.index() + 1;
        int totalPages = app.book.count();
        int maxAdd = Math.max(1, DrawingBook.MAX_PAGES - totalPages);

        LinearLayout root = new LinearLayout(app);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.WHITE);
        root.setPadding(app.dp(18), app.dp(12), app.dp(18), app.dp(12));

        TextView subtitle = new TextView(app);
        subtitle.setText(String.format(Locale.US, "Current page: %d of %d (up to %d more)",
                currentPage, totalPages, maxAdd));
        subtitle.setTextColor(0xff444444);
        subtitle.setTextSize(large ? 15 : 14);
        subtitle.setPadding(0, 0, 0, app.dp(10));
        root.addView(subtitle);

        TextView whereLabel = new TextView(app);
        whereLabel.setText("Insert position");
        whereLabel.setTextColor(Color.BLACK);
        whereLabel.setTypeface(null, Typeface.BOLD);
        whereLabel.setTextSize(large ? 16 : 15);
        root.addView(whereLabel);

        final boolean[] insertBefore = {false};
        RadioGroup positionGroup = SettingsForm.pair(app, "After current page", "Before current page", false,
                before -> insertBefore[0] = before);
        positionGroup.getChildAt(0).setContentDescription("Add after current page");
        positionGroup.getChildAt(1).setContentDescription("Add before current page");
        Tooltips.set(positionGroup.getChildAt(0), "add_pages.after");
        Tooltips.set(positionGroup.getChildAt(1), "add_pages.before");
        root.addView(positionGroup);

        TextView countLabel = new TextView(app);
        countLabel.setText("Number of pages");
        countLabel.setTextColor(Color.BLACK);
        countLabel.setTypeface(null, Typeface.BOLD);
        countLabel.setTextSize(large ? 16 : 15);
        countLabel.setPadding(0, app.dp(10), 0, app.dp(6));
        root.addView(countLabel);

        final int[] count = {1};

        LinearLayout stepperRow = new LinearLayout(app);
        stepperRow.setOrientation(LinearLayout.HORIZONTAL);
        stepperRow.setGravity(Gravity.CENTER_VERTICAL);

        Button minus = new Button(app);
        minus.setText("−");
        minus.setTextColor(Color.BLACK);
        minus.setTextSize(large ? 22 : 20);
        minus.setBackground(Ui.outline(Color.WHITE, app.dp(1), Color.BLACK, app.dp(6)));
        minus.setStateListAnimator(null);
        minus.setContentDescription("Decrease page count");

        Button countReadout = new Button(app);
        countReadout.setAllCaps(false);
        countReadout.setTextColor(Color.BLACK);
        countReadout.setTypeface(null, Typeface.BOLD);
        countReadout.setTextSize(large ? 22 : 20);
        countReadout.setBackground(Ui.outline(Color.WHITE, app.dp(2), Color.BLACK, app.dp(6)));
        countReadout.setStateListAnimator(null);
        countReadout.setContentDescription("Number of pages to add. Tap to enter with keypad.");
        Tooltips.set(countReadout, "add_pages.count");

        Button plus = new Button(app);
        plus.setText("+");
        plus.setTextColor(Color.BLACK);
        plus.setTextSize(large ? 22 : 20);
        plus.setBackground(Ui.outline(Color.WHITE, app.dp(1), Color.BLACK, app.dp(6)));
        plus.setStateListAnimator(null);
        plus.setContentDescription("Increase page count");

        stepperRow.addView(minus, new LinearLayout.LayoutParams(app.dp(56), app.dp(48)));
        LinearLayout.LayoutParams readoutParams = new LinearLayout.LayoutParams(0, app.dp(48), 1);
        readoutParams.leftMargin = app.dp(8);
        readoutParams.rightMargin = app.dp(8);
        stepperRow.addView(countReadout, readoutParams);
        stepperRow.addView(plus, new LinearLayout.LayoutParams(app.dp(56), app.dp(48)));
        root.addView(stepperRow);

        // Quick count chips: 1, 2, 5, 10
        LinearLayout chipsRow = new LinearLayout(app);
        chipsRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams chipsRowParams = new LinearLayout.LayoutParams(-1, -2);
        chipsRowParams.topMargin = app.dp(8);
        int[] presets = {1, 2, 5, 10};
        Button[] chipButtons = new Button[presets.length];

        AlertDialog dialog = new AlertDialog.Builder(app)
                .setTitle("Add pages")
                .setView(root)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Add page", (d, which) -> callback.onAdd(insertBefore[0], count[0]))
                .create();

        Runnable syncCount = () -> {
            int c = count[0];
            countReadout.setText(c + (c == 1 ? " page" : " pages"));
            Ui.setDimmed(minus, c > 1, 0.3f);
            Ui.setDimmed(plus, c < maxAdd, 0.3f);
            for (int i = 0; i < presets.length; i++) {
                boolean active = presets[i] == c;
                boolean allowed = presets[i] <= maxAdd;
                chipButtons[i].setTextColor(active ? Color.WHITE : Color.BLACK);
                chipButtons[i].setBackground(Ui.outline(active ? Color.BLACK : Color.WHITE, app.dp(1), Color.BLACK, app.dp(6)));
                Ui.setDimmed(chipButtons[i], allowed, 0.3f);
            }
            Button pos = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            if (pos != null) pos.setText(c == 1 ? "Add page" : "Add " + c + " pages");
        };

        for (int i = 0; i < presets.length; i++) {
            final int preset = presets[i];
            Button chip = new Button(app);
            chip.setText(Integer.toString(preset));
            chip.setAllCaps(false);
            chip.setTypeface(null, Typeface.BOLD);
            chip.setTextSize(large ? 16 : 14);
            chip.setStateListAnimator(null);
            chip.setMinWidth(0);
            chip.setMinimumWidth(0);
            chip.setPadding(0, 0, 0, 0);
            chip.setContentDescription("Add " + preset + (preset == 1 ? " page" : " pages"));
            chip.setOnClickListener(v -> {
                if (preset > maxAdd) return;
                count[0] = preset;
                syncCount.run();
            });
            chipButtons[i] = chip;
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, app.dp(40), 1);
            if (i > 0) cp.leftMargin = app.dp(6);
            chipsRow.addView(chip, cp);
        }
        root.addView(chipsRow, chipsRowParams);

        minus.setOnClickListener(v -> {
            if (count[0] > 1) { count[0]--; syncCount.run(); }
        });
        plus.setOnClickListener(v -> {
            if (count[0] < maxAdd) { count[0]++; syncCount.run(); }
        });
        countReadout.setOnClickListener(v -> showNumberKeypad(app, "Pages to add",
                String.format(Locale.US, "Enter 1–%d pages", maxAdd), count[0], 1, maxAdd,
                val -> { count[0] = val; syncCount.run(); }));

        SettingsForm.style(root, large);
        dialog.show();
        syncCount.run();
        app.orientDialog(dialog, large ? 420 : 380);
    }

    /** High-contrast e-ink keypad to move {@code sourceIndex} before or after page X (1..pageCount). */
    static void showMovePageKeypad(PaintActivity app, int sourceIndex, int pageCount, MoveCallback onMove) {
        if (pageCount <= 1) return;
        boolean large = app.prefs.largeSettingsText();
        int pad = app.dp(14);
        int gap = app.dp(6);

        LinearLayout root = new LinearLayout(app);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.WHITE);
        root.setPadding(pad, pad, pad, pad);

        TextView title = new TextView(app);
        title.setText("Move page " + (sourceIndex + 1));
        title.setTextColor(Color.BLACK);
        title.setTypeface(null, Typeface.BOLD);
        title.setTextSize(large ? 20 : 18);
        root.addView(title);

        final boolean[] before = {false};
        RadioGroup posGroup = SettingsForm.pair(app, "After page", "Before page", false, null);
        posGroup.getChildAt(0).setContentDescription("Move after page number");
        posGroup.getChildAt(1).setContentDescription("Move before page number");
        root.addView(posGroup);

        TextView subtitle = new TextView(app);
        subtitle.setTextColor(0xff444444);
        subtitle.setTextSize(large ? 15 : 14);
        subtitle.setPadding(0, app.dp(2), 0, app.dp(8));
        root.addView(subtitle);

        TextView readout = new TextView(app);
        readout.setTextColor(Color.BLACK);
        readout.setTypeface(null, Typeface.BOLD);
        readout.setTextSize(large ? 28 : 24);
        readout.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        readout.setPadding(app.dp(12), app.dp(8), app.dp(12), app.dp(8));
        readout.setBackground(Ui.outline(Color.WHITE, app.dp(2), Color.BLACK, app.dp(6)));
        LinearLayout.LayoutParams readoutParams = new LinearLayout.LayoutParams(-1, -2);
        readoutParams.bottomMargin = app.dp(8);
        root.addView(readout, readoutParams);

        int defaultAnchor = sourceIndex == 0 ? 2 : 1;
        final StringBuilder digits = new StringBuilder(Integer.toString(defaultAnchor));
        final boolean[] replaceOnFirstDigit = {true};

        final Button applyBtn = keypadActionButton(app, "Move", true, large);
        final Button cancelBtn = keypadActionButton(app, "Cancel", false, large);

        Runnable refresh = () -> {
            String raw = digits.toString();
            String prefix = before[0] ? "Before page " : "After page ";
            if (raw.isEmpty()) {
                readout.setText(prefix + "—");
                subtitle.setText("Enter page 1–" + pageCount);
                subtitle.setTextColor(0xff444444);
                Ui.setDimmed(applyBtn, false, 0.35f);
                return;
            }
            int parsed;
            try { parsed = Integer.parseInt(raw); }
            catch (NumberFormatException overflow) { parsed = Integer.MAX_VALUE; }
            readout.setText(prefix + raw);
            if (parsed < 1 || parsed > pageCount) {
                subtitle.setText("Out of range · Enter 1–" + pageCount);
                subtitle.setTextColor(Color.BLACK);
                Ui.setDimmed(applyBtn, false, 0.35f);
                return;
            }
            int targetIdx = DrawingBook.moveTargetIndex(sourceIndex, parsed - 1, before[0]);
            if (targetIdx == sourceIndex) {
                subtitle.setText("Already at position " + (sourceIndex + 1));
                subtitle.setTextColor(0xff444444);
                Ui.setDimmed(applyBtn, false, 0.35f);
            } else {
                subtitle.setText("Moves page " + (sourceIndex + 1) + " to position " + (targetIdx + 1));
                subtitle.setTextColor(0xff444444);
                Ui.setDimmed(applyBtn, true, 0.35f);
            }
        };

        posGroup.setOnCheckedChangeListener((g, checkedId) -> {
            before[0] = checkedId == g.getChildAt(1).getId();
            refresh.run();
        });

        addNumericKeys(app, root, digits, replaceOnFirstDigit, Math.max(3, Integer.toString(pageCount).length()),
                large, gap, refresh);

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
                if (parsed < 1 || parsed > pageCount) return;
                int targetIdx = DrawingBook.moveTargetIndex(sourceIndex, parsed - 1, before[0]);
                if (targetIdx == sourceIndex) return;
                dialog.dismiss();
                onMove.onMove(targetIdx);
            } catch (NumberFormatException ignored) { }
        });

        refresh.run();
        dialog.show();
        app.orientDialog(dialog, large ? 400 : 360);
    }

    private static void showNumberKeypad(PaintActivity app, String titleText, String rangeHint,
                                         int initialValue, int minValue, int maxValue, IntCallback onApply) {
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
        subtitle.setPadding(0, app.dp(2), 0, app.dp(8));
        root.addView(subtitle);

        TextView readout = new TextView(app);
        readout.setTextColor(Color.BLACK);
        readout.setTypeface(null, Typeface.BOLD);
        readout.setTextSize(large ? 28 : 24);
        readout.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        readout.setPadding(app.dp(12), app.dp(8), app.dp(12), app.dp(8));
        readout.setBackground(Ui.outline(Color.WHITE, app.dp(2), Color.BLACK, app.dp(6)));
        LinearLayout.LayoutParams readoutParams = new LinearLayout.LayoutParams(-1, -2);
        readoutParams.bottomMargin = app.dp(8);
        root.addView(readout, readoutParams);

        final StringBuilder digits = new StringBuilder(Integer.toString(initialValue));
        final boolean[] replaceOnFirstDigit = {true};
        final Button applyBtn = keypadActionButton(app, "Apply", true, large);
        final Button cancelBtn = keypadActionButton(app, "Cancel", false, large);

        Runnable refresh = () -> {
            String raw = digits.toString();
            if (raw.isEmpty()) {
                readout.setText("—");
                subtitle.setText(rangeHint);
                subtitle.setTextColor(0xff444444);
                Ui.setDimmed(applyBtn, false, 0.35f);
                return;
            }
            int parsed;
            try { parsed = Integer.parseInt(raw); }
            catch (NumberFormatException overflow) { parsed = Integer.MAX_VALUE; }
            readout.setText(raw);
            boolean valid = parsed >= minValue && parsed <= maxValue;
            Ui.setDimmed(applyBtn, valid, 0.35f);
            subtitle.setText(valid ? rangeHint : "Out of range · " + rangeHint);
            subtitle.setTextColor(valid ? 0xff444444 : Color.BLACK);
        };

        addNumericKeys(app, root, digits, replaceOnFirstDigit, Math.max(3, Integer.toString(maxValue).length()),
                large, gap, refresh);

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
                onApply.onValue(parsed);
            } catch (NumberFormatException ignored) { }
        });

        refresh.run();
        dialog.show();
        app.orientDialog(dialog, large ? 380 : 340);
    }

    private static void addNumericKeys(PaintActivity app, LinearLayout root, StringBuilder digits,
                                       boolean[] replaceOnFirstDigit, int maxDigits, boolean large,
                                       int gap, Runnable onChange) {
        String[][] rows = {
                {"1", "2", "3"},
                {"4", "5", "6"},
                {"7", "8", "9"},
                {"Clear", "0", "\u232B"}
        };
        int keyHeight = app.dp(large ? 56 : 50);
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
                        if (digits.length() == 1 && digits.charAt(0) == '0') digits.setLength(0);
                        if (digits.length() < maxDigits) digits.append(key);
                    }
                    onChange.run();
                });
                LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(0, keyHeight, 1);
                if (c > 0) bp.leftMargin = gap;
                row.addView(btn, bp);
            }
            root.addView(row, rowParams);
        }
    }

    private static Button barButton(PaintActivity app, String label, boolean large) {
        Button b = new Button(app);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextColor(Color.BLACK);
        b.setTypeface(null, Typeface.BOLD);
        b.setTextSize(large ? 15 : 13);
        b.setBackground(Ui.outline(Color.WHITE, app.dp(1), Color.BLACK, app.dp(6)));
        b.setStateListAnimator(null);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setPadding(app.dp(6), 0, app.dp(6), 0);
        b.setSingleLine(true);
        return b;
    }

    private static void addBarButton(LinearLayout bar, Button btn, int leftMargin) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ((PaintActivity) btn.getContext()).dp(42), 1);
        lp.leftMargin = leftMargin;
        bar.addView(btn, lp);
    }

    private static void styleToggleButton(PaintActivity app, Button b, boolean active, String label) {
        b.setText(label);
        b.setTextColor(active ? Color.WHITE : Color.BLACK);
        b.setBackground(Ui.outline(active ? Color.BLACK : Color.WHITE, app.dp(active ? 2 : 1), Color.BLACK, app.dp(6)));
    }

    private static Button keypadActionButton(PaintActivity app, String label, boolean primary, boolean large) {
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
