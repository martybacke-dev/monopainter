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
 * High-contrast, strictly black-and-white on-canvas overlay shown during brush-size
 * configuration mode. Saves the underlying pixels of the presented bitmap so {@link #erase}
 * restores the exact artwork cleanly through {@link io.github.mpdairy.fasteink.Mode#FAST_BINARY}.
 *
 * <p>All strokes and borders use at least {@link #MIN_STROKE_PX} (3 px) regardless of the
 * user's Brush Cursor thickness setting.
 */
final class BrushSizeOverlay {
    static final int MIN_STROKE_PX = 3;
    private static final float ACTIVE_STROKE_PX = 4f;
    private static final float REF_STROKE_PX = 3f;
    private static final float BORDER_PX = 4f;
    private static final float ARROW_STROKE_PX = 4f;

    private final Paint paint = new Paint();
    private final Path arrowPath = new Path();
    private final Rect savedRect = new Rect();
    private int[] savedPixels = new int[0];

    BrushSizeOverlay() {
        paint.setAntiAlias(false);
        paint.setStrokeCap(Paint.Cap.BUTT);
        paint.setStrokeJoin(Paint.Join.MITER);
    }

    boolean isVisible() {
        return !savedRect.isEmpty();
    }

    /** Clears saved state without restoring (used after the presented raster is replaced). */
    void forget() {
        savedRect.setEmpty();
    }

    /** Restores the pixels saved before the last draw and notifies {@code changed}. */
    void erase(Bitmap target, Consumer<Rect> changed) {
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

    /**
     * Draws the brush-size configuration HUD (title, pixel size number, live brush footprint,
     * and labeled left/right "Decrease" / "Increase" arrows) centered at {@code (cx, cy)} in
     * {@code target} coordinates, rotated by {@code uprightDeg} so text and arrows always read
     * horizontally in the user's current app orientation.
     */
    void show(Bitmap target, float cx, float cy, float density, float pageScale, int uprightDeg,
              BrushSizeGesture.Target mode, ToolSettings settings, NotePenProfile noteProfile,
              boolean dragging, Consumer<Rect> changed) {
        if (target == null || target.isRecycled() || settings == null || mode == BrushSizeGesture.Target.NONE) return;

        float dp = Math.max(1f, density);
        float scale = Math.max(0.1f, pageScale);

        // Determine display dimensions and active/reference radii for the footprint preview.
        int pixelSize = (mode == BrushSizeGesture.Target.MINIMUM) ? settings.minimum : settings.maximum;
        float maxR = Math.max(2f, settings.maximum * 0.5f * scale);
        float minR = Math.max(1.5f, settings.minimum * 0.5f * scale);
        float maxFootprintExtent = Math.min(140f * dp, footprintExtent(settings, maxR, scale));
        float previewAreaH = Math.max(46f * dp, Math.min(180f * dp, maxFootprintExtent * 2f + 16f * dp));

        float cardW = Math.min(340f * dp, Math.max(260f * dp, maxFootprintExtent * 2f + 48f * dp));
        float headerH = 44f * dp;
        float arrowH = 42f * dp;
        float hintH = 22f * dp;
        float padV = 12f * dp;
        float cardH = padV + headerH + previewAreaH + arrowH + hintH + padV;

        // Clamp card center so it stays fully inside target bounds.
        boolean swapped = (Math.abs(uprightDeg) % 180) == 90;
        float halfW = (swapped ? cardH : cardW) * 0.5f + 6f;
        float halfH = (swapped ? cardW : cardH) * 0.5f + 6f;
        float clampedX = Math.max(halfW, Math.min(target.getWidth() - halfW, cx));
        float clampedY = Math.max(halfH, Math.min(target.getHeight() - halfH, cy));

        if (!savePatch(target, clampedX, clampedY, halfW, halfH)) return;

        Canvas canvas = new Canvas(target);
        int saved = canvas.save();
        canvas.translate(clampedX, clampedY);
        if (uprightDeg != 0) canvas.rotate(uprightDeg);

        float left = -cardW * 0.5f;
        float top = -cardH * 0.5f;
        float right = cardW * 0.5f;
        float bottom = cardH * 0.5f;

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

        // 1. Header: Mode label + bold pixel size readout
        String title = modeLabel(mode);
        String sizeText = noteProfile != null && noteProfile.hasWidthControls()
                ? String.format(Locale.US, "%d px (%s mm)", pixelSize, NotePenProfile.formatMm(noteProfile.activeWidthTenths()))
                : pixelSize + " px";

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.BLACK);
        paint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
        paint.setTextAlign(Paint.Align.LEFT);
        paint.setTextSize(15f * dp);
        float headerBaseline = top + padV + 26f * dp;
        canvas.drawText(title, left + 16f * dp, headerBaseline, paint);

        paint.setTextAlign(Paint.Align.RIGHT);
        paint.setTextSize(22f * dp);
        canvas.drawText(sizeText, right - 16f * dp, headerBaseline + 2f * dp, paint);

        // Thin high-contrast divider under header (3 px)
        float divY = top + padV + headerH - 4f * dp;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(MIN_STROKE_PX);
        canvas.drawLine(left + 12f * dp, divY, right - 12f * dp, divY, paint);

        // 2. Live brush footprint preview (high-contrast >= 3 px outlines)
        float previewCy = top + padV + headerH + previewAreaH * 0.5f;
        float maxAllowedR = (previewAreaH * 0.5f) - 6f * dp;
        float drawScale = (maxFootprintExtent > maxAllowedR && maxFootprintExtent > 0f)
                ? (maxAllowedR / maxFootprintExtent) : 1f;
        float dispMaxR = Math.max(2f, maxR * drawScale);
        float dispMinR = Math.max(1.5f, minR * drawScale);

        if (mode == BrushSizeGesture.Target.SINGLE_WIDTH) {
            drawProfile(canvas, 0f, previewCy, dispMaxR, scale * drawScale, settings, false, ACTIVE_STROKE_PX);
        } else if (mode == BrushSizeGesture.Target.MINIMUM) {
            // Reference max ring (dashed 3 px) + active min ring (solid 4 px)
            drawProfile(canvas, 0f, previewCy, dispMaxR, scale * drawScale, settings, true, REF_STROKE_PX);
            drawProfile(canvas, 0f, previewCy, dispMinR, scale * drawScale, settings, false, ACTIVE_STROKE_PX);
        } else {
            // Active max ring (solid 4 px) + reference min ring (dashed 3 px)
            drawProfile(canvas, 0f, previewCy, dispMaxR, scale * drawScale, settings, false, ACTIVE_STROKE_PX);
            if (dispMaxR - dispMinR >= 4f) {
                drawProfile(canvas, 0f, previewCy, dispMinR, scale * drawScale, settings, true, REF_STROKE_PX);
            }
        }

        // 3. Left/Right arrow graphic with "Decrease" (left) and "Increase" (right)
        float arrowCenterY = top + padV + headerH + previewAreaH + arrowH * 0.5f;
        float marginX = 16f * dp;
        float arrowLeft = left + marginX;
        float arrowRight = right - marginX;
        float headLen = 12f * dp;
        float headHalfH = 8f * dp;

        paint.setPathEffect(null);
        paint.setColor(Color.BLACK);
        paint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
        paint.setTextSize(14f * dp);

        // Labels next to arrows
        float textY = arrowCenterY + 5f * dp;
        paint.setStyle(Paint.Style.FILL);
        paint.setTextAlign(Paint.Align.LEFT);
        String decLabel = "Decrease";
        String incLabel = "Increase";
        float decTextLeft = arrowLeft + headLen + 14f * dp;
        float incTextRight = arrowRight - headLen - 14f * dp;

        // Left arrow shaft & head
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(ARROW_STROKE_PX);
        float leftShaftEnd = decTextLeft - 4f * dp;
        canvas.drawLine(arrowLeft + headLen * 0.5f, arrowCenterY, leftShaftEnd, arrowCenterY, paint);
        drawArrowHead(canvas, arrowLeft, arrowCenterY, headLen, headHalfH, true);

        // Right arrow shaft & head
        float rightShaftStart = incTextRight + 4f * dp;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(ARROW_STROKE_PX);
        canvas.drawLine(rightShaftStart, arrowCenterY, arrowRight - headLen * 0.5f, arrowCenterY, paint);
        drawArrowHead(canvas, arrowRight, arrowCenterY, headLen, headHalfH, false);

        // Center connector bar between labels if room allows
        float decWidth = paint.measureText(decLabel);
        float incWidth = paint.measureText(incLabel);
        float midLeft = decTextLeft + decWidth + 10f * dp;
        float midRight = incTextRight - incWidth - 10f * dp;
        if (midRight - midLeft > 12f * dp) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(MIN_STROKE_PX);
            canvas.drawLine(midLeft, arrowCenterY, midRight, arrowCenterY, paint);
        }

        // Draw "Decrease" and "Increase" labels
        paint.setStyle(Paint.Style.FILL);
        paint.setTextAlign(Paint.Align.LEFT);
        canvas.drawText(decLabel, decTextLeft, textY, paint);
        paint.setTextAlign(Paint.Align.RIGHT);
        canvas.drawText(incLabel, incTextRight, textY, paint);

        // 4. Status hint line at bottom
        paint.setTypeface(Typeface.SANS_SERIF);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTextSize(12f * dp);
        String hint = dragging ? "Drag left/right · lift pen to apply" : "Touch pen & drag left/right";
        canvas.drawText(hint, 0f, bottom - padV - 2f * dp, paint);

        canvas.restoreToCount(saved);
        if (changed != null) changed.accept(new Rect(savedRect));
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

    private float footprintExtent(ToolSettings settings, float radiusPx, float scale) {
        if (settings.head == ToolSettings.Head.FLAT) {
            float minor = BrushStamp.minor(settings, radiusPx / scale) * scale;
            return (float) Math.hypot(radiusPx, minor);
        }
        return radiusPx;
    }

    private void drawProfile(Canvas canvas, float cx, float cy, float radiusPx, float scale,
                             ToolSettings settings, boolean dashed, float strokePx) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(Color.BLACK);
        paint.setStrokeWidth(Math.max(MIN_STROKE_PX, strokePx));
        paint.setPathEffect(dashed ? new DashPathEffect(new float[]{10f, 7f}, 0f) : null);

        if (settings.head == ToolSettings.Head.ROUND && !settings.tool.water) {
            canvas.drawCircle(cx, cy, radiusPx, paint);
        } else {
            float minorPx = Math.max(1.5f, BrushStamp.minor(settings, radiusPx / scale) * scale);
            RectF box = new RectF(cx - radiusPx, cy - minorPx, cx + radiusPx, cy + minorPx);
            if (settings.head == ToolSettings.Head.FLAT) {
                canvas.drawRect(box, paint);
            } else {
                canvas.drawOval(box, paint);
            }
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
