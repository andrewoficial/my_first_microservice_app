package org.example.services.uiagnistic;

import org.example.services.connectionPool.DataUpdateListener;
import org.example.services.connectionPool.WebSocketDataCollector;
import org.example.services.pooling.answers.AnswerStorage;
import org.example.utilites.properties.MyProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.net.ConnectException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class WebSocketLifecycleServiceTest {

    private MyProperties properties;
    private AnswerStorage answerStorage;
    private WebSocketLifecycleService service;

    @BeforeEach
    void setUp() {
        properties = mock(MyProperties.class);
        answerStorage = mock(AnswerStorage.class);
        service = new WebSocketLifecycleService(properties, answerStorage);
    }

    @Test
    @DisplayName("connect: создаёт коллектор, ставит uiDispatcher и запускает поток")
    void connectCreatesAndStartsCollector() throws ConnectException {
        WebSocketDataCollector collector = mock(WebSocketDataCollector.class);
        DataUpdateListener listener = mock(DataUpdateListener.class);
        AtomicReference<Runnable> dispatcherRef = new AtomicReference<>();
        AtomicInteger startedClientId = new AtomicInteger(-1);
        AtomicReference<WebSocketDataCollector> startedCollector = new AtomicReference<>();

        WebSocketLifecycleService testService = new WebSocketLifecycleService(properties, answerStorage) {
            @Override
            protected WebSocketDataCollector createCollector(String url, int poolDelay, boolean needLog, int clientId,
                                                             DataUpdateListener listener) {
                assertEquals("ws://host:1", url);
                assertEquals(1000, poolDelay);
                assertTrue(needLog);
                assertEquals(7, clientId);
                return collector;
            }

            @Override
            protected Thread startCollectorThread(WebSocketDataCollector collectorToStart, int clientId) {
                startedCollector.set(collectorToStart);
                startedClientId.set(clientId);
                return new Thread(() -> { });
            }
        };

        Consumer<Runnable> dispatcher = r -> { };
        WebSocketDataCollector result = testService.connect("ws://host:1", 1000, true, 7, listener, dispatcher);

        assertSame(collector, result);
        assertSame(collector, startedCollector.get());
        assertEquals(7, startedClientId.get());
        verify(collector).setUiDispatcher(dispatcher);
    }

    @Test
    @DisplayName("connect: без uiDispatcher не трогает dispatcher коллектора")
    void connectWithoutDispatcher() throws ConnectException {
        WebSocketDataCollector collector = mock(WebSocketDataCollector.class);
        DataUpdateListener listener = mock(DataUpdateListener.class);

        WebSocketLifecycleService testService = new WebSocketLifecycleService(properties, answerStorage) {
            @Override
            protected WebSocketDataCollector createCollector(String url, int poolDelay, boolean needLog, int clientId,
                                                             DataUpdateListener listener) {
                return collector;
            }

            @Override
            protected Thread startCollectorThread(WebSocketDataCollector collectorToStart, int clientId) {
                return new Thread(() -> { });
            }
        };

        testService.connect("ws://host:1", 1000, false, 1, listener, null);

        verify(collector, never()).setUiDispatcher(any());
    }

    @Test
    @DisplayName("close/reopen/sendOnce/getToken: null-safe")
    void nullSafeOperations() throws ConnectException {
        assertEquals("WebSocket-соединение не инициализировано", service.close(null, 1));
        assertEquals("WebSocket-соединение не инициализировано", service.reopen(null, 1));
        assertNull(service.getToken(null));

        assertDoesNotThrow(() -> service.sendOnce(null, "cmd", 1, true));
    }

    @Test
    @DisplayName("close/reopen/sendOnce/getToken: делегируют коллектору")
    void delegatesToCollector() throws ConnectException {
        WebSocketDataCollector collector = mock(WebSocketDataCollector.class);
        when(collector.closeSession(3)).thenReturn("closed");
        when(collector.reopenPort(3, null)).thenReturn("reopened");
        when(collector.getToken()).thenReturn("token-1");

        assertEquals("closed", service.close(collector, 3));
        assertEquals("reopened", service.reopen(collector, 3));
        assertEquals("token-1", service.getToken(collector));

        service.sendOnce(collector, "{\"cmd\":\"x\"}", 3, true);
        verify(collector).sendOnce("{\"cmd\":\"x\"}", 3, true);
    }

    @Test
    @DisplayName("Сохранённые параметры Vega читаются/пишутся через MyProperties")
    void savedSettingsDelegateToProperties() {
        when(properties.getVegaAddress()).thenReturn("ws://127.0.0.1:8002");
        when(properties.getVegaLogin()).thenReturn("root");
        when(properties.getVegaPassword()).thenReturn("123");

        assertEquals("ws://127.0.0.1:8002", service.getSavedAddress());
        assertEquals("root", service.getSavedLogin());
        assertEquals("123", service.getSavedPassword());

        service.saveAddress("ws://new");
        service.saveLogin("u");
        service.savePassword("p");

        verify(properties).setVegaAddress("ws://new");
        verify(properties).setVegaLogin("u");
        verify(properties).setVegaPassword("p");
    }
}
