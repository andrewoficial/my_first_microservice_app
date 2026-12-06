package org.example.services;

import org.example.services.pooling.answers.AnswerValues;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Тесты GraphDataRepository — хранилища рядов данных для графиков.
 * Данные копятся per (tabId, command); ответы без распарсенных значений игнорируются.
 */
public class GraphDataRepositoryTest {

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
        DeviceAnswer a = answerWithValues(1, 1000, "cmd", 1.0);

        repo.addData(null, "cmd", a);
        repo.addData(1, null, a);
        repo.addData(1, "cmd", null);

        assertEquals(0, repo.getTotalSampleCount(1, "cmd"));
    }

    @Test
    @DisplayName("addData: ответ без распарсенных значений (fieldCount == 0) не сохраняется")
    public void answersWithoutValuesIgnored() {
        GraphDataRepository repo = new GraphDataRepository();
        LocalDateTime time = LocalDateTime.ofInstant(Instant.ofEpochMilli(1000), ZoneId.systemDefault());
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
        repo.addData(1, "cmdA", answerWithValues(1, 1000, "cmdA", 1.0));
        repo.addData(1, "cmdA", answerWithValues(1, 2000, "cmdA", 2.0));
        repo.addData(1, "cmdB", answerWithValues(1, 3000, "cmdB", 3.0));
        repo.addData(2, "cmdA", answerWithValues(2, 4000, "cmdA", 4.0));

        assertEquals(2, repo.getTotalSampleCount(1, "cmdA"));
        assertEquals(1, repo.getTotalSampleCount(1, "cmdB"));
        assertEquals(1, repo.getTotalSampleCount(2, "cmdA"));
        assertEquals(0, repo.getTotalSampleCount(9, "cmdA"));
    }

    @Test
    @DisplayName("forEachHistoryPoint: отдаёт сэмплы с временем и значениями")
    public void forEachPointYieldsValues() {
        GraphDataRepository repo = new GraphDataRepository();
        repo.addData(1, "cmd", answerWithValues(1, 1000, "cmd", 11.5, 22.5));

        List<GraphSample> collected = new ArrayList<>();
        repo.forEachHistoryPoint(1, "cmd", p -> collected.add(new GraphSample(p.getEpochMilli(), new double[]{
                p.getValue(0), p.getValue(1)})));

        assertEquals(1, collected.size());
        assertEquals(1000, collected.get(0).epochMilli());
        assertEquals(11.5, collected.get(0).values()[0], 1e-9);
        assertEquals(22.5, collected.get(0).values()[1], 1e-9);
    }

    @Test
    @DisplayName("pointsAfter: фильтрует по времени и держит не больше limit (самые новые)")
    public void pointsAfterFiltersAndLimits() {
        GraphDataRepository repo = new GraphDataRepository();
        repo.addData(1, "cmd", answerWithValues(1, 1000, "cmd", 1.0));
        repo.addData(1, "cmd", answerWithValues(1, 2000, "cmd", 2.0));
        repo.addData(1, "cmd", answerWithValues(1, 3000, "cmd", 3.0));

        List<GraphSample> after = repo.pointsAfter(1, "cmd", 1500, 10);
        assertEquals(2, after.size());
        assertEquals(2000, after.get(0).epochMilli());
        assertEquals(3000, after.get(1).epochMilli());

        List<GraphSample> limited = repo.pointsAfter(1, "cmd", 1500, 1);
        assertEquals(1, limited.size());
        assertEquals(3000, limited.get(0).epochMilli());
    }

    @Test
    @DisplayName("pointsAfter: неизвестные tabId/command — пустой список")
    public void pointsAfterUnknownReturnsEmpty() {
        GraphDataRepository repo = new GraphDataRepository();
        assertTrue(repo.pointsAfter(1, "cmd", 0, 10).isEmpty());
        repo.addData(1, "cmd", answerWithValues(1, 1000, "cmd", 1.0));
        assertTrue(repo.pointsAfter(1, "other", 0, 10).isEmpty());
        assertTrue(repo.pointsAfter(99, "cmd", 0, 10).isEmpty());
    }

    @Test
    @DisplayName("clear(tabId): удаляет всю историю вкладки, после — можно копить заново")
    public void clearTab() {
        GraphDataRepository repo = new GraphDataRepository();
        repo.addData(1, "cmd", answerWithValues(1, 1000, "cmd", 1.0));

        repo.clear(1);

        assertEquals(0, repo.getTotalSampleCount(1, "cmd"));
        repo.addData(1, "cmd", answerWithValues(1, 2000, "cmd", 2.0));
        assertEquals(1, repo.getTotalSampleCount(1, "cmd"));
    }

    @Test
    @DisplayName("clearCommand: удаляет только указанную команду")
    public void clearCommandOnly() {
        GraphDataRepository repo = new GraphDataRepository();
        repo.addData(1, "cmdA", answerWithValues(1, 1000, "cmdA", 1.0));
        repo.addData(1, "cmdB", answerWithValues(1, 2000, "cmdB", 2.0));

        repo.clearCommand(1, "cmdA");

        assertEquals(0, repo.getTotalSampleCount(1, "cmdA"));
        assertEquals(1, repo.getTotalSampleCount(1, "cmdB"));
    }

    @Test
    @DisplayName("clearAll: опустошает все вкладки и все команды")
    public void clearAllEmptyEverything() {
        GraphDataRepository repo = new GraphDataRepository();
        repo.addData(1, "cmd", answerWithValues(1, 1000, "cmd", 1.0));
        repo.addData(2, "cmd", answerWithValues(2, 2000, "cmd", 2.0));

        repo.clearAll();

        assertEquals(0, repo.getTotalSampleCount(1, "cmd"));
        assertEquals(0, repo.getTotalSampleCount(2, "cmd"));
    }
}
