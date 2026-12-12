package org.example.plugins;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Properties;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Хранит включение/отключение плагинов в обычном properties-файле настроек.
 * Ключ строится из id плагина, поэтому переименование jar состояние не сбрасывает.
 */
public final class FilePluginStateStore implements PluginStateStore {

    /** Путь рядом с остальными настройками приложения. */
    public static final Path DEFAULT_FILE = Path.of("config", "plugins.properties");

    private static final Logger log = LoggerFactory.getLogger(FilePluginStateStore.class);
    private static final String PREFIX = "plugin.";
    private static final String SUFFIX = ".enabled";

    private final Path file;
    private final Properties entries = new Properties();

    public FilePluginStateStore(Path file) {
        if (file == null) {
            throw new IllegalArgumentException("путь к настройкам плагинов не задан");
        }
        this.file = file;
        load();
    }

    @Override
    public synchronized boolean isEnabled(String pluginId) {
        return Boolean.parseBoolean(entries.getProperty(key(pluginId), "true"));
    }

    @Override
    public synchronized void setEnabled(String pluginId, boolean enabled) {
        entries.setProperty(key(pluginId), Boolean.toString(enabled));
        save();
    }

    private static String key(String pluginId) {
        if (pluginId == null || pluginId.isBlank()) {
            throw new IllegalArgumentException("id плагина не может быть пустым");
        }
        return PREFIX + pluginId.trim() + SUFFIX;
    }

    private void load() {
        if (!Files.isRegularFile(file)) {
            return;
        }
        try (InputStreamReader reader = new InputStreamReader(
                Files.newInputStream(file), StandardCharsets.UTF_8)) {
            entries.load(reader);
        }
        catch (IOException e) {
            log.warn("Не удалось прочитать состояние плагинов из {}: {}", file, e.getMessage());
        }
    }

    private void save() {
        Path parent = file.getParent();
        if (parent == null) {
            throw new IllegalStateException("нет папки для файла состояния плагинов: " + file);
        }
        Path temp = file.resolveSibling(file.getFileName() + ".tmp");
        try {
            Files.createDirectories(parent);
            try (Writer writer = new OutputStreamWriter(
                    Files.newOutputStream(temp), StandardCharsets.UTF_8)) {
                entries.store(writer, "Включение плагинов. Удалить строку = включить по умолчанию.");
            }
            try {
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE);
            }
            catch (AtomicMoveNotSupportedException e) {
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
            }
        }
        catch (IOException e) {
            throw new IllegalStateException("Не удалось сохранить состояние плагинов в " + file, e);
        }
    }
}
