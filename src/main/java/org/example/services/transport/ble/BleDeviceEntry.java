package org.example.services.transport.ble;

import blecore.ScanDevice;

/**
 * Запись устройства в комбобоксах BLE-форм: id из скана + MAC + человекочитаемое имя.
 * Равенство — по MAC-адресу (стабильнее платформенного id между сканами).
 */
public class BleDeviceEntry {

    private final String id;
    private final String name;
    private final String address;
    private final int rssi;
    private final boolean connectable;

    public BleDeviceEntry(ScanDevice device) {
        this.id = device.id();
        this.name = device.name();
        this.address = device.meta().address();
        this.rssi = device.rssi();
        this.connectable = device.meta().connectable();
    }

    public String getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getAddress() {
        return address;
    }

    public int getRssi() {
        return rssi;
    }

    public boolean isConnectable() {
        return connectable;
    }

    @Override
    public String toString() {
        String label = (name == null || name.isEmpty()) ? "(без имени)" : name;
        return label + " — " + address + " (" + rssi + " dBm)";
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof BleDeviceEntry entry)) {
            return false;
        }
        return address.equalsIgnoreCase(entry.address);
    }

    @Override
    public int hashCode() {
        return address.toUpperCase().hashCode();
    }
}
