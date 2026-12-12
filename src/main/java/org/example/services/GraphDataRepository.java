package org.example.services;

import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

import org.springframework.stereotype.Service;

@Service
public class GraphDataRepository {

    private final ConcurrentHashMap<Integer, ConcurrentHashMap<String,
        GraphHistory>> histories = new ConcurrentHashMap<>();

    public void addData(Integer tabId, String command, DeviceAnswer answer) {
        if (tabId == null || command == null || answer == null) return;
        if (answer.getFieldCount() == 0) return;

        histories.computeIfAbsent(tabId, k -> new ConcurrentHashMap<>())
                .computeIfAbsent(command, k -> new GraphHistory())
                .add(GraphPoint.from(answer));
    }

    public void forEachHistoryPoint(Integer tabId, String command, Consumer<GraphPoint> consumer) {
        if (tabId == null || command == null || consumer == null) return;
        ConcurrentHashMap<String, GraphHistory> cmdHistories = histories.get(tabId);
        if (cmdHistories == null) return;
        GraphHistory history = cmdHistories.get(command);
        if (history != null) {
            history.forEachPoint(consumer);
        }
    }

    public List<GraphSample> pointsAfter(Integer tabId, String command, long sinceExclusive, int limit) {
        if (tabId == null || command == null) {
            return List.of();
        }
        ConcurrentHashMap<String, GraphHistory> cmdHistories = histories.get(tabId);
        if (cmdHistories == null) {
            return List.of();
        }
        GraphHistory history = cmdHistories.get(command);
        if (history == null) {
            return List.of();
        }
        return history.pointsAfter(sinceExclusive, limit);
    }

    public int getTotalSampleCount(Integer tabId, String command) {
        if (tabId == null || command == null) return 0;
        ConcurrentHashMap<String, GraphHistory> cmdHistories = histories.get(tabId);
        if (cmdHistories == null) return 0;
        GraphHistory history = cmdHistories.get(command);
        return history != null ? history.getTotalSampleCount() : 0;
    }

    public void clear(Integer tabId) {
        if (tabId == null) return;
        ConcurrentHashMap<String, GraphHistory> cmdHistories = histories.remove(tabId);
        if (cmdHistories != null) {
            cmdHistories.values().forEach(GraphHistory::clear);
        }
    }

    public void clearCommand(Integer tabId, String command) {
        if (tabId == null || command == null) return;
        ConcurrentHashMap<String, GraphHistory> cmdHistories = histories.get(tabId);
        if (cmdHistories != null) {
            GraphHistory history = cmdHistories.remove(command);
            if (history != null) {
                history.clear();
            }
        }
    }

    public void clearAll() {
        histories.values().forEach(cmdHistories ->
                cmdHistories.values().forEach(GraphHistory::clear));
        histories.clear();
    }
}
