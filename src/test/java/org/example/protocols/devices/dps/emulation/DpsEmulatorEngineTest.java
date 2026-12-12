package org.example.protocols.devices.dps.emulation;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class DpsEmulatorEngineTest {

    private static byte[] frame(byte cmd, byte type, byte[] data) {
        int len = data == null ? 0 : data.length;
        byte[] f = new byte[4 + len + 1];
        f[0] = (byte) 0xF1;
        f[1] = cmd;
        f[2] = type;
        f[3] = (byte) len;
        if (len > 0) System.arraycopy(data, 0, f, 4, len);
        int sum = 0;
        for (int i = 2; i < 4 + len; i++) sum += f[i] & 0xFF;
        f[4 + len] = (byte) (sum % 256);
        return f;
    }

    private static float readFloatLE(byte[] data, int offset) {
        return ByteBuffer.wrap(data, offset, 4).order(ByteOrder.LITTLE_ENDIAN).getFloat();
    }

    @Test
    @DisplayName("GET C3: возвращает измеренные V/I/W как 3 float LE")
    void getC3ReturnsMeasuredPower() {
        DpsEmulatorEngine engine = new DpsEmulatorEngine();
        DpsEmulatorState state = new DpsEmulatorState();
        state.measVoltOut = 2.220f;
        state.measCurrentOut = 1.110f;
        state.measWattOut = 3.330f;

        DpsEmulatorEngine.HandleResult res = engine.handlePacket(frame((byte) 0xA1, (byte) 0xC3, new byte[0]), state);

        assertEquals(1, res.responses.size());
        byte[] resp = res.responses.get(0);
        assertEquals((byte) 0xF0, resp[0]);
        assertEquals((byte) 0xA1, resp[1]);
        assertEquals((byte) 0xC3, resp[2]);
        assertEquals(12, resp[3] & 0xFF);
        assertEquals(2.220f, readFloatLE(resp, 4), 0.0001f);
        assertEquals(1.110f, readFloatLE(resp, 8), 0.0001f);
        assertEquals(3.330f, readFloatLE(resp, 12), 0.0001f);
        assertEquals(DpsEmulatorEngine.calculateCs(java.util.Arrays.copyOf(resp, resp.length - 1)), resp[resp.length - 1]);
    }

    @Test
    @DisplayName("GET строки/статус/яркость/выход формируются из состояния")
    void getBasicFields() {
        DpsEmulatorEngine engine = new DpsEmulatorEngine();
        DpsEmulatorState state = new DpsEmulatorState();
        state.model = "DPS-150";
        state.hwVersion = "V1.0";
        state.swVersion = "V1.1";
        state.status = 1;
        state.brightness = 7;
        state.powerOutputOpen = true;

        byte[] model = engine.handlePacket(frame((byte) 0xA1, (byte) 0xDE, new byte[0]), state).responses.get(0);
        assertEquals("DPS-150", new String(model, 4, model[3] & 0xFF));
        byte[] hw = engine.handlePacket(frame((byte) 0xA1, (byte) 0xDF, new byte[0]), state).responses.get(0);
        assertEquals("V1.0", new String(hw, 4, hw[3] & 0xFF));
        byte[] sw = engine.handlePacket(frame((byte) 0xA1, (byte) 0xE0, new byte[0]), state).responses.get(0);
        assertEquals("V1.1", new String(sw, 4, sw[3] & 0xFF));
        byte[] status = engine.handlePacket(frame((byte) 0xA1, (byte) 0xE1, new byte[0]), state).responses.get(0);
        assertEquals(1, status[4]);
        byte[] brightness = engine.handlePacket(frame((byte) 0xA1, (byte) 0xD6, new byte[0]), state).responses.get(0);
        assertEquals(7, brightness[4] & 0xFF);
        byte[] out = engine.handlePacket(frame((byte) 0xA1, (byte) 0xDB, new byte[0]), state).responses.get(0);
        assertEquals(1, out[4]);
    }

    @Test
    @DisplayName("SET B1: voltage/current/brightness/power обновляют состояние через мутации")
    void setCommandsMutateState() {
        DpsEmulatorEngine engine = new DpsEmulatorEngine();
        DpsEmulatorState state = new DpsEmulatorState();

        DpsEmulatorEngine.HandleResult r1 = engine.handlePacket(frame((byte) 0xB1, (byte) 0xC1, DpsEmulatorEngine.floatToBytes(3.5f)), state);
        assertTrue(r1.responses.isEmpty());
        r1.mutations.forEach(m -> m.apply(state));
        assertEquals(3.5f, state.voltageSet, 0.0001f);

        DpsEmulatorEngine.HandleResult r2 = engine.handlePacket(frame((byte) 0xB1, (byte) 0xC2, DpsEmulatorEngine.floatToBytes(1.25f)), state);
        r2.mutations.forEach(m -> m.apply(state));
        assertEquals(1.25f, state.currentSet, 0.0001f);

        DpsEmulatorEngine.HandleResult r3 = engine.handlePacket(frame((byte) 0xB1, (byte) 0xD6, new byte[]{11}), state);
        r3.mutations.forEach(m -> m.apply(state));
        assertEquals(11, state.brightness);

        DpsEmulatorEngine.HandleResult r4 = engine.handlePacket(frame((byte) 0xB1, (byte) 0xDB, new byte[]{1}), state);
        r4.mutations.forEach(m -> m.apply(state));
        assertTrue(state.powerOutputOpen);
    }

    @Test
    @DisplayName("SPECIAL C1 00: wakeUp мутация")
    void wakeUpCommandMutatesState() {
        DpsEmulatorEngine engine = new DpsEmulatorEngine();
        DpsEmulatorState state = new DpsEmulatorState();
        DpsEmulatorEngine.HandleResult r = engine.handlePacket(frame((byte) 0xC1, (byte) 0x00, new byte[]{1}), state);
        assertTrue(r.responses.isEmpty());
        r.mutations.forEach(m -> m.apply(state));
        assertTrue(state.wakeUp);
    }

    @Test
    @DisplayName("parseFrames: игнорирует мусор до F1 и берёт валидный кадр")
    void parseFramesSkipsGarbage() {
        DpsEmulatorEngine engine = new DpsEmulatorEngine();
        byte[] good = frame((byte) 0xA1, (byte) 0xE1, new byte[0]);
        byte[] packet = new byte[2 + good.length];
        packet[0] = 0x01; packet[1] = 0x02;
        System.arraycopy(good, 0, packet, 2, good.length);

        java.util.List<DpsEmulatorEngine.Frame> frames = engine.parseFrames(packet);
        assertEquals(1, frames.size());
        assertEquals((byte) 0xA1, frames.get(0).cmd);
        assertEquals((byte) 0xE1, frames.get(0).type);
    }
}
