package org.example.protocols.devices.belead.emulation;

import java.util.ArrayList;
import java.util.List;

/**
 * Текстовые утилиты панели эмуляции BeLead: разбор hex-строк, hex-дамп,
 * ограниченный лог. Чистая логика без Swing — покрывается тестами напрямую
 * (единообразно с остальными приборами: логика в protocols/, панель тонкая).
 */
public final class BeLeadEmuSupport {

    private BeLeadEmuSupport() {
    }

    /**
     * Разбор hex-строки в байты: разделители (пробелы, запятые, точки с запятой,
     * подчёркивания) игнорируются; пустая строка → пустой массив; нечётная длина
     * или не-hex-символы → {@link IllegalArgumentException}.
     */
    public static byte[] parseHex(String text) {
        return org.example.services.utilites.MyUtilities.parseHex(text);
    }

    /** Hex-дамп с пробелами между байтами: {@code "A5 13 01"}. */
    public static String hex(byte[] bytes) {
        StringBuilder builder = new StringBuilder(bytes.length * 3);
        for (byte b : bytes) {
            if (builder.length() > 0) {
                builder.append(' ');
            }
            builder.append(String.format("%02X", b & 0xFF));
        }
        return builder.toString();
    }

    /** Лог панели с ограничением: старые строки вытесняются. Потокобезопасен. */
    public static final class RingLog {
        private final int maxLines;
        private final List<String> lines = new ArrayList<>();

        public RingLog(int maxLines) {
            this.maxLines = maxLines;
        }

        /** Добавляет строку и возвращает текст всего лога (строки через \\n). */
        public synchronized String add(String line) {
            lines.add(line);
            while (lines.size() > maxLines) {
                lines.remove(0);
            }
            return asText();
        }

        public synchronized String asText() {
            return String.join("\n", lines);
        }

        public synchronized int size() {
            return lines.size();
        }
    }
}
