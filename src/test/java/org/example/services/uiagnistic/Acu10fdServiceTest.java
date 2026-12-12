package org.example.services.uiagnistic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import org.example.protocols.acu10fd.Acu10fsCommander;
import org.example.protocols.acu10fd.AcuGasMix;
import org.example.protocols.acu10fd.table.GasData;
import org.example.services.properties.MyProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class Acu10fdServiceTest {
    private static final double D_4_0 = 4.0;
    private static final double D_8_0 = 8.0;
    private static final double D_9_0 = 9.0;
    private static final float F_1_5 = 1.5f;
    private static final float F_2_5 = 2.5f;
    private static final int N_4 = 4;
    private static final int N_40 = 40;
    private static final int N_50 = 50;
    private static final int N_9600 = 9600;

    private MyProperties properties;
    private Acu10fsCommander commander;
    private Acu10fdService service;

    @BeforeEach
    void setUp() {
        properties = mock(MyProperties.class);
        commander = mock(Acu10fsCommander.class);
        service = new Acu10fdService(properties, commander, List.of(
                new GasData("Ar", "004", 1.0, 2.0, D_9_0),
                new GasData("N2", "013", 1.0, D_4_0, D_8_0)));
    }

    @Test
    @DisplayName("расчёт пишет настройки и не требует суммы 100")
    void calculateKeepsGoingWhenSumIsNotHundred() throws Exception {
        IllegalArgumentException unset = assertThrows(
                IllegalArgumentException.class, service::setGasCoefficient);
        assertEquals("Не нужно задавать коэффициент равный или меньше нуля", unset.getMessage());

        Acu10fdService.CalculateOutcome odd = service.calculate("Ar", N_40, 0, "N2", N_40, 1);

        assertFalse(odd.sumIsHundred());
        assertTrue(odd.coefficient() > 0);
        assertEquals(AcuGasMix.conversionCoefficient(N_40, N_40, "Ar", 2, 1, "N2", N_4, 1), odd.coefficient());
        verify(properties).setFirstGasAcu10fdConcentration(N_40);
        verify(properties).setSecondGasAcu10fdConcentration(N_40);
        verify(properties).setFirstGasAcu10fd(0);
        verify(properties).setSecondGasAcu10fd(1);

        Acu10fdService.CalculateOutcome even = service.calculate("ar", N_50, 0, "n2", N_50, 1);
        assertTrue(even.sumIsHundred());
        service.setGasCoefficient();
        verify(commander).setGasCoefficient((float) even.coefficient());
    }

    @Test
    @DisplayName("фон включается только на открытом порту и пишет оба расхода")
    void poolAndPoll() throws Exception {
        assertFalse(service.changePool(true));
        assertNull(service.poll().text());

        when(commander.isPortConsistent()).thenReturn(true);
        assertTrue(service.changePool(true));
        when(commander.isBusy()).thenReturn(true);
        assertNull(service.poll().text());

        when(commander.isBusy()).thenReturn(false);
        when(commander.readCumulativeFlow()).thenReturn(F_1_5);
        when(commander.readInstantaneousFlow()).thenReturn(F_2_5);
        Acu10fdService.PollOutcome poll = service.poll();
        assertFalse(poll.clearPool());
        assertTrue(poll.text().contains("1.5"));
        assertTrue(poll.text().contains("2.5"));
        assertTrue(poll.text().contains("Текущий накопленный расход"));
    }

    @Test
    @DisplayName("потеря порта в фоне снимает опрос, закрытый порт не ищет скорость")
    void lostPortAndClosedSearch() throws Exception {
        when(commander.isPortConsistent()).thenReturn(true);
        service.changePool(true);
        when(commander.isPortConsistent()).thenReturn(false);

        Acu10fdService.PollOutcome poll = service.poll();
        assertTrue(poll.clearPool());
        assertNull(poll.text());

        Acu10fdService.SearchOutcome search = service.searchBaud();
        assertFalse(search.portWasOpen());
        assertEquals(-1, search.baud());
        assertNull(search.text());
    }

    @Test
    @DisplayName("поиск скорости на открытом порту идёт через общий commander и применяет найденный бод")
    void searchBaudUsesInjectedCommander() {
        when(commander.isPortConsistent()).thenReturn(true);
        when(commander.autoDetectBaudRate()).thenReturn(N_9600);

        Acu10fdService.SearchOutcome search = service.searchBaud();

        assertTrue(search.portWasOpen());
        assertEquals(N_9600, search.baud());
        assertTrue(search.text().contains("9600"));
        verify(commander).autoDetectBaudRate();
        verify(commander).applyOptimalBaudRate();
    }

    @Test
    @DisplayName("поиск скорости не запускается, пока идёт обмен с прибором")
    void searchBaudRespectsBusyCommander() {
        when(commander.isPortConsistent()).thenReturn(true);
        when(commander.isBusy()).thenReturn(true);

        Acu10fdService.SearchOutcome search = service.searchBaud();

        assertTrue(search.portWasOpen());
        assertEquals(-1, search.baud());
        assertTrue(search.text().contains("Идёт обмен"));
        verify(commander, never()).autoDetectBaudRate();
        verify(commander, never()).applyOptimalBaudRate();
    }

    @Test
    @DisplayName("если прибор не ответил ни на одной скорости — сообщение и без применения бода")
    void searchBaudReportsNotFound() {
        when(commander.isPortConsistent()).thenReturn(true);
        when(commander.autoDetectBaudRate()).thenReturn(-1);

        Acu10fdService.SearchOutcome search = service.searchBaud();

        assertTrue(search.portWasOpen());
        assertEquals(-1, search.baud());
        assertTrue(search.text().contains("не найден"));
        verify(commander, never()).applyOptimalBaudRate();
    }

    @Test
    @DisplayName("ошибка чтения фона остаётся в тексте статуса")
    void pollKeepsReadError() throws Exception {
        when(commander.isPortConsistent()).thenReturn(true);
        when(commander.readCumulativeFlow()).thenThrow(new Exception("timeout"));
        when(commander.readInstantaneousFlow()).thenReturn(0.0f);
        service.changePool(true);

        String text = service.poll().text();
        assertTrue(text.contains("timeout"));
        assertTrue(text.contains("CumulativeFlow"));
    }
}
