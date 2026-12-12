package org.example.web.controller;

import java.util.List;
import java.util.Map;

import lombok.RequiredArgsConstructor;
import org.example.services.uiagnistic.BleLifecycleService;
import org.example.services.uiagnistic.BleTerminalService;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Web-аналог окна «BLE-устройства»: адаптер, скан/список и ручной NUS-терминал.
 * Логика — в {@link BleLifecycleService} и {@link BleTerminalService}, контроллер
 * только транслирует HTTP. Приём терминала отдаётся поллингом
 * {@code /terminal?since=seq}, чтобы не вводить отдельный канал событий.
 */
@Profile({ "srv-offline", "srv-online" })
@RestController
@RequestMapping("/api/v1/ble")
@RequiredArgsConstructor
public class BleController {

    private static final int SCAN_TIMEOUT_MS = 6_000;

    private final BleLifecycleService bleLifecycleService;
    private final BleTerminalService bleTerminalService;

    public record BleDevicesResponse(boolean scanning, String version, int count,
                                     List<BleLifecycleService.BleDeviceRow> devices) {
    }

    public record BleStatusResponse(BleLifecycleService.AdapterStatus adapter, boolean scanning,
                                    String version, int deviceCount,
                                    BleTerminalService.BleTerminalState terminal) {
    }

    public record SendRequest(String text, boolean appendCr) {
    }

    @GetMapping("/status")
    public BleStatusResponse status(
            @RequestParam(value = "refresh", defaultValue = "false") boolean refresh) {
        return new BleStatusResponse(
                refresh ? safeAdapterStatus(true) : safeAdapterStatus(false),
                bleLifecycleService.isScanning(),
                safeVersion(),
                bleLifecycleService.scanResults().size(),
                bleTerminalService.state());
    }

    @GetMapping("/devices")
    public BleDevicesResponse devices() {
        List<BleLifecycleService.BleDeviceRow> devices = bleLifecycleService.scanResults();
        return new BleDevicesResponse(
                bleLifecycleService.isScanning(),
                safeVersion(),
                devices.size(),
                devices);
    }

    @PostMapping("/scan/start")
    public Map<String, Object> startScan() {
        try {
            bleLifecycleService.startScan(SCAN_TIMEOUT_MS, () -> { });
            return Map.of("ok", true);
        }
        catch (RuntimeException | LinkageError e) {
            return Map.of("ok", false, "error", message(e));
        }
    }

    @PostMapping("/scan/stop")
    public Map<String, Object> stopScan() {
        bleLifecycleService.stopScan();
        return Map.of("ok", true);
    }

    @PostMapping("/connect")
    public Map<String, Object> connect(@RequestParam("address") String address) {
        try {
            bleTerminalService.connect(address);
            return Map.of("ok", true);
        }
        catch (IllegalArgumentException | IllegalStateException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, message(e));
        }
        catch (LinkageError e) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, message(e));
        }
    }

    @PostMapping("/disconnect")
    public Map<String, Object> disconnect() {
        bleTerminalService.disconnect();
        return Map.of("ok", true);
    }

    @PostMapping("/send")
    public Map<String, Object> send(@RequestBody SendRequest request) {
        try {
            bleTerminalService.send(
                    request == null ? null : request.text(),
                    request != null && request.appendCr());
            return Map.of("ok", true);
        }
        catch (IllegalStateException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, message(e));
        }
    }

    @GetMapping("/terminal")
    public BleTerminalService.BleTerminalSnapshot terminal(
            @RequestParam(value = "since", defaultValue = "0") long since) {
        return bleTerminalService.snapshot(since);
    }

    @PostMapping("/terminal/clear")
    public Map<String, Object> clear() {
        bleTerminalService.clear();
        return Map.of("ok", true);
    }

    private BleLifecycleService.AdapterStatus safeAdapterStatus(boolean force) {
        try {
            return force
                    ? bleLifecycleService.refreshAdapterStatus()
                    : bleLifecycleService.getAdapterStatus();
        }
        catch (RuntimeException | LinkageError e) {
            return new BleLifecycleService.AdapterStatus("недоступно", message(e), false);
        }
    }

    private String safeVersion() {
        try {
            return bleLifecycleService.version();
        }
        catch (RuntimeException | LinkageError e) {
            return "недоступно: " + message(e);
        }
    }

    private static String message(Throwable e) {
        String text = e.getMessage();
        return text == null || text.isBlank() ? e.getClass().getSimpleName() : text;
    }
}
