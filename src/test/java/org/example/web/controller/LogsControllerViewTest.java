package org.example.web.controller;

import org.example.services.loggers.LogFolderService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.web.server.ResponseStatusException;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Просмотр файла лога из веба: имя ограничено папкой logs (path traversal
 * закрыт), содержимое отдаётся хвостом.
 */
class LogsControllerViewTest {

    @TempDir
    Path tempDir;

    private LogsController controllerOver(Path dir) {
        return new LogsController(new LogFolderService() {
            @Override
            public Path logsDir() {
                return dir;
            }
        });
    }

    @Test
    @DisplayName("валидное имя: содержимое файла приходит целиком (маленький файл)")
    void viewReturnsContent() throws Exception {
        Path dir = tempDir.resolve("logs");
        Files.createDirectory(dir);
        Files.writeString(dir.resolve("a.log"), "строка 1\nстрока 2");

        Map<String, String> result = controllerOver(dir).view("a.log", 60000);
        assertEquals("a.log", result.get("name"));
        assertEquals("строка 1\nстрока 2", result.get("content"));
    }

    @Test
    @DisplayName("path traversal: ../ и абсолютный путь отклоняются")
    void traversalRejected() throws Exception {
        Path dir = tempDir.resolve("logs");
        Files.createDirectory(dir);
        Path outside = tempDir.resolve("secret.txt");
        Files.writeString(outside, "top secret");

        LogsController controller = controllerOver(dir);
        assertThrows(ResponseStatusException.class, () -> controller.view("../secret.txt", 60000));
        assertThrows(ResponseStatusException.class,
                () -> controller.view(outside.toAbsolutePath().toString(), 60000));
        assertThrows(ResponseStatusException.class, () -> controller.view(".hidden", 60000));
        assertThrows(ResponseStatusException.class, () -> controller.view("no-such-file.log", 60000));
        assertTrue(Files.exists(outside), "чужой файл не тронут");
    }

    @Test
    @DisplayName("хвост: отдаётся не больше tailChars символов")
    void viewReturnsTail() throws Exception {
        Path dir = tempDir.resolve("logs");
        Files.createDirectory(dir);
        Files.writeString(dir.resolve("big.log"), "x".repeat(5000) + "КОНЕЦ");

        Map<String, String> result = controllerOver(dir).view("big.log", 1000);
        // срез байтовый: при разрезе UTF-8 символа длина в символах может быть меньше
        assertTrue(result.get("content").length() <= 1000);
        assertTrue(result.get("content").endsWith("КОНЕЦ"));
    }
}
