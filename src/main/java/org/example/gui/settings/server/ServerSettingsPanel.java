package org.example.gui.settings.server;

import com.intellij.uiDesigner.core.GridConstraints;
import com.intellij.uiDesigner.core.GridLayoutManager;
import com.intellij.uiDesigner.core.Spacer;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.example.Main;
import org.example.gui.devices.stu.mcps.control.LampIndicator;
import org.example.utilites.properties.MyProperties;
import org.example.web.entity.MyUser;
import org.example.web.repository.UserRepository;
import org.springframework.context.ApplicationContext;

import javax.swing.*;
import java.awt.*;
import java.awt.event.HierarchyEvent;
import java.awt.event.ItemEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.Timer;
import java.util.TimerTask;
import java.util.concurrent.CompletableFuture;

/**
 * Новая панель управления сервером. Используется вкладкой
 * {@code SettingsTabbedWindow}: настройки БД/web, индикатор состояния
 * и запуск/остановка через перезапуск профиля.
 *
 * <p>Вёрстка описана в {@code ServerSettingsPanel.form}; этот класс содержит
 * привязки полей и сгенерированный метод {@code $$$setupUI$$$()}.
 */
@Slf4j
public class ServerSettingsPanel {
    private static final String POSTGRES_DRIVER = "org.postgresql.Driver";
    private static final String POSTGRES_URL = "jdbc:postgresql://localhost:5432/elephant";
    private static final String H2_DRIVER = "org.h2.Driver";
    private static final String H2_URL = "jdbc:h2:mem:testdb";
    private static final String DEFAULT_PORT = "8080";
    private static final String POSTGRES_LABEL = "PostgreSQL";
    private static final String H2_LABEL = "H2 (встроенная)";

    private static final Color STATE_STOPPED = new Color(0x8A8A8A);
    private static final Color STATE_ONLINE = new Color(0x2F8F4E);
    private static final Color STATE_OFFLINE = new Color(0x2F6FA8);

    @Getter
    private JPanel panel1;
    private JPanel serverSettingsContainer;
    private JPanel dataBaseAndServer;
    private JLabel dbTypeLabel;
    private JComboBox dbTypeComboBox;
    private JLabel dbUrlLabel;
    private JTextField dbUrlValue;
    private JLabel webPortLabel;
    private JTextField webPortValue;
    private JLabel dbConnectionLoginLabel;
    private JTextField dbConnectionLoginValue;
    private JLabel dbConnectionPasswordLabel;
    private JTextField dbConnectionPasswordValue;
    private JCheckBox offlineModeEnabled;
    private JPanel serverStartStopContainer;
    private JPanel serverStateIndicator;
    private JPanel stateLampContainer;
    private JLabel serverStatusLabel;
    private JButton runServerBtn;
    private JButton stopServerBtn;
    private JButton saveBtn;
    private JButton cancelBtn;
    private JPanel usersWebGui;
    private JLabel userListTitelLabel;
    private JPanel userContainer;
    private JPanel titleContainer;
    private JPanel userNameTitleContainer;
    private JPanel userRoleTitleContiner;
    private JPanel actionsTitleContiner;
    private JPanel someUserContent;
    private JPanel someUserNameContainer;
    private JLabel userNameValue;
    private JPanel someUserRoleContainer;
    private JLabel userRoleValue;
    private JPanel someUserActionsContainer;
    private JButton editSomeUserBtn;
    private JButton removeSomeUserBtn;
    private JLabel addNewuserLabel;
    private JLabel newUserLoginLabel;
    private JTextField newUserLoginValue;
    private JLabel newUserPasswordLabel;
    private JTextField newUserPasswordValue;
    private JLabel newUserRoleLabel;
    private JComboBox newUserRoleValue;
    private JButton addNewUserBT;

    private final MyProperties properties;
    private final LampIndicator serverStateLamp = new LampIndicator();
    private final Timer stateTimer = new Timer("server-state-indicator", true);

    private boolean syncDbType = false;
    private String onlineUrl;
    private String onlineLogin;
    private String onlinePassword;
    private String knownProfile;
    private long userListRequest;

    public ServerSettingsPanel(MyProperties properties) {
        this.properties = properties;

        stateLampContainer.add(serverStateLamp, new GridConstraints(0, 0, 1, 1,
                GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_NONE,
                GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED,
                null, null, null, 0, false));

        dbTypeComboBox.addItem(POSTGRES_LABEL);
        dbTypeComboBox.addItem(H2_LABEL);
        newUserRoleValue.addItem("Администратор");
        newUserRoleValue.addItem("Пользователь");

        dbTypeComboBox.addItemListener(event -> {
            if (syncDbType || event.getStateChange() != ItemEvent.SELECTED) {
                return;
            }
            applyOfflineMode(dbTypeComboBox.getSelectedIndex() == 1);
        });
        offlineModeEnabled.addItemListener(event -> {
            if (syncDbType) {
                return;
            }
            applyOfflineMode(offlineModeEnabled.isSelected());
        });

        saveBtn.addActionListener(event -> saveSettings());
        cancelBtn.addActionListener(event -> loadSettings());
        runServerBtn.addActionListener(event -> restartServer());
        stopServerBtn.addActionListener(event -> stopServer());
        initUserSection();

        loadSettings();
        refreshServerState();
        stateTimer.schedule(new TimerTask() {
            @Override
            public void run() {
                SwingUtilities.invokeLater(ServerSettingsPanel.this::refreshServerState);
            }
        }, 1000, 1000);
        panel1.addHierarchyListener(event -> {
            boolean displayabilityChanged =
                    (event.getChangeFlags() & HierarchyEvent.DISPLAYABILITY_CHANGED) != 0;
            if (!displayabilityChanged) {
                return;
            }
            if (!panel1.isDisplayable()) {
                stateTimer.cancel();
            } else {
                knownProfile = null;
                refreshServerState();
            }
        });
    }

    private void loadSettings() {
        webPortValue.setText(properties.getPrt() == null || properties.getPrt().isBlank()
                ? DEFAULT_PORT
                : properties.getPrt());
        boolean offline = properties.getDrv() != null && properties.getDrv().contains("h2");
        dbUrlValue.setText(properties.getUrl() == null || properties.getUrl().isBlank()
                ? POSTGRES_URL
                : properties.getUrl());
        dbConnectionLoginValue.setText(properties.getUsr() == null ? "" : properties.getUsr());
        dbConnectionPasswordValue.setText(properties.getPwd() == null ? "" : properties.getPwd());
        if (offline) {
            onlineUrl = POSTGRES_URL;
            onlineLogin = "";
            onlinePassword = "";
        } else {
            onlineUrl = dbUrlValue.getText().trim();
            onlineLogin = dbConnectionLoginValue.getText();
            onlinePassword = dbConnectionPasswordValue.getText();
        }
        applyOfflineMode(offline);
    }

    private void applyOfflineMode(boolean offline) {
        syncDbType = true;
        try {
            if (offline) {
                rememberOnlineValues();
                dbUrlValue.setText(H2_URL);
                dbConnectionLoginValue.setText("sa");
                dbConnectionPasswordValue.setText("");
            } else {
                dbUrlValue.setText(onlineUrl == null || onlineUrl.isBlank()
                        ? POSTGRES_URL
                        : onlineUrl);
                dbConnectionLoginValue.setText(onlineLogin == null ? "" : onlineLogin);
                dbConnectionPasswordValue.setText(onlinePassword == null ? "" : onlinePassword);
            }
            offlineModeEnabled.setSelected(offline);
            dbTypeComboBox.setSelectedIndex(offline ? 1 : 0);
            dbUrlValue.setEnabled(!offline);
            dbConnectionLoginValue.setEnabled(!offline);
            dbConnectionPasswordValue.setEnabled(!offline);
        } finally {
            syncDbType = false;
        }
    }

    private void rememberOnlineValues() {
        String url = dbUrlValue.getText() == null ? "" : dbUrlValue.getText().trim();
        if (!url.isBlank() && !url.contains("h2:")) {
            onlineUrl = url;
            onlineLogin = dbConnectionLoginValue.getText();
            onlinePassword = dbConnectionPasswordValue.getText();
        }
    }

    private void saveSettings() {
        persistSettings();
        JOptionPane.showMessageDialog(panel1,
                "Настройки сервера сохранены. Изменения профиля применяются кнопками запуска/остановки.",
                "Управление сервером", JOptionPane.INFORMATION_MESSAGE);
    }

    private void persistSettings() {
        String port = normalizedPort(webPortValue.getText());
        boolean offline = offlineModeEnabled.isSelected();
        if (offline) {
            properties.setDrv(H2_DRIVER);
            properties.setUrl(H2_URL);
            properties.setUsr("sa");
            properties.setPwd("");
        } else {
            onlineUrl = dbUrlValue.getText().trim();
            onlineLogin = dbConnectionLoginValue.getText();
            onlinePassword = dbConnectionPasswordValue.getText();
            properties.setDrv(POSTGRES_DRIVER);
            properties.setUrl(onlineUrl);
            properties.setUsr(onlineLogin);
            properties.setPwd(onlinePassword);
        }
        properties.setPrt(port);
        webPortValue.setText(port);
    }

    private void restartServer() {
        persistSettings();
        String profile = offlineModeEnabled.isSelected() ? "srv-offline" : "srv-online";
        serverStatusLabel.setText("Перезапуск сервера (" + profile + ")…");
        serverStateLamp.setLampColor(Color.ORANGE);
        Main.restart(profile);
        knownProfile = null;
        refreshServerState();
    }

    private void stopServer() {
        serverStatusLabel.setText("Остановка сервера…");
        serverStateLamp.setLampColor(Color.ORANGE);
        Main.restart("gui-only");
        knownProfile = null;
        refreshServerState();
    }

    private void refreshServerState() {
        String profile = Main.activeProfile();
        if (!profile.equals(knownProfile)) {
            knownProfile = profile;
            refreshUserList(profile);
        }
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

    private void initUserSection() {
        addTitleLabel(userNameTitleContainer, "Пользователь");
        addTitleLabel(userRoleTitleContiner, "Роль");
        addTitleLabel(actionsTitleContiner, "Источник");

        // Форма добавления уже нарисована, но сохранение пользователей пока
        // не подключено: вход в srv-offline идёт через встроенного offlineUser.
        addNewUserBT.setEnabled(false);
        addNewUserBT.setToolTipText("Добавление пользователей пока не подключено");
        newUserLoginValue.setEnabled(false);
        newUserPasswordValue.setEnabled(false);
        newUserRoleValue.setEnabled(false);
    }

    private void addTitleLabel(JPanel container, String text) {
        container.setLayout(new GridLayoutManager(1, 1,
                new Insets(0, 0, 0, 0), -1, -1));
        JLabel label = new JLabel(text);
        label.setFont(label.getFont().deriveFont(Font.BOLD));
        container.add(label, new GridConstraints(0, 0, 1, 1,
                GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE,
                GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED,
                null, null, null, 0, false));
    }

    private void refreshUserList(String profile) {
        long request = ++userListRequest;
        CompletableFuture
                .supplyAsync(this::loadDatabaseUsers)
                .thenAccept(users -> SwingUtilities.invokeLater(() -> {
                    if (request == userListRequest) {
                        renderUserList(profile, users);
                    }
                }));
    }

    private List<MyUser> loadDatabaseUsers() {
        ApplicationContext context = Main.activeContext();
        if (context == null) {
            return List.of();
        }
        try {
            UserRepository repository =
                    context.getBeanProvider(UserRepository.class).getIfAvailable();
            return repository == null ? List.of() : repository.findAll();
        } catch (RuntimeException e) {
            log.debug("Список пользователей из БД недоступен: {}", e.getMessage());
            return List.of();
        }
    }

    private void renderUserList(String profile, List<MyUser> databaseUsers) {
        List<UserRow> rows = new ArrayList<>();
        if (profile.contains("srv-offline")) {
            // В offline-профиле вход выполняет встроенный MyUserDetailServiceOffline.
            rows.add(new UserRow("offlineUser", "USER, ADMIN", "встроенный"));
        }
        for (MyUser user : databaseUsers) {
            rows.add(new UserRow(user.getName(), roleText(user.getRole()), "БД"));
        }

        userContainer.removeAll();
        userContainer.setLayout(new GridLayoutManager(rows.size() + 2, 1,
                new Insets(0, 0, 0, 0), -1, -1));
        userContainer.add(titleContainer, new GridConstraints(0, 0, 1, 1,
                GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH,
                GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW,
                GridConstraints.SIZEPOLICY_FIXED,
                null, null, null, 0, false));

        if (rows.isEmpty()) {
            JLabel empty = new JLabel(profile.contains("srv-")
                    ? "В базе данных нет пользователей"
                    : "Сервер не запущен — список пользователей недоступен");
            userContainer.add(empty, new GridConstraints(1, 0, 1, 1,
                    GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE,
                    GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED,
                    null, null, null, 0, false));
        } else {
            for (int i = 0; i < rows.size(); i++) {
                JPanel row = i == 0
                        ? fillTemplateRow(rows.get(0))
                        : createUserRow(rows.get(i));
                userContainer.add(row, rowConstraints(i + 1));
            }
        }
        userContainer.add(new Spacer(), new GridConstraints(rows.size() + 1, 0, 1, 1,
                GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_VERTICAL,
                1, GridConstraints.SIZEPOLICY_WANT_GROW,
                null, null, null, 0, false));

        userContainer.revalidate();
        userContainer.repaint();
    }

    private GridConstraints rowConstraints(int row) {
        return new GridConstraints(row, 0, 1, 1,
                GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH,
                GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW,
                GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW,
                null, null, null, 0, false);
    }

    private JPanel fillTemplateRow(UserRow row) {
        userNameValue.setText(row.name());
        userRoleValue.setText(row.role());
        someUserActionsContainer.removeAll();
        someUserActionsContainer.setLayout(new GridLayoutManager(1, 1,
                new Insets(0, 0, 0, 0), -1, -1));
        someUserActionsContainer.add(new JLabel(row.source()), new GridConstraints(0, 0, 1, 1,
                GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE,
                GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED,
                null, null, null, 0, false));
        return someUserContent;
    }

    private JPanel createUserRow(UserRow row) {
        JPanel content = new JPanel();
        content.setLayout(new GridLayoutManager(1, 4,
                new Insets(0, 0, 0, 0), -1, -1));
        content.add(fixedWidthCell(row.name(), 100), cellConstraints(0, 100));
        content.add(fixedWidthCell(row.role(), 100), cellConstraints(1, 100));
        content.add(fixedWidthCell(row.source(), 210), cellConstraints(2, 210));
        content.add(new Spacer(), new GridConstraints(0, 3, 1, 1,
                GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL,
                GridConstraints.SIZEPOLICY_WANT_GROW, 1,
                null, null, null, 0, false));
        return content;
    }

    private GridConstraints cellConstraints(int column, int width) {
        Dimension size = new Dimension(width, -1);
        return new GridConstraints(0, column, 1, 1,
                GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH,
                GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW,
                GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW,
                size, size, size, 0, false);
    }

    private JPanel fixedWidthCell(String text, int width) {
        JPanel panel = new JPanel();
        panel.setLayout(new GridLayoutManager(1, 1,
                new Insets(0, 0, 0, 0), -1, -1));
        panel.add(new JLabel(text), new GridConstraints(0, 0, 1, 1,
                GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE,
                GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED,
                null, null, null, 0, false));
        return panel;
    }

    private String roleText(String role) {
        return role == null || role.isBlank() ? "—" : role;
    }

    private record UserRow(String name, String role, String source) {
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
        panel1.setLayout(new GridLayoutManager(5, 1, new Insets(0, 0, 0, 0), -1, -1));
        serverSettingsContainer = new JPanel();
        serverSettingsContainer.setLayout(new GridLayoutManager(6, 1, new Insets(0, 0, 0, 0), -1, -1));
        panel1.add(serverSettingsContainer, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, null, null, null, 0, false));
        dataBaseAndServer = new JPanel();
        dataBaseAndServer.setLayout(new GridLayoutManager(1, 3, new Insets(0, 0, 0, 0), -1, -1));
        serverSettingsContainer.add(dataBaseAndServer, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, null, null, null, 0, false));
        final JPanel panel2 = new JPanel();
        panel2.setLayout(new GridLayoutManager(1, 1, new Insets(0, 0, 0, 0), -1, -1));
        dataBaseAndServer.add(panel2, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, new Dimension(210, -1), new Dimension(210, -1), new Dimension(210, -1), 0, false));
        dbTypeLabel = new JLabel();
        dbTypeLabel.setText("Тип базы данных");
        panel2.add(dbTypeLabel, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        final Spacer spacer1 = new Spacer();
        dataBaseAndServer.add(spacer1, new GridConstraints(0, 2, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, 1, null, null, null, 0, false));
        dbTypeComboBox = new JComboBox();
        dataBaseAndServer.add(dbTypeComboBox, new GridConstraints(0, 1, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        final JPanel panel3 = new JPanel();
        panel3.setLayout(new GridLayoutManager(1, 3, new Insets(0, 0, 0, 0), -1, -1));
        serverSettingsContainer.add(panel3, new GridConstraints(1, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, null, null, null, 0, false));
        final JPanel panel4 = new JPanel();
        panel4.setLayout(new GridLayoutManager(1, 2, new Insets(0, 0, 0, 0), -1, -1));
        panel3.add(panel4, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, new Dimension(210, -1), new Dimension(210, -1), new Dimension(210, -1), 0, false));
        dbUrlLabel = new JLabel();
        dbUrlLabel.setText("URL подключения");
        panel4.add(dbUrlLabel, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        dbUrlValue = new JTextField();
        panel3.add(dbUrlValue, new GridConstraints(0, 1, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, GridConstraints.SIZEPOLICY_FIXED, null, new Dimension(150, -1), null, 0, false));
        final Spacer spacer2 = new Spacer();
        panel3.add(spacer2, new GridConstraints(0, 2, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, 1, null, null, null, 0, false));
        final JPanel panel5 = new JPanel();
        panel5.setLayout(new GridLayoutManager(1, 3, new Insets(0, 0, 0, 0), -1, -1));
        serverSettingsContainer.add(panel5, new GridConstraints(2, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, null, null, null, 0, false));
        final JPanel panel6 = new JPanel();
        panel6.setLayout(new GridLayoutManager(1, 1, new Insets(0, 0, 0, 0), -1, -1));
        panel5.add(panel6, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, new Dimension(210, -1), new Dimension(210, -1), new Dimension(210, -1), 0, false));
        webPortLabel = new JLabel();
        webPortLabel.setText("Порт web-странички");
        panel6.add(webPortLabel, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        final Spacer spacer3 = new Spacer();
        panel5.add(spacer3, new GridConstraints(0, 2, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, 1, null, null, null, 0, false));
        webPortValue = new JTextField();
        panel5.add(webPortValue, new GridConstraints(0, 1, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, GridConstraints.SIZEPOLICY_FIXED, null, new Dimension(150, -1), null, 0, false));
        final JPanel panel7 = new JPanel();
        panel7.setLayout(new GridLayoutManager(1, 3, new Insets(0, 0, 0, 0), -1, -1));
        serverSettingsContainer.add(panel7, new GridConstraints(3, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, null, null, null, 0, false));
        final JPanel panel8 = new JPanel();
        panel8.setLayout(new GridLayoutManager(1, 1, new Insets(0, 0, 0, 0), -1, -1));
        panel7.add(panel8, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, new Dimension(210, -1), new Dimension(210, -1), new Dimension(210, -1), 0, false));
        dbConnectionLoginLabel = new JLabel();
        dbConnectionLoginLabel.setText("Логин базы данных");
        panel8.add(dbConnectionLoginLabel, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        final Spacer spacer4 = new Spacer();
        panel7.add(spacer4, new GridConstraints(0, 2, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, 1, null, null, null, 0, false));
        dbConnectionLoginValue = new JTextField();
        panel7.add(dbConnectionLoginValue, new GridConstraints(0, 1, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, GridConstraints.SIZEPOLICY_FIXED, null, new Dimension(150, -1), null, 0, false));
        final JPanel panel9 = new JPanel();
        panel9.setLayout(new GridLayoutManager(1, 3, new Insets(0, 0, 0, 0), -1, -1));
        serverSettingsContainer.add(panel9, new GridConstraints(4, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, null, null, null, 0, false));
        final JPanel panel10 = new JPanel();
        panel10.setLayout(new GridLayoutManager(1, 1, new Insets(0, 0, 0, 0), -1, -1));
        panel9.add(panel10, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, new Dimension(210, -1), new Dimension(210, -1), new Dimension(210, -1), 0, false));
        dbConnectionPasswordLabel = new JLabel();
        dbConnectionPasswordLabel.setText("Пароль базы данных");
        panel10.add(dbConnectionPasswordLabel, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        final Spacer spacer5 = new Spacer();
        panel9.add(spacer5, new GridConstraints(0, 2, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, 1, null, null, null, 0, false));
        dbConnectionPasswordValue = new JTextField();
        panel9.add(dbConnectionPasswordValue, new GridConstraints(0, 1, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, GridConstraints.SIZEPOLICY_FIXED, null, new Dimension(150, -1), null, 0, false));
        offlineModeEnabled = new JCheckBox();
        offlineModeEnabled.setText("автономный режим (использовать встроенню базу данных)");
        serverSettingsContainer.add(offlineModeEnabled, new GridConstraints(5, 0, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        serverStartStopContainer = new JPanel();
        serverStartStopContainer.setLayout(new GridLayoutManager(2, 4, new Insets(0, 0, 0, 0), -1, -1));
        panel1.add(serverStartStopContainer, new GridConstraints(1, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, null, null, null, 0, false));
        serverStateIndicator = new JPanel();
        serverStateIndicator.setLayout(new GridLayoutManager(1, 3, new Insets(0, 0, 0, 0), -1, -1));
        serverStartStopContainer.add(serverStateIndicator, new GridConstraints(0, 0, 1, 4, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, null, null, null, 0, false));
        stateLampContainer = new JPanel();
        stateLampContainer.setLayout(new GridLayoutManager(1, 1, new Insets(0, 0, 0, 0), -1, -1));
        serverStateIndicator.add(stateLampContainer, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, null, null, null, 0, false));
        final Spacer spacer6 = new Spacer();
        serverStateIndicator.add(spacer6, new GridConstraints(0, 2, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, 1, null, null, null, 0, false));
        serverStatusLabel = new JLabel();
        serverStatusLabel.setText("Сервер не запущен");
        serverStateIndicator.add(serverStatusLabel, new GridConstraints(0, 1, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        final Spacer spacer7 = new Spacer();
        serverStartStopContainer.add(spacer7, new GridConstraints(1, 1, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_VERTICAL, 1, GridConstraints.SIZEPOLICY_WANT_GROW, null, null, null, 0, false));
        runServerBtn = new JButton();
        runServerBtn.setText("Запустить сервер");
        serverStartStopContainer.add(runServerBtn, new GridConstraints(1, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        stopServerBtn = new JButton();
        stopServerBtn.setText("Остановить сервер");
        serverStartStopContainer.add(stopServerBtn, new GridConstraints(1, 3, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        final Spacer spacer8 = new Spacer();
        serverStartStopContainer.add(spacer8, new GridConstraints(1, 2, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, 1, null, null, null, 0, false));
        final JPanel panel11 = new JPanel();
        panel11.setLayout(new GridLayoutManager(1, 3, new Insets(0, 0, 0, 0), -1, -1));
        panel1.add(panel11, new GridConstraints(3, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, null, null, null, 0, false));
        saveBtn = new JButton();
        saveBtn.setText("Сохранить");
        panel11.add(saveBtn, new GridConstraints(0, 2, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        final Spacer spacer9 = new Spacer();
        panel11.add(spacer9, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, 1, null, null, null, 0, false));
        cancelBtn = new JButton();
        cancelBtn.setText("Отмена");
        panel11.add(cancelBtn, new GridConstraints(0, 1, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        usersWebGui = new JPanel();
        usersWebGui.setLayout(new GridLayoutManager(4, 2, new Insets(0, 0, 0, 0), -1, -1));
        panel1.add(usersWebGui, new GridConstraints(2, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, null, null, null, 0, false));
        userListTitelLabel = new JLabel();
        userListTitelLabel.setText("Список разрешенных пользователей");
        usersWebGui.add(userListTitelLabel, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        final Spacer spacer10 = new Spacer();
        usersWebGui.add(spacer10, new GridConstraints(0, 1, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, 1, null, null, null, 0, false));
        userContainer = new JPanel();
        userContainer.setLayout(new GridLayoutManager(3, 1, new Insets(0, 0, 0, 0), -1, -1));
        usersWebGui.add(userContainer, new GridConstraints(1, 0, 1, 2, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, null, null, null, 0, false));
        titleContainer = new JPanel();
        titleContainer.setLayout(new GridLayoutManager(1, 4, new Insets(0, 0, 0, 0), -1, -1));
        userContainer.add(titleContainer, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, null, null, null, 0, false));
        userNameTitleContainer = new JPanel();
        userNameTitleContainer.setLayout(new GridLayoutManager(1, 1, new Insets(0, 0, 0, 0), -1, -1));
        titleContainer.add(userNameTitleContainer, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, new Dimension(100, -1), new Dimension(100, -1), new Dimension(100, -1), 0, false));
        final Spacer spacer11 = new Spacer();
        titleContainer.add(spacer11, new GridConstraints(0, 3, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, 1, null, null, null, 0, false));
        userRoleTitleContiner = new JPanel();
        userRoleTitleContiner.setLayout(new GridLayoutManager(1, 1, new Insets(0, 0, 0, 0), -1, -1));
        titleContainer.add(userRoleTitleContiner, new GridConstraints(0, 1, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, new Dimension(100, -1), new Dimension(100, -1), new Dimension(100, -1), 0, false));
        actionsTitleContiner = new JPanel();
        actionsTitleContiner.setLayout(new GridLayoutManager(1, 1, new Insets(0, 0, 0, 0), -1, -1));
        titleContainer.add(actionsTitleContiner, new GridConstraints(0, 2, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, new Dimension(210, -1), new Dimension(210, -1), new Dimension(210, -1), 0, false));
        final Spacer spacer12 = new Spacer();
        userContainer.add(spacer12, new GridConstraints(2, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_VERTICAL, 1, GridConstraints.SIZEPOLICY_WANT_GROW, null, null, null, 0, false));
        someUserContent = new JPanel();
        someUserContent.setLayout(new GridLayoutManager(1, 4, new Insets(0, 0, 0, 0), -1, -1));
        userContainer.add(someUserContent, new GridConstraints(1, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, null, null, null, 0, false));
        someUserNameContainer = new JPanel();
        someUserNameContainer.setLayout(new GridLayoutManager(1, 1, new Insets(0, 0, 0, 0), -1, -1));
        someUserContent.add(someUserNameContainer, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, new Dimension(100, -1), new Dimension(100, -1), new Dimension(100, -1), 0, false));
        userNameValue = new JLabel();
        userNameValue.setText("Андрей");
        someUserNameContainer.add(userNameValue, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        final Spacer spacer13 = new Spacer();
        someUserContent.add(spacer13, new GridConstraints(0, 3, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, 1, null, null, null, 0, false));
        someUserRoleContainer = new JPanel();
        someUserRoleContainer.setLayout(new GridLayoutManager(1, 1, new Insets(0, 0, 0, 0), -1, -1));
        someUserContent.add(someUserRoleContainer, new GridConstraints(0, 1, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, new Dimension(100, -1), new Dimension(100, -1), new Dimension(100, -1), 0, false));
        userRoleValue = new JLabel();
        userRoleValue.setText("Администратор");
        someUserRoleContainer.add(userRoleValue, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        someUserActionsContainer = new JPanel();
        someUserActionsContainer.setLayout(new GridLayoutManager(1, 2, new Insets(0, 0, 0, 0), -1, -1));
        someUserContent.add(someUserActionsContainer, new GridConstraints(0, 2, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, new Dimension(210, -1), new Dimension(210, -1), new Dimension(210, -1), 0, false));
        editSomeUserBtn = new JButton();
        editSomeUserBtn.setText("Изменить");
        someUserActionsContainer.add(editSomeUserBtn, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        removeSomeUserBtn = new JButton();
        removeSomeUserBtn.setText("Удалить");
        someUserActionsContainer.add(removeSomeUserBtn, new GridConstraints(0, 1, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        addNewuserLabel = new JLabel();
        addNewuserLabel.setText("Добавить нового пользователя");
        usersWebGui.add(addNewuserLabel, new GridConstraints(2, 0, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        final JPanel panel12 = new JPanel();
        panel12.setLayout(new GridLayoutManager(5, 3, new Insets(0, 0, 0, 0), -1, -1));
        usersWebGui.add(panel12, new GridConstraints(3, 0, 1, 2, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, null, null, null, 0, false));
        final JPanel panel13 = new JPanel();
        panel13.setLayout(new GridLayoutManager(1, 3, new Insets(0, 0, 0, 0), -1, -1));
        panel12.add(panel13, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, null, null, null, 0, false));
        final JPanel panel14 = new JPanel();
        panel14.setLayout(new GridLayoutManager(1, 1, new Insets(0, 0, 0, 0), -1, -1));
        panel13.add(panel14, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, new Dimension(210, -1), new Dimension(210, -1), new Dimension(210, -1), 0, false));
        newUserLoginLabel = new JLabel();
        newUserLoginLabel.setText("Логин");
        panel14.add(newUserLoginLabel, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        final Spacer spacer14 = new Spacer();
        panel13.add(spacer14, new GridConstraints(0, 2, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, 1, null, null, null, 0, false));
        newUserLoginValue = new JTextField();
        panel13.add(newUserLoginValue, new GridConstraints(0, 1, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, GridConstraints.SIZEPOLICY_FIXED, null, new Dimension(150, -1), null, 0, false));
        final Spacer spacer15 = new Spacer();
        panel12.add(spacer15, new GridConstraints(0, 2, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, 1, null, null, null, 0, false));
        final Spacer spacer16 = new Spacer();
        panel12.add(spacer16, new GridConstraints(4, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_VERTICAL, 1, GridConstraints.SIZEPOLICY_WANT_GROW, null, null, null, 0, false));
        final JPanel panel15 = new JPanel();
        panel15.setLayout(new GridLayoutManager(1, 3, new Insets(0, 0, 0, 0), -1, -1));
        panel12.add(panel15, new GridConstraints(1, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, null, null, null, 0, false));
        final JPanel panel16 = new JPanel();
        panel16.setLayout(new GridLayoutManager(1, 1, new Insets(0, 0, 0, 0), -1, -1));
        panel15.add(panel16, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, new Dimension(210, -1), new Dimension(210, -1), new Dimension(210, -1), 0, false));
        newUserPasswordLabel = new JLabel();
        newUserPasswordLabel.setText("Пароль");
        panel16.add(newUserPasswordLabel, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        final Spacer spacer17 = new Spacer();
        panel15.add(spacer17, new GridConstraints(0, 2, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, 1, null, null, null, 0, false));
        newUserPasswordValue = new JTextField();
        panel15.add(newUserPasswordValue, new GridConstraints(0, 1, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, GridConstraints.SIZEPOLICY_FIXED, null, new Dimension(150, -1), null, 0, false));
        final JPanel panel17 = new JPanel();
        panel17.setLayout(new GridLayoutManager(1, 3, new Insets(0, 0, 0, 0), -1, -1));
        panel12.add(panel17, new GridConstraints(2, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, null, null, null, 0, false));
        final JPanel panel18 = new JPanel();
        panel18.setLayout(new GridLayoutManager(1, 1, new Insets(0, 0, 0, 0), -1, -1));
        panel17.add(panel18, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, new Dimension(210, -1), new Dimension(210, -1), new Dimension(210, -1), 0, false));
        newUserRoleLabel = new JLabel();
        newUserRoleLabel.setText("Роль");
        panel18.add(newUserRoleLabel, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        final Spacer spacer18 = new Spacer();
        panel17.add(spacer18, new GridConstraints(0, 2, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, 1, null, null, null, 0, false));
        newUserRoleValue = new JComboBox();
        panel17.add(newUserRoleValue, new GridConstraints(0, 1, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        addNewUserBT = new JButton();
        addNewUserBT.setText("Добавить пользователя");
        panel12.add(addNewUserBT, new GridConstraints(3, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        final Spacer spacer19 = new Spacer();
        panel12.add(spacer19, new GridConstraints(3, 1, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, 1, null, null, null, 0, false));
        final Spacer spacer20 = new Spacer();
        panel1.add(spacer20, new GridConstraints(4, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_VERTICAL, 1, GridConstraints.SIZEPOLICY_WANT_GROW, null, null, null, 0, false));
    }

    /**
     * @noinspection ALL
     */
    public JComponent $$$getRootComponent$$$() {
        return panel1;
    }
}
