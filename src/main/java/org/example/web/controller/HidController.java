package org.example.web.controller;

import lombok.RequiredArgsConstructor;
import org.example.services.uiagnistic.HidLifecycleService;
import org.example.services.uiagnistic.HidMonitorService;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Web-аналог окон «HID-устройства» и «HID-монитор»: список/карточка устройства
 * и ручной обмен HEX-посылками. Логика — в {@link HidLifecycleService} и
 * {@link HidMonitorService}, контроллер только транслирует HTTP.
 */
@Profile({ "srv-offline", "srv-online" })
@RestController
@RequestMapping("/api/v1/hid")
@RequiredArgsConstructor
public class HidController {

    private final HidLifecycleService hidLifecycleService;
    private final HidMonitorService hidMonitorService;

    public record SendRequest(String hex, Boolean firstByteReportId, String reportId,
                              Boolean padToPacket, String timeout) {
    }

    /** Список устройств; vendor/product — HEX-фильтры (пусто = без фильтра). */
    @GetMapping("/devices")
    public HidLifecycleService.HidScanResult devices(
            @RequestParam(value = "vendor", required = false) String vendor,
            @RequestParam(value = "product", required = false) String product) {
        return hidLifecycleService.scan(vendor, product);
    }

    /** Карточка устройства по стабильному пути. */
    @GetMapping("/devices/info")
    public HidLifecycleService.HidDeviceInfo info(@RequestParam("path") String path) {
        return hidLifecycleService.info(path);
    }

    @GetMapping("/monitor")
    public HidMonitorService.MonitorState monitor() {
        return hidMonitorService.state();
    }

    @PostMapping("/monitor/open")
    public HidMonitorService.MonitorState openMonitor(@RequestParam("path") String path) {
        return hidMonitorService.open(path);
    }

    @PostMapping("/monitor/close")
    public HidMonitorService.MonitorState closeMonitor() {
        return hidMonitorService.close();
    }

    @PostMapping("/monitor/send")
    public Map<String, Object> send(@RequestBody SendRequest request) {
        String hex = request == null ? null : request.hex();
        boolean firstByteReportId = request == null || request.firstByteReportId() == null
                || request.firstByteReportId();
        String reportId = request == null || request.reportId() == null ? "01" : request.reportId();
        boolean padToPacket = request == null || request.padToPacket() == null
                || request.padToPacket();
        String timeout = request == null || request.timeout() == null ? "1000" : request.timeout();
        hidMonitorService.send(hex, firstByteReportId, reportId, padToPacket, timeout);
        return Map.of("ok", true);
    }

    @GetMapping("/monitor/lines")
    public HidMonitorService.Snapshot lines(
            @RequestParam(value = "since", defaultValue = "0") long since) {
        return hidMonitorService.snapshot(since);
    }

    @PostMapping("/monitor/clear")
    public Map<String, Object> clearMonitor() {
        hidMonitorService.clear();
        return Map.of("ok", true);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Map<String, String> handleBadRequest(IllegalArgumentException e) {
        return Map.of("error", e.getMessage() == null ? "Некорректный запрос" : e.getMessage());
    }

    @ExceptionHandler(IllegalStateException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public Map<String, String> handleConflict(IllegalStateException e) {
        return Map.of("error", e.getMessage() == null ? "Операция недоступна" : e.getMessage());
    }

    @ExceptionHandler(LinkageError.class)
    @ResponseStatus(HttpStatus.SERVICE_UNAVAILABLE)
    public Map<String, String> handleNativeFailure(LinkageError e) {
        return Map.of("error", e.getMessage() == null ? "Нативный стек недоступен" : e.getMessage());
    }
}
