package org.example.service;

import java.util.List;
import java.util.NoSuchElementException;
import org.example.services.ConnectionSettingsService;
import org.example.services.LeftPanelService;
import org.example.services.PortLifecycleService;
import org.example.services.TabService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Сценарий левой панели: собирает state, порт и статус соединения в один snapshot.
 */
class LeftPanelServiceTest {

    private final TabService tabService = mock(TabService.class);
    private final ConnectionSettingsService connectionSettingsService =
            mock(ConnectionSettingsService.class);
    private final PortLifecycleService portLifecycle = mock(PortLifecycleService.class);

    private LeftPanelService service;

    @BeforeEach
    void setUp() {
        service = new LeftPanelService(tabService, connectionSettingsService, portLifecycle);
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
        when(tabService.getClientIdByTab(0)).thenReturn(10);
        when(tabService.getClientIdByTab(1)).thenReturn(-1);
        mockConnectionSettings(10);
        when(connectionSettingsService.getComPortComboNumber(10)).thenReturn(1);
        when(portLifecycle.checkPortStatus(1, 0)).thenReturn(
                new PortLifecycleService.PortStatus(true, 0, true, null));

        List<LeftPanelService.TabSettings> tabs = service.tabs();

        assertEquals(1, tabs.size());
        LeftPanelService.TabSettings tab = tabs.get(0);
        assertEquals(0, tab.tabNumber());
        assertEquals(10, tab.clientId());
        assertEquals("ARD_FEE_BRD_METER", tab.protocolId());
        assertEquals("ДМ-1", tab.deviceName());
        assertEquals(1, tab.dataBitsIndex());
        assertEquals(0, tab.parityIndex());
        assertEquals(1, tab.stopBitsIndex());
        assertEquals("/", tab.prefix());
        assertEquals("getTemp", tab.command());
        assertTrue(tab.connected());
    }

    @Test
    @DisplayName("addTab: создаёт вкладку и clientId")
    void addTabCreatesBothTabAndClientId() {
        when(connectionSettingsService.ensureClientId(3)).thenReturn(33);

        LeftPanelService.TabCreated created = service.addTab(3);

        verify(tabService).addTab(3);
        assertEquals(3, created.tabNumber());
        assertEquals(33, created.clientId());
    }

    @Test
    @DisplayName("removeTab: закрывает порт только при валидном clientId")
    void removeTabClosesPortOnlyForValidClient() {
        when(tabService.getClientIdByTab(2)).thenReturn(22);
        assertEquals(2, service.removeTab(2));
        verify(portLifecycle).closePort(22);
        verify(tabService).removeTab(2);

        when(tabService.getClientIdByTab(5)).thenReturn(-1);
        assertEquals(5, service.removeTab(5));
        verify(portLifecycle, never()).closePort(-1);
        verify(tabService).removeTab(5);
    }

    @Test
    @DisplayName("updateSettings: применяются только переданные поля")
    void updateSettingsAppliesOnlyProvidedFields() {
        when(tabService.getClientIdByTab(1)).thenReturn(11);
        mockConnectionSettings(11);
        when(connectionSettingsService.getProtocol(11)).thenReturn(4);
        when(connectionSettingsService.getBaudRate(11)).thenReturn(3);
        when(connectionSettingsService.getDataBits(11)).thenReturn(1);
        when(connectionSettingsService.getParity(11)).thenReturn(0);
        when(connectionSettingsService.getStopBits(11)).thenReturn(1);
        when(connectionSettingsService.getDeviceName(11)).thenReturn("ДМ-2");
        when(connectionSettingsService.getPrefix(11)).thenReturn("@");
        when(connectionSettingsService.getCommand(11)).thenReturn("getPress");
        when(connectionSettingsService.getComPortComboNumber(11)).thenReturn(2);
        when(portLifecycle.checkPortStatus(2, 1)).thenReturn(
                new PortLifecycleService.PortStatus(false, -1, false, null));

        LeftPanelService.TabSettings result = service.updateSettings(1,
                new LeftPanelService.ConnectionSettingsUpdate(
                        4, 2, 3, 1, 0, 1, "ДМ-2", "@", "getPress"));

        verify(connectionSettingsService).updateProtocol(11, 4);
        verify(connectionSettingsService).setComPortComboNumber(11, 2);
        verify(connectionSettingsService).updateBaudRate(11, 3);
        verify(connectionSettingsService).updateDataBits(11, 1);
        verify(connectionSettingsService).updateParity(11, 0);
        verify(connectionSettingsService).updateStopBits(11, 1);
        verify(connectionSettingsService).setDeviceName(11, "ДМ-2");
        verify(connectionSettingsService).setPrefix(11, "@");
        verify(connectionSettingsService).setCommand(11, "getPress");
        assertEquals(4, result.protocolIndex());
        assertEquals(2, result.portIndex());
        assertEquals("ДМ-2", result.deviceName());
    }

    @Test
    @DisplayName("connect: нет COM-порта → IllegalArgumentException, openPort не зовётся")
    void connectWithoutPortFailsFast() {
        when(tabService.getClientIdByTab(1)).thenReturn(11);
        when(connectionSettingsService.getProtocol(11)).thenReturn(4);
        when(connectionSettingsService.getComPortComboNumber(11)).thenReturn(-1);

        assertThrows(IllegalArgumentException.class, () -> service.connect(1));
        verify(portLifecycle, never()).openPort(11, -1, 4);
    }

    @Test
    @DisplayName("Неизвестная вкладка → NoSuchElementException")
    void unknownTabFails() {
        when(tabService.getClientIdByTab(9)).thenReturn(null);

        assertThrows(NoSuchElementException.class, () -> service.tabSettings(9));
        assertThrows(NoSuchElementException.class, () -> service.connect(9));
        assertThrows(NoSuchElementException.class, () -> service.disconnect(9));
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
    }
}
