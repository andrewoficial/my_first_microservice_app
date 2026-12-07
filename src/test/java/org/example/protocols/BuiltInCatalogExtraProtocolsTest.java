package org.example.protocols;

import org.example.plugins.api.DeviceCatalog;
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
        Map<String, Object> tailStuffed = dynament.codec().decode("getConc", HexFormat.of().parseHex(
                "101A200100000000000000000000F041E108E603008D2B3BED101000004E02360BAB049208101F0757"));
        assertEquals(0.0, tailStuffed.get("dyn_conc"));
        assertEquals(30.0, tailStuffed.get("dyn_temp"));
        assertEquals(2273.0, tailStuffed.get("dyn_detector_signal"));
        assertEquals(998.0, tailStuffed.get("dyn_reference_signal"));
        assertEquals(0.00261765718460083, tailStuffed.get("dyn_absorbance"));

        // 23:19:55.129: 0x10 в самих данных absorbance (payload[17..18] = 10 10).
        // Без распаковки absorbance читался как 2.78E27 (см. SumLog), после
        // распаковки — -0.0036173, в ряду с соседними кадрами (-0.0036).
        Map<String, Object> midStuffed = dynament.codec().decode("getConc", HexFormat.of().parseHex(
                "101A200100000000000000000000F841E108E5030010106DBB0F1C00002F020E0BC604AE08101F06C1"));
        assertEquals(1.0, midStuffed.get("dyn_version"));
        assertEquals("No active flags", midStuffed.get("dyn_status"));
        assertEquals(0.0, midStuffed.get("dyn_conc"));
        assertEquals(31.0, midStuffed.get("dyn_temp"));
        assertEquals(2273.0, midStuffed.get("dyn_detector_signal"));
        assertEquals(997.0, midStuffed.get("dyn_reference_signal"));
        assertEquals(-0.003617287, (double) midStuffed.get("dyn_absorbance"), 1e-9);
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
