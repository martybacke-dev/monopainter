package io.github.mpdairy.monopaint;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Pure-Java unit checks for CustomShape (lasso lift, white removal, vector trace) and SnstkCodec. */
public final class CustomShapeChecks {
    public static void main(String[] args) throws Exception {
        checkLassoLiftAndWhiteRemoval();
        checkRecommendKind();
        checkVectorTraceWithHoleAndRoundTrip();
        checkBezierCircleTraceAndSerialization();
        checkSvgImportAndExportRoundTrip();
        checkSnstkRoundTrip();
        System.out.println("PASS: CustomShapeChecks (lasso lift, white-to-transparent, dual-mode, Bézier tracing, SVG codec & .snstk round-trip verified)");
    }

    private static void checkLassoLiftAndWhiteRemoval() {
        ToneDocument doc = new ToneDocument(200, 200);
        // Layer 0: paint a white square [40..140]x[40..140] and a black square [60..120]x[60..120].
        doc.beginLayer();
        for (int y = 40; y < 140; y++) {
            for (int x = 40; x < 140; x++) {
                doc.paintTone(x, y, 255);
            }
        }
        doc.finish();

        // Layer 1: paint a black inner square on a second visible layer.
        doc.addLayer();
        doc.beginLayer();
        for (int y = 60; y < 120; y++) {
            for (int x = 60; x < 120; x++) {
                doc.paintTone(x, y, 0);
            }
        }
        doc.finish();

        float[] loop = {20f, 20f, 180f, 20f, 180f, 180f, 20f, 180f};
        CustomShape.Raster lifted = CustomShape.liftFromCanvas(doc, loop);
        check(lifted != null, "liftFromCanvas must capture visible layers inside lasso");
        check(lifted.width == 100 && lifted.height == 100,
                "lifted bounds should include white+black squares (100x100), got " + lifted.width + "x" + lifted.height);

        CustomShape.Raster stripped = CustomShape.removeWhiteBackground(lifted);
        check(stripped != null, "removeWhiteBackground must preserve black artwork");
        check(stripped.width == 60 && stripped.height == 60,
                "white border must be stripped and cropped to 60x60 black square, got " + stripped.width + "x" + stripped.height);
        check((stripped.alpha[30 * 60 + 30] & 0xFF) == 255, "center black pixel must remain opaque");
    }

    private static void checkRecommendKind() {
        int w = 64, h = 64;
        byte[] solidTones = new byte[w * h];
        byte[] solidAlpha = new byte[w * h];
        Arrays.fill(solidTones, (byte) 0);
        Arrays.fill(solidAlpha, (byte) 255);
        CustomShape.Raster silhouette = new CustomShape.Raster(w, h, solidTones, solidAlpha, false);
        check(CustomShape.recommendKind(silhouette) == CustomShape.Kind.VECTOR,
                "Flat monochrome silhouette must recommend VECTOR");

        byte[] gradTones = new byte[w * h];
        byte[] gradAlpha = new byte[w * h];
        Arrays.fill(gradAlpha, (byte) 255);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                gradTones[y * w + x] = (byte) ((x * 255) / (w - 1));
            }
        }
        CustomShape.Raster shaded = new CustomShape.Raster(w, h, gradTones, gradAlpha, false);
        check(CustomShape.recommendKind(shaded) == CustomShape.Kind.STAMP,
                "Smooth multi-tone gradient must recommend STAMP");
    }

    private static void checkVectorTraceWithHoleAndRoundTrip() {
        int w = 100, h = 100;
        byte[] tones = new byte[w * h];
        byte[] alpha = new byte[w * h];
        Arrays.fill(tones, (byte) 255);
        // Solid square [10..90]x[10..90] with a transparent hole [35..65]x[35..65].
        for (int y = 10; y < 90; y++) {
            for (int x = 10; x < 90; x++) {
                boolean hole = x >= 35 && x < 65 && y >= 35 && y < 65;
                if (!hole) {
                    tones[y * w + x] = 0;
                    alpha[y * w + x] = (byte) 255;
                }
            }
        }
        CustomShape.Raster donut = CustomShape.cropToOpaque(new CustomShape.Raster(w, h, tones, alpha, true));
        float[][] contours = CustomShape.traceVector(donut);
        check(contours.length == 2, "Donut shape must trace 2 contours (outer + hole), got " + contours.length);
        for (float[] loop : contours) {
            check(loop.length >= 6, "Each contour must have at least 3 vertices");
            for (float v : loop) {
                check(v >= -1e-4f && v <= 1.0001f, "Normalized contour coordinate out of [0..1]: " + v);
            }
        }
        String serialized = CustomShape.serializeContours(contours);
        float[][] parsed = CustomShape.parseContours(serialized);
        check(parsed.length == contours.length, "Serialized contours must round-trip count");
        check(parsed[0].length == contours[0].length, "Serialized contour vertex count must match");
    }

    private static void checkBezierCircleTraceAndSerialization() {
        // Small 64x64 circle (simulating a tiny 96x96 sticker icon) must trace into smooth cubic Bézier curves.
        int w = 64, h = 64;
        byte[] tones = new byte[w * h];
        byte[] alpha = new byte[w * h];
        Arrays.fill(tones, (byte) 255);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                double dist = Math.hypot(x - 31.5, y - 31.5);
                if (dist <= 24.0) {
                    tones[y * w + x] = 0;
                    alpha[y * w + x] = (byte) 255;
                }
            }
        }
        CustomShape.Raster circle = CustomShape.cropToOpaque(new CustomShape.Raster(w, h, tones, alpha, true));
        String pathData = CustomShape.traceVectorPath(circle);
        check(pathData != null && pathData.startsWith("M") && pathData.contains("C") && pathData.endsWith("Z"),
                "Circle trace must produce smooth cubic Bézier path (M...C...Z), got: " + pathData);
        check(CustomShape.countPathContours(pathData) == 1, "Solid circle must have 1 contour");

        CustomShape shape = CustomShape.vectorPath("cs_test", "Circle", "Font Awesome", 1f, pathData);
        String ser = CustomShape.serializeVector(shape);
        check(CustomShape.isPathSerialized(ser), "Bézier shape must serialize with #PATH header");
        check(pathData.equals(CustomShape.parsePathSerialized(ser)), "Serialized #PATH must round-trip identically");
    }

    private static void checkSvgImportAndExportRoundTrip() throws Exception {
        String svg = "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 200 100\">"
                + "<g transform=\"translate(10,5)\">"
                + "<rect x=\"0\" y=\"0\" width=\"80\" height=\"80\" rx=\"10\"/>"
                + "<circle cx=\"140\" cy=\"40\" r=\"35\"/>"
                + "<path d=\"M10 10 Q40 0 70 10 A20,20 0 0190,30 Z\"/>"
                + "</g></svg>";
        SvgCodec.ParsedSvg parsed = SvgCodec.parse(svg);
        check(parsed != null && parsed.pathData != null && !parsed.pathData.isEmpty(),
                "SvgCodec.parse must decode rect, circle, path, and group transforms");
        check(parsed.pathData.contains("C"), "SVG arcs, rounded rects, and circles must produce cubic Béziers");
        check(parsed.aspect > 1.5f && parsed.aspect < 2.5f,
                "Parsed SVG aspect ratio should be ~2.0, got " + parsed.aspect);

        CustomShape shape = CustomShape.vectorPath("cs_svg", "Icon", "Icons", parsed.aspect, parsed.pathData);
        String exported = SvgCodec.toSvg(shape);
        check(exported != null && exported.contains("<svg") && exported.contains("fill-rule=\"evenodd\""),
                "SvgCodec.toSvg must produce a valid standalone SVG");
        SvgCodec.ParsedSvg reParsed = SvgCodec.parse(exported);
        check(reParsed != null && CustomShape.countPathContours(reParsed.pathData) == CustomShape.countPathContours(parsed.pathData),
                "Exported SVG must round-trip contour count");
    }

    private static void checkSnstkRoundTrip() throws Exception {
        int w = 64, h = 64;
        byte[] tones = new byte[w * h];
        byte[] alpha = new byte[w * h];
        Arrays.fill(tones, (byte) 255);
        for (int y = 12; y < 52; y++) {
            for (int x = 12; x < 52; x++) {
                tones[y * w + x] = (byte) (x < 32 ? 0 : 136);
                alpha[y * w + x] = (byte) 255;
            }
        }
        CustomShape.Raster src = CustomShape.cropToOpaque(new CustomShape.Raster(w, h, tones, alpha, true));
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        SnstkCodec.encode(Collections.singletonList(new SnstkCodec.StickerEntry("Test Star", src)), baos);

        List<SnstkCodec.StickerEntry> decoded = SnstkCodec.decode(new ByteArrayInputStream(baos.toByteArray()));
        check(decoded.size() == 1, "Decoded .snstk must contain 1 sticker, got " + decoded.size());
        check("Test Star".equals(decoded.get(0).name), "Decoded sticker name must match");
        check(decoded.get(0).raster != null && decoded.get(0).raster.width > 40 && decoded.get(0).raster.height > 40,
                "Decoded sticker raster must preserve non-empty artwork");
    }

    private static void check(boolean ok, String msg) {
        if (!ok) throw new AssertionError(msg);
    }
}
