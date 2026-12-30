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
    private float cutOutPhase;
    private float tubeRingPhase;
    private float ribbonNx = 0.5736f, ribbonNy = 0.8192f;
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
    static float tiltPencilDiameter(ToolSettings settings, float tx, float ty) {
        float tiltFactor = settings.tilt ? BrushDirection.pencilTilt(tx, ty) : 0f;
        return settings.minimum + (settings.maximum - settings.minimum) * tiltFactor;
    }
    @Override public void sample(float x,float y,float pressure,float tx,float ty) {
        if(!Float.isFinite(x)||!Float.isFinite(y)||!Float.isFinite(pressure)) return;
        x=Math.max(-128,Math.min(document.width+128,x)); y=Math.max(-128,Math.min(document.height+128,y));
        float p=Math.max(0,Math.min(1,(pressure-.05f)/.40f));
        float pencilPressure = p;
        float tiltFade = 0f;
        float diameter=settings.diameter(pressure), minor=diameter,angle=0;
        if(settings.tool==ToolSettings.Tool.PENCIL) {
            if (tiltPencil) {
                float tiltFactor = settings.tilt ? BrushDirection.pencilTilt(tx, ty) : 0f;
                diameter = settings.minimum + (settings.maximum - settings.minimum) * tiltFactor;
                minor = settings.minimum + (diameter - settings.minimum) * .22f;
                pencilPressure = Math.max(0f, Math.min(1f, (pressure - .04f) / .56f));
                tiltFade = tiltFactor * (settings.strength / 100f);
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
            if (settings.pattern == ToolSettings.Pattern.DOODLE_DOTS) {
                sampleDoodleDots(x, y, diameter, p);
                return;
            }
            if (settings.pattern == ToolSettings.Pattern.CUT_OUT) {
                sampleCutOut(x, y, diameter, p);
                return;
            }
            if (settings.pattern == ToolSettings.Pattern.RIBBON) {
                sampleRibbon(x, y, diameter, tx, ty);
                return;
            }
            if (settings.pattern == ToolSettings.Pattern.GRID) {
                sampleGrid(x, y, diameter, p);
                return;
            }
            if (settings.pattern == ToolSettings.Pattern.TUBE) {
                sampleTube(x, y, diameter);
                return;
            }
            if (settings.pattern == ToolSettings.Pattern.DASH_45) {
                sampleDash45(x, y, diameter, p);
                return;
            }
            if (settings.pattern == ToolSettings.Pattern.DENIMITE) {
                sampleDenimite(x, y, diameter, p);
                return;
            }
            if (settings.pattern == ToolSettings.Pattern.TONE_SHADER) {
                sampleToneShader(x, y, diameter, p);
                return;
            }
            if (settings.pattern == ToolSettings.Pattern.TEXTURE) {
                sampleTextureBrush(x, y, diameter, p);
                return;
            }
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
            ToneDabs.pencil(document,cx,cy,size,Math.min(size,minor),angle,pencilPressure,gray,settings.hardness,settings.grain,erasing,tiltPencil ? settings.pressureResponse : -1, tiltFade,
                    settings.texture, settings.textureScale, settings.textureStrength, settings.textureInvert);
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
                    ToneDabs.soft(document, x + (float)Math.cos(a) * r, y + (float)Math.sin(a) * r, d / 2f, settings.softness, pressure, flow, tone,
                            settings.texture, settings.textureScale, settings.textureStrength, settings.textureInvert);
                }
            } else {
                ToneDabs.soft(document,x,y,diameter/2,settings.softness,pressure,settings.strength/50f,erasing?ToneDocument.ERASE:gray,
                        settings.texture, settings.textureScale, settings.textureStrength, settings.textureInvert);
            }
        }
        else neighborhood=ToneDabs.soften(document,x,y,diameter/2,dx,dy,settings.strength,pressure,neighborhood);
    }
    private static float unitHash(int a, int b, int seed) {
        int h = a * 0x1f123bb5 + b * 0x05491333 + seed * 0x27d4eb2d;
        h ^= h >>> 16; h *= 0x45d9f3b; h ^= h >>> 16;
        return (h & 65535) / 65535f;
    }
    private void sampleDoodleDots(float x, float y, float diameter, float pressure) {
        float spacingFactor = 0.95f + 2.20f * (settings.spacing / 100f);
        if (!started) {
            started = true;
            emitted = true;
            startX = px = x;
            startY = py = y;
            previousDiameter = diameter;
            stampDoodleDot(x, y, diameter, 1f, 0f);
            distanceToDab = Math.max(1f, diameter * spacingFactor);
            return;
        }
        float distance = (float)Math.hypot(x - px, y - py);
        if (distance > 0.25f) {
            float ux = (x - px) / distance, uy = (y - py) / distance;
            float sx = dirX * 0.35f + ux * 0.65f, sy = dirY * 0.35f + uy * 0.65f;
            float sl = (float)Math.hypot(sx, sy);
            if (sl > 1e-4f) { dirX = sx / sl; dirY = sy / sl; }
            float travel = distanceToDab;
            while (travel <= distance) {
                float t = travel / distance;
                float size = previousDiameter + (diameter - previousDiameter) * t;
                stampDoodleDot(px + (x - px) * t, py + (y - py) * t, size, dirX, dirY);
                travel += Math.max(1f, size * spacingFactor);
            }
            distanceToDab = travel - distance;
        }
        px = x; py = y; previousDiameter = diameter;
    }

    private void stampDoodleDot(float x, float y, float diameter, float dx, float dy) {
        int idx = dabIndex++;
        int tone = erasing ? ToneDocument.ERASE : gray;
        float flow = settings.strength / 100f;
        float irr = settings.scatter / 100f;
        float nx = -dy, ny = dx;
        float latJitter = (unitHash(idx, 2, 0x51a7) - 0.5f) * diameter * 0.42f * irr;
        float alongJitter = (unitHash(idx, 3, 0x62b9) - 0.5f) * diameter * 0.24f * irr;
        float angle = (float)Math.atan2(dy, dx);
        ToneDabs.doodleDot(document,
                x + nx * latJitter + dx * alongJitter,
                y + ny * latJitter + dy * alongJitter,
                diameter, angle, flow, tone, settings.patternStyle, settings.scatter, idx);
    }

    private void sampleCutOut(float x, float y, float diameter, float pressure) {
        int tone = erasing ? ToneDocument.ERASE : gray;
        float flow = settings.strength / 100f;
        if (!started) {
            started = true;
            emitted = true;
            startX = px = x;
            startY = py = y;
            previousDiameter = diameter;
            cutOutPhase = 0f;
            ToneDabs.solidDot(document, x, y, diameter * 0.5f, flow, tone);
            return;
        }
        float distance = (float)Math.hypot(x - px, y - py);
        if (distance <= 0.1f) {
            px = x; py = y; previousDiameter = diameter;
            return;
        }
        float step = Math.max(0.5f, Math.min(diameter, previousDiameter) * 0.22f);
        int steps = Math.max(1, (int)Math.ceil(distance / step));
        float stepDist = distance / steps;
        for (int i = 1; i <= steps; i++) {
            float t = (float)i / steps;
            float cx = px + (x - px) * t;
            float cy = py + (y - py) * t;
            float size = previousDiameter + (diameter - previousDiameter) * t;
            cutOutPhase += stepDist;
            if (isCutOutInkOn(cutOutPhase, size, settings.patternStyle, settings.spacing)) {
                ToneDabs.solidDot(document, cx, cy, size * 0.5f, flow, tone);
            }
        }
        px = x; py = y; previousDiameter = diameter;
    }

    static boolean isCutOutInkOn(float arcDistance, float diameter, int style, int spacingPct) {
        float d = Math.max(2f, diameter);
        float gapScale = 0.45f + 1.55f * (spacingPct / 100f);
        float[] pattern;
        switch (style) {
            case 1: pattern = new float[]{1.6f * d, 1.8f * d * gapScale}; break;
            case 2: pattern = new float[]{5.6f * d, 2.6f * d * gapScale}; break;
            case 3: pattern = new float[]{3.4f * d, 1.8f * d * gapScale, 0.2f * d, 1.8f * d * gapScale}; break;
            case 4: pattern = new float[]{3.4f * d, 1.7f * d * gapScale, 0.2f * d, 1.5f * d * gapScale, 0.2f * d, 1.7f * d * gapScale}; break;
            case 5: pattern = new float[]{0.2f * d, 2.0f * d * gapScale}; break;
            default: pattern = new float[]{3.2f * d, 2.2f * d * gapScale}; break;
        }
        float cycle = 0f;
        for (float seg : pattern) cycle += seg;
        if (cycle <= 0.001f) return true;
        float pos = arcDistance % cycle;
        if (pos < 0f) pos += cycle;
        float acc = 0f;
        for (int i = 0; i < pattern.length; i++) {
            acc += pattern[i];
            if (pos <= acc) return (i & 1) == 0;
        }
        return true;
    }

    private void sampleRibbon(float x, float y, float diameter, float tx, float ty) {
        float rad = (float)Math.toRadians(settings.angle);
        float nx = (float)Math.cos(rad), ny = (float)Math.sin(rad);
        if (settings.tilt && Float.isFinite(tx) && Float.isFinite(ty) && Math.abs(tx) <= 90 && Math.abs(ty) <= 90) {
            float txr = (float)Math.tan(Math.toRadians(tx));
            float tyr = (float)Math.tan(Math.toRadians(ty));
            float len = (float)Math.hypot(txr, tyr);
            if (len > 0.08f) {
                nx = txr / len;
                ny = tyr / len;
            } else if (started) {
                nx = ribbonNx;
                ny = ribbonNy;
            }
        }
        if (!started) {
            started = true;
            emitted = false;
            startX = px = x;
            startY = py = y;
            previousDiameter = diameter;
            ribbonNx = nx;
            ribbonNy = ny;
            return;
        }
        float dist = (float)Math.hypot(x - px, y - py);
        if (dist < 0.75f) return;
        int tone = erasing ? ToneDocument.ERASE : gray;
        float flow = settings.strength / 100f;
        ribbonNx = nx;
        ribbonNy = ny;
        ToneDabs.ribbonSegment(document, px, py, previousDiameter, x, y, diameter,
                nx, ny, flow, tone, settings.patternStyle);
        emitted = true;
        px = x; py = y; previousDiameter = diameter;
    }

    private void sampleGrid(float x, float y, float diameter, float pressure) {
        float spacingFactor = 0.18f;
        int tone = erasing ? ToneDocument.ERASE : gray;
        float flow = settings.strength / 100f;
        if (!started) {
            started = true;
            emitted = true;
            startX = px = x;
            startY = py = y;
            previousDiameter = diameter;
            ToneDabs.gridDab(document, x, y, diameter * 0.5f, settings.softness, pressure,
                    flow, tone, settings.patternStyle, settings.spacing, settings.grain, settings.angle);
            distanceToDab = Math.max(1f, diameter * spacingFactor);
            return;
        }
        float distance = (float)Math.hypot(x - px, y - py);
        if (distance > 0.25f) {
            float travel = distanceToDab;
            while (travel <= distance) {
                float t = travel / distance;
                float size = previousDiameter + (diameter - previousDiameter) * t;
                ToneDabs.gridDab(document, px + (x - px) * t, py + (y - py) * t,
                        size * 0.5f, settings.softness, pressure, flow, tone,
                        settings.patternStyle, settings.spacing, settings.grain, settings.angle);
                travel += Math.max(1f, size * spacingFactor);
            }
            distanceToDab = travel - distance;
        }
        px = x; py = y; previousDiameter = diameter;
    }

    private void sampleTube(float x, float y, float diameter) {
        float spacingFactor = 0.08f;
        int tone = erasing ? ToneDocument.ERASE : gray;
        float flow = settings.strength / 100f;
        int style = Math.min(settings.grain, ToolSettings.TUBE_STYLES.length - 1);
        if (!started) {
            started = true;
            emitted = true;
            startX = px = x;
            startY = py = y;
            previousDiameter = diameter;
            tubeRingPhase = 0f;
            ToneDabs.tubeDab(document, x, y, diameter, 0f, flow, tone,
                    settings.patternStyle, style, settings.angle, true);
            distanceToDab = Math.max(0.8f, diameter * spacingFactor);
            return;
        }
        float distance = (float)Math.hypot(x - px, y - py);
        if (distance > 0.25f) {
            float ux = (x - px) / distance, uy = (y - py) / distance;
            float sx = dirX * 0.35f + ux * 0.65f, sy = dirY * 0.35f + uy * 0.65f;
            float sl = (float)Math.hypot(sx, sy);
            if (sl > 1e-4f) { dirX = sx / sl; dirY = sy / sl; }
            float strokeAngle = (float)Math.atan2(dirY, dirX);
            float travel = distanceToDab;
            while (travel <= distance) {
                float t = travel / distance;
                float size = previousDiameter + (diameter - previousDiameter) * t;
                float step = Math.max(0.8f, size * spacingFactor);
                tubeRingPhase += step;
                float ringInterval = Math.max(8f, size * 0.55f);
                boolean ring = false;
                if (tubeRingPhase >= ringInterval) {
                    tubeRingPhase -= ringInterval;
                    ring = true;
                }
                ToneDabs.tubeDab(document, px + (x - px) * t, py + (y - py) * t,
                        size, strokeAngle, flow, tone, settings.patternStyle, style, settings.angle, ring);
                travel += step;
            }
            distanceToDab = travel - distance;
        }
        px = x; py = y; previousDiameter = diameter;
    }

    private void sampleDash45(float x, float y, float diameter, float pressure) {
        float spacingFactor = 0.22f;
        int tone = erasing ? ToneDocument.ERASE : gray;
        float flow = settings.strength / 100f;
        if (!started) {
            started = true;
            emitted = true;
            startX = px = x;
            startY = py = y;
            previousDiameter = diameter;
            ToneDabs.dash45Dab(document, x, y, diameter * 0.5f, settings.softness, pressure,
                    flow, tone, settings.spacing, settings.grain, settings.angle);
            distanceToDab = Math.max(1f, diameter * spacingFactor);
            return;
        }
        float distance = (float) Math.hypot(x - px, y - py);
        if (distance > 0.25f) {
            float travel = distanceToDab;
            while (travel <= distance) {
                float t = travel / distance;
                float size = previousDiameter + (diameter - previousDiameter) * t;
                ToneDabs.dash45Dab(document, px + (x - px) * t, py + (y - py) * t,
                        size * 0.5f, settings.softness, pressure, flow, tone,
                        settings.spacing, settings.grain, settings.angle);
                travel += Math.max(1f, size * spacingFactor);
            }
            distanceToDab = travel - distance;
        }
        px = x; py = y; previousDiameter = diameter;
    }

    private void sampleDenimite(float x, float y, float diameter, float pressure) {
        float spacingFactor = 0.22f;
        int tone = erasing ? ToneDocument.ERASE : gray;
        float flow = settings.strength / 100f;
        if (!started) {
            started = true;
            emitted = true;
            startX = px = x;
            startY = py = y;
            previousDiameter = diameter;
            ToneDabs.denimiteDab(document, x, y, diameter * 0.5f, settings.softness, pressure,
                    flow, tone, settings.spacing, settings.grain);
            distanceToDab = Math.max(1f, diameter * spacingFactor);
            return;
        }
        float distance = (float) Math.hypot(x - px, y - py);
        if (distance > 0.25f) {
            float travel = distanceToDab;
            while (travel <= distance) {
                float t = travel / distance;
                float size = previousDiameter + (diameter - previousDiameter) * t;
                ToneDabs.denimiteDab(document, px + (x - px) * t, py + (y - py) * t,
                        size * 0.5f, settings.softness, pressure, flow, tone,
                        settings.spacing, settings.grain);
                travel += Math.max(1f, size * spacingFactor);
            }
            distanceToDab = travel - distance;
        }
        px = x; py = y; previousDiameter = diameter;
    }

    private void sampleToneShader(float x, float y, float diameter, float pressure) {
        float spacingFactor = 0.14f;
        int tone = erasing ? ToneDocument.ERASE : gray;
        float flow = settings.strength / 50f;
        if (!started) {
            started = true;
            emitted = true;
            startX = px = x;
            startY = py = y;
            previousDiameter = diameter;
            ToneDabs.toneShaderDab(document, x, y, diameter * 0.5f, settings.softness, pressure,
                    flow, tone, settings.texture, settings.textureScale, settings.textureStrength, settings.textureInvert);
            distanceToDab = Math.max(1f, diameter * spacingFactor);
            return;
        }
        float distance = (float) Math.hypot(x - px, y - py);
        if (distance > 0.25f) {
            float travel = distanceToDab;
            while (travel <= distance) {
                float t = travel / distance;
                float size = previousDiameter + (diameter - previousDiameter) * t;
                ToneDabs.toneShaderDab(document, px + (x - px) * t, py + (y - py) * t,
                        size * 0.5f, settings.softness, pressure, flow, tone,
                        settings.texture, settings.textureScale, settings.textureStrength, settings.textureInvert);
                travel += Math.max(1f, size * spacingFactor);
            }
            distanceToDab = travel - distance;
        }
        px = x; py = y; previousDiameter = diameter;
    }

    private void sampleTextureBrush(float x, float y, float diameter, float pressure) {
        float spacingFactor = 0.18f;
        int tone = erasing ? ToneDocument.ERASE : gray;
        float flow = settings.strength / 100f;
        if (!started) {
            started = true;
            emitted = true;
            startX = px = x;
            startY = py = y;
            previousDiameter = diameter;
            ToneDabs.textureDab(document, x, y, diameter * 0.5f, settings.softness, pressure,
                    flow, tone, settings.texture, settings.textureScale, settings.textureStrength,
                    settings.textureInvert, settings.angle);
            distanceToDab = Math.max(1f, diameter * spacingFactor);
            return;
        }
        float distance = (float) Math.hypot(x - px, y - py);
        if (distance > 0.25f) {
            float travel = distanceToDab;
            while (travel <= distance) {
                float t = travel / distance;
                float size = previousDiameter + (diameter - previousDiameter) * t;
                ToneDabs.textureDab(document, px + (x - px) * t, py + (y - py) * t,
                        size * 0.5f, settings.softness, pressure, flow, tone,
                        settings.texture, settings.textureScale, settings.textureStrength,
                        settings.textureInvert, settings.angle);
                travel += Math.max(1f, size * spacingFactor);
            }
            distanceToDab = travel - distance;
        }
        px = x; py = y; previousDiameter = diameter;
    }

    @Override public boolean finish() {
        if (settings.tool == ToolSettings.Tool.AIRBRUSH && settings.pattern != ToolSettings.Pattern.NONE
                && started && !emitted) {
            if (settings.pattern == ToolSettings.Pattern.RIBBON) {
                int tone = erasing ? ToneDocument.ERASE : gray;
                float flow = settings.strength / 100f;
                ToneDabs.ribbonSegment(document, startX - 1f, startY, previousDiameter,
                        startX + 1f, startY, previousDiameter,
                        ribbonNx, ribbonNy, flow, tone, settings.patternStyle);
                emitted = true;
            } else {
                float dx = px - startX, dy = py - startY;
                float dist = (float)Math.hypot(dx, dy);
                dab(startX, startY, previousDiameter, 0.5f, dist > 0.5f ? dx / dist : 1f, dist > 0.5f ? dy / dist : 0f);
                emitted = true;
            }
        }
        return document.finish();
    }
}
