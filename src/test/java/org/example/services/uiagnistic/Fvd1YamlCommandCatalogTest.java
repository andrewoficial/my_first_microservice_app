package org.example.services.uiagnistic;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Путь окна «Список команд» для YAML-протокола: скан plugins/ → регистрация
 * внешнего каталога → {@link CommandCatalogService} отдаёт команды FVD1-YAML.
 * Воспроизводит порядок инициализации Main при старте слона.
 */
class Fvd1YamlCommandCatalogTest {

    @TempDir
    Path tempDir;

    @Test
    @DisplayName("FVD1-YAML: 13 команд видны в справочнике «Список команд»")
    void fvd1YamlVisibleInCommandCatalog() throws Exception {
        Path source = Path.of("plugins", "fvd1", "plugin.yaml");
        assumeTrue(Files.exists(source), "нет plugins/fvd1/plugin.yaml на этой машине");

        // тот же порядок, что в Main: скан plugins/ + регистрация внешнего каталога
        org.example.protocols.manifest.YamlProtocolRegistry.reset();
        org.example.protocols.manifest.YamlProtocolRegistry.scan(pluginsRoot(source));
        org.example.protocols.BuiltInCatalogFactory.registerExternal("FVD1-YAML",
                org.example.protocols.manifest.YamlProtocolRegistry.catalog("FVD1-YAML"));
        org.example.protocols.BuiltInProtocolFactory.registerExternal("FVD1-YAML",
                port -> org.example.protocols.manifest.YamlProtocolRegistry
                        .createDevice("FVD1-YAML", port));

        CommandCatalogService service = new CommandCatalogService();

        assertTrue(service.protocols().stream().anyMatch(o -> "FVD1-YAML".equals(o.id())),
                "FVD1-YAML отсутствует в списке протоколов");

        CommandCatalogService.CommandList list = service.commands("FVD1-YAML");
        assertEquals(13, list.commands().size(), "команды ФВД-1 из документа");
        assertTrue(list.commands().stream().anyMatch(c -> "getUh".equals(c.id())));
        assertTrue(list.commands().stream().anyMatch(c -> "setTp".equals(c.id())));
    }

    private static Path pluginsRoot(Path pluginYaml) {
        // plugins/fvd1/plugin.yaml → plugins (корень манифест-системы)
        return pluginYaml.getParent().getParent();
    }
}
