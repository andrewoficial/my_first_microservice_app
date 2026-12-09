package org.example.services.utilites;

import org.example.core.utilites.LittleEndianUtils;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Characterization-тесты byte-order/CRC-хелперов: фиксируем текущие форматы
 * и границы, не меняя production-код.
 */
class LittleEndianUtilsCharacterizationTest {

    @Test
    @DisplayName("int/long/short: round-trip в little-endian и известные байтовые Representation")
    void integerRoundTrip() {
        assertArrayEquals(new byte[]{0x78, 0x56, 0x34, 0x12}, LittleEndianUtils.intToBytesLE(0x12345678));
        assertEquals(0x12345678, LittleEndianUtils.bytesToIntLE(new byte[]{0x78, 0x56, 0x34, 0x12}));
        assertEquals(0x12345678, LittleEndianUtils.bytesToIntLE(
                new byte[]{0x00, 0x78, 0x56, 0x34, 0x12}, 1));

        assertArrayEquals(new byte[]{0, 0, 0, 0, 0, 0, 0, (byte) 0x80},
                LittleEndianUtils.longToBytesLE(Long.MIN_VALUE));
        assertEquals(Long.MIN_VALUE, LittleEndianUtils.bytesToLongLE(
                new byte[]{0, 0, 0, 0, 0, 0, 0, (byte) 0x80}));
        assertEquals(Long.MIN_VALUE, LittleEndianUtils.bytesToLongLE(
                new byte[]{0, 0, 0, 0, 0, 0, 0, 0, 0, (byte) 0x80}, 2));

        assertArrayEquals(new byte[]{(byte) 0xFE, (byte) 0xFF}, LittleEndianUtils.shortToBytesLE((short) -2));
        assertEquals((short) -2, LittleEndianUtils.bytesToShortLE(new byte[]{(byte) 0xFE, (byte) 0xFF}));
        assertEquals((short) -2, LittleEndianUtils.bytesToShortLE(
                new byte[]{0, (byte) 0xFE, (byte) 0xFF}, 1));
    }

    @Test
    @DisplayName("недостаточная длина буфера: IllegalArgumentException для int/long/short")
    void tooShortBuffers() {
        assertThrows(IllegalArgumentException.class,
                () -> LittleEndianUtils.bytesToIntLE(new byte[]{1, 2, 3}));
        assertThrows(IllegalArgumentException.class,
                () -> LittleEndianUtils.bytesToIntLE(new byte[]{1, 2, 3, 4}, 1));
        assertThrows(IllegalArgumentException.class,
                () -> LittleEndianUtils.bytesToLongLE(new byte[7]));
        assertThrows(IllegalArgumentException.class,
                () -> LittleEndianUtils.bytesToLongLE(new byte[8], 1));
        assertThrows(IllegalArgumentException.class,
                () -> LittleEndianUtils.bytesToShortLE(new byte[]{1}));
        assertThrows(IllegalArgumentException.class,
                () -> LittleEndianUtils.bytesToShortLE(new byte[]{1, 2}, 1));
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
        assertArrayEquals(new byte[]{0x00, 0x0F, (byte) 0xA0, (byte) 0xFF},
                LittleEndianUtils.hexToBytes("00 0f A0\nff\t"));
        assertEquals("00 0F A0 FF", LittleEndianUtils.bytesToHex(new byte[]{0, 15, (byte) 0xA0, (byte) 0xFF}));
        assertEquals("", LittleEndianUtils.bytesToHex(new byte[0]));
        assertEquals("null", LittleEndianUtils.bytesToHex(null));
        assertThrows(IllegalArgumentException.class, () -> LittleEndianUtils.hexToBytes("ABC"));
    }
}
