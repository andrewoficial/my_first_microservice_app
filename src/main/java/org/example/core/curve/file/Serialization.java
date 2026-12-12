package org.example.core.curve.file;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.util.ArrayList;
import java.util.List;

import lombok.extern.slf4j.Slf4j;
import org.example.core.curve.CurveData;
import org.example.core.curve.CurveDataTypes;
import org.example.core.curve.CurveMetaData;

@Slf4j
public class Serialization {
    private static final int DEFAULT_SET_POINT = 800;
    private static final int DEFAULT_BREAKPOINTS = 99999;
    private static final int SKIP_CURVE_HEADER = 5;
    private static final int SKIP_340_HEADER = 8;
    private static final int MIN_340_LINE = 24;
    private static final int SLOT_COLUMN = 3;
    private static final int UNITS_START = 5;
    private static final int UNITS_END = 19;
    private static final int TEMPERATURE_START = 19;

    public CurveMetaData fileHeaderToCurveMetaData(String fileHeader) { //updateCurveMetaDara
        log.info("Начинаю разбор метаданных");
        CurveMetaData CurveMetaData = new CurveMetaData();
        if (fileHeader == null || fileHeader.isEmpty()) {
            log.warn("fileHeader == null || fileHeader.isEmpty()");
            return null;
        }

        String[] fileStrings = fileHeader.split("\n");
        if (fileStrings.length == 0) {
            log.warn("fileStrings.length == 0");
        }

        for (String fileString : fileStrings) {
            log.info("Рассматриваю строку: " + fileString);

            if (fileString.startsWith("Sensor Model:")) {
                String value = fileString.replace("Sensor Model:", "").trim();
                CurveMetaData.setSensorModel(value);
            }
            else if (fileString.startsWith("Serial Number:")) {
                CurveMetaData.setSerialNumber(fileString.replace("Serial Number:", "").trim());
            }
            else if (fileString.startsWith("Data Format:")) {
                String dataFormat = fileString.replace("Data Format:", "");
                if (dataFormat.contains("\t")) { //curve
                    log.info("  Определяю тип данных для формата curve ");
                    dataFormat = dataFormat.trim();
                    dataFormat = dataFormat.replace("    ", "\t");
                    try {
                        Integer foundedNumber = Integer.parseInt(dataFormat.split("\t")[0]);
                        System.out.println("foundedNumber in Curve: " + foundedNumber);
                        CurveMetaData.setDataFormat(CurveDataTypes.getByValue(foundedNumber));
                    }
                    catch (NumberFormatException ex) {
                        log.warn(ex.getMessage());
                    }
                }
                else {
                    log.info("  Определяю тип данных для формата 340 ");
                    log.info("  Строка для разбора: " + fileString);
                    try {
                        if (!fileString.contains(":") || !fileString.contains("(")) {
                            log.warn("Data format does not contain ':' or '('");
                            break;
                        }

                        String[] parts = fileString.split("[:()]");

                        String numberPart = parts[1].trim();
                        Integer num = Integer.parseInt(numberPart);
                        log.info("  Разобрано число " + num);
                        CurveMetaData.setDataFormat(CurveDataTypes.getByValue(num));
                        log.info("Установлен параметр " + CurveMetaData.getDataFormat());

                    }
                    catch (Exception e) {
                        // Если что-то пошло не так (например, число не парсится)
                        log.error(e.getMessage());
                    }
                }
                if (CurveMetaData.getDataFormat() == null) {
                    // Если число не удалось распарсить, устанавливаем значение по умолчанию
                    CurveMetaData.setDataFormat(CurveDataTypes.getByValue(2));
                    log.error("Был установлен тип данных по умолчанию!");
                }
            }
            else if (fileString.startsWith("SetPoint Limit:")) {
                String setPointsLimitString = fileString.replace("SetPoint Limit:", "").trim();
                Integer setPointLimit = DEFAULT_SET_POINT;
                if (setPointsLimitString.isEmpty()) {
                    log.warn("Set points limit is empty");
                    CurveMetaData.setSetPointLimit(setPointLimit);
                    continue;
                }

                if (setPointsLimitString.contains("      ")) {
                    setPointsLimitString = setPointsLimitString.split("      ")[0];
                    setPointsLimitString = setPointsLimitString.trim();
                }
                try {
                    setPointLimit = Integer.parseInt(setPointsLimitString);
                }
                catch (NumberFormatException ex) {
                    log.warn(ex.getMessage());
                    CurveMetaData.setSetPointLimit(setPointLimit);
                    continue;
                }
                CurveMetaData.setSetPointLimit(setPointLimit);
            }
            else if (fileString.startsWith("Temperature coefficient:")) {
                String temperatureCoefficient = fileString.replace("Temperature coefficient:", "").trim();
                CurveMetaData.setTemperatureCoefficient(temperatureCoefficient);
            }
            else if (fileString.startsWith("Number of Breakpoints:")) {
                String numberOfBreakpoints = fileString.replace("Number of Breakpoints:", "").trim();
                Integer numberOfBreakpointsInt = DEFAULT_BREAKPOINTS;
                try {
                    numberOfBreakpointsInt = Integer.parseInt(numberOfBreakpoints);
                }
                catch (NumberFormatException ex) {
                    log.warn(ex.getMessage());
                    CurveMetaData.setNumberOfBreakpoints(numberOfBreakpointsInt);
                    continue;
                }
                CurveMetaData.setNumberOfBreakpoints(numberOfBreakpointsInt);
            }
        }
        return CurveMetaData;
    }

    public CurveData deserializeCurveData(File file) throws CurveFileSerializationException {
        CurveData curveOpenedData = new CurveData();
        try (BufferedReader reader = new BufferedReader(new FileReader(file))) {
            log.info("Начинаю чтение файла " + file.getName());
            List<String[]> tableData = new ArrayList<>();
            String line;
            int lineCount = 0;
            StringBuilder sb = new StringBuilder();
            int needLineScip = SKIP_CURVE_HEADER;
            if (file.getName().endsWith(".340")) {
                needLineScip = SKIP_340_HEADER;
            }
            else if (file.getName().endsWith(".curve")) {
                needLineScip = SKIP_CURVE_HEADER;
            }
            else {
                log.warn("Неопознанный формат файла");
                throw new CurveFileSerializationException("Неопознанный формат файла" + file.getName());
            }
            // Пропуск заголовков (первые n строк)
            line = reader.readLine();
            while (line != null && lineCount < needLineScip) {
                sb.append(line);
                sb.append("\n");
                lineCount++;
                line = reader.readLine();
            }
            log.info("Считан заголовок: [\n" + sb.toString() + "\n]");
            // Чтение данных

            while (line != null) {

                String[] parts = new String[2];
                if (file.getName().endsWith(".340")) {
                    //log.info("Ориентируюсь на позиции в строке");
                    if (line.length() < MIN_340_LINE) {
                        log.warn("Слишком короткая строка: [" + line.length() + "] в файле ["
                                + file.getName() + "] при том, что было пропущено ["
                                + lineCount + "] строк. Пропускаю ее.");
                        log.warn(line);
                        line = reader.readLine();
                        continue;
                    }
                    if (!(line.charAt(SLOT_COLUMN) == ' ')) {
                        log.warn("Неверное положение пробела после номера строки: " + line.charAt(SLOT_COLUMN));
                        line = reader.readLine();
                        continue;
                    }
                    String lineNumber = line.substring(0, SLOT_COLUMN);
                    lineNumber = lineNumber.trim();

                    String units = line.substring(UNITS_START, UNITS_END);
                    units = units.trim();

                    String temperature = line.substring(TEMPERATURE_START, line.length() - 1);
                    temperature = temperature.trim();

                    parts[0] = units;
                    parts[1] = temperature;

                }
                else {
                    //log.info("Ориентируюсь на нарезку");
                    parts = line.split("\t"); // Разделитель - табуляция


                }

                if (parts.length == 2) {
                    tableData.add(parts);
                }

                line = reader.readLine();
            }
            CurveMetaData curveOpenedMetaData;

            curveOpenedMetaData = fileHeaderToCurveMetaData(sb.toString()); //updateCurveMetaDara


            curveOpenedData.setCurveMetaData(curveOpenedMetaData);

            for (String[] row : tableData) {
                curveOpenedData.addCurvePointFromString(row[0], row[1]);
            }

        }
        catch (Exception ex) {
            throw new CurveFileSerializationException("Ошибка чтения файла: " + ex.getMessage());
        }
        log.info("Возвращаю curveOpenedData с форматом данных"
                + curveOpenedData.getCurveMetaData().getDataFormat()
                + " и его статус самопроверки " + curveOpenedData.isConsistent());
        return curveOpenedData;
    }

}
