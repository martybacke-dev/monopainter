package io.github.mpdairy.monopaint;

import android.graphics.Bitmap;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import java.util.ArrayList;
import java.util.List;

/**
 * Renders {@link TextSettings} into tightly-cropped MonoPaint logical {@code (tones, alpha)}
 * rasters at any requested scale, supporting typography styles, multi-line justification,
 * vertical stacking, outlines, backing frames, 3D effects (drop shadow, 3D extrusions, bevel,
 * long shadow, echo), slant/perspective warps, analytical shape warps (arc, circle, wave,
 * arch, bulge, pinch, flag), and custom freehand / closed-lasso path wrapping.
 */
final class TextRenderer {
    private static final int MAX_DIM = 2200;

    static final class Result {
        final int width, height;
        final byte[] tones, alpha;
        /** For custom path/lasso rendering, the page coordinates of this bitmap's center. */
        final boolean hasPageCenter;
        final float pageCenterX, pageCenterY;

        Result(int width, int height, byte[] tones, byte[] alpha,
               boolean hasPageCenter, float pageCenterX, float pageCenterY) {
            this.width = width;
            this.height = height;
            this.tones = tones;
            this.alpha = alpha;
            this.hasPageCenter = hasPageCenter;
            this.pageCenterX = pageCenterX;
            this.pageCenterY = pageCenterY;
        }
    }

    private TextRenderer() { }

    /**
     * Renders the text at {@code settings.fontSize * renderScale}.
     * Always returns a valid non-empty {@link Result}, or null if text is blank.
     */
    static Result render(TextSettings rawSettings, FontCatalog fonts, float renderScale) {
        TextSettings s = rawSettings.copy();
        s.clamp();
        String text = s.effectiveText();
        if (text.trim().isEmpty()) return null;

        float scale = Math.max(0.2f, Math.min(4.0f, renderScale));
        float fontSize = Math.max(12f, Math.min(900f, s.fontSize * scale));
        Typeface tf = fonts.typeface(s.fontId);

        Paint basePaint = createPaint(tf, fontSize, s);
        String[] lines = splitLines(text);

        // 1. Render base text (straight, curved, or custom path) onto a clean transparent bitmap.
        Bitmap textBitmap;
        boolean hasPageCenter = false;
        float pageCenterX = 0f, pageCenterY = 0f;

        if (s.hasCustomPath()) {
            PathRender pr = renderAlongCustomPath(lines, basePaint, s, scale);
            if (pr == null) return null;
            textBitmap = pr.bitmap;
            hasPageCenter = true;
            pageCenterX = pr.centerX;
            pageCenterY = pr.centerY;
        } else if (s.warp == TextSettings.Warp.ARC_UP || s.warp == TextSettings.Warp.ARC_DOWN
                || s.warp == TextSettings.Warp.CIRCLE_OUTSIDE || s.warp == TextSettings.Warp.CIRCLE_INSIDE
                || s.warp == TextSettings.Warp.WAVE) {
            textBitmap = renderCurvedText(lines, basePaint, s, scale);
        } else {
            textBitmap = renderBlockText(lines, basePaint, s, scale);
            if (s.warp == TextSettings.Warp.ARCH || s.warp == TextSettings.Warp.BULGE
                    || s.warp == TextSettings.Warp.PINCH || s.warp == TextSettings.Warp.FLAG) {
                Bitmap warped = applyEnvelopeWarp(textBitmap, s.warp, s.warpStrength);
                textBitmap.recycle();
                textBitmap = warped;
            }
        }
        if (textBitmap == null) return null;

        // 2. Apply Slant (shear) and Perspective trapezoid warp if requested.
        if (s.slantAngle != 0 || (s.perspective != TextSettings.Perspective.NONE && s.perspectiveStrength > 0)) {
            Bitmap transformed = applySlantAndPerspective(textBitmap, s.slantAngle, s.perspective, s.perspectiveStrength);
            textBitmap.recycle();
            textBitmap = transformed;
        }

        // 3. Apply optional Backing Frame (Box / Rounded Pill / Callout) behind non-custom-path text.
        if (s.backing != TextSettings.Backing.NONE && !s.hasCustomPath()) {
            Bitmap backed = applyBacking(textBitmap, s, scale);
            textBitmap.recycle();
            textBitmap = backed;
        }

        // 4. Convert ARGB bitmap into tightly-cropped MonoPaint (tones, alpha).
        Result result = extractLogical(textBitmap, s, hasPageCenter, pageCenterX, pageCenterY);
        textBitmap.recycle();
        return result;
    }

    private static Paint createPaint(Typeface tf, float fontSize, TextSettings s) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        int style = (s.bold ? Typeface.BOLD : 0) | (s.italic ? Typeface.ITALIC : 0);
        p.setTypeface(style == 0 ? tf : Typeface.create(tf, style));
        p.setTextSize(fontSize);
        if (s.bold) p.setFakeBoldText(true);
        if (s.italic) p.setTextSkewX(-0.22f);
        p.setUnderlineText(s.underline);
        p.setStrikeThruText(s.strikethrough);
        p.setLetterSpacing(s.letterSpacing);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setStrokeCap(Paint.Cap.ROUND);
        return p;
    }

    private static String[] splitLines(String text) {
        String[] raw = text.split("\n", -1);
        List<String> out = new ArrayList<>();
        for (String line : raw) out.add(line);
        return out.toArray(new String[0]);
    }

    private static int grayColor(int shade, int alpha) {
        int g = Math.max(0, Math.min(255, shade));
        int a = Math.max(0, Math.min(255, alpha));
        return Color.argb(a, g, g, g);
    }

    /** Renders standard horizontal or vertical multi-line text with full 3D effects + outline + fill. */
    private static Bitmap renderBlockText(String[] lines, Paint paint, TextSettings s, float scale) {
        Paint.FontMetrics fm = paint.getFontMetrics();
        float lineHeight = (fm.descent - fm.ascent) * s.lineSpacing;
        float glyphH = fm.descent - fm.ascent;
        float strokeW = s.outlineWidth * scale;
        float depth = effectExtent(s, scale);
        float pad = Math.ceil(Math.max(24f, strokeW * 2f + depth + s.effectSoftness * scale * 2f + 16f)) > 0
                ? (float) Math.ceil(Math.max(24f, strokeW * 2f + depth + s.effectSoftness * scale * 2f + 16f)) : 24f;

        float contentW, contentH;
        float[] lineWidths = new float[lines.length];

        if (s.direction == TextSettings.Direction.VERTICAL) {
            int maxChars = 0;
            for (String line : lines) maxChars = Math.max(maxChars, line.length());
            float colW = paint.measureText("M") * (1.15f + Math.max(0f, s.letterSpacing));
            float charStep = glyphH * Math.max(0.75f, s.lineSpacing * 0.85f);
            contentW = Math.max(colW, lines.length * colW);
            contentH = Math.max(charStep, maxChars * charStep);
        } else {
            contentW = 1f;
            for (int i = 0; i < lines.length; i++) {
                lineWidths[i] = paint.measureText(lines[i]);
                if (lineWidths[i] > contentW) contentW = lineWidths[i];
            }
            contentH = glyphH + Math.max(0, lines.length - 1) * lineHeight;
        }

        int bw = Math.min(MAX_DIM, Math.max(16, (int) Math.ceil(contentW + pad * 2f)));
        int bh = Math.min(MAX_DIM, Math.max(16, (int) Math.ceil(contentH + pad * 2f)));
        float fit = Math.min(1f, Math.min((bw - pad * 2f) / Math.max(1f, contentW),
                (bh - pad * 2f) / Math.max(1f, contentH)));

        Bitmap bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bmp);
        if (fit < 0.999f) {
            canvas.translate(bw / 2f, bh / 2f);
            canvas.scale(fit, fit);
            canvas.translate(-(contentW / 2f + pad), -(contentH / 2f + pad));
        }

        final float blockW = contentW;
        DrawBlock drawer = (c, p, dx, dy) -> {
            c.save();
            c.translate(pad + dx, pad + dy);
            if (s.direction == TextSettings.Direction.VERTICAL) {
                float colW = p.measureText("M") * (1.15f + Math.max(0f, s.letterSpacing));
                float charStep = glyphH * Math.max(0.75f, s.lineSpacing * 0.85f);
                p.setTextAlign(Paint.Align.CENTER);
                for (int col = 0; col < lines.length; col++) {
                    String line = lines[col];
                    float cx = col * colW + colW * 0.5f;
                    for (int idx = 0; idx < line.length(); idx++) {
                        float cy = idx * charStep - fm.ascent;
                        c.drawText(line, idx, idx + 1, cx, cy, p);
                    }
                }
                p.setTextAlign(Paint.Align.LEFT);
            } else {
                for (int i = 0; i < lines.length; i++) {
                    String line = lines[i];
                    float baselineY = -fm.ascent + i * lineHeight;
                    if (s.align == TextSettings.Align.JUSTIFY && lines.length > 1 && i < lines.length - 1
                            && line.trim().contains(" ")) {
                        drawJustifiedLine(c, p, line, 0f, baselineY, blockW);
                    } else {
                        float x = 0f;
                        if (s.align == TextSettings.Align.CENTER) x = (blockW - lineWidths[i]) * 0.5f;
                        else if (s.align == TextSettings.Align.RIGHT) x = blockW - lineWidths[i];
                        c.drawText(line, x, baselineY, p);
                    }
                }
            }
            c.restore();
        };

        drawStyledWithEffects(canvas, paint, s, scale, drawer);
        return bmp;
    }

    private static void drawJustifiedLine(Canvas c, Paint p, String line, float left, float y, float targetW) {
        String[] words = line.trim().split("\\s+");
        if (words.length <= 1) {
            c.drawText(line, left, y, p);
            return;
        }
        float wordsW = 0f;
        for (String w : words) wordsW += p.measureText(w);
        float gap = (targetW - wordsW) / (words.length - 1);
        float x = left;
        for (String w : words) {
            c.drawText(w, x, y, p);
            x += p.measureText(w) + gap;
        }
    }

    /** Renders analytical curves: ARC_UP, ARC_DOWN, CIRCLE_OUTSIDE, CIRCLE_INSIDE, WAVE. */
    private static Bitmap renderCurvedText(String[] lines, Paint paint, TextSettings s, float scale) {
        // Combine multi-line text with spaces for single-curve warps, or stack concentric rings.
        String joined = joinLines(lines);
        if (joined.isEmpty()) return null;

        Paint.FontMetrics fm = paint.getFontMetrics();
        float glyphH = fm.descent - fm.ascent;
        float[] widths = new float[joined.length()];
        float totalW = 0f;
        for (int i = 0; i < joined.length(); i++) {
            widths[i] = paint.measureText(joined, i, i + 1);
            totalW += widths[i];
        }
        if (totalW < 2f) return null;

        float strokeW = s.outlineWidth * scale;
        float depth = effectExtent(s, scale);
        float pad = Math.max(36f, glyphH * 1.4f + strokeW * 2f + depth + s.effectSoftness * scale * 2f);
        float strength = Math.max(0.08f, s.warpStrength / 100f);

        // Precompute per-character (x, y, angleDeg) positions in local space.
        float[] cx = new float[joined.length()];
        float[] cy = new float[joined.length()];
        float[] ang = new float[joined.length()];
        float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE;

        if (s.warp == TextSettings.Warp.WAVE) {
            float amp = glyphH * (0.15f + 1.1f * strength);
            float freq = s.warpFrequency * (float) (2.0 * Math.PI) / Math.max(1f, totalW);
            float cursor = 0f;
            for (int i = 0; i < joined.length(); i++) {
                float mid = cursor + widths[i] * 0.5f;
                float x = mid;
                float y = (float) Math.sin(mid * freq) * amp;
                float dyDx = (float) Math.cos(mid * freq) * amp * freq;
                cx[i] = x;
                cy[i] = y;
                ang[i] = (float) Math.toDegrees(Math.atan(dyDx));
                minX = Math.min(minX, x); maxX = Math.max(maxX, x);
                minY = Math.min(minY, y); maxY = Math.max(maxY, y);
                cursor += widths[i];
            }
        } else {
            boolean circle = (s.warp == TextSettings.Warp.CIRCLE_OUTSIDE || s.warp == TextSettings.Warp.CIRCLE_INSIDE);
            boolean invert = (s.warp == TextSettings.Warp.ARC_DOWN || s.warp == TextSettings.Warp.CIRCLE_INSIDE);
            float sweepRad = circle
                    ? (float) (Math.PI * (0.85 + 1.1 * strength))
                    : (float) (Math.PI * (0.18 + 1.05 * strength));
            float radius = Math.max(glyphH * 1.1f, totalW / Math.max(0.2f, sweepRad));
            float startAngle = invert ? (float) (Math.PI * 0.5 + sweepRad * 0.5)
                    : (float) (-Math.PI * 0.5 - sweepRad * 0.5);
            float dir = invert ? -1f : 1f;
            float cursor = 0f;
            for (int i = 0; i < joined.length(); i++) {
                float mid = cursor + widths[i] * 0.5f;
                float theta = startAngle + dir * (mid / radius);
                float x = (float) Math.cos(theta) * radius;
                float y = (float) Math.sin(theta) * radius;
                cx[i] = x;
                cy[i] = y;
                ang[i] = (float) Math.toDegrees(theta + (invert ? -Math.PI * 0.5 : Math.PI * 0.5));
                minX = Math.min(minX, x); maxX = Math.max(maxX, x);
                minY = Math.min(minY, y); maxY = Math.max(maxY, y);
                cursor += widths[i];
            }
        }

        float spanW = Math.max(16f, maxX - minX);
        float spanH = Math.max(16f, maxY - minY);
        int bw = Math.min(MAX_DIM, Math.max(32, (int) Math.ceil(spanW + pad * 2f)));
        int bh = Math.min(MAX_DIM, Math.max(32, (int) Math.ceil(spanH + pad * 2f)));
        float fit = Math.min(1f, Math.min((bw - pad * 2f) / spanW, (bh - pad * 2f) / spanH));

        Bitmap bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bmp);
        float originX = bw * 0.5f - (minX + maxX) * 0.5f * fit;
        float originY = bh * 0.5f - (minY + maxY) * 0.5f * fit;

        DrawBlock drawer = (c, p, dx, dy) -> {
            p.setTextAlign(Paint.Align.CENTER);
            // Align the bottom of the text flush on top of the drawn curve / shrunk lasso contour.
            float baselineShift = -fm.descent;
            for (int i = 0; i < joined.length(); i++) {
                c.save();
                c.translate(originX + cx[i] * fit + dx, originY + cy[i] * fit + dy);
                c.scale(fit, fit);
                c.rotate(ang[i]);
                c.drawText(joined, i, i + 1, 0f, baselineShift, p);
                c.restore();
            }
            p.setTextAlign(Paint.Align.LEFT);
        };

        drawStyledWithEffects(canvas, paint, s, scale, drawer);
        return bmp;
    }

    private static final class PathRender {
        final Bitmap bitmap;
        final float centerX, centerY;
        PathRender(Bitmap bitmap, float centerX, float centerY) {
            this.bitmap = bitmap; this.centerX = centerX; this.centerY = centerY;
        }
    }

    /** Renders text along a user-drawn freehand curve or closed lasso contour. */
    private static PathRender renderAlongCustomPath(String[] lines, Paint paint, TextSettings s, float scale) {
        TextPath path = TextPath.fromRaw(s.pathPoints, s.pathClosed, s.pathReverse);
        if (path == null) return null;

        float safeScale = Math.max(0.2f, scale);
        Paint.FontMetrics fm = paint.getFontMetrics();
        float glyphH = fm.descent - fm.ascent;
        float lineStep = glyphH * s.lineSpacing;
        float lineStepPage = lineStep / safeScale;
        float strokeW = s.outlineWidth * scale;
        float depth = effectExtent(s, scale);

        // Measure each line's actual glyph bottom below the baseline (accounting for font,
        // descenders, bold, italic, underline) and any outline/shadow/3D effect clearance so
        // no element covers or drops below the drawn curve or lasso, while descender-free text
        // sits tightly against it.
        float[][] charWidths = new float[lines.length][];
        float clearancePage = 0f;
        for (int lineIdx = 0; lineIdx < lines.length; lineIdx++) {
            String line = lines[lineIdx];
            float[] widths = new float[line.length()];
            for (int i = 0; i < line.length(); i++) {
                widths[i] = paint.measureText(line, i, i + 1) / safeScale;
            }
            charWidths[lineIdx] = widths;
            if (line.trim().isEmpty()) continue;
            float glyphBottomPage = measureGlyphBottomPx(line, paint) / safeScale;
            float baseLineOffset = (lines.length - 1 - lineIdx) * lineStepPage;
            TextPath probePath = path.offset(s.pathOffsetPx + baseLineOffset);
            float lineClearance = probePath.computeBottomClearance(s, widths, glyphBottomPage, s.fontSize);
            clearancePage = Math.max(clearancePage, lineClearance - baseLineOffset);
        }

        float pad = Math.max(40f, glyphH * 1.4f + (Math.abs(s.pathOffsetPx) + clearancePage) * scale
                + strokeW * 2f + depth + s.effectSoftness * scale * 2f + lines.length * lineStep);

        // Compute world bounds of path + padding.
        float minX = path.minX - pad;
        float minY = path.minY - pad;
        float maxX = path.maxX + pad;
        float maxY = path.maxY + pad;
        float spanW = Math.max(32f, maxX - minX);
        float spanH = Math.max(32f, maxY - minY);

        int bw = Math.min(MAX_DIM, (int) Math.ceil(spanW));
        int bh = Math.min(MAX_DIM, (int) Math.ceil(spanH));
        float fit = Math.min(1f, Math.min(bw / spanW, bh / spanH));

        Bitmap bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bmp);
        final float finalClearance = clearancePage;

        DrawBlock drawer = (c, p, dx, dy) -> {
            p.setTextAlign(Paint.Align.CENTER);
            for (int lineIdx = 0; lineIdx < lines.length; lineIdx++) {
                String line = lines[lineIdx];
                float[] widths = charWidths[lineIdx];
                float lineOffset = s.pathOffsetPx + finalClearance + (lines.length - 1 - lineIdx) * lineStepPage;
                // Apply sub-pixel clearance via baselineShift when lineOffset is below TextPath.offset's 0.5px threshold.
                float baselineShift = (Math.abs(lineOffset) < 0.5f && finalClearance > 0f)
                        ? -(lineOffset * safeScale) : 0f;
                TextPath linePath = path.offset(lineOffset);
                float cursor = s.pathStartFraction * linePath.totalLength;
                for (int i = 0; i < line.length(); i++) {
                    float chW = widths[i];
                    float dist = cursor + chW * 0.5f;
                    if (!linePath.closed && dist > linePath.totalLength) break;
                    float[] sample = linePath.sampleOnPath(dist);
                    float sx = (sample[0] - minX) * fit + dx;
                    float sy = (sample[1] - minY) * fit + dy;
                    c.save();
                    c.translate(sx, sy);
                    c.scale(fit, fit);
                    c.rotate((float) Math.toDegrees(sample[2]));
                    c.drawText(line, i, i + 1, 0f, baselineShift, p);
                    c.restore();
                    cursor += chW;
                }
            }
            p.setTextAlign(Paint.Align.LEFT);
        };

        drawStyledWithEffects(canvas, paint, s, scale, drawer);
        return new PathRender(bmp, (minX + maxX) * 0.5f, (minY + maxY) * 0.5f);
    }

    /**
     * Measures the exact vertical extent (in pixels below the baseline, >= 0) of the rendered
     * glyphs in {@code line} using {@code paint} (capturing font-specific descenders, swashes,
     * fake-bold, italic skew, and underline). Returns 0 when nothing extends below the baseline.
     */
    private static float measureGlyphBottomPx(String line, Paint paint) {
        if (line == null || line.trim().isEmpty()) return 0f;
        Paint.FontMetrics fm = paint.getFontMetrics();

        StringBuilder unique = new StringBuilder();
        float maxCharW = 0f;
        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);
            if (Character.isWhitespace(ch)) continue;
            if (unique.indexOf(String.valueOf(ch)) < 0) {
                unique.append(ch);
                float w = paint.measureText(line, i, i + 1);
                if (w > maxCharW) maxCharW = w;
            }
        }
        if (unique.length() == 0) return 0f;

        int pad = Math.max(8, (int) Math.ceil(paint.getTextSize() * 0.25f));
        int bw = Math.min(512, Math.max(16, (int) Math.ceil(maxCharW) + pad * 2));
        int baselineY = 4;
        float maxDescent = Math.max(Math.max(fm.bottom, fm.descent), paint.getTextSize() * 0.35f);
        int bh = Math.min(1024, Math.max(baselineY + 12, baselineY + (int) Math.ceil(maxDescent) + pad));

        Bitmap probe = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
        try {
            Canvas c = new Canvas(probe);
            Paint p = new Paint(paint);
            p.setStyle(Paint.Style.FILL);
            p.setColor(Color.BLACK);
            p.setTextAlign(Paint.Align.CENTER);
            float cx = bw * 0.5f;
            String u = unique.toString();
            for (int i = 0; i < u.length(); i++) {
                c.drawText(u, i, i + 1, cx, baselineY, p);
            }

            int[] row = new int[bw];
            for (int y = bh - 1; y >= baselineY; y--) {
                probe.getPixels(row, 0, bw, 0, y, bw, 1);
                for (int x = 0; x < bw; x++) {
                    if ((row[x] >>> 24) > 2) {
                        return (y + 1) - baselineY;
                    }
                }
            }
            return 0f;
        } finally {
            probe.recycle();
        }
    }

    private interface DrawBlock {
        void draw(Canvas canvas, Paint paint, float offsetX, float offsetY);
    }

    private static float effectExtent(TextSettings s, float scale) {
        if (s.effect3D == TextSettings.Effect3D.NONE) return 0f;
        float d = s.effectDepth * scale;
        if (s.effect3D == TextSettings.Effect3D.LONG_SHADOW) return d * 2.2f;
        return d;
    }

    /** Draws 3D effects behind the face, then outline, then fill. */
    private static void drawStyledWithEffects(Canvas canvas, Paint basePaint, TextSettings s, float scale, DrawBlock drawer) {
        double rad = Math.toRadians(s.effectAngle);
        float dirX = (float) Math.cos(rad);
        float dirY = (float) Math.sin(rad);
        float depth = s.effectDepth * scale;
        float strokeW = s.outlineWidth * scale;

        // 1. Back / 3D Effects
        if (s.effect3D == TextSettings.Effect3D.DROP_SHADOW && depth > 0f) {
            Paint shadow = new Paint(basePaint);
            shadow.setStyle(Paint.Style.FILL);
            shadow.setColor(grayColor(s.effectShade, 235));
            if (s.effectSoftness > 0) {
                shadow.setMaskFilter(new BlurMaskFilter(Math.max(1f, s.effectSoftness * scale), BlurMaskFilter.Blur.NORMAL));
            }
            drawer.draw(canvas, shadow, dirX * depth, dirY * depth);
        } else if ((s.effect3D == TextSettings.Effect3D.EXTRUDE_SOLID
                || s.effect3D == TextSettings.Effect3D.EXTRUDE_SHADED
                || s.effect3D == TextSettings.Effect3D.EXTRUDE_STEPPED
                || s.effect3D == TextSettings.Effect3D.LONG_SHADOW) && depth > 0f) {
            float totalDepth = s.effect3D == TextSettings.Effect3D.LONG_SHADOW ? depth * 2.2f : depth;
            int steps = Math.max(2, Math.min(72, Math.round(totalDepth)));
            Paint ext = new Paint(basePaint);
            ext.setStyle(strokeW > 0 ? Paint.Style.FILL_AND_STROKE : Paint.Style.FILL);
            ext.setStrokeWidth(strokeW);
            for (int i = steps; i >= 1; i--) {
                float t = (float) i / steps;
                int shade;
                int alpha = 255;
                if (s.effect3D == TextSettings.Effect3D.EXTRUDE_SHADED) {
                    shade = Math.round(s.fillShade + (s.effectShade - s.fillShade) * t);
                } else if (s.effect3D == TextSettings.Effect3D.EXTRUDE_STEPPED) {
                    shade = ((i / 3) % 2 == 0) ? s.effectShade : Math.min(255, s.effectShade + 70);
                } else if (s.effect3D == TextSettings.Effect3D.LONG_SHADOW) {
                    shade = s.effectShade;
                    alpha = Math.max(18, Math.round(220 * (1f - t * 0.85f)));
                } else {
                    shade = s.effectShade;
                }
                ext.setColor(grayColor(shade, alpha));
                drawer.draw(canvas, ext, dirX * totalDepth * t, dirY * totalDepth * t);
            }
        } else if (s.effect3D == TextSettings.Effect3D.BEVEL_EMBOSS) {
            float bDist = Math.max(1.5f, Math.min(12f, depth * 0.25f));
            Paint hi = new Paint(basePaint);
            hi.setStyle(Paint.Style.FILL);
            hi.setColor(grayColor(Math.min(255, s.fillShade + 130), 230));
            drawer.draw(canvas, hi, -dirX * bDist, -dirY * bDist);

            Paint lo = new Paint(basePaint);
            lo.setStyle(Paint.Style.FILL);
            lo.setColor(grayColor(Math.max(0, s.fillShade - 110), 230));
            drawer.draw(canvas, lo, dirX * bDist, dirY * bDist);
        } else if (s.effect3D == TextSettings.Effect3D.DOUBLE_ECHO && depth > 0f) {
            Paint echo = new Paint(basePaint);
            echo.setStyle(Paint.Style.STROKE);
            echo.setStrokeWidth(Math.max(2f, strokeW > 0 ? strokeW : basePaint.getTextSize() * 0.045f));
            echo.setColor(grayColor(s.effectShade, 230));
            drawer.draw(canvas, echo, dirX * depth, dirY * depth);
        }

        // 2. Outline / Stroke
        if (strokeW > 0f) {
            Paint outline = new Paint(basePaint);
            outline.setStyle(Paint.Style.STROKE);
            outline.setStrokeWidth(strokeW * 2f); // centered stroke: 2x width so outer half matches outlineWidth
            outline.setColor(grayColor(s.outlineShade, 255));
            drawer.draw(canvas, outline, 0f, 0f);
        }

        // 3. Main Face Fill (skipped if hollowFill is enabled and an outline is present)
        if (!s.hollowFill || strokeW <= 0f) {
            Paint fill = new Paint(basePaint);
            fill.setStyle(Paint.Style.FILL);
            fill.setColor(grayColor(s.fillShade, 255));
            drawer.draw(canvas, fill, 0f, 0f);
        }
    }

    /** Applies ARCH, BULGE, PINCH, or FLAG envelope warps via a smooth mesh grid. */
    private static Bitmap applyEnvelopeWarp(Bitmap src, TextSettings.Warp warp, int strengthPct) {
        int w = src.getWidth(), h = src.getHeight();
        float s = Math.max(0.05f, strengthPct / 100f);
        int extraY = (int) Math.ceil(h * 0.55f * s);
        int outH = Math.min(MAX_DIM, h + extraY * 2);
        Bitmap out = Bitmap.createBitmap(w, outH, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);

        final int cols = 24, rows = 8;
        float[] verts = new float[(cols + 1) * (rows + 1) * 2];
        int idx = 0;
        for (int r = 0; r <= rows; r++) {
            float v = (float) r / rows; // 0..1
            float vCentered = v - 0.5f; // -0.5..0.5
            for (int col = 0; col <= cols; col++) {
                float u = (float) col / cols; // 0..1
                float uCentered = (u - 0.5f) * 2f; // -1..1
                float x = u * w;
                float y = extraY + v * h;
                if (warp == TextSettings.Warp.ARCH) {
                    float arch = (1f - uCentered * uCentered) * h * 0.45f * s;
                    y -= arch;
                } else if (warp == TextSettings.Warp.BULGE) {
                    float bulge = (1f - uCentered * uCentered) * s * 0.65f;
                    y = extraY + (0.5f + vCentered * (1f + bulge)) * h;
                } else if (warp == TextSettings.Warp.PINCH) {
                    float pinch = (1f - uCentered * uCentered) * s * 0.55f;
                    y = extraY + (0.5f + vCentered * Math.max(0.25f, 1f - pinch)) * h;
                } else if (warp == TextSettings.Warp.FLAG) {
                    float wave = (float) Math.sin(u * Math.PI * 2.0) * h * 0.35f * s;
                    y += wave;
                }
                verts[idx++] = x;
                verts[idx++] = y;
            }
        }
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        c.drawBitmapMesh(src, cols, rows, verts, 0, null, 0, p);
        return out;
    }

    /** Applies horizontal slant/shear and 4-point trapezoid perspective warp. */
    private static Bitmap applySlantAndPerspective(Bitmap src, int slantDeg,
                                                   TextSettings.Perspective persp, int strengthPct) {
        int w = src.getWidth(), h = src.getHeight();
        Matrix m = new Matrix();
        if (slantDeg != 0) {
            float kx = (float) Math.tan(Math.toRadians(-slantDeg));
            m.postSkew(kx, 0f, w * 0.5f, h * 0.5f);
        }
        if (persp != TextSettings.Perspective.NONE && strengthPct > 0) {
            float inset = 0.38f * (strengthPct / 100f);
            float[] srcPts = {0, 0, w, 0, w, h, 0, h};
            float[] dstPts = {0, 0, w, 0, w, h, 0, h};
            switch (persp) {
                case RECEDE_TOP:
                    dstPts[0] = w * inset; dstPts[2] = w * (1f - inset);
                    break;
                case RECEDE_BOTTOM:
                    dstPts[6] = w * inset; dstPts[4] = w * (1f - inset);
                    break;
                case RECEDE_LEFT:
                    dstPts[1] = h * inset; dstPts[7] = h * (1f - inset);
                    break;
                case RECEDE_RIGHT:
                    dstPts[3] = h * inset; dstPts[5] = h * (1f - inset);
                    break;
                default: break;
            }
            Matrix pm = new Matrix();
            pm.setPolyToPoly(srcPts, 0, dstPts, 0, 4);
            m.postConcat(pm);
        }
        RectF bounds = new RectF(0, 0, w, h);
        m.mapRect(bounds);
        int outW = Math.min(MAX_DIM, Math.max(16, (int) Math.ceil(bounds.width()) + 4));
        int outH = Math.min(MAX_DIM, Math.max(16, (int) Math.ceil(bounds.height()) + 4));
        float fit = Math.min(1f, Math.min((outW - 4f) / Math.max(1f, bounds.width()),
                (outH - 4f) / Math.max(1f, bounds.height())));
        m.postTranslate(-bounds.left, -bounds.top);
        if (fit < 0.999f) m.postScale(fit, fit);
        m.postTranslate(2f, 2f);

        Bitmap out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        c.drawBitmap(src, m, p);
        return out;
    }

    /** Wraps rendered text in a Box, Rounded Pill, or Callout Speech Bubble. */
    private static Bitmap applyBacking(Bitmap src, TextSettings s, float scale) {
        int[] crop = findOpaqueBounds(src);
        if (crop == null) return src.copy(Bitmap.Config.ARGB_8888, false);
        int cw = crop[2] - crop[0], ch = crop[3] - crop[1];
        int pad = Math.round(s.backingPadding * scale);
        int border = Math.max(2, Math.round(3f * scale));
        int tailH = s.backing == TextSettings.Backing.CALLOUT ? Math.max(18, Math.round(28f * scale)) : 0;
        int outW = Math.min(MAX_DIM, cw + pad * 2 + border * 2);
        int outH = Math.min(MAX_DIM, ch + pad * 2 + border * 2 + tailH);

        Bitmap out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        RectF box = new RectF(border, border, outW - border, outH - border - tailH);
        float radius = s.backing == TextSettings.Backing.BOX ? 0f
                : s.backing == TextSettings.Backing.PILL ? Math.min(box.width(), box.height()) * 0.45f
                : Math.min(24f * scale, Math.min(box.width(), box.height()) * 0.25f);

        Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(grayColor(s.backingShade, 255));

        Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(border);
        stroke.setColor(grayColor(s.backingShade < 128 ? 255 : 0, 255));

        if (s.backing == TextSettings.Backing.CALLOUT) {
            Path bubble = new Path();
            bubble.addRoundRect(box, radius, radius, Path.Direction.CW);
            Path tail = new Path();
            float tx = box.left + box.width() * 0.28f;
            float ty = box.bottom;
            tail.moveTo(tx, ty - border);
            tail.lineTo(tx - tailH * 0.35f, ty + tailH);
            tail.lineTo(tx + tailH * 0.75f, ty - border);
            tail.close();
            bubble.op(tail, Path.Op.UNION);
            c.drawPath(bubble, fill);
            c.drawPath(bubble, stroke);
        } else {
            c.drawRoundRect(box, radius, radius, fill);
            c.drawRoundRect(box, radius, radius, stroke);
        }

        c.drawBitmap(src, new android.graphics.Rect(crop[0], crop[1], crop[2], crop[3]),
                new android.graphics.Rect(border + pad, border + pad, border + pad + cw, border + pad + ch), null);
        return out;
    }

    private static int[] findOpaqueBounds(Bitmap bmp) {
        int w = bmp.getWidth(), h = bmp.getHeight();
        int[] px = new int[w * h];
        bmp.getPixels(px, 0, w, 0, 0, w, h);
        int l = w, t = h, r = 0, b = 0;
        for (int y = 0; y < h; y++) {
            int row = y * w;
            for (int x = 0; x < w; x++) {
                if ((px[row + x] >>> 24) > 2) {
                    if (x < l) l = x;
                    if (x + 1 > r) r = x + 1;
                    if (y < t) t = y;
                    if (y + 1 > b) b = y + 1;
                }
            }
        }
        return l < r ? new int[]{l, t, r, b} : null;
    }

    private static Result extractLogical(Bitmap bmp, TextSettings s,
                                         boolean hasPageCenter, float pageCenterX, float pageCenterY) {
        int w = bmp.getWidth(), h = bmp.getHeight();
        int[] px = new int[w * h];
        bmp.getPixels(px, 0, w, 0, 0, w, h);
        int l = w, t = h, r = 0, b = 0;
        for (int y = 0; y < h; y++) {
            int row = y * w;
            for (int x = 0; x < w; x++) {
                if ((px[row + x] >>> 24) > 2) {
                    if (x < l) l = x;
                    if (x + 1 > r) r = x + 1;
                    if (y < t) t = y;
                    if (y + 1 > b) b = y + 1;
                }
            }
        }
        if (l >= r) return null;

        int cw = r - l, ch = b - t;
        byte[] tones = new byte[cw * ch];
        byte[] alpha = new byte[cw * ch];
        float opacityMul = (s.opacity / 100f) * (s.transparentGlaze ? 0.5f : 1f);

        for (int y = 0; y < ch; y++) {
            int srcRow = (t + y) * w + l;
            int dstRow = y * cw;
            for (int x = 0; x < cw; x++) {
                int argb = px[srcRow + x];
                int a = argb >>> 24;
                if (a <= 2) {
                    tones[dstRow + x] = (byte) 255;
                    alpha[dstRow + x] = 0;
                } else {
                    int scaledA = Math.max(1, Math.min(255, Math.round(a * opacityMul)));
                    int g = (argb >> 16) & 0xFF;
                    tones[dstRow + x] = (byte) (s.eraseMode ? 255 : g);
                    alpha[dstRow + x] = (byte) scaledA;
                }
            }
        }

        // Adjust page center if cropping shifted the center of a custom-path render.
        float adjX = pageCenterX, adjY = pageCenterY;
        if (hasPageCenter) {
            float cropCenterX = (l + r) * 0.5f;
            float cropCenterY = (t + b) * 0.5f;
            adjX += (cropCenterX - w * 0.5f);
            adjY += (cropCenterY - h * 0.5f);
        }
        return new Result(cw, ch, tones, alpha, hasPageCenter, adjX, adjY);
    }

    private static String joinLines(String[] lines) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < lines.length; i++) {
            String trimmed = lines[i].trim();
            if (trimmed.isEmpty()) continue;
            if (sb.length() > 0) sb.append(' ');
            sb.append(trimmed);
        }
        return sb.toString();
    }
}
