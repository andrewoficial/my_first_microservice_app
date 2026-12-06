package parsers.com.owon;

import org.example.protocols.command.SingleCommand;
import org.example.protocols.owon.OwonSpe3051CommandRegistry;
import org.example.services.pooling.answers.AnswerValues;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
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
 * Characterization реестра OWON SPE3051 (SCPI/ASCII). Production-код не меняется:
 * фиксируются состав команд, форматы запросов и текущие странности парсеров.
 */
class OwonSpe3051RegistryCharacterizationTest {

    private OwonSpe3051CommandRegistry registry;

    @BeforeEach
    void setUp() {
        registry = new OwonSpe3051CommandRegistry();
    }

    private SingleCommand cmd(String name) {
        SingleCommand command = registry.getCommandList().getCommand(name);
        assertNotNull(command, name);
        return command;
    }

    private static byte[] ascii(String text) {
        return text.getBytes(StandardCharsets.US_ASCII);
    }

    private AnswerValues parse(String name, String response) {
        return cmd(name).parse(ascii(response));
    }

    private static String built(SingleCommand command, Map<String, Object> args) {
        return new String(command.build(args), StandardCharsets.US_ASCII);
    }

    @Test
    @DisplayName("Реестр содержит 15 SCPI-команд, ожидаемые длины ответа и не знает лишних")
    void registryContainsCommands() {
        String[] names = {
                "*IDN?", "*RST", "MEAS:VOLT?", "MEAS:CURR?", "MEAS:POW?",
                "OUTPut?", "OUTPut", "VOLT?", "VOLT", "CURR?", "CURR",
                "VOLT:LIM?", "VOLT:LIM", "CURR:LIM?", "CURR:LIM"
        };
        for (String name : names) {
            assertTrue(registry.getCommandList().isKnownCommand(name), name);
            assertNotNull(cmd(name), name);
        }
        assertEquals(15, registry.getCommandList().getCommandPool().size());
        assertNull(registry.getCommandList().getCommand("bogus"));
        assertFalse(registry.getCommandList().isKnownCommand("bogus"));

        assertEquals(64, cmd("*IDN?").getExpectedBytes());
        assertEquals(1, cmd("*RST").getExpectedBytes());
        assertEquals(16, cmd("MEAS:VOLT?").getExpectedBytes());
        assertEquals(500000, registry.getCommandList().getExpectedBytes("bogus"));
    }

    @Test
    @DisplayName("*IDN?: все поля идут в units со значением 0")
    void parseIdentity() {
        AnswerValues values = parse("*IDN?", "OWON,SPE3051,S123456,FV:1.02.03\r\n");

        assertEquals(4, values.getValues().length);
        assertArrayEquals(new double[]{0, 0, 0, 0}, values.getValues());
        assertEquals("OWON", values.getUnits()[0]);
        assertEquals("SPE3051", values.getUnits()[1]);
        assertEquals("S123456", values.getUnits()[2]);
        assertEquals("FV:1.02.03", values.getUnits()[3]);
    }

    @Test
    @DisplayName("*IDN?: пустой ответ → null; одиночное поле выживает")
    void parseIdentityEmptyAndSingleField() {
        assertNull(parse("*IDN?", ""));
        assertNull(cmd("*IDN?").parse(null));

        AnswerValues single = parse("*IDN?", "OWON");
        assertEquals(1, single.getValues().length);
        assertEquals("OWON", single.getUnits()[0]);
    }

    @Test
    @DisplayName("Izmereniya i ustavki: число, запятая как разделитель, пробелы по краям")
    void parseNumericValues() {
        assertEquals(12.345, parse("MEAS:VOLT?", " 12.345\r\n").getValues()[0]);
        assertEquals("V", parse("MEAS:VOLT?", "12.345").getUnits()[0]);
        assertEquals("A", parse("MEAS:CURR?", "1.5").getUnits()[0]);
        assertEquals("W", parse("MEAS:POW?", "3.75").getUnits()[0]);
        assertEquals(12.5, parse("VOLT?", "12,5").getValues()[0]);
        assertEquals("A", parse("CURR:LIM?", "4").getUnits()[0]);
        assertEquals("V", parse("VOLT:LIM?", "25").getUnits()[0]);
    }

    @Test
    @DisplayName("Числовые парсеры: пустой/нечисловой ответ даёт null")
    void parseNumericInvalid() {
        assertNull(parse("MEAS:VOLT?", ""));
        assertNull(cmd("MEAS:VOLT?").parse(null));
        assertNull(parse("MEAS:VOLT?", "12.345 V\r\n"), "юнит в ответе не отрезается");
        assertNull(parse("CURR?", "ERR"));
    }

    @Test
    @DisplayName("OUTPut?: 1/ON/2.5 → 1, 0/OFF → 0; мусор и пустота → null")
    void parseBoolVariants() {
        for (String on : new String[]{"1", "ON", "on", "2.5", "-3"}) {
            AnswerValues value = parse("OUTPut?", on);
            assertNotNull(value, on);
            assertEquals(1.0, value.getValues()[0], on);
            assertEquals("bool", value.getUnits()[0]);
        }
        for (String off : new String[]{"0", "OFF", "off", "0.0"}) {
            assertEquals(0.0, parse("OUTPut?", off).getValues()[0], off);
        }
        assertNull(parse("OUTPut?", "maybe"));
        assertNull(parse("OUTPut?", ""));
    }

    @Test
    @DisplayName("OUTPut: билдер и валидатор принимают Boolean/Number/String (баг №16 исправлен)")
    void buildOutputCommand() {
        assertEquals("OUTPut ON", built(cmd("OUTPut"), Map.of("value", "ON")));
        assertEquals("OUTPut ON", built(cmd("OUTPut"), Map.of("value", "on")));
        assertEquals("OUTPut ON", built(cmd("OUTPut"), Map.of("value", "1")));
        assertEquals("OUTPut OFF", built(cmd("OUTPut"), Map.of("value", "OFF")));
        assertEquals("OUTPut OFF", built(cmd("OUTPut"), Map.of("value", "0")));
        assertEquals("OUTPut ON", built(cmd("OUTPut"), Map.of("value", true)));
        assertEquals("OUTPut OFF", built(cmd("OUTPut"), Map.of("value", false)));
        assertEquals("OUTPut ON", built(cmd("OUTPut"), Map.of("value", 7)));
        assertEquals("OUTPut OFF", built(cmd("OUTPut"), Map.of("value", 0)));
        assertEquals("OUTPut ON", built(cmd("OUTPut"), Map.of("value", "TRUE")));
        assertEquals("OUTPut ON", built(cmd("OUTPut"), Map.of("value", " on ")));
        assertEquals("OUTPut OFF", built(cmd("OUTPut"), Collections.emptyMap()));

        assertThrows(IllegalArgumentException.class,
                () -> cmd("OUTPut").build(Map.of("value", "maybe")));
    }

    @Test
    @DisplayName("Уставки: формат с двумя знаками; Number и строка с запятой (баг №16 исправлен)")
    void buildFloatSetters() {
        assertEquals("VOLT 5.00", built(cmd("VOLT"), Map.of("value", 5)));
        assertEquals("VOLT 24.00", built(cmd("VOLT"), Map.of("value", 24.0)));
        assertEquals("VOLT 12.50", built(cmd("VOLT"), Map.of("value", "12,5")));
        assertEquals("CURR 1.25", built(cmd("CURR"), Map.of("value", "1,25")));
        assertEquals("VOLT 0.00", built(cmd("VOLT"), Collections.emptyMap()),
                "без аргумента берётся минимум, а не default из ArgumentDescriptor");
        assertEquals("CURR 1.25", built(cmd("CURR"), Map.of("value", 1.25)));
        assertEquals("VOLT:LIM 23.50", built(cmd("VOLT:LIM"), Map.of("value", 23.5)));
        assertEquals("CURR:LIM 5.00", built(cmd("CURR:LIM"), Map.of("value", 5.0)));
    }

    @Test
    @DisplayName("Уставки: валидатор отклоняет отрицательные и значения выше предела")
    void floatSetterValidation() {
        for (String name : new String[]{"VOLT", "VOLT:LIM"}) {
            assertThrows(IllegalArgumentException.class,
                    () -> cmd(name).build(Map.of("value", -0.1)), name);
            assertThrows(IllegalArgumentException.class,
                    () -> cmd(name).build(Map.of("value", 24.01)), name);
        }
        for (String name : new String[]{"CURR", "CURR:LIM"}) {
            assertThrows(IllegalArgumentException.class,
                    () -> cmd(name).build(Map.of("value", -1)), name);
            assertThrows(IllegalArgumentException.class,
                    () -> cmd(name).build(Map.of("value", 5.1)), name);
        }
        assertThrows(IllegalArgumentException.class,
                () -> cmd("VOLT").build(Map.of("value", "abc")));
        assertThrows(IllegalArgumentException.class,
                () -> cmd("VOLT").build(Map.of("value", "24,01")));
    }

    @Test
    @DisplayName("*RST: baseBody и build — '*RST', парсер всегда null")
    void resetCommand() {
        SingleCommand reset = cmd("*RST");
        assertArrayEquals(ascii("*RST"), reset.getBaseBody());
        assertArrayEquals(ascii("*RST"), reset.build(Collections.emptyMap()));
        assertNull(reset.parse(ascii("OK")));
    }

    @Test
    @DisplayName("Команды с аргументами: базовое тело с пробелом, парсер ответа и тип ASCII")
    void commandMetadata() {
        for (String name : new String[]{"OUTPut", "VOLT", "CURR", "VOLT:LIM", "CURR:LIM"}) {
            SingleCommand command = cmd(name);
            assertEquals(1, command.getArguments().size(), name);
            assertEquals("value", command.getArguments().get(0).getName(), name);
            assertTrue(new String(command.getBaseBody(), StandardCharsets.US_ASCII).endsWith(" "), name);
            assertEquals(16, command.getExpectedBytes(), name);
            assertEquals(org.example.protocols.command.CommandType.ASCII, command.getType(), name);
        }
        assertEquals(Object.class, cmd("VOLT").getArguments().get(0).getType());
        assertEquals(Object.class, cmd("OUTPut").getArguments().get(0).getType());
    }
}
