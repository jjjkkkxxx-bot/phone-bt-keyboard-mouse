package com.jjjkk.hidkbmouse;

import android.Manifest;
import android.app.Activity;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothProfile;
import android.bluetooth.BluetoothManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

public class MainActivity extends Activity implements HidCore.Listener {

    private static final int REQ_PERM = 200;

    private TextView statusText;
    private TextView logText;
    private FrameLayout container;
    private Button tabKey, tabPad, tabText;
    private EditText textInput;
    private SeekBar speedBar;
    private TextView speedLabel;
    private int currentTab = 0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        buildUi();
        HidCore.get().init(this);
        HidCore.get().setListener(this);
        updateStatus();
        ensurePermissions();
        startHidService();
    }

    private void startHidService() {
        try {
            Intent i = new Intent(this, HidService.class);
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(i);
            else startService(i);
        } catch (Throwable t) {
            log("启动前台服务失败: " + t);
        }
    }

    // ---------------- UI ----------------

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF12151A);
        root.setPadding(dp(8), dp(8), dp(8), dp(6));

        statusText = new TextView(this);
        statusText.setTextSize(15f);
        statusText.setTextColor(Color.WHITE);
        statusText.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        root.addView(statusText, slp);

        logText = new TextView(this);
        logText.setTextSize(11f);
        logText.setTextColor(0xFF8A93A5);
        logText.setSingleLine(true);
        logText.setEllipsize(android.text.TextUtils.TruncateAt.END);
        root.addView(logText);

        LinearLayout actionRow = new LinearLayout(this);
        actionRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        alp.topMargin = dp(4);
        root.addView(actionRow, alp);

        actionRow.addView(smallBtn("重新注册", new View.OnClickListener() {
            public void onClick(View v) {
                HidCore.get().register();
            }
        }));
        actionRow.addView(smallBtn("可被发现 120s", new View.OnClickListener() {
            public void onClick(View v) {
                try {
                    Intent i = new Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE);
                    i.putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 120);
                    startActivity(i);
                } catch (Throwable t) {
                    log("请求可被发现失败: " + t);
                }
            }
        }));
        actionRow.addView(smallBtn("蓝牙设置", new View.OnClickListener() {
            public void onClick(View v) {
                try {
                    startActivity(new Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS));
                } catch (Throwable t) {
                    log("打开蓝牙设置失败: " + t);
                }
            }
        }));

        LinearLayout tabRow = new LinearLayout(this);
        tabRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(40));
        tlp.topMargin = dp(6);
        tabRow.setLayoutParams(tlp);
        tabKey = tabButton("键盘");
        tabPad = tabButton("触控板");
        tabText = tabButton("文本注入");
        tabRow.addView(tabKey);
        tabRow.addView(tabPad);
        tabRow.addView(tabText);
        root.addView(tabRow);

        container = new FrameLayout(this);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
        clp.topMargin = dp(6);
        root.addView(container, clp);

        // 键盘行数多，套一层滚动，避免小屏幕上最后几行被裁掉
        ScrollView keyWrap = new ScrollView(this);
        keyWrap.setFillViewport(true);
        keyWrap.addView(new KeypadPane(this), new ScrollView.LayoutParams(
                ScrollView.LayoutParams.MATCH_PARENT, ScrollView.LayoutParams.WRAP_CONTENT));
        container.addView(keyWrap);
        container.addView(buildTrackpadPane());
        container.addView(buildTextPane());

        tabKey.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                switchTab(0);
            }
        });
        tabPad.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                switchTab(1);
            }
        });
        tabText.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                switchTab(2);
            }
        });
        switchTab(0);

        ScrollView outer = new ScrollView(this);
        outer.setFillViewport(true);
        outer.addView(root, new ScrollView.LayoutParams(
                ScrollView.LayoutParams.MATCH_PARENT, ScrollView.LayoutParams.WRAP_CONTENT));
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

    private View buildTrackpadPane() {
        LinearLayout pane = new LinearLayout(this);
        pane.setOrientation(LinearLayout.VERTICAL);

        TrackpadView pad = new TrackpadView(this);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
        pane.addView(pad, plp);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(46));
        blp.topMargin = dp(6);
        pane.addView(btnRow, blp);

        btnRow.addView(trackBtn("左键", new View.OnClickListener() {
            public void onClick(View v) {
                HidCore.get().mouseClick(1);
            }
        }));
        btnRow.addView(trackBtn("右键", new View.OnClickListener() {
            public void onClick(View v) {
                HidCore.get().mouseClick(2);
            }
        }));
        btnRow.addView(trackBtn("中键", new View.OnClickListener() {
            public void onClick(View v) {
                HidCore.get().mouseClick(4);
            }
        }));
        btnRow.addView(trackBtn("上滚", new View.OnClickListener() {
            public void onClick(View v) {
                HidCore.get().mouseWheel(1);
            }
        }));
        btnRow.addView(trackBtn("下滚", new View.OnClickListener() {
            public void onClick(View v) {
                HidCore.get().mouseWheel(-1);
            }
        }));
        return pane;
    }

    private View buildTextPane() {
        LinearLayout pane = new LinearLayout(this);
        pane.setOrientation(LinearLayout.VERTICAL);

        textInput = new EditText(this);
        textInput.setHint("粘贴要发送的文字（英文/数字/符号；中文需宿主自己开输入法）");
        textInput.setTextColor(Color.WHITE);
        textInput.setHintTextColor(0xFF6B7280);
        textInput.setTextSize(14f);
        textInput.setGravity(Gravity.TOP);
        textInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        textInput.setBackgroundColor(0xFF1B1E24);
        textInput.setMinLines(3);
        LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(110));
        pane.addView(textInput, elp);

        LinearLayout speedRow = new LinearLayout(this);
        speedRow.setOrientation(LinearLayout.HORIZONTAL);
        speedRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams srp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        srp.topMargin = dp(8);
        pane.addView(speedRow, srp);

        speedLabel = new TextView(this);
        speedLabel.setTextColor(0xFFB0B7C3);
        speedLabel.setTextSize(12f);
        speedLabel.setText("间隔 20ms");
        speedLabel.setWidth(dp(96));
        speedRow.addView(speedLabel);

        speedBar = new SeekBar(this);
        speedBar.setMax(100);
        speedBar.setProgress(20);
        LinearLayout.LayoutParams sbp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        speedRow.addView(speedBar, sbp);
        speedBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar sb, int p, boolean fromUser) {
                speedLabel.setText("间隔 " + p + "ms");
            }

            public void onStartTrackingTouch(SeekBar sb) {
            }

            public void onStopTrackingTouch(SeekBar sb) {
            }
        });

        Button send = new Button(this);
        send.setText("发送到宿主");
        send.setAllCaps(false);
        send.setTextSize(15f);
        send.setBackground(roundRect(0xFF2F7D32));
        send.setTextColor(Color.WHITE);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(48));
        blp.topMargin = dp(8);
        send.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                String t = textInput.getText() == null ? "" : textInput.getText().toString();
                if (t.trim().isEmpty()) {
                    toast("没有内容");
                    return;
                }
                HidCore.get().sendText(t, Math.max(5, speedBar.getProgress()));
                toast("开始发送 " + t.length() + " 个字符");
            }
        });
        pane.addView(send, blp);

        TextView hint = new TextView(this);
        hint.setTextColor(0xFF6B7280);
        hint.setTextSize(11f);
        hint.setText("中文/emoji 无法直接发送（HID 只能发键码）；Windows/Mac 可打拼音让宿主输入法上屏。");
        hint.setPadding(0, dp(8), 0, 0);
        pane.addView(hint);
        return pane;
    }

    private Button smallBtn(String text, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(12f);
        b.setTextColor(Color.WHITE);
        b.setMinWidth(0);
        b.setMinHeight(0);
        b.setPadding(dp(10), dp(4), dp(10), dp(4));
        b.setBackground(roundRect(0xFF2A2E36));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(36), 1f);
        lp.rightMargin = dp(4);
        b.setLayoutParams(lp);
        b.setOnClickListener(l);
        return b;
    }

    private Button tabButton(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(14f);
        b.setTextColor(Color.WHITE);
        b.setMinWidth(0);
        b.setMinHeight(0);
        b.setPadding(0, 0, 0, 0);
        b.setBackground(roundRect(0xFF24272E));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(40), 1f);
        lp.rightMargin = dp(3);
        b.setLayoutParams(lp);
        return b;
    }

    private Button trackBtn(String text, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(13f);
        b.setTextColor(Color.WHITE);
        b.setMinWidth(0);
        b.setMinHeight(0);
        b.setPadding(0, 0, 0, 0);
        b.setBackground(roundRect(0xFF2A2E36));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(46), 1f);
        lp.rightMargin = dp(3);
        b.setLayoutParams(lp);
        b.setOnClickListener(l);
        return b;
    }

    private GradientDrawable roundRect(int color) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(6));
        return d;
    }

    private void switchTab(int idx) {
        currentTab = idx;
        for (int i = 0; i < container.getChildCount(); i++) {
            container.getChildAt(i).setVisibility(i == idx ? View.VISIBLE : View.GONE);
        }
        tabKey.setBackground(roundRect(idx == 0 ? 0xFF3A6F41 : 0xFF24272E));
        tabPad.setBackground(roundRect(idx == 1 ? 0xFF3A6F41 : 0xFF24272E));
        tabText.setBackground(roundRect(idx == 2 ? 0xFF3A6F41 : 0xFF24272E));
    }

    // ---------------- 权限与服务 ----------------

    private void ensurePermissions() {
        if (Build.VERSION.SDK_INT < 31) return;
        String[] need;
        if (Build.VERSION.SDK_INT >= 33) {
            need = new String[]{Manifest.permission.BLUETOOTH_CONNECT,
                    Manifest.permission.BLUETOOTH_SCAN,
                    Manifest.permission.POST_NOTIFICATIONS};
        } else {
            need = new String[]{Manifest.permission.BLUETOOTH_CONNECT,
                    Manifest.permission.BLUETOOTH_SCAN};
        }
        boolean missing = false;
        for (String p : need) {
            if (checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) missing = true;
        }
        if (missing) requestPermissions(need, REQ_PERM);
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] granted) {
        super.onRequestPermissionsResult(code, perms, granted);
        if (code == REQ_PERM) {
            HidCore.get().register();
        }
    }

    // ---------------- HidCore.Listener ----------------

    @Override
    public void onLog(String msg) {
        logText.setText(msg);
    }

    @Override
    public void onRegistered(boolean ok) {
        updateStatus();
        if (ok) toast("HID 已注册，可在电脑/电视上配对");
    }

    @Override
    public void onConnection(int state, BluetoothDevice dev) {
        updateStatus();
    }

    private void updateStatus() {
        HidCore core = HidCore.get();
        String s;
        int color;
        if (core.isConnected()) {
            s = "● 已连接：" + core.hostName();
            color = 0xFF5CC46A;
        } else if (core.isRegistered()) {
            s = "● 已注册，等待宿主连接";
            color = 0xFFE0A93C;
        } else {
            s = "○ 未注册";
            String err = core.lastError();
            if (err != null && !err.isEmpty()) s += "（" + err + "）";
            color = 0xFFE05C5C;
        }
        statusText.setText(s);
        statusText.setTextColor(color);
    }

    private void log(String msg) {
        logText.setText(msg);
        android.util.Log.i("HIDKB", msg);
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    private int dp(int v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                getResources().getDisplayMetrics());
    }
}
