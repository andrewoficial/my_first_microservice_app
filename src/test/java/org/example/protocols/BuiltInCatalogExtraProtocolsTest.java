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

    private static void putFloat(byte[] target, int offset, float value) {
        byte[] bytes = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN)
                .putFloat(value).array();
        System.arraycopy(bytes, 0, target, offset, 4);
    }
}
