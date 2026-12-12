package org.example.web.controller;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

import lombok.RequiredArgsConstructor;
import org.example.services.loggers.LogFolderService;
import org.springframework.context.annotation.Profile;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Web-управление папкой логов: список, очистка, скачивание архивом.
 * Очистка — деструктивное действие и в SecurityConfig закрыта ролью ADMIN;
 * занятые приложением файлы (открытый EM-LogFile) остаются на месте.
 */
@Profile({ "srv-offline", "srv-online" })
@RestController
@RequestMapping("/api/v1/logs")
@RequiredArgsConstructor
public class LogsController {

    /** Минимальный размер хвоста лога, символов. */
    private static final int MIN_TAIL_CHARS = 1000;

    private final LogFolderService logFolderService;

    @GetMapping("/files")
    public List<LogFolderService.LogFileInfo> files() {
        return logFolderService.list();
    }

    @PostMapping("/clear")
    public LogFolderService.ClearResult clear() {
        return logFolderService.clear();
    }

    @GetMapping("/download")
    public ResponseEntity<FileSystemResource> download() {
        Path zip = logFolderService.zipAll();
        if (zip == null) {
            return ResponseEntity.notFound().build();
        }
        String stamp = ZonedDateTime.now().format(DateTimeFormatter.ofPattern("yyyy.MM.dd"));
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .header("Content-Disposition", "attachment; filename=\"logs_archive_"
                        + stamp + ".zip\"")
                .body(new FileSystemResource(zip));
    }

    /**
     * Содержимое файла лога (хвост). Имя файла ограничено папкой logs:
     * путь обрезается до имени файла и проверяется, что он остался внутри.
     *
     * @param tailChars сколько последних символов отдавать (по умолчанию 60 000)
     */
    @GetMapping("/view")
    public java.util.Map<String, String> view(@RequestParam("name") String name,
                                              @RequestParam(value = "tailChars", defaultValue = "60000")
                                              int tailChars) {
        String safeName = name == null ? ""
                : Path.of(name).getFileName().toString().trim();
        if (safeName.isBlank() || safeName.startsWith(".")) {
            throw badRequest("Недопустимое имя файла");
        }
        Path dir = logFolderService.logsDir().toAbsolutePath().normalize();
        Path file = dir.resolve(safeName).normalize();
        if (!file.startsWith(dir) || !Files.isRegularFile(file)) {
            throw badRequest("Файл не найден: " + safeName);
        }
        try {
            byte[] bytes = Files.readAllBytes(file);
            int from = Math.max(0, bytes.length - Math.max(MIN_TAIL_CHARS, tailChars));
            String content = new String(bytes, from, bytes.length - from,
                    StandardCharsets.UTF_8);
            return java.util.Map.of("name", safeName, "content", content);
        }
        catch (IOException e) {
            throw badRequest("Не удалось прочитать файл: " + e.getMessage());
        }
    }

    private static ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
