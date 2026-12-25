package io.github.leekin2.xgboard;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextUtils;
import android.view.KeyEvent;
import android.widget.TextView;
import android.widget.Toast;
import io.github.leekin2.xgboard.xiaomi.XiaomiStrings;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;

/**
 * Android/Xposed bridge for better translation behind Gboard's Translate box.
 * Discovers Gboard's throttled translator by class and method shape, hooks translation dispatch
 * and the Translate box Enter listener, and delegates all timing/state decisions to
 * {@link TranslateFlow}. Never logs typed text, translations, keys or response bodies.
 */
final class TranslateEngine implements TranslateFlow.Host {
    private static final String MSG_CHECK_KEY =
            "Check the translation key in XGboard, Google Translate is used for now";
    private static final String MSG_LIMIT =
            "Translation limit reached, Google Translate is used for now";

    private final XGboardModule module;
    private final Supplier<SharedPreferences> prefsSupplier;
    private final Supplier<Context> contextSupplier;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService pool = Executors.newCachedThreadPool(runnable -> {
        Thread t = new Thread(runnable, "xgboard-translate");
        t.setDaemon(true);
        return t;
    });
    private final Set<String> loggedKinds = ConcurrentHashMap.newKeySet();
    /** The text boxes on Gboard's own panels, each with the hint Gboard gave it before ours. */
    private final Map<TextView, CharSequence> boxes = new WeakHashMap<>();
    private String ownHint;
    private String requestText = "";
    private final TranslateFlow flow;

    TranslateEngine(XGboardModule module, Supplier<SharedPreferences> prefsSupplier,
            Supplier<Context> contextSupplier) {
        this.module = module;
        this.prefsSupplier = prefsSupplier;
        this.contextSupplier = contextSupplier;
        this.flow = new TranslateFlow(this);
    }

    /**
     * Validates the translator shape among {@code candidates} and installs both hooks.
     * Throws an {@link IllegalStateException} starting with {@code "translator "} without hooking
     * anything if zero or more than one method matches.
     */
    Class<?> install(ClassLoader loader, List<Class<?>> candidates) throws Exception {
        Target target = findTarget(candidates);
        Method setEditorAction = TextView.class.getDeclaredMethod(
                "setOnEditorActionListener", TextView.OnEditorActionListener.class);

        target.callbackMethod.setAccessible(true);
        target.resultCtor.setAccessible(true);
        target.resultTextField.setAccessible(true);

        hookTranslate(target);
        hookEditorAction(setEditorAction);
        module.info("better translation ready");
        return target.owner;
    }

    private void hookTranslate(Target target) {
        module.hook(target.method, chain -> {
            if (Looper.myLooper() != Looper.getMainLooper()) {
                return chain.proceed();
            }
            Object reqObj = chain.getArg(0);
            Object origCb = chain.getArg(1);
            if (reqObj == null || origCb == null) {
                return chain.proceed();
            }
            String raw;
            try {
                raw = reqObj.toString();
            } catch (Throwable ignored) {
                return chain.proceed();
            }
            TranslateClient.Request req = TranslateClient.parseRequest(raw);
            if (req == null || req.isHealthCheck()) {
                return chain.proceed();
            }

            TranslateFlow.Sink sink = translation -> {
                updateHint();
                try {
                    Object res = target.resultCtor.newInstance(translation);
                    target.callbackMethod.invoke(origCb, res);
                } catch (Throwable failure) {
                    Throwable cause = failure instanceof InvocationTargetException ite
                            && ite.getTargetException() != null ? ite.getTargetException() : failure;
                    logKindOnce("sink_" + cause.getClass().getSimpleName(),
                            "callback invoke failed (" + cause.getClass().getSimpleName() + ")");
                }
            };

            requestText = req.text.trim();
            TranslateFlow.Job job = flow.begin(req.text, req.source, req.target, sink);
            updateHint();
            Object proxy = Proxy.newProxyInstance(
                    target.callbackType.getClassLoader(),
                    new Class<?>[] { target.callbackType },
                    (p, method, args) -> {
                        String name = method.getName();
                        int count = method.getParameterCount();
                        if ("equals".equals(name) && count == 1) {
                            return p == args[0];
                        }
                        if ("hashCode".equals(name) && count == 0) {
                            return System.identityHashCode(p);
                        }
                        if ("toString".equals(name) && count == 0) {
                            return "XGboardTranslateCallback";
                        }
                        if (name.equals(target.callbackMethod.getName()) && count == 1) {
                            Object resObj = args != null && args.length == 1 ? args[0] : null;
                            if (Looper.myLooper() != Looper.getMainLooper()) {
                                mainHandler.post(() -> forwardStockAsync(target, job, origCb, resObj));
                                return null;
                            }
                            forwardStock(target, job, origCb, resObj);
                            return null;
                        }
                        return invokeUnwrapped(method, origCb, args);
                    });

            Object[] args = chain.getArgs().toArray();
            args[1] = proxy;
            return chain.proceed(args);
        });
    }

    private void forwardStock(Target target, TranslateFlow.Job job, Object origCb, Object resObj)
            throws Throwable {
        String swap = flow.onStock(job);
        if (swap != null && resObj != null) {
            try {
                target.resultTextField.set(resObj, swap);
            } catch (Throwable failure) {
                logKindOnce("swap_" + failure.getClass().getSimpleName(),
                        "result swap failed (" + failure.getClass().getSimpleName() + ")");
            }
        }
        invokeUnwrapped(target.callbackMethod, origCb, new Object[] { resObj });
    }

    private void forwardStockAsync(Target target, TranslateFlow.Job job, Object origCb, Object resObj) {
        try {
            forwardStock(target, job, origCb, resObj);
        } catch (Throwable failure) {
            logKindOnce("stock_" + failure.getClass().getSimpleName(),
                    "stock callback failed (" + failure.getClass().getSimpleName() + ")");
        }
    }

    private static Object invokeUnwrapped(Method method, Object target, Object[] args) throws Throwable {
        try {
            return method.invoke(target, args);
        } catch (InvocationTargetException ite) {
            Throwable cause = ite.getTargetException();
            throw cause != null ? cause : ite;
        }
    }

    private void hookEditorAction(Method setEditorAction) {
        module.hook(setEditorAction, chain -> {
            Object self = chain.getThisObject();
            Object arg = chain.getArg(0);
            if (self instanceof TextView
                    && self.getClass().getName().endsWith("EditTextOnKeyboard")
                    && arg instanceof TextView.OnEditorActionListener listener
                    && !(listener instanceof HeldActionListener)) {
                synchronized (boxes) {
                    boxes.putIfAbsent((TextView) self, null);
                }
                Object[] args = chain.getArgs().toArray();
                args[0] = new HeldActionListener(flow, listener);
                return chain.proceed(args);
            }
            return chain.proceed();
        });
    }

    private static final class HeldActionListener implements TextView.OnEditorActionListener {
        private final TranslateFlow flow;
        private final TextView.OnEditorActionListener delegate;

        HeldActionListener(TranslateFlow flow, TextView.OnEditorActionListener delegate) {
            this.flow = flow;
            this.delegate = delegate;
        }

        @Override
        public boolean onEditorAction(TextView v, int actionId, KeyEvent event) {
            if (v != null) {
                CharSequence cs = v.getText();
                if (flow.isHolding() || flow.isPending(cs)) {
                    String pressed = cs == null ? "" : cs.toString();
                    boolean kept = flow.hold(() -> {
                        if (!v.isAttachedToWindow() || !v.isShown()) return;
                        CharSequence nowCs = v.getText();
                        String nowText = nowCs == null ? "" : nowCs.toString();
                        if (!pressed.equals(nowText)) return;
                        delegate.onEditorAction(v, actionId, null);
                    });
                    if (kept) return true;
                }
            }
            return delegate.onEditorAction(v, actionId, event);
        }
    }

    // ---------------------------------------------------------------- TranslateFlow.Host

    @Override
    public void postUi(Runnable r, long delayMs) {
        if (r == null) return;
        if (delayMs <= 0L) {
            mainHandler.post(r);
        } else {
            mainHandler.postDelayed(r, delayMs);
        }
    }

    @Override
    public void removeUi(Runnable r) {
        if (r != null) mainHandler.removeCallbacks(r);
    }

    @Override
    public void runBackground(Runnable r) {
        if (r != null) pool.execute(r);
    }

    @Override
    public long now() {
        return SystemClock.elapsedRealtime();
    }

    static TranslateClient.Config readConfig(SharedPreferences p) {
        if (p == null) return null;
        try {
            String key = p.getString(Prefs.TRANSLATE_AI_KEY, "");
            String url = p.getString(Prefs.TRANSLATE_AI_URL, "");
            String model = p.getString(Prefs.TRANSLATE_AI_MODEL, "");
            return TranslateClient.Config.of(true, key, url, model);
        } catch (Throwable ignored) {
            return null;
        }
    }

    @Override
    public TranslateClient.Config config() {
        try {
            SharedPreferences p = prefsSupplier.get();
            if (p == null || !p.getBoolean(Prefs.TRANSLATE_AI, false)) return null;
            return readConfig(p);
        } catch (Throwable ignored) {
            return null;
        }
    }

    @Override
    public TranslateClient.Reply ask(TranslateClient.Config c, String model, String text,
            String source, String target, TranslateClient.Call call) {
        TranslateClient.Reply reply = TranslateClient.ask(c, model, text, source, target, call);
        if (reply.status != TranslateClient.Status.OK && reply.status != TranslateClient.Status.CANCELLED) {
            logKindOnce("reply_" + reply.status, "request " + reply.status);
        }
        return reply;
    }

    @Override
    public void notice(boolean limit) {
        updateHint();
        try {
            Context ctx = contextSupplier.get();
            if (ctx == null) return;
            String text = XiaomiStrings.t(ctx, limit ? MSG_LIMIT : MSG_CHECK_KEY);
            Toast.makeText(ctx, text, Toast.LENGTH_LONG).show();
        } catch (Throwable ignored) { }
    }

    /**
     * Android drops the toasts of apps whose notifications are off, so the Translate box also says
     * it as soon as it is empty. Gboard writes its own hint again whenever the box opens.
     */
    private void updateHint() {
        try {
            TranslateFlow.Problem problem = flow.problem();
            Context ctx = contextSupplier.get();
            if (ctx == null) return;
            String message = problem == TranslateFlow.Problem.NONE ? null
                    : XiaomiStrings.t(ctx, problem == TranslateFlow.Problem.LIMIT ? MSG_LIMIT : MSG_CHECK_KEY);
            synchronized (boxes) {
                for (Map.Entry<TextView, CharSequence> entry : boxes.entrySet()) {
                    TextView box = entry.getKey();
                    if (box == null || !box.isShown()
                            || !requestText.equals(String.valueOf(box.getText()).trim())) continue;
                    CharSequence hint = box.getHint();
                    boolean ours = ownHint != null && TextUtils.equals(hint, ownHint);
                    if (message == null) {
                        if (ours) box.setHint(entry.getValue());
                    } else if (!TextUtils.equals(hint, message)) {
                        if (!ours) entry.setValue(hint);
                        box.setHint(message);
                    }
                }
            }
            if (message != null) ownHint = message;
        } catch (Throwable failure) {
            logKindOnce("hint", "hint failed (" + failure.getClass().getSimpleName() + ")");
        }
    }

    private void logKindOnce(String kind, String summary) {
        if (loggedKinds.add(kind)) {
            module.info("better translation: " + summary);
        }
    }

    // ---------------------------------------------------------------- shape matching

    private static final class Target {
        final Class<?> owner;
        final Method method;
        final Class<?> callbackType;
        final Method callbackMethod;
        final Constructor<?> resultCtor;
        final Field resultTextField;

        Target(Class<?> owner, Method method, Class<?> callbackType, Method callbackMethod,
                Constructor<?> resultCtor, Field resultTextField) {
            this.owner = owner;
            this.method = method;
            this.callbackType = callbackType;
            this.callbackMethod = callbackMethod;
            this.resultCtor = resultCtor;
            this.resultTextField = resultTextField;
        }
    }

    private static Target findTarget(List<Class<?>> candidates) {
        Target found = null;
        if (candidates != null) {
            for (Class<?> cls : candidates) {
                if (cls == null || cls.isInterface()) {
                    continue;
                }
                for (Class<?> acIface : cls.getInterfaces()) {
                    if (!AutoCloseable.class.isAssignableFrom(acIface)) continue;
                    for (Method im : acIface.getMethods()) {
                        if (im.isSynthetic() || im.isBridge() || Modifier.isStatic(im.getModifiers())) {
                            continue;
                        }
                        if (im.getReturnType() != void.class || im.getParameterCount() != 2) {
                            continue;
                        }
                        Class<?> reqType = im.getParameterTypes()[0];
                        Class<?> cbType = im.getParameterTypes()[1];
                        if (!isRequestShape(reqType)) continue;
                        Method cbMethod = singleAbstractVoidOneArg(cbType);
                        if (cbMethod == null) continue;
                        Class<?> resType = cbMethod.getParameterTypes()[0];
                        Constructor<?> resCtor = resultStringCtor(resType);
                        Field resTextField = uniquePublicMutableStringField(resType);
                        if (resCtor == null || resTextField == null) continue;

                        Method impl = findConcreteMethod(cls, im.getName(), reqType, cbType);
                        if (impl == null) continue;

                        if (found != null) {
                            throw new IllegalStateException("translator method is ambiguous");
                        }
                        found = new Target(cls, impl, cbType, cbMethod, resCtor, resTextField);
                    }
                }
            }
        }
        if (found == null) {
            throw new IllegalStateException("translator method not found");
        }
        return found;
    }

    private static boolean isRequestShape(Class<?> type) {
        return type != null && !type.isInterface() && !type.isPrimitive()
                && Modifier.isFinal(type.getModifiers()) && type != String.class;
    }

    private static Method singleAbstractVoidOneArg(Class<?> iface) {
        if (iface == null || !iface.isInterface()) return null;
        Method found = null;
        for (Method m : iface.getMethods()) {
            int mods = m.getModifiers();
            if (!Modifier.isAbstract(mods) || m.isSynthetic() || m.isBridge()) continue;
            if (isObjectMethod(m)) continue;
            if (found != null) return null;
            found = m;
        }
        if (found == null || found.getReturnType() != void.class || found.getParameterCount() != 1) {
            return null;
        }
        return found;
    }

    private static Constructor<?> resultStringCtor(Class<?> resType) {
        if (resType == null || resType.isInterface() || resType.isPrimitive()) return null;
        try {
            return resType.getDeclaredConstructor(String.class);
        } catch (NoSuchMethodException ignored) {
            return null;
        }
    }

    private static Field uniquePublicMutableStringField(Class<?> resType) {
        Field found = null;
        for (Field f : resType.getDeclaredFields()) {
            int mods = f.getModifiers();
            if (Modifier.isStatic(mods) || f.getType() != String.class) continue;
            if (found != null) return null;
            found = f;
        }
        if (found == null) return null;
        int mods = found.getModifiers();
        if (!Modifier.isPublic(mods) || Modifier.isFinal(mods)) return null;
        return found;
    }

    private static Method findConcreteMethod(Class<?> cls, String name, Class<?> p0, Class<?> p1) {
        try {
            Method m = cls.getDeclaredMethod(name, p0, p1);
            int mods = m.getModifiers();
            if (Modifier.isAbstract(mods) || Modifier.isStatic(mods) || m.isSynthetic() || m.isBridge()) {
                return null;
            }
            return m;
        } catch (NoSuchMethodException ignored) {
            return null;
        }
    }

    private static boolean isObjectMethod(Method m) {
        String name = m.getName();
        int n = m.getParameterCount();
        if ("toString".equals(name) && n == 0) return true;
        if ("hashCode".equals(name) && n == 0) return true;
        return "equals".equals(name) && n == 1 && m.getParameterTypes()[0] == Object.class;
    }
}
