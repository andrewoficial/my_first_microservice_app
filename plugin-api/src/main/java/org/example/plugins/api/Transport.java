package org.example.plugins.api;

import java.io.IOException;

/**
 * Канал, который открывает ядро и выдаёт плагину уже готовым.
 * Плагин не создаёт порт, сокет или BLE-соединение.
 */
public interface Transport extends AutoCloseable {

    void write(byte[] payload) throws IOException;

    byte[] read(int maxBytes, long timeoutMs) throws IOException;

    @Override
    default void close() throws IOException {
    }
}
