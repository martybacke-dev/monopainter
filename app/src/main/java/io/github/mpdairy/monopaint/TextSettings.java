package io.github.mpdairy.monopaint;

import java.util.Arrays;

/**
 * Complete styling, layout, 3D effect, and path-warp configuration for a floating Text object.
 * Pure Java so all layout and path logic is testable on the host JVM.
 */
final class TextSettings {
    static final float MIN_FONT_SIZE = 18f;
    static final float MAX_FONT_SIZE = 600f;
    static final float DEFAULT_FONT_SIZE = 120f;
    static final String DEFAULT_FONT_ID = "bundled:Inter";

    enum Align {
        LEFT("Left"), CENTER("Center"), RIGHT("Right"), JUSTIFY("Justify");
        final String label;
        Align(String label) { this.label = label; }
    }

    enum Direction {
        HORIZONTAL("Horizontal"), VERTICAL("Vertical");
        final String label;
        Direction(String label) { this.label = label; }
    }

    enum Backing {
        NONE("None"), BOX("Box"), PILL("Rounded"), CALLOUT("Callout");
        final String label;
        Backing(String label) { this.label = label; }
    }

    enum Effect3D {
        NONE("None"),
        DROP_SHADOW("Drop shadow"),
        EXTRUDE_SOLID("3D block"),
        EXTRUDE_SHADED("3D shaded"),
        EXTRUDE_STEPPED("3D striped"),
        BEVEL_EMBOSS("Bevel"),
        LONG_SHADOW("Long shadow"),
        DOUBLE_ECHO("Echo");
        final String label;
        Effect3D(String label) { this.label = label; }
    }

    enum Perspective {
        NONE("None"),
        RECEDE_TOP("Tilt back"),
        RECEDE_BOTTOM("Tilt forward"),
        RECEDE_LEFT("Tilt left"),
        RECEDE_RIGHT("Tilt right");
        final String label;
        Perspective(String label) { this.label = label; }
    }

    enum Warp {
        STRAIGHT("Straight", false, false),
        ARC_UP("Arc up", true, false),
        ARC_DOWN("Arc down", true, false),
        CIRCLE_OUTSIDE("Circle out", true, false),
        CIRCLE_INSIDE("Circle in", true, false),
        WAVE("Wave", true, false),
        ARCH("Arch", true, false),
        BULGE("Bulge", true, false),
        PINCH("Pinch", true, false),
        FLAG("Flag", true, false),
        FREEHAND_PATH("Draw curve", false, true),
        LASSO_WRAP("Lasso wrap", false, true);

        final String label;
        /** Uses warpStrength slider. */
        final boolean hasStrength;
        /** Uses a canvas-drawn path or closed lasso loop. */
        final boolean customPath;
        Warp(String label, boolean hasStrength, boolean customPath) {
            this.label = label;
            this.hasStrength = hasStrength;
            this.customPath = customPath;
        }
    }

    String text = "Text";
    String fontId = DEFAULT_FONT_ID;
    float fontSize = DEFAULT_FONT_SIZE;
    boolean bold = false;
    boolean italic = false;
    boolean underline = false;
    boolean strikethrough = false;
    boolean allCaps = false;
    Align align = Align.LEFT;
    Direction direction = Direction.HORIZONTAL;
    /** Extra tracking in ems (-0.15 to 1.0). */
    float letterSpacing = 0f;
    /** Line height multiplier (0.7 to 2.5). */
    float lineSpacing = 1.2f;

    /** Logical grayscale shade 0 (black) .. 255 (white). */
    int fillShade = 0;
    /** Opacity 5..100%. */
    int opacity = 100;
    boolean transparentGlaze = false;
    boolean eraseMode = false;
    /** Default placement is the current active layer; optional New Layer. */
    boolean newLayer = false;

    int outlineWidth = 0;
    int outlineShade = 255;
    boolean hollowFill = false;

    Backing backing = Backing.NONE;
    int backingShade = 255;
    int backingPadding = 24;

    Effect3D effect3D = Effect3D.NONE;
    int effectDepth = 16;
    int effectAngle = 135;
    int effectSoftness = 4;
    int effectShade = 140;

    /** Horizontal shear/slant in degrees (-45..45). */
    int slantAngle = 0;
    Perspective perspective = Perspective.NONE;
    int perspectiveStrength = 40;

    Warp warp = Warp.STRAIGHT;
    int warpStrength = 50;
    int warpFrequency = 2;
    /** Starting position fraction along FREEHAND_PATH or LASSO_WRAP (0..1). */
    float pathStartFraction = 0f;
    /** Outward/inward offset in page pixels from the drawn curve or lasso loop (-80..80). */
    float pathOffsetPx = 14f;
    boolean pathReverse = false;
    /** Captured page-coordinate polyline {x0, y0, x1, y1, ...} for FREEHAND_PATH or LASSO_WRAP. */
    float[] pathPoints = null;
    boolean pathClosed = false;

    TextSettings copy() {
        TextSettings c = new TextSettings();
        c.text = text;
        c.fontId = fontId;
        c.fontSize = fontSize;
        c.bold = bold;
        c.italic = italic;
        c.underline = underline;
        c.strikethrough = strikethrough;
        c.allCaps = allCaps;
        c.align = align;
        c.direction = direction;
        c.letterSpacing = letterSpacing;
        c.lineSpacing = lineSpacing;
        c.fillShade = fillShade;
        c.opacity = opacity;
        c.transparentGlaze = transparentGlaze;
        c.eraseMode = eraseMode;
        c.newLayer = newLayer;
        c.outlineWidth = outlineWidth;
        c.outlineShade = outlineShade;
        c.hollowFill = hollowFill;
        c.backing = backing;
        c.backingShade = backingShade;
        c.backingPadding = backingPadding;
        c.effect3D = effect3D;
        c.effectDepth = effectDepth;
        c.effectAngle = effectAngle;
        c.effectSoftness = effectSoftness;
        c.effectShade = effectShade;
        c.slantAngle = slantAngle;
        c.perspective = perspective;
        c.perspectiveStrength = perspectiveStrength;
        c.warp = warp;
        c.warpStrength = warpStrength;
        c.warpFrequency = warpFrequency;
        c.pathStartFraction = pathStartFraction;
        c.pathOffsetPx = pathOffsetPx;
        c.pathReverse = pathReverse;
        c.pathPoints = pathPoints == null ? null : Arrays.copyOf(pathPoints, pathPoints.length);
        c.pathClosed = pathClosed;
        return c;
    }

    /** Returns the display text with All Caps applied if enabled. */
    String effectiveText() {
        String s = text == null ? "" : text;
        return allCaps ? s.toUpperCase(java.util.Locale.getDefault()) : s;
    }

    /** Whether the current text has more than one line (enabling Justification). */
    boolean isMultiLine() {
        String s = effectiveText();
        return s.indexOf('\n') >= 0;
    }

    /** Whether this configuration has a valid custom path attached. */
    boolean hasCustomPath() {
        return warp.customPath && pathPoints != null && pathPoints.length >= (pathClosed ? 6 : 4);
    }

    void clamp() {
        fontSize = Math.max(MIN_FONT_SIZE, Math.min(MAX_FONT_SIZE, fontSize));
        letterSpacing = Math.max(-0.15f, Math.min(1.0f, letterSpacing));
        lineSpacing = Math.max(0.7f, Math.min(2.5f, lineSpacing));
        fillShade = Math.max(0, Math.min(255, fillShade));
        opacity = Math.max(5, Math.min(100, opacity));
        outlineWidth = Math.max(0, Math.min(40, outlineWidth));
        outlineShade = Math.max(0, Math.min(255, outlineShade));
        backingShade = Math.max(0, Math.min(255, backingShade));
        backingPadding = Math.max(8, Math.min(80, backingPadding));
        effectDepth = Math.max(0, Math.min(100, effectDepth));
        effectAngle = ((effectAngle % 360) + 360) % 360;
        effectSoftness = Math.max(0, Math.min(30, effectSoftness));
        effectShade = Math.max(0, Math.min(255, effectShade));
        slantAngle = Math.max(-45, Math.min(45, slantAngle));
        perspectiveStrength = Math.max(0, Math.min(100, perspectiveStrength));
        warpStrength = Math.max(0, Math.min(100, warpStrength));
        warpFrequency = Math.max(1, Math.min(6, warpFrequency));
        pathStartFraction = pathClosed
                ? ((pathStartFraction % 1f) + 1f) % 1f
                : Math.max(0f, Math.min(1f, pathStartFraction));
        pathOffsetPx = Math.max(-80f, Math.min(80f, pathOffsetPx));
        if (align == null) align = Align.LEFT;
        if (direction == null) direction = Direction.HORIZONTAL;
        if (backing == null) backing = Backing.NONE;
        if (effect3D == null) effect3D = Effect3D.NONE;
        if (perspective == null) perspective = Perspective.NONE;
        if (warp == null) warp = Warp.STRAIGHT;
    }
}
