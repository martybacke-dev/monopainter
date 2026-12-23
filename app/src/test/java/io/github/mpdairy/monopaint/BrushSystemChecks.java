package io.github.mpdairy.monopaint;

import java.util.List;

/** Pure-Java host checks for {@link BrushCatalog}, {@link BrushSlots}, and {@link BrushSystemCodec}. */
public final class BrushSystemChecks {
    public static void main(String[] args) throws Exception {
        testCatalogDefaultsAndFavorites();
        testGlobalEditResetAndCopy();
        testLegacyMigration();
        testSlotsAndSubBrushes();
        testSlotCountResizePreservesHiddenSlots();
        testDeleteFallback();
        testCodecRoundTripAndCorruption();
        System.out.println("Brush system checks passed");
    }

    private static void testCatalogDefaultsAndFavorites() {
        BrushCatalog catalog = new BrushCatalog();
        check(catalog.entries().size() == 12, "Should seed 12 built-in brushes (8 Legacy + 4 Supernote Note)");
        check(catalog.categories().size() == 2
                        && catalog.categories().get(0).equals(BrushCatalog.CATEGORY_LEGACY)
                        && catalog.categories().get(1).equals(BrushCatalog.CATEGORY_SUPERNOTE_NOTE),
                "Built-ins should be in Legacy and Supernote Note categories");
        check(catalog.inCategory(BrushCatalog.CATEGORY_LEGACY).size() == 8, "Legacy category should have 8 brushes");
        check(catalog.inCategory(BrushCatalog.CATEGORY_SUPERNOTE_NOTE).size() == 4, "Supernote Note category should have 4 brushes");
        check(catalog.favorites().isEmpty(), "No favorites initially");

        BrushCatalog.BrushEntry needle = catalog.require(BrushCatalog.ID_NOTE_NEEDLE_PEN);
        check(needle.monoline && needle.iconKind == BrushCatalog.IconKind.NEEDLE_PEN
                        && needle.settings.minimum == needle.settings.maximum,
                "Needle-point Pen should be monoline constant width");
        BrushCatalog.BrushEntry marker = catalog.require(BrushCatalog.ID_NOTE_MARKER);
        check(marker.monoline && marker.iconKind == BrushCatalog.IconKind.MARKER
                        && marker.settings.minimum == marker.settings.maximum
                        && marker.settings.head == ToolSettings.Head.FLAT,
                "Marker should be monoline flat chisel");
        BrushCatalog.BrushEntry ink = catalog.require(BrushCatalog.ID_NOTE_INK_PEN);
        check(!ink.monoline && ink.iconKind == BrushCatalog.IconKind.INK_PEN,
                "Ink Pen should be pressure-sensitive");
        BrushCatalog.BrushEntry callig = catalog.require(BrushCatalog.ID_NOTE_CALLIGRAPHY_PEN);
        check(!callig.monoline && callig.iconKind == BrushCatalog.IconKind.CALLIGRAPHY_PEN
                        && callig.settings.head == ToolSettings.Head.FLAT,
                "Calligraphy Pen should be pressure-sensitive broad nib");
        BrushCatalog.BrushEntry markerCopy = catalog.copy(marker.id, "Thin Marker");
        check(markerCopy.monoline && markerCopy.iconKind == BrushCatalog.IconKind.MARKER,
                "Copy should preserve monoline and iconKind");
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

    private static void testCodecRoundTripAndCorruption() throws Exception {
        BrushCatalog catalog = new BrushCatalog();
        catalog.setFavorite(BrushCatalog.ID_FILBERT_BRUSH, true);
        catalog.edit(BrushCatalog.ID_ROUND_BRUSH, catalog.require(BrushCatalog.ID_ROUND_BRUSH).settings.size(19));
        BrushCatalog.BrushEntry custom = catalog.copy(BrushCatalog.ID_PENCIL, "2H Sketch");
        BrushCatalog.BrushEntry markerCopy = catalog.copy(BrushCatalog.ID_NOTE_MARKER, "Highlight Marker");

        BrushSlots slots = new BrushSlots(6);
        slots.setActiveBrush(0, custom.id);
        slots.addSubBrush(0, BrushCatalog.ID_FLAT_BRUSH);
        slots.selectSlot(3);

        byte[] encoded = BrushSystemCodec.encode(catalog, slots);
        BrushSystemCodec.Decoded decoded = BrushSystemCodec.decode(encoded);
        check(decoded.catalog.require(BrushCatalog.ID_FILBERT_BRUSH).favorite, "Favorite preserved");
        check(decoded.catalog.require(BrushCatalog.ID_ROUND_BRUSH).settings.maximum == 19, "Built-in tweak preserved");
        check(decoded.catalog.byId(custom.id) != null, "Custom brush preserved");
        BrushCatalog.BrushEntry decodedMarker = decoded.catalog.require(markerCopy.id);
        check(decodedMarker.monoline && decodedMarker.iconKind == BrushCatalog.IconKind.MARKER,
                "Codec v2 should preserve iconKind and monoline on custom brushes");
        check(decoded.slots.visibleCount() == 6, "Slot count preserved");
        check(decoded.slots.activeSlot() == 3, "Active slot preserved");
        check(decoded.slots.slot(0).brushIds().size() == 2, "Sub-brushes preserved");

        expectThrows(() -> BrushSystemCodec.decode(new byte[]{1, 2, 3}), "Corrupt data must throw");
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
