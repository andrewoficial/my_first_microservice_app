package org.example.services.uiagnistic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.net.ConnectException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import org.example.services.connectionPool.WebSocketDataCollector;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Фиксирует протокол утилиты Vega до и после выноса из {@code WebSocketWindow}:
 * какие JSON уходят и как ответы ложатся в таблицы.
 */
class VegaConsoleServiceTest {
    private static final long L_1_700_000_000_000 = 1_700_000_000_000L;
    private static final int N_1000 = 1000;

    private final ObjectMapper mapper = new ObjectMapper();
    private WebSocketLifecycleService lifecycle;
    private WebSocketDataCollector collector;
    private VegaConsoleService service;

    @BeforeEach
    void setUp() throws Exception {
        lifecycle = mock(WebSocketLifecycleService.class);
        collector = mock(WebSocketDataCollector.class);
        when(lifecycle.getSavedAddress()).thenReturn("ws://127.0.0.1:8002");
        when(lifecycle.getSavedLogin()).thenReturn("root");
        when(lifecycle.getSavedPassword()).thenReturn("secret");
        when(lifecycle.connect(any(), anyInt(), anyBoolean(), anyInt(), any(), any())).thenReturn(collector);
        when(lifecycle.getToken(collector)).thenReturn("tok");
        service = new VegaConsoleService(lifecycle);
    }

    @Test
    @DisplayName("connect один раз создаёт коллектор на clientId 99; повтор не открывает второй")
    void connectOnce() throws Exception {
        assertEquals("Подключение запущено: ws://127.0.0.1:8002", service.connect());
        assertEquals("Соединение уже создано", service.connect());

        verify(lifecycle, times(1)).connect(
                eq("ws://127.0.0.1:8002"), eq(N_1000), eq(true), eq(VegaConsoleService.CLIENT_ID),
                any(), any());
        assertTrue(service.snapshot(0).connected());
    }

    @Test
    @DisplayName("connect: ошибка открытия попадает в журнал и не роняет сервис")
    void connectFailureIsLogged() throws Exception {
        when(lifecycle.connect(any(), anyInt(), anyBoolean(), anyInt(), any(), any()))
                .thenThrow(new ConnectException("refused"));

        String message = service.connect();

        assertEquals("Ошибка создания подключениеrefused", message);
        assertFalse(service.snapshot(0).connected());
        assertTrue(service.snapshot(0).lines().get(0).text().contains("refused"));
    }

    @Test
    @DisplayName("close без коллектора и с исключением коллектора — те же тексты, что у окна")
    void closeMessages() throws Exception {
        when(lifecycle.close(null, VegaConsoleService.CLIENT_ID))
                .thenReturn("WebSocket-соединение не инициализировано");
        assertEquals("WebSocket-соединение не инициализировано", service.close());

        service.connect();
        when(lifecycle.close(collector, VegaConsoleService.CLIENT_ID))
                .thenThrow(new ConnectException("boom"));
        assertEquals("Ошибка при закрытии соединения к сокетуboom", service.close());
    }

    @Test
    @DisplayName("login сохраняет параметры и шлёт auth_req без токена")
    void loginSendsAuth() throws Exception {
        service.connect();
        service.login("ws://host/vega", "igor", "p@ss");

        verify(lifecycle).saveAddress("ws://host/vega");
        verify(lifecycle).saveLogin("igor");
        verify(lifecycle).savePassword("p@ss");
        JsonNode sent = lastCommand();
        assertEquals("auth_req", sent.path("cmd").asString());
        assertEquals("igor", sent.path("login").asString());
        assertEquals("p@ss", sent.path("password").asString());
        assertFalse(sent.has("token"));
    }

    @Test
    @DisplayName("до auth список устройств без токена, шлюзы — с токеном коллектора")
    void tokenRulesBeforeAuth() throws Exception {
        service.connect();
        service.refresh();

        List<JsonNode> commands = commandsFrom(2);
        assertEquals("get_gateways_req", commands.get(0).path("cmd").asString());
        assertEquals("tok", commands.get(0).path("token").asString());
        assertEquals("get_devices_req", commands.get(1).path("cmd").asString());
        assertFalse(commands.get(1).has("token"));
    }

    @Test
    @DisplayName("успешный auth_resp запоминает сессию и запрашивает шлюзы и устройства с токеном")
    void authSuccessRequestsLists() throws Exception {
        service.connect();
        service.acceptUpdate("1", "rx", "body", "auth_resp", mapper.readTree(
                "{\"status\":true,\"token\":\"sess\"}"));

        assertTrue(service.snapshot(0).authenticated());
        List<JsonNode> commands = commandsFrom(2);
        assertEquals("get_gateways_req", commands.get(0).path("cmd").asString());
        assertEquals("tok", commands.get(0).path("token").asString());
        assertEquals("get_devices_req", commands.get(1).path("cmd").asString());
        assertEquals("tok", commands.get(1).path("token").asString());
        String event = joinLog();
        assertTrue(event.contains("Event:"));
        assertTrue(event.contains("[1]"));
        assertTrue(event.contains("action: [rx]"));
        assertTrue(event.contains("data [body]"));
        assertTrue(event.contains("cmd [auth_resp]"));
    }

    @Test
    @DisplayName("auth_resp со status=false и пустые поля события не запрашивают списки")
    void authRejectedAndEmptyLabels() throws Exception {
        service.connect();
        service.acceptUpdate("", null, "", "auth_resp", mapper.readTree("{\"status\":false}"));
        service.acceptUpdate("c", "a", "d", "auth_resp", null);

        verify(lifecycle, never()).sendOnce(any(), any(), anyInt(), anyBoolean());
        assertFalse(service.snapshot(0).authenticated());
        String event = joinLog();
        assertTrue(event.contains("[null]"));
        assertTrue(event.contains("action: [null]"));
        assertTrue(event.contains("data [null]"));
        assertTrue(event.contains("cmd [auth_resp]"));
    }

    @Test
    @DisplayName("после auth токен коллектора null — ни шлюзы, ни устройства токен не кладут")
    void noCollectorTokenAfterAuth() throws Exception {
        when(lifecycle.getToken(collector)).thenReturn(null);
        service.connect();
        service.acceptUpdate("c", "a", "d", "auth_resp", mapper.readTree("{\"status\":true,\"token\":\"sess\"}"));

        List<JsonNode> commands = commandsFrom(2);
        assertFalse(commands.get(0).has("token"));
        assertFalse(commands.get(1).has("token"));
    }

    @Test
    @DisplayName("шлюзы: активен/неактивен, задержка и пустой список")
    void gatewaysParsed() throws Exception {
        service.acceptUpdate("c", "a", "d", "get_gateways_resp", mapper.readTree("""
                {"gateway_list":[
                {"gatewayId":"gw1","extraInfo":"крыша","active":true,"latency":12},
                {"gatewayId":"gw2","extraInfo":"","active":false}]}
                """));

        List<VegaConsoleService.GatewayRow> rows = service.snapshot(0).gateways();
        assertEquals(2, rows.size());
        assertEquals(new VegaConsoleService.GatewayRow("gw1", "крыша", "12 мс", "Активен"), rows.get(0));
        assertEquals(new VegaConsoleService.GatewayRow("gw2", "", "N/A", "Неактивен"), rows.get(1));

        service.acceptUpdate("c", "a", "d", "get_gateways_resp", mapper.readTree("{}"));
        assertTrue(service.snapshot(0).gateways().isEmpty());
    }

    @Test
    @DisplayName("устройства: группа отдельно от class, нет last_data_ts — N/A")
    void devicesParsed() throws Exception {
        long ts = L_1_700_000_000_000;
        String expectedTime = new SimpleDateFormat("dd.MM.yyyy HH:mm:ss").format(new Date(ts));
        service.acceptUpdate("c", "a", "d", "get_devices_resp", mapper.readTree("""
                {"devices_list":[
                {"devEui":"0011","devName":"Датчик","class":"A","last_data_ts":%d,
                "attributes":{"group":"Группа 1"}},
                {"devEui":"2233","devName":"Без группы","class":"C"}]}
                """.formatted(ts)));

        List<VegaConsoleService.DeviceRow> rows = service.snapshot(0).devices();
        assertEquals(new VegaConsoleService.DeviceRow("Датчик", "0011", expectedTime, "Группа 1", "A"), rows.get(0));
        assertEquals(new VegaConsoleService.DeviceRow("Без группы", "2233", "N/A", "N/A", "C"), rows.get(1));
    }

    @Test
    @DisplayName("повторный список устройств заменяет строки, а не дописывает")
    void devicesReplace() throws Exception {
        service.acceptUpdate("c", "a", "d", "get_devices_resp", mapper.readTree(
                "{\"devices_list\":[{\"devEui\":\"a\",\"devName\":\"n\",\"class\":\"A\"}]}"));
        service.acceptUpdate("c", "a", "d", "get_devices_resp", mapper.readTree(
                "{\"devices_list\":[{\"devEui\":\"b\",\"devName\":\"m\",\"class\":\"B\"}]}"));

        assertEquals(1, service.snapshot(0).devices().size());
        assertEquals("b", service.snapshot(0).devices().get(0).devEui());
    }

    @Test
    @DisplayName("успешное удаление пишет статус каждого DevEUI и обновляет список")
    void deleteSuccessRefreshes() throws Exception {
        service.connect();
        service.acceptUpdate("c", "a", "d", "auth_resp", mapper.readTree("{\"status\":true,\"token\":\"s\"}"));
        service.acceptUpdate("c", "a", "d", "delete_devices_resp", mapper.readTree("""
                {"status":true,"device_delete_status":[
                {"devEui":"0011","status":"deleted"},
                {"devEui":"2233","status":"not found"}]}
                """));

        String joined = joinLog();
        assertTrue(joined.contains("Устройство 0011: deleted"));
        assertTrue(joined.contains("Устройство 2233: not found"));
        long deviceRequests = commandsContaining("get_devices_req");
        assertEquals(2, deviceRequests);
    }

    @Test
    @DisplayName("неуспешное удаление отдаёт err_string и не запрашивает список")
    void deleteFailure() throws Exception {
        service.connect();
        service.acceptUpdate("c", "a", "d", "delete_devices_resp", mapper.readTree(
                "{\"status\":false,\"err_string\":\"запрещено\"}"));

        VegaConsoleService.Snapshot snapshot = service.snapshot(0);
        assertEquals("запрещено", snapshot.lastError());
        assertEquals(1, snapshot.errorSeq());
        verify(lifecycle, never()).sendOnce(any(), any(), anyInt(), anyBoolean());
    }

    @Test
    @DisplayName("manage_devices_resp обновляет список только при status=true")
    void manageRefreshesOnlyOnSuccess() throws Exception {
        service.connect();
        service.acceptUpdate("c", "a", "d", "auth_resp", mapper.readTree("{\"status\":true,\"token\":\"s\"}"));
        service.acceptUpdate("c", "a", "d", "manage_devices_resp", mapper.readTree("{\"status\":false}"));
        long before = commandsContaining("get_devices_req");
        service.acceptUpdate("c", "a", "d", "manage_devices_resp", mapper.readTree("{\"status\":true}"));

        assertEquals(before + 1, commandsContaining("get_devices_req"));
    }

    @Test
    @DisplayName("delete_devices_req — JSON-массив DevEUI и токен, в том числе null")
    void deleteRequestIsJson() throws Exception {
        service.connect();
        when(lifecycle.getToken(collector)).thenReturn(null);
        service.deleteDevices(List.of("0011", "2233"));

        JsonNode sent = lastCommand();
        assertEquals("delete_devices_req", sent.path("cmd").asString());
        assertTrue(sent.path("token").isNull());
        assertEquals("0011", sent.path("devices_list").get(0).asString());
        assertEquals("2233", sent.path("devices_list").get(1).asString());
        assertThrows(IllegalArgumentException.class, () -> service.deleteDevices(List.of()));
    }

    @Test
    @DisplayName("manage_devices_req: OTAA и ABP, токен всегда в теле")
    void addDeviceRequests() throws Exception {
        service.connect();
        service.addDevice(new VegaConsoleService.NewDevice(
                " 0011 ", " имя ", "Группа 1", "OTAA",
                "appeui", "appkey", "", "", ""));
        JsonNode otaa = lastCommand();
        assertEquals("manage_devices_req", otaa.path("cmd").asString());
        assertEquals("tok", otaa.path("token").asString());
        JsonNode device = otaa.path("devices_list").get(0);
        assertEquals("0011", device.path("devEui").asString());
        assertEquals("имя", device.path("devName").asString());
        assertEquals("Группа 1", device.path("attributes").path("group").asString());
        assertEquals("appeui", device.path("OTAA").path("appEui").asString());
        assertEquals("appkey", device.path("OTAA").path("appKey").asString());
        assertFalse(device.has("ABP"));

        service.addDevice(new VegaConsoleService.NewDevice(
                "2233", "abp", "Группа 2", "ABP",
                "", "", "addr", "apps", "nwk"));
        JsonNode abp = lastCommand();
        JsonNode abpDevice = abp.path("devices_list").get(0);
        assertEquals("addr", abpDevice.path("ABP").path("devAddress").asString());
        assertEquals("apps", abpDevice.path("ABP").path("appsKey").asString());
        assertEquals("nwk", abpDevice.path("ABP").path("nwksKey").asString());
        assertFalse(abpDevice.has("OTAA"));
    }

    @Test
    @DisplayName("снимок отдаёт только строки новее since и не содержит пароль")
    void snapshotSinceAndNoPassword() {
        AtomicInteger updates = new AtomicInteger();
        service.addListener(updates::incrementAndGet);
        service.acceptUpdate("c", "a", "d", "ping", mapper.createObjectNode());
        long firstSeq = service.snapshot(0).lines().get(0).seq();
        service.acceptUpdate("c", "a", "d", "pong", mapper.createObjectNode());

        List<VegaConsoleService.LogLine> fresh = service.snapshot(firstSeq).lines();
        assertEquals(1, fresh.size());
        assertTrue(fresh.get(0).text().contains("cmd [pong]"));
        assertEquals("ws://127.0.0.1:8002", service.snapshot(0).address());
        assertEquals("root", service.snapshot(0).login());
        assertTrue(updates.get() >= 2);
    }

    @Test
    @DisplayName("setNeedLog до и после connect доходит до коллектора")
    void needLogFlag() throws Exception {
        service.setNeedLog(false);
        service.connect();
        verify(lifecycle).connect(any(), eq(N_1000), eq(false), eq(VegaConsoleService.CLIENT_ID), any(), any());

        service.setNeedLog(true);
        verify(collector).setNeedLog(true, VegaConsoleService.CLIENT_ID);
    }

    private JsonNode lastCommand() throws Exception {
        var captor = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(lifecycle, org.mockito.Mockito.atLeastOnce())
                .sendOnce(any(), captor.capture(), eq(VegaConsoleService.CLIENT_ID), eq(true));
        return mapper.readTree(captor.getValue());
    }

    private List<JsonNode> commandsFrom(int count) throws Exception {
        var captor = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(lifecycle, times(count))
                .sendOnce(any(), captor.capture(), eq(VegaConsoleService.CLIENT_ID), eq(true));
        List<JsonNode> nodes = new java.util.ArrayList<>();
        for (String json : captor.getAllValues()) {
            nodes.add(mapper.readTree(json));
        }
        return nodes;
    }

    private long commandsContaining(String cmd) throws Exception {
        var captor = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(lifecycle, org.mockito.Mockito.atLeast(0))
                .sendOnce(any(), captor.capture(), eq(VegaConsoleService.CLIENT_ID), eq(true));
        long count = 0;
        for (String json : captor.getAllValues()) {
            if (cmd.equals(mapper.readTree(json).path("cmd").asString())) {
                count++;
            }
        }
        return count;
    }

    private String joinLog() {
        StringBuilder builder = new StringBuilder();
        for (VegaConsoleService.LogLine line : service.snapshot(0).lines()) {
            builder.append(line.text()).append('\n');
        }
        return builder.toString();
    }
}
