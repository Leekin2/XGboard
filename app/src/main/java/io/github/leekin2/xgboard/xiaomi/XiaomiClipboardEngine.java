package io.github.leekin2.xgboard.xiaomi;

import android.content.ContentProvider;
import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.content.pm.SigningInfo;
import android.database.sqlite.SQLiteDatabase;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Binder;
import android.os.Process;
import android.os.UserManager;
import android.provider.Settings;
import android.util.Log;
import android.util.TypedValue;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import io.github.leekin2.xgboard.DeviceCapabilities;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.security.MessageDigest;
import java.util.AbstractList;
import java.util.AbstractSet;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.IntSupplier;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Pure-Java Xiaomi clipboard and phrase-provider engine.
 *
 * <p>Handles provider unlocking, 72-hour expiry bypass, local image/file retention,
 * super-clipboard metadata gating, cloud placeholder deduplication, configurable item limit
 * with pinned-item priority, and pin UI / cross-process persistence across "Clear All".
 */
public final class XiaomiClipboardEngine {
    private static final String PIN_PREFS = "kashi_clip_pins";
    private static final String PIN_KEY = "pins";
    private static final String JSON_PIN_FLAG = "xg_pin";
    private static final int PIN_BLUE = 0xFF0D84FF;
    private static final int PIN_GRAY = 0xFF8E8E93;
    private static final int TAG_PIN_VIEW = 0x7A5A1101;
    private static final int TAG_PIN_LISTENER = 0x7A5A1102;
    private static final int TAG_PIN_STATE = 0x7A5A1103;
    private static final int TAG_PIN_MODEL = 0x7A5A1104;
    private static final String SIGNATURE_PATTERN = "[0-9a-fA-F:]{40,}";
    private static final String CROSS_DEVICE_HOOK_CLASS = "com.clipboardfix.CrossDeviceClipboardHook";

    private static final Set<String> ALLOWED_SUPER_CLIP_IMES = Set.of(
            "com.google.android.inputmethod.latin",
            "com.tencent.wetype",
            "com.tencent.qqpinyin",
            "com.bytedance.android.doubaoime",
            "com.sohu.inputmethod.sogou",
            "com.iflytek.inputmethod"
    );

    private static final Set<String> KNOWN_MIUI_WHITELIST_PKGS = Set.of(
            "com.xiaomi.type",
            "com.sohu.inputmethod.sogou.xiaomi",
            "com.baidu.input_mi",
            "com.iflytek.inputmethod.miui",
            "com.baidu.input",
            "com.xiaomi.inputmethod"
    );

    private static final ThreadLocal<Boolean> MILINK_THUMB_PROBE = new ThreadLocal<>();

    private static volatile boolean sIsPhraseProcess;
    private static volatile boolean sGroupBridgeResolved;
    private static volatile Object sGroupHookInstance;
    private static volatile Field sGroupActiveCatField;
    private static volatile Field sGroupVisibleIdxField;
    private static volatile Field sGroupBindGuardField;
    private static volatile Method sGroupResyncMethod;

    private static final Object PIN_LOCK = new Object();
    private static JSONArray sCachedPins;
    private static Set<String> sCachedPinKeys;
    private static Set<String> sCachedPinContents;
    private static volatile boolean sPinsLoaded;

    private XiaomiClipboardEngine() { }

    /**
     * Installs clipboard hooks in the keyboard process onto the dynamically loaded HyperOS
     * {@code com.miui.inputmethod.*} plugin ClassLoader.
     */
    public static void installKeyboard(XposedInterface xposed, ClassLoader phraseCl, IntSupplier limitProvider) {
        if (xposed == null || phraseCl == null) return;
        sIsPhraseProcess = false;
        XiaomiEngineConfig.ensureHiddenApi();
        DeviceCapabilities caps = DeviceCapabilities.of(null);
        if (!caps.supportsXiaomiClipboardPanel) {
            XiaomiEngineConfig.info(xposed, "clipboard engine: keyboard hooks skipped (" + caps.summary() + ")");
            return;
        }
        if (limitProvider != null) {
            XiaomiEngineConfig.setClipboardLimitSupplier(limitProvider);
        }
        hookTargetClipboardManager(xposed, phraseCl);
        hookSuperClipboardMetaData(xposed, phraseCl);
        hookClipboardAdapterAndPopup(xposed, phraseCl);
        XiaomiEngineConfig.info(xposed, "clipboard engine: keyboard hooks ready");
    }

    /**
     * Installs provider and clipboard hooks inside {@code com.miui.phrase}.
     */
    public static void installPhrase(XposedInterface xposed, ClassLoader phraseCl, IntSupplier limitProvider) {
        if (xposed == null || phraseCl == null) return;
        sIsPhraseProcess = true;
        XiaomiEngineConfig.ensureHiddenApi();
        DeviceCapabilities caps = DeviceCapabilities.of(null);
        if (!caps.supportsXiaomiClipboardPanel) {
            XiaomiEngineConfig.info(xposed, "clipboard engine: phrase hooks skipped (" + caps.summary() + ")");
            return;
        }
        if (limitProvider != null) {
            XiaomiEngineConfig.setClipboardLimitSupplier(limitProvider);
        }
        unlockInputProvider(xposed, phraseCl);
        hookPhraseProviderMerge(xposed, phraseCl);
        hookTargetClipboardManager(xposed, phraseCl);
        hookSuperClipboardMetaData(xposed, phraseCl);
        XiaomiEngineConfig.info(xposed, "clipboard engine: phrase provider hooks ready");
    }

    /**
     * system_server hook allowing the active third-party IME to exchange super-clipboard payloads.
     * Supports both HyperOS ({@code InputMethodManagerServiceImpl}) and legacy MIUI
     * ({@code InputMethodManagerServiceInjector}) with active default IME UID verification.
     */
    public static void installSystemServer(XposedInterface xposed, ClassLoader systemCl) {
        if (xposed == null || systemCl == null) return;
        XiaomiEngineConfig.ensureHiddenApi();
        DeviceCapabilities caps = DeviceCapabilities.of(null);
        if (!caps.supportsXiaomiClipboardPanel && !caps.supportsCrossDeviceClipboard) {
            XiaomiEngineConfig.info(xposed, "clipboard engine: system_server skipped (" + caps.summary() + ")");
            return;
        }
        String[] targets = {
                "com.android.server.inputmethod.InputMethodManagerServiceImpl",
                "com.android.server.inputmethod.InputMethodManagerServiceInjector"
        };
        int hooked = 0;
        for (String clsName : targets) {
            Class<?> target = XiaomiEngineConfig.findClass(clsName, systemCl);
            if (target == null) continue;
            for (Method m : XiaomiEngineConfig.findMethodsByName(target, "isCallingBetweenCustomIME")) {
                XiaomiEngineConfig.hook(xposed, m, chain -> {
                    Object res = chain.proceed();
                    if (Boolean.TRUE.equals(res)) return Boolean.TRUE;
                    try {
                        Context ctx = null;
                        Integer uid = null;
                        for (Object arg : chain.getArgs()) {
                            if (arg instanceof Context c && ctx == null) ctx = c;
                            else if (arg instanceof Integer i && uid == null) uid = i;
                        }
                        if (ctx != null) {
                            int callingUid = uid != null ? uid : Binder.getCallingUid();
                            if (isUidActiveDefaultIme(ctx, callingUid)) {
                                return Boolean.TRUE;
                            }
                        }
                    } catch (Throwable ignored) { }
                    return res;
                });
                hooked++;
            }
        }
        XiaomiEngineConfig.info(xposed, "clipboard engine: system_server hooks=" + hooked);
    }

    /**
     * {@code com.milink.service} hook keeping cross-device super-clipboard accessible for Gboard
     * and active third-party IMEs without self-probe thumbnail loops.
     */
    public static void installMilink(XposedInterface xposed, ClassLoader milinkCl) {
        if (xposed == null || milinkCl == null) return;
        XiaomiEngineConfig.ensureHiddenApi();
        DeviceCapabilities caps = DeviceCapabilities.of(null);
        if (!caps.supportsCrossDeviceClipboard) {
            XiaomiEngineConfig.info(xposed, "clipboard engine: milink hooks skipped (" + caps.summary() + ")");
            return;
        }
        Class<?> providerCls = XiaomiEngineConfig.findClass(
                "com.xiaomi.dist.universalclipboardservice.UniversalClipboardProvider", milinkCl);
        if (providerCls == null) {
            XiaomiEngineConfig.info(xposed, "clipboard engine: UniversalClipboardProvider not found");
            return;
        }
        int openHooked = 0;
        for (Method m : XiaomiEngineConfig.findMethodsByName(providerCls, "openTypedAssetFile")) {
            XiaomiEngineConfig.hook(xposed, m, chain -> {
                Uri uri = !chain.getArgs().isEmpty() && chain.getArg(0) instanceof Uri u ? u : null;
                boolean full = isFullFileUri(uri);
                Boolean prevProbe = MILINK_THUMB_PROBE.get();
                if (!full) {
                    MILINK_THUMB_PROBE.set(Boolean.TRUE);
                } else {
                    MILINK_THUMB_PROBE.remove();
                }
                try {
                    return chain.proceed();
                } finally {
                    if (prevProbe != null) {
                        MILINK_THUMB_PROBE.set(prevProbe);
                    } else {
                        MILINK_THUMB_PROBE.remove();
                    }
                }
            });
            openHooked++;
        }
        int gateHooked = 0;
        for (Method m : XiaomiEngineConfig.findMethodsByName(providerCls, "isAvailableApplication")) {
            if (m.getReturnType() != boolean.class) continue;
            XiaomiEngineConfig.hook(xposed, m, chain -> {
                String pkg = null;
                for (Object arg : chain.getArgs()) {
                    if (arg instanceof String s) {
                        pkg = s;
                        break;
                    }
                }
                if (Boolean.TRUE.equals(MILINK_THUMB_PROBE.get()) && "com.milink.service".equals(pkg)) {
                    return Boolean.FALSE;
                }
                if (pkg != null && isAllowedSuperClipIme(pkg, currentAppContext())) {
                    return Boolean.TRUE;
                }
                return chain.proceed();
            });
            gateHooked++;
        }
        XiaomiEngineConfig.info(xposed, "clipboard engine: milink hooks open=" + openHooked + ", gate=" + gateHooked);
    }

    private static boolean isFullFileUri(Uri uri) {
        if (uri == null) return false;
        String q = uri.getQuery();
        if (q == null) return false;
        return q.contains("fileName=") || q.contains("dataSize=") || q.contains("totalSize=");
    }

    private static boolean isAllowedSuperClipIme(String pkg, Context ctx) {
        if (ALLOWED_SUPER_CLIP_IMES.contains(pkg)) return true;
        String defIme = defaultImePackage(ctx);
        return defIme != null && defIme.equals(pkg);
    }

    private static String defaultImePackage(Context ctx) {
        if (ctx == null) return null;
        try {
            String raw = Settings.Secure.getString(ctx.getContentResolver(), Settings.Secure.DEFAULT_INPUT_METHOD);
            if (raw == null || raw.isEmpty()) return null;
            int slash = raw.indexOf('/');
            return slash > 0 ? raw.substring(0, slash) : raw;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static boolean isUidActiveDefaultIme(Context ctx, int uid) {
        if (ctx == null || uid <= 0) return false;
        try {
            String imePkg = defaultImePackage(ctx);
            if (imePkg == null || imePkg.isEmpty()) return false;
            String[] pkgs = ctx.getPackageManager().getPackagesForUid(uid);
            if (pkgs == null) return false;
            for (String p : pkgs) {
                if (imePkg.equals(p)) return true;
            }
        } catch (Throwable ignored) { }
        return false;
    }

    // ---- Shared Clipboard Manager Hooks (Keyboard + Phrase) ----

    private static void hookTargetClipboardManager(XposedInterface xposed, ClassLoader cl) {
        Class<?> clipMgr = XiaomiEngineConfig.findClass("com.miui.inputmethod.MiuiClipboardManager", cl);
        Class<?> modelCls = XiaomiEngineConfig.findClass("com.miui.inputmethod.ClipboardContentModel", cl);
        if (clipMgr == null || modelCls == null) return;

        // 1) Bypass 72-hour expiry cleanly without Throwable.getStackTrace() overhead:
        //    force currentTime argument (args[2]) to 0L so (0L - itemTime) <= TWELVE_HOUR_TIME_INTERVAL.
        for (Method m : XiaomiEngineConfig.findMethodsByName(clipMgr, "getNoExpiredClipboardData")) {
            Class<?>[] pt = m.getParameterTypes();
            if (pt.length == 3 && Context.class.isAssignableFrom(pt[0]) && pt[1] == String.class && pt[2] == long.class) {
                XiaomiEngineConfig.hook(xposed, m, chain -> {
                    Object[] args = chain.getArgs().toArray();
                    args[2] = 0L;
                    return chain.proceed(args);
                });
            }
        }

        // 2) Keep local image/file entries instead of pruning them in non-Xiaomi IMEs.
        for (Method m : XiaomiEngineConfig.findMethodsByName(clipMgr, "shouldRemoveCurrentElement")) {
            XiaomiEngineConfig.hook(xposed, m, chain -> {
                List<Object> args = chain.getArgs();
                Object model = args.size() >= 2 ? args.get(1) : null;
                if (model != null && shouldKeepModel(model)) {
                    return Boolean.FALSE;
                }
                return chain.proceed();
            });
        }

        // 3) Prevent deletion of stored local clipboard image files during expiry sweeps.
        for (Method m : XiaomiEngineConfig.findMethodsByName(clipMgr, "deleteExpiredImgBasedClipboard")) {
            XiaomiEngineConfig.hook(xposed, m, chain -> null);
        }

        // 4) Super-clipboard save gate: ensure sIsCurrentImeSupportSuperClipboard stays true
        //    right before recordClipboardData processes an image/file primary clip.
        for (Method m : XiaomiEngineConfig.findMethodsByName(clipMgr, "recordClipboardData")) {
            XiaomiEngineConfig.hook(xposed, m, chain -> {
                XiaomiEngineConfig.setStaticBoolean(clipMgr, "sIsCurrentImeSupportSuperClipboard", true);
                return chain.proceed();
            });
        }

        // 5) Replace addContentListToJsonArray: merge, deduplicate (incl. empty cloud placeholders),
        //    stamp xg_pin for cross-process retention, enforce CLIPBOARD_LIMIT with pins preserved.
        for (Method m : XiaomiEngineConfig.findMethodsByName(clipMgr, "addContentListToJsonArray")) {
            XiaomiEngineConfig.hook(xposed, m, chain -> {
                List<Object> args = chain.getArgs();
                if (args.size() < 4) return chain.proceed();
                String deviceId = args.get(0) instanceof String s ? s : "";
                boolean includeTemp = Boolean.TRUE.equals(args.get(1));
                @SuppressWarnings("unchecked")
                List<Object> incoming = args.get(2) instanceof List<?> l ? (List<Object>) l : null;
                String existingJson = args.get(3) instanceof String s ? s : "";
                return mergeClipboardJson(clipMgr, deviceId, includeTemp, incoming, existingJson);
            });
        }
    }

    private static void hookSuperClipboardMetaData(XposedInterface xposed, ClassLoader cl) {
        Class<?> utilCls = XiaomiEngineConfig.findClass("com.miui.inputmethod.InputMethodUtil", cl);
        if (utilCls == null) return;
        for (Method m : XiaomiEngineConfig.findMethodsByName(utilCls, "hasBooleanMetaData")) {
            XiaomiEngineConfig.hook(xposed, m, chain -> {
                Object key = chain.getArgs().size() >= 2 ? chain.getArg(1) : null;
                if (key instanceof String s
                        && (s.contains("super_clipboard") || s.contains("super.clipboard"))) {
                    return Boolean.TRUE;
                }
                return chain.proceed();
            });
        }
    }

    private static String mergeClipboardJson(
            Class<?> clipMgr,
            String deviceId,
            boolean includeTemp,
            List<Object> incoming,
            String existingJson) {
        try {
            Set<String> pinned = new HashSet<>(pinnedContents(currentAppContext()));
            // Only extract embedded cross-process pin markers inside com.miui.phrase (or before
            // Gboard's pin prefs are unlocked/loaded) so unpinning the last item in Gboard never
            // resurrects a zombie xg_pin flag.
            if (pinned.isEmpty() && (sIsPhraseProcess || !sPinsLoaded)) {
                extractEmbeddedPinnedContents(existingJson, pinned);
            }

            @SuppressWarnings("unchecked")
            List<Object> existing = (List<Object>) XiaomiEngineConfig.callStaticMethod(
                    clipMgr, "jsonToBeanList", existingJson);
            Set<Object> merged = new LinkedHashSet<>();
            if (incoming != null) merged.addAll(incoming);
            if (existing != null) merged.addAll(existing);

            List<Object> sorted = new ArrayList<>(merged);
            sorted.sort(Comparator.comparingLong(XiaomiClipboardEngine::readTime).reversed());

            JSONArray rawArr = new JSONArray();
            for (Object model : sorted) {
                if (model == null) continue;
                boolean isTemp = Boolean.TRUE.equals(XiaomiEngineConfig.callMethod(model, "isTemp"));
                String modelDev = asString(XiaomiEngineConfig.callMethod(model, "getDeviceId"));
                if (!includeTemp && isTemp && !deviceId.isEmpty() && deviceId.equals(modelDev)) {
                    continue;
                }
                Object jsonObj = XiaomiEngineConfig.callMethod(model, "toJSONObject");
                if (jsonObj instanceof JSONObject jo) {
                    String content = jo.optString("content", "");
                    if (!content.isEmpty() && pinned.contains(content)) {
                        jo.put(JSON_PIN_FLAG, true);
                    }
                    rawArr.put(jo);
                }
            }

            JSONArray deduped = deduplicateClipboardArray(rawArr);
            int limit = XiaomiEngineConfig.getClipboardLimit();
            if (limit > 0 && deduped.length() > limit) {
                deduped = trimWithPins(deduped, limit, pinned);
            }
            return deduped.toString();
        } catch (Throwable t) {
            Log.e(XiaomiEngineConfig.TAG, "mergeClipboardJson failed", t);
            return existingJson != null ? existingJson : "[]";
        }
    }

    private static boolean shouldKeepModel(Object model) {
        try {
            // Keep all local (non-cross-device) entries and image/file model types (11..24).
            Object across = XiaomiEngineConfig.callMethod(model, "isAcrossDevices");
            if (Boolean.FALSE.equals(across)) {
                return true;
            }
            int type = readType(model);
            if (type >= 11 && type <= 24) {
                return true;
            }
            String content = asString(XiaomiEngineConfig.callMethod(model, "getContent"));
            if (content.trim().isEmpty()) return false;
            if (content.contains("content://") || content.contains("file://")) {
                return true;
            }
            String trimmed = content.trim();
            if (!trimmed.startsWith("[")) return false;
            JSONArray arr = new JSONArray(trimmed);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject item = arr.optJSONObject(i);
                if (item == null) continue;
                String text = item.optString("textItemData", "");
                if (!text.trim().isEmpty()) return true;
                String mime = item.optString("uriItemType", item.optString("uriType", ""));
                String fileName = item.optString("uriItemFileName", "");
                String uri = item.optString("fileUri", item.optString("canReadFileUri", ""));
                if (!mime.isEmpty() && (!fileName.isEmpty() || !uri.isEmpty())) {
                    return true;
                }
                Iterator<String> keys = item.keys();
                while (keys.hasNext()) {
                    String k = keys.next();
                    String v = item.optString(k, "");
                    if (v.isEmpty()) continue;
                    if (v.startsWith("content://") || v.startsWith("file://")
                            || k.toLowerCase(Locale.ROOT).contains("humb")) {
                        return true;
                    }
                }
            }
        } catch (Throwable ignored) { }
        return false;
    }

    // ---- Phrase Provider Hooks (com.miui.phrase) ----

    private static void unlockInputProvider(XposedInterface xposed, ClassLoader cl) {
        Class<?> provider = XiaomiEngineConfig.findClass("com.miui.provider.InputProvider", cl);
        if (provider == null) return;

        // 1) Hook caller/package validation methods directly — including ProGuard-obfuscated
        //    zero-arg boolean gates such as InputProvider.f()Z in com.miui.phrase 5.7.8+
        //    and short (String) / (Context, String) whitelist checks.
        int methodHooked = 0;
        for (Method m : provider.getDeclaredMethods()) {
            if (m.isSynthetic() || m.getReturnType() != boolean.class) continue;
            String name = m.getName();
            if ("onCreate".equals(name) || "isTemporary".equals(name)
                    || "refresh".equals(name) || "equals".equals(name)) {
                continue;
            }
            Class<?>[] pt = m.getParameterTypes();
            String lower = name.toLowerCase(Locale.ROOT);
            boolean namedGate = lower.contains("valid") || lower.contains("verify")
                    || lower.contains("check") || lower.contains("allow")
                    || lower.contains("caller") || lower.contains("package")
                    || lower.contains("signature") || lower.contains("permission")
                    || lower.contains("white");
            boolean zeroArgGate = pt.length == 0
                    && (name.length() <= 2
                    || (!lower.startsWith("is") && !lower.startsWith("has")
                    && !lower.startsWith("should") && !lower.startsWith("need")
                    && !lower.startsWith("support")));
            boolean shortPkgGate = !namedGate && name.length() <= 2
                    && ((pt.length == 1 && pt[0] == String.class)
                    || (pt.length == 2 && Context.class.isAssignableFrom(pt[0]) && pt[1] == String.class));

            if (namedGate || zeroArgGate) {
                XiaomiEngineConfig.hook(xposed, m, chain -> {
                    Object res = chain.proceed();
                    if (Boolean.TRUE.equals(res)) return Boolean.TRUE;
                    try {
                        Object self = chain.getThisObject();
                        Context ctx = resolveProviderContext(self);
                        if (isCallerAllowedIme(self, ctx)) {
                            return Boolean.TRUE;
                        }
                    } catch (Throwable ignored) { }
                    return res;
                });
                methodHooked++;
            } else if (shortPkgGate) {
                final int pkgIndex = pt.length == 1 ? 0 : 1;
                XiaomiEngineConfig.hook(xposed, m, chain -> {
                    Object res = chain.proceed();
                    if (Boolean.TRUE.equals(res)) return Boolean.TRUE;
                    try {
                        Object arg = chain.getArgs().size() > pkgIndex ? chain.getArg(pkgIndex) : null;
                        if (arg instanceof String pkg && !pkg.isEmpty()) {
                            Context ctx = resolveProviderContext(chain.getThisObject());
                            if (isAllowedSuperClipIme(pkg, ctx)) {
                                return Boolean.TRUE;
                            }
                        }
                    } catch (Throwable ignored) { }
                    return res;
                });
                methodHooked++;
            }
        }

        // 2) Wrap/expand static allow-list fields (List, Set, String[]) by inspecting ALL elements
        //    rather than index 0, covering both package whitelists (f / h) and signature lists (g).
        Context appCtx = currentAppContext();
        int listWrapped = 0;
        int arrayExpanded = 0;
        for (Field f : provider.getDeclaredFields()) {
            if (!Modifier.isStatic(f.getModifiers())) continue;
            Class<?> type = f.getType();
            try {
                f.setAccessible(true);
                Object val = f.get(null);
                if (val == null) continue;

                if (List.class.isAssignableFrom(type) && val instanceof List<?> list && !list.isEmpty()) {
                    if (isPackageAllowList(list)) {
                        setStaticFieldClearingFinal(f, new AllowedPackageList(list, appCtx));
                        listWrapped++;
                    } else if (isSignatureAllowList(list)) {
                        setStaticFieldClearingFinal(f, new AllowedSignatureList(list, appCtx));
                        listWrapped++;
                    }
                } else if (Set.class.isAssignableFrom(type) && val instanceof Set<?> set && !set.isEmpty()) {
                    if (isPackageAllowList(set)) {
                        setStaticFieldClearingFinal(f, new AllowedPackageSet(set, appCtx));
                        listWrapped++;
                    } else if (isSignatureAllowList(set)) {
                        setStaticFieldClearingFinal(f, new AllowedSignatureSet(set, appCtx));
                        listWrapped++;
                    }
                } else if (type == String[].class && val instanceof String[] arr && arr.length > 0) {
                    List<String> asList = Arrays.asList(arr);
                    if (isPackageAllowList(asList)) {
                        LinkedHashSet<String> merged = new LinkedHashSet<>(asList);
                        merged.addAll(ALLOWED_SUPER_CLIP_IMES);
                        String defIme = defaultImePackage(appCtx);
                        if (defIme != null && !defIme.isEmpty()) merged.add(defIme);
                        setStaticFieldClearingFinal(f, merged.toArray(new String[0]));
                        arrayExpanded++;
                    } else if (isSignatureAllowList(asList)) {
                        String sample = firstSignatureSample(asList);
                        LinkedHashSet<String> merged = new LinkedHashSet<>(asList);
                        merged.addAll(collectAllowedImeSignatures(appCtx, sample));
                        setStaticFieldClearingFinal(f, merged.toArray(new String[0]));
                        arrayExpanded++;
                    }
                }
            } catch (Throwable t) {
                XiaomiEngineConfig.error(xposed, "provider allow-list unlock failed: " + f.getName(), t);
            }
        }
        XiaomiEngineConfig.info(xposed,
                "clipboard engine: InputProvider unlocked (methods=" + methodHooked
                        + ", lists=" + listWrapped + ", arrays=" + arrayExpanded + ")");
    }

    private static Context resolveProviderContext(Object self) {
        if (self instanceof ContentProvider cp) {
            Context c = cp.getContext();
            if (c != null) return c;
        }
        if (self != null) {
            Object c = XiaomiEngineConfig.callMethod(self, "getContext");
            if (c instanceof Context ctx) return ctx;
        }
        return currentAppContext();
    }

    private static boolean isCallerAllowedIme(Object self, Context ctx) {
        try {
            if (self instanceof ContentProvider cp) {
                String callingPkg = cp.getCallingPackage();
                if (callingPkg != null && isAllowedSuperClipIme(callingPkg, ctx)) {
                    return true;
                }
            }
            int callingUid = Binder.getCallingUid();
            if (callingUid == Process.myUid()) return true;
            if (ctx != null && callingUid > 0) {
                String[] pkgs = ctx.getPackageManager().getPackagesForUid(callingUid);
                if (pkgs != null) {
                    for (String p : pkgs) {
                        if (isAllowedSuperClipIme(p, ctx)) return true;
                    }
                }
            }
        } catch (Throwable ignored) { }
        return false;
    }

    private static boolean isPackageAllowList(Iterable<?> items) {
        for (Object item : items) {
            if (!(item instanceof String s) || s.isEmpty()) continue;
            if (KNOWN_MIUI_WHITELIST_PKGS.contains(s)
                    || s.contains(".inputmethod")
                    || s.contains(".input_mi")) {
                return true;
            }
        }
        return false;
    }

    private static boolean isSignatureToken(String s) {
        if (s == null || !s.matches(SIGNATURE_PATTERN)) return false;
        int hexLen = s.replace(":", "").length();
        return hexLen == 40 || hexLen == 64;
    }

    private static boolean isSignatureAllowList(Iterable<?> items) {
        for (Object item : items) {
            if (item instanceof String s && isSignatureToken(s)) {
                return true;
            }
        }
        return false;
    }

    private static String firstSignatureSample(Iterable<?> items) {
        for (Object item : items) {
            if (item instanceof String s && isSignatureToken(s)) {
                return s;
            }
        }
        return null;
    }

    private static Set<String> collectAllowedImeSignatures(Context ctx, String sample) {
        if (ctx == null) return Collections.emptySet();
        boolean withColons = sample != null && sample.contains(":");
        boolean upperCase = sample != null
                && sample.equals(sample.toUpperCase(Locale.ROOT))
                && !sample.equals(sample.toLowerCase(Locale.ROOT));
        String hexOnly = sample != null ? sample.replace(":", "") : "";
        String alg = hexOnly.length() == 64 ? "SHA-256" : "SHA-1";

        Set<String> pkgs = new LinkedHashSet<>(ALLOWED_SUPER_CLIP_IMES);
        String defIme = defaultImePackage(ctx);
        if (defIme != null && !defIme.isEmpty()) pkgs.add(defIme);

        Set<String> out = new LinkedHashSet<>();
        PackageManager pm = ctx.getPackageManager();
        for (String pkg : pkgs) {
            try {
                PackageInfo pi = pm.getPackageInfo(
                        pkg, PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES));
                SigningInfo si = pi.signingInfo;
                if (si == null) continue;
                Signature[] sigs = si.hasMultipleSigners()
                        ? si.getApkContentsSigners()
                        : si.getSigningCertificateHistory();
                if (sigs == null) continue;
                for (Signature sig : sigs) {
                    String digest = formatDigest(sig.toByteArray(), alg, withColons, upperCase);
                    if (digest != null) out.add(digest);
                }
            } catch (Throwable ignored) { }
        }
        return out;
    }

    private static String formatDigest(byte[] certBytes, String alg, boolean withColons, boolean upperCase) {
        try {
            byte[] hash = MessageDigest.getInstance(alg).digest(certBytes);
            char[] digits = (upperCase ? "0123456789ABCDEF" : "0123456789abcdef").toCharArray();
            StringBuilder sb = new StringBuilder(hash.length * (withColons ? 3 : 2));
            for (int i = 0; i < hash.length; i++) {
                if (withColons && i > 0) sb.append(':');
                int b = hash[i] & 0xFF;
                sb.append(digits[b >>> 4]).append(digits[b & 0x0F]);
            }
            return sb.toString();
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static void setStaticFieldClearingFinal(Field f, Object value) throws Exception {
        f.setAccessible(true);
        if (Modifier.isFinal(f.getModifiers())) {
            try {
                Field accessFlags = Field.class.getDeclaredField("accessFlags");
                accessFlags.setAccessible(true);
                accessFlags.setInt(f, f.getModifiers() & ~Modifier.FINAL);
            } catch (Throwable ignored) { }
        }
        f.set(null, value);
    }

    private static void hookPhraseProviderMerge(XposedInterface xposed, ClassLoader cl) {
        Class<?> provider = XiaomiEngineConfig.findClass("com.miui.provider.InputProvider", cl);
        Class<?> modelCls = XiaomiEngineConfig.findClass("com.miui.inputmethod.ClipboardContentModel", cl);
        Class<?> clipMgr = XiaomiEngineConfig.findClass("com.miui.inputmethod.MiuiClipboardManager", cl);
        if (provider == null || modelCls == null || clipMgr == null) return;

        Set<Class<?>> visitedTypes = new HashSet<>();
        Set<Method> hookedMethods = new HashSet<>();
        for (Field f : provider.getDeclaredFields()) {
            Class<?> type = f.getType();
            if (type.isPrimitive() || type.getName().startsWith("java.") || type.getName().startsWith("android.")) {
                continue;
            }
            if (!visitedTypes.add(type)) continue;
            for (Method m : type.getDeclaredMethods()) {
                Class<?>[] pt = m.getParameterTypes();
                if (m.getReturnType() == String.class && pt.length == 4
                        && Context.class.isAssignableFrom(pt[0])
                        && pt[1] == SQLiteDatabase.class
                        && pt[2] == modelCls
                        && pt[3] == String.class
                        && hookedMethods.add(m)) {
                    XiaomiEngineConfig.hook(xposed, m, chain -> {
                        List<Object> args = chain.getArgs();
                        Context ctx = args.get(0) instanceof Context c ? c : currentAppContext();
                        Object newModel = args.get(2);
                        String existingJson = args.get(3) instanceof String s ? s : "";
                        return mergeProviderList(clipMgr, ctx, newModel, existingJson);
                    });
                }
            }
        }
        if (hookedMethods.isEmpty()) {
            Log.w(XiaomiEngineConfig.TAG, "hookPhraseProviderMerge: no matching merge method found");
        }
    }

    private static String mergeProviderList(
            Class<?> clipMgr, Context ctx, Object newModel, String existingJson) {
        try {
            // Preserve pin flags written by Gboard into the serialized JSON even across UID boundaries.
            Set<String> pinned = new HashSet<>(pinnedContents(ctx));
            extractEmbeddedPinnedContents(existingJson, pinned);

            @SuppressWarnings("unchecked")
            List<Object> saved = (List<Object>) XiaomiEngineConfig.callStaticMethod(
                    clipMgr, "jsonToBeanList", existingJson);
            List<Object> ordered = new ArrayList<>();
            if (newModel != null) ordered.add(newModel);
            if (saved != null) {
                for (Object item : saved) {
                    if (item == null) continue;
                    if (newModel != null && newModel.equals(item)) continue;
                    ordered.add(item);
                }
            }

            JSONArray rawArr = new JSONArray();
            for (Object item : ordered) {
                Object jsonObj = XiaomiEngineConfig.callMethod(item, "toJSONObject");
                if (jsonObj instanceof JSONObject jo) {
                    String content = jo.optString("content", "");
                    if (!content.isEmpty() && pinned.contains(content)) {
                        jo.put(JSON_PIN_FLAG, true);
                    }
                    rawArr.put(jo);
                }
            }

            JSONArray deduped = deduplicateClipboardArray(rawArr);
            int limit = XiaomiEngineConfig.getClipboardLimit();
            if (limit > 0 && deduped.length() > limit) {
                deduped = trimWithPins(deduped, limit, pinned);
            }
            return deduped.toString();
        } catch (Throwable t) {
            Log.e(XiaomiEngineConfig.TAG, "mergeProviderList failed", t);
            return existingJson == null ? "[]" : existingJson;
        }
    }

    private static void extractEmbeddedPinnedContents(String json, Set<String> out) {
        if (json == null || json.isEmpty() || !json.contains(JSON_PIN_FLAG)) return;
        try {
            JSONArray arr = new JSONArray(json);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o != null && o.optBoolean(JSON_PIN_FLAG, false)) {
                    String c = o.optString("content", "");
                    if (!c.isEmpty()) out.add(c);
                }
            }
        } catch (Throwable ignored) { }
    }

    // ---- Deduplication & Pin-Prioritized Limit Trimming ----

    private static JSONArray deduplicateClipboardArray(JSONArray arr) {
        JSONArray out = new JSONArray();
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            String content = o.optString("content", "");
            String device = o.optString("deviceId", o.optString("deviceName", ""));
            String uri = o.optString("uri",
                    o.optString("imageUri",
                            o.optString("filePath",
                                    o.optString("fileUri",
                                            o.optString("canReadFileUri", "")))));
            long time = o.optLong("time", 0L);
            int type = o.optInt("type", 0);
            boolean empty = content.trim().isEmpty() && uri.trim().isEmpty();
            if (empty) {
                // Keep image/file entries that store payload metadata in alternate fields,
                // but completely drop broken empty cloud placeholders.
                if (type >= 11 && type <= 24) {
                    String imgKey = "IMG|" + device + "|" + type + "|" + time;
                    if (!seen.add(imgKey)) continue;
                } else {
                    continue;
                }
            } else {
                String key = type + "|" + device + "|" + content + "|" + uri;
                if (!seen.add(key)) continue;
                if (time > 0 && !seen.add("T|" + time + "|" + content + "|" + uri)) continue;
            }
            out.put(o);
        }
        return out;
    }

    private static JSONArray trimWithPins(JSONArray arr, int limit, Set<String> pinned) {
        if (limit <= 0 || arr.length() <= limit) return arr;
        JSONArray out = new JSONArray();
        boolean[] used = new boolean[arr.length()];
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            String c = o.optString("content", "");
            boolean isPinnedItem = o.optBoolean(JSON_PIN_FLAG, false)
                    || (!c.isEmpty() && pinned != null && pinned.contains(c));
            if (isPinnedItem) {
                out.put(o);
                used[i] = true;
            }
        }
        int targetSize = Math.max(limit, out.length());
        for (int i = 0; i < arr.length() && out.length() < targetSize; i++) {
            if (used[i]) continue;
            JSONObject o = arr.optJSONObject(i);
            if (o != null) out.put(o);
        }
        return out;
    }

    // ---- Adapter, Popup Live Limit & Pin UI ----

    private static void hookClipboardAdapterAndPopup(XposedInterface xposed, ClassLoader cl) {
        Class<?> adapterCls = XiaomiEngineConfig.findClass("com.miui.inputmethod.InputMethodClipboardAdapter", cl);
        Class<?> popupCls = XiaomiEngineConfig.findClass("com.miui.inputmethod.InputMethodClipboardPhrasePopupView", cl);
        Class<?> modelCls = XiaomiEngineConfig.findClass("com.miui.inputmethod.ClipboardContentModel", cl);

        if (adapterCls != null) {
            for (Method m : XiaomiEngineConfig.findMethodsByName(adapterCls, "setClipboardList")) {
                if (m.isSynthetic() || m.isBridge()) continue;
                XiaomiEngineConfig.hook(xposed, m, chain -> {
                    Object adapter = chain.getThisObject();
                    Object[] args = chain.getArgs().toArray();
                    Object res;
                    if (args.length >= 1 && args[0] instanceof List<?> list) {
                        args[0] = prepareAdapterList(adapter, list);
                        res = chain.proceed(args);
                    } else {
                        res = chain.proceed();
                    }
                    resyncCrossDeviceGroupSnapshot(adapter);
                    return res;
                });
            }
            for (Method m : XiaomiEngineConfig.findMethodsByName(adapterCls, "onCreateViewHolder")) {
                if (m.isSynthetic() || m.isBridge()) continue;
                XiaomiEngineConfig.hook(xposed, m, chain -> {
                    Object holder = chain.proceed();
                    onCreateHolderPinUi(holder, chain.getThisObject());
                    return holder;
                });
            }
            for (Method m : XiaomiEngineConfig.findMethodsByName(adapterCls, "onBindViewHolder")) {
                if (m.isSynthetic() || m.isBridge()) continue;
                if (m.getParameterTypes().length == 2) {
                    XiaomiEngineConfig.hook(xposed, m, chain -> {
                        Object res = chain.proceed();
                        int pos = chain.getArg(1) instanceof Integer i ? i : -1;
                        onBindHolderPinUi(chain.getArg(0), pos, chain.getThisObject());
                        return res;
                    });
                }
            }
            for (Method m : XiaomiEngineConfig.findMethodsByName(adapterCls, "removeClipboardListItem")) {
                if (m.isSynthetic() || m.isBridge()) continue;
                XiaomiEngineConfig.hook(xposed, m, chain -> {
                    Object adapter = chain.getThisObject();
                    int pos = chain.getArg(0) instanceof Integer i ? i : -1;
                    onRemovePinnedItem(adapter, pos);
                    Object res = chain.proceed();
                    resyncCrossDeviceGroupSnapshot(adapter);
                    return res;
                });
            }
        }

        if (popupCls != null) {
            for (Method m : popupCls.getDeclaredMethods()) {
                String name = m.getName();
                if (name.startsWith("lambda$clearClipBoardData$")) {
                    XiaomiEngineConfig.hook(xposed, m, chain -> {
                        Object res = chain.proceed();
                        restorePinnedAfterClear(chain.getThisObject());
                        return res;
                    });
                } else if (modelCls != null
                        && name.startsWith("lambda$updateClipboardData$")
                        && m.getParameterTypes().length == 1
                        && m.getParameterTypes()[0] == modelCls) {
                    XiaomiEngineConfig.hook(xposed, m, chain -> {
                        Object popup = chain.getThisObject();
                        Object adapter = XiaomiEngineConfig.getObjectField(popup, "mInputMethodClipboardAdapter");
                        @SuppressWarnings("unchecked")
                        List<Object> beforeRaw = (List<Object>) XiaomiEngineConfig.callMethod(adapter, "getAdapterList");
                        List<Object> beforeCopy = beforeRaw != null ? new ArrayList<>(beforeRaw) : null;

                        Object res = chain.proceed();

                        @SuppressWarnings("unchecked")
                        List<Object> afterList = adapter != null
                                ? (List<Object>) XiaomiEngineConfig.callMethod(adapter, "getAdapterList")
                                : null;
                        if (adapter != null && afterList != null) {
                            boolean mutated = false;
                            int limit = XiaomiEngineConfig.getClipboardLimit();
                            if (beforeCopy != null && beforeCopy.size() >= 20) {
                                for (Object prevItem : beforeCopy) {
                                    if (prevItem == null) continue;
                                    if (limit > 0 && afterList.size() >= limit) break;
                                    if (!afterList.contains(prevItem)) {
                                        afterList.add(prevItem);
                                        mutated = true;
                                    }
                                }
                            }
                            if (arrangeAndTrimInPlace(adapter, afterList, limit)) {
                                mutated = true;
                            }
                            if (mutated) {
                                XiaomiEngineConfig.callMethod(adapter, "notifyDataSetChanged");
                            }
                            resyncCrossDeviceGroupSnapshot(adapter);
                        }
                        return res;
                    });
                }
            }
        }
    }

    private static void ensureGroupBridgeResolved() {
        if (sGroupBridgeResolved) return;
        sGroupBridgeResolved = true;
        try {
            Class<?> cls = XiaomiEngineConfig.findClass(
                    CROSS_DEVICE_HOOK_CLASS, XiaomiClipboardEngine.class.getClassLoader());
            if (cls == null) return;
            Object inst = XiaomiEngineConfig.getStaticField(cls, "INSTANCE");
            if (inst == null) return;
            sGroupHookInstance = inst;
            sGroupActiveCatField = XiaomiEngineConfig.findField(cls, "sActiveCat");
            sGroupVisibleIdxField = XiaomiEngineConfig.findField(cls, "sGroupVisibleIdx");
            sGroupBindGuardField = XiaomiEngineConfig.findField(cls, "sBindRemapGuard");
            sGroupResyncMethod = XiaomiEngineConfig.findMethod(
                    cls, "resyncGroupSnapshotFromAdapter", Object.class, Set.class);
        } catch (Throwable ignored) { }
    }

    private static int resolveRealAdapterPosition(int pos, int listSize, boolean inBind) {
        if (pos < 0 || listSize <= 0) return pos;
        ensureGroupBridgeResolved();
        Object inst = sGroupHookInstance;
        Field catF = sGroupActiveCatField;
        Field visF = sGroupVisibleIdxField;
        if (inst == null || catF == null || visF == null) return pos;
        try {
            int cat = catF.getInt(null);
            if (cat == 0) return pos;
            if (inBind && sGroupBindGuardField != null) {
                Object guardObj = sGroupBindGuardField.get(null);
                if (guardObj instanceof ThreadLocal<?> tl && Boolean.TRUE.equals(tl.get())) {
                    return pos;
                }
            }
            Object visObj = visF.get(null);
            if (visObj instanceof List<?> vis && pos < vis.size() && vis.get(pos) instanceof Integer mapped) {
                if (mapped >= 0 && mapped < listSize) {
                    return mapped;
                }
            }
        } catch (Throwable ignored) { }
        return pos;
    }

    private static void resyncCrossDeviceGroupSnapshot(Object adapter) {
        if (adapter == null) return;
        ensureGroupBridgeResolved();
        Object inst = sGroupHookInstance;
        Method resync = sGroupResyncMethod;
        if (inst == null || resync == null) return;
        try {
            resync.invoke(inst, adapter, null);
        } catch (Throwable ignored) { }
    }

    // ---- In-Memory Cached Pin Storage & UI ----

    private static String pinKey(int type, String content) {
        return type + "|" + content;
    }

    private static boolean isUserUnlocked(Context ctx) {
        if (ctx == null) return false;
        try {
            UserManager um = ctx.getSystemService(UserManager.class);
            return um != null && um.isUserUnlocked();
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static Context credentialContext(Context ctx) {
        if (ctx == null) return null;
        Context base = ctx.getApplicationContext();
        if (base == null) base = ctx;
        try {
            if (base.isDeviceProtectedStorage()) {
                XiaomiEngineConfig.ensureHiddenApi();
                Object ce = XiaomiEngineConfig.callMethod(base, "createCredentialProtectedStorageContext");
                if (ce instanceof Context c) return c;
            }
        } catch (Throwable ignored) { }
        return base;
    }

    private static void ensurePinCacheLoaded(Context ctx) {
        if (sPinsLoaded || ctx == null || !isUserUnlocked(ctx)) return;
        Context ce = credentialContext(ctx);
        if (ce == null) return;
        synchronized (PIN_LOCK) {
            if (sPinsLoaded) return;
            String raw;
            try {
                raw = ce.getSharedPreferences(PIN_PREFS, Context.MODE_PRIVATE).getString(PIN_KEY, "[]");
            } catch (Throwable ignored) {
                // Never poison sPinsLoaded when credential storage is still unavailable.
                return;
            }
            JSONArray arr;
            try {
                arr = new JSONArray(raw != null ? raw : "[]");
            } catch (Throwable ignored) {
                arr = new JSONArray();
            }
            rebuildPinCacheLocked(arr);
            sPinsLoaded = true;
        }
    }

    private static void rebuildPinCacheLocked(JSONArray arr) {
        sCachedPins = arr != null ? arr : new JSONArray();
        Set<String> keys = new HashSet<>(sCachedPins.length() * 2);
        Set<String> contents = new HashSet<>(sCachedPins.length() * 2);
        for (int i = 0; i < sCachedPins.length(); i++) {
            JSONObject o = sCachedPins.optJSONObject(i);
            if (o == null) continue;
            String c = o.optString("k_c", o.optString("c", o.optString("content", "")));
            int t = o.optInt("k_t", -2);
            if (!c.isEmpty()) {
                contents.add(c);
                keys.add(pinKey(t, c));
            }
        }
        sCachedPinKeys = Collections.unmodifiableSet(keys);
        sCachedPinContents = Collections.unmodifiableSet(contents);
    }

    private static Set<String> pinnedContents(Context ctx) {
        if (ctx == null) return Collections.emptySet();
        ensurePinCacheLoaded(ctx);
        synchronized (PIN_LOCK) {
            return sCachedPinContents != null ? sCachedPinContents : Collections.emptySet();
        }
    }

    private static JSONArray loadPins(Context ctx) {
        if (ctx == null) return new JSONArray();
        ensurePinCacheLoaded(ctx);
        synchronized (PIN_LOCK) {
            return sCachedPins != null ? sCachedPins : new JSONArray();
        }
    }

    private static boolean isPinnable(Object model) {
        if (model == null) return false;
        String content = asString(XiaomiEngineConfig.callMethod(model, "getContent"));
        if (content.isEmpty()) return false;
        Object isFile = XiaomiEngineConfig.callStaticMethod(
                XiaomiEngineConfig.findClass("com.miui.inputmethod.MiuiClipboardManager", model.getClass().getClassLoader()),
                "isFileOrImage", readType(model));
        if (isFile instanceof Boolean b) return !b;
        int type = readType(model);
        return type < 11 || type > 24;
    }

    private static int findPinIndex(JSONArray arr, Object model) {
        String content = asString(XiaomiEngineConfig.callMethod(model, "getContent"));
        if (content.isEmpty()) return -1;
        int type = readType(model);
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o != null && content.equals(o.optString("k_c", "")) && o.optInt("k_t", -2) == type) {
                return i;
            }
        }
        return -1;
    }

    private static boolean isPinned(Context ctx, Object model) {
        if (ctx == null || model == null) return false;
        ensurePinCacheLoaded(ctx);
        Set<String> keys;
        synchronized (PIN_LOCK) {
            keys = sCachedPinKeys;
        }
        if (keys == null || keys.isEmpty()) return false;
        String content = asString(XiaomiEngineConfig.callMethod(model, "getContent"));
        if (content.isEmpty()) return false;
        return keys.contains(pinKey(readType(model), content));
    }

    private static void setPinned(Context ctx, Object model, boolean pin) {
        if (ctx == null || model == null || !isUserUnlocked(ctx)) return;
        ensurePinCacheLoaded(ctx);
        Context ce = credentialContext(ctx);
        if (ce == null) return;

        JSONObject newEntry = null;
        if (pin) {
            try {
                newEntry = new JSONObject();
                newEntry.put("k_c", asString(XiaomiEngineConfig.callMethod(model, "getContent")));
                newEntry.put("k_t", readType(model));
                Object json = XiaomiEngineConfig.callMethod(model, "toJSONObject");
                newEntry.put("k_j", json != null ? json.toString() : null);
            } catch (Throwable t) {
                Log.e(XiaomiEngineConfig.TAG, "pin serialize failed", t);
                return;
            }
        }

        String serializedToWrite = null;
        synchronized (PIN_LOCK) {
            if (!sPinsLoaded) return;
            JSONArray current = sCachedPins != null ? sCachedPins : new JSONArray();
            JSONArray copy;
            try {
                copy = new JSONArray(current.toString());
            } catch (Throwable ignored) {
                copy = new JSONArray();
            }
            int idx = findPinIndex(copy, model);
            if (!pin) {
                if (idx >= 0) {
                    copy.remove(idx);
                    rebuildPinCacheLocked(copy);
                    serializedToWrite = copy.toString();
                }
            } else if (idx < 0 && newEntry != null) {
                try {
                    JSONArray next = new JSONArray();
                    next.put(newEntry);
                    for (int i = 0; i < copy.length(); i++) {
                        next.put(copy.get(i));
                    }
                    rebuildPinCacheLocked(next);
                    serializedToWrite = next.toString();
                } catch (Throwable t) {
                    Log.e(XiaomiEngineConfig.TAG, "pin save failed", t);
                }
            }
        }
        if (serializedToWrite != null) {
            try {
                ce.getSharedPreferences(PIN_PREFS, Context.MODE_PRIVATE)
                        .edit()
                        .putString(PIN_KEY, serializedToWrite)
                        .apply();
            } catch (Throwable t) {
                Log.e(XiaomiEngineConfig.TAG, "savePins failed", t);
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static List<?> prepareAdapterList(Object owner, List<?> list) {
        if (list == null) return null;
        try {
            List<Object> mutable = (list instanceof ArrayList) ? (List<Object>) list : new ArrayList<>(list);
            int limit = XiaomiEngineConfig.getClipboardLimit();
            arrangeAndTrimInPlace(owner, mutable, limit);
            return mutable;
        } catch (Throwable t) {
            Log.e(XiaomiEngineConfig.TAG, "prepareAdapterList failed", t);
            return list;
        }
    }

    private static boolean arrangeAndTrimInPlace(Object owner, List<Object> raw, int limit) {
        if (raw == null) return false;
        try {
            Context ctx = resolveContext(owner);
            if (ctx == null) return false;
            JSONArray pins = loadPins(ctx);
            int pinnedCount = 0;
            boolean changed = false;

            if (pins.length() > 0) {
                Class<?> modelCls = null;
                Map<String, Object> byKey = new HashMap<>(raw.size() * 2);
                for (Object item : raw) {
                    if (item == null) continue;
                    if (modelCls == null) modelCls = item.getClass();
                    String content = asString(XiaomiEngineConfig.callMethod(item, "getContent"));
                    if (!content.isEmpty()) {
                        byKey.putIfAbsent(pinKey(readType(item), content), item);
                    }
                }
                if (modelCls == null && owner != null) {
                    modelCls = XiaomiEngineConfig.findClass(
                            "com.miui.inputmethod.ClipboardContentModel", owner.getClass().getClassLoader());
                }

                List<Object> pinnedItems = new ArrayList<>(pins.length());
                for (int i = 0; i < pins.length(); i++) {
                    JSONObject p = pins.optJSONObject(i);
                    if (p == null) continue;
                    String pc = p.optString("k_c", "");
                    int pt = p.optInt("k_t", -2);
                    Object match = !pc.isEmpty() ? byKey.get(pinKey(pt, pc)) : null;
                    if (match == null && modelCls != null) {
                        String serialized = p.optString("k_j", null);
                        if (serialized != null) {
                            try {
                                match = XiaomiEngineConfig.callStaticMethod(
                                        modelCls, "fromJSONObject", new JSONObject(serialized));
                            } catch (Throwable ignored) { }
                        }
                    }
                    if (match != null) pinnedItems.add(match);
                }

                pinnedCount = pinnedItems.size();
                if (pinnedCount > 0) {
                    boolean alreadyAtFront = raw.size() >= pinnedCount;
                    if (alreadyAtFront) {
                        for (int i = 0; i < pinnedCount; i++) {
                            if (raw.get(i) != pinnedItems.get(i)) {
                                alreadyAtFront = false;
                                break;
                            }
                        }
                    }
                    if (!alreadyAtFront) {
                        raw.removeAll(pinnedItems);
                        raw.addAll(0, pinnedItems);
                        changed = true;
                    }
                }
            }

            if (limit > 0) {
                int maxKeep = Math.max(limit, pinnedCount);
                while (raw.size() > maxKeep) {
                    raw.remove(raw.size() - 1);
                    changed = true;
                }
            }
            return changed;
        } catch (Throwable t) {
            Log.e(XiaomiEngineConfig.TAG, "arrangeAndTrimInPlace failed", t);
            return false;
        }
    }

    private static void onCreateHolderPinUi(Object holder, Object adapter) {
        try {
            Object delObj = XiaomiEngineConfig.getObjectField(holder, "deleteButton");
            if (!(delObj instanceof ImageView delBtn) || !(delBtn.getParent() instanceof FrameLayout parent)) return;
            if (parent.findViewWithTag(TAG_PIN_VIEW) != null) return;

            Context ctx = delBtn.getContext();
            ViewGroup.LayoutParams delLp = delBtn.getLayoutParams();
            int size = delLp.width > 0 ? delLp.width : dp(ctx, 58.0f);
            int startMargin = delLp instanceof ViewGroup.MarginLayoutParams mlp
                    ? mlp.getMarginStart() : dp(ctx, 18.0f);

            ImageView pinBtn = new ImageView(ctx);
            pinBtn.setTag(TAG_PIN_VIEW);
            pinBtn.setImageDrawable(new RoundPinDrawable(PIN_BLUE, XiaomiLineIcon.PIN));
            pinBtn.setTag(TAG_PIN_STATE, Boolean.FALSE);
            pinBtn.setContentDescription(XiaomiStrings.t(ctx, "Pin"));

            FrameLayout.LayoutParams pinLp = new FrameLayout.LayoutParams(
                    size, size, android.view.Gravity.START | android.view.Gravity.CENTER_VERTICAL);
            pinLp.setMarginStart(startMargin);
            parent.addView(pinBtn, 0, pinLp);

            if (delLp instanceof ViewGroup.MarginLayoutParams mlp) {
                mlp.setMarginStart(startMargin + size + dp(ctx, 12.0f));
                delBtn.setLayoutParams(delLp);
            }

            pinBtn.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                togglePinForHolder(v, holder, adapter);
            });
        } catch (Throwable t) {
            Log.e(XiaomiEngineConfig.TAG, "onCreateHolderPinUi failed", t);
        }
    }

    @SuppressWarnings("unchecked")
    private static void togglePinForHolder(View pinView, Object holder, Object adapter) {
        try {
            Object listObj = XiaomiEngineConfig.getObjectField(adapter, "mClipboardList");
            if (!(listObj instanceof List<?> rawList)) return;
            Object model = pinView != null ? pinView.getTag(TAG_PIN_MODEL) : null;
            if (model == null) {
                Object posObj = XiaomiEngineConfig.callMethod(holder, "getBindingAdapterPosition");
                if (!(posObj instanceof Integer)) {
                    posObj = XiaomiEngineConfig.callMethod(holder, "getAdapterPosition");
                }
                int rawPos = posObj instanceof Integer i ? i : -1;
                int realPos = resolveRealAdapterPosition(rawPos, rawList.size(), false);
                if (realPos < 0 || realPos >= rawList.size()) return;
                model = rawList.get(realPos);
            }
            Context ctx = resolveContext(adapter);
            if (ctx != null && isPinnable(model)) {
                setPinned(ctx, model, !isPinned(ctx, model));
                List<Object> list = (List<Object>) rawList;
                arrangeAndTrimInPlace(adapter, list, XiaomiEngineConfig.getClipboardLimit());
                XiaomiEngineConfig.callMethod(adapter, "closeAll");
                XiaomiEngineConfig.callMethod(adapter, "notifyDataSetChanged");
                resyncCrossDeviceGroupSnapshot(adapter);
                // Persist updated pin flags to com.miui.phrase so background provider trims preserve pins.
                Class<?> clipMgr = XiaomiEngineConfig.findClass(
                        "com.miui.inputmethod.MiuiClipboardManager", adapter.getClass().getClassLoader());
                if (clipMgr != null) {
                    XiaomiEngineConfig.callStaticMethod(clipMgr, "setClipboardModelList", ctx, new ArrayList<>(list));
                }
            }
        } catch (Throwable t) {
            Log.e(XiaomiEngineConfig.TAG, "togglePinForHolder failed", t);
        }
    }

    private static void onBindHolderPinUi(Object holder, int pos, Object adapter) {
        try {
            Object listObj = XiaomiEngineConfig.getObjectField(adapter, "mClipboardList");
            Context ctx = resolveContext(adapter);
            if (!(listObj instanceof List<?> list) || ctx == null) return;
            int realPos = resolveRealAdapterPosition(pos, list.size(), true);
            if (realPos < 0 || realPos >= list.size()) return;
            Object model = list.get(realPos);
            boolean pinnable = isPinnable(model);
            boolean pinned = pinnable && isPinned(ctx, model);

            Object delObj = XiaomiEngineConfig.getObjectField(holder, "deleteButton");
            if (delObj instanceof View delBtn && delBtn.getParent() instanceof ViewGroup parent) {
                View pinView = parent.findViewWithTag(TAG_PIN_VIEW);
                if (pinView instanceof ImageView pinIv) {
                    pinIv.setTag(TAG_PIN_MODEL, model);
                    int wantVis = pinnable ? View.VISIBLE : View.GONE;
                    if (pinIv.getVisibility() != wantVis) {
                        pinIv.setVisibility(wantVis);
                    }
                    Boolean prevState = pinIv.getTag(TAG_PIN_STATE) instanceof Boolean b ? b : null;
                    if (prevState == null || prevState != pinned) {
                        pinIv.setTag(TAG_PIN_STATE, pinned);
                        if (pinIv.getDrawable() instanceof RoundPinDrawable rpd) {
                            rpd.update(pinned ? PIN_GRAY : PIN_BLUE,
                                    pinned ? XiaomiLineIcon.CLOSE : XiaomiLineIcon.PIN);
                        } else {
                            pinIv.setImageDrawable(new RoundPinDrawable(
                                    pinned ? PIN_GRAY : PIN_BLUE,
                                    pinned ? XiaomiLineIcon.CLOSE : XiaomiLineIcon.PIN));
                        }
                        pinIv.setContentDescription(XiaomiStrings.t(ctx, pinned ? "Unpin" : "Pin"));
                    }
                    ViewGroup.LayoutParams delLp = delBtn.getLayoutParams();
                    if (delLp instanceof ViewGroup.MarginLayoutParams delMlp
                            && pinIv.getLayoutParams() instanceof ViewGroup.MarginLayoutParams pinMlp) {
                        int targetMargin = pinMlp.getMarginStart();
                        if (pinnable) {
                            targetMargin += pinIv.getLayoutParams().width + dp(ctx, 12.0f);
                        }
                        if (delMlp.getMarginStart() != targetMargin) {
                            delMlp.setMarginStart(targetMargin);
                            delBtn.setLayoutParams(delLp);
                        }
                    }
                }
            }

            Object itemLayout = XiaomiEngineConfig.getObjectField(holder, "itemLayout");
            if (itemLayout instanceof View row) {
                markRowOverlay(row, pinned);
            }
        } catch (Throwable t) {
            Log.e(XiaomiEngineConfig.TAG, "onBindHolderPinUi failed", t);
        }
    }

    private static void markRowOverlay(View row, boolean pinned) {
        Object existing = row.getTag(TAG_PIN_VIEW);
        if (!pinned) {
            if (existing instanceof Drawable d) {
                row.getOverlay().remove(d);
                row.setTag(TAG_PIN_VIEW, null);
            }
            return;
        }
        if (existing instanceof Drawable) {
            placeRowBadge(row);
            return;
        }

        Drawable badge = new XiaomiLineIcon(XiaomiLineIcon.PIN, PIN_BLUE);
        row.setTag(TAG_PIN_VIEW, badge);
        placeRowBadge(row);
        row.getOverlay().add(badge);
        if (row.getTag(TAG_PIN_LISTENER) == null) {
            row.setTag(TAG_PIN_LISTENER, Boolean.TRUE);
            row.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> placeRowBadge(v));
        }
    }

    private static void placeRowBadge(View row) {
        Object tag = row.getTag(TAG_PIN_VIEW);
        if (!(tag instanceof Drawable badge)) return;
        int w = row.getWidth();
        if (w <= 0) return;
        int size = dp(row.getContext(), 14.0f);
        int pad = dp(row.getContext(), 7.0f);
        int x = row.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL ? pad : (w - pad) - size;
        badge.setBounds(x, pad, x + size, pad + size);
    }

    private static void onRemovePinnedItem(Object adapter, int pos) {
        try {
            Object listObj = XiaomiEngineConfig.getObjectField(adapter, "mClipboardList");
            Context ctx = resolveContext(adapter);
            if (!(listObj instanceof List<?> list) || ctx == null) return;
            int realPos = resolveRealAdapterPosition(pos, list.size(), false);
            if (realPos < 0 || realPos >= list.size()) return;
            setPinned(ctx, list.get(realPos), false);
        } catch (Throwable ignored) { }
    }

    @SuppressWarnings("unchecked")
    private static void restorePinnedAfterClear(Object popup) {
        try {
            Object adapter = XiaomiEngineConfig.getObjectField(popup, "mInputMethodClipboardAdapter");
            Object curObj = XiaomiEngineConfig.getObjectField(popup, "mCurrentImeClipboardList");
            Object allObj = XiaomiEngineConfig.getObjectField(popup, "mAllClipboardList");
            Context ctx = resolveContext(adapter);
            if (adapter == null || !(curObj instanceof List<?> rawCur) || ctx == null) return;
            if (loadPins(ctx).length() == 0) return;

            List<Object> cur = (List<Object>) rawCur;
            arrangeAndTrimInPlace(adapter, cur, XiaomiEngineConfig.getClipboardLimit());
            if (cur.isEmpty()) return;

            if (allObj instanceof List<?> rawAll) {
                List<Object> all = (List<Object>) rawAll;
                all.removeAll(cur);
                all.addAll(0, cur);
            }
            XiaomiEngineConfig.callMethod(adapter, "setClipboardList", cur);
            for (Method m : XiaomiEngineConfig.findMethodsByName(
                    popup.getClass(), "maybeChangeEmptyViewAndClearButtonState")) {
                if (m.getParameterTypes().length == 1) {
                    m.invoke(popup, cur);
                }
            }
            Context saveCtx = XiaomiEngineConfig.getObjectField(popup, "mContext") instanceof Context c ? c : ctx;
            Class<?> clipMgr = XiaomiEngineConfig.findClass(
                    "com.miui.inputmethod.MiuiClipboardManager", popup.getClass().getClassLoader());
            XiaomiEngineConfig.callStaticMethod(clipMgr, "setClipboardModelList", saveCtx, new ArrayList<>(cur));
        } catch (Throwable t) {
            Log.e(XiaomiEngineConfig.TAG, "restorePinnedAfterClear failed", t);
        }
    }

    // ---- Utilities ----

    private static Context resolveContext(Object obj) {
        Object ims = XiaomiEngineConfig.getObjectField(obj, "mInputMethodService");
        if (ims instanceof Context c) return c;
        Object ctx = XiaomiEngineConfig.getObjectField(obj, "mContext");
        return ctx instanceof Context c ? c : null;
    }

    private static Context currentAppContext() {
        try {
            XiaomiEngineConfig.ensureHiddenApi();
            Object app = Class.forName("android.app.ActivityThread").getMethod("currentApplication").invoke(null);
            return app instanceof Context c ? c : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static long readTime(Object model) {
        Object t = XiaomiEngineConfig.callMethod(model, "getTime");
        return t instanceof Number n ? n.longValue() : 0L;
    }

    private static int readType(Object model) {
        Object t = XiaomiEngineConfig.callMethod(model, "getType");
        return t instanceof Number n ? n.intValue() : -1;
    }

    private static String asString(Object o) {
        return o instanceof String s ? s : "";
    }

    private static int dp(Context ctx, float dp) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, dp, ctx.getResources().getDisplayMetrics()));
    }

    private static final class RoundPinDrawable extends Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final XiaomiLineIcon icon;

        RoundPinDrawable(int bgColor, int iconType) {
            paint.setColor(bgColor);
            icon = new XiaomiLineIcon(iconType, Color.WHITE);
        }

        void update(int bgColor, int iconType) {
            paint.setColor(bgColor);
            icon.setType(iconType);
            invalidateSelf();
        }

        @Override
        public void draw(Canvas canvas) {
            Rect b = getBounds();
            if (b.width() <= 0 || b.height() <= 0) return;
            float r = Math.min(b.width(), b.height()) / 2.0f;
            canvas.drawCircle(b.exactCenterX(), b.exactCenterY(), r, paint);
            int iconR = Math.round(r * 0.82f);
            int half = iconR / 2;
            int quarter = iconR / 4;
            icon.setBounds((b.centerX() - half) - quarter, (b.centerY() - half) - quarter,
                    b.centerX() + half + quarter, b.centerY() + half + quarter);
            icon.draw(canvas);
        }

        @Override
        public void setAlpha(int alpha) {
            paint.setAlpha(alpha);
            icon.setAlpha(alpha);
            invalidateSelf();
        }

        @Override
        public void setColorFilter(ColorFilter colorFilter) {
            paint.setColorFilter(colorFilter);
            icon.setColorFilter(colorFilter);
            invalidateSelf();
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    /**
     * Thread-safe allow-list wrapper around {@code InputProvider}'s package whitelist:
     * pre-populates supported third-party IMEs so iteration/index lookups succeed, and dynamically
     * authorizes the active default IME on {@code contains()} without exposing the provider to
     * arbitrary third-party apps.
     */
    private static final class AllowedPackageList extends AbstractList<Object> {
        private final CopyOnWriteArrayList<Object> delegate;
        private volatile long lastDefaultImeCheckMs;

        AllowedPackageList(List<?> original, Context initialCtx) {
            LinkedHashSet<Object> init = new LinkedHashSet<>(original);
            init.addAll(ALLOWED_SUPER_CLIP_IMES);
            String defIme = defaultImePackage(initialCtx);
            if (defIme != null && !defIme.isEmpty()) init.add(defIme);
            this.delegate = new CopyOnWriteArrayList<>(init);
            if (initialCtx != null) {
                this.lastDefaultImeCheckMs = System.currentTimeMillis();
            }
        }

        private void ensureDefaultImePresent() {
            long now = System.currentTimeMillis();
            if (now - lastDefaultImeCheckMs < 10_000L) return;
            Context ctx = currentAppContext();
            if (ctx == null) return;
            lastDefaultImeCheckMs = now;
            String defIme = defaultImePackage(ctx);
            if (defIme != null && !defIme.isEmpty() && !delegate.contains(defIme)) {
                delegate.addIfAbsent(defIme);
            }
        }

        @Override
        public Object get(int index) {
            return delegate.get(index);
        }

        @Override
        public int size() {
            ensureDefaultImePresent();
            return delegate.size();
        }

        @Override
        public boolean contains(Object o) {
            if (delegate.contains(o)) return true;
            return o instanceof String s && isAllowedSuperClipIme(s, currentAppContext());
        }

        @Override
        public boolean containsAll(Collection<?> c) {
            for (Object item : c) {
                if (!contains(item)) return false;
            }
            return true;
        }

        @Override
        public void add(int index, Object element) {
            delegate.add(index, element);
        }

        @Override
        public Object set(int index, Object element) {
            return delegate.set(index, element);
        }

        @Override
        public Object remove(int index) {
            return delegate.remove(index);
        }

        @Override
        public Iterator<Object> iterator() {
            ensureDefaultImePresent();
            return delegate.iterator();
        }
    }

    /**
     * Thread-safe allow-list wrapper around {@code InputProvider}'s APK signature whitelist:
     * lazily populates SHA-1/SHA-256 digests of installed allowed IMEs (matching the list's
     * existing hex/colon/case format) and authorizes active allowed IME callers on {@code contains()}.
     */
    private static final class AllowedSignatureList extends AbstractList<Object> {
        private final CopyOnWriteArrayList<Object> delegate;
        private final String sample;
        private volatile boolean enriched;

        AllowedSignatureList(List<?> original, Context initialCtx) {
            this.sample = firstSignatureSample(original);
            LinkedHashSet<Object> init = new LinkedHashSet<>(original);
            if (initialCtx != null) {
                init.addAll(collectAllowedImeSignatures(initialCtx, sample));
                this.enriched = true;
            }
            this.delegate = new CopyOnWriteArrayList<>(init);
        }

        private void ensureEnriched() {
            if (enriched) return;
            Context ctx = currentAppContext();
            if (ctx == null) return;
            synchronized (this) {
                if (enriched) return;
                for (String sig : collectAllowedImeSignatures(ctx, sample)) {
                    delegate.addIfAbsent(sig);
                }
                enriched = true;
            }
        }

        @Override
        public Object get(int index) {
            ensureEnriched();
            return delegate.get(index);
        }

        @Override
        public int size() {
            ensureEnriched();
            return delegate.size();
        }

        @Override
        public boolean contains(Object o) {
            ensureEnriched();
            if (delegate.contains(o)) return true;
            if (o instanceof String s) {
                for (Object e : delegate) {
                    if (e instanceof String es && es.equalsIgnoreCase(s)) return true;
                }
            }
            return isCallerAllowedIme(null, currentAppContext());
        }

        @Override
        public boolean containsAll(Collection<?> c) {
            for (Object item : c) {
                if (!contains(item)) return false;
            }
            return true;
        }

        @Override
        public void add(int index, Object element) {
            delegate.add(index, element);
        }

        @Override
        public Object set(int index, Object element) {
            return delegate.set(index, element);
        }

        @Override
        public Object remove(int index) {
            return delegate.remove(index);
        }

        @Override
        public Iterator<Object> iterator() {
            ensureEnriched();
            return delegate.iterator();
        }
    }

    private static final class AllowedPackageSet extends AbstractSet<Object> {
        private final AllowedPackageList backing;

        AllowedPackageSet(Set<?> original, Context initialCtx) {
            this.backing = new AllowedPackageList(new ArrayList<>(original), initialCtx);
        }

        @Override
        public Iterator<Object> iterator() {
            return backing.iterator();
        }

        @Override
        public int size() {
            return backing.size();
        }

        @Override
        public boolean contains(Object o) {
            return backing.contains(o);
        }
    }

    private static final class AllowedSignatureSet extends AbstractSet<Object> {
        private final AllowedSignatureList backing;

        AllowedSignatureSet(Set<?> original, Context initialCtx) {
            this.backing = new AllowedSignatureList(new ArrayList<>(original), initialCtx);
        }

        @Override
        public Iterator<Object> iterator() {
            return backing.iterator();
        }

        @Override
        public int size() {
            return backing.size();
        }

        @Override
        public boolean contains(Object o) {
            return backing.contains(o);
        }
    }
}
