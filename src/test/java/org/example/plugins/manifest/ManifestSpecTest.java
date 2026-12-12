package org.example.plugins.manifest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Разбор пилотного манифеста plugins/bks/plugin.yaml. */
class ManifestSpecTest {
    private static final int COMMAND_COUNT = 5;
    private static final int REPEAT_MS = 2000;
    private static final int CHANNEL_COUNT = 4;
    private static final int PANEL_SIZE = 4;

    private final Path folder = Path.of("plugins", "bks");

    @Test
    @DisplayName("манифест пилота разбирается: identity, транспорт, команды")
    void loadsBksPilot() throws Exception {
        ManifestSpec spec = ManifestSpec.load(folder);

        assertEquals("BKS", spec.id());
        assertEquals("0.1.0-pilot", spec.version());
        assertEquals("9600", String.valueOf(spec.transport().get("baud")));
        // терминатор БКС — CR (не CRLF); YAML "\r" парсится в настоящий CR
        assertEquals("\r", String.valueOf(spec.transport().get("terminator")));

        assertEquals(COMMAND_COUNT, spec.commands().size());

        ManifestSpec.Command readValve = spec.command("readValve");
        assertEquals("&V?", readValve.send());
        assertEquals("@V(?<valve>\\d)", readValve.answerRegex());

        ManifestSpec.Command setFlow = spec.command("setFlow");
        assertEquals("&S{flow}", setFlow.send());
        assertEquals(REPEAT_MS, spec.command("readFact").repeatMs(), "авто-опрос факта");
        assertNull(spec.command("readValve").repeatMs(), "readValve не должен повторяться по умолчанию");
        assertEquals("@S(?<setFlow>\\d+)", setFlow.answerRegex());
    }

    @Test
    @DisplayName("каналы: источник = команда.именованная группа, единицы на месте")
    void channelsWithSources() throws Exception {
        ManifestSpec spec = ManifestSpec.load(folder);

        assertEquals(CHANNEL_COUNT, spec.channels().size());
        ManifestSpec.Channel factFlow = spec.channels().get(2);
        assertEquals("factFlow", factFlow.id());
        assertEquals("мл/мин", factFlow.unit());
        assertEquals("readFact.factFlow", factFlow.source());
        assertTrue(factFlow.numeric());
    }

    @Test
    @DisplayName("панель: группы, виджеты словаря и прямые send'ы на кнопках")
    void panelWidgets() throws Exception {
        ManifestSpec spec = ManifestSpec.load(folder);

        assertEquals(PANEL_SIZE, spec.panel().size());
        String joined = spec.panel().toString();
        for (String widget : new String[]{"toggle", "button", "field", "value", "gauge", "log"}) {
            assertTrue(joined.contains("widget=" + widget), "нет виджета " + widget);
        }
        // прямые команды на кнопках (send без раздела commands)
        assertTrue(joined.contains("send=&V0"), "клапан должен отправлять send напрямую");
    }

    @Test
    @DisplayName("чужая команда — понятная ошибка")
    void unknownCommandFailsClearly() throws Exception {
        ManifestSpec spec = ManifestSpec.load(folder);
        assertThrows(IllegalArgumentException.class, () -> spec.command("nope"));
    }
}
