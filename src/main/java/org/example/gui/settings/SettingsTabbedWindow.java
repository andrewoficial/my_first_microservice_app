package org.example.gui.settings;

import org.example.gui.settings.pool.PoolSettingsPanel;
import org.example.gui.settings.server.ServerSettingsPanel;
import org.example.utilites.properties.MyProperties;

import javax.swing.*;
import java.awt.*;

/**
 * Таббед-окно настроек. Вкладки собираются в коде, чтобы новую панель можно
 * было добавить одним вызовом без правки .form.
 */
public class SettingsTabbedWindow extends JDialog {

    private static final String SERVER_TAB_TITLE = "Управление сервером";
    private static final String POLLING_TAB_TITLE = "Опрос";

    private final JTabbedPane tabbedPane = new JTabbedPane();

    public SettingsTabbedWindow(MyProperties properties) {
        super((Frame) null, "Настройки", true);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setLayout(new BorderLayout());

        tabbedPane.addTab(SERVER_TAB_TITLE, new ServerSettingsPanel(properties));
        tabbedPane.addTab(POLLING_TAB_TITLE, new PoolSettingsPanel(properties));
        add(tabbedPane, BorderLayout.CENTER);

        pack();
        setSize(Math.max(getWidth(), 720), Math.max(getHeight(), 480));
        setLocationRelativeTo(null);
    }
}
