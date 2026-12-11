package org.example.web.controller;

import org.example.services.uiagnistic.ConnectionCardsService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ConnectionCardsControllerTest {

    private ConnectionCardsService service;
    private ConnectionCardsController controller;

    @BeforeEach
    void setUp() {
        service = mock(ConnectionCardsService.class);
        controller = new ConnectionCardsController(service);
    }

    private static ConnectionCardsService.BleCard bleCard() {
        return new ConnectionCardsService.BleCard(
                "adapter", "tip", true, false, false,
                "AA:BB", "BLE отключён", List.of(), null, 0, List.of());
    }

    @Test
    @DisplayName("GET /hid пробрасывает фильтры")
    void hidDelegates() {
        ConnectionCardsService.HidCard card = new ConnectionCardsService.HidCard(
                List.of(), List.of(), null);
        when(service.hidCard(true, "MULTIGASSENSE")).thenReturn(card);

        assertSame(card, controller.hid(true, "MULTIGASSENSE"));
    }

    @Test
    @DisplayName("POST /hid/select: null-тело не роняет контроллер")
    void hidSelectToleratesNullBody() {
        controller.selectHid(null);
        verify(service).selectHidDevice(null);
    }

    @Test
    @DisplayName("GET /ble и scan/open/close пробрасываются")
    void bleDelegates() {
        when(service.bleCard(3, 0)).thenReturn(bleCard());
        when(service.bleOpen(3, "AA:BB", 2)).thenReturn(bleCard());
        when(service.bleClose(3)).thenReturn(bleCard());

        assertEquals(bleCard(), controller.ble(3, 0));
        assertEquals(Map.of("ok", true), controller.scanBle(5000));
        verify(service).bleScan(5000);
        assertEquals(bleCard(), controller.openBle(3,
                new ConnectionCardsController.BleOpenRequest("AA:BB", 2)));
        assertEquals(bleCard(), controller.closeBle(3));
        verify(service).bleOpen(3, "AA:BB", 2);
        verify(service).bleClose(3);
    }

    @Test
    @DisplayName("POST /ble/open: null тело → IllegalArgumentException")
    void bleOpenNullBody() {
        assertThrows(IllegalArgumentException.class, () -> controller.openBle(1, null));
    }

    @Test
    @DisplayName("GET/POST /ws пробрасываются")
    void wsDelegates() {
        ConnectionCardsService.WsCard card =
                new ConnectionCardsService.WsCard("host", "1", "u", false);
        when(service.wsCard()).thenReturn(card);
        when(service.saveWs("host", "1", "u", "p")).thenReturn(card);

        assertSame(card, controller.ws());
        assertSame(card, controller.saveWs(
                new ConnectionCardsController.WsSaveRequest("host", "1", "u", "p")));
        verify(service).saveWs("host", "1", "u", "p");
    }

    @Test
    @DisplayName("POST /ws: null тело → IllegalArgumentException")
    void wsNullBody() {
        assertThrows(IllegalArgumentException.class, () -> controller.saveWs(null));
    }

    @Test
    @DisplayName("Доменные ошибки: 400/404/409 и текст ошибки")
    void errorMappings() {
        assertEquals("плохо", controller.handleBadRequest(
                new IllegalArgumentException("плохо")).get("error"));
        assertEquals("нет", controller.handleNotFound(
                new NoSuchElementException("нет")).get("error"));
        assertEquals("занято", controller.handleConflict(
                new IllegalStateException("занято")).get("error"));
        assertEquals("натив", controller.handleNativeFailure(
                new LinkageError("натив")).get("error"));
    }
}
