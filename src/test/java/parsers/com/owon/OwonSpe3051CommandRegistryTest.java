package parsers.com.owon;

import org.example.device.protOwonSpe3051.OwonSpe3051CommandRegistry;
import org.example.device.command.SingleCommand;
import org.example.services.AnswerValues;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Характеризационные тесты реестра OWON SPE3051 (ASCII/SCPI, RS-232, 9600 8E1, CR).
 * Источник правды — текущее поведение кода (прибор уходит из рук).
 * SCPI-ответы: числа («1.000», с запятой или точкой), логика 1/0|ON/OFF,
 * *IDN? = OWON,<model>,<serial>,FV:X.XX.XX.
 */
public class OwonSpe3051CommandRegistryTest {

    private OwonSpe3051CommandRegistry registry;

    @BeforeEach
    public void setUp() {
        registry = new OwonSpe3051CommandRegistry();
    }

    private SingleCommand cmd(String name) {
        return registry.getCommandList().getCommand(name);
    }

    private static byte[] ascii(String s) {
        return s.getBytes(StandardCharsets.US_ASCII);
    }

    // ------------------------------------------------------------------
    // Реестр
    // ------------------------------------------------------------------

    @Test
    @DisplayName("Реестр содержит все 14 SCPI-команд")
    public void registryContainsCommands() {
        String[] commands = {"*IDN?", "*RST", "MEAS:VOLT?", "MEAS:CURR?", "MEAS:POW?",
                "OUTPut?", "OUTPut", "VOLT?", "VOLT", "CURR?", "CURR",
                "VOLT:LIM?", "VOLT:LIM", "CURR:LIM?", "CURR:LIM"};
        for (String name : commands) {
            assertTrue(registry.getCommandList().isKnownCommand(name), name);
        }
        assertFalse(registry.getCommandList().isKnownCommand("MEAS:RES?"));
        assertEquals(64, cmd("*IDN?").getExpectedBytes());
        assertEquals(16, cmd("MEAS:VOLT?").getExpectedBytes());
    }

    // ------------------------------------------------------------------
    // Числовые ответы (parseValue)
    // ------------------------------------------------------------------

    @Test
    @DisplayName("MEAS:VOLT?: '1.000' -> 1.0 V; точка и запятая эквивалентны")
    public void parseValueDotAndComma() {
        AnswerValues dot = cmd("MEAS:VOLT?").parse(ascii("1.000"));
        assertNotNull(dot);
        assertEquals(1.0, dot.getValues()[0]);
        assertEquals("V", dot.getUnits()[0]);

        AnswerValues comma = cmd("MEAS:VOLT?").parse(ascii("12,345"));
        assertNotNull(comma);
        assertEquals(12.345, comma.getValues()[0]);
    }

    @Test
    @DisplayName("MEAS:CURR?: пустой и мусорный ответ — null; пробелы обрезаются")
    public void parseValueEdgeCases() {
        assertNull(cmd("MEAS:CURR?").parse(ascii("")));
        assertNull(cmd("MEAS:CURR?").parse(ascii("   ")));
        assertNull(cmd("MEAS:CURR?").parse(ascii("abc")));
        assertNull(cmd("MEAS:CURR?").parse(new byte[0]));
        assertNull(cmd("MEAS:CURR?").parse(null));

        AnswerValues trimmed = cmd("MEAS:CURR?").parse(ascii("  2.5\r\n"));
        assertNotNull(trimmed);
        assertEquals(2.5, trimmed.getValues()[0]);
        assertEquals("A", trimmed.getUnits()[0]);
    }

    @Test
    @DisplayName("MEAS:POW?: число с единицей мощности W")
    public void parsePower() {
        AnswerValues av = cmd("MEAS:POW?").parse(ascii("0.25"));
        assertNotNull(av);
        assertEquals(0.25, av.getValues()[0]);
        assertEquals("W", av.getUnits()[0]);
    }

    // ------------------------------------------------------------------
    // Логические ответы (OUTPut?)
    // ------------------------------------------------------------------

    @Test
    @DisplayName("OUTPut?: 1/0/ON/OFF без регистра — 1.0/0.0 'bool'; числовой не-ноль -> 1")
    public void parseBoolVariants() {
        assertEquals(1.0, cmd("OUTPut?").parse(ascii("1")).getValues()[0]);
        assertEquals(0.0, cmd("OUTPut?").parse(ascii("0")).getValues()[0]);
        assertEquals(1.0, cmd("OUTPut?").parse(ascii("ON")).getValues()[0]);
        assertEquals(0.0, cmd("OUTPut?").parse(ascii("off")).getValues()[0]);
        assertEquals(1.0, cmd("OUTPut?").parse(ascii("On")).getValues()[0]);

        // любой ненулевой double -> 1
        assertEquals(1.0, cmd("OUTPut?").parse(ascii("2")).getValues()[0]);
        assertEquals(1.0, cmd("OUTPut?").parse(ascii("0.5")).getValues()[0]);
        assertEquals("bool", cmd("OUTPut?").parse(ascii("1")).getUnits()[0]);

        assertNull(cmd("OUTPut?").parse(ascii("")));
        assertNull(cmd("OUTPut?").parse(ascii("yes")));
    }

    // ------------------------------------------------------------------
    // *IDN?
    // ------------------------------------------------------------------

    @Test
    @DisplayName("*IDN?: поля через запятую -> значения 0, строки в units, пробелы срезаны")
    public void parseIdentity() {
        AnswerValues av = cmd("*IDN?").parse(ascii("OWON, SPE3051 , SN123 , FV:1.2.3"));

        assertNotNull(av);
        assertEquals(4, av.getCounter());
        assertEquals(0.0, av.getValues()[0]);
        assertEquals("OWON", av.getUnits()[0]);
        assertEquals("SPE3051", av.getUnits()[1]);
        assertEquals("SN123", av.getUnits()[2]);
        assertEquals("FV:1.2.3", av.getUnits()[3]);

        assertNull(cmd("*IDN?").parse(ascii("  ")));
    }

    // ------------------------------------------------------------------
    // *RST
    // ------------------------------------------------------------------

    @Test
    @DisplayName("*RST: тело '*RST', ответ всегда null (мануалом не описан)")
    public void resetCommand() {
        assertArrayEquals(ascii("*RST"), cmd("*RST").getBaseBody());
        assertNull(cmd("*RST").parse(ascii("OK")));
    }

    // ------------------------------------------------------------------
    // OUTPut <value>: сборка и валидация
    // ------------------------------------------------------------------

    @Test
    @DisplayName("OUTPut.build: 'on'/'off' -> ON/OFF; null-args -> OFF")
    public void buildSetOutputVariants() {
        assertArrayEquals(ascii("OUTPut ON"),
                cmd("OUTPut").build(Collections.singletonMap("value", "on")));
        assertArrayEquals(ascii("OUTPut ON"),
                cmd("OUTPut").build(Collections.singletonMap("value", "1")));
        assertArrayEquals(ascii("OUTPut OFF"),
                cmd("OUTPut").build(Collections.singletonMap("value", "off")));
        assertArrayEquals(ascii("OUTPut OFF"),
                cmd("OUTPut").build(Collections.singletonMap("value", "0")));
        assertArrayEquals(ascii("OUTPut OFF"), cmd("OUTPut").build(new HashMap<>()));
    }

    @Test
    @DisplayName("OUTPut.build: дескриптор строже сборщика — Boolean/Number/мусор отклоняются (текущее поведение)")
    public void buildSetOutputValidation() {
        // Сборщик умеет Boolean и Number, но ArgumentDescriptor пропускает только строки
        // ON/OFF/1/0 (без регистра) — директива: фиксируем как есть
        Map<String, Object> boolVal = new HashMap<>();
        boolVal.put("value", true);
        assertThrows(IllegalArgumentException.class, () -> cmd("OUTPut").build(boolVal));

        Map<String, Object> numVal = new HashMap<>();
        numVal.put("value", 1);
        assertThrows(IllegalArgumentException.class, () -> cmd("OUTPut").build(numVal));

        Map<String, Object> maybe = new HashMap<>();
        maybe.put("value", "MAYBE");
        assertThrows(IllegalArgumentException.class, () -> cmd("OUTPut").build(maybe));

        Map<String, Object> two = new HashMap<>();
        two.put("value", "2");
        assertThrows(IllegalArgumentException.class, () -> cmd("OUTPut").build(two));
    }

    // ------------------------------------------------------------------
    // Числовые сеттеры VOLT/CURR/VOLT:LIM/CURR:LIM
    // ------------------------------------------------------------------

    @Test
    @DisplayName("VOLT.build(5.5): 'VOLT 5.50'; строковые значения отвергает дескриптор (строже сборщика)")
    public void buildVoltSetter() {
        assertArrayEquals(ascii("VOLT 5.50"),
                cmd("VOLT").build(Collections.singletonMap("value", 5.5)));

        // Сборщик умеет строки с запятой ("5,5"), но ArgumentDescriptor пропускает
        // только Number в 0..24 — IAE до сборщика (текущее поведение)
        Map<String, Object> comma = new HashMap<>();
        comma.put("value", "5,5");
        assertThrows(IllegalArgumentException.class, () -> cmd("VOLT").build(comma));
    }

    @Test
    @DisplayName("VOLT/CURR: за пределами 0..24 / 0..5 — IllegalArgumentException (валидация)")
    public void buildSetterValidation() {
        Map<String, Object> voltHigh = new HashMap<>();
        voltHigh.put("value", 100.0);
        assertThrows(IllegalArgumentException.class, () -> cmd("VOLT").build(voltHigh));

        Map<String, Object> voltNeg = new HashMap<>();
        voltNeg.put("value", -1.0);
        assertThrows(IllegalArgumentException.class, () -> cmd("VOLT").build(voltNeg));

        Map<String, Object> currHigh = new HashMap<>();
        currHigh.put("value", 6.0);
        assertThrows(IllegalArgumentException.class, () -> cmd("CURR").build(currHigh));

        // VOLT:LIM имеет те же границы 0..24
        Map<String, Object> limHigh = new HashMap<>();
        limHigh.put("value", 30.0);
        assertThrows(IllegalArgumentException.class, () -> cmd("VOLT:LIM").build(limHigh));
    }

    @Test
    @DisplayName("VOLT.build: НЕ-числовая строка — IllegalArgumentException дескриптора (текущее поведение)")
    public void buildSetterGarbageString() {
        Map<String, Object> garbage = new HashMap<>();
        garbage.put("value", "abc");
        assertThrows(IllegalArgumentException.class, () -> cmd("VOLT").build(garbage));
    }

    @Test
    @DisplayName("VOLT.build без аргументов: значение по умолчанию (min) -> 'VOLT 0.00'")
    public void buildSetterDefault() {
        assertArrayEquals(ascii("VOLT 0.00"), cmd("VOLT").build(new HashMap<>()));
        assertArrayEquals(ascii("CURR 0.00"), cmd("CURR").build(new HashMap<>()));
    }

    @Test
    @DisplayName("Setters переиспользуют parseValue: эхо-ответ 'VOLT 5.50' не парсится как число")
    public void setterParseUsesValueParser() {
        // Прибор на set-команду отвечает эхом SCPI-строки; parseValue не сможет её разобрать
        assertNull(cmd("VOLT").parse(ascii("VOLT 5.50")));

        // но числовой ответ разбирается с единицей V
        AnswerValues av = cmd("VOLT").parse(ascii("5.50"));
        assertNotNull(av);
        assertEquals(5.5, av.getValues()[0]);
        assertEquals("V", av.getUnits()[0]);
    }
}
