package io.github.mpdairy.monopaint;

import android.graphics.Color;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.List;

/**
 * Compact popover anchored beside a toolbar brush slot showing that slot's
 * quick-access sub-brushes, plus actions to add a brush or browse the full library.
 */
final class BrushSlotPopover extends SidePanel {
    private final int slotIndex;

    BrushSlotPopover(PaintActivity app, View anchor, int slotIndex) {
        super(app, anchor, app.prefs.largeSettingsText() ? 360 : 320);
        this.slotIndex = slotIndex;
        render();
    }

    void render() {
        panel.removeAllViews();
        boolean large = app.prefs.largeSettingsText();

        LinearLayout header = new LinearLayout(app);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(app);
        title.setText("Slot " + (slotIndex + 1));
        title.setTextColor(Color.BLACK);
        title.setTypeface(null, Typeface.BOLD);
        title.setTextSize(large ? 18 : 16);
        header.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        int visibleSlots = app.brushSlots.visibleCount();
        for (int direction : new int[]{-1, 1}) {
            final int target = slotIndex + direction;
            android.widget.ImageButton move = new android.widget.ImageButton(app);
            move.setImageResource(direction < 0 ? R.drawable.ic_move_up : R.drawable.ic_move_down);
            move.setBackgroundColor(Color.WHITE);
            move.setPadding(app.dp(10), app.dp(10), app.dp(10), app.dp(10));
            move.setContentDescription("Move slot " + (slotIndex + 1) + (direction < 0 ? " earlier" : " later"));
            Tooltips.set(move, direction < 0 ? "brush_slot.move_up" : "brush_slot.move_down");
            boolean canMove = target >= 0 && target < visibleSlots;
            Ui.setDimmed(move, canMove, .25f);
            move.setOnClickListener(v -> {
                if (!canMove) return;
                popup.dismiss();
                if (app.moveBrushSlot(slotIndex, target)) {
                    View newAnchor = app.toolbar.selectionButtons.get("slot:" + target);
                    app.showBrushSlotPopover(target, newAnchor);
                }
            });
            header.addView(move, new LinearLayout.LayoutParams(app.dp(40), app.dp(40)));
        }
        header.addView(closeButton("Close brush slot"), new LinearLayout.LayoutParams(app.dp(44), app.dp(44)));
        panel.addView(header);

        View topLine = new View(app);
        topLine.setBackgroundColor(0xffcccccc);
        LinearLayout.LayoutParams lineParams = new LinearLayout.LayoutParams(-1, app.dp(1));
        lineParams.setMargins(0, app.dp(2), 0, app.dp(6));
        panel.addView(topLine, lineParams);

        BrushSlots.Slot slot = app.brushSlots.slot(slotIndex);
        List<String> ids = slot.brushIds();
        boolean canRemove = ids.size() > 1;
        for (int i = 0; i < ids.size(); i++) {
            final int entryIndex = i;
            BrushCatalog.BrushEntry entry = app.brushCatalog.byId(ids.get(i));
            if (entry == null) continue;
            boolean active = i == slot.activeIndex && app.brushSlots.activeSlot() == slotIndex;

            LinearLayout row = new LinearLayout(app);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(app.dp(6), app.dp(4), app.dp(4), app.dp(4));
            row.setBackground(Ui.outline(active ? app.dp(2) : 1, active ? Color.BLACK : 0xffbbbbbb, app.dp(4)));
            row.setClickable(true);
            row.setFocusable(true);
            row.setOnClickListener(v -> {
                app.selectSlotSubBrush(slotIndex, entryIndex);
                popup.dismiss();
            });

            ImageView icon = new ImageView(app);
            icon.setImageResource(ToolIcons.of(entry));
            row.addView(icon, new LinearLayout.LayoutParams(app.dp(28), app.dp(28)));

            LinearLayout textCol = new LinearLayout(app);
            textCol.setOrientation(LinearLayout.VERTICAL);
            textCol.setPadding(app.dp(8), 0, app.dp(4), 0);
            TextView name = new TextView(app);
            name.setText((entry.favorite ? "★ " : "") + entry.name);
            name.setTextColor(Color.BLACK);
            name.setTypeface(null, active ? Typeface.BOLD : Typeface.NORMAL);
            name.setTextSize(large ? 15 : 14);
            textCol.addView(name);

            TextView detail = new TextView(app);
            detail.setText(entry.summary());
            detail.setTextColor(0xff444444);
            detail.setTextSize(large ? 12 : 11);
            textCol.addView(detail);
            row.addView(textCol, new LinearLayout.LayoutParams(0, -2, 1));

            if (canRemove) {
                for (int direction : new int[]{-1, 1}) {
                    final int targetIndex = entryIndex + direction;
                    boolean canMove = targetIndex >= 0 && targetIndex < ids.size();
                    android.widget.ImageButton move = new android.widget.ImageButton(app);
                    move.setImageResource(direction < 0 ? R.drawable.ic_move_up : R.drawable.ic_move_down);
                    move.setBackgroundColor(Color.WHITE);
                    move.setPadding(app.dp(8), app.dp(8), app.dp(8), app.dp(8));
                    move.setContentDescription("Move " + entry.name + (direction < 0 ? " up" : " down")
                            + " in slot " + (slotIndex + 1));
                    Tooltips.set(move, direction < 0 ? "brush_slot.sub_move_up" : "brush_slot.sub_move_down");
                    Ui.setDimmed(move, canMove, .25f);
                    move.setOnClickListener(v -> {
                        if (!canMove) return;
                        if (app.brushSlots.moveSubBrushBy(slotIndex, entryIndex, direction)) {
                            app.saveToolState();
                            app.toolbar.refreshToolSelection();
                            render();
                        }
                    });
                    row.addView(move, new LinearLayout.LayoutParams(app.dp(34), app.dp(34)));
                }

                Button remove = new Button(app);
                remove.setText("×");
                remove.setTextColor(Color.BLACK);
                remove.setBackgroundColor(Color.WHITE);
                remove.setStateListAnimator(null);
                remove.setMinWidth(0);
                remove.setMinimumWidth(0);
                remove.setPadding(0, 0, 0, 0);
                remove.setContentDescription("Remove " + entry.name + " from slot " + (slotIndex + 1));
                Tooltips.set(remove, "brush_slot.remove");
                remove.setOnClickListener(v -> {
                    app.brushSlots.removeSubBrush(slotIndex, entryIndex);
                    if (app.brushSlots.activeSlot() == slotIndex) app.syncActiveBrushToLibrary();
                    app.saveToolState();
                    app.toolbar.refreshToolSelection();
                    render();
                });
                row.addView(remove, new LinearLayout.LayoutParams(app.dp(34), app.dp(34)));
            }

            LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(-1, -2);
            rowParams.setMargins(0, app.dp(2), 0, app.dp(4));
            panel.addView(row, rowParams);
        }

        View bottomLine = new View(app);
        bottomLine.setBackgroundColor(0xffcccccc);
        LinearLayout.LayoutParams bottomLineParams = new LinearLayout.LayoutParams(-1, app.dp(1));
        bottomLineParams.setMargins(0, app.dp(6), 0, app.dp(6));
        panel.addView(bottomLine, bottomLineParams);

        Button add = actionButton("+ Add brush to slot", "brush_slot.add", () -> {
            popup.dismiss();
            app.showBrushSelectionDialog(slotIndex, true);
        });
        LinearLayout.LayoutParams addParams = new LinearLayout.LayoutParams(-1, app.dp(44));
        addParams.setMargins(0, 0, 0, app.dp(6));
        panel.addView(add, addParams);

        Button browse = actionButton("Browse all brushes…", "brush_slot.browse", () -> {
            popup.dismiss();
            app.showBrushSelectionDialog(slotIndex, false);
        });
        panel.addView(browse, new LinearLayout.LayoutParams(-1, app.dp(44)));

        SettingsForm.style(panel, large);
        if (popup.isShowing()) position();
    }

    private Button actionButton(String label, String tooltipKey, Runnable action) {
        Button button = new Button(app);
        button.setText(label);
        button.setAllCaps(false);
        button.setTextColor(Color.BLACK);
        button.setBackground(Ui.outline(app.dp(1), Color.BLACK, app.dp(4)));
        button.setStateListAnimator(null);
        button.setOnClickListener(v -> action.run());
        Tooltips.set(button, tooltipKey);
        return button;
    }
}
