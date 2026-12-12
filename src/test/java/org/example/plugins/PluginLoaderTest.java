package org.example.plugins;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.stream.Stream;

import org.example.plugins.fixture.TestCatalog;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PluginLoaderTest {

    @TempDir
    Path folder;

    @Test
    @DisplayName("Совместимый jar отдаёт каталог, commands, channels и codec")
    void loadsCompatibleCatalog() throws Exception {
        writePluginJar("good.jar", card("FIXTURE_CATALOG", "1.0.0", TestCatalog.class.getName()),
                TestCatalog.class);

        try (PluginLoadResult result = new PluginLoader("1.8.57").load(folder)) {
            assertEquals(1, result.plugins().size());
            assertEquals("FIXTURE_CATALOG", result.catalogs().get(0).id());
            assertEquals(1, result.catalogs().get(0).commands().size());
            assertEquals("value", result.catalogs().get(0).channels().get(0).id());
            assertEquals(TestCatalog.DECODED_VALUE,
                    result.catalogs().get(0).codec().decode("READ", new byte[0]).get("value"));
            assertTrue(result.skipped().isEmpty());
        }
    }

    @Test
    @DisplayName("Чужой apiVersion и отсутствие mainClass пропускаются, хороший jar грузится")
    void skipsBadCardsWithoutBlockingGoodOnes() throws Exception {
        writePluginJar("bad-api.jar", card("FIXTURE_CATALOG", "2.0.0", TestCatalog.class.getName()),
                TestCatalog.class);
        writePluginJar("no-main.jar", """
                id=NO_MAIN
                version=1.0.0
                apiVersion=1.0.0
                minHostVersion=1.0.0
                """, TestCatalog.class);
        writePluginJar("good.jar", card("FIXTURE_CATALOG", "1.0.0", TestCatalog.class.getName()),
                TestCatalog.class);

        try (PluginLoadResult result = new PluginLoader("1.8.57").load(folder)) {
            assertEquals(1, result.plugins().size());
            assertEquals(2, result.skipped().size());
            assertTrue(result.skipped().get(0).logLine().contains("чужой apiVersion"));
            assertTrue(result.skipped().get(1).logLine().contains("нет apiVersion или mainClass"));
        }
    }

    @Test
    @DisplayName("Главный класс не DeviceCatalog — плагин пропущен, загрузчик закрыт")
    void skipsWrongMainClass() throws Exception {
        writePluginJar("wrong-main.jar", card("WRONG", "1.0.0", "java.lang.String"), null);

        try (PluginLoadResult result = new PluginLoader("1.8.57").load(folder)) {
            assertTrue(result.plugins().isEmpty());
            assertEquals(1, result.skipped().size());
            assertTrue(result.skipped().get(0).logLine().contains("не реализует DeviceCatalog"));
        }
    }

    @Test
    @DisplayName("Jar без карточки не мешает загрузке соседнего плагина")
    void skipsForeignJar() throws Exception {
        writePluginJar("notes.jar", "hello", null);
        writePluginJar("good.jar", card("FIXTURE_CATALOG", "1.0.0", TestCatalog.class.getName()),
                TestCatalog.class);

        try (PluginLoadResult result = new PluginLoader("1.8.57").load(folder)) {
            assertEquals(1, result.plugins().size());
            assertEquals(1, result.skipped().size());
            assertTrue(result.skipped().get(0).logLine().contains("не плагин слона"));
        }
    }

    @Test
    @DisplayName("Отключённый плагин не открывает classloader и попадает в пропущенные")
    void skipsDisabledPlugin() throws Exception {
        writePluginJar("disabled.jar", card("FIXTURE_CATALOG", "1.0.0", TestCatalog.class.getName()),
                TestCatalog.class);
        FilePluginStateStore store = new FilePluginStateStore(folder.resolve("plugins.properties"));
        store.setEnabled("FIXTURE_CATALOG", false);

        try (PluginLoadResult result = new PluginLoader("1.8.57", store).load(folder)) {
            assertTrue(result.plugins().isEmpty());
            assertEquals(1, result.skipped().size());
            assertEquals(PluginListing.Status.DISABLED, result.skipped().get(0).status());
        }
    }

    private static String card(String id, String apiVersion, String mainClass) {
        return """
                id=%s
                title=тестовый плагин %s
                version=1.0.0
                date=01.12.2026
                apiVersion=%s
                mainClass=%s
                channels=value
                minHostVersion=1.0.0
                """.formatted(id, id, apiVersion, mainClass);
    }

    private void writePluginJar(String fileName, String cardText, Class<?> mainClass)
            throws Exception {
        Path jar = folder.resolve(fileName);
        boolean isCard = cardText.contains("id=");
        try (OutputStream file = Files.newOutputStream(jar);
             JarOutputStream jarOut = new JarOutputStream(file)) {
            String cardEntry = isCard ? PluginFolderScanner.CARD_ENTRY : "readme.txt";
            writeEntry(jarOut, cardEntry, cardText.getBytes(StandardCharsets.UTF_8));
            if (mainClass != null) {
                writeMainClass(jarOut, mainClass);
            }
        }
    }

    private static void writeMainClass(JarOutputStream jarOut, Class<?> mainClass) throws Exception {
        String resource = mainClass.getName().replace('.', '/') + ".class";
        URL classUrl = mainClass.getClassLoader().getResource(resource);
        assertNotNull(classUrl, "нет скомпилированного класса " + resource);
        Path classFile = Path.of(classUrl.toURI());
        String simpleName = mainClass.getSimpleName();
        try (Stream<Path> siblings = Files.list(classFile.getParent())) {
            for (Path sibling : siblings.filter(path -> {
                String name = path.getFileName().toString();
                return name.equals(simpleName + ".class")
                        || name.startsWith(simpleName + "$") && name.endsWith(".class");
            }).sorted().toList()) {
                String entry = resource.substring(0, resource.lastIndexOf('/') + 1)
                        + sibling.getFileName();
                try (InputStream classData = Files.newInputStream(sibling)) {
                    writeEntry(jarOut, entry, classData.readAllBytes());
                }
            }
        }
    }

    private static void writeEntry(JarOutputStream jarOut, String name, byte[] data) throws Exception {
        jarOut.putNextEntry(new JarEntry(name));
        jarOut.write(data);
        jarOut.closeEntry();
    }
}
