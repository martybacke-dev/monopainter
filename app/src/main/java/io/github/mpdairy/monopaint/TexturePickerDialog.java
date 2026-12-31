package io.github.mpdairy.monopaint;

import android.app.AlertDialog;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.HashMap;
import java.util.function.Consumer;

/**
 * Visual 3-column e-ink texture browser for {@link TextureLibrary}.
 * Renders each texture at 1:1 calibrated 8×8 dither so artists see exactly
 * how it reads on the tablet screen.
 */
final class TexturePickerDialog {
    private static final int THUMB_PX = 108;
    private static final HashMap<String, Bitmap> THUMB_CACHE = new HashMap<>();

    private TexturePickerDialog() { }

    static void show(PaintActivity app, TextureLibrary.Texture current, boolean allowNone,
                     boolean invert, Consumer<TextureLibrary.Texture> onSelect) {
        boolean large = app.prefs.largeSettingsText();
        LinearLayout grid = new LinearLayout(app);
        grid.setOrientation(LinearLayout.VERTICAL);
        grid.setPadding(app.dp(8), app.dp(6), app.dp(8), app.dp(8));

        TextureLibrary.Texture[] items;
        if (allowNone) {
            items = TextureLibrary.Texture.values();
        } else {
            items = TextureLibrary.selectable();
        }

        final AlertDialog[] holder = new AlertDialog[1];
        final int cols = 3;
        for (int i = 0; i < items.length; i += cols) {
            LinearLayout row = new LinearLayout(app);
            row.setOrientation(LinearLayout.HORIZONTAL);
            int end = Math.min(i + cols, items.length);
            for (int j = i; j < end; j++) {
                final TextureLibrary.Texture tex = items[j];
                boolean selected = tex == current;
                LinearLayout tile = new LinearLayout(app);
                tile.setOrientation(LinearLayout.VERTICAL);
                tile.setGravity(Gravity.CENTER_HORIZONTAL);
                tile.setPadding(app.dp(5), app.dp(5), app.dp(5), app.dp(5));
                tile.setBackground(Ui.outline(
                        selected ? 0xffeeeeee : Color.WHITE,
                        app.dp(selected ? 2 : 1),
                        selected ? Color.BLACK : 0xffbbbbbb,
                        app.dp(6)));
                tile.setClickable(true);
                tile.setFocusable(true);
                tile.setContentDescription("Texture: " + tex.label);
                tile.setOnClickListener(v -> {
                    onSelect.accept(tex);
                    if (holder[0] != null) holder[0].dismiss();
                });

                ImageView preview = new ImageView(app);
                preview.setImageBitmap(thumbnail(tex, invert));
                preview.setScaleType(ImageView.ScaleType.CENTER_CROP);
                preview.setBackground(Ui.outline(1, 0xffcccccc, app.dp(3)));
                tile.addView(preview, new LinearLayout.LayoutParams(-1, app.dp(74)));

                TextView label = new TextView(app);
                label.setText(tex == TextureLibrary.Texture.NONE ? "None (Off)" : tex.label);
                label.setTextColor(Color.BLACK);
                label.setTypeface(null, selected ? Typeface.BOLD : Typeface.NORMAL);
                label.setTextSize(large ? 13 : 11);
                label.setGravity(Gravity.CENTER);
                label.setMaxLines(2);
                label.setPadding(0, app.dp(4), 0, 0);
                tile.addView(label);

                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
                lp.setMargins(app.dp(3), app.dp(3), app.dp(3), app.dp(3));
                row.addView(tile, lp);
            }
            for (int pad = end - i; pad < cols; pad++) {
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
                lp.setMargins(app.dp(3), app.dp(3), app.dp(3), app.dp(3));
                row.addView(new View(app), lp);
            }
            grid.addView(row);
        }

        ScrollView scroll = new ScrollView(app);
        scroll.addView(grid);
        scroll.setLayoutParams(new LinearLayout.LayoutParams(-1, app.dp(440)));

        AlertDialog dialog = new AlertDialog.Builder(app)
                .setTitle("Choose texture")
                .setView(scroll)
                .setNegativeButton("Close", null)
                .create();
        holder[0] = dialog;
        app.pad.suspend();
        dialog.setOnDismissListener(d -> app.pad.post(app.pad::connectDisplay));
        dialog.show();
        app.orientDialog(dialog, large ? 540 : 480);
    }

    /** Cached 1:1 dithered e-ink thumbnail of {@code texture}. */
    static Bitmap thumbnail(TextureLibrary.Texture texture, boolean invert) {
        if (texture == null) texture = TextureLibrary.Texture.NONE;
        String key = texture.ordinal() + ":" + (invert && texture != TextureLibrary.Texture.NONE);
        synchronized (THUMB_CACHE) {
            Bitmap cached = THUMB_CACHE.get(key);
            if (cached != null && !cached.isRecycled()) return cached;
        }
        int[] pixels = new int[THUMB_PX * THUMB_PX];
        if (texture == TextureLibrary.Texture.NONE) {
            for (int y = 0; y < THUMB_PX; y++) {
                for (int x = 0; x < THUMB_PX; x++) {
                    boolean diag = Math.abs(x - y) <= 1 || Math.abs((THUMB_PX - 1 - x) - y) <= 1;
                    pixels[y * THUMB_PX + x] = diag ? 0xffcccccc : Color.WHITE;
                }
            }
        } else {
            // Sample ~160 px of the 256 px tile across the thumbnail so pattern structure reads clearly.
            float step = 160f / THUMB_PX;
            for (int y = 0; y < THUMB_PX; y++) {
                float sy = y * step;
                for (int x = 0; x < THUMB_PX; x++) {
                    float sx = x * step;
                    float v = TextureLibrary.sample(texture, sx, sy, 100, invert);
                    int tone = Math.max(0, Math.min(255, Math.round(255f * (1f - v))));
                    pixels[y * THUMB_PX + x] = DotPattern.pixel(tone, x, y);
                }
            }
        }
        Bitmap bitmap = Bitmap.createBitmap(THUMB_PX, THUMB_PX, Bitmap.Config.ARGB_8888);
        bitmap.setPixels(pixels, 0, THUMB_PX, 0, 0, THUMB_PX, THUMB_PX);
        synchronized (THUMB_CACHE) {
            THUMB_CACHE.put(key, bitmap);
        }
        return bitmap;
    }

    /** Renders a live 1:1 dithered e-ink preview of a texture with scale, strength, angle, and invert applied. */
    static Bitmap preview(TextureLibrary.Texture texture, int scalePct, int strengthPct,
                          int angleDeg, boolean invert, int widthPx, int heightPx) {
        int w = Math.max(1, widthPx);
        int h = Math.max(1, heightPx);
        int[] pixels = new int[w * h];
        if (texture == null || texture == TextureLibrary.Texture.NONE) {
            java.util.Arrays.fill(pixels, Color.WHITE);
        } else {
            double rad = Math.toRadians(angleDeg);
            float cosA = (float) Math.cos(rad);
            float sinA = (float) Math.sin(rad);
            for (int y = 0; y < h; y++) {
                float sy = y + 0.5f;
                int row = y * w;
                for (int x = 0; x < w; x++) {
                    float v = TextureLibrary.sample(texture, x + 0.5f, sy, scalePct, invert, cosA, sinA);
                    float contact = TextureLibrary.applyStrength(v, strengthPct);
                    int tone = Math.max(0, Math.min(255, Math.round(255f * (1f - contact))));
                    pixels[row + x] = DotPattern.pixel(tone, x, y);
                }
            }
        }
        Bitmap bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        bitmap.setPixels(pixels, 0, w, 0, 0, w, h);
        return bitmap;
    }
}
