package org.example.plugins;

import java.nio.file.Path;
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

    private PluginListing withSavedState(PluginListing listing) {
        if (listing.status() == PluginListing.Status.COMPATIBLE
                && listing.card() != null
                && !stateStore.isEnabled(listing.card().id())) {
            return PluginListing.disabled(listing);
        }
        return listing;
    }
}
