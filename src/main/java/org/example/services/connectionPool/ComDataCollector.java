package org.example.services.connectionPool;

import static org.example.services.utilites.MyUtilities.createDeviceByProtocol;

import java.io.ByteArrayOutputStream;
import java.net.ConnectException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.LockSupport;
import java.util.function.IntConsumer;

import com.fazecast.jSerialComm.SerialPort;
import com.fazecast.jSerialComm.SerialPortDataListener;
import com.fazecast.jSerialComm.SerialPortEvent;
import lombok.Getter;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import org.example.core.MainLeftPanelStateCollection;
import org.example.plugins.api.ChannelSpec;
import org.example.plugins.api.DeviceCatalog;
import org.example.protocols.BuiltInCatalogFactory;
import org.example.protocols.device.Answerable;
import org.example.protocols.device.NonAscii;
import org.example.protocols.device.SomeDevice;
import org.example.services.DeviceAnswer;
import org.example.services.loggers.DeviceLogger;
import org.example.services.loggers.PoolLogger;
import org.example.services.pooling.answers.AnswerStorage;
import org.example.services.pooling.answers.AnswerValues;
import org.example.services.pooling.behavior.algorythms.RuleStorage;
import org.example.services.pooling.behavior.algorythms.serial.ComRule;
import org.example.services.properties.MyProperties;
import org.example.transport.serial.StringEndianList;

@Slf4j
public class ComDataCollector implements Runnable {
    private static final double D_100_0 = 100.0;
    private static final int N_HF = 0xFF;
    private static final long L_150 = 150L;
    private static final long L_1_000_000 = 1_000_000L;
    private static final int N_10 = 10;
    private static final int N_100 = 100;
    private static final int N_126 = 126;
    private static final int N_13 = 13;
    private static final int N_16 = 16;
    private static final int N_20 = 20;
    private static final int N_2048 = 2048;
    private static final int N_3 = 3;
    private static final int N_32 = 32;
    private static final int N_40 = 40;
    private static final int N_50 = 50;
    private static final int N_60 = 60;

    enum ProtocolContractMode {
        LEGACY,
        COMPARE,
        NEW
    }

    private final AnyPoolService parentService;
    // Родительский класс для получения единого для всех потомков объекта синхронизаци логирования.
    private volatile IntConsumer logFileStartedListener;
    private final AnswerStorage answerStorage;
    private final MyProperties myProperties;
    // Объект с параметрами для того, что бы определять тип логирования
    @Getter
    private volatile boolean alive = true;
    // Признак того, что поток жив (после введения Event всегда истина и сбрасывается в shutdown, раньше сбрасывался
    // если нету клиентов у потока)
    @Getter
    private final AtomicInteger currentDirection = new AtomicInteger();
    @Getter
    private final AtomicBoolean comDataCollectorBusy = new AtomicBoolean(false);
    // Признак того, что текущее соединение по ком-порту занято
    @Getter
    private final AtomicBoolean comDataCollectorWaitingForAnswer = new AtomicBoolean(false);
    // Признак того, что текущее в ожидании ответа
    private SomeDevice device = null;
    // Объект устройства, содержащий особенности обработки команд. Задается на основе выбранного протоколаё
    private final DeviceCatalog protocolCatalog; // read-only новый контракт (п.6); null если не поддерживается
    private final ProtocolContractMode protocolContractMode;
    private final String protocolId;
    @Getter
    private SerialPort comPort;//Объект, обслуживающий соединение по ком-порту. Библиотека fazecast.
    @Getter
    @Setter
    private SerialPortDataListener serialPortDataListener;
    // Объект EventListener, обрабатывающий входящие без запроса сообщения. Библиотека fazecast.
    @Getter
    private long poolDelay = 2000;//Задает переодичность отправки запросов в мс.
    private long millisPrev = System.currentTimeMillis() - (poolDelay * 100);
    // Обслуживание таймера в миллисекундах (основная переменная poolDelay).
    private final ConcurrentHashMap<Integer, ClientData> clientsMap = new ConcurrentHashMap<>();
    private final ConcurrentLinkedQueue<ReceivedData> incomingMessages = new ConcurrentLinkedQueue<>();
    private volatile long requestTimestamp = 0;
    private final long RESPONSE_TIMEOUT_MS = 1500; // Таймаут ожидания ответа
    // volatile гарантирует видимость, но не атомарность read-modify-write.
    // sendOnce() пишет deviceAnswer = new DeviceAnswer(...), а saveReceivedByEvent()
    // фиксирует ссылку в локальной переменной один раз и дальше работает с ней,
    // поэтому замена поля посреди разбора не разрывает ответ между объектами.
    private volatile DeviceAnswer deviceAnswer;
    private volatile ComRule currentComRule;
    /** Последняя отправленная строка (prefix+command) — для сравнения decode нового контракта. */
    private volatile String lastSentCommandText;
    /** Первое совпадение по каждой команде пишем в INFO, дальше — DEBUG, чтобы не залить лог. */
    private final Set<String> contractMatchLogged = ConcurrentHashMap.newKeySet();

    // Переиспользуемые буферы для handleDataAvailableEvent — избегаем аллокаций на каждый входящий пакет
    private final ByteArrayOutputStream reusableBuffer = new ByteArrayOutputStream(2049);
    private final byte[] reusableChunk = new byte[2049];

    private MainLeftPanelStateCollection collection;
    private int clientId;

    static ProtocolContractMode resolveProtocolContractMode() {
        String raw = System.getProperty("elephant.protocol.contract", "NEW");
        if (raw == null) {
            return ProtocolContractMode.LEGACY;
        }
        try {
            return ProtocolContractMode.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        }
        catch (IllegalArgumentException e) {
            log.warn("Unknown elephant.protocol.contract='{}', using LEGACY", raw);
            return ProtocolContractMode.LEGACY;
        }
    }

    // Вспомогательный класс для хранения входящих данных
    private static class ReceivedData {
        byte[] message;
        boolean isResponseRequested;
        long timestamp;

        ReceivedData(byte[] message, boolean isResponseRequested, long timestamp) {
            this.message = message;
            this.isResponseRequested = isResponseRequested;
            this.timestamp = timestamp;
        }
    }

    public ComDataCollector(MainLeftPanelStateCollection state, String protocolId, String prefix, String command,
        SerialPort comPort, int poolDelay, boolean needLog, Integer clientId, AnyPoolService parentService,
        AnswerStorage answerStorage, MyProperties myProperties) throws ConnectException {
        super();
        this.parentService = parentService;
        this.answerStorage = answerStorage;
        this.myProperties = myProperties;
        this.protocolId = protocolId;
        DeviceCatalog resolvedCatalog = BuiltInCatalogFactory.catalog(protocolId);
        if (resolvedCatalog == null && protocolId != null && protocolId.endsWith("-YAML")) {
            // YAML-плагины регистрируются отдельным реестром (plugins/*.yaml)
            resolvedCatalog = org.example.protocols.manifest.YamlProtocolRegistry.catalog(protocolId);
        }
        ProtocolContractMode requestedMode = resolveProtocolContractMode();
        if (requestedMode != ProtocolContractMode.LEGACY && resolvedCatalog == null) {
            log.info("Protocol contract mode {} requested, but no catalog for '{}'; using LEGACY path", requestedMode,
                protocolId);
            requestedMode = ProtocolContractMode.LEGACY;
        }
        this.protocolCatalog = resolvedCatalog;
        this.protocolContractMode = requestedMode;
        if (protocolId == null || protocolId.isBlank() || command == null || prefix == null || comPort == null ||
            clientId  == null || state == null) {
            log.error("Один из параметров конструктора передан как null");
            return;
        }

        try {
            device = createDeviceByProtocol(protocolId, comPort, answerStorage);
            if (device == null) {
                throw new IllegalArgumentException("Не удалось создать устройство");
            }
        }
        catch (RuntimeException e) {
            log.error("Device in ComDataCollector creating ERROR" + e.getMessage());
        }

        int endianIndex = state.getStringEndian(clientId);
        if (device != null && endianIndex >= 0 && endianIndex < StringEndianList.values().length) {
            device.setStrEndian(StringEndianList.values()[endianIndex]);
        }

        this.comPort = comPort;
        this.clientId = clientId;
        log.info("getBaudRateValue " + state.getBaudRateValue(clientId) + "getDataBitsValue " +
            state.getDataBitsValue(clientId) + "getStopBitsValue " +
            state.getStopBitsValue(clientId) + "getParityBitsValue " + state.getParityBitsValue(clientId));
        comPort.setComPortParameters(state.getBaudRateValue(clientId), state.getDataBitsValue(clientId),
            state.getStopBitsValue(clientId), state.getParityBitsValue(clientId));
        comPort.setComPortTimeouts(SerialPort.TIMEOUT_READ_SEMI_BLOCKING, device.getMillisReadLimit(),
            device.getMillisWriteLimit());
        comPort.openPort(device.getMillisReadLimit());
        log.info("Protocol contract mode={} protocol={} catalog={}", this.protocolContractMode, protocolId,
                this.protocolCatalog != null ? "present" : "absent");
        if ( ! comPort.isOpen()) {
            throw new ConnectException("Порт: " + comPort.getSystemPortName() + ". Код ошибки: " +
                comPort.getLastErrorCode() + ". Системное положение порта:" + comPort.getPortLocation() +
                ". VendorID:" + comPort.getVendorID());
        }
        this.clientId = clientId;
        this.collection = state;
        this.poolDelay = poolDelay;
        clientsMap.put(clientId, new ClientData(clientId, needLog, true, "", "", null, poolDelay));
        currentDirection.set(clientId);
        log.info("Set direction on opening port " + comPort.getSystemPortName() + " for client " + clientId);

        serialPortDataListener = new SerialPortDataListener() {
            @Override
            public int getListeningEvents() {
                return SerialPort.LISTENING_EVENT_DATA_AVAILABLE | SerialPort.LISTENING_EVENT_PORT_DISCONNECTED;
            }

            final Map<Integer, String> eventTypes = new HashMap<>();
            {
                eventTypes.put(SerialPort.LISTENING_EVENT_PORT_DISCONNECTED, "LISTENING_EVENT_PORT_DISCONNECTED");
                eventTypes.put(SerialPort.LISTENING_EVENT_BREAK_INTERRUPT, "LISTENING_EVENT_BREAK_INTERRUPT");
                eventTypes.put(SerialPort.LISTENING_EVENT_CARRIER_DETECT, "LISTENING_EVENT_CARRIER_DETECT");
                eventTypes.put(SerialPort.LISTENING_EVENT_FIRMWARE_OVERRUN_ERROR,
                    "LISTENING_EVENT_FIRMWARE_OVERRUN_ERROR");
                eventTypes.put(SerialPort.LISTENING_EVENT_FRAMING_ERROR, "LISTENING_EVENT_FRAMING_ERROR");
                eventTypes.put(SerialPort.LISTENING_EVENT_PARITY_ERROR, "LISTENING_EVENT_PARITY_ERROR");
                eventTypes.put(SerialPort.LISTENING_EVENT_SOFTWARE_OVERRUN_ERROR,
                    "LISTENING_EVENT_SOFTWARE_OVERRUN_ERROR");
                eventTypes.put(SerialPort.LISTENING_EVENT_TIMED_OUT, "LISTENING_EVENT_TIMED_OUT");
                eventTypes.put(SerialPort.LISTENING_EVENT_RING_INDICATOR, "LISTENING_EVENT_RING_INDICATOR");
                eventTypes.put(SerialPort.LISTENING_EVENT_DATA_AVAILABLE, "LISTENING_EVENT_DATA_AVAILABLE");
                eventTypes.put(SerialPort.LISTENING_EVENT_DATA_RECEIVED, "LISTENING_EVENT_DATA_RECEIVED");
            }
            @Override
            public void serialEvent(SerialPortEvent event) {
                String eventName = eventTypes.getOrDefault(event.getEventType(), "UNKNOWN_EVENT");
                if (eventName != null && ! "LISTENING_EVENT_DATA_AVAILABLE".equalsIgnoreCase(eventName)) {
                    log.warn("Найдено событие для слушателя порта " + eventName + " " + comPort.getSystemPortName());
                }

                if (event.getEventType() == SerialPort.LISTENING_EVENT_PORT_DISCONNECTED) {
                    comPort.closePort();
                }
                else if (event.getEventType() == SerialPort.LISTENING_EVENT_DATA_AVAILABLE) {
                // || event.getEventType() == SerialPort.LISTENING_EVENT_DATA_RECEIVED
                    //log.info("Найдено входящее сообщение");
                    handleDataAvailableEvent();
                }
            }
        };
    }

    public void handleDataAvailableEvent() {
        // Переиспользуемые буферы (reusableBuffer, reusableChunk) — без аллокаций
        int sizeLimit = N_2048;
        long delay = L_150;
        if (device != null) {
            if (device.getMillisReadLimit() != 0) {
                delay = device.getMillisReadLimit();
            }
        }

        try {
            reusableBuffer.reset();
            int dataAvailable = comPort.bytesAvailable();
            while (dataAvailable > 0) {
                int bytesRead = comPort.readBytes(reusableChunk, Math.min(reusableChunk.length, dataAvailable));
                reusableBuffer.write(reusableChunk, 0, bytesRead);
                if (reusableBuffer.size() >= sizeLimit) {
                    reusableBuffer.reset();
                    log.warn("Переполнение буффера при приёме данных, сделан сброс");
                    return;
                }
                sleepSafely(delay);//Нужно, что бы собрать посылку целиком, зависит от протокола
                dataAvailable = comPort.bytesAvailable();
            }

            byte[] receivedBytes = reusableBuffer.toByteArray();
            if (receivedBytes.length > 0) {
                incomingMessages.add(new ReceivedData(receivedBytes, comDataCollectorWaitingForAnswer.get(),
                    System.currentTimeMillis()));
            }
        }
        catch (Exception e) {
            log.warn("Исключение в обработке данных из порта", e);
        }
        finally {
            comDataCollectorBusy.set(false);
            comPort.addDataListener(serialPortDataListener);
        }
    }

    private void processIncomingMessages() {
        while (!incomingMessages.isEmpty()) {
            ReceivedData data = incomingMessages.poll();
            if (data != null) {
                try {
                    generateAnswerAndSend(data.message);
                    saveReceivedByEvent(data.message, data.isResponseRequested, data.timestamp);
                }
                catch (Exception e) {
                    log.warn("Исключение при обработке входящего сообщения", e);
                }
            }
        }
    }

    public int getClientsCount() {
        return clientsMap.size();
    }

    public int getComPortForJCombo() {
        if (this.comPort == null || parentService == null) return -1;
        return parentService.getComPortIndex(this.comPort);
    }

    @Override
    public void run() {
        alive = true;
        Thread.currentThread().setName("Thread Pool Tab " + comPort.getSystemPortName());
        log.info("Запущен поток опроса " + Thread.currentThread().getName() + " для вкладки порта " +
            comPort.getSystemPortName());
        millisPrev = System.currentTimeMillis() - (poolDelay * 2); // Инициализация таймера

        comPort.addDataListener(serialPortDataListener);
        log.info("Listener attached on run for " + comPort.getSystemPortName());

        while ((!Thread.currentThread().isInterrupted()) && alive) {
            if ( ! clientsMap.isEmpty() && shouldPollBecauseTimer()) {
                millisPrev = System.currentTimeMillis();

                flopBusyFlag();//Сброс занятости немного сомнительно, выглядит как костыль, но пока оставить
                processIncomingMessages();//Проверка наличия и обработка принятых данных

                poolRules();//Отправка команд, требующих ответа и меняющихся во времени
                processIncomingMessages();

                pollCommands();//Отправка одной и той же команды, введенной пользователем
                processIncomingMessages();
            }
            else {
                sleepSafely(N_50);
            }
        }
    }
    private boolean shouldPollBecauseTimer() {
        return System.currentTimeMillis() - millisPrev > 1;//Не зависит от частоты опроса
    }

    private void flopBusyFlag() {
        if (((System.currentTimeMillis() - requestTimestamp) > RESPONSE_TIMEOUT_MS) ||
            ((System.currentTimeMillis() - requestTimestamp) < 0)) {
            comDataCollectorBusy.set(false);
            comDataCollectorWaitingForAnswer.set(false);
        }
    }
    private void poolRules() {
        if (comDataCollectorWaitingForAnswer.get()) { //Ожидаю ответ
            // in saveReceivedByEvent already executed parsing answer (currentComRul is not null -> currentComRule is
            // waiting for anser -> currentComRule.processResponse())
            return;
        }
        for (ClientData client : clientsMap.values()) {
            // log.info("Во внутренней очереди устройств опрос по правилам для устройства clientId " + client.clientId +
            // " командой " + client.command);
            RuleStorage ruleStorage = RuleStorage.getInstance();
            List<ComRule> rules = ruleStorage.getRulesForClient(client.clientId);
            if (rules == null) {
                //log.warn("Для пользователя " + client.clientId + " нет правил для опроса");
                continue;
            }
            for (ComRule rule : rules) {
                if (rule == null) continue;
                if (!rule.isTimeForAction()) {
                    log.info("Время НЕ наступило для правила " + rule.getRuleId() + " (" + rule.getDescription() + ")");
                    continue;
                }
                log.info("Время наступило для правила " + rule.getRuleId() + " (" + rule.getDescription() + ")");
                client.backupCurrentCommand();
                client.setCommand(rule.generateCommand());
                log.info("Sending to client {" + client.clientId + "}: {" + client.command + "}");
                sendOnce(client.prefix, client.command, client.clientId, true);

                if (rule.getNextPoolDelay() == 0) { //Нужна обработка ответа
                    log.warn("Ожидание ответа на команду " + rule.getRuleId() + " (" + rule.getDescription() + ")");
                    rule.setWaitingForAnswer(true);
                    currentComRule = rule;
                    comDataCollectorWaitingForAnswer.set(true);
                }
                else {
                    log.warn("Отключаю ожидание ответа на команду " + rule.getRuleId() + " (" + rule.getDescription() +
                        ")");
                    client.restoreMainCommand();
                    comDataCollectorWaitingForAnswer.set(false);
                    comDataCollectorBusy.set(false);
                    currentComRule = null;
                }

            }
            comPort.addDataListener(serialPortDataListener);
        }

    }
    private void pollCommands() {
        for (ClientData client : clientsMap.values()) {
            if (client.needPool && (System.currentTimeMillis() - client.getMillisPrev() > (client.millisInterval *
                N_3))) {
                log.warn("Сброшен флаг ожидания ответа на команду по превышению времени ожидания");
                comDataCollectorWaitingForAnswer.set(false);
                log.warn("Сброшен флаг ожидания освобождения ком-порта по превышению времени ожидания");
                comDataCollectorBusy.set(false);
            }

            if (client.needPool && System.currentTimeMillis() - client.getMillisPrev() > client.millisInterval &&
                !comDataCollectorWaitingForAnswer.get()) {
                client.setMillisPrev(System.currentTimeMillis());
                log.info("Во внутренней очереди устройств отправляю для устройства clientId " + client.clientId +
                    " командой " + client.getCommand());

                sendOnce(client.prefix, client.command, client.clientId, true);
                comPort.addDataListener(serialPortDataListener);

            }
        }

    }

    private void waitForComDataCollectorBusy(int totalLimitMs) {
        if (totalLimitMs < N_20) totalLimitMs = N_20;
        long deadline = System.nanoTime() + (totalLimitMs * L_1_000_000);
        while (comDataCollectorBusy.get() && System.nanoTime() < deadline) {
            Thread.onSpinWait(); // JVM-подсказка: мы в busy-wait, ускоряет на современных CPU
            LockSupport.parkNanos(L_1_000_000); // 1ms вместо 20ms — более точное ожидание
        }
    }

    private void sleepSafely(long millis) {
        try {
            Thread.sleep(millis);
        }
        catch (InterruptedException e) {
            // Восстанавливаем флаг прерывания, чтобы верхний цикл (while (!isInterrupted())) мог его обработать и
            // корректно завершить поток.
            // Без этого shutdown() через thread.interrupt() не сработает — поток будет спать вечно.
            Thread.currentThread().interrupt();
            log.warn("Произошла ошибка при попытке сна" + e.getMessage());
        }
    }
    public void sendOnce(String pref, String cmd, int tabId, boolean internal) {
        //log.info(" Начал отправку " + Thread.currentThread().getName() + " для клиента " + tabId);

        if ( ! internal) {
            if (! containClientId(tabId)) {
                log.error(" Попытка отправки с внешнего вызова sendOnce для клиента, которого нет в потоке");
                return;
            }
        }
        currentDirection.set(tabId);

        if (internal) {
            waitForComDataCollectorBusy(N_40);
        }
        else {
            waitForComDataCollectorBusy(N_60);
        }

        if (comDataCollectorBusy.get()) {
            log.info("Прервал отправку. Слишком долгое ожидание освобождения порта") ;
            return;
        }

        comDataCollectorBusy.set(true);

        if (cmd == null || cmd.isEmpty()) {
            log.info("Прервал отправку. Нет текста команды");
            comDataCollectorBusy.set(false);
            return;
        }

        if (pref == null) {
            pref = "";
        }

        if (!comPort.isOpen()) {
            log.warn("Порт закрыт");
            boolean isReopened = false;
            try {
                isReopened = comPort.openPort();
            }
            catch (Exception e) {
                log.warn("Исключение при попытке переоткрытия порта" + e.getMessage());
            }
            if ( ! isReopened) {
                comDataCollectorBusy.set(false);
                return;
            }
        }
        comDataCollectorWaitingForAnswer.set(true);//Запрещаю следующую отправку
        requestTimestamp = System.currentTimeMillis();

        String textToSend = pref + cmd;
        lastSentCommandText = textToSend;
        device.setCmdToSend(pref + cmd);
        byte[] endian = device.getStrEndian();
        byte[] buffer = new byte[textToSend.length() + endian.length];
        for (int i = 0; i < textToSend.length(); i++) {
            buffer[i] = (byte) textToSend.charAt(i);
        }
        System.arraycopy(endian, 0, buffer, textToSend.length(), endian.length);
        // Бинарные протоколы отправляют rawCommand из панели, а не ASCII-поле:
        // каталоговый encode для них не применяется и не должен шуметь в логе.
        byte[] sendBuffer = device.isASCII() ? resolveSendBuffer(textToSend, buffer) : buffer;

        if (! device.isASCII()) {
            if (collection.containClientId(tabId) && collection.getRawCommand(tabId) != null) {
                // log.info("Отправляю сырую команду из состояния панели" +
                // MyUtilities.bytesToHexString(collection.getRawCommand(tabId)));
                if (device instanceof NonAscii) {
                    log.info("Выполняю setRawCommand с проверкой через device instanceof NonAscii");
                    ((NonAscii) device).setRawCommand(collection.getRawCommand(tabId));
                }
                comPort.writeBytes(collection.getRawCommand(tabId), collection.getRawCommand(tabId).length);
            }

        }
        else {
            comPort.writeBytes(sendBuffer, sendBuffer.length);
        }

        // Фиксируем именно отправленную команду: поле в GUI могли изменить,
        // пока ответ ещё не пришёл.
        deviceAnswer = new DeviceAnswer(LocalDateTime.now(), cmd, tabId, myProperties);
        //log.info("Заготовка ответа создана ");
        if (!internal) {
            comPort.addDataListener(serialPortDataListener);
        }
    }

    public void generateAnswerAndSend(byte[] message) {
        if (device instanceof Answerable) {
            Answerable answerable = (Answerable) device;
            byte[] answer = answerable.generateAnswer(message);
            if (answer == null || answer.length == 0) {
                return;
            }
            // Конвертация byte[] в String без аллокации StringBuilder на каждый вызов
            sendOnce("", new String(answer, java.nio.charset.StandardCharsets.US_ASCII), currentDirection.get(), false);
        }
    }
    public void saveReceivedByEvent(byte[] message, boolean responseRequested, long receiveTimestamp) {
        // log.info("saveReceivedByEvent вызван: responseRequested=" + responseRequested + ", message.length=" +
        // (message != null ? message.length : "null") + ", device=" + (device != null ? "ok" : "null") + ",
        // deviceAnswer=" + (deviceAnswer != null ? "ok" : "null"));
        if (message == null || message.length == 0) {
            log.warn("Пустое сообщение при попытке saveReceivedByEvent");
            return;
        }

        //log.info("Конвертация в массив завершена");
        if (device == null) {
            log.warn("Устройство не инициализировано при попытке saveReceivedByEvent");
            return;
        }
        // Снимок один раз: sendOnce() может заменить поле deviceAnswer посреди разбора,
        // но все записи ниже должны попасть в тот объект, с которым начали (баг №14).
        DeviceAnswer currentAnswer = deviceAnswer;
        if (currentAnswer == null || !responseRequested) {
            if (currentDirection == null || currentDirection.get() == 0) {
                log.warn("Неверное значение currentDirection");
            }
            currentAnswer = new DeviceAnswer(LocalDateTime.ofInstant(Instant.ofEpochMilli(receiveTimestamp),
                ZoneId.systemDefault()), "", currentDirection.get(), myProperties);
            deviceAnswer = currentAnswer;
        }
        currentAnswer.setAnswerReceivedBytes(message);

        if (responseRequested) {
            if (currentComRule != null && currentComRule.isWaitingForAnswer()) {
                currentComRule.setWaitingForAnswer(false);
                currentComRule.processResponse(message);
                // Передаю ответ от устроиства правилу, завершаю обработку ответа
                currentComRule.updateState();
                //ToDO client.backupCurrentCommand();
                return;
            }
            if (collection != null && collection.containClientId(clientId)) {
                // Разбираем ответ той командой, которая реально была отправлена,
                // а не той, что сейчас набрана в GUI.
                device.setCmdToSend(currentAnswer.getRequestSendString());
                // Для ASCII-устройств hex дампа берётся из текста команды: rawCommand
                // панели может содержать неактуальный бинарный кадр другой вкладки
                // (реальный случай COM9 2026-12-07: в дампе Mipex2 отображался кадр Dynament).
                if (!device.isASCII()) {
                    currentAnswer.setAnswerSendBytes(collection.getRawCommand(clientId));
                }
            }
            else {
                log.warn("Collection null или не содержит clientId: " + clientId);
            }
        }
        else {
            device.setCmdToSend(null);
            currentAnswer.setRequestSendTime(LocalDateTime.ofInstant(Instant.ofEpochMilli(receiveTimestamp),
                ZoneId.systemDefault()));
        }

        int tabDirection = clientId;
        device.setLastAnswer(message);

        try {
            currentAnswer.setDeviceType(device);
        }
        catch (Exception e) {
            log.error("deviceAnswer.setDeviceType Exception" + e.getMessage());
        }

        currentAnswer.setAnswerReceivedTime(LocalDateTime.ofInstant(Instant.ofEpochMilli(receiveTimestamp),
            ZoneId.systemDefault()));

        String answer = null;
        try {
            device.parseData();
            answer = device.getAnswer();
            if (answer == null || answer.isEmpty()) {
                log.warn("ПУСТАЯ СТРОКА ОТВЕТА  ПЕРЕДАНА В ОБЪЕКТ ОТВЕТА метка времени в ответе" +
                    currentAnswer.getAnswerReceivedTime() +
                        " количество полей в ответе " + currentAnswer.getFieldCount() +
                        " для строки от устройства [" + Arrays.toString(message) + "] ");
                answer = new String(message, java.nio.charset.StandardCharsets.US_ASCII);
                log.info("После коррекции " + answer);
            }
        }
        catch (Exception e) {
            log.warn("Исключение во время разбора ответа внутри класса прибора" + e.getMessage());
            log.warn("Трасса:" + Arrays.toString(e.getStackTrace()));
            answer = "Исключение во время разбора ответа внутри класса прибора";
        }

        currentAnswer.setAnswerReceivedString(answer);

        AnswerValues legacyValues = device.getValues();
        AnswerValues valuesToUse = legacyValues;
        if (protocolContractMode == ProtocolContractMode.NEW
                && protocolCatalog != null && protocolCatalog.usesCatalogDecode()
                && currentAnswer.getRequestSendString() != null) {
            String catalogCommandId = resolveCatalogCommandId(currentAnswer.getRequestSendString());
            CatalogDecodeResult catalogResult = catalogCommandId == null
                    ? null : decodeCatalogValues(catalogCommandId, message);
            AnswerValues catalogValues = catalogResult == null ? null : catalogResult.values;
            if (catalogValues != null && legacyValues != null
                    && !sameDecodedValues(catalogValues, legacyValues)) {
                logDecodeMismatch(protocolId, catalogCommandId, catalogValues, legacyValues);
                catalogValues = null;
            }
            if (catalogValues != null) {
                if (legacyValues != null && legacyValues.getDirection() > 0) {
                    catalogValues.setDirection(legacyValues.getDirection());
                }
                valuesToUse = catalogValues;
                if (!catalogResult.hasText) {
                    currentAnswer.setAnswerReceivedString(formatCatalogAnswer(catalogValues));
                }
                log.info("[contract:NEW] decode used protocol={} id='{}' channels={} text={}",
                        protocolId, catalogCommandId, catalogValues.getCounter(),
                        catalogResult.hasText);
            }
        }

        if (valuesToUse != null) {
            if (valuesToUse.getDirection() > 0) {
                tabDirection = valuesToUse.getDirection();
            }

            currentAnswer.setAnswerReceivedValues(valuesToUse);
        }
        else {
            currentAnswer.setAnswerReceivedValues(new AnswerValues(0));
        }

        compareContractDecode(message, legacyValues);

        currentAnswer.setClientId(currentDirection.get());
        saveAndLogSome(currentAnswer, tabDirection);
    }

    public void setNeedPool (int tabId, boolean needStatePool) {
        if (containClientId(tabId)) {
            clientsMap.get(tabId).needPool = needStatePool;
            log.info("Значение флага пороса для клиента " + tabId + " изменено на " + needStatePool);
        }
        else {
            log.warn("Значение флага пороса для клиента " + tabId +
                " невозможно изменить клиента нет в этом потоке ");
        }
    }

    public void shutdown() {
        log.info("Поток опроса " + Thread.currentThread().getName() + " будет закрыт");
        clientsMap.clear();
        alive = false;
        if (comPort != null) {
            if (comPort.isOpen()) {
                comPort.removeDataListener();
                comPort.flushIOBuffers();
                comPort.closePort();
            }
        }
    }

    private void saveAndLogSome(DeviceAnswer answer, int tabId) {
        if (answer == null) {
            log.warn("Попытка сохранить null ответ");
            return;
        }

        if (answer.getClientId() < 0) {
            log.warn("Попытка сохранить ответ с отрицательным номером вкладки");
            return;
        }

        try {
            answerStorage.addAnswer(answer);
        }
        catch (Exception e) {
            log.error("Исключение при выполнении saveAndLogSome" + e.getMessage());
            return;
        }

        try {
            PoolLogger.getInstance().writeLine(answer); //Sum log
        }
        catch (Exception e) {
            log.error("saveAndLogSome Exception" + e.getMessage());
        }

        DeviceLogger deviceLogger;
        if (clientsMap.containsKey(tabId) && clientsMap.get(tabId).needLog) {
            deviceLogger = clientsMap.get(tabId).logger;
            if (deviceLogger == null) {
                log.info("Логгер не был инициализирован ранее");
                //clientsMap.get(tabId).logger = new DeviceLogger(clientsMap.get(tabId).clientId, myProperties);
                String name = collection.getDevName(tabId);
                if (name == null || name.isEmpty()) {
                    name = String.valueOf(clientsMap.get(tabId).clientId);
                }
                clientsMap.get(tabId).logger = new DeviceLogger(name, myProperties);
                deviceLogger = clientsMap.get(tabId).logger;
                notifyLogFileStarted(tabId);
            }

            if (myProperties != null && myProperties.getNeedSyncSavingAnswer()) {
                parentService.getAnswerSaverLogger().doLog(answer, tabId, PoolLogger.getInstance(), deviceLogger);
            }
            else {
                if (deviceLogger != null) {
                    try {
                        deviceLogger.writeLine(answer);
                    }
                    catch (Exception e) {
                        log.error("saveAndLogSome Exception" + e.getMessage());
                    }

                }
            }
        }
        //log.info("Завершены все процессы логирования" + answer.toString() + " client " + tabId);
        //log.info("Завершены все процессы логирования");
        comDataCollectorWaitingForAnswer.set(false);
    }

    public void setPoolDelay(int poolDelay) {
        //ToDo легко разделить на индивидуальные интервалы
        for (ClientData client : clientsMap.values()) {
            client.setMillisInterval(poolDelay);
        }
        this.poolDelay = poolDelay;
        log.info("Новое значение задержки опроса " + poolDelay);
    }

    /** Меняет терминатор строки у устройства без переоткрытия COM-порта. */
    public void setStringEndian(StringEndianList endian) {
        if (device != null && endian != null) {
            device.setStrEndian(endian);
            lastSentCommandText = null;
            log.info("Терминатор строки изменён на {} для порта {}", endian,
                    comPort != null ? comPort.getSystemPortName() : "?");
        }
    }

    public void setTextToSendString(String prf, String cmd, int tabId) {
        if (cmd == null || cmd.isEmpty()) {
            log.warn("Пустая команда");
            return;
        }
        if (prf == null ) {
            log.info("Пустой префикс");
            prf = "";
        }

        if (containClientId(tabId)) {
            clientsMap.get(tabId).prefix = prf;
            clientsMap.get(tabId).command = cmd;
            log.debug("Значения команды и префикса обновлены в потоке опроса для вкладки устройства " + tabId);
        }
        else {
            log.info("Клиент с вкладкой " + tabId + " не найден");
        }
    }
    public String getTextToSensByTab(int tabId) {
        if (containClientId(tabId)) {
            return clientsMap.get(tabId).prefix + clientsMap.get(tabId).command;
        }
        return  null;
    }
    public void setNeedLog(boolean bool, int tabId) {
        if (containClientId(tabId)) {
            clientsMap.get(tabId).needLog = bool;
        }
        System.out.println("Значение записи в файл изменено на: " + bool + " для клиента " + tabId);
    }
    public boolean isNeedLog(int tabId) {
        if (containClientId(tabId)) {
            return clientsMap.get(tabId).needLog;
        }
        else {
            log.warn("Ошибка в поиске флага логирования для клиента " + tabId);
        }
        return false;
    }
    public boolean isNeedPool(int tabId) {
        if (containClientId(tabId)) {
            return clientsMap.get(tabId).needPool;
        }
        else {
            log.warn("Ошибка в поиске флага опроса для клиента " + tabId);
        }
        return false;
    }
    public boolean containClientId(int tabId) {
        return clientsMap.containsKey(tabId);
    }

    public void addDeviceToService(int tabId, String prf, String cmd, boolean needLog, boolean needPoolFlag,
        long poolDelayMs) {
        log.info("Добавление клиента в поток " + tabId  + Thread.currentThread().getName());
        DeviceLogger deviceLogger = null;
        if (needLog) {
            deviceLogger = new DeviceLogger(tabId,myProperties);
        }
        clientsMap.put(tabId, new ClientData(tabId, needLog, needPoolFlag, prf, cmd, deviceLogger, poolDelayMs));
        if (deviceLogger != null) {
            notifyLogFileStarted(tabId);
        }
    }

    public void removeDeviceFromComDataCollector(int tabId) { //Когда вкладка закрывается
        log.info("Удаление клиента из потока " + tabId  + Thread.currentThread().getName());
        if (containClientId(tabId)) {
            clientsMap.remove(tabId);
        }
    }
    public boolean isEmpty() {
        return clientsMap.isEmpty();
    }

    public String closePort(int tabId) throws ConnectException {
        if (this.comPort == null) {
            throw new ConnectException("Нет объекта порта в потоке опроса");
        }
        String forReturn;
        if (isRootThread(tabId)) {
            if (this.comPort.isOpen()) {
                comPort.flushDataListener();
                comPort.removeDataListener();
                comPort.flushIOBuffers();
                comPort.closePort();
                forReturn = "Порт " + comPort.getSystemPortName() + " закрыт ";
            }
            else {
                forReturn = "Порт " + comPort.getSystemPortName() + " уже был закрыт ранее ";
            }
        }
        else {
            throw new ConnectException("Порт " + comPort.getSystemPortName() +
                " занят другими вкладками. В управленеии отказано");
        }
        return forReturn;
    }
    public String reopenPort(int tabId, MainLeftPanelStateCollection stateCollection) {
        if (this.comPort == null) {
            return "Нет объекта порта в потоке опроса";
        }
        String forReturn;
        if (isRootThread(tabId)) {
            if (this.comPort.isOpen()) {
                comPort.flushDataListener();
                comPort.removeDataListener();
                comPort.flushIOBuffers();
                this.comPort.closePort();
                comPort.setComPortParameters(stateCollection.getBaudRateValue(tabId),
                    stateCollection.getDataBits(tabId), stateCollection.getStopBits(tabId),
                    stateCollection.getParityBitsValue(tabId), false);
                comPort.openPort();
                forReturn = "Порт " + comPort.getSystemPortName() + " переоткрыт ";
            }
            else {
                comPort.setComPortParameters(stateCollection.getBaudRateValue(tabId),
                    stateCollection.getDataBits(tabId), stateCollection.getStopBits(tabId),
                    stateCollection.getParityBitsValue(tabId), false);
                comPort.openPort();
                forReturn = "Порт " + comPort.getSystemPortName() + " открыт ";
            }
            if (comPort.isOpen()) {
                forReturn += "успешно";
            }
            else {
                forReturn += "с ошибкой " + comPort.getSystemPortName() + "! Код ошибки: " + comPort.getLastErrorCode();
            }
            return forReturn;
        }
        else {
            return "Порт " + comPort.getSystemPortName() + " занят другими вкладками. В управленеии отказано";
        }
    }
    public boolean isRootThread(Integer tabId) {
        for (ClientData client : clientsMap.values()) {
            if (!Objects.equals(client.clientId, tabId) &&
                client.needPool) { //Если найден другой клиент с активным опросом
                log.warn("Найден " + client.clientId + " и " + tabId + " при этом у найденого " + client.needLog);
                return false;
            }
        }
        return true;
    }

    public void setLogFileStartedListener(IntConsumer listener) {
        this.logFileStartedListener = listener;
    }

    private void notifyLogFileStarted(int tabId) {
        IntConsumer listener = logFileStartedListener;
        if (listener == null) {
            return;
        }
        try {
            listener.accept(tabId);
        }
        catch (RuntimeException e) {
            log.warn("Колбэк старта файла лога клиента " + tabId + ": " + e.getMessage());
        }
    }

    public DeviceLogger getLogger(int tabId) {
        if (clientsMap.containsKey(tabId)) {
            return clientsMap.get(tabId).logger;
        }
        return null;
    }

    // ===== Новый контракт (TODO п.6): безопасное сравнение/переключение =====

    /**
     * Best-effort сравнение/переключение encode-пути на новый каталог.
     * <ul>
     *   <li>{@code LEGACY} — ничего не делает;</li>
     *   <li>{@code COMPARE} — только пишет в лог совпадение/расхождение;</li>
     *   <li>{@code NEW} (по умолчанию) — отправляет кадр каталога, если каталог
     *       уверенно собрал команду, иначе откатывается на старый buffer.</li>
     * </ul>
     * Переопределяется системным свойством {@code -Delephant.protocol.contract=LEGACY|COMPARE|NEW}.
     * Исключения не покидают метод: старый путь остаётся страховкой.
     */
    private byte[] resolveSendBuffer(String commandText, byte[] legacyBuffer) {
        if (protocolContractMode == ProtocolContractMode.LEGACY || protocolCatalog == null || commandText == null) {
            return legacyBuffer;
        }
        try {
            CatalogEncodeResult encoded = encodeByCatalog(commandText);
            if (encoded == null) {
                log.debug("[contract:{}] нет каталога для команды '{}' (protocol={}) — legacy",
                        protocolContractMode, commandText, protocolId);
                return legacyBuffer;
            }
            byte[] catalogBuffer = withEndian(encoded.body,
                    device != null ? device.getStrEndian() : new byte[0]);
            boolean same = Arrays.equals(legacyBuffer, catalogBuffer);
            if (same) {
                if (contractMatchLogged.add("encode:" + encoded.commandId)) {
                    log.info("[contract:{}] encode совпал protocol={} id='{}' cmd='{}'",
                            protocolContractMode, protocolId, encoded.commandId, commandText);
                }
                else {
                    log.debug("[contract:{}] encode совпал protocol={} id='{}'",
                            protocolContractMode, protocolId, encoded.commandId);
                }
            }
            else {
                log.warn("[contract:{}] encode расходится protocol={} id='{}' cmd='{}' legacy={} catalog={}",
                        protocolContractMode, protocolId, encoded.commandId, commandText,
                        safeAscii(legacyBuffer), safeAscii(catalogBuffer));
            }
            if (protocolContractMode == ProtocolContractMode.NEW && encoded.confident) {
                return catalogBuffer;
            }
            return legacyBuffer;
        }
        catch (Exception e) {
            log.warn("[contract:{}] encode compare failed protocol={} cmd='{}': {} — legacy",
                    protocolContractMode, protocolId, commandText, e.toString());
            return legacyBuffer;
        }
    }

    /** @return null, если команда не распознана каталогом. */
    private CatalogEncodeResult encodeByCatalog(String commandText) {
        String trimmed = commandText == null ? "" : commandText.trim();
        if (trimmed.isEmpty()) {
            return null;
        }

        // Точный id команды (F, ginf, gcon, gdta, A, V, S, G ...) — запрос без аргументов.
        if (hasCatalogCommand(trimmed)) {
            return new CatalogEncodeResult(trimmed, protocolCatalog.codec().encode(trimmed, List.of()), true);
        }

        // Проводная форма BKM-4: "&A?" / "&A1" / "&S1500" / "&F?".
        if (trimmed.length() >= 2 && trimmed.charAt(0) == '&') {
            String letter = trimmed.substring(1, 2).toUpperCase(Locale.ROOT);
            if (hasCatalogCommand(letter)) {
                String tail = trimmed.substring(2).trim();
                if (tail.isEmpty() || "?".equals(tail)) {
                    return new CatalogEncodeResult(letter, protocolCatalog.codec().encode(letter, List.of()), true);
                }
                String digits = numericPart(tail);
                if (!digits.isEmpty()) {
                    return new CatalogEncodeResult(letter, protocolCatalog.codec().encode(letter, List.of(digits)),
                        true);
                }
            }
        }

        // "<id><числовой аргумент>" — например "ZERO2", "setConc 0225".
        for (org.example.plugins.api.CommandSpec spec : protocolCatalog.commands()) {
            String id = spec.id();
            if (id == null || id.isBlank()) {
                continue;
            }
            String key = id.trim();
            if (trimmed.length() < key.length()
                    || !trimmed.regionMatches(true, 0, key, 0, key.length())) {
                continue;
            }
            // Граница слова: "FMOD 0001" не должен сматчиться на префикс "F",
            // иначе аргументная команда уйдёт в чужой encode ("No args expected").
            if (Character.isLetter(trimmed.charAt(key.length()))) {
                continue;
            }
            String arg = trimmed.substring(key.length()).trim();
            if (arg.isEmpty() || "?".equals(arg)) {
                return new CatalogEncodeResult(id, protocolCatalog.codec().encode(id, List.of()), true);
            }
            String digits = numericPart(arg);
            if (!digits.isEmpty()) {
                return new CatalogEncodeResult(id, protocolCatalog.codec().encode(id, List.of(digits)), true);
            }
        }
        return null;
    }

    /**
     * Разбор ответа каталогом для протоколов, уже переведённых на новый путь
     * ({@link DeviceCatalog#usesCatalogDecode()}). Порядок каналов берётся из
     * каталога, поэтому значения не перемешиваются при смене команды.
     *
     * @return null, если каталог ответ не разобрал или в нём есть текст
     *         (такие протоколы пока остаются на legacy-разборе)
     */
    private CatalogDecodeResult decodeCatalogValues(String commandId, byte[] message) {
        Map<String, Object> decoded;
        try {
            decoded = protocolCatalog.codec().decode(commandId, message);
        }
        catch (Exception e) {
            log.warn("[contract:NEW] decode used failed protocol={} id='{}': {}",
                    protocolId, commandId, e.toString());
            return null;
        }
        if (decoded == null || decoded.isEmpty()) {
            return null;
        }

        List<ChannelSpec> ordered = new ArrayList<>();
        Set<String> used = new HashSet<>();
        for (ChannelSpec channel : protocolCatalog.channels()) {
            if (decoded.containsKey(channel.id())) {
                ordered.add(channel);
                used.add(channel.id());
            }
        }
        for (String id : decoded.keySet()) {
            if (!used.contains(id)) {
                ordered.add(new ChannelSpec(id, id, "", true));
            }
        }

        AnswerValues values = new AnswerValues(ordered.size());
        boolean hasText = false;
        for (ChannelSpec channel : ordered) {
            Object raw = decoded.get(channel.id());
            if (!channel.numeric()) {
                hasText = true;
                values.addValue(0.0, raw == null ? null : raw.toString());
                continue;
            }
            double numeric;
            if (raw instanceof Number number) {
                numeric = number.doubleValue();
            }
            else if (raw instanceof String text) {
                try {
                    numeric = Double.parseDouble(text.trim().replace(',', '.'));
                }
                catch (NumberFormatException e) {
                    return null;
                }
            }
            else {
                return null;
            }
            values.addValue(numeric, channel.unit());
        }
        return new CatalogDecodeResult(values, hasText);
    }

    /**
     * Страховка при переводе на {@code Codec.decode}: каталог используется,
     * только если он дал ровно те же значения и подписи, что и legacy-парсер.
     * Иначе (динамические команды вроде MMESU/LOG, текстовые каналы, неполная
     * карта каналов) остаёмся на legacy и не теряем данные.
     */
    private boolean sameDecodedValues(AnswerValues catalog, AnswerValues legacy) {
        int count = catalog.getCounter();
        if (count != legacy.getCounter()) {
            return false;
        }
        for (int i = 0; i < count; i++) {
            if (Double.compare(catalog.getValues()[i], legacy.getValues()[i]) != 0) {
                return false;
            }
            if (!Objects.equals(normalizeUnit(catalog.getUnits()[i]),
                    normalizeUnit(legacy.getUnits()[i]))) {
                return false;
            }
        }
        return true;
    }

    private static String normalizeUnit(String unit) {
        return unit == null || unit.isEmpty() ? null : unit;
    }

    private void logDecodeMismatch(String protoName, String commandId,
                                   AnswerValues catalog, AnswerValues legacy) {
        String key = "decode-mismatch:" + commandId;
        if (contractMatchLogged.add(key)) {
            log.warn("[contract:NEW] decode расходится с legacy protocol={} id='{}' "
                            + "legacyValues={} legacyUnits={} catalogValues={} catalogUnits={} — legacy",
                    protoName, commandId,
                    Arrays.toString(legacy.getValues()), Arrays.toString(legacy.getUnits()),
                    Arrays.toString(catalog.getValues()), Arrays.toString(catalog.getUnits()));
        }
        else {
            log.debug("[contract:NEW] decode расходится с legacy protocol={} id='{}' — legacy",
                    protoName, commandId);
        }
    }

    /** Формат строки для SumLog/UI, совместимый с Mipex/DVK: 2 знака у первого, дальше целые. */
    private static String formatCatalogAnswer(AnswerValues values) {
        StringBuilder formatted = new StringBuilder();
        for (int i = 0; i < values.getCounter(); i++) {
            double value = values.getValues()[i];
            if (i == 0) {
                formatted.append(Math.round(value * N_100) / D_100_0);
            }
            else {
                formatted.append(Math.round(value));
            }
            formatted.append('\t');
        }
        return formatted.toString();
    }

    /**
     * Сравнение разбора ответа старым прибором и каталогом. Ничего не меняет:
     * значения DeviceAnswer по-прежнему берутся из старого пути.
     */
    private void compareContractDecode(byte[] message, AnswerValues legacyValues) {
        if (protocolContractMode == ProtocolContractMode.LEGACY || protocolCatalog == null
                || message == null || message.length == 0) {
            return;
        }
        String commandId = resolveCatalogCommandId(lastSentCommandText);
        if (commandId == null) {
            log.debug("[contract:{}] decode: нет id команды для '{}' (protocol={})",
                    protocolContractMode, lastSentCommandText, protocolId);
            return;
        }
        try {
            Map<String, Object> decoded = protocolCatalog.codec().decode(commandId, message);
            if (decoded == null || decoded.isEmpty()) {
                log.warn("[contract:{}] decode пуст protocol={} id='{}' cmd='{}' answer={}",
                        protocolContractMode, protocolId, commandId, lastSentCommandText,
                        safeAscii(message));
                return;
            }
            int catalogCount = decoded.size() - (decoded.containsKey("value") ? 1 : 0);
            int legacyCount = legacyValues == null ? 0 : legacyValues.getValues().length;
            if (catalogCount != legacyCount) {
                log.warn("[contract:{}] decode число каналов не совпало protocol={} id='{}' "
                                + "legacy={} catalog={} data={}",
                        protocolContractMode, protocolId, commandId,
                        legacyCount, catalogCount, decoded);
                return;
            }
            if (contractMatchLogged.add("decode:" + commandId)) {
                log.info("[contract:{}] decode ok protocol={} id='{}' channels={} data={}",
                        protocolContractMode, protocolId, commandId, catalogCount, decoded);
            }
            else {
                log.debug("[contract:{}] decode ok protocol={} id='{}' channels={}",
                        protocolContractMode, protocolId, commandId, catalogCount);
            }
        }
        catch (Exception e) {
            log.warn("[contract:{}] decode failed protocol={} id='{}': {}",
                    protocolContractMode, protocolId, commandId, e.toString());
        }
    }

    private String resolveCatalogCommandId(String commandText) {
        if (commandText == null) {
            return null;
        }
        String trimmed = commandText.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        if (hasCatalogCommand(trimmed)) {
            return trimmed;
        }
        if (trimmed.length() >= 2 && trimmed.charAt(0) == '&') {
            String letter = trimmed.substring(1, 2).toUpperCase(Locale.ROOT);
            if (hasCatalogCommand(letter)) {
                return letter;
            }
        }
        for (org.example.plugins.api.CommandSpec spec : protocolCatalog.commands()) {
            String id = spec.id();
            if (id == null || id.isBlank()) {
                continue;
            }
            String key = id.trim();
            if (trimmed.length() >= key.length()
                    && trimmed.regionMatches(true, 0, key, 0, key.length())) {
                if (Character.isLetter(trimmed.charAt(key.length()))) {
                    continue; // "FMOD 0001" — это не "F" (см. encodeByCatalog)
                }
                return id;
            }
        }
        // Бинарные протоколы передают текст команды как hex-дамп отправленных
        // байтов ('10 13 06 10 1F 00 58') — сопоставляем кадр с encode каталога.
        byte[] sentFrame = parseHexFrame(trimmed);
        if (sentFrame != null) {
            return resolveCatalogCommandIdByFrame(protocolCatalog, sentFrame);
        }
        return null;
    }

    /**
     * Разбирает hex-дамп вида '10 13 06 10 1F 00 58' в байтовый кадр.
     * Текстовые команды (ASCII-протоколы) возвращаются как null: их токены
     * не являются парами hex-символов, такие строки обрабатываются
     * текстовым сопоставлением выше.
     */
    static byte[] parseHexFrame(String text) {
        if (text == null) {
            return null;
        }
        String[] tokens = text.trim().split("\\s+");
        // Кадры DLE-протоколов бывают нечётной длины (getVersion = 7 байт),
        // поэтому чётность не проверяем — защита текстовых команд в том,
        // что каждый токен обязан быть ровно двумя hex-символами.
        if (tokens.length < 2) {
            return null;
        }
        byte[] out = new byte[tokens.length];
        for (int i = 0; i < tokens.length; i++) {
            if (tokens[i].length() != 2) {
                return null;
            }
            try {
                out[i] = (byte) Integer.parseInt(tokens[i], N_16);
            }
            catch (NumberFormatException e) {
                return null;
            }
        }
        return out;
    }

    /**
     * Сопоставляет отправленный кадр с encode команд каталога без аргументов.
     * Команды с обязательными аргументами (например setConc со значением)
     * не сопоставляются — их ответы остаются на legacy-разборе.
     *
     * @return id команды каталога или null
     */
    static String resolveCatalogCommandIdByFrame(org.example.plugins.api.DeviceCatalog catalog,
                                                 byte[] sent) {
        if (catalog == null || sent == null || sent.length == 0) {
            return null;
        }
        for (org.example.plugins.api.CommandSpec spec : catalog.commands()) {
            String id = spec.id();
            if (id == null || id.isBlank()) {
                continue;
            }
            try {
                byte[] encoded = catalog.codec().encode(id, List.of());
                if (Arrays.equals(encoded, sent)) {
                    return id;
                }
            }
            catch (Exception ignored) {
                // сборка команды без аргументов невозможна — пропускаем
            }
        }
        return null;
    }

    private boolean hasCatalogCommand(String id) {
        for (org.example.plugins.api.CommandSpec spec : protocolCatalog.commands()) {
            if (spec.id().equals(id)) {
                return true;
            }
        }
        return false;
    }

    private static String numericPart(String raw) {
        StringBuilder digits = new StringBuilder();
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (Character.isDigit(c) || c == '-' || c == '.' || c == ',') {
                digits.append(c == ',' ? '.' : c);
            }
        }
        return digits.toString();
    }

    private static byte[] withEndian(byte[] body, byte[] endian) {
        if (endian == null || endian.length == 0) {
            return Arrays.copyOf(body, body.length);
        }
        byte[] out = new byte[body.length + endian.length];
        System.arraycopy(body, 0, out, 0, body.length);
        System.arraycopy(endian, 0, out, body.length, endian.length);
        return out;
    }

    private static String safeAscii(byte[] bytes) {
        if (bytes == null) {
            return "null";
        }
        StringBuilder sb = new StringBuilder();
        for (byte b : bytes) {
            int v = b & N_HF;
            if (v >= N_32 && v <= N_126) {
                sb.append((char) v);
            }
            else if (v == N_13) {
                sb.append("\\r");
            }
            else if (v == N_10) {
                sb.append("\\n");
            }
            else {
                sb.append(String.format("\\x%02X", v));
            }
        }
        return sb.toString();
    }

    private static final class CatalogDecodeResult {
        final AnswerValues values;
        final boolean hasText;

        private CatalogDecodeResult(AnswerValues values, boolean hasText) {
            this.values = values;
            this.hasText = hasText;
        }
    }

    private static final class CatalogEncodeResult {
        final String commandId;
        final byte[] body;
        final boolean confident;

        private CatalogEncodeResult(String commandId, byte[] body, boolean confident) {
            this.commandId = commandId;
            this.body = body;
            this.confident = confident;
        }
    }

    public class ClientData {
        int clientId;
        boolean needLog;
        boolean needPool;
        //log.info("Изменение времени последнего получения ответа");
        @Setter @Getter
        private long millisPrev;
        @Getter
        private long millisInterval;
        String prefix;
        @Getter
        private String command;
        DeviceLogger logger;
        private String previousCommand;

        public ClientData(int clientId, boolean needLog, boolean needPool, String prefix, String command,
            DeviceLogger logger, long millisInterval) {
            this.clientId = clientId;
            this.needLog = needLog;
            this.needPool = needPool;
            this.prefix = prefix;
            this.command = command;
            this.logger = logger;
            this.millisInterval = millisInterval;
            this.millisPrev = System.currentTimeMillis() - millisInterval - millisInterval;//Что бы был первый запуск
            previousCommand = command;
        }

        public void backupCurrentCommand() {
            previousCommand = command;
        }

        public void restoreMainCommand() {
            command = previousCommand;
        }
        public void setMillisInterval(long millisInterval) {
            log.info("Изменение интервала времени опроса");
            this.millisInterval = millisInterval;
        }

        public void setCommand(String command) {
            log.info("Изменение команды на " + command);
            this.command = command;
        }

        public void setDeviceLogger(DeviceLogger deviceLogger) {
            this.logger = deviceLogger;
        }

        public void setNeedPool(Boolean needPool) {
            this.needPool = needPool;
        }
    }
}

