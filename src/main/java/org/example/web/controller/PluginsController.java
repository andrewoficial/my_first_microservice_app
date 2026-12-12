package org.example.web.controller;

import java.io.IOException;
import java.util.Map;

import lombok.RequiredArgsConstructor;
import org.example.web.service.PluginsWebService;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

/**
 * Web-аналог окна «Плагины»: список jar из папки plugins, состояние и
 * включение/отключение (сохраняется в config/plugins.properties,
 * применяется после перезапуска). Запись — роль ADMIN (SecurityConfig).
 */
@Profile({ "srv-offline", "srv-online" })
@RestController
@RequestMapping("/api/v1/plugins")
@RequiredArgsConstructor
public class PluginsController {

    private final PluginsWebService pluginsWebService;

    @GetMapping
    public PluginsWebService.PluginsView view() {
        return pluginsWebService.view();
    }

    public record StateRequest(String cardId, boolean enabled) {
    }

    @PostMapping("/state")
    public Map<String, Object> setState(@RequestBody StateRequest request) {
        pluginsWebService.setEnabled(request.cardId(), request.enabled());
        return Map.of("saved", true);
    }

    /**
     * Загрузка jar-плагина в папку plugins. Переменная была добавлена в
     * application.properties (spring.servlet.multipart.*): плагины бывают
     * заметно больше дефолтного лимита 1 МБ.
     */
    @PostMapping("/upload")
    public Map<String, Object> upload(@RequestParam("file") MultipartFile file) throws IOException {
        if (file == null || file.isEmpty()) {
            throw badRequest("Файл не выбран");
        }
        String saved;
        try {
            saved = pluginsWebService.upload(file.getInputStream(), file.getOriginalFilename());
        }
        catch (IllegalArgumentException | IllegalStateException e) {
            throw badRequest(e.getMessage());
        }
        return Map.of("saved", true, "fileName", saved);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public Map<String, String> handleBadRequest(IllegalArgumentException e) {
        return Map.of("error", e.getMessage());
    }

    private static ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
