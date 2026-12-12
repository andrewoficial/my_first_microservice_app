package org.example.services.uiagnistic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.NoSuchElementException;

import org.example.services.TabService;
import org.example.transport.ble.BleDeviceEntry;
import org.example.transport.hid.HidDeviceEntry;
import org.example.transport.hid.HidDeviceTypeFilter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class ConnectionCardsServiceTest {
    private static final long L_5 = 5L;
    private static final long L_7 = 7L;
    private static final int N_10 = 10;
    private static final int N_11 = 11;
    private static final int N_22 = 22;
    private static final int N_3 = 3;
    private static final int N_9 = 9;
    private static final int N_H1234 = 0x1234;
    private static final int N_H5678 = 0x5678;
    private static final int N_neg40 = -40;

    private final TabService tabService = mock(TabService.class);
    private final HidLifecycleService hid = mock(HidLifecycleService.class);
    private final BleLifecycleService ble = mock(BleLifecycleService.class);
    private final WebSocketLifecycleService ws = mock(WebSocketLifecycleService.class);

    private ConnectionCardsService service;

    @BeforeEach
    void setUp() {
        service = new ConnectionCardsService(tabService, hid, ble, ws);
    }

    @Test
    @DisplayName("hidMasks: ALL/MULTIGASSENSE/MIKROSENSE с подписями")
    void hidMasksList() {
        List<ConnectionCardsService.MaskOption> masks = service.hidMasks();

        assertEquals(N_3, masks.size());
        assertEquals("ALL", masks.get(0).name());
        assertEquals("Все типы", masks.get(0).label());
    }

    @Test
    @DisplayName("hidCard: маппит устройства, маску и выбранный путь")
    void hidCardMapsDevices() {
        HidDeviceEntry entry = mock(HidDeviceEntry.class);
        when(entry.getPath()).thenReturn("hid-path");
        when(entry.getDisplayLabel()).thenReturn("MGS 123");
        when(entry.getDeviceType()).thenReturn(org.example.core.utilites.Constants
                .SupportedHidDeviceType.MULTIGASSENSE);
        when(entry.getVendorId()).thenReturn(N_H1234);
        when(entry.getProductId()).thenReturn(N_H5678);
        when(entry.getSerialNumber()).thenReturn("SN");
        when(hid.refreshDevices(true, HidDeviceTypeFilter.MULTIGASSENSE))
                .thenReturn(List.of(entry));
        when(hid.getActiveDevice()).thenReturn(entry);

        ConnectionCardsService.HidCard card = service.hidCard(true, "MULTIGASSENSE");

        verify(hid).refreshDevices(true, HidDeviceTypeFilter.MULTIGASSENSE);
        assertEquals(1, card.devices().size());
        assertEquals("hid-path", card.devices().get(0).path());
        assertEquals("MGS 123", card.devices().get(0).label());
        assertEquals("MULTIGASSENSE", card.devices().get(0).type());
        assertEquals("hid-path", card.selectedPath());
    }

    @Test
    @DisplayName("hidCard: неизвестная маска трактуется как ALL")
    void hidCardUnknownMaskFallsBackToAll() {
        when(hid.refreshDevices(true, HidDeviceTypeFilter.ALL)).thenReturn(List.of());

        service.hidCard(true, "??? ");

        verify(hid).refreshDevices(true, HidDeviceTypeFilter.ALL);
    }

    @Test
    @DisplayName("hidCard: ошибка нативного стека → IllegalStateException")
    void hidCardNativeFailure() {
        when(hid.refreshDevices(true, HidDeviceTypeFilter.ALL))
                .thenThrow(new NoClassDefFoundError("hidapi"));

        assertThrows(IllegalStateException.class, () -> service.hidCard(true, "ALL"));
    }

    @Test
    @DisplayName("selectHidDevice: пустой путь снимает выбор, путь ищется по findDevice")
    void selectHidDevice() {
        HidDeviceEntry entry = mock(HidDeviceEntry.class);
        when(entry.getPath()).thenReturn("p");
        when(hid.findDevice("p")).thenReturn(entry);
        when(hid.getActiveDevice()).thenReturn(entry);

        service.selectHidDevice("p");
        verify(hid).selectDevice(entry);

        service.selectHidDevice("   ");
        verify(hid).selectDevice((HidDeviceEntry) null);
    }

    @Test
    @DisplayName("bleCard: адаптер, устройства, сохранённый адрес и состояние")
    void bleCardSnapshot() {
        when(tabService.getClientIdByTab(2)).thenReturn(N_22);
        when(ble.getAdapterStatus()).thenReturn(
                new BleLifecycleService.AdapterStatus("адаптер", "tooltip", true));
        BleDeviceEntry device = mock(BleDeviceEntry.class);
        when(device.getAddress()).thenReturn("AA:BB:CC:DD:EE:FF");
        when(device.getName()).thenReturn("Sensor");
        when(device.getRssi()).thenReturn(N_neg40);
        when(device.isConnectable()).thenReturn(true);
        when(ble.getCachedDevices()).thenReturn(List.of(device));
        when(ble.isOpen(N_22)).thenReturn(true);
        when(ble.isScanning()).thenReturn(false);
        when(ble.getSavedAddress(2)).thenReturn("AA:BB:CC:DD:EE:FF");

        ConnectionCardsService.BleCard card = service.bleCard(2);

        assertEquals("адаптер", card.adapterText());
        assertTrue(card.open());
        assertFalse(card.scanning());
        assertEquals("BLE подключён", card.state());
        assertEquals("AA:BB:CC:DD:EE:FF", card.devices().get(0).address());
        assertEquals("AA:BB:CC:DD:EE:FF", card.savedAddress());
    }

    @Test
    @DisplayName("bleCard: во время скана состояние «Поиск»")
    void bleCardScanningState() {
        when(tabService.getClientIdByTab(0)).thenReturn(N_10);
        when(ble.getAdapterStatus()).thenReturn(
                new BleLifecycleService.AdapterStatus("ok", "", true));
        when(ble.isScanning()).thenReturn(true);

        assertEquals("Поиск BLE-устройств…", service.bleCard(0).state());
    }

    @Test
    @DisplayName("bleCard: ошибка подключения попадает в состояние и журнал")
    void bleCardExposesConnectionError() {
        when(tabService.getClientIdByTab(0)).thenReturn(N_10);
        when(ble.getAdapterStatus()).thenReturn(
                new BleLifecycleService.AdapterStatus("ok", "", true));
        when(ble.lastMessage()).thenReturn("BLE: не удалось подключиться: NUS RX missing");
        when(ble.lastMessageSeq()).thenReturn(L_7);
        when(ble.messagesSince(L_5)).thenReturn(List.of(
                new org.example.services.connectionPool.BlePoolService.MessageLine(
                        L_7, "BLE: не удалось подключиться: NUS RX missing")));

        ConnectionCardsService.BleCard card = service.bleCard(0, L_5);

        assertEquals("BLE: не удалось подключиться: NUS RX missing", card.state());
        assertEquals(L_7, card.lastSeq());
        assertEquals(1, card.messages().size());
        assertEquals("BLE: не удалось подключиться: NUS RX missing",
                card.messages().get(0).text());
    }

    @Test
    @DisplayName("bleOpen: без адреса — IllegalArgumentException")
    void bleOpenRequiresAddress() {
        assertThrows(IllegalArgumentException.class, () -> service.bleOpen(0, " ", 0));
        verify(ble, never()).open(0, " ", 0, false, false, 0);
    }

    @Test
    @DisplayName("bleOpen/bleClose: работают через clientId вкладки и сохраняют адрес")
    void bleOpenClose() {
        when(tabService.getClientIdByTab(1)).thenReturn(N_11);
        when(ble.getAdapterStatus()).thenReturn(
                new BleLifecycleService.AdapterStatus("ok", "", true));
        when(ble.getSavedAddress(1)).thenReturn("AA:BB");

        service.bleOpen(1, "AA:BB", N_3);
        verify(ble).open(N_11, "AA:BB", N_3, false, false, 0);
        verify(ble).saveAddressForTab("AA:BB", 1);

        service.bleClose(1);
        verify(ble).close(N_11);
    }

    @Test
    @DisplayName("bleCard: неизвестная вкладка → NoSuchElementException")
    void bleUnknownTab() {
        when(tabService.getClientIdByTab(N_9)).thenReturn(-1);
        assertThrows(NoSuchElementException.class, () -> service.bleCard(N_9));
    }

    @Test
    @DisplayName("wsCard: разбирает ws://host:port и признак сохранённого пароля")
    void wsCardParsesAddress() {
        when(ws.getSavedAddress()).thenReturn("ws://192.168.1.5:8002");
        when(ws.getSavedLogin()).thenReturn("root");
        when(ws.getSavedPassword()).thenReturn("secret");

        ConnectionCardsService.WsCard card = service.wsCard();

        assertEquals("192.168.1.5", card.host());
        assertEquals("8002", card.port());
        assertEquals("root", card.login());
        assertTrue(card.passwordSaved());
    }

    @Test
    @DisplayName("saveWs: собирает ws://host:port, сохраняет логин и пароль")
    void saveWsBuildsAddress() {
        service.saveWs("10.0.0.5", "9000", "user", "pass");

        verify(ws).saveAddress("ws://10.0.0.5:9000");
        verify(ws).saveLogin("user");
        verify(ws).savePassword("pass");
    }

    @Test
    @DisplayName("saveWs: пустой адрес отклоняется, пустой пароль не перезаписывается")
    void saveWsValidationAndBlankPassword() {
        assertThrows(IllegalArgumentException.class, () -> service.saveWs(" ", "1", "u", null));

        service.saveWs("host", "", "u", "  ");
        verify(ws).saveAddress("ws://host");
        verify(ws).saveLogin("u");
        verify(ws, never()).savePassword("  ");
    }

    @Test
    @DisplayName("wsCard: пустые настройки дают пустые поля")
    void wsCardEmpty() {
        ConnectionCardsService.WsCard card = service.wsCard();
        assertEquals("", card.host());
        assertEquals("", card.port());
        assertEquals("", card.login());
        assertFalse(card.passwordSaved());
    }
}
