package org.example.plugins.api;

import java.io.IOException;

/**
 * Многошаговый опрос на уже открытом канале: один вызов {@link #poll(Transport)} —
 * один такт. Поток и файл лога плагину не принадлежат.
 */
public interface Session extends AutoCloseable {

    void poll(Transport transport) throws IOException;

    @Override
    default void close() throws IOException {
    }
}
