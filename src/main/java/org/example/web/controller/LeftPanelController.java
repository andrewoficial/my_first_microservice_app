package org.example.web.controller;

import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import lombok.RequiredArgsConstructor;
import org.example.services.LeftPanelService;
import org.example.services.uiagnistic.SerialLifecycleService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Web-аналог левой панели Swing. Контроллер только транслирует HTTP;
 * весь сценарий вкладок/настроек/соединений живёт в {@link LeftPanelService}.
 */
@org.springframework.context.annotation.Profile({ "srv-offline", "srv-online" })
@RestController
@RequestMapping("/api/v1/leftpanel")
@RequiredArgsConstructor
public class LeftPanelController {

    private final LeftPanelService leftPanelService;

    /** Список протоколов: index совпадает с protocolIndex при открытии порта. */
    @GetMapping("/protocols")
    public List<LeftPanelService.ProtocolOption> protocols() {
        return leftPanelService.protocols();
    }

    /** Список COM-портов в порядке combo-индексов. */
    @GetMapping("/ports")
    public List<SerialLifecycleService.PortInfo> ports() {
        return leftPanelService.ports();
    }

    /** Список скоростей в порядке индексов (BaudRatesList). */
    @GetMapping("/baudrates")
    public List<Integer> baudRates() {
        return leftPanelService.baudRates();
    }

    /** Текущие вкладки с настройками соединения и признаком занятого порта. */
    @GetMapping("/tabs")
    public List<LeftPanelService.TabSettings> tabs() {
        return leftPanelService.tabs();
    }

    /** Настройки одной вкладки — для окна настроек. */
    @GetMapping("/tabs/{tabNumber}/settings")
    public LeftPanelService.TabSettings settings(@PathVariable int tabNumber) {
        return webCall(() -> leftPanelService.tabSettings(tabNumber));
    }

    /** Создаёт вкладку (если ещё не создана) и возвращает её clientId. */
    @PostMapping("/tabs")
    public LeftPanelService.TabCreated addTab(@RequestParam int tabNumber) {
        return webCall(() -> leftPanelService.addTab(tabNumber));
    }

    /** Закрывает порт (если открыт) и удаляет вкладку. */
    @DeleteMapping("/tabs/{tabNumber}")
    public Map<String, Object> removeTab(@PathVariable int tabNumber) {
        return webCall(() -> Map.of("removed", leftPanelService.removeTab(tabNumber)));
    }

    /** Настройки соединения вкладки; применяются только переданные поля. */
    @PostMapping("/tabs/{tabNumber}/settings")
    public LeftPanelService.TabSettings updateSettings(
            @PathVariable int tabNumber,
            @RequestBody LeftPanelService.ConnectionSettingsUpdate settings) {
        return webCall(() -> leftPanelService.updateSettings(tabNumber, settings));
    }

    /** Открывает COM-порт с сохранёнными настройками вкладки. */
    @PostMapping("/tabs/{tabNumber}/connect")
    public SerialLifecycleService.PortOpenResult connect(@PathVariable int tabNumber) {
        return webCall(() -> leftPanelService.connect(tabNumber));
    }

    /** Закрывает COM-порт вкладки. */
    @PostMapping("/tabs/{tabNumber}/disconnect")
    public Map<String, Object> disconnect(@PathVariable int tabNumber) {
        return webCall(() -> Map.of("message", leftPanelService.disconnect(tabNumber)));
    }

    private <T> T webCall(java.util.function.Supplier<T> action) {
        try {
            return action.get();
        } catch (NoSuchElementException e) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, e.getMessage());
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
    }
}
