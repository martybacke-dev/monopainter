package io.github.mpdairy.monopaint;

/** Textured/soft tools share sampling, but each has its own logical pixel operation. */
final class ToolStroke implements DrawingStroke {
    private final ToneDocument document;
    private final ToolSettings settings;
    private final int gray;
    private final boolean erasing;
    private final boolean tiltPencil;
    private boolean started, emitted;
    private float startX, startY, px, py, previousDiameter;
    private float dirX = 1f, dirY = 0f;
    private float distanceToDab;
    private int dabIndex;
    private int[] neighborhood = new int[0];
    ToolStroke(ToneDocument document, ToolSettings settings, int gray) {
        this(document,settings,gray,false,false);
    }
    ToolStroke(ToneDocument document, ToolSettings settings, int gray, boolean erasing) {
        this(document,settings,gray,erasing,false);
    }
    ToolStroke(ToneDocument document, ToolSettings settings, int gray, boolean erasing, boolean tiltPencil) {
        this.erasing=erasing;
        this.tiltPencil=tiltPencil;
        this.document=document; this.settings=settings; this.gray=gray; document.begin();
    }
    static float tiltPencilDiameter(ToolSettings settings, float pressure, float tx, float ty) {
        float p = Math.max(0f, Math.min(1f, (pressure - .05f) / .40f));
        float tiltFactor = settings.tilt ? BrushDirection.pencilTilt(tx, ty) : 0f;
        float baseTip = settings.minimum + (settings.tip - settings.minimum) * (.80f + .20f * p);
        return Math.max(settings.minimum, baseTip + (settings.maximum - baseTip) * tiltFactor * (.92f + .08f * p));
    }
    @Override public void sample(float x,float y,float pressure,float tx,float ty) {
        if(!Float.isFinite(x)||!Float.isFinite(y)||!Float.isFinite(pressure)) return;
        x=Math.max(-128,Math.min(document.width+128,x)); y=Math.max(-128,Math.min(document.height+128,y));
        float p=Math.max(0,Math.min(1,(pressure-.05f)/.40f));
        float pencilPressure = p;
        float diameter=settings.diameter(pressure), minor=diameter,angle=0;
        if(settings.tool==ToolSettings.Tool.PENCIL) {
            if (tiltPencil) {
                float tiltFactor = settings.tilt ? BrushDirection.pencilTilt(tx, ty) : 0f;
                float baseTip = settings.minimum + (settings.tip - settings.minimum) * (.80f + .20f * p);
                diameter = Math.max(settings.minimum, baseTip + (settings.maximum - baseTip) * tiltFactor * (.92f + .08f * p));
                minor = Math.max(settings.minimum, baseTip + (diameter - baseTip) * .22f);
                pencilPressure = Math.max(0f, Math.min(1f, (pressure - .04f) / .56f));
            } else {
                float lean=settings.tilt?BrushDirection.lean(tx,ty):0;
                float tip=settings.minimum+(settings.tip-settings.minimum)*p;
                diameter=Math.max(settings.minimum,tip+(settings.maximum-tip)*lean*(.25f+.75f*p));
                minor=settings.leanMinor(diameter,tip);
            }
            if(Float.isFinite(tx)&&Float.isFinite(ty)&&Math.abs(tx)<=90&&Math.abs(ty)<=90)
                angle=(float)Math.atan2(Math.tan(Math.toRadians(ty)),Math.tan(Math.toRadians(tx)));
        }
        if(settings.tool==ToolSettings.Tool.AIRBRUSH && settings.pattern!=ToolSettings.Pattern.NONE) {
            float spacingFactor = settings.pattern == ToolSettings.Pattern.CROSS_HATCH_1
                    ? (0.22f + 0.44f * (settings.spacing / 100f))
                    : (0.50f + 0.70f * (settings.spacing / 100f));
            if(!started) {
                started=true; emitted=false; startX=px=x; startY=py=y; previousDiameter=diameter; distanceToDab=0f;
                return;
            }
            if(!emitted) {
                float fromStart=(float)Math.hypot(x-startX,y-startY);
                float minLead=Math.max(4f, previousDiameter*0.25f);
                if(fromStart<minLead) { px=x; py=y; previousDiameter=diameter; return; }
                dirX=(x-startX)/fromStart; dirY=(y-startY)/fromStart;
                dab(startX,startY,previousDiameter,p,dirX,dirY);
                emitted=true;
                float travel=Math.max(1f,previousDiameter*spacingFactor);
                while(travel<=fromStart) {
                    float t=travel/fromStart, size=previousDiameter+(diameter-previousDiameter)*t;
                    dab(startX+(x-startX)*t,startY+(y-startY)*t,size,p,dirX,dirY);
                    travel+=Math.max(1f,size*spacingFactor);
                }
                distanceToDab=travel-fromStart;
                px=x; py=y; previousDiameter=diameter;
                return;
            }
            float distance=(float)Math.hypot(x-px,y-py);
            if(distance>0.25f) {
                float ux=(x-px)/distance, uy=(y-py)/distance;
                float sx=dirX*0.35f+ux*0.65f, sy=dirY*0.35f+uy*0.65f;
                float sl=(float)Math.hypot(sx,sy);
                if(sl>1e-4f) { dirX=sx/sl; dirY=sy/sl; }
                float travel=distanceToDab;
                while(travel<=distance) {
                    float t=travel/distance, size=previousDiameter+(diameter-previousDiameter)*t;
                    dab(px+(x-px)*t,py+(y-py)*t,size,p,dirX,dirY);
                    travel+=Math.max(1f,size*spacingFactor);
                }
                distanceToDab=travel-distance;
            }
            px=x; py=y; previousDiameter=diameter;
            return;
        }
        if(settings.tool==ToolSettings.Tool.ERASER || settings.tool==ToolSettings.Tool.SOFTEN || settings.tool==ToolSettings.Tool.AIRBRUSH) {
            float spacingFactor = settings.tool==ToolSettings.Tool.AIRBRUSH && settings.spacing>0
                    ? (0.12f + 2.38f * (settings.spacing / 100f)) : 0.12f;
            float spacing=Math.max(.5f,diameter*spacingFactor);
            if(!started) {
                started=true;dab(x,y,diameter,p,0,0);distanceToDab=spacing;
            } else {
                float distance=(float)Math.hypot(x-px,y-py),travel=distanceToDab;
                while(travel<=distance && distance>0) {
                    float t=travel/distance,size=previousDiameter+(diameter-previousDiameter)*t;
                    dab(px+(x-px)*t,py+(y-py)*t,size,p,(x-px)/distance,(y-py)/distance);
                    travel+=Math.max(.5f,size*spacingFactor);
                }
                distanceToDab=travel-distance;
            }
            px=x;py=y;previousDiameter=diameter;return;
        }
        if(!started) { px=x;py=y;previousDiameter=diameter;started=true; }
        float spacing=Math.max(.5f,Math.min(minor,previousDiameter)*.2f);
        int steps=Math.max(1,(int)Math.ceil(Math.hypot(x-px,y-py)/spacing));
        for(int i=1;i<=steps;i++) {
            float t=(float)i/steps,cx=px+(x-px)*t,cy=py+(y-py)*t;
            float size=previousDiameter+(diameter-previousDiameter)*t;
            ToneDabs.pencil(document,cx,cy,size,Math.min(size,minor),angle,pencilPressure,gray,settings.hardness,settings.grain,erasing,tiltPencil);
        }
        px=x;py=y;previousDiameter=diameter;
    }
    private void dab(float x,float y,float diameter,float pressure,float dx,float dy) {
        if(settings.tool==ToolSettings.Tool.ERASER) ToneDabs.erase(document,x,y,diameter/2,settings.softness,pressure);
        // Flow 50% matches the eraser's strength.
        else if(settings.tool==ToolSettings.Tool.AIRBRUSH) {
            if (settings.pattern != ToolSettings.Pattern.NONE) {
                int idx = dabIndex++;
                int tone = erasing ? ToneDocument.ERASE : gray;
                float flow = settings.strength / 100f;
                float baseAngle = (float)Math.atan2(dy, dx);
                if (settings.pattern == ToolSettings.Pattern.CROSS_HATCH_1) {
                    float side = (idx & 1) == 0 ? 1f : -1f;
                    float jitter = (unitHash(idx, 0, 0x4b1d) - 0.5f) * (float)Math.toRadians(24.0);
                    float angle = baseAngle + side * (float)Math.toRadians(52.0) + jitter;
                    ToneDabs.crossHatch1(document, x, y, diameter, angle, flow, tone, idx);
                } else {
                    float jitter = (unitHash(idx, 1, 0x7c31) - 0.5f) * (float)Math.toRadians(4.0);
                    ToneDabs.crossHatch2(document, x, y, diameter, baseAngle + jitter, flow, tone, idx);
                }
            } else if (settings.scatter > 0) {
                float sc = settings.scatter / 100f;
                int count = sc >= 0.65f ? 3 : sc >= 0.30f ? 2 : 1;
                int baseIdx = dabIndex++;
                float flow = settings.strength / 50f;
                int tone = erasing ? ToneDocument.ERASE : gray;
                for (int sub = 0; sub < count; sub++) {
                    float a = unitHash(baseIdx, sub, 0x1357) * (float)(Math.PI * 2.0);
                    float u = unitHash(baseIdx, sub, 0x2468);
                    float v = unitHash(baseIdx, sub, 0x369c);
                    float r = diameter * sc * (0.25f + 1.35f * u);
                    float d = Math.max(1.5f, diameter * (1f - 0.65f * sc) * (0.45f + 0.90f * v));
                    ToneDabs.soft(document, x + (float)Math.cos(a) * r, y + (float)Math.sin(a) * r, d / 2f, settings.softness, pressure, flow, tone);
                }
            } else {
                ToneDabs.soft(document,x,y,diameter/2,settings.softness,pressure,settings.strength/50f,erasing?ToneDocument.ERASE:gray);
            }
        }
        else neighborhood=ToneDabs.soften(document,x,y,diameter/2,dx,dy,settings.strength,pressure,neighborhood);
    }
    private static float unitHash(int a, int b, int seed) {
        int h = a * 0x1f123bb5 + b * 0x05491333 + seed * 0x27d4eb2d;
        h ^= h >>> 16; h *= 0x45d9f3b; h ^= h >>> 16;
        return (h & 65535) / 65535f;
    }
    @Override public boolean finish() {
        if (settings.tool == ToolSettings.Tool.AIRBRUSH && settings.pattern != ToolSettings.Pattern.NONE
                && started && !emitted) {
            float dx = px - startX, dy = py - startY;
            float dist = (float)Math.hypot(dx, dy);
            dab(startX, startY, previousDiameter, 0.5f, dist > 0.5f ? dx / dist : 1f, dist > 0.5f ? dy / dist : 0f);
            emitted = true;
        }
        return document.finish();
    }
}
