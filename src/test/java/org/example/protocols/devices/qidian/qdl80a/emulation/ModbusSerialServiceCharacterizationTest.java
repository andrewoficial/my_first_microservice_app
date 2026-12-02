package org.example.protocols.devices.qidian.qdl80a.emulation;

import com.fazecast.jSerialComm.SerialPort;
import com.fazecast.jSerialComm.SerialPortEvent;
import org.example.protocols.devices.stu.mcps.AsyncLogger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Characterization serial-обвязки QDL80A: настоящий COM не открывается,
 * {@code SerialPort} и {@code AsyncLogger} подменены моками, приватные методы
 * {@code processBuffer}/{@code readAvailableImmediately} вызываются отражением.
 */
class ModbusSerialServiceCharacterizationTest {

    private ModbusRequestHandler handler;
    private ModbusSerialService service;
    private SerialPort port;
    private ByteArrayOutputStream buffer;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() throws Exception {
        handler = mock(ModbusRequestHandler.class);
        service = new ModbusSerialService(handler, mock(AsyncLogger.class));
        port = mock(SerialPort.class);
        when(port.isOpen()).thenReturn(true);
        setField("port", port);
        buffer = (ByteArrayOutputStream) getField("buffer");
    }

    @AfterEach
    void tearDown() {
        service.closePort();
    }

    @Test
    @DisplayName("getCompleteFrameLength: 8 байт для 03/04/06, 7+byteCount+2 для 0x10, 5 для exception")
    void frameLengths() throws Exception {
        assertEquals(0, invoke("getCompleteFrameLength", new byte[]{1, 3}));
        byte[] plainRead = new byte[8];
        plainRead[1] = 0x03;
        assertEquals(8, invoke("getCompleteFrameLength", plainRead));
        byte[] read = new byte[8];
        read[1] = 0x04;
        assertEquals(8, invoke("getCompleteFrameLength", read));
        byte[] singleWrite = new byte[8];
        singleWrite[1] = 0x06;
        assertEquals(8, invoke("getCompleteFrameLength", singleWrite));

        byte[] multi = new byte[11];
        multi[1] = 0x10;
        multi[6] = 2;
        assertEquals(11, invoke("getCompleteFrameLength", multi));
        assertEquals(0, invoke("getCompleteFrameLength", new byte[]{1, 0x10, 0, 0, 0, 0}));
        byte[] exception = new byte[5];
        exception[1] = (byte) 0x83;
        assertEquals(5, invoke("getCompleteFrameLength", exception));
        assertEquals(0, invoke("getCompleteFrameLength", new byte[]{1, 0x02}));

        assertEquals((short) 0x0BC4, invoke("calculateCRC",
                new byte[]{0x01, 0x03, 0x00, 0x00, 0x00, 0x02}));
        assertEquals("01 02", invoke("bytesToHex", new byte[]{0x01, 0x02}));
        invoke("logPacketDetails", new byte[]{1, 2, 3}); // слишком короткий — warn, без падения
        invoke("logPacketDetails", multi);               // нормальный — CRC считается молча
    }

    @Test
    @DisplayName("processBuffer: корректный кадр уходит в порт, хвост остаётся в буфере")
    void processBufferSendsResponseAndKeepsTail() throws Exception {
        byte[] frame = new byte[]{1, 3, 0, 10, 0, 1, 0, 0};
        byte[] response = new byte[]{1, 3, 2, 11, 22, 0, 0};
        when(handler.handleRequest(any(byte[].class))).thenReturn(response);
        when(port.writeBytes(any(byte[].class), anyInt())).thenReturn(response.length);

        writeBuffer(new byte[]{1, 3, 0, 10, 0, 1, 0, 0, 9, 9});
        invoke("processBuffer");

        verify(handler).handleRequest(any(byte[].class));
        verify(port).writeBytes(any(byte[].class), anyInt());
        assertEquals(2, buffer.size()); // хвост 9,9
        assertArrayEquals(new byte[]{9, 9}, buffer.toByteArray());
    }

    @Test
    @DisplayName("processBuffer: дубль кадра в течение 200 мс игнорируется, короткий буфер — no-op")
    void processBufferSkipsDuplicates() throws Exception {
        byte[] frame = new byte[]{1, 6, 0, 10, 0, 1, 0, 0};
        when(handler.handleRequest(any(byte[].class))).thenReturn(new byte[]{1, 6, 0, 10, 0, 1, 0, 0});
        when(port.writeBytes(any(byte[].class), anyInt())).thenReturn(8);

        writeBuffer(frame);
        invoke("processBuffer");
        writeBuffer(frame);
        invoke("processBuffer");

        verify(handler, times(1)).handleRequest(any(byte[].class));
        invoke("processBuffer");
        assertEquals(0, buffer.size());
    }

    @Test
    @DisplayName("processBuffer: null-ответ и короткая запись не ломают сервис")
    void processBufferNullAndShortWrite() throws Exception {
        byte[] frame = new byte[]{1, 3, 0, 10, 0, 1, 0, 0};
        writeBuffer(frame);
        invoke("processBuffer");
        verify(handler).handleRequest(any(byte[].class));
        verify(port, never()).writeBytes(any(byte[].class), anyInt());

        when(handler.handleRequest(any(byte[].class))).thenReturn(new byte[]{7});
        // Другой кадр: иначе previous вызов окажется «дублем» и будет пропущен
        writeBuffer(new byte[]{1, 3, 0, 11, 0, 1, 0, 0});
        invoke("processBuffer");
        verify(port).writeBytes(any(byte[].class), anyInt()); // мок вернул 0 → warn
    }

    @Test
    @DisplayName("readAvailableImmediately: берёт только реально прочитанные байты")
    void readAvailableImmediately() throws Exception {
        when(port.bytesAvailable()).thenReturn(4);
        doAnswer(inv -> {
            byte[] chunk = inv.getArgument(0);
            chunk[0] = 1;
            chunk[1] = 3;
            return 2;
        }).when(port).readBytes(any(byte[].class), anyInt());

        invoke("readAvailableImmediately");
        assertArrayEquals(new byte[]{1, 3}, buffer.toByteArray());

        when(port.bytesAvailable()).thenReturn(0);
        invoke("readAvailableImmediately");
        assertEquals(2, buffer.size());

        when(port.isOpen()).thenReturn(false);
        invoke("readAvailableImmediately");
        assertEquals(2, buffer.size());
    }

    @Test
    @DisplayName("readAndWaitForCompleteFrame: закрытый порт и уже готовый кадр")
    void readAndWaitForCompleteFrame() throws Exception {
        when(port.isOpen()).thenReturn(false);
        invoke("readAndWaitForCompleteFrame"); // раний return с warn
        verify(port, never()).bytesAvailable();

        when(port.isOpen()).thenReturn(true);
        when(port.bytesAvailable()).thenReturn(0);
        when(handler.handleRequest(any(byte[].class))).thenReturn(new byte[]{1, 3, 2, 0, 0, 0, 0});
        when(port.writeBytes(any(byte[].class), anyInt())).thenReturn(7);
        writeBuffer(new byte[]{1, 3, 0, 10, 0, 1, 0, 0});
        invoke("readAndWaitForCompleteFrame");
        verify(handler).handleRequest(any(byte[].class));
    }

    @Test
    @DisplayName("Listener: интересующее событие и чужие события; closePort чистит состояние")
    void listenerAndClosePort() throws Exception {
        var listener = getField("listener");
        assertEquals(SerialPort.LISTENING_EVENT_DATA_AVAILABLE,
                invokeOn(listener, "getListeningEvents"));

        SerialPortEvent other = mock(SerialPortEvent.class);
        when(other.getEventType()).thenReturn(SerialPort.LISTENING_EVENT_PORT_DISCONNECTED);
        invokeOn(listener, "serialEvent", other);
        verify(port, never()).bytesAvailable();

        assertFalse(service.isRunning());
        setField("running", true);
        assertTrue(service.isRunning());
        service.closePort();
        assertFalse(service.isRunning());
        assertNull(getField("port"));
        assertEquals(0, buffer.size());
        verify(port).removeDataListener();
        verify(port).closePort();
    }

    private void writeBuffer(byte[] bytes) throws Exception {
        synchronized (buffer) {
            buffer.write(bytes, 0, bytes.length);
        }
    }

    private Object invoke(String name, Object... args) throws Exception {
        Class<?>[] types = new Class<?>[args.length];
        for (int i = 0; i < args.length; i++) {
            types[i] = args[i].getClass();
        }
        Method method = ModbusSerialService.class.getDeclaredMethod(name, types);
        method.setAccessible(true);
        return method.invoke(service, args);
    }

    private static Object invokeOn(Object target, String name, Object... args) throws Exception {
        Class<?>[] types = new Class<?>[args.length];
        for (int i = 0; i < args.length; i++) {
            types[i] = args[i].getClass();
        }
        Method method = target.getClass().getDeclaredMethod(name, types);
        method.setAccessible(true);
        return method.invoke(target, args);
    }

    private Object getField(String name) throws Exception {
        Field field = ModbusSerialService.class.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(service);
    }

    private void setField(String name, Object value) throws Exception {
        Field field = ModbusSerialService.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(service, value);
    }
}
