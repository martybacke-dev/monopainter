package io.github.mpdairy.monopaint;

import java.util.List;

/** Pure-Java host checks for {@link BrushCatalog}, {@link BrushSlots}, and {@link BrushSystemCodec}. */
public final class BrushSystemChecks {
    public static void main(String[] args) throws Exception {
        testCatalogDefaultsAndFavorites();
        testGlobalEditResetAndCopy();
        testLegacyMigration();
        testSlotsAndSubBrushes();
        testSlotReordering();
        testSlotCountResizePreservesHiddenSlots();
        testDeleteFallback();
        testNewEngineExtensionsAndFixedAngle();
        testCrossHatchBrushes();
        testDoodleDotsCutOutAndRibbonBrushes();
        testGridAndTubeBrushes();
        testDash45DenimiteToneShaderAndTextureBrushes();
        testOilPaintEligibility();
        testTechnicalFinelinerBehavior();
        testCodecRoundTripAndCorruption();
        System.out.println("Brush system checks passed");
    }

    private static void testCatalogDefaultsAndFavorites() {
        BrushCatalog catalog = new BrushCatalog();
        check(catalog.entries().size() == 59, "Should seed 59 built-in brushes (47 curated + 4 Note + 8 Legacy), got " + catalog.entries().size());
        check(catalog.categories().size() == 8
                        && catalog.categories().get(0).equals(BrushCatalog.CATEGORY_INKING)
                        && catalog.categories().get(1).equals(BrushCatalog.CATEGORY_DRY_MEDIA)
                        && catalog.categories().get(2).equals(BrushCatalog.CATEGORY_MARKERS)
                        && catalog.categories().get(3).equals(BrushCatalog.CATEGORY_PAINT)
                        && catalog.categories().get(4).equals(BrushCatalog.CATEGORY_WATERCOLOR)
                        && catalog.categories().get(5).equals(BrushCatalog.CATEGORY_TEXTURE)
                        && catalog.categories().get(6).equals(BrushCatalog.CATEGORY_SUPERNOTE_NOTE)
                        && catalog.categories().get(7).equals(BrushCatalog.CATEGORY_LEGACY),
                "Built-ins should be ordered across all 8 categories");
        check(catalog.inCategory(BrushCatalog.CATEGORY_INKING).size() == 6, "Inking & Pens should have 6 brushes");
        check(catalog.inCategory(BrushCatalog.CATEGORY_DRY_MEDIA).size() == 12, "Pencils & Dry Media should have 12 brushes");
        check(catalog.inCategory(BrushCatalog.CATEGORY_MARKERS).size() == 4, "Markers & Highlighters should have 4 brushes");
        for (BrushCatalog.BrushEntry m : catalog.inCategory(BrushCatalog.CATEGORY_MARKERS)) {
            check(m.monoline && m.settings.minimum == m.settings.maximum,
                    "All Markers & Highlighters should have fixed width: " + m.name);
        }
        check(catalog.inCategory(BrushCatalog.CATEGORY_PAINT).size() == 5, "Paint & Bristle should have 5 brushes");
        check(catalog.inCategory(BrushCatalog.CATEGORY_WATERCOLOR).size() == 4, "Watercolor & Washes should have 4 brushes");
        check(catalog.inCategory(BrushCatalog.CATEGORY_TEXTURE).size() == 16, "Airbrush, Stipple & Texture should have 16 brushes");
        check(catalog.inCategory(BrushCatalog.CATEGORY_SUPERNOTE_NOTE).size() == 4, "Supernote Note category should have 4 brushes");
        check(catalog.inCategory(BrushCatalog.CATEGORY_LEGACY).size() == 8, "Legacy category should have 8 brushes");
        check(catalog.favorites().isEmpty(), "No favorites initially");

        BrushCatalog.BrushEntry needle = catalog.require(BrushCatalog.ID_NOTE_NEEDLE_PEN);
        check(needle.monoline && needle.iconKind == BrushCatalog.IconKind.NEEDLE_PEN
                        && needle.noteProfile != null && needle.noteProfile.presetCount() == 4
                        && needle.settings.minimum == needle.settings.maximum,
                "Needle-point Pen should be fixed-width with 4 presets");
        // Verify exact Needle-point mm jumps: 0.1..1.0 by 0.1, then 1.5, then 2.0.
        needle.noteProfile.selectPreset(2); // default 1.0
        check(needle.noteProfile.activeWidthTenths() == 10, "Needle preset 2 starts at 1.0 mm");
        check(needle.noteProfile.stepWidth(1) && needle.noteProfile.activeWidthTenths() == 15, "1.0 jumps to 1.5");
        check(needle.noteProfile.stepWidth(1) && needle.noteProfile.activeWidthTenths() == 20, "1.5 jumps to 2.0");
        check(!needle.noteProfile.stepWidth(1), "Cannot step above 2.0");
        needle.noteProfile.setActiveShade(162);
        check(needle.noteProfile.activeShade() == 162, "Preset stores its own shade");
        catalog.reset(needle.id);
        check(!needle.isModified() && needle.noteProfile.activeWidthTenths() == 3, "Reset restores Needle-point defaults");

        BrushCatalog.BrushEntry marker = catalog.require(BrushCatalog.ID_NOTE_MARKER);
        check(!marker.monoline && marker.iconKind == BrushCatalog.IconKind.MARKER
                        && marker.noteProfile != null && !marker.noteProfile.hasWidthControls()
                        && marker.settings.minimum < marker.settings.maximum
                        && marker.settings.head == ToolSettings.Head.FLAT,
                "Marker should be pressure-sensitive flat with no width presets");

        BrushCatalog.BrushEntry ink = catalog.require(BrushCatalog.ID_NOTE_INK_PEN);
        check(!ink.monoline && ink.iconKind == BrushCatalog.IconKind.INK_PEN
                        && ink.noteProfile != null && ink.noteProfile.presetCount() == 3,
                "Ink Pen should be pressure-sensitive with 3 presets");
        check(NotePenProfile.allowedSteps(NotePenProfile.Kind.INK_PEN)[0] == 3, "Ink Pen starts at 0.3 mm");

        BrushCatalog.BrushEntry callig = catalog.require(BrushCatalog.ID_NOTE_CALLIGRAPHY_PEN);
        check(!callig.monoline && callig.iconKind == BrushCatalog.IconKind.CALLIGRAPHY_PEN
                        && callig.noteProfile != null && callig.noteProfile.presetCount() == 3
                        && callig.settings.minimum < callig.settings.maximum,
                "Calligraphy Pen should be pressure-sensitive directional pen with 3 presets");
        check(NotePenProfile.allowedSteps(NotePenProfile.Kind.CALLIGRAPHY_PEN)[0] == 5, "Calligraphy Pen starts at 0.5 mm");
        float downFactor = NotePenProfile.calligraphyDirectionFactor(0f, 10f, 0f, 1f);
        float upFactor = NotePenProfile.calligraphyDirectionFactor(0f, -10f, 0f, 1f);
        float crossFactor = NotePenProfile.calligraphyDirectionFactor(10f, 0f, 0f, 1f);
        check(downFactor > upFactor && upFactor > crossFactor,
                "Calligraphy width must be down > up > cross (got " + downFactor + ", " + upFactor + ", " + crossFactor + ")");
        // Rotated 90 degrees: physical down is (+1, 0) in page space.
        float rotDown = NotePenProfile.calligraphyDirectionFactor(10f, 0f, 1f, 0f);
        float rotCross = NotePenProfile.calligraphyDirectionFactor(0f, 10f, 1f, 0f);
        check(Math.abs(rotDown - downFactor) < 1e-4f && Math.abs(rotCross - crossFactor) < 1e-4f,
                "Calligraphy direction must honor rotated screen down vector");

        BrushCatalog.BrushEntry markerCopy = catalog.copy(marker.id, "Thin Marker");
        check(!markerCopy.monoline && markerCopy.iconKind == BrushCatalog.IconKind.MARKER
                        && markerCopy.noteProfile != null,
                "Copy should preserve iconKind and NotePenProfile");
        catalog.delete(markerCopy.id);

        catalog.setFavorite(BrushCatalog.ID_PENCIL, true);
        catalog.setFavorite(BrushCatalog.ID_AIRBRUSH, true);
        List<BrushCatalog.BrushEntry> favs = catalog.favorites();
        check(favs.size() == 2, "Expected 2 favorites");
        check(favs.get(0).id.equals(BrushCatalog.ID_PENCIL) || favs.get(1).id.equals(BrushCatalog.ID_PENCIL),
                "Favorites should include pencil");
        catalog.setFavorite(BrushCatalog.ID_PENCIL, false);
        check(catalog.favorites().size() == 1, "Unfavoriting should remove from favorites");
    }

    private static void testGlobalEditResetAndCopy() {
        BrushCatalog catalog = new BrushCatalog();
        BrushCatalog.BrushEntry round = catalog.require(BrushCatalog.ID_ROUND_BRUSH);
        int defaultMax = round.defaultSettings.maximum;
        check(!round.isModified(), "Built-in should start unmodified");

        catalog.edit(round.id, round.settings.size(24));
        check(round.isModified(), "Edited built-in should be marked modified");
        check(round.settings.maximum == 24, "Edit should persist on shared entry");

        BrushCatalog.BrushEntry copy = catalog.copy(round.id, "Fine Round");
        check(!copy.builtin && copy.favorite, "Copy should be custom and favorited");
        check(copy.category.equals(BrushCatalog.CATEGORY_CUSTOM), "Copy belongs in Custom category");
        check(copy.settings.maximum == 24, "Copy keeps tweaked settings");

        catalog.reset(round.id);
        check(!round.isModified() && round.settings.maximum == defaultMax, "Reset restores defaultSettings");
        check(copy.settings.maximum == 24, "Resetting source must not affect custom copy");

        catalog.rename(copy.id, "Tiny Round");
        check(copy.name.equals("Tiny Round"), "Rename should update custom brush name");
        expectThrows(() -> catalog.rename(round.id, "Other"), "Cannot rename built-in");
        expectThrows(() -> catalog.delete(round.id), "Cannot delete built-in");
    }

    private static void testLegacyMigration() {
        ToolLibrary legacy = new ToolLibrary();
        legacy.select(ToolSettings.Tool.BRUSH);
        legacy.edit(legacy.current().size(33));
        legacy.add("Sketch Brush");
        legacy.select(ToolSettings.Tool.PENCIL);
        legacy.edit(legacy.current().hardness(75));
        legacy.add("Hard Pencil");
        legacy.select(ToolSettings.Tool.FILL);
        legacy.add("My Fill");

        BrushCatalog catalog = new BrushCatalog();
        int migrated = catalog.migrateLegacyPresets(legacy);
        check(migrated == 2, "Only brush/pen/pencil/airbrush presets migrate, got " + migrated);
        check(catalog.customCount() == 2, "Expected 2 custom migrated entries");
        check(catalog.favorites().size() == 2, "Migrated presets should be favorited");
    }

    private static void testSlotsAndSubBrushes() {
        BrushSlots slots = new BrushSlots(4);
        check(slots.visibleCount() == 4, "Visible count should be 4");
        check(slots.activeSlot() == 0, "Slot 0 starts active");

        // Two slots may hold the exact same brush.
        slots.setActiveBrush(1, BrushCatalog.ID_ROUND_BRUSH);
        check(slots.activeBrushId(0).equals(BrushCatalog.ID_ROUND_BRUSH)
                && slots.activeBrushId(1).equals(BrushCatalog.ID_ROUND_BRUSH),
                "Two slots can reference the same brush");

        int added = slots.addSubBrush(0, BrushCatalog.ID_OIL_FILBERT);
        check(added == 1 && slots.slot(0).brushIds().size() == 2, "Sub-brush appended");
        check(slots.activeBrushId(0).equals(BrushCatalog.ID_OIL_FILBERT), "Added sub-brush becomes active");

        slots.selectSubBrush(0, 0);
        check(slots.activeBrushId(0).equals(BrushCatalog.ID_ROUND_BRUSH), "Switching sub-brush works");

        slots.removeSubBrush(0, 1);
        check(slots.slot(0).brushIds().size() == 1, "Sub-brush removed");
        expectThrows(() -> slots.removeSubBrush(0, 0), "Cannot remove last brush in a slot");
    }

    private static void testSlotCountResizePreservesHiddenSlots() {
        BrushSlots slots = new BrushSlots(6);
        slots.setActiveBrush(5, BrushCatalog.ID_AIRBRUSH);
        slots.selectSlot(5);

        slots.setVisibleCount(4);
        check(slots.visibleCount() == 4, "Shrunk to 4");
        check(slots.activeSlot() == 3, "Active slot clamps into visible range");

        slots.setVisibleCount(6);
        check(slots.activeBrushId(5).equals(BrushCatalog.ID_AIRBRUSH),
                "Slot 5 configuration must survive shrink/expand");
    }

    private static void testDeleteFallback() {
        BrushCatalog catalog = new BrushCatalog();
        BrushCatalog.BrushEntry custom = catalog.copy(BrushCatalog.ID_ROUND_BRUSH, "Temp Brush");
        BrushSlots slots = new BrushSlots(4);
        slots.setActiveBrush(2, custom.id);
        slots.addSubBrush(0, custom.id);

        catalog.delete(custom.id);
        slots.onBrushDeleted(custom.id, BrushCatalog.ID_ROUND_BRUSH);
        check(slots.activeBrushId(2).equals(BrushCatalog.ID_ROUND_BRUSH), "Deleted brush replaced in slot 2");
        check(slots.activeBrushId(0).equals(BrushCatalog.ID_ROUND_BRUSH), "Deleted sub-brush replaced in slot 0");
    }

    private static void testNewEngineExtensionsAndFixedAngle() {
        // Fixed nib angles must survive automaticHead().
        ToolSettings italic = ToolSettings.defaults(ToolSettings.Tool.BRUSH, ToolSettings.Head.FLAT)
                .size(28).minimum(6).headThickness(15).tilt(false).angle(40).automaticHead();
        check(!italic.tilt && italic.angle == 40 && italic.headThickness == 15,
                "Fixed nib angle must survive automaticHead()");

        // Grain differentiation in ToneDabs.pencil.
        ToneDocument fineDoc = new ToneDocument(80, 40);
        ToneDocument coarseDoc = new ToneDocument(80, 40);
        fineDoc.begin();
        ToneDabs.pencil(fineDoc, 40, 20, 32, 32, 0f, 0.7f, 0, 20, 0, false);
        fineDoc.finish();
        coarseDoc.begin();
        ToneDabs.pencil(coarseDoc, 40, 20, 32, 32, 0f, 0.7f, 0, 20, 80, false);
        coarseDoc.finish();
        int diff = 0;
        for (int y = 0; y < 40; y++) {
            for (int x = 0; x < 80; x++) {
                if (fineDoc.compositeTone(x, y) != coarseDoc.compositeTone(x, y)) diff++;
            }
        }
        check(diff > 100, "Dry-media grain must produce distinct texture (diff=" + diff + ")");

        // Scatter & spacing spread in ToolStroke for Airbrush.
        ToolSettings smoothAir = ToolSettings.defaults(ToolSettings.Tool.AIRBRUSH).size(16).minimum(10).scatter(0).spacing(0);
        ToolSettings splatterAir = ToolSettings.defaults(ToolSettings.Tool.AIRBRUSH).size(16).minimum(10).scatter(90).spacing(75);
        ToneDocument smoothDoc = new ToneDocument(160, 120);
        ToneDocument splatDoc = new ToneDocument(160, 120);
        ToolStroke s1 = new ToolStroke(smoothDoc, smoothAir, 0, false);
        ToolStroke s2 = new ToolStroke(splatDoc, splatterAir, 0, false);
        for (int i = 0; i <= 10; i++) {
            s1.sample(20 + i * 12, 60, 0.35f, 0, 0);
            s2.sample(20 + i * 12, 60, 0.35f, 0, 0);
        }
        s1.finish();
        s2.finish();
        int smoothSpread = verticalSpread(smoothDoc);
        int splatSpread = verticalSpread(splatDoc);
        check(splatSpread > smoothSpread, "Scattered airbrush should spread wider than smooth (" + splatSpread + " vs " + smoothSpread + ")");

        // Copy preserves medium mode, smoothEdges, and directionalCalligraphy.
        BrushCatalog catalog = new BrushCatalog();
        BrushCatalog.BrushEntry dipCopy = catalog.copy(BrushCatalog.ID_INK_DIP, "My Dip");
        check(dipCopy.defaultMedium == BrushCatalog.MediumMode.OPAQUE && dipCopy.smoothEdges && dipCopy.directionalCalligraphy,
                "Copy should preserve opaque medium, smooth edges, and directional calligraphy");
        BrushCatalog.BrushEntry markerCopy = catalog.copy(BrushCatalog.ID_MARKER_CHISEL, "My Chisel");
        check(markerCopy.monoline && markerCopy.settings.minimum == markerCopy.settings.maximum
                        && markerCopy.defaultMedium == BrushCatalog.MediumMode.TRANSPARENT
                        && !markerCopy.settings.tilt && markerCopy.settings.angle == 35,
                "Copy should preserve fixed width, transparent glaze, and fixed chisel angle");
        catalog.edit(BrushCatalog.ID_MARKER_ALCOHOL, catalog.require(BrushCatalog.ID_MARKER_ALCOHOL).settings.size(30).minimum(10));
        BrushCatalog.BrushEntry alcohol = catalog.require(BrushCatalog.ID_MARKER_ALCOHOL);
        check(alcohol.settings.minimum == 30 && alcohol.settings.maximum == 30,
                "Editing a fixed-width marker keeps minimum equal to maximum");
    }

    private static int verticalSpread(ToneDocument doc) {
        int minY = doc.height, maxY = -1;
        for (int y = 0; y < doc.height; y++) {
            for (int x = 0; x < doc.width; x++) {
                if (doc.compositeTone(x, y) < 255) {
                    if (y < minY) minY = y;
                    if (y > maxY) maxY = y;
                }
            }
        }
        return maxY < minY ? 0 : (maxY - minY);
    }

    private static void testCrossHatchBrushes() {
        BrushCatalog catalog = new BrushCatalog();
        BrushCatalog.BrushEntry ch1 = catalog.require(BrushCatalog.ID_TEX_CROSS_HATCH_1);
        BrushCatalog.BrushEntry ch2 = catalog.require(BrushCatalog.ID_TEX_CROSS_HATCH_2);
        check(ch1.category.equals(BrushCatalog.CATEGORY_TEXTURE) && ch1.settings.pattern == ToolSettings.Pattern.CROSS_HATCH_1 && ch1.monoline,
                "Cross Hatch 1 registered under Airbrush, Stipple & Texture");
        check(ch2.category.equals(BrushCatalog.CATEGORY_TEXTURE) && ch2.settings.pattern == ToolSettings.Pattern.CROSS_HATCH_2 && ch2.monoline,
                "Cross Hatch 2 registered under Airbrush, Stipple & Texture");

        // Verify both patterns render inked pixels with gaps (not a solid block) and scale with thickness.
        int[] ch1Small = renderHorizontal(ch1.settings.size(24).minimum(24));
        int[] ch1Large = renderHorizontal(ch1.settings.size(80).minimum(80));
        check(ch1Small[0] > 40 && ch1Small[1] > 40, "Cross Hatch 1 small draws distinct hatched ink and gaps");
        check(ch1Large[2] > ch1Small[2] + 20, "Cross Hatch 1 vertical span grows with thickness");

        int[] ch2Small = renderHorizontal(ch2.settings.size(20).minimum(20));
        int[] ch2Large = renderHorizontal(ch2.settings.size(72).minimum(72));
        check(ch2Small[0] > 40 && ch2Small[1] > 40, "Cross Hatch 2 small draws parallel lines with gaps");
        check(ch2Large[2] > ch2Small[2] + 20, "Cross Hatch 2 vertical span and line spacing grow with thickness");

        // A small sideways nib-landing wobble before moving horizontally must not orient the first stamp vertically.
        ToneDocument wobbleDoc = new ToneDocument(220, 140);
        DrawingStroke wobbleStroke = new ToolStroke(wobbleDoc, ch2.settings.size(48).minimum(48), 0, false);
        wobbleStroke.sample(60f, 70f, 0.35f, 0f, 0f);
        wobbleStroke.sample(60f, 71.2f, 0.35f, 0f, 0f); // 1.2 px vertical wobble on touch-down
        for (int x = 66; x <= 140; x += 6) wobbleStroke.sample(x, 70f, 0.35f, 0f, 0f);
        wobbleStroke.finish();
        int minY = 140, maxY = -1;
        for (int y = 0; y < wobbleDoc.height; y++) {
            for (int x = 40; x < 80; x++) {
                if (wobbleDoc.compositeTone(x, y) < 200) {
                    if (y < minY) minY = y;
                    if (y > maxY) maxY = y;
                }
            }
        }
        int startSpanY = maxY >= minY ? (maxY - minY + 1) : 0;
        // Horizontal ribbon of diameter 48 has vertical span ~44 px; a perpendicular stamp would span ~66 px.
        check(startSpanY > 30 && startSpanY <= 52, "Cross Hatch 2 first stamp stays aligned with travel despite landing wobble (got span " + startSpanY + ")");
    }

    /** Returns {inkedPixels, gapPixelsInsideVerticalSpan, verticalSpan} for a horizontal stroke. */
    private static int[] renderHorizontal(ToolSettings settings) {
        ToneDocument doc = new ToneDocument(220, 140);
        DrawingStroke stroke = new ToolStroke(doc, settings, 0, false);
        for (int x = 30; x <= 190; x += 8) stroke.sample(x, 70f, 0.35f, 0f, 0f);
        stroke.finish();
        int minY = 140, maxY = -1, inked = 0;
        for (int y = 0; y < doc.height; y++) {
            for (int x = 50; x < 170; x++) {
                if (doc.compositeTone(x, y) < 200) {
                    inked++;
                    if (y < minY) minY = y;
                    if (y > maxY) maxY = y;
                }
            }
        }
        int span = maxY >= minY ? (maxY - minY + 1) : 0;
        int gaps = span * 120 - inked;
        return new int[]{inked, gaps, span};
    }

    private static void testCodecRoundTripAndCorruption() throws Exception {
        BrushCatalog catalog = new BrushCatalog();
        catalog.setFavorite(BrushCatalog.ID_FILBERT_BRUSH, true);
        catalog.edit(BrushCatalog.ID_ROUND_BRUSH, catalog.require(BrushCatalog.ID_ROUND_BRUSH).settings.size(19));
        BrushCatalog.BrushEntry custom = catalog.copy(BrushCatalog.ID_PENCIL, "2H Sketch");
        BrushCatalog.BrushEntry customCharcoal = catalog.copy(BrushCatalog.ID_DRY_CHARCOAL, "My Charcoal");
        BrushCatalog.BrushEntry customChisel = catalog.copy(BrushCatalog.ID_MARKER_CHISEL, "My Chisel");
        BrushCatalog.BrushEntry customDip = catalog.copy(BrushCatalog.ID_INK_DIP, "My Dip");
        BrushCatalog.BrushEntry customHatch = catalog.copy(BrushCatalog.ID_TEX_CROSS_HATCH_1, "My Hatch");
        BrushCatalog.BrushEntry customHB = catalog.copy(BrushCatalog.ID_DRY_HB, "My HB Pencil");
        BrushCatalog.BrushEntry customTech = catalog.copy(BrushCatalog.ID_DRY_TECHNICAL, "My Tech Pencil");
        BrushCatalog.BrushEntry needle = catalog.require(BrushCatalog.ID_NOTE_NEEDLE_PEN);
        needle.noteProfile.selectPreset(0);
        needle.noteProfile.stepWidth(1); // 0.1 -> 0.2
        needle.noteProfile.setActiveShade(225);
        needle.settings = needle.noteProfile.toToolSettings();
        BrushCatalog.BrushEntry markerCopy = catalog.copy(BrushCatalog.ID_NOTE_MARKER, "Highlight Marker");
        markerCopy.noteProfile.setActiveShade(0);
        markerCopy.settings = markerCopy.settings.cursor(ToolSettings.CursorMode.DRAWING, true);
        needle.settings = needle.settings.cursor(ToolSettings.CursorMode.HOVER, false);
        check(markerCopy.isModified(), "Changing cursor settings on a Note pen marks entry modified");
        BrushCatalog.BrushEntry round = catalog.require(BrushCatalog.ID_ROUND_BRUSH);
        catalog.edit(round.id, round.settings.cursor(ToolSettings.CursorMode.OFF, true));

        BrushSlots slots = new BrushSlots(6);
        slots.setActiveBrush(0, custom.id);
        slots.addSubBrush(0, BrushCatalog.ID_FLAT_BRUSH);
        slots.selectSlot(3);

        byte[] encoded = BrushSystemCodec.encode(catalog, slots);
        BrushSystemCodec.Decoded decoded = BrushSystemCodec.decode(encoded);
        check(decoded.catalog.require(BrushCatalog.ID_FILBERT_BRUSH).favorite, "Favorite preserved");
        check(decoded.catalog.require(BrushCatalog.ID_ROUND_BRUSH).settings.maximum == 19
                        && decoded.catalog.require(BrushCatalog.ID_ROUND_BRUSH).settings.ignoreSystemCursor,
                "Built-in tweak and ignoreSystemCursor preserved");
        check(decoded.catalog.byId(custom.id) != null, "Custom brush preserved");
        check(decoded.catalog.require(customCharcoal.id).settings.grain == 70, "Codec v4 preserves grain");
        BrushCatalog.BrushEntry decChisel = decoded.catalog.require(customChisel.id);
        check(decChisel.defaultMedium == BrushCatalog.MediumMode.TRANSPARENT && !decChisel.settings.tilt && decChisel.settings.angle == 35
                        && decChisel.dryMode == BrushCatalog.DryMode.DRY_FELT,
                "Codec v5 preserves medium mode, fixed nib angle, and DRY_FELT mode");
        BrushCatalog.BrushEntry decDip = decoded.catalog.require(customDip.id);
        check(decDip.smoothEdges && decDip.directionalCalligraphy && decDip.dryMode == BrushCatalog.DryMode.DRY_NIB,
                "Codec v5 preserves smoothEdges, directionalCalligraphy, and DRY_NIB mode");
        check(decoded.catalog.require(BrushCatalog.ID_INK_TECHNICAL).dryMode == BrushCatalog.DryMode.DRY_NIB
                        && decoded.catalog.require(BrushCatalog.ID_INK_TECHNICAL).fixedHead(),
                "Inking & Pens built-ins use DRY_NIB and fixedHead");
        check(decoded.catalog.require(BrushCatalog.ID_MARKER_CHISEL).dryMode == BrushCatalog.DryMode.DRY_FELT
                        && decoded.catalog.require(BrushCatalog.ID_MARKER_CHISEL).fixedHead(),
                "Markers & Highlighters built-ins use DRY_FELT and fixedHead");
        check(decoded.catalog.require(BrushCatalog.ID_PAINT_DRY_BRUSH).dryMode == BrushCatalog.DryMode.BRISTLE
                        && !decoded.catalog.require(BrushCatalog.ID_PAINT_DRY_BRUSH).fixedHead(),
                "Paint & Bristle built-ins keep BRISTLE mode and flexible head");
        BrushCatalog.BrushEntry decHatch = decoded.catalog.require(customHatch.id);
        check(decHatch.settings.pattern == ToolSettings.Pattern.CROSS_HATCH_1 && decHatch.monoline,
                "Codec preserves Cross Hatch pattern and monoline flag");
        BrushCatalog.BrushEntry decHB = decoded.catalog.require(customHB.id);
        check(decHB.tiltPencil && !decHB.technicalPencil && decoded.catalog.require(BrushCatalog.ID_DRY_HB).tiltPencil,
                "Codec v7 preserves tiltPencil flag on built-in and copied drawing pencils");
        BrushCatalog.BrushEntry decTech = decoded.catalog.require(customTech.id);
        check(decTech.technicalPencil && decTech.monoline && decTech.tiltPencil
                        && decoded.catalog.require(BrushCatalog.ID_DRY_TECHNICAL).technicalPencil,
                "Codec v7 preserves technicalPencil flag on built-in and copied Technical Pencil");
        testTiltPencilBehavior(decoded.catalog.require(BrushCatalog.ID_DRY_HB).settings);
        testTechnicalPencilBehavior(decoded.catalog);
        BrushCatalog.BrushEntry decodedNeedle = decoded.catalog.require(BrushCatalog.ID_NOTE_NEEDLE_PEN);
        check(decodedNeedle.noteProfile.activeIndex() == 0
                        && decodedNeedle.noteProfile.activeWidthTenths() == 2
                        && decodedNeedle.noteProfile.activeShade() == 225
                        && decodedNeedle.settings.cursorMode == ToolSettings.CursorMode.HOVER,
                "Codec v3 should preserve built-in NotePenProfile presets, shades, and cursor mode");
        BrushCatalog.BrushEntry decodedMarker = decoded.catalog.require(markerCopy.id);
        check(decodedMarker.iconKind == BrushCatalog.IconKind.MARKER
                        && decodedMarker.noteProfile != null
                        && decodedMarker.noteProfile.activeShade() == 0
                        && decodedMarker.settings.cursorMode == ToolSettings.CursorMode.DRAWING
                        && decodedMarker.settings.ignoreSystemCursor,
                "Codec v3 should preserve custom NotePenProfile and cursor settings");
        check(decoded.slots.visibleCount() == 6, "Slot count preserved");
        check(decoded.slots.activeSlot() == 3, "Active slot preserved");
        check(decoded.slots.slot(0).brushIds().size() == 2, "Sub-brushes preserved");

        expectThrows(() -> BrushSystemCodec.decode(new byte[]{1, 2, 3}), "Corrupt data must throw");
    }

    private static void testDoodleDotsCutOutAndRibbonBrushes() throws Exception {
        BrushCatalog catalog = new BrushCatalog();
        BrushCatalog.BrushEntry dots = catalog.require(BrushCatalog.ID_TEX_DOODLE_DOTS);
        BrushCatalog.BrushEntry cutOut = catalog.require(BrushCatalog.ID_TEX_CUT_OUT);
        BrushCatalog.BrushEntry ribbon = catalog.require(BrushCatalog.ID_TEX_RIBBON);
        check(dots.settings.pattern == ToolSettings.Pattern.DOODLE_DOTS && dots.monoline,
                "Doodle Dots should be a monoline DOODLE_DOTS brush");
        check(cutOut.settings.pattern == ToolSettings.Pattern.CUT_OUT && cutOut.monoline,
                "Cut Out should be a monoline CUT_OUT brush");
        check(ribbon.settings.pattern == ToolSettings.Pattern.RIBBON && !ribbon.monoline,
                "Ribbon should be a pressure-sensitive RIBBON brush");

        // 1. Doodle Dots: every shape renders distinct inked dots with gaps between them.
        for (int shape = 0; shape < ToolSettings.DOODLE_DOT_SHAPES.length; shape++) {
            ToneDocument doc = new ToneDocument(160, 48);
            ToolStroke stroke = new ToolStroke(doc, dots.settings.patternStyle(shape), 0);
            for (int x = 16; x <= 144; x += 4) stroke.sample(x, 24f, 0.35f, 0f, 0f);
            stroke.finish();
            int inked = 0, gaps = 0;
            for (int x = 16; x <= 144; x++) {
                if (doc.compositeTone(x, 24) < 200) inked++;
                else gaps++;
            }
            check(inked > 15 && gaps > 15,
                    "Doodle Dots shape " + shape + " must produce distinct dots and gaps (inked=" + inked + ", gaps=" + gaps + ")");
        }

        // 2. Cut Out: every dash style produces alternating dashes and gaps along a curved path.
        for (int style = 0; style < ToolSettings.CUT_OUT_STYLES.length; style++) {
            ToneDocument doc = new ToneDocument(200, 80);
            ToolStroke stroke = new ToolStroke(doc, cutOut.settings.patternStyle(style), 0);
            for (int i = 0; i <= 40; i++) {
                float t = i / 40f;
                float x = 16f + 168f * t;
                float y = 40f + 14f * (float)Math.sin(t * Math.PI * 2.0);
                stroke.sample(x, y, 0.35f, 0f, 0f);
            }
            stroke.finish();
            int inked = 0, white = 0;
            for (int i = 0; i <= 40; i++) {
                float t = i / 40f;
                int x = Math.round(16f + 168f * t);
                int y = Math.round(40f + 14f * (float)Math.sin(t * Math.PI * 2.0));
                if (doc.compositeTone(x, y) < 200) inked++;
                else white++;
            }
            check(inked > 3 && white > 3,
                    "Cut Out style " + style + " must leave alternating inked dashes and gaps (inked=" + inked + ", white=" + white + ")");
        }

        // 3. Ribbon: moving right draws dark front face, moving left draws lighter back face.
        ToneDocument ribbonDoc = new ToneDocument(200, 120);
        ToolStroke rStroke = new ToolStroke(ribbonDoc, ribbon.settings.size(36).minimum(36).angle(55), 0);
        for (int x = 30; x <= 160; x += 5) rStroke.sample(x, 35f, 0.35f, 0f, 0f);
        for (int x = 160; x >= 30; x -= 5) rStroke.sample(x, 85f, 0.35f, 0f, 0f);
        rStroke.finish();
        int frontTone = ribbonDoc.compositeTone(95, 35);
        int backTone = ribbonDoc.compositeTone(95, 85);
        check(frontTone < 30, "Ribbon front face (moving right) must be dark (got " + frontTone + ")");
        check(backTone > 100 && backTone < 245, "Ribbon back face (moving left) must be lighter gray (got " + backTone + ")");

        // 4. Codec round-trip preserves patternStyle across ToolLibrary and BrushSystemCodec.
        catalog.edit(dots.id, dots.settings.patternStyle(4));
        catalog.edit(cutOut.id, cutOut.settings.patternStyle(3));
        catalog.edit(ribbon.id, ribbon.settings.patternStyle(2));
        BrushSlots slots = new BrushSlots(4);
        BrushSystemCodec.Decoded decoded = BrushSystemCodec.decode(BrushSystemCodec.encode(catalog, slots));
        check(decoded.catalog.require(BrushCatalog.ID_TEX_DOODLE_DOTS).settings.patternStyle == 4,
                "Codec must preserve Doodle Dots patternStyle");
        check(decoded.catalog.require(BrushCatalog.ID_TEX_CUT_OUT).settings.patternStyle == 3,
                "Codec must preserve Cut Out patternStyle");
        check(decoded.catalog.require(BrushCatalog.ID_TEX_RIBBON).settings.patternStyle == 2,
                "Codec must preserve Ribbon patternStyle");
    }

    private static void testGridAndTubeBrushes() throws Exception {
        BrushCatalog catalog = new BrushCatalog();
        BrushCatalog.BrushEntry grid = catalog.require(BrushCatalog.ID_TEX_GRID);
        BrushCatalog.BrushEntry tube = catalog.require(BrushCatalog.ID_TEX_TUBE);
        check(grid.settings.pattern == ToolSettings.Pattern.GRID && !grid.monoline,
                "Grid should be a pressure-sensitive GRID brush");
        check(tube.settings.pattern == ToolSettings.Pattern.TUBE && !tube.monoline,
                "Tube should be a pressure-sensitive TUBE brush");

        // 1. Grid: all 6 geometries paint both inked grid lines/marks and untouched cell interiors.
        for (int geom = 0; geom < ToolSettings.GRID_GEOMETRIES.length; geom++) {
            ToneDocument doc = new ToneDocument(120, 120);
            ToolStroke s = new ToolStroke(doc, grid.settings.patternStyle(geom).strength(80).size(80).minimum(80), 0);
            s.sample(60f, 60f, 0.45f, 0f, 0f);
            s.finish();
            int inked = 0, blank = 0;
            for (int y = 30; y < 90; y++) {
                for (int x = 30; x < 90; x++) {
                    if (doc.compositeTone(x, y) < 235) inked++;
                    else blank++;
                }
            }
            check(inked > 20 && blank > 500,
                    "Grid geometry " + geom + " must paint visible grid structure with open cells (inked=" + inked + ", blank=" + blank + ")");
        }

        // 2. Grid: pressure sensitivity builds up darkness from light to firm pressure.
        ToneDocument lightDoc = new ToneDocument(80, 80);
        ToolStroke lightStroke = new ToolStroke(lightDoc, grid.settings.size(60).minimum(60).strength(40), 0);
        lightStroke.sample(40f, 40f, 0.08f, 0f, 0f);
        lightStroke.finish();
        ToneDocument firmDoc = new ToneDocument(80, 80);
        ToolStroke firmStroke = new ToolStroke(firmDoc, grid.settings.size(60).minimum(60).strength(40), 0);
        firmStroke.sample(40f, 40f, 0.45f, 0f, 0f);
        firmStroke.finish();
        long lightInk = 0, firmInk = 0;
        for (int y = 10; y < 70; y++) for (int x = 10; x < 70; x++) {
            lightInk += 255 - lightDoc.compositeTone(x, y);
            firmInk += 255 - firmDoc.compositeTone(x, y);
        }
        check(firmInk > lightInk * 2,
                "Firm pressure must darken Grid much more than light pressure (" + firmInk + " vs " + lightInk + ")");

        // 3. Tube: all 6 shapes and 4 styles produce 3D shaded output with both dark shadow and bright highlight tones.
        for (int shape = 0; shape < ToolSettings.TUBE_SHAPES.length; shape++) {
            for (int style = 0; style < ToolSettings.TUBE_STYLES.length; style++) {
                ToneDocument doc = new ToneDocument(120, 80);
                ToolStroke s = new ToolStroke(doc, tube.settings.patternStyle(shape).grain(style).size(36).minimum(36), 0);
                for (int x = 30; x <= 90; x += 6) s.sample(x, 40f, 0.35f, 0f, 0f);
                s.finish();
                int minTone = 255, maxTone = 0;
                for (int y = 20; y < 60; y++) {
                    for (int x = 40; x < 80; x++) {
                        if (doc.opacity(x, y) > 200) {
                            int t = doc.compositeTone(x, y);
                            if (t < minTone) minTone = t;
                            if (t > maxTone) maxTone = t;
                        }
                    }
                }
                check(minTone < 90 && maxTone > 150,
                        "Tube shape=" + shape + " style=" + style + " must show 3D shadow and highlight range (min=" + minTone + ", max=" + maxTone + ")");
            }
        }

        // 4. Codec round-trip preserves Grid and Tube settings.
        catalog.edit(grid.id, grid.settings.patternStyle(2).angle(30).spacing(45).grain(35));
        catalog.edit(tube.id, tube.settings.patternStyle(5).grain(2).angle(90));
        BrushSlots slots = new BrushSlots(4);
        BrushSystemCodec.Decoded decoded = BrushSystemCodec.decode(BrushSystemCodec.encode(catalog, slots));
        BrushCatalog.BrushEntry decGrid = decoded.catalog.require(BrushCatalog.ID_TEX_GRID);
        BrushCatalog.BrushEntry decTube = decoded.catalog.require(BrushCatalog.ID_TEX_TUBE);
        check(decGrid.settings.patternStyle == 2 && decGrid.settings.angle == 30 && decGrid.settings.spacing == 45 && decGrid.settings.grain == 35,
                "Codec must preserve Grid geometry, angle, cell size, and thickness");
        check(decTube.settings.patternStyle == 5 && decTube.settings.grain == 2 && decTube.settings.angle == 90,
                "Codec must preserve Tube shape, style, and light angle");
    }

    private static void testDash45DenimiteToneShaderAndTextureBrushes() throws Exception {
        BrushCatalog catalog = new BrushCatalog();
        BrushCatalog.BrushEntry dash45 = catalog.require(BrushCatalog.ID_TEX_DASH_45);
        BrushCatalog.BrushEntry denimite = catalog.require(BrushCatalog.ID_TEX_DENIMITE);
        BrushCatalog.BrushEntry toneShader = catalog.require(BrushCatalog.ID_TEX_TONE_SHADER);
        BrushCatalog.BrushEntry textureBrush = catalog.require(BrushCatalog.ID_TEX_TEXTURE);

        check(dash45.category.equals(BrushCatalog.CATEGORY_TEXTURE) && dash45.settings.pattern == ToolSettings.Pattern.DASH_45 && dash45.settings.angle == 45,
                "Dash 45 registered under Airbrush, Stipple & Texture at 45°");
        check(denimite.category.equals(BrushCatalog.CATEGORY_TEXTURE) && denimite.settings.pattern == ToolSettings.Pattern.DENIMITE,
                "Denimite registered under Airbrush, Stipple & Texture");
        check(toneShader.category.equals(BrushCatalog.CATEGORY_TEXTURE)
                        && toneShader.settings.pattern == ToolSettings.Pattern.TONE_SHADER
                        && toneShader.settings.texture == TextureLibrary.Texture.FINE_TOOTH,
                "Tone Shader registered under Airbrush, Stipple & Texture with Fine Tooth");
        check(textureBrush.category.equals(BrushCatalog.CATEGORY_TEXTURE)
                        && textureBrush.settings.pattern == ToolSettings.Pattern.TEXTURE
                        && textureBrush.settings.texture != TextureLibrary.Texture.NONE,
                "Texture brush registered under Airbrush, Stipple & Texture with a default texture");

        // Dash 45 renders crisp ink dashes with open gaps and builds darker with heavier pressure.
        ToneDocument dashLight = new ToneDocument(160, 120);
        ToneDocument dashFirm = new ToneDocument(160, 120);
        ToolStroke dl = new ToolStroke(dashLight, dash45.settings, 0, false);
        ToolStroke df = new ToolStroke(dashFirm, dash45.settings, 0, false);
        for (int x = 30; x <= 130; x += 6) {
            dl.sample(x, 60f, 0.14f, 0f, 0f);
            df.sample(x, 60f, 0.42f, 0f, 0f);
        }
        dl.finish();
        df.finish();
        int dashLightSum = darkSum(dashLight), dashFirmSum = darkSum(dashFirm);
        check(dashLightSum > 500 && dashFirmSum > dashLightSum * 2,
                "Dash 45 must render dashes that darken with firmer pressure (" + dashLightSum + " vs " + dashFirmSum + ")");
        check(countWhiteInBox(dashFirm, 45, 45, 115, 75) > 200,
                "Dash 45 must leave crisp open gaps between diagonal dashes");

        // Denimite renders tangled micro-fibers with open gaps.
        ToneDocument denDoc = new ToneDocument(160, 120);
        ToolStroke ds = new ToolStroke(denDoc, denimite.settings, 0, false);
        for (int x = 30; x <= 130; x += 6) ds.sample(x, 60f, 0.38f, 0f, 0f);
        ds.finish();
        check(darkSum(denDoc) > 1500 && countWhiteInBox(denDoc, 45, 45, 115, 75) > 200,
                "Denimite must render crisp micro-fibers with open gaps");

        // Tone Shader renders textured light passes and builds smoothly to darker tones on repeated passes.
        ToneDocument tsLight = new ToneDocument(160, 120);
        ToneDocument tsHeavy = new ToneDocument(160, 120);
        ToolStroke tsl = new ToolStroke(tsLight, toneShader.settings, 0, false);
        for (int x = 30; x <= 130; x += 5) tsl.sample(x, 60f, 0.16f, 0f, 0f);
        tsl.finish();
        for (int pass = 0; pass < 4; pass++) {
            ToolStroke tsh = new ToolStroke(tsHeavy, toneShader.settings, 0, false);
            for (int x = 30; x <= 130; x += 5) tsh.sample(x, 60f, 0.44f, 0f, 0f);
            tsh.finish();
        }
        check(darkSum(tsLight) > 1000 && darkSum(tsHeavy) > darkSum(tsLight) * 2,
                "Tone Shader must build smoothly from textured light shade to deep dark tone");

        // Texture brush paints distinct output for different textures and honors invert.
        ToneDocument texA = new ToneDocument(160, 120);
        ToneDocument texB = new ToneDocument(160, 120);
        ToneDocument texInv = new ToneDocument(160, 120);
        ToolStroke sa = new ToolStroke(texA, textureBrush.settings.texture(TextureLibrary.Texture.POLKA_DOTS), 0, false);
        ToolStroke sb = new ToolStroke(texB, textureBrush.settings.texture(TextureLibrary.Texture.BRICK), 0, false);
        ToolStroke si = new ToolStroke(texInv, textureBrush.settings.texture(TextureLibrary.Texture.POLKA_DOTS).textureInvert(true), 0, false);
        for (int x = 30; x <= 130; x += 5) {
            sa.sample(x, 60f, 0.40f, 0f, 0f);
            sb.sample(x, 60f, 0.40f, 0f, 0f);
            si.sample(x, 60f, 0.40f, 0f, 0f);
        }
        sa.finish(); sb.finish(); si.finish();
        check(diffPixels(texA, texB) > 500, "Texture brush must produce distinct marks for Polka Dots vs Brick Wall");
        check(diffPixels(texA, texInv) > 500, "Texture brush must honor textureInvert");

        // Codec round-trip preserves texture fields on built-in brushes.
        catalog.edit(textureBrush.id, textureBrush.settings
                .texture(TextureLibrary.Texture.WOOD_PLANKS).textureScale(145).textureStrength(88).textureInvert(true).angle(35));
        catalog.edit(dash45.id, dash45.settings.angle(135).spacing(60).grain(70));
        BrushSlots slots = new BrushSlots(4);
        BrushSystemCodec.Decoded decoded = BrushSystemCodec.decode(BrushSystemCodec.encode(catalog, slots));
        BrushCatalog.BrushEntry decTex = decoded.catalog.require(BrushCatalog.ID_TEX_TEXTURE);
        BrushCatalog.BrushEntry decDash = decoded.catalog.require(BrushCatalog.ID_TEX_DASH_45);
        check(decTex.settings.texture == TextureLibrary.Texture.WOOD_PLANKS
                        && decTex.settings.textureScale == 145
                        && decTex.settings.textureStrength == 88
                        && decTex.settings.textureInvert
                        && decTex.settings.angle == 35,
                "Codec must preserve Texture brush texture, scale, strength, invert, and angle");
        check(decDash.settings.angle == 135 && decDash.settings.spacing == 60 && decDash.settings.grain == 70,
                "Codec must preserve Dash 45 angle, size, and density");
    }

    private static int darkSum(ToneDocument doc) {
        int sum = 0;
        for (int y = 0; y < doc.height; y++) {
            for (int x = 0; x < doc.width; x++) sum += (255 - doc.compositeTone(x, y));
        }
        return sum;
    }

    private static int countWhiteInBox(ToneDocument doc, int l, int t, int r, int b) {
        int count = 0;
        for (int y = t; y < b; y++) {
            for (int x = l; x < r; x++) if (doc.compositeTone(x, y) == 255) count++;
        }
        return count;
    }

    private static int diffPixels(ToneDocument a, ToneDocument b) {
        int count = 0;
        for (int y = 0; y < a.height; y++) {
            for (int x = 0; x < a.width; x++) if (a.compositeTone(x, y) != b.compositeTone(x, y)) count++;
        }
        return count;
    }

    private static void testTiltPencilBehavior(ToolSettings settings) {
        check(BrushDirection.pencilTilt(0f, 0f) == 0f && BrushDirection.pencilTilt(10f, 0f) == 0f,
                "Test Pencil tilt factor is 0 up to 10 degrees");
        float t30 = BrushDirection.pencilTilt(30f, 0f);
        float t45 = BrushDirection.pencilTilt(45f, 0f);
        float t55 = BrushDirection.pencilTilt(55f, 0f);
        float t65 = BrushDirection.pencilTilt(65f, 0f);
        check(t30 > 0f && t30 < t45 && Math.abs(t45 - 0.12f) < 1e-4f,
                "Test Pencil widens only slightly up to 45 degrees (t30=" + t30 + ", t45=" + t45 + ")");
        check(t55 > t45 * 2.5f && Math.abs(t65 - 1f) < 1e-4f,
                "Test Pencil widens rapidly past 45 degrees to 1.0 at 65 degrees (t55=" + t55 + ", t65=" + t65 + ")");

        float dUpright = ToolStroke.tiltPencilDiameter(settings, 0f, 0f);
        float d45 = ToolStroke.tiltPencilDiameter(settings, 45f, 0f);
        float d65 = ToolStroke.tiltPencilDiameter(settings, 65f, 0f);
        check(Math.abs(dUpright - settings.minimum) < 1e-4f,
                "Upright Test Pencil equals minimum diameter (" + dUpright + ")");
        check((d45 - dUpright) < (d65 - d45) * 0.25f,
                "Width growth past 45 deg must far exceed growth from 0 to 45 deg");

        // Pressure sensitivity = 0% produces identical darkness at light and firm pressure.
        ToolSettings zeroSens = settings.pressureResponse(0);
        int zeroLight = sampleToneSum(zeroSens, 0.10f, 55f);
        int zeroFirm = sampleToneSum(zeroSens, 0.55f, 55f);
        check(zeroLight == zeroFirm && zeroLight > 0,
                "0% pressure sensitivity must produce equal darkness regardless of pressure (" + zeroLight + " vs " + zeroFirm + ")");

        // Default 50% and 100% pressure sensitivity darken with firm pressure without changing width.
        int medLight = sampleToneSum(settings.pressureResponse(50), 0.10f, 55f);
        int medFirm = sampleToneSum(settings.pressureResponse(50), 0.55f, 55f);
        int highLight = sampleToneSum(settings.pressureResponse(100), 0.10f, 55f);
        check(medFirm > medLight * 2,
                "Firm pressure must darken Test Pencil much more than light pressure (" + medFirm + " vs " + medLight + ")");
        check(highLight < medLight,
                "Higher pressure sensitivity makes light strokes fainter (" + highLight + " vs " + medLight + ")");

        // Tilt fade softens broad tilted strokes relative to 0% tilt fade, and still darkens with firmer pressure.
        int noFadeBroad = sampleToneSum(settings.strength(0), 0.35f, 65f);
        int defaultFadeBroad = sampleToneSum(settings.strength(65), 0.35f, 65f);
        int fullFadeBroad = sampleToneSum(settings.strength(100), 0.35f, 65f);
        int fullFadeFirm = sampleToneSum(settings.strength(100), 0.60f, 65f);
        check(defaultFadeBroad < noFadeBroad && fullFadeBroad < defaultFadeBroad,
                "Higher Tilt fade must progressively lighten broad tilted strokes (" + noFadeBroad + " > " + defaultFadeBroad + " > " + fullFadeBroad + ")");
        check(fullFadeFirm > fullFadeBroad,
                "Firm pressure still darkens a broad tilted stroke with Tilt fade enabled (" + fullFadeFirm + " vs " + fullFadeBroad + ")");
    }

    private static void testTechnicalPencilBehavior(BrushCatalog catalog) {
        String[] grades = {
                BrushCatalog.ID_DRY_4H, BrushCatalog.ID_DRY_2H, BrushCatalog.ID_DRY_H,
                BrushCatalog.ID_DRY_HB, BrushCatalog.ID_DRY_B, BrushCatalog.ID_DRY_2B,
                BrushCatalog.ID_DRY_4B, BrushCatalog.ID_DRY_6B, BrushCatalog.ID_DRY_8B
        };
        for (String id : grades) {
            BrushCatalog.BrushEntry e = catalog.require(id);
            check(e.tiltPencil && !e.technicalPencil, "Drawing pencil must use tilt-driven engine: " + id);
        }
        check(!catalog.require(BrushCatalog.ID_DRY_CHARCOAL).tiltPencil
                        && !catalog.require(BrushCatalog.ID_DRY_PASTEL).tiltPencil,
                "Vine Charcoal and Soft Chalk Pastel remain on their existing engine");

        BrushCatalog.BrushEntry tech = catalog.require(BrushCatalog.ID_DRY_TECHNICAL);
        check(tech.technicalPencil && tech.monoline && tech.tiltPencil, "Technical Pencil flags set");
        check(tech.summary().equals("0.5 mm · HB · Fixed width"), "Technical Pencil summary: " + tech.summary());
        check(BrushCatalog.TECH_WIDTHS_TENTHS.length == 9 && BrushCatalog.TECH_WIDTHS_PX.length == 9,
                "Technical Pencil has 9 discrete lead sizes (0.2–2.0 mm)");
        for (int i = 0; i < BrushCatalog.TECH_WIDTHS_PX.length; i++) {
            int px = BrushCatalog.technicalWidthPx(i);
            check(BrushCatalog.technicalWidthIndex(px) == i, "Technical width pixel mapping must be unique for index " + i);
        }
        // Zero tilt/pressure width change, subtle built-in pressure darkening.
        check(ToolStroke.tiltPencilDiameter(tech.settings, 0f, 0f) == 6f
                        && ToolStroke.tiltPencilDiameter(tech.settings, 65f, 0f) == 6f,
                "Technical Pencil width is fixed regardless of tilt");
        int light = sampleToneSum(tech.settings, 0.10f, 0f);
        int firm = sampleToneSum(tech.settings, 0.55f, 0f);
        check(light > 0 && firm > light, "Technical Pencil has subtle built-in pressure darkening (" + light + " vs " + firm + ")");
    }

    private static void testTechnicalFinelinerBehavior() throws Exception {
        BrushCatalog catalog = new BrushCatalog();
        BrushCatalog.BrushEntry fineliner = catalog.require(BrushCatalog.ID_INK_TECHNICAL);
        check(fineliner.technicalFineliner && fineliner.monoline && fineliner.fixedHead(),
                "Technical Fineliner flags set");
        check(fineliner.summary().equals("01 (0.25 mm) · Fixed width"),
                "Technical Fineliner default summary: " + fineliner.summary());
        check(BrushCatalog.FINELINER_CODES.length == 10
                        && BrushCatalog.FINELINER_MM.length == 10
                        && BrushCatalog.FINELINER_WIDTHS_PX.length == 10,
                "Technical Fineliner has 10 Micron nib sizes (003–12)");
        for (int i = 0; i < BrushCatalog.FINELINER_WIDTHS_PX.length; i++) {
            int px = BrushCatalog.finelinerWidthPx(i);
            check(BrushCatalog.finelinerWidthIndex(px) == i,
                    "Fineliner width pixel mapping must be unique for index " + i);
            if (i > 0) check(px > BrushCatalog.FINELINER_WIDTHS_PX[i - 1],
                    "Fineliner pixel widths must be strictly increasing");
        }
        // Editing cannot make Technical Fineliner variable-width or non-round.
        catalog.edit(BrushCatalog.ID_INK_TECHNICAL,
                fineliner.settings.size(10).minimum(2).head(ToolSettings.Head.FLAT));
        BrushCatalog.BrushEntry edited = catalog.require(BrushCatalog.ID_INK_TECHNICAL);
        check(edited.settings.head == ToolSettings.Head.ROUND
                        && edited.settings.minimum == edited.settings.maximum
                        && BrushCatalog.finelinerWidthPx(BrushCatalog.finelinerWidthIndex(edited.settings.maximum)) == edited.settings.maximum,
                "Technical Fineliner stays fixed-width round and snapped to a Micron preset");

        // Copy and Codec v8 preserve technicalFineliner flag.
        BrushCatalog.BrushEntry copy = catalog.copy(BrushCatalog.ID_INK_TECHNICAL, "My Micron");
        check(copy.technicalFineliner && copy.monoline && copy.fixedHead() && !copy.supportsOilPaint(),
                "Copied Technical Fineliner keeps fixed fineliner properties");
        BrushSlots slots = new BrushSlots(4);
        byte[] encoded = BrushSystemCodec.encode(catalog, slots);
        BrushSystemCodec.Decoded decoded = BrushSystemCodec.decode(encoded);
        BrushCatalog.BrushEntry decBuiltin = decoded.catalog.require(BrushCatalog.ID_INK_TECHNICAL);
        BrushCatalog.BrushEntry decCopy = decoded.catalog.require(copy.id);
        check(decBuiltin.technicalFineliner && decCopy.technicalFineliner
                        && decBuiltin.settings.minimum == decBuiltin.settings.maximum,
                "Codec v8 preserves technicalFineliner on built-in and copied brushes");
    }

    private static void testOilPaintEligibility() throws Exception {
        BrushCatalog catalog = new BrushCatalog();
        for (BrushCatalog.BrushEntry e : catalog.inCategory(BrushCatalog.CATEGORY_INKING)) {
            check(!e.supportsOilPaint(), "Inking & Pens should not expose oil paint mode: " + e.name);
        }
        for (BrushCatalog.BrushEntry e : catalog.inCategory(BrushCatalog.CATEGORY_MARKERS)) {
            check(!e.supportsOilPaint(), "Markers & Highlighters should not expose oil paint mode: " + e.name);
        }
        for (BrushCatalog.BrushEntry e : catalog.inCategory(BrushCatalog.CATEGORY_WATERCOLOR)) {
            check(!e.supportsOilPaint(), "Watercolor & Washes should not expose oil paint mode: " + e.name);
        }
        for (BrushCatalog.BrushEntry e : catalog.inCategory(BrushCatalog.CATEGORY_PAINT)) {
            check(e.supportsOilPaint(), "Paint & Bristle should keep oil paint mode: " + e.name);
        }
        check(catalog.require(BrushCatalog.ID_ROUND_BRUSH).supportsOilPaint()
                        && catalog.require(BrushCatalog.ID_OIL_FILBERT).supportsOilPaint(),
                "Legacy brushes should keep oil paint mode");

        // Editing or copying non-oil brushes cannot turn oil paint mode on.
        catalog.edit(BrushCatalog.ID_INK_TECHNICAL,
                catalog.require(BrushCatalog.ID_INK_TECHNICAL).settings.oilPaint(true));
        check(!catalog.require(BrushCatalog.ID_INK_TECHNICAL).settings.limitsPaint(),
                "Editing Technical Fineliner strips oil paint mode");
        catalog.edit(BrushCatalog.ID_WC_WET_WASH,
                catalog.require(BrushCatalog.ID_WC_WET_WASH).settings.oilPaint(true));
        check(!catalog.require(BrushCatalog.ID_WC_WET_WASH).settings.limitsPaint(),
                "Editing Wet Wash strips oil paint mode");

        BrushCatalog.BrushEntry inkCopy = catalog.copy(BrushCatalog.ID_INK_MONOLINE, "Monoline Copy");
        BrushCatalog.BrushEntry markerCopy = catalog.copy(BrushCatalog.ID_MARKER_CHISEL, "Marker Copy");
        BrushCatalog.BrushEntry washCopy = catalog.copy(BrushCatalog.ID_WC_FLAT_WASH, "Wash Copy");
        check(!inkCopy.supportsOilPaint() && !markerCopy.supportsOilPaint() && !washCopy.supportsOilPaint(),
                "Copied inking, marker, and watercolor brushes also omit oil paint mode");
    }

    private static void testSlotReordering() throws Exception {
        BrushCatalog catalog = new BrushCatalog();
        BrushSlots slots = new BrushSlots(4);
        String s0 = slots.activeBrushId(0);
        String s1 = slots.activeBrushId(1);
        String s2 = slots.activeBrushId(2);
        String s3 = slots.activeBrushId(3);
        slots.addSubBrush(0, BrushCatalog.ID_NOTE_INK_PEN);
        slots.selectSlot(1);

        check(!slots.moveSlot(0, 0), "Moving to same index is a no-op");
        check(!slots.moveSlot(-1, 2) && !slots.moveSlot(0, 4), "Out-of-bounds slot moves return false");

        // Move slot 0 (with sub-brush) to index 2: [s1, s2, s0, s3]; active was 1 -> becomes 0
        check(slots.moveSlot(0, 2), "Move slot forward succeeds");
        check(slots.activeBrushId(0).equals(s1) && slots.activeBrushId(1).equals(s2)
                && slots.slot(2).brushIds().size() == 2 && slots.activeBrushId(3).equals(s3),
                "Forward slot move preserves order and sub-brushes");
        check(slots.activeSlot() == 0 && slots.lastActiveSlot() == 0,
                "Active slot tracks its shifted index on forward move");

        // Move active slot 0 to 3: [s2, s0, s3, s1]; active becomes 3
        check(slots.moveSlot(0, 3), "Moving active slot succeeds");
        check(slots.activeSlot() == 3 && slots.activeBrushId().equals(s1),
                "Moving active slot keeps the same brush active");

        // Move slot 3 up by -1 -> 2
        check(slots.moveSlotBy(3, -1), "moveSlotBy(-1) succeeds");
        check(slots.activeSlot() == 2 && slots.activeBrushId(2).equals(s1),
                "moveSlotBy updates active slot");

        // Verify persistence through BrushSystemCodec
        byte[] encoded = BrushSystemCodec.encode(catalog, slots);
        BrushSystemCodec.Decoded decoded = BrushSystemCodec.decode(encoded);
        check(decoded.slots.activeSlot() == 2 && decoded.slots.activeBrushId(2).equals(s1)
                && decoded.slots.slot(1).brushIds().size() == 2,
                "Reordered brush slots persist across codec round-trip");

        // Sub-brush reordering within any slot
        BrushSlots sub = new BrushSlots(4);
        String b0 = sub.activeBrushId(1);
        sub.addSubBrush(1, BrushCatalog.ID_NOTE_INK_PEN);
        sub.addSubBrush(1, BrushCatalog.ID_NOTE_MARKER);
        // Slot 1 now has [b0, INK_PEN, MARKER], activeIndex = 2 (MARKER)
        check(!sub.moveSubBrush(1, 0, 0) && !sub.moveSubBrush(1, -1, 1) && !sub.moveSubBrush(1, 0, 3),
                "Invalid or no-op sub-brush moves return false");
        check(sub.moveSubBrushBy(1, 2, -1), "Move active sub-brush up succeeds");
        check(sub.slot(1).activeIndex == 1 && sub.activeBrushId(1).equals(BrushCatalog.ID_NOTE_MARKER)
                && sub.slot(1).brushIds().get(0).equals(b0)
                && sub.slot(1).brushIds().get(1).equals(BrushCatalog.ID_NOTE_MARKER)
                && sub.slot(1).brushIds().get(2).equals(BrushCatalog.ID_NOTE_INK_PEN),
                "Active sub-brush tracks its new position when moved up");
        // Move non-active sub-brush 0 past active index 1 -> to index 2: [MARKER, INK_PEN, b0], activeIndex -> 0
        check(sub.moveSubBrush(1, 0, 2), "Move non-active sub-brush past active succeeds");
        check(sub.slot(1).activeIndex == 0 && sub.activeBrushId(1).equals(BrushCatalog.ID_NOTE_MARKER)
                && sub.slot(1).brushIds().get(2).equals(b0),
                "Active sub-brush index adjusts when another sub-brush moves past it");
        BrushSystemCodec.Decoded subDecoded = BrushSystemCodec.decode(BrushSystemCodec.encode(catalog, sub));
        check(subDecoded.slots.slot(1).activeIndex == 0
                && subDecoded.slots.slot(1).brushIds().get(0).equals(BrushCatalog.ID_NOTE_MARKER)
                && subDecoded.slots.slot(1).brushIds().get(2).equals(b0),
                "Reordered sub-brushes persist across codec round-trip");
    }

    private static int sampleToneSum(ToolSettings settings, float pressure, float tiltY) {
        ToneDocument doc = new ToneDocument(140, 80);
        ToolStroke stroke = new ToolStroke(doc, settings, 0, false, true);
        for (int x = 20; x <= 120; x += 4) stroke.sample(x, 40f, pressure, 0f, tiltY);
        stroke.finish();
        int sum = 0;
        for (int y = 25; y < 55; y++) {
            for (int x = 35; x < 105; x++) sum += (255 - doc.compositeTone(x, y));
        }
        return sum;
    }

    private interface ThrowingRunnable { void run() throws Exception; }
    private static void expectThrows(ThrowingRunnable action, String message) {
        try {
            action.run();
        } catch (Exception expected) {
            return;
        }
        throw new AssertionError("Expected exception: " + message);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
