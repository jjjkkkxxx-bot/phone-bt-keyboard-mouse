/*
 * 蓝牙键鼠 (Phone BT Keyboard & Mouse)
 * Copyright (c) 2026 扣友老徐
 * Licensed under the PolyForm Noncommercial License 1.0.0.
 * See the LICENSE file in the project root for the full license text.
 */

package com.jjjkk.hidkbmouse;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

/** 统一的按键外观：圆角 + 点按水波纹 + 系统默认短促震动 */
public final class Fx {

    public static final int COLOR_KEY = 0xFF3A3F4B;
    public static final int COLOR_SPECIAL = 0xFF24272E;
    public static final int COLOR_ACTIVE = 0xFF2F7D32;
    public static final int COLOR_BAR = 0xFF2A2E36;

    private Fx() {
    }

    public static GradientDrawable roundRect(Context ctx, int color, float radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(radiusDp * ctx.getResources().getDisplayMetrics().density);
        return d;
    }

    /** 圆角底色 + 白色水波纹的点按效果 */
    public static RippleDrawable rippleBackground(Context ctx, int color, float radiusDp) {
        GradientDrawable base = roundRect(ctx, color, radiusDp);
        if (Build.VERSION.SDK_INT >= 21) {
            return new RippleDrawable(ColorStateList.valueOf(0x66FFFFFF), base, null);
        }
        return null;
    }

    public static void applyKeyBackground(View v, int color, float radiusDp) {
        RippleDrawable r = rippleBackground(v.getContext(), color, radiusDp);
        if (r != null) v.setBackground(r);
        else v.setBackground(roundRect(v.getContext(), color, radiusDp));
    }

    /** 按下瞬间给一次系统默认的短促触感反馈（跟随系统"触摸震动"开关） */
    public static void pressable(final View v) {
        v.setHapticFeedbackEnabled(true);
        v.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View view, MotionEvent e) {
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP,
                            HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING);
                    view.setAlpha(0.55f);
                } else if (e.getActionMasked() == MotionEvent.ACTION_UP
                        || e.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                    view.setAlpha(1f);
                }
                return false; // 不拦截，click 照常触发
            }
        });
    }
}
