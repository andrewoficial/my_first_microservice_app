package parsers.com.ard;

import org.example.protocols.arduino.ArdFeeBrdMeterCommandRegistry;
import org.example.services.pooling.answers.AnswerValues;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.HexFormat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("ARD_FEE_BRD_METER: реальные кадры COM90 (2026-12-07)")
class ArdFeeBrdMeterHardwareFramesTest {

    private ArdFeeBrdMeterCommandRegistry registry;

    @BeforeEach
    void setUp() {
        registry = new ArdFeeBrdMeterCommandRegistry();
    }

    @Test
    @DisplayName("F: 73 байта, CRC в [70], 11 каналов")
    void fFrame() {
        String hex = "0E 30 32 35 33 39 09 30 37 36 33 30 09 30 30 30 32 33 09 "
                + "30 30 31 31 31 09 30 30 30 31 38 09 30 30 30 32 34 09 "
                + "30 30 30 36 30 09 30 30 30 30 31 09 30 30 30 30 31 09 "
                + "30 30 30 31 30 09 30 38 35 30 30 30 31 30 09 02 09 0D";
        byte[] frame = HexFormat.of().parseHex(hex.replace(" ", ""));

        AnswerValues av = parse("F", frame);

        assertNotNull(av);
        assertEquals(11, av.getCounter());
        assertEquals(25.39, av.getValues()[0], 1e-9);
        assertEquals(" °C", av.getUnits()[0]);
        assertEquals(763.0, av.getValues()[1], 1e-9);
        assertEquals(" mmHg", av.getUnits()[1]);
        assertEquals(23.0, av.getValues()[2], 1e-9);
        assertEquals(" %", av.getUnits()[2]);
        assertEquals(1.11, av.getValues()[3], 1e-9);
        assertEquals(" V (pwr)", av.getUnits()[3]);
        assertEquals(0.018, av.getValues()[4], 1e-9);
        assertEquals(0.024, av.getValues()[5], 1e-9);
        assertEquals(0.060, av.getValues()[6], 1e-9);
        assertEquals(0.001, av.getValues()[7], 1e-9);
        assertEquals(0.001, av.getValues()[8], 1e-9);
        assertEquals(10.0, av.getValues()[9], 1e-9);
        assertEquals(" st", av.getUnits()[9]);
        assertEquals(8500010.0, av.getValues()[10], 1e-9);
        assertEquals(" SN", av.getUnits()[10]);
    }

    @Test
    @DisplayName("CONC? без PWR (прошивка 2.19) — 6 каналов, PWR=0")
    void concWithoutPwr() {
        AnswerValues av = parseAscii("CONC?",
                "FEE:0\tCUR:0\tTER:0\tHUD:0\tPRS:0\t\n\r");

        assertNotNull(av);
        assertEquals(6, av.getCounter());
        assertEquals(0.0, av.getValues()[0], 1e-9);
        assertEquals(" FEE", av.getUnits()[0]);
        assertEquals(0.0, av.getValues()[5], 1e-9);
        assertEquals(" PWR V", av.getUnits()[5]);
    }

    @Test
    @DisplayName("MMESU: 12 значений, ~0.596 mA на потребителе, 25.35 °C, 763 mmHg")
    void mmesu() {
        String response = "0.00938\tV\t0.06788\tV\t1.11487\tV\t0.17194\tmA\t"
                + "0.24435\tmA\tOFF\t0.59606\tmA\t0.00874\tmA\t25.35\tdeg C\t"
                + "763.0\tmm Hg\t23\t%\t0.01\tmA\r\n";

        AnswerValues av = parseAscii("MMESU", response);

        assertNotNull(av);
        assertEquals(12, av.getCounter());
        assertEquals(0.0, av.getValues()[5], 1e-9);
        assertEquals(" FPWR", av.getUnits()[5]);
        assertEquals(0.59606, av.getValues()[6], 1e-9);
        assertEquals(" mA", av.getUnits()[6]);
        assertEquals(25.35, av.getValues()[8], 1e-9);
        assertEquals(" deg C", av.getUnits()[8]);
        assertEquals(763.0, av.getValues()[9], 1e-9);
        assertEquals(" mm Hg", av.getUnits()[9]);
        assertEquals(23.0, av.getValues()[10], 1e-9);
        assertEquals(" %", av.getUnits()[10]);
    }

    @Test
    @DisplayName("FPWR?, SRAL?, %** и SREV? разбираются")
    void simpleCommands() {
        assertEquals(0.0, parseAscii("FPWR?", "feePWR: \tOFF\r").getValues()[0], 1e-9);
        assertEquals(1.0, parseAscii("FPWR?", "feePWR: \tON \r").getValues()[0], 1e-9);

        AnswerValues serial = parseAscii("SRAL?", "08500010\r");
        assertNotNull(serial);
        assertEquals(8500010.0, serial.getValues()[0], 1e-9);
        assertEquals(" SN", serial.getUnits()[0]);

        AnswerValues address = parseAscii("%**", "!02\r\n");
        assertNotNull(address);
        assertEquals(2.0, address.getValues()[0], 1e-9);
        assertEquals(" addr", address.getUnits()[0]);

        String version = "*********************************\r\n"
                + "*\tDevice: CurMeter\t*\r\n"
                + "*\tS/N: 08500010\t\t*\r\n"
                + "*\tAdres: 02\t\t*\r\n"
                + "*\tURT: 57600\t\t*\r\n"
                + "*\tSW:2.19 07.11.2023\t*\r\n"
                + "*********************************\r\n"
                + "BME280 on def\r\n";
        AnswerValues revision = parseAscii("SREV?", version);
        assertNotNull(revision);
        assertTrue(revision.getUnits()[0].contains("CurMeter"));
        assertTrue(revision.getUnits()[0].contains("SW:2.19"));
    }

    private AnswerValues parseAscii(String command, String response) {
        return parse(command, response.getBytes(StandardCharsets.US_ASCII));
    }

    private AnswerValues parse(String command, byte[] response) {
        return registry.getCommandList().getCommand(command).parse(response);
    }
}
