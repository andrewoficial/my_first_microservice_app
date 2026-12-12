package org.example.gui;

import java.awt.BorderLayout;
import java.awt.Checkbox;
import java.awt.Dimension;
import java.awt.GridLayout;
import java.awt.Insets;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.JTextPane;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.table.DefaultTableModel;

import com.intellij.uiDesigner.core.GridConstraints;
import com.intellij.uiDesigner.core.GridLayoutManager;
import lombok.Getter;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import org.example.services.pooling.answers.AnswerStorage;
import org.example.services.properties.MyProperties;
import org.example.services.uiagnistic.VegaConsoleService;
import org.example.services.uiagnistic.WebSocketLifecycleService;

/**
 * Тонкое окно утилиты Vega. Команды, разбор ответов и журнал живут в
 * {@link VegaConsoleService}; здесь только поля, таблицы и диалоги.
 */
@Slf4j
public class WebSocketWindow extends JDialog implements Rendeble {
    private final VegaConsoleService console;

    private JPanel panel1;
    private JTextField addressField;
    private JTextField login;
    private JButton getDataButton;
    private JButton connectButton;
    private JButton loginButton;
    private JTextPane textPane1;
    private JPasswordField passwordField;
    private JButton closeButton;
    private JPanel settingsPane;

    private DefaultTableModel gatewaysTableModel;
    private DefaultTableModel devicesTableModel;
    private JTable gatewaysTable;
    private JTable devicesTable;
    private JButton addDeviceButton;
    private JButton removeDeviceButton;
    private Checkbox needLogCheckbox;
    private long shownErrorSeq;

    public WebSocketWindow(MyProperties myProperties, AnswerStorage answerStorage) {
        this(new VegaConsoleService(new WebSocketLifecycleService(myProperties, answerStorage)));
    }

    public WebSocketWindow(VegaConsoleService console) {
        if (console == null) {
            throw new IllegalArgumentException("VegaConsoleService is null");
        }
        this.console = console;
        setModal(false);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setContentPane(panel1);
        restoreParameters();

        connectButton.addActionListener(e -> console.reopen());
        loginButton.addActionListener(e -> console.login(
                addressField.getText(), login.getText(), new String(passwordField.getPassword())));
        closeButton.addActionListener(e -> console.close());
        getDataButton.addActionListener(e -> console.refresh());

        console.addListener(() -> SwingUtilities.invokeLater(this::paintSnapshot));
        createTables();
        console.connect();
        paintSnapshot();
    }

    private void createTables() {
        setLayout(new BorderLayout());
        gatewaysTableModel = new DefaultTableModel();
        gatewaysTableModel.addColumn("Gateway ID");
        gatewaysTableModel.addColumn("Комментарий");
        gatewaysTableModel.addColumn("Задержка");
        gatewaysTableModel.addColumn("Статус");
        gatewaysTable = new JTable(gatewaysTableModel);

        devicesTableModel = new DefaultTableModel();
        devicesTableModel.addColumn("Device name");
        devicesTableModel.addColumn("DevEUI");
        devicesTableModel.addColumn("Last connection");
        devicesTableModel.addColumn("Group");
        devicesTableModel.addColumn("Class");
        devicesTable = new JTable(devicesTableModel);

        JPanel devicesPanel = new JPanel(new BorderLayout());
        devicesPanel.add(new JScrollPane(devicesTable), BorderLayout.CENTER);
        JPanel buttonPanel = new JPanel();
        addDeviceButton = new JButton("Добавить устройство");
        removeDeviceButton = new JButton("Удалить устройство");
        needLogCheckbox = new Checkbox("Сохранять логи");
        buttonPanel.add(addDeviceButton);
        buttonPanel.add(removeDeviceButton);
        buttonPanel.add(needLogCheckbox);
        JPanel devAndBtnPane = new JPanel(new BorderLayout());
        devAndBtnPane.add(devicesPanel, BorderLayout.CENTER);
        devAndBtnPane.add(buttonPanel, BorderLayout.SOUTH);

        JTabbedPane tabbedPane = new JTabbedPane();
        tabbedPane.addTab("Параметры", new JScrollPane(settingsPane));
        tabbedPane.addTab("Шлюзы", new JScrollPane(gatewaysTable));
        tabbedPane.addTab("Устройства", new JScrollPane(devAndBtnPane));
        add(tabbedPane, BorderLayout.CENTER);

        addDeviceButton.addActionListener(e -> showAddDeviceDialog());
        removeDeviceButton.addActionListener(e -> showDeleteDevicesDialog());
        needLogCheckbox.addItemListener(e -> console.setNeedLog(needLogCheckbox.getState()));
    }

    public void showAddDeviceDialog() {
        new AddDeviceDialog(this).setVisible(true);
    }

    private void showDeleteDevicesDialog() {
        ArrayList<DeviceInfo> rows = new ArrayList<>();
        VegaConsoleService.Snapshot snapshot = console.snapshot(0);
        for (VegaConsoleService.DeviceRow row : snapshot.devices()) {
            rows.add(new DeviceInfo(row.devEui(), row.name(), row.lastConnection()));
        }
        new DeleteDevicesDialog(this, rows).setVisible(true);
    }

    private void paintSnapshot() {
        VegaConsoleService.Snapshot snapshot = console.snapshot(0);
        replaceGateways(snapshot.gateways());
        replaceDevices(snapshot.devices());
        StringBuilder text = new StringBuilder();
        for (VegaConsoleService.LogLine line : console.snapshot(0).lines()) {
            text.append('\n').append(line.text());
        }
        textPane1.setText(text.toString());
        if (snapshot.errorSeq() > shownErrorSeq && snapshot.lastError() != null && !snapshot.lastError().isEmpty()) {
            shownErrorSeq = snapshot.errorSeq();
            JOptionPane.showMessageDialog(this, "Ошибка удаления: " + snapshot.lastError());
        }
    }

    private void replaceGateways(List<VegaConsoleService.GatewayRow> rows) {
        gatewaysTableModel.setRowCount(0);
        for (VegaConsoleService.GatewayRow row : rows) {
            gatewaysTableModel.addRow(new Object[]{row.id(), row.info(), row.latency(), row.status()});
        }
    }

    private void replaceDevices(List<VegaConsoleService.DeviceRow> rows) {
        devicesTableModel.setRowCount(0);
        for (VegaConsoleService.DeviceRow row : rows) {
            devicesTableModel.addRow(new Object[]{
                    row.name(), row.devEui(), row.lastConnection(), row.group(), row.deviceClass()});
        }
    }

    @Override
    public void renderData() {
        if (SwingUtilities.isEventDispatchThread()) {
            paintSnapshot();
        }
        else {
            SwingUtilities.invokeLater(this::paintSnapshot);
        }
    }

    @Override
    public boolean isEnable() {
        return true;
    }

    private void restoreParameters() {
        log.info("Восстанвливаю параметры");
        this.login.setText(blank(console.savedLogin()));
        this.passwordField.setText(blank(console.savedPassword()));
        this.addressField.setText(blank(console.savedAddress()));
    }

    private static String blank(String value) {
        return value == null ? "" : value;
    }

    class DeleteDevicesDialog extends JDialog {
        private JTable devicesTable;
        private DefaultTableModel model;

        DeleteDevicesDialog(WebSocketWindow parent, ArrayList<DeviceInfo> devices) {
            super(parent, "Удаление устройств", true);
            setupUI(devices);
            pack();
            setLocationRelativeTo(parent);
        }

        private void setupUI(ArrayList<DeviceInfo> devices) {
            JPanel mainPanel = new JPanel(new BorderLayout());
            model = new DefaultTableModel() {
                @Override
                public Class<?> getColumnClass(int column) {
                    return column == 0 ? Boolean.class : String.class;
                }
            };
            model.addColumn("Выбрать");
            model.addColumn("DevEUI");
            model.addColumn("Имя");
            model.addColumn("Последняя активность");
            for (DeviceInfo device : devices) {
                model.addRow(new Object[]{false, device.getDevEui(), device.getName(), device.getLastActivity()});
            }
            devicesTable = new JTable(model);
            devicesTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
            JButton deleteButton = new JButton("Удалить выбранные");
            deleteButton.addActionListener(e -> deleteSelectedDevices());
            mainPanel.add(new JScrollPane(devicesTable), BorderLayout.CENTER);
            mainPanel.add(deleteButton, BorderLayout.SOUTH);
            add(mainPanel);
        }

        private void deleteSelectedDevices() {
            ArrayList<String> selectedDevEuis = new ArrayList<>();
            for (int i = 0; i < model.getRowCount(); i++) {
                if (Boolean.TRUE.equals(model.getValueAt(i, 0))) {
                    selectedDevEuis.add((String) model.getValueAt(i, 1));
                }
            }
            if (selectedDevEuis.isEmpty()) {
                JOptionPane.showMessageDialog(this, "Выберите хотя бы одно устройство!");
                return;
            }
            console.deleteDevices(selectedDevEuis);
            dispose();
        }
    }

    class DeviceInfo {
        @Getter
        @Setter
        private String devEui;
        @Getter
        @Setter
        private String name;
        @Getter
        @Setter
        private String lastActivity;

        public DeviceInfo(String devEui, String name, String lastActivity) {
            this.devEui = devEui;
            this.name = name;
            this.lastActivity = lastActivity;
        }
    }

    class AddDeviceDialog extends JDialog {
        private JTextField devEuiField;
        private JTextField otaaAppEuiField;
        private JTextField otaaAppKeyField;
        private JTextField abpDevAddressField;
        private JTextField abpAppsKeyField;
        private JTextField abpNwksKeyField;
        private JTabbedPane tabbedPane;
        private JComboBox<String> groupComboBox;
        private JTextField devNameField;

        AddDeviceDialog(WebSocketWindow parent) {
            super(parent, "Добавить устройство", true);
            setupUI();
            pack();
            setLocationRelativeTo(parent);
        }

        private void setupUI() {
            JPanel mainPanel = new JPanel(new BorderLayout());
            tabbedPane = new JTabbedPane();
            tabbedPane.addTab("OTAA", createOtaaPanel());
            tabbedPane.addTab("ABP", createAbpPanel());
            JButton submitButton = new JButton("Добавить");
            submitButton.addActionListener(e -> submitDevice());
            mainPanel.add(createGeneralPanel(), BorderLayout.NORTH);
            mainPanel.add(tabbedPane, BorderLayout.CENTER);
            mainPanel.add(submitButton, BorderLayout.SOUTH);
            add(mainPanel);
        }

        private JPanel createGeneralPanel() {
            JPanel panel = new JPanel(new GridLayout(0, 2));
            devNameField = new JTextField(32);
            groupComboBox = new JComboBox<>(new String[]{"Группа 1", "Группа 2", "Другая"});
            panel.add(new JLabel("Имя устройства:"));
            panel.add(devNameField);
            panel.add(new JLabel("Группа:"));
            panel.add(groupComboBox);
            return panel;
        }

        private JPanel createOtaaPanel() {
            JPanel panel = new JPanel(new GridLayout(0, 2));
            devEuiField = new JTextField(32);
            otaaAppEuiField = new JTextField(32);
            otaaAppKeyField = new JTextField(32);
            panel.add(new JLabel("DevEUI (16 hex):"));
            panel.add(devEuiField);
            panel.add(new JLabel("AppEUI (16 hex):"));
            panel.add(otaaAppEuiField);
            panel.add(new JLabel("AppKey (32 hex):"));
            panel.add(otaaAppKeyField);
            return panel;
        }

        private JPanel createAbpPanel() {
            JPanel panel = new JPanel(new GridLayout(0, 2));
            abpDevAddressField = new JTextField(32);
            abpAppsKeyField = new JTextField(32);
            abpNwksKeyField = new JTextField(32);
            panel.add(new JLabel("DevAddress (8 hex):"));
            panel.add(abpDevAddressField);
            panel.add(new JLabel("AppsKey (32 hex):"));
            panel.add(abpAppsKeyField);
            panel.add(new JLabel("NwksKey (32 hex):"));
            panel.add(abpNwksKeyField);
            return panel;
        }

        private void submitDevice() {
            boolean otaa = tabbedPane.getSelectedIndex() == 0;
            Object group = groupComboBox.getSelectedItem();
            console.addDevice(new VegaConsoleService.NewDevice(
                    devEuiField.getText(),
                    devNameField.getText(),
                    group == null ? "" : group.toString(),
                    otaa ? "OTAA" : "ABP",
                    otaa ? otaaAppEuiField.getText() : "",
                    otaa ? otaaAppKeyField.getText() : "",
                    otaa ? "" : abpDevAddressField.getText(),
                    otaa ? "" : abpAppsKeyField.getText(),
                    otaa ? "" : abpNwksKeyField.getText()));
            dispose();
        }
    }

    {
// GUI initializer generated by IntelliJ IDEA GUI Designer
// >>> IMPORTANT!! <<<
// DO NOT EDIT OR ADD ANY CODE HERE!
        $$$setupUI$$$();
    }

    /**
     * Method generated by IntelliJ IDEA GUI Designer
     * >>> IMPORTANT!! <<<
     * DO NOT edit this method OR call it in your code!
     *
     * @noinspection ALL
     */
    private void $$$setupUI$$$() {
        panel1 = new JPanel();
        panel1.setLayout(new GridLayoutManager(1, 1, new Insets(0, 0, 0, 0), -1, -1));
        settingsPane = new JPanel();
        settingsPane.setLayout(new GridLayoutManager(5, 1, new Insets(0, 0, 0, 0), -1, -1));
        panel1.add(settingsPane, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, null, null, null, 0, false));
        final JPanel panel2 = new JPanel();
        panel2.setLayout(new GridLayoutManager(1, 1, new Insets(0, 0, 0, 0), -1, -1));
        settingsPane.add(panel2, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, null, null, null, 0, false));
        addressField = new JTextField();
        addressField.setText("ws://192.168.10.1:8002");
        panel2.add(addressField, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, GridConstraints.SIZEPOLICY_FIXED, null, new Dimension(150, -1), null, 0, false));
        final JPanel panel3 = new JPanel();
        panel3.setLayout(new GridLayoutManager(1, 1, new Insets(0, 0, 0, 0), -1, -1));
        settingsPane.add(panel3, new GridConstraints(1, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, null, null, null, 0, false));
        login = new JTextField();
        login.setText("igm");
        panel3.add(login, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, GridConstraints.SIZEPOLICY_FIXED, null, new Dimension(150, -1), null, 0, false));
        final JPanel panel4 = new JPanel();
        panel4.setLayout(new GridLayoutManager(1, 1, new Insets(0, 0, 0, 0), -1, -1));
        settingsPane.add(panel4, new GridConstraints(2, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, null, null, null, 0, false));
        passwordField = new JPasswordField();
        passwordField.setText("");
        panel4.add(passwordField, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, GridConstraints.SIZEPOLICY_FIXED, null, new Dimension(150, -1), null, 0, false));
        final JPanel panel5 = new JPanel();
        panel5.setLayout(new GridLayoutManager(1, 4, new Insets(0, 0, 0, 0), -1, -1));
        settingsPane.add(panel5, new GridConstraints(3, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, null, null, null, 0, false));
        getDataButton = new JButton();
        getDataButton.setText("GetData");
        panel5.add(getDataButton, new GridConstraints(0, 2, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        connectButton = new JButton();
        connectButton.setText("Connect");
        panel5.add(connectButton, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        loginButton = new JButton();
        loginButton.setText("Login");
        panel5.add(loginButton, new GridConstraints(0, 1, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        final JPanel panel6 = new JPanel();
        panel6.setLayout(new GridLayoutManager(1, 1, new Insets(0, 0, 0, 0), -1, -1));
        panel5.add(panel6, new GridConstraints(0, 3, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, null, null, null, 0, false));
        closeButton = new JButton();
        closeButton.setText("Close");
        panel6.add(closeButton, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        final JPanel panel7 = new JPanel();
        panel7.setLayout(new GridLayoutManager(1, 1, new Insets(0, 0, 0, 0), -1, -1));
        settingsPane.add(panel7, new GridConstraints(4, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, new Dimension(200, 200), new Dimension(200, 200), null, 0, false));
        final JScrollPane scrollPane1 = new JScrollPane();
        panel7.add(scrollPane1, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_WANT_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_WANT_GROW, null, null, null, 0, false));
        textPane1 = new JTextPane();
        textPane1.setEditable(false);
        textPane1.setText("");
        scrollPane1.setViewportView(textPane1);
    }

    /**
     * @noinspection ALL
     */
    public JComponent $$$getRootComponent$$$() {
        return panel1;
    }

}
