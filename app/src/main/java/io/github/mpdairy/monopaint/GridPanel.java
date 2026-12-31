package io.github.mpdairy.monopaint;

import android.graphics.Color;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import io.github.mpdairy.fasteink.PanelCoordinates;

/**
 * The Guide Grid popup: quick toggles for visibility, guided drawing lock, and on-canvas
 * handle editing; type selector (Grid, Isometric, Curvilinear with 3 variants, 1/2/3-point
 * perspective); spacing, density, angle, VP spread, above/below placement, and opacity.
 */
final class GridPanel {
    private final PaintActivity app;
    private final ToolButton trigger;
    private final ToneDocument document;
    final PopupWindow popup;

    private boolean reopening;

    GridPanel(PaintActivity app, ToolButton trigger) {
        this.app = app;
        this.trigger = trigger;
        this.document = app.pad.document;

        DrawingGuide.Config rawGuide = document.guide();
        DrawingGuide.Config cfg = rawGuide.materialize(document.width, document.height);
        if (!rawGuide.configured) {
            cfg = cfg.withOpacity(app.prefs.defaultGridOpacity())
                    .withLineThickness(app.prefs.defaultGridLineThickness());
        }
        if (!document.guide().equals(cfg)) {
            document.setGuide(cfg);
        }

        LinearLayout rows = new LinearLayout(app);
        rows.setOrientation(LinearLayout.VERTICAL);
        rows.setPadding(dp(10), dp(8), dp(10), dp(10));
        rows.setBackground(Ui.outline(dp(2), Color.BLACK, 0));

        // Title + Done
        LinearLayout header = new LinearLayout(app);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(app);
        title.setText("Guide grid");
        title.setTextColor(Color.BLACK);
        title.setTextSize(18);
        title.setTypeface(null, Typeface.BOLD);
        title.setPadding(dp(4), dp(2), dp(8), dp(4));
        header.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        ToolButton done = actionButton("Done", this::dismiss, false);
        Tooltips.set(done, "grid.done");
        header.addView(done, new LinearLayout.LayoutParams(dp(76), dp(42)));
        rows.addView(header);

        // Quick-toggle row: Show Grid | Lock Guide | Edit Handles
        LinearLayout quick = new LinearLayout(app);
        quick.setBaselineAligned(false);
        quick.setGravity(Gravity.CENTER_VERTICAL);
        quick.setPadding(0, dp(4), 0, dp(6));
        ToolButton showBtn = actionButton(cfg.visible ? "Grid: on" : "Grid: off", () -> {
            update(document.guide().withVisible(!document.guide().visible, document.width, document.height), true);
            reopen();
        }, cfg.visible);
        Tooltips.set(showBtn, "grid.visible");
        ToolButton lockBtn = actionButton(cfg.locked ? "Locked" : "Unlocked", () -> {
            update(document.guide().withLocked(!document.guide().locked, document.width, document.height), true);
            reopen();
        }, cfg.locked);
        Tooltips.set(lockBtn, "grid.lock");
        ToolButton editBtn = actionButton(app.pad.editingGuide ? "Done edit" : "Edit handles", () -> {
            boolean nextEdit = !app.pad.editingGuide;
            dismiss();
            app.setGuideEditing(nextEdit);
        }, app.pad.editingGuide);
        Tooltips.set(editBtn, "grid.edit_handles");
        addEqualRow(quick, showBtn, lockBtn, editBtn);
        rows.addView(quick);

        rows.addView(SettingsForm.hintText(app,
                "Locked guides your strokes (and eraser) anywhere between grid lines, even when the grid is hidden."));

        divider(rows);

        // Grid Type selector (2 rows × 3 buttons)
        sectionLabel(rows, "Grid type");
        DrawingGuide.Type[] allTypes = DrawingGuide.Type.values();
        for (int rowIdx = 0; rowIdx < 2; rowIdx++) {
            LinearLayout typeRow = new LinearLayout(app);
            typeRow.setBaselineAligned(false);
            typeRow.setGravity(Gravity.CENTER_VERTICAL);
            typeRow.setPadding(0, dp(2), 0, dp(2));
            for (int col = 0; col < 3; col++) {
                DrawingGuide.Type t = allTypes[rowIdx * 3 + col];
                boolean selected = cfg.type == t;
                ToolButton b = actionButton(t.label, () -> {
                    DrawingGuide.Config next = document.guide().withType(t, document.width, document.height);
                    if (!next.visible) next = next.withVisible(true, document.width, document.height);
                    update(next, true);
                    reopen();
                }, selected);
                Tooltips.set(b, typeTooltipKey(t));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(44), 1);
                if (col > 0) lp.leftMargin = dp(4);
                typeRow.addView(b, lp);
            }
            rows.addView(typeRow);
        }

        divider(rows);

        // Type-specific controls
        buildTypeControls(rows, cfg);

        divider(rows);

        // Placement (Above / Below artwork)
        sectionLabel(rows, "Placement");
        RadioGroup placement = SettingsForm.pair(app, "Above artwork", "Below artwork", !cfg.aboveArtwork,
                below -> update(document.guide().withAboveArtwork(!below), true));
        Tooltips.set(placement.getChildAt(0), "grid.above");
        Tooltips.set(placement.getChildAt(1), "grid.below");
        rows.addView(placement);

        // Opacity slider + default/reset controls
        addSliderWithDefaults(rows, "Grid darkness", cfg.opacity + "%",
                DrawingGuide.MAX_OPACITY - DrawingGuide.MIN_OPACITY,
                cfg.opacity - DrawingGuide.MIN_OPACITY,
                "grid.opacity", "grid.opacity_set_default", "grid.opacity_reset_default",
                progress -> {
                    int val = DrawingGuide.MIN_OPACITY + progress;
                    update(document.guide().withOpacity(val), false);
                    return val + "%";
                },
                () -> document.guide().opacity != app.prefs.defaultGridOpacity(),
                () -> {
                    app.prefs.setDefaultGridOpacity(document.guide().opacity);
                    app.recovery();
                },
                () -> {
                    int def = app.prefs.defaultGridOpacity();
                    update(document.guide().withOpacity(def), true);
                    return def - DrawingGuide.MIN_OPACITY;
                },
                () -> app.prefs.defaultGridOpacity() + "%");

        // Line thickness slider + default/reset controls
        addSliderWithDefaults(rows, "Line thickness", cfg.lineThickness + " px",
                DrawingGuide.MAX_LINE_THICKNESS - DrawingGuide.MIN_LINE_THICKNESS,
                cfg.lineThickness - DrawingGuide.MIN_LINE_THICKNESS,
                "grid.thickness", "grid.thickness_set_default", "grid.thickness_reset_default",
                progress -> {
                    int val = DrawingGuide.MIN_LINE_THICKNESS + progress;
                    update(document.guide().withLineThickness(val), false);
                    return val + " px";
                },
                () -> document.guide().lineThickness != app.prefs.defaultGridLineThickness(),
                () -> {
                    app.prefs.setDefaultGridLineThickness(document.guide().lineThickness);
                    app.recovery();
                },
                () -> {
                    int def = app.prefs.defaultGridLineThickness();
                    update(document.guide().withLineThickness(def), true);
                    return def - DrawingGuide.MIN_LINE_THICKNESS;
                },
                () -> app.prefs.defaultGridLineThickness() + " px");

        // Reset positions button
        ToolButton resetBtn = actionButton("Reset grid positions", () -> {
            update(document.guide().resetGeometry(document.width, document.height), true);
            reopen();
        }, false);
        Tooltips.set(resetBtn, "grid.reset");
        LinearLayout.LayoutParams resetLp = new LinearLayout.LayoutParams(-1, dp(44));
        resetLp.topMargin = dp(6);
        rows.addView(resetBtn, resetLp);

        SettingsForm.style(rows, app.prefs.largeSettingsText());

        ScrollView scroll = new ScrollView(app);
        scroll.addView(rows);
        popup = Popups.create(scroll, app.appTurn());
        RectF anchor = Popups.bounds(app.root, trigger);
        int rootWidth = app.root.getWidth(), rootHeight = app.root.getHeight();
        int width = Math.min(dp(app.prefs.largeSettingsText() ? 420 : 380), rootWidth);
        int height = Math.min(Popups.measuredHeight(scroll, width, 0), rootHeight);
        float left = app.toolboxRight && !app.landscape ? anchor.left - width : anchor.right;
        float top = app.landscape ? anchor.bottom : anchor.top;
        RectF bounds = Popups.rect(Popups.clamp(left, 0, rootWidth - width),
                Popups.clamp(top, 0, rootHeight - height), width, height);
        RectF panelArea = new RectF(bounds);
        PanelCoordinates.fromView(app.root).mapRect(panelArea);
        popup.setOnDismissListener(() -> {
            if (app.gridPopup == popup) app.gridPopup = null;
            if (!reopening) {
                if (!app.layerFeedback.takeFastInk().isEmpty()) app.pad.eraseFastInk(panelArea);
                app.layerFeedback.close();
                app.refreshGridUi();
                app.pad.post(app.pad::connectDisplay);
            }
        });
        app.gridPopup = popup;
        app.pad.disconnectDisplay();
        Popups.show(popup, app.root, bounds);
    }

    private void buildTypeControls(LinearLayout rows, DrawingGuide.Config cfg) {
        switch (cfg.type) {
            case ORTHOGONAL: {
                sectionLabel(rows, "Grid style");
                RadioGroup style = SettingsForm.pair(app, "Lines", "Dots", cfg.dots,
                        dots -> update(document.guide().withDots(dots), true));
                Tooltips.set(style.getChildAt(0), "grid.style_lines");
                Tooltips.set(style.getChildAt(1), "grid.style_dots");
                rows.addView(style);

                sectionLabel(rows, "Size presets (at 300 PPI)");
                addSpacingPresetRow(rows, cfg.spacing,
                        new String[]{"2 mm", "4 mm", "5 mm", "10 mm"},
                        new int[]{24, 47, 59, 118});
                addSpacingPresetRow(rows, cfg.spacing,
                        new String[]{"1/8\"", "1/4\"", "1/2\"", "1\""},
                        new int[]{38, 75, 150, 300});

                addSlider(rows, "Spacing", cfg.spacing + " px",
                        DrawingGuide.MAX_SPACING - DrawingGuide.MIN_SPACING,
                        cfg.spacing - DrawingGuide.MIN_SPACING,
                        "grid.spacing",
                        progress -> {
                            int v = DrawingGuide.MIN_SPACING + progress;
                            update(document.guide().withSpacing(v), false);
                            return v + " px";
                        });

                int angleInt = Math.round(cfg.angleDeg);
                addSlider(rows, "Angle", angleInt + "°",
                        180, angleInt + 90,
                        "grid.angle",
                        progress -> {
                            int deg = progress - 90;
                            update(document.guide().withAngleDeg(deg), false);
                            return deg + "°";
                        });
                break;
            }
            case ISOMETRIC: {
                addSlider(rows, "Spacing", cfg.spacing + " px",
                        DrawingGuide.MAX_SPACING - DrawingGuide.MIN_SPACING,
                        cfg.spacing - DrawingGuide.MIN_SPACING,
                        "grid.spacing",
                        progress -> {
                            int v = DrawingGuide.MIN_SPACING + progress;
                            update(document.guide().withSpacing(v), false);
                            return v + " px";
                        });

                int isoInt = Math.round(cfg.isoAngleDeg);
                addSlider(rows, "Angle", isoInt + "°",
                        (int) (DrawingGuide.MAX_ISO_ANGLE - DrawingGuide.MIN_ISO_ANGLE),
                        isoInt - (int) DrawingGuide.MIN_ISO_ANGLE,
                        "grid.iso_angle",
                        progress -> {
                            int deg = (int) DrawingGuide.MIN_ISO_ANGLE + progress;
                            update(document.guide().withIsoAngleDeg(deg), false);
                            return deg + "°";
                        });

                CheckBox verts = new CheckBox(app);
                verts.setText("Show & guide vertical lines");
                verts.setChecked(cfg.isoVerticals);
                verts.setOnCheckedChangeListener((b, checked) -> update(document.guide().withIsoVerticals(checked), true));
                Tooltips.set(verts, "grid.iso_verticals");
                rows.addView(verts);
                break;
            }
            case CURVILINEAR: {
                sectionLabel(rows, "Curvilinear variation");
                LinearLayout varRow = new LinearLayout(app);
                varRow.setBaselineAligned(false);
                varRow.setGravity(Gravity.CENTER_VERTICAL);
                varRow.setPadding(0, dp(2), 0, dp(4));
                DrawingGuide.CurvilinearVariant[] variants = DrawingGuide.CurvilinearVariant.values();
                for (int i = 0; i < variants.length; i++) {
                    DrawingGuide.CurvilinearVariant v = variants[i];
                    boolean varSel = cfg.curvilinearVariant == v;
                    ToolButton b = actionButton(v.shortLabel, () -> {
                        update(document.guide().withCurvilinearVariant(v), true);
                        reopen();
                    }, varSel);
                    Tooltips.set(b, variantTooltipKey(v));
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(44), 1);
                    if (i > 0) lp.leftMargin = dp(4);
                    varRow.addView(b, lp);
                }
                rows.addView(varRow);

                addSlider(rows, "Divisions", String.valueOf(cfg.curvilinearBands),
                        24 - DrawingGuide.MIN_DENSITY,
                        cfg.curvilinearBands - DrawingGuide.MIN_DENSITY,
                        "grid.density",
                        progress -> {
                            int val = DrawingGuide.MIN_DENSITY + progress;
                            update(document.guide().withCurvilinearBands(val), false);
                            return String.valueOf(val);
                        });

                int maxRad = Math.max(200, Math.round(Math.max(document.width, document.height) * 0.9f));
                int minRad = (int) DrawingGuide.MIN_RADIUS;
                int curRad = Math.max(minRad, Math.min(maxRad, Math.round(cfg.radius)));
                addSlider(rows, "Size", curRad + " px",
                        maxRad - minRad, curRad - minRad,
                        "grid.radius",
                        progress -> {
                            int r = minRad + progress;
                            update(document.guide().withRadius(r), false);
                            return r + " px";
                        });

                int angleInt = Math.round(cfg.angleDeg);
                addSlider(rows, "Rotation", angleInt + "°",
                        180, angleInt + 90,
                        "grid.angle",
                        progress -> {
                            int deg = progress - 90;
                            update(document.guide().withAngleDeg(deg), false);
                            return deg + "°";
                        });

                CheckBox horizon = new CheckBox(app);
                horizon.setText("Highlight horizon / frame");
                horizon.setChecked(cfg.showHorizon);
                horizon.setOnCheckedChangeListener((b, checked) -> update(document.guide().withShowHorizon(checked), true));
                Tooltips.set(horizon, "grid.horizon");
                rows.addView(horizon);
                break;
            }
            case PERSPECTIVE_1PT:
            case PERSPECTIVE_2PT:
            case PERSPECTIVE_3PT: {
                addSlider(rows, "Lines per VP", String.valueOf(cfg.perspectiveRays),
                        DrawingGuide.MAX_DENSITY - 6,
                        cfg.perspectiveRays - 6,
                        "grid.density",
                        progress -> {
                            int val = 6 + progress;
                            update(document.guide().withPerspectiveRays(val), false);
                            return String.valueOf(val);
                        });

                if (cfg.type == DrawingGuide.Type.PERSPECTIVE_2PT || cfg.type == DrawingGuide.Type.PERSPECTIVE_3PT) {
                    int minSpread = 80;
                    int maxSpread = Math.max(document.width * 2, 1600);
                    int curHalf = Math.round((float) Math.hypot(cfg.vp2X - cfg.vp1X, cfg.vp2Y - cfg.vp1Y) * 0.5f);
                    curHalf = Math.max(minSpread, Math.min(maxSpread, curHalf));
                    int pct = Math.round(curHalf * 200f / Math.max(1, document.width));
                    addSlider(rows, "VP1–VP2 spread", pct + "%",
                            maxSpread - minSpread, curHalf - minSpread,
                            "grid.vp_spread",
                            progress -> {
                                float half = minSpread + progress;
                                update(document.guide().withVpSpread(half), false);
                                return Math.round(half * 200f / Math.max(1, document.width)) + "%";
                            });
                }

                if (cfg.type == DrawingGuide.Type.PERSPECTIVE_3PT) {
                    float midY = (cfg.vp1Y + cfg.vp2Y) * 0.5f;
                    int maxOff = Math.max(document.height * 2, 1600);
                    int curOff = Math.round(cfg.vp3Y - midY);
                    curOff = Math.max(-maxOff, Math.min(maxOff, curOff));
                    String initText = curOff < 0 ? "Up " + (-curOff) : "Down " + curOff;
                    addSlider(rows, "VP3 vertical", initText,
                            maxOff * 2, curOff + maxOff,
                            "grid.vp3_offset",
                            progress -> {
                                int off = progress - maxOff;
                                if (Math.abs(off) < 60) off = off < 0 ? -60 : 60;
                                update(document.guide().withVp3Offset(off), false);
                                return off < 0 ? "Up " + (-off) : "Down " + off;
                            });
                }

                CheckBox horizon = new CheckBox(app);
                horizon.setText("Show horizon line");
                horizon.setChecked(cfg.showHorizon);
                horizon.setOnCheckedChangeListener((b, checked) -> update(document.guide().withShowHorizon(checked), true));
                Tooltips.set(horizon, "grid.horizon");
                rows.addView(horizon);

                CheckBox lockHoriz = new CheckBox(app);
                lockHoriz.setText("Keep horizon level");
                lockHoriz.setChecked(cfg.lockHorizon);
                lockHoriz.setOnCheckedChangeListener((b, checked) -> update(document.guide().withLockHorizon(checked), true));
                Tooltips.set(lockHoriz, "grid.lock_horizon");
                rows.addView(lockHoriz);

                rows.addView(SettingsForm.hintText(app,
                        "Tap Edit Handles to drag vanishing points directly on the canvas (zoom out to drag off-page)."));
                break;
            }
        }
    }

    private interface SliderUpdate {
        String onValue(int progress);
    }

    private void addSliderWithDefaults(LinearLayout rows, String name, String initialValue, int max, int progress,
                                       String tooltipKey, String setDefaultTip, String resetDefaultTip,
                                       SliderUpdate onChange,
                                       java.util.function.BooleanSupplier isModified,
                                       Runnable onSetDefault,
                                       java.util.function.IntSupplier onResetProgress,
                                       java.util.function.Supplier<String> resetLabelValue) {
        TextView label = new TextView(app);
        label.setText(name + "\n" + initialValue);
        SeekBar bar = new SeekBar(app);
        bar.setContentDescription(name);
        bar.setMax(Math.max(1, max));
        bar.setProgress(Math.max(0, Math.min(max, progress)));
        SettingsForm.sliderRow(rows, label, bar, app.prefs.largeSettingsText());
        View row = rows.getChildAt(rows.getChildCount() - 1);
        Tooltips.set(row, tooltipKey);
        Tooltips.set(bar, tooltipKey);

        LinearLayout btnRow = new LinearLayout(app);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setPadding(0, dp(2), 0, dp(6));

        ToolButton[] holders = new ToolButton[2];
        Runnable syncButtons = () -> {
            boolean mod = isModified.getAsBoolean();
            for (ToolButton b : holders) {
                if (b == null) continue;
                b.setEnabled(mod);
                b.setAlpha(mod ? 1f : 0.4f);
            }
        };

        ToolButton setDefBtn = actionButton("Use as default", () -> {
            onSetDefault.run();
            syncButtons.run();
        }, false);
        Tooltips.set(setDefBtn, setDefaultTip);
        ToolButton resetDefBtn = actionButton("Reset to default", () -> {
            int nextProgress = onResetProgress.getAsInt();
            bar.setProgress(Math.max(0, Math.min(max, nextProgress)));
            label.setText(name + "\n" + resetLabelValue.get());
            syncButtons.run();
        }, false);
        Tooltips.set(resetDefBtn, resetDefaultTip);
        holders[0] = setDefBtn;
        holders[1] = resetDefBtn;

        LinearLayout.LayoutParams leftLp = new LinearLayout.LayoutParams(0, dp(38), 1);
        LinearLayout.LayoutParams rightLp = new LinearLayout.LayoutParams(0, dp(38), 1);
        rightLp.leftMargin = dp(4);
        btnRow.addView(setDefBtn, leftLp);
        btnRow.addView(resetDefBtn, rightLp);
        rows.addView(btnRow);
        syncButtons.run();

        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int value, boolean fromUser) {
                if (fromUser) {
                    label.setText(name + "\n" + onChange.onValue(value));
                    syncButtons.run();
                }
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {
                app.pad.refreshGuideDisplay();
                app.recovery();
                syncButtons.run();
            }
        });
    }

    private void addSlider(LinearLayout rows, String name, String initialValue, int max, int progress,
                           String tooltipKey, SliderUpdate onChange) {
        TextView label = new TextView(app);
        label.setText(name + "\n" + initialValue);
        SeekBar bar = new SeekBar(app);
        bar.setContentDescription(name);
        bar.setMax(Math.max(1, max));
        bar.setProgress(Math.max(0, Math.min(max, progress)));
        SettingsForm.sliderRow(rows, label, bar, app.prefs.largeSettingsText());
        View row = rows.getChildAt(rows.getChildCount() - 1);
        Tooltips.set(row, tooltipKey);
        Tooltips.set(bar, tooltipKey);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int value, boolean fromUser) {
                if (fromUser) label.setText(name + "\n" + onChange.onValue(value));
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {
                app.pad.refreshGuideDisplay();
                app.recovery();
            }
        });
    }

    private void update(DrawingGuide.Config next, boolean saveNow) {
        document.setGuide(next);
        app.refreshGridUi();
        if (saveNow) {
            app.pad.refreshGuideDisplay();
            app.recovery();
        }
    }

    private void sectionLabel(LinearLayout rows, String text) {
        TextView t = new TextView(app);
        t.setText(text);
        t.setTextColor(Color.BLACK);
        t.setTextSize(14);
        t.setTypeface(null, Typeface.BOLD);
        t.setPadding(dp(2), dp(4), 0, dp(2));
        rows.addView(t);
    }

    private void divider(LinearLayout rows) {
        View d = new View(app);
        d.setBackgroundColor(0xffcccccc);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(1));
        lp.setMargins(0, dp(6), 0, dp(6));
        rows.addView(d, lp);
    }

    private void addEqualRow(LinearLayout row, View... children) {
        for (int i = 0; i < children.length; i++) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(46), 1);
            if (i > 0) lp.leftMargin = dp(4);
            row.addView(children[i], lp);
        }
    }

    private void addSpacingPresetRow(LinearLayout rows, int currentSpacing, String[] labels, int[] pxValues) {
        LinearLayout row = new LinearLayout(app);
        row.setBaselineAligned(false);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(2), 0, dp(2));
        for (int i = 0; i < labels.length; i++) {
            final int px = pxValues[i];
            boolean selected = currentSpacing == px;
            ToolButton b = actionButton(labels[i], () -> {
                update(document.guide().withSpacing(px), true);
                reopen();
            }, selected);
            Tooltips.set(b, "grid.spacing_preset");
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(40), 1);
            if (i > 0) lp.leftMargin = dp(4);
            row.addView(b, lp);
        }
        rows.addView(row);
    }

    private ToolButton actionButton(String label, Runnable action, boolean active) {
        ToolButton button = new ToolButton(app, app);
        button.press.feedback = app.layerFeedback;
        button.setText(label);
        button.setAllCaps(false);
        button.setSingleLine(true);
        button.setEllipsize(android.text.TextUtils.TruncateAt.END);
        button.setGravity(Gravity.CENTER);
        button.setTextSize(13);
        button.setTextColor(Color.BLACK);
        button.setTypeface(null, active ? Typeface.BOLD : Typeface.NORMAL);
        button.setBackground(Ui.outline(active ? 0xffdddddd : Color.WHITE, dp(active ? 2 : 1), active ? Color.BLACK : 0xff888888, dp(4)));
        button.setPadding(dp(4), 0, dp(4), 0);
        button.setContentDescription(label);
        button.setOnClickListener(v -> action.run());
        return button;
    }

    private static String typeTooltipKey(DrawingGuide.Type t) {
        switch (t) {
            case ORTHOGONAL: return "grid.type.orthogonal";
            case ISOMETRIC: return "grid.type.isometric";
            case CURVILINEAR: return "grid.type.curvilinear";
            case PERSPECTIVE_1PT: return "grid.type.perspective_1pt";
            case PERSPECTIVE_2PT: return "grid.type.perspective_2pt";
            case PERSPECTIVE_3PT: return "grid.type.perspective_3pt";
            default: return "toolbar.grid";
        }
    }

    private static String variantTooltipKey(DrawingGuide.CurvilinearVariant v) {
        switch (v) {
            case FISHEYE_5PT: return "grid.curvilinear.5pt";
            case CYLINDER_4PT_V: return "grid.curvilinear.4pt_v";
            case CYLINDER_4PT_H: return "grid.curvilinear.4pt_h";
            default: return "grid.type.curvilinear";
        }
    }

    private int dp(float value) { return app.dp(value); }
    private void dismiss() { if (app.gridPopup != null) app.gridPopup.dismiss(); }
    private void reopen() { reopening = true; dismiss(); new GridPanel(app, trigger); }
}
