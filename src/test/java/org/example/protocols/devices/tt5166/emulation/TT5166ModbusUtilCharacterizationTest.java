package org.example.protocols.devices.tt5166.emulation;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Characterization statically-утилит Modbus RTU для TT5166: CRC, длины кадров, hex. */
class TT5166ModbusUtilCharacterizationTest {

    @Test
    @DisplayName("CRC-16/Modbus: эталон, append/validate, короткий и повреждённый кадр")
    void crcRoundTrip() {
        byte[] request = new byte[]{0x01, 0x03, 0x00, 0x00, 0x00, 0x02};

        assertEquals((short) 0x0BC4, TT5166ModbusUtil.calculateCrc16(request));
        byte[] framed = TT5166ModbusUtil.appendCrc(request);
        assertArrayEquals(new byte[]{0x01, 0x03, 0x00, 0x00, 0x00, 0x02,
                (byte) 0xC4, 0x0B}, framed);
        assertTrue(TT5166ModbusUtil.validateCrc(framed));
        assertFalse(TT5166ModbusUtil.validateCrc(null));
        assertFalse(TT5166ModbusUtil.validateCrc(new byte[]{0x01, 0x02, 0x03}));

        framed[framed.length - 1] ^= 0x01;
        assertFalse(TT5166ModbusUtil.validateCrc(framed));
    }

    @Test
    @DisplayName("Длины запросов/ответов: 0x03/0x05/0x06, exception, неизвестные функции")
    void frameLengths() {
        assertEquals(0, TT5166ModbusUtil.expectedRequestFrameLength(null));
        assertEquals(0, TT5166ModbusUtil.expectedRequestFrameLength(new byte[]{0x01}));
        assertEquals(8, TT5166ModbusUtil.expectedRequestFrameLength(new byte[]{0x01, 0x03}));
        assertEquals(8, TT5166ModbusUtil.expectedRequestFrameLength(new byte[]{0x01, 0x05}));
        assertEquals(8, TT5166ModbusUtil.expectedRequestFrameLength(new byte[]{0x01, 0x06}));
        assertEquals(0, TT5166ModbusUtil.expectedRequestFrameLength(new byte[]{0x01, 0x04}));

        assertEquals(0, TT5166ModbusUtil.expectedFrameLength(null));
        assertEquals(0, TT5166ModbusUtil.expectedFrameLength(new byte[]{0x01}));
        assertEquals(0, TT5166ModbusUtil.expectedFrameLength(new byte[]{0x01, 0x03}));
        assertEquals(10, TT5166ModbusUtil.expectedFrameLength(new byte[]{0x01, 0x03, 0x05}));
        assertEquals(10, TT5166ModbusUtil.expectedFrameLength(new byte[]{0x01, 0x04, 0x05}));
        assertEquals(8, TT5166ModbusUtil.expectedFrameLength(new byte[]{0x01, 0x05}));
        assertEquals(8, TT5166ModbusUtil.expectedFrameLength(new byte[]{0x01, 0x06}));
        assertEquals(5, TT5166ModbusUtil.expectedFrameLength(new byte[]{0x01, (byte) 0x83}));
        assertEquals(0, TT5166ModbusUtil.expectedFrameLength(new byte[]{0x01, 0x02}));

        assertEquals("", TT5166ModbusUtil.bytesToHex(null));
        assertEquals("01 AB FF", TT5166ModbusUtil.bytesToHex(
                new byte[]{0x01, (byte) 0xAB, (byte) 0xFF}));
    }
}
