package io.github.mpdairy.monopaint;

/** Immutable settings: a running stroke and a saved preset cannot change underneath the pen. */
final class ToolSettings {
    static final int DEFAULT_STRENGTH = 35;
    static final int DEFAULT_PRESSURE_RESPONSE = 50;
    static final int DEFAULT_HEAD_THICKNESS = 10;
    /** A brush paint load that never runs out. */
    static final int UNLIMITED_PAINT = 100;
    /** The paint an oil brush starts with before it is loaded in the palette. */
    static final int DEFAULT_PAINT_LOAD = 41;
    static final int DEFAULT_LOADING_SPEED = 50;
    /** A tap in the palette loads enough paint for about 50 px. */
    static final int DEFAULT_MINIMUM_LOAD = 5;
    /** How much of the paint beneath it a wet brush pen's opaque stroke covers at first. */
    static final int DEFAULT_COVERAGE = 50;
    static final int MAX_FLAT_WIDTH = 256;
    static final int MAX_FLAT_HEIGHT = 20;
    static int sizeLimit(Head head) { return head == Head.FLAT ? MAX_FLAT_WIDTH : 128; }

    /**
     * Every drawing tool. To add one:
     * <ol>
     * <li>Append a constant here. Ordinals are part of the saved preset format, so never
     *     reorder them, and add a new format version in {@link ToolLibrary}.</li>
     * <li>Give it an icon in {@code ToolIcons}, settings rows in {@code ToolControls}
     *     and a pen stroke in {@code ToolStrokes}.</li>
     * <li>List it in {@code Toolbar.TOOLS} to show it in the side toolbar.</li>
     * </ol>
     */
    enum Tool {
        BRUSH("Brush", Kind.BRUSH),
        PENCIL("Pencil", Kind.COLORED),
        FILL("Fill", Kind.COLORED),
        ERASER("Eraser", Kind.COLORLESS),
        SOFTEN("Blending stump", Kind.COLORLESS),
        WATERCOLOR("Watercolor", Kind.BRUSH),
        WET_WATERCOLOR("Wet watercolor (experimental)", Kind.BRUSH),
        FLAT_WASH("Flat wash", Kind.BRUSH),
        AIRBRUSH("Airbrush", Kind.COLORED),
        SHAPES("Shapes", Kind.COLORED),
        BRUSH_PEN("Brush pen", Kind.WATER),
        WET_BRUSH_PEN("Wet brush pen", Kind.FLOWING_WATER),
        LASSO("Lasso", Kind.SELECTION);

        final String label;
        /** Brushes share brush heads, wet canvas and transparent paint; they display as one Brush tool. */
        final boolean brush;
        /** Tools that apply the selected color, the wet brush pen's dip too, can erase with their own footprint instead. */
        final boolean erasable;
        /** Lays down its own clear water, wet canvas or not. Tilt sets its size; pressure its pull. */
        final boolean water;
        /** Its water stays wet and carries ink like ink in water, faster where the water is fresher. */
        final boolean flowing;
        /** Selects artwork to move instead of painting, so it has nothing to keep as a custom tool. */
        final boolean selects;
        Tool(String label, Kind kind) {
            this.label = label; brush = kind == Kind.BRUSH; erasable = kind == Kind.BRUSH || kind == Kind.COLORED || kind == Kind.FLOWING_WATER;
            flowing = kind == Kind.FLOWING_WATER; water = kind == Kind.WATER || flowing; selects = kind == Kind.SELECTION;
        }
        private enum Kind { BRUSH, COLORED, COLORLESS, WATER, FLOWING_WATER, SELECTION }
    }
    enum Head {
        ROUND("Round"), FLAT("Flat"), FILBERT("Filbert");
        final String label;
        Head(String label) { this.label=label; }
    }
    enum Gradient {
        LINEAR("Linear"), CIRCULAR("Circular"), FLAT("Flat fill");
        final String label;
        Gradient(String label) { this.label=label; }
    }
    enum Shape {
        // Ordinals 0..4 are fixed for saved ToolLibrary preset compatibility.
        LINE("Line", true, false, false, 1f),
        RECTANGLE("Rectangle", false, false, true, 1.4f),
        SQUARE("Square", false, true, true, 1f),
        OVAL("Oval", false, false, true, 1.4f),
        CIRCLE("Circle", false, true, true, 1f),
        WAVE_LINE("Wavy Line", true, false, false, 1f),
        CURVE("Curve", false, false, false, 1f),
        DIRECTION_LINE("Arrow", true, false, false, 1f),
        BIDIRECTIONAL_LINE("Double Arrow", true, false, false, 1f),
        CURVY_ARROW("Curved Arrow", false, false, false, 1f),
        BIDIRECTIONAL_CURVY_ARROW("Double Curved Arrow", false, false, false, 1f),
        AXIS("2D Axis", false, false, false, 1f),
        THREE_DIMENSIONAL_COORDINATE("3D Axis", false, false, false, 1f),
        BRACKET("Bracket", false, false, false, 0.45f),
        IRREGULAR_TRIANGLE("Scalene Triangle", false, false, true, 1.25f),
        ISOSCELES_TRIANGLE("Isosceles Triangle", false, false, true, 1.15f),
        REGULAR_TRIANGLE("Equilateral Triangle", false, true, true, 1f),
        RIGHT_TRIANGLE("Right Triangle", false, false, true, 1.15f),
        IRREGULAR_TRAPEZOID("Irregular Trapezoid", false, false, true, 1.4f),
        ISOSCELES_TRAPEZOID("Isosceles Trapezoid", false, false, true, 1.4f),
        RIGHT_TRAPEZOID("Right Trapezoid", false, false, true, 1.4f),
        PARALLELOGRAM("Parallelogram", false, false, true, 1.4f),
        RHOMBUS("Rhombus", false, false, true, 1f),
        PENTAGON("Pentagon", false, false, true, 1f),
        HEXAGON("Hexagon", false, false, true, 1f),
        OCTAGON("Octagon", false, false, true, 1f),
        STAR("Star", false, false, true, 1f),
        CONE("Cone", false, false, true, 0.8f),
        TRIANGULAR_PYRAMID("Triangular Pyramid", false, false, true, 0.85f),
        TRIANGULAR_PRISM("Triangular Prism", false, false, true, 1.2f),
        CUBE("Cube", false, true, true, 1f),
        SQUARE_PYRAMID("Square Pyramid", false, false, true, 0.85f),
        CYLINDER("Cylinder", false, false, true, 0.78f),
        SPHERE("Ellipsoid", false, false, true, 1.35f),
        REGULAR_SPHERE("Sphere", false, true, true, 1f),
        HEMISPHEROID("Hemisphere", false, false, true, 1.4f);

        /** All 36 shapes in the 6x6 Boox Notes grid display order. */
        static final Shape[] DISPLAY_ORDER = {
            LINE, WAVE_LINE, CURVE, DIRECTION_LINE, BIDIRECTIONAL_LINE, CURVY_ARROW,
            BIDIRECTIONAL_CURVY_ARROW, AXIS, THREE_DIMENSIONAL_COORDINATE, BRACKET, IRREGULAR_TRIANGLE, ISOSCELES_TRIANGLE,
            REGULAR_TRIANGLE, RIGHT_TRIANGLE, SQUARE, RECTANGLE, IRREGULAR_TRAPEZOID, ISOSCELES_TRAPEZOID,
            RIGHT_TRAPEZOID, PARALLELOGRAM, RHOMBUS, PENTAGON, HEXAGON, OCTAGON,
            CIRCLE, OVAL, STAR, CONE, TRIANGULAR_PYRAMID, TRIANGULAR_PRISM,
            CUBE, SQUARE_PYRAMID, CYLINDER, SPHERE, REGULAR_SPHERE, HEMISPHEROID
        };

        final String label;
        final boolean endpointLine;
        final boolean uniformAspect;
        final boolean fillable;
        /** Default width/height aspect ratio when proportion lock is active. */
        final float defaultAspect;
        Shape(String label, boolean endpointLine, boolean uniformAspect, boolean fillable, float defaultAspect) {
            this.label = label;
            this.endpointLine = endpointLine;
            this.uniformAspect = uniformAspect;
            this.fillable = fillable;
            this.defaultAspect = defaultAspect;
        }
    }
    enum LineStyle {
        SOLID("Solid", null),
        DASH_SHORT("Short Dash", new float[]{8f, 5f}),
        DASH_MEDIUM("Medium Dash", new float[]{20f, 5f}),
        DASH_LONG("Long Dash", new float[]{40f, 15f}),
        DASH_DOT("Dash Dot", new float[]{20f, 10f, 5f, 10f}),
        DASH_DOT_DOT("Dash Dot Dot", new float[]{20f, 10f, 5f, 10f, 5f, 10f}),
        DASH_LONG_SHORT("Long Short Dash", new float[]{40f, 10f, 10f, 10f});

        final String label;
        private final float[] intervals;

        LineStyle(String label, float[] intervals) {
            this.label = label;
            this.intervals = intervals;
        }

        boolean isDashed() { return intervals != null; }

        float[] scaledIntervals(float strokeWidth, float scale) {
            if (intervals == null) return null;
            float[] out = new float[intervals.length];
            for (int i = 0; i < intervals.length; i++) {
                out[i] = Math.max(1f, (intervals[i] + strokeWidth) * scale);
            }
            return out;
        }
    }
    enum Pattern {
        NONE("None"),
        CROSS_HATCH_1("Cross hatch 1"),
        CROSS_HATCH_2("Cross hatch 2"),
        DOODLE_DOTS("Doodle Dots"),
        CUT_OUT("Cut Out"),
        RIBBON("Ribbon"),
        GRID("Grid"),
        TUBE("Tube"),
        DASH_45("Dash 45"),
        DENIMITE("Denimite"),
        TONE_SHADER("Tone Shader"),
        TEXTURE("Texture");
        final String label;
        Pattern(String label) { this.label = label; }
    }
    static final String[] DOODLE_DOT_SHAPES = {"Organic", "Round", "Square", "Diamond", "Star"};
    static final String[] CUT_OUT_STYLES = {"Medium Dash", "Short Dash", "Long Dash", "Dash Dot", "Dash Dot Dot", "Dotted"};
    static final String[] RIBBON_STYLES = {"Two-Tone", "Light Back", "Outline Back", "Shaded"};
    static final String[] GRID_GEOMETRIES = {"Square", "Isometric", "Hex", "Brick", "Dot Grid", "Cross Grid"};
    static final String[] TUBE_SHAPES = {"Circle", "Ellipse", "Square", "Diamond", "Hexagon", "Star"};
    static final String[] TUBE_STYLES = {"Smooth", "Glossy", "Metallic", "Outline", "Wireframe"};
    static final int MAX_PATTERN_STYLE = 7;
    enum CursorMode {
        OFF("Off"), HOVER("Hover only"), DRAWING("While drawing");
        final String label;
        CursorMode(String label) { this.label = label; }
    }
    final Shape shape;
    final LineStyle lineStyle;
    final Pattern pattern;
    /** Sub-style index for patterned brushes (dot shape, dash style, or ribbon back style), 0..7. */
    final int patternStyle;
    /** Optional shared texture from {@link TextureLibrary} applied by Texture brush, Tone Shader, Fill, or brushes. */
    final TextureLibrary.Texture texture;
    /** Texture scale percentage (25–250; 100 = native 1:1 tile). */
    final int textureScale;
    /** Texture modulation strength (0–100%). */
    final int textureStrength;
    /** Whether to invert texture dark features and open paper gaps. */
    final boolean textureInvert;
    final CursorMode cursorMode;
    final boolean ignoreSystemCursor;
    final boolean filled;
    final int outlineWidth;
    /** How far the brush pen pushes the paint it picks up along the stroke, 0–100. */
    final int carry;
    /**
     * How much paint a brush carries, 1–100: lower runs out sooner along a stroke, then
     * smudges what is underneath. {@link #UNLIMITED_PAINT} never runs out.
     */
    final int paintLoad;
    /** How much paint rubbing in the palette loads per pixel, 0–100; 50 lasts as far as the pen rubbed. */
    final int loadingSpeed;
    /** Paint a tap in the palette loads, 0–100, before any rubbing adds more; 0 is a tiny dab. */
    final int minimumLoad;
    /**
     * The wet brush pen lays only clear water and holds no ink: it lifts the paint it touches
     * and lets it run out through its water, as the first wet brush pen did.
     */
    final boolean clearWater;
    /** With opaque paint, the share of the paint under it, 0–100, that each wet brush pen stroke covers with its color. */
    final int coverage;
    final Gradient gradient;
    final Tool tool;
    final Head head;
    final int angle, bristles, headThickness;
    final int minimum, maximum, tip, hardness, softness, tolerance, strength, pressureResponse;
    /** Dry-media grain coarseness for Pencil (0 = fine 1 px graphite, 100 = coarse charcoal/chalk). */
    final int grain;
    /** Deterministic radial dab scatter and size jitter for Airbrush (0 = smooth mist, 100 = splatter). */
    final int scatter;
    /** Explicit dab spacing for Airbrush (0 = automatic 12%, 100 = sparse 250% of diameter). */
    final int spacing;
    private final double pressureExponent;
    final boolean soft, tilt;

    ToolSettings(Tool tool, int maximum, int tip, int softness, boolean tilt, int hardness) {
        this(tool, tool == Tool.PENCIL ? 1 : 2, maximum, tip, softness, tilt, hardness, 0, DEFAULT_STRENGTH,
                DEFAULT_PRESSURE_RESPONSE, Head.ROUND, 0, 0, DEFAULT_HEAD_THICKNESS, Gradient.LINEAR, Shape.LINE, false, 3, 0, UNLIMITED_PAINT, DEFAULT_LOADING_SPEED, DEFAULT_MINIMUM_LOAD);
    }
    ToolSettings(Tool tool, int minimum, int maximum, int tip, int softness, boolean tilt, int hardness, int tolerance, int strength, int pressureResponse, Head head, int angle, int bristles, int headThickness, Gradient gradient, Shape shape, boolean filled, int outlineWidth, int carry, int paintLoad, int loadingSpeed, int minimumLoad) {
        this(tool, minimum, maximum, tip, softness, tilt, hardness, tolerance, strength, pressureResponse, head, angle, bristles, headThickness, gradient, shape, LineStyle.SOLID, filled, outlineWidth, carry, paintLoad, loadingSpeed, minimumLoad, false, DEFAULT_COVERAGE, 0, 0, 0, Pattern.NONE, 0, TextureLibrary.Texture.NONE, TextureLibrary.DEFAULT_SCALE, TextureLibrary.DEFAULT_STRENGTH, false, CursorMode.OFF, false);
    }
    private ToolSettings(Tool tool, int minimum, int maximum, int tip, int softness, boolean tilt, int hardness, int tolerance, int strength, int pressureResponse, Head head, int angle, int bristles, int headThickness, Gradient gradient, Shape shape, LineStyle lineStyle, boolean filled, int outlineWidth, int carry, int paintLoad, int loadingSpeed, int minimumLoad, boolean clearWater, int coverage, int grain, int scatter, int spacing, Pattern pattern, int patternStyle, TextureLibrary.Texture texture, int textureScale, int textureStrength, boolean textureInvert, CursorMode cursorMode, boolean ignoreSystemCursor) {
        if(shape==null || lineStyle==null || pattern==null || texture==null || cursorMode==null || outlineWidth<1 || outlineWidth>128 || patternStyle<0 || patternStyle>MAX_PATTERN_STYLE || textureScale<TextureLibrary.MIN_SCALE || textureScale>TextureLibrary.MAX_SCALE || textureStrength<0 || textureStrength>100) throw new IllegalArgumentException("Invalid shape settings");
        this.shape=shape; this.lineStyle=lineStyle; this.pattern=pattern; this.patternStyle=patternStyle; this.texture=texture; this.textureScale=textureScale; this.textureStrength=textureStrength; this.textureInvert=textureInvert; this.cursorMode=cursorMode; this.ignoreSystemCursor=ignoreSystemCursor; this.filled=filled; this.outlineWidth=outlineWidth; this.carry=carry; this.paintLoad=paintLoad; this.loadingSpeed=loadingSpeed; this.minimumLoad=minimumLoad;
        this.clearWater = clearWater && tool.flowing; this.coverage = coverage;
        this.grain = grain; this.scatter = scatter; this.spacing = spacing;
        if (coverage < 0 || coverage > 100 || grain < 0 || grain > 100 || scatter < 0 || scatter > 100 || spacing < 0 || spacing > 100)
            throw new IllegalArgumentException("Invalid coverage or texture setting");
        if (gradient == null || headThickness < 0 || headThickness > 100 || bristles < 0 || bristles > 100 || tool == null || head == null || angle < 0 || angle > 180
                || (!tool.brush && head != Head.ROUND) || maximum < 2 || maximum > sizeLimit(head) || minimum < 1 || minimum > maximum || tip < 1 || tip > sizeLimit(head)
                || softness < 0 || softness > 100 || hardness < 0 || hardness > 100 || tolerance < 0 || tolerance > 100 || carry < 0 || carry > 100 || paintLoad < 1 || paintLoad > UNLIMITED_PAINT || loadingSpeed < 0 || loadingSpeed > 100 || minimumLoad < 0 || minimumLoad > 100 || strength < 0 || strength > 100 || pressureResponse < 0 || pressureResponse > 100)
            throw new IllegalArgumentException("Invalid tool settings");
        this.gradient=gradient; this.tool = tool; this.head = head; this.angle = angle; this.bristles = bristles; this.headThickness = headThickness; this.minimum = minimum; this.maximum = maximum; this.tip = Math.max(minimum,Math.min(tip,maximum));
        this.softness = softness; this.soft = softness > 0; this.tilt = tilt; this.hardness = hardness; this.tolerance = tolerance; this.strength = strength;
        this.pressureResponse = pressureResponse;
        // Brushes span linear (0) to quartic (100). The brush pen's pull centers on
        // linear instead, so low settings respond to a light touch (square root at 25).
        pressureExponent = tool.water ? Math.pow(2, (pressureResponse - 50) / 25.0) : Math.pow(2, pressureResponse / 50.0);
    }
    private ToolSettings(Values v) {
        this(v.tool, v.minimum, v.maximum, v.tip, v.softness, v.tilt, v.hardness, v.tolerance, v.strength, v.pressureResponse,
                v.head, v.angle, v.bristles, v.headThickness, v.gradient, v.shape, v.lineStyle, v.filled, v.outlineWidth, v.carry, v.paintLoad, v.loadingSpeed, v.minimumLoad, v.clearWater, v.coverage, v.grain, v.scatter, v.spacing, v.pattern, v.patternStyle, v.texture, v.textureScale, v.textureStrength, v.textureInvert, v.cursorMode, v.ignoreSystemCursor);
    }
    /** First-install settings; the toolbar's tools were tuned by hand on a Manta. */
    static ToolSettings defaults(Tool tool) {
        ToolSettings settings=new ToolSettings(tool, tool == Tool.SOFTEN ? 32 : tool.water ? 48 : 64, tool == Tool.PENCIL ? 1 : 3, 70, tool == Tool.PENCIL, 40);
        // A light touch should already move paint: the pen's curve starts gentle.
        // Wet brush pens give out the same water at any pressure; fully fresh water evens out
        // everything beneath it, so they start below that, leaving darks where they were.
        if (tool.water) return settings.minimum(8).pressureResponse(25).strength(tool.flowing ? 60 : 85);
        switch (tool) {
            case BRUSH: return settings.size(90).minimum(1);
            case PENCIL: return settings.size(81);
            case ERASER: return settings.minimum(35);
            case SOFTEN: return settings.size(57).minimum(19);
            case AIRBRUSH: return settings.size(86).minimum(36).softness(88).strength(18);
            case FILL: return settings.gradient(Gradient.FLAT);
            default: return settings;
        }
    }
    /** First-install settings for one brush head of a brush tool. */
    static ToolSettings defaults(Tool tool, Head head) {
        ToolSettings settings = defaults(tool).head(head);
        if (head != Head.ROUND) settings = settings.tilt(true).angle(0);
        settings = settings.automaticHead();
        if (tool != Tool.BRUSH) return settings;
        return head == Head.FLAT ? settings.size(41).minimum(32) : head == Head.FILBERT ? settings.size(64).minimum(53) : settings;
    }

    /** Mutable copy used to derive a changed, validated settings object. */
    private static final class Values {
        Tool tool; Head head; Gradient gradient; Shape shape; LineStyle lineStyle; Pattern pattern; TextureLibrary.Texture texture; CursorMode cursorMode;
        int minimum, maximum, tip, softness, hardness, tolerance, strength, pressureResponse, angle, bristles, headThickness, outlineWidth, carry, paintLoad, loadingSpeed, minimumLoad, coverage, grain, scatter, spacing, patternStyle, textureScale, textureStrength;
        boolean tilt, filled, clearWater, textureInvert, ignoreSystemCursor;
    }
    private interface Change { void apply(Values values); }
    private ToolSettings with(Change change) {
        Values v = new Values();
        v.tool = tool; v.head = head; v.gradient = gradient; v.shape = shape; v.lineStyle = lineStyle; v.pattern = pattern; v.patternStyle = patternStyle; v.texture = texture; v.textureScale = textureScale; v.textureStrength = textureStrength; v.textureInvert = textureInvert; v.cursorMode = cursorMode; v.ignoreSystemCursor = ignoreSystemCursor;
        v.minimum = minimum; v.maximum = maximum; v.tip = tip; v.softness = softness; v.hardness = hardness;
        v.tolerance = tolerance; v.strength = strength; v.pressureResponse = pressureResponse; v.angle = angle;
        v.bristles = bristles; v.headThickness = headThickness; v.outlineWidth = outlineWidth;
        v.tilt = tilt; v.filled = filled; v.carry = carry; v.paintLoad = paintLoad; v.loadingSpeed = loadingSpeed; v.minimumLoad = minimumLoad;
        v.clearWater = clearWater; v.coverage = coverage; v.grain = grain; v.scatter = scatter; v.spacing = spacing;
        change.apply(v);
        return new ToolSettings(v);
    }

    ToolSettings asBrush() {
        if (!isBrush() || tool == Tool.BRUSH) return this;
        return with(v -> v.tool = Tool.BRUSH);
    }
    ToolSettings size(int value) { return with(v -> { v.maximum = value; v.minimum = Math.min(minimum, value); }); }
    ToolSettings minimum(int value) { return with(v -> v.minimum = value); }
    ToolSettings options(int tip, boolean soft, boolean tilt) {
        return with(v -> { v.tip = tip; v.softness = soft == this.soft ? softness : soft ? 85 : 0; v.tilt = tilt; });
    }
    ToolSettings hardness(int value) { return with(v -> v.hardness = value); }
    ToolSettings softness(int value) { return with(v -> v.softness = value); }
    ToolSettings tolerance(int value) { return with(v -> v.tolerance = value); }
    ToolSettings strength(int value) { return with(v -> v.strength = value); }
    ToolSettings pressureResponse(int value) { return with(v -> v.pressureResponse = value); }
    ToolSettings head(Head value) {
        int size = Math.min(maximum, sizeLimit(value));
        return with(v -> {
            v.head = value; v.maximum = size; v.minimum = Math.min(minimum, size); v.tip = Math.min(tip, size);
            if (value == Head.FLAT && head != Head.FLAT) v.headThickness = 0;
        });
    }
    ToolSettings angle(int value) { return with(v -> v.angle = value); }
    // Pencil uses tilt for broadening; shaped brushes use it for heading.
    ToolSettings tilt(boolean value) { return with(v -> v.tilt = value); }
    ToolSettings bristles(int value) { return with(v -> v.bristles = value); }
    ToolSettings headThickness(int value) { return with(v -> v.headThickness = value); }
    // Flat exposes height; preserve explicit fixed nib angles (tilt = false).
    ToolSettings automaticHead() {
        int thickness=head==Head.FILBERT?55:Math.min(MAX_FLAT_HEIGHT,headThickness);
        if (!isBrush() || head == Head.ROUND || headThickness == thickness) return this;
        return with(v -> v.headThickness = thickness);
    }
    ToolSettings gradient(Gradient value) { return with(v -> v.gradient = value); }
    ToolSettings shape(Shape value) { return with(v -> v.shape = value); }
    ToolSettings lineStyle(LineStyle value) { return with(v -> v.lineStyle = value); }
    ToolSettings filled(boolean value) { return with(v -> v.filled = value); }
    ToolSettings outlineWidth(int value) { return with(v -> v.outlineWidth = value); }
    ToolSettings carry(int value) { return with(v -> v.carry = value); }
    ToolSettings paintLoad(int value) { return with(v -> v.paintLoad = value); }
    ToolSettings loadingSpeed(int value) { return with(v -> v.loadingSpeed = value); }
    ToolSettings minimumLoad(int value) { return with(v -> v.minimumLoad = value); }
    ToolSettings clearWater(boolean value) { return with(v -> v.clearWater = value); }
    ToolSettings coverage(int value) { return with(v -> v.coverage = value); }
    ToolSettings grain(int value) { return with(v -> v.grain = value); }
    ToolSettings scatter(int value) { return with(v -> v.scatter = value); }
    ToolSettings spacing(int value) { return with(v -> v.spacing = value); }
    ToolSettings pattern(Pattern value) { return with(v -> v.pattern = value); }
    ToolSettings patternStyle(int value) { return with(v -> v.patternStyle = Math.max(0, Math.min(MAX_PATTERN_STYLE, value))); }
    ToolSettings texture(TextureLibrary.Texture value) { return with(v -> v.texture = value == null ? TextureLibrary.Texture.NONE : value); }
    ToolSettings textureScale(int value) { return with(v -> v.textureScale = Math.max(TextureLibrary.MIN_SCALE, Math.min(TextureLibrary.MAX_SCALE, value))); }
    ToolSettings textureStrength(int value) { return with(v -> v.textureStrength = Math.max(0, Math.min(100, value))); }
    ToolSettings textureInvert(boolean value) { return with(v -> v.textureInvert = value); }
    boolean hasTexture() { return texture != TextureLibrary.Texture.NONE && textureStrength > 0; }
    ToolSettings cursorMode(CursorMode value) { return with(v -> v.cursorMode = value); }
    ToolSettings ignoreSystemCursor(boolean value) { return with(v -> v.ignoreSystemCursor = value); }
    ToolSettings cursor(CursorMode mode, boolean ignore) {
        return with(v -> { v.cursorMode = mode == null ? CursorMode.OFF : mode; v.ignoreSystemCursor = ignore; });
    }
    boolean supportsCursor() { return tool != Tool.FILL && tool != Tool.SHAPES && tool != Tool.LASSO; }
    CursorMode effectiveCursorMode(CursorMode systemDefault) {
        if (!supportsCursor()) return CursorMode.OFF;
        if (cursorMode != CursorMode.OFF) return cursorMode;
        if (ignoreSystemCursor) return CursorMode.OFF;
        return systemDefault != null ? systemDefault : CursorMode.OFF;
    }
    /** The wet brush pen, unless it lays {@link #clearWater}: it holds the ink it is dipped in or soaks up between strokes. */
    boolean holdsInk() { return tool.flowing && !clearWater; }
    /** Turns limited paint on with a moderate load, or off. */
    ToolSettings oilPaint(boolean on) {
        return on == limitsPaint() ? this : paintLoad(on ? DEFAULT_PAINT_LOAD : UNLIMITED_PAINT);
    }
    /**
     * Full-width stroke length in pixels over which a brush's paint runs out, or infinity when
     * it never does. It grows with the square of the load, so small loads can be a sliver.
     */
    float paintLength() { return paintLoad >= UNLIMITED_PAINT ? Float.POSITIVE_INFINITY : paintLoad * paintLoad / 4f; }
    /** A brush whose paint runs out along the stroke. */
    boolean limitsPaint() { return isBrush() && Float.isFinite(paintLength()); }
    /**
     * Loads a brush with limited paint by rubbing the pen {@code travel} pixels around a shade:
     * a tap loads the minimum load, 10 px per point down to a sliver at 0, and at the middle loading speed rubbing
     * adds about as far as the pen rubbed. Each 25 points of speed doubles or halves that.
     */
    ToolSettings loadedBy(float travel) {
        float rate = (float)Math.pow(2, (loadingSpeed - DEFAULT_LOADING_SPEED) / 25.0);
        float length = minimumLoad * 10 + travel * rate;
        return paintLoad(Math.max(1, Math.min(UNLIMITED_PAINT - 1, Math.round(2 * (float)Math.sqrt(length)))));
    }

    float headAspectRatio() { return head == Head.ROUND ? 1f : headThickness / 100f; }
    float flatHeight(float width) { return Math.max(1, width*Math.min(MAX_FLAT_HEIGHT,headThickness)/100f); }
    String description() {
        if (tool == Tool.SHAPES) return shape.label + (!shape.fillable ? "" : filled ? " filled" : " outline");
        if (isBrush()) return head.label + " " + label();
        if (tool == Tool.FILL) return gradient == Gradient.FLAT ? "Flat fill" : gradient.label + " gradient";
        return label();
    }
    /** The measured .05–.45 pen pressure range as 0–1. */
    private static float travel(float pressure) {
        if(!Float.isFinite(pressure)) pressure=0;
        return Math.max(0,Math.min(1,(pressure-.05f)/.40f));
    }
    float diameter(float pressure) {
        float p=travel(pressure);
        // Keep the measured .05–.45 pressure range reachable at every response.
        // Light touch is linear; 50 preserves the original square; firm is quartic.
        if (!isBrush() || pressureResponse == DEFAULT_PRESSURE_RESPONSE)
            return minimum+(maximum-minimum)*p*p;
        return minimum+(maximum-minimum)*(float)Math.pow(p, pressureExponent);
    }
    /** Whether the head turns with the pen's tilt: shaped brushes that follow tilt, and the brush pens. */
    boolean followsTilt() { return tool.water || tilt && head != Head.ROUND; }
    /**
     * A leaning tip stretches along its lean, like a tilted pencil lead: the footprint's
     * short side when its long side is {@code major} and the upright tip is {@code upright}.
     */
    float leanMinor(float major, float upright) { return Math.max(minimum, upright + (major - upright) * .28f); }
    /**
     * Stroke size for a pen sample; for the brush pens, the long side. The dry brush pen's
     * grows as the pen leans whatever the pressure; a wet brush pen's grows with pressure
     * through the response curve, like pressing a real one down, and tilt only points it.
     */
    float diameter(float pressure, float tiltX, float tiltY) {
        if (tool.flowing) return minimum + (maximum - minimum) * (float)Math.pow(travel(pressure), pressureExponent);
        return tool.water ? minimum + (maximum - minimum) * BrushDirection.lean(tiltX, tiltY) : diameter(pressure);
    }
    /**
     * How strongly brush pen water pulls paint along, 0–1, scaled by strength. The dry brush
     * pen pulls by pressure through the response curve; a wet brush pen gives out the same
     * water however hard it is pressed, only over more paper.
     */
    float pull(float pressure) {
        if (tool.flowing) return strength / 100f;
        return strength / 100f * (.15f + .85f * (float)Math.pow(travel(pressure), pressureExponent));
    }
    boolean supportsEraseMode() { return tool.erasable; }
    boolean isBrush() { return tool.brush; }
    String label() { return tool.label; }
    @Override public boolean equals(Object other) {
        if (!(other instanceof ToolSettings)) return false;
        ToolSettings s = (ToolSettings)other;
        return tool == s.tool && minimum == s.minimum && maximum == s.maximum && tip == s.tip && softness == s.softness && tilt == s.tilt && hardness == s.hardness && tolerance == s.tolerance && strength == s.strength && pressureResponse == s.pressureResponse && head == s.head && angle == s.angle && bristles == s.bristles && headThickness == s.headThickness && gradient == s.gradient && shape == s.shape && lineStyle == s.lineStyle && pattern == s.pattern && patternStyle == s.patternStyle && texture == s.texture && textureScale == s.textureScale && textureStrength == s.textureStrength && textureInvert == s.textureInvert && cursorMode == s.cursorMode && ignoreSystemCursor == s.ignoreSystemCursor && filled == s.filled && outlineWidth == s.outlineWidth && carry == s.carry && paintLoad == s.paintLoad && loadingSpeed == s.loadingSpeed && minimumLoad == s.minimumLoad && clearWater == s.clearWater && coverage == s.coverage && grain == s.grain && scatter == s.scatter && spacing == s.spacing;
    }
    @Override public int hashCode() { return java.util.Objects.hash(tool, minimum, maximum, tip, softness, tilt, hardness, tolerance, strength, pressureResponse, head, angle, bristles, headThickness, gradient, shape, lineStyle, pattern, patternStyle, texture, textureScale, textureStrength, textureInvert, cursorMode, ignoreSystemCursor, filled, outlineWidth, carry, paintLoad, loadingSpeed, minimumLoad, clearWater, coverage, grain, scatter, spacing); }
}
