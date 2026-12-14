package io.github.leekin2.xgboard;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.util.Base64;
import dev.jason.gboardpatches.extension.settings.GboardPatchesSettings;
import java.io.File;
import java.io.FileOutputStream;

/**
 * Inside Gboard: installs the Hyper MiGlass themes and keeps the selected one matching the system,
 * white glass in light mode and black glass in dark mode. Only switches between its own two
 * themes; a theme the user picks in Gboard stays, until "apply glass theme" is tapped in XGboard.
 */
final class GlassSetup {
    private static final String FILES = "xgboard_theme_files_" + ThemeData.VERSION;
    private static final String REQUEST = "xgboard_theme_request_done";
    private static final String THEME = "additional_keyboard_theme";
    private static final String DARK = "files:" + ThemeData.DARK_FILE;
    private static final String LIGHT = "files:" + ThemeData.LIGHT_FILE;
    private static volatile boolean installed;

    private GlassSetup() { }

    static void ensure(Context context) {
        try {
            if (!GboardPatchesSettings.isUserUnlocked(context)) return;
            Context de = context.createDeviceProtectedStorageContext();
            SharedPreferences state = context.getSharedPreferences("xgboard_state", Context.MODE_PRIVATE);
            boolean first = !state.contains(FILES) && !state.getBoolean("xgboard_setup_v1", false);
            if (!installed) {
                // One try per process: a failed install is not repeated on every keyboard show.
                installed = true;
                if (!state.getBoolean(FILES, false)) {
                    install(context, de, ThemeData.DARK_FILE, ThemeData.DARK);
                    install(context, de, ThemeData.LIGHT_FILE, ThemeData.LIGHT);
                    state.edit().putBoolean(FILES, true).apply();
                }
            }
            SharedPreferences gboard = de.getSharedPreferences(context.getPackageName() + "_preferences", Context.MODE_PRIVATE);
            int request = request();
            int saved = state.getInt(REQUEST, 0);
            // XGboard's data was cleared: its counter restarted, so follow it down without acting.
            if (request >= 0 && request < saved) {
                state.edit().putInt(REQUEST, request).apply();
                saved = request;
            }
            boolean asked = request > saved;
            // The system's own night mode: Gboard bends its context's uiMode to the selected theme,
            // so asking the keyboard would just echo the theme back.
            boolean night = (android.content.res.Resources.getSystem().getConfiguration().uiMode
                    & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
            String want = night ? DARK : LIGHT;
            String current = gboard.getString(THEME, null);
            boolean ours = DARK.equals(current) || LIGHT.equals(current);
            boolean unset = current == null || current.isEmpty();
            if ((first || asked || ours || unset) && !want.equals(current)) {
                SharedPreferences.Editor editor = gboard.edit().putString(THEME, want);
                // Key borders belong to the glass look, but a user who turned them off keeps that.
                if (first || asked || unset) editor.putBoolean("enable_key_border", true);
                editor.commit();
            }
            if (asked) state.edit().putInt(REQUEST, request).apply();
        } catch (Throwable ignored) {
            android.util.Log.w(XGboardModule.TAG, "theme check failed", ignored);
            // Never break the keyboard over theme setup.
        }
    }

    /** Bumped by XGboard's "apply glass theme" button. */
    private static int request() {
        SharedPreferences remote = GlassPrefs.remote;
        try { return remote == null ? -1 : remote.getInt(Prefs.THEME_REQUEST, 0); } catch (Throwable t) { return -1; }
    }

    private static void install(Context context, Context de, String name, String base64) throws Exception {
        byte[] zip = Base64.decode(base64, Base64.DEFAULT);
        write(new File(de.getFilesDir(), name), zip);
        write(new File(context.getFilesDir(), name), zip);
    }

    private static void write(File file, byte[] data) throws Exception {
        File parent = file.getParentFile();
        if (parent != null && !parent.exists()) parent.mkdirs();
        try (FileOutputStream out = new FileOutputStream(file)) {
            out.write(data);
        }
    }
}
