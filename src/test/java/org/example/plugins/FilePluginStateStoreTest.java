package org.example.plugins;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class FilePluginStateStoreTest {

    @TempDir
    Path folder;

    @Test
    @DisplayName("Новый плагин включён по умолчанию")
    void unknownPluginIsEnabled() {
        FilePluginStateStore store = new FilePluginStateStore(folder.resolve("plugins.properties"));

        assertTrue(store.isEnabled("ARDUINO_DIY"));
    }

    @Test
    @DisplayName("Отключение сохраняется между запусками, включение возвращает плагин")
    void remembersDecision() throws Exception {
        Path file = folder.resolve("plugins.properties");
        FilePluginStateStore store = new FilePluginStateStore(file);

        store.setEnabled("ARDUINO_DIY", false);

        assertTrue(Files.isRegularFile(file));
        assertFalse(new FilePluginStateStore(file).isEnabled("ARDUINO_DIY"));

        store.setEnabled("ARDUINO_DIY", true);

        assertTrue(new FilePluginStateStore(file).isEnabled("ARDUINO_DIY"));
    }
}
