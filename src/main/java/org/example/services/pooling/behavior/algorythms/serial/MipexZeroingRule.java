package org.example.services.pooling.behavior.algorythms.serial;

import org.example.protocols.device.SomeDevice;

public class MipexZeroingRule implements ComRule {
    @Override
    public String generateCommand() {
        return "ZERO2";
    }

    @Override
    public void processResponse(byte[] response) {

    }

    @Override
    public void reset() {

    }

    @Override
    public String getRuleId() {
        return "";
    }

    @Override
    public RuleType getRuleType() {
        return null;
    }


    @Override
    public String getDescription() {
        return "";
    }

    @Override
    public void updateState() {

    }

    @Override
    public long getNextPoolDelay() {
        return 0;
    }

    @Override
    public boolean isActiveRule() {
        return false;
    }

    @Override
    public SomeDevice getTargetDevice() {
        return null;
    }

    @Override
    public void setWaitingForAnswer(boolean state) {

    }

    @Override
    public boolean isWaitingForAnswer() {
        return false;
    }

    @Override
    public boolean isTimeForAction() {
        return false;
    }
}
