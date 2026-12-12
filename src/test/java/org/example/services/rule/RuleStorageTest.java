package org.example.services.rule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentMap;

import org.example.services.pooling.behavior.algorythms.RuleStorage;
import org.example.services.pooling.behavior.algorythms.serial.ComRule;
import org.example.services.rule.RuleTestFixtures.StubRule;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Characterization-тесты {@link RuleStorage} без записи на диск.
 *
 * <p>Статические карты на время теста очищаются и восстанавливаются: в каталоге
 * {@code rules/} лежат пользовательские файлы, поэтому saveRulesToDisk в тестах
 * не вызывается).</p>
 */
class RuleStorageTest {
    private static final int N_11 = 11;
    private static final int N_12 = 12;
    private static final int N_13 = 13;
    private static final int N_14 = 14;
    private static final int N_15 = 15;
    private static final int N_21 = 21;
    private static final int N_22 = 22;
    private static final int N_23 = 23;
    private static final int N_999 = 999;

    private final RuleStorage storage = RuleStorage.getInstance();

    private Map<String, ComRule> savedRules;
    private Map<Integer, List<ComRule>> savedBounds;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void isolateStaticState() throws Exception {
        savedRules = new HashMap<>((Map<String, ComRule>) staticMap("ruleStorage"));
        savedBounds = new HashMap<>((Map<Integer, List<ComRule>>) staticMap("comRules"));
        staticMap("ruleStorage").clear();
        staticMap("comRules").clear();
    }

    @AfterEach
    @SuppressWarnings("unchecked")
    void restoreStaticState() throws Exception {
        ConcurrentMap<String, ComRule> rules = (ConcurrentMap<String, ComRule>) staticMap("ruleStorage");
        ConcurrentMap<Integer, List<ComRule>> bounds =
                (ConcurrentMap<Integer, List<ComRule>>) staticMap("comRules");
        rules.clear();
        bounds.clear();
        rules.putAll(savedRules);
        bounds.putAll(savedBounds);
    }

    private static ConcurrentMap<?, ?> staticMap(String name) throws Exception {
        Field field = RuleStorage.class.getDeclaredField(name);
        field.setAccessible(true);
        return (ConcurrentMap<?, ?>) field.get(null);
    }

    private static ComRule rule(String id) {
        return new StubRule() {
            @Override
            public String getRuleId() {
                return id;
            }

            @Override
            public String getDescription() {
                return "rule " + id;
            }
        };
    }

    @Test
    @DisplayName("getInstance: RuleStorage — синглтон")
    void getInstanceIsSingleton() {
        assertSame(storage, RuleStorage.getInstance());
    }

    @Test
    @DisplayName("addRule: правило появляется в getAllRules")
    void addRuleAddsToGlobalStorage() {
        ComRule rule = rule("rule-A");

        storage.addRule(rule);

        assertEquals(1, storage.getAllRules().size());
        assertSame(rule, storage.getAllRules().get(0));
    }

    @Test
    @DisplayName("findRule: индекс из ruleStorage, вне диапазона — IllegalArgumentException")
    void findRuleByIndex() {
        ComRule rule = rule("rule-A");
        storage.addRule(rule);

        assertSame(rule, storage.findRule(0));
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> storage.findRule(1));
        assertEquals("Rule with number 1 not found", ex.getMessage());
    }

    @Test
    @DisplayName("registryRule: правило должно быть предварительно добавлено в ruleStorage")
    void registryRuleRequiresPreviouslyAddedRule() {
        ComRule rule = rule("rule-A");
        int clientId = N_11;

        storage.registryRule(clientId, rule);
        assertNull(storage.getRulesForClient(clientId));

        storage.addRule(rule);
        storage.registryRule(clientId, rule);

        assertEquals(List.of(rule), storage.getRulesForClient(clientId));
    }

    @Test
    @DisplayName("registryRule: null и незарегистрированное правило не падают")
    void registryRuleNullAndUnknownAreNoOp() {
        ComRule unknown = rule("unknown");

        storage.registryRule(N_12, null);
        storage.registryRule(N_12, unknown);

        assertNull(storage.getRulesForClient(N_12));
        assertTrue(storage.getAllBounds().isEmpty());
    }

    @Test
    @DisplayName("registryRule: несколько правил одного клиента накапливаются в списке")
    void severalRulesCanBeBoundToOneClient() {
        ComRule first = rule("first");
        ComRule second = rule("second");
        storage.addRule(first);
        storage.addRule(second);

        storage.registryRule(N_13, first);
        storage.registryRule(N_13, second);

        assertEquals(2, storage.getRulesForClient(N_13).size());
    }

    @Test
    @DisplayName("unRegistryRule: удаляет правило клиента (по id, без учёта регистра)")
    void unRegistryRuleRemovesFromClient() {
        ComRule rule = rule("Rule-A");
        storage.addRule(rule);
        storage.registryRule(N_14, rule);

        storage.unRegistryRule(N_14, rule);

        assertTrue(storage.getRulesForClient(N_14).isEmpty());
    }

    @Test
    @DisplayName("unRegistryRule: null, неизвестное правило и неизвестный клиент не падают")
    void unRegistryRuleNoOpCases() {
        storage.unRegistryRule(N_15, null);
        storage.unRegistryRule(N_15, rule("unknown"));

        ComRule added = rule("added");
        storage.addRule(added);
        storage.unRegistryRule(N_15, added);

        assertNull(storage.getRulesForClient(N_15));
    }

    @Test
    @DisplayName("findClientsByRule: находит всех клиентов, связанных с ruleId")
    void findClientsByRuleId() {
        ComRule rule = rule("shared");
        storage.addRule(rule);
        storage.registryRule(N_21, rule);
        storage.registryRule(N_22, rule);

        Set<Integer> clients = storage.findClientsByRule("shared");

        assertEquals(Set.of(N_21, N_22), clients);
        assertTrue(storage.findClientsByRule("absent").isEmpty());
    }

    @Test
    @DisplayName("getAllBounds возвращает внутреннюю live-карту, getRulesForClient — null для неизвестного")
    void getAllBoundsIsLiveMap() throws Exception {
        ConcurrentMap<?, ?> bounds = (ConcurrentMap<?, ?>) staticMap("comRules");

        assertSame(bounds, storage.getAllBounds());
        assertNull(storage.getRulesForClient(N_999));

        ComRule rule = rule("x");
        storage.addRule(rule);
        storage.registryRule(N_23, rule);

        assertFalse(storage.getAllBounds().isEmpty());
    }

    @Test
    @DisplayName("loadRulesFromDisk уже выполнен в static initializer: синглтон доступен без исключений")
    void staticInitializerDoesNotFail() {
        assertSame(storage, RuleStorage.getInstance());
    }
}
