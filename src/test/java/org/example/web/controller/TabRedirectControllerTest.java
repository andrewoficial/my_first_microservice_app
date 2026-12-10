package org.example.web.controller;

import org.example.services.uiagnistic.TabRedirectService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TabRedirectControllerTest {

    private TabRedirectService service;
    private TabRedirectController controller;

    @BeforeEach
    void setUp() {
        service = mock(TabRedirectService.class);
        controller = new TabRedirectController(service);
    }

    private static TabRedirectService.Snapshot snapshot() {
        return new TabRedirectService.Snapshot(
                List.of(new TabRedirectService.Pair("SN-1", 500001)),
                List.of(new TabRedirectService.TabOption(500001, "dev1 (id:500001)")));
    }

    @Test
    @DisplayName("snapshot: делегирует в сервис")
    void snapshotDelegates() {
        TabRedirectService.Snapshot expected = snapshot();
        when(service.snapshot()).thenReturn(expected);

        assertSame(expected, controller.snapshot());
    }

    @Test
    @DisplayName("add: добавляет пару и возвращает свежий снимок")
    void addRegistersPair() {
        TabRedirectService.Snapshot expected = snapshot();
        when(service.snapshot()).thenReturn(expected);

        TabRedirectService.Snapshot result =
                controller.add(new TabRedirectController.AddRequest("SN-1", 500001));

        verify(service).addPair("SN-1", 500001);
        assertSame(expected, result);
    }

    @Test
    @DisplayName("add: null тело → IllegalArgumentException")
    void addRejectsNullBody() {
        assertThrows(IllegalArgumentException.class, () -> controller.add(null));
    }

    @Test
    @DisplayName("remove: снимает пару и возвращает свежий снимок")
    void removeDelegates() {
        TabRedirectService.Snapshot expected = snapshot();
        when(service.snapshot()).thenReturn(expected);

        TabRedirectService.Snapshot result =
                controller.remove(new TabRedirectController.RemoveRequest(500001));

        verify(service).removePair(500001);
        assertSame(expected, result);
    }

    @Test
    @DisplayName("remove: null тело → IllegalArgumentException")
    void removeRejectsNullBody() {
        assertThrows(IllegalArgumentException.class, () -> controller.remove(null));
    }

    @Test
    @DisplayName("clear: очищает и возвращает результат сервиса")
    void clearDelegates() {
        TabRedirectService.Snapshot expected = snapshot();
        when(service.clear()).thenReturn(expected);

        assertSame(expected, controller.clear());
    }

    @Test
    @DisplayName("handleBadRequest: отдаёт сообщение ошибки")
    void badRequestCarriesMessage() {
        Map<String, String> body = controller.handleBadRequest(new IllegalArgumentException("плохо"));
        assertEquals("плохо", body.get("error"));
    }

    @Test
    @DisplayName("handleBadRequest: без сообщения — дефолтный текст")
    void badRequestDefaultMessage() {
        Map<String, String> body = controller.handleBadRequest(new IllegalArgumentException());
        assertEquals("Некорректный запрос", body.get("error"));
    }

    @Test
    @DisplayName("handleConflict: отдаёт сообщение или дефолтный текст")
    void conflictCarriesMessage() {
        assertEquals("нет хранилища",
                controller.handleConflict(new IllegalStateException("нет хранилища")).get("error"));
        assertEquals("Операция недоступна",
                controller.handleConflict(new IllegalStateException()).get("error"));
    }
}
