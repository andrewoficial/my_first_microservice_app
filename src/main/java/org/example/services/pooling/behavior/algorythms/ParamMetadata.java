package org.example.services.pooling.behavior.algorythms;

import java.lang.reflect.Constructor;
import java.lang.reflect.Parameter;
import java.util.ArrayList;
import java.util.List;

import lombok.Getter;
import lombok.Setter;
import org.example.services.pooling.behavior.algorythms.serial.RuleParameter;

public class ParamMetadata {
    private static final int N_10 = 10;
    private static final int N_1000 = 1000;

    @Getter @Setter
    String name;
    @Getter @Setter
    String description;
    @Getter @Setter
    String type; // не для валидации (FLOAT, INT и т.п.)
    @Getter @Setter
    double min;
    @Getter @Setter
    double max;
    @Getter @Setter
    String [] options;
    @Getter @Setter
    Class<?> javaType; // реальный тип в Java (float, int и т.п.)

    public ParamMetadata(Parameter param, RuleParameter annotation) {
        this.name = annotation.name();
        this.description = annotation.description();
        this.type = annotation.type();
        this.min = annotation.min();
        this.max = annotation.max();
        this.options = annotation.options();
        this.javaType = param.getType();
    }

    /**
     * Выбирает конструктор правила один раз и одинаково для {@link #fromClass(Class)}
     * и {@link RuleFactory}: сначала полностью аннотированный, затем с наибольшим
     * числом аннотированных параметров. При равенстве сохраняется порядок объявления.
     */
    public static Constructor<?> selectConstructor(Class<?> ruleClass) {
        Constructor<?>[] constructors = ruleClass.getDeclaredConstructors();
        if (constructors.length == 0) {
            throw new IllegalArgumentException("No constructors found for rule " + ruleClass.getName());
        }
        Constructor<?> best = constructors[0];
        int bestScore = score(best);
        for (int i = 1; i < constructors.length; i++) {
            int score = score(constructors[i]);
            if (score > bestScore) {
                best = constructors[i];
                bestScore = score;
            }
        }
        return best;
    }

    private static int score(Constructor<?> constructor) {
        Parameter[] parameters = constructor.getParameters();
        int annotated = 0;
        for (Parameter parameter : parameters) {
            if (parameter.isAnnotationPresent(RuleParameter.class)) {
                annotated++;
            }
        }
        boolean fullyAnnotated = annotated == parameters.length;
        return (fullyAnnotated ? N_1000 : 0) + annotated * N_10 + parameters.length;
    }

    public static List<ParamMetadata> fromClass(Class<?> ruleClass) {
        Constructor<?> constructor = selectConstructor(ruleClass);
        Parameter[] parameters = constructor.getParameters();
        List<ParamMetadata> metadataList = new ArrayList<>(parameters.length);
        for (int i = 0; i < parameters.length; i++) {
            Parameter param = parameters[i];
            RuleParameter annotation = param.getAnnotation(RuleParameter.class);
            if (annotation == null) {
                throw new IllegalArgumentException(
                        "Constructor parameter #" + i + " (" + param.getType().getName()
                                + ") of " + ruleClass.getName()
                                + " is not annotated with @RuleParameter");
            }
            metadataList.add(new ParamMetadata(param, annotation));
        }
        return metadataList;
    }
}
