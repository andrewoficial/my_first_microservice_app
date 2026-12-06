package org.example.services.rule;

import org.example.services.pooling.behavior.algorythms.serial.ComRule;
import org.example.services.pooling.behavior.algorythms.serial.MipexZeroingRule;
import org.example.services.pooling.behavior.algorythms.serial.OwonVoltLinearRule;
import org.example.services.pooling.behavior.algorythms.serial.OwonVoltSinusRule;
import org.example.services.pooling.behavior.algorythms.serial.RuleType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Тесты связывания {@link RuleType} с конкретными классами правил. */
class RuleTypeTest {

    @Test
    @DisplayName("RuleType: все три значения ведут к своим классам ComRule")
    void ruleTypesPointToRuleClasses() {
        assertEquals(OwonVoltLinearRule.class, RuleType.OWON_VOLTAGE_LINEAR.getRuleClass());
        assertEquals(OwonVoltSinusRule.class, RuleType.OWON_VOLTAGE_SINUS.getRuleClass());
        assertEquals(MipexZeroingRule.class, RuleType.MIPEX_ZEROING.getRuleClass());

        for (RuleType type : RuleType.values()) {
            Class<? extends ComRule> ruleClass = type.getRuleClass();
            assertNotNull(ruleClass);
            assertTrue(ComRule.class.isAssignableFrom(ruleClass));
        }
    }

    @Test
    @DisplayName("RuleType: toString — русское имя для UI")
    void ruleTypeToStringIsDisplayName() {
        assertEquals("Линейное изменение напряжения (Owon)",
                RuleType.OWON_VOLTAGE_LINEAR.toString());
        assertEquals("Синусоидальное изменение напряжения (Owon)",
                RuleType.OWON_VOLTAGE_SINUS.toString());
        assertEquals("Обнуление MIPEX", RuleType.MIPEX_ZEROING.toString());
    }
}
