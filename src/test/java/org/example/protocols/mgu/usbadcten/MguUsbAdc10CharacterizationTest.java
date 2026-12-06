package org.example.protocols.mgu.usbadcten;

import com.fazecast.jSerialComm.SerialPort;
import org.example.protocols.command.SingleCommand;
import org.example.services.pooling.answers.AnswerValues;
import org.example.services.transport.serial.BaudRatesList;
import org.example.services.transport.serial.DataBitsList;
import org.example.services.transport.serial.ParityList;
import org.example.services.transport.serial.StopBitsList;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Characterization-тесты протокола МГУ АЦП-10: кадры, CRC, парсеры и поведение
 * устройства без реального COM-порта (порт подставляется моком только там, где нужен).
 */
class MguUsbAdc10CharacterizationTest {

    private static final MskMguUsbAdc10 CRC_DEVICE = new MskMguUsbAdc10();

    private static void putAscii(ByteBuffer buffer, String value, int length) {
        byte[] bytes = value.getBytes(StandardCharsets.US_ASCII);
        byte[] padded = new byte[length];
        System.arraycopy(bytes, 0, padded, 0, Math.min(bytes.length, length));
        buffer.put(padded);
    }

    private static byte[] frame(String cid, byte[] data) {
        ByteBuffer buffer = ByteBuffer.allocate(4 + data.length + 2).order(ByteOrder.LITTLE_ENDIAN);
        buffer.put(cid.getBytes(StandardCharsets.US_ASCII));
        buffer.put(data);
        // Парсер считает CRC только по блоку данных (response[4..len-2]), без CID
        buffer.putShort(CRC_DEVICE.calculateCrc16(data));
        return buffer.array();
    }

    private static byte[] ginfData() {
        ByteBuffer data = ByteBuffer.allocate(72).order(ByteOrder.LITTLE_ENDIAN);
        putAscii(data, "ACME", 16);
        putAscii(data, "ADC-10", 16);
        putAscii(data, "CTRL", 16);
        data.put((byte) 1).put((byte) 2).putShort((short) 3);
        data.put((byte) 4).put((byte) 5).putShort((short) 6);
        data.put((byte) 7).put((byte) 8).putShort((short) 9);
        data.putInt(0x12345678);
        data.put(new byte[8]);
        return data.array();
    }

    private static byte[] channelsData(int... values) {
        ByteBuffer data = ByteBuffer.allocate(values.length * 2).order(ByteOrder.LITTLE_ENDIAN);
        for (int value : values) {
            data.putShort((short) value);
        }
        return data.array();
    }

    @Test
    @DisplayName("реестр: гINF/gCON/gDATA/errv/errd и ожидаемые длины ответов")
    void registryCommands() {
        MguUsbAdc10CommandRegistry registry = new MguUsbAdc10CommandRegistry();

        assertEquals(5, registry.getCommandList().getCommandPool().size());
        for (String name : new String[]{"ginf", "gcon", "gdta"}) {
            SingleCommand command = registry.getCommandList().getCommand(name);
            assertNotNull(command);
            assertEquals(500, command.getExpectedBytes());
        }
        assertEquals(4, registry.getCommandList().getExpectedBytes("errv"));
        assertEquals(4, registry.getCommandList().getExpectedBytes("errd"));
        assertEquals(500000, registry.getCommandList().getExpectedBytes("unknown"));
        assertNull(registry.getCommandList().getCommand(null));
        assertTrue(registry.getCommandList().isKnownCommand("  ginf  "));
        assertFalse(registry.getCommandList().isKnownCommand(null));
    }

    @Test
    @DisplayName("ерrors: errv/errd всегда дают null")
    void errorCommandsReturnNull() {
        MguUsbAdc10CommandRegistry registry = new MguUsbAdc10CommandRegistry();

        assertNull(registry.getCommandList().getCommand("errv").getResult(new byte[4]));
        assertNull(registry.getCommandList().getCommand("errd").getResult(new byte[4]));
    }

    @Test
    @DisplayName("ginf: валидный кадр разбирается; серийный номер доезжает (баг №24 исправлен)")
    void parseGinf() {
        MguUsbAdc10CommandRegistry registry = new MguUsbAdc10CommandRegistry();
        AnswerValues values = registry.getCommandList().getCommand("ginf")
                .getResult(frame("ginf", ginfData()));

        assertNotNull(values);
        assertEquals(13, values.getValues().length);
        assertEquals("ACME", values.getUnits()[0]);
        assertArrayEquals(new String[]{"ACME", "ADC-10", "CTRL"},
                Arrays.copyOfRange(values.getUnits(), 0, 3));
        assertEquals(1.0, values.getValues()[3]);
        assertEquals(2.0, values.getValues()[4]);
        assertEquals(3.0, values.getValues()[5]);
        assertEquals(4.0, values.getValues()[6]);
        assertEquals(9.0, values.getValues()[11]);
        assertEquals("FirmwareBugfix", values.getUnits()[11]);
        assertEquals(0x12345678L, values.getValues()[12]);
        assertEquals("SerialNumber", values.getUnits()[12]);
        assertEquals(13, values.getCounter());
    }

    @Test
    @DisplayName("ginf: неверная длина, CID и CRC дают null")
    void parseGinfRejectsBadFrames() {
        MguUsbAdc10CommandRegistry registry = new MguUsbAdc10CommandRegistry();
        SingleCommand command = registry.getCommandList().getCommand("ginf");

        assertNull(command.getResult(new byte[10]));
        assertNull(command.getResult(frame("xxxx", ginfData())));

        byte[] badCrc = frame("ginf", ginfData());
        badCrc[77] ^= 0x01;
        assertNull(command.getResult(badCrc));
    }

    @Test
    @DisplayName("gcon/gdta: одинаковая структура, разные единицы (mV против raw)")
    void parseGconAndGdta() {
        MguUsbAdc10CommandRegistry registry = new MguUsbAdc10CommandRegistry();
        byte[] data = channelsData(100, 250, 0xFFFF, 0, 0, 0, 0, 0, 0, 0);

        AnswerValues gcon = registry.getCommandList().getCommand("gcon").getResult(frame("gcon", data));
        AnswerValues gdta = registry.getCommandList().getCommand("gdta").getResult(frame("gdta", data));

        assertNotNull(gcon);
        assertNotNull(gdta);
        assertEquals(10.0, gcon.getValues()[0]);
        assertEquals(25.0, gcon.getValues()[1]);
        assertEquals(6553.5, gcon.getValues()[2]);
        assertEquals("mV", gcon.getUnits()[0]);
        assertEquals(100.0, gdta.getValues()[0]);
        assertEquals(65535.0, gdta.getValues()[2]);
        assertEquals("raw", gdta.getUnits()[2]);
    }

    @Test
    @DisplayName("gcon/gdta: неверная длина/CID и CRC дают null; чужая команда отклоняется (баг №27 исправлен)")
    void parseGconRejectsBadFrames() {
        MguUsbAdc10CommandRegistry registry = new MguUsbAdc10CommandRegistry();
        SingleCommand gconCommand = registry.getCommandList().getCommand("gcon");
        SingleCommand gdtaCommand = registry.getCommandList().getCommand("gdta");
        byte[] data = channelsData(1, 2, 3, 4, 5, 6, 7, 8, 9, 10);

        assertNull(gconCommand.getResult(new byte[26]));
        // Каждый парсер принимает только свой CID (баг №27 исправлен)
        assertNull(gconCommand.getResult(frame("gdta", data)));
        assertNull(gdtaCommand.getResult(frame("gcon", data)));

        byte[] badCrc = frame("gcon", data);
        badCrc[25] ^= 0x01;
        assertNull(gconCommand.getResult(badCrc));
    }

    @Test
    @DisplayName("устройство без порта: команды, счётчик и набор байт ожидания")
    void deviceWithoutPort() {
        MskMguUsbAdc10 device = new MskMguUsbAdc10();

        assertNull(device.getComPort());
        assertTrue(device.enable());
        assertArrayEquals(new byte[0], device.getStrEndian());
        assertEquals(0, device.getReceivedCounter());
        device.setReceivedCounter(5);
        assertEquals(5, device.getReceivedCounter());

        device.setCmdToSend(null);
        assertEquals(500, device.getExpectedBytes());
        assertFalse(device.isKnownCommand());
        device.setCmdToSend("");
        assertEquals(500, device.getExpectedBytes());
        device.setCmdToSend("ginf");
        assertEquals(500, device.getExpectedBytes());
        assertTrue(device.isKnownCommand());
        device.setCmdToSend("errv");
        assertEquals(4, device.getExpectedBytes());

        device.getMillisLimit();
        device.getMillisReadLimit();
        device.getMillisWriteLimit();
        device.getRepeatWaitTime();
    }

    @Test
    @DisplayName("устройство с мок-портом: параметры связи по умолчанию")
    void deviceWithPort() {
        SerialPort port = mock(SerialPort.class);
        MskMguUsbAdc10 device = new MskMguUsbAdc10(port);

        assertSame(port, device.getComPort());
        assertEquals(DataBitsList.B8, device.getDefaultDataBit());
        assertEquals(ParityList.P_NO, device.getDefaultParity());
        assertEquals(BaudRatesList.B57600, device.getDefaultBaudRate());
        assertEquals(StopBitsList.S1, device.getDefaultStopBit());
        assertEquals(300L, device.getMillisLimit());
        assertEquals(50L, device.getRepeatWaitTime());
    }

    @Test
    @DisplayName("parseData: корректный ginf формирует строку ответа и AnswerValues")
    void parseDataValidFrame() {
        MskMguUsbAdc10 device = new MskMguUsbAdc10();
        device.setCmdToSend("ginf");
        device.setLastAnswer(frame("ginf", ginfData()));

        device.parseData();

        assertTrue(device.hasAnswer());
        assertTrue(device.hasValue());
        assertNotNull(device.getValues());
        String answer = device.getAnswer();
        assertTrue(answer.contains("ACME"));
        assertTrue(answer.contains("FirmwareBugfix"));
        assertFalse(device.hasAnswer());
        assertNull(device.getAnswer());
    }

    @Test
    @DisplayName("parseData: короткий ответ и пустой приём")
    void parseDataShortAndEmpty() {
        MskMguUsbAdc10 device = new MskMguUsbAdc10();
        device.setCmdToSend("ginf");
        device.setLastAnswer(new byte[]{1, 2, 3});

        device.parseData();

        assertEquals("Error: Response too short", device.getAnswer());
        assertFalse(device.hasValue());

        // Баг №22 исправлен: начальный/нулевой буфер не должен приводить к NPE
        MskMguUsbAdc10 empty = new MskMguUsbAdc10();
        empty.parseData();
        assertFalse(empty.hasAnswer());
        assertNull(empty.getAnswer());
        assertFalse(empty.hasValue());
    }

    @Test
    @DisplayName("parseData: errv и неизвестная команда возвращают сырые символы")
    void parseDataErrorAndUnknown() {
        MskMguUsbAdc10 errorDevice = new MskMguUsbAdc10();
        errorDevice.setCmdToSend("errv");
        errorDevice.setLastAnswer("errv".getBytes(StandardCharsets.US_ASCII));
        errorDevice.parseData();
        assertEquals("errv", errorDevice.getAnswer());
        assertFalse(errorDevice.hasValue());

        MskMguUsbAdc10 unknown = new MskMguUsbAdc10();
        unknown.setCmdToSend("zzzz");
        unknown.setLastAnswer("zzzz!".getBytes(StandardCharsets.US_ASCII));
        unknown.parseData();
        assertEquals("zzzz!", unknown.getAnswer());
        assertFalse(unknown.hasValue());
    }

    @Test
    @DisplayName("setReceived: обновляет байты, счётчик и строковый буфер ответа (баг №23 исправлен)")
    void setReceived() {
        MskMguUsbAdc10 device = new MskMguUsbAdc10();
        device.setReceived("raw-answer");

        assertEquals(10, device.getReceivedCounter());
        assertTrue(device.hasAnswer());
        assertEquals("raw-answer", device.getAnswer());
        assertEquals(0, device.getReceivedCounter());
        assertFalse(device.hasAnswer());
    }

    @Test
    @DisplayName("performZeroSync: шлёт 100 нулей и реагирует на ответ-ноль")
    void zeroSync() {
        SerialPort port = mock(SerialPort.class);
        doAnswer(invocation -> {
            byte[] response = invocation.getArgument(0);
            response[0] = 0x00;
            return 1;
        }).when(port).readBytes(any(byte[].class), anyInt());
        MskMguUsbAdc10 device = new MskMguUsbAdc10(port);

        device.performZeroSync();

        verify(port).writeBytes(any(byte[].class), eq(100));
        verify(port).readBytes(any(byte[].class), eq(1));
    }

    @Test
    @DisplayName("performZeroSync: неудачный ответ-ноль не прерывает работу")
    void zeroSyncFailure() {
        SerialPort port = mock(SerialPort.class);
        when(port.readBytes(any(byte[].class), anyInt())).thenReturn(0);
        MskMguUsbAdc10 device = new MskMguUsbAdc10(port);

        device.performZeroSync();

        verify(port).writeBytes(any(byte[].class), eq(100));
    }
}
