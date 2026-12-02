package org.example.core.curve.math;

import org.example.core.curve.CurveData;
import org.example.core.curve.CurveDataTypes;
import org.example.core.curve.CurveMetaData;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.AbstractMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Characterization-тесты расчёта сдвига кривой. Проверяют текущее поведение,
 * включая лексикографическое сравнение и "ближайшую точку" по температуре.
 */
class CalculatorCharacterizationTest {
    private final Calculator calculator = new Calculator();

    private static CurveData curve(double[][] values) {
        CurveMetaData meta = new CurveMetaData();
        meta.setSensorModel("GD97-BPI");
        meta.setSerialNumber("G20109");
        meta.setDataFormat(CurveDataTypes.V_V_K);
        meta.setSetPointLimit(325);
        meta.setNumberOfBreakpoints(160);

        List<Map.Entry<Double, Double>> points = new java.util.ArrayList<>();
        for (double[] value : values) {
            points.add(new AbstractMap.SimpleEntry<>(value[0], value[1]));
        }

        CurveData curve = new CurveData();
        curve.setCurveMetaData(meta);
        curve.setCurvePoints(points);
        return curve;
    }

    @Test
    @DisplayName("Пустые/невалидные входные данные → CurveCalculationException с сообщением")
    void validatesInput() {
        CurveData empty = curve(new double[][]{{1.0, 100.0}});
        CurveData blankPoints = new CurveData();

        assertTrue(assertThrows(CurveCalculationException.class,
                () -> calculator.calculateActionHandlerNew(null, "1.0", empty))
                .getMessage().contains("Пустое значение температуры"));
        assertTrue(assertThrows(CurveCalculationException.class,
                () -> calculator.calculateActionHandlerNew("", "1.0", empty))
                .getMessage().contains("Пустое значение температуры"));
        assertTrue(assertThrows(CurveCalculationException.class,
                () -> calculator.calculateActionHandlerNew("100", null, empty))
                .getMessage().contains("Пустое значение напряжения"));
        assertTrue(assertThrows(CurveCalculationException.class,
                () -> calculator.calculateActionHandlerNew("100", "", empty))
                .getMessage().contains("Пустое значение напряжения"));
        assertTrue(assertThrows(CurveCalculationException.class,
                () -> calculator.calculateActionHandlerNew("100", "1.0", null))
                .getMessage().contains("Пустой набор данных кривой"));
        assertTrue(assertThrows(CurveCalculationException.class,
                () -> calculator.calculateActionHandlerNew("100", "1.0", blankPoints))
                .getMessage().contains("Пустой набор данных кривой"));
        assertTrue(assertThrows(CurveCalculationException.class,
                () -> calculator.calculateActionHandlerNew("  ", "1.0", empty))
                .getMessage().contains("после очистки строки"));
        assertTrue(assertThrows(CurveCalculationException.class,
                () -> calculator.calculateActionHandlerNew("100", "  ", empty))
                .getMessage().contains("после очистки строки"));
        assertTrue(assertThrows(CurveCalculationException.class,
                () -> calculator.calculateActionHandlerNew("abc", "1.0", empty))
                .getMessage().contains("Неверное значение температуры"));
        assertTrue(assertThrows(CurveCalculationException.class,
                () -> calculator.calculateActionHandlerNew("100", "abc", empty))
                .getMessage().contains("Неверное значение напряжения"));
    }

    @Test
    @DisplayName("Замена запятой на точку и trim; сдвиг всех точек на разницу напряжений")
    void calculatesShift() throws Exception {
        CurveData selected = curve(new double[][]{{1.0, 100.0}, {2.0, 200.0}});

        CalculatedCurveData result = calculator.calculateActionHandlerNew(" 200,0 ", " 2,1 ", selected);

        assertEquals(200.0, result.getNearestPoint());
        assertEquals(0.1, result.getShiftSize(), 1e-9);
        assertEquals(2, result.getCurveData().getCurvePoints().size());
        assertEquals(1.1, result.getCurveData().getCurvePoints().get(0).getKey(), 1e-9);
        assertEquals(2.1, result.getCurveData().getCurvePoints().get(1).getKey(), 1e-9);
        assertEquals(100.0, result.getCurveData().getCurvePoints().get(0).getValue());
        assertEquals(200.0, result.getCurveData().getCurvePoints().get(1).getValue());

        // исходная кривая не меняется, метаданные скопированы
        assertEquals(1.0, selected.getCurvePoints().get(0).getKey());
        assertNotSame(selected.getCurveMetaData(), result.getCurveData().getCurveMetaData());
        assertEquals("GD97-BPI", result.getCurveData().getCurveMetaData().getSensorModel());
    }

    @Test
    @DisplayName("Ближайшая точка ищется по температуре; NaN не находит точку")
    void nearestPointByTemperature() throws Exception {
        CurveData selected = curve(new double[][]{{1.0, 100.0}, {2.0, 200.0}});

        assertEquals(100.0, calculator.calculateActionHandlerNew("101", "1.0", selected).getNearestPoint());
        assertEquals(100.0, calculator.calculateActionHandlerNew("150", "2.0", selected).getNearestPoint(),
                "при равном расстоянии выбирается первая встреченная точка");

        assertTrue(assertThrows(CurveCalculationException.class,
                () -> calculator.calculateActionHandlerNew("NaN", "1.0", selected))
                .getMessage().contains("Не удалось найти ближайшую точку"));
    }

    @Test
    @DisplayName("Модель CalculatedCurveData: setter/getter для всех полей")
    void calculatedCurveDataAccessors() {
        CalculatedCurveData data = new CalculatedCurveData();
        CurveData curve = curve(new double[][]{{1.0, 100.0}});

        data.setCurveData(curve);
        data.setNearestPoint(100.0);
        data.setShiftSize(0.25);

        assertEquals(curve, data.getCurveData());
        assertEquals(100.0, data.getNearestPoint());
        assertEquals(0.25, data.getShiftSize());
    }
}
