package io.github.leekin2.xgboard.xiaomi;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import io.github.leekin2.xgboard.DeviceCapabilities;
import io.github.leekin2.xgboard.GlassPrefs;
import io.github.leekin2.xgboard.Prefs;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/**
 * Adds XGboard's 13 extra bar actions to HyperOS's "Enhanced keyboard shortcuts" settings page
 * and prevents stock selection lookup from overwriting a custom choice with voice_input.
 */
final class XiaomiSettingsPage {
    private static final String PAGE_CLASS =
            "com.android.settings.inputmethod.InputMethodFullScreenManager";
    private static final String PREF_LEFT = "left_function_key";
    private static final String PREF_RIGHT = "right_function_key";
    private static final String KEY_LEFT = "full_screen_keyboard_left_function";
    private static final String KEY_RIGHT = "full_screen_keyboard_right_function";
    private static final String GBOARD_IME_PREFIX = "com.google.android.inputmethod.latin/";

    private XiaomiSettingsPage() { }

    static void install(XposedInterface xposed, ClassLoader settingsCl, Class<?> utilsCls) {
        if (xposed == null || settingsCl == null || utilsCls == null) return;
        Class<?> pageCls = XiaomiEngineConfig.findClass(PAGE_CLASS, settingsCl);
        Method onCreate = findDeclared(pageCls, "onCreate", Bundle.class);
        Method onPrefChange = findDeclaredByArity(pageCls, "onPreferenceChange", 2);
        Method getSelectedIndex = findDeclared(utilsCls, "getSelectedFunctionIndex",
                Context.class, boolean.class);
        if (pageCls == null || onCreate == null || onPrefChange == null || getSelectedIndex == null) {
            XiaomiEngineConfig.info(xposed,
                    "bar engine: settings page shortcuts skipped (methods missing)");
            return;
        }

        // Prevent stock code from replacing an unknown custom key with voice_input when opening the page.
        XiaomiEngineConfig.hook(xposed, getSelectedIndex, chain -> {
            List<Object> args = chain.getArgs();
            if (args.size() >= 2 && args.get(0) instanceof Context ctx
                    && args.get(1) instanceof Boolean isLeft && isBarEnabled(ctx)) {
                String stored = readSelectedKey(ctx, isLeft);
                if (XiaomiSlotActions.customIndex(stored) >= 0) {
                    return 0;
                }
            }
            return chain.proceed();
        });

        XiaomiEngineConfig.hook(xposed, onCreate, chain -> {
            Object res = chain.proceed();
            try {
                extendPage(xposed, chain.getThisObject(), utilsCls);
            } catch (Throwable t) {
                XiaomiEngineConfig.error(xposed, "bar engine: settings page extend failed", t);
            }
            return res;
        });

        // Stock onPreferenceChange looks up the value in mSelectedValueSideList and crashes on ours.
        XiaomiEngineConfig.hook(xposed, onPrefChange, chain -> {
            List<Object> args = chain.getArgs();
            if (args.size() >= 2 && args.get(1) instanceof CharSequence cs) {
                String val = cs.toString();
                if (XiaomiSlotActions.customIndex(val) >= 0) {
                    return saveCustomChoice(xposed, chain.getThisObject(), args.get(0), val);
                }
            }
            return chain.proceed();
        });

        XiaomiEngineConfig.info(xposed, "bar engine: settings page shortcuts ready");
    }

    private static Boolean saveCustomChoice(
            XposedInterface xposed, Object page, Object pref, String value) {
        if (page == null || pref == null) return Boolean.FALSE;
        Object left = findSidePref(page, "mLeftPreference", PREF_LEFT);
        Object right = findSidePref(page, "mRightPreference", PREF_RIGHT);
        String settingKey = pref == left ? KEY_LEFT : (pref == right ? KEY_RIGHT : null);
        Context ctx = resolveContext(page);
        if (settingKey == null || ctx == null) return Boolean.FALSE;
        try {
            return Settings.Secure.putString(ctx.getContentResolver(), settingKey, value)
                    ? Boolean.TRUE : Boolean.FALSE;
        } catch (Throwable t) {
            XiaomiEngineConfig.error(xposed, "bar engine: failed to write shortcut " + value, t);
            return Boolean.FALSE;
        }
    }

    private static void extendPage(XposedInterface xposed, Object page, Class<?> utilsCls) {
        Context ctx = resolveContext(page);
        if (ctx == null || !isBarEnabled(ctx)) return;

        String leftStored = readSelectedKey(ctx, true);
        String rightStored = readSelectedKey(ctx, false);
        boolean gboard = isGboardCurrent(ctx);
        boolean anyCustomStored = XiaomiSlotActions.customIndex(leftStored) >= 0
                || XiaomiSlotActions.customIndex(rightStored) >= 0;
        if (!gboard && !anyCustomStored) return;

        Object leftPref = findSidePref(page, "mLeftPreference", PREF_LEFT);
        Object rightPref = findSidePref(page, "mRightPreference", PREF_RIGHT);
        extendPreference(xposed, ctx, leftPref, utilsCls, gboard, leftStored);
        extendPreference(xposed, ctx, rightPref, utilsCls, gboard, rightStored);
    }

    private static void extendPreference(
            XposedInterface xposed,
            Context ctx,
            Object pref,
            Class<?> utilsCls,
            boolean gboard,
            String storedKey) {
        if (pref == null) return;
        try {
            Object rawEntries = XiaomiEngineConfig.callMethod(pref, "getEntries");
            Object rawValues = XiaomiEngineConfig.callMethod(pref, "getEntryValues");
            if (!(rawEntries instanceof CharSequence[] entries) || entries.length == 0) return;
            if (!(rawValues instanceof CharSequence[] values) || values.length == 0) return;

            for (CharSequence v : values) {
                if (v != null && XiaomiSlotActions.customIndex(v.toString()) >= 0) {
                    selectIfCustom(pref, storedKey);
                    return;
                }
            }

            List<Integer> offered = offeredIndices(gboard, Build.VERSION.SDK_INT, storedKey);
            if (offered.isEmpty()) return;

            int add = offered.size();
            CharSequence[] extraEntries = new CharSequence[add];
            String[] extraValues = new String[add];
            CharSequence[] extraSummaries = new CharSequence[add];
            for (int i = 0; i < add; i++) {
                int idx = offered.get(i);
                extraEntries[i] = XiaomiStrings.t(ctx, XiaomiSlotActions.CUSTOM_TITLES[idx]);
                extraValues[i] = XiaomiSlotActions.CUSTOM_VALUES[idx];
                extraSummaries[i] = XiaomiStrings.t(ctx, XiaomiSlotActions.CUSTOM_DESCRIPTIONS[idx]);
            }

            Object adapter = XiaomiEngineConfig.getObjectField(pref, "mContentAdapter");
            CharSequence[] summaries = adapter != null
                    && XiaomiEngineConfig.getObjectField(adapter, "mSummaries") instanceof CharSequence[] s
                    && s.length > 0 ? s : null;
            Drawable[] icons = adapter != null
                    && XiaomiEngineConfig.getObjectField(adapter, "mIcons") instanceof Drawable[] d
                    && d.length > 0 ? d : null;

            Object rawKeys = XiaomiEngineConfig.getStaticField(utilsCls, "sFunctionKeyList");
            List<?> stockKeys = rawKeys instanceof List<?> list ? list : null;
            int size = entries.length;
            int at = insertPosition(stockKeys, size, summaries == null ? -1 : summaries.length);

            CharSequence[] newEntries = insert(entries, size, at, extraEntries);
            CharSequence[] newValues = insert(values, size, at, extraValues);
            XiaomiEngineConfig.callMethod(pref, "setEntries", (Object) newEntries);
            XiaomiEngineConfig.callMethod(pref, "setEntryValues", (Object) newValues);
            if (summaries != null) {
                CharSequence[] newSummaries = insert(summaries, size, at, extraSummaries);
                XiaomiEngineConfig.callMethod(pref, "setSummaries", (Object) newSummaries);
            }
            if (icons != null) {
                Drawable[] newIcons = shiftIcons(icons, size, at, add);
                XiaomiEngineConfig.callMethod(pref, "setEntryIcons", (Object) newIcons);
            }
            selectIfCustom(pref, storedKey);
        } catch (Throwable t) {
            XiaomiEngineConfig.error(xposed, "bar engine: failed to extend shortcut menu", t);
        }
    }

    private static void selectIfCustom(Object pref, String storedKey) {
        if (storedKey != null && XiaomiSlotActions.customIndex(storedKey) >= 0) {
            XiaomiEngineConfig.callMethod(pref, "setValue", storedKey);
        }
    }

    /**
     * Returns a copy of {@code base} padded with {@code null} to {@code size} entries, with
     * {@code extra} inserted before {@code at} ({@code at == size} appends at the end).
     */
    static CharSequence[] insert(CharSequence[] base, int size, int at, CharSequence[] extra) {
        int n = Math.max(0, size);
        int pos = Math.max(0, Math.min(at, n));
        int add = extra == null ? 0 : extra.length;
        CharSequence[] out = new CharSequence[n + add];
        int have = base == null ? 0 : Math.min(base.length, n);
        if (have > 0) {
            int head = Math.min(pos, have);
            System.arraycopy(base, 0, out, 0, head);
            int tail = have - head;
            if (tail > 0) {
                System.arraycopy(base, pos, out, pos + add, tail);
            }
        }
        if (add > 0) {
            System.arraycopy(extra, 0, out, pos, add);
        }
        return out;
    }

    static int insertPosition(List<?> stockKeys, int entryCount, int summaryCount) {
        if (stockKeys != null && stockKeys.size() == entryCount
                && (summaryCount < 0 || summaryCount == entryCount)) {
            int none = stockKeys.indexOf("no_function");
            if (none >= 0) return none;
        }
        return entryCount;
    }

    static List<Integer> offeredIndices(boolean gboard, int sdkInt, String storedKey) {
        List<Integer> out = new ArrayList<>(XiaomiSlotActions.CUSTOM_VALUES.length);
        for (int i = 0; i < XiaomiSlotActions.CUSTOM_VALUES.length; i++) {
            String key = XiaomiSlotActions.CUSTOM_VALUES[i];
            if (isActionOffered(key, gboard, sdkInt, storedKey)) {
                out.add(i);
            }
        }
        return out;
    }

    static boolean isActionOffered(String key, boolean gboard, int sdkInt, String storedKey) {
        if (key == null) return false;
        if (key.equals(storedKey)) return true;
        if ("kashi_emoji".equals(key)) return gboard && sdkInt >= 34;
        if ("kashi_translate".equals(key)) return gboard;
        return true;
    }

    private static Drawable[] shiftIcons(Drawable[] base, int size, int at, int add) {
        int n = Math.max(0, size);
        int pos = Math.max(0, Math.min(at, n));
        Drawable[] out = new Drawable[n + add];
        int have = base == null ? 0 : Math.min(base.length, n);
        if (have > 0) {
            int head = Math.min(pos, have);
            System.arraycopy(base, 0, out, 0, head);
            int tail = have - head;
            if (tail > 0) {
                System.arraycopy(base, pos, out, pos + add, tail);
            }
        }
        return out;
    }

    private static boolean isBarEnabled(Context ctx) {
        return Prefs.isEffectiveEnabled(GlassPrefs.get(), Prefs.KASHI_BAR, DeviceCapabilities.of(ctx));
    }

    private static boolean isGboardCurrent(Context ctx) {
        try {
            String ime = Settings.Secure.getString(
                    ctx.getContentResolver(), Settings.Secure.DEFAULT_INPUT_METHOD);
            return ime != null && ime.startsWith(GBOARD_IME_PREFIX);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static String readSelectedKey(Context ctx, boolean isLeft) {
        try {
            return Settings.Secure.getString(ctx.getContentResolver(), isLeft ? KEY_LEFT : KEY_RIGHT);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Context resolveContext(Object page) {
        if (page == null) return null;
        if (XiaomiEngineConfig.getObjectField(page, "mActivity") instanceof Context c) return c;
        if (XiaomiEngineConfig.callMethod(page, "getContext") instanceof Context c) return c;
        if (XiaomiEngineConfig.callMethod(page, "getActivity") instanceof Context c) return c;
        return null;
    }

    private static Object findSidePref(Object page, String fieldName, String prefKey) {
        Object pref = XiaomiEngineConfig.getObjectField(page, fieldName);
        if (pref != null) return pref;
        return XiaomiEngineConfig.callMethod(page, "findPreference", prefKey);
    }

    private static Method findDeclared(Class<?> cls, String name, Class<?>... params) {
        if (cls == null) return null;
        for (Method m : XiaomiEngineConfig.findMethodsByName(cls, name)) {
            if (m.isSynthetic() || m.isBridge()) continue;
            Class<?>[] pt = m.getParameterTypes();
            if (pt.length != params.length) continue;
            boolean match = true;
            for (int i = 0; i < pt.length; i++) {
                if (pt[i] != params[i]) {
                    match = false;
                    break;
                }
            }
            if (match) return m;
        }
        return null;
    }

    private static Method findDeclaredByArity(Class<?> cls, String name, int arity) {
        if (cls == null) return null;
        for (Method m : XiaomiEngineConfig.findMethodsByName(cls, name)) {
            if (!m.isSynthetic() && !m.isBridge() && m.getParameterCount() == arity) {
                return m;
            }
        }
        return null;
    }
}
