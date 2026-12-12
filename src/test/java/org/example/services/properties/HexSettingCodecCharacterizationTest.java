package org.example.services.properties;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Properties;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Characterization нового формата настройки: HEX — источник, preview — только для глаз. */
class HexSettingCodecCharacterizationTest {
    private static final int N_HB = 0xBF;
    private static final int N_HF = 0xFF;
    private static final int N_He = 0xEF;
    private static final int N_3 = 3;
    private static final int N_HBB = 0xBB;
    private static final int N_He9 = 0xE9;

    @Test
    @DisplayName("Скаляр: HEX с BOM, превью экранировано, круговорот через Properties.store/load")
    void scalarRoundTrip() throws Exception {
        byte[] value = concat(new byte[] {(byte) N_He, (byte) N_HBB, (byte) N_HB},
                "SOME-VALUE\n\"x\"=y\\".getBytes(StandardCharsets.UTF_8));
        Properties props = new Properties();

        HexSettingCodec.write(props, "some_parameter_key", value, SettingDecodeMode.UTF_BOM);

        assertTrue(props.getProperty("some_parameter_key").startsWith("EF BB BF 53 4F 4D 45"));
        assertEquals(SettingDecodeMode.UTF_BOM.name(),
                props.getProperty("some_parameter_key_decode_mode"));
        String preview = props.getProperty("some_parameter_key_preview");
        assertTrue(preview.contains("\\n"));
        assertTrue(preview.endsWith("\\\\"));

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        props.store(out, null);
        Properties reloaded = new Properties();
        reloaded.load(new ByteArrayInputStream(out.toByteArray()));

        SettingValue read = HexSettingCodec.read(reloaded, "some_parameter_key",
                new byte[0], SettingDecodeMode.UTF8);
        assertArrayEquals(value, read.value());
        assertEquals(preview, read.preview());
        assertEquals(SettingDecodeMode.UTF_BOM, read.mode());
        assertTrue(read.warnings().isEmpty());
    }

    @Test
    @DisplayName("Режимы: UTF8/LATIN1/ASCII/RAW и ведущий пробел в превью")
    void decodeModes() {
        Properties props = new Properties();
        HexSettingCodec.write(props, "utf8", "é".getBytes(StandardCharsets.UTF_8), SettingDecodeMode.UTF8);
        assertEquals("é", props.getProperty("utf8_preview"));

        HexSettingCodec.write(props, "latin1", new byte[] {(byte) N_He9}, SettingDecodeMode.LATIN1);
        assertEquals("é", props.getProperty("latin1_preview"));

        HexSettingCodec.write(props, "ascii", new byte[] {(byte) N_He9}, SettingDecodeMode.ASCII);
        assertEquals("\uFFFD", props.getProperty("ascii_preview"));

        HexSettingCodec.write(props, "raw", new byte[] {0, (byte) N_HF}, SettingDecodeMode.RAW);
        assertEquals("00 FF", props.getProperty("raw_preview"));

        assertEquals("\\u0020x", HexSettingCodec.escapePreview(" x"));
    }

    @Test
    @DisplayName("Битый HEX, неизвестный режим и расхождение превью: fallback + предупреждения")
    void badHexAndMode() {
        Properties props = new Properties();
        props.setProperty("k", "53 4F");
        props.setProperty("k_preview", "OTHER");
        props.setProperty("k_decode_mode", "MAGIC");

        SettingValue read = HexSettingCodec.read(props, "k",
                HexSettingCodec.utf8("OLD"), SettingDecodeMode.UTF8);

        assertArrayEquals(HexSettingCodec.utf8("SO"), read.value());
        assertEquals(SettingDecodeMode.UTF8, read.mode());
        assertTrue(read.warnings().stream().anyMatch(w -> w.contains("decode_mode")));
        assertTrue(read.warnings().stream().anyMatch(w -> w.contains("preview не совпадает")));

        props.setProperty("bad", "53 4F 5"); // нечётное число цифр
        SettingValue corrupt = HexSettingCodec.read(props, "bad",
                HexSettingCodec.utf8("OLD"), SettingDecodeMode.UTF8);
        assertArrayEquals(HexSettingCodec.utf8("OLD"), corrupt.value());
        assertTrue(corrupt.warnings().stream().anyMatch(w -> w.contains("битый HEX")));
    }

    @Test
    @DisplayName("Старый файл без HEX: строка читается как legacy, а не как мусор")
    void legacyPlainValue() {
        Properties props = new Properties();
        props.setProperty("k", "COM67");

        SettingValue read = HexSettingCodec.read(props, "k",
                HexSettingCodec.utf8("OLD"), SettingDecodeMode.UTF_BOM);

        assertArrayEquals(HexSettingCodec.utf8("COM67"), read.value());
        assertEquals("COM67", read.preview());
        assertTrue(read.warnings().stream().anyMatch(w -> w.contains("legacy")));
    }

    @Test
    @DisplayName("Массив: key.count + key.N, stale-индексы удаляются при записи")
    void arrayRoundTrip() {
        Properties props = new Properties();
        props.setProperty("ports.9", "FF");
        props.setProperty("ports.9_preview", "ghost");
        props.setProperty("ports.9_decode_mode", "RAW");
        List<byte[]> values = List.of(
                HexSettingCodec.utf8("COM67"), HexSettingCodec.utf8("COM38"), new byte[0]);

        HexSettingCodec.writeArray(props, "ports", values, SettingDecodeMode.UTF_BOM);

        assertEquals("3", props.getProperty("ports.count"));
        assertEquals("43 4F 4D 36 37", props.getProperty("ports.0"));
        assertEquals("COM67", props.getProperty("ports.0_preview"));
        assertTrue(props.stringPropertyNames().stream().noneMatch(n -> n.startsWith("ports.9")));

        List<SettingValue> read = HexSettingCodec.readArray(props, "ports", 2,
                new byte[0], SettingDecodeMode.UTF8);
        assertEquals(N_3, read.size());
        assertEquals("COM67", read.get(0).preview());
        assertEquals("COM38", read.get(1).preview());
        assertEquals("", read.get(2).preview());
    }

    @Test
    @DisplayName("Массив: отсутствующий count дополняется до minSize с предупреждениями")
    void arrayPadsToMinSize() {
        List<SettingValue> read = HexSettingCodec.readArray(new Properties(), "ports", 2,
                HexSettingCodec.utf8(""), SettingDecodeMode.UTF_BOM);

        assertEquals(2, read.size());
        assertEquals("", read.get(0).preview());
        assertTrue(read.get(0).warnings().stream().anyMatch(w -> w.contains("нет значения")));
        assertTrue(read.get(1).warnings().stream().anyMatch(w -> w.contains("по умолчанию")));
    }

    private static byte[] concat(byte[] left, byte[] right) {
        byte[] result = new byte[left.length + right.length];
        System.arraycopy(left, 0, result, 0, left.length);
        System.arraycopy(right, 0, result, left.length, right.length);
        return result;
    }
}
