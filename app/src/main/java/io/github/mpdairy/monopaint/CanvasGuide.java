package io.github.mpdairy.monopaint;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import java.util.ArrayList;
import java.util.function.Consumer;

/**
 * Lines and dots drawn straight into the presented raster over the artwork, such as a
 * gradient's direction, the lasso's loop or a selection's frame, so they reach the panel
 * like any canvas change. Without antialiasing their pixels stay black/white for the fast
 * preview path. The pixels beneath are kept to erase them again.
 */
final class CanvasGuide {
    static final int BADGE_ROTATE = 1, BADGE_TRASH = 2, BADGE_COPY = 3, BADGE_PASTE = 4,
            BADGE_LOCK = 5, BADGE_UNLOCK = 6, BADGE_EDIT = 7, BADGE_CHECK = 8;
    /** Black line width, the white edging's width around it, and the longest stretch one saved tile spans. */
    private final float thin, wide, longest;
    private final Paint paint = new Paint();
    private final android.graphics.Path path = new android.graphics.Path();
    private final RectF arcBounds = new RectF();
    /** Presented pixels drawn over, in drawing order, and what was under each. */
    private final ArrayList<Rect> tiles = new ArrayList<>();
    private int[] background = new int[0];
    private int saved;

    CanvasGuide(float thin, float wide, float longest) { this.thin = thin; this.wide = wide; this.longest = longest; }
    boolean isEmpty() { return tiles.isEmpty(); }

    /**
     * Draws lines through {@code count} points ({@code x, y} pairs, presented pixels), back to
     * the first when {@code closed}, and dots of {@code radius} at {@code dots}, over whatever
     * is already drawn. {@code changed} receives each area drawn over.
     */
    void add(Bitmap target, float[] points, int count, boolean closed, float[] dots, float radius, Consumer<Rect> changed) {
        int first = tiles.size();
        int segments = closed ? count : count - 1;
        RectF bounds = new RectF();
        for (int s = 0; s < segments; s++) {
            int a = 2 * s, b = 2 * ((s + 1) % count);
            float x0 = points[a], y0 = points[a+1], x1 = points[b], y1 = points[b+1];
            // Short pieces keep a long diagonal's damage to a band along the line.
            int pieces = Math.max(1, (int)Math.ceil(Math.hypot(x1 - x0, y1 - y0) / longest));
            for (int i = 0; i < pieces; i++) {
                float u = (float)i / pieces, v = (float)(i + 1) / pieces;
                bounds.set(Math.min(x0 + (x1 - x0) * u, x0 + (x1 - x0) * v), Math.min(y0 + (y1 - y0) * u, y0 + (y1 - y0) * v),
                        Math.max(x0 + (x1 - x0) * u, x0 + (x1 - x0) * v), Math.max(y0 + (y1 - y0) * u, y0 + (y1 - y0) * v));
                bounds.inset(-wide - 1, -wide - 1);
                keep(target, bounds);
            }
        }
        if (dots != null) for (int i = 0; i + 1 < dots.length; i += 2) {
            bounds.set(dots[i], dots[i+1], dots[i], dots[i+1]); bounds.inset(-radius - wide - 1, -radius - wide - 1);
            keep(target, bounds);
        }
        Canvas canvas = new Canvas(target);
        paint.setAntiAlias(false);
        paint.setPathEffect(null);
        paint.setStyle(Paint.Style.STROKE);
        for (int pass = 0; pass < 2; pass++) {
            paint.setColor(pass == 0 ? Color.WHITE : Color.BLACK); paint.setStrokeWidth(pass == 0 ? wide : thin);
            for (int s = 0; s < segments; s++) {
                int a = 2 * s, b = 2 * ((s + 1) % count);
                canvas.drawLine(points[a], points[a+1], points[b], points[b+1], paint);
            }
        }
        paint.setStyle(Paint.Style.FILL);
        // Black dots in a wide white ring with a thin black rim, plain on dark artwork and light.
        if (dots != null) for (int i = 0; i + 1 < dots.length; i += 2) {
            float ring = radius + wide - thin;
            paint.setColor(Color.BLACK); canvas.drawCircle(dots[i], dots[i+1], ring + thin / 2, paint);
            paint.setColor(Color.WHITE); canvas.drawCircle(dots[i], dots[i+1], ring, paint);
            paint.setColor(Color.BLACK); canvas.drawCircle(dots[i], dots[i+1], radius, paint);
        }
        for (int i = first; i < tiles.size(); i++) changed.accept(tiles.get(i));
    }
    /**
     * Draws a dashed black polyline over a solid white backing along {@code count} points
     * ({@code x, y} pairs, presented pixels). Uses a single {@link android.graphics.Path} so
     * dashes flow smoothly across short polyline segments, with no antialiasing so pixels remain
     * strictly black/white for {@link Mode#FAST_BINARY}.
     */
    void addDashed(Bitmap target, float[] points, int count, boolean closed, float dash, float phase, Consumer<Rect> changed) {
        if (target == null || count < 2) return;
        int first = tiles.size();
        int segments = closed ? count : count - 1;
        RectF bounds = new RectF();
        for (int s = 0; s < segments; s++) {
            int a = 2 * s, b = 2 * ((s + 1) % count);
            float x0 = points[a], y0 = points[a+1], x1 = points[b], y1 = points[b+1];
            int pieces = Math.max(1, (int)Math.ceil(Math.hypot(x1 - x0, y1 - y0) / longest));
            for (int i = 0; i < pieces; i++) {
                float u = (float)i / pieces, v = (float)(i + 1) / pieces;
                bounds.set(Math.min(x0 + (x1 - x0) * u, x0 + (x1 - x0) * v), Math.min(y0 + (y1 - y0) * u, y0 + (y1 - y0) * v),
                        Math.max(x0 + (x1 - x0) * u, x0 + (x1 - x0) * v), Math.max(y0 + (y1 - y0) * u, y0 + (y1 - y0) * v));
                bounds.inset(-wide - 1, -wide - 1);
                keep(target, bounds);
            }
        }
        path.reset();
        path.moveTo(points[0], points[1]);
        for (int i = 1; i < count; i++) path.lineTo(points[2 * i], points[2 * i + 1]);
        if (closed) path.close();
        Canvas canvas = new Canvas(target);
        paint.setAntiAlias(false);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.BUTT);
        paint.setStrokeJoin(Paint.Join.MITER);
        paint.setPathEffect(null);
        paint.setColor(Color.WHITE);
        paint.setStrokeWidth(wide);
        canvas.drawPath(path, paint);
        paint.setColor(Color.BLACK);
        paint.setStrokeWidth(thin);
        paint.setPathEffect(new DashPathEffect(new float[]{dash, dash}, phase));
        canvas.drawPath(path, paint);
        paint.setPathEffect(null);
        for (int i = first; i < tiles.size(); i++) changed.accept(tiles.get(i));
    }
    /**
     * Draws handle dots of {@code radius} at {@code dots} ({@code x, y} pairs, presented pixels)
     * with no antialiasing so pixels remain strictly black/white for {@link Mode#FAST_BINARY}.
     */
    void addDots(Bitmap target, float[] dots, float radius, Consumer<Rect> changed) {
        if (target == null || dots == null || dots.length < 2) return;
        int first = tiles.size();
        RectF bounds = new RectF();
        for (int i = 0; i + 1 < dots.length; i += 2) {
            bounds.set(dots[i], dots[i+1], dots[i], dots[i+1]);
            bounds.inset(-radius - wide - 1, -radius - wide - 1);
            keep(target, bounds);
        }
        Canvas canvas = new Canvas(target);
        paint.setAntiAlias(false);
        paint.setPathEffect(null);
        paint.setStyle(Paint.Style.FILL);
        float ring = radius + wide - thin;
        for (int i = 0; i + 1 < dots.length; i += 2) {
            paint.setColor(Color.BLACK); canvas.drawCircle(dots[i], dots[i+1], ring + thin / 2, paint);
            paint.setColor(Color.WHITE); canvas.drawCircle(dots[i], dots[i+1], ring, paint);
            paint.setColor(Color.BLACK); canvas.drawCircle(dots[i], dots[i+1], radius, paint);
        }
        for (int i = first; i < tiles.size(); i++) changed.accept(tiles.get(i));
    }
    /**
     * Draws a draggable guide-grid handle target with a high-contrast label pill (e.g. "VP1",
     * "Center", "Origin") in strictly black-and-white pixels for fast e-ink display.
     */
    void addHandle(Bitmap target, float cx, float cy, float radius, String label, Consumer<Rect> changed) {
        if (target == null) return;
        int first = tiles.size();
        float pad = radius + wide + 4f;
        RectF bounds = new RectF(cx - pad, cy - pad, cx + pad, cy + pad);
        float textSize = Math.max(14f, radius * 1.1f);
        float pillW = 0f, pillH = 0f, pillTop = 0f;
        if (label != null && !label.isEmpty()) {
            paint.setTextSize(textSize);
            paint.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            pillW = paint.measureText(label) + radius * 1.0f;
            pillH = textSize + radius * 0.55f;
            pillTop = cy - radius - wide - pillH - 4f;
            if (pillTop < 4f) pillTop = cy + radius + wide + 4f;
            bounds.union(cx - pillW * 0.5f - 3f, pillTop - 3f, cx + pillW * 0.5f + 3f, pillTop + pillH + 3f);
        }
        keep(target, bounds);
        Canvas canvas = new Canvas(target);
        paint.setAntiAlias(false);
        paint.setPathEffect(null);
        // Outer white halo + black target ring + white interior + center crosshair dot
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.WHITE);
        canvas.drawCircle(cx, cy, radius + wide * 0.7f, paint);
        paint.setColor(Color.BLACK);
        canvas.drawCircle(cx, cy, radius, paint);
        paint.setColor(Color.WHITE);
        canvas.drawCircle(cx, cy, Math.max(2f, radius - Math.max(2.5f, thin * 1.3f)), paint);
        paint.setColor(Color.BLACK);
        canvas.drawCircle(cx, cy, Math.max(2.5f, radius * 0.28f), paint);
        if (label != null && !label.isEmpty()) {
            RectF pill = new RectF(cx - pillW * 0.5f, pillTop, cx + pillW * 0.5f, pillTop + pillH);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.WHITE);
            canvas.drawRect(pill, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Math.max(2f, thin));
            paint.setColor(Color.BLACK);
            canvas.drawRect(pill, paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTextSize(textSize);
            paint.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            Paint.FontMetrics fm = paint.getFontMetrics();
            float textY = pill.centerY() - (fm.ascent + fm.descent) * 0.5f;
            canvas.drawText(label, pill.centerX(), textY, paint);
        }
        for (int i = first; i < tiles.size(); i++) changed.accept(tiles.get(i));
    }
    /**
     * Draws a black-and-white icon badge at (cx, cy) without antialiasing so pixels remain
     * strictly binary for Mode.FAST_BINARY. {@link #BADGE_ROTATE} is drawn inside a circular
     * badge; {@link #BADGE_TRASH} is drawn as a trashcan without an enclosing circle.
     */
    void addBadge(Bitmap target, float cx, float cy, float radius, int kind, Consumer<Rect> changed) {
        int first = tiles.size();
        RectF bounds = new RectF(cx - radius - wide - 1, cy - radius - wide - 1,
                cx + radius + wide + 1, cy + radius + wide + 1);
        keep(target, bounds);
        Canvas canvas = new Canvas(target);
        paint.setAntiAlias(false);

        if (kind == BADGE_ROTATE) {
            // Outer white halo + crisp black ring + white interior so the glyph reads on dark or light paint.
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.WHITE);
            canvas.drawCircle(cx, cy, radius + thin, paint);
            paint.setColor(Color.BLACK);
            canvas.drawCircle(cx, cy, radius, paint);
            paint.setColor(Color.WHITE);
            canvas.drawCircle(cx, cy, Math.max(1f, radius - thin), paint);

            paint.setColor(Color.BLACK);
            float r = radius * 0.52f;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Math.max(2f, thin));
            arcBounds.set(cx - r, cy - r, cx + r, cy + r);
            // 260-degree clockwise arc ending near the top-right with an arrowhead.
            canvas.drawArc(arcBounds, 40f, 260f, false, paint);
            double a = Math.toRadians(300.0);
            float tipX = cx + (float)(Math.cos(a) * r);
            float tipY = cy + (float)(Math.sin(a) * r);
            float head = Math.max(4f, radius * 0.34f);
            float tx = (float)(-Math.sin(a)), ty = (float)(Math.cos(a));
            float nx = (float)(Math.cos(a)), ny = (float)(Math.sin(a));
            paint.setStyle(Paint.Style.FILL);
            path.reset();
            path.moveTo(tipX + tx * head * 0.65f, tipY + ty * head * 0.65f);
            path.lineTo(tipX - tx * head * 0.45f + nx * head * 0.55f, tipY - ty * head * 0.45f + ny * head * 0.55f);
            path.lineTo(tipX - tx * head * 0.45f - nx * head * 0.55f, tipY - ty * head * 0.45f - ny * head * 0.55f);
            path.close();
            canvas.drawPath(path, paint);
        } else if (kind == BADGE_TRASH) {
            float s = radius * 0.72f;
            float lidY = cy - s * 0.55f;
            float left = cx - s * 0.7f, right = cx + s * 0.7f, bottom = cy + s * 0.9f;
            float handleLeft = cx - s * 0.35f, handleTop = lidY - s * 0.38f, handleRight = cx + s * 0.35f;
            // White interior fill keeps the trashcan legible on dark paint.
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.WHITE);
            canvas.drawRect(left, lidY, right, bottom, paint);
            canvas.drawRect(handleLeft, handleTop, handleRight, lidY, paint);
            // White halo pass around the outline.
            paint.setStyle(Paint.Style.STROKE);
            paint.setColor(Color.WHITE);
            paint.setStrokeWidth(wide);
            canvas.drawLine(cx - s * 0.95f, lidY, cx + s * 0.95f, lidY, paint);
            canvas.drawRect(handleLeft, handleTop, handleRight, lidY, paint);
            canvas.drawRect(left, lidY, right, bottom, paint);
            // Black trashcan lines and vertical ribs.
            paint.setColor(Color.BLACK);
            paint.setStrokeWidth(Math.max(2f, thin));
            canvas.drawLine(cx - s * 0.95f, lidY, cx + s * 0.95f, lidY, paint);
            canvas.drawRect(handleLeft, handleTop, handleRight, lidY, paint);
            canvas.drawRect(left, lidY, right, bottom, paint);
            canvas.drawLine(cx - s * 0.25f, lidY + s * 0.28f, cx - s * 0.25f, bottom - s * 0.22f, paint);
            canvas.drawLine(cx + s * 0.25f, lidY + s * 0.28f, cx + s * 0.25f, bottom - s * 0.22f, paint);
        } else if (kind == BADGE_COPY) {
            // Two overlapping sheets: back sheet up-left, front sheet down-right.
            float s = radius * 0.72f;
            float bl = cx - s * 0.90f, bt = cy - s * 0.90f, br = cx + s * 0.28f, bb = cy + s * 0.35f;
            float fl = cx - s * 0.28f, ft = cy - s * 0.35f, fr = cx + s * 0.90f, fb = cy + s * 0.90f;
            // White halo pass around both sheets.
            paint.setStyle(Paint.Style.STROKE);
            paint.setColor(Color.WHITE);
            paint.setStrokeWidth(wide);
            canvas.drawRect(bl, bt, br, bb, paint);
            canvas.drawRect(fl, ft, fr, fb, paint);
            // Back sheet fill + outline.
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.WHITE);
            canvas.drawRect(bl, bt, br, bb, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setColor(Color.BLACK);
            paint.setStrokeWidth(Math.max(2f, thin));
            canvas.drawRect(bl, bt, br, bb, paint);
            // Front sheet white fill (occludes back corner) + outline.
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.WHITE);
            canvas.drawRect(fl, ft, fr, fb, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setColor(Color.BLACK);
            canvas.drawRect(fl, ft, fr, fb, paint);
        } else if (kind == BADGE_PASTE) {
            // Clipboard icon: board rectangle, top clip tab, and two content lines.
            float s = radius * 0.72f;
            float left = cx - s * 0.78f, right = cx + s * 0.78f;
            float top = cy - s * 0.62f, bottom = cy + s * 0.95f;
            float clipL = cx - s * 0.36f, clipR = cx + s * 0.36f;
            float clipT = cy - s * 0.95f, clipB = cy - s * 0.36f;
            // White halo pass.
            paint.setStyle(Paint.Style.STROKE);
            paint.setColor(Color.WHITE);
            paint.setStrokeWidth(wide);
            canvas.drawRect(left, top, right, bottom, paint);
            canvas.drawRect(clipL, clipT, clipR, clipB, paint);
            // White interior fill.
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.WHITE);
            canvas.drawRect(left, top, right, bottom, paint);
            canvas.drawRect(clipL, clipT, clipR, clipB, paint);
            // Crisp black board, clip, and two lines.
            paint.setStyle(Paint.Style.STROKE);
            paint.setColor(Color.BLACK);
            paint.setStrokeWidth(Math.max(2f, thin));
            canvas.drawRect(left, top, right, bottom, paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.WHITE);
            canvas.drawRect(clipL, clipT, clipR, clipB, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setColor(Color.BLACK);
            canvas.drawRect(clipL, clipT, clipR, clipB, paint);
            canvas.drawLine(cx - s * 0.42f, cy + s * 0.08f, cx + s * 0.42f, cy + s * 0.08f, paint);
            canvas.drawLine(cx - s * 0.42f, cy + s * 0.46f, cx + s * 0.24f, cy + s * 0.46f, paint);
        } else if (kind == BADGE_LOCK || kind == BADGE_UNLOCK) {
            boolean locked = kind == BADGE_LOCK;
            // Outer white halo + circular badge (filled black when locked, white with black ring when unlocked).
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.WHITE);
            canvas.drawCircle(cx, cy, radius + thin, paint);
            paint.setColor(Color.BLACK);
            canvas.drawCircle(cx, cy, radius, paint);
            if (!locked) {
                paint.setColor(Color.WHITE);
                canvas.drawCircle(cx, cy, Math.max(1f, radius - thin), paint);
            }
            int fg = locked ? Color.WHITE : Color.BLACK;
            float s = radius * 0.52f;
            float bodyL = cx - s * 0.85f, bodyR = cx + s * 0.85f;
            float bodyT = cy - s * 0.08f, bodyB = cy + s * 0.92f;
            float shackleR = s * 0.50f;
            paint.setStyle(Paint.Style.STROKE);
            paint.setColor(fg);
            paint.setStrokeWidth(Math.max(2f, thin));
            if (locked) {
                // Closed shackle centered over lock body.
                arcBounds.set(cx - shackleR, bodyT - shackleR * 1.45f, cx + shackleR, bodyT + shackleR * 0.55f);
                canvas.drawArc(arcBounds, 180f, 180f, false, paint);
                canvas.drawLine(cx - shackleR, bodyT - shackleR * 0.45f, cx - shackleR, bodyT, paint);
                canvas.drawLine(cx + shackleR, bodyT - shackleR * 0.45f, cx + shackleR, bodyT, paint);
            } else {
                // Open shackle shifted slightly right and lifted off the left side.
                float scx = cx + s * 0.25f;
                arcBounds.set(scx - shackleR, bodyT - shackleR * 1.65f, scx + shackleR, bodyT + shackleR * 0.35f);
                canvas.drawArc(arcBounds, 180f, 180f, false, paint);
                canvas.drawLine(scx + shackleR, bodyT - shackleR * 0.65f, scx + shackleR, bodyT, paint);
            }
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(fg);
            canvas.drawRect(bodyL, bodyT, bodyR, bodyB, paint);
        } else if (kind == BADGE_EDIT) {
            // Circular badge with crisp capital 'T' for editing floating text.
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.WHITE);
            canvas.drawCircle(cx, cy, radius + thin, paint);
            paint.setColor(Color.BLACK);
            canvas.drawCircle(cx, cy, radius, paint);
            paint.setColor(Color.WHITE);
            canvas.drawCircle(cx, cy, Math.max(1f, radius - thin), paint);
            paint.setColor(Color.BLACK);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Math.max(2.5f, thin * 1.25f));
            float s = radius * 0.48f;
            canvas.drawLine(cx - s, cy - s * 0.85f, cx + s, cy - s * 0.85f, paint);
            canvas.drawLine(cx, cy - s * 0.85f, cx, cy + s * 0.95f, paint);
        } else if (kind == BADGE_CHECK) {
            // Solid black circular badge with white checkmark for committing floating text.
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.WHITE);
            canvas.drawCircle(cx, cy, radius + thin, paint);
            paint.setColor(Color.BLACK);
            canvas.drawCircle(cx, cy, radius, paint);
            paint.setColor(Color.WHITE);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Math.max(2.5f, thin * 1.35f));
            float s = radius * 0.48f;
            canvas.drawLine(cx - s * 0.9f, cy + s * 0.05f, cx - s * 0.15f, cy + s * 0.8f, paint);
            canvas.drawLine(cx - s * 0.15f, cy + s * 0.8f, cx + s * 0.95f, cy - s * 0.75f, paint);
        }
        for (int i = first; i < tiles.size(); i++) changed.accept(tiles.get(i));
    }
    /** Saves the presented pixels under {@code bounds} before they are drawn over. */
    private void keep(Bitmap target, RectF bounds) {
        Rect tile = new Rect(); bounds.roundOut(tile);
        if (!tile.intersect(0, 0, target.getWidth(), target.getHeight())) return;
        int size = tile.width() * tile.height();
        if (background.length < saved + size) background = java.util.Arrays.copyOf(background, Math.max(saved + size, 2 * background.length));
        target.getPixels(background, saved, tile.width(), tile.left, tile.top, tile.width(), tile.height());
        saved += size; tiles.add(tile);
    }
    /** Restores the pixels under everything drawn, latest first so overlaps unwind correctly. */
    void erase(Bitmap target, Consumer<Rect> changed) {
        for (int i = tiles.size() - 1; i >= 0; i--) {
            Rect tile = tiles.get(i);
            saved -= tile.width() * tile.height();
            target.setPixels(background, saved, tile.width(), tile.left, tile.top, tile.width(), tile.height());
            changed.accept(tile);
        }
        forget();
    }
    /** Forgets what was drawn, once the raster beneath has been redrawn without it. */
    void forget() { tiles.clear(); saved = 0; }
}
