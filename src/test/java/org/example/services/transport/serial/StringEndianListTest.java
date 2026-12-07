package org.example.services.transport.serial;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

@DisplayName("StringEndianList: варианты терминатора строки")
class StringEndianListTest {

    @Test
    @DisplayName("Подписи для GUI и порядок вариантов")
    void displayNames() {
        assertEquals("Нет", StringEndianList.NO.getDisplayName());
        assertEquals("CR", StringEndianList.CR.getDisplayName());
        assertEquals("LF", StringEndianList.LF.getDisplayName());
        assertEquals("CR+LF", StringEndianList.CR_LF.getDisplayName());
        assertEquals("CR", StringEndianList.getNameLikeString(StringEndianList.CR.ordinal()));
    }

    @Test
    @DisplayName("Поиск индекса по байтам: NO/CR/LF/CR+LF и неизвестный")
    void indexOfBytes() {
        assertEquals(StringEndianList.NO.ordinal(), StringEndianList.indexOf(new byte[0]));
        assertEquals(StringEndianList.CR.ordinal(),
                StringEndianList.indexOf(new byte[]{'\r'}));
        assertEquals(StringEndianList.LF.ordinal(),
                StringEndianList.indexOf(new byte[]{'\n'}));
        assertEquals(StringEndianList.CR_LF.ordinal(),
                StringEndianList.indexOf("\r\n".getBytes(StandardCharsets.US_ASCII)));
        assertEquals(-1, StringEndianList.indexOf(null));
        assertEquals(-1, StringEndianList.indexOf(new byte[]{'X'}));
    }

    @Test
    @DisplayName("Байты терминатора")
    void bytes() {
        assertArrayEquals(new byte[0], StringEndianList.NO.getBytes());
        assertArrayEquals(new byte[]{'\r'}, StringEndianList.CR.getBytes());
        assertArrayEquals(new byte[]{'\n'}, StringEndianList.LF.getBytes());
        assertArrayEquals(new byte[]{'\r', '\n'}, StringEndianList.CR_LF.getBytes());
    }
}
