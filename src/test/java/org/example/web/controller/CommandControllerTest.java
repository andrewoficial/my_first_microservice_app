package org.example.web.controller;

import org.example.services.uiagnistic.CommandCatalogService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CommandControllerTest {

    private CommandCatalogService service;
    private CommandController controller;

    @BeforeEach
    void setUp() {
        service = mock(CommandCatalogService.class);
        controller = new CommandController(service);
    }

    @Test
    @DisplayName("protocols: отдаёт список протоколов из сервиса")
    void protocolsDelegates() {
        List<CommandCatalogService.ProtocolOption> options = List.of(
                new CommandCatalogService.ProtocolOption("DEMO_PROTOCOL", "DEMO_PROTOCOL"));
        when(service.protocols()).thenReturn(options);

        assertSame(options, controller.protocols());
        verify(service).protocols();
    }

    @Test
    @DisplayName("commands: отдаёт команды протокола из сервиса")
    void commandsDelegates() {
        CommandCatalogService.CommandList list = new CommandCatalogService.CommandList(
                "DEMO_PROTOCOL", "DEMO_PROTOCOL",
                List.of(new CommandCatalogService.CommandEntry("AM_I_DEMO", "Демо")), "");
        when(service.commands("DEMO_PROTOCOL")).thenReturn(list);

        assertSame(list, controller.commands("DEMO_PROTOCOL"));
        verify(service).commands("DEMO_PROTOCOL");
    }

    @Test
    @DisplayName("commands: пустой параметр передаётся в сервис как есть")
    void commandsPassesNullThrough() {
        CommandCatalogService.CommandList list = new CommandCatalogService.CommandList(
                "", "", List.of(), "Протокол не выбран");
        when(service.commands(null)).thenReturn(list);

        assertSame(list, controller.commands(null));
        verify(service).commands(null);
    }
}
