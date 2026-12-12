package org.example.protocols.devices.boto120.serial.emulation;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

import org.example.protocols.boto.BotoModbusUtil;
import org.example.protocols.devices.emulation.EmulatorCommandLog;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class Boto120EmulatorTest {

    private static byte[] readRequest(int slave, int func, int start, int quantity) {
        ByteBuffer buf = ByteBuffer.allocate(6);
        buf.put((byte) slave).put((byte) func).putShort((short) start).putShort((short) quantity);
        return BotoModbusUtil.appendCrc(buf.array());
    }

    private static byte[] writeSingleRequest(int slave, int reg, int value) {
        ByteBuffer buf = ByteBuffer.allocate(6);
        buf.put((byte) slave).put((byte) 0x06).putShort((short) reg).putShort((short) value);
        return BotoModbusUtil.appendCrc(buf.array());
    }

    @Test
    @DisplayName("read 0x03: отдаёт PV/уставку/питание по регистрам 12/100/105, остальные нули")
    void readHoldingReturnsMappedRegisters() {
        Boto120Emulator emu = new Boto120Emulator();
        emu.setPv(1605);
        emu.setSetpoint(2500);
        emu.setPower(1);
        emu.setLastAdvanceMs(1000); // deterministic; delta will be >5000 -> no movement

        byte[] response = emu.buildResponse(readRequest(1, 0x03, 12, 1), null, 7000);

        // slave=1, func=03, byteCount=2, value=1605, CRC(2)
        assertEquals(7, response.length);
        assertEquals(1, response[0] & 0xFF);
        assertEquals(0x03, response[1] & 0xFF);
        assertEquals(2, response[2] & 0xFF);
        assertEquals(1605, ((response[3] & 0xFF) << 8) | (response[4] & 0xFF));
        assertTrue(BotoModbusUtil.validateCrc(response));
    }

    @Test
    @DisplayName("read 0x04: работает как 0x03 и возвращает уставку/питание/нули в диапазоне")
    void readInputRegistersWorks() {
        Boto120Emulator emu = new Boto120Emulator();
        emu.setSetpoint(2345);
        emu.setPower(0);
        emu.setLastAdvanceMs(1000);

        byte[] response = emu.buildResponse(readRequest(2, 0x04, 99, 7), null, 7000); // 99..105

        assertTrue(BotoModbusUtil.validateCrc(response));
        assertEquals(2, response[0] & 0xFF);
        assertEquals(0x04, response[1] & 0xFF);
        assertEquals(14, response[2] & 0xFF);
        // reg 99 -> 0, reg 100 -> 2345, 101-104 -> 0, 105 -> 0
        int reg100 = ((response[3 + 2] & 0xFF) << 8) | (response[4 + 2] & 0xFF);
        int reg105 = ((response[3 + 12] & 0xFF) << 8) | (response[4 + 12] & 0xFF);
        int reg99 = ((response[3] & 0xFF) << 8) | (response[4] & 0xFF);
        assertEquals(0, reg99);
        assertEquals(2345, reg100);
        assertEquals(0, reg105);
    }

    @Test
    @DisplayName("write 0x06 reg 100: обновляет уставку, пишет в лог, возвращает эхо")
    void writeSetpointUpdatesStateAndEchoes() {
        Boto120Emulator emu = new Boto120Emulator();
        EmulatorCommandLog commandLog = new EmulatorCommandLog("t");
        List<String> ui = new ArrayList<>();
        byte[] req = writeSingleRequest(1, 100, 3000);

        byte[] response = emu.buildResponse(req, commandLog, ui::add, 1000);

        assertEquals(3000, emu.getSetpoint());
        assertArrayEquals(req, response);
        assertEquals(1, ui.size());
        assertTrue(ui.get(0).contains("уставка"));
        // commandLog stored command (smoke: log field is used without error)
    }

    @Test
    @DisplayName("write 0x06 reg 105: обновляет power, пишет старт/стоп")
    void writePowerUpdatesState() {
        Boto120Emulator emu = new Boto120Emulator();
        List<String> ui = new ArrayList<>();

        byte[] onResp = emu.buildResponse(writeSingleRequest(1, 105, 1), null, ui::add, 1000);
        assertEquals(1, emu.getPower());
        assertTrue(BotoModbusUtil.validateCrc(onResp) || onResp.length == 8); // echo request
        assertTrue(ui.get(ui.size() - 1).contains("ВКЛ"));

        emu.buildResponse(writeSingleRequest(1, 105, 0), null, ui::add, 1000);
        assertEquals(0, emu.getPower());
        assertTrue(ui.get(ui.size() - 1).contains("ВЫКЛ"));
    }

    @Test
    @DisplayName("неподдерживаемая функция: Modbus exception response")
    void unsupportedFunctionReturnsException() {
        Boto120Emulator emu = new Boto120Emulator();
        ByteBuffer buf = ByteBuffer.allocate(6);
        buf.put((byte) 1).put((byte) 0x01).putShort((short) 0).putShort((short) 1);
        byte[] req = BotoModbusUtil.appendCrc(buf.array());

        byte[] resp = emu.buildResponse(req, null, 1000);

        assertTrue(BotoModbusUtil.validateCrc(resp));
        assertEquals(1, resp[0] & 0xFF);
        assertEquals(0x81, resp[1] & 0xFF); // 0x01 | 0x80
        assertEquals(0x01, resp[2] & 0xFF);
    }

    @Test
    @DisplayName("advanceTick: при power=1 PV двигается к уставке")
    void advanceTickMovesTowardSetpointWhenOn() {
        Boto120Emulator emu = new Boto120Emulator();
        emu.setPv(1600);
        emu.setSetpoint(2500);
        emu.setPower(1);
        emu.setLastAdvanceMs(0);

        emu.advanceTick(1000); // 1 second -> +5

        assertEquals(1605, emu.getPv());
    }

    @Test
    @DisplayName("advanceTick: при power=0 PV двигается к комнатной (1600)")
    void advanceTickMovesTowardRoomWhenOff() {
        Boto120Emulator emu = new Boto120Emulator();
        emu.setPv(1700);
        emu.setSetpoint(2500);
        emu.setPower(0);
        emu.setLastAdvanceMs(0);

        emu.advanceTick(1000); // 1 second -> -3

        assertEquals(1697, emu.getPv());
    }

    @Test
    @DisplayName("advanceTick: нулевая/отрицательная/слишком большая дельта не двигает PV")
    void advanceTickIgnoresBadDelta() {
        Boto120Emulator emu = new Boto120Emulator();
        emu.setPv(1700);
        emu.setSetpoint(2500);
        emu.setPower(1);
        emu.setLastAdvanceMs(1000);

        emu.advanceTick(1000); // dt == 0
        assertEquals(1700, emu.getPv());

        emu.advanceTick(500); // negative
        assertEquals(1700, emu.getPv());

        emu.advanceTick(7001); // > 5000
        assertEquals(1700, emu.getPv());
    }
}
