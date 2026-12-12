package org.example.web.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;

import java.util.List;
import java.util.Map;

import org.example.services.uiagnistic.BleLifecycleService;
import org.example.services.uiagnistic.BleTerminalService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

class BleControllerTest {

    private BleLifecycleService lifecycle;
    private BleTerminalService terminal;
    private BleController controller;

    @BeforeEach
    void setUp() {
        lifecycle = mock(BleLifecycleService.class);
        terminal = mock(BleTerminalService.class);
        controller = new BleController(lifecycle, terminal);
    }

    @Test
    @DisplayName("status: собирает адаптер, скан и состояние терминала")
    void statusAssemblesState() {
        BleLifecycleService.AdapterStatus adapter =
                new BleLifecycleService.AdapterStatus("hci0 [ON]", "blecore", true);
        BleTerminalService.BleTerminalState terminalState =
                new BleTerminalService.BleTerminalState(false, false, "", "", null);
        when(lifecycle.getAdapterStatus()).thenReturn(adapter);
        when(lifecycle.isScanning()).thenReturn(true);
        when(lifecycle.version()).thenReturn("blecore 0.4.0");
        when(lifecycle.scanResults()).thenReturn(List.of());
        when(terminal.state()).thenReturn(terminalState);

        BleController.BleStatusResponse response = controller.status(false);

        assertEquals(adapter, response.adapter());
        assertTrue(response.scanning());
        assertEquals("blecore 0.4.0", response.version());
        assertEquals(terminalState, response.terminal());
    }

    @Test
    @DisplayName("status: падение нативного стека не рвёт HTTP")
    void statusSurvivesNativeFailure() {
        when(lifecycle.getAdapterStatus()).thenThrow(new UnsatisfiedLinkError("no dll"));
        when(lifecycle.version()).thenThrow(new UnsatisfiedLinkError("no dll"));
        when(lifecycle.scanResults()).thenReturn(List.of());
        when(terminal.state()).thenReturn(
                new BleTerminalService.BleTerminalState(false, false, "", "", null));

        BleController.BleStatusResponse response = controller.status(false);

        assertFalse(response.adapter().available());
        assertEquals("no dll", response.adapter().tooltip());
        assertTrue(response.version().startsWith("недоступно"));
    }

    @Test
    @DisplayName("devices: отдаёт строки таблицы и счётчик")
    void devicesReturnsRows() {
        BleLifecycleService.BleDeviceRow row =
                new BleLifecycleService.BleDeviceRow("id", "AA:BB", "Sensor", -40, true, "connectable");
        when(lifecycle.scanResults()).thenReturn(List.of(row));
        when(lifecycle.version()).thenReturn("blecore");

        BleController.BleDevicesResponse response = controller.devices();

        assertEquals(1, response.count());
        assertEquals(row, response.devices().get(0));
    }

    @Test
    @DisplayName("scan/start: ошибка стека возвращается как ok=false")
    void startScanReportsFailure() {
        doThrow(new UnsatisfiedLinkError("no dll"))
                .when(lifecycle).startScan(anyInt(), any());

        Map<String, Object> result = controller.startScan();

        assertEquals(false, result.get("ok"));
        assertEquals("no dll", result.get("error"));
    }

    @Test
    @DisplayName("connect: неверный адрес → 400")
    void connectBadAddress() {
        doThrow(new IllegalArgumentException("Не указан адрес BLE-устройства"))
                .when(terminal).connect(anyString());

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> controller.connect(""));

        assertEquals(400, error.getStatusCode().value());
    }

    @Test
    @DisplayName("connect: сломанное нативное ядро → 503")
    void connectNativeFailure() {
        doThrow(new UnsatisfiedLinkError("blecore.dll missing"))
                .when(terminal).connect(anyString());

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> controller.connect("AA:BB"));

        assertEquals(503, error.getStatusCode().value());
    }

    @Test
    @DisplayName("send: нет соединения → 409")
    void sendWithoutConnection() {
        doThrow(new IllegalStateException("Нет активного BLE-соединения"))
                .when(terminal).send(eq("AT"), eq(true));

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> controller.send(new BleController.SendRequest("AT", true)));

        assertEquals(409, error.getStatusCode().value());
    }

    @Test
    @DisplayName("terminal: пробрасывает since в сервис")
    void terminalPassesSince() {
        BleTerminalService.BleTerminalSnapshot snapshot = new BleTerminalService.BleTerminalSnapshot(
                new BleTerminalService.BleTerminalState(false, false, "", "", null), 7, List.of());
        when(terminal.snapshot(5)).thenReturn(snapshot);

        assertSame(snapshot, controller.terminal(5));
        verify(terminal).snapshot(5);
    }
}
