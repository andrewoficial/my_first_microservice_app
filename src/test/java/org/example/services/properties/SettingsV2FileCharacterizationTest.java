package org.example.services.properties;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Characterization миграции на configAccess.v2.properties. Реальные файлы только в @TempDir. */
class SettingsV2FileCharacterizationTest {
    private static final int N_7 = 7;
    private static final int N_8 = 8;

    @TempDir
    Path configDir;

    @Test
    @DisplayName("Legacy мигрирует один раз, старый файл не перезаписан, потом побеждает v2")
    void migratesOnceAndKeepsLegacySeed() throws Exception {
        Path legacy = configDir.resolve(MyPropertiesFileHandler.LEGACY_FILE_NAME);
        Properties seed = new Properties();
        seed.setProperty("logLevel", "DEBUG");
        seed.setProperty("pwd", "1234");
        seed.setProperty("vegaLogin", "Привет");
        try (OutputStream out = Files.newOutputStream(legacy)) {
            seed.store(out, "legacy");
        }
        byte[] legacyBefore = Files.readAllBytes(legacy);

        MyPropertiesFileHandler first = new MyPropertiesFileHandler(configDir);
        Properties loaded = first.loadPropertiesFromFile();

        assertEquals("DEBUG", loaded.getProperty("logLevel"));
        assertEquals("1234", loaded.getProperty("pwd"));
        assertEquals("Привет", loaded.getProperty("vegaLogin"));

        Path v2 = first.getV2File();
        assertTrue(Files.exists(v2));
        Properties raw = new Properties();
        try (var in = Files.newInputStream(v2)) {
            raw.load(in);
        }
        assertEquals("2", raw.getProperty("configVersion"));
        assertEquals("44 45 42 55 47", raw.getProperty("logLevel"));
        assertEquals("DEBUG", raw.getProperty("logLevel_preview"));
        assertEquals("UTF8", raw.getProperty("logLevel_decode_mode"));
        assertArrayEquals(legacyBefore, Files.readAllBytes(legacy));

        // Меняем legacy уже после миграции: читаться должен v2, а не изменённое семя.
        seed.setProperty("logLevel", "WARN");
        try (OutputStream out = Files.newOutputStream(legacy)) {
            seed.store(out, "legacy");
        }
        MyPropertiesFileHandler second = new MyPropertiesFileHandler(configDir);
        assertEquals("DEBUG", second.loadPropertiesFromFile().getProperty("logLevel"));

        byte[] v2Before = Files.readAllBytes(v2);
        MyPropertiesFileHandler third = new MyPropertiesFileHandler(configDir);
        third.loadPropertiesFromFile();
        assertArrayEquals(v2Before, Files.readAllBytes(v2));
    }

    @Test
    @DisplayName("Массивы пишутся как count + N и не режут запятую внутри элемента")
    void arraysAreStoredPerElement() throws Exception {
        MyPropertiesFileHandler first = new MyPropertiesFileHandler(configDir);
        Properties plain = first.loadPropertiesFromFile();
        MyPropertiesSettingsLoader loader = new MyPropertiesSettingsLoader(first, plain);

        loader.setStringArray("commands", new String[] {"A, B", "C"}, true);
        loader.saveIntegerArray("numbers", new Integer[] {N_7, N_8});

        Properties raw = new Properties();
        try (var in = Files.newInputStream(first.getV2File())) {
            raw.load(in);
        }
        assertEquals("2", raw.getProperty("commands.count"));
        assertEquals("41 2C 20 42", raw.getProperty("commands.0"));
        assertEquals("A, B", raw.getProperty("commands.0_preview"));
        assertEquals("43", raw.getProperty("commands.1"));
        assertEquals("2", raw.getProperty("numbers.count"));
        assertEquals("37", raw.getProperty("numbers.0"));

        MyPropertiesFileHandler second = new MyPropertiesFileHandler(configDir);
        MyPropertiesSettingsLoader reloaded =
                new MyPropertiesSettingsLoader(second, second.loadPropertiesFromFile());
        assertArrayEquals(new String[] {"A, B", "C"}, reloaded.getStringArray("commands", "", 1));
        assertArrayEquals(new Integer[] {N_7, N_8}, reloaded.getIntegerArray("numbers", 0, 1));
    }

    @Test
    @DisplayName("Спецсимволы и пустая строка переживают запись и чтение")
    void specialCharactersAndEmptyValue() throws Exception {
        MyPropertiesFileHandler first = new MyPropertiesFileHandler(configDir);
        first.loadPropertiesFromFile();

        Properties plain = new Properties();
        plain.setProperty("weird", "a\\b\nc\t\"d\"");
        plain.setProperty("empty", "");
        first.updateFileFromProperties(plain);

        Properties raw = new Properties();
        try (var in = Files.newInputStream(first.getV2File())) {
            raw.load(in);
        }
        assertEquals("", raw.getProperty("empty"));
        assertEquals("", raw.getProperty("empty_preview"));
        assertTrue(raw.getProperty("weird_preview").contains("\\n"));

        Properties loaded = new MyPropertiesFileHandler(configDir).loadPropertiesFromFile();
        assertEquals("", loaded.getProperty("empty"));
        assertEquals("a\\b\nc\t\"d\"", loaded.getProperty("weird"));
    }

    @Test
    @DisplayName("Битый v2 откладывается в .corrupt и читается legacy, а не пустота")
    void corruptV2FallsBackToLegacy() throws Exception {
        Path legacy = configDir.resolve(MyPropertiesFileHandler.LEGACY_FILE_NAME);
        Properties seed = new Properties();
        seed.setProperty("logLevel", "DEBUG");
        try (OutputStream out = Files.newOutputStream(legacy)) {
            seed.store(out, "legacy");
        }

        MyPropertiesFileHandler first = new MyPropertiesFileHandler(configDir);
        first.loadPropertiesFromFile();

        Properties broken = new Properties();
        broken.setProperty("configVersion", "2");
        broken.setProperty("logLevel", "ZZ");
        try (OutputStream out = Files.newOutputStream(first.getV2File())) {
            broken.store(out, "broken");
        }

        MyPropertiesFileHandler second = new MyPropertiesFileHandler(configDir);
        Properties loaded = second.loadPropertiesFromFile();

        assertEquals("DEBUG", loaded.getProperty("logLevel"));
        try (var listing = Files.list(configDir)) {
            assertTrue(listing.anyMatch(path -> path.getFileName().toString()
                    .startsWith(MyPropertiesFileHandler.V2_FILE_NAME + ".corrupt-")));
        }
        // Legacy снова стал семенем, значит v2 пересоздан валидным.
        Properties rebuilt = new Properties();
        try (var in = Files.newInputStream(second.getV2File())) {
            rebuilt.load(in);
        }
        assertEquals("2", rebuilt.getProperty("configVersion"));
    }
}
