package io.github.mpdairy.monopaint;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.Arrays;

/** Host checks for PaperTexture generation, brush interaction, locking, and TSM5 persistence. */
final class PaperTextureChecks {
    public static void main(String[] args) throws Exception {
        tilesAreDeterministicAndBounded();
        noneIsIdentity();
        pressureFillsValleys();
        lockingAndBlankDetection();
        tsm5RoundTripAndBackwardCompat();
        bookMultiPageIndependence();
        System.out.println("Paper texture checks passed");
    }

    private static void tilesAreDeterministicAndBounded() {
        for (PaperTexture.Type type : PaperTexture.Type.values()) {
            byte[] a = PaperTexture.tile(type);
            byte[] b = PaperTexture.tile(type);
            check(a.length == PaperTexture.TILE * PaperTexture.TILE, "Tile size");
            check(Arrays.equals(a, b), "Deterministic tile for " + type);
            if (type != PaperTexture.Type.NONE) {
                int min = 255, max = 0;
                for (byte v : a) { int u = v & 255; if (u < min) min = u; if (u > max) max = u; }
                check(min == 0 && max == 255, "Full dynamic range for " + type);
            }
        }
        // Seamless wrap across negative and large coordinates.
        PaperTexture.Config canvas = new PaperTexture.Config(PaperTexture.Type.CANVAS, 70, 100);
        check(canvas.height(0, 0) == canvas.height(PaperTexture.TILE, PaperTexture.TILE), "Positive tile wrap");
        check(canvas.height(10, 20) == canvas.height(10 - PaperTexture.TILE, 20 - PaperTexture.TILE), "Negative tile wrap");
    }

    private static void noneIsIdentity() {
        PaperTexture.Config none = PaperTexture.Config.NONE;
        check(!none.isActive(), "NONE is inactive");
        check(none.contact(17, 29, 0.1f) == 1f, "NONE contact is 1");
        check(none.modulate(200, 17, 29, 0.1f) == 200, "NONE modulate is identity");
    }

    private static void pressureFillsValleys() {
        PaperTexture.Config rough = new PaperTexture.Config(PaperTexture.Type.ROUGH_PAPER, 90, 100);
        int valleyX = -1, valleyY = -1, peakX = -1, peakY = -1;
        for (int y = 0; y < PaperTexture.TILE && (valleyX < 0 || peakX < 0); y++) {
            for (int x = 0; x < PaperTexture.TILE; x++) {
                float h = rough.height(x, y);
                if (valleyX < 0 && h < 0.05f) { valleyX = x; valleyY = y; }
                if (peakX < 0 && h > 0.95f) { peakX = x; peakY = y; }
            }
        }
        check(valleyX >= 0 && peakX >= 0, "Found peak and valley");
        float lightPeak = rough.contact(peakX, peakY, 0.05f);
        float lightValley = rough.contact(valleyX, valleyY, 0.05f);
        float heavyValley = rough.contact(valleyX, valleyY, 1.0f);
        check(lightPeak > lightValley + 0.3f, "Light pressure catches peak more than valley");
        check(heavyValley > lightValley + 0.3f, "Firm pressure fills valley more than light pressure");
    }

    private static void lockingAndBlankDetection() {
        ToneDocument doc = new ToneDocument(64, 64);
        check(doc.isBlank(), "New document is blank");
        PaperTexture.Config cold = new PaperTexture.Config(PaperTexture.Type.COLD_PRESS, 65, 110);
        doc.setPaperTexture(cold);
        check(doc.paperTexture().equals(cold), "Texture set on blank document");
        // Still blank, so can change again.
        PaperTexture.Config canvas = new PaperTexture.Config(PaperTexture.Type.CANVAS, 75, 100);
        doc.setPaperTexture(canvas);
        check(doc.paperTexture().equals(canvas), "Texture changed again while blank");

        // Draw a mark: page is no longer blank and texture locks.
        doc.begin();
        doc.paintTone(10, 10, 50);
        doc.finish();
        check(!doc.isBlank(), "Marked document is not blank");
        boolean rejected = false;
        try { doc.setPaperTexture(cold); }
        catch (IllegalStateException expected) { rejected = true; }
        check(rejected, "Changing texture rejected after mark");

        // Undo back to blank unlocks it again.
        check(doc.undo(), "Undo mark");
        check(doc.isBlank(), "Undone document is blank again");
        doc.setPaperTexture(cold);
        check(doc.paperTexture().equals(cold), "Texture changeable after undo to blank");
    }

    private static void tsm5RoundTripAndBackwardCompat() throws Exception {
        // Untextured page keeps writing TSM3 (no TSM5 header).
        ToneDocument plain = new ToneDocument(32, 32);
        ByteArrayOutputStream plainOut = new ByteArrayOutputStream();
        DocumentCodec.write(plainOut, plain.layerSnapshot());
        byte[] plainBytes = plainOut.toByteArray();
        check(plainBytes[0] == 'T' && plainBytes[1] == 'S' && plainBytes[2] == 'M' && plainBytes[3] == '3',
                "Untextured page writes TSM3");

        // Textured page writes TSM5 and round-trips with masking fluid too.
        ToneDocument textured = new ToneDocument(32, 32);
        PaperTexture.Config laid = new PaperTexture.Config(PaperTexture.Type.LAID, 80, 125);
        textured.setPaperTexture(laid);
        textured.begin(); textured.paintTone(5, 5, 100); textured.finish();
        textured.paintMaskingFluid(true);
        textured.begin(); textured.paintTone(8, 8, 0); textured.finish();
        textured.paintMaskingFluid(false);

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        DocumentCodec.write(out, textured.layerSnapshot());
        byte[] bytes = out.toByteArray();
        check(bytes[0] == 'T' && bytes[1] == 'S' && bytes[2] == 'M' && bytes[3] == '5',
                "Textured page writes TSM5");
        ToneDocument restored = DocumentCodec.read(new ByteArrayInputStream(bytes));
        check(restored.paperTexture().equals(laid), "TSM5 texture round-tripped");
        check(restored.hasMask(), "TSM5 mask round-tripped");
        check(restored.tone(5, 5) == 100, "TSM5 pixel round-tripped");
    }

    private static void bookMultiPageIndependence() throws Exception {
        ToneDocument p1 = new ToneDocument(32, 32);
        PaperTexture.Config canvas = new PaperTexture.Config(PaperTexture.Type.CANVAS, 70, 100);
        p1.setPaperTexture(canvas);
        p1.begin(); p1.paintTone(4, 4, 20); p1.finish();

        DrawingBook book = new DrawingBook(p1);
        book.addPage();
        PaperTexture.Config rough = new PaperTexture.Config(PaperTexture.Type.ROUGH_PAPER, 85, 150);
        book.current().setPaperTexture(rough);
        book.current().begin(); book.current().paintTone(6, 6, 40); book.current().finish();

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        BookCodec.write(out, book.snapshot());
        DrawingBook loaded = BookCodec.read(new ByteArrayInputStream(out.toByteArray()));
        check(loaded.index() == 1 && loaded.current().paperTexture().equals(rough), "Page 2 kept Rough texture");
        loaded.select(0);
        check(loaded.current().paperTexture().equals(canvas), "Page 1 kept Canvas texture");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
