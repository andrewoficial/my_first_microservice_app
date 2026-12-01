package org.example.protocols.gas;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Characterization справочника газов IGM-10/11/12. Production-код не меняется:
 * фиксируем коды, имена, типы и текущий вид формул (включая странные записи).
 */
class Igm12GasCharacterizationTest {

    @Test
    @DisplayName("Все 89 кодов: код совпадает с ordinal и byCode возвращает тот же констант")
    void allCodesResolveToTheSameConstant() {
        Igm12Gas[] gases = Igm12Gas.values();
        assertEquals(89, gases.length);

        for (Igm12Gas gas : gases) {
            assertEquals(gas.ordinal(), gas.getCode(), gas.name());
            assertSame(gas, Igm12Gas.byCode(gas.getCode()), gas.name());
            assertNotNull(gas.getName(), gas.name());
            assertNotNull(gas.getFormula(), gas.name());
            assertNotNull(gas.getType(), gas.name());
            assertTrue(gas.getRange() > 0, gas.name());
        }
    }

    @Test
    @DisplayName("byCode вне диапазона и getNameByCode для неизвестного кода")
    void codesOutOfRange() {
        assertNull(Igm12Gas.byCode(-1));
        assertNull(Igm12Gas.byCode(89));
        assertNull(Igm12Gas.byCode(1000));
        assertEquals("Unknown", Igm12Gas.getNameByCode(-1));
        assertEquals("Unknown", Igm12Gas.getNameByCode(89));
    }

    @Test
    @DisplayName("getNameByCode для известных кодов и границ справочника")
    void namesForKnownCodes() {
        assertEquals("Метан", Igm12Gas.getNameByCode(0));
        assertEquals("Кислород", Igm12Gas.getNameByCode(23));
        assertEquals("1,2-Дихлорэтан", Igm12Gas.getNameByCode(88));
        assertEquals(Igm12Gas.METHANE_000.getName(), Igm12Gas.getNameByCode(0));
    }

    @Test
    @DisplayName("getByType разбивает все газы на четыре группы; null даёт пустой список")
    void groupsByType() {
        int total = 0;
        for (GasType type : GasType.values()) {
            List<Igm12Gas> group = Igm12Gas.getByType(type);
            for (Igm12Gas gas : group) {
                assertEquals(type, gas.getType());
            }
            total += group.size();
        }
        assertEquals(Igm12Gas.values().length, total);
        assertTrue(Igm12Gas.getByType(null).isEmpty());
    }

    @Test
    @DisplayName("Отдельные параметры зафиксированы: в т.ч. param1=0 и множители")
    void selectedParametersRemainAsIs() {
        assertEquals(2, Igm12Gas.METHANE_000.getParam1());
        assertEquals(1.0, Igm12Gas.METHANE_000.getParam2());
        assertEquals(0, Igm12Gas.CARBON_MONOXIDE_024.getParam1());
        assertEquals(1.55, Igm12Gas.DIESEL_FUEL_033.getParam2());
        assertEquals(1.47483647, Igm12Gas.BUTYL_ACETATE_039.getParam2());
        assertEquals(GasType.T, Igm12Gas.HYDROCARBONS_CH4_TK_085.getType());
        assertEquals(2, Igm12Gas.HYDROCARBONS_CH4_TK_085.getParam1());
    }

    @Test
    @DisplayName("Формулы справочника исправлены: бутан, нонан, 1,2-дихлорэтан (баг №20 исправлен)")
    void oddFormulasAreFixed() {
        assertEquals("C4H10", Igm12Gas.BUTANE_005.getFormula());
        assertEquals("C9H20", Igm12Gas.NONANE_065.getFormula());
        assertEquals("C2H4Cl2", Igm12Gas.DICHLOROETHANE_1_2_088.getFormula());
    }
}
