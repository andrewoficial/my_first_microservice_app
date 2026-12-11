package org.example.gui.devices.stu.mcps.emulation;

import org.example.protocols.devices.stu.mcps.AsyncLogger;
import org.example.protocols.devices.stu.mcps.control.McpsCommunicationService;
import org.example.protocols.devices.stu.mcps.emulation.McpsDeviceModel;

import javax.swing.*;
import java.awt.*;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Тонкая панель эмулятора SPB_STU_MCPS: только отображение и привязка.
 * Вся логика прибора — в {@link McpsDeviceModel} (реагирует на команды,
 * гасит импульсы, считает метрики); в вебе эту же модель нарисует страница.
 */
public class McpsTestResponderPanel extends JPanel {

    private static final int CHANNEL_COUNT = McpsDeviceModel.CHANNEL_COUNT;
    private static final int WINDOW_MS = 2000;
    private static final int MAX_LOG_LINES = 200;
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm:ss.SSS");

    private final McpsCommunicationService service;
    private final AsyncLogger logger;
    private final McpsDeviceModel model = new McpsDeviceModel();

    private final JButton startBtn = new JButton("Старт слушателя");
    private final JButton stopBtn = new JButton("Стоп");
    private final JComboBox<String> portCombo = new JComboBox<>();

    private final OscilloscopePanel oscilloscopePanel = new OscilloscopePanel();
    private final JTextArea logArea = new JTextArea();
    private final JLabel[] channelStateLamps = new JLabel[CHANNEL_COUNT];
    private final JLabel[] channelInfoLabels = new JLabel[CHANNEL_COUNT];

    private final ScheduledExecutorService scheduler = Executors.newScheduledThreadPool(2);
    private final Timer refreshTimer = new Timer(50, e -> oscilloscopePanel.repaint());

    public McpsTestResponderPanel(AsyncLogger logger) {
        this.logger = logger;
        this.service = new McpsCommunicationService(logger);

        setLayout(new BorderLayout(5, 5));
        setBorder(BorderFactory.createTitledBorder("Тестовый Responder (симулятор устройства)"));

        add(createTopPanel(), BorderLayout.NORTH);
        add(oscilloscopePanel, BorderLayout.CENTER);
        add(createBottomPanel(), BorderLayout.SOUTH);

        model.setLogSink(this::addLog);
        // ответ модели уходит в шину; на неизвестные команды модель отвечает null
        service.addResponseListener(command -> {
            String response = model.respond(command);
            if (response != null) {
                service.sendCommand(response);
            }
            oscilloscopePanel.repaint();
        });

        startBtn.addActionListener(e -> startListening());
        stopBtn.addActionListener(e -> stopListening());
        stopBtn.setEnabled(false);

        // тик: автовыключение импульсов (подстраховка планировщика модели)
        // и обновление метрик/ламп
        scheduler.scheduleAtFixedRate(() -> {
            model.processAutoOff(System.currentTimeMillis());
            updateMetricsUI();
        }, 200, 100, TimeUnit.MILLISECONDS);

        refreshTimer.start();
    }

    private JPanel createTopPanel() {
        JPanel p = new JPanel(new FlowLayout(FlowLayout.LEFT));
        p.add(new JLabel("COM порт:"));
        refreshPorts();
        p.add(portCombo);
        p.add(startBtn);
        p.add(stopBtn);
        return p;
    }

    private JPanel createBottomPanel() {
        JPanel bottom = new JPanel(new GridLayout(1, 2, 10, 0));

        JPanel statePanel = new JPanel(new GridLayout(CHANNEL_COUNT, 1, 2, 2));
        statePanel.setBorder(BorderFactory.createTitledBorder("Состояние каналов"));
        for (int i = 0; i < CHANNEL_COUNT; i++) {
            int ch = i + 1;
            JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 5, 0));

            channelStateLamps[i] = new JLabel("\u25CF");
            channelStateLamps[i].setForeground(Color.GRAY);
            channelStateLamps[i].setFont(new Font("Monospaced", Font.BOLD, 14));

            channelInfoLabels[i] = new JLabel("CH" + ch + ": ВЫКЛ | #0 | 0.0Гц | \u00B10мс");

            row.add(channelStateLamps[i]);
            row.add(channelInfoLabels[i]);
            statePanel.add(row);
        }

        logArea.setEditable(false);
        logArea.setFont(new Font("Monospaced", Font.PLAIN, 11));
        logArea.setRows(8);
        JScrollPane logScroll = new JScrollPane(logArea);
        logScroll.setBorder(BorderFactory.createTitledBorder("Лог событий"));

        bottom.add(statePanel);
        bottom.add(logScroll);

        return bottom;
    }

    private void refreshPorts() {
        portCombo.removeAllItems();
        com.fazecast.jSerialComm.SerialPort[] ports = com.fazecast.jSerialComm.SerialPort.getCommPorts();
        for (com.fazecast.jSerialComm.SerialPort p : ports) {
            portCombo.addItem(p.getSystemPortName());
        }
    }

    private void startListening() {
        String port = (String) portCombo.getSelectedItem();
        if (port == null) return;

        if (service.openPort(port)) {
            startBtn.setEnabled(false);
            stopBtn.setEnabled(true);
            logger.info("Responder started on " + port);
            addLog("Слушатель запущен на порту " + port);
        }
    }

    private void stopListening() {
        service.closePort();
        startBtn.setEnabled(true);
        stopBtn.setEnabled(false);
        logger.info("Responder stopped");
        addLog("Слушатель остановлен");
    }

    private void updateMetricsUI() {
        SwingUtilities.invokeLater(() -> {
            for (int ch = 1; ch <= CHANNEL_COUNT; ch++) {
                int idx = ch - 1;
                boolean on = model.isChannelOn(ch);
                double freq = model.frequency(ch);
                double jitter = model.jitter(ch);
                channelStateLamps[idx].setForeground(on ? new Color(0, 220, 80) : Color.GRAY);
                channelInfoLabels[idx].setText(String.format("CH%02d: %s | #%d | %.1fГц | \u00B1%.0fмс",
                        ch, on ? "ВКЛ " : "ВЫКЛ", model.getPulseCount(ch), freq, jitter));
            }
        });
    }

    private void addLog(String msg) {
        String line = "[" + LocalTime.now().format(TIME_FMT) + "] " + msg;
        logArea.setText(logArea.getText() + line + "\n");
        if (logArea.getLineCount() > MAX_LOG_LINES) {
            logArea.setText(logArea.getText()
                    .substring(logArea.getText().indexOf('\n') + 1));
        }
        SwingUtilities.invokeLater(() ->
                logArea.setCaretPosition(logArea.getDocument().getLength()));
    }

    public void shutdown() {
        stopListening();
        refreshTimer.stop();
        scheduler.shutdownNow();
        model.shutdown();
    }

    // ================== Осциллограф ==================
    private class OscilloscopePanel extends JPanel {
        private static final int Y_MARGIN = 10;
        private static final Color BG = new Color(16, 16, 24);
        private static final Color GRID = new Color(36, 36, 48);
        private static final Color WAVE = new Color(0, 200, 100);

        OscilloscopePanel() {
            setPreferredSize(new Dimension(800, 400));
            setBackground(BG);
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            Graphics2D g2 = (Graphics2D) g;
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

            int w = getWidth();
            int h = getHeight();
            long now = System.currentTimeMillis();
            long windowStart = now - WINDOW_MS;
            int channelH = (h - Y_MARGIN * 2) / CHANNEL_COUNT;

            drawGrid(g2, w, h, channelH, now, windowStart);

            for (int ch = 1; ch <= CHANNEL_COUNT; ch++) {
                int yBase = Y_MARGIN + (ch - 1) * channelH;
                int lowY = yBase + (int) (channelH * 0.72);
                int highY = yBase + (int) (channelH * 0.18);

                g2.setColor(new Color(180, 180, 200));
                g2.setFont(new Font("Monospaced", Font.BOLD, 11));
                g2.drawString("CH" + ch, 5, yBase + 13);

                List<McpsDeviceModel.StateEvent> events = model.getChannelEvents(ch);
                if (events.isEmpty()) {
                    g2.setColor(WAVE);
                    g2.drawLine(0, lowY, w, lowY);
                    continue;
                }

                boolean currentOn = false;
                for (McpsDeviceModel.StateEvent evt : events) {
                    if (evt.timestamp <= windowStart) {
                        currentOn = evt.on;
                    }
                }

                g2.setColor(WAVE);
                g2.setStroke(new BasicStroke(2));
                int prevX = 0;
                int prevY = currentOn ? highY : lowY;

                for (McpsDeviceModel.StateEvent evt : events) {
                    if (evt.timestamp < windowStart) continue;
                    int x = (int) ((evt.timestamp - windowStart) * w / WINDOW_MS);
                    if (x > w) break;

                    g2.drawLine(prevX, prevY, Math.min(x, w), prevY);

                    currentOn = evt.on;
                    int newY = currentOn ? highY : lowY;
                    if (x <= w) {
                        g2.drawLine(x, prevY, x, newY);
                    }

                    prevX = x;
                    prevY = newY;
                }

                if (prevX < w) {
                    g2.drawLine(prevX, prevY, w, prevY);
                }
            }
        }

        private void drawGrid(Graphics2D g2, int w, int h, int channelH, long now, long windowStart) {
            g2.setColor(GRID);
            g2.setStroke(new BasicStroke(1));

            for (int i = 0; i <= CHANNEL_COUNT; i++) {
                int y = Y_MARGIN + i * channelH;
                g2.drawLine(0, y, w, y);
            }

            int gridCols = WINDOW_MS / 200;
            for (int i = 1; i < gridCols; i++) {
                int x = i * w / gridCols;
                g2.drawLine(x, Y_MARGIN, x, h - Y_MARGIN);
            }

            g2.setFont(new Font("Monospaced", Font.PLAIN, 9));
            g2.setColor(Color.GRAY);
            for (int i = 0; i <= gridCols; i++) {
                int x = i * w / gridCols;
                long t = windowStart + i * 200L;
                String label = String.format("%.1fs", (t - now) / 1000.0);
                g2.drawString(label, x + 3, h - 3);
            }
        }
    }
}
