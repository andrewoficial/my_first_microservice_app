package org.example.services.loggers;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Сценарий «папка логов»: список, очистка и zip-архив.
 * Папка в сервисе относительная ({@code logs}); в тестах подменяем её
 * переопределением {@link LogFolderService#logsDir()} на {@code @TempDir},
 * чтобы не задевать реальную папку логов рабочего каталога.
 */
class LogFolderServiceTest {
    private static final int N_5 = 5;

    @TempDir
    Path tempDir;

    private LogFolderService serviceOver(Path dir) {
        return new LogFolderService() {
            @Override
            public Path logsDir() {
                return dir;
            }
        };
    }

    @Test
    @DisplayName("list: отсутствующая папка даёт пустой список, существующая — файлы по имени")
    void listFiles() throws IOException {
        assertTrue(serviceOver(tempDir.resolve("nope")).list().isEmpty());

        Path dir = tempDir.resolve("logs");
        Files.createDirectory(dir);
        Files.writeString(dir.resolve("b.csv"), "bravo");
        Files.writeString(dir.resolve("a.log"), "alpha");

        var files = serviceOver(dir).list();
        assertEquals(2, files.size());
        assertEquals("a.log", files.get(0).name());
        assertEquals(N_5, files.get(0).sizeBytes());
        assertTrue(files.get(0).modifiedIso() != null && !files.get(0).modifiedIso().isBlank());
    }

    @Test
    @DisplayName("clear: удаляет regular-файлы, reports deleted")
    void clearDeletesFiles() throws IOException {
        Path dir = tempDir.resolve("logs");
        Files.createDirectory(dir);
        Files.writeString(dir.resolve("a.log"), "alpha");
        Files.writeString(dir.resolve("b.csv"), "bravo");
        Files.createDirectory(dir.resolve("subdir")); // каталоги не трогаем

        LogFolderService.ClearResult result = serviceOver(dir).clear();

        assertEquals(2, result.deleted());
        assertEquals(0, result.locked());
        assertEquals(0, serviceOver(dir).list().size());
        assertTrue(Files.exists(dir.resolve("subdir")), "подкаталог должен остаться");
    }

    @Test
    @DisplayName("zipAll: без логов null; с файлами — архив с ожидаемым составом")
    void zipAllRoundTrip() throws IOException {
        LogFolderService empty = serviceOver(tempDir.resolve("logs-empty"));
        assertNull(empty.zipAll());

        Path dir = tempDir.resolve("logs");
        Files.createDirectory(dir);
        Files.writeString(dir.resolve("x.log"), "x-ray");
        Files.writeString(dir.resolve("y.log"), "y-ke");

        Path zip = serviceOver(dir).zipAll();
        assertNotNull(zip);
        assertTrue(Files.exists(zip));
        assertTrue(zip.getFileName().toString().startsWith("logs_archive_"));

        int entries = 0;
        boolean sawX = false;
        try (ZipInputStream in = new ZipInputStream(Files.newInputStream(zip))) {
            ZipEntry entry;
            while ((entry = in.getNextEntry()) != null) {
                entries++;
                sawX |= "x.log".equals(entry.getName());
            }
        }
        assertEquals(2, entries);
        assertTrue(sawX);
    }
}
