package org.example.gui.main.left;

import com.intellij.uiDesigner.core.GridConstraints;
import com.intellij.uiDesigner.core.GridLayoutManager;
import com.intellij.uiDesigner.core.Spacer;
import org.example.gui.devices.esp32.kantser.emu.ble.LampIndicator;
import org.example.services.transport.ble.BleDeviceEntry;

import javax.swing.*;
import java.awt.*;

/**
 * Карточка параметров BLE-подключения (CardLayout MainWindow, по образцу hidParamForm):
 * статус адаптера, поиск устройств, выбор устройства, открытие/закрытие NUS-соединения.
 * Логика — в MainWindow; форма отдаёт типизированные геттеры.
 */
public class bleParamForm {

    private JPanel jpBleSetup;
    private JLabel jlbBleAdapterStatus;
    private JComboBox<BleDeviceEntry> jcbBleFound;
    private JButton jbBleScan;
    private JButton jbBleOpen;
    private JButton jbBleClose;
    private JPanel jpBleLampContainer;
    private JLabel jlbBleState;
    private LampIndicator bleLamp;

    public bleParamForm() {
        buildUi();
    }

    private void buildUi() {
        jpBleSetup = new JPanel();
        jpBleSetup.setLayout(new GridLayoutManager(6, 1, new Insets(0, 0, 0, 0), -1, 4));

        JPanel adapterRow = new JPanel(new GridLayoutManager(1, 3, new Insets(0, 0, 0, 0), -1, -1));
        JLabel adapterLabel = new JLabel("Bluetooth-адаптер:");
        adapterRow.add(adapterLabel, new GridConstraints(0, 0, 1, 1,
                GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE,
                GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        jlbBleAdapterStatus = new JLabel("—");
        jlbBleAdapterStatus.setToolTipText("Состояние Bluetooth-радио системы");
        adapterRow.add(jlbBleAdapterStatus, new GridConstraints(0, 2, 1, 1,
                GridConstraints.ANCHOR_WEST, GridConstraints.FILL_HORIZONTAL,
                GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        adapterRow.add(new Spacer(), new GridConstraints(0, 1, 1, 1,
                GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL,
                GridConstraints.SIZEPOLICY_WANT_GROW, 1, null, null, null, 0, false));
        jpBleSetup.add(adapterRow, new GridConstraints(0, 0, 1, 1,
                GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, 1, 1, null, null, null, 0, false));

        JPanel foundRow = new JPanel(new GridLayoutManager(1, 3, new Insets(0, 0, 0, 0), -1, -1));
        JLabel foundLabel = new JLabel("Найденные:");
        foundRow.add(foundLabel, new GridConstraints(0, 0, 1, 1,
                GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE,
                GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        jcbBleFound = new JComboBox<>();
        jcbBleFound.setToolTipText("BLE-устройства из последнего скана");
        foundRow.add(jcbBleFound, new GridConstraints(0, 2, 1, 1,
                GridConstraints.ANCHOR_WEST, GridConstraints.FILL_HORIZONTAL,
                GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED,
                new Dimension(160, -1), new Dimension(160, -1), new Dimension(160, -1), 0, false));
        foundRow.add(new Spacer(), new GridConstraints(0, 1, 1, 1,
                GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL,
                GridConstraints.SIZEPOLICY_WANT_GROW, 1, null, null, null, 0, false));
        jpBleSetup.add(foundRow, new GridConstraints(1, 0, 1, 1,
                GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, 1, 1, null, null, null, 0, false));

        jbBleScan = new JButton("Найти BLE-устройства");
        jbBleScan.setToolTipText("Сканирование эфира ~6 секунд (устройство должно быть в режиме рекламы)");
        jpBleSetup.add(jbBleScan, new GridConstraints(2, 0, 1, 1,
                GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL,
                GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW,
                GridConstraints.SIZEPOLICY_FIXED, new Dimension(260, 25), new Dimension(260, 25),
                new Dimension(400, 200), 0, false));

        JPanel openCloseRow = new JPanel(new GridLayoutManager(1, 2, new Insets(0, 0, 0, 0), -1, -1));
        jbBleOpen = new JButton("Открыть");
        openCloseRow.add(jbBleOpen, new GridConstraints(0, 0, 1, 1,
                GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_NONE,
                GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED,
                new Dimension(100, 25), new Dimension(119, 25), new Dimension(200, 200), 0, false));
        jbBleClose = new JButton("Закрыть");
        jbBleClose.setEnabled(false);
        openCloseRow.add(jbBleClose, new GridConstraints(0, 1, 1, 1,
                GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_NONE,
                GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED,
                new Dimension(100, 25), new Dimension(119, 25), new Dimension(200, 200), 0, false));
        jpBleSetup.add(openCloseRow, new GridConstraints(3, 0, 1, 1,
                GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL,
                GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_WANT_GROW, 1,
                new Dimension(240, 29), new Dimension(240, 29), null, 0, false));

        JPanel stateRow = new JPanel(new GridLayoutManager(1, 2, new Insets(0, 0, 0, 0), 6, -1));
        jpBleLampContainer = new JPanel(new GridLayoutManager(1, 1, new Insets(0, 0, 0, 0), -1, -1));
        bleLamp = new LampIndicator();
        bleLamp.setPreferredSize(new Dimension(14, 14));
        bleLamp.setLampColor(Color.RED);
        jpBleLampContainer.add(bleLamp, new GridConstraints(0, 0, 1, 1,
                GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_NONE, 1, 1, null, null, null, 0, false));
        stateRow.add(jpBleLampContainer, new GridConstraints(0, 0, 1, 1,
                GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE,
                GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        jlbBleState = new JLabel("BLE отключён");
        stateRow.add(jlbBleState, new GridConstraints(0, 1, 1, 1,
                GridConstraints.ANCHOR_WEST, GridConstraints.FILL_HORIZONTAL,
                GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        jpBleSetup.add(stateRow, new GridConstraints(4, 0, 1, 1,
                GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL,
                GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_WANT_GROW, 1,
                null, null, null, 0, false));

        jpBleSetup.add(new Spacer(), new GridConstraints(5, 0, 1, 1,
                GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_VERTICAL,
                GridConstraints.SIZEPOLICY_WANT_GROW, 1, null, null, null, 0, false));
    }

    /**
     * Панель для CardLayout MainWindow.
     */
    public JPanel getRootPanel() {
        return jpBleSetup;
    }

    public JComboBox<BleDeviceEntry> getFoundDevicesCombo() {
        return jcbBleFound;
    }

    public JButton getScanButton() {
        return jbBleScan;
    }

    public JButton getOpenButton() {
        return jbBleOpen;
    }

    public JButton getCloseButton() {
        return jbBleClose;
    }

    public JLabel getAdapterStatusLabel() {
        return jlbBleAdapterStatus;
    }

    public JLabel getStateLabel() {
        return jlbBleState;
    }

    public LampIndicator getStateLamp() {
        return bleLamp;
    }

    /**
     * Выбранное устройство (или null).
     */
    public BleDeviceEntry getSelectedDevice() {
        Object selected = jcbBleFound.getSelectedItem();
        return selected instanceof BleDeviceEntry entry ? entry : null;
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
        final JPanel panel1 = new JPanel();
        panel1.setLayout(new GridLayoutManager(1, 1, new Insets(0, 0, 0, 0), -1, -1));
    }
}
