package org.example.plugins;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;

import org.example.plugins.api.DeviceCatalog;

/** Итог обхода папки плагинов: что загрузилось и что пропущено с причиной. */
public final class PluginLoadResult implements AutoCloseable {

    private final List<LoadedPlugin> plugins;
    private final List<PluginListing> skipped;

    PluginLoadResult(List<LoadedPlugin> plugins, List<PluginListing> skipped) {
        this.plugins = List.copyOf(plugins);
        this.skipped = List.copyOf(skipped);
    }

    public List<LoadedPlugin> plugins() {
        return plugins;
    }

    public List<DeviceCatalog> catalogs() {
        return plugins.stream().map(LoadedPlugin::catalog).toList();
    }

    public List<PluginListing> skipped() {
        return skipped;
    }

    @Override
    public void close() {
        IOException failure = null;
        for (LoadedPlugin plugin : plugins) {
            try {
                plugin.close();
            }
            catch (IOException e) {
                if (failure == null) {
                    failure = e;
                }
                else {
                    failure.addSuppressed(e);
                }
            }
        }
        if (failure != null) {
            throw new UncheckedIOException(failure);
        }
    }
}
