package io.github.mpdairy.monopaint;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Rect;
import java.util.function.Consumer;

/**
 * Draws a strictly black-and-white brush size/shape cursor directly onto the presented
 * raster so it can travel through {@link Mode#FAST_BINARY} without leaving gray artifacts.
 * Saves the rectangular patch beneath so {@link #erase} restores the exact artwork pixels.
 */
final class BrushCursor {
    private static final float OUTER_WHITE_WIDTH = 3f;
    private static final float INNER_BLACK_WIDTH = 1f;
    private static final float PADDING = 4f;
    private static final DashPathEffect OUTER_DASH = new DashPathEffect(new float[]{6f, 4f}, 0f);

    private final Paint paint = new Paint();
    private final Rect savedRect = new Rect();
    private int[] savedPixels = new int[0];

    BrushCursor() {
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
     * Hover preview: when minimum and maximum differ noticeably, shows the maximum profile
     * as a dashed outline and the minimum profile as a solid outline inside it. For fixed-width
     * brushes, shows a single solid outline.
     */
    void showHover(Bitmap target, float cx, float cy, float scale, float angle,
                   ToolSettings settings, Consumer<Rect> changed) {
        if (target == null || target.isRecycled() || settings == null || !settings.supportsCursor()) return;
        if (!Float.isFinite(cx) || !Float.isFinite(cy) || !Float.isFinite(scale) || scale <= 0f) return;

        float maxR = Math.max(0.5f, settings.maximum * 0.5f * scale);
        float minR = Math.max(0.5f, settings.minimum * 0.5f * scale);
        float outerExtent = extent(settings, maxR, scale);
        if (!savePatch(target, cx, cy, outerExtent + PADDING)) return;

        Canvas canvas = new Canvas(target);
        if (maxR - minR >= 3f) {
            drawProfile(canvas, cx, cy, maxR, scale, angle, settings, true);
            if (minR < 2f) {
                drawCenterDot(canvas, cx, cy);
            } else {
                drawProfile(canvas, cx, cy, minR, scale, angle, settings, false);
            }
        } else {
            drawProfile(canvas, cx, cy, Math.max(1.5f, maxR), scale, angle, settings, false);
        }
        if (changed != null) changed.accept(new Rect(savedRect));
    }

    /** Live drawing cursor: shows the current pressure/tilt profile as a single solid outline. */
    void showLive(Bitmap target, float cx, float cy, float scale, float liveDiameterPage,
                  float angle, ToolSettings settings, Consumer<Rect> changed) {
        if (target == null || target.isRecycled() || settings == null || !settings.supportsCursor()) return;
        if (!Float.isFinite(cx) || !Float.isFinite(cy) || !Float.isFinite(scale) || scale <= 0f) return;

        float r = Math.max(1.5f, liveDiameterPage * 0.5f * scale);
        float outerExtent = extent(settings, r, scale);
        if (!savePatch(target, cx, cy, outerExtent + PADDING)) return;

        Canvas canvas = new Canvas(target);
        drawProfile(canvas, cx, cy, r, scale, angle, settings, false);
        if (changed != null) changed.accept(new Rect(savedRect));
    }

    private float extent(ToolSettings settings, float radiusPx, float scale) {
        if (settings.head == ToolSettings.Head.FLAT) {
            float minor = BrushStamp.minor(settings, radiusPx / scale) * scale;
            return (float) Math.hypot(radiusPx, minor);
        }
        return radiusPx;
    }

    private boolean savePatch(Bitmap target, float cx, float cy, float half) {
        int left = Math.max(0, (int) Math.floor(cx - half));
        int top = Math.max(0, (int) Math.floor(cy - half));
        int right = Math.min(target.getWidth(), (int) Math.ceil(cx + half));
        int bottom = Math.min(target.getHeight(), (int) Math.ceil(cy + half));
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

    private void drawCenterDot(Canvas canvas, float cx, float cy) {
        paint.setPathEffect(null);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.WHITE);
        canvas.drawRect(cx - 1.5f, cy - 1.5f, cx + 1.5f, cy + 1.5f, paint);
        paint.setColor(Color.BLACK);
        canvas.drawRect(cx - 0.5f, cy - 0.5f, cx + 0.5f, cy + 0.5f, paint);
    }

    private void drawProfile(Canvas canvas, float cx, float cy, float radiusPx, float scale,
                             float angle, ToolSettings settings, boolean dashed) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setPathEffect(dashed ? OUTER_DASH : null);

        // White backing first so the outline stays visible over solid black ink.
        paint.setColor(Color.WHITE);
        paint.setStrokeWidth(OUTER_WHITE_WIDTH);
        drawShape(canvas, cx, cy, radiusPx, scale, angle, settings);

        paint.setColor(Color.BLACK);
        paint.setStrokeWidth(INNER_BLACK_WIDTH);
        drawShape(canvas, cx, cy, radiusPx, scale, angle, settings);
        paint.setPathEffect(null);
    }

    private void drawShape(Canvas canvas, float cx, float cy, float radiusPx, float scale,
                           float angle, ToolSettings settings) {
        if (settings.head == ToolSettings.Head.ROUND && !settings.tool.water) {
            canvas.drawCircle(cx, cy, radiusPx, paint);
            return;
        }
        float minorPx = Math.max(0.5f, BrushStamp.minor(settings, radiusPx / scale) * scale);
        int saved = canvas.save();
        canvas.rotate(angle, cx, cy);
        if (settings.head == ToolSettings.Head.FLAT) {
            canvas.drawRect(cx - radiusPx, cy - minorPx, cx + radiusPx, cy + minorPx, paint);
        } else {
            canvas.drawOval(cx - radiusPx, cy - minorPx, cx + radiusPx, cy + minorPx, paint);
        }
        canvas.restoreToCount(saved);
    }
}
