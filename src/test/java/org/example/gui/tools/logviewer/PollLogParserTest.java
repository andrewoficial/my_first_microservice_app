package org.example.gui.tools.logviewer;

import org.example.gui.tools.logviewer.PollLogParser.Parsed;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Парсер файлов опроса: SumLog слона (мультипротокол, нечисловые токены)
 * и .igmlog (long-gas: 9 колонок, температура в сотых, CRC-повреждённые строки).
 */
class PollLogParserTest {

    @TempDir
    Path dir;

    private Path write(String name, String content) throws Exception {
        Path file = dir.resolve(name);
        Files.writeString(file, content, StandardCharsets.UTF_8);
        return file;
    }

    @Test
    @DisplayName("SumLog: значения, нечисловые токены пропускаются, серия по протоколу")
    void sumLogBasics() throws Exception {
        Path file = write("sum.txt", String.join("\n",
                "2026.12.25 09:00:01.100\tFVD1-YAML\t25.87\t473.5",
                "2026.12.25 09:00:02.200\tFVD1-YAML\t25.90\t474.0",
                "мусорная строка без формата",
                "2026.12.25 09:00:03.300\tTEST\t1\t2\t3"));
        Parsed parsed = PollLogParser.parse(file, false);

        assertEquals(3, parsed.rows().size());
        assertEquals("FVD1-YAML", parsed.rows().get(0).seriesKey());
        assertEquals(25.87, parsed.rows().get(0).values()[0], 0.001);
        assertEquals(3, parsed.rows().get(2).values().length);

        // колонки: по сериям, количество = максимум значений серии
        assertEquals(2, parsed.columnsBySeries().get("FVD1-YAML").size());
        assertEquals(3, parsed.columnsBySeries().get("TEST").size());

        // строки отсортированы по времени
        assertTrue(parsed.rows().get(0).time() <= parsed.rows().get(1).time());
    }

    @Test
    @DisplayName("SumLog: числа с запятой тоже разбираются")
    void sumLogComma() throws Exception {
        Path file = write("sum2.txt",
                "2026.12.25 09:00:01\tT\t12,5\t0,083");
        Parsed parsed = PollLogParser.parse(file, false);
        assertEquals(12.5, parsed.rows().get(0).values()[0], 0.001);
        assertEquals(0.083, parsed.rows().get(0).values()[1], 0.001);
    }

    @Test
    @DisplayName("igmlog: валидные строки разбираются, температура /100, CRC-повреждённые пропускаются")
    void igmLogParsing() throws Exception {
        Path file = write("data.igmlog", String.join("\n",
                "2026.12.24 12:00:01\t-2587\t600\t500\t300\t0\t0\t0\t0\t0\t[123]\t0x4B",
                "2026.12.24 12:00:02\t-2588\t601\t501\t301\t0\t0\t0\t0\t0\t[123]\t0x2A",
                "2026.12.24 12:00:03\t-2589\t602\t502\t302\t0\t0\t0\t0\t0\t[123]\t",
                "статусная строка без даты — не данные"));
        Parsed parsed = PollLogParser.parse(file, false);

        assertEquals(2, parsed.rows().size());     // строка без CRC пропущена
        assertEquals(1, parsed.skipped());
        assertEquals("IGM", parsed.rows().get(0).seriesKey());

        // температура из сотых градусов
        assertEquals(-25.87, parsed.rows().get(0).values()[0], 0.001);
        assertEquals(-25.88, parsed.rows().get(1).values()[0], 0.001);

        // подписи колонок — из 9 колонок формата
        assertEquals(9, parsed.columnsBySeries().get("IGM").size());
        assertEquals("Temp", parsed.columnsBySeries().get("IGM").get(0));
    }

    @Test
    @DisplayName("igmlog: includeDamaged=true читает и повреждённые строки")
    void igmLogIncludeDamaged() throws Exception {
        Path file = write("data.igmlog", String.join("\n",
                "2026.12.24 12:00:01\t-2587\t600\t500\t300\t0\t0\t0\t0\t0\t[123]\t0x4B",
                "2026.12.24 12:00:03\t-2589\t602\t502\t302\t0\t0\t0\t0\t0\t[123]\t"));
        Parsed parsed = PollLogParser.parse(file, true);
        assertEquals(2, parsed.rows().size());
    }

    @Test
    @DisplayName("пустой файл → 0 строк")
    void emptyFile() throws Exception {
        Path file = write("empty.txt", "\n\n");
        Parsed parsed = PollLogParser.parse(file, false);
        assertEquals(0, parsed.rows().size());
    }

    @Test
    @DisplayName("CSV DevPool: заголовок Timestamp;колонки, запятая-десятичная, пустые поля")
    void csvDevPoolFormat() throws Exception {
        Path file = write("devpool.csv", String.join("\n", 
                "﻿Timestamp;Канал 1;Temp (°C);Battery (V)",
                "2026.12.25 10:00:00;3,47;25,10;",
                "2026.12.25 10:00:01;3,48;;4,1"));
        Parsed parsed = PollLogParser.parse(file, false);

        assertEquals(2, parsed.rows().size());
        assertEquals(3.47, parsed.rows().get(0).values()[0], 0.001);
        assertEquals(25.10, parsed.rows().get(0).values()[1], 0.001);
        assertTrue(Double.isNaN(parsed.rows().get(0).values()[2])); // пустое поле

        var columns = parsed.columnsBySeries().get("devpool.csv");
        assertEquals(3, columns.size());
        assertEquals("Канал 1", columns.get(0));
        assertEquals("Temp (°C)", columns.get(1));
    }

    @Test
    @DisplayName("CSV LogRead SENSOR: #;Timestamp + номер строки первым полем")
    void csvLogReadSensor() throws Exception {
        Path file = write("logread.csv", String.join("\n", 
                "#;Timestamp;AirTemp;Conc1",
                "1;2026.12.24 12:00:01;25;0",
                "2;2026.12.24 12:00:02;26;5"));
        Parsed parsed = PollLogParser.parse(file, false);

        assertEquals(2, parsed.rows().size());
        assertEquals(25.0, parsed.rows().get(0).values()[0], 0.001);
        var columns = parsed.columnsBySeries().get("logread.csv");
        assertEquals("AirTemp", columns.get(0));
        assertEquals("Conc1", columns.get(1));
    }

    @Test
    @DisplayName("CSV LogRead SYSTEM: hex-поля не числа -> NaN")
    void csvLogReadSystem() throws Exception {
        Path file = write("system.csv", String.join("\n", 
                "#;Timestamp;Event;Status;Data0;Data1;Data2",
                "1;2026.12.24 12:00:01;0x1F;0;0x0000;0x0000;0x0000"));
        Parsed parsed = PollLogParser.parse(file, false);

        assertEquals(1, parsed.rows().size());
        double[] values = parsed.rows().get(0).values();
        assertEquals(5, values.length);
        assertTrue(Double.isNaN(values[0])); // 0x1F не число
        assertEquals(0.0, values[1], 0.001); // "0" — число
        assertTrue(Double.isNaN(values[2]));
    }


    @Test
    @DisplayName("PAG CSV (H2SL): #;Время;Событие..., значения точками, время 2000-го года")
    void pagCsvFormat() throws Exception {
        // реальные строки из logs/H2SL/PAG1_2026.11.11_09.51.23.csv
        Path file = write("PAG1.csv", String.join("\n", 
                "#;Время;Событие;Темп. °C;Давл. кПа;CH4;CO2;CO;O2;H2S;В;Ёмк.;Время раб.;Сост. CH4;Сост. CO2",
                "1;2000.07.28 01:42:44;Измерение;27.6;101.621;655.3499755859375;655.3499755859375;0.0;0.8999999761581421;0.0;4.25;1067;102:07;;",
                "2;2000.07.28 01:42:50;Измерение;27.6;101.624;655.3400268554688;655.3400268554688;0.0;0.8999999761581421;0.0;4.25;1067;61:57;;"));
        Parsed parsed = PollLogParser.parse(file, false);

        assertEquals(2, parsed.rows().size());
        assertEquals(27.6, parsed.rows().get(0).values()[1], 0.001);  // Темп. °C
        assertEquals(101.621, parsed.rows().get(0).values()[2], 0.001); // Давл. кПа

        var columns = parsed.columnsBySeries().get("PAG1.csv");
        assertEquals(13, columns.size());
        assertEquals("Время раб.", columns.get(11)); // текст "102:07" -> NaN, колонка остаётся
        assertTrue(Double.isNaN(parsed.rows().get(0).values()[11]));
    }

    @Test
    @DisplayName("DM CSV (ISO-T c наносекундами, текстовые колонки): строки считаются")
    void dmCsvIsoTimestamps() throws Exception {
        // реальные строки из logs/12345677_2026-09-08T00-00_DM.csv
        Path file = write("12345677_DM.csv", String.join("\n", 
                "Time;Command;Result;Device",
                "2026-09-08T00:10:06.854488400;LOG;Send: KALB 0010;12345677",
                "2026-09-08T00:10:14.866221300;LOG;Ответ: OK (4/4);12345677"));
        Parsed parsed = PollLogParser.parse(file, false);

        // числовых значений нет (текст+серийник), но строки распознаны и файл открывается
        assertEquals(2, parsed.rows().size());
        assertEquals(3, parsed.columnsBySeries().get("12345677_DM.csv").size());
    }

}
