package org.example.services.properties;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Properties;

import lombok.extern.slf4j.Slf4j;

@Slf4j
public class MyPropertiesSettingsLoader {
    private final MyPropertiesFileHandler fileHandler;
    private final Properties properties;

    public MyPropertiesSettingsLoader(MyPropertiesFileHandler fileHandler, Properties properties) {
        this.fileHandler = fileHandler;
        this.properties = properties;
    }

    public boolean getBoolean(String name, boolean defaultValue) {
        if (name == null) {
            log.warn("в loadBooleanByName не передано название параметра ");
            return defaultValue;
        }

        if (! properties.containsKey(name)) {
            log.warn("в configAccess.properties отсутствует свойство: " + name + ". Он будет добавлен и установлен в " +
                defaultValue);
            properties.put(name, String.valueOf(defaultValue));
            fileHandler.updateFileFromProperties(properties);
            return defaultValue;
        }
        if (properties.getProperty(name) == null) {
            log.warn("в configAccess.properties найдено свойтво: " + name +
                ". Но ему не задан параметр. Он будет установлен в " + defaultValue);
            properties.setProperty(name, String.valueOf(defaultValue));
            fileHandler.updateFileFromProperties(properties);
            return defaultValue;
        }

        try {
            return Boolean.parseBoolean(properties.getProperty(name));
        }
        catch (NumberFormatException exception) {
            log.warn("configAccess.properties содержит недопустимое значение параметра " + name +
                ". Он будет установлен " + defaultValue);
            properties.setProperty(name, String.valueOf(defaultValue));
            fileHandler.updateFileFromProperties(properties);
            return defaultValue;
        }
    }

    public int getInt(String name, int defaultValue) {
        if (name == null) {
            log.warn("в loadIntByName не передано название параметра ");
            return defaultValue;
        }

        if (! properties.containsKey(name)) {
            log.warn("в configAccess.properties отсутствует свойство: " + name + ". Он будет добавлен и установлен в " +
                defaultValue);
            properties.put(name, String.valueOf(defaultValue));
            fileHandler.updateFileFromProperties(properties);
        }
        if (properties.getProperty(name) == null) {
            log.warn("в configAccess.properties найдено свойтво: " + name +
                ". Но ему не задан параметр. Он будет установлен в " + defaultValue);
            properties.setProperty(name, String.valueOf(defaultValue));
            fileHandler.updateFileFromProperties(properties);
            return defaultValue;
        }

        try {
            return Integer.parseInt(properties.getProperty(name));
        }
        catch (NumberFormatException exception) {
            log.warn("configAccess.properties содержит недопустимое значение параметра " + name +
                ". Он будет установлен в " + defaultValue);
            properties.setProperty(name, String.valueOf(defaultValue));
            fileHandler.updateFileFromProperties(properties);
            return defaultValue;
        }
    }

    public double getDouble(String name, double defaultValue) {
        if (name == null) {
            log.warn("в loadIntByName не передано название параметра ");
            return defaultValue;
        }

        if (! properties.containsKey(name)) {
            log.warn("в configAccess.properties отсутствует свойство: " + name + ". Он будет добавлен и установлен в " +
                defaultValue);
            properties.put(name, String.valueOf(defaultValue));
            fileHandler.updateFileFromProperties(properties);
        }
        if (properties.getProperty(name) == null) {
            log.warn("в configAccess.properties найдено свойтво: " + name +
                ". Но ему не задан параметр. Он будет установлен в " + defaultValue);
            properties.setProperty(name, String.valueOf(defaultValue));
            fileHandler.updateFileFromProperties(properties);
            return defaultValue;
        }

        try {
            return Double.parseDouble(properties.getProperty(name));
        }
        catch (NumberFormatException exception) {
            log.warn("configAccess.properties содержит недопустимое значение параметра " + name +
                ". Он будет установлен в " + defaultValue);
            properties.setProperty(name, String.valueOf(defaultValue));
            fileHandler.updateFileFromProperties(properties);
            return defaultValue;
        }
    }

    public String getString(String name, String defaultValue) {
        if (name == null) {
            log.warn("в loadStringByName не передано название параметра");
            return "";
        }

        if (defaultValue == null) {
            log.warn("в loadStringByName не передано значение по умолчанию");
            return "";
        }

        if (!properties.containsKey(name)) {
            log.warn("в configAccess.properties отсутствует свойство: " + name +
                ". Он будет добавлен и установлен в значение " + defaultValue);
            properties.put(name, defaultValue);
            fileHandler.updateFileFromProperties(properties);
            return defaultValue;
        }

        if (properties.getProperty(name) == null) {
            log.warn("в configAccess.properties найдено свойство: " + name +
                ". Но ему не задан параметр. Он будет установлен в значение " + defaultValue);
            properties.setProperty(name, defaultValue);
            fileHandler.updateFileFromProperties(properties);
            return defaultValue;
        }

        String value = properties.getProperty(name);
        if (value.isEmpty()) {
            log.warn("configAccess.properties содержит пустое значение для параметра " + name +
                ". Оно будет заменено на " + defaultValue);
            properties.setProperty(name, defaultValue);
            fileHandler.updateFileFromProperties(properties);
            return defaultValue;
        }

        return value;
    }

    public String[] getStringArray(String name, String defaultValue, int minSize) {
        if (minSize < 0) {
            log.warn("в loadStringByName не передано минимальное количество элементов");
            return null;
        }

        if (name == null) {
            log.warn("в loadStringByName не передано название параметра");
            return null;
        }

        if (defaultValue == null) {
            log.warn("в loadStringByName не передано значение по умолчанию");
            defaultValue = "";
        }

        fileHandler.registerArrayKey(name);
        Optional<List<String>> stored = fileHandler.loadArray(name);
        if (stored.isPresent()) {
            return padStringArray(stored.get().toArray(new String[0]), minSize, defaultValue);
        }

        if (! properties.containsKey(name)) {
            log.warn("в configAccess.properties отсутствует свойство: " + name + ". Он будет заполнен " + minSize +
                " элементами по умолчанию " + defaultValue);
            return createAndSaveDefaultArray(minSize, name, defaultValue);
        }

        return padStringArray(properties.getProperty(name).split(", "), minSize, defaultValue);
    }

    /**
     * Дополняет строковый массив до {@code minSize} значением по умолчанию.
     * Симметрично {@link #getIntegerArray}: иначе массивы вкладок/идентификаторов
     * получаются разной длины, и связки не восстанавливаются.
     */
    private String[] padStringArray(String[] values, int minSize, String defaultValue) {
        if (values.length >= minSize) {
            return values;
        }
        String[] padded = new String[minSize];
        Arrays.fill(padded, defaultValue);
        System.arraycopy(values, 0, padded, 0, values.length);
        return padded;
    }

    private String [] createAndSaveDefaultArray(int minSize, String name, String defaultValue) {
        String[] result = new String[minSize];
        Arrays.fill(result, defaultValue);
        fileHandler.stageArray(name, Arrays.asList(result));
        properties.put(name, String.join(", ", result));
        fileHandler.updateFileFromProperties(properties);
        return result;
    }

    public Integer[] getIntegerArray(String name, Integer defaultValue, int minSize) {
        Integer array [];
        if (minSize < 0) {
            log.warn("в loadStringByName не передано минимальное количество элементов");
            throw new IllegalArgumentException("Минимальный размер массива не может быть отрицательным.");
        }

        if (name == null) {
            log.warn("в loadStringByName не передано название параметра");
            throw new IllegalArgumentException("Название параметра не может быть null или пустым.");
        }

        if (defaultValue == null) {
            log.warn("в loadStringByName не передано значение по умолчанию");
            defaultValue = 0;
        }

        fileHandler.registerArrayKey(name);
        Optional<List<String>> stored = fileHandler.loadArray(name);
        if (stored.isPresent()) {
            return readIntegerArray(name, stored.get(), defaultValue, minSize);
        }

        if (! properties.containsKey(name)) {
            log.warn("Свойство '" + name + "' отсутствует. Создается массив из " + minSize +
                " элементов по умолчанию: " + defaultValue);
            array = createDefaultArray(minSize, name, defaultValue);
            saveIntegerArray(name, array);
            return array;
        }

        // Чтение значения из properties
        String propertyValue = properties.getProperty(name);
        String[] parts = propertyValue.split(",\\s*");

        // Преобразование строк в числа с обработкой ошибок
        Integer[] result = new Integer[parts.length];
        boolean wasException = false;
        for (int i = 0; i < parts.length; i++) {
            try {
                result[i] = Integer.parseInt(parts[i]);
            }
            catch (NumberFormatException e) {
                log.warn("Ошибка преобразования элемента '" + parts[i] +
                    "' в число. Используется значение по умолчанию: " + defaultValue, e);
                wasException = true;
                result[i] = defaultValue;
            }
        }

        // Если размер массива меньше минимального, заполняем недостающие элементы значением по умолчанию
        if (result.length < minSize) {
            log.warn("Размер массива '" + name + "' меньше минимального (" + result.length + " < " + minSize +
                "). Дополняется до " + minSize + " элементов значением: " + defaultValue);
            Integer [] newResult = new Integer[minSize];
            Arrays.fill(newResult, defaultValue);
            for (int i = 0; i < result.length; i++) {
                newResult [i] = result[i];
            }
            //нет времени выяснять что с ней
            //newResult = Arrays.copyOfRange(result, 0, result.length - 1);

            saveIntegerArray(name, newResult);
            log.warn("Был создан и сохранен массив значений параметра  '" + name + "' он имеет вид:" +
                Arrays.toString(newResult));
            return newResult;
        }
        if (wasException) {
            saveIntegerArray(name, result);
        }
        return result;
    }

    /**
     * Числовой массив из v2 уже разложен по элементам; добиваем до minSize
     * и сохраняем только если что-то дополнили или не разобрали.
     */
    private Integer[] readIntegerArray(String name, List<String> stored, Integer defaultValue, int minSize) {
        int size = Math.max(stored.size(), minSize);
        Integer[] result = new Integer[size];
        boolean changed = size != stored.size();
        for (int i = 0; i < size; i++) {
            if (i >= stored.size()) {
                result[i] = defaultValue;
                continue;
            }
            try {
                result[i] = Integer.parseInt(stored.get(i).trim());
            }
            catch (NumberFormatException e) {
                log.warn("Ошибка преобразования элемента '{}' в число. Используется значение по умолчанию: {}",
                        stored.get(i), defaultValue);
                result[i] = defaultValue;
                changed = true;
            }
        }
        if (changed) {
            saveIntegerArray(name, result);
        }
        return result;
    }

    private Integer [] createDefaultArray(int minSize, String name, Integer defaultValue) {
        Integer[] result = new Integer[minSize];
        Arrays.fill(result, defaultValue);
        saveIntegerArray(name, result);
        return result;
    }

    public void setString(String name, String parameter) {
        if (name == null || name.isEmpty()) {
            log.warn("в setString не передано название параметра");
            return;
        }

        if (parameter == null || parameter.isEmpty()) {
            log.warn("в setString не передано значение параметра при установке " + name);
            return;
        }

        putOrUpdateProperty(name, parameter);
        fileHandler.updateFileFromProperties(properties);

    }

    public void setStringArray(String name, String [] parameters, boolean makeNullEmpty) {
        if (makeNullEmpty) {
            String [] notNullContainArray = new String[parameters.length];
            for (int i = 0; i < parameters.length; i++) {
                if (parameters[i] == null) {
                    notNullContainArray [i] = "";
                }
                else {
                    notNullContainArray [i] = parameters[i];
                }
            }
            parameters = notNullContainArray;
        }
        List<String> staged = Arrays.stream(parameters)
                .map(String::valueOf)
                .toList();
        fileHandler.stageArray(name, staged);
        String arrayAsString = String.join(", ", staged);
        putOrUpdateProperty(name, arrayAsString);
        fileHandler.updateFileFromProperties(properties);

    }

    public void setBoolean(String name, boolean stat) {
        putOrUpdateProperty(name, String.valueOf(stat));
        fileHandler.updateFileFromProperties(properties);

    }

    public void setInt(String name, int value) {
        putOrUpdateProperty(name, String.valueOf(value));
        fileHandler.updateFileFromProperties(properties);
    }

    public void saveIntegerArray(String name, Integer [] array) {
        List<String> staged = Arrays.stream(array)
                .map(String::valueOf)
                .toList();
        fileHandler.stageArray(name, staged);
        String arrayAsString = String.join(", ", staged);
        putOrUpdateProperty(name, arrayAsString);
        fileHandler.updateFileFromProperties(properties);
    }

    private void putOrUpdateProperty(String name, String property) {
        if (properties.containsKey(name)) {
            properties.setProperty(name, property);
        }
        else {
            properties.put(name, property);
        }
    }
}
