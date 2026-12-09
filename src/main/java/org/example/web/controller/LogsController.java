package org.example.web.controller;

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
import org.springframework.web.bind.annotation.RestController;

import java.nio.file.Path;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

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
}
