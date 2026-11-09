package com.jjjkk.hidkbmouse;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

/**
 * 触控板：单指移动光标、单指轻点=左键、双指上下=滚轮。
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
        canvas.drawText("单指拖动 = 移动光标", getWidth() / 2f, getHeight() / 2f - dp(18), textPaint);
        canvas.drawText("单指轻点 = 左键", getWidth() / 2f, getHeight() / 2f + dp(2), textPaint);
        canvas.drawText("双指上下 = 滚轮", getWidth() / 2f, getHeight() / 2f + dp(22), textPaint);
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
                accScroll = 0;
                return true;

            case MotionEvent.ACTION_POINTER_DOWN:
                twoFinger = true;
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
                    if (Math.abs(e.getX() - downX) > dp(8) || Math.abs(e.getY() - downY) > dp(8)) moved = true;
                }
                return true;

            case MotionEvent.ACTION_POINTER_UP:
                lastY = e.getY();
                return true;

            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (!moved && !twoFinger && System.currentTimeMillis() - downTime < 320) {
                    HidCore.get().mouseClick(1);
                    performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP,
                            HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING);
                    performClick();
                }
                twoFinger = false;
                return true;
        }
        return super.onTouchEvent(e);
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
