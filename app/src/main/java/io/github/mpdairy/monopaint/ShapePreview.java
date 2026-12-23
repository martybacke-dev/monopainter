package io.github.mpdairy.monopaint;

import android.graphics.Bitmap;
import android.graphics.Rect;

/** Display-only preview. The document and its undo history stay untouched until pen-up. */
final class ShapePreview {
    static { System.loadLibrary("monopaint_display"); }
    private static native void nativeApply(Bitmap display,byte[][] tones,byte[][] alpha,int[] visible,
            int active,int shade,int[] previous,int[] next,int[] dots,boolean logical,int[] dirty);
    private final ToneDocument document;
    private final ShapeGeometry geometry;
    private final byte[][] tones,alpha;
    private final int[] visible;
    private final int active,shade;
    private int[] previous,next;
    private final int[] dirty=new int[4];
    private boolean ended;
    ShapePreview(ToneDocument document,ToolSettings settings,int shade,float x,float y) {
        this.document=document;this.shade=shade;
        geometry=new ShapeGeometry(settings,document.width,document.height,x,y);
        ToneDocument.Snapshot source=document.layerSnapshot();active=source.active;
        tones=new byte[source.layers.size()][];alpha=new byte[tones.length][];visible=new int[tones.length];
        for(int i=0;i<tones.length;i++) {
            ToneDocument.Layer layer=source.layers.get(i);tones[i]=layer.tones;alpha[i]=layer.alpha;visible[i]=layer.visible?layer.opacity:0;
        }
        previous=new int[document.height*4];next=new int[previous.length];
    }
    Rect preview(float x,float y,Bitmap display,boolean logical) {
        if(ended || !Float.isFinite(x) || !Float.isFinite(y))return new Rect();
        geometry.raster(x,y,next);
        return apply(display,logical);
    }
    Rect preview(FloatingShape shape,Bitmap display,boolean logical) {
        if(ended || shape==null)return new Rect();
        shape.raster(next,document.width,document.height);
        return apply(display,logical);
    }
    /** Redraws the whole floating shape after the raster beneath was re-rendered. */
    Rect showAll(FloatingShape shape,Bitmap display,boolean logical) {
        if(ended || shape==null)return new Rect();
        java.util.Arrays.fill(previous,0);
        return preview(shape,display,logical);
    }
    private Rect apply(Bitmap display,boolean logical) {
        nativeApply(display,tones,alpha,visible,active,shade,previous,next,ViewportBitmap.DOTS,logical,dirty);
        int[] swap=previous;previous=next;next=swap;
        return new Rect(dirty[0],dirty[1],dirty[2],dirty[3]);
    }
    Rect cancel(Bitmap display,boolean logical) {
        if(ended)return new Rect();ended=true;java.util.Arrays.fill(next,0);
        return apply(display,logical);
    }
    /** The shape as last previewed: two intervals per row, as {@link ShapeGeometry} rasters them. */
    int[] spans() { return previous.clone(); }
    boolean finish() {
        if(ended)return false;ended=true;
        document.begin();
        PaperTexture.Config texture = document.isMaskingTarget() ? PaperTexture.Config.NONE : document.paperTexture();
        boolean textured = texture.isActive();
        for(int y=0;y<document.height;y++)for(int part=0;part<4;part+=2) {
            int at=y*4+part, from=previous[at], to=previous[at+1];
            if(!textured) document.paintSpan(from,to,y,shade);
            else for(int x=Math.max(0,from);x<Math.min(document.width,to);x++) {
                float contact=texture.contact(x,y,0.5f);
                if(shade==ToneDocument.ERASE) document.eraseFromBase(x,y,contact);
                else document.paintTone(x,y,shade,Math.round(255*contact));
            }
        }
        return document.finish();
    }
}
