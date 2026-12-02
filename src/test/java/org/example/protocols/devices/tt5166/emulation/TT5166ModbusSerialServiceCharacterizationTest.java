package org.example.protocols.devices.tt5166.emulation;

import com.fazecast.jSerialComm.SerialPort;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.io.ByteArrayOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Characterization COM-обвязки TT5166: {@code SerialPort} мокнут, {@code openPort}
 * (статический {@code SerialPort.getCommPort}) не вызывается, файлы не пишутся.
 */
class TT5166ModbusSerialServiceCharacterizationTest {

    private TT5166ModbusSerialService service;
    private SerialPort port;
    private ByteArrayOutputStream buffer;
    private List<String> logs;
    private Consumer<String> logCollector;

    @BeforeEach
    void setUp() throws Exception {
        TT5166ModbusResponder responder = new TT5166ModbusResponder(new TT5166Emulator(), 1);
        service = new TT5166ModbusSerialService(responder);
        port = mock(SerialPort.class);
        when(port.isOpen()).thenReturn(true);
        setField("port", port);
        buffer = (ByteArrayOutputStream) getField("buffer");
        logs = new ArrayList<>();
        logCollector = logs::add;
        service.addLogListener(logCollector);
    }

    @AfterEach
    void tearDown() {
        service.closePort();
    }

    @Test
    @DisplayName("isConnected зависит от running и порта; closePort чистит буфер")
    void connectedAndClosePort() throws Exception {
        assertFalse(service.isConnected());
        setField("running", true);
        assertTrue(service.isConnected());

        writeBuffer(new byte[]{1, 2, 3});
        service.removeLogListener(logCollector);
        service.closePort();

        assertFalse(service.isConnected());
        assertNull(getField("port"));
        assertNull(getField("readerThread"));
        assertEquals(0, buffer.size());
        verify(port).closePort();
    }

    @Test
    @DisplayName("processBuffer: короткий буфер, неопознанная функция и неполный кадр игнорируются")
    void processBufferGuards() throws Exception {
        writeBuffer(new byte[]{1, 3, 0});
        invoke("processBuffer");
        verify(port, never()).writeBytes(any(byte[].class), anyInt());

        clearBuffer();
        writeBuffer(TT5166ModbusUtil.appendCrc(new byte[]{1, 0x02, 0, 0, 0, 1}));
        invoke("processBuffer");
        verify(port, never()).writeBytes(any(byte[].class), anyInt());

        clearBuffer();
        writeBuffer(new byte[]{1, 0x06, 0, 1, 0, 2});
        invoke("processBuffer");
        verify(port, never()).writeBytes(any(byte[].class), anyInt());
    }

    @Test
    @DisplayName("processBuffer: запрос 0x03 даёт ответ с tempPV, хвост сохраняется (баг №41 исправлен)")
    void processBufferAnswersAndLosesTail() throws Exception {
        byte[] request = TT5166ModbusUtil.appendCrc(new byte[]{1, 3, 0, 0, 0, 1});
        byte[] withTail = new byte[request.length + 2];
        System.arraycopy(request, 0, withTail, 0, request.length);
        withTail[request.length] = 9;
        withTail[request.length + 1] = 9;
        when(port.writeBytes(any(byte[].class), anyInt())).thenReturn(8);

        writeBuffer(withTail);
        invoke("processBuffer");

        ArgumentCaptor<byte[]> response = ArgumentCaptor.forClass(byte[].class);
        verify(port).writeBytes(response.capture(), anyInt());
        byte[] frame = response.getValue();
        assertEquals(1, frame[0] & 0xFF);
        assertEquals(0x03, frame[1] & 0xFF);
        assertEquals(2, frame[2] & 0xFF);
        assertEquals(2000, ((frame[3] & 0xFF) << 8) | (frame[4] & 0xFF));
        assertTrue(TT5166ModbusUtil.validateCrc(frame));
        // Баг №41 исправлен: хвост должен остаться в буфере
        assertEquals(2, buffer.size());
        assertArrayEquals(new byte[]{9, 9}, buffer.toByteArray());
        assertTrue(logs.stream().anyMatch(s -> s.startsWith("RX << ")));
        assertTrue(logs.stream().anyMatch(s -> s.startsWith("TX >> ")));
    }

    @Test
    @DisplayName("processBuffer: дубль за 200 мс пропускается, после сброса времени — обрабатывается")
    void processBufferDeduplicates() throws Exception {
        byte[] request = TT5166ModbusUtil.appendCrc(new byte[]{1, 3, 0, 0, 0, 1});
        when(port.writeBytes(any(byte[].class), anyInt())).thenReturn(8);

        writeBuffer(request);
        invoke("processBuffer");
        writeBuffer(request);
        invoke("processBuffer");
        verify(port, times(1)).writeBytes(any(byte[].class), anyInt());

        setField("lastFrameTime", System.currentTimeMillis() - 500);
        writeBuffer(request);
        invoke("processBuffer");
        verify(port, times(2)).writeBytes(any(byte[].class), anyInt());
    }

    @Test
    @DisplayName("processBuffer: чужой slave даёт лог «нет ответа» без записи в порт")
    void processBufferNoResponse() throws Exception {
        writeBuffer(TT5166ModbusUtil.appendCrc(new byte[]{2, 3, 0, 0, 0, 1}));
        invoke("processBuffer");

        verify(port, never()).writeBytes(any(byte[].class), anyInt());
        assertTrue(logs.stream().anyMatch(s -> s.contains("(нет ответа)")));
    }

    @Test
    @DisplayName("fireLog: исключение одного слушателя не мешает остальным")
    void fireLogSwallowsListenerErrors() throws Exception {
        service.addLogListener(s -> { throw new IllegalStateException("bad listener"); });
        logs.clear();

        invoke("fireLog", "проверка");

        assertEquals(List.of("проверка"), logs);
        service.removeLogListener(logCollector);
        logs.clear();
        invoke("fireLog", "ещё");
        assertTrue(logs.isEmpty());
    }

    @Test
    @DisplayName("startReader: демоновский поток собирает кадр по таймауту и шлёт ответ")
    void startReaderCollectsFrame() throws Exception {
        byte[] request = TT5166ModbusUtil.appendCrc(new byte[]{1, 3, 0, 0, 0, 1});
        AtomicInteger index = new AtomicInteger();
        doAnswer(inv -> {
            byte[] chunk = inv.getArgument(0);
            int i = index.getAndIncrement();
            if (i < request.length) {
                chunk[0] = request[i];
                return 1;
            }
            return 0;
        }).when(port).readBytes(any(byte[].class), anyInt());
        when(port.writeBytes(any(byte[].class), anyInt())).thenReturn(request.length);

        setField("running", true);
        invoke("startReader");

        Thread reader = (Thread) getField("readerThread");
        assertNotNull(reader);
        assertTrue(reader.isDaemon());
        verify(port, timeout(3000)).writeBytes(any(byte[].class), anyInt());

        service.closePort();
        assertNull(getField("readerThread"));
    }

    private void writeBuffer(byte[] bytes) throws Exception {
        synchronized (buffer) {
            buffer.write(bytes, 0, bytes.length);
        }
    }

    private void clearBuffer() throws Exception {
        synchronized (buffer) {
            buffer.reset();
        }
    }

    private Object invoke(String name, Object... args) throws Exception {
        Class<?>[] types = new Class<?>[args.length];
        for (int i = 0; i < args.length; i++) {
            types[i] = args[i].getClass();
        }
        Method method = TT5166ModbusSerialService.class.getDeclaredMethod(name, types);
        method.setAccessible(true);
        return method.invoke(service, args);
    }

    private Object getField(String name) throws Exception {
        Field field = TT5166ModbusSerialService.class.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(service);
    }

    private void setField(String name, Object value) throws Exception {
        Field field = TT5166ModbusSerialService.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(service, value);
    }
}
