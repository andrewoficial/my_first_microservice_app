package org.example.services.uiagnistic;

import blecore.Adapter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.services.connectionPool.BlePoolService;
import org.example.services.transport.ble.BleDeviceEntry;
import org.example.services.transport.ble.BleTransportService;
import org.example.utilites.properties.MyProperties;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

/**
 * BLE-аналог {@link SerialLifecycleService}: discovery/scan + lifecycle соединения
 * для UI (Swing/Web). Внутри делегирует транспорт {@link BleTransportService}
 * и пул сессий {@link BlePoolService}.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class BleLifecycleService {

    private final BleTransportService bleTransportService;
    private final BlePoolService blePoolService;
    private final MyProperties properties;

    public record AdapterStatus(String text, String tooltip, boolean available) {
    }

    public List<BleDeviceEntry> getCachedDevices() {
        List<BleDeviceEntry> result = new ArrayList<>();
        for (var device : bleTransportService.lastResults()) {
            result.add(new BleDeviceEntry(device));
        }
        return result;
    }

    public boolean isScanning() {
        return bleTransportService.isScanning();
    }

    public boolean isOpen(int clientId) {
        return blePoolService.isOpen(clientId);
    }

    public void startScan(int timeoutMs, Runnable onFinished) {
        bleTransportService.startDeviceScan(timeoutMs, device -> {
        }, onFinished);
    }

    public AdapterStatus getAdapterStatus() {
        String failure = bleTransportService.getLoadFailure();
        if (failure != null) {
            return new AdapterStatus("ядро не загрузилось", failure, false);
        }
        try {
            List<Adapter> adapters = bleTransportService.adapters();
            if (adapters.isEmpty()) {
                return new AdapterStatus("радио не найдено", bleTransportService.version(), false);
            }
            StringBuilder text = new StringBuilder();
            for (Adapter adapter : adapters) {
                if (text.length() > 0) {
                    text.append("; ");
                }
                text.append(adapter.name()).append(" [").append(adapter.state()).append("]");
            }
            return new AdapterStatus(text.toString(), bleTransportService.version(), true);
        } catch (RuntimeException e) {
            log.warn("BLE: не удалось опросить адаптеры: {}", e.getMessage());
            return new AdapterStatus("недоступно", e.getMessage(), false);
        }
    }

    /** Открыть/применить режим BLE-подключения для вкладки (асинхронно внутри пула). */
    public void open(int clientId, String deviceAddress, int protocolIndex,
                     boolean pool, boolean isBtn, int poolDelay) {
        blePoolService.createOrUpdate(clientId, deviceAddress, protocolIndex, pool, isBtn, poolDelay);
    }

    public String close(int clientId) {
        return blePoolService.closeClient(clientId);
    }

    public void setPoolDelay(int clientId, int poolDelay) {
        blePoolService.setPoolDelay(clientId, poolDelay);
    }

    public void toggleLog(int clientId, boolean needLog) {
        blePoolService.toggleLog(clientId, needLog);
    }

    public void updateCommand(int clientId, String prefix, String command) {
        blePoolService.updateCommand(clientId, prefix, command);
    }

    public void setMessageListener(Consumer<String> listener) {
        blePoolService.setMessageListener(listener);
    }

    public void setLogFileStartedListener(IntConsumer listener) {
        blePoolService.setLogFileStartedListener(listener);
    }

    public String getSavedAddress(int tabNumber) {
        if (properties == null || properties.getPorts() == null
                || properties.getPorts().length <= tabNumber
                || properties.getPorts()[tabNumber] == null) {
            return null;
        }
        String saved = properties.getPorts()[tabNumber];
        return saved.matches("(?i)[0-9A-F]{2}(:[0-9A-F]{2}){5}") ? saved : null;
    }

    public void saveAddressForTab(String address, int tabNumber) {
        properties.setPortForTab(address, tabNumber);
    }
}
