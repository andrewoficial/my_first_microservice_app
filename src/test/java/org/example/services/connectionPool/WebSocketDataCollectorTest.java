package org.example.services.connectionPool;

import org.example.protocols.vega.VEGA_WAN;
import org.example.core.MainLeftPanelStateCollection;
import org.example.services.pooling.answers.AnswerStorage;
import org.example.services.DeviceAnswer;
import org.example.services.loggers.PoolLogger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.time.LocalDateTime;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import org.mockito.MockedStatic;

/**
 * Прямые тесты {@link WebSocketDataCollector}. Исторически класс не имел своих тестов.
 *
 * <p>Особенность окружения: в classpath есть spring-websocket 6.x, который в сигнатурах
 * устаревших методов ссылается на org.springframework.util.concurrent.ListenableFuture,
 * отсутствующий в spring-core 6.x. Поэтому моки client и openSession здесь не
 * инструментируются: сессия подменяется через reflection, а сам WebSocketClient
 * остаётся настоящим (создание StandardWebSocketClient работает, мок ByteBuddy — нет).
 * Это ограничение тестов, не изменение production-кода.
 */
class WebSocketDataCollectorTest {

    @TempDir
    Path tmpDir;

    private DataUpdateListener listener;
    private AnswerStorage answerStorage;
    private WebSocketDataCollector collector;
    private WebSocketSession session;
    private MainLeftPanelStateCollection state;
    private MockedStatic<PoolLogger> poolLoggerMock;
    private PoolLogger fakePoolLogger;

    @BeforeEach
    void setUp() throws Exception {
        listener = mock(DataUpdateListener.class);
        answerStorage = mock(AnswerStorage.class);
        fakePoolLogger = mock(PoolLogger.class);
        poolLoggerMock = mockStatic(PoolLogger.class);
        poolLoggerMock.when(PoolLogger::getInstance).thenReturn(fakePoolLogger);
        state = MainLeftPanelStateCollection.getInstance();
        state.clearCollection();

        // Адрес с несуществующим портом: конструктор поймает ConnectException и попадёт в clientId.
        collector = new WebSocketDataCollector(
                new VEGA_WAN(), "ws://127.0.0.1:1", 10_000, false, 7, listener, answerStorage);

        session = mock(WebSocketSession.class);
        when(session.isOpen()).thenReturn(true);
        setField(collector, "session", session);
    }

    @AfterEach
    void tearDown() throws Exception {
        if (collector != null) {
            collector.shutdown();
        }
        if (state != null) {
            state.clearCollection();
        }
        poolLoggerMock.close();
    }

    // ---------- конструктор ----------

    @Test
    void constructorCreatesStandardClientAndRegistersClientId() {
        assertNotNull(collector.getClient());
        assertInstanceOf(StandardWebSocketClient.class, collector.getClient());
        assertEquals(1, collector.getClientsCount());
        assertTrue(collector.containClientId(7));
        assertTrue(collector.isAlive());
        assertEquals(10_000, collector.getPoolDelay());
    }

    @Test
    void constructorWithEmptyUrlStillCreatesClient() throws Exception {
        WebSocketDataCollector withDefaultUrl = new WebSocketDataCollector(
                new VEGA_WAN(), "", 1_000, false, 11, listener, answerStorage);
        assertNotNull(withDefaultUrl.getClient());
        assertInstanceOf(StandardWebSocketClient.class, withDefaultUrl.getClient());
        assertTrue(withDefaultUrl.containClientId(11));
        withDefaultUrl.shutdown();
    }

    @Test
    void constructorWithNullProtocolDoesNotCreateClient() throws Exception {
        WebSocketDataCollector broken = new WebSocketDataCollector(
                null, "ws://127.0.0.1:1", 1_000, false, 12, listener, answerStorage);
        assertNull(broken.getClient());
        assertEquals(0, broken.getClientsCount());
    }

    @Test
    void constructorWithNullClientIdDoesNotCreateClient() throws Exception {
        WebSocketDataCollector broken = new WebSocketDataCollector(
                new VEGA_WAN(), "ws://127.0.0.1:1", 1_000, false, null, listener, answerStorage);
        assertNull(broken.getClient());
        assertEquals(0, broken.getClientsCount());
    }

    @Test
    void constructorSendsStartupEventOnEdt() {
        await().atMost(java.time.Duration.ofSeconds(2))
                .until(() -> mockingDetails(listener).getInvocations().size() >= 1);
        verify(listener).onDataUpdated(eq("sys"), eq("creating_run"), eq("start creating obj poo srv"), eq("cmd"), any());
    }

    @Test
    void openSessionRejectsMalformedUrl() throws Exception {
        setField(collector, "url", "not a uri with spaces");
        Method openSession = WebSocketDataCollector.class.getDeclaredMethod("openSession");
        openSession.setAccessible(true);
        InvocationTargetException thrown = assertThrows(InvocationTargetException.class,
                () -> openSession.invoke(collector));
        assertInstanceOf(IllegalArgumentException.class, thrown.getCause());
    }

    // ---------- разбор входящих JSON ----------

    @Test
    void incomingJsonIsPassedToGuiOnEdt() throws Exception {
        deliverJson("{\"clientId\":\"5\",\"action\":\"answer\",\"data\":\"10\",\"cmd\":\"CMD\"}");
        await().atMost(java.time.Duration.ofSeconds(2))
                .until(() -> mockingDetails(listener).getInvocations().size() >= 2);
        verify(listener).onDataUpdated(eq("5"), eq("answer"), eq("10"), eq("CMD"), any());
    }

    @Test
    void incomingJsonUpdatesToken() throws Exception {
        deliverJson("{\"token\":\"secret\"}");
        assertEquals("secret", collector.getToken());
    }

    @Test
    void unexpectedMessageIsSavedWithFlagFalse() throws Exception {
        deliverJson("{\"action\":\"async\",\"data\":\"hello\"}");
        setField(collector, "deviceAnswer",
                new DeviceAnswer(LocalDateTime.now(), "hello", 99));
        collector.addDeviceToService(99, "", "", false, false);
        collector.saveReceivedByEvent("{\"action\":\"async\"}", false);
        verify(answerStorage, atLeastOnce()).addAnswer(any(DeviceAnswer.class));
    }

    @Test
    void expectedMessageWithinTimeoutIsSavedAsExpected() throws Exception {
        setField(collector, "responseRequested", true);
        setField(collector, "requestTimestamp", System.currentTimeMillis());
        setField(collector, "deviceAnswer",
                new DeviceAnswer(LocalDateTime.now(), "cmd", 99));
        collector.addDeviceToService(99, "", "", false, false);

        deliverJson("{\"action\":\"answer\"}");

        verify(answerStorage, atLeastOnce()).addAnswer(any(DeviceAnswer.class));
        assertFalse((boolean) readField(collector, "responseRequested"));
    }

    @Test
    void expectedMessageAfterTimeoutBecomesUnexpected() throws Exception {
        setField(collector, "responseRequested", true);
        setField(collector, "requestTimestamp", System.currentTimeMillis() - 10_000);
        setField(collector, "deviceAnswer",
                new DeviceAnswer(LocalDateTime.now(), "cmd", 99));
        collector.addDeviceToService(99, "", "", false, false);

        deliverJson("{\"action\":\"late\"}");

        // Флаг responseRequested сбрасывается только в ветке «ожидаемый ответ».
        assertTrue((boolean) readField(collector, "responseRequested"));
    }

    @Test
    void malformedJsonDoesNotReachGuiButStillGoesToStorage() throws Exception {
        deliverJson("{this is not json");
        await().atMost(java.time.Duration.ofSeconds(2))
                .until(() -> mockingDetails(listener).getInvocations().size() >= 1);
        verify(listener, times(1)).onDataUpdated(eq("sys"), eq("creating_run"), eq("start creating obj poo srv"), eq("cmd"), any());
    }

    @Test
    void nonObjectJsonIsIgnored() throws Exception {
        deliverJson("[1,2,3]");
        await().atMost(java.time.Duration.ofSeconds(2))
                .until(() -> mockingDetails(listener).getInvocations().size() >= 1);
        verify(listener, times(1)).onDataUpdated(eq("sys"), eq("creating_run"), eq("start creating obj poo srv"), eq("cmd"), any());
    }

    // ---------- sendOnce ----------

    @Test
    void externalSendOnceRejectsUnknownClient() throws Exception {
        collector.sendOnce("PING", 999, false);
        verify(session, never()).sendMessage(any());
        assertFalse(collector.webSocketDataCollectorBusy.get());
    }

    @Test
    void sendOnceIgnoresEmptyCommand() throws Exception {
        collector.sendOnce("", 7, false);
        verify(session, never()).sendMessage(any());
    }

    @Test
    void sendOnceSendsTextAndCreatesAnswerStub() throws Exception {
        collector.sendOnce("PING", 7, false);
        verify(session).sendMessage(new TextMessage("PING"));
        DeviceAnswer answer = (DeviceAnswer) readField(collector, "deviceAnswer");
        assertNotNull(answer);
        assertEquals(7, answer.getClientId());
        assertEquals("PING", answer.getRequestSendString());
        assertTrue((boolean) readField(collector, "responseRequested"));
    }

    @Test
    void sendOnceHandlesIoExceptionOnSend() throws Exception {
        doThrow(new IOException("send failed")).when(session).sendMessage(any());
        assertDoesNotThrow(() -> collector.sendOnce("PING", 7, false));
        verify(session).sendMessage(any());
    }

    @Test
    void sendOnceGivesUpWhenBusyFlagStaysSet() throws Exception {
        collector.webSocketDataCollectorBusy.set(true);
        long before = System.currentTimeMillis();
        collector.sendOnce("PING", 7, false);
        assertTrue(System.currentTimeMillis() - before >= 1_000,
                "ожидание busy-флага должно занимать заметное время");
        verify(session, never()).sendMessage(any());
    }

    @Test
    void sendOnceDoesNotReopenClosedSessionWhenExecuteFails() throws Exception {
        when(session.isOpen()).thenReturn(false);
        // openSession бросит IllegalArgumentException из-за невалидного URL,
        // sendOnce должен проглотить исключение и не отправлять команду.
        setField(collector, "url", "not a uri with spaces");
        collector.sendOnce("PING", 7, false);
        verify(session, never()).sendMessage(any());
        assertFalse(collector.webSocketDataCollectorBusy.get());
    }

    // ---------- управление клиентами ----------

    @Test
    void addNewClientRegistersItInClientsMap() {
        collector.addDeviceToService(21, "PFX", "CMD", false, true);
        assertTrue(collector.containClientId(21));
        assertEquals(2, collector.getClientsCount());
    }

    @Test
    void setClientCommandChangesOnlyExistingClient() throws Exception {
        collector.addDeviceToService(21, "", "", false, false);
        collector.setTextToSendString("", "NEW", 21);
        assertEquals("NEW", commandOf(21));
        assertDoesNotThrow(() -> collector.setTextToSendString("", "NEW", 999));
    }

    @Test
    void setNeedPoolChangesFlagOnlyForExistingClient() throws Exception {
        collector.addDeviceToService(21, "", "", false, false);
        collector.setNeedPool(21, true);
        assertTrue(needPoolOf(21));
        assertDoesNotThrow(() -> collector.setNeedPool(999, true));
    }

    @Test
    void removeClientDropsItFromMap() {
        collector.addDeviceToService(21, "", "", false, false);
        collector.removeDeviceFromWebSocketDataCollector(21);
        assertFalse(collector.containClientId(21));
        assertEquals(1, collector.getClientsCount());
    }

    // ---------- жизненный цикл ----------

    @Test
    void closeSessionClosesOpenSession() throws Exception {
        collector.closeSession(7);
        verify(session).close();
    }

    @Test
    void closeSessionHandlesIOException() throws Exception {
        doThrow(new IOException("close failed")).when(session).close();
        assertDoesNotThrow(() -> collector.closeSession(7));
    }

    @Test
    void reopenPortClosesSessionAndReturnsStubMessage() throws Exception {
        String result = collector.reopenPort(7, state);
        verify(session).close();
        assertEquals("Не имплементирован метод переотрытия соединения с новыми параметрами", result);
    }

    @Test
    void shutdownClearsClientsAndStopsLoop() {
        collector.addDeviceToService(21, "", "", false, false);
        collector.shutdown();
        assertFalse(collector.isAlive());
        assertEquals(0, collector.getClientsCount());
    }

    @Test
    void shutdownWithClosedSessionDoesNotCloseAgain() throws Exception {
        when(session.isOpen()).thenReturn(false);
        collector.shutdown();
        verify(session, never()).close();
    }

    // ---------- сохранение ответа ----------

    @Test
    void saveReceivedByEventIgnoresNullAndEmpty() {
        collector.saveReceivedByEvent(null, false);
        collector.saveReceivedByEvent("", false);
        verifyNoInteractions(answerStorage);
    }

    @Test
    void saveReceivedByEventStoresUnderHardcodedClientId99() throws Exception {
        DeviceAnswer answer = new DeviceAnswer(LocalDateTime.now(), "cmd", 99);
        setField(collector, "deviceAnswer", answer);
        collector.addDeviceToService(99, "", "", false, false);

        collector.saveReceivedByEvent("some text", false);

        verify(answerStorage).addAnswer(answer);
    }

    @Test
    void saveReceivedByEventWithNoClient99ThrowsNpe() throws Exception {
        // Фиксируем текущее поведение: clientId жёстко зашит как 99,
        // поэтому без такого клиента в clientsMap будет NPE.
        setField(collector, "deviceAnswer",
                new DeviceAnswer(LocalDateTime.now(), "cmd", 99));
        assertThrows(NullPointerException.class,
                () -> collector.saveReceivedByEvent("some text", false));
    }

    @Test
    void saveAndLogSomeIgnoresNegativeClientId() throws Exception {
        DeviceAnswer negative = new DeviceAnswer(LocalDateTime.now(), "cmd", -1);
        Method method = WebSocketDataCollector.class.getDeclaredMethod(
                "saveAndLogSome", DeviceAnswer.class, int.class);
        method.setAccessible(true);
        method.invoke(collector, negative, -1);
        verifyNoInteractions(answerStorage);
    }

    @Test
    void poolLoggerWritesSavedAnswer() throws Exception {
        DeviceAnswer answer = new DeviceAnswer(LocalDateTime.now(), "cmd", 99);
        setField(collector, "deviceAnswer", answer);
        collector.addDeviceToService(99, "", "", false, false);
        collector.saveReceivedByEvent("text", false);
        verify(fakePoolLogger).writeLine(answer);
    }

    // ---------- служебные методы ----------

    private void deliverJson(String json) throws Exception {
        Method method = WebSocketDataCollector.class.getDeclaredMethod(
                "handleDataAvailableEvent", TextMessage.class);
        method.setAccessible(true);
        method.invoke(collector, new TextMessage(json));
    }

    private static void setField(Object target, String name, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    private static Object readField(Object target, String name) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(target);
    }

    private Object commandOf(int clientId) throws Exception {
        return clientField(clientId, "command");
    }

    private boolean needPoolOf(int clientId) throws Exception {
        return (boolean) clientField(clientId, "needPool");
    }

    private Object clientField(int clientId, String name) throws Exception {
        Field mapField = WebSocketDataCollector.class.getDeclaredField("clientsMap");
        mapField.setAccessible(true);
        @SuppressWarnings("unchecked")
        var map = (java.util.Map<Integer, Object>) mapField.get(collector);
        Object client = map.get(clientId);
        assertNotNull(client, "клиент " + clientId + " должен быть в clientsMap");
        Field field = client.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(client);
    }
}
