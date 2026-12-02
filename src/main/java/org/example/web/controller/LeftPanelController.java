package org.example.web.controller;

import org.example.protocols.BuiltInProtocolFactory;
import org.example.services.ConnectionSettingsService;
import org.example.services.PortLifecycleService;
import org.example.services.TabService;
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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Web-аналог левой панели Swing: список протоколов и COM-портов, создание вкладок,
 * настройка соединения, подключение/отключение, отправка команд (последняя —
 * через существующий {@code /api/v1/apps/state/send}).
 *
 * Потребляет только сервисные слои (TabService/ConnectionSettingsService/
 * PortLifecycleService) — ArchUnit гарантирует отсутствие зависимостей от Swing.
 */
@org.springframework.context.annotation.Profile({ "srv-offline", "srv-online" })
@RestController
@RequestMapping("/api/v1/leftpanel")
@lombok.RequiredArgsConstructor
public class LeftPanelController {

    private final TabService tabService;
    private final ConnectionSettingsService connectionSettingsService;
    private final PortLifecycleService portLifecycleService;

    /** Список протоколов: index совпадает с protocolIndex при открытии порта. */
    @GetMapping("/protocols")
    public List<Map<String, Object>> protocols() {
        List<Map<String, Object>> result = new ArrayList<>();
        var entries = BuiltInProtocolFactory.entries();
        for (int i = 0; i < entries.size(); i++) {
            Map<String, Object> item = new HashMap<>();
            item.put("index", i);
            item.put("id", entries.get(i).id());
            item.put("title", entries.get(i).title());
            result.add(item);
        }
        return result;
    }

    /** Список COM-портов в порядке combo-индексов. */
    @GetMapping("/ports")
    public List<PortLifecycleService.PortInfo> ports() {
        return portLifecycleService.listPorts();
    }

    /** Список скоростей в порядке индексов (BaudRatesList). */
    @GetMapping("/baudrates")
    public List<Integer> baudRates() {
        return org.example.services.transport.serial.BaudRatesList.getValues();
    }

    /** Текущие вкладки с настройками соединения и признаком занятого порта. */
    @GetMapping("/tabs")
    public List<Map<String, Object>> tabs() {
        List<Map<String, Object>> result = new ArrayList<>();
        int size = tabService.getStateSize();
        for (int tab = 0; tab < size; tab++) {
            Integer clientId = tabService.getClientIdByTab(tab);
            if (clientId == null || clientId < 0) {
                continue;
            }
            int protocolIndex = connectionSettingsService.getProtocol(clientId);
            int portIndex = connectionSettingsService.getComPortComboNumber(clientId);
            Map<String, Object> item = new HashMap<>();
            item.put("tabNumber", tab);
            item.put("clientId", clientId);
            item.put("protocolIndex", protocolIndex);
            item.put("protocolId", BuiltInProtocolFactory.idAt(protocolIndex));
            item.put("deviceName", connectionSettingsService.getDeviceName(clientId));
            item.put("baudIndex", connectionSettingsService.getBaudRate(clientId));
            item.put("portIndex", portIndex);
            boolean connected = false;
            String portWarning = null;
            if (portIndex >= 0) {
                PortLifecycleService.PortStatus status = portLifecycleService.checkPortStatus(portIndex, tab);
                connected = status.isOwnedByCurrentTab();
                portWarning = status.getWarningMessage();
            }
            item.put("connected", connected);
            item.put("portWarning", portWarning);
            result.add(item);
        }
        return result;
    }

    /** Создаёт вкладку (если ещё не создана) и возвращает её clientId. */
    @PostMapping("/tabs")
    public Map<String, Object> addTab(@RequestParam int tabNumber) {
        tabService.addTab(tabNumber);
        int clientId = connectionSettingsService.ensureClientId(tabNumber);
        Map<String, Object> response = new HashMap<>();
        response.put("tabNumber", tabNumber);
        response.put("clientId", clientId);
        return response;
    }

    /** Закрывает порт (если открыт) и удаляет вкладку. */
    @DeleteMapping("/tabs/{tabNumber}")
    public Map<String, Object> removeTab(@PathVariable int tabNumber) {
        Integer clientId = tabService.getClientIdByTab(tabNumber);
        if (clientId != null && clientId >= 0) {
            portLifecycleService.closePort(clientId);
        }
        tabService.removeTab(tabNumber);
        Map<String, Object> response = new HashMap<>();
        response.put("removed", tabNumber);
        return response;
    }

    /** Настройки соединения вкладки: протокол, порт (combo-индексы), скорость. */
    @PostMapping("/tabs/{tabNumber}/settings")
    public Map<String, Object> updateSettings(@PathVariable int tabNumber,
                                              @RequestBody ConnectionSettings settings) {
        int clientId = requireClientId(tabNumber);
        if (settings.protocolIndex() != null) {
            connectionSettingsService.updateProtocol(clientId, settings.protocolIndex());
        }
        if (settings.portIndex() != null) {
            connectionSettingsService.setComPortComboNumber(clientId, settings.portIndex());
        }
        if (settings.baudIndex() != null) {
            connectionSettingsService.updateBaudRate(clientId, settings.baudIndex());
        }
        Map<String, Object> response = new HashMap<>();
        response.put("tabNumber", tabNumber);
        response.put("clientId", clientId);
        response.put("protocolIndex", connectionSettingsService.getProtocol(clientId));
        response.put("portIndex", connectionSettingsService.getComPortComboNumber(clientId));
        response.put("baudIndex", connectionSettingsService.getBaudRate(clientId));
        return response;
    }

    /** Открывает COM-порт с сохранёнными настройками вкладки. */
    @PostMapping("/tabs/{tabNumber}/connect")
    public PortLifecycleService.PortOpenResult connect(@PathVariable int tabNumber) {
        int clientId = requireClientId(tabNumber);
        int protocolIndex = connectionSettingsService.getProtocol(clientId);
        int comIndex = connectionSettingsService.getComPortComboNumber(clientId);
        if (comIndex < 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Для вкладки " + tabNumber + " не выбран COM-порт");
        }
        return portLifecycleService.openPort(clientId, comIndex, protocolIndex);
    }

    /** Закрывает COM-порт вкладки. */
    @PostMapping("/tabs/{tabNumber}/disconnect")
    public Map<String, Object> disconnect(@PathVariable int tabNumber) {
        int clientId = requireClientId(tabNumber);
        Map<String, Object> response = new HashMap<>();
        response.put("message", portLifecycleService.closePort(clientId));
        return response;
    }

    private int requireClientId(int tabNumber) {
        Integer clientId = tabService.getClientIdByTab(tabNumber);
        if (clientId == null || clientId < 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND,
                    "Вкладка " + tabNumber + " не создана");
        }
        return clientId;
    }

    /** Тело запроса настроек: все поля опциональны, применяется только переданное. */
    public record ConnectionSettings(Integer protocolIndex, Integer portIndex, Integer baudIndex) {
    }
}
