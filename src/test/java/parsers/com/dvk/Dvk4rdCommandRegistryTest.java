package parsers.com.dvk;

import org.example.protocols.dvk.Dvk4rdCommandRegistry;
import org.example.protocols.command.SingleCommand;
import org.example.services.pooling.answers.AnswerValues;
import org.example.services.utilites.MyUtilities;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Тесты реестра команд DVK-4RD: основная команда F (CRC-байт в [70]), делегирование
 * FULU/FULS парсерам (сами парсеры покрыты Dvk4rdFulParsersTest).
 * Фрейм собирается синтетически по срезам parseFResponse.
 */
public class Dvk4rdCommandRegistryTest {

    private Dvk4rdCommandRegistry registry;

    @BeforeEach
    public void setUp() {
        registry = new Dvk4rdCommandRegistry();
    }

    /**
     * Фрейм ответа на "F" по срезам parseFResponse:
     * [0] префикс; [1..5] температура; далее 5-значные поля через '\t';
     * [7..11], [13..17], [19..23], [25..29], [31..35] — поля 1-5;
     * [37..41] — поле 6 (вычисляется, но в ответ НЕ добавляется);
     * [43..47] — поле 7 (может с '-'); [49..53] C0; [55..59] C1; [61..68] SN;
     * [69] '\t'; [70] CRC (XOR байтов 1..69); [71] хвост.
     */
    private byte[] fFrame(String term, String field1, String field2, String field3, String shunt1,
                          String shunt2, String field6, String field7, String c0, String status, String sn) {
        StringBuilder sb = new StringBuilder();
        sb.append('0').append(term);            // [0..5]
        sb.append('\t').append(field1);         // [6..11]
        sb.append('\t').append(field2);         // [12..17]
        sb.append('\t').append(field3);         // [18..23]
        sb.append('\t').append(shunt1);         // [24..29]
        sb.append('\t').append(shunt2);         // [30..35]
        sb.append('\t').append(field6);         // [36..41]
        sb.append('\t').append(field7);         // [42..47]
        sb.append('\t').append(c0);             // [48..53]
        sb.append('\t').append(status);         // [54..59]
        sb.append('\t').append(sn);             // [60..68]
        sb.append('\t');                        // [69]
        byte[] out = Arrays.copyOf(sb.toString().getBytes(), 72);
        out[70] = MyUtilities.calculateCRCforF(out);
        return out;
    }

    private SingleCommand f() {
        return registry.getCommandList().getCommand("F");
    }

    // ------------------------------------------------------------------
    // Реестр команд
    // ------------------------------------------------------------------

    @Test
    @DisplayName("Реестр содержит F, FULU, FULS с ожидаемыми размерами ответа")
    public void registryContainsCommands() {
        assertEquals(74, f().getExpectedBytes());
        assertEquals(117, registry.getCommandList().getCommand("FULU").getExpectedBytes());
        assertEquals(156, registry.getCommandList().getCommand("FULS").getExpectedBytes());
        assertTrue(registry.getCommandList().isKnownCommand("FULS"));
        assertFalse(registry.getCommandList().isKnownCommand("NOPE?"));
    }

    // ------------------------------------------------------------------
    // F: успешный разбор
    // ------------------------------------------------------------------

    @Test
    @DisplayName("F: валидный фрейм с CRC — 11 значений, поле [37..41) больше не теряется (баг №4)")
    public void parseFValidFrame() {
        byte[] frame = fFrame("00275", "00123", "00045", "01000", "02000",
                "01234", "00456", "00567", "00789", "00007", "12345678");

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
        // Баг №4 исправлен: поле [37..41) ("00456") теперь попадает в ответ
        assertEquals(456.0, av.getValues()[6]);
        assertEquals(" Units", av.getUnits()[6]);
        assertEquals(567.0, av.getValues()[7]);
        assertEquals(789.0, av.getValues()[8]);
        assertEquals(" C0", av.getUnits()[8]);
        assertEquals(7.0, av.getValues()[9]);
        assertEquals(" C1", av.getUnits()[9]);
        assertEquals(1.2345678E7, av.getValues()[10]);
        assertEquals(" SN", av.getUnits()[10]);
    }

    @Test
    @DisplayName("F: поле 7 допускает ведущий минус")
    public void parseFNegativeField7() {
        byte[] frame = fFrame("00275", "00123", "00045", "01000", "02000",
                "01234", "00456", "-0123", "00789", "00007", "12345678");

        AnswerValues av = f().parse(frame);

        assertNotNull(av);
        assertEquals(-123.0, av.getValues()[7]);
    }

    // ------------------------------------------------------------------
    // F: ошибочные фреймы
    // ------------------------------------------------------------------

    @Test
    @DisplayName("F: неверный CRC — null")
    public void parseFBadCrcReturnsNull() {
        byte[] frame = fFrame("00275", "00123", "00045", "01000", "02000",
                "01234", "00456", "00567", "00789", "00007", "12345678");
        frame[70] = (byte) (frame[70] + 1);

        assertNull(f().parse(frame));
    }

    @Test
    @DisplayName("F: короткий фрейм — null")
    public void parseFShortFrameReturnsNull() {
        assertNull(f().parse(new byte[50]));
    }

    @Test
    @DisplayName("F: обрезки 68/69/70 байт не читают CRC за границей массива")
    public void parseFTruncatedFrameDoesNotThrow() {
        for (int length = 68; length <= 70; length++) {
            final int frameLength = length;
            assertDoesNotThrow(() -> assertNull(f().parse(new byte[frameLength])), "length=" + length);
        }
    }

    @Test
    @DisplayName("F: не-цифра в поле температуры — маркер -99.99 °C(ERR) доезжает (баг №3 исправлен)")
    public void parseFBadTermField() {
        byte[] frame = fFrame("00X75", "00123", "00045", "01000", "02000",
                "01234", "00456", "00567", "00789", "00007", "12345678");

        AnswerValues av = f().parse(frame);

        assertNotNull(av);
        assertEquals(-99.99, av.getValues()[0]);
        assertEquals(" °C(ERR)", av.getUnits()[0]);
    }

    @Test
    @DisplayName("F: не-цифра в поле 1 — маркер 1(ERR), температура разобрана (баг №3 исправлен)")
    public void parseFBadField1() {
        byte[] frame = fFrame("00275", "0X123", "00045", "01000", "02000",
                "01234", "00456", "00567", "00789", "00007", "12345678");

        AnswerValues av = f().parse(frame);

        assertNotNull(av);
        assertEquals(275 * 275 * -0.0000006 - 275 * 0.0249 + 122.08, av.getValues()[0], 1e-9);
        assertEquals(-99.99, av.getValues()[1]);
        assertEquals(" 1(ERR)", av.getUnits()[1]);
    }

    // ------------------------------------------------------------------
    // Делегирование FULU/FULS парсерам
    // ------------------------------------------------------------------

    @Test
    @DisplayName("FULU: реестр делегирует парсеру (валидный фрейм 15 полей)")
    public void fuluDelegatesToParser() {
        StringBuilder sb = new StringBuilder();
        for (int i = 1; i <= 14; i++) {
            sb.append(String.format("%05d", i * 100)).append("\t");
        }
        sb.append("1234567\t\r");

        AnswerValues av = registry.getCommandList().getCommand("FULU").parse(sb.toString().getBytes());

        assertNotNull(av);
        assertEquals(15, av.getValues().length);
    }

    @Test
    @DisplayName("FULS: реестр делегирует парсеру (валидный фрейм 17 полей + SN + хвостовое)")
    public void fulsDelegatesToParser() {
        // Парсер требует ровно 19 полей (17 значений + SN + хвостовое), trim() съедает
        // хвостовую табуляцию, поэтому фрейм заканчивается полем, а не '\t'
        StringBuilder sb = new StringBuilder();
        for (int i = 1; i <= 17; i++) {
            sb.append(String.format("%03d", i)).append("\t");
        }
        sb.append("1234567").append("\t000");

        AnswerValues av = registry.getCommandList().getCommand("FULS").parse(sb.toString().getBytes());

        assertNotNull(av);
        assertEquals(18, av.getValues().length);
        assertEquals(1.234567E6, av.getValues()[17]);
        assertEquals(" SN", av.getUnits()[17]);
    }
}
