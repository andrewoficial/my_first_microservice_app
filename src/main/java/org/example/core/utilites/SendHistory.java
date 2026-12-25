package org.example.core.utilites;

import java.util.ArrayList;
import java.util.List;

/**
 * История отправленных команд для поля ввода (навигация стрелками ↑/↓
 * как в терминале). Потокобезопасен: нажатия приходят из EDT, а push —
 * из того же потока перед отправкой.
 */
public class SendHistory {

    private final List<String> history = new ArrayList<>();
    private final int limit;
    private String draft = "";
    private int index = 0; // 0..size; size = «новая строка» (черновик)

    public SendHistory(int limit) {
        this.limit = Math.max(1, limit);
    }

    /** Запоминает отправленную команду (пустые и повторы подряд не пишутся). */
    public synchronized void push(String command) {
        if (command == null || command.isBlank()) {
            return;
        }
        String trimmed = command.strip();
        if (trimmed.equals(history.isEmpty() ? null : history.get(history.size() - 1))) {
            index = history.size();
            return;
        }
        history.add(trimmed);
        while (history.size() > limit) {
            history.remove(0);
        }
        index = history.size();
        draft = "";
    }

    /**
     * Навигация по истории.
     *
     * @param direction -1 (вверх, старее) или +1 (вниз, новее)
     * @param current   текущий текст поля (черновик, если уходим с «новой строки»)
     * @return текст, который нужно показать в поле
     */
    public synchronized String navigate(int direction, String current) {
        if (history.isEmpty()) {
            return current;
        }
        int target = index + direction;
        if (target < 0 || target > history.size()) {
            return current;
        }
        if (index == history.size() && target < history.size()) {
            draft = current; // уходим с черновика — запоминаем его
        }
        index = target;
        return index == history.size() ? draft : history.get(index);
    }

    public synchronized int size() {
        return history.size();
    }
}
