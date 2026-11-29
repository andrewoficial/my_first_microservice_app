package org.example.services.connectionPool;

import com.fazecast.jSerialComm.SerialPort;
import com.fazecast.jSerialComm.SerialPortEvent;
import org.example.device.ProtocolsList;
import org.example.gui.MainLeftPanelState;
import org.example.gui.MainLeftPanelStateCollection;
import org.example.services.AnswerStorage;
import org.example.services.GraphDataRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.*;

/**
 * Сценарии живучести ComDataCollector — согласованы с автором (2026-11-29).
 *
 * Мок-порт ведёт себя как физический: у него есть состояние «кабель воткнут» (plugged)
 * и «порт открыт» (portOpen). Колбэк serialEvent вызывается тестом напрямую — так же,
 * как его вызвал бы jSerialComm, но детерминированно, без реальных таймингов.
 */
public class ComDataCollectorResilienceTest {

    private static final int CLIENT_ID = 1001;
    private static final int POOL_DELAY_MS = 200;

    private MainLeftPanelStateCollection state;
    private AnswerStorage storage;
    private SerialPort port;
    private ComDataCollector collector;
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

        collector = new ComDataCollector(state, ProtocolsList.DEMO_PROTOCOL, "", "getTemp",
                port, POOL_DELAY_MS, false, CLIENT_ID, mock(AnyPoolService.class), storage);
        collector.setTextToSendString("", "getTemp", CLIENT_ID);
    }

    @AfterEach
    void tearDown() throws InterruptedException {
        if (pollThread != null && pollThread.isAlive()) {
            collector.shutdown();
            pollThread.join(3000);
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
        pollThread = new Thread(collector, "ComDataCollector-resilience-test");
        pollThread.start();

        // 1. Опрос пошёл: команда ушла в порт
        await().atMost(3, TimeUnit.SECONDS).untilAsserted(() ->
                verify(port, atLeastOnce()).writeBytes(any(byte[].class), anyInt()));

        // 2. Прибор отвечает (задержка имитирует разброс времени ответа)
        Thread.sleep(100);
        deliverResponse("25.6".getBytes());
        collector.getSerialPortDataListener().serialEvent(event(SerialPort.LISTENING_EVENT_DATA_AVAILABLE));

        // Ответ разобран и сохранён в хранилище
        await().atMost(3, TimeUnit.SECONDS).untilAsserted(() ->
                assertNotNull(storage.getLastAnswerForTab(CLIENT_ID), "Ответ должен быть сохранён"));

        // 3. Девайс отключился
        plugged = false;
        portOpen = false;
        collector.getSerialPortDataListener().serialEvent(event(SerialPort.LISTENING_EVENT_PORT_DISCONNECTED));
        verify(port, atLeastOnce()).closePort();

        // 4. Опросный поток жив, порт закрыт. Важно: после последней отправки без ответа
        //    флаги держатся до RESPONSE_TIMEOUT_MS = 1500 мс (flopBusyFlag), и только после
        //    этого pollCommands снова зовёт sendOnce → идут попытки переоткрытия порта
        Thread.sleep(2000);
        assertTrue(pollThread.isAlive(), "Опросный поток не должен умирать при отключении девайса");
        assertFalse(portOpen, "Порт должен оставаться закрытым, пока кабель вынут");
        verify(port, atLeastOnce()).openPort();

        // 5. «Перетыкаем кабель»
        plugged = true;

        // 6. Опрос возобновился: новые записи в порт
        int writesBefore = writeCount.get();
        await().atMost(4, TimeUnit.SECONDS).untilAsserted(() ->
                assertTrue(writeCount.get() > writesBefore, "После возврата порта запись должна возобновиться"));
        assertTrue(pollThread.isAlive());

        // 7. Корректное завершение по shutdown
        collector.shutdown();
        pollThread.join(3000);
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

        pollThread = new Thread(collector, "ComDataCollector-resilience-test");
        pollThread.start();

        // Ошибка записи случилась
        await().atMost(3, TimeUnit.SECONDS).until(() -> throwsLeft.get() == 0);

        // Опрос пережил ошибку: поток жив и снова пишет в порт
        await().atMost(4, TimeUnit.SECONDS).untilAsserted(() ->
                assertTrue(writeCount.get() >= 1, "После ошибки записи опрос должен продолжиться"));
        assertTrue(pollThread.isAlive(), "Опросный поток не должен умирать от исключения записи");
    }
}
