package org.example.core.curve;

import lombok.Getter;
import lombok.Setter;

/** Метаданные калибровочной кривой. */
public class CurveMetaData implements Cloneable {
    @Getter
    @Setter
    String sensorModel;
    @Getter
    @Setter
    String serialNumber;
    @Getter
    @Setter
    CurveDataTypes dataFormat;
    @Getter
    @Setter
    Integer setPointLimit;
    @Getter
    @Setter
    String temperatureCoefficient;
    @Getter
    @Setter
    Integer numberOfBreakpoints;
    @Getter
    @Setter
    Integer numberInDeviceMemory;
    @Getter
    @Setter
    Boolean isUserCurve;

    @Override
    public CurveMetaData clone() {
        try {
            return (CurveMetaData) super.clone();
        }
        catch (CloneNotSupportedException e) {
            throw new AssertionError("Cloning failed", e);
        }
    }
}
