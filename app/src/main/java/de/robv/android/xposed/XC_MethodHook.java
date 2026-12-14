package de.robv.android.xposed;

import java.lang.reflect.Member;

/**
 * Minimal stand-in for the classic Xposed callback, so the Kashi keyboard bar code (written for the
 * classic API) runs on XGboard's libxposed hooks. Only what that code uses is here.
 */
public abstract class XC_MethodHook {
    public XC_MethodHook() { }

    protected void beforeHookedMethod(MethodHookParam param) throws Throwable { }

    protected void afterHookedMethod(MethodHookParam param) throws Throwable { }

    public static final class MethodHookParam {
        public Member method;
        public Object thisObject;
        public Object[] args;
        Object result;
        Throwable throwable;
        boolean returnEarly;

        public Object getResult() { return result; }

        public void setResult(Object value) {
            result = value;
            throwable = null;
            returnEarly = true;
        }

        public Throwable getThrowable() { return throwable; }

        public boolean hasThrowable() { return throwable != null; }

        public void setThrowable(Throwable t) {
            throwable = t;
            result = null;
            returnEarly = true;
        }
    }

    public final class Unhook {
        private final Member hooked;

        Unhook(Member hooked) { this.hooked = hooked; }

        public Member getHookedMethod() { return hooked; }

        public XC_MethodHook getCallback() { return XC_MethodHook.this; }

        public void unhook() { }
    }
}
