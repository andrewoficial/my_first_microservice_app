package org.example.services;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;

import org.example.services.loggers.DeviceLogger;
import org.example.services.loggers.PoolLogger;
import org.example.services.pooling.answers.AnswerStorage;
import org.example.services.pooling.behavior.sync.AnswerSaverSync;
import org.example.services.properties.MyProperties;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * Тесты асинхронной записи AnswerSaverSync (Фаза 3): doLog кладёт задачу в очередь,
 * отдельный поток-писатель батчит и пишет не чаще раза в 100 мс; shutdown дописывает
 * остаток. Настоящих файлов нет — логеры мокаются.
 */
public class AnswerSaverSyncAsyncLogTest {
    private static final int N_10 = 10;
    private static final int N_1_200 = 1_200;
    private static final int N_300 = 300;
    private static final int N_5 = 5;
    private static final int N_500 = 500;
    private static final int N_90 = 90;
    private static final int N_950_000 = 950_000;

    private MyProperties properties;
    private AnswerStorage storage;
    private AnswerSaverSync sync;
    private PoolLogger poolLogger;
    private DeviceLogger devLogger;

    @BeforeEach
    public void setUp() {
        properties = mock(MyProperties.class);
        storage = mock(AnswerStorage.class);
        lenient().when(properties.getSyncSavingAnswerWindowMS()).thenReturn(N_950_000);
        lenient().when(properties.getSyncSavingAnswerTimerLimitMS()).thenReturn(N_1_200);
        poolLogger = mock(PoolLogger.class);
        devLogger = mock(DeviceLogger.class);
        sync = new AnswerSaverSync(properties, storage);
    }

    @AfterEach
    public void tearDown() {
        sync.shutdownLogWriter();
    }

    private org.example.services.DeviceAnswer acceptedAnswer(LocalDateTime time, int clientId) {
        org.example.services.DeviceAnswer a =
                new org.example.services.DeviceAnswer(time, "cmd", clientId);
        a.setAnswerReceivedTime(time);
        a.setAnswerReceivedString("resp");
        return a;
    }

    private void doLog(org.example.services.DeviceAnswer a) {
        sync.doLog(a, 1, poolLogger, devLogger);
    }

    // ------------------------------------------------------------------

    @Test
    @DisplayName("doLog: принятый ответ уходит в PoolLogger асинхронно (в течение 2 с)")
    public void acceptedAnswerWrittenAsynchronously() {
        var a = acceptedAnswer(LocalDateTime.now(), 1);
        doLog(a);

        await().atMost(2, TimeUnit.SECONDS)
                .untilAsserted(() -> verify(poolLogger).writeLine(a));
    }

    @Test
    @DisplayName("doLog: отклонённый ответ не пишется вовсе")
    public void rejectedAnswerNeverWritten() {
        var accepted = acceptedAnswer(LocalDateTime.now(), 1);
        // Ответ ПОТОКА 2 на 10 секунд позже потока 1 — отклоняется (лимит 1200 мс)
        var rejected = acceptedAnswer(LocalDateTime.now().plusSeconds(N_10), 2);
        sync.doLog(accepted, 1, poolLogger, devLogger);
        sync.doLog(rejected, 2, poolLogger, devLogger);

        await().atMost(2, TimeUnit.SECONDS).untilAsserted(() ->
                verify(poolLogger).writeLine(accepted));

        verify(poolLogger, after(N_500).never()).writeLine(rejected);
        verify(devLogger, after(N_500).never()).writeLine(rejected);
    }

    @Test
    @DisplayName("doLog: пишутся оба логера; devLogger null — только PoolLogger")
    public void bothLoggersWritten() {
        var a = acceptedAnswer(LocalDateTime.now(), 1);
        doLog(a);
        await().atMost(2, TimeUnit.SECONDS).untilAsserted(() -> {
            verify(poolLogger).writeLine(a);
            verify(devLogger).writeLine(a);
        });

        var b = acceptedAnswer(LocalDateTime.now().plusSeconds(1), 1);
        sync.doLog(b, 1, poolLogger, null);
        await().atMost(2, TimeUnit.SECONDS).untilAsserted(() -> verify(poolLogger).writeLine(b));
        verify(devLogger, after(N_300).times(1)).writeLine(any());
    }

    @Test
    @DisplayName("Троттлинг: между партиями записи проходит не меньше 100 мс")
    public void writesThrottled() {
        List<Long> writeTimestamps = new CopyOnWriteArrayList<>();
        org.mockito.Mockito.doAnswer(inv -> {
            writeTimestamps.add(System.nanoTime());
            return null;
        }).when(poolLogger).writeLine(any());

        doLog(acceptedAnswer(LocalDateTime.now(), 1));
        await().atMost(2, TimeUnit.SECONDS)
                .until(() -> !writeTimestamps.isEmpty());

        doLog(acceptedAnswer(LocalDateTime.now().plusSeconds(1), 1));
        await().atMost(2, TimeUnit.SECONDS).until(() -> writeTimestamps.size() >= 2);

        long gapMs = TimeUnit.NANOSECONDS.toMillis(writeTimestamps.get(1) - writeTimestamps.get(0));
        assertTrue(gapMs >= N_90, "пауза между записями " + gapMs + " мс, ожидалось >= 90");
    }

    @Test
    @DisplayName("Писатель переживает исключение логера: следующий ответ всё равно пишется")
    public void writerSurvivesLoggerException() {
        org.mockito.Mockito.doThrow(new RuntimeException("disk on fire"))
                .doNothing()
                .when(poolLogger).writeLine(any());

        doLog(acceptedAnswer(LocalDateTime.now(), 1));
        await().atMost(2, TimeUnit.SECONDS).untilAsserted(() ->
                verify(poolLogger, atLeast(1)).writeLine(any()));

        var second = acceptedAnswer(LocalDateTime.now().plusSeconds(1), 1);
        doLog(second);
        await().atMost(2, TimeUnit.SECONDS).untilAsserted(() -> verify(poolLogger).writeLine(second));
    }

    @Test
    @DisplayName("shutdownLogWriter дописывает остаток очереди синхронно")
    public void shutdownFlushesQueue() {
        var a = acceptedAnswer(LocalDateTime.now(), 1);
        doLog(a);

        sync.shutdownLogWriter();

        verify(poolLogger, times(1)).writeLine(a);
        // Повторный shutdown безопасен
        assertDoesNotThrow(() -> sync.shutdownLogWriter());
    }

    @Test
    @DisplayName("Батчинг: несколько ответов подряд пишутся одной партией (все доходят)")
    public void batchWrites() {
        for (int i = 0; i < N_5; i++) {
            doLog(acceptedAnswer(LocalDateTime.now(), 1));
        }

        await().atMost(2, TimeUnit.SECONDS).untilAsserted(() ->
                verify(poolLogger, times(N_5)).writeLine(any()));

        ArgumentCaptor<org.example.services.DeviceAnswer> captor =
                ArgumentCaptor.forClass(org.example.services.DeviceAnswer.class);
        verify(poolLogger, times(N_5)).writeLine(captor.capture());
        assertEquals(N_5, captor.getAllValues().size());
    }
}
