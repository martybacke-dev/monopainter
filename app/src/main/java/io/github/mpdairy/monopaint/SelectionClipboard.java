package io.github.mpdairy.monopaint;

/**
 * Holds a copied {@link FloatingSelection} in memory so the user can paste it onto the same
 * layer, another layer, or another page. Supports step-and-repeat multi-paste: once a pasted
 * copy is positioned (and optionally rotated or scaled) and committed, subsequent pastes
 * automatically repeat that relative offset, rotation, and scale factor.
 */
final class SelectionClipboard {
    final int width, height;
    final byte[] tones, alpha;
    /** The document on which the last anchor was established; changing pages resets step-and-repeat. */
    private ToneDocument sourcePage;
    /** The floating selection that was copied, until it is committed or discarded. */
    private FloatingSelection copiedFrom;
    /** The currently floating paste created by this clipboard, until committed or discarded. */
    private FloatingSelection activePaste;
    /** Pose of the original (when copied/committed) or the most recently committed paste. */
    private float anchorX, anchorY, anchorScale;
    private double anchorAngle;
    /** Relative transform learned from the user's positioning of the previous paste. */
    private float stepDx, stepDy, stepScaleRatio = 1f;
    private double stepAngle;
    private boolean hasStep;

    private SelectionClipboard(FloatingSelection source, ToneDocument page) {
        width = source.width; height = source.height;
        tones = source.tones.clone(); alpha = source.alpha.clone();
        sourcePage = page;
        copiedFrom = source;
        anchorX = source.centerX; anchorY = source.centerY;
        anchorScale = source.scale; anchorAngle = source.angle;
    }

    /** Captures a snapshot of {@code selection}'s pixels and current pose. */
    static SelectionClipboard copy(FloatingSelection selection, ToneDocument page) {
        return new SelectionClipboard(selection, page);
    }

    /**
     * Records that {@code piece} was committed to {@code page}. If it was the copied original,
     * updates the anchor to its final pose; if it was a paste from this clipboard, learns (or
     * advances) the step-and-repeat transform.
     */
    void onCommitted(FloatingSelection piece, ToneDocument page) {
        if (piece == copiedFrom) {
            copiedFrom = null;
            sourcePage = page;
            anchorX = piece.centerX; anchorY = piece.centerY;
            anchorScale = piece.scale; anchorAngle = piece.angle;
            hasStep = false;
            return;
        }
        if (piece != activePaste) return;
        activePaste = null;
        if (page != sourcePage) {
            sourcePage = page;
            anchorX = piece.centerX; anchorY = piece.centerY;
            anchorScale = piece.scale; anchorAngle = piece.angle;
            hasStep = false;
            return;
        }
        if (!hasStep || piece.modified()) {
            stepDx = piece.centerX - anchorX;
            stepDy = piece.centerY - anchorY;
            stepAngle = wrapAngle(piece.angle - anchorAngle);
            stepScaleRatio = anchorScale > 0 ? piece.scale / anchorScale : 1f;
            hasStep = true;
        }
        anchorX = piece.centerX; anchorY = piece.centerY;
        anchorScale = piece.scale; anchorAngle = piece.angle;
    }

    /** Records that {@code piece} was cancelled/discarded rather than committed. */
    void onCancelled(FloatingSelection piece) {
        if (piece == copiedFrom) copiedFrom = null;
        if (piece == activePaste) activePaste = null;
    }

    /**
     * Creates a new floating paste on {@code page}.
     * <ul>
     *   <li>First paste on the same page: placed at ({@code defaultOffsetX}, {@code defaultOffsetY})
     *       from the original, flipping an axis if needed to stay on-page.</li>
     *   <li>Subsequent pastes on the same page: repeats the relative offset, rotation, and scale
     *       from the previous paste.</li>
     *   <li>First paste after switching to a different page: centered at ({@code viewCenterX},
     *       {@code viewCenterY}) and resets step-and-repeat for that page.</li>
     * </ul>
     */
    FloatingSelection paste(ToneDocument page, float defaultOffsetX, float defaultOffsetY,
                            float viewCenterX, float viewCenterY) {
        boolean samePage = page == sourcePage;
        float cx, cy, scale;
        double angle;
        if (!samePage) {
            sourcePage = page;
            hasStep = false;
            cx = clamp(viewCenterX, 0, page.width);
            cy = clamp(viewCenterY, 0, page.height);
            scale = FloatingSelection.clampScale(anchorScale, width, height, page.width, page.height);
            angle = anchorAngle;
            anchorX = cx; anchorY = cy; anchorScale = scale; anchorAngle = angle;
        } else if (!hasStep) {
            float marginX = Math.min(page.width / 4f, Math.abs(defaultOffsetX));
            float marginY = Math.min(page.height / 4f, Math.abs(defaultOffsetY));
            float ox = anchorX + defaultOffsetX <= page.width - marginX ? defaultOffsetX : -defaultOffsetX;
            float oy = anchorY + defaultOffsetY <= page.height - marginY ? defaultOffsetY : -defaultOffsetY;
            cx = clamp(anchorX + ox, 0, page.width);
            cy = clamp(anchorY + oy, 0, page.height);
            scale = FloatingSelection.clampScale(anchorScale, width, height, page.width, page.height);
            angle = anchorAngle;
        } else {
            cx = clamp(anchorX + stepDx, 0, page.width);
            cy = clamp(anchorY + stepDy, 0, page.height);
            scale = FloatingSelection.clampScale(anchorScale * stepScaleRatio, width, height, page.width, page.height);
            angle = wrapAngle(anchorAngle + stepAngle);
        }
        FloatingSelection pasted = FloatingSelection.pasted(page, width, height, tones, alpha, cx, cy, scale, angle);
        activePaste = pasted;
        return pasted;
    }

    /**
     * Renders a dithered preview of this clipboard's pixels fitted into {@code maxWidth × maxHeight}
     * over white paper, using box-averaging when downscaling so thin strokes remain visible.
     * Writes the resulting dimensions into {@code outSize[0]} (width) and {@code outSize[1]} (height).
     */
    int[] renderPreviewPixels(int maxWidth, int maxHeight, int[] outSize) {
        if (maxWidth <= 0 || maxHeight <= 0) throw new IllegalArgumentException("Invalid preview bounds");
        float scale = Math.min(4f, Math.min((float) maxWidth / width, (float) maxHeight / height));
        int outW = Math.max(1, Math.min(maxWidth, Math.round(width * scale)));
        int outH = Math.max(1, Math.min(maxHeight, Math.round(height * scale)));
        outSize[0] = outW;
        outSize[1] = outH;
        int[] pixels = new int[outW * outH];
        for (int y = 0; y < outH; y++) {
            int sy0 = y * height / outH;
            int sy1 = Math.max(sy0 + 1, Math.min(height, (y + 1) * height / outH));
            for (int x = 0; x < outW; x++) {
                int sx0 = x * width / outW;
                int sx1 = Math.max(sx0 + 1, Math.min(width, (x + 1) * width / outW));
                long sumGray = 0;
                int count = 0;
                for (int sy = sy0; sy < sy1; sy++) {
                    int row = sy * width;
                    for (int sx = sx0; sx < sx1; sx++) {
                        int i = row + sx;
                        int a = alpha[i] & 255;
                        int t = tones[i] & 255;
                        int gray = a == 0 ? 255 : (255 * (255 - a) + t * a + 127) / 255;
                        sumGray += gray;
                        count++;
                    }
                }
                int avg = count > 0 ? (int) ((sumGray + count / 2) / count) : 255;
                pixels[y * outW + x] = DotPattern.pixel(Math.max(0, Math.min(255, avg)), x, y);
            }
        }
        return pixels;
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }
    private static double wrapAngle(double angle) {
        double wrapped = Math.IEEEremainder(angle, 2 * Math.PI);
        return Math.abs(wrapped) < 1e-9 ? 0 : wrapped;
    }
}
