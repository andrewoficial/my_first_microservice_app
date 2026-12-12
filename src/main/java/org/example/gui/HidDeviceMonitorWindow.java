package org.example.gui;

import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.function.Consumer;
import javax.swing.*;

import org.example.services.uiagnistic.HidMonitorService;

/**
 * Ручной HID-монитор: HEX-команда, отправка, ответ устройства.
 *
 * <p>Вся бизнес-логика (открытие устройства, разбор HEX/Report ID/pad,
 * обмен, буфер журнала, ошибки) живёт в {@link HidMonitorService} — окно
 * только показывает состояние и передаёт действия. Тот же сервис питает
 * веб-страницу «HID-устройства», поэтому поведение вьюх совпадает.</p>
 */
public class HidDeviceMonitorWindow extends JFrame {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss.SSS");
    private static final Color MUTED = new Color(0x5A6472);
    private static final Color ERROR = new Color(0x8A2F2F);
    private static final Color OK = new Color(0x2F6F4E);
    private static final Color WARN = new Color(0x8A5A1A);

    private final HidMonitorService monitorService;
    private final String sessionPath;

    private final JTextArea inputArea = new JTextArea(5, 48);
    private final JTextArea responseArea = new JTextArea(16, 48);
    private final JTextField reportIdField = new JTextField("01", 4);
    private final JTextField timeoutField = new JTextField("1000", 6);
    private final JCheckBox firstByteReportId = new JCheckBox("Первый байт — Report ID", true);
    private final JCheckBox padToPacket = new JCheckBox(
            "Дополнить payload до " + HidMonitorService.PAYLOAD_SIZE + " байт (+ Report ID)", true);
    private final JButton sendButton = new JButton("Отправить");
    private final JButton closeDeviceButton = new JButton("Закрыть устройство");
    private final JLabel statusLabel = new JLabel("Готово");
    private final JLabel deviceStateLabel = new JLabel("Состояние: —");
    private final Consumer<HidMonitorService.Line> lineListener = this::onLine;
    private final Timer stateTimer;

    public HidDeviceMonitorWindow(HidMonitorService monitorService) {
        this.monitorService = monitorService;

        HidMonitorService.MonitorState state = monitorService.state();
        this.sessionPath = state.path();
        setTitle(title(state));
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setContentPane(buildContent());
        setMinimumSize(new Dimension(720, 560));
        setSize(820, 640);
        setLocationRelativeTo(null);

        renderHistory();
        monitorService.addLineListener(lineListener);
        stateTimer = new Timer(200, e -> refreshState());
        stateTimer.start();
        refreshState();

        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosed(WindowEvent e) {
                stateTimer.stop();
                monitorService.removeLineListener(lineListener);
                try {
                    // закрываем сессию, только если веб/другое окно её не перехватило
                    if (sessionPath != null && sessionPath.equals(monitorService.state().path())) {
                        monitorService.close();
                    }
                }
                catch (RuntimeException ex) {
                    // окно уже закрывается — молчание важнее диагностики
                }
            }
        });
    }

    private JPanel buildContent() {
        JPanel root = new JPanel(new BorderLayout(8, 8));
        root.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
        root.add(buildHeader(), BorderLayout.NORTH);
        root.add(buildCenter(), BorderLayout.CENTER);
        root.add(buildStatusBar(), BorderLayout.SOUTH);
        return root;
    }

    private JPanel buildHeader() {
        JPanel panel = new JPanel(new BorderLayout(4, 2));
        JLabel title = new JLabel(title(monitorService.state()));
        title.setFont(title.getFont().deriveFont(Font.BOLD, 15f));
        panel.add(title, BorderLayout.NORTH);
        JLabel path = new JLabel("Путь: " + display(monitorService.state().path()));
        path.setForeground(MUTED);
        panel.add(path, BorderLayout.SOUTH);
        return panel;
    }

    private JComponent buildCenter() {
        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT,
                buildCommandPanel(), buildResponsePanel());
        split.setResizeWeight(0.42);
        split.setBorder(null);
        return split;
    }

    private JPanel buildCommandPanel() {
        JPanel panel = new JPanel(new BorderLayout(6, 6));
        panel.setBorder(BorderFactory.createTitledBorder("Команда"));

        JLabel hint = new JLabel("HEX: 01 00 09 55 ...  (можно вставлять через пробел, запятую или слитно)");
        hint.setForeground(MUTED);
        panel.add(hint, BorderLayout.NORTH);

        inputArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 13));
        inputArea.setLineWrap(true);
        inputArea.setWrapStyleWord(false);
        inputArea.setToolTipText("Например: 01 00 09 55 00 01 FF FF 02 12 A2 8C 00");
        panel.add(new JScrollPane(inputArea), BorderLayout.CENTER);

        JPanel bottom = new JPanel(new BorderLayout(6, 4));

        JPanel options = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 2));
        options.add(firstByteReportId);
        options.add(new JLabel("Report ID:"));
        reportIdField.setEnabled(false);
        options.add(reportIdField);
        options.add(padToPacket);
        options.add(new JLabel("Таймаут, мс:"));
        options.add(timeoutField);
        firstByteReportId.addActionListener(e -> reportIdField.setEnabled(!firstByteReportId.isSelected()));
        bottom.add(options, BorderLayout.CENTER);

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 2));
        JButton clearButton = new JButton("Очистить");
        clearButton.addActionListener(e -> {
            responseArea.setText("");
            monitorService.clear();
        });
        sendButton.addActionListener(e -> sendSequence());
        closeDeviceButton.addActionListener(e -> closeDevice());
        buttons.add(clearButton);
        buttons.add(sendButton);
        buttons.add(closeDeviceButton);
        bottom.add(buttons, BorderLayout.EAST);

        panel.add(bottom, BorderLayout.SOUTH);
        return panel;
    }

    private JPanel buildResponsePanel() {
        JPanel panel = new JPanel(new BorderLayout());
        panel.setBorder(BorderFactory.createTitledBorder("Ответ"));
        responseArea.setEditable(false);
        responseArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 13));
        responseArea.setLineWrap(false);
        panel.add(new JScrollPane(responseArea), BorderLayout.CENTER);
        return panel;
    }

    private JPanel buildStatusBar() {
        JPanel panel = new JPanel(new BorderLayout());
        panel.setBorder(BorderFactory.createEmptyBorder(2, 2, 0, 2));
        statusLabel.setForeground(OK);
        panel.add(statusLabel, BorderLayout.WEST);
        deviceStateLabel.setForeground(MUTED);
        panel.add(deviceStateLabel, BorderLayout.EAST);
        return panel;
    }

    private void sendSequence() {
        try {
            monitorService.send(
                    inputArea.getText(),
                    firstByteReportId.isSelected(),
                    reportIdField.getText(),
                    padToPacket.isSelected(),
                    timeoutField.getText());
        }
        catch (IllegalArgumentException | IllegalStateException e) {
            showInputError(e.getMessage());
        }
    }

    private void closeDevice() {
        try {
            monitorService.close();
        }
        catch (IllegalStateException e) {
            showInputError(e.getMessage());
        }
    }

    private void showInputError(String message) {
        statusLabel.setForeground(ERROR);
        statusLabel.setText(message);
        JOptionPane.showMessageDialog(this, message, "Проверьте команду", JOptionPane.WARNING_MESSAGE);
    }

    /** Состояние кнопок/статуса по данным сервиса (общий источник истины). */
    private void refreshState() {
        HidMonitorService.MonitorState state = monitorService.state();
        sendButton.setEnabled(state.open() && !state.busy());
        closeDeviceButton.setEnabled(state.open() && !state.busy());
        deviceStateLabel.setText("Состояние: " + (state.open() ? "открыто" : "закрыто"));
        if (!state.title().isBlank()) {
            setTitle(title(state));
        }

        if (state.busy()) {
            statusLabel.setForeground(MUTED);
            statusLabel.setText("Отправка...");
        }
        else if (state.lastError() != null && !state.lastError().isBlank()) {
            statusLabel.setForeground(ERROR);
            statusLabel.setText("Ошибка обмена: " + firstLine(state.lastError()));
        }
        else if (!state.lastMessage().isBlank()) {
            boolean noAnswer = state.lastMessage().contains("ответа нет");
            statusLabel.setForeground(noAnswer ? WARN : OK);
            statusLabel.setText(state.lastMessage());
        }
        else if (state.open()) {
            statusLabel.setForeground(OK);
            statusLabel.setText("Готово");
        }
        else {
            statusLabel.setForeground(ERROR);
            statusLabel.setText("Устройство закрыто");
        }
    }

    private void onLine(HidMonitorService.Line line) {
        SwingUtilities.invokeLater(() -> appendLine(line));
    }

    private void renderHistory() {
        for (HidMonitorService.Line line : monitorService.snapshot(0).lines()) {
            appendLine(line);
        }
    }

    private void appendLine(HidMonitorService.Line line) {
        responseArea.append(time(line.epochMs()) + "  " + line.kind() + "  " + line.text() + "\n");
        responseArea.setCaretPosition(responseArea.getDocument().getLength());
    }

    private static String time(long epochMs) {
        return Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault()).toLocalTime().format(TIME);
    }

    private static String title(HidMonitorService.MonitorState state) {
        return state.title() == null || state.title().isBlank()
                ? "HID-монитор"
                : "HID-монитор — " + state.title();
    }

    private static String firstLine(String text) {
        int index = text.indexOf('\n');
        return index < 0 ? text : text.substring(0, index);
    }

    private static String display(String value) {
        return value == null || value.isBlank() ? "—" : value;
    }
}
