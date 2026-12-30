package io.github.mpdairy.monopaint;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RectF;

/** Pressure-sized brush stamps for opaque paint and black-dot washes. */
final class PressureStroke implements DrawingStroke {
    private final ToneDocument document;
    private final WetWatercolor wet;
    private final boolean transparent, batchFlat, batchTouch, erasing;
    /** Smooth edges: each segment's stamps fill as one anti-aliased outline. */
    private final boolean sweep;
    private final Path outline = new Path();
    private final int maximum, gray, side;
    private final ToolSettings settings;
    private final Bitmap mask;
    private final Canvas canvas;
    private final Paint paint = new Paint();
    private final int[] pixels;
    /** Bounds of the non-transparent region currently in {@link #mask}, for targeted clearing. */
    private int dirtyMaskL, dirtyMaskT, dirtyMaskR, dirtyMaskB;
    /** Touch-event batching state for idempotent dry brushes ({@link #batchTouch}). */
    private boolean inTouchBatch, batchHasPixels;
    private int batchLeft, batchTop;
    private float batchL, batchT, batchR, batchB, batchPressure;
    /**
     * For flat stamps batched into flowing paint: each stamp adds one to the alpha, so a run
     * keeps how often its stamps covered each pixel and rubs it as often. Otherwise null.
     */
    private final Paint hitPaint;
    private final byte[] hits;
    private final RectF footprint = new RectF();
    /** The brush's running-out paint, or null when it never runs out. */
    private final PaintLoad load;
    /** The water and ink a flowing brush keeps between strokes; null for other strokes. */
    private final BrushInk ink;
    /** A brush in watercolor mode: its transparent paint flows through the water it holds, carrying its mix. */
    private final boolean flowingGlaze;
    /** Which end of a brush pen's head, along its heading, its shaft leans toward: +1 or -1. */
    private float shaftSide = 1;
    /** Directional calligraphy mode: downstrokes widest, upstrokes medium, cross-strokes thinnest. */
    private final boolean directionalCalligraphy;
    private final float downX, downY;
    /** Flowing multi-bristle strands when bristles are enabled on a brush; null for solid/water stamps. */
    private final BristleStrands strands;
    private final BristleStrands.MaskSink strandSink;
    /** Dry-nib / dry-felt shader for non-bristle brushes when dryness > 0; null otherwise. */
    private final DryNibTexture dryNib;
    private float calligraphyFactor = 0.55f;
    private float previousX, previousY, previousRadius, previousAngle, previousPull, previousPressure;
    /** Which side of a crescent head leads the stroke: +1, -1, or 0 until the pen first moves. */
    private float lead;
    private boolean started, dabbed;

    PressureStroke(ToneDocument document, int maximum, int gray) {
        this(document,ToolSettings.defaults(ToolSettings.Tool.BRUSH).size(maximum),gray);
    }
    PressureStroke(ToneDocument document, ToolSettings settings, int gray) {
        this(document,settings,gray,0,null);
    }
    PressureStroke(ToneDocument document, ToolSettings settings, int gray, WetWatercolor wet) {
        this(document,settings,gray,0,wet);
    }
    PressureStroke(ToneDocument document, ToolSettings settings, int gray, int textureSeed) {
        this(document,settings,gray,textureSeed,null);
    }
    private PressureStroke(ToneDocument document, ToolSettings settings, int gray, int textureSeed, WetWatercolor wet) {
        this(document, settings, gray, wet, false, false, false, false, null);
    }
    PressureStroke(ToneDocument document, ToolSettings settings, int gray, WetWatercolor wet, boolean transparent) {
        this(document, settings, gray, wet, transparent, true, false, false, null);
    }
    PressureStroke(ToneDocument document, ToolSettings settings, int gray, WetWatercolor wet, boolean transparent, boolean erasing) {
        this(document, settings, gray, wet, transparent, erasing, false);
    }
    /** @param smooth anti-alias dry brush and eraser edges instead of laying whole pixels */
    PressureStroke(ToneDocument document, ToolSettings settings, int gray, WetWatercolor wet, boolean transparent, boolean erasing, boolean smooth) {
        this(document, settings, gray, wet, transparent, erasing, smooth, null);
    }
    /** @param ink the water and ink the wet brush pen, or a brush in watercolor mode, holds between strokes; or null, and a brush paints without watercolor */
    PressureStroke(ToneDocument document, ToolSettings settings, int gray, WetWatercolor wet, boolean transparent, boolean erasing, boolean smooth, BrushInk ink) {
        this(document, settings, gray, erasing ? null : wet, transparent, true, erasing, smooth, ink, false, 0f, 1f, BrushCatalog.DryMode.BRISTLE);
    }
    PressureStroke(ToneDocument document, ToolSettings settings, int gray, WetWatercolor wet, boolean transparent, boolean erasing, boolean smooth, BrushInk ink,
                   boolean directionalCalligraphy, float downX, float downY) {
        this(document, settings, gray, erasing ? null : wet, transparent, true, erasing, smooth, ink, directionalCalligraphy, downX, downY, BrushCatalog.DryMode.BRISTLE);
    }
    PressureStroke(ToneDocument document, ToolSettings settings, int gray, WetWatercolor wet, boolean transparent, boolean erasing, boolean smooth, BrushInk ink,
                   boolean directionalCalligraphy, float downX, float downY, BrushCatalog.DryMode dryMode) {
        this(document, settings, gray, erasing ? null : wet, transparent, true, erasing, smooth, ink, directionalCalligraphy, downX, downY, dryMode);
    }
    private PressureStroke(ToneDocument document, ToolSettings settings, int gray, WetWatercolor wet,
                           boolean transparent, boolean canvasControls, boolean erasing, boolean smooth, BrushInk ink) {
        this(document, settings, gray, wet, transparent, canvasControls, erasing, smooth, ink, false, 0f, 1f, BrushCatalog.DryMode.BRISTLE);
    }
    private PressureStroke(ToneDocument document, ToolSettings settings, int gray, WetWatercolor wet,
                           boolean transparent, boolean canvasControls, boolean erasing, boolean smooth, BrushInk ink,
                           boolean directionalCalligraphy, float downX, float downY, BrushCatalog.DryMode dryMode) {
        if (dryMode == null) dryMode = BrushCatalog.DryMode.BRISTLE;
        this.directionalCalligraphy = directionalCalligraphy && !erasing;
        float downLen = (float) Math.hypot(downX, downY);
        this.downX = downLen > 1e-4f ? downX / downLen : 0f;
        this.downY = downLen > 1e-4f ? downY / downLen : 1f;
        // Oil paint mode is for opaque paint; transparent paint never runs out.
        if (canvasControls && transparent && settings.limitsPaint()) settings = settings.oilPaint(false);
        this.erasing = erasing;
        flowingGlaze = canvasControls && transparent && !erasing && settings.isBrush() && ink != null;
        this.ink = settings.tool.flowing || flowingGlaze ? ink : null;
        this.transparent = transparent;
        this.document = document; this.settings = canvasControls && settings.isBrush() ? settings.asBrush() : settings; this.maximum = settings.maximum; this.gray = gray;
        this.wet = canvasControls ? wet : settings.tool == ToolSettings.Tool.WET_WATERCOLOR
                ? (wet == null ? new WetWatercolor(document) : wet) : null;
        load = canvasControls && !erasing && !flowingGlaze && settings.limitsPaint()
                ? new PaintLoad(document, gray, settings.paintLength()) : null;
        // Wet paint softens its own edges, and washes deposit whole dots.
        sweep = smooth && this.wet == null
                && (this.settings.tool == ToolSettings.Tool.BRUSH || this.settings.tool == ToolSettings.Tool.ERASER);
        // Running-out paint changes per dab, so dabs cannot be unioned. Wet paint takes
        // each pixel once per stroke, and flowing paint is told how often to rub it again.
        batchFlat=load==null && settings.bristles==0 && settings.head==ToolSettings.Head.FLAT && (this.wet==null || !this.settings.tool.water);
        // Narrow round dry pens (< 14 px) use solid-nib longitudinal sputtering;
        // all bristle brushes, felt markers/highlighters, and broad dry pens use stroke-following strands.
        boolean narrowDryPen = dryMode == BrushCatalog.DryMode.DRY_NIB
                && this.settings.head == ToolSettings.Head.ROUND && this.settings.maximum < 14;
        boolean useFlowingStrands = this.settings.bristles > 0 && !erasing && !this.settings.tool.water && !narrowDryPen;
        boolean useDryNib = this.settings.bristles > 0 && !erasing && !this.settings.tool.water && narrowDryPen;
        batchTouch = load == null && this.wet == null && !useFlowingStrands && !useDryNib
                && !BrushStamp.crescent(this.settings)
                && (this.settings.tool == ToolSettings.Tool.BRUSH || this.settings.tool == ToolSettings.Tool.ERASER
                || this.settings.tool == ToolSettings.Tool.FLAT_WASH || this.settings.tool == ToolSettings.Tool.WATERCOLOR);
        if (useFlowingStrands) {
            PaperTexture.Config pageTex = document.isMaskingTarget() ? PaperTexture.Config.NONE : document.paperTexture();
            strands = new BristleStrands(this.settings, document.width, document.height, sweep,
                    BristleStrands.nextStrokeSeed(), pageTex, dryMode);
            strandSink = (maskBuf, stride, left, top, w, h, pressure, travelDist, avgRadius) -> {
                if (load != null && travelDist > 0f) load.travel(travelDist * avgRadius * 2f / maximum);
                commitMask(maskBuf, stride, left, top, w, h, 1f, null, pressure);
            };
            dryNib = null;
            side = 0; mask = null; pixels = null; canvas = null;
            hits = null; hitPaint = null;
        } else {
            strands = null; strandSink = null;
            dryNib = useDryNib ? new DryNibTexture(dryMode, this.settings, BristleStrands.nextStrokeSeed()) : null;
            side = (int)Math.ceil(BrushStamp.extent(settings, maximum / 2f) * 2) + 4 + (batchFlat||sweep||batchTouch?66:0);
            mask = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888);
            pixels = new int[side * side]; canvas = new Canvas(mask);
            if (batchFlat && flowingGlaze && this.wet != null) {
                hits = new byte[side * side];
                hitPaint = new Paint(); hitPaint.setColor(Color.argb(1, 0, 0, 0));
                hitPaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.ADD));
            } else { hits = null; hitPaint = null; }
        }
        paint.setColor(Color.BLACK); paint.setAntiAlias(sweep);
        document.begin();
        if (this.wet != null) this.wet.beginStroke();
    }
    @Override public void beginBatch() {
        if (batchTouch) inTouchBatch = true;
    }
    @Override public void endBatch() {
        if (inTouchBatch) {
            inTouchBatch = false;
            flushTouchBatch();
        }
    }
    private void clearMask() {
        if (dirtyMaskR > dirtyMaskL && dirtyMaskB > dirtyMaskT) {
            int saved = canvas.save();
            canvas.clipRect(dirtyMaskL, dirtyMaskT, dirtyMaskR, dirtyMaskB);
            canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR);
            canvas.restoreToCount(saved);
            dirtyMaskL = dirtyMaskT = dirtyMaskR = dirtyMaskB = 0;
        }
    }
    private void markMaskDirty(int l, int t, int r, int b) {
        int cl = Math.max(0, l - 2), ct = Math.max(0, t - 2);
        int cr = Math.min(side, r + 2), cb = Math.min(side, b + 2);
        if (cr <= cl || cb <= ct) return;
        if (dirtyMaskR <= dirtyMaskL) {
            dirtyMaskL = cl; dirtyMaskT = ct; dirtyMaskR = cr; dirtyMaskB = cb;
        } else {
            dirtyMaskL = Math.min(dirtyMaskL, cl); dirtyMaskT = Math.min(dirtyMaskT, ct);
            dirtyMaskR = Math.max(dirtyMaskR, cr); dirtyMaskB = Math.max(dirtyMaskB, cb);
        }
    }
    private void stampIntoTouchBatch(float cx, float cy, float size, float angle, float pressure) {
        float e = BrushStamp.extent(settings, size);
        int stampX = (int)Math.floor(cx - e) - 1, stampY = (int)Math.floor(cy - e) - 1;
        int stampR = (int)Math.ceil(cx + e) + 1, stampB = (int)Math.ceil(cy + e) + 1;
        if (batchHasPixels && (stampX < batchLeft || stampY < batchTop
                || stampR > batchLeft + side || stampB > batchTop + side)) {
            flushTouchBatch();
        }
        if (!batchHasPixels) {
            int marginX = Math.max(0, (side - (stampR - stampX)) / 2);
            int marginY = Math.max(0, (side - (stampB - stampY)) / 2);
            batchLeft = stampX - marginX;
            batchTop = stampY - marginY;
            clearMask();
            batchL = side; batchT = side; batchR = 0; batchB = 0;
            outline.reset();
            batchHasPixels = true;
        }
        dabbed = true;
        batchPressure = pressure;
        if (sweep) {
            BrushStamp.outline(outline, cx - batchLeft, cy - batchTop, size, settings, angle, footprint, lead);
        } else {
            int saved = canvas.save();
            canvas.translate(stampX - batchLeft, stampY - batchTop);
            BrushStamp.draw(canvas, paint, cx - stampX, cy - stampY, size, settings, angle, footprint, 0);
            canvas.restoreToCount(saved);
            footprint.offset(stampX - batchLeft, stampY - batchTop);
        }
        batchL = Math.min(batchL, footprint.left); batchT = Math.min(batchT, footprint.top);
        batchR = Math.max(batchR, footprint.right); batchB = Math.max(batchB, footprint.bottom);
    }
    private void flushTouchBatch() {
        if (!batchHasPixels) return;
        batchHasPixels = false;
        if (sweep) canvas.drawPath(outline, paint);
        int cropX = Math.max(0, (int)Math.floor(batchL) - 1), cropY = Math.max(0, (int)Math.floor(batchT) - 1);
        int w = Math.min(side, (int)Math.ceil(batchR) + 1) - cropX;
        int h = Math.min(side, (int)Math.ceil(batchB) + 1) - cropY;
        if (w > 0 && h > 0) {
            markMaskDirty(cropX, cropY, cropX + w, cropY + h);
            applyMask(batchLeft + cropX, batchTop + cropY, cropX, cropY, w, h, 1, null, batchPressure);
        }
    }
    void sample(float x, float y, float pressure) {
        sample(x,y,pressure,0,0);
    }
    @Override public void sample(float x, float y, float pressure, float tiltX, float tiltY) {
        if (!Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(pressure)) return;
        // Limit interpolation work for malformed input outside the owned canvas.
        x = Math.max(-maximum, Math.min(document.width + maximum, x));
        y = Math.max(-maximum, Math.min(document.height + maximum, y));
        float radius = settings.diameter(pressure, tiltX, tiltY) / 2, pull = settings.pull(pressure);
        if (directionalCalligraphy) {
            if (started) {
                float dx = x - previousX, dy = y - previousY;
                float seg = (float) Math.hypot(dx, dy);
                if (seg >= 0.75f) {
                    float target = NotePenProfile.calligraphyDirectionFactor(dx, dy, downX, downY);
                    float blend = Math.min(1f, seg / 6f);
                    calligraphyFactor += (target - calligraphyFactor) * blend;
                }
            }
            radius = Math.max(settings.minimum / 2f, radius * calligraphyFactor);
        }
        // A flat edge lies across the lean; a brush pen's long side runs along it, like a pencil's.
        float angle = settings.followsTilt()
                ? BrushDirection.resolve(tiltX,tiltY,settings.tool.water ? -90 : settings.angle,started?previousAngle:settings.angle) : settings.angle;
        float turn = started ? BrushDirection.delta(previousAngle,angle) : 0;
        if (settings.tool.water) {
            // Like a tilted pencil, the tip touches at the head's top end and the rest lies under the leaning shaft.
            float heading = started ? previousAngle + turn : angle;
            shaftSide = BrushDirection.shaftSide(tiltX, tiltY, heading, shaftSide);
            float reach = shaftSide * (radius - BrushStamp.minor(settings, radius));
            x += reach * (float)Math.cos(Math.toRadians(heading));
            y += reach * (float)Math.sin(Math.toRadians(heading));
        }
        float normalizedPressure = Math.max(0f, Math.min(1f, (pressure - .05f) / .40f));
        if (strands != null) {
            float continuousAngle = started ? previousAngle + turn : angle;
            strands.sample(x, y, radius, continuousAngle, normalizedPressure, strandSink);
            previousX = x; previousY = y; previousRadius = radius; previousAngle = continuousAngle;
            previousPull = pull; previousPressure = normalizedPressure; started = true;
            return;
        }
        if (dryNib != null) {
            dryNib.advanceSample(x, y, radius, started ? previousAngle + turn : angle);
        }
        // Tilt supplies heading only; pressure alone selects the head size.
        if (!started) {
            previousX = x; previousY = y; previousRadius = radius; previousAngle = angle; previousPull = pull;
            previousPressure = normalizedPressure;
            started = true;
        }
        double travel = Math.hypot(x - previousX, y - previousY)
                + Math.abs(Math.toRadians(turn)) * BrushStamp.extent(settings,Math.max(radius,previousRadius));
        if (settings.followsTilt())
            travel += Math.abs(radius-previousRadius);
        float spacing = settings.head == ToolSettings.Head.FLAT ? Math.max(.5f,settings.flatHeight(Math.min(radius,previousRadius)*2)*.2f)
                : Math.max(.5f, BrushStamp.minor(settings, Math.min(radius, previousRadius)) * .4f);
        int steps = Math.max(1, (int)Math.ceil(travel / spacing));
        float moved = (float)Math.hypot(x - previousX, y - previousY), stepDistance = moved / steps;
        if (BrushStamp.crescent(settings) && moved >= .5f) {
            // The head's short axis, rotated into the page; the crescent's hollow faces the way the pen moves.
            double heading = Math.toRadians(previousAngle + turn / 2);
            lead = -Math.sin(heading) * (x - previousX) + Math.cos(heading) * (y - previousY) >= 0 ? 1 : -1;
        }
        if (BrushStamp.crescent(settings) && lead == 0) {
            // A crescent waits for a direction instead of stamping a whole oval where the pen lands.
        } else if (inTouchBatch && batchTouch) {
            int from = sweep ? 0 : 1;
            for (int i = from; i <= steps; i++) {
                float t = (float)i / steps;
                stampIntoTouchBatch(previousX + (x - previousX) * t, previousY + (y - previousY) * t,
                        previousRadius + (radius - previousRadius) * t, previousAngle + turn * t,
                        previousPressure + (normalizedPressure - previousPressure) * t);
            }
        } else if(sweep || batchFlat && steps>1) batch(x,y,radius,turn,steps,(previousPressure+normalizedPressure)*.5f);
        else for (int i = 1; i <= steps; i++) {
            float t = (float)i / steps;
            // A narrower, lighter stroke spends its paint more slowly.
            if (load != null) load.travel(stepDistance * (previousRadius + (radius - previousRadius) * t) * 2 / maximum);
            dab(previousX + (x - previousX) * t, previousY + (y - previousY) * t,
                    previousRadius + (radius - previousRadius) * t, previousAngle + turn * t,
                    previousPull + (pull - previousPull) * t, previousPressure + (normalizedPressure - previousPressure) * t);
        }
        // Keep the head frame continuous across the 180-degree boundary.
        previousX = x; previousY = y; previousRadius = radius; previousAngle += turn; previousPull = pull;
        previousPressure = normalizedPressure;
    }
    /**
     * Dry flat stamps are idempotent: union them before copying pixels into the document.
     * Smooth strokes union every head, starting each run from the previous stamp so runs
     * overlap, and the brush spends a run's paint at once.
     */
    private void batch(float x,float y,float radius,float turn,int steps,float pressure) {
        float distance=(float)Math.hypot(x-previousX,y-previousY);
        int chunk=Math.max(1,(int)Math.floor(64*steps/Math.max(1,distance)));
        if(sweep)dabbed=true;
        for(int first=1;first<=steps;first+=chunk) {
            int last=Math.min(steps,first+chunk-1),from=sweep?first-1:first;
            float a=(float)from/steps,b=(float)last/steps;
            float x0=previousX+(x-previousX)*a,y0=previousY+(y-previousY)*a;
            float x1=previousX+(x-previousX)*b,y1=previousY+(y-previousY)*b;
            float extent=BrushStamp.extent(settings,Math.max(previousRadius+(radius-previousRadius)*a,
                    previousRadius+(radius-previousRadius)*b));
            int left=(int)Math.floor(Math.min(x0,x1)-extent)-1,top=(int)Math.floor(Math.min(y0,y1)-extent)-1;
            clearMask();
            float l=side,t=side,r=0,bottom=0;
            outline.reset();
            for(int i=from;i<=last;i++) {
                float f=(float)i/steps,cx=previousX+(x-previousX)*f,cy=previousY+(y-previousY)*f;
                float size=previousRadius+(radius-previousRadius)*f,e=BrushStamp.extent(settings,size);
                if(sweep) {
                    if(load!=null && i>=first) load.travel(distance/steps*size*2/maximum);
                    BrushStamp.outline(outline,cx-left,cy-top,size,settings,previousAngle+turn*f,footprint,lead);
                } else {
                    // Keep the individual stamp's local origin to retain Android's
                    // subpixel and rotated-edge rounding from the original raster.
                    int stampX=(int)Math.floor(cx-e)-1,stampY=(int)Math.floor(cy-e)-1;
                    int saved=canvas.save();canvas.translate(stampX-left,stampY-top);
                    BrushStamp.draw(canvas,hitPaint!=null?hitPaint:paint,cx-stampX,cy-stampY,size,settings,previousAngle+turn*f,footprint,0);
                    canvas.restoreToCount(saved);footprint.offset(stampX-left,stampY-top);
                }
                l=Math.min(l,footprint.left);t=Math.min(t,footprint.top);
                r=Math.max(r,footprint.right);bottom=Math.max(bottom,footprint.bottom);
            }
            if(sweep)canvas.drawPath(outline,paint);
            int cropX=Math.max(0,(int)Math.floor(l)-1),cropY=Math.max(0,(int)Math.floor(t)-1);
            int w=Math.min(side,(int)Math.ceil(r)+1)-cropX,h=Math.min(side,(int)Math.ceil(bottom)+1)-cropY;
            if (dryNib != null) {
                float mid = (a + b) * 0.5f;
                dryNib.setSegment((x0 + x1) * 0.5f, (y0 + y1) * 0.5f,
                        previousRadius + (radius - previousRadius) * mid, previousAngle + turn * mid);
            }
            if(w>0 && h>0) {
                markMaskDirty(cropX, cropY, cropX + w, cropY + h);
                applyMask(left+cropX,top+cropY,cropX,cropY,w,h,1,hits,pressure);
            }
        }
    }
    private void dab(float x, float y, float radius, float angle, float pull, float pressure) {
        float extent = BrushStamp.extent(settings, radius);
        int left = (int)Math.floor(x - extent) - 1, top = (int)Math.floor(y - extent) - 1;
        int w = Math.min(side, (int)Math.ceil(x + extent) + 1 - left);
        int h = Math.min(side, (int)Math.ceil(y + extent) + 1 - top);
        clearMask();
        BrushStamp.draw(canvas, paint, x - left, y - top, radius, settings, angle, footprint, lead);
        markMaskDirty((int)Math.floor(footprint.left), (int)Math.floor(footprint.top),
                (int)Math.ceil(footprint.right), (int)Math.ceil(footprint.bottom));
        dabbed = true;
        int cropX=0,cropY=0;
        if (wet == null) {
            // Preserve the rasterizer's original origin, but copy and process
            // only the occupied rectangle instead of a large transparent square.
            // Wet paint keeps its original neighborhood wake-up bounds.
            cropX=Math.max(0,(int)Math.floor(footprint.left)-1);
            cropY=Math.max(0,(int)Math.floor(footprint.top)-1);
            int right=Math.min(w,(int)Math.ceil(footprint.right)+1);
            int bottom=Math.min(h,(int)Math.ceil(footprint.bottom)+1);
            w=right-cropX;h=bottom-cropY;
            if(w<=0||h<=0)return;
            left+=cropX;top+=cropY;
        }
        if (dryNib != null) dryNib.setSegment(x, y, radius, angle);
        applyMask(left,top,cropX,cropY,w,h,pull,null,pressure);
    }
    /** @param hits null, or the buffer for a run drawn with {@link #hitPaint}, whose alpha counts stamps */
    /** Opaque paint makes a wet brush pen's water carry its shade, covering what it lands on: the ink it holds, or else the selected one. -1 for clear water. */
    private int cover() {
        if (transparent || !settings.tool.flowing) return -1;
        return ink == null ? gray : Math.round(255 * (1 - ink.fullness()));
    }
    private void applyMask(int left,int top,int cropX,int cropY,int w,int h,float pull,byte[] hits,float pressure) {
        mask.getPixels(pixels, 0, w, cropX, cropY, w, h);
        if (hits != null) for (int i = 0; i < w * h; i++) {
            hits[i] = (byte)(pixels[i] >>> 24);
            if (pixels[i] != 0) pixels[i] = 0xFF000000;
        }
        commitMask(pixels, w, left, top, w, h, pull, hits, pressure);
    }
    private void commitMask(int[] maskBuf, int stride, int left, int top, int w, int h, float pull, byte[] hits, float pressure) {
        PaperTexture.Config texture = document.isMaskingTarget() ? PaperTexture.Config.NONE : document.paperTexture();
        if (dryNib != null) {
            dryNib.apply(maskBuf, stride, left, top, w, h, pressure, texture, hits);
        } else if (texture.isActive()) {
            for (int row = 0; row < h; row++) for (int col = 0; col < w; col++) {
                int i = row * stride + col, a = maskBuf[i] >>> 24;
                if (a == 0) continue;
                int modulated = texture.modulate(a, left + col, top + row, pressure);
                maskBuf[i] = modulated << 24;
                if (hits != null && modulated == 0) hits[i] = 0;
            }
        }
        if(erasing || settings.tool==ToolSettings.Tool.ERASER) document.eraseMask(maskBuf,stride,left,top,w,h);
        else if (wet != null && settings.tool.water) wet.waterMask(maskBuf, stride, left, top, w, h, pull, settings.tool.flowing, settings.carry / 100f, ink, cover(), settings.coverage / 100f);
        // Fully fresh water, which pressure does not thin: it sizes the brush instead.
        // The brush's ink is tinted with the selected shade, the lightest it lays.
        // Shown at once as a glaze; the wet paint lays it in full when there is time.
        else if (wet != null && flowingGlaze) wet.queueWater(maskBuf, stride, left, top, w, h, 1, true, 0, ink, hits);
        else if (wet != null) {
            if (load == null) wet.paintMask(maskBuf, stride, left, top, w, h, gray, transparent);
            else {
                load.pickUp(maskBuf, stride, left, top, w, h);
                wet.paintMask(maskBuf, stride, left, top, w, h, load.tone(), transparent, load.deposit());
            }
        }
        else if (load != null) load.dab(maskBuf, stride, left, top, w, h, transparent);
        else if (transparent) document.transparentMask(maskBuf, stride, left, top, w, h, gray);
        else if (settings.tool == ToolSettings.Tool.FLAT_WASH)
            document.flatWashMask(maskBuf, stride, left, top, w, h, gray);
        else if (settings.tool == ToolSettings.Tool.WATERCOLOR)
            document.washMask(maskBuf, stride, left, top, w, h, gray);
        else document.paintMask(maskBuf, stride, left, top, w, h, gray);
    }
    /** A watercolor brush shows its dabs as a flat glaze while drawn, and lays them in full once lifted. */
    @Override public boolean holdsWetPaint() { return wet != null && flowingGlaze; }
    @Override public boolean finish() {
        if (strands != null) {
            strands.finish(strandSink);
            return wet == null ? document.finish() : wet.finishStroke();
        }
        // A crescent tapped without moving still leaves its sliver.
        if (batchHasPixels) flushTouchBatch();
        if (started && !dabbed) { lead = 1; dab(previousX, previousY, previousRadius, previousAngle, previousPull, previousPressure); }
        mask.recycle(); return wet == null ? document.finish() : wet.finishStroke(); }
}
