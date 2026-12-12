package org.example.protocols.devices.bkm4.emulation;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class Bkm4EmulatorCharacterizationTest {

    @Test
    @DisplayName("клампинг/нормализация полей (фиксируем текущее поведение)")
    void clampsAndNormalizes() {
        Bkm4Emulator e = new Bkm4Emulator();

        // mode: только 1 -> 1, всё остальное -> 0
        e.setMode(1);
        assertEquals(1, e.getMode());
        e.setMode(99);
        assertEquals(0, e.getMode());
        e.setMode(-1);
        assertEquals(0, e.getMode());

        e.setValve(-5);
        assertEquals(0, e.getValve());
        e.setValve(99);
        assertEquals(4, e.getValve());

        e.setSetpointMlMin(-1);
        assertEquals(0, e.getSetpointMlMin(), 0.0001);
        e.setSetpointMlMin(99999);
        assertEquals(Bkm4Emulator.MAX_SETPOINT, e.getSetpointMlMin(), 0.0001);

        // generation: только 1 -> 1, всё остальное -> 0
        e.setGeneration(1);
        assertEquals(1, e.getGeneration());
        e.setGeneration(2);
        assertEquals(0, e.getGeneration());
        e.setGeneration(-1);
        assertEquals(0, e.getGeneration());
    }

    @Test
    @DisplayName("advance: расход выходит на уставку только при generation=1 и valve>0")
    void advanceToSetpointOnlyWhenEnabled() {
        Bkm4Emulator e = new Bkm4Emulator();
        e.setSetpointMlMin(100);
        e.setValve(1);
        e.setGeneration(0);
        e.advance(10);
        assertEquals(0, e.getCurrentFlowMlMin(), 0.5);

        e.setGeneration(1);
        e.advance(100);
        assertTrue(e.getCurrentFlowMlMin() > 90.0);
        assertTrue(e.getCurrentFlowMlMin() < 110.0);
    }

    @Test
    @DisplayName("advance: при выключении/закрытии клапана расход падает к 0")
    void fallsToZeroWhenDisabled() {
        Bkm4Emulator e = new Bkm4Emulator();
        e.setSetpointMlMin(200);
        e.setValve(2);
        e.setGeneration(1);
        e.advance(100);
        assertTrue(e.getCurrentFlowMlMin() > 150);

        e.setValve(0);
        e.advance(100);
        assertTrue(e.getCurrentFlowMlMin() < 10);
    }
}
