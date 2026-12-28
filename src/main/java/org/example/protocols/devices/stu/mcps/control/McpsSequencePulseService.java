package org.example.protocols.devices.stu.mcps.control;

import org.example.protocols.devices.stu.mcps.AsyncLogger;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledExecutorService;
import java.util.function.Consumer;

/**
 * Сценарий «последовательная подача импульсов»: на каждый канал списка
 * отправляется запись и ожидается ответ прибора (OK), между импульсами
 * выдерживается период. Цикл повторяется, если включён repeat.
 *
 * <p>Логика перенесена из диалога {@code McpsSequencePulseDialog} как есть
 * (characterization): правила валидации, тексты ошибок, ackTimeout =
 * max(1000, period), остаток периода — пауза, остановка по смене генерации.</p>
 *
 * <p>UI-free: запись импульса клиент передаёт через {@link PulseWriter}
 * (в Swing-диалоге это {@code service::writeOutputSync}); сервис не знает
 * ни про Swing, ни про COM.</p>
 */
public final class McpsSequencePulseService {

    /** Записать импульс: канал, длительность мс, таймаут ожидания OK. true — прибор подтвердил. */
    public interface PulseWriter {
        boolean writePulse(int channel, int durationMs, int ackTimeoutMs);
    }

    /** Результат валидации: текст ошибки (или null), поле с ошибкой, разобранные числа. */
    public record ValidationResult(String message, String field, boolean showDialog,
                                   int duration, int period) {
        public boolean isValid() {
            return message == null && field == null;
        }
    }

    private static final int MIN_CHANNEL = 1;
    private static final int MAX_CHANNEL = 15;
    private static final int MIN_DURATION = 1;
    private static final int MAX_DURATION = 65535;

    private final PulseWriter writer;
    private final AsyncLogger logger;
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();
    private Future<?> cycleFuture;

    private volatile boolean running = false;
    private int sequenceGen = 0;
    private Consumer<Boolean> onSequenceStateChange;

    private volatile int minIntervalGuardMs = 0;

    public McpsSequencePulseService(PulseWriter writer, AsyncLogger logger) {
        this.writer = writer;
        this.logger = logger;
    }

    public void setOnSequenceStateChange(Consumer<Boolean> callback) {
        this.onSequenceStateChange = callback;
    }

    /** Граница из валидатора: период не может быть меньше 2× мин. интервала. */
    public void setMinCommandIntervalMs(int ms) {
        this.minIntervalGuardMs = Math.max(0, ms);
    }

    public boolean isRunning() {
        return running;
    }

    // ------------------------------------------------------------------
    // Парсинг и валидация (правила и тексты — characterization диалога)
    // ------------------------------------------------------------------

    /** Разбор строки каналов: разделители запятая/точка с запятой/пробел; каналы вне 1..15 отбрасываются. */
    public static List<Integer> parseChannels(String text) {
        List<Integer> channels = new ArrayList<>();
        if (text == null || text.isBlank()) {
            return channels;
        }
        for (String part : text.trim().split("[,;\\s]+")) {
            try {
                int ch = Integer.parseInt(part.trim());
                if (ch >= MIN_CHANNEL && ch <= MAX_CHANNEL) {
                    channels.add(ch);
                }
            } catch (NumberFormatException ignored) {
            }
        }
        return channels;
    }

    /**
     * Валидация полей диалога.
     *
     * @param lastDuration последняя подтверждённая длительность
     * @param lastPeriod   последний подтверждённый период
     * @param periodChanged true — пользователь менял поле периода
     * @return результат: поле с ошибкой (sequence/duration/period), текст для
     *         диалога (не для всех ошибок показывается), разобранные числа
     */
    public static ValidationResult validate(String sequenceText, String durationText,
                                            String periodText, int lastDuration, int lastPeriod,
                                            int minCommandIntervalMs, boolean periodChanged) {
        if (sequenceText == null || sequenceText.trim().isEmpty()) {
            return new ValidationResult(null, "sequence", false, 0, 0);
        }
        for (String part : sequenceText.trim().split("[,;\\s]+")) {
            try {
                int ch = Integer.parseInt(part.trim());
                if (ch < MIN_CHANNEL || ch > MAX_CHANNEL) {
                    return new ValidationResult(null, "sequence", false, 0, 0);
                }
            } catch (NumberFormatException e) {
                return new ValidationResult(null, "sequence", false, 0, 0);
            }
        }

        int dur;
        try {
            dur = Integer.parseInt(durationText == null ? "" : durationText.trim());
        } catch (NumberFormatException e) {
            return new ValidationResult(null, "duration", false, 0, 0);
        }
        if (dur < MIN_DURATION || dur > MAX_DURATION) {
            return new ValidationResult(null, "duration", false, 0, 0);
        }

        int per;
        try {
            per = Integer.parseInt(periodText == null ? "" : periodText.trim());
        } catch (NumberFormatException e) {
            return new ValidationResult(null, "period", false, 0, 0);
        }

        if (per < dur) {
            String message = periodChanged
                    ? "Вы задали период " + per + ", а был период " + lastPeriod
                      + ". Период не может быть меньше длительности (" + dur + ")."
                    : "Вы задали длительность " + dur + ", а была длительность " + lastDuration
                      + ". Длительность не может быть больше периода (" + per + ").";
            String field = periodChanged ? "period" : "duration";
            return new ValidationResult(message, field, true, dur, per);
        }
        if (per < minCommandIntervalMs * 2) {
            return new ValidationResult(
                    "Период не может быть меньше " + (minCommandIntervalMs * 2)
                            + " мс (мин. интервал между командами × 2).",
                    "period", true, dur, per);
        }
        return new ValidationResult(null, null, false, dur, per);
    }

    // ------------------------------------------------------------------
    // Цикл последовательности
    // ------------------------------------------------------------------

    /**
     * Запускает цикл по каналам.
     *
     * @param channels непустой список каналов (см. {@link #parseChannels})
     * @return false, если запуск не состоялся (период меньше 2× мин. интервала)
     */
    public boolean start(List<Integer> channels, int duration, int period, boolean repeat) {
        if (channels == null || channels.isEmpty()) {
            return false;
        }
        if (period < duration || period < minIntervalGuardMs * 2) {
            return false;
        }
        if (cycleFuture != null) {
            cycleFuture.cancel(true);
            cycleFuture = null;
        }
        sequenceGen++;
        int gen = sequenceGen;
        running = true;
        notifyState(true);
        logger.info("Запущена последовательность: " + channels + " | " + duration + "мс / " + period + "мс");
        cycleFuture = scheduler.submit(() -> runSequenceLoop(gen, channels, duration, period, repeat));
        return true;
    }

    public void stop() {
        running = false;
        if (cycleFuture != null) {
            cycleFuture.cancel(true);
            cycleFuture = null;
        }
        notifyState(false);
        logger.info("Последовательность остановлена");
    }

    /**
     * Цикл: на каждый канал — запись и ожидание OK (ackTimeout = max(1000, period)),
     * между импульсами — остаток периода. Повтор по флагу.
     */
    private void runSequenceLoop(int gen, List<Integer> channels, int duration, int period,
                                 boolean repeat) {
        try {
            do {
                for (int channel : channels) {
                    if (!running || gen != sequenceGen) return;

                    long slotStart = System.currentTimeMillis();
                    int ackTimeout = Math.max(1000, period);
                    boolean acked = writer.writePulse(channel, duration, ackTimeout);
                    if (!acked) {
                        logger.warn("Канал " + channel + ": не получен ответ на команду записи (таймаут)");
                    }

                    long wait = period - (System.currentTimeMillis() - slotStart);
                    if (wait > 0) {
                        Thread.sleep(wait);
                    }
                }
            } while (running && gen == sequenceGen && repeat);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            if (running && gen == sequenceGen) {
                running = false;
                notifyState(false);
            }
        }
    }

    private void notifyState(boolean runningNow) {
        Consumer<Boolean> callback = onSequenceStateChange;
        if (callback != null) {
            callback.accept(runningNow);
        }
    }

    public void shutdown() {
        stop();
        scheduler.shutdownNow();
    }
}
