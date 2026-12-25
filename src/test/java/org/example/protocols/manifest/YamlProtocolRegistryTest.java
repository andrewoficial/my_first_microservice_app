package org.example.protocols.manifest;

import org.example.protocols.device.SomeDevice;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Скан/регистрация YAML-протоколов: суффикс -YAML, запрет переопределений,
 * пропуск не-serial транспорта, разбор ответов, поле ввода для записей.
 */
class YamlProtocolRegistryTest {

    private static final String MANIFEST = """
            plugin:
              id: TESTDEV
              title: Тестовый прибор
              version: 1.0.0
              apiVersion: 1.0.0

            transport:
              type: serial
              baud: 9600
              terminator: "\\r\\n"
              answerTimeout: 500

            commands:
              - id: getMode
                title: Режим
                send: "@RDMD"
                answer: '@RAMD (?<mode>\\w+)'
              - id: getValue
                title: Значение
                send: "@RDV"
                answer: '@RAV (?<value>\\d+)'
              - id: setValue
                title: Задать значение
                send: "@WRV {value}"
                answer: '@WRV OK'

            channels:
              - { id: mode,  title: Режим,     unit: '',  numeric: false, source: getMode.mode }
              - { id: value, title: Значение, unit: ед, numeric: true,  source: getValue.value }
            """;

    private static final String NON_SERIAL_MANIFEST = MANIFEST
            .replace("type: serial", "type: tcp");

    @TempDir
    Path dir;

    private void write(String fileName, String content) throws Exception {
        Files.writeString(dir.resolve(fileName), content, StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("скан: манифест регистрируется с суффиксом -YAML")
    void scanRegisters() throws Exception {
        write("test-plugin.yaml", MANIFEST);
        YamlProtocolRegistry.reset();
        YamlProtocolRegistry.scan(dir);

        assertTrue(YamlProtocolRegistry.supports("TESTDEV-YAML"));
        assertEquals(List.of("TESTDEV-YAML"), YamlProtocolRegistry.supported());

        var catalog = YamlProtocolRegistry.catalog("TESTDEV-YAML");
        assertNotNull(catalog);
        assertEquals("TESTDEV-YAML", catalog.id());
        assertTrue(catalog.usesCatalogDecode());
        assertEquals(3, catalog.commands().size());
        assertEquals(2, catalog.channels().size());
    }

    @Test
    @DisplayName("повторный скан того же манифеста не переопределяет (id занят)")
    void rescanDoesNotOverride() throws Exception {
        write("test-plugin.yaml", MANIFEST);
        YamlProtocolRegistry.reset();
        YamlProtocolRegistry.scan(dir);
        YamlProtocolRegistry.scan(dir);

        assertEquals(1, YamlProtocolRegistry.supported().size());
        assertTrue(YamlProtocolRegistry.warnings().stream()
                .anyMatch(w -> w.contains("уже занят")));
    }

    @Test
    @DisplayName("не-serial транспорт пропускается с предупреждением")
    void nonSerialSkipped() throws Exception {
        write("tcp-plugin.yaml", NON_SERIAL_MANIFEST);
        YamlProtocolRegistry.reset();
        YamlProtocolRegistry.scan(dir);

        assertTrue(!YamlProtocolRegistry.supports("TESTDEV-YAML")
                || YamlProtocolRegistry.warnings().stream()
                        .anyMatch(w -> w.contains("не поддерживается")));
    }

    @Test
    @DisplayName("создание прибора: SomeDevice с параметрами из манифеста")
    void createDevice() throws Exception {
        write("test-plugin.yaml", MANIFEST);
        YamlProtocolRegistry.reset();
        YamlProtocolRegistry.scan(dir);

        SomeDevice device = YamlProtocolRegistry.createDevice("TESTDEV-YAML", null);
        assertNotNull(device);
        assertArrayEquals(new byte[]{13, 10}, device.getStrEndian()); // CRLF
        assertTrue(device.isASCII());
        device.setCmdToSend("@RDV");
        assertTrue(device.isKnownCommand()); // catalog-only
    }

    @Test
    @DisplayName("неизвестный протокол → createDevice бросает исключение")
    void createDeviceUnknown() throws Exception {
        write("test-plugin.yaml", MANIFEST);
        YamlProtocolRegistry.reset();
        YamlProtocolRegistry.scan(dir);
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> YamlProtocolRegistry.createDevice("NOPE-YAML", null));
    }

    @Test
    @DisplayName("кодек: разбор ответов чтений и подтверждений записи")
    void codecEncodeDecode() throws Exception {
        write("test-plugin.yaml", MANIFEST);
        YamlProtocolRegistry.reset();
        YamlProtocolRegistry.scan(dir);
        var catalog = YamlProtocolRegistry.catalog("TESTDEV-YAML");

        // запросы
        assertArrayEquals("@RDMD".getBytes(), catalog.codec().encode("getMode", List.of()));
        assertArrayEquals("@WRV 42".getBytes(),
                catalog.codec().encode("setValue", List.of("42")));

        // разбор ответов (с CRLF, как из порта)
        assertEquals(42.0, catalog.codec().decode("getValue", "@RAV 42\r\n".getBytes())
                .get("value"));
        assertEquals("Manual", catalog.codec().decode("getMode", "@RAMD Manual\r\n".getBytes())
                .get("mode"));
        assertEquals(Map.of("ok", 1),
                catalog.codec().decode("setValue", "@WRV OK\r\n".getBytes()));

        // мусор → пусто
        assertTrue(catalog.codec().decode("getValue", "мусор".getBytes()).isEmpty());
    }

    @Test
    @DisplayName("подсказки GUI: команда записи получает поле ввода и собирает кадр с целым числом")
    void writeCommandArgumentField() throws Exception {
        write("test-plugin.yaml", MANIFEST);
        YamlProtocolRegistry.reset();
        YamlProtocolRegistry.scan(dir);
        var catalog = YamlProtocolRegistry.catalog("TESTDEV-YAML");

        var list = CatalogCommandList.toCommandList(catalog);
        var setValue = list.getCommand("setValue");
        assertNotNull(setValue);
        assertEquals(1, setValue.getArguments().size(), "поле ввода для записи");
        assertEquals("value", setValue.getArguments().get(0).getName());

        // GUI вводит 6000.0f -> кадр с целым числом без дробной части
        byte[] frame = setValue.build(Map.of("value", 6000.0f));
        assertEquals("@WRV 6000", new String(frame, StandardCharsets.US_ASCII));

        // команда чтения — без поля ввода
        assertEquals(0, list.getCommand("getValue").getArguments().size());
    }

    @Test
    @DisplayName("parseAnswer: значения через AnswerValues")
    void parseAnswerValues() throws Exception {
        write("test-plugin.yaml", MANIFEST);
        YamlProtocolRegistry.reset();
        YamlProtocolRegistry.scan(dir);

        var values = YamlProtocolRegistry.parseAnswer(
                "TESTDEV-YAML", "getValue", "@RAV 777\r\n".getBytes());
        assertNotNull(values);
        assertEquals(777.0, values.getValues()[0]);
        assertNull(YamlProtocolRegistry.parseAnswer(
                "TESTDEV-YAML", "getValue", "мусор".getBytes()));
    }
}
