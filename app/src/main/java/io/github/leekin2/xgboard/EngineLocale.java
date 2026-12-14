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

    private EngineLocale() { }

    static void install(XGboardModule module, ClassLoader loader) {
        Class<?> hook;
        try {
            hook = loader.loadClass(HOOK);
        } catch (Throwable missing) {
            return;
        }
        for (Method m : hook.getDeclaredMethods()) {
            Class<?>[] p = m.getParameterTypes();
            switch (m.getName()) {
                case "isClipboardPanel" -> {
                    if (p.length != 1 || !View.class.isAssignableFrom(p[0])) continue;
                    module.hook(m, chain -> {
                        Object r = chain.proceed();
                        if (Boolean.TRUE.equals(r)) return r;
                        return navigator((View) chain.getArg(0)) != null;
                    });
                }
                case "findClipboardTab", "findPhraseTab" -> {
                    if (p.length != 1 || !View.class.isAssignableFrom(p[0])) continue;
                    int index = m.getName().equals("findClipboardTab") ? 0 : 1;
                    module.hook(m, chain -> {
                        Object r = chain.proceed();
                        if (r != null) return r;
                        List<TextView> tabs = tabs((View) chain.getArg(0));
                        return tabs.size() > index ? tabs.get(index) : null;
                    });
                }
                case "labelFor" -> {
                    if (p.length != 1 || p[0] != int.class) continue;
                    module.hook(m, chain -> {
                        String[] l = labels();
                        if (l == null) return chain.proceed();
                        int i = (Integer) chain.getArg(0);
                        return i >= 0 && i < l.length ? l[i] : l[0];
                    });
                }
                default -> { }
            }
        }
    }

    private static final java.util.Map<String, Integer> NAV_IDS = new java.util.concurrent.ConcurrentHashMap<>();

    private static int navId(Resources res, String pkg) {
        Integer id = NAV_IDS.get(pkg);
        if (id == null) {
            id = res.getIdentifier("clipboard_top_navigator", "id", pkg);
            NAV_IDS.put(pkg, id);
        }
        return id;
    }

    /** The clipboard panel's tab strip (com.miui.phrase id clipboard_top_navigator), if present. */
    private static View navigator(View root) {
        if (root == null) return null;
        try {
            Resources res = root.getResources();
            int id = navId(res, "com.miui.phrase");
            if (id == 0) id = navId(res, root.getContext().getPackageName());
            return id == 0 ? null : root.findViewById(id);
        } catch (Throwable t) {
            return null;
        }
    }

    /** Tab labels in on-screen order: clipboard first, phrases second. */
    private static List<TextView> tabs(View root) {
        List<TextView> out = new ArrayList<>();
        View nav = navigator(root);
        if (nav != null) collect(nav, out);
        out.sort((a, b) -> {
            int[] x = new int[2], y = new int[2];
            a.getLocationOnScreen(x);
            b.getLocationOnScreen(y);
            return Integer.compare(x[0], y[0]);
        });
        return out;
    }

    private static void collect(View v, List<TextView> out) {
        if (v instanceof TextView t && t.getText() != null && t.getText().length() > 0 && t.isShown()) out.add(t);
        if (v instanceof ViewGroup g) for (int i = 0; i < g.getChildCount(); i++) collect(g.getChildAt(i), out);
    }
}
