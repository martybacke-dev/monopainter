package io.github.mpdairy.monopaint;

/** Logical pixel operations, independent of display dithering. */
final class ToneDabs {
    static void softErase(ToneDocument doc, float cx, float cy, float radius) {
        erase(doc,cx,cy,radius,100,1);
    }
    static void erase(ToneDocument doc, float cx, float cy, float radius, int softness, float pressure) {
        soft(doc,cx,cy,radius,softness,pressure,1,ToneDocument.ERASE);
    }
    /**
     * A round dab that fades toward its edge over {@code softness}%. It erases when {@code gray}
     * is {@link ToneDocument#ERASE}, otherwise sprays {@code gray}; {@code flow} scales its strength.
     */
    static void soft(ToneDocument doc, float cx, float cy, float radius, int softness, float pressure, float flow, int gray) {
        soft(doc, cx, cy, radius, softness, pressure, flow, gray,
                TextureLibrary.Texture.NONE, TextureLibrary.DEFAULT_SCALE, TextureLibrary.DEFAULT_STRENGTH, false);
    }
    static void soft(ToneDocument doc, float cx, float cy, float radius, int softness, float pressure, float flow, int gray,
                     TextureLibrary.Texture brushTex, int texScale, int texStrength, boolean texInvert) {
        int l = Math.max(0,(int)Math.floor(cx-radius)), t = Math.max(0,(int)Math.floor(cy-radius));
        int r = Math.min(doc.width,(int)Math.ceil(cx+radius)), b = Math.min(doc.height,(int)Math.ceil(cy+radius));
        PaperTexture.Config texture = doc.isMaskingTarget() ? PaperTexture.Config.NONE : doc.paperTexture();
        boolean textured = texture.isActive();
        boolean hasBrushTex = !doc.isMaskingTarget() && brushTex != null && brushTex != TextureLibrary.Texture.NONE && texStrength > 0;
        for (int y=t;y<b;y++) for (int x=l;x<r;x++) {
            float q = ((x+.5f-cx)*(x+.5f-cx)+(y+.5f-cy)*(y+.5f-cy))/(radius*radius);
            if (q >= 1) continue;
            float contact = textured ? texture.contact(x, y, pressure) : 1f;
            if (hasBrushTex) {
                float tv = TextureLibrary.sample(brushTex, x + 0.5f, y + 0.5f, texScale, texInvert);
                contact *= TextureLibrary.applyStrength(tv, texStrength);
            }
            if (contact <= .001f) continue;
            if (softness == 0 && gray == ToneDocument.ERASE) { doc.eraseTone(x,y,contact); continue; }
            float feather = Math.max(.01f, softness/100f);
            float edge = Math.min(1,(1-q)/feather);
            float alpha = Math.min(1, (.08f + .20f*pressure) * edge * edge * flow * contact);
            if (alpha <= .001f) continue;
            if (gray == ToneDocument.ERASE) doc.eraseTone(x,y,alpha);
            else doc.sprayTone(x,y,gray,alpha);
        }
    }
    static void soften(ToneDocument doc, float cx, float cy, float radius) {
        soften(doc,cx,cy,radius,new int[0]);
    }
    static int[] soften(ToneDocument doc, float cx, float cy, float radius, int[] sum) {
        return soften(doc,cx,cy,radius,0,0,sum);
    }
    static int[] soften(ToneDocument doc, float cx, float cy, float radius, float dx, float dy, int[] sum) {
        return soften(doc,cx,cy,radius,dx,dy,100,sum);
    }
    static int[] soften(ToneDocument doc, float cx, float cy, float radius, float dx, float dy, int strength, int[] sum) {
        return soften(doc, cx, cy, radius, dx, dy, strength, 0.5f, sum);
    }
    static int[] soften(ToneDocument doc, float cx, float cy, float radius, float dx, float dy, int strength, float pressure, int[] sum) {
        if(strength<0||strength>100)throw new IllegalArgumentException("Invalid blending strength");
        if(strength==0)return sum;
        int l=Math.max(0,(int)Math.floor(cx-radius)), t=Math.max(0,(int)Math.floor(cy-radius));
        int r=Math.min(doc.width,(int)Math.ceil(cx+radius)), b=Math.min(doc.height,(int)Math.ceil(cy+radius));
        if (r<=l || b<=t) return sum;
        int reach=Math.max(2,Math.min(8,Math.round(radius*.2f)));
        int dragX=Math.round(dx*radius*.25f),dragY=Math.round(dy*radius*.25f);
        int sl=Math.max(0,l-reach-Math.abs(dragX)), st=Math.max(0,t-reach-Math.abs(dragY));
        int sr=Math.min(doc.width,r+reach+Math.abs(dragX)), sb=Math.min(doc.height,b+reach+Math.abs(dragY));
        int stride=sr-sl+1;
        int count=stride*(sb-st+1);
        if(sum.length<count) sum=new int[count]; else java.util.Arrays.fill(sum,0,count,0);
        // Build the summed neighborhood before writing any destination pixel.
        for (int y=st;y<sb;y++) {
            int row=0;
            for (int x=sl;x<sr;x++) {
                row+=doc.tone(x,y);
                sum[(y-st+1)*stride+x-sl+1]=sum[(y-st)*stride+x-sl+1]+row;
            }
        }
        PaperTexture.Config texture = doc.isMaskingTarget() ? PaperTexture.Config.NONE : doc.paperTexture();
        boolean textured = texture.isActive();
        for (int y=t;y<b;y++) for (int x=l;x<r;x++) {
            float q=((x+.5f-cx)*(x+.5f-cx)+(y+.5f-cy)*(y+.5f-cy))/(radius*radius);
            if (q>=1) continue;
            float contact = textured ? texture.contact(x, y, pressure) : 1f;
            if (contact <= .001f) continue;
            int x0=Math.max(sl,x-reach)-sl,y0=Math.max(st,y-reach)-st,x1=Math.min(sr,x+reach+1)-sl,y1=Math.min(sb,y+reach+1)-st;
            float mean=(sum[y1*stride+x1]-sum[y0*stride+x1]-sum[y1*stride+x0]+sum[y0*stride+x0])/(float)((x1-x0)*(y1-y0));
            if(dragX!=0||dragY!=0) {
                // Blend mostly from behind the moving paper tip, carrying tones forward.
                // Clamp the source center at paper edges; never sample outside the page.
                int sx=Math.max(0,Math.min(doc.width-1,x-dragX)),sy=Math.max(0,Math.min(doc.height-1,y-dragY));
                x0=Math.max(sl,sx-reach)-sl;y0=Math.max(st,sy-reach)-st;
                x1=Math.min(sr,sx+reach+1)-sl;y1=Math.min(sb,sy+reach+1)-st;
                float carried=(sum[y1*stride+x1]-sum[y0*stride+x1]-sum[y1*stride+x0]+sum[y0*stride+x0])/(float)((x1-x0)*(y1-y0));
                mean=.2f*mean+.8f*carried;
            }
            int old=doc.tone(x,y);
            doc.setTone(x,y,Math.round(old+(mean-old)*(.7f*strength/100f)*(1-q)*(1-q)*contact));
        }
        return sum;
    }
    static void pencil(ToneDocument doc, float cx, float cy, float major, float minor, float angle, float pressure, int gray) {
        pencil(doc,cx,cy,major,minor,angle,pressure,gray,40);
    }
    static void pencil(ToneDocument doc, float cx, float cy, float major, float minor, float angle, float pressure, int gray, int hardness) {
        pencil(doc,cx,cy,major,minor,angle,pressure,gray,hardness,false);
    }
    static void pencil(ToneDocument doc, float cx, float cy, float major, float minor, float angle, float pressure, int gray, int hardness, boolean erasing) {
        pencil(doc, cx, cy, major, minor, angle, pressure, gray, hardness, 0, erasing);
    }
    static void pencil(ToneDocument doc, float cx, float cy, float major, float minor, float angle, float pressure, int gray, int hardness, int grainSize, boolean erasing) {
        pencil(doc, cx, cy, major, minor, angle, pressure, gray, hardness, grainSize, erasing, -1, 0f);
    }
    static void pencil(ToneDocument doc, float cx, float cy, float major, float minor, float angle, float pressure, int gray, int hardness, int grainSize, boolean erasing, int pressureSensitivity, float tiltFade) {
        pencil(doc, cx, cy, major, minor, angle, pressure, gray, hardness, grainSize, erasing, pressureSensitivity, tiltFade,
                TextureLibrary.Texture.NONE, TextureLibrary.DEFAULT_SCALE, TextureLibrary.DEFAULT_STRENGTH, false);
    }
    static void pencil(ToneDocument doc, float cx, float cy, float major, float minor, float angle, float pressure, int gray, int hardness, int grainSize, boolean erasing, int pressureSensitivity, float tiltFade,
                       TextureLibrary.Texture brushTex, int texScale, int texStrength, boolean texInvert) {
        float cs=(float)Math.cos(angle), sn=(float)Math.sin(angle), radius=major/2;
        int l=Math.max(0,(int)Math.floor(cx-radius)),t=Math.max(0,(int)Math.floor(cy-radius));
        int r=Math.min(doc.width,(int)Math.ceil(cx+radius)),b=Math.min(doc.height,(int)Math.ceil(cy+radius));
        PaperTexture.Config texture = doc.isMaskingTarget() ? PaperTexture.Config.NONE : doc.paperTexture();
        boolean textured = texture.isActive();
        boolean hasBrushTex = !doc.isMaskingTarget() && brushTex != null && brushTex != TextureLibrary.Texture.NONE && texStrength > 0;
        float g = Math.max(0f, Math.min(1f, grainSize / 100f));
        int cell = 2 + Math.min(2, grainSize / 34);
        float edgeScale = 4f - 2.5f * g;
        float pressureAlpha;
        if (pressureSensitivity >= 0) {
            float fade = Math.max(0f, Math.min(1f, tiltFade));
            float effectiveP = Math.max(0f, Math.min(1f, pressure)) * (1f - 0.85f * fade);
            float depositScale = 1f - 0.90f * fade;
            float sens = Math.max(0f, Math.min(1f, pressureSensitivity / 100f));
            float oneMinus = 1f - sens;
            float floor = 0.02f + 0.63f * oneMinus * oneMinus * oneMinus;
            float ceiling = 0.65f + 0.35f * Math.min(1f, sens * 2f);
            float gamma = 0.8f + 1.4f * sens;
            float curved = (float) Math.pow(effectiveP, gamma);
            pressureAlpha = (floor + (ceiling - floor) * curved) * depositScale;
        } else {
            pressureAlpha = .18f + .82f * pressure;
        }
        for (int y=t;y<b;y++) for (int x=l;x<r;x++) {
            float dx=x+.5f-cx,dy=y+.5f-cy,u=(dx*cs+dy*sn)/(major/2),v=(-dx*sn+dy*cs)/(minor/2);
            float q=u*u+v*v; if(q>=1) continue;
            int hash=x*0x1f123bb5+y*0x05491333; hash^=hash>>>16; hash*=0x45d9f3b; hash^=hash>>>16;
            float grain=(hash&65535)/65535f;
            if (g > 0f) {
                int gx = Math.floorDiv(x, cell), gy = Math.floorDiv(y, cell);
                int gh = gx * 0x27d4eb2d + gy * 0x165667b1; gh ^= gh >>> 15; gh *= 0x85ebca6b; gh ^= gh >>> 13;
                float coarse = (gh & 65535) / 65535f;
                // Emphasize powdery clump contrast so charcoal and chalk read clearly on 8x8 dither.
                coarse = coarse * coarse * (3f - 2f * coarse);
                grain = grain * (1f - 0.78f * g) + coarse * (0.78f * g);
            }
            float contact = 1f;
            if (textured) {
                // Blend surface height into the paper tooth so pencil shading follows the chosen surface.
                float s = texture.strength / 100f;
                grain = grain * (1f - 0.75f * s) + texture.height(x, y) * (0.75f * s);
                contact = texture.contact(x, y, pressure);
            }
            if (hasBrushTex) {
                float tv = TextureLibrary.sample(brushTex, x + 0.5f, y + 0.5f, texScale, texInvert);
                contact *= TextureLibrary.applyStrength(tv, texStrength);
                if (contact <= 0.001f) continue;
            }
            float hard=hardness/100f;
            // Paper tooth takes less graphite but never none, and its valleys never fill to full darkness,
            // so layered strokes settle into gray texture rather than black beside white.
            float tooth=(.04f+.24f*hard)+.26f*g,bite=grain<tooth?.3f*(1f-.5f*g)*grain/tooth:.3f+.7f*(grain-tooth)/(1-tooth);
            float alpha=pressureAlpha*(1-.78f*hard)*(.65f-.4f*hard+(.35f+.4f*hard)*bite)*Math.min(1,(1-q)*edgeScale)*contact;
            if(erasing) doc.eraseFromBase(x,y,alpha);
            else doc.pencilTone(x,y,gray,alpha,.25f+.75f*bite);
        }
    }
    /**
     * Stamps a diagonal bundle of 6 thin tapered hatch lines scaled to {@code diameter}.
     * Alternating {@code angle} between successive stamps creates a woven crosshatch band.
     */
    static void crossHatch1(ToneDocument doc, float cx, float cy, float diameter, float angle, float flow, int gray, int seed) {
        int lines = 6;
        float halfSpan = diameter * 0.48f;
        float spacing = (2f * halfSpan) / (lines - 1);
        float halfWidth = Math.max(0.55f, diameter * 0.022f);
        float baseHalfLen = diameter * 0.56f;
        float cs = (float)Math.cos(angle), sn = (float)Math.sin(angle);
        float nx = -sn, ny = cs;
        for (int k = 0; k < lines; k++) {
            float norm = (k / (float)(lines - 1)) * 2f - 1f;
            float jOff = (hatchHash(seed, k, 1) - 0.5f) * 0.24f * spacing;
            float jShift = (hatchHash(seed, k, 2) - 0.5f) * 0.20f * baseHalfLen;
            float jLen = 0.88f + 0.22f * hatchHash(seed, k, 3) - 0.10f * Math.abs(norm);
            float jAng = (hatchHash(seed, k, 4) - 0.5f) * (float)Math.toRadians(7.0);
            float off = -halfSpan + k * spacing + jOff;
            float lx = cx + nx * off + cs * jShift;
            float ly = cy + ny * off + sn * jShift;
            float la = angle + jAng;
            taperedLine(doc, lx, ly, (float)Math.cos(la), (float)Math.sin(la),
                    Math.max(2f, baseHalfLen * jLen), halfWidth, flow, gray);
        }
    }
    /**
     * Stamps a ribbon of 4 parallel tapered lines aligned with the stroke direction {@code angle}.
     * Line thickness and inter-line spacing both scale proportionally with {@code diameter}.
     */
    static void crossHatch2(ToneDocument doc, float cx, float cy, float diameter, float angle, float flow, int gray, int seed) {
        int lines = 4;
        float halfSpan = diameter * 0.39f;
        float spacing = (2f * halfSpan) / (lines - 1);
        float halfWidth = Math.max(0.65f, diameter * 0.056f);
        float halfLen = Math.max(2.5f, diameter * 0.68f);
        float cs = (float)Math.cos(angle), sn = (float)Math.sin(angle);
        float nx = -sn, ny = cs;
        for (int k = 0; k < lines; k++) {
            float jOff = (hatchHash(seed, k, 5) - 0.5f) * 0.12f * spacing;
            float jShift = (hatchHash(seed, k, 6) - 0.5f) * 0.10f * halfLen;
            float jAng = (hatchHash(seed, k, 7) - 0.5f) * (float)Math.toRadians(3.5);
            float off = -halfSpan + k * spacing + jOff;
            float lx = cx + nx * off + cs * jShift;
            float ly = cy + ny * off + sn * jShift;
            float la = angle + jAng;
            taperedLine(doc, lx, ly, (float)Math.cos(la), (float)Math.sin(la),
                    halfLen, halfWidth, flow, gray);
        }
    }
    /** Draws one rotated, end-tapered line segment using exact per-row span intersection. */
    private static void taperedLine(ToneDocument doc, float cx, float cy, float tx, float ty,
                                    float halfLen, float halfWidth, float flow, int gray) {
        if (flow <= 0.001f || halfLen <= 0.25f) return;
        float nx = -ty, ny = tx;
        float padW = halfWidth + 0.5f;
        float extentY = Math.abs(ty) * halfLen + Math.abs(ny) * padW + 1f;
        int top = Math.max(0, (int)Math.floor(cy - extentY));
        int bottom = Math.min(doc.height, (int)Math.ceil(cy + extentY));
        if (top >= bottom) return;
        PaperTexture.Config texture = doc.isMaskingTarget() ? PaperTexture.Config.NONE : doc.paperTexture();
        boolean textured = texture.isActive();
        for (int y = top; y < bottom; y++) {
            float dy = y + 0.5f - cy;
            float dxMin = -1e9f, dxMax = 1e9f;
            if (Math.abs(tx) > 1e-4f) {
                float a = (-halfLen - dy * ty) / tx, b = (halfLen - dy * ty) / tx;
                dxMin = Math.max(dxMin, Math.min(a, b));
                dxMax = Math.min(dxMax, Math.max(a, b));
            } else if (Math.abs(dy * ty) > halfLen) continue;
            if (Math.abs(nx) > 1e-4f) {
                float a = (-padW - dy * ny) / nx, b = (padW - dy * ny) / nx;
                dxMin = Math.max(dxMin, Math.min(a, b));
                dxMax = Math.min(dxMax, Math.max(a, b));
            } else if (Math.abs(dy * ny) > padW) continue;
            if (dxMin > dxMax) continue;
            int x0 = Math.max(0, (int)Math.floor(cx + dxMin - 0.5f));
            int x1 = Math.min(doc.width, (int)Math.ceil(cx + dxMax + 0.5f));
            for (int x = x0; x < x1; x++) {
                float dx = x + 0.5f - cx;
                float u = dx * tx + dy * ty;
                float au = Math.abs(u);
                if (au >= halfLen) continue;
                float v = dx * nx + dy * ny;
                float taper = Math.min(1f, (1f - au / halfLen) / 0.22f);
                float w = halfWidth * taper;
                float edge = Math.max(0f, Math.min(1f, w + 0.5f - Math.abs(v)));
                if (edge <= 0.001f) continue;
                float contact = textured ? texture.contact(x, y, 0.7f) : 1f;
                float alpha = Math.min(1f, edge * flow * contact);
                if (alpha <= 0.001f) continue;
                if (gray == ToneDocument.ERASE) doc.eraseTone(x, y, alpha);
                else doc.sprayTone(x, y, gray, alpha);
            }
        }
    }
    /**
     * Stamps one crisp decorative dot for the Doodle Dots pattern brush.
     * {@code shape}: 0=Organic, 1=Round, 2=Square, 3=Diamond, 4=Star.
     */
    static void doodleDot(ToneDocument doc, float cx, float cy, float diameter, float strokeAngle,
                          float flow, int gray, int shape, int irregularity, int seed) {
        if (flow <= 0.001f || diameter <= 0.5f) return;
        float irr = Math.max(0f, Math.min(1f, irregularity / 100f));
        float sizeScale = 1f + (hatchHash(seed, 0, 11) - 0.5f) * 0.48f * irr;
        float r = Math.max(0.8f, diameter * 0.5f * sizeScale);

        float ax = 1f, ay = 1f, rot = strokeAngle;
        float wobbleAmp = 0f, wobblePhase = 0f, wobbleFreq = 3f;
        if (shape == 0) {
            ax = Math.max(0.72f, Math.min(1.35f, 1f + (hatchHash(seed, 1, 13) - 0.5f) * (0.28f + 0.44f * irr)));
            ay = 1f / ax;
            rot = strokeAngle + (hatchHash(seed, 2, 17) - 0.5f) * (float)(Math.PI * (0.4f + 0.6f * irr));
            wobbleAmp = 0.07f + 0.13f * irr;
            wobblePhase = hatchHash(seed, 3, 19) * (float)(Math.PI * 2.0);
            wobbleFreq = (seed & 1) == 0 ? 3f : 2f;
        } else if (shape == 2 || shape == 4) {
            rot = strokeAngle + (hatchHash(seed, 2, 23) - 0.5f) * 0.55f * irr;
        } else if (shape == 3) {
            rot = strokeAngle + (hatchHash(seed, 2, 29) - 0.5f) * 0.35f * irr;
        }

        float cs = (float)Math.cos(rot), sn = (float)Math.sin(rot);
        float maxR = r * Math.max(ax, ay) * (shape == 4 ? 1.25f : 1.15f) + 1.5f;
        int left = Math.max(0, (int)Math.floor(cx - maxR));
        int right = Math.min(doc.width, (int)Math.ceil(cx + maxR));
        int top = Math.max(0, (int)Math.floor(cy - maxR));
        int bottom = Math.min(doc.height, (int)Math.ceil(cy + maxR));
        if (left >= right || top >= bottom) return;

        PaperTexture.Config texture = doc.isMaskingTarget() ? PaperTexture.Config.NONE : doc.paperTexture();
        boolean textured = texture.isActive();
        float rx = r * ax, ry = r * ay;
        for (int y = top; y < bottom; y++) {
            float dy = y + 0.5f - cy;
            for (int x = left; x < right; x++) {
                float dx = x + 0.5f - cx;
                float edge;
                if (shape == 1) {
                    float d = (float)Math.hypot(dx, dy);
                    edge = r + 0.5f - d;
                } else {
                    float u = dx * cs + dy * sn;
                    float v = -dx * sn + dy * cs;
                    if (shape == 0) {
                        float nx = u / rx, ny = v / ry;
                        float d = (float)Math.hypot(nx, ny);
                        if (d > 1.35f) continue;
                        float ang = (float)Math.atan2(ny, nx);
                        float eff = d * (1f + wobbleAmp * (float)Math.sin(wobbleFreq * ang + wobblePhase));
                        edge = (1f - eff) * r + 0.5f;
                    } else if (shape == 2) {
                        float half = r * 0.88f;
                        edge = half + 0.5f - Math.max(Math.abs(u), Math.abs(v));
                    } else if (shape == 3) {
                        float half = r * 1.08f;
                        edge = half + 0.5f - (Math.abs(u) + Math.abs(v));
                    } else {
                        float scale = r * 1.2f;
                        float au = Math.abs(u) / scale, av = Math.abs(v) / scale;
                        if (au > 1.1f || av > 1.1f) continue;
                        float d = (float)(Math.pow(au, 0.58) + Math.pow(av, 0.58));
                        edge = (1f - d) * r * 1.05f + 0.5f;
                    }
                }
                if (edge <= 0.001f) continue;
                if (edge > 1f) edge = 1f;
                float contact = textured ? texture.contact(x, y, 0.8f) : 1f;
                float alpha = Math.min(1f, edge * flow * contact);
                if (alpha <= 0.001f) continue;
                if (gray == ToneDocument.ERASE) doc.eraseTone(x, y, alpha);
                else doc.sprayTone(x, y, gray, alpha);
            }
        }
    }

    /** Crisp anti-aliased solid dot used to build smooth curved dashes for Cut Out. */
    static void solidDot(ToneDocument doc, float cx, float cy, float radius, float flow, int gray) {
        if (flow <= 0.001f || radius <= 0.25f) return;
        float pad = radius + 1f;
        int left = Math.max(0, (int)Math.floor(cx - pad));
        int right = Math.min(doc.width, (int)Math.ceil(cx + pad));
        int top = Math.max(0, (int)Math.floor(cy - pad));
        int bottom = Math.min(doc.height, (int)Math.ceil(cy + pad));
        if (left >= right || top >= bottom) return;
        PaperTexture.Config texture = doc.isMaskingTarget() ? PaperTexture.Config.NONE : doc.paperTexture();
        boolean textured = texture.isActive();
        for (int y = top; y < bottom; y++) {
            float dy = y + 0.5f - cy;
            for (int x = left; x < right; x++) {
                float dx = x + 0.5f - cx;
                float edge = radius + 0.5f - (float)Math.hypot(dx, dy);
                if (edge <= 0.001f) continue;
                if (edge > 1f) edge = 1f;
                float contact = textured ? texture.contact(x, y, 0.85f) : 1f;
                float alpha = Math.min(1f, edge * flow * contact);
                if (alpha <= 0.001f) continue;
                if (gray == ToneDocument.ERASE) doc.eraseTone(x, y, alpha);
                else doc.sprayTone(x, y, gray, alpha);
            }
        }
    }

    /**
     * Renders one connected quad segment of the two-sided folded Ribbon brush.
     * Sweeps a flat nib along unit vector {@code (nx, ny)} from {@code (x0, y0)} (width {@code w0})
     * to {@code (x1, y1)} (width {@code w1}). The sign of {@code (s x n)} selects front vs. back face.
     * {@code style}: 0=Two-Tone, 1=Light Back, 2=Outline Back, 3=Shaded.
     */
    static void ribbonSegment(ToneDocument doc, float x0, float y0, float w0,
                              float x1, float y1, float w1, float nx, float ny,
                              float flow, int gray, int style) {
        if (flow <= 0.001f) return;
        float sx = x1 - x0, sy = y1 - y0;
        float segLen = (float)Math.hypot(sx, sy);
        if (segLen < 1e-4f) return;
        float cross = sx * ny - sy * nx;
        float absCross = Math.abs(cross);
        if (absCross < 0.25f) {
            // Stroke is nearly edge-on to the nib (sharp fold crease): draw a thin crease line.
            float hw = Math.max(1f, 0.25f * (w0 + w1));
            taperedLine(doc, 0.5f * (x0 + x1), 0.5f * (y0 + y1), nx, ny, hw, 0.75f, flow, gray);
            return;
        }

        boolean front = cross >= 0f;
        float sinPhi = absCross / segLen;
        float hw0 = Math.max(0.5f, w0 * 0.5f), hw1 = Math.max(0.5f, w1 * 0.5f);
        float ax0 = x0 - nx * hw0, ay0 = y0 - ny * hw0;
        float bx0 = x0 + nx * hw0, by0 = y0 + ny * hw0;
        float ax1 = x1 - nx * hw1, ay1 = y1 - ny * hw1;
        float bx1 = x1 + nx * hw1, by1 = y1 + ny * hw1;

        float minX = Math.min(Math.min(ax0, bx0), Math.min(ax1, bx1)) - 1.5f;
        float maxX = Math.max(Math.max(ax0, bx0), Math.max(ax1, bx1)) + 1.5f;
        float minY = Math.min(Math.min(ay0, by0), Math.min(ay1, by1)) - 1.5f;
        float maxY = Math.max(Math.max(ay0, by0), Math.max(ay1, by1)) + 1.5f;

        int left = Math.max(0, (int)Math.floor(minX));
        int right = Math.min(doc.width, (int)Math.ceil(maxX));
        int top = Math.max(0, (int)Math.floor(minY));
        int bottom = Math.min(doc.height, (int)Math.ceil(maxY));
        if (left >= right || top >= bottom) return;

        int edgeTone = gray;
        int backBaseTone = ribbonBackTone(gray, style);
        float borderPx = style == 2 ? 1.8f : 1.35f;
        PaperTexture.Config texture = doc.isMaskingTarget() ? PaperTexture.Config.NONE : doc.paperTexture();
        boolean textured = texture.isActive();

        float invCross = 1f / cross;
        for (int y = top; y < bottom; y++) {
            float dy = y + 0.5f - y0;
            for (int x = left; x < right; x++) {
                float dx = x + 0.5f - x0;
                float t = (dx * ny - dy * nx) * invCross;
                if (t < -0.002f || t > 1.002f) continue;
                float ct = t < 0f ? 0f : (t > 1f ? 1f : t);
                float h = (sx * dy - sy * dx) * invCross;
                float hw = hw0 + (hw1 - hw0) * ct;
                float edgeDist = (hw - Math.abs(h)) * sinPhi;
                if (edgeDist <= -0.5f) continue;
                float edgeAlpha = Math.min(1f, edgeDist + 0.5f);
                float contact = textured ? texture.contact(x, y, 0.85f) : 1f;
                float alpha = Math.min(1f, edgeAlpha * flow * contact);
                if (alpha <= 0.001f) continue;
                if (gray == ToneDocument.ERASE) {
                    doc.eraseTone(x, y, alpha);
                } else if (front) {
                    int tone = gray;
                    if (style == 3 && hw > 3f) {
                        float u = Math.min(1f, Math.abs(h) / hw);
                        int lift = Math.round((1f - u * u) * 28f);
                        tone = gray <= 128 ? Math.min(255, gray + lift) : Math.max(0, gray - lift);
                    }
                    doc.sprayTone(x, y, tone, alpha);
                } else {
                    int tone;
                    if (edgeDist < borderPx) {
                        tone = edgeTone;
                    } else if (style == 3 && hw > 3f) {
                        float u = Math.min(1f, Math.abs(h) / hw);
                        int shift = Math.round((1f - u * u) * 34f);
                        tone = gray <= 128
                                ? Math.min(248, backBaseTone + shift)
                                : Math.max(8, backBaseTone - shift);
                    } else {
                        tone = backBaseTone;
                    }
                    doc.sprayTone(x, y, tone, alpha);
                }
            }
        }
    }

    static int ribbonBackTone(int gray, int style) {
        if (gray == ToneDocument.ERASE) return ToneDocument.ERASE;
        boolean darkFront = gray <= 128;
        switch (style) {
            case 1: return darkFront ? Math.min(242, gray + 185) : Math.max(15, gray - 155);
            case 2: return darkFront ? 255 : 0;
            case 3: return darkFront ? Math.min(218, gray + 125) : Math.max(35, gray - 110);
            default: return darkFront ? Math.min(230, gray + 145) : Math.max(25, gray - 120);
        }
    }

    /**
     * Paints a canvas-anchored procedural grid texture through a soft, pressure-sensitive radial mask.
     * {@code geometry}: 0=Square, 1=Isometric, 2=Hex, 3=Brick, 4=Dot Grid, 5=Cross Grid.
     */
    static void gridDab(ToneDocument doc, float cx, float cy, float radius, int softness,
                        float pressure, float flow, int gray, int geometry,
                        int cellSizePct, int thicknessPct, int angleDeg) {
        if (flow <= 0.001f || radius <= 0.5f) return;
        float pad = radius + 1f;
        int left = Math.max(0, (int)Math.floor(cx - pad));
        int right = Math.min(doc.width, (int)Math.ceil(cx + pad));
        int top = Math.max(0, (int)Math.floor(cy - pad));
        int bottom = Math.min(doc.height, (int)Math.ceil(cy + pad));
        if (left >= right || top >= bottom) return;

        float cell = 8f + 56f * (Math.max(0, Math.min(100, cellSizePct)) / 100f);
        float halfW = 0.45f + 1.85f * (Math.max(0, Math.min(100, thicknessPct)) / 100f);
        float soft = Math.max(0f, Math.min(1f, softness / 100f));
        float inner = radius * (1f - soft);
        float invSpan = radius > inner + 1e-3f ? 1f / (radius - inner) : 0f;
        float rad = (float)Math.toRadians(angleDeg);
        float cs = (float)Math.cos(rad), sn = (float)Math.sin(rad);
        float pScale = flow * (0.14f + 0.86f * Math.max(0f, Math.min(1f, pressure)));
        PaperTexture.Config texture = doc.isMaskingTarget() ? PaperTexture.Config.NONE : doc.paperTexture();
        boolean textured = texture.isActive();

        for (int y = top; y < bottom; y++) {
            float dy = y + 0.5f - cy;
            float py = y + 0.5f;
            for (int x = left; x < right; x++) {
                float dx = x + 0.5f - cx;
                float dist = (float)Math.hypot(dx, dy);
                if (dist >= radius + 0.5f) continue;
                float mask;
                if (soft <= 0.001f) {
                    mask = Math.min(1f, radius + 0.5f - dist);
                } else if (dist <= inner) {
                    mask = 1f;
                } else {
                    float t = Math.min(1f, (dist - inner) * invSpan);
                    float inv = 1f - t;
                    mask = inv * inv;
                }
                if (mask <= 0.001f) continue;

                float px = x + 0.5f;
                float u = px * cs + py * sn;
                float v = -px * sn + py * cs;
                float cov = gridCoverage(u, v, cell, halfW, geometry);
                if (cov <= 0.001f) continue;
                float contact = textured ? texture.contact(x, y, 0.8f) : 1f;
                float alpha = Math.min(1f, cov * mask * pScale * contact);
                if (alpha <= 0.001f) continue;
                if (gray == ToneDocument.ERASE) doc.eraseTone(x, y, alpha);
                else doc.sprayTone(x, y, gray, alpha);
            }
        }
    }

    private static float gridCoverage(float u, float v, float cell, float halfW, int geometry) {
        switch (geometry) {
            case 1: { // Isometric (0°, 60°, 120° lattice)
                float s3 = 0.8660254f;
                float step = cell * s3;
                float d0 = linePeriodDist(v, step);
                float d1 = linePeriodDist(u * s3 + v * 0.5f, step);
                float d2 = linePeriodDist(-u * s3 + v * 0.5f, step);
                float d = Math.min(d0, Math.min(d1, d2));
                return Math.max(0f, Math.min(1f, halfW + 0.5f - d));
            }
            case 2: { // Honeycomb Hex
                float s = cell * 0.58f;
                float hx = 1.7320508f * s;
                float hy = 1.5f * s;
                float periodY = 2f * hy;
                float ax = posMod(u, hx) - hx * 0.5f;
                float ay = posMod(v, periodY) - hy;
                float bx = posMod(u + hx * 0.5f, hx) - hx * 0.5f;
                float by = posMod(v + hy, periodY) - hy;
                float dx, dy;
                if (ax * ax + ay * ay < bx * bx + by * by) { dx = ax; dy = ay; }
                else { dx = bx; dy = by; }
                float adx = Math.abs(dx), ady = Math.abs(dy);
                float hexDist = Math.max(adx, adx * 0.5f + ady * 0.8660254f);
                float d = Math.abs(hx * 0.5f - hexDist);
                return Math.max(0f, Math.min(1f, halfW + 0.5f - d));
            }
            case 3: { // Brick (running-bond staggered)
                float bh = Math.max(5f, cell * 0.65f);
                float bw = Math.max(8f, cell * 1.35f);
                int row = (int)Math.floor(v / bh);
                float dv = linePeriodDist(v, bh);
                float uShift = u + ((row & 1) != 0 ? bw * 0.5f : 0f);
                float du = linePeriodDist(uShift, bw);
                float d = Math.min(du, dv);
                return Math.max(0f, Math.min(1f, halfW + 0.5f - d));
            }
            case 4: { // Dot Grid
                float du = linePeriodDist(u, cell);
                float dv = linePeriodDist(v, cell);
                float d = (float)Math.hypot(du, dv);
                float dotR = halfW * 1.55f + 0.45f;
                return Math.max(0f, Math.min(1f, dotR + 0.5f - d));
            }
            case 5: { // Cross Grid
                float du = linePeriodDist(u, cell);
                float dv = linePeriodDist(v, cell);
                float arm = Math.min(cell * 0.28f, halfW * 3.2f + 2.8f);
                float hBar = du <= arm ? Math.max(0f, Math.min(1f, halfW + 0.5f - dv)) : 0f;
                float vBar = dv <= arm ? Math.max(0f, Math.min(1f, halfW + 0.5f - du)) : 0f;
                return Math.max(hBar, vBar);
            }
            default: { // Square Grid
                float du = linePeriodDist(u, cell);
                float dv = linePeriodDist(v, cell);
                float d = Math.min(du, dv);
                return Math.max(0f, Math.min(1f, halfW + 0.5f - d));
            }
        }
    }

    private static float posMod(float val, float period) {
        float m = val % period;
        return m < 0f ? m + period : m;
    }

    private static float linePeriodDist(float val, float period) {
        float m = posMod(val, period);
        return Math.min(m, period - m);
    }

    /**
     * Stamps one 3D-lit cross-section for the Tube brush.
     * {@code shape}: 0=Circle, 1=Ellipse, 2=Square, 3=Diamond, 4=Hexagon, 5=Star.
     * {@code style}: 0=Smooth, 1=Glossy, 2=Metallic, 3=Outline, 4=Wireframe.
     */
    static void tubeDab(ToneDocument doc, float cx, float cy, float diameter, float strokeAngle,
                        float flow, int gray, int shape, int style, int lightAngleHalfDeg) {
        tubeDab(doc, cx, cy, diameter, strokeAngle, flow, gray, shape, style, lightAngleHalfDeg, false);
    }

    static void tubeDab(ToneDocument doc, float cx, float cy, float diameter, float strokeAngle,
                        float flow, int gray, int shape, int style, int lightAngleHalfDeg, boolean wireRing) {
        if (flow <= 0.001f || diameter <= 1f) return;
        float r = Math.max(1.5f, diameter * 0.5f);
        float maxR = (shape == 1 ? r * 1.18f : r * 1.08f) + 1.5f;
        int left = Math.max(0, (int)Math.floor(cx - maxR));
        int right = Math.min(doc.width, (int)Math.ceil(cx + maxR));
        int top = Math.max(0, (int)Math.floor(cy - maxR));
        int bottom = Math.min(doc.height, (int)Math.ceil(cy + maxR));
        if (left >= right || top >= bottom) return;

        double lRad = Math.toRadians((lightAngleHalfDeg * 2) % 360);
        float lx = (float)(Math.cos(lRad) * 0.72);
        float ly = (float)(Math.sin(lRad) * 0.72);
        float lz = 0.694f;
        float cs = (float)Math.cos(strokeAngle), sn = (float)Math.sin(strokeAngle);
        PaperTexture.Config texture = doc.isMaskingTarget() ? PaperTexture.Config.NONE : doc.paperTexture();
        boolean textured = texture.isActive();

        int shadowTone, highlightTone;
        if (gray == ToneDocument.ERASE) {
            shadowTone = highlightTone = ToneDocument.ERASE;
        } else if (gray <= 128) {
            shadowTone = gray;
            highlightTone = 255;
        } else {
            shadowTone = Math.max(18, gray - 190);
            highlightTone = Math.min(255, gray + 28);
        }

        for (int y = top; y < bottom; y++) {
            float dy = y + 0.5f - cy;
            for (int x = left; x < right; x++) {
                float dx = x + 0.5f - cx;
                float sd, nx2d, ny2d;
                if (shape == 0) { // Circle
                    float d = (float)Math.hypot(dx, dy);
                    sd = d / r;
                    if (sd > 1f + 1.5f / r) continue;
                    nx2d = dx / r;
                    ny2d = dy / r;
                } else {
                    float u = dx * cs + dy * sn;
                    float v = -dx * sn + dy * cs;
                    float lu, lv;
                    if (shape == 1) { // Ellipse
                        float rx = r * 1.15f, ry = r * 0.66f;
                        float ux = u / rx, vy = v / ry;
                        sd = (float)Math.hypot(ux, vy);
                        if (sd > 1f + 1.5f / ry) continue;
                        lu = ux; lv = vy;
                    } else if (shape == 2) { // Square (beveled rounded square)
                        float half = r * 0.88f;
                        float au = Math.abs(u) / half, av = Math.abs(v) / half;
                        sd = Math.max(au, av);
                        if (sd > 1f + 1.5f / half) continue;
                        // Smoothly blend normal across diagonals so 4 sides form a 3D prism
                        float p4 = (float)Math.pow(au, 3.0), q4 = (float)Math.pow(av, 3.0);
                        float norm = Math.max(1e-4f, (float)Math.hypot(p4, q4));
                        lu = Math.signum(u) * (p4 / norm) * sd;
                        lv = Math.signum(v) * (q4 / norm) * sd;
                    } else if (shape == 3) { // Diamond
                        float half = r * 1.06f;
                        sd = (Math.abs(u) + Math.abs(v)) / half;
                        if (sd > 1f + 1.5f / half) continue;
                        lu = (u >= 0f ? 0.7071f : -0.7071f) * sd;
                        lv = (v >= 0f ? 0.7071f : -0.7071f) * sd;
                    } else if (shape == 4) { // Hexagon
                        float half = r * 0.94f;
                        float au = Math.abs(u), av = Math.abs(v);
                        float dHoriz = au;
                        float dDiag = au * 0.5f + av * 0.8660254f;
                        sd = Math.max(dHoriz, dDiag) / half;
                        if (sd > 1f + 1.5f / half) continue;
                        if (dHoriz >= dDiag) {
                            lu = (u >= 0f ? 1f : -1f) * sd;
                            lv = 0f;
                        } else {
                            lu = (u >= 0f ? 0.5f : -0.5f) * sd;
                            lv = (v >= 0f ? 0.8660254f : -0.8660254f) * sd;
                        }
                    } else { // Star (5-point fluted star)
                        float rho = (float)Math.hypot(u, v);
                        float ang = (float)Math.atan2(v, u);
                        float starR = r * (0.76f + 0.28f * (float)Math.cos(5f * ang));
                        sd = rho / starR;
                        if (sd > 1f + 1.5f / r) continue;
                        float dStarDAng = -r * 1.40f * (float)Math.sin(5f * ang);
                        float ca = (float)Math.cos(ang), sa = (float)Math.sin(ang);
                        float tx = starR * ca - dStarDAng * sa;
                        float ty = starR * sa + dStarDAng * ca;
                        float tl = Math.max(1e-4f, (float)Math.hypot(tx, ty));
                        lu = (tx / tl) * sd;
                        lv = (ty / tl) * sd;
                    }
                    nx2d = lu * cs - lv * sn;
                    ny2d = lu * sn + lv * cs;
                }

                float edge = (1f - sd) * r + 0.5f;
                if (edge <= 0.001f) continue;
                if (edge > 1f) edge = 1f;
                float contact = textured ? texture.contact(x, y, 0.88f) : 1f;
                float alpha = Math.min(1f, edge * flow * contact);
                if (alpha <= 0.001f) continue;

                if (gray == ToneDocument.ERASE) {
                    doc.eraseTone(x, y, alpha);
                    continue;
                }

                if (style == 4) { // Wireframe: opaque hidden-surface fill + crisp silhouette, longitudinal ribs, and latitude rings
                    int lineTone = gray;
                    int fillTone = gray <= 128 ? 255 : 0;
                    float edgeDistPx = (1f - sd) * r;
                    float uAlong = dx * cs + dy * sn;
                    float vPerp = -dx * sn + dy * cs;
                    float ringThick = wireRing ? 1.75f : 1.35f;
                    // Draw full cross-section contour on ring stamps; only leading hemisphere + side walls on regular stamps
                    // so spaced 3D latitude rings remain crisp without filling the interior.
                    float wireCov = (wireRing || uAlong >= -0.5f)
                            ? Math.max(0f, Math.min(1f, ringThick - edgeDistPx))
                            : 0f;
                    // Longitudinal wireframe ribs running along the stroke direction
                    float halfPerp = shape == 1 ? r * 0.66f : shape == 2 ? r * 0.88f : r;
                    if (halfPerp >= 5f) {
                        float ribHalf = 0.65f;
                        float d0 = Math.abs(vPerp);
                        float d1 = Math.abs(Math.abs(vPerp) - halfPerp * 0.50f);
                        float d2 = Math.abs(Math.abs(vPerp) - halfPerp * 0.866f);
                        float ribDist = (shape == 0 || shape == 1 || shape == 5)
                                ? Math.min(d0, Math.min(d1, d2))
                                : Math.min(d0, d1);
                        float ribCov = Math.max(0f, Math.min(1f, ribHalf + 0.5f - ribDist));
                        if (edgeDistPx > 0.25f) wireCov = Math.max(wireCov, ribCov);
                    }
                    int tone = Math.round(fillTone + (lineTone - fillTone) * wireCov);
                    doc.sprayTone(x, y, Math.max(0, Math.min(255, tone)), alpha);
                    continue;
                }

                float clampedSd = Math.min(1f, sd);
                float nz = (float)Math.sqrt(Math.max(0f, 1f - clampedSd * clampedSd));
                float nLen = Math.max(1e-4f, (float)Math.hypot(Math.hypot(nx2d, ny2d), nz));
                float nx = nx2d / nLen, ny = ny2d / nLen, nzn = nz / nLen;
                float ndotl = Math.max(0f, nx * lx + ny * ly + nzn * lz);

                float lit;
                if (style == 1) { // Glossy
                    float spec = (float)Math.pow(ndotl, 4.0);
                    lit = Math.min(1f, 0.02f + 0.72f * (float)Math.pow(ndotl, 1.25) + 0.58f * spec);
                } else if (style == 2) { // Metallic
                    float band = 0.5f + 0.5f * (float)Math.sin((ndotl * 2.6f - 0.5f) * Math.PI);
                    lit = Math.min(1f, band * (0.42f + 0.58f * ndotl));
                } else if (style == 3) { // Outline (cel-shaded)
                    if (sd > 0.86f) lit = 0f;
                    else if (ndotl > 0.52f) lit = 0.94f;
                    else if (ndotl > 0.24f) lit = 0.46f;
                    else lit = 0.12f;
                } else { // Smooth (classic 3D tube)
                    float spec = (float)Math.pow(ndotl, 5.0);
                    lit = Math.min(1f, 0.05f + 0.88f * (float)Math.pow(ndotl, 1.1) + 0.22f * spec);
                }

                int tone = Math.round(shadowTone + (highlightTone - shadowTone) * lit);
                doc.sprayTone(x, y, Math.max(0, Math.min(255, tone)), alpha);
            }
        }
    }

    /**
     * Canvas-anchored parallel diagonal dashes for the Dash 45 brush.
     * {@code angleDeg}: dash orientation (45° rises bottom-left to top-right).
     * {@code sizePct}: dash length & track spacing (0–100).
     * {@code densityPct}: dash packing density (0–100).
     */
    static void dash45Dab(ToneDocument doc, float cx, float cy, float radius, int softness,
                          float pressure, float flow, int gray, int sizePct, int densityPct, int angleDeg) {
        if (flow <= 0.001f || radius <= 0.5f) return;
        int left = Math.max(0, (int) Math.floor(cx - radius));
        int right = Math.min(doc.width, (int) Math.ceil(cx + radius));
        int top = Math.max(0, (int) Math.floor(cy - radius));
        int bottom = Math.min(doc.height, (int) Math.ceil(cy + radius));
        if (left >= right || top >= bottom) return;

        float scale = 0.65f + 1.35f * (sizePct / 100f);
        float pitch = 4.6f * scale;
        float halfW = Math.max(0.50f, 0.58f * (0.78f + 0.44f * (sizePct / 100f)));
        float segLen = 19.0f * scale;
        float density = 0.22f + 0.78f * (densityPct / 100f);

        // Screen Y points downward, so positive angleDeg rises bottom-left to top-right.
        double rad = Math.toRadians(angleDeg);
        float tx = (float) Math.cos(rad);
        float ty = -(float) Math.sin(rad);
        float nx = (float) Math.sin(rad);
        float ny = (float) Math.cos(rad);

        float feather = Math.max(0.05f, softness / 100f);
        float inner = Math.max(0f, radius * (1f - feather));
        float invSpan = 1f / Math.max(1e-4f, radius - inner);
        float pScale = (0.16f + 0.62f * pressure) * flow;

        PaperTexture.Config texture = doc.isMaskingTarget() ? PaperTexture.Config.NONE : doc.paperTexture();
        boolean textured = texture.isActive();

        for (int y = top; y < bottom; y++) {
            float py = y + 0.5f;
            float dy = py - cy;
            float dy2 = dy * dy;
            for (int x = left; x < right; x++) {
                float px = x + 0.5f;
                float dx = px - cx;
                float d2 = dx * dx + dy2;
                if (d2 >= radius * radius) continue;
                float dist = (float) Math.sqrt(d2);
                float mask;
                if (dist <= inner || softness == 0) {
                    mask = 1f;
                } else {
                    float t = Math.min(1f, (dist - inner) * invSpan);
                    mask = 1f - t;
                }
                if (mask <= 0.001f) continue;

                float u = px * tx + py * ty;
                float v = px * nx + py * ny;
                int row = (int) Math.floor(v / pitch);
                float rowJit = (hatchHash(row, 1, 0x3a11) - 0.5f) * 0.26f * pitch;
                float dv = Math.abs(v - ((row + 0.5f) * pitch + rowJit));
                float lineCov = Math.max(0f, Math.min(1f, halfW + 0.5f - dv));
                if (lineCov <= 0.001f) continue;

                float uShifted = u + hatchHash(row, 2, 0x4b22) * segLen;
                int seg = (int) Math.floor(uShifted / segLen);
                float lu = (uShifted - seg * segLen) / segLen;

                float dashFrac = Math.min(0.84f, (0.30f + 0.44f * hatchHash(row, seg, 0x5c33)) * (0.62f + 0.50f * density));
                float dashStart = hatchHash(row, seg, 0x6d44) * (1f - dashFrac);
                float dashEnd = dashStart + dashFrac;
                if (lu <= dashStart || lu >= dashEnd) continue;

                // Soft rim drops whole dashes cleanly instead of creating gray blur.
                float pri = hatchHash(row, seg, 0x7e55);
                float thresh = mask * (0.32f + 0.85f * density) * (0.55f + 0.45f * pressure);
                if (pri > thresh) continue;

                float endDistPx = Math.min(lu - dashStart, dashEnd - lu) * segLen;
                float endCap = Math.min(1f, endDistPx * 0.9f + 0.15f);
                float dashVar = 0.78f + 0.22f * hatchHash(row, seg, 0x8f66);
                float contact = textured ? texture.contact(x, y, pressure) : 1f;
                float alpha = Math.min(1f, lineCov * endCap * dashVar * pScale * contact);
                if (alpha <= 0.001f) continue;
                if (gray == ToneDocument.ERASE) doc.eraseTone(x, y, alpha);
                else doc.sprayTone(x, y, gray, alpha);
            }
        }
    }

    /**
     * Canvas-anchored tangled short micro-fibers for the Denimite brush.
     * {@code sizePct}: fiber scale (0–100). {@code densityPct}: fiber packing (0–100).
     */
    static void denimiteDab(ToneDocument doc, float cx, float cy, float radius, int softness,
                            float pressure, float flow, int gray, int sizePct, int densityPct) {
        if (flow <= 0.001f || radius <= 0.5f) return;
        int left = Math.max(0, (int) Math.floor(cx - radius));
        int right = Math.min(doc.width, (int) Math.ceil(cx + radius));
        int top = Math.max(0, (int) Math.floor(cy - radius));
        int bottom = Math.min(doc.height, (int) Math.ceil(cy + radius));
        if (left >= right || top >= bottom) return;

        byte[] covTile = TextureLibrary.denimiteCoverage();
        byte[] priTile = TextureLibrary.denimitePriority();
        float scale = 0.65f + 1.35f * (sizePct / 100f);
        float invScale = 1f / scale;
        float density = 0.18f + 0.82f * (densityPct / 100f);

        float feather = Math.max(0.05f, softness / 100f);
        float inner = Math.max(0f, radius * (1f - feather));
        float invSpan = 1f / Math.max(1e-4f, radius - inner);
        float pScale = (0.22f + 0.68f * pressure) * flow;

        PaperTexture.Config texture = doc.isMaskingTarget() ? PaperTexture.Config.NONE : doc.paperTexture();
        boolean textured = texture.isActive();

        for (int y = top; y < bottom; y++) {
            float py = y + 0.5f;
            float dy = py - cy;
            float dy2 = dy * dy;
            int ty = ((int) Math.floor(py * invScale)) & TextureLibrary.MASK;
            int rowOff = ty * TextureLibrary.TILE;
            for (int x = left; x < right; x++) {
                float px = x + 0.5f;
                float dx = px - cx;
                float d2 = dx * dx + dy2;
                if (d2 >= radius * radius) continue;
                int tx = ((int) Math.floor(px * invScale)) & TextureLibrary.MASK;
                int idx = rowOff + tx;
                int rawCov = covTile[idx] & 255;
                if (rawCov == 0) continue;

                float dist = (float) Math.sqrt(d2);
                float mask;
                if (dist <= inner || softness == 0) {
                    mask = 1f;
                } else {
                    float t = Math.min(1f, (dist - inner) * invSpan);
                    mask = 1f - t;
                }
                if (mask <= 0.001f) continue;

                float pri = (priTile[idx] & 255) * (1f / 255f);
                float thresh = mask * (0.25f + 0.88f * density) * (0.50f + 0.50f * pressure);
                if (pri > thresh) continue;

                float vis = Math.min(1f, (thresh - pri) * 5.0f + 0.35f);
                float cov = rawCov * (1f / 255f);
                float contact = textured ? texture.contact(x, y, pressure) : 1f;
                float alpha = Math.min(1f, cov * vis * pScale * contact);
                if (alpha <= 0.001f) continue;
                if (gray == ToneDocument.ERASE) doc.eraseTone(x, y, alpha);
                else doc.sprayTone(x, y, gray, alpha);
            }
        }
    }

    /**
     * Soft feathered shading brush modulated by a fixed canvas-anchored tooth texture
     * (defaulting to {@link TextureLibrary.Texture#FINE_TOOTH}). Light passes show rich fine
     * grain; heavier pressure or repeated passes smoothly fill valleys into solid dark tone.
     */
    static void toneShaderDab(ToneDocument doc, float cx, float cy, float radius, int softness,
                              float pressure, float flow, int gray,
                              TextureLibrary.Texture brushTex, int scalePct, int depthPct, boolean invert) {
        if (flow <= 0.001f || radius <= 0.5f) return;
        int left = Math.max(0, (int) Math.floor(cx - radius));
        int right = Math.min(doc.width, (int) Math.ceil(cx + radius));
        int top = Math.max(0, (int) Math.floor(cy - radius));
        int bottom = Math.min(doc.height, (int) Math.ceil(cy + radius));
        if (left >= right || top >= bottom) return;

        TextureLibrary.Texture tex = (brushTex == null || brushTex == TextureLibrary.Texture.NONE)
                ? TextureLibrary.Texture.FINE_TOOTH : brushTex;
        float depth = Math.max(0f, Math.min(1f, depthPct / 100f));
        float valleyLift = 0.58f * pressure * pressure;
        float effectiveDepth = depth * (1f - valleyLift);
        float feather = Math.max(0.05f, softness / 100f);
        float r2 = radius * radius;

        PaperTexture.Config pageTex = doc.isMaskingTarget() ? PaperTexture.Config.NONE : doc.paperTexture();
        boolean hasPageTex = pageTex.isActive();

        for (int y = top; y < bottom; y++) {
            float py = y + 0.5f;
            float dy = py - cy;
            float dy2 = dy * dy;
            for (int x = left; x < right; x++) {
                float px = x + 0.5f;
                float dx = px - cx;
                float q = (dx * dx + dy2) / r2;
                if (q >= 1f) continue;
                float edge = Math.min(1f, (1f - q) / feather);
                float mask = edge * edge;
                if (mask <= 0.001f) continue;

                float tv = TextureLibrary.sample(tex, px, py, scalePct, invert);
                float grainMod = 1f - effectiveDepth * (1f - tv);
                float contact = hasPageTex ? pageTex.contact(x, y, pressure) : 1f;
                float alpha = Math.min(1f, (0.06f + 0.24f * pressure) * mask * grainMod * flow * contact);
                if (alpha <= 0.001f) continue;
                if (gray == ToneDocument.ERASE) doc.eraseTone(x, y, alpha);
                else doc.sprayTone(x, y, gray, alpha);
            }
        }
    }

    /**
     * Generic texture-painting brush that stamps any tile from {@link TextureLibrary}
     * in a canvas-anchored frame with configurable scale, depth, rotation angle, and invert.
     */
    static void textureDab(ToneDocument doc, float cx, float cy, float radius, int softness,
                           float pressure, float flow, int gray,
                           TextureLibrary.Texture brushTex, int scalePct, int depthPct, boolean invert, int angleDeg) {
        if (flow <= 0.001f || radius <= 0.5f) return;
        int left = Math.max(0, (int) Math.floor(cx - radius));
        int right = Math.min(doc.width, (int) Math.ceil(cx + radius));
        int top = Math.max(0, (int) Math.floor(cy - radius));
        int bottom = Math.min(doc.height, (int) Math.ceil(cy + radius));
        if (left >= right || top >= bottom) return;

        TextureLibrary.Texture tex = (brushTex == null || brushTex == TextureLibrary.Texture.NONE)
                ? TextureLibrary.Texture.CRACKLE : brushTex;
        double rad = Math.toRadians(angleDeg);
        float cs = angleDeg == 0 ? 1f : (float) Math.cos(rad);
        float sn = angleDeg == 0 ? 0f : (float) Math.sin(rad);

        float feather = Math.max(0.05f, softness / 100f);
        float inner = Math.max(0f, radius * (1f - feather));
        float invSpan = 1f / Math.max(1e-4f, radius - inner);
        float pScale = (0.14f + 0.42f * pressure) * flow;

        PaperTexture.Config pageTex = doc.isMaskingTarget() ? PaperTexture.Config.NONE : doc.paperTexture();
        boolean hasPageTex = pageTex.isActive();

        for (int y = top; y < bottom; y++) {
            float py = y + 0.5f;
            float dy = py - cy;
            float dy2 = dy * dy;
            for (int x = left; x < right; x++) {
                float px = x + 0.5f;
                float dx = px - cx;
                float d2 = dx * dx + dy2;
                if (d2 >= radius * radius) continue;
                float dist = (float) Math.sqrt(d2);
                float mask;
                if (dist <= inner || softness == 0) {
                    mask = 1f;
                } else {
                    float t = Math.min(1f, (dist - inner) * invSpan);
                    float inv = 1f - t;
                    mask = inv * inv;
                }
                if (mask <= 0.001f) continue;

                float tv = TextureLibrary.sample(tex, px, py, scalePct, invert, cs, sn);
                float texMod = TextureLibrary.applyStrength(tv, depthPct);
                if (texMod <= 0.001f) continue;
                float contact = hasPageTex ? pageTex.contact(x, y, pressure) : 1f;
                float alpha = Math.min(1f, texMod * mask * pScale * contact);
                if (alpha <= 0.001f) continue;
                if (gray == ToneDocument.ERASE) doc.eraseTone(x, y, alpha);
                else doc.sprayTone(x, y, gray, alpha);
            }
        }
    }

    private static float hatchHash(int a, int b, int seed) {
        int h = a * 0x1f123bb5 + b * 0x05491333 + seed * 0x27d4eb2d;
        h ^= h >>> 16; h *= 0x45d9f3b; h ^= h >>> 16;
        return (h & 65535) / 65535f;
    }
    private ToneDabs() {}
}
