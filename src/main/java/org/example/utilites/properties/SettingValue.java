package org.example.utilites.properties;

import java.util.List;

/**
 * Прочитанная настройка: каноничные байты, превью и режим его получения.
 * {@code warnings} — расхождения формата; значение при этом уже приведено к fallback.
 */
public record SettingValue(byte[] value, String preview, SettingDecodeMode mode, List<String> warnings) {

    public SettingValue {
        value = value.clone();
        warnings = List.copyOf(warnings);
    }

    @Override
    public byte[] value() {
        return value.clone();
    }
}
