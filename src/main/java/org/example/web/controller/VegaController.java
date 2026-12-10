package org.example.web.controller;

import lombok.RequiredArgsConstructor;
import org.example.services.uiagnistic.VegaConsoleService;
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

import java.util.List;
import java.util.Map;

/**
 * Web-аналог окна «WebSocket (Vega)». Логика — в {@link VegaConsoleService},
 * контроллер только транслирует HTTP. Запись закрыта ролью ADMIN в SecurityConfig.
 */
@Profile({ "srv-offline", "srv-online" })
@RestController
@RequestMapping("/api/v1/vega")
@RequiredArgsConstructor
public class VegaController {

    private final VegaConsoleService vegaConsoleService;

    public record LoginRequest(String address, String login, String password) {
    }

    public record DeleteRequest(List<String> devEuis) {
    }

    public record LogRequest(Boolean needLog) {
    }

    @GetMapping("/snapshot")
    public VegaConsoleService.Snapshot snapshot(
            @RequestParam(value = "since", defaultValue = "0") long since) {
        return vegaConsoleService.snapshot(since);
    }

    @PostMapping("/connect")
    public Map<String, String> connect() {
        return Map.of("message", vegaConsoleService.connect());
    }

    @PostMapping("/reopen")
    public Map<String, String> reopen() {
        return Map.of("message", vegaConsoleService.reopen());
    }

    @PostMapping("/close")
    public Map<String, String> close() {
        return Map.of("message", vegaConsoleService.close());
    }

    @PostMapping("/login")
    public VegaConsoleService.Snapshot login(@RequestBody LoginRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("Некорректный запрос");
        }
        vegaConsoleService.login(request.address(), request.login(), request.password());
        return vegaConsoleService.snapshot(0);
    }

    @PostMapping("/refresh")
    public VegaConsoleService.Snapshot refresh() {
        vegaConsoleService.refresh();
        return vegaConsoleService.snapshot(0);
    }

    @PostMapping("/devices")
    public VegaConsoleService.Snapshot addDevice(@RequestBody VegaConsoleService.NewDevice device) {
        vegaConsoleService.addDevice(device);
        return vegaConsoleService.snapshot(0);
    }

    @PostMapping("/devices/delete")
    public VegaConsoleService.Snapshot deleteDevices(@RequestBody DeleteRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("Некорректный запрос");
        }
        vegaConsoleService.deleteDevices(request.devEuis());
        return vegaConsoleService.snapshot(0);
    }

    @PostMapping("/log")
    public VegaConsoleService.Snapshot log(@RequestBody LogRequest request) {
        if (request == null || request.needLog() == null) {
            throw new IllegalArgumentException("Некорректный запрос");
        }
        vegaConsoleService.setNeedLog(request.needLog());
        return vegaConsoleService.snapshot(0);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Map<String, String> handleBadRequest(IllegalArgumentException e) {
        return Map.of("error", e.getMessage() == null ? "Некорректный запрос" : e.getMessage());
    }
}
