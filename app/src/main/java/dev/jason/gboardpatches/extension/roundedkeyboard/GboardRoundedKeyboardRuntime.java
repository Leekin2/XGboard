package dev.jason.gboardpatches.extension.roundedkeyboard;

import android.content.SharedPreferences;
import io.github.leekin2.xgboard.GlassPrefs;
import io.github.leekin2.xgboard.Prefs;

/**
 * XGboard shim: aligns legacy glass fallback top corner radii with XiaomiHyperMaterial's 22dp
 * top corners ([topLeft, topRight, bottomLeft, bottomRight]).
 */
public final class GboardRoundedKeyboardRuntime {
    private static final float TOP_CORNER_DP = 22.0f;

    private GboardRoundedKeyboardRuntime() { }

    public static float[] resolveEffectiveRadiiDp(String selector) {
        try {
            SharedPreferences prefs = GlassPrefs.get();
            if (prefs != null && !prefs.getBoolean(Prefs.GLASS, true)) {
                return null;
            }
        } catch (Throwable ignored) { }
        return new float[]{TOP_CORNER_DP, TOP_CORNER_DP, 0.0f, 0.0f};
    }
}
