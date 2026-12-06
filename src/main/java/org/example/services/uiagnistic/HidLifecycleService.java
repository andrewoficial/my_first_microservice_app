package org.example.services.uiagnistic;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.services.transport.hid.HidDeviceEntry;
import org.example.services.transport.hid.HidDeviceTypeFilter;
import org.example.services.transport.hid.HidPort;
import org.example.utilites.Constants;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * HID-аналог {@link SerialLifecycleService} для discovery/выбора устройства.
 * Опрос HID сейчас выполняется отдельным стеком, поэтому сервис отвечает
 * только за список устройств и текущий выбор.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class HidLifecycleService {

    private final HidPort hidPort;

    public List<HidDeviceEntry> refreshDevices(boolean knownOnly, HidDeviceTypeFilter mask) {
        hidPort.updateDevices();
        Constants.SupportedHidDeviceType typeFilter = mask != null ? mask.getDeviceType() : null;
        List<HidDeviceEntry> devices = hidPort.listDevices(knownOnly, typeFilter);
        log.debug("HID refresh: {} item(s), knownOnly={}, mask={}", devices.size(), knownOnly, mask);
        return devices;
    }

    public void selectDevice(HidDeviceEntry entry) {
        if (entry == null) {
            hidPort.setDevice((HidDeviceEntry) null);
            return;
        }
        hidPort.setDevice(entry);
    }

    public HidDeviceEntry getActiveDevice() {
        return hidPort.getActiveDevice();
    }
}
