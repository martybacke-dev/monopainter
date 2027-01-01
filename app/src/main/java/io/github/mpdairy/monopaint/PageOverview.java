package io.github.mpdairy.monopaint;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.GridView;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Scrollable page previews with multi-select and in-view drag-and-drop reordering.
 * Decoding never selects a page or disturbs its undo history.
 */
final class PageOverview extends GridView implements AutoCloseable {
    interface Listener {
        void onPageTap(int index);
        void onSelectionChanged();
        void onPageDragMoved(int from, int to);
    }

    private DrawingBook.Snapshot snapshot;
    private final int rotation;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final android.util.LruCache<Integer, Bitmap> thumbnails = new android.util.LruCache<>(48);
    private final HashSet<Integer> pending = new HashSet<>(), failed = new HashSet<>();
    private final ArrayList<Integer> tokens = new ArrayList<>();
    private int nextToken = 1;
    private volatile boolean closed;

    private boolean selectionMode;
    private final HashSet<Integer> selected = new HashSet<>();
    private Listener listener;

    private final int touchSlop;
    private boolean dragging;
    private int dragFrom = -1, dragTo = -1;
    private float downX, downY, dragX, dragY;
    private int downPos = INVALID_POSITION;
    private final Paint overlayPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dragDashPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Runnable startDrag = () -> {
        if (downPos == INVALID_POSITION || snapshot.count() <= 1 || closed) return;
        dragging = true;
        dragFrom = downPos;
        dragTo = downPos;
        dragX = downX;
        dragY = downY;
        if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
        invalidate();
        invalidateViews();
    };

    private final BaseAdapter adapter = new BaseAdapter() {
        @Override public int getCount() { return snapshot.pages.size(); }
        @Override public Object getItem(int position) { return position; }
        @Override public long getItemId(int position) { return position < tokens.size() ? tokens.get(position) : position; }
        @Override public View getView(int position, View recycled, ViewGroup parent) {
            Tile tile = recycled instanceof Tile ? (Tile) recycled : new Tile();
            tile.index = position;
            tile.token = position < tokens.size() ? tokens.get(position) : -1;
            String desc = "Page " + (position + 1) + (position == snapshot.index ? ", current page" : "");
            if (selectionMode) desc += selected.contains(position) ? ", selected" : ", not selected";
            tile.setContentDescription(desc);
            tile.setActivated(position == snapshot.index);
            tile.invalidate();
            request(position, tile.token);
            return tile;
        }
    };

    PageOverview(Context context, DrawingBook.Snapshot snapshot, int rotation) {
        super(context);
        this.snapshot = snapshot;
        this.rotation = rotation;
        this.touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        for (int i = 0; i < snapshot.pages.size(); i++) tokens.add(nextToken++);
        dragDashPaint.setStyle(Paint.Style.STROKE);
        dragDashPaint.setColor(Color.BLACK);
        dragDashPaint.setStrokeWidth(dp(2));
        dragDashPaint.setPathEffect(new DashPathEffect(new float[]{dp(6), dp(4)}, 0));
        setNumColumns(AUTO_FIT);
        setColumnWidth(dp(140));
        setStretchMode(STRETCH_COLUMN_WIDTH);
        setHorizontalSpacing(dp(12));
        setVerticalSpacing(dp(12));
        setPadding(dp(16), dp(12), dp(16), dp(12));
        setClipToPadding(false);
        setBackgroundColor(Color.WHITE);
        setAdapter(adapter);
        setOnItemClickListener((parent, view, position, id) -> {
            if (dragging) return;
            if (selectionMode) {
                toggleSelected(position);
            } else if (listener != null) {
                listener.onPageTap(position);
            }
        });
    }

    void setListener(Listener listener) { this.listener = listener; }
    int pageCount() { return snapshot.pages.size(); }
    int currentPageIndex() { return snapshot.index; }
    boolean isSelectionMode() { return selectionMode; }

    void setSelectionMode(boolean enabled) {
        if (selectionMode == enabled) return;
        selectionMode = enabled;
        selected.clear();
        invalidateViews();
        if (listener != null) listener.onSelectionChanged();
    }

    void toggleSelected(int position) {
        if (position < 0 || position >= snapshot.pages.size()) return;
        if (!selected.add(position)) selected.remove(position);
        invalidateViews();
        if (listener != null) listener.onSelectionChanged();
    }

    void selectAll() {
        selected.clear();
        for (int i = 0; i < snapshot.pages.size(); i++) selected.add(i);
        invalidateViews();
        if (listener != null) listener.onSelectionChanged();
    }

    void clearSelection() {
        selected.clear();
        invalidateViews();
        if (listener != null) listener.onSelectionChanged();
    }

    int selectedCount() { return selected.size(); }

    int[] selectedIndices() {
        int[] out = new int[selected.size()];
        int i = 0;
        for (Integer idx : selected) out[i++] = idx;
        Arrays.sort(out);
        return out;
    }

    /** Updates the grid after moving one page, preserving cached thumbnails without re-decoding. */
    void onPageMoved(int from, int to, DrawingBook.Snapshot updated) {
        if (from >= 0 && from < tokens.size() && to >= 0 && to < tokens.size()) {
            Integer tok = tokens.remove(from);
            tokens.add(to, tok);
        } else {
            resetTokens(updated.pages.size());
        }
        if (!selected.isEmpty()) {
            HashSet<Integer> remapped = new HashSet<>();
            for (Integer idx : selected) {
                if (idx == from) remapped.add(to);
                else if (from < to && idx > from && idx <= to) remapped.add(idx - 1);
                else if (from > to && idx >= to && idx < from) remapped.add(idx + 1);
                else remapped.add(idx);
            }
            selected.clear();
            selected.addAll(remapped);
        }
        snapshot = updated;
        adapter.notifyDataSetChanged();
        if (listener != null) listener.onSelectionChanged();
    }

    /** Updates the grid after deleting one or more pages, preserving remaining thumbnails. */
    void onPagesDeleted(int[] deletedSorted, DrawingBook.Snapshot updated) {
        if (deletedSorted != null) {
            for (int i = deletedSorted.length - 1; i >= 0; i--) {
                int idx = deletedSorted[i];
                if (idx >= 0 && idx < tokens.size()) {
                    Integer removed = tokens.remove(idx);
                    if (removed != null) thumbnails.remove(removed);
                }
            }
        }
        if (tokens.size() != updated.pages.size()) resetTokens(updated.pages.size());
        selected.clear();
        snapshot = updated;
        adapter.notifyDataSetChanged();
        if (listener != null) listener.onSelectionChanged();
    }

    /** Updates the grid after duplicating one page, cloning its cached thumbnail if ready. */
    void onPageDuplicated(int sourceIndex, DrawingBook.Snapshot updated) {
        int newToken = nextToken++;
        if (sourceIndex >= 0 && sourceIndex < tokens.size()) {
            Integer srcToken = tokens.get(sourceIndex);
            tokens.add(sourceIndex + 1, newToken);
            Bitmap cached = thumbnails.get(srcToken);
            if (cached != null && !cached.isRecycled()) {
                thumbnails.put(newToken, cached.copy(Bitmap.Config.ARGB_8888, false));
            }
        } else {
            resetTokens(updated.pages.size());
        }
        selected.clear();
        snapshot = updated;
        adapter.notifyDataSetChanged();
        if (listener != null) listener.onSelectionChanged();
    }

    /** Updates the grid after inserting blank pages at {@code position}. */
    void onPagesInserted(int position, int count, DrawingBook.Snapshot updated) {
        if (position >= 0 && position <= tokens.size() && count > 0) {
            for (int i = 0; i < count; i++) tokens.add(position + i, nextToken++);
        } else {
            resetTokens(updated.pages.size());
        }
        selected.clear();
        snapshot = updated;
        adapter.notifyDataSetChanged();
        if (listener != null) listener.onSelectionChanged();
    }

    private void resetTokens(int count) {
        tokens.clear();
        thumbnails.evictAll();
        pending.clear();
        failed.clear();
        for (int i = 0; i < count; i++) tokens.add(nextToken++);
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        int action = ev.getActionMasked();
        switch (action) {
            case MotionEvent.ACTION_DOWN:
                downX = ev.getX();
                downY = ev.getY();
                downPos = pointToPosition((int) downX, (int) downY);
                dragging = false;
                removeCallbacks(startDrag);
                if (downPos != INVALID_POSITION && snapshot.count() > 1) {
                    postDelayed(startDrag, 350);
                }
                return super.onTouchEvent(ev);
            case MotionEvent.ACTION_MOVE:
                if (!dragging) {
                    if (Math.hypot(ev.getX() - downX, ev.getY() - downY) > touchSlop) {
                        removeCallbacks(startDrag);
                    }
                    return super.onTouchEvent(ev);
                }
                dragX = ev.getX();
                dragY = ev.getY();
                int hover = pointToPosition((int) dragX, (int) dragY);
                if (hover != INVALID_POSITION) dragTo = hover;
                int edge = dp(44);
                if (dragY < edge) smoothScrollBy(-dp(20), 60);
                else if (dragY > getHeight() - edge) smoothScrollBy(dp(20), 60);
                invalidate();
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                removeCallbacks(startDrag);
                if (dragging) {
                    int from = dragFrom;
                    int to = dragTo;
                    dragging = false;
                    dragFrom = -1;
                    dragTo = -1;
                    if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
                    invalidate();
                    invalidateViews();
                    if (action == MotionEvent.ACTION_UP && from >= 0 && to >= 0 && from != to && listener != null) {
                        listener.onPageDragMoved(from, to);
                    }
                    return true;
                }
                return super.onTouchEvent(ev);
            default:
                return super.onTouchEvent(ev);
        }
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        super.dispatchDraw(canvas);
        if (!dragging || dragFrom < 0) return;

        int first = getFirstVisiblePosition();
        if (dragTo >= first && dragTo < first + getChildCount()) {
            View target = getChildAt(dragTo - first);
            if (target != null && dragTo != dragFrom) {
                float barX = dragTo < dragFrom ? target.getLeft() - dp(4) : target.getRight() + dp(4);
                barX = Math.max(dp(3), Math.min(getWidth() - dp(3), barX));
                overlayPaint.setStyle(Paint.Style.FILL);
                overlayPaint.setColor(Color.BLACK);
                canvas.drawRect(barX - dp(2.5f), target.getTop() + dp(4), barX + dp(2.5f), target.getBottom() - dp(4), overlayPaint);
            }
        }

        String label = dragTo == dragFrom
                ? "Drag page " + (dragFrom + 1) + " to reorder"
                : "Move page " + (dragFrom + 1) + " → " + (dragTo + 1);
        overlayPaint.setTextSize(dp(15));
        overlayPaint.setTextAlign(Paint.Align.CENTER);
        float textWidth = overlayPaint.measureText(label);
        float pillW = textWidth + dp(24);
        float pillH = dp(34);
        float cx = Math.max(pillW / 2f + dp(8), Math.min(getWidth() - pillW / 2f - dp(8), dragX));
        float cy = Math.max(pillH / 2f + dp(8), dragY - dp(42));
        RectF pill = new RectF(cx - pillW / 2f, cy - pillH / 2f, cx + pillW / 2f, cy + pillH / 2f);
        overlayPaint.setStyle(Paint.Style.FILL);
        overlayPaint.setColor(Color.WHITE);
        canvas.drawRoundRect(pill, dp(6), dp(6), overlayPaint);
        overlayPaint.setStyle(Paint.Style.STROKE);
        overlayPaint.setStrokeWidth(dp(2));
        overlayPaint.setColor(Color.BLACK);
        canvas.drawRoundRect(pill, dp(6), dp(6), overlayPaint);
        overlayPaint.setStyle(Paint.Style.FILL);
        canvas.drawText(label, cx, cy - (overlayPaint.ascent() + overlayPaint.descent()) / 2f, overlayPaint);
    }

    private int dp(float value) { return Math.round(value * getResources().getDisplayMetrics().density); }

    private void request(int index, int token) {
        if (closed || token < 0 || thumbnails.get(token) != null || failed.contains(token) || !pending.add(token)) return;
        final DrawingBook.Snapshot snap = this.snapshot;
        worker.execute(() -> {
            Bitmap result = null;
            try {
                if (closed || index >= snap.pages.size()) return;
                ToneDocument document = snap.page(index);
                if (!closed) result = thumbnail(document);
            } catch (java.io.IOException | RuntimeException error) {
                android.util.Log.w(ProbeActivity.TAG, "Could not preview page " + (index + 1), error);
            }
            final Bitmap ready = result;
            post(() -> {
                pending.remove(token);
                if (closed) { if (ready != null) ready.recycle(); return; }
                if (ready == null) failed.add(token);
                else thumbnails.put(token, ready);
                invalidateViews();
            });
        });
    }

    static Bitmap thumbnail(ToneDocument document) {
        float scale = Math.min(1, 240f / Math.max(document.width, document.height));
        int width = Math.max(1, Math.round(document.width * scale)), height = Math.max(1, Math.round(document.height * scale));
        int[] pixels = new int[width * height];
        for (int y = 0; y < height; y++) {
            if (Thread.currentThread().isInterrupted()) return null;
            for (int x = 0; x < width; x++) {
                int sum = 0;
                for (int sy = 0; sy < 4; sy++) for (int sx = 0; sx < 4; sx++) {
                    int px = Math.min(document.width - 1, (int) ((x + (sx + .5f) / 4) * document.width / width));
                    int py = Math.min(document.height - 1, (int) ((y + (sy + .5f) / 4) * document.height / height));
                    sum += document.compositeTone(px, py);
                }
                int tone = (sum + 8) / 16; pixels[y * width + x] = Color.rgb(tone, tone, tone);
            }
        }
        return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888);
    }

    /** A copy turned by {@code -90*rotation} degrees, matching how the app shows a page. */
    static Bitmap turned(Bitmap bitmap, int rotation) {
        if (rotation % 4 == 0) return bitmap;
        android.graphics.Matrix turn = new android.graphics.Matrix(); turn.setRotate(-90 * rotation);
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.getWidth(), bitmap.getHeight(), turn, false);
    }

    @Override
    public void close() {
        closed = true;
        removeCallbacks(startDrag);
        worker.shutdownNow();
        thumbnails.evictAll();
    }

    private final class Tile extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private int index;
        private int token = -1;

        Tile() { super(PageOverview.this.getContext()); }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            int width = MeasureSpec.getSize(widthSpec);
            float ratio = rotation % 2 == 0 ? (float) snapshot.height / snapshot.width : (float) snapshot.width / snapshot.height;
            setMeasuredDimension(width, Math.round((width - dp(12)) * Math.min(1.5f, ratio)) + dp(44));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            boolean current = index == snapshot.index;
            boolean isSelected = selectionMode && selected.contains(index);
            boolean isDraggedSource = dragging && index == dragFrom;
            float bottom = getHeight() - dp(32), inset = dp(4);
            paint.setColor(Color.WHITE); paint.setStyle(Paint.Style.FILL);
            canvas.drawRect(0, 0, getWidth(), getHeight(), paint);

            Bitmap bitmap = token >= 0 ? thumbnails.get(token) : null;
            if (bitmap != null && !bitmap.isRecycled()) {
                float width = rotation % 2 == 0 ? bitmap.getWidth() : bitmap.getHeight();
                float height = rotation % 2 == 0 ? bitmap.getHeight() : bitmap.getWidth();
                float scale = Math.min((getWidth() - 2 * inset) / width, (bottom - 2 * inset) / height);
                canvas.save();
                canvas.translate(getWidth() / 2f, bottom / 2);
                canvas.rotate(-90 * rotation);
                canvas.scale(scale, scale);
                paint.setAlpha(isDraggedSource ? 90 : 255);
                canvas.drawBitmap(bitmap, -bitmap.getWidth() / 2f, -bitmap.getHeight() / 2f, paint);
                paint.setAlpha(255);
                canvas.restore();
            } else {
                paint.setColor(Color.DKGRAY); paint.setTextSize(dp(13)); paint.setTextAlign(Paint.Align.CENTER);
                canvas.drawText(failed.contains(token) ? "Preview unavailable" : "Loading…", getWidth() / 2f, bottom / 2, paint);
            }

            if (isDraggedSource) {
                canvas.drawRect(inset, inset, getWidth() - inset, bottom - inset / 2, dragDashPaint);
            } else {
                paint.setColor(Color.BLACK); paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(dp(current || isSelected ? 3 : 1));
                canvas.drawRect(inset / 2, inset / 2, getWidth() - inset / 2, bottom, paint);
            }

            // Footer bar with page number
            paint.setStyle(Paint.Style.FILL);
            if (current) {
                paint.setColor(Color.BLACK);
                canvas.drawRect(inset / 2, bottom, getWidth() - inset / 2, getHeight(), paint);
            }
            paint.setColor(current ? Color.WHITE : Color.BLACK);
            paint.setTextSize(dp(16));
            paint.setTextAlign(Paint.Align.CENTER);
            canvas.drawText(Integer.toString(index + 1), getWidth() / 2f, bottom + dp(16) - (paint.ascent() + paint.descent()) / 2, paint);

            // Selection checkbox badge in top-right corner when in selection mode
            if (selectionMode) {
                float boxSize = dp(24);
                float right = getWidth() - dp(8);
                float top = dp(8);
                float left = right - boxSize;
                float boxBottom = top + boxSize;
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(isSelected ? Color.BLACK : Color.WHITE);
                canvas.drawRect(left, top, right, boxBottom, paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(dp(2));
                paint.setColor(Color.BLACK);
                canvas.drawRect(left, top, right, boxBottom, paint);
                if (isSelected) {
                    paint.setColor(Color.WHITE);
                    paint.setStrokeWidth(dp(2.5f));
                    paint.setStrokeCap(Paint.Cap.ROUND);
                    paint.setStrokeJoin(Paint.Join.ROUND);
                    canvas.drawLine(left + dp(5), top + dp(12), left + dp(10), top + dp(17), paint);
                    canvas.drawLine(left + dp(10), top + dp(17), left + dp(19), top + dp(7), paint);
                }
            }
        }
    }
}
