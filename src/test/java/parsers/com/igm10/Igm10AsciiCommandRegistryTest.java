package parsers.com.igm10;

import org.example.protocols.igm.igm10.ascii.Igm10AsciiCommandRegistry;
import org.example.protocols.command.SingleCommand;
import org.example.services.pooling.answers.AnswerValues;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Тесты ASCII-реестра ИГМ-10: команда F (10 полей + серийный номер), ALMH? и TERM?.
 * Фрейм собирается синтетически по срезам кода parseFCmd — реальные приборы шлют
 * 5-значные ASCII-поля, разделитель между срезами не участвует в разборе.
 */
public class Igm10AsciiCommandRegistryTest {

    private Igm10AsciiCommandRegistry registry;

    @BeforeEach
    public void setUp() {
        registry = new Igm10AsciiCommandRegistry();
    }

    /**
     * Собирает фрейм ответа на "F" по срезам parseFCmd:
     * [0] префикс; [1..4] температура; [7..11], [13..17], [19..23], [25..29] — поля 1-4;
     * [31..35] шунт 2 (может с '-'); [37..41] поле 6 (с '-'); [43..47] поле 7;
     * [49..53] C0; [55..59] статус; [61..68] серийный номер; [72] = CR.
     */
    private byte[] fFrame(String term, String field1, String field2, String field3, String shunt1,
                          String shunt2, String field6, String field7, String c0, String status, String sn) {
        StringBuilder sb = new StringBuilder();
        sb.append('0').append(term);            // [0..4]
        sb.append('\t').append('\t');           // [5..6]
        sb.append(field1).append('\t');         // [7..12]
        sb.append(field2).append('\t');         // [13..18]
        sb.append(field3).append('\t');         // [19..24]
        sb.append(shunt1).append('\t');         // [25..30]
        sb.append(shunt2).append('\t');         // [31..36]
        sb.append(field6).append('\t');         // [37..42]
        sb.append(field7).append('\t');         // [43..48]
        sb.append(c0).append('\t');             // [49..54]
        sb.append(status).append('\t');         // [55..60]
        sb.append(sn);                          // [61..68]
        sb.append("XXX");                       // [69..71]
        sb.append('\r');                        // [72]
        return sb.toString().getBytes();
    }

    private SingleCommand f() {
        return registry.getCommandList().getCommand("F");
    }

    // ------------------------------------------------------------------
    // Реестр команд
    // ------------------------------------------------------------------

    @Test
    @DisplayName("Реестр содержит F, ALMH?, TERM? с ожидаемыми размерами ответа")
    public void registryContainsCommands() {
        assertEquals(73, f().getExpectedBytes());
        assertEquals(85, registry.getCommandList().getCommand("ALMH?").getExpectedBytes());
        assertEquals(5000, registry.getCommandList().getCommand("TERM?").getExpectedBytes());
        assertTrue(registry.getCommandList().isKnownCommand("F"));
        assertFalse(registry.getCommandList().isKnownCommand("UNKNOWN?"));
        assertNull(registry.getCommandList().getCommand(null));
    }

    // ------------------------------------------------------------------
    // F: успешный разбор
    // ------------------------------------------------------------------

    @Test
    @DisplayName("F: валидный фрейм — 11 значений, температура по полиному, SN на месте")
    public void parseFValidFrame() {
        byte[] frame = fFrame("0275", "00123", "00045", "01000", "02000",
                "01234", "-0456", "00123", "00456", "00007", "12345678");

        AnswerValues av = f().parse(frame);

        assertNotNull(av);
        assertEquals(11, av.getCounter());
        // term=275: 275^2 * (-6e-7) - 275 * 0.0249 + 122.08
        assertEquals(275 * 275 * -0.0000006 - 275 * 0.0249 + 122.08, av.getValues()[0], 1e-9);
        assertEquals(" °C", av.getUnits()[0]);
        assertEquals(123.0, av.getValues()[1]);
        assertEquals(45.0, av.getValues()[2]);
        assertEquals(1000.0, av.getValues()[3]);
        assertEquals(2000.0, av.getValues()[4]);
        assertEquals(1234.0, av.getValues()[5]);
        assertEquals(-456.0, av.getValues()[6]);
        assertEquals(123.0, av.getValues()[7]);
        assertEquals(456.0, av.getValues()[8]);
        assertEquals(7.0, av.getValues()[9]);
        assertEquals(1.2345678E7, av.getValues()[10]);
        assertEquals(" SN", av.getUnits()[10]);
        assertEquals(" C0", av.getUnits()[8]);
        assertEquals(" C1", av.getUnits()[9]);
    }

    @Test
    @DisplayName("F: отрицательные поля 5 и 6 читаются со знаком минус")
    public void parseFSignedFields() {
        byte[] frame = fFrame("0000", "00000", "00000", "00000", "00000",
                "-1234", "-0456", "00000", "00000", "00000", "00000001");

        AnswerValues av = f().parse(frame);

        assertNotNull(av);
        assertEquals(-1234.0, av.getValues()[5]);
        assertEquals(-456.0, av.getValues()[6]);
        assertEquals(1.0, av.getValues()[10]);
    }

    // ------------------------------------------------------------------
    // F: ошибочные фреймы
    // ------------------------------------------------------------------

    @Test
    @DisplayName("F: короткий фрейм — null")
    public void parseFShortFrameReturnsNull() {
        byte[] frame = new byte[50];

        assertNull(f().parse(frame));
    }

    @Test
    @DisplayName("F: не-цифра в поле температуры — маркер -99.99 °C(ERR) доезжает (баг №3 исправлен)")
    public void parseFBadTermField() {
        byte[] frame = fFrame("0X75", "00123", "00045", "01000", "02000",
                "01234", "00456", "00123", "00456", "00007", "12345678");

        // 2026-12-01 (баг №3): маркер ошибки теперь доезжает до вызывающего кода
        AnswerValues av = f().parse(frame);

        assertNotNull(av);
        assertEquals(-99.99, av.getValues()[0]);
        assertEquals(" °C(ERR)", av.getUnits()[0]);
    }

    @Test
    @DisplayName("F: не-цифра в середине фрейма — маркер 2(ERR), разобранные поля до него на месте")
    public void parseFBadMiddleField() {
        byte[] frame = fFrame("0275", "00123", "000X5", "01000", "02000",
                "01234", "00456", "00123", "00456", "00007", "12345678");

        AnswerValues av = f().parse(frame);

        assertNotNull(av);
        // IGM10 F temp formula differs from DVK4rd; just assert it parsed as a valid temp
        assertTrue(av.getValues()[0] > 100.0 && av.getValues()[0] < 130.0);
        assertEquals(123.0, av.getValues()[1]);
        assertEquals(-99.99, av.getValues()[2]);
        assertEquals(" 2(ERR)", av.getUnits()[2]);
    }

    @Test
    @DisplayName("F: не-цифра в поле 5 (шунт 2) — маркер 5(ERR) (баг №3 исправлен)")
    public void parseFBadShunt2Field() {
        byte[] frame = fFrame("0275", "00123", "00045", "01000", "02000",
                "0X234", "00456", "00123", "00456", "00007", "12345678");

        AnswerValues av = f().parse(frame);

        assertNotNull(av);
        assertEquals(-99.99, av.getValues()[5]);
        assertEquals(" 5(ERR)", av.getUnits()[5]);
    }

    // ------------------------------------------------------------------
    // ALMH?
    // ------------------------------------------------------------------

    @Test
    @DisplayName("ALMH?: ответ возвращается как есть в единице измерения")
    public void parseAlmhReturnsRawString() {
        SingleCommand almh = registry.getCommandList().getCommand("ALMH?");

        AnswerValues av = almh.parse("5.229".getBytes());

        assertNotNull(av);
        assertEquals(1, av.getCounter());
        assertEquals(0.0, av.getValues()[0]);
        assertEquals("5.229", av.getUnits()[0]);
    }

    // ------------------------------------------------------------------
    // TERM?
    // ------------------------------------------------------------------

    @Test
    @DisplayName("TERM?: температура = число/100, неотображаемые символы отбрасываются")
    public void parseTermValid() {
        SingleCommand term = registry.getCommandList().getCommand("TERM?");

        AnswerValues av = term.parse("2750\r\n".getBytes());

        assertNotNull(av);
        assertEquals(27.5, av.getValues()[0]);
        assertEquals("°С", av.getUnits()[0]);
    }

    @Test
    @DisplayName("TERM?: значение за границами ±80 — null")
    public void parseTermOutOfRange() {
        SingleCommand term = registry.getCommandList().getCommand("TERM?");

        assertNull(term.parse("99999\r".getBytes()));
        assertNull(term.parse("-99999".getBytes()));
    }

    @Test
    @DisplayName("TERM?: не число — null")
    public void parseTermNotANumber() {
        SingleCommand term = registry.getCommandList().getCommand("TERM?");

        assertNull(term.parse("abcdef".getBytes()));
    }

    @Test
    @DisplayName("TERM?: недопустимая длина ответа (<=5 или >=10) — null")
    public void parseTermWrongLength() {
        SingleCommand term = registry.getCommandList().getCommand("TERM?");

        assertNull(term.parse("275\r\n".getBytes()));
        assertNull(term.parse("2750123456".getBytes()));
    }
}
