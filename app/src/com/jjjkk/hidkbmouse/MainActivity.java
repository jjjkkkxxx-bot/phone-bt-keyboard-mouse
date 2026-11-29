/*
 * 蓝牙键鼠 (Phone BT Keyboard & Mouse)
 * Copyright (c) 2026 扣友老徐
 * Licensed under the PolyForm Noncommercial License 1.0.0.
 * See the LICENSE file in the project root for the full license text.
 */

package com.jjjkk.hidkbmouse;

import android.Manifest;
import android.app.Activity;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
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

/**
 * 竖屏：上半键盘、下半触控板；横屏：左边键盘、右边触控板。
 * 跟随重力自动旋转（fullUser，尊重系统旋转锁），旋转时只重排布局、不重建 Activity。
 */
public class MainActivity extends Activity implements HidCore.Listener {

    private static final int REQ_PERM = 200;

    private TextView statusText;
    private TextView logText;
    private Button orientBtn;
    private LinearLayout body;
    private ScrollView keyWrap;
    private KeypadPane keypad;
    private LinearLayout padWrap;
    private LinearLayout textPane;
    private Button textToggle;
    private EditText textInput;
    private SeekBar speedBar;
    private TextView speedLabel;
    private LinearLayout aboutPane;
    private Button aboutBtn;
    private boolean textMode = false;
    private boolean aboutMode = false;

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

    @Override
    public void onConfigurationChanged(Configuration cfg) {
        super.onConfigurationChanged(cfg);
        applyOrientationLayout();
    }

    // ---------------- UI ----------------

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF12151A);
        root.setPadding(dp(8), dp(6), dp(8), dp(6));

        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);
        root.addView(topRow, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        statusText = new TextView(this);
        statusText.setTextSize(15f);
        statusText.setTextColor(Color.WHITE);
        statusText.setGravity(Gravity.CENTER_VERTICAL);
        statusText.setSingleLine(true);
        statusText.setEllipsize(android.text.TextUtils.TruncateAt.END);
        topRow.addView(statusText, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        orientBtn = new Button(this);
        orientBtn.setAllCaps(false);
        orientBtn.setTextSize(12f);
        orientBtn.setTextColor(Color.WHITE);
        orientBtn.setMinWidth(0);
        orientBtn.setMinHeight(0);
        orientBtn.setPadding(0, 0, 0, 0);
        Fx.applyKeyBackground(orientBtn, Fx.COLOR_BAR, 6);
        Fx.pressable(orientBtn);
        LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(dp(84), dp(34));
        olp.leftMargin = dp(6);
        orientBtn.setLayoutParams(olp);
        orientBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                // 手动强制切方向，给没开自动旋转的人用
                boolean land = getResources().getConfiguration().orientation
                        == Configuration.ORIENTATION_LANDSCAPE;
                setRequestedOrientation(land ? ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                        : ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE);
            }
        });
        orientBtn.setOnLongClickListener(new View.OnLongClickListener() {
            public boolean onLongClick(View v) {
                // 长按：交还给重力感应
                setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
                toast("已恢复跟随重力感应");
                return true;
            }
        });
        aboutBtn = new Button(this);
        aboutBtn.setAllCaps(false);
        aboutBtn.setText("关于");
        aboutBtn.setTextSize(12f);
        aboutBtn.setTextColor(Color.WHITE);
        aboutBtn.setMinWidth(0);
        aboutBtn.setMinHeight(0);
        aboutBtn.setPadding(0, 0, 0, 0);
        Fx.applyKeyBackground(aboutBtn, Fx.COLOR_BAR, 6);
        Fx.pressable(aboutBtn);
        LinearLayout.LayoutParams ablp = new LinearLayout.LayoutParams(dp(64), dp(34));
        ablp.rightMargin = dp(6);
        aboutBtn.setLayoutParams(ablp);
        aboutBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                toggleAboutMode();
            }
        });
        topRow.addView(aboutBtn);
        topRow.addView(orientBtn);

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
        actionRow.addView(smallBtn("可被发现", new View.OnClickListener() {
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
        actionRow.addView(smallBtn("连接上次", new View.OnClickListener() {
            public void onClick(View v) {
                HidCore.get().reconnect();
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

        textToggle = smallBtn("文本(实验)", new View.OnClickListener() {
            public void onClick(View v) {
                toggleTextMode();
            }
        });
        actionRow.addView(textToggle);

        FrameLayout container = new FrameLayout(this);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
        clp.topMargin = dp(6);
        root.addView(container, clp);

        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        container.addView(body, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        keyWrap = new ScrollView(this);
        keyWrap.setFillViewport(true);
        keypad = new KeypadPane(this);
        keyWrap.addView(keypad, new ScrollView.LayoutParams(
                ScrollView.LayoutParams.MATCH_PARENT, ScrollView.LayoutParams.WRAP_CONTENT));
        body.addView(keyWrap, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1.25f));

        padWrap = buildPadPane();
        body.addView(padWrap, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        textPane = buildTextPane();
        textPane.setVisibility(View.GONE);
        container.addView(textPane, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        aboutPane = buildAboutPane();
        aboutPane.setVisibility(View.GONE);
        container.addView(aboutPane, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        // 直接在根布局上消费系统栏 insets（不能再套 ScrollView，否则 body 的 weight 高度会塌成 0）
        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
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
                v.setPadding(l + dp(8), t + dp(6), r + dp(8), b + dp(6));
                return insets;
            }
        });
        setContentView(root);
        applyOrientationLayout();
    }

    /** 竖屏上下分，横屏左右分 */
    private void applyOrientationLayout() {
        boolean land = getResources().getConfiguration().orientation
                == Configuration.ORIENTATION_LANDSCAPE;
        body.setOrientation(land ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);

        LinearLayout.LayoutParams klp = (LinearLayout.LayoutParams) keyWrap.getLayoutParams();
        LinearLayout.LayoutParams plp = (LinearLayout.LayoutParams) padWrap.getLayoutParams();

        if (land) {
            klp.width = 0;
            klp.height = LinearLayout.LayoutParams.MATCH_PARENT;
            klp.weight = 1.75f;
            klp.topMargin = 0;
            klp.rightMargin = dp(6);
            plp.width = 0;
            plp.height = LinearLayout.LayoutParams.MATCH_PARENT;
            plp.weight = 1f;
        } else {
            // 竖屏：键盘按内容高度占住自己那块，剩余高度全给触控板，避免中间大片空白
            klp.width = LinearLayout.LayoutParams.MATCH_PARENT;
            klp.height = LinearLayout.LayoutParams.WRAP_CONTENT;
            klp.weight = 0f;
            klp.topMargin = 0;
            klp.rightMargin = 0;
            plp.width = LinearLayout.LayoutParams.MATCH_PARENT;
            plp.height = 0;
            plp.weight = 1f;
        }
        keyWrap.setLayoutParams(klp);
        padWrap.setLayoutParams(plp);

        // 竖屏窄，键矮一点；横屏高度紧，再矮一点
        if (keypad != null) keypad.setKeyHeightDp(land ? 30 : 34);

        if (orientBtn != null) orientBtn.setText(land ? "转竖屏" : "转横屏");
    }

    private LinearLayout buildPadPane() {
        LinearLayout pane = new LinearLayout(this);
        pane.setOrientation(LinearLayout.VERTICAL);

        TrackpadView pad = new TrackpadView(this);
        pane.addView(pad, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(44));
        blp.topMargin = dp(4);
        pane.addView(btnRow, blp);

        btnRow.addView(holdBtn("按住左键"));
        btnRow.addView(padBtn("右键", new View.OnClickListener() {
            public void onClick(View v) {
                HidCore.get().mouseClick(2);
            }
        }));
        btnRow.addView(padBtn("中键", new View.OnClickListener() {
            public void onClick(View v) {
                HidCore.get().mouseClick(4);
            }
        }));
        btnRow.addView(padBtn("上滚", new View.OnClickListener() {
            public void onClick(View v) {
                HidCore.get().mouseWheel(1);
            }
        }));
        btnRow.addView(padBtn("下滚", new View.OnClickListener() {
            public void onClick(View v) {
                HidCore.get().mouseWheel(-1);
            }
        }));
        return pane;
    }

    private LinearLayout buildTextPane() {
        LinearLayout pane = new LinearLayout(this);
        pane.setOrientation(LinearLayout.VERTICAL);
        pane.setBackgroundColor(0xFF12151A);
        pane.setPadding(dp(4), dp(4), dp(4), dp(4));

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        pane.addView(head);

        TextView t = new TextView(this);
        t.setText("文本注入（实验功能）");
        t.setTextColor(Color.WHITE);
        t.setTextSize(15f);
        t.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(t, new LinearLayout.LayoutParams(0, dp(36), 1f));

        Button back = smallBtn("返回键鼠", new View.OnClickListener() {
            public void onClick(View v) {
                toggleTextMode();
            }
        });
        head.addView(back);

        textInput = new EditText(this);
        textInput.setHint("粘贴要发送的文字（英文/数字/符号；中文需宿主自己开输入法）");
        textInput.setTextColor(Color.WHITE);
        textInput.setHintTextColor(0xFF6B7280);
        textInput.setTextSize(14f);
        textInput.setGravity(Gravity.TOP);
        textInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        textInput.setBackgroundColor(0xFF1B1E24);
        textInput.setMinLines(3);
        pane.addView(textInput, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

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
        speedRow.addView(speedBar, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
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
        send.setBackground(Fx.rippleBackground(this, Fx.COLOR_ACTIVE, 8));
        Fx.pressable(send);
        send.setTextColor(Color.WHITE);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(48));
        blp.topMargin = dp(8);
        send.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                String s = textInput.getText() == null ? "" : textInput.getText().toString();
                if (s.trim().isEmpty()) {
                    toast("没有内容");
                    return;
                }
                HidCore.get().sendText(s, Math.max(5, speedBar.getProgress()));
                toast("已排队发送，结果看日志行");
            }
        });
        pane.addView(send, blp);

        TextView hint = new TextView(this);
        hint.setTextColor(0xFF6B7280);
        hint.setTextSize(11f);
        hint.setText("实验功能：HID 只能发键码，只支持 英文/数字/半角符号（中文与 emoji 会被跳过，宿主不会收到）。"
                + "Windows/Mac 可打拼音让宿主输入法上屏；PS5/电视无输入法，只能英文。"
                + "发送时请确保宿主上的输入框处于焦点。");
        hint.setPadding(0, dp(6), 0, 0);
        pane.addView(hint);
        return pane;
    }

    /** 回到键鼠主界面，复位两个覆盖页状态 */
    private void showMain() {
        textMode = false;
        aboutMode = false;
        body.setVisibility(View.VISIBLE);
        textPane.setVisibility(View.GONE);
        aboutPane.setVisibility(View.GONE);
        textToggle.setText("文本");
    }

    private void toggleTextMode() {
        if (aboutMode) showMain();
        textMode = !textMode;
        body.setVisibility(textMode ? View.GONE : View.VISIBLE);
        textPane.setVisibility(textMode ? View.VISIBLE : View.GONE);
        textToggle.setText(textMode ? "键鼠" : "文本");
        if (textMode) {
            textInput.requestFocus();
        }
    }

    private void toggleAboutMode() {
        if (textMode) showMain();
        aboutMode = !aboutMode;
        body.setVisibility(aboutMode ? View.GONE : View.VISIBLE);
        aboutPane.setVisibility(aboutMode ? View.VISIBLE : View.GONE);
    }

    private LinearLayout buildAboutPane() {
        LinearLayout pane = new LinearLayout(this);
        pane.setOrientation(LinearLayout.VERTICAL);
        pane.setBackgroundColor(0xFF12151A);
        pane.setPadding(dp(4), dp(4), dp(4), dp(4));

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        pane.addView(head);

        TextView title = new TextView(this);
        title.setText("关于与许可");
        title.setTextColor(Color.WHITE);
        title.setTextSize(15f);
        title.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(title, new LinearLayout.LayoutParams(0, dp(36), 1f));

        Button back = smallBtn("返回键鼠", new View.OnClickListener() {
            public void onClick(View v) {
                showMain();
            }
        });
        head.addView(back);

        ScrollView scroll = new ScrollView(this);
        pane.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(content, new ScrollView.LayoutParams(
                ScrollView.LayoutParams.MATCH_PARENT, ScrollView.LayoutParams.WRAP_CONTENT));

        String ver = "1.6.1";
        try {
            ver = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Throwable ignore) {
        }

        content.addView(label("蓝牙键鼠（Phone BT Keyboard & Mouse）", 15f, Color.WHITE, 0));
        content.addView(label("版本 v" + ver, 12f, 0xFFB0B7C3, 6));
        content.addView(label("Copyright (c) 2026 扣友老徐", 13f, 0xFFE0A93C, 10));

        content.addView(label("许可协议", 13f, Color.WHITE, 12));
        content.addView(label("PolyForm Noncommercial License 1.0.0", 12f, 0xFFB0B7C3, 2));
        content.addView(label("https://polyformproject.org/licenses/noncommercial/1.0.0", 11f, 0xFF8A93A5, 8));

        String[] points = {
                "· 非商业目的：可使用、修改与公开分发，包括 fork 与提交 Pull Request",
                "· 禁止任何商业用途；商用须取得版权人书面授权",
                "· 不可再许可他人；分发时须保留协议与本版权声明",
                "· 本项目为源码可见（source-available）项目，不属于 OSI 认可的开源软件",
                "· 按现状提供，不附带任何担保"
        };
        for (String p : points) {
            content.addView(label(p, 12f, 0xFFB0B7C3, 4));
        }

        content.addView(label("源码仓库", 13f, Color.WHITE, 12));
        content.addView(label("https://github.com/jjjkkkxxx-bot/phone-bt-keyboard-mouse",
                11f, 0xFF8A93A5, 8));

        content.addView(label("协议全文", 13f, Color.WHITE, 12));
        TextView full = new TextView(this);
        full.setText(readLicenseText());
        full.setTextSize(10f);
        full.setTextColor(0xFF8A93A5);
        full.setLineSpacing(dp(2), 1f);
        content.addView(full);

        return pane;
    }

    private TextView label(String text, float size, int color, int topMargin) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setPadding(0, topMargin, 0, 0);
        return t;
    }

    private String readLicenseText() {
        try (java.io.InputStream in = getAssets().open("LICENSE")) {
            java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) != -1) bos.write(buf, 0, n);
            return new String(bos.toByteArray(), "UTF-8");
        } catch (Throwable t) {
            return "（未找到随包协议文件 LICENSE）";
        }
    }

    private Button smallBtn(String text, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(11f);
        b.setTextColor(Color.WHITE);
        b.setMinWidth(0);
        b.setMinHeight(0);
        b.setPadding(dp(4), dp(4), dp(4), dp(4));
        Fx.applyKeyBackground(b, Fx.COLOR_BAR, 6);
        Fx.pressable(b);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(36), 1f);
        lp.rightMargin = dp(4);
        b.setLayoutParams(lp);
        b.setOnClickListener(l);
        return b;
    }

    /**
     * 按住不放 = 左键保持按下：另一根手指在触控板上拖动，就是真鼠标的"点住并拖动"，
     * 可以框选文本、拖窗口/改文件位置。
     */
    private Button holdBtn(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(12f);
        b.setTextColor(Color.WHITE);
        b.setMinWidth(0);
        b.setMinHeight(0);
        b.setPadding(0, 0, 0, 0);
        Fx.applyKeyBackground(b, Fx.COLOR_BAR, 6);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(44), 1.35f);
        lp.rightMargin = dp(3);
        b.setLayoutParams(lp);
        b.setOnTouchListener(new View.OnTouchListener() {
            public boolean onTouch(View v, MotionEvent e) {
                int a = e.getActionMasked();
                if (a == MotionEvent.ACTION_DOWN) {
                    v.setAlpha(0.55f);
                    v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP,
                            HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING);
                    HidCore.get().mouseDown(1);
                } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                    v.setAlpha(1f);
                    HidCore.get().mouseUp();
                }
                return true;
            }
        });
        return b;
    }

    private Button padBtn(String text, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(13f);
        b.setTextColor(Color.WHITE);
        b.setMinWidth(0);
        b.setMinHeight(0);
        b.setPadding(0, 0, 0, 0);
        Fx.applyKeyBackground(b, Fx.COLOR_BAR, 6);
        Fx.pressable(b);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(44), 1f);
        lp.rightMargin = dp(3);
        b.setLayoutParams(lp);
        b.setOnClickListener(l);
        return b;
    }

    private GradientDrawable roundRect(int color) {
        return Fx.roundRect(this, color, 6);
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

    @Override
    public void onTextResult(int sent, int skipped) {
        if (sent < 0) {
            toast("没连上宿主，先让状态条变绿再发文本");
        } else if (sent == 0 && skipped > 0) {
            toast("一个字符都没发出去：中文/emoji 不能通过 HID 发送");
        } else {
            toast("已发送 " + sent + " 个字符" + (skipped > 0 ? "，跳过 " + skipped + " 个" : ""));
        }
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
