package org.example.device.commandNameNormalizers;

public class PrefixCutNormalizer implements DeviceCommandNameNormalizer {
    private final String prefix;
    private final int keepLength;
    
    public PrefixCutNormalizer(String prefix, int keepLength) {
        this.prefix = prefix;
        this.keepLength = keepLength;
    }
    
    @Override
    public String normalize(String commandName) {

        if (commandName == null) {
            return null;
        }

        String trimmed = commandName.trim();

        if (trimmed.length() == 5 && trimmed.contains("M^")) {
            return trimmed.substring(3);
        }

        if (trimmed.length() == 13 && trimmed.contains("V0091")) {
            return trimmed.substring(6);
        }

        if (prefix != null && !prefix.isEmpty() && trimmed.contains(prefix)) {
            int idx = trimmed.indexOf(prefix);
            int end = Math.min(trimmed.length(), idx + keepLength);
            // Keep exact cut (including trailing space for "CRDG? " style keys) - no trim,
            // so direct-command keys remain reachable (bug #11).
            return trimmed.substring(idx, end);
        }
        // Preserve incoming value when this normalizer doesn't apply; an earlier
        // PrefixCutNormalizer may have produced a key with a significant trailing space.
        return commandName;
    }
}