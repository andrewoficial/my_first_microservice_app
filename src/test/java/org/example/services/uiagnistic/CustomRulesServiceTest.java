package org.example.services.uiagnistic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicInteger;

import org.example.services.pooling.answers.AnswerStorage;
import org.example.services.pooling.behavior.algorythms.RuleStorage;
import org.example.services.pooling.behavior.algorythms.serial.ComRule;
import org.example.services.pooling.behavior.algorythms.serial.RuleType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Сценарий окна «Пользовательские правила» без Swing и без записи в {@code rules/}.
 */
class CustomRulesServiceTest {
    private static final long L_1000 = 1000L;
    private static final int N_24 = 24;
    private static final int N_3 = 3;
    private static final int N_4 = 4;
    private static final int N_41 = 41;
    private static final int N_42 = 42;
    private static final int N_7 = 7;
    private static final int N_8 = 8;

    private AnswerStorage answers;
    private ConcurrentLinkedQueue<Integer> clients;
    private CustomRulesService service;
    private AtomicInteger saves;

    private Map<String, ComRule> savedRules;
    private Map<Integer, List<ComRule>> savedBounds;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void isolateStorage() throws Exception {
        savedRules = new HashMap<>((Map<String, ComRule>) staticMap("ruleStorage"));
        savedBounds = new HashMap<>((Map<Integer, List<ComRule>>) staticMap("comRules"));
        staticMap("ruleStorage").clear();
        staticMap("comRules").clear();

        answers = mock(AnswerStorage.class);
        clients = new ConcurrentLinkedQueue<>();
        when(answers.getClientsList()).thenReturn(clients);
        saves = new AtomicInteger();
        service = new CustomRulesService(answers) {
            @Override
            protected void saveRules() {
                saves.incrementAndGet();
            }
        };
    }

    @AfterEach
    @SuppressWarnings("unchecked")
    void restoreStorage() throws Exception {
        ConcurrentMap<String, ComRule> rules = (ConcurrentMap<String, ComRule>) staticMap("ruleStorage");
        ConcurrentMap<Integer, List<ComRule>> bounds =
                (ConcurrentMap<Integer, List<ComRule>>) staticMap("comRules");
        rules.clear();
        bounds.clear();
        rules.putAll(savedRules);
        bounds.putAll(savedBounds);
    }

    @Test
    @DisplayName("шаблоны — все RuleType, подпись как toString окна")
    void templatesMatchRuleType() {
        List<CustomRulesService.Template> templates = service.snapshot().templates();

        assertEquals(RuleType.values().length, templates.size());
        assertEquals("OWON_VOLTAGE_LINEAR", templates.get(0).id());
        assertEquals("Линейное изменение напряжения (Owon)", templates.get(0).title());
        assertEquals("Обнуление MIPEX", templates.get(2).title());
    }

    @Test
    @DisplayName("поля OWON: имена, тип, границы; неизвестный шаблон — ошибка")
    void fieldsOfLinearRule() {
        List<CustomRulesService.FieldSpec> fields = service.fields("OWON_VOLTAGE_LINEAR");

        assertEquals("Start Voltage", fields.get(0).name());
        assertEquals("FLOAT", fields.get(0).type());
        assertEquals(0, fields.get(0).min());
        assertEquals(N_24, fields.get(0).max());
        assertEquals("Interval (ms)", fields.get(N_3).name());
        assertEquals("INT", fields.get(N_3).type());
        assertEquals("Rule description", fields.get(N_4).name());
        assertThrows(IllegalArgumentException.class, () -> service.fields("NO_SUCH"));
        assertThrows(IllegalArgumentException.class, () -> service.fields(" "));
    }

    @Test
    @DisplayName("создание линейного правила пишет подпись окна и сохраняет каталог")
    void createLinearRule() {
        CustomRulesService.RuleRow created = service.create("OWON_VOLTAGE_LINEAR", Map.of(
                "Start Voltage", "1",
                "End Voltage", "5",
                "Step", "0.5",
                "Interval (ms)", "1000",
                "Rule description", "лестница"));

        assertEquals(1, saves.get());
        assertTrue(created.label().startsWith("0. Описание: лестница id: "));
        assertTrue(created.label().contains(" периодичность: 1000 протокол: OWON_SPE3051"));
        assertEquals("лестница", created.description());
        assertEquals(L_1000, created.delayMs());
        assertEquals("OWON_SPE3051", created.protocol());
        assertEquals(created.label(), service.snapshot().rules().get(0).label());
    }

    @Test
    @DisplayName("битое число и пустой шаблон не сохраняют правило")
    void createRejectsBadValues() {
        assertThrows(IllegalArgumentException.class, () -> service.create("OWON_VOLTAGE_LINEAR", Map.of(
                "Start Voltage", "нет",
                "End Voltage", "5",
                "Step", "0.5",
                "Interval (ms)", "1000",
                "Rule description", "x")));
        assertThrows(IllegalArgumentException.class, () -> service.create(null, Map.of()));

        assertEquals(0, saves.get());
        assertTrue(service.snapshot().rules().isEmpty());
    }

    @Test
    @DisplayName("вкладки подписываются devN (id) и не копятся при повторном снимке")
    void clientsLabeledOnce() {
        clients.add(N_41);
        clients.add(N_42);

        CustomRulesService.Snapshot first = service.snapshot();
        CustomRulesService.Snapshot second = service.snapshot();

        assertEquals(List.of(
                new CustomRulesService.ClientRow(0, N_41, "dev1 (id:41)"),
                new CustomRulesService.ClientRow(1, N_42, "dev2 (id:42)")), first.clients());
        assertEquals(first.clients(), second.clients());
        assertTrue(new CustomRulesService(null).snapshot().clients().isEmpty());
    }

    @Test
    @DisplayName("связка идёт по индексам списков; подпись пары как в окне")
    void bindAndUnbindByIndex() {
        clients.add(N_41);
        CustomRulesService.RuleRow created = service.create("MIPEX_ZEROING", Map.of());
        service.bind(0, 0);

        CustomRulesService.PairRow pair = service.snapshot().pairs().get(0);
        assertEquals(N_41, pair.clientId());
        assertEquals(created.id(), pair.ruleId());
        assertEquals(N_41 + " приписан правилу " + created.id() + ")", pair.label());

        service.unbind(0, 0);
        assertTrue(service.snapshot().pairs().isEmpty());
    }

    @Test
    @DisplayName("unbindPair снимает конкретную связку; пустой выбор — ошибка")
    void unbindPairByIdentity() {
        clients.add(N_7);
        clients.add(N_8);
        CustomRulesService.RuleRow created = service.create("MIPEX_ZEROING", Map.of());
        service.bind(0, 0);
        service.bind(1, 0);

        service.unbindPair(N_7, created.id());

        List<CustomRulesService.PairRow> pairs = service.snapshot().pairs();
        assertEquals(1, pairs.size());
        assertEquals(N_8, pairs.get(0).clientId());
        assertThrows(IllegalArgumentException.class, () -> service.unbindPair(N_8, " "));
        assertThrows(IllegalArgumentException.class, () -> service.unbindPair(N_8, "missing"));
        assertThrows(IllegalArgumentException.class, () -> service.bind(-1, 0));
        assertThrows(IllegalArgumentException.class, () -> service.unbind(0, N_3));
    }

    private static ConcurrentMap<?, ?> staticMap(String name) throws Exception {
        Field field = RuleStorage.class.getDeclaredField(name);
        field.setAccessible(true);
        return (ConcurrentMap<?, ?>) field.get(null);
    }
}
