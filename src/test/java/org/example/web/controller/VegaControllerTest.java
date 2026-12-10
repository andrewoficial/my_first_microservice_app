package org.example.web.controller;

import org.example.services.uiagnistic.VegaConsoleService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class VegaControllerTest {

    private VegaConsoleService service;
    private VegaController controller;
    private VegaConsoleService.Snapshot snapshot;

    @BeforeEach
    void setUp() {
        service = mock(VegaConsoleService.class);
        controller = new VegaController(service);
        snapshot = new VegaConsoleService.Snapshot(
                false, "ws://host", "root", false, true,
                List.of(), List.of(), 0, List.of(), "", 0);
    }

    @Test
    @DisplayName("snapshot передаёт since в сервис")
    void snapshotDelegates() {
        when(service.snapshot(4)).thenReturn(snapshot);
        assertSame(snapshot, controller.snapshot(4));
    }

    @Test
    @DisplayName("connect/reopen/close отдают текст сервиса")
    void lifecycleMessages() {
        when(service.connect()).thenReturn("up");
        when(service.reopen()).thenReturn("re");
        when(service.close()).thenReturn("down");
        assertEquals("up", controller.connect().get("message"));
        assertEquals("re", controller.reopen().get("message"));
        assertEquals("down", controller.close().get("message"));
    }

    @Test
    @DisplayName("login сохраняет параметры и возвращает снимок")
    void loginDelegates() {
        when(service.snapshot(0)).thenReturn(snapshot);
        assertSame(snapshot, controller.login(new VegaController.LoginRequest("ws://h", "u", "p")));
        verify(service).login("ws://h", "u", "p");
    }

    @Test
    @DisplayName("login и delete с пустым телом — 400 через IllegalArgumentException")
    void rejectsNullBody() {
        assertThrows(IllegalArgumentException.class, () -> controller.login(null));
        assertThrows(IllegalArgumentException.class, () -> controller.deleteDevices(null));
        assertThrows(IllegalArgumentException.class, () -> controller.log(null));
        assertThrows(IllegalArgumentException.class, () -> controller.log(new VegaController.LogRequest(null)));
    }

    @Test
    @DisplayName("добавление и удаление устройств делегируются сервису")
    void devicesDelegates() {
        when(service.snapshot(0)).thenReturn(snapshot);
        VegaConsoleService.NewDevice device = new VegaConsoleService.NewDevice(
                "eui", "name", "Группа 1", "OTAA", "a", "k", "", "", "");
        assertSame(snapshot, controller.addDevice(device));
        verify(service).addDevice(device);

        assertSame(snapshot, controller.deleteDevices(new VegaController.DeleteRequest(List.of("eui"))));
        verify(service).deleteDevices(List.of("eui"));
    }

    @Test
    @DisplayName("refresh и флаг лога делегируются сервису")
    void refreshAndLog() {
        when(service.snapshot(0)).thenReturn(snapshot);
        assertSame(snapshot, controller.refresh());
        verify(service).refresh();
        assertSame(snapshot, controller.log(new VegaController.LogRequest(false)));
        verify(service).setNeedLog(false);
    }
}
