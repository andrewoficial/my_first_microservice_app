package org.example.gui;

import org.example.core.utilites.Constants;
import org.example.core.utilites.HexSequence;
import org.hid4java.HidDevice;

import javax.swing.*;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.Objects;
import java.util.concurrent.ExecutionException;

/**
 * Ручной HID-монитор в духе старого Device Monitor: HEX-команда, отправка,
 * ответ устройства. Окно не знает, откуда взялся {@link HidDevice}, и закрывает
 * его только если само открыло.
 */
public class HidDeviceMonitorWindow extends JFrame {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss.SSS");
    /**
     * hid4java сам добавляет Report ID к массиву: максимум 63 байта payload,
     * иначе по шине уйдёт 65 байт и устройство/драйвер могут отвергнуть пакет.
     */
    private static final int PAYLOAD_SIZE = Constants.HidCommunication.HID_PACKET_SIZE - 1;
    private static final int RESPONSE_BUFFER_SIZE = Constants.HidCommunication.HID_PACKET_SIZE;
    private static final int MAX_RESPONSE_BYTES = 4096;
    /** После последнего пакета ждём тишину, чтобы добрать страницы многостраничного ответа. */
    private static final int RESPONSE_QUIET_MS = 200;

    private final HidDevice device;
    private final boolean closeDeviceOnExit;

    private final JTextArea inputArea = new JTextArea(5, 48);
    private final JTextArea responseArea = new JTextArea(16, 48);
    private final JTextField reportIdField = new JTextField("01", 4);
    private final JTextField timeoutField = new JTextField("1000", 6);
    private final JCheckBox firstByteReportId = new JCheckBox("Первый байт — Report ID", true);
    private final JCheckBox padToPacket = new JCheckBox("Дополнить payload до 63 байт (+ Report ID)", true);
    private final JButton sendButton = new JButton("Отправить");
    private final JButton closeDeviceButton = new JButton("Закрыть устройство");
    private final JLabel statusLabel = new JLabel("Готово");

    public HidDeviceMonitorWindow(HidDevice device, boolean closeDeviceOnExit) {
        this.device = Objects.requireNonNull(device, "device");
        this.closeDeviceOnExit = closeDeviceOnExit;

        setTitle(deviceTitle(device));
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setContentPane(buildContent());
        setMinimumSize(new Dimension(720, 560));
        setSize(820, 640);
        setLocationRelativeTo(null);

        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosed(WindowEvent e) {
                closeOwnedDevice();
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
        JLabel title = new JLabel(deviceTitle(device));
        title.setFont(title.getFont().deriveFont(Font.BOLD, 15f));
        panel.add(title, BorderLayout.NORTH);
        JLabel path = new JLabel("Путь: " + safe(device.getPath()));
        path.setForeground(new Color(0x5A6472));
        panel.add(path, BorderLayout.SOUTH);
        return panel;
    }

    private JComponent buildCenter() {
        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, buildCommandPanel(), buildResponsePanel());
        split.setResizeWeight(0.42);
        split.setBorder(null);
        return split;
    }

    private JPanel buildCommandPanel() {
        JPanel panel = new JPanel(new BorderLayout(6, 6));
        panel.setBorder(BorderFactory.createTitledBorder("Команда"));

        JLabel hint = new JLabel("HEX: 01 00 09 55 ...  (можно вставлять через пробел, запятую или слитно)");
        hint.setForeground(new Color(0x5A6472));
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
        clearButton.addActionListener(e -> responseArea.setText(""));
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
        statusLabel.setForeground(new Color(0x2F6F4E));
        panel.add(statusLabel, BorderLayout.WEST);
        JLabel deviceState = new JLabel("Состояние: " + (device.isOpen() ? "открыто" : "закрыто"));
        deviceState.setForeground(new Color(0x5A6472));
        panel.add(deviceState, BorderLayout.EAST);
        return panel;
    }

    private void sendSequence() {
        final byte[] raw;
        try {
            raw = HexSequence.parse(inputArea.getText());
        } catch (IllegalArgumentException e) {
            showInputError(e.getMessage());
            return;
        }
        if (raw.length == 0) {
            showInputError("Введите HEX-последовательность.");
            return;
        }

        final byte reportId;
        final byte[] payload;
        final int timeoutMs;
        try {
            if (firstByteReportId.isSelected()) {
                reportId = raw[0];
                payload = Arrays.copyOfRange(raw, 1, raw.length);
            } else {
                reportId = parseReportId(reportIdField.getText());
                payload = raw;
            }
            if (payload.length == 0) {
                throw new IllegalArgumentException(
                        "После Report ID нужен хотя бы один байт payload.");
            }
            if (payload.length > PAYLOAD_SIZE) {
                throw new IllegalArgumentException(
                        "Слишком длинная команда: " + payload.length + " байт, максимум " + PAYLOAD_SIZE
                                + " (Report ID передаётся отдельно)");
            }
            timeoutMs = parseTimeout(timeoutField.getText());
        } catch (IllegalArgumentException e) {
            showInputError(e.getMessage());
            return;
        }

        final byte[] outgoing = padToPacket.isSelected() && payload.length < PAYLOAD_SIZE
                ? Arrays.copyOf(payload, PAYLOAD_SIZE)
                : payload;

        append("TX " + LocalTime.now().format(TIME)
                + "  report=0x" + String.format("%02X", reportId & 0xFF)
                + ", " + outgoing.length + " байт\n"
                + HexSequence.format(outgoing, outgoing.length) + "\n");

        sendButton.setEnabled(false);
        statusLabel.setForeground(new Color(0x2F6F4E));
        statusLabel.setText("Отправка...");

        new SwingWorker<ReadResult, Void>() {
            @Override
            protected ReadResult doInBackground() throws Exception {
                int written = device.write(outgoing, outgoing.length, reportId);
                if (written < 1) {
                    throw new IOException("Ошибка записи: " + safe(device.getLastErrorMessage()));
                }

                ByteArrayOutputStream data = new ByteArrayOutputStream();
                int packets = 0;
                long deadline = System.currentTimeMillis() + timeoutMs;
                long lastDataAt = 0;
                while (System.currentTimeMillis() < deadline && data.size() < MAX_RESPONSE_BYTES) {
                    byte[] buffer = new byte[RESPONSE_BUFFER_SIZE];
                    long remaining = Math.max(1, deadline - System.currentTimeMillis());
                    int read = device.read(buffer, (int) Math.min(RESPONSE_QUIET_MS, remaining));
                    if (read < 0) {
                        throw new IOException("Ошибка чтения: " + safe(device.getLastErrorMessage()));
                    }
                    if (read == 0) {
                        if (packets > 0 && System.currentTimeMillis() - lastDataAt >= RESPONSE_QUIET_MS) {
                            break;
                        }
                        Thread.sleep(10);
                        continue;
                    }
                    data.write(buffer, 0, read);
                    packets++;
                    lastDataAt = System.currentTimeMillis();
                }
                return new ReadResult(written, data.toByteArray(), packets);
            }

            @Override
            protected void done() {
                sendButton.setEnabled(true);
                try {
                    ReadResult result = get();
                    if (result.data().length == 0) {
                        append("RX " + LocalTime.now().format(TIME)
                                + "  ответа нет (0 байт, записано " + result.bytesWritten() + ")\n\n");
                        statusLabel.setForeground(new Color(0x8A5A1A));
                        statusLabel.setText("Команда отправлена, ответа нет");
                    } else {
                        append("RX " + LocalTime.now().format(TIME)
                                + "  " + result.packets() + " пакет(ов), "
                                + result.data().length + " байт\n"
                                + HexSequence.format(result.data(), result.data().length) + "\n\n");
                        statusLabel.setForeground(new Color(0x2F6F4E));
                        statusLabel.setText("Получено " + result.data().length + " байт");
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    appendError("Отправка прервана");
                } catch (ExecutionException e) {
                    appendError(e.getCause() == null ? e.getMessage() : e.getCause().getMessage());
                }
            }
        }.execute();
    }

    private void closeDevice() {
        if (device.isOpen()) {
            device.close();
        }
        sendButton.setEnabled(false);
        closeDeviceButton.setEnabled(false);
        statusLabel.setForeground(new Color(0x8A2F2F));
        statusLabel.setText("Устройство закрыто");
    }

    private void closeOwnedDevice() {
        if (closeDeviceOnExit && device.isOpen()) {
            device.close();
        }
    }

    private void showInputError(String message) {
        statusLabel.setForeground(new Color(0x8A2F2F));
        statusLabel.setText(message);
        JOptionPane.showMessageDialog(this, message, "Проверьте команду", JOptionPane.WARNING_MESSAGE);
    }

    private void appendError(String message) {
        append("ОШИБКА " + LocalTime.now().format(TIME) + "  " + safe(message) + "\n\n");
        statusLabel.setForeground(new Color(0x8A2F2F));
        statusLabel.setText("Ошибка обмена");
    }

    private void append(String text) {
        responseArea.append(text);
        responseArea.setCaretPosition(responseArea.getDocument().getLength());
    }

    private static byte parseReportId(String text) {
        String normalized = text == null ? "" : text.trim().replace("0x", "").replace("0X", "");
        if (normalized.isEmpty()) {
            return 0;
        }
        int value;
        try {
            value = Integer.parseInt(normalized, 16);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Report ID должен быть HEX-числом от 00 до FF.");
        }
        if (value < 0 || value > 0xFF) {
            throw new IllegalArgumentException("Report ID должен быть от 00 до FF.");
        }
        return (byte) value;
    }

    private static int parseTimeout(String text) {
        int value;
        try {
            value = Integer.parseInt(text == null ? "" : text.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Таймаут должен быть целым числом миллисекунд.");
        }
        if (value < 1 || value > 30_000) {
            throw new IllegalArgumentException("Таймаут должен быть от 1 до 30000 мс.");
        }
        return value;
    }

    private static String deviceTitle(HidDevice device) {
        return String.format("HID-монитор — %04X:%04X  %s",
                device.getVendorId(), device.getProductId(), safe(device.getProduct()));
    }

    private static String safe(String value) {
        return value == null || value.isBlank() ? "—" : value;
    }

    private record ReadResult(int bytesWritten, byte[] data, int packets) {
    }
}
