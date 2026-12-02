package org.example.protocols.devices.edvards.d39730880.emulation;

import com.fazecast.jSerialComm.SerialPort;
import com.fazecast.jSerialComm.SerialPortEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Characterization ASCII-ответчика Edwards и его serial-обвязки без настоящего COM-порта. */
class EdwardsEmulationCharacterizationTest {

    private EdwardsResponder responder;
    private EdwardsSerialService service;
    private SerialPort port;
    private ByteArrayOutputStream buffer;

    @BeforeEach
    void setUp() throws Exception {
        responder = new EdwardsResponder();
        Function<String, String> handler = responder::processCommand;
        service = new EdwardsSerialService(handler);
        port = mock(SerialPort.class);
        when(port.isOpen()).thenReturn(true);
        setField(service, "port", port);
        buffer = (ByteArrayOutputStream) getField(service, "buffer");
    }

    @AfterEach
    void tearDown() {
        service.closePort();
    }

    @Test
    @DisplayName("Респондент: пустая команда, префикс #, неизвестная команда")
    void responderBasicCommands() {
        assertNull(responder.processCommand("   "));
        assertEquals("*C000 2\r", responder.processCommand("bogus"));
        assertEquals("=V904 0;0;0\r", responder.processCommand("#addr: ?V904"));
        assertEquals("=S000 0\r", responder.processCommand("?S999"));
        assertEquals("*C000 0\r", responder.processCommand("IC999"));
        assertEquals("*S000 0\r", responder.processCommand("!S904 5"));
    }

    @Test
    @DisplayName("Респондент: запросы 902/904/913..915/940/919/920 и изменение состояния")
    void responderQueries() {
        responder.setTurboState(4);
        responder.setGaugeValue(1, 2.5);
        responder.setTemperature(40.5, 33.25);

        assertEquals("=V902 4;4;11;0;0;0;0;0;0;0\r", responder.processCommand("?V902"));
        assertEquals("=V904 4;0;0\r", responder.processCommand("?V904"));
        // decimal separator depends on default Locale, so assert the structure, not digits
        assertTrue(responder.processCommand("?V913").startsWith("=V913 "));
        assertTrue(responder.processCommand("?V913").contains(";59;"));
        assertTrue(responder.processCommand("?V914").startsWith("=V914 "));
        assertTrue(responder.processCommand("?V915").startsWith("=V915 "));
        assertTrue(responder.processCommand("?V940").startsWith("=V940 1;"));
        assertTrue(responder.processCommand("?V919").startsWith("=V919 "));
        assertTrue(responder.processCommand("?V920").startsWith("=V920 "));
        assertEquals("=V000 0;0;0\r", responder.processCommand("?V999"));
        assertEquals("=S904 913;59;1.0e-3;5.0e-3;1\r", responder.processCommand("?S904 4"));

        assertEquals(4, responder.getTurboState());
        assertEquals(0.0, responder.getGaugeValue(-1), 0.0001);
        assertEquals(0.0, responder.getGaugeValue(99), 0.0001);
        responder.setGaugeValue(0, 7.5);
        assertEquals(7.5, responder.getGaugeValue(0), 0.0001);
    }

    @Test
    @DisplayName("Респондент: IC904/!C904 вкл/выкл турбо, IC913 вкл/выкл датчика")
    void responderCommands() {
        assertEquals("*C904 0\r", responder.processCommand("IC904 1"));
        assertEquals(4, responder.getTurboState());
        assertEquals("*C904 0\r", responder.processCommand("!C904 0"));
        assertEquals(0, responder.getTurboState());
        assertEquals("*C913 0\r", responder.processCommand("IC913 0"));
        assertTrue(responder.processCommand("?V913").contains(";5;"));
        assertEquals("*C913 0\r", responder.processCommand("IC913 1"));
        assertTrue(responder.processCommand("?V913").contains(";11;"));
    }

    @Test
    @DisplayName("Serial: readAvailableData/readAvailable по CR, хвост остаётся, ответ добавляет CR")
    void serialReadAndResponse() throws Exception {
        when(port.bytesAvailable()).thenReturn(14);
        doAnswer(inv -> {
            byte[] chunk = inv.getArgument(0);
            byte[] incoming = "?V904\r?V902\rX".getBytes(StandardCharsets.US_ASCII);
            System.arraycopy(incoming, 0, chunk, 0, Math.min(chunk.length, incoming.length));
            return Math.min(chunk.length, incoming.length);
        }).when(port).readBytes(any(byte[].class), anyInt());
        when(port.writeBytes(any(byte[].class), anyInt())).thenReturn(8);

        invoke("readAvailableData");
        // processBuffer разбирает только один кадр за вызов — второй CR остался в хвосте
        invoke("processBuffer");

        verify(port, times(2)).writeBytes(any(byte[].class), anyInt());
        byte[] firstReply = eqBytes("=V904 0;0;0\r");
        byte[] secondReply = eqBytes("=V902 4;4;11;0;0;0;0;0;0;0\r");
        verify(port).writeBytes(firstReply, firstReply.length);
        verify(port).writeBytes(secondReply, secondReply.length);
        assertEquals("X", new String(buffer.toByteArray(), StandardCharsets.US_ASCII));

        // Пустой ответ от handler'а ничего не отправляет
        setField(service, "commandHandler", (Function<String, String>) cmd -> "");
        invoke("processBuffer"); // в буфере нет CR — no-op
        writeBuffer("\r");
        invoke("processBuffer");
        verify(port, times(2)).writeBytes(any(byte[].class), anyInt());
    }

    @Test
    @DisplayName("Serial: listener, закрытый порт, null-ответ и closePort")
    void serialGuardsAndClose() throws Exception {
        var listener = getField(service, "listener");
        assertEquals(SerialPort.LISTENING_EVENT_DATA_AVAILABLE,
                invokeOn(listener, "getListeningEvents"));

        SerialPortEvent other = mock(SerialPortEvent.class);
        when(other.getEventType()).thenReturn(SerialPort.LISTENING_EVENT_PORT_DISCONNECTED);
        invokeOn(listener, "serialEvent", other);
        verify(port, never()).bytesAvailable();

        when(port.isOpen()).thenReturn(false);
        invoke("readAvailableData");
        invoke("sendResponse", "ignored");
        verify(port, never()).writeBytes(any(byte[].class), anyInt());

        when(port.isOpen()).thenReturn(true);
        when(port.bytesAvailable()).thenReturn(0);
        invoke("readAvailableData");
        setField(service, "commandHandler", (Function<String, String>) cmd -> null);
        writeBuffer("cmd\r");
        invoke("processBuffer");
        verify(port, never()).writeBytes(any(byte[].class), anyInt());

        setField(service, "running", true);
        assertTrue(service.isRunning());
        service.closePort();
        assertFalse(service.isRunning());
        assertNull(getField(service, "port"));
        assertEquals(0, buffer.size());
        verify(port).removeDataListener();
        verify(port).closePort();
        // Уже закрытый порт: повторный close не падает
        service.closePort();
    }

    private static byte[] eqBytes(String text) {
        return text.getBytes(StandardCharsets.US_ASCII);
    }

    private void writeBuffer(String text) throws Exception {
        byte[] bytes = text.getBytes(StandardCharsets.US_ASCII);
        synchronized (buffer) {
            buffer.write(bytes, 0, bytes.length);
        }
    }

    private Object invoke(String name, Object... args) throws Exception {
        Class<?>[] types = new Class<?>[args.length];
        for (int i = 0; i < args.length; i++) {
            types[i] = args[i].getClass();
        }
        Method method = EdwardsSerialService.class.getDeclaredMethod(name, types);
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

    private static Object getField(Object target, String name) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(target);
    }

    private static void setField(Object target, String name, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }
}
