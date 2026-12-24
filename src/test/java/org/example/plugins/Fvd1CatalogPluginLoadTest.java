package org.example.plugins;

import org.example.plugins.api.ChannelSpec;
import org.example.plugins.api.CommandSpec;
import org.example.plugins.api.DeviceCatalog;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Сквозная проверка сценария заказчика: плагин FVD-1 (13 команд документа
 * «FVD-1_Протокол ASCII») собирается в jar, кладётся в папку plugins/ и
 * загружается настоящим {@link PluginLoader} слона <b>2.0.2</b> без обновления
 * программы. Кодек проверяется на все 13 команд: точные кадры, разбор ответов
 * (включая CRLF и опечатку документа @RATL/@RATH).
 */
class Fvd1CatalogPluginLoadTest {

    private static final String HOST_VERSION = "2.0.2"; // версия у заказчика

    @Test
    @DisplayName("jar FVD-1 собирается и загружается PluginLoader слона 2.0.2")
    void pluginJarLoadsIntoHost() throws Exception {
        Path tempDir = Files.createTempDirectory("fvd1-plugin-test");
        Path jar = buildPluginJar(tempDir);

        PluginLoader loader = new PluginLoader(HOST_VERSION);
        try (PluginLoadResult result = loader.load(tempDir)) {
            assertEquals(1, result.plugins().size(),
                    "плагин должен загрузиться: " + skippedReasons(result));
            assertEquals(0, result.skipped().size(), skippedReasons(result));

            DeviceCatalog catalog = result.plugins().get(0).catalog();
            assertEquals("FVD1", catalog.id());
            assertTrue(catalog.usesCatalogDecode(), "NEW-разбор из кодека");

            // 13 команд документа
            List<CommandSpec> commands = catalog.commands();
            assertEquals(13, commands.size());
            for (String id : new String[]{"getMode", "getUh", "getUl", "getTh", "getTl",
                    "setUh", "setUl", "setTh", "setTl", "setTp",
                    "singlePulse", "startSequence", "stop"}) {
                assertTrue(commands.stream().anyMatch(c -> c.id().equals(id)),
                        "нет команды " + id);
            }

            // 5 каналов из карточки
            List<ChannelSpec> channels = catalog.channels();
            assertEquals(5, channels.size());
            assertEquals("mode", channels.get(0).id());
            assertFalse(channels.get(0).numeric());   // режим — строка
            assertEquals("В", channels.get(1).unit()); // амплитуда

            codecChecks(catalog);
        }
    }

    @Test
    @DisplayName("карточка: ключи и совместимость с 2.0.2 (minHostVersion 1.8.0)")
    void pluginCardIsComplete() throws Exception {
        Path card = Path.of("plugin-samples", "fvd1", "META-INF", "elephant-plugin.properties");
        assumeTrue(Files.exists(card), "карточка плагина отсутствует");
        String text = Files.readString(card, StandardCharsets.UTF_8);
        for (String key : new String[]{"id=", "title=", "version=", "date=",
                "apiVersion=1.0.0", "mainClass=", "channels=", "minHostVersion=1.8.0"}) {
            assertTrue(text.contains(key), "в карточке нет " + key);
        }
        assertEquals("FVD1", valueOf(text, "id"));
        assertEquals("org.example.plugins.samples.Fvd1Catalog", valueOf(text, "mainClass"));
    }

    // ------------------------------------------------------------------
    // Кодек: все 13 команд
    // ------------------------------------------------------------------

    private void codecChecks(DeviceCatalog catalog) {
        // запросы чтений и действий — точные байты
        checkEncode(catalog, "getMode", "@RDMD");
        checkEncode(catalog, "getUh", "@RDUH");
        checkEncode(catalog, "getUl", "@RDUL");
        checkEncode(catalog, "getTh", "@RDTH");
        checkEncode(catalog, "getTl", "@RDTL");
        checkEncode(catalog, "singlePulse", "@ST1P");
        checkEncode(catalog, "startSequence", "@STNP");
        checkEncode(catalog, "stop", "@STOP");

        // записи: префикс + пробел + аргумент
        checkEncode(catalog, "setUh", "@WRUH 6000", "6000");
        checkEncode(catalog, "setUl", "@WRUL 2500", "2500");
        checkEncode(catalog, "setTh", "@WRTH 100", "100");
        checkEncode(catalog, "setTl", "@WRTL 50", "50");
        checkEncode(catalog, "setTp", "@WRTP 1000", "1000");

        // запись без аргумента — ошибка кодека
        try {
            catalog.codec().encode("setUh", List.of());
            throw new AssertionError("setUh без аргумента должен падать");
        } catch (IllegalArgumentException expected) {
            // ок
        }

        // разбор ответов чтений (с CRLF, как приходит из порта)
        assertEquals(Map.of("uh", 5000.0),
                catalog.codec().decode("getUh", bytes("@RAUH 5000\r\n")));
        assertEquals(Map.of("ul", 2500.0),
                catalog.codec().decode("getUl", bytes("@RAUL 2500\r\n")));
        assertEquals(Map.of("th", 100.0),
                catalog.codec().decode("getTh", bytes("@RATH 100\r\n")));

        // опечатка документа: на RDTL отвечают @RATL или @RATH
        assertEquals(Map.of("tl", 50.0),
                catalog.codec().decode("getTl", bytes("@RATL 50\r\n")));
        assertEquals(Map.of("tl", 50.0),
                catalog.codec().decode("getTl", bytes("@RATH 50\r\n")));

        // режим: Manual / Auto
        assertEquals(Map.of("mode", "Manual"),
                catalog.codec().decode("getMode", bytes("@RAMD Manual\r\n")));
        assertEquals(Map.of("mode", "Auto"),
                catalog.codec().decode("getMode", bytes("@RAMD Auto\r\n")));

        // подтверждения записей и действий
        for (String[] pair : new String[][]{
                {"setUh", "@WRUH OK"}, {"setUl", "@WRUL OK"},
                {"setTh", "@WRTH OK"}, {"setTl", "@WRTL OK"}, {"setTp", "@WRTP OK"},
                {"singlePulse", "@ST1P OK"}, {"startSequence", "@STNP OK"},
                {"stop", "@STOP OK"}}) {
            assertEquals(Map.of("ok", 1),
                    catalog.codec().decode(pair[0], bytes(pair[1] + "\r\n")), pair[0]);
        }

        // мусор/чужой префикс → пусто (ответ остаётся на legacy-разборе)
        assertTrue(catalog.codec().decode("getUh", bytes("@RAUL 400")).isEmpty());
        assertTrue(catalog.codec().decode("getUh", bytes("@RAUH abc")).isEmpty());
        assertTrue(catalog.codec().decode("getUh", new byte[0]).isEmpty());

        // граничные значения int
        assertEquals(Map.of("uh", 2147483647.0),
                catalog.codec().decode("getUh", bytes("@RAUH 2147483647\r\n")));
    }

    private void checkEncode(DeviceCatalog catalog, String commandId, String expected, String... args) {
        assertArrayEqualsAscii(expected, catalog.codec().encode(commandId, List.of(args)));
    }

    private static void assertArrayEqualsAscii(String expected, byte[] actual) {
        assertEquals(expected, new String(actual, StandardCharsets.US_ASCII));
    }

    private static byte[] bytes(String s) {
        return s.getBytes(StandardCharsets.US_ASCII);
    }

    private static String valueOf(String text, String key) {
        for (String line : text.split("\n")) {
            if (line.startsWith(key + "=")) {
                return line.substring(key.length() + 1).trim();
            }
        }
        return "";
    }

    private static String skippedReasons(PluginLoadResult result) {
        StringBuilder sb = new StringBuilder();
        for (PluginListing listing : result.skipped()) {
            sb.append(listing.fileName()).append(" — ").append(listing.logLine()).append("; ");
        }
        return sb.toString();
    }

    // ------------------------------------------------------------------
    // Сборка jar (как это сделает заказчик через build.cmd)
    // ------------------------------------------------------------------

    private Path buildPluginJar(Path targetDir) throws IOException {
        Path source = Path.of("plugin-samples", "fvd1", "src",
                "org", "example", "plugins", "samples", "Fvd1Catalog.java");
        assumeTrue(Files.exists(source), "исходник плагина отсутствует: " + source);

        String userHome = System.getProperty("user.home");
        Path apiJar = Path.of(userHome, ".m2", "repository", "org", "example",
                "plugin-api", "1.0.0", "plugin-api-1.0.0.jar");
        assumeTrue(Files.exists(apiJar), "нет plugin-api-1.0.0.jar в локальном Maven");

        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        assumeTrue(compiler != null, "запуск на JRE — компилятор недоступен");

        Path classesDir = targetDir.resolve("classes");
        Files.createDirectories(classesDir);
        int code = compiler.run(null, null, null,
                "-encoding", "UTF-8",
                "-classpath", apiJar.toString(),
                "-d", classesDir.toString(),
                source.toString());
        assertEquals(0, code, "компиляция плагина должна пройти без ошибок");

        Path card = Path.of("plugin-samples", "fvd1", "META-INF", "elephant-plugin.properties");
        assumeTrue(Files.exists(card), "карточка плагина отсутствует");

        Path jar = targetDir.resolve("fvd1-1.0.0.jar");
        return writeJar(jar, classesDir, card);
    }

    private static Path writeJar(Path jar, Path classesDir, Path card) throws IOException {
        try (JarOutputStream out = new JarOutputStream(Files.newOutputStream(jar))) {
            out.putNextEntry(new JarEntry("META-INF/"));
            out.closeEntry();
            out.putNextEntry(new JarEntry("META-INF/MANIFEST.MF"));
            out.write("Manifest-Version: 1.0\r\n".getBytes(StandardCharsets.US_ASCII));
            out.closeEntry();
            out.putNextEntry(new JarEntry("META-INF/elephant-plugin.properties"));
            out.write(Files.readAllBytes(card));
            out.closeEntry();
            try (var walk = Files.walk(classesDir)) {
                for (Path classFile : walk.filter(Files::isRegularFile).toList()) {
                    String entry = classesDir.relativize(classFile).toString()
                            .replace('\\', '/');
                    out.putNextEntry(new JarEntry(entry));
                    out.write(Files.readAllBytes(classFile));
                    out.closeEntry();
                }
            }
        }
        return jar;
    }
}