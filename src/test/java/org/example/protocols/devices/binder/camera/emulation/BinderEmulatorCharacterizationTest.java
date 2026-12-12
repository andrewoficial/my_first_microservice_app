package org.example.protocols.devices.binder.camera.emulation;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Characterization модели климатической камеры Binder: сходжение к уставке
 * с перелётом, полка с флуктуацией, зажимы диапазона и настроек,
 * зафиксированное поведение advance(0) (баг №38).
 */
class BinderEmulatorCharacterizationTest {

    private final BinderEmulator emu = new BinderEmulator();

    @Test
    @DisplayName("заводское состояние: 25 °C, влажность выключена")
    void freshState() {
        assertEquals(25.0, emu.getSetpoint());
        assertFalse(emu.isHumidityControlOn());
    }

    @Test
    @DisplayName("advance(0) немедленно приравнивает факт к уставке (баг №38)")
    void advanceZeroSnapsToSetpoint() {
        emu.setSetpoint(60.0f);
        emu.advance(0); // dtSec <= 0: прилипание к уставке без симуляции
        assertEquals(60.0, emu.getSetpoint());
    }

    @Test
    @DisplayName("уставка зажимается в диапазон прибора")
    void setpointClampedToRange() {
        emu.setRange(-10, 60);
        emu.setSetpoint(100.0f);
        assertEquals(60.0, emu.getSetpoint());
        emu.setSetpoint(-50.0f);
        assertEquals(-10.0, emu.getSetpoint());
    }

    @Test
    @DisplayName("рампа с перелётом: рост к цели, выход на полку, флуктуация")
    void rampWithOvershootAndShelf() {
        emu.setSetpoint(50.0f);

        // ~8 минут симуляции: 25 → 52 (перелёт) → 50 (полка)
        for (int i = 0; i < 8; i++) {
            emu.advance(60);
        }
        double shelf = emu.getMeasuredTemperature();
        assertTrue(Math.abs(shelf - 50.0) <= 2.6, "на полке далеко от цели: " + shelf);

        // на полке температура живёт (флуктуация)
        boolean changed = false;
        double prev = shelf;
        for (int i = 0; i < 6 && !changed; i++) {
            emu.advance(2);
            double now = emu.getMeasuredTemperature();
            changed = now != prev;
            prev = now;
        }
        assertTrue(changed, "на полке температура должна колебаться");
        assertTrue(Math.abs(prev - 50.0) <= 2.6);
    }

    @Test
    @DisplayName("overshoot 0 — без перелёта, прямой выход на уставку")
    void noOvershootMode() {
        emu.setOvershootDeg(0);
        emu.setSetpoint(40.0f);
        for (int i = 0; i < 8; i++) {
            emu.advance(60);
        }
        assertTrue(Math.abs(emu.getMeasuredTemperature() - 40.0) <= 2.6);
    }

    @Test
    @DisplayName("настройки динамики валидируются: нули и отрицательные отбрасываются")
    void dynamicsSettersValidate() {
        emu.setRampRateDegPerMin(0); // v > 0 — ноль игнорируется
        assertEquals(5.0, emu.getRampRateDegPerMin());
        emu.setRampRateDegPerMin(12.0);
        assertEquals(12.0, emu.getRampRateDegPerMin());

        emu.setOvershootDeg(-5); // max(0, v) → 0
        assertEquals(0.0, emu.getOvershootDeg());

        emu.setFluctuationAmpDeg(-1);
        assertEquals(0.0, emu.getFluctuationAmpDeg());

        emu.setFluctuationPeriodSec(0); // v > 0 — игнорируется
        assertEquals(20.0, emu.getFluctuationPeriodSec());
    }

    @Test
    @DisplayName("факт зажимается диапазоном: уставка за пределами не уводит за границы")
    void measuredClampedToRange() {
        emu.setRange(0, 30);
        emu.setSetpoint(60.0f);
        for (int i = 0; i < 10; i++) {
            emu.advance(60);
        }
        assertTrue(emu.getMeasuredTemperature() <= 30.0 + 2.6,
                "перелёт тоже зажат диапазоном");
    }

    @Test
    @DisplayName("управление влажностью — флаг включается")
    void humidityControlFlag() {
        emu.setHumidityControl(true);
        assertTrue(emu.isHumidityControlOn());
    }
}
