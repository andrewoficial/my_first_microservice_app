package org.example.protocols;

import org.example.protocols.device.SomeDevice;
import org.example.protocols.arduino.ARD_CUR_LOOP_METER;
import org.example.protocols.arduino.ARD_FEE_BRD_METER;
import org.example.protocols.arduino.ARD_MIPEX_EMU;
import org.example.protocols.bkm4.BKM4_DEVICE;
import org.example.protocols.owon.OWON_SPE3051;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BuiltInProtocolFactoryTest {

    @Test
    @DisplayName("Arduino, OWON и БКМ-4 создаются через новый реестр без порта")
    void createsFirstBuiltInsWithoutPort() {
        assertInstanceOf(ARD_CUR_LOOP_METER.class,
                BuiltInProtocolFactory.create("ARD_CUR_LOOP_METER", null, null));
        assertInstanceOf(ARD_FEE_BRD_METER.class,
                BuiltInProtocolFactory.create("ARD_FEE_BRD_METER", null, null));
        assertInstanceOf(ARD_MIPEX_EMU.class,
                BuiltInProtocolFactory.create("ARD_MIPEX_EMU", null, null));
        assertInstanceOf(OWON_SPE3051.class,
                BuiltInProtocolFactory.create("OWON_SPE3051", null, null));
        assertInstanceOf(BKM4_DEVICE.class,
                BuiltInProtocolFactory.create("BKM4_DEVICE", null, null));
    }

    @Test
    @DisplayName("Реестр покрывает все протоколы: switch в MyUtilities больше не нужен")
    void registersEveryProtocol() {
        assertFalse(BuiltInProtocolFactory.entries().isEmpty());
        for (ProtocolEntry entry : BuiltInProtocolFactory.entries()) {
            assertTrue(BuiltInProtocolFactory.supports(entry.id()), entry.id());
            assertNotNull(BuiltInProtocolFactory.create(entry.id(), null, null), entry.id());
        }
    }

    @Test
    @DisplayName("Null-протокол не ломает реестр")
    void handlesNullProtocol() {
        SomeDevice device = BuiltInProtocolFactory.create(null, null, null);
        assertNull(device);
    }
}
