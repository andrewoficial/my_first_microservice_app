package org.example.device.protArdMipexEmu;

import org.example.device.command.SingleCommand;
import org.example.services.AnswerStorage;
import org.example.services.AnswerValues;
import org.example.services.SpringContextHolder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationContext;

import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Characterization-тесты реестра ARD_MIPEX_EMU: билдеры и парсеры без COM-порта,
 * Spring-контекста и файлов. Странности фиксируются, production-код не меняется.
 */
class ArdMipexEmuCommandRegistryCharacterizationTest {

    private final ArdMipexEmuCommandRegistry registry = new ArdMipexEmuCommandRegistry();

    @AfterEach
    void resetSpringContext() throws Exception {
        Field field = SpringContextHolder.class.getDeclaredField("applicationContext");
        field.setAccessible(true);
        field.set(null, null);
    }

    private SingleCommand cmd(String name) {
        SingleCommand command = registry.getCommandList().getCommand(name);
        assertNotNull(command, name);
        return command;
    }

    private static byte[] ascii(String text) {
        return text.getBytes(StandardCharsets.US_ASCII);
    }

    private static String text(byte[] bytes) {
        return new String(bytes, StandardCharsets.US_ASCII);
    }

    /** Кадр F на 71 байт: 11 фиксированных полей, разделители и CRC в байте 70. */
    private static byte[] validF() {
        int[][] fields = {{1, 5}, {7, 5}, {13, 5}, {19, 5}, {25, 5}, {31, 5},
                {37, 5}, {43, 5}, {49, 5}, {55, 5}, {61, 8}};
        String[] values = {"00000", "00001", "00002", "00003", "00004", "00005",
                "00006", "00007", "00008", "00009", "00001234"};
        byte[] frame = new byte[71];
        Arrays.fill(frame, (byte) 0x09);
        for (int i = 0; i < fields.length; i++) {
            byte[] digits = ascii(values[i]);
            System.arraycopy(digits, 0, frame, fields[i][0], digits.length);
        }
        frame[70] = org.example.utilites.MyUtilities.calculateCRCforF(frame);
        return frame;
    }

    @Test
    @DisplayName("реестр: 40 команд, ожидаемые длины ответов и базовые тела")
    void registryShape() {
        assertEquals(40, registry.getCommandList().getCommandPool().size());
        assertEquals(72, cmd("F").getExpectedBytes());
        assertEquals(3, cmd("@").getExpectedBytes());
        assertEquals(20, cmd("F?").getExpectedBytes());
        assertEquals(10, cmd("%**").getExpectedBytes());
        assertArrayEquals(ascii("FMOD 0002"), cmd("FMOD").getBaseBody());
        assertArrayEquals(ascii("S08500000"), cmd("S085").getBaseBody());
        assertArrayEquals(ascii("!0203"), cmd("!").getBaseBody());
        assertNull(registry.getCommandList().getCommand("unknown"));
    }

    @Test
    @DisplayName("аргументные билдеры: значения по умолчанию и отсечение 0..9999 / 0..99999")
    void argumentBuilders() {
        assertArrayEquals(ascii("FMOD 0002"), cmd("FMOD").build(Map.of()));
        assertArrayEquals(ascii("CMOD 0006"), cmd("CMOD").build(Map.of()));
        assertArrayEquals(ascii("TMOD 0305"), cmd("TMOD").build(Map.of()));
        assertArrayEquals(ascii("S08500000"), cmd("S085").build(Map.of()));
        assertArrayEquals(ascii("!0203"), cmd("!").build(Map.of()));

        assertArrayEquals(ascii("FMOD 9999"), cmd("FMOD").build(Map.of("value", 100000)));
        assertArrayEquals(ascii("TMOD 9999"), cmd("TMOD").build(Map.of("value", 100000)));
    }

    @Test
    @DisplayName("аргументные билдеры: отрицательное значение отклоняется валидатором")
    void argumentValidation() {
        assertThrows(IllegalArgumentException.class, () -> cmd("FMOD").build(Map.of("value", -1)));
        assertThrows(IllegalArgumentException.class, () -> cmd("TMOD").build(Map.of("value", -5)));
        assertThrows(IllegalArgumentException.class, () -> cmd("S085").build(Map.of("value", -1)));
        assertArrayEquals(ascii("S08599999"), cmd("S085").build(Map.of("value", 1234567)));
        assertArrayEquals(ascii("!9999"), cmd("!").build(Map.of("value", 99999)));
    }

    @Test
    @DisplayName("F: валидный кадр даёт 11 значений; Term переводится по полиному")
    void parseValidF() {
        AnswerValues values = cmd("F").parse(validF());

        assertNotNull(values);
        assertEquals(11, values.getValues().length);
        assertEquals(93.116, values.getValues()[0], 0.0001);
        assertEquals(1.0, values.getValues()[1]);
        assertEquals(2.0, values.getValues()[2]);
        assertEquals(" °C", values.getUnits()[0]);
        assertEquals(" SN", values.getUnits()[10]);
        assertEquals(1234.0, values.getValues()[10]);
        assertEquals(-1, values.getDirection());
    }

    @Test
    @DisplayName("F: направление берётся из AnswerStorage, если Spring-контекст доступен")
    void parseFSetsDirectionFromStorage() throws Exception {
        AnswerStorage storage = mock(AnswerStorage.class);
        when(storage.getTabByIdent("1234")).thenReturn(3);
        ApplicationContext context = mock(ApplicationContext.class);
        when(context.getBean(AnswerStorage.class)).thenReturn(storage);
        Field field = SpringContextHolder.class.getDeclaredField("applicationContext");
        field.setAccessible(true);
        field.set(null, context);

        AnswerValues values = cmd("F").parse(validF());

        assertNotNull(values);
        assertEquals(3, values.getDirection());
    }

    @Test
    @DisplayName("F: короткий кадр, битой CRC и нецифровое поле дают null")
    void parseFRejectsBadFrames() {
        assertNull(cmd("F").parse(new byte[70]));

        byte[] badCrc = validF();
        badCrc[70] ^= 0x01;
        assertNull(cmd("F").parse(badCrc));

        byte[] badField = validF();
        badField[7] = 'X';
        assertNull(cmd("F").parse(badField));
    }

    @Test
    @DisplayName("F?: цифровой код и имена MIPEX; пустой ответ — null")
    void parseModeOrText() {
        assertEquals(2.0, cmd("F?").parse(ascii("0002")).getValues()[0]);
        assertEquals(" mode", cmd("F?").parse(ascii("0002")).getUnits()[0]);

        AnswerValues mipex2 = cmd("F?").parse(ascii("MIPEX\tII"));
        assertEquals(2.0, mipex2.getValues()[0]);
        assertEquals(" MIPEX II", mipex2.getUnits()[0]);
        assertEquals(3.0, cmd("F?").parse(ascii("MIPEX-14")).getValues()[0]);
        assertEquals(0.0, cmd("F?").parse(ascii("other")).getValues()[0]);
        assertNull(cmd("F?").parse(ascii("   ")));
    }

    @Test
    @DisplayName("парсеры текста: GMCV, SREV?, SRAL?, %**, OK/Toggle/URTS")
    void textParsers() {
        assertEquals(12.5, cmd("GMCV").parse(ascii("12.5 V")).getValues()[0]);
        assertEquals(1.0, cmd("GMCV").parse(ascii("OK")).getValues()[0]);
        assertNull(cmd("GMCV").parse(ascii("")));

        AnswerValues rev = cmd("SREV?").parse(ascii("v1.2"));
        assertEquals(4.0, rev.getValues()[0]);
        assertEquals(" v1.2", rev.getUnits()[0]);

        assertEquals(123.0, cmd("SRAL?").parse(ascii("SN-00123")).getValues()[0]);
        assertNull(cmd("SRAL?").parse(ascii("no digits")));
        assertEquals(7.0, cmd("%**").parse(ascii("address 7")).getValues()[0]);
        assertEquals(" addr", cmd("%**").parse(ascii("address 7")).getUnits()[0]);
        assertEquals(0.0, cmd("%**").parse(ascii("no digits")).getValues()[0]);

        assertEquals(1.0, cmd("SUCU").parse(ascii("ShowUnknownCommands T")).getValues()[0]);
        assertEquals(" ShowUnknownCommands", cmd("SUCU").parse(ascii("ShowUnknownCommands T")).getUnits()[0]);
        assertEquals(0.0, cmd("SKCU").parse(ascii("ShowKnownCommands F")).getValues()[0]);
        assertEquals(1.0, cmd("URTS1").parse(ascii("Events on UART1 will be showed:T")).getValues()[0]);
        assertEquals(0.0, cmd("URTS2").parse(ascii("showed: F")).getValues()[0]);
        assertEquals(0.0, cmd("URTS3").parse(ascii("nothing")).getValues()[0]);
    }

    @Test
    @DisplayName("CCS: F-кадр, последняя 4–5-значная метка и OK-fallback")
    void parseCcs() {
        assertNotNull(cmd("CCS").parse(validF()));
        AnswerValues concentration = cmd("CCS").parse(ascii("a 1234 b 5678"));
        assertEquals(5678.0, concentration.getValues()[0]);
        assertEquals(" C1", concentration.getUnits()[0]);
        assertNull(cmd("CCS").parse(ascii("")));
        assertEquals(0.0, cmd("CCS").parse(ascii("nothing")).getValues()[0]);
    }

    @Test
    @DisplayName("@: двухбайтовое big-endian значение и отсечение CR; короткие ответы — null")
    void parseAt() {
        AnswerValues values = cmd("@").parse(new byte[]{0x12, 0x34, 0x0D});
        assertEquals(4660.0, values.getValues()[0]);
        assertEquals(" C1 (@)", values.getUnits()[0]);

        assertEquals(4660.0, cmd("@").parse(new byte[]{0x12, 0x34}).getValues()[0]);
        assertNull(cmd("@").parse(new byte[]{0x12}));
        assertNull(cmd("@").parse(new byte[]{0x12, 0x0D}));
        assertNull(cmd("@").parse(null));
    }

    @Test
    @DisplayName("parseOkOrText: OK → 1, прочее → 0, длинный текст режется до 80 символов")
    void parseOkOrText() {
        assertEquals(1.0, cmd("LOG").parse(ascii("OK")).getValues()[0]);
        assertEquals(1.0, cmd("LOG").parse(ascii("OK, enabled")).getValues()[0]);
        assertEquals(0.0, cmd("LOG").parse(ascii("error")).getValues()[0]);
        assertNull(cmd("LOG").parse(ascii("\r\n\0")));

        String longText = "X".repeat(100);
        AnswerValues truncated = cmd("LOG").parse(ascii(longText));
        assertEquals(0.0, truncated.getValues()[0]);
        assertEquals(" " + longText.substring(0, 80) + "…", truncated.getUnits()[0]);
        assertEquals(82, truncated.getUnits()[0].length());
    }
}
