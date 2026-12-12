package org.example.services.properties;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

import lombok.Getter;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Держит два файла настроек:
 * <ul>
 *   <li>{@code config/configAccess.properties} — legacy-семя, только читается;</li>
 *   <li>{@code config/configAccess.v2.properties} — рабочее хранилище 2.0,
 *       формат {@code key = HEX}, {@code key_preview}, {@code key_decode_mode}.</li>
 * </ul>
 *
 * В памяти и для всего остального кода значения остаются обычными строками:
 * v2 кодируется/декодируется на границе файла. Массивы в v2 лежат как
 * {@code key.count} + {@code key.N}, чтобы запятая внутри элемента не резала список.
 */
@Component
@Slf4j
public class MyPropertiesFileHandler {

    public static final String LEGACY_FILE_NAME = "configAccess.properties";
    public static final String V2_FILE_NAME = "configAccess.v2.properties";
    public static final String CONFIG_VERSION_KEY = "configVersion";
    public static final String CONFIG_VERSION = "2";

    private static final Pattern ARRAY_INDEX_KEY =
            Pattern.compile(".*\\.\\d+(_preview|_decode_mode)?$");
    private static final Pattern ARRAY_COUNT_KEY = Pattern.compile(".*\\.count$");

    @Setter
    @Getter
    private File settingFile = null;

    private final Path configDir;
    private final Path v2File;

    /** Ключи, которые нужно писать как массивы, а не одной HEX-строкой. */
    private final Set<String> arrayKeys = ConcurrentHashMap.newKeySet();

    /** Точные значения массивов, полученные из v2 или от загрузчика. */
    private final Map<String, List<String>> stagedArrays = new ConcurrentHashMap<>();

    private volatile boolean v2Active;

    public MyPropertiesFileHandler() {
        this(Paths.get("config"));
    }

    MyPropertiesFileHandler(Path configDir) {
        this.configDir = configDir;
        this.v2File = configDir.resolve(V2_FILE_NAME);
        log.debug("Загружаю файл {}", LEGACY_FILE_NAME);
        try {
            Files.createDirectories(configDir);
            Path configFile = configDir.resolve(LEGACY_FILE_NAME);
            if (Files.exists(configFile)) {
                log.debug("Файл с настройками найден {}", configFile.toAbsolutePath());
            }
            else {
                Files.createFile(configFile);
                log.warn("Создан новый файл с настройками {}", configFile.toAbsolutePath());
            }
            this.settingFile = configFile.toFile();
        }
        catch (IOException e) {
            log.warn("Ошибка при работе с файлом настроек {}", e.getMessage());
        }
    }

    public Path getV2File() {
        return v2File;
    }

    /** Загрузчик сообщает, что ключ — массив: значение нельзя писать одной HEX-строкой. */
    public void registerArrayKey(String name) {
        if (name != null && !name.isBlank()) {
            arrayKeys.add(name);
        }
    }

    /**
     * Точный массив из v2. {@code Optional.empty()} — файла v2 нет или ключ не массив:
     * тогда загрузчик работает по старой схеме через {@code ", "}.
     */
    public Optional<List<String>> loadArray(String name) {
        if (!v2Active || name == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(stagedArrays.get(name));
    }

    /** Запомнить точные значения массива перед записью, чтобы не терять запятые в элементах. */
    public void stageArray(String name, Collection<String> values) {
        if (name == null || name.isBlank() || values == null) {
            return;
        }
        arrayKeys.add(name);
        stagedArrays.put(name, List.copyOf(values));
    }

    /**
     * @deprecated LEGACY-доступ к configAccess.properties (до v2). Основной путь —
     * v2-файл: {@link #loadPropertiesFromFile()} / {@link #loadArray(String)} /
     * {@link #stageArray(String, java.util.Collection)}. Метод остаётся только для
     * внутренностей миграции; новое код им не пользуется — выпиливается вместе
     * с legacy-файлом (Фаза 3).
     */
    @Deprecated(since = "1.8.57", forRemoval = true)
    public FileInputStream getFileInputStream() {
        try {
            return new FileInputStream(settingFile.getAbsolutePath());
        }
        catch (FileNotFoundException e) {
            log.warn("Файл с настройками не был найден {}", e.getMessage());
            return null;
        }
    }

    /** @deprecated LEGACY-помощник чтения configAccess.properties, см. {@link #getFileInputStream()}. */
    @Deprecated(since = "1.8.57", forRemoval = true)
    public void closeFileInputStream(FileInputStream fileInputStream) {
        try {
            assert fileInputStream != null;
            fileInputStream.close();
        }
        catch (IOException e) {
            log.warn("Ошибка при закрытии файла с настройками (при чтении) {}", e.getMessage());
        }
    }

    /** @deprecated LEGACY-помощник записи configAccess.properties,
        см. {@link #updateFileFromProperties(java.util.Properties)}. */
    @Deprecated(since = "1.8.57", forRemoval = true)
    public void closeFileOutputStream(FileOutputStream fileOutputStream) {
        try {
            assert fileOutputStream != null;
            fileOutputStream.close();
        }
        catch (IOException e) {
            log.warn("Ошибка при закрытии файла с настройками (при записи) {}", e.getMessage());
        }
    }

    /**
     * Читает v2, если он есть и валиден. Иначе читает legacy и один раз создаёт v2.
     * Legacy-файл после миграции не перезаписывается: откат на 1.8.x безопасен.
     */
    public Properties loadPropertiesFromFile() {
        Properties v2 = loadV2Properties();
        if (v2 != null) {
            return v2;
        }
        Properties legacy = loadLegacyProperties();
        if (legacy != null) {
            saveV2(encode(legacy));
            log.info("Настройки перенесены в {}", v2File.toAbsolutePath());
        }
        return legacy;
    }

    /**
     * Принимает обычные строки и пишет их в v2. Legacy-файл не трогается.
     * Signature сохранён ради существующего кода и тестов.
     */
    public void updateFileFromProperties(Properties properties) {
        if (properties == null) {
            log.warn("Не переданы настройки для сохранения");
            return;
        }
        saveV2(encode(properties));
    }

    private Properties loadLegacyProperties() {
        if (settingFile == null) {
            return null;
        }
        return loadFrom(settingFile.toPath());
    }

    private Properties loadV2Properties() {
        if (!Files.exists(v2File)) {
            return null;
        }
        Properties raw = loadFrom(v2File);
        if (raw == null) {
            return null;
        }
        if (!CONFIG_VERSION.equals(raw.getProperty(CONFIG_VERSION_KEY))) {
            log.warn("Файл {} не имеет {}={}, используется legacy",
                    v2File.getFileName(), CONFIG_VERSION_KEY, CONFIG_VERSION);
            quarantine("неверная версия конфига");
            return null;
        }
        Decoded decoded = decode(raw);
        if (decoded == null) {
            quarantine("битые данные");
            return null;
        }
        stagedArrays.putAll(decoded.arrays);
        v2Active = true;
        return decoded.plain;
    }

    private Properties loadFrom(Path file) {
        try (InputStream in = Files.newInputStream(file)) {
            Properties loaded = new Properties();
            loaded.load(in);
            return loaded;
        }
        catch (IOException | IllegalArgumentException e) {
            log.warn("Ошибка при загрузке файла {}: {}", file.getFileName(), e.getMessage());
            return null;
        }
    }

    private void saveV2(Properties encoded) {
        try {
            Files.createDirectories(configDir);
            Path tmp = Files.createTempFile(configDir, "configAccess.v2", ".tmp");
            try (OutputStream out = Files.newOutputStream(tmp)) {
                encoded.store(out, "General Settings (v2)");
            }
            moveReplacing(tmp, v2File);
            v2Active = true;
        }
        catch (IOException e) {
            log.error("Ошибка обновления файла настроек {}: {}", v2File.getFileName(), e.getMessage());
        }
    }

    /**
     * На Windows ATOMIC_MOVE игнорирует REPLACE_EXISTING и иногда падает на уже
     * существующем файле. Поэтому заменяем обычным move с REPLACE_EXISTING.
     */
    private static void moveReplacing(Path source, Path target) throws IOException {
        Files.move(source, target, StandardCopyOption.REPLACE_EXISTING);
    }

    private void quarantine(String reason) {
        log.error("Файл {} не прочитан ({}), переименовываю и мигрирую legacy",
                v2File.getFileName(), reason);
        try {
            Path backup = v2File.resolveSibling(v2File.getFileName() + ".corrupt-" + System.currentTimeMillis());
            moveReplacing(v2File, backup);
            log.warn("Повреждённый конфиг сохранён как {}", backup.getFileName());
        }
        catch (IOException e) {
            log.error("Не удалось переименовать повреждённый конфиг {}: {}", v2File.getFileName(), e.getMessage());
        }
    }

    private Properties encode(Properties plain) {
        Properties encoded = new Properties();
        encoded.setProperty(CONFIG_VERSION_KEY, CONFIG_VERSION);

        Set<String> arrays = new LinkedHashSet<>(arrayKeys);
        arrays.addAll(stagedArrays.keySet());

        for (String name : plain.stringPropertyNames()) {
            if (CONFIG_VERSION_KEY.equals(name) || arrays.contains(name) || isMetaKey(name)) {
                continue;
            }
            String value = plain.getProperty(name);
            if (value == null) {
                continue;
            }
            HexSettingCodec.write(encoded, name, value.getBytes(StandardCharsets.UTF_8),
                    SettingDecodeMode.UTF8);
        }
        for (String name : arrays) {
            List<String> values = stagedArrays.get(name);
            if (values == null) {
                String joined = plain.getProperty(name);
                if (joined == null) {
                    continue;
                }
                values = splitJoined(joined);
            }
            HexSettingCodec.writeArray(encoded, name, toBytes(values), SettingDecodeMode.UTF8);
        }
        return encoded;
    }

    private static List<String> splitJoined(String value) {
        if (value.isEmpty()) {
            return List.of("");
        }
        return List.of(value.split(", ", -1));
    }

    private static List<byte[]> toBytes(List<String> values) {
        List<byte[]> result = new ArrayList<>(values.size());
        for (String value : values) {
            result.add(value.getBytes(StandardCharsets.UTF_8));
        }
        return result;
    }

    private static boolean isMetaKey(String name) {
        return name.endsWith("_preview")
                || name.endsWith("_decode_mode")
                || ARRAY_COUNT_KEY.matcher(name).matches()
                || ARRAY_INDEX_KEY.matcher(name).matches();
    }

    private Decoded decode(Properties raw) {
        Properties plain = new Properties();
        Map<String, List<String>> arrays = new LinkedHashMap<>();
        boolean fatal = false;

        Set<String> arrayNames = new LinkedHashSet<>();
        for (String name : raw.stringPropertyNames()) {
            if (name.endsWith(".count") && !isMetaKey(name.substring(0, name.length() - ".count".length()))) {
                arrayNames.add(name.substring(0, name.length() - ".count".length()));
            }
        }

        for (String name : arrayNames) {
            List<SettingValue> values = HexSettingCodec.readArray(raw, name, 0,
                    new byte[0], SettingDecodeMode.UTF8);
            List<String> strings = new ArrayList<>(values.size());
            for (SettingValue value : values) {
                fatal |= hasBrokenHex(value);
                strings.add(new String(value.value(), StandardCharsets.UTF_8));
            }
            arrays.put(name, List.copyOf(strings));
            plain.setProperty(name, String.join(", ", strings));
        }

        for (String name : raw.stringPropertyNames()) {
            if (CONFIG_VERSION_KEY.equals(name) || isMetaKey(name) || arrayNames.contains(name)) {
                continue;
            }
            SettingValue value = HexSettingCodec.read(raw, name, new byte[0],
                    SettingDecodeMode.UTF8);
            fatal |= hasBrokenHex(value);
            plain.setProperty(name, new String(value.value(), StandardCharsets.UTF_8));
        }
        if (fatal) {
            return null;
        }
        return new Decoded(plain, arrays);
    }

    private static boolean hasBrokenHex(SettingValue value) {
        return value.warnings().stream().anyMatch(warning ->
                warning.startsWith("битый HEX") || warning.contains("legacy-значение"));
    }

    private record Decoded(Properties plain, Map<String, List<String>> arrays) {
    }
}
