package org.example.gui.settings.pool;

import org.example.utilites.properties.MyProperties;

import javax.swing.*;
import java.awt.*;

/**
 * Новая панель настроек опроса. Переносит из старого окна логирования
 * блок синхронизации ответов и будет использоваться вкладкой «Опрос».
 */
public class PoolSettingsPanel extends JPanel {

    private static final String SYNC_ENABLED_TITLE = "Включить синхронизацию опроса";
    private static final String ALLOWED_DELTA_TITLE = "Допустимая разница в ответах (мс)";
    private static final String WINDOW_DELTA_TITLE = "Макс. время пропуска ответов (мс)";

    private final MyProperties properties;
    private final JCheckBox poolSyncEnabledCB = new JCheckBox(SYNC_ENABLED_TITLE);
    private final JTextField poolSyncAllowetTimeAnswerDeltaValue = new JTextField(8);
    private final JTextField poolSyncLimitTimeAnswerDeltaValue = new JTextField(8);
    private final JButton saveBtn = new JButton("Сохранить");
    private final JButton cancelBtn = new JButton("Отменить");

    public PoolSettingsPanel(MyProperties properties) {
        this.properties = properties;
        setLayout(new BorderLayout(12, 12));
        setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        add(buildAnswerSyncPanel(), BorderLayout.NORTH);

        poolSyncEnabledCB.addActionListener(event -> applySyncEnabled());
        saveBtn.addActionListener(event -> saveSettings());
        cancelBtn.addActionListener(event -> loadSettings());
        loadSettings();
    }

    private JComponent buildAnswerSyncPanel() {
        JPanel panel = new JPanel(new GridBagLayout());
        panel.setBorder(BorderFactory.createTitledBorder("Синхронизация ответов"));

        GridBagConstraints enabledConstraints = new GridBagConstraints();
        enabledConstraints.gridx = 0;
        enabledConstraints.gridy = 0;
        enabledConstraints.gridwidth = 2;
        enabledConstraints.anchor = GridBagConstraints.WEST;
        enabledConstraints.insets = new Insets(4, 0, 8, 8);
        panel.add(poolSyncEnabledCB, enabledConstraints);

        addSettingRow(panel, 1, new JLabel(ALLOWED_DELTA_TITLE),
                poolSyncAllowetTimeAnswerDeltaValue);
        addSettingRow(panel, 2, new JLabel(WINDOW_DELTA_TITLE),
                poolSyncLimitTimeAnswerDeltaValue);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        actions.add(saveBtn);
        actions.add(cancelBtn);
        GridBagConstraints actionsConstraints = new GridBagConstraints();
        actionsConstraints.gridx = 0;
        actionsConstraints.gridy = 3;
        actionsConstraints.gridwidth = 2;
        actionsConstraints.anchor = GridBagConstraints.WEST;
        actionsConstraints.insets = new Insets(10, 0, 0, 8);
        panel.add(actions, actionsConstraints);
        return panel;
    }

    private void addSettingRow(JPanel panel, int row, JLabel label, JTextField field) {
        GridBagConstraints labelConstraints = new GridBagConstraints();
        labelConstraints.gridx = 0;
        labelConstraints.gridy = row;
        labelConstraints.anchor = GridBagConstraints.WEST;
        labelConstraints.insets = new Insets(4, 0, 4, 8);
        panel.add(label, labelConstraints);

        GridBagConstraints fieldConstraints = new GridBagConstraints();
        fieldConstraints.gridx = 1;
        fieldConstraints.gridy = row;
        fieldConstraints.anchor = GridBagConstraints.WEST;
        fieldConstraints.fill = GridBagConstraints.HORIZONTAL;
        fieldConstraints.weightx = 1;
        fieldConstraints.insets = new Insets(4, 0, 4, 8);
        panel.add(field, fieldConstraints);
    }

    private void loadSettings() {
        poolSyncEnabledCB.setSelected(properties.getNeedSyncSavingAnswer());
        poolSyncAllowetTimeAnswerDeltaValue.setText(
                String.valueOf(properties.getSyncSavingAnswerTimerLimitMS()));
        poolSyncLimitTimeAnswerDeltaValue.setText(
                String.valueOf(properties.getSyncSavingAnswerWindowMS()));
        applySyncEnabled();
    }

    private void applySyncEnabled() {
        boolean enabled = poolSyncEnabledCB.isSelected();
        poolSyncAllowetTimeAnswerDeltaValue.setEnabled(enabled);
        poolSyncLimitTimeAnswerDeltaValue.setEnabled(enabled);
    }

    private void saveSettings() {
        if (!poolSyncEnabledCB.isSelected()) {
            properties.setNeedSyncSavingAnswer(false);
            return;
        }
        Integer allowedDelta = parsePositiveMillis(
                poolSyncAllowetTimeAnswerDeltaValue.getText(),
                ALLOWED_DELTA_TITLE);
        Integer windowDelta = parsePositiveMillis(
                poolSyncLimitTimeAnswerDeltaValue.getText(),
                WINDOW_DELTA_TITLE);
        if (allowedDelta == null || windowDelta == null) {
            return;
        }
        properties.setNeedSyncSavingAnswer(true);
        properties.setSyncSavingAnswerTimerLimitMS(allowedDelta);
        properties.setSyncSavingAnswerWindowMS(windowDelta);
        loadSettings();
        JOptionPane.showMessageDialog(this,
                "Настройки опроса сохранены.",
                "Опрос", JOptionPane.INFORMATION_MESSAGE);
    }

    private Integer parsePositiveMillis(String raw, String title) {
        String value = raw == null ? "" : raw.trim();
        if (!value.matches("\\d+")) {
            showInvalidValue(title, value);
            return null;
        }
        int parsed = Integer.parseInt(value);
        if (parsed <= 0) {
            showInvalidValue(title, value);
            return null;
        }
        return parsed;
    }

    private void showInvalidValue(String title, String value) {
        JOptionPane.showMessageDialog(this,
                "Некорректное значение \"" + value + "\" для поля \"" + title + "\".",
                "Опрос", JOptionPane.WARNING_MESSAGE);
    }
}
