package org.example.services.uiagnistic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.example.protocols.BuiltInProtocolFactory;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class CommandCatalogServiceTest {

    private final CommandCatalogService service = new CommandCatalogService();

    @Test
    @DisplayName("protocols: порядок и id совпадают с BuiltInProtocolFactory")
    void protocolsMirrorBuiltInFactory() {
        List<CommandCatalogService.ProtocolOption> options = service.protocols();

        assertEquals(BuiltInProtocolFactory.size(), options.size());
        for (int i = 0; i < options.size(); i++) {
            assertEquals(BuiltInProtocolFactory.idAt(i), options.get(i).id());
        }
    }

    @Test
    @DisplayName("commands: протокол с каталогом отдаёт команды без сообщения")
    void catalogProtocolReturnsCommands() {
        CommandCatalogService.CommandList list = service.commands("DEMO_PROTOCOL");

        assertEquals("DEMO_PROTOCOL", list.protocolId());
        assertEquals("DEMO_PROTOCOL", list.protocolTitle());
        assertFalse(list.commands().isEmpty());
        assertTrue(list.message() == null || list.message().isBlank());
        for (CommandCatalogService.CommandEntry command : list.commands()) {
            assertNotNull(command.id());
            assertNotNull(command.title());
        }
    }

    @Test
    @DisplayName("commands: id обрезается по краям")
    void commandsTrimProtocolId() {
        CommandCatalogService.CommandList list = service.commands("  DEMO_PROTOCOL  ");

        assertEquals("DEMO_PROTOCOL", list.protocolId());
        assertFalse(list.commands().isEmpty());
    }

    @Test
    @DisplayName("commands: пустой протокол даёт пояснение, а не исключение")
    void blankProtocolGivesMessage() {
        CommandCatalogService.CommandList list = service.commands("   ");

        assertTrue(list.commands().isEmpty());
        assertEquals("Протокол не выбран", list.message());
    }

    @Test
    @DisplayName("commands: неизвестный протокол даёт пояснение, а не исключение")
    void unknownProtocolGivesMessage() {
        CommandCatalogService.CommandList list = service.commands("NO_SUCH_PROTOCOL");

        assertTrue(list.commands().isEmpty());
        assertNotNull(list.message());
        assertTrue(list.message().contains("не найден"), list.message());
    }

    @Test
    @DisplayName("commands: каждый встроенный протокол разрешается без исключения")
    void everyListedProtocolResolves() {
        for (CommandCatalogService.ProtocolOption option : service.protocols()) {
            CommandCatalogService.CommandList list = service.commands(option.id());

            assertEquals(option.id(), list.protocolId());
            assertFalse(list.protocolTitle() == null || list.protocolTitle().isBlank());
            assertNotNull(list.commands());
        }
    }
}
