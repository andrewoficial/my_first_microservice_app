package org.example.protocols.devices.bkm4.emulation;

import com.fazecast.jSerialComm.SerialPort;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Characterization COM-транспорта эмулятора БКМ-4 без открытия настоящего порта:
 * порт и буфер подменяются, приватные {@code flushBuffer}/{@code sendResponse}
 * вызываются отражением. Поток читателя не запускается.
 */
class Bkm4EmulationServiceCharacterizationTest {

    private Bkm4EmulationService service;
    private SerialPort port;

    @BeforeEach
    void setUp() throws Exception {
        service = new Bkm4EmulationService(new Bkm4Responder(new Bkm4Emulator()));
        port = mock(SerialPort.class);
        when(port.isOpen()).thenReturn(true);
        when(port.writeBytes(any(byte[].class), anyInt())).thenReturn(4);
        setField(service, "port", port);
        setField(service, "running", true);
    }

    @AfterEach
    void tearDown() {
        service.closePort();
    }

    @Test
    @DisplayName("flushBuffer разбирает ASCII-команду, шлёт ответ и не падает на кривых слушателях")
    void flushBufferParsesCommandAndNotifiesListeners() throws Exception {
        List<String> responses = new ArrayList<>();
        List<String> commands = new ArrayList<>();
        service.addResponseListener(responses::add);
        service.addResponseListener(s -> {
            throw new IllegalStateException("listener must not break emulator");
        });
        service.addCommandListener(commands::add);
        service.addCommandListener(s -> {
            throw new IllegalStateException("listener must not break emulator");
        });

        writeBuffer("&A?\r\n");
        invoke("flushBuffer");

        verify(port).writeBytes(eq("@A0\r".getBytes(StandardCharsets.US_ASCII)), eq(4));
        assertEquals(List.of("→ &A?", "← @A0"), responses);
        assertEquals(List.of("&A?"), commands);
        assertEquals(0, ((ByteArrayOutputStream) getField("buffer")).size());
        assertTrue(service.isConnected());
    }

    @Test
    @DisplayName("flushBuffer молчит на пустом буфере и на одних завершающих символах")
    void flushBufferIgnoresEmptyFrames() throws Exception {
        invoke("flushBuffer");
        writeBuffer("\r\n");
        invoke("flushBuffer");

        verify(port, never()).writeBytes(any(byte[].class), anyInt());
    }

    @Test
    @DisplayName("sendResponse добавляет CR, сохраняет уже завершённый кадр и не шлёт после close")
    void sendResponseCrAndNullResponse() throws Exception {
        invoke("sendResponse", "plain");
        invoke("sendResponse", "already\r");
        invoke("sendResponse", new Object[]{null});

        verify(port, times(3)).writeBytes(any(byte[].class), anyInt());
        verify(port).writeBytes(eq("plain\r".getBytes(StandardCharsets.US_ASCII)), eq(6));
        verify(port).writeBytes(eq("already\r".getBytes(StandardCharsets.US_ASCII)), eq(8));
        verify(port).writeBytes(eq("@ERROR\r".getBytes(StandardCharsets.US_ASCII)), eq(7));

        service.closePort();
        assertFalse(service.isConnected());
        invoke("sendResponse", "ignored");
        verify(port, times(3)).writeBytes(any(byte[].class), anyInt());
    }

    @Test
    @DisplayName("closePort закрывает мок, чистит буфер и разбирает подписчиков")
    void closePortResetsState() throws Exception {
        writeBuffer("garbage");
        service.addResponseListener(s -> { });
        service.removeResponseListener(s -> { });
        service.addCommandListener(s -> { });
        service.removeCommandListener(s -> { });

        service.closePort();

        verify(port).closePort();
        assertFalse(service.isConnected());
        assertEquals(0, ((ByteArrayOutputStream) getField("buffer")).size());
        assertEquals(0, getField("readerThread") == null ? 0 : 1);
    }

    private void writeBuffer(String text) throws Exception {
        byte[] bytes = text.getBytes(StandardCharsets.US_ASCII);
        ((ByteArrayOutputStream) getField("buffer")).write(bytes, 0, bytes.length);
    }

    private void invoke(String name, Object... args) throws Exception {
        Class<?>[] types = new Class<?>[args.length];
        for (int i = 0; i < args.length; i++) {
            types[i] = args[i] == null ? String.class : args[i].getClass();
        }
        Method method = Bkm4EmulationService.class.getDeclaredMethod(name, types);
        method.setAccessible(true);
        method.invoke(service, args);
    }

    private Object getField(String name) throws Exception {
        Field field = Bkm4EmulationService.class.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(service);
    }

    private static void setField(Object target, String name, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }
}
