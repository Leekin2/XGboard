package io.github.leekin2.xgboard;

import android.content.res.Resources;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/**
 * HyperClipFix finds the clipboard panel and its tabs by their Chinese labels ("剪贴板",
 * "常用语"), so on any other system language the clipboard groups never switch on. These hooks
 * add a language-independent fallback (the panel's own view ids) and Turkish group labels.
 */
final class EngineLocale {
    private static final String HOOK = "com.clipboardfix.CrossDeviceClipboardHook";
    /** Clipboard group names per system language; Chinese (and unknown) keeps the engine's own labels. */
    private static final java.util.Map<String, String[]> LABELS = java.util.Map.of(
            "tr", new String[]{"Pano", "Bağlantılar", "Görseller", "Metinler", "Diğer",
                    "Ses ve video", "Uygulamalar", "Çoklu dosya", "Dosyalar"},
            "en", new String[]{"Clipboard", "Links", "Images", "Text", "Other",
                    "Audio & video", "Apps", "Multiple files", "Files"},
            "ru", new String[]{"Буфер", "Ссылки", "Изображения", "Текст", "Другое",
                    "Аудио и видео", "Приложения", "Несколько файлов", "Файлы"},
            "es", new String[]{"Portapapeles", "Enlaces", "Imágenes", "Texto", "Otros",
                    "Audio y vídeo", "Apps", "Varios archivos", "Archivos"});

    private static String[] labels() {
        String lang = java.util.Locale.getDefault().getLanguage();
        if ("zh".equals(lang)) return null;
        String[] l = LABELS.get(lang);
        return l != null ? l : LABELS.get("en");
    }

    private static final java.util.concurrent.atomic.AtomicBoolean INSTALLED =
            new java.util.concurrent.atomic.AtomicBoolean(false);
    private static final java.util.Set<String> CALLERS = java.util.Set.of(
            "applyTabLabel", "injectGroupChip", "resetGroupToAll");

    private EngineLocale() { }

    static void install(XGboardModule module, ClassLoader loader) {
        if (module == null || loader == null || !INSTALLED.compareAndSet(false, true)) return;
        Class<?> hook;
        try {
            hook = loader.loadClass(HOOK);
        } catch (Throwable missing) {
            INSTALLED.set(false);
            return;
        }
        for (Method m : hook.getDeclaredMethods()) {
            String name = m.getName();
            if (CALLERS.contains(name)) {
                try { module.deoptimize(m); } catch (Throwable ignored) { }
                continue;
            }
            Class<?>[] p = m.getParameterTypes();
            try {
                switch (name) {
                    case "isClipboardPanel" -> {
                        if (p.length != 1 || !View.class.isAssignableFrom(p[0])) continue;
                        try { module.deoptimize(m); } catch (Throwable ignored) { }
                        module.hook(m, chain -> {
                            Object r = chain.proceed();
                            if (Boolean.TRUE.equals(r)) return r;
                            return navigator((View) chain.getArg(0)) != null;
                        });
                    }
                    case "findClipboardTab", "findPhraseTab" -> {
                        if (p.length != 1 || !View.class.isAssignableFrom(p[0])) continue;
                        int index = name.equals("findClipboardTab") ? 0 : 1;
                        try { module.deoptimize(m); } catch (Throwable ignored) { }
                        module.hook(m, chain -> {
                            Object r = chain.proceed();
                            if (r != null) return r;
                            List<TextView> tabs = tabs((View) chain.getArg(0));
                            return tabs.size() > index ? tabs.get(index) : null;
                        });
                    }
                    case "labelFor" -> {
                        if (p.length != 1 || p[0] != int.class) continue;
                        try { module.deoptimize(m); } catch (Throwable ignored) { }
                        module.hook(m, chain -> {
                            String[] l = labels();
                            if (l == null) return chain.proceed();
                            int i = (Integer) chain.getArg(0);
                            return i >= 0 && i < l.length ? l[i] : l[0];
                        });
                    }
                    default -> { }
                }
            } catch (Throwable failure) {
                module.error("locale hook skipped: " + name, failure);
            }
        }
    }

    private static final java.util.Map<Resources, java.util.Map<String, Integer>> NAV_IDS =
            new java.util.WeakHashMap<>();

    private static int navId(Resources res, String pkg) {
        if (res == null || pkg == null || pkg.isEmpty()) return 0;
        synchronized (NAV_IDS) {
            java.util.Map<String, Integer> byPkg = NAV_IDS.get(res);
            if (byPkg != null) {
                Integer cached = byPkg.get(pkg);
                if (cached != null) return cached;
            }
        }
        int id = res.getIdentifier("clipboard_top_navigator", "id", pkg);
        // Never cache 0: a foreign popup's Resources (e.g. Gboard) would poison "com.miui.phrase" permanently.
        if (id != 0) {
            synchronized (NAV_IDS) {
                NAV_IDS.computeIfAbsent(res, k -> new java.util.HashMap<>()).put(pkg, id);
            }
        }
        return id;
    }

    private static boolean isNavigatorId(Resources res, int id) {
        if (res == null || id == 0 || id == View.NO_ID) return false;
        try {
            return "clipboard_top_navigator".equals(res.getResourceEntryName(id));
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** The clipboard panel's tab strip (com.miui.phrase id clipboard_top_navigator), if present. */
    private static View navigator(View root) {
        if (root == null) return null;
        try {
            Resources res = root.getResources();
            int id = navId(res, "com.miui.phrase");
            if (id == 0) id = navId(res, root.getContext().getPackageName());
            if (id == 0 || !isNavigatorId(res, id)) return null;
            View found = root.findViewById(id);
            if (found != null && isNavigatorId(found.getResources(), found.getId())) {
                return found;
            }
            return null;
        } catch (Throwable t) {
            return null;
        }
    }

    /** Tab labels in logical start-to-end order: clipboard first, phrases second. */
    private static List<TextView> tabs(View root) {
        List<TextView> out = new ArrayList<>();
        View nav = navigator(root);
        if (nav != null) collect(nav, out);
        if (out.size() > 1 && hasLaidOutBounds(out)) {
            boolean rtl = nav.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
            out.sort((a, b) -> {
                int[] x = new int[2], y = new int[2];
                a.getLocationOnScreen(x);
                b.getLocationOnScreen(y);
                return rtl ? Integer.compare(y[0], x[0]) : Integer.compare(x[0], y[0]);
            });
        }
        return out;
    }

    private static boolean hasLaidOutBounds(List<TextView> views) {
        int firstX = Integer.MIN_VALUE;
        boolean distinct = false;
        int[] loc = new int[2];
        for (TextView t : views) {
            if (t.getWidth() <= 0) return false;
            t.getLocationOnScreen(loc);
            if (firstX == Integer.MIN_VALUE) firstX = loc[0];
            else if (loc[0] != firstX) distinct = true;
        }
        return distinct;
    }

    private static void collect(View v, List<TextView> out) {
        if (v == null || v.getVisibility() != View.VISIBLE) return;
        if (v instanceof TextView t && t.getText() != null && t.getText().length() > 0) out.add(t);
        if (v instanceof ViewGroup g) for (int i = 0; i < g.getChildCount(); i++) collect(g.getChildAt(i), out);
    }
}
