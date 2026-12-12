package org.example.plugins;

import java.io.IOException;
import java.net.URL;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.example.plugins.api.DeviceCatalog;
import org.example.plugins.api.PluginApiVersion;
import org.example.plugins.api.PluginCard;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Загружает совместимые jar из папки плагинов. Каждый jar получает свой
 * {@link PluginClassLoader}; сбой одного плагина не прерывает обход остальных.
 */
public final class PluginLoader {

    private static final Logger log = LoggerFactory.getLogger(PluginLoader.class);

    private final String hostVersion;
    private final PluginStateStore stateStore;
    private final PluginFolderScanner scanner = new PluginFolderScanner();

    public PluginLoader(String hostVersion) {
        this(hostVersion, PluginStateStore.alwaysEnabled());
    }

    public PluginLoader(String hostVersion, PluginStateStore stateStore) {
        this.hostVersion = hostVersion;
        this.stateStore = stateStore == null ? PluginStateStore.alwaysEnabled() : stateStore;
    }

    /** Обходит папку и возвращает только действительно загруженные каталоги. */
    public PluginLoadResult load(Path folder) {
        List<PluginListing> listings = scanner.scan(folder, hostVersion);
        List<LoadedPlugin> loaded = new ArrayList<>();
        List<PluginListing> skipped = new ArrayList<>();
        for (PluginListing listing : listings) {
            if (listing.status() != PluginListing.Status.COMPATIBLE) {
                skipped.add(listing);
                log.info(listing.logLine());
                continue;
            }
            if (!stateStore.isEnabled(listing.card().id())) {
                PluginListing disabled = PluginListing.disabled(listing);
                skipped.add(disabled);
                log.info(disabled.logLine());
                continue;
            }
            try {
                loaded.add(loadOne(folder, listing));
            }
            catch (Exception | LinkageError e) {
                PluginListing broken = PluginListing.broken(listing.fileName(), describe(e));
                skipped.add(broken);
                log.warn(broken.logLine(), e);
            }
        }
        return new PluginLoadResult(loaded, skipped);
    }

    private LoadedPlugin loadOne(Path folder, PluginListing listing) throws Exception {
        PluginCard card = listing.card();
        if (card == null) {
            throw new IllegalStateException("карточка плагина не прочитана");
        }
        validate(card);
        Path jar = folder.resolve(listing.fileName());
        PluginClassLoader classLoader = new PluginClassLoader(
                new URL[]{jar.toUri().toURL()}, PluginCard.class.getClassLoader());
        try {
            Class<?> mainClass = Class.forName(card.mainClass(), true, classLoader);
            if (!DeviceCatalog.class.isAssignableFrom(mainClass)) {
                throw new IllegalStateException("главный класс не реализует DeviceCatalog: "
                        + card.mainClass());
            }
            DeviceCatalog catalog = (DeviceCatalog) mainClass.getDeclaredConstructor().newInstance();
            if (!card.id().equals(catalog.id())) {
                throw new IllegalStateException("id каталога " + catalog.id()
                        + " не совпадает с id карточки " + card.id());
            }
            return new LoadedPlugin(card, catalog, classLoader);
        }
        catch (Exception e) {
            closeQuietly(classLoader);
            throw e;
        }
        catch (LinkageError e) {
            closeQuietly(classLoader);
            throw e;
        }
    }

    private static void validate(PluginCard card) {
        require(card.id(), "id");
        require(card.version(), "version");
        require(card.apiVersion(), "apiVersion");
        require(card.mainClass(), "mainClass");
        if (!PluginApiVersion.isCompatible(card.apiVersion())) {
            throw new IllegalArgumentException("чужой apiVersion: " + card.apiVersion()
                    + " (нужна мажорная версия " + PluginApiVersion.major(PluginApiVersion.CURRENT) + ")");
        }
    }

    private static void require(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("в карточке нет " + field);
        }
    }

    private static void closeQuietly(PluginClassLoader classLoader) {
        try {
            classLoader.close();
        }
        catch (IOException ignored) {
            log.debug("Не удалось закрыть classloader повреждённого плагина");
        }
    }

    private static String describe(Throwable error) {
        String message = error.getMessage();
        return message == null || message.isBlank()
                ? error.getClass().getSimpleName()
                : error.getClass().getSimpleName() + ": " + message;
    }
}
