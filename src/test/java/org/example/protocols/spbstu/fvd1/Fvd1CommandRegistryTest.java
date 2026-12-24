package org.example.protocols.spbstu.fvd1;

import org.example.protocols.command.SingleCommand;
import org.example.services.pooling.answers.AnswerValues;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Characterization реестра команд FVD-1 — сверка с документом
 * docs/devices «FVD-1_Протокол ASCII» (13 команд, CRLF-постфикс,
 * ответы чтения @RAxx &lt;int&gt;, подтверждения записей @WRxx OK).
 */
class Fvd1CommandRegistryTest {

    private final Fvd1CommandRegistry registry = new Fvd1CommandRegistry();

    private static byte[] bytes(String s) {
        return s.getBytes(StandardCharsets.US_ASCII);
    }

    private SingleCommand command(String name) {
        return registry.getCommandList().getCommand(name);
    }

    private byte[] build(String name, Map<String, Object> args) {
        return command(name).build(args == null ? Map.of() : args);
    }

    private AnswerValues parse(String name, String response) {
        return command(name).parse(bytes(response));
    }

    // ------------------------------------------------------------------
    // Запросы (байты, которые уходят в порт)
    // ------------------------------------------------------------------

    @Test
    @DisplayName("запросы чтения: точные байты из документа (CRLF добавляет транспорт)")
    void readRequestBytes() {
        assertArrayEquals(bytes("@RDMD"), build("getMode", null));
        assertArrayEquals(bytes("@RDUH"), build("getUh", null));
        assertArrayEquals(bytes("@RDUL"), build("getUl", null));
        assertArrayEquals(bytes("@RDTH"), build("getTh", null));
        assertArrayEquals(bytes("@RDTL"), build("getTl", null));
    }

    @Test
    @DisplayName("запросы записи: префикс + пробел + int")
    void writeRequestBytes() {
        assertArrayEquals(bytes("@WRUH 450"), build("setUh", Map.of("value", 450)));
        assertArrayEquals(bytes("@WRUL 24"), build("setUl", Map.of("value", 24)));
        assertArrayEquals(bytes("@WRTH 2500"), build("setTh", Map.of("value", 2500)));
        assertArrayEquals(bytes("@WRTL 80000"), build("setTl", Map.of("value", 80000)));
        assertArrayEquals(bytes("@WRTP 100"), build("setTp", Map.of("value", 100)));
    }

    @Test
    @DisplayName("запросы действий без параметров")
    void actionRequestBytes() {
        assertArrayEquals(bytes("@ST1P"), build("singlePulse", null));
        assertArrayEquals(bytes("@STNP"), build("startSequence", null));
        assertArrayEquals(bytes("@STOP"), build("stop", null));
    }

    // ------------------------------------------------------------------
    // Ответы чтения
    // ------------------------------------------------------------------

    @Test
    @DisplayName("getMode: @RAMD Auto → 1.0 Auto; @RAMD Manual → 0.0 Manual")
    void getModeParsing() {
        AnswerValues auto = parse("getMode", "@RAMD Auto");
        assertNotNull(auto);
        assertEquals(1.0, auto.getValues()[0]);
        assertEquals("Auto", auto.getUnits()[0]);

        AnswerValues manual = parse("getMode", "@RAMD Manual");
        assertNotNull(manual);
        assertEquals(0.0, manual.getValues()[0]);
        assertEquals("Manual", manual.getUnits()[0]);
    }

    @Test
    @DisplayName("getUh/getUl: int в вольтах")
    void getVoltageParsing() {
        AnswerValues uh = parse("getUh", "@RAUH 400");
        assertNotNull(uh);
        assertEquals(400.0, uh.getValues()[0]);

        AnswerValues ul = parse("getUl", "@RAUL 24");
        assertNotNull(ul);
        assertEquals(24.0, ul.getValues()[0]);
    }

    @Test
    @DisplayName("getTh: длительность импульса в мкс")
    void getThParsing() {
        AnswerValues th = parse("getTh", "@RATH 5000");
        assertNotNull(th);
        assertEquals(5000.0, th.getValues()[0]);
    }

    @Test
    @DisplayName("getTl: принимает и @RATL (по документу), и @RATH (опечатка документа)")
    void getTlAcceptsBothPrefixes() {
        AnswerValues byDoc = parse("getTl", "@RATL 50000");
        assertNotNull(byDoc);
        assertEquals(50000.0, byDoc.getValues()[0]);

        AnswerValues asInExample = parse("getTl", "@RATH 50000");
        assertNotNull(asInExample);
        assertEquals(50000.0, asInExample.getValues()[0]);
    }

    @Test
    @DisplayName("чтения: не тот префикс / не число → null")
    void readGuards() {
        assertNull(parse("getUh", "@RAUL 400"));
        assertNull(parse("getUh", "@RAUH abc"));
        assertNull(parse("getMode", "@RAUH 400"));
    }

    // ------------------------------------------------------------------
    // Подтверждения записей и действий
    // ------------------------------------------------------------------

    @Test
    @DisplayName("записи: @WRxx OK → 1.0 OK; чужое подтверждение → null")
    void writeAckParsing() {
        AnswerValues ok = parse("setUh", "@WRUH OK");
        assertNotNull(ok);
        assertEquals(1.0, ok.getValues()[0]);
        assertEquals("OK", ok.getUnits()[0]);

        assertNull(parse("setUh", "@WRUL OK")); // чужой префикс
        assertNull(parse("setUh", "@WRUH ERROR"));
    }

    @Test
    @DisplayName("действия: @ST1P/@STNP/@STOP OK → 1.0 OK")
    void actionAckParsing() {
        for (String[] action : new String[][]{
                {"singlePulse", "@ST1P OK"},
                {"startSequence", "@STNP OK"},
                {"stop", "@STOP OK"}}) {
            AnswerValues values = parse(action[0], action[1]);
            assertNotNull(values, action[0]);
            assertEquals(1.0, values.getValues()[0], action[0]);
        }
    }

    // ------------------------------------------------------------------
    // Полнота реестра: все 13 команд документа
    // ------------------------------------------------------------------

    @Test
    @DisplayName("реестр содержит все 13 команд документа")
    void allDocumentCommandsPresent() {
        // команды ищутся по строке запроса (mapKey = запрос, как в пайплайне)
        String[] requests = {"@RDMD", "@RDUH", "@RDUL", "@RDTH", "@RDTL",
                "@WRUH", "@WRUL", "@WRTH", "@WRTL", "@WRTP",
                "@ST1P", "@STNP", "@STOP"};
        for (String request : requests) {
            assertNotNull(command(request), "нет команды " + request);
        }
        // isKnownCommand ищет по mapKey реестра (параметры добавляет build)
        assertTrue(registry.getCommandList().isKnownCommand("@RDMD"));
        assertTrue(registry.getCommandList().isKnownCommand("@WRTP"));
        assertTrue(registry.getCommandList().isKnownCommand("@ST1P"));
    }

    // ------------------------------------------------------------------
    // Граничные значения (тщательная проверка перед передачей заказчику)
    // ------------------------------------------------------------------

    @Test
    @DisplayName("границы значений: 0 и Integer.MAX_VALUE")
    void extremeValues() {
        assertEquals(0.0, command("getUh").parse(bytes("@RAUH 0")).getValues()[0]);
        assertEquals(2147483647.0, command("getUh")
                .parse(bytes("@RAUH 2147483647")).getValues()[0]);
        assertArrayEquals(bytes("@WRUH 0"), build("setUh", Map.of("value", 0)));
        assertArrayEquals(bytes("@WRUH 2147483647"), build("setUh", Map.of("value", 2147483647)));
    }

    @Test
    @DisplayName("отрицательное значение записи отклоняется валидатором команды")
    void negativeValueRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> build("setUh", Map.of("value", -5)));
    }

    @Test
    @DisplayName("Fvd1Device: путь опроса parseData (команда → ответ → значения)")
    void deviceParseDataFlow() {
        org.example.protocols.spbstu.fvd1.Fvd1Device device =
                new org.example.protocols.spbstu.fvd1.Fvd1Device();

        // CRLF по документу
        assertArrayEquals(new byte[]{13, 10}, device.getStrEndian());
        assertEquals(400, device.getMillisLimit());

        device.setCmdToSend("@RDUH");
        assertTrue(device.isKnownCommand());
        device.setLastAnswer(bytes("@RAUH 5000"));
        device.parseData();

        assertTrue(device.hasValue());
        assertEquals(5000.0, device.getValues().getValues()[0]);
        assertEquals("5000.0	", device.getAnswer()); // parseData выводит значение с плавающей точкой
    }

    @Test
    @DisplayName("известное ограничение: параметризованная строка не находится по isKnownCommand")
    void parameterizedCommandLookupLimitation() {
        org.example.protocols.spbstu.fvd1.Fvd1Device device =
                new org.example.protocols.spbstu.fvd1.Fvd1Device();
        device.setCmdToSend("@WRUH 6000"); // построенный кадр с параметром
        assertFalse(device.isKnownCommand()); // поиск по mapKey "@WRUH" — отдельная задача
    }
}
