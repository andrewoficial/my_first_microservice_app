package org.example.protocols;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.example.protocols.device.DeviceCommandRegistry;
import org.example.protocols.command.SingleCommand;
import org.example.protocols.arduino.ArdCurrLoopMeterCommandRegistry;
import org.example.protocols.arduino.ArdFeeBrdMeterCommandRegistry;
import org.example.protocols.arduino.ArdMipexEmuCommandRegistry;
import org.example.protocols.bkm4.Bkm4CommandRegistry;
import org.example.protocols.dvk.Dvk4rdCommandRegistry;
import org.example.protocols.mgu.usbadcten.MguUsbAdc10CommandRegistry;
import org.example.protocols.mgu.usbadcten.MskMguUsbAdc10;
import org.example.protocols.mipex.Mipex2CommandRegistry;
import org.example.protocols.owon.OwonSpe3051CommandRegistry;
import org.example.plugins.api.ChannelSpec;
import org.example.plugins.api.CommandSpec;
import org.example.plugins.api.DeviceCatalog;
import org.example.services.utilites.MyUtilities;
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
            "Sens_DVK_4RD", new Dvk4rdCommandRegistry(),
            "Sens_Mipex2", new Mipex2CommandRegistry(),
            "Sens_Mipex4", new Mipex2CommandRegistry(),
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
    @DisplayName("OWON: реальные ответы COM89 (2026-12-07) раскладываются в каналы")
    void decodeOwonRealFrames() {
        DeviceCatalog owon = BuiltInCatalogFactory.catalog("OWON_SPE3051");
        assertNotNull(owon);

        assertEquals(0.0, owon.codec().decode("MEAS:VOLT?",
                "0.000\r\n".getBytes(StandardCharsets.US_ASCII)).get("meas_volt"));
        assertEquals(0.0, owon.codec().decode("MEAS:CURR?",
                "0.000\r\n".getBytes(StandardCharsets.US_ASCII)).get("meas_curr"));
        assertEquals(0.0, owon.codec().decode("MEAS:POW?",
                "0.000\r\n".getBytes(StandardCharsets.US_ASCII)).get("meas_pow"));
        assertEquals(0.0, owon.codec().decode("OUTPut?",
                "OFF\r\n".getBytes(StandardCharsets.US_ASCII)).get("output"));
        assertEquals(1.0, owon.codec().decode("OUTPut?",
                "ON\r\n".getBytes(StandardCharsets.US_ASCII)).get("output"));
        assertEquals(5.06, owon.codec().decode("VOLT?",
                "5.060\r\n".getBytes(StandardCharsets.US_ASCII)).get("volt_set"));
        assertEquals(1.05, owon.codec().decode("CURR?",
                "1.050\r\n".getBytes(StandardCharsets.US_ASCII)).get("curr_set"));
        assertEquals(6.6, owon.codec().decode("VOLT:LIM?",
                "6.600\r\n".getBytes(StandardCharsets.US_ASCII)).get("volt_limit"));
        assertEquals(1.7, owon.codec().decode("CURR:LIM?",
                "1.700\r\n".getBytes(StandardCharsets.US_ASCII)).get("curr_limit"));
    }

    @Test
    @DisplayName("Каждый встроенный протокол имеет каталог нового контракта")
    void everyBuiltInProtocolHasCatalog() {
        for (ProtocolEntry entry : BuiltInProtocolFactory.entries()) {
            DeviceCatalog catalog = BuiltInCatalogFactory.catalog(entry.id());
            assertNotNull(catalog, entry.id());
            assertFalse(catalog.commands().isEmpty(), entry.id() + ": нет команд");
            assertFalse(catalog.channels().isEmpty(), entry.id() + ": нет каналов");
            assertTrue(catalog.usesCatalogDecode(), entry.id() + ": decode не включён");
        }
        assertEquals(BuiltInProtocolFactory.entries().size(), BuiltInCatalogFactory.supported().size());
    }

    @Test
    @DisplayName("ARD_FEE_BRD_METER: F и CONC? с реального COM90 раскладываются в каналы")
    void decodeFeeBoardRealFrames() {
        DeviceCatalog fee = BuiltInCatalogFactory.catalog("ARD_FEE_BRD_METER");
        assertNotNull(fee);

        String hex = "0E 30 32 35 33 39 09 30 37 36 33 30 09 30 30 30 32 33 09 "
                + "30 30 31 31 31 09 30 30 30 31 38 09 30 30 30 32 34 09 "
                + "30 30 30 36 30 09 30 30 30 30 31 09 30 30 30 30 31 09 "
                + "30 30 30 31 30 09 30 38 35 30 30 30 31 30 09 02 09 0D";
        Map<String, Object> f = fee.codec().decode("F",
                HexFormat.of().parseHex(hex.replace(" ", "")));
        assertEquals(11, f.size());
        assertEquals(25.39, f.get("f_term"));
        assertEquals(763.0, f.get("f_pres"));
        assertEquals(23.0, f.get("f_hydm"));
        assertEquals(8500010.0, f.get("f_serial"));

        Map<String, Object> conc = fee.codec().decode("CONC?",
                "FEE:0\tCUR:0\tTER:0\tHUD:0\tPRS:0\t\n\r"
                        .getBytes(StandardCharsets.US_ASCII));
        assertEquals(6, conc.size());
        assertEquals(0.0, conc.get("conc_fee"));
        assertEquals(0.0, conc.get("conc_pwr"));
    }

    @Test
    @DisplayName("ARD_MIPEX_EMU: F/@/SRAL?/TERM? с реального COM91 раскладываются в каналы")
    void decodeMipexEmuRealFrames() {
        DeviceCatalog mipexEmu = BuiltInCatalogFactory.catalog("ARD_MIPEX_EMU");
        assertNotNull(mipexEmu);

        // Реальный кадр F с COM91 (2026-12-08 22:22:13, эмулятор sens-emu SW 2.03,
        // серийник 08500016, после TERM 2500): Term=02500 → полином Mipex II = -10.009 °C.
        String fHex = "0E 30 32 35 30 30 09 30 31 37 35 34 09 30 31 38 37 30 09 "
                + "30 31 38 35 34 09 30 31 38 33 31 09 30 31 38 31 31 09 30 31 37 39 33 09 "
                + "30 30 30 30 35 09 30 30 30 30 35 09 30 30 30 30 30 09 30 38 35 30 30 30 31 36 09 "
                + "0B 09 0D";
        Map<String, Object> f = mipexEmu.codec().decode("F",
                HexFormat.of().parseHex(fHex.replace(" ", "")));
        assertEquals(11, f.size());
        assertEquals(-10.009, (Double) f.get("m_term"), 1e-6);
        assertEquals(1754.0, f.get("m_st"));
        assertEquals(1870.0, f.get("m_us"));
        assertEquals(1854.0, f.get("m_uref"));
        assertEquals(1831.0, f.get("m_stz0"));
        assertEquals(1811.0, f.get("m_stz"));
        assertEquals(1793.0, f.get("m_stzkt"));
        assertEquals(5.0, f.get("m_c0"));
        assertEquals(5.0, f.get("m_c1"));
        assertEquals(0.0, f.get("m_status"));
        assertEquals(8500016.0, f.get("m_serial"));

        // @ — бинарная концентрация C1: два байта BE + CR (00 05 → 5)
        assertEquals(5.0, mipexEmu.codec().decode("@",
                new byte[]{0x00, 0x05, 0x0D}).get("value"));

        // SRAL? — серийный номер "00627074" (ведущие нули)
        assertEquals(627074.0, mipexEmu.codec().decode("SRAL?",
                "00627074\r".getBytes(StandardCharsets.US_ASCII)).get("value"));

        // TERM? — ответ "2500" идёт в unit (parseOkOrText), значение 0.0 — как в SumLog: «0,0  2500»
        assertEquals(0.0, mipexEmu.codec().decode("TERM?",
                "2500\r\n".getBytes(StandardCharsets.US_ASCII)).get("value"));

        // F? — именованный режим "MIPEX\tII" → код 2 (текст в unit)
        Map<String, Object> fmod = mipexEmu.codec().decode("F?",
                "MIPEX\tII\n\r".getBytes(StandardCharsets.US_ASCII));
        assertEquals(2.0, fmod.get("value"));
    }

    @Test
    @DisplayName("BKM-4, OWON, FEE, Mipex2/4 и DVK переведены на новый разбор")
    void catalogDecodeFlags() {
        DeviceCatalog bkm4 = BuiltInCatalogFactory.catalog("BKM4_DEVICE");
        assertNotNull(bkm4);
        assertTrue(bkm4.usesCatalogDecode());

        DeviceCatalog owon = BuiltInCatalogFactory.catalog("OWON_SPE3051");
        assertNotNull(owon);
        assertTrue(owon.usesCatalogDecode());

        DeviceCatalog fee = BuiltInCatalogFactory.catalog("ARD_FEE_BRD_METER");
        assertNotNull(fee);
        assertTrue(fee.usesCatalogDecode());

        DeviceCatalog mipex = BuiltInCatalogFactory.catalog("Sens_Mipex2");
        assertNotNull(mipex);
        assertTrue(mipex.usesCatalogDecode());

        // MIPEX-4 — тот же проводной протокол, каталог общий
        DeviceCatalog mipex4 = BuiltInCatalogFactory.catalog("Sens_Mipex4");
        assertNotNull(mipex4);
        assertTrue(mipex4.usesCatalogDecode());

        DeviceCatalog dvk = BuiltInCatalogFactory.catalog("Sens_DVK_4RD");
        assertNotNull(dvk);
        assertTrue(dvk.usesCatalogDecode());
    }

    @Test
    @DisplayName("Sens_DVK_4RD: F раскладывается в dvk_* каналы (кадр 22:12:51)")
    void decodeDvk4rdF() {
        DeviceCatalog dvk = BuiltInCatalogFactory.catalog("Sens_DVK_4RD");
        assertNotNull(dvk);

        // Реальная строка SumLog: 24.81 9971 10253 11013 9983 9983 9983 43 44 10 100395
        byte[] frame = dvkFFrame("03595", "09971", "10253", "11013", "09983", "09983",
                "09983", "00043", "00044", "00010", "00100395");

        Map<String, Object> decoded = dvk.codec().decode("F", frame);

        assertEquals(11, decoded.size());
        assertEquals(24.810085, (Double) decoded.get("dvk_term"), 1e-9);
        assertEquals(9971.0, decoded.get("dvk_st"));
        assertEquals(10253.0, decoded.get("dvk_us"));
        assertEquals(11013.0, decoded.get("dvk_uref"));
        assertEquals(9983.0, decoded.get("dvk_stz0"));
        assertEquals(9983.0, decoded.get("dvk_stz"));
        assertEquals(9983.0, decoded.get("dvk_stzkt"));
        assertEquals(43.0, decoded.get("dvk_c0"));
        assertEquals(44.0, decoded.get("dvk_c1"));
        assertEquals(10.0, decoded.get("dvk_status"));
        assertEquals(100395.0, decoded.get("dvk_serial"));
    }

    @Test
    @DisplayName("Sens_DVK_4RD: FULU/FULS раскладываются без сдвига каналов")
    void decodeDvk4rdFuluFuls() {
        DeviceCatalog dvk = BuiltInCatalogFactory.catalog("Sens_DVK_4RD");
        assertNotNull(dvk);

        StringBuilder fulu = new StringBuilder();
        for (int i = 1; i <= 14; i++) {
            fulu.append(String.format("%05d", i * 100)).append('\t');
        }
        fulu.append("1234567\t\r");
        Map<String, Object> fuluValues = dvk.codec().decode("FULU",
                fulu.toString().getBytes(StandardCharsets.US_ASCII));
        assertEquals(15, fuluValues.size());
        assertEquals(100.0, fuluValues.get("dvk_fulu_1"));
        assertEquals(1400.0, fuluValues.get("dvk_fulu_14"));
        assertEquals(1234567.0, fuluValues.get("dvk_fulu_serial"));

        StringBuilder fuls = new StringBuilder();
        for (int i = 1; i <= 17; i++) {
            fuls.append(String.format("%03d", i)).append('\t');
        }
        fuls.append("1234567").append("\t000\r");
        Map<String, Object> fulsValues = dvk.codec().decode("FULS",
                fuls.toString().getBytes(StandardCharsets.US_ASCII));
        assertEquals(18, fulsValues.size());
        assertEquals(1.0, fulsValues.get("dvk_fuls_1"));
        assertEquals(17.0, fulsValues.get("dvk_fuls_17"));
        assertEquals(1234567.0, fulsValues.get("dvk_fuls_serial"));
    }

    /**
     * Кадр F: [0]='0', [1..5] температура, далее девять 5-значных полей через '\t',
     * [61..68] серийник, [69] '\t', [70] CRC (XOR байтов 1..69), [71] хвост.
     */
    private static byte[] dvkFFrame(String term, String st, String us, String uref,
                                    String stz0, String stz, String stzkt,
                                    String c0, String c1, String status, String sn) {
        StringBuilder sb = new StringBuilder();
        sb.append('0').append(term);
        sb.append('\t').append(st);
        sb.append('\t').append(us);
        sb.append('\t').append(uref);
        sb.append('\t').append(stz0);
        sb.append('\t').append(stz);
        sb.append('\t').append(stzkt);
        sb.append('\t').append(c0);
        sb.append('\t').append(c1);
        sb.append('\t').append(status);
        sb.append('\t').append(sn);
        sb.append('\t');
        byte[] out = Arrays.copyOf(sb.toString().getBytes(StandardCharsets.US_ASCII), 72);
        out[70] = MyUtilities.calculateCRCforF(out);
        return out;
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
