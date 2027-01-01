package io.github.mpdairy.monopaint;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;

/** Ordered pages; only one or two recently used tone documents stay decoded, and inactive compressed pages offload to {@link PageStore}. */
final class DrawingBook {
    static final int MAX_PAGES = 200;
    /** Maximum total compressed bytes across all pages in one painting (512 MiB, disk-backed). */
    static final long MAX_PACKED_BYTES = 512L * 1024 * 1024;
    final int width, height;
    private final PageStore store;
    private final ArrayList<PageStore.PageRef> pages = new ArrayList<>();
    private final LinkedHashMap<Integer, ToneDocument> cache = new LinkedHashMap<>(4, .75f, true);
    private final java.util.HashMap<Integer, Long> packedRevisions = new java.util.HashMap<>();
    // Unsaved changes: book-level edits (pages, canvas choices, edited pages leaving the cache)
    // plus each decoded page's revision as of the last save or load.
    private long edits, savedEdits;
    private final java.util.HashMap<Integer, Long> savedRevisions = new java.util.HashMap<>();
    private int index;
    /** Single-page predictive preload kept off the LRU cache while scrolling; cleared when idle. */
    private int preloadedIndex = -1;
    private ToneDocument preloaded;
    private final ArrayList<Integer> canvasChoices = new ArrayList<>();
    /** Session-only per-page brush, settings, color, and wetness state; never persisted to disk. */
    private final ArrayList<PageToolState> pageToolStates = new ArrayList<>();

    int canvasChoice() { return canvasChoices.get(index); }
    void setCanvasChoice(int choice) {
        if (choice < 0 || choice > 2) throw new IllegalArgumentException("Invalid canvas choice");
        if (canvasChoices.set(index, choice) != choice) edits++;
    }
    PageToolState toolState() { return pageToolStates.get(index); }
    PageToolState toolStateAt(int pageIndex) { return pageToolStates.get(pageIndex); }
    void setToolState(PageToolState state) { pageToolStates.set(index, state); }

    DrawingBook(ToneDocument first) { this(first, PageStore.getDefault()); }
    DrawingBook(ToneDocument first, PageStore store) {
        this.store = store == null ? PageStore.MEMORY : store;
        width = first.width; height = first.height; pages.add(null); canvasChoices.add(0); pageToolStates.add(null); cache.put(0, first);
        savedRevisions.put(0, first.revision());
    }
    DrawingBook(int width, int height, ArrayList<byte[]> pages, int index) throws IOException {
        this(width, height, toRefs(pages), index, null, PageStore.MEMORY);
    }
    DrawingBook(int width, int height, ArrayList<byte[]> pages, int index, ToneDocument decoded) throws IOException {
        this(width, height, toRefs(pages), index, decoded, PageStore.MEMORY);
    }
    DrawingBook(int width, int height, ArrayList<PageStore.PageRef> pages, int index, ToneDocument decoded, PageStore store) throws IOException {
        ToneDocument.validateSize(width, height); this.width = width; this.height = height;
        this.store = store == null ? PageStore.MEMORY : store;
        if (pages.isEmpty() || pages.size() > MAX_PAGES || index < 0 || index >= pages.size()) throw new IOException("Invalid page list");
        this.pages.addAll(pages); for (int i = 0; i < pages.size(); i++) { canvasChoices.add(0); pageToolStates.add(null); }
        this.index = index; cache.put(index, decoded == null ? decode(pages.get(index)) : decoded);
        packedRevisions.put(index, current().revision()); savedRevisions.put(index, current().revision());
    }
    private static ArrayList<PageStore.PageRef> toRefs(ArrayList<byte[]> raw) {
        ArrayList<PageStore.PageRef> refs = new ArrayList<>(raw.size());
        for (byte[] bytes : raw) refs.add(bytes == null ? null : PageStore.inMemory(bytes));
        return refs;
    }

    int count() { return pages.size(); }
    int index() { return index; }
    ToneDocument current() { return cache.get(index); }
    int cachedPageCount() { return cache.size() + (preloaded != null ? 1 : 0); }
    long cachedMemoryBytes() {
        long total = 0;
        for (ToneDocument page : cache.values()) total += page.layerMemoryBytes() + page.historyBytes();
        if (preloaded != null) total += preloaded.layerMemoryBytes() + preloaded.historyBytes();
        return total;
    }
    /** Returns the stored page ref for {@code target} if it is valid and not already decoded in memory, else null. */
    PageStore.PageRef preloadCandidate(int target) {
        if (target < 0 || target >= pages.size() || target == index || cache.containsKey(target) || target == preloadedIndex) return null;
        return pages.get(target);
    }
    /** Stores a background-decoded page for instant upcoming navigation. */
    void putPreloaded(int target, ToneDocument document) {
        if (target < 0 || target >= pages.size() || target == index || cache.containsKey(target) || document == null) return;
        preloadedIndex = target; preloaded = document;
    }
    /** Drops any speculatively preloaded page from memory (e.g. after scrolling goes idle). */
    void clearPreloaded() { preloadedIndex = -1; preloaded = null; }
    int offloadedPageCount() {
        int n = 0;
        for (PageStore.PageRef ref : pages) if (ref != null && ref.isDiskBacked()) n++;
        return n;
    }
    long offloadedBytes() {
        long total = 0;
        for (PageStore.PageRef ref : pages) if (ref != null) total += ref.length;
        return total;
    }
    /** File names of all disk-backed working pages currently referenced by this book. */
    java.util.Set<String> diskPageNames() {
        java.util.HashSet<String> names = new java.util.HashSet<>();
        for (PageStore.PageRef ref : pages) if (ref != null && ref.fileName != null) names.add(ref.fileName);
        return names;
    }

    void select(int target) throws IOException {
        if (target < 0 || target >= count()) throw new IllegalArgumentException("Invalid page");
        if (target == index) return;
        retainCurrent();
        ToneDocument next = cache.get(target);
        if (next == null && target == preloadedIndex && preloaded != null) {
            next = preloaded; preloadedIndex = -1; preloaded = null;
            packedRevisions.put(target, next.revision()); savedRevisions.put(target, next.revision());
        } else if (next == null) {
            next = decode(pages.get(target)); packedRevisions.put(target, next.revision()); savedRevisions.put(target, next.revision());
        }
        index = target; cache.put(index, next); evict();
    }
    void addPage() throws IOException {
        addPage(current().paperTexture());
    }
    void addPage(PaperTexture.Config paperTexture) throws IOException {
        insertPages(pages.size(), 1, paperTexture);
    }
    /** Inserts {@code count} blank pages either before or after the current page, selecting the first new page. */
    void addPages(boolean before, int count) throws IOException {
        insertPages(before ? index : index + 1, count, current().paperTexture());
    }
    /** Inserts {@code count} blank pages starting at {@code position} (0..count), selecting the first new page. */
    void insertPages(int position, int count, PaperTexture.Config paperTexture) throws IOException {
        if (position < 0 || position > count()) throw new IllegalArgumentException("Invalid insert position: " + position);
        if (count < 1) throw new IllegalArgumentException("Page count must be at least 1");
        if (count() + count > MAX_PAGES) {
            throw new IOException("This painting has " + count() + " of " + MAX_PAGES + " pages. Start a new painting for more pages.");
        }
        clearPreloaded();
        retainCurrent();
        ToneDocument firstNew = new ToneDocument(width, height);
        if (paperTexture != null && paperTexture.isActive()) firstNew.setPaperTexture(paperTexture);
        PageStore.PageRef blankRef = null;
        if (count > 1) {
            blankRef = store.storeDocument(firstNew.layerSnapshot());
            long size = blankRef.length * (count - 1L);
            for (PageStore.PageRef page : pages) if (page != null) size += page.length;
            if (size > MAX_PACKED_BYTES) throw new IOException("This painting is full. Save it and start a new painting.");
        }
        shiftPages(position, count);
        pages.add(position, null);
        canvasChoices.add(position, 0);
        pageToolStates.add(position, null);
        for (int i = 1; i < count; i++) {
            pages.add(position + i, blankRef);
            canvasChoices.add(position + i, 0);
            pageToolStates.add(position + i, null);
        }
        index = position;
        cache.put(index, firstNew);
        edits++;
        evict();
    }
    /** Computes the destination 0-based index when moving page {@code from} before or after {@code anchor}. */
    static int moveTargetIndex(int from, int anchor, boolean before) {
        if (from == anchor) return from;
        if (before) return from < anchor ? anchor - 1 : anchor;
        return from < anchor ? anchor : anchor + 1;
    }
    /** Moves page {@code from} to position {@code to}, keeping the active page selected at its updated index. */
    boolean movePage(int from, int to) {
        if (from < 0 || from >= count() || to < 0 || to >= count()) {
            throw new IllegalArgumentException("Invalid page move: " + from + " -> " + to);
        }
        if (from == to) return false;
        clearPreloaded();
        PageStore.PageRef movedRef = pages.remove(from);
        pages.add(to, movedRef);
        int movedChoice = canvasChoices.remove(from);
        canvasChoices.add(to, movedChoice);
        PageToolState movedTools = pageToolStates.remove(from);
        pageToolStates.add(to, movedTools);
        LinkedHashMap<Integer, ToneDocument> remappedCache = new LinkedHashMap<>(4, .75f, true);
        for (java.util.Map.Entry<Integer, ToneDocument> entry : cache.entrySet()) {
            remappedCache.put(remapMovedIndex(entry.getKey(), from, to), entry.getValue());
        }
        cache.clear();
        cache.putAll(remappedCache);
        remapMovedKeys(packedRevisions, from, to);
        remapMovedKeys(savedRevisions, from, to);
        index = remapMovedIndex(index, from, to);
        edits++;
        return true;
    }
    private static int remapMovedIndex(int idx, int from, int to) {
        if (idx == from) return to;
        if (from < to && idx > from && idx <= to) return idx - 1;
        if (from > to && idx >= to && idx < from) return idx + 1;
        return idx;
    }
    private static void remapMovedKeys(java.util.HashMap<Integer, Long> map, int from, int to) {
        java.util.HashMap<Integer, Long> remapped = new java.util.HashMap<>();
        for (java.util.Map.Entry<Integer, Long> entry : map.entrySet()) {
            remapped.put(remapMovedIndex(entry.getKey(), from, to), entry.getValue());
        }
        map.clear();
        map.putAll(remapped);
    }
    /** Inserts a copy of the current page right after it, without its undo history, and selects the copy. */
    void duplicatePage() throws IOException {
        if (count() >= MAX_PAGES) throw new IOException("This painting has " + MAX_PAGES + " pages. Start a new painting for more pages.");
        clearPreloaded();
        retainCurrent();
        PageStore.PageRef packed = currentPackedRef(); long size = packed.length;
        for (PageStore.PageRef page : pages) if (page != null) size += page.length;
        if (size > MAX_PACKED_BYTES) throw new IOException("This painting is full. Save it and start a new painting.");
        ToneDocument copy = decode(packed);
        int target = index + 1;
        shiftPages(target, 1);
        pages.add(target, packed); canvasChoices.add(target, canvasChoice()); pageToolStates.add(target, pageToolStates.get(index));
        index = target; cache.put(index, copy); packedRevisions.put(index, copy.revision()); edits++; evict();
    }
    /** Inserts a copy of page {@code sourceIndex} right after it without changing which page is active. */
    void duplicatePageAt(int sourceIndex) throws IOException {
        if (sourceIndex < 0 || sourceIndex >= count()) throw new IllegalArgumentException("Invalid page");
        if (count() >= MAX_PAGES) throw new IOException("This painting has " + MAX_PAGES + " pages. Start a new painting for more pages.");
        clearPreloaded();
        retainCurrent();
        PageStore.PageRef packed = packedRefFor(sourceIndex);
        long size = packed.length;
        for (PageStore.PageRef page : pages) if (page != null) size += page.length;
        if (size > MAX_PACKED_BYTES) throw new IOException("This painting is full. Save it and start a new painting.");
        int target = sourceIndex + 1;
        shiftPages(target, 1);
        pages.add(target, packed);
        canvasChoices.add(target, canvasChoices.get(sourceIndex));
        pageToolStates.add(target, pageToolStates.get(sourceIndex));
        if (index >= target) index++;
        edits++;
    }
    private PageStore.PageRef packedRefFor(int pageIndex) throws IOException {
        ToneDocument cached = cache.get(pageIndex);
        if (cached != null) {
            Long rev = packedRevisions.get(pageIndex);
            if (rev != null && rev == cached.revision() && pages.get(pageIndex) != null) {
                return pages.get(pageIndex);
            }
            PageStore.PageRef packed = store.storeDocument(cached.layerSnapshot());
            pages.set(pageIndex, packed);
            packedRevisions.put(pageIndex, cached.revision());
            return packed;
        }
        return pages.get(pageIndex);
    }
    /** Removes the current page and selects the page after it, or the one before when it was last. */
    void deletePage() throws IOException {
        deletePages(new int[]{index});
    }
    /** Removes one or more pages by 0-based index, keeping at least one page in the book. */
    void deletePages(int[] indices) throws IOException {
        if (indices == null || indices.length == 0) return;
        int total = count();
        boolean[] deleted = new boolean[total];
        int deleteCount = 0;
        for (int idx : indices) {
            if (idx < 0 || idx >= total) throw new IllegalArgumentException("Invalid page index: " + idx);
            if (!deleted[idx]) {
                deleted[idx] = true;
                deleteCount++;
            }
        }
        if (deleteCount == 0) return;
        if (deleteCount >= total) throw new IOException("A painting keeps at least one page.");
        clearPreloaded();

        int survivorOld;
        if (!deleted[index]) {
            survivorOld = index;
        } else {
            survivorOld = -1;
            for (int i = index + 1; i < total; i++) {
                if (!deleted[i]) { survivorOld = i; break; }
            }
            if (survivorOld < 0) {
                for (int i = index - 1; i >= 0; i--) {
                    if (!deleted[i]) { survivorOld = i; break; }
                }
            }
        }
        // Decode the page to show before changing anything, so a damaged page leaves the book whole.
        ToneDocument shown = cache.get(survivorOld);
        if (shown == null) {
            shown = decode(pages.get(survivorOld));
            packedRevisions.put(survivorOld, shown.revision());
            savedRevisions.put(survivorOld, shown.revision());
        }
        int[] newIndex = new int[total];
        int nextPos = 0;
        for (int i = 0; i < total; i++) {
            newIndex[i] = deleted[i] ? -1 : nextPos++;
        }
        for (int i = total - 1; i >= 0; i--) {
            if (deleted[i]) {
                pages.remove(i);
                canvasChoices.remove(i);
                pageToolStates.remove(i);
            }
        }
        LinkedHashMap<Integer, ToneDocument> newCache = new LinkedHashMap<>(4, .75f, true);
        for (java.util.Map.Entry<Integer, ToneDocument> entry : cache.entrySet()) {
            int mapped = newIndex[entry.getKey()];
            if (mapped >= 0) newCache.put(mapped, entry.getValue());
        }
        cache.clear();
        cache.putAll(newCache);
        remapSurvivingKeys(packedRevisions, newIndex);
        remapSurvivingKeys(savedRevisions, newIndex);
        index = newIndex[survivorOld];
        cache.put(index, shown);
        edits++;
        evict();
    }
    private static void remapSurvivingKeys(java.util.HashMap<Integer, Long> map, int[] newIndex) {
        java.util.HashMap<Integer, Long> remapped = new java.util.HashMap<>();
        for (java.util.Map.Entry<Integer, Long> entry : map.entrySet()) {
            int mapped = newIndex[entry.getKey()];
            if (mapped >= 0) remapped.put(mapped, entry.getValue());
        }
        map.clear();
        map.putAll(remapped);
    }
    /** Moves the cached documents and revisions of pages from {@code first} on by {@code by}. */
    private void shiftPages(int first, int by) {
        LinkedHashMap<Integer, ToneDocument> shifted = new LinkedHashMap<>(4, .75f, true);
        for (java.util.Map.Entry<Integer, ToneDocument> page : cache.entrySet()) shifted.put(shift(page.getKey(), first, by), page.getValue());
        cache.clear(); cache.putAll(shifted);
        shiftKeys(packedRevisions, first, by); shiftKeys(savedRevisions, first, by);
    }
    private static int shift(int page, int first, int by) { return page >= first ? page + by : page; }
    private static void shiftKeys(java.util.HashMap<Integer, Long> map, int first, int by) {
        java.util.HashMap<Integer, Long> shifted = new java.util.HashMap<>();
        for (java.util.Map.Entry<Integer, Long> page : map.entrySet()) shifted.put(shift(page.getKey(), first, by), page.getValue());
        map.clear(); map.putAll(shifted);
    }
    private void retainCurrent() throws IOException {
        // Browsing does not change a page. Keep its already-compressed storage handle,
        // including after decoding an evicted page, instead of deflating it again.
        if (currentPackedRef() != null) return;
        PageStore.PageRef packed = store.storeDocument(current().layerSnapshot());
        long size = packed.length;
        for (int i = 0; i < pages.size(); i++) if (i != index && pages.get(i) != null) size += pages.get(i).length;
        if (size > MAX_PACKED_BYTES) throw new IOException("This painting is full. Save it and start a new painting.");
        pages.set(index, packed); packedRevisions.put(index, current().revision()); current().trimHistory(8 * 1024 * 1024);
    }
    private PageStore.PageRef currentPackedRef() {
        Long revision = packedRevisions.get(index);
        return revision != null && revision == current().revision() ? pages.get(index) : null;
    }
    private void evict() {
        long pixels = 0; for (ToneDocument page : cache.values()) pixels += (long)page.width * page.height * page.layerCount() * 2;
        while (cache.size() > 1 && (cache.size() > 2 || pixels > 32L * 1024 * 1024)) {
            int removedIndex = cache.keySet().iterator().next();
            ToneDocument removed = cache.remove(removedIndex); packedRevisions.remove(removedIndex);
            if (!Long.valueOf(removed.revision()).equals(savedRevisions.remove(removedIndex))) edits++;
            pixels -= (long)removed.width * removed.height * removed.layerCount() * 2;
        }
    }
    private ToneDocument decode(PageStore.PageRef packed) throws IOException {
        try (InputStream in = packed.open()) { return DocumentCodec.read(in); }
    }
    static byte[] encode(ToneDocument document) throws IOException {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        DocumentCodec.write(out, document.layerSnapshot()); return out.toByteArray();
    }
    static byte[] encode(int width, int height, byte[] tones) throws IOException {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        DocumentCodec.write(out, width, height, tones); return out.toByteArray();
    }
    void restoreCanvasChoices(int[] choices) {
        if (choices.length != count()) throw new IllegalArgumentException("Invalid canvas choices");
        for (int i = 0; i < choices.length; i++) canvasChoices.set(i, choices[i]);
    }
    /** Whether anything changed since this book was loaded, created blank, or last {@link #markSaved saved}. */
    boolean unsaved() {
        if (edits != savedEdits) return true;
        for (java.util.Map.Entry<Integer, ToneDocument> page : cache.entrySet())
            if (!Long.valueOf(page.getValue().revision()).equals(savedRevisions.get(page.getKey()))) return true;
        return false;
    }
    /** Records that {@code saved}, taken from this book, reached its file; later edits stay unsaved. */
    void markSaved(Snapshot saved) {
        savedEdits = saved.edits; savedRevisions.clear(); savedRevisions.putAll(saved.revisions);
    }
    /** For a recovered book whose changes were never saved. */
    void markUnsaved() { edits++; }
    Snapshot snapshot() { return new Snapshot(this); }

    static final class Snapshot {
        final int width, height, index;
        final ToneDocument.Snapshot activePage;
        final PageStore.PageRef packedActivePageRef;
        /** In-memory packed bytes for the active page when not disk-backed, or null. */
        final byte[] packedActivePage;
        final ArrayList<PageStore.PageRef> pages;
        final ArrayList<Integer> canvasChoices;
        final boolean unsaved;
        private final long edits;
        private final java.util.HashMap<Integer, Long> revisions = new java.util.HashMap<>();

        Snapshot(DrawingBook book) {
            unsaved = book.unsaved(); edits = book.edits;
            for (java.util.Map.Entry<Integer, ToneDocument> page : book.cache.entrySet()) revisions.put(page.getKey(), page.getValue().revision());
            width = book.width; height = book.height; index = book.index; pages = new ArrayList<>(book.pages);
            canvasChoices = new ArrayList<>(book.canvasChoices);
            activePage = book.current().layerSnapshot();
            packedActivePageRef = book.currentPackedRef();
            packedActivePage = packedActivePageRef == null ? null : packedActivePageRef.memoryBytes();
        }
        int count() { return pages.size(); }
        /** Decodes one page without selecting it or touching the live book's undo history. */
        ToneDocument page(int i) throws IOException {
            if (i == index) return new ToneDocument(activePage.width, activePage.height, activePage.layers, activePage.active, activePage.mask, activePage.paperTexture, activePage.guide);
            try (InputStream in = pages.get(i).open()) { return DocumentCodec.read(in); }
        }
    }
}
