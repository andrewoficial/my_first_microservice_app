package org.example.protocols.devices.belead.emulation;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Characterization presentation-модели панели эмуляции BeLead: форматы
 * экранов, счётчик запросов, ручной ответ. Раньше эта логика жила в панели
 * и не покрывалась тестами.
 */
class BeLeadEmuModelTest {

    private final BeLeadEmulator emulator = new BeLeadEmulator();
    private final BeLeadEmuModel model = new BeLeadEmuModel(emulator);

    // ------------------------------------------------------------------
    // Экраны
    // ------------------------------------------------------------------

    @Test
    @DisplayName("экраны концентрации и температуры в дефолтных значениях")
    void screensWithDefaults() {
        assertEquals("12.50 ppm", model.concentrationText());
        assertEquals("24.50 °C", model.temperatureText());
        assertTrue(model.isConcentrationPositive());
    }

    @Test
    @DisplayName("строка версии: прошивка и статус в hex")
    void versionText() {
        emulator.setFirmwareMajor(3);
        emulator.setFirmwareMinor(11);
        emulator.setStatusWord(0x1234);
        assertEquals("Прошивка: 3.11   ·   статус: 0x1234", model.versionText());
    }

    @Test
    @DisplayName("калибровка: NaN — прочерк, значение — с четырьмя знаками")
    void calibrationText() {
        assertEquals("Последняя span-калибровка: —", model.calibrationText());
        emulator.setLastSpanCalibrationPpm(12.34567f);
        assertEquals("Последняя span-калибровка: 12.3457 ppm", model.calibrationText());
    }

    @Test
    @DisplayName("концентрация <= 0 — экран не «живой»")
    void concentrationNotPositive() {
        emulator.setConcentrationPpm(0f);
        assertFalse(model.isConcentrationPositive());
    }

    // ------------------------------------------------------------------
    // Счётчик запросов и строки обмена
    // ------------------------------------------------------------------

    @Test
    @DisplayName("счётчик запросов инкрементируется, текст — «Принято запросов: N»")
    void requestCounter() {
        assertEquals(0, model.requestCount());
        model.onRequest();
        assertEquals("Принято запросов: 1", model.requestCountText());
        model.onRequest();
        model.onRequest();
        assertEquals("Принято запросов: 3", model.requestCountText());
        assertEquals(3, model.requestCount());
    }

    @Test
    @DisplayName("строки RX/TX обмена")
    void rxTxTexts() {
        byte[] frame = {(byte) 0xA5, 0x13, 1};
        assertEquals("RX: A5 13 01", model.rxText(frame));
        assertEquals("TX: A5 13 01  (3 байт)", model.txText(frame));
    }

    @Test
    @DisplayName("requestText — имена команд респондера")
    void requestTextUsesResponder() {
        assertEquals("getAllData", model.requestText(
                new byte[]{(byte) 0xA5, (byte) 0x13, 0x01}));
    }

    // ------------------------------------------------------------------
    // Ручной ответ
    // ------------------------------------------------------------------

    @Test
    @DisplayName("чекбокс выключен → нейтрально, кадра нет")
    void manualDisabled() {
        BeLeadEmuModel.ManualDecision decision = model.manualDecision(false, "A513");
        assertNull(decision.frame());
        assertEquals("обычный режим", decision.status());
        assertEquals(BeLeadEmuModel.Status.NEUTRAL, decision.kind());
    }

    @Test
    @DisplayName("пустая hex-строка при включённом чекбоксе → «пусто — обычный режим»")
    void manualEmpty() {
        BeLeadEmuModel.ManualDecision decision = model.manualDecision(true, "  ");
        assertNull(decision.frame());
        assertEquals("пусто — обычный режим", decision.status());
        assertEquals(BeLeadEmuModel.Status.OK, decision.kind());
    }

    @Test
    @DisplayName("ошибка разбора → текст ошибки, ERROR")
    void manualError() {
        BeLeadEmuModel.ManualDecision decision = model.manualDecision(true, "ZZ");
        assertNull(decision.frame());
        assertEquals("только hex-цифры, чётное число", decision.status());
        assertEquals(BeLeadEmuModel.Status.ERROR, decision.kind());
    }

    @Test
    @DisplayName("корректный hex → кадр и «OK, N байт»")
    void manualOk() {
        BeLeadEmuModel.ManualDecision decision = model.manualDecision(true, "A5 13 01");
        assertArrayEquals(new byte[]{(byte) 0xA5, 0x13, 0x01}, decision.frame());
        assertEquals("OK, 3 байт", decision.status());
        assertEquals(BeLeadEmuModel.Status.OK, decision.kind());
    }

}
