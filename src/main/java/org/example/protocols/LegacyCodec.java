package org.example.protocols;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.example.plugins.api.Codec;
import org.example.protocols.command.ArgumentDescriptor;
import org.example.protocols.command.SingleCommand;
import org.example.protocols.device.DeviceCommandRegistry;
import org.example.services.pooling.answers.AnswerValues;

/**
 * Переходный кодек: encode/decode делегируются существующим {@link SingleCommand}.
 * Терминатор (CR/CRLF) сюда не входит — его по-прежнему добавляет транспорт.
 */
final class LegacyCodec implements Codec {

    private final DeviceCommandRegistry registry;
    private final Map<String, List<String>> channelIdsByCommand;
    private final Set<String> textChannels;

    LegacyCodec(DeviceCommandRegistry registry,
                Map<String, List<String>> channelIdsByCommand,
                Set<String> textChannels) {
        this.registry = registry;
        this.channelIdsByCommand = Map.copyOf(channelIdsByCommand);
        this.textChannels = Set.copyOf(textChannels);
    }

    @Override
    public byte[] encode(String commandId, List<String> arguments) {
        SingleCommand command = command(commandId);
        return command.build(argumentMap(command, arguments));
    }

    @Override
    public Map<String, Object> decode(String commandId, byte[] answer) {
        SingleCommand command = command(commandId);
        AnswerValues values = command.parse(answer);
        if (values == null) {
            return Map.of();
        }
        List<String> ids = channelIdsByCommand.getOrDefault(command.getMapKey(), List.of("value"));
        Map<String, Object> result = new LinkedHashMap<>();
        int count = Math.min(ids.size(), values.getValues().length);
        for (int i = 0; i < count; i++) {
            String id = ids.get(i);
            Object value = textChannels.contains(id)
                    ? values.getUnits()[i]
                    : values.getValues()[i];
            result.put(id, value == null ? "" : value);
        }
        return Map.copyOf(result);
    }

    private SingleCommand command(String commandId) {
        SingleCommand command = registry.getCommandList().getCommand(commandId);
        if (command == null) {
            throw new IllegalArgumentException("неизвестная команда " + commandId);
        }
        return command;
    }

    private static Map<String, Object> argumentMap(SingleCommand command,
                                                   List<String> arguments) {
        if (arguments == null || arguments.isEmpty()) {
            return Map.of();
        }
        List<ArgumentDescriptor> descriptors = command.getArguments();
        Map<String, Object> args = new HashMap<>();
        for (int i = 0; i < arguments.size(); i++) {
            String name = i < descriptors.size() ? descriptors.get(i).getName() : "value";
            Class<?> type = i < descriptors.size() ? descriptors.get(i).getType() : Object.class;
            args.put(name, convert(arguments.get(i), type));
        }
        return args;
    }

    private static Object convert(String raw, Class<?> type) {
        String value = raw == null ? "" : raw.trim();
        if (type == Integer.class || type == int.class) {
            return Integer.parseInt(value);
        }
        if (type == Float.class || type == float.class) {
            return Float.parseFloat(value.replace(',', '.'));
        }
        if (type == Double.class || type == double.class) {
            return Double.parseDouble(value.replace(',', '.'));
        }
        if (type == Boolean.class || type == boolean.class) {
            return Boolean.parseBoolean(value);
        }
        if (type == String.class) {
            return raw;
        }
        if (value.matches("[-+]?\\d+")) {
            return Integer.parseInt(value);
        }
        if (value.matches("[-+]?\\d*[.,]\\d+")) {
            return Double.parseDouble(value.replace(',', '.'));
        }
        return raw;
    }
}
