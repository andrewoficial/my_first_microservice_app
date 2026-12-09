package org.example.web.service;

import org.example.plugins.FilePluginStateStore;
import org.example.plugins.PluginFolderScanner;
import org.example.plugins.PluginListing;
import org.example.plugins.PluginManager;
import org.example.plugins.PluginStateStore;
import org.example.services.SettingsService;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Веб-обвязка над {@link PluginManager} для страницы «Плагины».
 *
 * <p>Живёт в web (не в services): ArchUnit запрещает services зависеть от
 * загрузчика плагинов ({@code org.example.plugins}), а web → plugins
 * разрешено. Контроллер остаётся тонким: вся трансформация listing'ов — здесь.</p>
 *
 * <p>Экземпляр {@link PluginManager} создаётся на каждый запрос — так же, как
 * в Swing-окне: менеджер без состояния, сканирование папки и чтение
 * {@code config/plugins.properties} происходят заново на каждый вызов,
 * поэтому изменения на диске видны сразу.</p>
 */
@Service
public class PluginsWebService {

    private final SettingsService settingsService;

    public PluginsWebService(SettingsService settingsService) {
        this.settingsService = settingsService;
    }

    private PluginManager manager() {
        String hostVersion = settingsService.currentVersion();
        PluginStateStore stateStore = new FilePluginStateStore(
                FilePluginStateStore.DEFAULT_FILE);
        return new PluginManager(
                Path.of(PluginFolderScanner.PLUGINS_DIR_NAME), hostVersion, stateStore);
    }

    /** Строка таблицы плагинов — раскладка повторяет PluginManagerWindow. */
    public record PluginRow(String title, String fileName, String version, String description,
                            String stateText, String statusCode, boolean toggleable,
                            boolean enableAllowed, boolean disableAllowed, String cardId) {
    }

    public record PluginsView(String folder, String summary, List<PluginRow> rows) {
    }

    public PluginsView view() {
        PluginManager manager = manager();
        List<PluginListing> listings = manager.listings();

        List<PluginRow> rows = new ArrayList<>();
        for (PluginListing listing : listings) {
            boolean toggleable = isToggleable(listing);
            String cardId = toggleable && listing.card() != null
                    ? listing.card().id()
                    : null;
            rows.add(new PluginRow(
                    listing.title().isBlank() ? listing.fileName() : listing.title(),
                    listing.fileName(),
                    listing.version().isBlank() ? "—" : listing.version(),
                    listing.description().isBlank() ? "—" : listing.description(),
                    stateText(listing),
                    listing.status().name(),
                    toggleable,
                    toggleable && listing.status() == PluginListing.Status.DISABLED,
                    toggleable && listing.status() == PluginListing.Status.COMPATIBLE,
                    cardId
            ));
        }
        return new PluginsView(manager.folder().toString(), summaryText(listings), List.copyOf(rows));
    }

    /**
     * Включает/отключает плагин по id карточки (пишется в
     * config/plugins.properties, применяется после перезапуска).
     *
     * @throws IllegalArgumentException если плагин нельзя переключить
     */
    public void setEnabled(String cardId, boolean enabled) {
        manager().setEnabled(cardId, enabled);
    }

    /**
     * Добавляет jar-плагин в папку plugins (кнопка «Добавить плагин»).
     *
     * @return имя файла, под которым jar сохранён
     * @throws IOException ошибка записи на диск
     * @throws IllegalArgumentException / IllegalStateException — причины в сообщении
     */
    public String upload(InputStream content, String fileName) throws IOException {
        PluginManager manager = manager();
        return manager.installJar(content, fileName).getFileName().toString();
    }

    private static boolean isToggleable(PluginListing listing) {
        return listing.status() == PluginListing.Status.COMPATIBLE
                || listing.status() == PluginListing.Status.DISABLED;
    }

    private static boolean isFolderProblem(PluginListing listing) {
        return listing.status() == PluginListing.Status.NO_FOLDER
                || listing.status() == PluginListing.Status.EMPTY_FOLDER
                || listing.status() == PluginListing.Status.UNREADABLE_FOLDER;
    }

    private static String stateText(PluginListing listing) {
        return switch (listing.status()) {
            case COMPATIBLE -> "Подключён";
            case DISABLED -> "Отключён";
            case INCOMPATIBLE -> "Несовместим: " + listing.detail();
            case NOT_A_PLUGIN -> "Не плагин";
            case BROKEN -> "Ошибка: " + listing.detail();
            case NO_FOLDER, EMPTY_FOLDER, UNREADABLE_FOLDER -> "Папка недоступна";
        };
    }

    private static String summaryText(List<PluginListing> listings) {
        if (listings.size() == 1 && isFolderProblem(listings.get(0))) {
            return listings.get(0).logLine();
        }
        long enabled = listings.stream()
                .filter(item -> item.status() == PluginListing.Status.COMPATIBLE)
                .count();
        long disabled = listings.stream()
                .filter(item -> item.status() == PluginListing.Status.DISABLED)
                .count();
        long broken = listings.size() - enabled - disabled;
        return "Найдено: " + listings.size()
                + " · подключено: " + enabled
                + " · отключено: " + disabled
                + " · с проблемами: " + broken;
    }
}
