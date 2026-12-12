package org.example.services.utilites;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.example.core.utilites.LittleEndianUtils;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Characterization-тесты byte-order/CRC-хелперов: фиксируем текущие форматы
 * и границы, не меняя production-код.
 */
class LittleEndianUtilsCharacterizationTest {
    private static final int N_H0 = 0x0F;
    private static final int N_HF = 0xFF;
    private static final int N_15 = 15;
    private static final int N_3 = 3;
    private static final int N_4 = 4;
    private static final int N_7 = 7;
    private static final int N_8 = 8;
    private static final int N_H12 = 0x12;
    private static final int N_H12345678 = 0x12345678;
    private static final int N_H34 = 0x34;
    private static final int N_H56 = 0x56;
    private static final int N_H78 = 0x78;
    private static final int N_H80 = 0x80;
    private static final int N_HA0 = 0xA0;
    private static final int N_HFe = 0xFE;
    private static final int N_neg2 = -2;

    @Test
    @DisplayName("int/long/short: round-trip в little-endian и известные байтовые Representation")
    void integerRoundTrip() {
        assertArrayEquals(new byte[] {N_H78, N_H56, N_H34, N_H12}, LittleEndianUtils.intToBytesLE(N_H12345678));
        assertEquals(N_H12345678, LittleEndianUtils.bytesToIntLE(new byte[] {N_H78, N_H56, N_H34, N_H12}));
        assertEquals(N_H12345678, LittleEndianUtils.bytesToIntLE(
                new byte[] {0x00, N_H78, N_H56, N_H34, N_H12}, 1));

        assertArrayEquals(new byte[] {0, 0, 0, 0, 0, 0, 0, (byte) N_H80},
                LittleEndianUtils.longToBytesLE(Long.MIN_VALUE));
        assertEquals(Long.MIN_VALUE, LittleEndianUtils.bytesToLongLE(
                new byte[] {0, 0, 0, 0, 0, 0, 0, (byte) N_H80}));
        assertEquals(Long.MIN_VALUE, LittleEndianUtils.bytesToLongLE(
                new byte[] {0, 0, 0, 0, 0, 0, 0, 0, 0, (byte) N_H80}, 2));

        assertArrayEquals(new byte[] {(byte) N_HFe, (byte) N_HF}, LittleEndianUtils.shortToBytesLE((short) N_neg2));
        assertEquals((short) N_neg2, LittleEndianUtils.bytesToShortLE(new byte[] {(byte) N_HFe, (byte) N_HF}));
        assertEquals((short) N_neg2, LittleEndianUtils.bytesToShortLE(
                new byte[] {0, (byte) N_HFe, (byte) N_HF}, 1));
    }

    @Test
    @DisplayName("недостаточная длина буфера: IllegalArgumentException для int/long/short")
    void tooShortBuffers() {
        assertThrows(IllegalArgumentException.class,
                () -> LittleEndianUtils.bytesToIntLE(new byte[] {1, 2, N_3}));
        assertThrows(IllegalArgumentException.class,
                () -> LittleEndianUtils.bytesToIntLE(new byte[] {1, 2, N_3, N_4}, 1));
        assertThrows(IllegalArgumentException.class,
                () -> LittleEndianUtils.bytesToLongLE(new byte[N_7]));
        assertThrows(IllegalArgumentException.class,
                () -> LittleEndianUtils.bytesToLongLE(new byte[N_8], 1));
        assertThrows(IllegalArgumentException.class,
                () -> LittleEndianUtils.bytesToShortLE(new byte[] {1}));
        assertThrows(IllegalArgumentException.class,
                () -> LittleEndianUtils.bytesToShortLE(new byte[] {1, 2}, 1));
    }

    @Test
    @DisplayName("CRC32: результат совпадает с java.util.zip.CRC32 и кладётся в LE-порядке")
    void crc32() {
        byte[] data = "123456789".getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        java.util.zip.CRC32 expected = new java.util.zip.CRC32();
        expected.update(data);

        assertEquals(expected.getValue(), LittleEndianUtils.calculateCrc32(data));
        assertArrayEquals(LittleEndianUtils.intToBytesLE((int) expected.getValue()),
                LittleEndianUtils.calculateCrc32LE(data));
        assertTrue(LittleEndianUtils.verifyCrc(data, LittleEndianUtils.calculateCrc32LE(data)));
        assertFalse(LittleEndianUtils.verifyCrc(data, LittleEndianUtils.intToBytesLE(1)));
    }

    @Test
    @DisplayName("HEX: регистр/пробелы игнорируются, null → 'null', нечётная длина → IllegalArgumentException")
    void hexConversion() {
        assertArrayEquals(new byte[] {0x00, N_H0, (byte) N_HA0, (byte) N_HF},
                LittleEndianUtils.hexToBytes("00 0f A0\nff\t"));
        assertEquals("00 0F A0 FF", LittleEndianUtils.bytesToHex(new byte[] {0, N_15, (byte) N_HA0, (byte) N_HF}));
        assertEquals("", LittleEndianUtils.bytesToHex(new byte[0]));
        assertEquals("null", LittleEndianUtils.bytesToHex(null));
        assertThrows(IllegalArgumentException.class, () -> LittleEndianUtils.hexToBytes("ABC"));
    }
}
