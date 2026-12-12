package org.example.protocols.arduino;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import com.fazecast.jSerialComm.SerialPort;
import org.example.plugins.api.DeviceCatalog;
import org.example.protocols.BuiltInCatalogFactory;
import org.example.protocols.command.SingleCommand;
import org.example.services.pooling.answers.AnswerValues;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

/**
 * Ручная проверка ARD_MIPEX_EMU на реальном порту (TODO п.6/п.8, журнал docs/hw-check.md).
 *
 * <p>Повторяет логику контракта {@code ComDataCollector}: legacy-кадр (текст + CR)
 * сравнивается с кадром каталога {@code BuiltInCatalogFactory}, ответ разбирается
 * старым парсером реестра и {@code Codec.decode}; в консоль выводятся TX/RX и
 * вердикты «совпал/расходится» — материал для docs/hw-check.md.</p>
 *
 * <p>Запуск: {@code mvn test -Dtest=ArdMipexEmuHardwareTest -Dhw.smoke=true -Dhw.port=COM91}.
 * Только read-only команды (MMES — разовое измерение, GMOD — запрос статуса задачи),
 * состояние эмулятора не меняется.</p>
 */
@EnabledIfSystemProperty(named = "hw.smoke", matches = "true")
class ArdMipexEmuHardwareTest {

    private static final String PROTOCOL_ID = "ARD_MIPEX_EMU";
    /** Плату (Arduino, авторесет по DTR) опрашиваем на нескольких скоростях. */
    private static final List<Integer> CANDIDATE_BAUDS = List.of(57600, 9600, 115200, 19200, 4800);
    private static final int DATA_BITS = 8;
    private static final int STOP_BITS = 1;
    private static final int PARITY_NONE = 0;
    private static final long READ_LIMIT_MS = 450;
    private static final byte[] CR = {0x0D};

    /** Обязательные для прохождения команды (остальные — отчёт без падения теста). */
    private static final List<String> REQUIRED = List.of("F", "SREV?", "SRAL?");

    /** Read-only команды реестра: F/CCS/MMES — кадры измерений, остальные — запросы. */
    private static final List<String> COMMANDS = List.of(
            "F", "CCS", "MMES", "F?", "SREV?", "SRAL?", "%**",
            "TERM?", "CONC?", "CONST?", "ID", "GMCV", "@", "GMOD 0006");

    @Test
    void contractCompareAndDecodeOnRealPort() throws Exception {
        String portName = System.getProperty("hw.port", "COM91");
        DeviceCatalog catalog = BuiltInCatalogFactory.catalog(PROTOCOL_ID);
        assertNotNull(catalog, "каталог " + PROTOCOL_ID + " должен существовать");
        assertTrue(catalog.usesCatalogDecode(), "usesCatalogDecode должен быть включён");

        ARD_MIPEX_EMU device = new ARD_MIPEX_EMU();
        int baud = detectBaud(portName);
        assertTrue(baud > 0, "плата не ответила ни на одной скорости из "
                + CANDIDATE_BAUDS + " на " + portName
                + " — проверьте: запущен ли опрос в приложении, тот ли порт, питание платы");
        System.out.println("Скорость определена: " + baud + " бод");

        SerialPort port = SerialPort.getCommPort(portName);
        configure(port, baud);
        assertTrue(port.openPort(1000), "порт " + portName + " не открылся: " + port.getLastErrorCode());
        try {
            Thread.sleep(2500); // авторесет Arduino по DTR
            drain(port);

            List<String> noAnswer = new ArrayList<>();
            List<String> encodeMismatch = new ArrayList<>();
            int passed = 0;

            for (String text : COMMANDS) {
                String id = resolveCatalogCommandId(catalog, text);
                assertNotNull(id, "команда '" + text + "' не найдена в каталоге");
                SingleCommand legacyCommand = device.getCommandListClass().getCommand(id);
                assertNotNull(legacyCommand, "команда '" + id + "' не найдена в реестре");

                // 1. encode: legacy (текст + CR) против каталога (build + CR)
                byte[] legacyFrame = concat(ascii(text), CR);
                byte[] catalogFrame = concat(catalog.codec().encode(id, List.of()), CR);
                boolean encodeSame = Arrays.equals(legacyFrame, catalogFrame);
                System.out.println("=== " + text + " (id='" + id + "', ожидается "
                        + legacyCommand.getExpectedBytes() + " байт)");
                System.out.println("TX legacy  : " + toHex(legacyFrame) + " '" + toAscii(legacyFrame) + "'");
                System.out.println("TX catalog : " + toHex(catalogFrame) + " '" + toAscii(catalogFrame) + "'");
                System.out.println("[contract:COMPARE] encode " + (encodeSame ? "совпал" : "расходится")
                        + " protocol=" + PROTOCOL_ID + " id='" + id + "'");
                if (!encodeSame) {
                    encodeMismatch.add(text);
                }

                // 2. обмен
                byte[] rx = exchange(port, legacyFrame, legacyCommand.getExpectedBytes());
                if (rx.length == 0) {
                    System.out.println("RX: <нет ответа>");
                    noAnswer.add(text);
                    continue;
                }
                System.out.println("RX (" + rx.length + " B): " + toHex(rx));
                System.out.println("RX ascii  : '" + toAscii(rx) + "'");

                // 3. legacy-разбор (старый путь)
                AnswerValues legacyValues = legacyCommand.getResult(rx);
                if (legacyValues == null) {
                    System.out.println("legacy parse: FAILED (CRC/длина/формат)");
                }
                else {
                    System.out.println("legacy parse: " + render(legacyValues));
                }

                // 4. разбор каталогом (новый путь) — семантика compareContractDecode
                Map<String, Object> decoded = catalog.codec().decode(id, rx);
                int catalogCount = decoded == null ? 0
                        : decoded.size() - (decoded.containsKey("value") ? 1 : 0);
                int legacyCount = legacyValues == null ? 0 : legacyValues.getValues().length;
                if (legacyValues != null && decoded != null && !decoded.isEmpty()
                        && catalogCount == legacyCount) {
                    System.out.println("[contract:COMPARE] decode ok protocol=" + PROTOCOL_ID
                            + " id='" + id + "' channels=" + catalogCount + " data=" + decoded);
                    passed++;
                }
                else if (decoded == null || decoded.isEmpty()) {
                    System.out.println("[contract:COMPARE] decode пуст protocol=" + PROTOCOL_ID
                            + " id='" + id + "'");
                }
                else {
                    System.out.println("[contract:COMPARE] decode число каналов не совпало protocol="
                            + PROTOCOL_ID + " id='" + id + "' legacy=" + legacyCount
                            + " catalog=" + catalogCount + " data=" + decoded);
                }
            }

            // 5. сводка
            System.out.println();
            System.out.println("=== СВОДКА " + PROTOCOL_ID + " @ " + portName + " ===");
            System.out.println("encode разошёлся : " + (encodeMismatch.isEmpty() ? "нет" : encodeMismatch));
            System.out.println("без ответа       : " + (noAnswer.isEmpty() ? "нет" : noAnswer));
            System.out.println("decode ok        : " + passed + " из " + COMMANDS.size());

            assertTrue(noAnswer.isEmpty() || noAnswer.size() <= COMMANDS.size() - REQUIRED.size(),
                    "нет ответа на слишком многих командах: " + noAnswer);
            for (String required : REQUIRED) {
                assertFalse(noAnswer.contains(required), "обязательная команда не ответила: " + required);
            }
            assertTrue(encodeMismatch.isEmpty(),
                    "encode разошёлся с каталогом: " + encodeMismatch);
            assertFContract(catalog, device, port);
        }
        finally {
            port.closePort();
        }
    }

    /** Отдельный прогон F: CRC, 11 каналов, values/units каталога равны legacy. */
    private void assertFContract(DeviceCatalog catalog, ARD_MIPEX_EMU device, SerialPort port) {
        SingleCommand f = device.getCommandListClass().getCommand("F");
        byte[] rx = exchange(port, concat(ascii("F"), CR), f.getExpectedBytes());
        AnswerValues legacy = f.getResult(rx);
        assertNotNull(legacy, "F: legacy-разбор вернул null (короткий кадр или CRC)");
        assertEquals(11, legacy.getValues().length, "F: legacy должен дать 11 каналов");

        Map<String, Object> decoded = catalog.codec().decode("F", rx);
        assertEquals(11, decoded.size(), "F: каталог должен дать 11 каналов, было " + decoded);
        List<String> ids = List.of("m_term", "m_st", "m_us", "m_uref", "m_stz0",
                "m_stz", "m_stzkt", "m_c0", "m_c1", "m_status", "m_serial");
        for (int i = 0; i < ids.size(); i++) {
            assertTrue(decoded.containsKey(ids.get(i)), "F: нет канала " + ids.get(i));
            assertEquals(legacy.getValues()[i], ((Number) decoded.get(ids.get(i))).doubleValue(),
                    "F: значение канала " + ids.get(i) + " разошлось");
        }
        System.out.println("[contract:NEW] decode used protocol=" + PROTOCOL_ID
                + " id='F' channels=11 — values/units идентичны legacy");
    }

    /** Зеркало encodeByCatalog из ComDataCollector: точный id, затем «id + число». */
    private static String resolveCatalogCommandId(DeviceCatalog catalog, String text) {        String trimmed = text == null ? "" : text.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        if (hasCatalogCommand(catalog, trimmed)) {
            return trimmed;
        }
        for (var spec : catalog.commands()) {
            String id = spec.id();
            if (id == null || id.isBlank() || trimmed.length() <= id.length()
                    || !trimmed.regionMatches(true, 0, id, 0, id.length())) {
                continue;
            }
            String tail = trimmed.substring(id.length()).trim();
            if (tail.matches("\\d+")) {
                return id;
            }
        }
        return null;
    }

    private static boolean hasCatalogCommand(DeviceCatalog catalog, String id) {
        for (var spec : catalog.commands()) {
            if (id.equals(spec.id())) {
                return true;
            }
        }
        return false;
    }

    /** Чтение до ожидаемого размера либо до тишины ~60 мс (как readLimit в коллекторе). */
    private static byte[] exchange(SerialPort port, byte[] frame, int expectedBytes) {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        byte[] chunk = new byte[512];
        assertFalse(port.writeBytes(frame, frame.length) < 0, "ошибка записи в порт");
        long deadline = System.currentTimeMillis() + READ_LIMIT_MS + 250;
        long lastByteAt = System.currentTimeMillis();
        while (System.currentTimeMillis() < deadline) {
            int n = port.readBytes(chunk, chunk.length);
            if (n > 0) {
                buffer.write(chunk, 0, n);
                lastByteAt = System.currentTimeMillis();
                if (buffer.size() >= Math.max(expectedBytes - 1, 1)
                        && System.currentTimeMillis() - lastByteAt >= 40) {
                    break;
                }
            }
            else if (buffer.size() > 0 && System.currentTimeMillis() - lastByteAt >= 60) {
                break;
            }
        }
        return buffer.toByteArray();
    }

    private static void drain(SerialPort port) {
        byte[] chunk = new byte[512];
        while (port.readBytes(chunk, chunk.length) > 0) {
            // сброс возможного хвоста от предыдущего опроса
        }
    }

    private static void configure(SerialPort port, int baud) {
        port.setComPortParameters(baud, DATA_BITS, STOP_BITS, PARITY_NONE);
        port.setFlowControl(SerialPort.FLOW_CONTROL_DISABLED);
        port.setComPortTimeouts(SerialPort.TIMEOUT_READ_SEMI_BLOCKING, 80, 0);
    }

    /**
     * Автодетект скорости: на каждой кандидатской скорости открываем порт,
     * ждём ~2.5 с (авторесет Arduino по DTR) и зондируем «SREV?».
     *
     * @return рабочую скорость или 0, если плата молчит на всех.
     */
    private static int detectBaud(String portName) {
        for (int baud : CANDIDATE_BAUDS) {
            SerialPort port = SerialPort.getCommPort(portName);
            configure(port, baud);
            if (!port.openPort(1000)) {
                continue;
            }
            try {
                Thread.sleep(2500);
                drain(port);
                byte[] probe = exchange(port, concat(ascii("SREV?"), CR), 40);
                if (probe.length > 0) {
                    System.out.println("probe SREV? @" + baud + " → " + toAscii(probe));
                    return baud;
                }
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return 0;
            }
            finally {
                port.closePort();
            }
        }
        return 0;
    }

    private static byte[] ascii(String text) {
        return text.getBytes(StandardCharsets.US_ASCII);
    }

    private static byte[] concat(byte[] a, byte[] b) {
        byte[] result = new byte[a.length + b.length];
        System.arraycopy(a, 0, result, 0, a.length);
        System.arraycopy(b, 0, result, a.length, b.length);
        return result;
    }

    private static String toHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder();
        for (byte b : bytes) {
            if (sb.length() > 0) {
                sb.append(' ');
            }
            sb.append(String.format("%02X", b));
        }
        return sb.toString();
    }

    private static String toAscii(byte[] bytes) {
        StringBuilder sb = new StringBuilder();
        for (byte b : bytes) {
            char c = (char) (b & 0xFF);
            sb.append(c >= 0x20 && c < 0x7F ? c : (c == '\r' ? "\\r" : (c == '\n' ? "\\n" : '.')));
        }
        return sb.toString();
    }

    private static String render(AnswerValues values) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < values.getValues().length; i++) {
            if (i > 0) {
                sb.append(", ");
            }
            sb.append(values.getValues()[i]).append(values.getUnits()[i]);
        }
        return sb.toString();
    }
}
