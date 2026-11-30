package org.example.gui;

import blecore.Adapter;
import blecore.ScanDevice;
import org.example.services.transport.ble.BleLink;
import org.example.services.transport.ble.BleTransportService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.*;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.JTableHeader;
import java.awt.*;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.datatransfer.StringSelection;
import java.nio.charset.StandardCharsets;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Locale;

/**
 * Утилита «BLE - устройства» в стиле HidDevWindow: сканирование эфира,
 * список устройств, двойной клик — NUS-терминал (подключение, ASCII-обмен).
 */
public class BlueScanWindow extends JFrame {

    private static final Logger log = LoggerFactory.getLogger(BlueScanWindow.class);

    private static final Color STRIPE = new Color(0xF4F7FB);
    private static final Color HEADER_BG = new Color(0x2F4050);
    private static final Color BORDER = new Color(0xD5DCE5);
    private static final Color MUTED = new Color(0x5A6472);
    private static final Color ERROR = new Color(0x8A2F2F);
    private static final Color OK = new Color(0x2F6F4E);
    private static final Color WARN = new Color(0x8A5A1A);

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss.SSS");
    private static final int SCAN_TIMEOUT_MS = 6000;

    private JComboBox<String> adapterComboBox;
    private DefaultTableModel tableModel;
    private JTable deviceTable;
    private JTextArea terminalArea;
    private JTextField inputField;
    private JCheckBox appendCrCheckBox;
    private JButton scanButton;
    private JButton stopButton;
    private JButton connectButton;
    private JButton disconnectButton;
    private JButton sendButton;
    private JLabel summaryLabel;
    private JLabel statusLabel;

    private final BleTransportService transport = new BleTransportService();
    private BleLink link;
    private volatile boolean isScanning = false;
    private volatile boolean connecting = false;
    private final Deque<String> commandHistory = new ArrayDeque<>();
    private String historyCursor = null;

    public BlueScanWindow() {
        setTitle("BLE-устройства");
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setContentPane(buildContent());
        setMinimumSize(new Dimension(900, 600));
        setPreferredSize(new Dimension(1000, 680));
        setLocationRelativeTo(null);
    }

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
        adapterComboBox = new JComboBox<>();
        adapterComboBox.setPreferredSize(new Dimension(240, adapterComboBox.getPreferredSize().height));
        panel.add(adapterComboBox);

        JButton refreshAdapters = new JButton("Обновить адаптеры");
        refreshAdapters.addActionListener(e -> initBluetooth());
        panel.add(refreshAdapters);

        scanButton = new JButton("Сканировать");
        scanButton.addActionListener(e -> startScanning());
        panel.add(scanButton);

        stopButton = new JButton("Остановить");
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
        tableModel = new DefaultTableModel(columns, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };

        deviceTable = new JTable(tableModel) {
            @Override
            public String getToolTipText(MouseEvent event) {
                ScanDevice device = deviceForViewRow(rowAtPoint(event.getPoint()));
                if (device == null) {
                    return null;
                }
                return "id: " + device.id() + " · " + (device.meta().connectable()
                        ? "подключаемое" : "не подключаемое");
            }
        };
        deviceTable.setAutoCreateRowSorter(true);
        deviceTable.setFillsViewportHeight(true);
        deviceTable.setRowHeight(28);
        deviceTable.setShowGrid(false);
        deviceTable.setIntercellSpacing(new Dimension(0, 0));
        deviceTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        deviceTable.setSelectionBackground(new Color(0xDCEBFF));
        deviceTable.setSelectionForeground(Color.BLACK);
        deviceTable.setForeground(Color.BLACK);
        deviceTable.setDefaultRenderer(Object.class, new DeviceCellRenderer());

        JTableHeader header = deviceTable.getTableHeader();
        header.setReorderingAllowed(false);
        header.setDefaultRenderer(new HeaderRenderer());

        int[] widths = {110, 150, 420, 90};
        for (int i = 0; i < widths.length; i++) {
            deviceTable.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        }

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
        scroll.setBorder(BorderFactory.createTitledBorder(BorderFactory.createLineBorder(BORDER),
                "Устройства"));
        return scroll;
    }

    private JComponent buildTerminalPanel() {
        JPanel panel = new JPanel(new BorderLayout(6, 4));
        panel.setBorder(BorderFactory.createTitledBorder(BorderFactory.createLineBorder(BORDER),
                "NUS-терминал (стандартные RX/TX 6E400002/3)"));

        terminalArea = new JTextArea();
        terminalArea.setEditable(false);
        terminalArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 13));
        terminalArea.setLineWrap(false);
        JScrollPane logScroll = new JScrollPane(terminalArea);
        panel.add(logScroll, BorderLayout.CENTER);

        JPanel sendRow = new JPanel(new BorderLayout(6, 4));

        JPanel options = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 2));
        connectButton = new JButton("Подключить NUS");
        connectButton.setToolTipText("Подключение к устройству, выбранному в таблице (или двойной клик)");
        connectButton.addActionListener(e -> connectSelected());
        options.add(connectButton);
        appendCrCheckBox = new JCheckBox("CR (\\r) в конце", true);
        appendCrCheckBox.setToolTipText("Nordic UART и большинство BLE-UART плат ждут команду, завершённую CR");
        options.add(appendCrCheckBox);
        JLabel historyHint = new JLabel("↑/↓ — история команд");
        historyHint.setForeground(MUTED);
        options.add(historyHint);
        sendRow.add(options, BorderLayout.CENTER);

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 2));
        JButton clearButton = new JButton("Очистить");
        clearButton.addActionListener(e -> terminalArea.setText(""));
        disconnectButton = new JButton("Отключить");
        disconnectButton.setEnabled(false);
        disconnectButton.addActionListener(e -> disconnectLink(true));
        sendButton = new JButton("Отправить");
        sendButton.setEnabled(false);
        sendButton.addActionListener(e -> sendFromInput());
        buttons.add(clearButton);
        buttons.add(disconnectButton);
        buttons.add(sendButton);
        sendRow.add(buttons, BorderLayout.EAST);

        inputField = new JTextField();
        inputField.setEnabled(false);
        inputField.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_ENTER) {
                    sendFromInput();
                } else if (e.getKeyCode() == KeyEvent.VK_UP) {
                    stepHistory(1);
                } else if (e.getKeyCode() == KeyEvent.VK_DOWN) {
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
        statusLabel = new JLabel("Готово");
        statusLabel.setForeground(MUTED);
        panel.add(statusLabel, BorderLayout.WEST);
        summaryLabel = new JLabel("Список ещё не загружен");
        summaryLabel.setForeground(MUTED);
        panel.add(summaryLabel, BorderLayout.EAST);
        return panel;
    }

    /** Заполняет список адаптеров, показывает версию ядра. */
    private void initBluetooth() {
        try {
            adapterComboBox.removeAllItems();
            List<Adapter> adapters = transport.adapters();
            if (adapters.isEmpty()) {
                adapterComboBox.addItem("Bluetooth-радио не найдено");
                statusLabel.setForeground(WARN);
                statusLabel.setText("BLE: радио не найдено");
            } else {
                for (Adapter adapter : adapters) {
                    adapterComboBox.addItem(adapter.toString());
                }
                statusLabel.setForeground(OK);
                statusLabel.setText("Ядро: " + transport.version());
            }
            summaryLabel.setText(transport.version());
        } catch (Throwable e) {
            adapterComboBox.removeAllItems();
            adapterComboBox.addItem("BLE недоступно");
            statusLabel.setForeground(ERROR);
            statusLabel.setText("Ошибка: " + e.getMessage());
            log.warn("BLE: не удалось опросить адаптеры", e);
        }
    }

    // --- скан ---------------------------------------------------------------

    private void startScanning() {
        if (isScanning) {
            return;
        }
        try {
            isScanning = true;
            tableModel.setRowCount(0);
            scanButton.setEnabled(false);
            stopButton.setEnabled(true);
            statusLabel.setForeground(MUTED);
            statusLabel.setText("Сканирование…");
            transport.startDeviceScan(SCAN_TIMEOUT_MS,
                    device -> SwingUtilities.invokeLater(() -> upsertRow(device)),
                    () -> SwingUtilities.invokeLater(this::onScanFinished));
        } catch (Throwable e) {
            // включая LinkageError от нативной библиотеки — иначе клик «пропадает» молча
            isScanning = false;
            scanButton.setEnabled(true);
            stopButton.setEnabled(false);
            statusLabel.setForeground(ERROR);
            statusLabel.setText("Ошибка скана: " + e.getMessage());
            log.warn("BLE: скан не запустился", e);
            JOptionPane.showMessageDialog(this,
                    "Скан не запустился:\n" + e,
                    "BLE", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void stopScanning() {
        if (!isScanning) {
            return;
        }
        try {
            transport.stopScan();
        } catch (RuntimeException e) {
            log.warn("BLE: ошибка остановки скана: {}", e.getMessage());
        }
    }

    private void onScanFinished() {
        isScanning = false;
        scanButton.setEnabled(true);
        stopButton.setEnabled(false);
        int count = transport.lastResults().size();
        if (count == 0) {
            statusLabel.setForeground(WARN);
            statusLabel.setText("Устройства не найдены (устройство в режиме рекламы?)");
        } else {
            statusLabel.setForeground(OK);
            statusLabel.setText("Скан завершён");
        }
        summaryLabel.setText("Устройств: " + count);
        updateTable();
    }

    /** Добавляет или обновляет строку устройства по MAC-адресу (EDT). */
    private void upsertRow(ScanDevice device) {
        String address = device.meta().address();
        String type = device.meta().connectable() ? "connectable" : shortType(device);
        for (int i = 0; i < tableModel.getRowCount(); i++) {
            if (address.equals(tableModel.getValueAt(i, 1))) {
                tableModel.setValueAt(type, i, 0);
                tableModel.setValueAt(displayName(device), i, 2);
                tableModel.setValueAt(device.rssi() + " dBm", i, 3);
                return;
            }
        }
        tableModel.addRow(new Object[]{type, address, displayName(device),
                device.rssi() + " dBm"});
    }

    private void updateTable() {
        tableModel.setRowCount(0);
        for (ScanDevice device : transport.lastResults()) {
            upsertRow(device);
        }
    }

    private static String displayName(ScanDevice device) {
        return device.name().isEmpty() ? "(без имени)" : device.name();
    }

    private static String shortType(ScanDevice device) {
        return device.meta().advType().toString().toLowerCase(Locale.ROOT);
    }

    // --- контекстное меню таблицы -------------------------------------------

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

    // --- NUS-подключение ------------------------------------------------------

    /** MAC-адрес устройства, выбранного в таблице (или null). */
    private String selectedAddress() {
        int viewRow = deviceTable.getSelectedRow();
        if (viewRow < 0) {
            return null;
        }
        int row = deviceTable.convertRowIndexToModel(viewRow);
        Object value = tableModel.getValueAt(row, 1);
        return value == null ? null : String.valueOf(value);
    }

    private void connectSelected() {
        String address = selectedAddress();
        if (address == null) {
            statusLabel.setForeground(WARN);
            statusLabel.setText("Выберите устройство (или найдите сканом)");
            return;
        }
        if (connecting) {
            return;
        }
        if (link != null && link.isConnected()) {
            statusLabel.setForeground(WARN);
            statusLabel.setText("Сначала отключите текущее соединение");
            return;
        }
        ensureLink();

        // Важно: не звать transport.stopScan() на EDT — это блокирующий нативный
        // вызов (stop + ожидание dispatcher'а), он подвешивал UI при открытии NUS.
        connecting = true;
        connectButton.setEnabled(false);
        scanButton.setEnabled(false);
        stopButton.setEnabled(false);
        setConnectedUi(false, transport.isScanning()
                ? "Останавливаю скан и подключаюсь к " + address + "…"
                : "Подключение к " + address + "…");
        appendLine("TX " + LocalTime.now().format(TIME) + "  подключение NUS к " + address + "…");
        new SwingWorker<Boolean, Void>() {
            @Override
            protected Boolean doInBackground() {
                if (transport.isScanning()) {
                    try {
                        transport.stopScan();
                    } catch (RuntimeException e) {
                        log.warn("BLE: не удалось остановить скан перед подключением: {}", e.getMessage());
                    }
                }
                link.setDeviceAddress(address);
                return link.connectByAddress(address, 30_000);
            }

            @Override
            protected void done() {
                connecting = false;
                try {
                    if (get()) {
                        setConnectedUi(true, null);
                        appendLine("RX " + LocalTime.now().format(TIME)
                                + "  NUS готов: " + link.getLinkSummary());
                    } else {
                        setConnectedUi(false, null);
                        appendLine("RX " + LocalTime.now().format(TIME)
                                + "  ошибка подключения: " + link.getLastError());
                    }
                } catch (Throwable ex) {
                    log.warn("BLE: ошибка подключения", ex);
                    setConnectedUi(false, null);
                    appendLine("ОШИБКА " + LocalTime.now().format(TIME) + "  " + ex.getMessage());
                }
            }
        }.execute();
    }

    private void ensureLink() {
        if (link != null) {
            return;
        }
        link = transport.createLink();
        link.addDataListener(data -> SwingUtilities.invokeLater(() ->
                appendLine("RX " + LocalTime.now().format(TIME) + "  "
                        + new String(data, StandardCharsets.ISO_8859_1))));
        link.setConnectionStatusListener(status -> SwingUtilities.invokeLater(() -> {
            if ("LINKLOST".equals(status)) {
                appendLine("RX " + LocalTime.now().format(TIME)
                        + "  линк потерян (Windows может восстановить)…");
            } else if ("DISCONNECTED".equals(status)) {
                appendLine("RX " + LocalTime.now().format(TIME) + "  отключено");
                setConnectedUi(false, null);
            } else if (status != null && status.startsWith("CONNECTED")) {
                setConnectedUi(true, null);
            }
        }));
    }

    private void disconnectLink(boolean notify) {
        if (link != null) {
            link.disconnect();
        }
        setConnectedUi(false, null);
        if (notify) {
            appendLine("TX " + LocalTime.now().format(TIME) + "  отключено пользователем");
        }
    }

    /** Доступность контролов терминала. */
    private void setConnectedUi(boolean connected, String message) {
        connectButton.setEnabled(!connected);
        disconnectButton.setEnabled(connected);
        inputField.setEnabled(connected);
        sendButton.setEnabled(connected);
        if (connected) {
            statusLabel.setForeground(OK);
            statusLabel.setText("Подключено · " + (link != null ? link.getLinkSummary() : ""));
            setTitle("BLE-устройства — " + (link != null ? link.getDeviceAddress() : ""));
        } else {
            boolean pending = message != null
                    && (message.contains("Подключение") || message.contains("Останавливаю"));
            statusLabel.setForeground(pending ? MUTED : ERROR);
            statusLabel.setText(message != null ? message : "Не подключено");
            setTitle("BLE-устройства");
        }
    }

    // --- отправка -------------------------------------------------------------

    private void sendFromInput() {
        if (link == null || !link.isConnected()) {
            return;
        }
        String text = inputField.getText();
        if (text == null || text.isEmpty()) {
            return;
        }
        if (appendCrCheckBox.isSelected()) {
            link.sendCommand(text);
        } else {
            link.sendRaw(text.getBytes(StandardCharsets.US_ASCII));
        }
        appendLine("TX " + LocalTime.now().format(TIME) + "  "
                + text + (appendCrCheckBox.isSelected() ? " ⏎" : ""));
        rememberHistory(text);
        inputField.setText("");
    }

    private void rememberHistory(String command) {
        commandHistory.remove(command);
        commandHistory.addLast(command);
        while (commandHistory.size() > 50) {
            commandHistory.removeFirst();
        }
        historyCursor = null;
    }

    /** Стрелки вверх/вниз — история команд. */
    private void stepHistory(int direction) {
        if (commandHistory.isEmpty()) {
            return;
        }
        String[] items = commandHistory.toArray(new String[0]);
        int index;
        if (historyCursor == null) {
            index = direction > 0 ? items.length - 1 : -1;
        } else {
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

    /** Добавляет строку в терминал (как в HID-мониторе: TX/RX/ОШИБКА + время). */
    private void appendLine(String text) {
        terminalArea.append(text + "\n");
        terminalArea.setCaretPosition(terminalArea.getDocument().getLength());
    }

    @Override
    public void dispose() {
        try {
            if (link != null) {
                link.disconnect();
            }
            transport.stopScan();
        } catch (RuntimeException ignored) {
            // окно закрывается — тишина важнее диагностики
        }
        super.dispose();
    }

    private ScanDevice deviceForViewRow(int viewRow) {
        if (viewRow < 0) {
            return null;
        }
        int row = deviceTable.convertRowIndexToModel(viewRow);
        Object address = row >= 0 && row < tableModel.getRowCount()
                ? tableModel.getValueAt(row, 1) : null;
        return address == null ? null : transport.findByAddress(String.valueOf(address));
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new BlueScanWindow().setVisible(true));
    }

    /** Полосатые строки в духе HidDevWindow. */
    private static final class DeviceCellRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected,
                                                       boolean hasFocus, int row, int column) {
            JLabel label = (JLabel) super.getTableCellRendererComponent(
                    table, value, isSelected, hasFocus, row, column);
            label.setBorder(BorderFactory.createEmptyBorder(0, 10, 0, 10));
            label.setFont(table.getFont());
            label.setForeground(Color.BLACK);
            if (!isSelected) {
                label.setBackground(row % 2 == 0 ? table.getBackground() : STRIPE);
            }
            if (column == 0) {
                label.setFont(label.getFont().deriveFont(Font.BOLD));
            }
            label.setHorizontalAlignment(column == 0 || column == 3
                    ? SwingConstants.CENTER : SwingConstants.LEFT);
            return label;
        }
    }

    /** Тёмный заголовок таблицы в духе HidDevWindow. */
    private static final class HeaderRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected,
                                                       boolean hasFocus, int row, int column) {
            JLabel label = (JLabel) super.getTableCellRendererComponent(
                    table, value, isSelected, hasFocus, row, column);
            label.setOpaque(true);
            label.setBackground(HEADER_BG);
            label.setForeground(Color.WHITE);
            label.setFont(table.getFont().deriveFont(Font.BOLD));
            label.setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));
            label.setHorizontalAlignment(column == 0 || column == 3
                    ? SwingConstants.CENTER : SwingConstants.LEFT);
            return label;
        }
    }
}
