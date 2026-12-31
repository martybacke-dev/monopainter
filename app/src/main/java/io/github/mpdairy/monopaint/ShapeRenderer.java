package io.github.mpdairy.monopaint;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

/**
 * Vector renderer for all 36 geometric shapes and 7 line styles.
 * Used for live shape preview, committed rasterization, toolbar icon, and picker icons.
 */
final class ShapeRenderer {
    private ShapeRenderer() {}

    /** Renders a {@link FloatingShape} onto {@code canvas} in document coordinates. */
    static void drawFloating(Canvas canvas, FloatingShape shape, int argb) {
        if (shape == null) return;
        ToolSettings s = shape.settings;
        if (shape.customShape != null && shape.customShape.kind == CustomShape.Kind.VECTOR) {
            drawCustomVector(canvas, shape.customShape, s.lineStyle, shape.customFilled, argb, s.outlineWidth,
                    shape.centerX, shape.centerY, shape.halfW, shape.halfH, shape.angle, false);
        } else if (shape.isLine()) {
            drawEndpointShape(canvas, s.shape, s.lineStyle, argb, s.outlineWidth,
                    shape.x0, shape.y0, shape.x1, shape.y1, false);
        } else {
            drawBoxShape(canvas, s.shape, s.lineStyle, s.filled, argb, s.outlineWidth,
                    shape.centerX, shape.centerY, shape.halfW, shape.halfH, shape.angle, false);
        }
    }

    /** Renders a custom vector shape into the rotated box centered at {@code (cx, cy)}. */
    static void drawCustomVector(Canvas canvas, CustomShape custom, ToolSettings.LineStyle style,
                                 boolean filled, int argb, float strokeWidth,
                                 float cx, float cy, float halfW, float halfH, double angle, boolean iconMode) {
        if (custom == null || custom.contours == null || custom.contours.length == 0) return;
        float w = Math.max(1f, halfW * 2f);
        float h = Math.max(1f, halfH * 2f);
        Path path = CustomShapeLibrary.buildNormalizedPath(custom.contours, w, h);
        canvas.save();
        canvas.translate(cx, cy);
        if (angle != 0.0) canvas.rotate((float) Math.toDegrees(angle));
        canvas.translate(-halfW, -halfH);
        if (filled) {
            Paint fp = new Paint(Paint.ANTI_ALIAS_FLAG);
            fp.setStyle(Paint.Style.FILL);
            fp.setColor(argb);
            canvas.drawPath(path, fp);
        } else {
            canvas.drawPath(path, makeStrokePaint(argb, strokeWidth, style, iconMode));
        }
        canvas.restore();
    }

    /** Returns a crisp icon Drawable for a custom shape (vector or dithered stamp thumbnail). */
    static Drawable customShapeIconDrawable(CustomShape custom, int color, boolean filled) {
        return new CustomShapeIconDrawable(custom, color, filled);
    }

    /** Renders a live drag from {@code (startX, startY)} to {@code (endX, endY)}. */
    static void drawDrag(Canvas canvas, ToolSettings settings, int argb,
                         int pageW, int pageH, float startX, float startY, float endX, float endY) {
        FloatingShape temp = FloatingShape.fromDrag(settings, pageW, pageH, startX, startY, endX, endY);
        if (temp != null) drawFloating(canvas, temp, argb);
    }

    /**
     * Renders {@code shape} into a tight ARGB_8888 alpha mask bitmap covering
     * {@code bounds = [left, top, right, bottom]}, or null if bounds are empty.
     */
    static Bitmap rasterMask(FloatingShape shape, int[] bounds) {
        if (shape == null || bounds == null || bounds.length < 4) return null;
        int w = bounds[2] - bounds[0];
        int h = bounds[3] - bounds[1];
        if (w <= 0 || h <= 0) return null;
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bmp);
        canvas.translate(-bounds[0], -bounds[1]);
        drawFloating(canvas, shape, Color.BLACK);
        return bmp;
    }

    /** Returns a crisp vector Drawable for any of the 36 shapes. */
    static Drawable shapeIconDrawable(ToolSettings.Shape shape, int color) {
        return new ShapeIconDrawable(shape, color, false);
    }

    /** Returns a crisp vector Drawable for any of the 36 shapes, optionally filled. */
    static Drawable shapeIconDrawable(ToolSettings.Shape shape, int color, boolean filled) {
        return new ShapeIconDrawable(shape, color, filled);
    }

    /** Returns a crisp vector Drawable for any of the 7 line styles. */
    static Drawable lineStyleIconDrawable(ToolSettings.LineStyle style, int color) {
        return new LineStyleIconDrawable(style, color);
    }

    private static Paint makeStrokePaint(int argb, float strokeWidth, ToolSettings.LineStyle style, boolean iconMode) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.STROKE);
        p.setColor(argb);
        p.setStrokeWidth(Math.max(1f, strokeWidth));
        p.setStrokeCap(style != null && style.isDashed() ? Paint.Cap.BUTT : Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        if (style != null && style.isDashed()) {
            float[] intervals = style.scaledIntervals(iconMode ? 1.5f : strokeWidth, iconMode ? 0.35f : 1f);
            if (intervals != null) p.setPathEffect(new DashPathEffect(intervals, 0f));
        }
        return p;
    }

    private static Paint makeHiddenDashPaint(int argb, float strokeWidth, boolean iconMode) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.STROKE);
        p.setColor(argb);
        p.setStrokeWidth(Math.max(1f, strokeWidth * 0.85f));
        p.setStrokeCap(Paint.Cap.BUTT);
        p.setStrokeJoin(Paint.Join.ROUND);
        float dash = iconMode ? Math.max(2.5f, strokeWidth * 1.6f) : Math.max(8f, strokeWidth * 2.2f);
        float gap = iconMode ? Math.max(2.0f, strokeWidth * 1.3f) : Math.max(6f, strokeWidth * 1.8f);
        p.setPathEffect(new DashPathEffect(new float[]{dash, gap}, 0f));
        return p;
    }

    private static Paint makeFillPaint(int argb) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.FILL);
        p.setColor(argb);
        return p;
    }

    /** Renders endpoint-defined shapes (LINE, WAVE_LINE, DIRECTION_LINE, BIDIRECTIONAL_LINE). */
    static void drawEndpointShape(Canvas canvas, ToolSettings.Shape shape, ToolSettings.LineStyle style,
                                  int argb, float strokeWidth,
                                  float x0, float y0, float x1, float y1, boolean iconMode) {
        float dx = x1 - x0;
        float dy = y1 - y0;
        float len = (float)Math.hypot(dx, dy);
        if (len < 1f) return;

        Paint stroke = makeStrokePaint(argb, strokeWidth, style, iconMode);
        // Arrowheads are always drawn solid so they stay crisp even with dashed shaft styles.
        Paint arrowPaint = makeStrokePaint(argb, strokeWidth, ToolSettings.LineStyle.SOLID, iconMode);

        switch (shape) {
            case LINE:
                canvas.drawLine(x0, y0, x1, y1, stroke);
                break;

            case WAVE_LINE: {
                Path path = new Path();
                float ux = dx / len, uy = dy / len;
                float nx = -uy, ny = ux;
                float cycles = iconMode ? 2.25f : Math.max(2f, len / Math.max(28f, strokeWidth * 6f));
                float amp = iconMode ? Math.max(2.5f, len * 0.11f)
                        : Math.max(6f, Math.min(26f, strokeWidth * 1.8f + len * 0.03f));
                int steps = Math.max(24, (int)(cycles * 24));
                for (int i = 0; i <= steps; i++) {
                    float t = (float)i / steps;
                    float dist = t * len;
                    float offset = (float)Math.sin(t * cycles * Math.PI * 2.0) * amp;
                    float px = x0 + ux * dist + nx * offset;
                    float py = y0 + uy * dist + ny * offset;
                    if (i == 0) path.moveTo(px, py);
                    else path.lineTo(px, py);
                }
                canvas.drawPath(path, stroke);
                break;
            }

            case DIRECTION_LINE: {
                canvas.drawLine(x0, y0, x1, y1, stroke);
                float headLen = iconMode ? Math.max(5f, len * 0.28f)
                        : Math.max(16f, Math.min(len * 0.28f, strokeWidth * 3.5f + 14f));
                drawArrowHead(canvas, arrowPaint, x1, y1, (float)Math.atan2(dy, dx), headLen);
                break;
            }

            case BIDIRECTIONAL_LINE: {
                canvas.drawLine(x0, y0, x1, y1, stroke);
                float headLen = iconMode ? Math.max(4.5f, len * 0.24f)
                        : Math.max(16f, Math.min(len * 0.24f, strokeWidth * 3.5f + 14f));
                float angle = (float)Math.atan2(dy, dx);
                drawArrowHead(canvas, arrowPaint, x1, y1, angle, headLen);
                drawArrowHead(canvas, arrowPaint, x0, y0, angle + (float)Math.PI, headLen);
                break;
            }

            default:
                canvas.drawLine(x0, y0, x1, y1, stroke);
                break;
        }
    }

    private static void drawArrowHead(Canvas canvas, Paint paint, float tipX, float tipY,
                                      float dirRad, float headLen) {
        double spread = Math.toRadians(30.0);
        float ax = tipX - (float)(Math.cos(dirRad - spread) * headLen);
        float ay = tipY - (float)(Math.sin(dirRad - spread) * headLen);
        float bx = tipX - (float)(Math.cos(dirRad + spread) * headLen);
        float by = tipY - (float)(Math.sin(dirRad + spread) * headLen);
        Path head = new Path();
        head.moveTo(ax, ay);
        head.lineTo(tipX, tipY);
        head.lineTo(bx, by);
        canvas.drawPath(head, paint);
    }

    /** Renders box-defined shapes in local coordinates centered at {@code (cx, cy)} and rotated by {@code angleRad}. */
    static void drawBoxShape(Canvas canvas, ToolSettings.Shape shape, ToolSettings.LineStyle style,
                             boolean filled, int argb, float strokeWidth,
                             float cx, float cy, float hw, float hh, double angleRad, boolean iconMode) {
        if (hw < 0.5f || hh < 0.5f) return;
        Paint stroke = makeStrokePaint(argb, strokeWidth, style, iconMode);
        Paint hidden = makeHiddenDashPaint(argb, strokeWidth, iconMode);
        Paint solidAccent = makeStrokePaint(argb, strokeWidth, ToolSettings.LineStyle.SOLID, iconMode);
        Paint fill = (filled && shape.fillable && !iconMode) ? makeFillPaint(argb) : null;

        canvas.save();
        canvas.translate(cx, cy);
        if (angleRad != 0.0) canvas.rotate((float)Math.toDegrees(angleRad));

        switch (shape) {
            case CURVE:
            case CURVY_ARROW:
            case BIDIRECTIONAL_CURVY_ARROW: {
                float sx = -hw, sy = hh * 0.65f;
                float ex = hw, ey = hh * 0.65f;
                float qx = 0f, qy = -hh * 1.35f;
                Path path = new Path();
                path.moveTo(sx, sy);
                path.quadTo(qx, qy, ex, ey);
                canvas.drawPath(path, stroke);
                float headLen = iconMode ? Math.max(4.5f, Math.min(hw, hh) * 0.48f)
                        : Math.max(16f, Math.min((float)Math.hypot(hw, hh) * 0.25f, strokeWidth * 3.5f + 14f));
                if (shape == ToolSettings.Shape.CURVY_ARROW || shape == ToolSettings.Shape.BIDIRECTIONAL_CURVY_ARROW) {
                    float endAngle = (float)Math.atan2(ey - qy, ex - qx);
                    drawArrowHead(canvas, solidAccent, ex, ey, endAngle, headLen);
                }
                if (shape == ToolSettings.Shape.BIDIRECTIONAL_CURVY_ARROW) {
                    float startAngle = (float)Math.atan2(sy - qy, sx - qx);
                    drawArrowHead(canvas, solidAccent, sx, sy, startAngle, headLen);
                }
                break;
            }

            case AXIS: {
                float headLen = iconMode ? Math.max(4f, Math.min(hw, hh) * 0.34f)
                        : Math.max(14f, Math.min(Math.min(hw, hh) * 0.22f, strokeWidth * 3f + 12f));
                canvas.drawLine(-hw, 0f, hw, 0f, stroke);
                canvas.drawLine(0f, hh, 0f, -hh, stroke);
                drawArrowHead(canvas, solidAccent, hw, 0f, 0f, headLen);
                drawArrowHead(canvas, solidAccent, 0f, -hh, (float)(-Math.PI / 2.0), headLen);
                break;
            }

            case THREE_DIMENSIONAL_COORDINATE: {
                float ox = -hw * 0.12f, oy = hh * 0.15f;
                float headLen = iconMode ? Math.max(3.8f, Math.min(hw, hh) * 0.32f)
                        : Math.max(14f, Math.min(Math.min(hw, hh) * 0.22f, strokeWidth * 3f + 12f));
                // Z axis (up)
                canvas.drawLine(ox, oy, ox, -hh, stroke);
                drawArrowHead(canvas, solidAccent, ox, -hh, (float)(-Math.PI / 2.0), headLen);
                // Y axis (right)
                canvas.drawLine(ox, oy, hw, oy, stroke);
                drawArrowHead(canvas, solidAccent, hw, oy, 0f, headLen);
                // X axis (down-left)
                float xx = -hw, xy = hh;
                canvas.drawLine(ox, oy, xx, xy, stroke);
                drawArrowHead(canvas, solidAccent, xx, xy, (float)Math.atan2(xy - oy, xx - ox), headLen);
                break;
            }

            case BRACKET: {
                float tipX = -hw * 0.55f;
                float stemX = hw * 0.05f;
                float endX = hw * 0.65f;
                float midBend = hh * 0.18f;
                float endCurl = hh * 0.18f;
                Path path = new Path();
                path.moveTo(endX, -hh);
                path.quadTo(stemX, -hh, stemX, -hh + endCurl);
                path.lineTo(stemX, -midBend);
                path.quadTo(stemX, 0f, tipX, 0f);
                path.quadTo(stemX, 0f, stemX, midBend);
                path.lineTo(stemX, hh - endCurl);
                path.quadTo(stemX, hh, endX, hh);
                canvas.drawPath(path, stroke);
                break;
            }

            case IRREGULAR_TRIANGLE:
                drawPolygon(canvas, fill, stroke, new float[]{
                        -hw * 0.38f, -hh,
                        -hw, hh,
                        hw, hh
                });
                break;

            case ISOSCELES_TRIANGLE:
                drawPolygon(canvas, fill, stroke, new float[]{
                        0f, -hh,
                        -hw, hh,
                        hw, hh
                });
                break;

            case REGULAR_TRIANGLE: {
                float r = Math.min(hw, hh);
                float triH = r * 1.7320508f;
                float topY = -triH * 0.5f;
                float botY = triH * 0.5f;
                drawPolygon(canvas, fill, stroke, new float[]{
                        0f, topY,
                        -r, botY,
                        r, botY
                });
                break;
            }

            case RIGHT_TRIANGLE:
                drawPolygon(canvas, fill, stroke, new float[]{
                        -hw, -hh,
                        -hw, hh,
                        hw, hh
                });
                break;

            case SQUARE:
            case RECTANGLE: {
                RectF rect = new RectF(-hw, -hh, hw, hh);
                if (fill != null) canvas.drawRect(rect, fill);
                canvas.drawRect(rect, stroke);
                break;
            }

            case IRREGULAR_TRAPEZOID:
                drawPolygon(canvas, fill, stroke, new float[]{
                        -hw * 0.45f, -hh,
                        hw * 0.30f, -hh,
                        hw, hh,
                        -hw, hh
                });
                break;

            case ISOSCELES_TRAPEZOID:
                drawPolygon(canvas, fill, stroke, new float[]{
                        -hw * 0.55f, -hh,
                        hw * 0.55f, -hh,
                        hw, hh,
                        -hw, hh
                });
                break;

            case RIGHT_TRAPEZOID:
                drawPolygon(canvas, fill, stroke, new float[]{
                        -hw, -hh,
                        hw * 0.35f, -hh,
                        hw, hh,
                        -hw, hh
                });
                break;

            case PARALLELOGRAM:
                drawPolygon(canvas, fill, stroke, new float[]{
                        -hw * 0.55f, -hh,
                        hw, -hh,
                        hw * 0.55f, hh,
                        -hw, hh
                });
                break;

            case RHOMBUS:
                drawPolygon(canvas, fill, stroke, new float[]{
                        0f, -hh,
                        hw, 0f,
                        0f, hh,
                        -hw, 0f
                });
                break;

            case PENTAGON:
                drawRegularPolygon(canvas, fill, stroke, 5, hw, hh, -Math.PI / 2.0);
                break;

            case HEXAGON:
                drawRegularPolygon(canvas, fill, stroke, 6, hw, hh, -Math.PI / 2.0);
                break;

            case OCTAGON:
                drawRegularPolygon(canvas, fill, stroke, 8, hw, hh, Math.PI / 8.0);
                break;

            case CIRCLE:
            case OVAL: {
                RectF rect = new RectF(-hw, -hh, hw, hh);
                if (fill != null) canvas.drawOval(rect, fill);
                canvas.drawOval(rect, stroke);
                break;
            }

            case STAR: {
                float[] pts = new float[20];
                for (int i = 0; i < 10; i++) {
                    double a = -Math.PI / 2.0 + i * Math.PI / 5.0;
                    float frac = (i % 2 == 0) ? 1.0f : 0.40f;
                    pts[i * 2] = (float)(Math.cos(a) * hw * frac);
                    pts[i * 2 + 1] = (float)(Math.sin(a) * hh * frac);
                }
                drawPolygon(canvas, fill, stroke, pts);
                break;
            }

            case CONE: {
                float ry = hh * 0.28f;
                float baseCy = hh - ry;
                RectF base = new RectF(-hw, baseCy - ry, hw, baseCy + ry);
                if (fill != null) {
                    Path sil = new Path();
                    sil.moveTo(0f, -hh);
                    sil.lineTo(-hw, baseCy);
                    sil.arcTo(base, 180f, -180f, false);
                    sil.close();
                    canvas.drawPath(sil, fill);
                }
                canvas.drawArc(base, 180f, 180f, false, hidden);
                canvas.drawArc(base, 0f, 180f, false, stroke);
                canvas.drawLine(0f, -hh, -hw, baseCy, stroke);
                canvas.drawLine(0f, -hh, hw, baseCy, stroke);
                break;
            }

            case TRIANGULAR_PYRAMID: {
                float ax = 0f, ay = -hh;
                float lx = -hw, ly = hh * 0.60f;
                float bx = 0.12f * hw, by = hh;
                float rx = hw, ry = hh * 0.45f;
                if (fill != null) {
                    drawPolygon(canvas, fill, null, new float[]{ax, ay, lx, ly, bx, by, rx, ry});
                }
                canvas.drawLine(lx, ly, rx, ry, hidden);
                Path vis = new Path();
                vis.moveTo(ax, ay); vis.lineTo(lx, ly); vis.lineTo(bx, by); vis.lineTo(rx, ry); vis.close();
                vis.moveTo(ax, ay); vis.lineTo(bx, by);
                canvas.drawPath(vis, stroke);
                break;
            }

            case TRIANGULAR_PRISM: {
                float tx1 = -hw * 0.15f, ty1 = -hh;
                float tx2 = -hw, ty2 = -hh * 0.45f;
                float tx3 = hw, ty3 = -hh * 0.45f;
                float bx1 = tx1, by1 = hh * 0.45f;
                float bx2 = tx2, by2 = hh;
                float bx3 = tx3, by3 = hh;
                if (fill != null) {
                    drawPolygon(canvas, fill, null, new float[]{
                            tx1, ty1, tx3, ty3, bx3, by3, bx2, by2, tx2, ty2
                    });
                }
                canvas.drawLine(tx1, ty1, bx1, by1, hidden);
                canvas.drawLine(bx1, by1, bx2, by2, hidden);
                canvas.drawLine(bx1, by1, bx3, by3, hidden);
                Path vis = new Path();
                vis.moveTo(tx1, ty1); vis.lineTo(tx2, ty2); vis.lineTo(tx3, ty3); vis.close();
                vis.moveTo(tx2, ty2); vis.lineTo(bx2, by2); vis.lineTo(bx3, by3); vis.lineTo(tx3, ty3);
                canvas.drawPath(vis, stroke);
                break;
            }

            case CUBE: {
                float offX = hw * 0.42f;
                float offY = hh * 0.42f;
                float fl = -hw, ft = -hh + offY, fr = hw - offX, fb = hh;
                float bl = -hw + offX, bt = -hh, br = hw, bb = hh - offY;
                if (fill != null) {
                    drawPolygon(canvas, fill, null, new float[]{
                            fl, ft, bl, bt, br, bt, br, bb, fr, fb, fl, fb
                    });
                }
                canvas.drawLine(bl, bt, bl, bb, hidden);
                canvas.drawLine(bl, bb, br, bb, hidden);
                canvas.drawLine(bl, bb, fl, fb, hidden);
                Path vis = new Path();
                vis.addRect(fl, ft, fr, fb, Path.Direction.CW);
                vis.moveTo(fl, ft); vis.lineTo(bl, bt); vis.lineTo(br, bt); vis.lineTo(fr, ft);
                vis.moveTo(br, bt); vis.lineTo(br, bb); vis.lineTo(fr, fb);
                canvas.drawPath(vis, stroke);
                break;
            }

            case SQUARE_PYRAMID: {
                float ax = 0f, ay = -hh;
                float flx = -hw, fly = hh;
                float frx = hw * 0.45f, fry = hh;
                float brx = hw, bry = hh * 0.45f;
                float blx = -hw * 0.45f, bly = hh * 0.45f;
                if (fill != null) {
                    drawPolygon(canvas, fill, null, new float[]{
                            ax, ay, flx, fly, frx, fry, brx, bry
                    });
                }
                canvas.drawLine(ax, ay, blx, bly, hidden);
                canvas.drawLine(blx, bly, flx, fly, hidden);
                canvas.drawLine(blx, bly, brx, bry, hidden);
                Path vis = new Path();
                vis.moveTo(ax, ay); vis.lineTo(flx, fly); vis.lineTo(frx, fry); vis.lineTo(brx, bry); vis.close();
                vis.moveTo(ax, ay); vis.lineTo(frx, fry);
                canvas.drawPath(vis, stroke);
                break;
            }

            case CYLINDER: {
                float ry = hh * 0.25f;
                float topCy = -hh + ry;
                float botCy = hh - ry;
                RectF topOval = new RectF(-hw, topCy - ry, hw, topCy + ry);
                RectF botOval = new RectF(-hw, botCy - ry, hw, botCy + ry);
                if (fill != null) {
                    Path sil = new Path();
                    sil.addOval(topOval, Path.Direction.CW);
                    sil.addRect(-hw, topCy, hw, botCy, Path.Direction.CW);
                    sil.addOval(botOval, Path.Direction.CW);
                    canvas.drawPath(sil, fill);
                }
                canvas.drawArc(botOval, 180f, 180f, false, hidden);
                canvas.drawOval(topOval, stroke);
                canvas.drawArc(botOval, 0f, 180f, false, stroke);
                canvas.drawLine(-hw, topCy, -hw, botCy, stroke);
                canvas.drawLine(hw, topCy, hw, botCy, stroke);
                break;
            }

            case SPHERE:
            case REGULAR_SPHERE: {
                RectF outer = new RectF(-hw, -hh, hw, hh);
                float eqRy = hh * 0.30f;
                RectF eq = new RectF(-hw, -eqRy, hw, eqRy);
                if (fill != null) canvas.drawOval(outer, fill);
                canvas.drawArc(eq, 180f, 180f, false, hidden);
                canvas.drawOval(outer, stroke);
                canvas.drawArc(eq, 0f, 180f, false, stroke);
                break;
            }

            case HEMISPHEROID: {
                float eqRy = hh * 0.34f;
                float baseCy = hh - eqRy;
                float domeH = baseCy - (-hh);
                RectF domeRect = new RectF(-hw, -hh, hw, baseCy + domeH);
                RectF baseRect = new RectF(-hw, baseCy - eqRy, hw, baseCy + eqRy);
                if (fill != null) {
                    Path sil = new Path();
                    sil.arcTo(domeRect, 180f, 180f, true);
                    sil.arcTo(baseRect, 0f, 180f, false);
                    sil.close();
                    canvas.drawPath(sil, fill);
                }
                canvas.drawArc(baseRect, 180f, 180f, false, hidden);
                canvas.drawArc(domeRect, 180f, 180f, false, stroke);
                canvas.drawArc(baseRect, 0f, 180f, false, stroke);
                break;
            }

            default: {
                RectF rect = new RectF(-hw, -hh, hw, hh);
                if (fill != null) canvas.drawRect(rect, fill);
                canvas.drawRect(rect, stroke);
                break;
            }
        }
        canvas.restore();
    }

    private static void drawPolygon(Canvas canvas, Paint fill, Paint stroke, float[] pts) {
        if (pts.length < 4) return;
        Path path = new Path();
        path.moveTo(pts[0], pts[1]);
        for (int i = 2; i < pts.length; i += 2) {
            path.lineTo(pts[i], pts[i + 1]);
        }
        path.close();
        if (fill != null) canvas.drawPath(path, fill);
        if (stroke != null) canvas.drawPath(path, stroke);
    }

    private static void drawRegularPolygon(Canvas canvas, Paint fill, Paint stroke,
                                           int sides, float hw, float hh, double startAngle) {
        float[] pts = new float[sides * 2];
        for (int i = 0; i < sides; i++) {
            double a = startAngle + (2.0 * Math.PI * i) / sides;
            pts[i * 2] = (float)(Math.cos(a) * hw);
            pts[i * 2 + 1] = (float)(Math.sin(a) * hh);
        }
        drawPolygon(canvas, fill, stroke, pts);
    }

    /** Vector icon drawable for any of the 36 shapes. */
    private static final class ShapeIconDrawable extends Drawable {
        private final ToolSettings.Shape shape;
        private final int color;
        private final boolean filled;

        ShapeIconDrawable(ToolSettings.Shape shape, int color, boolean filled) {
            this.shape = shape;
            this.color = color;
            this.filled = filled;
        }

        @Override
        public void draw(Canvas canvas) {
            Rect b = getBounds();
            if (b.isEmpty()) return;
            float size = Math.min(b.width(), b.height());
            float pad = size * 0.16f;
            float cx = b.exactCenterX();
            float cy = b.exactCenterY();
            float half = Math.max(2f, (size * 0.5f) - pad);
            float strokeW = Math.max(1.8f, size * 0.075f);

            if (shape.endpointLine) {
                drawEndpointShape(canvas, shape, ToolSettings.LineStyle.SOLID, color, strokeW,
                        cx - half * 0.9f, cy + half * 0.85f,
                        cx + half * 0.9f, cy - half * 0.85f, true);
            } else {
                float hw = half;
                float hh = half;
                if (shape == ToolSettings.Shape.RECTANGLE || shape == ToolSettings.Shape.OVAL
                        || shape == ToolSettings.Shape.SPHERE
                        || shape == ToolSettings.Shape.PARALLELOGRAM) {
                    hh = half * 0.72f;
                } else if (shape == ToolSettings.Shape.CURVE
                        || shape == ToolSettings.Shape.CURVY_ARROW
                        || shape == ToolSettings.Shape.BIDIRECTIONAL_CURVY_ARROW) {
                    hh = half * 0.65f;
                } else if (shape == ToolSettings.Shape.BRACKET) {
                    hw = half * 0.55f;
                } else if (shape == ToolSettings.Shape.CYLINDER || shape == ToolSettings.Shape.CONE) {
                    hw = half * 0.82f;
                }
                drawBoxShape(canvas, shape, ToolSettings.LineStyle.SOLID, filled && shape.fillable, color, strokeW,
                        cx, cy, hw, hh, 0.0, true);
            }
        }

        @Override public void setAlpha(int alpha) {}
        @Override public void setColorFilter(ColorFilter colorFilter) {}
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /** Vector icon drawable for any of the 7 line styles. */
    private static final class LineStyleIconDrawable extends Drawable {
        private final ToolSettings.LineStyle style;
        private final int color;

        LineStyleIconDrawable(ToolSettings.LineStyle style, int color) {
            this.style = style;
            this.color = color;
        }

        @Override
        public void draw(Canvas canvas) {
            Rect b = getBounds();
            if (b.isEmpty()) return;
            float padX = b.width() * 0.12f;
            float cy = b.exactCenterY();
            float strokeW = Math.max(2f, Math.min(b.width(), b.height()) * 0.11f);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setStyle(Paint.Style.STROKE);
            p.setColor(color);
            p.setStrokeWidth(strokeW);
            p.setStrokeCap(style.isDashed() ? Paint.Cap.BUTT : Paint.Cap.ROUND);
            if (style.isDashed()) {
                float iconScale = Math.max(0.18f, b.width() / 165f);
                float[] intervals = style.scaledIntervals(2f, iconScale);
                if (intervals != null) p.setPathEffect(new DashPathEffect(intervals, 0f));
            }
            canvas.drawLine(b.left + padX, cy, b.right - padX, cy, p);
        }

        @Override public void setAlpha(int alpha) {}
        @Override public void setColorFilter(ColorFilter colorFilter) {}
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /** Icon drawable for a custom shape (scalable vector or dithered raster stamp). */
    private static final class CustomShapeIconDrawable extends Drawable {
        private final CustomShape custom;
        private final int color;
        private final boolean filled;
        private Bitmap cachedStamp;

        CustomShapeIconDrawable(CustomShape custom, int color, boolean filled) {
            this.custom = custom;
            this.color = color;
            this.filled = filled;
        }

        @Override
        public void draw(Canvas canvas) {
            Rect b = getBounds();
            if (b.isEmpty() || custom == null) return;
            float pad = Math.min(b.width(), b.height()) * 0.14f;
            float availW = Math.max(4f, b.width() - pad * 2f);
            float availH = Math.max(4f, b.height() - pad * 2f);
            float aspect = custom.aspect;
            float dw, dh;
            if (availW / availH > aspect) {
                dh = availH;
                dw = dh * aspect;
            } else {
                dw = availW;
                dh = dw / aspect;
            }
            float cx = b.exactCenterX(), cy = b.exactCenterY();
            if (custom.kind == CustomShape.Kind.VECTOR) {
                float strokeW = Math.max(1.5f, Math.min(b.width(), b.height()) * 0.06f);
                drawCustomVector(canvas, custom, ToolSettings.LineStyle.SOLID, filled, color, strokeW,
                        cx, cy, dw * 0.5f, dh * 0.5f, 0.0, true);
            } else {
                if (cachedStamp == null) {
                    cachedStamp = CustomShapeLibrary.rasterToPreviewBitmap(
                            new CustomShape.Raster(custom.width, custom.height, custom.tones, custom.alpha, true),
                            96, true);
                }
                if (cachedStamp != null) {
                    RectF dst = new RectF(cx - dw * 0.5f, cy - dh * 0.5f, cx + dw * 0.5f, cy + dh * 0.5f);
                    Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
                    canvas.drawBitmap(cachedStamp, null, dst, p);
                }
            }
        }

        @Override public void setAlpha(int alpha) {}
        @Override public void setColorFilter(ColorFilter colorFilter) {}
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
