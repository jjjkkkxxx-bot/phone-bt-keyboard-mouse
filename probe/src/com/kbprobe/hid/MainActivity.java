/*
 * 蓝牙键鼠 HID 探针 (Phone BT Keyboard & Mouse Probe)
 * Copyright (c) 2026 扣友老徐
 * Licensed under the PolyForm Noncommercial License 1.0.0.
 * See the LICENSE file in the project root for the full license text.
 */

package com.kbprobe.hid;

import android.Manifest;
import android.app.Activity;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothHidDevice;
import android.bluetooth.BluetoothHidDeviceAppQosSettings;
import android.bluetooth.BluetoothHidDeviceAppSdpSettings;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.bluetooth.le.AdvertiseCallback;
import android.bluetooth.le.AdvertiseData;
import android.bluetooth.le.AdvertiseSettings;
import android.bluetooth.le.BluetoothLeAdvertiser;
import android.os.ParcelUuid;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.Set;

/**
 * HID 探针：只验证三件事
 * 1) 能否拿到 BluetoothHidDevice 代理
 * 2) registerApp 是否成功（失败时抓精确异常）
 * 3) 连接后能否发出按键
 */
public class MainActivity extends Activity {

    private static final String TAG = "HIDPROBE";
    private static final int PROFILE_HID_DEVICE = 19;
    private static final int REQ_PERM = 100;

    private TextView statusView;
    private TextView logView;
    private BluetoothAdapter adapter;
    private BluetoothHidDevice hid;
    private BluetoothDevice host;
    private final StringBuilder logBuf = new StringBuilder();
    private final SimpleDateFormat fmt = new SimpleDateFormat("HH:mm:ss", Locale.US);
    private byte[] lastKeyReport = new byte[8];
    private boolean appRegistered = false;
    private static final java.util.UUID UUID_HID_SERVICE =
            java.util.UUID.fromString("00001812-0000-1000-8000-00805f9b34fb");
    private BluetoothLeAdvertiser leAdvertiser;
    private AdvertiseCallback leAdvCallback;

    private final BluetoothProfile.ServiceListener serviceListener = new BluetoothProfile.ServiceListener() {
        @Override
        public void onServiceConnected(int profile, BluetoothProfile proxy) {
            log("onServiceConnected profile=" + profile + " proxy=" + proxy.getClass().getName());
            try {
                hid = (BluetoothHidDevice) proxy;
            } catch (Throwable t) {
                log("代理类型转换失败: " + t.getClass().getName() + ": " + t.getMessage());
                return;
            }
            registerHid();
        }

        @Override
        public void onServiceDisconnected(int profile) {
            log("onServiceDisconnected profile=" + profile);
            hid = null;
        }
    };

    private final BluetoothHidDevice.Callback callback = new BluetoothHidDevice.Callback() {
        @Override
        public void onAppStatusChanged(BluetoothDevice device, boolean registered) {
            log("onAppStatusChanged registered=" + registered + " device=" + dev(device));
        }

        @Override
        public void onConnectionStateChanged(BluetoothDevice device, int state) {
            String s = state == BluetoothProfile.STATE_CONNECTED ? "已连接"
                    : state == BluetoothProfile.STATE_DISCONNECTED ? "已断开" : ("state=" + state);
            log("onConnectionStateChanged " + s + " device=" + dev(device));
            if (state == BluetoothProfile.STATE_CONNECTED) {
                host = device;
                setStatus("已连接宿主: " + dev(device) + " —— 可以发按键了");
            } else if (state == BluetoothProfile.STATE_DISCONNECTED && host != null
                    && device != null && device.getAddress().equals(host.getAddress())) {
                host = null;
                setStatus("宿主已断开");
            }
        }

        @Override
        public void onGetReport(BluetoothDevice device, byte type, byte id, int bufferSize) {
            log("onGetReport type=" + type + " id=" + id + " size=" + bufferSize);
            try {
                byte[] report = (id == 1) ? lastKeyReport : new byte[Math.max(bufferSize, 1)];
                hid.replyReport(device, type, id, report);
            } catch (Throwable t) {
                log("replyReport 异常: " + t.getClass().getName() + ": " + t.getMessage());
            }
        }

        @Override
        public void onSetReport(BluetoothDevice device, byte type, byte id, byte[] data) {
            log("onSetReport type=" + type + " id=" + id);
            try {
                hid.reportError(device, BluetoothHidDevice.ERROR_RSP_SUCCESS);
            } catch (Throwable t) {
                log("reportError 异常: " + t);
            }
        }

        @Override
        public void onSetProtocol(BluetoothDevice device, byte protocol) {
            log("onSetProtocol protocol=" + protocol
                    + (protocol == BluetoothHidDevice.PROTOCOL_BOOT_MODE ? "(BOOT)" : "(REPORT)"));
        }

        @Override
        public void onInterruptData(BluetoothDevice device, byte reportId, byte[] data) {
            log("onInterruptData id=" + reportId);
        }

        @Override
        public void onVirtualCableUnplug(BluetoothDevice device) {
            log("onVirtualCableUnplug");
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        buildUi();
        log("机型: " + Build.MANUFACTURER + " " + Build.MODEL
                + " / Android " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")");
        log("系统版本: " + (Build.VERSION.INCREMENTAL == null ? "" : Build.VERSION.INCREMENTAL));
        ensurePermissions();
        initAdapter();

        // 不依赖用户点到按钮：启动 1.5 秒后自动发起一次注册，结果直接进日志
        new android.os.Handler(getMainLooper()).postDelayed(new Runnable() {
            @Override
            public void run() {
                if (!appRegistered) {
                    log("自动发起 HID 注册（无需手动操作）");
                    doRegister();
                }
            }
        }, 1500);
    }

    private void buildUi() {
        ScrollView outer = new ScrollView(this);
        outer.setFillViewport(true);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(12), dp(12), dp(12), dp(16));

        TextView title = new TextView(this);
        title.setText("HID 探针 " + appVersion());
        title.setTextSize(20f);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setPadding(0, dp(4), 0, dp(8));
        root.addView(title);

        statusView = new TextView(this);
        statusView.setText("未开始");
        statusView.setTextSize(15f);
        statusView.setTypeface(Typeface.DEFAULT_BOLD);
        statusView.setPadding(0, 0, 0, dp(8));
        root.addView(statusView);

        root.addView(btn("① 拿 HID 代理 + 注册", new View.OnClickListener() {
            public void onClick(View v) {
                doRegister();
            }
        }));
        root.addView(btn("② 让手机可被发现（120s）", new View.OnClickListener() {
            public void onClick(View v) {
                Intent i = new Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE);
                i.putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 120);
                try {
                    startActivity(i);
                    log("已请求可被发现 120 秒");
                } catch (Throwable t) {
                    log("请求可被发现失败: " + t);
                }
            }
        }));
        root.addView(btn("③ 发一次 'A'", new View.OnClickListener() {
            public void onClick(View v) {
                tapKey(0x04);
            }
        }));
        root.addView(btn("④ 发 'Hello'", new View.OnClickListener() {
            public void onClick(View v) {
                typeText("Hello");
            }
        }));
        root.addView(btn("⑤ 鼠标移动测试", new View.OnClickListener() {
            public void onClick(View v) {
                mouseTest();
            }
        }));
        root.addView(btn("⑥ 查看已配对设备", new View.OnClickListener() {
            public void onClick(View v) {
                dumpBonded();
            }
        }));
        root.addView(btn("⑦ 打开系统蓝牙设置", new View.OnClickListener() {
            public void onClick(View v) {
                try {
                    startActivity(new Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS));
                } catch (Throwable t) {
                    log("打开设置失败: " + t);
                }
            }
        }));
        root.addView(btn("⑧ 复制日志", new View.OnClickListener() {
            public void onClick(View v) {
                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                cm.setPrimaryClip(ClipData.newPlainText("hidprobe", logBuf.toString()));
                toastShort("日志已复制");
            }
        }));
        root.addView(btn("⑩ 试改设备类别 CoD", new View.OnClickListener() {
            public void onClick(View v) {
                tryCodTest();
            }
        }));
        root.addView(btn("⑪ 开始 BLE 广播（带 HID 0x1812）", new View.OnClickListener() {
            public void onClick(View v) {
                startLeAdvertise();
            }
        }));
        root.addView(btn("⑫ 停止 BLE 广播", new View.OnClickListener() {
            public void onClick(View v) {
                stopLeAdvertise();
            }
        }));
        root.addView(btn("⑨ 注销 HID", new View.OnClickListener() {
            public void onClick(View v) {
                try {
                    boolean ok = hid != null && hid.unregisterApp();
                    log("unregisterApp 返回 " + ok);
                } catch (Throwable t) {
                    log("unregisterApp 异常: " + t);
                }
            }
        }));

        ScrollView sv = new ScrollView(this);
        logView = new TextView(this);
        logView.setTextSize(12f);
        logView.setTypeface(Typeface.MONOSPACE);
        logView.setTextIsSelectable(true);
        logView.setTextColor(Color.parseColor("#DDDDDD"));
        logView.setBackgroundColor(Color.parseColor("#1E1E1E"));
        logView.setPadding(dp(8), dp(8), dp(8), dp(8));
        sv.addView(logView);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(320));
        lp.topMargin = dp(10);
        root.addView(sv, lp);

        outer.addView(root, new ScrollView.LayoutParams(
                ScrollView.LayoutParams.MATCH_PARENT, ScrollView.LayoutParams.WRAP_CONTENT));

        // Android 15+ 强制 edge-to-edge，内容会顶到 y=0 被状态栏盖住，必须自己吃 insets
        outer.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                int t, b, l, r;
                if (Build.VERSION.SDK_INT >= 30) {
                    android.graphics.Insets bars = insets.getInsets(
                            WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                    t = bars.top;
                    b = bars.bottom;
                    l = bars.left;
                    r = bars.right;
                } else {
                    t = insets.getSystemWindowInsetTop();
                    b = insets.getSystemWindowInsetBottom();
                    l = insets.getSystemWindowInsetLeft();
                    r = insets.getSystemWindowInsetRight();
                }
                v.setPadding(l, t, r, b);
                return insets;
            }
        });

        setContentView(outer);
    }

    private String appVersion() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Throwable t) {
            return "?";
        }
    }

    /**
     * 设备类别（Class of Device）可改性探针。
     * 目标：把本机类别从"手机(0x02010C)"改成"外设-键盘+鼠标(0x05C0)"，
     * 看能否骗过只列外设的电视蓝牙扫描列表。
     */
    private void tryCodTest() {
        log("======== CoD 测试开始 ========");
        try {
            java.lang.reflect.Method get = BluetoothAdapter.class.getMethod("getBluetoothClass");
            Object cur = get.invoke(adapter);
            log("当前 CoD: " + cur);
            if (cur != null) {
                try {
                    java.lang.reflect.Method toInt = cur.getClass().getMethod("getDeviceClass");
                    log("当前 deviceClass 整数: 0x"
                            + Integer.toHexString((Integer) toInt.invoke(cur)));
                } catch (Throwable t) {
                    log("读 deviceClass 整数失败: " + t.getClass().getSimpleName());
                }
            }
        } catch (Throwable t) {
            Throwable c = t.getCause() != null ? t.getCause() : t;
            log("getBluetoothClass 被拦: " + c.getClass().getName() + ": " + c.getMessage());
        }

        try {
            Class<?> bcCls = Class.forName("android.bluetooth.BluetoothClass");
            Object target;
            try {
                java.lang.reflect.Constructor<?> c = bcCls.getDeclaredConstructor(int.class);
                c.setAccessible(true);
                target = c.newInstance(0x05C0); // Peripheral / Keyboard + Pointing
            } catch (Throwable t) {
                log("构造 BluetoothClass(0x05C0) 失败: " + t.getClass().getSimpleName()
                        + ": " + t.getMessage());
                target = null;
            }
            if (target != null) {
                java.lang.reflect.Method set = BluetoothAdapter.class
                        .getMethod("setBluetoothClass", bcCls);
                Object r = set.invoke(adapter, target);
                log("setBluetoothClass(0x05C0) 返回 " + r);
            } else {
                // 退一步：直接调用静态常量构造
                try {
                    java.lang.reflect.Field f = bcCls
                            .getField("MINOR_PERIPHERAL_KEYBOARD_POINTING");
                    log("常量 MINOR_PERIPHERAL_KEYBOARD_POINTING = "
                            + f.getInt(null) + "（仅信息）");
                } catch (Throwable ignored) {
                }
            }
        } catch (Throwable t) {
            Throwable c = t.getCause() != null ? t.getCause() : t;
            log("setBluetoothClass 失败: " + c.getClass().getName() + ": " + c.getMessage());
        }

        try {
            java.lang.reflect.Method get = BluetoothAdapter.class.getMethod("getBluetoothClass");
            log("改后 CoD: " + get.invoke(adapter));
        } catch (Throwable t) {
            log("改后读回失败: " + t.getClass().getSimpleName());
        }

        try {
            Class<?> sp = Class.forName("android.os.SystemProperties");
            java.lang.reflect.Method g = sp.getMethod("get", String.class);
            log("系统属性 bluetooth.device.class_of_device = "
                    + g.invoke(null, "bluetooth.device.class_of_device"));
        } catch (Throwable t) {
            log("读系统属性失败: " + t.getClass().getSimpleName());
        }

        log("当前扫描模式 getScanMode=" + adapter.getScanMode()
                + "（3=可被发现）");
        log("======== CoD 测试结束 ========");
    }

    /**
     * BLE 广播探针：只播一段带 HID 服务 UUID(0x1812) 的可连接广播，
     * 不做 GATT 服务。目的仅是验证"电视的添加配件列表会不会列出 BLE HID 广播"。
     */
    private void startLeAdvertise() {
        log("======== BLE 广播测试开始 ========");
        if (adapter == null) {
            log("适配器为空，先开蓝牙");
            return;
        }
        try {
            log("支持多广播 isMultipleAdvertisementSupported="
                    + adapter.isMultipleAdvertisementSupported());
            leAdvertiser = adapter.getBluetoothLeAdvertiser();
            if (leAdvertiser == null) {
                log("getBluetoothLeAdvertiser 返回 null（蓝牙未开 / 无权限 / 机型不支持）");
                return;
            }
            AdvertiseSettings settings = new AdvertiseSettings.Builder()
                    .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY)
                    .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_HIGH)
                    .setConnectable(true)
                    .setTimeout(0)
                    .build();
            AdvertiseData data = new AdvertiseData.Builder()
                    .setIncludeDeviceName(false)
                    .setIncludeTxPowerLevel(false)
                    .addServiceUuid(new ParcelUuid(UUID_HID_SERVICE))
                    .build();
            AdvertiseData scanResp = new AdvertiseData.Builder()
                    .setIncludeDeviceName(true)
                    .addServiceUuid(new ParcelUuid(UUID_HID_SERVICE))
                    .build();
            leAdvCallback = new AdvertiseCallback() {
                @Override
                public void onStartSuccess(AdvertiseSettings s) {
                    log("广播已启动 ✅ txPower=" + s.getTxPowerLevel()
                            + " 连接性=" + s.isConnectable());
                    log("现在去电视「添加配件」列表看有没有「" + safeName() + "」");
                }

                @Override
                public void onStartFailure(int errorCode) {
                    log("广播启动失败 ❌ errorCode=" + errorCode + " " + advErrorText(errorCode));
                }
            };
            leAdvertiser.startAdvertising(settings, data, scanResp, leAdvCallback);
            log("已调用 startAdvertising（UUID=00001812 HID Service）");
        } catch (Throwable t) {
            log("BLE 广播异常: " + t.getClass().getName() + ": " + t.getMessage());
        }
    }

    private void stopLeAdvertise() {
        try {
            if (leAdvertiser != null && leAdvCallback != null) {
                leAdvertiser.stopAdvertising(leAdvCallback);
                log("已停止 BLE 广播");
            } else {
                log("当前没有在广播");
            }
        } catch (Throwable t) {
            log("停止广播异常: " + t.getClass().getSimpleName());
        }
    }

    private String advErrorText(int code) {
        switch (code) {
            case AdvertiseCallback.ADVERTISE_FAILED_ALREADY_STARTED:
                return "(已在广播中)";
            case AdvertiseCallback.ADVERTISE_FAILED_DATA_TOO_LARGE:
                return "(广播数据超长)";
            case AdvertiseCallback.ADVERTISE_FAILED_FEATURE_UNSUPPORTED:
                return "(机型不支持该广播特性)";
            case AdvertiseCallback.ADVERTISE_FAILED_INTERNAL_ERROR:
                return "(内部错误，常见于蓝牙刚开或省电限制)";
            case AdvertiseCallback.ADVERTISE_FAILED_TOO_MANY_ADVERTISERS:
                return "(广播槽位已满，先关掉别的广播 App)";
            default:
                return "(未知)";
        }
    }

    private String safeName() {
        try {
            String n = adapter == null ? null : adapter.getName();
            return n == null ? "本机" : n;
        } catch (Throwable t) {
            return "本机";
        }
    }

    private Button btn(String text, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(6);
        b.setLayoutParams(lp);
        return b;
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }

    private void ensurePermissions() {
        if (Build.VERSION.SDK_INT < 31) return;
        String[] need = new String[]{Manifest.permission.BLUETOOTH_CONNECT,
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_ADVERTISE};
        boolean missing = false;
        for (String p : need) {
            if (checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) missing = true;
        }
        if (missing) {
            log("申请运行时权限 BLUETOOTH_CONNECT / BLUETOOTH_SCAN / BLUETOOTH_ADVERTISE");
            requestPermissions(need, REQ_PERM);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        for (int i = 0; i < permissions.length; i++) {
            log("权限 " + permissions[i] + " -> "
                    + (grantResults[i] == PackageManager.PERMISSION_GRANTED ? "已授予" : "被拒绝"));
        }
    }

    private void initAdapter() {
        try {
            BluetoothManager bm = (BluetoothManager) getSystemService(Context.BLUETOOTH_SERVICE);
            adapter = bm == null ? null : bm.getAdapter();
            if (adapter == null) {
                log("拿不到 BluetoothAdapter");
                setStatus("拿不到蓝牙适配器");
                return;
            }
            String nm, addr, on;
            try { nm = adapter.getName(); } catch (Throwable t) { nm = "?(" + t.getClass().getSimpleName() + ")"; }
            try { addr = adapter.getAddress(); } catch (Throwable t) { addr = "?(" + t.getClass().getSimpleName() + ")"; }
            try { on = String.valueOf(adapter.isEnabled()); } catch (Throwable t) { on = "?(" + t.getClass().getSimpleName() + ")"; }
            log("适配器: " + nm + " 地址=" + addr + " 开启=" + on);
            log("是否支持 BLE: " + getPackageManager().hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE));
        } catch (Throwable t) {
            log("初始化适配器异常: " + t.getClass().getName() + ": " + t.getMessage());
        }
    }

    private void doRegister() {
        if (adapter == null) {
            log("适配器为空，先检查蓝牙");
            return;
        }
        if (!adapter.isEnabled()) {
            log("蓝牙未开启，请先打开蓝牙");
            setStatus("蓝牙未开启");
            return;
        }
        try {
            boolean ok = adapter.getProfileProxy(this, serviceListener, PROFILE_HID_DEVICE);
            log("getProfileProxy(HID_DEVICE=19) 返回 " + ok);
            if (!ok) setStatus("拿不到 HID 代理（关键失败点）");
        } catch (Throwable t) {
            log("getProfileProxy 异常: " + t.getClass().getName() + ": " + t.getMessage());
        }
    }

    private void registerHid() {
        if (appRegistered) {
            log("已注册成功，忽略重复注册");
            return;
        }
        if (hid == null) {
            log("代理为空，registerApp 无法调用");
            return;
        }
        try {
            BluetoothHidDeviceAppSdpSettings sdp = new BluetoothHidDeviceAppSdpSettings(
                    "Phone KB/Mouse",
                    "Android phone acting as Bluetooth keyboard and mouse",
                    "Doubao",
                    BluetoothHidDevice.SUBCLASS1_COMBO,
                    HID_DESCRIPTOR);
            BluetoothHidDeviceAppQosSettings qos = new BluetoothHidDeviceAppQosSettings(
                    BluetoothHidDeviceAppQosSettings.SERVICE_BEST_EFFORT, 0, 0, 0, 11250, 0);
            boolean ok = hid.registerApp(sdp, qos, qos, getMainExecutor(), callback);
            if (ok) appRegistered = true;
            log("registerApp 返回 " + ok + (ok ? "  ✅ 注册成功" : "  ❌ 注册被拒"));
            setStatus(ok ? "HID 已注册，等待宿主配对" : "registerApp 返回 false（被系统拒绝）");
        } catch (SecurityException se) {
            log("registerApp 抛出 SecurityException: " + se.getMessage());
            setStatus("SecurityException —— 缺 BLUETOOTH_PRIVILEGED，本条路被封");
            Log.e(TAG, "registerApp SecurityException", se);
        } catch (Throwable t) {
            log("registerApp 抛出 " + t.getClass().getName() + ": " + t.getMessage());
            setStatus("registerApp 异常: " + t.getClass().getName());
            Log.e(TAG, "registerApp failed", t);
        }
    }

    private void requireHost() {
        if (host == null) {
            log("还没有已连接的宿主，先在电脑上配对并连接");
            toastShort("未连接宿主");
            return;
        }
    }

    private void tapKey(int keycode) {
        requireHost();
        if (host == null) return;
        try {
            byte[] down = new byte[]{0, 0, (byte) keycode, 0, 0, 0, 0, 0};
            lastKeyReport = down;
            boolean a = hid.sendReport(host, 1, down);
            sleep(60);
            byte[] up = new byte[8];
            lastKeyReport = up;
            boolean b = hid.sendReport(host, 1, up);
            log("按键 keycode=" + keycode + " sendDown=" + a + " sendUp=" + b);
        } catch (Throwable t) {
            log("sendReport 异常: " + t.getClass().getName() + ": " + t.getMessage());
        }
    }

    private void typeText(String text) {
        requireHost();
        if (host == null) return;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            int code = asciiToHid(c);
            if (code < 0) {
                log("字符 '" + c + "' 无映射，跳过");
                continue;
            }
            int mod = Character.isUpperCase(c) ? 0x02 : 0x00;
            try {
                lastKeyReport = new byte[]{(byte) mod, 0, (byte) code, 0, 0, 0, 0, 0};
                hid.sendReport(host, 1, lastKeyReport);
                sleep(15);
                lastKeyReport = new byte[8];
                hid.sendReport(host, 1, lastKeyReport);
                sleep(15);
            } catch (Throwable t) {
                log("打字中断: " + t.getMessage());
                return;
            }
            sleep(40);
        }
        log("已发送文本: " + text);
    }

    private void mouseTest() {
        requireHost();
        if (host == null) return;
        try {
            for (int i = 0; i < 8; i++) {
                boolean ok = hid.sendReport(host, 2, new byte[]{0, 6, 0, 0});
                if (!ok) {
                    log("鼠标第 " + (i + 1) + " 包发送失败");
                    return;
                }
                sleep(30);
            }
            log("鼠标移动 8 步完成");
        } catch (Throwable t) {
            log("鼠标异常: " + t.getClass().getName() + ": " + t.getMessage());
        }
    }

    private void dumpBonded() {
        try {
            Set<BluetoothDevice> set = adapter.getBondedDevices();
            log("已配对设备 " + set.size() + " 个:");
            for (BluetoothDevice d : set) {
                log("  - " + d.getName() + " (" + d.getAddress() + ")");
            }
        } catch (Throwable t) {
            log("读取配对列表失败: " + t.getClass().getName() + ": " + t.getMessage());
        }
    }

    private int asciiToHid(char c) {
        if (c >= 'a' && c <= 'z') return 0x04 + (c - 'a');
        if (c >= 'A' && c <= 'Z') return 0x04 + (c - 'A');
        if (c >= '1' && c <= '9') return 0x1E + (c - '1');
        switch (c) {
            case '0': return 0x27;
            case ' ': return 0x2C;
            case '\n': return 0x28;
            case '.': return 0x37;
            case ',': return 0x36;
            case '-': return 0x2D;
            case '_': return 0x2D;
            case '/': return 0x38;
            case '@': return 0x1F;
            default: return -1;
        }
    }

    private void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException ignored) {
        }
    }

    private void toastShort(final String s) {
        runOnUiThread(new Runnable() {
            public void run() {
                android.widget.Toast.makeText(MainActivity.this, s, android.widget.Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void setStatus(final String s) {
        runOnUiThread(new Runnable() {
            public void run() {
                statusView.setText(s);
            }
        });
    }

    private void log(final String s) {
        Log.i(TAG, s);
        runOnUiThread(new Runnable() {
            public void run() {
                logBuf.append(fmt.format(new Date())).append("  ").append(s).append('\n');
                logView.setText(logBuf.toString());
            }
        });
    }

    private static String dev(BluetoothDevice d) {
        if (d == null) return "null";
        try {
            return d.getName() + "/" + d.getAddress();
        } catch (Throwable t) {
            return "?";
        }
    }

    @Override
    protected void onDestroy() {
        try {
            if (hid != null) {
                hid.unregisterApp();
                adapter.closeProfileProxy(PROFILE_HID_DEVICE, hid);
            }
        } catch (Throwable t) {
            Log.w(TAG, "cleanup: " + t);
        }
        super.onDestroy();
    }

    private static final byte[] HID_DESCRIPTOR = buildDescriptor();

    private static byte[] buildDescriptor() {
        int[] d = new int[]{
                // ---- Keyboard, Report ID 1 ----
                0x05, 0x01, 0x09, 0x06, 0xA1, 0x01, 0x85, 0x01,
                0x05, 0x07, 0x19, 0xE0, 0x29, 0xE7, 0x15, 0x00, 0x25, 0x01,
                0x75, 0x01, 0x95, 0x08, 0x81, 0x02,
                0x75, 0x08, 0x95, 0x01, 0x81, 0x01,
                0x05, 0x07, 0x19, 0x00, 0x2A, 0xFF, 0x00, 0x15, 0x00, 0x26, 0xFF, 0x00,
                0x75, 0x08, 0x95, 0x06, 0x81, 0x00,
                0x05, 0x08, 0x19, 0x01, 0x29, 0x05, 0x15, 0x00, 0x25, 0x01,
                0x75, 0x01, 0x95, 0x05, 0x91, 0x02, 0x95, 0x01, 0x75, 0x03, 0x91, 0x01,
                0xC0,
                // ---- Mouse, Report ID 2 ----
                0x05, 0x01, 0x09, 0x02, 0xA1, 0x01, 0x85, 0x02, 0x09, 0x01, 0xA1, 0x00,
                0x05, 0x09, 0x19, 0x01, 0x29, 0x03, 0x15, 0x00, 0x25, 0x01,
                0x95, 0x03, 0x75, 0x01, 0x81, 0x02,
                0x95, 0x01, 0x75, 0x05, 0x81, 0x01,
                0x05, 0x01, 0x09, 0x30, 0x09, 0x31, 0x09, 0x38, 0x15, 0x81, 0x25, 0x7F,
                0x75, 0x08, 0x95, 0x03, 0x81, 0x06,
                0xC0, 0xC0,
                // ---- Consumer control, Report ID 3 ----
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
