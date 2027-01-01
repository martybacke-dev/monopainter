package io.github.mpdairy.monopaint;

/**
 * Immutable per-page snapshot of the active brush/tool, its settings, color,
 * transparency/opaque, watercolor, wetness, and canvas modes.
 * Kept in memory on {@link DrawingBook} for the lifetime of an open painting only.
 */
final class PageToolState {
    /** Active toolbar brush slot (0..visibleCount-1), or -1 when a utility tool is active. */
    final int activeSlot;
    /** Active catalog brush ID when a brush slot is active, or null for utility tools. */
    final String brushId;
    final ToolSettings.Tool tool;
    final ToolSettings settings;
    /** Snapshot of Supernote Note pen preset state when the active brush has a NotePenProfile. */
    final int noteActiveIndex;
    final int[] noteWidths;
    final int[] noteShades;

    final int gray;
    final boolean eraseMode;
    final boolean wetCanvas;
    final int wetness;
    final boolean transparentPaint;
    final boolean watercolor;
    final boolean maskingFluid;

    private PageToolState(int activeSlot, String brushId, ToolSettings.Tool tool, ToolSettings settings,
                          int noteActiveIndex, int[] noteWidths, int[] noteShades,
                          int gray, boolean eraseMode, boolean wetCanvas, int wetness,
                          boolean transparentPaint, boolean watercolor, boolean maskingFluid) {
        this.activeSlot = activeSlot;
        this.brushId = brushId;
        this.tool = tool;
        this.settings = settings;
        this.noteActiveIndex = noteActiveIndex;
        this.noteWidths = noteWidths;
        this.noteShades = noteShades;
        this.gray = gray;
        this.eraseMode = eraseMode;
        this.wetCanvas = wetCanvas;
        this.wetness = wetness;
        this.transparentPaint = transparentPaint;
        this.watercolor = watercolor;
        this.maskingFluid = maskingFluid;
    }

    static PageToolState capture(PaintState paint, ToolLibrary library, BrushCatalog catalog, BrushSlots slots) {
        int activeSlot = slots == null ? -1 : slots.activeSlot();
        String brushId = null;
        int noteActiveIndex = 0;
        int[] noteWidths = null;
        int[] noteShades = null;
        ToolSettings settings = library.current();

        if (activeSlot >= 0 && catalog != null) {
            String candidateId = slots.activeBrushId(activeSlot);
            BrushCatalog.BrushEntry entry = catalog.byId(candidateId);
            if (entry != null) {
                brushId = entry.id;
                settings = entry.settings;
                if (entry.noteProfile != null) {
                    int n = entry.noteProfile.presetCount();
                    noteActiveIndex = entry.noteProfile.activeIndex();
                    noteWidths = new int[n];
                    noteShades = new int[n];
                    for (int i = 0; i < n; i++) {
                        noteWidths[i] = entry.noteProfile.widthTenths(i);
                        noteShades[i] = entry.noteProfile.shade(i);
                    }
                }
            }
        }

        return new PageToolState(
                activeSlot,
                brushId,
                settings.tool,
                settings,
                noteActiveIndex,
                noteWidths,
                noteShades,
                paint.gray,
                paint.eraseMode,
                paint.wetCanvas,
                paint.wetness,
                paint.transparentPaint,
                paint.watercolor,
                paint.maskingFluid
        );
    }

    void restoreTools(ToolLibrary library, BrushCatalog catalog, BrushSlots slots) {
        if (brushId != null && catalog != null && slots != null) {
            BrushCatalog.BrushEntry entry = catalog.byId(brushId);
            if (entry != null) {
                if (entry.noteProfile != null && noteWidths != null && noteShades != null) {
                    entry.noteProfile = NotePenProfile.restore(
                            entry.noteProfile.kind, noteActiveIndex, noteWidths, noteShades);
                }
                catalog.edit(entry.id, settings);
                library.edit(entry.settings);
                if (!selectBrushInSlots(slots, activeSlot, entry.id)) {
                    slots.clearActiveSlot();
                }
            } else {
                // Custom brush was deleted while on another page; keep its remembered settings safely.
                slots.clearActiveSlot();
                library.edit(settings);
            }
        } else {
            if (slots != null) slots.clearActiveSlot();
            library.select(tool);
            library.edit(settings);
        }
    }

    void restore(PaintState paint, ToolLibrary library, BrushCatalog catalog, BrushSlots slots) {
        restoreTools(library, catalog, slots);
        paint.gray = gray;
        paint.eraseMode = eraseMode && library.current().supportsEraseMode();
        paint.wetCanvas = wetCanvas;
        paint.wetness = wetness;
        paint.transparentPaint = transparentPaint;
        paint.watercolor = watercolor;
        paint.maskingFluid = maskingFluid;
    }

    private static boolean selectBrushInSlots(BrushSlots slots, int preferredSlot, String targetBrushId) {
        int visible = slots.visibleCount();
        if (preferredSlot >= 0 && preferredSlot < visible) {
            int subIndex = indexOfBrush(slots.slot(preferredSlot), targetBrushId);
            if (subIndex >= 0) {
                slots.selectSubBrush(preferredSlot, subIndex);
                return true;
            }
        }
        for (int i = 0; i < visible; i++) {
            int subIndex = indexOfBrush(slots.slot(i), targetBrushId);
            if (subIndex >= 0) {
                slots.selectSubBrush(i, subIndex);
                return true;
            }
        }
        return false;
    }

    private static int indexOfBrush(BrushSlots.Slot slot, String targetBrushId) {
        java.util.List<String> ids = slot.brushIds();
        for (int i = 0; i < ids.size(); i++) {
            if (targetBrushId.equals(ids.get(i))) return i;
        }
        return -1;
    }
}
