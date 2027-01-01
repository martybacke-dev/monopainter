package io.github.mpdairy.monopaint;

import android.annotation.SuppressLint;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;

/**
 * Minimal, pen-only vertical brush-size sliders that sit right up against the side control
 * panel (or snap to the screen edge when the panel is hidden).
 *
 * <p>Finger touches are never consumed, so resting palms, pan/zoom, and edge swipes pass
 * cleanly through to the canvas beneath. Top slider adjusts minimum brush size and bottom
 * slider adjusts maximum brush size, with furthest down representing the smallest size.
 */
@SuppressLint("ViewConstructor")
final class BrushSizeSliderView extends View {
    private static final long HOVER_EXIT_DEBOUNCE_MS = 180L;

    private final PaintActivity app;
    private final Paint outlinePaint = new Paint();
    private final Paint fillPaint = new Paint();
    private final Paint badgeBgPaint = new Paint();
    private final Paint badgeBorderPaint = new Paint();
    private final Paint badgeTextPaint = new Paint();

    private final RectF topTrack = new RectF();
    private final RectF bottomTrack = new RectF();
    private final RectF singleTrack = new RectF();
    private final RectF thumbRect = new RectF();
    private final RectF badgeRect = new RectF();

    private BrushSizeSliders.Mode mode = BrushSizeSliders.Mode.HIDDEN;
    private BrushSizeSliders.Slider dragging = BrushSizeSliders.Slider.NONE;
    private int activePointerId = -1;

    private boolean alignEnd;
    private boolean penHovering;
    private boolean penOverSlider;
    private boolean strokeActive;

    private int minRangeLow = 1, minRangeHigh = 128, minValue = 1;
    private int maxRangeLow = 2, maxRangeHigh = 128, maxValue = 64;
    private int singleRangeLow = 2, singleRangeHigh = 128, singleValue = 8;

    private final Runnable hoverExitHide = () -> {
        penHovering = false;
        penOverSlider = false;
        updateVisibility();
    };

    BrushSizeSliderView(PaintActivity app) {
        super(app);
        this.app = app;
        setClickable(false);
        setFocusable(false);
        setContentDescription("Quick brush size sliders");

        outlinePaint.setStyle(Paint.Style.STROKE);
        outlinePaint.setAntiAlias(false);
        outlinePaint.setColor(Color.BLACK);

        fillPaint.setStyle(Paint.Style.FILL);
        fillPaint.setAntiAlias(false);
        fillPaint.setColor(Color.BLACK);

        badgeBgPaint.setStyle(Paint.Style.FILL);
        badgeBgPaint.setAntiAlias(true);
        badgeBgPaint.setColor(Color.WHITE);

        badgeBorderPaint.setStyle(Paint.Style.STROKE);
        badgeBorderPaint.setAntiAlias(true);
        badgeBorderPaint.setColor(Color.BLACK);

        badgeTextPaint.setAntiAlias(true);
        badgeTextPaint.setColor(Color.BLACK);
        badgeTextPaint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
        badgeTextPaint.setTextSize(dp(13));

        setVisibility(View.GONE);
    }

    private int dp(float value) { return app.dp(value); }

    boolean isDragging() { return dragging != BrushSizeSliders.Slider.NONE; }

    void setAlignEnd(boolean end) {
        if (alignEnd != end) {
            alignEnd = end;
            updateTracks();
            invalidate();
        }
    }

    /** Called when settings (active, hover-only, opacity) change. */
    void refreshSettings() {
        syncFromTool();
        updateVisibility();
        invalidate();
    }

    /** Called whenever the active tool or its brush size changes. */
    void syncFromTool() {
        if (app.library == null) {
            mode = BrushSizeSliders.Mode.HIDDEN;
            updateVisibility();
            return;
        }
        ToolSettings current = app.library.current();
        NotePenProfile note = app.activeNoteProfile();
        boolean monoline = app.isActiveMonoline();
        boolean techPencil = app.isActiveTechnicalPencil();
        boolean techFineliner = app.isActiveTechnicalFineliner();

        mode = BrushSizeSliders.resolveMode(current, monoline, note, techPencil, techFineliner);
        if (mode == BrushSizeSliders.Mode.DUAL) {
            int limit = ToolSettings.sizeLimit(current.head);
            minRangeLow = 1;
            minRangeHigh = limit;
            minValue = current.minimum;
            maxRangeLow = 2;
            maxRangeHigh = limit;
            maxValue = current.maximum;
        } else if (mode == BrushSizeSliders.Mode.SINGLE) {
            if (note != null && note.hasWidthControls()) {
                int[] steps = NotePenProfile.allowedSteps(note.kind);
                singleRangeLow = 0;
                singleRangeHigh = Math.max(0, steps.length - 1);
                singleValue = note.activeStepIndex();
            } else if (techPencil) {
                singleRangeLow = 0;
                singleRangeHigh = BrushCatalog.TECH_WIDTHS_PX.length - 1;
                singleValue = BrushCatalog.technicalWidthIndex(current.maximum);
            } else if (techFineliner) {
                singleRangeLow = 0;
                singleRangeHigh = BrushCatalog.FINELINER_WIDTHS_PX.length - 1;
                singleValue = BrushCatalog.finelinerWidthIndex(current.maximum);
            } else {
                int limit = ToolSettings.sizeLimit(current.head);
                singleRangeLow = 2;
                singleRangeHigh = limit;
                singleValue = current.maximum;
            }
        }
        updateTracks();
        updateVisibility();
        if (getVisibility() == View.VISIBLE) invalidate();
    }

    /** Called from {@link PaintActivity#dispatchGenericMotionEvent} for every hover event. */
    void onGlobalHover(MotionEvent event) {
        if (event == null || event.getPointerCount() == 0) return;
        if (!isPen(event, 0)) return;
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_HOVER_ENTER || action == MotionEvent.ACTION_HOVER_MOVE) {
            removeCallbacks(hoverExitHide);
            if (!penHovering) {
                penHovering = true;
                updateVisibility();
            }
        } else if (action == MotionEvent.ACTION_HOVER_EXIT) {
            removeCallbacks(hoverExitHide);
            postDelayed(hoverExitHide, HOVER_EXIT_DEBOUNCE_MS);
        }
    }

    /** Called by {@link DrawingPad} when a canvas stroke starts or finishes. */
    void onStrokeActiveChanged(boolean active) {
        if (strokeActive == active) return;
        strokeActive = active;
        updateVisibility();
        if (!active && getVisibility() == View.VISIBLE) {
            // Re-assert on top of direct /dev/ebc strokes in Always-on mode.
            invalidate();
        }
    }

    /** Called when overlays/popups open or close over the canvas. */
    void updateVisibility() {
        boolean show = BrushSizeSliders.shouldShow(
                app.prefs.brushSizeSlidersEnabled(),
                app.prefs.brushSizeSlidersHoverOnly(),
                mode,
                penHovering,
                isDragging(),
                app.canvasCovered(),
                strokeActive);
        int target = show ? View.VISIBLE : View.GONE;
        if (getVisibility() != target) {
            if (target == View.GONE && !isDragging()) {
                penOverSlider = false;
            }
            setVisibility(target);
        }
    }

    /** Computes track rectangles inside this view's current bounds. */
    private void updateTracks() {
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        float trackW = dp(9);
        float edgePad = dp(3);
        float left = alignEnd ? (w - edgePad - trackW) : edgePad;
        float right = left + trackW;
        float vPad = dp(8);
        float usableH = Math.max(dp(80), h - 2 * vPad);

        if (mode == BrushSizeSliders.Mode.DUAL) {
            float gap = dp(12);
            float trackH = Math.max(dp(40), (usableH - gap) / 2f);
            float topStart = (h - (2 * trackH + gap)) / 2f;
            topTrack.set(left, topStart, right, topStart + trackH);
            bottomTrack.set(left, topTrack.bottom + gap, right, topTrack.bottom + gap + trackH);
            singleTrack.setEmpty();
        } else if (mode == BrushSizeSliders.Mode.SINGLE) {
            float trackH = Math.max(dp(40), usableH * 0.52f);
            float topStart = (h - trackH) / 2f;
            singleTrack.set(left, topStart, right, topStart + trackH);
            topTrack.setEmpty();
            bottomTrack.setEmpty();
        } else {
            topTrack.setEmpty();
            bottomTrack.setEmpty();
            singleTrack.setEmpty();
        }
    }

    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        super.onSizeChanged(w, h, oldW, oldH);
        updateTracks();
    }

    @Override protected void onDetachedFromWindow() {
        removeCallbacks(hoverExitHide);
        super.onDetachedFromWindow();
    }

    private boolean inHitStrip(float x) {
        float hitW = dp(28);
        return alignEnd ? (x >= getWidth() - hitW && x <= getWidth()) : (x >= 0 && x <= hitW);
    }

    private BrushSizeSliders.Slider hitSlider(float x, float y) {
        if (!inHitStrip(x)) return BrushSizeSliders.Slider.NONE;
        float pad = dp(8);
        if (mode == BrushSizeSliders.Mode.DUAL) {
            float midY = (topTrack.bottom + bottomTrack.top) / 2f;
            if (y >= topTrack.top - pad && y <= midY) return BrushSizeSliders.Slider.MIN;
            if (y > midY && y <= bottomTrack.bottom + pad) return BrushSizeSliders.Slider.MAX;
        } else if (mode == BrushSizeSliders.Mode.SINGLE) {
            if (y >= singleTrack.top - pad && y <= singleTrack.bottom + pad) return BrushSizeSliders.Slider.SINGLE;
        }
        return BrushSizeSliders.Slider.NONE;
    }

    @Override public boolean onHoverEvent(MotionEvent event) {
        if (getVisibility() != View.VISIBLE || !isPen(event, 0)) {
            setPenOver(false);
            return false;
        }
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_HOVER_EXIT) {
            setPenOver(false);
            return false;
        }
        boolean over = hitSlider(event.getX(0), event.getY(0)) != BrushSizeSliders.Slider.NONE;
        setPenOver(over);
        return over;
    }

    private void setPenOver(boolean over) {
        if (penOverSlider != over) {
            penOverSlider = over;
            invalidate();
        }
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (getVisibility() != View.VISIBLE || mode == BrushSizeSliders.Mode.HIDDEN) return false;
        int action = event.getActionMasked();
        int index = event.getActionIndex();

        // Strictly pen-only: ignore fingers completely so they pass through to the canvas.
        if (action == MotionEvent.ACTION_DOWN) {
            if (!isPen(event, index)) return false;
            BrushSizeSliders.Slider hit = hitSlider(event.getX(index), event.getY(index));
            if (hit == BrushSizeSliders.Slider.NONE) return false;
            removeCallbacks(hoverExitHide);
            dragging = hit;
            activePointerId = event.getPointerId(index);
            penOverSlider = true;
            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
            applyDragY(event.getY(index));
            invalidate();
            return true;
        }

        if (dragging == BrushSizeSliders.Slider.NONE) return false;

        int pIdx = event.findPointerIndex(activePointerId);
        if (action == MotionEvent.ACTION_MOVE) {
            if (pIdx >= 0 && isPen(event, pIdx)) {
                applyDragY(event.getY(pIdx));
                invalidate();
            }
            return true;
        }

        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL
                || (action == MotionEvent.ACTION_POINTER_UP && event.getPointerId(index) == activePointerId)) {
            if (pIdx >= 0 && isPen(event, pIdx) && action != MotionEvent.ACTION_CANCEL) {
                applyDragY(event.getY(pIdx));
            }
            dragging = BrushSizeSliders.Slider.NONE;
            activePointerId = -1;
            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
            app.finishQuickBrushSizeDrag();
            updateVisibility();
            invalidate();
            return true;
        }
        return true;
    }

    private void applyDragY(float y) {
        float thumbHalf = dp(11);
        if (dragging == BrushSizeSliders.Slider.MIN) {
            int val = BrushSizeSliders.valueForY(y, topTrack.top + thumbHalf, topTrack.bottom - thumbHalf,
                    minRangeLow, minRangeHigh);
            if (val != minValue) {
                app.previewQuickBrushSize(BrushSizeSliders.Slider.MIN, val);
                syncValuesOnly();
            }
        } else if (dragging == BrushSizeSliders.Slider.MAX) {
            int val = BrushSizeSliders.valueForY(y, bottomTrack.top + thumbHalf, bottomTrack.bottom - thumbHalf,
                    maxRangeLow, maxRangeHigh);
            if (val != maxValue) {
                app.previewQuickBrushSize(BrushSizeSliders.Slider.MAX, val);
                syncValuesOnly();
            }
        } else if (dragging == BrushSizeSliders.Slider.SINGLE) {
            int val = BrushSizeSliders.valueForY(y, singleTrack.top + thumbHalf, singleTrack.bottom - thumbHalf,
                    singleRangeLow, singleRangeHigh);
            if (val != singleValue) {
                app.previewQuickBrushSize(BrushSizeSliders.Slider.SINGLE, val);
                syncValuesOnly();
            }
        }
    }

    private void syncValuesOnly() {
        ToolSettings current = app.library.current();
        if (current == null) return;
        if (mode == BrushSizeSliders.Mode.DUAL) {
            minValue = current.minimum;
            maxValue = current.maximum;
        } else if (mode == BrushSizeSliders.Mode.SINGLE) {
            NotePenProfile note = app.activeNoteProfile();
            if (note != null && note.hasWidthControls()) {
                singleValue = note.activeStepIndex();
            } else if (app.isActiveTechnicalPencil()) {
                singleValue = BrushCatalog.technicalWidthIndex(current.maximum);
            } else if (app.isActiveTechnicalFineliner()) {
                singleValue = BrushCatalog.finelinerWidthIndex(current.maximum);
            } else {
                singleValue = current.maximum;
            }
        }
    }

    @Override protected void onDraw(Canvas canvas) {
        if (mode == BrushSizeSliders.Mode.HIDDEN) return;
        int alpha = BrushSizeSliders.effectiveAlpha(
                app.prefs.brushSizeSlidersOpacity(), penOverSlider, isDragging());
        outlinePaint.setAlpha(alpha);
        outlinePaint.setStrokeWidth(Math.max(1.5f, dp(1.5f)));
        fillPaint.setAlpha(alpha);

        if (mode == BrushSizeSliders.Mode.DUAL) {
            drawSlider(canvas, topTrack, minValue, minRangeLow, minRangeHigh,
                    dragging == BrushSizeSliders.Slider.MIN);
            drawSlider(canvas, bottomTrack, maxValue, maxRangeLow, maxRangeHigh,
                    dragging == BrushSizeSliders.Slider.MAX);
        } else if (mode == BrushSizeSliders.Mode.SINGLE) {
            drawSlider(canvas, singleTrack, singleValue, singleRangeLow, singleRangeHigh,
                    dragging == BrushSizeSliders.Slider.SINGLE);
        }
    }

    private void drawSlider(Canvas canvas, RectF track, int value, int low, int high, boolean activeDrag) {
        if (track.isEmpty()) return;
        canvas.drawRect(track, outlinePaint);

        float thumbH = Math.min(dp(22), Math.max(dp(10), track.height() * 0.12f));
        float halfThumb = thumbH / 2f;
        float frac = BrushSizeSliders.fractionForValue(value, low, high);
        float centerY = (track.bottom - halfThumb) - frac * (track.height() - thumbH);
        float inset = Math.max(1f, dp(1.5f));
        thumbRect.set(track.left + inset, centerY - halfThumb, track.right - inset, centerY + halfThumb);
        canvas.drawRect(thumbRect, fillPaint);

        if (activeDrag) {
            drawReadoutBadge(canvas, track, centerY);
        }
    }

    private void drawReadoutBadge(Canvas canvas, RectF track, float centerY) {
        String text = readoutLabel();
        if (text == null || text.isEmpty()) return;
        float padH = dp(7);
        float padV = dp(4);
        float textW = badgeTextPaint.measureText(text);
        Paint.FontMetrics fm = badgeTextPaint.getFontMetrics();
        float textH = fm.descent - fm.ascent;
        float boxW = textW + padH * 2;
        float boxH = textH + padV * 2;
        float gap = dp(6);

        float left = alignEnd ? (track.left - gap - boxW) : (track.right + gap);
        left = Math.max(dp(2), Math.min(getWidth() - boxW - dp(2), left));
        float top = Math.max(dp(2), Math.min(getHeight() - boxH - dp(2), centerY - boxH / 2f));
        badgeRect.set(left, top, left + boxW, top + boxH);

        float radius = dp(4);
        canvas.drawRoundRect(badgeRect, radius, radius, badgeBgPaint);
        badgeBorderPaint.setStrokeWidth(Math.max(1.5f, dp(1.5f)));
        canvas.drawRoundRect(badgeRect, radius, radius, badgeBorderPaint);
        float baseline = top + padV - fm.ascent;
        canvas.drawText(text, left + padH, baseline, badgeTextPaint);
    }

    private String readoutLabel() {
        if (dragging == BrushSizeSliders.Slider.MIN) return "Min " + minValue;
        if (dragging == BrushSizeSliders.Slider.MAX) return "Max " + maxValue;
        if (dragging == BrushSizeSliders.Slider.SINGLE) {
            NotePenProfile note = app.activeNoteProfile();
            if (note != null && note.hasWidthControls()) {
                return note.widthCaption();
            }
            if (app.isActiveTechnicalPencil()) {
                return BrushCatalog.technicalWidthCaption(BrushCatalog.technicalWidthPx(singleValue));
            }
            if (app.isActiveTechnicalFineliner()) {
                return BrushCatalog.finelinerMm(BrushCatalog.finelinerWidthPx(singleValue)) + " mm";
            }
            return singleValue + " px";
        }
        return null;
    }

    private static boolean isPen(MotionEvent event, int index) {
        int type = event.getToolType(index);
        return type == MotionEvent.TOOL_TYPE_STYLUS || type == MotionEvent.TOOL_TYPE_ERASER;
    }
}
