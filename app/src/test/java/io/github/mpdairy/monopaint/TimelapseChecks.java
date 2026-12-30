package io.github.mpdairy.monopaint;

/** Pure-Java unit checks for {@link TimelapsePlan}. */
public final class TimelapseChecks {
    public static void main(String[] args) {
        checkFrameSampling();
        checkDimensions();
        checkHoldAndSummary();
        checkEnums();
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

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
