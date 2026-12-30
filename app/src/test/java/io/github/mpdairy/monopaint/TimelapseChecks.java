package io.github.mpdairy.monopaint;

/** Pure-Java unit checks for {@link TimelapsePlan}. */
public final class TimelapseChecks {
    public static void main(String[] args) throws Exception {
        checkFrameSampling();
        checkDimensions();
        checkHoldAndSummary();
        checkEnums();
        checkMp4Muxer();
        System.out.println("PASS: TimelapseChecks");
    }

    private static void checkFrameSampling() {
        check(TimelapsePlan.selectFrameIndices(0, TimelapsePlan.DurationPreset.FULL, 24).length == 0,
                "0 captured frames must yield 0 selected frames");
        int[] one = TimelapsePlan.selectFrameIndices(1, TimelapsePlan.DurationPreset.SEC_15, 24);
        check(one.length == 1 && one[0] == 0, "1 frame must stay 1 frame");

        int[] full = TimelapsePlan.selectFrameIndices(100, TimelapsePlan.DurationPreset.FULL, 24);
        check(full.length == 100 && full[0] == 0 && full[99] == 99, "FULL preset keeps every frame");

        int[] shortFit = TimelapsePlan.selectFrameIndices(120, TimelapsePlan.DurationPreset.SEC_15, 24);
        check(shortFit.length == 120, "When shorter than target, keep all frames without upsampling");

        int[] sampled = TimelapsePlan.selectFrameIndices(1000, TimelapsePlan.DurationPreset.SEC_15, 24);
        check(sampled.length == 15 * 24, "15s @ 24fps should select 360 frames");
        check(sampled[0] == 0 && sampled[sampled.length - 1] == 999, "Must preserve first and last frame");
        for (int i = 1; i < sampled.length; i++) {
            check(sampled[i] >= sampled[i - 1], "Sampled frame indices must be non-decreasing");
        }
    }

    private static void checkDimensions() {
        int[] manta720 = TimelapsePlan.outputDimensions(1920, 2560, TimelapsePlan.ResolutionPreset.P720);
        check(manta720[0] == 960 && manta720[1] == 1280, "Manta 720p should be 960x1280, got " + manta720[0] + "x" + manta720[1]);

        int[] manta1080 = TimelapsePlan.outputDimensions(1920, 2560, TimelapsePlan.ResolutionPreset.P1080);
        check(manta1080[0] == 1440 && manta1080[1] == 1920, "Manta 1080p should be 1440x1920, got " + manta1080[0] + "x" + manta1080[1]);

        int[] nomadNative = TimelapsePlan.outputDimensions(1404, 1872, TimelapsePlan.ResolutionPreset.NATIVE);
        check(nomadNative[0] % 16 == 0 && nomadNative[1] % 16 == 0, "Output sides must be multiples of 16");
        check(nomadNative[0] == 1408 && nomadNative[1] == 1872, "Nomad native rounded to 16 should be 1408x1872");

        int[] tiny = TimelapsePlan.outputDimensions(3, 5, TimelapsePlan.ResolutionPreset.P720);
        check(tiny[0] >= 16 && tiny[1] >= 16, "Minimum side must be at least 16");
    }

    private static void checkHoldAndSummary() {
        check(TimelapsePlan.holdFrameCount(0, 24) == 0, "0s hold = 0 frames");
        check(TimelapsePlan.holdFrameCount(3, 30) == 90, "3s @ 30fps = 90 frames");
        String summary = TimelapsePlan.formatSummary(240, TimelapsePlan.DurationPreset.FULL, 24, 2);
        check(summary.contains("12.0 s") && summary.contains("288 frames"), "Unexpected summary: " + summary);
        String longSummary = TimelapsePlan.formatSummary(2400, TimelapsePlan.DurationPreset.FULL, 24, 0);
        check(longSummary.contains("1:40"), "Expected mm:ss summary, got: " + longSummary);
    }

    private static void checkEnums() {
        check(TimelapsePlan.Mode.values().length == 4, "Must have all 4 timelapse modes");
        check(TimelapsePlan.Mode.fromName("invalid") == TimelapsePlan.Mode.CANVAS_ONLY, "Unknown mode falls back to CANVAS_ONLY");
        check(TimelapsePlan.DurationPreset.fromName("SEC_30") == TimelapsePlan.DurationPreset.SEC_30, "DurationPreset lookup");
        check(TimelapsePlan.ResolutionPreset.fromName("P720") == TimelapsePlan.ResolutionPreset.P720, "ResolutionPreset lookup");
    }

    private static void checkMp4Muxer() throws Exception {
        java.io.File temp = java.io.File.createTempFile("mp4muxer_check_", ".mp4");
        try {
            byte[] sps = new byte[]{0x00, 0x00, 0x00, 0x01, 0x67, 0x42, 0x00, 0x1F, (byte) 0x95};
            byte[] pps = new byte[]{0x00, 0x00, 0x00, 0x01, 0x68, (byte) 0xCE, 0x3C, (byte) 0x80};
            byte[] idr = new byte[]{0x00, 0x00, 0x00, 0x01, 0x65, (byte) 0x88, 0x01, 0x02, 0x03};
            byte[] pFrame = new byte[]{0x00, 0x00, 0x01, 0x41, (byte) 0x9A, 0x04, 0x05};
            try (Mp4Muxer muxer = new Mp4Muxer(temp, 1440, 1088, 24, 90)) {
                muxer.setConfig(sps, pps);
                muxer.writeAnnexBSample(idr, 0, idr.length, true);
                muxer.writeAnnexBSample(pFrame, 0, pFrame.length, false);
                muxer.finish();
            }
            byte[] bytes = java.nio.file.Files.readAllBytes(temp.toPath());
            String ascii = new String(bytes, java.nio.charset.StandardCharsets.ISO_8859_1);
            check(ascii.contains("ftypisom"), "MP4 must contain ftyp box");
            check(ascii.contains("mdat"), "MP4 must contain mdat box");
            check(ascii.contains("moov"), "MP4 must contain moov box");
            check(ascii.contains("avc1") && ascii.contains("avcC"), "MP4 must contain avc1/avcC config");
            check(ascii.contains("stts") && ascii.contains("stss") && ascii.contains("stsz") && ascii.contains("stco"),
                    "MP4 must contain sample table boxes");
        } finally {
            temp.delete();
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
