package org.example.protocols;

import org.example.plugins.api.DeviceCatalog;
import org.example.protocols.mipex.Mipex2CommandRegistry;
import org.example.services.pooling.answers.AnswerValues;
import org.example.utilites.MyUtilities;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("Каталоги новых встроенных протоколов: реальные/характеризационные кадры")
class BuiltInCatalogExtraProtocolsTest {

    @Test
    @DisplayName("IGM10 ASCII: F/TERM?, IGM10/11/12 Modbus getConc")
    void igmFamily() {
        DeviceCatalog ascii = BuiltInCatalogFactory.catalog("IGM10ASCII");
        assertNotNull(ascii);
        Map<String, Object> f = ascii.codec().decode("F", igm10F());
        assertEquals(11, f.size());
        assertEquals(" °C", ascii.channels().stream()
                .filter(c -> c.id().equals("igm10a_temp")).findFirst().orElseThrow().unit());
        Map<String, Object> term = ascii.codec().decode("TERM?",
                "2750\r\n".getBytes(StandardCharsets.US_ASCII));
        assertEquals(27.5, term.get("igm10a_term"));

        byte[] concFrame = HexFormat.of().parseHex("01030201F4B853");
        DeviceCatalog igm10 = BuiltInCatalogFactory.catalog("IGM10MODBUS");
        assertNotNull(igm10);
        assertTrue(igm10.commands().stream().anyMatch(c -> c.id().equals("getConc")));
        Map<String, Object> igm10Conc = igm10.codec().decode("getConc", concFrame);
        assertEquals(50.0, igm10Conc.get("igm10_conc"));
        assertEquals(0.0, igm10Conc.get("igm10_status"));

        DeviceCatalog igm11 = BuiltInCatalogFactory.catalog("IGM11MODBUS");
        Map<String, Object> igm11Conc = igm11.codec().decode("getConc", concFrame);
        assertEquals(50.0, igm11Conc.get("igm11_conc"));

        DeviceCatalog igm12 = BuiltInCatalogFactory.catalog("IGM12MODBUS");
        Map<String, Object> igm12Conc = igm12.codec().decode("getConc", concFrame);
        assertEquals(50.0, igm12Conc.get("igm12_conc"));
    }

    @Test
    @DisplayName("TT5166: getData раскладывается в 6 каналов")
    void tt5166GetData() {
        DeviceCatalog catalog = BuiltInCatalogFactory.catalog("TT5166");
        assertNotNull(catalog);
        byte[] frame = HexFormat.of().parseHex("01030C0BDE029403E801F4025802BCCD29");
        Map<String, Object> data = catalog.codec().decode("getData", frame);
        assertEquals(6, data.size());
        assertEquals(30.38, data.get("tt5166_temp_pv"));
        assertEquals("Температура PV (°C)", catalog.channels().stream()
                .filter(c -> c.id().equals("tt5166_temp_pv")).findFirst().orElseThrow().unit());
    }

    @Test
    @DisplayName("BOTO/QDL: Modbus-ответы раскладываются в каналы")
    void botoQdl() {
        DeviceCatalog boto = BuiltInCatalogFactory.catalog("BOTO800_DEVICE");
        Map<String, Object> temp = boto.codec().decode("readTemp",
                HexFormat.of().parseHex("0103020083F9E5"));
        assertEquals(13.1, temp.get("boto_temp_pv"));

        DeviceCatalog qdl = BuiltInCatalogFactory.catalog("QDL80A");
        Map<String, Object> measurement = qdl.codec().decode("readMeasurement",
                HexFormat.of().parseHex("010302013BF807"));
        assertEquals(315.0, measurement.get("qdl_measurement"));
    }

    @Test
    @DisplayName("EDWARDS: gauge-ответ раскладывается в 5 каналов")
    void edwardsGauge() {
        DeviceCatalog catalog = BuiltInCatalogFactory.catalog("EDWARDS_D397_00_000");
        Map<String, Object> gauge = catalog.codec().decode("?V00913",
                "#01:01=V913 5.0691e+01;59;11;0;0\r".getBytes(StandardCharsets.US_ASCII));
        assertEquals(5, gauge.size());
        assertEquals(50.691, (Double) gauge.get("eds_gauge_913_value"), 1e-9);
        assertTrue(catalog.usesCatalogDecode());
    }

    @Test
    @DisplayName("DPS150 / Erstevak / ECT_TC290: базовые кадры")
    void dpsErstevakEct() {
        DeviceCatalog dps = BuiltInCatalogFactory.catalog("DPS150");
        Map<String, Object> vin = dps.codec().decode("getVin",
                HexFormat.of().parseHex("F0A1C004000048414D"));
        assertEquals(12.5, (Double) vin.get("dps_vin"), 1e-6);

        DeviceCatalog erstevak = BuiltInCatalogFactory.catalog("ERSTEVAK_MTP4D");
        Map<String, Object> pressure = erstevak.codec().decode("M^",
                "001M960022Q\r".getBytes(StandardCharsets.US_ASCII));
        assertEquals(960.02, (Double) pressure.get("er_pressure"), 1e-9);

        DeviceCatalog ect = BuiltInCatalogFactory.catalog("ECT_TC290");
        String broadcast = "0.000000,0.000000,21.736603,0.000000,0.000000,"
                + "0.000000,0.000000,0.000000,0.000000,0.000000";
        Map<String, Object> values = ect.codec().decode("CRDG?",
                broadcast.getBytes(StandardCharsets.US_ASCII));
        assertEquals(10, values.size());
        assertEquals(21.736603, (Double) values.get("ect_crdg_3"), 1e-9);
    }

    @Test
    @DisplayName("BeLead / Cubic: getSimpleData и getConc")
    void beLeadCubic() {
        DeviceCatalog beLead = BuiltInCatalogFactory.catalog("Sens_Belead");
        Map<String, Object> simple = beLead.codec().decode("getSimpleData", beLeadSimpleFrame());
        assertEquals(4, simple.size());
        assertEquals(10.0, (Double) simple.get("bl_simple_conc"), 1e-6);

        DeviceCatalog cubic = BuiltInCatalogFactory.catalog("Sens_Cubic");
        Map<String, Object> conc = cubic.codec().decode("getConc",
                HexFormat.of().parseHex("160501015E0000E4"));
        assertEquals(350.0, conc.get("cub_conc"));
    }

    @Test
    @DisplayName("SimpleHex / Demo / ESP / SPB: каталожные ответы")
    void simpleHexDemoEspSpb() {
        DeviceCatalog hex = BuiltInCatalogFactory.catalog("SIMPLE_HEX");
        Map<String, Object> raw = hex.codec().decode("sendHex",
                new byte[]{0x00, 0x11, 0x22, (byte) 0xFF});
        assertEquals("00 11 22 FF", raw.get("sh_hex"));

        DeviceCatalog demo = BuiltInCatalogFactory.catalog("DEMO_PROTOCOL");
        assertTrue(demo.codec().decode("AM_I_DEMO", "anything".getBytes(StandardCharsets.US_ASCII))
                .isEmpty());

        DeviceCatalog esp = BuiltInCatalogFactory.catalog("ESP_KANTSER_BLE_EMU");
        Map<String, Object> status = esp.codec().decode("BLST?",
                ("BLE Status:\n  Connected: YES\n  Advertising: YES\n  Scanning: NO")
                        .getBytes(StandardCharsets.US_ASCII));
        assertEquals(1.0, status.get("esp_connected"));

        DeviceCatalog spb = BuiltInCatalogFactory.catalog("SPB_STU_MCPS");
        Map<String, Object> ack = spb.codec().decode("setOutput",
                "@WR01 1 OK".getBytes(StandardCharsets.US_ASCII));
        assertEquals(1.0, ack.get("mcps_write_ok"));
    }

    @Test
    @DisplayName("Dynament: getConc (полный live-кадр, статус текстом) и getVersion (короткий кадр)")
    void dynamentFrames() {
        DeviceCatalog dynament = BuiltInCatalogFactory.catalog("Sens_Dynament");
        assertNotNull(dynament);

        // Полный кадр: 10 1A 14 payload(20) 10 1F CS(2)
        byte[] payload = new byte[20];
        payload[0] = 1;
        payload[1] = 2;                                  // version "1.2"
        payload[2] = 0;
        payload[3] = 0x40;                               // статус 0x0040 -> Detector Low
        putFloat(payload, 4, 12.5f);                     // концентрация
        putFloat(payload, 8, 24.5f);                     // температура
        payload[12] = 0x34;
        payload[13] = 0x12;                              // detector 0x1234
        payload[14] = 0x78;
        payload[15] = 0x56;                              // reference 0x5678
        putFloat(payload, 16, 0.25f);                    // absorbance
        Map<String, Object> conc = dynament.codec().decode("getConc", dleFrame(payload));
        assertEquals(7, conc.size());
        assertEquals(1.2, conc.get("dyn_version"));
        assertEquals("Detector Low", conc.get("dyn_status")); // текстовый канал
        assertEquals(12.5, conc.get("dyn_conc"));
        assertEquals(24.5, conc.get("dyn_temp"));
        assertEquals(4660.0, conc.get("dyn_detector_signal"));
        assertEquals(22136.0, conc.get("dyn_reference_signal"));
        assertEquals(0.25, conc.get("dyn_absorbance"));

        // Короткий кадр: 10 1A 08 vL vH sL sH gas(4) 10 1F CS(2)
        byte[] shortPayload = new byte[8];
        shortPayload[0] = 1;
        shortPayload[1] = 2;
        shortPayload[2] = 0x04;
        shortPayload[3] = 0x00;
        putFloat(shortPayload, 4, 2.5f);
        Map<String, Object> version = dynament.codec().decode("getVersion", dleFrame(shortPayload));
        assertEquals(3, version.size());
        assertEquals((double) ((2 << 8) | 1), version.get("dyn_short_version"));
        assertEquals(4.0, version.get("dyn_short_status"));
        assertEquals(2.5, version.get("dyn_short_gas"));
    }

    @Test
    @DisplayName("Dynament: реальные кадры COM9 (2026-12-07 23:06, без газа) раскладываются в каналы")
    void dynamentRealFrames() {
        DeviceCatalog dynament = BuiltInCatalogFactory.catalog("Sens_Dynament");
        assertNotNull(dynament);

        // getVersion: ответ 10 1A 08 01 00 00 00 CD CC CC 3D 10 1F 03 04.
        // Прошивка 1.0, флагов нет, в холостом воздухе датчик показывает 0.1 ppm.
        Map<String, Object> version = dynament.codec().decode("getVersion", HexFormat.of().parseHex(
                "101A0801000000CDCCCC3D101F0304"));
        assertEquals(3, version.size());
        assertEquals(1.0, version.get("dyn_short_version"));
        assertEquals(0.0, version.get("dyn_short_status"));
        assertEquals(0.1, (double) version.get("dyn_short_gas"), 1e-6);

        // getConc: полный кадр 39 байт, dataLen=0x20 (первые 20 байт payload —
        // документированные поля, ещё 12 байт [20..31] датчик добавляет сам).
        // Концентрация 0.1 ppm (без газа), 29.5 °C, detector 2275, reference 998.
        Map<String, Object> conc = dynament.codec().decode("getConc", HexFormat.of().parseHex(
                "101A2001000000CDCCCC3D0000EC41E308E6030036DD3BA51C00002D02110BB904A308101F09DF"));
        assertEquals(7, conc.size());
        assertEquals(1.0, conc.get("dyn_version"));
        assertEquals("No active flags", conc.get("dyn_status"));
        assertEquals(0.1, (double) conc.get("dyn_conc"), 1e-6);
        assertEquals(29.5, conc.get("dyn_temp"));
        assertEquals(2275.0, conc.get("dyn_detector_signal"));
        assertEquals(998.0, conc.get("dyn_reference_signal"));
        assertEquals(0.006750822067260742, conc.get("dyn_absorbance"));

        // setZero: датчик дважды отвечает ACK 10 16 (на WR и на DAT-кадр).
        Map<String, Object> ack = dynament.codec().decode("setZero", HexFormat.of().parseHex("1016"));
        assertEquals("Успех", ack.get("dyn_ack"));

        // После setZero концентрация обнулилась (кадр 23:06:52): 0.0 ppm,
        // absorbance упал с 0.0067 до 1.19E-4 — калибровка нуля применилась.
        Map<String, Object> afterZero = dynament.codec().decode("getConc", HexFormat.of().parseHex(
                "101A2001000000000000000000F441E308E6030060F9386327000045022E0BB804960810 1F0778"
                        .replace(" ", "")));
        assertEquals(0.0, afterZero.get("dyn_conc"));
        assertEquals(1.189112663269043E-4, afterZero.get("dyn_absorbance"));
    }

    @Test
    @DisplayName("Dynament: DLE-стаффинг в данных getConc распаковывается (реальные кадры COM9 23:19)")
    void dynamentStuffedFrames() {
        DeviceCatalog dynament = BuiltInCatalogFactory.catalog("Sens_Dynament");
        assertNotNull(dynament);

        // 23:19:26.893: 0x10 в "дополнительных" байтах (payload[21..22] = 10 10).
        // Экранированный байт попадает за документированными полями — они верны,
        // но без распаковки хвост payload сдвинут.
        // Кадр из лога содержал лишний 0x00 в области conc (в копии было 10 нулей
        // подряд вместо 9); без него длина сходится: 40 байт на линии / 39 после
        // распаковки, payload ровно 32.
        Map<String, Object> tailStuffed = dynament.codec().decode("getConc", HexFormat.of().parseHex(
                "101A2001000000000000000000F041E108E603008D2B3BED101000004E02360BAB049208101F0757"));
        assertEquals(0.0, tailStuffed.get("dyn_conc"));
        assertEquals(30.0, tailStuffed.get("dyn_temp"));
        assertEquals(2273.0, tailStuffed.get("dyn_detector_signal"));
        assertEquals(998.0, tailStuffed.get("dyn_reference_signal"));
        assertEquals(0.00261765718460083, tailStuffed.get("dyn_absorbance"));

        // 23:19:55.129: 0x10 в самих данных absorbance (payload[17..18] = 10 10).
        // Без распаковки absorbance читался как 2.78E27 (см. SumLog), после
        // распаковки — -0.0036173, в ряду с соседними кадрами (-0.0036).
        // Как и в предыдущем кадре, в копии был лишний 0x00 подряд.
        Map<String, Object> midStuffed = dynament.codec().decode("getConc", HexFormat.of().parseHex(
                "101A2001000000000000000000F841E108E5030010106DBB0F1C00002F020E0BC604AE08101F06C1"));
        assertEquals(1.0, midStuffed.get("dyn_version"));
        assertEquals("No active flags", midStuffed.get("dyn_status"));
        assertEquals(0.0, midStuffed.get("dyn_conc"));
        assertEquals(31.0, midStuffed.get("dyn_temp"));
        assertEquals(2273.0, midStuffed.get("dyn_detector_signal"));
        assertEquals(997.0, midStuffed.get("dyn_reference_signal"));
        assertEquals(-0.003617287, (double) midStuffed.get("dyn_absorbance"), 1e-9);
    }

    @Test
    @DisplayName("Sens_Mipex2: кадр F раскладывается в каналы, юниты каталога совпадают с legacy")
    void mipex2FrameF() {
        DeviceCatalog mipex = BuiltInCatalogFactory.catalog("Sens_Mipex2");
        assertNotNull(mipex);

        // Раскладка как в checkStructureForF/parseFResponse: поля по 5 цифр,
        // табуляции в {6,12,...,60,69}, серийник [61..68], CRC [70] (XOR [1..69]).
        byte[] frame = new byte[72];
        frame[0] = '0';
        System.arraycopy("03596".getBytes(StandardCharsets.US_ASCII), 0, frame, 1, 5);
        String[] fields = {"09971", "10253", "11013", "09983", "09983",
                "09983", "00043", "00044", "00010"};
        int pos = 6;
        for (String field : fields) {
            frame[pos] = '\t';
            System.arraycopy(field.getBytes(StandardCharsets.US_ASCII), 0, frame, pos + 1, 5);
            pos += 6;
        }
        frame[60] = '\t';
        System.arraycopy("00100395".getBytes(StandardCharsets.US_ASCII), 0, frame, 61, 8);
        frame[69] = '\t';
        frame[70] = MyUtilities.calculateCRCforF(frame);

        Map<String, Object> decoded = mipex.codec().decode("F", frame);
        assertEquals(11, decoded.size());
        assertEquals(-55.29782432, (double) decoded.get("mx_term"), 1e-8);
        assertEquals(9971.0, decoded.get("mx_st"));
        assertEquals(10253.0, decoded.get("mx_us"));
        assertEquals(11013.0, decoded.get("mx_uref"));
        assertEquals(9983.0, decoded.get("mx_stz0"));
        assertEquals(9983.0, decoded.get("mx_stz"));
        assertEquals(9983.0, decoded.get("mx_stzkt"));
        assertEquals(43.0, decoded.get("mx_c0"));
        assertEquals(44.0, decoded.get("mx_c1"));
        assertEquals(10.0, decoded.get("mx_status"));
        assertEquals(100395.0, decoded.get("mx_serial"));

        // Условие включения NEW-пути: метка канала каталога == юнит legacy-парсера.
        AnswerValues legacy = new Mipex2CommandRegistry().getCommandList()
                .getCommand("F").parse(frame);
        assertNotNull(legacy);
        assertEquals(11, legacy.getCounter());
        String[] mapped = {"mx_term", "mx_st", "mx_us", "mx_uref", "mx_stz0",
                "mx_stz", "mx_stzkt", "mx_c0", "mx_c1", "mx_status", "mx_serial"};
        for (int i = 0; i < mapped.length; i++) {
            final String id = mapped[i];
            String channelUnit = mipex.channels().stream()
                    .filter(c -> c.id().equals(id)).findFirst().orElseThrow().unit();
            assertEquals(legacy.getUnits()[i], channelUnit, "канал " + id);
        }

        // ZERO2: ответ «OK» -> 1.0 в канале mx_zero2 (паритет с legacy «Result»).
        Map<String, Object> zero = mipex.codec().decode("ZERO2",
                "ZERO2 OK".getBytes(StandardCharsets.US_ASCII));
        assertEquals(1.0, zero.get("mx_zero2"));
    }

    @Test
    @DisplayName("Sens_Mipex2: реальные ответы сенсора COM9 (2026-12-07 23:44-23:47)")
    void mipex2RealSession() {
        DeviceCatalog mipex = BuiltInCatalogFactory.catalog("Sens_Mipex2");
        assertNotNull(mipex);

        // 23:44:14 SREV? -> 'MIPEX-2_25.6' (прошивка 25.6)
        Map<String, Object> srev = mipex.codec().decode("SREV?",
                "MIPEX-2_25.6\r".getBytes(StandardCharsets.US_ASCII));
        assertEquals("MIPEX-2_25.6", srev.get("mx_srev"));

        // 23:44:26 SRAL? -> серийный номер 00799369
        assertEquals(799369.0, mipex.codec().decode("SRAL?",
                "00799369\r".getBytes(StandardCharsets.US_ASCII)).get("mx_sral"));

        // 23:45:27 ID? сенсора #1 -> 4 поля: артикул 02111 (MIPEX-02, 4-я цифра = газ,
        // 1 = CH4), SN 799369, RX-код 11 (CH4 0..5 % об.), версия MIPEX-2_25.6
        Map<String, Object> id = mipex.codec().decode("ID?",
                "02111 00799369 11 MIPEX-2_25.6\r".getBytes(StandardCharsets.US_ASCII));
        assertEquals("02111", id.get("mx_id_article"));
        assertEquals(799369.0, id.get("mx_id_serial"));
        assertEquals(11.0, id.get("mx_id_rx"));
        assertEquals("MIPEX-2_25.6", id.get("mx_id_version"));

        // 23:45:47 CCS -> Concentration/CelsiusDegree/SensorStatus (расшифровка
        // полей подтверждена оператором); 299 K (CKS) ~= 25.9 °C — сходится с 26 °C
        Map<String, Object> ccs = mipex.codec().decode("CCS",
                "00000 00026\t00010\r".getBytes(StandardCharsets.US_ASCII));
        assertEquals(0.0, ccs.get("mx_ccs_conc"));
        assertEquals(26.0, ccs.get("mx_ccs_celsius"));
        assertEquals(10.0, ccs.get("mx_ccs_status"));
        // Паритет юнитов каталога и legacy-парсера — условие включения NEW-пути
        org.example.protocols.mipex.Mipex2CommandRegistry mipexRegistry =
                new org.example.protocols.mipex.Mipex2CommandRegistry();
        AnswerValues ccsLegacy = mipexRegistry.getCommandList().getCommand("CCS")
                .parse("00000 00026\t00010\r".getBytes(StandardCharsets.US_ASCII));
        String[] ccsMapped = {"mx_ccs_conc", "mx_ccs_celsius", "mx_ccs_status"};
        for (int i = 0; i < ccsMapped.length; i++) {
            final String ccsId = ccsMapped[i];
            assertEquals(ccsLegacy.getUnits()[i], mipex.channels().stream()
                    .filter(c -> c.id().equals(ccsId)).findFirst().orElseThrow().unit(),
                    "канал " + ccsId);
        }

        // 23:46:58 'Conc Kelvin Status': 299 K ~= 25.9 °C — сходится с Celsius=26
        Map<String, Object> cks = mipex.codec().decode("CKS",
                "00000 00299\t00000\r".getBytes(StandardCharsets.US_ASCII));
        assertEquals(0.0, cks.get("mx_cks_conc"));
        assertEquals(299.0, cks.get("mx_cks_kelvin"));
        assertEquals(0.0, cks.get("mx_cks_status"));

        // 23:47:07 ZERO2 -> 'ZERO2 OK' = 1.0 (канал каталога вместо value)
        assertEquals(1.0, mipex.codec().decode("ZERO2",
                "ZERO2 OK\r".getBytes(StandardCharsets.US_ASCII)).get("mx_zero2"));

        // 23:47:15 CALB 0220 -> 'CALB 0220 FAULT' (отказ при C1=0).
        // Каталожный id команды — mapKey 'setConc' (guiName 'CALB ').
        assertEquals(-1.0, mipex.codec().decode("setConc",
                "CALB 0220 FAULT\r".getBytes(StandardCharsets.US_ASCII)).get("mx_calb"));
        // Успешный вариант (формат по аналогии)
        assertEquals(1.0, mipex.codec().decode("setConc",
                "CALB 0220 OK\r".getBytes(StandardCharsets.US_ASCII)).get("mx_calb"));

        // 23:45:34 F: полный кадр 73 байта (0x0E, табуляции {6,12,..,60,69},
        // serial [61..68], CRC [70]=0x03, tab, CR), term=01681 -> 23.802285 °C
        Map<String, Object> f = mipex.codec().decode("F", HexFormat.of().parseHex(
                "0E30313638310931303239320930363636320930393836340931303034300931303034300931303030300930303030300930303030300930303031300930303739393336390903090D"));
        assertEquals(11, f.size());
        assertEquals(23.802284780000008, (double) f.get("mx_term"), 1e-8);
        assertEquals(10292.0, f.get("mx_st"));
        assertEquals(6662.0, f.get("mx_us"));
        assertEquals(9864.0, f.get("mx_uref"));
        assertEquals(10040.0, f.get("mx_stz0"));
        assertEquals(10040.0, f.get("mx_stz"));
        assertEquals(10000.0, f.get("mx_stzkt"));
        assertEquals(0.0, f.get("mx_c0"));
        assertEquals(0.0, f.get("mx_c1"));
        assertEquals(10.0, f.get("mx_status"));
        assertEquals(799369.0, f.get("mx_serial"));
    }

    @Test
    @DisplayName("Sens_Mipex2: сенсор #2 (SN 746362, прошивка T67) — кадры COM9 2026-12-08 00:03")
    void mipex2SecondSensor() {
        DeviceCatalog mipex = BuiltInCatalogFactory.catalog("Sens_Mipex2");
        assertNotNull(mipex);

        // 00:03:08 SRAL? -> 00746362
        assertEquals(746362.0, mipex.codec().decode("SRAL?",
                "00746362\r".getBytes(StandardCharsets.US_ASCII)).get("mx_sral"));

        // 00:03:30 SREV? -> прошивка с суффиксом T67 (у #1 суффикса не было)
        assertEquals("MIPEX-2_25.6T67", mipex.codec().decode("SREV?",
                "MIPEX-2_25.6T67\r".getBytes(StandardCharsets.US_ASCII)).get("mx_srev"));

        // 00:03:16 ID? -> тот же артикул 02111 (CH4) и RX 11 (0..5 % об.), SN 746362
        Map<String, Object> id = mipex.codec().decode("ID?",
                "02111 00746362 11 MIPEX-2_25.6T67\r".getBytes(StandardCharsets.US_ASCII));
        assertEquals("02111", id.get("mx_id_article"));
        assertEquals(746362.0, id.get("mx_id_serial"));
        assertEquals(11.0, id.get("mx_id_rx"));
        assertEquals("MIPEX-2_25.6T67", id.get("mx_id_version"));

        // 00:03:12 CCS: Conc=0, CelsiusDegree=20, SensorStatus=31
        Map<String, Object> ccs = mipex.codec().decode("CCS",
                "00000 00020\t00031\r".getBytes(StandardCharsets.US_ASCII));
        assertEquals(0.0, ccs.get("mx_ccs_conc"));
        assertEquals(20.0, ccs.get("mx_ccs_celsius"));
        assertEquals(31.0, ccs.get("mx_ccs_status"));

        // 00:03:37 CKS: Kelvin 293 K = 19.85 °C ~ F Term 19.59 °C — сходится
        Map<String, Object> cks = mipex.codec().decode("CKS",
                "00000 00293\t00031\r".getBytes(StandardCharsets.US_ASCII));
        assertEquals(293.0, cks.get("mx_cks_kelvin"));
        assertEquals(31.0, cks.get("mx_cks_status"));

        // 00:03:24 F: полный кадр 73 байта, term=01783 -> 19.592818 °C, status=31
        Map<String, Object> f = mipex.codec().decode("F", HexFormat.of().parseHex(
                "0E3031373833093130303439093038393931093132373937093130303933093130303933093130303030093030303030093030303030093030303331093030373436333632090A090D"));
        assertEquals(11, f.size());
        assertEquals(19.592818219999998, (double) f.get("mx_term"), 1e-8);
        assertEquals(10049.0, f.get("mx_st"));
        assertEquals(8991.0, f.get("mx_us"));
        assertEquals(12797.0, f.get("mx_uref"));
        assertEquals(10093.0, f.get("mx_stz0"));
        assertEquals(10093.0, f.get("mx_stz"));
        assertEquals(10000.0, f.get("mx_stzkt"));
        assertEquals(0.0, f.get("mx_c0"));
        assertEquals(0.0, f.get("mx_c1"));
        assertEquals(31.0, f.get("mx_status"));
        assertEquals(746362.0, f.get("mx_serial"));
    }

    @Test
    @DisplayName("Sens_Mipex2: MIPEX-4 (SN 965865, прошивка 11.9) — тот же формат кадров, COM9 2026-12-08 00:11")
    void mipex4Sensor() {
        DeviceCatalog mipex = BuiltInCatalogFactory.catalog("Sens_Mipex2");
        assertNotNull(mipex);

        // MIPEX-4 подключён профилем Sens_Mipex2 на 57600 8N1 — формат кадров
        // идентичен MIPEX-2, отличается только скорость порта.

        // 00:10:57 SRAL? -> 00965865
        assertEquals(965865.0, mipex.codec().decode("SRAL?",
                "00965865\r".getBytes(StandardCharsets.US_ASCII)).get("mx_sral"));

        // 00:11:03 SREV? -> MIPEX-4_11.9
        assertEquals("MIPEX-4_11.9", mipex.codec().decode("SREV?",
                "MIPEX-4_11.9\r".getBytes(StandardCharsets.US_ASCII)).get("mx_srev"));

        // 00:11:03 ID? -> артикул 04311 (MIPEX-04, 4-я цифра 1 = CH4), SN 965865,
        // RX-код 12 (для MIPEX-04 диапазон по RX-таблице; у -02 код 11 был 0..5 % об.)
        Map<String, Object> id = mipex.codec().decode("ID?",
                "04311 00965865 12 MIPEX-4_11.9\r".getBytes(StandardCharsets.US_ASCII));
        assertEquals("04311", id.get("mx_id_article"));
        assertEquals(965865.0, id.get("mx_id_serial"));
        assertEquals(12.0, id.get("mx_id_rx"));
        assertEquals("MIPEX-4_11.9", id.get("mx_id_version"));

        // 00:11:00 CCS: Conc=0, CelsiusDegree=18, SensorStatus=24
        Map<String, Object> ccs = mipex.codec().decode("CCS",
                "00000 00018\t00024\r".getBytes(StandardCharsets.US_ASCII));
        assertEquals(18.0, ccs.get("mx_ccs_celsius"));
        assertEquals(24.0, ccs.get("mx_ccs_status"));

        // 00:11:15 CKS: Kelvin 291 K = 17.85 °C ~ CelsiusDegree 18
        Map<String, Object> cks = mipex.codec().decode("CKS",
                "00000 00291\t00024\r".getBytes(StandardCharsets.US_ASCII));
        assertEquals(291.0, cks.get("mx_cks_kelvin"));

        // 00:11:07 F: term=01775 -> 19.922988 °C, status=24, SN 965865
        Map<String, Object> f = mipex.codec().decode("F", HexFormat.of().parseHex(
                "0E30313737350931303132360930333736350930333939380931303130380931303130380931303030300930303030300930303030300930303032340930303936353836350903090D"));
        assertEquals(11, f.size());
        assertEquals(19.922987500000005, (double) f.get("mx_term"), 1e-8);
        assertEquals(10126.0, f.get("mx_st"));
        assertEquals(3765.0, f.get("mx_us"));
        assertEquals(3998.0, f.get("mx_uref"));
        assertEquals(10108.0, f.get("mx_stz0"));
        assertEquals(10108.0, f.get("mx_stz"));
        assertEquals(10000.0, f.get("mx_stzkt"));
        assertEquals(24.0, f.get("mx_status"));
        assertEquals(965865.0, f.get("mx_serial"));
    }

    @Test
    @DisplayName("Mipex4: отдельный протокол — дефолты 57600 8N1, регистрация в фабрике и каталоге")
    void mipex4ProtocolDefaults() {
        org.example.protocols.mipex.Mipex4 device = new org.example.protocols.mipex.Mipex4();
        assertEquals(org.example.services.transport.serial.BaudRatesList.B57600,
                device.getDefaultBaudRate());
        assertEquals(org.example.services.transport.serial.ParityList.P_NO,
                device.getDefaultParity());
        assertEquals(org.example.services.transport.serial.DataBitsList.B8,
                device.getDefaultDataBit());
        assertEquals(org.example.services.transport.serial.StopBitsList.S1,
                device.getDefaultStopBit());

        // Регистрация в фабрике протоколов (GUI-выпадающий список строится из неё)
        assertNotNull(org.example.protocols.BuiltInProtocolFactory.create(
                "Sens_Mipex4", null, null));

        // Каталог общий с Sens_Mipex2, но со своим id
        DeviceCatalog catalog = BuiltInCatalogFactory.catalog("Sens_Mipex4");
        assertNotNull(catalog);
        assertEquals("Sens_Mipex4", catalog.id());
        assertTrue(catalog.usesCatalogDecode());
        // Кадр F сенсора #3 (MIPEX-4) разбирается каталогом Sens_Mipex4
        Map<String, Object> f = catalog.codec().decode("F", HexFormat.of().parseHex(
                "0E30313737350931303132360930333736350930333939380931303130380931303130380931303030300930303030300930303030300930303032340930303936353836350903090D"));
        assertEquals(19.922987500000005, (double) f.get("mx_term"), 1e-8);
        assertEquals(965865.0, f.get("mx_serial"));
    }

    private static byte[] igm10F() {
        StringBuilder sb = new StringBuilder();
        sb.append('0').append("0275");
        sb.append('\t').append('\t');
        sb.append("00123").append('\t');
        sb.append("00045").append('\t');
        sb.append("01000").append('\t');
        sb.append("02000").append('\t');
        sb.append("01234").append('\t');
        sb.append("-0456").append('\t');
        sb.append("00123").append('\t');
        sb.append("00456").append('\t');
        sb.append("00007").append('\t');
        sb.append("12345678");
        sb.append("XXX").append('\r');
        return sb.toString().getBytes(StandardCharsets.US_ASCII);
    }

    private static byte[] beLeadSimpleFrame() {
        byte[] payload = new byte[16];
        putFloat(payload, 0, 10.0f);
        putFloat(payload, 4, 21.5f);
        putFloat(payload, 8, 45.0f);
        putFloat(payload, 12, 0.125f);
        byte[] out = new byte[3 + payload.length + 4];
        out[0] = (byte) 0xA5;
        out[1] = 0x1A;
        out[2] = (byte) payload.length;
        System.arraycopy(payload, 0, out, 3, payload.length);
        out[3 + payload.length] = 0x10;
        out[4 + payload.length] = 0x1F;
        int sum = 0;
        for (int i = 0; i < 3 + payload.length + 2; i++) {
            sum += out[i] & 0xFF;
        }
        out[out.length - 2] = (byte) (sum >> 8);
        out[out.length - 1] = (byte) sum;
        return out;
    }

    /** DLE-кадр: 10 1A len payload 10 1F CS(2), CS = сумма байтов mod 0x10000, big-endian. */
    private static byte[] dleFrame(byte[] payload) {
        byte[] out = new byte[3 + payload.length + 4];
        out[0] = 0x10;
        out[1] = 0x1A;
        out[2] = (byte) payload.length;
        System.arraycopy(payload, 0, out, 3, payload.length);
        out[3 + payload.length] = 0x10;
        out[4 + payload.length] = 0x1F;
        int sum = 0;
        for (int i = 0; i < 3 + payload.length + 2; i++) {
            sum += out[i] & 0xFF;
        }
        out[out.length - 2] = (byte) (sum >> 8);
        out[out.length - 1] = (byte) sum;
        return out;
    }

    private static void putFloat(byte[] target, int offset, float value) {
        byte[] bytes = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN)
                .putFloat(value).array();
        System.arraycopy(bytes, 0, target, offset, 4);
    }
}
