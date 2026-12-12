package org.example.plugins;

/**
 * Сравнение версий вида {@code 1.8.57}. Недостающий хвост считается нулём: {@code 1.8} равна {@code 1.8.0}.
 */
final class HostVersion {

    private HostVersion() {
    }

    static boolean parsable(String version) {
        return parse(version) != null;
    }

    static boolean atLeast(String host, String minimum) {
        int[] left = parse(host);
        int[] right = parse(minimum);
        if (left == null || right == null) {
            return false;
        }
        int length = Math.max(left.length, right.length);
        for (int i = 0; i < length; i++) {
            int l = i < left.length ? left[i] : 0;
            int r = i < right.length ? right[i] : 0;
            if (l != r) {
                return l > r;
            }
        }
        return true;
    }

    private static int[] parse(String version) {
        if (version == null || version.isBlank()) {
            return null;
        }
        String[] parts = version.trim().split("\\.");
        int[] numbers = new int[parts.length];
        for (int i = 0; i < parts.length; i++) {
            if (parts[i].isEmpty() || !parts[i].chars().allMatch(Character::isDigit)) {
                return null;
            }
            try {
                numbers[i] = Integer.parseInt(parts[i]);
            }
            catch (NumberFormatException e) {
                return null;
            }
        }
        return numbers;
    }
}
