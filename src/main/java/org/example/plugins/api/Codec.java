package org.example.plugins.api;

import java.util.List;
import java.util.Map;

/**
 * Преобразование команды в байты и ответа в значения каналов.
 * Кодек не знает про порт, поток, Swing и Spring.
 */
public interface Codec {

    byte[] encode(String commandId, List<String> arguments);

    /** Ключи результата — id каналов из {@link ChannelSpec}. */
    Map<String, Object> decode(String commandId, byte[] answer);
}
