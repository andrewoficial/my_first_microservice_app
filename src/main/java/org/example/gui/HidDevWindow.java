package org.example.gui;

import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import javax.swing.*;
import javax.swing.table.DefaultTableModel;

import org.example.gui.components.StyledTableFactory;
import org.example.services.uiagnistic.HidLifecycleService;
import org.example.services.uiagnistic.HidMonitorService;

/**
 * Утилита просмотра HID-устройств.
 * <p>
 * Двойной клик — открыть устройство и ручной HID-монитор (HEX-команда/ответ).
 * Правый клик — информация об устройстве, копирование пути и VID:PID.
 * <p>
 * Сканирование, фильтрация и карточка устройства живут в
 * {@link HidLifecycleService} — окно остаётся тонким и совпадает с веб-дублём.
 */
public class HidDevWindow extends JFrame implements Rendeble {

    private static final Color MUTED = new Color(0x5A6472);
    private static final Color ERROR = new Color(0x8A2F2F);
    private static final Color OK = new Color(0x2F6F4E);

    private final HidLifecycleService hidLifecycleService;
    private final HidMonitorService hidMonitorService;
    private final List<HidLifecycleService.HidDeviceRow> visibleDevices = new ArrayList<>();
    private final JTextField vendorFilter = new JTextField(7);
    private final JTextField productFilter = new JTextField(7);
    private final JLabel summaryLabel = new JLabel("Список ещё не загружен");
    private DefaultTableModel tableModel;
    private JTable deviceTable;

    public HidDevWindow(HidLifecycleService hidLifecycleService, HidMonitorService hidMonitorService) {
        this.hidLifecycleService = Objects.requireNonNull(hidLifecycleService, "hidLifecycleService");
        this.hidMonitorService = Objects.requireNonNull(hidMonitorService, "hidMonitorService");
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setContentPane(buildContent());
        setMinimumSize(new Dimension(900, 540));
        setPreferredSize(new Dimension(1040, 640));
    }

    @Override
    public void renderData() {
        updateDeviceList();
    }

    @Override
    public boolean isEnable() {
        return isDisplayable() && isShowing();
    }

    private JPanel buildContent() {
        JPanel root = new JPanel(new BorderLayout(8, 8));
        root.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
        root.add(buildFilterPanel(), BorderLayout.NORTH);
        root.add(buildTablePanel(), BorderLayout.CENTER);
        root.add(buildStatusBar(), BorderLayout.SOUTH);
        return root;
    }

    private JPanel buildFilterPanel() {
        JPanel panel = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 6));
        panel.setBorder(BorderFactory.createTitledBorder("Фильтр"));

        JLabel vendorLabel = new JLabel("Vendor ID:");
        vendorLabel.setForeground(MUTED);
        panel.add(vendorLabel);
        vendorFilter.setToolTipText("Например: 1234 или 0x1234");
        panel.add(vendorFilter);

        JLabel productLabel = new JLabel("Product ID:");
        productLabel.setForeground(MUTED);
        panel.add(productLabel);
        productFilter.setToolTipText("Например: 5754 или 0x5754");
        panel.add(productFilter);

        JButton applyButton = new JButton("Применить");
        applyButton.addActionListener(e -> updateDeviceList());
        panel.add(applyButton);

        JButton resetButton = new JButton("Сбросить");
        resetButton.addActionListener(e -> {
            vendorFilter.setText("");
            productFilter.setText("");
            updateDeviceList();
        });
        panel.add(resetButton);

        JButton refreshButton = new JButton("Обновить список");
        refreshButton.addActionListener(e -> updateDeviceList());
        panel.add(refreshButton);

        JLabel hint = new JLabel("Двойной клик — открыть, правый клик — информация");
        hint.setForeground(MUTED);
        panel.add(hint);
        return panel;
    }

    private JComponent buildTablePanel() {
        String[] columns = {"Тип", "VID", "PID", "Производитель", "Устройство", "Серийный номер"};
        tableModel = StyledTableFactory.model(columns);
        deviceTable = StyledTableFactory.create(tableModel,
                column -> column == 1 || column == 2,
                (event, table) -> {
                    HidLifecycleService.HidDeviceRow row =
                            deviceForViewRow(table.rowAtPoint(event.getPoint()));
                    if (row == null) {
                        return null;
                    }
                    return "Путь: " + safe(row.path())
                            + " · " + row.typeLabel() + " · состояние: "
                            + (row.open() ? "открыто" : "закрыто");
                });
        StyledTableFactory.setWidths(deviceTable, 80, 70, 70, 190, 260, 170);

        deviceTable.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent event) {
                if (event.getClickCount() == 2 && SwingUtilities.isLeftMouseButton(event)) {
                    int viewRow = deviceTable.rowAtPoint(event.getPoint());
                    if (viewRow >= 0) {
                        deviceTable.setRowSelectionInterval(viewRow, viewRow);
                        openMonitor(deviceForViewRow(viewRow));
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

        return StyledTableFactory.wrap(deviceTable);
    }

    private JPanel buildStatusBar() {
        JPanel panel = new JPanel(new BorderLayout());
        panel.setBorder(BorderFactory.createEmptyBorder(2, 2, 0, 2));
        summaryLabel.setForeground(MUTED);
        panel.add(summaryLabel, BorderLayout.WEST);
        JLabel hint = new JLabel("Тип MGS/MKRS определяется по Product ID");
        hint.setForeground(MUTED);
        panel.add(hint, BorderLayout.EAST);
        return panel;
    }

    private void showPopup(MouseEvent event) {
        if (!event.isPopupTrigger()) {
            return;
        }
        int viewRow = deviceTable.rowAtPoint(event.getPoint());
        if (viewRow < 0) {
            return;
        }
        deviceTable.setRowSelectionInterval(viewRow, viewRow);
        HidLifecycleService.HidDeviceRow row = deviceForViewRow(viewRow);
        if (row == null) {
            return;
        }

        JPopupMenu menu = new JPopupMenu();
        JMenuItem monitor = new JMenuItem("Открыть HID-монитор");
        monitor.addActionListener(e -> openMonitor(row));
        menu.add(monitor);

        JMenuItem info = new JMenuItem("Информация об устройстве");
        info.addActionListener(e -> showDeviceInfo(row));
        menu.add(info);

        menu.addSeparator();
        JMenuItem copyPath = new JMenuItem("Копировать путь");
        copyPath.addActionListener(e -> copyToClipboard(safe(row.path())));
        menu.add(copyPath);

        JMenuItem copyIds = new JMenuItem("Копировать VID:PID");
        copyIds.addActionListener(e -> copyToClipboard(String.format("%04X:%04X",
                row.vendorId(), row.productId())));
        menu.add(copyIds);

        menu.show(deviceTable, event.getX(), event.getY());
    }

    private void updateDeviceList() {
        String selectedPath = selectedPath();
        tableModel.setRowCount(0);
        visibleDevices.clear();

        HidLifecycleService.HidScanResult result;
        try {
            result = hidLifecycleService.scan(vendorFilter.getText(), productFilter.getText());
        }
        catch (RuntimeException e) {
            summaryLabel.setForeground(ERROR);
            summaryLabel.setText("Ошибка сканирования HID: " + safe(e.getMessage()));
            return;
        }

        for (HidLifecycleService.HidDeviceRow row : result.devices()) {
            tableModel.addRow(new Object[]{
                    row.typeCode(),
                    String.format("%04X", row.vendorId()),
                    String.format("%04X", row.productId()),
                    safe(row.manufacturer()),
                    safe(row.product()),
                    safe(row.serialNumber())
            });
            visibleDevices.add(row);
        }

        summaryLabel.setForeground(MUTED);
        summaryLabel.setText("Показано: " + result.devices().size() + " из " + result.total()
                + " · обновлено " + java.time.LocalTime.now().withNano(0));
        restoreSelection(selectedPath);
    }

    private void openMonitor(HidLifecycleService.HidDeviceRow row) {
        if (row == null) {
            return;
        }
        try {
            hidMonitorService.open(row.path());
        }
        catch (RuntimeException | LinkageError e) {
            showOpenError(row, e.getMessage());
            return;
        }
        HidDeviceMonitorWindow monitor = new HidDeviceMonitorWindow(hidMonitorService);
        monitor.setLocationRelativeTo(this);
        monitor.setVisible(true);
    }

    private void showOpenError(HidLifecycleService.HidDeviceRow row, String detail) {
        String message = "Не удалось открыть устройство "
                + String.format("%04X:%04X", row.vendorId(), row.productId())
                + ".\n" + safe(detail);
        summaryLabel.setForeground(ERROR);
        summaryLabel.setText("Ошибка открытия HID-устройства");
        JOptionPane.showMessageDialog(this, message, "HID", JOptionPane.ERROR_MESSAGE);
    }

    private void showDeviceInfo(HidLifecycleService.HidDeviceRow row) {
        HidLifecycleService.HidDeviceInfo details;
        try {
            details = hidLifecycleService.info(row.path());
        }
        catch (IllegalArgumentException e) {
            JOptionPane.showMessageDialog(this, "Не удалось прочитать устройство: " + e.getMessage(),
                    "HID", JOptionPane.ERROR_MESSAGE);
            return;
        }
        StringBuilder text = new StringBuilder();
        text.append("Тип:            ").append(details.typeLabel()).append('\n');
        text.append("VID:            ").append(String.format("0x%04X (%d)",
                details.vendorId(), details.vendorId())).append('\n');
        text.append("PID:            ").append(String.format("0x%04X (%d)",
                details.productId(), details.productId())).append('\n');
        text.append("Производитель:  ").append(safe(details.manufacturer())).append('\n');
        text.append("Устройство:     ").append(safe(details.product())).append('\n');
        text.append("Серийный номер: ").append(safe(details.serialNumber())).append('\n');
        text.append("Путь:           ").append(safe(details.path())).append('\n');
        text.append("Usage:          ").append(String.format("0x%04X", details.usage())).append('\n');
        text.append("Usage page:     ").append(String.format("0x%04X", details.usagePage())).append('\n');
        text.append("Интерфейс:      ").append(details.interfaceNumber()).append('\n');
        text.append("Release:        ").append(String.format("0x%04X", details.releaseNumber())).append('\n');
        text.append("Состояние:      ").append(details.open() ? "открыто" : "закрыто").append('\n');
        if (details.lastError() != null && !details.lastError().isBlank()) {
            text.append("Последняя ошибка: ").append(details.lastError()).append('\n');
        }

        JTextArea area = new JTextArea(text.toString(), 14, 62);
        area.setEditable(false);
        area.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        area.setCaretPosition(0);
        JScrollPane scroll = new JScrollPane(area);
        JOptionPane.showMessageDialog(this, scroll, "Информация о HID-устройстве",
                JOptionPane.INFORMATION_MESSAGE);
    }

    private HidLifecycleService.HidDeviceRow deviceForViewRow(int viewRow) {
        if (viewRow < 0 || deviceTable == null) {
            return null;
        }
        int modelRow = deviceTable.convertRowIndexToModel(viewRow);
        return modelRow >= 0 && modelRow < visibleDevices.size() ? visibleDevices.get(modelRow) : null;
    }

    private String selectedPath() {
        int viewRow = deviceTable == null ? -1 : deviceTable.getSelectedRow();
        HidLifecycleService.HidDeviceRow row = deviceForViewRow(viewRow);
        return row == null ? null : row.path();
    }

    private void restoreSelection(String path) {
        if (path == null) {
            return;
        }
        for (int viewRow = 0; viewRow < deviceTable.getRowCount(); viewRow++) {
            HidLifecycleService.HidDeviceRow row = deviceForViewRow(viewRow);
            if (row != null && path.equals(row.path())) {
                deviceTable.setRowSelectionInterval(viewRow, viewRow);
                return;
            }
        }
    }

    private void copyToClipboard(String text) {
        Toolkit.getDefaultToolkit().getSystemClipboard()
                .setContents(new StringSelection(text), null);
        summaryLabel.setForeground(OK);
        summaryLabel.setText("Скопировано: " + text);
    }

    private static String safe(String value) {
        return value == null || value.isBlank() ? "—" : value;
    }

}
