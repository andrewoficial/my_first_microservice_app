package org.example.services.properties;

/**
 * Как превращать каноничные байты настройки в читаемое {@code *_preview}.
 * <p>
 * {@code UTF_BOM} — UTF - 8 с возможным BOM в начале: BOM убирается только из превью,
 * в HEX-значении остаётся как есть.
 */
public enum SettingDecodeMode {
    UTF_BOM,
    UTF8,
    ASCII,
    LATIN1,
    RAW;

    public static SettingDecodeMode fromStoredName(String raw, SettingDecodeMode fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        for (SettingDecodeMode mode : values()) {
            if (mode.name().equalsIgnoreCase(raw.trim())) {
                return mode;
            }
        }
        return fallback;
    }
}
