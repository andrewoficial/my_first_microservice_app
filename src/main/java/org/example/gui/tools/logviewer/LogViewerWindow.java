package org.example.gui.tools.logviewer;

import org.example.gui.tools.logviewer.PollLogParser.Parsed;
import org.example.gui.tools.logviewer.PollLogParser.Row;
import org.jfree.chart.ChartFactory;
import org.jfree.chart.ChartPanel;
import org.jfree.chart.JFreeChart;
import org.jfree.data.time.Millisecond;
import org.jfree.data.time.TimeSeries;
import org.jfree.data.time.TimeSeriesCollection;

import javax.swing.BorderFactory;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.WindowConstants;
import java.awt.BorderLayout;
import java.awt.Container;
import java.awt.Dimension;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Date;
import java.util.List;
import java.util.Map;

/**
 * Окно «открыть файл опроса»: график значений по времени (JFreeChart).
 * Серии — по прибору/протоколу из файла (SumLog слона или .igmlog).
 */
public class LogViewerWindow extends JFrame {

    public LogViewerWindow(Path file) throws IOException {
        Parsed parsed = PollLogParser.parse(file, false);
        if (parsed.rows().isEmpty()) {
            throw new IllegalArgumentException(
                    "в файле не найдено строк с числовыми значениями: " + file.getFileName());
        }
        setTitle("Файл опроса — " + file.getFileName());
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        buildContent(parsed);
        setSize(new Dimension(1000, 620));
        setLocationByPlatform(true);
    }

    private void buildContent(Parsed parsed) {
        Container content = getContentPane();
        content.setLayout(new BorderLayout(8, 8));

        TimeSeriesCollection dataset = new TimeSeriesCollection();
        for (Map.Entry<String, List<String>> entry
                : parsed.columnsBySeries().entrySet()) {
            String seriesKey = entry.getKey();
            List<String> columns = entry.getValue();
            TimeSeries[] series = new TimeSeries[columns.size()];
            for (int i = 0; i < series.length; i++) {
                String title = columns.size() == 1
                        ? seriesKey
                        : seriesKey + " · " + columns.get(i);
                series[i] = new TimeSeries(title);
                dataset.addSeries(series[i]);
            }
            for (Row row : parsed.rows()) {
                if (!seriesKey.equals(row.seriesKey())) {
                    continue;
                }
                for (int i = 0; i < row.values().length && i < series.length; i++) {
                    if (!Double.isNaN(row.values()[i])) {
                        series[i].addOrUpdate(new Millisecond(new Date(row.time())),
                                row.values()[i]);
                    }
                }
            }
        }

        JFreeChart chart = ChartFactory.createTimeSeriesChart(
                "Опрос по времени",
                "Время",
                "Значение",
                dataset,
                true, true, false);
        ChartPanel chartPanel = new ChartPanel(chart);
        chartPanel.setPreferredSize(new Dimension(980, 560));
        content.add(chartPanel, BorderLayout.CENTER);

        JLabel footer = new JLabel("Строк: " + parsed.rows().size()
                + (parsed.skipped() > 0
                ? "   ·   пропущено повреждённых: " + parsed.skipped()
                : ""));
        footer.setBorder(BorderFactory.createEmptyBorder(4, 8, 4, 8));
        content.add(footer, BorderLayout.SOUTH);
    }
}
