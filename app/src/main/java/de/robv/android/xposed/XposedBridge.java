package de.robv.android.xposed;

import android.util.Log;
import io.github.leekin2.xgboard.KashiBridge;
import java.lang.reflect.Executable;
import java.lang.reflect.Member;

/** Stand-in for the classic XposedBridge on top of XGboard's libxposed module (see XC_MethodHook). */
public final class XposedBridge {
    private XposedBridge() { }

    public static XC_MethodHook.Unhook hookMethod(Member member, XC_MethodHook callback) {
        KashiBridge.hook((Executable) member, chain -> {
            XC_MethodHook.MethodHookParam p = new XC_MethodHook.MethodHookParam();
            p.method = member;
            p.thisObject = chain.getThisObject();
            p.args = chain.getArgs().toArray();
            try {
                callback.beforeHookedMethod(p);
            } catch (Throwable t) {
                log(t);
                p.returnEarly = false;
                p.result = null;
                p.throwable = null;
            }
            if (!p.returnEarly) {
                try {
                    p.result = chain.proceed(p.args);
                } catch (Throwable t) {
                    p.throwable = t;
                }
            }
            Object result = p.result;
            Throwable thrown = p.throwable;
            try {
                callback.afterHookedMethod(p);
            } catch (Throwable t) {
                log(t);
                p.result = result;
                p.throwable = thrown;
            }
            if (p.throwable != null) throw p.throwable;
            return p.result;
        });
        return callback.new Unhook(member);
    }

    public static void log(String text) { KashiBridge.log(text, null); }

    public static void log(Throwable t) { KashiBridge.log(Log.getStackTraceString(t), t); }
}
