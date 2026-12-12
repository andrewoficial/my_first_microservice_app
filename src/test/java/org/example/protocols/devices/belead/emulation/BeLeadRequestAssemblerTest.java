package org.example.protocols.devices.belead.emulation;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Characterization сборщика кадров запросов BeLead: кадр хоста всегда 17 байт
 * ({@code A5 CMD id <8 данных> 10 1F <4 CS>}), данные могут содержать пару
 * {@code 10 1F} — наивный поиск маркера резал бы кадр раньше времени.
 * Отдельно — длинный кадр записи конфигурации (301 байт, payload полубайтами)
 * и структурная валидация ({@link BeLeadRequestAssembler#looksLikeHostFrame}).
 */
class BeLeadRequestAssemblerTest {

    private static final int START = 0xA5;
    private static final int RD = 0x13;
    private static final int WR = 0x15;
    private static final int DLE = 0x10;
    private static final int EOF = 0x1F;

    private final BeLeadRequestAssembler assembler = new BeLeadRequestAssembler();

    /** Валидный короткий кадр: A5 CMD id <8 данных> 10 1F <4 CS>. */
    private static byte[] shortFrame(int cmd, int id) {
        byte[] frame = new byte[BeLeadRequestAssembler.HOST_FRAME_LENGTH];
        frame[0] = (byte) START;
        frame[1] = (byte) cmd;
        frame[2] = (byte) id;
        for (int i = 3; i <= 10; i++) {
            frame[i] = (byte) (0x30 + i); // данные, в т.ч. байты > 0x0F
        }
        frame[11] = (byte) DLE;
        frame[12] = (byte) EOF;
        frame[13] = 1;
        frame[14] = 2;
        frame[15] = 3;
        frame[16] = 4;
        return frame;
    }

    @Test
    @DisplayName("целый кадр одним куском → один кадр на выходе")
    void singleFrameInOneChunk() {
        byte[] frame = shortFrame(RD, 1);
        List<byte[]> frames = assembler.feed(frame);
        assertEquals(1, frames.size());
        assertArrayEquals(frame, frames.get(0));
    }

    @Test
    @DisplayName("кадр, разрезанный на байты, собирается целиком")
    void frameArrivesByteByByte() {
        byte[] frame = shortFrame(RD, 2);
        List<byte[]> last = List.of();
        for (byte b : frame) {
            last = assembler.feed(new byte[]{b});
        }
        assertEquals(1, last.size());
        assertArrayEquals(frame, last.get(0));
    }

    @Test
    @DisplayName("мусор перед кадром отбрасывается")
    void garbageBeforeFrameIsSkipped() {
        byte[] garbage = {0x00, 0x55, 0x77, (byte) 0xC3};
        byte[] frame = shortFrame(WR, 5);
        byte[] chunk = new byte[garbage.length + frame.length];
        System.arraycopy(garbage, 0, chunk, 0, garbage.length);
        System.arraycopy(frame, 0, chunk, garbage.length, frame.length);

        List<byte[]> frames = assembler.feed(chunk);
        assertEquals(1, frames.size());
        assertArrayEquals(frame, frames.get(0));
    }

    @Test
    @DisplayName("данные с парой 10 1F внутри не режут кадр: маркер ищется только на 11/12")
    void dataWithMarkerInsideStaysWhole() {
        byte[] frame = shortFrame(RD, 7);
        frame[5] = (byte) DLE; // маркерная пара внутри данных
        frame[6] = (byte) EOF;
        List<byte[]> frames = assembler.feed(frame);
        assertEquals(1, frames.size());
        assertArrayEquals(frame, frames.get(0));
    }

    @Test
    @DisplayName("два кадра подряд за один кусок → два кадра")
    void twoFramesInOneChunk() {
        byte[] first = shortFrame(RD, 1);
        byte[] second = shortFrame(WR, 2);
        byte[] chunk = new byte[first.length + second.length];
        System.arraycopy(first, 0, chunk, 0, first.length);
        System.arraycopy(second, 0, chunk, first.length, second.length);

        List<byte[]> frames = assembler.feed(chunk);
        assertEquals(2, frames.size());
        assertArrayEquals(first, frames.get(0));
        assertArrayEquals(second, frames.get(1));
    }

    @Test
    @DisplayName("незавершённый кадр не отдаётся до прихода остатка")
    void partialFrameWaits() {
        byte[] frame = shortFrame(RD, 3);
        byte[] partial = new byte[10]; // меньше 17
        System.arraycopy(frame, 0, partial, 0, 10);

        assertTrue(assembler.feed(partial).isEmpty());
        byte[] rest = new byte[frame.length - 10];
        System.arraycopy(frame, 10, rest, 0, rest.length);
        List<byte[]> frames = assembler.feed(rest);
        assertEquals(1, frames.size());
        assertArrayEquals(frame, frames.get(0));
    }

    @Test
    @DisplayName("кадр с неверным типом команды пропускается байт за байтом")
    void invalidStructureSkipped() {
        byte[] broken = new byte[BeLeadRequestAssembler.HOST_FRAME_LENGTH];
        broken[0] = (byte) START;
        broken[1] = 0x42; // не RD и не WR
        broken[11] = (byte) DLE;
        broken[12] = (byte) EOF;
        byte[] good = shortFrame(RD, 4);

        byte[] chunk = new byte[broken.length + good.length];
        System.arraycopy(broken, 0, chunk, 0, broken.length);
        System.arraycopy(good, 0, chunk, broken.length, good.length);

        List<byte[]> frames = assembler.feed(chunk);
        assertEquals(1, frames.size());
        assertArrayEquals(good, frames.get(0));
    }

    @Test
    @DisplayName("looksLikeHostFrame: структурные проверки")
    void looksLikeHostFrameChecks() {
        byte[] frame = shortFrame(RD, 1);
        assertTrue(BeLeadRequestAssembler.looksLikeHostFrame(frame));

        frame[0] = 0x55; // не START
        assertFalse(BeLeadRequestAssembler.looksLikeHostFrame(frame));

        frame = shortFrame(RD, 1);
        frame[1] = 0x42; // не RD и не WR
        assertFalse(BeLeadRequestAssembler.looksLikeHostFrame(frame));

        frame = shortFrame(RD, 1);
        frame[11] = 0x11; // не DLE
        assertFalse(BeLeadRequestAssembler.looksLikeHostFrame(frame));

        assertFalse(BeLeadRequestAssembler.looksLikeHostFrame(
                java.util.Arrays.copyOf(frame, 16))); // короткий массив
        assertFalse(BeLeadRequestAssembler.looksLikeHostFrame(null));
    }

    @Test
    @DisplayName("reset очищает недособранный буфер")
    void resetClearsBuffer() {
        byte[] partial = new byte[10];
        partial[0] = (byte) START;
        assembler.feed(partial);
        assembler.reset();
        byte[] frame = shortFrame(RD, 9);
        List<byte[]> frames = assembler.feed(frame);
        assertEquals(1, frames.size());
        assertArrayEquals(frame, frames.get(0));
    }

    @Test
    @DisplayName("пустой и null-кусок не ломают состояние")
    void emptyAndNullChunks() {
        assertTrue(assembler.feed(new byte[0]).isEmpty());
        assertTrue(assembler.feed(null).isEmpty());
        byte[] frame = shortFrame(WR, 6);
        List<byte[]> frames = assembler.feed(frame);
        assertEquals(1, frames.size());
    }

    @Test
    @DisplayName("длинный кадр записи (301 байт, payload полубайтами) распознаётся")
    void longWriteFrame() {
        byte[] frame = new byte[BeLeadRequestAssembler.HOST_LONG_WRITE_FRAME_LENGTH];
        frame[0] = (byte) START;
        frame[1] = (byte) WR;
        frame[2] = 1;
        for (int i = 3; i <= 294; i++) {
            frame[i] = (byte) (i % 0x10); // payload — полубайты
        }
        frame[295] = (byte) DLE;
        frame[296] = (byte) EOF;
        frame[297] = 1;
        frame[298] = 2;
        frame[299] = 3;
        frame[300] = 4;

        assertTrue(BeLeadRequestAssembler.looksLikeLongWriteFrame(frame));
        List<byte[]> frames = assembler.feed(frame);
        assertEquals(1, frames.size());
        assertEquals(BeLeadRequestAssembler.HOST_LONG_WRITE_FRAME_LENGTH,
                frames.get(0).length);
    }

    @Test
    @DisplayName("незавершённый длинный кадр ждёт остаток, не отдавая короткий")
    void longWriteFrameWaitsForTail() {
        byte[] head = new byte[150];
        head[0] = (byte) START;
        head[1] = (byte) WR;
        for (int i = 3; i < 150; i++) {
            head[i] = (byte) (i % 0x10);
        }
        // первый кусок: длинный кадр без хвоста → ничего не отдаётся
        assertTrue(assembler.feed(head).isEmpty());

        // хвост: остаток до 301 байта + маркер + CS
        byte[] tail = new byte[BeLeadRequestAssembler.HOST_LONG_WRITE_FRAME_LENGTH - 150];
        for (int i = 0; i < tail.length - 6; i++) {
            tail[i] = (byte) (i % 0x10);
        }
        tail[tail.length - 6] = (byte) DLE;
        tail[tail.length - 5] = (byte) EOF;
        List<byte[]> frames = assembler.feed(tail);
        assertEquals(1, frames.size());
        assertEquals(BeLeadRequestAssembler.HOST_LONG_WRITE_FRAME_LENGTH,
                frames.get(0).length);
    }

    @Test
    @DisplayName("структура констант протокола BeLead не менялась")
    void protocolConstantsStable() {
        assertEquals(START, BeLeadResponder.START);
        assertEquals(RD, BeLeadResponder.RD);
        assertEquals(WR, BeLeadResponder.WR);
        assertEquals(DLE, BeLeadResponder.DLE);
        assertEquals(EOF, BeLeadResponder.EOF);
    }
}
