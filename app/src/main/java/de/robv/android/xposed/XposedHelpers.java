package de.robv.android.xposed;

/** Stand-in for the classic XposedHelpers (see XC_MethodHook). */
public final class XposedHelpers {
    private XposedHelpers() { }

    public static Class<?> findClassIfExists(String name, ClassLoader loader) {
        try {
            return Class.forName(name, false, loader);
        } catch (Throwable t) {
            return null;
        }
    }
}
