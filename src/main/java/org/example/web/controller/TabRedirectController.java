package org.example.web.controller;

import lombok.RequiredArgsConstructor;
import org.example.services.uiagnistic.TabRedirectService;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Web-аналог окна «Переадресация вкладок»: связки «идентификатор устройства ↔
 * вкладка». Логика — в {@link TabRedirectService}, контроллер только транслирует
 * HTTP и возвращает свежий снимок состояния после изменений.
 *
 * <p>Все изменяющие операции доступны только администратору (см.
 * {@code SecurityConfig}).</p>
 */
@Profile({ "srv-offline", "srv-online" })
@RestController
@RequestMapping("/api/v1/tabRedirect")
@RequiredArgsConstructor
public class TabRedirectController {

    private final TabRedirectService tabRedirectService;

    public record AddRequest(String ident, Integer clientId) {
    }

    public record RemoveRequest(Integer clientId) {
    }

    @GetMapping
    public TabRedirectService.Snapshot snapshot() {
        return tabRedirectService.snapshot();
    }

    @PostMapping
    public TabRedirectService.Snapshot add(@RequestBody AddRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("Некорректный запрос");
        }
        tabRedirectService.addPair(request.ident(), request.clientId());
        return tabRedirectService.snapshot();
    }

    @PostMapping("/remove")
    public TabRedirectService.Snapshot remove(@RequestBody RemoveRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("Некорректный запрос");
        }
        tabRedirectService.removePair(request.clientId());
        return tabRedirectService.snapshot();
    }

    @PostMapping("/clear")
    public TabRedirectService.Snapshot clear() {
        return tabRedirectService.clear();
    }

    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public java.util.Map<String, String> handleBadRequest(IllegalArgumentException e) {
        return java.util.Map.of("error",
                e.getMessage() == null ? "Некорректный запрос" : e.getMessage());
    }

    @ExceptionHandler(IllegalStateException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public java.util.Map<String, String> handleConflict(IllegalStateException e) {
        return java.util.Map.of("error",
                e.getMessage() == null ? "Операция недоступна" : e.getMessage());
    }
}
