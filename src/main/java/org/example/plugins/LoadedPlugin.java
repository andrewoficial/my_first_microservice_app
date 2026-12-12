package org.example.plugins;

import java.io.IOException;

import org.example.plugins.api.DeviceCatalog;
import org.example.plugins.api.PluginCard;

/** Загруженный плагин вместе с его изолированным classloader. */
public final class LoadedPlugin implements AutoCloseable {

    private final PluginCard card;
    private final DeviceCatalog catalog;
    private final PluginClassLoader classLoader;

    LoadedPlugin(PluginCard card, DeviceCatalog catalog, PluginClassLoader classLoader) {
        this.card = card;
        this.catalog = catalog;
        this.classLoader = classLoader;
    }

    public PluginCard card() {
        return card;
    }

    public DeviceCatalog catalog() {
        return catalog;
    }

    @Override
    public void close() throws IOException {
        classLoader.close();
    }
}
