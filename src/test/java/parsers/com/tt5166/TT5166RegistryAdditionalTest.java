package parsers.com.tt5166;

import org.example.protocols.command.SingleCommand;
import org.example.protocols.tt5166.TT5166CommandRegistry;
import org.example.services.pooling.answers.AnswerValues;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Дополнительные characterization-тесты реестра TT5166: состав команд, готовые кадры
 * и параметры уставок. Не дублирует TT5166CommandRegistryTest (там парсеры и CRC).
 */
class TT5166RegistryAdditionalTest {

    private final TestPacketFactory factory = new TestPacketFactory();
    private TT5166CommandRegistry registry;

    @BeforeEach
    void setUp() {
        registry = new TT5166CommandRegistry();
    }

    private SingleCommand cmd(String name) {
        SingleCommand command = registry.getCommandList().getCommand(name);
        assertNotNull(command, name);
        return command;
    }

    @Test
    @DisplayName("Реестр содержит 11 бинарных команд с фиксированными длинами ответов")
    void registryContainsCommands() {
        String[] names = {
                "getData", "getFault", "start", "stop", "setConstTemp", "setConstHum",
                "getState", "getProgramTime", "getAdditionalChannels",
                "setTempGradient", "setHumGradient"
        };
        int[] lengths = {17, 7, 8, 8, 8, 8, 9, 11, 11, 8, 8};
        for (int i = 0; i < names.length; i++) {
            assertTrue(registry.getCommandList().isKnownCommand(names[i]), names[i]);
            assertEquals(lengths[i], cmd(names[i]).getExpectedBytes(), names[i]);
            assertEquals(org.example.protocols.command.CommandType.BINARY, cmd(names[i]).getType(), names[i]);
        }
        assertEquals(11, registry.getCommandList().getCommandPool().size());
        assertNull(registry.getCommandList().getCommand("bogus"));
    }

    @Test
    @DisplayName("Базовые кадры команд: адрес 1, функция 03/05/06 и нужные регистры")
    void commandBaseFrames() {
        assertArrayEquals(registry.buildReadRegisters((byte) 1, 0x0000, 6), cmd("getData").getBaseBody());
        assertArrayEquals(registry.buildReadRegisters((byte) 1, 0x001B, 1), cmd("getFault").getBaseBody());
        assertArrayEquals(registry.buildForceCoil((byte) 1, 0x0000, true), cmd("start").getBaseBody());
        assertArrayEquals(registry.buildForceCoil((byte) 1, 0x0001, true), cmd("stop").getBaseBody());
        assertArrayEquals(registry.buildReadRegisters((byte) 1, 0x0018, 2), cmd("getState").getBaseBody());
        assertArrayEquals(registry.buildReadRegisters((byte) 1, 0x0006, 3), cmd("getProgramTime").getBaseBody());
        assertArrayEquals(registry.buildReadRegisters((byte) 1, 0x0024, 3), cmd("getAdditionalChannels").getBaseBody());
        assertArrayEquals(registry.buildWriteRegister((byte) 1, 0x0026, (short) 0), cmd("setConstTemp").getBaseBody());
        assertArrayEquals(registry.buildWriteRegister((byte) 1, 0x0027, (short) 0), cmd("setConstHum").getBaseBody());
        assertArrayEquals(registry.buildWriteRegister((byte) 1, 0x0064, (short) 0), cmd("setTempGradient").getBaseBody());
        assertArrayEquals(registry.buildWriteRegister((byte) 1, 0x0065, (short) 0), cmd("setHumGradient").getBaseBody());
    }

    @Test
    @DisplayName("Команды без аргументов игнорируют переданные Java-аргументы")
    void noArgCommandsIgnoreArguments() {
        for (String name : new String[]{"getData", "getFault", "start", "stop", "getState",
                "getProgramTime", "getAdditionalChannels"}) {
            assertArrayEquals(cmd(name).getBaseBody(), cmd(name).build(Map.of("value", 42)), name);
        }
    }

    @Test
    @DisplayName("Уставки: Float умножается на 10 и пишется в Register; по умолчанию 0")
    void setterBuilders() {
        assertArrayEquals(registry.buildWriteRegister((byte) 1, 0x0026, (short) 255),
                cmd("setConstTemp").build(Map.of("value", 25.5f)));
        assertArrayEquals(registry.buildWriteRegister((byte) 1, 0x0027, (short) 600),
                cmd("setConstHum").build(Map.of("value", 60.0f)));
        assertArrayEquals(registry.buildWriteRegister((byte) 1, 0x0064, (short) 15),
                cmd("setTempGradient").build(Map.of("value", 1.5f)));
        assertArrayEquals(registry.buildWriteRegister((byte) 1, 0x0065, (short) -15),
                cmd("setHumGradient").build(Map.of("value", -1.5f)));
        assertArrayEquals(cmd("setConstTemp").getBaseBody(), cmd("setConstTemp").build(Collections.emptyMap()));
    }

    @Test
    @DisplayName("Уставки: Integer/Double/String приводятся; выход за short отклоняется (баг №17 исправлен)")
    void setterArgumentsAreCoercedAndGuarded() {
        SingleCommand setter = cmd("setConstTemp");
        assertEquals(1, setter.getArguments().size());
        assertEquals(Object.class, setter.getArguments().get(0).getType());
        assertTrue(setter.getArguments().get(0).validate(25));
        assertTrue(setter.getArguments().get(0).validate("25,5"));
        assertTrue(setter.getArguments().get(0).validate("25.5"));
        assertFalse(setter.getArguments().get(0).validate("abc"));
        assertFalse(setter.getArguments().get(0).validate(3276.8f));

        assertArrayEquals(registry.buildWriteRegister((byte) 1, 0x0026, (short) 250),
                setter.build(Map.of("value", 25)));
        assertArrayEquals(registry.buildWriteRegister((byte) 1, 0x0026, (short) 255),
                setter.build(Map.of("value", 25.5)));
        assertArrayEquals(registry.buildWriteRegister((byte) 1, 0x0026, (short) 255),
                setter.build(Map.of("value", "25,5")));

        assertThrows(IllegalArgumentException.class, () -> setter.build(Map.of("value", 3276.8f)));
        assertThrows(IllegalArgumentException.class, () -> setter.build(Map.of("value", "abc")));
    }

    @Test
    @DisplayName("getFault через команду: код 0, 1, 26, 85 и неизвестный 1000")
    void faultCodesViaCommand() {
        assertEquals("Ошибок нет", faultMessage(0));
        assertEquals("CM1 compressor overcurrent trip.", faultMessage(1));
        assertEquals("Humidity sensor error.", faultMessage(26));
        assertEquals("The heating rate is too slow", faultMessage(85));
        assertTrue(faultMessage(1000).contains("Unknown fault code"));
    }

    private String faultMessage(int code) {
        byte[] frame = factory.okFrame((byte) 1, (byte) 3,
                new byte[]{(byte) (code >> 8), (byte) code});
        AnswerValues values = cmd("getFault").parse(frame);
        assertEquals(code, values.getValues()[0]);
        return values.getUnits()[0];
    }

    @Test
    @DisplayName("getState через команду: и два, и четыре байта данных")
    void stateViaCommand() {
        AnswerValues twoRegisters = cmd("getState").parse(
                factory.okFrame((byte) 1, (byte) 3, new byte[]{0x00, 0x01, 0x00, 0x01}));
        assertEquals(2, twoRegisters.getValues().length);
        assertTrue(twoRegisters.getUnits()[0].contains("Running"));
        assertTrue(twoRegisters.getUnits()[1].contains("Program mode"));

        AnswerValues oneRegister = cmd("getState").parse(
                factory.okFrame((byte) 1, (byte) 3, new byte[]{0x00, 0x02}));
        assertEquals(2, oneRegister.getValues().length, "массив всегда из 2 слотов");
        assertEquals(0.0, oneRegister.getValues()[1]);
        assertNull(oneRegister.getUnits()[1]);
    }

    @Test
    @DisplayName("getProgramTime/getAdditionalChannels вызываются через реестр (приватные парсеры)")
    void privateParsersViaCommands() {
        AnswerValues time = cmd("getProgramTime").parse(
                factory.okFrame((byte) 1, (byte) 3, new byte[]{0x00, 0x0A, 0, 0, 0x00, 0x2D}));
        assertEquals(10.0, time.getValues()[0]);
        assertEquals(45.0, time.getValues()[1]);

        AnswerValues channels = cmd("getAdditionalChannels").parse(
                factory.okFrame((byte) 1, (byte) 3,
                        new byte[]{0x01, 0x2C, 0x00, (byte) 0xC8, 0x00, (byte) 0xFA}));
        assertEquals(30.0, channels.getValues()[0]);
        assertEquals(20.0, channels.getValues()[1]);
        assertEquals(25.0, channels.getValues()[2]);
    }

    @Test
    @DisplayName("start/stop: ack и исключение разбираются одной командой parseAckResponse")
    void ackViaStartStopCommands() {
        byte[] ack = factory.okFrame((byte) 1, (byte) 5,
                new byte[]{0x00, 0x00, (byte) 0xFF, 0x00});
        assertEquals(1.0, cmd("start").parse(ack).getValues()[0]);

        // Modbus exception: [addr][func|0x80][code][crcLo][crcHi] — CRC только по первым 3 байтам
        byte[] exception = new byte[]{0x01, (byte) 0x85, 0x02, 0, 0};
        int crc = registry.calculateModbusCRC(exception, 0, 3);
        exception[3] = (byte) (crc & 0xFF);
        exception[4] = (byte) (crc >> 8);
        AnswerValues error = cmd("stop").parse(exception);
        assertEquals(-1.0, error.getValues()[0]);
        assertTrue(error.getUnits()[0].contains("код 2"));
    }

    @Test
    @DisplayName("Неверный CRC у команды getFault даёт null, у start — -1 с текстом ошибки")
    void badCrcViaCommands() {
        assertNull(cmd("getFault").parse(factory.badCrcFrame((byte) 1, (byte) 3, new byte[]{0, 1})));

        AnswerValues error = cmd("start").parse(
                factory.badCrcFrame((byte) 1, (byte) 5, new byte[]{0, 0, (byte) 0xFF, 0}));
        assertEquals(-1.0, error.getValues()[0]);
        assertTrue(error.getUnits()[0].contains("CRC"));
    }
}
