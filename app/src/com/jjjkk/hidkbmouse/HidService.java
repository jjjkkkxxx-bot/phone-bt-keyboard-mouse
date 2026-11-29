/*
 * 蓝牙键鼠 (Phone BT Keyboard & Mouse)
 * Copyright (c) 2026 扣友老徐
 * Licensed under the PolyForm Noncommercial License 1.0.0.
 * See the LICENSE file in the project root for the full license text.
 */

package com.jjjkk.hidkbmouse;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;

/**
 * 前台服务：只为把进程钉住，让 HID 注册和蓝牙长连接不被系统回收。
 * HID 的具体收发在 HidCore 里，两侧同进程共享同一实例。
 */
public class HidService extends Service {

    public static final String CHANNEL_ID = "hid_kb_mouse";
    public static final int NOTIF_ID = 2001;

    private PowerManager.WakeLock wakeLock;

    @Override
    public void onCreate() {
        super.onCreate();
        createChannel();
        Notification n = buildNotification("蓝牙键鼠待命", "打开应用后可被电脑/电视/游戏机配对使用");

        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIF_ID, n, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE);
        } else {
            startForeground(NOTIF_ID, n);
        }

        // 保持 CPU 唤醒，避免息屏后蓝牙链路被省电策略掐断
        try {
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "HIDKB:service");
            wakeLock.setReferenceCounted(false);
            wakeLock.acquire();
        } catch (Throwable ignored) {
        }

        HidCore.get().init(this);
        HidCore.get().register();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        return START_STICKY;
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationChannel ch = new NotificationChannel(CHANNEL_ID, "蓝牙键鼠", NotificationManager.IMPORTANCE_LOW);
        ch.setDescription("保持手机作为蓝牙键盘鼠标运行");
        ch.setShowBadge(false);
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        nm.createNotificationChannel(ch);
    }

    private Notification buildNotification(String title, String text) {
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            b = new Notification.Builder(this, CHANNEL_ID);
        } else {
            b = new Notification.Builder(this);
        }
        b.setContentTitle(title)
                .setContentText(text)
                .setSmallIcon(android.R.drawable.ic_menu_upload)
                .setOngoing(true)
                .setCategory(Notification.CATEGORY_SERVICE);
        return b.build();
    }

    /** 供界面更新通知文字（可选） */
    public void updateNotification(String title, String text) {
        try {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            nm.notify(NOTIF_ID, buildNotification(title, text));
        } catch (Throwable ignored) {
        }
    }

    @Override
    public void onDestroy() {
        try {
            HidCore.get().unregister();
            if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        } catch (Throwable ignored) {
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
