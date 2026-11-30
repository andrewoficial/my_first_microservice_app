package parsers.com.cubic;

import org.example.device.protCubic.CubicCommandRegistry;
import org.example.device.command.SingleCommand;
import org.example.services.AnswerValues;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.HashMap;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Тесты реестра Cubic (NDIR-датчик газа, бинарный протокол).
 * Кадр: 11 LB CMD DF.. CS, CS = (0x100 - сумма байтов до CS) & 0xFF.
 * ВАЖНО (текущее поведение): в parseMeasurementResponse и parseAckNakResponse
 * ошибка контрольной суммы НЕ прерывает разбор; в parseVersionResponse и
 * parseSerialResponse — прерывает (null).
 */
public class CubicCommandRegistryTest {

    private CubicCommandRegistry registry;

    @BeforeEach
    public void setUp() {
        registry = new CubicCommandRegistry();
    }

    /** Собирает ответный кадр: 16 LB CMD data.. CS. */
    private byte[] resp(int lb, int cmd, byte[] data) {
        byte[] out = new byte[3 + data.length + 1];
        out[0] = 0x16;
        out[1] = (byte) lb;
        out[2] = (byte) cmd;
        System.arraycopy(data, 0, out, 3, data.length);
        out[out.length - 1] = registry.calculateChecksum(java.util.Arrays.copyOf(out, out.length - 1));
        return out;
    }

    private SingleCommand cmd(String name) {
        return registry.getCommandList().getCommand(name);
    }

    // ------------------------------------------------------------------
    // Реестр и сборка команд
    // ------------------------------------------------------------------

    @Test
    @DisplayName("Реестр содержит все 7 команд")
    public void registryContainsCommands() {
        String[] commands = {"getConc", "getVersion", "setZero", "setConc",
                "getSerial", "getGasProperty", "resetFactory"};
        for (String name : commands) {
            assertTrue(registry.getCommandList().isKnownCommand(name), name);
        }
        assertFalse(registry.getCommandList().isKnownCommand("bogus"));
    }

    @Test
    @DisplayName("buildCommand: 11 LB CMD DF CS, CS = дополнение суммы до 0x100")
    public void buildCommand() {
        byte[] frame = registry.buildCommand(0x01, new byte[0]);

        assertEquals(4, frame.length);
        assertEquals(0x11, frame[0]);
        assertEquals(0x01, frame[1]);
        assertEquals(0x01, frame[2]);
        // 0x100 - (0x11 + 0x01 + 0x01) = 0xED
        assertEquals((byte) 0xED, frame[3]);
    }

    @Test
    @DisplayName("setConc.build(1000.0f): DF big-endian short")
    public void buildSetConc() {
        byte[] frame = cmd("setConc").build(Collections.singletonMap("value", 1000.0f));

        assertEquals(6, frame.length);
        assertEquals(0x03, frame[1]); // LB = CMD + 2 DF
        assertEquals(0x03, frame[2]);
        assertEquals(0x03, frame[3]); // 1000 >> 8
        assertEquals((byte) 0xE8, frame[4]); // 1000 & 0xFF
    }

    // ------------------------------------------------------------------
    // getConc (0x01)
    // ------------------------------------------------------------------

    @Test
    @DisplayName("getConc: валидный кадр — концентрация и статус")
    public void parseMeasurementValid() {
        byte[] frame = resp(0x05, 0x01, new byte[]{0x01, 0x5E, 0x00, 0x00});

        AnswerValues av = cmd("getConc").parse(frame);

        assertNotNull(av);
        assertEquals(350.0, av.getValues()[0]); // 0x01*256 + 0x5E
        assertEquals("Concentration", av.getUnits()[0]);
        assertEquals("No active flags", av.getUnits()[1]);
    }

    @Test
    @DisplayName("getConc: статус-флаги раскладываются в строки")
    public void parseMeasurementStatusFlags() {
        byte[] frame = resp(0x05, 0x01, new byte[]{0x00, 0x00, 0x03, 0x00});

        AnswerValues av = cmd("getConc").parse(frame);

        assertNotNull(av);
        assertEquals("Warming-up, Malfunction", av.getUnits()[1]);
    }

    @Test
    @DisplayName("getConc: битая контрольная сумма НЕ прерывает разбор (текущее поведение)")
    public void parseMeasurementBadChecksumStillParses() {
        byte[] frame = resp(0x05, 0x01, new byte[]{0x01, 0x5E, 0x00, 0x00});
        frame[frame.length - 1] ^= 0x55;

        assertNotNull(cmd("getConc").parse(frame));
    }

    @Test
    @DisplayName("getConc: короткий кадр и неверный заголовок — null")
    public void parseMeasurementBadHeader() {
        assertNull(cmd("getConc").parse(new byte[5]));

        byte[] wrongAck = resp(0x05, 0x01, new byte[]{0x01, 0x5E, 0x00, 0x00});
        wrongAck[0] = 0x11;
        assertNull(cmd("getConc").parse(wrongAck));
    }

    // ------------------------------------------------------------------
    // getVersion (0x1E)
    // ------------------------------------------------------------------

    @Test
    @DisplayName("getVersion: 'V2.1.5' -> 2.15 (обе цифры минора), битая CS — null")
    public void parseVersionValid() {
        byte[] frame = resp(0x07, 0x1E, "V2.1.5".getBytes());

        AnswerValues av = cmd("getVersion").parse(frame);

        assertNotNull(av);
        // Текущее поведение: вторая точка игнорируется, цифры склеиваются -> 2.15
        // (комментарий в коде обещает 2.1 — расхождение документации и реализации)
        assertEquals(2.15, av.getValues()[0]);
        assertEquals("V2.1.5", av.getUnits()[0]);

        frame[frame.length - 1] ^= 0x55;
        assertNull(cmd("getVersion").parse(frame));
    }

    @Test
    @DisplayName("getVersion: LB не совпадает с длиной — null")
    public void parseVersionWrongLb() {
        byte[] frame = resp(0x07, 0x1E, "V2.1.5".getBytes());
        frame[1] = 0x09;

        assertNull(cmd("getVersion").parse(frame));
    }

    // ------------------------------------------------------------------
    // getSerial (0x1F)
    // ------------------------------------------------------------------

    @Test
    @DisplayName("getSerial: 5 BE-short -> строка %04d×5, число = -(последние три)")
    public void parseSerialValid() {
        byte[] data = new byte[10];
        int[] shorts = {1, 2, 3, 4, 5};
        for (int i = 0; i < 5; i++) {
            data[i * 2] = (byte) (shorts[i] >> 8);
            data[i * 2 + 1] = (byte) shorts[i];
        }
        byte[] frame = resp(0x0B, 0x1F, data);

        AnswerValues av = cmd("getSerial").parse(frame);

        assertNotNull(av);
        assertEquals("00010002000300040005", av.getUnits()[0]);
        assertEquals(-300040005.0, av.getValues()[0]);
    }

    @Test
    @DisplayName("getSerial: короткий кадр, битая CS, неверный заголовок — null")
    public void parseSerialBad() {
        byte[] good = resp(0x0B, 0x1F, new byte[10]);

        assertNull(cmd("getSerial").parse(new byte[5]));

        byte[] badCs = java.util.Arrays.copyOf(good, good.length);
        badCs[badCs.length - 1] ^= 0x55;
        assertNull(cmd("getSerial").parse(badCs));

        byte[] badHeader = java.util.Arrays.copyOf(good, good.length);
        badHeader[2] = 0x20;
        assertNull(cmd("getSerial").parse(badHeader));
    }

    // ------------------------------------------------------------------
    // getGasProperty (0x0D)
    // ------------------------------------------------------------------

    @Test
    @DisplayName("getGasProperty: range/decimals/unit, decimals > 5 обрезаются до 5")
    public void parseGasPropertyValid() {
        byte[] frame = resp(0x08, 0x0D, new byte[]{0x03, (byte) 0xE8, 0x02, 0x00, 0x02, 0x00, 0x00});

        AnswerValues av = cmd("getGasProperty").parse(frame);

        assertNotNull(av);
        assertEquals(1000.0 / 100.0, av.getValues()[0]); // 10.0
        assertEquals("Range", av.getUnits()[0]);
        assertEquals(2.0, av.getValues()[1]);
        assertEquals("vol%", av.getUnits()[2]);
    }

    @Test
    @DisplayName("getGasProperty: decimals 9 ограничивается 5; короткий/чужой кадр — null")
    public void parseGasPropertyEdge() {
        byte[] frame = resp(0x08, 0x0D, new byte[]{0x00, 0x64, 0x09, 0x00, 0x00, 0x00, 0x00});

        AnswerValues av = cmd("getGasProperty").parse(frame);
        assertNotNull(av);
        assertEquals(5.0, av.getValues()[1]); // 100 / 10^5
        assertEquals("ppm", av.getUnits()[2]);

        assertNull(cmd("getGasProperty").parse(new byte[5]));

        byte[] badAck = resp(0x08, 0x0D, new byte[]{0x03, (byte) 0xE8, 0x02, 0x00, 0x02, 0x00, 0x00});
        badAck[0] = 0x11;
        assertNull(cmd("getGasProperty").parse(badAck));
    }

    // ------------------------------------------------------------------
    // ACK/NAK (setZero / setConc / resetFactory)
    // ------------------------------------------------------------------

    @Test
    @DisplayName("setZero: ACK — успех; resetFactory — тоже")
    public void parseAck() {
        byte[] ack = resp(0x01, 0x4B, new byte[0]);

        AnswerValues av = cmd("setZero").parse(ack);
        assertNotNull(av);
        assertEquals(1.0, av.getValues()[0]);
        assertEquals("Success", av.getUnits()[0]);

        assertEquals(1.0, cmd("resetFactory").parse(resp(0x01, 0x4D, new byte[0])).getValues()[0]);
    }

    @Test
    @DisplayName("NAK 06 — ошибка с кодом из DF1")
    public void parseNak() {
        byte[] nak = resp(0x02, 0x4B, new byte[]{0x03});
        nak[0] = 0x06; // NAK

        AnswerValues av = cmd("setZero").parse(nak);

        assertEquals(-1.0, av.getValues()[0]);
        assertTrue(av.getUnits()[0].contains("code 3"));
    }

    @Test
    @DisplayName("Неожиданный тип и пустой ответ — ошибки")
    public void parseAckNakBadInput() {
        AnswerValues empty = cmd("setZero").parse(new byte[0]);
        assertEquals(-1.0, empty.getValues()[0]);

        AnswerValues unexpected = cmd("setZero").parse(resp(0x01, 0x4B, new byte[0]));
        unexpected = cmd("setZero").parse(new byte[]{0x11, 0x01, 0x4B, 0x00});
        assertEquals(-1.0, unexpected.getValues()[0]);
        assertTrue(unexpected.getUnits()[0].contains("Unexpected"));
    }
}
