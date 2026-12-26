package io.github.mpdairy.monopaint;

import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Locale;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;

/**
 * Minimal, zero-dependency, streaming PDF 1.4 writer for monochrome and grayscale pages.
 *
 * <p>Each page's image stream is compressed and written directly to the underlying
 * {@link OutputStream} using an indirect {@code /Length} object, keeping memory usage O(1)
 * regardless of page count (up to 200+ pages on e-ink tablets).
 */
final class StreamingPdfWriter implements AutoCloseable {
    /** Reference resolution used to size PDF page MediaBoxes (300 DPI -> 72 / 300 pt per pixel). */
    static final double POINTS_PER_PIXEL = 72.0 / 300.0;
    private static final int DEFLATE_LEVEL = 3;

    private final CountingOutputStream out;
    private final ArrayList<Long> offsets = new ArrayList<>();
    private final ArrayList<Integer> pageIds = new ArrayList<>();
    private boolean finished;

    StreamingPdfWriter(OutputStream target) throws IOException {
        this.out = new CountingOutputStream(new BufferedOutputStream(target, 32768));
        // Object 0 is the free head; objects 1 (Catalog) and 2 (Pages) are reserved and written at finish().
        offsets.add(0L);
        offsets.add(0L);
        offsets.add(0L);
        writeAscii("%PDF-1.4\n");
        // Four high-bit bytes tell PDF tools the file contains binary streams.
        out.write(new byte[]{'%', (byte)0xE2, (byte)0xE3, (byte)0xCF, (byte)0xD3, '\n'});
    }

    /**
     * Appends one 8-bit grayscale page ({@code width * height} bytes, row-major, 0 = black, 255 = white).
     */
    void addGrayPage(int width, int height, byte[] grayPixels) throws IOException {
        if (width <= 0 || height <= 0) throw new IllegalArgumentException("Invalid page size");
        if (grayPixels.length != width * height) throw new IllegalArgumentException("Grayscale buffer length mismatch");
        addImagePage(width, height, 8, grayPixels);
    }

    /**
     * Appends one 1-bit monochrome page ({@code ((width + 7) / 8) * height} bytes, row-major,
     * MSB first, 0 = black, 1 = white).
     */
    void addMonoPage(int width, int height, byte[] packedBits) throws IOException {
        if (width <= 0 || height <= 0) throw new IllegalArgumentException("Invalid page size");
        int rowBytes = (width + 7) / 8;
        if (packedBits.length != rowBytes * height) throw new IllegalArgumentException("Monochrome buffer length mismatch");
        addImagePage(width, height, 1, packedBits);
    }

    private void addImagePage(int width, int height, int bitsPerComponent, byte[] rawData) throws IOException {
        if (finished) throw new IllegalStateException("PDF already finished");

        int imgId = allocateObject();
        int lenId = allocateObject();
        int contentId = allocateObject();
        int pageId = allocateObject();

        // 1. Image XObject with indirect /Length so we can stream directly through Deflater.
        beginObject(imgId);
        writeAscii(String.format(Locale.ROOT,
                "<< /Type /XObject /Subtype /Image /Width %d /Height %d /ColorSpace /DeviceGray "
                        + "/BitsPerComponent %d /Filter /FlateDecode /Length %d 0 R >>\nstream\n",
                width, height, bitsPerComponent, lenId));
        long streamStart = out.count;
        Deflater deflater = new Deflater(DEFLATE_LEVEL);
        try {
            DeflaterOutputStream deflate = new DeflaterOutputStream(out, deflater, 16384);
            deflate.write(rawData);
            deflate.finish();
        } finally {
            deflater.end();
        }
        long streamLength = out.count - streamStart;
        writeAscii("\nendstream\nendobj\n");

        // 2. Indirect /Length object for the image stream.
        beginObject(lenId);
        writeAscii(streamLength + "\nendobj\n");

        // 3. Page content stream placing /Im0 across the full MediaBox.
        String pageW = formatPoints(width * POINTS_PER_PIXEL);
        String pageH = formatPoints(height * POINTS_PER_PIXEL);
        String content = "q " + pageW + " 0 0 " + pageH + " 0 0 cm /Im0 Do Q\n";
        byte[] contentBytes = content.getBytes(StandardCharsets.US_ASCII);
        beginObject(contentId);
        writeAscii("<< /Length " + contentBytes.length + " >>\nstream\n");
        out.write(contentBytes);
        writeAscii("endstream\nendobj\n");

        // 4. Page dictionary.
        beginObject(pageId);
        writeAscii(String.format(Locale.ROOT,
                "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 %s %s] "
                        + "/Resources << /XObject << /Im0 %d 0 R >> >> /Contents %d 0 R >>\nendobj\n",
                pageW, pageH, imgId, contentId));
        pageIds.add(pageId);
    }

    /** Writes the Catalog, Pages tree, cross-reference table, and trailer. */
    void finish() throws IOException {
        if (finished) return;
        if (pageIds.isEmpty()) throw new IllegalStateException("PDF must contain at least one page");
        finished = true;

        // Object 1: Catalog
        beginObject(1);
        writeAscii("<< /Type /Catalog /Pages 2 0 R >>\nendobj\n");

        // Object 2: Pages tree
        beginObject(2);
        StringBuilder kids = new StringBuilder();
        kids.append("<< /Type /Pages /Kids [");
        for (int i = 0; i < pageIds.size(); i++) {
            if (i > 0) kids.append(' ');
            kids.append(pageIds.get(i)).append(" 0 R");
        }
        kids.append("] /Count ").append(pageIds.size()).append(" >>\nendobj\n");
        writeAscii(kids.toString());

        // Cross-reference table
        long xrefOffset = out.count;
        int totalObjects = offsets.size();
        writeAscii("xref\n0 " + totalObjects + "\n");
        writeAscii("0000000000 65535 f \n");
        for (int i = 1; i < totalObjects; i++) {
            writeAscii(String.format(Locale.ROOT, "%010d 00000 n \n", offsets.get(i)));
        }

        // Trailer
        writeAscii(String.format(Locale.ROOT,
                "trailer\n<< /Size %d /Root 1 0 R >>\nstartxref\n%d\n%%%%EOF\n",
                totalObjects, xrefOffset));
        out.flush();
    }

    @Override
    public void close() throws IOException {
        if (!finished && !pageIds.isEmpty()) finish();
        out.flush();
    }

    private int allocateObject() {
        int id = offsets.size();
        offsets.add(0L);
        return id;
    }

    private void beginObject(int id) throws IOException {
        offsets.set(id, out.count);
        writeAscii(id + " 0 obj\n");
    }

    private void writeAscii(String s) throws IOException {
        out.write(s.getBytes(StandardCharsets.US_ASCII));
    }

    private static String formatPoints(double value) {
        return String.format(Locale.ROOT, "%.2f", value);
    }

    /** Packs opaque ARGB_8888 pixels (black or white) into 1-bit MSB-first rows (0 = black, 1 = white). */
    static byte[] packMonoBits(int[] argbPixels, int width, int height) {
        int rowBytes = (width + 7) / 8;
        byte[] packed = new byte[rowBytes * height];
        for (int y = 0; y < height; y++) {
            int srcRow = y * width;
            int dstRow = y * rowBytes;
            for (int x = 0; x < width; x++) {
                // Any pixel with luminance >= 128 becomes white (1), darker becomes black (0).
                if ((argbPixels[srcRow + x] & 0xFF) >= 128) {
                    packed[dstRow + (x >> 3)] |= (byte)(0x80 >>> (x & 7));
                }
            }
        }
        return packed;
    }

    /**
     * Extracts calibrated 8-bit grayscale tones from {@code page}, rotated by {@code rotation}
     * quarter-turns counter-clockwise (matching {@code PageOverview.turned}).
     */
    static byte[] extractCalibratedGray(ToneDocument page, int rotation) {
        int w = page.width, h = page.height;
        int rot = ((rotation % 4) + 4) % 4;
        int outW = (rot % 2 == 0) ? w : h;
        int outH = (rot % 2 == 0) ? h : w;
        byte[] gray = new byte[outW * outH];
        for (int dy = 0; dy < outH; dy++) {
            int row = dy * outW;
            for (int dx = 0; dx < outW; dx++) {
                int sx, sy;
                switch (rot) {
                    case 1:  sx = w - 1 - dy; sy = dx; break;
                    case 2:  sx = w - 1 - dx; sy = h - 1 - dy; break;
                    case 3:  sx = dy;         sy = h - 1 - dx; break;
                    default: sx = dx;         sy = dy; break;
                }
                int tone = page.compositeTone(sx, sy);
                gray[row + dx] = (byte)DotPattern.exportGray(tone);
            }
        }
        return gray;
    }

    private static final class CountingOutputStream extends OutputStream {
        private final OutputStream delegate;
        long count;

        CountingOutputStream(OutputStream delegate) {
            this.delegate = delegate;
        }

        @Override public void write(int b) throws IOException {
            delegate.write(b);
            count++;
        }

        @Override public void write(byte[] b, int off, int len) throws IOException {
            delegate.write(b, off, len);
            count += len;
        }

        @Override public void flush() throws IOException {
            delegate.flush();
        }
    }
}
