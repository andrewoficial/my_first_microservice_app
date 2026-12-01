package org.example.protocols;

/** Строка реестра протоколов: id для конфигурации и подпись для GUI. */
public record ProtocolEntry(String id, String title) {

    public ProtocolEntry {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("id протокола не может быть пустым");
        }
        if (title == null || title.isBlank()) {
            title = id;
        }
    }
}
