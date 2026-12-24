package org.example.protocols.manifest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.example.protocols.devices.stu.mcps.emulation.McpsDeviceModel;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Манифест STU MCPS против виртуального прибора, без железа. */
class StuMcpsManifestCrossTest {
    private static final int AUTO_OFF_AFTER_MS = 600;

    private final ManifestSpec spec = manifest();

    private static ManifestSpec manifest() {
        try {
            return ManifestSpec.load(Path.of("plugins", "stu-mcps"));
        }
        catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
    private final McpsDeviceModel device = new McpsDeviceModel();

    @AfterEach
    void tearDown() {
        device.shutdown();
    }

    /** Ответ виртуального прибора на команду манифеста (аргументы подставлены). */
    private String deviceAnswer(String commandId, String... substitutions) {
        ManifestSpec.Command command = spec.command(commandId);
        String send = command.send();
        for (int i = 0; i < substitutions.length; i++) {
            send = send.replace("{" + i + "}", substitutions[i]);
        }
        // шаблон манифеста использует {ch}/{dur} — подставляем по порядку полей
        send = send.replace("{ch}", substitutions.length > 0 ? substitutions[0] : "1");
        send = send.replace("{dur}", substitutions.length > 1 ? substitutions[1] : "500");
        String response = device.respond(send);
        assertNotNull(response, "прибор обязан ответить на " + commandId);
        return response;
    }

    private String applyRegex(String commandId, String line) {
        ManifestSpec.Command command = spec.command(commandId);
        Matcher matcher = Pattern.compile(command.answerRegex()).matcher(line.trim());
        assertTrue(matcher.matches() || matcher.find(),
                commandId + ": ответ «" + line + "» не совпал с " + command.answerRegex());
        return matcher.groupCount() > 0 && matcher.groupCount() >= 1
                ? firstGroup(matcher) : line;
    }

    private String firstGroup(Matcher matcher) {
        for (int i = 1; i <= matcher.groupCount(); i++) {
            if (matcher.group(i) != null) {
                return matcher.group(i);
            }
        }
        return "";
    }

    @Test
    @DisplayName("терминатор STU MCPS — CRLF (ключевое отличие от БКС/CR)")
    void terminatorIsCrLf() {
        assertEquals("\r\n", String.valueOf(spec.transport().get("terminator")));
    }

    @Test
    @DisplayName("каждая команда манифеста валидна для виртуального прибора")
    void everyManifestCommandIsValidForDevice() {
        for (ManifestSpec.Command command : spec.commands()) {
            String send = command.send()
                    .replace("{ch}", "1")
                    .replace("{dur}", "100");
            assertNotNull(device.respond(send),
                    "команда " + command.id() + " («" + send + "») должна получать ответ");
        }
    }

    @Test
    @DisplayName("полный цикл: импульс ВКЛ → чтение выхода → биты выходов")
    void pulseThenReadRoundtrip() {
        long now = System.currentTimeMillis();
        assertEquals("@WR1 OK", deviceAnswer("pulseOn", "1", "500"));
        assertTrue(device.isChannelOn(1));

        String readAnswer = device.respond("@RO01");
        String outValue = applyRegex("readOut", readAnswer);
        assertEquals("1", outValue, "после включения выход должен читаться как 1");

        String bitsAnswer = device.respond("@RPOU");
        String bits = applyRegex("readAllOutputs", bitsAnswer);
        assertEquals('1', bits.charAt(0), "первый бит — канал 1");

        device.processAutoOff(now + AUTO_OFF_AFTER_MS);
        assertEquals("0", applyRegex("readOut", device.respond("@RO01")),
                "импульс должен погаснуть");
    }

    @Test
    @DisplayName("режим и входы: ответы модели разбираются манифестом")
    void modeAndInputsParse() {
        assertEquals("Manual", applyRegex("readMode", device.respond("@RDMD")));
        assertEquals("00000000", applyRegex("readInputs", device.respond("@RPIN")));
    }

    @Test
    @DisplayName("каналы манифеста ссылаются на существующие команды и группы")
    void channelSourcesAreConsistent() {
        for (ManifestSpec.Channel channel : spec.channels()) {
            String source = channel.source();
            assertNotNull(source, "канал " + channel.id() + " без source");
            String[] parts = source.split("\\.", 2);
            ManifestSpec.Command command = spec.command(parts[0]);
            String regex = command.answerRegex();
            assertTrue(regex.contains("(?<" + parts[1] + ">"),
                    "канал " + channel.id() + ": в " + command.id()
                            + " нет группы " + parts[1]);
        }
        // и все команды существуют
        List<String> ids = spec.commands().stream().map(ManifestSpec.Command::id).toList();
        for (ManifestSpec.Channel channel : spec.channels()) {
            String commandId = channel.source().split("\\.", 2)[0];
            assertTrue(ids.contains(commandId),
                    "канал " + channel.id() + " ссылается на неизвестную команду");
        }
    }

    @Test
    @DisplayName("панель: словарь виджетов и поля-аргументы {ch}/{dur}")
    void panelUsesDictionaryAndArgs() {
        String joined = spec.panel().toString();
        for (String widget : new String[]{"button", "field", "value", "log"}) {
            assertTrue(joined.contains("widget=" + widget), "нет виджета " + widget);
        }
        assertTrue(joined.contains("{ch}") || joined.contains("ch"), "нет поля канала");
        Map<String, Object> first = spec.panel().get(0);
        assertTrue(String.valueOf(first.get("group")).contains("Управление"));
    }
}
