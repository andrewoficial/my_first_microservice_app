package org.example.protocols.devices.belead.emulation;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Собирает бинарные кадры запросов BeLead из произвольных кусков Serial read.
 *
 * <p>Кадр хоста всегда занимает 17 байт:
 * {@code A5 CMD id <8 байт данных> 10 1F <4 байта CS>}. Фиксированная длина
 * выбрана специально: байты данных могут содержать пару {@code 10 1F} и
 * наивный поиск маркера разрезал бы такой кадр раньше времени. Чтобы не
 * «залипнуть» на случайном {@code A5}, проверяется структура кадра (тип
 * команды и позиция {@code 10 1F}); контрольная сумма хоста намеренно не
 * проверяется, чтобы эмулятор принимал кадры даже при отличиях в её расчёте.
 */
public final class BeLeadRequestAssembler {

    /** Полная длина кадра запроса: 13 байт тела + 4 полубайта контрольной суммы. */
    public static final int HOST_FRAME_LENGTH = 17;

    /**
     * Длинный кадр записи конфигурации из официальной утилиты:
     * {@code A5 15 <id> <146 байт payload полубайтами = 292> 10 1F <4 полубайта CS>} = 301.
     * Отличить от короткого кадра просто: у длинного ВСЕ байты payload — полубайты
     * ({@code <= 0x0F}), поэтому маркер {@code 10 1F} на позициях 11/12 не встречается.
     */
    public static final int HOST_LONG_WRITE_FRAME_LENGTH = 301;

    private final ByteArrayOutputStream buffer = new ByteArrayOutputStream();

    public List<byte[]> feed(byte[] chunk) {
        if (chunk != null && chunk.length > 0) {
            synchronized (buffer) {
                buffer.write(chunk, 0, chunk.length);
            }
        }
        return drain();
    }

    public void reset() {
        synchronized (buffer) {
            buffer.reset();
        }
    }

    private List<byte[]> drain() {
        List<byte[]> frames = new ArrayList<>();
        while (true) {
            byte[] data;
            synchronized (buffer) {
                data = buffer.toByteArray();
            }
            int start = indexOfStart(data);
            if (start < 0) {
                synchronized (buffer) {
                    buffer.reset();
                }
                return frames;
            }
            if (start > 0) {
                synchronized (buffer) {
                    buffer.reset();
                    buffer.write(data, start, data.length - start);
                }
                continue;
            }
            if (isLongWriteFrameHead(data)) {
                if (data.length < HOST_LONG_WRITE_FRAME_LENGTH) {
                    return frames;
                }
                byte[] candidate = Arrays.copyOfRange(data, 0, HOST_LONG_WRITE_FRAME_LENGTH);
                if (looksLikeLongWriteFrame(candidate)) {
                    frames.add(candidate);
                    synchronized (buffer) {
                        buffer.reset();
                        if (data.length > HOST_LONG_WRITE_FRAME_LENGTH) {
                            buffer.write(data, HOST_LONG_WRITE_FRAME_LENGTH,
                                    data.length - HOST_LONG_WRITE_FRAME_LENGTH);
                        }
                    }
                    continue;
                }
                synchronized (buffer) {
                    buffer.reset();
                    buffer.write(data, 1, data.length - 1);
                }
                continue;
            }
            if (data.length < HOST_FRAME_LENGTH) {
                return frames;
            }
            byte[] candidate = Arrays.copyOfRange(data, 0, HOST_FRAME_LENGTH);
            if (!looksLikeHostFrame(candidate)) {
                synchronized (buffer) {
                    buffer.reset();
                    buffer.write(data, 1, data.length - 1);
                }
                continue;
            }
            frames.add(candidate);
            synchronized (buffer) {
                buffer.reset();
                if (data.length > HOST_FRAME_LENGTH) {
                    buffer.write(data, HOST_FRAME_LENGTH, data.length - HOST_FRAME_LENGTH);
                }
            }
        }
    }

    /**
     * Структурная проверка: {@code A5}, тип чтения/записи и маркер конца
     * {@code 10 1F} на своих местах.
     */
    public static boolean looksLikeHostFrame(byte[] frame) {
        if (frame == null || frame.length != HOST_FRAME_LENGTH) {
            return false;
        }
        int type = frame[1] & 0xFF;
        return (frame[0] & 0xFF) == BeLeadResponder.START
                && (type == BeLeadResponder.RD || type == BeLeadResponder.WR)
                && (frame[11] & 0xFF) == BeLeadResponder.DLE
                && (frame[12] & 0xFF) == BeLeadResponder.EOF;
    }

    /**
     * Похоже на начало длинного кадра записи: {@code A5 15}, все байты payload
     * до конца буфера — полубайты ({@code <= 0x0F}) и маркер {@code 10 1F}
     * короткого кадра на позициях 11/12 не обнаружен.
     */
    static boolean isLongWriteFrameHead(byte[] data) {
        if (data == null || data.length < 4) {
            return false;
        }
        if ((data[0] & 0xFF) != BeLeadResponder.START
                || (data[1] & 0xFF) != BeLeadResponder.WR) {
            return false;
        }
        if (data.length >= 13
                && (data[11] & 0xFF) == BeLeadResponder.DLE
                && (data[12] & 0xFF) == BeLeadResponder.EOF) {
            return false;
        }
        // Полубайты payload: индексы 3..294 (дальше — маркер 10 1F и CS).
        int limit = Math.min(data.length, HOST_LONG_WRITE_FRAME_LENGTH - 6);
        for (int i = 3; i < limit; i++) {
            if ((data[i] & 0xFF) > 0x0F) {
                return false;
            }
        }
        return true;
    }

    /** Полная проверка длинного кадра: 301 байт, payload полубайтами, {@code 10 1F} на месте. */
    public static boolean looksLikeLongWriteFrame(byte[] frame) {
        if (frame == null || frame.length != HOST_LONG_WRITE_FRAME_LENGTH) {
            return false;
        }
        if ((frame[0] & 0xFF) != BeLeadResponder.START
                || (frame[1] & 0xFF) != BeLeadResponder.WR) {
            return false;
        }
        if ((frame[295] & 0xFF) != BeLeadResponder.DLE
                || (frame[296] & 0xFF) != BeLeadResponder.EOF) {
            return false;
        }
        for (int i = 3; i <= 294; i++) {
            if ((frame[i] & 0xFF) > 0x0F) {
                return false;
            }
        }
        for (int i = 297; i < 301; i++) {
            if ((frame[i] & 0xFF) > 0x0F) {
                return false;
            }
        }
        return true;
    }

    private static int indexOfStart(byte[] data) {
        for (int i = 0; i < data.length; i++) {
            if ((data[i] & 0xFF) == BeLeadResponder.START) {
                return i;
            }
        }
        return -1;
    }
}
