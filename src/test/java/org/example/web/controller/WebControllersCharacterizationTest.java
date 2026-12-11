package org.example.web.controller;

import org.example.services.pooling.answers.AnswerStorage;
import org.example.services.pooling.answers.AnswerValues;
import org.example.services.ConnectionSettingsService;
import org.example.services.DeviceAnswer;
import org.example.services.connectionPool.ComDataCollector;
import org.example.services.GraphDataRepository;
import org.example.services.GraphSample;
import org.example.services.PollingService;
import org.example.services.TabAnswerPart;
import org.example.services.TabService;
import org.example.services.properties.MyProperties;
import org.example.web.entity.MyUser;
import org.example.web.service.FilePathService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Characterization контроллеров web-слоя. Не поднимаем Spring-контекст и не меняем
 * production-код: проверяем, какие view/атрибуты/JSON-карты отдают методы сейчас.
 */
class WebControllersCharacterizationTest {

    private final TabService tabService = mock(TabService.class);
    private final PollingService pollingService = mock(PollingService.class);
    private final AnswerStorage answerStorage = mock(AnswerStorage.class);
    private final GraphDataRepository graphDataRepository = mock(GraphDataRepository.class);
    private final ConnectionSettingsService connectionSettingsService = mock(ConnectionSettingsService.class);
    private final FilePathService filePathService = mock(FilePathService.class);
    private final MyProperties myProperties = mock(MyProperties.class);

    private final StateMeasureController stateController = new StateMeasureController(
            tabService, pollingService, answerStorage, graphDataRepository, connectionSettingsService);
    private final TerminalController terminalController =
            new TerminalController(filePathService, tabService);
    private final MapController mapController = new MapController();

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(mapController, "filePathService", filePathService);
        SecurityContextHolder.clearContext();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private static void authenticate(String... roles) {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                "user", "password",
                java.util.Arrays.stream(roles).map(SimpleGrantedAuthority::new).toList()));
    }

    @Test
    @DisplayName("HealthController: /health просто возвращает view 'health'")
    void healthView() {
        assertEquals("health", new HealthController().health());
    }

    @Test
    @DisplayName("MapController: читает GPS_66_RAK.js и GPS_66_EBYTE.js и кладёт их в модель")
    void mapViewWithFiles() throws IOException {
        when(filePathService.getFileContent("GPS_66_RAK.js")).thenReturn("var data_66_RAK = [[1, 2]];");
        when(filePathService.getFileContent("GPS_66_EBYTE.js")).thenReturn("var data_66_EBYTE = [[3, 4]];");
        ExtendedModelMap model = new ExtendedModelMap();

        assertEquals("signalMap", mapController.myPage(model));
        assertEquals("var data_66_RAK = [[1, 2]];", model.get("fileContentRak"));
        assertEquals("var data_66_EBYTE = [[3, 4]];", model.get("fileContentEbyte"));
        verify(filePathService).getFileContent("GPS_66_RAK.js");
        verify(filePathService).getFileContent("GPS_66_EBYTE.js");
    }

    @Test
    @DisplayName("MapController: IOException при чтении файлов → в модели остаются fallback-строки")
    void mapViewWithIOException() throws IOException {
        when(filePathService.getFileContent(anyString())).thenThrow(new IOException("нет файла"));
        ExtendedModelMap model = new ExtendedModelMap();

        assertEquals("signalMap", mapController.myPage(model));
        assertEquals("var data_66_RAK = [[0, 0, \"0\"]];", model.get("fileContentRak"));
        assertEquals("var data_66_EBYTE = [[0, 0, \"0\"]];", model.get("fileContentEbyte"));
    }

    @Test
    @DisplayName("TerminalController: /terminal кладёт tabCount и canSend (только ROLE_ADMIN)")
    void terminalView() {
        when(tabService.getStateSize()).thenReturn(3);
        ExtendedModelMap model = new ExtendedModelMap();

        assertEquals("terminal", terminalController.myPage(model));
        assertEquals(3, model.get("tabCount"));
        assertEquals(false, model.get("canSend"));

        authenticate("ROLE_USER");
        ExtendedModelMap userModel = new ExtendedModelMap();
        terminalController.myPage(userModel);
        assertEquals(false, userModel.get("canSend"));

        authenticate("ROLE_ADMIN");
        ExtendedModelMap adminModel = new ExtendedModelMap();
        terminalController.myPage(adminModel);
        assertEquals(true, adminModel.get("canSend"));
    }

    @Test
    @DisplayName("TerminalController: /graphs отдаёт view 'graph' и tabCount")
    void graphsView() {
        when(tabService.getStateSize()).thenReturn(7);
        ExtendedModelMap model = new ExtendedModelMap();

        assertEquals("graph", terminalController.graphs(model));
        assertEquals(7, model.get("tabCount"));
    }

    @Test
    @DisplayName("currentUserCanSend: null/пустая аутентификация и ROLE_USER — false, ROLE_ADMIN — true")
    void currentUserCanSend() {
        assertFalse(TerminalController.currentUserCanSend());

        authenticate();
        assertFalse(TerminalController.currentUserCanSend());

        authenticate("ROLE_USER");
        assertFalse(TerminalController.currentUserCanSend());

        authenticate("ROLE_USER", "ROLE_ADMIN");
        assertTrue(TerminalController.currentUserCanSend());
    }

    @Test
    @DisplayName("StateMeasureController: welcome, sys-setting и new-user")
    void simpleEndpoints() {
        assertEquals("Welcome", stateController.welcome());
        assertEquals("Setting", stateController.setting());

        MyUser user = new MyUser();
        user.setName("Вася");
        assertEquals("Вася is saved", stateController.addUser(user));
    }

    @Test
    @DisplayName("GET state/pool: answerPart и newLastPosition из TabService")
    void getCurrentData() {
        when(tabService.getTabData(2, 15, true)).thenReturn(new TabAnswerPart("answer", 42));

        Map<String, Object> response = stateController.getCurrentData(2, 15);

        assertEquals(2, response.size());
        assertEquals("answer", response.get("answerPart"));
        assertEquals(42, response.get("newLastPosition"));
        verify(tabService).getTabData(2, 15, true);
    }

    @Test
    @DisplayName("GET state/graph: нет жёсткой карты таба — пустые списки и latest == since")
    void graphPointsWithoutTab() {
        when(tabService.getClientIdByTab(1)).thenReturn(null, -1);

        for (int i = 0; i < 2; i++) {
            Map<String, Object> response = stateController.graphPoints(1, 100);
            assertEquals("", response.get("command"));
            assertEquals(List.of(), response.get("units"));
            assertEquals(List.of(), response.get("points"));
            assertEquals(100L, response.get("latest"));
        }
        verify(graphDataRepository, never()).pointsAfter(anyInt(), anyString(), anyLong(), anyInt());
    }

    @Test
    @DisplayName("GET state/graph: команда, юниты и точки; latest = максимум epochMilli")
    void graphPointsWithData() {
        when(tabService.getClientIdByTab(3)).thenReturn(5);
        when(answerStorage.getStableCommand(5)).thenReturn("MEAS");
        DeviceAnswer last = new DeviceAnswer(LocalDateTime.now(), "MEAS", 5);
        AnswerValues values = new AnswerValues(2);
        values.addValue(1.0, "V");
        values.addValue(2.0, "A");
        last.setAnswerReceivedValues(values);
        when(answerStorage.getLastAnswerForTab(5)).thenReturn(last);
        List<GraphSample> points = List.of(new GraphSample(1000, new double[]{1}),
                new GraphSample(2500, new double[]{2}));
        when(graphDataRepository.pointsAfter(5, "MEAS", 500, 500)).thenReturn(points);

        Map<String, Object> response = stateController.graphPoints(3, 500);

        assertEquals("MEAS", response.get("command"));
        assertEquals(List.of("V", "A"), response.get("units"));
        assertEquals(points, response.get("points"));
        assertEquals(2500L, response.get("latest"));
        verify(graphDataRepository).pointsAfter(5, "MEAS", 500L, 500);
    }

    @Test
    @DisplayName("GET state/graph: стабильной команды нет — points пустые, latest = since")
    void graphPointsWithoutStableCommand() {
        when(tabService.getClientIdByTab(3)).thenReturn(5);
        when(answerStorage.getStableCommand(5)).thenReturn(null);
        when(answerStorage.getLastAnswerForTab(5)).thenReturn(null);

        Map<String, Object> response = stateController.graphPoints(3, 1234);

        assertEquals("", response.get("command"));
        assertEquals(List.of(), response.get("units"));
        assertEquals(List.of(), response.get("points"));
        assertEquals(1234L, response.get("latest"));
    }

    @Test
    @DisplayName("POST state/send: без ROLE_ADMIN — 403; таб не найден — 'Tab not found'; иначе OK")
    void sendCommandPermissions() {
        ResponseStatusException forbidden = assertThrows(ResponseStatusException.class,
                () -> stateController.sendCommand(1, "MEAS?"));
        assertEquals(HttpStatus.FORBIDDEN, forbidden.getStatusCode());
        verify(pollingService, never()).sendOnce(anyInt(), anyString(), anyString());

        authenticate("ROLE_USER");
        assertThrows(ResponseStatusException.class, () -> stateController.sendCommand(1, "MEAS?"));

        authenticate("ROLE_ADMIN");
        when(tabService.getClientIdByTab(1)).thenReturn(-1);
        assertEquals("Tab not found", stateController.sendCommand(1, "MEAS?"));
        verify(pollingService, never()).sendOnce(anyInt(), anyString(), anyString());

        when(tabService.getClientIdByTab(1)).thenReturn(9);
        when(pollingService.getCollectorByClientId(9)).thenReturn(mock(ComDataCollector.class));
        when(connectionSettingsService.getPrefix(9)).thenReturn("/");
        assertEquals("OK", stateController.sendCommand(1, "MEAS?"));
        verify(pollingService).updateCommand(9, "/", "MEAS?");
        verify(pollingService).sendOnce(9, "/", "MEAS?");
    }

    @Test
    @DisplayName("GET state/graph: null-юниты из AnswerValues попадают в список как null")
    void graphPointsWithNullUnits() {
        when(tabService.getClientIdByTab(3)).thenReturn(5);
        when(answerStorage.getStableCommand(5)).thenReturn("CMD");
        DeviceAnswer last = new DeviceAnswer(LocalDateTime.now(), "CMD", 5);
        AnswerValues values = new AnswerValues(1);
        values.addValue(1.0, null);
        last.setAnswerReceivedValues(values);
        when(answerStorage.getLastAnswerForTab(5)).thenReturn(last);
        when(graphDataRepository.pointsAfter(eq(5), eq("CMD"), eq(0L), eq(500))).thenReturn(List.of());

        Map<String, Object> response = stateController.graphPoints(3, 0);

        assertEquals(1, ((List<?>) response.get("units")).size());
        assertEquals(null, ((List<?>) response.get("units")).get(0));
        assertEquals(0L, response.get("latest"));
    }
}
