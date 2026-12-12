package org.example.plugins;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PluginFolderScannerTest {

    @TempDir
    Path folder;

    private final PluginFolderScanner scanner = new PluginFolderScanner();

    @Test
    @DisplayName("Совместимый плагин пишет имя, версию и дату; чужой минимум отвергается")
    void listsCompatibleAndIncompatibleCards() throws Exception {
        writeCard(folder.resolve("arduino-diy-1.0.3.jar"), """
                id=ARDUINO_DIY
                title=протокол ARDUINO_DIY
                version=1.0.3
                date=17.12.2026
                apiVersion=1.0.0
                mainClass=org.example.plugins.samples.ArduinoDiyCatalog
                minHostVersion=1.8.0
                """);
        writeCard(folder.resolve("future-sensor.jar"), """
                id=FUTURE
                title=протокол FUTURE
                version=0.1.0
                date=01.01.2027
                apiVersion=1.0.0
                mainClass=org.example.plugins.samples.ArduinoDiyCatalog
                minHostVersion=2.1.5
                """);

        List<PluginListing> found = scanner.scan(folder, "1.8.57");

        assertEquals(2, found.size());
        assertEquals(PluginListing.Status.COMPATIBLE, found.get(0).status());
        assertEquals("протокол ARDUINO_DIY ver 1.0.3 от 17.12.2026",
                found.get(0).logLine().substring(found.get(0).logLine().indexOf("протокол"),
                        found.get(0).logLine().indexOf(" —")));
        assertTrue(found.get(0).logLine().contains("совместим со слоном 1.8.57"));
        assertEquals(PluginListing.Status.INCOMPATIBLE, found.get(1).status());
        assertTrue(found.get(1).logLine().contains("нужна версия 2.1.5 и выше"));
    }

    @Test
    @DisplayName("1.8 считается не ниже 1.8.0, 1.10 выше 1.9")
    void comparesNumericTails() throws Exception {
        writeCard(folder.resolve("short.jar"), """
                id=SHORT
                version=1.0.0
                apiVersion=1.0.0
                mainClass=org.example.plugins.samples.ArduinoDiyCatalog
                minHostVersion=1.8.0
                """);
        List<PluginListing> shortHost = scanner.scan(folder, "1.8");
        assertEquals(PluginListing.Status.COMPATIBLE, shortHost.get(0).status());

        writeCard(folder.resolve("wider.jar"), """
                id=WIDER
                version=1.0.0
                apiVersion=1.0.0
                mainClass=org.example.plugins.samples.ArduinoDiyCatalog
                minHostVersion=1.9
                """);
        List<PluginListing> wider = scanner.scan(folder, "1.10.0");
        assertEquals(PluginListing.Status.COMPATIBLE, wider.get(1).status());
    }

    @Test
    @DisplayName("Jar без карточки, битая карточка и неразобранная версия слона не роняют обход")
    void skipsForeignAndBrokenJars() throws Exception {
        writeCard(folder.resolve("notes.jar"), "hello");
        writeCard(folder.resolve("half.jar"), """
                id=HALF
                version=1.0.0
                """);
        writeCard(folder.resolve("ok.jar"), """
                id=OK
                title=протокол OK
                version=1.0.0
                apiVersion=1.0.0
                mainClass=org.example.plugins.samples.ArduinoDiyCatalog
                minHostVersion=1.0.0
                """);

        List<PluginListing> found = scanner.scan(folder, "@project.version@");

        assertEquals(PluginListing.Status.BROKEN, found.get(0).status());
        assertEquals(PluginListing.Status.NOT_A_PLUGIN, found.get(1).status());
        assertEquals(PluginListing.Status.INCOMPATIBLE, found.get(2).status());
        assertTrue(found.get(2).logLine().contains("версия слона не разобрана"));
    }

    @Test
    @DisplayName("Нет папки и пустая папка дают одну строку, без исключения")
    void missingAndEmptyFolder() throws Exception {
        List<PluginListing> missing = scanner.scan(folder.resolve("nope"), "1.8.57");
        assertEquals(PluginListing.Status.NO_FOLDER, missing.get(0).status());

        List<PluginListing> empty = scanner.scan(folder, "1.8.57");
        assertEquals(PluginListing.Status.EMPTY_FOLDER, empty.get(0).status());
        assertTrue(empty.get(0).logLine().contains("пуста"));
    }

    private static void writeCard(Path jar, String cardText) throws Exception {
        boolean isCard = cardText.contains("id=");
        try (OutputStream file = Files.newOutputStream(jar);
             JarOutputStream jarOut = new JarOutputStream(file)) {
            String entryName = isCard ? PluginFolderScanner.CARD_ENTRY : "readme.txt";
            jarOut.putNextEntry(new JarEntry(entryName));
            jarOut.write(cardText.getBytes(StandardCharsets.UTF_8));
            jarOut.closeEntry();
        }
    }
}
