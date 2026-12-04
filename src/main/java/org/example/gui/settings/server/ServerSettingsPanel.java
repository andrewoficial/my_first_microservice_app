package org.example.gui.settings.server;

import org.example.Main;
import org.example.gui.devices.stu.mcps.control.LampIndicator;
import org.example.utilites.properties.MyProperties;

import javax.swing.*;
import java.awt.*;
import java.awt.event.ItemEvent;
import java.util.Timer;
import java.util.TimerTask;

/**
 * Новая панель управления сервером. Используется как вкладка
 * {@code SettingsTabbedWindow}: настройки БД/web, индикатор состояния
 * и запуск/остановка через перезапуск профиля.
 */
public class ServerSettingsPanel extends JPanel {
    private static final String POSTGRES_DRIVER = "org.postgresql.Driver";
    private static final String POSTGRES_URL = "jdbc:postgresql://localhost:5432/elephant";
    private static final String H2_DRIVER = "org.h2.Driver";
    private static final String H2_URL = "jdbc:h2:mem:elephant;DB_CLOSE_DELAY=-1";
    private static final String DEFAULT_PORT = "8080";

    private static final Color STATE_STOPPED = new Color(0x8A8A8A);
    private static final Color STATE_ONLINE = new Color(0x2F8F4E);
    private static final Color STATE_OFFLINE = new Color(0x2F6FA8);

    private final MyProperties properties;
    private final LampIndicator serverStateLamp = new LampIndicator();
    private final JLabel serverStatusLabel = new JLabel("Состояние сервера уточняется…");
    private final JComboBox<String> dbTypeComboBox = new JComboBox<>(
            new String[]{"PostgreSQL", "H2 (встроенная)"});
    private final JCheckBox offlineModeEnabled = new JCheckBox(
            "автономный режим (использовать встроенную базу данных)");
    private final JTextField dbUrlValue = new JTextField(POSTGRES_URL, 28);
    private final JTextField webPortValue = new JTextField(DEFAULT_PORT, 8);
    private final JTextField dbConnectionLoginValue = new JTextField(16);
    private final JPasswordField dbConnectionPasswordValue = new JPasswordField(16);
    private final JButton runServerBtn = new JButton("Запустить сервер");
    private final JButton stopServerBtn = new JButton("Остановить сервер");
    private final JButton saveBtn = new JButton("Сохранить");
    private final JButton cancelBtn = new JButton("Отменить");
    private final Timer stateTimer = new Timer("server-state-indicator", true);

    private boolean syncDbType = false;

    public ServerSettingsPanel(MyProperties properties) {
        this.properties = properties;
        setLayout(new BorderLayout(12, 12));
        setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        add(buildServerSettings(), BorderLayout.NORTH);

        dbTypeComboBox.addItemListener(event -> {
            if (syncDbType) {
                return;
            }
            applyOfflineMode(event.getStateChange() == ItemEvent.SELECTED
                    && dbTypeComboBox.getSelectedIndex() == 1, true);
        });
        offlineModeEnabled.addItemListener(event -> {
            if (syncDbType) {
                return;
            }
            applyOfflineMode(event.getStateChange() == ItemEvent.SELECTED, true);
        });

        saveBtn.addActionListener(event -> saveSettings());
        cancelBtn.addActionListener(event -> loadSettings());
        runServerBtn.addActionListener(event -> restartServer());
        stopServerBtn.addActionListener(event -> stopServer());

        loadSettings();
        refreshServerState();
        stateTimer.schedule(new TimerTask() {
            @Override
            public void run() {
                SwingUtilities.invokeLater(ServerSettingsPanel.this::refreshServerState);
            }
        }, 1000, 1000);
    }

    private JComponent buildServerSettings() {
        JPanel panel = new JPanel(new GridBagLayout());
        panel.setBorder(BorderFactory.createTitledBorder("Управление сервером"));

        addRow(panel, 0, new JLabel("Тип базы данных"), dbTypeComboBox);
        addRow(panel, 1, new JLabel("URL подключения"), dbUrlValue);
        addRow(panel, 2, new JLabel("Порт web-странички"), webPortValue);
        addRow(panel, 3, new JLabel("Логин базы данных"), dbConnectionLoginValue);
        addRow(panel, 4, new JLabel("Пароль базы данных"), dbConnectionPasswordValue);

        GridBagConstraints offlineConstraints = gridConstraints(5);
        offlineConstraints.gridwidth = 2;
        panel.add(offlineModeEnabled, offlineConstraints);

        JPanel statePanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        statePanel.add(serverStateLamp);
        statePanel.add(serverStatusLabel);
        GridBagConstraints stateConstraints = gridConstraints(6);
        stateConstraints.gridwidth = 2;
        panel.add(statePanel, stateConstraints);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        actions.add(saveBtn);
        actions.add(cancelBtn);
        actions.add(runServerBtn);
        actions.add(stopServerBtn);
        GridBagConstraints actionsConstraints = gridConstraints(7);
        actionsConstraints.gridwidth = 2;
        panel.add(actions, actionsConstraints);
        return panel;
    }

    private void addRow(JPanel panel, int row, JComponent label, JComponent field) {
        GridBagConstraints labelConstraints = gridConstraints(row);
        labelConstraints.weightx = 0;
        panel.add(label, labelConstraints);

        GridBagConstraints fieldConstraints = gridConstraints(row);
        fieldConstraints.gridx = 1;
        fieldConstraints.weightx = 1;
        fieldConstraints.fill = GridBagConstraints.HORIZONTAL;
        panel.add(field, fieldConstraints);
    }

    private GridBagConstraints gridConstraints(int row) {
        GridBagConstraints constraints = new GridBagConstraints();
        constraints.gridx = 0;
        constraints.gridy = row;
        constraints.gridwidth = 1;
        constraints.gridheight = 1;
        constraints.anchor = GridBagConstraints.WEST;
        constraints.insets = new Insets(4, 0, 4, 8);
        return constraints;
    }

    private void loadSettings() {
        webPortValue.setText(properties.getPrt() == null || properties.getPrt().isBlank()
                ? DEFAULT_PORT
                : properties.getPrt());
        dbUrlValue.setText(properties.getUrl() == null || properties.getUrl().isBlank()
                ? POSTGRES_URL
                : properties.getUrl());
        dbConnectionLoginValue.setText(properties.getUsr() == null ? "" : properties.getUsr());
        dbConnectionPasswordValue.setText(properties.getPwd() == null ? "" : properties.getPwd());
        boolean offline = properties.getDrv() != null && properties.getDrv().contains("h2");
        applyOfflineMode(offline, true);
    }

    private void applyOfflineMode(boolean offline, boolean syncControls) {
        syncDbType = true;
        try {
            offlineModeEnabled.setSelected(offline);
            dbTypeComboBox.setSelectedIndex(offline ? 1 : 0);
            dbUrlValue.setEnabled(!offline);
            dbConnectionLoginValue.setEnabled(!offline);
            dbConnectionPasswordValue.setEnabled(!offline);
            if (offline) {
                dbUrlValue.setText(H2_URL);
                dbConnectionLoginValue.setText("sa");
                dbConnectionPasswordValue.setText("");
            } else if (syncControls && dbUrlValue.getText().isBlank()) {
                dbUrlValue.setText(POSTGRES_URL);
            }
        } finally {
            syncDbType = false;
        }
    }

    private void saveSettings() {
        String port = normalizedPort(webPortValue.getText());
        boolean offline = offlineModeEnabled.isSelected();
        if (offline) {
            properties.setDrv(H2_DRIVER);
            properties.setUrl(H2_URL);
            properties.setUsr("sa");
            properties.setPwd("");
        } else {
            properties.setDrv(POSTGRES_DRIVER);
            properties.setUrl(dbUrlValue.getText().trim());
            properties.setUsr(dbConnectionLoginValue.getText().trim());
            properties.setPwd(new String(dbConnectionPasswordValue.getPassword()).trim());
        }
        properties.setPrt(port);
        webPortValue.setText(port);
        JOptionPane.showMessageDialog(this,
                "Настройки сервера сохранены. Изменения профиля применяются кнопками запуска/остановки.",
                "Управление сервером", JOptionPane.INFORMATION_MESSAGE);
    }

    private void restartServer() {
        saveSettings();
        String profile = offlineModeEnabled.isSelected() ? "srv-offline" : "srv-online";
        serverStatusLabel.setText("Перезапуск сервера (" + profile + ")…");
        serverStateLamp.setLampColor(Color.ORANGE);
        Main.restart(profile);
        refreshServerState();
    }

    private void stopServer() {
        serverStatusLabel.setText("Остановка сервера…");
        serverStateLamp.setLampColor(Color.ORANGE);
        Main.restart("gui-only");
        refreshServerState();
    }

    private void refreshServerState() {
        String profile = Main.activeProfile();
        if (profile.contains("srv-online")) {
            serverStateLamp.setLampColor(STATE_ONLINE);
            serverStatusLabel.setText("Сервер запущен (web, порт " + properties.getPrt() + ")");
        } else if (profile.contains("srv-offline")) {
            serverStateLamp.setLampColor(STATE_OFFLINE);
            serverStatusLabel.setText("Сервер запущен (offline, встроенная БД)");
        } else {
            serverStateLamp.setLampColor(STATE_STOPPED);
            serverStatusLabel.setText("Сервер не запущен");
        }
        runServerBtn.setEnabled(!profile.contains("srv-"));
        stopServerBtn.setEnabled(profile.contains("srv-"));
    }

    private String normalizedPort(String value) {
        String port = value == null ? "" : value.trim();
        if (!port.matches("\\d{2,5}")) {
            return DEFAULT_PORT;
        }
        try {
            int portNumber = Integer.parseInt(port);
            return portNumber < 1 || portNumber > 65535 ? DEFAULT_PORT : port;
        } catch (NumberFormatException e) {
            return DEFAULT_PORT;
        }
    }
}
