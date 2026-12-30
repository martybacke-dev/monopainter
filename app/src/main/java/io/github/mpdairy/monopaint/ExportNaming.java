package io.github.mpdairy.monopaint;

import java.util.Locale;
import java.util.function.Predicate;

/** Pure-Java helpers for export file naming, conflict numbering, and progress ETA formatting. */
final class ExportNaming {
    private ExportNaming() { }

    /** Strips a trailing .png, .pdf, .zip, or .mp4 extension (case-insensitive) and trims whitespace. */
    static String stripExtension(String raw) {
        if (raw == null) return "";
        String value = raw.trim();
        String lower = value.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".png") || lower.endsWith(".pdf") || lower.endsWith(".zip") || lower.endsWith(".mp4")) {
            return value.substring(0, value.length() - 4).trim();
        }
        return value;
    }

    /** Whether {@code base} is a safe, non-empty export file stem. */
    static boolean validBase(String base) {
        return base != null && !base.isEmpty() && base.length() <= 100 && !base.startsWith(".")
                && base.indexOf('/') < 0 && base.indexOf('\\') < 0 && base.indexOf('\0') < 0;
    }

    /** 1-based zero-padded page stem: {@code base001}, {@code base002}, … */
    static String pageBase(String base, int zeroBasedPage) {
        return String.format(Locale.ROOT, "%s%03d", base, zeroBasedPage + 1);
    }

    /** 1-based zero-padded PNG name inside a ZIP archive: {@code base001.png}, … */
    static String numberedPng(String base, int zeroBasedPage) {
        return pageBase(base, zeroBasedPage) + ".png";
    }

    /**
     * Returns {@code base + extension} if unused, otherwise {@code base (1) + extension},
     * {@code base (2) + extension}, and so on until an unused name is found.
     */
    static String uniqueFileName(String base, String extension, Predicate<String> exists) {
        String candidate = base + extension;
        if (!exists.test(candidate)) return candidate;
        for (int n = 1; n <= 9999; n++) {
            String numbered = base + " (" + n + ")" + extension;
            if (!exists.test(numbered)) return numbered;
        }
        return base + " (" + System.currentTimeMillis() + ")" + extension;
    }

    /** Human-readable estimated time remaining for multi-page exports, or empty when unknown. */
    static String formatEta(long elapsedMs, int completed, int total) {
        if (completed <= 0 || total <= completed || elapsedMs <= 0) return "";
        long remainingMs = Math.round(((double)elapsedMs / completed) * (total - completed));
        long seconds = (remainingMs + 500) / 1000;
        if (seconds <= 1) return "Almost done…";
        if (seconds < 5) return "Less than 5s remaining";
        if (seconds < 60) return "About " + seconds + "s remaining";
        long minutes = seconds / 60;
        long remSec = seconds % 60;
        if (remSec < 5) return "About " + minutes + "m remaining";
        return "About " + minutes + "m " + remSec + "s remaining";
    }
}
