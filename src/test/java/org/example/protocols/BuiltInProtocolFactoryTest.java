package org.example.protocols;

import java.util.Set;
import org.example.device.ProtocolsList;
import org.example.device.SomeDevice;
import org.example.device.protArdCurrLoopMeter.ARD_CUR_LOOP_METER;
import org.example.device.protArdFeeBrdMeter.ARD_FEE_BRD_METER;
import org.example.device.protArdMipexEmu.ARD_MIPEX_EMU;
import org.example.device.protBkm4.BKM4_DEVICE;
import org.example.device.protOwonSpe3051.OWON_SPE3051;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BuiltInProtocolFactoryTest {

    @Test
    @DisplayName("Arduino, OWON и БКМ-4 создаются через новый реестр без порта")
    void createsFirstBuiltInsWithoutPort() {
        assertInstanceOf(ARD_CUR_LOOP_METER.class,
                BuiltInProtocolFactory.create(ProtocolsList.ARD_CUR_LOOP_METER, null, null));
        assertInstanceOf(ARD_FEE_BRD_METER.class,
                BuiltInProtocolFactory.create(ProtocolsList.ARD_FEE_BRD_METER, null, null));
        assertInstanceOf(ARD_MIPEX_EMU.class,
                BuiltInProtocolFactory.create(ProtocolsList.ARD_MIPEX_EMU, null, null));
        assertInstanceOf(OWON_SPE3051.class,
                BuiltInProtocolFactory.create(ProtocolsList.OWON_SPE3051, null, null));
        assertInstanceOf(BKM4_DEVICE.class,
                BuiltInProtocolFactory.create(ProtocolsList.BKM4_DEVICE, null, null));
    }

    @Test
    @DisplayName("Старые протоколы пока идут прежним путём")
    void leavesOtherProtocolsToLegacySwitch() {
        assertNull(BuiltInProtocolFactory.create(ProtocolsList.Sens_Cubic, null, null));
        assertTrue(BuiltInProtocolFactory.supports(ProtocolsList.OWON_SPE3051));
        assertEquals(Set.of(ProtocolsList.ARD_CUR_LOOP_METER,
                        ProtocolsList.ARD_FEE_BRD_METER,
                        ProtocolsList.ARD_MIPEX_EMU,
                        ProtocolsList.OWON_SPE3051,
                        ProtocolsList.BKM4_DEVICE),
                BuiltInProtocolFactory.supported());
    }

    @Test
    @DisplayName("Null-протокол не ломает реестр")
    void handlesNullProtocol() {
        SomeDevice device = BuiltInProtocolFactory.create(null, null, null);
        assertNull(device);
    }
}
