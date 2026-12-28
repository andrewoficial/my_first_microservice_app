package org.example.protocols.devices.stu.mcps.control;

import org.example.protocols.devices.stu.mcps.AsyncLogger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

/**
 * Characterization сценария «последовательная подача импульсов» — правила и
 * тексты ошибок перенесены из {@code McpsSequencePulseDialog} как есть.
 * Цикл тестируется с фейковым {@link McpsSequencePulseService.PulseWriter}.
 */
class McpsSequencePulseServiceTest {

    private final AsyncLogger logger = mock(AsyncLogger.class);

    @AfterEach
    void tearDown() {
        // сервисы, созданные в тестах цикла, останавливаются в самих тестах
    }

    // ------------------------------------------------------------------
    // parseChannels
    // ------------------------------------------------------------------

    @Test
    @DisplayName("parseChannels: запятая/точка с запятой/пробел; вне 1..15 отбрасываются")
    void parseChannels() {
        assertEquals(List.of(1, 2, 3), McpsSequencePulseService.parseChannels("1,2,3"));
        assertEquals(List.of(1, 2, 3), McpsSequencePulseService.parseChannels("1; 2 3"));
        assertEquals(List.of(1, 15), McpsSequencePulseService.parseChannels("1, 99, 0, 15, abc"));
        assertEquals(List.of(), McpsSequencePulseService.parseChannels(""));
        assertEquals(List.of(), McpsSequencePulseService.parseChannels(null));
    }

    // ------------------------------------------------------------------
    // validate: правила и тексты
    // ------------------------------------------------------------------

    @Test
    @DisplayName("валидные поля — valid; пустая последовательность — рамка sequence без текста")
    void validInputsGiveNull() {
        McpsSequencePulseService.ValidationResult valid = McpsSequencePulseService.validate(
                "1,2,3", "100", "300", 100, 300, 37, false);
        assertTrue(valid.isValid());
        assertEquals(100, valid.duration());
        assertEquals(300, valid.period());

        McpsSequencePulseService.ValidationResult emptySeq = McpsSequencePulseService.validate(
                "", "100", "300", 100, 300, 37, false);
        assertFalse(emptySeq.isValid());
        assertNull(emptySeq.message());
        assertEquals("sequence", emptySeq.field());
        assertFalse(emptySeq.showDialog());
    }

    @Test
    @DisplayName("рамка duration: вне 1..65535 и нечисловое; рамка period: нечисловое")
    void borderOnlyFailures() {
        assertEquals("duration", McpsSequencePulseService.validate(
                "1", "0", "300", 100, 300, 37, false).field());
        assertEquals("duration", McpsSequencePulseService.validate(
                "1", "65536", "300", 100, 300, 37, false).field());
        assertEquals("duration", McpsSequencePulseService.validate(
                "1", "abc", "300", 100, 300, 37, false).field());
        assertEquals("period", McpsSequencePulseService.validate(
                "1", "100", "abc", 100, 300, 37, false).field());
    }

    @Test
    @DisplayName("период < длительности: текст зависит от того, какое поле меняли")
    void periodLessThanDurationMessages() {
        McpsSequencePulseService.ValidationResult periodChanged = McpsSequencePulseService.validate(
                "1", "100", "50", 100, 300, 37, true);
        assertEquals("Вы задали период 50, а был период 300. "
                + "Период не может быть меньше длительности (100).", periodChanged.message());
        assertTrue(periodChanged.showDialog());
        assertEquals("period", periodChanged.field());

        McpsSequencePulseService.ValidationResult durationChanged = McpsSequencePulseService.validate(
                "1", "400", "300", 100, 300, 37, false);
        assertEquals("Вы задали длительность 400, а была длительность 100. "
                + "Длительность не может быть больше периода (300).", durationChanged.message());
        assertTrue(durationChanged.showDialog());
        assertEquals("duration", durationChanged.field());
    }

    @Test
    @DisplayName("период < 2× мин. интервала (но >= длительности) — отдельный текст ошибки")
    void periodLessThanDoubleMinInterval() {
        // duration 30 < period 70 < 74 (2×37): срабатывает именно правило мин. интервала
        McpsSequencePulseService.ValidationResult result = McpsSequencePulseService.validate(
                "1", "30", "70", 100, 300, 37, true);
        assertEquals("Период не может быть меньше 74 мс (мин. интервал между командами × 2).",
                result.message());
        assertEquals("period", result.field());
        assertTrue(result.showDialog());

        assertTrue(McpsSequencePulseService.validate(
                "1", "30", "74", 100, 300, 37, true).isValid());
    }

    @Test
    @DisplayName("каналы вне 1..15 — рамка sequence без текста диалога")
    void badChannelsBorderOnly() {
        McpsSequencePulseService.ValidationResult result = McpsSequencePulseService.validate(
                "1, 99", "100", "300", 100, 300, 37, false);
        assertEquals("sequence", result.field());
        assertNull(result.message());
    }

    // ------------------------------------------------------------------
    // Цикл последовательности
    // ------------------------------------------------------------------

    private static final class RecordingWriter implements McpsSequencePulseService.PulseWriter {
        final List<Integer> pulses = new CopyOnWriteArrayList<>();
        final List<Integer> timeouts = new CopyOnWriteArrayList<>();
        volatile boolean ack = true;

        @Override
        public boolean writePulse(int channel, int durationMs, int ackTimeoutMs) {
            pulses.add(channel);
            timeouts.add(ackTimeoutMs);
            return ack;
        }
    }

    @Test
    @DisplayName("цикл без repeat: один проход по каналам, затем автостоп (уведомление false)")
    void singleCycleWritesAllChannelsAndStops() throws Exception {
        RecordingWriter writer = new RecordingWriter();
        McpsSequencePulseService service = new McpsSequencePulseService(writer, logger);

        CountDownLatch stopped = new CountDownLatch(1);
        service.setOnSequenceStateChange(running -> {
            if (!running) {
                stopped.countDown();
            }
        });

        assertTrue(service.start(List.of(1, 2, 3), 10, 60, false));
        assertTrue(service.isRunning());
        assertTrue(stopped.await(3, TimeUnit.SECONDS), "цикл должен завершиться сам");
        assertFalse(service.isRunning());

        Thread.sleep(50);
        assertEquals(List.of(1, 2, 3), writer.pulses);
        service.shutdown();
    }

    @Test
    @DisplayName("ackTimeout = max(1000, период)")
    void ackTimeoutIsMaxOf1000AndPeriod() throws Exception {
        RecordingWriter writer = new RecordingWriter();
        McpsSequencePulseService service = new McpsSequencePulseService(writer, logger);
        assertTrue(service.start(List.of(1), 5, 40, false));
        Thread.sleep(100);
        service.stop();
        assertEquals(1000, (int) writer.timeouts.get(0));
        service.shutdown();
    }

    @Test
    @DisplayName("repeat=true: цикл идёт до stop(); все каналы вызываются")
    void repeatUntilStop() throws Exception {
        RecordingWriter writer = new RecordingWriter();
        McpsSequencePulseService service = new McpsSequencePulseService(writer, logger);

        assertTrue(service.start(List.of(1, 2), 5, 40, true));
        assertTrue(service.isRunning());
        Thread.sleep(300); // несколько проходов
        service.stop();

        assertFalse(service.isRunning());
        assertTrue(writer.pulses.contains(1));
        assertTrue(writer.pulses.contains(2));
        service.shutdown();
    }

    @Test
    @DisplayName("не подтверждённый writer не ломает цикл (warn и переход к следующему)")
    void unackedWriterContinues() throws Exception {
        RecordingWriter writer = new RecordingWriter();
        writer.ack = false;
        McpsSequencePulseService service = new McpsSequencePulseService(writer, logger);

        assertTrue(service.start(List.of(1, 2), 5, 40, false));
        Thread.sleep(200);
        service.stop();

        assertTrue(writer.pulses.contains(1) && writer.pulses.contains(2));
        service.shutdown();
    }

    @Test
    @DisplayName("start: пустой список каналов и период меньше 2× мин. интервала не запускаются")
    void startGuards() {
        RecordingWriter writer = new RecordingWriter();
        McpsSequencePulseService service = new McpsSequencePulseService(writer, logger);
        service.setMinCommandIntervalMs(37);

        assertFalse(service.start(List.of(), 10, 60, true));
        assertFalse(service.start(List.of(1), 10, 60, true), "60 < 37×2");

        service.shutdown();
    }
}
