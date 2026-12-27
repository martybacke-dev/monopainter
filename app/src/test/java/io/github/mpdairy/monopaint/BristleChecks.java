package io.github.mpdairy.monopaint;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;

public final class BristleChecks {
    public static void main(String[] args) throws Exception {
        direction(); flowingStrands(); dryNibAndFelt(); settings();
        System.out.println("PASS: signed push/pull gating, flowing bristle strands, dry nib/felt shaders, flat-head width projection, preset persistence and TSP8 migration");
    }
    private static void direction() {
        check(BrushDirection.resolve(0,60,0,17)==0,"Downward lean gives a horizontal broad edge");
        check(BrushDirection.resolve(60,0,0,17)==90,"Rightward lean gives a vertical broad edge");
        check(BrushDirection.againstLean(0,60,0,-10)==1,"Upward motion against downward lean splays bristles");
        check(BrushDirection.againstLean(0,60,0,10)==0,"Pulling with lean does not splay");
        check(BrushDirection.againstLean(0,60,10,0)==0,"Sideways motion does not splay");
        check(BrushDirection.againstLean(0,-60,0,10)==1,"Opposite lean reverses push direction");
        check(BrushDirection.againstLean(-60,0,10,0)==1,"Horizontal signed lean is preserved");
        float diagonal=BrushDirection.againstLean(0,60,10,-10);
        check(diagonal>.7f&&diagonal<.71f,"Diagonal pushes blend smoothly");
        for(float[] v:new float[][]{{0,0,0,-1},{1,-1,0,1},{0,60,0,0},{91,0,1,0},{Float.NaN,60,1,0},{0,60,Float.NaN,0}})
            check(BrushDirection.againstLean(v[0],v[1],v[2],v[3])==0,"Upright, stationary or malformed samples cannot invent a push");
    }
    private static void flowingStrands() {
        ToolSettings round = ToolSettings.defaults(ToolSettings.Tool.BRUSH, ToolSettings.Head.ROUND)
                .size(64).minimum(12).bristles(60);
        // 1. Horizontal stroke produces horizontal streaks (vertical transitions >> horizontal transitions).
        ToneDocument hDoc = new ToneDocument(240, 240);
        hDoc.begin();
        BristleStrands hStrands = new BristleStrands(round, hDoc.width, hDoc.height, false, 1001);
        BristleStrands.MaskSink hSink = (mask, stride, left, top, w, h, p, d, r) -> hDoc.paintMask(mask, stride, left, top, w, h, 0);
        for (int i = 0; i <= 20; i++) hStrands.sample(20 + i * 10f, 120f, 28f, 0f, 0.8f, hSink);
        hStrands.finish(hSink);
        hDoc.finish();
        int[] hTrans = countTransitions(hDoc, 36, 92, 204, 148);
        check(hTrans[1] > hTrans[0] * 2.5, "Horizontal stroke bristles flow horizontally (vTrans=" + hTrans[1] + ", hTrans=" + hTrans[0] + ")");
        check(hTrans[2] > 500 && hTrans[3] > 200, "Horizontal stroke has both ink and bristle gaps");

        // 2. Vertical stroke with the exact same brush produces vertical streaks.
        ToneDocument vDoc = new ToneDocument(240, 240);
        vDoc.begin();
        BristleStrands vStrands = new BristleStrands(round, vDoc.width, vDoc.height, false, 1001);
        BristleStrands.MaskSink vSink = (mask, stride, left, top, w, h, p, d, r) -> vDoc.paintMask(mask, stride, left, top, w, h, 0);
        for (int i = 0; i <= 20; i++) vStrands.sample(120f, 20 + i * 10f, 28f, 0f, 0.8f, vSink);
        vStrands.finish(vSink);
        vDoc.finish();
        int[] vTrans = countTransitions(vDoc, 92, 36, 148, 204);
        check(vTrans[0] > vTrans[1] * 2.5, "Vertical stroke bristles flow vertically (hTrans=" + vTrans[0] + ", vTrans=" + vTrans[1] + ")");

        // 3. Per-stroke random seeds produce different bristle patterns along the same path.
        ToneDocument r1 = new ToneDocument(200, 120), r2 = new ToneDocument(200, 120);
        int seed1 = BristleStrands.nextStrokeSeed(), seed2 = BristleStrands.nextStrokeSeed();
        check(seed1 != seed2, "Consecutive stroke seeds differ");
        drawLine(r1, round, seed1, false);
        drawLine(r2, round, seed2, false);
        int diffs = 0;
        for (int y = 20; y < 100; y++) for (int x = 20; x < 180; x++)
            if (r1.compositeTone(x, y) != r2.compositeTone(x, y)) diffs++;
        check(diffs > 200, "Different stroke seeds produce distinct bristle layouts");

        // 4. Curved turn and hairpin reversal keep bristle texture without clipping or crashing.
        ToneDocument curveDoc = new ToneDocument(240, 240);
        curveDoc.begin();
        BristleStrands curve = new BristleStrands(round, curveDoc.width, curveDoc.height, false, 2026);
        BristleStrands.MaskSink cSink = (mask, stride, left, top, w, h, p, d, r) -> curveDoc.paintMask(mask, stride, left, top, w, h, 0);
        for (int i = 0; i <= 20; i++) {
            double a = i * Math.PI / 20.0;
            curve.sample(120f + (float) Math.cos(a) * 60f, 120f + (float) Math.sin(a) * 60f, 24f, 0f, 0.75f, cSink);
        }
        // Hairpin reversal back along the same line.
        for (int i = 1; i <= 10; i++) curve.sample(60f + i * 8f, 120f, 24f, 0f, 0.75f, cSink);
        curve.finish(cSink);
        curveDoc.finish();
        int[] curveStats = countTransitions(curveDoc, 30, 60, 210, 210);
        check(curveStats[2] > 1000 && curveStats[3] > 500, "Curved and reversed bristle stroke keeps ink and gaps");

        // 5. Stationary tap leaves a mark on finish() and off-canvas coordinates clamp cleanly.
        ToneDocument tapDoc = new ToneDocument(80, 80);
        tapDoc.begin();
        BristleStrands tap = new BristleStrands(round, tapDoc.width, tapDoc.height, false, 77);
        BristleStrands.MaskSink tSink = (mask, stride, left, top, w, h, p, d, r) -> tapDoc.paintMask(mask, stride, left, top, w, h, 0);
        tap.sample(40f, 40f, 18f, 0f, 0.6f, tSink);
        tap.finish(tSink);
        tapDoc.finish();
        int tapInk = 0;
        for (int y = 0; y < 80; y++) for (int x = 0; x < 80; x++) if (tapDoc.compositeTone(x, y) < 255) tapInk++;
        check(tapInk > 10, "Stationary bristle tap stamps ink on finish");

        // 6. Smooth mode produces anti-aliased edge coverage and handles out-of-bounds clamping.
        ToneDocument aaDoc = new ToneDocument(120, 120);
        aaDoc.begin();
        BristleStrands aa = new BristleStrands(round, aaDoc.width, aaDoc.height, true, 99);
        BristleStrands.MaskSink aaSink = (mask, stride, left, top, w, h, p, d, r) -> aaDoc.paintMask(mask, stride, left, top, w, h, 0);
        aa.sample(-10f, 60f, 20f, 0f, 0.7f, aaSink);
        aa.sample(130f, 60f, 20f, 0f, 0.7f, aaSink);
        aa.finish(aaSink);
        aaDoc.finish();
        int partial = 0;
        for (int y = 0; y < 120; y++) for (int x = 0; x < 120; x++) {
            int tone = aaDoc.compositeTone(x, y);
            if (tone > 0 && tone < 255) partial++;
        }
        check(partial > 50, "Smooth flowing bristles emit anti-aliased intermediate edge tones");

        // 7. Flat bristle brush respects nib/tilt angle width projection (broad across edge, thin along edge).
        ToolSettings flat = ToolSettings.defaults(ToolSettings.Tool.BRUSH, ToolSettings.Head.FLAT)
                .size(64).minimum(12).headThickness(14).bristles(55).tilt(false).angle(0);
        ToneDocument flatBroad = new ToneDocument(200, 200), flatThin = new ToneDocument(200, 200);
        flatBroad.begin();
        BristleStrands fb = new BristleStrands(flat, flatBroad.width, flatBroad.height, false, 303);
        BristleStrands.MaskSink fbSink = (mask, stride, left, top, w, h, p, d, r) -> flatBroad.paintMask(mask, stride, left, top, w, h, 0);
        for (int i = 0; i <= 16; i++) fb.sample(100f, 20 + i * 10f, 32f, 0f, 0.8f, fbSink);
        fb.finish(fbSink);
        flatBroad.finish();
        flatThin.begin();
        BristleStrands ft = new BristleStrands(flat, flatThin.width, flatThin.height, false, 303);
        BristleStrands.MaskSink ftSink = (mask, stride, left, top, w, h, p, d, r) -> flatThin.paintMask(mask, stride, left, top, w, h, 0);
        for (int i = 0; i <= 16; i++) ft.sample(20 + i * 10f, 100f, 32f, 0f, 0.8f, ftSink);
        ft.finish(ftSink);
        flatThin.finish();
        int broadInk = countTransitions(flatBroad, 50, 40, 150, 160)[2];
        int thinInk = countTransitions(flatThin, 40, 50, 160, 150)[2];
        check(broadInk > thinInk * 2.5, "Flat bristle head draws broad strokes across its edge and thin strokes along it");
    }

    private static void drawLine(ToneDocument doc, ToolSettings settings, int seed, boolean smooth) {
        doc.begin();
        BristleStrands strands = new BristleStrands(settings, doc.width, doc.height, smooth, seed);
        BristleStrands.MaskSink sink = (mask, stride, left, top, w, h, p, d, r) -> doc.paintMask(mask, stride, left, top, w, h, 0);
        for (int i = 0; i <= 16; i++) strands.sample(20 + i * 10f, 60f, 26f, 0f, 0.8f, sink);
        strands.finish(sink);
        doc.finish();
    }

    /** Returns {horizontalTransitions, verticalTransitions, inkPixels, gapPixels}. */
    private static int[] countTransitions(ToneDocument doc, int x0, int y0, int x1, int y1) {
        int hTrans = 0, vTrans = 0, ink = 0, gaps = 0;
        for (int y = y0; y < y1; y++) {
            for (int x = x0; x < x1; x++) {
                boolean dark = doc.compositeTone(x, y) < 128;
                if (dark) ink++; else gaps++;
                if (x + 1 < x1 && dark != (doc.compositeTone(x + 1, y) < 128)) hTrans++;
                if (y + 1 < y1 && dark != (doc.compositeTone(x, y + 1) < 128)) vTrans++;
            }
        }
        return new int[]{hTrans, vTrans, ink, gaps};
    }

    private static void dryNibAndFelt() {
        // 1. Dry nib at 0% leaves solid mask untouched; 60% breaks up crisply with voids.
        ToolSettings wetPen = ToolSettings.defaults(ToolSettings.Tool.BRUSH, ToolSettings.Head.ROUND).size(24).minimum(8).bristles(0);
        ToolSettings dryPen = wetPen.bristles(60);
        int w = 64, h = 64;
        int[] solid = new int[w * h];
        java.util.Arrays.fill(solid, 0xFF000000);
        DryNibTexture wetTex = new DryNibTexture(BrushCatalog.DryMode.DRY_NIB, wetPen, 42);
        wetTex.advanceSample(10, 32, 12, 0);
        wetTex.advanceSample(30, 32, 12, 0);
        wetTex.apply(solid, w, 0, 0, w, h, 0.5f, PaperTexture.Config.NONE, null);
        check(countInked(solid) == w * h, "0% dryness leaves mask completely solid");

        // 2. Faster strokes skip more ink than slow strokes; firmer pressure recovers ink.
        int[] slowMask = new int[w * h], fastMask = new int[w * h], hardMask = new int[w * h];
        java.util.Arrays.fill(slowMask, 0xFF000000);
        java.util.Arrays.fill(fastMask, 0xFF000000);
        java.util.Arrays.fill(hardMask, 0xFF000000);

        DryNibTexture slowTex = new DryNibTexture(BrushCatalog.DryMode.DRY_NIB, dryPen, 123);
        for (int i = 0; i < 10; i++) slowTex.advanceSample(10 + i * 1.5f, 32, 12, 0);
        slowTex.setSegment(32, 32, 12, 0);
        slowTex.apply(slowMask, w, 0, 0, w, h, 0.25f, PaperTexture.Config.NONE, null);

        DryNibTexture fastTex = new DryNibTexture(BrushCatalog.DryMode.DRY_NIB, dryPen, 123);
        for (int i = 0; i < 10; i++) fastTex.advanceSample(10 + i * 24f, 32, 12, 0);
        fastTex.setSegment(32, 32, 12, 0);
        fastTex.apply(fastMask, w, 0, 0, w, h, 0.25f, PaperTexture.Config.NONE, null);

        DryNibTexture hardTex = new DryNibTexture(BrushCatalog.DryMode.DRY_NIB, dryPen, 123);
        for (int i = 0; i < 10; i++) hardTex.advanceSample(10 + i * 24f, 32, 12, 0);
        hardTex.setSegment(32, 32, 12, 0);
        hardTex.apply(hardMask, w, 0, 0, w, h, 0.95f, PaperTexture.Config.NONE, null);

        int slowInk = countInked(slowMask), fastInk = countInked(fastMask), hardInk = countInked(hardMask);
        check(slowInk < w * h && slowInk > 200, "60% dry nib creates organic voids while keeping ink (" + slowInk + ")");
        check(fastInk < slowInk, "Faster dry-nib stroke skips more ink than slow stroke (fast=" + fastInk + ", slow=" + slowInk + ")");
        check(hardInk > fastInk, "Firmer pressure recovers more ink on dry nib (hard=" + hardInk + ", light=" + fastInk + ")");

        // 3. Stroke-following dry felt marker produces directional streaks and fills in on repeated passes.
        // Move perpendicular to the flat edge (angle=0 -> vertical stroke) for the broad 48 px chisel sweep.
        ToolSettings dryMarker = ToolSettings.defaults(ToolSettings.Tool.BRUSH, ToolSettings.Head.FLAT)
                .size(54).minimum(24).headThickness(20).tilt(false).angle(0).bristles(65);
        ToneDocument feltDoc = new ToneDocument(120, 220);
        feltDoc.begin();
        BristleStrands felt1 = new BristleStrands(dryMarker, feltDoc.width, feltDoc.height, false, 701,
                PaperTexture.Config.NONE, BrushCatalog.DryMode.DRY_FELT);
        BristleStrands.MaskSink feltSink = (mask, stride, left, top, mw, mh, p, d, r) -> feltDoc.paintMask(mask, stride, left, top, mw, mh, 0);
        for (int i = 0; i <= 16; i++) felt1.sample(60f, 20 + i * 10f, 24f, 0f, 0.5f, feltSink);
        felt1.finish(feltSink);
        feltDoc.finish();
        int pass1Ink = countTransitions(feltDoc, 30, 30, 90, 190)[2];
        check(pass1Ink > 800 && pass1Ink < 60 * 160 - 800, "Dry felt pass 1 has both ink and dry skips (" + pass1Ink + ")");

        // Two more passes over the exact same path must progressively fill in the gaps.
        for (int seed : new int[]{702, 703}) {
            feltDoc.begin();
            BristleStrands feltNext = new BristleStrands(dryMarker, feltDoc.width, feltDoc.height, false, seed,
                    PaperTexture.Config.NONE, BrushCatalog.DryMode.DRY_FELT);
            for (int i = 0; i <= 16; i++) feltNext.sample(60f, 20 + i * 10f, 24f, 0f, 0.5f, feltSink);
            feltNext.finish(feltSink);
            feltDoc.finish();
        }
        int pass3Ink = countTransitions(feltDoc, 30, 30, 90, 190)[2];
        check(pass3Ink > pass1Ink + 800, "Repeated dry-felt passes fill in gaps (pass1=" + pass1Ink + ", pass3=" + pass3Ink + ")");

        // 4. Narrow dry pen with different per-stroke seeds also fills in when re-traced.
        int[] penPass1 = new int[w * h], penPass2 = new int[w * h];
        java.util.Arrays.fill(penPass1, 0xFF000000);
        java.util.Arrays.fill(penPass2, 0xFF000000);
        DryNibTexture p1 = new DryNibTexture(BrushCatalog.DryMode.DRY_NIB, dryPen, 501);
        DryNibTexture p2 = new DryNibTexture(BrushCatalog.DryMode.DRY_NIB, dryPen, 999);
        for (int i = 0; i < 8; i++) {
            p1.advanceSample(10 + i * 12f, 32, 4, 0);
            p2.advanceSample(10 + i * 12f, 32, 4, 0);
        }
        p1.setSegment(32, 32, 4, 0);
        p2.setSegment(32, 32, 4, 0);
        p1.apply(penPass1, w, 0, 0, w, h, 0.4f, PaperTexture.Config.NONE, null);
        p2.apply(penPass2, w, 0, 0, w, h, 0.4f, PaperTexture.Config.NONE, null);
        int unionInk = 0, firstOnly = 0;
        for (int i = 0; i < w * h; i++) {
            boolean a = (penPass1[i] >>> 24) >= 128, b = (penPass2[i] >>> 24) >= 128;
            if (a) firstOnly++;
            if (a || b) unionInk++;
        }
        check(unionInk > firstOnly + 150, "Second dry-pen stroke fills in gaps from first stroke (first=" + firstOnly + ", union=" + unionInk + ")");
    }

    private static int countInked(int[] mask) {
        int n = 0;
        for (int px : mask) if ((px >>> 24) >= 128) n++;
        return n;
    }

    private static void settings() throws Exception {
        ToolLibrary library=new ToolLibrary();library.select(ToolSettings.Tool.WATERCOLOR);library.selectHead(ToolSettings.Head.FILBERT);
        library.edit(library.current().bristles(78).tilt(true).angle(23));ToolSettings original=library.current();
        ToolLibrary.Preset preset=library.add();
        library.selectHead(ToolSettings.Head.FLAT);check(library.current().bristles==78,"Favorite head changes preserve its settings independently of regular heads");
        library.selectHead(ToolSettings.Head.FILBERT);check(library.current().equals(original),"Returning to a favorite head preserves its texture");
        ToolLibrary restored=ToolLibrary.decode(library.encode());
        check(restored.current().equals(original)&&restored.activeId().equals(preset.id),"Custom texture survives restart");
        ToolSettings edited=original.size(100).minimum(7).options(11,true,false).hardness(20).softness(30).tolerance(40).strength(50)
                .pressureResponse(60).angle(75).head(ToolSettings.Head.FLAT).tilt(true);
        check(edited.bristles==78&&original.maximum==64,"Every immutable settings edit retains texture");
        for(int invalid:new int[]{-1,101})try{original.bristles(invalid);throw new AssertionError("Invalid texture accepted");}catch(IllegalArgumentException expected){}

        ByteArrayOutputStream bytes=new ByteArrayOutputStream();DataOutputStream out=new DataOutputStream(bytes);out.writeInt(0x54535038);
        for(int tool=0;tool<6;tool++)writeOld(out,ToolSettings.defaults(ToolSettings.Tool.values()[tool]).angle(23));
        for(ToolSettings.Tool tool:new ToolSettings.Tool[]{ToolSettings.Tool.BRUSH,ToolSettings.Tool.WATERCOLOR})
            for(ToolSettings.Head head:ToolSettings.Head.values())writeOld(out,ToolSettings.defaults(tool).head(head).angle(23));
        ToolSettings old=ToolSettings.defaults(ToolSettings.Tool.WATERCOLOR).head(ToolSettings.Head.FLAT).tilt(true).size(91).angle(23);
        writeOld(out,old);out.writeUTF(preset.id);out.writeInt(1);out.writeUTF(preset.id);out.writeUTF("Old flat");writeOld(out,old);out.flush();
        ToolLibrary migrated=ToolLibrary.decode(bytes.toByteArray());
        check(migrated.current().equals(old.automaticHead())&&migrated.current().bristles==0&&migrated.activeId().equals(preset.id),"TSP8 preserves shape/custom identity with automatic tilt and no angle offset");
        check(ToolLibrary.decode(migrated.encode()).current().equals(old.automaticHead()),"Migrated texture defaults survive another save");
    }
    private static void writeOld(DataOutputStream out,ToolSettings s) throws Exception {
        out.writeByte(s.tool.ordinal());out.writeInt(s.maximum);out.writeInt(s.tip);out.writeInt(s.softness);out.writeBoolean(s.tilt);
        out.writeInt(s.hardness);out.writeInt(s.minimum);out.writeInt(s.tolerance);out.writeInt(s.strength);out.writeInt(s.pressureResponse);
        out.writeByte(s.head.ordinal());out.writeInt(s.angle);
    }
    private static void check(boolean pass,String message) { if(!pass)throw new AssertionError(message); }
}
