package org.example.gui.tools.logviewer;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Парсер файлов опроса для «Файл → Открыть».
 *
 * <p>Два формата (определяются по расширению):
 * <ul>
 *   <li><b>SumLog слона</b> ({@code *.txt/*.log}) — строки
 *       {@code yyyy.MM.dd HH:mm:ss[.SSS] TAB протокол TAB значения...};
 *       числовые токены ответа становятся точками графика;</li>
 *   <li><b>.igmlog</b> (ModbusToIGM, формат long-gas) —
 *       {@code дата_время TAB 9 колонок TAB [SN] TAB CRC}; температура в сотых °C,
 *       строки без хвостового {@code 0xNN} считаются повреждёнными (пропускаются).</li>
 * </ul>
 * Результат: строки с временем и массивом чисел + подписи колонок для графика
 * (по каждой серии прибора).
 */
public final class PollLogParser {

    public record Row(long time, String seriesKey, double[] values, String raw) {
    }

    public record Parsed(List<Row> rows,
                         Map<String, List<String>> columnsBySeries,
                         int skipped) {
    }

    private static final Pattern SUMLOG_LINE = Pattern.compile(
            "^(\\d{4}\\.\\d{2}\\.\\d{2} \\d{2}:\\d{2}:\\d{2}(?:\\.\\d+)?)\\t(.*)$");
    private static final DateTimeFormatter SUMLOG_TS =
            DateTimeFormatter.ofPattern("yyyy.MM.dd HH:mm:ss[.SSS]");
    private static final DateTimeFormatter IGM_TS =
            DateTimeFormatter.ofPattern("yyyy.MM.dd HH:mm:ss");
    private static final Pattern IGM_DATA_LINE =
            Pattern.compile("^\\d{4}\\.\\d{2}\\.\\d{2}\\s+\\d{2}:\\d{2}:\\d{2}\\b");
    private static final Pattern IGM_CRC_TAIL = Pattern.compile("0x[0-9A-Fa-f]+\\s*$");
    private static final String[] IGM_COLUMNS = {
            "Temp", "St/Uw", "Us/Uwf", "Uref", "Stz0/Status",
            "Stz/C0", "Stzkt/Ct", "Conc/Ctc", "UserConc/Ctcs"
    };

    private PollLogParser() {
    }

    public static Parsed parse(Path file, boolean includeDamaged) throws IOException {
        String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
        String text = readText(file);
        if (name.endsWith(".igmlog")) {
            return parseIgmLog(text, includeDamaged);
        }
        if (name.endsWith(".csv")) {
            return parseCsvLog(text, file.getFileName().toString());
        }
        return parseSumLog(text);
    }

    private static String readText(Path file) throws IOException {
        try {
            return Files.readString(file, StandardCharsets.UTF_8);
        } catch (IOException e) {
            // логи утилит могут быть в windows-1251 — цифры и табы всё равно читаются
            return Files.readString(file, Charset.forName("windows-1251"));
        }
    }

    // ------------------------------------------------------------------
    // SumLog слона
    // ------------------------------------------------------------------

    static Parsed parseSumLog(String text) {
        List<Row> rows = new ArrayList<>();
        for (String raw : text.split("\\r?\\n")) {
            if (raw == null || raw.isBlank()) {
                continue;
            }
            var lineMatcher = SUMLOG_LINE.matcher(raw.trim());
            if (!lineMatcher.matches()) {
                continue;
            }
            long time = parseSumLogTime(lineMatcher.group(1));
            String[] tokens = lineMatcher.group(2).split("\\t", -1);
            String protocol = tokens[0].trim();
            List<Double> values = new ArrayList<>();
            for (int i = 1; i < tokens.length; i++) {
                String token = tokens[i].trim();
                if (token.isEmpty()) {
                    continue;
                }
                try {
                    values.add(Double.parseDouble(token.replace(',', '.')));
                } catch (NumberFormatException e) {
                    // нечисловой токен ответа — не точка графика
                }
            }
            double[] arr = values.stream().mapToDouble(Double::doubleValue).toArray();
            rows.add(new Row(time, protocol, arr, raw));
        }
        return finish(rows, 0);
    }

    private static long parseSumLogTime(String text) {
        try {
            return LocalDateTime.parse(text.trim(), SUMLOG_TS)
                    .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        } catch (Exception e) {
            return -1;
        }
    }

    private static Parsed finish(List<Row> rows, int skipped) {
        return finish(rows, skipped, null);
    }

    /** fixedColumns — готовые подписи колонок (igmlog); null — сгенерировать «значение N». */
    private static Parsed finish(List<Row> rows, int skipped, List<String> fixedColumns) {
        rows.sort((a, b) -> Long.compare(a.time(), b.time()));
        Map<String, List<String>> columnsBySeries = new LinkedHashMap<>();
        for (Row row : rows) {
            List<String> columns = columnsBySeries.computeIfAbsent(
                    row.seriesKey(), key -> new ArrayList<>());
            while (columns.size() < row.values().length) {
                columns.add(fixedColumns != null
                        ? fixedColumns.get(columns.size())
                        : (columns.isEmpty() ? "значение" : "значение " + (columns.size() + 1)));
            }
        }
        return new Parsed(List.copyOf(rows), columnsBySeries, skipped);
    }

    // ------------------------------------------------------------------
    // .igmlog (ModbusToIGM, формат long-gas)
    // ------------------------------------------------------------------

    static Parsed parseIgmLog(String text, boolean includeDamaged) {
        List<Row> rows = new ArrayList<>();
        int skippedDamaged = 0;
        for (String raw : text.split("\\r?\\n")) {
            if (raw == null || raw.isBlank() || !IGM_DATA_LINE.matcher(raw).find()) {
                continue;
            }
            boolean hasCrc = IGM_CRC_TAIL.matcher(raw).find();
            if (!hasCrc && !includeDamaged) {
                skippedDamaged++;
                continue;
            }
            String[] cells = raw.split("\\t", -1);
            if (cells.length < 2) {
                continue; // шум: только дата без данных
            }
            long time = parseIgmTime(cells[0].trim());
            if (time < 0) {
                skippedDamaged++;
                continue;
            }
            double[] values = new double[IGM_COLUMNS.length];
            for (int c = 0; c < IGM_COLUMNS.length; c++) {
                int cellIndex = c + 1;
                double parsed = cellIndex < cells.length
                        ? parseNumber(cells[cellIndex].trim())
                        : Double.NaN;
                if (c == 0 && !Double.isNaN(parsed)) {
                    parsed = parsed / 100.0; // ModbusToIGM пишет температуру в сотых °C
                }
                values[c] = parsed;
            }
            rows.add(new Row(time, "IGM", values, raw));
        }
        return finish(rows, skippedDamaged, List.of(IGM_COLUMNS));
    }

    /** yyyy.MM.dd HH:mm:ss[.SSS] или ISO (2026-09-08T00:10:06[.наносек]). */
    private static boolean isTimestamp(String text) {
        return parseAnyTime(text) >= 0;
    }

    private static long parseAnyTime(String text) {
        try {
            return LocalDateTime.parse(text, SUMLOG_TS)
                    .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        } catch (Exception ignored) {
            // не SumLog-формат
        }
        try {
            return LocalDateTime.parse(text, DateTimeFormatter.ISO_LOCAL_DATE_TIME)
                    .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        } catch (Exception ignored) {
            return -1;
        }
    }

    private static long parseIgmTime(String text) {
        try {
            return LocalDateTime.parse(text, IGM_TS)
                    .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        } catch (Exception e) {
            return -1;
        }
    }

    private static double parseNumber(String token) {
        if (token.isEmpty()) {
            return Double.NaN;
        }
        try {
            return Double.parseDouble(token.replace(',', '.'));
        } catch (NumberFormatException e) {
            return Double.NaN;
        }
    }

    // ------------------------------------------------------------------
    // CSV (long-gas): DevPool-опрос и LogRead (SENSOR/SYSTEM)
    //
    // DevPool:  "Timestamp;колонки..." + "2026.12.25 10:00:00;3,47;..."
    // LogRead:  "#;Timestamp;колонки..." + "1;2026.12.25 10:00:00;..."
    // Разделитель ;, десятичная запятая, SYSTEM-поля 0x.. не числа (NaN).
    // ------------------------------------------------------------------

    private static final String CSV_TS_PREFIX = "yyyy.MM.dd HH:mm:ss";
    private static final Pattern CSV_TIMESTAMP = Pattern.compile("^(\\d{4}\\.\\d{2}\\.\\d{2} \\d{2}:\\d{2}:\\d{2})$");
    private static final Pattern CSV_ROW_NUMBER = Pattern.compile("^\\d+$");

    static Parsed parseCsvLog(String text, String seriesKey) {
        if (text.length() > 2 && text.charAt(0) == 0xFEFF) {
            text = text.substring(1); // UTF-8 BOM
        }
        List<Row> rows = new ArrayList<>();
        List<String> headerColumns = new ArrayList<>();
        for (String raw : text.split("\\r?\\n")) {
            if (raw == null || raw.isBlank()) {
                continue;
            }
            String[] cells = raw.split(";", -1);
            if (cells.length == 0 || cells[0].isBlank()) {
                continue;
            }
            if (isCsvHeader(cells)) {
                headerColumns.clear();
                for (int i = 1; i < cells.length; i++) {
                    String cell = cells[i].trim();
                    if (cell.equalsIgnoreCase("Timestamp")
                            || cell.equalsIgnoreCase("TimeLog")) {
                        continue; // служебные колонки не подписи значений
                    }
                    headerColumns.add(cell);
                }
                continue;
            }
            String timestampCell;
            int firstValueCell;
            if (isTimestamp(cells[0].trim())) {
                timestampCell = cells[0].trim();      // DevPool: дата первым полем
                firstValueCell = 1;
            } else if (cells.length >= 2
                    && CSV_ROW_NUMBER.matcher(cells[0].trim()).matches()
                    && isTimestamp(cells[1].trim())) {
                timestampCell = cells[1].trim();      // LogRead/PAG: номер строки, дата вторым
                firstValueCell = 2;
            } else {
                continue; // не строка данных
            }
            long time = parseAnyTime(timestampCell);
            if (time < 0) {
                continue;
            }
            double[] values = new double[Math.max(0, cells.length - firstValueCell)];
            for (int i = 0; i < values.length; i++) {
                values[i] = parseNumber(cells[firstValueCell + i].trim());
            }
            rows.add(new Row(time, seriesKey, values, raw));
        }
        Parsed parsed = finish(rows, 0, headerColumns.isEmpty() ? null : headerColumns);
        // серии в CSV называются по файлу: колонки уже учтены в columnsBySeries
        return parsed;
    }

    private static boolean isCsvHeader(String[] cells) {
        for (String cell : cells) {
            String trimmed = cell.trim();
            if (trimmed.equalsIgnoreCase("Timestamp") || trimmed.equalsIgnoreCase("TimeLog")
                    || trimmed.equals("#") || trimmed.equalsIgnoreCase("Время")) {
                return true;
            }
        }
        return false;
    }
}
