package org.example.gui.accu10fd;

import com.fazecast.jSerialComm.SerialPort;
import org.example.protocols.acu10fd.Acu10fdFrames;
import org.example.protocols.acu10fd.Acu10fsCommander;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Текущий обмен ACU10FD-MM. Кадры не «улучшаются»: прибор есть и сверка будет на нём.
 */
class Acu10fsCommanderCharacterizationTest {

    @BeforeEach
    @AfterEach
    void resetDeviceAddress() throws Exception {
        Field address = Acu10fsCommander.class.getDeclaredField("DEVICE_ADDRESS");
        address.setAccessible(true);
        address.set(null, (byte) 0x01);
    }

    @Test
    @DisplayName("закрытый и пустой порт отказывают до записи")
    void closedPortDoesNotWrite() throws Exception {
        Port closed = new Port(false);
        Acu10fsCommander commander = new Acu10fsCommander(closed.port);
        Exception ex = assertThrows(Exception.class, commander::readInstantaneousFlow);
        assertEquals("COM port not open", ex.getMessage());
        assertFalse(commander.isBusy());
        verify(closed.port, never()).writeBytes(any(byte[].class), anyInt());

        Acu10fsCommander noPort = new Acu10fsCommander(null);
        assertEquals("COM port not open",
                assertThrows(Exception.class, noPort::readCumulativeFlow).getMessage());
        assertEquals(-1, new Acu10fsCommander(closed.port).autoDetectBaudRate());
    }

    @Test
    @DisplayName("мгновенный и накопленный расход читают свои регистры и float CDAB")
    void readsFlowRegisters() throws Exception {
        Port port = new Port(true);
        port.reply(readFrame((byte) 0x01, 12.5f));
        port.reply(readFrame((byte) 0x01, 3.25f));
        Acu10fsCommander commander = new Acu10fsCommander(port.port);

        assertEquals(12.5f, commander.readInstantaneousFlow());
        assertEquals(3.25f, commander.readCumulativeFlow());
        assertArrayEquals(Acu10fdFrames.readHoldingRegisters((byte) 0x01, 0x0010, 2), port.written.get(0));
        assertArrayEquals(Acu10fdFrames.readHoldingRegisters((byte) 0x01, 0x001C, 2), port.written.get(1));
        assertFalse(commander.isBusy());
    }

    @Test
    @DisplayName("запись уходит кадром CDAB и не ждёт ответ")
    void writesDoNotWaitForAnswer() throws Exception {
        Port port = new Port(true);
        Acu10fsCommander commander = new Acu10fsCommander(port.port);

        commander.resetCumulativeFlow();
        commander.setAnalogControlMode();
        commander.setDigitalControlMode();
        commander.setZeroPoint();
        commander.cancelZeroPoint();
        commander.setFlowRate(2.5f);
        commander.setGasCoefficient(1.0f);

        assertEquals(7, port.written.size());
        assertArrayEquals(Acu10fdFrames.writeFloatCdab((byte) 0x01, 0x001C, 0.0f), port.written.get(0));
        assertArrayEquals(Acu10fdFrames.writeFloatCdab((byte) 0x01, 0x0074, 25.0f), port.written.get(1));
        assertArrayEquals(Acu10fdFrames.writeFloatCdab((byte) 0x01, 0x0074, 26.0f), port.written.get(2));
        assertArrayEquals(Acu10fdFrames.writeFloatCdab((byte) 0x01, 0x0076, 0.0f), port.written.get(3));
        assertArrayEquals(Acu10fdFrames.writeFloatCdab((byte) 0x01, 0x0076, 1.0f), port.written.get(4));
        assertArrayEquals(Acu10fdFrames.writeFloatCdab((byte) 0x01, 0x006A, 2.5f), port.written.get(5));
        assertArrayEquals(Acu10fdFrames.writeFloatCdab((byte) 0x01, 0x0072, 1.0f), port.written.get(6));
        verify(port.port, never()).readBytes(any(byte[].class), anyInt());
        assertFalse(commander.isBusy());
    }

    @Test
    @DisplayName("битый CRC и тишина дают свои тексты, флаг занятости снимается")
    void crcAndTimeout() throws Exception {
        Port badCrc = new Port(true);
        badCrc.reply(new byte[]{0x01, 0x03, 0x04, 0x00, 0x00, 0x3F, (byte) 0x80, 0x00, 0x00});
        Acu10fsCommander commander = new Acu10fsCommander(badCrc.port);
        assertEquals("Ошибка проверки CRC",
                assertThrows(Exception.class, commander::readInstantaneousFlow).getMessage());
        assertFalse(commander.isBusy());

        Port silent = new Port(true);
        Acu10fsCommander waiting = new Acu10fsCommander(silent.port);
        assertEquals("Нет ответа от прибора",
                assertThrows(Exception.class, waiting::readInstantaneousFlow).getMessage());
        assertFalse(waiting.isBusy());
    }

    @Test
    @DisplayName("пакет от 5 байт с адресом и функцией принимается сразу, хвост не ждётся")
    void shortHeaderIsEnoughToStopReading() throws Exception {
        Port port = new Port(true);
        port.reply(new byte[]{0x01, 0x03, 0x04, 0x00, 0x00});
        Acu10fsCommander commander = new Acu10fsCommander(port.port);

        assertEquals("Ошибка проверки CRC",
                assertThrows(Exception.class, commander::readCumulativeFlow).getMessage());
        assertFalse(commander.isBusy());
    }

    @Test
    @DisplayName("занятый порт не пишет; forceRelease снова пускает чтение")
    void busySkipsWriteUntilRelease() throws Exception {
        Port port = new Port(true);
        port.reply(readFrame((byte) 0x01, 1.0f));
        Acu10fsCommander commander = new Acu10fsCommander(port.port);
        commander.getBusyStatus().set(true);

        assertThrows(NullPointerException.class, commander::readInstantaneousFlow);
        assertTrue(port.written.isEmpty());
        assertTrue(commander.isBusy());

        commander.forceRelease();
        assertEquals(1.0f, commander.readInstantaneousFlow());
        assertFalse(commander.isBusy());
    }

    @Test
    @DisplayName("автопоиск берёт первый ответ на адресе 0 и возвращает исходную скорость")
    void autoDetectRestoresBaud() throws Exception {
        Port port = new Port(true);
        port.reply(readFrame((byte) 0x00, 1.0f));
        Acu10fsCommander commander = new Acu10fsCommander(port.port);

        assertEquals(4800, commander.autoDetectBaudRate());
        assertEquals(4800, commander.getDetectedBaudRate());
        assertEquals(9600, port.baud.get());
        assertArrayEquals(
                Acu10fdFrames.readHoldingRegisters((byte) 0x00, 0x0078, 2),
                port.written.get(0));

        assertTrue(commander.applyOptimalBaudRate());
        assertEquals(4800, port.baud.get());
    }

    private static byte[] readFrame(byte address, float value) {
        byte[] ieee = ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putFloat(value).array();
        byte[] body = new byte[]{
                address, 0x03, 0x04, ieee[2], ieee[3], ieee[0], ieee[1]
        };
        return Acu10fdFrames.addCrc(body);
    }

    private static final class Port {
        private final SerialPort port = mock(SerialPort.class);
        private final List<byte[]> written = new ArrayList<>();
        private final Queue<byte[]> replies = new ArrayDeque<>();
        private final AtomicInteger baud = new AtomicInteger(9600);
        private final AtomicInteger parity = new AtomicInteger(0);
        private byte[] pending;
        private int offset;

        private Port(boolean open) throws Exception {
            when(port.isOpen()).thenReturn(open);
            when(port.getBaudRate()).thenAnswer(invocation -> baud.get());
            when(port.getParity()).thenAnswer(invocation -> parity.get());
            when(port.setBaudRate(anyInt())).thenAnswer(invocation -> {
                baud.set(invocation.getArgument(0));
                return true;
            });
            when(port.setParity(anyInt())).thenAnswer(invocation -> {
                parity.set(invocation.getArgument(0));
                return true;
            });
            when(port.writeBytes(any(byte[].class), anyInt())).thenAnswer(invocation -> {
                byte[] data = invocation.getArgument(0);
                int length = invocation.getArgument(1);
                written.add(Arrays.copyOf(data, length));
                pending = replies.poll();
                offset = 0;
                return length;
            });
            when(port.bytesAvailable()).thenAnswer(invocation ->
                    pending == null ? 0 : pending.length - offset);
            when(port.readBytes(any(byte[].class), anyInt())).thenAnswer(invocation -> {
                byte[] buffer = invocation.getArgument(0);
                int requested = invocation.getArgument(1);
                if (pending == null || offset >= pending.length) {
                    return 0;
                }
                int count = Math.min(requested, pending.length - offset);
                System.arraycopy(pending, offset, buffer, 0, count);
                offset += count;
                return count;
            });
        }

        private void reply(byte[] frame) {
            replies.add(frame);
        }
    }
}
