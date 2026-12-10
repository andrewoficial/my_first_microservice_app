package org.example.protocols.acu10fd;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AcuGasMixTest {

    @Test
    @DisplayName("N: одноатомные, двухатомные, трёхатомные и всё остальное")
    void molecularCoefficients() {
        assertEquals(1.01, AcuGasMix.molecularCoefficient("Ar"));
        assertEquals(1.01, AcuGasMix.molecularCoefficient("He"));
        assertEquals(1.00, AcuGasMix.molecularCoefficient("CO"));
        assertEquals(1.00, AcuGasMix.molecularCoefficient("N2"));
        assertEquals(0.94, AcuGasMix.molecularCoefficient("CO2"));
        assertEquals(0.94, AcuGasMix.molecularCoefficient("NO2"));
        assertEquals(0.88, AcuGasMix.molecularCoefficient("CH4"));
        assertEquals(0.88, AcuGasMix.molecularCoefficient("Air"));
    }

    @Test
    @DisplayName("смесь 50/50 Ar+N2 считается от долей, табличный ConversionCoefficient не участвует")
    void mixtureUsesDensitiesAndHeats() {
        double coefficient = AcuGasMix.conversionCoefficient(
                50, 50,
                "Ar", 2.0, 1.0,
                "N2", 4.0, 1.0);

        double numerator = 0.3106 * (1.01 * 0.5 + 1.00 * 0.5);
        assertEquals(numerator / 3.0, coefficient);
    }

    @Test
    @DisplayName("сумма не 100 не останавливает расчёт: доли всё равно от фактической суммы")
    void sumOtherThanHundredStillConverts() {
        double atHundred = AcuGasMix.conversionCoefficient(50, 50, "Ar", 2, 1, "N2", 4, 1);
        double atEighty = AcuGasMix.conversionCoefficient(40, 40, "Ar", 2, 1, "N2", 4, 1);
        assertEquals(atHundred, atEighty);
    }
}
