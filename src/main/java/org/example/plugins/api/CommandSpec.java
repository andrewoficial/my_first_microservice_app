package org.example.plugins.api;

/**
 * Команда плагина: id, подпись и таймаут ответа. Аргументы передаются строками,
 * их разбор — дело {@link Codec}.
 */
public record CommandSpec(String id, String title, long timeoutMs) {

    public CommandSpec {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("id команды не может быть пустым");
        }
        if (title == null || title.isBlank()) {
            title = id;
        }
        if (timeoutMs <= 0) {
            throw new IllegalArgumentException("timeoutMs должен быть больше нуля");
        }
    }
}
