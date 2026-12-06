package parsers.com.erstevak;

import org.example.protocols.command.SingleCommand;
import org.example.protocols.erstevak.ErstevakMtp4dCommandRegistry;
import org.example.services.pooling.answers.AnswerValues;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Characterization реестра Erstevak MTP4D (Thyracont RS485 V1). Не заменяет
 * существующий ConvertTest: проверяет парсеры напрямую и граничные случаи,
 * не меняя production-код.
 */
class ErstevakMtp4dRegistryCharacterizationTest {

    private ErstevakMtp4dCommandRegistry registry;

    @BeforeEach
    void setUp() {
        registry = new ErstevakMtp4dCommandRegistry();
    }

    private SingleCommand cmd(String name) {
        SingleCommand command = registry.getCommandList().getCommand(name);
        assertNotNull(command, name);
        return command;
    }

    private AnswerValues parse(String name, String response) {
        return cmd(name).parse(response.getBytes(StandardCharsets.US_ASCII));
    }

    @Test
    @DisplayName("Реестр содержит 8 команд; все ожидают 5000 байт; неизвестная команда — null")
    void registryContainsCommands() {
        String[] names = {"M^", "T^", "S1^", "S2^", "C1^", "C2^", "I^", "W^"};
        for (String name : names) {
            assertTrue(registry.getCommandList().isKnownCommand(name), name);
            assertEquals(5000, cmd(name).getExpectedBytes(), name);
        }
        assertEquals(8, registry.getCommandList().getCommandPool().size());
        assertNull(registry.getCommandList().getCommand("bogus"));
        assertNull(registry.getCommandList().getCommand(null));
    }

    @Test
    @DisplayName("Команды находятся и по полному имени с трёхцифровым адресом")
    void lookupByAddressPrefix() {
        assertEquals(cmd("M^"), registry.getCommandList().getCommand("001M^"));
        assertEquals(cmd("T^"), registry.getCommandList().getCommand("001T^"));
        assertEquals(cmd("S1^"), registry.getCommandList().getCommand("001S1^"));
        assertEquals(cmd("C2^"), registry.getCommandList().getCommand("123C2^"));
    }

    @Test
    @DisplayName("Давление: 5 цифр мантиссы + степень, мантисса 96002 и degree 2 → 960.02 mbar")
    void parsePressure() {
        AnswerValues values = parse("M^", "001M960022Q\r");

        assertEquals(960.02, values.getValues()[0], 0.0001);
        assertEquals(" mbar", values.getUnits()[0]);
        assertEquals(4.9582, parse("M^", "001M495820Z\r\n").getValues()[0], 0.0001);
        assertEquals(1000.2, parse("M^", "001M100023D\r").getValues()[0], 0.0001);
    }

    @Test
    @DisplayName("Давление: короткий ответ, нецифры, отсутствие команды и null → null")
    void parsePressureInvalid() {
        assertNull(parse("M^", "001M1234\r"));
        assertNull(parse("M^", "001Mabcde2Q\r"));
        assertNull(parse("M^", "001X960022Q\r"));
        assertNull(cmd("M^").parse(null));
    }

    @Test
    @DisplayName("Уставки S1^/S2^ парсятся той же формулой, что и давление")
    void parseSetpoints() {
        assertEquals(960.02, parse("S1^", "001S960022Q\r").getValues()[0], 0.0001);
        assertEquals(" mbar", parse("S2^", "001S960022Q\r").getUnits()[0]);
        assertNull(parse("S1^", "001S12345\r"));
    }

    @Test
    @DisplayName("Калибровка C1^/C2^: 6 цифр / 100, пустой юнит")
    void parseCalibration() {
        AnswerValues values = parse("C1^", "001C012345X\r");

        assertEquals(123.45, values.getValues()[0], 0.0001);
        assertEquals("", values.getUnits()[0]);
        assertEquals(1000.0, parse("C2^", "001C100000X\r").getValues()[0]);
        assertNull(parse("C1^", "001C12345X\r"));
    }

    @Test
    @DisplayName("Состояние I^/W^: 6 цифр как целое с пустым юнитом")
    void parseState() {
        AnswerValues state = parse("I^", "001I000001X\r");

        assertEquals(1.0, state.getValues()[0]);
        assertEquals("", state.getUnits()[0]);
        assertEquals(42.0, parse("W^", "001W000042X\r").getValues()[0]);
        assertNull(parse("I^", "001I00001X\r"));
    }

    @Test
    @DisplayName("T^: модель берётся до CR, при этом последний символ перед CR всегда считается checksum")
    void parseType() {
        AnswerValues values = parse("T^", "001TMTP4Dx\r");

        assertEquals(0.0, values.getValues()[0]);
        assertEquals("MTP4D", values.getUnits()[0]);
        assertEquals("MTP4D", parse("T^", "001TMTP4D").getUnits()[0],
                "без терминатора модель идёт до конца строки");
    }

    @Test
    @DisplayName("T^: пустая модель, команда в конце строки и её отсутствие → null")
    void parseTypeInvalid() {
        assertNull(parse("T^", "001T\r"));
        assertNull(parse("T^", "001T"));
        assertNull(parse("T^", "001X12345\r"));
        assertNull(cmd("T^").parse(null));
    }

    @Test
    @DisplayName("build: все команды — простые ASCII-тела, любые аргументы отклоняются")
    void buildCommands() {
        assertArrayEquals("M^".getBytes(StandardCharsets.US_ASCII), cmd("M^").build(Collections.emptyMap()));
        assertArrayEquals("T^".getBytes(StandardCharsets.US_ASCII), cmd("T^").build(Collections.emptyMap()));
        assertArrayEquals("S1^".getBytes(StandardCharsets.US_ASCII), cmd("S1^").build(Collections.emptyMap()));
        assertArrayEquals("C2^".getBytes(StandardCharsets.US_ASCII), cmd("C2^").build(Collections.emptyMap()));

        for (String name : new String[]{"M^", "T^", "S1^", "S2^", "C1^", "C2^", "I^", "W^"}) {
            assertThrows(IllegalArgumentException.class,
                    () -> cmd(name).build(Map.of("value", 1)), name);
        }
    }
}
