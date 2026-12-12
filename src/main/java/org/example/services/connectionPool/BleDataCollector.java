package org.example.services.connectionPool;

import static org.example.services.utilites.MyUtilities.createDeviceByProtocol;

import java.net.ConnectException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntConsumer;

import lombok.Getter;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import org.example.core.MainLeftPanelStateCollection;
import org.example.protocols.device.SomeDevice;
import org.example.services.DeviceAnswer;
import org.example.services.loggers.DeviceLogger;
import org.example.services.loggers.PoolLogger;
import org.example.services.pooling.answers.AnswerStorage;
import org.example.services.pooling.answers.AnswerValues;
import org.example.services.properties.MyProperties;
import org.example.transport.ble.BleLink;

/**
 * Поток опроса одного BLE-соединения — аналог {@link ComDataCollector} для транспорта
 * {@link BleLink} (NUS). Несколько вкладок-клиентов могут делить одно устройство,
 * приём идёт событийно (уведомления GATT), отправка — блокирующая запись NUS.
 * <p>
 * Отличия от COM-версии: нет правил опроса ({@code ComRule}) и генерации ответов
 * ({@code Answerable}) — эти подсистемы остаются за COM; нет переоткрытия порта —
 * обрыв линка требует повторного подключения из GUI.
 */
@Slf4j
public class BleDataCollector implements Runnable  {
    private static final int N_3 = 3;
    private static final int N_50 = 50;

    private final BlePoolService parentService;
    private volatile IntConsumer logFileStartedListener;
    private final AnswerStorage answerStorage;
    private final MyProperties myProperties;

    @Getter
    private volatile boolean alive = true;
    @Getter
    private final AtomicInteger currentDirection = new AtomicInteger();
    @Getter
    private final AtomicBoolean collectorBusy = new AtomicBoolean(false);
    @Getter
    private final AtomicBoolean waitingForAnswer = new AtomicBoolean(false);

    private SomeDevice device;
    @Getter
    private final BleLink bleLink;

    @Getter
    private long poolDelay = 2000;
    private final ConcurrentHashMap<Integer, ClientData> clientsMap = new ConcurrentHashMap<>();
    private final ConcurrentLinkedQueue<ReceivedData> incomingMessages = new ConcurrentLinkedQueue<>();
    private volatile long requestTimestamp = 0;
    private static final long RESPONSE_TIMEOUT_MS = 1500;
    private volatile DeviceAnswer deviceAnswer;

    private final MainLeftPanelStateCollection collection;
    private final int clientId;

    private static class ReceivedData {
        final byte[] message;
        final boolean isResponseRequested;
        final long timestamp;

        ReceivedData(byte[] message, boolean isResponseRequested, long timestamp) {
            this.message = message;
            this.isResponseRequested = isResponseRequested;
            this.timestamp = timestamp;
        }
    }

    public BleDataCollector(MainLeftPanelStateCollection state, String protocolId,
                            String prefix, String command, BleLink link, int poolDelay,
                            boolean needLog, Integer clientId, BlePoolService parentService,
                            AnswerStorage answerStorage, MyProperties myProperties) throws ConnectException {
        if (protocolId == null || protocolId.isBlank() || command == null || prefix == null
                || link == null || clientId == null || state == null) {
            throw new ConnectException("Один из параметров BleDataCollector передан как null");
        }
        if (!link.isConnected()) {
            throw new ConnectException("BLE-соединение не открыто");
        }
        this.parentService = parentService;
        this.answerStorage = answerStorage;
        this.myProperties = myProperties;
        this.collection = state;
        this.clientId = clientId;
        this.bleLink = link;
        this.poolDelay = poolDelay;

        try {
            device = createDeviceByProtocol(protocolId, answerStorage);
            if (device == null) {
                throw new IllegalArgumentException("Не удалось создать устройство по протоколу " + protocolId);
            }
        }
        catch (RuntimeException e) {
            throw new ConnectException("Ошибка создания устройства BLE: " + e.getMessage());
        }

        clientsMap.put(clientId, new ClientData(clientId, needLog, false, prefix, command, null, poolDelay));
        currentDirection.set(clientId);
        bleLink.addDataListener(this::onFrameReceived);
        log.info("Создан BLE-поток опроса {} для клиента {}", bleLink.getDeviceAddress(), clientId);
    }

    /** Приём кадра из {@link BleLink} — кладём в очередь, обработка в потоке опроса. */
    private void onFrameReceived(byte[] frame) {
        if (frame != null && frame.length > 0) {
            incomingMessages.add(new ReceivedData(frame, waitingForAnswer.get(),
                    System.currentTimeMillis()));
        }
    }

    public int getClientsCount() {
        return clientsMap.size();
    }

    @Override
    public void run() {
        alive = true;
        Thread.currentThread().setName("Thread BLE Pool " + bleLink.getDeviceAddress());
        log.info("Запущен BLE-поток опроса для устройства {}", bleLink.getDeviceAddress());

        while ((!Thread.currentThread().isInterrupted()) && alive) {
            if (!clientsMap.isEmpty() && bleLink.isConnected()) {
                flopBusyFlag();
                processIncomingMessages();
                pollCommands();
                processIncomingMessages();
            }
            else {
                sleepSafely(N_50);
            }
        }
        log.info("BLE-поток опроса {} завершён", bleLink.getDeviceAddress());
    }

    private void processIncomingMessages() {
        while (!incomingMessages.isEmpty()) {
            ReceivedData data = incomingMessages.poll();
            if (data != null) {
                try {
                    saveReceivedByEvent(data.message, data.isResponseRequested, data.timestamp);
                }
                catch (Exception e) {
                    log.warn("Исключение при обработке входящего BLE-сообщения", e);
                }
            }
        }
    }

    private void flopBusyFlag() {
        if (((System.currentTimeMillis() - requestTimestamp) > RESPONSE_TIMEOUT_MS)
                || ((System.currentTimeMillis() - requestTimestamp) < 0)) {
            collectorBusy.set(false);
            waitingForAnswer.set(false);
        }
    }

    private void pollCommands() {
        for (ClientData client : clientsMap.values()) {
            if (client.needPool && (System.currentTimeMillis() - client.getMillisPrev()
                    > (client.millisInterval * N_3))) {
                waitingForAnswer.set(false);
                collectorBusy.set(false);
            }

            if (client.needPool && System.currentTimeMillis() - client.getMillisPrev()
                    > client.millisInterval && !waitingForAnswer.get()) {
                client.setMillisPrev(System.currentTimeMillis());
                log.info("BLE-опрос вкладки {} командой {}", client.clientId, client.getCommand());
                sendOnce(client.prefix, client.command, client.clientId, true);
            }
        }
    }

    public void sendOnce(String pref, String cmd, int tabId, boolean internal) {
        if (!internal && !containClientId(tabId)) {
            log.error("Попытка внешней отправки sendOnce для клиента, которого нет в BLE-потоке");
            return;
        }
        currentDirection.set(tabId);
        if (collectorBusy.get()) {
            log.info("BLE: пропущена отправка — канал занят предыдущей командой");
            return;
        }

        if (cmd == null || cmd.isEmpty()) {
            log.info("BLE: пропущена отправка — нет текста команды");
            return;
        }
        if (pref == null) {
            pref = "";
        }
        if (!bleLink.isConnected()) {
            log.warn("BLE: отправка при закрытом соединении {}", bleLink.getDeviceAddress());
            return;
        }

        waitingForAnswer.set(true);
        requestTimestamp = System.currentTimeMillis();

        String textToSend = pref + cmd;
        device.setCmdToSend(textToSend);
        byte[] endian = device.getStrEndian();
        byte[] buffer = new byte[textToSend.length() + endian.length];
        for (int i = 0; i < textToSend.length(); i++) {
            buffer[i] = (byte) textToSend.charAt(i);
        }
        System.arraycopy(endian, 0, buffer, textToSend.length(), endian.length);
        bleLink.sendRaw(buffer);

        deviceAnswer = new DeviceAnswer(LocalDateTime.now(), collection.getCommand(tabId), tabId, myProperties);
    }

    public void saveReceivedByEvent(byte[] message, boolean responseRequested, long receiveTimestamp) {
        if (message == null || message.length == 0) {
            log.warn("Пустое сообщение при попытке saveReceivedByEvent (BLE)");
            return;
        }
        if (device == null) {
            log.warn("Устройство не инициализировано при попытке saveReceivedByEvent (BLE)");
            return;
        }
        if (deviceAnswer == null || !responseRequested) {
            deviceAnswer = new DeviceAnswer(
                    LocalDateTime.ofInstant(Instant.ofEpochMilli(receiveTimestamp), ZoneId.systemDefault()),
                    "", currentDirection.get(), myProperties);
        }
        deviceAnswer.setAnswerReceivedBytes(message);

        if (responseRequested && collection != null && collection.containClientId(clientId)) {
            device.setCmdToSend(collection.getCommand(clientId));
            deviceAnswer.setAnswerSendBytes(collection.getRawCommand(clientId));
        }
        else {
            device.setCmdToSend(null);
            deviceAnswer.setRequestSendTime(
                    LocalDateTime.ofInstant(Instant.ofEpochMilli(receiveTimestamp), ZoneId.systemDefault()));
        }

        int tabDirection = clientId;
        device.setLastAnswer(message);

        try {
            deviceAnswer.setDeviceType(device);
        }
        catch (Exception e) {
            log.error("deviceAnswer.setDeviceType Exception {}", e.getMessage());
        }
        deviceAnswer.setAnswerReceivedTime(
                LocalDateTime.ofInstant(Instant.ofEpochMilli(receiveTimestamp), ZoneId.systemDefault()));

        String answer;
        try {
            device.parseData();
            answer = device.getAnswer();
            if (answer == null || answer.isEmpty()) {
                answer = new String(message, java.nio.charset.StandardCharsets.US_ASCII);
                log.info("BLE: пустой ответ после разбора, отправляю как есть: {}", answer.trim());
            }
        }
        catch (Exception e) {
            log.warn("Исключение при разборе BLE-ответа: {}", e.getMessage());
            answer = "Исключение во время разбора ответа внутри класса прибора";
        }

        deviceAnswer.setAnswerReceivedString(answer);
        if (device.getValues() != null) {
            if (device.getValues().getDirection() > 0) {
                tabDirection = device.getValues().getDirection();
            }
            deviceAnswer.setAnswerReceivedValues(device.getValues());
        }
        else {
            deviceAnswer.setAnswerReceivedValues(new AnswerValues(0));
        }

        deviceAnswer.setClientId(currentDirection.get());
        saveAndLogSome(deviceAnswer, tabDirection);
    }

    public void setNeedPool(int tabId, boolean needStatePool) {
        if (containClientId(tabId)) {
            clientsMap.get(tabId).needPool = needStatePool;
            log.info("Флаг опроса BLE-клиента {} изменён на {}", tabId, needStatePool);
        }
        else {
            log.warn("Невозможно изменить флаг опроса — клиента {} нет в BLE-потоке", tabId);
        }
    }

    public void shutdown() {
        log.info("BLE-поток опроса {} будет закрыт", bleLink.getDeviceAddress());
        clientsMap.clear();
        alive = false;
        bleLink.removeDataListener(this::onFrameReceived);
        bleLink.disconnect();
    }

    private void saveAndLogSome(DeviceAnswer answer, int tabId) {
        if (answer == null) {
            log.warn("Попытка сохранить null ответ (BLE)");
            return;
        }
        if (answer.getClientId() < 0) {
            log.warn("Попытка сохранить ответ с отрицательным номером вкладки (BLE)");
            return;
        }
        try {
            answerStorage.addAnswer(answer);
        }
        catch (Exception e) {
            log.error("Исключение при выполнении saveAndLogSome (BLE): {}", e.getMessage());
            return;
        }
        try {
            PoolLogger.getInstance().writeLine(answer);
        }
        catch (Exception e) {
            log.error("saveAndLogSome (PoolLogger) Exception {}", e.getMessage());
        }

        DeviceLogger deviceLogger;
        if (clientsMap.containsKey(tabId) && clientsMap.get(tabId).needLog) {
            deviceLogger = clientsMap.get(tabId).logger;
            if (deviceLogger == null) {
                String name = collection.getDevName(tabId);
                if (name == null || name.isEmpty()) {
                    name = String.valueOf(clientsMap.get(tabId).clientId);
                }
                clientsMap.get(tabId).logger = new DeviceLogger(name, myProperties);
                deviceLogger = clientsMap.get(tabId).logger;
                notifyLogFileStarted(tabId);
            }
            if (myProperties != null && myProperties.getNeedSyncSavingAnswer()) {
                parentService.getAnswerSaverLogger().doLog(answer, tabId,
                        PoolLogger.getInstance(), deviceLogger);
            }
            else if (deviceLogger != null) {
                try {
                    deviceLogger.writeLine(answer);
                }
                catch (Exception e) {
                    log.error("saveAndLogSome (DeviceLogger) Exception {}", e.getMessage());
                }
            }
        }
        waitingForAnswer.set(false);
    }

    public void setPoolDelay(int poolDelay) {
        for (ClientData client : clientsMap.values()) {
            client.setMillisInterval(poolDelay);
        }
        this.poolDelay = poolDelay;
        log.info("Новое значение задержки BLE-опроса {}", poolDelay);
    }

    public void setTextToSendString(String prf, String cmd, int tabId) {
        if (cmd == null || cmd.isEmpty()) {
            log.warn("Пустая команда (BLE)");
            return;
        }
        if (prf == null) {
            prf = "";
        }
        if (containClientId(tabId)) {
            clientsMap.get(tabId).prefix = prf;
            clientsMap.get(tabId).command = cmd;
            log.info("Команда BLE-опроса обновлена для вкладки {}", tabId);
        }
        else {
            log.info("Клиент с вкладкой {} не найден в BLE-потоке", tabId);
        }
    }

    public void setNeedLog(boolean bool, int tabId) {
        if (containClientId(tabId)) {
            clientsMap.get(tabId).needLog = bool;
        }
    }

    public boolean isNeedLog(int tabId) {
        if (containClientId(tabId)) {
            return clientsMap.get(tabId).needLog;
        }
        return false;
    }

    public boolean isNeedPool(int tabId) {
        if (containClientId(tabId)) {
            return clientsMap.get(tabId).needPool;
        }
        return false;
    }

    public boolean containClientId(int tabId) {
        return clientsMap.containsKey(tabId);
    }

    public void addDeviceToService(int tabId, String prf, String cmd, boolean needLog,
                                   boolean needPoolFlag, long poolDelayMs) {
        DeviceLogger deviceLogger = null;
        if (needLog) {
            deviceLogger = new DeviceLogger(tabId, myProperties);
        }
        clientsMap.put(tabId, new ClientData(tabId, needLog, needPoolFlag, prf, cmd,
                deviceLogger, poolDelayMs));
        if (deviceLogger != null) {
            notifyLogFileStarted(tabId);
        }
    }

    /** Удаляет вкладку-клиента из потока (при закрытии вкладки). */
    public void removeClient(int tabId) {
        if (containClientId(tabId)) {
            clientsMap.remove(tabId);
        }
    }

    public boolean isEmpty() {
        return clientsMap.isEmpty();
    }

    /** Закрывает BLE-соединение потока (корневая вкладка). */
    public String closeLink(int tabId) {
        if (!isRootThread(tabId)) {
            return "BLE-соединение " + bleLink.getDeviceAddress() + " занято другими вкладками. В управлении отказано";
        }
        if (bleLink.isConnected()) {
            bleLink.disconnect();
            return "BLE-соединение " + bleLink.getDeviceAddress() + " закрыто";
        }
        return "BLE-соединение " + bleLink.getDeviceAddress() + " уже было закрыто ранее";
    }

    public boolean isRootThread(Integer tabId) {
        for (ClientData client : clientsMap.values()) {
            if (!Objects.equals(client.clientId, tabId) && client.needPool) {
                log.warn("Найден другой активный клиент {} в BLE-потоке", client.clientId);
                return false;
            }
        }
        return true;
    }

    public DeviceLogger getLogger(int tabId) {
        if (clientsMap.containsKey(tabId)) {
            return clientsMap.get(tabId).logger;
        }
        return null;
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
            log.warn("Колбэк старта файла лога BLE-клиента {}: {}", tabId, e.getMessage());
        }
    }

    private void sleepSafely(long millis) {
        try {
            Thread.sleep(millis);
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** Данные вкладки-клиента (как {@code ComDataCollector.ClientData}). */
    public class ClientData {
        final int clientId;
        boolean needLog;
        boolean needPool;
        @Setter @Getter
        private long millisPrev;
        @Getter
        private long millisInterval;
        String prefix;
        @Getter
        private String command;
        DeviceLogger logger;

        public ClientData(int clientId, boolean needLog, boolean needPool, String prefix,
                          String command, DeviceLogger logger, long millisInterval) {
            this.clientId = clientId;
            this.needLog = needLog;
            this.needPool = needPool;
            this.prefix = prefix;
            this.command = command;
            this.logger = logger;
            this.millisInterval = millisInterval;
            this.millisPrev = System.currentTimeMillis() - millisInterval - millisInterval;
        }

        public void setMillisInterval(long millisInterval) {
            this.millisInterval = millisInterval;
        }

        public void setCommand(String command) {
            this.command = command;
        }
    }
}
