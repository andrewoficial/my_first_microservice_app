package org.example.device.protEdwardsD397;

import com.fazecast.jSerialComm.SerialPort;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.io.ByteArrayOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Characterization Edwards-сервиса без реального COM-порта: порт подставляется
 * в приватное поле, приватный {@code processBuffer()} вызывается отражением.
 */
class EdwardsCommunicationServiceCharacterizationTest {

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

    private static void processBuffer(EdwardsCommunicationService service) throws Exception {
        Method m = EdwardsCommunicationService.class.getDeclaredMethod("processBuffer", long.class);
        m.setAccessible(true);
        m.invoke(service, System.currentTimeMillis());
    }

    @Test
    @DisplayName("processBuffer снимает завершающий CR и отдаёт remaining байты слушателям")
    void processBufferStripsTrailingCr() throws Exception {
        EdwardsCommunicationService service = new EdwardsCommunicationService();
        AtomicReference<byte[]> received = new AtomicReference<>();
        service.addResponseListener(received::set);
        byte[] withCr = new byte[]{'*', 'C', '9', '0', '4', ' ', '1', '\r'};
        ((ByteArrayOutputStream) field(service, "buffer")).write(withCr);

        processBuffer(service);

        assertArrayEquals(new byte[]{'*', 'C', '9', '0', '4', ' ', '1'}, received.get());
    }

    @Test
    @DisplayName("processBuffer без CR отдаёт данные как есть и не трогает пустой буфер")
    void processBufferWithoutCrAndEmpty() throws Exception {
        EdwardsCommunicationService service = new EdwardsCommunicationService();
        AtomicReference<byte[]> received = new AtomicReference<>();
        service.addResponseListener(received::set);
        ByteArrayOutputStream buffer = (ByteArrayOutputStream) field(service, "buffer");
        byte[] withoutCr = new byte[]{'=', 'C', '9', '0', '4', ' ', '1'};
        buffer.write(withoutCr);

        processBuffer(service);
        assertArrayEquals(withoutCr, received.get());

        received.set(null);
        processBuffer(service);
        assertNull(received.get());
    }

    @Test
    @DisplayName("sendRequest: без порта молча возвращается, с портом дописывает CR")
    void sendRequestAppendsCr() throws Exception {
        EdwardsCommunicationService service = new EdwardsCommunicationService();
        service.sendRequest(new byte[]{'A'});

        SerialPort port = mock(SerialPort.class);
        when(port.isOpen()).thenReturn(true);
        setField(service, "port", port);
        service.sendRequest(new byte[]{'A', 'B', 'C'});

        ArgumentCaptor<byte[]> sent = ArgumentCaptor.forClass(byte[].class);
        verify(port).writeBytes(sent.capture(), eq(4));
        assertArrayEquals(new byte[]{'A', 'B', 'C', '\r'}, sent.getValue());
    }

    @Test
    @DisplayName("sendCommand использует US-ASCII и не добавляет второй CR")
    void sendCommandKeepsExistingCr() throws Exception {
        EdwardsCommunicationService service = new EdwardsCommunicationService();
        SerialPort port = mock(SerialPort.class);
        when(port.isOpen()).thenReturn(true);
        setField(service, "port", port);

        service.sendCommand("ON\r");

        ArgumentCaptor<byte[]> sent = ArgumentCaptor.forClass(byte[].class);
        verify(port).writeBytes(sent.capture(), eq(3));
        assertArrayEquals("ON\r".getBytes(StandardCharsets.US_ASCII), sent.getValue());
    }

    @Test
    @DisplayName("shutdown закрывает порт, снимает running и очищает слушателей")
    void shutdownClearsEverything() throws Exception {
        EdwardsCommunicationService service = new EdwardsCommunicationService();
        SerialPort port = mock(SerialPort.class);
        when(port.isOpen()).thenReturn(true);
        setField(service, "port", port);
        setField(service, "running", Boolean.TRUE);
        AtomicReference<byte[]> received = new AtomicReference<>();
        service.addResponseListener(received::set);
        assertEquals(Boolean.TRUE, field(service, "running"));

        service.shutdown();

        assertEquals(Boolean.FALSE, field(service, "running"));
        verify(port).closePort();
        assertNull(field(service, "port"));
        ((ByteArrayOutputStream) field(service, "buffer")).write(new byte[]{'O', 'N', '\r'});
        processBuffer(service);
        assertNull(received.get());
    }

    @Test
    @DisplayName("Закрытый порт не получает writeBytes при повторной отправке")
    void closedPortIsNotWritten() throws Exception {
        EdwardsCommunicationService service = new EdwardsCommunicationService();
        SerialPort port = mock(SerialPort.class);
        setField(service, "port", port);

        service.sendRequest(new byte[]{'O', 'N'});

        verify(port, never()).writeBytes(any(byte[].class), eq(3));
    }
}
