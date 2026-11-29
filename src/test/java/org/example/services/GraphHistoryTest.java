package org.example.services;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Тесты GraphHistory — внутреннего хранилища ряда графика с децимацией:
 * после 18 000 сэмплов полного разрешения старые пары склеиваются (2000 → 1000).
 * Класс пакетный — тесты лежат в том же пакете.
 */
public class GraphHistoryTest {

    @Test
    @DisplayName("add: счётчик сэмплов растёт, точки отдаются через forEachPoint")
    public void addAndIterate() {
        GraphHistory history = new GraphHistory();
        for (int i = 0; i < 100; i++) {
            history.add(new GraphPoint(1000 + i, new double[]{i}));
        }

        assertEquals(100, history.getTotalSampleCount());

        AtomicInteger yielded = new AtomicInteger();
        history.forEachPoint(p -> {
            yielded.incrementAndGet();
            assertTrue(p.getEpochMilli() >= 1000);
        });
        assertEquals(100, yielded.get());
    }

    @Test
    @DisplayName("Децимация: за порогом 18000 старые пары склеиваются, счётчик ужимается")
    public void decimationKeepsDataBounded() {
        GraphHistory history = new GraphHistory();
        for (int i = 0; i < 19_000; i++) {
            history.add(new GraphPoint(1000L + i, new double[]{i}));
        }

        // 19000 добавлено, одно ужимание 2000→1000 убрало 1000 из счётчика
        assertEquals(18_000, history.getTotalSampleCount());

        // merged (1000 склеенных) + tail (17000) = 18000 точек на обходе
        AtomicInteger yielded = new AtomicInteger();
        history.forEachPoint(p -> yielded.incrementAndGet());
        assertEquals(18_000, yielded.get());
    }

    @Test
    @DisplayName("pointsAfter: фильтр по времени и лимит — остаются самые новые")
    public void pointsAfterFiltersAndLimits() {
        GraphHistory history = new GraphHistory();
        history.add(new GraphPoint(1000, new double[]{1}));
        history.add(new GraphPoint(2000, new double[]{2}));
        history.add(new GraphPoint(3000, new double[]{3}));

        assertEquals(2, history.pointsAfter(1500, 10).size());
        assertEquals(0, history.pointsAfter(3000, 10).size());

        var limited = history.pointsAfter(0, 2);
        assertEquals(2, limited.size());
        assertEquals(2000, limited.get(0).epochMilli());
        assertEquals(3000, limited.get(1).epochMilli());
    }

    @Test
    @DisplayName("clear: полный сброс счётчика и точек")
    public void clearResets() {
        GraphHistory history = new GraphHistory();
        history.add(new GraphPoint(1000, new double[]{1}));
        history.add(new GraphPoint(2000, new double[]{2}));
        history.clear();

        assertEquals(0, history.getTotalSampleCount());
        AtomicInteger yielded = new AtomicInteger();
        history.forEachPoint(p -> yielded.incrementAndGet());
        assertEquals(0, yielded.get());
    }
}
