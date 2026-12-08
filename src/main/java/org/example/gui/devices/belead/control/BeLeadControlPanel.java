package org.example.gui.devices.belead.control;

import com.fazecast.jSerialComm.SerialPort;
import org.example.gui.utilites.GuiUtilities;
import org.example.protocols.belead.BeLeadCommandRegistry;
import org.example.protocols.devices.belead.control.BeLeadHostService;
import org.example.services.pooling.answers.AnswerValues;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.border.TitledBorder;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridLayout;
import java.util.Locale;
import java.util.Map;

/**
 * Панель управления BeLead: чтение конфигурации сенсора (config-режим
 * {@code 13 10 → 13 12 → 13 11}), ноль/калибровка по концентрации и
 * живой опрос {@code 13 05}. По сути лёгкий аналог официальной утилиты.
 *
 * <p>Работает с реальным датчиком или с эмулятором слона через пару
 * COM-портов. Линия 38400 8N1.
 */
public class BeLeadControlPanel extends JPanel {

    private static final int MAX_LOG = 400;

    private final BeLeadCommandRegistry registry = new BeLeadCommandRegistry();
    private final BeLeadHostService service = new BeLeadHostService();

    private final JComboBox<String> portCombo = new JComboBox<>();
    private final JComboBox<String> baudCombo =
            new JComboBox<>(new String[]{"38400", "19200", "9600", "57600", "115200"});
    private final JButton openBtn = new JButton("Открыть");
    private final JButton closeBtn = new JButton("Закрыть");
    private final JButton readConfigBtn = new JButton("Прочитать конфигурацию");
    private final JButton zeroBtn = new JButton("Ноль (校零)");
    private final JButton spanBtn = new JButton("Калибровка (校准)");
    private final JTextField gasConField = new JTextField("11", 8);
    private final JCheckBox livePollCheck = new JCheckBox("Опрос живых данных (13 05, 1 Гц)");
    private final JTextArea logArea = new JTextArea();

    /** Живые значения: 0 концентрация, 1 температура, 2 влажность, 3 Fa. */
    private final JLabel[] liveLabels = new JLabel[4];

    /** Поля конфигурации: индекс = порядку каналов в parseConfigResponse. */
    private final JTextField[] configFields = new JTextField[40];

    private volatile byte[] lastDatFrame;
    private volatile byte[] lastAckFrame;
    private javax.swing.Timer liveTimer;

    public BeLeadControlPanel() {
        setLayout(new BorderLayout(8, 8));
        setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

        add(buildTopPanel(), BorderLayout.NORTH);
        add(buildCenterPanel(), BorderLayout.CENTER);

        service.addFrameListener(this::onFrame);
        service.addLogListener(this::appendLog);

        refreshPorts();
        readConfigBtn.setEnabled(false);
        zeroBtn.setEnabled(false);
        spanBtn.setEnabled(false);
        livePollCheck.setEnabled(false);
        GuiUtilities.darkenInputs(this);
    }

    private JComponent buildTopPanel() {
        JPanel top = new JPanel();
        top.setLayout(new BoxLayout(top, BoxLayout.Y_AXIS));

        JPanel portRow = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.LEFT));
        portRow.add(new JLabel("Порт:"));
        portCombo.setPreferredSize(new Dimension(260, 26));
        portRow.add(portCombo);
        JButton refreshBtn = new JButton("⟳");
        refreshBtn.addActionListener(e -> refreshPorts());
        portRow.add(refreshBtn);
        portRow.add(new JLabel("Бод:"));
        portRow.add(baudCombo);
        portRow.add(openBtn);
        portRow.add(closeBtn);
        top.add(portRow);

        JPanel actionRow = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.LEFT));
        actionRow.add(readConfigBtn);
        actionRow.add(zeroBtn);
        actionRow.add(new JLabel("Газ (ppm):"));
        actionRow.add(gasConField);
        actionRow.add(spanBtn);
        actionRow.add(livePollCheck);
        top.add(actionRow);

        JPanel liveRow = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.LEFT));
        liveRow.add(new JLabel("Живые данные:"));
        String[] names = {"Conc, ppm", "T, °C", "RH, %", "Fa"};
        for (int i = 0; i < liveLabels.length; i++) {
            liveLabels[i] = new JLabel("—");
            liveLabels[i].setFont(liveLabels[i].getFont().deriveFont(Font.BOLD));
            liveRow.add(new JLabel(names[i] + ":"));
            liveRow.add(liveLabels[i]);
        }
        top.add(liveRow);

        openBtn.addActionListener(e -> openPort());
        closeBtn.addActionListener(e -> closePort());
        readConfigBtn.addActionListener(e -> runReadConfig());
        zeroBtn.addActionListener(e -> runZero());
        spanBtn.addActionListener(e -> runSpan());
        livePollCheck.addActionListener(e -> toggleLivePoll());
        return top;
    }

    private JComponent buildCenterPanel() {
        JPanel configGrid = new JPanel(new GridLayout(0, 4, 4, 2));
        String[] names = configFieldNames();
        for (int i = 0; i < configFields.length; i++) {
            configFields[i] = new JTextField("—");
            configFields[i].setEditable(false);
            configGrid.add(new JLabel(names[i]));
            configGrid.add(configFields[i]);
        }
        JScrollPane configScroll = new JScrollPane(configGrid);
        configScroll.setBorder(new TitledBorder("Конфигурация сенсора"));
        configScroll.setPreferredSize(new Dimension(760, 420));

        logArea.setEditable(false);
        logArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 11));
        JScrollPane logScroll = new JScrollPane(logArea);
        logScroll.setBorder(new TitledBorder("Обмен"));
        logScroll.setPreferredSize(new Dimension(320, 420));

        JPanel center = new JPanel(new BorderLayout(8, 8));
        center.add(configScroll, BorderLayout.CENTER);
        center.add(logScroll, BorderLayout.EAST);
        return center;
    }

    private static String[] configFieldNames() {
        return new String[]{
                "Серийный номер", "SensorID", "Тип газа (1 CH4/2 C3H8/3 C4H10)", "DAC выход (код)",
                "Режим DAC", "DacOffset", "DacZero", "DacFsd",
                "Диапазон цифр. выхода", "RsvU32_1", "RsvU32_2", "aLow",
                "aMiddle", "aHigh", "nLow", "nMiddle",
                "nHigh", "alphaPos", "alphaNeg", "betaPos",
                "betaNeg", "kRH", "lRH", "Zero",
                "TcalZero", "SpanLowGas", "SpanLow (коэфф.)", "TcalLow",
                "SpanMiddleGas", "SpanMiddle (коэфф.)", "TcalMiddle", "SpanHighGas",
                "SpanHigh (коэфф.)", "TcalHigh", "Uptime (с)", "Прошивка",
                "Baudrate сенсора", "delaymS", "Режим вывода данных", "Период вывода (с)"
        };
    }

    private void refreshPorts() {
        portCombo.removeAllItems();
        for (SerialPort port : SerialPort.getCommPorts()) {
            portCombo.addItem(port.getSystemPortName() + " — " + port.getDescriptivePortName());
        }
    }

    private String selectedPortName() {
        String selected = (String) portCombo.getSelectedItem();
        return selected == null ? "" : selected.split(" — ")[0].trim();
    }

    private void openPort() {
        if (service.openPort(selectedPortName(), Integer.parseInt((String) baudCombo.getSelectedItem()))) {
            openBtn.setEnabled(false);
            closeBtn.setEnabled(true);
            readConfigBtn.setEnabled(true);
            zeroBtn.setEnabled(true);
            spanBtn.setEnabled(true);
            livePollCheck.setEnabled(true);
        } else {
            appendLog("Не удалось открыть порт");
        }
    }

    private void closePort() {
        livePollCheck.setSelected(false);
        toggleLivePoll();
        service.closePort();
        openBtn.setEnabled(true);
        closeBtn.setEnabled(false);
        readConfigBtn.setEnabled(false);
        zeroBtn.setEnabled(false);
        spanBtn.setEnabled(false);
        livePollCheck.setEnabled(false);
    }

    private byte[] frame(String commandName) {
        return registry.getCommandList().getCommand(commandName).build(Map.of());
    }

    private byte[] spanFrame(float ppm) {
        return registry.getCommandList().getCommand("setConc").build(Map.of("value", ppm));
    }

    private boolean waitAck(String what, int attempts) {
        for (int i = 0; i < attempts; i++) {
            byte[] frame = lastAckFrame;
            if (frame != null) {
                lastAckFrame = null;
                return (frame[1] & 0xFF) == 0x16;
            }
            sleep(50);
        }
        appendLog(what + ": нет ответа");
        return false;
    }

    private byte[] waitDat(int attempts) {
        for (int i = 0; i < attempts; i++) {
            byte[] frame = lastDatFrame;
            if (frame != null) {
                lastDatFrame = null;
                return frame;
            }
            sleep(50);
        }
        return null;
    }

    private void runReadConfig() {
        readConfigBtn.setEnabled(false);
        new SwingWorker<Boolean, Void>() {
            @Override
            protected Boolean doInBackground() {
                lastAckFrame = null;
                lastDatFrame = null;
                service.send(frame("configEnter"));
                if (!waitAck("вход в конфиг-режим", 40)) {
                    return false;
                }
                byte[] config = null;
                for (int attempt = 0; attempt < 3 && config == null; attempt++) {
                    lastDatFrame = null;
                    service.send(frame("readConfig"));
                    config = waitDat(100);
                }
                boolean ok = config != null;
                lastAckFrame = null;
                service.send(frame("configExit"));
                waitAck("выход из конфиг-режима", 40);
                if (ok) {
                    fillConfig(config);
                }
                return ok;
            }

            @Override
            protected void done() {
                try {
                    appendLog(get() ? "Конфигурация прочитана (ReadOK)" : "Read FAIL");
                } catch (Exception e) {
                    appendLog("Ошибка: " + e.getMessage());
                }
                readConfigBtn.setEnabled(true);
            }
        }.execute();
    }

    private void fillConfig(byte[] frame) {
        AnswerValues values = registry.getCommandList().getCommand("readConfig").parse(frame);
        if (values == null) {
            appendLog("Конфигурация не разобрана (CRC/длина)");
            return;
        }
        SwingUtilities.invokeLater(() -> {
            for (int i = 0; i < configFields.length && i < values.getValues().length; i++) {
                configFields[i].setText(format(values.getValues()[i]));
            }
        });
    }

    private void runZero() {
        zeroBtn.setEnabled(false);
        new SwingWorker<Boolean, Void>() {
            @Override
            protected Boolean doInBackground() {
                lastAckFrame = null;
                service.send(frame("setZero"));
                return waitAck("ноль", 60);
            }

            @Override
            protected void done() {
                try {
                    appendLog(get() ? "Zero OK" : "Zero FAIL");
                } catch (Exception e) {
                    appendLog("Ошибка: " + e.getMessage());
                }
                zeroBtn.setEnabled(true);
            }
        }.execute();
    }

    private void runSpan() {
        float ppm;
        try {
            ppm = Float.parseFloat(gasConField.getText().trim().replace(',', '.'));
        } catch (NumberFormatException e) {
            appendLog("Введите концентрацию газа, число");
            return;
        }
        spanBtn.setEnabled(false);
        new SwingWorker<Boolean, Void>() {
            @Override
            protected Boolean doInBackground() {
                lastAckFrame = null;
                service.send(spanFrame(ppm));
                return waitAck("калибровка", 60);
            }

            @Override
            protected void done() {
                try {
                    appendLog(get() ? "Cal OK (" + ppm + " ppm)" : "Cal FAIL");
                } catch (Exception e) {
                    appendLog("Ошибка: " + e.getMessage());
                }
                spanBtn.setEnabled(true);
            }
        }.execute();
    }

    private void toggleLivePoll() {
        if (liveTimer != null) {
            liveTimer.stop();
            liveTimer = null;
        }
        if (livePollCheck.isSelected() && service.isConnected()) {
            liveTimer = new javax.swing.Timer(1000, e -> service.send(frame("readLive")));
            liveTimer.start();
        }
    }

    private void onFrame(byte[] frame) {
        int type = frame[1] & 0xFF;
        if (type == 0x16 || type == 0x19) {
            lastAckFrame = frame;
            return;
        }
        if (type == 0x1A) {
            lastDatFrame = frame;
            int len = frame[2] & 0xFF;
            if (len == 48) {
                AnswerValues values = registry.getCommandList().getCommand("readLive").parse(frame);
                if (values != null) {
                    SwingUtilities.invokeLater(() -> {
                        double conc = values.getValues()[1];
                        double temp = values.getValues()[2];
                        double hum = values.getValues()[3];
                        double fa = values.getValues()[4];
                        liveLabels[0].setText(format(conc));
                        liveLabels[1].setText(format(temp));
                        liveLabels[2].setText(format(hum));
                        liveLabels[3].setText(format(fa));
                    });
                }
            }
        }
    }

    private static String format(double value) {
        if (value == Math.rint(value) && Math.abs(value) < 1e15) {
            return String.valueOf((long) value);
        }
        return String.format(Locale.US, "%.6f", value);
    }

    private void appendLog(String line) {
        SwingUtilities.invokeLater(() -> {
            logArea.append(line + "\n");
            if (logArea.getLineCount() > MAX_LOG) {
                try {
                    logArea.getDocument().remove(0, logArea.getText().indexOf('\n') + 1);
                } catch (Exception ignored) {
                    // граница лога не критична
                }
            }
            logArea.setCaretPosition(logArea.getDocument().getLength());
        });
    }

    private void sleep(int ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    public void shutdown() {
        service.closePort();
    }
}
