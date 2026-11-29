/*
 * 蓝牙键鼠 (Phone BT Keyboard & Mouse)
 * Copyright (c) 2026 扣友老徐
 * Licensed under the PolyForm Noncommercial License 1.0.0.
 * See the LICENSE file in the project root for the full license text.
 */

package com.jjjkk.hidkbmouse;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothHidDevice;
import android.bluetooth.BluetoothHidDeviceAppQosSettings;
import android.bluetooth.BluetoothHidDeviceAppSdpSettings;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * HID 核心：持有 BluetoothHidDevice 注册与三个 Report（键盘/鼠标/多媒体）。
 * 全部发送动作走单线程队列，避免 UI 线程阻塞，也保证报数不会交错。
 */
public class HidCore {

    private static final String TAG = "HIDKB";
    public static final int PROFILE_HID_DEVICE = 19;
    public static final int RID_KEYBOARD = 1;
    public static final int RID_MOUSE = 2;
    public static final int RID_CONSUMER = 3;

    public static final int MOD_CTRL = 0x01;
    public static final int MOD_SHIFT = 0x02;
    public static final int MOD_ALT = 0x04;
    public static final int MOD_GUI = 0x08;

    /** 蓝牙设备名后缀，便于在宿主的设备列表里一眼认出这是模拟键鼠 */
    private static final String NAME_SUFFIX = "·模拟键鼠";
    private static final String PREF = "hidkb";
    private static final String KEY_ORIG_NAME = "orig_bt_name";
    private static final String KEY_LAST_HOST = "last_host_mac";

    public interface Listener {
        void onLog(String msg);

        void onRegistered(boolean ok);

        void onConnection(int state, BluetoothDevice dev);

        void onTextResult(int sent, int skipped);
    }

    private static HidCore inst;

    public static synchronized HidCore get() {
        if (inst == null) inst = new HidCore();
        return inst;
    }

    private HidCore() {
    }

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private Context ctx;
    private BluetoothAdapter adapter;
    private BluetoothHidDevice hid;
    private volatile BluetoothDevice host;
    private volatile boolean registered;
    /** 当前按下的鼠标键位图：1=左 2=右 4=中 */
    private volatile int buttonsState;
    private Listener listener;
    private String lastError = "";

    public void init(Context c) {
        if (ctx == null && c != null) ctx = c.getApplicationContext();
    }

    public void setListener(Listener l) {
        listener = l;
    }

    public boolean isRegistered() {
        return registered;
    }

    public boolean isConnected() {
        return registered && host != null;
    }

    public String hostName() {
        BluetoothDevice d = host;
        if (d == null) return "未连接";
        try {
            String n = d.getName();
            return n == null ? d.getAddress() : n;
        } catch (Throwable t) {
            return "已连接";
        }
    }

    public String lastError() {
        return lastError;
    }

    private final BluetoothProfile.ServiceListener proxyListener = new BluetoothProfile.ServiceListener() {
        @Override
        public void onServiceConnected(int profile, BluetoothProfile proxy) {
            log("拿到 HID 代理: " + proxy.getClass().getSimpleName());
            try {
                hid = (BluetoothHidDevice) proxy;
            } catch (Throwable t) {
                log("代理转型失败: " + t);
                return;
            }
            doRegisterApp();
        }

        @Override
        public void onServiceDisconnected(int profile) {
            log("HID 代理断开");
            hid = null;
            registered = false;
            notifyRegistered(false);
        }
    };

    private final BluetoothHidDevice.Callback callback = new BluetoothHidDevice.Callback() {
        @Override
        public void onAppStatusChanged(BluetoothDevice device, boolean isRegistered) {
            registered = isRegistered;
            log("注册状态: " + isRegistered);
            notifyRegistered(isRegistered);
        }

        @Override
        public void onConnectionStateChanged(BluetoothDevice device, int state) {
            log("连接状态: " + stateName(state) + " <- " + dev(device));
            if (state == BluetoothProfile.STATE_CONNECTED) {
                host = device;
                rememberHost(device);
            } else if (state == BluetoothProfile.STATE_DISCONNECTED) {
                host = null;
                buttonsState = 0;
            }
            notifyConnection(state, device);
        }

        @Override
        public void onGetReport(BluetoothDevice device, byte type, byte id, int bufferSize) {
            try {
                hid.replyReport(device, type, id, new byte[]{0, 0, 0, 0, 0, 0, 0, 0});
            } catch (Throwable t) {
                Log.w(TAG, "replyReport: " + t);
            }
        }

        @Override
        public void onSetReport(BluetoothDevice device, byte type, byte id, byte[] data) {
            try {
                hid.reportError(device, BluetoothHidDevice.ERROR_RSP_SUCCESS);
            } catch (Throwable ignored) {
            }
        }

        @Override
        public void onSetProtocol(BluetoothDevice device, byte protocol) {
            log("宿主协议: " + (protocol == BluetoothHidDevice.PROTOCOL_BOOT_MODE ? "BOOT" : "REPORT"));
        }

        @Override
        public void onInterruptData(BluetoothDevice device, byte reportId, byte[] data) {
        }

        @Override
        public void onVirtualCableUnplug(BluetoothDevice device) {
            log("宿主断开虚拟线缆");
            host = null;
            notifyConnection(BluetoothProfile.STATE_DISCONNECTED, device);
        }
    };

    /** 注册 HID 从设备 */
    public void register() {
        if (registered) {
            log("已经注册成功，跳过重复注册");
            return;
        }
        try {
            if (adapter == null) {
                BluetoothManager bm = (BluetoothManager) ctx.getSystemService(Context.BLUETOOTH_SERVICE);
                adapter = bm == null ? null : bm.getAdapter();
            }
            if (adapter == null) {
                lastError = "无法获取蓝牙适配器";
                log(lastError);
                return;
            }
            if (!adapter.isEnabled()) {
                lastError = "蓝牙未开启";
                log(lastError);
                return;
            }
            boolean ok = adapter.getProfileProxy(ctx, proxyListener, PROFILE_HID_DEVICE);
            log("getProfileProxy 返回 " + ok);
            if (!ok) {
                lastError = "拿不到 HID 代理";
                notifyRegistered(false);
            }
        } catch (Throwable t) {
            lastError = t.getClass().getSimpleName() + ": " + t.getMessage();
            log("注册异常 " + lastError);
            notifyRegistered(false);
        }
    }

    public void unregister() {
        try {
            if (hid != null) {
                hid.unregisterApp();
                adapter.closeProfileProxy(PROFILE_HID_DEVICE, hid);
            }
        } catch (Throwable t) {
            log("注销异常: " + t);
        }
        hid = null;
        registered = false;
        host = null;
        buttonsState = 0;
        restoreName();
    }

    /**
     * 把本机蓝牙名临时加后缀，宿主设备列表里就能一眼认出"这是手机模拟的键鼠"。
     * 原始名字存进 SharedPreferences，退出时还原（进程被杀也能还原）。
     */
    private void applyNameSuffix() {
        try {
            if (adapter == null) return;
            String cur = adapter.getName();
            if (cur == null || cur.isEmpty()) return;
            if (cur.endsWith(NAME_SUFFIX)) return;
            SharedPreferences sp = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
            sp.edit().putString(KEY_ORIG_NAME, cur).apply();
            boolean ok = adapter.setName(cur + NAME_SUFFIX);
            log("设备名 -> " + cur + NAME_SUFFIX + "（" + (ok ? "成功" : "被系统拒绝") + "）");
        } catch (Throwable t) {
            log("改设备名失败: " + t.getClass().getSimpleName() + " " + t.getMessage());
        }
    }

    public void restoreName() {
        try {
            if (adapter == null) return;
            SharedPreferences sp = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
            String orig = sp.getString(KEY_ORIG_NAME, null);
            if (orig == null) return;
            String cur = adapter.getName();
            if (cur == null || !cur.endsWith(NAME_SUFFIX)) {
                sp.edit().remove(KEY_ORIG_NAME).apply();
                return;
            }
            adapter.setName(orig);
            sp.edit().remove(KEY_ORIG_NAME).apply();
            log("设备名已还原: " + orig);
        } catch (Throwable t) {
            log("还原设备名失败: " + t.getClass().getSimpleName());
        }
    }

    private String displayName() {
        try {
            String n = adapter == null ? null : adapter.getName();
            if (n != null && !n.isEmpty()) return n;
        } catch (Throwable ignored) {
        }
        return "Phone KB/Mouse";
    }

    private void rememberHost(BluetoothDevice d) {
        try {
            if (ctx == null || d == null) return;
            ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
                    .edit().putString(KEY_LAST_HOST, d.getAddress()).apply();
        } catch (Throwable ignored) {
        }
    }

    public String lastHostMac() {
        if (ctx == null) return null;
        return ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString(KEY_LAST_HOST, null);
    }

    /**
     * 主动连接上次连过的宿主。
     * 修的是"App 更新/重启后，电脑端不再自动重连"——重启后由手机侧发起即可。
     */
    public void reconnect() {
        if (hid == null) {
            log("HID 未就绪，先完成注册");
            return;
        }
        if (host != null) {
            log("已经连着 " + hostName() + "，无需重连");
            return;
        }
        final String mac = lastHostMac();
        if (mac == null || mac.isEmpty()) {
            log("没有历史宿主，请在电脑/电视端发起连接");
            return;
        }
        worker.execute(new Runnable() {
            public void run() {
                for (int i = 0; i < 3; i++) {
                    if (host != null) return;
                    try {
                        BluetoothDevice d = adapter.getRemoteDevice(mac);
                        boolean ok = hid.connect(d);
                        log("主动连接 " + mac + " 第 " + (i + 1) + " 次 = " + ok);
                    } catch (Throwable t) {
                        log("主动连接异常: " + t.getClass().getSimpleName() + " " + t.getMessage());
                    }
                    sleep(1500);
                }
                if (host == null) log("三次主动连接都没成功，请在电脑端删掉设备后重新配对");
            }
        });
    }

    private void doRegisterApp() {
        if (hid == null) return;
        try {
            // 先给本机蓝牙名打上后缀，宿主端看到的设备名就带"模拟键鼠"
            applyNameSuffix();
            BluetoothHidDeviceAppSdpSettings sdp = new BluetoothHidDeviceAppSdpSettings(
                    displayName(),
                    "Android phone acting as Bluetooth keyboard and mouse",
                    "Doubao",
                    BluetoothHidDevice.SUBCLASS1_COMBO,
                    HID_DESCRIPTOR);
            BluetoothHidDeviceAppQosSettings qos = new BluetoothHidDeviceAppQosSettings(
                    BluetoothHidDeviceAppQosSettings.SERVICE_BEST_EFFORT, 0, 0, 0, 11250, 0);
            boolean ok = hid.registerApp(sdp, qos, qos, ctx.getMainExecutor(), callback);
            log("registerApp 返回 " + ok);
            if (!ok) {
                lastError = "系统拒绝 registerApp（可能缺 BLUETOOTH_PRIVILEGED）";
                notifyRegistered(false);
            } else {
                // 注册成功后主动去连上次的宿主，省得每次都在电脑端手动点
                ui.postDelayed(new Runnable() {
                    public void run() {
                        reconnect();
                    }
                }, 800);
            }
        } catch (Throwable t) {
            lastError = t.getClass().getSimpleName() + ": " + t.getMessage();
            log("registerApp 异常 " + lastError);
            notifyRegistered(false);
        }
    }

    // ---------------- 发送 ----------------

    public void tapKey(final int mods, final int usage) {
        worker.execute(new Runnable() {
            public void run() {
                tapKeySync(mods, usage);
            }
        });
    }

    private void tapKeySync(int mods, int usage) {
        if (!ready()) return;
        byte[] down = new byte[]{(byte) mods, 0, (byte) usage, 0, 0, 0, 0, 0};
        byte[] up = new byte[8];
        try {
            hid.sendReport(host, RID_KEYBOARD, down);
            sleep(25);
            hid.sendReport(host, RID_KEYBOARD, up);
            sleep(25);
        } catch (Throwable t) {
            log("按键发送失败: " + t);
        }
    }

    /** 把一段文本当作按键序列打出去（宿主自己用输入法组合） */
    public void sendText(final String text, final int delayMs) {
        worker.execute(new Runnable() {
            public void run() {
                if (!ready()) {
                    log("未连接宿主，文本未发送");
                    ui.post(new Runnable() {
                        public void run() {
                            if (listener != null) listener.onTextResult(-1, 0);
                        }
                    });
                    return;
                }
                int sent = 0, skipped = 0;
                for (int i = 0; i < text.length(); i++) {
                    char c = text.charAt(i);
                    if (c == '\r') continue;
                    int usage;
                    int mods = 0;
                    if (c == '\n') {
                        usage = 0x28;
                    } else {
                        usage = KeyMap.usage(c);
                        if (usage <= 0) {
                            skipped++;
                            continue;
                        }
                        if (KeyMap.needShift(c)) mods = MOD_SHIFT;
                    }
                    tapKeySync(mods, usage);
                    sent++;
                    if (delayMs > 0) sleep(delayMs);
                }
                final String msg = "已发送 " + sent + " 个字符" + (skipped > 0 ? "，跳过 " + skipped + " 个（中文/表情需宿主输入法支持）" : "");
                log(msg);
                final int fs = sent, fk = skipped;
                ui.post(new Runnable() {
                    public void run() {
                        if (listener != null) listener.onTextResult(fs, fk);
                    }
                });
            }
        });
    }

    public void mouseMove(final int dx, final int dy) {
        worker.execute(new Runnable() {
            public void run() {
                sendMouse(dx, dy, 0);
            }
        });
    }

    public void mouseClick(final int button) {
        worker.execute(new Runnable() {
            public void run() {
                if (!ready()) return;
                buttonsState |= button;
                sendMouse(0, 0, 0);
                sleep(40);
                buttonsState = 0;
                sendMouse(0, 0, 0);
            }
        });
    }

    /** 按住鼠标键不放（配合移动实现拖拽选择 / 拖元素 / 画长线） */
    public void mouseDown(final int button) {
        worker.execute(new Runnable() {
            public void run() {
                if (!ready()) {
                    log("未连接，按下无效");
                    return;
                }
                buttonsState |= button;
                sendMouse(0, 0, 0);
                log("鼠标按下 button=" + button + " state=" + buttonsState);
            }
        });
    }

    /** 松开所有鼠标键 */
    public void mouseUp() {
        worker.execute(new Runnable() {
            public void run() {
                if (!ready()) return;
                buttonsState = 0;
                sendMouse(0, 0, 0);
                log("鼠标松开 state=0");
            }
        });
    }

    public void mouseWheel(final int amount) {
        worker.execute(new Runnable() {
            public void run() {
                sendMouse(0, 0, amount);
            }
        });
    }

    public void consumer(final int usage) {
        worker.execute(new Runnable() {
            public void run() {
                if (!ready()) return;
                try {
                    hid.sendReport(host, RID_CONSUMER, new byte[]{(byte) (usage & 0xFF), (byte) ((usage >> 8) & 0xFF)});
                    sleep(40);
                    hid.sendReport(host, RID_CONSUMER, new byte[]{0, 0});
                } catch (Throwable t) {
                    log("媒体键失败: " + t);
                }
            }
        });
    }

    /**
     * 所有鼠标报文都带当前按键状态。
     * 关键：移动报文也必须带住按下的键位，否则宿主会认为每次移动都伴随"松开"，
     * 表现就是画图程序里只能点出点、拉不出线。
     */
    private void sendMouse(int dx, int dy, int wheel) {
        if (!ready()) return;
        int x = clamp(dx, -127, 127);
        int y = clamp(dy, -127, 127);
        int w = clamp(wheel, -127, 127);
        try {
            hid.sendReport(host, RID_MOUSE,
                    new byte[]{(byte) buttonsState, (byte) x, (byte) y, (byte) w});
        } catch (Throwable t) {
            log("鼠标发送失败: " + t);
        }
    }

    private static int clamp(int v, int lo, int hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    private boolean ready() {
        if (!registered || hid == null || host == null) return false;
        return true;
    }

    private void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException ignored) {
        }
    }

    // ---------------- 回调 ----------------

    private void notifyRegistered(final boolean ok) {
        ui.post(new Runnable() {
            public void run() {
                if (listener != null) listener.onRegistered(ok);
            }
        });
    }

    private void notifyConnection(final int state, final BluetoothDevice d) {
        ui.post(new Runnable() {
            public void run() {
                if (listener != null) listener.onConnection(state, d);
            }
        });
    }

    public void log(final String msg) {
        Log.i(TAG, msg);
        ui.post(new Runnable() {
            public void run() {
                if (listener != null) listener.onLog(msg);
            }
        });
    }

    private static String stateName(int s) {
        switch (s) {
            case BluetoothProfile.STATE_CONNECTED:
                return "已连接";
            case BluetoothProfile.STATE_CONNECTING:
                return "连接中";
            case BluetoothProfile.STATE_DISCONNECTING:
                return "断开中";
            case BluetoothProfile.STATE_DISCONNECTED:
                return "已断开";
            default:
                return "state=" + s;
        }
    }

    private static String dev(BluetoothDevice d) {
        if (d == null) return "null";
        try {
            return d.getName() + "/" + d.getAddress();
        } catch (Throwable t) {
            return "?";
        }
    }

    // ---------------- HID 描述符：键盘 + 鼠标 + 多媒体 ----------------

    private static final byte[] HID_DESCRIPTOR = buildDescriptor();

    private static byte[] buildDescriptor() {
        int[] d = new int[]{
                // Keyboard, Report ID 1
                0x05, 0x01, 0x09, 0x06, 0xA1, 0x01, 0x85, 0x01,
                0x05, 0x07, 0x19, 0xE0, 0x29, 0xE7, 0x15, 0x00, 0x25, 0x01,
                0x75, 0x01, 0x95, 0x08, 0x81, 0x02,
                0x75, 0x08, 0x95, 0x01, 0x81, 0x01,
                0x05, 0x07, 0x19, 0x00, 0x2A, 0xFF, 0x00, 0x15, 0x00, 0x26, 0xFF, 0x00,
                0x75, 0x08, 0x95, 0x06, 0x81, 0x00,
                0x05, 0x08, 0x19, 0x01, 0x29, 0x05, 0x15, 0x00, 0x25, 0x01,
                0x75, 0x01, 0x95, 0x05, 0x91, 0x02, 0x95, 0x01, 0x75, 0x03, 0x91, 0x01,
                0xC0,
                // Mouse, Report ID 2
                0x05, 0x01, 0x09, 0x02, 0xA1, 0x01, 0x85, 0x02, 0x09, 0x01, 0xA1, 0x00,
                0x05, 0x09, 0x19, 0x01, 0x29, 0x03, 0x15, 0x00, 0x25, 0x01,
                0x95, 0x03, 0x75, 0x01, 0x81, 0x02,
                0x95, 0x01, 0x75, 0x05, 0x81, 0x01,
                0x05, 0x01, 0x09, 0x30, 0x09, 0x31, 0x09, 0x38, 0x15, 0x81, 0x25, 0x7F,
                0x75, 0x08, 0x95, 0x03, 0x81, 0x06,
                0xC0, 0xC0,
                // Consumer, Report ID 3
                0x05, 0x0C, 0x09, 0x01, 0xA1, 0x01, 0x85, 0x03,
                0x15, 0x00, 0x26, 0xFF, 0x03, 0x19, 0x00, 0x2A, 0xFF, 0x03,
                0x75, 0x10, 0x95, 0x01, 0x81, 0x00,
                0xC0
        };
        byte[] out = new byte[d.length];
        for (int i = 0; i < d.length; i++) out[i] = (byte) d[i];
        return out;
    }
}
