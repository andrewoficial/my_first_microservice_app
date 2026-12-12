package org.example.services.properties;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Properties;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Хранит строковые настройки в трёх полях: каноничный HEX, безопасное превью и режим
 * декодирования превью. HEX — единственный источник значения; превью только для человека
 * и никогда не используется для восстановления байтов (кроме старых файлов без HEX).
 */
public final class HexSettingCodec {
    private static final int N_H0 = 0x0F;
    private static final int N_H7 = 0x7F;
    private static final int N_HB = 0xBF;
    private static final int N_HF = 0xFF;
    private static final int N_He = 0xEF;
    private static final int N_16 = 16;
    private static final int N_3 = 3;
    private static final int N_4 = 4;
    private static final int N_8 = 8;
    private static final int N_HBB = 0xBB;

    private HexSettingCodec() {
    }

    public static byte[] utf8(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    /** Записать скаляр в {@code key}, {@code key_preview}, {@code key_decode_mode}. */
    public static void write(Properties target, String key, byte[] value, SettingDecodeMode mode) {
        requireKey(key);
        target.setProperty(key, toHex(value));
        target.setProperty(key + "_preview", escapePreview(decodePreview(value, mode)));
        target.setProperty(key + "_decode_mode", mode.name());
    }

    /**
     * Прочитать скаляр. Если HEX отсутствует или не похож на HEX, значение считается
     * legacy-строкой и предупреждение уходит в {@link SettingValue#warnings()}.
     */
    public static SettingValue read(Properties source, String key, byte[] fallback,
                                    SettingDecodeMode fallbackMode) {
        requireKey(key);
        List<String> warnings = new ArrayList<>();
        String raw = source.getProperty(key);

        if (raw == null) {
            warnings.add("нет значения " + key);
            return fallback(fallback, fallbackMode, warnings);
        }

        byte[] value;
        if (raw.isEmpty()) {
            value = new byte[0];
        }
        else if (!looksLikeHex(raw)) {
            warnings.add("legacy-значение без HEX: " + key);
            byte[] legacy = raw.getBytes(StandardCharsets.UTF_8);
            return new SettingValue(legacy, escapePreview(raw), fallbackMode, warnings);
        }
        else {
            try {
                value = fromHex(raw);
            }
            catch (IllegalArgumentException e) {
                warnings.add("битый HEX " + key + ": " + e.getMessage());
                return fallback(fallback, fallbackMode, warnings);
            }
        }

        SettingDecodeMode mode = fallbackMode;
        String rawMode = source.getProperty(key + "_decode_mode");
        SettingDecodeMode parsedMode = SettingDecodeMode.fromStoredName(rawMode, null);
        if (parsedMode == null) {
            warnings.add("неизвестный decode_mode " + key + ": " + rawMode);
        }
        else {
            mode = parsedMode;
        }

        String expectedPreview = escapePreview(decodePreview(value, mode));
        String storedPreview = source.getProperty(key + "_preview");
        if (storedPreview == null) {
            warnings.add("нет preview " + key);
            storedPreview = expectedPreview;
        }
        else if (!storedPreview.equals(expectedPreview)) {
            warnings.add("preview не совпадает с HEX: " + key);
        }
        return new SettingValue(value, storedPreview, mode, warnings);
    }

    /**
     * Массив хранится как {@code key.count} и пронумерованные элементы
     * {@code key.0}, {@code key.0_preview}, {@code key.0_decode_mode}, ...
     * Старые индексы >= count удаляются, чтобы не осталось призраков.
     */
    public static void writeArray(Properties target, String key, List<byte[]> values,
                                  SettingDecodeMode mode) {
        requireKey(key);
        target.setProperty(key + ".count", String.valueOf(values.size()));
        for (int i = 0; i < values.size(); i++) {
            write(target, key + "." + i, values.get(i), mode);
        }
        removeStaleIndexes(target, key, values.size());
    }

    public static List<SettingValue> readArray(Properties source, String key, int minSize,
                                               byte[] fallback, SettingDecodeMode fallbackMode) {
        requireKey(key);
        int storedCount = readCount(source, key);
        int count = Math.max(storedCount, minSize);
        List<SettingValue> result = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            SettingValue value = read(source, key + "." + i, fallback, fallbackMode);
            if (i >= storedCount) {
                List<String> warnings = new ArrayList<>(value.warnings());
                warnings.add("элемент " + i + " дополнен значением по умолчанию");
                result.add(new SettingValue(value.value(), value.preview(), value.mode(), warnings));
            }
            else {
                result.add(value);
            }
        }
        return result;
    }

    /** Безопасное однострочное представление для {@code *_preview}. */
    public static String escapePreview(String raw) {
        if (raw == null) {
            return "";
        }
        StringBuilder out = new StringBuilder(raw.length() + N_8);
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            switch (c) {
                case '\\' -> out.append("\\\\");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (i == 0 && c == ' ') {
                        out.append("\\u0020");
                    }
                    else if (Character.isISOControl(c) || c == N_H7) {
                        out.append(String.format("\\u%04X", (int) c));
                    }
                    else {
                        out.append(c);
                    }
                }
            }
        }
        return out.toString();
    }

    private static SettingValue fallback(byte[] fallback, SettingDecodeMode mode, List<String> warnings) {
        return new SettingValue(fallback, escapePreview(decodePreview(fallback, mode)), mode, warnings);
    }

    private static String decodePreview(byte[] value, SettingDecodeMode mode) {
        byte[] bytes = mode == SettingDecodeMode.UTF_BOM ? stripUtf8Bom(value) : value;
        return switch (mode) {
            case UTF_BOM, UTF8 -> new String(bytes, StandardCharsets.UTF_8);
            case ASCII -> new String(bytes, StandardCharsets.US_ASCII);
            case LATIN1 -> new String(bytes, StandardCharsets.ISO_8859_1);
            case RAW -> toHex(bytes);
        };
    }

    private static byte[] stripUtf8Bom(byte[] value) {
        if (value.length >= N_3
                && (value[0] & N_HF) == N_He
                && (value[1] & N_HF) == N_HBB
                && (value[2] & N_HF) == N_HB) {
            return Arrays.copyOfRange(value, N_3, value.length);
        }
        return value;
    }

    private static String toHex(byte[] value) {
        StringBuilder out = new StringBuilder(value.length * N_3);
        for (byte b : value) {
            if (out.length() > 0) {
                out.append(' ');
            }
            out.append(Character.forDigit((b >> N_4) & N_H0, N_16));
            out.append(Character.forDigit(b & N_H0, N_16));
        }
        return out.toString().toUpperCase();
    }

    private static byte[] fromHex(String raw) {
        String compact = raw.replaceAll("[\\s,]+", "");
        if (compact.isEmpty()) {
            throw new IllegalArgumentException("пустой HEX");
        }
        if ((compact.length() & 1) != 0) {
            throw new IllegalArgumentException("нечётное число hex-цифр");
        }
        byte[] result = new byte[compact.length() / 2];
        for (int i = 0; i < result.length; i++) {
            int hi = Character.digit(compact.charAt(i * 2), N_16);
            int lo = Character.digit(compact.charAt(i * 2 + 1), N_16);
            if (hi < 0 || lo < 0) {
                throw new IllegalArgumentException("не hex-символ в '" + compact + "'");
            }
            result[i] = (byte) ((hi << N_4) | lo);
        }
        return result;
    }

    private static boolean looksLikeHex(String raw) {
        String compact = raw.replaceAll("[\\s,]+", "");
        if (compact.isEmpty()) {
            return false;
        }
        for (int i = 0; i < compact.length(); i++) {
            if (Character.digit(compact.charAt(i), N_16) < 0) {
                return false;
            }
        }
        return true;
    }

    private static int readCount(Properties source, String key) {
        String raw = source.getProperty(key + ".count");
        if (raw == null) {
            return -1;
        }
        try {
            return Math.max(0, Integer.parseInt(raw.trim()));
        }
        catch (NumberFormatException e) {
            return -1;
        }
    }

    private static void removeStaleIndexes(Properties target, String key, int count) {
        Pattern pattern = Pattern.compile("^" + Pattern.quote(key) + "\\.(\\d+)(_preview|_decode_mode)?$");
        for (String name : new ArrayList<>(target.stringPropertyNames())) {
            Matcher matcher = pattern.matcher(name);
            if (matcher.matches() && Integer.parseInt(matcher.group(1)) >= count) {
                target.remove(name);
            }
        }
    }

    private static void requireKey(String key) {
        if (key == null || key.isBlank()) {
            throw new IllegalArgumentException("ключ настройки не может быть пустым");
        }
    }
}
