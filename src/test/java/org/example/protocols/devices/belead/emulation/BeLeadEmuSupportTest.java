package org.example.protocols.devices.belead.emulation;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Characterization текстовых утилит панели эмуляции BeLead: разбор hex,
 * hex-дамп, ограниченный лог. Правила сняты с панели как есть.
 */
class BeLeadEmuSupportTest {

    // ------------------------------------------------------------------
    // parseHex
    // ------------------------------------------------------------------

    @Test
    @DisplayName("parseHex: простая пара байтов")
    void parseHexSimple() {
        assertArrayEquals(new byte[]{(byte) 0xA5, 0x13}, BeLeadEmuSupport.parseHex("A513"));
    }

    @Test
    @DisplayName("parseHex: регистр не важен")
    void parseHexCaseInsensitive() {
        assertArrayEquals(new byte[]{0x3C, (byte) 0xAB}, BeLeadEmuSupport.parseHex("3cab"));
        assertArrayEquals(new byte[]{0x3C, (byte) 0xAB}, BeLeadEmuSupport.parseHex("3CAB"));
    }

    @Test
    @DisplayName("parseHex: разделители пробелы/запятые/точка с запятой/подчёркивания")
    void parseHexSeparators() {
        byte[] expected = {0x10, 0x1F, 0x02};
        assertArrayEquals(expected, BeLeadEmuSupport.parseHex("10 1F 02"));
        assertArrayEquals(expected, BeLeadEmuSupport.parseHex("10,1F,02"));
        assertArrayEquals(expected, BeLeadEmuSupport.parseHex("10;1F;02"));
        assertArrayEquals(expected, BeLeadEmuSupport.parseHex("10_1F_02"));
        assertArrayEquals(expected, BeLeadEmuSupport.parseHex(" 10  1F  02 "));
    }

    @Test
    @DisplayName("parseHex: пустая и null → пустой массив")
    void parseHexEmpty() {
        assertEquals(0, BeLeadEmuSupport.parseHex("").length);
        assertEquals(0, BeLeadEmuSupport.parseHex(null).length);
        assertEquals(0, BeLeadEmuSupport.parseHex("   ").length);
    }

    @Test
    @DisplayName("parseHex: нечётная длина и не-hex символы → IllegalArgumentException")
    void parseHexErrors() {
        assertThrows(IllegalArgumentException.class,
                () -> BeLeadEmuSupport.parseHex("A5131"));
        assertThrows(IllegalArgumentException.class,
                () -> BeLeadEmuSupport.parseHex("ZZ"));
        assertThrows(IllegalArgumentException.class,
                () -> BeLeadEmuSupport.parseHex("A5 1"));
    }

    // ------------------------------------------------------------------
    // hex
    // ------------------------------------------------------------------

    @Test
    @DisplayName("hex: байты через пробел, старший полубайт первым")
    void hexDump() {
        assertEquals("A5 13 01", BeLeadEmuSupport.hex(new byte[]{(byte) 0xA5, 0x13, 1}));
        assertEquals("00 FF 05", BeLeadEmuSupport.hex(new byte[]{0, (byte) 0xFF, 5}));
    }

    @Test
    @DisplayName("hex: пустой массив → пустая строка")
    void hexDumpEmpty() {
        assertEquals("", BeLeadEmuSupport.hex(new byte[0]));
    }

    // ------------------------------------------------------------------
    // RingLog
    // ------------------------------------------------------------------

    @Test
    @DisplayName("лог: строки через \\n в порядке добавления")
    void ringLogAccumulates() {
        BeLeadEmuSupport.RingLog log = new BeLeadEmuSupport.RingLog(5);
        log.add("первая");
        log.add("вторая");
        assertEquals("первая\nвторая", log.asText());
        assertEquals(2, log.size());
    }

    @Test
    @DisplayName("лог: вытеснение старых строк при переполнении")
    void ringLogEvictsOldLines() {
        BeLeadEmuSupport.RingLog log = new BeLeadEmuSupport.RingLog(3);
        for (int i = 1; i <= 5; i++) {
            log.add("строка " + i);
        }
        assertEquals(3, log.size());
        assertEquals("строка 3\nстрока 4\nстрока 5", log.asText());
    }

    @Test
    @DisplayName("лог: add возвращает актуальный текст")
    void ringLogAddReturnsText() {
        BeLeadEmuSupport.RingLog log = new BeLeadEmuSupport.RingLog(2);
        assertEquals("a", log.add("a"));
        assertEquals("a\nb", log.add("b"));
    }
}
