package dev.jason.gboardpatches.extension.secondtoolbar;

import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.PorterDuffColorFilter;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.widget.ImageView;

/** XGboard shim: only the icon tint helper of Gboard-patches' second toolbar (GPL-3.0). */
public final class GboardSecondToolbarRuntime {
    private GboardSecondToolbarRuntime() { }

    public static Integer extractImageViewTintColor(ImageView imageView) {
        if (imageView == null) return null;
        ColorStateList tintList = imageView.getImageTintList();
        if (tintList != null) {
            int color = tintList.getColorForState(imageView.getDrawableState(), tintList.getDefaultColor());
            if (Color.alpha(color) >= 32) return color;
        }
        Drawable drawable = imageView.getDrawable();
        if (drawable instanceof ColorDrawable solid && Color.alpha(solid.getColor()) >= 32) return solid.getColor();
        if (imageView.getColorFilter() instanceof PorterDuffColorFilter) return null;
        return null;
    }
}
