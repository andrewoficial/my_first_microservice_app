package org.example.services.uiagnistic;

import java.net.ConnectException;
import java.util.ArrayList;
import java.util.List;

import com.fazecast.jSerialComm.SerialPort;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.core.MainLeftPanelStateCollection;
import org.example.services.ConnectionSettingsService;
import org.example.services.connectionPool.AnyPoolService;
import org.example.services.connectionPool.ComDataCollector;
import org.example.services.properties.MyProperties;
import org.example.services.utilites.MyUtilities;
import org.example.transport.serial.ComPort;
import org.springframework.stereotype.Service;

@Service
@Slf4j
@RequiredArgsConstructor
public class SerialLifecycleService {
    private static final int N_3000 = 3000;

    private final AnyPoolService anyPoolService;
    private final MyProperties properties;
    private final ConnectionSettingsService connectionSettingsService;
    private final MainLeftPanelStateCollection stateCollection;
    private final ComPort comPort;

    /** Пункт списка портов: index совпадает с comIndex для {@link #openPort(int, int, int)}. */
    public record PortInfo(int index, String systemName, String description) {
    }

    /**
     * Список доступных COM-портов в том же порядке, что и в Swing-комбобоксе,
     * чтобы индексы web-клиента совпадали с comIndex.
     * Единственная точка обновления снимка {@link ComPort}: после этого вызова
     * UI, web-клиент и пул опроса видят одинаковый список и одинаковые индексы.
     */
    public List<PortInfo> listPorts() {
        return toPortInfo(comPort.refreshAndGetPorts());
    }

    /** Текущий снимок без повторного опроса ОС. Индексы не прыгают между вызовами. */
    public List<PortInfo> snapshotPorts() {
        return toPortInfo(comPort.getAllPorts());
    }

    /**
     * Индекс порта по системному имени. Сначала текущий снимок, и только если
     * имени там нет — один перечит ОС.
     */
    public int indexOfSystemName(String systemName) {
        int index = indexIn(systemName, snapshotPorts());
        if (index >= 0) {
            return index;
        }
        return indexIn(systemName, listPorts());
    }

    /**
     * Индекс COM-порта в текущем списке {@link #listPorts()} по system name.
     * Возвращает -1, если порт не найден.
     */
    public int findPortIndexBySystemName(String systemName) {
        return indexOfSystemName(systemName);
    }

    private static List<PortInfo> toPortInfo(List<SerialPort> ports) {
        List<PortInfo> result = new ArrayList<>();
        if (ports == null) {
            return result;
        }
        for (int i = 0; i < ports.size(); i++) {
            SerialPort port = ports.get(i);
            if (port == null) {
                continue;
            }
            result.add(new PortInfo(i, port.getSystemPortName(),
                    MyUtilities.removeComWord(port.getPortDescription())));
        }
        return result;
    }

    private static int indexIn(String systemName, List<PortInfo> ports) {
        if (systemName == null || systemName.isBlank()) {
            return -1;
        }
        for (PortInfo port : ports) {
            if (systemName.equalsIgnoreCase(port.systemName())) {
                return port.index();
            }
        }
        return -1;
    }

    /**
     * Индекс открытого COM-порта для клиента в текущем списке портов, или -1.
     * Позволяет UI не зависеть от {@link ComDataCollector}.
     */
    public int getOpenedPortIndex(int clientId) {
        ComDataCollector collector = anyPoolService.findComDataCollectorByClientId(clientId);
        if (collector == null || collector.getComPort() == null) {
            return -1;
        }
        return findPortIndexBySystemName(collector.getComPort().getSystemPortName());
    }

    /** У вкладки есть живой открытый COM, даже если индекс в комбо уже не тот. */
    public boolean isClientPortOpen(int clientId) {
        ComDataCollector collector = anyPoolService.findComDataCollectorByClientId(clientId);
        return collector != null
                && collector.getComPort() != null
                && collector.getComPort().isOpen();
    }

    @Data
    public static class PortOpenResult {
        private final String message;
        private final boolean success;
        private final String portSystemName;
    }

    @Data
    public static class PortStatus {
        private final boolean portInUse;
        private final int owningTab;
        private final boolean ownedByCurrentTab;
        private final String warningMessage;
    }

    public PortOpenResult openPort(int clientId, int comIndex, int protocolIndex) {
        connectionSettingsService.setComPortComboNumber(clientId, comIndex);
        try {
            ComDataCollector collector = anyPoolService.findComDataCollectorByClientId(clientId);
            String message;
            if (collector == null) {
                try {
                    message = anyPoolService.createOrUpdateComDataCollector(
                            stateCollection, clientId, comIndex, protocolIndex, false, false, N_3000);
                }
                catch (ConnectException e) {
                    message = "Ошибка при открытии порта для клиента " + clientId + ". " + e.getMessage();
                    return new PortOpenResult(message, false, null);
                }
            }
            else {
                message = collector.reopenPort(clientId, stateCollection);
            }

            ComDataCollector updated = anyPoolService.findComDataCollectorByClientId(clientId);
            String portName = updated != null && updated.getComPort() != null
                    ? updated.getComPort().getSystemPortName() : null;

            log.info("Port opened for client {}: {}", clientId, message);
            return new PortOpenResult(message, true, portName);
        }
        finally {
            connectionSettingsService.notifyUi(clientId);
        }
    }

    public String closePort(int clientId) {
        ComDataCollector collector = anyPoolService.findComDataCollectorByClientId(clientId);
        String message;
        if (collector == null) {
            message = "Попытка закрыть ком-порт у несуществующего потока опроса";
        }
        else {
            try {
                message = collector.closePort(clientId);
            }
            catch (ConnectException e) {
                message = e.getMessage();
            }
            anyPoolService.shutDownComDataCollectorsThreadByClientId(clientId);
        }
        log.info("Port closed for client {}: {}", clientId, message);
        connectionSettingsService.notifyUi(clientId);
        return message;
    }

    public PortStatus checkPortStatus(int comPortIndex, int currentTab) {
        anyPoolService.closeUnusedComConnection(stateCollection.getSize());
        boolean inUse = anyPoolService.isComPortInUse(comPortIndex);
        int rootTab = anyPoolService.getRootTabForComConnection(comPortIndex);

        boolean ownedByCurrentTab = rootTab == currentTab;
        String warning = null;
        if (inUse && !ownedByCurrentTab && rootTab >= 0) {
            warning = "Управление выбранным ком-портом возможно на вкладке 'dev" + (rootTab + 1) + "'";
            log.info(warning + " Просматриваемая вкладка " + currentTab);
        }

        return new PortStatus(inUse, rootTab, ownedByCurrentTab, warning);
    }

    public void savePortForTab(String portSystemName, int tabNumber) {
        properties.setPortForTab(portSystemName, tabNumber);
    }
}
