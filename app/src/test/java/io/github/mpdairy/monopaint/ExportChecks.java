package io.github.mpdairy.monopaint;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/** Host checks for {@link StreamingPdfWriter} and {@link ExportNaming}. */
public final class ExportChecks {
    public static void main(String[] args) throws Exception {
        checkNaming();
        checkEtaFormatting();
        checkMonoPacking();
        checkCalibratedGrayRotations();
        checkStreamingPdfStructure();
        System.out.println("PASS: ExportChecks");
    }

    private static void checkNaming() {
        check("sketch".equals(ExportNaming.stripExtension("sketch.png")), "strip .png");
        check("sketch".equals(ExportNaming.stripExtension("sketch.PDF")), "strip .PDF");
        check("sketch".equals(ExportNaming.stripExtension("  sketch.zip  ")), "strip .zip");
        check("sketch.v2".equals(ExportNaming.stripExtension("sketch.v2")), "keep non-export extension");

        check(ExportNaming.validBase("My Drawing"), "valid name");
        check(!ExportNaming.validBase(""), "empty invalid");
        check(!ExportNaming.validBase(".hidden"), "leading dot invalid");
        check(!ExportNaming.validBase("a/b"), "slash invalid");
        check(!ExportNaming.validBase("a\\b"), "backslash invalid");

        check("art001.png".equals(ExportNaming.numberedPng("art", 0)), "numbered png 1");
        check("art200.png".equals(ExportNaming.numberedPng("art", 199)), "numbered png 200");

        Set<String> existing = new HashSet<>(Arrays.asList("book.pdf", "book (1).pdf", "book (2).pdf"));
        check("fresh.pdf".equals(ExportNaming.uniqueFileName("fresh", ".pdf", existing::contains)), "unused name unchanged");
        check("book (3).pdf".equals(ExportNaming.uniqueFileName("book", ".pdf", existing::contains)), "increments conflict suffix");
    }

    private static void checkEtaFormatting() {
        check("".equals(ExportNaming.formatEta(1000, 0, 10)), "no eta before first page");
        check("".equals(ExportNaming.formatEta(1000, 10, 10)), "no eta when done");
        check("Less than 5s remaining".equals(ExportNaming.formatEta(3000, 5, 10)), "3s remaining");
        check("About 20s remaining".equals(ExportNaming.formatEta(5000, 2, 10)), "20s remaining");
        check("About 1m 30s remaining".equals(ExportNaming.formatEta(10000, 1, 10)), "90s remaining");
    }

    private static void checkMonoPacking() {
        // 10x2 image (rowBytes = 2): row 0 = [W, B, W, B, B, B, B, W,  W, B], row 1 = all black
        int W = 0xFFFFFFFF, B = 0xFF000000;
        int[] pixels = {
                W, B, W, B, B, B, B, W, W, B,
                B, B, B, B, B, B, B, B, B, B
        };
        byte[] packed = StreamingPdfWriter.packMonoBits(pixels, 10, 2);
        check(packed.length == 4, "10x2 mono should be 4 bytes, got " + packed.length);
        check((packed[0] & 0xFF) == 0b10100001, "row 0 byte 0 mismatch");
        check((packed[1] & 0xFF) == 0b10000000, "row 0 byte 1 mismatch");
        check(packed[2] == 0 && packed[3] == 0, "row 1 should be all black");
    }

    private static void checkCalibratedGrayRotations() {
        ToneDocument doc = new ToneDocument(3, 2);
        doc.begin();
        doc.paintTone(0, 0, 0);   // top-left black
        doc.paintTone(2, 0, 128); // top-right mid
        doc.paintTone(0, 1, 255); // bottom-left white
        doc.finish();

        int black = DotPattern.exportGray(0);
        int mid = DotPattern.exportGray(128);
        int white = DotPattern.exportGray(255);

        // Rotation 0: 3x2
        byte[] r0 = StreamingPdfWriter.extractCalibratedGray(doc, 0);
        check((r0[0] & 0xFF) == black, "r0 top-left");
        check((r0[2] & 0xFF) == mid, "r0 top-right");
        check((r0[3] & 0xFF) == white, "r0 bottom-left");

        // Rotation 1 (-90 CCW): 2x3; old top-right (2,0) becomes new top-left (0,0)
        byte[] r1 = StreamingPdfWriter.extractCalibratedGray(doc, 1);
        check(r1.length == 6, "r1 length");
        check((r1[0] & 0xFF) == mid, "r1 top-left should be old top-right");
        check((r1[2 * 2] & 0xFF) == black, "r1 bottom-left should be old top-left");

        // Rotation 2 (180): 3x2; old top-left (0,0) becomes new bottom-right (2,1)
        byte[] r2 = StreamingPdfWriter.extractCalibratedGray(doc, 2);
        check((r2[5] & 0xFF) == black, "r2 bottom-right should be old top-left");

        // Rotation 3 (+90 CW): 2x3; old bottom-left (0,1) becomes new top-left (0,0)
        byte[] r3 = StreamingPdfWriter.extractCalibratedGray(doc, 3);
        check((r3[0] & 0xFF) == white, "r3 top-left should be old bottom-left");
        check((r3[1] & 0xFF) == black, "r3 top-right should be old top-left");
    }

    private static void checkStreamingPdfStructure() throws Exception {
        ByteArrayOutputStream raw = new ByteArrayOutputStream();
        try (StreamingPdfWriter pdf = new StreamingPdfWriter(raw)) {
            byte[] gray = new byte[4 * 3];
            Arrays.fill(gray, (byte)200);
            pdf.addGrayPage(4, 3, gray);

            byte[] mono = new byte[2 * 4]; // 10x4 -> 2 bytes/row * 4 rows
            Arrays.fill(mono, (byte)0xAA);
            pdf.addMonoPage(10, 4, mono);
            pdf.finish();
        }
        byte[] bytes = raw.toByteArray();
        String text = new String(bytes, StandardCharsets.ISO_8859_1);
        check(text.startsWith("%PDF-1.4\n"), "PDF header");
        check(text.contains("/Type /Catalog /Pages 2 0 R"), "Catalog object");
        check(text.contains("/Type /Pages /Kids [6 0 R 10 0 R] /Count 2"), "Pages tree with 2 pages");
        check(text.contains("/BitsPerComponent 8"), "8-bit grayscale page");
        check(text.contains("/BitsPerComponent 1"), "1-bit monochrome page");
        check(text.contains("xref\n0 11\n"), "xref table covers 11 entries (0..10)");
        check(text.endsWith("%%EOF\n"), "EOF marker");

        // Verify startxref actually points to "xref\n" at the exact byte offset.
        int startXrefIdx = text.lastIndexOf("startxref\n");
        check(startXrefIdx > 0, "startxref present");
        int endLine = text.indexOf('\n', startXrefIdx + 10);
        int xrefOffset = Integer.parseInt(text.substring(startXrefIdx + 10, endLine).trim());
        check("xref\n".equals(text.substring(xrefOffset, xrefOffset + 5)),
                "startxref offset " + xrefOffset + " must point to xref");

        // Verify every object's xref offset points to "<id> 0 obj\n".
        int lineStart = text.indexOf('\n', text.indexOf('\n', xrefOffset) + 1) + 1;
        // Skip entry 0 (free entry)
        lineStart = text.indexOf('\n', lineStart) + 1;
        for (int id = 1; id <= 10; id++) {
            int offset = Integer.parseInt(text.substring(lineStart, lineStart + 10));
            String expectedHeader = id + " 0 obj\n";
            check(text.startsWith(expectedHeader, offset),
                    "Object " + id + " offset " + offset + " should start with " + expectedHeader.trim());
            lineStart = text.indexOf('\n', lineStart) + 1;
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
