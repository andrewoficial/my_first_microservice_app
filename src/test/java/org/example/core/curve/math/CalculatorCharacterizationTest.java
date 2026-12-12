package org.example.core.curve.math;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.AbstractMap;
import java.util.List;
import java.util.Map;

import org.example.core.curve.CurveData;
import org.example.core.curve.CurveDataTypes;
import org.example.core.curve.CurveMetaData;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Characterization-тесты расчёта сдвига кривой. Проверяют текущее поведение,
 * включая лексикографическое сравнение и "ближайшую точку" по температуре.
 */
class CalculatorCharacterizationTest {
    private static final int SET_POINT = 325;
    private static final int BREAKPOINTS = 160;
    private static final double KELVIN_100 = 100.0;
    private static final double KELVIN_200 = 200.0;
    private static final double SHIFT = 0.1;
    private static final double DELTA = 1e-9;
    private static final double VOLT_1_1 = 1.1;
    private static final double VOLT_2_1 = 2.1;
    private static final double SMALL_SHIFT = 0.25;
    private final Calculator calculator = new Calculator();

    private static CurveData curve(double[][] values) {
        CurveMetaData meta = new CurveMetaData();
        meta.setSensorModel("GD97-BPI");
        meta.setSerialNumber("G20109");
        meta.setDataFormat(CurveDataTypes.V_V_K);
        meta.setSetPointLimit(SET_POINT);
        meta.setNumberOfBreakpoints(BREAKPOINTS);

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
        CurveData empty = curve(new double[][]{{1.0, KELVIN_100}});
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
        CurveData selected = curve(new double[][]{{1.0, KELVIN_100}, {2.0, KELVIN_200}});

        CalculatedCurveData result = calculator.calculateActionHandlerNew(" 200,0 ", " 2,1 ", selected);

        assertEquals(KELVIN_200, result.getNearestPoint());
        assertEquals(SHIFT, result.getShiftSize(), DELTA);
        assertEquals(2, result.getCurveData().getCurvePoints().size());
        assertEquals(VOLT_1_1, result.getCurveData().getCurvePoints().get(0).getKey(), DELTA);
        assertEquals(VOLT_2_1, result.getCurveData().getCurvePoints().get(1).getKey(), DELTA);
        assertEquals(KELVIN_100, result.getCurveData().getCurvePoints().get(0).getValue());
        assertEquals(KELVIN_200, result.getCurveData().getCurvePoints().get(1).getValue());

        // исходная кривая не меняется, метаданные скопированы
        assertEquals(1.0, selected.getCurvePoints().get(0).getKey());
        assertNotSame(selected.getCurveMetaData(), result.getCurveData().getCurveMetaData());
        assertEquals("GD97-BPI", result.getCurveData().getCurveMetaData().getSensorModel());
    }

    @Test
    @DisplayName("Ближайшая точка ищется по температуре; NaN не находит точку")
    void nearestPointByTemperature() throws Exception {
        CurveData selected = curve(new double[][]{{1.0, KELVIN_100}, {2.0, KELVIN_200}});

        assertEquals(KELVIN_100, calculator.calculateActionHandlerNew("101", "1.0", selected).getNearestPoint());
        assertEquals(KELVIN_100, calculator.calculateActionHandlerNew("150", "2.0", selected).getNearestPoint(),
                "при равном расстоянии выбирается первая встреченная точка");

        assertTrue(assertThrows(CurveCalculationException.class,
                () -> calculator.calculateActionHandlerNew("NaN", "1.0", selected))
                .getMessage().contains("Не удалось найти ближайшую точку"));
    }

    @Test
    @DisplayName("Модель CalculatedCurveData: setter/getter для всех полей")
    void calculatedCurveDataAccessors() {
        CalculatedCurveData data = new CalculatedCurveData();
        CurveData curve = curve(new double[][]{{1.0, KELVIN_100}});

        data.setCurveData(curve);
        data.setNearestPoint(KELVIN_100);
        data.setShiftSize(SMALL_SHIFT);

        assertEquals(curve, data.getCurveData());
        assertEquals(KELVIN_100, data.getNearestPoint());
        assertEquals(SMALL_SHIFT, data.getShiftSize());
    }
}
