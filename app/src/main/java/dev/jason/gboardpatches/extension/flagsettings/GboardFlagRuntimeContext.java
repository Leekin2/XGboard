package dev.jason.gboardpatches.extension.flagsettings;

import android.content.Context;
import android.content.SharedPreferences;
import dev.jason.gboardpatches.extension.settings.GboardPatchesSettings;

/** XGboard shim: the context comes from the hooked Gboard service instead of patched code. */
public final class GboardFlagRuntimeContext {
    private static volatile Context context;

    private GboardFlagRuntimeContext() { }

    public static void attach(Context value) {
        if (value != null) context = value.getApplicationContext() != null ? value.getApplicationContext() : value;
    }

    public static SharedPreferences preferencesOrNull() {
        return preferencesOrNull(resolveContext());
    }

    public static SharedPreferences preferencesOrNull(Context value) {
        return GboardPatchesSettings.preferencesOrNull(value);
    }

    public static boolean isUserUnlocked(Context value) {
        return GboardPatchesSettings.isUserUnlocked(value);
    }

    public static Context resolveContext() {
        return context;
    }
}
