package org.example.protocols.devices.tt5166.emulation;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Characterization чистой модели термокамеры TT5166 (автор приложил исходник как важный узел).
 * Ни таймеров, ни портов, ни GUI: только синхронный {@link TT5166Emulator#advance(double)}.
 */
class TT5166EmulatorCharacterizationTest {

    @Test
    @DisplayName("Включённая камера ползёт к уставкам и считает выходную мощность с clamp")
    void advanceWhenOnRampsTowardsSetpoints() {
        TT5166Emulator emulator = new TT5166Emulator();
        emulator.setOn(true);
        emulator.setSetpointC(30);
        emulator.setHumiditySetpoint(60);
        emulator.setRampRateCPerSec(2);

        emulator.advance(0.5);

        assertEquals(21.0, emulator.getCurrentTempC(), 0.0001);
        assertEquals(40.5, emulator.getCurrentHumidity(), 0.0001);
        assertEquals(90.0, emulator.getTempOutputPct(), 0.0001);
        assertEquals(100.0, emulator.getHumOutputPct(), 0.0001);
        assertTrue(emulator.isOn());

        // Меньше шага ramp => «прилипание» к целевой уставке
        emulator.setSetpointC(21.2);
        emulator.advance(0.5);
        assertEquals(21.2, emulator.getCurrentTempC(), 0.0001);
    }

    @Test
    @DisplayName("Выключенная камера медленно дрейфует к комнатной среде и обнуляет выходы")
    void advanceWhenOffDriftsToRoomAndClearsOutputs() {
        TT5166Emulator emulator = new TT5166Emulator();
        emulator.setCurrentTempC(25);
        emulator.setCurrentHumidity(50);
        emulator.setTempOutputPct(70);
        emulator.setHumOutputPct(70);
        assertFalse(emulator.isOn());

        // dt > 0.5 обрезается до полусекунды, дрейф очень маленький
        emulator.advance(10);

        assertEquals(24.9983333, emulator.getCurrentTempC(), 0.0001);
        assertEquals(49.9983333, emulator.getCurrentHumidity(), 0.0001);
        assertEquals(0.0, emulator.getTempOutputPct(), 0.0001);
        assertEquals(0.0, emulator.getHumOutputPct(), 0.0001);
    }

    @Test
    @DisplayName("Дополнительные каналы, время программы и границы значений")
    void channelsAndProgramTime() {
        TT5166Emulator emulator = new TT5166Emulator();

        assertEquals(20.0, emulator.getChannelTempC(2), 0.0001);
        assertEquals(20.0, emulator.getChannelTempC(3), 0.0001);
        assertEquals(20.0, emulator.getChannelTempC(4), 0.0001);
        assertEquals(20.0, emulator.getChannelTempC(99), 0.0001);

        emulator.setChannelTempC(2, 21.5);
        emulator.setChannelTempC(3, 22.5);
        emulator.setChannelTempC(4, 23.5);
        emulator.setChannelTempC(99, 24.5);
        assertEquals(21.5, emulator.getChannelTempC(2), 0.0001);
        assertEquals(22.5, emulator.getChannelTempC(3), 0.0001);
        // Баг №40 исправлен: неизвестный индекс игнорируется, канал 4 не меняется
        assertEquals(23.5, emulator.getChannelTempC(4), 0.0001);
        assertEquals(23.5, emulator.getChannelTempC(99), 0.0001);

        emulator.setProgramTime(-1, 99);
        assertEquals(0, emulator.getProgramHours());
        assertEquals(59, emulator.getProgramMinutes());
        emulator.setProgramTime(3, 12);
        assertEquals(3, emulator.getProgramHours());
        assertEquals(12, emulator.getProgramMinutes());

        emulator.setProgramMode(true);
        assertTrue(emulator.isProgramMode());
    }

    @Test
    @DisplayName("Сеттеры обрезают значения по диапазонам, геттеры возвращают clamp")
    void settersClampValues() {
        TT5166Emulator emulator = new TT5166Emulator();

        assertEquals(25.0, emulator.getSetpointC(), 0.0001);
        assertEquals(40.0, emulator.getCurrentHumidity(), 0.0001);
        assertEquals(50.0, emulator.getHumiditySetpoint(), 0.0001);
        assertEquals(2.0, emulator.getRampRateCPerSec(), 0.0001);

        emulator.setSetpointC(1000);
        assertEquals(200.0, emulator.getSetpointC(), 0.0001);
        emulator.setSetpointC(-1000);
        assertEquals(-100.0, emulator.getSetpointC(), 0.0001);

        emulator.setCurrentHumidity(-5);
        assertEquals(0.0, emulator.getCurrentHumidity(), 0.0001);
        emulator.setHumiditySetpoint(500);
        assertEquals(100.0, emulator.getHumiditySetpoint(), 0.0001);
        emulator.setTempOutputPct(-5);
        assertEquals(0.0, emulator.getTempOutputPct(), 0.0001);
        emulator.setTempOutputPct(500);
        assertEquals(100.0, emulator.getTempOutputPct(), 0.0001);
        emulator.setHumOutputPct(-5);
        assertEquals(0.0, emulator.getHumOutputPct(), 0.0001);
        emulator.setHumOutputPct(500);
        assertEquals(100.0, emulator.getHumOutputPct(), 0.0001);

        emulator.setFaultCode(-1);
        assertEquals(0, emulator.getFaultCode());
        emulator.setFaultCode(70_000);
        assertEquals(0xFFFF, emulator.getFaultCode());
        emulator.setRampRateCPerSec(-5);
        assertEquals(0.1, emulator.getRampRateCPerSec(), 0.0001);

        assertEquals(1.0, emulator.getTempGradientCPer10Min(), 0.0001);
        assertEquals(1.0, emulator.getHumGradientPctPer10Min(), 0.0001);
        emulator.setTempGradientCPer10Min(-5);
        emulator.setHumGradientPctPer10Min(-5);
        assertEquals(0.0, emulator.getTempGradientCPer10Min(), 0.0001);
        assertEquals(0.0, emulator.getHumGradientPctPer10Min(), 0.0001);
        emulator.setTempGradientCPer10Min(7.5);
        emulator.setHumGradientPctPer10Min(2.5);
        assertEquals(7.5, emulator.getTempGradientCPer10Min(), 0.0001);
        assertEquals(2.5, emulator.getHumGradientPctPer10Min(), 0.0001);
    }
}
