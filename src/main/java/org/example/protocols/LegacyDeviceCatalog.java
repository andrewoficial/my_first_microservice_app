package org.example.protocols;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.example.plugins.api.ChannelSpec;
import org.example.plugins.api.Codec;
import org.example.plugins.api.CommandSpec;
import org.example.plugins.api.DeviceCatalog;
import org.example.protocols.command.SingleCommand;
import org.example.protocols.device.DeviceCommandRegistry;

/**
 * Каталог встроенного прибора поверх старого command registry. Это read-only
 * фасад: опрос, порт и парсеры остаются на прежнем пути.
 */
final class LegacyDeviceCatalog implements DeviceCatalog {

    private final String id;
    private final DeviceCommandRegistry registry;
    private final long timeoutMs;
    private final List<ChannelSpec> channels;
    private final Codec codec;
    private final boolean usesCatalogDecode;

    LegacyDeviceCatalog(String id, DeviceCommandRegistry registry, long timeoutMs,
                        List<ChannelSpec> channels,
                        Map<String, List<String>> channelIdsByCommand) {
        this(id, registry, timeoutMs, channels, channelIdsByCommand, false);
    }

    LegacyDeviceCatalog(String id, DeviceCommandRegistry registry, long timeoutMs,
                        List<ChannelSpec> channels,
                        Map<String, List<String>> channelIdsByCommand,
                        boolean usesCatalogDecode) {
        this.id = id;
        this.registry = registry;
        this.timeoutMs = timeoutMs;
        this.channels = List.copyOf(channels);
        this.usesCatalogDecode = usesCatalogDecode;
        Set<String> textChannels = new LinkedHashSet<>();
        for (ChannelSpec channel : channels) {
            if (!channel.numeric()) {
                textChannels.add(channel.id());
            }
        }
        this.codec = new LegacyCodec(registry, channelIdsByCommand, textChannels);
    }

    @Override
    public String id() {
        return id;
    }

    @Override
    public List<CommandSpec> commands() {
        Map<String, SingleCommand> pool = registry.getCommandList().getCommandPool();
        Map<String, SingleCommand> unique = new LinkedHashMap<>();
        for (SingleCommand command : pool.values()) {
            unique.putIfAbsent(command.getMapKey(), command);
        }
        List<CommandSpec> result = new ArrayList<>();
        for (SingleCommand command : unique.values()) {
            String title = command.getDescription();
            if (title == null || title.isBlank()) {
                title = command.getMapKey();
            }
            String commandId = command.getMapKey();
            // Modbus-протоколы IGM10/12 публикуют mapKey "001".."888",
            // а в GUI и правилах команда называется getConc/getVersion.
            if (commandId != null && commandId.matches("\\d+")
                    && command.getGuiName() != null && !command.getGuiName().isBlank()) {
                commandId = command.getGuiName();
            }
            result.add(new CommandSpec(commandId, title, timeoutMs));
        }
        return List.copyOf(result);
    }

    @Override
    public List<ChannelSpec> channels() {
        return channels;
    }

    @Override
    public Codec codec() {
        return codec;
    }

    @Override
    public boolean usesCatalogDecode() {
        return usesCatalogDecode;
    }
}
