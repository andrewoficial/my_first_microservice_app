package org.example.web.controller;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;

import org.example.services.uiagnistic.CustomRulesService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class CustomRulesControllerTest {

    private CustomRulesService service;
    private CustomRulesController controller;
    private CustomRulesService.Snapshot snapshot;

    @BeforeEach
    void setUp() {
        service = mock(CustomRulesService.class);
        controller = new CustomRulesController(service);
        snapshot = new CustomRulesService.Snapshot(List.of(), List.of(), List.of(), List.of());
        when(service.snapshot()).thenReturn(snapshot);
    }

    @Test
    @DisplayName("snapshot и fields читают сервис")
    void reads() {
        List<CustomRulesService.FieldSpec> fields = List.of();
        when(service.fields("OWON_VOLTAGE_LINEAR")).thenReturn(fields);
        assertSame(snapshot, controller.snapshot());
        assertSame(fields, controller.fields("OWON_VOLTAGE_LINEAR"));
    }

    @Test
    @DisplayName("create/bind/unbind/remove возвращают свежий снимок")
    void writes() {
        Map<String, String> values = Map.of("Start Voltage", "1");
        assertSame(snapshot, controller.create(new CustomRulesController.CreateRequest("OWON_VOLTAGE_LINEAR", values)));
        verify(service).create("OWON_VOLTAGE_LINEAR", values);

        assertSame(snapshot, controller.bind(new CustomRulesController.IndexRequest(0, 1)));
        verify(service).bind(0, 1);
        assertSame(snapshot, controller.unbind(new CustomRulesController.IndexRequest(0, 1)));
        verify(service).unbind(0, 1);
        assertSame(snapshot, controller.removePair(new CustomRulesController.PairRequest(41, "id")));
        verify(service).unbindPair(41, "id");
    }

    @Test
    @DisplayName("пустое тело — IllegalArgumentException")
    void rejectsNull() {
        assertThrows(IllegalArgumentException.class, () -> controller.create(null));
        assertThrows(IllegalArgumentException.class, () -> controller.bind(null));
        assertThrows(IllegalArgumentException.class,
                () -> controller.bind(new CustomRulesController.IndexRequest(null, 0)));
        assertThrows(IllegalArgumentException.class,
                () -> controller.unbind(new CustomRulesController.IndexRequest(0, null)));
        assertThrows(IllegalArgumentException.class, () -> controller.removePair(null));
        assertThrows(IllegalArgumentException.class,
                () -> controller.removePair(new CustomRulesController.PairRequest(null, "id")));
    }
}
