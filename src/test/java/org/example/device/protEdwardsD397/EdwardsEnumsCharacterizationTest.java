package org.example.device.protEdwardsD397;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Characterization двух enum-справочников Edwards D397. Важно зафиксировать:
 * один код состояния означает разные вещи в разных категориях, а часть имён алертов
 * дублируется — getIndex/getByIndex всегда приходят к первому совпадению.
 */
class EdwardsEnumsCharacterizationTest {

    @Test
    @DisplayName("EdwardsAlert: код по кругу, имя ведёт к первому дублю, мусор → UNKNOWN_ALERT")
    void alertCodeAndNameRoundTrip() {
        for (EdwardsAlert alert : EdwardsAlert.values()) {
            if (alert == EdwardsAlert.UNKNOWN_ALERT) {
                continue;
            }
            assertSame(alert, EdwardsAlert.fromCode(alert.getCode()), alert.name());

            EdwardsAlert firstWithName = null;
            for (EdwardsAlert candidate : EdwardsAlert.values()) {
                if (candidate.getName().equals(alert.getName())) {
                    firstWithName = candidate;
                    break;
                }
            }
            assertSame(firstWithName, EdwardsAlert.fromName(alert.getName()), alert.name());
        }

        assertSame(EdwardsAlert.UNKNOWN_ALERT, EdwardsAlert.fromCode(999));
        assertSame(EdwardsAlert.UNKNOWN_ALERT, EdwardsAlert.fromCode(-2));
        assertSame(EdwardsAlert.UNKNOWN_ALERT, EdwardsAlert.fromName("нет такого"));
        assertSame(EdwardsAlert.UNKNOWN_ALERT, EdwardsAlert.fromName(null));
        assertSame(EdwardsAlert.UNKNOWN_ALERT, EdwardsAlert.fromCode(EdwardsAlert.UNKNOWN_ALERT.getCode()));
    }

    @Test
    @DisplayName("EdwardsAlert: VALUES содержит дубли имён, индекс всегда ведёт к первому")
    void alertDuplicateNamesAreKept() {
        assertEquals(EdwardsAlert.values().length, EdwardsAlert.getValues().size());
        assertEquals(3, EdwardsAlert.getValues().stream().filter("Over Range"::equals).count());
        assertEquals(2, EdwardsAlert.getValues().stream().filter("Not Struck"::equals).count());
        assertEquals(2, EdwardsAlert.getValues().stream().filter("Filament Fail"::equals).count());

        int overRangeIndex = EdwardsAlert.getIndex(EdwardsAlert.OVER_RANGE);
        assertEquals(overRangeIndex, EdwardsAlert.getIndex(EdwardsAlert.OVER_RANGE_10));
        assertEquals(overRangeIndex, EdwardsAlert.getIndex(EdwardsAlert.OVER_RANGE_12));
        assertSame(EdwardsAlert.OVER_RANGE, EdwardsAlert.getByIndex(overRangeIndex));
        assertFalse(EdwardsAlert.getByIndex(-1).equals(EdwardsAlert.OVER_RANGE));
        assertSame(EdwardsAlert.UNKNOWN_ALERT, EdwardsAlert.getByIndex(-1));
        assertSame(EdwardsAlert.UNKNOWN_ALERT, EdwardsAlert.getByIndex(EdwardsAlert.getValues().size()));
    }

    @Test
    @DisplayName("EdwardsAlert: группы алертов и их флаги")
    void alertGroups() {
        assertEquals(5, EdwardsAlert.getADCAlerts().size());
        assertEquals(19, EdwardsAlert.getGaugeAlerts().size());
        assertEquals(8, EdwardsAlert.getPumpAlerts().size());
        assertEquals(15, EdwardsAlert.getSystemAlerts().size());

        assertTrue(EdwardsAlert.ADC_FAULT.isADCAlert());
        assertFalse(EdwardsAlert.ADC_FAULT.isPumpAlert());
        assertTrue(EdwardsAlert.NO_GAUGE.isGaugeAlert());
        assertTrue(EdwardsAlert.RAMPUP_TIMEOUT.isPumpAlert());
        assertTrue(EdwardsAlert.SERVICE_DUE.isSystemAlert());
        assertFalse(EdwardsAlert.NO_ALERT.isADCAlert());
        assertFalse(EdwardsAlert.NO_ALERT.isGaugeAlert());
        assertFalse(EdwardsAlert.NO_ALERT.isPumpAlert());
        assertFalse(EdwardsAlert.NO_ALERT.isSystemAlert());

        assertEquals("ADC Fault (1) - ADC Fault", EdwardsAlert.ADC_FAULT.toString());
        assertThrows(UnsupportedOperationException.class, () -> EdwardsAlert.getValues().add("x"));
    }

    @Test
    @DisplayName("EdwardsState: код 0/1/2/3/4 возвращает сразу три состояния разных категорий")
    void stateCodesAreAmbiguous() {
        assertEquals(List.of(EdwardsState.OFF, EdwardsState.STOPPED, EdwardsState.GAUGE_NOT_CONNECTED),
                EdwardsState.fromCode(0));
        assertEquals(List.of(EdwardsState.ON, EdwardsState.RUNNING, EdwardsState.GAUGE_IN_ALERT),
                EdwardsState.fromCode(4));
        assertEquals(List.of(EdwardsState.UNKNOWN), EdwardsState.fromCode(999));
        assertEquals(List.of(EdwardsState.UNKNOWN), EdwardsState.fromCode(EdwardsState.UNKNOWN.getCode()));
    }

    @Test
    @DisplayName("EdwardsState: имена уникальны, индексы однозначно ведут к состоянию")
    void stateNamesAndIndices() {
        assertEquals(27, EdwardsState.values().length);
        assertEquals(EdwardsState.values().length, EdwardsState.getValues().size());
        assertSame(EdwardsState.RUNNING, EdwardsState.fromName("Running"));
        assertSame(EdwardsState.ON, EdwardsState.fromName("On"));
        assertSame(EdwardsState.OFF, EdwardsState.fromName("Off"));
        assertSame(EdwardsState.GAUGE_ON, EdwardsState.fromName("GaugeOn"));
        assertSame(EdwardsState.UNKNOWN, EdwardsState.fromName("нет такого"));
        assertSame(EdwardsState.UNKNOWN, EdwardsState.fromName(null));

        assertSame(EdwardsState.RUNNING, EdwardsState.getByIndex(EdwardsState.getIndex(EdwardsState.RUNNING)));
        assertSame(EdwardsState.GAUGE_ON, EdwardsState.getByIndex(EdwardsState.getIndex(EdwardsState.GAUGE_ON)));
        assertSame(EdwardsState.UNKNOWN, EdwardsState.getByIndex(-1));
        assertSame(EdwardsState.UNKNOWN, EdwardsState.getByIndex(EdwardsState.getValues().size()));
    }

    @Test
    @DisplayName("EdwardsState: группы состояний и флаги (один код — три категории)")
    void stateGroups() {
        assertEquals(5, EdwardsState.getDeviceStates().size());
        assertEquals(8, EdwardsState.getPumpStates().size());
        assertEquals(13, EdwardsState.getGaugeStates().size());

        assertTrue(EdwardsState.ON.isDeviceState());
        assertFalse(EdwardsState.ON.isPumpState());
        assertTrue(EdwardsState.RUNNING.isPumpState());
        assertTrue(EdwardsState.GAUGE_ON.isGaugeState());
        assertFalse(EdwardsState.UNKNOWN.isDeviceState());
        assertFalse(EdwardsState.UNKNOWN.isPumpState());
        assertFalse(EdwardsState.UNKNOWN.isGaugeState());

        assertEquals("On (4) - On State", EdwardsState.ON.toString());
        assertThrows(UnsupportedOperationException.class, () -> EdwardsState.getValues().add("x"));
    }
}
