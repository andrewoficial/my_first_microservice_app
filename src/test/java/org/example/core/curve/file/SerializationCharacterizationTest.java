package org.example.core.curve.file;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.example.core.curve.CurveData;
import org.example.core.curve.CurveDataTypes;
import org.example.core.curve.CurveMetaData;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Characterization-тесты разбора заголовков и данных кривых.
 * Все файлы создаются в изолированном @TempDir — пользовательские кривые не трогаются.
 */
class SerializationCharacterizationTest {
    private static final int SET_POINT = 325;
    private static final int BREAKPOINTS = 160;
    private static final int DEFAULT_SET_POINT = 800;
    private static final int DEFAULT_BREAKPOINTS = 99999;
    private static final double UNITS = 1.2345;
    private static final double KELVIN_100 = 100.0;
    private static final double KELVIN_200 = 200.0;
    private final Serialization serialization = new Serialization();

    @TempDir
    Path tempDir;

    private File write(String name, String content) throws Exception {
        File file = tempDir.resolve(name).toFile();
        Files.writeString(file.toPath(), content, StandardCharsets.UTF_8);
        return file;
    }

    private static String curveHeader(String dataFormat) {
        return "Sensor Model:   GD97-BPI\n"
                + "Serial Number:  G20109\n"
                + "Data Format:    " + dataFormat + "\n"
                + "SetPoint Limit: 325      (Kelvin)\n"
                + "Number of Breakpoints:   160\n";
    }

    @Test
    @DisplayName("fileHeaderToCurveMetaData: null/пусто → null")
    void nullHeader() {
        assertNull(serialization.fileHeaderToCurveMetaData(null));
        assertNull(serialization.fileHeaderToCurveMetaData(""));
    }

    @Test
    @DisplayName("fileHeaderToCurveMetaData: формат .curve с табуляцией и все поля заголовка")
    void curveHeaderParsing() {
        CurveMetaData meta = serialization.fileHeaderToCurveMetaData(curveHeader("2\t(Volts vs Kelvin)"));

        assertEquals("GD97-BPI", meta.getSensorModel());
        assertEquals("G20109", meta.getSerialNumber());
        assertEquals(CurveDataTypes.V_V_K, meta.getDataFormat());
        assertEquals(SET_POINT, meta.getSetPointLimit());
        assertEquals(BREAKPOINTS, meta.getNumberOfBreakpoints());
        assertNull(meta.getTemperatureCoefficient());
    }

    @Test
    @DisplayName("fileHeaderToCurveMetaData: формат .340 в скобках и Temperature coefficient")
    void format340HeaderParsing() {
        String header = curveHeader("3 (Ohms vs Kelvin)")
                + "Temperature coefficient: 1 (Negative)\n";

        CurveMetaData meta = serialization.fileHeaderToCurveMetaData(header);

        assertEquals(CurveDataTypes.O_V_K, meta.getDataFormat());
        assertEquals("1 (Negative)", meta.getTemperatureCoefficient());
        assertEquals(SET_POINT, meta.getSetPointLimit());
    }

    @Test
    @DisplayName("fileHeaderToCurveMetaData: неизвестный формат → по умолчанию V_V_K")
    void unknownFormatFallsBack() {
        CurveMetaData meta = serialization.fileHeaderToCurveMetaData(curveHeader("99 (unknown)"));

        assertEquals(CurveDataTypes.V_V_K, meta.getDataFormat());
    }

    @Test
    @DisplayName("fileHeaderToCurveMetaData: неразбираемый формат без '(' оставляет dataFormat=null")
    void malformedFormatStaysNull() {
        CurveMetaData meta = serialization.fileHeaderToCurveMetaData(curveHeader("garbage"));

        assertNull(meta.getDataFormat());
    }

    @Test
    @DisplayName("fileHeaderToCurveMetaData: пустые/нечисловые SetPoint Limit и Number of Breakpoints")
    void numericDefaults() {
        String header = "SetPoint Limit: \n"
                + "Number of Breakpoints: abc\n";

        CurveMetaData meta = serialization.fileHeaderToCurveMetaData(header);

        assertEquals(DEFAULT_SET_POINT, meta.getSetPointLimit());
        assertEquals(DEFAULT_BREAKPOINTS, meta.getNumberOfBreakpoints());
    }

    @Test
    @DisplayName("deserializeCurveData: .curve — 5 строк заголовка и данные через табуляцию")
    void deserializeCurve() throws Exception {
        String content = curveHeader("2\t(Volts vs Kelvin)")
                + "1.0\t100.0\n"
                + "2.0\t200.0\n";
        File file = write("curve.curve", content);

        CurveData curve = serialization.deserializeCurveData(file);

        assertEquals("GD97-BPI", curve.getCurveMetaData().getSensorModel());
        assertEquals(CurveDataTypes.V_V_K, curve.getCurveMetaData().getDataFormat());
        assertEquals(2, curve.getCurvePoints().size());
        assertEquals(1.0, curve.getCurvePoints().get(0).getKey());
        assertEquals(KELVIN_100, curve.getCurvePoints().get(0).getValue());
        assertEquals(2.0, curve.getCurvePoints().get(1).getKey());
        assertEquals(KELVIN_200, curve.getCurvePoints().get(1).getValue());
        assertTrue(curve.isConsistent());
    }

    @Test
    @DisplayName("deserializeCurveData: .340 — 8 строк заголовка и позиционные данные")
    void deserialize340() throws Exception {
        String header = curveHeader("2 (Volts vs Kelvin)")
                + "Temperature coefficient: 1 (Negative)\n"
                + "No.  Units  Temperature (K)\n"
                + "\n";
        // index 3 — пробел, 5..18 — единицы, 19.. — температура
        String dataLine = "  1  " + String.format("%-14s", "1.2345") + "100.0 ";
        File file = write("curve.340", header + dataLine + "\n");

        CurveData curve = serialization.deserializeCurveData(file);

        assertEquals(1, curve.getCurvePoints().size());
        assertEquals(UNITS, curve.getCurvePoints().get(0).getKey());
        assertEquals(KELVIN_100, curve.getCurvePoints().get(0).getValue());
        assertEquals(SET_POINT, curve.getCurveMetaData().getSetPointLimit());
    }

    @Test
    @DisplayName("deserializeCurveData: неизвестное расширение и отсутствующий файл")
    void deserializeErrors() throws Exception {
        File unknown = write("curve.txt", "anything\n");

        assertTrue(assertThrows(CurveFileSerializationException.class,
                () -> serialization.deserializeCurveData(unknown))
                .getMessage().contains("Неопознанный формат файла"));

        File missing = tempDir.resolve("missing.curve").toFile();
        assertTrue(assertThrows(CurveFileSerializationException.class,
                () -> serialization.deserializeCurveData(missing))
                .getMessage().contains("Ошибка чтения файла"));
    }

    @Test
    @DisplayName("FileHandler: начальное состояние без вызова модального диалога")
    void fileHandlerInitialState() {
        FileHandler handler = new FileHandler();

        assertNull(handler.getFilePath());
        assertNull(handler.getSelectedFileToOpen());
    }
}
