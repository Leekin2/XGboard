package dev.jason.gboardpatches.extension.roundedkeyboard;

/** XGboard shim: the rounded-keyboard patch is not part of XGboard, so the theme radii apply. */
public final class GboardRoundedKeyboardRuntime {
    private GboardRoundedKeyboardRuntime() { }

    public static float[] resolveEffectiveRadiiDp(String selector) {
        return null;
    }
}
