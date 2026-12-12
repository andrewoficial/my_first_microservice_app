package org.example.services.connectionPool;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.net.ConnectException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.IntConsumer;

import com.fazecast.jSerialComm.SerialPort;
import org.example.core.MainLeftPanelState;
import org.example.core.MainLeftPanelStateCollection;
import org.example.services.pooling.answers.AnswerStorage;
import org.example.services.pooling.behavior.sync.AnswerSaverSync;
import org.example.services.properties.MyProperties;
import org.example.transport.serial.ComPort;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.MockedConstruction;

/**
 * Прямые тесты AnyPoolService — диспетчера потоков опроса.
 *
 * Реальные коллекторы открывают COM-порты и запускают потоки, поэтому здесь они мокутся.
 * Состояние вкладок — реальный синглтон MainLeftPanelStateCollection (как в сервисных тестах).
 * Проверяется dispatch-логика: поиск потока по вкладке/порту, флаги, жизненный цикл потоков и
 * создание/обновление коллекторов. Найденные особенности поведения фиксируются как есть,
 * production-код не меняется (директива автора: покрытие вперёд, баги в бэклог).
 */
public class AnyPoolServiceTest {
    private static final int N_10 = 10;
    private static final int N_1000 = 1000;
    private static final int N_1234 = 1234;
    private static final int N_1500 = 1500;
    private static final int N_3 = 3;
    private static final int N_4 = 4;
    private static final int N_42 = 42;
    private static final int N_5 = 5;
    private static final int N_6 = 6;
    private static final int N_7 = 7;
    private static final int N_7003 = 7003;
    private static final int N_8 = 8;
    private static final int N_9 = 9;
    private static final int N_9999 = 9999;

    private static final int CLIENT_ID = 7001;
    private static final int OTHER_CLIENT_ID = 7002;

    private MainLeftPanelStateCollection state;
    private ComPort comPort;
    private AnswerStorage answerStorage;
    private AnyPoolService service;

    private SerialPort port0;
    private SerialPort port1;

    @BeforeEach
    void setUp() {
        state = MainLeftPanelStateCollection.getInstance();
        state.clearCollection();
        addTab(CLIENT_ID, 0);
        addTab(OTHER_CLIENT_ID, 1);

        port0 = mock(SerialPort.class);
        port1 = mock(SerialPort.class);
        when(port0.getSystemPortName()).thenReturn("COM3");
        when(port1.getSystemPortName()).thenReturn("USB-SERIAL");

        comPort = mock(ComPort.class);
        when(comPort.getAllPorts()).thenAnswer(inv -> new ArrayList<>(List.of(port0, port1)));

        answerStorage = mock(AnswerStorage.class);
        service = new AnyPoolService(comPort, mock(MyProperties.class),
                mock(AnswerSaverSync.class), answerStorage);
    }

    @AfterEach
    void tearDown() {
        service.shutDownComDataCollectorThreadPool();
        state.clearCollection();
    }

    private void addTab(int clientId, int tabNumber) {
        state.addPairClientIdTabNumber(clientId, tabNumber);
        state.addOrUpdateIdState(clientId, new MainLeftPanelState());
        state.setCommandToSend(clientId, "getTemp");
        state.setPrefixToSend(clientId, "P>");
    }

    private ComDataCollector collectorWithClient(int clientId, int portNumber) {
        ComDataCollector collector = mock(ComDataCollector.class);
        when(collector.containClientId(clientId)).thenReturn(true);
        when(collector.getComPortForJCombo()).thenReturn(portNumber);
        when(collector.getComPort()).thenReturn(port0);
        return collector;
    }

    // ------------------------------------------------------------------
    // Поиск коллекторов
    // ------------------------------------------------------------------

    @Test
    @DisplayName("findComDataCollector: вкладка имеет приоритет над номером порта")
    void findPrefersClientIdOverPort() {
        ComDataCollector byClient = collectorWithClient(CLIENT_ID, 0);
        ComDataCollector byPort = mock(ComDataCollector.class);
        when(byPort.getComPortForJCombo()).thenReturn(1);
        service.addComDataCollector(byClient);
        service.addComDataCollector(byPort);

        assertSame(byClient, service.findComDataCollector(CLIENT_ID, 1));
        assertSame(byClient, service.findComDataCollectorByClientId(CLIENT_ID));
        assertSame(byPort, service.findComDataCollectorByOpenedPort(1));
    }

    @Test
    @DisplayName("findComDataCollector: если вкладка не найдена — fallback на ком-порт")
    void findFallsBackToPort() {
        ComDataCollector byPort = mock(ComDataCollector.class);
        when(byPort.getComPortForJCombo()).thenReturn(1);
        service.addComDataCollector(byPort);

        assertSame(byPort, service.findComDataCollector(CLIENT_ID, 1));
        assertNull(service.findComDataCollectorByClientId(CLIENT_ID));
    }

    @Test
    @DisplayName("findComDataCollector: ничего не найдено — null")
    void findReturnsNull() {
        service.addComDataCollector(collectorWithClient(OTHER_CLIENT_ID, 0));

        assertNull(service.findComDataCollector(CLIENT_ID, 1));
        assertNull(service.findComDataCollectorByOpenedPort(1));
    }

    @Test
    @DisplayName("Флаги опроса/логирования и количество клиентов/потоков")
    void flagsAndCountsAreDelegatedToCollectors() {
        ComDataCollector first = collectorWithClient(CLIENT_ID, 0);
        when(first.isNeedPool(CLIENT_ID)).thenReturn(true);
        when(first.isNeedLog(CLIENT_ID)).thenReturn(true);
        when(first.getClientsCount()).thenReturn(2);
        ComDataCollector second = collectorWithClient(OTHER_CLIENT_ID, 1);
        when(second.getClientsCount()).thenReturn(N_3);
        service.addComDataCollector(first);
        service.addComDataCollector(second);

        assertTrue(service.isComDataCollectorByClientIdActiveDataSurvey(CLIENT_ID));
        assertTrue(service.isComDataCollectorByClientIdLogged(CLIENT_ID));
        assertFalse(service.isComDataCollectorByClientIdActiveDataSurvey(N_9999));
        assertFalse(service.isComDataCollectorByClientIdLogged(N_9999));
        assertEquals(N_5, service.getCurrentComClientsQuantity());
        assertEquals(2, service.getCurrentComConnectionsQuantity());
    }

    // ------------------------------------------------------------------
    // Порты
    // ------------------------------------------------------------------

    @Test
    @DisplayName("isComPortInUse:true только для открытого порта с совпадающим номером")
    void isComPortInUseRequiresOpenAndMatchingPort() {
        ComDataCollector collector = mock(ComDataCollector.class);
        when(collector.getComPortForJCombo()).thenReturn(1);
        when(collector.getComPort()).thenReturn(port0);
        service.addComDataCollector(collector);

        when(port0.isOpen()).thenReturn(true);
        assertTrue(service.isComPortInUse(1));
        assertFalse(service.isComPortInUse(0));

        when(port0.isOpen()).thenReturn(false);
        assertFalse(service.isComPortInUse(1));
    }

    @Test
    @DisplayName("searchComPortNumberByName: регистр не важен, неизвестное имя — -1")
    void searchComPortNumberByName() {
        assertEquals(0, service.searchComPortNumberByName("com3"));
        assertEquals(1, service.searchComPortNumberByName("usb-serial"));
        assertEquals(-1, service.searchComPortNumberByName("COM99"));
    }

    @Test
    @DisplayName("getComPortIndex использует единый снимок ComPort")
    void portIndexUsesSingleSnapshot() {
        when(comPort.getComNumber(port1)).thenReturn(1);

        assertEquals(1, service.getComPortIndex(port1));
    }

    @Test
    @DisplayName("getRootTabForComConnection: некорректный или отсутствующий порт — -1")
    void rootTabGuards() {
        assertEquals(-1, service.getRootTabForComConnection(-1));
        assertEquals(-1, service.getRootTabForComConnection(N_42));
        // Граница: индекс, равный размеру списка, не должен приводить к IndexOutOfBoundsException
        assertEquals(-1, assertDoesNotThrow(() -> service.getRootTabForComConnection(2)));
    }

    @Test
    @DisplayName("getRootTabForComConnection: возвращает индекс корневого коллектора")
    void rootTabReturnsRootCollectorIndex() {
        // В текущей логике порт считается доступным для поиска, когда isOpen()==false
        when(port1.isOpen()).thenReturn(false);
        ComDataCollector root = mock(ComDataCollector.class);
        when(root.getComPort()).thenReturn(port1);
        when(root.getComPortForJCombo()).thenReturn(1);
        when(root.isRootThread(anyInt())).thenReturn(true);
        when(root.getClientsCount()).thenReturn(1);
        service.addComDataCollector(root);

        assertEquals(0, service.getRootTabForComConnection(1));
    }

    @Test
    @DisplayName("getRootTabForComConnection: для не-корневой вкладки возвращается запасной индекс")
    void rootTabFallsBackForNonRootClient() {
        when(port1.isOpen()).thenReturn(false);
        ComDataCollector other = mock(ComDataCollector.class);
        when(other.getComPort()).thenReturn(port1);
        when(other.getComPortForJCombo()).thenReturn(1);
        when(other.isRootThread(0)).thenReturn(false);
        when(other.containClientId(0)).thenReturn(true);
        when(other.getClientsCount()).thenReturn(1);
        service.addComDataCollector(other);

        assertEquals(0, service.getRootTabForComConnection(1));
    }

    // ------------------------------------------------------------------
    // Жизненный цикл коллекторов
    // ------------------------------------------------------------------

    @Test
    @DisplayName("setLogFileStartedListener:")
    void listenerIsPropagatedToExistingCollectors() {
        IntConsumer listener = id -> { };
        ComDataCollector first = collectorWithClient(CLIENT_ID, 0);
        ComDataCollector second = collectorWithClient(OTHER_CLIENT_ID, 1);
        service.addComDataCollector(first);
        service.addComDataCollector(second);

        service.setLogFileStartedListener(listener);

        verify(first).setLogFileStartedListener(listener);
        verify(second).setLogFileStartedListener(listener);
    }

    @Test
    @DisplayName("shutdownEmptyComDataCollectorThreads: останавливаются только пустые потоки")
    void shutsDownOnlyEmptyCollectors() {
        ComDataCollector empty = mock(ComDataCollector.class);
        when(empty.isEmpty()).thenReturn(true);
        ComDataCollector alive = mock(ComDataCollector.class);
        when(alive.isEmpty()).thenReturn(false);
        service.addComDataCollector(empty);
        service.addComDataCollector(alive);

        service.shutdownEmptyComDataCollectorThreads();

        verify(empty).shutdown();
        verify(alive, never()).shutdown();
    }

    @Test
    @DisplayName("shutDownComDataCollectorThreadByClientId: удаляет клиента, глушит поток и убирает его из списка")
    void shutDownByClientId() {
        ComDataCollector target = collectorWithClient(CLIENT_ID, 0);
        when(target.isAlive()).thenReturn(false);
        ComDataCollector other = collectorWithClient(OTHER_CLIENT_ID, 1);
        when(other.isAlive()).thenReturn(true);
        service.addComDataCollector(target);
        service.addComDataCollector(other);

        service.shutDownComDataCollectorsThreadByClientId(CLIENT_ID);

        verify(target).removeDeviceFromComDataCollector(CLIENT_ID);
        verify(target).shutdown();
        assertEquals(1, service.getCurrentComConnectionsQuantity());
        assertSame(other, service.getComDataCollectors().get(0));
    }

    @Test
    @DisplayName("shutDownComDataCollectorThreadByClientId: неизвестный клиент — ничего не делаем")
    void shutDownUnknownClientIsNoop() {
        ComDataCollector other = collectorWithClient(OTHER_CLIENT_ID, 1);
        service.addComDataCollector(other);

        service.shutDownComDataCollectorsThreadByClientId(N_9999);

        verify(other, never()).shutdown();
        assertEquals(1, service.getCurrentComConnectionsQuantity());
    }

    @Test
    @DisplayName("closeUnusedComConnection: закрываются лишние потоки с хвоста списка")
    void closeUnusedClosesTail() {
        ComDataCollector first = collectorWithClient(CLIENT_ID, 0);
        ComDataCollector second = collectorWithClient(OTHER_CLIENT_ID, 1);
        ComDataCollector third = collectorWithClient(N_7003, 1);
        when(third.getComPort()).thenReturn(port1);
        service.addComDataCollector(first);
        service.addComDataCollector(second);
        service.addComDataCollector(third);

        service.closeUnusedComConnection(1);

        // Условие i > quantityTabs: при quantityTabs=1 закрывается только последний поток
        verify(third.getComPort()).closePort();
        verify(third).removeDeviceFromComDataCollector(2);
        verify(answerStorage).removeAnswersForTab(2);
        assertEquals(2, service.getCurrentComConnectionsQuantity());
    }

    // ------------------------------------------------------------------
    // createOrUpdateComDataCollector
    // ------------------------------------------------------------------

    @Test
    @DisplayName("createOrUpdate: неизвестный clientId — ошибка, поток не создаётся")
    void createOrUpdateRejectsUnknownClient() throws ConnectException {
        String result = service.createOrUpdateComDataCollector(state, N_9999, 0, 0, true, false, N_1000);

        assertTrue(result.contains("нет сохранённого состояния"));
        assertEquals(0, service.getCurrentComConnectionsQuantity());
    }

    @Test
    @DisplayName("createOrUpdate: существующий клиент с опросом — обновляем команду и задержку")
    void createOrUpdateExistingClientWithPolling() throws ConnectException {
        ComDataCollector existing = collectorWithClient(CLIENT_ID, 0);
        service.addComDataCollector(existing);

        String result = service.createOrUpdateComDataCollector(state, CLIENT_ID, 0, 0, true, false, N_1234);

        assertTrue(result.contains("существующему потоку"));
        verify(existing).setNeedPool(CLIENT_ID, true);
        verify(existing).setPoolDelay(N_1234);
        verify(existing).setTextToSendString("P>", "getTemp", CLIENT_ID);
        verify(existing, never()).sendOnce(anyString(), anyString(), anyInt(), anyBoolean());
    }

    @Test
    @DisplayName("createOrUpdate: кнопка — разовая отправка без включения опроса")
    void createOrUpdateExistingClientByButton() throws ConnectException {
        ComDataCollector existing = collectorWithClient(CLIENT_ID, 0);
        service.addComDataCollector(existing);

        service.createOrUpdateComDataCollector(state, CLIENT_ID, 0, 0, false, true, N_1000);

        verify(existing).sendOnce("P>", "getTemp", CLIENT_ID, false);
        verify(existing, never()).setNeedPool(CLIENT_ID, true);
    }

    @Test
    @DisplayName("createOrUpdate: остановка опроса существующего клиента")
    void createOrUpdateStopsExistingClient() throws ConnectException {
        ComDataCollector existing = collectorWithClient(CLIENT_ID, 0);
        service.addComDataCollector(existing);

        service.createOrUpdateComDataCollector(state, CLIENT_ID, 0, 0, false, false, N_1000);

        verify(existing).setNeedPool(CLIENT_ID, false);
    }

    @Test
    @DisplayName("createOrUpdate: новый клиент на уже используемом порту добавляется в существующий поток")
    void createOrUpdateAddsClientToCollectorByPort() throws ConnectException {
        ComDataCollector existing = mock(ComDataCollector.class);
        when(existing.getComPortForJCombo()).thenReturn(1);
        service.addComDataCollector(existing);

        String result = service.createOrUpdateComDataCollector(state, CLIENT_ID, 1, 0, true, false, N_1000);

        assertTrue(result.contains("Добавление вкладки к существующему потоку"));
        verify(existing).addDeviceToService(CLIENT_ID, "P>", "getTemp", false, true, N_1000);
    }

    @Test
    @DisplayName("createOrUpdate: новый поток — параметры берутся из состояния вкладки и передаются в конструктор")
    void createOrUpdateCreatesNewCollector() throws ConnectException {
        // Конструктор ComDataCollector подменяется: реальный открывает порт.
        // Порт берётся из единого снимка ComPort (мок), а не из нового экземпляра.
        when(comPort.getPort(0)).thenReturn(port0);
        AtomicReference<List<?>> constructorArgs = new AtomicReference<>();
        try (MockedConstruction<ComDataCollector> collectors = mockConstruction(ComDataCollector.class,
                     (mock, context) -> {
                         constructorArgs.set(context.arguments());
                         when(mock.getComPort()).thenReturn(port0);
                         when(mock.containClientId(anyInt())).thenReturn(true);
                     })) {

            String result = service.createOrUpdateComDataCollector(state, CLIENT_ID, 0, 0, true, false, N_1500);

            assertTrue(result.contains("создан новый поток"));
            assertEquals(1, collectors.constructed().size());
            ComDataCollector created = collectors.constructed().get(0);
            verify(created).setNeedPool(CLIENT_ID, true);
            verify(created).setLogFileStartedListener(null);
            assertEquals(1, service.getCurrentComConnectionsQuantity());

            List<?> args = constructorArgs.get();
            assertNotNull(args);
            assertEquals(N_10 + 1, args.size());
            assertSame(state, args.get(0));
            assertEquals("P>", args.get(2));
            assertEquals("getTemp", args.get(N_3));
            assertSame(port0, args.get(N_4));
            assertEquals(N_1500, args.get(N_5));
            assertEquals(false, args.get(N_6));
            assertEquals(CLIENT_ID, args.get(N_7));
            assertSame(service, args.get(N_8));
            assertSame(answerStorage, args.get(N_9));
            assertNotNull(args.get(10));
        }
    }
}
