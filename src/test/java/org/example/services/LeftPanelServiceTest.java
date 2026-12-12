package org.example.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.NoSuchElementException;

import org.example.core.ConnectionType;
import org.example.services.ConnectionSettingsService;
import org.example.services.LeftPanelService;
import org.example.services.PollingService;
import org.example.services.TabService;
import org.example.services.uiagnistic.SerialLifecycleService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Сценарий левой панели: собирает state, порт и статус соединения в один snapshot.
 */
class LeftPanelServiceTest {
    private static final int N_10 = 10;
    private static final int N_11 = 11;
    private static final int N_22 = 22;
    private static final int N_3 = 3;
    private static final int N_33 = 33;
    private static final int N_4 = 4;
    private static final int N_5 = 5;
    private static final int N_7 = 7;
    private static final int N_9 = 9;

    private final TabService tabService = mock(TabService.class);
    private final ConnectionSettingsService connectionSettingsService =
            mock(ConnectionSettingsService.class);
    private final SerialLifecycleService portLifecycle = mock(SerialLifecycleService.class);
    private final PollingService pollingService = mock(PollingService.class);

    private LeftPanelService service;

    @BeforeEach
    void setUp() {
        service = new LeftPanelService(
                tabService, connectionSettingsService, portLifecycle, pollingService);
    }

    @Test
    @DisplayName("protocols: индексы совпадают с порядком реестра")
    void protocolsHaveStableIndexes() {
        List<LeftPanelService.ProtocolOption> protocols = service.protocols();

        assertFalse(protocols.isEmpty());
        for (int i = 0; i < protocols.size(); i++) {
            assertEquals(i, protocols.get(i).index());
            assertNotNull(protocols.get(i).id());
        }
    }

    @Test
    @DisplayName("tabs: собирает полный snapshot и статус занятости порта")
    void tabsBuildFullSnapshot() {
        when(tabService.getStateSize()).thenReturn(2);
        when(tabService.getClientIdByTab(0)).thenReturn(N_10);
        when(tabService.getClientIdByTab(1)).thenReturn(-1);
        mockConnectionSettings(N_10);
        when(connectionSettingsService.getComPortComboNumber(N_10)).thenReturn(1);
        when(portLifecycle.isClientPortOpen(N_10)).thenReturn(true);
        when(portLifecycle.checkPortStatus(1, 0)).thenReturn(
                new SerialLifecycleService.PortStatus(true, 0, true, null));

        List<LeftPanelService.TabSettings> tabs = service.tabs();

        assertEquals(1, tabs.size());
        LeftPanelService.TabSettings tab = tabs.get(0);
        assertEquals(0, tab.tabNumber());
        assertEquals(N_10, tab.clientId());
        assertEquals("ARD_FEE_BRD_METER", tab.protocolId());
        assertEquals("ДМ-1", tab.deviceName());
        assertEquals(1, tab.dataBitsIndex());
        assertEquals(0, tab.parityIndex());
        assertEquals(1, tab.stopBitsIndex());
        assertEquals("/", tab.prefix());
        assertEquals("getTemp", tab.command());
        assertTrue(tab.connected());
        assertEquals("COM", tab.connectionType());
        assertEquals(N_3, tab.stringEndianIndex());
    }

    @Test
    @DisplayName("catalog: тип связи и индексы комбо совпадают со Swing")
    void catalogMatchesSwingCombos() {
        when(portLifecycle.listPorts()).thenReturn(List.of(
                new SerialLifecycleService.PortInfo(0, "COM3", "USB")));

        LeftPanelService.LeftPanelCatalog catalog = service.catalog();

        assertEquals("COM", catalog.connectionTypes().get(0).name());
        assertEquals("COM", catalog.connectionTypes().get(0).label());
        assertEquals(N_4, catalog.connectionTypes().size());
        assertEquals("ARD_FEE_BRD_METER", catalog.protocols().get(0).label());
        assertEquals(0, catalog.protocols().get(0).index());
        assertEquals("COM3 (USB)", catalog.ports().get(0).label());
        assertEquals("COM3", catalog.ports().get(0).name());
        assertFalse(catalog.baudRates().isEmpty());
        assertEquals("5", catalog.dataBits().get(0).label());
        assertEquals("NO", catalog.parities().get(0).label());
        assertEquals("1", catalog.stopBits().get(0).label());
        assertEquals("Нет", catalog.stringEndians().get(0).label());
    }

    @Test
    @DisplayName("addTab: создаёт вкладку и clientId")
    void addTabCreatesBothTabAndClientId() {
        when(connectionSettingsService.ensureClientId(N_3)).thenReturn(N_33);

        LeftPanelService.TabCreated created = service.addTab(N_3);

        verify(tabService).addTab(N_3);
        assertEquals(N_3, created.tabNumber());
        assertEquals(N_33, created.clientId());
    }

    @Test
    @DisplayName("removeTab: закрывает порт только при валидном clientId")
    void removeTabClosesPortOnlyForValidClient() {
        when(tabService.getClientIdByTab(2)).thenReturn(N_22);
        assertEquals(2, service.removeTab(2));
        verify(portLifecycle).closePort(N_22);
        verify(tabService).removeTab(2);

        when(tabService.getClientIdByTab(N_5)).thenReturn(-1);
        assertEquals(N_5, service.removeTab(N_5));
        verify(portLifecycle, never()).closePort(-1);
        verify(tabService).removeTab(N_5);
    }

    @Test
    @DisplayName("updateSettings: применяются только переданные поля")
    void updateSettingsAppliesOnlyProvidedFields() {
        when(tabService.getClientIdByTab(1)).thenReturn(N_11);
        mockConnectionSettings(N_11);
        when(connectionSettingsService.getProtocol(N_11)).thenReturn(N_4);
        when(connectionSettingsService.getBaudRate(N_11)).thenReturn(N_3);
        when(connectionSettingsService.getDataBits(N_11)).thenReturn(1);
        when(connectionSettingsService.getParity(N_11)).thenReturn(0);
        when(connectionSettingsService.getStopBits(N_11)).thenReturn(1);
        when(connectionSettingsService.getDeviceName(N_11)).thenReturn("ДМ-2");
        when(connectionSettingsService.getPrefix(N_11)).thenReturn("@");
        when(connectionSettingsService.getCommand(N_11)).thenReturn("getPress");
        when(connectionSettingsService.getComPortComboNumber(N_11)).thenReturn(2);
        when(connectionSettingsService.getConnectionType(N_11)).thenReturn(ConnectionType.HID);
        when(connectionSettingsService.getStringEndian(N_11)).thenReturn(2);
        when(portLifecycle.checkPortStatus(2, 1)).thenReturn(
                new SerialLifecycleService.PortStatus(false, -1, false, null));

        LeftPanelService.TabSettings result = service.updateSettings(1,
                new LeftPanelService.ConnectionSettingsUpdate(
                        N_4, 2, N_3, 1, 0, 1, "ДМ-2", "@", "getPress", "HID", 2, null));

        verify(connectionSettingsService).updateProtocol(N_11, N_4);
        verify(connectionSettingsService).setComPortComboNumber(N_11, 2);
        verify(connectionSettingsService).updateBaudRate(N_11, N_3);
        verify(connectionSettingsService).updateDataBits(N_11, 1);
        verify(connectionSettingsService).updateParity(N_11, 0);
        verify(connectionSettingsService).updateStopBits(N_11, 1);
        verify(connectionSettingsService).setDeviceName(N_11, "ДМ-2");
        verify(connectionSettingsService).setPrefix(N_11, "@");
        verify(connectionSettingsService).setCommand(N_11, "getPress");
        verify(connectionSettingsService).updateConnectionType(N_11, ConnectionType.HID);
        verify(connectionSettingsService).updateStringEndian(N_11, 2);
        assertEquals(N_4, result.protocolIndex());
        assertEquals(2, result.portIndex());
        assertEquals("ДМ-2", result.deviceName());
        assertEquals("HID", result.connectionType());
        assertEquals(2, result.stringEndianIndex());
    }

    @Test
    @DisplayName("updateSettings: COM50 ищется по имени, а не по чужому индексу списка")
    void updateSettingsResolvesPortBySystemName() {
        when(tabService.getClientIdByTab(1)).thenReturn(N_11);
        mockConnectionSettings(N_11);
        when(connectionSettingsService.getComPortComboNumber(N_11)).thenReturn(N_7);
        when(portLifecycle.indexOfSystemName("COM50")).thenReturn(N_7);
        when(portLifecycle.checkPortStatus(N_7, 1)).thenReturn(
                new SerialLifecycleService.PortStatus(false, -1, false, null));

        service.updateSettings(1, new LeftPanelService.ConnectionSettingsUpdate(
                null, 0, null, null, null, null, null, null, null, null, null, "COM50"));

        verify(connectionSettingsService).setComPortComboNumber(N_11, N_7);
        verify(connectionSettingsService, never()).setComPortComboNumber(N_11, 0);
    }

    @Test
    @DisplayName("connect: нет COM-порта → IllegalArgumentException, openPort не зовётся")
    void connectWithoutPortFailsFast() {
        when(tabService.getClientIdByTab(1)).thenReturn(N_11);
        when(connectionSettingsService.getProtocol(N_11)).thenReturn(N_4);
        when(connectionSettingsService.getComPortComboNumber(N_11)).thenReturn(-1);

        assertThrows(IllegalArgumentException.class, () -> service.connect(1));
        verify(portLifecycle, never()).openPort(N_11, -1, N_4);
    }

    @Test
    @DisplayName("Неизвестная вкладка → NoSuchElementException")
    void unknownTabFails() {
        when(tabService.getClientIdByTab(N_9)).thenReturn(null);

        assertThrows(NoSuchElementException.class, () -> service.tabSettings(N_9));
        assertThrows(NoSuchElementException.class, () -> service.connect(N_9));
        assertThrows(NoSuchElementException.class, () -> service.disconnect(N_9));
    }

    @Test
    @DisplayName("setLogging: без открытого порта — IllegalStateException")
    void loggingRequiresOpenPort() {
        when(tabService.getClientIdByTab(1)).thenReturn(N_11);
        when(pollingService.getCollectorByClientId(N_11)).thenReturn(null);

        assertThrows(IllegalStateException.class, () -> service.setLogging(1, true));
        verify(pollingService, never()).toggleLog(N_11, true);
        verify(connectionSettingsService, never()).notifyUi(N_11);
    }

    private void mockConnectionSettings(int clientId) {
        when(connectionSettingsService.getProtocol(clientId)).thenReturn(0);
        when(connectionSettingsService.getDeviceName(clientId)).thenReturn("ДМ-1");
        when(connectionSettingsService.getBaudRate(clientId)).thenReturn(2);
        when(connectionSettingsService.getDataBits(clientId)).thenReturn(1);
        when(connectionSettingsService.getParity(clientId)).thenReturn(0);
        when(connectionSettingsService.getStopBits(clientId)).thenReturn(1);
        when(connectionSettingsService.getPrefix(clientId)).thenReturn("/");
        when(connectionSettingsService.getCommand(clientId)).thenReturn("getTemp");
        when(connectionSettingsService.getConnectionType(clientId)).thenReturn(ConnectionType.COM);
        when(connectionSettingsService.getStringEndian(clientId)).thenReturn(N_3);
    }
}
