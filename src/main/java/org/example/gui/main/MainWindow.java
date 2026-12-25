package org.example.gui.main;

import ch.qos.logback.classic.Logger;
import com.intellij.uiDesigner.core.GridConstraints;
import com.intellij.uiDesigner.core.GridLayoutManager;
import com.jgoodies.forms.layout.CellConstraints;
import com.jgoodies.forms.layout.FormLayout;
import lombok.extern.slf4j.Slf4j;
import org.example.Main;
import org.example.bootstrap.CompositionRoot;
import org.example.protocols.device.ProtocolComPort;
import org.example.protocols.BuiltInProtocolFactory;
import org.example.protocols.ProtocolEntry;
import org.example.protocols.erstevak.ERSTEVAK_MTP4D;
import org.example.protocols.ecttc290.ECT_TC290;
import org.example.protocols.device.SlaveAddressable;
import org.example.protocols.device.SomeDevice;
import org.example.protocols.device.TemplatedAscii;
import org.example.protocols.command.ArgumentDescriptor;
import org.example.protocols.command.SingleCommand;
import org.example.core.MainLeftPanelState;
import org.example.core.MainLeftPanelStateCollection;
import org.example.gui.*;
import org.example.gui.components.*;
import org.example.gui.main.left.bleParamForm;
import org.example.gui.main.left.hidParamForm;
import org.example.gui.main.left.wsParamForm;
import org.example.gui.devices.igm.modbus.IgmModbusSearchDialog;
import org.example.gui.devices.erstevak.ErstevakSearchDialog;
import org.example.gui.devices.ecttc290.EctTc290SearchDialog;
import org.example.gui.mainWindowUtilites.FolderPictureForLog;
import org.example.gui.mainWindowUtilites.TerminalLogTrimmer;
import org.example.gui.mainWindowUtilites.GuiStateManager;
import org.example.gui.mainWindowUtilites.CommandFieldFormatter;
import org.example.gui.mainWindowUtilites.TabManager;
import org.example.gui.theme.ThemeManager;
import org.example.services.*;
import org.example.core.ConnectionType;
import org.example.services.pooling.answers.AnswerStorage;
import org.example.services.connectionPool.AnyPoolService;
import org.example.transport.ble.BleDeviceEntry;
import org.example.transport.hid.HidDeviceEntry;
import org.example.transport.hid.HidDeviceTypeFilter;
import org.example.transport.serial.BaudRatesList;
import org.example.transport.serial.DataBitsList;
import org.example.transport.serial.ParityList;
import org.example.transport.serial.StopBitsList;
import org.example.transport.serial.StringEndianList;
import org.example.services.loggers.DeviceLogger;
import org.example.services.uiagnistic.BleLifecycleService;
import org.example.services.uiagnistic.BleTerminalService;
import org.example.services.uiagnistic.CommandCatalogService;
import org.example.services.uiagnistic.Acu10fdService;
import org.example.services.uiagnistic.CustomRulesService;
import org.example.services.uiagnistic.HidLifecycleService;
import org.example.services.uiagnistic.HidMonitorService;
import org.example.services.uiagnistic.SerialLifecycleService;
import org.example.services.uiagnistic.TabRedirectService;
import org.example.services.uiagnistic.VegaConsoleService;
import org.example.services.uiagnistic.WebSocketLifecycleService;
import org.example.services.utilites.*;
import org.example.services.connectionPool.ComDataCollector;
import org.example.core.utilites.Constants;
import org.example.core.utilites.DeviceNameShortener;
import org.example.core.utilites.ListenerUtils;
import org.example.services.properties.MyProperties;
import org.slf4j.LoggerFactory;

import javax.swing.*;
import javax.swing.Timer;
import javax.swing.border.TitledBorder;
import javax.swing.event.ChangeEvent;
import javax.swing.event.ChangeListener;
import javax.swing.text.*;
import java.awt.*;
import java.awt.event.*;
import java.net.URL;
import java.time.LocalDateTime;
import java.util.*;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntFunction;
import java.util.function.IntSupplier;

import static org.example.services.utilites.MyUtilities.createDeviceByProtocol;

@Slf4j
public class MainWindow extends JFrame implements Rendeble {
    private ExecutorService uiThPool = Executors.newCachedThreadPool();
    private MainLeftPanelStateCollection leftPanState;
    private MyProperties prop;
    private AnyPoolService anyPoolService;
    private ConnectionSettingsService connectionSettingsService;
    private SerialLifecycleService serialLifecycleService;
    private BleLifecycleService bleLifecycleService;
    private BleTerminalService bleTerminalService;
    private HidLifecycleService hidLifecycleService;
    private HidMonitorService hidMonitorService;
    private CommandCatalogService commandCatalogService;
    private TabRedirectService tabRedirectService;
    private WebSocketLifecycleService webSocketLifecycleService;
    private VegaConsoleService vegaConsoleService;
    private CustomRulesService customRulesService;
    private Acu10fdService acu10fdService;
    private PollingService pollingService;
    private SettingsService settingsService;
    private TabService tabService;
    private AnswerStorage answerStorage;
    private GraphDataRepository graphDataRepository;
    private JmenuFile menu;
    /** Точка композиции: снимок Spring-бинов, из которого собирается меню и диалоги. */
    private CompositionRoot root;
    private final UpdateCheckService updateCheckService;
    private final LauncherUpdateCheckService launcherUpdateCheckService;
    private final GuiStateManager guiStateManager;
    private final TabManager tabManager;

    private final ConcurrentHashMap<Integer, Integer> lastReceivedPositionFromStorageMap = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Integer, JTextPane> logDataTransferJtextPanelsMap = new ConcurrentHashMap<>();

    private final int DEFAULT_POOL_DELAY = 3000;
    private final AtomicInteger currentTabCount = new AtomicInteger();
    private final AtomicInteger currentActiveTab = new AtomicInteger();
    private final AtomicInteger currentActiveClientId = new AtomicInteger();
    private final AtomicBoolean leftPanelRefreshQueued = new AtomicBoolean(false);
    private final Set<Integer> pendingLeftPanelClients = ConcurrentHashMap.newKeySet();
    private final AtomicBoolean closeRequested = new AtomicBoolean(false);
    private boolean initialCalls = true;

    private boolean suppressConnectionTypeEvents = false;
    private String lastFolderState = null;
    private String lastLayoutSnapshot = null;
    private Timer layoutLogTimer;

    private JPanel jpMainPanel;
    private JPanel jpAddRemove;
    private JPanel jpConnectionSetup;
    private JPanel jpTerminalHistory;
    private JPanel jpConnectionType;
    private JPanel jpFolderIconPanel;
    private JPanel jpNonAsciCommandListPanel;
    private JPanel jpSendInput;
    private JPanel jpAsciiInput;
    private JPanel jpTerminalLogPanel;

    private JTabbedPane jtpDevicesTerminal;
    private JComboBox<String> jcbComPorts;
    private JComboBox<String> jcbBaudRate;
    private JComboBox<Integer> jcbDataBits;
    private JComboBox<String> jcbParity;
    private JComboBox<Integer> jcbStopBit;
    private JComboBox<String> jcbProtocol;
    private JComboBox<ConnectionType> jcbConnectionType;

    private JPanel connectionCardsPanel;
    private CardLayout connectionCardsLayout;
    private hidParamForm hidParamForm;
    private wsParamForm wsParamForm;
    private bleParamForm bleParamForm;

    // transport lifecycle services are injected via constructor

    private JButton jbComOpen;
    private JButton jbComClose;
    private JButton jbComUpdateList;
    private JButton jbTerminalSend;
    private JButton jbAddDev;
    private JButton jbRemoveDev;
    private JButton jbComSearch;

    private JCheckBox jCbNeedPool;
    private JCheckBox jCbNeedLog;
    private JCheckBox jCbAutoConnect;

    private JTextField jtfPoolDelay;
    private JTextField jtfTextToSend;
    private final org.example.core.utilites.SendHistory sendHistory =
            new org.example.core.utilites.SendHistory(50);
    private javax.swing.AbstractAction historyUpAction;
    private javax.swing.AbstractAction historyDownAction;
    private JTextField jtfPrefToSend;

    private int cachedProtocolIndex = -1;
    private SomeDevice cachedProtocolDevice = null;

    private SomeDevice currentPanelDevice = null;

    private final Map<Integer, JScrollPane> commandListCache = new HashMap<>();
    private boolean commandListVisible;

    private JLabel jlbComPorts;
    private JLabel jlbComDataBits;
    private JLabel jlbComParity;
    private JLabel jlbComStopBit;
    private JLabel jlbComBaudRate;
    private JLabel jlbComProtocol;
    private JLabel jlbConnectionType;
    private JPanel jpConnectionSettings;
    private JPanel jpDataBits;
    private JPanel jpParity;
    private JPanel jpComStopBit;
    private JPanel jpOpenClose;
    private JButton jbSetTypicalParametrs;
    private JPanel jpProtocol;
    private JPanel jpComPorts;
    private JPanel jpNeedPool;
    private JTextField jtfDevName;
    private JLabel devName;
    private JPanel clientName;
    private JPanel clientSettings;
    private JButton cleanTerminalBtn;
    private JScrollPane jpConnectionSettingsScrollContainer;
    private JPanel jpStringEndian;
    private JLabel jlbComSytingEndian;
    private JComboBox<String> jcbComStringEndian;

    private void initUI() {
        assert prop != null;

        setTitle(prop.getTitle() + " v" + prop.getVersion());
        URL resource = Main.class.getClassLoader().getResource("GUI_Images/Pic.png");
        if (resource != null) {
            ImageIcon pic = new ImageIcon(resource);
            this.setIconImage(pic.getImage());
            log.debug("Установка картинки");
        }
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        super.pack();
        super.setVisible(true);
    }

    private void createMenu() {
        assert prop != null;
        if (updateCheckService != null) {
            updateCheckService.start();
        }
        if (launcherUpdateCheckService != null) {
            launcherUpdateCheckService.start();
        }

        JMenuBar menuBar = new JMenuBar();
        menu = new JmenuFile(root);
        menuBar.add(menu.createFileMenu());
        menuBar.add(menu.createSettingsMenu());
        menuBar.add(menu.createViewMenu(uiThPool));
        menuBar.add(menu.createUtilitiesMenu(uiThPool));
        menuBar.add(menu.createControlPanelsMenu());
        menuBar.add(menu.createSystemParametrs(uiThPool));
        menuBar.add(menu.createInfo(uiThPool));
        setJMenuBar(menuBar);
        setContentPane(jpMainPanel);
        log.debug("Инициализация панели и меню завершена");
    }

    private int restoreParameters() {

        MainLeftPanelStateCollection restoredFromFile = prop == null ? null : prop.getLeftPanelStateCollection();
        if (restoredFromFile == null) {
            log.warn(" В настрйоках нету состояний. Создаю с нуля");
            checkAndCreateGuiStateClass();
            restoredFromFile = leftPanState;
        }
        leftPanState = restoredFromFile;
        MainLeftPanelStateCollection.renewInstance(leftPanState);
        ConcurrentHashMap<Integer, MainLeftPanelState> tmp = leftPanState.getClientIdTabState();
        for (Map.Entry<Integer, MainLeftPanelState> entry : tmp.entrySet()) {
            log.info("Command " + entry.getValue().getCommand() + " devName " + entry.getValue().getVisibleName());
        }

        for (Integer i : lastReceivedPositionFromStorageMap.keySet()) {

        }

        log.info("DevName in leftPaneState " + leftPanState.getDevName(
                leftPanState.getClientIdByTabNumber(0)));
        log.info("ClientIdByTabNumber in leftPaneState " +
                leftPanState.getClientIdByTabNumber(0));
        return leftPanState.getClientIdByTabNumber(0);
    }

    private <T extends Enum<?>, U> void initComboBox(JComboBox<U> comboBox, T[] values, IntFunction<U> valueExtractor, IntSupplier currentIndexSupplier) {
        for (int i = 0; i < values.length; i++) {
            comboBox.addItem(valueExtractor.apply(i));
            if (i == currentIndexSupplier.getAsInt()) {
                comboBox.setSelectedIndex(i);
            }
        }
    }

    private void initConnectionTypeUi() {
        connectionCardsLayout = new CardLayout();
        connectionCardsPanel = new JPanel(connectionCardsLayout);

        Container setupParent = jpConnectionSetup.getParent();
        if (setupParent == null) {
            log.error("jpConnectionSetup has no parent — connection type switcher skipped");
            return;
        }
        setupParent.remove(jpConnectionSetup);
        connectionCardsPanel.add(jpConnectionSetup, ConnectionType.COM.name());

        hidParamForm = new hidParamForm();
        connectionCardsPanel.add(hidParamForm.getRootPanel(), ConnectionType.HID.name());
        initHidDeviceListUi();

        wsParamForm = new wsParamForm();
        connectionCardsPanel.add(wsParamForm.getRootPanel(), ConnectionType.WEBSOCKET.name());
        initWsParamFormUi();

        bleParamForm = new bleParamForm();
        connectionCardsPanel.add(bleParamForm.getRootPanel(), ConnectionType.BLE.name());
        // Слушатели кнопок BLE вешаются в initBleDeviceListUi() позже —
        // после инициализации сервисов в конструкторе.

        setupParent.add(connectionCardsPanel, BorderLayout.CENTER);

        DefaultComboBoxModel<ConnectionType> model = new DefaultComboBoxModel<>();
        for (ConnectionType type : ConnectionType.selectableValues()) {
            model.addElement(type);
        }
        jcbConnectionType.setModel(model);
        jcbConnectionType.setSelectedItem(ConnectionType.COM);
        jcbConnectionType.addActionListener(e -> {
            if (suppressConnectionTypeEvents) {
                return;
            }
            ConnectionType selected = (ConnectionType) jcbConnectionType.getSelectedItem();
            persistConnectionTypeForActiveClient(selected);
            showConnectionTypePanel(selected);
        });

        showConnectionTypePanel(ConnectionType.COM);
        log.debug("Connection type UI: cards COM/HID/WEBSOCKET/BLE");
    }

    private void persistConnectionTypeForActiveClient(ConnectionType type) {
        if (type == null || leftPanState == null) {
            return;
        }
        int clientId = currentActiveClientId.get();
        if (clientId < 0 || !leftPanState.containClientId(clientId)) {
            return;
        }
        connectionSettingsService.updateConnectionType(clientId, type);
        log.debug("connectionType for clientId={} → {}", clientId, type.name());
    }

    private void applyConnectionTypeFromModel() {
        if (jcbConnectionType == null || leftPanState == null) {
            return;
        }
        int clientId = currentActiveClientId.get();
        if (clientId < 0 || !leftPanState.containClientId(clientId)) {
            return;
        }
        ConnectionType type = leftPanState.getConnectionType(clientId);
        if (type == null || !type.isSelectable()) {
            type = ConnectionType.COM;
        }
        suppressConnectionTypeEvents = true;
        try {
            jcbConnectionType.setSelectedItem(type);
            if (jcbConnectionType.getSelectedItem() != type) {
                jcbConnectionType.setSelectedItem(ConnectionType.COM);
                type = ConnectionType.COM;
            }
            showConnectionTypePanel(type);
        } finally {
            suppressConnectionTypeEvents = false;
        }
    }

    private void initWsParamFormUi() {
        if (wsParamForm == null) {
            return;
        }
        DefaultComboBoxModel<String> authModel = new DefaultComboBoxModel<>();
        authModel.addElement("Login / Password");
        authModel.addElement("Key");
        wsParamForm.getAuthTypeCombo().setModel(authModel);
        wsParamForm.getAuthTypeCombo().setSelectedIndex(0);

        DefaultComboBoxModel<String> protocolModel = new DefaultComboBoxModel<>();
        for (ProtocolEntry entry : BuiltInProtocolFactory.entries()) {
            protocolModel.addElement(entry.id());
        }
        wsParamForm.getProtocolCombo().setModel(protocolModel);

        if ("user".equals(wsParamForm.getTimeoutField().getText())) {
            wsParamForm.getTimeoutField().setText("5000");
        }
    }

    private void applyWsFormDefaultsFromProperties() {
        if (wsParamForm == null || prop == null) {
            return;
        }
        String address = webSocketLifecycleService != null
                ? webSocketLifecycleService.getSavedAddress()
                : prop.getVegaAddress();
        if (address != null && !address.isBlank()) {
            applyWsAddressAndPort(address.trim());
        }
        if (prop.getVegaLogin() != null) {
            wsParamForm.getLoginField().setText(prop.getVegaLogin());
        }
        if (prop.getVegaPassword() != null) {
            wsParamForm.getPasswordField().setText(prop.getVegaPassword());
        }
    }

    private void applyWsAddressAndPort(String raw) {
        String host = raw;
        String port = wsParamForm.getPortField().getText();
        try {
            String stripped = raw;
            if (stripped.startsWith("ws://")) {
                stripped = stripped.substring(5);
            } else if (stripped.startsWith("wss://")) {
                stripped = stripped.substring(6);
            }
            int slash = stripped.indexOf('/');
            if (slash >= 0) {
                stripped = stripped.substring(0, slash);
            }
            int colon = stripped.lastIndexOf(':');
            if (colon > 0 && colon < stripped.length() - 1) {
                host = stripped.substring(0, colon);
                port = stripped.substring(colon + 1);
            } else {
                host = stripped;
            }
        } catch (Exception e) {
            log.debug("WS address parse fallback for '{}': {}", raw, e.getMessage());
            host = raw;
        }
        wsParamForm.getAddressField().setText(host);
        wsParamForm.getPortField().setText(port);
    }

    public String buildWsUrlFromForm() {
        if (wsParamForm == null) {
            if (webSocketLifecycleService != null) {
                String saved = webSocketLifecycleService.getSavedAddress();
                return saved != null ? saved : "ws://127.0.0.1:8002";
            }
            return prop != null ? prop.getVegaAddress() : "ws://127.0.0.1:8002";
        }
        String host = wsParamForm.getAddressField().getText().trim();
        String port = wsParamForm.getPortField().getText().trim();
        if (host.startsWith("ws://") || host.startsWith("wss://")) {
            return host;
        }
        if (port == null || port.isBlank()) {
            return "ws://" + host;
        }
        return "ws://" + host + ":" + port;
    }

    private void initHidDeviceListUi() {
        if (hidParamForm == null) {
            return;
        }
        DefaultComboBoxModel<HidDeviceTypeFilter> maskModel = new DefaultComboBoxModel<>();
        for (HidDeviceTypeFilter filter : HidDeviceTypeFilter.values()) {
            maskModel.addElement(filter);
        }
        hidParamForm.getDeviceTypeMaskCombo().setModel(maskModel);
        hidParamForm.getDeviceTypeMaskCombo().setSelectedItem(HidDeviceTypeFilter.ALL);

        hidParamForm.getFilterByTypeCheckBox().setText("Только известные");
        hidParamForm.getFilterByTypeCheckBox().setSelected(true);
        hidParamForm.getFilterByTypeCheckBox().setToolTipText(
                "pid MultigasSense=" + Constants.HidCommunication.MULTIGASSENSE_TARGET_PRODUCT_ID
                        + ", MikroSense=" + Constants.HidCommunication.MIKROSENSE_TARGET_PRODUCT_ID);

        hidParamForm.getUpdateListButton().addActionListener(e -> updateHidDeviceList());
        hidParamForm.getFilterByTypeCheckBox().addActionListener(e -> updateHidDeviceList());
        hidParamForm.getDeviceTypeMaskCombo().addActionListener(e -> updateHidDeviceList());
        hidParamForm.getFoundDevicesCombo().addActionListener(e -> {
            Object selected = hidParamForm.getFoundDevicesCombo().getSelectedItem();
            if (selected instanceof HidDeviceEntry entry) {
                hidLifecycleService.selectDevice(entry);
                log.debug("Выбрано HID: {}", entry.getDisplayLabel());
            }
        });
    }

    private void updateHidDeviceList() {
        if (hidParamForm == null || hidLifecycleService == null) {
            return;
        }
        boolean knownOnly = hidParamForm.getFilterByTypeCheckBox().isSelected();
        HidDeviceTypeFilter mask = (HidDeviceTypeFilter) hidParamForm.getDeviceTypeMaskCombo().getSelectedItem();
        List<HidDeviceEntry> list = hidLifecycleService.refreshDevices(knownOnly, mask);
        JComboBox<HidDeviceEntry> found = hidParamForm.getFoundDevicesCombo();
        HidDeviceEntry previous = found.getSelectedItem() instanceof HidDeviceEntry e ? e : null;

        DefaultComboBoxModel<HidDeviceEntry> model = new DefaultComboBoxModel<>();
        for (HidDeviceEntry entry : list) {
            model.addElement(entry);
        }
        found.setModel(model);

        if (previous != null) {
            for (int i = 0; i < model.getSize(); i++) {
                if (previous.equals(model.getElementAt(i))) {
                    found.setSelectedIndex(i);
                    hidLifecycleService.selectDevice(model.getElementAt(i));
                    return;
                }
            }
        }
        if (model.getSize() > 0) {
            found.setSelectedIndex(0);
            hidLifecycleService.selectDevice(model.getElementAt(0));
        } else {
            hidLifecycleService.selectDevice(null);
        }
        log.info("HID list UI: {} item(s), knownOnly={}, mask={}", model.getSize(), knownOnly, mask);
    }

    // ------------------------------------------------------------------
    // BLE: карточка подключения
    // ------------------------------------------------------------------

    private void initBleDeviceListUi() {
        if (bleParamForm == null || bleLifecycleService == null) {
            return;
        }
        bleParamForm.getScanButton().addActionListener(e -> startBleScan());
        bleParamForm.getOpenButton().addActionListener(e -> openBleConnection());
        bleParamForm.getCloseButton().addActionListener(e -> closeBleConnection());

        // BLE-карточка: протокол — общая модель с глобальным комбобоксом,
        // остальное — зеркала глобальных контролов вкладки
        bleParamForm.getProtocolCombo().setModel(jcbProtocol.getModel());
        bleParamForm.getNeedPoolCheckBox().addActionListener(e ->
                jCbNeedPool.setSelected(bleParamForm.getNeedPoolCheckBox().isSelected()));
        ListenerUtils.addDocumentListener(bleParamForm.getPoolDelayField(), () ->
                jtfPoolDelay.setText(bleParamForm.getPoolDelayField().getText()));
        bleParamForm.getNeedLogCheckBox().addActionListener(e ->
                jCbNeedLog.setSelected(bleParamForm.getNeedLogCheckBox().isSelected()));
        ListenerUtils.addActionListener(bleParamForm.getAddDeviceButton(), this::addTab);
        ListenerUtils.addActionListener(bleParamForm.getRemoveDeviceButton(), this::removeTab);
        ListenerUtils.addActionListener(bleParamForm.getTypicalParamsButton(), this::setTypicalParameters);
    }

    /**
     * Запуск BLE-скана: кнопка гаснет, по завершении скана список обновляется.
     */
    /** Время BLE-скана из карточки (сек → мс), зажим 1..600 с. */
    private int getBleScanTimeMs() {
        try {
            int seconds = Integer.parseInt(bleParamForm.getScanTimeField().getText().trim());
            return Math.max(1000, Math.min(seconds * 1000, 600000));
        } catch (Exception e) {
            return 60000;
        }
    }

    private void startBleScan() {
        if (bleLifecycleService == null || bleParamForm == null) {
            return;
        }
        if (bleLifecycleService.isOpen(currentActiveClientId.get())) {
            addCustomMessage("BLE: перед поиском закройте текущее соединение");
            return;
        }
        JButton scanButton = bleParamForm.getScanButton();
        scanButton.setEnabled(false);
        scanButton.setText("Поиск…");
        bleParamForm.getStateLabel().setText("Поиск BLE-устройств…");
        log.info("BLE: запуск скана из главного окна");

        try {
            bleLifecycleService.startScan(getBleScanTimeMs(), this::onBleScanFinished);
        } catch (Throwable e) {
            scanButton.setEnabled(true);
            scanButton.setText("Найти BLE-устройства");
            log.warn("BLE: ошибка запуска скана", e);
            addBleMessage("BLE: ошибка скана: " + e.getMessage());
        }
    }

    private void onBleScanFinished() {
        SwingUtilities.invokeLater(() -> {
            if (bleParamForm == null) {
                return;
            }
            bleParamForm.getScanButton().setEnabled(true);
            bleParamForm.getScanButton().setText("Найти BLE-устройства");
            updateBleDeviceList();
        });
    }

    /**
     * Заполняет комбобокс результатами последнего скана + восстанавливает сохранённое устройство.
     */
    private void updateBleDeviceList() {
        if (bleParamForm == null || bleLifecycleService == null) {
            return;
        }
        List<BleDeviceEntry> found = bleLifecycleService.getCachedDevices();

        JComboBox<BleDeviceEntry> combo = bleParamForm.getFoundDevicesCombo();
        BleDeviceEntry previous = combo.getSelectedItem() instanceof BleDeviceEntry e ? e : null;

        DefaultComboBoxModel<BleDeviceEntry> model = new DefaultComboBoxModel<>();
        for (BleDeviceEntry entry : found) {
            model.addElement(entry);
        }
        combo.setModel(model);

        String savedAddress = getSavedBleAddress();
        boolean restored = false;
        if (previous != null) {
            for (int i = 0; i < model.getSize(); i++) {
                if (previous.equals(model.getElementAt(i))) {
                    combo.setSelectedIndex(i);
                    restored = true;
                    break;
                }
            }
        }
        if (!restored && savedAddress != null) {
            for (int i = 0; i < model.getSize(); i++) {
                if (model.getElementAt(i).getAddress().equalsIgnoreCase(savedAddress)) {
                    combo.setSelectedIndex(i);
                    restored = true;
                    break;
                }
            }
        }
        bleParamForm.getStateLabel().setText(model.getSize() > 0
                ? "Найдено устройств: " + model.getSize() : "BLE-устройства не найдены");
        log.info("BLE list UI: {} item(s), restored={}", model.getSize(), restored);
    }

    /**
     * Статус Bluetooth-адаптера (версия ядра / состояние радио).
     */
    private void updateBleAdapterStatus() {
        if (bleParamForm == null || bleLifecycleService == null) {
            return;
        }
        JLabel status = bleParamForm.getAdapterStatusLabel();
        BleLifecycleService.AdapterStatus adapterStatus = bleLifecycleService.getAdapterStatus();
        status.setText(adapterStatus.text());
        status.setToolTipText(adapterStatus.tooltip());

    }

    /**
     * Открытие BLE-соединения для активной вкладки (асинхронно).
     */
    private void openBleConnection() {
        if (bleParamForm == null || bleLifecycleService == null) {
            return;
        }
        BleDeviceEntry entry = bleParamForm.getSelectedDevice();
        if (entry == null) {
            addCustomMessage("BLE: выберите устройство (или выполните поиск)");
            return;
        }
        updateClassFromGui();
        bleParamForm.getStateLamp().setLampColor(Color.YELLOW);
        bleParamForm.getStateLabel().setText("Подключение к " + entry.getAddress() + "…");
        int protocolIndex = getCurrProtocolSelection();
        bleLifecycleService.open(currentActiveClientId.get(), entry.getAddress(),
                protocolIndex, false, false, 0);
        bleLifecycleService.saveAddressForTab(entry.getAddress(), currentActiveTab.get());
        saveParameters();
    }

    /**
     * Закрытие BLE-соединения активной вкладки.
     */
    private void closeBleConnection() {
        if (bleLifecycleService == null) {
            return;
        }
        String message = bleLifecycleService.close(currentActiveClientId.get());
        addCustomMessage(message);
        bleParamForm.getStateLamp().setLampColor(Color.RED);
        bleParamForm.getStateLabel().setText("BLE отключён");
        refreshBleButtons();
    }

    /**
     * Сообщение из BLE-сервисов (приходит с фонового потока) — в терминал активной вкладки.
     */
    private void addBleMessage(String message) {
        SwingUtilities.invokeLater(() -> {
            addCustomMessage(message);
            if (bleParamForm != null) {
                if (bleLifecycleService != null && bleLifecycleService.isOpen(currentActiveClientId.get())) {
                    bleParamForm.getStateLamp().setLampColor(Color.GREEN);
                    bleParamForm.getStateLabel().setText("BLE подключён");
                } else if (bleLifecycleService != null && bleLifecycleService.isScanning()) {
                    bleParamForm.getStateLamp().setLampColor(Color.YELLOW);
                } else {
                    bleParamForm.getStateLamp().setLampColor(Color.RED);
                    if (message != null && message.contains("не удалось")) {
                        bleParamForm.getStateLabel().setText("Ошибка подключения");
                    }
                }
                refreshBleButtons();
            }
            updateFolderPictureMethod();
        });
    }

    /**
     * Доступность кнопок карточки BLE и общих контролов опроса.
     */
    private void refreshBleButtons() {
        if (bleParamForm == null || bleLifecycleService == null) {
            return;
        }
        boolean open = bleLifecycleService.isOpen(currentActiveClientId.get());
        boolean scanning = bleLifecycleService.isScanning();
        bleParamForm.getOpenButton().setEnabled(!open && !scanning);
        bleParamForm.getCloseButton().setEnabled(open);
        bleParamForm.getScanButton().setEnabled(!open && !scanning);
        jCbNeedPool.setEnabled(open);
        bleParamForm.getNeedPoolCheckBox().setEnabled(open);
        jbTerminalSend.setEnabled(open);
    }

    /**
     * Сохранённый адрес BLE-устройства вкладки (храним в том же поле, что COM-порт).
     */
    private String getSavedBleAddress() {
        return bleLifecycleService == null ? null : bleLifecycleService.getSavedAddress(currentActiveTab.get());
    }

    private void showConnectionTypePanel(ConnectionType type) {
        if (type == null || connectionCardsLayout == null || connectionCardsPanel == null) {
            return;
        }
        connectionCardsLayout.show(connectionCardsPanel, type.name());
        if (type == ConnectionType.HID) {
            updateHidDeviceList();
        }
        if (type == ConnectionType.BLE) {
            updateBleAdapterStatus();
            refreshBleButtons();
        }
        connectionCardsPanel.revalidate();
        connectionCardsPanel.repaint();
        log.debug("Показана панель подключения: {}", type);
    }

    public ConnectionType getSelectedConnectionType() {
        Object selected = jcbConnectionType != null ? jcbConnectionType.getSelectedItem() : null;
        return selected instanceof ConnectionType ct ? ct : ConnectionType.COM;
    }

    public MainWindow(MyProperties myProperties, SettingsService settingsService, AnyPoolService anyPoolService, MainLeftPanelStateCollection leftPanelStateCollection, ConnectionSettingsService connectionSettingsService, SerialLifecycleService serialLifecycleService, BleLifecycleService bleLifecycleService, BleTerminalService bleTerminalService, HidLifecycleService hidLifecycleService, HidMonitorService hidMonitorService, CommandCatalogService commandCatalogService, TabRedirectService tabRedirectService, WebSocketLifecycleService webSocketLifecycleService, VegaConsoleService vegaConsoleService, CustomRulesService customRulesService, Acu10fdService acu10fdService, PollingService pollingService, TabService tabService, AnswerStorage answerStorage, GraphDataRepository graphDataRepository, UpdateCheckService updateCheckService, LauncherUpdateCheckService launcherUpdateCheckService, CompositionRoot root) {
        if (leftPanelStateCollection == null) {
            log.warn("В конструктор MainWindow передан null leftPanelStateCollection");
        }
        ThemeManager.applyCurrent();
        $$$setupUI$$$();
        initConnectionTypeUi();
        log.debug("Подготовка к рендеру окна....");
        if (anyPoolService == null || myProperties == null) {
            log.warn("В конструктор MainWindow передан null anyPoolService/comPorts/myProperties");
        }

        this.anyPoolService = anyPoolService;
        if (anyPoolService != null) {
            anyPoolService.setLogFileStartedListener(this::onLogFileStarted);
        }
        this.prop = myProperties;
        this.connectionSettingsService = connectionSettingsService;
        this.serialLifecycleService = serialLifecycleService;
        this.bleLifecycleService = bleLifecycleService;
        this.bleTerminalService = bleTerminalService;
        this.hidLifecycleService = hidLifecycleService;
        this.hidMonitorService = hidMonitorService;
        this.commandCatalogService = commandCatalogService;
        this.tabRedirectService = tabRedirectService;
        this.webSocketLifecycleService = webSocketLifecycleService;
        this.vegaConsoleService = vegaConsoleService;
        this.customRulesService = customRulesService;
        this.acu10fdService = acu10fdService;
        this.pollingService = pollingService;
        this.settingsService = settingsService;
        this.tabService = tabService;
        this.answerStorage = answerStorage;
        this.graphDataRepository = graphDataRepository;
        this.updateCheckService = updateCheckService;
        this.launcherUpdateCheckService = launcherUpdateCheckService;
        this.root = root;
        if (bleLifecycleService != null) {
            bleLifecycleService.setLogFileStartedListener(this::onLogFileStarted);
            bleLifecycleService.setMessageListener(this::addBleMessage);
        }
        initBleDeviceListUi();
        applyWsFormDefaultsFromProperties();

        createMenu();
        currentActiveClientId.set(restoreParameters());

        initComboBox(jcbBaudRate, BaudRatesList.values(),
                i -> String.valueOf(BaudRatesList.getNameLikeArray(i)),
                () -> leftPanState.getBaudRate(currentActiveClientId.get()));

        initComboBox(jcbParity, ParityList.values(),
                i -> String.valueOf(ParityList.getNameLikeArray(i)),
                () -> leftPanState.getParityBits(currentActiveClientId.get()));

        jcbProtocol.removeAllItems();
        int selectedProtocol = leftPanState.getProtocol(currentActiveClientId.get());
        List<ProtocolEntry> protocols = BuiltInProtocolFactory.entries();
        for (int i = 0; i < protocols.size(); i++) {
            jcbProtocol.addItem(protocols.get(i).id());
            if (i == selectedProtocol) {
                jcbProtocol.setSelectedIndex(i);
            }
        }

        initComboBox(jcbStopBit, StopBitsList.values(),
                StopBitsList::getNameLikeArray,
                () -> leftPanState.getStopBits(currentActiveClientId.get()));

        initComboBox(jcbDataBits, DataBitsList.values(),
                DataBitsList::getNameLikeArray,
                () -> leftPanState.getDataBits(currentActiveClientId.get()));

        initComboBox(jcbComStringEndian, StringEndianList.values(),
                StringEndianList::getNameLikeString,
                () -> leftPanState.getStringEndian(currentActiveClientId.get()));

        guiStateManager = new GuiStateManager(leftPanState, currentActiveTab);
        tabManager = new TabManager(jtpDevicesTerminal, leftPanState, tabService,
                logDataTransferJtextPanelsMap, lastReceivedPositionFromStorageMap, jbRemoveDev,
                () -> prop == null
                        ? DeviceNameShortener.DEFAULT_TAB_NAME_LIMIT
                        : prop.getTabNameLimit());
        updateComPortList();

        log.debug("Добавление слушателей действий");

        jtpDevicesTerminal.addChangeListener(new ChangeListener() {
            public void stateChanged(ChangeEvent e) {
                currentActiveTab.set(jtpDevicesTerminal.getSelectedIndex());

                currentActiveClientId.set(leftPanState.getClientIdByTabNumber(currentActiveTab.get()));
                if (currentActiveClientId.get() == -1) {
                    currentActiveClientId.set(checkAndCreateGuiStateClass());
                }
                jCbNeedPool.setSelected(anyPoolService.isComDataCollectorByClientIdActiveDataSurvey(currentActiveClientId.get()));
                jCbNeedLog.setSelected(anyPoolService.isComDataCollectorByClientIdLogged(currentActiveClientId.get()));
                if (bleParamForm != null) {
                    bleParamForm.getNeedPoolCheckBox().setSelected(jCbNeedPool.isSelected());
                    bleParamForm.getNeedLogCheckBox().setSelected(jCbNeedLog.isSelected());
                }

                updateGuiFromClass();
                updateComPortSelectorFromProp();
                lastFolderState = null;
                checkIsUsedPort();
                updateFolderPicture();
            }
        });

        currentActiveTab.set(0);
        currentActiveClientId.set(connectionSettingsService.ensureClientId(currentActiveTab.get()));
        lastReceivedPositionFromStorageMap.put(currentActiveClientId.get(), 0);

        int tabCount = Math.max(0, prop.getTabCounter());
        for (int i = 0; i < tabCount; i++) {
            addTab();
        }

        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                log.debug("Запрошено закрытие окна (windowClosing), активная вкладка={}", currentActiveTab.get());
                handleWindowCloseRequest();
            }
        });

        layoutLogTimer = new Timer(400, e -> logLayoutSnapshot("resized"));
        layoutLogTimer.setRepeats(false);
        addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                layoutLogTimer.restart();
            }

            @Override
            public void componentShown(ComponentEvent e) {
                SwingUtilities.invokeLater(() -> logLayoutSnapshot("shown"));
            }
        });

        initUI();
        initDocumentListeners();

        updateClassFromGui();
        jtpDevicesTerminal.setSelectedIndex(0);
        uiThPool.submit(new RenderThread(this));
        initialCalls = false;
        updateGuiFromClass();

        updateProtocol();

        connectionSettingsService.addChangeListener(this::onRemoteConnectionSettingsChanged);

        startBleBackgroundScanIfNeeded();

        SwingUtilities.invokeLater(() -> logLayoutSnapshot("startup"));
    }

    /**
     * Фоновый BLE-скан при запуске: наполняет кэш устройств, чтобы карточка BLE
     * сразу показала найденное. Управляется настройками вкладки «Соединения»
     * («Инициализировать BLE-стек» + «Проводить сканирование при запуске»).
     */
    private void startBleBackgroundScanIfNeeded() {
        if (bleLifecycleService == null || settingsService == null) {
            return;
        }
        if (!settingsService.isBleStackEnabled() || !settingsService.isBleScanOnStartup()) {
            return;
        }
        log.info("BLE: фоновый скан при запуске включён в настройках");
        SwingUtilities.invokeLater(this::startBleScan);
    }

    private void updateComPortList() {
        jcbComPorts.removeAllItems();
        String preferredPort = (prop != null && prop.getPorts() != null && prop.getPorts().length > 0)
                ? prop.getPorts()[0]
                : null;
        for (SerialLifecycleService.PortInfo currentPort : serialLifecycleService.listPorts()) {
            jcbComPorts.addItem(currentPort.systemName() + " (" + currentPort.description() + ")");
            if (preferredPort != null && currentPort.systemName().equals(preferredPort)) {
                jcbComPorts.setSelectedIndex(currentPort.index());
            }
        }
    }

    private void setTypicalParameters() {
        SomeDevice device = createDeviceByProtocol(
                BuiltInProtocolFactory.idAt(jcbProtocol.getSelectedIndex()), answerStorage);
        if (device == null) {
            log.info("Для выбранного устройства типовые параметры не заданы");
            return;
        }
        if (device instanceof ProtocolComPort) {
            ProtocolComPort castedDevice = (ProtocolComPort) device;

            log.info("Для выбранного устройства типовая скорость: " + castedDevice.getDefaultBaudRate());
            int num = BaudRatesList.getLikeArrayOrderByValue(castedDevice.getDefaultBaudRate());
            log.info("Для выбранного устройства типовая скорость: (номер в списке)" + num);
            jcbBaudRate.setSelectedIndex(num);

            log.info("Для выбранного устройства стандартное значение dataBit: " + castedDevice.getDefaultDataBit());
            num = DataBitsList.getLikeArrayOrderByValue(castedDevice.getDefaultDataBit());
            log.info("Для выбранного устройства стандартное значение dataBit: (номер в списке)" + num);
            jcbDataBits.setSelectedIndex(num);

            log.info("Для выбранного устройства стандартное значение четности: " + castedDevice.getDefaultParity());
            num = ParityList.getLikeArrayOrderByValue(castedDevice.getDefaultParity());
            log.info("Для выбранного устройства стандартное значение четности: (номер в списке)" + num);
            jcbParity.setSelectedIndex(num);

            log.info("Для выбранного устройства стандартное значение StopBit: " + castedDevice.getDefaultStopBit());
            num = StopBitsList.getLikeArrayOrderByValue(castedDevice.getDefaultStopBit());
            log.info("Для выбранного устройства стандартное значение StopBit: (номер в списке)" + num);
            jcbStopBit.setSelectedIndex(num);
        } else {
            log.info("Для выбранного устройства типовая скорость не задана ");
        }

        // Терминатор задаётся для любого протокола, даже если он не ProtocolComPort.
        int endianIndex = StringEndianList.indexOf(device.getStrEndian());
        if (endianIndex >= 0) {
            log.info("Для выбранного устройства типовой терминатор: "
                    + StringEndianList.getNameLikeString(endianIndex));
            jcbComStringEndian.setSelectedIndex(endianIndex);
            updateStringEndian();
        }
    }

    private void initDocumentListeners() {

        ListenerUtils.addDocumentListener(jtfPoolDelay, this::updatePoolDelay);
        ListenerUtils.addDocumentListener(jtfPrefToSend, this::updateTextToSend);
        ListenerUtils.addDocumentListener(jtfTextToSend, this::updateTextToSend);
        ListenerUtils.addDocumentListener(jtfDevName, this::updateDevName);

        ListenerUtils.addKeyListener(jtfTextToSend, this::updateTextAndSendFromEnter);
        ListenerUtils.addKeyListener(jtfPrefToSend, this::updateTextAndSendFromEnter);

        // ↑/↓ — история отправленных команд (как в терминале)
        historyUpAction = new javax.swing.AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                jtfTextToSend.setText(sendHistory.navigate(-1, jtfTextToSend.getText()));
            }
        };
        historyDownAction = new javax.swing.AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                jtfTextToSend.setText(sendHistory.navigate(1, jtfTextToSend.getText()));
            }
        };
        jtfTextToSend.getInputMap(javax.swing.JComponent.WHEN_FOCUSED)
                .put(javax.swing.KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_UP, 0),
                        "history-up");
        jtfTextToSend.getInputMap(javax.swing.JComponent.WHEN_FOCUSED)
                .put(javax.swing.KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_DOWN, 0),
                        "history-down");
        jtfTextToSend.getActionMap().put("history-up", historyUpAction);
        jtfTextToSend.getActionMap().put("history-down", historyDownAction);

        ListenerUtils.addComboBoxListener(jcbComPorts, this::checkIsUsedPort);
        ListenerUtils.addComboBoxListener(jcbParity, this::updateParity);
        ListenerUtils.addComboBoxListener(jcbProtocol, this::updateProtocol);
        ListenerUtils.addComboBoxListener(jcbBaudRate, this::updateBaudRate);
        ListenerUtils.addComboBoxListener(jcbStopBit, this::updateStopBit);
        ListenerUtils.addComboBoxListener(jcbDataBits, this::updateDataBits);
        ListenerUtils.addComboBoxListener(jcbComStringEndian, this::updateStringEndian);

        ListenerUtils.addActionListener(jbComOpen, this::openComPort);
        ListenerUtils.addActionListener(jbComClose, this::closeComPort);
        ListenerUtils.addActionListener(jbTerminalSend, this::updateTextAndSendFromEnter);
        ListenerUtils.addActionListener(jbAddDev, this::addTab);
        ListenerUtils.addActionListener(jbRemoveDev, this::removeTab);
        ListenerUtils.addActionListener(jbComUpdateList, this::updateComPortList);
        ListenerUtils.addActionListener(jbSetTypicalParametrs, this::setTypicalParameters);
        ListenerUtils.addActionListener(jbComSearch, this::startComSearch);
        ListenerUtils.addActionListener(cleanTerminalBtn, this::clearTerminal);

        ListenerUtils.addActionListener(jCbNeedPool, this::updateTextAndSendFromCheckBox);
        ListenerUtils.addActionListener(jCbNeedLog, this::updateLogCheckBox);
    }

    private void clearTerminal() {
        Integer clientId = currentActiveClientId.get();
        JTextPane pane = logDataTransferJtextPanelsMap.get(clientId);
        if (pane == null) {
            return;
        }
        Document doc = pane.getDocument();
        try {
            doc.remove(0, doc.getLength());
        } catch (BadLocationException ex) {
            log.warn("Не удалось очистить терминал клиента {}: {}", clientId, ex.getMessage());
        }
    }

    private void removeTab() {
        tabManager.removeTab();
        currentTabCount.set(jtpDevicesTerminal.getTabCount());
    }

    private void addTab() {
        tabManager.addTab();
        currentTabCount.set(jtpDevicesTerminal.getTabCount());
    }

    private void openComPort() {
        if (getSelectedConnectionType() == ConnectionType.BLE) {
            openBleConnection();
            return;
        }
        updateClassFromGui();
        SerialLifecycleService.PortOpenResult result = serialLifecycleService.openPort(
                currentActiveClientId.get(), getCurrComSelection(), getCurrProtocolSelection());
        addCustomMessage(result.getMessage());
        checkIsUsedPort();
        if (result.isSuccess() && result.getPortSystemName() != null) {
            prop.setPortForTab(result.getPortSystemName(), currentActiveTab.get());
        }
        saveParameters();
    }

    private void closeComPort() {
        if (getSelectedConnectionType() == ConnectionType.BLE) {
            closeBleConnection();
            updateFolderPicture();
            return;
        }
        addCustomMessage(serialLifecycleService.closePort(currentActiveClientId.get()));
        checkIsUsedPort();
        updateFolderPicture();
    }

    private void startComSearch() {
        if (!(currentPanelDevice instanceof ProtocolComPort)) {
            addCustomMessage("Поиск сетевых адресов доступен только для устройств с адресом");
            return;
        }
        boolean erstevak = currentPanelDevice instanceof ERSTEVAK_MTP4D;
        boolean ect = currentPanelDevice instanceof ECT_TC290;
        if (!erstevak && !ect && !(currentPanelDevice instanceof SlaveAddressable)) {
            addCustomMessage("Поиск сетевых адресов доступен только для устройств с адресом");
            return;
        }
        Object portItem = jcbComPorts.getSelectedItem();
        if (!(portItem instanceof String) || ((String) portItem).isEmpty()) {
            addCustomMessage("Не выбран COM-порт для поиска");
            return;
        }

        ProtocolComPort p = (ProtocolComPort) currentPanelDevice;
        int baud = p.getDefaultBaudRate().getValue();
        int dataBits = p.getDefaultDataBit().getValue();
        int stopBits = p.getDefaultStopBit().getValue();
        int parity = p.getDefaultParity().getValue();
        String portName = ((String) portItem).split(" ")[0];

        if (erstevak) {
            addCustomMessage("Запуск поиска адресов Erstevak: " + portName + ", " + baud + " бод");
            ErstevakSearchDialog dialog = new ErstevakSearchDialog(this, portName, baud, dataBits, stopBits, parity);
            dialog.startSearch();
            dialog.setVisible(true);

            List<ErstevakSearchDialog.FoundDevice> found = dialog.getFoundDevices();
            if (found.isEmpty()) {
                addCustomMessage("Устройства не найдены");
                return;
            }
            ErstevakSearchDialog.FoundDevice first = found.get(0);
            jtfPrefToSend.setText(first.formattedAddress());
            applySlaveAddressFromPrefix();
            addCustomMessage("Найдено устройств: " + found.size() + ". Адрес: " + first.formattedAddress());
            return;
        }

        if (ect) {
            addCustomMessage("Запуск поиска адресов ECT_TC290: " + portName + ", " + baud + " бод");
            EctTc290SearchDialog dialog = new EctTc290SearchDialog(this, portName, baud, dataBits, stopBits, parity);
            dialog.startSearch();
            dialog.setVisible(true);

            List<EctTc290SearchDialog.FoundDevice> found = dialog.getFoundDevices();
            if (found.isEmpty()) {
                addCustomMessage("Устройства не найдены");
                return;
            }
            EctTc290SearchDialog.FoundDevice first = found.get(0);
            jtfPrefToSend.setText(first.formattedAddress());
            applySlaveAddressFromPrefix();
            addCustomMessage("Найдено устройств: " + found.size() + ". Адрес: " + first.formattedAddress());
            return;
        }

        addCustomMessage("Запуск поиска адресов: " + portName + ", " + baud + " бод");
        IgmModbusSearchDialog dialog = new IgmModbusSearchDialog(this, portName, baud, dataBits, stopBits, parity);
        dialog.startSearch();
        dialog.setVisible(true);

        List<IgmModbusSearchDialog.FoundDevice> found = dialog.getFoundDevices();
        if (found.isEmpty()) {
            addCustomMessage("Устройства не найдены");
            return;
        }
        IgmModbusSearchDialog.FoundDevice first = found.get(0);
        jtfPrefToSend.setText(String.valueOf(first.address));
        applySlaveAddressFromPrefix();
        addCustomMessage("Найдено устройств: " + found.size() + ". Адрес: " + first.address);
    }

    private void updateDevName() {
        connectionSettingsService.setDeviceName(currentActiveClientId.get(), jtfDevName.getText());
        String name = jtfDevName.getText();
        if (name != null && name.length() > 1) {
            // Имя хранится длинным (до DEVICE_NAME_LIMIT), во вкладку выводится свёрнутым:
            // "ThermocameraTT5166" -> "The…66" (лимит — v2-настройка tabNameLimit)
            jtpDevicesTerminal.setTitleAt(currentActiveTab.get(),
                    DeviceNameShortener.shortenForTab(name, prop.getTabNameLimit()));
        }
    }

    private void updateParity() {
        connectionSettingsService.updateParity(currentActiveClientId.get(), jcbParity.getSelectedIndex());
    }

    private void updateBaudRate() {
        connectionSettingsService.updateBaudRate(currentActiveClientId.get(), jcbBaudRate.getSelectedIndex());
    }

    private void updateStopBit() {
        connectionSettingsService.updateStopBits(currentActiveClientId.get(), jcbStopBit.getSelectedIndex());
    }

    private void updateDataBits() {
        connectionSettingsService.updateDataBits(currentActiveClientId.get(), jcbDataBits.getSelectedIndex());
    }

    private void updateStringEndian() {
        int index = jcbComStringEndian.getSelectedIndex();
        if (index < 0 || index >= StringEndianList.values().length) {
            return;
        }
        int clientId = currentActiveClientId.get();
        connectionSettingsService.updateStringEndian(clientId, index);
        StringEndianList endian = StringEndianList.values()[index];
        if (currentPanelDevice != null) {
            currentPanelDevice.setStrEndian(endian);
        }
        if (getSelectedConnectionType() == ConnectionType.COM) {
            pollingService.updateStringEndian(clientId, index);
        }
        log.info("Терминатор строки для вкладки {}: {}", clientId, endian);
    }

    /** Если для вкладки терминатор ещё не задан — берём типовой у протокола. */
    private void applyStringEndianFromState(SomeDevice device, int clientId) {
        if (device == null) {
            return;
        }
        StringEndianList[] values = StringEndianList.values();
        int index = leftPanState.getStringEndian(clientId);
        if (index < 0 || index >= values.length) {
            index = StringEndianList.indexOf(device.getStrEndian());
            if (index < 0) {
                index = StringEndianList.CR_LF.ordinal();
            }
            leftPanState.setStringEndian(clientId, index);
        }
        device.setStrEndian(values[index]);
        if (jcbComStringEndian.getSelectedIndex() != index) {
            jcbComStringEndian.setSelectedIndex(index);
        }
    }

    private void updateProtocol() {
        leftPanState.setProtocol(currentActiveClientId.get(), jcbProtocol.getSelectedIndex());

        if (!(jpSendInput.getLayout() instanceof BorderLayout)) {
            jpSendInput.setLayout(new BorderLayout());
        }

        String protocolId = BuiltInProtocolFactory.idAt(jcbProtocol.getSelectedIndex());
        if (!protocolId.isBlank()) {
            SomeDevice device = getCurrentProtocolDevice();
            if (device == null) {
                currentPanelDevice = null;
                return;
            }
            currentPanelDevice = device;
            applyStringEndianFromState(device, currentActiveClientId.get());
            jbComSearch.setEnabled("ERSTEVAK_MTP4D".equals(protocolId)
                    || device instanceof SlaveAddressable);

            if (device instanceof TemplatedAscii) {
                showTemplatedAsciiPanel(device);
            } else if (!device.isASCII()) {
                showNonAsciiPanel(device);
            } else {
                showAsciiPanel();
            }

            if (device instanceof SlaveAddressable) {
                jtfPrefToSend.setEnabled(true);
                jtfPrefToSend.setToolTipText("Сетевой адрес устройства (1-247)");
                applySlaveAddressFromPrefix();
            } else {
                jtfPrefToSend.setToolTipText(null);
            }
        } else {
            currentPanelDevice = null;
        }
    }

    private void showExtendetAsciiPanel(SomeDevice device) {
        int protocolIndex = jcbProtocol.getSelectedIndex();
        if (commandListVisible && commandListCache.containsKey(protocolIndex)
                && jpNonAsciCommandListPanel.getParent() == jpSendInput) {
            return;
        }

        jpSendInput.removeAll();
        jpNonAsciCommandListPanel.setLayout(new BorderLayout());

        JScrollPane scrollPane = commandListCache.get(protocolIndex);
        if (scrollPane == null) {
            scrollPane = buildCommandList(device);
            commandListCache.put(protocolIndex, scrollPane);
        }

        jpNonAsciCommandListPanel.removeAll();
        jpNonAsciCommandListPanel.add(scrollPane, BorderLayout.CENTER);

        jpSendInput.add(jpNonAsciCommandListPanel, BorderLayout.CENTER);
        jpSendInput.add(jpAsciiInput, BorderLayout.SOUTH);

        jpNonAsciCommandListPanel.setMinimumSize(new Dimension(0, 0));
        int rows = 0;
        if (device.getCommandListClass() != null
                && device.getCommandListClass().getCommandPool() != null) {
            rows = device.getCommandListClass().getCommandPool().size();
        }
        int listHeight = Math.min(220, Math.max(80, rows * 42 + 10));
        jpNonAsciCommandListPanel.setPreferredSize(new Dimension(0, listHeight));
        setSendInputPreferredHeight(listHeight + jpAsciiInput.getPreferredSize().height + 10);
        commandListVisible = true;

        jpSendInput.revalidate();
        jpSendInput.repaint();
    }

    private JScrollPane buildCommandList(SomeDevice device) {
        HashMap<String, SingleCommand> commandList = device.getCommandListClass().getCommandPool();

        JPanel mainPanel = new JPanel();
        mainPanel.setLayout(new BoxLayout(mainPanel, BoxLayout.Y_AXIS));

        for (Map.Entry<String, SingleCommand> entry : commandList.entrySet()) {

            JPanel commandPanel = new JPanel(new FlowLayout(FlowLayout.LEFT));
            commandPanel.setBorder(BorderFactory.createEmptyBorder(5, 5, 5, 5));

            JLabel commandLabel = new JLabel(wrapCommandHint(entry.getValue().getDescription()));
            commandLabel.setToolTipText(entry.getValue().getDescription());
            commandPanel.add(commandLabel);

            List<ArgumentDescriptor> arguments = entry.getValue().getArguments();
            Map<String, JTextField> argsInput = new ConcurrentHashMap<>();
            Map<String, Object> argsValue = new ConcurrentHashMap<>();
            for (ArgumentDescriptor arg : arguments) {

                JPanel argPanel = new JPanel(new FlowLayout(FlowLayout.LEFT));
                JLabel argLabel = new JLabel(arg.getName());
                JTextField textField = new JTextField(arg.getDefaultValue().toString(), 10);
                argsInput.put(arg.getName(), textField);
                argsValue.put(arg.getName(), 0.0f);
                argPanel.add(argLabel);
                argPanel.add(textField);
                commandPanel.add(argPanel);
            }

            JButton sendButton = new JButton("задать");
            sendButton.setPreferredSize(new Dimension(120, 25));
            sendButton.addActionListener(e -> {
                for (Map.Entry<String, Object> stringObjectEntry : argsValue.entrySet()) {
                    String text = argsInput.get(stringObjectEntry.getKey()).getText();
                    ArgumentDescriptor argDesc = entry.getValue().getArguments().stream()
                            .filter(a -> a.getName().equals(stringObjectEntry.getKey()))
                            .findFirst().orElse(null);
                    if (argDesc != null && argDesc.getType() == String.class) {
                        argsValue.put(stringObjectEntry.getKey(), text);
                    } else {
                        Float argument = 0.0f;
                        try {
                            argument = Float.parseFloat(text);
                            argsValue.put(stringObjectEntry.getKey(), argument);
                        } catch (NumberFormatException ex) {
                            log.warn("Error when parse argument " + ex.getMessage());
                            return;
                        }
                    }
                }

                byte[] cmdForSend = entry.getValue().build(argsValue);
                boolean isTemplatedAscii = device instanceof TemplatedAscii;
                String fieldText = CommandFieldFormatter.toFieldText(cmdForSend, isTemplatedAscii);
                log.info("Set command in input field to " + fieldText
                        + " (hex " + MyUtilities.bytesToHexString(cmdForSend) + ")");
                jtfTextToSend.setText(fieldText);
                leftPanState.setRawCommand(currentActiveClientId.get(), cmdForSend);
                log.info("Saved RAW command: " + MyUtilities.bytesToHexString(cmdForSend));
            });

            commandPanel.add(sendButton);
            mainPanel.add(commandPanel);
            mainPanel.add(new JSeparator(SwingConstants.HORIZONTAL));
        }

        JScrollPane scrollPane = new JScrollPane(mainPanel);
        scrollPane.setVerticalScrollBarPolicy(JScrollPane.VERTICAL_SCROLLBAR_ALWAYS);
        scrollPane.getVerticalScrollBar().setUI(new CustomScrollBarUI());

        scrollPane.setPreferredSize(new Dimension(0, 100));
        return scrollPane;
    }

    /**
     * HTML-обёртка, чтобы длинные протокольные подсказки не разъезжались в одну строку.
     */
    private static String wrapCommandHint(String text) {
        if (text == null || text.isBlank()) {
            return "<html></html>";
        }
        String escaped = text
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;");
        return "<html><div style='width:280px'>" + escaped + "</div></html>";
    }

    private void showTemplatedAsciiPanel(SomeDevice device) {
        jtfTextToSend.setEnabled(true);
        jtfPrefToSend.setEnabled(true);

        showExtendetAsciiPanel(device);
    }

    private void showNonAsciiPanel(SomeDevice device) {
        jtfTextToSend.setEnabled(false);
        jtfPrefToSend.setEnabled(false);

        showExtendetAsciiPanel(device);
    }

    private void setSendInputPreferredHeight(int height) {
        jpSendInput.setPreferredSize(new Dimension(0, height));
        Container parent = jpSendInput.getParent();
        if (parent != null) {
            parent.revalidate();
        }
    }

    private void logLayoutSnapshot(String reason) {
        String snapshot = "frame=" + getWidth() + "x" + getHeight()
                + " | history=" + jpTerminalHistory.getWidth() + "x" + jpTerminalHistory.getHeight()
                + " sendInput=" + jpSendInput.getWidth() + "x" + jpSendInput.getHeight()
                + " pref=" + jpSendInput.getPreferredSize().width + "x" + jpSendInput.getPreferredSize().height
                + " min=" + jpSendInput.getMinimumSize().width + "x" + jpSendInput.getMinimumSize().height
                + " | nonAsci=" + jpNonAsciCommandListPanel.getWidth() + "x" + jpNonAsciCommandListPanel.getHeight()
                + " ascii=" + jpAsciiInput.getWidth() + "x" + jpAsciiInput.getHeight()
                + " cmdField=" + jtfTextToSend.getWidth() + "x" + jtfTextToSend.getHeight()
                + " | logPanel=" + jpTerminalLogPanel.getWidth() + "x" + jpTerminalLogPanel.getHeight()
                + " tabs=" + jtpDevicesTerminal.getWidth() + "x" + jtpDevicesTerminal.getHeight();
        if (snapshot.equals(lastLayoutSnapshot)) {
            return;
        }
        lastLayoutSnapshot = snapshot;
        log.info("[layout:{}] {}", reason, snapshot);
    }

    private void showAsciiPanel() {
        jtfTextToSend.setEnabled(true);
        jtfPrefToSend.setEnabled(true);
        if (!commandListVisible && jpAsciiInput.getParent() == jpSendInput) {
            return;
        }

        jpSendInput.removeAll();

        jpSendInput.add(jpAsciiInput, BorderLayout.CENTER);

        jpNonAsciCommandListPanel.removeAll();
        jpNonAsciCommandListPanel.setPreferredSize(new Dimension(0, 0));
        commandListVisible = false;
        setSendInputPreferredHeight(jpAsciiInput.getPreferredSize().height);

        jpSendInput.revalidate();
        jpSendInput.repaint();
    }

    private void updatePoolDelay() {
        if (getSelectedConnectionType() == ConnectionType.BLE && bleLifecycleService != null) {
            bleLifecycleService.setPoolDelay(currentActiveClientId.get(), getPoolDelayFromGui());
            return;
        }
        pollingService.updatePoolDelay(currentActiveClientId.get(), getPoolDelayFromGui());
    }

    private void updateTextAndSendFromEnter() {
        sendHistory.push(jtfTextToSend.getText());
        updateTextToSend();
        startSend(true);

        if (uiThPool.isShutdown() || uiThPool.isTerminated()) {
            log.info("Перезапуск пула потоков рендера...");
            uiThPool = Executors.newSingleThreadExecutor();
            uiThPool.submit(new RenderThread(this));
        }
    }

    private void updateTextAndSendFromCheckBox() {
        updateTextToSend();
        startSend(false);
        renderData();
    }

    private void updateTextToSend() {
        if (isValidTab()) {
            updateClassFromGui();
            readAndUpdateInputPrefAndCommandValues();
            applySlaveAddressFromPrefix();
            updateRawCommandFromField();
        }
    }

    private void applySlaveAddressFromPrefix() {
        if (!(currentPanelDevice instanceof SlaveAddressable)) {
            return;
        }
        ((SlaveAddressable) currentPanelDevice).setSlaveAddress(parseSlaveAddress(jtfPrefToSend.getText()));
    }

    private static int parseSlaveAddress(String text) {
        if (text == null) {
            return 1;
        }
        String trimmed = text.trim();
        if (trimmed.isEmpty()) {
            return 1;
        }
        try {
            int address = Integer.parseInt(trimmed);
            if (address >= 1 && address <= 247) {
                return address;
            }
        } catch (NumberFormatException ignored) {
        }
        return 1;
    }

    private void updateRawCommandFromField() {
        SomeDevice device = getCurrentProtocolDevice();
        if (device == null || device.isASCII()) {
            return;
        }
        int clientId = currentActiveClientId.get();
        if (clientId < 0 || !leftPanState.containClientId(clientId)) {
            return;
        }
        byte[] raw = tryParseHex(jtfTextToSend.getText());
        if (raw != null) {
            leftPanState.setRawCommand(clientId, raw);
        }
    }

    private SomeDevice getCurrentProtocolDevice() {
        int protocolIndex = jcbProtocol.getSelectedIndex();
        if (protocolIndex != cachedProtocolIndex) {
            cachedProtocolIndex = protocolIndex;
            try {
                cachedProtocolDevice = createDeviceByProtocol(
                        BuiltInProtocolFactory.idAt(protocolIndex), answerStorage);
            } catch (RuntimeException e) {
                log.warn("Не удалось определить устройство протокола по индексу " + protocolIndex + ": " + e.getMessage());
                cachedProtocolDevice = null;
            }
        }
        return cachedProtocolDevice;
    }

    private static byte[] tryParseHex(String text) {
        if (text == null) {
            return null;
        }
        String trimmed = text.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        for (String part : trimmed.split("\\s+")) {
            if (!part.matches("[0-9A-Fa-f]{1,2}")) {
                return null;
            }
        }
        try {
            return MyUtilities.hexStringToBytes(trimmed);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private void updateLogCheckBox() {
        if (getSelectedConnectionType() == ConnectionType.BLE && bleLifecycleService != null) {
            bleLifecycleService.toggleLog(currentActiveClientId.get(), jCbNeedLog.isSelected());
        } else {
            pollingService.toggleLog(currentActiveClientId.get(), jCbNeedLog.isSelected());
        }
        updateFolderPicture();
    }

    private ComDataCollector getComDataCollectorSafe() {
        return pollingService.getCollector(currentActiveTab.get(), leftPanState.getSize());
    }

    private boolean isValidTab() {
        return currentActiveTab.get() <= leftPanState.getSize() && currentActiveTab.get() >= 0;
    }

    private int getPoolDelayFromGui() {
        try {
            return Integer.parseInt(jtfPoolDelay.getText());
        } catch (NumberFormatException e) {
            jtfPoolDelay.setText(String.valueOf(DEFAULT_POOL_DELAY));
            return DEFAULT_POOL_DELAY;
        }
    }

    public void startSend(boolean isBtn) {
        saveParameters();
        if (getSelectedConnectionType() == ConnectionType.BLE && bleLifecycleService != null) {
            BleDeviceEntry entry = bleParamForm != null ? bleParamForm.getSelectedDevice() : null;
            String address = entry != null ? entry.getAddress() : getSavedBleAddress();
            bleLifecycleService.open(currentActiveClientId.get(), address,
                    getCurrProtocolSelection(), getNeedPoolState(), isBtn, getCurrPoolDelay());
            refreshBleButtons();
            updateFolderPictureMethod();
            return;
        }
        PollingService.StartSendResult result = pollingService.startPolling(
                currentActiveClientId.get(), getCurrComSelection(), getCurrProtocolSelection(),
                getNeedPoolState(), isBtn, getCurrPoolDelay());
        if (!result.isSuccess()) {
            addCustomMessage(result.getErrorMessage());
        }
        updateFolderPictureMethod();
    }

    private void updateComPortSelectorFromProp() {
        if (prop == null || prop.getPorts() == null || prop.getPorts().length <= currentActiveTab.get()) {
            return;
        }
        String savedPort = prop.getPorts()[currentActiveTab.get()];
        if (savedPort == null) {
            return;
        }
        int portNumber = serialLifecycleService.getOpenedPortIndex(currentActiveClientId.get());
        if (portNumber < 0 && leftPanState.getComPortComboNumber(currentActiveClientId.get()) != 0) {
            portNumber = leftPanState.getComPortComboNumber(currentActiveClientId.get());
        }
        if (portNumber < 0) {
            portNumber = serialLifecycleService.findPortIndexBySystemName(savedPort);
        }
        if (portNumber >= 0 && portNumber < jcbComPorts.getItemCount()) {
            jcbComPorts.setSelectedIndex(portNumber);
        }
    }

    private int checkAndCreateGuiStateClass() {
        return connectionSettingsService.ensureClientId(currentActiveTab.get());
    }

    /**
     * Правка из веб пишет в общее состояние. Обновляем открытую вкладку терминала,
     * чтобы комбо и карточка типа связи совпали с моделью.
     */
    private void onRemoteConnectionSettingsChanged(int clientId) {
        pendingLeftPanelClients.add(clientId);
        if (!leftPanelRefreshQueued.compareAndSet(false, true)) {
            return;
        }
        SwingUtilities.invokeLater(this::refreshActiveLeftPanelFromPending);
    }

    private void refreshActiveLeftPanelFromPending() {
        leftPanelRefreshQueued.set(false);
        List<Integer> batch = new ArrayList<>(pendingLeftPanelClients);
        pendingLeftPanelClients.removeAll(batch);
        if (tabManager != null) {
            tabManager.updateTabTitles();
        }
        Integer matched = matchingActiveClient(batch);
        if (guiStateManager == null || matched == null) {
            return;
        }
        currentActiveClientId.set(matched);
        try {
            updateGuiFromClass();
        } finally {
            alignComPortCombo();
            checkIsUsedPort();
            syncLogCheckbox();
        }
    }

    /** Активная вкладка, даже если кэш clientId устарел после пересоздания пары. */
    private Integer matchingActiveClient(List<Integer> batch) {
        int activeId = currentActiveClientId.get();
        int tab = currentActiveTab.get();
        Integer tabOwner = null;
        for (Integer id : batch) {
            if (id == null) {
                continue;
            }
            if (id == activeId) {
                return id;
            }
            if (leftPanState != null && leftPanState.findTabNumberByClientId(id) == tab) {
                tabOwner = id;
            }
        }
        return tabOwner;
    }

    /**
     * Комбо Swing и веб хранят индекс, а снимок портов между ними может
     * переставиться. Выбираем по системному имени и пересобираем список
     * из текущего снимка, без нового опроса ОС.
     */
    private void alignComPortCombo() {
        if (jcbComPorts == null || serialLifecycleService == null) {
            return;
        }
        int clientId = currentActiveClientId.get();
        String wanted = openedPortSystemName(clientId);
        if (wanted == null) {
            wanted = snapshotNameAtStoredIndex(clientId);
        }
        if (wanted == null) {
            return;
        }
        List<SerialLifecycleService.PortInfo> snapshot = serialLifecycleService.snapshotPorts();
        Object selected = jcbComPorts.getSelectedItem();
        boolean selectedMatches = selected instanceof String
                && portLabelMatches((String) selected, wanted);
        if (!selectedMatches || !comboMatchesSnapshot(snapshot) || portNameMissing(snapshot, wanted)) {
            if (portNameMissing(snapshot, wanted)) {
                snapshot = serialLifecycleService.listPorts();
            }
            refillComPortCombo(snapshot);
        }
        selectPortByName(wanted);
    }

    private String openedPortSystemName(int clientId) {
        if (anyPoolService == null) {
            return null;
        }
        ComDataCollector collector = anyPoolService.findComDataCollectorByClientId(clientId);
        if (collector == null || collector.getComPort() == null) {
            return null;
        }
        String name = collector.getComPort().getSystemPortName();
        return name == null || name.isBlank() ? null : name;
    }

    private String snapshotNameAtStoredIndex(int clientId) {
        if (leftPanState == null) {
            return null;
        }
        int index = leftPanState.getComPortComboNumber(clientId);
        for (SerialLifecycleService.PortInfo port : serialLifecycleService.snapshotPorts()) {
            if (port.index() == index) {
                return port.systemName();
            }
        }
        return null;
    }

    private boolean comboMatchesSnapshot(List<SerialLifecycleService.PortInfo> snapshot) {
        if (jcbComPorts.getItemCount() != snapshot.size()) {
            return false;
        }
        for (int i = 0; i < snapshot.size(); i++) {
            if (!portLabel(snapshot.get(i)).equals(jcbComPorts.getItemAt(i))) {
                return false;
            }
        }
        return true;
    }

    private void refillComPortCombo(List<SerialLifecycleService.PortInfo> ports) {
        jcbComPorts.removeAllItems();
        for (SerialLifecycleService.PortInfo port : ports) {
            jcbComPorts.addItem(portLabel(port));
        }
    }

    private void selectPortByName(String systemName) {
        for (int i = 0; i < jcbComPorts.getItemCount(); i++) {
            if (!portLabelMatches(jcbComPorts.getItemAt(i), systemName)) {
                continue;
            }
            if (jcbComPorts.getSelectedIndex() != i) {
                jcbComPorts.setSelectedIndex(i);
            }
            return;
        }
    }

    private static String portLabel(SerialLifecycleService.PortInfo port) {
        return port.systemName() + " (" + port.description() + ")";
    }

    /** «COM5» не совпадает с «COM50»: после имени нужен пробел, скобка или конец строки. */
    private static boolean portLabelMatches(String label, String systemName) {
        if (label == null || systemName == null || systemName.isEmpty()) {
            return false;
        }
        if (label.equalsIgnoreCase(systemName)) {
            return true;
        }
        return label.regionMatches(true, 0, systemName + " ", 0, systemName.length() + 1)
                || label.regionMatches(true, 0, systemName + "(", 0, systemName.length() + 1);
    }

    private static boolean portNameMissing(List<SerialLifecycleService.PortInfo> snapshot, String name) {
        for (SerialLifecycleService.PortInfo port : snapshot) {
            if (name.equalsIgnoreCase(port.systemName())) {
                return false;
            }
        }
        return true;
    }

    private void updateGuiFromClass() {
        guiStateManager.updateGuiFromModel(
                jcbDataBits, jcbParity, jcbStopBit,
                jcbBaudRate, jcbProtocol, jtfTextToSend,
                jtfPrefToSend, jtfDevName
        );
        syncStringEndianCombo();
        applyConnectionTypeFromModel();
    }

    private void syncLogCheckbox() {
        if (jCbNeedLog == null || anyPoolService == null) {
            return;
        }
        ComDataCollector collector = anyPoolService.findComDataCollectorByClientId(
                currentActiveClientId.get());
        if (collector == null) {
            return;
        }
        boolean logged = collector.isNeedLog(currentActiveClientId.get());
        if (jCbNeedLog.isSelected() != logged) {
            jCbNeedLog.setSelected(logged);
        }
    }

    private void syncStringEndianCombo() {
        int clientId = currentActiveClientId.get();
        int index = leftPanState.getStringEndian(clientId);
        if (index >= 0 && index < StringEndianList.values().length
                && jcbComStringEndian.getSelectedIndex() != index) {
            jcbComStringEndian.setSelectedIndex(index);
        }
    }

    private void updateClassFromGui() {
        guiStateManager.updateModelFromGui(
                jcbParity, jcbDataBits, jcbStopBit,
                jcbBaudRate, jcbProtocol, jtfTextToSend,
                jtfPrefToSend, jtfDevName
        );
    }

    private void readAndUpdateInputPrefAndCommandValues() {
        if (leftPanState.containClientId(currentActiveClientId.get())) {
            if (getSelectedConnectionType() == ConnectionType.BLE && bleLifecycleService != null) {
                bleLifecycleService.updateCommand(currentActiveClientId.get(),
                        leftPanState.getPrefix(currentActiveClientId.get()),
                        leftPanState.getCommand(currentActiveClientId.get()));
            } else {
                pollingService.updateCommand(currentActiveClientId.get(),
                        leftPanState.getPrefix(currentActiveClientId.get()),
                        leftPanState.getCommand(currentActiveClientId.get()));
            }
            saveParameters();
        }
    }

    private void checkIsUsedPort() {
        if (getSelectedConnectionType() == ConnectionType.BLE) {
            refreshBleButtons();
            updateFolderPictureMethod();
            return;
        }
        int clientId = clientIdForActiveTab();
        SerialLifecycleService.PortStatus status = serialLifecycleService.checkPortStatus(
                getCurrComSelection(), currentActiveTab.get());
        boolean mine = serialLifecycleService.isClientPortOpen(clientId);
        boolean openHere = mine || status.isPortInUse() || selectedComboIsOpenPort();

        jCbNeedPool.setEnabled(openHere);
        jbTerminalSend.setEnabled(openHere);
        jbComOpen.setEnabled(!openHere);
        jcbProtocol.setEnabled(!openHere);
        jbComClose.setEnabled(openHere);

        if (status.getWarningMessage() != null && !mine) {
            addCustomMessage(status.getWarningMessage());
            jbComClose.setEnabled(false);
            jbComOpen.setEnabled(false);
            jcbProtocol.setEnabled(false);
        }
        updateFolderPictureMethod();
    }

    /** Индекс комбо мог остаться чужим, а выбранная строка — уже открытый порт этой вкладки. */
    private boolean selectedComboIsOpenPort() {
        if (jcbComPorts == null) {
            return false;
        }
        Object item = jcbComPorts.getSelectedItem();
        if (!(item instanceof String)) {
            return false;
        }
        return portLabelMatches((String) item, openedPortSystemName(currentActiveClientId.get()));
    }

    /** clientId видимой вкладки. Кэш после веб-события может указывать на другую вкладку. */
    private int clientIdForActiveTab() {
        int mapped = leftPanState == null
                ? -1
                : leftPanState.findClientIdByTabNumber(currentActiveTab.get());
        if (mapped >= 0) {
            currentActiveClientId.set(mapped);
            return mapped;
        }
        return currentActiveClientId.get();
    }

    private int getCurrComSelection() {
        return jcbComPorts.getSelectedIndex();
    }

    private int getCurrProtocolSelection() {
        return jcbProtocol.getSelectedIndex();
    }

    private boolean getNeedPoolState() {
        return jCbNeedPool.isSelected();
    }

    private int getCurrPoolDelay() {
        int poolDelay = 10000;
        try {
            poolDelay = Integer.parseInt(jtfPoolDelay.getText());
        } catch (Exception e1) {
            jtfPoolDelay.setText("10000");
        }
        return poolDelay;
    }

    public void addCustomMessage(String str) {
        Document doc = logDataTransferJtextPanelsMap.get(currentActiveClientId.get()).getDocument();
        str = MyUtilities.CUSTOM_FORMATTER.format(LocalDateTime.now()) + ":\t" + str + "\n";
        try {
            doc.insertString(doc.getLength(), str, null);
        } catch (BadLocationException ex) {

        }
        logDataTransferJtextPanelsMap.get(currentActiveClientId.get()).setCaretPosition(doc.getLength());
    }

    private void onLogFileStarted(int clientId) {
        SwingUtilities.invokeLater(() -> {
            if (clientId != currentActiveClientId.get()) {
                return;
            }
            lastFolderState = null;
            updateFolderPictureMethod();
        });
    }

    public void updateFolderPicture() {
        if (!initialCalls) {
            updateFolderPictureMethod();
        }
    }

    public void updateFolderPictureMethod() {
        ComDataCollector cdc = anyPoolService.findComDataCollectorByClientId(currentActiveClientId.get());
        String newState;

        if (cdc != null) {
            DeviceLogger currentLogger = cdc.getLogger(currentActiveClientId.get());
            if (currentLogger != null) {
                newState = "open:" + currentLogger.getLogFileCSV();
            } else {
                newState = "not_started";
            }
        } else {
            newState = "not_available";
        }

        if (newState.equals(lastFolderState)) {
            return;
        }
        lastFolderState = newState;

        FolderPictureForLog fpg = new FolderPictureForLog();
        jpFolderIconPanel.setLayout(new BoxLayout(jpFolderIconPanel, BoxLayout.Y_AXIS));
        jpFolderIconPanel.removeAll();

        JPanel btnPane;
        if (cdc != null && cdc.getLogger(currentActiveClientId.get()) != null) {
            btnPane = fpg.getPicContainer("Open", true, true, cdc.getLogger(currentActiveClientId.get()).getLogFileCSV());
        } else if (cdc != null) {
            btnPane = fpg.getPicContainer("Not available", true, false, null);
        } else {
            btnPane = fpg.getPicContainer("Not available", false, false, null);
        }

        jpFolderIconPanel.add(btnPane);
        jpFolderIconPanel.revalidate();
        jpFolderIconPanel.repaint();
    }

    public void renderData() {
        if (!SwingUtilities.isEventDispatchThread()) {
            SwingUtilities.invokeLater(this::renderData);
            return;
        }
        Integer clientId = currentActiveClientId.get();
        Document doc = logDataTransferJtextPanelsMap.get(clientId).getDocument();
        final int maxLength = 10_000;

        try {
            int lastPosition = lastReceivedPositionFromStorageMap.getOrDefault(clientId, 0);
            int queueOffsetInt = answerStorage.getQueueOffset(clientId);

            if (lastPosition < queueOffsetInt) {
                lastPosition = queueOffsetInt;
                lastReceivedPositionFromStorageMap.put(clientId, lastPosition);
            }

            TabAnswerPart an = answerStorage.getAnswersQueForTab(lastPosition, clientId, true);

            if (an.getAnswerPart() == null || an.getAnswerPart().isEmpty()) {

                return;
            }

            lastReceivedPositionFromStorageMap.put(clientId, an.getPosition());

            trimOldestLogRecords(doc, an.getAnswerPart().length(), maxLength);
            doc.insertString(doc.getLength(), an.getAnswerPart(), null);

            logDataTransferJtextPanelsMap.get(clientId).setCaretPosition(doc.getLength());

        } catch (BadLocationException ex) {
            log.warn("Произошло исключение при рендере окна: " + ex.getMessage());
        }
    }

    private void trimOldestLogRecords(Document doc, int incomingLength, int maxLength) throws BadLocationException {
        if (doc.getLength() + incomingLength <= maxLength) {
            return;
        }
        String current = doc.getText(0, doc.getLength());
        String kept = TerminalLogTrimmer.fit(
                current,
                incomingLength,
                maxLength,
                TerminalLogTrimmer.OLDEST_RECORDS_TO_DROP);
        if (kept.length() == current.length()) {
            return;
        }
        doc.remove(0, doc.getLength());
        if (!kept.isEmpty()) {
            doc.insertString(0, kept, null);
        }
    }

    @Override
    public boolean isEnable() {
        return true;
    }

    public void updateServices(MyProperties newProps, SettingsService newSettingsService, AnyPoolService newService, MainLeftPanelStateCollection leftPanelStateCollection, AnswerStorage newAnswerStorage, GraphDataRepository newGraphDataRepository, SerialLifecycleService newSerialLifecycleService, BleLifecycleService newBleLifecycleService, BleTerminalService newBleTerminalService, HidLifecycleService newHidLifecycleService, HidMonitorService newHidMonitorService, CommandCatalogService newCommandCatalogService, TabRedirectService newTabRedirectService, WebSocketLifecycleService newWebSocketLifecycleService, VegaConsoleService newVegaConsoleService, CustomRulesService newCustomRulesService, Acu10fdService newAcu10fdService, CompositionRoot newRoot) {
        this.root = newRoot;
        this.prop = newProps;
        this.settingsService = newSettingsService;
        this.anyPoolService = newService;
        this.leftPanState = leftPanelStateCollection;
        this.answerStorage = newAnswerStorage;
        this.graphDataRepository = newGraphDataRepository;
        if (menu != null) {
            menu.updateRoot(newRoot);
        }
        this.serialLifecycleService = newSerialLifecycleService;
        this.bleLifecycleService = newBleLifecycleService;
        this.bleTerminalService = newBleTerminalService;
        this.hidLifecycleService = newHidLifecycleService;
        this.hidMonitorService = newHidMonitorService;
        this.commandCatalogService = newCommandCatalogService;
        this.tabRedirectService = newTabRedirectService;
        this.webSocketLifecycleService = newWebSocketLifecycleService;
        this.vegaConsoleService = newVegaConsoleService;
        this.customRulesService = newCustomRulesService;
        this.acu10fdService = newAcu10fdService;
        if (bleLifecycleService != null) {
            bleLifecycleService.setLogFileStartedListener(this::onLogFileStarted);
            bleLifecycleService.setMessageListener(this::addBleMessage);
        }
        rebindConnectionSettingsListener();
    }

    /**
     * После смены профиля Spring отдаёт новый {@link ConnectionSettingsService}.
     * Слушатель на старом бине веб больше не зовёт.
     */
    private void rebindConnectionSettingsListener() {
        if (Main.activeContext() == null) {
            return;
        }
        ConnectionSettingsService fresh;
        try {
            fresh = Main.activeContext().getBean(ConnectionSettingsService.class);
        } catch (RuntimeException ex) {
            log.warn("Не удалось взять ConnectionSettingsService после перезапуска: {}", ex.getMessage());
            return;
        }
        if (fresh == null || fresh == connectionSettingsService) {
            return;
        }
        connectionSettingsService = fresh;
        connectionSettingsService.addChangeListener(this::onRemoteConnectionSettingsChanged);
    }

    private void saveParameters() {
        log.debug("Обновление файла настроек со вкладки" + currentActiveTab + " и ИД клиента " + currentActiveClientId.get());
        prop.setLastLeftPanel(leftPanState);
        prop.setLogLevel(
                ((Logger) LoggerFactory.getLogger(
                        org.slf4j.Logger.ROOT_LOGGER_NAME)).getLevel());
        prop.setTabCounter(currentTabCount.get());
        prop.setIdentAndTabBounding(answerStorage.getDeviceTabPair());

    }

    private void handleWindowCloseRequest() {
        if (!closeRequested.compareAndSet(false, true)) {
            log.debug("Повторный запрос закрытия окна проигнорирован");
            return;
        }
        log.debug("Начинаю закрытие окна: сохраняю настройки и останавливаю службы");

        // Close UI immediately so the window never "hangs" on X.
        try {
            setVisible(false);
            dispose();
        } catch (RuntimeException ex) {
            log.warn("Ошибка при скрытии окна во время закрытия", ex);
        }

        Thread shutdownThread = new Thread(() -> {
            try {
                saveParameters();
            } catch (RuntimeException ex) {
                log.warn("Ошибка сохранения настроек при закрытии", ex);
            }
            try {
                anyPoolService.shutDownComDataCollectorThreadPool();
            } catch (RuntimeException ex) {
                log.warn("Ошибка остановки пула при закрытии", ex);
            }
            try {
                uiThPool.shutdownNow();
            } catch (RuntimeException ex) {
                log.warn("Ошибка остановки UI-пула при закрытии", ex);
            }
            log.info("Завершение приложения после закрытия окна (активная вкладка={})", currentActiveTab.get());
            System.exit(0);
        }, "app-shutdown");
        shutdownThread.setDaemon(false);
        shutdownThread.start();
    }

    /**
     * Method generated by IntelliJ IDEA GUI Designer
     * >>> IMPORTANT!! <<<
     * DO NOT edit this method OR call it in your code!
     *
     * @noinspection ALL
     */
    private void $$$setupUI$$$() {
        jpMainPanel = new JPanel();
        jpMainPanel.setLayout(new FormLayout("fill:d:grow", "center:d:grow"));
        Font jpMainPanelFont = UIManager.getFont("Tree.font");
        if (jpMainPanelFont != null) jpMainPanel.setFont(jpMainPanelFont);
        jpMainPanel.setMaximumSize(new Dimension(-1, -1));
        jpMainPanel.setMinimumSize(new Dimension(530, 120));
        jpMainPanel.setPreferredSize(new Dimension(800, 650));
        final JPanel panel1 = new JPanel();
        panel1.setLayout(new FormLayout("fill:d:grow,left:4dlu:noGrow,fill:d:grow", "center:d:grow,top:4dlu:noGrow,center:max(d;4px):noGrow,top:4dlu:noGrow,center:max(d;4px):noGrow,top:4dlu:noGrow,center:max(d;4px):noGrow,top:4dlu:noGrow,center:max(d;4px):noGrow"));
        CellConstraints cc = new CellConstraints();
        jpMainPanel.add(panel1, cc.xy(1, 1, CellConstraints.FILL, CellConstraints.FILL));
        jpTerminalHistory = new JPanel();
        jpTerminalHistory.setLayout(new FormLayout("fill:d:grow", "center:max(d;4px):noGrow,center:d:grow"));
        jpTerminalHistory.setPreferredSize(new Dimension(8000, 75));
        panel1.add(jpTerminalHistory, cc.xywh(3, 1, 1, 5, CellConstraints.FILL, CellConstraints.FILL));
        jpSendInput = new JPanel();
        jpSendInput.setLayout(new BorderLayout(0, 0));
        jpSendInput.setMinimumSize(new Dimension(450, 70));
        jpSendInput.setPreferredSize(new Dimension(450, 70));
        jpTerminalHistory.add(jpSendInput, cc.xy(1, 1, CellConstraints.FILL, CellConstraints.FILL));
        jpNonAsciCommandListPanel = new JPanel();
        jpNonAsciCommandListPanel.setLayout(new FormLayout("fill:d:grow", "center:d:grow"));
        jpNonAsciCommandListPanel.setMaximumSize(new Dimension(700, 200));
        jpNonAsciCommandListPanel.setMinimumSize(new Dimension(0, 100));
        jpNonAsciCommandListPanel.setPreferredSize(new Dimension(0, 200));
        jpSendInput.add(jpNonAsciCommandListPanel, BorderLayout.WEST);
        jpAsciiInput = new JPanel();
        jpAsciiInput.setLayout(new GridLayoutManager(2, 3, new Insets(0, 0, 0, 0), -1, -1));
        jpAsciiInput.setMinimumSize(new Dimension(450, 75));
        jpAsciiInput.setOpaque(true);
        jpAsciiInput.setPreferredSize(new Dimension(450, 75));
        jpSendInput.add(jpAsciiInput, BorderLayout.CENTER);
        jtfPrefToSend = new JTextField();
        jtfPrefToSend.setPreferredSize(new Dimension(60, 40));
        jtfPrefToSend.setText("");
        jpAsciiInput.add(jtfPrefToSend, new GridConstraints(1, 0, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_WANT_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_WANT_GROW, new Dimension(10, 35), new Dimension(40, 35), new Dimension(80, 35), 0, false));
        jbTerminalSend = new JButton();
        jbTerminalSend.setMargin(new Insets(0, 0, 0, 0));
        jbTerminalSend.setText("Отправить");
        jpAsciiInput.add(jbTerminalSend, new GridConstraints(1, 2, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_NONE, 1, GridConstraints.SIZEPOLICY_FIXED, new Dimension(-1, 35), new Dimension(-1, 35), new Dimension(-1, 35), 0, false));
        jtfTextToSend = new JTextField();
        jtfTextToSend.setMargin(new Insets(2, 9, 2, 6));
        jtfTextToSend.setPreferredSize(new Dimension(100, 40));
        jtfTextToSend.setText("M^");
        jpAsciiInput.add(jtfTextToSend, new GridConstraints(1, 1, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_WANT_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_WANT_GROW, new Dimension(25, 35), new Dimension(900, 35), new Dimension(-1, 35), 0, false));
        final JLabel label1 = new JLabel();
        label1.setText("Адрес");
        jpAsciiInput.add(label1, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        final JLabel label2 = new JLabel();
        label2.setText("Команда");
        jpAsciiInput.add(label2, new GridConstraints(0, 1, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        jpTerminalLogPanel = new JPanel();
        jpTerminalLogPanel.setLayout(new BorderLayout(0, 0));
        jpTerminalLogPanel.setMinimumSize(new Dimension(450, 40));
        jpTerminalLogPanel.setPreferredSize(new Dimension(450, 100));
        jpTerminalHistory.add(jpTerminalLogPanel, cc.xy(1, 2, CellConstraints.FILL, CellConstraints.FILL));
        jtpDevicesTerminal = new JTabbedPane();
        jpTerminalLogPanel.add(jtpDevicesTerminal, BorderLayout.CENTER);
        jpConnectionSettingsScrollContainer = new JScrollPane();
        jpConnectionSettingsScrollContainer.setMaximumSize(new Dimension(300, 650));
        jpConnectionSettingsScrollContainer.setMinimumSize(new Dimension(300, 100));
        jpConnectionSettingsScrollContainer.setOpaque(false);
        jpConnectionSettingsScrollContainer.setPreferredSize(new Dimension(300, 650));
        panel1.add(jpConnectionSettingsScrollContainer, cc.xy(1, 1, CellConstraints.LEFT, CellConstraints.TOP));
        jpConnectionSettingsScrollContainer.setBorder(BorderFactory.createTitledBorder(BorderFactory.createEmptyBorder(), null, TitledBorder.DEFAULT_JUSTIFICATION, TitledBorder.DEFAULT_POSITION, null, null));
        jpConnectionSettings = new JPanel();
        jpConnectionSettings.setLayout(new BorderLayout(0, 0));
        jpConnectionSettings.setMaximumSize(new Dimension(280, 600));
        jpConnectionSettings.setMinimumSize(new Dimension(280, 600));
        jpConnectionSettings.setPreferredSize(new Dimension(280, 600));
        jpConnectionSettingsScrollContainer.setViewportView(jpConnectionSettings);
        jpConnectionSetup = new JPanel();
        jpConnectionSetup.setLayout(new FormLayout("fill:d:grow", "center:d:grow,top:4dlu:noGrow,center:d:grow,top:4dlu:noGrow,center:d:grow,top:4dlu:noGrow,center:d:grow,top:4dlu:noGrow,center:d:grow,top:4dlu:noGrow,center:max(d;4px):noGrow,top:4dlu:noGrow,center:d:grow,top:4dlu:noGrow,center:d:grow,top:4dlu:noGrow,center:d:grow,top:4dlu:noGrow,center:d:grow,top:4dlu:noGrow,center:d:grow,top:4dlu:noGrow,center:d:grow,top:4dlu:noGrow,center:d:grow,top:4dlu:noGrow,center:d:grow,top:4dlu:noGrow,center:max(d;4px):noGrow"));
        jpConnectionSetup.setEnabled(true);
        jpConnectionSetup.setMaximumSize(new Dimension(280, 500));
        jpConnectionSetup.setMinimumSize(new Dimension(280, 400));
        jpConnectionSetup.setPreferredSize(new Dimension(280, 450));
        jpConnectionSettings.add(jpConnectionSetup, BorderLayout.CENTER);
        jpDataBits = new JPanel();
        jpDataBits.setLayout(new FormLayout("fill:max(d;4px):noGrow,left:4dlu:noGrow,fill:d:grow,left:4dlu:noGrow,fill:max(d;4px):noGrow", "center:d:grow"));
        jpConnectionSetup.add(jpDataBits, cc.xy(1, 3));
        jlbComDataBits = new JLabel();
        jlbComDataBits.setText("Биты данных");
        jpDataBits.add(jlbComDataBits, cc.xy(1, 1));
        jcbDataBits = new JComboBox();
        jcbDataBits.setMaximumSize(new Dimension(150, 32767));
        jcbDataBits.setMinimumSize(new Dimension(150, 30));
        jcbDataBits.setPreferredSize(new Dimension(150, 30));
        jpDataBits.add(jcbDataBits, cc.xy(5, 1));
        jpParity = new JPanel();
        jpParity.setLayout(new FormLayout("fill:max(d;4px):noGrow,left:4dlu:noGrow,fill:d:grow,left:4dlu:noGrow,fill:max(d;4px):noGrow", "center:d:grow"));
        jpConnectionSetup.add(jpParity, cc.xy(1, 5));
        jlbComParity = new JLabel();
        jlbComParity.setText("Чётность");
        jpParity.add(jlbComParity, cc.xy(1, 1));
        jcbParity = new JComboBox();
        jcbParity.setMaximumSize(new Dimension(150, 30));
        jcbParity.setMinimumSize(new Dimension(150, 30));
        final DefaultComboBoxModel defaultComboBoxModel1 = new DefaultComboBoxModel();
        jcbParity.setModel(defaultComboBoxModel1);
        jcbParity.setPreferredSize(new Dimension(150, 30));
        jpParity.add(jcbParity, cc.xy(5, 1));
        jpComStopBit = new JPanel();
        jpComStopBit.setLayout(new FormLayout("fill:max(d;4px):noGrow,left:4dlu:noGrow,fill:d:grow,left:4dlu:noGrow,fill:max(d;4px):noGrow", "center:d:grow"));
        jpConnectionSetup.add(jpComStopBit, cc.xy(1, 7));
        jlbComStopBit = new JLabel();
        jlbComStopBit.setText("Стоп бит");
        jpComStopBit.add(jlbComStopBit, cc.xy(1, 1));
        jcbStopBit = new JComboBox();
        jcbStopBit.setMaximumSize(new Dimension(150, 30));
        jcbStopBit.setMinimumSize(new Dimension(150, 30));
        jcbStopBit.setPreferredSize(new Dimension(150, 30));
        jpComStopBit.add(jcbStopBit, cc.xy(5, 1));
        jpOpenClose = new JPanel();
        jpOpenClose.setLayout(new FormLayout("fill:d:grow,left:4dlu:noGrow,fill:d:grow", "center:d:grow"));
        jpConnectionSetup.add(jpOpenClose, cc.xy(1, 21, CellConstraints.FILL, CellConstraints.DEFAULT));
        jbComOpen = new JButton();
        jbComOpen.setAlignmentY(0.0f);
        jbComOpen.setHideActionText(false);
        jbComOpen.setText("Открыть");
        jpOpenClose.add(jbComOpen, cc.xy(1, 1));
        jbComClose = new JButton();
        jbComClose.setAlignmentY(0.0f);
        jbComClose.setText("Закрыть");
        jpOpenClose.add(jbComClose, cc.xy(3, 1));
        jpComPorts = new JPanel();
        jpComPorts.setLayout(new FormLayout("fill:max(d;4px):noGrow,left:4dlu:noGrow,fill:d:grow,left:4dlu:noGrow,fill:max(d;4px):noGrow", "center:d:grow"));
        jpConnectionSetup.add(jpComPorts, cc.xy(1, 1));
        jlbComPorts = new JLabel();
        jlbComPorts.setText("Порт");
        jpComPorts.add(jlbComPorts, cc.xy(1, 1));
        jcbComPorts = new JComboBox();
        jcbComPorts.setEditable(false);
        jcbComPorts.setMaximumSize(new Dimension(150, 30));
        jcbComPorts.setMinimumSize(new Dimension(150, 30));
        final DefaultComboBoxModel defaultComboBoxModel2 = new DefaultComboBoxModel();
        jcbComPorts.setModel(defaultComboBoxModel2);
        jcbComPorts.setPreferredSize(new Dimension(150, 30));
        jpComPorts.add(jcbComPorts, cc.xy(5, 1));
        jpProtocol = new JPanel();
        jpProtocol.setLayout(new FormLayout("fill:max(d;4px):noGrow,left:4dlu:noGrow,fill:d:grow,left:4dlu:noGrow,fill:max(d;4px):noGrow", "center:d:grow"));
        jpConnectionSetup.add(jpProtocol, cc.xy(1, 13));
        jlbComProtocol = new JLabel();
        jlbComProtocol.setText("Протокол");
        jpProtocol.add(jlbComProtocol, cc.xy(1, 1));
        jcbProtocol = new JComboBox();
        jcbProtocol.setMaximumSize(new Dimension(150, 30));
        jcbProtocol.setMinimumSize(new Dimension(150, 30));
        final DefaultComboBoxModel defaultComboBoxModel3 = new DefaultComboBoxModel();
        jcbProtocol.setModel(defaultComboBoxModel3);
        jcbProtocol.setPreferredSize(new Dimension(150, 30));
        jpProtocol.add(jcbProtocol, cc.xy(5, 1));
        jpNeedPool = new JPanel();
        jpNeedPool.setLayout(new FormLayout("fill:max(d;4px):noGrow,left:4dlu:noGrow,fill:d:grow,left:4dlu:noGrow,fill:max(d;4px):noGrow", "center:d:grow"));
        jpConnectionSetup.add(jpNeedPool, cc.xy(1, 25));
        jCbNeedPool = new JCheckBox();
        jCbNeedPool.setText("Опрос  ");
        jpNeedPool.add(jCbNeedPool, cc.xy(1, 1));
        final JLabel label3 = new JLabel();
        label3.setText("мс");
        jpNeedPool.add(label3, cc.xy(5, 1));
        jtfPoolDelay = new JTextField();
        jtfPoolDelay.setText("1000");
        jpNeedPool.add(jtfPoolDelay, cc.xy(3, 1, CellConstraints.FILL, CellConstraints.DEFAULT));
        jpAddRemove = new JPanel();
        jpAddRemove.setLayout(new FormLayout("fill:d:grow,left:4dlu:noGrow,fill:d:grow", "center:d:grow"));
        jpConnectionSetup.add(jpAddRemove, cc.xy(1, 27, CellConstraints.FILL, CellConstraints.DEFAULT));
        jbAddDev = new JButton();
        jbAddDev.setAlignmentX(0.0f);
        jbAddDev.setAlignmentY(0.0f);
        jbAddDev.setText("Добавить у-во");
        jpAddRemove.add(jbAddDev, cc.xy(1, 1));
        jbRemoveDev = new JButton();
        jbRemoveDev.setAlignmentX(0.0f);
        jbRemoveDev.setAlignmentY(0.0f);
        jbRemoveDev.setAutoscrolls(false);
        jbRemoveDev.setText("Удалить тек.");
        jpAddRemove.add(jbRemoveDev, cc.xy(3, 1));
        final JPanel panel2 = new JPanel();
        panel2.setLayout(new FormLayout("fill:d:grow", "center:d:grow"));
        jpConnectionSetup.add(panel2, cc.xy(1, 19));
        jbComUpdateList = new JButton();
        jbComUpdateList.setHideActionText(false);
        jbComUpdateList.setText("Обновить список портов");
        panel2.add(jbComUpdateList, cc.xy(1, 1));
        final JPanel panel3 = new JPanel();
        panel3.setLayout(new FormLayout("fill:d:grow", "center:d:grow"));
        jpConnectionSetup.add(panel3, cc.xy(1, 23));
        jbComSearch = new JButton();
        jbComSearch.setAlignmentY(0.0f);
        jbComSearch.setAutoscrolls(false);
        jbComSearch.setHideActionText(false);
        jbComSearch.setText("Поиск сетевых адресов");
        panel3.add(jbComSearch, cc.xy(1, 1));
        final JPanel panel4 = new JPanel();
        panel4.setLayout(new FormLayout("fill:max(d;4px):noGrow,left:4dlu:noGrow,fill:d:grow,left:4dlu:noGrow,fill:max(d;4px):noGrow", "center:d:grow"));
        panel4.setEnabled(true);
        jpConnectionSetup.add(panel4, cc.xy(1, 9));
        jlbComBaudRate = new JLabel();
        jlbComBaudRate.setBackground(new Color(-11184811));
        jlbComBaudRate.setText("Скорость   ");
        panel4.add(jlbComBaudRate, cc.xy(1, 1));
        jcbBaudRate = new JComboBox();
        jcbBaudRate.setEnabled(true);
        jcbBaudRate.setMaximumSize(new Dimension(150, 30));
        jcbBaudRate.setMinimumSize(new Dimension(150, 30));
        jcbBaudRate.setPreferredSize(new Dimension(150, 30));
        panel4.add(jcbBaudRate, cc.xy(5, 1));
        final JPanel panel5 = new JPanel();
        panel5.setLayout(new FormLayout("fill:d:grow,left:4dlu:noGrow,fill:d:grow,left:4dlu:noGrow,fill:d:grow", "center:d:grow"));
        jpConnectionSetup.add(panel5, cc.xy(1, 15));
        jCbNeedLog = new JCheckBox();
        jCbNeedLog.setEnabled(true);
        jCbNeedLog.setText("Лог");
        panel5.add(jCbNeedLog, cc.xy(1, 1));
        jCbAutoConnect = new JCheckBox();
        jCbAutoConnect.setEnabled(false);
        jCbAutoConnect.setText("Автоподключение");
        panel5.add(jCbAutoConnect, cc.xy(5, 1));
        jpFolderIconPanel = new JPanel();
        jpFolderIconPanel.setLayout(new GridLayoutManager(1, 1, new Insets(0, 0, 0, 0), -1, -1));
        jpFolderIconPanel.setEnabled(true);
        panel5.add(jpFolderIconPanel, cc.xy(3, 1));
        final JPanel panel6 = new JPanel();
        panel6.setLayout(new FormLayout("fill:d:grow", "center:d:grow"));
        jpConnectionSetup.add(panel6, cc.xy(1, 17));
        jbSetTypicalParametrs = new JButton();
        jbSetTypicalParametrs.setHorizontalTextPosition(0);
        jbSetTypicalParametrs.setText("Задать стандартные параметры");
        jbSetTypicalParametrs.setToolTipText("Задает параметры скорости для выбранного протокола");
        panel6.add(jbSetTypicalParametrs, cc.xy(1, 1));
        cleanTerminalBtn = new JButton();
        cleanTerminalBtn.setText("Очистить терминал");
        jpConnectionSetup.add(cleanTerminalBtn, cc.xy(1, 29));
        jpStringEndian = new JPanel();
        jpStringEndian.setLayout(new FormLayout("fill:max(d;4px):noGrow,left:4dlu:noGrow,fill:d:grow,left:4dlu:noGrow,fill:max(d;4px):noGrow", "center:d:grow"));
        jpConnectionSetup.add(jpStringEndian, cc.xy(1, 11));
        jlbComSytingEndian = new JLabel();
        jlbComSytingEndian.setText("Завершение строки");
        jpStringEndian.add(jlbComSytingEndian, cc.xy(1, 1));
        jcbComStringEndian = new JComboBox();
        jcbComStringEndian.setMaximumSize(new Dimension(150, 32767));
        jcbComStringEndian.setMinimumSize(new Dimension(150, 30));
        jcbComStringEndian.setPreferredSize(new Dimension(150, 30));
        jpStringEndian.add(jcbComStringEndian, cc.xy(5, 1));
        clientSettings = new JPanel();
        clientSettings.setLayout(new FormLayout("fill:d:grow", "center:d:grow,top:4dlu:noGrow,center:d:grow"));
        clientSettings.setMaximumSize(new Dimension(280, 2147483647));
        clientSettings.setMinimumSize(new Dimension(280, 80));
        clientSettings.setPreferredSize(new Dimension(280, 80));
        jpConnectionSettings.add(clientSettings, BorderLayout.NORTH);
        jpConnectionType = new JPanel();
        jpConnectionType.setLayout(new FormLayout("fill:max(d;4px):noGrow,left:4dlu:noGrow,fill:d:grow,left:4dlu:noGrow,fill:max(d;4px):noGrow", "center:d:grow"));
        jpConnectionType.setEnabled(true);
        jpConnectionType.setMaximumSize(new Dimension(250, 2147483647));
        jpConnectionType.setMinimumSize(new Dimension(250, 30));
        jpConnectionType.setPreferredSize(new Dimension(250, 30));
        clientSettings.add(jpConnectionType, cc.xy(1, 1, CellConstraints.FILL, CellConstraints.DEFAULT));
        jlbConnectionType = new JLabel();
        jlbConnectionType.setText("Тип соединения");
        jpConnectionType.add(jlbConnectionType, cc.xy(1, 1));
        jcbConnectionType = new JComboBox();
        jcbConnectionType.setMaximumSize(new Dimension(150, 30));
        jcbConnectionType.setMinimumSize(new Dimension(150, 30));
        final DefaultComboBoxModel defaultComboBoxModel4 = new DefaultComboBoxModel();
        jcbConnectionType.setModel(defaultComboBoxModel4);
        jcbConnectionType.setPreferredSize(new Dimension(150, 30));
        jpConnectionType.add(jcbConnectionType, cc.xy(5, 1));
        clientName = new JPanel();
        clientName.setLayout(new FormLayout("fill:max(d;4px):noGrow,left:4dlu:noGrow,fill:d:grow,left:4dlu:noGrow,fill:max(d;4px):noGrow", "center:d:grow"));
        clientName.setMaximumSize(new Dimension(250, 2147483647));
        clientName.setMinimumSize(new Dimension(250, 30));
        clientName.setPreferredSize(new Dimension(250, 30));
        clientSettings.add(clientName, cc.xy(1, 3));
        devName = new JLabel();
        devName.setText("Имя вкладки");
        clientName.add(devName, cc.xy(1, 1));
        jtfDevName = new JTextField();
        jtfDevName.setMaximumSize(new Dimension(150, 30));
        jtfDevName.setMinimumSize(new Dimension(150, 30));
        jtfDevName.setPreferredSize(new Dimension(150, 30));
        clientName.add(jtfDevName, cc.xy(5, 1));
    }

    /**
     * @noinspection ALL
     */
    public JComponent $$$getRootComponent$$$() {
        return jpMainPanel;
    }

}
