package org.example.protocols.dvk;

import org.example.device.ProtocolComPort;
import org.example.device.SomeDevice;
import org.example.protocols.BuiltInProtocolFactory;
import org.example.services.transport.serial.BaudRatesList;
import org.example.services.transport.serial.DataBitsList;
import org.example.services.transport.serial.ParityList;
import org.example.services.transport.serial.StopBitsList;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

class Dvk4rdProtocolTest {

    @Test
    @DisplayName("Sens_DVK_4RD: кнопка «типовые параметры» предлагает 57600 8N1")
    void suggestsTypicalComParameters() {
        SomeDevice created = BuiltInProtocolFactory.create("Sens_DVK_4RD", null, null);
        assertInstanceOf(DVK_4RD.class, created);
        DVK_4RD device = (DVK_4RD) created;

        assertInstanceOf(ProtocolComPort.class, device);
        assertEquals(BaudRatesList.B57600, device.getDefaultBaudRate());
        assertEquals(DataBitsList.B8, device.getDefaultDataBit());
        assertEquals(ParityList.P_NO, device.getDefaultParity());
        assertEquals(StopBitsList.S1, device.getDefaultStopBit());

        assertEquals(BaudRatesList.B57600, device.getComParameters().getBaudRate());
        assertEquals(DataBitsList.B8, device.getComParameters().getDataBits());
        assertEquals(ParityList.P_NO, device.getComParameters().getParity());
        assertEquals(StopBitsList.S1, device.getComParameters().getStopBits());
    }
}
