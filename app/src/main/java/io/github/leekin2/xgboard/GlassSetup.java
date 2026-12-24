package io.github.leekin2.xgboard;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.util.Base64;
import dev.jason.gboardpatches.extension.settings.GboardPatchesSettings;
import java.io.File;
import java.io.FileOutputStream;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Inside Gboard: installs the glass themes and keeps the selected one matching the system,
 * white glass in light mode and black glass in dark mode. Only switches between its own two
 * themes; a theme the user picks in Gboard stays, until "apply glass theme" is tapped in XGboard.
 */
final class GlassSetup {
    private static final String SETUP_DONE = "xgboard_setup_v1";
    private static final String FILES_PREFIX = "xgboard_theme_files_";
    private static final String FILES = FILES_PREFIX + ThemeData.VERSION;
    private static final String REQUEST = "xgboard_theme_request_done";
    private static final String PREV_THEME = "xgboard_prev_theme";
    private static final String HAS_PREV_THEME = "xgboard_has_prev_theme";
    private static final String THEME = "additional_keyboard_theme";
    private static final String DARK = "files:" + ThemeData.DARK_FILE;
    private static final String LIGHT = "files:" + ThemeData.LIGHT_FILE;

    private static volatile boolean installed;
    private static final AtomicBoolean INSTALLING = new AtomicBoolean(false);
    private static final Object SYNC_LOCK = new Object();

    private GlassSetup() { }

    static void ensure(Context context) {
        sync(context, true);
    }

    static void sync(Context context, boolean enabled) {
        try {
            if (context == null || !GboardPatchesSettings.isUserUnlocked(context)) return;
            Context appCtx = context.getApplicationContext() != null ? context.getApplicationContext() : context;
            Context de = appCtx.createDeviceProtectedStorageContext();
            SharedPreferences state = appCtx.getSharedPreferences("xgboard_state", Context.MODE_PRIVATE);
            if (!enabled) {
                restorePreviousThemeIfOurs(appCtx, de, state);
                return;
            }
            boolean first = !hasAnyPreviousInstall(state);

            if (!installed) {
                if (state.getBoolean(FILES, false) && themeFilesPresent(appCtx, de)) {
                    if (!state.getBoolean(SETUP_DONE, false)) {
                        state.edit().putBoolean(SETUP_DONE, true).apply();
                    }
                    installed = true;
                } else {
                    scheduleInstallAsync(appCtx, de, state, first);
                    return;
                }
            }

            syncSelectedTheme(appCtx, de, state, first);
        } catch (Throwable ignored) {
            android.util.Log.w(XGboardModule.TAG, "theme check failed", ignored);
            // Never break the keyboard over theme setup.
        }
    }

    private static boolean hasAnyPreviousInstall(SharedPreferences state) {
        if (state.getBoolean(SETUP_DONE, false) || state.contains(FILES)) {
            return true;
        }
        try {
            Map<String, ?> all = state.getAll();
            if (all != null) {
                for (String key : all.keySet()) {
                    if (key != null && key.startsWith(FILES_PREFIX)) {
                        return true;
                    }
                }
            }
        } catch (Throwable ignored) { }
        return false;
    }

    private static void scheduleInstallAsync(
            Context appCtx, Context de, SharedPreferences state, boolean first) {
        if (!INSTALLING.compareAndSet(false, true)) return;
        Thread worker = new Thread(() -> {
            try {
                install(appCtx, de, ThemeData.DARK_FILE, ThemeData.DARK);
                install(appCtx, de, ThemeData.LIGHT_FILE, ThemeData.LIGHT);
                state.edit().putBoolean(FILES, true).putBoolean(SETUP_DONE, true).apply();
                if (GlassPrefs.get().getBoolean(Prefs.GLASS_THEME, true)) {
                    syncSelectedTheme(appCtx, de, state, first);
                }
                installed = true;
            } catch (Throwable failure) {
                // Leave installed = false so a transient I/O error can retry later.
                android.util.Log.w(XGboardModule.TAG, "theme zip install failed", failure);
            } finally {
                INSTALLING.set(false);
            }
        }, "xgboard-theme-install");
        worker.setDaemon(true);
        worker.start();
    }

    private static void restorePreviousThemeIfOurs(Context appCtx, Context de, SharedPreferences state) {
        synchronized (SYNC_LOCK) {
            SharedPreferences gboard = de.getSharedPreferences(
                    appCtx.getPackageName() + "_preferences", Context.MODE_PRIVATE);
            String current = gboard.getString(THEME, null);
            boolean ours = DARK.equals(current) || LIGHT.equals(current);
            if (!ours) return;
            SharedPreferences.Editor gEdit = gboard.edit();
            if (state.getBoolean(HAS_PREV_THEME, false)) {
                String prev = state.getString(PREV_THEME, null);
                if (prev != null && !prev.isEmpty() && !DARK.equals(prev) && !LIGHT.equals(prev)) {
                    gEdit.putString(THEME, prev);
                } else {
                    gEdit.remove(THEME);
                }
            } else {
                gEdit.remove(THEME);
            }
            gEdit.apply();
            state.edit().remove(PREV_THEME).remove(HAS_PREV_THEME).apply();
        }
    }

    private static void syncSelectedTheme(
            Context appCtx, Context de, SharedPreferences state, boolean first) {
        synchronized (SYNC_LOCK) {
            SharedPreferences gboard = de.getSharedPreferences(
                    appCtx.getPackageName() + "_preferences", Context.MODE_PRIVATE);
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
            boolean shouldApplyTheme = (first || asked || ours || unset) && !want.equals(current);
            boolean shouldApplyBorder = (shouldApplyTheme && (first || asked || unset)) || asked;
            if (shouldApplyTheme || shouldApplyBorder) {
                if (shouldApplyTheme && !ours) {
                    SharedPreferences.Editor sEdit = state.edit().putBoolean(HAS_PREV_THEME, true);
                    if (unset) {
                        sEdit.remove(PREV_THEME);
                    } else {
                        sEdit.putString(PREV_THEME, current);
                    }
                    sEdit.apply();
                }
                SharedPreferences.Editor editor = gboard.edit();
                if (shouldApplyTheme) editor.putString(THEME, want);
                // Key borders belong to the glass look, but a user who turned them off keeps that
                // until they explicitly tap "apply glass theme".
                if (shouldApplyBorder) editor.putBoolean("enable_key_border", true);
                editor.apply();
            }
            if (asked) state.edit().putInt(REQUEST, request).apply();
        }
    }

    private static boolean themeFilesPresent(Context ce, Context de) {
        return isValidFile(new File(de.getFilesDir(), ThemeData.DARK_FILE))
                && isValidFile(new File(de.getFilesDir(), ThemeData.LIGHT_FILE))
                && isValidFile(new File(ce.getFilesDir(), ThemeData.DARK_FILE))
                && isValidFile(new File(ce.getFilesDir(), ThemeData.LIGHT_FILE));
    }

    private static boolean isValidFile(File f) {
        return f.isFile() && f.length() > 128;
    }

    /** Bumped by XGboard's "apply glass theme" button. */
    private static int request() {
        if (!GlassPrefs.isAttached()) return -1;
        try {
            return GlassPrefs.get().getInt(Prefs.THEME_REQUEST, 0);
        } catch (Throwable t) {
            return -1;
        }
    }

    private static void install(Context context, Context de, String name, String base64) throws Exception {
        byte[] zip = Base64.decode(base64, Base64.DEFAULT);
        writeAtomic(new File(de.getFilesDir(), name), zip);
        writeAtomic(new File(context.getFilesDir(), name), zip);
    }

    private static void writeAtomic(File file, byte[] data) throws Exception {
        File parent = file.getParentFile();
        if (parent != null && !parent.exists()) parent.mkdirs();
        File tmp = new File(parent, file.getName() + ".tmp");
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            out.write(data);
        }
        if (!tmp.renameTo(file)) {
            try (FileOutputStream out = new FileOutputStream(file)) {
                out.write(data);
            }
            tmp.delete();
        }
    }
}
