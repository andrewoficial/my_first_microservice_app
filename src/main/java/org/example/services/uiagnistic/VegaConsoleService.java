package org.example.services.uiagnistic;

import java.net.ConnectException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Date;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;

import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.example.services.connectionPool.WebSocketDataCollector;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Сценарий утилиты «WebSocket (Vega)»: одно соединение на процесс, команды
 * JSON Vega WAN и разбор ответов. Общий для Swing-окна {@code WebSocketWindow}
 * и страницы {@code /vega}.
 *
 * <p>Окно и страница только рисуют {@link Snapshot} и вызывают команды.
 * Правила токена повторяют прежнее окно: шлюзы получают токен коллектора,
 * если он есть; устройства — только после успешного {@code auth_resp}
 * и только если токен есть у коллектора. {@code manage}/{@code delete}
 * кладут токен всегда, в том числе JSON {@code null}.</p>
 */
@Service
@Slf4j
public class VegaConsoleService {
    private static final int N_1000 = 1000;

    /** Вкладка, под которой коллектор пишет ответы (исторически зашито в окне). */
    public static final int CLIENT_ID = 99;

    private static final int MAX_LOG_LINES = 400;

    private final WebSocketLifecycleService lifecycle;
    private final ObjectMapper mapper = new ObjectMapper();
    private final Object lock = new Object();
    private final Deque<LogLine> logLines = new ArrayDeque<>();
    private final AtomicLong sequence = new AtomicLong();
    private final List<Runnable> listeners = new CopyOnWriteArrayList<>();

    private WebSocketDataCollector collector;
    private String sessionToken;
    private boolean needLog = true;
    private List<GatewayRow> gateways = List.of();
    private List<DeviceRow> devices = List.of();
    private String lastError = "";
    private long errorSeq;

    public VegaConsoleService(WebSocketLifecycleService lifecycle) {
        this.lifecycle = lifecycle;
    }

    /** Строка журнала с монотонным номером для поллинга. */
    public record LogLine(long seq, String text) {
    }

    /** Строка таблицы шлюзов. */
    public record GatewayRow(String id, String info, String latency, String status) {
    }

    /** Строка таблицы устройств. {@code group} — атрибут, отдельно от класса LoRaWAN. */
    public record DeviceRow(String name, String devEui, String lastConnection, String group, String deviceClass) {
    }

    /** Поля добавления устройства. {@code activation} — {@code OTAA} или {@code ABP}. */
    public record NewDevice(String devEui, String devName, String group, String activation,
                            String appEui, String appKey, String devAddress, String appsKey, String nwksKey) {
    }

    /** Снимок для Swing и веба. Пароль сюда не входит. */
    public record Snapshot(boolean connected, String address, String login, boolean authenticated,
                           boolean needLog, List<GatewayRow> gateways, List<DeviceRow> devices,
                           long lastSeq, List<LogLine> lines, String lastError, long errorSeq) {
    }

    public Snapshot snapshot(long since) {
        synchronized (lock) {
            List<LogLine> fresh = new ArrayList<>();
            for (LogLine line : logLines) {
                if (line.seq() > since) {
                    fresh.add(line);
                }
            }
            return new Snapshot(
                    collector != null,
                    text(lifecycle.getSavedAddress()),
                    text(lifecycle.getSavedLogin()),
                    sessionToken != null,
                    needLog,
                    List.copyOf(gateways),
                    List.copyOf(devices),
                    sequence.get(),
                    List.copyOf(fresh),
                    lastError,
                    errorSeq);
        }
    }

    public void addListener(Runnable listener) {
        if (listener != null) {
            listeners.add(listener);
        }
    }

    public void removeListener(Runnable listener) {
        listeners.remove(listener);
    }

    public String savedAddress() {
        return lifecycle.getSavedAddress();
    }

    public String savedLogin() {
        return lifecycle.getSavedLogin();
    }

    public String savedPassword() {
        return lifecycle.getSavedPassword();
    }

    /** Открывает коллектор по сохранённому адресу. Повторный вызов новое соединение не создаёт. */
    public String connect() {
        String message;
        synchronized (lock) {
            if (collector != null) {
                message = "Соединение уже создано";
                appendLocked(message);
            }
            else {
                String url = lifecycle.getSavedAddress();
                try {
                    collector = lifecycle.connect(
                            url, N_1000, needLog, CLIENT_ID, this::acceptUpdate, Runnable::run);
                    message = "Подключение запущено: " + text(url);
                    appendLocked(message);
                }
                catch (ConnectException e) {
                    message = "Ошибка создания подключение" + e.getMessage();
                    appendLocked(message);
                }
            }
        }
        notifyListeners();
        return message;
    }

    public String reopen() {
        String message;
        synchronized (lock) {
            message = lifecycle.reopen(collector, CLIENT_ID);
            appendLocked(message);
        }
        notifyListeners();
        return message;
    }

    public String close() {
        String message;
        synchronized (lock) {
            try {
                message = lifecycle.close(collector, CLIENT_ID);
            }
            catch (ConnectException e) {
                message = "Ошибка при закрытии соединения к сокету" + e.getMessage();
            }
            appendLocked(message);
        }
        notifyListeners();
        return message;
    }

    public void setNeedLog(boolean needLog) {
        synchronized (lock) {
            this.needLog = needLog;
            if (collector != null) {
                collector.setNeedLog(needLog, CLIENT_ID);
            }
        }
        notifyListeners();
    }

    /** Сохраняет адрес, логин и пароль и отправляет {@code auth_req}. */
    public void login(String address, String login, String password) {
        synchronized (lock) {
            lifecycle.saveAddress(address);
            lifecycle.saveLogin(login);
            lifecycle.savePassword(password);
            ObjectNode root = mapper.createObjectNode();
            root.put("cmd", "auth_req");
            root.put("login", text(login));
            root.put("password", text(password));
            sendLocked(root);
        }
        notifyListeners();
    }

    public void refresh() {
        synchronized (lock) {
            sendGatewaysLocked();
            sendDevicesLocked();
        }
        notifyListeners();
    }

    public void addDevice(NewDevice device) {
        if (device == null) {
            throw new IllegalArgumentException("Не указано устройство");
        }
        synchronized (lock) {
            ObjectNode deviceNode = mapper.createObjectNode();
            deviceNode.put("devEui", text(device.devEui()).trim());
            deviceNode.put("devName", text(device.devName()).trim());
            ObjectNode attributes = mapper.createObjectNode();
            attributes.put("group", text(device.group()));
            deviceNode.set("attributes", attributes);
            if ("ABP".equalsIgnoreCase(text(device.activation()))) {
                ObjectNode abp = mapper.createObjectNode();
                abp.put("devAddress", text(device.devAddress()).trim());
                abp.put("appsKey", text(device.appsKey()).trim());
                abp.put("nwksKey", text(device.nwksKey()).trim());
                deviceNode.set("ABP", abp);
            }
            else {
                ObjectNode otaa = mapper.createObjectNode();
                otaa.put("appEui", text(device.appEui()).trim());
                otaa.put("appKey", text(device.appKey()).trim());
                deviceNode.set("OTAA", otaa);
            }
            ObjectNode request = mapper.createObjectNode();
            request.put("cmd", "manage_devices_req");
            putTokenAlways(request);
            request.set("devices_list", mapper.createArrayNode().add(deviceNode));
            sendLocked(request);
        }
        notifyListeners();
    }

    public void deleteDevices(List<String> devEuis) {
        if (devEuis == null || devEuis.isEmpty()) {
            throw new IllegalArgumentException("Выберите хотя бы одно устройство");
        }
        synchronized (lock) {
            ObjectNode request = mapper.createObjectNode();
            request.put("cmd", "delete_devices_req");
            putTokenAlways(request);
            ArrayNode list = mapper.createArrayNode();
            for (String devEui : devEuis) {
                list.add(text(devEui));
            }
            request.set("devices_list", list);
            sendLocked(request);
        }
        notifyListeners();
    }

    /**
     * Вход коллектора. Вызывается и из теста, чтобы разобрать ответ без сокета.
     */
    public void acceptUpdate(String clientId, String action, String data, String cmd, JsonNode payload) {
        synchronized (lock) {
            String shownClient = label(clientId);
            String shownAction = label(action);
            String shownData = label(data);
            appendLocked("Event: " + new Date() + " : [" + shownClient + "]  action: ["
                    + shownAction + "] data [" + shownData + "]  cmd [" + cmd + "] ");
            if (payload != null && payload.isObject()) {
                applyCommandLocked(cmd, payload);
            }
        }
        notifyListeners();
    }

    private void applyCommandLocked(String cmd, JsonNode payload) {
        if ("auth_resp".equals(cmd) && payload.path("status").asBoolean(false)) {
            sessionToken = payload.path("token").asString("");
            sendGatewaysLocked();
            sendDevicesLocked();
        }
        else if ("get_gateways_resp".equals(cmd)) {
            gateways = readGateways(payload);
        }
        else if ("get_devices_resp".equals(cmd)) {
            devices = readDevices(payload);
        }
        else if ("delete_devices_resp".equals(cmd)) {
            applyDelete(payload);
        }
        else if ("manage_devices_resp".equals(cmd) && payload.path("status").asBoolean(false)) {
            sendDevicesLocked();
        }
    }

    @PreDestroy
    public void shutdown() {
        WebSocketDataCollector current;
        synchronized (lock) {
            current = collector;
            collector = null;
        }
        if (current != null) {
            current.shutdown();
        }
    }

    private void applyDelete(JsonNode payload) {
        if (payload.path("status").asBoolean(false)) {
            JsonNode statusList = payload.path("device_delete_status");
            if (statusList.isArray()) {
                for (JsonNode status : statusList) {
                    appendLocked("Устройство " + status.path("devEui").asString("")
                            + ": " + status.path("status").asString(""));
                }
            }
            sendDevicesLocked();
        }
        else {
            lastError = payload.path("err_string").asString("Ошибка удаления");
            errorSeq++;
            appendLocked("Ошибка удаления: " + lastError);
        }
    }

    private List<GatewayRow> readGateways(JsonNode root) {
        List<GatewayRow> rows = new ArrayList<>();
        JsonNode list = root.path("gateway_list");
        if (!list.isArray()) {
            return List.of();
        }
        for (JsonNode gw : list) {
            String latency = gw.has("latency") ? gw.path("latency").asLong() + " мс" : "N/A";
            String status = gw.path("active").asBoolean(false) ? "Активен" : "Неактивен";
            rows.add(new GatewayRow(
                    gw.path("gatewayId").asString(""),
                    gw.path("extraInfo").asString(""),
                    latency,
                    status));
        }
        return List.copyOf(rows);
    }

    private List<DeviceRow> readDevices(JsonNode root) {
        List<DeviceRow> rows = new ArrayList<>();
        JsonNode list = root.path("devices_list");
        if (!list.isArray()) {
            return List.of();
        }
        for (JsonNode dev : list) {
            String group = "N/A";
            if (dev.has("attributes") && dev.path("attributes").has("group")) {
                group = dev.path("attributes").path("group").asString("");
            }
            String last = dev.has("last_data_ts")
                    ? formatTimestamp(dev.path("last_data_ts").asLong())
                    : "N/A";
            rows.add(new DeviceRow(
                    dev.path("devName").asString(""),
                    dev.path("devEui").asString(""),
                    last,
                    group,
                    dev.path("class").asString("")));
        }
        return List.copyOf(rows);
    }

    private void sendGatewaysLocked() {
        ObjectNode request = mapper.createObjectNode();
        request.put("cmd", "get_gateways_req");
        String token = lifecycle.getToken(collector);
        if (token != null) {
            request.put("token", token);
        }
        sendLocked(request);
    }

    private void sendDevicesLocked() {
        ObjectNode request = mapper.createObjectNode();
        request.put("cmd", "get_devices_req");
        String token = lifecycle.getToken(collector);
        if (sessionToken != null && token != null) {
            request.put("token", token);
        }
        sendLocked(request);
    }

    private void putTokenAlways(ObjectNode request) {
        String token = lifecycle.getToken(collector);
        if (token == null) {
            request.putNull("token");
        }
        else {
            request.put("token", token);
        }
    }

    private void sendLocked(ObjectNode request) {
        String json = mapper.writerWithDefaultPrettyPrinter().writeValueAsString(request);
        appendLocked("Отправляем команду: " + json);
        lifecycle.sendOnce(collector, json, CLIENT_ID, true);
    }

    private void appendLocked(String text) {
        if (text == null || text.isEmpty()) {
            return;
        }
        logLines.addLast(new LogLine(sequence.incrementAndGet(), text));
        while (logLines.size() > MAX_LOG_LINES) {
            logLines.removeFirst();
        }
    }

    private void notifyListeners() {
        for (Runnable listener : listeners) {
            try {
                listener.run();
            }
            catch (RuntimeException e) {
                log.warn("Слушатель Vega: {}", e.getMessage());
            }
        }
    }

    private static String label(String value) {
        if (value == null || value.isEmpty()) {
            return "null";
        }
        return value;
    }

    private static String text(String value) {
        return value == null ? "" : value;
    }

    private static String formatTimestamp(long timestamp) {
        return new java.text.SimpleDateFormat("dd.MM.yyyy HH:mm:ss").format(new Date(timestamp));
    }
}
