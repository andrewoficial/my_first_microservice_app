package org.example.plugins.samples;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.example.plugins.api.ChannelSpec;
import org.example.plugins.api.Codec;
import org.example.plugins.api.CommandSpec;
import org.example.plugins.api.DeviceCatalog;

/**
 * Минимальный каталог-пример: показывает, что внешний jar отдаёт commands,
 * channels и codec, не импортируя Swing, Spring и драйверы каналов.
 */
public final class ArduinoDiyCatalog implements DeviceCatalog {

    private static final List<CommandSpec> COMMANDS =
            List.of(new CommandSpec("PING", "Проверка связи", 1000));

    private static final List<ChannelSpec> CHANNELS =
            List.of(new ChannelSpec("value", "Значение", "ед.", true),
                    new ChannelSpec("raw", "Сырой ответ", "", false));

    private final Codec codec = new ArduinoDiyCodec();

    @Override
    public String id() {
        return "ARDUINO_DIY";
    }

    @Override
    public List<CommandSpec> commands() {
        return COMMANDS;
    }

    @Override
    public List<ChannelSpec> channels() {
        return CHANNELS;
    }

    @Override
    public Codec codec() {
        return codec;
    }

    private static final class ArduinoDiyCodec implements Codec {

        @Override
        public byte[] encode(String commandId, List<String> arguments) {
            String payload = arguments == null || arguments.isEmpty()
                    ? commandId
                    : commandId + " " + String.join(" ", arguments);
            return payload.getBytes(StandardCharsets.UTF_8);
        }

        @Override
        public Map<String, Object> decode(String commandId, byte[] answer) {
            String raw = answer == null ? "" : new String(answer, StandardCharsets.UTF_8).trim();
            Map<String, Object> values = new HashMap<>();
            values.put("value", parseNumber(raw));
            values.put("raw", raw);
            return Map.copyOf(values);
        }

        private static double parseNumber(String raw) {
            String[] parts = raw.trim().split("\\s+");
            if (parts.length == 0 || parts[0].isEmpty()) {
                return 0.0;
            }
            try {
                return Double.parseDouble(parts[0]);
            } catch (NumberFormatException e) {
                return 0.0;
            }
        }
    }
}
