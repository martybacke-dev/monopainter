package io.github.mpdairy.monopaint;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.media.Image;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.media.MediaFormat;
import android.util.Range;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Encodes a sequence of internal scratch frame files into a standard H.264/AVC MP4 video using
 * Android's built-in {@link MediaCodec} and {@link MediaMuxer} (API 27+, zero third-party deps).
 *
 * <p>Handles encoder resolution limits cleanly: when a portrait frame exceeds an encoder's
 * landscape-oriented maximum dimensions (e.g. Supernote's 1280×720 software AVC or 1920×1088
 * hardware AVC), frames are encoded rotated 90° CCW in landscape and tagged with
 * {@link MediaMuxer#setOrientationHint(int)} = 90 so every player displays them upright.
 */
final class TimelapseEncoder {
    private static final String MIME_AVC = MediaFormat.MIMETYPE_VIDEO_AVC;
    private static final long TIMEOUT_US = 10_000L;

    static final class CancelledException extends IOException {
        CancelledException() { super("Timelapse export canceled"); }
    }

    interface ProgressCallback {
        void onProgress(int completedFrames, int totalFrames, String phaseText);
    }

    private static final class ConfiguredEncoder {
        final MediaCodec codec;
        final int encWidth;
        final int encHeight;
        /** Extra CCW quarter-turns applied before encoding; matched by {@link #orientationHint}. */
        final int encodeQuarterTurns;
        final int orientationHint;

        ConfiguredEncoder(MediaCodec codec, int encWidth, int encHeight, int encodeQuarterTurns, int orientationHint) {
            this.codec = codec;
            this.encWidth = encWidth;
            this.encHeight = encHeight;
            this.encodeQuarterTurns = encodeQuarterTurns;
            this.orientationHint = orientationHint;
        }
    }

    private TimelapseEncoder() { }

    /**
     * Encodes the selected scratch frames plus trailing hold frames to {@code outputMp4}.
     * Deletes {@code outputMp4} if canceled or if encoding fails.
     */
    static void encodeMp4(
            File outputMp4,
            List<File> scratchFrames,
            int[] selectedIndices,
            int holdFrames,
            int outWidth,
            int outHeight,
            int fps,
            int extraQuarterTurns,
            AtomicBoolean cancelled,
            ProgressCallback progress) throws IOException {
        if (selectedIndices == null || selectedIndices.length == 0) {
            throw new IOException("No frames recorded");
        }
        int totalFrames = selectedIndices.length + Math.max(0, holdFrames);

        ConfiguredEncoder enc = null;
        Mp4Muxer muxer = null;
        Bitmap work = null;

        try {
            enc = createAndStartEncoder(outWidth, outHeight, fps);
            int encW = enc.encWidth;
            int encH = enc.encHeight;
            int quarterTurns = (((extraQuarterTurns + enc.encodeQuarterTurns) % 4) + 4) % 4;

            work = Bitmap.createBitmap(encW, encH, Bitmap.Config.ARGB_8888);
            Canvas workCanvas = new Canvas(work);
            Paint drawPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
            int[] pixels = new int[encW * encH];

            muxer = new Mp4Muxer(outputMp4, encW, encH, fps, enc.orientationHint);
            MediaCodec.BufferInfo bufferInfo = new MediaCodec.BufferInfo();

            int encodedIndex = 0;
            int lastDecodedIdx = -1;

            for (int i = 0; i < totalFrames; i++) {
                if (cancelled != null && cancelled.get()) throw new CancelledException();

                int srcIdx = i < selectedIndices.length
                        ? selectedIndices[i]
                        : selectedIndices[selectedIndices.length - 1];

                if (srcIdx != lastDecodedIdx) {
                    File frameFile = scratchFrames.get(srcIdx);
                    Bitmap decoded = BitmapFactory.decodeFile(frameFile.getAbsolutePath());
                    if (decoded == null) {
                        throw new IOException("Could not read recorded frame " + (srcIdx + 1));
                    }
                    try {
                        renderFitted(decoded, workCanvas, encW, encH, quarterTurns, drawPaint);
                    } finally {
                        decoded.recycle();
                    }
                    work.getPixels(pixels, 0, encW, 0, 0, encW, encH);
                    lastDecodedIdx = srcIdx;
                }

                long ptsUs = encodedIndex * 1_000_000L / fps;
                boolean fed = false;
                while (!fed) {
                    if (cancelled != null && cancelled.get()) throw new CancelledException();
                    int inputIndex = enc.codec.dequeueInputBuffer(TIMEOUT_US);
                    if (inputIndex >= 0) {
                        int size = fillYuv420Input(enc.codec, inputIndex, pixels, encW, encH);
                        enc.codec.queueInputBuffer(inputIndex, 0, size, ptsUs, 0);
                        fed = true;
                    }
                    drainOutput(enc.codec, muxer, bufferInfo, false);
                }

                encodedIndex++;
                if (progress != null) {
                    progress.onProgress(encodedIndex, totalFrames, null);
                }
            }

            if (cancelled != null && cancelled.get()) throw new CancelledException();
            if (progress != null) progress.onProgress(totalFrames, totalFrames, "Finalizing MP4…");

            boolean eosSent = false;
            while (!eosSent) {
                if (cancelled != null && cancelled.get()) throw new CancelledException();
                int inputIndex = enc.codec.dequeueInputBuffer(TIMEOUT_US);
                if (inputIndex >= 0) {
                    long ptsUs = encodedIndex * 1_000_000L / fps;
                    enc.codec.queueInputBuffer(inputIndex, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                    eosSent = true;
                } else {
                    drainOutput(enc.codec, muxer, bufferInfo, false);
                }
            }

            drainOutput(enc.codec, muxer, bufferInfo, true);
            muxer.finish();
        } catch (IOException | RuntimeException error) {
            outputMp4.delete();
            if (error instanceof IOException) throw (IOException) error;
            throw new IOException("Video encoding failed: " + error.getMessage(), error);
        } finally {
            if (work != null) work.recycle();
            if (enc != null) {
                try { enc.codec.stop(); } catch (RuntimeException ignored) { }
                try { enc.codec.release(); } catch (RuntimeException ignored) { }
            }
            if (muxer != null) {
                try { muxer.close(); } catch (IOException | RuntimeException ignored) { }
            }
        }

        if (!outputMp4.isFile() || outputMp4.length() < 512) {
            outputMp4.delete();
            throw new IOException("Encoded MP4 file was empty");
        }
    }

    /**
     * Selects an AVC encoder, preferring hardware encoders (e.g. Supernote's 1080p RK3566 AVC
     * encoder) and falling back to Google's software AVC encoder, fitting dimensions to the
     * encoder's declared {@link MediaCodecInfo.VideoCapabilities}.
     */
    private static ConfiguredEncoder createAndStartEncoder(int reqWidth, int reqHeight, int fps) throws IOException {
        MediaCodecList list = new MediaCodecList(MediaCodecList.REGULAR_CODECS);
        ArrayList<MediaCodecInfo> software = new ArrayList<>();
        ArrayList<MediaCodecInfo> hardware = new ArrayList<>();
        for (MediaCodecInfo info : list.getCodecInfos()) {
            if (!info.isEncoder() || !supportsAvc(info)) continue;
            String lower = info.getName().toLowerCase(Locale.ROOT);
            if (lower.startsWith("c2.android.") || lower.startsWith("omx.google.")) {
                software.add(info);
            } else {
                hardware.add(info);
            }
        }
        ArrayList<MediaCodecInfo> candidates = new ArrayList<>(software.size() + hardware.size());
        candidates.addAll(hardware);
        candidates.addAll(software);

        IOException lastError = null;
        for (MediaCodecInfo info : candidates) {
            int[] fit = fitForEncoder(info, reqWidth, reqHeight);
            int encW = fit[0];
            int encH = fit[1];
            int encQuarterTurns = fit[2];
            int orientationHint = fit[3];
            int bitRate = Math.max(1_500_000, Math.min(8_000_000, (int) ((long) encW * encH * fps / 8L)));

            MediaCodec codec = null;
            try {
                codec = MediaCodec.createByCodecName(info.getName());
                MediaFormat format = MediaFormat.createVideoFormat(MIME_AVC, encW, encH);
                format.setInteger(MediaFormat.KEY_COLOR_FORMAT,
                        MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible);
                format.setInteger(MediaFormat.KEY_BIT_RATE, bitRate);
                format.setInteger(MediaFormat.KEY_FRAME_RATE, fps);
                format.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2);
                codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
                codec.start();
                return new ConfiguredEncoder(codec, encW, encH, encQuarterTurns, orientationHint);
            } catch (IOException | RuntimeException error) {
                lastError = error instanceof IOException ? (IOException) error : new IOException(error);
                if (codec != null) {
                    try { codec.release(); } catch (RuntimeException ignored) { }
                }
            }
        }
        throw lastError != null ? lastError : new IOException("No H.264 video encoder available on this device");
    }

    /**
     * Returns {@code {encWidth, encHeight, encodeQuarterTurns, muxerOrientationHint}} guaranteed
     * to fit within the encoder's {@link MediaCodecInfo.VideoCapabilities}.
     */
    private static int[] fitForEncoder(MediaCodecInfo info, int reqW, int reqH) {
        MediaCodecInfo.VideoCapabilities caps = null;
        try {
            MediaCodecInfo.CodecCapabilities cc = info.getCapabilitiesForType(MIME_AVC);
            if (cc != null) caps = cc.getVideoCapabilities();
        } catch (RuntimeException ignored) { }

        if (caps == null) {
            return new int[]{align16(reqW), align16(reqH), 0, 0};
        }

        // 1. Direct fit without rotation.
        int w = align16(reqW);
        int h = align16(reqH);
        if (caps.isSizeSupported(w, h)) {
            return new int[]{w, h, 0, 0};
        }

        // 2. If portrait and swapped landscape fits directly, encode rotated 90° CCW + hint 90°.
        if (reqH > reqW && caps.isSizeSupported(h, w)) {
            return new int[]{h, w, 3, 90};
        }

        // 3. Scale down to fit within supported width/height bounds.
        Range<Integer> widths = caps.getSupportedWidths();
        Range<Integer> heights = caps.getSupportedHeights();
        int maxW = widths.getUpper();
        int maxH = heights.getUpper();
        int minW = Math.max(16, widths.getLower());
        int minH = Math.max(16, heights.getLower());

        boolean rotateToLandscape = reqH > reqW && maxW > maxH;
        int srcW = rotateToLandscape ? reqH : reqW;
        int srcH = rotateToLandscape ? reqW : reqH;
        double scale = Math.min(1.0, Math.min(maxW / (double) srcW, maxH / (double) srcH));
        int fitW = clamp(align16Floor(srcW * scale), minW, maxW);
        int fitH = clamp(align16Floor(srcH * scale), minH, maxH);

        // Step down if aspect/block-count limit still rejects it.
        while (!caps.isSizeSupported(fitW, fitH) && fitW > minW && fitH > minH) {
            fitW = Math.max(minW, align16Floor(fitW * 0.9));
            fitH = Math.max(minH, align16Floor(fitH * 0.9));
        }

        return rotateToLandscape
                ? new int[]{fitW, fitH, 3, 90}
                : new int[]{fitW, fitH, 0, 0};
    }

    private static int align16(double value) {
        return Math.max(16, ((int) Math.round(value / 16.0)) * 16);
    }

    private static int align16Floor(double value) {
        return Math.max(16, ((int) Math.floor(value / 16.0)) * 16);
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static boolean supportsAvc(MediaCodecInfo info) {
        for (String type : info.getSupportedTypes()) {
            if (MIME_AVC.equalsIgnoreCase(type)) return true;
        }
        return false;
    }

    private static void renderFitted(
            Bitmap src, Canvas dstCanvas, int dstW, int dstH, int quarterTurns, Paint paint) {
        dstCanvas.drawColor(Color.WHITE);
        int srcW = src.getWidth();
        int srcH = src.getHeight();
        boolean swap = (quarterTurns & 1) != 0;
        int rotW = swap ? srcH : srcW;
        int rotH = swap ? srcW : srcH;

        float scale = Math.min(dstW / (float) rotW, dstH / (float) rotH);
        Matrix m = new Matrix();
        m.postTranslate(-srcW / 2f, -srcH / 2f);
        if (quarterTurns != 0) m.postRotate(quarterTurns * 90f);
        m.postScale(scale, scale);
        m.postTranslate(dstW / 2f, dstH / 2f);
        dstCanvas.drawBitmap(src, m, paint);
    }

    private static int fillYuv420Input(MediaCodec codec, int inputIndex, int[] argb, int width, int height) {
        Image image = codec.getInputImage(inputIndex);
        if (image != null) {
            try {
                Image.Plane[] planes = image.getPlanes();
                ByteBuffer yBuf = planes[0].getBuffer();
                int yRowStride = planes[0].getRowStride();
                int yPixelStride = planes[0].getPixelStride();
                for (int row = 0; row < height; row++) {
                    int rowBase = row * yRowStride;
                    int srcBase = row * width;
                    for (int col = 0; col < width; col++) {
                        int c = argb[srcBase + col];
                        int r = (c >> 16) & 0xFF;
                        int g = (c >> 8) & 0xFF;
                        int b = c & 0xFF;
                        int luma = (r == g && g == b) ? r : ((77 * r + 150 * g + 29 * b) >> 8);
                        int yVal = 16 + ((luma * 219 + 127) / 255);
                        yBuf.put(rowBase + col * yPixelStride, (byte) yVal);
                    }
                }
                int chromaW = width / 2;
                int chromaH = height / 2;
                for (int p = 1; p <= 2 && p < planes.length; p++) {
                    ByteBuffer cBuf = planes[p].getBuffer();
                    int cRowStride = planes[p].getRowStride();
                    int cPixelStride = planes[p].getPixelStride();
                    for (int row = 0; row < chromaH; row++) {
                        int rowBase = row * cRowStride;
                        for (int col = 0; col < chromaW; col++) {
                            cBuf.put(rowBase + col * cPixelStride, (byte) 128);
                        }
                    }
                }
                return width * height * 3 / 2;
            } finally {
                image.close();
            }
        }

        ByteBuffer input = codec.getInputBuffer(inputIndex);
        if (input == null) return 0;
        input.clear();
        int ySize = width * height;
        for (int i = 0; i < ySize; i++) {
            int c = argb[i];
            int r = (c >> 16) & 0xFF;
            int g = (c >> 8) & 0xFF;
            int b = c & 0xFF;
            int luma = (r == g && g == b) ? r : ((77 * r + 150 * g + 29 * b) >> 8);
            input.put((byte) (16 + ((luma * 219 + 127) / 255)));
        }
        int uvSize = ySize / 2;
        for (int i = 0; i < uvSize; i++) input.put((byte) 128);
        return ySize + uvSize;
    }

    private static void drainOutput(
            MediaCodec codec,
            Mp4Muxer muxer,
            MediaCodec.BufferInfo info,
            boolean waitForEos) throws IOException {
        int emptyTries = 0;
        while (true) {
            int status = codec.dequeueOutputBuffer(info, waitForEos ? TIMEOUT_US : 0L);
            if (status == MediaCodec.INFO_TRY_AGAIN_LATER) {
                if (!waitForEos) break;
                if (++emptyTries > 500) {
                    throw new IOException("Timed out waiting for video encoder to finish");
                }
            } else if (status == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                MediaFormat outFmt = codec.getOutputFormat();
                byte[] sps = copyByteBuffer(outFmt.getByteBuffer("csd-0"));
                byte[] pps = copyByteBuffer(outFmt.getByteBuffer("csd-1"));
                muxer.setConfig(sps, pps);
            } else if (status >= 0) {
                emptyTries = 0;
                ByteBuffer encoded = codec.getOutputBuffer(status);
                if (encoded != null && info.size > 0) {
                    byte[] bytes = new byte[info.size];
                    encoded.position(info.offset);
                    encoded.get(bytes);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                        ArrayList<byte[]> nals = Mp4Muxer.splitAnnexB(bytes, 0, bytes.length);
                        byte[] sps = null, pps = null;
                        for (byte[] nal : nals) {
                            if (nal.length == 0) continue;
                            int type = nal[0] & 0x1F;
                            if (type == 7) sps = nal;
                            else if (type == 8) pps = nal;
                        }
                        muxer.setConfig(sps, pps);
                    } else {
                        boolean key = (info.flags & MediaCodec.BUFFER_FLAG_KEY_FRAME) != 0;
                        muxer.writeAnnexBSample(bytes, 0, bytes.length, key);
                    }
                }
                codec.releaseOutputBuffer(status, false);
                if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                    break;
                }
            }
        }
    }

    private static byte[] copyByteBuffer(ByteBuffer buf) {
        if (buf == null) return null;
        ByteBuffer dup = buf.duplicate();
        byte[] out = new byte[dup.remaining()];
        dup.get(out);
        return out;
    }
}
