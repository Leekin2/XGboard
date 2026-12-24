package io.github.leekin2.xgboard.visual;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.os.UserManager;
import android.view.View;
import io.github.leekin2.xgboard.DeviceCapabilities;
import io.github.leekin2.xgboard.GlassPrefs;
import io.github.leekin2.xgboard.Prefs;
import io.github.leekin2.xgboard.xiaomi.XiaomiHyperMaterial;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Immutable configuration snapshot for the XGboard liquid-glass visual & motion engine.
 *
 * <p>Reads from {@link GlassPrefs} (LSPosed remote preferences) with live change listening so
 * draw and PreDraw hot paths incur zero {@link SharedPreferences} locking and zero allocations.
 */
public final class GlassVisualConfig {
    private static final long SYSTEM_STATE_CACHE_MS = 1000L;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final AtomicInteger VERSION = new AtomicInteger(1);
    private static final AtomicBoolean WATCHER_REGISTERED = new AtomicBoolean(false);

    private static volatile GlassVisualConfig sCached;
    private static volatile long sLastSystemCheckMs;
    private static volatile boolean sUserUnlocked;

    private static final SharedPreferences.OnSharedPreferenceChangeListener PREFS_LISTENER =
            (sp, key) -> {
                if (key == null || isRelevantKey(key)) {
                    VERSION.incrementAndGet();
                    sCached = null;
                    sLastSystemCheckMs = 0L;
                    MAIN.post(() -> {
                        GlassMotionRuntime.resetAll();
                        GlassContourShader.clearCache();
                        GlassVisualRuntime.refreshAllSessions();
                        GlassPopupRuntime.refreshActivePopups();
                    });
                }
            };

    public final int version;
    public final boolean prefsAttached;
    public final boolean glassEnabled;
    public final int glassBlur;
    public final boolean liquidKeys;
    public final boolean keyContour;
    public final boolean springPress;
    public final boolean touchSpotlight;
    public final boolean neighborGlow;
    public final boolean glassPopups;
    public final boolean vectorIcons;
    public final boolean writingToolsGradient;
    public final boolean spacebarGLogo;
    public final boolean spacebarWaveform;
    public final boolean hideSubLabels;
    public final boolean rightAlignToolbar;
    public final boolean powerSaveMode;
    public final boolean reducedMotion;
    public final int contourIntensity;
    public final int keyCornerDp;
    public final int enterAccentMode;
    public final int springStrength;
    public final int keyFontScale;

    private GlassVisualConfig(
            int version,
            boolean prefsAttached,
            boolean glassEnabled,
            int glassBlur,
            boolean liquidKeys,
            boolean keyContour,
            boolean springPress,
            boolean touchSpotlight,
            boolean neighborGlow,
            boolean glassPopups,
            boolean vectorIcons,
            boolean writingToolsGradient,
            boolean spacebarGLogo,
            boolean spacebarWaveform,
            boolean hideSubLabels,
            boolean rightAlignToolbar,
            boolean powerSaveMode,
            boolean reducedMotion,
            int contourIntensity,
            int keyCornerDp,
            int enterAccentMode,
            int springStrength,
            int keyFontScale) {
        this.version = version;
        this.prefsAttached = prefsAttached;
        this.glassEnabled = glassEnabled;
        this.glassBlur = glassBlur;
        this.liquidKeys = liquidKeys;
        this.keyContour = keyContour;
        this.springPress = springPress;
        this.touchSpotlight = touchSpotlight;
        this.neighborGlow = neighborGlow;
        this.glassPopups = glassPopups;
        this.vectorIcons = vectorIcons;
        this.writingToolsGradient = writingToolsGradient;
        this.spacebarGLogo = spacebarGLogo;
        this.spacebarWaveform = spacebarWaveform;
        this.hideSubLabels = hideSubLabels;
        this.rightAlignToolbar = rightAlignToolbar;
        this.powerSaveMode = powerSaveMode;
        this.reducedMotion = reducedMotion;
        this.contourIntensity = contourIntensity;
        this.keyCornerDp = keyCornerDp;
        this.enterAccentMode = enterAccentMode;
        this.springStrength = springStrength;
        this.keyFontScale = keyFontScale;
    }

    /** Returns the cached immutable snapshot, refreshing dynamic OS flags at most once per second. */
    public static GlassVisualConfig current(Context ctx) {
        ensurePrefsWatcher();
        int ver = VERSION.get();
        boolean attached = GlassPrefs.isAttached();
        long now = SystemClock.uptimeMillis();
        GlassVisualConfig local = sCached;
        if (local != null
                && local.version == ver
                && local.prefsAttached == attached
                && (now - sLastSystemCheckMs) < SYSTEM_STATE_CACHE_MS) {
            return local;
        }

        boolean powerSave = queryPowerSave(ctx);
        boolean reduced = queryReducedMotion();
        sLastSystemCheckMs = now;

        if (local != null
                && local.version == ver
                && local.prefsAttached == attached
                && local.powerSaveMode == powerSave
                && local.reducedMotion == reduced) {
            return local;
        }

        boolean motionRestrictedNow = (powerSave || reduced)
                && (local == null || (!local.powerSaveMode && !local.reducedMotion));

        if (local != null && local.version == ver) {
            ver = VERSION.incrementAndGet();
        }

        SharedPreferences sp = GlassPrefs.get();
        DeviceCapabilities caps = DeviceCapabilities.of(ctx);

        boolean glassOn = Prefs.isEffectiveEnabled(sp, Prefs.GLASS, caps);
        int blurStrength = Prefs.effectiveInt(sp, Prefs.GLASS_BLUR);
        boolean liquidOn = Prefs.isEffectiveEnabled(sp, Prefs.LIQUID_KEYS, caps);
        boolean contourOn = liquidOn && Prefs.isEffectiveEnabled(sp, Prefs.KEY_CONTOUR, caps);
        boolean springOn = Prefs.isEffectiveEnabled(sp, Prefs.SPRING_PRESS, caps);
        boolean spotlightOn = liquidOn && Prefs.isEffectiveEnabled(sp, Prefs.TOUCH_SPOTLIGHT, caps);
        boolean neighborOn = liquidOn && Prefs.isEffectiveEnabled(sp, Prefs.NEIGHBOR_GLOW, caps);
        boolean popupsOn = Prefs.isEffectiveEnabled(sp, Prefs.GLASS_POPUPS, caps);
        boolean iconsOn = Prefs.isEffectiveEnabled(sp, Prefs.VECTOR_ICONS, caps);
        boolean wtGradientOn = iconsOn && Prefs.isEffectiveEnabled(sp, Prefs.WRITING_TOOLS_GRADIENT, caps);
        boolean waveformOn = Prefs.isEffectiveEnabled(sp, Prefs.SPACEBAR_WAVEFORM, caps);
        boolean gLogoOn = !waveformOn && Prefs.isEffectiveEnabled(sp, Prefs.SPACEBAR_G_LOGO, caps);
        boolean hideSub = Prefs.isEffectiveEnabled(sp, Prefs.HIDE_SUB_LABELS, caps);
        boolean rightToolbar = Prefs.isEffectiveEnabled(sp, Prefs.RIGHT_ALIGN_TOOLBAR, caps);

        int contourPct = Prefs.effectiveInt(sp, Prefs.CONTOUR_INTENSITY);
        int cornerDp = Prefs.effectiveInt(sp, Prefs.KEY_CORNER_DP);
        int accentMode = Prefs.effectiveInt(sp, Prefs.ENTER_ACCENT_MODE);
        int springLvl = Prefs.effectiveInt(sp, Prefs.SPRING_STRENGTH);
        int fontScale = Prefs.effectiveInt(sp, Prefs.KEY_FONT_SCALE);

        GlassVisualConfig next = new GlassVisualConfig(
                ver,
                attached,
                glassOn,
                blurStrength,
                liquidOn,
                contourOn,
                springOn,
                spotlightOn,
                neighborOn,
                popupsOn,
                iconsOn,
                wtGradientOn,
                gLogoOn,
                waveformOn,
                hideSub,
                rightToolbar,
                powerSave,
                reduced,
                contourPct,
                cornerDp,
                accentMode,
                springLvl,
                fontScale
        );
        sCached = next;
        if (motionRestrictedNow) {
            if (Looper.myLooper() == Looper.getMainLooper()) {
                GlassMotionRuntime.resetAll();
            } else {
                MAIN.post(GlassMotionRuntime::resetAll);
            }
        }
        return next;
    }

    /** Forces power-save and reduced-motion flags to re-check on the next {@link #current} call. */
    public static void invalidateRuntimeFlags() {
        sLastSystemCheckMs = 0L;
    }

    /** True when the user's credential-encrypted storage is unlocked (latched once true). */
    public static boolean isUserUnlocked(Context context) {
        if (sUserUnlocked) return true;
        if (context == null) return false;
        try {
            UserManager um = context.getSystemService(UserManager.class);
            if (um != null && um.isUserUnlocked()) {
                sUserUnlocked = true;
                return true;
            }
            return false;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** True when at least one visual styling feature handled by {@link GlassVisualRuntime} is active. */
    public boolean isAnyVisualFeatureActive() {
        return glassEnabled
                || liquidKeys
                || isEnterAccentActive()
                || vectorIcons
                || writingToolsGradient
                || spacebarGLogo
                || spacebarWaveform
                || hideSubLabels
                || rightAlignToolbar
                || keyFontScale != Prefs.DEFAULT_KEY_FONT_SCALE;
    }

    /** True when Enter/Search should render with the dynamic or fixed accent drawable. */
    public boolean isEnterAccentActive() {
        return enterAccentMode != Prefs.ENTER_ACCENT_GLASS && (liquidKeys || glassEnabled);
    }

    /** True when floating glass popups can use real cross-window blur instead of opaque fallback. */
    public boolean isPopupBlurAvailable() {
        return glassEnabled
                && glassBlur > 0
                && !powerSaveMode
                && XiaomiHyperMaterial.isSystemBlurEnabledNow();
    }

    /** True when at least one motion/glow effect is enabled and permitted by power/accessibility settings. */
    public boolean isAnyMotionFeatureActive() {
        if (powerSaveMode || reducedMotion) return false;
        return springPress || touchSpotlight || neighborGlow;
    }

    /** Effective contour intensity multiplier in {@code [0f..1f]}. */
    public float contourIntensityFraction() {
        if (!keyContour || contourIntensity <= 0) return 0f;
        return Math.max(0f, Math.min(1f, contourIntensity / 100f));
    }

    /**
     * Resolves active keyboard dark/light polarity from {@link XiaomiHyperMaterial} when glass
     * backdrop is active, then falls back to the view context's active theme {@code uiMode} and
     * system night mode.
     */
    public boolean isDarkMode(View view) {
        if (glassEnabled && XiaomiHyperMaterial.isAnyActive()) {
            Boolean detected = XiaomiHyperMaterial.getDetectedDarkMode(view);
            if (detected != null) {
                return detected;
            }
        }
        return resolveUiModeDark(view);
    }

    /**
     * Zero-lock, zero-allocation polarity read for the 120Hz/144Hz PreDraw steady-state fast path.
     */
    public boolean isDarkModeFast(View view, boolean hyperActive) {
        if (glassEnabled && hyperActive) {
            Boolean detected = XiaomiHyperMaterial.getDetectedDarkMode();
            if (detected != null) {
                return detected;
            }
        }
        return resolveUiModeDark(view);
    }

    private static boolean resolveUiModeDark(View view) {
        if (view != null) {
            try {
                Context ctx = view.getContext();
                if (ctx != null) {
                    int uiMode = ctx.getResources().getConfiguration().uiMode
                            & Configuration.UI_MODE_NIGHT_MASK;
                    return uiMode == Configuration.UI_MODE_NIGHT_YES;
                }
            } catch (Throwable ignored) { }
        }
        try {
            int sysMode = Resources.getSystem().getConfiguration().uiMode
                    & Configuration.UI_MODE_NIGHT_MASK;
            return sysMode == Configuration.UI_MODE_NIGHT_YES;
        } catch (Throwable ignored) {
            return true;
        }
    }

    private static void ensurePrefsWatcher() {
        if (WATCHER_REGISTERED.get()) return;
        if (!WATCHER_REGISTERED.compareAndSet(false, true)) return;
        try {
            GlassPrefs.get().registerOnSharedPreferenceChangeListener(PREFS_LISTENER);
        } catch (Throwable ignored) {
            WATCHER_REGISTERED.set(false);
        }
    }

    private static boolean isRelevantKey(String key) {
        return Prefs.GLASS.equals(key)
                || Prefs.GLASS_BLUR.equals(key)
                || Prefs.GLASS_THEME.equals(key)
                || Prefs.LIQUID_KEYS.equals(key)
                || Prefs.KEY_CONTOUR.equals(key)
                || Prefs.CONTOUR_INTENSITY.equals(key)
                || Prefs.KEY_CORNER_DP.equals(key)
                || Prefs.ENTER_ACCENT_MODE.equals(key)
                || Prefs.SPRING_PRESS.equals(key)
                || Prefs.SPRING_STRENGTH.equals(key)
                || Prefs.TOUCH_SPOTLIGHT.equals(key)
                || Prefs.NEIGHBOR_GLOW.equals(key)
                || Prefs.GLASS_POPUPS.equals(key)
                || Prefs.VECTOR_ICONS.equals(key)
                || Prefs.WRITING_TOOLS_GRADIENT.equals(key)
                || Prefs.SPACEBAR_G_LOGO.equals(key)
                || Prefs.SPACEBAR_WAVEFORM.equals(key)
                || Prefs.HIDE_SUB_LABELS.equals(key)
                || Prefs.RIGHT_ALIGN_TOOLBAR.equals(key)
                || Prefs.KEY_FONT_SCALE.equals(key);
    }

    private static boolean queryPowerSave(Context context) {
        if (context == null) return false;
        try {
            PowerManager pm = context.getSystemService(PowerManager.class);
            return pm != null && pm.isPowerSaveMode();
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean queryReducedMotion() {
        try {
            return ValueAnimator.getDurationScale() <= 0.01f;
        } catch (Throwable ignored) {
            return false;
        }
    }
}
