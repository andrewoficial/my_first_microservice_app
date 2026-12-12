package org.example.core.utilites;

/**
 * Чистая конвертация ASCII-строки в байты с опциональным терминатором.
 * Живёт в ядре, чтобы доменные классы (core/curve и т.п.) не тянули
 * сервисный {@code MyUtilities}.
 */
public final class AsciiBytes {

    private AsciiBytes() {
    }

    /**
     * @param str    исходная ASCII-строка
     * @param endian терминатор (например {@code '\r'}); {@code 0} — без терминатора
     */
    public static byte[] strToByte(String str, char endian) {
        if (str == null || str.isEmpty()) {
            return null;
        }
        byte[] result;
        if (endian != 0) {
            result = new byte[str.length() + 1];
        }
        else {
            result = new byte[str.length()];
        }
        for (int i = 0; i < str.length(); i++) {
            result[i] = (byte) str.charAt(i);
        }
        if (endian != 0) {
            result[result.length - 1] = (byte) endian;
        }
        return result;
    }
}
