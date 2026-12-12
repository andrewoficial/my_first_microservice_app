package org.example.services.rule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.util.HashMap;
import java.util.Map;

import org.example.services.pooling.behavior.algorythms.ParamMetadata;
import org.example.services.pooling.behavior.algorythms.RuleFactory;
import org.example.services.pooling.behavior.algorythms.serial.ComRule;
import org.example.services.pooling.behavior.algorythms.serial.OwonVoltLinearRule;
import org.example.services.pooling.behavior.algorythms.serial.RuleParameter;
import org.example.services.pooling.behavior.algorythms.serial.RuleType;
import org.example.services.rule.RuleTestFixtures.AbstractParamRule;
import org.example.services.rule.RuleTestFixtures.BooleanParamRule;
import org.example.services.rule.RuleTestFixtures.CustomTypeRule;
import org.example.services.rule.RuleTestFixtures.FailingRule;
import org.example.services.rule.RuleTestFixtures.NoParamsRule;
import org.example.services.rule.RuleTestFixtures.PrivateCtorRule;
import org.example.services.rule.RuleTestFixtures.TwoConstructorsRule;
import org.example.services.rule.RuleTestFixtures.TypedParamsRule;
import org.example.services.rule.RuleTestFixtures.UnannotatedParamRule;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Characterization-тесты {@link RuleFactory}.
 *
 * <p>Фиксируем то, что код делает сейчас: первый declared-конструктор, разбор
 * типов по строке из {@link RuleParameter#type()}, сообщение об ошибке
 * конверсии и проброс reflection-исключений. Странности не исправляем.</p>
 */
class RuleFactoryTest {
    private static final float F_12_25 = 12.25f;
    private static final float F_24_5 = 24.5f;
    private static final float F_3_0 = 3.0f;
    private static final long L_1500 = 1500L;
    private static final int N_7 = 7;

    // ------------------------------------------------------------------
    // Успешное создание
    // ------------------------------------------------------------------

    @Test
    @DisplayName("createRule: реальное правило Owon создаётся из карты параметров (FLOAT/INT/STRING)")
    void createsRealOwonRuleFromParams() throws Exception {
        Map<String, String> params = Map.of(
                "Start Voltage", "1.5",
                "End Voltage", "24.5",
                "Step", "0.5",
                "Interval (ms)", "1500",
                "Rule description", "линейный тест"
        );

        ComRule rule = RuleFactory.createRule(
                RuleType.OWON_VOLTAGE_LINEAR.getRuleClass(), params);

        assertInstanceOf(OwonVoltLinearRule.class, rule);
        assertEquals(F_24_5, ((OwonVoltLinearRule) rule).getEndVoltage());
        assertEquals("линейный тест", rule.getDescription());
        // type = INT, а Java-параметр long: reflection применяет widening int -> long
        assertEquals(L_1500, rule.getNextPoolDelay());
        assertNotNull(rule.getRuleId());
    }

    @Test
    @DisplayName("createRule: FLOAT/INT/STRING преобразуются в типы конструктора")
    void convertsFloatIntAndString() throws Exception {
        TypedParamsRule rule = (TypedParamsRule) RuleFactory.createRule(
                TypedParamsRule.class,
                Map.of("start", "12.25", "count", "7", "label", "abc"));

        assertEquals(F_12_25, rule.start);
        assertEquals(N_7, rule.count);
        assertEquals("abc", rule.label);
    }

    @Test
    @DisplayName("createRule: FLOAT принимает целую строку и специальные значения parseFloat")
    void floatConversionUsesFloatParseFloat() throws Exception {
        TypedParamsRule integerString = (TypedParamsRule) RuleFactory.createRule(
                TypedParamsRule.class, Map.of("start", "3", "count", "1", "label", "x"));
        TypedParamsRule special = (TypedParamsRule) RuleFactory.createRule(
                TypedParamsRule.class,
                Map.of("start", "Infinity", "count", "1", "label", "x"));

        assertEquals(F_3_0, integerString.start);
        assertEquals(Float.POSITIVE_INFINITY, special.start);
    }

    @Test
    @DisplayName("createRule: BOOLEAN — Boolean.parseBoolean, не BOOST: 'yes' даёт false")
    void booleanConversionUsesBooleanParseBoolean() throws Exception {
        BooleanParamRule yes = (BooleanParamRule) RuleFactory.createRule(
                BooleanParamRule.class, Map.of("enabled", "true"));
        BooleanParamRule upper = (BooleanParamRule) RuleFactory.createRule(
                BooleanParamRule.class, Map.of("enabled", "TRUE"));
        BooleanParamRule nonsense = (BooleanParamRule) RuleFactory.createRule(
                BooleanParamRule.class, Map.of("enabled", "yes"));
        BooleanParamRule absent = (BooleanParamRule) RuleFactory.createRule(
                BooleanParamRule.class, Map.of());

        assertTrue(yes.enabled);
        assertTrue(upper.enabled);
        assertFalse(nonsense.enabled);
        assertFalse(absent.enabled);
    }

    @Test
    @DisplayName("createRule: неизвестный тип (CUSTOM) оставляет значение строкой")
    void unknownTypeFallsBackToString() throws Exception {
        CustomTypeRule rule = (CustomTypeRule) RuleFactory.createRule(
                CustomTypeRule.class, Map.of("mode", "123"));

        assertEquals("123", rule.mode);
    }

    @Test
    @DisplayName("createRule: отсутствующий STRING-параметр передаётся как null")
    void missingStringValueIsNull() throws Exception {
        TypedParamsRule rule = (TypedParamsRule) RuleFactory.createRule(
                TypedParamsRule.class, Map.of("start", "1", "count", "2"));

        assertNull(rule.label);
    }

    @Test
    @DisplayName("createRule: лишние ключи в карте игнорируются")
    void extraParamsAreIgnored() throws Exception {
        Map<String, String> params = new HashMap<>(Map.of(
                "start", "1", "count", "2", "label", "ok"));
        params.put("unknown", "ignored");

        TypedParamsRule rule = (TypedParamsRule) RuleFactory.createRule(TypedParamsRule.class, params);

        assertEquals("ok", rule.label);
    }

    @Test
    @DisplayName("createRule: класс без аннотированных параметров создаётся с пустой картой")
    void noAnnotatedParamsUsesEmptyArgs() throws Exception {
        assertInstanceOf(NoParamsRule.class, RuleFactory.createRule(NoParamsRule.class, Map.of()));
    }

    @Test
    @DisplayName("createRule: конструктор выбирается детерминированно и предпочитает аннотированные параметры")
    void annotatedConstructorIsSelected() throws Exception {
        Constructor<?> selected = ParamMetadata.selectConstructor(TwoConstructorsRule.class);
        String expectedName = selected.getParameters()[0].getAnnotation(RuleParameter.class).name();

        TwoConstructorsRule rule = (TwoConstructorsRule) RuleFactory.createRule(
                TwoConstructorsRule.class, Map.of(expectedName, "value"));

        assertEquals(expectedName, rule.source);
        assertEquals("value", rule.value);
    }

    // ------------------------------------------------------------------
    // Ошибки конверсии
    // ------------------------------------------------------------------

    @Test
    @DisplayName("createRule: битой FLOAT — IllegalArgumentException с точным сообщением и cause")
    void invalidFloatThrowsIllegalArgumentException() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> RuleFactory.createRule(
                        TypedParamsRule.class,
                        Map.of("start", "abc", "count", "1", "label", "x")));

        assertEquals("Invalid value for parameter 'start': abc", ex.getMessage());
        assertInstanceOf(NumberFormatException.class, ex.getCause());
    }

    @Test
    @DisplayName("createRule: INT с java-типом long передаётся как long, не Integer")
    void intAnnotationWithLongParameter() throws Exception {
        RuleTestFixtures.LongIntervalRule rule = (RuleTestFixtures.LongIntervalRule) RuleFactory.createRule(
                RuleTestFixtures.LongIntervalRule.class, Map.of("Interval (ms)", "1500"));

        assertEquals(L_1500, rule.delay);
    }

    @Test
    @DisplayName("createRule: битой INT — то же сообщение, cause NumberFormatException")
    void invalidIntThrowsIllegalArgumentException() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> RuleFactory.createRule(
                        TypedParamsRule.class,
                        Map.of("start", "1", "count", "not-a-number", "label", "x")));

        assertEquals("Invalid value for parameter 'count': not-a-number", ex.getMessage());
        assertInstanceOf(NumberFormatException.class, ex.getCause());
    }

    @Test
    @DisplayName("createRule: отсутствующий FLOAT — null в сообщении, cause NullPointerException")
    void missingFloatThrowsIllegalArgumentException() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> RuleFactory.createRule(
                        TypedParamsRule.class, Map.of("count", "1", "label", "x")));

        assertEquals("Invalid value for parameter 'start': null", ex.getMessage());
        assertInstanceOf(NullPointerException.class, ex.getCause());
    }

    @Test
    @DisplayName("createRule: BOOLEAN никогда не падает — любая строка даёт false")
    void invalidBooleanDoesNotThrow() throws Exception {
        BooleanParamRule rule = (BooleanParamRule) RuleFactory.createRule(
                BooleanParamRule.class, Map.of("enabled", "maybe"));

        assertFalse(rule.enabled);
    }

    @Test
    @DisplayName("createRule: null-карта параметров — NullPointerException (нет guard)")
    void nullParamsMapThrowsNullPointerException() {
        assertThrows(NullPointerException.class,
                () -> RuleFactory.createRule(TypedParamsRule.class, null));
    }

    // ------------------------------------------------------------------
    // Reflection-исключения и странности
    // ------------------------------------------------------------------

    @Test
    @DisplayName("createRule: исключение конструктора обёртывается в InvocationTargetException")
    void constructorExceptionIsWrapped() {
        InvocationTargetException ex = assertThrows(InvocationTargetException.class,
                () -> RuleFactory.createRule(FailingRule.class, Map.of("value", "boom")));

        assertInstanceOf(IllegalStateException.class, ex.getCause());
        assertEquals("constructor failed", ex.getCause().getMessage());
    }

    @Test
    @DisplayName("createRule: абстрактный класс — InstantiationException")
    void abstractClassThrowsInstantiationException() {
        assertThrows(InstantiationException.class,
                () -> RuleFactory.createRule(AbstractParamRule.class, Map.of("value", "x")));
    }

    @Test
    @DisplayName("createRule: приватный конструктор — IllegalAccessException")
    void privateConstructorThrowsIllegalAccessException() {
        assertThrows(IllegalAccessException.class,
                () -> RuleFactory.createRule(PrivateCtorRule.class, Map.of("value", "x")));
    }

    @Test
    @DisplayName("createRule: неаннотированный параметр отвергается с понятным сообщением (баг №13 исправлен)")
    void unannotatedParameterFailsWithClearMessage() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> RuleFactory.createRule(UnannotatedParamRule.class, Map.of("kept", "x")));

        assertTrue(ex.getMessage().contains("not annotated with @RuleParameter"),
                "Неожиданное сообщение: " + ex.getMessage());
    }
}
