package org.example.gui.devices.boto120.serial.emulation;

import com.fazecast.jSerialComm.SerialPort;
import lombok.extern.slf4j.Slf4j;
import org.example.protocols.boto.BotoModbusUtil;
import org.example.protocols.devices.boto120.serial.emulation.Boto120Emulator;
import org.example.protocols.devices.emulation.EmulatorCommandLog;

import javax.swing.*;
import javax.swing.border.TitledBorder;
import java.awt.*;
import java.io.ByteArrayOutputStream;
import java.util.Arrays;
import java.util.prefs.Preferences;

/**
 * Мини-эмулятор термокамеры <b>B-TH-120 E</b> — протокол {@code China Modbus}
 * (FW {@code V3.4.2}), Modbus RTU 9600 8N1, slave 1.
 *
 * <p><b>Не путать с BOTO-800 Modbus</b> — протоколом другой камеры B-TH-800 F
 * ({@code 10/60/63, SCALE=10}, есть Ethernet/Modbus TCP).
 * Разграничение: {@code boto_cameras.md}, карта: {@code boto_120_register_map.md}.
 *
 * <p>Подтверждённые регистры: 12 = текущая температура ×100 (PV дрейфует к уставке),
 * 100 = уставка ×100, 105 = вкл/выкл (1/0). Остальные адреса читаются нулями.
 * Все запросы логируются.
 */
@Slf4j
public class Boto120EmulationPanel extends JPanel {

    private static final String PREFS_NODE = "org/example/gui/devices/boto120/serial/emulation";
    private static final String PREFS_KEY_PORT = "lastEmuPort";

    private static final int BAUD = 9600;
    private static final int READ_TIMEOUT_MS = 50;
    private static final long FRAME_TIMEOUT_MS = 120;

    private SerialPort port;
    private volatile boolean running = false;
    private Thread readerThread;
    private final ByteArrayOutputStream buffer = new ByteArrayOutputStream();

    private final Boto120Emulator emulator = new Boto120Emulator();

    private final JComboBox<String> portCombo = new JComboBox<>();
    private final JLabel statusLabel = new JLabel("Остановлено");
    private final JTextArea logArea = new JTextArea();
    private final EmulatorCommandLog commandLog = new EmulatorCommandLog("BOTO 120");

    private final Preferences prefs = Preferences.userRoot().node(PREFS_NODE);

    public Boto120EmulationPanel() {
        super(new BorderLayout(8, 8));
        setBorder(new TitledBorder("B-TH-120 E · «China Modbus» (12/100/105, ×100) — "
                + "НЕ BOTO-800 (10/60/63, ×10)"));
        buildUi();
        refreshPorts();
        String last = prefs.get(PREFS_KEY_PORT, "");
        if (!last.isEmpty()) portCombo.setSelectedItem(last);
    }

    private void buildUi() {
        JPanel top = new JPanel();
        top.setLayout(new BoxLayout(top, BoxLayout.Y_AXIS));

        JPanel portRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        portRow.add(new JLabel("COM:"));
        portCombo.setPreferredSize(new Dimension(160, 26));
        portRow.add(portCombo);
        JButton refreshBtn = new JButton("Обновить");
        refreshBtn.addActionListener(e -> refreshPorts());
        portRow.add(refreshBtn);
        JButton openBtn = new JButton("Открыть");
        openBtn.addActionListener(e -> openPort());
        portRow.add(openBtn);
        JButton closeBtn = new JButton("Закрыть");
        closeBtn.addActionListener(e -> closePort());
        portRow.add(closeBtn);
        top.add(portRow);

        JPanel cmdRow = EmulatorCommandLog.createControls(commandLog);
        cmdRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        top.add(cmdRow);

        logArea.setEditable(false);
        logArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        JScrollPane scroll = new JScrollPane(logArea);

        statusLabel.setFont(new Font(Font.DIALOG, Font.PLAIN, 12));

        add(top, BorderLayout.NORTH);
        add(scroll, BorderLayout.CENTER);
        add(statusLabel, BorderLayout.SOUTH);
    }

    private void refreshPorts() {
        String prev = (String) portCombo.getSelectedItem();
        portCombo.removeAllItems();
        SerialPort[] ports = SerialPort.getCommPorts();
        for (SerialPort p : ports) portCombo.addItem(p.getSystemPortName());
        if (portCombo.getItemCount() == 0) portCombo.addItem("— нет COM-портов —");
        else if (prev != null) portCombo.setSelectedItem(prev);
    }

    private void openPort() {
        String portName = (String) portCombo.getSelectedItem();
        if (portName == null || portName.startsWith("—")) return;
        if (port != null && port.isOpen()) closePort();
        port = SerialPort.getCommPort(portName);
        port.setBaudRate(BAUD);
        port.setNumDataBits(8);
        port.setNumStopBits(SerialPort.ONE_STOP_BIT);
        port.setParity(SerialPort.NO_PARITY);
        port.setFlowControl(SerialPort.FLOW_CONTROL_DISABLED);
        port.setComPortTimeouts(SerialPort.TIMEOUT_READ_SEMI_BLOCKING, READ_TIMEOUT_MS, 0);
        if (!port.openPort()) {
            appendLog("Не удалось открыть " + portName);
            port = null;
            return;
        }
        prefs.put(PREFS_KEY_PORT, portName);
        running = true;
        startReader();
        statusLabel.setText("Эмуляция: " + portName + " @ 9600 8N1");
        appendLog("Порт открыт: " + portName + " @ 9600 8N1");
    }

    public boolean isRunning() { return running && port != null && port.isOpen(); }

    private void closePort() {
        running = false;
        readerThread = null;
        if (port != null && port.isOpen()) port.closePort();
        port = null;
        synchronized (buffer) { buffer.reset(); }
        statusLabel.setText("Остановлено");
    }

    public void shutdown() { closePort(); }

    private void startReader() {
        readerThread = new Thread(() -> {
            byte[] single = new byte[1];
            long lastByteAt = 0;
            boolean collecting = false;
            while (running && port != null && port.isOpen()) {
                try {
                    int r = port.readBytes(single, 1);
                    long now = System.currentTimeMillis();
                    if (r > 0) {
                        if (!collecting) {
                            collecting = true;
                            synchronized (buffer) { buffer.reset(); }
                        }
                        synchronized (buffer) { buffer.write(single[0]); }
                        lastByteAt = now;
                    } else if (collecting && (now - lastByteAt > FRAME_TIMEOUT_MS)) {
                        processBuffer();
                        collecting = false;
                    }
                } catch (Exception e) {
                    if (running) log.error("Boto120Emu read error", e);
                }
            }
        }, "Boto120Emu-Reader");
        readerThread.setDaemon(true);
        readerThread.start();
    }

    private void processBuffer() {
        byte[] data;
        synchronized (buffer) {
            data = buffer.toByteArray();
        }
        if (data.length < 1) return;

        int frameLen = BotoModbusUtil.expectedRequestFrameLength(data);
        if (frameLen > 0 && data.length < frameLen) return;   // ждём остаток кадра, буфер не чистим

        synchronized (buffer) { buffer.reset(); }

        if (frameLen <= 0) {
            // Нераспознанный поток (возможно, не Modbus) — не теряем его, показываем как есть.
            if (data.length > 64) data = Arrays.copyOf(data, 64);
            appendLog("RX << " + BotoModbusUtil.bytesToHex(data) + "   // не распознан как Modbus-кадр, ответа нет");
            return;
        }

        byte[] frame = Arrays.copyOf(data, frameLen);

        appendLog("RX << " + BotoModbusUtil.bytesToHex(frame));
        if (!BotoModbusUtil.validateCrc(frame)) {
            appendLog("     CRC ошибка, ответ не отправлен");
            return;
        }
        byte[] response = emulator.buildResponse(frame, commandLog, this::appendLog, System.currentTimeMillis());
        if (response != null && response.length > 0) {
            port.writeBytes(response, response.length);
            appendLog("TX >> " + BotoModbusUtil.bytesToHex(response));
        } else {
            appendLog("TX >> (нет ответа)");
        }
    }

    private void appendLog(String line) {
        SwingUtilities.invokeLater(() -> {
            logArea.append(line + "\n");
            logArea.setCaretPosition(logArea.getDocument().getLength());
        });
    }
}
