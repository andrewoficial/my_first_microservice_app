package org.example.protocols.devices.testa.emulation;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Characterization чистой термодинамической модели камеры Testa: без UDP, портов и GUI.
 */
class TestaEmulatorCharacterizationTest {

    @Test
    @DisplayName("advance: неположительный dt — no-op; работающая камера идёт к уставке")
    void advanceRunningTowardsSetpoint() {
        TestaEmulator emulator = new TestaEmulator();
        emulator.setRampRateDegPerMin(60);
        emulator.setSetpoint(40);

        emulator.advance(0);
        emulator.advance(-1);
        assertEquals(25.0, emulator.getActual(), 0.0001);

        emulator.advance(10);
        assertEquals(35.0, emulator.getActual(), 0.0001);
        emulator.advance(10);
        assertEquals(40.0, emulator.getActual(), 0.0001);
    }

    @Test
    @DisplayName("advance: остановленная камера медленно дрейфует к 25 °C, а не к уставке")
    void advanceStoppedDriftsToRoom() {
        TestaEmulator emulator = new TestaEmulator();
        emulator.setRampRateDegPerMin(60);
        emulator.setSetpoint(35);
        emulator.advance(10); // actual: 25 -> 35
        assertEquals(35.0, emulator.getActual(), 0.0001);
        emulator.setRunning(false);

        emulator.advance(60);

        assertEquals(34.8, emulator.getActual(), 0.0001);
        assertFalse(emulator.isRunning());
    }

    @Test
    @DisplayName("Влажность: NaN инициализируется уставкой, rateguard и clamp 0..100")
    void humidityBehaviour() {
        TestaEmulator emulator = new TestaEmulator();

        // Пока advance не вызван, NaN наружу превращается в уставку
        assertEquals(0.0, emulator.getHumidityCurrent(), 0.0001);
        emulator.setHumiditySetpoint(70);
        assertEquals(70.0, emulator.getHumidityCurrent(), 0.0001);

        emulator.setHumidityRateDegPerMin(0);
        assertEquals(2.0, emulator.getHumidityRateDegPerMin(), 0.0001);
        emulator.setHumidityRateDegPerMin(-5);
        assertEquals(2.0, emulator.getHumidityRateDegPerMin(), 0.0001);
        emulator.setHumidityRateDegPerMin(600);
        emulator.advance(1);
        assertEquals(70.0, emulator.getHumidityCurrent(), 0.0001);

        emulator.setHumiditySetpoint(500);
        assertEquals(100.0, emulator.getHumiditySet(), 0.0001);
        emulator.setHumiditySetpoint(Double.NaN);
        assertEquals(0.0, emulator.getHumiditySet(), 0.0001);
    }

    @Test
    @DisplayName("Сеттеры скорости и диапазона: неположительная скорость игнорируется, уставка клампится")
    void setterGuardsAndRange() {
        TestaEmulator emulator = new TestaEmulator();

        emulator.setRampRateDegPerMin(0);
        emulator.setRampRateDegPerMin(-1);
        assertEquals(5.0, emulator.getRampRateDegPerMin(), 0.0001);

        emulator.setRange(-10, 10);
        emulator.setSetpoint(100);
        assertEquals(10.0, emulator.getSetpoint(), 0.0001);
        emulator.setSetpoint(-100);
        assertEquals(-10.0, emulator.getSetpoint(), 0.0001);

        emulator.setRunning(true);
        assertTrue(emulator.isRunning());
    }

    @Test
    @DisplayName("Ручной кадр и raw-статус клонируются; setLight ставит/снимает бит 7 байта 21")
    void manualFrameAndLightBit() {
        TestaEmulator emulator = new TestaEmulator();

        assertFalse(emulator.isManualFrameEnabled());
        emulator.setManualFrameEnabled(true);
        assertTrue(emulator.isManualFrameEnabled());

        assertEquals(40, emulator.getManualFrame().length);
        byte[] frame = new byte[40];
        frame[0] = 0x42;
        emulator.setManualFrame(frame);
        frame[0] = (byte) 0x99;
        assertEquals(0x42, emulator.getManualFrame()[0]);
        byte[] copied = emulator.getManualFrame();
        copied[0] = 0x77;
        assertEquals(0x42, emulator.getManualFrame()[0]);
        emulator.setManualFrame(null);
        assertEquals(40, emulator.getManualFrame().length);

        assertEquals(0, emulator.getRawStatusBytes().length);
        emulator.setLight(true);
        assertEquals(32, emulator.getRawStatusBytes().length);
        assertEquals((byte) 0x80, emulator.getRawStatusBytes()[13]);

        byte[] raw = new byte[32];
        raw[3] = 0x55;
        emulator.setRawStatusBytes(raw);
        raw[3] = 0;
        emulator.setLight(true);
        assertTrue((emulator.getRawStatusBytes()[13] & 0x80) != 0);
        assertEquals(0x55, emulator.getRawStatusBytes()[3]);
        emulator.setLight(false);
        assertEquals(0, emulator.getRawStatusBytes()[13]);
        assertEquals(0x55, emulator.getRawStatusBytes()[3]);

        emulator.setRawStatusBytes(null);
        assertArrayEquals(new byte[0], emulator.getRawStatusBytes());
    }
}
