package org.example.protocols.devices.stu.mcps.emulation;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Таблица истинности виртуального прибора SPB_STU_MCPS — снята с
 * {@code McpsTestResponderPanel.handleIncomingCommand} (characterization,
 * 2026-12-10). Модель без Swing: команды подаются напрямую.
 */
class McpsDeviceModelTest {

    private final McpsDeviceModel model = new McpsDeviceModel();

    @AfterEach
    void tearDown() {
        model.shutdown();
    }

    // ------------------------------------------------------------------
    // @WR — запись выходов
    // ------------------------------------------------------------------

    @Test
    @DisplayName("@WR01 1 → OK, канал включён, счётчик импульсов = 1")
    void writeTurnsOn() {
        assertEquals("@WR01 OK", model.respond("@WR01 1"));
        assertTrue(model.isChannelOn(1));
        assertEquals(1, model.getPulseCount(1));
    }

    @Test
    @DisplayName("@WR01 1,50 → импульс; автовыключение по истечении длительности")
    void pulseTurnsOffAfterDuration() {
        long now = System.currentTimeMillis();
        assertEquals("@WR01 OK", model.respond("@WR01 1,50"));
        assertTrue(model.isChannelOn(1));

        model.processAutoOff(now + 49);
        assertTrue(model.isChannelOn(1), "до истечения длительности канал ещё включён");

        model.processAutoOff(now + 51);
        assertFalse(model.isChannelOn(1), "после истечения канал погас");
        // автовыключение — не новый импульс
        assertEquals(1, model.getPulseCount(1));
    }

    @Test
    @DisplayName("@WR01 0 → выключение; повторное выключение выключенного — no-op")
    void writeTurnsOffAndIsIdempotent() {
        model.respond("@WR01 1");
        assertEquals("@WR01 OK", model.respond("@WR01 0"));
        assertFalse(model.isChannelOn(1));

        long pulses = model.getPulseCount(1);
        model.respond("@WR01 0");
        assertEquals(pulses, model.getPulseCount(1), "повторное 0 не создаёт импульс");
    }

    @Test
    @DisplayName("@WR вне 1..8 / без состояния / нечисловое состояние — ответа нет")
    void writeInvalidInputsGiveNoResponse() {
        assertNull(model.respond("@WR09 1"));
        assertNull(model.respond("@WR00 1"));
        assertNull(model.respond("@WR01"));
        assertNull(model.respond("@WR01 x"));

        assertFalse(model.isChannelOn(1), "битые команды не меняют состояние");
    }

    @Test
    @DisplayName("три импульса с шагом 100 мс (по моментам ВКЛ) → 10 Гц, джиттер 0")
    void pulsesAndFrequency() {
        long base = System.currentTimeMillis();
        model.setChannelOn(1, base, 0);
        model.setChannelOff(1, base + 50);
        model.setChannelOn(1, base + 100, 0);
        model.setChannelOff(1, base + 150);
        model.setChannelOn(1, base + 200, 0);
        // частота считается по моментам ВКЛ: base, base+100, base+200
        assertEquals(3, model.getPulseCount(1));
        assertEquals(10.0, model.frequency(1), 0.01);
        assertEquals(0.0, model.jitter(1), 0.001);
    }

    // ------------------------------------------------------------------
    // Чтения
    // ------------------------------------------------------------------

    @Test
    @DisplayName("@RO<ch> → @RA<ch> 0|1 по реальному состоянию")
    void readOutputReflectsState() {
        assertEquals("@RA03 0", model.respond("@RO03"));
        model.respond("@WR03 1");
        assertEquals("@RA03 1", model.respond("@RO03"));
    }

    @Test
    @DisplayName("@RPOU → @RAOU <8 бит выходов>")
    void readOutPortBits() {
        model.respond("@WR01 1");
        model.respond("@WR08 1");
        assertEquals("@RAOU 10000001", model.respond("@RPOU"));
    }

    @Test
    @DisplayName("@RDMD → @RAMD Manual; @RI<ch> → @RA<ch> 0 (входы не симулируются)")
    void readModeAndInputs() {
        assertEquals("@RAMD Manual", model.respond("@RDMD"));
        assertEquals("@RA05 0", model.respond("@RI05"));
        assertEquals("@RAIN 00000000", model.respond("@RPIN"));
    }

    // ------------------------------------------------------------------
    // Неизвестное и кривое
    // ------------------------------------------------------------------

    @Test
    @DisplayName("неизвестная команда / null — ответа нет")
    void unknownCommandsGiveNoResponse() {
        assertNull(model.respond("@HELLO"));
        assertNull(model.respond(null));
    }

    // ------------------------------------------------------------------
    // Автосброс через планировщик (неявный путь)
    // ------------------------------------------------------------------

    @Test
    @DisplayName("внутренний планировщик гасит импульс сам (50 мс + запас)")
    void internalSchedulerAutoOff() throws Exception {
        model.respond("@WR02 1,50");
        assertTrue(model.isChannelOn(2));

        Thread.sleep(150);
        assertFalse(model.isChannelOn(2), "планировщик модели должен погасить канал");
    }
}
