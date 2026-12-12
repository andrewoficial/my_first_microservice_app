package org.example.services.connectionPool;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

import jakarta.annotation.PreDestroy;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.example.core.MainLeftPanelStateCollection;
import org.example.protocols.BuiltInProtocolFactory;
import org.example.services.pooling.answers.AnswerStorage;
import org.example.services.properties.MyProperties;
import org.example.services.pooling.behavior.sync.AnswerSaverSync;
import org.example.transport.ble.BleLink;
import org.example.transport.ble.BleTransportService;
import org.springframework.stereotype.Service;

/**
 * Реестр BLE-потоков опроса ({@link BleDataCollector}) — BLE-аналог подмножества
 * {@code AnyPoolService}. Подключение выполняется асинхронно (линк может
 * устанавливаться секунды), поэтому все методы не блокируют EDT: прогресс и
 * результат доставляются через {@link #setMessageListener(Consumer)}.
 */
@Service
@Slf4j
public class BlePoolService {
    private static final int N_3000 = 3000;
    private static final int N_30_000 = 30_000;

    private final ExecutorService thPool = Executors.newCachedThreadPool();
    private final BleTransportService bleTransportService;
    private final MainLeftPanelStateCollection stateCollection;
    @Getter
    private final AnswerSaverSync answerSaverLogger;
    private final AnswerStorage answerStorage;
    private final MyProperties properties;

    @Getter
    private final ArrayList<BleDataCollector> collectors = new ArrayList<>();
    private volatile Consumer<String> messageListener;
    private volatile IntConsumer logFileStartedListener;

    /** Последние сообщения подключения — их читает веб-карточка BLE. */
    private static final int MAX_MESSAGES = 200;
    private final java.util.concurrent.atomic.AtomicLong messageSequence =
            new java.util.concurrent.atomic.AtomicLong();
    private final java.util.concurrent.ConcurrentLinkedDeque<MessageLine> messages =
            new java.util.concurrent.ConcurrentLinkedDeque<>();

    public record MessageLine(long seq, String text) {
    }

    public BlePoolService(BleTransportService bleTransportService,
                          MainLeftPanelStateCollection stateCollection,
                          AnswerSaverSync answerSaverLogger,
                          AnswerStorage answerStorage,
                          MyProperties properties) {
        this.bleTransportService = bleTransportService;
        this.stateCollection = stateCollection;
        this.answerSaverLogger = answerSaverLogger;
        this.answerStorage = answerStorage;
        this.properties = properties;
    }

    /** Приёмник сообщений для GUI (ошибки/успехи подключения); вызывается не на EDT. */
    public void setMessageListener(Consumer<String> listener) {
        this.messageListener = listener;
    }

    public void setLogFileStartedListener(IntConsumer listener) {
        this.logFileStartedListener = listener;
        for (BleDataCollector collector : collectors) {
            collector.setLogFileStartedListener(listener);
        }
    }

    private void notify(String message) {
        long seq = messageSequence.incrementAndGet();
        messages.addLast(new MessageLine(seq, message));
        while (messages.size() > MAX_MESSAGES) {
            messages.pollFirst();
        }
        Consumer<String> listener = messageListener;
        if (listener != null) {
            try {
                listener.accept(message);
            }
            catch (RuntimeException e) {
                log.warn("BLE messageListener error: {}", e.getMessage());
            }
        }
    }

    /** Сообщения с номером больше {@code since}; старые ограничены {@link #MAX_MESSAGES}. */
    public List<MessageLine> messagesSince(long since) {
        List<MessageLine> result = new ArrayList<>();
        for (MessageLine line : messages) {
            if (line.seq() > since) {
                result.add(line);
            }
        }
        return List.copyOf(result);
    }

    public long lastMessageSeq() {
        return messageSequence.get();
    }

    public String lastMessage() {
        MessageLine last = messages.peekLast();
        return last == null ? null : last.text();
    }

    public BleDataCollector findCollectorByClientId(int clientId) {
        for (BleDataCollector collector : collectors) {
            if (collector.containClientId(clientId)) {
                return collector;
            }
        }
        return null;
    }

    /** Открыто ли BLE-соединение для вкладки (линк жив). */
    public boolean isOpen(int clientId) {
        BleDataCollector collector = findCollectorByClientId(clientId);
        return collector != null && collector.getBleLink().isConnected();
    }

    /**
     * Гарантирует BLE-поток для вкладки и применяет режим отправки.
     * Если вкладка уже в потоке с живым линком — как у COM: разовая отправка /
     * включение опроса / остановка. Иначе — асинхронное подключение с последующим
     * применением режима. Безопасно звать с EDT.
     */
    public void createOrUpdate(int clientId, String deviceAddress, int protocolIndex,
                               boolean pool, boolean isBtn, int poolDelay) {
        BleDataCollector existing = findCollectorByClientId(clientId);
        if (existing != null && existing.getBleLink().isConnected()) {
            applyMode(existing, clientId, pool, isBtn, poolDelay);
            return;
        }
        if (existing != null) {
            // линк мёртв — пересоздаём поток на новом подключении
            shutdownCollector(existing, clientId);
        }
        if (deviceAddress == null || deviceAddress.isBlank()) {
            notify("BLE: не выбрано устройство — выполните поиск и выберите устройство");
            return;
        }
        connectAsync(clientId, deviceAddress, protocolIndex, pool, isBtn, poolDelay);
    }

    /** Асинхронное подключение и создание потока опроса. */
    private void connectAsync(int clientId, String deviceAddress, int protocolIndex,
                              boolean pool, boolean isBtn, int poolDelay) {
        String protocolId = BuiltInProtocolFactory.idAt(protocolIndex);
        notify("BLE: подключение к " + deviceAddress + "…");
        thPool.submit(() -> {
            try {
                // скан и подключение конкурируют за радио — останавливаем скан заранее
                // (на фоновом потоке: stopScan блокирующий)
                bleTransportService.stopScan();
                BleLink link = bleTransportService.createLink();
                link.setDeviceAddress(deviceAddress);
                if (!link.connectByAddress(deviceAddress, N_30_000)) {
                    notify("BLE: не удалось подключиться к " + deviceAddress + ": "
                            + link.getLastError());
                    return;
                }
                String prefix = stateCollection.getPrefix(clientId);
                String command = stateCollection.getCommand(clientId);
                BleDataCollector collector = new BleDataCollector(stateCollection, protocolId,
                        prefix, command, link, poolDelay > 0 ? poolDelay : N_3000, false,
                        clientId, this, answerStorage, properties);
                collector.setLogFileStartedListener(logFileStartedListener);
                synchronized (collectors) {
                    collectors.add(collector);
                }
                thPool.submit(collector);
                applyMode(collector, clientId, pool, isBtn, poolDelay);
                notify("BLE: подключено " + deviceAddress
                        + (link.getDeviceName().isEmpty() ? "" : " (" + link.getDeviceName() + ")"));
                log.info("BLE-поток создан для клиента {} ({}), протокол {}", clientId,
                        deviceAddress, protocolId);
            }
            catch (Exception e) {
                log.error("Ошибка подключения BLE для клиента {}: {}", clientId, e.getMessage());
                notify("BLE: ошибка подключения: " + e.getMessage());
            }
        });
    }

    /** Режим отправки для вкладки внутри готового потока (как у COM-коллектора). */
    private void applyMode(BleDataCollector collector, int clientId, boolean pool,
                           boolean isBtn, int poolDelay) {
        if (pool || isBtn) {
            if (isBtn) {
                collector.sendOnce(stateCollection.getPrefix(clientId),
                        stateCollection.getCommand(clientId), clientId, false);
            }
            else {
                collector.setNeedPool(clientId, true);
                collector.setPoolDelay(poolDelay);
                collector.setTextToSendString(stateCollection.getPrefix(clientId),
                        stateCollection.getCommand(clientId), clientId);
            }
        }
        else {
            log.info("BLE: команда к остановке опроса для клиента {}", clientId);
            collector.setNeedPool(clientId, false);
        }
    }

    /** Разовая отправка команды в терминал вкладки. */
    public void sendOnce(int clientId, String prefix, String command) {
        BleDataCollector collector = findCollectorByClientId(clientId);
        if (collector == null) {
            log.warn("BLE-поток для клиента {} не найден, отправка невозможна", clientId);
            return;
        }
        collector.sendOnce(prefix, command, clientId, false);
    }

    public void setPoolDelay(int clientId, int poolDelay) {
        BleDataCollector collector = findCollectorByClientId(clientId);
        if (collector != null) {
            collector.setPoolDelay(poolDelay);
        }
    }

    public void toggleLog(int clientId, boolean needLog) {
        BleDataCollector collector = findCollectorByClientId(clientId);
        if (collector != null) {
            collector.setNeedLog(needLog, clientId);
        }
    }

    public void updateCommand(int clientId, String prefix, String command) {
        BleDataCollector collector = findCollectorByClientId(clientId);
        if (collector != null) {
            collector.setTextToSendString(prefix, command, clientId);
        }
    }

    public boolean isPolling(int clientId) {
        BleDataCollector collector = findCollectorByClientId(clientId);
        return collector != null && collector.isNeedPool(clientId);
    }

    /** Закрывает BLE-соединение вкладки и глушит поток опроса. */
    public String closeClient(int clientId) {
        BleDataCollector collector = findCollectorByClientId(clientId);
        if (collector == null) {
            return "Попытка закрыть BLE-соединение у несуществующего потока опроса";
        }
        String message = collector.closeLink(clientId);
        shutdownCollector(collector, clientId);
        log.info("BLE-соединение закрыто для клиента {}: {}", clientId, message);
        return message;
    }

    private void shutdownCollector(BleDataCollector collector, int clientId) {
        collector.removeClient(clientId);
        collector.shutdown();
        synchronized (collectors) {
            collectors.remove(collector);
        }
    }

    @PreDestroy
    public void shutdownAll() {
        synchronized (collectors) {
            for (BleDataCollector collector : new ArrayList<>(collectors)) {
                try {
                    collector.shutdown();
                }
                catch (RuntimeException e) {
                    log.warn("Ошибка завершения BLE-потока: {}", e.getMessage());
                }
            }
            collectors.clear();
        }
        thPool.shutdownNow();
    }
}
