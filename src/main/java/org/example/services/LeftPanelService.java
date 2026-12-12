package org.example.services;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.NoSuchElementException;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.core.ConnectionType;
import org.example.protocols.BuiltInProtocolFactory;
import org.example.protocols.ProtocolEntry;
import org.example.services.loggers.DeviceLogger;
import org.example.services.uiagnistic.SerialLifecycleService;
import org.example.transport.serial.BaudRatesList;
import org.example.transport.serial.DataBitsList;
import org.example.transport.serial.ParityList;
import org.example.transport.serial.StopBitsList;
import org.example.transport.serial.StringEndianList;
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
    private final PollingService pollingService;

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
            String portWarning,
            String connectionType,
            int stringEndianIndex,
            boolean logging,
            boolean logFileReady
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
            String command,
            String connectionType,
            Integer stringEndianIndex,
            String portName
    ) {
    }

    public record NamedOption(int index, String label, String name) {
        public NamedOption(int index, String label) {
            this(index, label, null);
        }
    }

    public record ConnectionTypeOption(String name, String label) {
    }

    /** Справочники одной левой панели: тип связи и поля COM, как в комбо Swing. */
    public record LeftPanelCatalog(
            List<ConnectionTypeOption> connectionTypes,
            List<NamedOption> protocols,
            List<NamedOption> ports,
            List<NamedOption> baudRates,
            List<NamedOption> dataBits,
            List<NamedOption> parities,
            List<NamedOption> stopBits,
            List<NamedOption> stringEndians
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

    public LeftPanelCatalog catalog() {
        List<ConnectionTypeOption> types = new ArrayList<>();
        for (ConnectionType type : ConnectionType.selectableValues()) {
            types.add(new ConnectionTypeOption(type.name(), type.getDisplayName()));
        }
        List<NamedOption> protocols = new ArrayList<>();
        for (ProtocolOption protocol : protocols()) {
            protocols.add(new NamedOption(protocol.index(), protocol.id()));
        }
        List<NamedOption> ports = new ArrayList<>();
        for (SerialLifecycleService.PortInfo port : ports()) {
            String label = port.systemName();
            if (port.description() != null && !port.description().isBlank()) {
                label = label + " (" + port.description() + ")";
            }
            ports.add(new NamedOption(port.index(), label, port.systemName()));
        }
        List<Integer> baudValues = baudRates();
        return new LeftPanelCatalog(
                List.copyOf(types),
                List.copyOf(protocols),
                List.copyOf(ports),
                indexed(baudValues.size(), i -> String.valueOf(baudValues.get(i))),
                indexed(DataBitsList.values().length,
                        i -> String.valueOf(DataBitsList.getNameLikeArray(i))),
                indexed(ParityList.values().length, ParityList::getNameLikeArray),
                indexed(StopBitsList.values().length,
                        i -> String.valueOf(StopBitsList.getNameLikeArray(i))),
                indexed(StringEndianList.values().length, StringEndianList::getNameLikeString)
        );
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
        if (update.portName() != null && !update.portName().isBlank()) {
            int resolved = portLifecycleService.indexOfSystemName(update.portName());
            if (resolved >= 0) {
                connectionSettingsService.setComPortComboNumber(clientId, resolved);
            }
        }
        else if (update.portIndex() != null) {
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
        if (update.connectionType() != null) {
            connectionSettingsService.updateConnectionType(
                    clientId, ConnectionType.fromStoredName(update.connectionType()));
        }
        if (update.stringEndianIndex() != null) {
            connectionSettingsService.updateStringEndian(clientId, update.stringEndianIndex());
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

    public boolean setLogging(int tabNumber, boolean enabled) {
        int clientId = requireClientId(tabNumber);
        if (pollingService.getCollectorByClientId(clientId) == null) {
            throw new IllegalStateException("Сначала откройте порт");
        }
        pollingService.toggleLog(clientId, enabled);
        connectionSettingsService.notifyUi(clientId);
        return enabled;
    }

    /** Файл, который Swing открывает в папке лога: сначала CSV, иначе TXT. */
    public File logFile(int tabNumber) {
        int clientId = requireClientId(tabNumber);
        DeviceLogger logger = pollingService.logger(clientId);
        if (logger == null) {
            return null;
        }
        logger.flush();
        if (isFile(logger.getLogFileCSV())) {
            return logger.getLogFileCSV();
        }
        if (isFile(logger.getLogFile())) {
            return logger.getLogFile();
        }
        return null;
    }

    private TabSettings tabSettings(int tabNumber, int clientId) {
        int protocolIndex = connectionSettingsService.getProtocol(clientId);
        int portIndex = connectionSettingsService.getComPortComboNumber(clientId);
        boolean connected = portLifecycleService.isClientPortOpen(clientId);
        String portWarning = null;
        if (portIndex >= 0) {
            SerialLifecycleService.PortStatus status =
                    portLifecycleService.checkPortStatus(portIndex, tabNumber);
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
                portWarning,
                connectionTypeName(clientId),
                connectionSettingsService.getStringEndian(clientId),
                pollingService.isCollectorLogged(clientId),
                logFileReady(clientId)
        );
    }

    private boolean logFileReady(int clientId) {
        DeviceLogger logger = pollingService.logger(clientId);
        if (logger == null) {
            return false;
        }
        return isFile(logger.getLogFileCSV()) || isFile(logger.getLogFile());
    }

    private static boolean isFile(File file) {
        return file != null && file.isFile();
    }

    private String connectionTypeName(int clientId) {
        ConnectionType type = connectionSettingsService.getConnectionType(clientId);
        return (type == null ? ConnectionType.COM : type).name();
    }

    private static List<NamedOption> indexed(int size, java.util.function.IntFunction<String> label) {
        List<NamedOption> result = new ArrayList<>();
        for (int i = 0; i < size; i++) {
            result.add(new NamedOption(i, label.apply(i)));
        }
        return List.copyOf(result);
    }

    private int requireClientId(int tabNumber) {
        Integer clientId = tabService.getClientIdByTab(tabNumber);
        if (clientId == null || clientId < 0) {
            throw new NoSuchElementException("Вкладка " + tabNumber + " не создана");
        }
        return clientId;
    }
}
