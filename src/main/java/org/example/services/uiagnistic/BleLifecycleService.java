package org.example.services.uiagnistic;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

import blecore.Adapter;
import blecore.ScanDevice;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.services.connectionPool.BlePoolService;
import org.example.services.properties.MyProperties;
import org.example.transport.ble.BleDeviceEntry;
import org.example.transport.ble.BleTransportService;
import org.springframework.stereotype.Service;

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

    /** Опрос адаптеров — нативный вызов; страница поллит статус, поэтому кэшируем. */
    private static final long ADAPTER_CACHE_MS = 5_000;
    private volatile AdapterStatus cachedAdapterStatus;
    private volatile long cachedAdapterAt;

    public record AdapterStatus(String text, String tooltip, boolean available) {
    }

    /** Строка таблицы BLE-устройств — общая модель для Swing и Web. */
    public record BleDeviceRow(String id, String address, String name, int rssi,
                               boolean connectable, String type) {
    }

    public List<BleDeviceEntry> getCachedDevices() {
        List<BleDeviceEntry> result = new ArrayList<>();
        for (var device : bleTransportService.lastResults()) {
            result.add(new BleDeviceEntry(device));
        }
        return result;
    }

    /** Снимок последнего скана для веб-таблицы (с типом рекламы). */
    public List<BleDeviceRow> scanResults() {
        List<BleDeviceRow> rows = new ArrayList<>();
        for (ScanDevice device : bleTransportService.lastResults()) {
            rows.add(toRow(device));
        }
        return rows;
    }

    /** Строка для UI по результату скана. */
    public static BleDeviceRow toRow(ScanDevice device) {
        return new BleDeviceRow(
                device.id(),
                device.meta().address(),
                device.name(),
                device.rssi(),
                device.meta().connectable(),
                device.meta().connectable()
                        ? "connectable"
                        : device.meta().advType().toString().toLowerCase(Locale.ROOT));
    }

    /** Версия нативного ядра BLE (либо текст ошибки загрузки). */
    public String version() {
        return bleTransportService.version();
    }

    public void stopScan() {
        bleTransportService.stopScan();
    }

    public boolean isScanning() {
        return bleTransportService.isScanning();
    }

    public boolean isOpen(int clientId) {
        return blePoolService.isOpen(clientId);
    }

    public void startScan(int timeoutMs, Runnable onFinished) {
        startScan(timeoutMs, null, onFinished);
    }

    /**
     * Скан с живой выдачей строк в UI (Swing-окно обновляет таблицу без таймера).
     * {@code onDevice} вызывается на потоке ble-core.
     */
    public void startScan(int timeoutMs, Consumer<BleDeviceRow> onDevice, Runnable onFinished) {
        bleTransportService.startDeviceScan(timeoutMs, device -> {
            if (onDevice != null) {
                onDevice.accept(toRow(device));
            }
        }, onFinished);
    }

    public AdapterStatus getAdapterStatus() {
        AdapterStatus cached = cachedAdapterStatus;
        if (cached != null && System.currentTimeMillis() - cachedAdapterAt < ADAPTER_CACHE_MS) {
            return cached;
        }
        AdapterStatus status = readAdapterStatus();
        cachedAdapterStatus = status;
        cachedAdapterAt = System.currentTimeMillis();
        return status;
    }

    /** Принудительный опрос адаптеров (кнопка «Обновить адаптеры» в UI). */
    public AdapterStatus refreshAdapterStatus() {
        cachedAdapterStatus = null;
        cachedAdapterAt = 0;
        return getAdapterStatus();
    }

    private AdapterStatus readAdapterStatus() {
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
        }
        catch (RuntimeException | LinkageError e) {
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

    /** Сообщения BLE-подключения (ошибки/успехи) для веб-карточки. */
    public List<BlePoolService.MessageLine> messagesSince(long since) {
        return blePoolService.messagesSince(since);
    }

    public long lastMessageSeq() {
        return blePoolService.lastMessageSeq();
    }

    public String lastMessage() {
        return blePoolService.lastMessage();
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
