package org.example.services.connectionPool;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import com.fazecast.jSerialComm.SerialPort;
import com.fazecast.jSerialComm.SerialPortEvent;
import org.example.core.MainLeftPanelState;
import org.example.core.MainLeftPanelStateCollection;
import org.example.services.DeviceAnswer;
import org.example.services.GraphDataRepository;
import org.example.services.loggers.PoolLogger;
import org.example.services.pooling.answers.AnswerStorage;
import org.example.services.properties.MyProperties;
import org.example.services.pooling.behavior.algorythms.RuleStorage;
import org.example.services.pooling.behavior.algorythms.serial.ComRule;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

/**
 * Сценарии живучести ComDataCollector — согласованы с автором (2026-11 - 29).
 *
 * Мок-порт ведёт себя как физический: у него есть состояние «кабель воткнут» (plugged)
 * и «порт открыт» (portOpen). Колбэк serialEvent вызывается тестом напрямую — так же,
 * как его вызвал бы jSerialComm, но детерминированно, без реальных таймингов.
 */
public class ComDataCollectorResilienceTest {

    private final MyProperties props = mock(MyProperties.class);
    private static final int N_100 = 100;
    private static final int N_2000 = 2000;
    private static final int N_3 = 3;
    private static final int N_300 = 300;
    private static final int N_3000 = 3000;
    private static final int N_4 = 4;
    private static final int N_6 = 6;

    private static final int CLIENT_ID = 1001;
    private static final int POOL_DELAY_MS = 200;

    private MainLeftPanelStateCollection state;
    private AnswerStorage storage;
    private SerialPort port;
    private ComDataCollector collector;
    private volatile ComDataCollector runningCollector; // тот, чей поток реально запущен
    private Thread pollThread;

    private volatile boolean plugged = true;   // «кабель воткнут в разъём»
    private volatile boolean portOpen = true;  // «порт открыт» на стороне мока
    private final AtomicInteger writeCount = new AtomicInteger();

    @BeforeEach
    void setUp() throws Exception {
        state = MainLeftPanelStateCollection.getInstance();
        state.clearCollection();
        state.addPairClientIdTabNumber(CLIENT_ID, 0);
        state.addOrUpdateIdState(CLIENT_ID, new MainLeftPanelState());

        storage = new AnswerStorage(new GraphDataRepository());

        port = mock(SerialPort.class);
        when(port.isOpen()).thenAnswer(inv -> portOpen);
        // Конструктор вызывает openPort(int) — порт в тестах всегда «открывается»
        when(port.openPort(anyInt())).thenAnswer(inv -> {
            portOpen = true;
            return true;
        });
        // sendOnce при закрытом порте вызывает openPort() — succeeds только если кабель воткнут
        when(port.openPort()).thenAnswer(inv -> {
            if (plugged) {
                portOpen = true;
                return true;
            }
            return false;
        });
        doAnswer(inv -> {
            portOpen = false;
            return true;
        }).when(port).closePort();
        when(port.bytesAvailable()).thenReturn(0);
        when(port.getSystemPortName()).thenReturn("COM_TEST");
        when(port.getLastErrorCode()).thenReturn(0);
        when(port.getPortLocation()).thenReturn("test-location");
        when(port.getVendorID()).thenReturn(0);
        when(port.writeBytes(any(byte[].class), anyInt())).thenAnswer(inv -> writeCount.incrementAndGet());

        collector = new ComDataCollector(state, "DEMO_PROTOCOL", "", "getTemp",
                port, POOL_DELAY_MS, false, CLIENT_ID, mock(AnyPoolService.class), storage, props);
        collector.setTextToSendString("", "getTemp", CLIENT_ID);
    }

    @AfterEach
    void tearDown() throws InterruptedException {
        if (runningCollector != null) {
            runningCollector.shutdown();
        }
        if (pollThread != null && pollThread.isAlive()) {
            pollThread.join(N_3000);
        }
        state.clearCollection();
    }

    private SerialPortEvent event(int eventType) {
        SerialPortEvent event = mock(SerialPortEvent.class);
        when(event.getEventType()).thenReturn(eventType);
        return event;
    }

    /** Прибор положил ответ в буфер порта — следующий serialEvent(DATA_AVAILABLE) его прочитает. */
    private void deliverResponse(byte[] data) {
        // Важно: первый вызов bytesAvailable отдаёт длину, последующие — 0,
        // иначе цикл чтения в handleDataAvailableEvent не завершится
        when(port.bytesAvailable()).thenReturn(data.length, 0);
        when(port.readBytes(any(byte[].class), anyInt())).thenAnswer(inv -> {
            byte[] buffer = inv.getArgument(0);
            int toRead = Math.min(buffer.length, data.length);
            System.arraycopy(data, 0, buffer, 0, toRead);
            return toRead;
        });
    }

    @Test
    @DisplayName("Сценарий 1: отключение девайса не валит опрос — после возврата порта опрос продолжается")
    void survivesDisconnectAndResumesAfterReplug() throws Exception {
        runningCollector = collector;
        pollThread = new Thread(collector, "ComDataCollector-resilience-test");
        pollThread.start();

        // 1. Опрос пошёл: команда ушла в порт
        await().atMost(N_3, TimeUnit.SECONDS).untilAsserted(() ->
                verify(port, atLeastOnce()).writeBytes(any(byte[].class), anyInt()));

        // 2. Прибор отвечает (задержка имитирует разброс времени ответа)
        Thread.sleep(N_100);
        deliverResponse("25.6".getBytes());
        collector.getSerialPortDataListener().serialEvent(event(SerialPort.LISTENING_EVENT_DATA_AVAILABLE));

        // Ответ разобран и сохранён в хранилище
        await().atMost(N_3, TimeUnit.SECONDS).untilAsserted(() ->
                assertNotNull(storage.getLastAnswerForTab(CLIENT_ID), "Ответ должен быть сохранён"));

        // 3. Девайс отключился
        plugged = false;
        portOpen = false;
        collector.getSerialPortDataListener().serialEvent(event(SerialPort.LISTENING_EVENT_PORT_DISCONNECTED));
        verify(port, atLeastOnce()).closePort();

        // 4. Опросный поток жив, порт закрыт. Важно: после последней отправки без ответа
        //    флаги держатся до RESPONSE_TIMEOUT_MS = 1500 мс (flopBusyFlag), и только после
        //    этого pollCommands снова зовёт sendOnce → идут попытки переоткрытия порта
        Thread.sleep(N_2000);
        assertTrue(pollThread.isAlive(), "Опросный поток не должен умирать при отключении девайса");
        assertFalse(portOpen, "Порт должен оставаться закрытым, пока кабель вынут");
        verify(port, atLeastOnce()).openPort();

        // 5. «Перетыкаем кабель»
        plugged = true;

        // 6. Опрос возобновился: новые записи в порт
        int writesBefore = writeCount.get();
        await().atMost(N_4, TimeUnit.SECONDS).untilAsserted(() ->
                assertTrue(writeCount.get() > writesBefore, "После возврата порта запись должна возобновиться"));
        assertTrue(pollThread.isAlive());

        // 7. Корректное завершение по shutdown
        collector.shutdown();
        pollThread.join(N_3000);
        assertFalse(pollThread.isAlive(), "После shutdown поток должен завершиться");
    }

    @Test
    @DisplayName("Сценарий 2: исключение при записи в порт не должно убивать опрос")
    @Disabled("Ожидаемо красный: sendOnce вызывается из pollCommands/poolRules без try-catch — " +
            "исключение из writeBytes убивает поток run(). Включить после добавления защиты пути записи")
    void writeExceptionDoesNotKillPollingLoop() throws Exception {
        // Первая запись бросает аппаратную ошибку, дальше порт работает нормально
        AtomicInteger throwsLeft = new AtomicInteger(1);
        when(port.writeBytes(any(byte[].class), anyInt())).thenAnswer(inv -> {
            if (throwsLeft.getAndDecrement() > 0) {
                throw new RuntimeException("Hardware failure (имитация ошибки записи)");
            }
            return writeCount.incrementAndGet();
        });

        runningCollector = collector;
        pollThread = new Thread(collector, "ComDataCollector-resilience-test");
        pollThread.start();

        // Ошибка записи случилась
        await().atMost(N_3, TimeUnit.SECONDS).until(() -> throwsLeft.get() == 0);

        // Опрос пережил ошибку: поток жив и снова пишет в порт
        await().atMost(N_4, TimeUnit.SECONDS).untilAsserted(() ->
                assertTrue(writeCount.get() >= 1, "После ошибки записи опрос должен продолжиться"));
        assertTrue(pollThread.isAlive(), "Опросный поток не должен умирать от исключения записи");
    }

    @Test
    @DisplayName("Сценарий 3: исключение при логировании (PoolLogger) не теряет ответ и сбрасывает флаг ожидания")
    void loggingExceptionDoesNotLoseAnswer() {
        // saveReceivedByEvent вызывается напрямую: MockedStatic потоково-локален,
        // а в реальном опросе PoolLogger дёргается из потока опроса
        try (MockedStatic<PoolLogger> pool = mockStatic(PoolLogger.class)) {
            PoolLogger brokenPoolLogger = mock(PoolLogger.class);
            pool.when(PoolLogger::getInstance).thenReturn(brokenPoolLogger);
            doThrow(new RuntimeException("Ошибка записи в общий лог"))
                    .when(brokenPoolLogger).writeLine(any(DeviceAnswer.class));

            assertDoesNotThrow(() ->
                    collector.saveReceivedByEvent("30.1".getBytes(), false, System.currentTimeMillis()));

            verify(brokenPoolLogger, times(1)).writeLine(any(DeviceAnswer.class));
        }

        // Ответ был сохранён ДО вызова логгера — при падении логирования он не потерян
        assertNotNull(storage.getLastAnswerForTab(CLIENT_ID), "Ответ не должен теряться при ошибке логирования");
        // Защита дошла до конца saveAndLogSome: флаг ожидания сброшен — опрос продолжится без паузы
        assertFalse(collector.getComDataCollectorWaitingForAnswer().get(),
                "После ошибки логирования флаг ожидания должен быть сброшен");
    }

    @Test
    @DisplayName("Сценарий 4: исключение при сохранении ответа не убивает опросный цикл")
    void storageExceptionDoesNotKillPollingLoop() throws Exception {
        AnswerStorage throwingStorage = mock(AnswerStorage.class);
        doThrow(new RuntimeException("База данных недоступна"))
                .when(throwingStorage).addAnswer(any(DeviceAnswer.class));

        int otherClient = CLIENT_ID + 1;
        state.addPairClientIdTabNumber(otherClient, 1);
        state.addOrUpdateIdState(otherClient, new MainLeftPanelState());
        ComDataCollector collector2 = new ComDataCollector(state, "DEMO_PROTOCOL", "", "getTemp",
                port, POOL_DELAY_MS, false, otherClient, mock(AnyPoolService.class), throwingStorage, props);
        collector2.setTextToSendString("", "getTemp", otherClient);

        runningCollector = collector2;
        pollThread = new Thread(collector2, "storage-exception-test");
        pollThread.start();
        await().atMost(N_3, TimeUnit.SECONDS).untilAsserted(() ->
                verify(port, atLeastOnce()).writeBytes(any(byte[].class), anyInt()));

        // Прибор отвечает → saveAndLogSome → addAnswer бросает исключение — цикл должен выжить
        deliverResponse("31.0".getBytes());
        collector2.getSerialPortDataListener().serialEvent(event(SerialPort.LISTENING_EVENT_DATA_AVAILABLE));
        await().atMost(N_3, TimeUnit.SECONDS).untilAsserted(() ->
                verify(throwingStorage, atLeastOnce()).addAnswer(any(DeviceAnswer.class)));

        // Известная особенность (документируем): ранний return после ошибки addAnswer не сбрасывает
        // waitingForAnswer — следующая отправка возможна только после RESPONSE_TIMEOUT_MS (1.5 с)
        await().atMost(N_6, TimeUnit.SECONDS).untilAsserted(() ->
                assertTrue(writeCount.get() >= 2, "Опрос должен продолжиться после ошибки сохранения"));
        assertTrue(pollThread.isAlive(), "Опросный поток не должен умирать от исключения сохранения");
    }

    @Test
    @DisplayName("Сценарий 5: исключение в петле правил (poolRules) не должно убивать опрос")
    @Disabled("Ожидаемо красный: poolRules не защищён — исключение из rule.generateCommand() " +
            "распространяется до run() и убивает поток. Включить после зонтичной защиты цикла опроса")
    void ruleExceptionDoesNotKillPollingLoop() throws Exception {
        ComRule brokenRule = mock(ComRule.class);
        when(brokenRule.isTimeForAction()).thenReturn(true);
        when(brokenRule.getRuleId()).thenReturn("RULE-BROKEN");
        when(brokenRule.generateCommand()).thenThrow(new RuntimeException("Сломанное правило (имитация)"));
        RuleStorage.getInstance().registryRule(CLIENT_ID, brokenRule);

        try {
            runningCollector = collector;
            pollThread = new Thread(collector, "rule-exception-test");
            pollThread.start();

            await().atMost(N_3, TimeUnit.SECONDS).until(pollThread::isAlive);
            Thread.sleep(N_300); // несколько оборотов цикла — правило успевает сработать

            assertTrue(pollThread.isAlive(), "Опросный поток не должен умирать от исключения в правиле");
        }
        finally {
            RuleStorage.getInstance().unRegistryRule(CLIENT_ID, brokenRule);
        }
    }
}
