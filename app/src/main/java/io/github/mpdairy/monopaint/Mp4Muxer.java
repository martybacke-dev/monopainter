package io.github.mpdairy.monopaint;

import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;

/**
 * Pure-Java ISO-BMFF (MP4) muxer for constant-frame-rate H.264/AVC video streams.
 *
 * <p>Avoids Android's native {@code MediaMuxer}/{@code MPEG4Writer}, which crashes on Supernote
 * Android 11 firmware (RK3566) when {@code MPEG4Writer} fails {@code SCHED_FIFO} thread creation
 * and subsequently calls {@code pthread_join} on an uninitialized {@code pthread_t}.
 */
final class Mp4Muxer implements Closeable {
    private static final int FTYP_SIZE = 32;
    private static final long MDAT_HEADER_OFFSET = FTYP_SIZE;
    private static final long MDAT_PAYLOAD_OFFSET = FTYP_SIZE + 8;

    private final File file;
    private final int width;
    private final int height;
    private final int fps;
    private final int orientationDegrees;
    private final BufferedOutputStream out;

    private byte[] sps;
    private byte[] pps;
    private long mdatPayloadBytes;
    private final ArrayList<Integer> sampleSizes = new ArrayList<>();
    private final ArrayList<Integer> syncSamples = new ArrayList<>();
    private boolean finished;

    Mp4Muxer(File file, int width, int height, int fps, int orientationDegrees) throws IOException {
        this.file = file;
        this.width = width;
        this.height = height;
        this.fps = Math.max(1, fps);
        this.orientationDegrees = ((orientationDegrees % 360) + 360) % 360;
        this.out = new BufferedOutputStream(new FileOutputStream(file), 65536);

        // Write ftyp box (32 bytes)
        ByteArrayOutputStream ftyp = new ByteArrayOutputStream(FTYP_SIZE);
        DataOutputStream d = new DataOutputStream(ftyp);
        d.writeInt(FTYP_SIZE);
        writeFourCC(d, "ftyp");
        writeFourCC(d, "isom");
        d.writeInt(0x00000200);
        writeFourCC(d, "isom");
        writeFourCC(d, "iso2");
        writeFourCC(d, "avc1");
        writeFourCC(d, "mp41");
        out.write(ftyp.toByteArray());

        // Write placeholder mdat header (8 bytes); size patched on finish().
        out.write(new byte[]{0, 0, 0, 8, 'm', 'd', 'a', 't'});
    }

    /** Sets raw SPS/PPS NAL payloads (with or without Annex-B start codes). */
    void setConfig(byte[] spsData, byte[] ppsData) {
        if (spsData != null && spsData.length > 0) {
            ArrayList<byte[]> nals = splitAnnexB(spsData, 0, spsData.length);
            if (!nals.isEmpty()) sps = nals.get(0);
        }
        if (ppsData != null && ppsData.length > 0) {
            ArrayList<byte[]> nals = splitAnnexB(ppsData, 0, ppsData.length);
            if (!nals.isEmpty()) pps = nals.get(0);
        }
    }

    /**
     * Appends one encoded H.264 access unit (Annex-B formatted from {@code MediaCodec}).
     * Extracts SPS/PPS if present, converts remaining NALs to 4-byte length-prefixed AVCC format,
     * and writes them to {@code mdat}.
     */
    void writeAnnexBSample(byte[] data, int offset, int length, boolean isKeyFrame) throws IOException {
        if (finished) throw new IOException("Muxer already finished");
        if (length <= 0) return;

        ArrayList<byte[]> nals = splitAnnexB(data, offset, length);
        int sampleBytes = 0;
        boolean hasIdr = isKeyFrame;

        for (byte[] nal : nals) {
            if (nal.length == 0) continue;
            int nalType = nal[0] & 0x1F;
            if (nalType == 7) {
                if (sps == null) sps = nal;
                continue;
            }
            if (nalType == 8) {
                if (pps == null) pps = nal;
                continue;
            }
            if (nalType == 5) hasIdr = true;

            writeInt32(out, nal.length);
            out.write(nal);
            sampleBytes += 4 + nal.length;
        }

        if (sampleBytes > 0) {
            mdatPayloadBytes += sampleBytes;
            sampleSizes.add(sampleBytes);
            if (hasIdr || sampleSizes.size() == 1) {
                syncSamples.add(sampleSizes.size()); // 1-based sample index
            }
        }
    }

    /** Finalizes {@code mdat} size, appends {@code moov}, and closes the file. */
    void finish() throws IOException {
        if (finished) return;
        finished = true;
        if (sampleSizes.isEmpty()) {
            out.close();
            throw new IOException("No video samples were written");
        }
        if (sps == null || sps.length < 4 || pps == null || pps.length == 0) {
            out.close();
            throw new IOException("Missing H.264 SPS/PPS codec configuration");
        }

        byte[] moov = buildMoov();
        out.write(moov);
        out.flush();
        out.close();

        long mdatTotal = 8L + mdatPayloadBytes;
        if (mdatTotal > 0xFFFFFFFFL) {
            throw new IOException("Video exceeds 4 GB MP4 limit");
        }
        try (RandomAccessFile raf = new RandomAccessFile(file, "rw")) {
            raf.seek(MDAT_HEADER_OFFSET);
            raf.writeInt((int) mdatTotal);
        }
    }

    @Override public void close() throws IOException {
        if (!finished) {
            finished = true;
            out.close();
        }
    }

    private byte[] buildMoov() throws IOException {
        int sampleCount = sampleSizes.size();
        byte[] mvhd = buildMvhd(sampleCount);
        byte[] trak = buildTrak(sampleCount);
        return box("moov", mvhd, trak);
    }

    private byte[] buildMvhd(int sampleCount) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream(108);
        DataOutputStream d = new DataOutputStream(b);
        d.writeInt(0); // version 0, flags 0
        d.writeInt(0); // creation_time
        d.writeInt(0); // modification_time
        d.writeInt(fps); // timescale
        d.writeInt(sampleCount); // duration
        d.writeInt(0x00010000); // rate = 1.0
        d.writeShort(0x0100); // volume = 1.0
        d.writeShort(0); // reserved
        d.writeInt(0);
        d.writeInt(0);
        writeMatrix(d, 0); // identity matrix
        for (int i = 0; i < 6; i++) d.writeInt(0); // pre_defined
        d.writeInt(2); // next_track_ID
        return box("mvhd", b.toByteArray());
    }

    private byte[] buildTrak(int sampleCount) throws IOException {
        return box("trak", buildTkhd(sampleCount), buildMdia(sampleCount));
    }

    private byte[] buildTkhd(int sampleCount) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream(92);
        DataOutputStream d = new DataOutputStream(b);
        d.writeInt(0x00000003); // version 0, flags = track_enabled | track_in_movie
        d.writeInt(0); // creation_time
        d.writeInt(0); // modification_time
        d.writeInt(1); // track_ID
        d.writeInt(0); // reserved
        d.writeInt(sampleCount); // duration
        d.writeInt(0);
        d.writeInt(0);
        d.writeShort(0); // layer
        d.writeShort(0); // alternate_group
        d.writeShort(0); // volume (0 for video)
        d.writeShort(0); // reserved
        writeMatrix(d, orientationDegrees);
        d.writeInt(width << 16);
        d.writeInt(height << 16);
        return box("tkhd", b.toByteArray());
    }

    private byte[] buildMdia(int sampleCount) throws IOException {
        return box("mdia", buildMdhd(sampleCount), buildHdlr(), buildMinf(sampleCount));
    }

    private byte[] buildMdhd(int sampleCount) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream(32);
        DataOutputStream d = new DataOutputStream(b);
        d.writeInt(0); // version 0, flags 0
        d.writeInt(0); // creation_time
        d.writeInt(0); // modification_time
        d.writeInt(fps); // timescale
        d.writeInt(sampleCount); // duration
        d.writeShort(0x55C4); // language = "und"
        d.writeShort(0);
        return box("mdhd", b.toByteArray());
    }

    private byte[] buildHdlr() throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream(45);
        DataOutputStream d = new DataOutputStream(b);
        d.writeInt(0); // version 0, flags 0
        d.writeInt(0); // pre_defined
        writeFourCC(d, "vide");
        d.writeInt(0);
        d.writeInt(0);
        d.writeInt(0);
        d.write("VideoHandler\0".getBytes(StandardCharsets.US_ASCII));
        return box("hdlr", b.toByteArray());
    }

    private byte[] buildMinf(int sampleCount) throws IOException {
        return box("minf", buildVmhd(), buildDinf(), buildStbl(sampleCount));
    }

    private byte[] buildVmhd() throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream(12);
        DataOutputStream d = new DataOutputStream(b);
        d.writeInt(0x00000001); // version 0, flags 1
        d.writeShort(0); // graphicsmode
        d.writeShort(0);
        d.writeShort(0);
        d.writeShort(0);
        return box("vmhd", b.toByteArray());
    }

    private byte[] buildDinf() throws IOException {
        ByteArrayOutputStream url = new ByteArrayOutputStream(4);
        new DataOutputStream(url).writeInt(0x00000001); // self-contained flag
        byte[] urlBox = box("url ", url.toByteArray());
        ByteArrayOutputStream dref = new ByteArrayOutputStream(8 + urlBox.length);
        DataOutputStream d = new DataOutputStream(dref);
        d.writeInt(0); // version 0, flags 0
        d.writeInt(1); // entry_count
        d.write(urlBox);
        return box("dinf", box("dref", dref.toByteArray()));
    }

    private byte[] buildStbl(int sampleCount) throws IOException {
        return box("stbl",
                buildStsd(),
                buildStts(sampleCount),
                buildStss(),
                buildStsc(sampleCount),
                buildStsz(),
                buildStco());
    }

    private byte[] buildStsd() throws IOException {
        byte[] avcC = buildAvcC();
        ByteArrayOutputStream avc1 = new ByteArrayOutputStream(78 + avcC.length);
        DataOutputStream d = new DataOutputStream(avc1);
        for (int i = 0; i < 6; i++) d.writeByte(0); // reserved
        d.writeShort(1); // data_reference_index
        d.writeShort(0); // pre_defined
        d.writeShort(0); // reserved
        d.writeInt(0);
        d.writeInt(0);
        d.writeInt(0);
        d.writeShort(width);
        d.writeShort(height);
        d.writeInt(0x00480000); // horizresolution 72 dpi
        d.writeInt(0x00480000); // vertresolution 72 dpi
        d.writeInt(0); // reserved
        d.writeShort(1); // frame_count
        for (int i = 0; i < 32; i++) d.writeByte(0); // compressorname
        d.writeShort(0x0018); // depth = 24
        d.writeShort(-1); // pre_defined = -1
        d.write(avcC);
        byte[] avc1Box = box("avc1", avc1.toByteArray());

        ByteArrayOutputStream stsd = new ByteArrayOutputStream(8 + avc1Box.length);
        DataOutputStream sd = new DataOutputStream(stsd);
        sd.writeInt(0); // version 0, flags 0
        sd.writeInt(1); // entry_count
        sd.write(avc1Box);
        return box("stsd", stsd.toByteArray());
    }

    private byte[] buildAvcC() throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream(16 + sps.length + pps.length);
        DataOutputStream d = new DataOutputStream(b);
        d.writeByte(1); // configurationVersion
        d.writeByte(sps[1]); // AVCProfileIndication
        d.writeByte(sps[2]); // profile_compatibility
        d.writeByte(sps[3]); // AVCLevelIndication
        d.writeByte(0xFF); // 6 bits reserved (111111) + 2 bits lengthSizeMinusOne (3 => 4-byte NAL lengths)
        d.writeByte(0xE1); // 3 bits reserved (111) + 5 bits numOfSequenceParameterSets (1)
        d.writeShort(sps.length);
        d.write(sps);
        d.writeByte(1); // numOfPictureParameterSets
        d.writeShort(pps.length);
        d.write(pps);
        return box("avcC", b.toByteArray());
    }

    private byte[] buildStts(int sampleCount) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream(16);
        DataOutputStream d = new DataOutputStream(b);
        d.writeInt(0); // version 0, flags 0
        d.writeInt(1); // entry_count
        d.writeInt(sampleCount);
        d.writeInt(1); // sample_delta = 1 tick at timescale=fps
        return box("stts", b.toByteArray());
    }

    private byte[] buildStss() throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream(8 + syncSamples.size() * 4);
        DataOutputStream d = new DataOutputStream(b);
        d.writeInt(0); // version 0, flags 0
        d.writeInt(syncSamples.size());
        for (int idx : syncSamples) d.writeInt(idx);
        return box("stss", b.toByteArray());
    }

    private byte[] buildStsc(int sampleCount) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream(20);
        DataOutputStream d = new DataOutputStream(b);
        d.writeInt(0); // version 0, flags 0
        d.writeInt(1); // entry_count
        d.writeInt(1); // first_chunk
        d.writeInt(sampleCount); // samples_per_chunk
        d.writeInt(1); // sample_description_index
        return box("stsc", b.toByteArray());
    }

    private byte[] buildStsz() throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream(12 + sampleSizes.size() * 4);
        DataOutputStream d = new DataOutputStream(b);
        d.writeInt(0); // version 0, flags 0
        d.writeInt(0); // sample_size = 0 (variable)
        d.writeInt(sampleSizes.size());
        for (int sz : sampleSizes) d.writeInt(sz);
        return box("stsz", b.toByteArray());
    }

    private byte[] buildStco() throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream(12);
        DataOutputStream d = new DataOutputStream(b);
        d.writeInt(0); // version 0, flags 0
        d.writeInt(1); // entry_count
        d.writeInt((int) MDAT_PAYLOAD_OFFSET);
        return box("stco", b.toByteArray());
    }

    private static byte[] box(String type, byte[]... children) throws IOException {
        int total = 8;
        for (byte[] c : children) total += c.length;
        ByteArrayOutputStream b = new ByteArrayOutputStream(total);
        DataOutputStream d = new DataOutputStream(b);
        d.writeInt(total);
        writeFourCC(d, type);
        for (byte[] c : children) d.write(c);
        return b.toByteArray();
    }

    private static void writeFourCC(DataOutputStream d, String code) throws IOException {
        for (int i = 0; i < 4; i++) d.writeByte(code.charAt(i));
    }

    private static void writeInt32(BufferedOutputStream out, int v) throws IOException {
        out.write((v >>> 24) & 0xFF);
        out.write((v >>> 16) & 0xFF);
        out.write((v >>> 8) & 0xFF);
        out.write(v & 0xFF);
    }

    /** Writes a 3×3 ISO-BMFF fixed-point display matrix for 0°, 90°, 180°, or 270° clockwise rotation. */
    private static void writeMatrix(DataOutputStream d, int degrees) throws IOException {
        int a, b, c, e;
        switch (degrees) {
            case 90:
                a = 0; b = 0x00010000; c = 0xFFFF0000; e = 0;
                break;
            case 180:
                a = 0xFFFF0000; b = 0; c = 0; e = 0xFFFF0000;
                break;
            case 270:
                a = 0; b = 0xFFFF0000; c = 0x00010000; e = 0;
                break;
            default:
                a = 0x00010000; b = 0; c = 0; e = 0x00010000;
                break;
        }
        d.writeInt(a); d.writeInt(b); d.writeInt(0);
        d.writeInt(c); d.writeInt(e); d.writeInt(0);
        d.writeInt(0); d.writeInt(0); d.writeInt(0x40000000);
    }

    /** Splits an Annex-B byte buffer into individual NAL unit payloads (start codes stripped). */
    static ArrayList<byte[]> splitAnnexB(byte[] data, int offset, int length) {
        ArrayList<byte[]> result = new ArrayList<>();
        int end = offset + length;
        int i = offset;
        int nalStart = -1;
        while (i < end) {
            int startCodeLen = 0;
            if (i + 3 < end && data[i] == 0 && data[i + 1] == 0 && data[i + 2] == 0 && data[i + 3] == 1) {
                startCodeLen = 4;
            } else if (i + 2 < end && data[i] == 0 && data[i + 1] == 0 && data[i + 2] == 1) {
                startCodeLen = 3;
            }
            if (startCodeLen > 0) {
                if (nalStart >= 0 && i > nalStart) {
                    result.add(Arrays.copyOfRange(data, nalStart, i));
                }
                i += startCodeLen;
                nalStart = i;
            } else {
                i++;
            }
        }
        if (nalStart >= 0 && end > nalStart) {
            result.add(Arrays.copyOfRange(data, nalStart, end));
        } else if (nalStart < 0 && length > 0) {
            // Raw NAL payload without Annex-B start code
            result.add(Arrays.copyOfRange(data, offset, end));
        }
        return result;
    }
}
