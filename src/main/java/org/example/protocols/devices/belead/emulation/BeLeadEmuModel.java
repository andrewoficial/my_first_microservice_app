package org.example.protocols.devices.belead.emulation;

import java.util.Locale;

/**
 * Presentation-модель панели эмуляции BeLead: форматы экранов, счётчик
 * запросов и состояние ручного ответа. Вся логика, которую раньше держала
 * панель, — здесь; Swing-панель только отображает строки.
 */
public class BeLeadEmuModel {

    /** Итог применения ручного ответа: цвет и текст статуса панели. */
    public enum Status { OK, NEUTRAL, ERROR }

    public record ManualDecision(byte[] frame, String status, Status kind) {
    }

    private final BeLeadEmulator emulator;
    private long requestCount = 0;

    public BeLeadEmuModel(BeLeadEmulator emulator) {
        this.emulator = emulator;
    }

    // ------------------------------------------------------------------
    // Экраны
    // ------------------------------------------------------------------

    public String concentrationText() {
        return String.format(Locale.US, "%.2f ppm", emulator.getConcentrationPpm());
    }

    /** Концентрация положительная — экран «живой» (зелёный), иначе серый. */
    public boolean isConcentrationPositive() {
        return emulator.getConcentrationPpm() > 0;
    }

    public String temperatureText() {
        return String.format(Locale.US, "%.2f °C", emulator.getTemperatureC());
    }

    public String versionText() {
        return "Прошивка: " + emulator.getFirmwareMajor()
                + "." + emulator.getFirmwareMinor()
                + "   ·   статус: 0x"
                + String.format("%04X", emulator.getStatusWord());
    }

    public String calibrationText() {
        float calibration = emulator.getLastSpanCalibrationPpm();
        return "Последняя span-калибровка: "
                + (Float.isNaN(calibration)
                ? "—"
                : String.format(Locale.US, "%.4f ppm", calibration));
    }

    // ------------------------------------------------------------------
    // Счётчик запросов и строки обмена
    // ------------------------------------------------------------------

    /** Увеличивает счётчик и возвращает текст «Принято запросов: N». */
    public long onRequest() {
        return ++requestCount;
    }

    public long requestCount() {
        return requestCount;
    }

    public String requestCountText() {
        return "Принято запросов: " + requestCount;
    }

    public String requestText(byte[] frame) {
        return new BeLeadResponder(emulator).describeRequest(frame);
    }

    public String rxText(byte[] frame) {
        return "RX: " + BeLeadEmuSupport.hex(frame);
    }

    public String txText(byte[] frame) {
        return "TX: " + BeLeadEmuSupport.hex(frame) + "  (" + frame.length + " байт)";
    }

    // ------------------------------------------------------------------
    // Ручной ответ
    // ------------------------------------------------------------------

    /**
     * Разбор ручного ответа из hex-строки.
     *
     * @param enabled включён ли чекбокс «Ручной ответ»
     * @param hexText текст поля
     * @return кадр (null — обычный режим), текст статуса и вид раскраски
     */
    public ManualDecision manualDecision(boolean enabled, String hexText) {
        if (!enabled) {
            return new ManualDecision(null, "обычный режим", Status.NEUTRAL);
        }
        byte[] frame;
        try {
            frame = BeLeadEmuSupport.parseHex(hexText);
        } catch (IllegalArgumentException ex) {
            return new ManualDecision(null, ex.getMessage(), Status.ERROR);
        }
        if (frame.length == 0) {
            return new ManualDecision(null, "пусто — обычный режим", Status.OK);
        }
        return new ManualDecision(frame, "OK, " + frame.length + " байт", Status.OK);
    }
}
