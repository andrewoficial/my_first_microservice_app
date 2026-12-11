package org.example.web.controller;

import org.example.services.uiagnistic.Acu10fdService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class Acu10fdControllerTest {

    private Acu10fdService session;
    private Acu10fdController controller;

    @BeforeEach
    void setUp() {
        session = mock(Acu10fdService.class);
        controller = new Acu10fdController(session);
        when(session.ports()).thenReturn(new Acu10fdService.PortList(List.of("COM1 (meter)"), 0));
        when(session.gasNames()).thenReturn(List.of("Ar"));
        when(session.loadNotices()).thenReturn(List.of());
        when(session.statusText()).thenReturn("log");
        when(session.savedForm()).thenReturn(new Acu10fdService.SavedForm(0, 0, 0, 0, 0, 0));
    }

    @Test
    @DisplayName("снимок отдаёт порты, скорости и журнал")
    void snapshot() {
        Acu10fdController.Snapshot snapshot = controller.snapshot();
        assertEquals(List.of("COM1 (meter)"), snapshot.ports());
        assertEquals(0, snapshot.selectedPort());
        assertTrue(snapshot.baudRates().contains(9600));
        assertEquals("NO", snapshot.parities().get(0));
        assertEquals(List.of("Ar"), snapshot.gases());
        assertEquals("log", snapshot.status());
    }

    @Test
    @DisplayName("открытие без индекса — отказ, с индексами уходит в сервис")
    void open() {
        assertThrows(IllegalArgumentException.class, () -> controller.open(null));
        assertThrows(IllegalArgumentException.class,
                () -> controller.open(new Acu10fdController.OpenRequest(0, null, 0)));

        Acu10fdService.OpenOutcome opened = new Acu10fdService.OpenOutcome("ok", List.of());
        when(session.open(1, 8, 0)).thenReturn(opened);
        assertSame(opened, controller.open(new Acu10fdController.OpenRequest(1, 8, 0)));
    }

    @Test
    @DisplayName("режим analog пишет в статус ту же строку, что окно")
    void analogMode() throws Exception {
        when(session.show("Установлен ANALOG режим работы\n")).thenReturn("stamped");
        Acu10fdController.StatusResult result = controller.mode(
                new Acu10fdController.ModeRequest("analog control mode"));
        verify(session).setAnalogControlMode();
        assertEquals("stamped", result.status());
        assertThrows(IllegalArgumentException.class,
                () -> controller.mode(new Acu10fdController.ModeRequest("other")));
    }

    @Test
    @DisplayName("мгновенный расход дописывает журнал, ошибка прибора — конфликт")
    void instantRead() throws Exception {
        when(session.readInstantaneousFlow()).thenReturn(1.5f);
        when(session.show("Мгновенный расход: \n1.5")).thenReturn("line");
        assertEquals(1.5f, controller.readInstant().value());

        when(session.readInstantaneousFlow()).thenThrow(new Exception("Нет ответа от прибора"));
        IllegalStateException error = assertThrows(IllegalStateException.class, controller::readInstant);
        assertEquals("Нет ответа от прибора", error.getMessage());
    }

    @Test
    @DisplayName("коэффициент ноль не уходит в прибор")
    void coefficientGuard() throws Exception {
        doThrow(new IllegalArgumentException("Не нужно задавать коэффициент равный или меньше нуля"))
                .when(session).setGasCoefficient();
        IllegalArgumentException error = assertThrows(
                IllegalArgumentException.class, controller::coefficient);
        assertEquals("Не нужно задавать коэффициент равный или меньше нуля", error.getMessage());
    }

    @Test
    @DisplayName("расчёт с неизвестным газом не роняет сервер")
    void unknownGas() {
        when(session.calculate("нет", 50, 0, "Ar", 50, 0)).thenThrow(new NullPointerException());
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class, () -> controller.calculate(
                new Acu10fdController.CalculateRequest("нет", 50.0, 0, "Ar", 50.0, 0)));
        assertEquals("Газ не найден", error.getMessage());
    }

    @Test
    @DisplayName("сохранённые индексы настроек попадают в снимок")
    void savedIndexes() {
        when(session.savedForm()).thenReturn(new Acu10fdService.SavedForm(2, 8, 1, 3, 40.0, 60.0));

        Acu10fdController.Snapshot snapshot = controller.snapshot();
        assertEquals(2, snapshot.portIndex());
        assertEquals(8, snapshot.speedIndex());
        assertEquals(40.0, snapshot.conc1());
        assertEquals(60.0, snapshot.conc2());
    }
}
