package parsers.com.dynament;

import org.example.device.protDynament.DynamentCommandRegistry;
import org.example.protocols.command.SingleCommand;
import org.example.services.AnswerValues;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Тесты реестра Dynament (инфракрасный газоанализатор, бинарный протокол DLE-фреймов).
 * Кадр: 10 type [len data..] 10 1F CS(2), CS = сумма беззнаковых байтов mod 0x10000 (big-endian).
 * ВАЖНО (текущее поведение): в parseLiveDataResponse и parseLiveDataResponseShort
 * ошибка контрольной суммы НЕ прерывает разбор (только warn).
 */
public class DynamentCommandRegistryTest {

    private DynamentCommandRegistry registry;

    @BeforeEach
    public void setUp() {
        registry = new DynamentCommandRegistry();
    }

    /** Живой кадр LiveData: 10 1A len payload.. 10 1F CS(2). */
    private byte[] liveDataFrame(byte[] payload) {
        byte[] out = new byte[3 + payload.length + 4];
        out[0] = 0x10;
        out[1] = 0x1A;
        out[2] = (byte) payload.length;
        System.arraycopy(payload, 0, out, 3, payload.length);
        out[3 + payload.length] = 0x10;
        out[4 + payload.length] = 0x1F;
        byte[] cs = registry.calculateChecksum(Arrays.copyOfRange(out, 0, 3 + payload.length + 2));
        out[out.length - 2] = cs[0];
        out[out.length - 1] = cs[1];
        return out;
    }

    private byte[] leFloat(float value) {
        return ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putFloat(value).array();
    }

    // ------------------------------------------------------------------
    // Реестр и сборка команд
    // ------------------------------------------------------------------

    @Test
    @DisplayName("Реестр содержит getConc, getVersion, setZero, setConc")
    public void registryContainsCommands() {
        assertTrue(registry.getCommandList().isKnownCommand("getConc"));
        assertTrue(registry.getCommandList().isKnownCommand("getVersion"));
        assertTrue(registry.getCommandList().isKnownCommand("setZero"));
        assertTrue(registry.getCommandList().isKnownCommand("setConc"));
        assertFalse(registry.getCommandList().isKnownCommand("bogus"));
        assertEquals(27, registry.getCommandList().getCommand("getConc").getExpectedBytes());
    }

    @Test
    @DisplayName("buildReadCommand: 10 13 id 10 1F + CS (сумма mod 0x10000, big-endian)")
    public void buildReadCommand() {
        byte[] cmd = registry.buildReadCommand(0x01);

        assertEquals(7, cmd.length);
        assertEquals(0x10, cmd[0]);
        assertEquals(0x13, cmd[1]);
        assertEquals(0x01, cmd[2]);
        assertEquals(0x10, cmd[3]);
        assertEquals(0x1F, cmd[4]);
        // 0x10+0x13+0x01+0x10+0x1F = 0x53
        assertEquals(0x00, cmd[5]);
        assertEquals(0x53, cmd[6]);
    }

    @Test
    @DisplayName("buildWriteCommand: с паролем 10 15 E5 A2 id 10 1F + CS")
    public void buildWriteCommandWithPassword() {
        byte[] cmd = registry.buildWriteCommand(0x02, true);

        assertEquals(9, cmd.length);
        assertEquals(0x15, cmd[1]);
        assertEquals((byte) 0xE5, cmd[2]);
        assertEquals((byte) 0xA2, cmd[3]);
        assertEquals(0x02, cmd[4]);
    }

    @Test
    @DisplayName("setZero.build(): WR-кадр (9) + пустой DAT-кадр (7) = 16")
    public void buildSetZero() {
        byte[] cmd = registry.getCommandList().getCommand("setZero").build(new HashMap<>());

        assertEquals(16, cmd.length);
        assertEquals(0x15, cmd[1]);
        // DAT-часть после WR(9 байт): 10 1A 00 10 1F CS(2)
        assertEquals(0x1A, cmd[10]);
        assertEquals(0, cmd[11]);
        assertEquals(0x10, cmd[12]);
        assertEquals(0x1F, cmd[13]);
    }

    @Test
    @DisplayName("setConc.build(2.5f): WR(9) + DAT(11) с little-endian float")
    public void buildSetConc() {
        byte[] cmd = registry.getCommandList().getCommand("setConc")
                .build(Collections.singletonMap("value", 2.5f));

        assertEquals(20, cmd.length);
        // DAT: [9]=10, [10]=1A, [11]=04 (длина), [12..15]=float LE
        assertEquals(0x1A, cmd[10]);
        assertEquals(4, cmd[11]);
        assertArrayEquals(leFloat(2.5f), Arrays.copyOfRange(cmd, 12, 16));
    }

    @Test
    @DisplayName("setConc.build(-1.0f) — отрицательная калибровка отклоняется")
    public void buildSetConcRejectsNegative() {
        assertThrows(IllegalArgumentException.class,
                () -> registry.getCommandList().getCommand("setConc")
                        .build(Collections.singletonMap("value", -1.0f)));
    }

    // ------------------------------------------------------------------
    // getConc: полный Live Data ответ
    // ------------------------------------------------------------------

    @Test
    @DisplayName("getConc: валидный кадр — 7 значений (версия, статус, конц., темп., сигналы, абсорбция)")
    public void parseLiveDataValid() {
        byte[] payload = new byte[20];
        payload[0] = 1;
        payload[1] = 2;                                  // version "1.2"
        payload[2] = 0;
        payload[3] = 0x40;                               // status 0x0040
        System.arraycopy(leFloat(12.5f), 0, payload, 4, 4);   // concentration
        System.arraycopy(leFloat(24.5f), 0, payload, 8, 4);   // temperature
        payload[12] = 0x34;
        payload[13] = 0x12;                              // detector 0x1234
        payload[14] = 0x78;
        payload[15] = 0x56;                              // reference 0x5678
        System.arraycopy(leFloat(0.25f), 0, payload, 16, 4);  // absorbance

        AnswerValues av = registry.getCommandList().getCommand("getConc").parse(liveDataFrame(payload));

        assertNotNull(av);
        assertEquals(7, av.getCounter());
        assertEquals(1.2, av.getValues()[0]);
        assertEquals("Detector Low", av.getUnits()[1]);
        assertEquals(12.5f, av.getValues()[2]);
        assertEquals(24.5f, av.getValues()[3]);
        assertEquals(0x1234, av.getValues()[4]);
        assertEquals(0x5678, av.getValues()[5]);
        assertEquals(0.25f, av.getValues()[6]);
    }

    @Test
    @DisplayName("getConc: статус без активных флагов — 'No active flags'")
    public void parseLiveDataNoFlags() {
        byte[] payload = new byte[20];

        AnswerValues av = registry.getCommandList().getCommand("getConc").parse(liveDataFrame(payload));

        assertNotNull(av);
        assertEquals("No active flags", av.getUnits()[1]);
    }

    @Test
    @DisplayName("getConc: битая контрольная сумма НЕ прерывает разбор (текущее поведение)")
    public void parseLiveDataBadChecksumStillParses() {
        byte[] frame = liveDataFrame(new byte[20]);
        frame[frame.length - 1] ^= 0x55;

        AnswerValues av = registry.getCommandList().getCommand("getConc").parse(frame);

        assertNotNull(av);
    }

    @Test
    @DisplayName("getConc: короткий кадр — null")
    public void parseLiveDataTooShort() {
        assertNull(registry.getCommandList().getCommand("getConc").parse(new byte[10]));
    }

    @Test
    @DisplayName("getConc: некорректный заголовок (нет DLE DAT) — null")
    public void parseLiveDataBadHeader() {
        byte[] frame = liveDataFrame(new byte[20]);
        frame[1] = 0x13;

        assertNull(registry.getCommandList().getCommand("getConc").parse(frame));
    }

    @Test
    @DisplayName("getConc: заявленная длина данных больше кадра — null")
    public void parseLiveDataLengthMismatch() {
        byte[] frame = liveDataFrame(new byte[20]);
        frame[2] = 40; // заявлено 40 байт payload, в кадре 20

        assertNull(registry.getCommandList().getCommand("getConc").parse(frame));
    }

    // ------------------------------------------------------------------
    // getVersion: короткий кадр с extractFrame/unescape
    // ------------------------------------------------------------------

    /** Кадр 10 1A 08 vL vH sL sH g0..g3 10 1F CS(2). */
    private byte[] versionFrame(int versionLow, int versionHigh, int flagsLow, int flagsHigh, float gas) {
        byte[] out = new byte[15];
        out[0] = 0x10;
        out[1] = 0x1A;
        out[2] = 0x08;
        out[3] = (byte) versionLow;
        out[4] = (byte) versionHigh;
        out[5] = (byte) flagsLow;
        out[6] = (byte) flagsHigh;
        System.arraycopy(leFloat(gas), 0, out, 7, 4);
        out[11] = 0x10;
        out[12] = 0x1F;
        byte[] cs = registry.calculateChecksum(Arrays.copyOfRange(out, 0, 13));
        out[13] = cs[0];
        out[14] = cs[1];
        return out;
    }

    @Test
    @DisplayName("getVersion: валидный кадр — версия, флаги, газ")
    public void parseVersionValid() {
        AnswerValues av = registry.getCommandList().getCommand("getVersion")
                .parse(versionFrame(1, 2, 0x04, 0x00, 2.5f));

        assertNotNull(av);
        assertEquals(3, av.getCounter());
        assertEquals((2 << 8) | 1, av.getValues()[0]);
        assertEquals((0x00 << 8) | 0x04, av.getValues()[1]);
        assertEquals(2.5f, av.getValues()[2]);
    }

    @Test
    @DisplayName("getVersion: размер блока данных != 8 — null")
    public void parseVersionWrongDataLength() {
        byte[] frame = versionFrame(1, 2, 0, 0, 1.0f);
        frame[2] = 0x07;

        assertNull(registry.getCommandList().getCommand("getVersion").parse(frame));
    }

    @Test
    @DisplayName("getVersion: нет границ кадра (нет DLE DAT) — null")
    public void parseVersionNoFrame() {
        assertNull(registry.getCommandList().getCommand("getVersion").parse(new byte[]{0x01, 0x02, 0x03}));
    }

    // ------------------------------------------------------------------
    // ACK/NAK (setZero / setConc)
    // ------------------------------------------------------------------

    @Test
    @DisplayName("ACK 10 16 — успех")
    public void parseAck() {
        AnswerValues av = registry.getCommandList().getCommand("setZero")
                .parse(new byte[]{0x10, 0x16});

        assertNotNull(av);
        assertEquals(1.0, av.getValues()[0]);
        assertEquals("Успех", av.getUnits()[0]);
    }

    @Test
    @DisplayName("NAK 10 19 код — ошибка с кодом")
    public void parseNak() {
        AnswerValues av = registry.getCommandList().getCommand("setZero")
                .parse(new byte[]{0x10, 0x19, 0x03});

        assertEquals(-1.0, av.getValues()[0]);
        assertTrue(av.getUnits()[0].contains("код 3"));
    }

    @Test
    @DisplayName("Неожиданный тип ответа — ошибка")
    public void parseUnexpectedType() {
        AnswerValues av = registry.getCommandList().getCommand("setZero")
                .parse(new byte[]{0x10, 0x50});

        assertEquals(-1.0, av.getValues()[0]);
        assertTrue(av.getUnits()[0].contains("Неожиданный тип"));
    }

    @Test
    @DisplayName("Пустой ответ и ответ без DLE — ошибки")
    public void parseAckNakBadInput() {
        AnswerValues empty = registry.getCommandList().getCommand("setZero").parse(new byte[0]);
        assertEquals(-1.0, empty.getValues()[0]);

        AnswerValues noDle = registry.getCommandList().getCommand("setZero")
                .parse(new byte[]{0x11, 0x16});
        assertEquals(-1.0, noDle.getValues()[0]);
        assertTrue(noDle.getUnits()[0].contains("Некорректный заголовок"));
    }
}
