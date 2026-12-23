package io.github.mpdairy.monopaint;

import java.io.*;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import java.util.zip.CRC32;
import java.util.zip.CheckedOutputStream;

/**
 * Offloads inactive compressed painting pages (.tsm blobs) to app-private disk files so
 * multi-page books keep 0 bytes of inactive page data in Java heap. Falls back to in-memory
 * byte arrays when no directory is configured (e.g. pure-Java host tests).
 */
final class PageStore {
    static final PageStore MEMORY = new PageStore(null);
    private static volatile PageStore defaultStore = MEMORY;
    private static final AtomicLong SEQUENCE = new AtomicLong();
    private static final String PREFIX = "p_", SUFFIX = ".tsm";

    final File directory;
    private final long session = System.currentTimeMillis();

    PageStore(File directory) {
        this.directory = directory;
        if (directory != null) directory.mkdirs();
    }

    static PageStore getDefault() { return defaultStore; }
    static void setDefault(PageStore store) { defaultStore = store == null ? MEMORY : store; }
    boolean isDiskBacked() { return directory != null; }

    /** Immutable handle to one compressed .tsm page, either on disk or in memory. */
    static final class PageRef {
        final long length;
        final long crc32;
        final String fileName;
        private final File file;
        private final byte[] memory;

        private PageRef(byte[] memory, long crc32) {
            this.memory = memory; this.file = null; this.fileName = null;
            this.length = memory.length; this.crc32 = crc32;
        }
        private PageRef(File file, String fileName, long length, long crc32) {
            this.memory = null; this.file = file; this.fileName = fileName;
            this.length = length; this.crc32 = crc32;
        }
        boolean isDiskBacked() { return file != null; }
        byte[] memoryBytes() { return memory; }

        InputStream open() throws IOException {
            if (memory != null) return new ByteArrayInputStream(memory);
            return new BufferedInputStream(new FileInputStream(file), 16384);
        }

        void copyTo(OutputStream out) throws IOException {
            if (memory != null) { out.write(memory); return; }
            try (InputStream in = new FileInputStream(file)) {
                byte[] buffer = new byte[16384]; int read;
                while ((read = in.read(buffer)) != -1) out.write(buffer, 0, read);
            }
        }

        byte[] toBytes() throws IOException {
            if (memory != null) return memory;
            if (length > Integer.MAX_VALUE) throw new IOException("Page exceeds array limit");
            byte[] out = new byte[(int)length];
            try (DataInputStream in = new DataInputStream(new FileInputStream(file))) {
                in.readFully(out);
            }
            return out;
        }
    }

    static PageRef inMemory(byte[] bytes) {
        CRC32 crc = new CRC32(); crc.update(bytes);
        return new PageRef(bytes, crc.getValue());
    }

    PageRef store(byte[] bytes) throws IOException {
        CRC32 crc = new CRC32(); crc.update(bytes);
        if (directory == null) return new PageRef(bytes, crc.getValue());
        String name = nextName();
        File target = new File(directory, name);
        File temp = new File(directory, name + ".tmp");
        try (FileOutputStream out = new FileOutputStream(temp)) {
            out.write(bytes);
            out.flush();
        } catch (IOException e) { temp.delete(); throw e; }
        if (!temp.renameTo(target)) { temp.delete(); throw new IOException("Could not store page"); }
        return new PageRef(target, name, bytes.length, crc.getValue());
    }

    /** Streams a compressed page directly to disk without buffering it in Java heap. */
    PageRef store(InputStream in, long maxBytes) throws IOException {
        if (directory == null) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[16384]; int read;
            while ((read = in.read(buffer)) != -1) {
                if (out.size() + read > maxBytes) throw new IOException("Painting data exceeds size limit");
                out.write(buffer, 0, read);
            }
            return inMemory(out.toByteArray());
        }
        String name = nextName();
        File target = new File(directory, name);
        File temp = new File(directory, name + ".tmp");
        CRC32 crc = new CRC32(); long total = 0;
        try (FileOutputStream out = new FileOutputStream(temp)) {
            byte[] buffer = new byte[16384]; int read;
            while ((read = in.read(buffer)) != -1) {
                total += read;
                if (total > maxBytes) throw new IOException("Painting data exceeds size limit");
                crc.update(buffer, 0, read);
                out.write(buffer, 0, read);
            }
            out.flush();
        } catch (IOException e) { temp.delete(); throw e; }
        if (!temp.renameTo(target)) { temp.delete(); throw new IOException("Could not store page"); }
        return new PageRef(target, name, total, crc.getValue());
    }

    /** Compresses a page snapshot straight to disk (or memory if not disk-backed). */
    PageRef storeDocument(ToneDocument.Snapshot snapshot) throws IOException {
        if (directory == null) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            DocumentCodec.write(out, snapshot);
            return inMemory(out.toByteArray());
        }
        String name = nextName();
        File target = new File(directory, name);
        File temp = new File(directory, name + ".tmp");
        CRC32 crc = new CRC32();
        try (FileOutputStream raw = new FileOutputStream(temp);
             BufferedOutputStream buffered = new BufferedOutputStream(raw, 16384);
             CheckedOutputStream checked = new CheckedOutputStream(buffered, crc)) {
            DocumentCodec.write(checked, snapshot);
            checked.flush();
        } catch (IOException e) { temp.delete(); throw e; }
        long length = temp.length();
        if (!temp.renameTo(target)) { temp.delete(); throw new IOException("Could not store page"); }
        return new PageRef(target, name, length, crc.getValue());
    }

    /** Re-attaches an existing page file from an incremental recovery manifest. */
    PageRef existing(String fileName, long expectedLength, long expectedCrc) throws IOException {
        if (directory == null || !validFileName(fileName)) throw new IOException("Invalid stored page name");
        File target = new File(directory, fileName);
        if (!target.isFile() || target.length() != expectedLength) throw new IOException("Missing or truncated stored page");
        return new PageRef(target, fileName, expectedLength, expectedCrc);
    }

    static boolean validFileName(String name) {
        return name != null && name.startsWith(PREFIX) && name.endsWith(SUFFIX)
                && !name.contains("/") && !name.contains("\\") && !name.contains("..");
    }

    /** Removes unreferenced page files left behind by older sessions or replaced books. */
    void prune(Set<String> keep) {
        if (directory == null) return;
        File[] files = directory.listFiles();
        if (files == null) return;
        long cutoff = System.currentTimeMillis() - 30_000L;
        for (File f : files) {
            String name = f.getName();
            if (name.endsWith(".tmp") && f.lastModified() < cutoff) { f.delete(); continue; }
            if (validFileName(name) && (keep == null || !keep.contains(name)) && f.lastModified() < cutoff) f.delete();
        }
    }

    private String nextName() {
        directory.mkdirs();
        return PREFIX + Long.toHexString(session) + "_" + SEQUENCE.incrementAndGet() + SUFFIX;
    }
}
