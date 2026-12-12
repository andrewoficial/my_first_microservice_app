package org.example.protocols.igm.igm10.modbus;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.function.ToIntFunction;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.fazecast.jSerialComm.SerialPort;
import org.example.protocols.command.SingleCommand;
import org.example.protocols.device.NonAscii;
import org.example.protocols.device.ProtocolComPort;
import org.example.protocols.device.SlaveAddressable;
import org.example.protocols.device.SomeDevice;
import org.example.protocols.igm.igm11.modbus.Igm11Modbus;
import org.example.protocols.igm.igm11.modbus.Igm11ModbusCommandRegistry;
import org.example.protocols.igm.igm12.modbus.Igm12Modbus;
import org.example.protocols.igm.igm12.modbus.Igm12ModbusCommandRegistry;
import org.example.services.pooling.answers.AnswerValues;
import org.example.transport.serial.BaudRatesList;
import org.example.transport.serial.DataBitsList;
import org.example.transport.serial.ParityList;
import org.example.transport.serial.StopBitsList;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Одна characterization-сетка на три почти одинаковых Modbus-устройства IGM10/11/12.
 * Никаких COM-портов и сети: порт подставляется моком только в тесте конструктора.
 * Странности (числовые mapKey у 10/12, CRC «на предупреждении») фиксируются, не чинятся.
 */
class IgmModbusFamilyCharacterizationTest {

    private record Case(String name,
                        Supplier<SomeDevice> factory,
                        Function<SerialPort, SomeDevice> portFactory,
                        Function<SomeDevice, List<byte[]>> bytesToSend,
                        ToIntFunction<SomeDevice> slaveAddress,
                        String mapKeyForGetConc,
                        int expectedBytesForGetConc,
                        boolean guiNameLookupWorks,
                        boolean supportsErrorWrite) {
        @Override
        public String toString() {
            return name;
        }

        void setSlave(SomeDevice device, int address) {
            ((SlaveAddressable) device).setSlaveAddress(address);
        }

        void setRaw(SomeDevice device, byte[] command) {
            ((NonAscii) device).setRawCommand(command);
        }
    }

    private static Stream<Case> cases() {
        return Stream.of(
                new Case("IGM10 Modbus", Igm10Modbus::new, Igm10Modbus::new,
                        device -> ((Igm10Modbus) device).getBytesToSend(),
                        device -> ((Igm10Modbus) device).getSlaveAddress(),
                        "001", 7, true, true),
                new Case("IGM11 Modbus", Igm11Modbus::new, Igm11Modbus::new,
                        device -> ((Igm11Modbus) device).getBytesToSend(),
                        device -> ((Igm11Modbus) device).getSlaveAddress(),
                        "getConc", 7, true, false),
                new Case("IGM12 Modbus", Igm12Modbus::new, Igm12Modbus::new,
                        device -> ((Igm12Modbus) device).getBytesToSend(),
                        device -> ((Igm12Modbus) device).getSlaveAddress(),
                        "001", 7, true, true)
        );
    }

    /** Modbus CRC16, младший байт вперёд — тот же алгоритм, что в реестрах. */
    private static byte[] crc(byte[] data) {
        int value = 0xFFFF;
        for (byte b : data) {
            value ^= Byte.toUnsignedInt(b);
            for (int i = 0; i < 8; i++) {
                if ((value & 0x0001) != 0) {
                    value = (value >> 1) ^ 0xA001;
                }
                else {
                    value >>= 1;
                }
            }
        }
        return new byte[]{(byte) value, (byte) (value >> 8)};
    }

    private static byte[] frame(int address, int function, int register, int payload) {
        byte[] data = {(byte) address, (byte) function, (byte) (register >> 8), (byte) register,
                (byte) (payload >> 8), (byte) payload};
        byte[] result = new byte[8];
        System.arraycopy(data, 0, result, 0, data.length);
        byte[] checksum = crc(data);
        result[6] = checksum[0];
        result[7] = checksum[1];
        return result;
    }

    private static byte[] readResponse(int address, int... data) {
        byte[] result = new byte[3 + data.length + 2];
        result[0] = (byte) address;
        result[1] = 0x03;
        result[2] = (byte) data.length;
        for (int i = 0; i < data.length; i++) {
            result[3 + i] = (byte) data[i];
        }
        byte[] checksum = crc(Arrays.copyOf(result, result.length - 2));
        result[result.length - 2] = checksum[0];
        result[result.length - 1] = checksum[1];
        return result;
    }

    private static byte[] ascii(String value) {
        return value.getBytes(StandardCharsets.US_ASCII);
    }

    private static SingleCommand command(SomeDevice device, String guiName) {
        return device.getCommandListClass().getCommandPool().values().stream()
                .filter(command -> guiName.equals(command.getGuiName()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("No command: " + guiName));
    }

    private static void assertSingleFrame(Case variant, SomeDevice device, String command, byte[] expected) {
        device.setCmdToSend(command);
        List<byte[]> frames = variant.bytesToSend.apply(device);
        assertEquals(1, frames.size(), command);
        assertArrayEquals(expected, frames.get(0), command);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("cases")
    @DisplayName("реестр: 7 команд; lookup по guiName и mapKey работает (баг №30 исправлен)")
    void registryShapeAndLookupQuirk(Case variant) {
        SomeDevice device = variant.factory.get();

        assertFalse(device.isASCII());
        assertNull(device.getComPort());
        assertEquals(0, device.getExpectedBytes());
        assertThrows(NullPointerException.class, device::isKnownCommand);
        assertTrue(device.getCommandListClass().getCommandPool().size() >= 7);

        Map<String, Integer> expectedSizes = Map.of("getConc", 7, "getVersion", 7, "getSerial", 9,
                "getGasProperty", 7, "setZero", 8, "setConc", 8, "resetFactory", 8);
        Set<String> names = device.getCommandListClass().getCommandPool().values().stream()
                .map(SingleCommand::getGuiName)
                .collect(Collectors.toSet());
        assertEquals(expectedSizes.keySet(), names);
        for (SingleCommand command : device.getCommandListClass().getCommandPool().values()) {
            assertEquals(expectedSizes.get(command.getGuiName()), command.getExpectedBytes());
        }

        device.setCmdToSend("getConc");
        assertEquals(7, device.getExpectedBytes());
        assertTrue(device.isKnownCommand());

        device.setCmdToSend(variant.mapKeyForGetConc);
        assertEquals(7, device.getExpectedBytes());
        assertTrue(device.isKnownCommand());
        assertEquals(1, variant.bytesToSend.apply(device).size());

        if (!variant.name().startsWith("IGM11")) {
            // числовой ключ setConc (888) тоже должен собирать кадр
            device.setCmdToSend("888 5");
            assertEquals(1, variant.bytesToSend.apply(device).size());
        }

        device.setCmdToSend("");
        assertEquals(500, device.getExpectedBytes());
        assertTrue(variant.bytesToSend.apply(device).isEmpty());
        assertThrows(NullPointerException.class, device::isKnownCommand);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("cases")
    @DisplayName("адрес slave синхронизируется, все команды дают корректные Modbus-кадры")
    void buildersForAllCommands(Case variant) {
        SomeDevice device = variant.factory.get();
        variant.setSlave(device, 7);
        assertEquals(7, variant.slaveAddress.applyAsInt(device));

        assertSingleFrame(variant, device, "getConc", frame(7, 0x03, 6, 1));
        assertSingleFrame(variant, device, "getVersion", frame(7, 0x03, 16, 1));
        assertSingleFrame(variant, device, "getSerial", frame(7, 0x03, 1, 2));
        assertSingleFrame(variant, device, "setZero", frame(7, 0x06, 6, 0xAAAA));
        assertSingleFrame(variant, device, "resetFactory", frame(7, 0x06, 6, 0xBBBB));
        assertSingleFrame(variant, device, "setConc 12.34", frame(7, 0x06, 6, 123));

        device.setCmdToSend("getGasProperty");
        List<byte[]> frames = variant.bytesToSend.apply(device);
        assertEquals(2, frames.size());
        assertArrayEquals(frame(7, 0x03, 3, 1), frames.get(0));
        assertArrayEquals(frame(7, 0x03, 8, 1), frames.get(1));

        device.setCmdToSend("setConc");
        assertThrows(IllegalArgumentException.class, () -> variant.bytesToSend.apply(device));
        device.setCmdToSend("setConc bad");
        assertThrows(IllegalArgumentException.class, () -> variant.bytesToSend.apply(device));

        device.setCmdToSend("bogus");
        assertEquals(500000, device.getExpectedBytes());
        assertFalse(device.isKnownCommand());
        assertTrue(variant.bytesToSend.apply(device).isEmpty());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("cases")
    @DisplayName("setRawCommand подтягивает адрес из кадра; parseData разбирает концентрацию")
    void rawCommandSyncsSlaveAndParsesMeasurement(Case variant) {
        SomeDevice device = variant.factory.get();
        device.setCmdToSend("getConc");
        byte[] first = variant.bytesToSend.apply(device).get(0);
        variant.setRaw(device, first);
        assertEquals(1, variant.slaveAddress.applyAsInt(device));
        device.setLastAnswer(readResponse(1, 0x01, 0xF4));

        device.parseData();

        assertTrue(device.hasValue());
        AnswerValues values = device.getValues();
        assertEquals(50.0, values.getValues()[0]);
        assertEquals(0.0, values.getValues()[1]);
        assertEquals("OK", values.getUnits()[1]);
        String answer = device.getAnswer();
        assertNotNull(answer);
        assertTrue(answer.startsWith("50.0\t"));
        assertFalse(device.hasAnswer());
        assertNull(device.getAnswer());

        byte[] otherAddress = frame(7, 0x03, 6, 1);
        variant.setRaw(device, otherAddress);
        assertEquals(7, variant.slaveAddress.applyAsInt(device));
        device.setLastAnswer(readResponse(7, 0x00, 0x64));
        device.parseData();
        assertEquals(10.0, device.getValues().getValues()[0]);

        variant.setRaw(device, null);
        assertEquals(7, variant.slaveAddress.applyAsInt(device));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("cases")
    @DisplayName("парсеры реестра: версия, серийник, газ, запись; неверный CRC только логируется")
    void registryParsers(Case variant) {
        SomeDevice device = variant.factory.get();
        variant.setSlave(device, 3);

        AnswerValues version = command(device, "getVersion").parse(readResponse(3, 0x00, 0x66));
        assertEquals(1.02, version.getValues()[0], 0.000001);
        assertEquals(String.format(Locale.getDefault(), "%.2f", 1.02), version.getUnits()[0]);

        AnswerValues serial = command(device, "getSerial").parse(readResponse(3, 0, 1, 0, 2));
        assertEquals(65538.0, serial.getValues()[0]);
        assertEquals("00065538", serial.getUnits()[0]);

        AnswerValues gas = command(device, "getGasProperty").parse(readResponse(3, 0, 1));
        assertEquals(100.0, gas.getValues()[0]);
        assertEquals(1.0, gas.getValues()[1]);
        assertEquals(1.0, gas.getValues()[2]);
        assertTrue(gas.getUnits()[2].contains("%НКПР"));

        AnswerValues written = command(device, "setZero").parse(frame(3, 0x06, 6, 0xAAAA));
        assertEquals(1.0, written.getValues()[0]);
        assertEquals("Success", written.getUnits()[0]);

        AnswerValues failed = command(device, "setZero").parse(frame(3, 0x86, 0, 0));
        if (variant.supportsErrorWrite()) {
            assertEquals(-1.0, failed.getValues()[0]);
            assertEquals("Fail", failed.getUnits()[0]);
        }
        else {
            assertNull(failed);
        }

        assertArrayEquals(frame(3, 0x06, 6, 123),
                command(device, "setConc").build(Map.of("value", 12.34f)));
        assertThrows(IllegalArgumentException.class,
                () -> command(device, "setConc").build(Map.of("value", -1f)));

        assertNull(command(device, "getConc").parse(readResponse(4, 0, 1)));
        assertNull(command(device, "getConc").parse(readResponse(3, 0, 1, 0, 2)));
        assertNull(command(device, "getVersion").parse(new byte[]{3, 0x03, 0x02}));
        assertNull(command(device, "getGasProperty").parse(new byte[]{4, 0x03, 0x02, 0, 1, 0, 0}));
        assertNull(command(device, "setZero").parse(frame(4, 0x06, 6, 0)));

        byte[] badCrc = readResponse(3, 0, 100);
        badCrc[badCrc.length - 1] ^= 0x01;
        // Баг №31 исправлен: CRC mismatch должен отклонять ответ
        assertNull(command(device, "getConc").parse(badCrc));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("cases")
    @DisplayName("parseData: неразобранный ответ даёт текст, неизвестная команда — hex, пустой ответ — ничего")
    void parseDataFallbackBranches(Case variant) {
        SomeDevice device = variant.factory.get();
        variant.setSlave(device, 2);
        variant.setRaw(device, frame(2, 0x03, 6, 1));
        device.setLastAnswer(ascii("ERR"));

        device.parseData();

        assertNull(device.getValues());
        assertEquals("ERR", device.getAnswer());

        variant.setRaw(device, frame(2, 0x03, 99, 1));
        device.setLastAnswer(ascii("AB"));
        device.parseData();
        assertTrue(device.getAnswer().contains("41 42"));
        assertNull(device.getValues());

        device.setLastAnswer(new byte[0]);
        device.parseData();
        assertFalse(device.hasAnswer());
        assertNull(device.getAnswer());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("cases")
    @DisplayName("конструктор с портом: настройки последовательного соединения и мок-порт")
    void portConstructor(Case variant) {
        SerialPort port = mock(SerialPort.class);
        SomeDevice device = variant.portFactory.apply(port);

        assertSame(port, device.getComPort());
        assertTrue(device.enable());
        ProtocolComPort parameters = (ProtocolComPort) device;
        assertEquals(DataBitsList.B8, parameters.getDefaultDataBit());
        assertEquals(ParityList.P_EV, parameters.getDefaultParity());
        assertEquals(BaudRatesList.B19200, parameters.getDefaultBaudRate());
        assertEquals(StopBitsList.S1, parameters.getDefaultStopBit());
        assertEquals(3000L, device.getMillisLimit());
        assertEquals(250L, device.getRepeatWaitTime());
        assertTrue(device.getStrEndian().length > 0);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("cases")
    @DisplayName("три реестра имеют одинаковый публичный контракт билдеров и CRC")
    void registriesAreInterchangeable(Case variant) {
        SomeDevice device = variant.factory.get();
        variant.setSlave(device, 5);
        // Убеждаемся, что состояние реестра синхронизировано с устройством без реального порта
        assertEquals(5, variant.slaveAddress.applyAsInt(device));
        assertNotNull(variant.bytesToSend.apply(device));

        Igm10ModbusCommandRegistry registry10 = new Igm10ModbusCommandRegistry();
        Igm11ModbusCommandRegistry registry11 = new Igm11ModbusCommandRegistry();
        Igm12ModbusCommandRegistry registry12 = new Igm12ModbusCommandRegistry();
        registry10.setSlaveAddress(5);
        registry11.setSlaveAddress(5);
        registry12.setSlaveAddress(5);
        assertArrayEquals(frame(5, 0x03, 6, 1), registry10.buildReadHolding(6, 1));
        assertArrayEquals(frame(5, 0x03, 6, 1), registry11.buildReadHolding(6, 1));
        assertArrayEquals(frame(5, 0x03, 6, 1), registry12.buildReadHolding(6, 1));
        assertArrayEquals(frame(5, 0x06, 6, 42), registry10.buildWriteSingle(6, 42));
        assertArrayEquals(frame(5, 0x06, 6, 42), registry11.buildWriteSingle(6, 42));
        assertArrayEquals(frame(5, 0x06, 6, 42), registry12.buildWriteSingle(6, 42));
    }
}
