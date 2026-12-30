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
import android.media.MediaMuxer;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Encodes a sequence of internal scratch frame files into a standard H.264/AVC MP4 video using
 * Android's built-in {@link MediaCodec} and {@link MediaMuxer} (API 27+, zero third-party deps).
 * Because MonoPaint artwork is monochrome, YUV420 encoding writes calibrated luma directly and
 * fills U/V chroma planes with neutral 128.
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
        int bitRate = Math.max(1_500_000, Math.min(8_000_000, (int) ((long) outWidth * outHeight * fps / 8L)));

        MediaCodec codec = null;
        MediaMuxer muxer = null;
        boolean muxerStarted = false;
        int trackIndex = -1;
        Bitmap work = Bitmap.createBitmap(outWidth, outHeight, Bitmap.Config.ARGB_8888);
        Canvas workCanvas = new Canvas(work);
        Paint drawPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
        int[] pixels = new int[outWidth * outHeight];
        int quarterTurns = ((extraQuarterTurns % 4) + 4) % 4;

        try {
            codec = createAndStartEncoder(outWidth, outHeight, fps, bitRate);
            muxer = new MediaMuxer(outputMp4.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            MediaCodec.BufferInfo bufferInfo = new MediaCodec.BufferInfo();

            int encodedIndex = 0;
            int lastDecodedIdx = -1;

            for (int i = 0; i < totalFrames; i++) {
                if (cancelled != null && cancelled.get()) throw new CancelledException();

                int srcIdx = i < selectedIndices.length
                        ? selectedIndices[i]
                        : selectedIndices[selectedIndices.length - 1];

                // Avoid re-decoding the same frame for repeated hold frames or duplicate indices.
                if (srcIdx != lastDecodedIdx) {
                    File frameFile = scratchFrames.get(srcIdx);
                    Bitmap decoded = BitmapFactory.decodeFile(frameFile.getAbsolutePath());
                    if (decoded == null) {
                        throw new IOException("Could not read recorded frame " + (srcIdx + 1));
                    }
                    try {
                        renderFitted(decoded, workCanvas, outWidth, outHeight, quarterTurns, drawPaint);
                    } finally {
                        decoded.recycle();
                    }
                    work.getPixels(pixels, 0, outWidth, 0, 0, outWidth, outHeight);
                    lastDecodedIdx = srcIdx;
                }

                long ptsUs = encodedIndex * 1_000_000L / fps;
                boolean fed = false;
                while (!fed) {
                    if (cancelled != null && cancelled.get()) throw new CancelledException();
                    int inputIndex = codec.dequeueInputBuffer(TIMEOUT_US);
                    if (inputIndex >= 0) {
                        int size = fillYuv420Input(codec, inputIndex, pixels, outWidth, outHeight);
                        codec.queueInputBuffer(inputIndex, 0, size, ptsUs, 0);
                        fed = true;
                    }
                    int[] state = drainOutput(codec, muxer, bufferInfo, trackIndex, muxerStarted, false);
                    trackIndex = state[0];
                    muxerStarted = state[1] != 0;
                }

                encodedIndex++;
                if (progress != null) {
                    progress.onProgress(encodedIndex, totalFrames, null);
                }
            }

            if (cancelled != null && cancelled.get()) throw new CancelledException();
            if (progress != null) progress.onProgress(totalFrames, totalFrames, "Finalizing MP4…");

            // Signal end of stream.
            boolean eosSent = false;
            while (!eosSent) {
                if (cancelled != null && cancelled.get()) throw new CancelledException();
                int inputIndex = codec.dequeueInputBuffer(TIMEOUT_US);
                if (inputIndex >= 0) {
                    long ptsUs = encodedIndex * 1_000_000L / fps;
                    codec.queueInputBuffer(inputIndex, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                    eosSent = true;
                } else {
                    int[] state = drainOutput(codec, muxer, bufferInfo, trackIndex, muxerStarted, false);
                    trackIndex = state[0];
                    muxerStarted = state[1] != 0;
                }
            }

            int[] finalState = drainOutput(codec, muxer, bufferInfo, trackIndex, muxerStarted, true);
            muxerStarted = finalState[1] != 0;
            if (!muxerStarted) {
                throw new IOException("Video encoder produced no output");
            }
        } catch (IOException | RuntimeException error) {
            outputMp4.delete();
            if (error instanceof IOException) throw (IOException) error;
            throw new IOException("Video encoding failed: " + error.getMessage(), error);
        } finally {
            work.recycle();
            if (codec != null) {
                try { codec.stop(); } catch (RuntimeException ignored) { }
                try { codec.release(); } catch (RuntimeException ignored) { }
            }
            if (muxer != null) {
                if (muxerStarted) {
                    try { muxer.stop(); } catch (RuntimeException ignored) { }
                }
                try { muxer.release(); } catch (RuntimeException ignored) { }
            }
        }
    }

    private static MediaCodec createAndStartEncoder(int width, int height, int fps, int bitRate) throws IOException {
        MediaFormat format = MediaFormat.createVideoFormat(MIME_AVC, width, height);
        format.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible);
        format.setInteger(MediaFormat.KEY_BIT_RATE, bitRate);
        format.setInteger(MediaFormat.KEY_FRAME_RATE, fps);
        format.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2);

        // First try default system AVC encoder (hardware where available).
        try {
            MediaCodec codec = MediaCodec.createEncoderByType(MIME_AVC);
            try {
                codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
                codec.start();
                return codec;
            } catch (RuntimeException firstFailure) {
                try { codec.release(); } catch (RuntimeException ignored) { }
            }
        } catch (IOException | RuntimeException ignored) { }

        // Fall back to any available AVC encoder (preferring Android software codecs).
        MediaCodecList list = new MediaCodecList(MediaCodecList.REGULAR_CODECS);
        IOException lastError = null;
        for (MediaCodecInfo info : list.getCodecInfos()) {
            if (!info.isEncoder()) continue;
            if (!supportsAvc(info)) continue;
            MediaCodec codec = null;
            try {
                codec = MediaCodec.createByCodecName(info.getName());
                codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
                codec.start();
                return codec;
            } catch (IOException | RuntimeException error) {
                lastError = error instanceof IOException ? (IOException) error : new IOException(error);
                if (codec != null) {
                    try { codec.release(); } catch (RuntimeException ignored) { }
                }
            }
        }
        throw lastError != null ? lastError : new IOException("No H.264 video encoder available on this device");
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
                // Y plane (luminance)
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
                // U and V planes: neutral 128 for crisp grayscale.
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

        // Fallback if getInputImage() is unavailable: write tightly packed NV12/I420 neutral chroma.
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

    private static int[] drainOutput(
            MediaCodec codec,
            MediaMuxer muxer,
            MediaCodec.BufferInfo info,
            int trackIndex,
            boolean muxerStarted,
            boolean waitForEos) throws IOException {
        while (true) {
            int status = codec.dequeueOutputBuffer(info, waitForEos ? TIMEOUT_US : 0L);
            if (status == MediaCodec.INFO_TRY_AGAIN_LATER) {
                if (!waitForEos) break;
            } else if (status == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                if (muxerStarted) throw new IOException("Encoder output format changed mid-stream");
                trackIndex = muxer.addTrack(codec.getOutputFormat());
                muxer.start();
                muxerStarted = true;
            } else if (status >= 0) {
                ByteBuffer encoded = codec.getOutputBuffer(status);
                if (encoded != null && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && info.size > 0) {
                    if (!muxerStarted) throw new IOException("Muxer has not started");
                    encoded.position(info.offset);
                    encoded.limit(info.offset + info.size);
                    muxer.writeSampleData(trackIndex, encoded, info);
                }
                codec.releaseOutputBuffer(status, false);
                if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                    break;
                }
            }
        }
        return new int[]{trackIndex, muxerStarted ? 1 : 0};
    }
}
