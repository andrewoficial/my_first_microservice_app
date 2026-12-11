package org.example.web.controller;

import lombok.RequiredArgsConstructor;
import org.example.services.uiagnistic.ConnectionCardsService;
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
import java.util.NoSuchElementException;

/**
 * Карточки HID / WebSocket / BLE для страницы {@code /terminal} — веб-дубль
 * CardLayout главного окна Swing. Логика — в {@link ConnectionCardsService}.
 */
@Profile({ "srv-offline", "srv-online" })
@RestController
@RequestMapping("/api/v1/connectionCards")
@RequiredArgsConstructor
public class ConnectionCardsController {

    private final ConnectionCardsService service;

    public record HidSelectRequest(String path) {
    }

    public record BleOpenRequest(String address, Integer protocolIndex) {
    }

    public record WsSaveRequest(String host, String port, String login, String password) {
    }

    @GetMapping("/hid")
    public ConnectionCardsService.HidCard hid(
            @RequestParam(value = "knownOnly", defaultValue = "true") boolean knownOnly,
            @RequestParam(value = "mask", defaultValue = "ALL") String mask) {
        return service.hidCard(knownOnly, mask);
    }

    @PostMapping("/hid/select")
    public ConnectionCardsService.HidCard selectHid(@RequestBody HidSelectRequest request) {
        return service.selectHidDevice(request == null ? null : request.path());
    }

    @GetMapping("/ble")
    public ConnectionCardsService.BleCard ble(
            @RequestParam("tab") int tabNumber,
            @RequestParam(value = "since", defaultValue = "0") long since) {
        return service.bleCard(tabNumber, since);
    }

    @PostMapping("/ble/scan")
    public Map<String, Object> scanBle(@RequestParam(value = "timeoutMs", defaultValue = "6000")
                                       int timeoutMs) {
        service.bleScan(timeoutMs);
        return Map.of("ok", true);
    }

    @PostMapping("/ble/open")
    public ConnectionCardsService.BleCard openBle(@RequestParam("tab") int tabNumber,
                                                  @RequestBody BleOpenRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("Некорректный запрос");
        }
        int protocolIndex = request.protocolIndex() == null ? 0 : request.protocolIndex();
        return service.bleOpen(tabNumber, request.address(), protocolIndex);
    }

    @PostMapping("/ble/close")
    public ConnectionCardsService.BleCard closeBle(@RequestParam("tab") int tabNumber) {
        return service.bleClose(tabNumber);
    }

    @GetMapping("/ws")
    public ConnectionCardsService.WsCard ws() {
        return service.wsCard();
    }

    @PostMapping("/ws")
    public ConnectionCardsService.WsCard saveWs(@RequestBody WsSaveRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("Некорректный запрос");
        }
        return service.saveWs(request.host(), request.port(), request.login(), request.password());
    }

    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Map<String, String> handleBadRequest(IllegalArgumentException e) {
        return Map.of("error", e.getMessage() == null ? "Некорректный запрос" : e.getMessage());
    }

    @ExceptionHandler(NoSuchElementException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public Map<String, String> handleNotFound(NoSuchElementException e) {
        return Map.of("error", e.getMessage() == null ? "Не найдено" : e.getMessage());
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
