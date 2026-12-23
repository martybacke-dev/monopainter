package io.github.mpdairy.monopaint;

import android.view.MotionEvent;
import android.view.View;

/**
 * Tagging and routing helpers for Monopainter's hold-to-view tooltip system.
 * Any control tagged via {@link #set(View, String)} or {@link #setDynamic(View, String)}
 * displays its description after holding for {@link TooltipCatalog#holdDelayMs()}.
 */
final class Tooltips {
    private static TooltipController active;

    private Tooltips() { }

    static void attach(TooltipController controller) {
        active = controller;
    }

    static void detach(TooltipController controller) {
        if (active == controller) active = null;
    }

    static void set(View view, String key) {
        if (view != null) view.setTag(R.id.tooltip_key, key);
    }

    static void setDynamic(View view, String text) {
        if (view != null) view.setTag(R.id.tooltip_text, text);
    }

    static boolean hasTooltip(View view) {
        if (view == null) return false;
        return view.getTag(R.id.tooltip_text) != null || view.getTag(R.id.tooltip_key) != null;
    }

    static String resolve(View view, TooltipCatalog catalog) {
        if (view == null) return null;
        Object dynamic = view.getTag(R.id.tooltip_text);
        if (dynamic instanceof String && !((String) dynamic).trim().isEmpty()) {
            return ((String) dynamic).trim();
        }
        Object key = view.getTag(R.id.tooltip_key);
        if (key instanceof String && catalog != null) {
            return catalog.text((String) key);
        }
        return null;
    }

    static boolean onWindowTouch(View windowRoot, MotionEvent event, View tokenView) {
        TooltipController controller = active;
        return controller != null && controller.onTouch(windowRoot, event, tokenView);
    }

    static void dismiss() {
        TooltipController controller = active;
        if (controller != null) controller.dismiss();
    }
}
