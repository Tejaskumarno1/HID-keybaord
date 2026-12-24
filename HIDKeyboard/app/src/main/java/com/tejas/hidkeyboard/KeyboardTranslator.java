package com.tejas.hidkeyboard;

import java.util.HashMap;
import java.util.Map;

/**
 * Translates characters to USB HID keyboard scan codes.
 * 
 * HID Usage Tables for Keyboard/Keypad Page (0x07):
 * Each entry maps a character to its scan code and whether Shift is needed.
 */
public class KeyboardTranslator {

    public static class KeyReport {
        public final byte modifier;  // 0x00 = no modifier, 0x02 = Left Shift
        public final byte keyCode;   // HID scan code

        public KeyReport(byte modifier, byte keyCode) {
            this.modifier = modifier;
            this.keyCode = keyCode;
        }
    }

    private static final Map<Character, KeyReport> KEY_MAP = new HashMap<>();

    static {
        // Letters a-z (no shift)
        for (int i = 0; i < 26; i++) {
            char c = (char) ('a' + i);
            byte scanCode = (byte) (0x04 + i); // 'a' = 0x04, 'b' = 0x05, ...
            KEY_MAP.put(c, new KeyReport((byte) 0x00, scanCode));
        }

        // Letters A-Z (with shift)
        for (int i = 0; i < 26; i++) {
            char c = (char) ('A' + i);
            byte scanCode = (byte) (0x04 + i);
            KEY_MAP.put(c, new KeyReport((byte) 0x02, scanCode)); // Left Shift
        }

        // Numbers 1-9, 0
        KEY_MAP.put('1', new KeyReport((byte) 0x00, (byte) 0x1E));
        KEY_MAP.put('2', new KeyReport((byte) 0x00, (byte) 0x1F));
        KEY_MAP.put('3', new KeyReport((byte) 0x00, (byte) 0x20));
        KEY_MAP.put('4', new KeyReport((byte) 0x00, (byte) 0x21));
        KEY_MAP.put('5', new KeyReport((byte) 0x00, (byte) 0x22));
        KEY_MAP.put('6', new KeyReport((byte) 0x00, (byte) 0x23));
        KEY_MAP.put('7', new KeyReport((byte) 0x00, (byte) 0x24));
        KEY_MAP.put('8', new KeyReport((byte) 0x00, (byte) 0x25));
        KEY_MAP.put('9', new KeyReport((byte) 0x00, (byte) 0x26));
        KEY_MAP.put('0', new KeyReport((byte) 0x00, (byte) 0x27));

        // Shifted numbers -> symbols
        KEY_MAP.put('!', new KeyReport((byte) 0x02, (byte) 0x1E));
        KEY_MAP.put('@', new KeyReport((byte) 0x02, (byte) 0x1F));
        KEY_MAP.put('#', new KeyReport((byte) 0x02, (byte) 0x20));
        KEY_MAP.put('$', new KeyReport((byte) 0x02, (byte) 0x21));
        KEY_MAP.put('%', new KeyReport((byte) 0x02, (byte) 0x22));
        KEY_MAP.put('^', new KeyReport((byte) 0x02, (byte) 0x23));
        KEY_MAP.put('&', new KeyReport((byte) 0x02, (byte) 0x24));
        KEY_MAP.put('*', new KeyReport((byte) 0x02, (byte) 0x25));
        KEY_MAP.put('(', new KeyReport((byte) 0x02, (byte) 0x26));
        KEY_MAP.put(')', new KeyReport((byte) 0x02, (byte) 0x27));

        // Special keys
        KEY_MAP.put('\n', new KeyReport((byte) 0x00, (byte) 0x28)); // Enter
        KEY_MAP.put('\r', new KeyReport((byte) 0x00, (byte) 0x28)); // Enter
        KEY_MAP.put('\t', new KeyReport((byte) 0x00, (byte) 0x2B)); // Tab
        KEY_MAP.put(' ', new KeyReport((byte) 0x00, (byte) 0x2C));  // Space
        KEY_MAP.put('\b', new KeyReport((byte) 0x00, (byte) 0x2A)); // Backspace

        // Symbols (unshifted)
        KEY_MAP.put('-', new KeyReport((byte) 0x00, (byte) 0x2D));
        KEY_MAP.put('=', new KeyReport((byte) 0x00, (byte) 0x2E));
        KEY_MAP.put('[', new KeyReport((byte) 0x00, (byte) 0x2F));
        KEY_MAP.put(']', new KeyReport((byte) 0x00, (byte) 0x30));
        KEY_MAP.put('\\', new KeyReport((byte) 0x00, (byte) 0x31));
        KEY_MAP.put(';', new KeyReport((byte) 0x00, (byte) 0x33));
        KEY_MAP.put('\'', new KeyReport((byte) 0x00, (byte) 0x34));
        KEY_MAP.put('`', new KeyReport((byte) 0x00, (byte) 0x35));
        KEY_MAP.put(',', new KeyReport((byte) 0x00, (byte) 0x36));
        KEY_MAP.put('.', new KeyReport((byte) 0x00, (byte) 0x37));
        KEY_MAP.put('/', new KeyReport((byte) 0x00, (byte) 0x38));

        // Symbols (shifted)
        KEY_MAP.put('_', new KeyReport((byte) 0x02, (byte) 0x2D));
        KEY_MAP.put('+', new KeyReport((byte) 0x02, (byte) 0x2E));
        KEY_MAP.put('{', new KeyReport((byte) 0x02, (byte) 0x2F));
        KEY_MAP.put('}', new KeyReport((byte) 0x02, (byte) 0x30));
        KEY_MAP.put('|', new KeyReport((byte) 0x02, (byte) 0x31));
        KEY_MAP.put(':', new KeyReport((byte) 0x02, (byte) 0x33));
        KEY_MAP.put('"', new KeyReport((byte) 0x02, (byte) 0x34));
        KEY_MAP.put('~', new KeyReport((byte) 0x02, (byte) 0x35));
        KEY_MAP.put('<', new KeyReport((byte) 0x02, (byte) 0x36));
        KEY_MAP.put('>', new KeyReport((byte) 0x02, (byte) 0x37));
        KEY_MAP.put('?', new KeyReport((byte) 0x02, (byte) 0x38));
    }

    // Derive shifted legends from the same US HID table used to send the key.
    private static final char[] SHIFTED = new char[128];
    static {
        for (Map.Entry<Character, KeyReport> entry : KEY_MAP.entrySet()) {
            KeyReport key = entry.getValue();
            if (key.modifier == 2) SHIFTED[key.keyCode] = entry.getKey();
        }
    }

    public static String shiftedLabel(String label) {
        if (label.length() != 1) return label;
        KeyReport key = KEY_MAP.get(label.charAt(0));
        if (key == null || SHIFTED[key.keyCode] == 0) return label;
        return String.valueOf(SHIFTED[key.keyCode]);
    }

    /**
     * Normalize pasted text before typing:
     *  - Collapses CRLF (\r\n) and lone CR (\r) into single LF (\n) to prevent double-Enter
     *  - Maps smart/curly quotes, em/en dashes, ellipsis, and non-breaking spaces to ASCII
     */
    public static String normalizeText(String input) {
        if (input == null || input.isEmpty()) return "";
        String normalized = input
                .replace("\r\n", "\n")
                .replace('\r', '\n')
                .replace('\u201C', '"')
                .replace('\u201D', '"')
                .replace('\u2018', '\'')
                .replace('\u2019', '\'')
                .replace('\u2014', '-')
                .replace('\u2013', '-')
                .replace('\u00A0', ' ')
                .replace("\u2026", "...");
        return normalized;
    }

    /**
     * Get the HID key report for a character.
     * Returns null if the character is not mapped.
     */
    public static KeyReport getKeyReport(char c) {
        switch (c) {
            case '\u201C':
            case '\u201D':
                c = '"';
                break;
            case '\u2018':
            case '\u2019':
                c = '\'';
                break;
            case '\u2014':
            case '\u2013':
                c = '-';
                break;
            case '\u00A0':
                c = ' ';
                break;
            default:
                break;
        }
        return KEY_MAP.get(c);
    }

    /**
     * Build an 8-byte HID keyboard report.
     * Format: [modifier, 0x00, key1, key2, key3, key4, key5, key6]
     */
    public static byte[] buildReport(byte modifier, byte keyCode) {
        return new byte[]{modifier, 0x00, keyCode, 0x00, 0x00, 0x00, 0x00, 0x00};
    }

    /**
     * Build an empty (key release) report.
     */
    public static byte[] buildEmptyReport() {
        return new byte[]{0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00};
    }
}
