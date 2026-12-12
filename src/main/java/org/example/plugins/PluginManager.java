package org.example.plugins;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;

/**
 * Список плагинов для окна управления. Сканирует карточки, но не загружает
 * классы: включение и отключение — это только запись решения в настройки.
 */
public final class PluginManager {

    private final Path folder;
    private final String hostVersion;
    private final PluginStateStore stateStore;
    private final PluginFolderScanner scanner;

    public PluginManager(Path folder, String hostVersion, PluginStateStore stateStore) {
        this.folder = folder;
        this.hostVersion = hostVersion;
        this.stateStore = stateStore;
        this.scanner = new PluginFolderScanner();
    }

    public Path folder() {
        return folder;
    }

    public String hostVersion() {
        return hostVersion;
    }

    /** Все jar в папке: совместимые, отключённые, чужие и битые. */
    public List<PluginListing> listings() {
        return scanner.scan(folder, hostVersion).stream()
                .map(this::withSavedState)
                .toList();
    }

    /** Запоминает включение/отключение; jar остаётся в папке нетронутым. */
    public void setEnabled(String pluginId, boolean enabled) {
        stateStore.setEnabled(pluginId, enabled);
    }

    /**
     * Добавляет jar-плагин в папку из файла на диске (кнопка «Добавить плагин»
     * в Swing-окне).
     *
     * @return путь к добавленному jar
     * @throws IOException              ошибка копирования
     * @throws IllegalArgumentException имя не заканчивается на .jar
     * @throws IllegalStateException    jar с таким именем уже лежит в папке
     */
    public Path installJar(Path sourceJar) throws IOException {
        String name = sourceJar == null ? null : sourceJar.getFileName().toString();
        try (InputStream in = Files.newInputStream(requireSource(sourceJar))) {
            return installJar(in, name);
        }
    }

    /**
     * Добавляет jar-плагин из потока (загрузка через Web). Копия собирается
     * во временный {@code .part}-файл и только потом переименовывается —
     * обрыв загрузки не оставляет битый jar.
     *
     * @return путь к добавленному jar
     * @throws IOException              ошибка записи
     * @throws IllegalArgumentException имя не задано или не заканчивается на .jar
     * @throws IllegalStateException    jar с таким именем уже лежит в папке
     */
    public Path installJar(InputStream content, String fileName) throws IOException {
        String name = safeJarName(fileName);
        Files.createDirectories(folder);
        Path staging = folder.resolve(name + ".part");
        try {
            Files.copy(content, staging, StandardCopyOption.REPLACE_EXISTING);
            Path target = folder.resolve(name);
            try {
                Files.move(staging, target);
            }
            catch (IOException alreadyExists) {
                Files.deleteIfExists(staging);
                throw new IllegalStateException(
                        "Файл \"" + name + "\" уже лежит в папке плагинов", alreadyExists);
            }
            return target;
        }
        finally {
            Files.deleteIfExists(staging);
        }
    }

    private Path requireSource(Path sourceJar) {
        if (sourceJar == null) {
            throw new IllegalArgumentException("Файл плагина не выбран");
        }
        return sourceJar;
    }

    private static String safeJarName(String fileName) {
        if (fileName == null || fileName.isBlank()) {
            throw new IllegalArgumentException("Имя файла плагина пустое");
        }
        // отрезаем возможный путь (браузер может прислать полный путь на Windows)
        String name = Path.of(fileName).getFileName().toString().trim();
        if (!name.toLowerCase().endsWith(".jar")) {
            throw new IllegalArgumentException("Плагин должен быть jar-файлом: " + name);
        }
        return name;
    }

    private PluginListing withSavedState(PluginListing listing) {
        if (listing.status() == PluginListing.Status.COMPATIBLE
                && listing.card() != null
                && !stateStore.isEnabled(listing.card().id())) {
            return PluginListing.disabled(listing);
        }
        return listing;
    }
}
