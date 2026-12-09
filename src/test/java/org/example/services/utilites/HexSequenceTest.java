package org.example.services.utilites;

import org.junit.jupiter.api.DisplayName;
import org.example.core.utilites.HexSequence;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class HexSequenceTest {

    @Test
    @DisplayName("HEX-строка принимает пробелы, 0x, запятые и слитную запись")
    void parsesCommonFormats() {
        assertArrayEquals(new byte[]{0x01, 0x00, 0x0A}, HexSequence.parse("01 00 0A"));
        assertArrayEquals(new byte[]{0x01, 0x00, 0x0A}, HexSequence.parse("0x01, 0x00, 0x0A"));
        assertArrayEquals(new byte[]{0x01, 0x00, 0x0A}, HexSequence.parse("01000A"));
        assertArrayEquals(new byte[]{(byte) 0xFF, 0x02}, HexSequence.parse("FF,02"));
    }

    @Test
    @DisplayName("Пустая строка даёт пустой массив")
    void emptyInput() {
        assertArrayEquals(new byte[0], HexSequence.parse(""));
        assertArrayEquals(new byte[0], HexSequence.parse("   \n"));
        assertArrayEquals(new byte[0], HexSequence.parse(null));
    }

    @Test
    @DisplayName("Нечётная группа и мусорные символы отвергаются с понятной ошибкой")
    void rejectsOddGroupAndGarbage() {
        assertThrows(IllegalArgumentException.class, () -> HexSequence.parse("01 0"));
        assertThrows(IllegalArgumentException.class, () -> HexSequence.parse("ABC"));
        assertThrows(IllegalArgumentException.class, () -> HexSequence.parse("01 ZZ"));
    }

    @Test
    @DisplayName("Печать режет ответ по 16 байт и не зависит от знака byte")
    void formatsLines() {
        byte[] data = new byte[17];
        data[0] = (byte) 0xFF;
        data[16] = 0x01;
        assertEquals("FF 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00\n01",
                HexSequence.format(data, data.length));
        assertEquals("", HexSequence.format(null, 0));
        assertEquals("FF", HexSequence.format(new byte[]{(byte) 0xFF}, 1));
    }
}
