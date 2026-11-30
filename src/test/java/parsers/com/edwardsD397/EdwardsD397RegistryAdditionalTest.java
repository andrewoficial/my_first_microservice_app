package parsers.com.edwardsD397;

import org.example.device.command.SingleCommand;
import org.example.device.protEdwardsD397.EdwardsD397CommandRegistry;
import org.example.services.AnswerValues;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Дополнительные characterization-сценарии для реестра Edwards D397.
 * Не перекрывает существующий EdwardsD397CommandRegistryTest (там только parseGaugeResponse)
 * и не меняет production-код: странности фиксируются как текущее поведение.
 */
class EdwardsD397RegistryAdditionalTest {

    private EdwardsD397CommandRegistry registry;

    @BeforeEach
    void setUp() {
        registry = new EdwardsD397CommandRegistry();
    }

    private SingleCommand cmd(String name) {
        SingleCommand command = registry.getCommand(name);
        assertNotNull(command, name);
        return command;
    }

    private AnswerValues parse(String name, String rawResponse) {
        return cmd(name).parse(rawResponse.getBytes(StandardCharsets.US_ASCII));
    }

    @Test
    @DisplayName("Реестр содержит команды системного статуса и турбонасоса")
    void registryContainsSystemAndTurboCommands() {
        String[] names = {
                "?V00902", "?S00902", "?V00904", "IC904 1", "IC904 0",
                "?S00904 4", "?S00904 21", "?V00905", "?V00906", "?V00907",
                "?V00908", "IC908 1", "IC908 0", "?V00909"
        };
        for (String name : names) {
            assertTrue(registry.getCommandList().isKnownCommand(name), name);
            assertNotNull(cmd(name), name);
        }
        assertNull(registry.getCommand("bogus"));

        assertEquals(200, cmd("?V00902").getExpectedBytes());
        assertEquals(100, cmd("?S00902").getExpectedBytes());
        assertEquals(150, cmd("?S00904 4").getExpectedBytes());
    }

    @Test
    @DisplayName("Реестр содержит команды датчиков, реле, температур и сервиса")
    void registryContainsGaugeRelayAndServiceCommands() {
        String[] names = {
                "?V00913", "?V00940", "IC913 1", "IC913 0", "IC913 3", "IC913 4",
                "IC913 5", "IC913 2", "?V00916", "IC916 1", "?V00919", "?V00920",
                "?V00921", "?V00922", "?V00923", "?V00924"
        };
        for (String name : names) {
            assertTrue(registry.getCommandList().isKnownCommand(name), name);
        }
        assertEquals(150, cmd("?V00913").getExpectedBytes());
        assertEquals(300, cmd("?V00940").getExpectedBytes());
        assertEquals(5000, cmd("IC913 4").getExpectedBytes(),
                "калибровка датчика — самая долгая команда");
    }

    @Test
    @DisplayName("?V00902: числовые части и нечисловая часть с суффиксом raw")
    void parse902Status() {
        AnswerValues values = parse("?V00902", "=V00902 1;2;abc\r");

        assertArrayEquals(new double[]{1.0, 2.0, 0.0}, values.getValues());
        assertEquals("part0", values.getUnits()[0]);
        assertEquals("part1", values.getUnits()[1]);
        assertEquals("abcraw", values.getUnits()[2], "к юниту просто конкатенируется 'raw' без пробела");
    }

    @Test
    @DisplayName("?S00902: берутся только первые 4 поля, каждое со своим суффиксом")
    void parse902InfoLimitsToFourFields() {
        AnswerValues values = parse("?S00902", "=S00902 alpha;beta;gamma;delta;epsilon");

        assertArrayEquals(new double[]{0, 0, 0, 0}, values.getValues());
        assertEquals("alphatype", values.getUnits()[0]);
        assertEquals("betaswVer", values.getUnits()[1]);
        assertEquals("gammaserial", values.getUnits()[2]);
        assertEquals("deltapicVer", values.getUnits()[3]);
    }

    @Test
    @DisplayName("?V00904: state/alert/priority; нечисловое поле → NaN")
    void parseSimpleStatusWithNaN() {
        AnswerValues values = parse("?V00904", "=C00904 2;bad;5");

        assertEquals(2.0, values.getValues()[0]);
        assertTrue(Double.isNaN(values.getValues()[1]));
        assertEquals(5.0, values.getValues()[2]);
        assertEquals("state", values.getUnits()[0]);
        assertEquals("alert", values.getUnits()[1]);
        assertEquals("priority", values.getUnits()[2]);
    }

    @Test
    @DisplayName("?V00904: отсутствующие поля остаются нулями с null-юнитами")
    void parseSimpleStatusMissingFields() {
        AnswerValues values = parse("?V00904", "=C00904 7");

        assertEquals(7.0, values.getValues()[0]);
        assertEquals(0.0, values.getValues()[1]);
        assertNull(values.getUnits()[1]);
    }

    @Test
    @DisplayName("?V00905: число или 0 с суффиксом raw, юнит с ведущим пробелом")
    void parseSimpleValue() {
        AnswerValues numeric = parse("?V00905", "=V00905 12.5");
        assertEquals(12.5, numeric.getValues()[0]);
        assertEquals(" value", numeric.getUnits()[0]);

        AnswerValues raw = parse("?V00905", "=V00905 abc");
        assertEquals(0.0, raw.getValues()[0]);
        assertEquals("abc raw", raw.getUnits()[0]);
    }

    @Test
    @DisplayName("IC904 1/0: ACK-подобный ответ ВСЕГДА даёт error (префикс срезан cleanResponse)")
    void parseControlResponseAlwaysError() {
        // Characterization текущего поведения: cleanResponse снимает "*C904"/"=C904",
        // поэтому проверка startsWith("*C") || startsWith("=C") в парсере не срабатывает.
        AnswerValues asteriskAck = parse("IC904 1", "*C904 1");
        assertEquals(-1.0, asteriskAck.getValues()[0]);
        assertEquals("error", asteriskAck.getUnits()[0]);

        AnswerValues equalsAck = parse("IC904 0", "=C904 1");
        assertEquals(-1.0, equalsAck.getValues()[0]);
        assertEquals("error", equalsAck.getUnits()[0]);
    }

    @Test
    @DisplayName("?V00940: пары id/значение; неполная пара игнорируется")
    void parse940Response() {
        AnswerValues values = parse("?V00940", "=V00940 913;5.5;914;6.5");

        assertArrayEquals(new double[]{5.5, 6.5}, values.getValues());
        assertEquals("gauge_pos_913", values.getUnits()[0]);
        assertEquals("gauge_pos_914", values.getUnits()[1]);

        AnswerValues odd = parse("?V00940", "=V00940 913;5.5;914");
        assertEquals(5.5, odd.getValues()[0]);
        assertEquals(1, odd.getUnits().length, "неполная пара не попадает в массив");
    }

    @Test
    @DisplayName("?S00904 4: пять полей slave-настройки с фиксированными юнитами")
    void parseTurboSlaveSetup() {
        AnswerValues values = parse("?S00904 4", "=S00904 1;59;10;5;1");

        assertArrayEquals(new double[]{1, 59, 10, 5, 1}, values.getValues());
        assertEquals("master", values.getUnits()[0]);
        assertEquals("units", values.getUnits()[1]);
        assertEquals("on_sp", values.getUnits()[2]);
        assertEquals("off_sp", values.getUnits()[3]);
        assertEquals("enable", values.getUnits()[4]);
    }

    @Test
    @DisplayName("?S00904 21: ответ превращается в 0 с юнитом '<cleaned> data'")
    void parseSimpleSetup() {
        AnswerValues values = parse("?S00904 21", "=S00904 21");

        assertEquals(0.0, values.getValues()[0]);
        assertEquals("21 data", values.getUnits()[0]);
    }

    @Test
    @DisplayName("?V00923: time/state; второе поле отсутствует → null-юнит")
    void parseHeaterResponse() {
        AnswerValues values = parse("?V00923", "=V00923 100;1");
        assertEquals(100.0, values.getValues()[0]);
        assertEquals(1.0, values.getValues()[1]);
        assertEquals("time", values.getUnits()[0]);
        assertEquals("state", values.getUnits()[1]);

        AnswerValues partial = parse("?V00923", "=V00923 100");
        assertEquals(100.0, partial.getValues()[0]);
        assertNull(partial.getUnits()[1]);
    }
}
