package io.github.mpdairy.monopaint;

import android.annotation.SuppressLint;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;
import io.github.mpdairy.fasteink.PanelCoordinates;

/**
 * Minimal, pen-only vertical brush-size sliders that sit right up against the side control
 * panel (or snap to the screen edge when the panel is hidden).
 *
 * <p>Finger touches are never consumed, so resting palms, pan/zoom, and edge swipes pass
 * cleanly through to the canvas beneath. Proximity hover activates and darkens the sliders
 * only when the pen is within a few pixels of the control. Dragging adjusts size relatively
 * from the last-set brush size with a non-linear fine zone, and shows a live brush-size
 * preview popup adjacent to the active brush button.
 */
@SuppressLint("ViewConstructor")
final class BrushSizeSliderView extends View {
    /** Short debounce on HOVER_EXIT only, so touching down onto a slider doesn't flash off. */
    private static final long HOVER_EXIT_DEBOUNCE_MS = 120L;

    private final PaintActivity app;
    private final Paint outlinePaint = new Paint();
    private final Paint fillPaint = new Paint();
    private final Paint popupBgPaint = new Paint();
    private final Paint popupBorderPaint = new Paint();
    private final Paint popupTextPaint = new Paint();
    private final Paint popupSubTextPaint = new Paint();
    private final Paint previewFillPaint = new Paint();
    private final Paint previewRingPaint = new Paint();

    private final RectF topTrack = new RectF();
    private final RectF bottomTrack = new RectF();
    private final RectF singleTrack = new RectF();
    private final RectF thumbRect = new RectF();
    private final RectF popupRect = new RectF();
    private final RectF nibRect = new RectF();
    private final Matrix inversePanel = new Matrix();
    private final float[] mappedPt = new float[2];

    private BrushSizeSliders.Mode mode = BrushSizeSliders.Mode.HIDDEN;
    private BrushSizeSliders.Slider dragging = BrushSizeSliders.Slider.NONE;
    private int activePointerId = -1;
    private float dragStartY;
    private int dragStartValue;

    private boolean alignEnd;
    private boolean penNearSlider;
    private boolean strokeActive;

    private int minRangeLow = 1, minRangeHigh = 128, minValue = 1;
    private int maxRangeLow = 2, maxRangeHigh = 128, maxValue = 64;
    private int singleRangeLow = 2, singleRangeHigh = 128, singleValue = 8;

    private final Runnable hoverExitHide = () -> {
        if (penNearSlider) {
            penNearSlider = false;
            updateVisibility();
            if (getVisibility() == View.VISIBLE) invalidate();
        }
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

        popupBgPaint.setStyle(Paint.Style.FILL);
        popupBgPaint.setAntiAlias(true);
        popupBgPaint.setColor(Color.WHITE);

        popupBorderPaint.setStyle(Paint.Style.STROKE);
        popupBorderPaint.setAntiAlias(true);
        popupBorderPaint.setColor(Color.BLACK);

        popupTextPaint.setAntiAlias(true);
        popupTextPaint.setColor(Color.BLACK);
        popupTextPaint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
        popupTextPaint.setTextSize(dp(13));
        popupTextPaint.setTextAlign(Paint.Align.CENTER);

        popupSubTextPaint.setAntiAlias(true);
        popupSubTextPaint.setColor(0xff555555);
        popupSubTextPaint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL));
        popupSubTextPaint.setTextSize(dp(11));
        popupSubTextPaint.setTextAlign(Paint.Align.CENTER);

        previewFillPaint.setStyle(Paint.Style.FILL);
        previewFillPaint.setAntiAlias(true);
        previewFillPaint.setColor(Color.BLACK);

        previewRingPaint.setStyle(Paint.Style.STROKE);
        previewRingPaint.setAntiAlias(true);
        previewRingPaint.setColor(Color.BLACK);

        // Keep INVISIBLE (not GONE) so bounds & PanelCoordinates remain laid out for proximity hover.
        setVisibility(View.INVISIBLE);
    }

    private int dp(float value) { return app.dp(value); }

    boolean isDragging() { return dragging != BrushSizeSliders.Slider.NONE; }

    void setAlignEnd(boolean end) {
        if (alignEnd != end) {
            alignEnd = end;
            updateTracks();
            if (getVisibility() == View.VISIBLE) invalidate();
        }
    }

    /** Called when settings (active, hover-only, opacity) change. */
    void refreshSettings() {
        syncFromTool();
        updateVisibility();
        if (getVisibility() == View.VISIBLE) invalidate();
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

    /**
     * Called from {@link PaintActivity#dispatchGenericMotionEvent} for every hover event.
     * Activates/darkens ONLY when the pen is within a few pixels of the slider tracks.
     */
    void onGlobalHover(MotionEvent event) {
        if (event == null || event.getPointerCount() == 0) return;
        if (!isPen(event, 0)) return;
        if (!app.prefs.brushSizeSlidersEnabled() || mode == BrushSizeSliders.Mode.HIDDEN) return;
        if (getWidth() <= 0 || getHeight() <= 0) return;

        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_HOVER_EXIT) {
            if (penNearSlider && !isDragging()) {
                removeCallbacks(hoverExitHide);
                postDelayed(hoverExitHide, HOVER_EXIT_DEBOUNCE_MS);
            }
            return;
        }
        if (action == MotionEvent.ACTION_HOVER_ENTER || action == MotionEvent.ACTION_HOVER_MOVE) {
            removeCallbacks(hoverExitHide);
            if (!mapRawToLocal(event.getRawX(), event.getRawY(), mappedPt)) return;
            boolean near = isWithinProximity(mappedPt[0], mappedPt[1]);
            if (near != penNearSlider) {
                penNearSlider = near;
                updateVisibility();
                if (getVisibility() == View.VISIBLE) invalidate();
            }
        }
    }

    private boolean mapRawToLocal(float rawX, float rawY, float[] out) {
        Matrix toPanel = PanelCoordinates.fromView(this);
        if (!toPanel.invert(inversePanel)) return false;
        out[0] = rawX;
        out[1] = rawY;
        inversePanel.mapPoints(out);
        return true;
    }

    /** Tight proximity zone (a few pixels around the tracks) for hover reveal and darkening. */
    private boolean isWithinProximity(float x, float y) {
        float padX = dp(14);
        float padY = dp(12);
        if (mode == BrushSizeSliders.Mode.DUAL) {
            if (topTrack.isEmpty() || bottomTrack.isEmpty()) return false;
            return x >= topTrack.left - padX && x <= topTrack.right + padX
                    && y >= topTrack.top - padY && y <= bottomTrack.bottom + padY;
        } else if (mode == BrushSizeSliders.Mode.SINGLE) {
            if (singleTrack.isEmpty()) return false;
            return x >= singleTrack.left - padX && x <= singleTrack.right + padX
                    && y >= singleTrack.top - padY && y <= singleTrack.bottom + padY;
        }
        return false;
    }

    /** Called by {@link DrawingPad} when a canvas stroke starts or finishes. */
    void onStrokeActiveChanged(boolean active) {
        if (strokeActive == active) return;
        strokeActive = active;
        if (active && !isDragging()) {
            removeCallbacks(hoverExitHide);
            penNearSlider = false;
        }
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
                penNearSlider,
                isDragging(),
                app.canvasCovered(),
                strokeActive);
        int target = show ? View.VISIBLE : View.INVISIBLE;
        if (getVisibility() != target) {
            if (target != View.VISIBLE && !isDragging()) {
                penNearSlider = false;
            }
            setVisibility(target);
        }
    }

    /** Computes vertically centered track rectangles inside this full-height overlay view. */
    private void updateTracks() {
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        float trackW = dp(9);
        float edgePad = dp(3);
        float left = alignEnd ? (w - edgePad - trackW) : edgePad;
        float right = left + trackW;

        float totalSpan = Math.max(dp(240), Math.min(dp(540), h * 0.50f));
        totalSpan = Math.min(totalSpan, Math.max(dp(160), h - dp(24)));

        if (mode == BrushSizeSliders.Mode.DUAL) {
            float gap = dp(12);
            float trackH = Math.max(dp(60), (totalSpan - gap) / 2f);
            float topStart = (h - (2 * trackH + gap)) / 2f;
            topTrack.set(left, topStart, right, topStart + trackH);
            bottomTrack.set(left, topTrack.bottom + gap, right, topTrack.bottom + gap + trackH);
            singleTrack.setEmpty();
        } else if (mode == BrushSizeSliders.Mode.SINGLE) {
            float trackH = Math.max(dp(80), totalSpan * 0.52f);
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

    private BrushSizeSliders.Slider hitSlider(float x, float y) {
        float padX = dp(14);
        float padY = dp(8);
        if (mode == BrushSizeSliders.Mode.DUAL) {
            if (topTrack.isEmpty() || bottomTrack.isEmpty()) return BrushSizeSliders.Slider.NONE;
            if (x < topTrack.left - padX || x > topTrack.right + padX) return BrushSizeSliders.Slider.NONE;
            float midY = (topTrack.bottom + bottomTrack.top) / 2f;
            if (y >= topTrack.top - padY && y <= midY) return BrushSizeSliders.Slider.MIN;
            if (y > midY && y <= bottomTrack.bottom + padY) return BrushSizeSliders.Slider.MAX;
        } else if (mode == BrushSizeSliders.Mode.SINGLE) {
            if (singleTrack.isEmpty()) return BrushSizeSliders.Slider.NONE;
            if (x < singleTrack.left - padX || x > singleTrack.right + padX) return BrushSizeSliders.Slider.NONE;
            if (y >= singleTrack.top - padY && y <= singleTrack.bottom + padY) return BrushSizeSliders.Slider.SINGLE;
        }
        return BrushSizeSliders.Slider.NONE;
    }

    @Override public boolean onHoverEvent(MotionEvent event) {
        if (getVisibility() != View.VISIBLE || !isPen(event, 0)) return false;
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_HOVER_EXIT) return false;
        // Consume hover only inside the tight slider hit zone so DrawingPad still gets hover right beside it.
        return hitSlider(event.getX(0), event.getY(0)) != BrushSizeSliders.Slider.NONE;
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
            penNearSlider = true;
            dragStartY = event.getY(index);
            dragStartValue = hit == BrushSizeSliders.Slider.MIN ? minValue
                    : hit == BrushSizeSliders.Slider.MAX ? maxValue : singleValue;
            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
            invalidate();
            return true;
        }

        if (dragging == BrushSizeSliders.Slider.NONE) return false;

        int pIdx = event.findPointerIndex(activePointerId);
        if (action == MotionEvent.ACTION_MOVE) {
            if (pIdx >= 0 && isPen(event, pIdx)) {
                applyRelativeDragY(event.getY(pIdx));
                invalidate();
            }
            return true;
        }

        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL
                || (action == MotionEvent.ACTION_POINTER_UP && event.getPointerId(index) == activePointerId)) {
            if (pIdx >= 0 && isPen(event, pIdx) && action != MotionEvent.ACTION_CANCEL) {
                applyRelativeDragY(event.getY(pIdx));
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

    private void applyRelativeDragY(float y) {
        float dy = dragStartY - y; // positive = dragging up (larger), negative = down (smaller)
        if (dragging == BrushSizeSliders.Slider.MIN) {
            int val = BrushSizeSliders.relativeValue(dragStartValue, dy, topTrack.height(),
                    minRangeLow, minRangeHigh, BrushSizeSliders.MIN_RELATIVE_FINE_SPAN);
            if (val != minValue) {
                app.previewQuickBrushSize(BrushSizeSliders.Slider.MIN, val);
                syncValuesOnly();
            }
        } else if (dragging == BrushSizeSliders.Slider.MAX) {
            int val = BrushSizeSliders.relativeValue(dragStartValue, dy, bottomTrack.height(),
                    maxRangeLow, maxRangeHigh, BrushSizeSliders.MAX_RELATIVE_FINE_SPAN);
            if (val != maxValue) {
                app.previewQuickBrushSize(BrushSizeSliders.Slider.MAX, val);
                syncValuesOnly();
            }
        } else if (dragging == BrushSizeSliders.Slider.SINGLE) {
            int val = BrushSizeSliders.relativeValue(dragStartValue, dy, singleTrack.height(),
                    singleRangeLow, singleRangeHigh, BrushSizeSliders.MIN_RELATIVE_FINE_SPAN);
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
                app.prefs.brushSizeSlidersOpacity(), penNearSlider, isDragging());
        outlinePaint.setAlpha(alpha);
        outlinePaint.setStrokeWidth(Math.max(1.5f, dp(1.5f)));
        fillPaint.setAlpha(alpha);

        if (mode == BrushSizeSliders.Mode.DUAL) {
            drawSlider(canvas, topTrack, minValue, minRangeLow, minRangeHigh, BrushSizeSliders.MIN_FINE_BREAK);
            drawSlider(canvas, bottomTrack, maxValue, maxRangeLow, maxRangeHigh, BrushSizeSliders.MAX_FINE_BREAK);
        } else if (mode == BrushSizeSliders.Mode.SINGLE) {
            drawSlider(canvas, singleTrack, singleValue, singleRangeLow, singleRangeHigh, BrushSizeSliders.MIN_FINE_BREAK);
        }

        if (isDragging()) {
            drawBrushSizePopup(canvas);
        }
    }

    private void drawSlider(Canvas canvas, RectF track, int value, int low, int high, int fineBreak) {
        if (track.isEmpty()) return;
        canvas.drawRect(track, outlinePaint);

        float thumbH = Math.min(dp(22), Math.max(dp(10), track.height() * 0.12f));
        float halfThumb = thumbH / 2f;
        float frac = BrushSizeSliders.fractionForValue(value, low, high, fineBreak);
        float centerY = (track.bottom - halfThumb) - frac * (track.height() - thumbH);
        float inset = Math.max(1f, dp(1.5f));
        thumbRect.set(track.left + inset, centerY - halfThumb, track.right - inset, centerY + halfThumb);
        canvas.drawRect(thumbRect, fillPaint);
    }

    /**
     * Draws a live monochrome brush-size preview card adjacent to the active brush's
     * toolbar button while the user adjusts the slider.
     */
    private void drawBrushSizePopup(Canvas canvas) {
        ToolSettings current = app.library == null ? null : app.library.current();
        if (current == null) return;

        float boxW = dp(136);
        float previewAreaH = dp(76);
        float textAreaH = mode == BrushSizeSliders.Mode.DUAL ? dp(36) : dp(24);
        float boxH = previewAreaH + textAreaH + dp(12);
        float trackEdge = alignEnd ? (getWidth() - dp(12)) : dp(12);
        float gap = dp(8);
        float left = alignEnd ? (trackEdge - gap - boxW) : (trackEdge + gap);
        left = Math.max(dp(2), Math.min(getWidth() - boxW - dp(2), left));

        float anchorY = activeToolAnchorY();
        float top = Math.max(dp(6), Math.min(getHeight() - boxH - dp(6), anchorY - boxH / 2f));
        popupRect.set(left, top, left + boxW, top + boxH);

        float radius = dp(8);
        canvas.drawRoundRect(popupRect, radius, radius, popupBgPaint);
        popupBorderPaint.setStrokeWidth(Math.max(2f, dp(2)));
        canvas.drawRoundRect(popupRect, radius, radius, popupBorderPaint);

        // Visual brush footprint preview
        float cx = popupRect.centerX();
        float cy = popupRect.top + dp(6) + previewAreaH / 2f;
        float maxDrawDiameter = Math.min(boxW - dp(20), previewAreaH - dp(10));
        float pageScale = app.pad != null ? app.pad.viewport.scale() : 1f;

        if (mode == BrushSizeSliders.Mode.DUAL) {
            boolean editingMin = dragging == BrushSizeSliders.Slider.MIN;
            float activePx = (editingMin ? current.minimum : current.maximum) * pageScale;
            float otherPx = (editingMin ? current.maximum : current.minimum) * pageScale;
            drawFootprint(canvas, cx, cy, otherPx, maxDrawDiameter, current, false);
            drawFootprint(canvas, cx, cy, activePx, maxDrawDiameter, current, true);

            String primary = (editingMin ? "Min " + current.minimum : "Max " + current.maximum) + " px";
            String secondary = (editingMin ? "Max " + current.maximum : "Min " + current.minimum) + " px";
            float y1 = popupRect.top + previewAreaH + dp(18);
            float y2 = y1 + dp(14);
            canvas.drawText(primary, cx, y1, popupTextPaint);
            canvas.drawText(secondary, cx, y2, popupSubTextPaint);
        } else {
            float activePx = current.maximum * pageScale;
            drawFootprint(canvas, cx, cy, activePx, maxDrawDiameter, current, true);
            String label = singleReadoutLabel();
            if (label != null) {
                float y1 = popupRect.top + previewAreaH + dp(18);
                canvas.drawText(label, cx, y1, popupTextPaint);
            }
        }
    }

    private void drawFootprint(Canvas canvas, float cx, float cy, float diameterPx, float maxDiameter,
                               ToolSettings settings, boolean filled) {
        float d = Math.max(2f, Math.min(maxDiameter, diameterPx));
        Paint p = filled ? previewFillPaint : previewRingPaint;
        if (!filled) p.setStrokeWidth(Math.max(1.5f, dp(1.5f)));

        if (settings.isBrush() && settings.head == ToolSettings.Head.FLAT) {
            float h = Math.max(2f, Math.min(maxDiameter, d * Math.max(0.08f, settings.headAspectRatio())));
            canvas.save();
            canvas.rotate(settings.angle, cx, cy);
            nibRect.set(cx - d / 2f, cy - h / 2f, cx + d / 2f, cy + h / 2f);
            canvas.drawRect(nibRect, p);
            canvas.restore();
        } else if (settings.isBrush() && settings.head == ToolSettings.Head.FILBERT) {
            float h = Math.max(2f, d * 0.55f);
            canvas.save();
            canvas.rotate(settings.angle, cx, cy);
            nibRect.set(cx - d / 2f, cy - h / 2f, cx + d / 2f, cy + h / 2f);
            canvas.drawOval(nibRect, p);
            canvas.restore();
        } else {
            canvas.drawCircle(cx, cy, d / 2f, p);
        }
    }

    /** Returns the vertical center of the active brush's toolbar button in this view's coordinates. */
    private float activeToolAnchorY() {
        View anchor = app.activeToolButton();
        if (anchor != null && anchor.isShown() && anchor.getWidth() > 0 && anchor.getHeight() > 0) {
            Matrix anchorToPanel = PanelCoordinates.fromView(anchor);
            float[] pt = {anchor.getWidth() / 2f, anchor.getHeight() / 2f};
            anchorToPanel.mapPoints(pt);
            if (mapRawToLocal(pt[0], pt[1], mappedPt)) {
                return mappedPt[1];
            }
        }
        // Fallback when toolbar is hidden: align beside the active slider track center.
        if (dragging == BrushSizeSliders.Slider.MIN && !topTrack.isEmpty()) return topTrack.centerY();
        if (dragging == BrushSizeSliders.Slider.MAX && !bottomTrack.isEmpty()) return bottomTrack.centerY();
        if (!singleTrack.isEmpty()) return singleTrack.centerY();
        return getHeight() / 2f;
    }

    private String singleReadoutLabel() {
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

    private static boolean isPen(MotionEvent event, int index) {
        int type = event.getToolType(index);
        return type == MotionEvent.TOOL_TYPE_STYLUS || type == MotionEvent.TOOL_TYPE_ERASER;
    }
}
