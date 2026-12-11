package org.example.plugins.api;

/**
 * Версия контракта plugin-api. Мажорную версию ядро не поднимает:
 * плагин, собранный под чужую мажорную версию, не загружается.
 */
public final class PluginApiVersion {

    public static final String CURRENT = "1.0.0";

    private static final int CURRENT_MAJOR = major(CURRENT);

    private PluginApiVersion() {
    }

    /** Совместима ли мажорная версия плагина с текущим ядром. */
    public static boolean isCompatible(String version) {
        return major(version) == CURRENT_MAJOR;
    }

    /** Мажорная компонента версии; {@code -1}, если её нельзя разобрать. */
    public static int major(String version) {
        if (version == null || version.isBlank()) {
            return -1;
        }
        String[] parts = version.trim().split("\\.", 2);
        try {
            return Integer.parseInt(parts[0]);
        } catch (NumberFormatException e) {
            return -1;
        }
    }
}
