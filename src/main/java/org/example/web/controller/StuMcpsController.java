package org.example.web.controller;

import lombok.RequiredArgsConstructor;
import org.example.web.service.StuMcpsWebService;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

/**
 * Веб-дубль панели эмулятора SPB_STU_MCPS: статус каналов, порт слушателя,
 * ручная команда протокола. Логика — в модели {@link McpsDeviceModel}
 * и {@link StuMcpsWebService}; контроллер только транслирует HTTP.
 * Запись (порт, команда) — роль ADMIN (SecurityConfig).
 */
@Profile({ "srv-offline", "srv-online" })
@RestController
@RequestMapping("/api/v1/stu-mcps")
@RequiredArgsConstructor
public class StuMcpsController {

    private final StuMcpsWebService service;

    @GetMapping("/status")
    public StuMcpsWebService.Status status() {
        return service.status();
    }

    public record PortRequest(String portName) {
    }

    @PostMapping("/port/open")
    public Map<String, Object> openPort(@RequestBody PortRequest request) {
        boolean opened = service.openPort(request.portName());
        if (!opened) {
            throw badRequest("Не удалось открыть порт " + request.portName());
        }
        return Map.of("opened", true, "portName", request.portName());
    }

    @PostMapping("/port/close")
    public Map<String, Object> closePort() {
        service.closePort();
        return Map.of("opened", false);
    }

    public record CommandRequest(String command) {
    }

    /** Ручная команда протокола: работает и без открытого порта (ответ модели). */
    @PostMapping("/command")
    public Map<String, String> command(@RequestBody CommandRequest request) {
        if (request.command() == null || request.command().isBlank()) {
            throw badRequest("Команда пустая");
        }
        return service.manualCommand(request.command());
    }

    @ExceptionHandler(ResponseStatusException.class)
    public Map<String, String> handleBadRequest(ResponseStatusException e) {
        return Map.of("error", e.getReason() == null ? "Некорректный запрос" : e.getReason());
    }

    private static ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
