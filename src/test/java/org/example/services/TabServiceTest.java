package org.example.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDateTime;
import java.util.Map;

import org.example.core.MainLeftPanelStateCollection;
import org.example.services.pooling.answers.AnswerStorage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Интеграционные тесты TabService — жизненного цикла вкладок.
 * Используется реальный синглтон MainLeftPanelStateCollection и реальный AnswerStorage
 * (состояние очищается между тестами), поэтому проверяются настоящие маппинги,
 * а не поведение моков.
 */
public class TabServiceTest {
    private static final int N_3 = 3;
    private static final int N_42 = 42;
    private static final int N_500_000 = 500_000;
    private static final int N_7 = 7;
    private static final int N_99 = 99;

    private MainLeftPanelStateCollection stateCollection;
    private AnswerStorage answerStorage;
    private TabService tabService;

    @BeforeEach
    public void setUp() {
        stateCollection = MainLeftPanelStateCollection.getInstance();
        stateCollection.clearCollection();
        answerStorage = new AnswerStorage(new GraphDataRepository());
        tabService = new TabService(stateCollection, answerStorage);
    }

    @AfterEach
    public void tearDown() {
        stateCollection.clearCollection();
    }

    private DeviceAnswer answerAt(int clientId, String command, String response) {
        LocalDateTime now = LocalDateTime.now();
        DeviceAnswer a = new DeviceAnswer(now, command, clientId);
        a.setAnswerReceivedTime(now);
        a.setAnswerReceivedString(response);
        return a;
    }

    // ------------------------------------------------------------------
    // addTab
    // ------------------------------------------------------------------

    @Test
    @DisplayName("addTab: новая вкладка получает сгенерированный clientId, состояние и запись в хранилище")
    public void addTabNewTab() {
        TabService.TabInfo info = tabService.addTab(0);

        assertEquals(0, info.getTabNumber());
        assertTrue(info.getClientId() >= N_500_000, "clientId генерируется getNewRandomId() из диапазона 500000+");

        // Связка зарегистрирована в обе стороны
        assertEquals(info.getClientId(), stateCollection.getClientIdByTabNumber(0));
        assertEquals(0, stateCollection.findTabNumberByClientId(info.getClientId()));

        // Состояние создано, вкладка добавлена в список опроса
        assertNotNull(stateCollection.getClientIdTabState().get(info.getClientId()));
        assertTrue(answerStorage.isInTabsList(info.getClientId()));
        assertEquals(1, tabService.getStateSize());
    }

    @Test
    @DisplayName("addTab: повторное добавление той же вкладки возвращает тот же clientId")
    public void addTabExistingTabReturnsSameClient() {
        TabService.TabInfo first = tabService.addTab(1);
        TabService.TabInfo second = tabService.addTab(1);

        assertEquals(first.getClientId(), second.getClientId());
        assertEquals(1, tabService.getStateSize());
        assertTrue(answerStorage.isInTabsList(first.getClientId()));
    }

    @Test
    @DisplayName("addTab: несколько вкладок получают разные clientId")
    public void addTabMultipleDistinctClients() {
        int c0 = tabService.addTab(0).getClientId();
        int c1 = tabService.addTab(1).getClientId();
        int c2 = tabService.addTab(2).getClientId();

        assertNotEquals(c0, c1);
        assertNotEquals(c1, c2);
        assertNotEquals(c0, c2);
        assertEquals(N_3, tabService.getStateSize());
    }

    // ------------------------------------------------------------------
    // getClientIdByTab
    // ------------------------------------------------------------------

    @Test
    @DisplayName("getClientIdByTab: несуществующая вкладка — -1")
    public void getClientIdByUnknownTab() {
        assertEquals(-1, tabService.getClientIdByTab(N_42));

        tabService.addTab(0);
        assertEquals(-1, tabService.getClientIdByTab(N_42));
    }

    // ------------------------------------------------------------------
    // removeTab
    // ------------------------------------------------------------------

    @Test
    @DisplayName("removeTab: несуществующая вкладка — тихо, без исключений")
    public void removeUnknownTabIsSilent() {
        tabService.addTab(0);
        tabService.removeTab(N_99);
        assertEquals(1, tabService.getStateSize());
    }

    @Test
    @DisplayName("removeTab: связка и список опроса очищаются")
    public void removeTabCleansMappingsAndTabsList() {
        int clientId = tabService.addTab(0).getClientId();

        tabService.removeTab(0);

        assertEquals(-1, stateCollection.getClientIdByTabNumber(0));
        assertFalse(answerStorage.isInTabsList(clientId));
        assertNull(stateCollection.getClientIdTabState().get(clientId));
        assertEquals(0, tabService.getStateSize());
    }

    @Test
    @DisplayName("removeTab: очередь ответов остаётся в AnswerStorage (текущее поведение removeAnswersForTab)")
    public void removeTabKeepsStoredAnswers() {
        int clientId = tabService.addTab(0).getClientId();
        answerStorage.addAnswer(answerAt(clientId, "cmd", "resp1"));

        tabService.removeTab(0);

        // Документируем: removeAnswersForTab удаляет только связку tab→ident
        assertEquals(1, answerStorage.getAnswersQueueForClient(clientId));
    }

    // ------------------------------------------------------------------
    // rebuildTabMappings
    // ------------------------------------------------------------------

    @Test
    @DisplayName("rebuildTabMappings: после удаления вкладки оставшиеся сдвигаются, удалённая исключена")
    public void rebuildTabMappingsShiftsTabs() {
        int c0 = tabService.addTab(0).getClientId();
        int c1 = tabService.addTab(1).getClientId();
        int c2 = tabService.addTab(2).getClientId();

        // Правильный порядок: сначала removeTab удаляет связку вкладки 1,
        // затем rebuild перенумеровывает оставшиеся (3 вкладки было, стало 2)
        tabService.removeTab(1);
        Map<Integer, Integer> oldToNew = tabService.rebuildTabMappings(1, 2);

        // Вкладка 0 не сдвигается, вкладка 2 становится 1
        assertEquals(0, oldToNew.get(c0));
        assertEquals(1, oldToNew.get(c2));
        assertFalse(oldToNew.containsKey(c1));

        assertEquals(c0, stateCollection.getClientIdByTabNumber(0));
        assertEquals(c2, stateCollection.getClientIdByTabNumber(1));
    }

    @Test
    @DisplayName("rebuildTabMappings: удаление первой вкладки — остальные сдвигаются на -1")
    public void rebuildTabMappingsRemoveFirst() {
        int c0 = tabService.addTab(0).getClientId();
        int c1 = tabService.addTab(1).getClientId();

        tabService.removeTab(0);
        Map<Integer, Integer> oldToNew = tabService.rebuildTabMappings(0, 1);

        // Вкладка 1 становится вкладкой 0 (перенумерация плотная 0..N-1)
        assertEquals(0, oldToNew.get(c1));
        assertEquals(c1, stateCollection.getClientIdByTabNumber(0));
        assertEquals(-1, stateCollection.getClientIdByTabNumber(1));
        assertFalse(oldToNew.containsKey(c0));
    }

    // ------------------------------------------------------------------
    // getTabData
    // ------------------------------------------------------------------

    @Test
    @DisplayName("getTabData: неизвестная вкладка — пустая строка, позиция сохраняется")
    public void getTabDataUnknownTab() {
        TabAnswerPart part = tabService.getTabData(N_42, N_7, false);
        assertEquals("", part.getAnswerPart());
        assertEquals(N_7, part.getPosition());
    }

    @Test
    @DisplayName("getTabData: известная вкладка отдаёт ответы через getAnswersQueForWeb")
    public void getTabDataDelegatesToStorage() {
        int clientId = tabService.addTab(0).getClientId();
        answerStorage.addAnswer(answerAt(clientId, "cmd", "resp1"));
        answerStorage.addAnswer(answerAt(clientId, "cmd", "resp2"));

        TabAnswerPart first = tabService.getTabData(0, 0, false);
        assertTrue(first.getAnswerPart().contains("resp1"));
        assertTrue(first.getAnswerPart().contains("resp2"));
        assertEquals(2, first.getPosition());

        // Инкрементально: только новое
        answerStorage.addAnswer(answerAt(clientId, "cmd", "resp3"));
        TabAnswerPart second = tabService.getTabData(0, first.getPosition(), false);
        assertFalse(second.getAnswerPart().contains("resp1"));
        assertTrue(second.getAnswerPart().contains("resp3"));
    }

    @Test
    @DisplayName("getTabData: showCommands включает команды в выдачу")
    public void getTabDataShowCommands() {
        int clientId = tabService.addTab(0).getClientId();
        answerStorage.addAnswer(answerAt(clientId, "getTemp", "25.5"));

        TabAnswerPart part = tabService.getTabData(0, 0, true);
        assertTrue(part.getAnswerPart().contains("getTemp"));
        assertTrue(part.getAnswerPart().contains("25.5"));
    }

    // ------------------------------------------------------------------
    // getStateSize
    // ------------------------------------------------------------------

    @Test
    @DisplayName("getStateSize: пустая коллекция — 0")
    public void stateSizeEmpty() {
        assertEquals(0, tabService.getStateSize());
    }
}
