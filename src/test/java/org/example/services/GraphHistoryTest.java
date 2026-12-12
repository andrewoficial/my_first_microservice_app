package org.example.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Тесты GraphHistory — внутреннего хранилища ряда графика с децимацией:
 * после 18 000 сэмплов полного разрешения старые пары склеиваются (2000 → 1000).
 * Класс пакетный — тесты лежат в том же пакете.
 */
public class GraphHistoryTest {
    private static final long L_1000 = 1000L;
    private static final int N_10 = 10;
    private static final int N_100 = 100;
    private static final int N_1000 = 1000;
    private static final int N_1500 = 1500;
    private static final int N_18_000 = 18_000;
    private static final int N_19_000 = 19_000;
    private static final int N_2000 = 2000;
    private static final int N_3 = 3;
    private static final int N_3000 = 3000;

    @Test
    @DisplayName("add: счётчик сэмплов растёт, точки отдаются через forEachPoint")
    public void addAndIterate() {
        GraphHistory history = new GraphHistory();
        for (int i = 0; i < N_100; i++) {
            history.add(new GraphPoint(N_1000 + i, new double[] {i}));
        }

        assertEquals(N_100, history.getTotalSampleCount());

        AtomicInteger yielded = new AtomicInteger();
        history.forEachPoint(p -> {
            yielded.incrementAndGet();
            assertTrue(p.getEpochMilli() >= N_1000);
        });
        assertEquals(N_100, yielded.get());
    }

    @Test
    @DisplayName("Децимация: за порогом 18000 старые пары склеиваются, счётчик ужимается")
    public void decimationKeepsDataBounded() {
        GraphHistory history = new GraphHistory();
        for (int i = 0; i < N_19_000; i++) {
            history.add(new GraphPoint(L_1000 + i, new double[] {i}));
        }

        // 19000 добавлено, одно ужимание 2000→1000 убрало 1000 из счётчика
        assertEquals(N_18_000, history.getTotalSampleCount());

        // merged (1000 склеенных) + tail (17000) = 18000 точек на обходе
        AtomicInteger yielded = new AtomicInteger();
        history.forEachPoint(p -> yielded.incrementAndGet());
        assertEquals(N_18_000, yielded.get());
    }

    @Test
    @DisplayName("pointsAfter: фильтр по времени и лимит — остаются самые новые")
    public void pointsAfterFiltersAndLimits() {
        GraphHistory history = new GraphHistory();
        history.add(new GraphPoint(N_1000, new double[] {1}));
        history.add(new GraphPoint(N_2000, new double[] {2}));
        history.add(new GraphPoint(N_3000, new double[] {N_3}));

        assertEquals(2, history.pointsAfter(N_1500, N_10).size());
        assertEquals(0, history.pointsAfter(N_3000, N_10).size());

        var limited = history.pointsAfter(0, 2);
        assertEquals(2, limited.size());
        assertEquals(N_2000, limited.get(0).epochMilli());
        assertEquals(N_3000, limited.get(1).epochMilli());
    }

    @Test
    @DisplayName("clear: полный сброс счётчика и точек")
    public void clearResets() {
        GraphHistory history = new GraphHistory();
        history.add(new GraphPoint(N_1000, new double[] {1}));
        history.add(new GraphPoint(N_2000, new double[] {2}));
        history.clear();

        assertEquals(0, history.getTotalSampleCount());
        AtomicInteger yielded = new AtomicInteger();
        history.forEachPoint(p -> yielded.incrementAndGet());
        assertEquals(0, yielded.get());
    }
}
