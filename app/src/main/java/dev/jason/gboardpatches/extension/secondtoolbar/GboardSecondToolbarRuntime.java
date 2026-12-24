package dev.jason.gboardpatches.extension.secondtoolbar;

import android.content.res.ColorStateList;
import android.graphics.BlendModeColorFilter;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.PorterDuffColorFilter;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.widget.ImageView;
import java.lang.reflect.Method;

/** XGboard shim: only the icon tint helper of Gboard-patches' second toolbar (GPL-3.0). */
public final class GboardSecondToolbarRuntime {
    private static volatile Method sPorterDuffGetColor;
    private static volatile boolean sPorterDuffChecked;

    private GboardSecondToolbarRuntime() { }

    public static Integer extractImageViewTintColor(ImageView imageView) {
        if (imageView == null) return null;
        ColorStateList tintList = imageView.getImageTintList();
        if (tintList != null) {
            int color = tintList.getColorForState(imageView.getDrawableState(), tintList.getDefaultColor());
            if (Color.alpha(color) >= 32) return color;
        }
        Integer filterColor = extractFilterColor(imageView.getColorFilter());
        if (filterColor != null) return filterColor;
        Drawable drawable = imageView.getDrawable();
        if (drawable != null) {
            Integer drawableFilter = extractFilterColor(drawable.getColorFilter());
            if (drawableFilter != null) return drawableFilter;
            if (drawable instanceof ColorDrawable solid && Color.alpha(solid.getColor()) >= 32) {
                return solid.getColor();
            }
        }
        return null;
    }

    private static Integer extractFilterColor(ColorFilter filter) {
        if (filter instanceof BlendModeColorFilter blend) {
            int color = blend.getColor();
            if (Color.alpha(color) >= 32) return color;
        } else if (filter instanceof PorterDuffColorFilter pd) {
            Integer color = extractPorterDuffColor(pd);
            if (color != null && Color.alpha(color) >= 32) return color;
        }
        return null;
    }

    private static Integer extractPorterDuffColor(PorterDuffColorFilter filter) {
        try {
            Method m = sPorterDuffGetColor;
            if (m == null && !sPorterDuffChecked) {
                sPorterDuffChecked = true;
                m = PorterDuffColorFilter.class.getMethod("getColor");
                m.setAccessible(true);
                sPorterDuffGetColor = m;
            }
            if (m != null) {
                Object val = m.invoke(filter);
                if (val instanceof Integer c) return c;
            }
        } catch (Throwable ignored) { }
        return null;
    }
}
