package org.example.services.uiagnistic;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyByte;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import org.example.transport.hid.HidDeviceEntry;
import org.hid4java.HidDevice;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class HidMonitorServiceTest {
    private static final int N_10 = 10;
    private static final int N_3_000 = 3_000;
    private static final int N_H1234 = 0x1234;
    private static final int N_H5754 = 0x5754;
    private static final int N_HAA = 0xAA;
    private static final int N_HBB = 0xBB;

    private static final String PATH = "\\\\?\\hid#vid_1234&pid_5754#test";

    private HidLifecycleService lifecycle;
    private HidDevice device;
    private HidMonitorService service;
    private final AtomicBoolean open = new AtomicBoolean();

    @BeforeEach
    void setUp() {
        lifecycle = mock(HidLifecycleService.class);
        device = mock(HidDevice.class);
        when(device.getPath()).thenReturn(PATH);
        when(device.getVendorId()).thenReturn(N_H1234);
        when(device.getProductId()).thenReturn(N_H5754);
        when(device.getProduct()).thenReturn("Test HID");
        when(device.getSerialNumber()).thenReturn("SN-1");
        when(device.isOpen()).thenAnswer(invocation -> open.get());
        when(device.open()).thenAnswer(invocation -> {
            open.set(true);
            return true;
        });
        doAnswer(invocation -> {
            open.set(false);
            return null;
        }).when(device).close();
        HidDeviceEntry entry = new HidDeviceEntry(device);
        when(lifecycle.findDevice(PATH)).thenReturn(entry);
        service = new HidMonitorService(lifecycle);
    }

    @AfterEach
    void tearDown() {
        service.shutdown();
    }

    @Test
    @DisplayName("open: открывает устройство и отдаёт заголовок/путь")
    void openStartsSession() {
        HidMonitorService.MonitorState state = service.open(PATH);

        assertTrue(state.open());
        assertEquals(PATH, state.path());
        assertTrue(state.title().contains("1234:5754"));
        verify(device).open();
        assertEquals(PATH, service.state().path());
    }

    @Test
    @DisplayName("close: закрывает устройство, открытое сервисом")
    void closeClosesOwnedDevice() {
        service.open(PATH);

        HidMonitorService.MonitorState state = service.close();

        verify(device).close();
        assertFalse(state.open());
        assertEquals("", state.path());
    }

    @Test
    @DisplayName("close: не закрывает устройство, открытое до сервиса")
    void closeKeepsForeignDevice() {
        open.set(true);

        service.open(PATH);
        service.close();

        verify(device, never()).open();
        verify(device, never()).close();
    }

    @Test
    @DisplayName("send: без открытого устройства — IllegalStateException")
    void sendWithoutDevice() {
        assertThrows(IllegalStateException.class,
                () -> service.send("01 02", true, "00", false, "100"));
    }

    @Test
    @DisplayName("send: валидация HEX/Report ID/таймаута")
    void sendValidation() {
        service.open(PATH);

        assertThrows(IllegalArgumentException.class,
                () -> service.send("", true, "00", false, "100"));
        assertThrows(IllegalArgumentException.class,
                () -> service.send("01", true, "00", false, "100"));
        assertThrows(IllegalArgumentException.class,
                () -> service.send("GG", true, "00", false, "100"));
        assertThrows(IllegalArgumentException.class,
                () -> service.send("01 02", false, "zz", false, "100"));
        assertThrows(IllegalArgumentException.class,
                () -> service.send("01 02", true, "00", false, "0"));
        assertThrows(IllegalArgumentException.class,
                () -> service.send("01 02", true, "00", false, "abc"));
        String tooLong = "00 ".repeat(HidMonitorService.PAYLOAD_SIZE + 1);
        assertThrows(IllegalArgumentException.class,
                () -> service.send(tooLong, false, "00", false, "100"));
    }

    @Test
    @DisplayName("send: успешный обмен пишет TX/RX в журнал")
    void sendCollectsResponse() {
        service.open(PATH);
        when(device.write(any(byte[].class), anyInt(), anyByte())).thenReturn(2);
        AtomicInteger reads = new AtomicInteger();
        when(device.read(any(byte[].class), anyInt())).thenAnswer(invocation -> {
            if (reads.getAndIncrement() == 0) {
                byte[] buffer = invocation.getArgument(0);
                buffer[0] = (byte) N_HAA;
                buffer[1] = (byte) N_HBB;
                return 2;
            }
            return 0;
        });

        service.send("01 AA BB", true, "00", false, "60");
        awaitIdle();

        ArgumentCaptor<byte[]> payload = ArgumentCaptor.forClass(byte[].class);
        verify(device).write(payload.capture(), eq(2), eq((byte) 0x01));
        assertArrayEquals(new byte[] {(byte) N_HAA, (byte) N_HBB}, payload.getValue());

        HidMonitorService.Snapshot snapshot = service.snapshot(0);
        assertTrue(snapshot.lines().stream()
                .anyMatch(line -> "TX".equals(line.kind()) && line.text().contains("report=0x01")));
        assertTrue(snapshot.lines().stream()
                .anyMatch(line -> "RX".equals(line.kind()) && line.text().contains("AA BB")));
        assertEquals("Получено 2 байт", service.state().lastMessage());
        assertNull(service.state().lastError());
    }

    @Test
    @DisplayName("send: пустой ответ отмечается как «ответа нет»")
    void sendWithoutResponse() {
        service.open(PATH);
        when(device.write(any(byte[].class), anyInt(), anyByte())).thenReturn(1);
        when(device.read(any(byte[].class), anyInt())).thenReturn(0);

        service.send("01 02", true, "00", false, "1");
        awaitIdle();

        assertEquals("Команда отправлена, ответа нет", service.state().lastMessage());
        assertTrue(service.snapshot(0).lines().stream()
                .anyMatch(line -> "RX".equals(line.kind()) && line.text().contains("ответа нет")));
    }

    @Test
    @DisplayName("send: ошибка записи попадает в lastError и журнал")
    void sendWriteError() {
        service.open(PATH);
        when(device.write(any(byte[].class), anyInt(), anyByte())).thenReturn(-1);
        when(device.getLastErrorMessage()).thenReturn("write failed");

        service.send("01 02", true, "00", false, "10");
        awaitIdle();

        assertNotNull(service.state().lastError());
        assertTrue(service.state().lastError().contains("write failed"));
        assertTrue(service.snapshot(0).lines().stream()
                .anyMatch(line -> "ERROR".equals(line.kind())));
    }

    @Test
    @DisplayName("open при уже открытом том же устройстве — без повторного open")
    void openIdempotent() {
        service.open(PATH);
        service.open(PATH);

        verify(device, times(1)).open();
    }

    @Test
    @DisplayName("clear: журнал остаётся с одной INFO-строкой")
    void clearLeavesInfo() {
        service.open(PATH);

        service.clear();

        HidMonitorService.Snapshot snapshot = service.snapshot(0);
        assertEquals(1, snapshot.lines().size());
        assertEquals("INFO", snapshot.lines().get(0).kind());
    }

    @Test
    @DisplayName("snapshot: возвращает только строки после since")
    void snapshotFreshOnly() {
        service.open(PATH);

        long lastSeq = service.snapshot(0).lastSeq();

        assertTrue(service.snapshot(lastSeq).lines().isEmpty());
    }

    @Test
    @DisplayName("addLineListener: получает новые строки журнала")
    void listenerReceivesLines() {
        List<HidMonitorService.Line> received = new CopyOnWriteArrayList<>();
        service.addLineListener(received::add);

        service.open(PATH);

        assertFalse(received.isEmpty());
        assertTrue(received.stream().anyMatch(line -> "INFO".equals(line.kind())));
    }

    private void awaitIdle() {
        long deadline = System.currentTimeMillis() + N_3_000;
        while (service.state().busy() && System.currentTimeMillis() < deadline) {
            try {
                Thread.sleep(N_10);
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        assertFalse(service.state().busy(), "обмен должен завершиться");
    }
}
