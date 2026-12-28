package org.example.protocols.devices.stu.mcps.emulation;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * Виртуальный прибор SPB_STU_MCPS: состояние каналов и реакция на команды
 * протокола. Чистый класс без Swing — тонкие клиенты (Swing-панель эмуляции,
 * будущая веб-страница) только рисуют состояние модели и кормят её командами.
 *
 * <p>«Таблица истинности» перенесена с панели {@code McpsTestResponderPanel}
 * как есть (characterization, 2026-12-10):
 * <ul>
 *   <li>{@code @WR<ch> 1[,<duration>]} → включение (duration &gt; 0 — импульс
 *       с автовыключением), ответ {@code @WR<ch> OK};</li>
 *   <li>{@code @WR<ch> 0} → выключение, ответ {@code @WR<ch> OK};</li>
 *   <li>{@code @RDMD} → {@code @RAMD Manual};</li>
 *   <li>{@code @RI<ch>} → {@code @RA<ch> 0} (входы не симулируются);</li>
 *   <li>{@code @RO<ch>} → {@code @RA<ch> 0|1} (реальное состояние);</li>
 *   <li>{@code @RPIN} → {@code @RAIN 00000000};</li>
 *   <li>{@code @RPOU} → {@code @RAOU <8 бит выходов>};</li>
 *   <li>неизвестная команда / кривой аргумент / канал вне 1..8 — ответа нет.</li>
 * </ul></p>
 *
 * <p>Импульсы с длительностью гасятся собственным планировщиком модели
 * (поток-демон, тик ~20 мс); для детерминированных тестов доступен
 * {@link #processAutoOff(long)}.</p>
 */
public final class McpsDeviceModel {

    public static final int CHANNEL_COUNT = 8;
    public static final String DEFAULT_MODE = "Manual";
    /** Окно метрик частоты: сколько последних интервалов учитывается. */
    public static final int PULSE_WINDOW = 20;

    /** Событие переключения канала — вход осциллографа. */
    public static final class StateEvent {
        public final long timestamp;
        public final boolean on;

        StateEvent(long timestamp, boolean on) {
            this.timestamp = timestamp;
            this.on = on;
        }
    }

    private final String deviceMode;
    private final boolean[] channelOnState = new boolean[CHANNEL_COUNT];
    private final long[] channelPulseCount = new long[CHANNEL_COUNT];
    private final long[] autoOffAtMs = new long[CHANNEL_COUNT];
    private final Map<Integer, List<Long>> channelPulseTimes = new ConcurrentHashMap<>();
    private final Map<Integer, List<StateEvent>> channelEvents = new ConcurrentHashMap<>();

    private final ScheduledExecutorService autoOffScheduler =
            Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "McpsDeviceModel-AutoOff");
                t.setDaemon(true);
                return t;
            });

    private Consumer<String> logSink;

    public McpsDeviceModel() {
        this(DEFAULT_MODE);
    }

    public McpsDeviceModel(String deviceMode) {
        this.deviceMode = deviceMode;
        for (int ch = 1; ch <= CHANNEL_COUNT; ch++) {
            channelPulseTimes.put(ch, new CopyOnWriteArrayList<>());
            channelEvents.put(ch, new CopyOnWriteArrayList<>());
        }
        autoOffScheduler.scheduleAtFixedRate(
                () -> processAutoOff(System.currentTimeMillis()), 20, 20, TimeUnit.MILLISECONDS);
    }

    /** Куда модель пишет свои журнальные строки (панель/веб рисуют как хотят). */
    public void setLogSink(Consumer<String> logSink) {
        this.logSink = logSink;
    }

    public String getMode() {
        return deviceMode;
    }

    public boolean isChannelOn(int channel) {
        return channelOnState[channel - 1];
    }

    public long getPulseCount(int channel) {
        return channelPulseCount[channel - 1];
    }

    /** Биты выходов в порядке каналов, '1'/'0' — для ответа @RPOU. */
    public String outPortBits() {
        StringBuilder sb = new StringBuilder(CHANNEL_COUNT);
        for (int i = 0; i < CHANNEL_COUNT; i++) {
            sb.append(channelOnState[i] ? '1' : '0');
        }
        return sb.toString();
    }

    public List<StateEvent> getChannelEvents(int channel) {
        List<StateEvent> events = channelEvents.get(channel);
        return events == null ? List.of() : List.copyOf(events);
    }

    /** Средняя частота импульсов канала по последним {@link #PULSE_WINDOW} интервалам, Гц. */
    public double frequency(int channel) {
        return calcFrequency(channelPulseTimes.get(channel));
    }

    /** Среднее абсолютное отклонение интервалов от среднего, мс (джиттер). */
    public double jitter(int channel) {
        return calcJitter(channelPulseTimes.get(channel));
    }

    /**
     * Реакция на команду протокола.
     *
     * @return строка ответа, которую нужно отправить в шину, или {@code null},
     *         если на команду отвечать не положено (неизвестная команда,
     *         кривой аргумент, канал вне 1..8)
     */
    public String respond(String command) {
        if (command == null) {
            return null;
        }
        String cmd = command.trim();
        long now = System.currentTimeMillis();
        try {
            if (cmd.startsWith("@WR")) {
                return respondWrite(cmd, now);
            }
            if (cmd.startsWith("@RDMD")) {
                emitLog("Read mode → " + deviceMode);
                return "@RAMD " + deviceMode;
            }
            if (cmd.startsWith("@RI")) {
                String chStr = cmd.substring(3).trim().split("[ ,]+")[0];
                // Входы IN не симулируются: всегда 0.
                return "@RA" + chStr + " 0";
            }
            if (cmd.startsWith("@RO")) {
                String chStr = cmd.substring(3).trim().split("[ ,]+")[0];
                int ch = Integer.parseInt(chStr);
                String val = (ch >= 1 && ch <= CHANNEL_COUNT && channelOnState[ch - 1]) ? "1" : "0";
                return "@RA" + chStr + " " + val;
            }
            if (cmd.startsWith("@RPIN")) {
                emitLog("Read IN port");
                return "@RAIN " + "0".repeat(CHANNEL_COUNT);
            }
            if (cmd.startsWith("@RPOU")) {
                String bits = outPortBits();
                emitLog("Read OUT port: " + bits);
                return "@RAOU " + bits;
            }
            emitLog("Unhandled command: " + cmd);
            return null;
        } catch (Exception ex) {
            emitLog("Command parse error: " + ex.getMessage());
            return null;
        }
    }

    private String respondWrite(String cmd, long now) {
        String rest = cmd.substring(3).trim();
        String[] parts = rest.split("[ ,]+");
        if (parts.length < 2) {
            return null;
        }
        String chStr = parts[0];
        int ch = Integer.parseInt(chStr);
        if (ch < 1 || ch > CHANNEL_COUNT) {
            emitLog("Invalid CH in @WR: " + ch);
            return null;
        }
        int state = Integer.parseInt(parts[1]);
        if (state == 1) {
            long duration = parts.length > 2 ? Long.parseLong(parts[2]) : -1L;
            setChannelOn(ch, now, duration);
        } else if (state == 0) {
            setChannelOff(ch, now);
        }
        return "@WR" + chStr + " OK";
    }

    /** Включение канала; duration &gt; 0 — импульс с автовыключением. */
    public void setChannelOn(int channel, long now, long duration) {
        int idx = channel - 1;
        channelOnState[idx] = true;
        channelPulseCount[idx]++;

        List<Long> times = channelPulseTimes.get(channel);
        if (times != null) {
            times.add(now);
            if (times.size() > PULSE_WINDOW) {
                times.remove(0);
            }
        }
        addEvent(channel, new StateEvent(now, true));

        if (duration > 0) {
            autoOffAtMs[idx] = now + duration;
            emitLog(String.format("CH%02d: ВКЛ на %d мс (импульс #%d)",
                    channel, duration, channelPulseCount[idx]));
        } else {
            autoOffAtMs[idx] = 0;
            emitLog(String.format("CH%02d: ВКЛ постоянно (импульс #%d)",
                    channel, channelPulseCount[idx]));
        }
    }

    /** Выключение канала; повторное выключение выключенного — no-op. */
    public void setChannelOff(int channel, long now) {
        int idx = channel - 1;
        if (!channelOnState[idx]) {
            return;
        }
        channelOnState[idx] = false;
        autoOffAtMs[idx] = 0;
        addEvent(channel, new StateEvent(now, false));
        emitLog(String.format("CH%02d: ВЫКЛ", channel));
    }

    /** Гасит каналы, у которых истёк импульс. Вызывается планировщиком и тестами. */
    public void processAutoOff(long now) {
        for (int idx = 0; idx < CHANNEL_COUNT; idx++) {
            long at = autoOffAtMs[idx];
            if (at > 0 && now >= at) {
                setChannelOff(idx + 1, now);
            }
        }
    }

    private void addEvent(int channel, StateEvent event) {
        List<StateEvent> events = channelEvents.get(channel);
        if (events == null) {
            return;
        }
        events.add(event);
        long cutoff = System.currentTimeMillis() - 3000;
        while (!events.isEmpty() && events.get(0).timestamp < cutoff) {
            events.remove(0);
        }
    }

    private double calcFrequency(List<Long> times) {
        if (times == null || times.size() < 2) {
            return 0;
        }
        double sum = 0;
        for (int i = 1; i < times.size(); i++) {
            sum += times.get(i) - times.get(i - 1);
        }
        double avgMs = sum / (times.size() - 1);
        return avgMs > 0 ? 1000.0 / avgMs : 0;
    }

    private double calcJitter(List<Long> times) {
        if (times == null || times.size() < 3) {
            return 0;
        }
        double sum = 0;
        for (int i = 1; i < times.size(); i++) {
            sum += times.get(i) - times.get(i - 1);
        }
        double avgMs = sum / (times.size() - 1);
        double dev = 0;
        for (int i = 1; i < times.size(); i++) {
            dev += Math.abs((times.get(i) - times.get(i - 1)) - avgMs);
        }
        return dev / (times.size() - 1);
    }

    private void emitLog(String message) {
        Consumer<String> sink = logSink;
        if (sink != null) {
            sink.accept(message);
        }
    }

    public void shutdown() {
        autoOffScheduler.shutdownNow();
    }
}
