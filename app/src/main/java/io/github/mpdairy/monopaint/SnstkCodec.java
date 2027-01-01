package io.github.mpdairy.monopaint;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * Pure-Java reader and writer for Supernote {@code .snstk} sticker pack archives.
 *
 * <p>Each {@code .snstk} file is a ZIP archive of {@code <Name>.sticker} entries using Supernote's
 * {@code stckSN_FILE_VER_20260016} container: {@code FILE_FEATURE}, {@code STICKERBITMAP}
 * ({@code RATTA_RLE} compressed 96x96 preview bitmap), {@code STICKERTRAILS} (pen stroke records),
 * {@code STICKERRECT}, and a trailing footer + 4-byte little-endian footer offset.</p>
 */
final class SnstkCodec {
    private static final String MAGIC = "stckSN_FILE_VER_20260016";
    private static final int STICKER_SIZE = 96;
    private static final Pattern TAG_PATTERN = Pattern.compile("<([^:>]+):([^>]*)>");

    // RATTA_RLE color codes
    private static final int RLE_BLACK = 0x61;
    private static final int RLE_TRANSPARENT = 0x62;
    private static final int RLE_DARK_GRAY = 0x63;
    private static final int RLE_GRAY = 0x64;
    private static final int RLE_WHITE = 0x65;
    private static final int RLE_MARKER_BLACK = 0x66;
    private static final int RLE_MARKER_DARK = 0x67;
    private static final int RLE_MARKER_GRAY = 0x68;

    static final class StickerEntry {
        final String name;
        final CustomShape.Raster raster;

        StickerEntry(String name, CustomShape.Raster raster) {
            this.name = name;
            this.raster = raster;
        }
    }

    private SnstkCodec() { }

    /** Decodes all {@code .sticker} entries from a Supernote {@code .snstk} ZIP stream. */
    static List<StickerEntry> decode(InputStream in) throws IOException {
        List<StickerEntry> out = new ArrayList<>();
        ZipInputStream zis = new ZipInputStream(in);
        ZipEntry entry;
        byte[] buf = new byte[8192];
        while ((entry = zis.getNextEntry()) != null) {
            if (entry.isDirectory()) continue;
            String entryName = entry.getName();
            if (!entryName.toLowerCase(java.util.Locale.ROOT).endsWith(".sticker")) continue;
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            int n;
            while ((n = zis.read(buf)) > 0) baos.write(buf, 0, n);
            String baseName = entryName;
            int slash = Math.max(baseName.lastIndexOf('/'), baseName.lastIndexOf('\\'));
            if (slash >= 0) baseName = baseName.substring(slash + 1);
            if (baseName.toLowerCase(java.util.Locale.ROOT).endsWith(".sticker")) {
                baseName = baseName.substring(0, baseName.length() - 8);
            }
            CustomShape.Raster raster = decodeSticker(baos.toByteArray());
            if (raster != null) {
                out.add(new StickerEntry(baseName.trim().isEmpty() ? "Sticker" : baseName.trim(), raster));
            }
        }
        return out;
    }

    /**
     * Decodes a single Supernote {@code .sticker} binary payload.
     * Prefers the high-resolution {@code STICKERTRAILS} vector stroke records (rendered at up to
     * 512px) when present and valid, falling back seamlessly to the 96x96 {@code STICKERBITMAP}.
     */
    static CustomShape.Raster decodeSticker(byte[] data) {
        if (data == null || data.length < 32) return null;
        int footerOff = readLeInt(data, data.length - 4);
        if (footerOff < 24 || footerOff + 4 > data.length - 4) return null;
        int footerLen = readLeInt(data, footerOff);
        if (footerLen <= 0 || footerOff + 4 + footerLen > data.length - 4) return null;
        String footer = new String(data, footerOff + 4, footerLen, StandardCharsets.UTF_8);
        Map<String, String> tags = parseTags(footer);

        CustomShape.Raster bitmapRaster = decodeStickerBitmap(data, tags);

        int trailsOff = parseInt(tags.get("STICKERTRAILS"), -1);
        if (trailsOff >= 24 && trailsOff + 4 <= data.length - 4) {
            CustomShape.Raster trailsRaster = decodeStickerTrails(data, trailsOff, bitmapRaster);
            if (trailsRaster != null) return trailsRaster;
        }
        return bitmapRaster;
    }

    private static CustomShape.Raster decodeStickerBitmap(byte[] data, Map<String, String> tags) {
        int bmpOff = parseInt(tags.get("STICKERBITMAP"), -1);
        int rectOff = parseInt(tags.get("STICKERRECT"), -1);
        if (bmpOff < 24 || bmpOff + 4 > data.length - 4) return null;

        int w = STICKER_SIZE, h = STICKER_SIZE;
        if (rectOff >= 24 && rectOff + 4 <= data.length - 4) {
            int rectLen = readLeInt(data, rectOff);
            if (rectLen > 0 && rectOff + 4 + rectLen <= data.length - 4) {
                String rectStr = new String(data, rectOff + 4, rectLen, StandardCharsets.UTF_8).trim();
                String[] parts = rectStr.split(",");
                if (parts.length == 4) {
                    int x0 = parseInt(parts[0], 0), y0 = parseInt(parts[1], 0);
                    int x1 = parseInt(parts[2], STICKER_SIZE), y1 = parseInt(parts[3], STICKER_SIZE);
                    if (x1 > x0 && y1 > y0 && (x1 - x0) <= 2048 && (y1 - y0) <= 2048) {
                        w = x1 - x0;
                        h = y1 - y0;
                    }
                }
            }
        }

        int bmpLen = readLeInt(data, bmpOff);
        if (bmpLen <= 0 || bmpOff + 4 + bmpLen > data.length - 4) return null;
        int total = w * h;
        byte[] rle = decodeRattaRle(data, bmpOff + 4, bmpLen, total);
        byte[] tones = new byte[total];
        byte[] alpha = new byte[total];
        for (int i = 0; i < total; i++) {
            int code = rle[i] & 0xFF;
            if (code == RLE_TRANSPARENT) {
                tones[i] = (byte) 255;
                alpha[i] = 0;
            } else {
                alpha[i] = (byte) 255;
                tones[i] = (byte) rleCodeToTone(code);
            }
        }
        return CustomShape.cropToOpaque(new CustomShape.Raster(w, h, tones, alpha, true));
    }

    private static final class TrailStroke {
        final int[] xs, ys;
        final int tone;
        final float radiusEmr;
        TrailStroke(int[] xs, int[] ys, int tone, float radiusEmr) {
            this.xs = xs;
            this.ys = ys;
            this.tone = tone;
            this.radiusEmr = radiusEmr;
        }
    }

    /**
     * Parses Supernote {@code STICKERTRAILS} EMR stroke records and renders them into a crisp
     * anti-aliased high-resolution raster (up to 512px) for high-precision vector tracing.
     */
    private static CustomShape.Raster decodeStickerTrails(byte[] data, int trailsOff,
                                                          CustomShape.Raster referenceBitmap) {
        int blockLen = readLeInt(data, trailsOff);
        int pos = trailsOff + 4;
        int end = pos + blockLen;
        if (blockLen < 8 || end > data.length - 4) return null;

        int strokeCount = readLeInt(data, pos);
        pos += 4;
        if (strokeCount <= 0 || strokeCount > 50000) return null;

        List<TrailStroke> strokes = new ArrayList<>(Math.min(strokeCount, 1024));
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE;
        float maxRadius = 0f;

        for (int s = 0; s < strokeCount; s++) {
            if (pos + 4 > end) break;
            int strokeLen = readLeInt(data, pos);
            pos += 4;
            if (strokeLen <= 0 || pos + strokeLen > end) break;
            int sStart = pos;
            pos += strokeLen;

            TrailStroke ts = parseSingleTrailStroke(data, sStart, strokeLen);
            if (ts == null) continue;
            strokes.add(ts);
            if (ts.radiusEmr > maxRadius) maxRadius = ts.radiusEmr;
            for (int i = 0; i < ts.xs.length; i++) {
                int x = ts.xs[i], y = ts.ys[i];
                if (x < minX) minX = x;
                if (x > maxX) maxX = x;
                if (y < minY) minY = y;
                if (y > maxY) maxY = y;
            }
        }
        if (strokes.isEmpty()) return null;

        float padEmr = Math.max(8f, maxRadius * 1.5f);
        float spanX = (maxX - minX) + padEmr * 2f;
        float spanY = (maxY - minY) + padEmr * 2f;
        if (spanX < 120f && spanY < 120f && referenceBitmap != null) {
            return null; // Not higher resolution than STICKERBITMAP
        }

        final int targetMax = 512;
        float scale = targetMax / Math.max(spanX, spanY);
        int w = Math.max(16, Math.min(targetMax, Math.round(spanX * scale)));
        int h = Math.max(16, Math.min(targetMax, Math.round(spanY * scale)));

        // Sanity-check aspect ratio against STICKERBITMAP if available.
        if (referenceBitmap != null && referenceBitmap.width > 4 && referenceBitmap.height > 4) {
            float refAsp = (float) referenceBitmap.width / referenceBitmap.height;
            float trAsp = (float) w / h;
            if (trAsp / refAsp > 2.2f || refAsp / trAsp > 2.2f) return null;
        }

        byte[] tones = new byte[w * h];
        byte[] alpha = new byte[w * h];
        Arrays.fill(tones, (byte) 255);

        float ox = minX - padEmr;
        float oy = minY - padEmr;
        for (TrailStroke ts : strokes) {
            float r = Math.max(1.1f, ts.radiusEmr * scale);
            int n = ts.xs.length;
            if (n == 1) {
                paintCapsule(tones, alpha, w, h,
                        (ts.xs[0] - ox) * scale, (ts.ys[0] - oy) * scale,
                        (ts.xs[0] - ox) * scale, (ts.ys[0] - oy) * scale, r, ts.tone);
            } else {
                for (int i = 0; i < n - 1; i++) {
                    paintCapsule(tones, alpha, w, h,
                            (ts.xs[i] - ox) * scale, (ts.ys[i] - oy) * scale,
                            (ts.xs[i + 1] - ox) * scale, (ts.ys[i + 1] - oy) * scale, r, ts.tone);
                }
            }
        }
        return CustomShape.cropToOpaque(new CustomShape.Raster(w, h, tones, alpha, true));
    }

    private static TrailStroke parseSingleTrailStroke(byte[] data, int off, int len) {
        if (len < 240) return null;
        int penColor = readLeInt(data, off + 4);
        int thickness = readLeInt(data, off + 8);
        int tone = penColorToTone(penColor);
        float radiusEmr = Math.max(4f, Math.min(200f, (thickness > 0 ? thickness : 120) * 0.085f));

        // Standard SN_FILE_VER_20260016 point-count offset is 212; also probe nearby aligned offsets.
        int ptsOff = findTrailPointsOffset(data, off, len);
        if (ptsOff < 0) return null;

        int n = readLeInt(data, off + ptsOff);
        if (n <= 0 || n > 100000) return null;
        int[] xs = new int[n];
        int[] ys = new int[n];
        int p = off + ptsOff + 4;
        for (int i = 0; i < n; i++) {
            xs[i] = readLeInt(data, p);
            ys[i] = readLeInt(data, p + 4);
            p += 8;
        }
        return new TrailStroke(xs, ys, tone, radiusEmr);
    }

    /**
     * Locates the EMR points array inside a stroke record by verifying the 4 consecutive length-prefixed
     * arrays: {@code n} points (8B each), {@code n} pressures (2B), {@code n} timestamps (4B), {@code n} flags (1B).
     */
    private static int findTrailPointsOffset(byte[] data, int off, int len) {
        if (matchesTrailArrays(data, off, len, 212)) return 212;
        for (int cand = 160; cand <= Math.min(280, len - 24); cand += 4) {
            if (cand != 212 && matchesTrailArrays(data, off, len, cand)) return cand;
        }
        return -1;
    }

    private static boolean matchesTrailArrays(byte[] data, int off, int len, int cand) {
        if (cand < 0 || cand + 16 > len) return false;
        int n = readLeInt(data, off + cand);
        if (n <= 0 || n > 100000) return false;
        long pOff = cand + 4L + (long) n * 8L;
        long tOff = pOff + 4L + (long) n * 2L;
        long fOff = tOff + 4L + (long) n * 4L;
        long endOff = fOff + 4L + n;
        if (endOff > len) return false;
        return readLeInt(data, off + (int) pOff) == n
                && readLeInt(data, off + (int) tOff) == n
                && readLeInt(data, off + (int) fOff) == n;
    }

    private static int penColorToTone(int penColor) {
        if (penColor <= 40) return 0;
        if (penColor <= 175) return 136;
        if (penColor <= 225) return 196;
        return 255;
    }

    /** Renders an anti-aliased capsule segment into {@code (tones, alpha)}. */
    private static void paintCapsule(byte[] tones, byte[] alpha, int w, int h,
                                     float x0, float y0, float x1, float y1, float r, int tone) {
        int left = Math.max(0, (int) Math.floor(Math.min(x0, x1) - r - 1f));
        int right = Math.min(w - 1, (int) Math.ceil(Math.max(x0, x1) + r + 1f));
        int top = Math.max(0, (int) Math.floor(Math.min(y0, y1) - r - 1f));
        int bottom = Math.min(h - 1, (int) Math.ceil(Math.max(y0, y1) + r + 1f));
        float dx = x1 - x0, dy = y1 - y0;
        float lenSq = dx * dx + dy * dy;

        for (int y = top; y <= bottom; y++) {
            float py = y + 0.5f;
            int row = y * w;
            for (int x = left; x <= right; x++) {
                float px = x + 0.5f;
                float dist;
                if (lenSq < 1e-6f) {
                    dist = (float) Math.hypot(px - x0, py - y0);
                } else {
                    float t = Math.max(0f, Math.min(1f, ((px - x0) * dx + (py - y0) * dy) / lenSq));
                    dist = (float) Math.hypot(px - (x0 + t * dx), py - (y0 + t * dy));
                }
                float cov = Math.max(0f, Math.min(1f, r + 0.5f - dist));
                if (cov <= 0f) continue;
                int a = Math.round(cov * 255f);
                int idx = row + x;
                int prevA = alpha[idx] & 0xFF;
                if (a >= prevA) {
                    alpha[idx] = (byte) a;
                    tones[idx] = (byte) tone;
                }
            }
        }
    }

    /** Encodes a list of stickers into a Supernote {@code .snstk} ZIP archive. */
    static void encode(List<StickerEntry> stickers, OutputStream out) throws IOException {
        ZipOutputStream zos = new ZipOutputStream(out);
        Map<String, Integer> usedNames = new HashMap<>();
        for (StickerEntry entry : stickers) {
            if (entry == null || entry.raster == null) continue;
            String safe = sanitizeFilename(entry.name);
            int dup = usedNames.getOrDefault(safe.toLowerCase(java.util.Locale.ROOT), 0);
            usedNames.put(safe.toLowerCase(java.util.Locale.ROOT), dup + 1);
            String fileName = (dup == 0 ? safe : safe + " " + (dup + 1)) + ".sticker";
            byte[] payload = encodeSticker(entry.raster);
            zos.putNextEntry(new ZipEntry(fileName));
            zos.write(payload);
            zos.closeEntry();
        }
        zos.finish();
    }

    /**
     * Encodes a single raster into a 96x96 Supernote {@code .sticker} binary file with both
     * {@code STICKERBITMAP} (RATTA_RLE) and {@code STICKERTRAILS} (horizontal ink-run strokes).
     */
    static byte[] encodeSticker(CustomShape.Raster raster) throws IOException {
        byte[] grid = fitTo96RleGrid(raster);
        byte[] bitmapRle = encodeRattaRle(grid);
        byte[] trails = buildTrailsFrom96Grid(grid);

        String fileId = "F" + UUID.randomUUID().toString().replace("-", "").substring(0, 32);
        String featureStr = "<FILE_TYPE:STICKER><APPLY_EQUIPMENT:N5><FILE_PARSE_TYPE:0>"
                + "<RATTA_ETMD:0><FILE_ID:" + fileId + "><ANTIALIASING_CONVERT:2>";
        byte[] featureBytes = featureStr.getBytes(StandardCharsets.UTF_8);
        byte[] rectBytes = "0,0,96,96".getBytes(StandardCharsets.UTF_8);

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(MAGIC.getBytes(StandardCharsets.US_ASCII));

        int featureOff = out.size();
        writeBlock(out, featureBytes);

        int bitmapOff = out.size();
        writeBlock(out, bitmapRle);

        int trailsOff = out.size();
        writeBlock(out, trails);

        int rectOff = out.size();
        writeBlock(out, rectBytes);

        int footerOff = out.size();
        String footer = "<FILE_FEATURE:" + featureOff + ">"
                + "<STICKERBITMAP:" + bitmapOff + ">"
                + "<STICKERRECT:" + rectOff + ">"
                + "<STICKERROTATION:1000>"
                + "<STICKERTRAILS:" + trailsOff + ">";
        writeBlock(out, footer.getBytes(StandardCharsets.UTF_8));
        writeLeInt(out, footerOff);
        return out.toByteArray();
    }

    /** Decodes Supernote RATTA_RLE bytes into {@code expectedPixels} color-code bytes. */
    static byte[] decodeRattaRle(byte[] src, int offset, int length, int expectedPixels) {
        byte[] out = new byte[expectedPixels];
        Arrays.fill(out, (byte) RLE_TRANSPARENT);
        int pos = offset, end = offset + length, dst = 0;
        while (pos + 1 < end && dst < expectedPixels) {
            int color = src[pos] & 0xFF;
            int len = src[pos + 1] & 0xFF;
            pos += 2;
            int run;
            if (len == 0xFF) {
                run = 0x4000;
            } else if ((len & 0x80) != 0) {
                if (pos + 1 < end && (src[pos] & 0xFF) == color) {
                    int lo = src[pos + 1] & 0xFF;
                    pos += 2;
                    run = (((len & 0x7F) << 7) | (lo & 0x7F)) + 1;
                } else {
                    run = ((len & 0x7F) << 7) + 1;
                }
            } else {
                run = len + 1;
            }
            int count = Math.min(run, expectedPixels - dst);
            Arrays.fill(out, dst, dst + count, (byte) color);
            dst += count;
        }
        return out;
    }

    /** Encodes a pixel grid of RATTA_RLE color codes using standard 2-byte runs (up to 128 per run). */
    static byte[] encodeRattaRle(byte[] grid) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(grid.length / 4 + 16);
        int i = 0, n = grid.length;
        while (i < n) {
            byte color = grid[i];
            int run = 1;
            while (i + run < n && grid[i + run] == color && run < 128) {
                run++;
            }
            out.write(color & 0xFF);
            out.write((run - 1) & 0x7F);
            i += run;
        }
        return out.toByteArray();
    }

    private static int rleCodeToTone(int code) {
        switch (code) {
            case RLE_BLACK:
            case RLE_MARKER_BLACK:
                return 0;
            case RLE_DARK_GRAY:
            case RLE_MARKER_DARK:
                return 136;
            case RLE_GRAY:
            case RLE_MARKER_GRAY:
                return 196;
            case RLE_WHITE:
                return 255;
            default:
                return Math.max(0, Math.min(255, code));
        }
    }

    private static byte toneToRleCode(int tone) {
        if (tone < 80) return (byte) RLE_BLACK;
        if (tone < 165) return (byte) RLE_DARK_GRAY;
        if (tone < 230) return (byte) RLE_GRAY;
        return (byte) RLE_WHITE;
    }

    /** Fits {@code raster} with 6px margin centered inside a 96x96 RATTA_RLE color grid. */
    private static byte[] fitTo96RleGrid(CustomShape.Raster raster) {
        byte[] grid = new byte[STICKER_SIZE * STICKER_SIZE];
        Arrays.fill(grid, (byte) RLE_TRANSPARENT);
        if (raster == null || raster.width <= 0 || raster.height <= 0) return grid;

        int pad = 6;
        int avail = STICKER_SIZE - pad * 2;
        float scale = Math.min((float) avail / raster.width, (float) avail / raster.height);
        int dw = Math.max(1, Math.round(raster.width * scale));
        int dh = Math.max(1, Math.round(raster.height * scale));
        int ox = (STICKER_SIZE - dw) / 2;
        int oy = (STICKER_SIZE - dh) / 2;

        for (int y = 0; y < dh; y++) {
            int sy = Math.min(raster.height - 1, (int) ((y + 0.5f) / scale));
            for (int x = 0; x < dw; x++) {
                int sx = Math.min(raster.width - 1, (int) ((x + 0.5f) / scale));
                int idx = sy * raster.width + sx;
                int a = raster.alpha[idx] & 0xFF;
                if (a >= 96) {
                    grid[(oy + y) * STICKER_SIZE + (ox + x)] = toneToRleCode(raster.tones[idx] & 0xFF);
                }
            }
        }
        return grid;
    }

    /**
     * Generates Supernote {@code STICKERTRAILS} stroke records from horizontal ink runs in the
     * 96x96 grid so Supernote Notes renders the sticker cleanly when imported.
     */
    private static byte[] buildTrailsFrom96Grid(byte[] grid) throws IOException {
        List<int[]> runs = new ArrayList<>(); // {y, x0, x1, penColor}
        for (int y = 0; y < STICKER_SIZE; y++) {
            int x = 0;
            while (x < STICKER_SIZE) {
                int code = grid[y * STICKER_SIZE + x] & 0xFF;
                if (code == RLE_TRANSPARENT) { x++; continue; }
                int x0 = x;
                while (x < STICKER_SIZE && (grid[y * STICKER_SIZE + x] & 0xFF) == code) x++;
                int penColor = (code == RLE_BLACK) ? 0
                        : (code == RLE_DARK_GRAY) ? 157
                        : (code == RLE_GRAY) ? 201 : 254;
                runs.add(new int[]{y, x0, x - 1, penColor});
            }
        }

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        writeLeInt(out, runs.size());
        // Scale 96px grid into a ~960x960 EMR coordinate box (matching Supernote sticker space).
        final float emrScale = 10f;
        final int baseX = 1000, baseY = 1000;
        for (int[] run : runs) {
            int y = run[0], x0 = run[1], x1 = run[2], penColor = run[3];
            byte[] stroke = buildSingleLineStroke(
                    baseX + Math.round(x0 * emrScale), baseY + Math.round(y * emrScale),
                    baseX + Math.round(x1 * emrScale), baseY + Math.round(y * emrScale),
                    x0, y, x1, y, penColor);
            writeLeInt(out, stroke.length);
            out.write(stroke);
        }
        return out.toByteArray();
    }

    private static byte[] buildSingleLineStroke(int ex0, int ey0, int ex1, int ey1,
                                                int sx0, int sy0, int sx1, int sy1,
                                                int penColor) throws IOException {
        ByteBuffer bb = ByteBuffer.allocate(512).order(ByteOrder.LITTLE_ENDIAN);
        // Header (212 bytes before point count) matching SN_FILE_VER_20260016 stroke record
        bb.putInt(16); // version/flags
        bb.putInt(penColor);
        bb.putInt(120); // thickness (1.2mm needle-point)
        bb.putInt(10);  // pen type: needle-point
        bb.putInt(0);
        bb.putInt(32);
        bb.putInt(-1);
        bb.putInt(1);
        bb.putInt(0);
        bb.putInt(0);
        bb.putInt(5000);
        bb.putInt(0);
        putFixedAscii(bb, "others", 56);
        bb.putInt(17);
        bb.putInt(7);
        bb.putInt(sx0); bb.putInt(sy0); bb.putInt(sx1 + 1); bb.putInt(sy1 + 1);
        bb.putInt(26);
        bb.putInt(21632); // EMR panel width
        bb.putInt(16224); // EMR panel height
        putFixedAscii(bb, "superNoteNote", 52);
        bb.putInt(1);
        bb.putInt(0); bb.putInt(0); bb.putInt(0); bb.putInt(0); bb.putInt(0);

        // 2 EMR points
        int n = 2;
        bb.putInt(n);
        bb.putInt(ex0); bb.putInt(ey0);
        bb.putInt(ex1); bb.putInt(ey1);
        // 2 pressures (uint16 = 1000)
        bb.putInt(n);
        bb.putShort((short) 1000);
        bb.putShort((short) 1000);
        // 2 timestamps (uint32)
        bb.putInt(n);
        bb.putInt(0x10000001);
        bb.putInt(0x10000002);
        // 2 flags (uint8 = 1)
        bb.putInt(n);
        bb.put((byte) 1);
        bb.put((byte) 1);

        // 78-byte mid-header
        for (int i = 0; i < 4; i++) bb.putInt(0);
        bb.putInt(0x10000001);
        for (int i = 0; i < 4; i++) bb.putInt(0);
        bb.putInt(1); bb.putInt(1); bb.putInt(0); bb.putInt(0);
        bb.putInt(1); bb.putInt(1); bb.putInt(0); bb.putInt(0);
        bb.putInt(0);
        bb.putShort((short) 0);
        bb.putInt(1);

        // 2 outline float points
        bb.putInt(n);
        bb.putFloat(sx0); bb.putFloat(sy0);
        bb.putFloat(sx1 + 1f); bb.putFloat(sy1 + 1f);

        // 98-byte footer
        bb.putInt(1);
        for (int i = 0; i < 5; i++) bb.putInt(-1);
        bb.putDouble(1.0);
        bb.putLong(0L);
        bb.putShort((short) 0x8000);
        bb.putInt(7);
        bb.putInt(10);
        bb.putInt(0);
        bb.putShort((short) 0);
        bb.putInt(4); bb.put("none".getBytes(StandardCharsets.US_ASCII));
        bb.putInt(4); bb.put("none".getBytes(StandardCharsets.US_ASCII));
        bb.putInt(0); bb.putInt(3); bb.putInt(2);
        for (int i = 0; i < 18; i++) bb.put((byte) 0);

        byte[] res = new byte[bb.position()];
        bb.flip();
        bb.get(res);
        return res;
    }

    private static void putFixedAscii(ByteBuffer bb, String s, int len) {
        byte[] b = s.getBytes(StandardCharsets.US_ASCII);
        int copy = Math.min(b.length, len);
        bb.put(b, 0, copy);
        for (int i = copy; i < len; i++) bb.put((byte) 0);
    }

    private static Map<String, String> parseTags(String text) {
        Map<String, String> map = new HashMap<>();
        Matcher m = TAG_PATTERN.matcher(text);
        while (m.find()) map.put(m.group(1), m.group(2));
        return map;
    }

    private static int parseInt(String s, int def) {
        if (s == null) return def;
        try { return Integer.parseInt(s.trim()); } catch (NumberFormatException e) { return def; }
    }

    private static int readLeInt(byte[] b, int off) {
        return (b[off] & 0xFF)
                | ((b[off + 1] & 0xFF) << 8)
                | ((b[off + 2] & 0xFF) << 16)
                | ((b[off + 3] & 0xFF) << 24);
    }

    private static void writeLeInt(OutputStream out, int v) throws IOException {
        out.write(v & 0xFF);
        out.write((v >>> 8) & 0xFF);
        out.write((v >>> 16) & 0xFF);
        out.write((v >>> 24) & 0xFF);
    }

    private static void writeBlock(OutputStream out, byte[] block) throws IOException {
        writeLeInt(out, block.length);
        out.write(block);
    }

    private static String sanitizeFilename(String name) {
        if (name == null) return "Shape";
        String clean = name.replaceAll("[\\\\/:*?\"<>|]", "_").trim();
        return clean.isEmpty() ? "Shape" : clean;
    }
}
