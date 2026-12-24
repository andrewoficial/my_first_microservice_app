package org.example.protocols.spbstu.fvd1;

import org.example.protocols.manifest.ManifestSpec;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Манифест-плагин FVD-1: все 13 команд документа «FVD-1_Протокол ASCII»
 * выражены декларативно (5 чтений, 5 записей, 3 действия), ответы разбираются
 * regex'ами манифеста. Сверка с {@link org.example.protocols.spbstu.fvd1.Fvd1CommandRegistry}
 * — Java-реализацией того же протокола.
 */
class Fvd1ManifestTest {

    private final ManifestSpec spec = load();

    private static ManifestSpec load() {
        try {
            return ManifestSpec.load(Path.of("plugins", "fvd1"));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    @DisplayName("все 13 команд документа присутствуют в манифесте")
    void allDocumentCommandsPresent() {
        assertEquals(13, spec.commands().size());
        for (String id : new String[]{"getMode", "getUh", "getUl", "getTh", "getTl",
                "setUh", "setUl", "setTh", "setTl", "setTp",
                "singlePulse", "startSequence", "stop"}) {
            assertTrue(spec.commands().stream().anyMatch(c -> c.id().equals(id)),
                    "нет команды " + id);
        }
    }

    @Test
    @DisplayName("терминатор CRLF, 9600 8N1 (RS-485 по документу)")
    void transport() {
        assertEquals("\r\n", String.valueOf(spec.transport().get("terminator")));
        assertEquals("9600", String.valueOf(spec.transport().get("baud")));
    }

    @Test
    @DisplayName("запросы и ответы совпадают с Java-реестром Fvd1CommandRegistry")
    void matchesJavaRegistry() {
        org.example.protocols.spbstu.fvd1.Fvd1CommandRegistry javaRegistry =
                new org.example.protocols.spbstu.fvd1.Fvd1CommandRegistry();

        // запросы чтений — точные байты
        assertEquals("@RDMD", spec.command("getMode").send());
        assertEquals("@RDUH", spec.command("getUh").send());
        assertEquals("@RDTL", spec.command("getTl").send());
        // записи — шаблоны с аргументом
        assertEquals("@WRUH {uh}", spec.command("setUh").send());
        assertEquals("@WRTP {tp}", spec.command("setTp").send());

        // построенные кадры манифеста == кадры Java-реестра
        for (String[] pair : new String[][]{
                {"getMode", null}, {"getUh", null}, {"getUl", null},
                {"getTh", null}, {"getTl", null},
                {"singlePulse", null}, {"startSequence", null}, {"stop", null}}) {
            String id = pair[0];
            assertEquals(new String(javaRegistry.getCommandList()
                            .getCommand(mapKeyOf(id)).build(java.util.Map.of())),
                    buildWithArgs(spec.command(id)),
                    "кадр " + id);
        }
        // запись с аргументом: @WRUH 6000
        byte[] manifestFrame = spec.command("setUh").send().replace("{uh}", "6000")
                .getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        byte[] javaFrame = javaRegistry.getCommandList().getCommand("@WRUH")
                .build(java.util.Map.of("value", 6000));
        assertEquals(new String(javaFrame), new String(manifestFrame));
    }

    private static String buildWithArgs(ManifestSpec.Command command) {
        return command.send()
                .replace("{uh}", "5000")
                .replace("{ul}", "2500")
                .replace("{th}", "100")
                .replace("{tl}", "50")
                .replace("{tp}", "1000");
    }

    private static String mapKeyOf(String manifestId) {
        return switch (manifestId) {
            case "getMode" -> "@RDMD";
            case "getUh" -> "@RDUH";
            case "getUl" -> "@RDUL";
            case "getTh" -> "@RDTH";
            case "getTl" -> "@RDTL";
            case "singlePulse" -> "@ST1P";
            case "startSequence" -> "@STNP";
            case "stop" -> "@STOP";
            default -> throw new IllegalArgumentException(manifestId);
        };
    }

    @Test
    @DisplayName("опечатка документа: ответ на RDTL принимается и как @RATL, и как @RATH")
    void getTlAcceptsBothAnswerPrefixes() {
        ManifestSpec.Command command = spec.command("getTl");
        assertTrue("2587".matches(valueOf(command.answerRegex(), "@RATL 2587")));
        assertTrue("2587".matches(valueOf(command.answerRegex(), "@RATH 2587")));
    }

    private static String valueOf(String regex, String line) {
        var matcher = java.util.regex.Pattern.compile(regex).matcher(line);
        if (matcher.matches() || matcher.find()) {
            for (int i = 1; i <= matcher.groupCount(); i++) {
                if (matcher.group(i) != null) {
                    return matcher.group(i);
                }
            }
        }
        return "";
    }

    @Test
    @DisplayName("каналы ссылаются на существующие команды и группы")
    void channelSourcesAreConsistent() {
        List<ManifestSpec.Channel> channels = spec.channels();
        assertEquals(5, channels.size());
        for (ManifestSpec.Channel channel : channels) {
            String[] parts = channel.source().split("\\.", 2);
            ManifestSpec.Command command = spec.command(parts[0]);
            assertTrue(command.answerRegex().contains("(?<" + parts[1] + ">"),
                    "канал " + channel.id() + ": нет группы " + parts[1]);
        }
    }

    @Test
    @DisplayName("панель: поля/кнопки/значения/лог по словарю виджетов")
    void panelUsesDictionary() {
        String joined = spec.panel().toString();
        for (String widget : new String[]{"button", "field", "value", "log"}) {
            assertTrue(joined.contains("widget=" + widget), "нет виджета " + widget);
        }
        assertEquals(5, spec.panel().size());
    }
}
