package org.example.protocols.devices.stu.mcps.control;

import org.example.protocols.devices.stu.mcps.control.McpsSequencePulseService.ValidationResult;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Characterization чистой логики окна настроек канала — правила перенесены
 * из {@code channelSettings.validatePeriod}/{@code startPulse} как есть
 * (отличие от диалога последовательности: диапазон 1..65535 проверяется
 * только в startPulse, у полей — только разбор чисел).
 */
class McpsChannelLogicTest {

    // ------------------------------------------------------------------
    // validatePeriodFields
    // ------------------------------------------------------------------

    @Test
    @DisplayName("валидные поля — valid, числа разобраны")
    void validFields() {
        ValidationResult result = McpsChannelLogic.validatePeriodFields(
                "100", "300", 37, false, 100, 300);
        assertTrue(result.isValid());
        assertNull(result.message());
        assertEquals(100, result.duration());
        assertEquals(300, result.period());
    }

    @Test
    @DisplayName("нечисловые поля — рамка (field) без текста диалога")
    void nonNumericFieldsBorderOnly() {
        ValidationResult duration = McpsChannelLogic.validatePeriodFields(
                "abc", "300", 37, false, 100, 300);
        assertEquals("duration", duration.field());
        assertNull(duration.message());
        assertFalse(duration.showDialog());

        ValidationResult period = McpsChannelLogic.validatePeriodFields(
                "100", "abc", 37, false, 100, 300);
        assertEquals("period", period.field());
        assertNull(period.message());
    }

    @Test
    @DisplayName("период < длительности: текст зависит от изменённого поля")
    void periodLessThanDuration() {
        assertEquals("Вы задали период 50, а был период 300. "
                        + "Период не может быть меньше длительности (100).",
                McpsChannelLogic.validatePeriodFields("100", "50", 37, true, 100, 300).message());

        assertEquals("Вы задали длительность 400, а была длительность 100. "
                        + "Длительность не может быть больше периода (300).",
                McpsChannelLogic.validatePeriodFields("400", "300", 37, false, 100, 300).message());
    }

    @Test
    @DisplayName("период < 2× мин. интервала (>= длительности) — диалог с period")
    void periodLessThanDoubleMinInterval() {
        ValidationResult result = McpsChannelLogic.validatePeriodFields(
                "30", "70", 37, true, 30, 70);
        assertEquals("Период не может быть меньше 74 мс (мин. интервал между командами × 2).",
                result.message());
        assertEquals("period", result.field());
        assertTrue(result.showDialog());
    }

    // ------------------------------------------------------------------
    // validatePulseStart (правила строже: + период ≤ 65535)
    // ------------------------------------------------------------------

    @Test
    @DisplayName("допустимый импульсный режим — null")
    void pulseStartValid() {
        assertNull(McpsChannelLogic.validatePulseStart(100, 300, 37));
        assertNull(McpsChannelLogic.validatePulseStart(1, 65535, 37));
    }

    @Test
    @DisplayName("период > 65535 — отдельное правило окна канала (нет в диалоге последовательности)")
    void pulseStartPeriodTooBig() {
        assertEquals("Длительность 1..65535, Период >= длительности",
                McpsChannelLogic.validatePulseStart(100, 70000, 37));
    }

    @Test
    @DisplayName("длительность 0 / период < длительности / период < 2× мин. интервала")
    void pulseStartInvalid() {
        assertEquals("Длительность 1..65535, Период >= длительности",
                McpsChannelLogic.validatePulseStart(0, 300, 37));
        assertEquals("Длительность 1..65535, Период >= длительности",
                McpsChannelLogic.validatePulseStart(400, 300, 37));
        assertEquals("Период не может быть меньше 74 мс (мин. интервал между командами × 2).",
                McpsChannelLogic.validatePulseStart(30, 70, 37));
    }

    // ------------------------------------------------------------------
    // Строки команд
    // ------------------------------------------------------------------

    @Test
    @DisplayName("команды: постоянное вкл/выкл, импульс, выключение")
    void commands() {
        assertEquals("@WR01 1,0", McpsChannelLogic.constantCommand(1, true));
        assertEquals("@WR01 0", McpsChannelLogic.constantCommand(1, false));
        assertEquals("@WR12 1,500", McpsChannelLogic.pulseOnCommand(12, 500));
        assertEquals("@WR12 0", McpsChannelLogic.offCommand(12));
    }

    // ------------------------------------------------------------------
    // Тексты-ограничители
    // ------------------------------------------------------------------

    @Test
    @DisplayName("тексты-ограничители совпадают с оригинальными диалогами окна")
    void guardTexts() {
        assertEquals("Сначала остановите импульсный режим на активном канале",
                McpsChannelLogic.CONSTANT_TOGGLE_BLOCKED);
        assertEquals("Уже работает импульсный режим на другом канале/последовательности",
                McpsChannelLogic.PULSE_ELSEWHERE);
    }
}
