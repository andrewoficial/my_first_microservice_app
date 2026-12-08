package org.example.protocols.devices.belead.emulation;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Модель NDIR-датчика BeLead (бинарный протокол, близкий к Dynament).
 *
 * <p>Хранит значения, которые эмулятор отдаёт в ответ на {@code getAllData}
 * (id {@code 0x01}) и {@code getSimpleData} (id {@code 0x06}). Поля намеренно
 * простые: панель эмулятора меняет их напрямую, а {@link BeLeadResponder}
 * собирает из них кадры.
 */
public class BeLeadEmulator {

    /** Как отвечать на запись (setZero / setConc). */
    public enum WriteResponse {
        ACK,
        NAK
    }

    private static final Map<Integer, String> STATUS_FLAGS;

    static {
        Map<Integer, String> flags = new LinkedHashMap<>();
        flags.put(0x0001, "Signal Timeout");
        flags.put(0x0004, "Signal Noise");
        flags.put(0x0040, "Detector Low");
        flags.put(0x0080, "Reference Low");
        flags.put(0x0800, "Voltage Monitor Error");
        flags.put(0x1000, "Config Checksum Error");
        flags.put(0x2000, "Private Checksum Error");
        flags.put(0x4000, "User EEPROM Checksum Error");
        flags.put(0x8000, "Program Checksum Error");
        STATUS_FLAGS = Collections.unmodifiableMap(flags);
    }

    private volatile int firmwareMajor = 1;
    private volatile int firmwareMinor = 2;
    private volatile int statusWord = 0;

    private volatile float concentrationPpm = 12.5f;
    private volatile float temperatureC = 24.5f;
    private volatile int detectorSignal = 0x1234;
    private volatile int referenceSignal = 0x5678;
    private volatile float absorbance = 0.25f;

    private volatile float simpleHumidityPercent = 45.0f;

    /** Тип газа: 1 = CH4 (метан), 2 = C3H8 (пропан), 3 = C4H10 (бутан). */
    private volatile int gasType = 1;

    /**
     * Длина payload getAllData. Реальный прибор отдаёт 20 значимых байт
     * (полный кадр 27 байт). Второй вариант — 32 байта (кадр 39 байт), как
     * ожидает {@code BeLeadCommandRegistry}; нужен для проверки парсера на
     * «длинном» ответе.
     */
    private volatile int allDataPayloadLength = 20;

    /**
     * DLE-стаффинг: байт данных {@code 0x10} передаётся как {@code 10 10}.
     * Официальный протокол BeLead (PDF V2.1 EN) стаффинга не описывает, и
     * реальный датчик шлёт {@code 0x10} внутри payload без удвоения — поэтому
     * по умолчанию выключен. Оставлен для экспериментов с Dynament-подобными
     * кадрами.
     */
    private volatile boolean dleStuffing = false;

    private volatile WriteResponse writeResponse = WriteResponse.ACK;
    private volatile int nakCode = 1;

    private volatile float lastSpanCalibrationPpm = Float.NaN;

    public static Map<Integer, String> statusFlags() {
        return STATUS_FLAGS;
    }

    /** Текстовая расшифровка статусного слова, как её делает парсер. */
    public static String describeStatus(int statusWord) {
        StringBuilder active = new StringBuilder();
        for (Map.Entry<Integer, String> entry : STATUS_FLAGS.entrySet()) {
            if ((statusWord & entry.getKey()) != 0) {
                if (active.length() > 0) {
                    active.append(", ");
                }
                active.append(entry.getValue());
            }
        }
        return active.length() > 0 ? active.toString() : "No active flags";
    }

    public int getFirmwareMajor() {
        return firmwareMajor;
    }

    public void setFirmwareMajor(int firmwareMajor) {
        this.firmwareMajor = clamp(firmwareMajor, 0, 255);
    }

    public int getFirmwareMinor() {
        return firmwareMinor;
    }

    public void setFirmwareMinor(int firmwareMinor) {
        this.firmwareMinor = clamp(firmwareMinor, 0, 255);
    }

    public int getStatusWord() {
        return statusWord;
    }

    public void setStatusWord(int statusWord) {
        this.statusWord = statusWord & 0xFFFF;
    }

    public float getConcentrationPpm() {
        return concentrationPpm;
    }

    public void setConcentrationPpm(float concentrationPpm) {
        if (Float.isFinite(concentrationPpm)) {
            this.concentrationPpm = concentrationPpm;
        }
    }

    public float getTemperatureC() {
        return temperatureC;
    }

    public void setTemperatureC(float temperatureC) {
        if (Float.isFinite(temperatureC)) {
            this.temperatureC = temperatureC;
        }
    }

    public int getDetectorSignal() {
        return detectorSignal;
    }

    public void setDetectorSignal(int detectorSignal) {
        this.detectorSignal = detectorSignal & 0xFFFF;
    }

    public int getReferenceSignal() {
        return referenceSignal;
    }

    public void setReferenceSignal(int referenceSignal) {
        this.referenceSignal = referenceSignal & 0xFFFF;
    }

    public float getAbsorbance() {
        return absorbance;
    }

    public void setAbsorbance(float absorbance) {
        if (Float.isFinite(absorbance)) {
            this.absorbance = absorbance;
        }
    }

    public float getSimpleHumidityPercent() {
        return simpleHumidityPercent;
    }

    public void setSimpleHumidityPercent(float simpleHumidityPercent) {
        if (Float.isFinite(simpleHumidityPercent)) {
            this.simpleHumidityPercent = simpleHumidityPercent;
        }
    }

    public int getGasType() {
        return gasType;
    }

    /** 1 = CH4 (метан), 2 = C3H8 (пропан), 3 = C4H10 (бутан). */
    public void setGasType(int gasType) {
        this.gasType = clamp(gasType, 1, 3);
    }

    public int getAllDataPayloadLength() {
        return allDataPayloadLength;
    }

    public void setAllDataPayloadLength(int length) {
        this.allDataPayloadLength = length == 32 ? 32 : 20;
    }

    public boolean isDleStuffing() {
        return dleStuffing;
    }

    public void setDleStuffing(boolean dleStuffing) {
        this.dleStuffing = dleStuffing;
    }

    public WriteResponse getWriteResponse() {
        return writeResponse;
    }

    public void setWriteResponse(WriteResponse writeResponse) {
        this.writeResponse = writeResponse == null ? WriteResponse.ACK : writeResponse;
    }

    public int getNakCode() {
        return nakCode;
    }

    public void setNakCode(int nakCode) {
        this.nakCode = clamp(nakCode, 0, 255);
    }

    /** Последнее значение span-калибровки, которое прислал хост. */
    public float getLastSpanCalibrationPpm() {
        return lastSpanCalibrationPpm;
    }

    public void setLastSpanCalibrationPpm(float lastSpanCalibrationPpm) {
        this.lastSpanCalibrationPpm = lastSpanCalibrationPpm;
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
