package org.example.plugins.api;

import java.util.List;

/**
 * Карточка плагина из {@code META-INF/elephant-plugin.properties}.
 * {@code id} — строковый идентификатор прибора, enum ядра не пополняется.
 */
public record PluginCard(
        String id,
        String title,
        String description,
        String version,
        String date,
        String apiVersion,
        String minHostVersion,
        String mainClass,
        List<String> channels) {

    public PluginCard {
        channels = channels == null ? List.of() : List.copyOf(channels);
        if (description == null || description.isBlank()) {
            description = title;
        }
    }
}
