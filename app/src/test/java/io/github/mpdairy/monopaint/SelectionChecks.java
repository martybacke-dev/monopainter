package io.github.mpdairy.monopaint;

import java.util.Arrays;

public final class SelectionChecks {
    public static void main(String[] args) {
        liftAndMove(); unmovedPlacesNothing(); loopShape(); quarterTurn(); scaleHoldsCorner(); handles();
        deleteSelection(); fillSelection(); maskSelection(); fillPastedDoesNotMutateClipboard(); copyAndPaste(); multiPasteRepeatsTransform(); pasteAcrossPages(); clipboardPreview();
        importAsLayer(); importOntoLayer(); emptyLoop(); importedGrays();
        contoursRect(); contoursTriangle(); contoursIslands(); contoursTransformed();
        freestyleResizeAndLockToggle();
        System.out.println("Selection checks passed");
    }
    private static float[] box(float l, float t, float r, float b) { return new float[]{l, t, r, t, r, b, l, b}; }
    private static ToneDocument square() {
        ToneDocument doc = new ToneDocument(120, 100);
        doc.begin();
        for (int y = 20; y < 40; y++) for (int x = 30; x < 50; x++) doc.paintTone(x, y, 40 + x - 30);
        doc.finish();
        return doc;
    }
    private static void liftAndMove() {
        ToneDocument doc = square(); doc.addLayer(); doc.selectLayer(0);
        byte[] before = doc.snapshot();
        FloatingSelection piece = FloatingSelection.lift(doc, box(10, 10, 70, 60), 4);
        check(piece != null && piece.width == 20 && piece.height == 20, "Handles hug the lifted artwork");
        check(Arrays.equals(before, doc.snapshot()), "Lifting leaves the page untouched");
        piece.grab(FloatingSelection.MOVE);
        piece.drag(FloatingSelection.MOVE, 40, 30, 50.4f, 35.6f);
        check(piece.place(doc), "Moved piece is placed");
        check(doc.opacity(30, 20) == 0 && doc.opacity(39, 25) == 0, "Lifted area is cleared");
        check(doc.layerTone(40, 26) == 40 && doc.layerTone(59, 45) == 59 && doc.opacity(40, 26) == 255, "Moves by whole pixels exactly");
        check(doc.layerCount() == 2 && doc.activeLayer() == 0, "Stays on its layer");
        byte[] after = doc.snapshot();
        check(doc.undo() && Arrays.equals(before, doc.snapshot()), "One undo puts the piece back");
        check(doc.redo() && Arrays.equals(after, doc.snapshot()), "Redo moves it again");
    }
    private static void unmovedPlacesNothing() {
        ToneDocument doc = square();
        FloatingSelection piece = FloatingSelection.lift(doc, box(0, 0, 120, 100), 4);
        check(!piece.place(doc), "Unmoved piece changes nothing");
        int steps = 0; while (doc.undo()) steps++;
        check(steps == 1, "An unmoved piece adds no undo step");
    }
    private static void loopShape() {
        ToneDocument doc = square();
        // A triangle over the square's top-left half.
        FloatingSelection piece = FloatingSelection.lift(doc, new float[]{30, 20, 50, 20, 30, 40}, 3);
        piece.grab(FloatingSelection.MOVE); piece.drag(FloatingSelection.MOVE, 0, 0, 60, 0);
        piece.place(doc);
        check(doc.opacity(31, 21) == 0 && doc.opacity(48, 38) == 255, "Only pixels inside the loop lift");
        check(doc.opacity(91, 21) == 255 && doc.opacity(108, 38) == 0, "The loop's shape moves");
    }
    private static void quarterTurn() {
        ToneDocument doc = new ToneDocument(60, 60);
        doc.begin(); doc.paintTone(20, 20, 10); doc.paintTone(21, 20, 20); doc.paintTone(22, 20, 30);
        doc.paintTone(20, 21, 40); doc.paintTone(21, 21, 50); doc.paintTone(22, 21, 60); doc.finish();
        FloatingSelection piece = FloatingSelection.lift(doc, box(0, 0, 60, 60), 4);
        float[] knob = piece.knob(0, -1, 10, new float[]{0, 0, 60, 60});
        piece.grab(FloatingSelection.ROTATE);
        // A turn just short of a quarter settles on it.
        float cx = piece.centerX, cy = piece.centerY;
        piece.drag(FloatingSelection.ROTATE, cx, cy - 10, cx + 10, cy - 0.5f);
        piece.release();
        check(piece.angle == Math.PI / 2, "Turns snap to a quarter turn");
        float[] after = piece.knob(0, -1, 10, new float[]{0, 0, 60, 60});
        check(after[0] > piece.centerX + 5 && after[5] == 0, "The knob turns with the piece, staying where the pen left it");
        piece.place(doc);
        int[] expected = {40, 10, 50, 20, 60, 30};
        int found = 0;
        for (int y = 0; y < 60; y++) for (int x = 0; x < 60; x++) if (doc.opacity(x, y) != 0) {
            check(doc.opacity(x, y) == 255, "Quarter turns keep full coverage");
            check(doc.layerTone(x, y) == expected[found++], "Quarter turns keep every pixel");
        }
        check(found == 6, "Quarter turn moves no pixel twice");
    }
    private static void scaleHoldsCorner() {
        ToneDocument doc = square();
        FloatingSelection piece = FloatingSelection.lift(doc, box(0, 0, 120, 100), 4);
        float[] c = piece.corners();
        piece.grab(FloatingSelection.SCALE + 2);
        piece.drag(FloatingSelection.SCALE + 2, c[4], c[5], c[4] + 20, c[5] + 20);
        float[] after = piece.corners();
        check(Math.abs(piece.scale - 2) < 1e-4 && Math.abs(after[0] - c[0]) < 1e-3 && Math.abs(after[1] - c[1]) < 1e-3,
                "Scaling holds the opposite corner still");
        piece.place(doc);
        check(doc.opacity(30, 20) == 255 && doc.opacity(68, 58) == 255 && doc.opacity(71, 61) == 0, "Scaled piece covers twice the size");
    }
    private static void freestyleResizeAndLockToggle() {
        ToneDocument doc = square();
        FloatingSelection piece = FloatingSelection.lift(doc, box(0, 0, 120, 100), 4);
        check(piece != null && piece.isProportionLocked(), "Lasso selection defaults to locked proportion");

        // Unlock for freestyle X/Y stretching while holding opposite corner still.
        piece.toggleProportionLock();
        check(!piece.isProportionLocked(), "Unlocked to freestyle");
        float[] c = piece.corners();
        piece.grab(FloatingSelection.SCALE + 2);
        piece.drag(FloatingSelection.SCALE + 2, c[4], c[5], c[4] + 40, c[5] + 0);
        piece.release();
        float[] stretched = piece.corners();
        check(Math.abs(stretched[0] - c[0]) < 1e-2 && Math.abs(stretched[1] - c[1]) < 1e-2,
                "Freestyle resize holds opposite corner still");
        check(Math.abs(piece.scaleX - 3f) < 0.05f && Math.abs(piece.scaleY - 1f) < 0.05f,
                "Freestyle resize stretches X independently of Y");
        check(piece.place(doc), "Freestyle stretched piece places cleanly");
        check(doc.opacity(31, 21) == 255 && doc.opacity(88, 38) == 255 && doc.opacity(88, 42) == 0,
                "Placed freestyle selection matches stretched bounds");

        // Re-locking snaps back to uniform scale.
        ToneDocument doc2 = square();
        FloatingSelection piece2 = FloatingSelection.lift(doc2, box(0, 0, 120, 100), 4);
        piece2.toggleProportionLock();
        float[] c2 = piece2.corners();
        piece2.grab(FloatingSelection.SCALE + 2);
        piece2.drag(FloatingSelection.SCALE + 2, c2[4], c2[5], c2[4] + 60, c2[5]);
        piece2.release();
        piece2.toggleProportionLock();
        check(piece2.isProportionLocked() && Math.abs(piece2.scaleX - piece2.scaleY) < 1e-4f,
                "Re-locking snaps selection back to uniform scale");
    }
    private static void handles() {
        ToneDocument doc = square();
        FloatingSelection piece = FloatingSelection.lift(doc, box(0, 0, 120, 100), 4);
        piece.grab(FloatingSelection.SCALE + 2);
        piece.drag(FloatingSelection.SCALE + 2, 50, 40, 80, 70);
        piece.release();
        float[] knob = piece.knob(0, -1, 8, new float[]{0, 0, 120, 100});
        check(Math.abs(knob[0] - 55) < 1e-3 && Math.abs(knob[1] - 12) < 1e-3, "Knob stands above the top edge");
        check(piece.hit(55, 13, knob, 4) == FloatingSelection.ROTATE, "Knob turns");
        check(piece.hit(79, 69, knob, 4) == FloatingSelection.SCALE + 2, "Corner scales");
        check(piece.hit(55, 50, knob, 4) == FloatingSelection.MOVE, "Inside moves");
        check(piece.hit(5, 5, knob, 4) == FloatingSelection.NONE, "Outside finishes");
        FloatingSelection top = FloatingSelection.lift(square(), box(30, 20, 50, 23), 4);
        float[] flipped = top.knob(0, -1, 30, new float[]{0, 0, 120, 100});
        check(flipped[1] > 23 && flipped[0] == 40 && flipped[5] == 0, "Knob flips to the opposite edge when room exists there");
        FloatingSelection tight = FloatingSelection.lift(square(), box(30, 20, 50, 23), 4);
        float[] inside = tight.knob(0, -1, 30, new float[]{0, 15, 120, 30});
        check(inside[1] > 20 && inside[1] < 23 && inside[0] == 40 && inside[5] == 1, "Knob moves inside only when both opposite edges are off-screen");
        check(tight.knob(0, -1, 30, new float[]{0, -100, 120, 100})[5] == 1, "Once inside, the knob stays inside");
        // A turn that carries the knob off the screen leaves it under the pen until the pen lifts.
        FloatingSelection middle = FloatingSelection.lift(square(), box(0, 0, 120, 100), 4);
        float[] screen = {25, 0, 120, 100};
        check(middle.knob(0, -1, 8, screen)[5] == 0, "Knob starts outside where there is room");
        middle.grab(FloatingSelection.ROTATE);
        middle.drag(FloatingSelection.ROTATE, 40, 12, 32, 30);
        float[] turned = middle.knob(0, -1, 8, screen);
        check(turned[5] == 0 && turned[0] < 25, "Knob stays outside during a turn");
        middle.release();
        check(middle.knob(0, -1, 8, screen)[0] > middle.centerX, "Knob flips to opposite edge once the turn ends");
    }
    private static void maskSelection() {
        // 1. Unmoved Lasso selection: masks every selected pixel, leaves artwork untouched, single-step undo/redo.
        ToneDocument doc = square();
        byte[] beforeLayer = doc.snapshot();
        FloatingSelection piece = FloatingSelection.lift(doc, box(10, 10, 70, 60), 4);
        check(piece != null && piece.unmoved(), "Freshly lifted selection starts unmoved");
        check(piece.mask(doc), "Masking selection modifies the mask layer");
        check(doc.hasMask(), "Document now has masking fluid");
        check(Arrays.equals(beforeLayer, doc.snapshot()), "Masking an unmoved selection leaves artwork layer untouched");
        // Attempt to paint over the masked region: pixels inside [30..50, 20..40) must be shielded, outside must paint.
        int beforeInside = doc.compositeTone(40, 30);
        doc.begin();
        doc.paintTone(40, 30, 0);
        doc.paintTone(5, 5, 0);
        doc.finish();
        check(doc.compositeTone(40, 30) == beforeInside, "Masking fluid shields the selected region from painting");
        check(doc.compositeTone(5, 5) == 0, "Pixels outside the selection remain unmasked");
        check(doc.undo(), "Undo paint stroke");
        check(doc.undo() && !doc.hasMask(), "One undo removes the masking fluid applied from the selection");
        check(doc.redo() && doc.hasMask(), "Redo restores the masking fluid");

        // 2. Moved selection masks at its new transformed position while preserving existing mask pixels.
        ToneDocument doc2 = square();
        doc2.beginMask();
        doc2.paintTone(10, 10, 0);
        doc2.finish();
        FloatingSelection moved = FloatingSelection.lift(doc2, box(10, 10, 70, 60), 4);
        moved.grab(FloatingSelection.MOVE);
        moved.drag(FloatingSelection.MOVE, 40, 30, 70, 50);
        moved.release();
        check(moved.place(doc2) && moved.mask(doc2), "Placed and masked transformed selection");
        doc2.begin();
        doc2.paintTone(10, 10, 128);
        doc2.paintTone(70, 50, 128);
        doc2.paintTone(35, 25, 128);
        doc2.finish();
        check(doc2.opacity(10, 10) == 0, "Pre-existing masking fluid outside selection stays intact");
        check(doc2.compositeTone(70, 50) != 128, "Moved selection is masked at its new position");
        check(doc2.compositeTone(35, 25) == 128, "Old vacated position is not masked");
    }
    private static void deleteSelection() {
        ToneDocument doc = square();
        doc.addLayer(); doc.begin(); doc.paintTone(35, 25, 10); doc.finish();
        doc.selectLayer(0);
        byte[] before = doc.snapshot();
        FloatingSelection piece = FloatingSelection.lift(doc, box(10, 10, 70, 60), 4);
        float[] knob = piece.knob(0, -1, 10, new float[]{0, 0, 120, 100});
        float[] trash = piece.trash(knob, 20, new float[]{0, 0, 120, 100});
        check(trash != null && piece.hit(trash[0], trash[1], knob, trash, 6) == FloatingSelection.DELETE, "Trashcan hits DELETE");
        check(piece.delete(doc), "Delete clears lifted pixels");
        check(doc.opacity(35, 25) == 0 && doc.opacity(49, 39) == 0, "Active layer artwork inside lasso is deleted");
        doc.selectLayer(1);
        check(doc.opacity(35, 25) == 255, "Other layers are untouched");
        doc.selectLayer(0);
        check(doc.undo() && Arrays.equals(before, doc.snapshot()), "One undo restores deleted selection");
    }
    private static void copyAndPaste() {
        ToneDocument doc = square();
        byte[] before = doc.snapshot();
        FloatingSelection orig = FloatingSelection.lift(doc, box(10, 10, 70, 60), 4);
        float[] visible = {0, 0, 120, 100};
        float[] knob = orig.knob(0, -1, 10, visible);
        float[] trash = orig.trash(knob, 20, visible);
        float[] copy = orig.copy(knob, trash, 20, visible);
        float[] paste = orig.paste(knob, trash, copy, 20, visible);
        check(copy != null && orig.hit(copy[0], copy[1], knob, trash, copy, null, 6) == FloatingSelection.COPY, "Copy badge hits COPY");
        check(paste != null && orig.hit(paste[0], paste[1], knob, trash, copy, paste, 6) == FloatingSelection.PASTE, "Paste badge hits PASTE");
        check(Math.hypot(copy[0] - trash[0], copy[1] - trash[1]) >= 12, "Copy badge does not overlap Trash");
        check(Math.hypot(paste[0] - copy[0], paste[1] - copy[1]) >= 12, "Paste badge does not overlap Copy");

        SelectionClipboard clip = SelectionClipboard.copy(orig, doc);
        clip.onCommitted(orig, doc);
        orig.place(doc);
        // First paste lands at the preset offset (+15, +10) from the original center (40, 30).
        FloatingSelection p1 = clip.paste(doc, 15, 10, 60, 50);
        check(!p1.lifted && p1.cutBounds() == null, "Pasted selection cuts no hole");
        check(Math.abs(p1.centerX - 55) < 1e-3 && Math.abs(p1.centerY - 40) < 1e-3, "First paste lands at preset offset");
        check(p1.place(doc), "Pasting commits to the document");
        check(doc.layerTone(30, 20) == 40 && doc.layerTone(45, 30) == 40, "Original stays intact and copy is placed");
        check(doc.undo() && Arrays.equals(before, doc.snapshot()), "One undo removes the pasted copy");
    }
    private static void multiPasteRepeatsTransform() {
        ToneDocument doc = new ToneDocument(400, 400);
        doc.begin();
        for (int y = 40; y < 60; y++) for (int x = 40; x < 60; x++) doc.paintTone(x, y, 50);
        doc.finish();
        FloatingSelection orig = FloatingSelection.lift(doc, box(30, 30, 70, 70), 4);
        // Original center is (50, 50), scale 1, angle 0.
        SelectionClipboard clip = SelectionClipboard.copy(orig, doc);
        clip.onCommitted(orig, doc);
        orig.place(doc);

        // First paste arrives at preset offset (+20, +20) -> (70, 70).
        FloatingSelection p1 = clip.paste(doc, 20, 20, 200, 200);
        check(Math.abs(p1.centerX - 70) < 1e-3 && Math.abs(p1.centerY - 70) < 1e-3, "First paste uses preset offset");
        // User moves p1 to (110, 80) -> delta (+60, +30) from original (50, 50),
        // rotates by +30 degrees, and scales by 1.5x.
        p1.grab(FloatingSelection.MOVE);
        p1.drag(FloatingSelection.MOVE, 70, 70, 110, 80);
        p1.release();
        double turn = Math.toRadians(30);
        p1.grab(FloatingSelection.ROTATE);
        p1.drag(FloatingSelection.ROTATE, p1.centerX, p1.centerY - 20,
                p1.centerX + (float)(20 * Math.sin(turn)), p1.centerY - (float)(20 * Math.cos(turn)));
        p1.release();
        float[] c = p1.corners();
        float ax = c[0], ay = c[1], gx = c[4], gy = c[5];
        p1.grab(FloatingSelection.SCALE + 2);
        p1.drag(FloatingSelection.SCALE + 2, gx, gy, ax + (gx - ax) * 1.5f, ay + (gy - ay) * 1.5f);
        p1.release();
        float p1x = p1.centerX, p1y = p1.centerY, p1s = p1.scale;
        double p1a = p1.angle;
        float expectedDx = p1x - 50f, expectedDy = p1y - 50f;
        check(p1.modified(), "Dragging marks the pasted piece as modified");
        clip.onCommitted(p1, doc);
        p1.place(doc);

        // Second paste repeats the exact relative offset, rotation, and scale factor.
        FloatingSelection p2 = clip.paste(doc, 20, 20, 200, 200);
        check(Math.abs(p2.centerX - (p1x + expectedDx)) < 1e-2, "Second paste repeats X offset");
        check(Math.abs(p2.centerY - (p1y + expectedDy)) < 1e-2, "Second paste repeats Y offset");
        check(Math.abs(p2.scale - p1s * p1s) < 1e-2, "Second paste repeats scale ratio");
        check(Math.abs(p2.angle - 2 * p1a) < 1e-2, "Second paste repeats rotation delta");

        // Cancelling p2 leaves anchor at p1 so pasting again lands at the same p2 pose.
        clip.onCancelled(p2);
        FloatingSelection p2Retry = clip.paste(doc, 20, 20, 200, 200);
        check(Math.abs(p2Retry.centerX - p2.centerX) < 1e-3 && Math.abs(p2Retry.scale - p2.scale) < 1e-3,
                "Cancelling a floating paste preserves the step anchor");

        // Committing p2Retry without moving it, then pasting p3, continues the same step.
        clip.onCommitted(p2Retry, doc);
        p2Retry.place(doc);
        FloatingSelection p3 = clip.paste(doc, 20, 20, 200, 200);
        check(Math.abs(p3.centerX - (p2Retry.centerX + expectedDx)) < 1e-2, "Third paste repeats X offset");
        check(Math.abs(p3.centerY - (p2Retry.centerY + expectedDy)) < 1e-2, "Third paste repeats Y offset");
        check(Math.abs(p3.scale - p2Retry.scale * p1s) < 1e-2, "Third paste repeats scale ratio");
        check(Math.abs(p3.angle - 3 * p1a) < 1e-2, "Third paste repeats rotation delta");
    }
    private static void pasteAcrossPages() {
        ToneDocument page1 = square();
        ToneDocument page2 = new ToneDocument(120, 100);
        FloatingSelection orig = FloatingSelection.lift(page1, box(10, 10, 70, 60), 4);
        SelectionClipboard clip = SelectionClipboard.copy(orig, page1);
        clip.onCommitted(orig, page1);
        FloatingSelection onPage2 = clip.paste(page2, 15, 10, 80, 60);
        check(Math.abs(onPage2.centerX - 80) < 1e-3 && Math.abs(onPage2.centerY - 60) < 1e-3,
                "Pasting onto another page centers in the visible viewport");
        check(onPage2.place(page2) && page2.opacity(80, 60) == 255, "Pasted pixels appear on the new page");
    }
    private static void importAsLayer() {
        ToneDocument doc = square();
        byte[] before = doc.snapshot();
        byte[] tones = new byte[4 * 3], alpha = new byte[12];
        Arrays.fill(tones, (byte)0); Arrays.fill(alpha, (byte)255); alpha[0] = 0; tones[0] = (byte)255;
        FloatingSelection picture = FloatingSelection.imported(doc, 4, 3, tones, alpha, 0, true);
        check(picture.bounds()[0] == 58 && picture.bounds()[1] == 49 && picture.bounds()[2] == 62, "Pictures arrive centered on whole pixels");
        check(picture.place(doc) && doc.layerCount() == 2 && doc.activeLayer() == 1, "Picture is placed on a new layer");
        check(doc.layerTone(59, 49) == 0 && doc.opacity(58, 49) == 0, "Transparent picture pixels stay clear");
        check(doc.undo() && doc.layerCount() == 1 && Arrays.equals(before, doc.snapshot()), "One undo removes the new layer");
        byte[] wide = new byte[6];
        FloatingSelection turned = FloatingSelection.imported(doc, 3, 2, wide, new byte[6], Math.PI / 2, true);
        int[] b = turned.bounds();
        check(b[2] - b[0] == 2 && b[3] - b[1] == 3, "A turned picture stands upright on the turned screen");
    }
    private static void importOntoLayer() {
        ToneDocument doc = square();
        byte[] tones = new byte[4], alpha = new byte[4];
        Arrays.fill(alpha, (byte)128);
        FloatingSelection picture = FloatingSelection.imported(doc, 2, 2, tones, alpha, 0, false);
        check(picture.place(doc) && doc.layerCount() == 1, "Picture is placed onto the current layer");
        check(doc.opacity(60, 50) == 128 && doc.layerTone(60, 50) == 127, "Translucent picture pixels lie over bare paper");
        check(doc.layerTone(40, 30) == 50, "Artwork outside the picture stays");
    }
    private static void emptyLoop() {
        ToneDocument doc = square();
        check(FloatingSelection.lift(doc, box(80, 60, 110, 90), 4) == null, "A loop around nothing lifts nothing");
        check(FloatingSelection.lift(doc, new float[]{1, 1, 5, 5}, 2) == null, "A line is not a loop");
    }
    private static void importedGrays() {
        for (int tone = 0; tone < 256; tone++) {
            int exported = DotPattern.exportGray(tone);
            check(DotPattern.exportGray(DotPattern.importGray(exported)) == exported, "An exported gray imports as the tone it came from");
        }
        check(DotPattern.importGray(0) == 0 && DotPattern.importGray(255) == 255, "Black and white import unchanged");
    }
    private static boolean pointInPolygon(float[] poly, float x, float y) {
        int n = poly.length / 2;
        boolean inside = false;
        for (int i = 0, j = n - 1; i < n; j = i++) {
            float xi = poly[2 * i], yi = poly[2 * i + 1];
            float xj = poly[2 * j], yj = poly[2 * j + 1];
            if ((yi > y) != (yj > y) && x < (xj - xi) * (y - yi) / (yj - yi) + xi) inside = !inside;
        }
        return inside;
    }
    private static void contoursRect() {
        ToneDocument doc = square();
        FloatingSelection piece = FloatingSelection.lift(doc, box(10, 10, 70, 60), 4);
        float[][] loops = SelectionContour.trace(piece.alpha, piece.width, piece.height);
        check(loops.length == 1, "Opaque rectangle yields one contour loop");
        check(loops[0].length == 8, "Opaque rectangle simplifies to 4 corners");
        float[][] page = piece.contoursOnPage();
        check(page.length == 1 && page[0].length == 8, "Page contour preserves the 4 corners");
        for (int i = 0; i < 8; i += 2) {
            check(page[0][i] >= 29.9f && page[0][i] <= 50.1f, "Contour X stays on lifted rectangle bounds");
            check(page[0][i + 1] >= 19.9f && page[0][i + 1] <= 40.1f, "Contour Y stays on lifted rectangle bounds");
        }
    }
    private static void contoursTriangle() {
        ToneDocument doc = square();
        // Lift the top-left triangle (30,20)-(50,20)-(30,40).
        FloatingSelection piece = FloatingSelection.lift(doc, new float[]{30, 20, 50, 20, 30, 40}, 3);
        float[][] loops = SelectionContour.trace(piece.alpha, piece.width, piece.height);
        check(loops.length == 1, "Triangle yields one contour loop");
        check(pointInPolygon(loops[0], 3f, 3f), "Filled top-left corner lies inside contour");
        check(!pointInPolygon(loops[0], piece.width - 2f, piece.height - 2f), "Empty bottom-right corner lies outside contour");
    }
    private static void contoursIslands() {
        ToneDocument doc = new ToneDocument(120, 100);
        doc.begin();
        for (int y = 20; y < 35; y++) for (int x = 15; x < 30; x++) doc.paintTone(x, y, 20);
        for (int y = 20; y < 35; y++) for (int x = 60; x < 75; x++) doc.paintTone(x, y, 20);
        doc.finish();
        FloatingSelection piece = FloatingSelection.lift(doc, box(0, 0, 120, 100), 4);
        float[][] loops = SelectionContour.trace(piece.alpha, piece.width, piece.height);
        check(loops.length == 2, "Two separated shapes yield two contour loops");
    }
    private static void contoursTransformed() {
        ToneDocument doc = square();
        FloatingSelection piece = FloatingSelection.lift(doc, box(10, 10, 70, 60), 4);
        piece.grab(FloatingSelection.MOVE);
        piece.drag(FloatingSelection.MOVE, 40, 30, 60, 45);
        piece.release();
        float[] corners = piece.corners();
        float[] c = piece.contoursOnPage()[0];
        check(c.length == 8, "Moved rectangle keeps 4 corners");
        check(Math.abs(c[0] - corners[0]) < 1e-3 && Math.abs(c[1] - corners[1]) < 1e-3, "Moved contour aligns with piece");
        float[] cStart = piece.corners();
        piece.grab(FloatingSelection.SCALE + 2);
        piece.drag(FloatingSelection.SCALE + 2, cStart[4], cStart[5], cStart[4] + 20, cStart[5] + 20);
        piece.release();
        piece.grab(FloatingSelection.ROTATE);
        piece.drag(FloatingSelection.ROTATE, piece.centerX, piece.centerY - 20, piece.centerX + 20, piece.centerY);
        piece.release();
        float[] afterCorners = piece.corners();
        float[] afterContour = piece.contoursOnPage()[0];
        check(Math.abs(afterContour[0] - afterCorners[0]) < 1e-2 && Math.abs(afterContour[1] - afterCorners[1]) < 1e-2,
                "Scaled and rotated contour stays aligned with piece");
    }
    private static void fillSelection() {
        ToneDocument doc = new ToneDocument(120, 100);
        doc.begin();
        for (int y = 20; y < 30; y++) for (int x = 30; x < 40; x++) doc.paintTone(x, y, 40, x == 30 ? 128 : 255);
        doc.finish();
        byte[] before = doc.snapshot();
        FloatingSelection piece = FloatingSelection.lift(doc, new float[]{30, 20, 40, 20, 30, 30}, 3);
        check(!piece.fill(40), "Filling with the same shade is a no-op");
        check(piece.unmoved(), "No-op fill keeps unmoved state");
        check(piece.fill(180), "Filling with a new shade changes lifted pixels");
        check(!piece.unmoved(), "Recolored selection will commit even if not moved");
        check(!piece.modified(), "Fill alone does not mark transform as modified");
        check(Arrays.equals(before, doc.snapshot()), "Fill leaves document untouched while floating");
        check(piece.place(doc), "Placing a recolored unmoved selection commits the new shade");
        check(doc.layerTone(30, 21) == (180 * 128 + 255 * 127 + 127) / 255 && doc.opacity(30, 21) == 128,
                "Fill preserves partial alpha coverage");
        check(doc.layerTone(32, 22) == 180 && doc.opacity(32, 22) == 255, "Fill recolors opaque pixels inside the loop");
        check(doc.layerTone(38, 28) == 40 && doc.opacity(38, 28) == 255, "Pixels outside the loop stay untouched");
        check(doc.opacity(10, 10) == 0, "Empty space stays transparent");
        byte[] after = doc.snapshot();
        check(doc.undo() && Arrays.equals(before, doc.snapshot()), "One undo restores original tones");
        check(doc.redo() && Arrays.equals(after, doc.snapshot()), "Redo reapplies the filled selection");
    }
    private static void fillPastedDoesNotMutateClipboard() {
        ToneDocument doc = square();
        FloatingSelection lifted = FloatingSelection.lift(doc, box(10, 10, 70, 60), 4);
        SelectionClipboard clipboard = SelectionClipboard.copy(lifted, doc);
        FloatingSelection firstPaste = clipboard.paste(doc, 10, 10, 60, 50);
        check(firstPaste.fill(200), "Pasted selection can be filled");
        FloatingSelection secondPaste = clipboard.paste(doc, 10, 10, 60, 50);
        check((secondPaste.tones[0] & 255) == 40, "Filling a pasted selection does not alter clipboard pixels");
    }
    private static void clipboardPreview() {
        ToneDocument doc = square();
        FloatingSelection lifted = FloatingSelection.lift(doc, box(10, 10, 70, 60), 4);
        SelectionClipboard clipboard = SelectionClipboard.copy(lifted, doc);
        int[] outSize = new int[2];
        int[] pixels = clipboard.renderPreviewPixels(100, 60, outSize);
        check(outSize[0] > 0 && outSize[0] <= 100 && outSize[1] > 0 && outSize[1] <= 60,
                "Preview fits within requested bounds");
        check(pixels.length == outSize[0] * outSize[1], "Preview pixel array matches output dimensions");
        boolean hasInk = false;
        for (int p : pixels) {
            check(p == 0xffffffff || p == 0xff000000, "Preview pixels are calibrated binary e-ink dots");
            if (p == 0xff000000) hasInk = true;
        }
        check(hasInk, "Preview renders dark ink from copied selection");
    }
    private static void check(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
}
