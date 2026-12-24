package org.example.protocols.manifest;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.yaml.snakeyaml.Yaml;

/**
 * Загрузчик манифест-плагина: читает {@code plugin.yaml} из папки
 * {@code plugins/<id>/} в типизированную спецификацию
 * (см. docs/architecture/plugin-manifest.md).
 *
 * <p>Парсинг — SnakeYAML в карты + аккуратная выборка: манифест написан
 * человеком, ошибки должны превращаться в понятные сообщения, а не в NPE.</p>
 */
public final class ManifestSpec {

    private final Path folder;
    private final Map<String, Object> root;

    private ManifestSpec(Path folder, Map<String, Object> root) {
        this.folder = folder;
        this.root = root;
    }

    /** Загрузка манифеста из конкретного файла (например, plugins/fvd-plugin-protocol.yaml). */
    public static ManifestSpec loadFile(Path file) throws IOException {
        Object parsed = new Yaml().load(Files.readString(file));
        if (!(parsed instanceof Map<?, ?> map)) {
            throw new IOException("Манифест должен быть YAML-отображением: " + file);
        }
        return new ManifestSpec(file.getParent(), castMap(map));
    }

    public static ManifestSpec load(Path folder) throws IOException {
        Path file = folder.resolve("plugin.yaml");
        if (!Files.isRegularFile(file)) {
            throw new IOException("Манифест не найден: " + file);
        }
        Object parsed = new Yaml().load(Files.readString(file));
        if (!(parsed instanceof Map<?, ?> map)) {
            throw new IOException("Манифест должен быть YAML-отображением: " + file);
        }
        return new ManifestSpec(folder, castMap(map));
    }

    public Path folder() {
        return folder;
    }

    public String id() {
        return string(nested(root, "plugin"), "id", folder.getFileName().toString());
    }

    public String title() {
        return string(nested(root, "plugin"), "title", id());
    }

    public String description() {
        return string(nested(root, "plugin"), "description", "");
    }

    public String version() {
        return string(nested(root, "plugin"), "version", "");
    }

    /** Корневой ключ манифеста вне стандартных секций (например, {@code emulator}). */
    public Object rootValue(String key) {
        return root.get(key);
    }

    public Map<String, Object> transport() {
        return nested(root, "transport");
    }

    public List<Command> commands() {
        List<Command> result = new ArrayList<>();
        for (Map<String, Object> item : lists("commands")) {
            result.add(new Command(
                    string(item, "id", null),
                    string(item, "title", null),
                    string(item, "send", null),
                    string(item, "answer", null),
                    castMap(item.get("args")),
                    repeatMs(item)));
        }
        return List.copyOf(result);
    }

    public Command command(String id) {
        for (Command command : commands()) {
            if (command.id().equals(id)) {
                return command;
            }
        }
        throw new IllegalArgumentException("В манифесте нет команды " + id);
    }

    public List<Channel> channels() {
        List<Channel> result = new ArrayList<>();
        for (Map<String, Object> item : lists("channels")) {
            result.add(new Channel(
                    string(item, "id", null),
                    string(item, "title", null),
                    string(item, "unit", ""),
                    Boolean.TRUE.equals(item.get("numeric")),
                    string(item, "source", null)));
        }
        return List.copyOf(result);
    }

    public List<Map<String, Object>> panel() {
        return lists("panel");
    }

    public List<Map<String, Object>> docs() {
        return lists("docs");
    }

    // ------------------------------------------------------------------
    // Команда и канал
    // ------------------------------------------------------------------

    public record Command(String id, String title, String send,
                          String answerRegex, Map<String, Object> args,
                          Integer repeatMs) {
        public String titleOrId() {
            return title == null ? id : title;
        }
    }

    public record Channel(String id, String title, String unit,
                          boolean numeric, String source) {
        public String titleOrId() {
            return title == null ? id : title;
        }
    }

    // ------------------------------------------------------------------
    // Хелперы по картам
    // ------------------------------------------------------------------

    @SuppressWarnings("unchecked")
    private static Map<String, Object> castMap(Object value) {
        if (value == null) {
            return Map.of();
        }
        if (!(value instanceof Map<?, ?> map)) {
            throw new IllegalStateException("Ожидалось YAML-отображение: " + value);
        }
        Map<String, Object> result = new java.util.LinkedHashMap<>();
        for (Map.Entry<?, ?> entry : map.entrySet()) {
            result.put(String.valueOf(entry.getKey()), entry.getValue());
        }
        return result;
    }

    private Map<String, Object> nested(Map<String, Object> parent, String key) {
        return castMap(parent.get(key));
    }

    private List<Map<String, Object>> lists(String key) {
        Object value = root.get(key);
        List<Map<String, Object>> result = new ArrayList<>();
        if (value instanceof List<?> list) {
            for (Object item : list) {
                if (item instanceof Map<?, ?> map) {
                    result.add(castMap(map));
                }
            }
        }
        return result;
    }

    /** Интервал авто-повтора команды, мс: `repeat: 1000`; null — команда не повторяется. */
    private static Integer repeatMs(Map<String, Object> item) {
        Object value = item.get("repeat");
        return value instanceof Number number ? number.intValue() : null;
    }

    private static String string(Map<String, Object> map, String key, String fallback) {
        Object value = map.get(key);
        return value == null ? fallback : String.valueOf(value);
    }
}
