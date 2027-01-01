package io.github.mpdairy.monopaint;

import android.annotation.SuppressLint;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.SystemClock;
import android.util.Log;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.View;
import io.github.mpdairy.fasteink.FastEink;
import io.github.mpdairy.fasteink.Mode;
import io.github.mpdairy.fasteink.PanelCoordinates;
import io.github.mpdairy.fasteink.Session;

/**
 * The canvas. It renders the current page into a page-sized raster ({@link #display}),
 * or a screen-sized one while zoomed ({@link #viewportBitmap}), and presents changed
 * pixels straight to the e-ink panel through a fasteink {@link Session} when available.
 *
 * <p>Pen input runs one of these gestures at a time:
 * <ul>
 * <li>a {@link DrawingStroke} for ordinary tools ({@link ToolStrokes});</li>
 * <li>a live {@link ShapePreview} for Shapes, committed at pen-up;</li>
 * <li>a Lasso loop, which lifts a {@link FloatingSelection}; while one floats, pen drags move,
 * scale and turn it, and it is placed when the pen lands elsewhere or another action begins;</li>
 * <li>a fill: tap for a flood fill, or drag a gradient axis and then pick its second color;</li>
 * <li>eyedropper sampling while the color picker is active.</li>
 * </ul>
 * Two fingers pinch and pan when navigation is unlocked. Wet paint keeps blending in
 * idle time between input events, except under a watercolor brush, which waits for pen-up.
 */
@SuppressLint("ViewConstructor")
final class DrawingPad extends View {
    private final PaintActivity app;
    /** See {@link Device#landscapeTilt}. */
    private final boolean landscapeTilt;
    ToneDocument document;
    private Bitmap display;
    private ViewportBitmap viewportBitmap;
    final CanvasViewport viewport = new CanvasViewport();
    final Matrix pageToView = new Matrix();
    private final Matrix viewToPage = new Matrix();
    private final float[] samplePoint = new float[2];
    private boolean unscaledPage = true;
    private int pageRotation = Surface.ROTATION_0;
    private int[] renderPixels = new int[0];
    /** Changed presented pixels awaiting presentation, as separate patches. */
    private final DirtyRegions pending = new DirtyRegions(32);
    private final Rect presenting = new Rect();
    private Session direct;
    /** Nomad's fast black/white session for moving previews, reused while {@link #direct} stays connected. */
    private Session previewDirect;
    /** Whether {@link #flush} currently presents through {@link #previewDirect}; see {@link #beginFastPreview}. */
    private boolean previewActive;
    /** Pixels {@link #previewDirect} showed, re-presented through {@link #direct} when the preview ends. */
    private final Rect previewArea = new Rect();
    /** Forces the next {@link #direct} flush to bypass unchanged-diff suppression so fast-preview ghosting is cleaned up. */
    private boolean forceGrayRefresh;
    /** Panel area of closed controls' fast ink, presented again through {@link #direct}; see {@link #eraseFastInk}. */
    private final RectF fastInk = new RectF();
    private int fastInkRefreshes;
    private final NativePen input;
    private int pointer = -1, retries;
    private long lastPresent;
    private boolean fallbackNotice;
    /**
     * The driver can refuse an update once, e.g. "Out of memory" as the tablet is unplugged.
     * Reconnect after a moment, and draw through Android only once it keeps failing.
     */
    private static final int DISPLAY_ATTEMPTS = 3, RECONNECT_MS = 1000, STEADY_MS = 10_000;
    private int displayFailures;
    private long connectedAt;
    private final Runnable reconnect = this::connectDisplay;
    private int drawCount;
    private int pagePresentCount;
    private final Runnable retry = () -> flush(true);

    // Strokes
    private DrawingStroke stroke;

    // Wet paint
    WetWatercolor wet;
    private boolean wetChanged, wetScheduled;
    private final WetWorkBudget wetBudget = new WetWorkBudget();
    private final android.os.MessageQueue wetQueue = android.os.Looper.getMainLooper().getQueue();
    private final android.os.MessageQueue.IdleHandler wetIdle = () -> { advanceWet(); return false; };
    private final Runnable wetStep = () -> wetQueue.addIdleHandler(wetIdle);
    private long lastWetComputeNanos, lastWetRenderNanos, lastWetPresentNanos, wetMaxSliceNanos;
    /** When running wet paint last reached the panel; flowing water shows itself at most every {@link #WET_SHOW_MS}. */
    private long lastWetShown;
    private static final int WET_SHOW_MS = 120;
    /** When the wet paint's current frame began, to pace flowing water. */
    private long wetFrameStarted;
    private int wetSliceCount;

    // Shapes
    private ShapePreview shapeStroke;
    private ToolSettings shapeSettings;
    private float shapeStartX, shapeStartY, shapeX, shapeY;
    /** A newly drawn shape awaiting size/position/rotation adjustment before commit, or null. */
    private FloatingShape floatingShape;
    private int shapeHandle = FloatingShape.NONE;
    private CustomShape shapeCustom;
    private boolean stampDragging;
    /** Ignore stray EMR pen-lift bounce taps briefly after releasing a shape handle. */
    private long shapeReleaseUntil;
    /** This gesture's shape or flat fill is laid as a watercolor wash: see {@link WatercolorWash}. */
    private boolean washing;

    // The lasso and floating selections
    private static final long MARCH_INTERVAL_MS = 700, MARCH_DURATION_MS = 6000;
    /** The lasso's loop so far, page x, y pairs, of which {@link #lassoShown} points are drawn; empty between loops. */
    private float[] lasso = new float[512];
    private int lassoCount, lassoShown;
    private float lassoDashOffset;
    /** A piece floating over the page until it is placed, or null; see {@link #placeSelection}. */
    private FloatingSelection selection;
    private SelectionPreview selectionPreview;
    /** Copied selection available for pasting across layers and pages. */
    private SelectionClipboard clipboard;
    /** The part of {@link #selection} the pen is dragging, or {@link FloatingSelection#NONE}. */
    private int selectionHandle = FloatingSelection.NONE;
    private float grabX, grabY, dragX, dragY;
    private int marchStep;
    private long marchStartedAt;
    private boolean marching;
    private final Runnable marchTick = this::advanceSelectionMarch;

    // Floating Text object and custom path/lasso capture
    private FloatingText floatingText;
    private SelectionPreview textPreview;
    private int textHandle = FloatingSelection.NONE;
    private boolean capturingTextPath, capturingTextPathClosed;
    private float[] textPathBuf = new float[256];
    private int textPathCount, textPathShown;
    private float textPathDashOffset;
    private java.util.function.Consumer<float[]> onTextPathCaptured;

    // Moving previews: a shape, the gradient guide, the lasso or a selection, drawn once per display frame
    private boolean previewFrameScheduled;
    private long lastPreviewFrame;
    private int previewFrameCount;
    private final Runnable previewFrame = this::drawPreviewFrame;

    // Brush size/shape cursor (hover min/max and live drawing)
    private final BrushCursor brushCursor = new BrushCursor();
    private boolean hoverPreviewActive, cursorStrokeActive;
    private ToolSettings cursorStrokeSettings;
    private float lastCursorAngle, lastCursorX = Float.NaN, lastCursorY = Float.NaN;
    private float cursorPageX, cursorPageY, cursorPressure, cursorTiltX, cursorTiltY;
    private static final long HOVER_AFTER_STROKE_MS = 160;
    private long lastCursorDrawMs, lastStrokeEndedMs;
    private float hoverPendingX, hoverPendingY, hoverPendingAngle;
    private ToolSettings hoverPendingSettings;
    private boolean hoverScheduled;
    private final Runnable hoverFlush = this::flushPendingHover;
    private final float[] tiltOut = new float[2];

    // Two/three-finger hold + pen drag brush-size configuration
    private final BrushSizeGesture sizeGesture = new BrushSizeGesture();
    private final BrushSizeOverlay sizeOverlay = new BrushSizeOverlay();
    private boolean sizePreviewActive, sizeHoldScheduled, sizeOverlayPosLocked, sizeOverlayFrameScheduled;
    private float sizeOverlayViewCx, sizeOverlayViewCy;
    private int sizePenPointer = -1;
    /** Pending header value tap: 0 = none, 1 = size keypad, 2 = rotation angle keypad. */
    private int sizeValueTap;
    private long lastSizeOverlayDrawMs;
    private final Runnable sizeOverlayFrame = this::runSizeOverlayFrame;
    private final Runnable sizeHoldCheck = this::checkSizeHold;
    private final Runnable sizeHoverExpireCheck = this::checkSizeHoverExpire;

    // Fills, gradients and the eyedropper
    FloodFill fill;
    private FloodFill gradientFill;
    boolean fillGesture, gradientWaiting, gradientCommit;
    private boolean gradientReady;
    private int gradientShade, gradientPassShade, pickPointer = -1;
    /** The composite before a gradient preview, so the eyedropper never samples the preview itself. */
    private byte[] gradientSample;
    private float fillStartX, fillStartY, fillEndX, fillEndY;
    private int fillShade, fillOriginalGray, fillTolerance;
    private ToolSettings.Gradient fillGradient = ToolSettings.Gradient.LINEAR;
    private TextureLibrary.Texture fillTexture = TextureLibrary.Texture.NONE;
    private int fillTextureScale = TextureLibrary.DEFAULT_SCALE;
    private int fillTextureStrength = TextureLibrary.DEFAULT_STRENGTH;
    private int fillTextureAngle;
    private boolean fillTextureInvert;
    /** The gradient's direction, the lasso's loop or a selection's frame, whichever is shown. */
    private final CanvasGuide guide;
    /** Cached rasterizer for the per-page drawing guide grid. */
    private final DrawingGuideRenderer guideRenderer = new DrawingGuideRenderer();
    /** Direction-locking stroke filter when guided drawing is locked on. */
    private final StrokeGuide strokeGuide = new StrokeGuide();
    /** On-canvas Edit Grid mode: shows draggable VP/origin handles and blocks stray painting. */
    boolean editingGuide;
    private int guideHandle = DrawingGuide.HANDLE_NONE;
    private int guidePointer = -1;
    private long lastGuideDragMs;
    private final Runnable gradientStep = this::advanceGradient;
    private final Runnable fillStep = this::advanceFill;

    // Finger taps and pinch/pan
    private final MultiFingerTap fingerTaps = new MultiFingerTap();
    private int fingerA = -1, fingerB = -1;
    boolean navigating, touchBlocked;
    private boolean navigationFrameScheduled;
    private long lastNavigationFrame, lastNavigationRasterNanos, lastNavigationPresentNanos;
    private int navigationFrameCount;
    private final Runnable navigationFrame = this::drawNavigationFrame;
    private float fingerX, fingerY, fingerSpan, fingerAngle;
    private long navStartTime;
    private float navStartSpan, navStartAngle, navMaxRotDelta;
    private float navStartScale, navStartX, navStartY, navStartViewportAngle;
    private boolean navWasQuickFitted;
    /** Fingers are ignored until this time after the pen was last near the screen. */
    private long penGuardUntil;

    DrawingPad(PaintActivity app) {
        super(app); this.app = app; landscapeTilt = app.device.landscapeTilt;
        setContentDescription("Painting canvas; use the pen to paint. Unlock Zoom to pinch and pan with two fingers.");
        input = new NativePen(this, (bitmap, region) -> bitmap.recycle());
        guide = new CanvasGuide(dp(2), dp(5), dp(48));
    }
    private int dp(float value) { return app.dp(value); }
    private static boolean pointerUp(MotionEvent event, int pointer) {
        int action = event.getActionMasked();
        return (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_POINTER_UP)
                && event.getPointerId(event.getActionIndex()) == pointer;
    }
    /** Page size for a new blank page: full device screen size, including behind the control bars. */
    private ToneDocument blankPage() {
        int[] size = app.screenPageSize();
        ToneDocument page = new ToneDocument(size[0], size[1]);
        PaperTexture.Config defaultTexture = app.prefs.defaultPaperTexture();
        if (defaultTexture.isActive()) page.setPaperTexture(defaultTexture);
        return page;
    }

    // Pages and rasters

    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        finishStroke(); disconnectDisplay();
        if (w <= 0 || h <= 0) return;
        if (!app.loading && document == null) {
            document = blankPage();
            app.book = new DrawingBook(document); app.updatePages();
        }
        ensureDisplay(); updateViewport();
        renderAll();
    }
    private void ensureDisplay() {
        int width = document != null ? document.width : app.landscape ? getHeight() : getWidth();
        int height = document != null ? document.height : app.landscape ? getWidth() : getHeight();
        if (width <= 0 || height <= 0) return;
        if (display != null && display.getWidth() == width && display.getHeight() == height) return;
        if (display != null) display.recycle();
        display = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        display.setHasAlpha(false);
    }
    /** Recomputes the page-to-view transform for the app rotation and zoom. */
    void updateViewport() {
        if (display == null || getWidth() <= 0 || getHeight() <= 0) return;
        int width = display.getWidth(), height = display.getHeight();
        // A turn opens the page afresh, so wait for the canvas's turned size: deciding on the
        // old one would spend the opening and fit the page instead of showing it at 100%.
        // The orientation frame updates the viewport again once the turned layout is done.
        if (pageRotation != app.appRotation && isLayoutRequested()) return;
        if (pageRotation != app.appRotation) viewport.reset();
        pageRotation = app.appRotation;
        boolean swapped = pageRotation == Surface.ROTATION_90 || pageRotation == Surface.ROTATION_270;
        viewport.configure(getWidth(), getHeight(), swapped ? height : width, swapped ? width : height);
        viewport.opening();
        float scale = viewport.scale();
        place(pageToView, scale, viewport.x, viewport.y, viewport.angle);
        pageToView.invert(viewToPage);
        unscaledPage = pageRotation == Surface.ROTATION_0 && pageToView.isIdentity();
        boolean wasScaled = viewportBitmap != null;
        // Keep one screen-sized raster and presenter throughout a pinch, including
        // its fitted endpoints. Changing format on each crossing stalls the gesture.
        boolean scaled = navigating || viewport.zoom != 1 || scale != 1 || viewport.x != 0 || viewport.y != 0 || viewport.isRotated();
        if (viewportBitmap != null && (!scaled || viewportBitmap.bitmap.getWidth() != getWidth()
                || viewportBitmap.bitmap.getHeight() != getHeight())) { viewportBitmap.close(); viewportBitmap = null; }
        if (scaled && viewportBitmap == null) viewportBitmap = new ViewportBitmap(getWidth(), getHeight());
        if (wasScaled != scaled) renderAll();
        else if (viewportBitmap != null) { brushCursor.forget(); sizeOverlay.forget(); viewportBitmap.update(display, pageToView, null); redrawGuide(); }
        pending.clear(); app.toolbar.refreshZoom(); app.updateRotationBadge();
    }
    private void place(Matrix transform, float scale, float x, float y, float angle) {
        int width = display.getWidth(), height = display.getHeight();
        transform.reset();
        // Cancel our own UI rotation for the artwork; Android stays in portrait.
        if (pageRotation == Surface.ROTATION_90) { transform.setRotate(-90); transform.postTranslate(0, width); }
        else if (pageRotation == Surface.ROTATION_180) { transform.setRotate(180); transform.postTranslate(width, height); }
        else if (pageRotation == Surface.ROTATION_270) { transform.setRotate(90); transform.postTranslate(height, 0); }
        transform.postScale(scale, scale);
        if (angle != 0) transform.postRotate(angle);
        transform.postTranslate(x, y);
    }
    /** The page at 100%, where its artwork sat when the page began; see {@link #actualSize}. */
    Matrix homeToView() {
        Matrix home = new Matrix();
        place(home, 1, viewport.homeX(app.prefs.toolboxRight()), viewport.homeY(), 0);
        return home;
    }
    /** The whole screen, bars included, in this view's coordinates. */
    RectF screenArea() {
        RectF pad = Popups.bounds(app.root, this);
        return new RectF(-pad.left, -pad.top, app.root.getWidth() - pad.left, app.root.getHeight() - pad.top);
    }
    /** Whether the page at 100% in its home placement stays on the screen. */
    private boolean homeOnScreen() {
        RectF page = new RectF(0, 0, display.getWidth(), display.getHeight()); homeToView().mapRect(page);
        RectF screen = screenArea(); screen.inset(-0.5f, -0.5f);
        return screen.contains(page);
    }
    private void viewportChanged() {
        disconnectDisplay(); updateViewport(); invalidate();
        if (!navigating) post(this::connectDisplay);
    }
    void zoomBy(float factor) {
        viewport.gesture(factor, getWidth()/2f, getHeight()/2f, getWidth()/2f, getHeight()/2f);
        viewportChanged();
    }
    void fitPage() { endNavigation(); viewport.reset(); viewportChanged(); }
    /** Reset scale and pan together, returning the artwork to where the page began. */
    void actualSize() { endNavigation(); viewport.actualSize(app.prefs.toolboxRight()); viewportChanged(); }
    /** Reset canvas rotation back to 0 degrees while keeping zoom and view center. */
    void resetRotation() { endNavigation(); viewport.resetRotation(); viewportChanged(); }
    /** Starts a new book from this page, or from a blank page when null. */
    void replace(ToneDocument replacement) {
        suspend();
        viewport.reset();
        document = replacement;
        if (document == null && getWidth() > 0 && getHeight() > 0) document = blankPage();
        app.book = document == null ? null : new DrawingBook(document); app.updatePages();
        ensureDisplay(); updateViewport();
        renderAll(); invalidate(); post(this::connectDisplay); post(app.fullscreen::pageChanged);
    }
    /** Shows another page of the current book, presenting it directly when possible. */
    void showPage(ToneDocument page) {
        if (editingGuide) app.setGuideEditing(false);
        suspend();
        PageTurnDisplay turn = null;
        // Same-sized fitted pages share a transform. Snapshot the old panel
        // background before rendering the next page, even with Pages open.
        if (document != null && display != null && page.width == document.width && page.height == document.height
                && viewport.untouched() && app.resumed && hasWindowFocus() && !isLayoutRequested()
                && !app.root.isLayoutRequested() && !app.previewFrame.isLayoutRequested()
                && app.rotateButton.getVisibility() != View.VISIBLE) {
            try { turn = new PageTurnDisplay(this, presented(), viewportBitmap == null ? pageToView : new Matrix(), presentedVisibleBounds(), app.pagePanel); }
            catch (RuntimeException | LinkageError error) { Log.w(ProbeActivity.TAG, "Page update uses Android display", error); }
        }
        boolean presented = false;
        try {
            document = page; viewport.reset(); ensureDisplay(); updateViewport(); renderAll();
            if (turn != null) {
                try { presented = turn.present(presented()); }
                catch (RuntimeException error) { Log.w(ProbeActivity.TAG, "Page update uses Android display", error); }
            }
        } finally { if (turn != null) turn.close(); }
        if (presented) {
            pagePresentCount++;
            app.selectionFeedback.retainForNextDraw(this, new Rect(0, 0, getWidth(), getHeight()));
        } else invalidate();
        post(this::connectDisplay);
    }
    /** The raster shown on screen: the page itself, or the zoomed view of it. */
    private Bitmap presented() { return viewportBitmap == null ? display : viewportBitmap.bitmap; }
    /** Uncovered canvas bounds in {@link #presented()} coordinates so direct e-ink never paints over visible control bars. */
    Rect presentedVisibleBounds() {
        Bitmap source = presented();
        if (source == null) return new Rect();
        Rect full = new Rect(0, 0, source.getWidth(), source.getHeight());
        if (app.canvasSpacer == null || app.canvasSpacer.getWidth() <= 0 || app.canvasSpacer.getHeight() <= 0) return full;
        RectF spacer = Popups.bounds(this, app.canvasSpacer);
        if (viewportBitmap == null) {
            Matrix inv = new Matrix();
            if (pageToView.invert(inv)) inv.mapRect(spacer);
        }
        Rect visible = new Rect((int)Math.ceil(spacer.left), (int)Math.ceil(spacer.top),
                (int)Math.floor(spacer.right), (int)Math.floor(spacer.bottom));
        if (!visible.intersect(full)) visible.setEmpty();
        return visible;
    }
    private void renderAll() {
        if (display == null) return;
        brushCursor.forget();
        display.eraseColor(Color.WHITE);
        if (document != null) {
            ViewportBitmap.compose(document, display, viewportBitmap == null);
            guideRenderer.applyToBitmap(document, display, viewportBitmap == null);
            drawMask();
            document.clearDirty();
        }
        pending.clear();
        if (selectionPreview != null) selectionPreview.showAll(display, viewportBitmap != null);
        if (textPreview != null) textPreview.showAll(display, viewportBitmap != null);
        if (floatingShape != null && shapeStroke != null) shapeStroke.showAll(floatingShape, display, viewportBitmap != null);
        if (viewportBitmap != null) viewportBitmap.update(display, pageToView, null);
        redrawGuide();
    }
    /** Draws the masking fluid's hatching over the freshly composed page. */
    private void drawMask() {
        if (!document.hasMask()) return;
        int hatch = ToneDocument.HATCH;
        // Visit only the pixels on the lines: each row's lines start where x + y is a multiple of the spacing.
        for (int y = 0; y < document.height; y++)
            for (int start = (hatch - y % hatch) % hatch - hatch; start < document.width; start += hatch)
                for (int x = Math.max(0, start); x < Math.min(document.width, start + ToneDocument.HATCH_LINE); x++) {
                    int line = document.maskHatch(x, y);
                    if (line >= 0) display.setPixel(x, y, line == 0 ? Color.BLACK : Color.WHITE);
                }
    }
    /** Rebuild size-dependent display resources after canvas expansion or its undo. */
    void canvasResized() {
        disconnectDisplay(); ensureDisplay(); updateViewport(); renderAll(); invalidate(); post(this::connectDisplay);
    }
    boolean blocksFingerGesture() {
        return pointer!=-1 || pickPointer!=-1 || fillGesture || hasGradient()
                || SystemClock.uptimeMillis()<penGuardUntil;
    }
    /** Re-renders the document's changed area and queues it for presentation. */
    void renderDirty() {
        if (document == null || display == null) return;
        int[] bounds = document.dirty();
        if (bounds == null) return;
        // The guide's saved background must not cover the newly rendered artwork.
        brushCursor.erase(presented(), this::queueView);
        sizeOverlay.erase(presented(), this::queueView);
        boolean guided = !guide.isEmpty();
        eraseGuide();
        Rect dirty = new Rect(Math.max(0, bounds[0] - 2), Math.max(0, bounds[1] - 2),
                Math.min(document.width, bounds[2] + 2), Math.min(document.height, bounds[3] + 2));
        if (dirty.intersect(0, 0, display.getWidth(), display.getHeight())) {
            render(dirty);
            queue(dirty);
        }
        document.clearDirty();
        if (guided) drawGuide();
    }
    /** Queues page pixels that are already up to date in {@link #display}. */
    private void queue(Rect pageArea) {
        queueView(viewportBitmap == null ? pageArea : viewportBitmap.update(display, pageToView, pageArea));
    }
    private void render(Rect dirty) {
        int width = dirty.width();
        int strip = Math.min(dirty.height(), 64);
        int count = width * strip;
        if (renderPixels.length < count) renderPixels = new int[count];
        DrawingGuide.Config g = document.guide();
        byte[] guideMask = g.visible ? guideRenderer.mask(g, document.width, document.height) : null;
        for (int top = dirty.top; top < dirty.bottom; top += strip) {
            int h = Math.min(strip, dirty.bottom - top);
            if (guideMask == null) {
                if (viewportBitmap == null) document.render(renderPixels, dirty.left, top, width, h);
                else for (int y = top, i = 0; y < top + h; y++) for (int x = dirty.left; x < dirty.right; x++) {
                    int hatch = document.maskHatch(x, y), tone = hatch >= 0 ? hatch : document.compositeTone(x, y);
                    renderPixels[i++] = Color.rgb(tone, tone, tone);
                }
            } else {
                DrawingGuideRenderer.renderRect(document, g, guideMask, renderPixels,
                        dirty.left, top, width, h, viewportBitmap == null);
            }
            display.setPixels(renderPixels, 0, width, dirty.left, top, width, h);
        }
    }
    @Override protected void onDraw(Canvas canvas) {
        drawCount++;
        canvas.drawColor(Color.WHITE);
        if (viewportBitmap != null) canvas.drawBitmap(viewportBitmap.bitmap, 0, 0, null);
        else if (display != null) canvas.drawBitmap(display, pageToView, null);
    }
    private boolean showsGradientGuide() { return (fillGesture && fillGradient != ToolSettings.Gradient.FLAT) || gradientWaiting; }
    /** Page points as presented: the unzoomed page raster is only rotated (never scaled) relative to the view. */
    private float[] presentedPoints(float[] page, int count) {
        float[] points = java.util.Arrays.copyOf(page, 2 * count);
        if (viewportBitmap != null) pageToView.mapPoints(points);
        return points;
    }
    /** Draws the gradient's direction line in place of whatever guide was shown. */
    private void drawGradientGuide() {
        eraseGuide();
        if (presented() == null) return;
        float[] axis = presentedPoints(new float[]{fillStartX, fillStartY, fillEndX, fillEndY}, 2);
        guide.add(presented(), axis, 2, false, axis, dp(4), this::queueView);
    }
    /** Draws the guide the current gesture shows, if any, in place of whatever was shown. */
    private void drawGuide() {
        if (showsGradientGuide()) drawGradientGuide();
        else if (lassoCount > 0) { eraseGuide(); lassoShown = 0; lassoDashOffset = 0f; drawLasso(); }
        else if (textPathCount > 0) { eraseGuide(); textPathShown = 0; textPathDashOffset = 0f; drawTextPathCapture(); }
        else if (selection != null) drawSelectionFrame();
        else if (floatingText != null) drawTextFrame();
        else if (floatingShape != null) drawShapeFrame();
        else if (editingGuide && document != null && document.guide().visible) drawGridEditHandles();
        else eraseGuide();
    }
    /** Draws interactive vanishing-point / origin handles for Edit Grid mode. */
    private void drawGridEditHandles() {
        eraseGuide();
        Bitmap target = presented();
        if (target == null || document == null) return;
        java.util.List<DrawingGuide.Handle> handles = document.guide().handles(document.width, document.height);
        float radius = dp(11);
        for (DrawingGuide.Handle h : handles) {
            float[] pt = presentedPoints(new float[]{h.x, h.y}, 1);
            if (pt[0] < -radius * 3 || pt[1] < -radius * 3
                    || pt[0] > target.getWidth() + radius * 3 || pt[1] > target.getHeight() + radius * 3) continue;
            guide.addHandle(target, pt[0], pt[1], radius, h.label, this::queueView);
        }
    }
    /** Lightweight fast-binary wireframe + handle preview while dragging a guide handle. */
    private void drawGridDragPreview() {
        eraseGuide();
        Bitmap target = presented();
        if (target == null || document == null) return;
        DrawingGuide.Config c = document.guide().materialize(document.width, document.height);
        float w = document.width, h = document.height;
        switch (c.type) {
            case ORTHOGONAL:
            case ISOMETRIC: {
                double rad = Math.toRadians(c.type == DrawingGuide.Type.ISOMETRIC ? c.isoAngleDeg : c.angleDeg);
                float cos = (float) Math.cos(rad), sin = (float) Math.sin(rad);
                float arm = Math.min(w, h) * 0.25f;
                float[] axisA = presentedPoints(new float[]{c.originX - cos * arm, c.originY - sin * arm,
                        c.originX + cos * arm, c.originY + sin * arm}, 2);
                guide.add(target, axisA, 2, false, null, 0f, this::queueView);
                float bx = c.type == DrawingGuide.Type.ISOMETRIC ? -cos : -sin;
                float by = c.type == DrawingGuide.Type.ISOMETRIC ? sin : cos;
                float[] axisB = presentedPoints(new float[]{c.originX - bx * arm, c.originY - by * arm,
                        c.originX + bx * arm, c.originY + by * arm}, 2);
                guide.add(target, axisB, 2, false, null, 0f, this::queueView);
                break;
            }
            case CURVILINEAR: {
                int segs = 24;
                float[] ring = new float[segs * 2];
                for (int i = 0; i < segs; i++) {
                    double a = i * (2.0 * Math.PI / segs);
                    ring[2 * i] = c.originX + (float) Math.cos(a) * c.radius;
                    ring[2 * i + 1] = c.originY + (float) Math.sin(a) * c.radius;
                }
                guide.add(target, presentedPoints(ring, segs), segs, true, null, 0f, this::queueView);
                break;
            }
            case PERSPECTIVE_1PT:
            case PERSPECTIVE_2PT:
            case PERSPECTIVE_3PT: {
                float[] hAxis = c.horizonAxis();
                float hx = c.type == DrawingGuide.Type.PERSPECTIVE_1PT ? c.vp1X : (c.vp1X + c.vp2X) * 0.5f;
                float hy = c.type == DrawingGuide.Type.PERSPECTIVE_1PT ? c.vp1Y : (c.vp1Y + c.vp2Y) * 0.5f;
                float span = (float) Math.hypot(w, h);
                float[] horizon = presentedPoints(new float[]{hx - hAxis[0] * span, hy - hAxis[1] * span,
                        hx + hAxis[0] * span, hy + hAxis[1] * span}, 2);
                guide.add(target, horizon, 2, false, null, 0f, this::queueView);
                break;
            }
        }
        java.util.List<DrawingGuide.Handle> handles = c.handles(document.width, document.height);
        float radius = dp(11);
        for (DrawingGuide.Handle handle : handles) {
            float[] pt = presentedPoints(new float[]{handle.x, handle.y}, 1);
            if (pt[0] < -radius * 3 || pt[1] < -radius * 3
                    || pt[0] > target.getWidth() + radius * 3 || pt[1] > target.getHeight() + radius * 3) continue;
            guide.addHandle(target, pt[0], pt[1], radius, handle.label, this::queueView);
        }
    }
    /** Updates the page's drawing guide visual immediately and refreshes the display. */
    void refreshGuideDisplay() {
        if (document == null || display == null) return;
        renderAll();
        if (app.gridPopup != null || direct == null) {
            invalidate();
        } else {
            queue(new Rect(0, 0, document.width, document.height));
            flush(true);
        }
    }
    /** Enters or exits on-canvas Edit Grid handle mode. */
    void setEditingGuide(boolean editing) {
        if (editingGuide == editing) return;
        if (editing) finishStroke();
        editingGuide = editing;
        guideHandle = DrawingGuide.HANDLE_NONE;
        guidePointer = -1;
        if (editing && document != null && !document.guide().visible) {
            document.setGuide(document.guide().withVisible(true, document.width, document.height));
            app.refreshGridUi();
            refreshGuideDisplay();
        } else {
            drawGuide();
            flush(true);
        }
    }
    /** Restores the pixels under the guide and queues them. */
    private void eraseGuide() { if (presented() != null) guide.erase(presented(), this::queueView); }
    /** Draws the guide again after a re-render replaced the raster under it. */
    private void redrawGuide() { guide.forget(); drawGuide(); }
    /** Removes the guide from the screen. */
    private void clearGradientGuide() { eraseGuide(); flush(true); }

    // Direct e-ink presentation

    /** Starts direct presentation and native pen input once nothing covers the canvas. */
    void connectDisplay() {
        scheduleWet();
        if (app.canvasCovered() || !app.resumed || !hasWindowFocus() || app.loading || display == null || direct != null) return;
        // Standard Android drawing leaves the firmware pen and e-ink interfaces untouched.
        if (!FastEink.enabled()) return;
        if (isLayoutRequested() || app.root.isLayoutRequested() || app.orientationFrame.isLayoutRequested()
                || app.previewFrame.isLayoutRequested()) return;
        try {
            if (!input.prepareDocumentCanvas()) throw new IllegalStateException(input.status);
            direct = viewportBitmap == null ? Session.forView(this, display, pageToView, Mode.GRAY)
                    : Session.forView(this, viewportBitmap.bitmap, new Matrix(), Mode.GRAY);
            connectedAt = SystemClock.uptimeMillis();
            refreshFastInk();
            if (selection != null && selectionHandle == FloatingSelection.NONE) startSelectionMarch();
        } catch (RuntimeException | LinkageError error) {
            Log.w(ProbeActivity.TAG, "Using Android drawing presentation", error);
            displayFailed();
        }
    }
    /** Tries the fast display again shortly, unless it has failed {@link #DISPLAY_ATTEMPTS} times running. */
    private void displayFailed() {
        // A session that ran steadily before failing starts a new count.
        if (connectedAt != 0 && SystemClock.uptimeMillis() - connectedAt > STEADY_MS) displayFailures = 0;
        connectedAt = 0;
        if (++displayFailures < DISPLAY_ATTEMPTS) { postDelayed(reconnect, RECONNECT_MS); return; }
        if (!fallbackNotice) { app.message("Fast display unavailable; using standard drawing. Reopen the app to retry."); fallbackNotice = true; }
    }
    void disconnectDisplay() {
        clearHoverCursor();
        hideSizeOverlay();
        cancelWetCallback();
        removeCallbacks(marchTick); marching = false;
        removeCallbacks(retry);
        removeCallbacks(reconnect);
        previewActive = false;
        forceGrayRefresh = false;
        if (previewDirect != null) { previewDirect.close(); previewDirect = null; previewArea.setEmpty(); }
        if (direct != null) { direct.close(); direct = null; }
        input.disable();
    }
    void present() { flush(true); }
    /**
     * Removes fast ink a closed popup left over the canvas. The Nomad keeps pen-plane
     * (mode 9) pixels through Android redraws and panel refreshes, so blank that plane
     * here and show the canvas again through the gray session once it is connected.
     */
    void eraseFastInk(RectF panelArea) {
        if (panelArea.isEmpty()) return;
        Rect area = new Rect(); panelArea.roundOut(area);
        Bitmap white = Bitmap.createBitmap(area.width(), area.height(), Bitmap.Config.ARGB_8888);
        white.eraseColor(Color.WHITE);
        Session blank = null;
        try {
            Matrix toPanel = new Matrix(); toPanel.setTranslate(area.left, area.top);
            blank = Session.forPanel(white, toPanel, Mode.FAST_BINARY);
            blank.refresh(white, new Rect(0, 0, area.width(), area.height()));
        } catch (RuntimeException | LinkageError error) {
            Log.w(ProbeActivity.TAG, "Fast ink stays until the canvas redraws", error);
        } finally {
            if (blank != null) blank.close();
            white.recycle();
        }
        fastInk.union(panelArea);
        refreshFastInk();
    }
    private void refreshFastInk() {
        if (fastInk.isEmpty() || direct == null) return;
        Matrix toPanel = new Matrix(viewportBitmap == null ? pageToView : new Matrix());
        toPanel.postConcat(PanelCoordinates.fromView(this));
        Matrix fromPanel = new Matrix();
        if (!toPanel.invert(fromPanel)) return;
        RectF mapped = new RectF(fastInk); fromPanel.mapRect(mapped);
        Rect area = new Rect(); mapped.roundOut(area);
        Bitmap source = presented();
        if (!area.intersect(presentedVisibleBounds())) { fastInk.setEmpty(); return; }
        flush(true);
        // Forced: the software pixels are unchanged, only the panel's are stale.
        if (direct.refresh(source, area) == Session.BUSY) { postDelayed(this::refreshFastInk, 8); return; }
        fastInk.setEmpty(); fastInkRefreshes++;
    }
    /**
     * Presents a moving preview (a shape or the gradient guide) through the Nomad's fast
     * black/white pen path, like the color bar. Gray-mode frames queue on the Nomad, so a
     * preview there trails the pen and leaves copies behind. The canvas raster is binary
     * dots throughout. Fast pixels do not survive a panel refresh, so
     * {@link #endFastPreview} presents the final pixels through {@link #direct}.
     */
    private void beginFastPreview() {
        if (direct == null || previewActive || !FastEink.supportsFastBinary()) return;
        flush(true);
        if (previewDirect == null) {
            try { previewDirect = Session.forView(this, presented(), viewportBitmap == null ? pageToView : new Matrix(), Mode.FAST_BINARY); }
            catch (RuntimeException | LinkageError error) { Log.w(ProbeActivity.TAG, "Previews use gray display", error); return; }
        }
        previewActive = true;
    }
    private void endFastPreview() {
        if (!previewActive) return;
        flush(true);
        previewActive = false;
        if (!previewArea.isEmpty()) {
            forceGrayRefresh = true;
            queueView(previewArea); previewArea.setEmpty();
            flush(true);
        }
    }
    private void queueView(Rect r) { pending.add(r.left, r.top, r.right, r.bottom); }
    /** Drops the cached fast session after an error, returning any shown area to {@link #direct}. */
    private void closeFastPreview() {
        previewActive = false;
        if (previewDirect != null) { previewDirect.close(); previewDirect = null; }
        if (!previewArea.isEmpty()) {
            forceGrayRefresh = true;
            queueView(previewArea); previewArea.setEmpty();
        }
    }
    /** Finishes the gesture, sets wet paint and releases the panel, e.g. before a panel covers the canvas. */
    void suspend() { finishStroke(); cancelBrushSizeMode(); dryWet(); disconnectDisplay(); }
    private void flush(boolean force) {
        if (pending.isEmpty()) return;
        long elapsed = SystemClock.uptimeMillis() - lastPresent;
        if (!force && elapsed < 8) {
            // A pressure-only event may be the last event for a while.
            // Flush its pixels when the coalescing window ends.
            removeCallbacks(retry);
            postDelayed(retry, 8 - elapsed);
            return;
        }
        removeCallbacks(retry);
        if (direct == null) { invalidate(); pending.clear(); forceGrayRefresh = false; return; }
        Session target = previewActive && previewDirect != null ? previewDirect : direct;
        Rect clip = presentedVisibleBounds();
        try {
            while (!pending.isEmpty()) {
                int[] patch = pending.first();
                presenting.set(patch[0], patch[1], patch[2], patch[3]);
                if (!presenting.intersect(clip)) { pending.removeFirst(); continue; }
                int result = (target == previewDirect || forceGrayRefresh)
                        ? target.refresh(presented(), presenting)
                        : target.present(presented(), presenting);
                lastPresent = SystemClock.uptimeMillis();
                if (result == Session.BUSY) {
                    if (++retries < 120) { postDelayed(retry, 8); return; }
                    throw new IllegalStateException("Display remained busy");
                }
                if (target == previewDirect) previewArea.union(presenting);
                pending.removeFirst(); retries = 0;
            }
            if (target == direct) forceGrayRefresh = false;
        } catch (RuntimeException error) {
            if (target == previewDirect) {
                // Keep the canvas on the gray session; only the preview loses its speed.
                Log.w(ProbeActivity.TAG, "Fast preview failed", error);
                closeFastPreview(); retries = 0; flush(true); return;
            }
            Log.e(ProbeActivity.TAG, "Direct display failed", error);
            disconnectDisplay(); invalidate(); pending.clear();
            displayFailed();
        }
    }

    // Input

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (app.paletteEditor != null || app.loading || document == null || fill != null || gradientCommit
                || !app.resumed || !hasWindowFocus()) return true;
        if (handleBrushSizeTouch(event)) return true;
        if (historyTap(event)) return true;
        if (navigationGesture(event)) return true;
        if (editingGuide) { handleGuideEditTouch(event); return true; }
        if (app.pickingShade || pickPointer != -1) { sampleShadeGesture(event); return true; }
        if (hasGradient()) return true;
        if (fillGesture) { continueFillGesture(event); return true; }
        if (capturingTextPath) { handleTextPathTouch(event); return true; }
        if (textHandle != FloatingSelection.NONE) { continueTextDrag(event); return true; }
        if (stampDragging || (shapeStroke != null && (floatingShape == null || shapeHandle != FloatingShape.NONE))) { continueShape(event); return true; }
        if (lassoCount > 0 || selectionHandle != FloatingSelection.NONE) { continueSelection(event); return true; }
        long inputStart = System.nanoTime();
        long eventAge = Math.max(0, SystemClock.uptimeMillis() - event.getEventTime());
        boolean drawingInput = false;
        int action = event.getActionMasked(), index = event.getActionIndex();
        if ((action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN)
                && pointer == -1 && isPen(event, index)) {
            if (!penDown(event, index)) return true;
            drawingInput = stroke != null;
            if (!drawingInput) return true;
        } else if (action == MotionEvent.ACTION_MOVE || action == MotionEvent.ACTION_UP
                || action == MotionEvent.ACTION_POINTER_UP) {
            int p = event.findPointerIndex(pointer);
            if (p >= 0 && stroke != null && (action == MotionEvent.ACTION_MOVE || event.getPointerId(index) == pointer)) {
                drawingInput = true;
                for (int h = 0; h < event.getHistorySize(); h++) sampleEvent(event, p, h);
                if (action == MotionEvent.ACTION_MOVE) sampleEvent(event, p, -1);
            }
        }
        renderDirty();
        if (cursorStrokeActive && stroke != null && presented() != null) drawLiveCursor();
        flush(false);
        if (drawingInput) wetBudget.input(System.nanoTime() - inputStart, eventAge, SystemClock.uptimeMillis());
        scheduleWet();
        if (stroke != null && (action == MotionEvent.ACTION_CANCEL || pointerUp(event, pointer))) finishStroke();
        return true;
    }
    /**
     * Starts the selected tool's gesture at a pen-down inside the page.
     * @return false if the pen-down was refused
     */
    private boolean penDown(MotionEvent event, int index) {
        clearHoverCursor();
        pagePoint(event.getX(index), event.getY(index));
        if (selection != null) {
            float[] knob = selectionKnob();
            float[] trash = selectionTrash(knob);
            float[] copy = selectionCopy(knob, trash);
            float[] paste = selectionPaste(knob, trash, copy);
            float[] lock = selectionLock(knob, trash, copy, paste);
            float reach = dp(24) / pageScale();
            if (lock != null && Math.hypot(samplePoint[0] - lock[0], samplePoint[1] - lock[1]) <= reach) {
                toggleSelectionProportionLock();
                return false;
            }
            int handle = selection.hit(samplePoint[0], samplePoint[1], knob, trash, copy, paste, reach);
            if (handle == FloatingSelection.DELETE) { deleteSelection(); return false; }
            if (handle == FloatingSelection.COPY) { copySelection(); return false; }
            if (handle == FloatingSelection.PASTE) { pasteSelection(); return false; }
            if (handle != FloatingSelection.NONE) { grabSelection(event, index, handle); return true; }
            placeSelection();
            if (app.library == null || !app.library.current().tool.selects) return false;
        }
        if (floatingText != null) {
            return handleFloatingTextPenDown(event, index);
        }
        if (floatingShape != null) {
            float[] knob = shapeKnob();
            float reach = dp(24) / pageScale();
            float[] lock = floatingShape.lockBadge(knob, dp(36) / pageScale());
            if (lock != null && Math.hypot(samplePoint[0] - lock[0], samplePoint[1] - lock[1]) <= reach) {
                toggleShapeProportionLock();
                return true;
            }
            int handle = floatingShape.hit(samplePoint[0], samplePoint[1], knob, reach);
            if (handle >= 0) { grabShape(event, index, handle); return true; }
            // Ignore brief EMR nib-bounce taps on pen-up.
            if (SystemClock.uptimeMillis() < shapeReleaseUntil) return false;
            commitShape();
            return false;
        }
        if (samplePoint[0] < 0 || samplePoint[1] < 0
                || samplePoint[0] >= document.width || samplePoint[1] >= document.height) return false;
        PaintState paint = app.paint;
        // Masking fluid lies over every layer, hidden ones too.
        boolean fluid = paint.maskingFluid;
        if (!fluid && !document.layerVisible(document.activeLayer())) {
            app.message("This layer is hidden. Open Layers to show it or select another layer."); return false;
        }
        // A stylus's eraser end, or a stroke begun with its side button held, erases with
        // the Eraser tool, whatever tool is selected.
        boolean penEraser = event.getToolType(index) == MotionEvent.TOOL_TYPE_ERASER
                || (event.getButtonState() & MotionEvent.BUTTON_STYLUS_PRIMARY) != 0;
        ToolSettings settings = penEraser ? app.library.builtin(ToolSettings.Tool.ERASER) : app.library.current();
        if (settings.tool == ToolSettings.Tool.LASSO) { beginLasso(event, index); return true; }
        boolean erasing = paint.eraseMode && settings.supportsEraseMode();
        // Brushes paint into a wet canvas; the brush pens, and brushes, shapes and fills in
        // watercolor mode, bring their own water, which on a dry canvas wets only where it lands.
        // Masking fluid is laid dry, opaque and in full.
        boolean watercolor = !erasing && !fluid && paint.transparentPaint && paint.watercolor;
        washing = watercolor && (settings.tool == ToolSettings.Tool.SHAPES || settings.tool == ToolSettings.Tool.FILL);
        boolean wets = !erasing && !fluid && (settings.tool.water || washing
                || settings.isBrush() && (paint.wetCanvas || watercolor));
        if (!wets || wet != null && wet.coversCanvas() != paint.wetCanvas) dryWet();
        if (wets) wetPaint();
        document.paintMaskingFluid(fluid);
        pointer = event.getPointerId(index);
        getParent().requestDisallowInterceptTouchEvent(true);
        int gray = fluid ? 0 : paint.gray, shade = erasing ? ToneDocument.ERASE : gray;
        if (settings.tool == ToolSettings.Tool.SHAPES) { beginShape(settings, shade); return true; }
        if (settings.tool == ToolSettings.Tool.FILL) { beginFill(settings, shade); return true; }
        cancelWetCallback();
        // With opaque paint the wet brush pen keeps the selected ink: each stroke starts dipped in it again.
        if (settings.holdsInk() && !paint.transparentPaint && !erasing) paint.brushInk.load(gray);
        boolean calligraphy = app.isActiveCalligraphyPen();
        float downX = 0f, downY = 1f;
        if (calligraphy) {
            float[] downVec = {0f, 1f};
            viewToPage.mapVectors(downVec);
            downX = downVec[0];
            downY = downVec[1];
        }
        stroke = ToolStrokes.create(document, settings, gray, wet, paint.transparentPaint && !fluid, erasing,
                app.prefs.smoothEdges() || app.isActiveSmoothBrush(),
                settings.tool.flowing ? (settings.holdsInk() ? paint.brushInk : null) : watercolor ? paint.brushLoad : null,
                calligraphy, downX, downY, app.activeDryMode(), app.isActiveTiltPencil());
        if (app.brushSizeSliders != null) app.brushSizeSliders.onStrokeActiveChanged(true);
        strokeGuide.begin(document.guide(), document.width, document.height,
                samplePoint[0], samplePoint[1], dp(8) / pageScale());
        if (settings.effectiveCursorMode(app.prefs.brushCursorMode()) == ToolSettings.CursorMode.DRAWING) {
            cursorStrokeActive = true;
            cursorStrokeSettings = settings;
            beginFastPreview();
        }
        // Supernote encodes signed X degrees in ORIENTATION, Y in TILT.
        sampleEvent(event, index, -1);
        return true;
    }
    /** The pointer is a stylus tip or eraser end. */
    private static boolean isPen(MotionEvent event, int index) {
        int type = event.getToolType(index);
        return type == MotionEvent.TOOL_TYPE_STYLUS || type == MotionEvent.TOOL_TYPE_ERASER;
    }
    /** A pen stroke, shape or fill drag is in progress. */
    boolean penActive() { return pointer != -1; }
    private void pagePoint(float x, float y) {
        samplePoint[0] = x; samplePoint[1] = y;
        if (!unscaledPage) viewToPage.mapPoints(samplePoint);
    }
    @Override public boolean onHoverEvent(MotionEvent event) {
        if (!isPen(event, 0)) { clearHoverCursor(); return true; }
        penGuardUntil = SystemClock.uptimeMillis()+250;
        if (event.getActionMasked() == MotionEvent.ACTION_HOVER_EXIT) {
            sizeGesture.onPenHoverExit(event.getEventTime());
            if (sizeGesture.isArmedOrDragging() && !sizeGesture.isDragging()) {
                scheduleSizeIdleExpire();
            }
        } else if (pointer == -1 && pickPointer == -1 && !fillGesture && !hasGradient()
                && selection == null && floatingText == null && floatingShape == null && !capturingTextPath && !app.pickingShade && !app.canvasCovered()
                && app.resumed && hasWindowFocus() && presented() != null) {
            boolean newlyArmed = sizeGesture.onPenHover(event.getEventTime(), app.library.current(),
                    app.isActiveMonoline(), app.activeNoteProfile(), app.isActiveTechnicalPencil(),
                    app.isActiveTechnicalFineliner());
            if (newlyArmed) {
                cancelSizeHoldTimer();
                fingerTaps.reset();
                touchBlocked = true;
                endNavigation();
                clearHoverCursor();
                lockSizeOverlayPosition();
                drawSizeOverlay(true);
                scheduleSizeIdleExpire();
                return true;
            }
            if (sizeGesture.isArmedOrDragging()) {
                scheduleSizeIdleExpire();
                clearHoverCursor();
                return true;
            }
        }
        if (navigating) { touchBlocked = true; endNavigation(); }
        if (event.getActionMasked() == MotionEvent.ACTION_HOVER_EXIT
                || app.paletteEditor != null || app.loading || document == null || fill != null || gradientCommit
                || !app.resumed || !hasWindowFocus() || app.canvasCovered() || app.pickingShade || pickPointer != -1
                || pointer != -1 || selection != null || floatingText != null || floatingShape != null || capturingTextPath || hasGradient() || navigating
                || presented() == null) {
            clearHoverCursor();
            return true;
        }
        ToolSettings settings = activeCursorSettings(event, 0);
        if (settings.effectiveCursorMode(app.prefs.brushCursorMode()) == ToolSettings.CursorMode.OFF) {
            clearHoverCursor();
            return true;
        }
        pagePoint(event.getX(0), event.getY(0));
        if (samplePoint[0] < 0 || samplePoint[1] < 0
                || samplePoint[0] >= document.width || samplePoint[1] >= document.height) {
            clearHoverCursor();
            return true;
        }
        decodeTilt(event, 0, -1, tiltOut);
        float angle = cursorPageAngle(settings, tiltOut[0], tiltOut[1]);
        lastCursorAngle = angle;
        if (brushCursor.isVisible() && Math.hypot(samplePoint[0] - lastCursorX, samplePoint[1] - lastCursorY) < 2f
                && Math.abs(BrushDirection.delta(hoverPendingAngle, angle)) < 2f) {
            return true;
        }
        hoverPendingX = samplePoint[0];
        hoverPendingY = samplePoint[1];
        hoverPendingAngle = angle;
        hoverPendingSettings = settings;
        long now = SystemClock.uptimeMillis();
        long wait = 0;
        long sinceStroke = now - lastStrokeEndedMs;
        if (sinceStroke < HOVER_AFTER_STROKE_MS) wait = HOVER_AFTER_STROKE_MS - sinceStroke;
        long sinceDraw = now - lastCursorDrawMs;
        if (sinceDraw < 16) wait = Math.max(wait, 16 - sinceDraw);
        if (wait > 0) {
            if (!hoverScheduled) {
                hoverScheduled = true;
                postDelayed(hoverFlush, wait);
            }
            return true;
        }
        flushPendingHover();
        return true;
    }
    private ToolSettings activeCursorSettings(MotionEvent event, int index) {
        boolean penEraser = event.getToolType(index) == MotionEvent.TOOL_TYPE_ERASER
                || (event.getButtonState() & MotionEvent.BUTTON_STYLUS_PRIMARY) != 0;
        return penEraser ? app.library.builtin(ToolSettings.Tool.ERASER) : app.library.current();
    }
    private float cursorPageAngle(ToolSettings settings, float tiltX, float tiltY) {
        if (settings.followsTilt()) return BrushDirection.resolve(tiltX, tiltY, settings.angle, lastCursorAngle);
        return settings.head != ToolSettings.Head.ROUND ? settings.angle : 0f;
    }
    private float presentedAngle(float pageAngle) {
        if (viewportBitmap == null) return pageAngle;
        double rad = Math.toRadians(pageAngle);
        float[] vec = {(float) Math.cos(rad), (float) Math.sin(rad)};
        pageToView.mapVectors(vec);
        return (float) Math.toDegrees(Math.atan2(vec[1], vec[0]));
    }
    private void flushPendingHover() {
        hoverScheduled = false;
        removeCallbacks(hoverFlush);
        if (hoverPendingSettings == null || presented() == null || pointer != -1 || !app.resumed || !hasWindowFocus()) return;
        if (!hoverPreviewActive && !previewActive) {
            beginFastPreview();
            hoverPreviewActive = previewActive;
        }
        float[] pt = presentedPoints(new float[]{hoverPendingX, hoverPendingY}, 1);
        float scale = viewportBitmap == null ? 1f : pageScale();
        brushCursor.erase(presented(), this::queueView);
        brushCursor.showHover(presented(), pt[0], pt[1], scale, presentedAngle(hoverPendingAngle),
                hoverPendingSettings, app.prefs.brushCursorThickness(), this::queueView);
        lastCursorX = hoverPendingX;
        lastCursorY = hoverPendingY;
        lastCursorDrawMs = SystemClock.uptimeMillis();
        flush(true);
    }
    private void clearHoverCursor() {
        hoverScheduled = false;
        removeCallbacks(hoverFlush);
        hoverPendingSettings = null;
        lastCursorX = Float.NaN;
        lastCursorY = Float.NaN;
        boolean hadCursor = brushCursor.isVisible();
        if (hadCursor && presented() != null) brushCursor.erase(presented(), this::queueView);
        if (hoverPreviewActive) {
            hoverPreviewActive = false;
            endFastPreview();
        } else if (hadCursor) {
            flush(true);
        }
    }

    // Brush size configuration gesture (2/3-finger hold + horizontal pen drag)

    private boolean handleBrushSizeTouch(MotionEvent event) {
        if (pointer != -1 || pickPointer != -1 || fillGesture || hasGradient()
                || selection != null || floatingShape != null || app.pickingShade || app.busy()) {
            if (sizeGesture.isOverlayVisible() || sizePenPointer != -1) cancelBrushSizeMode();
            return false;
        }
        int action = event.getActionMasked(), index = event.getActionIndex();
        if (sizePenPointer != -1) {
            int p = event.findPointerIndex(sizePenPointer);
            if (sizeValueTap != 0) {
                if (action == MotionEvent.ACTION_CANCEL) {
                    cancelBrushSizeMode();
                    return true;
                }
                if (action == MotionEvent.ACTION_UP
                        || (action == MotionEvent.ACTION_POINTER_UP && event.getPointerId(index) == sizePenPointer)) {
                    int tap = sizeValueTap;
                    BrushSizeGesture.Target target = sizeGesture.target();
                    int angle = sizeGesture.currentAngle();
                    cancelBrushSizeMode();
                    if (tap == 1) {
                        BrushValueKeypadDialog.showSize(app, target, app.library.current(),
                                app.activeNoteProfile(), app.isActiveTechnicalPencil(),
                                app.isActiveTechnicalFineliner());
                    } else if (tap == 2) {
                        BrushValueKeypadDialog.showAngle(app, target, angle);
                    }
                    return true;
                }
                return true;
            }
            if (action == MotionEvent.ACTION_MOVE && p >= 0) {
                if (sizeGesture.onPenMove(event.getX(p), event.getY(p), sizeDragPxPerStep())) {
                    drawSizeOverlay(false);
                }
                return true;
            }
            if (action == MotionEvent.ACTION_CANCEL) {
                cancelBrushSizeMode();
                return true;
            }
            if (action == MotionEvent.ACTION_UP
                    || (action == MotionEvent.ACTION_POINTER_UP && event.getPointerId(index) == sizePenPointer)) {
                commitBrushSizeMode();
                return true;
            }
            return true;
        }
        if ((action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) && isPen(event, index)) {
            float penX = event.getX(index), penY = event.getY(index);
            if (sizeGesture.isOverlayVisible()) {
                if (sizeOverlay.hitAngleValue(penX, penY)) {
                    sizeValueTap = 2;
                    sizePenPointer = event.getPointerId(index);
                    cancelSizeHoldTimer();
                    removeCallbacks(sizeHoverExpireCheck);
                    getParent().requestDisallowInterceptTouchEvent(true);
                    return true;
                }
                if (sizeOverlay.hitSizeValue(penX, penY)) {
                    sizeValueTap = 1;
                    sizePenPointer = event.getPointerId(index);
                    cancelSizeHoldTimer();
                    removeCallbacks(sizeHoverExpireCheck);
                    getParent().requestDisallowInterceptTouchEvent(true);
                    return true;
                }
            }
            boolean hitRotate = sizeOverlay.hitRotateKnob(penX, penY);
            if (sizeGesture.onPenDown(penX, penY, hitRotate,
                    sizeOverlay.rotatePivotViewX(), sizeOverlay.rotatePivotViewY(),
                    event.getEventTime(), app.library.current(),
                    app.isActiveMonoline(), app.activeNoteProfile(), app.isActiveTechnicalPencil(),
                    app.isActiveTechnicalFineliner())) {
                sizePenPointer = event.getPointerId(index);
                cancelSizeHoldTimer();
                removeCallbacks(sizeHoverExpireCheck);
                fingerTaps.reset();
                touchBlocked = true;
                endNavigation();
                clearHoverCursor();
                if (!sizeOverlayPosLocked) lockSizeOverlayPosition();
                getParent().requestDisallowInterceptTouchEvent(true);
                drawSizeOverlay(true);
                return true;
            }
            if (sizeGesture.isOverlayVisible()) cancelBrushSizeMode();
            return false;
        }
        if (!Ui.fingersOnly(event)) return sizeGesture.isArmedOrDragging();
        if (sizeGesture.state() == BrushSizeGesture.State.IDLE && SystemClock.uptimeMillis() < penGuardUntil) {
            return false;
        }
        int count = event.getPointerCount();
        int[] ids = new int[count];
        float[] xs = new float[count], ys = new float[count];
        for (int i = 0; i < count; i++) {
            ids[i] = event.getPointerId(i);
            xs[i] = event.getX(i);
            ys[i] = event.getY(i);
        }
        boolean consumed = sizeGesture.onFingerEvent(action, event.getEventTime(), ids, xs, ys, dp(24));
        BrushSizeGesture.State st = sizeGesture.state();
        if (st == BrushSizeGesture.State.TRACKING
                && (sizeGesture.fingerCount() == 2 || sizeGesture.fingerCount() == 3)) {
            if (!sizeHoldScheduled) {
                long delay = Math.max(1L, BrushSizeGesture.HOLD_MS - (SystemClock.uptimeMillis() - sizeGesture.holdStartMs()));
                sizeHoldScheduled = true;
                postDelayed(sizeHoldCheck, delay);
            }
        } else if (st == BrushSizeGesture.State.PENDING_PEN) {
            cancelSizeHoldTimer();
            removeCallbacks(sizeHoverExpireCheck);
            postDelayed(sizeHoverExpireCheck, BrushSizeGesture.CANCEL_TO_PEN_MS + 20);
        } else if (st == BrushSizeGesture.State.ARMED) {
            scheduleSizeIdleExpire();
        } else if (st == BrushSizeGesture.State.IDLE) {
            cancelSizeHoldTimer();
            removeCallbacks(sizeHoverExpireCheck);
            sizeOverlayPosLocked = false;
            if (sizeOverlay.isVisible() || sizePreviewActive) hideSizeOverlay();
        }
        return consumed;
    }

    private void cancelSizeHoldTimer() {
        sizeHoldScheduled = false;
        removeCallbacks(sizeHoldCheck);
    }

    private void checkSizeHold() {
        sizeHoldScheduled = false;
        if (document == null || !app.resumed || !hasWindowFocus() || app.canvasCovered() || app.busy()) return;
        if (sizeGesture.onHoldTimeout(SystemClock.uptimeMillis(), app.library.current(),
                app.isActiveMonoline(), app.activeNoteProfile(), app.isActiveTechnicalPencil(),
                app.isActiveTechnicalFineliner())) {
            fingerTaps.reset();
            touchBlocked = true;
            endNavigation();
            clearHoverCursor();
            lockSizeOverlayPosition();
            drawSizeOverlay(true);
            scheduleSizeIdleExpire();
        }
    }

    private void scheduleSizeIdleExpire() {
        removeCallbacks(sizeHoverExpireCheck);
        postDelayed(sizeHoverExpireCheck, sizeGesture.idleDismissMs() + 50);
    }

    private void checkSizeHoverExpire() {
        if (sizeGesture.onIdleTimeout(SystemClock.uptimeMillis())) {
            sizeOverlayPosLocked = false;
            hideSizeOverlay();
        }
    }

    private void lockSizeOverlayPosition() {
        float dp = getResources().getDisplayMetrics().density;
        float viewW = getWidth(), viewH = getHeight();
        float cardW = BrushSizeOverlay.cardWidth(viewW, dp);
        float cardH = BrushSizeOverlay.cardHeight(sizeGesture.canRotateNib(), dp);
        float[] pos = BrushSizeOverlay.chooseCardCenter(viewW, viewH, cardW, cardH, dp,
                sizeGesture.hasFingerBounds(),
                sizeGesture.fingersMinX(), sizeGesture.fingersMinY(),
                sizeGesture.fingersMaxX(), sizeGesture.fingersMaxY());
        sizeOverlayViewCx = pos[0];
        sizeOverlayViewCy = pos[1];
        sizeOverlayPosLocked = true;
    }

    private float sizeDragPxPerStep() {
        NotePenProfile note = app.activeNoteProfile();
        if ((note != null && note.hasWidthControls()) || app.isActiveTechnicalPencil() || app.isActiveTechnicalFineliner()) return dp(18);
        ToolSettings current = app.library.current();
        return current != null && current.head == ToolSettings.Head.FLAT ? dp(2.5f) : dp(3.5f);
    }

    private void runSizeOverlayFrame() {
        sizeOverlayFrameScheduled = false;
        if (!pending.isEmpty()) {
            sizeOverlayFrameScheduled = true;
            postDelayed(sizeOverlayFrame, 16);
            return;
        }
        drawSizeOverlay(true);
    }

    private void drawSizeOverlay(boolean immediate) {
        if (!sizeGesture.isOverlayVisible() || presented() == null) return;
        long now = SystemClock.uptimeMillis();
        if (!immediate && sizeOverlay.isVisible()) {
            long interval = previewActive ? 24L : 40L;
            long elapsed = now - lastSizeOverlayDrawMs;
            if (!pending.isEmpty() || elapsed < interval) {
                if (!sizeOverlayFrameScheduled) {
                    sizeOverlayFrameScheduled = true;
                    long delay = !pending.isEmpty() ? 16L : Math.max(8L, interval - elapsed);
                    postDelayed(sizeOverlayFrame, delay);
                }
                return;
            }
        }
        removeCallbacks(sizeOverlayFrame);
        sizeOverlayFrameScheduled = false;
        if (!sizePreviewActive && !previewActive) {
            beginFastPreview();
            sizePreviewActive = previewActive;
        }
        ToolSettings base = app.library.current();
        NotePenProfile activeNote = app.activeNoteProfile();
        boolean technicalPencil = app.isActiveTechnicalPencil();
        boolean technicalFineliner = app.isActiveTechnicalFineliner();
        NotePenProfile previewNote = null;
        ToolSettings previewSettings;
        if (activeNote != null && activeNote.hasWidthControls()) {
            previewNote = activeNote.copy();
            previewNote.setActiveStepIndex(sizeGesture.currentValue());
            previewSettings = previewNote.toToolSettings();
        } else if (technicalPencil) {
            int px = BrushCatalog.technicalWidthPx(sizeGesture.currentValue());
            previewSettings = base.size(px).minimum(px).options(px, true, false);
        } else if (technicalFineliner) {
            int px = BrushCatalog.finelinerWidthPx(sizeGesture.currentValue());
            previewSettings = base.size(px).minimum(px);
        } else {
            previewSettings = BrushSizeGesture.applySizeAndAngle(base, sizeGesture.target(),
                    sizeGesture.currentValue(), true, sizeGesture.currentAngle(), sizeGesture.canRotateNib());
        }
        if (!sizeOverlayPosLocked) lockSizeOverlayPosition();
        float viewCx = sizeOverlayViewCx, viewCy = sizeOverlayViewCy;
        float[] center = {viewCx, viewCy};
        int uprightDeg = 0;
        if (viewportBitmap == null) {
            viewToPage.mapPoints(center);
            if (pageRotation == Surface.ROTATION_90) uprightDeg = 90;
            else if (pageRotation == Surface.ROTATION_180) uprightDeg = 180;
            else if (pageRotation == Surface.ROTATION_270) uprightDeg = -90;
        }
        float scale = viewportBitmap == null ? 1f : pageScale();
        sizeOverlay.show(presented(), center[0], center[1], viewCx, viewCy,
                getResources().getDisplayMetrics().density, scale, uprightDeg, sizeGesture.target(),
                previewSettings, previewNote, technicalPencil, technicalFineliner, sizeGesture.canRotateNib(), sizeGesture.isRotatingNib(),
                sizeGesture.knobAngle(), sizeGesture.isDragging(), this::queueView);
        flush(true);
        lastSizeOverlayDrawMs = SystemClock.uptimeMillis();
    }

    private void hideSizeOverlay() {
        removeCallbacks(sizeOverlayFrame);
        sizeOverlayFrameScheduled = false;
        boolean had = sizeOverlay.isVisible();
        if (had && presented() != null) sizeOverlay.erase(presented(), this::queueView);
        if (sizePreviewActive) {
            sizePreviewActive = false;
            endFastPreview();
        } else if (had) {
            flush(true);
        }
    }

    private void commitBrushSizeMode() {
        BrushSizeGesture.Target target = sizeGesture.target();
        int value = sizeGesture.currentValue();
        boolean sizeChanged = sizeGesture.hasSizeChanged();
        int angle = sizeGesture.currentAngle();
        boolean angleChanged = sizeGesture.hasAngleChanged();
        sizePenPointer = -1;
        cancelSizeHoldTimer();
        removeCallbacks(sizeHoverExpireCheck);
        BrushSizeGesture.UpResult result = sizeGesture.onPenUp(SystemClock.uptimeMillis());
        getParent().requestDisallowInterceptTouchEvent(false);
        if (result == BrushSizeGesture.UpResult.STAY_OPEN) {
            drawSizeOverlay(true);
            scheduleSizeIdleExpire();
            return;
        }
        sizeOverlayPosLocked = false;
        hideSizeOverlay();
        if (sizeChanged || angleChanged) {
            app.commitBrushSizeAdjustment(target, value, sizeChanged, angle, angleChanged);
        }
    }

    private void cancelBrushSizeMode() {
        sizePenPointer = -1;
        sizeValueTap = 0;
        sizeOverlayPosLocked = false;
        cancelSizeHoldTimer();
        removeCallbacks(sizeHoverExpireCheck);
        sizeGesture.reset();
        if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
        hideSizeOverlay();
    }
    private void drawLiveCursor() {
        if (cursorStrokeSettings == null || presented() == null) return;
        long now = SystemClock.uptimeMillis();
        if (now - lastCursorDrawMs < 16 && brushCursor.isVisible()) return;
        float angle = cursorPageAngle(cursorStrokeSettings, cursorTiltX, cursorTiltY);
        lastCursorAngle = angle;
        float diameter = app.isActiveTiltPencil() && cursorStrokeSettings.tool == ToolSettings.Tool.PENCIL
                ? ToolStroke.tiltPencilDiameter(cursorStrokeSettings, cursorTiltX, cursorTiltY)
                : cursorStrokeSettings.diameter(cursorPressure, cursorTiltX, cursorTiltY);
        float[] pt = presentedPoints(new float[]{cursorPageX, cursorPageY}, 1);
        float scale = viewportBitmap == null ? 1f : pageScale();
        brushCursor.erase(presented(), this::queueView);
        brushCursor.showLive(presented(), pt[0], pt[1], scale, diameter, presentedAngle(angle),
                cursorStrokeSettings, app.prefs.brushCursorThickness(), this::queueView);
        lastCursorDrawMs = now;
    }
    private void decodeTilt(MotionEvent event, int pointerIndex, int history, float[] out) {
        MotionEvent physical = app.physicalPenEvent == null ? event : app.physicalPenEvent;
        int source = physical.findPointerIndex(event.getPointerId(pointerIndex));
        if (source < 0 || history >= physical.getHistorySize()) { physical = event; source = pointerIndex; }
        boolean current = history < 0;
        float tiltX = current ? physical.getOrientation(source) : physical.getHistoricalOrientation(source, history);
        float tiltY = current ? physical.getAxisValue(MotionEvent.AXIS_TILT, source) : physical.getHistoricalAxisValue(MotionEvent.AXIS_TILT, source, history);
        // The page stays device-relative, as do Supernote's signed tilt-degree axes.
        // Transform positions only; treating ORIENTATION as Android azimuth corrupts tilt.
        if (landscapeTilt) { float panelX = tiltX; tiltX = -tiltY; tiltY = panelX; }
        if (viewport.isRotated()) {
            double rad = Math.toRadians(-viewport.angle);
            float c = (float)Math.cos(rad), s = (float)Math.sin(rad);
            float rx = tiltX * c - tiltY * s, ry = tiltX * s + tiltY * c;
            tiltX = rx; tiltY = ry;
        }
        out[0] = tiltX;
        out[1] = tiltY;
    }
    private void sampleEvent(MotionEvent event, int pointerIndex, int history) {
        boolean current = history < 0;
        float x = current ? event.getX(pointerIndex) : event.getHistoricalX(pointerIndex, history);
        float y = current ? event.getY(pointerIndex) : event.getHistoricalY(pointerIndex, history);
        float pressure = current ? event.getPressure(pointerIndex) : event.getHistoricalPressure(pointerIndex, history);
        decodeTilt(event, pointerIndex, history, tiltOut);
        float tiltX = tiltOut[0], tiltY = tiltOut[1];
        pagePoint(x, y);
        cursorPageX = samplePoint[0];
        cursorPageY = samplePoint[1];
        cursorPressure = pressure;
        cursorTiltX = tiltX;
        cursorTiltY = tiltY;
        strokeGuide.feed(samplePoint[0], samplePoint[1], pressure, tiltX, tiltY, (gx, gy, gp, gtx, gty) -> {
            cursorPageX = gx;
            cursorPageY = gy;
            stroke.sample(gx, gy, gp, gtx, gty);
        });
        if (strokeGuide.isActive() && !strokeGuide.isLocked()) {
            cursorPageX = strokeGuide.lastX();
            cursorPageY = strokeGuide.lastY();
        }
    }
    /** Handles dragging vanishing points, center, radius, or origin handles while Edit Grid mode is active. */
    private void handleGuideEditTouch(MotionEvent event) {
        if (document == null) return;
        int action = event.getActionMasked(), index = event.getActionIndex();
        if (action == MotionEvent.ACTION_DOWN) {
            if (guidePointer != -1) return;
            pagePoint(event.getX(index), event.getY(index));
            float reach = dp(30) / pageScale();
            int hit = document.guide().hitHandle(samplePoint[0], samplePoint[1], reach, document.width, document.height);
            if (hit != DrawingGuide.HANDLE_NONE) {
                guideHandle = hit;
                guidePointer = event.getPointerId(index);
                lastGuideDragMs = 0L;
                getParent().requestDisallowInterceptTouchEvent(true);
                beginFastPreview();
                drawGridDragPreview();
                flush(false);
            }
            return;
        }
        if (guidePointer == -1) return;
        int p = event.findPointerIndex(guidePointer);
        if (p < 0 || action == MotionEvent.ACTION_CANCEL) {
            guideHandle = DrawingGuide.HANDLE_NONE;
            guidePointer = -1;
            getParent().requestDisallowInterceptTouchEvent(false);
            eraseGuide();
            endFastPreview();
            refreshGuideDisplay();
            return;
        }
        if (action == MotionEvent.ACTION_MOVE) {
            pagePoint(event.getX(p), event.getY(p));
            DrawingGuide.Config next = document.guide().moveHandle(guideHandle, samplePoint[0], samplePoint[1],
                    document.width, document.height);
            document.setGuide(next);
            long now = SystemClock.uptimeMillis();
            if (now - lastGuideDragMs >= 24) {
                lastGuideDragMs = now;
                drawGridDragPreview();
                flush(false);
            }
            return;
        }
        if (action == MotionEvent.ACTION_UP || (action == MotionEvent.ACTION_POINTER_UP && event.getPointerId(index) == guidePointer)) {
            pagePoint(event.getX(p), event.getY(p));
            DrawingGuide.Config next = document.guide().moveHandle(guideHandle, samplePoint[0], samplePoint[1],
                    document.width, document.height);
            document.setGuide(next);
            guideHandle = DrawingGuide.HANDLE_NONE;
            guidePointer = -1;
            getParent().requestDisallowInterceptTouchEvent(false);
            eraseGuide();
            endFastPreview();
            refreshGuideDisplay();
            app.recovery();
        }
    }

    /** Ends or cancels whatever gesture is running, committing finished work. */
    void finishStroke() {
        if (navigating) touchBlocked = true;
        endNavigation();
        if (lassoCount > 0) { lassoCount = 0; endPenPreview(); eraseGuide(); flush(true); }
        if (capturingTextPath) cancelTextPathCapture();
        if (selectionHandle != FloatingSelection.NONE) releaseSelection();
        placeSelection();
        if (floatingText != null) {
            if (textHandle != FloatingSelection.NONE) releaseTextDrag();
            placeFloatingText();
        }
        if (floatingShape != null) {
            if (shapeHandle != FloatingShape.NONE) releaseShape();
            commitShape();
        } else if (shapeStroke != null) {
            removeCallbacks(previewFrame); previewFrameScheduled = false;
            renderShape(shapeStroke.cancel(display, viewportBitmap != null)); shapeStroke = null; pointer = -1;
            endFastPreview(); getParent().requestDisallowInterceptTouchEvent(false);
        }
        if (pickPointer != -1) {
            pickPointer = -1; getParent().requestDisallowInterceptTouchEvent(false);
            int original = app.pickOriginalShade;
            app.updateColorBar(() -> app.paint.gray = original);
            app.setPickingShade(false);
        }
        // Pen-up already accepted this fill. Complete it before a lifecycle save.
        if (gradientCommit && gradientFill != null) {
            removeCallbacks(gradientStep);
            gradientFill.secondShade(gradientShade);
            while (!gradientFill.advance(8192)) { }
            renderDirty(); flush(true); gradientReady = true; applyGradient();
        }
        if (fillGesture) {
            removeCallbacks(previewFrame); previewFrameScheduled = false;
            fillGesture = false; pointer = -1; clearGradientGuide(); endFastPreview();
            getParent().requestDisallowInterceptTouchEvent(false);
        }
        cancelGradient();
        if (fill != null) {
            removeCallbacks(fillStep); fill.cancel(); fill = null;
            renderDirty(); flush(true); app.toolbar.operationStatus.setText("");
        }
        if (stroke == null) return;
        strokeGuide.finish((gx, gy, gp, gtx, gty) -> stroke.sample(gx, gy, gp, gtx, gty));
        boolean changed = stroke.finish(); stroke = null; pointer = -1;
        lastStrokeEndedMs = SystemClock.uptimeMillis();
        if (app.brushSizeSliders != null) app.brushSizeSliders.onStrokeActiveChanged(false);
        if (cursorStrokeActive) {
            brushCursor.erase(presented(), this::queueView);
            cursorStrokeActive = false;
            cursorStrokeSettings = null;
            renderDirty();
            endFastPreview();
        } else {
            renderDirty();
        }
        flush(true); app.showBrushInk();
        getParent().requestDisallowInterceptTouchEvent(false);
        if (changed) app.recovery();
        scheduleWet();
        // No View invalidation or toolbar update at pen-up on the direct path.
    }

    // Shapes

    private void beginShape(ToolSettings settings, int shade) {
        renderDirty();
        shapeSettings = settings;
        shapeCustom = app.activeCustomShape;
        shapeStartX = shapeX = samplePoint[0]; shapeStartY = shapeY = samplePoint[1];
        if (shapeCustom != null && shapeCustom.kind == CustomShape.Kind.STAMP) {
            stampDragging = true;
            beginFastPreview();
            drawPreviewFrame();
            return;
        }
        shapeStroke = new ShapePreview(document, settings, shapeCustom, !app.customShapeOutlineOnly,
                shade, shapeX, shapeY, app.prefs.shapeLockProportion());
        beginFastPreview(); drawPreviewFrame();
    }
    private void toggleShapeProportionLock() {
        if (floatingShape == null || shapeStroke == null) return;
        eraseGuide();
        floatingShape.toggleProportionLock();
        renderShape(shapeStroke.preview(floatingShape, display, viewportBitmap != null));
        drawShapeFrame();
        shapeReleaseUntil = SystemClock.uptimeMillis() + 200;
        flush(true);
    }
    private void grabShape(MotionEvent event, int index, int handle) {
        pointer = event.getPointerId(index);
        getParent().requestDisallowInterceptTouchEvent(true);
        shapeHandle = handle; grabX = dragX = samplePoint[0]; grabY = dragY = samplePoint[1];
        floatingShape.grab(handle);
        beginFastPreview();
    }
    private void releaseShape() {
        floatingShape.release(); shapeHandle = FloatingShape.NONE;
        shapeReleaseUntil = SystemClock.uptimeMillis() + 200;
        removeCallbacks(previewFrame); previewFrameScheduled = false;
        pointer = -1; endFastPreview(); getParent().requestDisallowInterceptTouchEvent(false);
        eraseGuide(); drawShapeFrame(); flush(true);
    }
    private void continueShape(MotionEvent event) {
        int action = event.getActionMasked(), index = event.findPointerIndex(pointer);
        if (action == MotionEvent.ACTION_CANCEL || index < 0) {
            if (stampDragging) {
                stampDragging = false; shapeCustom = null; pointer = -1;
                endFastPreview(); eraseGuide(); flush(true);
                getParent().requestDisallowInterceptTouchEvent(false);
                return;
            }
            if (floatingShape != null) releaseShape(); else finishStroke();
            return;
        }
        boolean up = pointerUp(event, pointer);
        if (action == MotionEvent.ACTION_MOVE || up) {
            pagePoint(event.getX(index), event.getY(index));
            if (floatingShape != null) { dragX = samplePoint[0]; dragY = samplePoint[1]; }
            else { shapeX = samplePoint[0]; shapeY = samplePoint[1]; }
            if (!up) schedulePreviewFrame();
        }
        if (!up) return;
        if (stampDragging) {
            CustomShape stamp = shapeCustom;
            stampDragging = false; shapeCustom = null; pointer = -1;
            removeCallbacks(previewFrame); previewFrameScheduled = false;
            endFastPreview(); eraseGuide();
            getParent().requestDisallowInterceptTouchEvent(false);
            if (stamp != null) placeCustomStamp(stamp, shapeStartX, shapeStartY, shapeX, shapeY);
            return;
        }
        drawPreviewFrame();
        if (floatingShape != null) { releaseShape(); return; }
        FloatingShape floated = FloatingShape.fromDrag(shapeSettings, shapeCustom, !app.customShapeOutlineOnly,
                document.width, document.height, shapeStartX, shapeStartY, shapeX, shapeY, app.prefs.shapeLockProportion());
        pointer = -1; endFastPreview(); getParent().requestDisallowInterceptTouchEvent(false);
        if (floated == null) {
            renderShape(shapeStroke.cancel(display, viewportBitmap != null)); shapeStroke = null; shapeCustom = null; washing = false;
            flush(true);
            return;
        }
        floatingShape = floated;
        shapeReleaseUntil = SystemClock.uptimeMillis() + 200;
        eraseGuide(); drawShapeFrame(); flush(true);
    }

    /** Places a raster Picture Stamp custom shape as a live FloatingSelection at the dragged box. */
    private void placeCustomStamp(CustomShape stamp, float sx, float sy, float ex, float ey) {
        if (stamp.width <= 0 || stamp.height <= 0 || stamp.tones == null || stamp.alpha == null) return;
        boolean locked = app.prefs.shapeLockProportion();
        float dx = ex - sx, dy = ey - sy;
        float targetW, targetH, cx, cy;
        if (Math.hypot(dx, dy) < 12f) {
            // Quick tap: place at comfortable default size centered on tap.
            float maxSide = Math.min(Math.min(document.width, document.height) * 0.35f,
                    Math.max(160f, Math.max(stamp.width, stamp.height)));
            float sc = maxSide / Math.max(stamp.width, stamp.height);
            targetW = Math.max(16f, stamp.width * sc);
            targetH = Math.max(16f, stamp.height * sc);
            cx = Math.max(targetW * 0.5f, Math.min(document.width - targetW * 0.5f, sx));
            cy = Math.max(targetH * 0.5f, Math.min(document.height - targetH * 0.5f, sy));
        } else {
            if (locked) {
                float h = Math.max(Math.abs(dy), Math.abs(dx) / stamp.aspect);
                float w = h * stamp.aspect;
                ex = sx + Math.copySign(w, dx == 0f ? 1f : dx);
                ey = sy + Math.copySign(h, dy == 0f ? 1f : dy);
            }
            targetW = Math.max(16f, Math.abs(ex - sx));
            targetH = Math.max(16f, Math.abs(ey - sy));
            cx = (sx + ex) * 0.5f;
            cy = (sy + ey) * 0.5f;
        }
        FloatingSelection piece = FloatingSelection.imported(document, stamp.width, stamp.height,
                stamp.tones, stamp.alpha, 0.0, false);
        piece.centerX = cx;
        piece.centerY = cy;
        piece.lockProportion = locked;
        piece.scaleX = targetW / stamp.width;
        piece.scaleY = targetH / stamp.height;
        piece.scale = piece.scaleX;
        floatSelection(piece);
    }
    /** Renders the floating shape onto the page as one undo step. */
    private void commitShape() {
        if (floatingShape == null || shapeStroke == null) return;
        removeCallbacks(previewFrame); previewFrameScheduled = false;
        eraseGuide();
        floatingShape = null; shapeHandle = FloatingShape.NONE;
        if (washing) {
            int[] mask = shapeStroke.maskPixels();
            int[] bounds = shapeStroke.maskBounds();
            renderShape(shapeStroke.cancel(display, viewportBitmap != null)); shapeStroke = null; washing = false;
            wash(() -> WatercolorWash.mask(wet, mask, bounds, document.width, document.height, app.paint.gray));
            return;
        }
        boolean changed = shapeStroke.finish(); shapeStroke = null;
        if (document.hasMask() || document.paperTexture().isActive()) { renderDirty(); flush(true); }
        else { document.clearDirty(); flush(true); }
        if (changed) app.recovery();
    }
    /** Drops a floating shape without committing it; false when none is floating. */
    boolean cancelShape() {
        if (floatingShape == null || shapeStroke == null) return false;
        if (shapeHandle != FloatingShape.NONE) {
            shapeHandle = FloatingShape.NONE; pointer = -1; endFastPreview();
            getParent().requestDisallowInterceptTouchEvent(false);
        }
        removeCallbacks(previewFrame); previewFrameScheduled = false;
        eraseGuide();
        renderShape(shapeStroke.cancel(display, viewportBitmap != null));
        shapeStroke = null; floatingShape = null; washing = false;
        flush(true);
        return true;
    }
    private float[] shapeKnob() {
        if (floatingShape == null || floatingShape.isLine()) return null;
        float[] up = {0, -1};
        viewToPage.mapVectors(up);
        RectF visible = new RectF(0, 0, getWidth(), getHeight());
        viewToPage.mapRect(visible);
        if (!visible.intersect(0, 0, document.width, document.height)) visible.set(0, 0, document.width, document.height);
        float margin = dp(14) / pageScale();
        visible.inset(Math.min(margin, visible.width() / 2), Math.min(margin, visible.height() / 2));
        return floatingShape.knob(up[0], up[1], dp(40) / pageScale(), new float[]{visible.left, visible.top, visible.right, visible.bottom});
    }
    private void drawShapeFrame() {
        if (floatingShape == null || presented() == null) return;
        if (floatingShape.isLine()) {
            float[] ends = presentedPoints(floatingShape.endpoints(), 2);
            guide.add(presented(), ends, 2, false, ends, dp(6), this::queueView);
            return;
        }
        float[] corners = presentedPoints(floatingShape.corners(), 4), knob = shapeKnob();
        guide.add(presented(), corners, 4, true, corners, dp(5), this::queueView);
        if (knob != null) {
            float[] stem = presentedPoints(new float[]{knob[2], knob[3], knob[0], knob[1]}, 2);
            guide.add(presented(), stem, 2, false, null, 0, this::queueView);
            guide.addBadge(presented(), stem[2], stem[3], dp(13), CanvasGuide.BADGE_ROTATE, this::queueView);
            float[] lock = floatingShape.lockBadge(knob, dp(36) / pageScale());
            if (lock != null) {
                float[] lp = presentedPoints(lock, 1);
                guide.addBadge(presented(), lp[0], lp[1], dp(13),
                        floatingShape.isProportionLocked() ? CanvasGuide.BADGE_LOCK : CanvasGuide.BADGE_UNLOCK,
                        this::queueView);
            }
        }
    }
    /** Coalesces queued moves into one preview frame per display frame. */
    private void schedulePreviewFrame() {
        if (previewFrameScheduled) return;
        previewFrameScheduled = true;
        postDelayed(previewFrame, Math.max(0, 16-(SystemClock.uptimeMillis()-lastPreviewFrame)));
    }
    private void drawPreviewFrame() {
        removeCallbacks(previewFrame); previewFrameScheduled = false;
        // Budget from frame start; rendering time must not add another full-frame delay.
        lastPreviewFrame = SystemClock.uptimeMillis();
        if (stampDragging && shapeCustom != null && presented() != null) {
            eraseGuide();
            float ex = shapeX, ey = shapeY;
            if (app.prefs.shapeLockProportion()) {
                float dx = ex - shapeStartX, dy = ey - shapeStartY;
                float h = Math.max(Math.abs(dy), Math.abs(dx) / shapeCustom.aspect);
                float w = h * shapeCustom.aspect;
                ex = shapeStartX + Math.copySign(w, dx == 0f ? 1f : dx);
                ey = shapeStartY + Math.copySign(h, dy == 0f ? 1f : dy);
            }
            float l = Math.min(shapeStartX, ex), r = Math.max(shapeStartX, ex);
            float t = Math.min(shapeStartY, ey), b = Math.max(shapeStartY, ey);
            float[] box = presentedPoints(new float[]{l, t, r, t, r, b, l, b}, 4);
            guide.addDashed(presented(), box, 4, true, dp(6), 0f, this::queueView);
            flush(false);
            return;
        }
        if (shapeStroke != null && floatingShape == null) renderShape(shapeStroke.preview(shapeX, shapeY, display, viewportBitmap != null));
        else if (shapeStroke != null && shapeHandle != FloatingShape.NONE) {
            eraseGuide();
            floatingShape.drag(shapeHandle, grabX, grabY, dragX, dragY);
            renderShape(shapeStroke.preview(floatingShape, display, viewportBitmap != null));
            drawShapeFrame();
        } else if (showsGradientGuide()) drawGradientGuide();
        else if (textPathCount > 0) drawTextPathCapture();
        else if (textHandle != FloatingSelection.NONE) {
            if (textHandle == FloatingText.HANDLE_PATH_START) {
                if (floatingText.dragPathStart(dragX, dragY)) {
                    rebuildTextPreview();
                }
            } else {
                floatingText.piece.drag(textHandle, grabX, grabY, dragX, dragY);
                showFloatingText();
            }
        }
        else if (lassoCount > 0) drawLasso();
        else if (selectionHandle != FloatingSelection.NONE) {
            selection.drag(selectionHandle, grabX, grabY, dragX, dragY); showSelection();
        } else return;
        flush(true); previewFrameCount++;
    }
    private void renderShape(Rect dirty) {
        if (dirty.isEmpty()) return;
        // Preview pixels are already rasterized natively. Submit one complete frame.
        dirty.inset(-2, -2);
        if (!dirty.intersect(0, 0, document.width, document.height)) return;
        queue(dirty);
    }

    // The lasso and floating selections

    /** Whether a lifted piece or imported picture is floating over the page. */
    boolean hasSelection() { return selection != null; }
    /** Whether a copied selection is ready to paste. */
    boolean hasClipboard() { return clipboard != null; }
    /** The active copied selection clipboard, or null when empty. */
    SelectionClipboard clipboard() { return clipboard; }
    /** How many view pixels a page pixel spans. */
    private float pageScale() { return pageToView.mapRadius(1); }
    /** The visible page rectangle in page coordinates, inset for handle badges. */
    private float[] visiblePageArea() {
        RectF visible = new RectF(0, 0, getWidth(), getHeight());
        viewToPage.mapRect(visible);
        if (!visible.intersect(0, 0, document.width, document.height)) visible.set(0, 0, document.width, document.height);
        float margin = dp(18) / pageScale();
        visible.inset(Math.min(margin, visible.width() / 2), Math.min(margin, visible.height() / 2));
        return new float[]{visible.left, visible.top, visible.right, visible.bottom};
    }
    /** The selection's turning knob, beside the edge facing the top of the screen (or flipped opposite). */
    private float[] selectionKnob() {
        float[] up = {0, -1};
        viewToPage.mapVectors(up);
        return selection.knob(up[0], up[1], dp(40) / pageScale(), visiblePageArea());
    }
    private float[] selectionTrash(float[] knob) {
        return selection.trash(knob, dp(44) / pageScale(), visiblePageArea());
    }
    private float[] selectionCopy(float[] knob, float[] trash) {
        return selection.copy(knob, trash, dp(44) / pageScale(), visiblePageArea());
    }
    private float[] selectionPaste(float[] knob, float[] trash, float[] copy) {
        return clipboard == null ? null : selection.paste(knob, trash, copy, dp(44) / pageScale(), visiblePageArea());
    }
    private float[] selectionLock(float[] knob, float[] trash, float[] copy, float[] paste) {
        return selection.lockBadge(knob, trash, copy, paste, dp(44) / pageScale(), visiblePageArea());
    }
    private void toggleSelectionProportionLock() {
        if (selection == null || selectionPreview == null) return;
        stopSelectionMarch(true);
        selection.toggleProportionLock();
        showSelection(); flush(true);
        startSelectionMarch();
    }
    /** Ends the pen's hold on the canvas after a lasso loop or selection drag. */
    private void endPenPreview() {
        removeCallbacks(previewFrame); previewFrameScheduled = false;
        pointer = -1; endFastPreview(); getParent().requestDisallowInterceptTouchEvent(false);
    }
    private void beginLasso(MotionEvent event, int index) {
        // Wet paint would go on changing the layer under the piece.
        dryWet();
        pointer = event.getPointerId(index);
        getParent().requestDisallowInterceptTouchEvent(true);
        lassoCount = lassoShown = 0; lassoDashOffset = 0f; addLassoPoint();
        beginFastPreview();
    }
    /** Adds {@link #samplePoint} to the loop, skipping points too close to the last to show. */
    private void addLassoPoint() {
        float x = samplePoint[0], y = samplePoint[1];
        if (lassoCount > 0 && Math.hypot(x - lasso[2*lassoCount-2], y - lasso[2*lassoCount-1]) < dp(3) / pageScale()) return;
        if (2 * lassoCount + 2 > lasso.length) lasso = java.util.Arrays.copyOf(lasso, 2 * lasso.length);
        lasso[2*lassoCount] = x; lasso[2*lassoCount+1] = y; lassoCount++;
    }
    /** Draws the loop's points not yet shown, joined to those that are, as frozen marching ants. */
    private void drawLasso() {
        int from = Math.max(0, lassoShown - 1), count = lassoCount - from;
        if (count < 2 || presented() == null) return;
        float[] points = presentedPoints(java.util.Arrays.copyOfRange(lasso, 2 * from, 2 * lassoCount), count);
        float dash = dp(6);
        guide.addDashed(presented(), points, count, false, dash, lassoDashOffset, this::queueView);
        float length = 0f;
        for (int i = 1; i < count; i++) {
            length += (float)Math.hypot(points[2 * i] - points[2 * i - 2], points[2 * i + 1] - points[2 * i - 1]);
        }
        lassoDashOffset = (lassoDashOffset + length) % (2f * dash);
        lassoShown = lassoCount;
    }
    private void grabSelection(MotionEvent event, int index, int handle) {
        stopSelectionMarch(false);
        pointer = event.getPointerId(index);
        getParent().requestDisallowInterceptTouchEvent(true);
        selectionHandle = handle; grabX = dragX = samplePoint[0]; grabY = dragY = samplePoint[1];
        selection.grab(handle);
        beginFastPreview();
    }
    /** Follows the pen drawing a loop or dragging the selection. */
    private void continueSelection(MotionEvent event) {
        int action = event.getActionMasked(), index = event.findPointerIndex(pointer);
        if (action == MotionEvent.ACTION_CANCEL || index < 0) {
            // Keep the piece where it got to; an unfinished loop lifts nothing.
            if (lassoCount > 0) { lassoCount = 0; endPenPreview(); eraseGuide(); flush(true); }
            else releaseSelection();
            return;
        }
        boolean up = pointerUp(event, pointer);
        if (action == MotionEvent.ACTION_MOVE || up) {
            if (lassoCount > 0) for (int h = 0; h < event.getHistorySize(); h++) {
                pagePoint(event.getHistoricalX(index, h), event.getHistoricalY(index, h)); addLassoPoint();
            }
            pagePoint(event.getX(index), event.getY(index));
            if (lassoCount > 0) addLassoPoint(); else { dragX = samplePoint[0]; dragY = samplePoint[1]; }
            if (!up) schedulePreviewFrame();
        }
        if (!up) return;
        drawPreviewFrame();
        if (selectionHandle != FloatingSelection.NONE) { releaseSelection(); return; }
        // A tap, such as one that placed the last piece, draws no loop.
        boolean loop = lassoCount >= 3;
        FloatingSelection lifted = loop ? FloatingSelection.lift(document, lasso, lassoCount) : null;
        lassoCount = 0; endPenPreview(); eraseGuide();
        if (lifted == null) { flush(true); if (loop) app.message("Nothing on this layer inside the loop."); return; }
        floatSelection(lifted);
    }
    /** Ends a selection drag, leaving the piece floating where it got to. */
    private void releaseSelection() {
        selection.release(); selectionHandle = FloatingSelection.NONE; endPenPreview();
        // A knob that would have left the screen during a turn moves inside now.
        eraseGuide(); drawSelectionFrame(); flush(true);
        startSelectionMarch();
    }
    /** Floats {@code piece} over the page, placing any piece already floating first. */
    void floatSelection(FloatingSelection piece) {
        finishStroke(); dryWet();
        selection = piece; selectionPreview = new SelectionPreview(document, piece);
        marchStep = 0;
        showSelection(); flush(true);
        startSelectionMarch();
    }
    /** Redraws the piece where it lies now, with its frame. */
    private void showSelection() {
        eraseGuide();
        Rect dirty = selectionPreview.show(display, viewportBitmap != null);
        if (!dirty.isEmpty()) queue(dirty);
        drawSelectionFrame();
    }
    /** Outlines the piece's pixels with dashed marching ants, corner dots, and action badges. */
    private void drawSelectionFrame() {
        if (selection == null || presented() == null) return;
        float dash = dp(6);
        float phase = ((4 - (marchStep & 3)) & 3) * (dash * 0.5f);
        for (float[] loop : selection.contoursOnPage()) {
            float[] pts = presentedPoints(loop, loop.length / 2);
            guide.addDashed(presented(), pts, loop.length / 2, true, dash, phase, this::queueView);
        }
        float[] corners = presentedPoints(selection.corners(), 4), knob = selectionKnob();
        float[] trash = selectionTrash(knob);
        float[] copy = selectionCopy(knob, trash);
        float[] paste = selectionPaste(knob, trash, copy);
        float[] lock = selectionLock(knob, trash, copy, paste);
        guide.addDots(presented(), corners, dp(5), this::queueView);
        float[] knobPt = presentedPoints(new float[]{knob[0], knob[1]}, 1);
        guide.addBadge(presented(), knobPt[0], knobPt[1], dp(13), CanvasGuide.BADGE_ROTATE, this::queueView);
        if (trash != null) {
            float[] trashPt = presentedPoints(trash, 1);
            guide.addBadge(presented(), trashPt[0], trashPt[1], dp(13), CanvasGuide.BADGE_TRASH, this::queueView);
        }
        if (copy != null) {
            float[] copyPt = presentedPoints(copy, 1);
            guide.addBadge(presented(), copyPt[0], copyPt[1], dp(13), CanvasGuide.BADGE_COPY, this::queueView);
        }
        if (paste != null) {
            float[] pastePt = presentedPoints(paste, 1);
            guide.addBadge(presented(), pastePt[0], pastePt[1], dp(13), CanvasGuide.BADGE_PASTE, this::queueView);
        }
        if (lock != null) {
            float[] lockPt = presentedPoints(lock, 1);
            guide.addBadge(presented(), lockPt[0], lockPt[1], dp(13),
                    selection.isProportionLocked() ? CanvasGuide.BADGE_LOCK : CanvasGuide.BADGE_UNLOCK,
                    this::queueView);
        }
    }
    private boolean canMarch() {
        return selection != null && selectionHandle == FloatingSelection.NONE
                && direct != null && FastEink.supportsFastBinary()
                && app.resumed && hasWindowFocus() && !app.canvasCovered()
                && !app.loading && !navigating && pointer == -1 && pickPointer == -1;
    }
    private void startSelectionMarch() {
        stopSelectionMarch(false);
        if (!canMarch()) return;
        marchStartedAt = SystemClock.uptimeMillis();
        postDelayed(marchTick, MARCH_INTERVAL_MS);
    }
    private void stopSelectionMarch(boolean endPreview) {
        removeCallbacks(marchTick);
        if (marching) {
            marching = false;
            if (endPreview) endFastPreview();
        }
    }
    private void advanceSelectionMarch() {
        if (!canMarch() || SystemClock.uptimeMillis() - marchStartedAt >= MARCH_DURATION_MS) {
            stopSelectionMarch(true);
            return;
        }
        if (!previewActive) {
            beginFastPreview();
            if (!previewActive) return;
            marching = true;
        }
        marchStep = (marchStep + 1) & 3;
        eraseGuide(); drawSelectionFrame(); flush(true);
        postDelayed(marchTick, MARCH_INTERVAL_MS);
    }
    /** Recolors all non-transparent pixels in the floating selection to {@code shade}, keeping it floating. */
    void fillSelection(int shade) {
        if (selection == null || document == null) return;
        if (selectionHandle != FloatingSelection.NONE) releaseSelection();
        if (!selection.fill(shade)) return;
        stopSelectionMarch(true);
        showSelection(); flush(true);
        startSelectionMarch();
    }
    /**
     * Applies masking fluid over the entire floating selection as one undoable step.
     * If the selection was moved, scaled, rotated, recolored, or imported/pasted, places it first;
     * otherwise dismisses the floating frame without disturbing the underlying layer.
     */
    void maskSelection() {
        if (selection == null || document == null) return;
        if (selectionHandle != FloatingSelection.NONE) releaseSelection();
        FloatingSelection piece = selection;
        if (!piece.unmoved()) placeSelection();
        else cancelSelection();
        boolean changed = piece.mask(document);
        renderDirty(); flush(true);
        if (changed) app.recovery();
    }
    /** Copies the currently floating selection to the clipboard. */
    void copySelection() {
        if (selection == null || document == null) return;
        boolean hadClipboard = clipboard != null;
        clipboard = SelectionClipboard.copy(selection, document);
        if (!hadClipboard) {
            stopSelectionMarch(true);
            eraseGuide(); drawSelectionFrame(); flush(true);
            startSelectionMarch();
        }
        if (app.toolbar != null) app.toolbar.refreshLasso();
        app.message("Copied.");
    }
    /** Clears the copied selection clipboard and updates the Lasso toolbar indicator. */
    void clearClipboard() {
        if (clipboard == null) return;
        clipboard = null;
        if (selection != null) {
            stopSelectionMarch(true);
            eraseGuide(); drawSelectionFrame(); flush(true);
            startSelectionMarch();
        }
        if (app.toolbar != null) app.toolbar.refreshLasso();
    }
    /** Pastes the copied selection as a new floating selection with full transform controls. */
    void pasteSelection() {
        if (clipboard == null || document == null) return;
        if (!document.layerVisible(document.activeLayer())) {
            app.message("This layer is hidden. Open Layers to show it or select another layer.");
            return;
        }
        if (selection != null) placeSelection();
        float[] screenOffset = {dp(24), dp(24)};
        viewToPage.mapVectors(screenOffset);
        float[] center = {getWidth() / 2f, getHeight() / 2f};
        viewToPage.mapPoints(center);
        FloatingSelection pasted = clipboard.paste(document, screenOffset[0], screenOffset[1], center[0], center[1]);
        floatSelection(pasted);
    }
    /** Deletes everything lifted inside the lasso from the active layer as one undo step. */
    private void deleteSelection() {
        if (selection == null) return;
        FloatingSelection piece = selection; Rect area = endSelection();
        if (clipboard != null) clipboard.onCancelled(piece);
        boolean changed;
        try { changed = piece.delete(document); }
        catch (IllegalStateException error) { changed = false; app.message(error.getMessage()); }
        renderArea(area); renderDirty(); flush(true);
        if (changed) app.recovery();
    }
    /** Lays the floating piece on the page as one undo step. */
    void placeSelection() {
        if (selection == null) return;
        FloatingSelection piece = selection; Rect area = endSelection();
        if (clipboard != null) clipboard.onCommitted(piece, document);
        boolean changed;
        try { changed = piece.place(document); }
        catch (IllegalStateException error) { changed = false; app.message(error.getMessage()); }
        // The preview showed nearest pixels; the page now holds them blended.
        renderArea(area); renderDirty(); flush(true);
        if (changed) {
            if (app.toolbar != null) app.toolbar.refreshLayers();
            app.recovery();
        }
    }
    /** Drops the floating piece, leaving the page as it was; false when none floats. */
    boolean cancelSelection() {
        if (selection == null) return false;
        if (selectionHandle != FloatingSelection.NONE) { selectionHandle = FloatingSelection.NONE; endPenPreview(); }
        FloatingSelection piece = selection;
        renderArea(endSelection()); flush(true);
        if (clipboard != null) clipboard.onCancelled(piece);
        return true;
    }
    /** Forgets the floating piece and its frame; returns the page pixels its preview covered. */
    private Rect endSelection() {
        stopSelectionMarch(true);
        eraseGuide();
        Rect area = selectionPreview.area();
        selection = null; selectionPreview = null;
        return area;
    }
    /** Re-renders these page pixels from the document and queues them. */
    private void renderArea(Rect area) {
        if (area.intersect(0, 0, display.getWidth(), display.getHeight())) { render(area); queue(area); }
    }

    // Floating Text and custom curve / lasso-wrap path capture

    boolean hasFloatingText() { return floatingText != null; }
    FloatingText floatingText() { return floatingText; }
    boolean isCapturingTextPath() { return capturingTextPath; }

    /** Starts capturing a freehand curve or closed lasso loop for text wrapping. */
    void beginTextPathCapture(boolean closed, java.util.function.Consumer<float[]> callback) {
        beginLassoCapture(closed
                ? "Draw a lasso loop around the shape to wrap text around."
                : "Draw a curve on the canvas for the text to follow.", closed, callback);
    }

    /** Starts capturing a closed lasso loop on the canvas with a custom instruction prompt. */
    void beginLassoCapture(String prompt, java.util.function.Consumer<float[]> callback) {
        beginLassoCapture(prompt, true, callback);
    }

    private void beginLassoCapture(String prompt, boolean closed, java.util.function.Consumer<float[]> callback) {
        if (capturingTextPath) cancelTextPathCapture();
        dryWet();
        capturingTextPath = true;
        capturingTextPathClosed = closed;
        onTextPathCaptured = callback;
        textPathCount = textPathShown = 0;
        textPathDashOffset = 0f;
        app.message(prompt);
    }

    void cancelTextPathCapture() {
        if (!capturingTextPath) return;
        capturingTextPath = false;
        onTextPathCaptured = null;
        textPathCount = textPathShown = 0;
        if (pointer != -1) endPenPreview();
        eraseGuide();
        if (floatingText != null) drawTextFrame();
        flush(true);
    }

    private void handleTextPathTouch(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) {
            int idx = event.getActionIndex();
            if (pointer == -1 && isPen(event, idx)) {
                pointer = event.getPointerId(idx);
                getParent().requestDisallowInterceptTouchEvent(true);
                textPathCount = textPathShown = 0;
                textPathDashOffset = 0f;
                eraseGuide();
                pagePoint(event.getX(idx), event.getY(idx));
                addTextPathPoint();
                beginFastPreview();
            }
            return;
        }
        int idx = event.findPointerIndex(pointer);
        if (action == MotionEvent.ACTION_CANCEL || idx < 0) {
            cancelTextPathCapture();
            return;
        }
        boolean up = pointerUp(event, pointer);
        if (action == MotionEvent.ACTION_MOVE || up) {
            for (int h = 0; h < event.getHistorySize(); h++) {
                pagePoint(event.getHistoricalX(idx, h), event.getHistoricalY(idx, h));
                addTextPathPoint();
            }
            pagePoint(event.getX(idx), event.getY(idx));
            addTextPathPoint();
            if (!up) schedulePreviewFrame();
        }
        if (!up) return;
        drawPreviewFrame();
        int capturedCount = textPathCount;
        boolean closed = capturingTextPathClosed;
        java.util.function.Consumer<float[]> cb = onTextPathCaptured;
        float[] captured = capturedCount >= (closed ? 3 : 2)
                ? java.util.Arrays.copyOf(textPathBuf, capturedCount * 2) : null;
        capturingTextPath = false;
        onTextPathCaptured = null;
        textPathCount = textPathShown = 0;
        endPenPreview();
        eraseGuide();
        if (captured == null) {
            if (floatingText != null) drawTextFrame();
            flush(true);
            app.message(closed ? "Draw a larger loop to wrap text around." : "Draw a longer curve for the text to follow.");
            return;
        }
        flush(true);
        if (cb != null) cb.accept(captured);
    }

    private void addTextPathPoint() {
        float x = samplePoint[0], y = samplePoint[1];
        if (textPathCount > 0 && Math.hypot(x - textPathBuf[2 * textPathCount - 2],
                y - textPathBuf[2 * textPathCount - 1]) < dp(3) / pageScale()) return;
        if (2 * textPathCount + 2 > textPathBuf.length) {
            textPathBuf = java.util.Arrays.copyOf(textPathBuf, 2 * textPathBuf.length);
        }
        textPathBuf[2 * textPathCount] = x;
        textPathBuf[2 * textPathCount + 1] = y;
        textPathCount++;
    }

    private void drawTextPathCapture() {
        int from = Math.max(0, textPathShown - 1), count = textPathCount - from;
        if (count < 2 || presented() == null) return;
        float[] pts = presentedPoints(java.util.Arrays.copyOfRange(textPathBuf, 2 * from, 2 * textPathCount), count);
        float dash = dp(6);
        guide.addDashed(presented(), pts, count, false, dash, textPathDashOffset, this::queueView);
        float len = 0f;
        for (int i = 1; i < count; i++) {
            len += (float) Math.hypot(pts[2 * i] - pts[2 * i - 2], pts[2 * i + 1] - pts[2 * i - 1]);
        }
        textPathDashOffset = (textPathDashOffset + len) % (2f * dash);
        textPathShown = textPathCount;
    }

    /** Creates or updates the floating text object on the canvas. */
    void showOrUpdateFloatingText(TextSettings settings, FontCatalog fonts, boolean resetPathPosition) {
        if (document == null) return;
        if (!settings.newLayer && !document.layerVisible(document.activeLayer())) {
            app.message("This layer is hidden. Open Layers to show it or choose New Layer.");
            return;
        }
        if (floatingText != null) {
            TextSettings copy = settings.copy();
            floatingText.settings.text = copy.text;
            floatingText.settings.fontId = copy.fontId;
            floatingText.settings.fontSize = copy.fontSize;
            floatingText.settings.bold = copy.bold;
            floatingText.settings.italic = copy.italic;
            floatingText.settings.underline = copy.underline;
            floatingText.settings.strikethrough = copy.strikethrough;
            floatingText.settings.allCaps = copy.allCaps;
            floatingText.settings.align = copy.align;
            floatingText.settings.direction = copy.direction;
            floatingText.settings.letterSpacing = copy.letterSpacing;
            floatingText.settings.lineSpacing = copy.lineSpacing;
            floatingText.settings.fillShade = copy.fillShade;
            floatingText.settings.opacity = copy.opacity;
            floatingText.settings.transparentGlaze = copy.transparentGlaze;
            floatingText.settings.eraseMode = copy.eraseMode;
            floatingText.settings.newLayer = copy.newLayer;
            floatingText.settings.outlineWidth = copy.outlineWidth;
            floatingText.settings.outlineShade = copy.outlineShade;
            floatingText.settings.hollowFill = copy.hollowFill;
            floatingText.settings.backing = copy.backing;
            floatingText.settings.backingShade = copy.backingShade;
            floatingText.settings.backingPadding = copy.backingPadding;
            floatingText.settings.effect3D = copy.effect3D;
            floatingText.settings.effectDepth = copy.effectDepth;
            floatingText.settings.effectAngle = copy.effectAngle;
            floatingText.settings.effectSoftness = copy.effectSoftness;
            floatingText.settings.effectShade = copy.effectShade;
            floatingText.settings.slantAngle = copy.slantAngle;
            floatingText.settings.perspective = copy.perspective;
            floatingText.settings.perspectiveStrength = copy.perspectiveStrength;
            floatingText.settings.warp = copy.warp;
            floatingText.settings.warpStrength = copy.warpStrength;
            floatingText.settings.warpFrequency = copy.warpFrequency;
            floatingText.settings.pathStartFraction = copy.pathStartFraction;
            floatingText.settings.pathOffsetPx = copy.pathOffsetPx;
            floatingText.settings.pathReverse = copy.pathReverse;
            floatingText.settings.pathPoints = copy.pathPoints;
            floatingText.settings.pathClosed = copy.pathClosed;
            if (!floatingText.rebuild(resetPathPosition)) {
                cancelFloatingText();
                return;
            }
            rebuildTextPreview();
            flush(true);
            return;
        }
        finishStroke();
        dryWet();
        float[] center = {getWidth() / 2f, getHeight() / 2f};
        viewToPage.mapPoints(center);
        center[0] = Math.max(0f, Math.min(document.width, center[0]));
        center[1] = Math.max(0f, Math.min(document.height, center[1]));
        double upright = app.appRotation * Math.PI / 2.0;
        FloatingText ft = FloatingText.create(document, fonts, settings, center[0], center[1], upright);
        if (ft == null) return;
        floatingText = ft;
        textPreview = new SelectionPreview(document, ft.piece);
        showFloatingText();
        flush(true);
    }

    /** Updates fill shade live when the user taps the color bar/palette while text floats. */
    void updateFloatingTextShade(int shade) {
        if (floatingText == null) return;
        if (floatingText.setFillShade(shade)) {
            rebuildTextPreview();
            flush(true);
        }
    }

    private void rebuildTextPreview() {
        if (floatingText == null) return;
        eraseGuide();
        Rect oldArea = textPreview != null ? textPreview.area() : new Rect();
        textPreview = new SelectionPreview(document, floatingText.piece);
        if (!oldArea.isEmpty()) renderArea(oldArea);
        Rect dirty = textPreview.show(display, viewportBitmap != null);
        if (!dirty.isEmpty()) queue(dirty);
        drawTextFrame();
    }

    private void showFloatingText() {
        if (floatingText == null || textPreview == null) return;
        eraseGuide();
        Rect dirty = textPreview.show(display, viewportBitmap != null);
        if (!dirty.isEmpty()) queue(dirty);
        drawTextFrame();
    }

    private float[] textKnob() {
        float[] up = {0, -1};
        viewToPage.mapVectors(up);
        return floatingText.piece.knob(up[0], up[1], dp(40) / pageScale(), visiblePageArea());
    }

    private float[] textTrash(float[] knob) {
        return floatingText.piece.trash(knob, dp(44) / pageScale(), visiblePageArea());
    }

    private float[] textEdit(float[] knob, float[] trash) {
        return floatingText.piece.copy(knob, trash, dp(44) / pageScale(), visiblePageArea());
    }

    private float[] textPlace(float[] knob, float[] trash, float[] edit) {
        return floatingText.piece.paste(knob, trash, edit, dp(44) / pageScale(), visiblePageArea());
    }

    private float[] textLock(float[] knob, float[] trash, float[] edit, float[] place) {
        return floatingText.piece.lockBadge(knob, trash, edit, place, dp(44) / pageScale(), visiblePageArea());
    }

    private void drawTextFrame() {
        if (floatingText == null || presented() == null) return;
        // Draw custom curve / lasso contour guide + draggable Start handle when wrapping along a path.
        if (floatingText.customPath != null) {
            float[] pathPts = presentedPoints(floatingText.customPath.points, floatingText.customPath.count);
            guide.addDashed(presented(), pathPts, floatingText.customPath.count,
                    floatingText.customPath.closed, dp(6), 0f, this::queueView);
            float[] startPt = floatingText.pathStartHandle();
            if (startPt != null) {
                float[] sp = presentedPoints(startPt, 1);
                guide.addHandle(presented(), sp[0], sp[1], dp(11), "Start", this::queueView);
            }
        }
        float[] corners = presentedPoints(floatingText.piece.corners(), 4);
        guide.add(presented(), corners, 4, true, corners, dp(5), this::queueView);
        float[] knob = textKnob();
        float[] trash = textTrash(knob);
        float[] edit = textEdit(knob, trash);
        float[] place = textPlace(knob, trash, edit);
        float[] lock = textLock(knob, trash, edit, place);

        float[] knobPt = presentedPoints(new float[]{knob[0], knob[1]}, 1);
        guide.addBadge(presented(), knobPt[0], knobPt[1], dp(13), CanvasGuide.BADGE_ROTATE, this::queueView);
        if (trash != null) {
            float[] pt = presentedPoints(trash, 1);
            guide.addBadge(presented(), pt[0], pt[1], dp(13), CanvasGuide.BADGE_TRASH, this::queueView);
        }
        if (edit != null) {
            float[] pt = presentedPoints(edit, 1);
            guide.addBadge(presented(), pt[0], pt[1], dp(13), CanvasGuide.BADGE_EDIT, this::queueView);
        }
        if (place != null) {
            float[] pt = presentedPoints(place, 1);
            guide.addBadge(presented(), pt[0], pt[1], dp(13), CanvasGuide.BADGE_CHECK, this::queueView);
        }
        if (lock != null) {
            float[] pt = presentedPoints(lock, 1);
            guide.addBadge(presented(), pt[0], pt[1], dp(13),
                    floatingText.piece.isProportionLocked() ? CanvasGuide.BADGE_LOCK : CanvasGuide.BADGE_UNLOCK,
                    this::queueView);
        }
    }

    private boolean handleFloatingTextPenDown(MotionEvent event, int index) {
        float px = samplePoint[0], py = samplePoint[1];
        float reach = dp(24) / pageScale();

        // 1. Check draggable path-start handle (for lasso wrap & freehand curve).
        float[] startPt = floatingText.pathStartHandle();
        if (startPt != null && Math.hypot(px - startPt[0], py - startPt[1]) <= reach * 1.25f) {
            grabText(event, index, FloatingText.HANDLE_PATH_START);
            return true;
        }

        // 2. Check floating badges: Lock, Place, Edit, Trash, Rotate.
        float[] knob = textKnob();
        float[] trash = textTrash(knob);
        float[] edit = textEdit(knob, trash);
        float[] place = textPlace(knob, trash, edit);
        float[] lock = textLock(knob, trash, edit, place);

        if (lock != null && Math.hypot(px - lock[0], py - lock[1]) <= reach) {
            floatingText.piece.toggleProportionLock();
            showFloatingText();
            flush(true);
            return false;
        }
        if (place != null && Math.hypot(px - place[0], py - place[1]) <= reach) {
            placeFloatingText();
            return false;
        }
        if (edit != null && Math.hypot(px - edit[0], py - edit[1]) <= reach) {
            app.showTextPanel(floatingText.settings);
            return false;
        }
        if (trash != null && Math.hypot(px - trash[0], py - trash[1]) <= reach) {
            cancelFloatingText();
            return false;
        }

        // 3. Check Rotate knob, corners (Scale), and inside box (Move).
        int handle = floatingText.piece.hit(px, py, knob, null, null, null, reach);
        if (handle != FloatingSelection.NONE) {
            // When wrapping along a lasso/curve and tapping right on the contour (not on a corner/knob),
            // let the user drag the text's start position directly along the contour!
            if (handle == FloatingSelection.MOVE && floatingText.customPath != null
                    && floatingText.customPath.distanceTo(px, py) <= reach * 1.15f) {
                grabText(event, index, FloatingText.HANDLE_PATH_START);
                if (floatingText.dragPathStart(px, py)) {
                    rebuildTextPreview();
                    flush(true);
                }
                return true;
            }
            grabText(event, index, handle);
            return true;
        }

        // 4. Tapping near the lasso/curve contour outside the text box also slides the start point!
        if (floatingText.customPath != null && floatingText.customPath.distanceTo(px, py) <= reach * 1.25f) {
            grabText(event, index, FloatingText.HANDLE_PATH_START);
            if (floatingText.dragPathStart(px, py)) {
                rebuildTextPreview();
                flush(true);
            }
            return true;
        }

        // 5. Tapping outside commits the floating text onto the canvas.
        placeFloatingText();
        return false;
    }

    private void grabText(MotionEvent event, int index, int handle) {
        pointer = event.getPointerId(index);
        getParent().requestDisallowInterceptTouchEvent(true);
        textHandle = handle;
        grabX = dragX = samplePoint[0];
        grabY = dragY = samplePoint[1];
        if (handle != FloatingText.HANDLE_PATH_START) {
            floatingText.piece.grab(handle);
        }
        beginFastPreview();
    }

    private void continueTextDrag(MotionEvent event) {
        int action = event.getActionMasked(), index = event.findPointerIndex(pointer);
        if (action == MotionEvent.ACTION_CANCEL || index < 0) {
            releaseTextDrag();
            return;
        }
        boolean up = pointerUp(event, pointer);
        if (action == MotionEvent.ACTION_MOVE || up) {
            pagePoint(event.getX(index), event.getY(index));
            dragX = samplePoint[0];
            dragY = samplePoint[1];
            if (!up) schedulePreviewFrame();
        }
        if (!up) return;
        drawPreviewFrame();
        releaseTextDrag();
    }

    private void releaseTextDrag() {
        int finishedHandle = textHandle;
        if (floatingText != null && finishedHandle != FloatingText.HANDLE_PATH_START) {
            floatingText.piece.release();
        }
        textHandle = FloatingSelection.NONE;
        endPenPreview();
        if (floatingText != null && finishedHandle >= FloatingSelection.SCALE
                && finishedHandle < FloatingSelection.SCALE + 4) {
            if (floatingText.reRenderAfterScale()) {
                rebuildTextPreview();
                flush(true);
                return;
            }
        }
        eraseGuide();
        drawTextFrame();
        flush(true);
    }

    /** Commits the floating text onto the active layer (or a new layer) as one undoable step. */
    void placeFloatingText() {
        if (floatingText == null) return;
        if (textHandle != FloatingSelection.NONE) releaseTextDrag();
        FloatingText ft = floatingText;
        Rect area = endFloatingText();
        boolean changed;
        try { changed = ft.place(document); }
        catch (IllegalStateException error) { changed = false; app.message(error.getMessage()); }
        renderArea(area);
        renderDirty();
        flush(true);
        if (changed) {
            if (app.toolbar != null) app.toolbar.refreshLayers();
            app.recovery();
        }
    }

    /** Discards the floating text without modifying the page; false when none is floating. */
    boolean cancelFloatingText() {
        if (floatingText == null) return false;
        if (textHandle != FloatingSelection.NONE) {
            textHandle = FloatingSelection.NONE;
            endPenPreview();
        }
        renderArea(endFloatingText());
        flush(true);
        return true;
    }

    private Rect endFloatingText() {
        eraseGuide();
        Rect area = textPreview != null ? textPreview.area() : new Rect();
        floatingText = null;
        textPreview = null;
        return area;
    }

    // Fills and gradients

    private void beginFill(ToolSettings settings, int shade) {
        fillGesture = true;
        fillStartX = fillEndX = samplePoint[0]; fillStartY = fillEndY = samplePoint[1];
        // Masking fluid has one shade, so it fills flat.
        fillGradient = app.paint.maskingFluid ? ToolSettings.Gradient.FLAT : settings.gradient;
        fillOriginalGray = app.paint.gray; fillShade = shade;
        fillTolerance = fillGradient == ToolSettings.Gradient.FLAT ? 0 : settings.tolerance;
        fillTexture = app.paint.maskingFluid ? TextureLibrary.Texture.NONE : settings.texture;
        fillTextureScale = settings.textureScale;
        fillTextureStrength = settings.textureStrength;
        fillTextureAngle = settings.angle;
        fillTextureInvert = settings.textureInvert;
        if (!showsGradientGuide()) return;
        beginFastPreview(); drawPreviewFrame();
    }
    private void continueFillGesture(MotionEvent event) {
        int action = event.getActionMasked(), p = event.findPointerIndex(pointer);
        if (action == MotionEvent.ACTION_CANCEL) { finishStroke(); return; }
        if (p < 0) return;
        boolean up = pointerUp(event, pointer);
        if (action != MotionEvent.ACTION_MOVE && !up) return;
        pagePoint(event.getX(p), event.getY(p));
        fillEndX = samplePoint[0]; fillEndY = samplePoint[1];
        if (!up) { schedulePreviewFrame(); return; }
        drawPreviewFrame();
        fillGesture = false; pointer = -1; getParent().requestDisallowInterceptTouchEvent(false);
        float[] axis = {fillStartX, fillStartY, fillEndX, fillEndY}; pageToView.mapPoints(axis);
        if (fillGradient == ToolSettings.Gradient.FLAT || Math.hypot(axis[2]-axis[0], axis[3]-axis[1]) < dp(8)) {
            if (fillGradient != ToolSettings.Gradient.FLAT) clearGradientGuide();
            fill = washing ? FloodFill.region(document, (int)fillStartX, (int)fillStartY, fillTolerance)
                    : new FloodFill(document, (int)fillStartX, (int)fillStartY, fillShade, fillTolerance,
                            fillTexture, fillTextureScale, fillTextureStrength, fillTextureInvert, fillTextureAngle);
            app.toolbar.operationStatus.setText("Filling…"); post(fillStep);
        } else {
            // Keep only the direction guide until the second color gesture begins.
            gradientWaiting = true; gradientReady = false; gradientCommit = false;
            app.scheduleGradientHint();
        }
        // A waiting guide must outlast a panel refresh; a cleared one is already gone.
        endFastPreview();
    }
    private void advanceFill() {
        if (fill == null) return;
        if (!advanceFor5ms(fill)) { postDelayed(fillStep, 1); return; }
        boolean changed = fill.finish();
        java.util.BitSet region = fill.region(); fill = null;
        app.toolbar.operationStatus.setText("");
        if (region != null) { wash(() -> WatercolorWash.pixels(wet, region, document.width, document.height, fillShade)); return; }
        renderDirty(); flush(true);
        if (changed) app.recovery();
    }
    /**
     * Lays a shape's or flat fill's wash as one stroke of the wet paint, shown at once as a
     * glaze, as a watercolor brush's is, and run once there is time.
     */
    private void wash(Runnable queue) {
        wetPaint(); document.begin(); wet.beginStroke();
        queue.run();
        boolean changed = wet.finishStroke();
        renderDirty(); flush(true);
        if (changed) app.recovery();
        scheduleWet();
    }
    /** Runs a fill for one 5 ms slice; true when it has finished. */
    private static boolean advanceFor5ms(FloodFill fill) {
        long deadline = System.nanoTime()+5_000_000L;
        boolean done;
        do { done = fill.advance(1024); } while (!done && System.nanoTime() < deadline);
        return done;
    }
    /** A gradient axis is drawn and waiting for, or previewing, its second color. */
    boolean hasGradient() { return gradientWaiting || gradientFill != null; }
    /** Previews the pending gradient with {@code shade} as its second color. */
    void previewGradient(int shade) {
        if (!hasGradient()) return;
        app.hideGradientHint();
        if (gradientWaiting) {
            gradientSample = document.snapshot();
            gradientShade = gradientPassShade = shade;
            gradientFill = new FloodFill(document, (int)fillStartX, (int)fillStartY, fillShade, fillTolerance,
                    fillStartX, fillStartY, fillEndX, fillEndY, shade, fillGradient,
                    fillTexture, fillTextureScale, fillTextureStrength, fillTextureInvert, fillTextureAngle);
            gradientWaiting = false; gradientReady = false;
            clearGradientGuide(); post(gradientStep); return;
        }
        gradientShade = shade;
        // Finish the current preview pass before starting the latest shade. Rapid
        // moves must not continually restart a large fill and starve its display.
        if (gradientReady && gradientPassShade != shade) {
            gradientFill.secondShade(shade); gradientPassShade = shade; gradientReady = false;
            post(gradientStep);
        }
    }
    private void advanceGradient() {
        if (gradientFill == null) return;
        if (!advanceFor5ms(gradientFill)) { postDelayed(gradientStep, 1); return; }
        renderDirty(); flush(true); gradientReady = true;
        if (gradientPassShade != gradientShade) previewGradient(gradientShade);
        else if (gradientCommit) applyGradient();
    }
    /** Commits the previewed gradient, once its latest pass is complete. */
    void applyGradient() {
        if (gradientFill == null) return;
        gradientCommit = true;
        if (!gradientReady) return;
        boolean changed = gradientFill.finish(); gradientFill = null; gradientSample = null; gradientCommit = false;
        app.toolbar.operationStatus.setText("");
        if (changed) app.recovery();
    }
    /** Discards a pending gradient and restores the color chosen before it. */
    void cancelGradient() {
        app.hideGradientHint(); removeCallbacks(gradientStep);
        if (!hasGradient()) return;
        if (gradientFill != null) gradientFill.cancel();
        if (gradientWaiting) { gradientWaiting = false; clearGradientGuide(); }
        gradientFill = null; gradientSample = null; gradientReady = false; gradientCommit = false;
        app.toolbar.operationStatus.setText(""); renderDirty(); flush(true);
        int original = fillOriginalGray;
        app.updateColorBar(() -> app.paint.gray = original);
        app.setEraseMode(fillShade == ToneDocument.ERASE);
        app.saveToolState();
    }

    // Eyedropper

    private void sampleShadeGesture(MotionEvent event) {
        int action = event.getActionMasked(), index = event.getActionIndex();
        if (action == MotionEvent.ACTION_CANCEL) { finishStroke(); return; }
        boolean down = action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN;
        if (down && pickPointer == -1 && event.getToolType(index) == MotionEvent.TOOL_TYPE_STYLUS) {
            pickPointer = event.getPointerId(index);
            getParent().requestDisallowInterceptTouchEvent(true);
        }
        int p = event.findPointerIndex(pickPointer);
        if (p < 0) return;
        boolean up = pointerUp(event, pickPointer);
        if (down || action == MotionEvent.ACTION_MOVE || up) {
            pagePoint(event.getX(p), event.getY(p));
            if (samplePoint[0] >= 0 && samplePoint[1] >= 0 && samplePoint[0] < document.width && samplePoint[1] < document.height) {
                int x = (int)samplePoint[0], y = (int)samplePoint[1];
                // The unmodified composite prevents sampling the gradient's own preview.
                int shade = gradientSample == null ? document.compositeTone(x, y) : gradientSample[y*document.width+x]&255;
                if (app.paint.gray != shade || !app.pickedShade)
                    app.updateColorBar(() -> { app.paint.gray = shade; app.pickedShade = true; });
                previewGradient(shade);
            }
        }
        if (up) {
            pickPointer = -1; getParent().requestDisallowInterceptTouchEvent(false);
            if (app.pickedShade) {
                app.setEraseMode(false); app.setMaskingFluid(false); app.setPickingShade(false); applyGradient();
                app.loadInk(app.paint.gray); app.saveToolState();
            }
        }
    }

    // Finger taps

    /** A two-finger tap undoes and a three-finger tap redoes, like the header buttons. */
    private boolean historyTap(MotionEvent event) {
        if (blocksFingerGesture() || !Ui.fingersOnly(event) || app.busy()) { fingerTaps.reset(); return false; }
        int count = event.getPointerCount();
        float[] x = new float[count], y = new float[count]; int[] ids = new int[count];
        for (int i = 0; i < count; i++) { x[i] = event.getX(i); y[i] = event.getY(i); ids[i] = event.getPointerId(i); }
        int fingers = fingerTaps.event(event.getActionMasked(), event.getEventTime(), ids, x, y, dp(18));
        if (fingers == 0) return false;
        endNavigation();
        if (fingers == 2) app.undo(); else app.history(document::redo);
        return true;
    }

    // Pinch and pan

    /** Handles finger navigation; returns true if the event was consumed as navigation. */
    private boolean navigationGesture(MotionEvent event) {
        int action = event.getActionMasked(), index = event.getActionIndex();
        if (action == MotionEvent.ACTION_DOWN) { touchBlocked = false; endNavigation(); }
        boolean pen = false;
        for (int i = 0; i < event.getPointerCount(); i++)
            if (isPen(event, i)) pen = true;
        if (pen || pointer != -1 || pickPointer != -1 || fillGesture || hasGradient()
                || SystemClock.uptimeMillis() < penGuardUntil) {
            touchBlocked = true; endNavigation();
            if (pen) penGuardUntil = SystemClock.uptimeMillis()+250;
            return false;
        }
        if (app.navigationLocked) { touchBlocked = true; endNavigation(); return true; }
        if (action == MotionEvent.ACTION_CANCEL || action == MotionEvent.ACTION_UP) { endNavigation(); return true; }
        if (touchBlocked) return true;
        if (action == MotionEvent.ACTION_POINTER_UP) {
            // Require a fresh two-finger gesture after either tracked finger lifts.
            if (event.getPointerId(index) == fingerA || event.getPointerId(index) == fingerB) {
                if (navigating && tryQuickPinch(event.getEventTime())) {
                    touchBlocked = true;
                    return true;
                }
                touchBlocked = true; endNavigation();
            }
            return true;
        }
        if (!navigating) {
            if (action != MotionEvent.ACTION_POINTER_DOWN || event.getPointerCount() != 2
                    || event.getToolType(0) != MotionEvent.TOOL_TYPE_FINGER
                    || event.getToolType(1) != MotionEvent.TOOL_TYPE_FINGER) return true;
            fingerA = event.getPointerId(0); fingerB = event.getPointerId(1);
            fingerX = (event.getX(0)+event.getX(1))/2; fingerY = (event.getY(0)+event.getY(1))/2;
            fingerSpan = (float)Math.hypot(event.getX(1)-event.getX(0), event.getY(1)-event.getY(0));
            fingerAngle = (float)Math.toDegrees(Math.atan2(event.getY(1)-event.getY(0), event.getX(1)-event.getX(0)));
            if (fingerSpan < dp(24)) { touchBlocked = true; fingerA = fingerB = -1; return true; }
            navStartTime = event.getEventTime(); navStartSpan = fingerSpan; navStartAngle = fingerAngle; navMaxRotDelta = 0;
            navStartScale = viewport.scale(); navStartX = viewport.x; navStartY = viewport.y;
            navStartViewportAngle = viewport.angle; navWasQuickFitted = viewport.isQuickFitted();
            stopSelectionMarch(true);
            disconnectDisplay(); navigating = true;
            updateViewport(); connectDisplay();
            getParent().requestDisallowInterceptTouchEvent(true); return true;
        }
        int a = event.findPointerIndex(fingerA), b = event.findPointerIndex(fingerB);
        if (a < 0 || b < 0) { touchBlocked = true; endNavigation(); return true; }
        if (action == MotionEvent.ACTION_MOVE) {
            float x = (event.getX(a)+event.getX(b))/2, y = (event.getY(a)+event.getY(b))/2;
            float span = (float)Math.hypot(event.getX(b)-event.getX(a), event.getY(b)-event.getY(a));
            if (span < dp(24)) return true;
            float angle = (float)Math.toDegrees(Math.atan2(event.getY(b)-event.getY(a), event.getX(b)-event.getX(a)));
            float deltaDeg = CanvasViewport.normalizeAngle(angle - fingerAngle);
            navMaxRotDelta = Math.max(navMaxRotDelta, Math.abs(CanvasViewport.normalizeAngle(angle - navStartAngle)));
            viewport.gesture(span/fingerSpan, deltaDeg, fingerX, fingerY, x, y);
            fingerX = x; fingerY = y; fingerSpan = span; fingerAngle = angle;
            if (!navigationFrameScheduled) {
                navigationFrameScheduled = true;
                postDelayed(navigationFrame, Math.max(0, 16-(SystemClock.uptimeMillis()-lastNavigationFrame)));
            }
        }
        return true;
    }
    private boolean tryQuickPinch(long eventTime) {
        long dt = eventTime - navStartTime;
        float ratio = navStartSpan > 0 ? fingerSpan / navStartSpan : 1f;
        boolean quick = dt >= 0 && dt <= 300 && navMaxRotDelta < 18f
                && (navWasQuickFitted ? (ratio <= 0.78f || ratio >= 1.28f) : (ratio <= 0.72f));
        if (!quick) return false;
        if (!navWasQuickFitted) viewport.restore(navStartScale, navStartX, navStartY, navStartViewportAngle);
        if (!viewport.quickPinchToggle(navWasQuickFitted)) return false;
        removeCallbacks(navigationFrame); navigationFrameScheduled = false;
        navigating = false; fingerA = fingerB = -1;
        getParent().requestDisallowInterceptTouchEvent(false);
        viewportChanged();
        return true;
    }
    void endNavigation() {
        fingerA = fingerB = -1;
        if (!navigating) return;
        if (navigationFrameScheduled) drawNavigationFrame();
        navigating = false; getParent().requestDisallowInterceptTouchEvent(false);
        if (viewport.zoom == 1 && viewport.scale() == 1 && !viewport.isRotated()) {
            disconnectDisplay(); updateViewport(); invalidate();
        }
        if (direct == null) post(this::connectDisplay); else scheduleWet();
        app.onViewportTimelapseTick();
    }
    private void drawNavigationFrame() {
        removeCallbacks(navigationFrame); navigationFrameScheduled = false;
        if (!navigating) return;
        lastNavigationFrame = SystemClock.uptimeMillis();
        long began = System.nanoTime();
        updateViewport();
        long rendered = System.nanoTime();
        pending.clear(); pending.add(0, 0, getWidth(), getHeight()); flush(true);
        // Keep Android's retained drawing commands current without requesting a
        // compositor frame for every finger movement on the direct display path.
        if (direct != null) app.selectionFeedback.retainForNextDraw(this, new Rect(0, 0, getWidth(), getHeight()));
        app.refreshRotationBadgeDirect();
        lastNavigationRasterNanos = rendered-began;
        lastNavigationPresentNanos = System.nanoTime()-rendered;
        navigationFrameCount++;
    }

    // Wet paint

    private void scheduleWet() {
        // Yield between slices; input queued during the last slice runs
        // before the next idle callback. Only completed sweeps wait a frame;
        // flowing water runs ahead, except a small wash's slowing tail.
        if (wet != null && wet.framePending()) scheduleWet(1);
        else if (wet != null && wet.flowing())
            scheduleWet((int)Math.max(1, wet.flowFrameMillis() - (SystemClock.uptimeMillis() - wetFrameStarted)));
        else scheduleWet(WetWatercolor.FRAME_MS);
    }
    private void scheduleWet(int delayMillis) {
        if (wet != null && wet.isAnimating() && !wetHeld() && app.resumed && hasWindowFocus() && !app.loading && !navigating) {
            // Start reading the tilt now, so it is ready when the paint first moves.
            app.canvasGravity.listen(true);
            if (!wetScheduled) { wetScheduled = true; postDelayed(wetStep, delayMillis); }
            if (wet.running()) app.wetDroplet.start();
        }
    }
    /** The wet paint, started on the canvas the wet canvas setting asks for if there is none. */
    private void wetPaint() {
        if (wet == null) wet = app.paint.wetCanvas ? new WetWatercolor(document, app.paint.wetness) : new WetWatercolor(document);
    }
    /** The stroke being drawn keeps wet paint still until it is finished. */
    private boolean wetHeld() { return stroke != null && stroke.holdsWetPaint(); }
    /** About how much wet paint is left to move, or 0 when it isn't moving. */
    int wetWork() { return wetScheduled && wet != null ? Math.max(1, wet.remainingWork()) : 0; }
    private void cancelWetCallback() {
        removeCallbacks(wetStep); wetQueue.removeIdleHandler(wetIdle); wetScheduled = false;
    }
    private void advanceWet() {
        wetScheduled = false;
        if (wet == null || wetHeld() || !app.resumed || !hasWindowFocus() || app.loading || navigating) {
            app.canvasGravity.listen(false); return;
        }
        boolean drawing = stroke != null;
        long budget = wetBudget.nanos(drawing, wet.strokePixels(), wet.activePixels(), SystemClock.uptimeMillis());
        // Submit the pen's outstanding pixels before adding more display work.
        if (budget == 0 || !pending.isEmpty()) { scheduleWet(16); return; }
        long start = System.nanoTime();
        app.canvasGravity.apply(wet);
        int frame = wet.frame();
        long sliceStarted = SystemClock.uptimeMillis();
        wetChanged |= wet.advance(drawing, wetBudget.tiles(budget, drawing), budget / 2, drawing ? 96 : 192);
        long computed = System.nanoTime();
        if (wet.frame() != frame) wetFrameStarted = sliceStarted;
        // Presenting every slice of fast-running water would cost more than working it out.
        // While drawing, each slice still shows its own changes, or the pen's next event
        // would have to render all the water's held-back ones.
        long now = SystemClock.uptimeMillis();
        boolean show = drawing || !wet.flowing() || now - lastWetShown >= WET_SHOW_MS;
        if (show) { renderDirty(); lastWetShown = now; }
        long rendered = System.nanoTime();
        if (show) flush(true);
        if (show && wetChanged) app.onWetTimelapseTick();
        long finished = System.nanoTime();
        lastWetComputeNanos = computed - start;
        lastWetRenderNanos = rendered - computed;
        lastWetPresentNanos = finished - rendered;
        wetMaxSliceNanos = Math.max(wetMaxSliceNanos, finished - start);
        wetSliceCount++;
        wetBudget.completed(finished - start, wet.advancedTiles(), drawing, SystemClock.uptimeMillis());
        if (wet.isAnimating()) scheduleWet();
        else {
            app.canvasGravity.listen(false);
            if (wetChanged && stroke == null) { wetChanged = false; app.recovery(); }
        }
    }
    boolean stroking() { return stroke != null; }
    /**
     * Lays in full the brush dabs so far shown only as a glaze, e.g. before the brush's ink
     * changes outside a stroke: they trade ink with it in order. False if there were none.
     */
    boolean layQueuedPaint() {
        if (wet == null || wet.queuedDabs() == 0) return false;
        wetChanged |= wet.layQueued(stroke != null);
        renderDirty(); flush(true);
        return true;
    }
    /** Stops wet blending, leaving the paint as it is. */
    void dryWet() {
        cancelWetCallback();
        boolean laid = layQueuedPaint();
        // Running water's last changes may not have reached the panel yet.
        if (!laid && wet != null && wet.flowing()) { renderDirty(); flush(true); }
        app.canvasGravity.listen(false);
        wet = null; if (app.wetDroplet != null) app.wetDroplet.dried();
        if (wetChanged) { wetChanged = false; app.recovery(); }
    }

    void close() {
        finishStroke(); dryWet(); disconnectDisplay(); input.close();
        guideRenderer.clear();
        if (display != null) display.recycle();
        if (viewportBitmap != null) { viewportBitmap.close(); viewportBitmap = null; }
        display = null; renderPixels = new int[0]; document = null;
    }
}
