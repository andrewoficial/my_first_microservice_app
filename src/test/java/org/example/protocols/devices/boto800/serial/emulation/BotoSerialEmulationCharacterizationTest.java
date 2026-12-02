package org.example.protocols.devices.boto800.serial.emulation;

import org.example.protocols.boto.BotoModbusUtil;
import org.example.protocols.devices.emulation.EmulatorCommandLog;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Characterization чистой модели BOTO и её Modbus-ответчика: только кадры через
 * {@code processRequest(byte[])}, без COM-порта и настоящего лог-файла
 * ({@link EmulatorCommandLog} создаётся выключенным).
 */
class BotoSerialEmulationCharacterizationTest {

    private BotoEmulator emulator;
    private BotoModbusResponder responder;

    @BeforeEach
    void setUp() {
        emulator = new BotoEmulator();
        responder = new BotoModbusResponder(emulator, 1, 10, 11, 13, 10);
    }

    @Test
    @DisplayName("BotoEmulator: клампы уставок, флаги ошибок, время работы и часы")
    void emulatorSettersAndClocks() {
        assertEquals(2.0, emulator.getRampRateCPerSec(), 0.0001);
        emulator.setRampRateCPerSec(-5);
        assertEquals(0.1, emulator.getRampRateCPerSec(), 0.0001);
        emulator.setSetpointC(1000);
        assertEquals(400.0, emulator.getSetpointC(), 0.0001);
        emulator.setSetpointC(-10);
        assertEquals(0.0, emulator.getSetpointC(), 0.0001);
        emulator.setCurrentHumidity(500);
        assertEquals(100.0, emulator.getCurrentHumidity(), 0.0001);
        emulator.setHumiditySetpoint(-5);
        assertEquals(0.0, emulator.getHumiditySetpoint(), 0.0001);

        emulator.setErrorFlag(3, true);
        assertTrue(emulator.isErrorFlag(3));
        assertEquals(8, emulator.getErrorFlags());
        emulator.setErrorFlag(3, false);
        assertFalse(emulator.isErrorFlag(3));
        emulator.setErrorFlags(0x1_0001);
        assertEquals(1, emulator.getErrorFlags());

        emulator.setOn(true);
        assertTrue(emulator.isLightOn());
        emulator.setHumidityEnabled(false);
        emulator.setLightOn(false);
        assertFalse(emulator.isHumidityEnabled());
        assertFalse(emulator.isLightOn());

        emulator.setTempMaxLimitC(1000);
        assertEquals(400.0, emulator.getTempMaxLimitC(), 0.0001);
        emulator.setTempMaxLimitC(-10);
        assertEquals(0.0, emulator.getTempMaxLimitC(), 0.0001);
        emulator.setHumiMaxLimitPct(200);
        assertEquals(100.0, emulator.getHumiMaxLimitPct(), 0.0001);
        emulator.setTimeSetRaw(70000);
        assertEquals(0xFFFF, emulator.getTimeSetRaw());
        emulator.setTempRatePerMin(-1);
        assertEquals(0.0, emulator.getTempRatePerMin(), 0.0001);
        emulator.setHumiRatePerMin(-1);
        assertEquals(0.0, emulator.getHumiRatePerMin(), 0.0001);

        emulator.advance(10);
        assertTrue(emulator.getRunTimeMs() >= 500);
        assertEquals(0, emulator.getRunHours());
        assertEquals(0, emulator.getRunMinutes());
        assertTrue(emulator.getRunSeconds() >= 0);
        emulator.resetRunTime();
        assertEquals(0, emulator.getRunTimeMs());

        emulator.setSysTime(2025, 8, 8, 22, 30, 45);
        assertArrayEquals(new int[]{2025, 8, 8, 22, 30, 45}, emulator.getSysTime());
        emulator.setReserveTime(2024, 1, 2, 3, 4, 5);
        assertArrayEquals(new int[]{2024, 1, 2, 3, 4, 5}, emulator.getReserveTime());
        LocalDateTime before = LocalDateTime.now();
        emulator.setSysTimeNow();
        emulator.setReserveTimeNow();
        emulator.addSysTimeHours(2);
        emulator.addReserveTimeHours(-2);
        assertTrue(emulator.getSysTime()[0] >= before.getYear());
        assertTrue(emulator.getReserveTime()[0] >= 2020);
    }

    @Test
    @DisplayName("BotoEmulator: выключенная камера дрейфует к комнате, dt обрезается до 0.5")
    void emulatorOffDrift() {
        emulator.setCurrentTempC(30);
        emulator.setCurrentHumidity(60);

        emulator.advance(100);

        assertEquals(29.9983333, emulator.getCurrentTempC(), 0.0001);
        assertEquals(59.9983333, emulator.getCurrentHumidity(), 0.0001);
    }

    @Test
    @DisplayName("BotoEmulator: программа/remaining time/лимиты — все сеттеры и клампы")
    void emulatorProgramFields() {
        emulator.setProgramNumber(-1);
        assertEquals(0, emulator.getProgramNumber());
        emulator.setSegTotal(0);
        assertEquals(1, emulator.getSegTotal());
        emulator.setSegCurrent(-1);
        assertEquals(0, emulator.getSegCurrent());
        emulator.setCycleCurrent(-1);
        assertEquals(0, emulator.getCycleCurrent());
        emulator.setCycleTotal(0);
        assertEquals(1, emulator.getCycleTotal());

        emulator.setRmnTime(-1, 99, 99);
        assertArrayEquals(new int[]{0, 59, 59}, emulator.getRmnTime());
        emulator.setProgWaitTempC(-5);
        assertEquals(0.0, emulator.getProgWaitTempC(), 0.0001);
        emulator.setProgWaitHumPct(500);
        assertEquals(100.0, emulator.getProgWaitHumPct(), 0.0001);
        emulator.setTempMinLimitC(-1000);
        assertEquals(-200.0, emulator.getTempMinLimitC(), 0.0001);
        emulator.setTempMinLimitC(1000);
        assertEquals(400.0, emulator.getTempMinLimitC(), 0.0001);
        emulator.setHumiMinLimitPct(-5);
        assertEquals(0.0, emulator.getHumiMinLimitPct(), 0.0001);
        emulator.setHumiMinLimitPct(500);
        assertEquals(100.0, emulator.getHumiMinLimitPct(), 0.0001);
    }

    @Test
    @DisplayName("Ответчик: короткий кадр, битая CRC, чужой slave и неизвестная функция")
    void responderGuards() {
        assertNull(responder.processRequest(null));
        assertNull(responder.processRequest(new byte[]{1, 3, 0, 0, 0, 1}));

        byte[] badCrc = BotoModbusUtil.buildReadHoldingRequest(1, 10, 1);
        badCrc[badCrc.length - 1] ^= 0x01;
        assertNull(responder.processRequest(badCrc));

        assertNull(responder.processRequest(BotoModbusUtil.buildReadHoldingRequest(2, 10, 1)));

        byte[] unknown = BotoModbusUtil.appendCrc(new byte[]{1, 0x04, 0, 1, 0, 1});
        // Неизвестная функция → код исключения 0x01 (в отличие от 0x03 у неверных данных)
        assertException(unknown, 0x04, 0x01);
    }

    @Test
    @DisplayName("Ответчик: количество 0/126 и кривой 0x10 дают exception 0x03")
    void responderExceptions() {
        assertException(BotoModbusUtil.buildReadHoldingRequest(1, 10, 0), 0x03, 0x03);
        assertException(BotoModbusUtil.buildReadHoldingRequest(1, 10, 126), 0x03, 0x03);

        assertException(BotoModbusUtil.appendCrc(new byte[]{1, 0x10}), 0x10, 0x03);
        assertException(BotoModbusUtil.appendCrc(new byte[]{1, 0x10, 0, 10, 0, 0, 0}), 0x10, 0x03);
        assertException(BotoModbusUtil.appendCrc(
                new byte[]{1, 0x10, 0, 10, 0, 2, 2, 0, 5, 0, 0}), 0x10, 0x03);
    }

    @Test
    @DisplayName("Ручные регистры перекрывают авто-чтение; mapping отдаёт адрес; лог не пишет файл")
    void manualRegistersAndMapping() {
        assertFalse(responder.isAddressMapping());
        responder.setAddressMapping(true);
        assertTrue(responder.isAddressMapping());
        responder.setCommandLog(new EmulatorCommandLog("char-test")); // выключен, файл не создаётся

        responder.setManualRegister(999, 1234);
        assertEquals(Map.of(999, 1234), responder.manualRegisters());
        assertEquals(1234, readReg(999));

        responder.removeManualRegister(999);
        assertEquals(999, readReg(999)); // addressMapping
        responder.clearManualRegisters();
        assertTrue(responder.manualRegisters().isEmpty());

        responder.setAddressMapping(false);
        assertEquals(0, readReg(999));
    }

    @Test
    @DisplayName("readRegister: часы, программа, remaining time, лимиты, флаги и константы")
    void readRegisterExtendedBranches() {
        emulator.setErrorFlags(0x81);
        emulator.setHumidityEnabled(true);
        emulator.setLightOn(true);

        int[] values = readBlock(10, 103); // 10..112
        assertEquals(200, values[0]);                 // R10: 20.0 °C × 10
        assertEquals(250, values[1]);                 // R11: уставка 25 × 10
        assertEquals(values[1], values[2]);           // R12: зеркало
        assertEquals(500, values[5]);                 // R15: влага 50 × 10
        assertEquals(values[5], values[6]);           // R16: зеркало
        assertEquals(1, values[20]);                  // R30 = 1
        assertEquals(0x0029, values[25]);             // R35
        assertEquals(0x01FD, values[28]);             // R38
        assertEquals(0x1206, values[29]);             // R39
        assertEquals(0x0E00, values[30]);             // R40
        assertEquals(3, values[31]);                  // R41
        assertEquals(0xE800, values[32]);             // R42
        assertEquals(500, values[51]);                // R61: влага × 10 (дубль R15)
        assertEquals(1, values[52]);                  // R62: programNumber
        assertEquals(1, values[60]);                  // R70: segTotal
        assertEquals(1, values[61]);                  // R71: segCurrent
        assertEquals(1, values[62]);                  // R72: cycleCurrent
        assertEquals(1, values[63]);                  // R73: cycleTotal
        assertEquals(0, values[64]);                  // R74
        assertEquals(0, values[65]);                  // R75
        assertEquals(0, values[66]);                  // R76
        assertEquals(0, values[101]);                 // R111: progWaitTemp
        assertEquals(0, values[102]);                 // R112: progWaitHum

        int[] sys = emulator.getSysTime();
        int[] sysFromRegs = readBlock(92, 6);
        assertArrayEquals(sys, sysFromRegs);
        int[] reserve = emulator.getReserveTime();
        assertArrayEquals(reserve, readBlock(151, 6));

        assertEquals(1, readReg(18));
        assertEquals(1, readReg(19));
        assertEquals(0x81, readReg(20));
        assertEquals(0, readReg(101));
        assertEquals(5, readReg(102));   // tempRatePerMin 0.5 × 10
        assertEquals(5, readReg(103));   // humiRatePerMin 0.5 × 10
    }

    @Test
    @DisplayName("writeSingle: все известные регистры применяются, ответ — echo")
    void writeSingleBranches() {
        writeReg(11, 375);   // уставка температуры
        assertEquals(37.5, emulator.getSetpointC(), 0.0001);
        writeReg(12, 625);   // уставка влажности
        assertEquals(62.5, emulator.getHumiditySetpoint(), 0.0001);
        writeReg(13, 1);     // вкл/выкл
        assertTrue(emulator.isOn());
        writeReg(18, 1);
        assertTrue(emulator.isHumidityEnabled());
        writeReg(19, 1);
        assertTrue(emulator.isLightOn());
        writeReg(10, 215);
        assertEquals(21.5, emulator.getCurrentTempC(), 0.0001);
        writeReg(39, 800);
        assertEquals(80.0, emulator.getTempMaxLimitC(), 0.0001);
        writeReg(38, 65500); // sign-extend short: 65500 -> -36 -> -3.6
        assertEquals(-3.6, emulator.getTempMinLimitC(), 0.0001);
        writeReg(41, 900);
        assertEquals(90.0, emulator.getHumiMaxLimitPct(), 0.0001);
        writeReg(40, 200);
        assertEquals(20.0, emulator.getHumiMinLimitPct(), 0.0001);
        writeReg(101, 1234);
        assertEquals(1234, emulator.getTimeSetRaw());
        writeReg(102, 17);
        assertEquals(1.7, emulator.getTempRatePerMin(), 0.0001);
        writeReg(103, 9);
        assertEquals(0.9, emulator.getHumiRatePerMin(), 0.0001);
        writeReg(62, 7);
        assertEquals(7, emulator.getProgramNumber());
        writeReg(70, 8);
        assertEquals(8, emulator.getSegTotal());
        writeReg(71, 2);
        assertEquals(2, emulator.getSegCurrent());
        writeReg(72, 3);
        assertEquals(3, emulator.getCycleCurrent());
        writeReg(73, 4);
        assertEquals(4, emulator.getCycleTotal());
        writeReg(74, 1);
        writeReg(75, 2);
        writeReg(76, 3);
        assertArrayEquals(new int[]{1, 2, 3}, emulator.getRmnTime());
        writeReg(111, 250);
        assertEquals(25.0, emulator.getProgWaitTempC(), 0.0001);
        writeReg(112, 700);
        assertEquals(70.0, emulator.getProgWaitHumPct(), 0.0001);
    }

    @Test
    @DisplayName("writeMultiple: известные регистры применяются по очереди, ответ — echo")
    void writeMultipleAppliesAll() {
        byte[] request = BotoModbusUtil.buildWriteMultipleRequest(1, 11, new int[]{300, 400});
        byte[] response = responder.processRequest(request);

        assertNotNull(response);
        assertEquals(1, response[0] & 0xFF);
        assertEquals(0x10, response[1] & 0xFF);
        assertEquals(11, ((response[2] & 0xFF) << 8) | (response[3] & 0xFF));
        assertEquals(2, ((response[4] & 0xFF) << 8) | (response[5] & 0xFF));
        assertTrue(BotoModbusUtil.validateCrc(response));
        assertEquals(30.0, emulator.getSetpointC(), 0.0001);
        assertEquals(40.0, emulator.getHumiditySetpoint(), 0.0001);
    }

    private void assertException(byte[] request, int function, int code) {
        byte[] response = responder.processRequest(request);
        assertNotNull(response);
        assertEquals(1, response[0] & 0xFF);
        assertEquals((function | 0x80), response[1] & 0xFF);
        assertEquals(code, response[2] & 0xFF);
        assertTrue(BotoModbusUtil.validateCrc(response));
    }

    private int readReg(int reg) {
        return readBlock(reg, 1)[0];
    }

    private int[] readBlock(int startReg, int quantity) {
        byte[] request = BotoModbusUtil.buildReadHoldingRequest(1, startReg, quantity);
        byte[] response = responder.processRequest(request);
        assertNotNull(response);
        int[] values = BotoModbusUtil.parseReadResponse(response);
        assertNotNull(values);
        assertEquals(quantity, values.length);
        return values;
    }

    private void writeReg(int reg, int value) {
        byte[] request = BotoModbusUtil.buildWriteSingleRequest(1, reg, value);
        byte[] response = responder.processRequest(request);
        assertNotNull(response);
        assertEquals(0x06, response[1] & 0xFF);
        assertEquals(reg, ((response[2] & 0xFF) << 8) | (response[3] & 0xFF));
        assertEquals(value, ((response[4] & 0xFF) << 8) | (response[5] & 0xFF));
    }
}
