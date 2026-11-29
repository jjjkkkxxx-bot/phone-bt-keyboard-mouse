/*
 * 蓝牙键鼠 (Phone BT Keyboard & Mouse)
 * Copyright (c) 2026 扣友老徐
 * Licensed under the PolyForm Noncommercial License 1.0.0.
 * See the LICENSE file in the project root for the full license text.
 */

package com.jjjkk.hidkbmouse;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

/**
 * 触控板：单指移动光标、单指轻点=左键、单指长按=右键、双指上下=滚轮。
 * 坐标系是屏幕像素，位移做小数累加，避免小动作被整数截断吃掉。
 */
public class TrackpadView extends View {

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();

    private float lastX, lastY, downX, downY;
    private float accX, accY, accScroll;
    private long downTime;
    private boolean moved;
    private boolean twoFinger;
    private static final float SENSITIVITY = 1.6f;
    private static final long LONG_PRESS_MS = 550;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean longFired;
    private boolean dragging;
    private long lastTapTime;
    private static final long DOUBLE_TAP_MS = 420;

    private final Runnable longPressRunnable = new Runnable() {
        @Override
        public void run() {
            if (moved || twoFinger || longFired) return;
            longFired = true;
            HidCore.get().mouseClick(2); // 右键
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS,
                    HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING);
        }
    };

    public TrackpadView(Context ctx) {
        super(ctx);
        setBackgroundColor(0xFF1B1E24);
        textPaint.setColor(0xFF8A93A5);
        textPaint.setTextSize(dp(13));
        textPaint.setTextAlign(Paint.Align.CENTER);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        rect.set(6, 6, getWidth() - 6, getHeight() - 6);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(1));
        paint.setColor(0xFF2E333D);
        canvas.drawRoundRect(rect, dp(12), dp(12), paint);

        paint.setStyle(Paint.Style.FILL);
        canvas.drawText("单指拖动 = 移动光标", getWidth() / 2f, getHeight() / 2f - dp(40), textPaint);
        canvas.drawText("单指轻点 = 左键", getWidth() / 2f, getHeight() / 2f - dp(20), textPaint);
        canvas.drawText("单指长按 = 右键", getWidth() / 2f, getHeight() / 2f, textPaint);
        canvas.drawText("连点两下再拖 = 拖拽选择", getWidth() / 2f, getHeight() / 2f + dp(20), textPaint);
        canvas.drawText("双指上下 = 滚轮", getWidth() / 2f, getHeight() / 2f + dp(40), textPaint);

        // 拖拽中给个明显标识，免得不知道左键是否还按着
        if (dragging) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xE0_2F7D32);
            rect.set(getWidth() / 2f - dp(72), dp(14), getWidth() / 2f + dp(72), dp(50));
            canvas.drawRoundRect(rect, dp(18), dp(18), paint);
            textPaint.setColor(Color.WHITE);
            canvas.drawText("左键按住中 · 拖动", getWidth() / 2f,
                    dp(14) + dp(24), textPaint);
            textPaint.setColor(0xFF8A93A5);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                lastX = e.getX();
                lastY = e.getY();
                downX = lastX;
                downY = lastY;
                downTime = System.currentTimeMillis();
                moved = false;
                twoFinger = false;
                longFired = false;
                accScroll = 0;
                handler.removeCallbacks(longPressRunnable);

                // 连点两下并保持按住 = 左键按下（拖动选择文本 / 拖动元素）
                boolean dblTap = !dragging && lastTapTime != 0
                        && System.currentTimeMillis() - lastTapTime < DOUBLE_TAP_MS;
                lastTapTime = 0;
                if (dblTap) {
                    dragging = true;
                    HidCore.get().mouseDown(1);
                    performHapticFeedback(HapticFeedbackConstants.LONG_PRESS,
                            HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING);
                    invalidate();
                } else {
                    handler.postDelayed(longPressRunnable, LONG_PRESS_MS);
                }
                return true;

            case MotionEvent.ACTION_POINTER_DOWN:
                twoFinger = true;
                handler.removeCallbacks(longPressRunnable);
                lastY = e.getY();
                return true;

            case MotionEvent.ACTION_MOVE:
                if (twoFinger || e.getPointerCount() >= 2) {
                    float dy = e.getY() - lastY;
                    lastY = e.getY();
                    accScroll += dy;
                    int step = (int) (accScroll / dp(40));
                    if (step != 0) {
                        HidCore.get().mouseWheel(-step * 2);
                        accScroll -= step * dp(40);
                    }
                    moved = true;
                } else {
                    float dx = e.getX() - lastX;
                    float dy = e.getY() - lastY;
                    lastX = e.getX();
                    lastY = e.getY();
                    accX += dx * SENSITIVITY;
                    accY += dy * SENSITIVITY;
                    int sx = (int) accX;
                    int sy = (int) accY;
                    if (sx != 0 || sy != 0) {
                        HidCore.get().mouseMove(sx, sy);
                        accX -= sx;
                        accY -= sy;
                    }
                    if (Math.abs(e.getX() - downX) > dp(8) || Math.abs(e.getY() - downY) > dp(8)) {
                        if (!moved) handler.removeCallbacks(longPressRunnable);
                        moved = true;
                    }
                }
                return true;

            case MotionEvent.ACTION_POINTER_UP:
                lastY = e.getY();
                return true;

            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                handler.removeCallbacks(longPressRunnable);
                if (dragging) {
                    // 拖拽结束：松开左键
                    dragging = false;
                    HidCore.get().mouseUp();
                    lastTapTime = 0;
                    invalidate();
                    return true;
                }
                if (!moved && !twoFinger && !longFired
                        && System.currentTimeMillis() - downTime < 320) {
                    HidCore.get().mouseClick(1);
                    performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP,
                            HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING);
                    performClick();
                    lastTapTime = System.currentTimeMillis();
                } else {
                    lastTapTime = 0;
                }
                twoFinger = false;
                longFired = false;
                return true;
        }
        return super.onTouchEvent(e);
    }

    @Override
    protected void onDetachedFromWindow() {
        handler.removeCallbacks(longPressRunnable);
        if (dragging) {
            dragging = false;
            HidCore.get().mouseUp();
        }
        super.onDetachedFromWindow();
    }

    @Override
    public boolean performClick() {
        super.performClick();
        return true;
    }

    private float dp(float v) {
        return v * getResources().getDisplayMetrics().density;
    }
}
