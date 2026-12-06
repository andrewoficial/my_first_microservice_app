package parsers.com.fnirsi;

import org.example.protocols.fnirsi.FnirsiDps150CommandRegistry;
import org.example.services.pooling.answers.AnswerValues;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Тесты бинарного реестра FNIRSI DPS150: сборка команд (read/write/wakeUp),
 * разбор ответов float/byte/string/power/dump и склейки фонового опроса.
 * Формат кадра: F0 A1 type len data... CS, CS = сумма байтов [2..len) mod 256.
 */
public class FnirsiDps150CommandRegistryTest {

    private FnirsiDps150CommandRegistry registry;

    @BeforeEach
    public void setUp() {
        registry = new FnirsiDps150CommandRegistry();
    }

    private byte[] resp(byte type, byte[] data) {
        byte[] out = new byte[5 + data.length];
        out[0] = (byte) 0xF0;
        out[1] = (byte) 0xA1;
        out[2] = type;
        out[3] = (byte) data.length;
        System.arraycopy(data, 0, out, 4, data.length);
        out[out.length - 1] = registry.calculateChecksum(out);
        return out;
    }

    private byte[] leFloat(float value) {
        return ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putFloat(value).array();
    }

    private byte[] leFloat3(float v1, float v2, float v3) {
        return ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN)
                .putFloat(v1).putFloat(v2).putFloat(v3).array();
    }

    // ------------------------------------------------------------------
    // Реестр и сборка команд
    // ------------------------------------------------------------------

    @Test
    @DisplayName("Реестр содержит все get/set/wakeUp/backgroundPolling команды")
    public void registryContainsCommands() {
        String[] commands = {"getModel", "getSwVersion", "getHwVersion", "getVin", "getLimitVout",
                "getLimitCurrent", "getPower", "getTemp", "getOutput", "getBrightness", "getDump",
                "setVout", "setIout", "setOutput", "setBrightness", "wakeUp", "backgroundPolling"};
        for (String name : commands) {
            assertTrue(registry.getCommandList().isKnownCommand(name), name);
        }
        assertFalse(registry.getCommandList().isKnownCommand("bogus"));
    }

    @Test
    @DisplayName("buildReadCommand: F1 A1 type 01 00 CS")
    public void buildReadCommandFrame() {
        byte[] frame = registry.buildReadCommand(FnirsiDps150CommandRegistry.TYPE_DEV_MODEL);

        assertEquals(6, frame.length);
        assertEquals((byte) 0xF1, frame[0]);
        assertEquals((byte) 0xA1, frame[1]);
        assertEquals(FnirsiDps150CommandRegistry.TYPE_DEV_MODEL, frame[2]);
        assertEquals(1, frame[3]);
        assertEquals(0, frame[4]);
        // CS = сумма байтов [2..len) mod 256: TYPE + len + data
        int cs = ((0xDE & 0xFF) + 0x01 + 0x00) % 256;
        assertEquals((byte) cs, frame[frame.length - 1]);
    }

    @Test
    @DisplayName("setOutput.build(1): F1 B1 DB 01 01 CS")
    public void buildSetOutputCommand() {
        byte[] frame = registry.getCommandList().getCommand("setOutput")
                .build(Collections.singletonMap("value", 1));

        assertEquals(6, frame.length);
        assertEquals((byte) 0xB1, frame[1]);
        assertEquals(FnirsiDps150CommandRegistry.TYPE_DEV_OUTPUT, frame[2]);
        assertEquals(1, frame[3]);
        assertEquals(1, frame[4]);
    }

    @Test
    @DisplayName("setBrightness.build(20) за границей 0..14 — IllegalArgumentException")
    public void buildSetBrightnessRejectsOutOfRange() {
        Map<String, Object> args = new HashMap<>();
        args.put("value", 20);

        assertThrows(IllegalArgumentException.class,
                () -> registry.getCommandList().getCommand("setBrightness").build(args));
    }

    @Test
    @DisplayName("setVout.build(5.5): напряжение кодируется little-endian float")
    public void buildSetVoutEncodesFloat() {
        byte[] frame = registry.getCommandList().getCommand("setVout")
                .build(Collections.singletonMap("value", 5.5f));

        assertEquals(9, frame.length);
        assertEquals(FnirsiDps150CommandRegistry.TYPE_DEV_VOUT, frame[2]);
        assertEquals(4, frame[3]);
        assertArrayEquals(leFloat(5.5f), new byte[]{frame[4], frame[5], frame[6], frame[7]});
    }

    @Test
    @DisplayName("wakeUp.build(): SPECIAL_SET 0x00, значение по умолчанию 1")
    public void buildWakeUpCommand() {
        byte[] frame = registry.getCommandList().getCommand("wakeUp").build(new HashMap<>());

        assertEquals(6, frame.length);
        assertEquals((byte) 0xC1, frame[1]);
        assertEquals(FnirsiDps150CommandRegistry.TYPE_WAKE_SET, frame[2]);
        assertEquals(1, frame[4]);
    }

    // ------------------------------------------------------------------
    // float-ответы (getVin / getLimitVout / getLimitCurrent / getTemp)
    // ------------------------------------------------------------------

    @Test
    @DisplayName("getVin: валидный кадр — little-endian float")
    public void parseFloatValid() {
        AnswerValues av = registry.getCommandList().getCommand("getVin")
                .parse(resp(FnirsiDps150CommandRegistry.TYPE_DEV_VIN, leFloat(12.5f)));

        assertNotNull(av);
        assertEquals(12.5f, av.getValues()[0]);
        assertEquals("value", av.getUnits()[0]);
    }

    @Test
    @DisplayName("float: неверная длина кадра — null")
    public void parseFloatWrongFrameLength() {
        byte[] frame = resp(FnirsiDps150CommandRegistry.TYPE_DEV_VIN, leFloat(12.5f));
        byte[] shortFrame = new byte[8];
        System.arraycopy(frame, 0, shortFrame, 0, 8);

        assertNull(registry.getCommandList().getCommand("getVin").parse(shortFrame));
    }

    @Test
    @DisplayName("float: битовый заголовок — null")
    public void parseFloatBadHeader() {
        byte[] frame = resp(FnirsiDps150CommandRegistry.TYPE_DEV_VIN, leFloat(12.5f));
        frame[1] = (byte) 0xB1;

        assertNull(registry.getCommandList().getCommand("getVin").parse(frame));
    }

    @Test
    @DisplayName("float: битовая контрольная сумма — null")
    public void parseFloatBadChecksum() {
        byte[] frame = resp(FnirsiDps150CommandRegistry.TYPE_DEV_VIN, leFloat(12.5f));
        frame[frame.length - 1] ^= 0x55;

        assertNull(registry.getCommandList().getCommand("getVin").parse(frame));
    }

    @Test
    @DisplayName("float: поле длины данных != 4 — null")
    public void parseFloatWrongDataLengthField() {
        byte[] frame = resp(FnirsiDps150CommandRegistry.TYPE_DEV_VIN, new byte[]{1, 2});

        assertNull(registry.getCommandList().getCommand("getVin").parse(frame));
    }

    // ------------------------------------------------------------------
    // byte-ответы (getOutput / getBrightness)
    // ------------------------------------------------------------------

    @Test
    @DisplayName("getOutput: валидный кадр — байт статуса")
    public void parseByteValid() {
        AnswerValues av = registry.getCommandList().getCommand("getOutput")
                .parse(resp(FnirsiDps150CommandRegistry.TYPE_DEV_OUTPUT, new byte[]{1}));

        assertNotNull(av);
        assertEquals(1.0, av.getValues()[0]);
        assertEquals("status", av.getUnits()[0]);
    }

    @Test
    @DisplayName("byte: поле длины данных != 1 — null")
    public void parseByteWrongDataLength() {
        assertNull(registry.getCommandList().getCommand("getOutput")
                .parse(resp(FnirsiDps150CommandRegistry.TYPE_DEV_OUTPUT, new byte[]{1, 2})));
    }

    // ------------------------------------------------------------------
    // power / string / dump
    // ------------------------------------------------------------------

    @Test
    @DisplayName("getPower: 12 байт данных = 3 float (V, A, W)")
    public void parsePowerValid() {
        AnswerValues av = registry.getCommandList().getCommand("getPower")
                .parse(resp(FnirsiDps150CommandRegistry.TYPE_POWER, leFloat3(5.25f, 1.25f, 6.5625f)));

        assertNotNull(av);
        assertEquals(3, av.getCounter());
        assertEquals(5.25f, av.getValues()[0]);
        assertEquals(1.25f, av.getValues()[1]);
        assertEquals(6.5625f, av.getValues()[2]);
    }

    @Test
    @DisplayName("getPower: поле длины данных != 12 — null")
    public void parsePowerWrongDataLength() {
        assertNull(registry.getCommandList().getCommand("getPower")
                .parse(resp(FnirsiDps150CommandRegistry.TYPE_POWER, leFloat(5.25f))));
    }

    @Test
    @DisplayName("getModel: строка возвращается как единица измерения, число извлекается")
    public void parseStringValid() {
        AnswerValues av = registry.getCommandList().getCommand("getModel")
                .parse(resp(FnirsiDps150CommandRegistry.TYPE_DEV_MODEL, "DPS-150".getBytes()));

        assertNotNull(av);
        assertEquals(150.0, av.getValues()[0]);
        assertEquals("DPS-150", av.getUnits()[0]);
    }

    @Test
    @DisplayName("getDump: 144-байтный кадр — hex-дамп в единице измерения, значение -1 (баг №2 исправлен)")
    public void parseDumpValid() {
        byte[] frame = resp(FnirsiDps150CommandRegistry.TYPE_DUMP, new byte[139]);

        assertEquals(144, frame.length);

        // 2026-12-01: length теперь маскируется (& 0xFF) — раньше знаковый байт -113
        // давал отрицательный индекс и дамп падал с IllegalArgumentException (баг №2)
        AnswerValues av = registry.getCommandList().getCommand("getDump").parse(frame);

        assertNotNull(av);
        assertEquals(-1.0, av.getValues()[0]);
        // hex-строка: 139 байт по "XX " минус последний разделитель
        assertEquals(139 * 3 - 1, av.getUnits()[0].length());
    }

    // ------------------------------------------------------------------
    // Фоновый опрос: склейка из 5 кадров
    // ------------------------------------------------------------------

    @Test
    @DisplayName("backgroundPolling: 5 кадров подряд — 7 значений в фиксированном порядке")
    public void parseBackgroundConcatenated() {
        byte[] frame = new byte[53];
        int pos = 0;
        for (byte[] part : new byte[][]{
                resp(FnirsiDps150CommandRegistry.TYPE_POWER, leFloat3(5.25f, 1.25f, 6.5625f)),
                resp(FnirsiDps150CommandRegistry.TYPE_DEV_VIN, leFloat(12.5f)),
                resp(FnirsiDps150CommandRegistry.TYPE_VOUT_LIMIT, leFloat(5.0f)),
                resp(FnirsiDps150CommandRegistry.TYPE_IOUT_LIMIT, leFloat(1.5f)),
                resp(FnirsiDps150CommandRegistry.TYPE_TEMP, leFloat(24.5f))}) {
            System.arraycopy(part, 0, frame, pos, part.length);
            pos += part.length;
        }
        assertEquals(53, frame.length);

        AnswerValues av = registry.getCommandList().getCommand("backgroundPolling").parse(frame);

        assertNotNull(av);
        assertEquals(7, av.getCounter());
        assertArrayEquals(new double[]{5.25f, 1.25f, 6.5625f, 12.5f, 5.0f, 1.5f, 24.5f}, av.getValues());
        assertEquals("Input (V)", av.getUnits()[3]);
        assertEquals("C deg", av.getUnits()[6]);
    }

    @Test
    @DisplayName("backgroundPolling: неизвестный тип кадра — null")
    public void parseBackgroundUnknownType() {
        assertNull(registry.getCommandList().getCommand("backgroundPolling")
                .parse(resp((byte) 0x99, leFloat(1.0f))));
    }

    @Test
    @DisplayName("backgroundPolling: обрезанный хвост кадра — null")
    public void parseBackgroundTruncated() {
        byte[] frame = new byte[3];

        assertNull(registry.getCommandList().getCommand("backgroundPolling").parse(frame));
    }
}
