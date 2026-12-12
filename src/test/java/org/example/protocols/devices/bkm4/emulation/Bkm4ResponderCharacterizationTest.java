package org.example.protocols.devices.bkm4.emulation;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class Bkm4ResponderCharacterizationTest {

    @Test
    @DisplayName("невалидные команды -> @ERROR")
    void invalidCommandsReturnError() {
        Bkm4Responder r = new Bkm4Responder(new Bkm4Emulator());
        assertEquals("@ERROR", r.processCommand(null));
        assertEquals("@ERROR", r.processCommand(""));
        assertEquals("@ERROR", r.processCommand("   "));
        assertEquals("@ERROR", r.processCommand("A?"));
        assertEquals("@ERROR", r.processCommand("&X?"));
        assertEquals("@ERROR", r.processCommand("&A2"));
        assertEquals("@ERROR", r.processCommand("&V5"));
        assertEquals("@ERROR", r.processCommand("&S3001"));
        assertEquals("@ERROR", r.processCommand("&S12A"));
        assertEquals("@ERROR", r.processCommand("&F1"));
        assertEquals("@ERROR", r.processCommand("&G2"));
    }

    @Test
    @DisplayName("A? чтение/установка режима")
    void modeReadWrite() {
        Bkm4Emulator e = new Bkm4Emulator();
        Bkm4Responder r = new Bkm4Responder(e);
        assertEquals("@A0", r.processCommand("&A?"));
        assertEquals("@A1", r.processCommand("&A1"));
        assertEquals(1, e.getMode());
        assertEquals("@A1", r.processCommand("&A?"));
        assertEquals("@A0", r.processCommand("&A0"));
        assertEquals(0, e.getMode());
    }

    @Test
    @DisplayName("V? чтение/установка клапана 0..4")
    void valveReadWrite() {
        Bkm4Emulator e = new Bkm4Emulator();
        Bkm4Responder r = new Bkm4Responder(e);
        assertEquals("@V0", r.processCommand("&V?"));
        assertEquals("@V3", r.processCommand("&V3"));
        assertEquals(3, e.getValve());
        assertEquals("@V3", r.processCommand("&V?"));
    }

    @Test
    @DisplayName("S? чтение/установка уставки, ответ 4 цифры")
    void setpointReadWrite() {
        Bkm4Emulator e = new Bkm4Emulator();
        Bkm4Responder r = new Bkm4Responder(e);
        assertEquals("@S0000", r.processCommand("&S?"));
        assertEquals("@S1500", r.processCommand("&S1500"));
        assertEquals(1500.0, e.getSetpointMlMin(), 0.0001);
        assertEquals("@S1500", r.processCommand("&S?"));
        assertEquals("@S0050", r.processCommand("&S50"));
    }

    @Test
    @DisplayName("F? возвращает текущий расход 4 цифрами, запись запрещена")
    void flowReadOnly() {
        Bkm4Emulator e = new Bkm4Emulator();
        Bkm4Responder r = new Bkm4Responder(e);
        e.setSetpointMlMin(100);
        e.setValve(1);
        e.setGeneration(1);
        e.advance(100); // reach target
        String resp = r.processCommand("&F?");
        assertTrue(resp.matches("@F\\d{4}"));
        // characterize: responder formats rounded current flow from emulator
        int expected = (int) Math.round(Math.max(0, Math.min(Bkm4Emulator.MAX_SETPOINT, e.getCurrentFlowMlMin())));
        assertEquals(String.format("@F%04d", expected), resp);
        assertTrue(expected >= 95 && expected <= 105);
        assertEquals("@ERROR", r.processCommand("&F100"));
    }

    @Test
    @DisplayName("G? чтение/установка генерации")
    void generationReadWrite() {
        Bkm4Emulator e = new Bkm4Emulator();
        Bkm4Responder r = new Bkm4Responder(e);
        assertEquals("@G0", r.processCommand("&G?"));
        assertEquals("@G1", r.processCommand("&G1"));
        assertEquals(1, e.getGeneration());
        assertEquals("@G0", r.processCommand("&G0"));
    }
}
