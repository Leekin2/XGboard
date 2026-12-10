package dev.jason.gboardpatches.extension.settings;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.UserManager;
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
            if (context == null) return false;
            UserManager um = context.getSystemService(UserManager.class);
            return um == null || um.isUserUnlocked();
        } catch (Throwable ignored) {
            return false;
        }
    }
}
