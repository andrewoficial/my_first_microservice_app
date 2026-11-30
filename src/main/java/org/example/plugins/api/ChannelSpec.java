package org.example.plugins.api;

/**
 * Канал прибора: вход графика, правил опроса и лога.
 * {@code numeric} = false означает строковое значение.
 */
public record ChannelSpec(String id, String title, String unit, boolean numeric) {

    public ChannelSpec {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("id канала не может быть пустым");
        }
        if (title == null || title.isBlank()) {
            title = id;
        }
        unit = unit == null ? "" : unit;
    }
}
