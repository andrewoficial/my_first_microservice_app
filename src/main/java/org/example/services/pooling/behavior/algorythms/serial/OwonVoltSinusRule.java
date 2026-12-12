package org.example.services.pooling.behavior.algorythms.serial;

import java.util.UUID;

import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.example.protocols.device.SomeDevice;
import org.example.protocols.owon.OWON_SPE3051;

@Slf4j
public class OwonVoltSinusRule implements ComRule  {
    private static final int N_HF = 0xFF;
    private static final int N_100 = 100;

    @Getter
    private final String ruleId;

    private final float startVoltage;
    @Getter
    private final float endVoltage;
    private final float step;
    private final long delayMs;
    private float currentVoltage;
    private boolean isWaitingForAnswer;
    private long millisPrev;
    private final String ruleDescription;
    private final float average;
    private final float amplitude;
    private double phase = 0;

    public OwonVoltSinusRule(
            @RuleParameter(name = "Start Voltage", type = "FLOAT", min = 0, max = 24,
                description = "Initial voltage in volts")
            float start,

            @RuleParameter(name = "End Voltage", type = "FLOAT", min = 0, max = 24,
                description = "Final voltage in volts")
            float end,

            @RuleParameter(name = "Step", type = "FLOAT", min = 0.01, max = 100, description = "Voltage step in volts")
            float step,

            @RuleParameter(name = "Interval (ms)", type = "INT", min = 0, max = 10000,
                description = "Delay between voltage changes in ms")
            long delay,

            @RuleParameter(name = "Rule description", type = "STRING")
            String ruleDescription
    ) {

        this.startVoltage = start;
        this.endVoltage = end;
        this.step = step;
        this.delayMs = delay;
        float minV = Math.min(start, end);
        float maxV = Math.max(start, end);
        this.average = (minV + maxV) / 2f;
        this.amplitude = (maxV - minV) / 2f;
        this.currentVoltage = average;
        this.ruleDescription = ruleDescription;
        millisPrev = System.currentTimeMillis() - (delayMs * N_100);
        ruleId = UUID.randomUUID().toString();
        log.info("Created rule with id: " + ruleId);
    }

    @Override
    public String generateCommand() {
        log.info("Run cmd generation ");
        StringBuilder sb = new StringBuilder();
        sb.append("VOLT ");
        log.info("current voltage " + currentVoltage);
        sb.append(String.format("%.2f", currentVoltage));
        byte[] strEnd = getTargetDevice().getStrEndian();
        for (byte b : strEnd) {
            sb.append((char) (b & N_HF));
        }
        if (amplitude != 0) {
            phase += (double) step / amplitude;
            currentVoltage = average + amplitude * (float) Math.sin(phase);
        }

        return sb.toString().replace(",", ".");
    }

    @Override
    public void processResponse(byte[] response) {
        // Обработка ответа в данном правиле не требуется
    }

    @Override
    public void reset() {

    }

    @Override
    public RuleType getRuleType() {
        return null;
    }

    @Override
    public String getDescription() {
        return this.ruleDescription;
    }

    @Override
    public void updateState() {

    }

    @Override
    public long getNextPoolDelay() {
        return this.delayMs;
    }

    @Override
    public boolean isActiveRule() {
        return false;
    }

    @Override
    public SomeDevice getTargetDevice() {
        return new OWON_SPE3051();
    }

    @Override
    public void setWaitingForAnswer(boolean state) {
        this.isWaitingForAnswer = state;
    }

    @Override
    public boolean isWaitingForAnswer() {
        return this.isWaitingForAnswer;
    }

    @Override
    public boolean isTimeForAction() {
        long now = System.currentTimeMillis();
        long delta = now - millisPrev;

        //log.info("delayMs: " + delayMs);
        //log.info("delta: " + delta);
        //log.info("now: " + now);
        //log.info("Is time for action: " + (delta > delayMs));

        boolean result = delta > delayMs;
        if (result) {
            millisPrev = System.currentTimeMillis();
        }

        return result;
    }

}
