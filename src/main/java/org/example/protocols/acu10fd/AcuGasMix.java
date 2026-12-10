package org.example.protocols.acu10fd;

/**
 * Коэффициент преобразования смеси для ACU10FD-MM.
 * Формула и коэффициенты N повторяют прежнее окно.
 */
public final class AcuGasMix {

    private AcuGasMix() {
    }

    /** N по типу молекулы. Неизвестное имя считается многоатомным. */
    public static double molecularCoefficient(String gasName) {
        return switch (gasName) {
            case "Ar", "He" -> 1.01;
            case "CO", "N2" -> 1.00;
            case "CO2", "NO2" -> 0.94;
            default -> 0.88;
        };
    }

    /**
     * Доли считаются от суммы концентраций, даже если она не равна 100.
     * Поле ConversionCoefficient таблицы газов в формулу не входит.
     */
    public static double conversionCoefficient(double conc1, double conc2,
                                               String name1, double density1, double specificHeat1,
                                               String name2, double density2, double specificHeat2) {
        double totalConc = conc1 + conc2;
        double w1 = conc1 / totalConc;
        double w2 = conc2 / totalConc;
        double n1 = molecularCoefficient(name1);
        double n2 = molecularCoefficient(name2);
        double numerator = 0.3106 * (n1 * w1 + n2 * w2);
        double denominator = (density1 * specificHeat1 * w1) + (density2 * specificHeat2 * w2);
        return numerator / denominator;
    }
}
