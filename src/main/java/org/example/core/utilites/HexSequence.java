package org.example.core.utilites;

import java.util.ArrayList;
import java.util.List;

/**
 * Разбор и печать HEX-последовательностей для ручного HID-монитора.
 * Принимает {@code 01 00 0A}, {@code 0x01,0x00,0x0A} и слитную запись {@code 01000A}.
 */
public final class HexSequence {

    private static final int BYTES_PER_LINE = 16;
    private static final int HEX_RADIX = 16;
    private static final int HEX_PAIR = 2;
    private static final int FORMAT_CAPACITY_FACTOR = 3;
    private static final int BYTE_MASK = 0xFF;

    private HexSequence() {
    }

    public static byte[] parse(String text) {
        if (text == null || text.isBlank()) {
            return new byte[0];
        }
        String cleaned = text.replaceAll("(?i)0x", " ");
        if (!cleaned.matches("[0-9A-Fa-f\\s,;:._-]*")) {
            throw new IllegalArgumentException(
                    "В HEX-последовательности есть недопустимые символы.");
        }
        String normalized = cleaned.replaceAll("[\\s,;:._-]+", " ").trim();
        if (normalized.isEmpty()) {
            return new byte[0];
        }
        List<Byte> bytes = new ArrayList<>();
        for (String token : normalized.split("\\s+")) {
            if (token.length() % HEX_PAIR != 0) {
                throw new IllegalArgumentException(
                        "Нечётное число HEX-символов в группе '" + token + "'");
            }
            for (int i = 0; i < token.length(); i += HEX_PAIR) {
                bytes.add((byte) Integer.parseInt(token.substring(i, i + HEX_PAIR), HEX_RADIX));
            }
        }
        byte[] result = new byte[bytes.size()];
        for (int i = 0; i < bytes.size(); i++) {
            result[i] = bytes.get(i);
        }
        return result;
    }

    public static String format(byte[] data, int length) {
        if (data == null || length <= 0) {
            return "";
        }
        int count = Math.min(length, data.length);
        StringBuilder text = new StringBuilder(count * FORMAT_CAPACITY_FACTOR);
        for (int i = 0; i < count; i++) {
            if (i > 0 && i % BYTES_PER_LINE == 0) {
                text.append('\n');
            }
            else if (i > 0) {
                text.append(' ');
            }
            text.append(String.format("%02X", data[i] & BYTE_MASK));
        }
        return text.toString();
    }
}
