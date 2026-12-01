package org.example.protocols;

import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.example.device.DeviceCommandRegistry;
import org.example.device.ProtocolsList;
import org.example.device.command.SingleCommand;
import org.example.device.protArdCurrLoopMeter.ArdCurrLoopMeterCommandRegistry;
import org.example.device.protArdFeeBrdMeter.ArdFeeBrdMeterCommandRegistry;
import org.example.device.protArdMipexEmu.ArdMipexEmuCommandRegistry;
import org.example.device.protBkm4.Bkm4CommandRegistry;
import org.example.device.protOwonSpe3051.OwonSpe3051CommandRegistry;
import org.example.plugins.api.ChannelSpec;
import org.example.plugins.api.CommandSpec;
import org.example.plugins.api.DeviceCatalog;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BuiltInCatalogFactoryTest {

    private static final Map<ProtocolsList, DeviceCommandRegistry> REGISTRIES = Map.of(
            ProtocolsList.ARD_CUR_LOOP_METER, new ArdCurrLoopMeterCommandRegistry(),
            ProtocolsList.ARD_FEE_BRD_METER, new ArdFeeBrdMeterCommandRegistry(),
            ProtocolsList.ARD_MIPEX_EMU, new ArdMipexEmuCommandRegistry(),
            ProtocolsList.OWON_SPE3051, new OwonSpe3051CommandRegistry(),
            ProtocolsList.BKM4_DEVICE, new Bkm4CommandRegistry()
    );

    @Test
    @DisplayName("Все пять каталогов отдают id, команды и уникальные каналы")
    void catalogsExposeMetadata() {
        for (ProtocolsList protocol : REGISTRIES.keySet()) {
            DeviceCatalog catalog = BuiltInCatalogFactory.catalog(protocol);
            assertNotNull(catalog, protocol.name());
            assertEquals(protocol.getValue(), catalog.id());
            assertFalse(catalog.commands().isEmpty(), protocol.name());
            assertFalse(catalog.channels().isEmpty(), protocol.name());

            Set<String> channelIds = new HashSet<>();
            for (ChannelSpec channel : catalog.channels()) {
                assertTrue(channelIds.add(channel.id()), "дубль канала " + channel.id());
            }
            Set<String> commandIds = new HashSet<>();
            for (CommandSpec command : catalog.commands()) {
                assertTrue(commandIds.add(command.id()), "дубль команды " + command.id());
            }
        }
    }

    @Test
    @DisplayName("encode без аргументов совпадает с legacy builder для всех команд")
    void encodeMatchesLegacyWithoutArguments() {
        for (Map.Entry<ProtocolsList, DeviceCommandRegistry> entry : REGISTRIES.entrySet()) {
            DeviceCatalog catalog = BuiltInCatalogFactory.catalog(entry.getKey());
            assertNotNull(catalog);
            for (CommandSpec command : catalog.commands()) {
                SingleCommand legacy = entry.getValue().getCommandList().getCommand(command.id());
                assertNotNull(legacy, command.id());
                assertArrayEquals(legacy.build(Map.of()),
                        catalog.codec().encode(command.id(), List.of()),
                        entry.getKey() + "/" + command.id());
            }
        }
    }

    @Test
    @DisplayName("encode с аргументом не теряет тип для BKM-4, Arduino и OWON")
    void encodeArguments() {
        DeviceCatalog bkm4 = BuiltInCatalogFactory.catalog(ProtocolsList.BKM4_DEVICE);
        assertNotNull(bkm4);
        assertArrayEquals(
                REGISTRIES.get(ProtocolsList.BKM4_DEVICE).getCommandList()
                        .getCommand("S").build(Map.of("value", 1500)),
                bkm4.codec().encode("S", List.of("1500")));

        DeviceCatalog fee = BuiltInCatalogFactory.catalog(ProtocolsList.ARD_FEE_BRD_METER);
        assertNotNull(fee);
        assertArrayEquals(
                REGISTRIES.get(ProtocolsList.ARD_FEE_BRD_METER).getCommandList()
                        .getCommand("SLAS").build(Map.of("value", 10)),
                fee.codec().encode("SLAS", List.of("10")));

        DeviceCatalog owon = BuiltInCatalogFactory.catalog(ProtocolsList.OWON_SPE3051);
        assertNotNull(owon);
        assertArrayEquals(
                REGISTRIES.get(ProtocolsList.OWON_SPE3051).getCommandList()
                        .getCommand("VOLT").build(Map.of("value", 5.5)),
                owon.codec().encode("VOLT", List.of("5,5")));
    }

    @Test
    @DisplayName("decode раскладывает ответы в именованные каналы")
    void decodeMapsValues() {
        DeviceCatalog bkm4 = BuiltInCatalogFactory.catalog(ProtocolsList.BKM4_DEVICE);
        assertNotNull(bkm4);
        assertEquals(1.0, bkm4.codec().decode("A",
                "@A1\r".getBytes(StandardCharsets.US_ASCII)).get("mode"));
        assertEquals(1500.0, bkm4.codec().decode("F",
                "@F1500\r".getBytes(StandardCharsets.US_ASCII)).get("flow_actual"));

        DeviceCatalog owon = BuiltInCatalogFactory.catalog(ProtocolsList.OWON_SPE3051);
        assertNotNull(owon);
        assertEquals(12.34, owon.codec().decode("MEAS:VOLT?",
                "12.340\r\n".getBytes(StandardCharsets.US_ASCII)).get("meas_volt"));
        assertEquals("OWON", owon.codec().decode("*IDN?",
                "OWON,SPE3051,123,FV:1.0\r\n".getBytes(StandardCharsets.US_ASCII)).get("idn"));

        DeviceCatalog fee = BuiltInCatalogFactory.catalog(ProtocolsList.ARD_FEE_BRD_METER);
        assertNotNull(fee);
        assertEquals(12345.0, fee.codec().decode("SRAL?",
                "12345\r".getBytes(StandardCharsets.US_ASCII)).get("serial"));
    }
}
