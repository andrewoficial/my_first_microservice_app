package parsers.com.testa;

import org.example.protocols.ethernet.testa.TestaCommands;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Характеризационные тесты кодека климатической камеры Testa (UDP).
 * SetT: 32 байта, заголовок 02 33 88 66, float °C LE в 12..15.
 * Статус: 40 байт, заголовок 11 22 00 00, знаковые short/100.
 * Камера становится недоступна — текущее поведение фиксируется как эталон.
 */
public class TestaCommandsTest {

    /** Датаграмма статуса с заданными байтами 8..39 (для parse* по смещениям). */
    private byte[] statusWithExtra(byte[] extra) {
        return TestaCommands.buildStatusDatagram(25.55, -12.34, extra);
    }

    @Test
    @DisplayName("Порты камеры: команда 1300, статус 1200")
    public void ports() {
        assertEquals(1300, TestaCommands.DEFAULT_REMOTE_PORT);
        assertEquals(1200, TestaCommands.LOCAL_RECEIVE_PORT);
        assertEquals(40, TestaCommands.getStatusDatagramLength());
    }

    // ─── SetT ───────────────────────────────────────────────────────────

    @Test
    @DisplayName("buildSetTemperatureFrame: 32 байта, заголовок 02 33 88 66, float LE в 12..15")
    public void buildSetTemperature() {
        byte[] f = TestaCommands.buildSetTemperatureFrame(25.5f);

        assertEquals(32, f.length);
        assertEquals(0x02, f[0]);
        assertEquals(0x33, f[1]);
        assertEquals((byte) 0x88, f[2]);
        assertEquals(0x66, f[3]);

        float parsed = ByteBuffer.wrap(f, 12, 4).order(ByteOrder.LITTLE_ENDIAN).getFloat();
        assertEquals(25.5f, parsed);

        for (int i = 4; i < 12; i++) {
            assertEquals(0, f[i], "байты 4..11 нулевые, индекс " + i);
        }
    }

    @Test
    @DisplayName("buildSetTemperatureFrame: отрицательная температура кодируется")
    public void buildSetTemperatureNegative() {
        byte[] f = TestaCommands.buildSetTemperatureFrame(-40.0f);
        float parsed = ByteBuffer.wrap(f, 12, 4).order(ByteOrder.LITTLE_ENDIAN).getFloat();
        assertEquals(-40.0f, parsed);
    }

    // ─── Кнопочные команды ──────────────────────────────────────────────

    @Test
    @DisplayName("buildButtonCommand: 12 байт, заголовок 23 45 34 21, op в [4], param LE в 8..11")
    public void buildButtonCommand() {
        byte[] f = TestaCommands.buildButtonCommand(TestaCommands.OP_PING, 5);

        assertEquals(12, f.length);
        assertEquals(0x23, f[0]);
        assertEquals(0x45, f[1]);
        assertEquals(0x34, f[2]);
        assertEquals(0x21, f[3]);
        assertEquals(0x67, f[4]);
        assertEquals(5, f[8] & 0xFF);
        assertEquals(0, f[9]);
        assertEquals(0, f[10]);
        assertEquals(0, f[11]);

        assertEquals(0x64, TestaCommands.OP_STOP);
        assertEquals(0x66, TestaCommands.OP_LIGHT);
        assertEquals(0x6A, TestaCommands.OP_STATE);
    }

    // ─── Start frame ────────────────────────────────────────────────────

    @Test
    @DisplayName("buildStartFrame: temp в 12..15, ramp в 16..19, байт 20 = 0x33, влажность в 28..31")
    public void buildStartFrame() {
        byte[] f = TestaCommands.buildStartFrame(25.0, 2.0, 50.0, true);

        assertEquals(32, f.length);
        assertEquals(0x02, f[0]);
        assertEquals(0x33, f[1]);
        assertEquals((byte) 0x88, f[2]);
        assertEquals(0x66, f[3]);
        assertEquals(1, f[5]);

        assertEquals(25.0f, ByteBuffer.wrap(f, 12, 4).order(ByteOrder.LITTLE_ENDIAN).getFloat());
        assertEquals(2.0f, ByteBuffer.wrap(f, 16, 4).order(ByteOrder.LITTLE_ENDIAN).getFloat());
        assertEquals(0x33, f[20]);
        assertEquals(50.0f, ByteBuffer.wrap(f, 28, 4).order(ByteOrder.LITTLE_ENDIAN).getFloat());
    }

    @Test
    @DisplayName("buildStartFrame: ramp <= 0 -> 0.0; влажность выключена -> байт 5 = 0")
    public void buildStartFrameDefaults() {
        byte[] f = TestaCommands.buildStartFrame(25.0, -1.0, 50.0, false);

        assertEquals(0, f[5]);
        assertEquals(0.0f, ByteBuffer.wrap(f, 16, 4).order(ByteOrder.LITTLE_ENDIAN).getFloat());
    }

    // ─── Статус: заголовок и температуры ────────────────────────────────

    @Test
    @DisplayName("isTemperatureDatagram: 40 байт + 11 22 00 00; иначе false (включая null)")
    public void isTemperatureDatagram() {
        byte[] ok = statusWithExtra(null);
        assertTrue(TestaCommands.isTemperatureDatagram(ok));

        assertFalse(TestaCommands.isTemperatureDatagram(new byte[39]));
        assertFalse(TestaCommands.isTemperatureDatagram(new byte[41]));

        byte[] wrongHeader = statusWithExtra(null);
        wrongHeader[0] = 0x12;
        assertFalse(TestaCommands.isTemperatureDatagram(wrongHeader));

        assertFalse(TestaCommands.isTemperatureDatagram(null));
    }

    @Test
    @DisplayName("parseActual/parseSetpoint: знаковый short/100, отрицательные значения")
    public void parseActualSetpoint() {
        byte[] d = TestaCommands.buildStatusDatagram(25.55, -12.34);

        assertEquals(25.55, TestaCommands.parseActual(d));
        assertEquals(-12.34, TestaCommands.parseSetpoint(d));

        byte[] cold = TestaCommands.buildStatusDatagram(-40.0, 150.0);
        assertEquals(-40.0, TestaCommands.parseActual(cold));
        assertEquals(150.0, TestaCommands.parseSetpoint(cold));
    }

    @Test
    @DisplayName("parse*: управляющие и влажностные поля из «сырых» байтов 8..39")
    public void parseFieldsViaExtraBytes() {
        byte[] extra = new byte[32];
        // bytes 8..9 — temp control = 15.00
        shortLE(extra, 0, 1500);
        // bytes 10..11 — мусор
        // bytes 16..17 (extra 8..9) — humidity control = 30.00
        shortLE(extra, 8, 3000);
        // bytes 20..23 (extra 12..15) — флаги 0x0000_0085
        extra[12] = (byte) 0x85;
        // bytes 26..27 (extra 18..19) — парогенератор = 99.99
        shortLE(extra, 18, 9999);

        byte[] d = statusWithExtra(extra);

        assertEquals(15.0, TestaCommands.parseTempControl(d));
        assertEquals(30.0, TestaCommands.parseHumidityControl(d));
        assertEquals(0x85, TestaCommands.parseFlags(d));
        assertEquals(99.99, TestaCommands.parseSteamGenerator(d));
        assertFalse(TestaCommands.parseLight(d)); // бит 7 байта 21 = extra[13] = 0
        assertEquals(0, TestaCommands.parseAlarms(d)); // extra[14] = 0
    }

    @Test
    @DisplayName("parseLight/parseAlarms: бит 7 байта 21 и байт 22")
    public void parseLightAndAlarms() {
        byte[] extra = new byte[32];
        extra[13] = (byte) 0x80;    // байт 21, бит 7 — подсветка
        extra[14] = 0x07;           // байт 22 — аварии

        byte[] d = statusWithExtra(extra);
        assertTrue(TestaCommands.parseLight(d));
        assertEquals(0x07, TestaCommands.parseAlarms(d));
        // флаги = байты 20..23 LE: 00, 80, 07, 00 -> 0x00078000
        assertEquals(0x00078000L, TestaCommands.parseFlags(d));
    }

    // ─── Влажность ──────────────────────────────────────────────────────

    @Test
    @DisplayName("buildStatusDatagram с влажностью: parseHumidityActual/Setpoint")
    public void parseHumidity() {
        byte[] d = TestaCommands.buildStatusDatagram(25.0, 10.0, 45.5, 60.0, null);

        assertEquals(45.5, TestaCommands.parseHumidityActual(d));
        assertEquals(60.0, TestaCommands.parseHumiditySetpoint(d));
    }

    @Test
    @DisplayName("buildStatusDatagram: влажность задана только текущая — setpoint копирует actual")
    public void parseHumidityNaNSetpoint() {
        byte[] d = TestaCommands.buildStatusDatagram(25.0, 10.0, 45.5, Double.NaN, null);

        assertEquals(45.5, TestaCommands.parseHumidityActual(d));
        assertEquals(45.5, TestaCommands.parseHumiditySetpoint(d));
    }

    @Test
    @DisplayName("extraBytes обрезаются до 32 и кладутся с байта 8; без них — нули")
    public void buildStatusDatagramExtra() {
        byte[] longExtra = new byte[40];
        for (int i = 0; i < longExtra.length; i++) {
            longExtra[i] = (byte) (i + 1);
        }
        byte[] d = TestaCommands.buildStatusDatagram(0.0, 0.0, longExtra);

        assertEquals(1, d[8]);   // extra[0]
        assertEquals(32, d[39]); // extra[31], дальше обрезано

        byte[] clean = TestaCommands.buildStatusDatagram(0.0, 0.0, null);
        for (int i = 8; i < 40; i++) {
            assertEquals(0, clean[i], "байт " + i);
        }
    }

    @Test
    @DisplayName("Round-trip: buildStatusDatagram -> parse* восстанавливает температуры")
    public void roundTrip() {
        byte[] d = TestaCommands.buildStatusDatagram(-20.5, 85.0);
        assertTrue(TestaCommands.isTemperatureDatagram(d));
        assertEquals(-20.5, TestaCommands.parseActual(d));
        assertEquals(85.0, TestaCommands.parseSetpoint(d));
    }

    @Test
    @DisplayName("toHex: null -> пустая строка; байты через пробел, верхний регистр")
    public void toHex() {
        assertEquals("", TestaCommands.toHex(null));
        assertEquals("0A B0 11", TestaCommands.toHex(new byte[]{0x0A, (byte) 0xB0, 0x11}));
    }

    private static void shortLE(byte[] b, int off, int value) {
        b[off] = (byte) (value & 0xFF);
        b[off + 1] = (byte) ((value >> 8) & 0xFF);
    }
}
