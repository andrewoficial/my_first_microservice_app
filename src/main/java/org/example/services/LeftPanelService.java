package org.example.services;

import java.util.ArrayList;
import java.util.List;
import java.util.NoSuchElementException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.protocols.BuiltInProtocolFactory;
import org.example.protocols.ProtocolEntry;
import org.example.services.transport.serial.BaudRatesList;
import org.example.services.uiagnistic.SerialLifecycleService;
import org.springframework.stereotype.Service;

/**
 * Сценарий левой панели для обоих UI: Swing и Web.
 * Здесь собирается полный snapshot вкладки и применяются настройки соединения;
 * контроллеры не должны знать детали state/портов.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class LeftPanelService {

    private final TabService tabService;
    private final ConnectionSettingsService connectionSettingsService;
    private final SerialLifecycleService portLifecycleService;

    public record ProtocolOption(int index, String id, String title) {
    }

    public record TabSettings(
            int tabNumber,
            int clientId,
            int protocolIndex,
            String protocolId,
            String deviceName,
            int baudIndex,
            int portIndex,
            int dataBitsIndex,
            int parityIndex,
            int stopBitsIndex,
            String prefix,
            String command,
            boolean connected,
            String portWarning
    ) {
    }

    public record TabCreated(int tabNumber, int clientId) {
    }

    public record ConnectionSettingsUpdate(
            Integer protocolIndex,
            Integer portIndex,
            Integer baudIndex,
            Integer dataBitsIndex,
            Integer parityIndex,
            Integer stopBitsIndex,
            String deviceName,
            String prefix,
            String command
    ) {
    }

    public List<ProtocolOption> protocols() {
        List<ProtocolEntry> entries = BuiltInProtocolFactory.entries();
        List<ProtocolOption> result = new ArrayList<>();
        for (int i = 0; i < entries.size(); i++) {
            ProtocolEntry entry = entries.get(i);
            result.add(new ProtocolOption(i, entry.id(), entry.title()));
        }
        return List.copyOf(result);
    }

    public List<SerialLifecycleService.PortInfo> ports() {
        return portLifecycleService.listPorts();
    }

    public List<Integer> baudRates() {
        return BaudRatesList.getValues();
    }

    public List<TabSettings> tabs() {
        List<TabSettings> result = new ArrayList<>();
        int size = tabService.getStateSize();
        for (int tab = 0; tab < size; tab++) {
            Integer clientId = tabService.getClientIdByTab(tab);
            if (clientId == null || clientId < 0) {
                continue;
            }
            result.add(tabSettings(tab, clientId));
        }
        return List.copyOf(result);
    }

    public TabSettings tabSettings(int tabNumber) {
        Integer clientId = requireClientId(tabNumber);
        return tabSettings(tabNumber, clientId);
    }

    public TabCreated addTab(int tabNumber) {
        tabService.addTab(tabNumber);
        int clientId = connectionSettingsService.ensureClientId(tabNumber);
        return new TabCreated(tabNumber, clientId);
    }

    public int removeTab(int tabNumber) {
        Integer clientId = tabService.getClientIdByTab(tabNumber);
        if (clientId != null && clientId >= 0) {
            portLifecycleService.closePort(clientId);
        }
        tabService.removeTab(tabNumber);
        return tabNumber;
    }

    public TabSettings updateSettings(int tabNumber, ConnectionSettingsUpdate update) {
        int clientId = requireClientId(tabNumber);
        if (update == null) {
            return tabSettings(tabNumber, clientId);
        }
        if (update.protocolIndex() != null) {
            connectionSettingsService.updateProtocol(clientId, update.protocolIndex());
        }
        if (update.portIndex() != null) {
            connectionSettingsService.setComPortComboNumber(clientId, update.portIndex());
        }
        if (update.baudIndex() != null) {
            connectionSettingsService.updateBaudRate(clientId, update.baudIndex());
        }
        if (update.dataBitsIndex() != null) {
            connectionSettingsService.updateDataBits(clientId, update.dataBitsIndex());
        }
        if (update.parityIndex() != null) {
            connectionSettingsService.updateParity(clientId, update.parityIndex());
        }
        if (update.stopBitsIndex() != null) {
            connectionSettingsService.updateStopBits(clientId, update.stopBitsIndex());
        }
        if (update.deviceName() != null) {
            connectionSettingsService.setDeviceName(clientId, update.deviceName());
        }
        if (update.prefix() != null) {
            connectionSettingsService.setPrefix(clientId, update.prefix());
        }
        if (update.command() != null) {
            connectionSettingsService.setCommand(clientId, update.command());
        }
        return tabSettings(tabNumber, clientId);
    }

    public SerialLifecycleService.PortOpenResult connect(int tabNumber) {
        int clientId = requireClientId(tabNumber);
        int protocolIndex = connectionSettingsService.getProtocol(clientId);
        int comIndex = connectionSettingsService.getComPortComboNumber(clientId);
        if (comIndex < 0) {
            throw new IllegalArgumentException(
                    "Для вкладки " + tabNumber + " не выбран COM-порт");
        }
        return portLifecycleService.openPort(clientId, comIndex, protocolIndex);
    }

    public String disconnect(int tabNumber) {
        int clientId = requireClientId(tabNumber);
        return portLifecycleService.closePort(clientId);
    }

    private TabSettings tabSettings(int tabNumber, int clientId) {
        int protocolIndex = connectionSettingsService.getProtocol(clientId);
        int portIndex = connectionSettingsService.getComPortComboNumber(clientId);
        boolean connected = false;
        String portWarning = null;
        if (portIndex >= 0) {
            SerialLifecycleService.PortStatus status =
                    portLifecycleService.checkPortStatus(portIndex, tabNumber);
            connected = status.isOwnedByCurrentTab();
            portWarning = status.getWarningMessage();
        }
        return new TabSettings(
                tabNumber,
                clientId,
                protocolIndex,
                BuiltInProtocolFactory.idAt(protocolIndex),
                connectionSettingsService.getDeviceName(clientId),
                connectionSettingsService.getBaudRate(clientId),
                portIndex,
                connectionSettingsService.getDataBits(clientId),
                connectionSettingsService.getParity(clientId),
                connectionSettingsService.getStopBits(clientId),
                connectionSettingsService.getPrefix(clientId),
                connectionSettingsService.getCommand(clientId),
                connected,
                portWarning
        );
    }

    private int requireClientId(int tabNumber) {
        Integer clientId = tabService.getClientIdByTab(tabNumber);
        if (clientId == null || clientId < 0) {
            throw new NoSuchElementException("Вкладка " + tabNumber + " не создана");
        }
        return clientId;
    }
}
