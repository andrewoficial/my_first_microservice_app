package org.example.protocols.command.normalizers;

public class TrimNormalizer implements DeviceCommandNameNormalizer {

    @Override
    public String normalize(String commandName) {
        return commandName.trim();
    }
}
