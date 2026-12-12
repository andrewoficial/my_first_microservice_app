package org.example.services.uiagnistic;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.util.function.Consumer;

import org.example.transport.ble.BleLink;
import org.example.transport.ble.BleTransportService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class BleTerminalServiceTest {
    private static final int N_10 = 10;
    private static final int N_3 = 3;
    private static final int N_3_000 = 3_000;

    private static final String ADDRESS = "AA:BB:CC:DD:EE:FF";

    private BleTransportService transport;
    private BleLink link;
    private BleTerminalService service;

    @BeforeEach
    void setUp() {
        transport = mock(BleTransportService.class);
        link = mock(BleLink.class);
        when(transport.createLink()).thenReturn(link);
        service = new BleTerminalService(transport);
    }

    @AfterEach
    void tearDown() {
        service.shutdown();
    }

    @Test
    @DisplayName("connect: запускает линк в фоне и складывает RX в буфер")
    void connectBuffersRx() {
        when(link.connectByAddress(anyString(), anyLong())).thenReturn(true);
        when(link.getLinkSummary()).thenReturn(ADDRESS + " · MTU 247");

        service.connect(ADDRESS);

        verify(link).setDeviceAddress(ADDRESS);
        ArgumentCaptor<Consumer<byte[]>> dataListener = ArgumentCaptor.forClass(Consumer.class);
        verify(link).addDataListener(dataListener.capture());

        dataListener.getValue().accept("OK\r\n".getBytes(StandardCharsets.ISO_8859_1));
        awaitConnectFinished();

        BleTerminalService.BleTerminalSnapshot snapshot = service.snapshot(0);
        assertTrue(snapshot.lines().stream()
                .anyMatch(line -> "INFO".equals(line.kind()) && line.text().contains("NUS готов")));
        assertTrue(snapshot.lines().stream()
                .anyMatch(line -> "RX".equals(line.kind()) && line.text().contains("OK")));
    }

    @Test
    @DisplayName("connect: ошибка подключения попадает в state и терминал")
    void connectErrorIsReported() {
        when(link.connectByAddress(anyString(), anyLong())).thenReturn(false);
        when(link.getLastError()).thenReturn("device not found");

        service.connect(ADDRESS);
        awaitConnectFinished();

        assertEquals("device not found", service.state().lastError());
        assertTrue(service.snapshot(0).lines().stream()
                .anyMatch(line -> "ERROR".equals(line.kind())
                        && line.text().contains("device not found")));
    }

    @Test
    @DisplayName("connect: перед подключением останавливает активный скан")
    void connectStopsScan() {
        when(transport.isScanning()).thenReturn(true);
        when(link.connectByAddress(anyString(), anyLong())).thenReturn(true);

        service.connect(ADDRESS);
        awaitConnectFinished();

        verify(transport).stopScan();
    }

    @Test
    @DisplayName("send: без соединения ошибка, с соединением пишет TX")
    void sendRecordsTx() {
        assertThrows(IllegalStateException.class, () -> service.send("AT", true));

        when(link.connectByAddress(anyString(), anyLong())).thenReturn(true);
        when(link.isConnected()).thenReturn(true);
        service.connect(ADDRESS);
        awaitConnectFinished();

        service.send("AT", true);
        verify(link).sendCommand("AT");

        service.send("RAW", false);
        ArgumentCaptor<byte[]> payload = ArgumentCaptor.forClass(byte[].class);
        verify(link).sendRaw(payload.capture());
        assertArrayEquals("RAW".getBytes(StandardCharsets.US_ASCII), payload.getValue());

        BleTerminalService.BleTerminalSnapshot snapshot = service.snapshot(0);
        assertTrue(snapshot.lines().stream()
                .anyMatch(line -> "TX".equals(line.kind()) && line.text().startsWith("AT")));
        assertTrue(snapshot.lines().stream()
                .anyMatch(line -> "TX".equals(line.kind()) && line.text().startsWith("RAW")));
    }

    @Test
    @DisplayName("disconnect: закрывает линк и очищает адрес")
    void disconnectClosesLink() {
        when(link.connectByAddress(anyString(), anyLong())).thenReturn(true);
        when(link.isConnected()).thenReturn(true);
        service.connect(ADDRESS);
        awaitConnectFinished();

        service.disconnect();

        verify(link).disconnect();
        assertEquals("", service.state().address());
        assertFalse(service.state().connected());
    }

    @Test
    @DisplayName("clear: буфер остаётся с одной INFO-строкой")
    void clearResetsBuffer() {
        when(link.connectByAddress(anyString(), anyLong())).thenReturn(true);
        service.connect(ADDRESS);
        awaitConnectFinished();

        service.clear();

        BleTerminalService.BleTerminalSnapshot snapshot = service.snapshot(0);
        assertEquals(1, snapshot.lines().size());
        assertEquals("INFO", snapshot.lines().get(0).kind());
        assertEquals("терминал очищен", snapshot.lines().get(0).text());
    }

    @Test
    @DisplayName("snapshot: возвращает только строки после since")
    void snapshotReturnsFreshLinesOnly() {
        when(link.connectByAddress(anyString(), anyLong())).thenReturn(true);
        service.connect(ADDRESS);
        awaitConnectFinished();

        long lastSeq = service.snapshot(0).lastSeq();

        assertTrue(service.snapshot(lastSeq).lines().isEmpty());
    }

    @Test
    @DisplayName("disconnect: пока идёт коннект — дожидается и закрывает линк")
    void disconnectDuringConnectClosesLink() throws InterruptedException {
        java.util.concurrent.CountDownLatch started = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.CountDownLatch release = new java.util.concurrent.CountDownLatch(1);
        when(link.connectByAddress(anyString(), anyLong())).thenAnswer(invocation -> {
            started.countDown();
            release.await(N_3, java.util.concurrent.TimeUnit.SECONDS);
            return true;
        });

        service.connect(ADDRESS);
        assertTrue(started.await(N_3, java.util.concurrent.TimeUnit.SECONDS));

        service.disconnect();
        release.countDown();

        verify(link, timeout(N_3_000).times(2)).disconnect();
    }

    @Test
    @DisplayName("addLineListener: получает новые строки терминала")
    void listenerReceivesLines() {
        java.util.List<BleTerminalService.BleLine> received = new java.util.concurrent.CopyOnWriteArrayList<>();
        service.addLineListener(received::add);
        when(link.connectByAddress(anyString(), anyLong())).thenReturn(true);

        service.connect(ADDRESS);
        awaitConnectFinished();

        assertFalse(received.isEmpty());
        assertTrue(received.stream().anyMatch(line -> "INFO".equals(line.kind())));
    }

    private void awaitConnectFinished() {
        long deadline = System.currentTimeMillis() + N_3_000;
        while (service.state().connecting() && System.currentTimeMillis() < deadline) {
            try {
                Thread.sleep(N_10);
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        assertFalse(service.state().connecting(), "подключение должно завершиться");
    }
}
