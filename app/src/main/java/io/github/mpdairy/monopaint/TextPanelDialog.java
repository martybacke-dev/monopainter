package io.github.mpdairy.monopaint;

import android.app.AlertDialog;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import java.util.function.Consumer;

/**
 * Full Text Editor & Styling dialog for creating or editing a floating text object.
 * Provides a live monochrome preview, multi-line text entry, visual font chooser with favorites,
 * typography/justification, fill/outline/frame, 3D/slant/perspective effects, and shape/path/lasso warps.
 */
final class TextPanelDialog {
    private TextPanelDialog() { }

    interface Callbacks {
        void onPlaceOnCanvas(TextSettings settings);
        void onCapturePath(TextSettings settings, boolean closedLasso);
        void onDiscard();
    }

    static void show(PaintActivity app, FontCatalog catalog, TextSettings initial,
                     boolean editingExisting, Callbacks callbacks) {
        final TextSettings s = initial.copy();
        s.clamp();

        LinearLayout root = new LinearLayout(app);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.WHITE);
        int pad = app.dp(12);
        root.setPadding(pad, pad, pad, pad);

        // 1. Live Preview Box
        ImageView previewView = new ImageView(app);
        previewView.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        previewView.setBackground(boxBg(app, Color.rgb(248, 248, 248)));
        previewView.setPadding(app.dp(8), app.dp(8), app.dp(8), app.dp(8));
        LinearLayout.LayoutParams prevLp = new LinearLayout.LayoutParams(-1, app.dp(105));
        prevLp.bottomMargin = app.dp(8);
        root.addView(previewView, prevLp);

        final Bitmap[] previewBmp = {null};
        final Runnable refreshPreview = () -> {
            if (previewBmp[0] != null) { previewBmp[0].recycle(); previewBmp[0] = null; }
            TextSettings previewSettings = s.copy();
            // For custom path previews before a path is drawn, preview straight or sample arc.
            if (previewSettings.warp.customPath && !previewSettings.hasCustomPath()) {
                previewSettings.warp = previewSettings.warp == TextSettings.Warp.LASSO_WRAP
                        ? TextSettings.Warp.CIRCLE_OUTSIDE : TextSettings.Warp.WAVE;
            }
            TextRenderer.Result res = TextRenderer.render(previewSettings, catalog, 0.6f);
            if (res == null) {
                previewView.setImageBitmap(null);
                return;
            }
            int[] argb = new int[res.width * res.height];
            for (int i = 0; i < argb.length; i++) {
                int a = res.alpha[i] & 0xFF;
                int g = res.tones[i] & 0xFF;
                if (previewSettings.eraseMode) {
                    // Show cutout preview as dashed/mid-gray silhouette on preview canvas.
                    g = 170;
                }
                int out = a == 0 ? Color.TRANSPARENT : Color.argb(a, g, g, g);
                argb[i] = out;
            }
            Bitmap bmp = Bitmap.createBitmap(argb, res.width, res.height, Bitmap.Config.ARGB_8888);
            previewBmp[0] = bmp;
            previewView.setImageBitmap(bmp);
        };

        // 2. Multi-line Text Input
        EditText input = new EditText(app);
        input.setText(s.text);
        input.setSelection(input.getText().length());
        input.setHint("Enter text (supports multiple lines)...");
        input.setTextColor(Color.BLACK);
        input.setHintTextColor(Color.GRAY);
        input.setTextSize(16);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input.setMinLines(1);
        input.setMaxLines(3);
        input.setGravity(Gravity.TOP | Gravity.START);
        input.setPadding(app.dp(10), app.dp(8), app.dp(10), app.dp(8));
        input.setBackground(boxBg(app, Color.WHITE));
        LinearLayout.LayoutParams inputLp = new LinearLayout.LayoutParams(-1, -2);
        inputLp.bottomMargin = app.dp(8);
        root.addView(input, inputLp);

        // 3. Font Selector Bar (renders active font in its actual typeface + quick star favorite)
        LinearLayout fontRow = new LinearLayout(app);
        fontRow.setOrientation(LinearLayout.HORIZONTAL);
        fontRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams fontRowLp = new LinearLayout.LayoutParams(-1, -2);
        fontRowLp.bottomMargin = app.dp(8);

        TextView fontButton = new TextView(app);
        fontButton.setTextColor(Color.BLACK);
        fontButton.setTextSize(18);
        fontButton.setPadding(app.dp(10), app.dp(8), app.dp(10), app.dp(8));
        fontButton.setBackground(boxBg(app, Color.WHITE));
        fontButton.setSingleLine(true);
        fontButton.setEllipsize(android.text.TextUtils.TruncateAt.END);

        TextView starButton = new TextView(app);
        starButton.setTextColor(Color.BLACK);
        starButton.setTextSize(20);
        starButton.setGravity(Gravity.CENTER);
        starButton.setPadding(app.dp(12), app.dp(6), app.dp(12), app.dp(6));
        starButton.setBackground(boxBg(app, Color.WHITE));

        Runnable refreshFontBar = () -> {
            FontCatalog.FontEntry entry = catalog.byId(s.fontId);
            fontButton.setTypeface(catalog.typeface(entry.id));
            fontButton.setText(entry.name + "  ▾");
            starButton.setText(catalog.isFavorite(entry.id) ? "★" : "☆");
        };
        refreshFontBar.run();

        fontButton.setOnClickListener(v -> FontPickerDialog.show(app, catalog, s.fontId, s.text, chosen -> {
            s.fontId = chosen.id;
            app.prefs.setLastTextFontId(chosen.id);
            refreshFontBar.run();
            refreshPreview.run();
        }));
        starButton.setOnClickListener(v -> {
            catalog.toggleFavorite(s.fontId);
            refreshFontBar.run();
        });

        LinearLayout.LayoutParams fbLp = new LinearLayout.LayoutParams(0, -2, 1);
        fbLp.rightMargin = app.dp(6);
        fontRow.addView(fontButton, fbLp);
        fontRow.addView(starButton, new LinearLayout.LayoutParams(-2, -2));
        root.addView(fontRow, fontRowLp);

        // 4. Section Tabs: Style | Fill & Frame | 3D & Angle | Shape & Path
        String[] tabNames = {"Style", "Fill & Frame", "3D & Angle", "Shape & Path"};
        LinearLayout tabBar = new LinearLayout(app);
        tabBar.setOrientation(LinearLayout.HORIZONTAL);
        TextView[] tabButtons = new TextView[tabNames.length];
        LinearLayout[] tabPages = new LinearLayout[tabNames.length];
        for (int i = 0; i < tabNames.length; i++) {
            tabPages[i] = new LinearLayout(app);
            tabPages[i].setOrientation(LinearLayout.VERTICAL);
            tabPages[i].setPadding(0, app.dp(6), 0, app.dp(6));
        }

        ScrollView tabScroll = new ScrollView(app);
        LinearLayout tabContainer = new LinearLayout(app);
        tabContainer.setOrientation(LinearLayout.VERTICAL);
        for (LinearLayout page : tabPages) tabContainer.addView(page, new LinearLayout.LayoutParams(-1, -2));
        tabScroll.addView(tabContainer, new LinearLayout.LayoutParams(-1, -2));

        final int[] activeTab = {0};
        Runnable selectTab = () -> {
            for (int i = 0; i < tabNames.length; i++) {
                boolean on = (i == activeTab[0]);
                tabButtons[i].setBackground(chipBg(app, on));
                tabButtons[i].setTextColor(on ? Color.WHITE : Color.BLACK);
                tabPages[i].setVisibility(on ? View.VISIBLE : View.GONE);
            }
            tabScroll.scrollTo(0, 0);
        };
        for (int i = 0; i < tabNames.length; i++) {
            final int idx = i;
            TextView tb = new TextView(app);
            tb.setText(tabNames[i]);
            tb.setTextSize(13);
            tb.setTypeface(null, Typeface.BOLD);
            tb.setGravity(Gravity.CENTER);
            tb.setPadding(app.dp(6), app.dp(8), app.dp(6), app.dp(8));
            tb.setOnClickListener(v -> { activeTab[0] = idx; selectTab.run(); });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
            if (i > 0) lp.leftMargin = app.dp(4);
            tabButtons[i] = tb;
            tabBar.addView(tb, lp);
        }
        LinearLayout.LayoutParams tabBarLp = new LinearLayout.LayoutParams(-1, -2);
        tabBarLp.bottomMargin = app.dp(4);
        root.addView(tabBar, tabBarLp);
        root.addView(tabScroll, new LinearLayout.LayoutParams(-1, app.dp(270)));

        // AlertDialog built early so path-capture buttons can dismiss it cleanly.
        AlertDialog dialog = new AlertDialog.Builder(app).setView(root).create();
        dialog.setOnDismissListener(d -> {
            if (previewBmp[0] != null) { previewBmp[0].recycle(); previewBmp[0] = null; }
        });

        // ===== TAB 0: STYLE =====
        LinearLayout stylePage = tabPages[0];
        addSlider(app, stylePage, "Size", (int) TextSettings.MIN_FONT_SIZE, (int) TextSettings.MAX_FONT_SIZE,
                Math.round(s.fontSize), " px", v -> { s.fontSize = v; refreshPreview.run(); });

        // Style toggles: B, I, U, S, AA
        LinearLayout toggleRow = new LinearLayout(app);
        toggleRow.setOrientation(LinearLayout.HORIZONTAL);
        addToggleChip(app, toggleRow, "B", s.bold, on -> { s.bold = on; refreshPreview.run(); });
        addToggleChip(app, toggleRow, "I", s.italic, on -> { s.italic = on; refreshPreview.run(); });
        addToggleChip(app, toggleRow, "U", s.underline, on -> { s.underline = on; refreshPreview.run(); });
        addToggleChip(app, toggleRow, "S̶", s.strikethrough, on -> { s.strikethrough = on; refreshPreview.run(); });
        addToggleChip(app, toggleRow, "AA", s.allCaps, on -> { s.allCaps = on; refreshPreview.run(); });
        addLabeledRow(app, stylePage, "Style", toggleRow);

        // Alignment (Left / Center / Right / Justify)
        TextView[] alignChips = addEnumRow(app, stylePage, "Alignment", TextSettings.Align.values(),
                a -> a.label, s.align, a -> { s.align = a; refreshPreview.run(); });
        Runnable refreshJustifyHint = () -> {
            // Highlight Justify availability clearly when text has multiple lines.
            boolean multi = s.isMultiLine();
            alignChips[3].setAlpha(multi ? 1.0f : 0.45f);
        };
        refreshJustifyHint.run();

        // Direction (Horizontal / Vertical)
        addEnumRow(app, stylePage, "Direction", TextSettings.Direction.values(),
                d -> d.label, s.direction, d -> { s.direction = d; refreshPreview.run(); });

        addSlider(app, stylePage, "Letter spacing", -15, 100, Math.round(s.letterSpacing * 100), "%",
                v -> { s.letterSpacing = v / 100f; refreshPreview.run(); });
        addSlider(app, stylePage, "Line spacing", 70, 250, Math.round(s.lineSpacing * 100), "%",
                v -> { s.lineSpacing = v / 100f; refreshPreview.run(); });

        CheckBox newLayerBox = new CheckBox(app);
        newLayerBox.setText("Place on a new layer (default: current layer)");
        newLayerBox.setTextColor(Color.BLACK);
        newLayerBox.setTextSize(14);
        newLayerBox.setChecked(s.newLayer);
        newLayerBox.setOnCheckedChangeListener((b, checked) -> {
            s.newLayer = checked;
            app.prefs.setTextNewLayerDefault(checked);
        });
        stylePage.addView(newLayerBox, new LinearLayout.LayoutParams(-1, -2));

        // ===== TAB 1: FILL & FRAME =====
        LinearLayout fillPage = tabPages[1];
        addShadeRow(app, fillPage, "Text shade", s.fillShade, app.paint.gray,
                sh -> { s.fillShade = sh; s.eraseMode = false; refreshPreview.run(); });
        addSlider(app, fillPage, "Opacity", 5, 100, s.opacity, "%",
                v -> { s.opacity = v; refreshPreview.run(); });

        LinearLayout modeRow = new LinearLayout(app);
        modeRow.setOrientation(LinearLayout.HORIZONTAL);
        addToggleChip(app, modeRow, "Glaze", s.transparentGlaze, on -> { s.transparentGlaze = on; refreshPreview.run(); });
        addToggleChip(app, modeRow, "Cutout / Erase", s.eraseMode, on -> { s.eraseMode = on; refreshPreview.run(); });
        addToggleChip(app, modeRow, "Hollow outline", s.hollowFill, on -> {
            s.hollowFill = on;
            if (on && s.outlineWidth == 0) s.outlineWidth = 4;
            refreshPreview.run();
        });
        addLabeledRow(app, fillPage, "Mode", modeRow);

        addSlider(app, fillPage, "Outline width", 0, 40, s.outlineWidth, " px",
                v -> { s.outlineWidth = v; refreshPreview.run(); });
        addShadeRow(app, fillPage, "Outline shade", s.outlineShade, 255,
                sh -> { s.outlineShade = sh; refreshPreview.run(); });

        addEnumRow(app, fillPage, "Backing frame", TextSettings.Backing.values(),
                b -> b.label, s.backing, b -> { s.backing = b; refreshPreview.run(); });
        addShadeRow(app, fillPage, "Frame shade", s.backingShade, 255,
                sh -> { s.backingShade = sh; refreshPreview.run(); });
        addSlider(app, fillPage, "Frame padding", 8, 80, s.backingPadding, " px",
                v -> { s.backingPadding = v; refreshPreview.run(); });

        // ===== TAB 2: 3D & ANGLE =====
        LinearLayout effectPage = tabPages[2];
        addEnumRow(app, effectPage, "3D effect", TextSettings.Effect3D.values(),
                e -> e.label, s.effect3D, e -> { s.effect3D = e; refreshPreview.run(); });
        addSlider(app, effectPage, "Depth / distance", 0, 100, s.effectDepth, " px",
                v -> { s.effectDepth = v; refreshPreview.run(); });
        addSlider(app, effectPage, "Light / depth angle", 0, 355, s.effectAngle, "°",
                v -> { s.effectAngle = v; refreshPreview.run(); });
        addSlider(app, effectPage, "Shadow softness", 0, 30, s.effectSoftness, " px",
                v -> { s.effectSoftness = v; refreshPreview.run(); });
        addShadeRow(app, effectPage, "Effect shade", s.effectShade, 140,
                sh -> { s.effectShade = sh; refreshPreview.run(); });
        addSlider(app, effectPage, "Slant / shear", -45, 45, s.slantAngle, "°",
                v -> { s.slantAngle = v; refreshPreview.run(); });
        addEnumRow(app, effectPage, "Perspective", TextSettings.Perspective.values(),
                p -> p.label, s.perspective, p -> { s.perspective = p; refreshPreview.run(); });
        addSlider(app, effectPage, "Perspective tilt", 0, 100, s.perspectiveStrength, "%",
                v -> { s.perspectiveStrength = v; refreshPreview.run(); });

        // ===== TAB 3: SHAPE & PATH =====
        LinearLayout warpPage = tabPages[3];
        LinearLayout pathControls = new LinearLayout(app);
        pathControls.setOrientation(LinearLayout.VERTICAL);

        Button drawPathBtn = new Button(app);
        drawPathBtn.setTextColor(Color.WHITE);
        drawPathBtn.setBackground(chipBg(app, true));
        drawPathBtn.setTextSize(14);
        drawPathBtn.setTypeface(null, Typeface.BOLD);
        LinearLayout.LayoutParams dpbLp = new LinearLayout.LayoutParams(-1, -2);
        dpbLp.topMargin = app.dp(6);
        dpbLp.bottomMargin = app.dp(6);
        pathControls.addView(drawPathBtn, dpbLp);

        TextView pathHint = new TextView(app);
        pathHint.setTextColor(Color.rgb(70, 70, 70));
        pathHint.setTextSize(12);
        pathControls.addView(pathHint, new LinearLayout.LayoutParams(-1, -2));

        addSlider(app, pathControls, "Start position along path", 0, 100,
                Math.round(s.pathStartFraction * 100), "%",
                v -> { s.pathStartFraction = v / 100f; refreshPreview.run(); });
        addSlider(app, pathControls, "Offset from path", -80, 80,
                Math.round(s.pathOffsetPx), " px",
                v -> { s.pathOffsetPx = v; refreshPreview.run(); });

        CheckBox reverseBox = new CheckBox(app);
        reverseBox.setText("Reverse text direction along path");
        reverseBox.setTextColor(Color.BLACK);
        reverseBox.setChecked(s.pathReverse);
        reverseBox.setOnCheckedChangeListener((b, on) -> { s.pathReverse = on; refreshPreview.run(); });
        pathControls.addView(reverseBox, new LinearLayout.LayoutParams(-1, -2));

        Runnable refreshPathControls = () -> {
            boolean custom = s.warp.customPath;
            pathControls.setVisibility(custom ? View.VISIBLE : View.GONE);
            if (custom) {
                boolean lasso = s.warp == TextSettings.Warp.LASSO_WRAP;
                drawPathBtn.setText(lasso
                        ? (s.hasCustomPath() ? "Redraw Lasso Loop on Canvas" : "Draw Lasso Loop on Canvas")
                        : (s.hasCustomPath() ? "Redraw Curve on Canvas" : "Draw Curve on Canvas"));
                pathHint.setText(lasso
                        ? "Draw a closed lasso loop around your artwork. After wrapping, drag the 'Start' handle anywhere around the loop."
                        : "Draw a freehand curve on the canvas. After placing, drag the 'Start' handle along the curve.");
            }
        };

        drawPathBtn.setOnClickListener(v -> {
            s.text = input.getText().toString();
            if (s.text.trim().isEmpty()) s.text = "Text";
            boolean closed = s.warp == TextSettings.Warp.LASSO_WRAP;
            s.pathClosed = closed;
            dialog.dismiss();
            callbacks.onCapturePath(s, closed);
        });

        addEnumRow(app, warpPage, "Follow shape / warp", TextSettings.Warp.values(),
                w -> w.label, s.warp, w -> {
                    s.warp = w;
                    s.pathClosed = (w == TextSettings.Warp.LASSO_WRAP);
                    refreshPathControls.run();
                    refreshPreview.run();
                });
        addSlider(app, warpPage, "Bend / warp strength", 0, 100, s.warpStrength, "%",
                v -> { s.warpStrength = v; refreshPreview.run(); });
        addSlider(app, warpPage, "Wave cycles", 1, 6, s.warpFrequency, "",
                v -> { s.warpFrequency = v; refreshPreview.run(); });
        warpPage.addView(pathControls, new LinearLayout.LayoutParams(-1, -2));
        refreshPathControls.run();

        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence cs, int st, int c, int a) { }
            @Override public void onTextChanged(CharSequence cs, int st, int b, int c) { }
            @Override public void afterTextChanged(Editable e) {
                s.text = e.toString();
                refreshJustifyHint.run();
                refreshPreview.run();
            }
        });

        // 5. Action Bar: Cancel/Discard & Place on Canvas
        LinearLayout actions = new LinearLayout(app);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.END);
        LinearLayout.LayoutParams actLp = new LinearLayout.LayoutParams(-1, -2);
        actLp.topMargin = app.dp(8);

        Button cancelBtn = new Button(app);
        cancelBtn.setText(editingExisting ? "Discard" : "Cancel");
        cancelBtn.setTextColor(Color.BLACK);
        cancelBtn.setBackground(chipBg(app, false));
        cancelBtn.setPadding(app.dp(14), app.dp(8), app.dp(14), app.dp(8));
        cancelBtn.setOnClickListener(v -> {
            dialog.dismiss();
            if (editingExisting) callbacks.onDiscard();
        });

        Button placeBtn = new Button(app);
        placeBtn.setText(editingExisting ? "Update on Canvas" : "Place on Canvas");
        placeBtn.setTextColor(Color.WHITE);
        placeBtn.setBackground(chipBg(app, true));
        placeBtn.setTypeface(null, Typeface.BOLD);
        placeBtn.setPadding(app.dp(18), app.dp(8), app.dp(18), app.dp(8));
        placeBtn.setOnClickListener(v -> {
            s.text = input.getText().toString();
            if (s.text.trim().isEmpty()) {
                app.message("Enter some text first.");
                return;
            }
            if (s.warp.customPath && !s.hasCustomPath()) {
                boolean closed = s.warp == TextSettings.Warp.LASSO_WRAP;
                s.pathClosed = closed;
                dialog.dismiss();
                callbacks.onCapturePath(s, closed);
                return;
            }
            dialog.dismiss();
            callbacks.onPlaceOnCanvas(s);
        });

        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(-2, -2);
        cLp.rightMargin = app.dp(8);
        actions.addView(cancelBtn, cLp);
        actions.addView(placeBtn, new LinearLayout.LayoutParams(-2, -2));
        root.addView(actions, actLp);

        selectTab.run();
        refreshPreview.run();
        dialog.show();
        app.orientDialog(dialog, 520);
    }

    // --- Compact UI Helpers ---

    private static void addLabeledRow(PaintActivity app, LinearLayout parent, String label, View content) {
        TextView lbl = new TextView(app);
        lbl.setText(label);
        lbl.setTextColor(Color.BLACK);
        lbl.setTextSize(13);
        lbl.setTypeface(null, Typeface.BOLD);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = app.dp(6);
        lp.bottomMargin = app.dp(3);
        parent.addView(lbl, lp);
        parent.addView(content, new LinearLayout.LayoutParams(-1, -2));
    }

    private static void addToggleChip(PaintActivity app, LinearLayout row, String label,
                                      boolean initial, Consumer<Boolean> onToggle) {
        final boolean[] state = {initial};
        TextView chip = new TextView(app);
        chip.setText(label);
        chip.setTextSize(13);
        chip.setTypeface(null, Typeface.BOLD);
        chip.setGravity(Gravity.CENTER);
        chip.setPadding(app.dp(10), app.dp(7), app.dp(10), app.dp(7));
        chip.setBackground(chipBg(app, state[0]));
        chip.setTextColor(state[0] ? Color.WHITE : Color.BLACK);
        chip.setOnClickListener(v -> {
            state[0] = !state[0];
            chip.setBackground(chipBg(app, state[0]));
            chip.setTextColor(state[0] ? Color.WHITE : Color.BLACK);
            onToggle.accept(state[0]);
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.rightMargin = app.dp(6);
        row.addView(chip, lp);
    }

    private interface LabelOf<T> { String of(T item); }

    private static <T> TextView[] addEnumRow(PaintActivity app, LinearLayout parent, String label,
                                             T[] values, LabelOf<T> labelOf, T initial, Consumer<T> onSelect) {
        HorizontalScrollView scroll = new HorizontalScrollView(app);
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(app);
        row.setOrientation(LinearLayout.HORIZONTAL);
        TextView[] chips = new TextView[values.length];
        for (int i = 0; i < values.length; i++) {
            final int idx = i;
            T item = values[i];
            TextView chip = new TextView(app);
            chip.setText(labelOf.of(item));
            chip.setTextSize(13);
            chip.setTypeface(null, Typeface.BOLD);
            chip.setPadding(app.dp(10), app.dp(7), app.dp(10), app.dp(7));
            boolean on = item == initial;
            chip.setBackground(chipBg(app, on));
            chip.setTextColor(on ? Color.WHITE : Color.BLACK);
            chip.setOnClickListener(v -> {
                for (int j = 0; j < values.length; j++) {
                    boolean active = (j == idx);
                    chips[j].setBackground(chipBg(app, active));
                    chips[j].setTextColor(active ? Color.WHITE : Color.BLACK);
                }
                onSelect.accept(item);
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.rightMargin = app.dp(6);
            chips[i] = chip;
            row.addView(chip, lp);
        }
        scroll.addView(row);
        addLabeledRow(app, parent, label, scroll);
        return chips;
    }

    private static void addShadeRow(PaintActivity app, LinearLayout parent, String label,
                                    int initialShade, int paletteShade, Consumer<Integer> onPick) {
        int[] shades = {0, 64, 128, 192, 255, paletteShade};
        String[] names = {"Black", "Dark", "Mid", "Light", "White", "Active"};
        LinearLayout row = new LinearLayout(app);
        row.setOrientation(LinearLayout.HORIZONTAL);
        TextView[] chips = new TextView[shades.length];
        for (int i = 0; i < shades.length; i++) {
            final int idx = i;
            final int sh = shades[i];
            TextView chip = new TextView(app);
            chip.setText(names[i]);
            chip.setTextSize(12);
            chip.setTypeface(null, Typeface.BOLD);
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(app.dp(8), app.dp(7), app.dp(8), app.dp(7));
            boolean selected = Math.abs(sh - initialShade) <= 8 && (i < 5 || initialShade == paletteShade);
            styleShadeChip(app, chip, sh, selected);
            chip.setOnClickListener(v -> {
                for (int j = 0; j < shades.length; j++) {
                    styleShadeChip(app, chips[j], shades[j], j == idx);
                }
                onPick.accept(sh);
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
            if (i > 0) lp.leftMargin = app.dp(4);
            chips[i] = chip;
            row.addView(chip, lp);
        }
        addLabeledRow(app, parent, label, row);
    }

    private static void styleShadeChip(PaintActivity app, TextView chip, int shade, boolean selected) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.rgb(shade, shade, shade));
        bg.setStroke(app.dp(selected ? 3f : 1.2f), Color.BLACK);
        bg.setCornerRadius(app.dp(4));
        chip.setBackground(bg);
        chip.setTextColor(shade < 130 ? Color.WHITE : Color.BLACK);
    }

    private static void addSlider(PaintActivity app, LinearLayout parent, String label,
                                  int min, int max, int initial, String unit, Consumer<Integer> onChange) {
        LinearLayout head = new LinearLayout(app);
        head.setOrientation(LinearLayout.HORIZONTAL);
        TextView title = new TextView(app);
        title.setText(label);
        title.setTextColor(Color.BLACK);
        title.setTextSize(13);
        title.setTypeface(null, Typeface.BOLD);
        TextView val = new TextView(app);
        val.setText(initial + unit);
        val.setTextColor(Color.BLACK);
        val.setTextSize(13);
        head.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        head.addView(val, new LinearLayout.LayoutParams(-2, -2));

        LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(-1, -2);
        hLp.topMargin = app.dp(6);
        parent.addView(head, hLp);

        SeekBar bar = new SeekBar(app);
        bar.setMax(max - min);
        bar.setProgress(Math.max(0, Math.min(max - min, initial - min)));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                int v = min + progress;
                val.setText(v + unit);
                if (fromUser) onChange.accept(v);
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) { }
            @Override public void onStopTrackingTouch(SeekBar seekBar) { }
        });
        parent.addView(bar, new LinearLayout.LayoutParams(-1, -2));
    }

    private static GradientDrawable boxBg(PaintActivity app, int fill) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(fill);
        bg.setStroke(app.dp(1.5f), Color.BLACK);
        bg.setCornerRadius(app.dp(4));
        return bg;
    }

    private static GradientDrawable chipBg(PaintActivity app, boolean active) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(active ? Color.BLACK : Color.WHITE);
        bg.setStroke(app.dp(1.5f), Color.BLACK);
        bg.setCornerRadius(app.dp(4));
        return bg;
    }
}
