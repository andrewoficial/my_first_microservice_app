package org.example.services;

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

    /** DI-╤И╨╛╨▓ 2: ╤Е╤А╨░╨╜╨╕╨╗╨╕╤Й╨╡ ╨┐╤А╨╕╤Е╨╛╨┤╨╕╤В ╨║╨╛╨╜╤Б╤В╤А╤Г╨║╤В╨╛╤А╨╛╨╝, ╨░ ╨╜╨╡ ╨╕╨╖ ╤Б╤В╨░╤В╨╕╤З╨╡╤Б╨║╨╛╨│╨╛ ╨┤╨╛╤Б╤В╤Г╨┐╨░ ╨║ ╨║╨╛╨╜╤В╨╡╨║╤Б╤В╤Г. */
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

    /** ╨б╨╝╨╡╨╜╨░ ╨║╨╛╨╜╤В╨╡╨║╤Б╤В╨░ ╨┐╤А╨╕ ╨┐╨╡╤А╨╡╨╖╨░╨┐╤Г╤Б╨║╨╡ ╨┐╤А╨╛╤Д╨╕╨╗╤П: ╤Б╤В╨░╤А╤Л╨╣ ╨║╤Н╤И ╨╡╨┤╨╕╨╜╨╕╤Ж ╨╕╨╖╨╝╨╡╤А╨╡╨╜╨╕╤П ╨╜╨╡╨┤╨╡╨╣╤Б╤В╨▓╨╕╤В╨╡╨╗╨╡╨╜. */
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
