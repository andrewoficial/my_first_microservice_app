package org.example.gui.plugins.manifest;

import com.fazecast.jSerialComm.SerialPort;
import org.example.protocols.manifest.ManifestSpec;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Сквозной автотест манифест-плагина FVD-1 через пару виртуальных портов
 * com0com (по умолчанию COM40 — прибор, COM41 — слон; настраивается
 * системными свойствами fvd1.device.port / fvd1.host.port).
 *
 * <p>Если пары нет на машине — тест пропускается (assumeTrue), не падает.
 * На стенде с com0com проверяет: транспорт CRLF, разбор ответов regex'ами
 * манифеста, запись с подтверждением, принятие опечатки документа
 * (@RATL/@RATH).</p>
 */
class Fvd1Com0comEndToEndTest {

    private static final String DEVICE_PORT = System.getProperty("fvd1.device.port", "COM40");
    private static final String HOST_PORT = System.getProperty("fvd1.host.port", "COM41");

    private ManifestSpec spec;
    private ManifestSerialLink host;
    private ManifestSerialLink device;
    private final LinkedBlockingQueue<String> received = new LinkedBlockingQueue<>();

    /** Фейковый прибор: хранит значения и отвечает по документу FVD-1. */
    private final Map<String, Integer> deviceState = new LinkedHashMap<>(
            Map.of("UH", 5000, "UL", 2500, "TH", 100, "TL", 50, "TP", 1000));

    @BeforeEach
    void assumeCom0comPairPresent() {
        var names = new java.util.HashSet<String>();
        for (SerialPort port : SerialPort.getCommPorts()) {
            names.add(port.getSystemPortName());
        }
        assumeTrue(names.contains(DEVICE_PORT), DEVICE_PORT + " не найден (нет com0com пары)");
        assumeTrue(names.contains(HOST_PORT), HOST_PORT + " не найден (нет com0com пары)");
    }

    @BeforeEach
    void setUp() throws Exception {
        spec = ManifestSpec.load(Path.of("plugins", "fvd1"));

        device = new ManifestSerialLink();
        device.setTerminator("\r\n");
        device.setOnLine(this::deviceResponds);

        host = new ManifestSerialLink();
        host.setTerminator("\r\n");
        host.setOnLine(received::add);

        assertTrue(device.open(DEVICE_PORT, 9600), "не открылся " + DEVICE_PORT);
        assertTrue(host.open(HOST_PORT, 9600), "не открылся " + HOST_PORT);
    }

    @AfterEach
    void tearDown() {
        if (device != null) {
            device.close();
        }
        if (host != null) {
            host.close();
        }
    }

    /** Ответ фейкового прибора на строку запроса (по документу FVD-1). */
    private void deviceResponds(String line) {
        String[] parts = line.trim().split(" ", 2);
        String cmd = parts[0];
        switch (cmd) {
            case "@RDMD" -> device.send("@RAMD Manual");
            case "@RDUH" -> device.send("@RAUH " + deviceState.get("UH"));
            case "@RDUL" -> device.send("@RAUL " + deviceState.get("UL"));
            case "@RDTH" -> device.send("@RATH " + deviceState.get("TH"));
            // опечатка документа: на RDTL реально отвечает @RATH
            case "@RDTL" -> device.send("@RATH " + deviceState.get("TL"));
            case "@WRUH" -> {
                deviceState.put("UH", Integer.parseInt(parts[1]));
                device.send("@WRUH OK");
            }
            case "@WRUL" -> {
                deviceState.put("UL", Integer.parseInt(parts[1]));
                device.send("@WRUL OK");
            }
            case "@WRTH" -> {
                deviceState.put("TH", Integer.parseInt(parts[1]));
                device.send("@WRTH OK");
            }
            case "@WRTL" -> {
                deviceState.put("TL", Integer.parseInt(parts[1]));
                device.send("@WRTL OK");
            }
            case "@WRTP" -> {
                deviceState.put("TP", Integer.parseInt(parts[1]));
                device.send("@WRTP OK");
            }
            case "@ST1P" -> device.send("@ST1P OK");
            case "@STNP" -> device.send("@STNP OK");
            case "@STOP" -> device.send("@STOP OK");
            default -> { /* неизвестное — молчание */ }
        }
    }

    // ------------------------------------------------------------------
    // Хост-хелперы
    // ------------------------------------------------------------------

    private void sendManifestCommand(String id, String argName, String value) {
        ManifestSpec.Command command = spec.command(id);
        String send = argName == null
                ? command.send()
                : command.send().replace("{" + argName + "}", value);
        host.send(send);
    }

    /** Ждёт строку под answerRegex команды и возвращает именованную группу. */
    private String awaitAnswerGroup(String commandId, long timeoutMs) throws Exception {
        var pattern = java.util.regex.Pattern.compile(spec.command(commandId).answerRegex());
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            String line = received.poll(200, TimeUnit.MILLISECONDS);
            if (line == null) {
                continue;
            }
            var matcher = pattern.matcher(line.trim());
            if (matcher.matches() || matcher.find()) {
                for (int i = 1; i <= matcher.groupCount(); i++) {
                    if (matcher.group(i) != null) {
                        return matcher.group(i);
                    }
                }
                return "";
            }
        }
        throw new AssertionError("ответ на " + commandId + " не пришёл за " + timeoutMs + " мс");
    }

    // ------------------------------------------------------------------
    // Сквозные сценарии
    // ------------------------------------------------------------------

    @Test
    @DisplayName("чтение амплитуды: @RDUH → @RAUH 5000")
    void readUh() throws Exception {
        sendManifestCommand("getUh", null, null);
        assertEquals("5000", awaitAnswerGroup("getUh", 5000));
    }

    @Test
    @DisplayName("запись амплитуды: @WRUH 6000 → @WRUH OK, чтение возвращает 6000")
    void writeThenReadUh() throws Exception {
        sendManifestCommand("setUh", "uh", "6000");
        assertEquals("", awaitAnswerGroup("setUh", 5000)); // ACK без именованной группы
        sendManifestCommand("getUh", null, null);
        assertEquals("6000", awaitAnswerGroup("getUh", 5000));
    }

    @Test
    @DisplayName("опечатка документа: на @RDTL прибор отвечает @RATH — манифест принимает")
    void readTlWithDocumentTypo() throws Exception {
        sendManifestCommand("getTl", null, null);
        assertEquals("50", awaitAnswerGroup("getTl", 5000));
    }

    @Test
    @DisplayName("действие: одиночный импульс → @ST1P OK")
    void singlePulseAction() throws Exception {
        sendManifestCommand("singlePulse", null, null);
        assertEquals("", awaitAnswerGroup("singlePulse", 5000));
    }

    @Test
    @DisplayName("канал удержания: запись 3333 → чтение 3333")
    void ulChannelRoundtrip() throws Exception {
        sendManifestCommand("setUl", "ul", "3333");
        assertEquals("", awaitAnswerGroup("setUl", 5000));
        sendManifestCommand("getUl", null, null);
        assertEquals("3333", awaitAnswerGroup("getUl", 5000));
    }
}
