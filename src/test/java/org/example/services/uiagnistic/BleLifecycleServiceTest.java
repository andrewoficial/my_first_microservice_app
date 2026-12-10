package org.example.services.uiagnistic;

import blecore.Adapter;
import blecore.AdapterState;
import blecore.AddressType;
import blecore.AdvType;
import blecore.ScanDevice;
import blecore.ScanMeta;
import org.example.services.connectionPool.BlePoolService;
import org.example.transport.ble.BleTransportService;
import org.example.services.properties.MyProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class BleLifecycleServiceTest {

    private BleTransportService transport;
    private BlePoolService pool;
    private MyProperties properties;
    private BleLifecycleService service;

    @BeforeEach
    void setUp() {
        transport = mock(BleTransportService.class);
        pool = mock(BlePoolService.class);
        properties = mock(MyProperties.class);
        service = new BleLifecycleService(transport, pool, properties);
    }

    @Test
    @DisplayName("getCachedDevices: пустой список скана -> пустой список моделей")
    void getCachedDevicesEmpty() {
        when(transport.lastResults()).thenReturn(List.of());

        assertTrue(service.getCachedDevices().isEmpty());
    }

    @Test
    @DisplayName("isScanning/isOpen делегируют в transport/pool")
    void delegatesState() {
        when(transport.isScanning()).thenReturn(true);
        when(pool.isOpen(7)).thenReturn(true);

        assertTrue(service.isScanning());
        assertTrue(service.isOpen(7));
        verify(pool).isOpen(7);
    }

    @Test
    @DisplayName("startScan делегирует в transport")
    void startScanDelegates() {
        Runnable onFinished = () -> { };

        service.startScan(6000, onFinished);

        verify(transport).startDeviceScan(eq(6000), any(), eq(onFinished));
    }

    @Test
    @DisplayName("getAdapterStatus: ошибка загрузки ядра")
    void adapterStatusLoadFailure() {
        when(transport.getLoadFailure()).thenReturn("dll missing");

        BleLifecycleService.AdapterStatus status = service.getAdapterStatus();

        assertEquals("ядро не загрузилось", status.text());
        assertEquals("dll missing", status.tooltip());
        assertFalse(status.available());
    }

    @Test
    @DisplayName("getAdapterStatus: радио не найдено")
    void adapterStatusNoAdapters() {
        when(transport.getLoadFailure()).thenReturn(null);
        when(transport.adapters()).thenReturn(List.of());
        when(transport.version()).thenReturn("blecore 1.0");

        BleLifecycleService.AdapterStatus status = service.getAdapterStatus();

        assertEquals("радио не найдено", status.text());
        assertEquals("blecore 1.0", status.tooltip());
        assertFalse(status.available());
    }

    @Test
    @DisplayName("getAdapterStatus: найден адаптер")
    void adapterStatusWithAdapter() {
        Adapter adapter = mock(Adapter.class);
        when(adapter.name()).thenReturn("hci0");
        when(adapter.state()).thenReturn(AdapterState.ON);
        when(transport.getLoadFailure()).thenReturn(null);
        when(transport.adapters()).thenReturn(List.of(adapter));
        when(transport.version()).thenReturn("blecore 1.0");

        BleLifecycleService.AdapterStatus status = service.getAdapterStatus();

        assertTrue(status.available());
        assertEquals("hci0 [ON]", status.text());
        assertEquals("blecore 1.0", status.tooltip());
    }

    @Test
    @DisplayName("getAdapterStatus: исключение при опросе адаптеров")
    void adapterStatusException() {
        when(transport.getLoadFailure()).thenReturn(null);
        when(transport.adapters()).thenThrow(new RuntimeException("boom"));

        BleLifecycleService.AdapterStatus status = service.getAdapterStatus();

        assertFalse(status.available());
        assertEquals("недоступно", status.text());
        assertEquals("boom", status.tooltip());
    }

    @Test
    @DisplayName("open/close/delay/log/command делегируют в pool")
    void delegatesOperations() {
        when(pool.closeClient(3)).thenReturn("closed");

        service.open(3, "AA:BB:CC:DD:EE:FF", 2, true, false, 500);
        verify(pool).createOrUpdate(3, "AA:BB:CC:DD:EE:FF", 2, true, false, 500);

        assertEquals("closed", service.close(3));
        verify(pool).closeClient(3);

        service.setPoolDelay(3, 700);
        verify(pool).setPoolDelay(3, 700);

        service.toggleLog(3, true);
        verify(pool).toggleLog(3, true);

        service.updateCommand(3, "p", "cmd");
        verify(pool).updateCommand(3, "p", "cmd");
    }

    @Test
    @DisplayName("Слушатели сообщений/логов пробрасываются в pool")
    void listenersDelegated() {
        Consumer<String> messageListener = s -> { };
        IntConsumer logListener = i -> { };

        service.setMessageListener(messageListener);
        service.setLogFileStartedListener(logListener);

        verify(pool).setMessageListener(messageListener);
        verify(pool).setLogFileStartedListener(logListener);
    }

    @Test
    @DisplayName("getSavedAddress: возвращает только валидный BLE MAC для вкладки")
    void getSavedAddress() {
        when(properties.getPorts()).thenReturn(new String[]{"AA:BB:CC:DD:EE:FF", "COM3", null});

        assertEquals("AA:BB:CC:DD:EE:FF", service.getSavedAddress(0));
        assertNull(service.getSavedAddress(1));
        assertNull(service.getSavedAddress(2));
        assertNull(service.getSavedAddress(10));
    }

    @Test
    @DisplayName("saveAddressForTab делегирует в properties")
    void saveAddressDelegates() {
        service.saveAddressForTab("AA:BB:CC:DD:EE:FF", 2);

        verify(properties).setPortForTab("AA:BB:CC:DD:EE:FF", 2);
    }

    @Test
    @DisplayName("scanResults: отдаёт строки с типом рекламы и connectable")
    void scanResultsMapsDevices() {
        ScanDevice connectable = new ScanDevice("id-1", "Sensor", -42,
                new ScanMeta("AA:BB:CC:DD:EE:01", AddressType.PUBLIC,
                        AdvType.CONNECTABLE_UNDIRECTED, true, true, false, false, 1000L));
        ScanDevice advertiser = new ScanDevice("id-2", "", -80,
                new ScanMeta("AA:BB:CC:DD:EE:02", AddressType.RANDOM,
                        AdvType.SCANNABLE_UNDIRECTED, false, true, false, false, 2000L));
        when(transport.lastResults()).thenReturn(List.of(connectable, advertiser));

        List<BleLifecycleService.BleDeviceRow> rows = service.scanResults();

        assertEquals(2, rows.size());
        assertEquals("connectable", rows.get(0).type());
        assertEquals("AA:BB:CC:DD:EE:01", rows.get(0).address());
        assertEquals("Sensor", rows.get(0).name());
        assertEquals(-42, rows.get(0).rssi());
        assertTrue(rows.get(0).connectable());
        assertEquals("scannable_undirected", rows.get(1).type());
        assertFalse(rows.get(1).connectable());
    }

    @Test
    @DisplayName("version/stopScan делегируют в транспорт")
    void transportHelpersDelegate() {
        when(transport.version()).thenReturn("blecore 0.4.0");

        assertEquals("blecore 0.4.0", service.version());
        service.stopScan();
        verify(transport).stopScan();
    }

    @Test
    @DisplayName("getAdapterStatus: повторный опрос в окне кэша не трогает нативный стек")
    void adapterStatusCached() {
        when(transport.getLoadFailure()).thenReturn(null);
        when(transport.adapters()).thenReturn(List.of());

        BleLifecycleService.AdapterStatus first = service.getAdapterStatus();
        BleLifecycleService.AdapterStatus second = service.getAdapterStatus();

        assertSame(first, second);
        verify(transport, times(1)).adapters();
    }
}
