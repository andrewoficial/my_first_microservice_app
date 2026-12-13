package org.example.protocols.devices.testa.emulation;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Characterization разбора UDP-датаграмм сервера Testa: три типа пакетов
 * (установка температуры / программа / кнопка) и парсинг полей.
 */
class TestaServerServiceDatagramTest {

    private static final byte H2 = 0x02, H33 = 0x33, H88 = (byte) 0x88, H66 = 0x66, H67 = 0x67;
    private static final byte P77 = 0x77, P55 = 0x55, P33 = 0x33, P88 = (byte) 0x88;
    private static final byte B23 = 0x23, B45 = 0x45, B34 = 0x34, B21 = 0x21;

    private static byte[] datagram(int len, byte b0, byte b1, byte b2, byte b3) {
        byte[] d = new byte[Math.max(len, 4)];
        d[0] = b0;
        d[1] = b1;
        d[2] = b2;
        d[3] = b3;
        return d;
    }

    // ------------------------------------------------------------------
    // Установка температуры: 32 байта, заголовок 02 33 88 66
    // ------------------------------------------------------------------

    @Test
    @DisplayName("setTemp: валидная датаграмма 32 байта распознаётся")
    void setTempValid() {
        byte[] d = datagram(32, H2, H33, H88, H66);
        assertTrue(TestaServerService.isSetTemperatureDatagram(d));
    }

    @Test
    @DisplayName("setTemp: не тот заголовок или не та длина — не распознаётся")
    void setTempInvalid() {
        assertFalse(TestaServerService.isSetTemperatureDatagram(
                datagram(32, H2, H33, H88, H67)));
        assertFalse(TestaServerService.isSetTemperatureDatagram(
                datagram(32, P77, P55, P33, P88)));
        assertFalse(TestaServerService.isSetTemperatureDatagram(
                datagram(31, H2, H33, H88, H66)));
        assertFalse(TestaServerService.isSetTemperatureDatagram(
                datagram(33, H2, H33, H88, H66)));
    }

    // ------------------------------------------------------------------
    // Программа: не менее 32 байт, заголовок 77 55 33 88
    // ------------------------------------------------------------------

    @Test
    @DisplayName("program: валидная датаграмма (32+ байт) распознаётся")
    void programValid() {
        assertTrue(TestaServerService.isProgramDatagram(
                datagram(32, P77, P55, P33, P88)));
        assertTrue(TestaServerService.isProgramDatagram(
                datagram(64, P77, P55, P33, P88))); // длиннее — тоже валидна
    }

    @Test
    @DisplayName("program: не тот заголовок или короче 32 — не распознаётся")
    void programInvalid() {
        assertFalse(TestaServerService.isProgramDatagram(
                datagram(32, H2, H33, H88, H66)));
        assertFalse(TestaServerService.isProgramDatagram(
                datagram(31, P77, P55, P33, P88)));
    }

    // ------------------------------------------------------------------
    // Кнопка: не менее 12 байт, заголовок 23 45 34 21
    // ------------------------------------------------------------------

    @Test
    @DisplayName("button: валидная датаграмма (12+ байт) распознаётся")
    void buttonValid() {
        assertTrue(TestaServerService.isButtonCommand(
                datagram(12, B23, B45, B34, B21)));
        assertTrue(TestaServerService.isButtonCommand(
                datagram(20, B23, B45, B34, B21)));
    }

    @Test
    @DisplayName("button: не тот заголовок или короче 12 — не распознаётся")
    void buttonInvalid() {
        assertFalse(TestaServerService.isButtonCommand(
                datagram(12, P77, P55, P33, P88)));
        assertFalse(TestaServerService.isButtonCommand(
                datagram(11, B23, B45, B34, B21)));
    }

    @Test
    @DisplayName("null-датаграммы не распознаются ни одним типом")
    void nullDatagrams() {
        assertFalse(TestaServerService.isSetTemperatureDatagram(null));
        assertFalse(TestaServerService.isProgramDatagram(null));
        assertFalse(TestaServerService.isButtonCommand(null));
    }

    // ------------------------------------------------------------------
    // Парсинг полей
    // ------------------------------------------------------------------

    @Test
    @DisplayName("parseButtonParam: байты 8..11, little-endian u32")
    void parseButtonParamLe() {
        byte[] d = datagram(12, B23, B45, B34, B21);
        d[8] = 1;
        assertEquals(1L, TestaServerService.parseButtonParam(d));
        d[8] = 0;
        d[11] = 1;
        assertEquals(1L << 24, TestaServerService.parseButtonParam(d));
        d[8] = (byte) 0xFF;
        d[9] = (byte) 0xFF;
        d[10] = (byte) 0xFF;
        d[11] = (byte) 0xFF;
        assertEquals(4_294_967_295L, TestaServerService.parseButtonParam(d));
    }

    @Test
    @DisplayName("parseFloat: little-endian биты по смещению")
    void parseFloatLe() {
        byte[] d = new byte[20];
        int bits = Float.floatToIntBits(100.0f); // 0x42C80000 → LE: 00 00 C8 42
        d[4] = (byte) bits;
        d[5] = (byte) (bits >> 8);
        d[6] = (byte) (bits >> 16);
        d[7] = (byte) (bits >> 24);
        assertEquals(100.0f, TestaServerService.parseFloat(d, 4));
        assertEquals(-2.5f, TestaServerService.parseFloat(
                new byte[]{0, 0, (byte) 0x20, (byte) 0xC0}, 0));
    }

    @Test
    @DisplayName("parseSetTemp: float со смещением 12")
    void parseSetTempAtOffset12() {
        byte[] d = datagram(32, H2, H33, H88, H66);
        int bits = Float.floatToIntBits(37.5f);
        d[12] = (byte) bits;
        d[13] = (byte) (bits >> 8);
        d[14] = (byte) (bits >> 16);
        d[15] = (byte) (bits >> 24);
        assertEquals(37.5f, TestaServerService.parseSetTemp(d));
    }
}
