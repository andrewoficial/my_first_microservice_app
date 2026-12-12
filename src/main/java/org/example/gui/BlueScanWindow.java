package org.example.gui;

import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Objects;
import java.util.function.Consumer;
import javax.swing.*;
import javax.swing.table.DefaultTableModel;

import org.example.gui.components.StyledTableFactory;
import org.example.services.uiagnistic.BleLifecycleService;
import org.example.services.uiagnistic.BleTerminalService;

/**
 * Утилита «BLE - устройства»: сканирование эфира, список устройств,
 * NUS-терминал (подключение, ASCII-обмен).
 *
 * <p>Скан/адаптеры — в {@link BleLifecycleService}, сессия NUS — в
 * {@link BleTerminalService}. Окно только рисует состояние и передаёт
 * действия; те же сервисы питают веб-страницу «BLE-устройства».</p>
 */
public class BlueScanWindow extends JFrame {

    private static final Color MUTED = new Color(0x5A6472);
    private static final Color ERROR = new Color(0x8A2F2F);
    private static final Color OK = new Color(0x2F6F4E);
    private static final Color WARN = new Color(0x8A5A1A);

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss.SSS");
    private static final int SCAN_TIMEOUT_MS = 6000;

    private final BleLifecycleService bleLifecycleService;
    private final BleTerminalService bleTerminalService;
    private final Consumer<BleTerminalService.BleLine> lineListener = this::onTerminalLine;
    private final Deque<String> commandHistory = new ArrayDeque<>();

    private final JComboBox<String> adapterComboBox = new JComboBox<>();
    private final JTextArea terminalArea = new JTextArea();
    private final JTextField inputField = new JTextField();
    private final JCheckBox appendCrCheckBox = new JCheckBox("CR (\\r) в конце", true);
    private final JButton scanButton = new JButton("Сканировать");
    private final JButton stopButton = new JButton("Остановить");
    private final JButton connectButton = new JButton("Подключить NUS");
    private final JButton disconnectButton = new JButton("Отключить");
    private final JButton sendButton = new JButton("Отправить");
    private final JLabel summaryLabel = new JLabel("Список ещё не загружен");
    private final JLabel statusLabel = new JLabel("Готово");

    private DefaultTableModel tableModel;
    private JTable deviceTable;
    private String historyCursor = null;
    private String lastStateKey = "";
    private final Timer stateTimer;

    public BlueScanWindow(BleLifecycleService bleLifecycleService,
                          BleTerminalService bleTerminalService) {
        this.bleLifecycleService = Objects.requireNonNull(bleLifecycleService, "bleLifecycleService");
        this.bleTerminalService = Objects.requireNonNull(bleTerminalService, "bleTerminalService");

        setTitle("BLE-устройства");
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setContentPane(buildContent());
        setMinimumSize(new Dimension(900, 600));
        setPreferredSize(new Dimension(1000, 680));

        renderTerminalHistory();
        bleTerminalService.addLineListener(lineListener);
        initBluetooth();
        updateTable();
        updateScanControls();

        stateTimer = new Timer(300, e -> refreshState());
        stateTimer.start();
        refreshState();

        addWindowListener(new java.awt.event.WindowAdapter() {
            @Override
            public void windowClosed(java.awt.event.WindowEvent e) {
                stateTimer.stop();
                bleTerminalService.removeLineListener(lineListener);
                // сессия NUS — общая с вебом, поэтому окно её не рвёт;
                // для этого есть явная кнопка «Отключить».
            }
        });
    }

    // --- построение UI --------------------------------------------------------

    private JPanel buildContent() {
        JPanel root = new JPanel(new BorderLayout(8, 8));
        root.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
        root.add(buildScanPanel(), BorderLayout.NORTH);
        root.add(buildCenter(), BorderLayout.CENTER);
        root.add(buildStatusBar(), BorderLayout.SOUTH);
        return root;
    }

    private JPanel buildScanPanel() {
        JPanel panel = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 6));
        panel.setBorder(BorderFactory.createTitledBorder("Поиск"));

        JLabel adapterLabel = new JLabel("Адаптер:");
        adapterLabel.setForeground(MUTED);
        panel.add(adapterLabel);
        adapterComboBox.setPreferredSize(new Dimension(240, adapterComboBox.getPreferredSize().height));
        panel.add(adapterComboBox);

        JButton refreshAdapters = new JButton("Обновить адаптеры");
        refreshAdapters.addActionListener(e -> initBluetooth());
        panel.add(refreshAdapters);

        scanButton.addActionListener(e -> startScanning());
        panel.add(scanButton);

        stopButton.setEnabled(false);
        stopButton.addActionListener(e -> stopScanning());
        panel.add(stopButton);

        JLabel hint = new JLabel("Двойной клик — подключиться по NUS, правый клик — меню");
        hint.setForeground(MUTED);
        panel.add(hint);
        return panel;
    }

    private JComponent buildCenter() {
        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT,
                buildTablePanel(), buildTerminalPanel());
        split.setResizeWeight(0.52);
        split.setBorder(null);
        return split;
    }

    private JComponent buildTablePanel() {
        String[] columns = {"Тип", "Адрес", "Имя", "RSSI"};
        tableModel = StyledTableFactory.model(columns);
        deviceTable = StyledTableFactory.create(tableModel,
                column -> column == 0 || column == 3,
                (event, table) -> {
                    String address = addressAt(table.rowAtPoint(event.getPoint()));
                    if (address == null) {
                        return null;
                    }
                    BleLifecycleService.BleDeviceRow row = findRow(address);
                    return row == null ? null : "id: " + row.id() + " · "
                            + (row.connectable() ? "подключаемое" : "не подключаемое");
                });
        StyledTableFactory.setWidths(deviceTable, 110, 150, 420, 90);

        deviceTable.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent event) {
                if (event.getClickCount() == 2 && SwingUtilities.isLeftMouseButton(event)) {
                    int viewRow = deviceTable.rowAtPoint(event.getPoint());
                    if (viewRow >= 0) {
                        deviceTable.setRowSelectionInterval(viewRow, viewRow);
                        connectSelected();
                    }
                }
            }

            @Override
            public void mousePressed(MouseEvent event) {
                showPopup(event);
            }

            @Override
            public void mouseReleased(MouseEvent event) {
                showPopup(event);
            }
        });

        JScrollPane scroll = new JScrollPane(deviceTable);
        scroll.setBorder(BorderFactory.createTitledBorder(
                BorderFactory.createLineBorder(StyledTableFactory.BORDER), "Устройства"));
        return scroll;
    }

    private JComponent buildTerminalPanel() {
        JPanel panel = new JPanel(new BorderLayout(6, 4));
        panel.setBorder(BorderFactory.createTitledBorder(
                BorderFactory.createLineBorder(StyledTableFactory.BORDER),
                "NUS-терминал (стандартные RX/TX 6E400002/3)"));

        terminalArea.setEditable(false);
        terminalArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 13));
        terminalArea.setLineWrap(false);
        panel.add(new JScrollPane(terminalArea), BorderLayout.CENTER);

        JPanel sendRow = new JPanel(new BorderLayout(6, 4));

        JPanel options = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 2));
        connectButton.setToolTipText("Подключение к устройству, выбранному в таблице (или двойной клик)");
        connectButton.addActionListener(e -> connectSelected());
        options.add(connectButton);
        appendCrCheckBox.setToolTipText("Nordic UART и большинство BLE-UART плат ждут команду, завершённую CR");
        options.add(appendCrCheckBox);
        JLabel historyHint = new JLabel("↑/↓ — история команд");
        historyHint.setForeground(MUTED);
        options.add(historyHint);
        sendRow.add(options, BorderLayout.CENTER);

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 2));
        JButton clearButton = new JButton("Очистить");
        clearButton.addActionListener(e -> {
            terminalArea.setText("");
            bleTerminalService.clear();
        });
        disconnectButton.setEnabled(false);
        disconnectButton.addActionListener(e -> disconnect());
        sendButton.setEnabled(false);
        sendButton.addActionListener(e -> sendFromInput());
        buttons.add(clearButton);
        buttons.add(disconnectButton);
        buttons.add(sendButton);
        sendRow.add(buttons, BorderLayout.EAST);

        inputField.setEnabled(false);
        inputField.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_ENTER) {
                    sendFromInput();
                }
                else if (e.getKeyCode() == KeyEvent.VK_UP) {
                    stepHistory(1);
                }
                else if (e.getKeyCode() == KeyEvent.VK_DOWN) {
                    stepHistory(-1);
                }
            }
        });
        sendRow.add(inputField, BorderLayout.NORTH);

        panel.add(sendRow, BorderLayout.SOUTH);
        return panel;
    }

    private JPanel buildStatusBar() {
        JPanel panel = new JPanel(new BorderLayout());
        panel.setBorder(BorderFactory.createEmptyBorder(2, 2, 0, 2));
        statusLabel.setForeground(MUTED);
        panel.add(statusLabel, BorderLayout.WEST);
        summaryLabel.setForeground(MUTED);
        panel.add(summaryLabel, BorderLayout.EAST);
        return panel;
    }

    // --- адаптеры -------------------------------------------------------------

    private void initBluetooth() {
        BleLifecycleService.AdapterStatus status;
        try {
            status = bleLifecycleService.refreshAdapterStatus();
        }
        catch (RuntimeException | LinkageError e) {
            adapterComboBox.removeAllItems();
            adapterComboBox.addItem("BLE недоступно");
            statusLabel.setForeground(ERROR);
            statusLabel.setText("Ошибка: " + e.getMessage());
            return;
        }
        adapterComboBox.removeAllItems();
        adapterComboBox.addItem(status.text());
        adapterComboBox.setToolTipText(status.tooltip());
        summaryLabel.setText(status.available()
                ? "Ядро: " + safe(bleLifecycleService.version())
                : status.tooltip());
        statusLabel.setForeground(status.available() ? OK : WARN);
        statusLabel.setText(status.available()
                ? "Ядро: " + safe(bleLifecycleService.version())
                : status.text());
    }

    // --- скан -----------------------------------------------------------------

    private void startScanning() {
        if (bleLifecycleService.isScanning()) {
            return;
        }
        try {
            tableModel.setRowCount(0);
            statusLabel.setForeground(MUTED);
            statusLabel.setText("Сканирование…");
            summaryLabel.setText("Сканирование…");
            bleLifecycleService.startScan(SCAN_TIMEOUT_MS,
                    row -> SwingUtilities.invokeLater(() -> upsertRow(row)),
                    () -> SwingUtilities.invokeLater(this::onScanFinished));
            updateScanControls();
        }
        catch (Throwable e) {
            // включая LinkageError от нативной библиотеки — иначе клик «пропадает» молча
            updateScanControls();
            statusLabel.setForeground(ERROR);
            statusLabel.setText("Ошибка скана: " + e.getMessage());
            JOptionPane.showMessageDialog(this,
                    "Скан не запустился:\n" + e,
                    "BLE", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void stopScanning() {
        try {
            bleLifecycleService.stopScan();
        }
        catch (RuntimeException e) {
            statusLabel.setForeground(ERROR);
            statusLabel.setText("Ошибка остановки скана: " + e.getMessage());
        }
        updateScanControls();
    }

    private void onScanFinished() {
        updateTable();
        int count = bleLifecycleService.scanResults().size();
        if (count == 0) {
            statusLabel.setForeground(WARN);
            statusLabel.setText("Устройства не найдены (устройство в режиме рекламы?)");
        }
        else {
            statusLabel.setForeground(OK);
            statusLabel.setText("Скан завершён");
        }
        summaryLabel.setText("Устройств: " + count);
        updateScanControls();
    }

    private void updateScanControls() {
        boolean scanning = bleLifecycleService.isScanning();
        scanButton.setEnabled(!scanning);
        stopButton.setEnabled(scanning);
    }

    private void updateTable() {
        String selected = selectedAddress();
        tableModel.setRowCount(0);
        for (BleLifecycleService.BleDeviceRow row : bleLifecycleService.scanResults()) {
            tableModel.addRow(new Object[]{row.type(), row.address(), displayName(row),
                    row.rssi() + " dBm"});
        }
        restoreSelection(selected);
        summaryLabel.setText("Устройств: " + tableModel.getRowCount());
    }

    /** Добавляет или обновляет строку устройства по адресу (EDT). */
    private void upsertRow(BleLifecycleService.BleDeviceRow device) {
        for (int i = 0; i < tableModel.getRowCount(); i++) {
            if (device.address().equals(tableModel.getValueAt(i, 1))) {
                tableModel.setValueAt(device.type(), i, 0);
                tableModel.setValueAt(displayName(device), i, 2);
                tableModel.setValueAt(device.rssi() + " dBm", i, 3);
                return;
            }
        }
        tableModel.addRow(new Object[]{device.type(), device.address(), displayName(device),
                device.rssi() + " dBm"});
        summaryLabel.setText("Устройств: " + tableModel.getRowCount());
    }

    private BleLifecycleService.BleDeviceRow findRow(String address) {
        for (BleLifecycleService.BleDeviceRow row : bleLifecycleService.scanResults()) {
            if (address.equalsIgnoreCase(row.address())) {
                return row;
            }
        }
        return null;
    }

    private static String displayName(BleLifecycleService.BleDeviceRow row) {
        return row.name() == null || row.name().isEmpty() ? "(без имени)" : row.name();
    }

    // --- контекстное меню таблицы --------------------------------------------

    private void showPopup(MouseEvent event) {
        if (!event.isPopupTrigger()) {
            return;
        }
        int viewRow = deviceTable.rowAtPoint(event.getPoint());
        if (viewRow < 0) {
            return;
        }
        deviceTable.setRowSelectionInterval(viewRow, viewRow);
        JPopupMenu menu = new JPopupMenu();
        JMenuItem connectItem = new JMenuItem("Подключиться по NUS");
        connectItem.addActionListener(e -> connectSelected());
        JMenuItem copyAddress = new JMenuItem("Копировать адрес");
        copyAddress.addActionListener(e -> {
            String address = selectedAddress();
            if (address != null) {
                Toolkit.getDefaultToolkit().getSystemClipboard()
                        .setContents(new StringSelection(address), null);
            }
        });
        menu.add(connectItem);
        menu.add(copyAddress);
        menu.show(deviceTable, event.getX(), event.getY());
    }

    // --- NUS-подключение/терминал --------------------------------------------

    private String selectedAddress() {
        int viewRow = deviceTable == null ? -1 : deviceTable.getSelectedRow();
        return addressAt(viewRow);
    }

    private String addressAt(int viewRow) {
        if (viewRow < 0 || deviceTable == null) {
            return null;
        }
        int row = deviceTable.convertRowIndexToModel(viewRow);
        Object value = row >= 0 && row < tableModel.getRowCount() ? tableModel.getValueAt(row, 1) : null;
        return value == null ? null : String.valueOf(value);
    }

    private void restoreSelection(String address) {
        if (address == null) {
            return;
        }
        for (int viewRow = 0; viewRow < deviceTable.getRowCount(); viewRow++) {
            if (address.equalsIgnoreCase(addressAt(viewRow))) {
                deviceTable.setRowSelectionInterval(viewRow, viewRow);
                return;
            }
        }
    }

    private void connectSelected() {
        String address = selectedAddress();
        if (address == null) {
            statusLabel.setForeground(WARN);
            statusLabel.setText("Выберите устройство (или найдите сканом)");
            return;
        }
        try {
            bleTerminalService.connect(address);
        }
        catch (IllegalArgumentException | IllegalStateException e) {
            statusLabel.setForeground(ERROR);
            statusLabel.setText(e.getMessage());
        }
        catch (LinkageError e) {
            statusLabel.setForeground(ERROR);
            statusLabel.setText("BLE-ядро недоступно: " + e.getMessage());
        }
        refreshState();
    }

    private void disconnect() {
        bleTerminalService.disconnect();
        refreshState();
    }

    private void sendFromInput() {
        String text = inputField.getText();
        if (text == null || text.isEmpty()) {
            return;
        }
        try {
            bleTerminalService.send(text, appendCrCheckBox.isSelected());
            rememberHistory(text);
            inputField.setText("");
        }
        catch (IllegalStateException e) {
            statusLabel.setForeground(ERROR);
            statusLabel.setText(e.getMessage());
        }
    }

    /** Кнопки/статус/заголовок по состоянию сервиса — единый источник истины. */
    private void refreshState() {
        BleTerminalService.BleTerminalState state = bleTerminalService.state();
        boolean connected = state.connected();
        boolean connecting = state.connecting();
        connectButton.setEnabled(!connected && !connecting);
        disconnectButton.setEnabled(connected || connecting);
        inputField.setEnabled(connected);
        sendButton.setEnabled(connected);
        updateScanControls();

        // скан мог быть запущен из веба — подтягиваем новые строки без push-канала окна
        if (bleLifecycleService.isScanning()
                && bleLifecycleService.scanResults().size() != tableModel.getRowCount()) {
            updateTable();
        }

        String stateKey = connected + "|" + connecting + "|" + safe(state.lastError());
        if (!stateKey.equals(lastStateKey)) {
            lastStateKey = stateKey;
            if (connecting) {
                statusLabel.setForeground(MUTED);
                statusLabel.setText("Подключение к " + safe(state.address()) + "…");
            }
            else if (connected) {
                statusLabel.setForeground(OK);
                statusLabel.setText("Подключено · " + safe(state.summary()));
            }
            else if (state.lastError() != null && !state.lastError().isBlank()) {
                statusLabel.setForeground(ERROR);
                statusLabel.setText("Ошибка: " + firstLine(state.lastError()));
            }
            else {
                statusLabel.setForeground(ERROR);
                statusLabel.setText("Не подключено");
            }
        }
        setTitle(connected && !state.address().isBlank()
                ? "BLE-устройства — " + state.address()
                : "BLE-устройства");
    }

    // --- история команд -------------------------------------------------------

    private void rememberHistory(String command) {
        commandHistory.remove(command);
        commandHistory.addLast(command);
        while (commandHistory.size() > 50) {
            commandHistory.removeFirst();
        }
        historyCursor = null;
    }

    private void stepHistory(int direction) {
        if (commandHistory.isEmpty()) {
            return;
        }
        String[] items = commandHistory.toArray(new String[0]);
        int index;
        if (historyCursor == null) {
            index = direction > 0 ? items.length - 1 : -1;
        }
        else {
            index = indexOf(items, historyCursor) - direction;
        }
        if (index >= 0 && index < items.length) {
            historyCursor = items[index];
            inputField.setText(historyCursor);
        }
    }

    private static int indexOf(String[] items, String value) {
        for (int i = 0; i < items.length; i++) {
            if (items[i].equals(value)) {
                return i;
            }
        }
        return -1;
    }

    // --- терминал -------------------------------------------------------------

    private void renderTerminalHistory() {
        for (BleTerminalService.BleLine line : bleTerminalService.snapshot(0).lines()) {
            appendLine(line);
        }
    }

    private void onTerminalLine(BleTerminalService.BleLine line) {
        SwingUtilities.invokeLater(() -> appendLine(line));
    }

    private void appendLine(BleTerminalService.BleLine line) {
        terminalArea.append(time(line.epochMs()) + "  " + line.kind() + "  " + line.text() + "\n");
        terminalArea.setCaretPosition(terminalArea.getDocument().getLength());
    }

    private static String time(long epochMs) {
        return Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault())
                .toLocalTime().format(TIME);
    }

    private static String firstLine(String text) {
        int index = text.indexOf('\n');
        return index < 0 ? text : text.substring(0, index);
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }
}
