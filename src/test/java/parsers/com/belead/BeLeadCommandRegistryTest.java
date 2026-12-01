package parsers.com.belead;

import org.example.device.protBelead.BeLeadCommandRegistry;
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
 * Тесты реестра BeLead (NDIR-датчик, бинарный протокол, близкий к Dynament).
 * Команда: A5 CMD payload(9: variableId + до 8 байт данных) 10 1F + CS.
 * CS хоста — 16-битная сумма беззнаковых байтов, развёрнутая в 4 полубайта-байта;
 * CS устройства — 2 байта big-endian.
 *
 * СЕНСОРА БОЛЬШЕ НЕТ (2026-11-30): тесты характеризационные — фиксируют текущее
 * поведение кода как единственно правильное, чтобы не сломать его случайно.
 */
public class BeLeadCommandRegistryTest {

    private BeLeadCommandRegistry registry;

    @BeforeEach
    public void setUp() {
        registry = new BeLeadCommandRegistry();
    }

    /** Кадр данных устройства: A5 1A len payload.. 10 1F CS(2, big-endian, сумма байтов до CS). */
    private byte[] dataFrame(byte[] payload) {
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

    private byte[] leFloat(float value) {
        return ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putFloat(value).array();
    }

    // ------------------------------------------------------------------
    // Реестр и сборка команд
    // ------------------------------------------------------------------

    @Test
    @DisplayName("Реестр содержит getAllData, getSimpleData, setZero, setConc")
    public void registryContainsCommands() {
        assertTrue(registry.getCommandList().isKnownCommand("getAllData"));
        assertTrue(registry.getCommandList().isKnownCommand("getSimpleData"));
        assertTrue(registry.getCommandList().isKnownCommand("setZero"));
        assertTrue(registry.getCommandList().isKnownCommand("setConc"));
        assertFalse(registry.getCommandList().isKnownCommand("bogus"));
        assertEquals(39, registry.getCommandList().getCommand("getAllData").getExpectedBytes());
        assertEquals(23, registry.getCommandList().getCommand("getSimpleData").getExpectedBytes());
    }

    @Test
    @DisplayName("buildReadCommand: A5 13 id 00×8 10 1F + CS из 4 полубайтов")
    public void buildReadCommand() {
        byte[] cmd = registry.buildReadCommand((byte) 0x01, null);

        assertEquals(17, cmd.length);
        assertEquals((byte) 0xA5, cmd[0]);
        assertEquals(0x13, cmd[1]);
        assertEquals(0x01, cmd[2]);
        for (int i = 3; i <= 10; i++) {
            assertEquals(0, cmd[i], "payload добивается нулями, байт " + i);
        }
        assertEquals(0x10, cmd[11]);
        assertEquals(0x1F, cmd[12]);
        // Сумма A5+13+01+10+1F = 0xE8 -> полубайты 0,0,0x0E,0x08
        assertEquals(0x00, cmd[13]);
        assertEquals(0x00, cmd[14]);
        assertEquals(0x0E, cmd[15]);
        assertEquals(0x08, cmd[16]);
    }

    @Test
    @DisplayName("buildWriteCommand: A5 15 id 00×8 10 1F + CS")
    public void buildWriteCommand() {
        byte[] cmd = registry.buildWriteCommand((byte) 0x02, null);

        assertEquals(17, cmd.length);
        assertEquals(0x15, cmd[1]);
        assertEquals(0x02, cmd[2]);
        // Сумма A5+15+02+10+1F = 0xEB -> 0,0,0x0E,0x0B
        assertEquals(0x0B, cmd[16]);
    }

    @Test
    @DisplayName("setConc.build(2.5f): float разворачивается в 8 полубайтов")
    public void buildSetConcExpandsNibbles() {
        byte[] cmd = registry.getCommandList().getCommand("setConc")
                .build(Collections.singletonMap("value", 2.5f));

        assertEquals(17, cmd.length);
        assertEquals(0x15, cmd[1]);
        assertEquals(0x03, cmd[2]);
        // float 2.5f LE = 00 00 20 40 -> полубайты 00 00 | 00 00 | 02 00 | 04 00
        assertArrayEquals(new byte[]{0x00, 0x00, 0x00, 0x00, 0x02, 0x00, 0x04, 0x00},
                Arrays.copyOfRange(cmd, 3, 11));
    }

    @Test
    @DisplayName("setConc.build(-1.0f) — отрицательная калибровка отклоняется")
    public void buildSetConcRejectsNegative() {
        assertThrows(IllegalArgumentException.class,
                () -> registry.getCommandList().getCommand("setConc")
                        .build(Collections.singletonMap("value", -1.0f)));
    }

    @Test
    @DisplayName("buildWriteCommand с 9 байтами данных — IllegalArgumentException (лимит 8)")
    public void buildWriteRejectsOversizedData() {
        assertThrows(IllegalArgumentException.class,
                () -> registry.buildWriteCommand((byte) 0x03, new byte[9]));
    }

    // ------------------------------------------------------------------
    // getAllData: полный ответ (7 значений)
    // ------------------------------------------------------------------

    /** payload 20 байт: версия, флаги, концентрация, температура, сигналы, абсорбция. */
    private byte[] livePayload(int statusHigh, int statusLow) {
        byte[] payload = new byte[20];
        payload[0] = 1;
        payload[1] = 2;
        payload[2] = (byte) statusHigh;
        payload[3] = (byte) statusLow;
        System.arraycopy(leFloat(12.5f), 0, payload, 4, 4);
        System.arraycopy(leFloat(24.5f), 0, payload, 8, 4);
        payload[12] = 0x34;
        payload[13] = 0x12;
        payload[14] = 0x78;
        payload[15] = 0x56;
        System.arraycopy(leFloat(0.25f), 0, payload, 16, 4);
        return payload;
    }

    @Test
    @DisplayName("getAllData: валидный кадр — 7 значений")
    public void parseDataValid() {
        AnswerValues av = registry.getCommandList().getCommand("getAllData")
                .parse(dataFrame(livePayload(0x00, 0x40)));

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
    @DisplayName("getAllData: нет активных флагов статуса")
    public void parseDataNoFlags() {
        AnswerValues av = registry.getCommandList().getCommand("getAllData")
                .parse(dataFrame(livePayload(0x00, 0x00)));

        assertNotNull(av);
        assertEquals("No active flags", av.getUnits()[1]);
    }

    @Test
    @DisplayName("getAllData: битая контрольная сумма НЕ прерывает разбор (текущее поведение)")
    public void parseDataBadChecksumStillParses() {
        byte[] frame = dataFrame(livePayload(0, 0));
        frame[frame.length - 1] ^= 0x55;

        assertNotNull(registry.getCommandList().getCommand("getAllData").parse(frame));
    }

    @Test
    @DisplayName("getAllData: короткий кадр — null")
    public void parseDataTooShort() {
        assertNull(registry.getCommandList().getCommand("getAllData").parse(new byte[10]));
    }

    @Test
    @DisplayName("getAllData: некорректный заголовок (нет A5 DAT) — null")
    public void parseDataBadHeader() {
        byte[] frame = dataFrame(livePayload(0, 0));
        frame[1] = 0x13;

        assertNull(registry.getCommandList().getCommand("getAllData").parse(frame));
    }

    // ------------------------------------------------------------------
    // getSimpleData: 4 float
    // ------------------------------------------------------------------

    @Test
    @DisplayName("getSimpleData: 4 float — концентрация/температура/влажность/абсорбция")
    public void parseSimpleDataValid() {
        byte[] data = new byte[16];
        System.arraycopy(leFloat(10.0f), 0, data, 0, 4);
        System.arraycopy(leFloat(21.5f), 0, data, 4, 4);
        System.arraycopy(leFloat(45.0f), 0, data, 8, 4);
        System.arraycopy(leFloat(0.125f), 0, data, 12, 4);

        AnswerValues av = registry.getCommandList().getCommand("getSimpleData").parse(dataFrame(data));

        assertNotNull(av);
        assertEquals(4, av.getCounter());
        assertEquals(10.0f, av.getValues()[0]);
        assertEquals("Концентрация (ppm)", av.getUnits()[0]);
        assertEquals(21.5f, av.getValues()[1]);
        assertEquals("Температура (°C)", av.getUnits()[1]);
        assertEquals(45.0f, av.getValues()[2]);
        assertEquals("Влажность (% RH)", av.getUnits()[2]);
        assertEquals(0.125f, av.getValues()[3]);
    }

    @Test
    @DisplayName("getSimpleData: длина блока данных != 16 — null")
    public void parseSimpleDataWrongLength() {
        byte[] frame = dataFrame(new byte[20]); // length-байт 20

        assertNull(registry.getCommandList().getCommand("getSimpleData").parse(frame));
    }

    @Test
    @DisplayName("getSimpleData: короткий кадр — null")
    public void parseSimpleDataTooShort() {
        assertNull(registry.getCommandList().getCommand("getSimpleData").parse(new byte[15]));
    }

    @Test
    @DisplayName("getSimpleData: некорректный заголовок — null")
    public void parseSimpleDataBadHeader() {
        byte[] frame = dataFrame(new byte[16]);
        frame[0] = 0x11;

        assertNull(registry.getCommandList().getCommand("getSimpleData").parse(frame));
    }

    // ------------------------------------------------------------------
    // ACK/NAK (setZero / setConc)
    // ------------------------------------------------------------------

    @Test
    @DisplayName("ACK A5 16 — успех")
    public void parseAck() {
        AnswerValues av = registry.getCommandList().getCommand("setZero")
                .parse(new byte[]{(byte) 0xA5, 0x16});

        assertNotNull(av);
        assertEquals(1.0, av.getValues()[0]);
        assertEquals("Успех", av.getUnits()[0]);
    }

    @Test
    @DisplayName("NAK A5 19 код — ошибка с кодом; без кода — -1")
    public void parseNak() {
        AnswerValues withCode = registry.getCommandList().getCommand("setZero")
                .parse(new byte[]{(byte) 0xA5, 0x19, 0x03});
        assertEquals(-1.0, withCode.getValues()[0]);
        assertTrue(withCode.getUnits()[0].contains("код 3"));

        AnswerValues shortNak = registry.getCommandList().getCommand("setZero")
                .parse(new byte[]{(byte) 0xA5, 0x19});
        assertTrue(shortNak.getUnits()[0].contains("код -1"));
    }

    @Test
    @DisplayName("Неожиданный тип ответа — ошибка")
    public void parseUnexpectedType() {
        AnswerValues av = registry.getCommandList().getCommand("setZero")
                .parse(new byte[]{(byte) 0xA5, 0x50});

        assertEquals(-1.0, av.getValues()[0]);
        assertTrue(av.getUnits()[0].contains("Неожиданный тип"));
    }

    @Test
    @DisplayName("Пустой ответ и ответ без START — ошибки")
    public void parseAckNakBadInput() {
        AnswerValues empty = registry.getCommandList().getCommand("setZero").parse(new byte[0]);
        assertEquals(-1.0, empty.getValues()[0]);

        AnswerValues noStart = registry.getCommandList().getCommand("setZero")
                .parse(new byte[]{0x11, 0x16});
        assertEquals(-1.0, noStart.getValues()[0]);
        assertTrue(noStart.getUnits()[0].contains("Некорректный заголовок"));
    }
}
