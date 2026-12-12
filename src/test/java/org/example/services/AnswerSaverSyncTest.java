package org.example.services;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.time.LocalDateTime;

import org.example.services.pooling.answers.AnswerStorage;
import org.example.services.pooling.behavior.sync.AnswerSaverSync;
import org.example.services.properties.MyProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Тесты AnswerSaverSync — механизма синхронизации сохранения ответов от нескольких
 * опросных потоков. Ответ отклоняется, если его время получения расходится с другими
 * потоками больше чем на MAX_ALLOWED_DIFFERENCE.
 *
 * Окно синхронизации (SYNC_WINDOW) периодически сбрасывает историю сравнения.
 */
public class AnswerSaverSyncTest {
    private static final int N_1_200 = 1_200;
    private static final int N_3 = 3;
    private static final int N_5 = 5;
    private static final int N_950_000 = 950_000;

    private static final LocalDateTime T0 = LocalDateTime.of(2026, 1, 1, 12, 0, 0);
    private static final LocalDateTime T10 = T0.plusSeconds(10);

    private MyProperties properties;
    private AnswerStorage storage;
    private AnswerSaverSync sync;

    @BeforeEach
    public void setUp() {
        properties = mock(MyProperties.class);
        storage = mock(AnswerStorage.class);
        lenient().when(properties.getSyncSavingAnswerWindowMS()).thenReturn(N_950_000);
        lenient().when(properties.getSyncSavingAnswerTimerLimitMS()).thenReturn(N_1_200);
        sync = new AnswerSaverSync(properties, storage);
    }

    private DeviceAnswer answerAt(LocalDateTime time, int clientId) {
        DeviceAnswer a = new DeviceAnswer(time, "cmd", clientId);
        a.setAnswerReceivedTime(time);
        a.setAnswerReceivedString("resp");
        return a;
    }

    @Test
    @DisplayName("shouldSaveAnswer: первый ответ потока всегда принимается")
    public void firstAnswerAccepted() {
        assertTrue(sync.shouldSaveAnswer(answerAt(T0, 1), 1));
    }

    @Test
    @DisplayName("shouldSaveAnswer: повторные ответы того же потока сравниваются сами с собой — принимаются")
    public void sameThreadRepeatedAccepted() {
        assertTrue(sync.shouldSaveAnswer(answerAt(T0, 1), 1));
        assertTrue(sync.shouldSaveAnswer(answerAt(T10, 1), 1));
        assertTrue(sync.shouldSaveAnswer(answerAt(T10, 1), 1));
    }

    @Test
    @DisplayName("shouldSaveAnswer: два потока с близким временем — оба принимаются")
    public void twoThreadsCloseTimesAccepted() {
        assertTrue(sync.shouldSaveAnswer(answerAt(T0, 1), 1));
        assertTrue(sync.shouldSaveAnswer(answerAt(T0, 2), 2));
    }

    @Test
    @DisplayName("shouldSaveAnswer: поток с временем дальше лимита отклоняется, и пока расходится — отклоняется снова")
    public void farThreadRejectedPersistently() {
        assertTrue(sync.shouldSaveAnswer(answerAt(T0, 1), 1));

        // Разница 10 секунд = 10 000 мс > 1200 мс лимита
        assertFalse(sync.shouldSaveAnswer(answerAt(T10, 2), 2));
        // Игнорированный поток продолжает отклоняться, пока не сравняется
        assertFalse(sync.shouldSaveAnswer(answerAt(T10, 2), 2));
        // Выравнялся — снова принимается
        assertTrue(sync.shouldSaveAnswer(answerAt(T0, 2), 2));
    }

    @Test
    @DisplayName("shouldSaveAnswer: окно синхронизации 0 мс — история сбрасывается перед каждым ответом")
    public void zeroWindowResetsHistory() throws InterruptedException {
        lenient().when(properties.getSyncSavingAnswerWindowMS()).thenReturn(0);
        AnswerSaverSync resetting = new AnswerSaverSync(properties, storage);

        // Класс читает System.currentTimeMillis() напрямую (часы не инъектируются),
        // поэтому между вызовами должно реально пройти > 0 мс, иначе сброс окна не сработает
        Thread.sleep(N_5);
        assertTrue(resetting.shouldSaveAnswer(answerAt(T10, 1), 1));

        Thread.sleep(N_5);
        // Обычно T0 vs T10 — отказ, но окно сбросилось: thread 1 уже не в истории
        assertTrue(resetting.shouldSaveAnswer(answerAt(T0, 2), 2));
    }

    @Test
    @DisplayName("addAnswer: принятый ответ делегируется в AnswerStorage")
    public void addAnswerDelegatesAccepted() {
        DeviceAnswer a = answerAt(T0, 1);
        sync.addAnswer(a, 1);
        verify(storage).addAnswer(a);
    }

    @Test
    @DisplayName("addAnswer: отклонённый ответ в AnswerStorage не попадает")
    public void addAnswerSkipsRejected() {
        sync.addAnswer(answerAt(T0, 1), 1);
        sync.addAnswer(answerAt(T10, 2), 2); // далеко — отклонён
        sync.addAnswer(answerAt(T10, 2), N_3); // тоже далеко от thread 1

        verify(storage, times(1)).addAnswer(any(DeviceAnswer.class));
    }

    @Test
    @DisplayName("addAnswer: после выравнивания времени отклонённый поток снова сохраняется")
    public void addAnswerAcceptsAlignedThread() {
        sync.addAnswer(answerAt(T0, 1), 1);
        sync.addAnswer(answerAt(T10, 2), 2);
        sync.addAnswer(answerAt(T0, 2), 2); // выровнялся

        verify(storage, times(2)).addAnswer(any(DeviceAnswer.class));
    }
}
