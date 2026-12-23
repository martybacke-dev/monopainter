package io.github.mpdairy.monopaint;

import java.io.*;
import java.util.ArrayList;
import java.util.zip.*;

/** One ZIP-based .mpaint/.tsm file: a manifest and ordered, checksummed logical-tone pages. */
final class BookCodec {
    private static final int MAGIC = 0x54534231, PAGE_SIZES_MAGIC = 0x54534232;
    private static final int MAX_STREAM_BYTES = 64 * 1024 * 1024;

    static void write(OutputStream output, DrawingBook.Snapshot snapshot) throws IOException {
        ArrayList<PageStore.PageRef> pages = new ArrayList<>(snapshot.pages);
        if (snapshot.packedActivePageRef != null) pages.set(snapshot.index, snapshot.packedActivePageRef);
        else {
            ByteArrayOutputStream active = new ByteArrayOutputStream(); DocumentCodec.write(active, snapshot.activePage);
            pages.set(snapshot.index, PageStore.inMemory(active.toByteArray()));
        }
        long size = 0; for (PageStore.PageRef page : pages) size += page.length;
        if (size > DrawingBook.MAX_PACKED_BYTES) throw new IOException("Painting exceeds the page storage limit");
        try (ZipOutputStream zip = new ZipOutputStream(new FilterOutputStream(output) {
            @Override public void write(byte[] bytes, int offset, int length) throws IOException { out.write(bytes, offset, length); }
            @Override public void close() throws IOException { flush(); }
        })) {
            ByteArrayOutputStream manifest = new ByteArrayOutputStream(); DataOutputStream info = new DataOutputStream(manifest);
            info.writeInt(PAGE_SIZES_MAGIC); info.writeInt(snapshot.width); info.writeInt(snapshot.height); info.writeInt(pages.size()); info.writeInt(snapshot.index);
            for (int choice : snapshot.canvasChoices) info.writeByte(choice);
            entry(zip, "manifest", manifest.toByteArray());
            for (int i = 0; i < pages.size(); i++) entry(zip, "pages/" + (i + 1) + ".tsm", pages.get(i));
            zip.finish(); zip.flush();
        }
    }
    private static void entry(ZipOutputStream zip, String name, byte[] bytes) throws IOException {
        CRC32 crc = new CRC32(); crc.update(bytes); ZipEntry entry = new ZipEntry(name);
        entry.setMethod(ZipEntry.STORED); entry.setSize(bytes.length); entry.setCompressedSize(bytes.length); entry.setCrc(crc.getValue());
        zip.putNextEntry(entry); zip.write(bytes); zip.closeEntry();
    }
    private static void entry(ZipOutputStream zip, String name, PageStore.PageRef ref) throws IOException {
        ZipEntry entry = new ZipEntry(name);
        entry.setMethod(ZipEntry.STORED); entry.setSize(ref.length); entry.setCompressedSize(ref.length); entry.setCrc(ref.crc32);
        zip.putNextEntry(entry); ref.copyTo(zip); zip.closeEntry();
    }

    /**
     * Opens a painting file directly via {@link ZipFile} and offloads inactive pages to {@code store}
     * without loading the entire archive into Java heap or inflating inactive pages.
     */
    static DrawingBook open(File file, PageStore store) throws IOException {
        byte[] prefix = new byte[4]; int read;
        try (FileInputStream in = new FileInputStream(file)) { read = in.read(prefix); }
        if (read == 4 && prefix[0] == 'T' && prefix[1] == 'S' && prefix[2] == 'M' && (prefix[3] >= '1' && prefix[3] <= '5')) {
            try (InputStream in = new BufferedInputStream(new FileInputStream(file), 16384)) {
                return new DrawingBook(DocumentCodec.read(in), store);
            }
        }
        try (ZipFile zip = new ZipFile(file)) {
            ZipEntry manifestEntry = zip.getEntry("manifest");
            if (manifestEntry == null) throw new IOException("Missing page manifest");
            byte[] header;
            try (InputStream in = zip.getInputStream(manifestEntry)) { header = bounded(in, 20 + DrawingBook.MAX_PAGES); }
            if (header.length < 20) throw new IOException("Invalid page manifest");
            DataInputStream info = new DataInputStream(new ByteArrayInputStream(header));
            int magic = info.readInt();
            if (magic != MAGIC && magic != PAGE_SIZES_MAGIC) throw new IOException("Unknown painting format");
            int width = info.readInt(), height = info.readInt(), count = info.readInt(), active = info.readInt();
            try { ToneDocument.validateSize(width, height); } catch (IllegalArgumentException e) { throw new IOException("Invalid page dimensions", e); }
            if (count < 1 || count > DrawingBook.MAX_PAGES || active < 0 || active >= count) throw new IOException("Invalid page count");
            if (header.length != (magic == MAGIC ? 20 : 20 + count)) throw new IOException("Invalid page manifest");
            int[] choices = new int[count];
            if (magic == PAGE_SIZES_MAGIC) for (int i = 0; i < count; i++) {
                choices[i] = info.readUnsignedByte();
                if (choices[i] > 2) throw new IOException("Invalid canvas choice");
            }
            if (zip.size() != count + 1) throw new IOException("Incomplete page directory");
            ArrayList<PageStore.PageRef> pages = new ArrayList<>(count); long total = 0; ToneDocument selected = null;
            for (int i = 0; i < count; i++) {
                ZipEntry entry = zip.getEntry("pages/" + (i + 1) + ".tsm");
                if (entry == null) throw new IOException("Missing or unordered page");
                PageStore.PageRef ref;
                try (InputStream in = zip.getInputStream(entry)) {
                    ref = store.store(in, DrawingBook.MAX_PACKED_BYTES - total);
                }
                total += ref.length;
                if (total > DrawingBook.MAX_PACKED_BYTES) throw new IOException("Painting is too large");
                if (i == active) {
                    try (InputStream in = ref.open()) { selected = DocumentCodec.read(in); }
                    if (magic == MAGIC && (selected.width != width || selected.height != height)) throw new IOException("Page size mismatch");
                }
                pages.add(ref);
            }
            DrawingBook book = new DrawingBook(width, height, pages, active, selected, store);
            book.restoreCanvasChoices(choices); return book;
        }
    }

    static DrawingBook read(InputStream input) throws IOException {
        byte[] archive = bounded(input, MAX_STREAM_BYTES + 65536);
        if (archive.length >= 4 && archive[0] == 'T' && archive[1] == 'S' && archive[2] == 'M' && (archive[3] >= '1' && archive[3] <= '5'))
            return new DrawingBook(DocumentCodec.read(new ByteArrayInputStream(archive)));
        // Require the complete central-directory footer, including when local entries are intact.
        int end = archive.length - 22;
        if (end < 0 || archive[end] != 0x50 || archive[end + 1] != 0x4b || archive[end + 2] != 5 || archive[end + 3] != 6
                || archive[end + 20] != 0 || archive[end + 21] != 0) throw new IOException("Incomplete painting archive");
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(archive))) {
            ZipEntry entry = zip.getNextEntry();
            if (entry == null || !entry.getName().equals("manifest")) throw new IOException("Missing page manifest");
            byte[] header = bounded(zip, 20 + DrawingBook.MAX_PAGES); if (header.length < 20) throw new IOException("Invalid page manifest");
            DataInputStream info = new DataInputStream(new ByteArrayInputStream(header));
            int magic = info.readInt();
            if (magic != MAGIC && magic != PAGE_SIZES_MAGIC) throw new IOException("Unknown painting format");
            int width = info.readInt(), height = info.readInt(), count = info.readInt(), active = info.readInt();
            try { ToneDocument.validateSize(width, height); } catch (IllegalArgumentException e) { throw new IOException("Invalid page dimensions", e); }
            if (count < 1 || count > DrawingBook.MAX_PAGES || active < 0 || active >= count) throw new IOException("Invalid page count");
            if (header.length != (magic == MAGIC ? 20 : 20 + count)) throw new IOException("Invalid page manifest");
            int[] choices = new int[count];
            if (magic == PAGE_SIZES_MAGIC) for (int i = 0; i < count; i++) {
                choices[i] = info.readUnsignedByte();
                if (choices[i] > 2) throw new IOException("Invalid canvas choice");
            }
            int entries = (archive[end + 10] & 255) | ((archive[end + 11] & 255) << 8);
            if (entries != count + 1) throw new IOException("Incomplete page directory");
            ArrayList<byte[]> pages = new ArrayList<>(); long total = 0; ToneDocument selected = null;
            for (int i = 0; i < count; i++) {
                entry = zip.getNextEntry();
                if (entry == null || !entry.getName().equals("pages/" + (i + 1) + ".tsm")) throw new IOException("Missing or unordered page");
                byte[] bytes = bounded(zip, MAX_STREAM_BYTES); total += bytes.length;
                if (total > DrawingBook.MAX_PACKED_BYTES) throw new IOException("Painting is too large");
                if (i == active) {
                    selected = DocumentCodec.read(new ByteArrayInputStream(bytes));
                    if (magic == MAGIC && (selected.width != width || selected.height != height)) throw new IOException("Page size mismatch");
                } else DocumentCodec.validate(new ByteArrayInputStream(bytes), magic == MAGIC ? width : 0, magic == MAGIC ? height : 0);
                pages.add(bytes);
            }
            if (zip.getNextEntry() != null) throw new IOException("Unexpected archive entry");
            DrawingBook book = new DrawingBook(width, height, pages, active, selected);
            book.restoreCanvasChoices(choices); return book;
        }
    }
    /** Decodes only the first page, for previews; skips the rest of the book. */
    static ToneDocument readFirstPage(InputStream input) throws IOException {
        BufferedInputStream buffered = new BufferedInputStream(input); buffered.mark(4);
        byte[] magic = new byte[4]; int read = 0, n;
        while (read < 4 && (n = buffered.read(magic, read, 4 - read)) > 0) read += n;
        buffered.reset();
        if (read == 4 && magic[0] == 'T' && magic[1] == 'S' && magic[2] == 'M' && (magic[3] >= '1' && magic[3] <= '5'))
            return DocumentCodec.read(buffered);
        ZipInputStream zip = new ZipInputStream(buffered);
        for (ZipEntry entry; (entry = zip.getNextEntry()) != null; )
            if (entry.getName().equals("pages/1.tsm"))
                return DocumentCodec.read(new ByteArrayInputStream(bounded(zip, MAX_STREAM_BYTES)));
        throw new IOException("Missing first page");
    }
    private static byte[] bounded(InputStream input, int limit) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream(); byte[] buffer = new byte[8192]; int read;
        while ((read = input.read(buffer)) != -1) {
            if (output.size() + read > limit) throw new IOException("Painting data exceeds size limit"); output.write(buffer, 0, read);
        }
        return output.toByteArray();
    }
    private BookCodec() {}
}
