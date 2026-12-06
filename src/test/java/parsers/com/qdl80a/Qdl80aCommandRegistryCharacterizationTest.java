package parsers.com.qdl80a;

import org.example.protocols.command.SingleCommand;
import org.example.protocols.qdl80a.Qdl80aCommandRegistry;
import org.example.protocols.qdl80a.Qdl80aDevice;
import org.example.services.pooling.answers.AnswerValues;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Characterization реестра QDL80A (Modbus RTU). Production-код не меняется:
 * фиксируются текущие кадры, CRC, парсеры и валидаторы аргументов.
 */
class Qdl80aCommandRegistryCharacterizationTest {

    private Qdl80aCommandRegistry registry;

    @BeforeEach
    void setUp() {
        registry = new Qdl80aCommandRegistry();
    }

    private SingleCommand cmd(String name) {
        SingleCommand command = registry.getCommandList().getCommand(name);
        assertNotNull(command, name);
        return command;
    }

    private static byte[] bytes(String hex) {
        String[] parts = hex.trim().split("\\s+");
        byte[] out = new byte[parts.length];
        for (int i = 0; i < parts.length; i++) {
            out[i] = (byte) Integer.parseInt(parts[i], 16);
        }
        return out;
    }

    @Test
    @DisplayName("Реестр содержит 12 команд и ожидаемые длины ответов")
    void registryContainsCommands() {
        String[] names = {
                "readMeasurement", "readFloatMeasurement", "readAddress", "writeAddress",
                "readBaudRate", "writeBaudRate", "readUnit", "writeUnit",
                "readDecimalPoints", "writeZeroOffset", "saveParameters", "restoreFactory"
        };
        for (String name : names) {
            assertTrue(registry.getCommandList().isKnownCommand(name), name);
            assertNotNull(cmd(name), name);
        }
        assertFalse(registry.getCommandList().isKnownCommand("bogus"));
        assertNull(registry.getCommandList().getCommand("bogus"));
        assertEquals(12, registry.getCommandList().getCommandPool().size());

        assertEquals(7, registry.getCommandList().getExpectedBytes("readMeasurement"));
        assertEquals(9, registry.getCommandList().getExpectedBytes("readFloatMeasurement"));
        assertEquals(8, registry.getCommandList().getExpectedBytes("writeAddress"));
        assertEquals(500000, registry.getCommandList().getExpectedBytes("bogus"));
    }

    @Test
    @DisplayName("buildReadRequest: 01 03 00 04 00 01, CRC младшим байтом вперёд")
    void buildReadRequestFrame() {
        assertArrayEquals(bytes("01 03 00 04 00 01 C5 CB"),
                registry.buildReadRequest((byte) 0x01, (byte) 0x03, (short) 0x0004, (short) 1));
    }

    @Test
    @DisplayName("buildWriteSingleRegisterRequest: 01 06 00 00 00 11")
    void buildWriteRequestFrame() {
        assertArrayEquals(bytes("01 06 00 00 00 11 49 C6"),
                registry.buildWriteSingleRegisterRequest((byte) 0x01, (short) 0x0000, (short) 0x0011));
    }

    @Test
    @DisplayName("CRC: валидный кадр принимается, битовая ошибка и короткий кадр — нет")
    void crcValidation() {
        byte[] frame = bytes("01 03 00 04 00 01 C5 CB");
        assertEquals((short) 0xCBC5, Qdl80aCommandRegistry.calculateCRC(Arrays.copyOf(frame, 6)));
        assertTrue(Qdl80aCommandRegistry.validateCRC(frame));

        byte[] corrupted = frame.clone();
        corrupted[corrupted.length - 1] ^= 0x01;
        assertFalse(Qdl80aCommandRegistry.validateCRC(corrupted));
        assertFalse(Qdl80aCommandRegistry.validateCRC(bytes("01 03")));
    }

    @Test
    @DisplayName("parseReadResponse: один регистр — знаковое целое")
    void parseReadResponseSingleRegister() {
        AnswerValues values = registry.parseReadResponse(bytes("01 03 02 01 3B F8 07"), 1,
                "Измеренное значение (целое)");

        assertNotNull(values);
        assertEquals(315.0, values.getValues()[0]);
        assertEquals("Измеренное значение (целое)", values.getUnits()[0]);
    }

    @Test
    @DisplayName("parseReadResponse: два регистра с 'Float' в имени — IEEE754")
    void parseReadResponseFloat() {
        AnswerValues values = registry.parseReadResponse(bytes("01 03 04 41 BE 00 00 8E 2B"), 2, "FloatValue");

        assertNotNull(values);
        assertEquals(23.75, values.getValues()[0], 0.0001);
        assertEquals("FloatValue", values.getUnits()[0]);
    }

    @Test
    @DisplayName("parseReadResponse: два регистра без 'Float' — младшее слово как short (0.0)")
    void parseReadResponseTwoRegistersWithoutFloatName() {
        AnswerValues values = registry.parseReadResponse(bytes("01 03 04 41 BE 00 00 8E 2B"), 2,
                "Измеренное значение (float)");

        assertNotNull(values);
        assertEquals(0.0, values.getValues()[0]);
    }

    @Test
    @DisplayName("parseReadResponse: Modbus-исключение даёт -1 и текст с кодом")
    void parseReadResponseModbusException() {
        AnswerValues values = registry.parseReadResponse(bytes("01 83 02 C0 F1"), 1, "value");

        assertNotNull(values);
        assertEquals(-1.0, values.getValues()[0]);
        assertEquals("Ошибка Modbus, код 2", values.getUnits()[0]);
    }

    @Test
    @DisplayName("parseReadResponse: битая CRC / короткий ответ / несовпадение byteCount → null")
    void parseReadResponseInvalidFrames() {
        byte[] badCrc = bytes("01 03 02 01 3B F8 07");
        badCrc[badCrc.length - 1] ^= 0x01;
        assertNull(registry.parseReadResponse(badCrc, 1, "value"));
        assertNull(registry.parseReadResponse(bytes("01 03 02 A1 31"), 1, "value"));
        assertNull(registry.parseReadResponse(bytes("01 03 04 00 01 99 85"), 1, "value"));
    }

    @Test
    @DisplayName("Команды записи строят кадры по аргументам, по умолчанию — из baseBody")
    void writeCommandBuilders() {
        assertArrayEquals(bytes("01 06 00 00 00 01 48 0A"), cmd("writeAddress").build(Map.of()));
        assertArrayEquals(bytes("01 06 00 00 00 11 49 C6"),
                cmd("writeAddress").build(Map.of("address", 0x11)));
        assertArrayEquals(bytes("01 06 00 01 00 03 98 0B"),
                cmd("writeBaudRate").build(Map.of("baudCode", 3)));
        assertArrayEquals(bytes("01 06 00 02 03 E7 68 B0"),
                cmd("writeUnit").build(Map.of("unitCode", 999)),
                "unitCode валидируется только как Number");
    }

    @Test
    @DisplayName("writeAddress/writeBaudRate/writeZeroOffset отклоняют аргументы вне диапазона")
    void writeCommandArgumentValidation() {
        assertThrows(IllegalArgumentException.class,
                () -> cmd("writeAddress").build(Map.of("address", 0)));
        assertThrows(IllegalArgumentException.class,
                () -> cmd("writeAddress").build(Map.of("address", 248)));
        assertThrows(IllegalArgumentException.class,
                () -> cmd("writeBaudRate").build(Map.of("baudCode", 6)));
        assertThrows(IllegalArgumentException.class,
                () -> cmd("writeZeroOffset").build(Map.of("offset", 32768)));
        assertThrows(IllegalArgumentException.class,
                () -> cmd("writeZeroOffset").build(Map.of("offset", -32769)));
    }

    @Test
    @DisplayName("parseWriteResponse через команду: успех, исключение и битая CRC")
    void parseWriteResponseViaCommands() {
        AnswerValues ok = cmd("writeAddress").parse(bytes("01 06 00 00 00 11 49 C6"));
        assertEquals(1.0, ok.getValues()[0]);
        assertEquals("Запись выполнена успешно", ok.getUnits()[0]);

        AnswerValues error = cmd("saveParameters").parse(bytes("01 86 02 C3 A1"));
        assertEquals(-1.0, error.getValues()[0]);
        assertEquals("Ошибка записи, код 2", error.getUnits()[0]);

        assertNull(cmd("writeUnit").parse(bytes("01 06 00 02 03 E7 68 B1")));
    }

    @Test
    @DisplayName("saveParameters/restoreFactory: фиксированные регистры H:F и H:10")
    void saveAndRestoreBodies() {
        assertArrayEquals(bytes("01 06 00 0F 00 00 B9 C9"), cmd("saveParameters").getBaseBody());
        assertArrayEquals(bytes("01 06 00 10 00 01 49 CF"), cmd("restoreFactory").getBaseBody());
        assertArrayEquals(cmd("saveParameters").getBaseBody(), cmd("saveParameters").build(Map.of()));
    }

    @Test
    @DisplayName("Qdl80aDevice: RAW-префикс однозначно выбирает команду и парсит ответ")
    void deviceParsesAnswerByRawCommandPrefix() {
        Qdl80aDevice device = new Qdl80aDevice();
        device.setCmdToSend("readMeasurement");
        assertEquals(7, device.getExpectedBytes());

        byte[] request = device.getBytesToSend().get(0);
        assertArrayEquals(bytes("01 03 00 04 00 01 C5 CB"), request);

        device.setRawCommand(request);
        device.setLastAnswer(bytes("01 03 02 01 3B F8 07"));
        device.parseData();

        assertTrue(device.hasAnswer());
        assertTrue(device.hasValue());
        assertEquals(315.0, device.getValues().getValues()[0]);
        assertEquals("315.0\t", device.getAnswer());
        assertFalse(device.hasAnswer(), "getAnswer сбрасывает накопленный ответ");
    }
}
