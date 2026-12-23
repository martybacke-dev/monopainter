package io.github.mpdairy.monopaint;

import android.graphics.Matrix;
import android.graphics.Point;
import android.graphics.RectF;
import android.view.MotionEvent;
import io.github.mpdairy.fasteink.PanelCoordinates;

/** One-finger edge toggles, diagonal corner hide/show, and long horizontal page-turn swipes. */
final class EdgeBars {
    final PaintActivity app;
    private final EdgeSwipe[] swipes={new EdgeSwipe(),new EdgeSwipe()};
    private final CornerSwipe cornerHide=new CornerSwipe(),cornerShow=new CornerSwipe();
    private final PageSwipe pageSwipe=new PageSwipe();
    private boolean tracking,swallowing;
    EdgeBars(PaintActivity app) {this.app=app;}
    int toolEdge() {return app.landscape?EdgeSwipe.TOP:app.toolboxRight?EdgeSwipe.RIGHT:EdgeSwipe.LEFT;}
    int colorEdge() {return !app.landscape?EdgeSwipe.TOP:app.toolboxRight?EdgeSwipe.RIGHT:EdgeSwipe.LEFT;}
    private int edge(int bar) {return bar==0?toolEdge():colorEdge();}
    boolean touch(MotionEvent e) {
        int action=e.getActionMasked();
        if(action==MotionEvent.ACTION_DOWN)swallowing=false;
        if(swallowing) {
            if(action==MotionEvent.ACTION_UP || action==MotionEvent.ACTION_CANCEL)reset();
            return true;
        }
        if(app.pad==null || app.busy() || app.fullscreen.dialog!=null || app.canvasCovered()) {reset();return false;}
        boolean finger=e.getPointerCount()==1 && e.getToolType(0)==MotionEvent.TOOL_TYPE_FINGER;
        if(!finger || app.pad.blocksFingerGesture()) {reset();return false;}
        Matrix inverse=new Matrix();PanelCoordinates.fromView(app.root).invert(inverse);
        float[] p={e.getRawX(),e.getRawY()};inverse.mapPoints(p);
        if(action==MotionEvent.ACTION_DOWN) {
            reset();
            // Starting on controls must retain their ordinary tap/drag behavior.
            android.view.View uncovered=app.canvasSpacer!=null?app.canvasSpacer:app.pad;
            RectF padBounds=Popups.bounds(app.root,uncovered);
            if(!padBounds.contains(p[0],p[1]))return false;
            tracking=true;
            float w=app.root.getWidth(),h=app.root.getHeight();
            long time=e.getEventTime();
            float slop=app.dp(app.device.edgeSwipeSlopDp);
            for(int bar=0;bar<2;bar++)swipes[bar].start(edge(bar),w,h,
                    p[0],p[1],time,slop,app.dp(32),app.dp(EdgeSwipe.EXIT_BAND_DP));
            pageSwipe.start(padBounds.left,padBounds.width(),p[0],p[1],time,app.dp(180),app.dp(48));
            if(app.fullscreen.mode!=2)cornerHide.startHide(app.toolboxRight,w,p[0],p[1],time,
                    slop,app.dp(48),Math.max(app.dp(64),slop*2.5f),app.dp(EdgeSwipe.EXIT_BAND_DP));
            if(app.fullscreen.mode!=0)cornerShow.startShow(app.toolboxRight,w,p[0],p[1],time,
                    app.dp(112),app.dp(72));
        }
        if(!tracking)return false;
        // A real fingertip has width; injected test pointers often have none.
        // Keep the last useful contact size when it collapses at lift-off, capped
        // so an oversized/palm report never turns an interior swipe into an edge swipe.
        contact(e.getTouchMajor(),e.getTouchMinor());
        // Android batches fast motion. Inspect every sample, not only the final UP coordinate.
        for(int i=0;i<e.getHistorySize();i++) {
            float[] h={e.getHistoricalX(i)+e.getRawX()-e.getX(),e.getHistoricalY(i)+e.getRawY()-e.getY()};
            inverse.mapPoints(h);
            contact(e.getHistoricalTouchMajor(i),e.getHistoricalTouchMinor(i));
            if(step(MotionEvent.ACTION_MOVE,e.getHistoricalEventTime(i),h[0],h[1],e))return true;
        }
        if(step(action,e.getEventTime(),p[0],p[1],e))return true;
        if(action==MotionEvent.ACTION_UP || action==MotionEvent.ACTION_CANCEL)reset();
        return false;
    }
    private boolean step(int action,long time,float x,float y,MotionEvent e) {
        int turn=pageSwipe.event(action,time,1,true,x,y);
        if(turn!=PageSwipe.NONE) {
            return finishGesture(e,() -> { if(app.book!=null)app.changePage(app.book.index()+turn); });
        }
        if(cornerHide.event(action,time,1,true,x,y)) {
            return finishGesture(e,() -> app.fullscreen.setMode(2));
        }
        if(cornerShow.event(action,time,1,true,x,y)) {
            return finishGesture(e,() -> app.fullscreen.setMode(0));
        }
        for(int bar=0;bar<2;bar++) {
            if(swipes[bar].event(action,time,1,true,x,y) && physicalEdge(edge(bar),x,y)) {
                final int which=bar;
                return finishGesture(e,() -> app.fullscreen.toggleBar(which));
            }
        }
        return false;
    }
    private boolean finishGesture(MotionEvent e,Runnable action) {
        MotionEvent cancel=MotionEvent.obtain(e);cancel.setAction(MotionEvent.ACTION_CANCEL);
        app.dispatchCancelledTouch(cancel);cancel.recycle();reset();
        action.run();
        swallowing=e.getActionMasked()!=MotionEvent.ACTION_UP && e.getActionMasked()!=MotionEvent.ACTION_CANCEL;
        return true;
    }
    void reset() {
        for(EdgeSwipe swipe:swipes)swipe.reset();
        cornerHide.reset();cornerShow.reset();pageSwipe.reset();
        tracking=swallowing=false;
    }
    private void contact(float major,float minor) {
        float diameter=minor>0?Math.min(major,minor):major;
        float radius=Math.min(app.dp(18),Math.max(0,diameter/2));
        for(EdgeSwipe swipe:swipes)swipe.contact(radius);
        cornerHide.contact(radius);
    }
    private boolean physicalEdge(int edge,float x,float y) {
        float w=app.root.getWidth(),h=app.root.getHeight(),corner=app.dp(28),s=app.dp(3);
        if(edge==EdgeSwipe.LEFT || edge==EdgeSwipe.RIGHT) {
            if(y<=corner || y>=h-corner)return false;
            x=edge==EdgeSwipe.LEFT?0:w;
        } else {
            if(x<=corner || x>=w-corner)return false;
            y=edge==EdgeSwipe.TOP?0:h;
        }
        // A simulated screen's interior boundary is never an edge gesture destination.
        Point screen=new Point();app.getWindowManager().getDefaultDisplay().getRealSize(screen);
        float[] p={x,y};PanelCoordinates.fromView(app.root).mapPoints(p);
        return p[0]<=s || p[1]<=s || p[0]>=screen.x-s || p[1]>=screen.y-s;
    }
}
