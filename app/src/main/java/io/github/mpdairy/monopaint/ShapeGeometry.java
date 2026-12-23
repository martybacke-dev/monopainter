package io.github.mpdairy.monopaint;

/** Shared exact row intervals for the screen preview and the committed shape. */
final class ShapeGeometry {
    private final ToolSettings settings;
    private final int width,height;
    private final float startX,startY;
    private int[] next;
    ShapeGeometry(ToolSettings settings,int width,int height,float x,float y) {
        this.settings=settings;this.width=width;this.height=height;startX=x;startY=y;
    }
    void raster(float x,float y,int[] spans) {
        next=spans;java.util.Arrays.fill(next,0);
        // Input beyond the canvas remains bounded, while strokes at its edges clip naturally.
        if(settings.shape!=ToolSettings.Shape.CIRCLE) {
            x=Math.max(0,Math.min(width,x)); y=Math.max(0,Math.min(height,y));
        }
        if(settings.shape==ToolSettings.Shape.SQUARE) {
            float size=Math.max(Math.abs(x-startX),Math.abs(y-startY));
            x=startX+Math.copySign(size,x-startX); y=startY+Math.copySign(size,y-startY);
        }
        raster(x,y);
    }
    private void raster(float x,float y) {
        if(settings.shape==ToolSettings.Shape.LINE) { line(x,y); return; }
        double left=Math.min(startX,x), right=Math.max(startX,x);
        double top=Math.min(startY,y), bottom=Math.max(startY,y);
        if(settings.shape==ToolSettings.Shape.CIRCLE) {
            double radius=Math.hypot((double)x-startX,(double)y-startY);
            left=startX-radius;right=startX+radius;top=startY-radius;bottom=startY+radius;
        }
        if(right-left<1 || bottom-top<1) return;
        double width=settings.outlineWidth;
        boolean oval=settings.shape==ToolSettings.Shape.OVAL || settings.shape==ToolSettings.Shape.CIRCLE;
        double cx=(left+right)/2, cy=(top+bottom)/2, rx=(right-left)/2, ry=(bottom-top)/2;
        for(int row=Math.max(0,(int)Math.ceil(top-.5)); row<Math.min(height,(int)Math.ceil(bottom-.5)); row++) {
            double outerLeft=left,outerRight=right,innerLeft=left+width,innerRight=right-width;
            boolean hollow=!settings.filled && row+.5>=top+width && row+.5<bottom-width && innerLeft<innerRight;
            if(oval) {
                double dy=row+.5-cy;
                double extent=rx*Math.sqrt(Math.max(0,1-dy*dy/(ry*ry)));
                outerLeft=cx-extent;outerRight=cx+extent;
                double irx=rx-width,iry=ry-width;
                hollow=!settings.filled && irx>0 && iry>0 && Math.abs(dy)<iry;
                if(hollow) {
                    double inner=irx*Math.sqrt(Math.max(0,1-dy*dy/(iry*iry)));
                    innerLeft=cx-inner;innerRight=cx+inner;
                }
            }
            if(hollow) { span(row,outerLeft,innerLeft); span(row,innerRight,outerRight); }
            else span(row,outerLeft,outerRight);
        }
    }
    private void span(int y,double left,double right) {
        int end=Math.min(width,(int)Math.ceil(right-.5));
        int start=Math.max(0,(int)Math.ceil(left-.5));
        if(start>=end)return;
        int offset=y*4;
        if(next[offset]<next[offset+1])offset+=2;
        next[offset]=start;next[offset+1]=end;
    }
    private void line(float endX,float endY) {
        double dx=endX-startX,dy=endY-startY,length=dx*dx+dy*dy,r=settings.outlineWidth/2.0;
        int bottom=Math.min(height-1,(int)Math.floor(Math.max(startY,endY)+r));
        for(int y=Math.max(0,(int)Math.floor(Math.min(startY,endY)-r));y<=bottom;y++) {
            double a=0,b=1;
            if(Math.abs(dy)>.0001) {
                a=Math.max(0,Math.min((y+.5-r-startY)/dy,(y+.5+r-startY)/dy));
                b=Math.min(1,Math.max((y+.5-r-startY)/dy,(y+.5+r-startY)/dy));
                if(a>b) continue;
            }
            double xa=startX+dx*a,xb=startX+dx*b;
            int right=Math.min(width-1,(int)Math.floor(Math.max(xa,xb)+r));
            int first=-1,last=-1;
            for(int x=Math.max(0,(int)Math.floor(Math.min(xa,xb)-r));x<=right;x++) {
                double t=length==0?0:Math.max(0,Math.min(1,((x+.5-startX)*dx+(y+.5-startY)*dy)/length));
                double px=x+.5-startX-t*dx,py=y+.5-startY-t*dy;
                if(px*px+py*py<=r*r) { if(first<0)first=x;last=x; }
            }
            if(first>=0) { next[y*4]=first;next[y*4+1]=last+1; }
        }
    }

    /** Rasters a line segment between arbitrary endpoints into {@code spans}. */
    static void rasterLine(ToolSettings settings, int width, int height,
                           float x0, float y0, float x1, float y1, int[] spans) {
        ShapeGeometry geometry = new ShapeGeometry(settings, width, height, x0, y0);
        geometry.next = spans;
        java.util.Arrays.fill(spans, 0);
        geometry.line(x1, y1);
    }

    /**
     * Rasters a positioned, sized, and rotated Rectangle, Square, Oval, or Circle into
     * {@code spans} (at most two intervals per row, matching {@link ShapePreview}).
     */
    static void rasterPose(ToolSettings settings, int width, int height,
                           double cx, double cy, double halfW, double halfH, double angle, int[] spans) {
        java.util.Arrays.fill(spans, 0);
        if (halfW < 0.5 || halfH < 0.5) return;
        boolean oval = settings.shape == ToolSettings.Shape.OVAL || settings.shape == ToolSettings.Shape.CIRCLE;
        double outline = settings.outlineWidth;
        double cos = Math.cos(angle), sin = Math.sin(angle);
        double[] outer = new double[2], inner = new double[2];
        double boundY = Math.abs(sin) * halfW + Math.abs(cos) * halfH;
        int topRow = Math.max(0, (int)Math.floor(cy - boundY));
        int bottomRow = Math.min(height - 1, (int)Math.ceil(cy + boundY));
        if (oval) {
            double rx2 = halfW * halfW, ry2 = halfH * halfH;
            double a = (cos * cos) / rx2 + (sin * sin) / ry2;
            double bFactor = 2 * cos * sin * (1 / rx2 - 1 / ry2);
            double cFactor = (sin * sin) / rx2 + (cos * cos) / ry2;
            boolean canHollow = !settings.filled && halfW > outline && halfH > outline;
            double irx = halfW - outline, iry = halfH - outline;
            double irx2 = irx * irx, iry2 = iry * iry;
            double ia = canHollow ? (cos * cos) / irx2 + (sin * sin) / iry2 : 0;
            double ibFactor = canHollow ? 2 * cos * sin * (1 / irx2 - 1 / iry2) : 0;
            double icFactor = canHollow ? (sin * sin) / irx2 + (cos * cos) / iry2 : 0;
            for (int row = topRow; row <= bottomRow; row++) {
                double dy = row + 0.5 - cy;
                if (!ellipseRow(cx, dy, a, bFactor, cFactor, outer)) continue;
                if (canHollow && ellipseRow(cx, dy, ia, ibFactor, icFactor, inner)) {
                    putSpan(spans, width, row, outer[0], inner[0]);
                    putSpan(spans, width, row, inner[1], outer[1]);
                } else {
                    putSpan(spans, width, row, outer[0], outer[1]);
                }
            }
            return;
        }
        double[] ox = new double[4], oy = new double[4];
        rectCorners(cx, cy, halfW, halfH, cos, sin, ox, oy);
        boolean canHollow = !settings.filled && halfW > outline && halfH > outline;
        double[] ix = canHollow ? new double[4] : null, iy = canHollow ? new double[4] : null;
        if (canHollow) rectCorners(cx, cy, halfW - outline, halfH - outline, cos, sin, ix, iy);
        for (int row = topRow; row <= bottomRow; row++) {
            double py = row + 0.5;
            if (!convexQuadRow(ox, oy, py, outer)) continue;
            if (canHollow && convexQuadRow(ix, iy, py, inner)) {
                putSpan(spans, width, row, outer[0], inner[0]);
                putSpan(spans, width, row, inner[1], outer[1]);
            } else {
                putSpan(spans, width, row, outer[0], outer[1]);
            }
        }
    }

    private static boolean ellipseRow(double cx, double dy, double a, double bFactor, double cFactor, double[] out) {
        double b = dy * bFactor, c = dy * dy * cFactor - 1;
        double disc = b * b - 4 * a * c;
        if (disc <= 0) return false;
        double root = Math.sqrt(disc);
        out[0] = cx + (-b - root) / (2 * a);
        out[1] = cx + (-b + root) / (2 * a);
        return out[0] < out[1];
    }

    private static void rectCorners(double cx, double cy, double hw, double hh,
                                    double cos, double sin, double[] x, double[] y) {
        double dxw = cos * hw, dyw = sin * hw, dxh = -sin * hh, dyh = cos * hh;
        x[0] = cx - dxw - dxh; y[0] = cy - dyw - dyh;
        x[1] = cx + dxw - dxh; y[1] = cy + dyw - dyh;
        x[2] = cx + dxw + dxh; y[2] = cy + dyw + dyh;
        x[3] = cx - dxw + dxh; y[3] = cy - dyw + dyh;
    }

    private static boolean convexQuadRow(double[] x, double[] y, double py, double[] out) {
        double min = Double.POSITIVE_INFINITY, max = Double.NEGATIVE_INFINITY;
        int hits = 0;
        for (int i = 0, j = 3; i < 4; j = i++) {
            double y0 = y[j], y1 = y[i];
            if ((y0 <= py) == (y1 <= py)) continue;
            double ix = x[j] + (py - y0) / (y1 - y0) * (x[i] - x[j]);
            if (ix < min) min = ix;
            if (ix > max) max = ix;
            hits++;
        }
        if (hits < 2 || min >= max) return false;
        out[0] = min; out[1] = max;
        return true;
    }

    private static void putSpan(int[] spans, int width, int y, double left, double right) {
        int end = Math.min(width, (int)Math.ceil(right - 0.5));
        int start = Math.max(0, (int)Math.ceil(left - 0.5));
        if (start >= end) return;
        int offset = y * 4;
        if (spans[offset] < spans[offset + 1]) offset += 2;
        spans[offset] = start;
        spans[offset + 1] = end;
    }
}
