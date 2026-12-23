package io.github.mpdairy.monopaint;

import java.io.*;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;

/** Atomically keep the working drawing, its save destination and whether it has unsaved changes together. */
final class RecoveryCodec {
    // TSR2 adds the unsaved flag; TSR1 and older recoveries count as unsaved.
    // TSR3 is an O(1) incremental manifest referencing disk-backed pages in PageStore.
    private static final int MAGIC = 0x54535232, MAGIC_TSR1 = 0x54535231, MAGIC_INDEX = 0x54535233;

    static void write(OutputStream output, DrawingBook.Snapshot book, String path) throws IOException {
        if (!path.isEmpty() && !DrawingFiles.validPath(path)) throw new IOException("Invalid recovery destination");
        DataOutputStream header = new DataOutputStream(output);
        header.writeInt(MAGIC);
        header.writeUTF(path);
        header.writeBoolean(book.unsaved);
        BookCodec.write(output, book);
    }

    static Recovered read(InputStream input) throws IOException {
        BufferedInputStream buffered = new BufferedInputStream(input);
        buffered.mark(4);
        DataInputStream header = new DataInputStream(buffered);
        int magic = header.readInt();
        if (magic != MAGIC && magic != MAGIC_TSR1) {
            buffered.reset();
            return new Recovered(BookCodec.read(buffered), "", true);
        }
        String path = header.readUTF();
        if (!path.isEmpty() && !DrawingFiles.validPath(path)) throw new IOException("Invalid recovery destination");
        boolean unsaved = magic == MAGIC_TSR1 || header.readBoolean();
        return new Recovered(BookCodec.read(buffered), path, unsaved);
    }

    /**
     * Writes an O(1) incremental recovery manifest referencing disk-backed pages in {@code store}.
     * Only the active page (if modified) is compressed and written; inactive pages stay untouched on disk.
     * Returns the set of page filenames referenced by this manifest.
     */
    static Set<String> writeIndex(OutputStream output, DrawingBook.Snapshot book, String path, PageStore store) throws IOException {
        if (!path.isEmpty() && !DrawingFiles.validPath(path)) throw new IOException("Invalid recovery destination");
        if (!store.isDiskBacked()) throw new IOException("Incremental recovery requires a disk-backed PageStore");
        ArrayList<PageStore.PageRef> refs = new ArrayList<>(book.pages);
        PageStore.PageRef activeRef = book.packedActivePageRef;
        if (activeRef == null || !activeRef.isDiskBacked()) activeRef = store.storeDocument(book.activePage);
        refs.set(book.index, activeRef);
        Set<String> keep = new HashSet<>();
        for (int i = 0; i < refs.size(); i++) {
            PageStore.PageRef ref = refs.get(i);
            if (ref == null) throw new IOException("Missing page " + (i + 1));
            if (!ref.isDiskBacked()) {
                ref = store.store(ref.toBytes());
                refs.set(i, ref);
            }
            keep.add(ref.fileName);
        }
        DataOutputStream out = new DataOutputStream(output);
        out.writeInt(MAGIC_INDEX);
        out.writeUTF(path);
        out.writeBoolean(book.unsaved);
        out.writeInt(book.width);
        out.writeInt(book.height);
        out.writeInt(refs.size());
        out.writeInt(book.index);
        for (int choice : book.canvasChoices) out.writeByte(choice);
        for (PageStore.PageRef ref : refs) {
            out.writeUTF(ref.fileName);
            out.writeLong(ref.length);
            out.writeLong(ref.crc32);
        }
        out.flush();
        return keep;
    }

    /** Restores a book from an O(1) incremental recovery manifest, decoding only the active page. */
    static Recovered readIndex(InputStream input, PageStore store) throws IOException {
        DataInputStream in = new DataInputStream(new BufferedInputStream(input));
        if (in.readInt() != MAGIC_INDEX) throw new IOException("Unknown recovery index");
        String path = in.readUTF();
        if (!path.isEmpty() && !DrawingFiles.validPath(path)) throw new IOException("Invalid recovery destination");
        boolean unsaved = in.readBoolean();
        int width = in.readInt(), height = in.readInt(), count = in.readInt(), active = in.readInt();
        try { ToneDocument.validateSize(width, height); } catch (IllegalArgumentException e) { throw new IOException("Invalid page dimensions", e); }
        if (count < 1 || count > DrawingBook.MAX_PAGES || active < 0 || active >= count) throw new IOException("Invalid page count");
        int[] choices = new int[count];
        for (int i = 0; i < count; i++) {
            choices[i] = in.readUnsignedByte();
            if (choices[i] > 2) throw new IOException("Invalid canvas choice");
        }
        ArrayList<PageStore.PageRef> refs = new ArrayList<>(count);
        long total = 0;
        for (int i = 0; i < count; i++) {
            String name = in.readUTF(); long len = in.readLong(); long crc = in.readLong();
            PageStore.PageRef ref = store.existing(name, len, crc);
            total += ref.length;
            if (total > DrawingBook.MAX_PACKED_BYTES) throw new IOException("Painting is too large");
            refs.add(ref);
        }
        ToneDocument selected;
        try (InputStream activeIn = refs.get(active).open()) { selected = DocumentCodec.read(activeIn); }
        DrawingBook book = new DrawingBook(width, height, refs, active, selected, store);
        book.restoreCanvasChoices(choices);
        return new Recovered(book, path, unsaved);
    }

    static final class Recovered {
        final DrawingBook book;
        final String path;
        Recovered(DrawingBook book, String path, boolean unsaved) {
            this.book = book; this.path = path;
            if (unsaved) book.markUnsaved();
        }
    }
    private RecoveryCodec() {}
}
