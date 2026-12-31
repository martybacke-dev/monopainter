package io.github.mpdairy.monopaint;

import android.annotation.SuppressLint;
import android.app.AlertDialog;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.SeekBar;
import android.widget.TextView;
import io.github.mpdairy.fasteink.FastEink;
import io.github.mpdairy.fasteink.Mode;
import io.github.mpdairy.fasteink.PanelCoordinates;
import io.github.mpdairy.fasteink.Session;

/**
 * Chooses the current page's paper/canvas texture, with an interactive dithered sample box
 * where the user can test pen pressure against the selected surface. Locked once the page
 * has any marks; also lets the user save the chosen texture as the default for new drawings.
 */
final class PaperTextureDialog {
    private final PaintActivity app;
    private final ToneDocument document;
    private final boolean locked;
    private PaperTexture.Config chosen;
    final AlertDialog dialog;

    PaperTextureDialog(PaintActivity app) {
        this(app, null);
    }

    PaperTextureDialog(PaintActivity app, Runnable onDismiss) {
        this.app = app;
        this.document = app.pad.document;
        this.locked = !document.isBlank();
        this.chosen = document.paperTexture();
        app.pad.suspend();

        LinearLayout content = new LinearLayout(app);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(20), dp(8), dp(20), dp(8));

        if (locked) {
            content.addView(SettingsForm.hintText(app,
                    "Paper texture is locked once drawing begins on this page. Clear the page or start a new page to choose a different texture."));
        } else {
            content.addView(SettingsForm.hintText(app,
                    "Try drawing in the box below to feel the texture. Choosing another texture clears your test marks."));
        }

        SampleCanvas sample = new SampleCanvas(app, locked);
        Tooltips.set(sample, "paper.sample");
        LinearLayout.LayoutParams sampleParams = new LinearLayout.LayoutParams(-1, dp(148));
        sampleParams.topMargin = dp(8);
        sampleParams.bottomMargin = dp(8);
        content.addView(sample, sampleParams);

        RadioGroup presets = new RadioGroup(app);
        presets.setOrientation(RadioGroup.VERTICAL);
        PaperTexture.Type[] types = PaperTexture.Type.values();
        int[] ids = new int[types.length];
        for (int i = 0; i < types.length; i++) {
            RadioButton option = new RadioButton(app);
            option.setId(View.generateViewId());
            ids[i] = option.getId();
            option.setText(types[i].label);
            option.setEnabled(!locked);
            Tooltips.set(option, paperTooltipKey(types[i]));
            presets.addView(option);
        }
        presets.check(ids[chosen.type.ordinal()]);
        content.addView(presets);

        LinearLayout sliders = new LinearLayout(app);
        sliders.setOrientation(LinearLayout.VERTICAL);
        TextView strengthLabel = new TextView(app);
        strengthLabel.setText("Strength\n" + chosen.strength + "%");
        SeekBar strengthBar = new SeekBar(app);
        strengthBar.setContentDescription("Paper texture strength");
        strengthBar.setMax(100);
        strengthBar.setProgress(chosen.strength);
        strengthBar.setEnabled(!locked);
        SettingsForm.sliderRow(sliders, strengthLabel, strengthBar, app.prefs.largeSettingsText());
        Tooltips.set(sliders.getChildAt(sliders.getChildCount() - 1), "paper.strength");
        Tooltips.set(strengthBar, "paper.strength");

        TextView scaleLabel = new TextView(app);
        scaleLabel.setText("Scale\n" + chosen.scale + "%");
        SeekBar scaleBar = new SeekBar(app);
        scaleBar.setContentDescription("Paper texture scale");
        scaleBar.setMax(PaperTexture.MAX_SCALE - PaperTexture.MIN_SCALE);
        scaleBar.setProgress(chosen.scale - PaperTexture.MIN_SCALE);
        scaleBar.setEnabled(!locked);
        SettingsForm.sliderRow(sliders, scaleLabel, scaleBar, app.prefs.largeSettingsText());
        Tooltips.set(sliders.getChildAt(sliders.getChildCount() - 1), "paper.scale");
        Tooltips.set(scaleBar, "paper.scale");
        content.addView(sliders);

        CheckBox makeDefault = new CheckBox(app);
        makeDefault.setText("Use as default for new drawings");
        makeDefault.setContentDescription("Use as default for new drawings");
        makeDefault.setChecked(chosen.equals(app.prefs.defaultPaperTexture()) && chosen.isActive());
        Tooltips.set(makeDefault, "paper.default");
        content.addView(makeDefault);

        Runnable syncUi = () -> {
            sliders.setVisibility(chosen.type == PaperTexture.Type.NONE ? View.GONE : View.VISIBLE);
            sample.resetSample(chosen);
        };
        syncUi.run();

        presets.setOnCheckedChangeListener((group, checkedId) -> {
            for (int i = 0; i < ids.length; i++) {
                if (ids[i] == checkedId) {
                    chosen = chosen.withType(types[i]);
                    syncUi.run();
                    break;
                }
            }
        });
        strengthBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int value, boolean user) {
                strengthLabel.setText("Strength\n" + value + "%");
                if (user) { chosen = chosen.withStrength(value); sample.resetSample(chosen); }
            }
            @Override public void onStartTrackingTouch(SeekBar bar) { }
            @Override public void onStopTrackingTouch(SeekBar bar) { }
        });
        scaleBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int value, boolean user) {
                int scale = PaperTexture.MIN_SCALE + value;
                scaleLabel.setText("Scale\n" + scale + "%");
                if (user) { chosen = chosen.withScale(scale); sample.resetSample(chosen); }
            }
            @Override public void onStartTrackingTouch(SeekBar bar) { }
            @Override public void onStopTrackingTouch(SeekBar bar) { }
        });

        SettingsForm.style(content, app.prefs.largeSettingsText());
        SettingsScroller scroll = new SettingsScroller(app, content);
        AlertDialog.Builder builder = new AlertDialog.Builder(app)
                .setTitle("Paper texture")
                .setView(scroll);
        if (locked) {
            builder.setPositiveButton("Close", (d, w) -> {
                if (makeDefault.isChecked()) app.prefs.setDefaultPaperTexture(chosen);
            });
        } else {
            builder.setPositiveButton("Apply", (d, w) -> {
                try {
                    document.setPaperTexture(chosen);
                    if (makeDefault.isChecked()) app.prefs.setDefaultPaperTexture(chosen);
                    app.recovery();
                } catch (IllegalStateException error) {
                    app.message(error.getMessage());
                }
            });
            builder.setNegativeButton("Cancel", null);
        }
        dialog = builder.create();
        dialog.setOnDismissListener(unused -> {
            RectF fastInk = sample.close();
            if (!fastInk.isEmpty()) app.pad.eraseFastInk(fastInk);
            app.pad.post(app.pad::connectDisplay);
            if (onDismiss != null) onDismiss.run();
        });
        dialog.show();
        app.compactDialog(dialog, 520);
    }

    private int dp(float value) { return app.dp(value); }
    private static String paperTooltipKey(PaperTexture.Type type) {
        switch (type) {
            case NONE: return "paper.type.none";
            case COLD_PRESS: return "paper.type.cold_press";
            case ROUGH_PAPER: return "paper.type.rough_watercolor";
            case CANVAS: return "paper.type.canvas_weave";
            case LAID: return "paper.type.laid_paper";
            default: return null;
        }
    }

    /**
     * Native 1:1 dithered interactive scratchpad. Uses fasteink direct presentation
     * (Mode.FAST_BINARY when available, else Mode.GRAY) so test strokes draw with low latency
     * instead of triggering full Android dialog redraws.
     */
    @SuppressLint("ViewConstructor")
    private static final class SampleCanvas extends View {
        private final boolean locked;
        private PaperTexture.Config currentConfig = PaperTexture.Config.NONE;
        private ToneDocument doc;
        private Bitmap bitmap;
        private int[] pixels = new int[0];
        private Session direct;
        private Mode directMode;
        private final Matrix sessionPanel = new Matrix();
        private final Rect pending = new Rect();
        private final RectF fastInk = new RectF();
        private long lastPresent;
        private int retries;
        private final Runnable retryFlush = () -> flush(true);
        private PressureStroke stroke;
        private int pointer = -1;

        SampleCanvas(PaintActivity app, boolean locked) {
            super(app);
            this.locked = locked;
            setContentDescription("Paper texture sample preview. Draw here to test the selected texture.");
        }

        void resetSample(PaperTexture.Config config) {
            currentConfig = config;
            finishStroke();
            if (bitmap == null || getWidth() <= 0 || getHeight() <= 0) return;
            int w = bitmap.getWidth(), h = bitmap.getHeight();
            doc = new ToneDocument(w, h);
            if (config.isActive()) doc.setPaperTexture(config);
            // Draw a predefined curved light-to-heavy pressure stroke to showcase the texture at 1:1 panel resolution.
            ToolSettings demo = ToolSettings.defaults(ToolSettings.Tool.BRUSH).size(Math.min(64, Math.max(36, h / 4))).minimum(12);
            PressureStroke demoStroke = new PressureStroke(doc, demo, 40);
            int steps = 56;
            float margin = Math.max(24f, w * 0.08f);
            for (int i = 0; i <= steps; i++) {
                float t = i / (float)steps;
                float x = margin + t * (w - 2f * margin);
                float y = h * 0.5f - (float)Math.sin(t * Math.PI * 1.4) * (h * 0.24f);
                float pressure = 0.08f + t * 0.37f;
                demoStroke.sample(x, y, pressure, 0f, 0f);
            }
            demoStroke.finish();
            renderRegion(0, 0, w, h);
            doc.clearDirty();
            presentFull();
        }

        @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
            disconnect();
            if (bitmap != null) { bitmap.recycle(); bitmap = null; }
            if (w <= 0 || h <= 0) return;
            bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            bitmap.setHasAlpha(false);
            resetSample(currentConfig);
        }

        @Override public void onWindowFocusChanged(boolean hasWindowFocus) {
            super.onWindowFocusChanged(hasWindowFocus);
            if (!hasWindowFocus) { finishStroke(); disconnect(); }
        }

        @Override protected void onDetachedFromWindow() {
            close();
            super.onDetachedFromWindow();
        }

        private void renderRegion(int left, int top, int right, int bottom) {
            if (doc == null || bitmap == null) return;
            int bw = bitmap.getWidth(), bh = bitmap.getHeight();
            left = Math.max(0, left); top = Math.max(0, top);
            right = Math.min(bw, right); bottom = Math.min(bh, bottom);
            int w = right - left, h = bottom - top;
            if (w <= 0 || h <= 0) return;
            if (pixels.length < w * h) pixels = new int[w * h];
            doc.render(pixels, left, top, w, h);
            // Keep a crisp 1px black border inside the opaque binary bitmap itself.
            for (int row = 0; row < h; row++) {
                int y = top + row;
                if (y == 0 || y == bh - 1) {
                    java.util.Arrays.fill(pixels, row * w, (row + 1) * w, Color.BLACK);
                } else {
                    if (left == 0) pixels[row * w] = Color.BLACK;
                    if (right == bw) pixels[row * w + w - 1] = Color.BLACK;
                }
            }
            bitmap.setPixels(pixels, 0, w, left, top, w, h);
        }

        private void renderDirty() {
            if (doc == null || bitmap == null) return;
            int[] bounds = doc.dirty();
            if (bounds == null) return;
            int l = Math.max(0, bounds[0] - 2), t = Math.max(0, bounds[1] - 2);
            int r = Math.min(bitmap.getWidth(), bounds[2] + 2), b = Math.min(bitmap.getHeight(), bounds[3] + 2);
            doc.clearDirty();
            if (r <= l || b <= t) return;
            renderRegion(l, t, r, b);
            pending.union(l, t, r, b);
        }

        private boolean ensureSession() {
            if (bitmap == null || !FastEink.enabled() || !isShown() || !hasWindowFocus()
                    || getDisplay() == null || isLayoutRequested()) return false;
            Rect area = new Rect(0, 0, bitmap.getWidth(), bitmap.getHeight());
            if (!PanelCoordinates.fullyVisible(this, area)) { disconnect(); return false; }
            Matrix toPanel = PanelCoordinates.fromView(this);
            if (direct != null && sessionPanel.equals(toPanel)) return true;
            disconnect();
            try {
                directMode = FastEink.supportsFastBinary() ? Mode.FAST_BINARY : Mode.GRAY;
                direct = Session.forView(this, bitmap, new Matrix(), directMode);
                sessionPanel.set(toPanel);
                return true;
            } catch (RuntimeException | LinkageError error) {
                direct = null;
                return false;
            }
        }

        private void presentFull() {
            if (bitmap == null) return;
            pending.setEmpty();
            removeCallbacks(retryFlush);
            if (direct != null) {
                try {
                    Rect full = new Rect(0, 0, bitmap.getWidth(), bitmap.getHeight());
                    if (direct.refresh(bitmap, full) == Session.PRESENTED) {
                        recordFastInk(full);
                        return;
                    }
                } catch (RuntimeException error) {
                    disconnect();
                }
            }
            invalidate();
        }

        private void flush(boolean force) {
            if (pending.isEmpty() || bitmap == null) return;
            long elapsed = SystemClock.uptimeMillis() - lastPresent;
            if (!force && elapsed < 8) {
                removeCallbacks(retryFlush);
                postDelayed(retryFlush, 8 - elapsed);
                return;
            }
            removeCallbacks(retryFlush);
            if (!ensureSession()) { invalidate(); pending.setEmpty(); return; }
            try {
                int result = direct.present(bitmap, pending);
                lastPresent = SystemClock.uptimeMillis();
                if (result == Session.BUSY) {
                    if (++retries < 60) { postDelayed(retryFlush, 8); return; }
                    disconnect(); invalidate(); pending.setEmpty(); retries = 0; return;
                }
                if (result == Session.PRESENTED) recordFastInk(pending);
                pending.setEmpty(); retries = 0;
            } catch (RuntimeException error) {
                disconnect(); invalidate(); pending.setEmpty(); retries = 0;
            }
        }

        private void recordFastInk(Rect area) {
            if (directMode != Mode.FAST_BINARY) return;
            RectF panel = new RectF(area);
            PanelCoordinates.fromView(this).mapRect(panel);
            fastInk.union(panel);
        }

        private void disconnect() {
            removeCallbacks(retryFlush);
            pending.setEmpty(); retries = 0;
            if (direct != null) { direct.close(); direct = null; }
        }

        @Override protected void onDraw(Canvas canvas) {
            canvas.drawColor(Color.WHITE);
            if (bitmap != null) canvas.drawBitmap(bitmap, 0, 0, null);
        }

        @Override public boolean onTouchEvent(MotionEvent event) {
            if (locked || doc == null || bitmap == null || getWidth() <= 0 || getHeight() <= 0) return false;
            int action = event.getActionMasked(), index = event.getActionIndex();
            if (action == MotionEvent.ACTION_DOWN) {
                pointer = event.getPointerId(index);
                getParent().requestDisallowInterceptTouchEvent(true);
                ensureSession();
                ToolSettings brush = ToolSettings.defaults(ToolSettings.Tool.BRUSH)
                        .size(Math.min(56, Math.max(32, bitmap.getHeight() / 5))).minimum(8);
                stroke = new PressureStroke(doc, brush, 32);
                sample(event, index, -1);
                renderDirty(); flush(false);
                return true;
            }
            int p = event.findPointerIndex(pointer);
            if (p < 0 || stroke == null) return true;
            if (action == MotionEvent.ACTION_MOVE) {
                for (int h = 0; h < event.getHistorySize(); h++) sample(event, p, h);
                sample(event, p, -1);
                renderDirty(); flush(false);
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL
                    || (action == MotionEvent.ACTION_POINTER_UP && event.getPointerId(index) == pointer)) {
                sample(event, p, -1);
                finishStroke();
                renderDirty(); flush(true);
                getParent().requestDisallowInterceptTouchEvent(false);
            }
            return true;
        }

        private void sample(MotionEvent event, int p, int history) {
            float x = history < 0 ? event.getX(p) : event.getHistoricalX(p, history);
            float y = history < 0 ? event.getY(p) : event.getHistoricalY(p, history);
            float pressure = history < 0 ? event.getPressure(p) : event.getHistoricalPressure(p, history);
            if (event.getToolType(p) == MotionEvent.TOOL_TYPE_FINGER) pressure = 0.25f;
            stroke.sample(x, y, pressure, 0f, 0f);
        }

        private void finishStroke() {
            if (stroke != null) { stroke.finish(); stroke = null; }
            pointer = -1;
        }

        RectF close() {
            finishStroke();
            disconnect();
            if (bitmap != null && !bitmap.isRecycled()) { bitmap.recycle(); bitmap = null; }
            RectF area = new RectF(fastInk);
            fastInk.setEmpty();
            return area;
        }
    }
}
