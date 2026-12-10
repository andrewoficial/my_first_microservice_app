package org.example.services.uiagnistic;

import lombok.extern.slf4j.Slf4j;
import org.example.services.pooling.answers.AnswerStorage;
import org.example.services.properties.MyProperties;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * Сценарий «Переадресация вкладок»: связка «идентификатор устройства ↔ вкладка»
 * и её сохранение в настройках. Общий для Swing-окна {@code TabMarkersSettings}
 * и веб-страницы {@code /tabRedirect}.
 *
 * <p>Окна/страницы только рисуют снимок {@link Snapshot} и вызывают
 * {@link #addPair}, {@link #removePair}, {@link #clear}. Вся работа с
 * {@link AnswerStorage} и {@link MyProperties} — здесь.</p>
 */
@Service
@Slf4j
public class TabRedirectService {

    private final AnswerStorage answerStorage;
    private final MyProperties properties;

    public TabRedirectService(AnswerStorage answerStorage, MyProperties properties) {
        this.answerStorage = answerStorage;
        this.properties = properties;
    }

    /** Одна связка: идентификатор устройства и clientId вкладки. */
    public record Pair(String ident, Integer clientId) {
    }

    /** Вариант вкладки для выпадающего списка. */
    public record TabOption(Integer clientId, String label) {
    }

    /** Снимок состояния: текущие связки и доступные вкладки. */
    public record Snapshot(List<Pair> pairs, List<TabOption> tabs) {
    }

    /** Текущее состояние для отрисовки. */
    public Snapshot snapshot() {
        if (answerStorage == null) {
            return new Snapshot(List.of(), List.of());
        }
        List<Pair> pairs = new ArrayList<>();
        for (Map.Entry<Integer, String> entry : answerStorage.getDeviceTabPair().entrySet()) {
            pairs.add(new Pair(entry.getValue(), entry.getKey()));
        }
        pairs.sort(Comparator.comparing(Pair::clientId));

        List<TabOption> tabs = new ArrayList<>();
        int index = 1;
        for (Integer clientId : answerStorage.getClientsList()) {
            tabs.add(new TabOption(clientId, "dev" + index + " (id:" + clientId + ")"));
            index++;
        }
        return new Snapshot(List.copyOf(pairs), List.copyOf(tabs));
    }

    /**
     * Добавляет/переназначает связку и сразу сохраняет её в настройках.
     *
     * @throws IllegalArgumentException если идентификатор пуст или вкладка не выбрана
     */
    public Pair addPair(String ident, Integer clientId) {
        if (answerStorage == null) {
            throw new IllegalStateException("Хранилище связок недоступно");
        }
        if (ident == null || ident.isBlank()) {
            throw new IllegalArgumentException("Идентификатор устройства не может быть пустым");
        }
        if (clientId == null || clientId < 0) {
            throw new IllegalArgumentException("Не выбран номер вкладки");
        }
        String trimmed = ident.trim();
        answerStorage.registerDeviceTabPair(trimmed, clientId);
        persist();
        log.info("Переадресация вкладок: '{}' → clientId={}", trimmed, clientId);
        return new Pair(trimmed, clientId);
    }

    /**
     * Снимает связку вкладки с устройством и сохраняет настройки.
     *
     * @throws IllegalArgumentException если вкладка не выбрана
     */
    public void removePair(Integer clientId) {
        if (answerStorage == null) {
            throw new IllegalStateException("Хранилище связок недоступно");
        }
        if (clientId == null || clientId < 0) {
            throw new IllegalArgumentException("Не выбран номер вкладки");
        }
        answerStorage.removeDeviceTabPair(clientId);
        persist();
        log.info("Переадресация вкладок: связка clientId={} удалена", clientId);
    }

    /** Удаляет все связки и сохраняет пустой набор. */
    public Snapshot clear() {
        if (answerStorage == null) {
            return snapshot();
        }
        for (Integer clientId : new ArrayList<>(answerStorage.getDeviceTabPair().keySet())) {
            answerStorage.removeDeviceTabPair(clientId);
        }
        persist();
        log.info("Переадресация вкладок: все связки удалены");
        return snapshot();
    }

    private void persist() {
        if (properties == null) {
            log.warn("MyProperties не задан — связки переадресации не сохранены");
            return;
        }
        properties.setIdentAndTabBounding(answerStorage.getDeviceTabPair());
    }
}
