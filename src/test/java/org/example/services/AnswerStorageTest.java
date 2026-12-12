package org.example.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.example.services.pooling.answers.AnswerStorage;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Тесты AnswerStorage — хранилища ответов устройств.
 *
 * Покрывает: валидацию addAnswer, трекинг стабильности команд (CommandBuffer),
 * инкрементальный протокол getAnswersQueForTab (позиция + queueOffset),
 * очистку при переполнении (MAX_ANSWERS_PER_TAB), работу со списком клиентов,
 * взаимодействие с GraphDataRepository и конкурентную запись.
 */
public class AnswerStorageTest {
    private static final int N_10 = 10;
    private static final int N_100 = 100;
    private static final int N_12345 = 12345;
    private static final int N_250 = 250;
    private static final int N_3 = 3;
    private static final int N_30 = 30;
    private static final int N_4 = 4;
    private static final int N_42 = 42;
    private static final int N_5 = 5;
    private static final int N_500 = 500;
    private static final int N_7 = 7;
    private static final int N_777_000 = 777_000;
    private static final int N_8 = 8;
    private static final int N_99 = 99;
    private static final int N_999 = 999;
    private static final int N_neg5 = -5;

    private static final int MAX_ANSWERS_PER_TAB = 20_000;

    private AnswerStorage newStorage() {
        return new AnswerStorage(new GraphDataRepository());
    }

    /** Валидный ответ: обе метки времени выставлены, строка ответа непустая. */
    private DeviceAnswer answer(int clientId, String command, String response) {
        LocalDateTime now = LocalDateTime.now();
        DeviceAnswer a = new DeviceAnswer(now, command, clientId);
        a.setAnswerReceivedTime(now);
        a.setAnswerReceivedString(response);
        return a;
    }

    // ------------------------------------------------------------------
    // 1. Валидация addAnswer
    // ------------------------------------------------------------------

    @Test
    @DisplayName("addAnswer: null-ответ отклоняется без создания очереди")
    public void addNullAnswerRejected() {
        AnswerStorage storage = newStorage();
        storage.addAnswer(null);
        assertEquals(0, storage.getAnswersQueueForClient(1));
        assertTrue(storage.getListOfTabsInStorage().isEmpty());
    }

    @Test
    @DisplayName("addAnswer: отклоняется если clientId null или < 0")
    public void addAnswerInvalidClientIdRejected() {
        AnswerStorage storage = newStorage();
        DeviceAnswer nullId = answer(1, "cmd", "resp");
        nullId.setClientId(null);
        storage.addAnswer(nullId);

        storage.addAnswer(answer(N_neg5, "cmd", "resp"));

        assertEquals(0, storage.getAnswersQueueForClient(1));
        assertEquals(0, storage.getAnswersQueueForClient(N_neg5));
        assertTrue(storage.getListOfTabsInStorage().isEmpty());
    }

    @Test
    @DisplayName("addAnswer: отклоняется если не указано время отправки/получения")
    public void addAnswerMissingTimesRejected() {
        AnswerStorage storage = newStorage();

        DeviceAnswer noSendTime = new DeviceAnswer(null, "cmd", 1);
        noSendTime.setAnswerReceivedTime(LocalDateTime.now());
        noSendTime.setAnswerReceivedString("resp");
        storage.addAnswer(noSendTime);

        DeviceAnswer noRecvTime = answer(1, "cmd", "resp");
        noRecvTime.setAnswerReceivedTime(null);
        storage.addAnswer(noRecvTime);

        assertEquals(0, storage.getAnswersQueueForClient(1));
    }

    @Test
    @DisplayName("addAnswer: отклоняется если строка ответа null или пустая")
    public void addAnswerEmptyResponseRejected() {
        AnswerStorage storage = newStorage();

        DeviceAnswer nullString = answer(1, "cmd", "resp");
        nullString.setAnswerReceivedString(null);
        storage.addAnswer(nullString);

        DeviceAnswer emptyString = answer(1, "cmd", "");
        storage.addAnswer(emptyString);

        assertEquals(0, storage.getAnswersQueueForClient(1));
    }

    @Test
    @DisplayName("addAnswer: валидный ответ сохраняется и доступен")
    public void addValidAnswerStored() {
        AnswerStorage storage = newStorage();
        storage.addAnswer(answer(1, "cmd", "resp"));
        assertEquals(1, storage.getAnswersQueueForClient(1));
        assertTrue(storage.getListOfTabsInStorage().contains(1));
        assertNotNull(storage.getLastAnswerForTab(1));
    }

    @Test
    @DisplayName("addAnswer: команда null — ответ сохраняется, но стабильность и график не трогаются")
    public void addAnswerWithNullCommandStillStored() {
        AnswerStorage storage = newStorage();
        storage.addAnswer(answer(1, null, "resp"));
        assertEquals(1, storage.getAnswersQueueForClient(1));
        assertFalse(storage.isCommandStable(1));
        assertNull(storage.getStableCommand(1));
    }

    // ------------------------------------------------------------------
    // 2. Стабильность команд (CommandBuffer, порог 3)
    // ------------------------------------------------------------------

    @Test
    @DisplayName("Стабильность: первая команда сразу стабилизируется")
    public void firstCommandStabilizes() {
        AnswerStorage storage = newStorage();
        storage.addAnswer(answer(1, "getData", "resp"));
        assertTrue(storage.isCommandStable(1));
        assertEquals("getData", storage.getStableCommand(1));
    }

    @Test
    @DisplayName("Стабильность: три одинаковые команды подряд — стабильно")
    public void threeSameCommandsStable() {
        AnswerStorage storage = newStorage();
        storage.addAnswer(answer(1, "cmd1", "r1"));
        storage.addAnswer(answer(1, "cmd1", "r2"));
        storage.addAnswer(answer(1, "cmd1", "r3"));
        assertEquals("cmd1", storage.getStableCommand(1));
    }

    @Test
    @DisplayName("Стабильность: чередование команд — никогда не стабильно")
    public void alternatingCommandsNeverStable() {
        AnswerStorage storage = newStorage();
        storage.addAnswer(answer(1, "A", "r"));
        storage.addAnswer(answer(1, "B", "r"));
        storage.addAnswer(answer(1, "A", "r"));
        storage.addAnswer(answer(1, "B", "r"));
        storage.addAnswer(answer(1, "A", "r"));
        assertFalse(storage.isCommandStable(1));
        assertNull(storage.getStableCommand(1));
    }

    @Test
    @DisplayName("Стабильность: буфер держит последние 3 — A A A B не стабильно, A A A B B B стабильно на B")
    public void bufferKeepsLastThreeCommands() {
        AnswerStorage storage = newStorage();
        storage.addAnswer(answer(1, "A", "r"));
        storage.addAnswer(answer(1, "A", "r"));
        storage.addAnswer(answer(1, "A", "r"));
        assertTrue(storage.isCommandStable(1));

        // Буфер [A, A, B] — стабильность потеряна
        storage.addAnswer(answer(1, "B", "r"));
        assertFalse(storage.isCommandStable(1));
        assertNull(storage.getStableCommand(1));

        // Буфер наполняется B — стабильность возвращается уже на B
        storage.addAnswer(answer(1, "B", "r"));
        assertFalse(storage.isCommandStable(1));
        storage.addAnswer(answer(1, "B", "r"));
        assertTrue(storage.isCommandStable(1));
        assertEquals("B", storage.getStableCommand(1));
    }

    @Test
    @DisplayName("Стабильность: команда обрезается по trim()")
    public void commandIsTrimmed() {
        AnswerStorage storage = newStorage();
        storage.addAnswer(answer(1, "  cmd  ", "r"));
        assertEquals("cmd", storage.getStableCommand(1));
    }

    @Test
    @DisplayName("Стабильность: пустая команда не сбивает стабильность")
    public void emptyCommandDoesNotBreakStability() {
        AnswerStorage storage = newStorage();
        storage.addAnswer(answer(1, "A", "r"));
        storage.addAnswer(answer(1, "   ", "r")); // после trim — пустая, не пишется в буфер
        storage.addAnswer(answer(1, "A", "r"));
        assertTrue(storage.isCommandStable(1));
        assertEquals("A", storage.getStableCommand(1));
    }

    @Test
    @DisplayName("Стабильность: разные вкладки не влияют друг на друга")
    public void stabilityIsolatedPerTab() {
        AnswerStorage storage = newStorage();
        storage.addAnswer(answer(1, "A", "r"));
        storage.addAnswer(answer(2, "B", "r"));
        assertEquals("A", storage.getStableCommand(1));
        assertEquals("B", storage.getStableCommand(2));
    }

    @Test
    @DisplayName("Стабильность: неизвестная вкладка — not stable, null")
    public void unknownTabStability() {
        AnswerStorage storage = newStorage();
        assertFalse(storage.isCommandStable(N_42));
        assertNull(storage.getStableCommand(N_42));
    }

    // ------------------------------------------------------------------
    // 3. Инкрементальный протокол getAnswersQueForTab
    // ------------------------------------------------------------------

    @Test
    @DisplayName("getAnswersQueForTab: первый вызов возвращает всё, позиция = размер очереди")
    public void incrementalFirstCall() {
        AnswerStorage storage = newStorage();
        storage.addAnswer(answer(1, "c1", "r1"));
        storage.addAnswer(answer(1, "c1", "r2"));
        storage.addAnswer(answer(1, "c1", "r3"));

        TabAnswerPart part = storage.getAnswersQueForTab(0, 1, false);
        assertEquals(N_3, part.getPosition());
        assertEquals(N_3, part.getAnswerPart().split("\n").length);
    }

    @Test
    @DisplayName("getAnswersQueForTab: повторный вызов возвращает только новое")
    public void incrementalSubsequentCallReturnsOnlyNew() {
        AnswerStorage storage = newStorage();
        storage.addAnswer(answer(1, "c", "r1"));
        storage.addAnswer(answer(1, "c", "r2"));

        TabAnswerPart first = storage.getAnswersQueForTab(0, 1, false);
        assertEquals(2, first.getPosition());

        storage.addAnswer(answer(1, "c", "r3"));
        TabAnswerPart second = storage.getAnswersQueForTab(first.getPosition(), 1, false);
        // позиция = queueOffset + текущий размер очереди = 0+3
        assertEquals(N_3, second.getPosition());
        assertEquals(1, second.getAnswerPart().split("\n").length);
        assertTrue(second.getAnswerPart().contains("r3"));
    }

    @Test
    @DisplayName("getAnswersQueForTab: нечего нового — пустая строка, позиция не меняется")
    public void incrementalNothingNew() {
        AnswerStorage storage = newStorage();
        storage.addAnswer(answer(1, "c", "r1"));
        TabAnswerPart first = storage.getAnswersQueForTab(0, 1, false);
        TabAnswerPart second = storage.getAnswersQueForTab(first.getPosition(), 1, false);
        assertEquals("", second.getAnswerPart());
        assertEquals(first.getPosition(), second.getPosition());
    }

    @Test
    @DisplayName("getAnswersQueForTab: устаревшая позиция (за offset) обрезается — без дублей")
    public void incrementalStalePositionClamped() {
        AnswerStorage storage = newStorage();
        storage.addAnswer(answer(1, "c", "r1"));
        storage.addAnswer(answer(1, "c", "r2"));
        // Никакой очистки не было, offset = 0: позиция больше очереди вернёт пусто,
        // а возвращённая позиция = фактический размер
        TabAnswerPart part = storage.getAnswersQueForTab(N_100, 1, false);
        assertEquals("", part.getAnswerPart());
        assertEquals(2, part.getPosition());
    }

    @Test
    @DisplayName("getAnswersQueForTab: showCommands добавляет строку команды")
    public void incrementalShowCommands() {
        AnswerStorage storage = newStorage();
        storage.addAnswer(answer(1, "getTemp", "25.5"));

        TabAnswerPart withCmd = storage.getAnswersQueForTab(0, 1, true);
        assertTrue(withCmd.getAnswerPart().contains("getTemp"));
        assertTrue(withCmd.getAnswerPart().contains("25.5"));
        assertEquals(2, withCmd.getAnswerPart().split("\n").length);

        TabAnswerPart noCmd = storage.getAnswersQueForTab(0, 1, false);
        assertFalse(noCmd.getAnswerPart().contains("getTemp"));
        assertTrue(noCmd.getAnswerPart().contains("25.5"));
        assertEquals(1, noCmd.getAnswerPart().split("\n").length);
    }

    @Test
    @DisplayName("getAnswersQueForTab: неизвестный клиент — пусто, позиция 0")
    public void incrementalUnknownClient() {
        AnswerStorage storage = newStorage();
        TabAnswerPart part = storage.getAnswersQueForTab(0, N_999, false);
        assertEquals("", part.getAnswerPart());
        assertEquals(0, part.getPosition());
    }

    // ------------------------------------------------------------------
    // 4. Очистка при переполнении (MAX_ANSWERS_PER_TAB = 20 000)
    // ------------------------------------------------------------------

    @Test
    @DisplayName("Переполнение: очередь держит максимум, queueOffset растёт, позиция корректируется")
    public void overflowCleanupTrimsQueueAndAdvancesOffset() {
        AnswerStorage storage = newStorage();
        int clientId = N_777_000;
        for (int i = 0; i <= MAX_ANSWERS_PER_TAB; i++) { // 20 001 ответ
            storage.addAnswer(answer(clientId, "cmd", "resp" + i));
        }

        assertEquals(MAX_ANSWERS_PER_TAB, storage.getAnswersQueueForClient(clientId));
        assertEquals(1, storage.getQueueOffset(clientId));
        assertEquals(1, storage.getQueueOffsetForClient(clientId));

        // Позиция 0 устарела (самый старый ответ удалён) — возврат начинается со следующего
        TabAnswerPart part = storage.getAnswersQueForTab(0, clientId, false);
        assertEquals(MAX_ANSWERS_PER_TAB + 1, part.getPosition());
        assertEquals(MAX_ANSWERS_PER_TAB, part.getAnswerPart().split("\n").length);
        assertTrue(part.getAnswerPart().contains("resp1"));       // удалён только resp0
        assertFalse(part.getAnswerPart().contains("resp0\n"));
    }

    // ------------------------------------------------------------------
    // 5. Выборки: для графика, последние N, последний ответ
    // ------------------------------------------------------------------

    @Test
    @DisplayName("getAnswersForGraph: копия всех ответов; неизвестная вкладка — пустой список")
    public void getAnswersForGraph() {
        AnswerStorage storage = newStorage();
        storage.addAnswer(answer(1, "c", "r1"));
        storage.addAnswer(answer(1, "c", "r2"));

        List<DeviceAnswer> list = storage.getAnswersForGraph(1);
        assertEquals(2, list.size());
        assertThrows(UnsupportedOperationException.class, () -> list.add(answer(1, "c", "r3")));

        assertTrue(storage.getAnswersForGraph(N_999).isEmpty());
    }

    @Test
    @DisplayName("getRecentAnswersForGraph: range >= size возвращает всё, range < size — хвост")
    public void getRecentAnswersForGraph() {
        AnswerStorage storage = newStorage();
        for (int i = 1; i <= N_5; i++) {
            storage.addAnswer(answer(1, "c", "r" + i));
        }

        assertEquals(N_5, storage.getRecentAnswersForGraph(1, N_10).size());
        List<DeviceAnswer> tail = storage.getRecentAnswersForGraph(1, 2);
        assertEquals(2, tail.size());
        assertEquals("r4", tail.get(0).getAnswerReceivedString());
        assertEquals("r5", tail.get(1).getAnswerReceivedString());
    }

    @Test
    @DisplayName("getLastAnswerForTab: последний добавленный; для пустой/неизвестной — null")
    public void getLastAnswerForTab() {
        AnswerStorage storage = newStorage();
        assertNull(storage.getLastAnswerForTab(1));

        storage.addAnswer(answer(1, "c", "r1"));
        storage.addAnswer(answer(1, "c", "r2"));
        storage.addAnswer(answer(1, "c", "r3"));
        assertEquals("r3", storage.getLastAnswerForTab(1).getAnswerReceivedString());
    }

    // ------------------------------------------------------------------
    // 6. Список клиентов
    // ------------------------------------------------------------------

    @Test
    @DisplayName("Список клиентов: add/remove/contains, null и отсутствующие игнорируются")
    public void clientsListOperations() {
        AnswerStorage storage = newStorage();

        storage.addInTabsList(null);
        assertFalse(storage.isInTabsList(1));

        storage.addInTabsList(1);
        assertTrue(storage.isInTabsList(1));

        storage.removeInTabsList(null);
        storage.removeInTabsList(N_42); // нет такого — без исключений
        assertTrue(storage.isInTabsList(1));

        storage.removeInTabsList(1);
        assertFalse(storage.isInTabsList(1));
    }

    // ------------------------------------------------------------------
    // 7. Связки вкладка/устройство
    // ------------------------------------------------------------------

    @Test
    @DisplayName("registerDeviceTabPair: связка видна в обе стороны")
    public void deviceTabPairs() {
        AnswerStorage storage = newStorage();
        storage.registerDeviceTabPair("DEV-42", N_7);

        assertEquals("DEV-42", storage.getIdentByTab(N_7));
        assertEquals("DEV-42", storage.getDeviceTabPair().get(N_7));
        assertEquals(N_7, storage.getTabByIdent("DEV-42"));

        // Неизвестные ключи — null, а не «нулевая вкладка»
        assertNull(storage.getIdentByTab(N_99));
        assertNull(storage.getTabByIdent("UNKNOWN"));
        assertNull(storage.getTabByIdent(null));
        assertNull(storage.getIdentByTab(null));
    }

    @Test
    @DisplayName("registerDeviceTabPair: повторная регистрация той же пары идемпотентна")
    public void registerSamePairTwice() {
        AnswerStorage storage = newStorage();
        storage.registerDeviceTabPair("DEV-1", N_7);
        storage.registerDeviceTabPair("DEV-1", N_7);

        assertEquals(N_7, storage.getTabByIdent("DEV-1"));
        assertEquals("DEV-1", storage.getIdentByTab(N_7));
        assertEquals(1, storage.getDeviceTabPair().size());
    }

    @Test
    @DisplayName("registerDeviceTabPair: переназначение ident на другую вкладку снимает старую прямую связку")
    public void reassignIdentRemovesOldTab() {
        AnswerStorage storage = newStorage();
        storage.registerDeviceTabPair("DEV-1", N_7);
        storage.registerDeviceTabPair("DEV-1", N_8);

        assertEquals(N_8, storage.getTabByIdent("DEV-1"));
        assertEquals("DEV-1", storage.getIdentByTab(N_8));
        assertNull(storage.getIdentByTab(N_7), "старая вкладка не должна ссылаться на переназначенный ident");
    }

    @Test
    @DisplayName("registerDeviceTabPair: переназначение вкладки на другой ident снимает старую обратную связку")
    public void reassignTabRemovesOldIdent() {
        AnswerStorage storage = newStorage();
        storage.registerDeviceTabPair("DEV-1", N_7);
        storage.registerDeviceTabPair("DEV-2", N_7);

        assertEquals("DEV-2", storage.getIdentByTab(N_7));
        assertEquals(N_7, storage.getTabByIdent("DEV-2"));
        assertNull(storage.getTabByIdent("DEV-1"), "старый ident не должен ссылаться на переназначенную вкладку");
    }

    @Test
    @DisplayName("registerDeviceTabPair: пустой ident и некорректный clientId отклоняются")
    public void registerRejectsInvalidValues() {
        AnswerStorage storage = newStorage();
        storage.registerDeviceTabPair(null, N_7);
        storage.registerDeviceTabPair("", N_7);
        storage.registerDeviceTabPair("   ", N_7);
        storage.registerDeviceTabPair("DEV-1", null);
        storage.registerDeviceTabPair("DEV-1", -1);

        assertTrue(storage.getDeviceTabPair().isEmpty());
        assertNull(storage.getTabByIdent("DEV-1"));
    }

    @Test
    @DisplayName("removeAnswersForTab: удаляет связку в обе стороны, очередь ответов остаётся")
    public void removeAnswersForTabKeepsQueue() {
        AnswerStorage storage = newStorage();
        storage.registerDeviceTabPair("DEV-1", 1);
        storage.addAnswer(answer(1, "c", "r"));

        storage.removeAnswersForTab(1);

        assertNull(storage.getIdentByTab(1));
        assertNull(storage.getTabByIdent("DEV-1"));
        assertEquals(1, storage.getAnswersQueueForClient(1));
    }

    @Test
    @DisplayName("removeDeviceTabPair: null/неизвестный clientId — тихо, без исключений")
    public void removeDeviceTabPairToleratesUnknown() {
        AnswerStorage storage = newStorage();
        storage.removeDeviceTabPair(null);
        storage.removeDeviceTabPair(N_12345);
        assertTrue(storage.getDeviceTabPair().isEmpty());
    }

    // ------------------------------------------------------------------
    // 8. Смещения окна (queueOffset)
    // ------------------------------------------------------------------

    @Test
    @DisplayName("queueOffset: без очистки — 0, неизвестный клиент — 0")
    public void queueOffsetDefaults() {
        AnswerStorage storage = newStorage();
        assertEquals(0, storage.getQueueOffset(1));
        assertEquals(0, storage.getQueueOffsetForClient(1));
        assertEquals(0, storage.getQueueOffsetForClient(N_999));
    }

    // ------------------------------------------------------------------
    // 9. Взаимодействие с GraphDataRepository
    // ------------------------------------------------------------------

    @Test
    @DisplayName("addAnswer: передаёт в GraphDataRepository команду после trim")
    public void forwardsTrimmedCommandToGraphRepository() {
        GraphDataRepository repo = mock(GraphDataRepository.class);
        AnswerStorage storage = new AnswerStorage(repo);

        DeviceAnswer a = answer(1, "  getTemp  ", "25.5");
        storage.addAnswer(a);

        verify(repo).addData(eq(1), eq("getTemp"), eq(a));
    }

    @Test
    @DisplayName("addAnswer: null/пустая команда не уходит в GraphDataRepository")
    public void doesNotForwardEmptyCommandToGraphRepository() {
        GraphDataRepository repo = mock(GraphDataRepository.class);
        AnswerStorage storage = new AnswerStorage(repo);

        storage.addAnswer(answer(1, null, "r"));
        storage.addAnswer(answer(1, "   ", "r"));

        verify(repo, never()).addData(any(), any(), any());
    }

    // ------------------------------------------------------------------
    // 10. Конкурентная запись
    // ------------------------------------------------------------------

    @Test
    @DisplayName("Конкурентность: 4 потока пишут в разные вкладки — все ответы на месте")
    public void concurrentAddsFromMultipleThreads() throws Exception {
        AnswerStorage storage = newStorage();
        int threads = N_4;
        int perThread = N_250;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);

        for (int t = 0; t < threads; t++) {
            final int clientId = N_500 + t;
            pool.submit(() -> {
                start.await();
                for (int i = 0; i < perThread; i++) {
                    storage.addAnswer(answer(clientId, "cmd" + clientId, "r" + i));
                }
                return null;
            });
        }
        start.countDown();
        pool.shutdown();
        assertTrue(pool.awaitTermination(N_30, TimeUnit.SECONDS));

        for (int t = 0; t < threads; t++) {
            assertEquals(perThread, storage.getAnswersQueueForClient(N_500 + t));
            assertEquals("cmd" + (N_500 + t), storage.getStableCommand(N_500 + t));
        }
    }
}
