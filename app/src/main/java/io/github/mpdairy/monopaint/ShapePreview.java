package io.github.mpdairy.monopaint;

import android.graphics.Bitmap;
import android.graphics.Rect;

/** Display-only preview. The document and its undo history stay untouched until pen-up. */
final class ShapePreview {
    static { System.loadLibrary("monopaint_display"); }
    private static native void nativeApplyMask(Bitmap display, byte[][] tones, byte[][] alpha, int[] visible,
            int active, int shade,
            int[] maskPixels, int maskLeft, int maskTop, int maskW, int maskH,
            int dirtyLeft, int dirtyTop, int dirtyRight, int dirtyBottom,
            int[] dots, boolean logical);

    private final ToneDocument document;
    private final ToolSettings settings;
    private final CustomShape customShape;
    private final boolean customFilled;
    private final float startX, startY;
    private final boolean lockProportion;
    private final byte[][] tones, alpha;
    private final int[] visible;
    private final int active, shade;
    private int[] prevBounds = new int[4];
    private int[] lastMask;
    private int[] lastBounds = new int[4];
    private boolean ended;

    ShapePreview(ToneDocument document, ToolSettings settings, int shade, float x, float y) {
        this(document, settings, null, true, shade, x, y, settings.shape.uniformAspect);
    }

    ShapePreview(ToneDocument document, ToolSettings settings, int shade, float x, float y, boolean lockProportion) {
        this(document, settings, null, true, shade, x, y, lockProportion);
    }

    ShapePreview(ToneDocument document, ToolSettings settings, CustomShape customShape, boolean customFilled,
                 int shade, float x, float y, boolean lockProportion) {
        this.document = document;
        this.settings = settings;
        this.customShape = customShape;
        this.customFilled = customFilled;
        this.shade = shade;
        this.startX = x;
        this.startY = y;
        this.lockProportion = lockProportion;
        ToneDocument.Snapshot source = document.layerSnapshot();
        active = source.active;
        tones = new byte[source.layers.size()][];
        alpha = new byte[tones.length][];
        visible = new int[tones.length];
        for (int i = 0; i < tones.length; i++) {
            ToneDocument.Layer layer = source.layers.get(i);
            tones[i] = layer.tones;
            alpha[i] = layer.alpha;
            visible[i] = layer.visible ? layer.opacity : 0;
        }
    }

    Rect preview(float x, float y, Bitmap display, boolean logical) {
        if (ended || !Float.isFinite(x) || !Float.isFinite(y)) return new Rect();
        FloatingShape temp = FloatingShape.fromDrag(settings, customShape, customFilled, document.width, document.height, startX, startY, x, y, lockProportion);
        return applyShape(temp, display, logical);
    }

    Rect preview(FloatingShape shape, Bitmap display, boolean logical) {
        if (ended || shape == null) return new Rect();
        return applyShape(shape, display, logical);
    }

    /** Redraws the whole floating shape after the raster beneath was re-rendered. */
    Rect showAll(FloatingShape shape, Bitmap display, boolean logical) {
        if (ended || shape == null) return new Rect();
        prevBounds = new int[4];
        return applyShape(shape, display, logical);
    }

    Rect cancel(Bitmap display, boolean logical) {
        if (ended) return new Rect();
        ended = true;
        return applyShape(null, display, logical);
    }

    private Rect applyShape(FloatingShape shape, Bitmap display, boolean logical) {
        int[] bounds = shape != null ? shape.bounds(4) : new int[]{0, 0, 0, 0};
        int mw = Math.max(0, bounds[2] - bounds[0]);
        int mh = Math.max(0, bounds[3] - bounds[1]);
        int[] mask = null;
        if (shape != null && mw > 0 && mh > 0) {
            Bitmap bmp = ShapeRenderer.rasterMask(shape, bounds);
            if (bmp != null) {
                mask = new int[mw * mh];
                bmp.getPixels(mask, 0, mw, 0, 0, mw, mh);
                bmp.recycle();
            }
        }
        boolean hasPrev = prevBounds[2] > prevBounds[0] && prevBounds[3] > prevBounds[1];
        boolean hasNext = mw > 0 && mh > 0 && mask != null;
        int dirtyLeft, dirtyTop, dirtyRight, dirtyBottom;
        if (hasPrev && hasNext) {
            dirtyLeft = Math.min(prevBounds[0], bounds[0]);
            dirtyTop = Math.min(prevBounds[1], bounds[1]);
            dirtyRight = Math.max(prevBounds[2], bounds[2]);
            dirtyBottom = Math.max(prevBounds[3], bounds[3]);
        } else if (hasPrev) {
            dirtyLeft = prevBounds[0];
            dirtyTop = prevBounds[1];
            dirtyRight = prevBounds[2];
            dirtyBottom = prevBounds[3];
        } else if (hasNext) {
            dirtyLeft = bounds[0];
            dirtyTop = bounds[1];
            dirtyRight = bounds[2];
            dirtyBottom = bounds[3];
        } else {
            prevBounds = bounds;
            lastMask = null;
            lastBounds = new int[4];
            return new Rect();
        }
        dirtyLeft = Math.max(0, dirtyLeft);
        dirtyTop = Math.max(0, dirtyTop);
        dirtyRight = Math.min(document.width, dirtyRight);
        dirtyBottom = Math.min(document.height, dirtyBottom);
        if (dirtyLeft < dirtyRight && dirtyTop < dirtyBottom) {
            nativeApplyMask(display, tones, alpha, visible, active, shade,
                    mask, bounds[0], bounds[1], mw, mh,
                    dirtyLeft, dirtyTop, dirtyRight, dirtyBottom,
                    ViewportBitmap.DOTS, logical);
        }
        prevBounds = hasNext ? bounds : new int[4];
        lastMask = mask;
        lastBounds = hasNext ? bounds : new int[4];
        return dirtyLeft < dirtyRight && dirtyTop < dirtyBottom
                ? new Rect(dirtyLeft, dirtyTop, dirtyRight, dirtyBottom) : new Rect();
    }

    /** Tight ARGB alpha mask pixels of the last previewed shape, or null if empty. */
    int[] maskPixels() { return lastMask; }

    /** Document bounding box {@code [left, top, right, bottom]} of {@link #maskPixels()}. */
    int[] maskBounds() { return lastBounds.clone(); }

    boolean finish() {
        if (ended) return false;
        ended = true;
        if (lastMask == null || lastBounds[2] <= lastBounds[0] || lastBounds[3] <= lastBounds[1]) return false;
        document.begin();
        PaperTexture.Config texture = document.isMaskingTarget() ? PaperTexture.Config.NONE : document.paperTexture();
        boolean textured = texture.isActive();
        int left = lastBounds[0], top = lastBounds[1];
        int mw = lastBounds[2] - left, mh = lastBounds[3] - top;
        for (int py = 0; py < mh; py++) {
            int y = top + py;
            if (y < 0 || y >= document.height) continue;
            int rowOff = py * mw;
            for (int px = 0; px < mw; px++) {
                int a = lastMask[rowOff + px] >>> 24;
                if (a == 0) continue;
                int x = left + px;
                if (x < 0 || x >= document.width) continue;
                int cov = textured ? Math.round(a * texture.contact(x, y, 0.5f)) : a;
                if (cov <= 0) continue;
                if (shade == ToneDocument.ERASE) document.eraseFromBase(x, y, cov / 255f);
                else document.paintTone(x, y, shade, cov);
            }
        }
        return document.finish();
    }
}
