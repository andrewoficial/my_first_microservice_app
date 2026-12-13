package org.example.protocols.devices.binder.camera.emulation;

import org.example.protocols.ethernet.binder.BinderCommandRegistry;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Characterization Modbus-обвязки сервера Binder (TCP): MBAP-обёртка
 * и RTU-хвост с CRC16-Modbus. Классика протокола: MBAP = txId(2) proto(2)=0
 * len(2) slave(1); RTU ADU = slave + PDU + CRC(lo, hi).
 */
class BinderServerServiceModbusTest {

    // ------------------------------------------------------------------
    // wrapMbap — Modbus TCP
    // ------------------------------------------------------------------

    @Test
    @DisplayName("wrapMbap: txId, протокол 0, длина = PDU + slave, slave-адрес")
    void wrapMbapLayout() {
        byte[] pdu = {0x03, 0x02, (byte) 0xC4, 0x0B}; // read holding, 2 regs, value
        byte[] adu = BinderServerService.wrapMbap(0x1234, 0x11, pdu);

        assertEquals(6 + pdu.length + 1, adu.length); // 6 MBAP + slave + PDU
        assertEquals(0x12, adu[0] & 0xFF);            // txId старший
        assertEquals(0x34, adu[1] & 0xFF);            // txId младший
        assertEquals(0x00, adu[2] & 0xFF);            // протокол = 0
        assertEquals(0x00, adu[3] & 0xFF);
        assertEquals(0x00, adu[4] & 0xFF);            // длина = 1 + PDU = 5
        assertEquals(pdu.length + 1, adu[5] & 0xFF);
        assertEquals(0x11, adu[6] & 0xFF);            // slave
        assertEquals(0x03, adu[7] & 0xFF);            // PDU[0] = function
    }

    // ------------------------------------------------------------------
    // appendCrcWithSlave — Modbus RTU
    // ------------------------------------------------------------------

    @Test
    @DisplayName("appendCrcWithSlave: slave + PDU + CRC(lo, hi) — классический пример RTU")
    void appendCrcClassicFrame() {
        // классический пример Modbus RTU: 01 03 00 00 00 01 → CRC 84 0A
        byte[] pdu = {0x03, 0x00, 0x00, 0x00, 0x01};
        byte[] adu = BinderServerService.appendCrcWithSlave(1, pdu);

        assertEquals(1 + pdu.length + 2, adu.length);
        assertEquals(0x01, adu[0] & 0xFF);                    // slave первым
        assertEquals(0x84, adu[adu.length - 2] & 0xFF);       // CRC младший байт
        assertEquals(0x0A, adu[adu.length - 1] & 0xFF);       // CRC старший байт
    }

    @Test
    @DisplayName("appendCrcWithSlave: CRC считается по slave + PDU")
    void appendCrcSelfConsistent() {
        byte[] pdu = {0x04, 0x00, 0x02};
        byte[] adu = BinderServerService.appendCrcWithSlave(5, pdu);

        // пересчитать CRC по телу (slave + PDU) — должно совпасть с хвостом
        byte[] body = new byte[1 + pdu.length];
        body[0] = 5;
        System.arraycopy(pdu, 0, body, 1, pdu.length);
        int crc = org.example.protocols.ethernet.binder.BinderCommandRegistry.crc16Modbus(body, body.length);

        assertEquals(crc & 0xFF, adu[adu.length - 2] & 0xFF);
        assertEquals((crc >>> 8) & 0xFF, adu[adu.length - 1] & 0xFF);
    }

    @Test
    @DisplayName("u16: big-endian пара байтов")
    void u16BigEndian() {
        byte[] d = {(byte) 0x12, (byte) 0x34};
        assertEquals(0x1234, BinderServerService.u16(d, 0));
        byte[] d2 = {0, 0, 0x00, (byte) 0xFF};
        assertEquals(0x00FF, BinderServerService.u16(d2, 2));
    }
}
