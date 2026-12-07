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

    private static int indexOfStart(byte[] data) {
        for (int i = 0; i < data.length; i++) {
            if ((data[i] & 0xFF) == BeLeadResponder.START) {
                return i;
            }
        }
        return -1;
    }
}
