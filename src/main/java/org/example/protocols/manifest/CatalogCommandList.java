package org.example.protocols.manifest;

import org.example.plugins.api.ChannelSpec;
import org.example.plugins.api.Codec;
import org.example.plugins.api.CommandSpec;
import org.example.plugins.api.DeviceCatalog;
import org.example.protocols.command.ArgumentDescriptor;
import org.example.protocols.command.CommandType;
import org.example.protocols.command.SingleCommand;
import org.example.protocols.device.DeviceCommandListClass;
import org.example.services.pooling.answers.AnswerValues;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Преобразование внешнего каталога (плагин jar/YAML) в legacy-список команд
 * для области подсказок GUI: каждая команда каталога становится SingleCommand,
 * сборка кадра — через кодек (без аргумента подставляется 0), разбор ответа —
 * значения каналов в порядке каталога.
 */
public final class CatalogCommandList {

    private CatalogCommandList() {
    }

    public static DeviceCommandListClass toCommandList(DeviceCatalog catalog) {
        DeviceCommandListClass list = new DeviceCommandListClass();
        for (CommandSpec spec : catalog.commands()) {
            SingleCommand command = new SingleCommand(
                    spec.id(),
                    spec.title(),
                    spec.id(),
                    null,
                    args -> encode(catalog, spec.id(), args),
                    response -> decode(catalog, spec.id(), response),
                    500,
                    CommandType.ASCII);
            // команды с обязательным аргументом ("задать") получают поле ввода:
            // пустой encode падает с IllegalArgumentException — значит аргумент нужен
            try {
                catalog.codec().encode(spec.id(), List.of());
            } catch (IllegalArgumentException e) {
                command.addArgument(new ArgumentDescriptor(
                        "value", Integer.class, 0,
                        val -> ((Number) val).intValue() >= 0));
            }
            list.addCommand(command);
        }
        return list;
    }

    /** Кадр команды: аргументы карты уходят списком в кодек. */
    private static byte[] encode(DeviceCatalog catalog, String commandId,
                                 Map<String, Object> args) {
        Codec codec = catalog.codec();
        List<String> argList = new ArrayList<>();
        if (args != null) {
            for (Object value : args.values()) {
                if (value instanceof Number number) {
                    double d = number.doubleValue();
                    // целые значения — без дробной части: прибор ждёт int
                    argList.add(d == Math.floor(d) && !Double.isInfinite(d)
                            ? String.valueOf((long) d)
                            : String.valueOf(d));
                } else if (value != null) {
                    argList.add(String.valueOf(value));
                }
            }
        }
        try {
            return codec.encode(commandId, argList);
        } catch (IllegalArgumentException e) {
            // команды с обязательным аргументом: подставляем 0 как шаблон
            return codec.encode(commandId, List.of("0"));
        }
    }

    /** Разбор ответа кодеком: значения каналов в порядке каталога. */
    private static AnswerValues decode(DeviceCatalog catalog, String commandId, byte[] response) {
        Map<String, Object> decoded = catalog.codec().decode(commandId, response);
        if (decoded == null || decoded.isEmpty()) {
            return null;
        }
        List<Object> ordered = new ArrayList<>();
        for (ChannelSpec channel : catalog.channels()) {
            Object raw = decoded.get(channel.id());
            if (raw != null) {
                ordered.add(raw);
            }
        }
        if (ordered.isEmpty()) {
            for (Object raw : decoded.values()) {
                ordered.add(raw);
            }
        }
        if (ordered.isEmpty()) {
            return null;
        }
        AnswerValues values = new AnswerValues(ordered.size());
        List<ChannelSpec> channels = catalog.channels();
        for (int i = 0; i < ordered.size(); i++) {
            Object raw = ordered.get(i);
            String unit = i < channels.size() ? channels.get(i).unit() : "";
            if (raw instanceof Number number) {
                values.addValue(number.doubleValue(), unit);
            } else {
                values.addValue(Double.NaN, String.valueOf(raw));
            }
        }
        return values;
    }
}
