package org.example.web.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;

import org.example.services.LeftPanelService;
import org.example.services.uiagnistic.SerialLifecycleService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/**
 * Контроллер левой панели — тонкий HTTP-адаптер: сервисы мокаются,
 * проверяются только коды ошибок и проброс вызовов.
 */
class LeftPanelControllerTest {

    private final LeftPanelService service = mock(LeftPanelService.class);
    private LeftPanelController controller;

    @BeforeEach
    void setUp() {
        controller = new LeftPanelController(service);
    }

    @Test
    @DisplayName("Справочники и вкладки просто пробрасываются из сервиса")
    void queriesDelegateToService() {
        List<LeftPanelService.ProtocolOption> protocols = List.of(
                new LeftPanelService.ProtocolOption(0, "DEMO_PROTOCOL", "DEMO_PROTOCOL"));
        List<SerialLifecycleService.PortInfo> ports = List.of(
                new SerialLifecycleService.PortInfo(0, "COM3", "USB-SERIAL"));
        List<LeftPanelService.TabSettings> tabs = List.of(new LeftPanelService.TabSettings(
                0, 10, 4, "OWON_SPE3051", "ДМ-1", 2, 1, 1, 0, 1, "/", "getTemp", true, null,
                "COM", 0, false, false));

        when(service.protocols()).thenReturn(protocols);
        when(service.ports()).thenReturn(ports);
        when(service.baudRates()).thenReturn(List.of(9600, 115200));
        when(service.tabs()).thenReturn(tabs);

        assertEquals(protocols, controller.protocols());
        assertEquals(ports, controller.ports());
        assertEquals(List.of(9600, 115200), controller.baudRates());
        assertEquals(tabs, controller.tabs());

        LeftPanelService.LeftPanelCatalog catalog = new LeftPanelService.LeftPanelCatalog(
                List.of(new LeftPanelService.ConnectionTypeOption("COM", "COM")),
                List.of(new LeftPanelService.NamedOption(0, "DEMO_PROTOCOL")),
                List.of(),
                List.of(new LeftPanelService.NamedOption(0, "9600")),
                List.of(),
                List.of(),
                List.of(),
                List.of());
        when(service.catalog()).thenReturn(catalog);
        assertEquals(catalog, controller.catalog());
    }

    @Test
    @DisplayName("settings GET/POST пробрасываются в сервис")
    void settingsDelegateToService() {
        LeftPanelService.TabSettings settings = new LeftPanelService.TabSettings(
                1, 11, 7, "DEMO_PROTOCOL", "ДМ-1", 1, 2, 1, 0, 1, "/", "getTemp", false, null,
                "COM", 0, false, false);
        LeftPanelService.ConnectionSettingsUpdate update =
                new LeftPanelService.ConnectionSettingsUpdate(
                        7, 2, 1, null, null, null, null, null, null, null, null, null);
        when(service.tabSettings(1)).thenReturn(settings);
        when(service.updateSettings(1, update)).thenReturn(settings);

        assertEquals(settings, controller.settings(1));
        assertEquals(settings, controller.updateSettings(1, update));
        verify(service).updateSettings(1, update);
    }

    @Test
    @DisplayName("addTab/removeTab пробрасываются в сервис")
    void tabLifecycleDelegatesToService() {
        when(service.addTab(3)).thenReturn(new LeftPanelService.TabCreated(3, 33));
        when(service.removeTab(2)).thenReturn(2);

        LeftPanelService.TabCreated created = controller.addTab(3);
        Map<String, Object> removed = controller.removeTab(2);

        verify(service).removeTab(2);
        assertEquals(3, created.tabNumber());
        assertEquals(33, created.clientId());
        assertEquals(2, removed.get("removed"));
    }

    @Test
    @DisplayName("connect/disconnect пробрасываются в сервис")
    void connectionDelegatesToService() {
        when(service.connect(1)).thenReturn(
                new SerialLifecycleService.PortOpenResult("открыт", true, "COM5"));
        when(service.disconnect(1)).thenReturn("Порт закрыт");

        SerialLifecycleService.PortOpenResult result = controller.connect(1);
        Map<String, Object> disconnected = controller.disconnect(1);

        assertTrue(result.isSuccess());
        assertEquals("COM5", result.getPortSystemName());
        assertEquals("Порт закрыт", disconnected.get("message"));
    }

    @Test
    @DisplayName("NoSuchElementException → 404, IllegalArgumentException → 400")
    void domainExceptionsMapToHttp() {
        when(service.tabSettings(9)).thenThrow(new NoSuchElementException("Вкладка 9 не создана"));
        when(service.connect(2)).thenThrow(new IllegalArgumentException("порт не выбран"));

        ResponseStatusException notFound = assertThrows(ResponseStatusException.class,
                () -> controller.settings(9));
        ResponseStatusException badRequest = assertThrows(ResponseStatusException.class,
                () -> controller.connect(2));

        assertEquals(HttpStatus.NOT_FOUND, notFound.getStatusCode());
        assertEquals(HttpStatus.BAD_REQUEST, badRequest.getStatusCode());
    }
}
