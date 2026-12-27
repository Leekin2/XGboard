package io.github.leekin2.xgboard.visual;

import android.animation.ValueAnimator;
import android.app.Dialog;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.PorterDuff;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.DrawableWrapper;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.inputmethodservice.InputMethodService;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.TextView;
import io.github.leekin2.xgboard.DeviceCapabilities;
import io.github.leekin2.xgboard.BarOverlay;
import io.github.leekin2.xgboard.Prefs;
import io.github.leekin2.xgboard.xiaomi.XiaomiHyperMaterial;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Main visual orchestrator for XGboard's liquid-glass keys, optical AGSL contours, circular
 * toolbar pills, Monet/accent Enter key, 7-bar spacebar waveform, vector icons, and glass
 * sub-panels (Toolbox overflow menu, Emoji/GIF, Clipboard cards, Translate, Text Editing,
 * One-Handed controls).
 *
 * <p>Designed strictly as a layer above {@link XiaomiHyperMaterial} (which remains the sole
 * cross-window backdrop/blur and HyperOS bottom-bar owner). All session references are weak-backed
 * to prevent View/Window leaks, and steady-state 120Hz/144Hz PreDraw passes short-circuit with
 * zero allocations.
 */
public final class GlassVisualRuntime {
    private static final String DOCKED_ROOT_TAG = ".keyboard-base-area.keyboard-outline";
    private static final String FLOATING_ROOT_TAG = ".keyboard-base-area";
    private static final long HIDE_GRACE_MS = 450L;
    private static final String HEADER_ADDON_TAG = ".header-addon-button";
    private static final int[] STATE_ENABLED = {android.R.attr.state_enabled};
    private static final int[] STATE_ENABLED_ACTIVATED = {
            android.R.attr.state_enabled, android.R.attr.state_activated};
    private static final int[][] ACTIVE_ICON_STATES = {{android.R.attr.state_activated}, {}};

    private static final int KIND_EXTRA_PANEL_SURFACE = 1;
    private static final int KIND_HEADER_AREA = 2;
    private static final int KIND_LETTER_KEY = 4;
    private static final int KIND_MODIFIER_KEY = 8;
    private static final int KIND_SPACE_KEY = 16;
    private static final int KIND_ACTION_KEY = 32;
    private static final int KIND_CIRCLE_PILL = 64;
    private static final int KIND_CHIP = 128;
    private static final int KIND_ACTION_FG = 256;
    private static final int KIND_HIDE_DECOR = 512;
    private static final int KIND_SOFTEN_VOICE_RING = 1024;
    private static final int KIND_MENU_PILL = 2048;
    private static final int KIND_SELECTABLE_CIRCLE = 4096;
    private static final int KIND_EXPRESSION_TAB = 8192;

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final WeakHashMap<View, SessionState> SESSIONS = new WeakHashMap<>();
    private static final WeakHashMap<View, PanelHookState> PANEL_HOOKS = new WeakHashMap<>();
    private static final WeakHashMap<Window, Boolean> EXCLUDED_WINDOWS = new WeakHashMap<>();

    private static volatile boolean sHasExcludedWindows;
    private static volatile WeakReference<SessionState> sActiveSessionRef;
    private static volatile WeakReference<InputMethodService> sActiveImeRef;
    private static volatile WeakReference<View> sActiveVisiblePanelRef;
    private static volatile boolean sLastHookedPanelOpen;

    private GlassVisualRuntime() { }

    // ---- Public Lifecycle Entry Points (Contract #322 / #324 / #427) ----

    /**
     * Marks an IME {@link Window} as excluded (fullscreen extract mode, candidates-only, or
     * hidden input view). When {@code excluded} is {@code true}, immediately detaches PreDraw
     * observers and restores all modified visuals for every session/panel in that window.
     */
    public static void setWindowExcluded(Window win, boolean excluded) {
        if (win == null) return;
        try {
            synchronized (EXCLUDED_WINDOWS) {
                if (excluded) {
                    EXCLUDED_WINDOWS.put(win, Boolean.TRUE);
                } else {
                    EXCLUDED_WINDOWS.remove(win);
                }
                sHasExcludedWindows = !EXCLUDED_WINDOWS.isEmpty();
            }
            if (!excluded) return;

            GlassMotionRuntime.resetAll();
            View excludedDecor = null;
            try { excludedDecor = win.getDecorView(); } catch (Throwable ignored) { }

            List<View> views = snapshotSessionViews();
            for (int i = 0, n = views.size(); i < n; i++) {
                View iv = views.get(i);
                if (!matchesWindow(iv, win, excludedDecor)) continue;
                SessionState state = getSession(iv);
                if (state == null) continue;
                try {
                    cancelPendingCleanup(state);
                    state.hiding = true;
                    detachPreDraw(state);
                    if (state.wasApplied) {
                        restoreAllVisuals(state);
                        state.wasApplied = false;
                    }
                } catch (Throwable ignored) { }
            }

            List<View> panels = snapshotPanelViews();
            for (int i = 0, n = panels.size(); i < n; i++) {
                View p = panels.get(i);
                if (!matchesWindow(p, win, excludedDecor)) continue;
                PanelHookState hook = getPanelHook(p);
                if (hook != null) {
                    try {
                        detachPanelHookOnly(p, hook);
                        restoreAccessPointsPanel(p, hook);
                    } catch (Throwable ignored) { }
                }
            }
            sActiveVisiblePanelRef = null;
            sLastHookedPanelOpen = false;
        } catch (Throwable ignored) { }
    }

    /** Convenience overload accepting an {@link InputMethodService}. */
    public static void setWindowExcluded(InputMethodService ime, boolean excluded) {
        Window win = resolveWindowFromIme(ime);
        if (win != null) {
            setWindowExcluded(win, excluded);
        }
    }

    public static void onWindowShown(InputMethodService ime) {
        try {
            if (ime != null) {
                sActiveImeRef = new WeakReference<>(ime);
                Window imeWin = resolveWindowFromIme(ime);
                if (imeWin != null && isWindowExcluded(imeWin)) {
                    return;
                }
            }
            GlassVisualConfig.invalidateRuntimeFlags();
            List<View> views = snapshotSessionViews();
            for (int i = 0, n = views.size(); i < n; i++) {
                View iv = views.get(i);
                if (iv == null || !iv.isAttachedToWindow() || isViewInExcludedWindow(iv)) continue;
                SessionState state = getSession(iv);
                if (state == null) continue;
                try {
                    sActiveSessionRef = new WeakReference<>(state);
                    cancelPendingCleanup(state);
                    state.hiding = false;
                    state.structureDirty = true;
                    state.prefsDirty = true;
                    installObservers(iv, state);
                    applyIfReady(iv, state);
                } catch (Throwable ignored) { }
            }
        } catch (Throwable ignored) { }
    }

    public static void onWindowHidden() {
        try {
            GlassMotionRuntime.resetAll();
            List<View> views = snapshotSessionViews();
            for (int i = 0, n = views.size(); i < n; i++) {
                View iv = views.get(i);
                SessionState state = getSession(iv);
                if (state != null) {
                    scheduleHideGrace(iv, state);
                }
            }
            List<View> panels = snapshotPanelViews();
            for (int i = 0, n = panels.size(); i < n; i++) {
                View p = panels.get(i);
                PanelHookState hook = getPanelHook(p);
                if (hook != null) {
                    detachPanelHookOnly(p, hook);
                }
            }
            sActiveVisiblePanelRef = null;
            sLastHookedPanelOpen = false;
        } catch (Throwable ignored) { }
    }

    public static void onInputViewAttached(View inputView) {
        try {
            if (inputView == null) return;
            SessionState state = getOrCreateSession(inputView);
            if (isViewInExcludedWindow(inputView)) {
                // Gboard also rebuilds its keyboard while the window is still hidden, for example
                // after a theme change. onWindowShown only looks at known views, so keep this one.
                state.hiding = true;
                return;
            }
            sActiveSessionRef = new WeakReference<>(state);
            cancelPendingCleanup(state);
            state.hiding = false;
            state.structureDirty = true;
            state.prefsDirty = true;
            installObservers(inputView, state);
            applyIfReady(inputView, state);
        } catch (Throwable ignored) { }
    }

    public static void onInputViewDetached(View inputView) {
        try {
            if (inputView == null) return;
            GlassMotionRuntime.resetAll();
            SessionState state;
            synchronized (SESSIONS) {
                state = SESSIONS.remove(inputView);
            }
            if (state != null) {
                teardownSession(inputView, state);
            }
            GlassContourShader.clearCache();
        } catch (Throwable ignored) { }
    }

    public static void onInputViewWindowVisibilityChanged(View inputView, int visibility) {
        try {
            if (inputView == null) return;
            if (visibility == View.VISIBLE) {
                if (isViewInExcludedWindow(inputView)) {
                    SessionState existing = getSession(inputView);
                    if (existing != null) {
                        cancelPendingCleanup(existing);
                        existing.hiding = true;
                        detachPreDraw(existing);
                        if (existing.wasApplied) {
                            restoreAllVisuals(existing);
                            existing.wasApplied = false;
                        }
                    }
                    return;
                }
                GlassVisualConfig.invalidateRuntimeFlags();
                SessionState state = getOrCreateSession(inputView);
                sActiveSessionRef = new WeakReference<>(state);
                cancelPendingCleanup(state);
                state.hiding = false;
                state.structureDirty = true;
                state.prefsDirty = true;
                installObservers(inputView, state);
                applyIfReady(inputView, state);
            } else {
                GlassMotionRuntime.resetAll();
                SessionState state = getSession(inputView);
                if (state != null) {
                    scheduleHideGrace(inputView, state);
                }
            }
        } catch (Throwable ignored) { }
    }

    public static void onAccessPointsPanelAttached(View panelView) {
        try {
            if (panelView == null || XiaomiHyperMaterial.isBottomBarSubtree(panelView)) return;
            if (isViewInExcludedWindow(panelView)) return;
            ensurePanelLayoutHook(panelView);
            styleAccessPointsPanel(panelView, true);
            refreshHookedPanelState(panelView, true);
            WeakReference<View> ref = new WeakReference<>(panelView);
            panelView.post(() -> {
                View p = ref.get();
                if (p != null && p.isAttachedToWindow() && p.isShown() && !isViewInExcludedWindow(p)) {
                    styleAccessPointsPanel(p, false);
                    refreshHookedPanelState(p, true);
                } else {
                    refreshHookedPanelState(p, false);
                }
            });
        } catch (Throwable ignored) { }
    }

    public static void onAccessPointsPanelDetached(View panelView) {
        try {
            if (panelView == null) return;
            PanelHookState hook;
            synchronized (PANEL_HOOKS) {
                hook = PANEL_HOOKS.remove(panelView);
            }
            if (hook != null) {
                detachPanelHookOnly(panelView, hook);
                restoreAccessPointsPanel(panelView, hook);
            }
            refreshHookedPanelState(panelView, false);
        } catch (Throwable ignored) { }
    }

    public static void onAccessPointsPanelVisibilityChanged(View panelView, int visibility) {
        try {
            if (panelView == null || XiaomiHyperMaterial.isBottomBarSubtree(panelView)) return;
            boolean excluded = isViewInExcludedWindow(panelView);
            if (visibility != View.VISIBLE
                    || !panelView.isAttachedToWindow()
                    || !panelView.isShown()
                    || excluded) {
                PanelHookState hook = getPanelHook(panelView);
                if (hook != null) {
                    detachPanelHookOnly(panelView, hook);
                    if (excluded) {
                        restoreAccessPointsPanel(panelView, hook);
                    }
                }
                refreshHookedPanelState(panelView, false);
                return;
            }
            ensurePanelLayoutHook(panelView);
            styleAccessPointsPanel(panelView, false);
            refreshHookedPanelState(panelView, true);
            WeakReference<View> ref = new WeakReference<>(panelView);
            panelView.post(() -> {
                View p = ref.get();
                if (p != null && p.isAttachedToWindow() && p.isShown() && !isViewInExcludedWindow(p)) {
                    styleAccessPointsPanel(p, false);
                    refreshHookedPanelState(p, true);
                } else {
                    refreshHookedPanelState(p, false);
                }
            });
        } catch (Throwable ignored) { }
    }

    /**
     * Populates {@code out} with visible, attached key views from the active session's cached
     * target list (zero hierarchy traversal, zero allocations) for neighbor proximity glow.
     */
    public static void collectNeighborKeyViews(View sourceKey, List<View> out) {
        if (out == null) return;
        SessionState state = sActiveSessionRef != null ? sActiveSessionRef.get() : null;
        if (state == null || state.hiding) return;

        int keyMask = KIND_LETTER_KEY | KIND_MODIFIER_KEY | KIND_SPACE_KEY | KIND_ACTION_KEY;
        List<TaggedTarget> targets = state.targets;
        for (int i = 0, n = targets.size(); i < n; i++) {
            TaggedTarget t = targets.get(i);
            if ((t.kind & keyMask) == 0) continue;
            View v = t.view.get();
            if (v == null || v == sourceKey || !v.isAttachedToWindow() || v.getVisibility() != View.VISIBLE) {
                continue;
            }
            if (sourceKey != null && (isDescendantOf(v, sourceKey) || isDescendantOf(sourceKey, v))) {
                continue;
            }
            if (v.getWidth() > 0 && v.getHeight() > 0) {
                out.add(v);
            }
        }
    }

    /** Returns the active {@link InputMethodService}'s current {@link EditorInfo}, if available. */
    public static EditorInfo getCurrentEditorInfo() {
        InputMethodService ime = sActiveImeRef != null ? sActiveImeRef.get() : null;
        if (ime == null) return null;
        try {
            return ime.getCurrentInputEditorInfo();
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** Refreshes all live keyboard sessions on the main thread after a preference change. */
    public static void refreshAllSessions() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            MAIN.post(GlassVisualRuntime::refreshAllSessions);
            return;
        }
        try {
            List<View> views = snapshotSessionViews();
            for (int i = 0, n = views.size(); i < n; i++) {
                View iv = views.get(i);
                SessionState state = getSession(iv);
                if (state == null || !iv.isAttachedToWindow()) continue;
                if (isViewInExcludedWindow(iv)) {
                    if (state.wasApplied) {
                        restoreAllVisuals(state);
                        state.wasApplied = false;
                    }
                    continue;
                }
                state.prefsDirty = true;
                state.structureDirty = true;
                state.appliedConfigVersion = -1;
                if (!state.hiding) {
                    applyIfReady(iv, state);
                }
            }
            List<View> panels = snapshotPanelViews();
            for (int i = 0, n = panels.size(); i < n; i++) {
                View p = panels.get(i);
                if (p == null || !p.isAttachedToWindow()) continue;
                PanelHookState hook = getPanelHook(p);
                if (isViewInExcludedWindow(p)) {
                    if (hook != null) {
                        detachPanelHookOnly(p, hook);
                        restoreAccessPointsPanel(p, hook);
                    }
                    continue;
                }
                if (p.isShown()) {
                    styleAccessPointsPanel(p, true);
                } else if (hook != null) {
                    hook.appliedVersion = -1;
                    Context ctx = p.getContext();
                    if (ctx != null) {
                        GlassVisualConfig cfg = GlassVisualConfig.current(ctx);
                        if (!cfg.liquidKeys && !cfg.glassEnabled && !cfg.writingToolsGradient) {
                            restoreAccessPointsPanel(p, hook);
                        }
                    }
                }
            }
        } catch (Throwable ignored) { }
    }

    /** True when {@code view} is a key or surface currently managed by {@link GlassVisualRuntime}. */
    public static boolean isManagedTarget(View view) {
        if (view == null) return false;
        Drawable bg = view.getBackground();
        if (bg instanceof GlassKeyDrawable || bg instanceof GlassActionKeyDrawable) {
            return true;
        }
        if (view instanceof ImageView iv) {
            Drawable d = iv.getDrawable();
            if (d instanceof GlassKeyDrawable || d instanceof GlassActionKeyDrawable) {
                return true;
            }
        }
        SessionState state = sActiveSessionRef != null ? sActiveSessionRef.get() : null;
        return state != null && Boolean.TRUE.equals(state.managedViews.get(view));
    }

    // ---- Toolbox Overflow Menu (AccessPointsPanelV2) ----

    private static PanelHookState getPanelHook(View panelView) {
        if (panelView == null) return null;
        synchronized (PANEL_HOOKS) {
            return PANEL_HOOKS.get(panelView);
        }
    }

    private static boolean isPanelManagedByHook(View panelView) {
        if (panelView == null) return false;
        synchronized (PANEL_HOOKS) {
            return PANEL_HOOKS.containsKey(panelView);
        }
    }

    private static List<View> snapshotPanelViews() {
        synchronized (PANEL_HOOKS) {
            if (PANEL_HOOKS.isEmpty()) return Collections.emptyList();
            return new ArrayList<>(PANEL_HOOKS.keySet());
        }
    }

    private static PanelHookState getOrCreatePanelHook(View panelView) {
        synchronized (PANEL_HOOKS) {
            PanelHookState hook = PANEL_HOOKS.get(panelView);
            if (hook == null) {
                hook = new PanelHookState();
                PANEL_HOOKS.put(panelView, hook);
            }
            return hook;
        }
    }

    private static void ensurePanelLayoutHook(View panelView) {
        if (panelView == null || !panelView.isAttachedToWindow()) return;
        try {
            ViewTreeObserver vto = panelView.getViewTreeObserver();
            if (vto == null || !vto.isAlive()) return;
            PanelHookState hook = getOrCreatePanelHook(panelView);
            ViewTreeObserver cur = hook.vtoRef != null ? hook.vtoRef.get() : null;
            if (hook.listener != null && cur == vto && cur.isAlive()) {
                return;
            }
            detachPanelHookOnly(panelView, hook);
            WeakReference<View> panelRef = new WeakReference<>(panelView);
            WeakReference<PanelHookState> hookRef = new WeakReference<>(hook);
            ViewTreeObserver.OnGlobalLayoutListener listener = () -> {
                View p = panelRef.get();
                PanelHookState h = hookRef.get();
                if (p == null || !p.isAttachedToWindow() || !p.isShown() || isViewInExcludedWindow(p)) {
                    if (h != null) {
                        detachPanelHookOnly(p, h);
                    }
                    refreshHookedPanelState(p, false);
                    return;
                }
                styleAccessPointsPanel(p, false);
                refreshHookedPanelState(p, true);
            };
            vto.addOnGlobalLayoutListener(listener);
            hook.vtoRef = new WeakReference<>(vto);
            hook.listener = listener;
        } catch (Throwable ignored) { }
    }

    private static void detachPanelHookOnly(View panelView, PanelHookState hook) {
        if (hook == null || hook.listener == null) return;
        try {
            ViewTreeObserver orig = hook.vtoRef != null ? hook.vtoRef.get() : null;
            if (orig != null && orig.isAlive()) {
                orig.removeOnGlobalLayoutListener(hook.listener);
            }
            if (panelView != null) {
                ViewTreeObserver live = panelView.getViewTreeObserver();
                if (live != null && live.isAlive()) {
                    live.removeOnGlobalLayoutListener(hook.listener);
                }
            }
        } catch (Throwable ignored) { }
        hook.vtoRef = null;
        hook.listener = null;
    }

    private static boolean isPanelViewCurrentlyShown(View p) {
        return p != null
                && p.isAttachedToWindow()
                && p.getVisibility() == View.VISIBLE
                && p.isShown()
                && p.getAlpha() > 0.01f
                && p.getWidth() > 0
                && p.getHeight() > 0;
    }

    private static boolean isAccessPointsPanelView(View view, boolean inHeaderArea) {
        if (view == null) return false;
        String clsName = view.getClass().getName();
        if (clsName.endsWith(".AccessPointsPanelV2")
                || clsName.endsWith(".AccessPointsPanel")
                || clsName.endsWith(".AccessPointsPanelViewPager")
                || clsName.endsWith(".AccessPointsPanelViewPage")
                || clsName.endsWith(".AccessPointsPanelEditPage")) {
            return true;
        }
        if (inHeaderArea || isAccessPointsBarView(view) || isInsideAccessPointsBar(view)) {
            return false;
        }
        String resEntry = GlassVectorIcons.resolveResEntryName(view);
        if (resEntry == null) return false;
        String lower = resEntry.toLowerCase(Locale.ROOT);
        if (lower.contains("key_pos_header_")
                || lower.contains("access_points_entry")
                || lower.contains("access_points_bar")) {
            return false;
        }
        return "access_points_menu".equals(lower)
                || lower.startsWith("access_points_panel")
                || lower.startsWith("access_points_menu_panel")
                || lower.startsWith("access_points_overflow")
                || lower.startsWith("access_points_edit");
    }

    private static View findVisibleAccessPointsPanelInScope(View view, View skipSubtree, int depth) {
        if (view == null || view == skipSubtree || depth > 5 || view.getVisibility() != View.VISIBLE) {
            return null;
        }
        if (XiaomiHyperMaterial.isBottomBarSubtree(view)) return null;
        if (isAccessPointsPanelView(view, false) && isPanelViewCurrentlyShown(view)) {
            return view;
        }
        if (view instanceof ViewGroup vg) {
            for (int i = 0, c = vg.getChildCount(); i < c; i++) {
                View hit = findVisibleAccessPointsPanelInScope(vg.getChildAt(i), skipSubtree, depth + 1);
                if (hit != null) return hit;
            }
        }
        return null;
    }

    /** Zero-alloc, zero-lock check for whether any access-points panel is currently open on screen. */
    private static boolean isAccessPointsMenuOpenFast(SessionState state) {
        View hooked = sActiveVisiblePanelRef != null ? sActiveVisiblePanelRef.get() : null;
        if (isPanelViewCurrentlyShown(hooked)) {
            return true;
        }
        if (sLastHookedPanelOpen) {
            sLastHookedPanelOpen = false;
        }
        if (state != null) {
            View discovered = state.discoveredAccessPointsPanel != null
                    ? state.discoveredAccessPointsPanel.get() : null;
            if (isPanelViewCurrentlyShown(discovered)) {
                return true;
            }
        }
        return false;
    }

    private static void refreshHookedPanelState(View changedPanel, boolean likelyVisible) {
        try {
            if (likelyVisible
                    && changedPanel != null
                    && changedPanel.isAttachedToWindow()
                    && changedPanel.getVisibility() == View.VISIBLE
                    && changedPanel.isShown()
                    && !isViewInExcludedWindow(changedPanel)) {
                sActiveVisiblePanelRef = new WeakReference<>(changedPanel);
            } else {
                View cur = sActiveVisiblePanelRef != null ? sActiveVisiblePanelRef.get() : null;
                if (cur == changedPanel || !isPanelViewCurrentlyShown(cur) || isViewInExcludedWindow(cur)) {
                    View replacement = null;
                    List<View> panels = snapshotPanelViews();
                    for (int i = 0, n = panels.size(); i < n; i++) {
                        View p = panels.get(i);
                        if (p != changedPanel && isPanelViewCurrentlyShown(p) && !isViewInExcludedWindow(p)) {
                            replacement = p;
                            break;
                        }
                    }
                    sActiveVisiblePanelRef = replacement != null ? new WeakReference<>(replacement) : null;
                }
            }
            View active = sActiveVisiblePanelRef != null ? sActiveVisiblePanelRef.get() : null;
            boolean nowOpen = isPanelViewCurrentlyShown(active);
            if (nowOpen != sLastHookedPanelOpen) {
                sLastHookedPanelOpen = nowOpen;
                notifySessionsAccessPointsPanelChanged();
            }
        } catch (Throwable ignored) { }
    }

    private static void notifySessionsAccessPointsPanelChanged() {
        try {
            List<View> views = snapshotSessionViews();
            for (int i = 0, n = views.size(); i < n; i++) {
                View iv = views.get(i);
                if (iv == null || !iv.isAttachedToWindow() || isViewInExcludedWindow(iv)) continue;
                SessionState state = getSession(iv);
                if (state == null || state.hiding) continue;
                state.structureDirty = true;
                if (!state.inApply) {
                    applyIfReady(iv, state);
                }
            }
        } catch (Throwable ignored) { }
    }

    private static void styleAccessPointsPanel(View panelView, boolean force) {
        if (panelView == null || !panelView.isAttachedToWindow()) return;
        if (XiaomiHyperMaterial.isBottomBarSubtree(panelView) || isViewInExcludedWindow(panelView)) return;
        PanelHookState hook = getOrCreatePanelHook(panelView);
        if (hook.inStyle) return;
        hook.inStyle = true;
        try {
            Context context = panelView.getContext();
            if (!GlassVisualConfig.isUserUnlocked(context)) return;
            GlassVisualConfig cfg = GlassVisualConfig.current(context);

            if (!cfg.liquidKeys) {
                restorePanelPills(panelView, hook);
            }
            if (!cfg.glassEnabled) {
                restorePanelSurfaces(hook);
            }
            if (!cfg.writingToolsGradient) {
                restorePanelIcons(hook);
            }
            if (!cfg.liquidKeys && !cfg.glassEnabled && !cfg.writingToolsGradient) {
                hook.appliedVersion = -1;
                return;
            }

            boolean dark = cfg.isDarkMode(panelView);
            int w = panelView.getWidth();
            int h = panelView.getHeight();
            int childSig = computeTreeFingerprint(panelView, 0);
            if (!force
                    && hook.appliedVersion == cfg.version
                    && hook.appliedDark == dark
                    && hook.appliedW == w
                    && hook.appliedH == h
                    && hook.appliedChildSig == childSig) {
                return;
            }

            GlassPalette palette = GlassPalette.resolve(context, dark, cfg);
            float density = context.getResources().getDisplayMetrics().density;
            float lineAlpha = cfg.keyContour ? palette.keyContourLineAlpha * 0.95f : 0f;
            float glowAlpha = cfg.keyContour ? palette.keyInnerGlowAlpha * 0.90f : 0f;

            // Only clear opaque panel wrappers when backdrop glass is active (saving originals for restore).
            if (cfg.glassEnabled) {
                makePanelSurfaceTransparent(panelView, hook);
                if (panelView.getParent() instanceof View parentView
                        && !XiaomiHyperMaterial.isBottomBarSubtree(parentView)
                        && !(parentView.getTag() instanceof String s && s.contains(".keyboard-base-area"))) {
                    makePanelSurfaceTransparent(parentView, hook);
                }
            }

            if (panelView instanceof ViewGroup vg) {
                stylePanelTreeRecursive(vg, panelView, hook, palette, cfg, density, lineAlpha, glowAlpha);
            }
            hook.appliedVersion = cfg.version;
            hook.appliedDark = dark;
            hook.appliedW = w;
            hook.appliedH = h;
            hook.appliedChildSig = childSig;
        } catch (Throwable ignored) {
        } finally {
            hook.inStyle = false;
        }
    }

    private static void makePanelSurfaceTransparent(View v, PanelHookState hook) {
        if (v == null || XiaomiHyperMaterial.isBottomBarSubtree(v)) return;
        Drawable bg = v.getBackground();
        if (bg != null && !(bg instanceof ColorDrawable cd && cd.getColor() == Color.TRANSPARENT)) {
            if (!hook.origSurfaceBgs.containsKey(v)) {
                hook.origSurfaceBgs.put(v, bg);
            }
            v.setBackgroundColor(Color.TRANSPARENT);
        }
        ColorStateList tint = v.getBackgroundTintList();
        if (tint != null) {
            if (!hook.origSurfaceBgTints.containsKey(v)) {
                hook.origSurfaceBgTints.put(v, tint);
            }
            v.setBackgroundTintList(null);
        }
    }

    private static void stylePanelTreeRecursive(
            ViewGroup group,
            View panelRoot,
            PanelHookState hook,
            GlassPalette palette,
            GlassVisualConfig cfg,
            float density,
            float lineAlpha,
            float glowAlpha) {
        for (int i = 0, c = group.getChildCount(); i < c; i++) {
            View child = group.getChildAt(i);
            if (child.getVisibility() != View.VISIBLE) continue;
            if (XiaomiHyperMaterial.isBottomBarSubtree(child)) continue;
            String cls = child.getClass().getName();
            if (cls.endsWith(".SoftKeyView") || cls.endsWith(".AccessPointsBarItemSoftKeyView")) {
                if (cfg.liquidKeys && child.getWidth() > 0 && child.getHeight() > 0) {
                    clearPanelPillChildrenBg(child, hook);
                    ColorStateList pillTint = child.getBackgroundTintList();
                    if (pillTint != null) {
                        if (!hook.origPillBgTints.containsKey(child)) {
                            hook.origPillBgTints.put(child, pillTint);
                        }
                        child.setBackgroundTintList(null);
                    }
                    Drawable cur = child.getBackground();
                    GlassKeyDrawable glass;
                    if (cur instanceof GlassKeyDrawable existing && existing.getRole() == GlassKeyDrawable.ROLE_CHIP) {
                        glass = existing;
                    } else {
                        Drawable orig = cur instanceof GlassKeyDrawable existing ? existing.getOriginal() : cur;
                        Rect inset = new Rect();
                        int pad = Math.round(3f * density);
                        inset.set(pad, pad, pad, pad);
                        Rect origPad = new Rect();
                        boolean hasPad = orig != null && orig.getPadding(origPad);
                        glass = new GlassKeyDrawable(
                                orig, GlassKeyDrawable.ROLE_CHIP, density, inset, origPad, hasPad);
                        child.setBackground(glass);
                        GlassMotionRuntime.registerKeyDrawableOwner(glass, child);
                    }
                    glass.updateStyle(
                            palette.chipFill,
                            palette.modifierActivatedFill,
                            999f,
                            lineAlpha,
                            glowAlpha,
                            palette.dark,
                            palette.keyShadowColor,
                            false,
                            palette.configVersion);
                }
                stylePanelIcons(child, panelRoot, hook, palette, cfg, density);
                continue;
            }
            if (cfg.glassEnabled) {
                Drawable bg = child.getBackground();
                if (bg != null && !(bg instanceof ColorDrawable cd && cd.getColor() == Color.TRANSPARENT)) {
                    if (!hook.origSurfaceBgs.containsKey(child)) {
                        hook.origSurfaceBgs.put(child, bg);
                    }
                    child.setBackgroundColor(Color.TRANSPARENT);
                }
                if (child instanceof ViewGroup && child.getBackgroundTintList() != null) {
                    if (!hook.origSurfaceBgTints.containsKey(child)) {
                        hook.origSurfaceBgTints.put(child, child.getBackgroundTintList());
                    }
                    child.setBackgroundTintList(null);
                }
            }
            if (child instanceof ViewGroup sub) {
                stylePanelTreeRecursive(sub, panelRoot, hook, palette, cfg, density, lineAlpha, glowAlpha);
            }
        }
    }

    private static void restoreAccessPointsPanel(View panelView, PanelHookState hook) {
        restorePanelPills(panelView, hook);
        restorePanelSurfaces(hook);
        restorePanelIcons(hook);
        if (hook != null) {
            hook.appliedVersion = -1;
        }
    }

    private static void restorePanelSurfaces(PanelHookState hook) {
        if (hook == null) return;
        for (Map.Entry<View, Drawable> e : hook.origSurfaceBgs.entrySet()) {
            try {
                View v = e.getKey();
                if (v != null) v.setBackground(e.getValue());
            } catch (Throwable ignored) { }
        }
        hook.origSurfaceBgs.clear();
        for (Map.Entry<View, ColorStateList> e : hook.origSurfaceBgTints.entrySet()) {
            try {
                View v = e.getKey();
                if (v != null) v.setBackgroundTintList(e.getValue());
            } catch (Throwable ignored) { }
        }
        hook.origSurfaceBgTints.clear();
    }

    private static void restorePanelPills(View panelView, PanelHookState hook) {
        unwrapPanelGlassRecursive(panelView);
        if (hook == null) return;
        for (Map.Entry<View, Drawable> e : hook.origPillChildBgs.entrySet()) {
            try {
                View v = e.getKey();
                if (v != null) v.setBackground(e.getValue());
            } catch (Throwable ignored) { }
        }
        hook.origPillChildBgs.clear();
        for (Map.Entry<View, Drawable> e : hook.origPillChildFgs.entrySet()) {
            try {
                View v = e.getKey();
                if (v != null) v.setForeground(e.getValue());
            } catch (Throwable ignored) { }
        }
        hook.origPillChildFgs.clear();
        for (Map.Entry<View, ColorStateList> e : hook.origPillBgTints.entrySet()) {
            try {
                View v = e.getKey();
                if (v != null) v.setBackgroundTintList(e.getValue());
            } catch (Throwable ignored) { }
        }
        hook.origPillBgTints.clear();
    }

    private static void restorePanelIcons(PanelHookState hook) {
        if (hook == null) return;
        for (Map.Entry<ImageView, Drawable> e : hook.origIcons.entrySet()) {
            try {
                ImageView iv = e.getKey();
                if (iv != null && GlassVectorIcons.isCustomIcon(iv.getDrawable())) {
                    iv.setImageDrawable(e.getValue());
                }
            } catch (Throwable ignored) { }
        }
        hook.origIcons.clear();
        for (Map.Entry<ImageView, ColorStateList> e : hook.origIconTints.entrySet()) {
            try {
                ImageView iv = e.getKey();
                if (iv != null && !GlassVectorIcons.isCustomIcon(iv.getDrawable())) {
                    iv.clearColorFilter();
                    iv.setImageTintList(e.getValue());
                }
            } catch (Throwable ignored) { }
        }
        hook.origIconTints.clear();
    }

    private static void unwrapPanelGlassRecursive(View view) {
        if (view == null || XiaomiHyperMaterial.isBottomBarSubtree(view)) return;
        Drawable bg = view.getBackground();
        if (bg instanceof GlassKeyDrawable glass) {
            view.setBackground(glass.getOriginal());
        }
        if (view instanceof ViewGroup vg) {
            for (int i = 0, c = vg.getChildCount(); i < c; i++) {
                unwrapPanelGlassRecursive(vg.getChildAt(i));
            }
        }
    }

    private static void clearPanelPillChildrenBg(View root, PanelHookState hook) {
        if (!(root instanceof ViewGroup vg)) return;
        for (int i = 0, c = vg.getChildCount(); i < c; i++) {
            View ch = vg.getChildAt(i);
            Drawable chBg = ch.getBackground();
            if (chBg != null && !(chBg instanceof ColorDrawable cd && cd.getColor() == Color.TRANSPARENT)) {
                if (!hook.origPillChildBgs.containsKey(ch)) {
                    hook.origPillChildBgs.put(ch, chBg);
                }
                ch.setBackgroundColor(Color.TRANSPARENT);
            }
            Drawable chFg = ch.getForeground();
            if (chFg != null) {
                if (!hook.origPillChildFgs.containsKey(ch)) {
                    hook.origPillChildFgs.put(ch, chFg);
                }
                ch.setForeground(null);
            }
            if (ch instanceof ViewGroup sub) {
                clearPanelPillChildrenBg(sub, hook);
            }
        }
    }

    private static void stylePanelIcons(
            View view,
            View panelRoot,
            PanelHookState hook,
            GlassPalette palette,
            GlassVisualConfig cfg,
            float density) {
        if (view instanceof ImageView img) {
            if (!cfg.writingToolsGradient) return;
            int iconType = GlassVectorIcons.resolveIconType(
                    img, panelRoot, getCurrentEditorInfo(), false, true);
            if (iconType == GlassVectorIcons.ICON_WRITING_TOOLS_GRADIENT) {
                Drawable cur = img.getDrawable();
                if (GlassVectorIcons.isCustomIcon(cur)
                        && GlassVectorIcons.getIconType(cur) == GlassVectorIcons.ICON_WRITING_TOOLS_GRADIENT) {
                    GlassVectorIcons.setIconColor(cur, palette.iconTint);
                    return;
                }
                if (!GlassVectorIcons.isCustomIcon(cur)) {
                    hook.origIcons.put(img, cur);
                }
                if (!hook.origIconTints.containsKey(img)) {
                    hook.origIconTints.put(img, img.getImageTintList());
                }
                img.clearColorFilter();
                img.setImageTintList(null);
                img.setImageDrawable(GlassVectorIcons.create(
                        GlassVectorIcons.ICON_WRITING_TOOLS_GRADIENT, palette.iconTint, density));
            }
        } else if (view instanceof ViewGroup vg) {
            for (int i = 0, c = vg.getChildCount(); i < c; i++) {
                stylePanelIcons(vg.getChildAt(i), panelRoot, hook, palette, cfg, density);
            }
        }
    }

    // ---- Core Session Lifecycle & Zero-Alloc PreDraw Fast Path ----

    private static SessionState getSession(View inputView) {
        if (inputView == null) return null;
        synchronized (SESSIONS) {
            return SESSIONS.get(inputView);
        }
    }

    private static SessionState getOrCreateSession(View inputView) {
        synchronized (SESSIONS) {
            SessionState state = SESSIONS.get(inputView);
            if (state == null) {
                state = new SessionState(inputView);
                SESSIONS.put(inputView, state);
            }
            return state;
        }
    }

    private static List<View> snapshotSessionViews() {
        synchronized (SESSIONS) {
            if (SESSIONS.isEmpty()) return Collections.emptyList();
            return new ArrayList<>(SESSIONS.keySet());
        }
    }

    private static void installObservers(View inputView, SessionState state) {
        try {
            ViewTreeObserver vto = inputView.getViewTreeObserver();
            if (vto != null && vto.isAlive()) {
                ViewTreeObserver curVto = state.vtoRef != null ? state.vtoRef.get() : null;
                if (curVto != vto || state.preDrawListener == null) {
                    detachPreDraw(state);
                    WeakReference<View> inputRef = new WeakReference<>(inputView);
                    WeakReference<SessionState> stateRef = new WeakReference<>(state);
                    ViewTreeObserver.OnPreDrawListener preDraw = () -> {
                        try {
                            View iv = inputRef.get();
                            SessionState st = stateRef.get();
                            if (iv != null && st != null && !st.hiding) {
                                applyIfReady(iv, st);
                            }
                        } catch (Throwable ignored) { }
                        return true;
                    };
                    ViewTreeObserver.OnGlobalLayoutListener globalLayout = () -> {
                        SessionState st = stateRef.get();
                        if (st != null) st.layoutCheckNeeded = true;
                    };
                    vto.addOnPreDrawListener(preDraw);
                    vto.addOnGlobalLayoutListener(globalLayout);
                    state.vtoRef = new WeakReference<>(vto);
                    state.preDrawListener = preDraw;
                    state.globalLayoutListener = globalLayout;
                }
            }
        } catch (Throwable ignored) { }

        if (state.layoutListener == null) {
            try {
                WeakReference<SessionState> stateRef = new WeakReference<>(state);
                View.OnLayoutChangeListener layout = (v, l, t, r, b, ol, ot, or, ob) -> {
                    SessionState st = stateRef.get();
                    if (st != null && ((r - l) != (or - ol) || (b - t) != (ob - ot) || l != ol || t != ot)) {
                        st.structureDirty = true;
                    }
                };
                inputView.addOnLayoutChangeListener(layout);
                state.layoutListener = layout;
            } catch (Throwable ignored) { }
        }
    }

    private static void applyIfReady(View inputView, SessionState state) {
        if (inputView == null || !inputView.isAttachedToWindow() || state.inApply) return;
        state.inApply = true;
        try {
            applyIfReadyInternal(inputView, state);
        } finally {
            state.inApply = false;
        }
    }

    private static void applyIfReadyInternal(View inputView, SessionState state) {
        if (isViewInExcludedWindow(inputView)) {
            if (state.wasApplied) {
                restoreAllVisuals(state);
                state.wasApplied = false;
            }
            return;
        }
        Context context = inputView.getContext();
        if (!GlassVisualConfig.isUserUnlocked(context)) return;

        GlassVisualConfig cfg = GlassVisualConfig.current(context);
        if (!cfg.isAnyVisualFeatureActive()) {
            if (state.wasApplied) {
                restoreAllVisuals(state);
                state.wasApplied = false;
            }
            return;
        }

        View cachedRoot = state.keyboardRoot != null ? state.keyboardRoot.get() : null;
        refreshCoveredHeaderBases(state);
        if (cfg.liquidKeys) {
            refreshHeaderSlots(state);
            centerHeaderStrip(cachedRoot, state);
        }

        // Ultra-fast steady-state check BEFORE resolving palette/Monet/Lab (0 allocations, 0 locks at 120Hz).
        boolean hyperDeferredChanged = cfg.glassEnabled
                && !state.appliedHyperActive
                && state.panelContourOverlay != null
                && cachedRoot != null
                && !DOCKED_ROOT_TAG.equals(cachedRoot.getTag())
                && XiaomiHyperMaterial.isActive(cachedRoot);
        boolean structureChanged = false;
        if (!state.structureDirty
                && !state.prefsDirty
                && !hyperDeferredChanged
                && cachedRoot != null
                && cachedRoot.isAttachedToWindow()
                && cachedRoot.isShown()
                && state.appliedConfigVersion == cfg.version
                && state.appliedRootW == cachedRoot.getWidth()
                && state.appliedRootH == cachedRoot.getHeight()
                && state.appliedDark == cfg.isDarkModeFast(cachedRoot, state.appliedHyperActive)
                && !isIconOrCaseCanaryStale(state, cfg)) {
            if (!state.layoutCheckNeeded) {
                return;
            }
            int fp = computeTreeFingerprint(cachedRoot, 0);
            state.layoutCheckNeeded = false;
            boolean overlayPanelChanged = false;
            if (cfg.vectorIcons && inputView != cachedRoot) {
                View overlayPanel = findVisibleAccessPointsPanelInScope(inputView, cachedRoot, 0);
                boolean overlayOpen = overlayPanel != null;
                if (overlayOpen) {
                    state.discoveredAccessPointsPanel = new WeakReference<>(overlayPanel);
                }
                if (isAccessPointsMenuOpenFast(state) != state.appliedAccessPointsMenuOpen) {
                    overlayPanelChanged = true;
                }
            }
            if (fp == state.appliedTreeFingerprint && !overlayPanelChanged
                    && !(XiaomiHyperMaterial.isMinimizedBar(cachedRoot)
                            && isDockedKeyboardVisible(inputView))) {
                return;
            }
            structureChanged = true;
        }

        View root = findKeyboardRoot(inputView);
        if (root == null || root.getWidth() <= 0 || root.getHeight() <= 0) {
            return;
        }
        boolean dark = cfg.isDarkMode(root);
        boolean hyperActive = cfg.glassEnabled && XiaomiHyperMaterial.isActive(root);
        GlassPalette palette = GlassPalette.resolve(context, dark, cfg);
        float density = context.getResources().getDisplayMetrics().density;

        if (state.appliedDark != palette.dark
                || (state.appliedConfigVersion != -1 && state.appliedConfigVersion != cfg.version)) {
            GlassContourShader.clearCache();
        }

        // 1. Update curved top panel contour overlay matched to XiaomiHyperMaterial corner radius.
        updatePanelContourOverlay(inputView, root, cfg, palette, density, hyperActive, state);

        // 2. Discover & style inner keycaps, toolbar pills, Enter, sub-panels, icons, and labels.
        boolean canaryStale = isIconOrCaseCanaryStale(state, cfg);
        // Gboard can bring new key views in the same frame as a color mode or size change. The quick
        // check above is skipped then, so the tree has to be compared here as well.
        if (state.structureDirty || structureChanged || canaryStale || cachedRoot != root
                || computeTreeFingerprint(root, 0) != state.appliedTreeFingerprint) {
            discoverTargets(inputView, root, state);
            state.structureDirty = false;
        }
        applyTargets(root, state, cfg, palette, density);

        state.keyboardRoot = new WeakReference<>(root);
        state.prefsDirty = false;
        state.layoutCheckNeeded = false;
        state.appliedTreeFingerprint = computeTreeFingerprint(root, 0);
        state.appliedHyperActive = hyperActive;
        state.appliedConfigVersion = cfg.version;
        state.appliedDark = palette.dark;
        state.appliedRootW = root.getWidth();
        state.appliedRootH = root.getHeight();
        state.wasApplied = true;
    }

    /**
     * Zero-allocation structural hash of visible containers up to depth 5 (depth 9 inside header/bar).
     * Suggestion chips such as Undo and Redo lie deeper and replace each other without any other
     * change, so the branch that holds them is followed further down.
     */
    private static int computeTreeFingerprint(View view, int depth) {
        return computeTreeFingerprint(view, depth, false, 5);
    }

    private static int computeTreeFingerprint(View view, int depth, boolean inHeader, int maxDepth) {
        if (view == null || view.getVisibility() != View.VISIBLE) return 0;
        boolean headerBranch = inHeader
                || isHeaderArea(view)
                || isAccessPointsBarView(view)
                || GlassAddons.isForeignBar(view);
        int h = System.identityHashCode(view);
        if (headerBranch) {
            h = 31 * h + (view.getWidth() > 0 && view.getHeight() > 0 ? 1 : 0);
        }
        if (view instanceof ViewGroup vg) {
            int count = vg.getChildCount();
            h = 31 * h + count;
            if (headerBranch) {
                maxDepth = Math.max(maxDepth, isSuggestionChipHolder(vg) ? depth + 6 : 9);
            }
            if (depth < maxDepth) {
                int visCount = 0;
                for (int i = 0; i < count; i++) {
                    View ch = vg.getChildAt(i);
                    if (ch.getVisibility() == View.VISIBLE) {
                        visCount++;
                        if (ch instanceof ViewGroup) {
                            h = 31 * h + computeTreeFingerprint(ch, depth + 1, headerBranch, maxDepth);
                        } else {
                            h = 31 * h + System.identityHashCode(ch);
                            if (headerBranch) {
                                h = 31 * h + (ch.getWidth() > 0 && ch.getHeight() > 0 ? 1 : 0);
                            }
                        }
                    } else if (headerBranch && isHeaderAddonButton(ch)) {
                        h = 31 * h + System.identityHashCode(ch);
                        h = 31 * h + (ch.getWidth() > 0 && ch.getHeight() > 0 ? 1 : 0);
                    }
                }
                h = 31 * h + visCount;
            }
        }
        return h;
    }

    static boolean isSuggestionChipHolder(View view) {
        return view.getClass().getName().endsWith(".ProactiveSuggestionsHolderView");
    }

    private static boolean isIconOrCaseCanaryStale(SessionState state, GlassVisualConfig cfg) {
        if (cfg.liquidKeys) {
            View kb = state.keyBgCanary != null ? state.keyBgCanary.get() : null;
            if (kb != null && kb.isAttachedToWindow() && kb.getVisibility() == View.VISIBLE
                    && !(kb.getBackground() instanceof GlassKeyDrawable)) {
                return true;
            }
            View ap = state.accessPointPillCanary != null ? state.accessPointPillCanary.get() : null;
            if (ap != null && ap.isAttachedToWindow() && ap.getVisibility() == View.VISIBLE
                    && !(ap.getBackground() instanceof GlassKeyDrawable)) {
                return true;
            }
            ViewGroup bar = state.accessPointsBar != null ? state.accessPointsBar.get() : null;
            if (bar != null && bar.isAttachedToWindow() && bar.isShown()
                    && hasUnstyledVisibleAccessPointItem(bar, 0)) {
                return true;
            }
            for (int i = 0, n = state.waitingButtons.size(); i < n; i++) {
                View waiting = state.waitingButtons.get(i).get();
                if (waiting != null && waiting.isAttachedToWindow() && waiting.isShown()
                        && GlassAddons.hasGraphic(waiting)) {
                    return true;
                }
            }
            for (int i = 0, n = state.foreignBarStyledViews.size(); i < n; i++) {
                View styled = state.foreignBarStyledViews.get(i).get();
                if (styled != null && styled.isAttachedToWindow() && styled.isShown()
                        && !(styled.getBackground() instanceof GlassKeyDrawable)) {
                    return true;
                }
            }
        }
        if (cfg.writingToolsGradient) {
            ImageView wtCanary = state.writingToolsIconCanary != null
                    ? state.writingToolsIconCanary.get() : null;
            if (wtCanary != null && wtCanary.isAttachedToWindow() && wtCanary.isShown()
                    && !GlassVectorIcons.isCustomIcon(wtCanary.getDrawable())) {
                return true;
            }
        }
        if (!cfg.vectorIcons) return false;
        if (isAccessPointsMenuOpenFast(state) != state.appliedAccessPointsMenuOpen) {
            return true;
        }
        ImageView micCanary = state.micIconCanary != null ? state.micIconCanary.get() : null;
        if (micCanary != null && micCanary.isAttachedToWindow()
                && !GlassVectorIcons.isCustomIcon(micCanary.getDrawable())) {
            return true;
        }
        if (state.entryIconCanary != null) {
            ImageView entryCanary = state.entryIconCanary.get();
            if (entryCanary == null || !entryCanary.isAttachedToWindow() || !entryCanary.isShown()
                    || !GlassVectorIcons.isCustomIcon(entryCanary.getDrawable())) {
                return true;
            }
        }
        for (int i = 0; i < state.stockHeaderIconCount; i++) {
            ImageView watched = state.stockHeaderIconRefs[i] != null
                    ? state.stockHeaderIconRefs[i].get() : null;
            if (watched == null || !watched.isAttachedToWindow() || !watched.isShown()) {
                return true;
            }
            Drawable cur = watched.getDrawable();
            Drawable saved = state.stockHeaderIconDrawables[i] != null
                    ? state.stockHeaderIconDrawables[i].get() : null;
            if (cur != saved || System.identityHashCode(cur) != state.stockHeaderIconDrawableIds[i]) {
                return true;
            }
        }
        ImageView shiftCanary = state.shiftIconCanary != null ? state.shiftIconCanary.get() : null;
        if (shiftCanary != null && shiftCanary.isAttachedToWindow()
                && !GlassVectorIcons.isCustomIcon(shiftCanary.getDrawable())) {
            return true;
        }
        ImageView actionCanary = state.actionIconCanary != null ? state.actionIconCanary.get() : null;
        if (actionCanary != null && actionCanary.isAttachedToWindow()
                && !GlassVectorIcons.isCustomIcon(actionCanary.getDrawable())) {
            return true;
        }
        TextView caseCanary = state.letterCaseCanary != null ? state.letterCaseCanary.get() : null;
        if (caseCanary != null && caseCanary.isAttachedToWindow()) {
            if (isTextViewUppercase(caseCanary) != state.appliedLettersUppercase) {
                return true;
            }
        }
        return false;
    }

    // ---- Top Panel Luminous Contour Overlay (Corner-Matched to XiaomiHyperMaterial) ----

    private static void updatePanelContourOverlay(
            View inputView,
            View root,
            GlassVisualConfig cfg,
            GlassPalette palette,
            float density,
            boolean hyperActive,
            SessionState state) {
        if (XiaomiHyperMaterial.isMinimizedBar(root)) {
            clearPanelContourOverlay(state);
            return;
        }
        int width = root.getWidth();
        int height = root.getHeight();
        boolean isDocked = DOCKED_ROOT_TAG.equals(root.getTag());
        boolean showTopContour = cfg.liquidKeys && cfg.keyContour
                && (isDocked || !hyperActive)
                && (palette.panelContourLineAlpha > 0.005f || palette.panelInnerGlowAlpha > 0.005f);
        if (!showTopContour || width <= 4 || height <= 4) {
            clearPanelContourOverlay(state);
            return;
        }

        // Match XiaomiHyperMaterial's exact active corner radius (22dp or slim strip cap).
        // XiaomiHyperMaterial suppresses its own flat 1dp top rim while this contour is active,
        // guaranteeing a single razor-sharp top arc with zero double-rim overlap.
        float topRadiusPx = XiaomiHyperMaterial.getActiveCornerRadiusPx(root);
        if (topRadiusPx <= 0.5f) {
            Window win = resolveWindow(inputView);
            topRadiusPx = XiaomiHyperMaterial.getActiveCornerRadiusPx(win);
        }
        if (topRadiusPx <= 0.5f) {
            topRadiusPx = Math.min(XiaomiHyperMaterial.TOP_CORNER_DP * density, height * 0.35f);
        }

        float lineAlpha = palette.panelContourLineAlpha;
        float innerGlowAlpha = palette.panelInnerGlowAlpha;

        View prevHost = state.contourHost != null ? state.contourHost.get() : null;
        if (prevHost != root || state.panelContourOverlay == null) {
            clearPanelContourOverlay(state);
            GlassPanelContourDrawable overlay = new GlassPanelContourDrawable(density);
            state.contourBounds.set(0, 0, width, height);
            overlay.setBounds(state.contourBounds);
            root.getOverlay().add(overlay);
            state.contourHost = new WeakReference<>(root);
            state.panelContourOverlay = overlay;
        } else if (state.contourBounds.width() != width || state.contourBounds.height() != height) {
            state.contourBounds.set(0, 0, width, height);
            state.panelContourOverlay.setBounds(state.contourBounds);
        }
        state.panelContourOverlay.updateStyle(
                topRadiusPx, lineAlpha, innerGlowAlpha, palette.dark, true);
    }

    private static void clearPanelContourOverlay(SessionState state) {
        View host = state.contourHost != null ? state.contourHost.get() : null;
        if (host != null && state.panelContourOverlay != null) {
            try {
                host.getOverlay().remove(state.panelContourOverlay);
            } catch (Throwable ignored) { }
        }
        state.contourHost = null;
        state.panelContourOverlay = null;
        state.contourBounds.setEmpty();
    }

    // ---- Target Discovery (Strictly Skipping XiaomiHyperMaterial Bottom Bar Subtree) ----

    private static void discoverTargets(View inputView, View root, SessionState state) {
        state.targets.clear();
        state.wrapperClearTargets.clear();
        state.headerSlots.clear();
        state.headerHosts.clear();
        state.waitingButtons.clear();
        state.foreignBars.clear();
        state.accessPointsBar = null;
        state.mainHeaderArea = null;
        state.discoveredAccessPointsPanel = null;
        collectTargets(root, root, false, false, false, state);
        if (inputView != null && inputView != root) {
            collectOverlayPanels(inputView, root, state);
        }
        try {
            GlassAddons.TargetSink sink = (v, tag, kind) ->
                    state.targets.add(new TaggedTarget(v, tag, kind));
            for (int i = 0, n = state.headerHosts.size(); i < n; i++) {
                View host = state.headerHosts.get(i).get();
                if (host != null && host.isAttachedToWindow()) {
                    GlassAddons.collectUnknownHeaderButtons(
                            host, KIND_CIRCLE_PILL, sink, state.waitingButtons);
                }
            }
        } catch (Throwable ignored) { }
    }

    private static void collectOverlayPanels(View view, View skipSubtree, SessionState state) {
        if (view == null || view == skipSubtree || view.getVisibility() != View.VISIBLE) return;
        if (XiaomiHyperMaterial.isBottomBarSubtree(view)) return;

        Object rawTag = view.getTag();
        if (rawTag instanceof String tag) {
            if (hasToken(tag, ".side-frame-button")) {
                state.targets.add(new TaggedTarget(view, tag, KIND_CIRCLE_PILL));
                return;
            }
            if (isExtraPanelSurfaceTag(tag)) {
                state.targets.add(new TaggedTarget(view, tag, KIND_EXTRA_PANEL_SURFACE));
            } else if (isSuggestionOrPanelChipTag(tag)) {
                if (view.getBackground() != null || !(view instanceof ViewGroup)) {
                    state.targets.add(new TaggedTarget(view, tag, KIND_CHIP));
                    return;
                }
            }
        }
        if (isAccessPointsPanelView(view, false)) {
            if (isPanelViewCurrentlyShown(view)) {
                state.discoveredAccessPointsPanel = new WeakReference<>(view);
            }
            if (isPanelManagedByHook(view)) {
                return;
            }
            state.targets.add(new TaggedTarget(view, ".access-points-panel", KIND_EXTRA_PANEL_SURFACE));
            if (view instanceof ViewGroup panelVg) {
                collectAccessPointsPanelTargets(panelVg, state);
            }
            return;
        }
        if (view instanceof ViewGroup vg) {
            for (int i = 0, c = vg.getChildCount(); i < c; i++) {
                collectOverlayPanels(vg.getChildAt(i), skipSubtree, state);
            }
        }
    }

    private static void collectTargets(
            View view,
            View keyboardRoot,
            boolean inHeaderArea,
            boolean inAccessPointsBar,
            boolean inCandidatesArea,
            SessionState state) {
        if (view == null) return;
        // Add-on header buttons are added INVISIBLE and only show themselves in their own pre-draw
        // pass, after ours, so they have to be picked up before the visibility check.
        if (inHeaderArea && isHeaderAddonButton(view)) {
            state.targets.add(new TaggedTarget(view, HEADER_ADDON_TAG, KIND_CIRCLE_PILL));
            return;
        }
        if (view.getVisibility() != View.VISIBLE) return;
        if (XiaomiHyperMaterial.isBottomBarSubtree(view)) return;
        if (GlassAddons.isForeignBar(view)) {
            try {
                GlassAddons.collectForeignBar(view, view, 0,
                        KIND_CHIP, KIND_CIRCLE_PILL, KIND_EXTRA_PANEL_SURFACE,
                        (v, tag, kind) -> state.targets.add(new TaggedTarget(v, tag, kind)));
                state.foreignBars.add(new WeakReference<>(view));
            } catch (Throwable ignored) { }
            return;
        }
        if (inHeaderArea && isHeaderSlot(view)) {
            state.headerSlots.add(new WeakReference<>(view));
        }

        String clsName = view.getClass().getName();
        boolean isBar = view instanceof ViewGroup && clsName.endsWith(".AccessPointsBar");
        if (isBar) {
            state.accessPointsBar = new WeakReference<>((ViewGroup) view);
        }
        if (isAccessPointsPanelView(view, inHeaderArea)) {
            if (isPanelViewCurrentlyShown(view)) {
                state.discoveredAccessPointsPanel = new WeakReference<>(view);
            }
            if (isPanelManagedByHook(view)) {
                return;
            }
            state.targets.add(new TaggedTarget(view, ".access-points-panel", KIND_EXTRA_PANEL_SURFACE));
            if (view instanceof ViewGroup panelVg) {
                collectAccessPointsPanelTargets(panelVg, state);
            }
            return;
        }

        Object rawTag = view.getTag();
        String strTag = rawTag instanceof String s ? s : null;
        if (GlassAddons.isHeaderHost(view)) {
            state.headerHosts.add(new WeakReference<>(view));
        }
        boolean nextInHeader = inHeaderArea || isHeaderArea(view);
        boolean nextInBar = inAccessPointsBar || isBar;
        boolean nextInCandidates = inCandidatesArea
                || (strTag != null && (strTag.startsWith(".candidates-area")
                        || hasToken(strTag, ".for-candidate-key")));

        int startIndex = state.targets.size();
        if (view instanceof ViewGroup group) {
            for (int i = 0, count = group.getChildCount(); i < count; i++) {
                collectTargets(group.getChildAt(i), keyboardRoot,
                        nextInHeader, nextInBar, nextInCandidates, state);
            }
        }

        // Direct fallback for AccessPointsBar items (both portrait light and landscape 8-icon bars)
        // in case an item's child icon lacks a recognized string tag or uses plain SoftKeyView.
        if ((clsName.endsWith(".AccessPointsBarItemSoftKeyView")
                || (inAccessPointsBar && !isBar && isSoftKeyWrapper(view)))
                && !hasKeyDescendant(state.targets, startIndex)
                && GlassAddons.hasGraphic(view)) {
            state.targets.add(new TaggedTarget(view, ".access-point-bar-item", KIND_CIRCLE_PILL));
            return;
        }

        if (strTag != null) {
            String tag = strTag;
            if (tag.equals(".keyboard-header-area") && view.getHeight() > 0) {
                float d = view.getResources().getDisplayMetrics().density;
                if (view.getHeight() < Math.round(100f * d)) {
                    state.mainHeaderArea = new WeakReference<>(view);
                }
            }
            int kind = classifyTag(tag, view == keyboardRoot);
            if (kind == KIND_ACTION_KEY && view instanceof TextView) {
                kind = KIND_ACTION_FG;
            }
            if (inAccessPointsBar && (kind == KIND_ACTION_KEY || kind == KIND_ACTION_FG)) {
                kind = 0;
            }
            if (kind != 0) {
                if (kind == KIND_HIDE_DECOR || kind == KIND_SOFTEN_VOICE_RING
                        || kind == KIND_HEADER_AREA || kind == KIND_EXTRA_PANEL_SURFACE) {
                    state.targets.add(new TaggedTarget(view, tag, kind));
                    return;
                }
                boolean isKeyContainer = (kind & (KIND_LETTER_KEY | KIND_MODIFIER_KEY | KIND_SPACE_KEY
                        | KIND_ACTION_KEY | KIND_CIRCLE_PILL | KIND_CHIP
                        | KIND_SELECTABLE_CIRCLE | KIND_EXPRESSION_TAB)) != 0;
                if (isKeyContainer && hasKeyDescendant(state.targets, startIndex)) {
                    if (view.getBackground() != null) {
                        state.wrapperClearTargets.add(new WeakReference<>(view));
                    }
                    return;
                }
                if (kind == KIND_ACTION_KEY && view instanceof ImageView
                        && (view.getWidth() < 32 || view.getHeight() < 32)) {
                    return;
                }
                // Do not skip KIND_CIRCLE_PILL SoftKeyViews with null stock background: toolbar pills
                // (AccessPointsBar items and header extra buttons) often carry no native background.
                boolean isNonActionKey = (kind & (KIND_LETTER_KEY | KIND_MODIFIER_KEY | KIND_SPACE_KEY
                        | KIND_CHIP | KIND_SELECTABLE_CIRCLE | KIND_EXPRESSION_TAB)) != 0;
                if (isNonActionKey && isSoftKeyWrapper(view) && view.getBackground() == null) {
                    return;
                }
                state.targets.add(new TaggedTarget(view, tag, kind));
                return;
            }
        }

        // Narrow header-only fallback for Rambler voice dictation's standalone X (clear/close)
        // button next to the collapse chevrons (typically key_pos_header_start_extra_key or a
        // sibling icon-only SoftKeyView in .keyboard-header-area). Never matches text candidates,
        // suggestion chips, or unrelated views on the normal keyboard.
        if (inHeaderArea && !nextInBar && !nextInCandidates
                && !hasKeyDescendant(state.targets, startIndex)
                && isRamblerOrHeaderExtraIconButton(view, strTag, keyboardRoot)) {
            state.targets.add(new TaggedTarget(view, ".header-extra-icon-button", KIND_CIRCLE_PILL));
        }
    }

    private static void collectAccessPointsPanelTargets(ViewGroup group, SessionState state) {
        for (int i = 0, c = group.getChildCount(); i < c; i++) {
            View child = group.getChildAt(i);
            if (child.getVisibility() != View.VISIBLE) continue;
            if (XiaomiHyperMaterial.isBottomBarSubtree(child)) continue;
            String cls = child.getClass().getName();
            if (cls.endsWith(".SoftKeyView") || cls.endsWith(".AccessPointsBarItemSoftKeyView")) {
                if (child.getWidth() > 0 && child.getHeight() > 0) {
                    state.targets.add(new TaggedTarget(child, ".access-points-panel-pill", KIND_MENU_PILL));
                }
                continue;
            }
            if (child.getBackground() != null) {
                state.targets.add(new TaggedTarget(child, ".access-points-panel-bg", KIND_EXTRA_PANEL_SURFACE));
            }
            if (child instanceof ViewGroup sub) {
                collectAccessPointsPanelTargets(sub, state);
            }
        }
    }

    private static int classifyTag(String tag, boolean isRoot) {
        if (tag == null || tag.isEmpty()) return 0;
        if (hasToken(tag, ".for-candidate-key")) return 0;

        if (tag.contains(".divider.horizontal")
                || tag.equals(".background-icon.for-mic-protection")
                || tag.startsWith(".background-icon.for-mic-protection.")
                || tag.equals(".background.text-editing-separator")
                || tag.startsWith(".background.text-editing-separator.")) {
            return KIND_HIDE_DECOR;
        }

        if (tag.equals(".voice-active-mic-circle")
                || tag.startsWith(".voice-active-mic-circle.")
                || tag.contains(".for-voice-ring-animation")) {
            return KIND_SOFTEN_VOICE_RING;
        }

        if (hasToken(tag, ".for-action-key") || hasToken(tag, ".for-action-key-holder")) {
            if (!tag.contains(".background-icon")
                    && (hasToken(tag, ".icon") || hasToken(tag, ".label"))) {
                return KIND_ACTION_FG;
            }
            return KIND_ACTION_KEY;
        }

        if (!isRoot && isExtraPanelSurfaceTag(tag)) {
            return KIND_EXTRA_PANEL_SURFACE;
        }
        if (!isRoot && tag.contains(".keyboard-header-area")) {
            return KIND_HEADER_AREA;
        }

        if (tag.equals(".access-point-menu-icon")
                || tag.startsWith(".access-point-menu-icon.")
                || tag.equals(".access-point-entry-menu-icon")
                || tag.startsWith(".access-point-entry-menu-icon.")
                || tag.startsWith(".icon.access-point-confirm-customize-entry")
                || tag.equals(".access-point-bar-item-ripple-background")
                || tag.startsWith(".access-point-bar-item-ripple-background.")
                || tag.equals(".icon.for-access-point-icon")
                || tag.startsWith(".icon.for-access-point-icon.")
                || hasToken(tag, ".access-point-item-background")
                || tag.equals(".background-icon.for-mic")
                || tag.startsWith(".background-icon.for-mic.")
                || tag.equals(".background-icon.for-sticky-mic")
                || tag.startsWith(".background-icon.for-sticky-mic.")
                || tag.startsWith(".background-icon.header-icon-item-ripple")
                || tag.startsWith(".header-icon-item-ripple")
                || tag.equals(".background-icon.for-header-icon")
                || tag.startsWith(".background-icon.for-header-icon.")
                || ((tag.equals(".icon.for-header-icon") || tag.startsWith(".icon.for-header-icon."))
                        && !tag.contains(".for-voice-animation")
                        && !tag.contains(".for-voice-ring")
                        && !tag.contains(".for-mic-protection"))
                || tag.equals(".header-close-button")
                || tag.startsWith(".header-close-button.")
                || tag.equals(".voice-close-button")
                || tag.startsWith(".voice-close-button.")
                || tag.equals(".dictation-close-button")
                || tag.startsWith(".dictation-close-button.")
                || tag.equals(".nav_back_key")
                || tag.startsWith(".nav_back_key.")
                || tag.equals(".writing-tools-back-button")
                || tag.startsWith(".writing-tools-back-button.")
                || tag.equals(".expression-back-button")
                || tag.startsWith(".expression-back-button.")
                || tag.equals(".search-back-button")
                || tag.startsWith(".search-back-button.")
                || tag.equals(".emoji-back-button")
                || tag.startsWith(".emoji-back-button.")
                || tag.equals(".clipboard-back-button")
                || tag.startsWith(".clipboard-back-button.")
                || tag.equals(".expression-close-button")
                || tag.startsWith(".expression-close-button.")
                || tag.startsWith(".translate.swap")
                || tag.startsWith(".translate-swap")
                || tag.startsWith(".translate.close")
                || tag.startsWith(".translate-close")
                || hasToken(tag, ".side-frame-button")) {
            return KIND_CIRCLE_PILL;
        }

        if (tag.equals(".icon.for-category-key")
                || tag.startsWith(".icon.for-category-key.")
                || tag.equals(".expression-category-item-tablet")
                || tag.startsWith(".expression-category-item-tablet.")
                || tag.equals(".expression-category-item-cn")
                || tag.startsWith(".expression-category-item-cn.")) {
            return KIND_SELECTABLE_CIRCLE;
        }

        if (tag.equals(".scrollable-expression-tab")
                || tag.startsWith(".scrollable-expression-tab.")
                || tag.equals(".expression-navigation-del-button")
                || tag.startsWith(".expression-navigation-del-button.")) {
            return KIND_EXPRESSION_TAB;
        }

        if (tag.equals(".space_bar") || tag.startsWith(".space_bar.")
                || hasToken(tag, ".for-space-bar")) {
            return KIND_SPACE_KEY;
        }

        if (tag.startsWith(".keytop") && (hasToken(tag, ".dark")
                || hasToken(tag, ".for-modifier-key")
                || hasToken(tag, ".for-capslock-key")
                || hasToken(tag, ".for-capslock-key-holder"))) {
            return KIND_MODIFIER_KEY;
        }

        if (tag.equals(".keytop") || tag.startsWith(".keytop.")) {
            if (hasToken(tag, ".transparent") || hasToken(tag, ".for-action-key-holder")) {
                return 0;
            }
            return KIND_LETTER_KEY;
        }

        if (isSuggestionOrPanelChipTag(tag)) {
            return KIND_CHIP;
        }

        return 0;
    }

    private static boolean isExtraPanelSurfaceTag(String tag) {
        if (tag == null || tag.isEmpty()) return false;
        if (tag.contains(".keytop") || tag.contains(".icon") || tag.contains(".label")
                || tag.contains(".for-") || tag.contains("-button") || tag.contains("-btn")
                || tag.contains("-chip") || tag.contains("-pill") || tag.contains("-item")) {
            return false;
        }
        return tag.equals(".bg.expression-keyboard-background")
                || tag.contains(".expression-keyboard-background")
                || tag.contains(".expression-header")
                || tag.contains(".expression-category-bar")
                || tag.contains(".expression-sub-category-bar")
                || tag.contains(".expression-navigation-row")
                || tag.contains(".expression-bottom-bar")
                || tag.contains(".expression-footer")
                || tag.contains(".emoji-picker-background")
                || tag.contains(".gif-keyboard-background")
                || tag.contains(".sticker-keyboard-background")
                || tag.contains(".search-keyboard-background")
                || tag.contains(".keyboard-expression-background")
                || tag.contains(".keyboard-clipboard-background")
                || tag.contains(".clipboard-background")
                || tag.contains(".clipboard-header")
                || tag.contains(".clipboard-top-bar")
                || tag.contains(".clipboard-action-bar")
                || tag.contains(".clipboard-empty-view")
                || tag.contains(".translate-board")
                || tag.contains(".translate.board")
                || tag.contains(".translate-background")
                || tag.contains(".translate.background")
                || tag.contains(".translate-header")
                || tag.contains(".translate.header")
                || tag.contains(".translate-bar")
                || tag.contains(".translate.bar")
                || tag.contains(".voice-toolbar")
                || tag.contains(".voice-header")
                || tag.contains(".voice-bar")
                || tag.contains(".voice-input-bar")
                || tag.contains(".voice-background")
                || tag.contains(".dictation-bar")
                || tag.contains(".smart-dictation-bar")
                || tag.contains(".assistant-voice-bar")
                || tag.contains(".proactive-suggestions")
                || tag.contains(".proactive-suggestion-bar")
                || tag.contains(".suggestion-strip-background")
                || tag.contains(".candidates-header-background")
                || tag.contains(".inline-suggestion-strip")
                || tag.contains(".keyboard-textediting-background")
                || tag.contains(".text-editing-background")
                || tag.contains(".text-editing-body")
                || tag.contains(".text-editing-header")
                || tag.equals(".side-frame")
                || tag.startsWith(".side-frame.")
                || tag.contains(".keyboard-side-frame")
                || tag.contains(".one-handed-side-frame")
                || tag.contains(".one-handed-panel");
    }

    private static boolean isSuggestionOrPanelChipTag(String tag) {
        if (tag == null || tag.isEmpty()) return false;
        return hasToken(tag, ".bg-chip-item-suggestion")
                || hasToken(tag, ".bg-chip-item-suggestion-widget")
                || hasToken(tag, ".keyboard-clipboard-item")
                || hasToken(tag, ".clipboard-item-chip")
                || hasToken(tag, ".clipboard-chip")
                || hasToken(tag, ".clipboard-action-button")
                || hasToken(tag, ".clipboard-empty-button")
                || hasToken(tag, ".clipboard-add-item-button")
                || hasToken(tag, ".clipboard-edit-button")
                || tag.equals(".expression-search-box")
                || tag.startsWith(".expression-search-box.")
                || tag.equals(".expression-search-bar")
                || tag.startsWith(".expression-search-bar.")
                || tag.equals(".search-box")
                || tag.startsWith(".search-box.")
                || tag.equals(".emoji-search-box")
                || tag.startsWith(".emoji-search-box.")
                || tag.equals(".gif-search-box")
                || tag.startsWith(".gif-search-box.")
                || tag.equals(".sticker-search-box")
                || tag.startsWith(".sticker-search-box.")
                || tag.equals(".search-input-box")
                || tag.startsWith(".search-input-box.")
                || hasToken(tag, ".expression-pill")
                || hasToken(tag, ".expression-chip")
                || tag.startsWith(".translate.language.bg")
                || tag.startsWith(".translate.language.panel.bg")
                // The box itself; the text field on top of it (".translate-query") draws nothing.
                || tag.startsWith(".translate.query")
                || tag.startsWith(".translate.input")
                || tag.startsWith(".translate-input")
                || hasToken(tag, ".voice-chip")
                || hasToken(tag, ".voice-suggestion-chip")
                || hasToken(tag, ".dictation-chip")
                || hasToken(tag, ".proactive-suggestion-chip")
                || hasToken(tag, ".proactive-suggestion-pill")
                || hasToken(tag, ".bg-proactive-suggestion")
                || hasToken(tag, ".inline-suggestion-chip")
                || hasToken(tag, ".inline-suggestion-item")
                || hasToken(tag, ".autofill-chip")
                || hasToken(tag, ".suggestion-chip")
                || hasToken(tag, ".smart-reply-chip")
                || hasToken(tag, ".writing-tools-chip")
                || hasToken(tag, ".writing-tools-pill")
                || hasToken(tag, ".writing-tools-card")
                || tag.equals(".keyboard-textediting-btn-bg")
                || tag.startsWith(".keyboard-textediting-btn-bg.")
                || tag.equals(".keyboard-textediting-function-btn-bg")
                || tag.startsWith(".keyboard-textediting-function-btn-bg.")
                || tag.equals(".background.text-editing-selected-key")
                || tag.startsWith(".background.text-editing-selected-key.");
    }

    // ---- Applying Visual Styles Across All Targets ----

    private static void applyTargets(
            View root,
            SessionState state,
            GlassVisualConfig cfg,
            GlassPalette palette,
            float density) {
        Context context = root.getContext();
        boolean isLargeScreen = DeviceCapabilities.isLargeScreen(context);
        boolean isLandscape = false;
        try {
            isLandscape = context.getResources().getConfiguration().orientation
                    == Configuration.ORIENTATION_LANDSCAPE;
        } catch (Throwable ignored) { }

        float keyRadiusPx = (cfg.liquidKeys ? cfg.keyCornerDp : Prefs.DEFAULT_KEY_CORNER_DP) * density;
        boolean keyContour = cfg.keyContour;
        float keyLine = keyContour ? palette.keyContourLineAlpha : 0f;
        float keyGlow = keyContour ? palette.keyInnerGlowAlpha : 0f;
        float circleLine = keyContour ? palette.circleContourLineAlpha : 0f;
        float circleGlow = keyContour ? palette.circleInnerGlowAlpha : 0f;
        float actionLine = keyContour ? palette.actionContourLineAlpha : 0f;

        // Cleanly restore any feature the user just toggled OFF.
        if (!cfg.liquidKeys) {
            restoreKeyAndSurfaceVisuals(state);
        }
        if (!cfg.glassEnabled) {
            restoreExtraPanelSurfaces(state);
            restoreCoveredHeaderBases(state);
        }
        if (!cfg.vectorIcons && !cfg.writingToolsGradient) {
            restoreCustomIcons(state);
        }
        if (cfg.keyFontScale == Prefs.DEFAULT_KEY_FONT_SCALE) {
            restoreTextSizes(state);
        }
        if (!cfg.hideSubLabels) {
            restoreAlphaMap(state.subLabelViews);
        }
        boolean anySpaceEmblem = cfg.spacebarWaveform || cfg.spacebarGLogo;
        if (!anySpaceEmblem) {
            restoreAlphaMap(state.spaceLabelViews);
        }
        if (cfg.liquidKeys || !anySpaceEmblem) {
            clearSpaceLogoOverlays(state);
        }

        state.keyBgCanary = null;
        state.accessPointPillCanary = null;
        state.foreignBarStyledViews.clear();
        state.micIconCanary = null;
        state.entryIconCanary = null;
        state.writingToolsIconCanary = null;
        clearStockHeaderIconWatchers(state);
        state.shiftIconCanary = null;
        state.actionIconCanary = null;
        state.letterCaseCanary = null;

        boolean lettersUppercase = detectLettersUppercase(state);
        state.appliedLettersUppercase = lettersUppercase;
        boolean accessPointsMenuOpen = isAccessPointsMenuOpenFast(state);
        state.appliedAccessPointsMenuOpen = accessPointsMenuOpen;
        EditorInfo editorInfo = getCurrentEditorInfo();

        boolean isMinimizedBar = XiaomiHyperMaterial.isMinimizedBar(root);
        int minimizedMaxPillH = isMinimizedBar
                ? Math.min(root.getHeight(), Math.round(44f * density)) : 0;
        View headerArea = state.mainHeaderArea != null ? state.mainHeaderArea.get() : null;
        int headerHeightPx = (headerArea != null && headerArea.isAttachedToWindow()
                && headerArea.getHeight() > 0) ? headerArea.getHeight() : 0;
        // 1. Top breathing room (strictly preserving live paddingBottom and slim strips).
        if (cfg.liquidKeys) {
            if (!isMinimizedBar) {
                applyRootTopBreathingRoom(root, density, isLandscape, state);
            }
            if (headerArea != null && headerArea.isAttachedToWindow()) {
                applyHeaderClipSafe(headerArea);
            }
        } else {
            restoreRootTopPadding(state);
        }

        // 2. Optional toolbar packed beside the microphone (off by default, not on wide tablet/foldable bars).
        ViewGroup bar = state.accessPointsBar != null ? state.accessPointsBar.get() : null;
        if (bar != null && bar.isAttachedToWindow()) {
            configureAccessPointsBarAlignment(bar, cfg.rightAlignToolbar && !isLargeScreen, density, state);
        } else if (!cfg.rightAlignToolbar) {
            removeBarLayoutListener(state);
        }

        // 3. Clear duplicate backgrounds on outer SoftKeyView wrappers whose inner child is styled.
        if (cfg.liquidKeys) {
            for (int i = 0, n = state.wrapperClearTargets.size(); i < n; i++) {
                View wrapper = state.wrapperClearTargets.get(i).get();
                if (wrapper == null || !wrapper.isAttachedToWindow()) continue;
                clearRedundantBackground(wrapper, state);
            }
        }

        Map<View, Boolean> claimedPillHosts = state.claimedPillHosts;
        claimedPillHosts.clear();
        state.headerSlotFrames.clear();
        boolean enterAccentActive = cfg.isEnterAccentActive();

        // 4. Style each target according to enabled feature switches.
        for (int i = 0, n = state.targets.size(); i < n; i++) {
            TaggedTarget t = state.targets.get(i);
            View v = t.view.get();
            if (v == null || !v.isAttachedToWindow()) continue;

            switch (t.kind) {
                case KIND_HIDE_DECOR:
                    if (cfg.liquidKeys && v.getAlpha() > 0.005f) {
                        if (!state.originalAlphas.containsKey(v)) {
                            state.originalAlphas.put(v, v.getAlpha());
                        }
                        v.setAlpha(0f);
                    }
                    break;

                case KIND_SOFTEN_VOICE_RING:
                    if (cfg.liquidKeys && v.getAlpha() > 0.16f) {
                        if (!state.originalAlphas.containsKey(v)) {
                            state.originalAlphas.put(v, v.getAlpha());
                        }
                        v.setAlpha(0.14f);
                    }
                    break;

                case KIND_EXTRA_PANEL_SURFACE:
                    if (cfg.glassEnabled) {
                        makeExtraPanelSurfaceTransparent(v, state);
                    }
                    break;

                case KIND_HEADER_AREA:
                    if (cfg.glassEnabled) {
                        makeExtraPanelSurfaceTransparent(v, state);
                    }
                    if (cfg.vectorIcons || cfg.writingToolsGradient) {
                        styleHeaderIcons(v, root, editorInfo, cfg.vectorIcons,
                                cfg.writingToolsGradient, lettersUppercase,
                                accessPointsMenuOpen, palette.iconTint, density, state);
                    }
                    break;

                case KIND_LETTER_KEY:
                    if (cfg.liquidKeys) {
                        applyGlassKey(v, GlassKeyDrawable.ROLE_LETTER,
                                palette.letterKeyFill, palette.modifierActivatedFill,
                                keyRadiusPx, keyLine, keyGlow, GlassKeyDrawable.SPACE_EMBLEM_NONE,
                                palette, density, isLargeScreen, isLandscape, state);
                    }
                    styleKeyContent(v, root, editorInfo, false, lettersUppercase,
                            accessPointsMenuOpen, cfg, palette.iconTint, density, state);
                    break;

                case KIND_MODIFIER_KEY:
                    if (cfg.liquidKeys) {
                        applyGlassKey(v, GlassKeyDrawable.ROLE_MODIFIER,
                                palette.modifierKeyFill, palette.modifierActivatedFill,
                                keyRadiusPx, keyLine * 0.90f, keyGlow * 0.85f,
                                GlassKeyDrawable.SPACE_EMBLEM_NONE, palette,
                                density, isLargeScreen, isLandscape, state);
                    }
                    styleKeyContent(v, root, editorInfo, false, lettersUppercase,
                            accessPointsMenuOpen, cfg, palette.iconTint, density, state);
                    break;

                case KIND_SPACE_KEY: {
                    int spaceEmblem = cfg.spacebarWaveform
                            ? GlassKeyDrawable.SPACE_EMBLEM_WAVEFORM
                            : (cfg.spacebarGLogo
                                    ? GlassKeyDrawable.SPACE_EMBLEM_G_LOGO
                                    : GlassKeyDrawable.SPACE_EMBLEM_NONE);
                    if (cfg.liquidKeys) {
                        applyGlassKey(v, GlassKeyDrawable.ROLE_SPACE,
                                palette.spaceKeyFill, palette.modifierActivatedFill,
                                keyRadiusPx, keyLine, keyGlow, spaceEmblem, palette,
                                density, isLargeScreen, isLandscape, state);
                    } else if (spaceEmblem != GlassKeyDrawable.SPACE_EMBLEM_NONE) {
                        applyStandaloneSpaceEmblem(v, spaceEmblem, palette.dark, density, state);
                    }
                    styleKeyContent(v, root, editorInfo, true, lettersUppercase,
                            accessPointsMenuOpen, cfg, palette.iconTint, density, state);
                    break;
                }

                case KIND_CIRCLE_PILL: {
                    View pillTarget = resolveCirclePillTarget(v, t.tag, density);
                    if (pillTarget == null) break;
                    boolean isUnknownBtn = GlassAddons.HEADER_UNKNOWN_BUTTON_TAG.equals(t.tag);
                    boolean isForeignIcon = GlassAddons.FOREIGN_BAR_ICON_TAG.equals(t.tag);
                    if (cfg.liquidKeys) {
                        if (isUnknownBtn && isAlreadyStyledUnknownChain(pillTarget, state)) {
                            break;
                        }
                        if (isAlreadyClaimedPillChain(pillTarget, claimedPillHosts)) {
                            if (v != pillTarget) {
                                clearAllBackgroundAndForeground(v, state);
                            }
                            break;
                        }
                        claimedPillHosts.put(pillTarget, Boolean.TRUE);
                        releaseOuterPill(pillTarget, state);
                        if (HEADER_ADDON_TAG.equals(t.tag)) fitHeaderAddonHeight(pillTarget);
                        if (isForeignIcon) GlassAddons.levelBarIcon(pillTarget);
                        clearToolbarNestedDrawables(pillTarget, v, t.tag, state);
                        if (pillTarget instanceof ImageView stickyImg
                                && t.tag.startsWith(".background-icon.for-sticky-mic")
                                && stickyImg.getDrawable() != null) {
                            if (!state.replacedImageDrawables.containsKey(stickyImg)) {
                                state.replacedImageDrawables.put(stickyImg, stickyImg.getDrawable());
                            }
                            stickyImg.setImageDrawable(null);
                        }
                        applyGlassKey(pillTarget, GlassKeyDrawable.ROLE_CIRCLE_PILL,
                                palette.circlePillFill, palette.modifierActivatedFill,
                                999f, circleLine, circleGlow, GlassKeyDrawable.SPACE_EMBLEM_NONE,
                                palette, density, isLargeScreen, isLandscape, state);
                        if (pillTarget.getBackground() instanceof GlassKeyDrawable pillGlass) {
                            int maxH = isMinimizedBar
                                    ? minimizedMaxPillH
                                    : ((headerHeightPx > 0
                                            && isDescendantOfDeep(pillTarget, headerArea, 10))
                                            ? headerHeightPx : 0);
                            if (isUnknownBtn && !isMinimizedBar) {
                                maxH = matchRowPillHeight(pillTarget, maxH, state);
                            }
                            pillGlass.setPillConstraints(maxH, !hasVisibleNonEmptyText(pillTarget));
                            if (isHeaderSlot(pillTarget)) {
                                watchHeaderSlotFrames(v, pillTarget, state);
                            }
                            if (isUnknownBtn) {
                                state.unknownButtons.put(pillTarget, Boolean.TRUE);
                            } else if (isForeignIcon) {
                                try {
                                    GlassAddons.clearCircleBg(pillTarget, state.clearedCircleBgs);
                                    state.foreignBarStyledViews.add(new WeakReference<>(pillTarget));
                                } catch (Throwable ignored) { }
                            }
                        }
                        if (state.accessPointPillCanary == null
                                && (pillTarget.getClass().getName().endsWith(".AccessPointsBarItemSoftKeyView")
                                        || isInsideAccessPointsBar(pillTarget))) {
                            state.accessPointPillCanary = new WeakReference<>(pillTarget);
                        }
                    } else if (isUnknownBtn || isForeignIcon) {
                        break;
                    }
                    if (!isForeignIcon && (cfg.vectorIcons || cfg.writingToolsGradient)) {
                        applyVectorIconsInScope(pillTarget, root, editorInfo, palette.iconTint,
                                cfg.vectorIcons, cfg.writingToolsGradient,
                                lettersUppercase, accessPointsMenuOpen, density, state);
                    }
                    if (!isForeignIcon && cfg.liquidKeys) {
                        retintActiveHeaderIcons(pillTarget, palette.iconTint, state, 0);
                    }
                    break;
                }

                case KIND_CHIP:
                    if (GlassAddons.FOREIGN_BAR_CHIP_TAG.equals(t.tag)) {
                        if (cfg.liquidKeys) {
                            try {
                                int chipFill = GlassAddons.resolveForeignChipFill(v, palette);
                                // A text field counts as active all the time, so it never lights up.
                                int activatedFill = chipFill != palette.chipFill || v instanceof EditText
                                        ? chipFill : palette.modifierActivatedFill;
                                applyGlassKey(v, GlassKeyDrawable.ROLE_CHIP,
                                        chipFill, activatedFill,
                                        999f, keyLine * 0.9f, keyGlow * 0.85f,
                                        GlassKeyDrawable.SPACE_EMBLEM_NONE, palette, density,
                                        isLargeScreen, isLandscape, state);
                                if (v.getBackground() instanceof GlassKeyDrawable chipGlass) {
                                    chipGlass.updateInset(null);
                                    state.foreignBarStyledViews.add(new WeakReference<>(v));
                                }
                            } catch (Throwable ignored) { }
                        }
                        break;
                    }
                    if (cfg.liquidKeys) {
                        boolean isTextEdit = t.tag.startsWith(".keyboard-textediting-")
                                || t.tag.startsWith(".background.text-editing-");
                        boolean isTextEditFn = t.tag.startsWith(".keyboard-textediting-function-btn-bg")
                                || t.tag.startsWith(".background.text-editing-selected-key");
                        boolean isPillShape = t.tag.startsWith(".translate.language.")
                                || t.tag.contains("-search-box")
                                || t.tag.contains("-search-bar")
                                || t.tag.equals(".search-box")
                                || t.tag.startsWith(".search-box.")
                                || t.tag.contains("-pill")
                                || t.tag.contains("-chip");
                        boolean isQueryBox = t.tag.startsWith(".translate.query");
                        float chipRadius;
                        if (isPillShape) {
                            chipRadius = 999f;
                        } else if (isQueryBox) {
                            chipRadius = (t.tag.contains(".panel") ? 16f : 20f) * density;
                        } else {
                            chipRadius = isTextEdit ? keyRadiusPx : Math.max(keyRadiusPx, 16f * density);
                        }
                        int chipFill = isTextEdit
                                ? (isTextEditFn ? palette.modifierKeyFill : palette.letterKeyFill)
                                : palette.chipFill;
                        // Gboard marks the active text box with its own ring, drawn on the edge of
                        // the view; a brighter fill would only hide the grey hint inside it.
                        applyGlassKey(v, GlassKeyDrawable.ROLE_CHIP,
                                chipFill, isQueryBox ? chipFill : palette.modifierActivatedFill,
                                chipRadius,
                                isTextEdit ? keyLine : keyLine * 0.9f,
                                isTextEdit ? keyGlow : keyGlow * 0.85f,
                                GlassKeyDrawable.SPACE_EMBLEM_NONE, palette, density,
                                isLargeScreen, isLandscape, state);
                        if (isQueryBox && v.getBackground() instanceof GlassKeyDrawable box) {
                            box.updateInset(null);
                        }
                        // The box is only the backdrop; the text field lies next to it, on top.
                        if (isQueryBox && v.getParent() instanceof ViewGroup holder) {
                            colorHints(holder, palette.keyTextSecondary, state);
                        }
                    }
                    styleKeyContent(v, root, editorInfo, false, lettersUppercase,
                            accessPointsMenuOpen, cfg, palette.iconTint, density, state);
                    break;

                case KIND_SELECTABLE_CIRCLE:
                    if (cfg.liquidKeys) {
                        View pillTarget = resolveCirclePillTarget(v, t.tag, density);
                        if (pillTarget == null) break;
                        if (isAlreadyClaimedPillChain(pillTarget, claimedPillHosts)) {
                            if (v != pillTarget) {
                                clearAllBackgroundAndForeground(v, state);
                            }
                            break;
                        }
                        claimedPillHosts.put(pillTarget, Boolean.TRUE);
                        clearToolbarNestedDrawables(pillTarget, v, t.tag, state);
                        applyGlassKey(pillTarget, GlassKeyDrawable.ROLE_CIRCLE_PILL,
                                Color.TRANSPARENT, palette.modifierActivatedFill,
                                999f, circleLine, circleGlow, GlassKeyDrawable.SPACE_EMBLEM_NONE,
                                palette, density, isLargeScreen, isLandscape, state);
                        boolean active = pillTarget.isSelected() || pillTarget.isActivated()
                                || v.isSelected() || v.isActivated()
                                || (pillTarget.getParent() instanceof View p
                                        && (p.isSelected() || p.isActivated()));
                        if (pillTarget.getBackground() instanceof GlassKeyDrawable glass) {
                            int maxH = isMinimizedBar
                                    ? minimizedMaxPillH
                                    : ((headerHeightPx > 0
                                            && isDescendantOfDeep(pillTarget, headerArea, 10))
                                            ? headerHeightPx : 0);
                            glass.setPillConstraints(maxH, !hasVisibleNonEmptyText(pillTarget));
                            glass.setState(pillTarget.getDrawableState());
                            glass.setForceActivated(active);
                        }
                        tintSelectableTabContent(pillTarget, palette.keyTextPrimary,
                                palette.keyTextSecondary, state);
                    }
                    break;

                case KIND_EXPRESSION_TAB:
                    if (cfg.liquidKeys) {
                        clearRedundantForeground(v, state);
                        float tabRadius = Math.max(keyRadiusPx, 14f * density);
                        applyGlassKey(v, GlassKeyDrawable.ROLE_CHIP,
                                palette.modifierKeyFill, palette.modifierActivatedFill,
                                tabRadius, keyLine * 0.95f, keyGlow * 0.90f,
                                GlassKeyDrawable.SPACE_EMBLEM_NONE, palette,
                                density, isLargeScreen, isLandscape, state);
                        tintSelectableTabContent(v, palette.keyTextPrimary,
                                palette.keyTextSecondary, state);
                    }
                    if (cfg.vectorIcons) {
                        applyVectorIconsInScope(v, root, editorInfo, palette.iconTint,
                                true, false, lettersUppercase, accessPointsMenuOpen, density, state);
                    }
                    break;

                case KIND_MENU_PILL:
                    if (cfg.liquidKeys) {
                        clearAllBackgroundAndForegroundForChildren(v, state);
                        applyGlassKey(v, GlassKeyDrawable.ROLE_CHIP,
                                palette.chipFill, palette.modifierActivatedFill,
                                999f, keyLine * 0.95f, keyGlow * 0.90f,
                                GlassKeyDrawable.SPACE_EMBLEM_NONE, palette,
                                density, isLargeScreen, isLandscape, state);
                    }
                    styleKeyContent(v, root, editorInfo, false, lettersUppercase,
                            accessPointsMenuOpen, cfg, palette.iconTint, density, state);
                    break;

                case KIND_ACTION_KEY:
                    if (enterAccentActive || cfg.liquidKeys) {
                        applyActionKey(v, editorInfo, keyRadiusPx, keyLine, keyGlow, actionLine,
                                cfg, palette, density, state);
                    } else {
                        restoreSingleActionKey(v, state);
                    }
                    break;

                case KIND_ACTION_FG:
                    if (enterAccentActive || cfg.liquidKeys || cfg.vectorIcons) {
                        tintActionForeground(v, editorInfo,
                                enterAccentActive ? palette.accentForeground : palette.keyTextPrimary,
                                enterAccentActive || cfg.liquidKeys, cfg.vectorIcons, density, state);
                    } else {
                        restoreActionForegroundTint(v, state);
                    }
                    break;
            }
        }
        if (cfg.liquidKeys) {
            clearUnclaimedHeaderSlots(state);
            try {
                restoreUnclaimedUnknownButtons(state);
            } catch (Throwable ignored) { }
            refreshHeaderSlots(state);
        }
        if (cfg.glassEnabled) {
            try {
                updateCoveredHeaderBases(state);
            } catch (Throwable ignored) { }
        }
        claimedPillHosts.clear();
    }

    // ---- Padding & Toolbar Layout Helpers (Never Overwrite Live paddingBottom) ----

    private static void applyRootTopBreathingRoom(
            View root, float density, boolean isLandscape, SessionState state) {
        // Never compress slim physical-keyboard suggestion strips or compact landscape keyboards.
        // The floating keyboard already has a free strip on top.
        if (isLandscape || root.getHeight() < Math.round(120f * density)
                || !DOCKED_ROOT_TAG.equals(root.getTag())) {
            restoreRootTopPadding(state);
            return;
        }
        if (!state.originalTopPaddings.containsKey(root)) {
            state.originalTopPaddings.put(root, root.getPaddingTop());
        }
        Integer origTop = state.originalTopPaddings.get(root);
        if (origTop == null) return;
        int padTop = Math.max(origTop, Math.round(6f * density));
        if (root.getPaddingTop() != padTop) {
            root.setPadding(
                    root.getPaddingLeft(),
                    padTop,
                    root.getPaddingRight(),
                    root.getPaddingBottom());
        }
    }

    /**
     * Runs before every frame. While dictating, Gboard paints a light strip behind the header buttons.
     * It also covers our free space above them, so the buttons would sit too low in it. They are
     * scrolled by half of that space, a little per frame, and go back once the strip is gone.
     */
    private static void centerHeaderStrip(View root, SessionState state) {
        View header = state.mainHeaderArea != null ? state.mainHeaderArea.get() : null;
        View content = header instanceof ViewGroup vg && vg.getChildCount() > 0 ? vg.getChildAt(0) : null;
        View shifted = state.shiftedHeaderContent != null ? state.shiftedHeaderContent.get() : null;
        if (shifted != null && shifted != content) {
            restoreHeaderStrip(state);
            shifted = null;
        }
        if (content == null) return;
        Drawable strip = content.getBackground();
        boolean visible = strip != null && !(strip instanceof ColorDrawable);
        if (!visible && shifted == null) return;

        Integer origTop = visible && root != null ? state.originalTopPaddings.get(root) : null;
        int target = origTop != null ? Math.round((root.getPaddingTop() - origTop) / 2f) : 0;
        int current = content.getScrollY();
        if (current == 0 && target == 0) {
            state.shiftedHeaderContent = null;
            return;
        }
        if (shifted == null) {
            state.shiftedHeaderContent = new WeakReference<>(content);
        }
        content.setScrollY(current + Math.max(-2, Math.min(2, target - current)));
        levelHeaderAddons((ViewGroup) header, content);
    }

    private static void restoreHeaderStrip(SessionState state) {
        View shifted = state.shiftedHeaderContent != null ? state.shiftedHeaderContent.get() : null;
        state.shiftedHeaderContent = null;
        if (shifted == null || shifted.getScrollY() == 0) return;
        shifted.setScrollY(0);
        if (shifted.getParent() instanceof ViewGroup header) {
            levelHeaderAddons(header, shifted);
        }
    }

    /**
     * Buttons that Gboard patches put beside the header content (see {@link #isHeaderAddonButton})
     * do not scroll with it, and they place themselves anew before every frame. So the circle and
     * the glyph are moved inside such a view until it is level with the other buttons.
     */
    private static void levelHeaderAddons(ViewGroup header, View content) {
        float line = content.getTop() + content.getHeight() / 2f - content.getScrollY();
        for (int i = 0, n = header.getChildCount(); i < n; i++) {
            View button = header.getChildAt(i);
            if (button == content || !(button.getBackground() instanceof GlassKeyDrawable glass)) continue;
            int offset = Math.round(line - button.getY() - button.getHeight() / 2f);
            glass.setPillCenterOffsetY(offset);
            button.setScrollY(-offset);
        }
    }

    private static void applyHeaderClipSafe(View header) {
        if (header instanceof ViewGroup vg) {
            if (vg.getClipToPadding()) vg.setClipToPadding(false);
            if (vg.getClipChildren()) vg.setClipChildren(false);
        }
    }

    private static void configureAccessPointsBarAlignment(
            ViewGroup bar, boolean rightAlign, float density, SessionState state) {
        if (bar.getClipChildren()) bar.setClipChildren(false);
        if (bar.getClipToPadding()) bar.setClipToPadding(false);

        if (!rightAlign) {
            removeBarLayoutListener(state);
            return;
        }

        ViewGroup prevBar = state.observedBar != null ? state.observedBar.get() : null;
        if (prevBar != bar || state.barLayoutListener == null) {
            removeBarLayoutListener(state);
            WeakReference<SessionState> stateRef = new WeakReference<>(state);
            View.OnLayoutChangeListener listener = (v, l, t, r, b, ol, ot, or, ob) -> {
                SessionState st = stateRef.get();
                if (st != null && v instanceof ViewGroup vg) {
                    float liveDensity = vg.getResources().getDisplayMetrics().density;
                    applyRightAlignedToolbarLayout(vg, liveDensity, st);
                }
            };
            bar.addOnLayoutChangeListener(listener);
            state.observedBar = new WeakReference<>(bar);
            state.barLayoutListener = listener;
        }
        applyRightAlignedToolbarLayout(bar, density, state);
    }

    private static void applyRightAlignedToolbarLayout(
            ViewGroup bar, float density, SessionState state) {
        if (state.inBarLayout) return;
        int barW = bar.getWidth();
        int barH = bar.getHeight();
        // Skip wide tablet toolbars so pinned tools and suggestions never overlap.
        if (barW <= 0 || barH <= 0 || barW > Math.round(520f * density)) return;

        List<View> items = new ArrayList<>(6);
        for (int i = 0, c = bar.getChildCount(); i < c; i++) {
            View child = bar.getChildAt(i);
            if (child.getVisibility() != View.VISIBLE || child.getWidth() <= 0) continue;
            if (Math.abs(child.getTranslationX()) > 1f || Math.abs(child.getTranslationY()) > 1f) {
                return;
            }
            if (hasVisibleExpandLabel(child)) {
                return;
            }
            String cls = child.getClass().getName();
            if (cls.endsWith("SoftKeyView") || child.isClickable()) {
                items.add(child);
            }
        }
        int count = items.size();
        if (count == 0) return;

        Collections.sort(items, (a, b) -> Integer.compare(a.getLeft(), b.getLeft()));

        // Right-to-left keyboards are mirrored: the microphone is on the left, so the tools go there.
        boolean rtl = bar.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        int gap = Math.round(4.0f * density);
        int leftEdge = bar.getPaddingLeft() + (rtl ? gap : 0);
        int rightEdge = barW - bar.getPaddingRight() - (rtl ? 0 : gap);
        int usableW = rightEdge - leftEdge;
        if (usableW <= 0) return;
        int slotW = Math.round(50.5f * density);
        if (count * slotW > usableW) {
            slotW = usableW / count;
            if (slotW < Math.round(36f * density)) {
                return;
            }
        }
        int startX = rtl ? leftEdge : Math.max(leftEdge, rightEdge - count * slotW);

        state.inBarLayout = true;
        try {
            for (int i = 0; i < count; i++) {
                View child = items.get(i);
                int targetL = startX + i * slotW;
                int targetR = targetL + slotW;
                int targetT = child.getTop();
                int targetB = child.getBottom();
                int childH = Math.max(1, targetB - targetT);
                if (child.getLeft() != targetL || child.getRight() != targetR) {
                    child.measure(
                            View.MeasureSpec.makeMeasureSpec(slotW, View.MeasureSpec.EXACTLY),
                            View.MeasureSpec.makeMeasureSpec(childH, View.MeasureSpec.EXACTLY));
                    child.layout(targetL, targetT, targetR, targetB);
                }
            }
        } finally {
            state.inBarLayout = false;
        }
    }

    private static boolean hasVisibleExpandLabel(View view) {
        Object tag = view.getTag();
        if (tag instanceof String s && s.contains(".label.access-point-item")
                && view.getVisibility() == View.VISIBLE) {
            if (view instanceof TextView tv && tv.getText() != null && tv.getText().length() > 0) {
                return true;
            }
        }
        if (view instanceof ViewGroup vg) {
            for (int i = 0, c = vg.getChildCount(); i < c; i++) {
                if (hasVisibleExpandLabel(vg.getChildAt(i))) return true;
            }
        }
        return false;
    }

    private static void removeBarLayoutListener(SessionState state) {
        ViewGroup bar = state.observedBar != null ? state.observedBar.get() : null;
        boolean removed = false;
        if (bar != null && state.barLayoutListener != null) {
            try {
                bar.removeOnLayoutChangeListener(state.barLayoutListener);
                removed = true;
            } catch (Throwable ignored) { }
        }
        state.observedBar = null;
        state.barLayoutListener = null;
        if (removed && bar.isAttachedToWindow()) {
            bar.requestLayout();
        }
    }

    // ---- Keycap, Pill, Chip & Action Key Drawable Application ----

    private static void applyGlassKey(
            View view,
            int role,
            int fillArgb,
            int activatedFillArgb,
            float radiusPx,
            float lineAlpha,
            float innerGlowAlpha,
            int spaceEmblemMode,
            GlassPalette palette,
            float density,
            boolean isTablet,
            boolean isLandscape,
            SessionState state) {
        if (view.getWidth() <= 0 || view.getHeight() <= 0
                || (view.getVisibility() != View.VISIBLE && !isHeaderAddonButton(view))) {
            return;
        }
        Drawable current = view.getBackground();
        boolean isPrimaryKey = (role == GlassKeyDrawable.ROLE_LETTER
                || role == GlassKeyDrawable.ROLE_MODIFIER
                || role == GlassKeyDrawable.ROLE_SPACE
                || role == GlassKeyDrawable.ROLE_CIRCLE_PILL);
        if (current == null && !isPrimaryKey) {
            return;
        }

        GlassKeyDrawable glass;
        Drawable origSource = current;
        if (current instanceof GlassKeyDrawable existing && existing.getRole() == role) {
            glass = existing;
            if (role == GlassKeyDrawable.ROLE_LETTER
                    || role == GlassKeyDrawable.ROLE_MODIFIER
                    || role == GlassKeyDrawable.ROLE_SPACE) {
                Rect updatedInset = extractVisualInset(existing.getOriginal(), role, density);
                normalizeKeyVisualInset(updatedInset, view, role, density, isTablet, isLandscape);
                glass.updateInset(updatedInset);
            }
        } else {
            if (current instanceof GlassKeyDrawable existing) {
                origSource = existing.getOriginal();
            } else if (current instanceof GlassActionKeyDrawable act) {
                origSource = act.getOriginal();
            }
            Rect visualInset = extractVisualInset(origSource, role, density);
            if (role == GlassKeyDrawable.ROLE_LETTER
                    || role == GlassKeyDrawable.ROLE_MODIFIER
                    || role == GlassKeyDrawable.ROLE_SPACE) {
                normalizeKeyVisualInset(visualInset, view, role, density, isTablet, isLandscape);
            } else if (role == GlassKeyDrawable.ROLE_CHIP && visualInset.isEmpty()) {
                int p = Math.round(3.5f * density);
                visualInset.set(p, p, p, p);
            }
            Rect pad = new Rect();
            boolean hasPad = origSource != null && origSource.getPadding(pad);
            glass = new GlassKeyDrawable(origSource, role, density, visualInset, pad, hasPad);
            if (!state.replacedBackgrounds.containsKey(view)) {
                state.replacedBackgrounds.put(view, origSource);
            }
            view.setBackground(glass);
            View owner = resolveSoftKeyOwner(view);
            GlassMotionRuntime.registerKeyDrawableOwner(glass, owner);
            state.managedViews.put(view, Boolean.TRUE);
            state.managedViews.put(owner, Boolean.TRUE);
        }

        if (role == GlassKeyDrawable.ROLE_LETTER && state.keyBgCanary == null) {
            state.keyBgCanary = new WeakReference<>(view);
        }

        View animOwner = resolveSoftKeyOwner(view);
        if (!view.isPressed()
                && !GlassSpringEngine.get().isAnimating(view)
                && !GlassSpringEngine.get().isAnimating(animOwner)) {
            if (view.getScaleX() != 1f || view.getScaleY() != 1f) {
                view.setScaleX(1f);
                view.setScaleY(1f);
            }
            glass.clearDynamicEffects();
        }

        clearBackgroundTint(view, state);

        if (role == GlassKeyDrawable.ROLE_LETTER
                || role == GlassKeyDrawable.ROLE_MODIFIER
                || role == GlassKeyDrawable.ROLE_SPACE) {
            clearRedundantForeground(view, state);
        }

        glass.updateStyle(
                fillArgb,
                activatedFillArgb,
                radiusPx,
                lineAlpha,
                innerGlowAlpha,
                palette.dark,
                palette.keyShadowColor,
                spaceEmblemMode,
                palette.configVersion);
    }

    private static void applyStandaloneSpaceEmblem(
            View spaceView, int emblemMode, boolean dark, float density, SessionState state) {
        if (spaceView == null || spaceView.getWidth() <= 40 || spaceView.getHeight() <= 20) return;
        SpacebarLogoOverlay overlay = state.spaceLogoOverlays.get(spaceView);
        if (overlay == null) {
            overlay = new SpacebarLogoOverlay(density);
            overlay.setBounds(0, 0, spaceView.getWidth(), spaceView.getHeight());
            spaceView.getOverlay().add(overlay);
            state.spaceLogoOverlays.put(spaceView, overlay);
        } else {
            Rect cur = overlay.getBounds();
            if (cur.width() != spaceView.getWidth() || cur.height() != spaceView.getHeight()) {
                overlay.setBounds(0, 0, spaceView.getWidth(), spaceView.getHeight());
            }
        }
        overlay.updateStyle(emblemMode, dark);
    }

    private static void clearSpaceLogoOverlays(SessionState state) {
        if (state.spaceLogoOverlays.isEmpty()) return;
        for (Map.Entry<View, SpacebarLogoOverlay> e : state.spaceLogoOverlays.entrySet()) {
            try {
                View v = e.getKey();
                SpacebarLogoOverlay ov = e.getValue();
                if (v != null && ov != null) {
                    v.getOverlay().remove(ov);
                }
            } catch (Throwable ignored) { }
        }
        state.spaceLogoOverlays.clear();
    }

    /**
     * Preserves Gboard's native vertical insets and keeps tablet/split/landscape geometry strictly
     * symmetrical (never applies phone-only asymmetric Shift/Backspace inset shifts).
     */
    private static void normalizeKeyVisualInset(
            Rect inset, View view, int role, float density, boolean isTablet, boolean isLandscape) {
        int maxClamp = Math.round(10f * density);
        inset.left = Math.max(0, Math.min(inset.left, maxClamp));
        inset.right = Math.max(0, Math.min(inset.right, maxClamp));
        inset.top = Math.max(0, Math.min(inset.top, maxClamp));
        inset.bottom = Math.max(0, Math.min(inset.bottom, maxClamp));

        if (role == GlassKeyDrawable.ROLE_SPACE) {
            inset.left = 0;
            inset.right = 0;
        } else if (!isTablet && !isLandscape) {
            int uniformH = Math.round(2.65f * density);
            inset.left = uniformH;
            inset.right = uniformH;
        } else if (inset.left == 0 && inset.right == 0) {
            int symH = Math.round(2.2f * density);
            inset.left = symH;
            inset.right = symH;
        }
        if (inset.top == 0 && inset.bottom == 0) {
            boolean ownerAlreadyPadsSpace = false;
            if (role == GlassKeyDrawable.ROLE_SPACE && view != null) {
                View owner = resolveSoftKeyOwner(view);
                if (owner != null && owner != view) {
                    int viewH = view.getHeight();
                    int ownerH = owner.getHeight();
                    int minDiffPx = Math.max(4, Math.round(4f * density));
                    if (viewH > 0 && ownerH > viewH + minDiffPx) {
                        ownerAlreadyPadsSpace = true;
                    }
                }
            }
            if (!ownerAlreadyPadsSpace) {
                int fallbackV = Math.round((isLandscape ? 3.2f : 4.6f) * density);
                inset.top = fallbackV;
                inset.bottom = fallbackV;
            }
        }
    }

    private static void applyActionKey(
            View view,
            EditorInfo editorInfo,
            float radiusPx,
            float keyLineAlpha,
            float keyGlowAlpha,
            float actionLineAlpha,
            GlassVisualConfig cfg,
            GlassPalette palette,
            float density,
            SessionState state) {
        boolean matchNormalKeys = cfg.enterAccentMode == Prefs.ENTER_ACCENT_GLASS;
        clearRedundantForeground(view, state);
        clearBackgroundTint(view, state);
        View owner = resolveSoftKeyOwner(view);

        if (matchNormalKeys) {
            if (view instanceof ImageView img && img.getDrawable() != null) {
                Drawable currentImg = img.getDrawable();
                GlassKeyDrawable glass;
                if (currentImg instanceof GlassKeyDrawable existing
                        && existing.getRole() == GlassKeyDrawable.ROLE_LETTER) {
                    glass = existing;
                } else {
                    Drawable orig = (currentImg instanceof GlassActionKeyDrawable act)
                            ? act.getOriginal()
                            : (currentImg instanceof GlassKeyDrawable gl ? gl.getOriginal() : currentImg);
                    Rect visualInset = extractVisualInset(orig, GlassKeyDrawable.ROLE_LETTER, density);
                    Rect pad = new Rect();
                    boolean hasPad = orig != null && orig.getPadding(pad);
                    glass = new GlassKeyDrawable(
                            orig, GlassKeyDrawable.ROLE_LETTER, density, visualInset, pad, hasPad);
                    if (!state.replacedImageDrawables.containsKey(img)) {
                        state.replacedImageDrawables.put(img, orig);
                    }
                    if (!state.originalScaleTypes.containsKey(img)) {
                        state.originalScaleTypes.put(img, img.getScaleType());
                    }
                    if (!state.actionBgImageTints.containsKey(img)) {
                        state.actionBgImageTints.put(img, img.getImageTintList());
                    }
                    img.clearColorFilter();
                    img.setImageTintList(null);
                    img.setImageDrawable(glass);
                    img.setScaleType(ImageView.ScaleType.FIT_XY);
                    GlassMotionRuntime.registerKeyDrawableOwner(glass, owner);
                }
                state.managedViews.put(view, Boolean.TRUE);
                state.managedViews.put(owner, Boolean.TRUE);
                state.actionManagedViews.put(view, Boolean.TRUE);
                state.actionManagedViews.put(owner, Boolean.TRUE);
                glass.updateStyle(
                        palette.letterKeyFill,
                        palette.modifierActivatedFill,
                        radiusPx,
                        keyLineAlpha,
                        keyGlowAlpha,
                        palette.dark,
                        palette.keyShadowColor,
                        false,
                        palette.configVersion);
                if (view.getBackground() != null && !(view.getBackground() instanceof ColorDrawable)) {
                    if (!state.replacedBackgrounds.containsKey(view)) {
                        state.replacedBackgrounds.put(view, view.getBackground());
                    }
                    view.setBackground(null);
                }
            } else {
                Drawable currentBg = view.getBackground();
                if (currentBg == null) return;
                GlassKeyDrawable glass;
                if (currentBg instanceof GlassKeyDrawable existing
                        && existing.getRole() == GlassKeyDrawable.ROLE_LETTER) {
                    glass = existing;
                } else {
                    Drawable orig = (currentBg instanceof GlassActionKeyDrawable act)
                            ? act.getOriginal()
                            : (currentBg instanceof GlassKeyDrawable gl ? gl.getOriginal() : currentBg);
                    Rect visualInset = extractVisualInset(orig, GlassKeyDrawable.ROLE_LETTER, density);
                    Rect pad = new Rect();
                    boolean hasPad = orig != null && orig.getPadding(pad);
                    glass = new GlassKeyDrawable(
                            orig, GlassKeyDrawable.ROLE_LETTER, density, visualInset, pad, hasPad);
                    if (!state.replacedBackgrounds.containsKey(view)) {
                        state.replacedBackgrounds.put(view, orig);
                    }
                    view.setBackground(glass);
                    GlassMotionRuntime.registerKeyDrawableOwner(glass, owner);
                }
                state.managedViews.put(view, Boolean.TRUE);
                state.managedViews.put(owner, Boolean.TRUE);
                state.actionManagedViews.put(view, Boolean.TRUE);
                state.actionManagedViews.put(owner, Boolean.TRUE);
                glass.updateStyle(
                        palette.letterKeyFill,
                        palette.modifierActivatedFill,
                        radiusPx,
                        keyLineAlpha,
                        keyGlowAlpha,
                        palette.dark,
                        palette.keyShadowColor,
                        false,
                        palette.configVersion);
            }
        } else if (view instanceof ImageView img && img.getDrawable() != null) {
            Drawable currentImg = img.getDrawable();
            GlassActionKeyDrawable action;
            if (currentImg instanceof GlassActionKeyDrawable existing) {
                action = existing;
            } else {
                Drawable orig = (currentImg instanceof GlassKeyDrawable gl)
                        ? gl.getOriginal() : currentImg;
                Rect visualInset = extractVisualInset(orig, GlassKeyDrawable.ROLE_LETTER, density);
                Rect pad = new Rect();
                boolean hasPad = orig != null && orig.getPadding(pad);
                action = new GlassActionKeyDrawable(orig, density, visualInset, pad, hasPad);
                if (!state.replacedImageDrawables.containsKey(img)) {
                    state.replacedImageDrawables.put(img, orig);
                }
                if (!state.originalScaleTypes.containsKey(img)) {
                    state.originalScaleTypes.put(img, img.getScaleType());
                }
                if (!state.actionBgImageTints.containsKey(img)) {
                    state.actionBgImageTints.put(img, img.getImageTintList());
                }
                img.clearColorFilter();
                img.setImageTintList(null);
                img.setImageDrawable(action);
                img.setScaleType(ImageView.ScaleType.FIT_XY);
                GlassMotionRuntime.registerKeyDrawableOwner(action, owner);
            }
            state.managedViews.put(view, Boolean.TRUE);
            state.managedViews.put(owner, Boolean.TRUE);
            state.actionManagedViews.put(view, Boolean.TRUE);
            state.actionManagedViews.put(owner, Boolean.TRUE);
            action.updateStyle(
                    palette.accentColor,
                    radiusPx,
                    actionLineAlpha,
                    palette.dark,
                    palette.configVersion);
            if (view.getBackground() != null && !(view.getBackground() instanceof ColorDrawable)) {
                if (!state.replacedBackgrounds.containsKey(view)) {
                    state.replacedBackgrounds.put(view, view.getBackground());
                }
                view.setBackground(null);
            }
        } else {
            Drawable currentBg = view.getBackground();
            if (currentBg == null) return;
            GlassActionKeyDrawable action;
            if (currentBg instanceof GlassActionKeyDrawable existing) {
                action = existing;
            } else {
                Drawable orig = (currentBg instanceof GlassKeyDrawable gl)
                        ? gl.getOriginal() : currentBg;
                Rect visualInset = extractVisualInset(orig, GlassKeyDrawable.ROLE_LETTER, density);
                Rect pad = new Rect();
                boolean hasPad = orig != null && orig.getPadding(pad);
                action = new GlassActionKeyDrawable(orig, density, visualInset, pad, hasPad);
                if (!state.replacedBackgrounds.containsKey(view)) {
                    state.replacedBackgrounds.put(view, orig);
                }
                view.setBackground(action);
                GlassMotionRuntime.registerKeyDrawableOwner(action, owner);
            }
            state.managedViews.put(view, Boolean.TRUE);
            state.managedViews.put(owner, Boolean.TRUE);
            state.actionManagedViews.put(view, Boolean.TRUE);
            state.actionManagedViews.put(owner, Boolean.TRUE);
            action.updateStyle(
                    palette.accentColor,
                    radiusPx,
                    actionLineAlpha,
                    palette.dark,
                    palette.configVersion);
        }

        int fgColor = matchNormalKeys ? palette.keyTextPrimary : palette.accentForeground;
        if (view instanceof ViewGroup vg) {
            for (int i = 0, c = vg.getChildCount(); i < c; i++) {
                tintActionForeground(vg.getChildAt(i), editorInfo, fgColor,
                        true, cfg.vectorIcons, density, state);
            }
        }
        // Strictly stay inside the action key's SoftKeyView owner — never walk sibling keys on the row.
        if (owner != view && owner instanceof ViewGroup ownerGroup) {
            for (int i = 0, c = ownerGroup.getChildCount(); i < c; i++) {
                View child = ownerGroup.getChildAt(i);
                if (child != view && !isDescendantOf(view, child)) {
                    tintActionForeground(child, editorInfo, fgColor,
                            true, cfg.vectorIcons, density, state);
                }
            }
        }
    }

    private static void restoreSingleActionKey(View view, SessionState state) {
        View owner = resolveSoftKeyOwner(view);
        if (view instanceof ImageView img) {
            Drawable cur = img.getDrawable();
            if (cur instanceof GlassActionKeyDrawable act) {
                img.setImageDrawable(act.getOriginal());
                state.replacedImageDrawables.remove(img);
            } else if (cur instanceof GlassKeyDrawable gl) {
                img.setImageDrawable(gl.getOriginal());
                state.replacedImageDrawables.remove(img);
            }
            ImageView.ScaleType origScale = state.originalScaleTypes.remove(img);
            if (origScale != null) {
                img.setScaleType(origScale);
            }
            if (state.actionBgImageTints.containsKey(img)) {
                img.clearColorFilter();
                img.setImageTintList(state.actionBgImageTints.remove(img));
            }
        }
        Drawable bg = view.getBackground();
        if (bg instanceof GlassActionKeyDrawable act) {
            Drawable orig = act.getOriginal();
            Drawable saved = state.replacedBackgrounds.remove(view);
            swapKeyBackground(view, orig != null ? orig : saved);
        } else if (bg instanceof GlassKeyDrawable gl) {
            Drawable orig = gl.getOriginal();
            Drawable saved = state.replacedBackgrounds.remove(view);
            swapKeyBackground(view, orig != null ? orig : saved);
        } else if (state.replacedBackgrounds.containsKey(view)) {
            swapKeyBackground(view, state.replacedBackgrounds.remove(view));
        }
        if (state.replacedForegrounds.containsKey(view)) {
            view.setForeground(state.replacedForegrounds.remove(view));
        }
        if (state.originalBackgroundTints.containsKey(view)) {
            view.setBackgroundTintList(state.originalBackgroundTints.remove(view));
        }
        state.actionManagedViews.remove(view);
        state.actionManagedViews.remove(owner);
        state.managedViews.remove(view);
        state.managedViews.remove(owner);

        restoreActionForegroundTint(view, state);
        if (owner != view && owner instanceof ViewGroup ownerGroup) {
            for (int i = 0, c = ownerGroup.getChildCount(); i < c; i++) {
                View child = ownerGroup.getChildAt(i);
                if (child != view && !isDescendantOf(view, child)) {
                    restoreActionForegroundTint(child, state);
                }
            }
        }
    }

    private static void restoreActionForegroundTint(View view, SessionState state) {
        if (view == null) return;
        if (view instanceof TextView tv) {
            ColorStateList orig = state.actionTextColors.remove(tv);
            if (orig != null) {
                tv.setTextColor(orig);
            }
        } else if (view instanceof ImageView img) {
            if (!GlassVectorIcons.isCustomIcon(img.getDrawable())
                    && state.actionImageTints.containsKey(img)) {
                img.clearColorFilter();
                img.setImageTintList(state.actionImageTints.remove(img));
            }
        } else if (view instanceof ViewGroup group) {
            for (int i = 0, c = group.getChildCount(); i < c; i++) {
                restoreActionForegroundTint(group.getChildAt(i), state);
            }
        }
    }

    private static void tintActionForeground(
            View view,
            EditorInfo editorInfo,
            int fgColor,
            boolean forceFgTint,
            boolean vectorIconsEnabled,
            float density,
            SessionState state) {
        if (view == null || view.getVisibility() != View.VISIBLE) return;
        if (view instanceof TextView tv) {
            if (forceFgTint) {
                if (!state.actionTextColors.containsKey(tv)) {
                    state.actionTextColors.put(tv, tv.getTextColors());
                }
                tv.setTextColor(fgColor);
            } else {
                ColorStateList orig = state.actionTextColors.remove(tv);
                if (orig != null) {
                    tv.setTextColor(orig);
                }
            }
        } else if (view instanceof ImageView img) {
            Object tag = view.getTag();
            if (tag instanceof String s && s.contains(".background-icon")) return;
            Drawable d = img.getDrawable();
            if (d == null || d instanceof GlassActionKeyDrawable || d instanceof GlassKeyDrawable) return;
            if (vectorIconsEnabled) {
                if (tryApplyActionIcon(img, editorInfo, fgColor, density, state)) {
                    return;
                }
                // Action switched to native Send icon: unwrap stale custom icon before tinting.
                if (GlassVectorIcons.isCustomIcon(d)) {
                    Drawable orig = state.replacedIconDrawables.remove(img);
                    if (orig != null) {
                        img.setImageDrawable(orig);
                    }
                    state.appliedIconColors.remove(img);
                    if (state.iconImageTints.containsKey(img)) {
                        img.clearColorFilter();
                        img.setImageTintList(state.iconImageTints.remove(img));
                    }
                }
            }
            if (forceFgTint) {
                if (!state.actionImageTints.containsKey(img)) {
                    state.actionImageTints.put(img, img.getImageTintList());
                }
                img.setImageTintList(ColorStateList.valueOf(fgColor));
                img.setColorFilter(fgColor, PorterDuff.Mode.SRC_IN);
            } else if (state.actionImageTints.containsKey(img)) {
                img.clearColorFilter();
                img.setImageTintList(state.actionImageTints.remove(img));
            }
        } else if (view instanceof ViewGroup group) {
            for (int i = 0, c = group.getChildCount(); i < c; i++) {
                tintActionForeground(group.getChildAt(i), editorInfo, fgColor,
                        forceFgTint, vectorIconsEnabled, density, state);
            }
        }
    }

    private static boolean tryApplyActionIcon(
            ImageView img,
            EditorInfo editorInfo,
            int fgColor,
            float density,
            SessionState state) {
        int iconType = GlassVectorIcons.resolveActionIconType(editorInfo, resolveRawDescription(img));
        if (iconType == GlassVectorIcons.ICON_NONE) return false;
        state.actionIconCanary = new WeakReference<>(img);
        return applyCustomVectorDrawable(img, iconType, fgColor, density, state);
    }

    // ---- Key Labels, Sub-labels, Font Scale & Vector Icons ----

    private static void styleKeyContent(
            View keyBgView,
            View keyboardRoot,
            EditorInfo editorInfo,
            boolean isSpaceBar,
            boolean lettersUppercase,
            boolean accessPointsMenuOpen,
            GlassVisualConfig cfg,
            int iconColor,
            float density,
            SessionState state) {
        View scope = resolveSoftKeyOwner(keyBgView);
        styleKeyScopeRecursive(scope, keyBgView, keyboardRoot, editorInfo, isSpaceBar,
                lettersUppercase, accessPointsMenuOpen, cfg, iconColor, density, state);
    }

    private static void styleKeyScopeRecursive(
            View view,
            View keyBgView,
            View keyboardRoot,
            EditorInfo editorInfo,
            boolean isSpaceBar,
            boolean lettersUppercase,
            boolean accessPointsMenuOpen,
            GlassVisualConfig cfg,
            int iconColor,
            float density,
            SessionState state) {
        if (view == null || view.getVisibility() != View.VISIBLE) return;
        Object rawTag = view.getTag();
        String tag = rawTag instanceof String s ? s : "";
        if (tag.contains(".for-action-key")) return;

        if (view instanceof TextView tv) {
            boolean isSubLabel = tag.contains(".label.secondary") || tag.contains("sub_label");
            if (isSubLabel) {
                if (cfg.hideSubLabels) {
                    if (!state.subLabelViews.containsKey(tv)) {
                        state.subLabelViews.put(tv, tv.getAlpha());
                    }
                    if (tv.getAlpha() > 0.01f) {
                        tv.setAlpha(0f);
                    }
                }
            } else if (isSpaceBar && tag.contains(".label.for-space-key")) {
                // Keep TextView VISIBLE & text intact so language-switch bridge keeps working.
                boolean hideSpaceLabel = cfg.spacebarWaveform || cfg.spacebarGLogo;
                if (hideSpaceLabel) {
                    if (!state.spaceLabelViews.containsKey(tv)) {
                        state.spaceLabelViews.put(tv, tv.getAlpha());
                    }
                    if (tv.getAlpha() > 0.01f) {
                        tv.setAlpha(0f);
                    }
                }
            }

            if (!isSubLabel && cfg.keyFontScale != Prefs.DEFAULT_KEY_FONT_SCALE) {
                applyKeyFontScale(tv, cfg.keyFontScale, state);
            }
        } else if (view instanceof ImageView img) {
            if (isBackgroundOrBorderImageView(img, view == keyBgView, tag, isSpaceBar)) {
                return;
            }
            if (cfg.vectorIcons || cfg.writingToolsGradient) {
                tryApplyVectorIcon(img, tag, keyboardRoot, editorInfo, iconColor,
                        cfg.vectorIcons, cfg.writingToolsGradient,
                        lettersUppercase, accessPointsMenuOpen, density, state);
            }
        } else if (view instanceof ViewGroup group) {
            for (int i = 0, c = group.getChildCount(); i < c; i++) {
                styleKeyScopeRecursive(group.getChildAt(i), keyBgView, keyboardRoot, editorInfo,
                        isSpaceBar, lettersUppercase, accessPointsMenuOpen,
                        cfg, iconColor, density, state);
            }
        }
    }

    private static void applyKeyFontScale(TextView tv, int scalePct, SessionState state) {
        float curPx = tv.getTextSize();
        Float lastApplied = state.appliedTextSizes.get(tv);
        if (!state.originalTextSizes.containsKey(tv)
                || (lastApplied != null && Math.abs(curPx - lastApplied) > 0.35f)) {
            state.originalTextSizes.put(tv, curPx);
        }
        Float origPx = state.originalTextSizes.get(tv);
        if (origPx == null || origPx <= 1f) return;
        float targetPx = origPx * (scalePct / 100f);
        if (Math.abs(curPx - targetPx) > 0.35f) {
            tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, targetPx);
        }
        state.appliedTextSizes.put(tv, targetPx);
    }

    private static void styleHeaderIcons(
            View view,
            View keyboardRoot,
            EditorInfo editorInfo,
            boolean vectorIconsEnabled,
            boolean writingToolsGradient,
            boolean lettersUppercase,
            boolean accessPointsMenuOpen,
            int iconColor,
            float density,
            SessionState state) {
        if (view == null || view.getVisibility() != View.VISIBLE) return;
        if (XiaomiHyperMaterial.isBottomBarSubtree(view)) return;
        Object rawTag = view.getTag();
        String tag = rawTag instanceof String s ? s : "";
        if (tag.contains(".for-action-key")) return;
        if (view instanceof ImageView img) {
            if (!isBackgroundOrBorderImageView(img, false, tag, false)) {
                tryApplyVectorIcon(img, tag, keyboardRoot, editorInfo, iconColor,
                        vectorIconsEnabled, writingToolsGradient,
                        lettersUppercase, accessPointsMenuOpen, density, state);
            }
        } else if (view instanceof ViewGroup group) {
            for (int i = 0, c = group.getChildCount(); i < c; i++) {
                styleHeaderIcons(group.getChildAt(i), keyboardRoot, editorInfo,
                        vectorIconsEnabled, writingToolsGradient,
                        lettersUppercase, accessPointsMenuOpen, iconColor, density, state);
            }
        }
    }

    private static void applyVectorIconsInScope(
            View view,
            View keyboardRoot,
            EditorInfo editorInfo,
            int iconColor,
            boolean vectorIconsEnabled,
            boolean writingToolsGradient,
            boolean lettersUppercase,
            boolean accessPointsMenuOpen,
            float density,
            SessionState state) {
        if (view == null || view.getVisibility() != View.VISIBLE) return;
        if (view instanceof ImageView img) {
            Object rawTag = view.getTag();
            String tag = rawTag instanceof String s ? s : "";
            if (isBackgroundOrBorderImageView(img, false, tag, false)) {
                return;
            }
            tryApplyVectorIcon(img, tag, keyboardRoot, editorInfo, iconColor,
                    vectorIconsEnabled, writingToolsGradient,
                    lettersUppercase, accessPointsMenuOpen, density, state);
        } else if (view instanceof ViewGroup vg) {
            for (int i = 0, c = vg.getChildCount(); i < c; i++) {
                applyVectorIconsInScope(vg.getChildAt(i), keyboardRoot, editorInfo, iconColor,
                        vectorIconsEnabled, writingToolsGradient,
                        lettersUppercase, accessPointsMenuOpen, density, state);
            }
        }
    }

    private static boolean tryApplyVectorIcon(
            ImageView img,
            String tag,
            View keyboardRoot,
            EditorInfo editorInfo,
            int iconColor,
            boolean vectorIconsEnabled,
            boolean writingToolsGradient,
            boolean lettersUppercase,
            boolean accessPointsMenuOpen,
            float density,
            SessionState state) {
        // Protect live voice-dictation mic rings/animations so active listening stays animated.
        if (tag.contains(".for-mic") && isActiveVoiceMicButton(img, tag)) {
            restoreStockIconIfNeeded(img, state);
            if (vectorIconsEnabled) {
                trackStockHeaderIcon(state, img);
            }
            return false;
        }

        int iconType = GlassVectorIcons.resolveIconType(
                img, keyboardRoot, editorInfo, lettersUppercase,
                writingToolsGradient, accessPointsMenuOpen);
        if (iconType == GlassVectorIcons.ICON_MIC) {
            Drawable stockMic = GlassVectorIcons.isCustomIcon(img.getDrawable())
                    ? state.replacedIconDrawables.get(img) : img.getDrawable();
            if (GlassVectorIcons.hasSparkle(stockMic)) {
                iconType = GlassVectorIcons.ICON_MIC_SPARK;
            }
        }
        if (iconType == GlassVectorIcons.ICON_NONE
                || (iconType != GlassVectorIcons.ICON_WRITING_TOOLS_GRADIENT && !vectorIconsEnabled)) {
            restoreStockIconIfNeeded(img, state);
            if (vectorIconsEnabled
                    && (tag.contains(".for-mic")
                            || GlassVectorIcons.isToolboxEntryIcon(img, tag)
                            || (tag.contains(".for-header-icon")
                                    && GlassVectorIcons.isUnderAccessPointsMenu(img)))) {
                trackStockHeaderIcon(state, img);
            }
            return false;
        }

        if (iconType == GlassVectorIcons.ICON_TOOLBOX) {
            if (img.isAttachedToWindow() && img.isShown()) {
                state.entryIconCanary = new WeakReference<>(img);
            }
        } else if (iconType == GlassVectorIcons.ICON_WRITING_TOOLS_GRADIENT) {
            if (img.isAttachedToWindow() && img.isShown()) {
                state.writingToolsIconCanary = new WeakReference<>(img);
            }
        } else if (iconType == GlassVectorIcons.ICON_MIC
                || iconType == GlassVectorIcons.ICON_MIC_SPARK) {
            state.micIconCanary = new WeakReference<>(img);
        } else if (iconType == GlassVectorIcons.ICON_SHIFT
                || iconType == GlassVectorIcons.ICON_SHIFTED
                || iconType == GlassVectorIcons.ICON_CAPS_LOCK) {
            state.shiftIconCanary = new WeakReference<>(img);
        }

        return applyCustomVectorDrawable(img, iconType, iconColor, density, state);
    }

    private static void restoreStockIconIfNeeded(ImageView img, SessionState state) {
        Drawable orig = state.replacedIconDrawables.remove(img);
        boolean wasCustom = GlassVectorIcons.isCustomIcon(img.getDrawable());
        if (wasCustom && orig != null) {
            img.setTranslationX(0f);
            img.setImageDrawable(orig);
        }
        state.appliedIconColors.remove(img);
        if (state.iconImageTints.containsKey(img)) {
            ColorStateList savedTint = state.iconImageTints.remove(img);
            if (wasCustom || img.getImageTintList() == null) {
                img.clearColorFilter();
                img.setImageTintList(savedTint);
            }
        }
    }

    private static void clearStockHeaderIconWatchers(SessionState state) {
        for (int i = 0; i < state.stockHeaderIconCount; i++) {
            state.stockHeaderIconRefs[i] = null;
            state.stockHeaderIconDrawables[i] = null;
            state.stockHeaderIconDrawableIds[i] = 0;
        }
        state.stockHeaderIconCount = 0;
    }

    private static void trackStockHeaderIcon(SessionState state, ImageView img) {
        if (img == null || !img.isAttachedToWindow() || !img.isShown()) return;
        Drawable cur = img.getDrawable();
        int drawableId = System.identityHashCode(cur);
        for (int i = 0; i < state.stockHeaderIconCount; i++) {
            ImageView existing = state.stockHeaderIconRefs[i] != null
                    ? state.stockHeaderIconRefs[i].get() : null;
            if (existing == img) {
                state.stockHeaderIconDrawables[i] = cur != null ? new WeakReference<>(cur) : null;
                state.stockHeaderIconDrawableIds[i] = drawableId;
                return;
            }
        }
        if (state.stockHeaderIconCount >= SessionState.MAX_STOCK_HEADER_WATCHERS) return;
        int idx = state.stockHeaderIconCount++;
        state.stockHeaderIconRefs[idx] = new WeakReference<>(img);
        state.stockHeaderIconDrawables[idx] = cur != null ? new WeakReference<>(cur) : null;
        state.stockHeaderIconDrawableIds[idx] = drawableId;
    }

    private static boolean applyCustomVectorDrawable(
            ImageView img,
            int iconType,
            int iconColor,
            float density,
            SessionState state) {
        Drawable cur = img.getDrawable();
        if (GlassVectorIcons.isCustomIcon(cur) && GlassVectorIcons.getIconType(cur) == iconType) {
            Integer prevColor = state.appliedIconColors.get(img);
            if (prevColor == null || prevColor != iconColor) {
                GlassVectorIcons.setIconColor(cur, iconColor);
                state.appliedIconColors.put(img, iconColor);
            }
            img.clearColorFilter();
            img.setImageTintList(null);
            return true;
        }
        if (!GlassVectorIcons.isCustomIcon(cur)) {
            state.replacedIconDrawables.put(img, cur);
        }
        if (!state.iconImageTints.containsKey(img)) {
            state.iconImageTints.put(img, stockImageTint(img, state));
        }
        Drawable replacement = GlassVectorIcons.create(iconType, iconColor, density);
        if (replacement == null) return false;
        img.clearColorFilter();
        img.setImageTintList(null);
        img.setImageDrawable(replacement);
        state.appliedIconColors.put(img, iconColor);
        return true;
    }

    private static boolean isActiveVoiceMicButton(ImageView img, String tag) {
        if (tag.contains(".for-sticky-mic")) return true;
        CharSequence rawDesc = resolveRawDescription(img);
        if (rawDesc != null) {
            String desc = rawDesc.toString().toLowerCase(Locale.ROOT).replace("\u0307", "");
            if (desc.contains("pause") || desc.contains("stop") || desc.contains("listening")
                    || desc.contains("durdur") || desc.contains("dinliyor")
                    || desc.contains("пауза") || desc.contains("останов")
                    || desc.contains("detener") || desc.contains("pausar")
                    || desc.contains("暂停") || desc.contains("停止")) {
                return true;
            }
        }
        View cur = img;
        for (int depth = 0; depth < 3 && cur != null; depth++) {
            if (cur.getParent() instanceof ViewGroup parent) {
                Object pt = parent.getTag();
                if (pt instanceof String ps && ps.contains(".for-sticky-mic")) {
                    return true;
                }
                for (int i = 0, c = parent.getChildCount(); i < c; i++) {
                    View sib = parent.getChildAt(i);
                    if (sib.getVisibility() != View.VISIBLE) continue;
                    Object st = sib.getTag();
                    if (st instanceof String s && (s.contains(".for-sticky-mic")
                            || s.contains(".voice-active-mic-circle")
                            || s.contains(".for-voice-ring")
                            || s.contains(".for-voice-animation"))) {
                        return true;
                    }
                }
                cur = parent;
            } else {
                break;
            }
        }
        return false;
    }

    // ---- Pill Target Resolution & Background Hygiene ----

    private static View resolveCirclePillTarget(View iconOrPill, String tag, float density) {
        if (GlassAddons.FOREIGN_BAR_ICON_TAG.equals(tag)) {
            return iconOrPill;
        }
        // Gboard draws these keys (toolbox, Rambler close, Writing Tools pencil, dictation exit and
        // info) on a 34dp inner frame, while the mic and access points get glass on their full slot.
        // Always claim the header SoftKeyView so every circle matches and none are stacked.
        View headerSlot = findHeaderSlot(iconOrPill);
        if (headerSlot != null && !hasVisibleNonEmptyText(headerSlot)) {
            return headerSlot;
        }
        if (GlassAddons.HEADER_UNKNOWN_BUTTON_TAG.equals(tag)) {
            return iconOrPill;
        }
        View scan = iconOrPill;
        for (int depth = 0; depth < 6 && scan != null; depth++) {
            String cls = scan.getClass().getName();
            if (cls.endsWith(".AccessPointsBarItemSoftKeyView")) {
                return scan;
            }
            if (isSoftKeyWrapper(scan) && isInsideAccessPointsBar(scan)) {
                return scan;
            }
            if (scan.getParent() instanceof View pv) {
                scan = pv;
            } else {
                break;
            }
        }
        if (tag.equals(".access-point-bar-item") || tag.equals(".header-extra-icon-button")) {
            if (isSoftKeyWrapper(iconOrPill)) {
                return iconOrPill;
            }
            if (iconOrPill.getParent() instanceof View parent
                    && isSoftKeyWrapper(parent)
                    && !isAccessPointsBarView(parent)) {
                return parent;
            }
            return iconOrPill;
        }
        int maxSlotW = Math.round(140f * density);
        int maxSlotH = Math.round(72f * density);
        if (tag.startsWith(".background-icon.header-icon-item-ripple")
                || tag.startsWith(".header-icon-item-ripple")
                || tag.startsWith(".background-icon.for-header-icon")) {
            if (iconOrPill.getParent() instanceof ViewGroup parent
                    && !isAccessPointsBarView(parent)) {
                Object pTag = parent.getTag();
                if (!(pTag instanceof String ps && isStructuralSurfaceTag(ps))) {
                    int pw = parent.getWidth();
                    int ph = parent.getHeight();
                    boolean sizeOk = pw > 0 && ph > 0
                            && (isSoftKeyWrapper(parent) || (pw <= maxSlotW && ph <= maxSlotH));
                    if (sizeOk) {
                        for (int i = 0, c = parent.getChildCount(); i < c; i++) {
                            View sib = parent.getChildAt(i);
                            if (sib != iconOrPill && sib instanceof ImageView sibIv
                                    && sibIv.getVisibility() == View.VISIBLE
                                    && sibIv.getDrawable() != null) {
                                return parent;
                            }
                        }
                    }
                }
            }
            return null;
        }
        if (tag.startsWith(".background-icon.for-mic") || tag.startsWith(".background-icon.for-sticky-mic")) {
            if (iconOrPill.getParent() instanceof View parent
                    && !isAccessPointsBarView(parent)
                    && !(parent.getTag() instanceof String ps && isStructuralSurfaceTag(ps))) {
                int pw = parent.getWidth();
                int ph = parent.getHeight();
                if (pw > 0 && ph > 0
                        && (isSoftKeyWrapper(parent) || (pw <= maxSlotW && ph <= maxSlotH))
                        && Math.min(pw, ph) > Math.min(iconOrPill.getWidth(), iconOrPill.getHeight())) {
                    return parent;
                }
            }
            return iconOrPill;
        }
        if (tag.equals(".icon.for-header-icon") || tag.startsWith(".icon.for-header-icon.")) {
            View best = iconOrPill;
            View cur = iconOrPill;
            int minHeaderSlot = Math.round(24f * density);
            for (int depth = 0; depth < 3; depth++) {
                if (!(cur.getParent() instanceof View parent)) break;
                if (isAccessPointsBarView(parent)) break;
                Object pTag = parent.getTag();
                if (pTag instanceof String s && isStructuralSurfaceTag(s)) break;
                if (isSoftKeyWrapper(parent)) {
                    if (parent.getWidth() > 0 && parent.getHeight() > 0) {
                        return parent;
                    }
                    break;
                }
                int pw = parent.getWidth();
                int ph = parent.getHeight();
                if (pw > maxSlotW || ph > maxSlotH) break;
                if (parent instanceof ViewGroup vg && countVisibleChildren(vg) > 3) break;
                if (Math.min(pw, ph) >= minHeaderSlot) {
                    best = parent;
                }
                cur = parent;
            }
            return (isSoftKeyWrapper(best) || best.isClickable() || iconOrPill.isClickable())
                    ? best : null;
        }
        if (!tag.startsWith(".icon.for-access-point-icon")
                && !tag.startsWith(".icon.for-category-key")) {
            return iconOrPill;
        }
        int minSlot = Math.round(24f * density);
        View best = iconOrPill;
        View cur = iconOrPill;
        for (int depth = 0; depth < 3; depth++) {
            if (!(cur.getParent() instanceof View parent)) break;
            if (isAccessPointsBarView(parent)) break;
            Object pTag = parent.getTag();
            if (pTag instanceof String s && isStructuralSurfaceTag(s)) break;
            int pw = parent.getWidth();
            int ph = parent.getHeight();
            if (isSoftKeyWrapper(parent)) {
                if (pw > 0 && ph > 0 && Math.min(pw, ph) >= minSlot) {
                    return parent;
                }
                break;
            }
            if (pw > maxSlotW || ph > maxSlotH) break;
            if (parent instanceof ViewGroup vg && countVisibleChildren(vg) > 3) break;
            if (Math.min(pw, ph) >= minSlot) {
                best = parent;
                if (Math.min(pw, ph) >= Math.round(34f * density)) {
                    break;
                }
            }
            cur = parent;
        }
        return best;
    }

    /** Header keys whose content Gboard swaps between modes; their circle belongs on the key itself. */
    static boolean isHeaderSlot(View view) {
        if (!(view instanceof ViewGroup)) return false;
        String id = GlassVectorIcons.resolveResEntryName(view);
        return "key_pos_header_access_points_menu".equals(id)
                || "key_pos_header_start_extra_key".equals(id)
                || "key_pos_header_end_extra_key".equals(id);
    }

    private static View findHeaderSlot(View view) {
        View cur = view;
        for (int depth = 0; depth < 6 && cur != null; depth++) {
            if (isHeaderSlot(cur)) return cur;
            if (isSoftKeyWrapper(cur)) return null;
            cur = cur.getParent() instanceof View p ? p : null;
        }
        return null;
    }

    /** Remembers the inner frames of a styled header key for {@link #refreshHeaderSlots}. */
    private static void watchHeaderSlotFrames(View content, View slot, SessionState state) {
        View cur = content;
        while (cur != null && cur != slot) {
            if (!(cur instanceof ImageView)) {
                state.headerSlotFrames.add(new WeakReference<>(cur));
            }
            cur = cur.getParent() instanceof View p ? p : null;
        }
    }

    /**
     * Runs before every frame. Gboard may give the inner frames their ripple back, and it animates
     * the key's side margins (some themes also keep them uneven), so the circle has to follow the
     * content instead of the middle of the key.
     */
    private static void refreshHeaderSlots(SessionState state) {
        for (int i = 0, n = state.headerSlotFrames.size(); i < n; i++) {
            View frame = state.headerSlotFrames.get(i).get();
            if (frame == null || !frame.isAttachedToWindow()) continue;
            clearRedundantBackground(frame, state);
            if (frame.getParent() instanceof View slot
                    && slot.getBackground() instanceof GlassKeyDrawable glass) {
                glass.setPillCenterOffsetX(
                        (frame.getLeft() + frame.getRight() - slot.getWidth()) / 2);
            }
        }
    }

    /** A header key that switched to text or chip content must not keep the previous circle. */
    private static void clearUnclaimedHeaderSlots(SessionState state) {
        for (int i = 0, n = state.headerSlots.size(); i < n; i++) {
            View slot = state.headerSlots.get(i).get();
            if (slot != null && !state.claimedPillHosts.containsKey(slot)
                    && slot.getBackground() instanceof GlassKeyDrawable) {
                clearAllBackgroundAndForeground(slot, state);
            }
        }
    }

    /** The toolbar, the header of a panel, or the minimized voice bar with the same kind of keys. */
    private static boolean isHeaderArea(View view) {
        return (view.getTag() instanceof String s && s.contains(".keyboard-header-area"))
                || XiaomiHyperMaterial.isMinimizedBar(view);
    }

    /** Matches standalone clickable leaf buttons added directly into a header host. */
    private static boolean isHeaderAddonButton(View view) {
        return GlassAddons.isAddonButton(view);
    }

    /**
     * Add-on header buttons often use a fixed 44dp height. Landscape and shortened headers are
     * lower than that, which would leave them below the other keys with a slightly larger circle.
     */
    private static void fitHeaderAddonHeight(View button) {
        if (!(button.getParent() instanceof View header)) {
            return;
        }
        ViewGroup.LayoutParams lp = button.getLayoutParams();
        if (lp == null || lp.width <= 0 || lp.height <= 0 || header.getHeight() <= 0) return;
        int height = Math.min(lp.width, header.getHeight());
        if (lp.height == height) return;
        lp.height = height;
        button.setLayoutParams(lp);
        // The layout pass comes after this frame; resize now so the first frame is right too.
        button.setBottom(button.getTop() + height);
    }

    private static boolean isGlassDrawable(Drawable d) {
        return d instanceof GlassKeyDrawable || d instanceof GlassActionKeyDrawable;
    }

    /** Panels have smaller circles than the toolbar; an added button takes the size used there. */
    private static int matchRowPillHeight(View button, int maxH, SessionState state) {
        View host = button;
        while (host != null && !GlassAddons.isHeaderHost(host)) {
            host = host.getParent() instanceof View p ? p : null;
        }
        if (host == null) return maxH;
        int best = maxH;
        for (View pill : state.claimedPillHosts.keySet()) {
            int h = pill.getHeight();
            if (pill != button && h > 0 && (best <= 0 || h < best)
                    && !state.unknownButtons.containsKey(pill)
                    && isDescendantOfDeep(pill, host, 12)) {
                best = h;
            }
        }
        return best;
    }

    private static boolean isAlreadyStyledUnknownChain(View target, SessionState state) {
        if (isGlassDrawable(target.getBackground()) && !state.unknownButtons.containsKey(target)) {
            return true;
        }
        ViewParent p = target.getParent();
        for (int depth = 0; depth < 12 && p instanceof View pv; depth++) {
            if (isGlassDrawable(pv.getBackground())) {
                return true;
            }
            if (GlassAddons.isHeaderHost(pv)) {
                break;
            }
            p = pv.getParent();
        }
        return hasGlassDescendant(target, 0);
    }

    private static boolean hasGlassDescendant(View view, int depth) {
        if (!(view instanceof ViewGroup vg) || depth >= 8) return false;
        for (int i = 0, c = vg.getChildCount(); i < c; i++) {
            View child = vg.getChildAt(i);
            if (isGlassDrawable(child.getBackground())) {
                return true;
            }
            if (hasGlassDescendant(child, depth + 1)) {
                return true;
            }
        }
        return false;
    }

    private static void restoreUnclaimedUnknownButtons(SessionState state) {
        if (state.unknownButtons.isEmpty()) return;
        Iterator<Map.Entry<View, Boolean>> it = state.unknownButtons.entrySet().iterator();
        while (it.hasNext()) {
            View v = it.next().getKey();
            if (v == null) {
                it.remove();
                continue;
            }
            if (state.claimedPillHosts.containsKey(v)) continue;
            try {
                Drawable cur = v.getBackground();
                if (cur instanceof GlassKeyDrawable gl
                        && gl.getRole() == GlassKeyDrawable.ROLE_CIRCLE_PILL) {
                    Drawable orig = state.replacedBackgrounds.remove(v);
                    swapKeyBackground(v, gl.getOriginal() != null ? gl.getOriginal() : orig);
                    if (state.replacedForegrounds.containsKey(v)) {
                        v.setForeground(state.replacedForegrounds.remove(v));
                    }
                    if (state.originalBackgroundTints.containsKey(v)) {
                        v.setBackgroundTintList(state.originalBackgroundTints.remove(v));
                    }
                }
            } catch (Throwable ignored) { }
            it.remove();
        }
    }

    private static void updateCoveredHeaderBases(SessionState state) {
        refreshCoveredHeaderBases(state);
        for (int i = 0, n = state.foreignBars.size(); i < n; i++) {
            View bar = state.foreignBars.get(i).get();
            if (bar instanceof BarOverlay) continue; // hides what it covers by itself
            if (!GlassAddons.isForeignBarCoveringHost(bar)) continue;
            if (!(bar.getParent() instanceof ViewGroup host)) continue;
            for (int c = 0, count = host.getChildCount(); c < count; c++) {
                View base = host.getChildAt(c);
                if (base != bar && !GlassAddons.isForeignBar(base)) {
                    hideCoveredHeaderBase(bar, base, state);
                }
            }
        }
    }

    private static void hideCoveredHeaderBase(View bar, View base, SessionState state) {
        List<CoveredHeader> list = state.coveredHeaders;
        for (int i = 0, n = list.size(); i < n; i++) {
            CoveredHeader entry = list.get(i);
            if (entry.base.get() == base) {
                if (entry.bar.get() != bar) {
                    list.set(i, new CoveredHeader(bar, base, entry.origAlpha));
                }
                if (base.getAlpha() != 0f) {
                    base.setAlpha(0f);
                }
                return;
            }
        }
        float origAlpha = base.getAlpha();
        list.add(new CoveredHeader(bar, base, origAlpha));
        if (origAlpha != 0f) {
            base.setAlpha(0f);
        }
    }

    private static void refreshCoveredHeaderBases(SessionState state) {
        List<CoveredHeader> list = state.coveredHeaders;
        if (list.isEmpty()) return;
        for (int i = list.size() - 1; i >= 0; i--) {
            CoveredHeader entry = list.get(i);
            View bar = entry.bar.get();
            if (!GlassAddons.isForeignBarCoveringHost(bar)) {
                View base = entry.base.get();
                if (base != null) {
                    try {
                        base.setAlpha(entry.origAlpha);
                    } catch (Throwable ignored) { }
                }
                list.remove(i);
            }
        }
    }

    private static void restoreCoveredHeaderBases(SessionState state) {
        List<CoveredHeader> list = state.coveredHeaders;
        if (list.isEmpty()) return;
        for (int i = list.size() - 1; i >= 0; i--) {
            View base = list.get(i).base.get();
            if (base != null) {
                try {
                    base.setAlpha(list.get(i).origAlpha);
                } catch (Throwable ignored) { }
            }
        }
        list.clear();
    }

    private static boolean isAlreadyClaimedPillChain(View candidate, Map<View, Boolean> claimed) {
        if (claimed.containsKey(candidate)) return true;
        ViewParent p = candidate.getParent();
        for (int i = 0; i < 4 && p instanceof View pv; i++) {
            if (claimed.containsKey(pv)) return true;
            p = pv.getParent();
        }
        for (View existing : claimed.keySet()) {
            if (isDescendantOf(existing, candidate)) return true;
        }
        return false;
    }

    /**
     * The crossed-out mic of password and number fields gets its circle on the key itself, the normal
     * mic on a frame inside that key. Drops the circle left on the key, or both show and look brighter.
     */
    private static void releaseOuterPill(View pillTarget, SessionState state) {
        View cur = pillTarget;
        for (int depth = 0; depth < 4 && !isSoftKeyWrapper(cur); depth++) {
            if (!(cur.getParent() instanceof View parent)) return;
            cur = parent;
            if (cur.getBackground() instanceof GlassKeyDrawable old
                    && old.getRole() == GlassKeyDrawable.ROLE_CIRCLE_PILL) {
                Drawable saved = state.replacedBackgrounds.remove(cur);
                swapKeyBackground(cur, old.getOriginal() != null ? old.getOriginal() : saved);
            }
        }
    }

    private static void clearToolbarNestedDrawables(
            View pillTarget, View sourceView, String sourceTag, SessionState state) {
        clearRedundantForeground(pillTarget, state);
        if (pillTarget == sourceView
                && sourceTag.startsWith(".background-icon.for-mic")
                && pillTarget.getParent() instanceof ViewGroup parent
                && !(parent.getTag() instanceof String ps && isStructuralSurfaceTag(ps))) {
            clearAllBackgroundAndForeground(parent, state);
            for (int i = 0, c = parent.getChildCount(); i < c; i++) {
                View sib = parent.getChildAt(i);
                if (sib == pillTarget) continue;
                Object st = sib.getTag();
                if (st instanceof String s && s.contains(".item-ripple")) {
                    clearAllBackgroundAndForeground(sib, state);
                }
            }
        }
        if (pillTarget instanceof ViewGroup vg) {
            clearChildContainerDrawables(vg, state);
        }
        if (pillTarget.getParent() instanceof View parent
                && parent.getClass().getName().endsWith(".AccessPointsBarItemSoftKeyView")) {
            clearAllBackgroundAndForeground(parent, state);
        }
    }

    private static void clearChildContainerDrawables(ViewGroup group, SessionState state) {
        for (int i = 0, c = group.getChildCount(); i < c; i++) {
            View child = group.getChildAt(i);
            Object rawTag = child.getTag();
            String tag = rawTag instanceof String s ? s : "";
            if (tag.contains(".for-voice-animation") || tag.contains(".for-voice-ring")) {
                continue;
            }
            clearAllBackgroundAndForeground(child, state);
            if (child instanceof ViewGroup sub) {
                clearChildContainerDrawables(sub, state);
            }
        }
    }

    private static void clearAllBackgroundAndForegroundForChildren(View root, SessionState state) {
        if (!(root instanceof ViewGroup vg)) return;
        for (int i = 0, c = vg.getChildCount(); i < c; i++) {
            View child = vg.getChildAt(i);
            clearAllBackgroundAndForeground(child, state);
            if (child instanceof ViewGroup sub) {
                clearAllBackgroundAndForegroundForChildren(sub, state);
            }
        }
    }

    private static void clearAllBackgroundAndForeground(View v, SessionState state) {
        Drawable bg = v.getBackground();
        if (bg != null && !(bg instanceof ColorDrawable cd && cd.getColor() == Color.TRANSPARENT)) {
            if (bg instanceof GlassKeyDrawable glass) {
                if (!state.replacedBackgrounds.containsKey(v)) {
                    state.replacedBackgrounds.put(v, glass.getOriginal());
                }
            } else if (!state.replacedBackgrounds.containsKey(v)) {
                state.replacedBackgrounds.put(v, bg);
            }
            swapKeyBackground(v, new ColorDrawable(Color.TRANSPARENT));
        }
        clearRedundantForeground(v, state);
    }

    /**
     * Changes the background of a key and nothing else. Android also takes the padding from the
     * background, at once or when the key comes back on the screen. The space and Enter keys would
     * lose the side padding Gboard gives them, and their glass would get wider.
     */
    private static void swapKeyBackground(View v, Drawable background) {
        boolean padded = hasPadding(v.getBackground()) || hasPadding(background);
        int left = v.getPaddingLeft();
        int top = v.getPaddingTop();
        int right = v.getPaddingRight();
        int bottom = v.getPaddingBottom();
        v.setBackground(background);
        if (padded) v.setPadding(left, top, right, bottom);
    }

    private static boolean hasPadding(Drawable d) {
        return d != null && d.getPadding(new Rect());
    }

    private static void clearRedundantBackground(View v, SessionState state) {
        Drawable bg = v.getBackground();
        if (bg == null) return;
        if (bg instanceof GlassKeyDrawable || bg instanceof GlassActionKeyDrawable) return;
        if (bg instanceof ColorDrawable cd && cd.getColor() == Color.TRANSPARENT) return;
        if (!state.replacedBackgrounds.containsKey(v)) {
            state.replacedBackgrounds.put(v, bg);
        }
        swapKeyBackground(v, new ColorDrawable(Color.TRANSPARENT));
    }

    private static void clearRedundantForeground(View v, SessionState state) {
        Drawable fg = v.getForeground();
        if (fg == null) return;
        if (!state.replacedForegrounds.containsKey(v)) {
            state.replacedForegrounds.put(v, fg);
        }
        v.setForeground(null);
    }

    private static void clearBackgroundTint(View view, SessionState state) {
        ColorStateList tint = view.getBackgroundTintList();
        if (tint != null) {
            if (!state.originalBackgroundTints.containsKey(view)) {
                state.originalBackgroundTints.put(view, tint);
            }
            view.setBackgroundTintList(null);
        }
    }

    private static void makeExtraPanelSurfaceTransparent(View v, SessionState state) {
        clearBackgroundTint(v, state);
        Drawable bg = v.getBackground();
        if (bg == null) return;
        if (bg instanceof ColorDrawable cd && cd.getColor() == Color.TRANSPARENT) return;
        if (!state.originalSurfaceBackgrounds.containsKey(v)) {
            state.originalSurfaceBackgrounds.put(v, bg);
        }
        v.setBackgroundColor(Color.TRANSPARENT);
    }

    private static void tintSelectableTabContent(
            View root, int activeColor, int inactiveColor, SessionState state) {
        ColorStateList csl = state.cachedTabCsl;
        if (csl == null || state.cachedTabActiveColor != activeColor
                || state.cachedTabInactiveColor != inactiveColor) {
            csl = new ColorStateList(
                    new int[][]{
                            new int[]{android.R.attr.state_selected},
                            new int[]{android.R.attr.state_activated},
                            new int[]{}
                    },
                    new int[]{activeColor, activeColor, inactiveColor}
            );
            state.cachedTabCsl = csl;
            state.cachedTabActiveColor = activeColor;
            state.cachedTabInactiveColor = inactiveColor;
        }
        applySelectableTintRecursive(root, csl, state);
    }

    private static void applySelectableTintRecursive(View v, ColorStateList csl, SessionState state) {
        if (v instanceof ImageView iv) {
            if (!GlassVectorIcons.isCustomIcon(iv.getDrawable())) {
                if (!state.tabImageTints.containsKey(iv)) {
                    state.tabImageTints.put(iv, iv.getImageTintList());
                }
                if (iv.getImageTintList() != csl) {
                    iv.setImageTintList(csl);
                }
            }
        } else if (v instanceof TextView tv) {
            if (!state.tabTextColors.containsKey(tv)) {
                state.tabTextColors.put(tv, tv.getTextColors());
            }
            if (tv.getTextColors() != csl) {
                tv.setTextColor(csl);
            }
        }
        if (v instanceof ViewGroup vg) {
            for (int i = 0, c = vg.getChildCount(); i < c; i++) {
                applySelectableTintRecursive(vg.getChildAt(i), csl, state);
            }
        }
    }

    /**
     * Gboard colors an active header icon (the Rambler check mark, an open toolbar shortcut) for
     * the filled accent circle behind it. That circle is glass here, so the active color would
     * leave a dark glyph on dark glass, or a white one on light glass. Only the active color changes.
     */
    private static void retintActiveHeaderIcons(
            View view, int iconColor, SessionState state, int depth) {
        if (view == null || depth > 6) return;
        if (view instanceof ImageView img) {
            if (!(img.getTag() instanceof String tag)
                    || (!tag.startsWith(".icon.for-header-icon")
                            && !tag.startsWith(".icon.for-access-point-icon"))
                    || GlassVectorIcons.isCustomIcon(img.getDrawable())) {
                return;
            }
            ColorStateList current = img.getImageTintList();
            ColorStateList[] saved = state.activeHeaderTints.get(img);
            ColorStateList stock = saved != null && saved[1] == current ? saved[0] : current;
            if (stock == null || !stock.isStateful()) return;
            int normal = stock.getColorForState(STATE_ENABLED, stock.getDefaultColor());
            int active = stock.getColorForState(STATE_ENABLED_ACTIVATED, normal);
            if (Math.abs(Color.luminance(active) - Color.luminance(iconColor)) < 0.35f) return;
            if (stock != current && current.getColorForState(
                    STATE_ENABLED_ACTIVATED, normal) == iconColor) {
                return;
            }
            ColorStateList glassTint = new ColorStateList(
                    ACTIVE_ICON_STATES, new int[]{iconColor, normal});
            state.activeHeaderTints.put(img, new ColorStateList[]{stock, glassTint});
            img.setImageTintList(glassTint);
        } else if (view instanceof ViewGroup vg) {
            for (int i = 0, c = vg.getChildCount(); i < c; i++) {
                retintActiveHeaderIcons(vg.getChildAt(i), iconColor, state, depth + 1);
            }
        }
    }

    /** The tint Gboard gave this icon, even while the active color is replaced for glass. */
    private static ColorStateList stockImageTint(ImageView img, SessionState state) {
        ColorStateList current = img.getImageTintList();
        ColorStateList[] saved = state.activeHeaderTints.remove(img);
        return saved != null && saved[1] == current ? saved[0] : current;
    }

    private static void restoreActiveHeaderTints(SessionState state) {
        for (Map.Entry<ImageView, ColorStateList[]> e : state.activeHeaderTints.entrySet()) {
            try {
                ImageView iv = e.getKey();
                ColorStateList[] saved = e.getValue();
                if (iv != null && iv.getImageTintList() == saved[1]) {
                    iv.setImageTintList(saved[0]);
                }
            } catch (Throwable ignored) { }
        }
        state.activeHeaderTints.clear();
    }

    /** Gboard picks the hint color for its own, darker box; on glass it would be hard to read. */
    private static void colorHints(View view, int color, SessionState state) {
        if (view instanceof TextView tv) {
            if (tv.getHint() == null || tv.getCurrentHintTextColor() == color) return;
            if (!state.hintTextColors.containsKey(tv)) {
                state.hintTextColors.put(tv, tv.getHintTextColors());
            }
            tv.setHintTextColor(color);
        } else if (view instanceof ViewGroup group) {
            for (int i = 0, c = group.getChildCount(); i < c; i++) {
                colorHints(group.getChildAt(i), color, state);
            }
        }
    }

    private static void restoreHints(SessionState state) {
        for (Map.Entry<TextView, ColorStateList> e : state.hintTextColors.entrySet()) {
            TextView tv = e.getKey();
            if (tv != null) tv.setHintTextColor(e.getValue());
        }
        state.hintTextColors.clear();
    }

    // ---- Utility & Tree Helpers ----

    private static View resolveSoftKeyOwner(View view) {
        if (isSoftKeyWrapper(view)) return view;
        View cur = view;
        for (int depth = 0; depth < 2 && cur != null; depth++) {
            if (cur.getParent() instanceof View parent) {
                if (isSoftKeyWrapper(parent)) return parent;
                cur = parent;
            } else {
                break;
            }
        }
        return view;
    }

    private static boolean isSoftKeyWrapper(View view) {
        String name = view.getClass().getName();
        return name.endsWith(".SoftKeyView")
                || name.endsWith(".EnterSoftKeyView")
                || name.endsWith(".ShadowedSoftKeyView")
                || name.endsWith(".SplittableSoftKeyView")
                || name.endsWith(".AccessPointsBarItemSoftKeyView");
    }

    private static boolean hasKeyDescendant(List<TaggedTarget> list, int fromIndex) {
        int mask = KIND_LETTER_KEY | KIND_MODIFIER_KEY | KIND_SPACE_KEY
                | KIND_ACTION_KEY | KIND_CIRCLE_PILL | KIND_CHIP
                | KIND_SELECTABLE_CIRCLE | KIND_EXPRESSION_TAB;
        for (int i = fromIndex, n = list.size(); i < n; i++) {
            if ((list.get(i).kind & mask) != 0) return true;
        }
        return false;
    }

    private static boolean isStructuralSurfaceTag(String tag) {
        return tag.contains(".keyboard-header-area")
                || tag.contains(".keyboard-body-area")
                || tag.startsWith(".candidates-area")
                || tag.startsWith(".navbar")
                || isExtraPanelSurfaceTag(tag);
    }

    private static boolean hasToken(String tag, String token) {
        return tag.equals(token) || tag.endsWith(token) || tag.contains(token + ".");
    }

    private static int countVisibleChildren(ViewGroup group) {
        int visible = 0;
        for (int i = 0, c = group.getChildCount(); i < c; i++) {
            if (group.getChildAt(i).getVisibility() == View.VISIBLE) visible++;
        }
        return visible;
    }

    private static boolean detectLettersUppercase(SessionState state) {
        for (int i = 0, n = state.targets.size(); i < n; i++) {
            TaggedTarget t = state.targets.get(i);
            if (t.kind != KIND_LETTER_KEY) continue;
            View v = t.view.get();
            if (v == null || !v.isAttachedToWindow()) continue;
            TextView tv = findFirstPrimaryLetterTextView(resolveSoftKeyOwner(v));
            if (tv != null) {
                state.letterCaseCanary = new WeakReference<>(tv);
                return isTextViewUppercase(tv);
            }
        }
        return false;
    }

    private static TextView findFirstPrimaryLetterTextView(View view) {
        if (view == null || view.getVisibility() != View.VISIBLE) return null;
        if (view instanceof TextView tv) {
            Object rawTag = tv.getTag();
            String tag = rawTag instanceof String s ? s : "";
            if (!tag.contains(".label.secondary") && !tag.contains("sub_label")) {
                CharSequence cs = tv.getText();
                if (cs != null && cs.length() == 1 && Character.isLetter(cs.charAt(0))) {
                    return tv;
                }
            }
            return null;
        }
        if (view instanceof ViewGroup vg) {
            for (int i = 0, c = vg.getChildCount(); i < c; i++) {
                TextView found = findFirstPrimaryLetterTextView(vg.getChildAt(i));
                if (found != null) return found;
            }
        }
        return null;
    }

    private static boolean isTextViewUppercase(TextView tv) {
        CharSequence cs = tv.getText();
        return cs != null && cs.length() > 0 && Character.isUpperCase(cs.charAt(0));
    }

    private static CharSequence resolveRawDescription(View view) {
        View cur = view;
        for (int depth = 0; depth < 3 && cur != null; depth++) {
            CharSequence cd = cur.getContentDescription();
            if (cd != null && cd.length() > 0) {
                return cd;
            }
            if (cur.getParent() instanceof View parent) {
                cur = parent;
            } else {
                break;
            }
        }
        return null;
    }

    private static boolean isBackgroundOrBorderImageView(
            ImageView img, boolean isKeyBgTarget, String tag, boolean isSpaceBar) {
        Drawable d = img.getDrawable();
        if (d == null || d instanceof GlassActionKeyDrawable || d instanceof GlassKeyDrawable) {
            return true;
        }
        if (tag.contains(".background-icon") || tag.contains(".space_bar") || tag.contains(".keytop")
                || tag.contains(".for-voice-animation") || tag.contains(".for-voice-ring")) {
            return true;
        }
        if (isKeyBgTarget && !tag.contains(".icon")) {
            return true;
        }
        if (isSpaceBar && img.getHeight() > 0 && img.getWidth() > img.getHeight() * 1.6f) {
            return true;
        }
        return false;
    }

    private static boolean isDescendantOf(View child, View possibleAncestor) {
        return isDescendantOfDeep(child, possibleAncestor, 4);
    }

    private static boolean isDescendantOfDeep(View child, View possibleAncestor, int maxDepth) {
        if (child == null || possibleAncestor == null) return false;
        ViewParent p = child.getParent();
        for (int depth = 0; depth < maxDepth && p != null; depth++) {
            if (p == possibleAncestor) return true;
            p = p.getParent();
        }
        return false;
    }

    private static boolean isAccessPointsBarView(View view) {
        return view != null && view.getClass().getName().endsWith(".AccessPointsBar");
    }

    private static boolean isInsideAccessPointsBar(View view) {
        ViewParent p = view != null ? view.getParent() : null;
        for (int depth = 0; depth < 4 && p instanceof View pv; depth++) {
            if (isAccessPointsBarView(pv)) return true;
            p = pv.getParent();
        }
        return false;
    }

    private static boolean hasUnstyledVisibleAccessPointItem(ViewGroup group, int depth) {
        if (group == null || depth > 2) return false;
        for (int i = 0, c = group.getChildCount(); i < c; i++) {
            View ch = group.getChildAt(i);
            if (ch.getVisibility() != View.VISIBLE || ch.getWidth() <= 0 || ch.getHeight() <= 0) {
                continue;
            }
            if (ch.getClass().getName().endsWith(".AccessPointsBarItemSoftKeyView")
                    || isSoftKeyWrapper(ch)) {
                if (!(ch.getBackground() instanceof GlassKeyDrawable) && GlassAddons.hasGraphic(ch)) {
                    return true;
                }
            } else if (ch instanceof ViewGroup sub) {
                if (hasUnstyledVisibleAccessPointItem(sub, depth + 1)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean hasVisibleIconDrawable(View view) {
        return hasVisibleIconDrawable(view, 0);
    }

    private static boolean hasVisibleIconDrawable(View view, int depth) {
        if (view == null || depth > 4 || view.getVisibility() != View.VISIBLE) return false;
        if (view instanceof ImageView iv) {
            Drawable d = iv.getDrawable();
            if (d == null || d instanceof GlassKeyDrawable || d instanceof GlassActionKeyDrawable) {
                return false;
            }
            Object raw = iv.getTag();
            String tag = raw instanceof String s ? s : "";
            return !tag.contains(".background-icon")
                    && !tag.contains(".for-voice-animation")
                    && !tag.contains(".for-voice-ring")
                    && !tag.contains(".divider");
        }
        if (view instanceof ViewGroup vg) {
            for (int i = 0, c = vg.getChildCount(); i < c; i++) {
                if (hasVisibleIconDrawable(vg.getChildAt(i), depth + 1)) return true;
            }
        }
        return false;
    }

    private static boolean hasVisibleNonEmptyText(View view) {
        return hasVisibleNonEmptyText(view, 0);
    }

    private static boolean hasVisibleNonEmptyText(View view, int depth) {
        if (view == null || depth > 4 || view.getVisibility() != View.VISIBLE) return false;
        if (view instanceof TextView tv) {
            CharSequence txt = tv.getText();
            return txt != null && txt.length() > 0 && tv.getAlpha() > 0.05f;
        }
        if (view instanceof ViewGroup vg) {
            for (int i = 0, c = vg.getChildCount(); i < c; i++) {
                if (hasVisibleNonEmptyText(vg.getChildAt(i), depth + 1)) return true;
            }
        }
        return false;
    }

    /**
     * Narrow detector for Gboard Rambler voice dictation's standalone X (clear/dismiss) button next
     * to the left collapse chevrons (typically {@code key_pos_header_start_extra_key} or a sibling
     * icon-only header SoftKeyView inside {@code .keyboard-header-area}).
     */
    private static boolean isRamblerOrHeaderExtraIconButton(
            View view, String strTag, View keyboardRoot) {
        if (view == null || view.getVisibility() != View.VISIBLE) return false;
        if (strTag != null && (isStructuralSurfaceTag(strTag)
                || hasToken(strTag, ".for-candidate-key")
                || strTag.contains(".divider")
                || strTag.contains(".for-mic-protection")
                || strTag.contains(".for-voice-animation")
                || strTag.contains(".for-voice-ring"))) {
            return false;
        }
        boolean isSoftKey = isSoftKeyWrapper(view);
        String resEntry = GlassVectorIcons.resolveResEntryName(view);
        boolean isHeaderExtraId = false;
        if (resEntry != null) {
            String lowerId = resEntry.toLowerCase(Locale.ROOT);
            isHeaderExtraId = lowerId.equals("key_pos_header_start_extra_key")
                    || lowerId.equals("key_pos_header_end_extra_key")
                    || (lowerId.startsWith("key_pos_header_")
                            && (lowerId.contains("extra")
                                    || lowerId.contains("close")
                                    || lowerId.contains("clear")
                                    || lowerId.contains("cancel")
                                    || lowerId.contains("dismiss")));
        }
        if (!isHeaderExtraId && !isSoftKey && !(view instanceof ImageView && view.isClickable())) {
            return false;
        }
        if (!hasVisibleIconDrawable(view) || hasVisibleNonEmptyText(view)) {
            return false;
        }
        float density = view.getResources().getDisplayMetrics().density;
        int maxBtnW = Math.round(120f * density);
        int maxBtnH = Math.round(76f * density);
        int w = view.getWidth();
        int h = view.getHeight();
        if (w <= 0 || h <= 0 || w > maxBtnW || h > maxBtnH) {
            return false;
        }
        if (isHeaderExtraId) {
            return true;
        }
        if (hasCloseOrClearHint(view, resEntry)) {
            return true;
        }
        return isSoftKey && GlassVectorIcons.isVoiceDictationActiveInHeader(view, keyboardRoot);
    }

    private static boolean hasCloseOrClearHint(View view, String resEntry) {
        if (resEntry != null) {
            String lowerId = resEntry.toLowerCase(Locale.ROOT);
            if (lowerId.contains("close") || lowerId.contains("clear")
                    || lowerId.contains("cancel") || lowerId.contains("dismiss")) {
                return true;
            }
        }
        CharSequence rawDesc = resolveRawDescription(view);
        if (rawDesc != null && rawDesc.length() > 0) {
            String desc = rawDesc.toString().toLowerCase(Locale.ROOT).replace("\u0307", "");
            return desc.contains("close") || desc.contains("clear")
                    || desc.contains("cancel") || desc.contains("dismiss")
                    || desc.contains("kapat") || desc.contains("temizle") || desc.contains("iptal")
                    || desc.contains("закрыть") || desc.contains("очист")
                    || desc.contains("cerrar") || desc.contains("borrar")
                    || desc.contains("关闭") || desc.contains("清除");
        }
        return false;
    }

    /** Safely inspects visual inset padding without ever calling {@code setAlpha()} on keytop drawables. */
    private static Rect extractVisualInset(Drawable drawable, int role, float density) {
        Rect out = new Rect();
        Drawable cur = drawable;
        for (int depth = 0; depth < 8 && cur != null; depth++) {
            if (cur instanceof InsetDrawable inset) {
                Drawable inner = inset.getDrawable();
                Rect pad = new Rect();
                if (inset.getPadding(pad)) {
                    Rect innerPad = new Rect();
                    if (inner != null && inner.getPadding(innerPad)) {
                        out.left += Math.max(0, pad.left - innerPad.left);
                        out.top += Math.max(0, pad.top - innerPad.top);
                        out.right += Math.max(0, pad.right - innerPad.right);
                        out.bottom += Math.max(0, pad.bottom - innerPad.bottom);
                    } else {
                        out.left += pad.left;
                        out.top += pad.top;
                        out.right += pad.right;
                        out.bottom += pad.bottom;
                    }
                }
                cur = inner;
            } else if (cur instanceof StateListDrawable sld) {
                cur = sld.getCurrent();
            } else if (cur instanceof RippleDrawable ripple) {
                Drawable bg = ripple.findDrawableByLayerId(android.R.id.background);
                if (bg == null || bg == cur) break;
                cur = bg;
            } else if (cur instanceof DrawableWrapper wrapper) {
                cur = wrapper.getDrawable();
            } else {
                break;
            }
        }
        if (role == GlassKeyDrawable.ROLE_CIRCLE_PILL && out.isEmpty()) {
            int p = Math.round(0.5f * density);
            out.set(p, p, p, p);
        }
        return out;
    }

    private static View findKeyboardRoot(View scope) {
        View docked = findVisibleByTag(scope, DOCKED_ROOT_TAG);
        if (docked != null) return docked;
        View floating = findVisibleByTag(scope, FLOATING_ROOT_TAG);
        if (floating != null) return floating;
        // The floating keyboard and minimized voice pill sit outside the input view, in the same window.
        View windowRoot = scope.getRootView();
        floating = findVisibleByTag(windowRoot, FLOATING_ROOT_TAG);
        if (floating != null) return floating;
        return findVisibleMinimizedBar(windowRoot, 0);
    }

    private static View findVisibleMinimizedBar(View view, int depth) {
        if (view == null || depth > 20 || view.getVisibility() != View.VISIBLE) return null;
        if (XiaomiHyperMaterial.isMinimizedBar(view) && view.isShown()) {
            return view;
        }
        if (view instanceof ViewGroup group) {
            for (int i = 0, c = group.getChildCount(); i < c; i++) {
                View match = findVisibleMinimizedBar(group.getChildAt(i), depth + 1);
                if (match != null) return match;
            }
        }
        return null;
    }

    /** True while only Gboard's small voice bar is on the screen. */
    public static boolean isMinimizedBarVisible(View windowRoot) {
        return findVisibleMinimizedBar(windowRoot, 0) != null;
    }

    /** True while the keyboard sits at the bottom of the screen; false while it floats. */
    public static boolean isDockedKeyboardVisible(View scope) {
        return findVisibleByTag(scope, DOCKED_ROOT_TAG) != null;
    }

    private static View findVisibleByTag(View view, String expectedTag) {
        if (view == null || view.getVisibility() != View.VISIBLE) return null;
        if (expectedTag.equals(view.getTag())
                && view.isShown()
                && view.getWidth() > 0 && view.getHeight() > 0) {
            return view;
        }
        if (view instanceof ViewGroup group) {
            for (int i = 0, c = group.getChildCount(); i < c; i++) {
                View match = findVisibleByTag(group.getChildAt(i), expectedTag);
                if (match != null) return match;
            }
        }
        return null;
    }

    private static Window resolveWindowFromIme(InputMethodService ims) {
        if (ims == null) return null;
        try {
            Dialog dlg = ims.getWindow();
            return dlg != null ? dlg.getWindow() : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static boolean isWindowExcluded(Window win) {
        if (!sHasExcludedWindows || win == null) return false;
        synchronized (EXCLUDED_WINDOWS) {
            return Boolean.TRUE.equals(EXCLUDED_WINDOWS.get(win));
        }
    }

    private static boolean isViewInExcludedWindow(View view) {
        if (!sHasExcludedWindows || view == null) return false;
        Window resolved = resolveWindow(view);
        View rootView = view.getRootView();
        synchronized (EXCLUDED_WINDOWS) {
            if (resolved != null && Boolean.TRUE.equals(EXCLUDED_WINDOWS.get(resolved))) {
                return true;
            }
            if (rootView != null) {
                for (Window w : EXCLUDED_WINDOWS.keySet()) {
                    if (w == null) continue;
                    try {
                        if (w.getDecorView() == rootView) return true;
                    } catch (Throwable ignored) { }
                }
            }
        }
        return false;
    }

    private static boolean matchesWindow(View view, Window win, View decor) {
        if (view == null || win == null) return false;
        try {
            if (decor != null && view.getRootView() == decor) return true;
        } catch (Throwable ignored) { }
        return resolveWindow(view) == win;
    }

    private static Window resolveWindow(View view) {
        InputMethodService activeIme = sActiveImeRef != null ? sActiveImeRef.get() : null;
        if (activeIme != null) {
            try {
                Dialog dlg = activeIme.getWindow();
                if (dlg != null && dlg.getWindow() != null) return dlg.getWindow();
            } catch (Throwable ignored) { }
        }
        if (view == null) return null;
        try {
            Context ctx = view.getContext();
            while (ctx instanceof ContextWrapper wrapper && ctx != wrapper.getBaseContext()) {
                if (ctx instanceof InputMethodService ims) {
                    Dialog dialog = ims.getWindow();
                    return dialog != null ? dialog.getWindow() : null;
                }
                ctx = wrapper.getBaseContext();
            }
            if (ctx instanceof InputMethodService ims) {
                Dialog dialog = ims.getWindow();
                return dialog != null ? dialog.getWindow() : null;
            }
        } catch (Throwable ignored) { }
        return null;
    }

    // ---- Hide Grace & Clean Restoration ----

    private static void scheduleHideGrace(View inputView, SessionState state) {
        state.hiding = true;
        cancelPendingCleanup(state);
        float scale = 1f;
        try {
            scale = ValueAnimator.getDurationScale();
        } catch (Throwable ignored) { }
        long delay = scale <= 0f ? 0L : Math.round(HIDE_GRACE_MS * scale);
        WeakReference<SessionState> stateRef = new WeakReference<>(state);
        Runnable cleanup = () -> {
            SessionState st = stateRef.get();
            if (st == null) return;
            st.hideCleanup = null;
            if (st.hiding) {
                detachPreDraw(st);
            }
        };
        state.hideCleanup = cleanup;
        if (delay <= 0L || inputView == null) {
            cleanup.run();
        } else {
            inputView.postDelayed(cleanup, delay);
        }
    }

    private static void cancelPendingCleanup(SessionState state) {
        View iv = state.observedInputView != null ? state.observedInputView.get() : null;
        if (state.hideCleanup != null && iv != null) {
            iv.removeCallbacks(state.hideCleanup);
        }
        state.hideCleanup = null;
    }

    private static void detachPreDraw(SessionState state) {
        ViewTreeObserver vto = state.vtoRef != null ? state.vtoRef.get() : null;
        if (vto != null) {
            try {
                if (vto.isAlive()) {
                    if (state.preDrawListener != null) {
                        vto.removeOnPreDrawListener(state.preDrawListener);
                    }
                    if (state.globalLayoutListener != null) {
                        vto.removeOnGlobalLayoutListener(state.globalLayoutListener);
                    }
                }
            } catch (Throwable ignored) { }
        }
        View iv = state.observedInputView != null ? state.observedInputView.get() : null;
        if (iv != null) {
            try {
                ViewTreeObserver live = iv.getViewTreeObserver();
                if (live != null && live.isAlive()) {
                    if (state.preDrawListener != null) {
                        live.removeOnPreDrawListener(state.preDrawListener);
                    }
                    if (state.globalLayoutListener != null) {
                        live.removeOnGlobalLayoutListener(state.globalLayoutListener);
                    }
                }
            } catch (Throwable ignored) { }
        }
        state.vtoRef = null;
        state.preDrawListener = null;
        state.globalLayoutListener = null;
    }

    private static void restoreRootTopPadding(SessionState state) {
        restoreHeaderStrip(state);
        if (state.originalTopPaddings.isEmpty()) return;
        for (Map.Entry<View, Integer> e : state.originalTopPaddings.entrySet()) {
            try {
                View v = e.getKey();
                Integer top = e.getValue();
                if (v != null && top != null && v.getPaddingTop() != top) {
                    v.setPadding(v.getPaddingLeft(), top, v.getPaddingRight(), v.getPaddingBottom());
                }
            } catch (Throwable ignored) { }
        }
        state.originalTopPaddings.clear();
    }

    private static void restoreExtraPanelSurfaces(SessionState state) {
        if (state.originalSurfaceBackgrounds.isEmpty()) return;
        for (Map.Entry<View, Drawable> e : state.originalSurfaceBackgrounds.entrySet()) {
            try {
                View v = e.getKey();
                if (v != null) {
                    v.setBackground(e.getValue());
                    if (state.originalBackgroundTints.containsKey(v)) {
                        v.setBackgroundTintList(state.originalBackgroundTints.remove(v));
                    }
                }
            } catch (Throwable ignored) { }
        }
        state.originalSurfaceBackgrounds.clear();
    }

    private static boolean isActionProtectedView(View v, SessionState state) {
        if (v == null) return false;
        if (Boolean.TRUE.equals(state.actionManagedViews.get(v))) {
            Drawable bg = v.getBackground();
            if (bg instanceof GlassActionKeyDrawable) return true;
            if (v instanceof ImageView iv && iv.getDrawable() instanceof GlassActionKeyDrawable) return true;
        }
        if (v.getBackground() instanceof GlassActionKeyDrawable) return true;
        return v instanceof ImageView iv && iv.getDrawable() instanceof GlassActionKeyDrawable;
    }

    private static void restoreKeyAndSurfaceVisuals(SessionState state) {
        restoreActiveHeaderTints(state);
        restoreHints(state);
        clearPanelContourOverlay(state);
        restoreRootTopPadding(state);

        Iterator<Map.Entry<View, Drawable>> bgIt = state.replacedBackgrounds.entrySet().iterator();
        while (bgIt.hasNext()) {
            Map.Entry<View, Drawable> e = bgIt.next();
            try {
                View v = e.getKey();
                if (v == null) {
                    bgIt.remove();
                } else if (!isActionProtectedView(v, state)) {
                    Drawable cur = v.getBackground();
                    Drawable restore = (cur instanceof GlassKeyDrawable gl && gl.getOriginal() != null)
                            ? gl.getOriginal() : e.getValue();
                    swapKeyBackground(v, restore);
                    bgIt.remove();
                }
            } catch (Throwable ignored) {
                bgIt.remove();
            }
        }

        Iterator<Map.Entry<View, Drawable>> fgIt = state.replacedForegrounds.entrySet().iterator();
        while (fgIt.hasNext()) {
            Map.Entry<View, Drawable> e = fgIt.next();
            try {
                View v = e.getKey();
                if (v == null) {
                    fgIt.remove();
                } else if (!isActionProtectedView(v, state)) {
                    v.setForeground(e.getValue());
                    fgIt.remove();
                }
            } catch (Throwable ignored) {
                fgIt.remove();
            }
        }

        Iterator<Map.Entry<ImageView, Drawable>> imgIt = state.replacedImageDrawables.entrySet().iterator();
        while (imgIt.hasNext()) {
            Map.Entry<ImageView, Drawable> e = imgIt.next();
            try {
                ImageView iv = e.getKey();
                if (iv == null) {
                    imgIt.remove();
                } else if (!isActionProtectedView(iv, state)) {
                    Drawable cur = iv.getDrawable();
                    Drawable restore = (cur instanceof GlassKeyDrawable gl && gl.getOriginal() != null)
                            ? gl.getOriginal() : e.getValue();
                    iv.setImageDrawable(restore);
                    ImageView.ScaleType origScale = state.originalScaleTypes.remove(iv);
                    if (origScale != null) {
                        iv.setScaleType(origScale);
                    }
                    if (state.actionBgImageTints.containsKey(iv)) {
                        iv.clearColorFilter();
                        iv.setImageTintList(state.actionBgImageTints.remove(iv));
                    }
                    imgIt.remove();
                }
            } catch (Throwable ignored) {
                imgIt.remove();
            }
        }

        for (Map.Entry<View, Float> e : state.originalAlphas.entrySet()) {
            try {
                View v = e.getKey();
                if (v != null && e.getValue() != null) v.setAlpha(e.getValue());
            } catch (Throwable ignored) { }
        }
        state.originalAlphas.clear();

        Iterator<Map.Entry<View, ColorStateList>> tintIt = state.originalBackgroundTints.entrySet().iterator();
        while (tintIt.hasNext()) {
            Map.Entry<View, ColorStateList> e = tintIt.next();
            try {
                View v = e.getKey();
                if (v == null) {
                    tintIt.remove();
                } else if (!isActionProtectedView(v, state)
                        && !state.originalSurfaceBackgrounds.containsKey(v)) {
                    v.setBackgroundTintList(e.getValue());
                    tintIt.remove();
                }
            } catch (Throwable ignored) {
                tintIt.remove();
            }
        }

        restoreTabContentTints(state);
        GlassAddons.restoreCircleBgs(state.clearedCircleBgs);
        state.unknownButtons.clear();
        state.waitingButtons.clear();
        state.foreignBarStyledViews.clear();

        Iterator<Map.Entry<View, Boolean>> managedIt = state.managedViews.entrySet().iterator();
        while (managedIt.hasNext()) {
            View v = managedIt.next().getKey();
            if (v == null || !isActionProtectedView(v, state)) {
                managedIt.remove();
            }
        }
        state.keyBgCanary = null;
        state.accessPointPillCanary = null;
    }

    private static void restoreTabContentTints(SessionState state) {
        if (!state.tabTextColors.isEmpty()) {
            for (Map.Entry<TextView, ColorStateList> e : state.tabTextColors.entrySet()) {
                try {
                    TextView tv = e.getKey();
                    if (tv != null && e.getValue() != null) tv.setTextColor(e.getValue());
                } catch (Throwable ignored) { }
            }
            state.tabTextColors.clear();
        }
        if (!state.tabImageTints.isEmpty()) {
            for (Map.Entry<ImageView, ColorStateList> e : state.tabImageTints.entrySet()) {
                try {
                    ImageView iv = e.getKey();
                    if (iv != null && !GlassVectorIcons.isCustomIcon(iv.getDrawable())) {
                        iv.setImageTintList(e.getValue());
                    }
                } catch (Throwable ignored) { }
            }
            state.tabImageTints.clear();
        }
    }

    private static void restoreCustomIcons(SessionState state) {
        if (!state.replacedIconDrawables.isEmpty()) {
            for (Map.Entry<ImageView, Drawable> e : state.replacedIconDrawables.entrySet()) {
                try {
                    ImageView iv = e.getKey();
                    if (iv != null && GlassVectorIcons.isCustomIcon(iv.getDrawable())) {
                        iv.setTranslationX(0f);
                        iv.setImageDrawable(e.getValue());
                    }
                } catch (Throwable ignored) { }
            }
            state.replacedIconDrawables.clear();
        }
        state.appliedIconColors.clear();
        if (!state.iconImageTints.isEmpty()) {
            for (Map.Entry<ImageView, ColorStateList> e : state.iconImageTints.entrySet()) {
                try {
                    ImageView iv = e.getKey();
                    if (iv != null && !GlassVectorIcons.isCustomIcon(iv.getDrawable())) {
                        iv.clearColorFilter();
                        iv.setImageTintList(e.getValue());
                    }
                } catch (Throwable ignored) { }
            }
            state.iconImageTints.clear();
        }
    }

    private static void restoreTextSizes(SessionState state) {
        if (state.originalTextSizes.isEmpty()) {
            state.appliedTextSizes.clear();
            return;
        }
        for (Map.Entry<TextView, Float> e : state.originalTextSizes.entrySet()) {
            try {
                TextView tv = e.getKey();
                Float px = e.getValue();
                if (tv != null && px != null) {
                    tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, px);
                }
            } catch (Throwable ignored) { }
        }
        state.originalTextSizes.clear();
        state.appliedTextSizes.clear();
    }

    private static void restoreAlphaMap(Map<TextView, Float> map) {
        if (map.isEmpty()) return;
        for (Map.Entry<TextView, Float> e : map.entrySet()) {
            try {
                TextView tv = e.getKey();
                Float orig = e.getValue();
                if (tv != null) tv.setAlpha(orig != null ? orig : 1f);
            } catch (Throwable ignored) { }
        }
        map.clear();
    }

    private static void restoreAllVisuals(SessionState state) {
        GlassMotionRuntime.resetAll();
        state.headerSlotFrames.clear();
        restoreActiveHeaderTints(state);
        restoreHints(state);
        removeBarLayoutListener(state);
        clearPanelContourOverlay(state);
        clearSpaceLogoOverlays(state);
        restoreRootTopPadding(state);
        restoreExtraPanelSurfaces(state);
        restoreCoveredHeaderBases(state);
        GlassAddons.restoreCircleBgs(state.clearedCircleBgs);

        for (Map.Entry<View, Drawable> e : state.replacedBackgrounds.entrySet()) {
            try {
                View v = e.getKey();
                if (v != null) {
                    Drawable cur = v.getBackground();
                    Drawable restore = (cur instanceof GlassKeyDrawable gl && gl.getOriginal() != null)
                            ? gl.getOriginal()
                            : (cur instanceof GlassActionKeyDrawable act && act.getOriginal() != null
                                    ? act.getOriginal() : e.getValue());
                    swapKeyBackground(v, restore);
                }
            } catch (Throwable ignored) { }
        }
        state.replacedBackgrounds.clear();

        for (Map.Entry<View, Drawable> e : state.replacedForegrounds.entrySet()) {
            try {
                View v = e.getKey();
                if (v != null) v.setForeground(e.getValue());
            } catch (Throwable ignored) { }
        }
        state.replacedForegrounds.clear();

        for (Map.Entry<ImageView, Drawable> e : state.replacedImageDrawables.entrySet()) {
            try {
                ImageView iv = e.getKey();
                if (iv != null) {
                    Drawable cur = iv.getDrawable();
                    Drawable restore = (cur instanceof GlassKeyDrawable gl && gl.getOriginal() != null)
                            ? gl.getOriginal()
                            : (cur instanceof GlassActionKeyDrawable act && act.getOriginal() != null
                                    ? act.getOriginal() : e.getValue());
                    iv.setImageDrawable(restore);
                }
            } catch (Throwable ignored) { }
        }
        state.replacedImageDrawables.clear();

        for (Map.Entry<ImageView, ImageView.ScaleType> e : state.originalScaleTypes.entrySet()) {
            try {
                ImageView iv = e.getKey();
                if (iv != null && e.getValue() != null) iv.setScaleType(e.getValue());
            } catch (Throwable ignored) { }
        }
        state.originalScaleTypes.clear();

        for (Map.Entry<ImageView, ColorStateList> e : state.actionBgImageTints.entrySet()) {
            try {
                ImageView iv = e.getKey();
                if (iv != null) {
                    iv.clearColorFilter();
                    iv.setImageTintList(e.getValue());
                }
            } catch (Throwable ignored) { }
        }
        state.actionBgImageTints.clear();

        for (Map.Entry<View, Float> e : state.originalAlphas.entrySet()) {
            try {
                View v = e.getKey();
                if (v != null && e.getValue() != null) v.setAlpha(e.getValue());
            } catch (Throwable ignored) { }
        }
        state.originalAlphas.clear();

        for (Map.Entry<View, ColorStateList> e : state.originalBackgroundTints.entrySet()) {
            try {
                View v = e.getKey();
                if (v != null) v.setBackgroundTintList(e.getValue());
            } catch (Throwable ignored) { }
        }
        state.originalBackgroundTints.clear();

        for (Map.Entry<TextView, ColorStateList> e : state.actionTextColors.entrySet()) {
            try {
                TextView tv = e.getKey();
                if (tv != null && e.getValue() != null) tv.setTextColor(e.getValue());
            } catch (Throwable ignored) { }
        }
        state.actionTextColors.clear();

        for (Map.Entry<ImageView, ColorStateList> e : state.actionImageTints.entrySet()) {
            try {
                ImageView iv = e.getKey();
                if (iv != null && !GlassVectorIcons.isCustomIcon(iv.getDrawable())) {
                    iv.clearColorFilter();
                    iv.setImageTintList(e.getValue());
                }
            } catch (Throwable ignored) { }
        }
        state.actionImageTints.clear();

        restoreTabContentTints(state);
        restoreAlphaMap(state.subLabelViews);
        restoreAlphaMap(state.spaceLabelViews);
        restoreTextSizes(state);
        restoreCustomIcons(state);

        state.managedViews.clear();
        state.actionManagedViews.clear();
        state.claimedPillHosts.clear();
        state.unknownButtons.clear();
        state.waitingButtons.clear();
        state.headerHosts.clear();
        state.foreignBars.clear();
        state.foreignBarStyledViews.clear();
        state.keyBgCanary = null;
        state.accessPointPillCanary = null;
        state.micIconCanary = null;
        state.entryIconCanary = null;
        state.writingToolsIconCanary = null;
        state.discoveredAccessPointsPanel = null;
        clearStockHeaderIconWatchers(state);
        state.shiftIconCanary = null;
        state.actionIconCanary = null;
        state.letterCaseCanary = null;
        state.appliedLettersUppercase = false;
        state.appliedAccessPointsMenuOpen = false;
        state.appliedTreeFingerprint = 0;
        state.appliedHyperActive = false;
        state.layoutCheckNeeded = false;
        state.targets.clear();
        state.wrapperClearTargets.clear();
    }

    private static void teardownSession(View inputView, SessionState state) {
        cancelPendingCleanup(state);
        detachPreDraw(state);
        if (state.layoutListener != null) {
            try {
                inputView.removeOnLayoutChangeListener(state.layoutListener);
            } catch (Throwable ignored) { }
            state.layoutListener = null;
        }
        restoreAllVisuals(state);
    }

    // ---- Internal State Containers (Strictly Weak-Backed) ----

    private static final class PanelHookState {
        WeakReference<ViewTreeObserver> vtoRef;
        ViewTreeObserver.OnGlobalLayoutListener listener;
        boolean inStyle;
        int appliedVersion = -1;
        boolean appliedDark;
        int appliedW = -1;
        int appliedH = -1;
        int appliedChildSig;

        final Map<View, Drawable> origSurfaceBgs = new WeakHashMap<>();
        final Map<View, ColorStateList> origSurfaceBgTints = new WeakHashMap<>();
        final Map<View, Drawable> origPillChildBgs = new WeakHashMap<>();
        final Map<View, Drawable> origPillChildFgs = new WeakHashMap<>();
        final Map<View, ColorStateList> origPillBgTints = new WeakHashMap<>();
        final Map<ImageView, Drawable> origIcons = new WeakHashMap<>();
        final Map<ImageView, ColorStateList> origIconTints = new WeakHashMap<>();
    }

    private static final class TaggedTarget {
        final WeakReference<View> view;
        final String tag;
        final int kind;

        TaggedTarget(View view, String tag, int kind) {
            this.view = new WeakReference<>(view);
            this.tag = tag;
            this.kind = kind;
        }
    }

    private static final class CoveredHeader {
        final WeakReference<View> bar;
        final WeakReference<View> base;
        final float origAlpha;

        CoveredHeader(View bar, View base, float origAlpha) {
            this.bar = new WeakReference<>(bar);
            this.base = new WeakReference<>(base);
            this.origAlpha = origAlpha;
        }
    }

    private static final class SessionState {
        final WeakReference<View> observedInputView;
        final List<TaggedTarget> targets = new ArrayList<>(64);
        final List<WeakReference<View>> wrapperClearTargets = new ArrayList<>(8);
        final Map<View, Boolean> claimedPillHosts = new IdentityHashMap<>();
        final List<WeakReference<View>> headerSlots = new ArrayList<>(3);
        final List<WeakReference<View>> headerSlotFrames = new ArrayList<>(8);
        final List<WeakReference<View>> headerHosts = new ArrayList<>(4);
        final List<WeakReference<View>> waitingButtons = new ArrayList<>(GlassAddons.MAX_WAITING_BUTTONS);
        final List<WeakReference<View>> foreignBars = new ArrayList<>(4);
        final List<WeakReference<View>> foreignBarStyledViews = new ArrayList<>(16);
        final List<CoveredHeader> coveredHeaders = new ArrayList<>(2);

        // All view-keyed maps are WeakHashMap so recycled Gboard views are never pinned in memory.
        final Map<View, Boolean> unknownButtons = new WeakHashMap<>();
        final Map<View, Integer> clearedCircleBgs = new WeakHashMap<>();
        final Map<View, Integer> originalTopPaddings = new WeakHashMap<>();
        final Map<View, Float> originalAlphas = new WeakHashMap<>();
        final Map<View, ColorStateList> originalBackgroundTints = new WeakHashMap<>();
        final Map<View, Drawable> originalSurfaceBackgrounds = new WeakHashMap<>();
        final Map<View, Drawable> replacedBackgrounds = new WeakHashMap<>();
        final Map<View, Drawable> replacedForegrounds = new WeakHashMap<>();
        final Map<ImageView, Drawable> replacedImageDrawables = new WeakHashMap<>();
        final Map<ImageView, ImageView.ScaleType> originalScaleTypes = new WeakHashMap<>();
        final Map<ImageView, ColorStateList> actionBgImageTints = new WeakHashMap<>();
        final Map<ImageView, Drawable> replacedIconDrawables = new WeakHashMap<>();
        final Map<ImageView, Integer> appliedIconColors = new WeakHashMap<>();
        final Map<TextView, ColorStateList> actionTextColors = new WeakHashMap<>();
        final Map<ImageView, ColorStateList> actionImageTints = new WeakHashMap<>();
        final Map<TextView, ColorStateList> tabTextColors = new WeakHashMap<>();
        final Map<ImageView, ColorStateList> tabImageTints = new WeakHashMap<>();
        final Map<ImageView, ColorStateList> iconImageTints = new WeakHashMap<>();
        final Map<ImageView, ColorStateList[]> activeHeaderTints = new WeakHashMap<>();
        final Map<TextView, ColorStateList> hintTextColors = new WeakHashMap<>();
        final Map<TextView, Float> originalTextSizes = new WeakHashMap<>();
        final Map<TextView, Float> appliedTextSizes = new WeakHashMap<>();
        final Map<TextView, Float> subLabelViews = new WeakHashMap<>();
        final Map<TextView, Float> spaceLabelViews = new WeakHashMap<>();
        final Map<View, SpacebarLogoOverlay> spaceLogoOverlays = new WeakHashMap<>();
        final Map<View, Boolean> managedViews = new WeakHashMap<>();
        final Map<View, Boolean> actionManagedViews = new WeakHashMap<>();

        final Rect contourBounds = new Rect();
        WeakReference<View> contourHost;
        GlassPanelContourDrawable panelContourOverlay;

        ColorStateList cachedTabCsl;
        int cachedTabActiveColor;
        int cachedTabInactiveColor;

        WeakReference<ViewGroup> observedBar;
        View.OnLayoutChangeListener barLayoutListener;
        boolean inBarLayout;
        WeakReference<ViewGroup> accessPointsBar;
        WeakReference<View> mainHeaderArea;
        WeakReference<View> shiftedHeaderContent;

        WeakReference<ViewTreeObserver> vtoRef;
        ViewTreeObserver.OnPreDrawListener preDrawListener;
        ViewTreeObserver.OnGlobalLayoutListener globalLayoutListener;
        View.OnLayoutChangeListener layoutListener;
        WeakReference<View> keyboardRoot;
        WeakReference<View> discoveredAccessPointsPanel;
        static final int MAX_STOCK_HEADER_WATCHERS = 8;

        WeakReference<View> keyBgCanary;
        WeakReference<View> accessPointPillCanary;
        WeakReference<ImageView> micIconCanary;
        WeakReference<ImageView> entryIconCanary;
        WeakReference<ImageView> writingToolsIconCanary;
        @SuppressWarnings("unchecked")
        final WeakReference<ImageView>[] stockHeaderIconRefs = new WeakReference[MAX_STOCK_HEADER_WATCHERS];
        @SuppressWarnings("unchecked")
        final WeakReference<Drawable>[] stockHeaderIconDrawables = new WeakReference[MAX_STOCK_HEADER_WATCHERS];
        final int[] stockHeaderIconDrawableIds = new int[MAX_STOCK_HEADER_WATCHERS];
        int stockHeaderIconCount;
        WeakReference<ImageView> shiftIconCanary;
        WeakReference<ImageView> actionIconCanary;
        WeakReference<TextView> letterCaseCanary;

        boolean structureDirty = true;
        boolean layoutCheckNeeded;
        boolean prefsDirty = true;
        boolean inApply;
        boolean hiding;
        boolean wasApplied;
        boolean appliedLettersUppercase;
        boolean appliedAccessPointsMenuOpen;
        boolean appliedHyperActive;
        int appliedTreeFingerprint;
        Runnable hideCleanup;

        int appliedConfigVersion = -1;
        boolean appliedDark;
        int appliedRootW = -1;
        int appliedRootH = -1;

        SessionState(View inputView) {
            this.observedInputView = new WeakReference<>(inputView);
        }
    }

    /** Lightweight standalone overlay drawing the G logo or waveform when {@code LIQUID_KEYS} is off. */
    private static final class SpacebarLogoOverlay extends Drawable {
        private final float density;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint waveGlowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final RectF outerRect = new RectF();
        private final RectF innerRect = new RectF();
        private int emblemMode = GlassKeyDrawable.SPACE_EMBLEM_G_LOGO;
        private boolean dark = true;
        private int masterAlpha = 255;
        private int cachedW = -1;
        private int cachedH = -1;
        private int cachedWaveW = -1;
        private int cachedWaveH = -1;
        private boolean cachedWaveDark;

        SpacebarLogoOverlay(float density) {
            this.density = density;
        }

        void updateStyle(int emblemMode, boolean dark) {
            if (this.emblemMode != emblemMode || this.dark != dark) {
                this.emblemMode = emblemMode;
                this.dark = dark;
                invalidateSelf();
            }
        }

        @Override
        public void draw(Canvas canvas) {
            if (masterAlpha <= 0) return;
            Rect b = getBounds();
            int w = b.width();
            int h = b.height();
            if (w <= 40 || h <= 20) return;
            float alphaFrac = masterAlpha / 255f;
            int saved = canvas.save();
            canvas.translate(b.left, b.top);
            try {
                if (emblemMode == GlassKeyDrawable.SPACE_EMBLEM_WAVEFORM) {
                    boolean refresh = cachedWaveW != w || cachedWaveH != h || cachedWaveDark != dark;
                    if (refresh) {
                        cachedWaveW = w;
                        cachedWaveH = h;
                        cachedWaveDark = dark;
                    }
                    GlassKeyDrawable.drawWaveformEmblem(
                            canvas, waveGlowPaint, paint, outerRect, innerRect,
                            w, h, density, dark, 0f, alphaFrac, refresh);
                } else {
                    if (cachedW != w || cachedH != h) {
                        cachedW = w;
                        cachedH = h;
                        GlassKeyDrawable.buildGeometricGPath(path, outerRect, innerRect, w, h, density);
                    }
                    int base = dark ? 0x8CFFFFFF : 0x7A000000;
                    int a = Math.round(((base >>> 24) & 0xFF) * alphaFrac);
                    paint.setColor((a << 24) | (base & 0x00FFFFFF));
                    canvas.drawPath(path, paint);
                }
            } finally {
                canvas.restoreToCount(saved);
            }
        }

        @Override
        public void setAlpha(int alpha) {
            int clamped = Math.max(0, Math.min(255, alpha));
            if (clamped != masterAlpha) {
                masterAlpha = clamped;
                invalidateSelf();
            }
        }

        @Override
        public int getAlpha() {
            return masterAlpha;
        }

        @Override
        public void setColorFilter(ColorFilter cf) {
            paint.setColorFilter(cf);
            waveGlowPaint.setColorFilter(cf);
            invalidateSelf();
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}
