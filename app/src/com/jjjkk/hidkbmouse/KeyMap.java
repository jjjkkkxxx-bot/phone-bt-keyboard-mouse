/*
 * 蓝牙键鼠 (Phone BT Keyboard & Mouse)
 * Copyright (c) 2026 扣友老徐
 * Licensed under the PolyForm Noncommercial License 1.0.0.
 * See the LICENSE file in the project root for the full license text.
 */

package com.jjjkk.hidkbmouse;

/**
 * 字符 -> HID Usage ID 映射（US 104 键盘布局）
 */
public class KeyMap {

    /** 返回 HID usage id，0 表示不支持 */
    public static int usage(char c) {
        if (c >= 'a' && c <= 'z') return 0x04 + (c - 'a');
        if (c >= 'A' && c <= 'Z') return 0x04 + (c - 'A');
        if (c >= '1' && c <= '9') return 0x1E + (c - '1');
        switch (c) {
            case '0': return 0x27;
            case ' ': return 0x2C;
            case '\n': return 0x28;
            case '\t': return 0x2B;
            case '-': return 0x2D;
            case '=': return 0x2E;
            case '[': return 0x2F;
            case ']': return 0x30;
            case '\\': return 0x31;
            case ';': return 0x33;
            case '\'': return 0x34;
            case '`': return 0x35;
            case ',': return 0x36;
            case '.': return 0x37;
            case '/': return 0x38;
            // 需要 Shift 的符号，usage 与基础键相同
            case '!': return 0x1E;
            case '"': return 0x34;
            case '#': return 0x20;
            case '$': return 0x21;
            case '%': return 0x22;
            case '&': return 0x23;
            case '(': return 0x26;
            case ')': return 0x27;
            case '*': return 0x25;
            case '+': return 0x2E;
            case ':': return 0x33;
            case '<': return 0x36;
            case '>': return 0x37;
            case '?': return 0x38;
            case '@': return 0x1F;
            case '^': return 0x24;
            case '_': return 0x2D;
            case '{': return 0x2F;
            case '|': return 0x31;
            case '}': return 0x30;
            case '~': return 0x35;
            case 0x00A0: return 0x2C; // 不间断空格
            default: return 0;
        }
    }

    /** 该字符是否需要按住 Shift */
    public static boolean needShift(char c) {
        if (c >= 'A' && c <= 'Z') return true;
        switch (c) {
            case '!':
            case '"':
            case '#':
            case '$':
            case '%':
            case '&':
            case '(':
            case ')':
            case '*':
            case '+':
            case ':':
            case '<':
            case '>':
            case '?':
            case '@':
            case '^':
            case '_':
            case '{':
            case '|':
            case '}':
            case '~':
                return true;
            default:
                return false;
        }
    }
}
