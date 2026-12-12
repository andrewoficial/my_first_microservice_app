package org.example.protocols.devices.belead.emulation;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Characterization BeLeadResponder: разбор запросов, DAT/ACK/NAK-кадры,
 * DLE-стаффинг, ручной ответ. Правила сняты с реального кода и декомпилированной
 * утилиты SomeProgramm (см. javadoc респондера).
 */
class BeLeadResponderCharacterizationTest {

    private static final int START = 0xA5;
    private static final int RD = 0x13;
    private static final int WR = 0x15;
    private static final int ACK = 0x16;
    private static final int NAK = 0x19;
    private static final int DAT = 0x1A;
    private static final int DLE = 0x10;
    private static final int EOF = 0x1F;

    private final BeLeadEmulator emulator = new BeLeadEmulator();
    private final BeLeadResponder responder = new BeLeadResponder(emulator);

    /** Минимальный запрос: A5 TYPE id (респондер длину и CS не проверяет). */
    private static byte[] request(int type, int id) {
        return new byte[]{(byte) START, (byte) type, (byte) id};
    }

    /** Запрос с 8 байтами данных (как в 17-байтном кадре хоста). */
    private static byte[] requestWithData(int type, int id, byte[] data8) {
        byte[] req = new byte[11];
        req[0] = (byte) START;
        req[1] = (byte) type;
        req[2] = (byte) id;
        System.arraycopy(data8, 0, req, 3, 8);
        return req;
    }

    // ------------------------------------------------------------------
    // Мусорные запросы → NAK 1
    // ------------------------------------------------------------------

    @Test
    @DisplayName("null / короткий / без START → NAK с кодом 1")
    void garbageGetsNak1() {
        byte[] nak1 = responder.process(null);
        assertEquals(7, nak1.length);
        assertEquals(START, nak1[0] & 0xFF);
        assertEquals(NAK, nak1[1] & 0xFF);
        assertEquals(1, nak1[2] & 0xFF);
        assertEquals(DLE, nak1[3] & 0xFF);
        assertEquals(EOF, nak1[4] & 0xFF);

        assertArrayEquals(nak1, responder.process(new byte[]{(byte) START, (byte) RD}));
        byte[] alien = {0x55, 0x13, 0x01};
        assertArrayEquals(nak1, responder.process(alien));
    }

    // ------------------------------------------------------------------
    // Чтение данных
    // ------------------------------------------------------------------

    @Test
    @DisplayName("getAllData → DAT с 20-байтным payload, заголовок до стаффинга")
    void getAllData() {
        emulator.setFirmwareMajor(3);
        emulator.setFirmwareMinor(7);
        emulator.setStatusWord(0x1234);

        byte[] answer = responder.process(request(RD, 0x01));
        assertEquals(DAT, answer[1] & 0xFF);
        assertEquals(20, answer[2] & 0xFF);          // длина логическая
        assertEquals(3, answer[3] & 0xFF);           // fw major
        assertEquals(7, answer[4] & 0xFF);           // fw minor
        assertEquals(0x12, answer[5] & 0xFF);        // status big-endian: старший байт первым
        assertEquals(0x34, answer[6] & 0xFF);
        assertEquals(3 + 20 + 2 + 2, answer.length); // DAT-кадр целиком
        assertEquals(DLE, answer[answer.length - 4] & 0xFF);
        assertEquals(EOF, answer[answer.length - 3] & 0xFF);
    }

    @Test
    @DisplayName("searchBaudrate (id 0x13) отвечает тем же getAllData")
    void searchBaudrateUsesAllData() {
        byte[] answer = responder.process(request(RD, 0x13));
        assertEquals(20, answer[2] & 0xFF);
    }

    @Test
    @DisplayName("readLive → DAT 48 байт со status в первых 4")
    void readLive() {
        emulator.setStatusWord(0x0A0B0C0D);
        byte[] answer = responder.process(request(RD, 0x05));
        assertEquals(48, answer[2] & 0xFF);
        assertEquals(0x0D, answer[3] & 0xFF);
        assertEquals(0x0C, answer[4] & 0xFF);
    }

    @Test
    @DisplayName("getSimpleData → DAT 16 байт: conc, temp, humidity, absorbance")
    void getSimpleData() {
        emulator.setConcentrationPpm(12.5f);
        byte[] answer = responder.process(request(RD, 0x06));
        assertEquals(16, answer[2] & 0xFF);
        float conc = ByteBuffer.wrap(answer, 3, 4)
                .order(ByteOrder.LITTLE_ENDIAN).getFloat();
        assertEquals(12.5f, conc);
    }

    @Test
    @DisplayName("config enter/exit → ACK; config read → DAT 146")
    void configMode() {
        byte[] enter = responder.process(request(RD, 0x10));
        assertEquals(ACK, enter[1] & 0xFF);
        assertEquals(6, enter.length);

        byte[] exit = responder.process(request(RD, 0x11));
        assertEquals(ACK, exit[1] & 0xFF);

        byte[] read = responder.process(request(RD, 0x12));
        assertEquals(146, read[2] & 0xFF);
    }

    @Test
    @DisplayName("неизвестный id при чтении → NAK 1")
    void unknownReadId() {
        byte[] answer = responder.process(request(RD, 0x77));
        assertEquals(NAK, answer[1] & 0xFF);
        assertEquals(1, answer[2] & 0xFF);
    }

    // ------------------------------------------------------------------
    // Запись: setZero / setConc
    // ------------------------------------------------------------------

    @Test
    @DisplayName("setZero: датчик обнуляется, калибровка сбрасывается, ответ ACK")
    void setZero() {
        emulator.setConcentrationPpm(50f);
        emulator.setLastSpanCalibrationPpm(100f);

        byte[] answer = responder.process(request(WR, 0x02));
        assertEquals(ACK, answer[1] & 0xFF);
        assertEquals(0f, emulator.getConcentrationPpm());
        assertTrue(Float.isNaN(emulator.getLastSpanCalibrationPpm()));
    }

    @Test
    @DisplayName("setConc с полубайтовым расширением float (как в реестре команд)")
    void setConcNibbleExpanded() {
        // 100.0f little-endian = 00 00 C8 42 → полубайты 00 00 / 00 00 / C0 08 / 40 02
        byte[] data = {0x00, 0x00, 0x00, 0x00, 0x0C, 0x08, 0x04, 0x02};
        byte[] answer = responder.process(requestWithData(WR, 0x03, data));
        assertEquals(ACK, answer[1] & 0xFF);
        assertEquals(100.0f, emulator.getConcentrationPpm());
        assertEquals(100.0f, emulator.getLastSpanCalibrationPpm());
    }

    @Test
    @DisplayName("setConc с сырыми 4 байтами float")
    void setConcRawFloat() {
        // 42.0f LE = 00 00 00 42; байты 7..10 делаем > 0x0F → сырой режим
        byte[] data = {0x00, 0x00, 0x28, 0x42, 0x50, 0x50, 0x50, 0x50};
        byte[] answer = responder.process(requestWithData(WR, 0x03, data));
        assertEquals(ACK, answer[1] & 0xFF);
        assertEquals(42.0f, emulator.getConcentrationPpm());
    }

    @Test
    @DisplayName("WriteResponse.NAK: запись отвечает NAK с кодом панели")
    void writeResponseNak() {
        emulator.setWriteResponse(BeLeadEmulator.WriteResponse.NAK);
        emulator.setNakCode(7);
        byte[] answer = responder.process(request(WR, 0x02));
        assertEquals(NAK, answer[1] & 0xFF);
        assertEquals(7, answer[2] & 0xFF);
    }

    // ------------------------------------------------------------------
    // Ручной ответ
    // ------------------------------------------------------------------

    @Test
    @DisplayName("manualResponse возвращается клоном на любой запрос")
    void manualResponseWins() {
        byte[] manual = {0x01, 0x02, 0x03};
        responder.setManualResponse(manual);

        byte[] answer = responder.process(request(RD, 0x01));
        assertArrayEquals(manual, answer);

        // мутация исходного массива не влияет на сохранённый ответ
        manual[0] = 0x7F;
        assertArrayEquals(new byte[]{0x01, 0x02, 0x03}, responder.process(null));
    }

    // ------------------------------------------------------------------
    // DLE-стаффинг
    // ------------------------------------------------------------------

    @Test
    @DisplayName("escape удваивает DLE в данных")
    void escapeDoublesDle() {
        byte[] escaped = BeLeadResponder.escape(new byte[]{0x10, 0x1A, 0x10});
        assertArrayEquals(new byte[]{0x10, 0x10, 0x1A, 0x10, 0x10}, escaped);
    }

    @Test
    @DisplayName("без стаффинга кадр не раздувается; со стаффингом — длина растёт, заголовок логический")
    void dataFrameWithStuffing() {
        byte[] payload = {0x10, 0x05};

        emulator.setDleStuffing(false);
        byte[] plain = responder.dataFrame(payload);
        assertEquals(3 + 2 + 2 + 2, plain.length);
        assertEquals(2, plain[2] & 0xFF);   // длина логическая
        assertEquals(0x10, plain[3] & 0xFF);

        emulator.setDleStuffing(true);
        byte[] stuffed = responder.dataFrame(payload);
        assertEquals(3 + 3 + 2 + 2, stuffed.length);
        assertEquals(2, stuffed[2] & 0xFF); // заголовок — по-прежнему 2
        assertEquals(0x10, stuffed[3] & 0xFF);
        assertEquals(0x10, stuffed[4] & 0xFF); // DLE задвоен
        assertEquals(0x05, stuffed[5] & 0xFF);
    }

    // ------------------------------------------------------------------
    // decodeSpanPpm
    // ------------------------------------------------------------------

    @Test
    @DisplayName("decodeSpanPpm: короткий запрос → null")
    void decodeSpanPpmShort() {
        assertNull(BeLeadResponder.decodeSpanPpm(new byte[5]));
    }

    // ------------------------------------------------------------------
    // describeRequest
    // ------------------------------------------------------------------

    @Test
    @DisplayName("describeRequest: человекочитаемые имена команд")
    void describeRequestNames() {
        assertEquals("getAllData", responder.describeRequest(request(RD, 0x01)));
        assertEquals("getSimpleData", responder.describeRequest(request(RD, 0x06)));
        assertEquals("readLive (0x05, утилита SomeProgramm)",
                responder.describeRequest(request(RD, 0x05)));
        assertEquals("configMode enter (0x10)",
                responder.describeRequest(request(RD, 0x10)));
        assertEquals("setZero", responder.describeRequest(request(WR, 0x02)));
        assertTrue(responder.describeRequest(request(WR, 0x77))
                .startsWith("cmd=0x15 id=0x77"));
        assertEquals("неизвестный кадр", responder.describeRequest(new byte[1]));
    }
}
