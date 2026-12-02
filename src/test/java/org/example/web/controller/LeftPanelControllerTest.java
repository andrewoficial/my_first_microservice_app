package org.example.web.controller;

import org.example.services.ConnectionSettingsService;
import org.example.services.PortLifecycleService;
import org.example.services.TabService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Characterization тестов контроллера левой панели: тот же стиль, что и
 * {@link WebControllersCharacterizationTest} — без Spring-контекста, сервисы мокаются.
 */
class LeftPanelControllerTest {

    private final TabService tabService = mock(TabService.class);
    private final ConnectionSettingsService connectionSettingsService = mock(ConnectionSettingsService.class);
    private final PortLifecycleService portLifecycleService = mock(PortLifecycleService.class);

    private LeftPanelController controller;

    @BeforeEach
    void setUp() {
        controller = new LeftPanelController(tabService, connectionSettingsService, portLifecycleService);
    }

    // ------------------------------------------------------------------
    // Справочники
    // ------------------------------------------------------------------

    @Test
    @DisplayName("protocols: индексы совпадают с порядком реестра, id/title из ProtocolEntry")
    void protocolsList() {
        List<Map<String, Object>> list = controller.protocols();

        assertFalse(list.isEmpty());
        for (int i = 0; i < list.size(); i++) {
            assertEquals(i, list.get(i).get("index"));
        }
        assertTrue(list.get(0).containsKey("id"));
        assertTrue(list.get(0).containsKey("title"));
    }

    @Test
    @DisplayName("ports: отдаёт PortInfo из PortLifecycleService как есть")
    void portsList() {
        when(portLifecycleService.listPorts()).thenReturn(List.of(
                new PortLifecycleService.PortInfo(0, "COM3", "USB-SERIAL"),
                new PortLifecycleService.PortInfo(1, "COM7", "Arduino")));

        List<PortLifecycleService.PortInfo> ports = controller.ports();

        assertEquals(2, ports.size());
        assertEquals("COM3", ports.get(0).systemName());
        assertEquals(1, ports.get(1).index());
    }

    // ------------------------------------------------------------------
    // Вкладки
    // ------------------------------------------------------------------

    @Test
    @DisplayName("tabs: отдаёт только существующие вкладки с настройками и connected")
    void tabsList() {
        when(tabService.getStateSize()).thenReturn(2);
        when(tabService.getClientIdByTab(0)).thenReturn(10);
        when(tabService.getClientIdByTab(1)).thenReturn(-1);
        when(connectionSettingsService.getProtocol(10)).thenReturn(4);
        when(connectionSettingsService.getComPortComboNumber(10)).thenReturn(1);
        when(connectionSettingsService.getDeviceName(10)).thenReturn("ДМ-1");
        when(connectionSettingsService.getBaudRate(10)).thenReturn(2);
        when(portLifecycleService.checkPortStatus(1, 0)).thenReturn(new PortLifecycleService.PortStatus(
                true, 0, true, null));

        List<Map<String, Object>> tabs = controller.tabs();

        assertEquals(1, tabs.size());
        Map<String, Object> tab = tabs.get(0);
        assertEquals(0, tab.get("tabNumber"));
        assertEquals(10, tab.get("clientId"));
        assertEquals(4, tab.get("protocolIndex"));
        assertEquals("ДМ-1", tab.get("deviceName"));
        assertEquals(Boolean.TRUE, tab.get("connected"));
    }

    @Test
    @DisplayName("addTab: создаёт вкладку и clientId")
    void addTab() {
        when(connectionSettingsService.ensureClientId(3)).thenReturn(33);

        Map<String, Object> response = controller.addTab(3);

        verify(tabService).addTab(3);
        assertEquals(3, response.get("tabNumber"));
        assertEquals(33, response.get("clientId"));
    }

    @Test
    @DisplayName("removeTab: с открытым портом — closePort + removeTab; без clientId — только removeTab")
    void removeTab() {
        when(tabService.getClientIdByTab(2)).thenReturn(22);
        controller.removeTab(2);
        verify(portLifecycleService).closePort(22);
        verify(tabService).removeTab(2);

        when(tabService.getClientIdByTab(5)).thenReturn(-1);
        controller.removeTab(5);
        verify(portLifecycleService, never()).closePort(-1);
        verify(tabService).removeTab(5);
    }

    // ------------------------------------------------------------------
    // Настройки и соединение
    // ------------------------------------------------------------------

    @Test
    @DisplayName("settings: применяются только переданные поля")
    void updateSettings() {
        when(tabService.getClientIdByTab(1)).thenReturn(11);
        when(connectionSettingsService.getProtocol(11)).thenReturn(7);
        when(connectionSettingsService.getComPortComboNumber(11)).thenReturn(2);
        when(connectionSettingsService.getBaudRate(11)).thenReturn(1);

        Map<String, Object> response = controller.updateSettings(1,
                new LeftPanelController.ConnectionSettings(7, 2, null));

        verify(connectionSettingsService).updateProtocol(11, 7);
        verify(connectionSettingsService).setComPortComboNumber(11, 2);
        verify(connectionSettingsService, never()).updateBaudRate(11, 0);
        assertEquals(7, response.get("protocolIndex"));
        assertEquals(2, response.get("portIndex"));
        assertEquals(1, response.get("baudIndex"));
    }

    @Test
    @DisplayName("settings/connect/disconnect: несозданная вкладка — 404")
    void unknownTabGives404() {
        when(tabService.getClientIdByTab(9)).thenReturn(null);

        ResponseStatusException e1 = assertThrows(ResponseStatusException.class,
                () -> controller.updateSettings(9, new LeftPanelController.ConnectionSettings(0, 0, 0)));
        assertEquals(HttpStatus.NOT_FOUND, e1.getStatusCode());

        ResponseStatusException e2 = assertThrows(ResponseStatusException.class,
                () -> controller.connect(9));
        assertEquals(HttpStatus.NOT_FOUND, e2.getStatusCode());

        ResponseStatusException e3 = assertThrows(ResponseStatusException.class,
                () -> controller.disconnect(9));
        assertEquals(HttpStatus.NOT_FOUND, e3.getStatusCode());
    }

    @Test
    @DisplayName("connect: берёт сохранённые protocol/port индексы и открывает порт")
    void connect() {
        when(tabService.getClientIdByTab(1)).thenReturn(11);
        when(connectionSettingsService.getProtocol(11)).thenReturn(4);
        when(connectionSettingsService.getComPortComboNumber(11)).thenReturn(2);
        when(portLifecycleService.openPort(11, 2, 4)).thenReturn(
                new PortLifecycleService.PortOpenResult("открыт", true, "COM5"));

        PortLifecycleService.PortOpenResult result = controller.connect(1);

        verify(portLifecycleService).openPort(11, 2, 4);
        assertTrue(result.isSuccess());
        assertEquals("COM5", result.getPortSystemName());
    }

    @Test
    @DisplayName("connect: порт не выбран (combo -1) — 400, openPort не вызывается")
    void connectWithoutPortGives400() {
        when(tabService.getClientIdByTab(1)).thenReturn(11);
        when(connectionSettingsService.getComPortComboNumber(11)).thenReturn(-1);

        ResponseStatusException e = assertThrows(ResponseStatusException.class,
                () -> controller.connect(1));

        assertEquals(HttpStatus.BAD_REQUEST, e.getStatusCode());
        verify(portLifecycleService, never()).openPort(11, -1, 0);
    }

    @Test
    @DisplayName("disconnect: возвращает сообщение от closePort")
    void disconnect() {
        when(tabService.getClientIdByTab(1)).thenReturn(11);
        when(portLifecycleService.closePort(11)).thenReturn("Порт закрыт");

        Map<String, Object> response = controller.disconnect(1);

        verify(portLifecycleService).closePort(11);
        assertEquals("Порт закрыт", response.get("message"));
    }
}
