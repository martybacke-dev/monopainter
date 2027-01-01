package io.github.mpdairy.monopaint;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.net.Uri;
import android.os.Environment;
import android.util.AtomicFile;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Manages persisted {@link CustomShape} entries in app-private storage ({@code files/custom_shapes/}),
 * named groups &amp; automatic 50-item splitting for non-sticker additions, lossless {@code .zip}
 * packs (preserving groups for Manta ↔ Nomad transfer), portable SVG/PNG {@code .zip} archives,
 * Supernote {@code .snstk} sticker packs, and PNG/GIF/SVG imports.
 */
final class CustomShapeLibrary {
    static final int MAX_STAMP_DIM = 1200;
    static final int AUTO_SPLIT_LIMIT = 50;
    private static final String INDEX_FILE = "index.json";
    private static final String MANIFEST_FILE = "manifest.json";

    private final File root;
    private final List<CustomShape> shapes = new ArrayList<>();

    CustomShapeLibrary(Context context) {
        this.root = new File(context.getFilesDir(), "custom_shapes");
        load();
    }

    /** Folder for Monopainter custom shape {@code .zip} packs (Document/MonoPaint/Shapes). */
    static File zipExportDir(Context context) {
        File dir = DrawingStorage.sharedAllowed(context)
                ? new File(DrawingStorage.shared(), "Shapes")
                : new File(context.getFilesDir(), "shapes_export");
        dir.mkdirs();
        return dir;
    }

    /** Supernote's native {@code EXPORT/} folder where {@code .snstk} sticker packs live. */
    static File snstkDir() {
        File dir = new File(Environment.getExternalStorageDirectory(), "EXPORT");
        dir.mkdirs();
        return dir;
    }

    List<CustomShape> all() { return Collections.unmodifiableList(shapes); }
    int count() { return shapes.size(); }

    /** Ordered list of distinct group names currently in the library. */
    List<String> groups() {
        LinkedHashSet<String> set = new LinkedHashSet<>();
        for (CustomShape s : shapes) set.add(CustomShape.normalizeGroup(s.group));
        return new ArrayList<>(set);
    }

    /** Returns all shapes belonging to {@code group}. */
    List<CustomShape> inGroup(String group) {
        String target = CustomShape.normalizeGroup(group);
        List<CustomShape> out = new ArrayList<>();
        for (CustomShape s : shapes) {
            if (CustomShape.normalizeGroup(s.group).equals(target)) out.add(s);
        }
        return out;
    }

    int countInGroup(String group) {
        String target = CustomShape.normalizeGroup(group);
        int c = 0;
        for (CustomShape s : shapes) {
            if (CustomShape.normalizeGroup(s.group).equals(target)) c++;
        }
        return c;
    }

    /**
     * Picks the target group for non-sticker additions (lasso, PNG/GIF, SVG): fills
     * {@code "General"} up to {@link #AUTO_SPLIT_LIMIT} (50), then auto-splits into
     * {@code "General 2"}, {@code "General 3"}, etc.
     */
    String targetGroupForAutoAdd() {
        if (countInGroup(CustomShape.DEFAULT_GROUP) < AUTO_SPLIT_LIMIT) {
            return CustomShape.DEFAULT_GROUP;
        }
        for (int n = 2; n < 1000; n++) {
            String cand = CustomShape.DEFAULT_GROUP + " " + n;
            if (countInGroup(cand) < AUTO_SPLIT_LIMIT) return cand;
        }
        return CustomShape.DEFAULT_GROUP;
    }

    static boolean isAutoGroup(String group) {
        String g = CustomShape.normalizeGroup(group);
        if (g.equals(CustomShape.DEFAULT_GROUP)) return true;
        String prefix = CustomShape.DEFAULT_GROUP + " ";
        if (!g.startsWith(prefix)) return false;
        try {
            return Integer.parseInt(g.substring(prefix.length())) >= 2;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    CustomShape byId(String id) {
        if (id == null) return null;
        for (CustomShape s : shapes) if (s.id.equals(id)) return s;
        return null;
    }

    String nextDefaultName() {
        Set<String> used = new HashSet<>();
        for (CustomShape s : shapes) used.add(s.name.toLowerCase(Locale.ROOT));
        for (int i = 1; i < 10000; i++) {
            String cand = "Shape " + i;
            if (!used.contains(cand.toLowerCase(Locale.ROOT))) return cand;
        }
        return "Shape";
    }

    static String newId() {
        return "cs_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    }

    /**
     * Persists and adds a new custom shape. If the shape targets an auto-split default group
     * that is already at {@link #AUTO_SPLIT_LIMIT}, it is placed into the next available split group.
     */
    void add(CustomShape shape) throws IOException {
        if (shape == null) return;
        if (isAutoGroup(shape.group) && countInGroup(shape.group) >= AUTO_SPLIT_LIMIT) {
            shape.group = targetGroupForAutoAdd();
        }
        root.mkdirs();
        writeShapePayload(shape);
        shapes.add(shape);
        saveIndex();
    }

    /**
     * Adds multiple shapes in one batch (single index write).
     * Shapes with a named non-auto group (such as an imported {@code .snstk} pack) stay together
     * in that single group tab even when exceeding 50 items.
     */
    void addAll(List<CustomShape> batch) throws IOException {
        if (batch == null || batch.isEmpty()) return;
        root.mkdirs();
        for (CustomShape shape : batch) {
            if (shape == null) continue;
            if (isAutoGroup(shape.group) && countInGroup(shape.group) >= AUTO_SPLIT_LIMIT) {
                shape.group = targetGroupForAutoAdd();
            }
            writeShapePayload(shape);
            shapes.add(shape);
        }
        saveIndex();
    }

    boolean rename(String id, String newName) {
        CustomShape s = byId(id);
        if (s == null || newName == null || newName.trim().isEmpty()) return false;
        s.name = newName.trim();
        try { saveIndex(); return true; } catch (IOException e) { return false; }
    }

    boolean delete(String id) {
        return deleteAll(Collections.singleton(id)) > 0;
    }

    /** Deletes all shapes whose IDs are in {@code ids} in a single atomic index update. */
    int deleteAll(Set<String> ids) {
        if (ids == null || ids.isEmpty()) return 0;
        int removed = 0;
        for (int i = shapes.size() - 1; i >= 0; i--) {
            CustomShape s = shapes.get(i);
            if (ids.contains(s.id)) {
                shapes.remove(i);
                new File(root, s.id + ".vec").delete();
                new File(root, s.id + ".png").delete();
                removed++;
            }
        }
        if (removed > 0) {
            try { saveIndex(); } catch (IOException ignored) { }
        }
        return removed;
    }

    /** Moves all shapes whose IDs are in {@code ids} to {@code targetGroup}. */
    int moveToGroup(Set<String> ids, String targetGroup) {
        if (ids == null || ids.isEmpty()) return 0;
        String norm = CustomShape.normalizeGroup(targetGroup);
        int moved = 0;
        for (CustomShape s : shapes) {
            if (ids.contains(s.id) && !CustomShape.normalizeGroup(s.group).equals(norm)) {
                s.group = norm;
                moved++;
            }
        }
        if (moved > 0) {
            try { saveIndex(); } catch (IOException ignored) { }
        }
        return moved;
    }

    /** Renames an entire group across all its shapes. */
    boolean renameGroup(String oldName, String newName) {
        String from = CustomShape.normalizeGroup(oldName);
        String to = CustomShape.normalizeGroup(newName);
        if (from.equals(to)) return false;
        boolean changed = false;
        for (CustomShape s : shapes) {
            if (CustomShape.normalizeGroup(s.group).equals(from)) {
                s.group = to;
                changed = true;
            }
        }
        if (changed) {
            try { saveIndex(); } catch (IOException ignored) { }
        }
        return changed;
    }

    /** Deletes every shape in {@code groupName}. */
    int deleteGroup(String groupName) {
        String target = CustomShape.normalizeGroup(groupName);
        Set<String> ids = new HashSet<>();
        for (CustomShape s : shapes) {
            if (CustomShape.normalizeGroup(s.group).equals(target)) ids.add(s.id);
        }
        return deleteAll(ids);
    }

    /**
     * Exports selected shapes into a lossless Monopainter {@code .zip} pack preserving groups
     * and true Bézier paths for transfer between Supernote devices.
     */
    void exportZip(List<CustomShape> list, OutputStream out) throws IOException {
        ZipOutputStream zos = new ZipOutputStream(out);
        JSONArray arr = new JSONArray();
        for (CustomShape s : list) {
            if (s == null) continue;
            String ext = s.kind == CustomShape.Kind.VECTOR ? ".vec" : ".png";
            String entryPath = "shapes/" + s.id + ext;
            try {
                JSONObject o = new JSONObject();
                o.put("id", s.id);
                o.put("name", s.name);
                o.put("group", CustomShape.normalizeGroup(s.group));
                o.put("kind", s.kind.name());
                o.put("aspect", s.aspect);
                o.put("file", entryPath);
                arr.put(o);
            } catch (JSONException e) {
                throw new IOException("Manifest error", e);
            }
            zos.putNextEntry(new ZipEntry(entryPath));
            if (s.kind == CustomShape.Kind.VECTOR) {
                zos.write(CustomShape.serializeVector(s).getBytes(StandardCharsets.UTF_8));
            } else {
                writeStampPng(s, zos);
            }
            zos.closeEntry();
        }
        try {
            JSONObject manifest = new JSONObject();
            manifest.put("version", 2);
            manifest.put("shapes", arr);
            zos.putNextEntry(new ZipEntry(MANIFEST_FILE));
            zos.write(manifest.toString(2).getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
        } catch (JSONException e) {
            throw new IOException("Manifest error", e);
        }
        zos.finish();
    }

    /**
     * Exports shapes into a portable {@code .zip} organized by group folders containing standard
     * {@code .svg} files (for vectors) and {@code .png} files (for stamps) for use in external apps.
     */
    void exportPortableZip(List<CustomShape> list, OutputStream out) throws IOException {
        ZipOutputStream zos = new ZipOutputStream(out);
        Map<String, Integer> usedPaths = new HashMap<>();
        for (CustomShape s : list) {
            if (s == null) continue;
            String folder = sanitizeZipName(CustomShape.normalizeGroup(s.group));
            String base = sanitizeZipName(s.name);
            String ext = s.kind == CustomShape.Kind.VECTOR ? ".svg" : ".png";
            String key = (folder + "/" + base + ext).toLowerCase(Locale.ROOT);
            int dup = usedPaths.getOrDefault(key, 0);
            usedPaths.put(key, dup + 1);
            String entryName = folder + "/" + (dup == 0 ? base : base + "_" + (dup + 1)) + ext;

            if (s.kind == CustomShape.Kind.VECTOR) {
                String svg = SvgCodec.toSvg(s);
                if (svg == null) continue;
                zos.putNextEntry(new ZipEntry(entryName));
                zos.write(svg.getBytes(StandardCharsets.UTF_8));
                zos.closeEntry();
            } else {
                zos.putNextEntry(new ZipEntry(entryName));
                writeStampPng(s, zos);
                zos.closeEntry();
            }
        }
        zos.finish();
    }

    /**
     * Imports a Monopainter {@code .zip} shape pack, merging new shapes and restoring their
     * original groups without overwriting existing IDs. Returns the number of shapes imported.
     */
    int importZip(InputStream in) throws IOException {
        Map<String, byte[]> files = new HashMap<>();
        ZipInputStream zis = new ZipInputStream(in);
        ZipEntry entry;
        byte[] buf = new byte[8192];
        while ((entry = zis.getNextEntry()) != null) {
            if (entry.isDirectory()) continue;
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            int n;
            while ((n = zis.read(buf)) > 0) baos.write(buf, 0, n);
            files.put(entry.getName(), baos.toByteArray());
        }
        byte[] manifestBytes = files.get(MANIFEST_FILE);
        if (manifestBytes == null) throw new IOException("Not a Monopainter custom shapes pack");

        List<CustomShape> imported = new ArrayList<>();
        Set<String> existingIds = new HashSet<>();
        for (CustomShape s : shapes) existingIds.add(s.id);

        try {
            JSONObject manifest = new JSONObject(new String(manifestBytes, StandardCharsets.UTF_8));
            JSONArray arr = manifest.optJSONArray("shapes");
            if (arr == null) return 0;
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                String origId = o.optString("id", "");
                if (!origId.isEmpty() && existingIds.contains(origId)) continue;
                String id = origId.isEmpty() ? newId() : origId;
                String name = o.optString("name", "Shape");
                String group = o.optString("group", CustomShape.DEFAULT_GROUP);
                String kindStr = o.optString("kind", "VECTOR");
                float aspect = (float) o.optDouble("aspect", 1.0);
                String path = o.optString("file", "");
                byte[] payload = files.get(path);
                if (payload == null) continue;
                if ("VECTOR".equalsIgnoreCase(kindStr)) {
                    String text = new String(payload, StandardCharsets.UTF_8);
                    if (CustomShape.isPathSerialized(text)) {
                        String pd = CustomShape.parsePathSerialized(text);
                        if (pd != null && !pd.isEmpty()) {
                            imported.add(CustomShape.vectorPath(id, name, group, aspect, pd));
                            existingIds.add(id);
                        }
                    } else {
                        float[][] contours = CustomShape.parseContours(text);
                        if (contours.length > 0) {
                            imported.add(CustomShape.vector(id, name, group, aspect, contours));
                            existingIds.add(id);
                        }
                    }
                } else {
                    CustomShape.Raster r = decodeBitmapBytes(payload);
                    if (r != null) {
                        imported.add(CustomShape.stamp(id, name, group, r.width, r.height, r.tones, r.alpha));
                        existingIds.add(id);
                    }
                }
            }
        } catch (JSONException e) {
            throw new IOException("Invalid shapes manifest", e);
        }

        if (!imported.isEmpty()) addAll(imported);
        return imported.size();
    }

    /** Exports selected shapes into a Supernote {@code .snstk} sticker pack. */
    void exportSnstk(List<CustomShape> list, OutputStream out) throws IOException {
        List<SnstkCodec.StickerEntry> entries = new ArrayList<>();
        for (CustomShape s : list) {
            if (s == null) continue;
            CustomShape.Raster raster = toRaster(s, 192);
            if (raster != null) entries.add(new SnstkCodec.StickerEntry(s.name, raster));
        }
        SnstkCodec.encode(entries, out);
    }

    /** Converts a CustomShape (vector or stamp) into a grayscale+alpha Raster for export/preview. */
    static CustomShape.Raster toRaster(CustomShape s, int maxDim) {
        if (s == null) return null;
        if (s.kind == CustomShape.Kind.STAMP) {
            return new CustomShape.Raster(s.width, s.height, s.tones, s.alpha, true);
        }
        int w, h;
        if (s.aspect >= 1f) {
            w = maxDim;
            h = Math.max(8, Math.round(maxDim / s.aspect));
        } else {
            h = maxDim;
            w = Math.max(8, Math.round(maxDim * s.aspect));
        }
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        Path path = buildNormalizedPath(s, w, h);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.FILL);
        p.setColor(Color.BLACK);
        c.drawPath(path, p);
        CustomShape.Raster r = bitmapToRaster(bmp);
        bmp.recycle();
        return r;
    }

    /** Builds an Android {@link Path} scaled to {@code (w, h)} from a vector CustomShape. */
    static Path buildNormalizedPath(CustomShape s, float w, float h) {
        if (s == null) return new Path();
        if (s.pathData != null && !s.pathData.isEmpty()) {
            return buildNormalizedPathData(s.pathData, w, h);
        }
        return buildNormalizedPath(s.contours, w, h);
    }

    /** Builds an Android {@link Path} with true cubic Bézier curves from normalized {@code M/L/C/Z} pathData. */
    static Path buildNormalizedPathData(String pathData, float w, float h) {
        Path path = new Path();
        path.setFillType(Path.FillType.EVEN_ODD);
        if (pathData == null || pathData.isEmpty()) return path;
        SvgCodec.PathTokenizer tok = new SvgCodec.PathTokenizer(pathData);
        while (tok.hasMore()) {
            char cmd = tok.nextCommand();
            if (cmd == 0) break;
            if (cmd == 'M') {
                path.moveTo((float) tok.nextNumber() * w, (float) tok.nextNumber() * h);
            } else if (cmd == 'L') {
                path.lineTo((float) tok.nextNumber() * w, (float) tok.nextNumber() * h);
            } else if (cmd == 'C') {
                float x1 = (float) tok.nextNumber() * w, y1 = (float) tok.nextNumber() * h;
                float x2 = (float) tok.nextNumber() * w, y2 = (float) tok.nextNumber() * h;
                float x = (float) tok.nextNumber() * w, y = (float) tok.nextNumber() * h;
                path.cubicTo(x1, y1, x2, y2, x, y);
            } else if (cmd == 'Z' || cmd == 'z') {
                path.close();
            }
        }
        return path;
    }

    static Path buildNormalizedPath(float[][] contours, float w, float h) {
        Path path = new Path();
        path.setFillType(Path.FillType.EVEN_ODD);
        if (contours == null) return path;
        for (float[] loop : contours) {
            if (loop == null || loop.length < 6) continue;
            path.moveTo(loop[0] * w, loop[1] * h);
            for (int i = 2; i < loop.length; i += 2) {
                path.lineTo(loop[i] * w, loop[i + 1] * h);
            }
            path.close();
        }
        return path;
    }

    /** Decodes an SVG file into a normalized {@link SvgCodec.ParsedSvg}. */
    static SvgCodec.ParsedSvg decodeSvgFile(File file) throws IOException {
        try (InputStream in = new FileInputStream(file)) {
            return SvgCodec.parse(in);
        }
    }

    /** Decodes an SVG content URI into a normalized {@link SvgCodec.ParsedSvg}. */
    static SvgCodec.ParsedSvg decodeSvgUri(Context context, Uri uri) throws IOException {
        try (InputStream in = context.getContentResolver().openInputStream(uri)) {
            if (in == null) return null;
            return SvgCodec.parse(in);
        }
    }

    /** Decodes a PNG or GIF (first frame) from a content URI into a grayscale+alpha Raster. */
    static CustomShape.Raster decodeImageUri(Context context, Uri uri) throws IOException {
        try (InputStream in = context.getContentResolver().openInputStream(uri)) {
            if (in == null) return null;
            return decodeImageStream(in);
        }
    }

    /** Decodes a PNG or GIF from a File into a grayscale+alpha Raster. */
    static CustomShape.Raster decodeImageFile(File file) throws IOException {
        try (InputStream in = new FileInputStream(file)) {
            return decodeImageStream(in);
        }
    }

    private static CustomShape.Raster decodeImageStream(InputStream in) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) baos.write(buf, 0, n);
        return decodeBitmapBytes(baos.toByteArray());
    }

    private static CustomShape.Raster decodeBitmapBytes(byte[] data) {
        if (data == null || data.length == 0) return null;
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(data, 0, data.length, bounds);
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;

        int maxSide = Math.max(bounds.outWidth, bounds.outHeight);
        int sample = 1;
        while (maxSide / (sample * 2) >= MAX_STAMP_DIM) sample *= 2;

        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inSampleSize = sample;
        opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
        Bitmap bmp = BitmapFactory.decodeByteArray(data, 0, data.length, opts);
        if (bmp == null) return null;

        if (Math.max(bmp.getWidth(), bmp.getHeight()) > MAX_STAMP_DIM) {
            float scale = (float) MAX_STAMP_DIM / Math.max(bmp.getWidth(), bmp.getHeight());
            int nw = Math.max(1, Math.round(bmp.getWidth() * scale));
            int nh = Math.max(1, Math.round(bmp.getHeight() * scale));
            Bitmap scaled = Bitmap.createScaledBitmap(bmp, nw, nh, true);
            if (scaled != bmp) bmp.recycle();
            bmp = scaled;
        }
        CustomShape.Raster raster = bitmapToRaster(bmp);
        bmp.recycle();
        return raster;
    }

    /** Converts an ARGB_8888 Bitmap into a tightly-cropped logical grayscale+alpha Raster. */
    static CustomShape.Raster bitmapToRaster(Bitmap bmp) {
        int w = bmp.getWidth(), h = bmp.getHeight();
        int[] px = new int[w * h];
        bmp.getPixels(px, 0, w, 0, 0, w, h);
        byte[] tones = new byte[w * h];
        byte[] alpha = new byte[w * h];
        boolean hadTransparency = false;
        for (int i = 0; i < px.length; i++) {
            int argb = px[i];
            int a = argb >>> 24;
            if (a < 250) hadTransparency = true;
            if (a <= 2) {
                tones[i] = (byte) 255;
                alpha[i] = 0;
            } else {
                int r = (argb >> 16) & 0xFF;
                int g = (argb >> 8) & 0xFF;
                int b = argb & 0xFF;
                int lum = Math.round(0.299f * r + 0.587f * g + 0.114f * b);
                tones[i] = (byte) Math.max(0, Math.min(255, lum));
                alpha[i] = (byte) a;
            }
        }
        return CustomShape.cropToOpaque(new CustomShape.Raster(w, h, tones, alpha, hadTransparency));
    }

    /** Converts a grayscale+alpha Raster to an ARGB_8888 Bitmap (dithered for e-ink preview if requested). */
    static Bitmap rasterToPreviewBitmap(CustomShape.Raster r, int maxSide, boolean dithered) {
        if (r == null || r.width <= 0 || r.height <= 0) return null;
        float scale = Math.min(1f, (float) maxSide / Math.max(r.width, r.height));
        int dw = Math.max(1, Math.round(r.width * scale));
        int dh = Math.max(1, Math.round(r.height * scale));
        int[] px = new int[dw * dh];
        for (int y = 0; y < dh; y++) {
            int sy = Math.min(r.height - 1, (int) ((y + 0.5f) / scale));
            for (int x = 0; x < dw; x++) {
                int sx = Math.min(r.width - 1, (int) ((x + 0.5f) / scale));
                int idx = sy * r.width + sx;
                int a = r.alpha[idx] & 0xFF;
                if (a <= 2) {
                    px[y * dw + x] = 0;
                } else {
                    int t = r.tones[idx] & 0xFF;
                    int shade = dithered
                            ? (DotPattern.pixel(t, x, y) & 0xFF)
                            : t;
                    px[y * dw + x] = Color.argb(a, shade, shade, shade);
                }
            }
        }
        return Bitmap.createBitmap(px, dw, dh, Bitmap.Config.ARGB_8888);
    }

    private void load() {
        shapes.clear();
        File idx = new File(root, INDEX_FILE);
        if (!idx.exists()) return;
        try {
            byte[] bytes = new AtomicFile(idx).readFully();
            JSONObject obj = new JSONObject(new String(bytes, StandardCharsets.UTF_8));
            JSONArray arr = obj.optJSONArray("shapes");
            if (arr == null) return;
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                String id = o.optString("id", "");
                String name = o.optString("name", "Shape");
                String group = o.optString("group", CustomShape.DEFAULT_GROUP);
                String kindStr = o.optString("kind", "VECTOR");
                float aspect = (float) o.optDouble("aspect", 1.0);
                if (id.isEmpty()) continue;
                if ("VECTOR".equalsIgnoreCase(kindStr)) {
                    File f = new File(root, id + ".vec");
                    if (!f.exists()) continue;
                    String text = new String(readBytes(f), StandardCharsets.UTF_8);
                    if (CustomShape.isPathSerialized(text)) {
                        String pd = CustomShape.parsePathSerialized(text);
                        if (pd != null && !pd.isEmpty()) {
                            shapes.add(CustomShape.vectorPath(id, name, group, aspect, pd));
                        }
                    } else {
                        float[][] contours = CustomShape.parseContours(text);
                        if (contours.length > 0) {
                            shapes.add(CustomShape.vector(id, name, group, aspect, contours));
                        }
                    }
                } else {
                    File f = new File(root, id + ".png");
                    if (!f.exists()) continue;
                    CustomShape.Raster r = decodeImageFile(f);
                    if (r != null) {
                        shapes.add(CustomShape.stamp(id, name, group, r.width, r.height, r.tones, r.alpha));
                    }
                }
            }
        } catch (IOException | JSONException ignored) { }
    }

    private void writeShapePayload(CustomShape s) throws IOException {
        if (s.kind == CustomShape.Kind.VECTOR) {
            File f = new File(root, s.id + ".vec");
            AtomicFile af = new AtomicFile(f);
            FileOutputStream fos = af.startWrite();
            try {
                fos.write(CustomShape.serializeVector(s).getBytes(StandardCharsets.UTF_8));
                af.finishWrite(fos);
            } catch (IOException e) {
                af.failWrite(fos);
                throw e;
            }
        } else {
            File f = new File(root, s.id + ".png");
            AtomicFile af = new AtomicFile(f);
            FileOutputStream fos = af.startWrite();
            try {
                writeStampPng(s, fos);
                af.finishWrite(fos);
            } catch (IOException e) {
                af.failWrite(fos);
                throw e;
            }
        }
    }

    private static void writeStampPng(CustomShape s, OutputStream out) throws IOException {
        int n = s.width * s.height;
        int[] px = new int[n];
        for (int i = 0; i < n; i++) {
            int a = s.alpha[i] & 0xFF;
            int g = s.tones[i] & 0xFF;
            px[i] = Color.argb(a, g, g, g);
        }
        Bitmap bmp = Bitmap.createBitmap(px, s.width, s.height, Bitmap.Config.ARGB_8888);
        try {
            if (!bmp.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                throw new IOException("PNG encode failed");
            }
        } finally {
            bmp.recycle();
        }
    }

    private void saveIndex() throws IOException {
        root.mkdirs();
        JSONArray arr = new JSONArray();
        for (CustomShape s : shapes) {
            try {
                JSONObject o = new JSONObject();
                o.put("id", s.id);
                o.put("name", s.name);
                o.put("group", CustomShape.normalizeGroup(s.group));
                o.put("kind", s.kind.name());
                o.put("aspect", s.aspect);
                arr.put(o);
            } catch (JSONException e) {
                throw new IOException("Index encode error", e);
            }
        }
        JSONObject obj = new JSONObject();
        String json;
        try {
            obj.put("version", 2);
            obj.put("shapes", arr);
            json = obj.toString(2);
        } catch (JSONException e) {
            throw new IOException("Index encode error", e);
        }
        AtomicFile af = new AtomicFile(new File(root, INDEX_FILE));
        FileOutputStream fos = af.startWrite();
        try {
            fos.write(json.getBytes(StandardCharsets.UTF_8));
            af.finishWrite(fos);
        } catch (IOException e) {
            af.failWrite(fos);
            throw e;
        }
    }

    private static String sanitizeZipName(String name) {
        if (name == null) return "Shape";
        String clean = name.replaceAll("[\\\\/:*?\"<>|]", "_").trim();
        return clean.isEmpty() ? "Shape" : clean;
    }

    private static byte[] readBytes(File f) throws IOException {
        try (FileInputStream fis = new FileInputStream(f);
             ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            byte[] buf = new byte[4096];
            int n;
            while ((n = fis.read(buf)) > 0) baos.write(buf, 0, n);
            return baos.toByteArray();
        }
    }
}
