package org.example.protocols;

import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.example.device.DeviceCommandRegistry;
import org.example.protocols.command.SingleCommand;
import org.example.protocols.arduino.ArdCurrLoopMeterCommandRegistry;
import org.example.protocols.arduino.ArdFeeBrdMeterCommandRegistry;
import org.example.protocols.arduino.ArdMipexEmuCommandRegistry;
import org.example.protocols.bkm4.Bkm4CommandRegistry;
import org.example.protocols.mgu.usbadcten.MguUsbAdc10CommandRegistry;
import org.example.protocols.mgu.usbadcten.MskMguUsbAdc10;
import org.example.protocols.mipex.Mipex2CommandRegistry;
import org.example.protocols.owon.OwonSpe3051CommandRegistry;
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

    private static final Map<String, DeviceCommandRegistry> REGISTRIES = Map.of(
            "ARD_CUR_LOOP_METER", new ArdCurrLoopMeterCommandRegistry(),
            "ARD_FEE_BRD_METER", new ArdFeeBrdMeterCommandRegistry(),
            "ARD_MIPEX_EMU", new ArdMipexEmuCommandRegistry(),
            "OWON_SPE3051", new OwonSpe3051CommandRegistry(),
            "BKM4_DEVICE", new Bkm4CommandRegistry(),
            "Sens_Mipex2", new Mipex2CommandRegistry(),
            "MSK_MGU_UsbAdc10", new MguUsbAdc10CommandRegistry()
    );

    @Test
    @DisplayName("Все каталоги отдают id, команды и уникальные каналы")
    void catalogsExposeMetadata() {
        for (String protocol : REGISTRIES.keySet()) {
            DeviceCatalog catalog = BuiltInCatalogFactory.catalog(protocol);
            assertNotNull(catalog, protocol);
            assertEquals(protocol, catalog.id());
            assertFalse(catalog.commands().isEmpty(), protocol);
            assertFalse(catalog.channels().isEmpty(), protocol);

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
        for (Map.Entry<String, DeviceCommandRegistry> entry : REGISTRIES.entrySet()) {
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
        DeviceCatalog bkm4 = BuiltInCatalogFactory.catalog("BKM4_DEVICE");
        assertNotNull(bkm4);
        assertArrayEquals(
                REGISTRIES.get("BKM4_DEVICE").getCommandList()
                        .getCommand("S").build(Map.of("value", 1500)),
                bkm4.codec().encode("S", List.of("1500")));

        DeviceCatalog fee = BuiltInCatalogFactory.catalog("ARD_FEE_BRD_METER");
        assertNotNull(fee);
        assertArrayEquals(
                REGISTRIES.get("ARD_FEE_BRD_METER").getCommandList()
                        .getCommand("SLAS").build(Map.of("value", 10)),
                fee.codec().encode("SLAS", List.of("10")));

        DeviceCatalog owon = BuiltInCatalogFactory.catalog("OWON_SPE3051");
        assertNotNull(owon);
        assertArrayEquals(
                REGISTRIES.get("OWON_SPE3051").getCommandList()
                        .getCommand("VOLT").build(Map.of("value", 5.5)),
                owon.codec().encode("VOLT", List.of("5,5")));
    }

    @Test
    @DisplayName("decode раскладывает ответы в именованные каналы")
    void decodeMapsValues() {
        DeviceCatalog bkm4 = BuiltInCatalogFactory.catalog("BKM4_DEVICE");
        assertNotNull(bkm4);
        assertEquals(1.0, bkm4.codec().decode("A",
                "@A1\r".getBytes(StandardCharsets.US_ASCII)).get("mode"));
        assertEquals(1500.0, bkm4.codec().decode("F",
                "@F1500\r".getBytes(StandardCharsets.US_ASCII)).get("flow_actual"));
        // Реальный БКМ-4 (проверен на COM85 2026-12-05) дополняет значение
        // пробелами, а не нулями: @S  500 / @F   61. Парсер обязан понимать оба.
        assertEquals(500.0, bkm4.codec().decode("S",
                "@S  500\r".getBytes(StandardCharsets.US_ASCII)).get("flow_set"));
        assertEquals(61.0, bkm4.codec().decode("F",
                "@F   61\r".getBytes(StandardCharsets.US_ASCII)).get("flow_actual"));

        DeviceCatalog owon = BuiltInCatalogFactory.catalog("OWON_SPE3051");
        assertNotNull(owon);
        assertEquals(12.34, owon.codec().decode("MEAS:VOLT?",
                "12.340\r\n".getBytes(StandardCharsets.US_ASCII)).get("meas_volt"));
        assertEquals("OWON", owon.codec().decode("*IDN?",
                "OWON,SPE3051,123,FV:1.0\r\n".getBytes(StandardCharsets.US_ASCII)).get("idn"));

        DeviceCatalog fee = BuiltInCatalogFactory.catalog("ARD_FEE_BRD_METER");
        assertNotNull(fee);
        assertEquals(12345.0, fee.codec().decode("SRAL?",
                "12345\r".getBytes(StandardCharsets.US_ASCII)).get("serial"));
    }

    @Test
    @DisplayName("MSK_MGU: gcon раскладывается в mgu_gcon_* с проверкой CRC")
    void decodeMguGconChannels() {
        DeviceCatalog mgu = BuiltInCatalogFactory.catalog("MSK_MGU_UsbAdc10");
        assertNotNull(mgu);

        byte[] data = new byte[20];
        for (int i = 0; i < 10; i++) {
            data[i * 2] = (byte) (i + 1); // little-endian uint16
            data[i * 2 + 1] = 0;
        }
        byte[] frame = new byte[26];
        System.arraycopy("gcon".getBytes(StandardCharsets.US_ASCII), 0, frame, 0, 4);
        System.arraycopy(data, 0, frame, 4, 20);
        short crc = new MskMguUsbAdc10().calculateCrc16(data);
        frame[24] = (byte) (crc & 0xFF);
        frame[25] = (byte) ((crc >> 8) & 0xFF);

        Map<String, Object> decoded = mgu.codec().decode("gcon", frame);
        assertEquals(10, decoded.size());
        assertEquals(0.1, (Double) decoded.get("mgu_gcon_1"), 1e-9);
        assertEquals(1.0, (Double) decoded.get("mgu_gcon_10"), 1e-9);
    }
}
