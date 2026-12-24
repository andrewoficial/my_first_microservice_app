package org.example.gui.plugins.manifest;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.swing.BorderFactory;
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
import javax.swing.JToggleButton;
import javax.swing.SwingUtilities;
import javax.swing.Timer;

import com.fazecast.jSerialComm.SerialPort;
import org.example.gui.devices.esp32.kantser.emu.ble.LampIndicator;
import org.example.protocols.manifest.ManifestSpec;
import ru.kantser.gui.gauges.GaugeModel;
import ru.kantser.gui.gauges.Gauges;
import ru.kantser.gui.gauges.RoundGauge;

/**
 * Пилот манифест-формата: окно строит панель прибора из plugin.yaml
 * (словарь виджетов из ТЗ docs/architecture/plugin-manifest.md §2.7)
 * и общается с прибором через line-based COM-линк.
 *
 * <p>Манифест БКМ-4 — текстовый SCPI-протокол; команды отправляются как есть,
 * ответы разбираются regex'ом из манифеста, значения каналов обновляют
 * подписи и спидометры. GUI-логика окна — только раскладка и биндинг.</p>
 */
public final class ManifestPilotFrame extends JFrame {

    /** Зазоры основной раскладки окна, px. */
    private static final int LAYOUT_GAP = 8;
    /** Размер индикатора соединения, px. */
    private static final int LAMP_SIZE = 14;
    /** Вертикальный зазор внутри групп виджетов, px. */
    private static final int GROUP_GAP_V = 4;
    /** Шаг прокрутки колеса мыши, px. */
    private static final int SCROLL_UNIT = 16;
    /** Ширина поля интервала автоопроса, символы. */
    private static final int INTERVAL_COLS = 5;
    /** Ширина текстового поля аргумента, символы. */
    private static final int FIELD_COLS = 8;
    /** Зазор строк виджетов, px. */
    private static final int ROW_GAP_H = 2;
    /** Размер круглого манометра, px. */
    private static final int GAUGE_W = 170;
    private static final int GAUGE_H = 150;
    /** Размер шрифта лога, pt. */
    private static final int LOG_FONT_SIZE = 11;
    /** Размер области лога, px. */
    private static final int LOG_W = 420;
    private static final int LOG_H = 120;
    /** Скорость порта по умолчанию, если не задана в манифесте. */
    private static final int DEFAULT_BAUD = 9600;
    /** Минимальный размер окна, px. */
    private static final int MIN_WIDTH = 940;
    private static final int MIN_HEIGHT = 720;
    /** Верхняя граница шкалы манометра по умолчанию. */
    private static final double GAUGE_DEFAULT_MAX = 100;

    private final ManifestSpec spec;
    private final ManifestSerialLink link = new ManifestSerialLink();

    private final JComboBox<String> portCombo = new JComboBox<>();
    private final JButton openBtn = new JButton("Открыть порт");
    private final JButton closeBtn = new JButton("Закрыть");
    private final LampIndicator connLamp = new LampIndicator();
    private final JTextArea logArea = new JTextArea(6, 40);
    private final Map<String, JLabel> channelValues = new LinkedHashMap<>();
    private final Map<String, GaugeModel> channelGauges = new LinkedHashMap<>();
    private final Map<String, JTextField> argFields = new LinkedHashMap<>();
    private final Map<String, Timer> repeatTimers = new LinkedHashMap<>();
    private final JCheckBox emulatorBox = new JCheckBox("Эмулятор (без порта)");
    private Object emulator;
    private java.lang.reflect.Method emulatorRespond;

    public ManifestPilotFrame(Path pluginFolder) throws Exception {
        super("Пилот манифеста: " + pluginFolder.getFileName());
        this.spec = ManifestSpec.load(pluginFolder);

        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setLayout(new BorderLayout(LAYOUT_GAP, LAYOUT_GAP));

        add(buildTopPanel(), BorderLayout.NORTH);
        add(buildCenter(), BorderLayout.CENTER);
        add(buildLogPanel(), BorderLayout.SOUTH);

        link.setOnLine(this::onLine);

        Object emulatorClass = spec.rootValue("emulator");
        if (emulatorClass != null) {
            try {
                emulator = Class.forName(String.valueOf(emulatorClass))
                        .getDeclaredConstructor().newInstance();
                emulatorRespond = emulator.getClass()
                        .getMethod("respond", String.class);
                emulatorBox.setSelected(true);
                emulatorBox.addActionListener(e -> addLog(emulatorBox.isSelected()
                        ? "Команды идут во встроенный эмулятор"
                        : "Команды идут в COM-порт"));
            }
            catch (ReflectiveOperationException e) {
                addLog("Эмулятор недоступен: " + e.getMessage());
                emulatorBox.setEnabled(false);
            }
        }

        openBtn.addActionListener(e -> {
            String portName = (String) portCombo.getSelectedItem();
            if (portName == null) {
                return;
            }
            int baud = (int) numeric(spec.transport(), "baud", DEFAULT_BAUD);
            boolean opened = link.open(portName, baud);
            connLamp.setLampColor(opened ? Color.GREEN : Color.RED);
            addLog(opened
                    ? "Порт открыт: " + portName + " @ " + baud
                    : "Не удалось открыть " + portName);
        });
        closeBtn.addActionListener(e -> {
            link.close();
            connLamp.setLampColor(Color.RED);
            addLog("Порт закрыт");
        });

        pack();
        setSize(Math.max(getWidth(), MIN_WIDTH), Math.max(getHeight(), MIN_HEIGHT));
        setLocationRelativeTo(null);
    }

    @Override
    public void dispose() {
        // активный Swing Timer не даёт JVM завершиться после закрытия окна
        repeatTimers.values().forEach(Timer::stop);
        repeatTimers.clear();
        link.close();
        super.dispose();
    }

    // ------------------------------------------------------------------
    // Раскладка из манифеста
    // ------------------------------------------------------------------

    private JPanel buildTopPanel() {
        JPanel top = new JPanel(new BorderLayout(LAYOUT_GAP, LAYOUT_GAP));

        JPanel connection = new JPanel(new FlowLayout(FlowLayout.LEFT));
        connection.add(new JLabel("Порт:"));
        for (SerialPort port : SerialPort.getCommPorts()) {
            portCombo.addItem(port.getSystemPortName());
        }
        connection.add(portCombo);
        connection.add(openBtn);
        connection.add(closeBtn);
        connLamp.setPreferredSize(new Dimension(LAMP_SIZE, LAMP_SIZE));
        connLamp.setLampColor(Color.RED);
        connection.add(connLamp);
        if (emulator != null) {
            connection.add(emulatorBox);
        }
        top.add(connection, BorderLayout.NORTH);

        JPanel header = new JPanel(new GridLayout(2, 1));
        header.add(new JLabel(spec.title() + "  v" + spec.version()));
        header.add(new JLabel(spec.description()));
        top.add(header, BorderLayout.CENTER);
        return top;
    }

    private JComponent buildCenter() {
        JPanel root = new JPanel();
        root.setLayout(new BoxLayout(root, BoxLayout.Y_AXIS));

        for (Map<String, Object> groupSpec : spec.panel()) {
            String groupTitle = String.valueOf(groupSpec.getOrDefault("group", "—"));
            JPanel group = new JPanel(new FlowLayout(FlowLayout.LEFT, LAYOUT_GAP, GROUP_GAP_V));
            group.setBorder(BorderFactory.createTitledBorder(groupTitle));

            Object items = groupSpec.get("items");
            if (items instanceof java.util.List<?> list) {
                for (Object itemObject : list) {
                    if (itemObject instanceof Map<?, ?> raw) {
                        group.add(buildWidget(castMap((Map<?, ?>) raw)));
                    }
                }
            }
            root.add(group);
        }

        JScrollPane scroll = new JScrollPane(root);
        scroll.getVerticalScrollBar().setUnitIncrement(SCROLL_UNIT);
        return scroll;
    }

    private JComponent buildWidget(Map<String, Object> widget) {
        String kind = String.valueOf(widget.getOrDefault("widget", ""));
        switch (kind) {
            case "button" -> {
                String title = String.valueOf(widget.getOrDefault("title", "кнопка"));
                JButton button = new JButton(title);
                button.addActionListener(e -> {
                    if (widget.containsKey("send")) {
                        // прямая команда из виджета (без раздела commands)
                        dispatch(String.valueOf(widget.get("send")));
                        return;
                    }
                    executeCommand(String.valueOf(widget.get("command")));
                });

                // repeat: чекбокс «Авто» + интервал опроса (мс)
                String commandId = widget.containsKey("command")
                        ? String.valueOf(widget.get("command")) : null;
                ManifestSpec.Command command = commandId == null
                        ? null : findCommand(commandId);
                if (command == null || command.repeatMs() == null) {
                    return button;
                }

                JCheckBox auto = new JCheckBox("Авто");
                JTextField interval = new JTextField(String.valueOf(command.repeatMs()), INTERVAL_COLS);
                Timer timer = new Timer(command.repeatMs(), e -> {
                    if (link.isConnected()
                            || (emulator != null && emulatorBox.isSelected())) {
                        executeCommand(commandId);
                    }
                });
                repeatTimers.put(commandId, timer);
                auto.addActionListener(e -> {
                    if (auto.isSelected()) {
                        try {
                            timer.setDelay(Integer.parseInt(interval.getText().trim()));
                            timer.start();
                            addLog("Автоопрос «" + command.titleOrId() + "» включён");
                        }
                        catch (NumberFormatException ex) {
                            auto.setSelected(false);
                        }
                    }
                    else {
                        timer.stop();
                        addLog("Автоопрос «" + command.titleOrId() + "» выключен");
                    }
                });
                interval.addActionListener(e -> {
                    if (auto.isSelected()) {
                        try {
                            timer.setDelay(Integer.parseInt(interval.getText().trim()));
                        }
                        catch (NumberFormatException ignored) {
                        }
                    }
                });

                JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, ROW_GAP_H, 0));
                row.add(button);
                row.add(auto);
                row.add(interval);
                return row;
            }
            case "toggle" -> {
                String title = String.valueOf(widget.getOrDefault("title", "toggle"));
                JToggleButton toggle = new JToggleButton(title);
                String on = String.valueOf(widget.get("on"));
                String off = String.valueOf(widget.get("off"));
                toggle.addActionListener(e ->
                        link.send(toggle.isSelected() ? on : off));
                return toggle;
            }
            case "field" -> {
                String id = String.valueOf(widget.get("id"));
                JTextField field = new JTextField(
                        String.valueOf(widget.getOrDefault("text", "")), FIELD_COLS);
                argFields.put(id, field);
                JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, ROW_GAP_H, 0));
                row.add(new JLabel(String.valueOf(widget.getOrDefault("title", id))));
                row.add(field);
                return row;
            }
            case "value" -> {
                String channelId = String.valueOf(widget.get("channel"));
                JLabel label = new JLabel("—");
                channelValues.put(channelId, label);
                JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, ROW_GAP_H, 0));
                row.add(new JLabel(channelTitle(channelId) + ":"));
                row.add(label);
                return row;
            }
            case "gauge" -> {
                String channelId = String.valueOf(widget.get("channel"));
                double min = numeric(widget, "min", 0);
                double max = numeric(widget, "max", GAUGE_DEFAULT_MAX);
                GaugeModel gaugeModel = new ru.kantser.gui.gauges.DefaultGaugeModel(
                        channelTitle(channelId),
                        String.valueOf(widget.getOrDefault("unit", "")), min, max, min);
                channelGauges.put(channelId, gaugeModel);
                RoundGauge gauge = Gauges.round(gaugeModel);
                gauge.setPreferredSize(new Dimension(GAUGE_W, GAUGE_H));
                return gauge;
            }
            case "log" -> {
                logArea.setEditable(false);
                logArea.setFont(new Font("Monospaced", Font.PLAIN, LOG_FONT_SIZE));
                JScrollPane scroll = new JScrollPane(logArea);
                scroll.setPreferredSize(new Dimension(LOG_W, LOG_H));
                return scroll;
            }
            default -> {
                return new JLabel("Неизвестный виджет: " + kind);
            }
        }
    }

    private JPanel buildLogPanel() {
        JPanel bottom = new JPanel(new BorderLayout());
        bottom.add(new JLabel("Пилот манифест-формата: панель построена из "
                + spec.folder().toString().replace('\\', '/') + "/plugin.yaml"),
                BorderLayout.NORTH);
        return bottom;
    }

    // ------------------------------------------------------------------
    // Обмен: команды из манифеста, разбор ответов regex'ом
    // ------------------------------------------------------------------

    private ManifestSpec.Command findCommand(String id) {
        for (ManifestSpec.Command command : spec.commands()) {
            if (command.id().equals(id)) {
                return command;
            }
        }
        return null;
    }

    private void executeCommand(String commandId) {
        ManifestSpec.Command command = spec.command(commandId);
        String send = command.send();
        // подстановка аргументов {name} из полей панели
        for (Map.Entry<String, JTextField> field : argFields.entrySet()) {
            send = send.replace("{" + field.getKey() + "}", field.getValue().getText().trim());
        }
        dispatch(send);
    }

    /** Отправка команды: во встроенный эмулятор (если включён) или в COM-порт. */
    private void dispatch(String send) {
        if (emulator != null && emulatorBox.isSelected()) {
            try {
                String response = (String) emulatorRespond.invoke(emulator, send);
                addLog("> " + send);
                if (response != null) {
                    onLine(response);
                }
                return;
            }
            catch (Exception e) {
                addLog("Ошибка эмулятора: " + e.getMessage());
                return;
            }
        }
        link.send(send);
        addLog("> " + send);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> castMap(Object value) {
        Map<String, Object> result = new LinkedHashMap<>();
        for (Map.Entry<?, ?> entry : ((Map<?, ?>) value).entrySet()) {
            result.put(String.valueOf(entry.getKey()), entry.getValue());
        }
        return result;
    }

    private void onLine(String line) {
        addLog("< " + line);
        for (ManifestSpec.Command command : spec.commands()) {
            if (command.answerRegex() == null || command.answerRegex().isBlank()) {
                continue;
            }
            var matcher = java.util.regex.Pattern.compile(command.answerRegex())
                    .matcher(line.trim());
            if (!matcher.matches() && !matcher.find()) {
                continue;
            }
            // именованные группы → каналы с source = commandId.group
            for (ManifestSpec.Channel channel : spec.channels()) {
                String source = channel.source();
                if (source == null || !source.startsWith(command.id() + ".")) {
                    continue;
                }
                String group = source.substring(command.id().length() + 1);
                try {
                    applyChannelValue(channel, matcher.group(group));
                }
                catch (IllegalArgumentException ignored) {
                    // группы с таким именем в regex нет
                }
            }
        }
    }

    private void applyChannelValue(ManifestSpec.Channel channel, String rawValue) {
        String display = channel.unit() == null || channel.unit().isBlank()
                ? rawValue : rawValue + " " + channel.unit();
        JLabel label = channelValues.get(channel.id());
        if (label != null) {
            label.setText(display);
        }
        GaugeModel gauge = channelGauges.get(channel.id());
        if (gauge != null && channel.numeric()) {
            try {
                gauge.setValue(Double.parseDouble(rawValue.trim()));
            }
            catch (NumberFormatException ignored) {
            }
        }
        addLog("  " + channel.titleOrId() + " = " + rawValue);
    }

    private String channelTitle(String channelId) {
        for (ManifestSpec.Channel channel : spec.channels()) {
            if (channel.id().equals(channelId)) {
                return channel.titleOrId();
            }
        }
        return channelId;
    }

    private static double numeric(Map<String, Object> widget, String key, double fallback) {
        Object value = widget.get(key);
        return value instanceof Number number ? number.doubleValue() : fallback;
    }

    private void addLog(String message) {
        SwingUtilities.invokeLater(() -> {
            logArea.append(message + "\n");
            logArea.setCaretPosition(logArea.getDocument().getLength());
        });
    }
}
