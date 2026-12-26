package io.github.leekin2.xgboard;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.app.Dialog;
import android.app.KeyguardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.content.res.Resources;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.inputmethodservice.ExtractEditText;
import android.inputmethodservice.InputMethodService;
import android.os.Handler;
import android.os.LocaleList;
import android.os.Looper;
import android.os.SystemClock;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.ExtractedText;
import android.view.inputmethod.ExtractedTextRequest;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;
import android.view.inputmethod.InputMethodSubtype;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Adds an optional ✦ quick actions button to Gboard's toolbar and an inline action row
 * (Fix, Shorten, Formal, Casual, Translate, Undo) backed by the user's Gemini key.
 * All UI mutations run on the main thread; only the HTTP request runs on a daemon thread.
 */
final class QuickActions {
    private static final String EXTERNAL_TOOLBAR_CLASS =
            "dev.abotmaker.ramblerenhancements.RamblerToolbarAccessPoint";
    private static final String HEADER_TAG = ".keyboard-header-area";
    private static final String KEY_POWER = "key_pos_header_power_key";
    private static final String KEY_END_EXTRA = "key_pos_header_end_extra_key";
    private static final String KEY_MENU = "key_pos_header_access_points_menu";
    private static final String SUGGESTIONS = "softkey_holder_fixed_candidates";
    private static final String CHIPS = "key_pos_proactive_suggestions";

    private static final long SEARCH_THROTTLE_MS = 200L;
    private static final long GAP_MS = 400L;
    private static final float DISABLED_ALPHA = 0.38f;
    private static final long AUTO_CLOSE_MS = 10_000L;
    private static final long MESSAGE_SHOW_MS = 2_500L;
    private static final int MAX_TEXT_CHARS = 4_000;
    private static final int READ_TIMEOUT_MS = 20_000;
    private static final long FALLBACK_BUDGET_MS = 12_000L;

    private final XGboardModule module;
    private final Predicate<String> on;
    private final Supplier<SharedPreferences> prefsSupplier;
    private final BarTouch barTouch;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    // Main-thread UI state (all View/IME references are weak)
    private WeakReference<InputMethodService> imeRef = new WeakReference<>(null);
    private WeakReference<View> decorRef = new WeakReference<>(null);
    private WeakReference<ViewGroup> hostRef = new WeakReference<>(null);
    private WeakReference<View> powerKeyRef = new WeakReference<>(null);
    private WeakReference<View> endExtraKeyRef = new WeakReference<>(null);
    private WeakReference<View> menuKeyRef = new WeakReference<>(null);
    private WeakReference<View> accessPointsBarRef = new WeakReference<>(null);
    private WeakReference<View> suggestionsRef = new WeakReference<>(null);
    private WeakReference<View> chipsRef = new WeakReference<>(null);
    private WeakReference<View> ownBoxRef = new WeakReference<>(null);
    private WeakReference<BarIcon> sparkleButtonRef = new WeakReference<>(null);
    private WeakReference<ActionRowLayout> rowRef = new WeakReference<>(null);

    private int hostPowerId;
    private int hostExtraId;
    private int hostMenuId;
    private int hostSuggestionsId;
    private int hostChipsId;
    private boolean hostIdsResolved;

    private WeakReference<View> narrowedRef = new WeakReference<>(null);
    private boolean hasSavedMargin;
    private int savedMarginEnd;

    private long lastHostSearchMs;
    private long lastChildLookupMs;
    private long gapSinceMs;
    private boolean layoutChanged = true;
    private boolean enabled;
    private boolean fieldAllowed;

    // Request & undo state (main thread)
    private int runId;
    private boolean working;
    private TranslateClient.Call activeCall;
    private boolean hasUndo;
    private int undoFrom;
    private String undoResult;
    private String undoSource;

    // Reusable buffers to avoid allocations in pre-draw
    private final float[] tmpPlace = new float[2];

    private final Runnable autoCloseRunnable = this::onAutoClose;
    private final Runnable messageHideRunnable = this::onMessageTimeout;
    private final Runnable postStartInputRunnable = this::refreshAfterStartInput;
    private final Runnable gapOverRunnable = this::onGapOver;

    private final ViewTreeObserver.OnGlobalLayoutListener decorLayoutListener =
            () -> layoutChanged = true;

    private final ViewTreeObserver.OnPreDrawListener decorPreDrawListener = () -> {
        try {
            onDecorPreDraw();
        } catch (Throwable ignored) { }
        return true;
    };

    QuickActions(XGboardModule module, Predicate<String> on,
            Supplier<SharedPreferences> prefsSupplier, BarTouch barTouch) {
        this.module = module;
        this.on = on;
        this.prefsSupplier = prefsSupplier;
        this.barTouch = barTouch;
    }

    boolean install(ClassLoader loader) {
        if (loader == null) return false;
        try {
            loader.loadClass(EXTERNAL_TOOLBAR_CLASS);
            module.info("quick actions already present");
            return false;
        } catch (ClassNotFoundException ignored) {
        } catch (Throwable ignored) { }
        module.info("quick actions ready");
        return true;
    }

    void onWindowShown(InputMethodService ime) {
        runOnMain(() -> {
            imeRef = new WeakReference<>(ime);
            enabled = on.test(Prefs.QUICK_ACTIONS);
            fieldAllowed = enabled && isFieldAllowed(ime);
            if (!enabled) {
                teardownAll();
                return;
            }
            View decor = decorOf(ime);
            if (decor != null) {
                attachDecorListener(decor);
            }
            syncHost(true);
            // A keyboard that was just made gets its size with the first frame: look again then.
            if (hostRef.get() == null) lastHostSearchMs = 0L;
            updateSparkleButton();
        });
    }

    void onStartInput(boolean restarting) {
        runOnMain(() -> {
            if (!restarting) {
                closeRow();
                clearUndo();
            }
            enabled = on.test(Prefs.QUICK_ACTIONS);
            if (!enabled) {
                teardownAll();
                return;
            }
            fieldAllowed = isFieldAllowed(imeRef.get());
            updateSparkleButton();
            // Gboard updates InputMethodService's current EditorInfo after our onStartInput hook.
            mainHandler.removeCallbacks(postStartInputRunnable);
            mainHandler.post(postStartInputRunnable);
        });
    }

    void onWindowHidden() {
        runOnMain(() -> {
            mainHandler.removeCallbacks(postStartInputRunnable);
            detachDecorListener();
            closeRow();
            clearUndo();
            releaseHost();
        });
    }

    void closeRow() {
        runOnMain(this::closeRowMain);
    }

    private void runOnMain(Runnable action) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            try {
                action.run();
            } catch (Throwable ignored) { }
        } else {
            mainHandler.post(() -> {
                try {
                    action.run();
                } catch (Throwable ignored) { }
            });
        }
    }

    private void refreshAfterStartInput() {
        if (!enabled) return;
        fieldAllowed = isFieldAllowed(imeRef.get());
        updateSparkleButton();
    }

    private void onGapOver() {
        try {
            updateSparkleButton();
        } catch (Throwable ignored) { }
    }

    private void teardownAll() {
        mainHandler.removeCallbacks(postStartInputRunnable);
        detachDecorListener();
        closeRowMain();
        clearUndo();
        releaseHost();
    }

    // ---------------------------------------------------------------- host & sparkle button

    private void onDecorPreDraw() {
        if (!enabled) {
            teardownAll();
            return;
        }
        syncHost(false);
        updateSparkleButton();
    }

    private void attachDecorListener(View decor) {
        if (decor == decorRef.get()) return;
        detachDecorListener();
        try {
            ViewTreeObserver vto = decor.getViewTreeObserver();
            if (vto != null && vto.isAlive()) {
                vto.addOnGlobalLayoutListener(decorLayoutListener);
                vto.addOnPreDrawListener(decorPreDrawListener);
                decorRef = new WeakReference<>(decor);
                layoutChanged = true;
            }
        } catch (Throwable ignored) { }
    }

    private void detachDecorListener() {
        View decor = decorRef.get();
        decorRef = new WeakReference<>(null);
        if (decor != null) {
            try {
                ViewTreeObserver vto = decor.getViewTreeObserver();
                if (vto != null && vto.isAlive()) {
                    vto.removeOnGlobalLayoutListener(decorLayoutListener);
                    vto.removeOnPreDrawListener(decorPreDrawListener);
                }
            } catch (Throwable ignored) { }
        }
    }

    private void syncHost(boolean force) {
        ViewGroup cur = hostRef.get();
        if (cur != null && cur.isAttachedToWindow() && cur.isShown()) {
            ensureHostChildren(cur, force);
            return;
        }
        if (cur != null) {
            releaseHost();
        }
        long now = SystemClock.uptimeMillis();
        if (!force && now - lastHostSearchMs < SEARCH_THROTTLE_MS) {
            return;
        }
        lastHostSearchMs = now;

        View decor = decorRef.get();
        if (decor == null) {
            decor = decorOf(imeRef.get());
            if (decor != null) attachDecorListener(decor);
        }
        if (decor == null) return;

        ViewGroup found = findHeaderHost(decor);
        if (found == null) return;

        hostRef = new WeakReference<>(found);
        hostIdsResolved = false;
        hostPowerId = 0;
        hostExtraId = 0;
        hostMenuId = 0;
        hostSuggestionsId = 0;
        hostChipsId = 0;
        lastChildLookupMs = 0L;
        ensureHostChildren(found, true);
    }

    private void ensureHostChildren(ViewGroup host, boolean force) {
        if (!hostIdsResolved) {
            hostIdsResolved = true;
            resolveHostIds(host);
        }
        View power = powerKeyRef.get();
        View extra = endExtraKeyRef.get();
        View menu = menuKeyRef.get();
        View apBar = accessPointsBarRef.get();
        View words = suggestionsRef.get();
        View chips = chipsRef.get();

        boolean missing = (power == null || !power.isAttachedToWindow())
                || (menu == null || !menu.isAttachedToWindow())
                || (apBar == null || !apBar.isAttachedToWindow())
                || (hostExtraId != 0 && (extra == null || !extra.isAttachedToWindow()))
                || (hostSuggestionsId != 0 && (words == null || !words.isAttachedToWindow()))
                || (hostChipsId != 0 && (chips == null || !chips.isAttachedToWindow()));
        if (!missing) return;

        long now = SystemClock.uptimeMillis();
        if (!force && now - lastChildLookupMs < SEARCH_THROTTLE_MS) return;
        lastChildLookupMs = now;

        if (hostPowerId != 0 && (power == null || !power.isAttachedToWindow())) {
            powerKeyRef = new WeakReference<>(host.findViewById(hostPowerId));
        }
        if (hostExtraId != 0 && (extra == null || !extra.isAttachedToWindow())) {
            endExtraKeyRef = new WeakReference<>(host.findViewById(hostExtraId));
        }
        if (hostMenuId != 0 && (menu == null || !menu.isAttachedToWindow())) {
            menuKeyRef = new WeakReference<>(host.findViewById(hostMenuId));
        }
        if (apBar == null || !apBar.isAttachedToWindow()) {
            accessPointsBarRef = new WeakReference<>(findByClassSuffix(host, ".AccessPointsBar"));
        }
        if (hostSuggestionsId != 0 && (words == null || !words.isAttachedToWindow())) {
            suggestionsRef = new WeakReference<>(host.findViewById(hostSuggestionsId));
        }
        if (hostChipsId != 0 && (chips == null || !chips.isAttachedToWindow())) {
            chipsRef = new WeakReference<>(host.findViewById(hostChipsId));
        }
    }

    private void resolveHostIds(ViewGroup host) {
        try {
            String pkg = resourcePackageOf(host);
            if (pkg == null) return;
            Resources r = host.getResources();
            hostPowerId = r.getIdentifier(KEY_POWER, "id", pkg);
            hostExtraId = r.getIdentifier(KEY_END_EXTRA, "id", pkg);
            hostMenuId = r.getIdentifier(KEY_MENU, "id", pkg);
            hostSuggestionsId = r.getIdentifier(SUGGESTIONS, "id", pkg);
            hostChipsId = r.getIdentifier(CHIPS, "id", pkg);
        } catch (Throwable ignored) { }
    }

    /** A Gboard with another app name keeps its resource package, so one of its own ids is asked. */
    private static String resourcePackageOf(View view) {
        int id = view.getId();
        if (id >>> 24 == 0x7f) return view.getResources().getResourcePackageName(id);
        if (view instanceof ViewGroup vg) {
            for (int i = 0, n = vg.getChildCount(); i < n; i++) {
                String found = resourcePackageOf(vg.getChildAt(i));
                if (found != null) return found;
            }
        }
        return null;
    }

    private void releaseHost() {
        closeRowMain();
        restoreMargin();
        mainHandler.removeCallbacks(gapOverRunnable);
        gapSinceMs = 0L;
        BarIcon btn = sparkleButtonRef.get();
        sparkleButtonRef = new WeakReference<>(null);
        barTouch.remove(btn);
        removeViewFromParent(btn);
        hostRef = new WeakReference<>(null);
        powerKeyRef = new WeakReference<>(null);
        endExtraKeyRef = new WeakReference<>(null);
        menuKeyRef = new WeakReference<>(null);
        accessPointsBarRef = new WeakReference<>(null);
        suggestionsRef = new WeakReference<>(null);
        chipsRef = new WeakReference<>(null);
        hostIdsResolved = false;
    }

    /**
     * Keeps ✦ beside its anchor key while Gboard shows its tools, its three suggestions or a chip
     * there (Undo after a dictation, a copied text), and makes them a little narrower for it.
     * Anything else (voice, notices, Chinese candidates) gets the whole width. Allocates nothing and
     * triggers no layout in the steady state.
     */
    private void updateSparkleButton() {
        ViewGroup host = hostRef.get();
        if (!enabled || !fieldAllowed || host == null || !host.isAttachedToWindow()) {
            restoreMargin();
            setInvisible(sparkleButtonRef.get());
            return;
        }

        // While our overlay row covers the host, do not touch the sparkle button's alpha.
        ActionRowLayout openRow = rowRef.get();
        if (openRow != null && openRow.getParent() == host && openRow.isAttachedToWindow()) {
            return;
        }

        View holder = shownHolder(accessPointsBarRef.get());
        if (holder == null) holder = shownHolder(suggestionsRef.get());
        if (holder == null) holder = shownHolder(chipsRef.get());
        if (holder == null && isShortGap()) return;
        gapSinceMs = 0L;
        float holderAlpha = holder != null ? effectiveAlpha(holder, host) : 0f;
        if (holderAlpha <= 0.05f) {
            restoreMargin();
            setInvisible(sparkleButtonRef.get());
            return;
        }

        int hostW = host.getWidth();
        int hostH = host.getHeight();
        if (hostW <= 0 || hostH <= 0 || host.getChildCount() == 0) {
            setInvisible(sparkleButtonRef.get());
            return;
        }

        View anchor = resolveAnchor(host);
        if (anchor == null) {
            restoreMargin();
            setInvisible(sparkleButtonRef.get());
            return;
        }
        applyMargin(holder);

        BarIcon btn = ensureSparkleButton(host);
        if (btn == null) return;

        View colorAnchor = menuKeyRef.get();
        if (colorAnchor == null || !colorAnchor.isAttachedToWindow()) {
            colorAnchor = anchor;
        }
        btn.bindAnchor(colorAnchor);
        btn.refreshIfUnresolved();
        btn.checkAnchorTintChanged();

        int btnW = effectiveWidth(btn);
        int btnH = effectiveHeight(btn);
        if (btnW <= 0 || btnH <= 0) {
            setInvisible(btn);
            return;
        }

        if (!BarOverlay.placeIn(host, anchor, tmpPlace)) {
            setInvisible(btn);
            return;
        }
        float keyLeft = tmpPlace[0];
        float keyTop = tmpPlace[1];
        float keyW = anchor.getWidth();
        float keyH = anchor.getHeight();
        float keyCx = keyLeft + keyW * 0.5f;
        float keyCy = keyTop + keyH * 0.5f;

        boolean before = keyCx > hostW * 0.5f;
        float tx = before ? (keyLeft - btnW) : (keyLeft + keyW);
        // Another add-on may already have its own button there: ✦ goes next to it then.
        for (int i = 0; i < 3; i++) {
            View other = findButtonAt(host, holder, tx, btnW);
            if (other == null) break;
            tx = before ? tmpPlace[0] - btnW : tmpPlace[0] + other.getWidth();
        }
        float ty = clampY(keyCy - btnH * 0.5f, hostH, btnH);
        if (tx < -1f || tx + btnW > hostW + 1f) {
            setInvisible(btn);
            return;
        }

        boolean usable = !isOwnBoxOpen();
        if (btn.isEnabled() != usable) btn.setEnabled(usable);
        float targetAlpha = Math.min(holderAlpha, effectiveAlpha(anchor, host))
                * (usable ? 1f : DISABLED_ALPHA);
        float wantX = tx - btn.getLeft();
        float wantY = ty - btn.getTop();
        if (Math.abs(btn.getTranslationX() - wantX) > 0.5f) {
            btn.setTranslationX(wantX);
        }
        if (Math.abs(btn.getTranslationY() - wantY) > 0.5f) {
            btn.setTranslationY(wantY);
        }
        if (Math.abs(btn.getAlpha() - targetAlpha) > 0.005f) {
            btn.setAlpha(targetAlpha);
        }
        if (btn.getVisibility() != View.VISIBLE) {
            btn.setVisibility(View.VISIBLE);
        }
    }

    private BarIcon ensureSparkleButton(ViewGroup host) {
        BarIcon btn = sparkleButtonRef.get();
        if (btn != null && btn.getParent() == host) {
            return btn;
        }
        barTouch.remove(btn);
        removeViewFromParent(btn);
        if (host.getChildCount() == 0) return null;
        btn = BarIcon.createIconButton(host.getContext(), BarIcon.Symbol.SPARKLE, "Quick actions");
        btn.setVisibility(View.INVISIBLE);
        btn.setOnClickListener(this::onSparkleClicked);
        int size = BarIcon.dp(host.getContext(), 44f);
        host.addView(btn, new FrameLayout.LayoutParams(size, size, Gravity.TOP | Gravity.LEFT));
        barTouch.add(btn);
        sparkleButtonRef = new WeakReference<>(btn);
        return btn;
    }

    private View resolveAnchor(ViewGroup host) {
        View extra = endExtraKeyRef.get();
        if (isAnchorUsable(extra, host)) {
            return extra;
        }
        View power = powerKeyRef.get();
        if (isAnchorUsable(power, host)) {
            return power;
        }
        return null;
    }

    /**
     * A button that stands where ✦ would go, in one of the rows between the tools and the host.
     * Leaves its place in {@code tmpPlace}. Runs before every frame and allocates nothing.
     */
    private View findButtonAt(ViewGroup host, View holder, float left, int width) {
        View own = sparkleButtonRef.get();
        int max = BarIcon.dp(host.getContext(), 72f);
        View inner = holder;
        while (inner != host && inner.getParent() instanceof ViewGroup row) {
            for (int i = 0, n = row.getChildCount(); i < n; i++) {
                View v = row.getChildAt(i);
                if (v == inner || v == own || !v.isClickable() || v.getVisibility() != View.VISIBLE
                        || v.getWidth() <= 0 || v.getWidth() > max
                        || !BarOverlay.placeIn(host, v, tmpPlace)) {
                    continue;
                }
                float mid = tmpPlace[0] + v.getWidth() * 0.5f;
                if (mid > left && mid < left + width) return v;
            }
            inner = row;
        }
        return null;
    }

    private static boolean isAnchorUsable(View v, ViewGroup host) {
        return v != null
                && v.isAttachedToWindow()
                && v.isShown()
                && v.getWidth() > 0
                && v.getHeight() > 0
                && effectiveAlpha(v, host) > 0.05f;
    }

    /**
     * True while the typing goes into a box of Gboard's own (Translate, a search) instead of the
     * app's field. Gboard switches its writing tools off then, and so does ✦.
     */
    private boolean isOwnBoxOpen() {
        View box = ownBoxRef.get();
        if (box != null && box.isShown()) return true;
        if (!layoutChanged) return false;
        layoutChanged = false;
        box = findOwnBox(decorRef.get());
        ownBoxRef = new WeakReference<>(box);
        return box != null;
    }

    private static View findOwnBox(View view) {
        if (view == null || view.getVisibility() != View.VISIBLE) return null;
        // Android's own full-screen editor in landscape only mirrors the app's field.
        if (view instanceof EditText) return view instanceof ExtractEditText ? null : view;
        if (view instanceof ViewGroup group) {
            for (int i = 0, n = group.getChildCount(); i < n; i++) {
                View found = findOwnBox(group.getChildAt(i));
                if (found != null) return found;
            }
        }
        return null;
    }

    /** The view that holds tools and suggestions, when {@code content} is the one on show. */
    private static View shownHolder(View content) {
        return content != null && content.isAttachedToWindow() && content.isShown()
                && content.getParent() instanceof View holder ? holder : null;
    }

    /**
     * From the suggestions back to its tools Gboard shows an empty place for some frames. The room
     * for ✦ stays then, or ✦ would blink and the tools would jump aside.
     */
    private boolean isShortGap() {
        if (!(narrowedRef.get() instanceof ViewGroup holder) || !holder.isShown()) return false;
        for (int i = 0, n = holder.getChildCount(); i < n; i++) {
            if (holder.getChildAt(i).getVisibility() == View.VISIBLE) return false;
        }
        long now = SystemClock.uptimeMillis();
        if (gapSinceMs == 0L) {
            gapSinceMs = now;
            mainHandler.removeCallbacks(gapOverRunnable);
            mainHandler.postDelayed(gapOverRunnable, GAP_MS);
        }
        return now - gapSinceMs < GAP_MS;
    }

    private void applyMargin(View holder) {
        if (!(holder.getLayoutParams() instanceof ViewGroup.MarginLayoutParams mlp)) return;
        if (narrowedRef.get() != holder) {
            restoreMargin();
            narrowedRef = new WeakReference<>(holder);
            savedMarginEnd = mlp.getMarginEnd();
            hasSavedMargin = true;
        }
        int want = savedMarginEnd + BarIcon.dp(holder.getContext(), 44f);
        if (mlp.getMarginEnd() != want) {
            mlp.setMarginEnd(want);
            holder.setLayoutParams(mlp);
        }
    }

    private void restoreMargin() {
        if (!hasSavedMargin) return;
        View holder = narrowedRef.get();
        if (holder != null
                && holder.getLayoutParams() instanceof ViewGroup.MarginLayoutParams mlp) {
            try {
                if (mlp.getMarginEnd() != savedMarginEnd) {
                    mlp.setMarginEnd(savedMarginEnd);
                    holder.setLayoutParams(mlp);
                }
            } catch (Throwable ignored) { }
        }
        narrowedRef = new WeakReference<>(null);
        hasSavedMargin = false;
    }

    // ---------------------------------------------------------------- row & interactions

    private void onSparkleClicked(View button) {
        button.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
        InputMethodService ime = imeRef.get();
        if (!enabled || !isFieldAllowed(ime)) {
            fieldAllowed = false;
            updateSparkleButton();
            return;
        }
        ViewGroup host = hostRef.get();
        if (host == null || !host.isAttachedToWindow() || host.getChildCount() == 0) return;
        int hostW = host.getWidth();
        int hostH = host.getHeight();
        if (hostW <= 0 || hostH <= 0) return;

        openRow(host, button);
    }

    private void openRow(ViewGroup host, View sparkleButton) {
        closeRowMain();

        View menuKey = menuKeyRef.get();
        BarOverlay.Spot cancelSpot;
        if (menuKey != null && menuKey.isAttachedToWindow() && menuKey.getWidth() > 0
                && BarOverlay.placeIn(host, menuKey, tmpPlace)) {
            cancelSpot = BarOverlay.spotIn(host, tmpPlace[0] + menuKey.getWidth() * 0.5f);
        } else {
            cancelSpot = new BarOverlay.Spot(host.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL,
                    BarIcon.dp(host.getContext(), 22f));
        }

        int color = sparkleButton instanceof BarIcon bi
                ? bi.getIconColor()
                : BarIcon.resolveFallbackColor(host.getContext());

        ActionRowLayout row = new ActionRowLayout(
                host.getContext(), color, cancelSpot,
                this::onRowCancelClicked,
                this::onRowTouched,
                this::onMessageDismissed);
        row.setLayoutDirection(host.getLayoutDirection());
        row.setOnDetached(() -> {
            if (row == rowRef.get()) {
                closeRowDetached(row);
            }
        });

        populateRowChips(row);
        row.mountIn(host);
        barTouch.add(row);
        // Typing goes on: give the suggestions their place back.
        barTouch.setOnKeysTouched(this::closeRowMain);
        rowRef = new WeakReference<>(row);

        resetAutoCloseTimer();
    }

    private void populateRowChips(ActionRowLayout row) {
        if (row == null) return;
        row.clearChips();
        TranslateClient.Config cfg = TranslateEngine.readConfig(prefsSupplier.get());
        if (cfg == null) {
            row.addChip("Add your Gemini key", v -> onAddKeyClicked(v));
            return;
        }
        if (hasUndo) {
            row.addChip("Undo", v -> onUndoClicked(v));
        }
        row.addChip("Fix", v -> onActionClicked(v, TextActions.Action.FIX, null, null));
        row.addChip("Shorten", v -> onActionClicked(v, TextActions.Action.SHORTEN, null, null));
        row.addChip("Formal", v -> onActionClicked(v, TextActions.Action.FORMAL, null, null));
        row.addChip("Casual", v -> onActionClicked(v, TextActions.Action.CASUAL, null, null));

        InputMethodService ime = imeRef.get();
        String[] pair = TextActions.languagePair(readPhoneTags(ime), readKeyboardTags(ime));
        if (pair != null) {
            String first = pair[0];
            String second = pair[1];
            row.addChip("Translate", v -> onActionClicked(v, TextActions.Action.TRANSLATE, first, second));
        }
    }

    private void onRowCancelClicked(View button) {
        button.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
        if (working) {
            cancelActiveRequest();
            ActionRowLayout row = rowRef.get();
            if (row != null) {
                row.showChips();
                resetAutoCloseTimer();
            }
            return;
        }
        closeRowMain();
    }

    private void onRowTouched() {
        if (!working && rowRef.get() != null) {
            resetAutoCloseTimer();
        }
    }

    private void onMessageDismissed() {
        mainHandler.removeCallbacks(messageHideRunnable);
        ActionRowLayout row = rowRef.get();
        if (row != null && !working) {
            row.showChips();
            resetAutoCloseTimer();
        }
    }

    private void onMessageTimeout() {
        ActionRowLayout row = rowRef.get();
        if (row != null && !working) {
            row.showChips();
            resetAutoCloseTimer();
        }
    }

    private void onAutoClose() {
        if (!working) {
            closeRowMain();
        }
    }

    private void resetAutoCloseTimer() {
        mainHandler.removeCallbacks(autoCloseRunnable);
        if (!working && rowRef.get() != null) {
            mainHandler.postDelayed(autoCloseRunnable, AUTO_CLOSE_MS);
        }
    }

    private void closeRowMain() {
        mainHandler.removeCallbacks(autoCloseRunnable);
        mainHandler.removeCallbacks(messageHideRunnable);
        cancelActiveRequest();
        ActionRowLayout row = rowRef.get();
        rowRef = new WeakReference<>(null);
        barTouch.remove(row);
        barTouch.setOnKeysTouched(null);
        if (row != null) {
            row.stopBreathing();
            removeViewFromParent(row);
        }
    }

    private void closeRowDetached(ActionRowLayout detached) {
        mainHandler.removeCallbacks(autoCloseRunnable);
        mainHandler.removeCallbacks(messageHideRunnable);
        cancelActiveRequest();
        rowRef = new WeakReference<>(null);
        barTouch.remove(detached);
        barTouch.setOnKeysTouched(null);
        detached.stopBreathing();
        mainHandler.post(() -> removeViewFromParent(detached));
    }

    private void onAddKeyClicked(View button) {
        button.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
        try {
            Context ctx = button.getContext();
            Intent intent = new Intent()
                    .setClassName("io.github.leekin2.xgboard", "io.github.leekin2.xgboard.MainActivity")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    .putExtra("open_translate_key", true);
            ctx.startActivity(intent);
        } catch (Throwable ignored) { }
        closeRowMain();
    }

    // ---------------------------------------------------------------- text actions & undo

    private void onActionClicked(View button, TextActions.Action action, String first, String second) {
        button.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
        ActionRowLayout row = rowRef.get();
        if (row == null || working) return;

        TranslateClient.Config cfg = TranslateEngine.readConfig(prefsSupplier.get());
        if (cfg == null) {
            showRowMessage("Check your Gemini key in XGboard");
            return;
        }

        ExtractedText et = readExtractedText();
        if (et == null || et.text == null) {
            showRowMessage("Does not work in this field");
            return;
        }

        int selStart = et.selectionStart;
        int selEnd = et.selectionEnd;
        boolean hasSelection = selStart >= 0 && selEnd >= 0 && selStart != selEnd;
        int rawStart = hasSelection ? Math.min(selStart, selEnd) : 0;
        int rawEnd = hasSelection ? Math.max(selStart, selEnd) : et.text.length();

        int[] range = TextActions.core(et.text, rawStart, rawEnd);
        if (range == null) {
            showRowMessage("Write something first");
            return;
        }

        String source = et.text.subSequence(range[0], range[1]).toString();
        if (source.length() > MAX_TEXT_CHARS) {
            showRowMessage("The text is too long");
            return;
        }

        String fullText = et.text.toString();
        int origStartOffset = et.startOffset;
        int fieldFrom = origStartOffset + range[0];
        int fieldTo = origStartOffset + range[1];
        String systemPrompt = TextActions.systemPrompt(action, first, second);

        int myRun = ++runId;
        TranslateClient.Call call = new TranslateClient.Call();
        activeCall = call;
        working = true;
        mainHandler.removeCallbacks(autoCloseRunnable);
        mainHandler.removeCallbacks(messageHideRunnable);
        row.showWorking();

        Thread worker = new Thread(() -> runActionRequest(
                myRun, cfg, systemPrompt, fullText, origStartOffset, fieldFrom, fieldTo, source, call),
                "xgboard-quick-action");
        worker.setDaemon(true);
        worker.start();
    }

    private void runActionRequest(int myRun, TranslateClient.Config cfg, String systemPrompt,
            String fullText, int origStartOffset, int fieldFrom, int fieldTo, String source,
            TranslateClient.Call call) {
        long startMs = SystemClock.elapsedRealtime();
        TranslateClient.Reply finalReply = TranslateClient.Reply.failed();
        try {
            List<String> models = cfg.models;
            for (int i = 0; i < models.size(); i++) {
                if (call.isCancelled()) {
                    finalReply = TranslateClient.Reply.cancelled();
                    break;
                }
                if (i > 0 && SystemClock.elapsedRealtime() - startMs >= FALLBACK_BUDGET_MS) {
                    break;
                }
                TranslateClient.Reply reply = TranslateClient.ask(
                        cfg, models.get(i), systemPrompt, source, READ_TIMEOUT_MS, call);
                finalReply = reply != null ? reply : TranslateClient.Reply.failed();
                if (finalReply.status == TranslateClient.Status.OK
                        || finalReply.status == TranslateClient.Status.BAD_KEY
                        || finalReply.status == TranslateClient.Status.CANCELLED) {
                    break;
                }
            }
        } catch (Throwable ignored) {
            finalReply = call.isCancelled()
                    ? TranslateClient.Reply.cancelled()
                    : TranslateClient.Reply.failed();
        }
        TranslateClient.Reply resultReply = finalReply;
        mainHandler.post(() -> onActionReply(
                myRun, fullText, origStartOffset, fieldFrom, fieldTo, source, resultReply));
    }

    private void onActionReply(int myRun, String fullText, int origStartOffset,
            int fieldFrom, int fieldTo, String source, TranslateClient.Reply reply) {
        if (myRun != runId) return;
        working = false;
        activeCall = null;

        ActionRowLayout row = rowRef.get();
        if (row == null || !row.isAttachedToWindow()) return;

        if (reply.status == TranslateClient.Status.CANCELLED) {
            row.showChips();
            resetAutoCloseTimer();
            return;
        }
        if (reply.status != TranslateClient.Status.OK) {
            if (reply.status == TranslateClient.Status.BAD_KEY) {
                showRowMessage("Check your Gemini key in XGboard");
            } else if (reply.status == TranslateClient.Status.LIMIT) {
                showRowMessage("Limit reached, try again later");
            } else {
                showRowMessage("No answer, try again");
            }
            return;
        }

        String result = TranslateClient.clean(source, reply.text);
        if (result.isEmpty()) {
            showRowMessage("No answer, try again");
            return;
        }
        if (result.equals(source)) {
            showRowMessage("Nothing to change");
            return;
        }

        InputConnection ic = currentInputConnection();
        ExtractedText etNow = readExtractedText(ic);
        if (ic == null || etNow == null || etNow.text == null
                || etNow.startOffset != origStartOffset
                || !fullText.equals(etNow.text.toString())) {
            showRowMessage("The text changed, nothing was replaced");
            return;
        }

        if (!replaceRange(ic, etNow, fieldFrom, fieldTo, result)) {
            showRowMessage("Does not work in this field");
            return;
        }

        hasUndo = true;
        undoFrom = fieldFrom;
        undoResult = result;
        undoSource = source;
        populateRowChips(row);
        row.showChips();
        resetAutoCloseTimer();
    }

    private void onUndoClicked(View button) {
        button.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
        ActionRowLayout row = rowRef.get();
        if (row == null || working || !hasUndo || undoResult == null || undoSource == null) return;

        InputConnection ic = currentInputConnection();
        ExtractedText etNow = readExtractedText(ic);
        if (ic == null || etNow == null || etNow.text == null) {
            showRowMessage("The text changed, nothing was replaced");
            return;
        }
        int localPos = undoFrom - etNow.startOffset;
        int endPos = localPos + undoResult.length();
        boolean matches = localPos >= 0
                && endPos <= etNow.text.length()
                && undoResult.equals(etNow.text.subSequence(localPos, endPos).toString());
        if (!matches) {
            showRowMessage("The text changed, nothing was replaced");
            return;
        }

        if (!replaceRange(ic, etNow, undoFrom, undoFrom + undoResult.length(), undoSource)) {
            showRowMessage("Does not work in this field");
            return;
        }
        clearUndo();
        populateRowChips(row);
        row.showChips();
        resetAutoCloseTimer();
    }

    private void clearUndo() {
        hasUndo = false;
        undoFrom = 0;
        undoResult = null;
        undoSource = null;
    }

    private void showRowMessage(String msgKey) {
        ActionRowLayout row = rowRef.get();
        if (row == null || !row.isAttachedToWindow()) return;
        mainHandler.removeCallbacks(messageHideRunnable);
        row.showMessage(msgKey);
        mainHandler.postDelayed(messageHideRunnable, MESSAGE_SHOW_MS);
        resetAutoCloseTimer();
    }

    private void cancelActiveRequest() {
        runId++;
        working = false;
        TranslateClient.Call call = activeCall;
        activeCall = null;
        if (call != null) {
            Thread t = new Thread(call::cancel, "xgboard-qa-cancel");
            t.setDaemon(true);
            t.start();
        }
    }

    private InputConnection currentInputConnection() {
        InputMethodService ime = imeRef.get();
        if (ime == null) return null;
        try {
            return ime.getCurrentInputConnection();
        } catch (Throwable ignored) {
            return null;
        }
    }

    private ExtractedText readExtractedText() {
        return readExtractedText(currentInputConnection());
    }

    private static ExtractedText readExtractedText(InputConnection ic) {
        if (ic == null) return null;
        try {
            return ic.getExtractedText(new ExtractedTextRequest(), 0);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private boolean replaceRange(InputConnection ic, ExtractedText now, int from, int to,
            String text) {
        int end = from + text.length();
        try {
            // Only blanks behind it: go to the very end, so the next word does not land before them.
            int rest = to - now.startOffset;
            int blanks = TextActions.core(now.text, rest, now.text.length()) == null
                    ? now.text.length() - rest : 0;
            ic.beginBatchEdit();
            try {
                ic.finishComposingText();
                ic.setSelection(from, to);
                ic.commitText(text, 1);
                if (blanks > 0) {
                    end += blanks;
                    ic.setSelection(end, end);
                }
            } finally {
                ic.endBatchEdit();
            }
        } catch (Throwable ignored) {
            return false;
        }
        tellKeyboard(now, from, end);
        return true;
    }

    /**
     * An app reports nothing when the cursor ends up where it was before, and Gboard would go on
     * with the word it still remembers and write it over the answer. So it hears of a small move
     * of the cursor, the same way it does from an app, and reads the text again.
     */
    private void tellKeyboard(ExtractedText before, int from, int end) {
        InputMethodService ime = imeRef.get();
        if (ime == null) return;
        try {
            ime.onUpdateSelection(before.startOffset + before.selectionStart,
                    before.startOffset + before.selectionEnd, from, from, -1, -1);
            ime.onUpdateSelection(from, from, end, end, -1, -1);
        } catch (Throwable ignored) { }
    }

    // ---------------------------------------------------------------- environment helpers

    private static View decorOf(InputMethodService ime) {
        if (ime == null) return null;
        try {
            Dialog dlg = ime.getWindow();
            Window win = dlg != null ? dlg.getWindow() : null;
            return win != null ? win.getDecorView() : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static boolean isFieldAllowed(InputMethodService ime) {
        if (ime == null) return false;
        EditorInfo ei;
        try {
            ei = ime.getCurrentInputEditorInfo();
        } catch (Throwable ignored) {
            return false;
        }
        if (ei == null) return false;
        int inputType = ei.inputType;
        if ((inputType & InputType.TYPE_MASK_CLASS) != InputType.TYPE_CLASS_TEXT) {
            return false;
        }
        int variation = inputType & InputType.TYPE_MASK_VARIATION;
        if (variation == InputType.TYPE_TEXT_VARIATION_PASSWORD
                || variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                || variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD) {
            return false;
        }
        if ((ei.imeOptions & EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) != 0) {
            return false;
        }
        try {
            KeyguardManager km = ime.getSystemService(KeyguardManager.class);
            if (km != null && km.isKeyguardLocked()) {
                return false;
            }
        } catch (Throwable ignored) {
            return false;
        }
        return true;
    }

    private static ViewGroup findHeaderHost(View root) {
        if (root == null || !root.isShown()) return null;
        if (root instanceof ViewGroup vg
                && HEADER_TAG.equals(root.getTag())
                && root.getClass().getName().endsWith("SoftKeyboardView")) {
            return vg;
        }
        if (root instanceof ViewGroup vg) {
            for (int i = 0, n = vg.getChildCount(); i < n; i++) {
                ViewGroup found = findHeaderHost(vg.getChildAt(i));
                if (found != null) return found;
            }
        }
        return null;
    }

    private static View findByClassSuffix(View root, String suffix) {
        if (root == null) return null;
        if (root.getClass().getName().endsWith(suffix)) return root;
        if (root instanceof ViewGroup vg) {
            for (int i = 0, n = vg.getChildCount(); i < n; i++) {
                View found = findByClassSuffix(vg.getChildAt(i), suffix);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static List<String> readPhoneTags(Context ctx) {
        List<String> out = new ArrayList<>(4);
        try {
            LocaleList locales = ctx != null
                    ? ctx.getResources().getConfiguration().getLocales()
                    : LocaleList.getAdjustedDefault();
            if (locales != null) {
                for (int i = 0; i < locales.size(); i++) {
                    Locale loc = locales.get(i);
                    if (loc != null) {
                        String tag = loc.toLanguageTag();
                        if (tag != null && !tag.isEmpty()) out.add(tag);
                    }
                }
            }
        } catch (Throwable ignored) { }
        if (out.isEmpty()) {
            Locale def = Locale.getDefault();
            if (def != null) out.add(def.toLanguageTag());
        }
        return out;
    }

    private static List<String> readKeyboardTags(InputMethodService ime) {
        List<String> out = new ArrayList<>(4);
        if (ime == null) return out;
        try {
            InputMethodManager imm = ime.getSystemService(InputMethodManager.class);
            if (imm == null) return out;
            addSubtypeTag(imm.getCurrentInputMethodSubtype(), out);
            InputMethodInfo gboardInfo = null;
            String myPkg = ime.getPackageName();
            List<InputMethodInfo> enabledList = imm.getEnabledInputMethodList();
            if (enabledList != null) {
                for (InputMethodInfo info : enabledList) {
                    if (info != null && myPkg.equals(info.getPackageName())) {
                        gboardInfo = info;
                        break;
                    }
                }
            }
            List<InputMethodSubtype> subtypes = imm.getEnabledInputMethodSubtypeList(gboardInfo, true);
            if (subtypes != null) {
                for (InputMethodSubtype st : subtypes) {
                    addSubtypeTag(st, out);
                }
            }
        } catch (Throwable ignored) { }
        return out;
    }

    private static void addSubtypeTag(InputMethodSubtype st, List<String> out) {
        if (st == null) return;
        String tag = st.getLanguageTag();
        if (tag == null || tag.isEmpty()) {
            tag = st.getLocale();
        }
        if (tag != null && !tag.isEmpty()) {
            out.add(tag);
        }
    }

    private static void removeViewFromParent(View v) {
        if (v == null) return;
        ViewParent p = v.getParent();
        if (p instanceof ViewGroup vg) {
            vg.removeView(v);
        }
    }

    private static void setInvisible(View v) {
        if (v != null && v.getVisibility() != View.INVISIBLE) {
            v.setVisibility(View.INVISIBLE);
        }
    }

    private static int effectiveWidth(View v) {
        int w = v.getWidth();
        if (w > 0) return w;
        ViewGroup.LayoutParams lp = v.getLayoutParams();
        return lp != null && lp.width > 0 ? lp.width : 0;
    }

    private static int effectiveHeight(View v) {
        int h = v.getHeight();
        if (h > 0) return h;
        ViewGroup.LayoutParams lp = v.getLayoutParams();
        return lp != null && lp.height > 0 ? lp.height : 0;
    }

    private static float clampY(float ty, int rootH, int btnH) {
        if (btnH >= rootH) return (rootH - btnH) * 0.5f;
        if (ty < 0f) return 0f;
        return Math.min(ty, rootH - btnH);
    }

    private static float effectiveAlpha(View v, ViewGroup stopAt) {
        if (v == null) return 0f;
        float alpha = 1f;
        View cur = v;
        for (int depth = 0; depth < 8 && cur != null && cur != stopAt; depth++) {
            alpha *= cur.getAlpha();
            if (alpha <= 0.05f) return alpha;
            ViewParent p = cur.getParent();
            cur = p instanceof View pv ? pv : null;
        }
        return alpha;
    }

    // ---------------------------------------------------------------- overlay row & chips

    private static final class ChipView extends TextView {
        ChipView(Context context) {
            super(context);
        }

        @Override
        public CharSequence getAccessibilityClassName() {
            return Button.class.getName();
        }
    }

    private static final class ActionRowLayout extends BarOverlay {
        private static final Typeface MEDIUM_TYPEFACE =
                Typeface.create("sans-serif-medium", Typeface.NORMAL);

        private final int textColor;
        private final Spot cancelSpot;
        private final Runnable onTouched;
        private final Runnable onMessageTap;
        private final BarIcon cancelButton;
        private final HorizontalScrollView scrollView;
        private final LinearLayout chipsLayout;
        private final TextView statusLabel;

        private ObjectAnimator breathAnimator;
        private int currentBarH;
        private boolean messageActive;
        private boolean scrollToFirst;

        ActionRowLayout(Context context, int color, Spot cancelSpot,
                OnClickListener onCancel, Runnable onTouched, Runnable onMessageTap) {
            super(context);
            this.textColor = color;
            this.cancelSpot = cancelSpot;
            this.onTouched = onTouched;
            this.onMessageTap = onMessageTap;

            int maxSide = BarIcon.dp(context, 44f);
            cancelButton = BarIcon.createIconButton(context, BarIcon.Symbol.CANCEL, "Cancel");
            cancelButton.setIconColor(color);
            cancelButton.setOnClickListener(onCancel);
            addView(cancelButton, new LayoutParams(maxSide, maxSide, Gravity.TOP | Gravity.LEFT));

            scrollView = new HorizontalScrollView(context);
            scrollView.setHorizontalScrollBarEnabled(false);
            scrollView.setOverScrollMode(View.OVER_SCROLL_NEVER);
            scrollView.setHorizontalFadingEdgeEnabled(true);
            scrollView.setFadingEdgeLength(BarIcon.dp(context, 16f));
            scrollView.setFillViewport(false);
            scrollView.setBackground(null);

            chipsLayout = new LinearLayout(context);
            chipsLayout.setOrientation(LinearLayout.HORIZONTAL);
            chipsLayout.setGravity(Gravity.CENTER_VERTICAL);
            scrollView.addView(chipsLayout, new LayoutParams(
                    LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER_VERTICAL));
            addView(scrollView, new LayoutParams(0, LayoutParams.MATCH_PARENT, Gravity.TOP | Gravity.LEFT));

            // Keep clickable=false so frosted glass does not wrap the status text in a chip pill;
            // taps during a message are handled by an OnTouchListener instead.
            statusLabel = new TextView(context);
            statusLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
            statusLabel.setTextColor(color);
            statusLabel.setSingleLine(true);
            statusLabel.setEllipsize(TextUtils.TruncateAt.END);
            statusLabel.setGravity(Gravity.CENTER);
            statusLabel.setClickable(false);
            statusLabel.setFocusable(false);
            statusLabel.setVisibility(View.GONE);
            statusLabel.setOnTouchListener((v, ev) -> {
                if (!messageActive) return false;
                int action = ev.getActionMasked();
                if (action == MotionEvent.ACTION_DOWN) return true;
                if (action == MotionEvent.ACTION_UP) {
                    if (ev.getX() >= 0f && ev.getX() < v.getWidth()
                            && ev.getY() >= 0f && ev.getY() < v.getHeight()) {
                        v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                        if (this.onMessageTap != null) this.onMessageTap.run();
                    }
                    return true;
                }
                return action == MotionEvent.ACTION_MOVE || action == MotionEvent.ACTION_CANCEL;
            });
            addView(statusLabel, new LayoutParams(0, LayoutParams.MATCH_PARENT, Gravity.TOP | Gravity.LEFT));
        }

        void clearChips() {
            chipsLayout.removeAllViews();
            scrollToFirst = true;
        }

        void addChip(String labelKey, OnClickListener listener) {
            Context ctx = getContext();
            ChipView chip = new ChipView(ctx);
            chip.setText(BarIcon.label(ctx, labelKey));
            chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
            chip.setTypeface(MEDIUM_TYPEFACE);
            chip.setTextColor(textColor);
            chip.setSingleLine(true);
            chip.setGravity(Gravity.CENTER);
            int padH = BarIcon.dp(ctx, 14f);
            chip.setPadding(padH, 0, padH, 0);
            chip.setBackground(makeChipBackground(ctx, textColor));
            chip.setClickable(true);
            chip.setFocusable(true);
            chip.setOnClickListener(listener);

            int chipH = computeChipHeight(ctx, currentBarH);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, chipH);
            if (chipsLayout.getChildCount() > 0) {
                lp.setMarginStart(BarIcon.dp(ctx, 6f));
            }
            chipsLayout.addView(chip, lp);
        }

        void showChips() {
            messageActive = false;
            stopBreathing();
            statusLabel.setVisibility(View.GONE);
            scrollView.setVisibility(View.VISIBLE);
        }

        void showWorking() {
            messageActive = false;
            stopBreathing();
            scrollView.setVisibility(View.GONE);
            statusLabel.setText(BarIcon.label(getContext(), "Working…"));
            statusLabel.setAlpha(1f);
            statusLabel.setVisibility(View.VISIBLE);
            ObjectAnimator anim = ObjectAnimator.ofFloat(statusLabel, View.ALPHA, 1f, 0.45f);
            anim.setDuration(750L);
            anim.setRepeatMode(ValueAnimator.REVERSE);
            anim.setRepeatCount(ValueAnimator.INFINITE);
            breathAnimator = anim;
            anim.start();
        }

        void showMessage(String msgKey) {
            messageActive = true;
            stopBreathing();
            scrollView.setVisibility(View.GONE);
            statusLabel.setText(BarIcon.label(getContext(), msgKey));
            statusLabel.setAlpha(1f);
            statusLabel.setVisibility(View.VISIBLE);
        }

        void stopBreathing() {
            ObjectAnimator anim = breathAnimator;
            breathAnimator = null;
            if (anim != null) {
                try {
                    anim.cancel();
                } catch (Throwable ignored) { }
            }
            statusLabel.setAlpha(1f);
        }

        @Override
        public boolean dispatchTouchEvent(MotionEvent ev) {
            if (onTouched != null) {
                try {
                    onTouched.run();
                } catch (Throwable ignored) { }
            }
            return super.dispatchTouchEvent(ev);
        }

        /** "Undo" is the first chip; it has to be in view even if the row was scrolled before. */
        @Override
        protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
            super.onLayout(changed, left, top, right, bottom);
            if (scrollToFirst && scrollView.getVisibility() == View.VISIBLE && chipsLayout.getWidth() > 0) {
                scrollToFirst = false;
                boolean rtl = scrollView.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
                scrollView.scrollTo(rtl ? chipsLayout.getWidth() : 0, 0);
            }
        }

        @Override
        protected void onDetachedFromWindow() {
            stopBreathing();
            super.onDetachedFromWindow();
        }

        @Override
        protected void layoutOverlay(int barW, int barH) {
            if (barW <= 0 || barH <= 0) return;
            currentBarH = barH;
            int side = iconSide(getContext(), barH);
            int cancelLeft = placeIcon(cancelButton, barW, barH, cancelSpot);

            int endPad = BarIcon.dp(getContext(), 8f);
            int areaLeft;
            int areaWidth;
            if (!cancelSpot.fromRight) {
                areaLeft = cancelLeft + side;
                areaWidth = Math.max(0, barW - endPad - areaLeft);
            } else {
                areaLeft = endPad;
                areaWidth = Math.max(0, cancelLeft - areaLeft);
            }

            updateAreaBounds(scrollView, areaLeft, areaWidth, barH);
            updateAreaBounds(statusLabel, areaLeft, areaWidth, barH);

            int chipH = computeChipHeight(getContext(), barH);
            for (int i = 0, n = chipsLayout.getChildCount(); i < n; i++) {
                View child = chipsLayout.getChildAt(i);
                if (child.getLayoutParams() instanceof LinearLayout.LayoutParams lp && lp.height != chipH) {
                    lp.height = chipH;
                    child.setLayoutParams(lp);
                }
            }
        }

        private static void updateAreaBounds(View view, int left, int width, int height) {
            if (!(view.getLayoutParams() instanceof LayoutParams lp)) return;
            if (lp.gravity != (Gravity.TOP | Gravity.LEFT)
                    || lp.leftMargin != left
                    || lp.topMargin != 0
                    || lp.width != width
                    || lp.height != height) {
                lp.gravity = Gravity.TOP | Gravity.LEFT;
                lp.leftMargin = left;
                lp.topMargin = 0;
                lp.width = width;
                lp.height = height;
                view.setLayoutParams(lp);
            }
        }

        private static int computeChipHeight(Context ctx, int barH) {
            int maxH = BarIcon.dp(ctx, 36f);
            if (barH <= 0) return maxH;
            int minBarH = BarIcon.dp(ctx, 44f);
            if (barH >= minBarH) return maxH;
            return Math.min(maxH, Math.max(1, barH - BarIcon.dp(ctx, 8f)));
        }

        private static RippleDrawable makeChipBackground(Context ctx, int textColor) {
            float radius = BarIcon.dp(ctx, 18f);
            int fillColor = (textColor & 0x00FFFFFF) | (Math.round(255f * 0.12f) << 24);
            GradientDrawable bg = new GradientDrawable();
            bg.setShape(GradientDrawable.RECTANGLE);
            bg.setCornerRadius(radius);
            bg.setColor(fillColor);

            GradientDrawable mask = new GradientDrawable();
            mask.setShape(GradientDrawable.RECTANGLE);
            mask.setCornerRadius(radius);
            mask.setColor(Color.WHITE);

            int rippleColor = (textColor & 0x00FFFFFF) | (0x24 << 24);
            return new RippleDrawable(ColorStateList.valueOf(rippleColor), bg, mask);
        }
    }
}
