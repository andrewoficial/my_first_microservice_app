package org.example.plugins;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PluginManagerTest {

    @TempDir
    Path folder;

    @Test
    @DisplayName("Окно видит описание, версию и отключённый плагин без удаления jar")
    void listsAndTogglesWithoutDeletingJar() throws Exception {
        Path jar = folder.resolve("arduino-diy.jar");
        writeCard(jar, """
                id=ARDUINO_DIY
                title=протокол ARDUINO_DIY
                description=Пример с командой PING
                version=1.0.3
                apiVersion=1.0.0
                mainClass=org.example.plugins.samples.ArduinoDiyCatalog
                channels=value,raw
                minHostVersion=1.8.0
                """);
        Map<String, Boolean> state = new HashMap<>();
        PluginStateStore store = new PluginStateStore() {
            @Override
            public boolean isEnabled(String pluginId) {
                return state.getOrDefault(pluginId, true);
            }

            @Override
            public void setEnabled(String pluginId, boolean enabled) {
                state.put(pluginId, enabled);
            }
        };
        PluginManager manager = new PluginManager(folder, "1.8.57", store);

        List<PluginListing> before = manager.listings();
        assertEquals(1, before.size());
        assertEquals(PluginListing.Status.COMPATIBLE, before.get(0).status());
        assertEquals("1.0.3", before.get(0).version());
        assertEquals("Пример с командой PING", before.get(0).description());

        manager.setEnabled("ARDUINO_DIY", false);

        assertEquals(PluginListing.Status.DISABLED, manager.listings().get(0).status());
        assertTrue(Files.isRegularFile(jar), "jar не должен удаляться");
    }

    private static void writeCard(Path jar, String card) throws Exception {
        try (OutputStream file = Files.newOutputStream(jar);
             JarOutputStream jarOut = new JarOutputStream(file)) {
            jarOut.putNextEntry(new JarEntry(PluginFolderScanner.CARD_ENTRY));
            jarOut.write(card.getBytes(StandardCharsets.UTF_8));
            jarOut.closeEntry();
        }
    }
}
