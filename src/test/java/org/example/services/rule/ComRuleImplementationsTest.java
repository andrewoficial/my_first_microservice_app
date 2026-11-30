package org.example.services.rule;

import org.example.device.protOwonSpe3051.OWON_SPE3051;
import org.example.services.rule.com.MipexZeroingRule;
import org.example.services.rule.com.OwonVoltLinearRule;
import org.example.services.rule.com.OwonVoltSinusRule;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Characterization-тесты конкретных реализаций {@code ComRule} из этого пакета. */
class ComRuleImplementationsTest {

    /**
     * getStrEndian() возвращает байты {13, 10}, но в правилах используется
     * {@code StringBuilder.append(byte)} — он разрешается в append(int) и
     * дописывает десятичные числа "13" и "10", а не CR/LF. Не исправляем.
     */
    private static final String END = "1310";

    @Test
    @DisplayName("MipexZeroingRule: константные заглушки всех методов интерфейса")
    void mipexZeroingRuleIsAStub() {
        MipexZeroingRule rule = new MipexZeroingRule();

        assertEquals("ZERO2", rule.generateCommand());
        assertEquals("", rule.getRuleId());
        assertEquals("", rule.getDescription());
        assertNull(rule.getRuleType());
        assertEquals(0, rule.getNextPoolDelay());
        assertFalse(rule.isActiveRule());
        assertNull(rule.getTargetDevice());
        assertFalse(rule.isTimeForAction());
        assertFalse(rule.isWaitingForAnswer());

        rule.setWaitingForAnswer(true);
        assertFalse(rule.isWaitingForAnswer(), "setWaitingForAnswer — пустая заглушка");

        rule.processResponse(new byte[]{1});
        rule.reset();
        rule.updateState();
        assertEquals("ZERO2", rule.generateCommand());
    }

    @Test
    @DisplayName("OwonVoltLinearRule: параметры конструктора доступны через геттеры")
    void linearRuleExposesConstructorParams() {
        OwonVoltLinearRule rule = new OwonVoltLinearRule(1f, 3f, 1f, 100L, "linear");

        assertNotNull(rule.getRuleId());
        assertEquals(3f, rule.getEndVoltage());
        assertEquals(100L, rule.getNextPoolDelay());
        assertEquals("linear", rule.getDescription());
        assertFalse(rule.isActiveRule());
        assertNull(rule.getRuleType());
        assertInstanceOf(OWON_SPE3051.class, rule.getTargetDevice());
    }

    @Test
    @DisplayName("OwonVoltLinearRule: generateCommand идёт по шагу и зацикливается на endVoltage")
    void linearRuleGeneratesVoltageSequence() {
        OwonVoltLinearRule rule = new OwonVoltLinearRule(1f, 3f, 1f, 100L, "linear");

        assertEquals("VOLT 1.00" + END, rule.generateCommand());
        assertEquals("VOLT 2.00" + END, rule.generateCommand());
        assertEquals("VOLT 3.00" + END, rule.generateCommand());
        assertEquals("VOLT 1.00" + END, rule.generateCommand(), "после превышения endVoltage — сброс на start");
    }

    @Test
    @DisplayName("OwonVoltLinearRule: isTimeForAction пропускает интервал и блокируется сразу после срабатывания")
    void linearRuleTimeForAction() {
        OwonVoltLinearRule rule = new OwonVoltLinearRule(1f, 3f, 1f, 100L, "linear");

        assertTrue(rule.isTimeForAction(), "в конструкторе millisPrev = now - delay*100");
        assertFalse(rule.isTimeForAction(), "сразу после срабатывания millisPrev обновлён");
    }

    @Test
    @DisplayName("OwonVoltLinearRule: waiting-флаг переключается, processResponse/reset/updateState — no-op")
    void linearRuleWaitingFlagAndNoOpMethods() {
        OwonVoltLinearRule rule = new OwonVoltLinearRule(1f, 3f, 1f, 100L, "linear");

        rule.setWaitingForAnswer(true);
        assertTrue(rule.isWaitingForAnswer());
        rule.setWaitingForAnswer(false);
        assertFalse(rule.isWaitingForAnswer());

        rule.processResponse(new byte[]{1});
        rule.reset();
        rule.updateState();
        assertEquals(3f, rule.getEndVoltage());
        assertEquals("VOLT 1.00" + END, rule.generateCommand());
    }

    @Test
    @DisplayName("OwonVoltSinusRule: generateCommand начинается со среднего напряжения и двигается по синусу")
    void sinusRuleGeneratesSineSequence() {
        OwonVoltSinusRule rule = new OwonVoltSinusRule(0f, 4f, 1f, 100L, "sinus");

        assertEquals("VOLT 2.00" + END, rule.generateCommand());
        // phase += step / amplitude = 0.5; 2 + 2 * sin(0.5) ≈ 2.95888
        assertEquals("VOLT 2.96" + END, rule.generateCommand());
    }

    @Test
    @DisplayName("OwonVoltSinusRule: нулевая амплитуда (start == end) не делит на ноль")
    void sinusRuleWithZeroAmplitudeStaysConstant() {
        OwonVoltSinusRule rule = new OwonVoltSinusRule(5f, 5f, 1f, 100L, "sinus");

        assertEquals("VOLT 5.00" + END, rule.generateCommand());
        assertEquals("VOLT 5.00" + END, rule.generateCommand());
    }

    @Test
    @DisplayName("OwonVoltSinusRule: геттеры, waiting-флаг и no-op методы")
    void sinusRuleStateMethods() {
        OwonVoltSinusRule rule = new OwonVoltSinusRule(0f, 4f, 1f, 100L, "sinus");

        assertNotNull(rule.getRuleId());
        assertEquals(4f, rule.getEndVoltage());
        assertEquals(100L, rule.getNextPoolDelay());
        assertEquals("sinus", rule.getDescription());
        assertFalse(rule.isActiveRule());
        assertNull(rule.getRuleType());
        assertInstanceOf(OWON_SPE3051.class, rule.getTargetDevice());
        assertTrue(rule.isTimeForAction());
        assertFalse(rule.isTimeForAction());

        rule.setWaitingForAnswer(true);
        assertTrue(rule.isWaitingForAnswer());
        rule.setWaitingForAnswer(false);
        assertFalse(rule.isWaitingForAnswer());

        rule.processResponse(new byte[]{1});
        rule.reset();
        rule.updateState();
        assertEquals("VOLT 2.00" + END, rule.generateCommand());
    }
}
