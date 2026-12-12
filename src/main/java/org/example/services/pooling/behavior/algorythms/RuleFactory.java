package org.example.services.pooling.behavior.algorythms;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.util.List;
import java.util.Map;

import org.example.services.pooling.behavior.algorythms.serial.ComRule;

public class RuleFactory {
    public static ComRule createRule(Class<? extends ComRule> ruleClass,
                                     Map<String, String> params) throws InvocationTargetException,
                                         InstantiationException, IllegalAccessException {
        Constructor<?> constructor = ParamMetadata.selectConstructor(ruleClass);
        List<ParamMetadata> metadata = ParamMetadata.fromClass(ruleClass);
        Object[] args = new Object[metadata.size()];

        for (int i = 0; i < metadata.size(); i++) {
            ParamMetadata meta = metadata.get(i);
            String value = params.get(meta.getName());
            args[i] = convertValue(value, meta);
        }

        return (ComRule) constructor.newInstance(args);
    }
    private static Object convertValue(String value, ParamMetadata meta) {
        try {
            return switch (meta.getType()) {
                case "FLOAT" -> Float.parseFloat(value);
                case "INT" -> toIntOrLong(value, meta);
                case "BOOLEAN" -> Boolean.parseBoolean(value);
                default -> value; // STRING и другие
            };
        }
        catch (Exception e) {
            throw new IllegalArgumentException(
                    "Invalid value for parameter '" + meta.getName() + "': " + value, e
            );
        }
    }

    /**
     * Аннотация говорит {@code INT}, а конструктор OWON ждёт {@code long}.
     * {@code Integer} в {@code long} через reflection не подставляется.
     */
    private static Object toIntOrLong(String value, ParamMetadata meta) {
        int parsed = Integer.parseInt(value);
        Class<?> javaType = meta.getJavaType();
        if (javaType == long.class || javaType == Long.class) {
            return (long) parsed;
        }
        return parsed;
    }
}
