package org.example.protocols.devices.belead.emulation;

import org.example.protocols.belead.BeLeadCommandRegistry;
import org.example.services.pooling.answers.AnswerValues;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Эмулятор BeLead должен отдавать кадры, которые принимает штатный парсер.
 */
class BeLeadResponderTest {

    private BeLeadEmulator emulator;
    private BeLeadResponder responder;
    private BeLeadCommandRegistry registry;

    @BeforeEach
    void setUp() {
        emulator = new BeLeadEmulator();
        responder = new BeLeadResponder(emulator);
        registry = new BeLeadCommandRegistry();
    }

    @Test
    @DisplayName("getAllData: 27-байтный кадр (как у прибора) разбирается штатным парсером")
    void allDataRoundTrip() {
        emulator.setFirmwareMajor(3);
        emulator.setFirmwareMinor(7);
        emulator.setStatusWord(0x0040);
        emulator.setConcentrationPpm(12.5f);
        emulator.setTemperatureC(24.5f);
        emulator.setDetectorSignal(0x1234);
        emulator.setReferenceSignal(0x5678);
        emulator.setAbsorbance(0.25f);

        byte[] request = registry.buildReadCommand((byte) 0x01, null);
        byte[] response = responder.process(request);

        assertEquals(27, response.length);
        assertEquals((byte) 0xA5, response[0]);
        assertEquals((byte) 0x1A, response[1]);
        assertEquals(BeLeadResponder.REAL_ALL_DATA_PAYLOAD_LENGTH, response[2]);
        assertChecksum(response);

        AnswerValues values = registry.getCommandList().getCommand("getAllData").parse(response);
        assertNotNull(values);
        assertEquals(7, values.getCounter());
        assertEquals(3.7, values.getValues()[0], 1e-9);
        assertEquals("Detector Low", values.getUnits()[1]);
        assertEquals(12.5, values.getValues()[2], 1e-6);
        assertEquals(24.5, values.getValues()[3], 1e-6);
        assertEquals(0x1234, values.getValues()[4], 1e-9);
        assertEquals(0x5678, values.getValues()[5], 1e-9);
        assertEquals(0.25, values.getValues()[6], 1e-6);
    }

    @Test
    @DisplayName("getSimpleData: 23-байтный кадр разбирается штатным парсером")
    void simpleDataRoundTrip() {
        emulator.setConcentrationPpm(10.0f);
        emulator.setTemperatureC(21.5f);
        emulator.setSimpleHumidityPercent(45.0f);
        emulator.setAbsorbance(0.125f);

        byte[] response = responder.process(registry.buildReadCommand((byte) 0x06, null));

        assertEquals(23, response.length);
        assertChecksum(response);
        AnswerValues values = registry.getCommandList().getCommand("getSimpleData").parse(response);
        assertNotNull(values);
        assertEquals(4, values.getCounter());
        assertEquals(10.0, values.getValues()[0], 1e-6);
        assertEquals(21.5, values.getValues()[1], 1e-6);
        assertEquals(45.0, values.getValues()[2], 1e-6);
        assertEquals(0.125, values.getValues()[3], 1e-6);
    }

    @Test
    @DisplayName("searchBaudrate (RD id 0x13) тоже получает полный кадр")
    void searchBaudrateGetsAllData() {
        byte[] response = responder.process(registry.buildReadCommand((byte) 0x13, null));

        assertEquals(27, response.length);
        assertNotNull(registry.getCommandList().getCommand("getAllData").parse(response));
    }

    @Test
    @DisplayName("команда 13 05 (официальная утилита): DAT 55 байт, payload 48 little-endian")
    void readLiveTableCommand() {
        emulator.setStatusWord(0x0001);
        emulator.setConcentrationPpm(12.5f);
        emulator.setTemperatureC(24.5f);
        emulator.setSimpleHumidityPercent(45.0f);
        emulator.setAbsorbance(0.25f);
        emulator.setDetectorSignal(0x1234);
        emulator.setReferenceSignal(0x5678);

        // Точный кадр из живой сессии с официальной утилитой (2026-12-08, COM50):
        // A5 13 05 <9x payload> 10 1F 00 00 0E 0C — сумма 0x0EC полубайтами.
        byte[] request = {(byte) 0xA5, 0x13, 0x05, 0, 0, 0, 0, 0, 0, 0, 0,
                0x10, 0x1F, 0x00, 0x00, 0x0E, 0x0C};
        byte[] response = responder.process(request);

        // Парсер утилиты ждёт ровно 55 байт с DATA_LEN=0x30=48:
        // A5 1A 30 <48> 10 1F <2 байта суммы>.
        assertEquals(55, response.length);
        assertEquals((byte) 0x1A, response[1]);
        assertEquals(48, response[2] & 0xFF);
        assertChecksum(response);

        // Раскладка из декомпилированного timer_disp_Tick, little-endian.
        ByteBuffer payload = ByteBuffer.wrap(response).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(0x0001, payload.getInt(3) & 0xFFFF);            // StatusFlags
        assertEquals(12.5f, payload.getFloat(7), 1e-6);              // Concentration
        assertEquals(24.5f, payload.getFloat(11), 1e-6);             // Temperature
        assertEquals(45.0f, payload.getFloat(15), 1e-6);             // Humidity
        assertEquals(0.25f, payload.getFloat(19), 1e-6);             // Fa
        assertEquals(0x1234, payload.getShort(23) & 0xFFFF);         // MainVpp
        assertEquals(0x5678, payload.getShort(25) & 0xFFFF);         // RefVpp
        assertEquals((0x1234 - 100) & 0xFFFF, payload.getShort(27) & 0xFFFF); // MainMin
        assertEquals((0x1234 + 100) & 0xFFFF, payload.getShort(29) & 0xFFFF); // MainMax
        assertEquals((0x5678 - 100) & 0xFFFF, payload.getShort(31) & 0xFFFF); // RefMin
        assertEquals((0x5678 + 100) & 0xFFFF, payload.getShort(33) & 0xFFFF); // RefMax
    }

    @Test
    @DisplayName("конфиг-режим утилиты: 10 → ACK, 12 → DAT 153 (SensorConfig 146), 11 → ACK")
    void configModeFlow() {
        emulator.setGasType(2);
        byte[] enter = responder.process(new byte[]{(byte) 0xA5, 0x13, 0x10, 0, 0, 0, 0, 0,
                0, 0, 0, 0x10, 0x1F, 0x00, 0x00, 0x0F, 0x07});
        assertEquals(0x16, enter[1] & 0xFF);

        byte[] config = responder.process(new byte[]{(byte) 0xA5, 0x13, 0x12, 0, 0, 0, 0, 0,
                0, 0, 0, 0x10, 0x1F, 0x00, 0x00, 0x0F, 0x09});
        // Парсер утилиты ждёт ровно 153 байта с DATA_LEN=0x92=146.
        assertEquals(153, config.length);
        assertEquals(0x1A, config[1] & 0xFF);
        assertEquals(146, config[2] & 0xFF);
        assertChecksum(config);
        ByteBuffer payload = ByteBuffer.wrap(config).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(500418, payload.getInt(3));                // SensorNumber
        assertEquals(2, payload.getShort(9) & 0xFF);            // GasType (lo byte)
        assertEquals(200, payload.getInt(135));                 // fireware >= 150!
        assertEquals(38400, payload.getInt(139));               // baudRate

        // Раскладка нового парсера реестра: те же оффсеты, что ждёт утилита.
        AnswerValues values = registry.getCommandList().getCommand("readConfig").parse(config);
        assertNotNull(values);
        assertEquals(40, values.getCounter());
        assertEquals(500418.0, values.getValues()[0], 1e-6);
        assertEquals(2.0, values.getValues()[2], 1e-6);
        assertEquals(200.0, values.getValues()[35], 1e-6);
        assertEquals(38400.0, values.getValues()[36], 1e-6);

        byte[] exit = responder.process(new byte[]{(byte) 0xA5, 0x13, 0x11, 0, 0, 0, 0, 0,
                0, 0, 0, 0x10, 0x1F, 0x00, 0x00, 0x0F, 0x08});
        assertEquals(0x16, exit[1] & 0xFF);
    }

    @Test
    @DisplayName("тип газа из эмулятора попадает в конфиг (CH4/C3H8/C4H10)")
    void gasTypeReflectedInConfig() {
        emulator.setGasType(2);
        byte[] config = responder.process(new byte[]{(byte) 0xA5, 0x13, 0x12, 0, 0, 0, 0, 0,
                0, 0, 0, 0x10, 0x1F, 0x00, 0x00, 0x0F, 0x09});
        ByteBuffer payload = ByteBuffer.wrap(config).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(2, payload.getShort(9) & 0xFF);
        // заводской набор пропана из утилиты: aLow = 0.47618
        assertEquals(0.47618f, payload.getFloat(39), 1e-5);

        emulator.setGasType(1);
        config = responder.process(new byte[]{(byte) 0xA5, 0x13, 0x12, 0, 0, 0, 0, 0,
                0, 0, 0, 0x10, 0x1F, 0x00, 0x00, 0x0F, 0x09});
        payload = ByteBuffer.wrap(config).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(1, payload.getShort(9) & 0xFF);
        assertEquals(0.33371f, payload.getFloat(39), 1e-5);
    }

    @Test
    @DisplayName("readLive эмулятора разбирается новым парсером реестра (11 каналов)")
    void readLiveParsedByRegistry() {
        emulator.setStatusWord(0x0004);
        emulator.setConcentrationPpm(321.5f);
        emulator.setTemperatureC(25.4f);
        emulator.setSimpleHumidityPercent(41.0f);
        emulator.setAbsorbance(0.3f);
        emulator.setDetectorSignal(0x2222);
        emulator.setReferenceSignal(0x4444);

        byte[] response = responder.process(new byte[]{(byte) 0xA5, 0x13, 0x05, 0, 0, 0, 0, 0,
                0, 0, 0, 0x10, 0x1F, 0x00, 0x00, 0x0E, 0x0C});

        AnswerValues values = registry.getCommandList().getCommand("readLive").parse(response);
        assertNotNull(values);
        assertEquals(11, values.getCounter());
        assertEquals(0x0004, values.getValues()[0], 1e-6);
        assertEquals(321.5, values.getValues()[1], 1e-4);
        assertEquals(25.4, values.getValues()[2], 1e-4);
        assertEquals(41.0, values.getValues()[3], 1e-4);
        assertEquals(0.3, values.getValues()[4], 1e-6);
        assertEquals(0x2222, values.getValues()[5], 1e-6);
        assertEquals(0x4444, values.getValues()[6], 1e-6);
        assertEquals((0x2222 - 100) & 0xFFFF, values.getValues()[7], 1e-6);
        assertEquals((0x4444 + 100) & 0xFFFF, values.getValues()[10], 1e-6);
    }

    @Test
    @DisplayName("校零 обнуляет концентрацию, 校准 выставляет введённое значение (кадры COM50)")
    void zeroAndSpanChangeConcentration() {
        emulator.setConcentrationPpm(12.5f);

        // 校零: A5 15 02 … (кадр 23:45:00)
        byte[] zero = {(byte) 0xA5, 0x15, 0x02, 0, 0, 0, 0, 0, 0, 0, 0,
                0x10, 0x1F, 0x00, 0x00, 0x0E, 0x0B};
        byte[] ack = responder.process(zero);
        assertEquals(0x16, ack[1] & 0xFF);
        assertEquals(0.0f, emulator.getConcentrationPpm(), 1e-6);

        // 校准 газом 11 ppm: A5 15 03 + полубайты LE float 11.0 (кадр 23:45:25)
        byte[] span = {(byte) 0xA5, 0x15, 0x03, 0x00, 0x00, 0x00, 0x00, 0x03, 0x00,
                0x04, 0x01, 0x10, 0x1F, 0x00, 0x00, 0x0F, 0x04};
        ack = responder.process(span);
        assertEquals(0x16, ack[1] & 0xFF);
        assertEquals(11.0f, emulator.getConcentrationPpm(), 1e-4);
        assertEquals(11.0f, emulator.getLastSpanCalibrationPpm(), 1e-4);

        // И живой опрос тут же отдаёт новую концентрацию.
        byte[] response = responder.process(new byte[]{(byte) 0xA5, 0x13, 0x05, 0, 0, 0,
                0, 0, 0, 0, 0, 0x10, 0x1F, 0x00, 0x00, 0x0E, 0x0C});
        ByteBuffer payload = ByteBuffer.wrap(response).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(11.0f, payload.getFloat(7), 1e-4);
    }

    @Test
    @DisplayName("длинный кадр записи конфигурации (301 байт) собирается целиком")
    void longWriteConfigFrameAssembled() {
        byte[] frame = new byte[BeLeadRequestAssembler.HOST_LONG_WRITE_FRAME_LENGTH];
        frame[0] = (byte) 0xA5;
        frame[1] = 0x15;
        frame[2] = 0x03;
        // payload полубайтами
        for (int i = 3; i <= 294; i++) {
            frame[i] = (byte) (i % 16);
        }
        frame[295] = 0x10;
        frame[296] = 0x1F;
        frame[297] = 0x00;
        frame[298] = 0x00;
        frame[299] = 0x0F;
        frame[300] = 0x04;

        assertTrue(BeLeadRequestAssembler.looksLikeLongWriteFrame(frame));
        List<byte[]> frames = new BeLeadRequestAssembler().feed(frame);
        assertEquals(1, frames.size());
        assertEquals(301, frames.get(0).length);
    }

    @Test
    @DisplayName("расширенный payload getAllData: 39-байтный кадр тоже разбирается")
    void extendedAllDataFrame() {
        emulator.setAllDataPayloadLength(BeLeadResponder.ALL_DATA_PAYLOAD_LENGTH);

        byte[] response = responder.process(registry.buildReadCommand((byte) 0x01, null));

        assertEquals(39, response.length);
        assertEquals(BeLeadResponder.ALL_DATA_PAYLOAD_LENGTH, response[2]);
        assertChecksum(response);
        AnswerValues values = registry.getCommandList().getCommand("getAllData").parse(response);
        assertNotNull(values);
        assertEquals(7, values.getCounter());
        assertEquals(12.5, values.getValues()[2], 1e-6);
    }

    @Test
    @DisplayName("DLE-стаффинг: 0x10 в payload передаётся как 10 10 и распаковывается парсером")
    void dleStuffingEscapesPayloadBytes() {
        emulator.setDleStuffing(true);
        emulator.setDetectorSignal(0x1010);
        emulator.setReferenceSignal(0x1010);

        byte[] response = responder.process(registry.buildReadCommand((byte) 0x01, null));

        // 27 базовых байт + 4 экранированных (по два байта 0x10 в каждом сигнале).
        assertEquals(31, response.length);
        assertChecksum(response);
        assertEquals(BeLeadResponder.REAL_ALL_DATA_PAYLOAD_LENGTH, response[2]);
        AnswerValues values = registry.getCommandList().getCommand("getAllData").parse(response);
        assertNotNull(values);
        assertEquals(0x1010, values.getValues()[4], 1e-9);
        assertEquals(0x1010, values.getValues()[5], 1e-9);
    }

    @Test
    @DisplayName("без стаффинга кадр остаётся 27 байт, а 0x1010 не распаковывается")
    void dleStuffingCanBeDisabled() {
        emulator.setDleStuffing(false);
        emulator.setDetectorSignal(0x1010);
        emulator.setReferenceSignal(0x1010);

        byte[] response = responder.process(registry.buildReadCommand((byte) 0x01, null));

        assertEquals(27, response.length);
        assertChecksum(response);
        AnswerValues values = registry.getCommandList().getCommand("getAllData").parse(response);
        assertNotNull(values);
        assertEquals(0x1010, values.getValues()[4], 1e-9);
        assertEquals(0x1010, values.getValues()[5], 1e-9);
    }

    @Test
    @DisplayName("getSimpleData: байт длины 0x10 не путается с экранированным первым байтом")
    void simpleDataLengthByteIsNotUnescaped() {
        emulator.setDleStuffing(true);
        float stuffed = Float.intBitsToFloat(0x10101010);
        emulator.setConcentrationPpm(stuffed);

        byte[] response = responder.process(registry.buildReadCommand((byte) 0x06, null));

        // 23 базовых байта + 4 экранированных байта в первой float.
        assertEquals(27, response.length);
        assertEquals(0x10, response[2] & 0xFF);
        assertChecksum(response);
        AnswerValues values = registry.getCommandList().getCommand("getSimpleData").parse(response);
        assertNotNull(values);
        assertEquals((double) stuffed, values.getValues()[0], 0.0);
    }

    @Test
    @DisplayName("escape удваивает только 0x10")
    void escapeDoublesOnlyDle() {
        assertArrayEquals(new byte[]{0x10, 0x10, 0x20, 0x10, 0x10},
                BeLeadResponder.escape(new byte[]{0x10, 0x20, 0x10}));
        assertArrayEquals(new byte[]{0x01, 0x02},
                BeLeadResponder.escape(new byte[]{0x01, 0x02}));
    }

    @Test
    @DisplayName("setZero: ACK A5 16 10 1F CS")
    void setZeroAck() {
        byte[] response = responder.process(registry.buildWriteCommand((byte) 0x02, null));

        assertArrayEquals(new byte[]{(byte) 0xA5, 0x16, 0x10, 0x1F},
                Arrays.copyOf(response, 4));
        assertEquals(6, response.length);
        assertChecksum(response);
        AnswerValues values = registry.getCommandList().getCommand("setZero").parse(response);
        assertNotNull(values);
        assertEquals(1.0, values.getValues()[0], 1e-9);
    }

    @Test
    @DisplayName("setConc: полубайтовый float декодируется и запоминается")
    void setConcDecodesNibbles() {
        byte[] request = registry.getCommandList().getCommand("setConc")
                .build(Collections.singletonMap("value", 2.5f));

        byte[] response = responder.process(request);

        assertEquals(2.5f, emulator.getLastSpanCalibrationPpm(), 1e-6);
        assertEquals((byte) 0x16, response[1]);
    }

    @Test
    @DisplayName("setConc: сырые 4 байта float тоже поддерживаются")
    void setConcDecodesRawFloat() {
        byte[] raw = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN)
                .putFloat(7.25f).array();
        byte[] request = registry.buildWriteCommand((byte) 0x03, raw);

        responder.process(request);

        assertEquals(7.25f, emulator.getLastSpanCalibrationPpm(), 1e-6);
    }

    @Test
    @DisplayName("NAK: код ошибки доходит до парсера")
    void writeNak() {
        emulator.setWriteResponse(BeLeadEmulator.WriteResponse.NAK);
        emulator.setNakCode(3);

        byte[] response = responder.process(registry.buildWriteCommand((byte) 0x02, null));

        assertChecksum(response);
        AnswerValues values = registry.getCommandList().getCommand("setZero").parse(response);
        assertNotNull(values);
        assertEquals(-1.0, values.getValues()[0], 1e-9);
        assertTrue(values.getUnits()[0].contains("код 3"));
    }

    @Test
    @DisplayName("неизвестный id — NAK, а не молчание")
    void unknownIdNak() {
        byte[] response = responder.process(registry.buildReadCommand((byte) 0x42, null));

        assertEquals((byte) 0xA5, response[0]);
        assertEquals((byte) 0x19, response[1]);
        assertChecksum(response);
    }

    @Test
    @DisplayName("ручной ответ подменяет сгенерированный кадр")
    void manualResponseOverrides() {
        responder.setManualResponse(new byte[]{(byte) 0xA5, 0x16});
        try {
            byte[] response = responder.process(registry.buildReadCommand((byte) 0x01, null));
            assertArrayEquals(new byte[]{(byte) 0xA5, 0x16}, response);

            responder.setManualResponse(null);
            byte[] nak = responder.process(new byte[]{0x00});
            assertEquals((byte) 0xA5, nak[0]);
            assertEquals((byte) 0x19, nak[1]);
        } finally {
            responder.setManualResponse(null);
        }
    }

    @Test
    @DisplayName("описание запроса распознаёт команды для лога")
    void describeRequest() {
        assertEquals("getAllData",
                responder.describeRequest(registry.buildReadCommand((byte) 0x01, null)));
        assertEquals("getSimpleData",
                responder.describeRequest(registry.buildReadCommand((byte) 0x06, null)));
        assertEquals("setZero",
                responder.describeRequest(registry.buildWriteCommand((byte) 0x02, null)));
        assertTrue(responder.describeRequest(registry.buildWriteCommand((byte) 0x03, null))
                .startsWith("setConc"));
    }

    @Test
    @DisplayName("сборщик кадров склеивает разорванный serial-поток и отбрасывает мусор")
    void assemblerHandlesSplitAndJunk() {
        byte[] request = registry.buildReadCommand((byte) 0x01, null);
        BeLeadRequestAssembler assembler = new BeLeadRequestAssembler();

        assertTrue(assembler.feed(Arrays.copyOfRange(request, 0, 5)).isEmpty());
        List<byte[]> frames = assembler.feed(Arrays.copyOfRange(request, 5, request.length));
        assertEquals(1, frames.size());
        assertArrayEquals(request, frames.get(0));

        assembler.reset();
        byte[] junk = new byte[]{0x00, 0x11, 0x22};
        byte[] joined = new byte[junk.length + request.length * 2];
        System.arraycopy(junk, 0, joined, 0, junk.length);
        System.arraycopy(request, 0, joined, junk.length, request.length);
        System.arraycopy(request, 0, joined, junk.length + request.length, request.length);

        List<byte[]> two = assembler.feed(joined);
        assertEquals(2, two.size());
        assertArrayEquals(request, two.get(0));
        assertArrayEquals(request, two.get(1));
    }

    @Test
    @DisplayName("сборщик принимает кадр с нестандартной CS (важно для родной программы)")
    void assemblerToleratesChecksumVariance() {
        byte[] request = registry.buildReadCommand((byte) 0x01, null);
        request[16] ^= 0x0F;

        List<byte[]> frames = new BeLeadRequestAssembler().feed(request);

        assertEquals(1, frames.size());
        assertArrayEquals(request, frames.get(0));
    }

    private static void assertChecksum(byte[] frame) {
        int sum = 0;
        for (int i = 0; i < frame.length - 2; i++) {
            sum += frame[i] & 0xFF;
        }
        assertEquals(sum & 0xFFFF, ((frame[frame.length - 2] & 0xFF) << 8)
                | (frame[frame.length - 1] & 0xFF));
    }
}
