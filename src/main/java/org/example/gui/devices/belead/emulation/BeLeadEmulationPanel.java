package org.example.gui.devices.belead.emulation;

import com.fazecast.jSerialComm.SerialPort;
import org.example.gui.utilites.GuiUtilities;
import org.example.protocols.devices.belead.emulation.BeLeadEmulationService;
import org.example.protocols.devices.belead.emulation.BeLeadEmulator;
import org.example.protocols.devices.belead.emulation.BeLeadResponder;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.border.TitledBorder;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Панель эмулятора NDIR-датчика BeLead (бинарный протокол, 38400 8N1).
 *
 * <p>Прибор можно подключить как к «родной» программе BeLead, так и к парсеру
 * Elephant Monitor через пару виртуальных COM-портов. Панель задаёт значения
 * всех полей {@code getAllData}/{@code getSimpleData}, режим ACK/NAK для
 * записи и показывает сырой обмен в hex.
 */
public class BeLeadEmulationPanel extends JPanel {

    private static final Color GREEN = new Color(0, 160, 0);
    private static final Color GRAY = new Color(150, 150, 150);
    private static final int MAX_LOG = 400;

    private final BeLeadEmulator emulator = new BeLeadEmulator();
    private final BeLeadResponder responder = new BeLeadResponder(emulator);
    private final BeLeadEmulationService service = new BeLeadEmulationService(responder);

    private final JComboBox<String> portCombo = new JComboBox<>();
    private final JComboBox<Integer> baudCombo = new JComboBox<>(
            new Integer[]{9600, 19200, 38400, 57600, 115200});
    private final JButton refreshBtn = new JButton("Обновить");
    private final JButton openBtn = new JButton("Открыть");
    private final JButton closeBtn = new JButton("Закрыть");
    private final JLabel statusLabel = new JLabel("Эмулятор отключён");

    private final JComboBox<String> allDataLengthCombo = new JComboBox<>(new String[]{
            "20 байт — как реальный прибор (кадр 27)",
            "32 байта — расширенный (кадр 39)"});
    private final JCheckBox dleStuffingCheck = new JCheckBox("DLE-стаффинг (10 → 10 10)", false);
    private final JSpinner majorSpinner = new JSpinner(new SpinnerNumberModel(1, 0, 255, 1));
    private final JSpinner minorSpinner = new JSpinner(new SpinnerNumberModel(2, 0, 255, 1));
    private final JSpinner statusSpinner = new JSpinner(new SpinnerNumberModel(0, 0, 65535, 1));
    private final JTextArea statusFlagsArea = readOnlyArea(2);

    private final JSpinner concentrationSpinner = new JSpinner(
            new SpinnerNumberModel(12.5, -100000.0, 100000.0, 0.1));
    private final JSpinner temperatureSpinner = new JSpinner(
            new SpinnerNumberModel(24.5, -100.0, 300.0, 0.1));
    private final JSpinner detectorSpinner = new JSpinner(
            new SpinnerNumberModel(0x1234, 0, 65535, 1));
    private final JSpinner referenceSpinner = new JSpinner(
            new SpinnerNumberModel(0x5678, 0, 65535, 1));
    private final JSpinner absorbanceSpinner = new JSpinner(
            new SpinnerNumberModel(0.25, -1000.0, 1000.0, 0.001));
    private final JSpinner humiditySpinner = new JSpinner(
            new SpinnerNumberModel(45.0, 0.0, 100.0, 0.1));

    private final JComboBox<String> gasTypeCombo = new JComboBox<>(
            new String[]{"CH4 — метан", "C3H8 — пропан", "C4H10 — бутан"});

    private final JComboBox<String> writeResponseCombo = new JComboBox<>(
            new String[]{"ACK — подтверждение", "NAK — ошибка"});
    private final JSpinner nakCodeSpinner = new JSpinner(new SpinnerNumberModel(1, 0, 255, 1));

    private final JCheckBox manualCheck = new JCheckBox("Ручной ответ (hex)");
    private final JTextField manualHexField = new JTextField(36);
    private final JButton manualApplyBtn = new JButton("Применить");
    private final JLabel manualStatus = new JLabel(" ");

    private final JLabel concentrationScreen = bigScreen(GREEN);
    private final JLabel temperatureScreen = bigScreen(new Color(60, 150, 255));
    private final JLabel versionLabel = infoLabel();
    private final JLabel calibrationLabel = infoLabel();
    private final JLabel lastRequestLabel = new JLabel("—");
    private final JLabel lastResponseLabel = new JLabel("—");
    private final JLabel requestCountLabel = new JLabel("Принято запросов: 0");

    private final JTextArea logArea = new JTextArea();
    private final List<String> logLines = new CopyOnWriteArrayList<>();

    private final javax.swing.Timer refreshTimer;
    private long requestCount = 0;

    public BeLeadEmulationPanel() {
        setLayout(new BorderLayout(8, 8));
        setBorder(BorderFactory.createTitledBorder(
                BorderFactory.createEtchedBorder(),
                "Эмулятор BeLead (бинарный протокол, 38400 8N1)",
                TitledBorder.LEFT, TitledBorder.TOP));

        add(createLeftPanel(), BorderLayout.WEST);
        add(createCenterPanel(), BorderLayout.CENTER);

        baudCombo.setSelectedItem(BeLeadEmulationService.DEFAULT_BAUD);
        refreshBtn.addActionListener(e -> refreshPorts());
        openBtn.addActionListener(e -> openPort());
        closeBtn.addActionListener(e -> closePort());
        closeBtn.setEnabled(false);

        installValueListeners();
        writeResponseCombo.addActionListener(e -> emulator.setWriteResponse(
                writeResponseCombo.getSelectedIndex() == 0
                        ? BeLeadEmulator.WriteResponse.ACK
                        : BeLeadEmulator.WriteResponse.NAK));
        nakCodeSpinner.addChangeListener(e -> emulator.setNakCode(intValue(nakCodeSpinner)));

        manualCheck.addActionListener(e -> applyManualResponse());
        manualApplyBtn.addActionListener(e -> applyManualResponse());

        service.addLogListener(line -> SwingUtilities.invokeLater(() -> appendLog(line)));
        service.addRequestListener(frame -> SwingUtilities.invokeLater(() -> onRequest(frame)));
        service.addResponseListener(frame -> SwingUtilities.invokeLater(() -> onResponse(frame)));

        refreshTimer = new javax.swing.Timer(200, e -> refreshScreens());
        refreshTimer.start();

        refreshPorts();
        refreshScreens();
        updateStatusFlags();
        GuiUtilities.darkenInputs(this);
    }

    private void installValueListeners() {
        majorSpinner.addChangeListener(e -> emulator.setFirmwareMajor(intValue(majorSpinner)));
        minorSpinner.addChangeListener(e -> emulator.setFirmwareMinor(intValue(minorSpinner)));
        statusSpinner.addChangeListener(e -> {
            emulator.setStatusWord(intValue(statusSpinner));
            updateStatusFlags();
        });
        allDataLengthCombo.addActionListener(e -> emulator.setAllDataPayloadLength(
                allDataLengthCombo.getSelectedIndex() == 1
                        ? BeLeadResponder.ALL_DATA_PAYLOAD_LENGTH
                        : BeLeadResponder.REAL_ALL_DATA_PAYLOAD_LENGTH));
        dleStuffingCheck.addActionListener(e ->
                emulator.setDleStuffing(dleStuffingCheck.isSelected()));
        concentrationSpinner.addChangeListener(e ->
                emulator.setConcentrationPpm((float) doubleValue(concentrationSpinner)));
        temperatureSpinner.addChangeListener(e ->
                emulator.setTemperatureC((float) doubleValue(temperatureSpinner)));
        detectorSpinner.addChangeListener(e ->
                emulator.setDetectorSignal(intValue(detectorSpinner)));
        referenceSpinner.addChangeListener(e ->
                emulator.setReferenceSignal(intValue(referenceSpinner)));
        absorbanceSpinner.addChangeListener(e ->
                emulator.setAbsorbance((float) doubleValue(absorbanceSpinner)));
        humiditySpinner.addChangeListener(e ->
                emulator.setSimpleHumidityPercent((float) doubleValue(humiditySpinner)));
        gasTypeCombo.addActionListener(e ->
                emulator.setGasType(gasTypeCombo.getSelectedIndex() + 1));
    }

    private JPanel createLeftPanel() {
        JPanel panel = new JPanel();
        panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        panel.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        panel.setPreferredSize(new Dimension(340, 0));

        panel.add(sectionLabel("COM-порт"));
        panel.add(label("Порт"));
        panel.add(fullWidth(portCombo));
        panel.add(Box.createVerticalStrut(4));
        panel.add(label("Скорость (8N1)"));
        panel.add(fullWidth(baudCombo));

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        buttons.setAlignmentX(Component.LEFT_ALIGNMENT);
        buttons.add(refreshBtn);
        buttons.add(openBtn);
        buttons.add(closeBtn);
        panel.add(buttons);

        statusLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        panel.add(statusLabel);

        panel.add(Box.createVerticalStrut(10));
        panel.add(sectionLabel("getAllData (id 0x01)"));
        panel.add(label("Версия прошивки, major / minor"));
        panel.add(twoSpinners(majorSpinner, minorSpinner));
        panel.add(Box.createVerticalStrut(4));
        panel.add(label("Статусное слово (0..65535)"));
        panel.add(fullWidth(statusSpinner));
        statusFlagsArea.setAlignmentX(Component.LEFT_ALIGNMENT);
        panel.add(statusFlagsArea);
        JPanel statusButtons = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        statusButtons.setAlignmentX(Component.LEFT_ALIGNMENT);
        JButton normalBtn = new JButton("Норма");
        JButton detectorLowBtn = new JButton("Detector Low");
        normalBtn.addActionListener(e -> setStatusWord(0));
        detectorLowBtn.addActionListener(e -> setStatusWord(0x0040));
        statusButtons.add(normalBtn);
        statusButtons.add(detectorLowBtn);
        panel.add(statusButtons);

        panel.add(Box.createVerticalStrut(4));
        panel.add(label("Длина ответа getAllData"));
        panel.add(fullWidth(allDataLengthCombo));
        dleStuffingCheck.setAlignmentX(Component.LEFT_ALIGNMENT);
        panel.add(dleStuffingCheck);

        panel.add(Box.createVerticalStrut(4));
        panel.add(label("Концентрация, ppm"));
        panel.add(fullWidth(concentrationSpinner));
        panel.add(Box.createVerticalStrut(4));
        panel.add(label("Температура, °C"));
        panel.add(fullWidth(temperatureSpinner));
        panel.add(Box.createVerticalStrut(4));
        panel.add(label("Detector Signal (0..65535)"));
        panel.add(fullWidth(detectorSpinner));
        panel.add(Box.createVerticalStrut(4));
        panel.add(label("Reference Signal (0..65535)"));
        panel.add(fullWidth(referenceSpinner));
        panel.add(Box.createVerticalStrut(4));
        panel.add(label("Absorbance"));
        panel.add(fullWidth(absorbanceSpinner));

        panel.add(Box.createVerticalStrut(10));
        panel.add(sectionLabel("getSimpleData (id 0x06)"));
        panel.add(label("Влажность, % RH"));
        panel.add(fullWidth(humiditySpinner));
        panel.add(noteLabel("Концентрация, температура и поглощение берутся из getAllData."));

        panel.add(Box.createVerticalStrut(10));
        panel.add(sectionLabel("Тип газа (поле GasType конфига)"));
        panel.add(fullWidth(gasTypeCombo));
        panel.add(noteLabel("CH4/C3H8/C4H10 — виден в «Прочитать конфигурацию» утилиты "
                + "и в команде readConfig слона; набор коэффициентов a*/n* тоже зависит от газа."));

        panel.add(Box.createVerticalStrut(10));
        panel.add(sectionLabel("Ответ на запись (id 0x02 / 0x03)"));
        panel.add(fullWidth(writeResponseCombo));
        panel.add(Box.createVerticalStrut(4));
        panel.add(label("Код NAK"));
        panel.add(fullWidth(nakCodeSpinner));

        panel.add(Box.createVerticalStrut(10));
        panel.add(sectionLabel("Ручной ответ"));
        manualCheck.setAlignmentX(Component.LEFT_ALIGNMENT);
        panel.add(manualCheck);
        manualHexField.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        panel.add(fullWidth(manualHexField));
        JPanel manualRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        manualRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        manualRow.add(manualApplyBtn);
        manualRow.add(manualStatus);
        panel.add(manualRow);

        panel.add(Box.createVerticalGlue());
        return panel;
    }

    private JPanel createCenterPanel() {
        JPanel center = new JPanel(new BorderLayout(8, 8));

        JPanel screens = new JPanel(new GridLayout(1, 2, 12, 0));
        screens.setBorder(BorderFactory.createEmptyBorder(4, 4, 0, 4));
        screens.add(screenBox("КОНЦЕНТРАЦИЯ", concentrationScreen));
        screens.add(screenBox("ТЕМПЕРАТУРА", temperatureScreen));
        center.add(screens, BorderLayout.NORTH);

        JPanel info = new JPanel();
        info.setLayout(new BoxLayout(info, BoxLayout.Y_AXIS));
        info.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createTitledBorder("Состояние эмулятора"),
                BorderFactory.createEmptyBorder(6, 8, 6, 8)));
        versionLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        calibrationLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        requestCountLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        info.add(versionLabel);
        info.add(calibrationLabel);
        info.add(Box.createVerticalStrut(6));

        info.add(label("Последний запрос:"));
        lastRequestLabel.setFont(new Font(Font.MONOSPACED, Font.BOLD, 18));
        lastRequestLabel.setForeground(GREEN);
        lastRequestLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        info.add(lastRequestLabel);
        info.add(lastResponseLabel);
        info.add(Box.createVerticalStrut(6));
        info.add(requestCountLabel);
        info.add(Box.createVerticalStrut(6));
        info.add(noteLabel("Подключите второй конец виртуальной пары COM-портов "
                + "к программе BeLead или к Elephant Monitor."));
        center.add(info, BorderLayout.CENTER);

        logArea.setEditable(false);
        logArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        JScrollPane logScroll = new JScrollPane(logArea);
        logScroll.setBorder(BorderFactory.createTitledBorder("Лог обмена (hex RX/TX)"));
        logScroll.setPreferredSize(new Dimension(420, 220));
        center.add(logScroll, BorderLayout.SOUTH);
        return center;
    }

    private void onRequest(byte[] frame) {
        requestCount++;
        requestCountLabel.setText("Принято запросов: " + requestCount);
        lastRequestLabel.setText(responder.describeRequest(frame));
        lastResponseLabel.setText("RX: " + hex(frame));
    }

    private void onResponse(byte[] frame) {
        lastResponseLabel.setText("TX: " + hex(frame) + "  (" + frame.length + " байт)");
    }

    private void refreshScreens() {
        concentrationScreen.setText(String.format(Locale.US, "%.2f ppm",
                emulator.getConcentrationPpm()));
        temperatureScreen.setText(String.format(Locale.US, "%.2f °C",
                emulator.getTemperatureC()));
        versionLabel.setText("Прошивка: " + emulator.getFirmwareMajor()
                + "." + emulator.getFirmwareMinor()
                + "   ·   статус: 0x"
                + String.format("%04X", emulator.getStatusWord()));
        float calibration = emulator.getLastSpanCalibrationPpm();
        calibrationLabel.setText("Последняя span-калибровка: "
                + (Float.isNaN(calibration)
                ? "—"
                : String.format(Locale.US, "%.4f ppm", calibration)));
        concentrationScreen.setForeground(emulator.getConcentrationPpm() > 0 ? GREEN : GRAY);
    }

    private void updateStatusFlags() {
        statusFlagsArea.setText(BeLeadEmulator.describeStatus(emulator.getStatusWord()));
    }

    private void setStatusWord(int value) {
        statusSpinner.setValue(value);
    }

    private void applyManualResponse() {
        if (!manualCheck.isSelected()) {
            responder.setManualResponse(null);
            manualStatus.setForeground(GRAY);
            manualStatus.setText("обычный режим");
            return;
        }
        try {
            byte[] frame = parseHex(manualHexField.getText());
            responder.setManualResponse(frame.length == 0 ? null : frame);
            manualStatus.setForeground(GREEN);
            manualStatus.setText(frame.length == 0 ? "пусто — обычный режим"
                    : "OK, " + frame.length + " байт");
        } catch (IllegalArgumentException ex) {
            responder.setManualResponse(null);
            manualStatus.setForeground(new Color(0xB0, 0, 0));
            manualStatus.setText(ex.getMessage());
        }
    }

    private void openPort() {
        String selected = (String) portCombo.getSelectedItem();
        if (selected == null || selected.startsWith("Нет")) {
            JOptionPane.showMessageDialog(this, "Выберите COM-порт");
            return;
        }
        String portName = selected.split(" — ")[0].trim();
        int baud = (Integer) baudCombo.getSelectedItem();
        openBtn.setEnabled(false);
        new SwingWorker<Boolean, Void>() {
            @Override
            protected Boolean doInBackground() {
                return service.openPort(portName, baud);
            }

            @Override
            protected void done() {
                try {
                    if (get()) {
                        closeBtn.setEnabled(true);
                        statusLabel.setText("Открыт " + portName + " @ " + baud + " 8N1");
                        appendLog("Порт открыт: " + portName + " @ " + baud + " 8N1");
                    } else {
                        openBtn.setEnabled(true);
                        statusLabel.setText("Ошибка открытия порта");
                    }
                } catch (Exception ex) {
                    openBtn.setEnabled(true);
                    statusLabel.setText("Ошибка: " + ex.getMessage());
                }
            }
        }.execute();
    }

    private void closePort() {
        service.closePort();
        openBtn.setEnabled(true);
        closeBtn.setEnabled(false);
        statusLabel.setText("Эмулятор отключён");
        appendLog("Порт закрыт");
    }

    private void refreshPorts() {
        portCombo.removeAllItems();
        for (SerialPort port : SerialPort.getCommPorts()) {
            portCombo.addItem(port.getSystemPortName() + " — " + port.getDescriptivePortName());
        }
        if (portCombo.getItemCount() == 0) {
            portCombo.addItem("Нет доступных портов");
        }
    }

    private void appendLog(String line) {
        logLines.add(line);
        while (logLines.size() > MAX_LOG) {
            logLines.remove(0);
        }
        logArea.setText(String.join("\n", logLines));
        logArea.setCaretPosition(logArea.getDocument().getLength());
    }

    private static byte[] parseHex(String text) {
        String cleaned = text == null ? "" : text.replaceAll("[\\s,;_]", "");
        if (cleaned.isEmpty()) {
            return new byte[0];
        }
        if ((cleaned.length() & 1) != 0 || !cleaned.matches("[0-9a-fA-F]+")) {
            throw new IllegalArgumentException("только hex-цифры, чётное число");
        }
        byte[] result = new byte[cleaned.length() / 2];
        for (int i = 0; i < result.length; i++) {
            result[i] = (byte) Integer.parseInt(cleaned.substring(i * 2, i * 2 + 2), 16);
        }
        return result;
    }

    private static String hex(byte[] bytes) {
        StringBuilder builder = new StringBuilder(bytes.length * 3);
        for (byte b : bytes) {
            if (builder.length() > 0) {
                builder.append(' ');
            }
            builder.append(String.format("%02X", b & 0xFF));
        }
        return builder.toString();
    }

    private static int intValue(JSpinner spinner) {
        return ((Number) spinner.getValue()).intValue();
    }

    private static double doubleValue(JSpinner spinner) {
        return ((Number) spinner.getValue()).doubleValue();
    }

    private static JTextArea readOnlyArea(int rows) {
        JTextArea area = new JTextArea(rows, 20);
        area.setEditable(false);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setOpaque(false);
        area.setFont(new Font(Font.DIALOG, Font.PLAIN, 11));
        return area;
    }

    private static JPanel twoSpinners(JSpinner first, JSpinner second) {
        JPanel panel = new JPanel(new GridLayout(1, 2, 6, 0));
        panel.setAlignmentX(Component.LEFT_ALIGNMENT);
        panel.add(first);
        panel.add(second);
        panel.setMaximumSize(new Dimension(Integer.MAX_VALUE, panel.getPreferredSize().height));
        return panel;
    }

    private static JPanel screenBox(String title, JLabel value) {
        JPanel box = new JPanel(new BorderLayout());
        box.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createTitledBorder(
                        BorderFactory.createLineBorder(Color.DARK_GRAY), title),
                BorderFactory.createEmptyBorder(8, 8, 8, 8)));
        value.setHorizontalAlignment(SwingConstants.CENTER);
        box.add(value, BorderLayout.CENTER);
        return box;
    }

    private static JLabel bigScreen(Color color) {
        JLabel label = new JLabel("--", SwingConstants.CENTER);
        label.setFont(new Font(Font.MONOSPACED, Font.BOLD, 34));
        label.setForeground(color);
        return label;
    }

    private static JLabel infoLabel() {
        JLabel label = new JLabel(" ");
        label.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 13));
        return label;
    }

    private static JLabel label(String text) {
        JLabel label = new JLabel(text);
        label.setAlignmentX(Component.LEFT_ALIGNMENT);
        return label;
    }

    private static JLabel sectionLabel(String text) {
        JLabel label = new JLabel(text);
        label.setAlignmentX(Component.LEFT_ALIGNMENT);
        label.setFont(label.getFont().deriveFont(Font.BOLD));
        return label;
    }

    private static JLabel noteLabel(String text) {
        JLabel label = new JLabel("<html>" + text + "</html>");
        label.setAlignmentX(Component.LEFT_ALIGNMENT);
        label.setFont(new Font(Font.DIALOG, Font.PLAIN, 10));
        label.setForeground(GRAY);
        return label;
    }

    private static JComponent fullWidth(JComponent component) {
        component.setAlignmentX(Component.LEFT_ALIGNMENT);
        component.setMaximumSize(
                new Dimension(Integer.MAX_VALUE, component.getPreferredSize().height));
        return component;
    }

    public void shutdown() {
        refreshTimer.stop();
        service.closePort();
    }

    /** Для быстрого запуска панели без главного окна. */
    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            JFrame frame = new JFrame("BeLead — Эмулятор (COM)");
            frame.setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
            frame.setContentPane(new BeLeadEmulationPanel());
            frame.pack();
            frame.setSize(1050, 720);
            frame.setLocationRelativeTo(null);
            frame.setVisible(true);
        });
    }
}
