package org.example.gui.devices.stu.mcps.control;

import com.fazecast.jSerialComm.SerialPort;
import com.intellij.uiDesigner.core.GridConstraints;
import com.intellij.uiDesigner.core.GridLayoutManager;
import com.intellij.uiDesigner.core.Spacer;
import org.example.protocols.devices.stu.mcps.AsyncLogger;
import org.example.services.transport.serial.BaudRatesList;

import javax.swing.*;
import java.awt.*;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.function.Consumer;
import java.util.prefs.Preferences;

import org.example.protocols.devices.stu.mcps.control.McpsCommunicationService;public class spbStuMcpsMain {
    private static final String PREFS_NODE = "org/example/gui/sbpStuMcps";
    private static final String LAST_PORT = "lastPort";

    private JPanel mainPanel;
    private JComboBox<String> portComboSelect;
    private JButton refreshBtn;
    private JButton openPortBtn;
    private JButton closePortBtn;
    private JLabel connectionLabel;
    private JButton seqBtn;
    private JPanel channelsPlaceholder;
    private JLabel logLabel;
    private JButton exitBtn;
    private JComboBox portComboSpeed;
    private JPanel comConnectionIndicatorContainer;
    private JPanel comConnectionIndicatorContainerLamp;
    private JPanel deviceConnectionIndicatorContainer;
    private JPanel deviceConnectionIndicatorContainerLamp;
    private JLabel deviceConnectionLabel;
    private JPanel generationStatusLamp;
    private JPanel connectionPanelContainer;
    private JPanel channelsPlaceholderContainer;
    private JButton openLogFileFolder;
    private JButton clearLogFileBtn;
    private JTextField minCommandIntervalMsInput;
    private JLabel queAlarm;
    private JPanel queAlarmContainer;
    private JPanel queAlarmIndicator;
    private JCheckBox backGroundPoolCB;
    private JLabel throttlingAlarmText;
    private JPanel throttlingAlarmIndicator;
    private JPanel throttlingAlarmContainer;

    private final AsyncLogger logger;
    private final McpsCommunicationService service;
    private final McpsChannelsPanel channelsPanel;
    private McpsSequencePulseDialog sequenceDialog;

    private final LampIndicator comLamp = new LampIndicator();
    private final LampIndicator deviceLamp = new LampIndicator();
    private final LampIndicator genLamp = new LampIndicator();
    private final LampIndicator queLamp = new LampIndicator();
    private final LampIndicator throttleLamp = new LampIndicator();
    private volatile int minCommandIntervalMs = 37;
    private boolean backgroundPollingBeforeSequence = true;
    private Consumer<String> deviceDetectionListener;
    private Timer deviceDetectionTimer;
    private Timer queueMonitorTimer;

    private static final double QUEUE_WARN_RATIO = 0.5;

    public spbStuMcpsMain() {
        logger = new AsyncLogger("mcps_communication.log");
        service = new McpsCommunicationService(logger);

        readMinCommandInterval();
        service.setMinCommandIntervalMs(minCommandIntervalMs);
        channelsPanel = new McpsChannelsPanel(service, logger, minCommandIntervalMs);

        channelsPlaceholder.setLayout(new BorderLayout());
        channelsPlaceholder.add(channelsPanel, BorderLayout.CENTER);

        comConnectionIndicatorContainerLamp.setLayout(new BorderLayout());
        comConnectionIndicatorContainerLamp.add(comLamp, BorderLayout.CENTER);
        deviceConnectionIndicatorContainerLamp.setLayout(new BorderLayout());
        deviceConnectionIndicatorContainerLamp.add(deviceLamp, BorderLayout.CENTER);
        queAlarmIndicator.setLayout(new BorderLayout());
        queAlarmIndicator.add(queLamp, BorderLayout.CENTER);
        throttlingAlarmIndicator.setLayout(new BorderLayout());
        throttlingAlarmIndicator.add(throttleLamp, BorderLayout.CENTER);

        for (BaudRatesList rate : BaudRatesList.values()) {
            portComboSpeed.addItem(String.valueOf(rate.getValue()));
        }
        portComboSpeed.setSelectedItem("115200");

        comLamp.setLampColor(Color.RED);
        deviceLamp.setLampColor(Color.RED);
        genLamp.setLampColor(Color.RED);
        queLamp.setLampColor(Color.GREEN);
        queAlarm.setText("Очередь команд отсутствует");
        throttleLamp.setLampColor(Color.GREEN);
        throttlingAlarmText.setText("Троттлинг не применялся");
        connectionLabel.setText("Порт закрыт");

        service.setThrottleListener(() -> SwingUtilities.invokeLater(() -> {
            throttleLamp.setLampColor(Color.RED);
            throttlingAlarmText.setText("Превышен темп команд, применён троттлинг");
        }));

        openPortBtn.addActionListener(e -> openSelectedPort());
        closePortBtn.addActionListener(e -> closePort());
        refreshBtn.addActionListener(e -> refreshPorts());
        seqBtn.addActionListener(e -> showSequenceDialog());
        openLogFileFolder.addActionListener(e -> openLogFileFolderAction());
        clearLogFileBtn.addActionListener(e -> clearLogFileAction());

        minCommandIntervalMsInput.addActionListener(e -> updateMinCommandInterval());
        minCommandIntervalMsInput.addFocusListener(new FocusAdapter() {
            @Override
            public void focusLost(FocusEvent e) {
                updateMinCommandInterval();
            }
        });

        backGroundPoolCB.setSelected(true);
        backGroundPoolCB.addActionListener(e ->
                channelsPanel.setBackgroundPollingEnabled(backGroundPoolCB.isSelected()));
        channelsPanel.setBackgroundPollingEnabled(backGroundPoolCB.isSelected());

        closePortBtn.setEnabled(false);
        seqBtn.setEnabled(false);

        service.setConnectionStatusListener(status -> SwingUtilities.invokeLater(() -> {
            if (status.equals("DISCONNECTED")) {
                onDisconnected();
            }
        }));

        refreshPorts();
        loadLastPort();
    }

    public JPanel getMainPanel() {
        return mainPanel;
    }

    private void readMinCommandInterval() {
        try {
            minCommandIntervalMs = Integer.parseInt(minCommandIntervalMsInput.getText().trim());
            if (minCommandIntervalMs < 1) throw new NumberFormatException();
        } catch (NumberFormatException ex) {
            minCommandIntervalMs = 37;
            minCommandIntervalMsInput.setText("37");
        }
    }

    private void updateMinCommandInterval() {
        readMinCommandInterval();
        service.setMinCommandIntervalMs(minCommandIntervalMs);
        channelsPanel.setMinCommandIntervalMs(minCommandIntervalMs);
    }

    private void refreshPorts() {
        portComboSelect.removeAllItems();
        SerialPort[] ports = SerialPort.getCommPorts();
        for (SerialPort p : ports) {
            portComboSelect.addItem(p.getSystemPortName() + " — " + p.getDescriptivePortName());
        }
        if (portComboSelect.getItemCount() == 0) {
            portComboSelect.addItem("Нет доступных портов");
        }
    }

    private void loadLastPort() {
        Preferences prefs = Preferences.userRoot().node(PREFS_NODE);
        String last = prefs.get(LAST_PORT, "");
        if (!last.isEmpty()) {
            for (int i = 0; i < portComboSelect.getItemCount(); i++) {
                if (portComboSelect.getItemAt(i).startsWith(last)) {
                    portComboSelect.setSelectedIndex(i);
                    break;
                }
            }
        }
    }

    private void saveLastPort(String portName) {
        Preferences.userRoot().node(PREFS_NODE).put(LAST_PORT, portName);
    }

    private int getSelectedBaudRate() {
        Object selected = portComboSpeed.getSelectedItem();
        if (selected == null) {
            return 9600;
        }
        try {
            return Integer.parseInt(selected.toString().trim());
        } catch (NumberFormatException ex) {
            logger.warn("Некорректная скорость порта: " + selected + ", использую 9600");
            return 9600;
        }
    }

    private void openSelectedPort() {
        String selected = (String) portComboSelect.getSelectedItem();
        if (selected == null || selected.contains("Нет")) {
            JOptionPane.showMessageDialog(mainPanel, "Выберите COM порт");
            return;
        }
        String portName = selected.split(" — ")[0].trim();
        int baudRate = getSelectedBaudRate();
        comLamp.setLampColor(Color.YELLOW);
        connectionLabel.setText("Открытие порта...");
        boolean ok = service.openPort(portName, baudRate);
        if (ok) {
            saveLastPort(portName);
            service.resetThrottleFlag();
            throttleLamp.setLampColor(Color.GREEN);
            throttlingAlarmText.setText("Троттлинг не применялся");
            comLamp.setLampColor(Color.GREEN);
            connectionLabel.setText("Порт открыт");
            openPortBtn.setEnabled(false);
            closePortBtn.setEnabled(true);
            seqBtn.setEnabled(true);
            service.readAllOutputs();
            service.readMode();
            startDeviceDetection();
            startQueueMonitor();
        } else {
            comLamp.setLampColor(Color.RED);
            connectionLabel.setText("Ошибка открытия порта");
        }
    }

    private void closePort() {
        cancelDeviceDetection();
        if (sequenceDialog != null) sequenceDialog.dispose();
        channelsPanel.shutdown();
        service.closePort();
        onDisconnected();
    }

    private void onDisconnected() {
        cancelQueueMonitor();
        comLamp.setLampColor(Color.RED);
        connectionLabel.setText("Порт закрыт");
        deviceLamp.setLampColor(Color.RED);
        deviceConnectionLabel.setText("Устройство не найдено");
        genLamp.setLampColor(Color.RED);
        queLamp.setLampColor(Color.GREEN);
        queAlarm.setText("Очередь команд отсутствует");
        openPortBtn.setEnabled(true);
        closePortBtn.setEnabled(false);
        seqBtn.setEnabled(false);
        if (sequenceDialog != null) sequenceDialog.dispose();
    }

    private void startQueueMonitor() {
        cancelQueueMonitor();
        int warnThreshold = (int) (service.getSendQueueCapacity() * QUEUE_WARN_RATIO);
        queueMonitorTimer = new Timer(200, e -> {
            int size = service.getSendQueueSize();
            if (size >= warnThreshold) {
                queLamp.setLampColor(Color.RED);
                queAlarm.setText("Очередь растёт (" + size + "), измените настройки");
            } else if (size > 0) {
                queLamp.setLampColor(Color.YELLOW);
                queAlarm.setText("Очередь команд: " + size);
            } else {
                queLamp.setLampColor(Color.GREEN);
                queAlarm.setText("Очередь команд отсутствует");
            }
        });
        queueMonitorTimer.start();
    }

    private void cancelQueueMonitor() {
        if (queueMonitorTimer != null) {
            queueMonitorTimer.stop();
            queueMonitorTimer = null;
        }
    }

    private void startDeviceDetection() {
        cancelDeviceDetection();
        deviceLamp.setLampColor(Color.YELLOW);
        deviceConnectionLabel.setText("Поиск устройства...");
        deviceDetectionTimer = new Timer(2000, e -> {
            deviceLamp.setLampColor(Color.RED);
            deviceConnectionLabel.setText("Устройство не найдено");
        });
        deviceDetectionTimer.setRepeats(false);
        deviceDetectionTimer.start();
        deviceDetectionListener = response -> {
            cancelDeviceDetection();
            deviceLamp.setLampColor(Color.GREEN);
            deviceConnectionLabel.setText("Устройство найдено");
        };
        service.addResponseListener(deviceDetectionListener);
    }

    private void cancelDeviceDetection() {
        if (deviceDetectionTimer != null) {
            deviceDetectionTimer.stop();
            deviceDetectionTimer = null;
        }
        if (deviceDetectionListener != null) {
            service.removeResponseListener(deviceDetectionListener);
            deviceDetectionListener = null;
        }
    }

    private void showSequenceDialog() {
        Window window = SwingUtilities.getWindowAncestor(mainPanel);
        Frame owner = (window instanceof Frame) ? (Frame) window : null;
        if (sequenceDialog == null || !sequenceDialog.isDisplayable()) {
            sequenceDialog = new McpsSequencePulseDialog(owner, service, logger, minCommandIntervalMs);
            sequenceDialog.setOnSequenceStateChange(active -> {
                channelsPanel.setGlobalPulseActive(active);
                if (active) {
                    backgroundPollingBeforeSequence = backGroundPoolCB.isSelected();
                    backGroundPoolCB.setSelected(false);
                    channelsPanel.setBackgroundPollingEnabled(false);
                    service.flushPendingReads();
                } else {
                    backGroundPoolCB.setSelected(backgroundPollingBeforeSequence);
                    channelsPanel.setBackgroundPollingEnabled(backgroundPollingBeforeSequence);
                }
                logger.info("Sequence active = " + active);
            });
        }
        sequenceDialog.setVisible(true);
    }

    private void openLogFileFolderAction() {
        try {
            File logFile = new File(logger.getLogFilePath());
            File parentDir = logFile.getParentFile();
            if (parentDir != null && parentDir.exists()) {
                Desktop.getDesktop().open(parentDir);
            } else if (logFile.exists()) {
                Desktop.getDesktop().open(logFile.getAbsoluteFile().getParentFile());
            } else {
                Desktop.getDesktop().open(new File("."));
            }
        } catch (Exception ex) {
            logger.error("Cannot open log folder: " + ex.getMessage());
        }
    }

    private void clearLogFileAction() {
        try {
            new FileOutputStream(logger.getLogFilePath()).close();
            logger.info("Log file cleared");
        } catch (IOException ex) {
            logger.error("Cannot clear log file: " + ex.getMessage());
        }
    }

    public void shutdown() {
        cancelQueueMonitor();
        if (sequenceDialog != null) sequenceDialog.dispose();
        channelsPanel.shutdown();
        service.shutdown();
        logger.shutdown();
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
        mainPanel = new JPanel();
        mainPanel.setLayout(new GridLayoutManager(3, 3, new Insets(0, 0, 0, 0), -1, -1));
        connectionPanelContainer = new JPanel();
        connectionPanelContainer.setLayout(new GridLayoutManager(19, 2, new Insets(0, 0, 0, 0), -1, -1));
        mainPanel.add(connectionPanelContainer, new GridConstraints(0, 1, 2, 1, GridConstraints.ANCHOR_NORTHWEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, new Dimension(270, -1), new Dimension(270, -1), new Dimension(270, -1), 0, false));
        final JLabel label1 = new JLabel();
        label1.setText("COM порт:");
        connectionPanelContainer.add(label1, new GridConstraints(0, 0, 1, 2, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        portComboSelect = new JComboBox();
        connectionPanelContainer.add(portComboSelect, new GridConstraints(1, 0, 1, 2, GridConstraints.ANCHOR_NORTHWEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, new Dimension(215, -1), new Dimension(215, -1), new Dimension(215, -1), 0, false));
        final JLabel label2 = new JLabel();
        label2.setText("Скорость, бод");
        connectionPanelContainer.add(label2, new GridConstraints(2, 0, 1, 2, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        portComboSpeed = new JComboBox();
        connectionPanelContainer.add(portComboSpeed, new GridConstraints(3, 0, 1, 2, GridConstraints.ANCHOR_NORTHWEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, new Dimension(215, -1), new Dimension(215, -1), new Dimension(215, -1), 0, false));
        final JLabel label3 = new JLabel();
        label3.setText("Обновить список портов");
        connectionPanelContainer.add(label3, new GridConstraints(4, 0, 1, 2, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        openPortBtn = new JButton();
        openPortBtn.setText("Открыть порт");
        connectionPanelContainer.add(openPortBtn, new GridConstraints(7, 0, 1, 2, GridConstraints.ANCHOR_NORTHWEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, new Dimension(215, -1), new Dimension(215, -1), new Dimension(215, -1), 0, false));
        closePortBtn = new JButton();
        closePortBtn.setText("Закрыть порт");
        connectionPanelContainer.add(closePortBtn, new GridConstraints(8, 0, 1, 2, GridConstraints.ANCHOR_NORTHWEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, new Dimension(215, -1), new Dimension(215, -1), new Dimension(215, -1), 0, false));
        comConnectionIndicatorContainer = new JPanel();
        comConnectionIndicatorContainer.setLayout(new GridLayoutManager(1, 3, new Insets(0, 0, 0, 0), -1, -1));
        connectionPanelContainer.add(comConnectionIndicatorContainer, new GridConstraints(10, 0, 1, 2, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, null, null, null, 0, false));
        comConnectionIndicatorContainerLamp = new JPanel();
        comConnectionIndicatorContainerLamp.setLayout(new GridLayoutManager(1, 1, new Insets(0, 0, 0, 0), -1, -1));
        comConnectionIndicatorContainer.add(comConnectionIndicatorContainerLamp, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, new Dimension(10, 10), new Dimension(10, 10), new Dimension(10, 10), 0, false));
        connectionLabel = new JLabel();
        connectionLabel.setText("Отключено");
        comConnectionIndicatorContainer.add(connectionLabel, new GridConstraints(0, 1, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        final Spacer spacer1 = new Spacer();
        comConnectionIndicatorContainer.add(spacer1, new GridConstraints(0, 2, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, 1, null, null, null, 0, false));
        deviceConnectionIndicatorContainer = new JPanel();
        deviceConnectionIndicatorContainer.setLayout(new GridLayoutManager(1, 3, new Insets(0, 0, 0, 0), -1, -1));
        connectionPanelContainer.add(deviceConnectionIndicatorContainer, new GridConstraints(12, 0, 1, 2, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, null, null, null, 0, false));
        deviceConnectionIndicatorContainerLamp = new JPanel();
        deviceConnectionIndicatorContainerLamp.setLayout(new GridLayoutManager(1, 1, new Insets(0, 0, 0, 0), -1, -1));
        deviceConnectionIndicatorContainer.add(deviceConnectionIndicatorContainerLamp, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, new Dimension(10, 10), new Dimension(10, 10), new Dimension(10, 10), 0, false));
        deviceConnectionLabel = new JLabel();
        deviceConnectionLabel.setText("Устройство не найдено");
        deviceConnectionIndicatorContainer.add(deviceConnectionLabel, new GridConstraints(0, 1, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        final Spacer spacer2 = new Spacer();
        deviceConnectionIndicatorContainer.add(spacer2, new GridConstraints(0, 2, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, 1, null, null, null, 0, false));
        seqBtn = new JButton();
        seqBtn.setText("Последовательность импульсов");
        connectionPanelContainer.add(seqBtn, new GridConstraints(13, 0, 1, 2, GridConstraints.ANCHOR_NORTHWEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        final Spacer spacer3 = new Spacer();
        connectionPanelContainer.add(spacer3, new GridConstraints(17, 1, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_VERTICAL, 1, GridConstraints.SIZEPOLICY_WANT_GROW, null, null, null, 0, false));
        final JLabel label4 = new JLabel();
        label4.setText("Операции с выбранным портом");
        connectionPanelContainer.add(label4, new GridConstraints(6, 0, 1, 2, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        final JLabel label5 = new JLabel();
        label5.setText("Статус выбранного порта");
        connectionPanelContainer.add(label5, new GridConstraints(9, 0, 1, 2, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        final JLabel label6 = new JLabel();
        label6.setText("Статус обнаружения устройства");
        connectionPanelContainer.add(label6, new GridConstraints(11, 0, 1, 2, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        refreshBtn = new JButton();
        refreshBtn.setText("↻");
        connectionPanelContainer.add(refreshBtn, new GridConstraints(5, 0, 1, 2, GridConstraints.ANCHOR_NORTHWEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, new Dimension(215, -1), new Dimension(215, -1), new Dimension(215, -1), 0, false));
        minCommandIntervalMsInput = new JTextField();
        minCommandIntervalMsInput.setText("37");
        connectionPanelContainer.add(minCommandIntervalMsInput, new GridConstraints(15, 0, 1, 2, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, GridConstraints.SIZEPOLICY_FIXED, new Dimension(215, -1), new Dimension(215, -1), new Dimension(215, -1), 0, false));
        final JLabel label7 = new JLabel();
        label7.setText("Мин. интервал между командами, мс");
        connectionPanelContainer.add(label7, new GridConstraints(14, 0, 1, 2, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        queAlarmContainer = new JPanel();
        queAlarmContainer.setLayout(new GridLayoutManager(1, 3, new Insets(0, 0, 0, 0), -1, -1));
        connectionPanelContainer.add(queAlarmContainer, new GridConstraints(16, 0, 1, 2, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, null, null, null, 0, false));
        queAlarmIndicator = new JPanel();
        queAlarmIndicator.setLayout(new GridLayoutManager(1, 1, new Insets(0, 0, 0, 0), -1, -1));
        queAlarmContainer.add(queAlarmIndicator, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, new Dimension(10, 10), new Dimension(10, 10), new Dimension(10, 10), 0, false));
        queAlarm = new JLabel();
        queAlarm.setText("Очередь команд отсутствует");
        queAlarmContainer.add(queAlarm, new GridConstraints(0, 1, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        final Spacer spacer4 = new Spacer();
        queAlarmContainer.add(spacer4, new GridConstraints(0, 2, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, 1, null, null, null, 0, false));
        backGroundPoolCB = new JCheckBox();
        backGroundPoolCB.setText("фоновый опрос состояния");
        connectionPanelContainer.add(backGroundPoolCB, new GridConstraints(17, 0, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        throttlingAlarmContainer = new JPanel();
        throttlingAlarmContainer.setLayout(new GridLayoutManager(1, 3, new Insets(0, 0, 0, 0), -1, -1));
        connectionPanelContainer.add(throttlingAlarmContainer, new GridConstraints(18, 0, 1, 2, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, null, null, null, 0, false));
        throttlingAlarmIndicator = new JPanel();
        throttlingAlarmIndicator.setLayout(new GridLayoutManager(1, 1, new Insets(0, 0, 0, 0), -1, -1));
        throttlingAlarmContainer.add(throttlingAlarmIndicator, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, new Dimension(10, 10), new Dimension(10, 10), new Dimension(10, 10), 0, false));
        throttlingAlarmText = new JLabel();
        throttlingAlarmText.setText("Тротлинг не применяется");
        throttlingAlarmContainer.add(throttlingAlarmText, new GridConstraints(0, 1, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        final Spacer spacer5 = new Spacer();
        throttlingAlarmContainer.add(spacer5, new GridConstraints(0, 2, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, 1, null, null, null, 0, false));
        final JScrollPane scrollPane1 = new JScrollPane();
        mainPanel.add(scrollPane1, new GridConstraints(1, 2, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_WANT_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_WANT_GROW, null, null, null, 1, false));
        channelsPlaceholderContainer = new JPanel();
        channelsPlaceholderContainer.setLayout(new GridLayoutManager(1, 1, new Insets(5, 5, 5, 5), -1, -1));
        scrollPane1.setViewportView(channelsPlaceholderContainer);
        channelsPlaceholder = new JPanel();
        channelsPlaceholderContainer.add(channelsPlaceholder, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_WANT_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_WANT_GROW, null, null, null, 0, false));
        final JPanel panel1 = new JPanel();
        panel1.setLayout(new GridLayoutManager(1, 3, new Insets(0, 0, 0, 0), -1, -1));
        mainPanel.add(panel1, new GridConstraints(2, 1, 1, 2, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, null, null, null, 0, false));
        logLabel = new JLabel();
        logLabel.setText("Лог: mcps_communication.log");
        panel1.add(logLabel, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        clearLogFileBtn = new JButton();
        clearLogFileBtn.setText("Очистить файл лога");
        panel1.add(clearLogFileBtn, new GridConstraints(0, 2, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        openLogFileFolder = new JButton();
        openLogFileFolder.setText("Открыть папку с файлом");
        panel1.add(openLogFileFolder, new GridConstraints(0, 1, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
    }

    /**
     * @noinspection ALL
     */
    public JComponent $$$getRootComponent$$$() {
        return mainPanel;
    }

}
