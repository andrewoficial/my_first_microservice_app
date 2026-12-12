package org.example.web.controller;

import java.util.List;
import java.util.Map;

import ch.qos.logback.classic.Level;
import lombok.RequiredArgsConstructor;
import org.example.services.LauncherUpdateCheckService;
import org.example.services.SettingsService;
import org.example.services.UpdateCheckService;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Web-аналог окна настроек Swing. Контроллер только транслирует HTTP;
 * все сценарии и правила — в {@link SettingsService}. Токены репозиториев
 * обновлений наружу не отдаются: раздел updates — read-only (просмотр и
 * проверка наличия), сохранение токенов из веба запрещено.
 */
@Profile({ "srv-offline", "srv-online" })
@RestController
@RequestMapping("/api/v1/settings")
@RequiredArgsConstructor
public class SettingsController {

    private final SettingsService settingsService;
    private final UpdateCheckService updateCheckService;
    private final LauncherUpdateCheckService launcherUpdateCheckService;

    /** Все секции одним снимком — для первичной отрисовки страницы. */
    @GetMapping
    public Map<String, Object> all() {
        return Map.ofEntries(
                Map.entry("server", settingsService.loadServerSettings()),
                Map.entry("polling", settingsService.loadPollingSettings()),
                Map.entry("connections", connections()),
                Map.entry("appearance", appearance()),
                Map.entry("log", settingsService.loadLogSettings()),
                Map.entry("logLevel", settingsService.loadLogLevel().toString()),
                Map.entry("updates", updatesView())
        );
    }

    @PostMapping("/server")
    public SettingsService.ServerSettings saveServer(
            @RequestBody SettingsService.ServerSettings settings) {
        return settingsService.saveServerSettings(settings);
    }

    @PostMapping("/polling")
    public SettingsService.PollingSettings savePolling(
            @RequestBody PollingRequest request) {
        try {
            return settingsService.savePollingSettings(request.syncEnabled(),
                    request.allowedDeltaMs(), request.windowMs());
        }
        catch (IllegalArgumentException e) {
            throw badRequest(e.getMessage());
        }
    }

    @PostMapping("/log")
    public void saveLog(@RequestBody SettingsService.LogSettings settings) {
        settingsService.saveLogSettings(settings);
    }

    @PostMapping("/appearance")
    public Map<String, Object> saveAppearance(@RequestBody AppearanceRequest request) {
        settingsService.saveThemeKey(request.themeKey());
        return appearance();
    }

    @PostMapping("/connections")
    public Map<String, Object> saveConnections(@RequestBody ConnectionsRequest request) {
        settingsService.saveShowAllHidDevices(request.showAllHidDevices());
        settingsService.saveHidStackEnabled(request.hidStackEnabled());
        settingsService.saveBleStackEnabled(request.bleStackEnabled());
        settingsService.saveBleScanOnStartup(request.bleScanOnStartup());
        return connections();
    }

    @PostMapping("/loglevel")
    public Map<String, Object> saveLogLevel(@RequestBody LogLevelRequest request) {
        Level level;
        try {
            level = Level.valueOf(request.level());
        }
        catch (IllegalArgumentException e) {
            throw badRequest("Неизвестный уровень логирования: " + request.level());
        }
        settingsService.applyLogLevel(level);
        return Map.of("logLevel", settingsService.loadLogLevel().toString());
    }

    /** Просмотр раздела обновлений (программа и лаунчер): без токенов, запись из веба запрещена. */
    @GetMapping("/updates")
    public Map<String, Object> updatesView() {
        return Map.of(
                "currentVersion", settingsService.currentVersion(),
                "latestVersion", nullSafe(updateCheckService.getLatestVersion()),
                "hasUpdate", updateCheckService.hasUpdate(),
                "pending", updateCheckService.isPending(),
                "launcherLatest", nullSafe(launcherUpdateCheckService.getLatestVersion()),
                "launcherHasUpdate", launcherUpdateCheckService.hasUpdate(),
                "launcherPending", launcherUpdateCheckService.isPending()
        );
    }

    /** Проверка наличия обновлений (программа и лаунчер). Самообновление из веба не выполняется. */
    @PostMapping("/updates/check")
    public Map<String, Object> checkUpdates() {
        updateCheckService.refreshAsync();
        launcherUpdateCheckService.refreshAsync();
        return Map.of(
                "started", true,
                "pending", updateCheckService.isPending() || launcherUpdateCheckService.isPending(),
                "hasUpdate", updateCheckService.hasUpdate() || launcherUpdateCheckService.hasUpdate(),
                "latestVersion", nullSafe(updateCheckService.getLatestVersion()),
                "launcherLatest", nullSafe(launcherUpdateCheckService.getLatestVersion()),
                "launcherHasUpdate", launcherUpdateCheckService.hasUpdate()
        );
    }

    private Map<String, Object> connections() {
        return Map.of(
                "showAllHidDevices", settingsService.isShowAllHidDevices(),
                "hidStackEnabled", settingsService.isHidStackEnabled(),
                "bleStackEnabled", settingsService.isBleStackEnabled(),
                "bleScanOnStartup", settingsService.isBleScanOnStartup(),
                "bleState", settingsService.bleState(),
                "hidState", settingsService.hidState()
        );
    }

    /** Список тем + текущий выбор — для выпадающего списка как в Swing. */
    private Map<String, Object> appearance() {
        List<Map<String, String>> themes = settingsService.themeOptions().stream()
                .map(theme -> Map.of("key", theme.getKey(), "title", theme.getDisplayName()))
                .toList();
        return Map.of("themeKey", settingsService.loadThemeKey(), "themes", themes);
    }

    private static String nullSafe(String value) {
        return value == null ? "" : value;
    }

    private static ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    @ExceptionHandler(ResponseStatusException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Map<String, String> handleBadRequest(ResponseStatusException e) {
        return Map.of("error", e.getReason() == null ? "Некорректный запрос" : e.getReason());
    }

    // Формы запросов (строки для чисел — чтобы текст из <input> валидировался сервисом)

    public record PollingRequest(boolean syncEnabled, String allowedDeltaMs, String windowMs) {
    }

    public record AppearanceRequest(String themeKey) {
    }

    public record ConnectionsRequest(boolean showAllHidDevices, boolean hidStackEnabled,
                                     boolean bleStackEnabled, boolean bleScanOnStartup) {
    }

    public record LogLevelRequest(String level) {
    }
}
