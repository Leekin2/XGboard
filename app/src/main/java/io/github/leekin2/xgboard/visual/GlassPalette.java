package io.github.leekin2.xgboard.visual;

import android.content.Context;
import android.graphics.Color;
import io.github.leekin2.xgboard.Prefs;

/**
 * Resolved dark/light color, glass key fill, popup, and optical contour tokens for the active
 * keyboard theme and {@link GlassVisualConfig}.
 *
 * <p>Cached by {@code (dark, configVersion, glassEnabled, enterAccentMode, rawMonet)} so repeated
 * calls across layout/popup passes allocate nothing in steady state.
 */
public final class GlassPalette {
    // Contract fields shared across visual, popup, and icon runtimes.
    public final boolean dark;
    public final int popupFill;
    /**
     * For bubbles inside the keyboard window: nothing blurs the keys behind them, so the glass is
     * denser. The keys still shimmer through, but no longer compete with the pressed letter.
     */
    public final int popupInlineFill;
    public final int popupStroke;
    public final int popupText;
    public final int popupHighlightFill;
    public final int keyTextPrimary;
    public final int keyTextSecondary;
    public final int iconTint;
    public final int accentColor;
    public final int accentForeground;

    // Keycap, toolbar pill, chip, and AGSL contour tokens.
    public final int letterKeyFill;
    public final int modifierKeyFill;
    public final int modifierActivatedFill;
    public final int spaceKeyFill;
    public final int circlePillFill;
    public final int chipFill;
    public final float panelContourLineAlpha;
    public final float panelInnerGlowAlpha;
    public final float keyContourLineAlpha;
    public final float keyInnerGlowAlpha;
    public final float circleContourLineAlpha;
    public final float circleInnerGlowAlpha;
    public final float actionContourLineAlpha;
    public final float popupContourLineAlpha;
    public final float popupInnerGlowAlpha;
    public final int keyShadowColor;
    public final int configVersion;

    private static final Object CACHE_LOCK = new Object();
    private static GlassPalette sCached;
    private static boolean sCachedDark;
    private static int sCachedVersion = -1;
    private static boolean sCachedGlassEnabled;
    private static boolean sCachedBlurAvailable;
    private static boolean sCachedLiquidKeys;
    private static int sCachedEnterMode = -1;
    private static int sCachedRawMonet;

    private GlassPalette(
            boolean dark,
            int popupFill,
            int popupInlineFill,
            int popupStroke,
            int popupText,
            int popupHighlightFill,
            int keyTextPrimary,
            int keyTextSecondary,
            int iconTint,
            int accentColor,
            int accentForeground,
            int letterKeyFill,
            int modifierKeyFill,
            int modifierActivatedFill,
            int spaceKeyFill,
            int circlePillFill,
            int chipFill,
            float panelContourLineAlpha,
            float panelInnerGlowAlpha,
            float keyContourLineAlpha,
            float keyInnerGlowAlpha,
            float circleContourLineAlpha,
            float circleInnerGlowAlpha,
            float actionContourLineAlpha,
            float popupContourLineAlpha,
            float popupInnerGlowAlpha,
            int keyShadowColor,
            int configVersion) {
        this.dark = dark;
        this.popupFill = popupFill;
        this.popupInlineFill = popupInlineFill;
        this.popupStroke = popupStroke;
        this.popupText = popupText;
        this.popupHighlightFill = popupHighlightFill;
        this.keyTextPrimary = keyTextPrimary;
        this.keyTextSecondary = keyTextSecondary;
        this.iconTint = iconTint;
        this.accentColor = accentColor;
        this.accentForeground = accentForeground;
        this.letterKeyFill = letterKeyFill;
        this.modifierKeyFill = modifierKeyFill;
        this.modifierActivatedFill = modifierActivatedFill;
        this.spaceKeyFill = spaceKeyFill;
        this.circlePillFill = circlePillFill;
        this.chipFill = chipFill;
        this.panelContourLineAlpha = panelContourLineAlpha;
        this.panelInnerGlowAlpha = panelInnerGlowAlpha;
        this.keyContourLineAlpha = keyContourLineAlpha;
        this.keyInnerGlowAlpha = keyInnerGlowAlpha;
        this.circleContourLineAlpha = circleContourLineAlpha;
        this.circleInnerGlowAlpha = circleInnerGlowAlpha;
        this.actionContourLineAlpha = actionContourLineAlpha;
        this.popupContourLineAlpha = popupContourLineAlpha;
        this.popupInnerGlowAlpha = popupInnerGlowAlpha;
        this.keyShadowColor = keyShadowColor;
        this.configVersion = configVersion;
    }

    /** Resolves (or returns the cached) palette for the current theme polarity and config. */
    public static GlassPalette resolve(Context ctx, boolean dark, GlassVisualConfig cfg) {
        GlassVisualConfig effectiveCfg = cfg != null ? cfg : GlassVisualConfig.current(ctx);
        boolean blurAvailable = effectiveCfg.isPopupBlurAvailable();
        int rawMonet = effectiveCfg.enterAccentMode == Prefs.ENTER_ACCENT_DYNAMIC
                ? GlassHctColor.readSystemMonetAccent(ctx, dark)
                : 0;

        synchronized (CACHE_LOCK) {
            if (sCached != null
                    && sCachedDark == dark
                    && sCachedVersion == effectiveCfg.version
                    && sCachedGlassEnabled == effectiveCfg.glassEnabled
                    && sCachedBlurAvailable == blurAvailable
                    && sCachedLiquidKeys == effectiveCfg.liquidKeys
                    && sCachedEnterMode == effectiveCfg.enterAccentMode
                    && sCachedRawMonet == rawMonet) {
                return sCached;
            }
        }

        GlassPalette built = build(dark, effectiveCfg, blurAvailable, rawMonet);
        synchronized (CACHE_LOCK) {
            sCached = built;
            sCachedDark = dark;
            sCachedVersion = effectiveCfg.version;
            sCachedGlassEnabled = effectiveCfg.glassEnabled;
            sCachedBlurAvailable = blurAvailable;
            sCachedLiquidKeys = effectiveCfg.liquidKeys;
            sCachedEnterMode = effectiveCfg.enterAccentMode;
            sCachedRawMonet = rawMonet;
        }
        return built;
    }

    private static GlassPalette build(
            boolean dark, GlassVisualConfig cfg, boolean blurAvailable, int rawMonet) {
        float contourScale = cfg.contourIntensityFraction();
        float popupContourScale = cfg.liquidKeys
                ? contourScale
                : (Prefs.DEFAULT_CONTOUR_INTENSITY / 100f);
        boolean glassBackdrop = cfg.glassEnabled;
        boolean enterMatchesKeys = cfg.enterAccentMode == Prefs.ENTER_ACCENT_GLASS;

        if (dark) {
            int letterAlpha = glassBackdrop ? 40 : 54;
            int modAlpha = glassBackdrop ? 32 : 38;
            int activeAlpha = glassBackdrop ? 62 : 76;
            int spaceAlpha = glassBackdrop ? 38 : 50;
            int pillAlpha = glassBackdrop ? 36 : 46;
            int chipAlpha = glassBackdrop ? 34 : 42;

            int letterFill = Color.argb(letterAlpha, 0xF5, 0xF7, 0xFC);
            int modFill = Color.argb(modAlpha, 0xEE, 0xF2, 0xFA);
            int modActiveFill = Color.argb(activeAlpha, 0xF5, 0xF7, 0xFC);
            int spaceFill = Color.argb(spaceAlpha, 0xF5, 0xF7, 0xFC);
            int pillFill = Color.argb(pillAlpha, 0xF5, 0xF7, 0xFC);
            int chipFill = Color.argb(chipAlpha, 0xF5, 0xF7, 0xFC);

            int primaryText = 0xF2FFFFFF;
            int secondaryText = 0x9EFFFFFF;
            int accent = enterMatchesKeys
                    ? letterFill
                    : GlassHctColor.resolveEnterAccentFromRaw(cfg.enterAccentMode, rawMonet, true);
            int accentFg = enterMatchesKeys
                    ? primaryText
                    : GlassHctColor.contrastForeground(accent);

            // Keep popups visibly translucent liquid glass when blur is active (~56% dark, >=3.8:1
            // contrast even over white app headers), and raise to high-legibility frosted fill when
            // power-save / blur-off removes cross-window blur.
            int popupInlineFill = glassBackdrop ? 0xCC1C2026 : 0xE622252C;
            int popupFill = blurAvailable ? 0x8E1C2026 : popupInlineFill;
            int popupStroke = glassBackdrop ? 0x4CFFFFFF : 0x3DFFFFFF;
            int popupHighlight = blurAvailable ? 0x34FFFFFF : 0x30FFFFFF;

            return new GlassPalette(
                    true,
                    popupFill,
                    popupInlineFill,
                    popupStroke,
                    0xF8FFFFFF,
                    popupHighlight,
                    primaryText,
                    secondaryText,
                    primaryText,
                    accent,
                    accentFg,
                    letterFill,
                    modFill,
                    modActiveFill,
                    spaceFill,
                    pillFill,
                    chipFill,
                    (glassBackdrop ? 0.22f : 0.14f) * contourScale,
                    (glassBackdrop ? 0.036f : 0.022f) * contourScale,
                    (glassBackdrop ? 0.135f : 0.095f) * contourScale,
                    (glassBackdrop ? 0.058f : 0.036f) * contourScale,
                    (glassBackdrop ? 0.140f : 0.105f) * contourScale,
                    (glassBackdrop ? 0.058f : 0.038f) * contourScale,
                    (glassBackdrop ? 0.160f : 0.110f) * contourScale,
                    (glassBackdrop ? 0.240f : 0.140f) * popupContourScale,
                    (glassBackdrop ? 0.085f : 0.042f) * popupContourScale,
                    0x2A000000,
                    cfg.version
            );
        } else {
            int letterAlpha = glassBackdrop ? 220 : 244;
            int modAlpha = glassBackdrop ? 198 : 232;
            int spaceAlpha = glassBackdrop ? 224 : 246;
            int pillAlpha = glassBackdrop ? 216 : 240;
            int chipAlpha = glassBackdrop ? 206 : 236;

            int letterFill = Color.argb(letterAlpha, 0xEE, 0xF2, 0xF7);
            int modFill = Color.argb(modAlpha, 0xDA, 0xE0, 0xEB);
            int modActiveFill = Color.argb(246, 0xFF, 0xFF, 0xFF);
            int spaceFill = Color.argb(spaceAlpha, 0xEE, 0xF2, 0xF7);
            int pillFill = Color.argb(pillAlpha, 0xEA, 0xEF, 0xF7);
            int chipFill = Color.argb(chipAlpha, 0xEA, 0xEF, 0xF7);

            int primaryText = 0xE6000000;
            int secondaryText = 0x8A000000;
            int accent = enterMatchesKeys
                    ? letterFill
                    : GlassHctColor.resolveEnterAccentFromRaw(cfg.enterAccentMode, rawMonet, false);
            int accentFg = enterMatchesKeys
                    ? primaryText
                    : GlassHctColor.contrastForeground(accent);

            int popupInlineFill = glassBackdrop ? 0xE4F6F8FC : 0xF2FFFFFF;
            int popupFill = blurAvailable ? 0xB4F6F8FC : popupInlineFill;
            int popupStroke = glassBackdrop ? 0x52FFFFFF : 0x26000000;
            int popupHighlight = glassBackdrop ? 0x24000000 : 0x1A000000;

            return new GlassPalette(
                    false,
                    popupFill,
                    popupInlineFill,
                    popupStroke,
                    0xEC000000,
                    popupHighlight,
                    primaryText,
                    secondaryText,
                    primaryText,
                    accent,
                    accentFg,
                    letterFill,
                    modFill,
                    modActiveFill,
                    spaceFill,
                    pillFill,
                    chipFill,
                    (glassBackdrop ? 0.56f : 0.30f) * contourScale,
                    (glassBackdrop ? 0.13f : 0.05f) * contourScale,
                    (glassBackdrop ? 0.64f : 0.36f) * contourScale,
                    (glassBackdrop ? 0.12f : 0.05f) * contourScale,
                    (glassBackdrop ? 0.68f : 0.40f) * contourScale,
                    (glassBackdrop ? 0.13f : 0.055f) * contourScale,
                    (glassBackdrop ? 0.28f : 0.18f) * contourScale,
                    (glassBackdrop ? 0.72f : 0.36f) * popupContourScale,
                    (glassBackdrop ? 0.16f : 0.06f) * popupContourScale,
                    0x28000000,
                    cfg.version
            );
        }
    }
}
