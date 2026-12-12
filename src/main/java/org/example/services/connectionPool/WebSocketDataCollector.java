package org.example.services.connectionPool;

import java.io.IOException;
import java.net.ConnectException;
import java.net.URI;
import java.time.LocalDateTime;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.example.core.MainLeftPanelStateCollection;
import org.example.protocols.device.SomeDevice;
import org.example.protocols.vega.VEGA_WAN;
import org.example.services.DeviceAnswer;
import org.example.services.loggers.DeviceLogger;
import org.example.services.loggers.PoolLogger;
import org.example.services.pooling.answers.AnswerStorage;
import org.example.services.properties.MyProperties;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.client.WebSocketClient;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.handler.TextWebSocketHandler;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

@Slf4j
public class WebSocketDataCollector implements Runnable {
    private static final long L_100 = 100L;
    private static final int N_20 = 20;
    private static final int N_40 = 40;
    private static final int N_5 = 5;
    private static final int N_60 = 60;
    private static final int N_99 = 99;

    private final MyProperties myProperties;
    // Объект с параметрами для того, что бы определять тип логирования
    @Getter
    private volatile boolean alive = true;
    // Признак того, что поток жив (после введения Event всегда истина и сбрасывается в shutdown, раньше сбрасывался
    // если нету клиентов у потока)
    @Getter
    private final AtomicInteger currentDirection = new AtomicInteger();
    @Getter
    public final AtomicBoolean webSocketDataCollectorBusy = new AtomicBoolean(false);
    // Признак того, что текущее соединение по ком-порту занято
    private SomeDevice device = null;
    // Объект устройства, содержащий особенности обработки команд. Задается на основе выбранного протоколаё

    @Getter
    private String token; //ToDo переделать в коллекцию токенов

    private String url;
    @Getter
    private WebSocketClient client;//Объект, обслуживающий соединение. Библиотека springframework. web. socket. client.
    @Getter
    private WebSocketSession session;
    // Объект, обслуживающий соединение с авторизацией. Библиотека springframework. web. socket. client.
//    @Setter
// private ArrayList<WebSocketListener> listeners = new ArrayList<>();//Объект EventListener, обрабатывающий входящие
// без запроса сообщения. Библиотека fazecast.
    @Getter
    private long poolDelay = 2000;//Задает переодичность отправки запросов в мс.
    private long millisPrev = System.currentTimeMillis() - (poolDelay * 100);
    // Обслуживание таймера в миллисекундах (основная переменная poolDelay).
    private final ConcurrentHashMap<Integer, WebSocketDataCollector.ClientData> clientsMap = new ConcurrentHashMap<>();
    private volatile DeviceAnswer deviceAnswer;

    private volatile boolean responseRequested = false;
    private volatile long requestTimestamp = 0;
    private final long RESPONSE_TIMEOUT_MS = 3000;  // Таймаут ожидания ответа
    private int clientId;
    private DataUpdateListener listener;
    private volatile Consumer<Runnable> uiDispatcher = Runnable::run;
    private final AnswerStorage answerStorage;

    public WebSocketDataCollector(VEGA_WAN protocol, String url, int poolDelay, boolean needLog, Integer clientId,
        DataUpdateListener handleDataUpdate, AnswerStorage answerStorage, MyProperties myProperties) throws ConnectException  {
        super();
        this.listener = handleDataUpdate;
        this.answerStorage = answerStorage;
        this.myProperties = myProperties;
        ObjectMapper objectMapper = new ObjectMapper();
        ObjectNode message = objectMapper.createObjectNode();
        message.put("clientId", "sys");
        message.put("action", "creating_run");
        message.put("data", "start creating obj poo srv");

        handleIncomingData(message);

        if (protocol == null || clientId  == null ) {
            log.error("Один из параметров конструктора передан как null");
            return;
        }
        device = protocol;
        WebSocketHttpHeaders headers = new WebSocketHttpHeaders();
        client = new StandardWebSocketClient();

        String defUrl = "ws://127.0.0.1:8002";
        if (url == null || url.isEmpty()) {
            this.url = defUrl;
        }
        else {
            this.url = url;
        }
        this.clientId = clientId;
        // log.warn("getBaudRateValue " + state.getBaudRateValue(clientId) + "getDataBitsValue " +
        // state.getDataBitsValue(clientId)+ "getStopBitsValue " + state.getStopBitsValue(clientId)+ "getParityBitsValue
        // " + state.getParityBitsValue(clientId));

        try {
            openSession();
            if (session.isOpen()) {
                log.info("Подключение установлено");
            }
            else {
                log.info("Подключение установить не удалось");
            }

        }
        catch (Exception e) {
            log.info("Ошибка при подключении к сокету" + e.getMessage());
            //throw new ConnectException("Адрес: " + url + ". Код ошибки: " + e.getMessage());
        }

        this.clientId = clientId;
        this.poolDelay = poolDelay;
        clientsMap.put(clientId, new WebSocketDataCollector.ClientData(clientId, needLog, true, "", "", null));

    }
    private void messageToGui(String a, String b, String c, JsonNode rootNode) {

        handleIncomingData(rootNode);

    }

    private void openSession() throws ExecutionException, InterruptedException {
        WebSocketHttpHeaders headers = new WebSocketHttpHeaders();

        class MyTextWebSocketHandler extends TextWebSocketHandler  {
            @Override
            protected void handleTextMessage(WebSocketSession wsSession, TextMessage message) throws Exception {
                handleDataAvailableEvent(message);
            }
        }
        log.info("Начинаю подключение" + url);

        session = client.execute(new MyTextWebSocketHandler(), headers, URI.create(url)).get();

    }
    private void handleDataAvailableEvent(TextMessage message) throws Exception {
        // Получаем ответ от сервера
        String payload = message.getPayload();
        log.info("Получен ответ от сервера: " + payload);
        ObjectMapper objectMapper = new ObjectMapper(); // Создаем или используем существующий ObjectMapper

        try {
             // 2. Проверка на пустоту
            if (payload == null || payload.trim().isEmpty()) {
                log.warn("Пустое сообщение");
                return;
            }

            // 3. Парсим JSON
            JsonNode rootNode = objectMapper.readTree(payload);

            // 4. Проверяем, что это JSON-объект
            if (!rootNode.isObject()) {
                log.warn("Сообщение не является JSON-объектом");
                return;
            }

            // 6. Передаем данные в обработчик
            messageToGui(null, null, null, rootNode);

        }
        catch (Exception e) {
            log.error("Неожиданная ошибка: " + e.getMessage(), e);
        }

        if (responseRequested && (System.currentTimeMillis() - requestTimestamp) < RESPONSE_TIMEOUT_MS) {
            log.info("Получен ожидаемый ответ");
            saveReceivedByEvent(payload, true);
            responseRequested = false;
            log.info("Завершена обработка ожидаемых данных (ответа)");
        }
        else {
            log.info("Получены неожиданные данные: " + payload);
            saveReceivedByEvent(payload, false);
            log.info("Завершена обработка неожиданных данных. responseRequested " + responseRequested +
                " requestTimestamp " + requestTimestamp);
        }

    }

    public int getClientsCount() {
        return clientsMap.size();
    }

    @Override
    public void run() {
        alive = true;
        Thread.currentThread().setName("Thread Pool Tab " + url);
        log.info("Запущен поток опроса " + Thread.currentThread().getName() + " для вкладки веб-сокета " + url);
        millisPrev = System.currentTimeMillis() - (poolDelay * 2); // Инициализация таймера
        while ((!Thread.currentThread().isInterrupted()) && alive) {
            if ( ! clientsMap.isEmpty() && shouldPollBecauseTimer()) {
                millisPrev = System.currentTimeMillis();
                pollCommands();
            }
            else {
                sleepSafely(Math.min(poolDelay / N_5, L_100));
            }
        }
    }

    private boolean shouldPollBecauseTimer() {
        return System.currentTimeMillis() - millisPrev > poolDelay;
    }

    private void pollCommands() {
        millisPrev = System.currentTimeMillis();
        for (WebSocketDataCollector.ClientData wsClient : clientsMap.values()) {
            if (wsClient.needPool) {
                // log.info("Во внутренней очереди устройств отправляю для устройства clientId " + wsClient.clientId + "
                // командой " + wsClient.command);
                //sendOnce(wsClient.command, wsClient.clientId, true);
            }
        }
    }

    private void waitForWebSocketDataCollectorBusy(int totalLimit) {
        if (totalLimit < N_20) totalLimit = N_20;
        int i = totalLimit / N_20;

        while (webSocketDataCollectorBusy.get() && i < totalLimit) {
            sleepSafely(N_20);
            i++;
        }
    }
    private void sleepSafely(long millis) {
        try {
            Thread.sleep(millis);
        }
        catch (InterruptedException e) {
            log.warn("Произошла ошибка при попытке сна" + e.getMessage());
        }
    }
    public void sendOnce(String cmd,int tabId, boolean internal) {
        log.info(" Начал отправку " + Thread.currentThread().getName() + " для клиента " + tabId);

        if ( ! internal) {
            if (! containClientId(tabId)) {
                log.error(" Попытка отправки с внешнего вызова sendOnce для клиента, которого нет в потоке");
                return;
            }
        }
        currentDirection.set(tabId);

        if (internal) {
            waitForWebSocketDataCollectorBusy(N_40);
        }
        else {
            waitForWebSocketDataCollectorBusy(N_60);
        }

        if (webSocketDataCollectorBusy.get()) {
            log.info("Прервал отправку. Слишком долгое ожидание освобождения соединения") ;
            return;
        }

        if (cmd == null || cmd.isEmpty()) {
            log.info("Прервал отправку. Нет текста команды");
            webSocketDataCollectorBusy.set(false);
            return;
        }

        if ( ! session.isOpen()) {
            log.warn("Сессия закрыта!");
            boolean isReopened = false;
            try {
                session.close();
                openSession();

                isReopened = session.isOpen();
            }
            catch (Exception e) {
                log.warn("Исключение при попытке восстановить сессию" + e.getMessage());
            }
            if ( ! isReopened) {
                webSocketDataCollectorBusy.set(false);
                return;
            }
        }

        responseRequested = true;
        requestTimestamp = System.currentTimeMillis();

        device.setCmdToSend(cmd);
        try {

            session.sendMessage(new TextMessage(cmd));
        }
        catch ( IOException e) {
            log.warn("Ошибка при отправке команды " + e.getMessage() + " url был " + url);
        }

        deviceAnswer = new DeviceAnswer(LocalDateTime.now(), cmd, tabId, myProperties);
        log.info("Заготовка ответа создана ");
    }

    public void saveReceivedByEvent(String msg, boolean fromEvent) {
        if (msg == null || msg.isEmpty()) {
            log.warn("Пустое сообщение при попытке saveReceivedByEvent");
            return;
        }

        saveAndLogSome(deviceAnswer, N_99);//ToDO самый простой путь скрыть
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
        if (session != null) {
            if (session.isOpen()) {
                try {
                    session.close();
                }
                catch (IOException e) {
                    log.warn("Исключение при закрытии сессии при закрытии потока опроса " + e.getMessage() +
                        " url был " + url);
                }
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

        answerStorage.addAnswer(answer);
        PoolLogger.getInstance().writeLine(answer); //Sum log

        DeviceLogger deviceLogger;
        if (clientsMap.get(tabId).needLog) {
            deviceLogger = clientsMap.get(tabId).logger;
            if (deviceLogger == null) {
                log.info("Логгер не был инициализирован ранее");
                clientsMap.get(tabId).logger = new DeviceLogger(clientsMap.get(tabId).clientId, myProperties);
                deviceLogger = clientsMap.get(tabId).logger;
            }
            assert myProperties != null;
        }
    }

    public void setPoolDelay(int poolDelay) {
        this.poolDelay = poolDelay;
        log.info("Новое значение задержки опроса " + poolDelay);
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
            log.info("Значения команды и префикса обновлены в потоке опроса для вкладки устройства " + tabId);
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
    public void addDeviceToService(int tabId, String prf, String cmd, boolean needLog, boolean needPoolFlag) {
        log.info("Добавление клиента в поток " + tabId  + Thread.currentThread().getName());
        DeviceLogger deviceLogger = null;
        if (needLog) {
            deviceLogger = new DeviceLogger(tabId, myProperties);
        }
        clientsMap.put(tabId, new WebSocketDataCollector.ClientData(tabId, needLog, needPoolFlag, prf, cmd,
            deviceLogger));
    }
    public void removeDeviceFromWebSocketDataCollector(int tabId) { //Когда вкладка закрывается
        log.info("Удаление клиента из потока " + tabId  + Thread.currentThread().getName());
        if (containClientId(tabId)) {
            clientsMap.remove(tabId);
        }
    }
    public boolean isEmpty() {
        return clientsMap.isEmpty();
    }

    public String closeSession(int tabId) throws ConnectException {
        if (this.session == null) {
            throw new ConnectException("Нет сессии порта в потоке опроса");
        }
        String forReturn;
        if (isRootThread(tabId)) {
            if (this.session.isOpen()) {
                try {
                    session.close();
                }
                catch (IOException e) {
                    forReturn = "Соединение не было закрыто. Текст исключения " + e.getMessage() + " адрес " + url;
                    return forReturn;
                }
                forReturn = "Соединение " + session.getUri() + " закрыто ";
            }
            else {
                forReturn = "Соединение " + session.getUri() + " уже было закрыто ранее ";
            }
        }
        else {
            throw new ConnectException("Соединение " + session.getUri() +
                " занято другими вкладками. В управленеии отказано");
        }
        return forReturn;
    }
    public String reopenPort(int tabId, MainLeftPanelStateCollection stateCollection) {
        String forReturn;
        if (isRootThread(tabId)) {
            if (this.session.isOpen()) {
                try {
                    this.closeSession(tabId);
                }
                catch (ConnectException e) {
                    throw new RuntimeException(e);
                }
                // comPort.setComPortParameters(stateCollection.getBaudRateValue(tabId),
                // stateCollection.getDataBits(tabId), stateCollection.getStopBits(tabId),
                // stateCollection.getParityBitsValue(tabId), false);
                //comPort.openPort();
                //forReturn = "Порт " + comPort.getSystemPortName() + " переоткрыт ";
            }
            else {
                // comPort.setComPortParameters(stateCollection.getBaudRateValue(tabId),
                // stateCollection.getDataBits(tabId), stateCollection.getStopBits(tabId),
                // stateCollection.getParityBitsValue(tabId), false);
                //comPort.openPort();
                //forReturn = "Порт " + comPort.getSystemPortName() + " открыт ";
            }
            if (session.isOpen()) {
                //forReturn += "успешно";
            }
            else {
                // forReturn += "с ошибкой " + comPort.getSystemPortName() + "! Код ошибки: " +
                // comPort.getLastErrorCode();
            }
            return "Не имплементирован метод переотрытия соединения с новыми параметрами";
        }
        else {
            return "Соединение " + session.getUri() + " занято другими вкладками. В управленеии отказано";
        }
    }
    public boolean isRootThread(Integer tabId) {
        for (WebSocketDataCollector.ClientData wsClient : clientsMap.values()) {
            if (!Objects.equals(wsClient.clientId, tabId) &&
                wsClient.needPool) { //Если найден другой клиент с активным опросом
                log.warn("Найден " + wsClient.clientId + " и " + tabId + " при этом у найденого " + wsClient.needLog);
                return false;
            }
        }
        return true;
    }

    public void setUpdateListener(DataUpdateListener handleDataUpdate) {
        this.listener = handleDataUpdate;
    }

    /**
     * Диспетчер доставки событий в UI. По умолчанию выполняет прямо в потоке
     * коллектора; Swing-окно передаёт {@code SwingUtilities::invokeLater},
     * чтобы сервис не зависел от Swing.
     */
    public void setUiDispatcher(Consumer<Runnable> uiDispatcher) {
        this.uiDispatcher = uiDispatcher != null ? uiDispatcher : Runnable::run;
    }

    private void handleIncomingData(JsonNode message) {
        JsonNode jsonNode = message.path(0);

        log.warn("Сообщение отправляется в окно");

        if (!Objects.equals(message.path("token").asString("token"), "token")) {
            token = message.path("token").asString("token");
        }

        if (listener != null) {
            // Вызываем через UI-диспетчер для потокобезопасности.
            uiDispatcher.accept(() ->
                    listener.onDataUpdated(
                            message.path("clientId").asString("clientId"),
                            message.path("action").asString("action"),
                            message.path("data").asString("data"),
                            message.path("cmd").asString("cmd"),
                            message
                    )
            );
        }
        else {
            log.warn(" Слушатель не найден!");
        }
    }

    private static class ClientData {
        int clientId;
        boolean needLog;
        boolean needPool;
        String prefix;
        String command;
        DeviceLogger logger;

        public ClientData(int clientId, boolean needLog, boolean needPool, String prefix, String command,
            DeviceLogger logger) {
            this.clientId = clientId;
            this.needLog = needLog;
            this.needPool = needPool;
            this.prefix = prefix;
            this.command = command;
            this.logger = logger;
        }
    }
}

