package parsers.com.boto;

import org.example.protocols.boto.Boto800CommandRegistry;
import org.example.protocols.boto.BotoModbusUtil;
import org.example.protocols.boto.BotoProtocol;
import org.example.protocols.command.SingleCommand;
import org.example.services.pooling.answers.AnswerValues;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Тесты реестра термокамеры B-TH-800 F (Boto800CommandRegistry): Modbus RTU 9600 8N1,
 * регистры 10 (T×10) / 60 (уставка×10) / 63 (вкл-выкл).
 * Характеризация текущего состояния (камера скоро будет недоступна).
 */
public class Boto800CommandRegistryTest {

    private Boto800CommandRegistry registry;

    @BeforeEach
    public void setUp() {
        registry = new Boto800CommandRegistry();
    }

    /** Ответ на чтение (0x03): slave, func, byteCount=2, value BE, CRC. */
    private byte[] readResp(int value) {
        byte[] head = new byte[]{0x01, 0x03, 0x02, (byte) (value >> 8), (byte) value};
        return BotoModbusUtil.appendCrc(head);
    }

    /** Эхо записи (0x06): slave, func, reg BE, value BE, CRC. */
    private byte[] writeResp(int reg, int value) {
        byte[] head = new byte[]{0x01, 0x06, (byte) (reg >> 8), (byte) reg,
                (byte) (value >> 8), (byte) value};
        return BotoModbusUtil.appendCrc(head);
    }

    private SingleCommand cmd(String name) {
        return registry.getCommandList().getCommand(name);
    }

    // ------------------------------------------------------------------
    // Реестр и сборка запросов
    // ------------------------------------------------------------------

    @Test
    @DisplayName("Реестр содержит readTemp/writeSetTemp/writeMod с длинами 7/8/8")
    public void registryContainsCommands() {
        assertTrue(registry.getCommandList().isKnownCommand("readTemp"));
        assertTrue(registry.getCommandList().isKnownCommand("writeSetTemp"));
        assertTrue(registry.getCommandList().isKnownCommand("writeMod"));
        assertFalse(registry.getCommandList().isKnownCommand("bogus"));
        assertEquals(7, cmd("readTemp").getExpectedBytes());
        assertEquals(8, cmd("writeSetTemp").getExpectedBytes());
        assertEquals(8, cmd("writeMod").getExpectedBytes());
    }

    @Test
    @DisplayName("readTemp запрос: 01 03 00 0A 00 01 + CRC (регистр 10)")
    public void readTempRequestFrame() {
        byte[] body = cmd("readTemp").getBaseBody();

        assertEquals(8, body.length);
        assertEquals(0x01, body[0]);
        assertEquals(0x03, body[1]);
        assertEquals(0x00, body[2]);
        assertEquals(0x0A, body[3]);
        assertEquals(0x00, body[4]);
        assertEquals(0x01, body[5]);
        assertTrue(BotoModbusUtil.validateCrc(body));
    }

    @Test
    @DisplayName("writeSetTemp.build(25.0): 01 06 00 3C 00 FA + CRC (регистр 60, ×10)")
    public void buildWriteSetTemp() {
        byte[] frame = cmd("writeSetTemp").build(Collections.singletonMap("value", 25.0));

        assertEquals(8, frame.length);
        assertEquals(0x06, frame[1]);
        assertEquals(0x00, frame[2]);
        assertEquals(0x3C, frame[3]);
        assertEquals(0x00, frame[4]);
        assertEquals((byte) 0xFA, frame[5]);
        assertTrue(BotoModbusUtil.validateCrc(frame));
    }

    @Test
    @DisplayName("writeSetTemp: значение вне 0..400 — IllegalArgumentException")
    public void writeSetTempValidation() {
        Map<String, Object> tooHigh = new HashMap<>();
        tooHigh.put("value", 500.0);
        assertThrows(IllegalArgumentException.class, () -> cmd("writeSetTemp").build(tooHigh));

        Map<String, Object> negative = new HashMap<>();
        negative.put("value", -1.0);
        assertThrows(IllegalArgumentException.class, () -> cmd("writeSetTemp").build(negative));
    }

    @Test
    @DisplayName("writeMod.build(1): 01 06 00 3F 00 01 + CRC (регистр 63); 5 — отклоняется")
    public void buildWriteMod() {
        byte[] frame = cmd("writeMod").build(Collections.singletonMap("value", 1));

        assertEquals(0x3F, frame[3]);
        assertEquals(0x01, frame[5]);

        Map<String, Object> bad = new HashMap<>();
        bad.put("value", 5);
        assertThrows(IllegalArgumentException.class, () -> cmd("writeMod").build(bad));
    }

    // ------------------------------------------------------------------
    // Разбор ответов
    // ------------------------------------------------------------------

    @Test
    @DisplayName("readTemp: регистр 250 -> 25.0 °C")
    public void parseReadTempValid() {
        AnswerValues av = cmd("readTemp").parse(readResp(250));

        assertNotNull(av);
        assertEquals(25.0, av.getValues()[0]);
        assertEquals("°C", av.getUnits()[0]);
    }

    @Test
    @DisplayName("readTemp: значение читается как БЕЗЗНАКОВЫЙ short — отрицательные температуры «заворачиваются» (текущее поведение)")
    public void parseReadTempNegativeWraps() {
        // 0xFFF6 = 65526 -> 6552.6 °C; знаковой интерпретации в коде нет
        AnswerValues av = cmd("readTemp").parse(readResp(0xFFF6));

        assertNotNull(av);
        assertEquals(6552.6, av.getValues()[0]);
    }

    @Test
    @DisplayName("readTemp: битый CRC, ответ-исключение (0x83), короткий кадр — null")
    public void parseReadTempBad() {
        byte[] badCrc = readResp(250);
        badCrc[badCrc.length - 1] ^= 0x55;
        assertNull(cmd("readTemp").parse(badCrc));

        byte[] exception = new byte[]{0x01, (byte) 0x83, 0x02, 0x00, 0x00, 0x00, 0x00};
        assertNull(cmd("readTemp").parse(BotoModbusUtil.appendCrc(
                java.util.Arrays.copyOf(exception, 5))));

        assertNull(cmd("readTemp").parse(new byte[4]));
    }

    @Test
    @DisplayName("writeSetTemp: эхо регистр 60 значение 250 -> 25.0 °C")
    public void parseWriteSetTempEcho() {
        AnswerValues av = cmd("writeSetTemp").parse(writeResp(60, 250));

        assertNotNull(av);
        assertEquals(25.0, av.getValues()[0]);
        assertEquals("°C", av.getUnits()[0]);
    }

    @Test
    @DisplayName("writeSetTemp: битое эхо — null")
    public void parseWriteSetTempBad() {
        assertNull(cmd("writeSetTemp").parse(new byte[5]));

        byte[] badCrc = writeResp(60, 250);
        badCrc[badCrc.length - 1] ^= 0x55;
        assertNull(cmd("writeSetTemp").parse(badCrc));
    }

    @Test
    @DisplayName("writeMod: эхо 1 -> «ВКЛ», 0 -> «ВЫКЛ»")
    public void parseWriteModEcho() {
        AnswerValues on = cmd("writeMod").parse(writeResp(63, 1));
        assertNotNull(on);
        assertEquals(1.0, on.getValues()[0]);
        assertEquals("ВКЛ", on.getUnits()[0]);

        AnswerValues off = cmd("writeMod").parse(writeResp(63, 0));
        assertNotNull(off);
        assertEquals(0.0, off.getValues()[0]);
        assertEquals("ВЫКЛ", off.getUnits()[0]);
    }

    // ------------------------------------------------------------------
    // BotoProtocol: карты регистров обеих камер (характеризация)
    // ------------------------------------------------------------------

    @Test
    @DisplayName("BotoProtocol: 800 — ×10, регистры 10/60/63, Ethernet есть; 120 — ×100, 12/100/105, Ethernet нет")
    public void protocolMetadata() {
        assertEquals(10, BotoProtocol.BOTO_800_MODBUS.scale());
        assertEquals(10, BotoProtocol.BOTO_800_MODBUS.tempReg());
        assertEquals(60, BotoProtocol.BOTO_800_MODBUS.setpointReg());
        assertEquals(63, BotoProtocol.BOTO_800_MODBUS.modeReg());
        assertTrue(BotoProtocol.BOTO_800_MODBUS.hasEthernet());
        assertEquals("B-TH-800 F", BotoProtocol.BOTO_800_MODBUS.cameraModel());

        assertEquals(100, BotoProtocol.CHINA_MODBUS_120.scale());
        assertEquals(12, BotoProtocol.CHINA_MODBUS_120.tempReg());
        assertEquals(100, BotoProtocol.CHINA_MODBUS_120.setpointReg());
        assertEquals(105, BotoProtocol.CHINA_MODBUS_120.modeReg());
        assertFalse(BotoProtocol.CHINA_MODBUS_120.hasEthernet());
        assertEquals("B-TH-120 E", BotoProtocol.CHINA_MODBUS_120.cameraModel());

        assertEquals(255, BotoProtocol.BOTO_800_MODBUS.toRaw(25.5));
        assertEquals(25.5, BotoProtocol.BOTO_800_MODBUS.fromRaw(255));
        assertEquals(2550, BotoProtocol.CHINA_MODBUS_120.toRaw(25.5));
    }

    // ------------------------------------------------------------------
    // BotoModbusUtil: длины кадров (характеризация)
    // ------------------------------------------------------------------

    @Test
    @DisplayName("expectedFrameLength: 0x03 -> 3+bc+2; 0x06 -> 8; 0x83 -> 5; неизвестная функция -> 0")
    public void expectedFrameLength() {
        assertEquals(7, BotoModbusUtil.expectedFrameLength(readResp(250)));
        assertEquals(8, BotoModbusUtil.expectedFrameLength(writeResp(60, 250)));

        byte[] exception = new byte[]{0x01, (byte) 0x83, 0x02, 0x00, 0x00, 0x00, 0x00};
        assertEquals(5, BotoModbusUtil.expectedFrameLength(exception));

        byte[] unknown = new byte[]{0x01, 0x55, 0x00};
        assertEquals(0, BotoModbusUtil.expectedFrameLength(unknown));
        assertEquals(0, BotoModbusUtil.expectedFrameLength(new byte[1]));

        byte[] multi = new byte[]{0x01, 0x10, 0x00, 0x00, 0x00, 0x01, 0x02, 0x00, 0x00, 0x00, 0x00};
        assertEquals(11, BotoModbusUtil.expectedFrameLength(multi));
    }

    @Test
    @DisplayName("expectedRequestFrameLength: 0x03/0x06 -> 8; 0x10 -> переменная")
    public void expectedRequestFrameLength() {
        assertEquals(8, BotoModbusUtil.expectedRequestFrameLength(cmd("readTemp").getBaseBody()));
        assertEquals(8, BotoModbusUtil.expectedRequestFrameLength(writeResp(60, 250)));

        byte[] multi = new byte[]{0x01, 0x10, 0x00, 0x00, 0x00, 0x01, 0x02, 0x00, 0x00, 0x00, 0x00};
        assertEquals(11, BotoModbusUtil.expectedRequestFrameLength(multi));

        assertEquals(0, BotoModbusUtil.expectedRequestFrameLength(new byte[]{0x01, 0x55}));
    }
}
