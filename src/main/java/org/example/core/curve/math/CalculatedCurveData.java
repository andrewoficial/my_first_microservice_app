package org.example.core.curve.math;

import lombok.Getter;
import lombok.Setter;
import org.example.core.curve.CurveData;

public class CalculatedCurveData {
    @Getter @Setter
    CurveData CurveData;
    @Getter @Setter
    Double nearestPoint;
    @Getter @Setter
    Double shiftSize;

}
