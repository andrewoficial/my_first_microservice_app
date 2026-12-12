package org.example.core;

import java.util.Arrays;

/** Тип подключения прибора на левой панели. */
public enum ConnectionType {
    COM("COM", true),
    HID("HID", true),
    WEBSOCKET("WebSocket", true),
    BLE("BLE", true);

    private final String displayName;
    private final boolean selectable;

    ConnectionType(String displayName, boolean selectable) {
        this.displayName = displayName;
        this.selectable = selectable;
    }

    public String getDisplayName() {
        return displayName;
    }

    /** Попадает в список типов подключения. */
    public boolean isSelectable() {
        return selectable;
    }

    public static ConnectionType[] selectableValues() {
        return Arrays.stream(values())
                .filter(ConnectionType::isSelectable)
                .toArray(ConnectionType[]::new);
    }

    @Override
    public String toString() {
        return displayName;
    }

    /** Имя из конфига. Неизвестное значение даёт COM. */
    public static ConnectionType fromStoredName(String name) {
        if (name == null || name.isBlank()) {
            return COM;
        }
        String n = name.trim();
        for (ConnectionType t : values()) {
            if (t.name().equalsIgnoreCase(n) || t.displayName.equalsIgnoreCase(n)) {
                return t;
            }
        }
        return COM;
    }
}
