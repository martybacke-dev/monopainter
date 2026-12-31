package io.github.mpdairy.monopaint;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import java.util.Arrays;

/**
 * Caches a lightweight per-pixel coverage mask for the active page's {@link DrawingGuide.Config}
 * and composites it cleanly either above or below artwork layers for display and optional export.
 */
final class DrawingGuideRenderer {
    private static final int MARK_LINE = 1;
    private static final int MARK_HORIZON = 2;
    private static final int COLOR_LINE = 0xffff0000;
    private static final int COLOR_HORIZON = 0xff0000ff;

    private byte[] cachedMask;
    private int cachedWidth, cachedHeight;
    private DrawingGuide.Config cachedConfig;

    void clear() {
        cachedMask = null;
        cachedConfig = null;
        cachedWidth = 0;
        cachedHeight = 0;
    }

    /** Returns the cached 1-byte-per-pixel mask for {@code config}, or null when hidden. */
    byte[] mask(DrawingGuide.Config config, int width, int height) {
        if (config == null || !config.visible || width <= 0 || height <= 0) {
            clear();
            return null;
        }
        DrawingGuide.Config c = config.materialize(width, height);
        if (cachedMask != null && cachedWidth == width && cachedHeight == height && c.sameRaster(cachedConfig)) {
            return cachedMask;
        }
        cachedMask = rasterizeMask(c, width, height);
        cachedWidth = width;
        cachedHeight = height;
        cachedConfig = c;
        return cachedMask;
    }

    /** Builds a one-off mask (for background export threads without touching UI cache). */
    static byte[] rasterizeMask(DrawingGuide.Config config, int width, int height) {
        DrawingGuide.Config c = config.materialize(width, height);
        Bitmap scratch = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        try {
            Canvas canvas = new Canvas(scratch);
            drawGeometry(canvas, c, width, height);
            byte[] mask = new byte[width * height];
            int strip = Math.min(height, 128);
            int[] row = new int[width * strip];
            for (int top = 0; top < height; top += strip) {
                int h = Math.min(strip, height - top);
                scratch.getPixels(row, 0, width, 0, top, width, h);
                int base = top * width;
                int count = width * h;
                for (int i = 0; i < count; i++) {
                    int px = row[i];
                    if (px == COLOR_HORIZON) mask[base + i] = MARK_HORIZON;
                    else if (px == COLOR_LINE) mask[base + i] = MARK_LINE;
                }
            }
            return mask;
        } finally {
            scratch.recycle();
        }
    }

    /** Renders a dirty rectangle of {@code document} with the guide grid into {@code pixels}. */
    static void renderRect(ToneDocument document, DrawingGuide.Config config, byte[] guideMask,
                           int[] pixels, int x, int y, int w, int h, boolean dither) {
        boolean above = config.aboveArtwork;
        int opLine = config.opacity;
        int opHorizon = Math.min(100, opLine + 20);
        int docWidth = document.width;
        for (int row = 0; row < h; row++) {
            int py = y + row;
            int maskRow = py * docWidth + x;
            int outRow = row * w;
            for (int col = 0; col < w; col++) {
                int px = x + col;
                int hatch = document.maskHatch(px, py);
                if (hatch >= 0) {
                    pixels[outRow + col] = hatch == 0 ? 0xff000000 : 0xffffffff;
                    continue;
                }
                int m = guideMask[maskRow + col];
                int tone;
                if (m == 0) {
                    tone = document.compositeTone(px, py);
                } else {
                    int op = m == MARK_HORIZON ? opHorizon : opLine;
                    tone = compositeGuidedPixel(document, px, py, above, op);
                }
                pixels[outRow + col] = dither
                        ? DotPattern.pixel(tone, px, py)
                        : (0xff000000 | (tone << 16) | (tone << 8) | tone);
            }
        }
    }

    /**
     * Applies the visible guide grid onto a freshly composed page bitmap (only touching
     * pixels marked in the guide mask, typically 1-4% of the page).
     */
    void applyToBitmap(ToneDocument document, Bitmap target, boolean dither) {
        DrawingGuide.Config g = document.guide();
        byte[] guideMask = mask(g, document.width, document.height);
        if (guideMask == null) return;
        applyMaskToBitmap(document, g, guideMask, target, dither);
    }

    /** Stateless version for background export threads. */
    static void applyMaskToBitmap(ToneDocument document, DrawingGuide.Config config, byte[] guideMask,
                                  Bitmap target, boolean dither) {
        int width = document.width, height = document.height;
        boolean above = config.aboveArtwork;
        int opLine = config.opacity;
        int opHorizon = Math.min(100, opLine + 20);
        int strip = Math.min(height, 128);
        int[] buf = new int[width * strip];
        for (int top = 0; top < height; top += strip) {
            int h = Math.min(strip, height - top);
            int base = top * width;
            int count = width * h;
            boolean any = false;
            for (int i = 0; i < count; i++) {
                if (guideMask[base + i] != 0) { any = true; break; }
            }
            if (!any) continue;
            target.getPixels(buf, 0, width, 0, top, width, h);
            for (int row = 0; row < h; row++) {
                int py = top + row;
                int maskRow = py * width;
                int outRow = row * width;
                for (int px = 0; px < width; px++) {
                    int m = guideMask[maskRow + px];
                    if (m == 0) continue;
                    int op = m == MARK_HORIZON ? opHorizon : opLine;
                    int tone = compositeGuidedPixel(document, px, py, above, op);
                    buf[outRow + px] = dither
                            ? DotPattern.pixel(tone, px, py)
                            : (0xff000000 | (tone << 16) | (tone << 8) | tone);
                }
            }
            target.setPixels(buf, 0, width, 0, top, width, h);
        }
    }

    /** Applies the visible guide grid onto an opaque grayscale export pixel array. */
    static void applyToExportPixels(ToneDocument document, int[] pixels, boolean calibrated) {
        DrawingGuide.Config g = document.guide();
        if (g == null || !g.visible) return;
        byte[] guideMask = rasterizeMask(g, document.width, document.height);
        boolean above = g.aboveArtwork;
        int opLine = g.opacity;
        int opHorizon = Math.min(100, opLine + 20);
        int width = document.width, height = document.height;
        for (int py = 0; py < height; py++) {
            int row = py * width;
            for (int px = 0; px < width; px++) {
                int m = guideMask[row + px];
                if (m == 0) continue;
                int op = m == MARK_HORIZON ? opHorizon : opLine;
                int tone = compositeGuidedPixel(document, px, py, above, op);
                if (calibrated) tone = DotPattern.exportGray(tone);
                pixels[row + px] = 0xff000000 | (tone << 16) | (tone << 8) | tone;
            }
        }
    }

    private static int compositeGuidedPixel(ToneDocument document, int x, int y, boolean above, int op) {
        if (!above) {
            int paperTone = 255 - (255 * op + 50) / 100;
            return document.compositeTone(x, y, paperTone);
        }
        int tone = document.compositeTone(x, y);
        if (tone >= 80) {
            return (tone * (100 - op) + 50) / 100;
        }
        // Keep above-artwork guides legible over dark ink on monochrome e-ink.
        return tone + ((255 - tone) * op + 50) / 100;
    }

    /** Draws all guide lines/dots/arcs in page space onto {@code canvas}. */
    private static void drawGeometry(Canvas canvas, DrawingGuide.Config c, int width, int height) {
        Paint linePaint = new Paint();
        linePaint.setAntiAlias(false);
        linePaint.setStyle(Paint.Style.STROKE);
        linePaint.setStrokeWidth(c.lineThickness);
        linePaint.setColor(COLOR_LINE);

        Paint dotPaint = new Paint();
        dotPaint.setAntiAlias(false);
        dotPaint.setStyle(Paint.Style.FILL);
        dotPaint.setColor(COLOR_LINE);

        Paint horizonPaint = new Paint();
        horizonPaint.setAntiAlias(false);
        horizonPaint.setStyle(Paint.Style.STROKE);
        horizonPaint.setStrokeWidth(c.lineThickness + 1f);
        horizonPaint.setColor(COLOR_HORIZON);

        float diag = (float) Math.hypot(width, height) + 64f;

        switch (c.type) {
            case ORTHOGONAL:
                drawOrthogonal(canvas, c, width, height, diag, linePaint, dotPaint);
                break;
            case ISOMETRIC:
                drawIsometric(canvas, c, width, height, diag, linePaint);
                break;
            case CURVILINEAR:
                drawCurvilinear(canvas, c, width, height, diag, linePaint, horizonPaint);
                break;
            case PERSPECTIVE_1PT:
                drawPerspective1Pt(canvas, c, width, height, diag, linePaint, horizonPaint);
                break;
            case PERSPECTIVE_2PT:
                drawPerspective2Pt(canvas, c, width, height, diag, linePaint, horizonPaint);
                break;
            case PERSPECTIVE_3PT:
                drawPerspective3Pt(canvas, c, width, height, diag, linePaint, horizonPaint);
                break;
        }
    }

    private static void drawOrthogonal(Canvas canvas, DrawingGuide.Config c, int width, int height,
                                       float diag, Paint linePaint, Paint dotPaint) {
        int s = c.spacing;
        canvas.save();
        canvas.translate(c.originX, c.originY);
        canvas.rotate(c.angleDeg);

        // Compute rotated page corners to bound the grid indices tightly.
        float[] bounds = localPageBounds(c.originX, c.originY, c.angleDeg, width, height);
        int minCol = (int) Math.floor(bounds[0] / s) - 1;
        int maxCol = (int) Math.ceil(bounds[2] / s) + 1;
        int minRow = (int) Math.floor(bounds[1] / s) - 1;
        int maxRow = (int) Math.ceil(bounds[3] / s) + 1;

        if (c.dots) {
            float radius = (s >= 48 ? 2.5f : 1.5f) + c.lineThickness * 0.5f;
            for (int r = minRow; r <= maxRow; r++) {
                float y = r * s;
                for (int col = minCol; col <= maxCol; col++) {
                    canvas.drawCircle(col * s, y, radius, dotPaint);
                }
            }
        } else {
            float top = minRow * s - s, bottom = maxRow * s + s;
            float left = minCol * s - s, right = maxCol * s + s;
            for (int col = minCol; col <= maxCol; col++) {
                float x = col * s;
                canvas.drawLine(x, top, x, bottom, linePaint);
            }
            for (int r = minRow; r <= maxRow; r++) {
                float y = r * s;
                canvas.drawLine(left, y, right, y, linePaint);
            }
        }
        canvas.restore();
    }

    private static void drawIsometric(Canvas canvas, DrawingGuide.Config c, int width, int height,
                                      float diag, Paint linePaint) {
        float s = c.spacing;
        double rad = Math.toRadians(c.isoAngleDeg);
        float cos = (float) Math.cos(rad), sin = (float) Math.sin(rad);

        // Family 1: direction (+cos, +sin), normal (-sin, +cos)
        drawParallelFamily(canvas, c.originX, c.originY, cos, sin, -sin, cos, s, width, height, diag, linePaint);
        // Family 2: direction (-cos, +sin), normal (+sin, +cos)
        drawParallelFamily(canvas, c.originX, c.originY, -cos, sin, sin, cos, s, width, height, diag, linePaint);
        // Family 3: vertical lines passing through every diamond intersection
        if (c.isoVerticals) {
            float vertSpacing = s / (2f * sin);
            drawParallelFamily(canvas, c.originX, c.originY, 0f, 1f, 1f, 0f, vertSpacing, width, height, diag, linePaint);
        }
    }

    private static void drawParallelFamily(Canvas canvas, float ox, float oy,
                                           float dx, float dy, float nx, float ny,
                                           float spacing, int width, int height, float diag, Paint paint) {
        float minP = Float.POSITIVE_INFINITY, maxP = Float.NEGATIVE_INFINITY;
        float[] cx = {0, width, 0, width};
        float[] cy = {0, 0, height, height};
        for (int i = 0; i < 4; i++) {
            float proj = (cx[i] - ox) * nx + (cy[i] - oy) * ny;
            if (proj < minP) minP = proj;
            if (proj > maxP) maxP = proj;
        }
        int start = (int) Math.floor(minP / spacing) - 1;
        int end = (int) Math.ceil(maxP / spacing) + 1;
        for (int k = start; k <= end; k++) {
            float offset = k * spacing;
            float px = ox + nx * offset;
            float py = oy + ny * offset;
            canvas.drawLine(px - dx * diag, py - dy * diag, px + dx * diag, py + dy * diag, paint);
        }
    }

    private static void drawCurvilinear(Canvas canvas, DrawingGuide.Config c, int width, int height,
                                        float diag, Paint linePaint, Paint horizonPaint) {
        float R = c.radius;
        int bands = c.curvilinearBands;
        float step = R / bands;
        float[] bounds = localPageBounds(c.originX, c.originY, c.angleDeg, width, height);
        float maxExtent = Math.max(Math.max(Math.abs(bounds[0]), Math.abs(bounds[2])),
                Math.max(Math.abs(bounds[1]), Math.abs(bounds[3]))) + R;

        canvas.save();
        canvas.translate(c.originX, c.originY);
        canvas.rotate(c.angleDeg);

        switch (c.curvilinearVariant) {
            case FISHEYE_5PT: {
                canvas.save();
                Path globe = new Path();
                globe.addCircle(0f, 0f, R, Path.Direction.CW);
                canvas.clipPath(globe);
                // Curved horizontal & vertical arcs through the 4 cardinal perimeter VPs
                for (int i = 1; i < bands; i++) {
                    float offset = i * step;
                    float[] hPos = DrawingGuide.horizontalCurvilinearCircle(R, 0f, offset);
                    if (hPos != null) canvas.drawCircle(hPos[0], hPos[1], hPos[2], linePaint);
                    float[] hNeg = DrawingGuide.horizontalCurvilinearCircle(R, 0f, -offset);
                    if (hNeg != null) canvas.drawCircle(hNeg[0], hNeg[1], hNeg[2], linePaint);
                    float[] vPos = DrawingGuide.verticalCurvilinearCircle(R, offset, 0f);
                    if (vPos != null) canvas.drawCircle(vPos[0], vPos[1], vPos[2], linePaint);
                    float[] vNeg = DrawingGuide.verticalCurvilinearCircle(R, -offset, 0f);
                    if (vNeg != null) canvas.drawCircle(vNeg[0], vNeg[1], vNeg[2], linePaint);
                }
                // Diagonal depth rays through the center 5th vanishing point
                int spokes = 8;
                for (int i = 0; i < spokes; i++) {
                    if (i % 2 == 0) continue; // cardinal axes drawn with horizonPaint
                    double a = i * Math.PI / spokes;
                    float dx = (float) Math.cos(a) * R, dy = (float) Math.sin(a) * R;
                    canvas.drawLine(-dx, -dy, dx, dy, linePaint);
                }
                // Equator and central meridian
                if (c.showHorizon) {
                    canvas.drawLine(-R, 0f, R, 0f, horizonPaint);
                    canvas.drawLine(0f, -R, 0f, R, horizonPaint);
                } else {
                    canvas.drawLine(-R, 0f, R, 0f, linePaint);
                    canvas.drawLine(0f, -R, 0f, R, linePaint);
                }
                canvas.restore();
                // Crisp outer circle boundary
                canvas.drawCircle(0f, 0f, R, c.showHorizon ? horizonPaint : linePaint);
                drawVpCross(canvas, 0f, 0f, horizonPaint);
                break;
            }
            case CYLINDER_4PT_V: {
                // Straight parallel horizontals across the page
                int minRow = (int) Math.floor(bounds[1] / step) - 1;
                int maxRow = (int) Math.ceil(bounds[3] / step) + 1;
                for (int r = minRow; r <= maxRow; r++) {
                    if (r == 0) continue;
                    float y = r * step;
                    canvas.drawLine(bounds[0] - step, y, bounds[2] + step, y, linePaint);
                }
                // Curved vertical arcs between Top (0, -R) and Bottom (0, +R)
                int maxArcs = Math.min(32, (int) Math.ceil(maxExtent / step) + 1);
                canvas.save();
                canvas.clipRect(0f, -R, maxExtent, R);
                for (int i = 1; i <= maxArcs; i++) {
                    float[] vPos = DrawingGuide.verticalCurvilinearCircle(R, i * step, 0f);
                    if (vPos != null && vPos[2] <= 20000f) canvas.drawCircle(vPos[0], vPos[1], vPos[2], linePaint);
                    else canvas.drawLine(i * step, -R, i * step, R, linePaint);
                }
                canvas.restore();
                canvas.save();
                canvas.clipRect(-maxExtent, -R, 0f, R);
                for (int i = 1; i <= maxArcs; i++) {
                    float[] vNeg = DrawingGuide.verticalCurvilinearCircle(R, -i * step, 0f);
                    if (vNeg != null && vNeg[2] <= 20000f) canvas.drawCircle(vNeg[0], vNeg[1], vNeg[2], linePaint);
                    else canvas.drawLine(-i * step, -R, -i * step, R, linePaint);
                }
                canvas.restore();
                canvas.drawLine(0f, -R, 0f, R, linePaint);
                canvas.drawLine(bounds[0] - step, 0f, bounds[2] + step, 0f, c.showHorizon ? horizonPaint : linePaint);
                drawVpCross(canvas, 0f, -R, horizonPaint);
                drawVpCross(canvas, 0f, R, horizonPaint);
                break;
            }
            case CYLINDER_4PT_H: {
                // Straight parallel verticals across the page
                int minCol = (int) Math.floor(bounds[0] / step) - 1;
                int maxCol = (int) Math.ceil(bounds[2] / step) + 1;
                for (int col = minCol; col <= maxCol; col++) {
                    if (col == 0) continue;
                    float x = col * step;
                    canvas.drawLine(x, bounds[1] - step, x, bounds[3] + step, linePaint);
                }
                // Curved horizontal arcs between Left (-R, 0) and Right (+R, 0)
                int maxArcs = Math.min(32, (int) Math.ceil(maxExtent / step) + 1);
                canvas.save();
                canvas.clipRect(-R, 0f, R, maxExtent);
                for (int i = 1; i <= maxArcs; i++) {
                    float[] hPos = DrawingGuide.horizontalCurvilinearCircle(R, 0f, i * step);
                    if (hPos != null && hPos[2] <= 20000f) canvas.drawCircle(hPos[0], hPos[1], hPos[2], linePaint);
                    else canvas.drawLine(-R, i * step, R, i * step, linePaint);
                }
                canvas.restore();
                canvas.save();
                canvas.clipRect(-R, -maxExtent, R, 0f);
                for (int i = 1; i <= maxArcs; i++) {
                    float[] hNeg = DrawingGuide.horizontalCurvilinearCircle(R, 0f, -i * step);
                    if (hNeg != null && hNeg[2] <= 20000f) canvas.drawCircle(hNeg[0], hNeg[1], hNeg[2], linePaint);
                    else canvas.drawLine(-R, -i * step, R, -i * step, linePaint);
                }
                canvas.restore();
                canvas.drawLine(0f, bounds[1] - step, 0f, bounds[3] + step, linePaint);
                canvas.drawLine(-R, 0f, R, 0f, c.showHorizon ? horizonPaint : linePaint);
                drawVpCross(canvas, -R, 0f, horizonPaint);
                drawVpCross(canvas, R, 0f, horizonPaint);
                break;
            }
        }
        canvas.restore();
    }

    private static void drawPerspective1Pt(Canvas canvas, DrawingGuide.Config c, int width, int height,
                                           float diag, Paint linePaint, Paint horizonPaint) {
        float[] h = c.horizonAxis();
        float horizonAngle = (float) Math.atan2(h[1], h[0]);
        drawRaysFromVp(canvas, c.vp1X, c.vp1Y, c.perspectiveRays, horizonAngle, width, height, linePaint);
        if (c.showHorizon) {
            float reach = diag + (float) Math.hypot(c.vp1X, c.vp1Y);
            canvas.drawLine(c.vp1X - h[0] * reach, c.vp1Y - h[1] * reach,
                    c.vp1X + h[0] * reach, c.vp1Y + h[1] * reach, horizonPaint);
        }
        drawVpCross(canvas, c.vp1X, c.vp1Y, horizonPaint);
    }

    private static void drawPerspective2Pt(Canvas canvas, DrawingGuide.Config c, int width, int height,
                                           float diag, Paint linePaint, Paint horizonPaint) {
        float[] h = c.horizonAxis();
        float horizonAngle = (float) Math.atan2(h[1], h[0]);
        drawRaysFromVp(canvas, c.vp1X, c.vp1Y, c.perspectiveRays, horizonAngle, width, height, linePaint);
        drawRaysFromVp(canvas, c.vp2X, c.vp2Y, c.perspectiveRays, horizonAngle, width, height, linePaint);
        if (c.showHorizon) {
            float mx = (c.vp1X + c.vp2X) * 0.5f, my = (c.vp1Y + c.vp2Y) * 0.5f;
            float reach = diag + (float) Math.hypot(c.vp2X - c.vp1X, c.vp2Y - c.vp1Y) + (float) Math.hypot(mx, my);
            canvas.drawLine(mx - h[0] * reach, my - h[1] * reach,
                    mx + h[0] * reach, my + h[1] * reach, horizonPaint);
        }
        drawVpCross(canvas, c.vp1X, c.vp1Y, horizonPaint);
        drawVpCross(canvas, c.vp2X, c.vp2Y, horizonPaint);
    }

    private static void drawPerspective3Pt(Canvas canvas, DrawingGuide.Config c, int width, int height,
                                           float diag, Paint linePaint, Paint horizonPaint) {
        float[] h = c.horizonAxis();
        float horizonAngle = (float) Math.atan2(h[1], h[0]);
        drawRaysFromVp(canvas, c.vp1X, c.vp1Y, c.perspectiveRays, horizonAngle, width, height, linePaint);
        drawRaysFromVp(canvas, c.vp2X, c.vp2Y, c.perspectiveRays, horizonAngle, width, height, linePaint);
        drawRaysFromVp(canvas, c.vp3X, c.vp3Y, c.perspectiveRays, horizonAngle + (float) (Math.PI * 0.5), width, height, linePaint);
        if (c.showHorizon) {
            float mx = (c.vp1X + c.vp2X) * 0.5f, my = (c.vp1Y + c.vp2Y) * 0.5f;
            float reach = diag + (float) Math.hypot(c.vp2X - c.vp1X, c.vp2Y - c.vp1Y) + (float) Math.hypot(mx, my);
            canvas.drawLine(mx - h[0] * reach, my - h[1] * reach,
                    mx + h[0] * reach, my + h[1] * reach, horizonPaint);
        }
        drawVpCross(canvas, c.vp1X, c.vp1Y, horizonPaint);
        drawVpCross(canvas, c.vp2X, c.vp2Y, horizonPaint);
        drawVpCross(canvas, c.vp3X, c.vp3Y, horizonPaint);
    }

    /**
     * Draws {@code rayCount} perspective rays from {@code (vpX, vpY)}. When the VP lies outside
     * the page, distributes rays evenly across the exact angular wedge covering the page so
     * off-canvas vanishing points still produce dense, even guide lines across the canvas.
     */
    private static void drawRaysFromVp(Canvas canvas, float vpX, float vpY, int rayCount,
                                       float baseAngle, int width, int height, Paint paint) {
        boolean inside = vpX >= 0 && vpX <= width && vpY >= 0 && vpY <= height;
        float maxDist = 0f;
        float[] cx = {0, width, 0, width};
        float[] cy = {0, 0, height, height};
        for (int i = 0; i < 4; i++) {
            float d = (float) Math.hypot(cx[i] - vpX, cy[i] - vpY);
            if (d > maxDist) maxDist = d;
        }
        float reach = maxDist + 64f;

        if (inside) {
            double step = (2.0 * Math.PI) / rayCount;
            for (int i = 0; i < rayCount; i++) {
                double a = baseAngle + i * step;
                canvas.drawLine(vpX, vpY, vpX + (float) Math.cos(a) * reach, vpY + (float) Math.sin(a) * reach, paint);
            }
            return;
        }

        // Compute angular wedge toward page center so angle wrap-around never splits the cone.
        double centerAngle = Math.atan2(height * 0.5 - vpY, width * 0.5 - vpX);
        double minRel = Double.POSITIVE_INFINITY, maxRel = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < 4; i++) {
            double a = Math.atan2(cy[i] - vpY, cx[i] - vpX);
            double rel = a - centerAngle;
            while (rel > Math.PI) rel -= 2.0 * Math.PI;
            while (rel < -Math.PI) rel += 2.0 * Math.PI;
            if (rel < minRel) minRel = rel;
            if (rel > maxRel) maxRel = rel;
        }
        int count = Math.max(4, rayCount);
        double span = maxRel - minRel;
        for (int i = 0; i <= count; i++) {
            double a = centerAngle + minRel + (span * i) / count;
            canvas.drawLine(vpX, vpY, vpX + (float) Math.cos(a) * reach, vpY + (float) Math.sin(a) * reach, paint);
        }
    }

    private static void drawVpCross(Canvas canvas, float x, float y, Paint paint) {
        canvas.drawCircle(x, y, 8f, paint);
    }

    /** Returns {@code [minU, minV, maxU, maxV]} of the 4 page corners in local rotated space. */
    private static float[] localPageBounds(float ox, float oy, float angleDeg, int width, int height) {
        double rad = Math.toRadians(angleDeg);
        float cos = (float) Math.cos(rad), sin = (float) Math.sin(rad);
        float[] cx = {0, width, 0, width};
        float[] cy = {0, 0, height, height};
        float minU = Float.POSITIVE_INFINITY, minV = Float.POSITIVE_INFINITY;
        float maxU = Float.NEGATIVE_INFINITY, maxV = Float.NEGATIVE_INFINITY;
        for (int i = 0; i < 4; i++) {
            float dx = cx[i] - ox, dy = cy[i] - oy;
            float u = dx * cos + dy * sin;
            float v = -dx * sin + dy * cos;
            if (u < minU) minU = u;
            if (u > maxU) maxU = u;
            if (v < minV) minV = v;
            if (v > maxV) maxV = v;
        }
        return new float[]{minU, minV, maxU, maxV};
    }
}
