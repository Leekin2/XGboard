package dev.jason.gboardpatches.extension.settings;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.UserManager;
import dev.jason.gboardpatches.extension.flagsettings.GboardFlagRuntimeContext;
import io.github.leekin2.xgboard.GlassPrefs;

/** XGboard shim: glass settings come from XGboard's settings screen (remote preferences). */
public final class GboardPatchesSettings {
    private GboardPatchesSettings() { }

    public static SharedPreferences preferences(Context context) {
        return GlassPrefs.get();
    }

    public static SharedPreferences preferencesOrNull(Context context) {
        return GlassPrefs.get();
    }

    public static boolean isUserUnlocked(Context context) {
        try {
            Context target = context != null ? context : GboardFlagRuntimeContext.resolveContext();
            if (target == null) return false;
            UserManager um = target.getSystemService(UserManager.class);
            return um == null || um.isUserUnlocked();
        } catch (Throwable ignored) {
            return false;
        }
    }
}
