package org.example.protocols.spbstu.mcps;

import org.example.protocols.command.SingleCommand;
import org.example.services.pooling.answers.AnswerValues;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Characterization-тесты реестра СПбГУ МЦПС: точные ASCII-кадры и парсеры ответов.
 * Аргументы объявлены как Float, но значения по умолчанию — Integer: пустая карта
 * аргументов падает в валидаторе (фиксируем, не чиним).
 */
class SPbSTuMcpsCommandRegistryCharacterizationTest {

    private final SPbSTuMcpsCommandRegistry registry = new SPbSTuMcpsCommandRegistry();

    private SingleCommand cmd(String name) {
        SingleCommand command = registry.getCommandList().getCommand(name);
        assertNotNull(command, name);
        return command;
    }

    private static byte[] ascii(String text) {
        return text.getBytes(StandardCharsets.US_ASCII);
    }

    @Test
    @DisplayName("реестр: шесть команд с ожидаемыми длинами ответов")
    void registryShape() {
        assertEquals(6, registry.getCommandList().getCommandPool().size());
        assertEquals(20, cmd("getMode").getExpectedBytes());
        assertEquals(15, cmd("getInput").getExpectedBytes());
        assertEquals(15, cmd("getOutput").getExpectedBytes());
        assertEquals(25, cmd("getAllInputs").getExpectedBytes());
        assertEquals(25, cmd("getAllOutputs").getExpectedBytes());
        assertEquals(15, cmd("setOutput").getExpectedBytes());
        assertNull(registry.getCommandList().getCommand("bogus"));
    }

    @Test
    @DisplayName("билдеры без аргументов: RDMD / RPIN / RPOU")
    void buildersWithoutArguments() {
        assertArrayEquals(ascii("@RDMD"), cmd("getMode").build(Map.of()));
        assertArrayEquals(ascii("@RPIN"), cmd("getAllInputs").build(Map.of()));
        assertArrayEquals(ascii("@RPOU"), cmd("getAllOutputs").build(Map.of()));
    }

    @Test
    @DisplayName("Билдеры каналов: RI07/RO03, Number/String и значения по умолчанию (баг №29 исправлен)")
    void channelBuilders() {
        assertArrayEquals(ascii("@RI07"), cmd("getInput").build(Map.of("channel", 7.0f)));
        assertArrayEquals(ascii("@RI07"), cmd("getInput").build(Map.of("channel", 7)));
        assertArrayEquals(ascii("@RI07"), cmd("getInput").build(Map.of("channel", "7")));
        assertArrayEquals(ascii("@RI01"), cmd("getInput").build(Map.of()));
        assertArrayEquals(ascii("@RO03"), cmd("getOutput").build(Map.of("channel", 3.0f)));
        assertArrayEquals(ascii("@RO01"), cmd("getOutput").build(Map.of()));
        assertThrows(IllegalArgumentException.class,
                () -> cmd("getInput").build(Map.of("channel", 0.0f)));
    }

    @Test
    @DisplayName("setOutput: b=0 без времени, b=1 с временем; пустой build берёт defaults (баг №29)")
    void setOutputBuilder() {
        Map<String, Object> off = Map.of("channel", 5.0f, "b", 0.0f, "time", 100.0f);
        Map<String, Object> on = Map.of("channel", 5.0f, "b", 1.0f, "time", 100.0f);

        assertArrayEquals(ascii("@WR05 0"), cmd("setOutput").build(off));
        assertArrayEquals(ascii("@WR05 1,100"), cmd("setOutput").build(on));
        assertArrayEquals(ascii("@WR01 0"), cmd("setOutput").build(Map.of()));
        assertThrows(IllegalArgumentException.class,
                () -> cmd("setOutput").build(Map.of("channel", 0.0f, "b", 0.0f, "time", 0.0f)));
        assertThrows(IllegalArgumentException.class,
                () -> cmd("setOutput").build(Map.of("channel", 1.0f, "b", 2.0f, "time", 0.0f)));
        assertThrows(IllegalArgumentException.class,
                () -> cmd("setOutput").build(Map.of("channel", 1.0f, "b", 1.0f, "time", 70000.0f)));
    }

    @Test
    @DisplayName("getMode: Auto → 1, Manual → 0, @RDMD и @RAMD, мусор/null → null")
    void parseMode() {
        AnswerValues auto = cmd("getMode").parse(ascii("@RAMD Auto"));
        assertEquals(1.0, auto.getValues()[0]);
        assertEquals("Auto", auto.getUnits()[0]);

        AnswerValues manual = cmd("getMode").parse(ascii("@RAMD Manual"));
        assertEquals(0.0, manual.getValues()[0]);
        assertEquals("Manual", manual.getUnits()[0]);

        AnswerValues echo = cmd("getMode").parse(ascii("@RDMD Auto"));
        assertEquals(1.0, echo.getValues()[0]);

        AnswerValues unexpected = cmd("getMode").parse(ascii("@RAMD ??"));
        assertEquals(0.0, unexpected.getValues()[0]);
        assertEquals("??", unexpected.getUnits()[0]);
        assertNull(cmd("getMode").parse(null));
    }

    @Test
    @DisplayName("getInput/getOutput: принимают и @RA..., и эхо @RI/@RO (баг №28 исправлен)")
    void parseChannelValues() {
        AnswerValues input = cmd("getInput").parse(ascii("@RA07 1"));
        assertEquals(1.0, input.getValues()[0]);
        assertEquals("1", input.getUnits()[0]);
        assertEquals(0.0, cmd("getOutput").parse(ascii("@RA03 0")).getValues()[0]);

        // эхо собственных команд теперь разбирается
        assertEquals(1.0, cmd("getInput").parse(ascii("@RI07 1")).getValues()[0]);
        assertEquals(0.0, cmd("getOutput").parse(ascii("@RO03 0")).getValues()[0]);

        assertNull(cmd("getInput").parse(ascii("@RA07 2")));
        assertNull(cmd("getInput").parse(ascii("@RA071")));
        assertNull(cmd("getOutput").parse(ascii("garbage")));
        assertNull(cmd("getInput").parse(null));
    }

    @Test
    @DisplayName("getAllInputs/getAllOutputs: 15 бит, @RA... и @RP... (баг №28 исправлен)")
    void parseAllChannels() {
        String inputs = "101010101010101";
        AnswerValues in = cmd("getAllInputs").parse(ascii("@RAIN " + inputs));
        assertEquals(0.0, in.getValues()[0]);
        assertEquals(inputs, in.getUnits()[0]);
        assertEquals(inputs, cmd("getAllInputs").parse(ascii("@RPIN " + inputs)).getUnits()[0]);

        String outputs = "000000000001111";
        AnswerValues out = cmd("getAllOutputs").parse(ascii("@RAOU " + outputs));
        assertEquals(0.0, out.getValues()[0]);
        assertEquals(outputs, out.getUnits()[0]);
        assertEquals(outputs, cmd("getAllOutputs").parse(ascii("@RPOU " + outputs)).getUnits()[0]);

        assertNull(cmd("getAllInputs").parse(ascii("@RAIN 1010")));
        assertNull(cmd("getAllOutputs").parse(ascii("@RAOU 222222222222222")));
    }

    @Test
    @DisplayName("setOutput: Response OK → 1; anything else → null")
    void parseSetOutput() {
        AnswerValues ok = cmd("setOutput").parse(ascii("@WR05 1 OK"));
        assertEquals(1.0, ok.getValues()[0]);
        assertEquals("OK", ok.getUnits()[0]);

        assertNull(cmd("setOutput").parse(ascii("@WR05 1")));
        assertNull(cmd("setOutput").parse(ascii("@RD05 1 OK")));
    }
}
