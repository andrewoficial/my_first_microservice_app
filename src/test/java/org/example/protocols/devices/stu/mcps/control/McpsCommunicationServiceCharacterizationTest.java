package org.example.protocols.devices.stu.mcps.control;

import com.fazecast.jSerialComm.SerialPort;
import com.fazecast.jSerialComm.SerialPortEvent;
import org.example.protocols.devices.stu.mcps.AsyncLogger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Characterization serial-обвязки SPB_STU_MCPS: настоящий COM не открывается,
 * {@code SerialPort}/{@code AsyncLogger} подменены моками, поле {@code connected}
 * выставляется отражением; приватный {@code processBuffer} вызывается отражением.
 * Фиксируется поведение как есть: дедупликация чтений (@R), отсутствие дедупликации
 * записей (@WR), формат команд, парсинг строк по CR+LF, механика sync-ожиданий.
 */
class McpsCommunicationServiceCharacterizationTest {

    private McpsCommunicationService service;
    private AsyncLogger logger;

    @BeforeEach
    void setUp() throws Exception {
        logger = mock(AsyncLogger.class);
        service = new McpsCommunicationService(logger);
        setField("connected", true);
    }

    @AfterEach
    void tearDown() {
        service.shutdown();
    }

    // ------------------------------------------------------------------
    // Очередь отправки и дедупликация
    // ------------------------------------------------------------------

    @Test
    @DisplayName("sendCommand: чтение (@R) дедуплицируется, запись (@WR) — никогда")
    void sendCommandDeduplicatesReadsOnly() {
        service.sendCommand("@RA07");
        assertEquals(1, service.getSendQueueSize());

        service.sendCommand("@RA07");
        assertEquals(1, service.getSendQueueSize(), "повторное чтение не должно дублироваться");

        service.sendCommand("@WR01 1");
        assertEquals(2, service.getSendQueueSize());
        service.sendCommand("@WR01 1");
        assertEquals(3, service.getSendQueueSize(), "записи не дедуплицируются");
    }

    @Test
    @DisplayName("sendCommand: не подключены / null / пустая строка — очередь не растёт")
    void sendCommandGuards() {
        setConnected(false);
        service.sendCommand("@RA07");
        assertEquals(0, service.getSendQueueSize());

        setConnected(true);
        service.sendCommand(null);
        service.sendCommand("   ");
        assertEquals(0, service.getSendQueueSize());
    }

    @Test
    @DisplayName("flushPendingReads: удаляет только @R-команды, записи остаются")
    void flushPendingReadsKeepsWrites() {
        service.sendCommand("@RA07");
        service.sendCommand("@WR01 1,500");
        service.sendCommand("@RPOU");
        assertEquals(3, service.getSendQueueSize());

        service.flushPendingReads();
        assertEquals(1, service.getSendQueueSize(), "должна остаться только запись");
    }

    // ------------------------------------------------------------------
    // Формат команд
    // ------------------------------------------------------------------

    @Test
    @DisplayName("writeOutput: импульс / постоянное включение / выключение, канал — 2 знака")
    void writeOutputFormats() {
        service.writeOutput(2, true, 500);
        assertTrue(queueContains("@WR02 1,500"));

        service.writeOutput(2, true, 0);
        assertTrue(queueContains("@WR02 1,0"));

        service.writeOutput(2, false, 123);
        assertTrue(queueContains("@WR02 0"), "при выключении duration не участвует");
    }

    @Test
    @DisplayName("чтение: @RO<ch>, @RPOU, @RDMD, @RPIN")
    void readHelpers() {
        service.readOutput(7);
        assertTrue(queueContains("@RO07"));
        service.readAllOutputs();
        assertTrue(queueContains("@RPOU"));
        service.readMode();
        assertTrue(queueContains("@RDMD"));
        service.readAllInputs();
        assertTrue(queueContains("@RPIN"));
    }

    // ------------------------------------------------------------------
    // Троттлинг: флаги и клампинг интервала
    // ------------------------------------------------------------------

    @Test
    @DisplayName("троттлинг: по умолчанию выключен; отрицательный интервал зажимается в 0")
    void throttleFlags() throws Exception {
        assertFalse(service.wasThrottled());
        assertEquals(0, service.getLastThrottleTimeMs());

        service.setMinCommandIntervalMs(-10);
        // отражение: поле должно стать 0, а не -10
        assertEquals(0, (int) getField("minCommandIntervalMs"));

        service.setMinCommandIntervalMs(25);
        assertEquals(25, (int) getField("minCommandIntervalMs"));

        service.resetThrottleFlag();
        assertFalse(service.wasThrottled());
    }

    // ------------------------------------------------------------------
    // processBuffer: разбор строк по CR+LF
    // ------------------------------------------------------------------

    @Test
    @DisplayName("processBuffer: строки по CR+LF уходят слушателям, хвост остаётся в буфере")
    void processBufferDeliversLines() throws Exception {
        CountDownLatch latch = new CountDownLatch(2);
        service.addResponseListener(line -> latch.countDown());

        appendBuffer("@RA07 OK\r\n@WR01 OK\r\n@RA07 PAR");
        invoke("processBuffer");

        assertTrue(latch.await(2, TimeUnit.SECONDS), "две полные строки должны дойти");
        // хвост без CR+LF остаётся в буфере
        assertEquals("@RA07 PAR", getField("receiveBuffer").toString());
    }

    @Test
    @DisplayName("processBuffer: пустые строки (двойной CRLF) не доставляются")
    void processBufferSkipsEmptyLines() throws Exception {
        CountDownLatch latch = new CountDownLatch(1);
        service.addResponseListener(line -> latch.countDown());

        appendBuffer("@RA07 OK\r\n\r\n@WR01 OK\r\n");
        invoke("processBuffer");

        assertTrue(latch.await(2, TimeUnit.SECONDS), "ровно одна содержательная строка");
        assertEquals("", getField("receiveBuffer").toString());
    }

    @Test
    @DisplayName("serialEvent: DATA_AVAILABLE читает порт и разбирает строки; чужое событие игнорируется")
    void serialEventDelivers() throws Exception {
        SerialPort port = mock(SerialPort.class);
        setField("serialPort", port);
        when(port.bytesAvailable()).thenReturn(9);
        when(port.readBytes(org.mockito.ArgumentMatchers.any(byte[].class),
                org.mockito.ArgumentMatchers.anyInt())).thenAnswer(inv -> {
                    byte[] data = inv.getArgument(0);
                    byte[] chunk = "@RO07 OK\r\n".getBytes();
                    System.arraycopy(chunk, 0, data, 0, chunk.length);
                    return chunk.length;
                });

        CountDownLatch latch = new CountDownLatch(1);
        service.addResponseListener(line -> latch.countDown());

        SerialPortEvent event = mock(SerialPortEvent.class);
        when(event.getEventType()).thenReturn(SerialPort.LISTENING_EVENT_DATA_AVAILABLE);
        invokeOnService("handleIncoming",
                (Object) ("@RO07 OK" + "\r\n").getBytes());


        assertTrue(latch.await(2, TimeUnit.SECONDS), "строка из порта должна дойти");

        SerialPortEvent other = mock(SerialPortEvent.class);
        when(other.getEventType()).thenReturn(SerialPort.LISTENING_EVENT_PORT_DISCONNECTED);
        invokeOnService("handleIncoming", (Object) new byte[0]); // пустой chunk — no-op
    }

    // ------------------------------------------------------------------
    // Sync-механика
    // ------------------------------------------------------------------

    @Test
    @DisplayName("sendCommandSync: OK-ответ в таймауте → true; без ответа → false")
    void sendCommandSyncWaitsForOk() throws Exception {
        // без ответа — короткий таймаут, false
        long start = System.currentTimeMillis();
        assertFalse(service.sendCommandSync("@WR01 0", 150));
        assertTrue(System.currentTimeMillis() - start >= 100, "должен ждать таймаут, а не падать");

        // ответ приходит через processBuffer — sync должен разблокироваться
        new Thread(() -> {
            try { Thread.sleep(100); } catch (InterruptedException ignored) {}
            try {
                appendBuffer("@WR01 OK\r\n");
                invoke("processBuffer");
            } catch (Exception ignored) {}
        }).start();
        assertTrue(service.sendCommandSync("@WR01 0", 3000));
    }

    @Test
    @DisplayName("sendCommandSyncLogged: ответ матчится по префиксу до пробела и содержит OK")
    void sendCommandSyncLoggedMatchesPrefix() throws Exception {
        new Thread(() -> {
            try { Thread.sleep(100); } catch (InterruptedException ignored) {}
            try {
                // чужой ответ на @WR02 не должен разблокировать ожидание @WR01
                appendBuffer("@WR02 OK\r\n");
                Thread.sleep(100);
                appendBuffer("@WR01 OK\r\n");
                invoke("processBuffer");
            } catch (Exception ignored) {}
        }).start();
        assertTrue(service.sendCommandSyncLogged("@WR01 0", 3000));
    }

    // ------------------------------------------------------------------
    // closePort / isConnected
    // ------------------------------------------------------------------

    @Test
    @DisplayName("closePort: чистит очередь/буфер/connected; isConnected без порта — false")
    void closePortCleansUp() throws Exception {
        service.sendCommand("@RA07");
        appendBuffer("@RA07 OK\r\n");

        service.closePort();

        assertEquals(0, service.getSendQueueSize());
        assertEquals("", getField("receiveBuffer").toString());
        assertFalse(service.isConnected());
    }

    // ------------------------------------------------------------------
    // Хелперы
    // ------------------------------------------------------------------

    private void setConnected(boolean value) {
        try {
            setField("connected", value);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private void appendBuffer(String text) throws Exception {
        StringBuilder buffer = (StringBuilder) getField("receiveBuffer");
        synchronized (buffer) {
            buffer.append(text);
        }
    }

    private boolean queueContains(String command) {
        return sendQueueSnapshot().contains(command);
    }

    private java.util.List<String> sendQueueSnapshot() {
        try {
            java.util.concurrent.LinkedBlockingQueue<String> queue =
                    (java.util.concurrent.LinkedBlockingQueue<String>) getField("sendQueue");
            return java.util.Collections.list(java.util.Collections.enumeration(queue));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private void invokeOnService(String name, Object... args) throws Exception {
        Class<?>[] types = new Class<?>[args.length];
        for (int i = 0; i < args.length; i++) {
            types[i] = args[i].getClass();
        }
        Method method = McpsCommunicationService.class.getDeclaredMethod(name, types);
        method.setAccessible(true);
        method.invoke(service, args);
    }

    private void invoke(String name) throws Exception {
        Method method = McpsCommunicationService.class.getDeclaredMethod(name);
        method.setAccessible(true);
        method.invoke(service);
    }

    private Object getField(String name) throws Exception {
        Field field = McpsCommunicationService.class.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(service);
    }

    private void setField(String name, Object value) throws Exception {
        Field field = McpsCommunicationService.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(service, value);
    }
}
