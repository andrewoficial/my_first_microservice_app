package org.example.protocols.devices.dps.emulation;

/**
 * Снимок состояния DPS-эмулятора (значения, которые GUI хранит в полях).
 * DTO без Swing-зависимостей, чтобы тестировать протокольную логику отдельно.
 */
public class DpsEmulatorState {
    public String model = "DPS-150";
    public String swVersion = "V1.1";
    public String hwVersion = "V1.0";
    public float voltageSet = 4.0f;
    public float currentSet = 1.234f;
    public float temperature = 24.0f;
    public int status = 1;
    public float vin = 5.25f;
    public float upperLimitVoltage = 4.55f;
    public float upperLimitCurrent = 1.55f;
    public float measCurrentOut = 1.110f;
    public float measVoltOut = 2.220f;
    public float measWattOut = 3.330f;
    public int brightness = 10;
    public boolean wakeUp;
    public boolean powerOutputOpen;
}
