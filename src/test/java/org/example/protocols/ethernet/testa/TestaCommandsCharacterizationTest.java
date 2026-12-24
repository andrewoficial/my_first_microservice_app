package org.example.protocols.ethernet.testa;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Characterization протокола Testa (UDP): сборка команд и разбор датаграммы
 * статуса. Заголовки: SetT/старт {@code 02 33 88 66}, кнопка {@code 23 45 34 21},
 * статус камеры {@code 11 22 00 00} (40 байт). Числа — little-endian;
 * температура/влажность — знаковый short ×100.
 */
class TestaCommandsCharacterizationTest {

    private static float floatLE(byte[] data, int off) {
        return ByteBuffer.wrap(data, off, 4).order(ByteOrder.LITTLE_ENDIAN).getFloat();
    }

    // ------------------------------------------------------------------
    // buildSetTemperatureFrame
    // ------------------------------------------------------------------

    @Test
    @DisplayName("SetT: 32 байта, заголовок 02 33 88 66, float °C LE в 12..15")
    void setTemperatureFrame() {
        byte[] f = TestaCommands.buildSetTemperatureFrame(25.5f);
        assertEquals(32, f.length);
        assertEquals(0x02, f[0] & 0xFF);
        assertEquals(0x33, f[1] & 0xFF);
        assertEquals(0x88, f[2] & 0xFF);
        assertEquals(0x66, f[3] & 0xFF);
        assertEquals(25.5f, floatLE(f, 12));
    }

    // ------------------------------------------------------------------
    // buildButtonCommand
    // ------------------------------------------------------------------

    @Test
    @DisplayName("кнопка: 12 байт, заголовок 23 45 34 21, opcode в 4, param LE в 8..11")
    void buttonCommand() {
        byte[] f = TestaCommands.buildButtonCommand(TestaCommands.OP_LIGHT, 0x12345678);
        assertEquals(12, f.length);
        assertEquals(0x23, f[0] & 0xFF);
        assertEquals(0x45, f[1] & 0xFF);
        assertEquals(0x34, f[2] & 0xFF);
        assertEquals(0x21, f[3] & 0xFF);
        assertEquals(0x66, f[4] & 0xFF);
        assertEquals(0x78, f[8] & 0xFF);
        assertEquals(0x56, f[9] & 0xFF);
        assertEquals(0x34, f[10] & 0xFF);
        assertEquals(0x12, f[11] & 0xFF);
    }

    @Test
    @DisplayName("кнопка: байты 5..7 — мусор (нули)")
    void buttonCommandMiddleZeroes() {
        byte[] f = TestaCommands.buildButtonCommand(TestaCommands.OP_PING, 1);
        assertEquals(0, f[5]);
        assertEquals(0, f[6]);
        assertEquals(0, f[7]);
    }

    // ------------------------------------------------------------------
    // buildStartFrame
    // ------------------------------------------------------------------

    @Test
    @DisplayName("старт: влажность вкл, температура/скорость/влажность float LE, маркер 0x33 в 20")
    void startFrameWithHumidity() {
        byte[] f = TestaCommands.buildStartFrame(30.0, 2.0, 55.5, true);
        assertEquals(32, f.length);
        assertEquals(0x02, f[0] & 0xFF);
        assertEquals(1, f[5] & 0xFF);              // влажность активна
        assertEquals(30.0f, floatLE(f, 12));
        assertEquals(2.0f, floatLE(f, 16));
        assertEquals(0x33, f[20] & 0xFF);
        assertEquals(55.5f, floatLE(f, 28));
    }

    @Test
    @DisplayName("старт: без влажности и с отрицательной скоростью → 0 (максимум)")
    void startFrameNoHumidityNegativeRamp() {
        byte[] f = TestaCommands.buildStartFrame(30.0, -5.0, 0.0, false);
        assertEquals(0, f[5] & 0xFF);
        assertEquals(0.0f, floatLE(f, 16));        // отрицательная скорость → 0
        assertEquals(0.0f, floatLE(f, 28));
    }

    // ------------------------------------------------------------------
    // Статусная датаграмма: разбор
    // ------------------------------------------------------------------

    @Test
    @DisplayName("статус: 40 байт, заголовок 11 22 00 00")
    void statusDatagramShape() {
        byte[] d = TestaCommands.buildStatusDatagram(25.5, 30.0);
        assertEquals(40, d.length);
        assertEquals(TestaCommands.getStatusDatagramLength(), 40);
        assertEquals(0x11, d[0] & 0xFF);
        assertEquals(0x22, d[1] & 0xFF);
        assertEquals(0, d[2]);
        assertEquals(0, d[3]);
        assertTrue(TestaCommands.isTemperatureDatagram(d));
    }

    @Test
    @DisplayName("isTemperatureDatagram: null/длина/заголовок")
    void isTemperatureDatagramGuards() {
        assertFalse(TestaCommands.isTemperatureDatagram(null));
        assertFalse(TestaCommands.isTemperatureDatagram(new byte[39]));
        assertFalse(TestaCommands.isTemperatureDatagram(new byte[41]));
        byte[] d = new byte[40];
        assertFalse(TestaCommands.isTemperatureDatagram(d)); // нулевой заголовок
    }

    @Test
    @DisplayName("parseActual/parseSetpoint: знаковый short ×100 (в т.ч. отрицательная)")
    void parseActualAndSetpoint() {
        byte[] d = TestaCommands.buildStatusDatagram(-25.55, 30.0);
        assertEquals(-25.55, TestaCommands.parseActual(d), 0.001);
        assertEquals(30.0, TestaCommands.parseSetpoint(d), 0.001);
    }

    @Test
    @DisplayName("парсеры полей: управление, влажность, парогенератор — через сырые байты")
    void parseFieldsFromRaw() {
        byte[] d = new byte[40];
        d[8] = 0x10; d[9] = 0x27;    // 10000 / 100 = 100.0
        d[12] = 0x20; d[13] = 0x4E;  // 20000 / 100 = 200.0
        d[14] = 0x64; d[15] = 0x00;  // 100 / 100 = 1.0
        d[16] = (byte) 0xB8; d[17] = 0x0B;  // 3000 / 100 = 30.0
        d[26] = (byte) 0xE8; d[27] = 0x03;  // 1000 / 100 = 10.0

        assertEquals(100.0, TestaCommands.parseTempControl(d), 0.001);
        assertEquals(200.0, TestaCommands.parseHumidityActual(d), 0.001);
        assertEquals(1.0, TestaCommands.parseHumiditySetpoint(d), 0.001);
        assertEquals(30.0, TestaCommands.parseHumidityControl(d), 0.001);
        assertEquals(10.0, TestaCommands.parseSteamGenerator(d), 0.001);
    }

    @Test
    @DisplayName("флаги/подсветка/аварии: байты 20..23")
    void parseFlagsLightAlarms() {
        byte[] d = new byte[40];
        d[20] = 0x01;
        d[21] = (byte) 0x82; // бит 7 = подсветка, бит 0 = флаг
        d[22] = (byte) 0xFF;
        d[23] = 0x02;

        assertEquals(0x02FF8201L, TestaCommands.parseFlags(d));
        assertTrue(TestaCommands.parseLight(d));
        assertEquals(0xFF, TestaCommands.parseAlarms(d));
    }

    // ------------------------------------------------------------------
    // Сборка статуса с extraBytes и влажностью
    // ------------------------------------------------------------------

    @Test
    @DisplayName("buildStatusDatagram с extraBytes: байты 8..39 заполняются сырьём")
    void statusWithExtraBytes() {
        byte[] extra = new byte[32];
        for (int i = 0; i < extra.length; i++) {
            extra[i] = (byte) (i + 8);
        }
        byte[] d = TestaCommands.buildStatusDatagram(25.5, 30.0, extra);
        for (int i = 0; i < 32; i++) {
            assertEquals((i + 8), d[8 + i]);
        }
    }

    @Test
    @DisplayName("buildStatusDatagram: влажность задаётся поверх сырых байтов")
    void statusWithHumidity() {
        byte[] extra = new byte[32];
        java.util.Arrays.fill(extra, (byte) 0xFF);
        byte[] d = TestaCommands.buildStatusDatagram(25.0, 30.0, 40.0, 60.0, extra);
        assertEquals(40.0, TestaCommands.parseHumidityActual(d), 0.001);
        assertEquals(60.0, TestaCommands.parseHumiditySetpoint(d), 0.001);
        // влажность задана, humSet не задан (NaN) → humSet = humCur
        byte[] d2 = TestaCommands.buildStatusDatagram(25.0, 30.0, 45.0, Double.NaN, null);
        assertEquals(45.0, TestaCommands.parseHumidityActual(d2), 0.001);
        assertEquals(45.0, TestaCommands.parseHumiditySetpoint(d2), 0.001);
    }

    // ------------------------------------------------------------------
    // toHex
    // ------------------------------------------------------------------

    @Test
    @DisplayName("toHex: пары через пробел, null → пустая строка")
    void toHexFormats() {
        byte[] d = {0x11, 0x22, 0x00, 0x00};
        assertEquals("11 22 00 00", TestaCommands.toHex(d));
        assertEquals("", TestaCommands.toHex(null));
        assertEquals("", TestaCommands.toHex(new byte[0]));
    }
}
