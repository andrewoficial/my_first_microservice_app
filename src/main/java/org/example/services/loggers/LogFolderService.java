package org.example.services.loggers;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * Сценарий «папка логов» для обоих UI: список файлов, очистка и архив.
 *
 * <p>Папка логов — относительная {@code logs} (так её резолвит весь остальной
 * код: ViewLogsWindow, EmulatorCommandLog, MyPropertiesFileHandler).
 * Очистка удаляет только regular-файлы в корне папки: файл, открытый
 * приложением в этот момент, на Windows удалить нельзя — он остаётся и
 * учитывается как {@code locked}. Подкаталоги не трогаем.</p>
 */
@Service
@Slf4j
public class LogFolderService {

    private static final DateTimeFormatter ARCHIVE_STAMP =
            DateTimeFormatter.ofPattern("yyyy.MM.dd_HH-mm-ss");

    /** Относительная папка логов — единая точка резолва для сценария. */
    public Path logsDir() {
        return Paths.get("logs");
    }

    public record LogFileInfo(String name, long sizeBytes, String modifiedIso) {
    }

    /** Список файлов логов, отсортированный по имени. Папка может не существовать. */
    public List<LogFileInfo> list() {
        Path dir = logsDir();
        if (!Files.isDirectory(dir)) {
            return List.of();
        }
        List<LogFileInfo> out = new ArrayList<>();
        try (Stream<Path> files = Files.list(dir)) {
            files.filter(Files::isRegularFile).sorted(Comparator.comparing(p -> p.getFileName().toString()))
                    .forEach(p -> {
                        try {
                            out.add(new LogFileInfo(
                                    p.getFileName().toString(),
                                    Files.size(p),
                                    Files.getLastModifiedTime(p).toString()));
                        }
                        catch (IOException e) {
                            log.debug("LogFolder: пропущен недоступный файл {}: {}", p, e.toString());
                        }
                    });
        }
        catch (IOException e) {
            log.warn("LogFolder: не удалось прочитать папку логов: {}", e.toString());
        }
        return out;
    }

    public record ClearResult(int deleted, int locked) {
    }

    /**
     * Удаляет файлы логов; занятые (открытые приложением) остаются.
     *
     * @return сколько удалено и сколько осталось занятыми
     */
    public ClearResult clear() {
        int deleted = 0;
        int locked = 0;
        Path dir = logsDir();
        if (!Files.isDirectory(dir)) {
            return new ClearResult(0, 0);
        }
        try (Stream<Path> files = Files.list(dir)) {
            for (Path p : files.filter(Files::isRegularFile).toList()) {
                try {
                    Files.deleteIfExists(p);
                    deleted++;
                }
                catch (IOException busy) {
                    locked++;
                    log.info("LogFolder: файл {} занят и не удалён", p.getFileName());
                }
            }
        }
        catch (IOException e) {
            log.warn("LogFolder: очистка прервана: {}", e.toString());
        }
        log.info("LogFolder: очистка логов — удалено {}, занято {}", deleted, locked);
        return new ClearResult(deleted, locked);
    }

    /**
     * Складывает все файлы логов в zip во временной папке.
     *
     * @return путь к архиву или {@code null}, если логов нет
     */
    public Path zipAll() {
        List<Path> files = new ArrayList<>();
        Path dir = logsDir();
        if (Files.isDirectory(dir)) {
            try (Stream<Path> stream = Files.list(dir)) {
                stream.filter(Files::isRegularFile).sorted().forEach(files::add);
            }
            catch (IOException e) {
                log.warn("LogFolder: не удалось собрать список для архива: {}", e.toString());
                return null;
            }
        }
        if (files.isEmpty()) {
            return null;
        }
        String stamp = ZonedDateTime.now().format(ARCHIVE_STAMP);
        Path zip = Paths.get(System.getProperty("java.io.tmpdir"),
                "logs_archive_" + stamp + ".zip");
        try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(zip))) {
            for (Path file : files) {
                out.putNextEntry(new ZipEntry(file.getFileName().toString()));
                Files.copy(file, out);
                out.closeEntry();
            }
        }
        catch (IOException e) {
            log.warn("LogFolder: архив не собран: {}", e.toString());
            return null;
        }
        log.info("LogFolder: архив логов {} ({} файлов)", zip.getFileName(), files.size());
        return zip;
    }
}
