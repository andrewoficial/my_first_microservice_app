package org.example.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

import org.example.services.pooling.answers.AnswerValues;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Тесты GraphDataRepository — хранилища рядов данных для графиков.
 * Данные копятся per (tabId, command); ответы без распарсенных значений игнорируются.
 */
public class GraphDataRepositoryTest {
    private static final double D_11_5 = 11.5;
    private static final double D_1eneg9 = 1e-9;
    private static final double D_22_5 = 22.5;
    private static final double D_3_0 = 3.0;
    private static final double D_4_0 = 4.0;
    private static final int N_10 = 10;
    private static final int N_1000 = 1000;
    private static final int N_1500 = 1500;
    private static final int N_2000 = 2000;
    private static final int N_3000 = 3000;
    private static final int N_4000 = 4000;
    private static final int N_9 = 9;
    private static final int N_99 = 99;

    /** Ответ с распарсенными значениями: поле time задаётся через epochMilli для точности. */
    private DeviceAnswer answerWithValues(int clientId, long epochMilli, String command, double... vals) {
        LocalDateTime time = LocalDateTime.ofInstant(Instant.ofEpochMilli(epochMilli), ZoneId.systemDefault());
        DeviceAnswer a = new DeviceAnswer(time, command, clientId);
        a.setAnswerReceivedTime(time);
        a.setAnswerReceivedString("resp");
        AnswerValues values = new AnswerValues(vals.length);
        for (double v : vals) {
            values.addValue(v, "unit");
        }
        a.setAnswerReceivedValues(values);
        return a;
    }

    @Test
    @DisplayName("addData: null-аргументы игнорируются без исключений")
    public void nullArgumentsIgnored() {
        GraphDataRepository repo = new GraphDataRepository();
        DeviceAnswer a = answerWithValues(1, N_1000, "cmd", 1.0);

        repo.addData(null, "cmd", a);
        repo.addData(1, null, a);
        repo.addData(1, "cmd", null);

        assertEquals(0, repo.getTotalSampleCount(1, "cmd"));
    }

    @Test
    @DisplayName("addData: ответ без распарсенных значений (fieldCount == 0) не сохраняется")
    public void answersWithoutValuesIgnored() {
        GraphDataRepository repo = new GraphDataRepository();
        LocalDateTime time = LocalDateTime.ofInstant(Instant.ofEpochMilli(N_1000), ZoneId.systemDefault());
        DeviceAnswer plain = new DeviceAnswer(time, "cmd", 1);
        plain.setAnswerReceivedTime(time);
        plain.setAnswerReceivedString("resp");

        repo.addData(1, "cmd", plain);

        assertEquals(0, repo.getTotalSampleCount(1, "cmd"));
    }

    @Test
    @DisplayName("addData: сэмплы копятся per (tabId, command)")
    public void samplesAccumulatePerTabAndCommand() {
        GraphDataRepository repo = new GraphDataRepository();
        repo.addData(1, "cmdA", answerWithValues(1, N_1000, "cmdA", 1.0));
        repo.addData(1, "cmdA", answerWithValues(1, N_2000, "cmdA", 2.0));
        repo.addData(1, "cmdB", answerWithValues(1, N_3000, "cmdB", D_3_0));
        repo.addData(2, "cmdA", answerWithValues(2, N_4000, "cmdA", D_4_0));

        assertEquals(2, repo.getTotalSampleCount(1, "cmdA"));
        assertEquals(1, repo.getTotalSampleCount(1, "cmdB"));
        assertEquals(1, repo.getTotalSampleCount(2, "cmdA"));
        assertEquals(0, repo.getTotalSampleCount(N_9, "cmdA"));
    }

    @Test
    @DisplayName("forEachHistoryPoint: отдаёт сэмплы с временем и значениями")
    public void forEachPointYieldsValues() {
        GraphDataRepository repo = new GraphDataRepository();
        repo.addData(1, "cmd", answerWithValues(1, N_1000, "cmd", D_11_5, D_22_5));

        List<GraphSample> collected = new ArrayList<>();
        repo.forEachHistoryPoint(1, "cmd", p -> collected.add(new GraphSample(p.getEpochMilli(), new double[] {
                p.getValue(0), p.getValue(1)})));

        assertEquals(1, collected.size());
        assertEquals(N_1000, collected.get(0).epochMilli());
        assertEquals(D_11_5, collected.get(0).values()[0], D_1eneg9);
        assertEquals(D_22_5, collected.get(0).values()[1], D_1eneg9);
    }

    @Test
    @DisplayName("pointsAfter: фильтрует по времени и держит не больше limit (самые новые)")
    public void pointsAfterFiltersAndLimits() {
        GraphDataRepository repo = new GraphDataRepository();
        repo.addData(1, "cmd", answerWithValues(1, N_1000, "cmd", 1.0));
        repo.addData(1, "cmd", answerWithValues(1, N_2000, "cmd", 2.0));
        repo.addData(1, "cmd", answerWithValues(1, N_3000, "cmd", D_3_0));

        List<GraphSample> after = repo.pointsAfter(1, "cmd", N_1500, N_10);
        assertEquals(2, after.size());
        assertEquals(N_2000, after.get(0).epochMilli());
        assertEquals(N_3000, after.get(1).epochMilli());

        List<GraphSample> limited = repo.pointsAfter(1, "cmd", N_1500, 1);
        assertEquals(1, limited.size());
        assertEquals(N_3000, limited.get(0).epochMilli());
    }

    @Test
    @DisplayName("pointsAfter: неизвестные tabId/command — пустой список")
    public void pointsAfterUnknownReturnsEmpty() {
        GraphDataRepository repo = new GraphDataRepository();
        assertTrue(repo.pointsAfter(1, "cmd", 0, N_10).isEmpty());
        repo.addData(1, "cmd", answerWithValues(1, N_1000, "cmd", 1.0));
        assertTrue(repo.pointsAfter(1, "other", 0, N_10).isEmpty());
        assertTrue(repo.pointsAfter(N_99, "cmd", 0, N_10).isEmpty());
    }

    @Test
    @DisplayName("clear(tabId): удаляет всю историю вкладки, после — можно копить заново")
    public void clearTab() {
        GraphDataRepository repo = new GraphDataRepository();
        repo.addData(1, "cmd", answerWithValues(1, N_1000, "cmd", 1.0));

        repo.clear(1);

        assertEquals(0, repo.getTotalSampleCount(1, "cmd"));
        repo.addData(1, "cmd", answerWithValues(1, N_2000, "cmd", 2.0));
        assertEquals(1, repo.getTotalSampleCount(1, "cmd"));
    }

    @Test
    @DisplayName("clearCommand: удаляет только указанную команду")
    public void clearCommandOnly() {
        GraphDataRepository repo = new GraphDataRepository();
        repo.addData(1, "cmdA", answerWithValues(1, N_1000, "cmdA", 1.0));
        repo.addData(1, "cmdB", answerWithValues(1, N_2000, "cmdB", 2.0));

        repo.clearCommand(1, "cmdA");

        assertEquals(0, repo.getTotalSampleCount(1, "cmdA"));
        assertEquals(1, repo.getTotalSampleCount(1, "cmdB"));
    }

    @Test
    @DisplayName("clearAll: опустошает все вкладки и все команды")
    public void clearAllEmptyEverything() {
        GraphDataRepository repo = new GraphDataRepository();
        repo.addData(1, "cmd", answerWithValues(1, N_1000, "cmd", 1.0));
        repo.addData(2, "cmd", answerWithValues(2, N_2000, "cmd", 2.0));

        repo.clearAll();

        assertEquals(0, repo.getTotalSampleCount(1, "cmd"));
        assertEquals(0, repo.getTotalSampleCount(2, "cmd"));
    }
}
