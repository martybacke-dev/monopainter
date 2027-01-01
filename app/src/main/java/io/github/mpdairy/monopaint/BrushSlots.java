package io.github.mpdairy.monopaint;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Configurable toolbar brush slots, each holding an ordered list of quick-access
 * brush IDs from {@link BrushCatalog}. Pure Java for host unit checks.
 */
final class BrushSlots {
    static final int MIN_SLOTS = 2;
    static final int MAX_SLOTS = 8;
    static final int MAX_SUB_BRUSHES = 12;

    static final String[] DEFAULT_BRUSH_IDS = {
            BrushCatalog.ID_ROUND_BRUSH,
            BrushCatalog.ID_DRY_BRUSH_PEN,
            BrushCatalog.ID_PENCIL,
            BrushCatalog.ID_AIRBRUSH,
            BrushCatalog.ID_FLAT_BRUSH,
            BrushCatalog.ID_WET_BRUSH_PEN,
            BrushCatalog.ID_FILBERT_BRUSH,
            BrushCatalog.ID_OIL_FILBERT
    };

    private final Slot[] slots = new Slot[MAX_SLOTS];
    private int visibleCount;
    private int activeSlot = 0;
    private int lastActiveSlot = 0;

    BrushSlots(int visibleCount) {
        this.visibleCount = clampSlotCount(visibleCount);
        for (int i = 0; i < MAX_SLOTS; i++) {
            slots[i] = new Slot(DEFAULT_BRUSH_IDS[i]);
        }
        if (lastActiveSlot >= this.visibleCount) lastActiveSlot = 0;
        activeSlot = lastActiveSlot;
    }

    static int clampSlotCount(int count) {
        return Math.max(MIN_SLOTS, Math.min(MAX_SLOTS, count));
    }

    int visibleCount() {
        return visibleCount;
    }

    void setVisibleCount(int count) {
        visibleCount = clampSlotCount(count);
        if (lastActiveSlot >= visibleCount) lastActiveSlot = visibleCount - 1;
        if (activeSlot >= visibleCount) activeSlot = lastActiveSlot;
    }

    /** Active slot index (0..visibleCount-1), or -1 when a utility tool is active. */
    int activeSlot() {
        return activeSlot;
    }

    /** Last brush slot selected, used to return from non-brush tools/modes. */
    int lastActiveSlot() {
        return Math.max(0, Math.min(visibleCount - 1, lastActiveSlot));
    }

    void selectSlot(int slotIndex) {
        checkSlotIndex(slotIndex);
        activeSlot = slotIndex;
        lastActiveSlot = slotIndex;
    }

    void clearActiveSlot() {
        activeSlot = -1;
    }

    /** Moves visible brush slot {@code from} to {@code to}, keeping the active brush selected. */
    boolean moveSlot(int from, int to) {
        if (from < 0 || from >= visibleCount || to < 0 || to >= visibleCount || from == to) {
            return false;
        }
        Slot moving = slots[from];
        if (from < to) {
            for (int i = from; i < to; i++) slots[i] = slots[i + 1];
        } else {
            for (int i = from; i > to; i--) slots[i] = slots[i - 1];
        }
        slots[to] = moving;
        if (activeSlot >= 0) activeSlot = remapIndex(activeSlot, from, to);
        lastActiveSlot = remapIndex(lastActiveSlot, from, to);
        return true;
    }

    /** Moves visible brush slot {@code slotIndex} by {@code direction} (-1 up/left, +1 down/right). */
    boolean moveSlotBy(int slotIndex, int direction) {
        return moveSlot(slotIndex, slotIndex + direction);
    }

    private static int remapIndex(int idx, int from, int to) {
        if (idx == from) return to;
        if (from < to && idx > from && idx <= to) return idx - 1;
        if (from > to && idx >= to && idx < from) return idx + 1;
        return idx;
    }

    Slot slot(int slotIndex) {
        checkSlotBounds(slotIndex);
        return slots[slotIndex];
    }

    String activeBrushId(int slotIndex) {
        return slot(slotIndex).activeBrushId();
    }

    String activeBrushId() {
        return activeSlot < 0 ? null : activeBrushId(activeSlot);
    }

    void setActiveBrush(int slotIndex, String brushId) {
        checkValidId(brushId);
        Slot s = slot(slotIndex);
        s.brushIds.set(s.activeIndex, brushId);
    }

    int addSubBrush(int slotIndex, String brushId) {
        checkValidId(brushId);
        Slot s = slot(slotIndex);
        if (s.brushIds.size() >= MAX_SUB_BRUSHES) {
            throw new IllegalStateException("This slot is full (" + MAX_SUB_BRUSHES + " brushes)");
        }
        s.brushIds.add(brushId);
        s.activeIndex = s.brushIds.size() - 1;
        return s.activeIndex;
    }

    void selectSubBrush(int slotIndex, int entryIndex) {
        Slot s = slot(slotIndex);
        if (entryIndex < 0 || entryIndex >= s.brushIds.size()) {
            throw new IllegalArgumentException("Invalid sub-brush index: " + entryIndex);
        }
        s.activeIndex = entryIndex;
        selectSlot(slotIndex);
    }

    void removeSubBrush(int slotIndex, int entryIndex) {
        Slot s = slot(slotIndex);
        if (s.brushIds.size() <= 1) {
            throw new IllegalStateException("Each slot must keep at least one brush");
        }
        if (entryIndex < 0 || entryIndex >= s.brushIds.size()) {
            throw new IllegalArgumentException("Invalid sub-brush index: " + entryIndex);
        }
        s.brushIds.remove(entryIndex);
        if (s.activeIndex >= s.brushIds.size()) s.activeIndex = s.brushIds.size() - 1;
        else if (entryIndex < s.activeIndex) s.activeIndex--;
    }

    /** Moves sub-brush {@code from} to {@code to} within {@code slotIndex}, keeping the active brush selected. */
    boolean moveSubBrush(int slotIndex, int from, int to) {
        Slot s = slot(slotIndex);
        int count = s.brushIds.size();
        if (from < 0 || from >= count || to < 0 || to >= count || from == to) {
            return false;
        }
        String moving = s.brushIds.remove(from);
        s.brushIds.add(to, moving);
        s.activeIndex = remapIndex(s.activeIndex, from, to);
        return true;
    }

    /** Moves sub-brush {@code entryIndex} within {@code slotIndex} by {@code direction} (-1 up, +1 down). */
    boolean moveSubBrushBy(int slotIndex, int entryIndex, int direction) {
        return moveSubBrush(slotIndex, entryIndex, entryIndex + direction);
    }

    void onBrushDeleted(String deletedId, String fallbackId) {
        checkValidId(fallbackId);
        for (int i = 0; i < MAX_SLOTS; i++) {
            Slot s = slots[i];
            for (int j = 0; j < s.brushIds.size(); j++) {
                if (s.brushIds.get(j).equals(deletedId)) {
                    s.brushIds.set(j, fallbackId);
                }
            }
        }
    }

    void sanitizeAgainst(BrushCatalog catalog) {
        for (int i = 0; i < MAX_SLOTS; i++) {
            Slot s = slots[i];
            String fallback = DEFAULT_BRUSH_IDS[i];
            if (s.brushIds.isEmpty()) s.brushIds.add(fallback);
            for (int j = 0; j < s.brushIds.size(); j++) {
                if (catalog.byId(s.brushIds.get(j)) == null) {
                    s.brushIds.set(j, fallback);
                }
            }
            if (s.activeIndex < 0 || s.activeIndex >= s.brushIds.size()) s.activeIndex = 0;
        }
    }

    void restoreSlotState(int slotIndex, int activeIndex, List<String> brushIds) {
        checkSlotBounds(slotIndex);
        Slot s = slots[slotIndex];
        s.brushIds.clear();
        if (brushIds != null) {
            for (String id : brushIds) {
                if (id != null && !id.isEmpty() && s.brushIds.size() < MAX_SUB_BRUSHES) {
                    s.brushIds.add(id);
                }
            }
        }
        if (s.brushIds.isEmpty()) s.brushIds.add(DEFAULT_BRUSH_IDS[slotIndex]);
        s.activeIndex = Math.max(0, Math.min(s.brushIds.size() - 1, activeIndex));
    }

    void restoreActiveState(int activeSlot, int lastActiveSlot) {
        this.lastActiveSlot = Math.max(0, Math.min(visibleCount - 1, lastActiveSlot));
        this.activeSlot = activeSlot < 0 ? -1 : Math.max(0, Math.min(visibleCount - 1, activeSlot));
    }

    private void checkSlotIndex(int slotIndex) {
        if (slotIndex < 0 || slotIndex >= visibleCount) {
            throw new IllegalArgumentException("Invalid visible brush slot: " + slotIndex);
        }
    }

    private void checkSlotBounds(int slotIndex) {
        if (slotIndex < 0 || slotIndex >= MAX_SLOTS) {
            throw new IllegalArgumentException("Invalid brush slot: " + slotIndex);
        }
    }

    private static void checkValidId(String brushId) {
        if (brushId == null || brushId.trim().isEmpty()) {
            throw new IllegalArgumentException("Brush ID cannot be empty");
        }
    }

    static final class Slot {
        int activeIndex;
        final ArrayList<String> brushIds = new ArrayList<>();

        Slot(String initialBrushId) {
            brushIds.add(initialBrushId);
            activeIndex = 0;
        }

        String activeBrushId() {
            return brushIds.get(activeIndex);
        }

        List<String> brushIds() {
            return Collections.unmodifiableList(brushIds);
        }
    }
}
