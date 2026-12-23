package io.github.mpdairy.monopaint;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Properties;
import java.util.Set;

/**
 * Pure-Java loader for {@code app/src/main/assets/tooltips.properties}.
 * Kept free of Android imports so host unit checks can validate every key directly.
 */
final class TooltipCatalog {
    static final String ASSET_NAME = "tooltips.properties";
    static final String KEY_HOLD_DELAY_MS = "hold_delay_ms";
    static final String KEY_DISMISS_DELAY_MS = "dismiss_delay_ms";

    static final int DEFAULT_HOLD_DELAY_MS = 1000;
    static final int DEFAULT_DISMISS_DELAY_MS = 5000;
    static final int MIN_DISMISS_SECONDS = 1;
    static final int MAX_DISMISS_SECONDS = 15;

    private final int holdDelayMs;
    private final int dismissDelayMs;
    private final Properties entries;
    private final Set<String> keys;

    private TooltipCatalog(Properties properties) {
        this.entries = properties;
        this.holdDelayMs = positiveInt(properties.getProperty(KEY_HOLD_DELAY_MS), DEFAULT_HOLD_DELAY_MS);
        this.dismissDelayMs = positiveInt(properties.getProperty(KEY_DISMISS_DELAY_MS), DEFAULT_DISMISS_DELAY_MS);
        LinkedHashSet<String> names = new LinkedHashSet<>();
        for (String name : properties.stringPropertyNames()) {
            if (!KEY_HOLD_DELAY_MS.equals(name) && !KEY_DISMISS_DELAY_MS.equals(name)) {
                names.add(name);
            }
        }
        this.keys = Collections.unmodifiableSet(names);
    }

    static TooltipCatalog load(InputStream stream) throws IOException {
        Properties props = new Properties();
        try (InputStreamReader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            props.load(reader);
        }
        return new TooltipCatalog(props);
    }

    static TooltipCatalog empty() {
        return new TooltipCatalog(new Properties());
    }

    int holdDelayMs() {
        return holdDelayMs;
    }

    int dismissDelayMs() {
        return dismissDelayMs;
    }

    int defaultDismissSeconds() {
        int seconds = Math.round(dismissDelayMs / 1000f);
        return Math.max(MIN_DISMISS_SECONDS, Math.min(MAX_DISMISS_SECONDS, seconds));
    }

    String text(String key) {
        if (key == null || key.isEmpty()) return null;
        String value = entries.getProperty(key);
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    Set<String> keys() {
        return keys;
    }

    private static int positiveInt(String raw, int fallback) {
        if (raw == null) return fallback;
        try {
            int parsed = Integer.parseInt(raw.trim());
            return parsed > 0 ? parsed : fallback;
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }
}
