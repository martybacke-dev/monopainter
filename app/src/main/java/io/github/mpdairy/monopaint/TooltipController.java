package io.github.mpdairy.monopaint;

import android.graphics.Color;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.PopupWindow;
import android.widget.TextView;
import io.github.mpdairy.fasteink.PanelCoordinates;
import java.io.IOException;
import java.io.InputStream;

/**
 * Displays crisp, monochrome, app-rotated tooltips when the user holds any tagged
 * control for {@link TooltipCatalog#holdDelayMs()} (default 1 s). After the pen or
 * finger lifts, the tooltip stays visible for the duration configured in Settings
 * (default 5 s from {@code tooltips.properties}).
 */
final class TooltipController {
    private final PaintActivity app;
    final TooltipCatalog catalog;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final int touchSlop;

    static final long HOVER_NAME_DELAY_MS = 500L;

    private View target;
    private View targetToken;
    private float downX, downY;
    private boolean triggered;
    private PopupWindow popup;

    private View hoverTarget;
    private java.util.function.Supplier<String> hoverNameProvider;
    private PopupWindow hoverPopup;

    private final Runnable showTask = this::onHoldElapsed;
    private final Runnable dismissTask = this::dismiss;
    private final Runnable hoverShowTask = this::onHoverElapsed;

    TooltipController(PaintActivity app) {
        this.app = app;
        this.touchSlop = ViewConfiguration.get(app).getScaledTouchSlop();
        TooltipCatalog loaded;
        try (InputStream stream = app.getAssets().open(TooltipCatalog.ASSET_NAME)) {
            loaded = TooltipCatalog.load(stream);
        } catch (IOException error) {
            Log.w(ProbeActivity.TAG, "Could not load tooltips.properties", error);
            loaded = TooltipCatalog.empty();
        }
        this.catalog = loaded;
    }

    boolean isShowing() {
        return popup != null && popup.isShowing();
    }

    private int dismissDelayMs() {
        return app.prefs.tooltipDismissMs(catalog.dismissDelayMs());
    }

    /**
     * Observes raw touch events for any window (main activity, PopupWindow, or AlertDialog).
     * Returns true only when consuming post-tooltip movement/release so the underlying control
     * does not accidentally activate after the user lifts their pen from reading a tooltip.
     */
    boolean onTouch(View windowRoot, MotionEvent event, View tokenView) {
        if (windowRoot == null || event == null) return false;
        int action = event.getActionMasked();
        if (event.getPointerCount() > 1) {
            cancelPending();
            return false;
        }
        switch (action) {
            case MotionEvent.ACTION_DOWN:
                dismissHover();
                dismiss();
                View hit = findTarget(windowRoot, event);
                if (hit != null) {
                    target = hit;
                    targetToken = tokenView != null ? tokenView : app.root;
                    downX = event.getRawX();
                    downY = event.getRawY();
                    triggered = false;
                    handler.postDelayed(showTask, catalog.holdDelayMs());
                } else {
                    target = null;
                    targetToken = null;
                    triggered = false;
                }
                return false;

            case MotionEvent.ACTION_MOVE:
                if (target != null && !triggered) {
                    if (Math.hypot(event.getRawX() - downX, event.getRawY() - downY) > touchSlop) {
                        cancelPending();
                    }
                    return false;
                }
                return triggered && target != app.maskButton;

            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                handler.removeCallbacks(showTask);
                if (triggered) {
                    boolean consume = action == MotionEvent.ACTION_UP && target != app.maskButton;
                    target = null;
                    targetToken = null;
                    triggered = false;
                    handler.removeCallbacks(dismissTask);
                    handler.postDelayed(dismissTask, dismissDelayMs());
                    return consume;
                }
                target = null;
                targetToken = null;
                return false;

            default:
                return false;
        }
    }

    void onPresetDragStarted(ToolButton button) {
        if (target == button && !triggered) {
            // Keep the tooltip timer suppressed once a drag begins.
            cancelPending();
        } else if (triggered) {
            dismiss();
        }
    }

    void onPresetDragMoved() {
        cancelPending();
        if (isShowing()) dismiss();
    }

    void onPresetDragEnded() {
        cancelPending();
    }

    private void onHoldElapsed() {
        View view = target;
        if (view == null || !view.isAttachedToWindow() || !view.isShown() || app.destroyed) {
            target = null;
            targetToken = null;
            return;
        }
        String text = Tooltips.resolve(view, catalog);
        if (text == null) {
            target = null;
            targetToken = null;
            return;
        }
        triggered = true;
        // Cancel the control's pressed state so buttons do not remain highlighted
        // (skip maskButton so MaskPeelTouch can keep tracking its peel gesture).
        if (view != app.maskButton) {
            long now = SystemClock.uptimeMillis();
            MotionEvent cancel = MotionEvent.obtain(now, now, MotionEvent.ACTION_CANCEL, 0, 0, 0);
            view.dispatchTouchEvent(cancel);
            cancel.recycle();
        }
        show(view, text, targetToken != null ? targetToken : app.root);
    }

    private void show(View anchor, String text, View tokenView) {
        dismissPopupOnly();
        if (app.pad != null) app.pad.disconnectDisplay();

        TextView label = new TextView(app);
        label.setText(text);
        label.setTextColor(Color.BLACK);
        label.setTextSize(SettingsForm.textSize(app.prefs.largeSettingsText()) - 1);
        label.setTypeface(null, Typeface.NORMAL);
        label.setPadding(app.dp(14), app.dp(10), app.dp(14), app.dp(10));
        label.setBackground(Ui.outline(Color.WHITE, app.dp(2), Color.BLACK, app.dp(6)));

        QuarterTurnLayout rotated = new QuarterTurnLayout(app);
        rotated.setTurn(app.appTurn());
        rotated.addView(label);

        PopupWindow tip = new PopupWindow(rotated, 0, 0, false);
        tip.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        tip.setTouchable(false);
        tip.setOutsideTouchable(false);
        tip.setElevation(0);
        tip.setAnimationStyle(0);
        tip.setWindowLayoutType(WindowManager.LayoutParams.TYPE_APPLICATION_ATTACHED_DIALOG);

        int rootW = Math.max(1, app.root.getWidth());
        int rootH = Math.max(1, app.root.getHeight());
        int margin = app.dp(12);
        int gap = app.dp(8);
        int maxWidth = Math.max(1, Math.min(app.dp(340), rootW - 2 * margin));
        rotated.measure(
                View.MeasureSpec.makeMeasureSpec(maxWidth, View.MeasureSpec.AT_MOST),
                View.MeasureSpec.makeMeasureSpec(Math.max(1, rootH - 2 * margin), View.MeasureSpec.AT_MOST));
        int tipWidth = Math.min(maxWidth, rotated.getMeasuredWidth());
        int tipHeight = Math.min(Math.max(1, rootH - 2 * margin), rotated.getMeasuredHeight());

        RectF area = Popups.rect(margin, margin, Math.max(1, rootW - 2 * margin), Math.max(1, rootH - 2 * margin));
        RectF anchorRect = Popups.bounds(app.root, anchor);
        RectF bounds;
        boolean sideToolbar = !app.landscape && anchorRect.width() <= app.dp(120)
                && (anchorRect.left <= app.dp(96) || anchorRect.right >= rootW - app.dp(96));
        if (sideToolbar) {
            bounds = Popups.besideAnchor(anchorRect, area, tipWidth, tipHeight, false, gap);
        } else {
            float top = anchorRect.bottom + gap;
            if (top + tipHeight > area.bottom) {
                top = anchorRect.top - tipHeight - gap;
            }
            float left = anchorRect.centerX() - tipWidth / 2f;
            bounds = Popups.rect(
                    Popups.clamp(left, area.left, Math.max(area.left, area.right - tipWidth)),
                    Popups.clamp(top, area.top, Math.max(area.top, area.bottom - tipHeight)),
                    tipWidth,
                    tipHeight);
        }

        // Always map from app.root so dialog DecorView tokens still place in upright panel coordinates.
        RectF windowRect = new RectF(bounds);
        PanelCoordinates.fromView(app.root).mapRect(windowRect);
        int left = Math.round(windowRect.left);
        int top = Math.round(windowRect.top);
        int width = Math.max(1, Math.round(windowRect.width()));
        int height = Math.max(1, Math.round(windowRect.height()));

        tip.setWidth(width);
        tip.setHeight(height);
        tip.setOnDismissListener(() -> {
            if (popup == tip) {
                popup = null;
                if (app.pad != null && !app.destroyed && !app.canvasCovered()) {
                    app.pad.post(app.pad::connectDisplay);
                }
            }
        });
        try {
            View anchorToken = tokenView.isAttachedToWindow() ? tokenView : app.root;
            if (!anchorToken.isAttachedToWindow()) return;
            popup = tip;
            tip.showAtLocation(anchorToken, Gravity.TOP | Gravity.LEFT, left, top);
        } catch (WindowManager.BadTokenException error) {
            popup = null;
        }
    }

    private void cancelPending() {
        handler.removeCallbacks(showTask);
        if (!triggered) {
            target = null;
            targetToken = null;
        }
    }

    private void dismissPopupOnly() {
        handler.removeCallbacks(dismissTask);
        PopupWindow open = popup;
        popup = null;
        if (open != null && open.isShowing()) {
            try { open.dismiss(); } catch (IllegalArgumentException ignored) { }
        }
    }

    void dismiss() {
        dismissHover();
        handler.removeCallbacks(showTask);
        handler.removeCallbacks(dismissTask);
        target = null;
        targetToken = null;
        triggered = false;
        PopupWindow open = popup;
        popup = null;
        if (open != null && open.isShowing()) {
            try { open.dismiss(); } catch (IllegalArgumentException ignored) { }
            if (app.pad != null && !app.destroyed && !app.canvasCovered()) {
                app.pad.post(app.pad::connectDisplay);
            }
        }
    }

    /** Attaches a stylus-hover name badge that appears after hovering for {@link #HOVER_NAME_DELAY_MS}. */
    void attachBrushHover(View button, java.util.function.Supplier<String> nameProvider) {
        if (button == null || nameProvider == null) return;
        button.setOnHoverListener((v, event) -> {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_HOVER_ENTER) {
                if (hoverTarget != v) {
                    dismissHover();
                    hoverTarget = v;
                    hoverNameProvider = nameProvider;
                    handler.postDelayed(hoverShowTask, HOVER_NAME_DELAY_MS);
                }
            } else if (action == MotionEvent.ACTION_HOVER_MOVE) {
                if (hoverTarget != v) {
                    dismissHover();
                    hoverTarget = v;
                    hoverNameProvider = nameProvider;
                    handler.postDelayed(hoverShowTask, HOVER_NAME_DELAY_MS);
                }
            } else if (action == MotionEvent.ACTION_HOVER_EXIT) {
                if (hoverTarget == v) {
                    dismissHover();
                }
            }
            return false;
        });
    }

    private void onHoverElapsed() {
        View view = hoverTarget;
        java.util.function.Supplier<String> provider = hoverNameProvider;
        if (view == null || provider == null || !view.isAttachedToWindow() || !view.isShown()
                || app.destroyed || app.canvasCovered() || isShowing()) {
            hoverTarget = null;
            hoverNameProvider = null;
            return;
        }
        String name = provider.get();
        if (name == null || name.trim().isEmpty()) return;
        showHoverName(view, name.trim());
    }

    private void showHoverName(View anchor, String name) {
        dismissHoverPopupOnly();
        TextView label = new TextView(app);
        label.setText(name);
        label.setTextColor(Color.BLACK);
        label.setTextSize(SettingsForm.textSize(app.prefs.largeSettingsText()));
        label.setTypeface(null, Typeface.BOLD);
        label.setPadding(app.dp(12), app.dp(7), app.dp(12), app.dp(7));
        label.setBackground(Ui.outline(Color.WHITE, app.dp(2), Color.BLACK, app.dp(6)));

        QuarterTurnLayout rotated = new QuarterTurnLayout(app);
        rotated.setTurn(app.appTurn());
        rotated.addView(label);

        PopupWindow tip = new PopupWindow(rotated, 0, 0, false);
        tip.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        tip.setTouchable(false);
        tip.setOutsideTouchable(false);
        tip.setElevation(0);
        tip.setAnimationStyle(0);
        tip.setWindowLayoutType(WindowManager.LayoutParams.TYPE_APPLICATION_ATTACHED_DIALOG);

        int rootW = Math.max(1, app.root.getWidth());
        int rootH = Math.max(1, app.root.getHeight());
        int margin = app.dp(12);
        int gap = app.dp(8);
        int maxWidth = Math.max(1, Math.min(app.dp(280), rootW - 2 * margin));
        rotated.measure(
                View.MeasureSpec.makeMeasureSpec(maxWidth, View.MeasureSpec.AT_MOST),
                View.MeasureSpec.makeMeasureSpec(Math.max(1, rootH - 2 * margin), View.MeasureSpec.AT_MOST));
        int tipWidth = Math.min(maxWidth, rotated.getMeasuredWidth());
        int tipHeight = Math.min(Math.max(1, rootH - 2 * margin), rotated.getMeasuredHeight());

        RectF area = Popups.rect(margin, margin, Math.max(1, rootW - 2 * margin), Math.max(1, rootH - 2 * margin));
        RectF anchorRect = Popups.bounds(app.root, anchor);
        RectF bounds = Popups.besideAnchor(anchorRect, area, tipWidth, tipHeight, app.landscape, gap);

        RectF windowRect = new RectF(bounds);
        PanelCoordinates.fromView(app.root).mapRect(windowRect);
        int left = Math.round(windowRect.left);
        int top = Math.round(windowRect.top);
        int width = Math.max(1, Math.round(windowRect.width()));
        int height = Math.max(1, Math.round(windowRect.height()));

        tip.setWidth(width);
        tip.setHeight(height);
        tip.setOnDismissListener(() -> {
            if (hoverPopup == tip) hoverPopup = null;
        });
        try {
            if (!app.root.isAttachedToWindow()) return;
            hoverPopup = tip;
            tip.showAtLocation(app.root, Gravity.TOP | Gravity.LEFT, left, top);
        } catch (WindowManager.BadTokenException error) {
            hoverPopup = null;
        }
    }

    private void dismissHoverPopupOnly() {
        PopupWindow open = hoverPopup;
        hoverPopup = null;
        if (open != null && open.isShowing()) {
            try { open.dismiss(); } catch (IllegalArgumentException ignored) { }
        }
    }

    void dismissHover() {
        handler.removeCallbacks(hoverShowTask);
        hoverTarget = null;
        hoverNameProvider = null;
        dismissHoverPopupOnly();
    }

    /** Reverse-order DFS hit test over visible views to find the deepest tooltip-tagged view. */
    private static View findTarget(View view, MotionEvent event) {
        if (view.getVisibility() != View.VISIBLE || view.getWidth() <= 0 || view.getHeight() <= 0) {
            return null;
        }
        if (Ui.outside(view, event)) return null;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = group.getChildCount() - 1; i >= 0; i--) {
                View match = findTarget(group.getChildAt(i), event);
                if (match != null) return match;
            }
        }
        return Tooltips.hasTooltip(view) ? view : null;
    }
}
