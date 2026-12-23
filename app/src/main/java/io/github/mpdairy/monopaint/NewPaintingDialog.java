package io.github.mpdairy.monopaint;

import android.app.AlertDialog;
import android.graphics.Color;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.List;
import java.util.Locale;

/**
 * Chooses the pixel resolution for a new painting. All pages added to the painting inherit the
 * chosen size. Defaults to the last-used size, or the device screen size on first use.
 */
final class NewPaintingDialog {
    interface Listener { void create(int docWidth, int docHeight); }

    static void show(PaintActivity app, Listener listener) {
        int[] screenDoc = app.screenPageSize();
        // Present upright dimensions in the user's current orientation.
        int screenW = app.landscape ? screenDoc[1] : screenDoc[0];
        int screenH = app.landscape ? screenDoc[0] : screenDoc[1];
        List<PagePresets.Preset> presets = PagePresets.forScreen(screenW, screenH);

        int pad = app.dp(20);
        LinearLayout content = new LinearLayout(app);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(pad, app.dp(8), pad, app.dp(4));

        TextView note = new TextView(app);
        note.setText("All pages in this painting will use this size.");
        note.setTextColor(Color.BLACK);
        note.setPadding(0, 0, 0, app.dp(8));
        content.addView(note);

        RadioGroup group = new RadioGroup(app);
        String savedKey = app.prefs.newPagePreset();
        int checkedId = -1;
        for (PagePresets.Preset preset : presets) {
            RadioButton rb = new RadioButton(app);
            rb.setId(View.generateViewId());
            rb.setText(preset.summary());
            rb.setTag(preset);
            group.addView(rb);
            if (preset.key.equals(savedKey)) checkedId = rb.getId();
        }
        RadioButton custom = new RadioButton(app);
        custom.setId(View.generateViewId());
        custom.setText("Custom");
        custom.setTag(PagePresets.KEY_CUSTOM);
        group.addView(custom);
        if (PagePresets.KEY_CUSTOM.equals(savedKey)) checkedId = custom.getId();
        if (checkedId == -1 && group.getChildCount() > 0) checkedId = group.getChildAt(0).getId();
        group.check(checkedId);
        content.addView(group);

        LinearLayout customRow = new LinearLayout(app);
        customRow.setGravity(Gravity.CENTER_VERTICAL);
        customRow.setPadding(app.dp(28), app.dp(4), 0, app.dp(4));
        EditText wide = sizeField(app, "Width");
        EditText high = sizeField(app, "Height");
        TextView by = new TextView(app); by.setText(" × "); by.setTextColor(Color.BLACK);
        Button swap = new Button(app); swap.setText("Swap"); swap.setAllCaps(false);
        customRow.addView(wide);
        customRow.addView(by);
        customRow.addView(high);
        LinearLayout.LayoutParams swapParams = new LinearLayout.LayoutParams(-2, -2);
        swapParams.leftMargin = app.dp(8);
        customRow.addView(swap, swapParams);
        content.addView(customRow);

        TextView customInfo = new TextView(app);
        customInfo.setTextColor(Color.DKGRAY);
        customInfo.setPadding(app.dp(28), 0, 0, app.dp(4));
        content.addView(customInfo);

        int savedW = app.prefs.newPageCustomWidth(screenW);
        int savedH = app.prefs.newPageCustomHeight(screenH);
        if (PagePresets.validate(savedW, savedH, screenW, screenH) != null) {
            savedW = screenW; savedH = screenH;
        }
        wide.setText(Integer.toString(savedW));
        high.setText(Integer.toString(savedH));

        Runnable updateCustomInfo = () -> {
            int w = number(wide), h = number(high);
            String err = PagePresets.validate(w, h, screenW, screenH);
            if (err != null) {
                customInfo.setText(err);
                customInfo.setTextColor(Color.BLACK);
            } else {
                double mp = (double)w * h / 1_000_000.0;
                customInfo.setText(String.format(Locale.US, "%.1f MP (min %d × %d, max %d px / %.0f MP)",
                        mp, screenW, screenH, PagePresets.MAX_LONG_SIDE, PagePresets.MAX_PIXELS / 1_000_000.0));
                customInfo.setTextColor(Color.DKGRAY);
            }
        };
        Runnable syncVisibility = () -> {
            boolean isCustom = group.getCheckedRadioButtonId() == custom.getId();
            customRow.setVisibility(isCustom ? View.VISIBLE : View.GONE);
            customInfo.setVisibility(isCustom ? View.VISIBLE : View.GONE);
            if (isCustom) updateCustomInfo.run();
        };
        group.setOnCheckedChangeListener((g, id) -> syncVisibility.run());
        swap.setOnClickListener(v -> {
            String wText = wide.getText().toString();
            wide.setText(high.getText().toString());
            high.setText(wText);
            updateCustomInfo.run();
        });
        TextWatcher watcher = new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) { updateCustomInfo.run(); }
        };
        wide.addTextChangedListener(watcher);
        high.addTextChangedListener(watcher);
        syncVisibility.run();

        ScrollView scroll = new ScrollView(app);
        scroll.addView(content);
        AlertDialog dialog = app.showDialog(new AlertDialog.Builder(app)
                .setTitle("New painting")
                .setView(scroll)
                .setPositiveButton("Create", null)
                .setNegativeButton("Cancel", null));
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            int chosenW, chosenH;
            String key;
            if (group.getCheckedRadioButtonId() == custom.getId()) {
                chosenW = number(wide);
                chosenH = number(high);
                String err = PagePresets.validate(chosenW, chosenH, screenW, screenH);
                if (err != null) { wide.setError(err); return; }
                key = PagePresets.KEY_CUSTOM;
                app.prefs.setNewPageCustom(chosenW, chosenH);
            } else {
                View selected = group.findViewById(group.getCheckedRadioButtonId());
                PagePresets.Preset preset = selected != null && selected.getTag() instanceof PagePresets.Preset
                        ? (PagePresets.Preset)selected.getTag() : presets.get(0);
                chosenW = preset.width; chosenH = preset.height; key = preset.key;
            }
            app.prefs.setNewPagePreset(key);
            dialog.dismiss();
            // Convert upright dimensions back to portrait document axes when held in landscape.
            int docW = app.landscape ? chosenH : chosenW;
            int docH = app.landscape ? chosenW : chosenH;
            listener.create(docW, docH);
        });
    }

    private static EditText sizeField(PaintActivity app, String hint) {
        EditText field = new EditText(app);
        field.setSingleLine(true);
        field.setInputType(InputType.TYPE_CLASS_NUMBER);
        field.setHint(hint);
        field.setContentDescription(hint);
        field.setEms(4);
        return field;
    }

    private static int number(EditText field) {
        try { return Integer.parseInt(field.getText().toString().trim()); }
        catch (NumberFormatException ignored) { return 0; }
    }

    private NewPaintingDialog() {}
}
