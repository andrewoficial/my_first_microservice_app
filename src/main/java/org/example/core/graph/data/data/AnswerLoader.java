package org.example.core.graph.data;

import org.example.services.AnswerStorage;
import org.example.services.AnswerValues;
import org.example.services.DeviceAnswer;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

public class AnswerLoader {

    private final ConcurrentHashMap<Integer, ArrayList<String>> cache = new ConcurrentHashMap<>();
    private AnswerStorage answerStorage;

    /** DI-шов 2: хранилище приходит конструктором, а не из статического доступа к контексту. */
    public AnswerLoader(AnswerStorage answerStorage) {
        this.answerStorage = answerStorage;
    }

    public ArrayList<String> getUnitsArrayForSelectedClientOrTab(int tab) {
        return cache.computeIfAbsent(tab, this::loadUnitsForTab);
    }

    private ArrayList<String> loadUnitsForTab(int tab) {
        if (answerStorage == null) {
            return new ArrayList<>();
        }
        DeviceAnswer selectedAnswer = answerStorage.getLastAnswerForTab(tab);
        if (selectedAnswer == null) {
            return new ArrayList<>();
        }

        if (Objects.equals(selectedAnswer.getClientId(), tab)) {
            if (tab == 0 && selectedAnswer.getFieldCount() == 0) {
                ArrayList<String> single = new ArrayList<>();
                single.add(" ");
                return single;
            }
        }

        ArrayList<String> unitsInAnswer = new ArrayList<>();
        if (selectedAnswer.getFieldCount() > 0) {
            AnswerValues values = selectedAnswer.getAnswerReceivedValues();
            unitsInAnswer.addAll(Arrays.asList(values.getUnits()));
        }

        return unitsInAnswer;
    }

    /** Смена контекста при перезапуске профиля: старый кэш единиц измерения недействителен. */
    public void setAnswerStorage(AnswerStorage answerStorage) {
        this.answerStorage = answerStorage;
        invalidateAll();
    }

    public void invalidateCache(int tab) {
        cache.remove(tab);
    }

    public void invalidateAll() {
        cache.clear();
    }
}
