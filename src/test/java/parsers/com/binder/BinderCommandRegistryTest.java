package parsers.com.binder;

import org.example.device.ethernet.binder.BinderCommandRegistry;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Характеризационные тесты кодека климатической камеры Binder (TCP 10001, Modbus-подобный).
 * Кадры: slaveId + функция + регистр + данные + CRC-16/Modbus (0xA001, младший байт вперёд).
 * SetT — 0x10 (float со «словной» перестановкой байтов b1,b0,b3,b2), GetT — 0x03, SetHC — 0x06.
 * Камера становится недоступна — текущее поведение фиксируется как эталон.
 */
public class BinderCommandRegistryTest {

    private static final int SLAVE = 1;

    @Test
    @DisplayName("crc16Modbus: эталонный вектор CRC-16/MODBUS (\"123456789\" -> 0x4B37)")
    public void crcKnownVector() {
        byte[] data = "123456789".getBytes(StandardCharsets.US_ASCII);
        assertEquals(0x4B37, BinderCommandRegistry.crc16Modbus(data, data.length));
    }

    @Test
    @DisplayName("checkCrc: верный CRC — true, битый — false, короткий буфер — false")
    public void checkCrc() {
        byte[] frame = BinderCommandRegistry.buildGetTemperatureFrame(SLAVE);
        assertTrue(BinderCommandRegistry.checkCrc(frame, 6));
        frame[6] ^= 0x55;
        assertFalse(BinderCommandRegistry.checkCrc(frame, 6));
        assertFalse(BinderCommandRegistry.checkCrc(frame, 100));
    }

    // ─── SetT (0x10) ────────────────────────────────────────────────────

    @Test
    @DisplayName("buildSetTemperatureFrame: 13 байт, регистр 0x1581, float байтами b1,b0,b3,b2")
    public void buildSetTemperatureFrame() {
        byte[] f = BinderCommandRegistry.buildSetTemperatureFrame(SLAVE, 25.5f);

        assertEquals(13, f.length);
        assertEquals(0x01, f[0]);
        assertEquals(0x10, f[1]);
        assertEquals(0x15, f[2]); // 0x1581 >> 8
        assertEquals((byte) 0x81, f[3]);
        assertEquals(0x00, f[4]);
        assertEquals(0x02, f[5]);
        assertEquals(0x04, f[6]);

        // 25.5f = 0x41CC0000: b0=00, b1=00, b2=CC, b3=41 -> [7]=b1, [8]=b0, [9]=b3, [10]=b2
        assertEquals(0x00, f[7]);
        assertEquals(0x00, f[8]);
        assertEquals(0x41, f[9]);
        assertEquals((byte) 0xCC, f[10]);
        assertTrue(BinderCommandRegistry.checkCrc(f, 11));
    }

    @Test
    @DisplayName("buildSetTemperatureFrame: отрицательная температура -25.5f")
    public void buildSetTemperatureNegative() {
        byte[] f = BinderCommandRegistry.buildSetTemperatureFrame(SLAVE, -25.5f);
        // -25.5f = 0xC1CC0000: b0=00,b1=00,b2=CC,b3=C1 -> [9]=C1, [10]=CC
        assertEquals((byte) 0xC1, f[9]);
        assertEquals((byte) 0xCC, f[10]);
        assertTrue(BinderCommandRegistry.checkCrc(f, 11));
    }

    // ─── GetT (0x03) ────────────────────────────────────────────────────

    @Test
    @DisplayName("buildGetTemperatureFrame: 8 байт, 01 03 11 A9 00 02 + CRC")
    public void buildGetTemperatureFrame() {
        byte[] f = BinderCommandRegistry.buildGetTemperatureFrame(SLAVE);

        assertEquals(8, f.length);
        assertEquals(0x03, f[1]);
        assertEquals(0x11, f[2]);
        assertEquals((byte) 0xA9, f[3]);
        assertEquals(0x00, f[4]);
        assertEquals(0x02, f[5]);
        assertTrue(BinderCommandRegistry.checkCrc(f, 6));
    }

    @Test
    @DisplayName("parseGetTemperature: 9 байт, float со словной перестановкой; раб/функция/длина/CRC — null")
    public void parseGetTemperature() {
        // Ответ: slave, 03, bc=04, b1, b0, b3, b2, CRC(2). 25.5f = 0x41CC0000
        byte[] reply = new byte[]{0x01, 0x03, 0x04, 0x00, 0x00, 0x41, (byte) 0xCC, 0x00, 0x00};
        int crc = BinderCommandRegistry.crc16Modbus(reply, 7);
        reply[7] = (byte) (crc & 0xFF);
        reply[8] = (byte) ((crc >> 8) & 0xFF);

        Float t = BinderCommandRegistry.parseGetTemperature(reply, SLAVE);
        assertNotNull(t);
        assertEquals(25.5f, t);

        // не тот slave
        reply[0] = 0x02;
        assertNull(BinderCommandRegistry.parseGetTemperature(reply, SLAVE));
        reply[0] = 0x01;
        // не та функция
        reply[1] = 0x04;
        assertNull(BinderCommandRegistry.parseGetTemperature(reply, SLAVE));
        reply[1] = 0x03;
        // битый CRC
        reply[8] ^= 0x55;
        assertNull(BinderCommandRegistry.parseGetTemperature(reply, SLAVE));
        // неверная длина
        reply[8] ^= 0x55;
        assertNull(BinderCommandRegistry.parseGetTemperature(
                java.util.Arrays.copyOf(reply, 8), SLAVE));
        assertNull(BinderCommandRegistry.parseGetTemperature(null, SLAVE));
    }

    @Test
    @DisplayName("parseGetTemperature: отрицательная температура -25.5f")
    public void parseGetTemperatureNegative() {
        byte[] reply = new byte[]{0x01, 0x03, 0x04, 0x00, 0x00, (byte) 0xC1, (byte) 0xCC, 0x00, 0x00};
        int crc = BinderCommandRegistry.crc16Modbus(reply, 7);
        reply[7] = (byte) (crc & 0xFF);
        reply[8] = (byte) ((crc >> 8) & 0xFF);

        Float t = BinderCommandRegistry.parseGetTemperature(reply, SLAVE);
        assertNotNull(t);
        assertEquals(-25.5f, t);
    }

    // ─── SetHC (0x06) ───────────────────────────────────────────────────

    @Test
    @DisplayName("buildSetHumidityFrame: регистр 0x158B, on -> 0x0081, off -> 0x0000")
    public void buildSetHumidityFrame() {
        byte[] on = BinderCommandRegistry.buildSetHumidityFrame(SLAVE, true);
        assertEquals(8, on.length);
        assertEquals(0x06, on[1]);
        assertEquals(0x15, on[2]);
        assertEquals((byte) 0x8B, on[3]);
        assertEquals(0x00, on[4]);
        assertEquals((byte) 0x81, on[5]);
        assertTrue(BinderCommandRegistry.checkCrc(on, 6));

        byte[] off = BinderCommandRegistry.buildSetHumidityFrame(SLAVE, false);
        assertEquals(0x00, off[5]);
        assertTrue(BinderCommandRegistry.checkCrc(off, 6));
    }

    // ─── Эхо-проверки ───────────────────────────────────────────────────

    @Test
    @DisplayName("isSetTemperatureAck: корректное эхо 0x10 — true; битые/чужие — false")
    public void isSetTemperatureAck() {
        // Эхо на 0x10 — это НЕ первые 8 байт запроса, а slave, func, regH, regL,
        // countH, countL + CRC (isWriteAck проверяет только байты регистра 2..3)
        byte[] echo = new byte[]{0x01, 0x10, 0x15, (byte) 0x81, 0x00, 0x02, 0x00, 0x00};
        int crc = BinderCommandRegistry.crc16Modbus(echo, 6);
        echo[6] = (byte) (crc & 0xFF);
        echo[7] = (byte) ((crc >> 8) & 0xFF);

        assertTrue(BinderCommandRegistry.isSetTemperatureAck(echo, SLAVE));

        echo[7] ^= 0x55;
        assertFalse(BinderCommandRegistry.isSetTemperatureAck(echo, SLAVE));

        byte[] wrongSlave = BinderCommandRegistry.buildSetTemperatureFrame(2, 25.5f);
        assertFalse(BinderCommandRegistry.isSetTemperatureAck(
                java.util.Arrays.copyOf(wrongSlave, 8), SLAVE));
        assertFalse(BinderCommandRegistry.isSetTemperatureAck(new byte[5], SLAVE));
        assertFalse(BinderCommandRegistry.isSetTemperatureAck(null, SLAVE));
    }

    @Test
    @DisplayName("isSetHumidityAck: эхо SetHC — true; SetT-эхо — false")
    public void isSetHumidityAck() {
        byte[] echo = java.util.Arrays.copyOf(
                BinderCommandRegistry.buildSetHumidityFrame(SLAVE, true), 8);
        assertTrue(BinderCommandRegistry.isSetHumidityAck(echo, SLAVE));
        // SetT-эхо (функция 0x10) не проходит проверку 0x06
        byte[] setTEcho = new byte[]{0x01, 0x10, 0x15, (byte) 0x81, 0x00, 0x02, 0x00, 0x00};
        int crc = BinderCommandRegistry.crc16Modbus(setTEcho, 6);
        setTEcho[6] = (byte) (crc & 0xFF);
        setTEcho[7] = (byte) ((crc >> 8) & 0xFF);
        assertTrue(BinderCommandRegistry.isSetTemperatureAck(setTEcho, SLAVE));
        assertFalse(BinderCommandRegistry.isSetHumidityAck(setTEcho, SLAVE));
    }

    @Test
    @DisplayName("getTemperatureReplyLength — 9")
    public void replyLength() {
        assertEquals(9, BinderCommandRegistry.getTemperatureReplyLength());
    }
}
