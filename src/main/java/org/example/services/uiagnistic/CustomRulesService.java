package org.example.services.uiagnistic;

import java.lang.reflect.InvocationTargetException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;

import org.example.services.pooling.answers.AnswerStorage;
import org.example.services.pooling.behavior.algorythms.ParamMetadata;
import org.example.services.pooling.behavior.algorythms.RuleFactory;
import org.example.services.pooling.behavior.algorythms.RuleStorage;
import org.example.services.pooling.behavior.algorythms.serial.ComRule;
import org.example.services.pooling.behavior.algorythms.serial.RuleType;
import org.springframework.stereotype.Service;

/**
 * Сценарий «Пользовательские правила»: шаблоны, создание, список и связка
 * «вкладка ↔ правило». Общий для {@code RuleManagmentDialog} и страницы
 * {@code /rules}.
 *
 * <p>Подписи повторяют окно: правило — «N. Описание: … id: … периодичность: …
 * протокол: …», вкладка — «devN (id:…)», связка — «клиент приписан правилу id)».</p>
 */
@Service
public class CustomRulesService {

    private final AnswerStorage answerStorage;

    public CustomRulesService(AnswerStorage answerStorage) {
        this.answerStorage = answerStorage;
    }

    /** Шаблон из {@link RuleType}. {@code id} — имя константы, {@code title} — подпись окна. */
    public record Template(String id, String title) {
    }

    /** Поле конструктора правила для формы. */
    public record FieldSpec(String name, String description, String type,
                            double min, double max, List<String> options) {
    }

    /** Строка списка правил. {@code index} совпадает с аргументом {@link #bind}. */
    public record RuleRow(int index, String id, String label, String description,
                          long delayMs, String protocol) {
    }

    /** Строка списка вкладок. {@code index} совпадает с аргументом {@link #bind}. */
    public record ClientRow(int index, int clientId, String label) {
    }

    /** Уже существующая связка. */
    public record PairRow(int index, int clientId, String ruleId, String label) {
    }

    /** Снимок для Swing и веба. */
    public record Snapshot(List<Template> templates, List<RuleRow> rules,
                           List<ClientRow> clients, List<PairRow> pairs) {
    }

    public Snapshot snapshot() {
        List<Template> templates = new ArrayList<>();
        for (RuleType type : RuleType.values()) {
            templates.add(new Template(type.name(), type.toString()));
        }
        List<RuleRow> rules = new ArrayList<>();
        List<ComRule> stored = storage().getAllRules();
        for (int i = 0; i < stored.size(); i++) {
            ComRule rule = stored.get(i);
            String protocol = rule.getTargetDevice() == null
                    ? ""
                    : rule.getTargetDevice().getClass().getSimpleName();
            String label = i + ". Описание: " + rule.getDescription()
                    + " id: " + rule.getRuleId()
                    + " периодичность: " + rule.getNextPoolDelay()
                    + " протокол: " + protocol;
            rules.add(new RuleRow(i, rule.getRuleId(), label, rule.getDescription(),
                    rule.getNextPoolDelay(), protocol));
        }
        List<ClientRow> clients = new ArrayList<>();
        int clientNumber = 0;
        for (Integer clientId : clientIds()) {
            String label = "dev" + (clientNumber + 1) + " (id:" + clientId + ")";
            clients.add(new ClientRow(clientNumber, clientId, label));
            clientNumber++;
        }
        List<PairRow> pairs = new ArrayList<>();
        int pairIndex = 0;
        for (Map.Entry<Integer, List<ComRule>> entry : storage().getAllBounds().entrySet()) {
            List<ComRule> bound = entry.getValue();
            if (bound == null) {
                continue;
            }
            for (ComRule rule : bound) {
                String label = entry.getKey() + " приписан правилу " + rule.getRuleId() + ")";
                pairs.add(new PairRow(pairIndex, entry.getKey(), rule.getRuleId(), label));
                pairIndex++;
            }
        }
        return new Snapshot(List.copyOf(templates), List.copyOf(rules),
                List.copyOf(clients), List.copyOf(pairs));
    }

    public List<FieldSpec> fields(String templateId) {
        RuleType type = requireType(templateId);
        List<ParamMetadata> params = ParamMetadata.fromClass(type.getRuleClass());
        List<FieldSpec> specs = new ArrayList<>();
        for (ParamMetadata param : params) {
            List<String> options = param.getOptions() == null
                    ? List.of()
                    : List.of(param.getOptions());
            specs.add(new FieldSpec(
                    param.getName(),
                    param.getDescription(),
                    param.getType(),
                    param.getMin(),
                    param.getMax(),
                    options));
        }
        return List.copyOf(specs);
    }

    /**
     * Создаёт правило, кладёт его в хранилище и сохраняет на диск — как кнопка
     * «Создать правило».
     */
    public RuleRow create(String templateId, Map<String, String> values) {
        RuleType type = requireType(templateId);
        Map<String, String> params = values == null ? Map.of() : values;
        ComRule rule;
        try {
            rule = RuleFactory.createRule(type.getRuleClass(), params);
        }
        catch (InvocationTargetException e) {
            throw new IllegalArgumentException("InvocationTargetException" + e.getMessage(), e);
        }
        catch (InstantiationException e) {
            throw new IllegalArgumentException("InstantiationException" + e.getMessage(), e);
        }
        catch (IllegalAccessException e) {
            throw new IllegalArgumentException("IllegalAccessException" + e.getMessage(), e);
        }
        if (rule == null) {
            throw new IllegalArgumentException("Empty rule");
        }
        storage().addRule(rule);
        saveRules();
        for (RuleRow row : snapshot().rules()) {
            if (rule.getRuleId().equals(row.id())) {
                return row;
            }
        }
        throw new IllegalStateException("Созданное правило не найдено в хранилище");
    }

    /** Связывает вкладку и правило по индексам выпадающих списков окна. */
    public void bind(int clientIndex, int ruleIndex) {
        storage().registryRule(clientIdAt(clientIndex), ruleAt(ruleIndex));
    }

    /** Снимает связку по тем же индексам, что и кнопка «Удалить связку». */
    public void unbind(int clientIndex, int ruleIndex) {
        storage().unRegistryRule(clientIdAt(clientIndex), ruleAt(ruleIndex));
    }

    /** Снимает конкретную связку из списка пар, без индексов комбобоксов. */
    public void unbindPair(int clientId, String ruleId) {
        if (ruleId == null) {
            throw new IllegalArgumentException("Не выбрано правило");
        }
        // Пустой id — это MIPEX, а не «ничего не выбрано». Пробелы без такого правила — ошибка.
        for (ComRule rule : storage().getAllRules()) {
            if (ruleId.equals(rule.getRuleId())) {
                storage().unRegistryRule(clientId, rule);
                return;
            }
        }
        if (ruleId.isBlank()) {
            throw new IllegalArgumentException("Не выбрано правило");
        }
        throw new IllegalArgumentException("Правило не найдено: " + ruleId);
    }

    /** Точка подмены в тесте: боевой путь перезаписывает каталог {@code rules/}. */
    protected void saveRules() {
        storage().saveRulesToDisk();
    }

    protected RuleStorage storage() {
        return RuleStorage.getInstance();
    }

    private int clientIdAt(int clientIndex) {
        List<Integer> ids = clientIds();
        if (clientIndex < 0 || clientIndex >= ids.size()) {
            throw new IllegalArgumentException("Не выбрана вкладка");
        }
        return ids.get(clientIndex);
    }

    private ComRule ruleAt(int ruleIndex) {
        List<ComRule> rules = storage().getAllRules();
        if (ruleIndex < 0 || ruleIndex >= rules.size()) {
            throw new IllegalArgumentException("Не выбрано правило");
        }
        return rules.get(ruleIndex);
    }

    private List<Integer> clientIds() {
        if (answerStorage == null || answerStorage.getClientsList() == null) {
            return List.of();
        }
        ConcurrentLinkedQueue<Integer> clients = answerStorage.getClientsList();
        return new ArrayList<>(clients);
    }

    private static RuleType requireType(String templateId) {
        if (templateId == null || templateId.isBlank()) {
            throw new IllegalArgumentException("Не выбран шаблон правила");
        }
        try {
            return RuleType.valueOf(templateId);
        }
        catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Неизвестный шаблон правила: " + templateId, e);
        }
    }
}
