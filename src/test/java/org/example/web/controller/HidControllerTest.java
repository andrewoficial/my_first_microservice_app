package org.example.web.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyBoolean;
import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;

import org.example.services.uiagnistic.HidLifecycleService;
import org.example.services.uiagnistic.HidMonitorService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class HidControllerTest {

    private HidLifecycleService lifecycle;
    private HidMonitorService monitor;
    private HidController controller;

    @BeforeEach
    void setUp() {
        lifecycle = mock(HidLifecycleService.class);
        monitor = mock(HidMonitorService.class);
        controller = new HidController(lifecycle, monitor);
    }

    @Test
    @DisplayName("devices: делегирует фильтры в сервис")
    void devicesDelegates() {
        HidLifecycleService.HidScanResult result =
                new HidLifecycleService.HidScanResult(0, List.of());
        when(lifecycle.scan("1234", "5754")).thenReturn(result);

        assertSame(result, controller.devices("1234", "5754"));
    }

    @Test
    @DisplayName("info: делегирует путь в сервис")
    void infoDelegates() {
        HidLifecycleService.HidDeviceInfo info = new HidLifecycleService.HidDeviceInfo(
                "p", "HID", "Неизвестный HID", 0x1234, 0x5754,
                "m", "prod", "sn", 1, 2, 3, 4, false, null);
        when(lifecycle.info("p")).thenReturn(info);

        assertSame(info, controller.info("p"));
    }

    @Test
    @DisplayName("monitor: отдаёт состояние сессии")
    void monitorState() {
        HidMonitorService.MonitorState state = new HidMonitorService.MonitorState(
                false, false, "", "", null, "");
        when(monitor.state()).thenReturn(state);

        assertSame(state, controller.monitor());
    }

    @Test
    @DisplayName("monitor/open: открывает устройство по пути")
    void openMonitor() {
        HidMonitorService.MonitorState state = new HidMonitorService.MonitorState(
                true, false, "p", "1234:5754", null, "");
        when(monitor.open("p")).thenReturn(state);

        assertSame(state, controller.openMonitor("p"));
        verify(monitor).open("p");
    }

    @Test
    @DisplayName("monitor/close: закрывает сессию")
    void closeMonitor() {
        HidMonitorService.MonitorState state = new HidMonitorService.MonitorState(
                false, false, "", "", null, "");
        when(monitor.close()).thenReturn(state);

        assertSame(state, controller.closeMonitor());
    }

    @Test
    @DisplayName("monitor/send: подставляет значения по умолчанию")
    void sendDefaults() {
        Map<String, Object> result = controller.send(
                new HidController.SendRequest("01 02", null, null, null, null));

        assertEquals(true, result.get("ok"));
        verify(monitor).send("01 02", true, "01", true, "1000");
    }

    @Test
    @DisplayName("monitor/send: передаёт явные опции")
    void sendExplicit() {
        controller.send(new HidController.SendRequest("AA", false, "05", false, "250"));

        verify(monitor).send("AA", false, "05", false, "250");
    }

    @Test
    @DisplayName("monitor/send: ошибка валидации уходит как 400")
    void sendValidation() {
        doThrow(new IllegalArgumentException("Плохой HEX"))
                .when(monitor).send(any(), anyBoolean(), anyString(), anyBoolean(), anyString());

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> controller.send(new HidController.SendRequest("zz", true, "00", true, "100")));

        Map<String, String> body = controller.handleBadRequest(error);
        assertEquals("Плохой HEX", body.get("error"));
    }

    @Test
    @DisplayName("monitor/open: занятая сессия уходит как 409")
    void openConflict() {
        when(monitor.open("p")).thenThrow(new IllegalStateException("Дождитесь завершения обмена"));

        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> controller.openMonitor("p"));

        assertEquals("Дождитесь завершения обмена", controller.handleConflict(error).get("error"));
    }

    @Test
    @DisplayName("monitor/lines: пробрасывает since")
    void linesPassSince() {
        HidMonitorService.Snapshot snapshot = new HidMonitorService.Snapshot(
                new HidMonitorService.MonitorState(false, false, "", "", null, ""), 9, List.of());
        when(monitor.snapshot(4)).thenReturn(snapshot);

        assertSame(snapshot, controller.lines(4));
    }

    @Test
    @DisplayName("monitor/clear: очищает журнал")
    void clearMonitor() {
        assertEquals(true, controller.clearMonitor().get("ok"));
        verify(monitor).clear();
    }

    @Test
    @DisplayName("нативное ядро HID недоступно → 503")
    void nativeFailureHandler() {
        Map<String, String> body = controller.handleNativeFailure(
                new UnsatisfiedLinkError("hidapi.dll missing"));

        assertEquals("hidapi.dll missing", body.get("error"));
    }
}
