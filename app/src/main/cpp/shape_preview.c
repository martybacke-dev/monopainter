#include <jni.h>
#include <android/bitmap.h>
#include <stdint.h>
#include "layers.h"

typedef struct {
    const uint8_t **tones,**alpha;
    int visible[MAX_LAYERS],count,active,shade,width;
    uint8_t *pixels;
    uint32_t stride;
    const jint *dots;
    int left,top,right,bottom;
} Raster;

static void span(Raster *r,int y,int left,int right,int paint) {
    if(left<0)left=0;
    if(right>r->width)right=r->width;
    if(left>=right)return;
    if(left<r->left)r->left=left;
    if(right>r->right)r->right=right;
    if(y<r->top)r->top=y;
    if(y+1>r->bottom)r->bottom=y+1;
    uint32_t *out=(uint32_t *)(r->pixels+(size_t)y*r->stride);
    int offset=y*r->width;
    for(int x=left;x<right;x++) {
        int opaque=paint && r->shade>=0 && r->visible[r->active]==100;
        int value=opaque?r->shade:255;
        for(int layer=opaque?r->active+1:0;layer<r->count;layer++) {
            if(!r->visible[layer] || (paint && r->shade<0 && layer==r->active))continue;
            int replacement=paint && layer==r->active;
            value=over(value,replacement?r->shade:r->tones[layer][offset+x],
                    replacement?255:r->alpha[layer][offset+x],r->visible[layer]);
        }
        out[x]=shown(value,x,y,r->dots);
    }
}
static void difference(Raster *r,int y,const jint *source,const jint *subtract,int paint) {
    for(int part=0;part<4;part+=2) {
        int left=source[part],right=source[part+1];
        if(left>=right)continue;
        for(int cut=0;cut<4 && left<right;cut+=2) {
            int a=subtract[cut],b=subtract[cut+1];
            if(a>=b || b<=left || a>=right)continue;
            if(a>left)span(r,y,left,a,paint);
            if(b>left)left=b;
        }
        if(left<right)span(r,y,left,right,paint);
    }
}

JNIEXPORT void JNICALL
Java_io_github_mpdairy_monopaint_ShapePreview_nativeApply(JNIEnv *env,jclass clazz,jobject display,
        jobjectArray tones,jobjectArray alpha,jintArray visible,jint active,jint shade,
        jintArray previous,jintArray next,jintArray dots,jboolean logical,jintArray dirty) {
    (void)clazz;
    AndroidBitmapInfo info;
    Layers layers;
    if(AndroidBitmap_getInfo(env,display,&info)!=ANDROID_BITMAP_RESULT_SUCCESS
            || info.format!=ANDROID_BITMAP_FORMAT_RGBA_8888) { fail(env,"Invalid shape preview");return; }
    if(!layers_find(env,&layers,tones,alpha,(size_t)info.width*info.height))return;
    int count=layers.count;
    if(active<0 || active>=count || shade< -1 || shade>255 || (*env)->GetArrayLength(env,visible)!=count
            || (*env)->GetArrayLength(env,previous)!=(int)info.height*4
            || (*env)->GetArrayLength(env,next)!=(int)info.height*4
            || (*env)->GetArrayLength(env,dots)!=256*64 || (*env)->GetArrayLength(env,dirty)!=4) {
        fail(env,"Invalid shape preview");return;
    }
    Raster r={.tones=layers.tones,.alpha=layers.alpha,.count=count,.active=active,.shade=shade,.width=(int)info.width,
              .stride=info.stride,.left=(int)info.width,.top=(int)info.height};
    (*env)->GetIntArrayRegion(env,visible,0,count,r.visible);
    void *pixels=NULL;
    if(AndroidBitmap_lockPixels(env,display,&pixels)!=ANDROID_BITMAP_RESULT_SUCCESS) {
        fail(env,"Cannot write shape preview");return;
    }
    r.pixels=pixels;
    // Get metadata/lock the bitmap before entering nested critical array sections.
    // No allocation, blocking, or arbitrary JNI calls occur while the arrays are pinned.
    jint *old=(*env)->GetPrimitiveArrayCritical(env,previous,NULL);
    jint *current=old?(*env)->GetPrimitiveArrayCritical(env,next,NULL):NULL;
    jint *pattern=current?(*env)->GetPrimitiveArrayCritical(env,dots,NULL):NULL;
    int ready=pattern!=NULL && layers_pin(env,&layers);
    r.dots=logical?NULL:pattern;
    if(ready)for(int y=0;y<(int)info.height;y++) {
        difference(&r,y,old+y*4,current+y*4,0);
        difference(&r,y,current+y*4,old+y*4,1);
    }
    layers_release(env,&layers);
    if(pattern)(*env)->ReleasePrimitiveArrayCritical(env,dots,pattern,JNI_ABORT);
    if(current)(*env)->ReleasePrimitiveArrayCritical(env,next,current,JNI_ABORT);
    if(old)(*env)->ReleasePrimitiveArrayCritical(env,previous,old,JNI_ABORT);
    AndroidBitmap_unlockPixels(env,display);
    if(!ready)return;
    jint bounds[4]={r.left,r.top,r.right,r.bottom};
    (*env)->SetIntArrayRegion(env,dirty,0,4,bounds);
}

JNIEXPORT void JNICALL
Java_io_github_mpdairy_monopaint_ShapePreview_nativeApplyMask(JNIEnv *env,jclass clazz,jobject display,
        jobjectArray tones,jobjectArray alpha,jintArray visible,jint active,jint shade,
        jintArray maskPixels,jint maskLeft,jint maskTop,jint maskW,jint maskH,
        jint dirtyLeft,jint dirtyTop,jint dirtyRight,jint dirtyBottom,
        jintArray dots,jboolean logical) {
    (void)clazz;
    AndroidBitmapInfo info;
    Layers layers;
    if(AndroidBitmap_getInfo(env,display,&info)!=ANDROID_BITMAP_RESULT_SUCCESS
            || info.format!=ANDROID_BITMAP_FORMAT_RGBA_8888) { fail(env,"Invalid shape mask preview");return; }
    if(!layers_find(env,&layers,tones,alpha,(size_t)info.width*info.height))return;
    int count=layers.count;
    if(active<0 || active>=count || shade<-1 || shade>255 || (*env)->GetArrayLength(env,visible)!=count
            || (*env)->GetArrayLength(env,dots)!=256*64) {
        fail(env,"Invalid shape mask preview");return;
    }
    int width=(int)info.width,height=(int)info.height;
    if(dirtyLeft<0)dirtyLeft=0;
    if(dirtyTop<0)dirtyTop=0;
    if(dirtyRight>width)dirtyRight=width;
    if(dirtyBottom>height)dirtyBottom=height;
    if(dirtyLeft>=dirtyRight || dirtyTop>=dirtyBottom)return;

    int hasMask=maskPixels!=NULL && maskW>0 && maskH>0;
    if(hasMask && (size_t)(*env)->GetArrayLength(env,maskPixels)<(size_t)maskW*(size_t)maskH) {
        fail(env,"Invalid shape mask size");return;
    }
    int vis[MAX_LAYERS];
    (*env)->GetIntArrayRegion(env,visible,0,count,vis);
    void *pixels=NULL;
    if(AndroidBitmap_lockPixels(env,display,&pixels)!=ANDROID_BITMAP_RESULT_SUCCESS) {
        fail(env,"Cannot write shape mask preview");return;
    }
    jint *mask=hasMask?(*env)->GetPrimitiveArrayCritical(env,maskPixels,NULL):NULL;
    jint *pattern=(!hasMask || mask)?(*env)->GetPrimitiveArrayCritical(env,dots,NULL):NULL;
    int ready=pattern!=NULL && layers_pin(env,&layers);
    const jint *dotTable=logical?NULL:pattern;
    int maskRight=maskLeft+maskW,maskBottom=maskTop+maskH;
    if(ready) {
        uint8_t *basePixels=(uint8_t *)pixels;
        for(int y=dirtyTop;y<dirtyBottom;y++) {
            uint32_t *out=(uint32_t *)(basePixels+(size_t)y*info.stride);
            int offset=y*width;
            int inMaskY=hasMask && y>=maskTop && y<maskBottom;
            const jint *maskRow=inMaskY?mask+(size_t)(y-maskTop)*maskW:NULL;
            for(int x=dirtyLeft;x<dirtyRight;x++) {
                unsigned cov=(inMaskY && x>=maskLeft && x<maskRight)
                        ?((uint32_t)maskRow[x-maskLeft]>>24):0u;
                unsigned value=255u;
                for(int layer=0;layer<count;layer++) {
                    if(!vis[layer])continue;
                    if(cov>0u && layer==active) {
                        if(shade<0) {
                            unsigned baseA=layers.alpha[layer][offset+x];
                            unsigned newA=(baseA*(255u-cov)+127u)/255u;
                            if(newA>0u) value=over(value,layers.tones[layer][offset+x],newA,(unsigned)vis[layer]);
                        } else if(cov==255u) {
                            value=over(value,(unsigned)shade,255u,(unsigned)vis[layer]);
                        } else {
                            unsigned baseT=layers.tones[layer][offset+x];
                            unsigned baseA=layers.alpha[layer][offset+x];
                            unsigned outA=cov+(baseA*(255u-cov)+127u)/255u;
                            unsigned outT=outA==0u?255u:((unsigned)shade*cov+baseT*(outA-cov)+outA/2u)/outA;
                            value=over(value,outT,outA,(unsigned)vis[layer]);
                        }
                    } else {
                        value=over(value,layers.tones[layer][offset+x],layers.alpha[layer][offset+x],(unsigned)vis[layer]);
                    }
                }
                out[x]=shown(value,x,y,dotTable);
            }
        }
    }
    layers_release(env,&layers);
    if(pattern)(*env)->ReleasePrimitiveArrayCritical(env,dots,pattern,JNI_ABORT);
    if(mask)(*env)->ReleasePrimitiveArrayCritical(env,maskPixels,mask,JNI_ABORT);
    AndroidBitmap_unlockPixels(env,display);
}
