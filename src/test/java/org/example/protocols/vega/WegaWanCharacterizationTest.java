package org.example.protocols.vega;

import org.example.protocols.command.SingleCommand;
import org.example.services.pooling.answers.AnswerValues;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Characterization протокола VEGA_WAN: состав команд, границы длины ответа и
 * поведение устройства без порта. Production-код не меняется; странности фиксируем.
 */
class WegaWanCharacterizationTest {

    private WegaWanCommandRegistry registry;

    @BeforeEach
    void setUp() {
        registry = new WegaWanCommandRegistry();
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

    @Test
    @DisplayName("Реестр содержит ровно три команды с timeout 5000 мс")
    void registryContainsThreeCommands() {
        assertTrue(registry.getCommandList().isKnownCommand("MEAS:CURR?"));
        assertTrue(registry.getCommandList().isKnownCommand("MEAS:VOLT?"));
        assertTrue(registry.getCommandList().isKnownCommand("OUTPut?"));
        assertEquals(3, registry.getCommandList().getCommandPool().size());
        assertEquals(5000, cmd("MEAS:CURR?").getExpectedBytes());
        assertEquals(5000, cmd("MEAS:VOLT?").getExpectedBytes());
        assertEquals(5000, cmd("OUTPut?").getExpectedBytes());
        assertNull(registry.getCommandList().getCommand("bogus"));
        assertFalse(registry.getCommandList().isKnownCommand("bogus"));
    }

    @Test
    @DisplayName("MEAS:CURR? и MEAS:VOLT?: число с точкой, единицы A/V")
    void parseNumericValues() {
        AnswerValues current = parse("MEAS:CURR?", "5.229");
        assertEquals(1, current.getValues().length);
        assertEquals(5.229, current.getValues()[0]);
        assertEquals("A", current.getUnits()[0]);

        AnswerValues voltage = parse("MEAS:VOLT?", " 1.5");
        assertEquals(1.5, voltage.getValues()[0]);
        assertEquals("V", voltage.getUnits()[0]);
    }

    @Test
    @DisplayName("Числовые ответы: длина 2..7 и обязательная точка, иначе null; null-ответ безопасен")
    void numericParsersGuards() {
        assertNull(parse("MEAS:CURR?", ""));
        assertNull(cmd("MEAS:CURR?").parse(null));
        assertNull(parse("MEAS:CURR?", "1"));
        assertNull(parse("MEAS:CURR?", "12345678"));
        assertNull(parse("MEAS:CURR?", "5,229"), "запятая не считается разделителем");
        assertNull(parse("MEAS:VOLT?", "1234567"), "семь байт — вне окна");

        assertEquals(-2.0, parse("MEAS:CURR?", "1.2.3").getValues()[0]);
        assertEquals("A", parse("MEAS:CURR?", "1.2.3").getUnits()[0]);
        assertEquals(-2.0, parse("MEAS:VOLT?", "1.2.3").getValues()[0]);
    }

    @Test
    @DisplayName("OUTPut?: ON → 1, OFF → 0, мусор → -2, null безопасен")
    void parseOutputState() {
        assertEquals(1, parse("OUTPut?", "ON").getValues()[0]);
        assertEquals(1, parse("OUTPut?", "ON\n").getValues()[0]);
        assertEquals(0, parse("OUTPut?", "OFF").getValues()[0]);
        assertEquals(0, parse("OUTPut?", "ONOFF").getValues()[0], "проверка OFF идёт раньше ON");
        assertEquals(-2, parse("OUTPut?", "OXXX").getValues()[0]);
        assertEquals("bool", parse("OUTPut?", "ON").getUnits()[0]);

        assertNull(parse("OUTPut?", ""));
        assertNull(parse("OUTPut?", "O"));
        assertNull(parse("OUTPut?", "ONNNNN"));
        assertNull(parse("OUTPut?", "XON"));
        assertNull(cmd("OUTPut?").parse(null));
    }

    @Test
    @DisplayName("parseSubResponse разбирает число, на мусоре и null даёт NaN (баг №22 исправлен)")
    void parseSubResponseParsesNumbers() throws Exception {
        Method parseSubResponse = WegaWanCommandRegistry.class.getDeclaredMethod("parseSubResponse", byte[].class);
        parseSubResponse.setAccessible(true);

        assertEquals(5.229, (double) parseSubResponse.invoke(registry, (Object) ascii("5.229")), 1e-9);
        assertTrue(Double.isNaN((double) parseSubResponse.invoke(registry, (Object) ascii("abc"))));
        assertTrue(Double.isNaN((double) parseSubResponse.invoke(registry, (Object) null)));
    }

    @Test
    @DisplayName("VEGA_WAN без порта: известная команда → AnswerValues и '5.229 ' в getAnswer")
    void deviceParsesKnownCommand() throws Exception {
        VEGA_WAN device = new VEGA_WAN();

        assertNull(device.getComPort());
        Field devIdent = VEGA_WAN.class.getDeclaredField("devIdent");
        devIdent.setAccessible(true);
        assertEquals("VEGA_WAN", devIdent.get(device));
        device.setCmdToSend("MEAS:CURR?");
        assertTrue(device.isKnownCommand());
        assertEquals(5000, device.getExpectedBytes());

        device.setReceived("5.229");
        assertEquals(5, device.getReceivedCounter());
        assertTrue(device.hasAnswer());
        device.parseData();

        assertTrue(device.hasValue());
        AnswerValues values = device.getValues();
        assertEquals(5.229, values.getValues()[0]);
        assertEquals("5.229 ", device.getAnswer());
        assertFalse(device.hasAnswer());
        assertNull(device.getAnswer());
    }

    @Test
    @DisplayName("VEGA_WAN: неизвестная команда и пустой ответ оставляют сырой текст / null")
    void deviceUnknownCommandAndEmptyAnswer() {
        VEGA_WAN device = new VEGA_WAN();
        device.setCmdToSend("bogus");
        assertFalse(device.isKnownCommand());
        assertEquals(500000, device.getExpectedBytes());
        device.setReceived("ERR");
        device.parseData();
        assertFalse(device.hasValue());
        assertEquals("ERR", device.getAnswer());

        device.setCmdToSend(null);
        assertEquals(500, device.getExpectedBytes());
        assertFalse(device.isKnownCommand());

        device.setReceived("");
        assertFalse(device.hasAnswer());
        device.parseData();
        assertNull(device.getAnswer());
    }

    @Test
    @DisplayName("VEGA_WAN: setLastAnswer/setReceivedCounter и строки окончания из ComConnectParameters")
    void deviceAccessors() throws Exception {
        VEGA_WAN device = new VEGA_WAN();
        device.setReceivedCounter(42);
        assertEquals(42, device.getReceivedCounter());

        device.setLastAnswer(ascii("ON"));
        assertTrue(device.hasAnswer());
        Field lastAnswerBytes = VEGA_WAN.class.getDeclaredField("lastAnswerBytes");
        lastAnswerBytes.setAccessible(true);
        assertArrayEquals(ascii("ON"), (byte[]) lastAnswerBytes.get(device));

        assertArrayEquals(new byte[]{13, 10}, device.getStrEndian());
        assertTrue(device.enable());
        assertNotNull(device.getCommandListClass());
    }
}
