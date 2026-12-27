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
        int l = Math.max(0,(int)Math.floor(cx-radius)), t = Math.max(0,(int)Math.floor(cy-radius));
        int r = Math.min(doc.width,(int)Math.ceil(cx+radius)), b = Math.min(doc.height,(int)Math.ceil(cy+radius));
        PaperTexture.Config texture = doc.isMaskingTarget() ? PaperTexture.Config.NONE : doc.paperTexture();
        boolean textured = texture.isActive();
        for (int y=t;y<b;y++) for (int x=l;x<r;x++) {
            float q = ((x+.5f-cx)*(x+.5f-cx)+(y+.5f-cy)*(y+.5f-cy))/(radius*radius);
            if (q >= 1) continue;
            float contact = textured ? texture.contact(x, y, pressure) : 1f;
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
        float cs=(float)Math.cos(angle), sn=(float)Math.sin(angle), radius=major/2;
        int l=Math.max(0,(int)Math.floor(cx-radius)),t=Math.max(0,(int)Math.floor(cy-radius));
        int r=Math.min(doc.width,(int)Math.ceil(cx+radius)),b=Math.min(doc.height,(int)Math.ceil(cy+radius));
        PaperTexture.Config texture = doc.isMaskingTarget() ? PaperTexture.Config.NONE : doc.paperTexture();
        boolean textured = texture.isActive();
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
    private static float hatchHash(int a, int b, int seed) {
        int h = a * 0x1f123bb5 + b * 0x05491333 + seed * 0x27d4eb2d;
        h ^= h >>> 16; h *= 0x45d9f3b; h ^= h >>> 16;
        return (h & 65535) / 65535f;
    }
    private ToneDabs() {}
}
