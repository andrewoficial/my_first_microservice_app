package org.example.protocols.manifest;

import com.fazecast.jSerialComm.SerialPort;
import org.example.plugins.api.ChannelSpec;
import org.example.plugins.api.CommandSpec;
import org.example.plugins.api.Codec;
import org.example.plugins.api.DeviceCatalog;
import org.example.protocols.device.DeviceCommandListClass;
import org.example.protocols.device.SomeDevice;
import org.example.services.pooling.answers.AnswerValues;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Stream;

/**
 * Реестр YAML-протоколов: сканирует папку плагинов (*.yaml в корне и подпапки
 * с plugin.yaml), превращает манифесты в {@link DeviceCatalog}-совместимые
 * приборы {@link ManifestDevice} и отдаёт их конвейеру опроса.
 *
 * <p>Правила (решение автора):
 * <ul>
 *   <li>суффикс происхождения обязателен: id реестра = {@code <id>-YAML}
 *       (рядом с FVD1-Native / FVD1-JAR);</li>
 *   <li>переопределение существующих протоколов запрещено — занятый id
 *       пропускается с предупреждением;</li>
 *   <li>транспорт пока только serial, прочие типы пропускаются с предупреждением.</li>
 * </ul>
 */
public final class YamlProtocolRegistry {

    private static final Map<String, ManifestSpec> specs = new LinkedHashMap<>();
    private static final Map<String, Function<SerialPort, SomeDevice>> factories =
            new LinkedHashMap<>();
    private static final List<String> warnings = new ArrayList<>();

    private YamlProtocolRegistry() {
    }

    /** Повторный вызов добавляет новые манифесты; существующие id не трогаются. */
    public static synchronized void scan(Path pluginsDir) {
        if (pluginsDir == null || !Files.isDirectory(pluginsDir)) {
            return;
        }
        try (Stream<Path> entries = Files.list(pluginsDir)) {
            for (Path entry : entries.sorted().toList()) {
                if (Files.isRegularFile(entry) && entry.getFileName().toString()
                        .toLowerCase().endsWith(".yaml")) {
                    loadRootManifest(entry);
                } else if (Files.isDirectory(entry)
                        && Files.isRegularFile(entry.resolve("plugin.yaml"))) {
                    loadFolderManifest(entry);
                }
            }
        } catch (IOException e) {
            warnings.add("scan failed: " + e.getMessage());
        }
    }

    private static void loadRootManifest(Path file) {
        try {
            register(ManifestSpec.loadFile(file), file.getFileName().toString());
        } catch (IOException | RuntimeException e) {
            warnings.add(file.getFileName() + ": " + e.getMessage());
        }
    }

    private static void loadFolderManifest(Path folder) {
        try {
            register(ManifestSpec.load(folder), folder.getFileName().toString());
        } catch (IOException | RuntimeException e) {
            warnings.add(folder.getFileName() + ": " + e.getMessage());
        }
    }

    private static synchronized void register(ManifestSpec spec, String origin) {
        String protocolId = spec.id() + "-YAML";
        Object transportType = spec.transport().get("type");
        if (transportType != null && !"serial".equalsIgnoreCase(String.valueOf(transportType))) {
            warnings.add(protocolId + ": тип транспорта '" + transportType
                    + "' пока не поддерживается — пропуск");
            return;
        }
        if (specs.containsKey(protocolId)
                || org.example.protocols.BuiltInCatalogFactory.supports(protocolId)) {
            warnings.add(protocolId + ": id уже занят — плагин пропущен "
                    + "(переопределение запрещено)");
            return;
        }
        specs.put(protocolId, spec);
        factories.put(protocolId, port -> new ManifestDevice(port, spec));
    }

    public static synchronized DeviceCatalog catalog(String protocolId) {
        ManifestSpec spec = specs.get(protocolId);
        return spec == null ? null : new ManifestDevice.ManifestCatalogAdapter(spec);
    }

    public static synchronized boolean supports(String protocolId) {
        return specs.containsKey(protocolId);
    }

    public static synchronized SomeDevice createDevice(String protocolId, SerialPort port) {
        Function<SerialPort, SomeDevice> factory = factories.get(protocolId);
        if (factory == null) {
            throw new IllegalArgumentException("YAML-протокол не зарегистрирован: "
                    + protocolId);
        }
        return factory.apply(port);
    }

    /** Идентификаторы зарегистрированных YAML-протоколов (для списка в GUI). */
    public static synchronized List<String> supported() {
        return new ArrayList<>(specs.keySet());
    }

    /** Предупреждения сканирования (для лога и окна менеджера плагинов). */
    public static synchronized List<String> warnings() {
        return new ArrayList<>(warnings);
    }

    /** Сброс реестра (для тестов). */
    public static synchronized void reset() {
        specs.clear();
        factories.clear();
        warnings.clear();
    }

    // ------------------------------------------------------------------
    // Совместимость с ожиданиями конвейера (DeviceCommandListClass)
    // ------------------------------------------------------------------

    /** Ожидаемая длина ответа для конвейера: catalog-only — ждём терминатор. */
    public static int expectedBytes(String protocolId, String commandId) {
        return 500;
    }

    /** Заглушка совместимости: разбор ответа в AnswerValues через каталог. */
    public static AnswerValues parseAnswer(String protocolId, String commandId,
                                           byte[] answer) {
        DeviceCatalog catalog = catalog(protocolId);
        if (catalog == null) {
            return null;
        }
        Map<String, Object> decoded = catalog.codec().decode(commandId, answer);
        if (decoded.isEmpty()) {
            return null;
        }
        AnswerValues values = new AnswerValues(decoded.size());
        List<ChannelSpec> channels = catalog.channels();
        for (ChannelSpec channel : channels) {
            Object raw = decoded.get(channel.id());
            if (raw instanceof Number number) {
                values.addValue(number.doubleValue(), channel.unit());
            } else if (raw != null) {
                // строковые каналы (например, режим) в AnswerValues не помещаются:
                // их значения попадают в лог через catalog.decode
            }
        }
        return values;
    }
}
