package org.example.gui;

import org.example.services.transport.hid.HidDeviceEntry;
import org.example.services.transport.hid.HidDeviceScanner;
import org.hid4java.HidDevice;

import javax.swing.*;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.JTableHeader;
import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Утилита просмотра HID-устройств.
 * <p>
 * Двойной клик — открыть устройство и ручной HID-монитор (HEX-команда/ответ).
 * Правый клик — информация об устройстве, копирование пути и VID:PID.
 */
public class HidDevWindow extends JFrame implements Rendeble {

    private static final Color STRIPE = new Color(0xF4F7FB);
    private static final Color HEADER_BG = new Color(0x2F4050);
    private static final Color BORDER = new Color(0xD5DCE5);
    private static final Color MUTED = new Color(0x5A6472);
    private static final Color ERROR = new Color(0x8A2F2F);
    private static final Color OK = new Color(0x2F6F4E);

    private final List<HidDevice> visibleDevices = new ArrayList<>();
    private final JTextField vendorFilter = new JTextField(7);
    private final JTextField productFilter = new JTextField(7);
    private final JLabel summaryLabel = new JLabel("Список ещё не загружен");
    private DefaultTableModel tableModel;
    private JTable deviceTable;

    public HidDevWindow() {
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
        tableModel = new DefaultTableModel(columns, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };

        deviceTable = new JTable(tableModel) {
            @Override
            public String getToolTipText(MouseEvent event) {
                int viewRow = rowAtPoint(event.getPoint());
                HidDevice device = deviceForViewRow(viewRow);
                if (device == null) {
                    return null;
                }
                return "Путь: " + safe(device.getPath())
                        + " · " + typeLabel(device) + " · состояние: "
                        + (device.isOpen() ? "открыто" : "закрыто");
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

        int[] widths = {80, 70, 70, 190, 260, 170};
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

        JScrollPane scrollPane = new JScrollPane(deviceTable);
        scrollPane.setBorder(BorderFactory.createLineBorder(BORDER));
        scrollPane.getViewport().setBackground(Color.WHITE);
        return scrollPane;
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
        HidDevice device = deviceForViewRow(viewRow);
        if (device == null) {
            return;
        }

        JPopupMenu menu = new JPopupMenu();
        JMenuItem monitor = new JMenuItem("Открыть HID-монитор");
        monitor.addActionListener(e -> openMonitor(device));
        menu.add(monitor);

        JMenuItem info = new JMenuItem("Информация об устройстве");
        info.addActionListener(e -> showDeviceInfo(device));
        menu.add(info);

        menu.addSeparator();
        JMenuItem copyPath = new JMenuItem("Копировать путь");
        copyPath.addActionListener(e -> copyToClipboard(safe(device.getPath())));
        menu.add(copyPath);

        JMenuItem copyIds = new JMenuItem("Копировать VID:PID");
        copyIds.addActionListener(e -> copyToClipboard(String.format("%04X:%04X",
                device.getVendorId(), device.getProductId())));
        menu.add(copyIds);

        menu.show(deviceTable, event.getX(), event.getY());
    }

    private void updateDeviceList() {
        String selectedPath = selectedPath();
        tableModel.setRowCount(0);
        visibleDevices.clear();

        List<HidDevice> devices = HidDeviceScanner.getInstance().scanAllHidDevices();
        String vendor = normalizeId(vendorFilter.getText());
        String product = normalizeId(productFilter.getText());
        for (HidDevice device : devices) {
            if (device == null || !matchesFilter(device, vendor, product)) {
                continue;
            }
            HidDeviceEntry entry = new HidDeviceEntry(device);
            tableModel.addRow(new Object[]{
                    typeShort(entry),
                    String.format("%04X", entry.getVendorId()),
                    String.format("%04X", entry.getProductId()),
                    safe(entry.getDevice().getManufacturer()),
                    safe(entry.getDevice().getProduct()),
                    safe(entry.getSerialNumber())
            });
            visibleDevices.add(device);
        }

        summaryLabel.setForeground(MUTED);
        summaryLabel.setText("Показано: " + visibleDevices.size() + " из " + devices.size()
                + " · обновлено " + java.time.LocalTime.now().withNano(0));
        restoreSelection(selectedPath);
    }

    private void openMonitor(HidDevice device) {
        if (device == null) {
            return;
        }
        boolean wasOpen = device.isOpen();
        if (!wasOpen) {
            boolean opened;
            try {
                opened = device.open();
            } catch (RuntimeException e) {
                showOpenError(device, e.getMessage());
                return;
            }
            if (!opened) {
                showOpenError(device, device.getLastErrorMessage());
                return;
            }
        }
        HidDeviceMonitorWindow monitor = new HidDeviceMonitorWindow(device, !wasOpen);
        monitor.setLocationRelativeTo(this);
        monitor.setVisible(true);
    }

    private void showOpenError(HidDevice device, String detail) {
        String message = "Не удалось открыть устройство "
                + String.format("%04X:%04X", device.getVendorId(), device.getProductId())
                + ".\n" + safe(detail);
        summaryLabel.setForeground(ERROR);
        summaryLabel.setText("Ошибка открытия HID-устройства");
        JOptionPane.showMessageDialog(this, message, "HID", JOptionPane.ERROR_MESSAGE);
    }

    private void showDeviceInfo(HidDevice device) {
        HidDeviceEntry entry;
        try {
            entry = new HidDeviceEntry(device);
        } catch (RuntimeException e) {
            JOptionPane.showMessageDialog(this, "Не удалось прочитать устройство: " + e.getMessage(),
                    "HID", JOptionPane.ERROR_MESSAGE);
            return;
        }
        StringBuilder info = new StringBuilder();
        info.append("Тип:            ").append(typeLabel(device)).append('\n');
        info.append("VID:            ").append(String.format("0x%04X (%d)",
                device.getVendorId(), device.getVendorId())).append('\n');
        info.append("PID:            ").append(String.format("0x%04X (%d)",
                device.getProductId(), device.getProductId())).append('\n');
        info.append("Производитель:  ").append(safe(device.getManufacturer())).append('\n');
        info.append("Устройство:     ").append(safe(device.getProduct())).append('\n');
        info.append("Серийный номер: ").append(safe(entry.getSerialNumber())).append('\n');
        info.append("Путь:           ").append(safe(device.getPath())).append('\n');
        info.append("Usage:          ").append(String.format("0x%04X", device.getUsage())).append('\n');
        info.append("Usage page:     ").append(String.format("0x%04X", device.getUsagePage())).append('\n');
        info.append("Интерфейс:      ").append(device.getInterfaceNumber()).append('\n');
        info.append("Release:        ").append(String.format("0x%04X", device.getReleaseNumber())).append('\n');
        info.append("Состояние:      ").append(device.isOpen() ? "открыто" : "закрыто").append('\n');
        String lastError = device.getLastErrorMessage();
        if (lastError != null && !lastError.isBlank()) {
            info.append("Последняя ошибка: ").append(lastError).append('\n');
        }

        JTextArea area = new JTextArea(info.toString(), 14, 62);
        area.setEditable(false);
        area.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        area.setCaretPosition(0);
        JScrollPane scroll = new JScrollPane(area);
        JOptionPane.showMessageDialog(this, scroll, "Информация о HID-устройстве",
                JOptionPane.INFORMATION_MESSAGE);
    }

    private HidDevice deviceForViewRow(int viewRow) {
        if (viewRow < 0 || deviceTable == null) {
            return null;
        }
        int modelRow = deviceTable.convertRowIndexToModel(viewRow);
        return modelRow >= 0 && modelRow < visibleDevices.size() ? visibleDevices.get(modelRow) : null;
    }

    private String selectedPath() {
        int viewRow = deviceTable == null ? -1 : deviceTable.getSelectedRow();
        HidDevice device = deviceForViewRow(viewRow);
        return device == null ? null : device.getPath();
    }

    private void restoreSelection(String path) {
        if (path == null) {
            return;
        }
        for (int viewRow = 0; viewRow < deviceTable.getRowCount(); viewRow++) {
            HidDevice device = deviceForViewRow(viewRow);
            if (device != null && path.equals(device.getPath())) {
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

    private static boolean matchesFilter(HidDevice device, String vendor, String product) {
        String deviceVendor = String.format("%04X", device.getVendorId());
        String deviceProduct = String.format("%04X", device.getProductId());
        return (vendor.isEmpty() || deviceVendor.equals(vendor))
                && (product.isEmpty() || deviceProduct.equals(product));
    }

    private static String normalizeId(String text) {
        String normalized = text == null ? "" : text.trim().toUpperCase(Locale.ROOT);
        return normalized.startsWith("0X") ? normalized.substring(2) : normalized;
    }

    private static String typeShort(HidDeviceEntry entry) {
        return switch (entry.getDeviceType()) {
            case MULTIGASSENSE -> "MGS";
            case MIKROSENSE -> "MKRS";
            case UNKNOWN -> "HID";
        };
    }

    private static String typeLabel(HidDevice device) {
        return switch (HidDeviceEntry.classifyProductId(device.getProductId())) {
            case MULTIGASSENSE -> "MultigasSense";
            case MIKROSENSE -> "MikroSense";
            case UNKNOWN -> "Неизвестный HID";
        };
    }

    private static String safe(String value) {
        return value == null || value.isBlank() ? "—" : value;
    }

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
            label.setHorizontalAlignment(column == 1 || column == 2
                    ? SwingConstants.CENTER : SwingConstants.LEFT);
            return label;
        }
    }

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
            label.setHorizontalAlignment(column == 1 || column == 2
                    ? SwingConstants.CENTER : SwingConstants.LEFT);
            return label;
        }
    }
}
