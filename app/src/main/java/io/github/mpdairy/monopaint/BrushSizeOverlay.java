package io.github.mpdairy.monopaint;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * High-contrast, strictly black-and-white on-canvas overlay shown during brush-size and
 * nib-angle configuration mode. Saves the underlying pixels of the presented bitmap so
 * {@link #erase} restores the exact artwork cleanly through
 * {@link io.github.mpdairy.fasteink.Mode#FAST_BINARY}.
 *
 * <p>The card dimensions remain strictly fixed throughout the gesture so changing brush size
 * or rotating the nib never causes the box to grow or shrink. All strokes and borders use at
 * least {@link #MIN_STROKE_PX} (3 px) regardless of the user's Brush Cursor thickness setting.
 */
final class BrushSizeOverlay {
    static final int MIN_STROKE_PX = 3;
    private static final float ACTIVE_STROKE_PX = 4f;
    private static final float REF_STROKE_PX = 3f;
    private static final float BORDER_PX = 4f;
    private static final float ARROW_STROKE_PX = 4f;
    private static final Typeface BOLD_SANS = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD);
    private static final DashPathEffect DASH = new DashPathEffect(new float[]{10f, 7f}, 0f);

    private final Paint paint = new Paint();
    private final Path arrowPath = new Path();
    private final Rect savedRect = new Rect();
    private final RectF arcBounds = new RectF();
    private final RectF profileBox = new RectF();
    private final RectF prevPreviewDirty = new RectF();
    private final RectF curPreviewDirty = new RectF();
    private final RectF unionPreviewDirty = new RectF();
    private final RectF tempCardRect = new RectF();
    private final Rect targetDirty = new Rect();
    private float rotateKnobViewX, rotateKnobViewY, rotateKnobHitRadius;
    private float rotatePivotViewX, rotatePivotViewY;
    private boolean hasRotateKnob;
    private boolean cardDrawn;
    private Bitmap drawnTarget;
    private float drawnCx, drawnCy, drawnCardW, drawnCardH;
    private int drawnUprightDeg;
    private BrushSizeGesture.Target drawnMode;
    private boolean drawnCanRotateNib, drawnRotatingNib, drawnDragging;
    private String drawnValueText;
    private float prevValueLeft;
    private int[] savedPixels = new int[0];

    BrushSizeOverlay() {
        paint.setAntiAlias(false);
        paint.setStrokeCap(Paint.Cap.BUTT);
        paint.setStrokeJoin(Paint.Join.MITER);
    }

    boolean isVisible() {
        return !savedRect.isEmpty();
    }

    /** Whether {@code (viewX, viewY)} in upright view coordinates hits the circular rotate knob. */
    boolean hitRotateKnob(float viewX, float viewY) {
        return hasRotateKnob && Math.hypot(viewX - rotateKnobViewX, viewY - rotateKnobViewY) <= rotateKnobHitRadius;
    }

    float rotatePivotViewX() { return rotatePivotViewX; }
    float rotatePivotViewY() { return rotatePivotViewY; }

    /** Clears saved state without restoring (used after the presented raster is replaced). */
    void forget() {
        savedRect.setEmpty();
        prevPreviewDirty.setEmpty();
        hasRotateKnob = false;
        cardDrawn = false;
        drawnTarget = null;
        drawnValueText = null;
    }

    /** Restores the pixels saved before the last draw and notifies {@code changed}. */
    void erase(Bitmap target, Consumer<Rect> changed) {
        hasRotateKnob = false;
        cardDrawn = false;
        drawnTarget = null;
        drawnValueText = null;
        prevPreviewDirty.setEmpty();
        if (savedRect.isEmpty()) return;
        if (target != null && !target.isRecycled()) {
            int left = Math.max(0, savedRect.left);
            int top = Math.max(0, savedRect.top);
            int right = Math.min(target.getWidth(), savedRect.right);
            int bottom = Math.min(target.getHeight(), savedRect.bottom);
            if (right > left && bottom > top) {
                int savedW = savedRect.width();
                int offset = (top - savedRect.top) * savedW + (left - savedRect.left);
                target.setPixels(savedPixels, offset, savedW, left, top, right - left, bottom - top);
                if (changed != null) changed.accept(new Rect(left, top, right, bottom));
            }
        }
        savedRect.setEmpty();
    }

    static float cardWidth(float availW, float dp) {
        return Math.max(220f * dp, Math.min(340f * dp, availW - 24f * dp));
    }

    static float cardHeight(boolean canRotateNib, float dp) {
        float headerH = 44f * dp;
        float previewAreaH = 168f * dp;
        float arrowH = 42f * dp;
        float hintH = 22f * dp;
        float padV = 12f * dp;
        return padV + headerH + previewAreaH + arrowH + hintH + padV;
    }

    /**
     * Picks an upright view center for the card that avoids overlapping the user's fingers
     * whenever space is available.
     */
    static float[] chooseCardCenter(float viewW, float viewH, float cardW, float cardH, float dp,
                                    boolean hasFingers, float fMinX, float fMinY, float fMaxX, float fMaxY) {
        float pad = 12f * dp;
        float minCx = Math.min(viewW * 0.5f, cardW * 0.5f + pad);
        float maxCx = Math.max(viewW * 0.5f, viewW - cardW * 0.5f - pad);
        float minCy = Math.min(viewH * 0.5f, cardH * 0.5f + pad);
        float maxCy = Math.max(viewH * 0.5f, viewH - cardH * 0.5f - pad);

        float centerX = clampF(viewW * 0.5f, minCx, maxCx);
        float centerY = clampF(viewH * 0.5f, minCy, maxCy);
        if (!hasFingers) return new float[]{centerX, centerY};

        float margin = 36f * dp;
        float fl = fMinX - margin, ft = fMinY - margin, fr = fMaxX + margin, fb = fMaxY + margin;

        float[][] candidates = {
                {centerX, centerY},
                {centerX, clampF(ft - cardH * 0.5f, minCy, maxCy)},
                {centerX, clampF(fb + cardH * 0.5f, minCy, maxCy)},
                {clampF(fr + cardW * 0.5f, minCx, maxCx), centerY},
                {clampF(fl - cardW * 0.5f, minCx, maxCx), centerY},
                {minCx, minCy},
                {maxCx, minCy},
                {minCx, maxCy},
                {maxCx, maxCy}
        };

        float bestX = centerX, bestY = centerY;
        float bestOverlap = Float.POSITIVE_INFINITY;
        for (float[] c : candidates) {
            float l = c[0] - cardW * 0.5f, t = c[1] - cardH * 0.5f;
            float r = c[0] + cardW * 0.5f, b = c[1] + cardH * 0.5f;
            float ow = Math.max(0f, Math.min(r, fr) - Math.max(l, fl));
            float oh = Math.max(0f, Math.min(b, fb) - Math.max(t, ft));
            float overlap = ow * oh;
            if (overlap < bestOverlap) {
                bestOverlap = overlap;
                bestX = c[0];
                bestY = c[1];
                if (overlap == 0f) break;
            }
        }
        return new float[]{bestX, bestY};
    }

    private static float clampF(float v, float min, float max) {
        return Math.max(min, Math.min(max, v));
    }

    /**
     * Draws the fixed-size brush-size / nib-angle HUD centered at {@code (cx, cy)} in
     * {@code target} coordinates, rotated by {@code uprightDeg} so text and arrows always read
     * horizontally in the user's current app orientation.
     *
     * @param viewCx upright view X corresponding to the card center (for Rotate button hit testing)
     * @param viewCy upright view Y corresponding to the card center (for Rotate button hit testing)
     */
    void show(Bitmap target, float cx, float cy, float viewCx, float viewCy, float density,
              float pageScale, int uprightDeg, BrushSizeGesture.Target mode, ToolSettings settings,
              NotePenProfile noteProfile, boolean canRotateNib, boolean rotatingNib,
              boolean dragging, Consumer<Rect> changed) {
        show(target, cx, cy, viewCx, viewCy, density, pageScale, uprightDeg, mode, settings,
                noteProfile, false, canRotateNib, rotatingNib, dragging, changed);
    }

    void show(Bitmap target, float cx, float cy, float viewCx, float viewCy, float density,
              float pageScale, int uprightDeg, BrushSizeGesture.Target mode, ToolSettings settings,
              NotePenProfile noteProfile, boolean technicalPencil, boolean canRotateNib, boolean rotatingNib,
              boolean dragging, Consumer<Rect> changed) {
        hasRotateKnob = false;
        if (target == null || target.isRecycled() || settings == null || mode == BrushSizeGesture.Target.NONE) return;

        float dp = Math.max(1f, density);
        float scale = Math.max(0.1f, pageScale);

        // Strictly fixed box dimensions (independent of brush size or nib angle).
        boolean swapped = (Math.abs(uprightDeg) % 180) == 90;
        float availW = swapped ? target.getHeight() : target.getWidth();
        float cardW = cardWidth(availW, dp);
        float headerH = 44f * dp;
        float previewAreaH = 168f * dp;
        float arrowH = 42f * dp;
        float hintH = 22f * dp;
        float padV = 12f * dp;
        float cardH = cardHeight(canRotateNib, dp);

        // Clamp card center so it stays fully inside target bounds.
        float halfW = (swapped ? cardH : cardW) * 0.5f + 6f;
        float halfH = (swapped ? cardW : cardH) * 0.5f + 6f;
        float clampedX = Math.max(halfW, Math.min(target.getWidth() - halfW, cx));
        float clampedY = Math.max(halfH, Math.min(target.getHeight() - halfH, cy));

        boolean incremental = cardDrawn && drawnTarget == target && !savedRect.isEmpty()
                && drawnCx == clampedX && drawnCy == clampedY
                && drawnCardW == cardW && drawnCardH == cardH
                && drawnUprightDeg == uprightDeg;
        if (!incremental) {
            if (cardDrawn) erase(target, changed);
            if (!savePatch(target, clampedX, clampedY, halfW, halfH)) return;
        }

        Canvas canvas = new Canvas(target);
        int saved = canvas.save();
        canvas.translate(clampedX, clampedY);
        if (uprightDeg != 0) canvas.rotate(uprightDeg);

        float left = -cardW * 0.5f;
        float top = -cardH * 0.5f;
        float right = cardW * 0.5f;
        float bottom = cardH * 0.5f;
        float innerLeft = left + BORDER_PX + 2f;
        float innerRight = right - BORDER_PX - 2f;
        float innerTop = top + BORDER_PX + 2f;
        float innerBottom = bottom - BORDER_PX - 2f;
        float divY = top + padV + headerH - 4f * dp;

        int pixelSize = (mode == BrushSizeGesture.Target.MINIMUM) ? settings.minimum : settings.maximum;
        String title = rotatingNib ? "NIB ANGLE" : modeLabel(mode);
        String valueText;
        if (rotatingNib) {
            valueText = settings.angle + "\u00B0";
        } else if (noteProfile != null && noteProfile.hasWidthControls()) {
            valueText = String.format(Locale.US, "%d px (%s mm)",
                    pixelSize, NotePenProfile.formatMm(noteProfile.activeWidthTenths()));
        } else if (technicalPencil) {
            valueText = String.format(Locale.US, "%d px (%s mm)",
                    pixelSize, BrushCatalog.technicalWidthCaption(pixelSize));
        } else if (canRotateNib) {
            valueText = pixelSize + " px \u00B7 " + settings.angle + "\u00B0";
        } else {
            valueText = pixelSize + " px";
        }

        float headerBaseline = top + padV + 26f * dp;
        float headerBottom = divY - MIN_STROKE_PX * 0.5f - 1f;

        if (!incremental) {
            // Outer white halo + white card fill + thick 4 px black border for maximum contrast.
            paint.setPathEffect(null);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.WHITE);
            canvas.drawRect(left - 3f, top - 3f, right + 3f, bottom + 3f, paint);

            paint.setStyle(Paint.Style.STROKE);
            paint.setColor(Color.BLACK);
            paint.setStrokeWidth(BORDER_PX);
            canvas.drawRect(left + BORDER_PX * 0.5f, top + BORDER_PX * 0.5f,
                    right - BORDER_PX * 0.5f, bottom - BORDER_PX * 0.5f, paint);

            drawHeaderText(canvas, left, right, headerBaseline, dp, title, valueText, true);

            // High-contrast divider under header (3 px)
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(MIN_STROKE_PX);
            canvas.drawLine(left + 12f * dp, divY, right - 12f * dp, divY, paint);
        } else {
            boolean titleChanged = rotatingNib != drawnRotatingNib || mode != drawnMode;
            boolean valueChanged = !valueText.equals(drawnValueText);
            if (titleChanged) {
                tempCardRect.set(innerLeft, innerTop, innerRight, headerBottom);
                paint.setPathEffect(null);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(Color.WHITE);
                canvas.drawRect(tempCardRect, paint);
                drawHeaderText(canvas, left, right, headerBaseline, dp, title, valueText, true);
                emitCardRect(tempCardRect, clampedX, clampedY, uprightDeg, changed);
            } else if (valueChanged) {
                paint.setTypeface(BOLD_SANS);
                paint.setTextSize(22f * dp);
                float curValueLeft = right - 16f * dp - paint.measureText(valueText);
                float clearLeft = Math.max(innerLeft, Math.min(prevValueLeft, curValueLeft) - 6f * dp);
                tempCardRect.set(clearLeft, innerTop, innerRight, headerBottom);
                paint.setPathEffect(null);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(Color.WHITE);
                canvas.drawRect(tempCardRect, paint);
                drawHeaderText(canvas, left, right, headerBaseline, dp, title, valueText, false);
                emitCardRect(tempCardRect, clampedX, clampedY, uprightDeg, changed);
            }
        }

        // 2. Live brush footprint preview inside fixed preview area (rotated at settings.angle)
        float previewTop = divY + MIN_STROKE_PX * 0.5f + 1f;
        float previewBottom = top + padV + headerH + previewAreaH;
        float previewCy = top + padV + headerH + previewAreaH * 0.5f;
        float maxR = Math.max(2f, settings.maximum * 0.5f * scale);
        float minR = Math.max(1.5f, settings.minimum * 0.5f * scale);
        float maxFootprintExtent = footprintExtent(settings, maxR, scale);
        float knobRadius = 15f * dp;
        float maxAllowedR = Math.min(previewAreaH * 0.5f - (canRotateNib ? knobRadius + 14f * dp : 8f * dp),
                cardW * 0.5f - 18f * dp);
        float drawScale = (maxFootprintExtent > maxAllowedR && maxFootprintExtent > 0f)
                ? (maxAllowedR / maxFootprintExtent) : 1f;
        float dispMaxR = Math.max(2f, maxR * drawScale);
        float dispMinR = Math.max(1.5f, minR * drawScale);
        float nibAngle = settings.head != ToolSettings.Head.ROUND ? settings.angle : 0f;

        computePreviewDirty(curPreviewDirty, previewCy, dispMaxR, scale * drawScale, nibAngle,
                settings, canRotateNib, previewAreaH, knobRadius, dp,
                innerLeft, previewTop, innerRight, previewBottom);

        if (incremental) {
            if (prevPreviewDirty.isEmpty()) {
                unionPreviewDirty.set(curPreviewDirty);
            } else {
                unionPreviewDirty.set(prevPreviewDirty);
                unionPreviewDirty.union(curPreviewDirty);
            }
            unionPreviewDirty.intersect(innerLeft, previewTop, innerRight, previewBottom);
            paint.setPathEffect(null);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.WHITE);
            canvas.drawRect(unionPreviewDirty, paint);
        }

        int previewClip = canvas.save();
        canvas.clipRect(innerLeft, previewTop, innerRight, previewBottom);
        if (mode == BrushSizeGesture.Target.SINGLE_WIDTH || rotatingNib) {
            drawProfile(canvas, 0f, previewCy, dispMaxR, scale * drawScale, nibAngle, settings, false, ACTIVE_STROKE_PX);
            if (rotatingNib && mode != BrushSizeGesture.Target.SINGLE_WIDTH && dispMaxR - dispMinR >= 4f) {
                drawProfile(canvas, 0f, previewCy, dispMinR, scale * drawScale, nibAngle, settings, true, REF_STROKE_PX);
            }
        } else if (mode == BrushSizeGesture.Target.MINIMUM) {
            drawProfile(canvas, 0f, previewCy, dispMaxR, scale * drawScale, nibAngle, settings, true, REF_STROKE_PX);
            drawProfile(canvas, 0f, previewCy, dispMinR, scale * drawScale, nibAngle, settings, false, ACTIVE_STROKE_PX);
        } else {
            drawProfile(canvas, 0f, previewCy, dispMaxR, scale * drawScale, nibAngle, settings, false, ACTIVE_STROKE_PX);
            if (dispMaxR - dispMinR >= 4f) {
                drawProfile(canvas, 0f, previewCy, dispMinR, scale * drawScale, nibAngle, settings, true, REF_STROKE_PX);
            }
        }

        // Circular Lasso-style rotate handle orbiting the nib preview center (for shaped nibs on 2-finger hold)
        if (canRotateNib) {
            float orbitR = previewAreaH * 0.5f - knobRadius - 6f * dp;
            double rad = Math.toRadians(nibAngle - 90.0);
            float knobX = (float) (Math.cos(rad) * orbitR);
            float knobY = previewCy + (float) (Math.sin(rad) * orbitR);

            // Subtle guide stem connecting preview center to the circular rotate badge
            paint.setPathEffect(null);
            paint.setStyle(Paint.Style.STROKE);
            paint.setColor(Color.BLACK);
            paint.setStrokeWidth(MIN_STROKE_PX);
            float stemStart = Math.min(orbitR - knobRadius, dispMaxR * 0.35f);
            float stemEnd = orbitR - knobRadius;
            if (stemEnd > stemStart + 4f) {
                canvas.drawLine((float) (Math.cos(rad) * stemStart), previewCy + (float) (Math.sin(rad) * stemStart),
                        (float) (Math.cos(rad) * stemEnd), previewCy + (float) (Math.sin(rad) * stemEnd), paint);
            }

            drawLassoRotateBadge(canvas, knobX, knobY, knobRadius, rotatingNib);

            rotatePivotViewX = viewCx;
            rotatePivotViewY = viewCy + previewCy;
            rotateKnobViewX = viewCx + knobX;
            rotateKnobViewY = viewCy + knobY;
            rotateKnobHitRadius = Math.max(knobRadius + 10f * dp, 26f * dp);
            hasRotateKnob = true;
        }
        canvas.restoreToCount(previewClip);

        if (incremental) {
            emitCardRect(unionPreviewDirty, clampedX, clampedY, uprightDeg, changed);
        }

        // 3. Left/Right arrow graphic with "Decrease" (left) and "Increase" (right) — static after initial draw
        if (!incremental) {
            float arrowCenterY = top + padV + headerH + previewAreaH + arrowH * 0.5f;
            float marginX = 16f * dp;
            float arrowLeft = left + marginX;
            float arrowRight = right - marginX;
            float headLen = 12f * dp;
            float headHalfH = 8f * dp;

            paint.setPathEffect(null);
            paint.setColor(Color.BLACK);
            paint.setTypeface(BOLD_SANS);
            paint.setTextSize(14f * dp);

            float textY = arrowCenterY + 5f * dp;
            String decLabel = "Decrease";
            String incLabel = "Increase";
            float decTextLeft = arrowLeft + headLen + 14f * dp;
            float incTextRight = arrowRight - headLen - 14f * dp;

            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(ARROW_STROKE_PX);
            float leftShaftEnd = decTextLeft - 4f * dp;
            canvas.drawLine(arrowLeft + headLen * 0.5f, arrowCenterY, leftShaftEnd, arrowCenterY, paint);
            drawArrowHead(canvas, arrowLeft, arrowCenterY, headLen, headHalfH, true);

            float rightShaftStart = incTextRight + 4f * dp;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(ARROW_STROKE_PX);
            canvas.drawLine(rightShaftStart, arrowCenterY, arrowRight - headLen * 0.5f, arrowCenterY, paint);
            drawArrowHead(canvas, arrowRight, arrowCenterY, headLen, headHalfH, false);

            float decWidth = paint.measureText(decLabel);
            float incWidth = paint.measureText(incLabel);
            float midLeft = decTextLeft + decWidth + 10f * dp;
            float midRight = incTextRight - incWidth - 10f * dp;
            if (midRight - midLeft > 12f * dp) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(MIN_STROKE_PX);
                canvas.drawLine(midLeft, arrowCenterY, midRight, arrowCenterY, paint);
            }

            paint.setStyle(Paint.Style.FILL);
            paint.setTextAlign(Paint.Align.LEFT);
            canvas.drawText(decLabel, decTextLeft, textY, paint);
            paint.setTextAlign(Paint.Align.RIGHT);
            canvas.drawText(incLabel, incTextRight, textY, paint);
        }

        // 4. Status hint line at bottom — only redrawn when state changes
        boolean hintChanged = !incremental || dragging != drawnDragging
                || rotatingNib != drawnRotatingNib || canRotateNib != drawnCanRotateNib;
        if (hintChanged) {
            float hintTop = bottom - padV - 18f * dp;
            if (incremental) {
                tempCardRect.set(innerLeft, hintTop, innerRight, innerBottom);
                paint.setPathEffect(null);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(Color.WHITE);
                canvas.drawRect(tempCardRect, paint);
            }
            paint.setColor(Color.BLACK);
            paint.setStyle(Paint.Style.FILL);
            paint.setTypeface(Typeface.SANS_SERIF);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTextSize(12f * dp);
            String hint;
            if (dragging) {
                hint = rotatingNib ? "Drag around nib to rotate \u00B7 lift pen to apply"
                        : "Drag left/right \u00B7 lift pen to apply";
            } else {
                hint = canRotateNib ? "Drag left/right for size \u00B7 drag circle to rotate"
                        : "Touch pen & drag left/right";
            }
            canvas.drawText(hint, 0f, bottom - padV - 2f * dp, paint);
            if (incremental) {
                emitCardRect(tempCardRect, clampedX, clampedY, uprightDeg, changed);
            }
        }

        canvas.restoreToCount(saved);

        cardDrawn = true;
        drawnTarget = target;
        drawnCx = clampedX;
        drawnCy = clampedY;
        drawnCardW = cardW;
        drawnCardH = cardH;
        drawnUprightDeg = uprightDeg;
        drawnMode = mode;
        drawnCanRotateNib = canRotateNib;
        drawnRotatingNib = rotatingNib;
        drawnDragging = dragging;
        drawnValueText = valueText;
        prevPreviewDirty.set(curPreviewDirty);

        if (!incremental && changed != null) changed.accept(new Rect(savedRect));
    }

    private void drawHeaderText(Canvas canvas, float left, float right, float baseline, float dp,
                                String title, String valueText, boolean drawTitle) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.BLACK);
        paint.setTypeface(BOLD_SANS);
        if (drawTitle) {
            paint.setTextAlign(Paint.Align.LEFT);
            paint.setTextSize(15f * dp);
            canvas.drawText(title, left + 16f * dp, baseline, paint);
        }
        paint.setTextAlign(Paint.Align.RIGHT);
        paint.setTextSize(22f * dp);
        canvas.drawText(valueText, right - 16f * dp, baseline + 2f * dp, paint);
        prevValueLeft = right - 16f * dp - paint.measureText(valueText);
    }

    private void computePreviewDirty(RectF out, float previewCy, float dispMaxR, float effectiveScale,
                                     float nibAngle, ToolSettings settings, boolean canRotateNib,
                                     float previewAreaH, float knobRadius, float dp,
                                     float clipL, float clipT, float clipR, float clipB) {
        float pad = ACTIVE_STROKE_PX * 1.5f + 3f;
        float hx, hy;
        if (settings.head == ToolSettings.Head.ROUND && !settings.tool.water) {
            hx = dispMaxR + pad;
            hy = dispMaxR + pad;
        } else {
            float minorPx = Math.max(1.5f, BrushStamp.minor(settings, dispMaxR / effectiveScale) * effectiveScale);
            double rad = Math.toRadians(nibAngle);
            float c = (float) Math.abs(Math.cos(rad));
            float s = (float) Math.abs(Math.sin(rad));
            hx = dispMaxR * c + minorPx * s + pad;
            hy = dispMaxR * s + minorPx * c + pad;
        }
        out.set(-hx, previewCy - hy, hx, previewCy + hy);
        if (canRotateNib) {
            float orbitR = previewAreaH * 0.5f - knobRadius - 6f * dp;
            double rad = Math.toRadians(nibAngle - 90.0);
            float knobX = (float) (Math.cos(rad) * orbitR);
            float knobY = previewCy + (float) (Math.sin(rad) * orbitR);
            float kr = knobRadius + MIN_STROKE_PX + 3f;
            out.union(knobX - kr, knobY - kr, knobX + kr, knobY + kr);
        }
        out.intersect(clipL, clipT, clipR, clipB);
    }

    private void emitCardRect(RectF cardRect, float cx, float cy, int uprightDeg, Consumer<Rect> changed) {
        if (changed == null || cardRect.isEmpty()) return;
        float l = cardRect.left, t = cardRect.top, r = cardRect.right, b = cardRect.bottom;
        float tl, tt, tr, tb;
        int norm = ((uprightDeg % 360) + 360) % 360;
        if (norm == 90) {
            tl = cx - b; tt = cy + l; tr = cx - t; tb = cy + r;
        } else if (norm == 180) {
            tl = cx - r; tt = cy - b; tr = cx - l; tb = cy - t;
        } else if (norm == 270) {
            tl = cx + t; tt = cy - r; tr = cx + b; tb = cy - l;
        } else {
            tl = cx + l; tt = cy + t; tr = cx + r; tb = cy + b;
        }
        int il = Math.max(savedRect.left, (int) Math.floor(tl) - 2);
        int it = Math.max(savedRect.top, (int) Math.floor(tt) - 2);
        int ir = Math.min(savedRect.right, (int) Math.ceil(tr) + 2);
        int ib = Math.min(savedRect.bottom, (int) Math.ceil(tb) + 2);
        if (ir > il && ib > it) {
            targetDirty.set(il, it, ir, ib);
            changed.accept(new Rect(targetDirty));
        }
    }

    private static String modeLabel(BrushSizeGesture.Target mode) {
        switch (mode) {
            case MINIMUM: return "MIN SIZE";
            case MAXIMUM: return "MAX SIZE";
            case SINGLE_WIDTH: return "BRUSH SIZE";
            default: return "SIZE";
        }
    }

    private void drawArrowHead(Canvas canvas, float tipX, float cy, float len, float halfH, boolean left) {
        arrowPath.reset();
        float baseX = left ? tipX + len : tipX - len;
        arrowPath.moveTo(tipX, cy);
        arrowPath.lineTo(baseX, cy - halfH);
        arrowPath.lineTo(baseX, cy + halfH);
        arrowPath.close();
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.BLACK);
        canvas.drawPath(arrowPath, paint);
    }

    /** Draws the circular Lasso-style rotate badge (circle + 260° arc + arrowhead inside). */
    private void drawLassoRotateBadge(Canvas canvas, float cx, float cy, float radius, boolean active) {
        float ring = MIN_STROKE_PX;
        paint.setPathEffect(null);
        paint.setStyle(Paint.Style.FILL);
        // Outer white halo so the circle pops cleanly over nib outlines.
        paint.setColor(Color.WHITE);
        canvas.drawCircle(cx, cy, radius + ring, paint);
        // Outer black circle
        paint.setColor(Color.BLACK);
        canvas.drawCircle(cx, cy, radius, paint);
        // Interior fill (inverted black with white arrow while actively rotating)
        paint.setColor(active ? Color.BLACK : Color.WHITE);
        canvas.drawCircle(cx, cy, Math.max(1f, radius - ring), paint);

        int fg = active ? Color.WHITE : Color.BLACK;
        paint.setColor(fg);
        float r = radius * 0.52f;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(MIN_STROKE_PX);
        arcBounds.set(cx - r, cy - r, cx + r, cy + r);
        // 260-degree clockwise arc ending near the top-right with an arrowhead (matches CanvasGuide.BADGE_ROTATE).
        canvas.drawArc(arcBounds, 40f, 260f, false, paint);
        double a = Math.toRadians(300.0);
        float tipX = cx + (float) (Math.cos(a) * r);
        float tipY = cy + (float) (Math.sin(a) * r);
        float head = Math.max(5f, radius * 0.36f);
        float tx = (float) (-Math.sin(a)), ty = (float) (Math.cos(a));
        float nx = (float) (Math.cos(a)), ny = (float) (Math.sin(a));
        paint.setStyle(Paint.Style.FILL);
        arrowPath.reset();
        arrowPath.moveTo(tipX + tx * head * 0.65f, tipY + ty * head * 0.65f);
        arrowPath.lineTo(tipX - tx * head * 0.45f + nx * head * 0.55f, tipY - ty * head * 0.45f + ny * head * 0.55f);
        arrowPath.lineTo(tipX - tx * head * 0.45f - nx * head * 0.55f, tipY - ty * head * 0.45f - ny * head * 0.55f);
        arrowPath.close();
        canvas.drawPath(arrowPath, paint);
    }

    private float footprintExtent(ToolSettings settings, float radiusPx, float scale) {
        if (settings.head == ToolSettings.Head.FLAT) {
            float minor = BrushStamp.minor(settings, radiusPx / scale) * scale;
            return (float) Math.hypot(radiusPx, minor);
        }
        return radiusPx;
    }

    private void drawProfile(Canvas canvas, float cx, float cy, float radiusPx, float scale,
                             float angleDeg, ToolSettings settings, boolean dashed, float strokePx) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(Color.BLACK);
        paint.setStrokeWidth(Math.max(MIN_STROKE_PX, strokePx));
        paint.setPathEffect(dashed ? DASH : null);

        if (settings.head == ToolSettings.Head.ROUND && !settings.tool.water) {
            canvas.drawCircle(cx, cy, radiusPx, paint);
        } else {
            float minorPx = Math.max(1.5f, BrushStamp.minor(settings, radiusPx / scale) * scale);
            int saved = canvas.save();
            if (angleDeg != 0f) canvas.rotate(angleDeg, cx, cy);
            profileBox.set(cx - radiusPx, cy - minorPx, cx + radiusPx, cy + minorPx);
            if (settings.head == ToolSettings.Head.FLAT) {
                canvas.drawRect(profileBox, paint);
            } else {
                canvas.drawOval(profileBox, paint);
            }
            canvas.restoreToCount(saved);
        }
        paint.setPathEffect(null);
    }

    private boolean savePatch(Bitmap target, float cx, float cy, float halfW, float halfH) {
        int left = Math.max(0, (int) Math.floor(cx - halfW));
        int top = Math.max(0, (int) Math.floor(cy - halfH));
        int right = Math.min(target.getWidth(), (int) Math.ceil(cx + halfW));
        int bottom = Math.min(target.getHeight(), (int) Math.ceil(cy + halfH));
        if (right <= left || bottom <= top) {
            savedRect.setEmpty();
            return false;
        }
        int w = right - left, h = bottom - top;
        int need = w * h;
        if (savedPixels.length < need) savedPixels = new int[need];
        target.getPixels(savedPixels, 0, w, left, top, w, h);
        savedRect.set(left, top, right, bottom);
        return true;
    }
}
