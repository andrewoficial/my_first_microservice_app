package org.example.protocols.arduino;

import org.example.services.pooling.answers.AnswerValues;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * Characterization разбора команды F FEE_BOARD. Два формата с общим конвертом
 * (≥71 байт, CRC в байте 70):
 * <ul>
 *   <li><b>классика</b> — фиксированные поля по 5 символов (SN 8 символов);</li>
 *   <li><b>мост</b> (плата сопряжения в режиме моста) — поля переменной длины,
 *   температура со знаком, хвостовые служебные поля; авто-детект по знаку
 *   в байте 1.</li>
 * </ul>
 * Совместимость со старым форматом обязательна; формат различается автоматически.
 */
class ArdFeeBrdMeterCommandRegistryTest {

    private final ArdFeeBrdMeterCommandRegistry registry =
            new ArdFeeBrdMeterCommandRegistry();

    private AnswerValues parseFResponse(byte[] frame) throws Exception {
        Method method = ArdFeeBrdMeterCommandRegistry.class
                .getDeclaredMethod("parseFResponse", byte[].class);
        method.setAccessible(true);
        return (AnswerValues) method.invoke(registry, frame);
    }

    /** Классический кадр: \x0E + 11 фиксированных полей + \t + CRC в байте 70. */
    private byte[] classicFrame() {
        int[][] fields = {{1, 5}, {7, 5}, {13, 5}, {19, 5}, {25, 5},
                {31, 5}, {37, 5}, {43, 5}, {49, 5}, {55, 5}};
        String[] values = {"02587", "04735", "03284", "01055", "00083",
                "00613", "00000", "04076", "01310", "00012"};
        byte[] f = new byte[71];
        f[0] = 0x0E;
        for (int i = 0; i < fields.length; i++) {
            byte[] raw = values[i].getBytes(StandardCharsets.US_ASCII);
            System.arraycopy(raw, 0, f, fields[i][0], raw.length);
        }
        // серийный номер (8 символов) в 61..68, табуляция в 69
        System.arraycopy("01000006".getBytes(StandardCharsets.US_ASCII), 0, f, 61, 8);
        f[69] = 0x09;
        f[70] = org.example.services.utilites.MyUtilities.calculateCRCforF(f);
        return f;
    }

    /** Кадр моста из лога COM92: поля переменной длины, температура со знаком. */
    private byte[] bridgeFrame(String temperature, String curOne) {
        String body = "\u000E" + temperature + "\t04735\t03284\t01055\t00083"
                + "\t613\t0\t4076\t1310\t12\t1000006\t" + '\u0015' + "\t\r";
        StringBuilder padded = new StringBuilder(body);
        while (padded.length() < 71) {
            padded.append("\t0");
        }
        byte[] f = padded.toString().getBytes(StandardCharsets.US_ASCII);
        f[70] = org.example.services.utilites.MyUtilities.calculateCRCforF(f);
        return f;
    }

    @Test
    @DisplayName("классика: фиксированные смещения разбираются")
    void classicParses() throws Exception {
        AnswerValues values = parseFResponse(classicFrame());
        assertNotNull(values);
        double[] expected = {25.87, 473.5, 3284.0, 10.55, 0.083,
                0.613, 0.0, 4.076, 1.31, 12.0, 1000006.0};
        for (int i = 0; i < expected.length; i++) {
            assertEquals(expected[i], values.getValues()[i], 0.001, "поле " + i);
        }
    }

    @Test
    @DisplayName("мост из лога COM92: поля переменной длины → те же значения")
    void bridgeParses() throws Exception {
        AnswerValues values = parseFResponse(bridgeFrame("+2587", "83"));
        assertNotNull(values);
        double[] expected = {25.87, 473.5, 3284.0, 10.55, 0.083,
                0.613, 0.0, 4.076, 1.31, 12.0, 1000006.0};
        for (int i = 0; i < expected.length; i++) {
            assertEquals(expected[i], values.getValues()[i], 0.001, "поле " + i);
        }
    }

    @Test
    @DisplayName("мост с отрицательной температурой тоже разбирается")
    void bridgeNegativeTemperature() throws Exception {
        AnswerValues values = parseFResponse(bridgeFrame("-2587", "83"));
        assertNotNull(values);
        assertEquals(-25.87, values.getValues()[0], 0.001);
    }

    @Test
    @DisplayName("классика и мост дают идентичные значения при одинаковых данных")
    void bothFormatsAgree() throws Exception {
        AnswerValues classic = parseFResponse(classicFrame());
        AnswerValues bridged = parseFResponse(bridgeFrame("+2587", "83"));
        assertEquals(classic.getValues().length, bridged.getValues().length);
        for (int i = 0; i < classic.getValues().length; i++) {
            assertEquals(classic.getValues()[i], bridged.getValues()[i], 0.001,
                    "поле " + i);
        }
    }

    @Test
    @DisplayName("авто-детект: мост с положительной температурой БЕЗ плюса тоже разбирается")
    void bridgeWithoutPlusSign() throws Exception {
        // классические смещения на таком ответе ломаются (поле 1 = "587	0") —
        // парсер должен упасть в классику и уйти в мост
        byte[] frame = bridgeFrame("2587", "83");
        AnswerValues values = parseFResponse(frame);
        assertNotNull(values);
        assertEquals(25.87, values.getValues()[0], 0.001);
    }

    @Test
    @DisplayName("авто-детект: мост с кривыми полями → null (не маскируется под классику)")
    void brokenBridgeGivesNull() throws Exception {
        byte[] frame = bridgeFrame("+2587", "83");
        // ломаем поле PresBM в зеркале: "04735" → "0473X"
        int idx = indexOf(frame, "04735".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        frame[idx + 4] = 'X';
        assertNull(parseFResponse(frame));
    }

    @Test
    @DisplayName("авто-детект: классика с '+' в поле температуры → классика не подходит, мост не подходит → null")
    void signedButNeitherFitsGivesNull() throws Exception {
        byte[] frame = bridgeFrame("+2587", "83");
        // '+' есть (детект моста), но ломаем хвостовое поле — мост вернёт null
        int idx = indexOf(frame, "613".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        frame[idx] = 'X';
        assertNull(parseFResponse(frame));
    }

    private static int indexOf(byte[] haystack, byte[] needle) {
        for (int i = 0; i <= haystack.length - needle.length; i++) {
            boolean found = true;
            for (int j = 0; j < needle.length; j++) {
                if (haystack[i + j] != needle[j]) {
                    found = false;
                    break;
                }
            }
            if (found) {
                return i;
            }
        }
        return -1;
    }

    @Test
    @DisplayName("CRC-промах → null (конверт защищён для обоих форматов)")
    void crcMismatchRejected() throws Exception {
        byte[] classic = classicFrame();
        classic[70] ^= 0x55;
        assertNull(parseFResponse(classic));

        byte[] bridged = bridgeFrame("+2587", "83");
        bridged[70] ^= 0x55;
        assertNull(parseFResponse(bridged));
    }

    @Test
    @DisplayName("слишком короткий ответ → null")
    void tooShortRejected() throws Exception {
        assertNull(parseFResponse(new byte[10]));
    }
}
