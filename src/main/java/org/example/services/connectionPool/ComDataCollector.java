package org.example.services.connectionPool;

import com.fazecast.jSerialComm.SerialPort;
import com.fazecast.jSerialComm.SerialPortDataListener;
import com.fazecast.jSerialComm.SerialPortEvent;
import lombok.Getter;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import org.example.gui.MainLeftPanelStateCollection;
import org.example.services.AnswerStorage;
import org.example.services.AnswerValues;
import org.example.services.DeviceAnswer;
import org.example.services.loggers.DeviceLogger;
import org.example.services.loggers.PoolLogger;
import org.example.device.ProtocolsList;
import org.example.device.*;
import org.example.services.rule.RuleStorage;
import org.example.services.rule.com.ComRule;
import org.example.services.transport.serial.ComPort;
import org.example.utilites.properties.MyProperties;

import java.io.ByteArrayOutputStream;
import java.net.ConnectException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.LockSupport;
import java.util.function.IntConsumer;

import static org.example.utilites.MyUtilities.createDeviceByProtocol;

@Slf4j
public class ComDataCollector implements Runnable{

    private final AnyPoolService parentService;//Родительский класс для получения единого для всех потомков объекта синхронизаци логирования.
    private volatile IntConsumer logFileStartedListener;
    private final AnswerStorage answerStorage;
    private final MyProperties myProperties = MyProperties.getInstance(); //Объект с параметрами для того, что бы определять тип логирования
    @Getter
    private volatile boolean alive = true; // Признак того, что поток жив (после введения Event всегда истина и сбрасывается в shutdown, раньше сбрасывался если нету клиентов у потока)
    @Getter
    private final AtomicInteger currentDirection = new AtomicInteger();
    @Getter
    private final AtomicBoolean comDataCollectorBusy = new AtomicBoolean(false);// Признак того, что текущее соединение по ком-порту занято
    @Getter
    private final AtomicBoolean comDataCollectorWaitingForAnswer = new AtomicBoolean(false);// Признак того, что текущее в ожидании ответа
    private SomeDevice device = null;//Объект устройства, содержащий особенности обработки команд. Задается на основе выбранного протоколаё
    @Getter
    private SerialPort comPort;//Объект, обслуживающий соединение по ком-порту. Библиотека fazecast.
    @Getter
    @Setter
    private SerialPortDataListener serialPortDataListener;//Объект EventListener, обрабатывающий входящие без запроса сообщения. Библиотека fazecast.
    @Getter
    private long poolDelay = 2000;//Задает переодичность отправки запросов в мс.
    private long millisPrev = System.currentTimeMillis() - (poolDelay * 100);//Обслуживание таймера в миллисекундах (основная переменная poolDelay).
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

    // Переиспользуемые буферы для handleDataAvailableEvent — избегаем аллокаций на каждый входящий пакет
    private final ByteArrayOutputStream reusableBuffer = new ByteArrayOutputStream(2049);
    private final byte[] reusableChunk = new byte[2049];

    private MainLeftPanelStateCollection collection;
    private int clientId;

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

    public ComDataCollector(MainLeftPanelStateCollection state, ProtocolsList protocol, String prefix, String command, SerialPort comPort, int poolDelay, boolean needLog, Integer clientId, AnyPoolService parentService, AnswerStorage answerStorage) throws ConnectException {
        super();
        this.parentService = parentService;
        this.answerStorage = answerStorage;
        if(protocol == null || command == null || prefix == null || comPort == null || clientId  == null || state == null){
            log.error("Один из параметров конструктора передан как null");
            return;
        }

        try {
            device = createDeviceByProtocol(protocol, comPort, answerStorage);
            if (device == null) {
                throw new IllegalArgumentException("Не удалось создать устройство");
            }
        }catch (RuntimeException e){
            log.error("Device in ComDataCollector creating ERROR" + e.getMessage());
        }

        this.comPort = comPort;
        this.clientId = clientId;
        log.info("getBaudRateValue " + state.getBaudRateValue(clientId) + "getDataBitsValue " +  state.getDataBitsValue(clientId)+ "getStopBitsValue " + state.getStopBitsValue(clientId)+ "getParityBitsValue " + state.getParityBitsValue(clientId));
        comPort.setComPortParameters(state.getBaudRateValue(clientId), state.getDataBitsValue(clientId), state.getStopBitsValue(clientId), state.getParityBitsValue(clientId));
        comPort.setComPortTimeouts(SerialPort.TIMEOUT_READ_SEMI_BLOCKING, device.getMillisReadLimit(), device.getMillisWriteLimit());
        comPort.openPort(device.getMillisReadLimit());
        if ( ! comPort.isOpen()) {
            throw new ConnectException("Порт: " + comPort.getSystemPortName() + ". Код ошибки: " + comPort.getLastErrorCode() + ". Системное положение порта:" + comPort.getPortLocation() + ". VendorID:" + comPort.getVendorID());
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
                eventTypes.put(SerialPort.LISTENING_EVENT_FIRMWARE_OVERRUN_ERROR, "LISTENING_EVENT_FIRMWARE_OVERRUN_ERROR");
                eventTypes.put(SerialPort.LISTENING_EVENT_FRAMING_ERROR, "LISTENING_EVENT_FRAMING_ERROR");
                eventTypes.put(SerialPort.LISTENING_EVENT_PARITY_ERROR, "LISTENING_EVENT_PARITY_ERROR");
                eventTypes.put(SerialPort.LISTENING_EVENT_SOFTWARE_OVERRUN_ERROR, "LISTENING_EVENT_SOFTWARE_OVERRUN_ERROR");
                eventTypes.put(SerialPort.LISTENING_EVENT_TIMED_OUT, "LISTENING_EVENT_TIMED_OUT");
                eventTypes.put(SerialPort.LISTENING_EVENT_RING_INDICATOR, "LISTENING_EVENT_RING_INDICATOR");
                eventTypes.put(SerialPort.LISTENING_EVENT_DATA_AVAILABLE, "LISTENING_EVENT_DATA_AVAILABLE");
                eventTypes.put(SerialPort.LISTENING_EVENT_DATA_RECEIVED, "LISTENING_EVENT_DATA_RECEIVED");
            }
            @Override
            public void serialEvent(SerialPortEvent event) {
                String eventName = eventTypes.getOrDefault(event.getEventType(), "UNKNOWN_EVENT");
                if(eventName != null && ! "LISTENING_EVENT_DATA_AVAILABLE".equalsIgnoreCase(eventName)){
                    log.warn("Найдено событие для слушателя порта " + eventName + " " + comPort.getSystemPortName());
                }

                if (event.getEventType() == SerialPort.LISTENING_EVENT_PORT_DISCONNECTED) {
                    comPort.closePort();
                } else if (event.getEventType() == SerialPort.LISTENING_EVENT_DATA_AVAILABLE) { // || event.getEventType() == SerialPort.LISTENING_EVENT_DATA_RECEIVED
                    //log.info("Найдено входящее сообщение");
                    handleDataAvailableEvent();
                }
            }
        };
    }

    public void handleDataAvailableEvent() {
        // Переиспользуемые буферы (reusableBuffer, reusableChunk) — без аллокаций
        int sizeLimit = 2048;
        long delay = 150L;
        if(device != null){
            if(device.getMillisReadLimit() != 0){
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
                incomingMessages.add(new ReceivedData(receivedBytes, comDataCollectorWaitingForAnswer.get(), System.currentTimeMillis()));
            }
        } catch (Exception e) {
            log.warn("Исключение в обработке данных из порта", e);
        }finally {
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
                } catch (Exception e) {
                    log.warn("Исключение при обработке входящего сообщения", e);
                }
            }
        }
    }

    public int getClientsCount() {
        return clientsMap.size();
    }

    public int getComPortForJCombo(){
        if(this.comPort == null) return 0;
        ComPort comPorts = new ComPort();
        return  comPorts.getComNumber(this.comPort);
    }

    @Override
    public void run() {
        alive = true;
        Thread.currentThread().setName("Thread Pool Tab " + comPort.getSystemPortName());
        log.info("Запущен поток опроса " + Thread.currentThread().getName() + " для вкладки порта " + comPort.getSystemPortName());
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
            }else{
                sleepSafely(50);
            }
        }
    }
    private boolean shouldPollBecauseTimer() {
        return System.currentTimeMillis() - millisPrev > 1;//Не зависит от частоты опроса
    }

    private void flopBusyFlag(){
        if(((System.currentTimeMillis() - requestTimestamp) > RESPONSE_TIMEOUT_MS) || ((System.currentTimeMillis() - requestTimestamp) < 0)){
            comDataCollectorBusy.set(false);
            comDataCollectorWaitingForAnswer.set(false);
        }
    }
    private void poolRules(){
        if(comDataCollectorWaitingForAnswer.get()){//Ожидаю ответ
            // in saveReceivedByEvent already executed parsing answer (currentComRul is not null -> currentComRule is waiting for anser -> currentComRule.processResponse())
            return;
        }
        for (ClientData client : clientsMap.values()) {
            //log.info("Во внутренней очереди устройств опрос по правилам для устройства clientId " + client.clientId + " командой " + client.command);
            RuleStorage ruleStorage = RuleStorage.getInstance();
            List<ComRule> rules = ruleStorage.getRulesForClient(client.clientId);
            if(rules == null){
                //log.warn("Для пользователя " + client.clientId + " нет правил для опроса");
                continue;
            }
            for (ComRule rule : rules) {
                if(rule == null) continue;
                if(!rule.isTimeForAction()){
                    log.info("Время НЕ наступило для правила " + rule.getRuleId() + " (" + rule.getDescription() + ")");
                    continue;
                }
                log.info("Время наступило для правила " + rule.getRuleId() + " (" + rule.getDescription() + ")");
                client.backupCurrentCommand();
                client.setCommand(rule.generateCommand());
                log.info("Sending to client {"+client.clientId+"}: {"+client.command+"}");
                sendOnce(client.prefix, client.command, client.clientId, true);

                if(rule.getNextPoolDelay() == 0){//Нужна обработка ответа
                    log.warn("Ожидание ответа на команду " + rule.getRuleId() + " (" + rule.getDescription() + ")");
                    rule.setWaitingForAnswer(true);
                    currentComRule = rule;
                    comDataCollectorWaitingForAnswer.set(true);
                }else{
                    log.warn("Отключаю ожидание ответа на команду " + rule.getRuleId() + " (" + rule.getDescription() + ")");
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
            if(client.needPool && (System.currentTimeMillis() - client.getMillisPrev() > (client.millisInterval * 3))){
                log.warn("Сброшен флаг ожидания ответа на команду по превышению времени ожидания");
                comDataCollectorWaitingForAnswer.set(false);
                log.warn("Сброшен флаг ожидания освобождения ком-порта по превышению времени ожидания");
                comDataCollectorBusy.set(false);
            }

            if(client.needPool && System.currentTimeMillis() - client.getMillisPrev() > client.millisInterval && !comDataCollectorWaitingForAnswer.get()) {
                client.setMillisPrev(System.currentTimeMillis());
                log.info("Во внутренней очереди устройств отправляю для устройства clientId " + client.clientId + " командой " + client.getCommand());

                sendOnce(client.prefix, client.command, client.clientId, true);
                comPort.addDataListener(serialPortDataListener);

            }
        }

    }

    private void waitForComDataCollectorBusy(int totalLimitMs) {
        if(totalLimitMs < 20) totalLimitMs = 20;
        long deadline = System.nanoTime() + (totalLimitMs * 1_000_000L);
        while (comDataCollectorBusy.get() && System.nanoTime() < deadline) {
            Thread.onSpinWait(); // JVM-подсказка: мы в busy-wait, ускоряет на современных CPU
            LockSupport.parkNanos(1_000_000L); // 1ms вместо 20ms — более точное ожидание
        }
    }

    private void sleepSafely(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            // Восстанавливаем флаг прерывания, чтобы верхний цикл (while (!isInterrupted())) мог его обработать и корректно завершить поток.
            // Без этого shutdown() через thread.interrupt() не сработает — поток будет спать вечно.
            Thread.currentThread().interrupt();
            log.warn("Произошла ошибка при попытке сна" + e.getMessage());
        }
    }
    public void sendOnce(String pref, String cmd, int clientId, boolean internal) {
        //log.info(" Начал отправку " + Thread.currentThread().getName() + " для клиента " + clientId);

        if( ! internal){
            if(! containClientId(clientId)){
                log.error(" Попытка отправки с внешнего вызова sendOnce для клиента, которого нет в потоке");
                return;
            }
        }
        currentDirection.set(clientId);


        if(internal){
            waitForComDataCollectorBusy(40);
        }else {
            waitForComDataCollectorBusy(60);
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
            try{
                isReopened = comPort.openPort();
            }catch (Exception e){
                log.warn("Исключение при попытке переоткрытия порта" + e.getMessage());
            }
            if( ! isReopened) {
                comDataCollectorBusy.set(false);
                return;
            }
        }
        comDataCollectorWaitingForAnswer.set(true);//Запрещаю следующую отправку
        requestTimestamp = System.currentTimeMillis();

        String textToSend = pref+cmd;
        device.setCmdToSend(pref+cmd);
        byte[] buffer = new byte[textToSend.length() + device.getStrEndian().length];
        for (int i = 0; i < textToSend.length(); i++) {
            buffer[i] = (byte) textToSend.charAt(i);
        }
        System.arraycopy(device.getStrEndian(), 0, buffer, textToSend.length() , device.getStrEndian().length);
        if(! device.isASCII()){
            if(collection.containClientId(clientId) && collection.getRawCommand(clientId) != null){
                //log.info("Отправляю сырую команду из состояния панели" + MyUtilities.bytesToHexString(collection.getRawCommand(clientId)));
                if(device instanceof NonAscii){
                    log.info("Выполняю setRawCommand с проверкой через device instanceof NonAscii");
                    ((NonAscii) device).setRawCommand(collection.getRawCommand(clientId));
                }
                comPort.writeBytes(collection.getRawCommand(clientId), collection.getRawCommand(clientId).length);
            }

        }else{
            comPort.writeBytes(buffer, buffer.length);
        }




        //log.info("Команда отправлена: " + collection.getPrefix(clientId)+collection.getCommand(clientId));
        deviceAnswer = new DeviceAnswer(LocalDateTime.now(),collection.getCommand(clientId),clientId);
        //log.info("Заготовка ответа создана ");
        if(!internal){
            comPort.addDataListener(serialPortDataListener);
        }
    }

    public void generateAnswerAndSend(byte[] message) {
        if(device instanceof Answerable){
            Answerable answerable = (Answerable) device;
            byte[] answer = answerable.generateAnswer(message);
            if(answer == null || answer.length == 0){
                return;
            }
            // Конвертация byte[] в String без аллокации StringBuilder на каждый вызов
            sendOnce("", new String(answer, java.nio.charset.StandardCharsets.US_ASCII), currentDirection.get(), false);
        }
    }
    public void saveReceivedByEvent(byte[] message, boolean responseRequested, long receiveTimestamp) {
        //log.info("saveReceivedByEvent вызван: responseRequested=" + responseRequested + ", message.length=" + (message != null ? message.length : "null") + ", device=" + (device != null ? "ok" : "null") + ", deviceAnswer=" + (deviceAnswer != null ? "ok" : "null"));
        if(message == null || message.length == 0){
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
        if(currentAnswer == null || !responseRequested){
            if(currentDirection == null || currentDirection.get() == 0){
                log.warn("Неверное значение currentDirection");
            }
            currentAnswer = new DeviceAnswer(LocalDateTime.ofInstant(Instant.ofEpochMilli(receiveTimestamp), ZoneId.systemDefault()), "", currentDirection.get());
            deviceAnswer = currentAnswer;
        }
        currentAnswer.setAnswerReceivedBytes(message);

        if(responseRequested) {
            if(currentComRule != null && currentComRule.isWaitingForAnswer()){
                currentComRule.setWaitingForAnswer(false);
                currentComRule.processResponse(message); //Передаю ответ от устроиства правилу, завершаю обработку ответа
                currentComRule.updateState();
                //ToDO client.backupCurrentCommand();
                return;
            }
            if(collection != null && collection.containClientId(clientId)){
                device.setCmdToSend(collection.getCommand(clientId));
                currentAnswer.setAnswerSendBytes(collection.getRawCommand(clientId));
            }else{
                log.warn("Collection null или не содержит clientId: " + clientId);
            }
        }else{
            device.setCmdToSend(null);
            currentAnswer.setRequestSendTime(LocalDateTime.ofInstant(Instant.ofEpochMilli(receiveTimestamp), ZoneId.systemDefault()));
        }

        int tabDirection = clientId;
        device.setLastAnswer(message);

        try{
            currentAnswer.setDeviceType(device);
        }catch (Exception e){
            log.error("deviceAnswer.setDeviceType Exception" + e.getMessage());
        }

        currentAnswer.setAnswerReceivedTime(LocalDateTime.ofInstant(Instant.ofEpochMilli(receiveTimestamp), ZoneId.systemDefault()));


        String answer = null;
        try{
            device.parseData();
            answer = device.getAnswer();
            if(answer == null || answer.isEmpty()){
                log.warn("ПУСТАЯ СТРОКА ОТВЕТА  ПЕРЕДАНА В ОБЪЕКТ ОТВЕТА метка времени в ответе" + currentAnswer.getAnswerReceivedTime() +
                        " количество полей в ответе " + currentAnswer.getFieldCount() +
                        " для строки от устройства [" + Arrays.toString(message) + "] ");
                answer = new String(message, java.nio.charset.StandardCharsets.US_ASCII);
                log.info("После коррекции " + answer);
            }
        }catch (Exception e){
            log.warn("Исключение во время разбора ответа внутри класса прибора" + e.getMessage());
            log.warn("Трасса:" + Arrays.toString(e.getStackTrace()));
            answer = "Исключение во время разбора ответа внутри класса прибора";
        }


        currentAnswer.setAnswerReceivedString(answer);

        if(device.getValues() != null){
            if(device.getValues().getDirection() > 0)
                tabDirection = device.getValues().getDirection();

            currentAnswer.setAnswerReceivedValues(device.getValues());
        }else{
            currentAnswer.setAnswerReceivedValues(new AnswerValues(0));
        }

        currentAnswer.setClientId(currentDirection.get());
        saveAndLogSome(currentAnswer, tabDirection);
    }

    public void setNeedPool (int clientId, boolean needStatePool){
        if(containClientId(clientId)) {
            clientsMap.get(clientId).needPool = needStatePool;
            log.info("Значение флага пороса для клиента " + clientId + " изменено на " + needStatePool);
        }else{
            log.warn("Значение флага пороса для клиента " + clientId + " невозможно изменить клиента нет в этом потоке ");
        }
    }

    public void shutdown(){
        log.info("Поток опроса " + Thread.currentThread().getName() + " будет закрыт");
        clientsMap.clear();
        alive = false;
        if(comPort != null){
            if(comPort.isOpen()){
                comPort.removeDataListener();
                comPort.flushIOBuffers();
                comPort.closePort();
            }
        }
    }


    private void saveAndLogSome(DeviceAnswer answer, int clientId){
        if(answer == null){
            log.warn("Попытка сохранить null ответ");
            return;
        }

        if(answer.getClientId() < 0){
            log.warn("Попытка сохранить ответ с отрицательным номером вкладки");
            return;
        }

        try {
            answerStorage.addAnswer(answer);
        }catch (Exception e){
            log.error("Исключение при выполнении saveAndLogSome" + e.getMessage());
            return;
        }

        try{
            PoolLogger.getInstance().writeLine(answer); //Sum log
        }catch (Exception e){
            log.error("saveAndLogSome Exception" + e.getMessage());
        }


        DeviceLogger deviceLogger;
        if(clientsMap.containsKey(clientId) && clientsMap.get(clientId).needLog) {
            deviceLogger = clientsMap.get(clientId).logger;
            if(deviceLogger == null){
                log.info("Логгер не был инициализирован ранее");
                //clientsMap.get(clientId).logger = new DeviceLogger(clientsMap.get(clientId).clientId, myProperties);
                String name = collection.getDevName(clientId);
                if(name == null || name.isEmpty()) {
                    name = String.valueOf(clientsMap.get(clientId).clientId);
                }
                clientsMap.get(clientId).logger = new DeviceLogger(name, myProperties);
                deviceLogger = clientsMap.get(clientId).logger;
                notifyLogFileStarted(clientId);
            }

            if(myProperties != null && myProperties.getNeedSyncSavingAnswer()){
                parentService.getAnswerSaverLogger().doLog(answer, clientId, PoolLogger.getInstance(), deviceLogger);
            }else{
                if(deviceLogger != null){
                    try{
                        deviceLogger.writeLine(answer);
                    }catch (Exception e){
                        log.error("saveAndLogSome Exception" + e.getMessage());
                    }

                }
            }
        }
        //log.info("Завершены все процессы логирования" + answer.toString() + " client " + clientId);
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
    public void setTextToSendString(String prf, String cmd, int clientId){
        if(cmd == null || cmd.isEmpty()){
            log.warn("Пустая команда");
            return;
        }
        if(prf == null ){
            log.info("Пустой префикс");
            prf = "";
        }

        if(containClientId(clientId)){
            clientsMap.get(clientId).prefix = prf;
            clientsMap.get(clientId).command = cmd;
            log.info("Значения команды и префикса обновлены в потоке опроса для вкладки устройства " + clientId);
        }else{
            log.info("Клиент с вкладкой " + clientId + " не найден");
        }
    }
    public String getTextToSensByTab(int clientId){
        if(containClientId(clientId)){
            return clientsMap.get(clientId).prefix + clientsMap.get(clientId).command;
        }
        return  null;
    }
    public void setNeedLog(boolean bool, int clientId){
        if(containClientId(clientId)){
            clientsMap.get(clientId).needLog = bool;
        }
        System.out.println("Значение записи в файл изменено на: " + bool + " для клиента " + clientId);
    }
    public boolean isNeedLog(int clientId){
        if(containClientId(clientId)){
            return clientsMap.get(clientId).needLog;
        }else{
            log.warn("Ошибка в поиске флага логирования для клиента " + clientId);
        }
        return false;
    }
    public boolean isNeedPool(int clientId){
        if(containClientId(clientId)){
            return clientsMap.get(clientId).needPool;
        }else{
            log.warn("Ошибка в поиске флага опроса для клиента " + clientId);
        }
        return false;
    }
    public boolean containClientId(int clientId){
        return clientsMap.containsKey(clientId);
    }

    public void addDeviceToService(int clientId, String prf, String cmd, boolean needLog, boolean needPoolFlag, long poolDelay) {
        log.info("Добавление клиента в поток " + clientId  + Thread.currentThread().getName());
        DeviceLogger deviceLogger = null;
        if(needLog){
            deviceLogger = new DeviceLogger(clientId,myProperties);
        }
        clientsMap.put(clientId, new ClientData(clientId, needLog, needPoolFlag, prf, cmd, deviceLogger, poolDelay));
        if (deviceLogger != null) {
            notifyLogFileStarted(clientId);
        }
    }

    public void removeDeviceFromComDataCollector(int clientId){ //Когда вкладка закрывается
        log.info("Удаление клиента из потока " + clientId  + Thread.currentThread().getName());
        if(containClientId(clientId))
            clientsMap.remove(clientId);
    }
    public boolean isEmpty(){
        return clientsMap.isEmpty();
    }

    public String closePort(int clientId) throws ConnectException {
        if(this.comPort == null){
            throw new ConnectException("Нет объекта порта в потоке опроса");
        }
        String forReturn;
        if(isRootThread(clientId)){
            if (this.comPort.isOpen()) {
                comPort.flushDataListener();
                comPort.removeDataListener();
                comPort.flushIOBuffers();
                comPort.closePort();
                forReturn = "Порт " + comPort.getSystemPortName() + " закрыт ";
            }else{
                forReturn = "Порт " + comPort.getSystemPortName() + " уже был закрыт ранее ";
            }
        }else{
            throw new ConnectException("Порт " + comPort.getSystemPortName() + " занят другими вкладками. В управленеии отказано");
        }
        return forReturn;
    }
    public String reopenPort(int clientId, MainLeftPanelStateCollection stateCollection){
        if(this.comPort == null){
            return "Нет объекта порта в потоке опроса";
        }
        String forReturn;
        if(isRootThread(clientId)){
            if (this.comPort.isOpen()) {
                comPort.flushDataListener();
                comPort.removeDataListener();
                comPort.flushIOBuffers();
                this.comPort.closePort();
                comPort.setComPortParameters(stateCollection.getBaudRateValue(clientId), stateCollection.getDataBits(clientId), stateCollection.getStopBits(clientId), stateCollection.getParityBitsValue(clientId), false);
                comPort.openPort();
                forReturn = "Порт " + comPort.getSystemPortName() + " переоткрыт ";
            } else {
                comPort.setComPortParameters(stateCollection.getBaudRateValue(clientId), stateCollection.getDataBits(clientId), stateCollection.getStopBits(clientId), stateCollection.getParityBitsValue(clientId), false);
                comPort.openPort();
                forReturn = "Порт " + comPort.getSystemPortName() + " открыт ";
            }
            if (comPort.isOpen()) {
                forReturn += "успешно";
            } else {
                forReturn += "с ошибкой " + comPort.getSystemPortName() + "! Код ошибки: " + comPort.getLastErrorCode();
            }
            return forReturn;
        }else{
            return "Порт " + comPort.getSystemPortName() + " занят другими вкладками. В управленеии отказано";
        }
    }
    public boolean isRootThread(Integer clientId) {
        for (ClientData client : clientsMap.values()) {
            if (!Objects.equals(client.clientId, clientId) && client.needPool) { //Если найден другой клиент с активным опросом
                log.warn("Найден " + client.clientId + " и " + clientId + " при этом у найденого " + client.needLog);
                return false;
            }
        }
        return true;
    }

    public void setLogFileStartedListener(IntConsumer listener) {
        this.logFileStartedListener = listener;
    }

    private void notifyLogFileStarted(int clientId) {
        IntConsumer listener = logFileStartedListener;
        if (listener == null) {
            return;
        }
        try {
            listener.accept(clientId);
        } catch (RuntimeException e) {
            log.warn("Колбэк старта файла лога клиента " + clientId + ": " + e.getMessage());
        }
    }

    public DeviceLogger getLogger(int clientId){
        if(clientsMap.containsKey(clientId)) {
            return clientsMap.get(clientId).logger;
        }
        return null;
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

        public ClientData(int clientId, boolean needLog, boolean needPool, String prefix, String command, DeviceLogger logger, long millisInterval) {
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

        public void backupCurrentCommand(){
           previousCommand = command;
        }

        public void restoreMainCommand(){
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

