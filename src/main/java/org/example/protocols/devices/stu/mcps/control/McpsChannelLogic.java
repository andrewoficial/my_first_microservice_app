package org.example.protocols.devices.stu.mcps.control;

import org.example.protocols.devices.stu.mcps.control.McpsSequencePulseService.ValidationResult;

/**
 * Чистая логика окна настроек канала SPB_STU_MCPS: правила валидации
 * (characterization {@code channelSettings.validatePeriod}/{@code startPulse}
 * как есть) и строки команд. Без Swing — окно только красит рамки и показывает
 * диалоги по результату.
 */
public final class McpsChannelLogic {

    /** Кнопка «Вкл/Выкл» заблокирована, пока не остановлен импульс на другом канале. */
    public static final String CONSTANT_TOGGLE_BLOCKED =
            "Сначала остановите импульсный режим на активном канале";
    /** Старт импульса заблокирован, пока импульсный режим идёт на другом канале/последовательности. */
    public static final String PULSE_ELSEWHERE =
            "Уже работает импульсный режим на другом канале/последовательности";

    private McpsChannelLogic() {
    }

    // ------------------------------------------------------------------
    // Валидация полей длительности/периода
    // ------------------------------------------------------------------

    /**
     * Правила окна канала (они проще, чем в диалоге последовательности):
     * нечисловые поля — рамка без диалога; период &lt; длительности — диалог
     * с текстом по изменённому полю; период &lt; 2× мин. интервала — диалог.
     * Диапазон 1..65535 здесь НЕ проверяется (проверяется в startPulse).
     *
     * @param lastDuration последняя подтверждённая длительность (для текста ошибки)
     * @param lastPeriod   последний подтверждённый период (для текста ошибки)
     */
    public static ValidationResult validatePeriodFields(String durationText, String periodText,
                                                        int minCommandIntervalMs,
                                                        boolean periodChanged,
                                                        int lastDuration, int lastPeriod) {
        int dur;
        try {
            dur = Integer.parseInt(durationText == null ? "" : durationText.trim());
        } catch (NumberFormatException e) {
            return new ValidationResult(null, "duration", false, 0, 0);
        }
        int per;
        try {
            per = Integer.parseInt(periodText == null ? "" : periodText.trim());
        } catch (NumberFormatException e) {
            return new ValidationResult(null, "period", false, 0, 0);
        }

        if (per < dur) {
            String message = periodChanged
                    ? "Вы задали период " + per + ", а был период " + lastPeriod
                      + ". Период не может быть меньше длительности (" + dur + ")."
                    : "Вы задали длительность " + dur + ", а была длительность " + lastDuration
                      + ". Длительность не может быть больше периода (" + per + ").";
            String field = periodChanged ? "period" : "duration";
            return new ValidationResult(message, field, true, dur, per);
        }
        if (per < minCommandIntervalMs * 2) {
            return new ValidationResult(
                    "Период не может быть меньше " + (minCommandIntervalMs * 2)
                            + " мс (мин. интервал между командами × 2).",
                    "period", true, dur, per);
        }
        return new ValidationResult(null, null, false, dur, per);
    }

    // ------------------------------------------------------------------
    // Старт импульсного режима (правила строже, чем у полей)
    // ------------------------------------------------------------------

    /** Сообщение об ошибке старта импульсного режима или {@code null}, если запуск допустим. */
    public static String validatePulseStart(int duration, int period, int minCommandIntervalMs) {
        if (duration < 1 || duration > 65535 || period < duration || period > 65535) {
            return "Длительность 1..65535, Период >= длительности";
        }
        if (period < minCommandIntervalMs * 2) {
            return "Период не может быть меньше " + (minCommandIntervalMs * 2)
                    + " мс (мин. интервал между командами × 2).";
        }
        return null;
    }

    // ------------------------------------------------------------------
    // Строки команд
    // ------------------------------------------------------------------

    /** Постоянное включение/выключение выхода: {@code @WRxx 1,0} / {@code @WRxx 0}. */
    public static String constantCommand(int channel, boolean on) {
        return String.format("@WR%02d %s", channel, on ? "1,0" : "0");
    }

    /** Импульс: {@code @WRxx 1,<duration>}. */
    public static String pulseOnCommand(int channel, int duration) {
        return String.format("@WR%02d 1,%d", channel, duration);
    }

    /** Выключение выхода: {@code @WRxx 0}. */
    public static String offCommand(int channel) {
        return String.format("@WR%02d 0", channel);
    }
}
