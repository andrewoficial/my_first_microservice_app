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
