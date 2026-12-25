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
}
