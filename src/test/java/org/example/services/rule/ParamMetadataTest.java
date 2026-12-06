package org.example.services.rule;

import org.example.services.pooling.behavior.algorythms.ParamMetadata;
import org.example.services.rule.RuleTestFixtures.DefaultsRule;
import org.example.services.rule.RuleTestFixtures.NoParamsRule;
import org.example.services.rule.RuleTestFixtures.TwoConstructorsRule;
import org.example.services.rule.RuleTestFixtures.TypedParamsRule;
import org.example.services.rule.RuleTestFixtures.UnannotatedParamRule;
import org.example.services.pooling.behavior.algorythms.serial.RuleParameter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Constructor;
import java.lang.reflect.Parameter;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Characterization-тесты {@link ParamMetadata}: что попадает в метаданные
 * аннотированных параметров конструктора и как работают Lombok-геттеры/сеттеры.
 */
class ParamMetadataTest {

    @Test
    @DisplayName("fromClass: все аннотированные параметры в порядке объявления и с их атрибутами")
    void fromClassExtractsAnnotatedParametersInOrder() {
        List<ParamMetadata> metadata = ParamMetadata.fromClass(TypedParamsRule.class);

        assertEquals(3, metadata.size());
        assertEquals("start", metadata.get(0).getName());
        assertEquals("Initial value", metadata.get(0).getDescription());
        assertEquals("FLOAT", metadata.get(0).getType());
        assertEquals(0.0, metadata.get(0).getMin());
        assertEquals(24.0, metadata.get(0).getMax());
        assertArrayEquals(new String[]{"1", "2"}, metadata.get(0).getOptions());
        assertEquals(float.class, metadata.get(0).getJavaType());

        assertEquals("count", metadata.get(1).getName());
        assertEquals("INT", metadata.get(1).getType());
        assertEquals(int.class, metadata.get(1).getJavaType());

        assertEquals("label", metadata.get(2).getName());
        assertEquals("STRING", metadata.get(2).getType());
        assertEquals(String.class, metadata.get(2).getJavaType());
    }

    @Test
    @DisplayName("fromClass: неаннотированный параметр — понятная ошибка (баг №13 исправлен)")
    void fromClassRejectsUnannotatedParameters() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> ParamMetadata.fromClass(UnannotatedParamRule.class));

        assertTrue(ex.getMessage().contains("not annotated with @RuleParameter"),
                "Неожиданное сообщение: " + ex.getMessage());
    }

    @Test
    @DisplayName("fromClass: конструктор без параметров даёт пустой список")
    void fromClassReturnsEmptyListForNoParams() {
        assertTrue(ParamMetadata.fromClass(NoParamsRule.class).isEmpty());
    }

    @Test
    @DisplayName("fromClass: конструктор выбирается через selectConstructor")
    void fromClassUsesSelectedConstructor() {
        Constructor<?> selected = ParamMetadata.selectConstructor(TwoConstructorsRule.class);
        String expectedName = selected.getParameters()[0].getAnnotation(RuleParameter.class).name();

        List<ParamMetadata> metadata = ParamMetadata.fromClass(TwoConstructorsRule.class);

        assertEquals(1, metadata.size());
        assertEquals(expectedName, metadata.get(0).getName());
    }

    @Test
    @DisplayName("ParamMetadata(Parameter, annotation): копирует все поля аннотации и javaType")
    void constructorCopiesAnnotationAndParameter() throws Exception {
        Constructor<?> ctor = TypedParamsRule.class.getDeclaredConstructors()[0];
        Parameter parameter = ctor.getParameters()[0];
        RuleParameter annotation = parameter.getAnnotation(RuleParameter.class);
        assertNotNull(annotation);

        ParamMetadata meta = new ParamMetadata(parameter, annotation);

        assertEquals("start", meta.getName());
        assertEquals("Initial value", meta.getDescription());
        assertEquals("FLOAT", meta.getType());
        assertEquals(0.0, meta.getMin());
        assertEquals(24.0, meta.getMax());
        assertArrayEquals(new String[]{"1", "2"}, meta.getOptions());
        assertEquals(float.class, meta.getJavaType());
    }

    @Test
    @DisplayName("ParamMetadata: значения по умолчанию аннотации (@RuleParameter(name=...))")
    void annotationDefaultsArePreserved() throws Exception {
        Constructor<?> ctor = DefaultsRule.class.getDeclaredConstructors()[0];
        Parameter parameter = ctor.getParameters()[0];

        ParamMetadata meta = new ParamMetadata(parameter, parameter.getAnnotation(RuleParameter.class));

        assertEquals("onlyName", meta.getName());
        assertEquals("", meta.getDescription());
        assertEquals("STRING", meta.getType());
        assertEquals(Double.MIN_VALUE, meta.getMin());
        assertEquals(Double.MAX_VALUE, meta.getMax());
        assertArrayEquals(new String[]{}, meta.getOptions());
        assertEquals(String.class, meta.getJavaType());
    }

    @Test
    @DisplayName("ParamMetadata: Lombok-сеттеры меняют все поля")
    void settersChangeAllFields() throws Exception {
        Constructor<?> ctor = DefaultsRule.class.getDeclaredConstructors()[0];
        Parameter parameter = ctor.getParameters()[0];
        ParamMetadata meta = new ParamMetadata(parameter, parameter.getAnnotation(RuleParameter.class));

        meta.setName("newName");
        meta.setDescription("newDescription");
        meta.setType("INT");
        meta.setMin(1.5);
        meta.setMax(9.5);
        meta.setOptions(new String[]{"a", "b"});
        meta.setJavaType(Integer.class);

        assertEquals("newName", meta.getName());
        assertEquals("newDescription", meta.getDescription());
        assertEquals("INT", meta.getType());
        assertEquals(1.5, meta.getMin());
        assertEquals(9.5, meta.getMax());
        assertArrayEquals(new String[]{"a", "b"}, meta.getOptions());
        assertEquals(Integer.class, meta.getJavaType());
    }
}
