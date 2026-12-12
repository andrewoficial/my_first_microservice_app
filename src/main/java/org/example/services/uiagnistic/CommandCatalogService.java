package org.example.services.uiagnistic;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import lombok.extern.slf4j.Slf4j;
import org.example.plugins.api.CommandSpec;
import org.example.plugins.api.DeviceCatalog;
import org.example.protocols.BuiltInCatalogFactory;
import org.example.protocols.BuiltInProtocolFactory;
import org.example.protocols.ProtocolEntry;
import org.example.protocols.command.SingleCommand;
import org.example.protocols.device.DeviceCommandListClass;
import org.example.protocols.device.SomeDevice;
import org.springframework.stereotype.Service;

/**
 * Справочник «протокол → команды» — общий сценарий для Swing-окна
 * «Список команд» и веб-страницы {@code /commands}.
 *
 * <p>Сначала читаем каталог нового контракта ({@link BuiltInCatalogFactory}),
 * а для протоколов без каталога — откатываемся на legacy-реестр
 * {@link DeviceCommandListClass} из {@link SomeDevice}. Окна/страницы только
 * рисуют то, что вернул сервис, и ничего не знают про конкретные протоколы.</p>
 */
@Service
@Slf4j
public class CommandCatalogService {

    /** Пункт выпадающего списка протоколов. */
    public record ProtocolOption(String id, String title) {
    }

    /** Одна команда: ключ и человекочитаемое описание. */
    public record CommandEntry(String id, String title) {
    }

    /**
     * Снимок команд одного протокола.
     *
     * @param message пояснение, если команд нет или протокол не найден
     */
    public record CommandList(String protocolId, String protocolTitle,
                              List<CommandEntry> commands, String message) {
    }

    /** Все встроенные протоколы в порядке регистрации (для выпадающего списка). */
    public List<ProtocolOption> protocols() {
        List<ProtocolOption> options = new ArrayList<>();
        for (ProtocolEntry entry : BuiltInProtocolFactory.entries()) {
            options.add(new ProtocolOption(entry.id(), entry.title()));
        }
        return List.copyOf(options);
    }

    /**
     * Команды протокола: каталог нового контракта, иначе legacy-реестр.
     * Неизвестный/пустой id даёт пустой список с пояснением, а не исключение —
     * веб-страница показывает сообщение прямо в таблице.
     */
    public CommandList commands(String protocolId) {
        String id = protocolId == null ? "" : protocolId.trim();
        String title = protocolTitle(id);
        if (id.isEmpty()) {
            return new CommandList("", "", List.of(), "Протокол не выбран");
        }

        DeviceCatalog catalog = BuiltInCatalogFactory.catalog(id);
        if (catalog != null) {
            List<CommandEntry> commands = new ArrayList<>();
            for (CommandSpec command : catalog.commands()) {
                commands.add(new CommandEntry(command.id(), command.title()));
            }
            String message = commands.isEmpty()
                    ? "В каталоге протокола " + id + " список команд пуст"
                    : "";
            log.debug("Commands catalog: protocol='{}', {} command(s)", id, commands.size());
            return new CommandList(id, title, List.copyOf(commands), message);
        }

        return legacyCommands(id, title);
    }

    private CommandList legacyCommands(String id, String title) {
        SomeDevice device;
        try {
            device = BuiltInProtocolFactory.create(id, null, null);
        }
        catch (RuntimeException e) {
            log.warn("Не удалось создать протокол '{}' для списка команд: {}", id, e.getMessage());
            return new CommandList(id, title, List.of(),
                    "Не удалось открыть протокол " + id + ": " + e.getMessage());
        }
        if (device == null) {
            return new CommandList(id, title, List.of(), "Протокол не найден: " + id);
        }
        DeviceCommandListClass commandList = device.getCommandListClass();
        if (commandList == null) {
            return new CommandList(id, title, List.of(),
                    "Класс с командами не определён для протокола " + id);
        }
        Map<String, SingleCommand> pool = commandList.getCommandPool();
        if (pool == null || pool.isEmpty()) {
            return new CommandList(id, title, List.of(),
                    "В классе с командами для протокола " + id + " список команд пуст");
        }

        List<CommandEntry> commands = new ArrayList<>();
        for (SingleCommand command : pool.values()) {
            String key = command.getMapKey();
            String description = command.getDescription();
            commands.add(new CommandEntry(
                    key == null ? "" : key,
                    description == null ? "" : description));
        }
        // HashMap не гарантирует порядок — сортируем для стабильного вида в UI
        commands.sort(Comparator.comparing(CommandEntry::id, String.CASE_INSENSITIVE_ORDER));
        return new CommandList(id, title, List.copyOf(commands), "");
    }

    private static String protocolTitle(String id) {
        if (id == null || id.isBlank()) {
            return "";
        }
        for (ProtocolEntry entry : BuiltInProtocolFactory.entries()) {
            if (entry.id().equalsIgnoreCase(id)) {
                return entry.title();
            }
        }
        return id;
    }
}
