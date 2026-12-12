package org.example.protocols.devices.fnirsi.dps150.emulation;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Выделение кадров FNIRSI DPS150 из сырого буфера.
 * Формат: F1 cmd type len data... cs (итого 5 + len байт).
 * Поведение совпадает с прежней логикой панели: ищем 0xF1, проверяем длину,
 * неполный хвост отбрасывается вызывающим (буфер очищается).
 */
public final class FnirsiDps150FrameParser {
    private static final byte START_SEND = (byte) 0xF1;

    private FnirsiDps150FrameParser() {
    }

    public static List<byte[]> extractFrames(byte[] data) {
        List<byte[]> frames = new ArrayList<>();
        if (data == null || data.length == 0) {
            return frames;
        }
        int off = 0;
        while (off + 4 <= data.length) {
            if (data[off] != START_SEND) {
                off++;
                continue;
            }
            int len = data[off + 3] & 0xFF;
            int frameLen = 4 + len + 1;
            if (off + frameLen > data.length) {
                break;
            }
            frames.add(Arrays.copyOfRange(data, off, off + frameLen));
            off += frameLen;
        }
        return frames;
    }
}
