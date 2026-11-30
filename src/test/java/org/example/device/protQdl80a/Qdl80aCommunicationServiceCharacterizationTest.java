package org.example.device.protQdl80a;

import com.fazecast.jSerialComm.SerialPort;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Characterization Modbus-сервиса QDL80A без открытия реального COM-порта:
 * порт подставляется в приватное поле, приватные helpers вызываются отражением.
 */
class Qdl80aCommunicationServiceCharacterizationTest {

    private static Object field(Object target, String name) throws Exception {
        Field f = target.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(target);
    }

    private static void setField(Object target, String name, Object value) throws Exception {
        Field f = target.getClass().getDeclaredField(name);
        f.setAccessible(true);
        f.set(target, value);
    }

    private static Object invoke(Object target, String name, Class<?>[] types, Object... args) throws Exception {
        Method m = target.getClass().getDeclaredMethod(name, types);
        m.setAccessible(true);
        return m.invoke(target, args);
    }

    private static int frameLength(byte[] data) throws Exception {
        return (int) invoke(new Qdl80aCommunicationService(), "getCompleteFrameLength",
                new Class<?>[]{byte[].class}, (Object) data);
    }

    @Test
    @DisplayName("Длина кадра: 0x03/0x04 по byte count, 0x06 = 8, исключение = 5, мусор = 0")
    void frameLengthRecognition() throws Exception {
        assertEquals(0, frameLength(new byte[]{1, 3}));
        assertEquals(7, frameLength(new byte[]{1, 3, 2, 10, 11, 0, 0}));
        assertEquals(0, frameLength(new byte[]{1, 3, 4, 10, 11, 12, 13, 0}));
        assertEquals(9, frameLength(new byte[]{1, 4, 4, 10, 11, 12, 13, 0, 0}));
        assertEquals(8, frameLength(new byte[]{1, 6, 0, 2, 0, 3, 4, 5}));
        assertEquals(0, frameLength(new byte[]{1, 6, 0, 2, 0, 3, 4}));
        assertEquals(5, frameLength(new byte[]{1, (byte) 0x83, 0, 0, 0}));
        assertEquals(0, frameLength(new byte[]{1, (byte) 0x83, 0, 0}));
        assertEquals(0, frameLength(new byte[]{1, 7, 0, 0, 0, 0, 0, 0}));
    }

    @Test
    @DisplayName("processBuffer отдаёт слушателям полный кадр и очищает буфер")
    void processBufferDeliversCompleteFrame() throws Exception {
        Qdl80aCommunicationService service = new Qdl80aCommunicationService();
        AtomicReference<byte[]> received = new AtomicReference<>();
        service.addResponseListener(received::set);
        byte[] frame = new byte[]{1, 3, 2, 10, 11, 0, 0};
        ((ByteArrayOutputStream) field(service, "buffer")).write(frame);

        invoke(service, "processBuffer", new Class<?>[]{long.class}, System.currentTimeMillis());

        assertArrayEquals(frame, received.get());
        assertEquals(0, ((ByteArrayOutputStream) field(service, "buffer")).size());
    }

    @Test
    @DisplayName("processBuffer молчит на неполном кадре и на пустом буфере")
    void processBufferIgnoresIncompleteAndEmpty() throws Exception {
        Qdl80aCommunicationService service = new Qdl80aCommunicationService();
        AtomicReference<byte[]> received = new AtomicReference<>();
        service.addResponseListener(received::set);
        ByteArrayOutputStream buffer = (ByteArrayOutputStream) field(service, "buffer");

        buffer.write(new byte[]{1, 3, 2, 10});
        invoke(service, "processBuffer", new Class<?>[]{long.class}, System.currentTimeMillis());
        assertNull(received.get());

        buffer.reset();
        invoke(service, "processBuffer", new Class<?>[]{long.class}, System.currentTimeMillis());
        assertNull(received.get());
    }

    @Test
    @DisplayName("logPacketDetails: короткий пакет, верный и неверный CRC — только логирование")
    void logPacketDetailsBranches() throws Exception {
        Qdl80aCommunicationService service = new Qdl80aCommunicationService();
        Class<?>[] types = new Class<?>[]{byte[].class};
        invoke(service, "logPacketDetails", types, (Object) new byte[]{1, 3, 2});

        byte[] data = new byte[]{1, 3, 2, 10, 11};
        short crc = Qdl80aCommandRegistry.calculateCRC(data);
        byte[] good = Arrays.copyOf(data, data.length + 2);
        good[5] = (byte) crc;
        good[6] = (byte) (crc >> 8);
        invoke(service, "logPacketDetails", types, (Object) good);

        byte[] bad = good.clone();
        bad[5] = (byte) (bad[5] + 1);
        invoke(service, "logPacketDetails", types, (Object) bad);
    }

    @Test
    @DisplayName("sendRequest: без порта только лог, с открытым портом пишет запрос целиком")
    void sendRequestWithAndWithoutPort() throws Exception {
        Qdl80aCommunicationService service = new Qdl80aCommunicationService();
        service.sendRequest(new byte[]{1, 2});
        assertFalse(service.isRunning());

        SerialPort port = mock(SerialPort.class);
        when(port.isOpen()).thenReturn(true);
        setField(service, "port", port);
        service.sendRequest(new byte[]{1, 2, 3});
        verify(port).writeBytes(any(byte[].class), eq(3));
    }

    @Test
    @DisplayName("shutdown закрывает порт, снимает running и очищает слушателей")
    void shutdownClearsEverything() throws Exception {
        Qdl80aCommunicationService service = new Qdl80aCommunicationService();
        SerialPort port = mock(SerialPort.class);
        when(port.isOpen()).thenReturn(true);
        setField(service, "port", port);
        setField(service, "running", Boolean.TRUE);
        AtomicReference<byte[]> received = new AtomicReference<>();
        service.addResponseListener(received::set);
        assertEquals(true, service.isRunning());

        service.shutdown();

        assertFalse(service.isRunning());
        verify(port).closePort();
        assertEquals(null, field(service, "port"));
        ((ByteArrayOutputStream) field(service, "buffer")).write(new byte[]{1, 3, 2, 10, 11, 0, 0});
        invoke(service, "processBuffer", new Class<?>[]{long.class}, System.currentTimeMillis());
        assertNull(received.get());
    }
}
