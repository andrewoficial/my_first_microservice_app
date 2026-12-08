package org.example.gui.settings.server;

import com.intellij.uiDesigner.core.GridConstraints;
import com.intellij.uiDesigner.core.GridLayoutManager;
import com.intellij.uiDesigner.core.Spacer;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.example.Main;
import org.example.gui.devices.stu.mcps.control.LampIndicator;
import org.example.services.SettingsService;
import org.example.web.entity.MyUser;
import org.example.web.service.userServ.UserAccountService;
import org.springframework.context.ApplicationContext;

import javax.swing.*;
import java.awt.*;
import java.awt.event.HierarchyEvent;
import java.awt.event.ItemEvent;
import java.util.List;
import java.util.Locale;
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
    private static final String POSTGRES_LABEL = "PostgreSQL";
    private static final String H2_LABEL = "H2 (встроенная)";
    private static final String ROLE_ADMIN_LABEL = "Администратор";
    private static final String ROLE_USER_LABEL = "Пользователь";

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

    private final SettingsService settingsService;
    private final LampIndicator serverStateLamp = new LampIndicator();
    private final Timer stateTimer = new Timer("server-state-indicator", true);

    private boolean syncDbType = false;
    private String onlineUrl;
    private String onlineLogin;
    private String onlinePassword;
    private String knownProfile;
    private long userListRequest;

    public ServerSettingsPanel(SettingsService settingsService) {
        this.settingsService = settingsService;

        stateLampContainer.add(serverStateLamp, new GridConstraints(0, 0, 1, 1,
                GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_NONE,
                GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED,
                null, null, null, 0, false));

        dbTypeComboBox.addItem(POSTGRES_LABEL);
        dbTypeComboBox.addItem(H2_LABEL);
        newUserRoleValue.addItem(ROLE_ADMIN_LABEL);
        newUserRoleValue.addItem(ROLE_USER_LABEL);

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
        SettingsService.ServerSettings settings = settingsService.loadServerSettings();
        webPortValue.setText(settings.webPort());
        dbUrlValue.setText(settings.dbUrl());
        dbConnectionLoginValue.setText(settings.dbLogin());
        dbConnectionPasswordValue.setText(settings.dbPassword());
        if (settings.offlineMode()) {
            onlineUrl = SettingsService.POSTGRES_URL;
            onlineLogin = "";
            onlinePassword = "";
        } else {
            onlineUrl = settings.dbUrl().trim();
            onlineLogin = settings.dbLogin();
            onlinePassword = settings.dbPassword();
        }
        applyOfflineMode(settings.offlineMode());
    }

    private void applyOfflineMode(boolean offline) {
        syncDbType = true;
        try {
            if (offline) {
                rememberOnlineValues();
                dbUrlValue.setText(SettingsService.H2_URL);
                dbConnectionLoginValue.setText(SettingsService.H2_LOGIN);
                dbConnectionPasswordValue.setText("");
            } else {
                dbUrlValue.setText(onlineUrl == null || onlineUrl.isBlank()
                        ? SettingsService.POSTGRES_URL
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
        SettingsService.ServerSettings saved = settingsService.saveServerSettings(
                new SettingsService.ServerSettings(
                        webPortValue.getText(),
                        offlineModeEnabled.isSelected(),
                        dbUrlValue.getText(),
                        dbConnectionLoginValue.getText(),
                        dbConnectionPasswordValue.getText()
                ));
        if (!saved.offlineMode()) {
            onlineUrl = saved.dbUrl();
            onlineLogin = saved.dbLogin();
            onlinePassword = saved.dbPassword();
        }
        webPortValue.setText(saved.webPort());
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
            serverStatusLabel.setText("Сервер запущен (web, порт " + settingsService.currentWebPort() + ")");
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
        addTitleLabel(actionsTitleContiner, "Действия");

        addNewUserBT.addActionListener(event -> addNewUser());
        setUserEditingEnabled(false);
    }

    private void setUserEditingEnabled(boolean enabled) {
        newUserLoginValue.setEnabled(enabled);
        newUserPasswordValue.setEnabled(enabled);
        newUserRoleValue.setEnabled(enabled);
        addNewUserBT.setEnabled(enabled);
        addNewUserBT.setToolTipText(enabled
                ? "Добавить пользователя в базу данных"
                : "Запустите сервер, чтобы управлять пользователями");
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

    private void reloadUserList() {
        refreshUserList(Main.activeProfile());
    }

    private List<MyUser> loadDatabaseUsers() {
        UserAccountService service = resolveUserAccountService();
        if (service == null) {
            return List.of();
        }
        try {
            return service.listUsers();
        } catch (RuntimeException e) {
            log.debug("Список пользователей из БД недоступен: {}", e.getMessage());
            return List.of();
        }
    }

    private UserAccountService resolveUserAccountService() {
        ApplicationContext context = Main.activeContext();
        if (context == null) {
            return null;
        }
        try {
            return context.getBeanProvider(UserAccountService.class).getIfAvailable();
        } catch (RuntimeException e) {
            log.debug("Сервис пользователей недоступен: {}", e.getMessage());
            return null;
        }
    }

    private void renderUserList(String profile, List<MyUser> databaseUsers) {
        boolean serverRunning = profile.contains("srv-");
        boolean canEdit = serverRunning && resolveUserAccountService() != null;
        setUserEditingEnabled(canEdit);

        userContainer.removeAll();
        int contentRows = Math.max(databaseUsers.size(), 1);
        userContainer.setLayout(new GridLayoutManager(contentRows + 2, 1,
                new Insets(0, 0, 0, 0), -1, -1));
        userContainer.add(titleContainer, new GridConstraints(0, 0, 1, 1,
                GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH,
                GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW,
                GridConstraints.SIZEPOLICY_FIXED,
                null, null, null, 0, false));

        if (!serverRunning) {
            addUserListMessage("Сервер не запущен — список пользователей недоступен");
        } else if (databaseUsers.isEmpty()) {
            addUserListMessage(canEdit
                    ? "В базе данных нет пользователей"
                    : "Хранилище пользователей недоступно");
        } else {
            for (int i = 0; i < databaseUsers.size(); i++) {
                userContainer.add(createUserRow(databaseUsers.get(i)), rowConstraints(i + 1));
            }
        }
        userContainer.add(new Spacer(), new GridConstraints(contentRows + 1, 0, 1, 1,
                GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_VERTICAL,
                1, GridConstraints.SIZEPOLICY_WANT_GROW,
                null, null, null, 0, false));

        userContainer.revalidate();
        userContainer.repaint();
    }

    private void addUserListMessage(String message) {
        userContainer.add(new JLabel(message), new GridConstraints(1, 0, 1, 1,
                GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE,
                GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED,
                null, null, null, 0, false));
    }

    private GridConstraints rowConstraints(int row) {
        return new GridConstraints(row, 0, 1, 1,
                GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH,
                GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW,
                GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW,
                null, null, null, 0, false);
    }

    private JPanel createUserRow(MyUser user) {
        JPanel content = new JPanel();
        content.setLayout(new GridLayoutManager(1, 4,
                new Insets(0, 0, 0, 0), -1, -1));
        content.add(fixedWidthCell(user.getName(), 100), cellConstraints(0, 100));
        content.add(fixedWidthCell(roleText(user.getRole()), 100), cellConstraints(1, 100));
        content.add(createUserActions(user), cellConstraints(2, 210));
        content.add(new Spacer(), new GridConstraints(0, 3, 1, 1,
                GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL,
                GridConstraints.SIZEPOLICY_WANT_GROW, 1,
                null, null, null, 0, false));
        return content;
    }

    private JPanel createUserActions(MyUser user) {
        JPanel actions = new JPanel();
        actions.setLayout(new GridLayoutManager(1, 2,
                new Insets(0, 0, 0, 0), -1, -1));

        JButton edit = new JButton("Изменить");
        edit.addActionListener(event -> editUser(user));
        actions.add(edit, new GridConstraints(0, 0, 1, 1,
                GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL,
                GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW,
                GridConstraints.SIZEPOLICY_FIXED,
                null, null, null, 0, false));

        JButton remove = new JButton("Удалить");
        remove.addActionListener(event -> deleteUser(user));
        actions.add(remove, new GridConstraints(0, 1, 1, 1,
                GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL,
                GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW,
                GridConstraints.SIZEPOLICY_FIXED,
                null, null, null, 0, false));
        return actions;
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

    private void addNewUser() {
        UserAccountService service = resolveUserAccountService();
        if (service == null) {
            showUserMessage("Хранилище пользователей недоступно. Запустите сервер.",
                    JOptionPane.ERROR_MESSAGE);
            return;
        }

        String name = newUserLoginValue.getText() == null
                ? "" : newUserLoginValue.getText().trim();
        String password = newUserPasswordValue.getText();
        if (name.isEmpty()) {
            showUserMessage("Введите логин пользователя.", JOptionPane.WARNING_MESSAGE);
            return;
        }
        if (password == null || password.isBlank()) {
            showUserMessage("Введите пароль пользователя.", JOptionPane.WARNING_MESSAGE);
            return;
        }

        String role = roleValue(newUserRoleValue.getSelectedItem());
        runUserOperationAsync(
                () -> service.createUser(name, password, role),
                () -> {
                    clearNewUserForm();
                    showUserMessage("Пользователь \"" + name + "\" добавлен.",
                            JOptionPane.INFORMATION_MESSAGE);
                });
    }

    private void editUser(MyUser user) {
        if (user == null || user.getId() == null) {
            return;
        }
        UserAccountService service = resolveUserAccountService();
        if (service == null) {
            showUserMessage("Хранилище пользователей недоступно. Запустите сервер.",
                    JOptionPane.ERROR_MESSAGE);
            return;
        }

        JTextField nameField = new JTextField(user.getName() == null ? "" : user.getName(), 20);
        JComboBox<String> roleCombo = new JComboBox<>(
                new String[]{ROLE_ADMIN_LABEL, ROLE_USER_LABEL});
        roleCombo.setSelectedItem(roleLabel(user.getRole()));

        JPasswordField passwordField = new JPasswordField(20);
        char echoChar = passwordField.getEchoChar();
        JCheckBox showPassword = new JCheckBox("Показать вводимый пароль");
        showPassword.addItemListener(event -> passwordField.setEchoChar(
                showPassword.isSelected() ? (char) 0 : echoChar));

        JButton storedPasswordButton = new JButton("Текущий пароль");

        JPanel form = new JPanel(new GridBagLayout());
        storedPasswordButton.addActionListener(event -> showStoredPassword(user, form));
        addFormRow(form, 0, "Логин", nameField);
        addFormRow(form, 1, "Роль", roleCombo);
        addFormRow(form, 2, "Новый пароль", passwordField);
        addFormSpan(form, 3, showPassword);
        addFormSpan(form, 4, storedPasswordButton);
        addFormSpan(form, 5, new JLabel(
                "<html><i>Оставьте поле пароля пустым, чтобы сохранить текущий.</i></html>"));

        int result = JOptionPane.showConfirmDialog(panel1, form, "Изменить пользователя",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (result != JOptionPane.OK_OPTION) {
            return;
        }

        String name = nameField.getText() == null ? "" : nameField.getText().trim();
        if (name.isEmpty()) {
            showUserMessage("Введите логин пользователя.", JOptionPane.WARNING_MESSAGE);
            return;
        }
        String password = new String(passwordField.getPassword());
        String role = roleValue(roleCombo.getSelectedItem());
        runUserOperationAsync(
                () -> service.updateUser(user.getId(), name, password, role),
                () -> showUserMessage("Пользователь \"" + name + "\" сохранён.",
                        JOptionPane.INFORMATION_MESSAGE));
    }

    private void deleteUser(MyUser user) {
        if (user == null || user.getId() == null) {
            return;
        }
        int result = JOptionPane.showConfirmDialog(panel1,
                "Удалить пользователя \"" + user.getName() + "\"?",
                "Удаление пользователя", JOptionPane.YES_NO_OPTION,
                JOptionPane.WARNING_MESSAGE);
        if (result != JOptionPane.YES_OPTION) {
            return;
        }
        UserAccountService service = resolveUserAccountService();
        if (service == null) {
            showUserMessage("Хранилище пользователей недоступно. Запустите сервер.",
                    JOptionPane.ERROR_MESSAGE);
            return;
        }
        runUserOperationAsync(() -> service.deleteUser(user.getId()), () -> {
        });
    }

    private void showStoredPassword(MyUser user, Component parent) {
        String stored = user == null ? null : user.getPassword();
        String message;
        if (stored == null || stored.isBlank()) {
            message = "Пароль не задан.";
        } else if (UserAccountService.isPasswordHashed(stored)) {
            message = "Текущий пароль хранится в виде необратимого хеша BCrypt и не может "
                    + "быть показан. Чтобы сменить пароль, введите новый в поле "
                    + "\"Новый пароль\".";
        } else {
            message = "Текущий пароль: " + stored;
        }
        JOptionPane.showMessageDialog(parent == null ? panel1 : parent, message,
                "Текущий пароль", JOptionPane.INFORMATION_MESSAGE);
    }

    private void addFormRow(JPanel form, int row, String label, JComponent component) {
        GridBagConstraints labelConstraints = formConstraints(0, row);
        labelConstraints.weightx = 0;
        labelConstraints.fill = GridBagConstraints.NONE;
        form.add(new JLabel(label), labelConstraints);

        GridBagConstraints fieldConstraints = formConstraints(1, row);
        fieldConstraints.weightx = 1;
        form.add(component, fieldConstraints);
    }

    private void addFormSpan(JPanel form, int row, JComponent component) {
        GridBagConstraints constraints = formConstraints(0, row);
        constraints.gridwidth = 2;
        form.add(component, constraints);
    }

    private GridBagConstraints formConstraints(int column, int row) {
        GridBagConstraints constraints = new GridBagConstraints();
        constraints.gridx = column;
        constraints.gridy = row;
        constraints.insets = new Insets(4, 4, 4, 4);
        constraints.anchor = GridBagConstraints.WEST;
        constraints.fill = GridBagConstraints.HORIZONTAL;
        return constraints;
    }

    private void runUserOperationAsync(Runnable operation, Runnable onSuccess) {
        CompletableFuture.runAsync(operation).whenComplete((ignored, error) ->
                SwingUtilities.invokeLater(() -> {
                    if (error != null) {
                        showUserError(error);
                        return;
                    }
                    onSuccess.run();
                    reloadUserList();
                }));
    }

    private void showUserError(Throwable error) {
        Throwable cause = error;
        while (cause.getCause() != null && cause.getCause() != cause) {
            cause = cause.getCause();
        }
        String message = cause.getMessage();
        if (message == null || message.isBlank()) {
            message = cause.getClass().getSimpleName();
        }
        showUserMessage(message, JOptionPane.ERROR_MESSAGE);
    }

    private void showUserMessage(String message, int messageType) {
        JOptionPane.showMessageDialog(panel1, message, "Пользователи", messageType);
    }

    private void clearNewUserForm() {
        newUserLoginValue.setText("");
        newUserPasswordValue.setText("");
        newUserRoleValue.setSelectedIndex(0);
    }

    private static String roleValue(Object selectedItem) {
        return ROLE_USER_LABEL.equals(selectedItem)
                ? UserAccountService.ROLE_USER
                : UserAccountService.ROLE_ADMIN;
    }

    private String roleLabel(String role) {
        return role != null && role.toUpperCase(Locale.ROOT).contains("ADMIN")
                ? ROLE_ADMIN_LABEL
                : ROLE_USER_LABEL;
    }

    private String roleText(String role) {
        if (role == null || role.isBlank()) {
            return "—";
        }
        String upper = role.toUpperCase(Locale.ROOT);
        boolean admin = upper.contains("ADMIN");
        boolean user = upper.contains("USER");
        if (admin && user) {
            return "Администратор, пользователь";
        }
        if (admin) {
            return ROLE_ADMIN_LABEL;
        }
        if (user) {
            return ROLE_USER_LABEL;
        }
        return role;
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
        final Spacer spacer2 = new Spacer();
        panel3.add(spacer2, new GridConstraints(0, 2, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, 1, null, null, null, 0, false));
        dbUrlValue = new JTextField();
        panel3.add(dbUrlValue, new GridConstraints(0, 1, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, GridConstraints.SIZEPOLICY_FIXED, null, new Dimension(150, -1), null, 0, false));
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
