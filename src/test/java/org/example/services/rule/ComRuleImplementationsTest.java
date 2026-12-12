package org.example.services.rule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.example.protocols.owon.OWON_SPE3051;
import org.example.services.pooling.behavior.algorythms.serial.MipexZeroingRule;
import org.example.services.pooling.behavior.algorythms.serial.OwonVoltLinearRule;
import org.example.services.pooling.behavior.algorythms.serial.OwonVoltSinusRule;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Characterization-тесты конкретных реализаций {@code ComRule} из этого пакета. */
class ComRuleImplementationsTest {
    private static final float F_3 = 3f;
    private static final float F_4 = 4f;
    private static final float F_5 = 5f;
    private static final long L_100 = 100L;

    private static final String END = "\r\n";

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

        rule.processResponse(new byte[] {1});
        rule.reset();
        rule.updateState();
        assertEquals("ZERO2", rule.generateCommand());
    }

    @Test
    @DisplayName("OwonVoltLinearRule: параметры конструктора доступны через геттеры")
    void linearRuleExposesConstructorParams() {
        OwonVoltLinearRule rule = new OwonVoltLinearRule(1f, F_3, 1f, L_100, "linear");

        assertNotNull(rule.getRuleId());
        assertEquals(F_3, rule.getEndVoltage());
        assertEquals(L_100, rule.getNextPoolDelay());
        assertEquals("linear", rule.getDescription());
        assertFalse(rule.isActiveRule());
        assertNull(rule.getRuleType());
        assertInstanceOf(OWON_SPE3051.class, rule.getTargetDevice());
    }

    @Test
    @DisplayName("OwonVoltLinearRule: generateCommand идёт по шагу и зацикливается на endVoltage")
    void linearRuleGeneratesVoltageSequence() {
        OwonVoltLinearRule rule = new OwonVoltLinearRule(1f, F_3, 1f, L_100, "linear");

        assertEquals("VOLT 1.00" + END, rule.generateCommand());
        assertEquals("VOLT 2.00" + END, rule.generateCommand());
        assertEquals("VOLT 3.00" + END, rule.generateCommand());
        assertEquals("VOLT 1.00" + END, rule.generateCommand(), "после превышения endVoltage — сброс на start");
    }

    @Test
    @DisplayName("OwonVoltLinearRule: isTimeForAction пропускает интервал и блокируется сразу после срабатывания")
    void linearRuleTimeForAction() {
        OwonVoltLinearRule rule = new OwonVoltLinearRule(1f, F_3, 1f, L_100, "linear");

        assertTrue(rule.isTimeForAction(), "в конструкторе millisPrev = now - delay*100");
        assertFalse(rule.isTimeForAction(), "сразу после срабатывания millisPrev обновлён");
    }

    @Test
    @DisplayName("OwonVoltLinearRule: waiting-флаг переключается, processResponse/reset/updateState — no-op")
    void linearRuleWaitingFlagAndNoOpMethods() {
        OwonVoltLinearRule rule = new OwonVoltLinearRule(1f, F_3, 1f, L_100, "linear");

        rule.setWaitingForAnswer(true);
        assertTrue(rule.isWaitingForAnswer());
        rule.setWaitingForAnswer(false);
        assertFalse(rule.isWaitingForAnswer());

        rule.processResponse(new byte[] {1});
        rule.reset();
        rule.updateState();
        assertEquals(F_3, rule.getEndVoltage());
        assertEquals("VOLT 1.00" + END, rule.generateCommand());
    }

    @Test
    @DisplayName("OwonVoltSinusRule: generateCommand начинается со среднего напряжения и двигается по синусу")
    void sinusRuleGeneratesSineSequence() {
        OwonVoltSinusRule rule = new OwonVoltSinusRule(0f, F_4, 1f, L_100, "sinus");

        assertEquals("VOLT 2.00" + END, rule.generateCommand());
        // phase += step / amplitude = 0.5; 2+2 * sin(0.5) ≈ 2.95888
        assertEquals("VOLT 2.96" + END, rule.generateCommand());
    }

    @Test
    @DisplayName("OwonVoltSinusRule: нулевая амплитуда (start == end) не делит на ноль")
    void sinusRuleWithZeroAmplitudeStaysConstant() {
        OwonVoltSinusRule rule = new OwonVoltSinusRule(F_5, F_5, 1f, L_100, "sinus");

        assertEquals("VOLT 5.00" + END, rule.generateCommand());
        assertEquals("VOLT 5.00" + END, rule.generateCommand());
    }

    @Test
    @DisplayName("OwonVoltSinusRule: геттеры, waiting-флаг и no-op методы")
    void sinusRuleStateMethods() {
        OwonVoltSinusRule rule = new OwonVoltSinusRule(0f, F_4, 1f, L_100, "sinus");

        assertNotNull(rule.getRuleId());
        assertEquals(F_4, rule.getEndVoltage());
        assertEquals(L_100, rule.getNextPoolDelay());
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

        rule.processResponse(new byte[] {1});
        rule.reset();
        rule.updateState();
        assertEquals("VOLT 2.00" + END, rule.generateCommand());
    }
}
