package io.github.mpdairy.monopaint;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMetadataRetriever;
import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * On-device instrumentation check verifying that {@link TimelapseEncoder} produces a valid,
 * universally decodable H.264 MP4 from Nomad-sized portrait frames (1404x1872 -> 1440x1920 request).
 */
final class TimelapseEncodeChecks {
    private TimelapseEncodeChecks() { }

    @SuppressWarnings("deprecation")
    static void run(WidthInstrumentation host, StringBuilder report) throws Exception {
        Context ctx = host.getTargetContext();
        File dir = new File(ctx.getCacheDir(), "timelapse_check_" + System.currentTimeMillis());
        if (!dir.mkdirs()) throw new AssertionError("Could not create test cache dir");
        File mp4 = new File(dir, "test_timelapse.mp4");
        try {
            ArrayList<File> frames = new ArrayList<>();
            Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
            stroke.setColor(Color.BLACK);
            stroke.setStrokeWidth(24f);
            for (int i = 0; i < 12; i++) {
                Bitmap bmp = Bitmap.createBitmap(1404, 1872, Bitmap.Config.ARGB_8888);
                Canvas c = new Canvas(bmp);
                c.drawColor(Color.WHITE);
                c.drawLine(150, 200 + i * 110, 1250, 250 + i * 110, stroke);
                File f = new File(dir, "frame_" + i + ".tmp");
                try (FileOutputStream out = new FileOutputStream(f)) {
                    if (!bmp.compress(Bitmap.CompressFormat.WEBP, 90, out)) {
                        throw new AssertionError("Failed writing test scratch frame");
                    }
                } finally {
                    bmp.recycle();
                }
                frames.add(f);
            }

            int[] selected = TimelapsePlan.selectFrameIndices(frames.size(), TimelapsePlan.DurationPreset.FULL, 24);
            int[] dims = TimelapsePlan.outputDimensions(1404, 1872, TimelapsePlan.ResolutionPreset.P1080);
            TimelapseEncoder.encodeMp4(
                    mp4, frames, selected, 24, dims[0], dims[1], 24, 0, new AtomicBoolean(false), null);

            if (!mp4.isFile() || mp4.length() < 2048) {
                throw new AssertionError("MP4 missing or too small: " + mp4.length());
            }

            // Verify container & track with MediaExtractor
            MediaExtractor extractor = new MediaExtractor();
            int sampleCount = 0;
            String mime = null;
            int trackW = 0, trackH = 0;
            try {
                extractor.setDataSource(mp4.getAbsolutePath());
                if (extractor.getTrackCount() < 1) throw new AssertionError("MP4 has no tracks");
                MediaFormat fmt = extractor.getTrackFormat(0);
                mime = fmt.getString(MediaFormat.KEY_MIME);
                trackW = fmt.getInteger(MediaFormat.KEY_WIDTH);
                trackH = fmt.getInteger(MediaFormat.KEY_HEIGHT);
                extractor.selectTrack(0);
                while (extractor.advance()) sampleCount++;
                sampleCount++; // include first sample
            } finally {
                extractor.release();
            }
            if (!MediaFormat.MIMETYPE_VIDEO_AVC.equals(mime)) {
                throw new AssertionError("Unexpected track mime: " + mime);
            }
            if (sampleCount < 30) {
                throw new AssertionError("Expected >= 30 video samples, got " + sampleCount);
            }

            // Verify actual H.264 decoding with MediaMetadataRetriever
            MediaMetadataRetriever mmr = new MediaMetadataRetriever();
            String rotation;
            Bitmap decodedFrame = null;
            try {
                mmr.setDataSource(mp4.getAbsolutePath());
                rotation = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION);
                decodedFrame = mmr.getFrameAtTime(200_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                if (decodedFrame == null) {
                    throw new AssertionError("MediaMetadataRetriever failed to decode frame from MP4");
                }
                int dark = 0, light = 0;
                int stepX = Math.max(1, decodedFrame.getWidth() / 40);
                int stepY = Math.max(1, decodedFrame.getHeight() / 40);
                for (int y = 0; y < decodedFrame.getHeight(); y += stepY) {
                    for (int x = 0; x < decodedFrame.getWidth(); x += stepX) {
                        int r = Color.red(decodedFrame.getPixel(x, y));
                        if (r < 80) dark++;
                        else if (r > 200) light++;
                    }
                }
                if (dark == 0 || light == 0) {
                    throw new AssertionError("Decoded frame appears blank/corrupt (dark=" + dark + ", light=" + light + ")");
                }
            } finally {
                if (decodedFrame != null) decodedFrame.recycle();
                mmr.release();
            }

            report.append("PASS: TimelapseEncodeChecks (bytes=").append(mp4.length())
                    .append(", track=").append(trackW).append("x").append(trackH)
                    .append(", rot=").append(rotation)
                    .append(", samples=").append(sampleCount).append(")\n");
        } finally {
            TimelapseRecorder.deleteRecursively(dir);
        }
    }
}
