package org.example.services;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.net.ConnectException;
import java.util.ArrayList;
import java.util.List;

import org.example.core.MainLeftPanelStateCollection;
import org.example.services.connectionPool.AnyPoolService;
import org.example.services.connectionPool.ComDataCollector;
import org.example.services.properties.MyProperties;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Тесты PollingService — управления опросом (start/stop, pool delay, лог, команда, sendOnce).
 * AnyPoolService и ComDataCollector мокаются: реальные коллекторы открывают COM-порты.
 * Главная ценность — проверить делегирование, обработку ConnectException
 * и молчаливое поведение при отсутствии потока опроса.
 */
public class PollingServiceTest {
    private static final int N_333 = 333;
    private static final int N_5 = 5;
    private static final int N_500 = 500;

    private static final int CLIENT_ID = 1001;

    private MainLeftPanelStateCollection stateCollection;
    private AnyPoolService anyPoolService;
    private ComDataCollector collector;
    private PollingService service;

    @BeforeEach
    public void setUp() {
        stateCollection = MainLeftPanelStateCollection.getInstance();
        stateCollection.clearCollection();
        anyPoolService = mock(AnyPoolService.class);
        collector = mock(ComDataCollector.class);
        service = new PollingService(anyPoolService, mock(MyProperties.class), stateCollection);
    }

    @AfterEach
    public void tearDown() {
        stateCollection.clearCollection();
    }

    // ------------------------------------------------------------------
    // startPolling
    // ------------------------------------------------------------------

    @Test
    @DisplayName("startPolling: успех — errorMessage null, вызов передан в AnyPoolService как есть")
    public void startPollingSuccess() throws ConnectException {
        when(anyPoolService.createOrUpdateComDataCollector(
                stateCollection, CLIENT_ID, 0, 1, true, false, N_500)).thenReturn("ok");

        PollingService.StartSendResult result =
                service.startPolling(CLIENT_ID, 0, 1, true, false, N_500);

        assertTrue(result.isSuccess());
        assertNull(result.getErrorMessage());
        verify(anyPoolService).createOrUpdateComDataCollector(
                stateCollection, CLIENT_ID, 0, 1, true, false, N_500);
    }

    @Test
    @DisplayName("startPolling: ConnectException превращается в неуспешный результат с текстом ошибки")
    public void startPollingConnectExceptionBecomesFailedResult() throws ConnectException {
        when(anyPoolService.createOrUpdateComDataCollector(
                any(), anyInt(), anyInt(), anyInt(), anyBoolean(), anyBoolean(), anyInt()))
                .thenThrow(new ConnectException("порт занят другой программой"));

        PollingService.StartSendResult result =
                service.startPolling(CLIENT_ID, 0, 0, true, false, N_500);

        assertFalse(result.isSuccess());
        assertTrue(result.getErrorMessage().contains("Ошибка начала отправки"));
        assertTrue(result.getErrorMessage().contains("порт занят другой программой"));
    }

    // ------------------------------------------------------------------
    // Настройки живого коллектора: делегирование и отсутствие потока
    // ------------------------------------------------------------------

    @Test
    @DisplayName("updatePoolDelay: коллектор существует — setPoolDelay вызван")
    public void updatePoolDelayDelegates() {
        when(anyPoolService.findComDataCollectorByClientId(CLIENT_ID)).thenReturn(collector);

        service.updatePoolDelay(CLIENT_ID, N_333);

        verify(collector).setPoolDelay(N_333);
    }

    @Test
    @DisplayName("updatePoolDelay: коллектора нет — тихо, без исключений")
    public void updatePoolDelaySilentWithoutCollector() {
        when(anyPoolService.findComDataCollectorByClientId(CLIENT_ID)).thenReturn(null);

        assertDoesNotThrow(() -> service.updatePoolDelay(CLIENT_ID, N_333));
    }

    @Test
    @DisplayName("toggleLog: коллектор существует — setNeedLog вызван с (needLog, clientId)")
    public void toggleLogDelegates() {
        when(anyPoolService.findComDataCollectorByClientId(CLIENT_ID)).thenReturn(collector);

        service.toggleLog(CLIENT_ID, true);

        verify(collector).setNeedLog(true, CLIENT_ID);
    }

    @Test
    @DisplayName("toggleLog: коллектора нет — тихо")
    public void toggleLogSilentWithoutCollector() {
        when(anyPoolService.findComDataCollectorByClientId(CLIENT_ID)).thenReturn(null);

        assertDoesNotThrow(() -> service.toggleLog(CLIENT_ID, true));
    }

    @Test
    @DisplayName("updateCommand: коллектор существует — setTextToSendString(prefix, command, clientId)")
    public void updateCommandDelegates() {
        when(anyPoolService.findComDataCollectorByClientId(CLIENT_ID)).thenReturn(collector);

        service.updateCommand(CLIENT_ID, "/", "getTemp");

        verify(collector).setTextToSendString("/", "getTemp", CLIENT_ID);
    }

    @Test
    @DisplayName("updateCommand: коллектора нет — тихо, ничего не отправляем")
    public void updateCommandSilentWithoutCollector() {
        when(anyPoolService.findComDataCollectorByClientId(CLIENT_ID)).thenReturn(null);

        assertDoesNotThrow(() -> service.updateCommand(CLIENT_ID, "/", "getTemp"));
        verify(collector, never()).setTextToSendString(any(), any(), anyInt());
    }

    // ------------------------------------------------------------------
    // sendOnce
    // ------------------------------------------------------------------

    @Test
    @DisplayName("sendOnce: коллектор существует — разовая отправка с needPool=false")
    public void sendOnceDelegates() {
        when(anyPoolService.findComDataCollectorByClientId(CLIENT_ID)).thenReturn(collector);

        service.sendOnce(CLIENT_ID, "", "getTemp");

        verify(collector).sendOnce("", "getTemp", CLIENT_ID, false);
    }

    @Test
    @DisplayName("sendOnce: коллектора нет — warn, отправки нет")
    public void sendOnceSilentWithoutCollector() {
        when(anyPoolService.findComDataCollectorByClientId(CLIENT_ID)).thenReturn(null);

        assertDoesNotThrow(() -> service.sendOnce(CLIENT_ID, "", "getTemp"));
        verify(collector, never()).sendOnce(any(), any(), anyInt(), anyBoolean());
    }

    // ------------------------------------------------------------------
    // Запросы состояния
    // ------------------------------------------------------------------

    @Test
    @DisplayName("getCollector: возвращает коллектор по индексу вкладки из списка")
    public void getCollectorReturnsByIndex() {
        ComDataCollector second = mock(ComDataCollector.class);
        when(anyPoolService.getComDataCollectors())
                .thenReturn(new ArrayList<>(List.of(collector, second)));

        assertSame(collector, service.getCollector(0, 2));
        assertSame(second, service.getCollector(1, 2));
    }

    @Test
    @DisplayName("getCollector: индекс за пределами списка — null")
    public void getCollectorNullWhenOutOfRange() {
        when(anyPoolService.getComDataCollectors())
                .thenReturn(new ArrayList<>(List.of(collector)));

        assertNull(service.getCollector(N_5, 1));
    }

    @Test
    @DisplayName("getCollectorByClientId: делегирует в AnyPoolService")
    public void getCollectorByClientIdDelegates() {
        when(anyPoolService.findComDataCollectorByClientId(CLIENT_ID)).thenReturn(collector);

        assertSame(collector, service.getCollectorByClientId(CLIENT_ID));
    }

    @Test
    @DisplayName("isCollectorActive/isCollectorLogged: делегируют булевы запросы")
    public void statusQueriesDelegate() {
        when(anyPoolService.isComDataCollectorByClientIdActiveDataSurvey(CLIENT_ID)).thenReturn(true);
        when(anyPoolService.isComDataCollectorByClientIdLogged(CLIENT_ID)).thenReturn(false);

        assertTrue(service.isCollectorActive(CLIENT_ID));
        assertFalse(service.isCollectorLogged(CLIENT_ID));
    }
}
