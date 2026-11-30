package org.example.device.protSimpleHex;

import com.fazecast.jSerialComm.SerialPort;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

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
 * Characterization SimpleHex-сервиса без реального COM-порта: порт подставляется
 * в приватное поле, приватный {@code deliverBuffer()} вызывается отражением.
 */
class SimpleHexCommunicationServiceCharacterizationTest {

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

    private static void deliverBuffer(SimpleHexCommunicationService service) throws Exception {
        Method m = SimpleHexCommunicationService.class.getDeclaredMethod("deliverBuffer");
        m.setAccessible(true);
        m.invoke(service);
    }

    @Test
    @DisplayName("deliverBuffer отдаёт слушателям весь накопленный буфер и очищает его")
    void deliverBufferSendsWholeBuffer() throws Exception {
        SimpleHexCommunicationService service = new SimpleHexCommunicationService();
        AtomicReference<byte[]> received = new AtomicReference<>();
        service.addResponseListener(received::set);
        byte[] data = new byte[]{0x01, 0x10, 0x03, 0x00, (byte) 0xFF};
        ((ByteArrayOutputStream) field(service, "buffer")).write(data);

        deliverBuffer(service);

        assertArrayEquals(data, received.get());
        assertEquals(0, ((ByteArrayOutputStream) field(service, "buffer")).size());
    }

    @Test
    @DisplayName("deliverBuffer на пустом буфере ничего не рассылает")
    void deliverBufferIgnoresEmptyBuffer() throws Exception {
        SimpleHexCommunicationService service = new SimpleHexCommunicationService();
        AtomicReference<byte[]> received = new AtomicReference<>();
        service.addResponseListener(received::set);

        deliverBuffer(service);

        assertNull(received.get());
    }

    @Test
    @DisplayName("removeResponseListener убирает слушателя перед доставкой")
    void removeListenerPreventsDelivery() throws Exception {
        SimpleHexCommunicationService service = new SimpleHexCommunicationService();
        AtomicReference<byte[]> received = new AtomicReference<>();
        Consumer<byte[]> listener = received::set;
        service.addResponseListener(listener);
        service.removeResponseListener(listener);
        ((ByteArrayOutputStream) field(service, "buffer")).write(new byte[]{1, 2});

        deliverBuffer(service);

        assertNull(received.get());
    }

    @Test
    @DisplayName("sendRequest: без порта только лог, с открытым портом пишет запрос целиком")
    void sendRequestWithAndWithoutPort() throws Exception {
        SimpleHexCommunicationService service = new SimpleHexCommunicationService();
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
        SimpleHexCommunicationService service = new SimpleHexCommunicationService();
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
        assertNull(field(service, "port"));
        ((ByteArrayOutputStream) field(service, "buffer")).write(new byte[]{1, 2});
        deliverBuffer(service);
        assertNull(received.get());
    }
}
