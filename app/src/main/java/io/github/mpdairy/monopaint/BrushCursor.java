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
    static final int MIN_THICKNESS = 1;
    static final int MAX_THICKNESS = 6;
    static final int DEFAULT_THICKNESS = 1;

    private final Paint paint = new Paint();
    private final Rect savedRect = new Rect();
    private int[] savedPixels = new int[0];

    BrushCursor() {
        paint.setAntiAlias(false);
        paint.setStrokeCap(Paint.Cap.BUTT);
        paint.setStrokeJoin(Paint.Join.MITER);
    }

    static int clampThickness(int px) {
        return Math.max(MIN_THICKNESS, Math.min(MAX_THICKNESS, px));
    }

    private static DashPathEffect dashEffect(float blackWidth) {
        float on = 6f + (blackWidth - 1f) * 2f;
        float off = 4f + (blackWidth - 1f) * 1.5f;
        return new DashPathEffect(new float[]{on, off}, 0f);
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
                   ToolSettings settings, int thicknessPx, Consumer<Rect> changed) {
        if (target == null || target.isRecycled() || settings == null || !settings.supportsCursor()) return;
        if (!Float.isFinite(cx) || !Float.isFinite(cy) || !Float.isFinite(scale) || scale <= 0f) return;

        float blackWidth = clampThickness(thicknessPx);
        float padding = blackWidth + 4f;
        float maxR = Math.max(0.5f, settings.maximum * 0.5f * scale);
        float minR = Math.max(0.5f, settings.minimum * 0.5f * scale);
        float outerExtent = extent(settings, maxR, scale);
        if (!savePatch(target, cx, cy, outerExtent + padding)) return;

        Canvas canvas = new Canvas(target);
        if (maxR - minR >= 3f) {
            drawProfile(canvas, cx, cy, maxR, scale, angle, settings, true, blackWidth);
            if (minR < 2f) {
                drawCenterDot(canvas, cx, cy, blackWidth);
            } else {
                drawProfile(canvas, cx, cy, minR, scale, angle, settings, false, blackWidth);
            }
        } else {
            drawProfile(canvas, cx, cy, Math.max(1.5f, maxR), scale, angle, settings, false, blackWidth);
        }
        if (changed != null) changed.accept(new Rect(savedRect));
    }

    /** Live drawing cursor: shows the current pressure/tilt profile as a single solid outline. */
    void showLive(Bitmap target, float cx, float cy, float scale, float liveDiameterPage,
                  float angle, ToolSettings settings, int thicknessPx, Consumer<Rect> changed) {
        if (target == null || target.isRecycled() || settings == null || !settings.supportsCursor()) return;
        if (!Float.isFinite(cx) || !Float.isFinite(cy) || !Float.isFinite(scale) || scale <= 0f) return;

        float blackWidth = clampThickness(thicknessPx);
        float padding = blackWidth + 4f;
        float r = Math.max(1.5f, liveDiameterPage * 0.5f * scale);
        float outerExtent = extent(settings, r, scale);
        if (!savePatch(target, cx, cy, outerExtent + padding)) return;

        Canvas canvas = new Canvas(target);
        drawProfile(canvas, cx, cy, r, scale, angle, settings, false, blackWidth);
        if (changed != null) changed.accept(new Rect(savedRect));
    }

    /**
     * Renders a live Settings preview showing the concentric dashed max + solid min outline
     * straddling a half-white / half-black background at the chosen pixel thickness.
     */
    static void drawPreview(Canvas canvas, int width, int height, int thicknessPx) {
        if (width <= 0 || height <= 0) return;
        float blackWidth = clampThickness(thicknessPx);
        float whiteWidth = blackWidth + 2f;
        int mid = width / 2;

        Paint p = new Paint();
        p.setAntiAlias(false);
        p.setStrokeCap(Paint.Cap.BUTT);
        p.setStrokeJoin(Paint.Join.MITER);

        p.setStyle(Paint.Style.FILL);
        p.setColor(Color.WHITE);
        canvas.drawRect(0, 0, mid, height, p);
        p.setColor(Color.BLACK);
        canvas.drawRect(mid, 0, width, height, p);

        float cx = mid;
        float cy = height * 0.5f;
        float maxR = Math.max(8f, Math.min(width, height) * 0.38f - blackWidth);
        float minR = Math.max(4f, maxR * 0.45f);

        p.setStyle(Paint.Style.STROKE);
        DashPathEffect dash = dashEffect(blackWidth);

        // Outer dashed ring (max size)
        p.setPathEffect(dash);
        p.setColor(Color.WHITE);
        p.setStrokeWidth(whiteWidth);
        canvas.drawCircle(cx, cy, maxR, p);
        p.setColor(Color.BLACK);
        p.setStrokeWidth(blackWidth);
        canvas.drawCircle(cx, cy, maxR, p);

        // Inner solid ring (min size)
        p.setPathEffect(null);
        p.setColor(Color.WHITE);
        p.setStrokeWidth(whiteWidth);
        canvas.drawCircle(cx, cy, minR, p);
        p.setColor(Color.BLACK);
        p.setStrokeWidth(blackWidth);
        canvas.drawCircle(cx, cy, minR, p);

        // Crisp 1-px frame
        p.setColor(0xff888888);
        p.setStrokeWidth(1f);
        canvas.drawRect(0.5f, 0.5f, width - 0.5f, height - 0.5f, p);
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

    private void drawCenterDot(Canvas canvas, float cx, float cy, float blackWidth) {
        float blackHalf = Math.max(0.5f, blackWidth * 0.5f);
        float whiteHalf = blackHalf + 1f;
        paint.setPathEffect(null);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.WHITE);
        canvas.drawRect(cx - whiteHalf, cy - whiteHalf, cx + whiteHalf, cy + whiteHalf, paint);
        paint.setColor(Color.BLACK);
        canvas.drawRect(cx - blackHalf, cy - blackHalf, cx + blackHalf, cy + blackHalf, paint);
    }

    private void drawProfile(Canvas canvas, float cx, float cy, float radiusPx, float scale,
                             float angle, ToolSettings settings, boolean dashed, float blackWidth) {
        float whiteWidth = blackWidth + 2f;
        paint.setStyle(Paint.Style.STROKE);
        paint.setPathEffect(dashed ? dashEffect(blackWidth) : null);

        // White backing first so the outline stays visible over solid black ink.
        paint.setColor(Color.WHITE);
        paint.setStrokeWidth(whiteWidth);
        drawShape(canvas, cx, cy, radiusPx, scale, angle, settings);

        paint.setColor(Color.BLACK);
        paint.setStrokeWidth(blackWidth);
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
