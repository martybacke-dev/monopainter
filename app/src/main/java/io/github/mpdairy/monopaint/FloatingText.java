package io.github.mpdairy.monopaint;

/**
 * A live floating text object over the canvas. Wraps a {@link FloatingSelection} raster for
 * fast native move/scale/rotate previews via {@link SelectionPreview}, re-renders from vector
 * outlines whenever style/text/size changes, and supports dragging the starting point along
 * a custom freehand curve or closed lasso contour.
 */
final class FloatingText {
    static final int HANDLE_PATH_START = 100;
    static final int HANDLE_EDIT = 101;
    static final int HANDLE_PLACE = 102;

    final TextSettings settings;
    private final ToneDocument document;
    private final FontCatalog fonts;
    FloatingSelection piece;
    TextPath customPath;

    private FloatingText(ToneDocument document, FontCatalog fonts, TextSettings settings,
                         FloatingSelection piece, TextPath customPath) {
        this.document = document;
        this.fonts = fonts;
        this.settings = settings;
        this.piece = piece;
        this.customPath = customPath;
    }

    /** Creates a new floating text object centered at {@code (centerX, centerY)} at {@code angle}. */
    static FloatingText create(ToneDocument document, FontCatalog fonts, TextSettings rawSettings,
                               float centerX, float centerY, double angle) {
        TextSettings s = rawSettings.copy();
        s.clamp();
        TextRenderer.Result res = TextRenderer.render(s, fonts, 1.0f);
        if (res == null) return null;
        float cx = res.hasPageCenter ? res.pageCenterX : centerX;
        float cy = res.hasPageCenter ? res.pageCenterY : centerY;
        double a = res.hasPageCenter ? 0.0 : angle;
        FloatingSelection piece = FloatingSelection.imported(document, res.width, res.height,
                res.tones, res.alpha, a, s.newLayer);
        piece.centerX = cx;
        piece.centerY = cy;
        TextPath path = s.hasCustomPath() ? TextPath.fromRaw(s.pathPoints, s.pathClosed, s.pathReverse) : null;
        return new FloatingText(document, fonts, s, piece, path);
    }

    /** Re-renders the text raster in place while preserving the user's current center, scale, and angle. */
    boolean rebuild(boolean resetPathPosition) {
        settings.clamp();
        float oldCx = piece.centerX, oldCy = piece.centerY;
        float oldSx = piece.scaleX, oldSy = piece.scaleY;
        double oldAngle = piece.angle;
        boolean oldLock = piece.lockProportion;

        TextRenderer.Result res = TextRenderer.render(settings, fonts, 1.0f);
        if (res == null) return false;
        FloatingSelection next = FloatingSelection.imported(document, res.width, res.height,
                res.tones, res.alpha, (resetPathPosition && res.hasPageCenter) ? 0.0 : oldAngle, settings.newLayer);
        if (resetPathPosition && res.hasPageCenter) {
            next.centerX = res.pageCenterX;
            next.centerY = res.pageCenterY;
            next.scale = next.scaleX = next.scaleY = 1f;
        } else {
            next.centerX = oldCx;
            next.centerY = oldCy;
            next.scale = oldSx;
            next.scaleX = oldSx;
            next.scaleY = oldSy;
            next.lockProportion = oldLock;
        }
        piece = next;
        customPath = settings.hasCustomPath()
                ? TextPath.fromRaw(settings.pathPoints, settings.pathClosed, settings.pathReverse)
                : null;
        return true;
    }

    /**
     * After a uniform corner-scale drag ends on a non-custom-path text object, bakes the scale
     * into {@code settings.fontSize} and re-renders from vector outlines so the text stays crisp.
     */
    boolean reRenderAfterScale() {
        if (settings.hasCustomPath()) return false;
        if (!piece.lockProportion) return false;
        if (Math.abs(piece.scale - 1f) < 0.05f) return false;
        float newSize = Math.max(TextSettings.MIN_FONT_SIZE,
                Math.min(TextSettings.MAX_FONT_SIZE, settings.fontSize * piece.scale));
        if (Math.abs(newSize - settings.fontSize) < 1f) return false;

        float oldCx = piece.centerX, oldCy = piece.centerY;
        double oldAngle = piece.angle;
        float ratio = newSize / settings.fontSize;
        float residual = piece.scale / ratio;
        settings.fontSize = newSize;
        TextRenderer.Result res = TextRenderer.render(settings, fonts, 1.0f);
        if (res == null) return false;
        FloatingSelection next = FloatingSelection.imported(document, res.width, res.height,
                res.tones, res.alpha, oldAngle, settings.newLayer);
        next.centerX = oldCx;
        next.centerY = oldCy;
        next.scale = next.scaleX = next.scaleY = residual;
        piece = next;
        return true;
    }

    /** Updates fill shade live (e.g., when user taps the color bar while text floats). */
    boolean setFillShade(int shade) {
        if (settings.fillShade == shade && !settings.eraseMode) return false;
        settings.fillShade = Math.max(0, Math.min(255, shade));
        settings.eraseMode = false;
        return rebuild(false);
    }

    /** Returns the page-coordinate {x, y} of the draggable path-start handle, or null if no custom path. */
    float[] pathStartHandle() {
        if (customPath == null) return null;
        float[] s = customPath.sample(settings.pathStartFraction * customPath.totalLength, 0f);
        return new float[]{s[0], s[1]};
    }

    /** Updates {@code pathStartFraction} by projecting page point (x, y) onto the custom path. */
    boolean dragPathStart(float x, float y) {
        if (customPath == null) return false;
        float nextFrac = customPath.nearestFraction(x, y);
        if (Math.abs(nextFrac - settings.pathStartFraction) < 0.002f) return false;
        settings.pathStartFraction = nextFrac;
        return rebuild(true);
    }

    /** Commits the floating text onto the document as a single undoable step. */
    boolean place(ToneDocument doc) {
        if (!settings.eraseMode) {
            return piece.place(doc);
        }
        // Erase / cutout mode: punch out alpha on the active layer using the transformed text alpha.
        int[] b = piece.bounds();
        if (b == null) return false;
        int left = Math.max(0, b[0]), top = Math.max(0, b[1]);
        int right = Math.min(doc.width, b[2]), bottom = Math.min(doc.height, b[3]);
        if (left >= right || top >= bottom) return false;

        float[] inv = piece.inverse();
        doc.beginLayer();
        for (int y = top; y < bottom; y++) {
            float py = y + 0.5f;
            for (int x = left; x < right; x++) {
                float px = x + 0.5f;
                float qx = inv[0] * px + inv[1] * py + inv[2];
                float qy = inv[3] * px + inv[4] * py + inv[5];
                int ix = (int) Math.floor(qx), iy = (int) Math.floor(qy);
                if (ix < 0 || iy < 0 || ix >= piece.width || iy >= piece.height) continue;
                int ta = piece.alpha[iy * piece.width + ix] & 0xFF;
                if (ta > 0) doc.eraseTone(x, y, ta / 255f);
            }
        }
        return doc.finish();
    }
}
