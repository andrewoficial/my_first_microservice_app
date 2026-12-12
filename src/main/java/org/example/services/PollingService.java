package org.example.services;

import java.net.ConnectException;
import java.util.List;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.core.MainLeftPanelStateCollection;
import org.example.services.connectionPool.AnyPoolService;
import org.example.services.connectionPool.ComDataCollector;
import org.example.services.loggers.DeviceLogger;
import org.example.services.properties.MyProperties;
import org.example.transport.serial.StringEndianList;
import org.springframework.stereotype.Service;

@Service
@Slf4j
@RequiredArgsConstructor
public class PollingService {

    private final AnyPoolService anyPoolService;
    private final MyProperties properties;
    private final MainLeftPanelStateCollection stateCollection;

    public static class StartSendResult {
        private final String errorMessage;

        public StartSendResult(String errorMessage) {
            this.errorMessage = errorMessage;
        }

        public boolean isSuccess() {
            return errorMessage == null;
        }

        public String getErrorMessage() {
            return errorMessage;
        }
    }

    public void updatePoolDelay(int clientId, int poolDelay) {
        ComDataCollector collector = anyPoolService.findComDataCollectorByClientId(clientId);
        if (collector != null) {
            collector.setPoolDelay(poolDelay);
            log.info("Период опроса обновлён для клиента {}: {} мс", clientId, poolDelay);
        }
        else {
            log.info("Для клиента {} потока опроса не существует", clientId);
        }
    }

    public void toggleLog(int clientId, boolean needLog) {
        ComDataCollector collector = anyPoolService.findComDataCollectorByClientId(clientId);
        if (collector != null) {
            collector.setNeedLog(needLog, clientId);
            log.info("Лог для клиента {} установлен: {}", clientId, needLog);
        }
        else {
            log.info("Для клиента {} потока опроса не существует", clientId);
        }
    }

    public void updateCommand(int clientId, String prefix, String command) {
        ComDataCollector collector = anyPoolService.findComDataCollectorByClientId(clientId);
        if (collector != null) {
            collector.setTextToSendString(prefix, command, clientId);
        }
    }

    /**
     * Меняет терминатор строки у работающего коллектора без переоткрытия порта.
     */
    public void updateStringEndian(int clientId, int endianIndex) {
        StringEndianList[] values = StringEndianList.values();
        if (endianIndex < 0 || endianIndex >= values.length) {
            log.warn("Некорректный индекс терминатора {} для клиента {}", endianIndex, clientId);
            return;
        }
        ComDataCollector collector = anyPoolService.findComDataCollectorByClientId(clientId);
        if (collector != null) {
            collector.setStringEndian(values[endianIndex]);
            log.info("Терминатор строки для клиента {} изменён на {}", clientId, values[endianIndex]);
        }
        else {
            log.info("Для клиента {} потока опроса не существует, терминатор сохранён в состоянии", clientId);
        }
    }

    public StartSendResult startPolling(int clientId, int comPortIndex, int protocolIndex,
                                         boolean needPool, boolean isButton, int poolDelay) {
        try {
            anyPoolService.createOrUpdateComDataCollector(
                    stateCollection, clientId, comPortIndex, protocolIndex,
                    needPool, isButton, poolDelay);
            return new StartSendResult(null);
        }
        catch (ConnectException e) {
            log.error("Ошибка начала опроса для клиента {}: {}", clientId, e.getMessage());
            return new StartSendResult("Ошибка начала отправки " + e.getMessage());
        }
    }

    public ComDataCollector getCollector(int tabNumber, int totalTabs) {
        List<ComDataCollector> collectors = anyPoolService.getComDataCollectors();
        return collectors.size() > tabNumber ? collectors.get(tabNumber) : null;
    }

    public ComDataCollector getCollectorByClientId(int clientId) {
        return anyPoolService.findComDataCollectorByClientId(clientId);
    }

    public DeviceLogger logger(int clientId) {
        ComDataCollector collector = anyPoolService.findComDataCollectorByClientId(clientId);
        if (collector == null) {
            return null;
        }
        return collector.getLogger(clientId);
    }

    public boolean isCollectorActive(int clientId) {
        return anyPoolService.isComDataCollectorByClientIdActiveDataSurvey(clientId);
    }

    public boolean isCollectorLogged(int clientId) {
        return anyPoolService.isComDataCollectorByClientIdLogged(clientId);
    }

    public void sendOnce(int clientId, String prefix, String command) {
        ComDataCollector collector = anyPoolService.findComDataCollectorByClientId(clientId);
        if (collector == null) {
            log.warn("Поток опроса для клиента {} не найден, отправка невозможна", clientId);
            return;
        }
        collector.sendOnce(prefix, command, clientId, false);
    }
}
