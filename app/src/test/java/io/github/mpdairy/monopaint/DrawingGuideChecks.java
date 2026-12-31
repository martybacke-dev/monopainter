package io.github.mpdairy.monopaint;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Pure-Java checks for {@link DrawingGuide}, {@link StrokeGuide}, TSM6 per-page persistence,
 * canvas expansion translation, and page duplication.
 */
public final class DrawingGuideChecks {
    public static void main(String[] args) throws Exception {
        checkOrthogonalGuidedStrokes();
        checkIsometricGuidedStrokes();
        checkPerspectiveGuidedStrokes();
        checkCurvilinearGuidedStrokes();
        checkHiddenButLockedAndShortTap();
        checkHandlesAndControls();
        checkPersistenceAndDuplication();
        System.out.println("PASS: DrawingGuideChecks (all 6 grid types, 3 curvilinear variants, stroke locking, handles, TSM6 codec, expand & page duplication)");
    }

    private static void checkOrthogonalGuidedStrokes() {
        DrawingGuide.Config cfg = DrawingGuide.Config.NONE
                .withType(DrawingGuide.Type.ORTHOGONAL, 1000, 1000)
                .withVisible(true, 1000, 1000)
                .withLocked(true, 1000, 1000);
        // Start between grid lines at (137, 243) and drag horizontally with slight vertical wobble
        List<float[]> pts = runStroke(cfg, 1000, 1000, new float[][]{
                {137f, 243f}, {145f, 244f}, {160f, 246f}, {220f, 251f}, {300f, 238f}
        });
        check(pts.size() == 5, "All samples including buffered start should emit");
        for (float[] p : pts) {
            check(Math.abs(p[1] - 243f) < 1e-3f, "Horizontal orthogonal guide must keep y=243, got " + p[1]);
        }

        // Rotated 30° orthogonal grid: drag along the 30° axis
        DrawingGuide.Config rot = cfg.withAngleDeg(30f);
        double rad = Math.toRadians(30.0);
        float cos = (float) Math.cos(rad), sin = (float) Math.sin(rad);
        List<float[]> rotPts = runStroke(rot, 1000, 1000, new float[][]{
                {200f, 300f},
                {200f + 20f * cos, 300f + 20f * sin + 2f},
                {200f + 80f * cos, 300f + 80f * sin - 5f}
        });
        for (float[] p : rotPts) {
            float perp = -(p[0] - 200f) * sin + (p[1] - 300f) * cos;
            check(Math.abs(perp) < 1e-3f, "Rotated 30° grid must project cleanly onto rotated axis");
        }
    }

    private static void checkIsometricGuidedStrokes() {
        DrawingGuide.Config cfg = DrawingGuide.Config.NONE
                .withType(DrawingGuide.Type.ISOMETRIC, 1000, 1000)
                .withLocked(true, 1000, 1000)
                .withIsoAngleDeg(30f)
                .withIsoVerticals(true);
        // Drag near +30°
        List<float[]> diag = runStroke(cfg, 1000, 1000, new float[][]{
                {400f, 400f}, {420f, 412f}, {486.6025f, 452f}
        });
        double rad = Math.toRadians(30.0);
        for (float[] p : diag) {
            float perp = (float) (-(p[0] - 400f) * Math.sin(rad) + (p[1] - 400f) * Math.cos(rad));
            check(Math.abs(perp) < 1e-2f, "Isometric +30° stroke should lock to 30° axis");
        }
        // Drag vertically
        List<float[]> vert = runStroke(cfg, 1000, 1000, new float[][]{
                {400f, 400f}, {401f, 425f}, {404f, 500f}
        });
        for (float[] p : vert) {
            check(Math.abs(p[0] - 400f) < 1e-3f, "Isometric vertical stroke should lock to x=400");
        }
    }

    private static void checkPerspectiveGuidedStrokes() {
        // 1-Point Perspective: VP1 at (500, 450)
        DrawingGuide.Config p1 = DrawingGuide.Config.NONE
                .withType(DrawingGuide.Type.PERSPECTIVE_1PT, 1000, 1000)
                .withLocked(true, 1000, 1000);
        // Start at (200, 750) -> vector toward VP1 (500, 450) is (+300, -300) = 45° up-right
        List<float[]> ray = runStroke(p1, 1000, 1000, new float[][]{
                {200f, 750f}, {225f, 722f}, {300f, 640f}
        });
        for (float[] p : ray) {
            // Distance to line through (200,750) and (500,450): x + y = 950
            check(Math.abs((p[0] + p[1]) - 950f) < 1e-2f, "1-Pt perspective ray must aim directly at VP1");
        }

        // 2-Point Perspective: VP1 at (120, 450), VP2 at (880, 450)
        DrawingGuide.Config p2 = DrawingGuide.Config.NONE
                .withType(DrawingGuide.Type.PERSPECTIVE_2PT, 1000, 1000)
                .withLocked(true, 1000, 1000);
        List<float[]> ray2 = runStroke(p2, 1000, 1000, new float[][]{
                {500f, 650f}, {538f, 631f}, {620f, 580f}
        });
        // Line through (500, 650) and VP2 (880, 450)
        float dx = 880f - 500f, dy = 450f - 650f;
        float len = (float) Math.hypot(dx, dy);
        for (float[] p : ray2) {
            float cross = Math.abs((p[0] - 500f) * dy - (p[1] - 650f) * dx) / len;
            check(cross < 1e-2f, "2-Pt perspective ray must aim directly at VP2");
        }

        // 3-Point Perspective: VP3 at (500, 920)
        DrawingGuide.Config p3 = DrawingGuide.Config.NONE
                .withType(DrawingGuide.Type.PERSPECTIVE_3PT, 1000, 1000)
                .withLocked(true, 1000, 1000);
        List<float[]> ray3 = runStroke(p3, 1000, 1000, new float[][]{
                {300f, 200f}, {308f, 230f}, {345f, 360f}
        });
        float dx3 = 500f - 300f, dy3 = 920f - 200f;
        float len3 = (float) Math.hypot(dx3, dy3);
        for (float[] p : ray3) {
            float cross = Math.abs((p[0] - 300f) * dy3 - (p[1] - 200f) * dx3) / len3;
            check(cross < 1e-2f, "3-Pt perspective ray must aim directly at VP3");
        }
    }

    private static void checkCurvilinearGuidedStrokes() {
        // 5-Point Fisheye: center (500, 500), radius 400
        DrawingGuide.Config fish = DrawingGuide.Config.NONE
                .withType(DrawingGuide.Type.CURVILINEAR, 1000, 1000)
                .withCurvilinearVariant(DrawingGuide.CurvilinearVariant.FISHEYE_5PT)
                .withRadius(400f)
                .withLocked(true, 1000, 1000);
        // Anchor at (500, 700) -> local (0, +200). Horizontal arc circle passes through (-400,0), (+400,0), (0,200).
        // k = (40000 - 160000) / 400 = -300, r = hypot(400, -300) = 500 -> page center (500, 200), r = 500.
        List<float[]> arcPts = runStroke(fish, 1000, 1000, new float[][]{
                {500f, 700f}, {530f, 698f}, {650f, 670f}, {800f, 595f}
        });
        for (float[] p : arcPts) {
            float dist = (float) Math.hypot(p[0] - 500f, p[1] - 200f);
            check(Math.abs(dist - 500f) < 1e-2f, "5-Pt fisheye horizontal arc must lie on exact circle r=500, got " + dist);
        }

        // 4-Point Vertical Cylindrical: straight horizontals + curved verticals
        DrawingGuide.Config cylV = fish.withCurvilinearVariant(DrawingGuide.CurvilinearVariant.CYLINDER_4PT_V);
        List<float[]> hLine = runStroke(cylV, 1000, 1000, new float[][]{
                {500f, 700f}, {530f, 702f}, {650f, 695f}
        });
        for (float[] p : hLine) {
            check(Math.abs(p[1] - 700f) < 1e-3f, "4-Pt vertical cylindrical horizontal stroke must stay straight");
        }

        // 4-Point Horizontal Panoramic: straight verticals + curved horizontals
        DrawingGuide.Config cylH = fish.withCurvilinearVariant(DrawingGuide.CurvilinearVariant.CYLINDER_4PT_H);
        List<float[]> vLine = runStroke(cylH, 1000, 1000, new float[][]{
                {700f, 500f}, {702f, 530f}, {695f, 650f}
        });
        for (float[] p : vLine) {
            check(Math.abs(p[0] - 700f) < 1e-3f, "4-Pt horizontal panoramic vertical stroke must stay straight");
        }
    }

    private static void checkHiddenButLockedAndShortTap() {
        // Hidden grid + locked guide must still guide strokes!
        DrawingGuide.Config hiddenLocked = DrawingGuide.Config.NONE
                .withType(DrawingGuide.Type.ORTHOGONAL, 800, 800)
                .withVisible(false, 800, 800)
                .withLocked(true, 800, 800);
        check(!hiddenLocked.visible && hiddenLocked.locked, "Hidden+locked state must be independent");
        List<float[]> pts = runStroke(hiddenLocked, 800, 800, new float[][]{
                {100f, 100f}, {130f, 104f}, {200f, 112f}
        });
        for (float[] p : pts) {
            check(Math.abs(p[1] - 100f) < 1e-3f, "Hidden but locked grid must still constrain strokes");
        }

        // Short tap (< lock distance) must emit its dot on finish
        List<float[]> tap = runStroke(hiddenLocked, 800, 800, new float[][]{{150f, 250f}, {151f, 251f}});
        check(tap.size() == 2, "Short tap must flush buffered samples on pen-up");
    }

    private static void checkHandlesAndControls() {
        DrawingGuide.Config p2 = DrawingGuide.Config.NONE
                .withType(DrawingGuide.Type.PERSPECTIVE_2PT, 1000, 1000)
                .withVisible(true, 1000, 1000)
                .withLockHorizon(true);
        List<DrawingGuide.Handle> handles = p2.handles(1000, 1000);
        check(handles.size() == 2, "2-Pt perspective must expose 2 VP handles");
        DrawingGuide.Handle vp1 = handles.get(0);
        check(p2.hitHandle(vp1.x + 5f, vp1.y - 5f, 30f, 1000, 1000) == DrawingGuide.HANDLE_VP1, "Hit test must find VP1");
        DrawingGuide.Config moved = p2.moveHandle(DrawingGuide.HANDLE_VP1, -250f, 380f, 1000, 1000);
        check(moved.vp1X == -250f && moved.vp1Y == 380f, "VP1 must allow dragging off-canvas");
        check(moved.vp2Y == 380f, "Locked horizon must keep VP2.y aligned with VP1.y");

        DrawingGuide.Config spread = moved.withVpSpread(1200f);
        float dist = (float) Math.hypot(spread.vp2X - spread.vp1X, spread.vp2Y - spread.vp1Y);
        check(Math.abs(dist - 2400f) < 1e-2f, "VP spread must position VP1 and VP2 at 2*halfSpread apart");
    }

    private static void checkPersistenceAndDuplication() throws Exception {
        // Default unconfigured doc stays legacy TSM3/4/5 (isStored == false)
        ToneDocument plain = new ToneDocument(120, 100);
        check(!plain.guide().isStored(), "Fresh page must have unconfigured guide");

        // Configured TSM6 round-trip with PaperTexture + Guide
        ToneDocument doc = new ToneDocument(120, 100);
        doc.setPaperTexture(new PaperTexture.Config(PaperTexture.Type.COLD_PRESS, 65, 110));
        DrawingGuide.Config g = DrawingGuide.Config.NONE
                .withType(DrawingGuide.Type.CURVILINEAR, 120, 100)
                .withCurvilinearVariant(DrawingGuide.CurvilinearVariant.CYLINDER_4PT_H)
                .withVisible(true, 120, 100)
                .withLocked(true, 120, 100)
                .withAboveArtwork(false)
                .withOpacity(8)
                .withLineThickness(5)
                .withCurvilinearBands(12)
                .withAngleDeg(15f);
        doc.setGuide(g);
        check(doc.guide().opacity == 8, "Opacity below legacy 20% must be supported down to " + DrawingGuide.MIN_OPACITY);
        check(doc.guide().lineThickness == 5, "Line thickness must be preserved");
        check(!g.sameRaster(g.withLineThickness(3)), "Changing line thickness must invalidate raster cache");
        check(g.withLineThickness(99).lineThickness == DrawingGuide.MAX_LINE_THICKNESS, "Line thickness clamps to max");
        check(g.withLineThickness(0).lineThickness == DrawingGuide.MIN_LINE_THICKNESS, "Line thickness clamps to min");

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        DocumentCodec.write(out, doc.layerSnapshot());
        ToneDocument loaded = DocumentCodec.read(new ByteArrayInputStream(out.toByteArray()));
        check(loaded.paperTexture().equals(doc.paperTexture()), "TSM6 must preserve paper texture");
        check(loaded.guide().equals(doc.guide()), "TSM6 must round-trip full guide configuration");

        // Expand canvas must shift guide control points by (left, top)
        float oldOx = loaded.guide().originX, oldOy = loaded.guide().originY;
        loaded.expand(20, 30, 10, 10);
        check(Math.abs(loaded.guide().originX - (oldOx + 20f)) < 1e-3f
                && Math.abs(loaded.guide().originY - (oldOy + 30f)) < 1e-3f,
                "Canvas expand must translate guide coordinates");

        // Duplicating a page in DrawingBook must carry its guide configuration to the duplicate
        DrawingBook book = new DrawingBook(loaded);
        book.duplicatePage();
        check(book.count() == 2 && book.index() == 1, "Duplicate page must select the new copy");
        check(book.current().guide().equals(loaded.guide()),
                "Duplicated page must preserve the page's guide configuration");
    }

    private static List<float[]> runStroke(DrawingGuide.Config cfg, int w, int h, float[][] raw) {
        StrokeGuide guide = new StrokeGuide();
        ArrayList<float[]> emitted = new ArrayList<>();
        StrokeGuide.SampleSink sink = (x, y, p, tx, ty) -> emitted.add(new float[]{x, y, p});
        guide.begin(cfg, w, h, raw[0][0], raw[0][1], 12f);
        for (float[] pt : raw) {
            guide.feed(pt[0], pt[1], 0.5f, 0f, 0f, sink);
        }
        guide.finish(sink);
        return emitted;
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
