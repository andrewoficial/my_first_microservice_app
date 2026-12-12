package org.example.protocols.devices.fnirsi.dps150.emulation;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class FnirsiDps150FrameParserTest {

    private static byte[] frame(byte cmd, byte type, byte... data) {
        byte[] f = new byte[5 + data.length];
        f[0] = (byte) 0xF1;
        f[1] = cmd;
        f[2] = type;
        f[3] = (byte) data.length;
        System.arraycopy(data, 0, f, 4, data.length);
        int sum = 0;
        for (int i = 2; i < 4 + data.length; i++) sum += f[i] & 0xFF;
        f[4 + data.length] = (byte) (sum % 256);
        return f;
    }

    @Test
    @DisplayName("null/пустой/мусор без F1 -> пусто")
    void emptyOrGarbage() {
        assertTrue(FnirsiDps150FrameParser.extractFrames(null).isEmpty());
        assertTrue(FnirsiDps150FrameParser.extractFrames(new byte[0]).isEmpty());
        assertTrue(FnirsiDps150FrameParser.extractFrames(new byte[]{0x01, 0x02, 0x03}).isEmpty());
    }

    @Test
    @DisplayName("валидный кадр извлекается")
    void extractsValidFrame() {
        byte[] f = frame((byte) 0xA1, (byte) 0xC3, new byte[0]);
        List<byte[]> frames = FnirsiDps150FrameParser.extractFrames(f);
        assertEquals(1, frames.size());
        assertArrayEquals(f, frames.get(0));
    }

    @Test
    @DisplayName("мусор перед кадром пропускается")
    void skipsNoiseBeforeFrame() {
        byte[] f = frame((byte) 0xB1, (byte) 0xD6, new byte[]{10});
        byte[] data = new byte[2 + f.length];
        data[0] = 0x00; data[1] = 0x22;
        System.arraycopy(f, 0, data, 2, f.length);
        List<byte[]> frames = FnirsiDps150FrameParser.extractFrames(data);
        assertEquals(1, frames.size());
        assertArrayEquals(f, frames.get(0));
    }

    @Test
    @DisplayName("неполный хвост не возвращается")
    void incompleteTailIgnored() {
        byte[] f = frame((byte) 0xA1, (byte) 0xE1, new byte[0]);
        byte[] data = new byte[f.length - 1];
        System.arraycopy(f, 0, data, 0, data.length);
        assertTrue(FnirsiDps150FrameParser.extractFrames(data).isEmpty());
    }

    @Test
    @DisplayName("несколько кадров в буфере извлекаются по порядку")
    void extractsMultipleFrames() {
        byte[] f1 = frame((byte) 0xA1, (byte) 0xE1, new byte[0]);
        byte[] f2 = frame((byte) 0xB1, (byte) 0xC1, new byte[]{1, 2, 3, 4});
        byte[] data = new byte[f1.length + f2.length];
        System.arraycopy(f1, 0, data, 0, f1.length);
        System.arraycopy(f2, 0, data, f1.length, f2.length);

        List<byte[]> frames = FnirsiDps150FrameParser.extractFrames(data);
        assertEquals(2, frames.size());
        assertArrayEquals(f1, frames.get(0));
        assertArrayEquals(f2, frames.get(1));
    }
}
