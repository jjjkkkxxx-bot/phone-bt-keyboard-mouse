package com.jjjkk.hidkbmouse;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;

/**
 * 软键盘面板：标准 104 布局 + 修饰键 + 方向键 + 多媒体键。
 * 点一下 = 一次完整的按下/抬起报数；修饰键点一下锁定，发完一个键自动释放。
 */
public class KeypadPane extends LinearLayout {

    private int mods = 0;
    private Button shiftBtn, ctrlBtn, altBtn, winBtn;

    private static final int COLOR_KEY = 0xFF3A3F4B;
    private static final int COLOR_SPECIAL = 0xFF24272E;
    private static final int COLOR_ACTIVE = 0xFF2F7D32;

    public KeypadPane(Context ctx) {
        super(ctx);
        setOrientation(VERTICAL);
        setPadding(dp(3), dp(3), dp(3), dp(3));
        build();
    }

    private void build() {
        addRow(new String[]{"1", "2", "3", "4", "5", "6", "7", "8", "9", "0", "-", "=", "⌫"},
                1f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, 1.2f);

        addRow(new String[]{"Tab", "q", "w", "e", "r", "t", "y", "u", "i", "o", "p", "[", "]", "\\"},
                1.3f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, 1.2f);

        addRow(new String[]{"Esc", "a", "s", "d", "f", "g", "h", "j", "k", "l", ";", "'", "Enter"},
                1.3f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, 1.4f);

        addRow(new String[]{"Shift", "z", "x", "c", "v", "b", "n", "m", ",", ".", "/", "↑", "Shift"},
                1.4f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, 1.4f);

        addRow(new String[]{"Ctrl", "Alt", "Win", "Spc", "←", "↓", "→"},
                1.3f, 1.1f, 1.1f, 3.2f, 1f, 1f, 1f);

        addRow(new String[]{"音量-", "音量+", "静音", "播放", "上一曲", "下一曲"},
                1f, 1f, 1f, 1f, 1f, 1f);
    }

    private void addRow(String[] labels, float... weights) {
        LinearLayout row = new LinearLayout(getContext());
        row.setOrientation(HORIZONTAL);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rlp.bottomMargin = dp(3);
        row.setLayoutParams(rlp);

        for (int i = 0; i < labels.length; i++) {
            final String label = labels[i];
            Button b = new Button(getContext());
            b.setText(label);
            b.setAllCaps(false);
            b.setTextSize(15f);
            b.setGravity(Gravity.CENTER);
            b.setPadding(0, 0, 0, 0);
            b.setMinWidth(0);
            b.setMinHeight(0);
            b.setTextColor(Color.WHITE);
            b.setBackground(roundRect(isSpecial(label) ? COLOR_SPECIAL : COLOR_KEY));
            b.setOnClickListener(new OnClickListener() {
                public void onClick(View v) {
                    onKey(label, (Button) v);
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(47), weights[i]);
            lp.rightMargin = dp(2);
            b.setLayoutParams(lp);
            row.addView(b);

            if (label.equals("Shift")) shiftBtn = b;
            else if (label.equals("Ctrl")) ctrlBtn = b;
            else if (label.equals("Alt")) altBtn = b;
            else if (label.equals("Win")) winBtn = b;
        }
        addView(row);
    }

    private static boolean isSpecial(String label) {
        return label.length() > 1;
    }

    private void onKey(String label, Button b) {
        if (label.equals("Shift")) {
            mods ^= HidCore.MOD_SHIFT;
            refreshMods();
            return;
        }
        if (label.equals("Ctrl")) {
            mods ^= HidCore.MOD_CTRL;
            refreshMods();
            return;
        }
        if (label.equals("Alt")) {
            mods ^= HidCore.MOD_ALT;
            refreshMods();
            return;
        }
        if (label.equals("Win")) {
            mods ^= HidCore.MOD_GUI;
            refreshMods();
            return;
        }

        String[] media = {"音量-", "音量+", "静音", "播放", "上一曲", "下一曲"};
        int[] mediaUsage = {0xEA, 0xE9, 0xE2, 0xCD, 0xB6, 0xB5};
        for (int i = 0; i < media.length; i++) {
            if (media[i].equals(label)) {
                HidCore.get().consumer(mediaUsage[i]);
                return;
            }
        }

        int usage = 0;
        int extraShift = 0;
        switch (label) {
            case "Esc": usage = 0x29; break;
            case "Tab": usage = 0x2B; break;
            case "⌫": usage = 0x2A; break;
            case "Enter": usage = 0x28; break;
            case "Spc": usage = 0x2C; break;
            case "←": usage = 0x50; break;
            case "↓": usage = 0x51; break;
            case "↑": usage = 0x52; break;
            case "→": usage = 0x4F; break;
            default:
                char c = label.charAt(0);
                usage = KeyMap.usage(c);
                if (KeyMap.needShift(c)) extraShift = HidCore.MOD_SHIFT;
                break;
        }
        if (usage <= 0) return;

        HidCore.get().tapKey(mods | extraShift, usage);

        if (mods != 0) {
            mods = 0;
            refreshMods();
        }
    }

    private void refreshMods() {
        paint(shiftBtn, (mods & HidCore.MOD_SHIFT) != 0);
        paint(ctrlBtn, (mods & HidCore.MOD_CTRL) != 0);
        paint(altBtn, (mods & HidCore.MOD_ALT) != 0);
        paint(winBtn, (mods & HidCore.MOD_GUI) != 0);
    }

    private void paint(Button b, boolean on) {
        if (b == null) return;
        b.setBackground(roundRect(on ? COLOR_ACTIVE : COLOR_SPECIAL));
    }

    private GradientDrawable roundRect(int color) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(6));
        return d;
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }
}
