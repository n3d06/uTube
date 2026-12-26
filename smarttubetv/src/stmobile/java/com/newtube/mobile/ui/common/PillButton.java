package com.newtube.mobile.ui.common;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.util.AttributeSet;

import com.google.android.material.button.MaterialButton;

/** Material's button makes its ripple in code, so its sparkles are coloured here (see ripple_row.xml). */
public final class PillButton extends MaterialButton {
    public PillButton(Context context, AttributeSet attrs) {
        super(context, attrs);
        Drawable background = getBackground();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && background instanceof RippleDrawable
                && getRippleColor() != null) {
            ((RippleDrawable) background).setEffectColor(getRippleColor());
        }
    }
}
