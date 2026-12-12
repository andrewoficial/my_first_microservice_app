package org.example.plugins.fixture;

import java.util.List;
import java.util.Map;

import org.example.plugins.api.ChannelSpec;
import org.example.plugins.api.Codec;
import org.example.plugins.api.CommandSpec;
import org.example.plugins.api.DeviceCatalog;

/** Каталог, который тест упаковывает во временный jar как настоящий плагин. */
public final class TestCatalog implements DeviceCatalog {
    public static final int READ_TIMEOUT_MS = 250;
    public static final int DECODED_VALUE = 42;

    @Override
    public String id() {
        return "FIXTURE_CATALOG";
    }

    @Override
    public List<CommandSpec> commands() {
        return List.of(new CommandSpec("READ", "Чтение", READ_TIMEOUT_MS));
    }

    @Override
    public List<ChannelSpec> channels() {
        return List.of(new ChannelSpec("value", "Значение", "ед.", true));
    }

    @Override
    public Codec codec() {
        return new Codec() {
            @Override
            public byte[] encode(String commandId, List<String> arguments) {
                return commandId.getBytes(java.nio.charset.StandardCharsets.UTF_8);
            }

            @Override
            public Map<String, Object> decode(String commandId, byte[] answer) {
                return Map.of("value", DECODED_VALUE);
            }
        };
    }
}
