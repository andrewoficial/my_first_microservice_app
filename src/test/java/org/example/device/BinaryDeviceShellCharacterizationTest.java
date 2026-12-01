package org.example.device;

import com.fazecast.jSerialComm.SerialPort;
import org.example.protocols.command.SingleCommand;
import org.example.device.protBelead.BeLead;
import org.example.device.protBelead.BeLeadCommandRegistry;
import org.example.device.protCubic.Cubic;
import org.example.device.protCubic.CubicCommandRegistry;
import org.example.device.protDynament.Dynament;
import org.example.device.protDynament.DynamentCommandRegistry;
import org.example.device.protFnirsiDps150.FNIRSI_DPS150;
import org.example.device.protFnirsiDps150.FnirsiDps150CommandRegistry;
import org.example.device.protTt5166.TT5166;
import org.example.device.protTt5166.TT5166CommandRegistry;
import org.example.services.AnswerValues;
import org.example.services.transport.serial.BaudRatesList;
import org.example.services.transport.serial.DataBitsList;
import org.example.services.transport.serial.ParityList;
import org.example.services.transport.serial.StopBitsList;
import org.example.services.transport.serial.StringEndianList;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

/**
 * Characterization «оболочек» бинарных устройств: одна сетка на FNIRSI, TT5166,
 * BeLead, Dynament и Cubic. Реестры и их парсеры уже покрыты отдельными тестами,
 * здесь фиксируется поведение самих классов устройств: диспетчеризация команд,
 * сопоставление ответа с raw-кадром, fallback-ветки и параметры порта.
 * COM-порт подставляется моком, поиск бодрейта ( sleeps ) не вызывается.
 */
class BinaryDeviceShellCharacterizationTest {

    private record PortParams(DataBitsList dataBits, ParityList parity, BaudRatesList baudRate,
                              StopBitsList stopBit, StringEndianList endian, long millisLimit,
                              long repeatWait) {
    }

    private record Case(String name,
                        Supplier<SomeDevice> factory,
                        Function<SerialPort, SomeDevice> portFactory,
                        Function<SomeDevice, List<byte[]>> frames,
                        BiConsumer<SomeDevice, byte[]> setRaw,
                        BiConsumer<SomeDevice, String> setReceived,
                        List<String> dispatchable,
                        List<String> knownButNotDispatched,
                        List<String> invalidCommands,
                        String happyCommand,
                        byte[] happyResponse,
                        double happyValue,
                        boolean hexFallback,
                        int prefixLength,
                        Map<String, byte[]> prefixOverrides,
                        PortParams port) {
        @Override
        public String toString() {
            return name;
        }
    }

    private static byte[] leFloat(float value) {
        return ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putFloat(value).array();
    }

    private static byte[] fnirsiResponse(byte type, byte[] data) {
        byte[] frame = new byte[5 + data.length];
        frame[0] = (byte) 0xF0;
        frame[1] = (byte) 0xA1;
        frame[2] = type;
        frame[3] = (byte) data.length;
        System.arraycopy(data, 0, frame, 4, data.length);
        frame[frame.length - 1] = new FnirsiDps150CommandRegistry().calculateChecksum(frame);
        return frame;
    }

    private static byte[] modbusResponse(byte[] data) {
        byte[] frame = new byte[3 + data.length + 2];
        frame[0] = 0x01;
        frame[1] = 0x03;
        frame[2] = (byte) data.length;
        System.arraycopy(data, 0, frame, 3, data.length);
        int crc = new TT5166CommandRegistry().calculateModbusCRC(frame, 0, frame.length - 2);
        frame[frame.length - 2] = (byte) crc;
        frame[frame.length - 1] = (byte) (crc >> 8);
        return frame;
    }

    private static byte[] beleadResponse(byte[] payload) {
        byte[] frame = new byte[3 + payload.length + 4];
        frame[0] = (byte) 0xA5;
        frame[1] = 0x1A;
        frame[2] = (byte) payload.length;
        System.arraycopy(payload, 0, frame, 3, payload.length);
        frame[3 + payload.length] = 0x10;
        frame[4 + payload.length] = 0x1F;
        int sum = 0;
        for (int i = 0; i < frame.length - 2; i++) {
            sum += frame[i] & 0xFF;
        }
        frame[frame.length - 2] = (byte) (sum >> 8);
        frame[frame.length - 1] = (byte) sum;
        return frame;
    }

    private static byte[] dynamentResponse(byte[] payload) {
        byte[] frame = new byte[3 + payload.length + 4];
        frame[0] = 0x10;
        frame[1] = 0x1A;
        frame[2] = (byte) payload.length;
        System.arraycopy(payload, 0, frame, 3, payload.length);
        frame[3 + payload.length] = 0x10;
        frame[4 + payload.length] = 0x1F;
        byte[] cs = new DynamentCommandRegistry()
                .calculateChecksum(Arrays.copyOf(frame, frame.length - 2));
        frame[frame.length - 2] = cs[0];
        frame[frame.length - 1] = cs[1];
        return frame;
    }

    private static byte[] cubicResponse(int length, int command, byte[] data) {
        byte[] frame = new byte[3 + data.length + 1];
        frame[0] = 0x16;
        frame[1] = (byte) length;
        frame[2] = (byte) command;
        System.arraycopy(data, 0, frame, 3, data.length);
        frame[frame.length - 1] = new CubicCommandRegistry()
                .calculateChecksum(Arrays.copyOf(frame, frame.length - 1));
        return frame;
    }

    private static byte[] beleadPayload() {
        byte[] payload = new byte[16];
        System.arraycopy(leFloat(12.5f), 0, payload, 0, 4);
        System.arraycopy(leFloat(24.5f), 0, payload, 4, 4);
        System.arraycopy(leFloat(50.0f), 0, payload, 8, 4);
        System.arraycopy(leFloat(0.25f), 0, payload, 12, 4);
        return payload;
    }

    private static byte[] dynamentPayload() {
        byte[] payload = new byte[20];
        payload[0] = 1;
        payload[1] = 2;
        payload[3] = 0x40;
        System.arraycopy(leFloat(12.5f), 0, payload, 4, 4);
        System.arraycopy(leFloat(24.5f), 0, payload, 8, 4);
        System.arraycopy(leFloat(0.25f), 0, payload, 16, 4);
        return payload;
    }

    private static Stream<Case> cases() {
        return Stream.of(
                new Case("FNIRSI_DPS150", FNIRSI_DPS150::new, FNIRSI_DPS150::new,
                        device -> ((FNIRSI_DPS150) device).getBytesToSend(),
                        (device, raw) -> ((NonAscii) device).setRawCommand(raw),
                        (device, answer) -> ((FNIRSI_DPS150) device).setReceived(answer),
                        List.of("getModel", "getSwVersion", "getHwVersion", "getVin",
                                "getLimitVout", "getLimitCurrent", "getPower", "getTemp", "getOutput", "getBrightness",
                                "getDump", "setVout 12.5", "setIout 1.5", "setOutput 1",
                                "setBrightness 10"),
                        List.of("wakeUp", "backgroundPolling"),
                        List.of("setVout", "setIout", "setOutput", "setBrightness"),
                        "getVin", fnirsiResponse(FnirsiDps150CommandRegistry.TYPE_DEV_VIN,
                                leFloat(12.5f)), 12.5, true, 3,
                        Map.of(),
                        new PortParams(DataBitsList.B8, ParityList.P_NO, BaudRatesList.B115200,
                                StopBitsList.S1, StringEndianList.CR, 3000L, 250L)),
                new Case("TT5166", TT5166::new, TT5166::new,
                        device -> ((TT5166) device).getBytesToSend(),
                        (device, raw) -> ((NonAscii) device).setRawCommand(raw),
                        (device, answer) -> ((TT5166) device).setReceived(answer),
                        List.of("getData", "getFault", "start", "stop", "setConstTemp 23.5",
                                "setConstHum 50", "getState", "getProgramTime", "getAdditionalChannels",
                                "setTempGradient 1", "setHumGradient 1"),
                        List.of(),
                        List.of("setConstTemp", "setConstHum", "setConstTemp bad", "setTempGradient", "setHumGradient"),
                        "getData", modbusResponse(new byte[]{
                                0x0B, (byte) 0xDE, 0x02, (byte) 0x94, 0x03, (byte) 0xE8,
                                0x01, (byte) 0xF4, 0x02, 0x58, 0x02, (byte) 0xBC}),
                        30.38, false, 4, Map.of(),
                        new PortParams(DataBitsList.B8, ParityList.P_EV, BaudRatesList.B38400,
                                StopBitsList.S1, StringEndianList.CR, 3000L, 250L)),
                new Case("BeLead", BeLead::new, BeLead::new,
                        device -> ((BeLead) device).getBytesToSend(),
                        (device, raw) -> ((NonAscii) device).setRawCommand(raw),
                        (device, answer) -> ((BeLead) device).setReceived(answer),
                        List.of("getAllData", "getSimpleData", "setZero", "setConc 2.5"),
                        List.of(), List.of("setConc"),
                        "getSimpleData", beleadResponse(beleadPayload()), 12.5, false, 3,
                        Map.of(),
                        new PortParams(DataBitsList.B8, ParityList.P_NO, BaudRatesList.B57600,
                                StopBitsList.S1, StringEndianList.CR, 3000L, 250L)),
                new Case("Dynament", Dynament::new, Dynament::new,
                        device -> ((Dynament) device).getBytesToSend(),
                        (device, raw) -> ((NonAscii) device).setRawCommand(raw),
                        (device, answer) -> ((Dynament) device).setReceived(answer),
                        List.of("getConc", "getVersion", "setZero", "setConc 2.5"),
                        List.of(), List.of("setConc"),
                        "getConc", dynamentResponse(dynamentPayload()), 1.2, true, 3,
                        Map.of(),
                        new PortParams(DataBitsList.B8, ParityList.P_NO, BaudRatesList.B38400,
                                StopBitsList.S1, StringEndianList.NO, 600L, 800L)),
                new Case("Cubic", Cubic::new, Cubic::new,
                        device -> ((Cubic) device).getBytesToSend(),
                        (device, raw) -> ((NonAscii) device).setRawCommand(raw),
                        (device, answer) -> ((Cubic) device).setReceived(answer),
                        List.of("getConc", "getVersion", "getSerial", "getGasProperty",
                                "setZero", "setConc 1000", "resetFactory"),
                        List.of(), List.of("setConc"),
                        "getConc", cubicResponse(0x05, 0x01, new byte[]{0x01, 0x5E, 0, 0}),
                        350.0, false, 3, Map.of(),
                        new PortParams(DataBitsList.B8, ParityList.P_NO, BaudRatesList.B9600,
                                StopBitsList.S1, StringEndianList.CR, 3000L, 250L))
        );
    }

    private static SingleCommand command(SomeDevice device, String name) {
        return device.getCommandListClass().getCommandPool().values().stream()
                .filter(command -> name.equals(command.getGuiName()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("No command: " + name));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("cases")
    @DisplayName("конструктор без порта и с мок-портом; начальный lastAnswer — пустой массив")
    void constructorsAndDefaults(Case variant) {
        SomeDevice noPort = variant.factory.get();

        assertNull(noPort.getComPort());
        assertFalse(noPort.isASCII());
        assertEquals(0, noPort.getExpectedBytes());
        assertTrue(noPort.hasAnswer());
        assertNotNull(noPort.getAnswer());
        assertFalse(noPort.hasAnswer());
        assertThrows(NullPointerException.class, noPort::isKnownCommand);
        assertTrue(variant.frames.apply(noPort).isEmpty());

        noPort.setCmdToSend("");
        assertEquals(500, noPort.getExpectedBytes());
        noPort.setCmdToSend(null);
        assertEquals(500, noPort.getExpectedBytes());
        assertTrue(variant.frames.apply(noPort).isEmpty());

        SerialPort port = mock(SerialPort.class);
        SomeDevice withPort = variant.portFactory.apply(port);

        assertSame(port, withPort.getComPort());
        assertTrue(withPort.enable());
        assertTrue(withPort.getCommandListClass().getCommandPool().size() >= 4);
        assertEquals(variant.port().dataBits(), ((ProtocolComPort) withPort).getDefaultDataBit());
        assertEquals(variant.port().parity(), ((ProtocolComPort) withPort).getDefaultParity());
        assertEquals(variant.port().stopBit(), ((ProtocolComPort) withPort).getDefaultStopBit());
        assertArrayEquals(variant.port().endian().getBytes(), withPort.getStrEndian());
        assertEquals(variant.port().millisLimit(), withPort.getMillisLimit());
        assertEquals(variant.port().repeatWait(), withPort.getRepeatWaitTime());
        assertTrue(withPort.getMillisReadLimit() >= 0);
        assertTrue(withPort.getMillisWriteLimit() >= 0);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("cases")
    @DisplayName("диспетчеризация: реестр знает больше команд, чем устройство реально шлёт")
    void dispatchCoversOnlyMappedCommands(Case variant) {
        SomeDevice device = variant.factory.get();
        assertEquals(variant.dispatchable().size() + variant.knownButNotDispatched().size(),
                device.getCommandListClass().getCommandPool().size());

        for (String name : variant.dispatchable()) {
            device.setCmdToSend(name);
            assertTrue(device.isKnownCommand(), name);
            assertEquals(command(device, name.split(" ")[0]).getExpectedBytes(),
                    device.getExpectedBytes(), name);
            List<byte[]> frames = variant.frames.apply(device);
            assertFalse(frames.isEmpty(), name);
            byte[] base = command(device, name.split(" ")[0]).getBaseBody();
            byte[] expectedPrefix = variant.prefixOverrides().getOrDefault(name,
                    Arrays.copyOf(base, variant.prefixLength()));
            assertArrayEquals(expectedPrefix,
                    Arrays.copyOf(frames.get(0), variant.prefixLength()), name);
        }

        for (String name : variant.knownButNotDispatched()) {
            device.setCmdToSend(name);
            assertTrue(device.isKnownCommand(), name);
            assertTrue(variant.frames.apply(device).isEmpty(), name);
        }

        device.setCmdToSend("bogus");
        assertEquals(500000, device.getExpectedBytes());
        assertFalse(device.isKnownCommand());
        assertTrue(variant.frames.apply(device).isEmpty());

        for (String invalid : variant.invalidCommands()) {
            device.setCmdToSend(invalid);
            assertThrows(IllegalArgumentException.class, () -> variant.frames.apply(device), invalid);
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("cases")
    @DisplayName("parseData: валидный ответ по raw-кадру даёт AnswerValues и текст")
    void parseDataHappyPath(Case variant) {
        SomeDevice device = variant.factory.get();
        device.setCmdToSend(variant.happyCommand());
        byte[] request = variant.frames.apply(device).get(0);
        variant.setRaw().accept(device, request);
        device.setLastAnswer(variant.happyResponse());

        device.parseData();

        assertTrue(device.hasValue());
        AnswerValues values = device.getValues();
        assertNotNull(values);
        assertEquals(variant.happyValue(), values.getValues()[0], 0.0001);
        String answer = device.getAnswer();
        assertNotNull(answer);
        assertTrue(answer.contains("\t"), answer);
        assertEquals(0, device.getReceivedCounter());
        assertFalse(device.hasAnswer());

        variant.setReceived().accept(device, "XYZ");
        assertEquals(3, device.getReceivedCounter());
        assertTrue(device.hasAnswer());
        assertNotNull(device.getAnswer());
        assertEquals(0, device.getReceivedCounter());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("cases")
    @DisplayName("parseData: неизвестный raw-кадр, сбой парсера и пустой ответ")
    void parseDataFallbackBranches(Case variant) {
        SomeDevice device = variant.factory.get();
        variant.setRaw().accept(device, new byte[8]);
        device.setLastAnswer("AB".getBytes(StandardCharsets.US_ASCII));

        device.parseData();

        assertNull(device.getValues());
        assertTrue(device.getAnswer().contains("41 42"));

        device.setCmdToSend(variant.happyCommand());
        variant.setRaw().accept(device, variant.frames.apply(device).get(0));
        byte[] badAnswer = {1, 2, 3, 4, 5};
        device.setLastAnswer(badAnswer);

        device.parseData();

        assertNull(device.getValues());
        String fallback = device.getAnswer();
        assertNotNull(fallback);
        if (variant.hexFallback()) {
            assertTrue(fallback.contains("01 02"), fallback);
        } else {
            assertEquals(new String(badAnswer), fallback);
        }

        device.setLastAnswer(new byte[0]);
        device.parseData();
        assertFalse(device.hasAnswer());
        assertNull(device.getAnswer());
    }

    @Test
    @DisplayName("FNIRSI: getLimitVout/getLimitCurrent диспетчеризуются на корректные типы (баг №32 исправлен)")
    void fnirsiDuplicateGetLimitCurrentBranch() {
        FNIRSI_DPS150 device = new FNIRSI_DPS150();

        device.setCmdToSend("getLimitVout");
        byte[] vout = device.getBytesToSend().get(0);
        assertEquals(FnirsiDps150CommandRegistry.TYPE_VOUT_LIMIT, vout[2]);

        device.setCmdToSend("getLimitCurrent");
        byte[] iout = device.getBytesToSend().get(0);
        assertEquals(FnirsiDps150CommandRegistry.TYPE_IOUT_LIMIT, iout[2]);
    }
}
