package org.example.services.uiagnistic;

import java.util.ArrayList;
import java.util.List;
import java.util.NoSuchElementException;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.services.TabService;
import org.example.transport.ble.BleDeviceEntry;
import org.example.transport.hid.HidDeviceEntry;
import org.example.transport.hid.HidDeviceTypeFilter;
import org.springframework.stereotype.Service;

/**
 * Данные карточек HID / WebSocket / BLE для левой панели терминала.
 *
 * <p>Swing-карточки общие для всех вьюх: здесь собран снимок, который нужен
 * веб-странице {@code /terminal}. Реальные соединения HID/WebSocket живут в
 * своих утилитах ({@code /hid}, {@code /vega}); BLE открывается/закрывается
 * здесь же через {@link BleLifecycleService}, как в главном окне Swing.</p>
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class ConnectionCardsService {
    private static final int N_5 = 5;
    private static final int N_6 = 6;
    private static final int N_6000 = 6000;

    private final TabService tabService;
    private final HidLifecycleService hidLifecycleService;
    private final BleLifecycleService bleLifecycleService;
    private final WebSocketLifecycleService webSocketLifecycleService;

    public record MaskOption(String name, String label) {
    }

    public record HidDevice(String path, String label, String type, int vendorId,
                            int productId, String serialNumber) {
    }

    public record HidCard(List<MaskOption> masks, List<HidDevice> devices, String selectedPath) {
    }

    public record BleDevice(String address, String name, int rssi, boolean connectable) {
    }

    public record BleMessage(long seq, String text) {
    }

    public record BleCard(String adapterText, String adapterTooltip, boolean adapterAvailable,
                          boolean scanning, boolean open, String savedAddress,
                          String state, List<BleDevice> devices,
                          String lastMessage, long lastSeq, List<BleMessage> messages) {
    }

    /** Адрес хранится целиком ({@code ws://host:port}); форма показывает host и port отдельно. */
    public record WsCard(String host, String port, String login, boolean passwordSaved) {
    }

    public List<MaskOption> hidMasks() {
        List<MaskOption> result = new ArrayList<>();
        for (HidDeviceTypeFilter filter : HidDeviceTypeFilter.values()) {
            result.add(new MaskOption(filter.name(), filter.toString()));
        }
        return List.copyOf(result);
    }

    public HidCard hidCard(boolean knownOnly, String maskName) {
        HidDeviceTypeFilter mask = parseMask(maskName);
        List<HidDevice> devices = new ArrayList<>();
        try {
            for (HidDeviceEntry entry : hidLifecycleService.refreshDevices(knownOnly, mask)) {
                devices.add(new HidDevice(
                        entry.getPath(),
                        entry.getDisplayLabel(),
                        entry.getDeviceType().name(),
                        entry.getVendorId(),
                        entry.getProductId(),
                        entry.getSerialNumber()));
            }
        }
        catch (RuntimeException | LinkageError e) {
            log.warn("HID: не удалось получить список устройств: {}", e.getMessage());
            throw new IllegalStateException("HID-стек недоступен: " + e.getMessage());
        }
        HidDeviceEntry selected = hidLifecycleService.getActiveDevice();
        return new HidCard(hidMasks(), List.copyOf(devices),
                selected == null ? null : selected.getPath());
    }

    public HidCard selectHidDevice(String path) {
        if (path == null || path.isBlank()) {
            hidLifecycleService.selectDevice(null);
        }
        else {
            hidLifecycleService.selectDevice(hidLifecycleService.findDevice(path));
        }
        HidDeviceEntry selected = hidLifecycleService.getActiveDevice();
        return new HidCard(hidMasks(), List.of(),
                selected == null ? null : selected.getPath());
    }

    public BleCard bleCard(int tabNumber) {
        return bleCard(tabNumber, 0);
    }

    public BleCard bleCard(int tabNumber, long since) {
        int clientId = requireClientId(tabNumber);
        try {
            return newBleCard(tabNumber, clientId, since);
        }
        catch (RuntimeException | LinkageError e) {
            log.warn("BLE: не удалось получить состояние: {}", e.getMessage());
            throw new IllegalStateException("BLE-стек недоступен: " + e.getMessage());
        }
    }

    private BleCard newBleCard(int tabNumber, int clientId, long since) {
        BleLifecycleService.AdapterStatus adapter = bleLifecycleService.getAdapterStatus();
        List<BleDevice> devices = new ArrayList<>();
        for (BleDeviceEntry entry : bleLifecycleService.getCachedDevices()) {
            devices.add(new BleDevice(entry.getAddress(), entry.getName(),
                    entry.getRssi(), entry.isConnectable()));
        }
        boolean open = bleLifecycleService.isOpen(clientId);
        boolean scanning = bleLifecycleService.isScanning();
        String lastMessage = bleLifecycleService.lastMessage();
        String state;
        if (open) {
            state = "BLE подключён";
        }
        else if (scanning) {
            state = "Поиск BLE-устройств…";
        }
        else if (isError(lastMessage)) {
            state = lastMessage;
        }
        else {
            state = "BLE отключён";
        }
        List<BleMessage> messages = new ArrayList<>();
        List<org.example.services.connectionPool.BlePoolService.MessageLine> lines =
                bleLifecycleService.messagesSince(since);
        if (lines != null) {
            for (org.example.services.connectionPool.BlePoolService.MessageLine line : lines) {
                messages.add(new BleMessage(line.seq(), line.text()));
            }
        }
        return new BleCard(
                adapter.text(), adapter.tooltip(), adapter.available(),
                scanning, open,
                bleLifecycleService.getSavedAddress(tabNumber),
                state,
                List.copyOf(devices),
                lastMessage,
                bleLifecycleService.lastMessageSeq(),
                List.copyOf(messages));
    }

    private static boolean isError(String message) {
        if (message == null) {
            return false;
        }
        String lower = message.toLowerCase(java.util.Locale.ROOT);
        return lower.contains("не удалось") || lower.contains("ошибка")
                || lower.contains("error");
    }

    public void bleScan(int timeoutMs) {
        try {
            bleLifecycleService.startScan(timeoutMs <= 0 ? N_6000 : timeoutMs, null);
        }
        catch (RuntimeException | LinkageError e) {
            log.warn("BLE: не удалось запустить скан: {}", e.getMessage());
            throw new IllegalStateException("BLE-стек недоступен: " + e.getMessage());
        }
    }

    public BleCard bleOpen(int tabNumber, String address, int protocolIndex) {
        if (address == null || address.isBlank()) {
            throw new IllegalArgumentException("Выберите BLE-устройство");
        }
        int clientId = requireClientId(tabNumber);
        bleLifecycleService.open(clientId, address, protocolIndex, false, false, 0);
        bleLifecycleService.saveAddressForTab(address, tabNumber);
        return bleCard(tabNumber);
    }

    public BleCard bleClose(int tabNumber) {
        int clientId = requireClientId(tabNumber);
        bleLifecycleService.close(clientId);
        return bleCard(tabNumber);
    }

    public WsCard wsCard() {
        String raw = webSocketLifecycleService.getSavedAddress();
        String host = raw == null ? "" : raw.trim();
        String port = "";
        if (host.startsWith("ws://")) {
            host = host.substring(N_5);
        }
        else if (host.startsWith("wss://")) {
            host = host.substring(N_6);
        }
        int slash = host.indexOf('/');
        if (slash >= 0) {
            host = host.substring(0, slash);
        }
        int colon = host.lastIndexOf(':');
        if (colon > 0 && colon < host.length() - 1) {
            port = host.substring(colon + 1);
            host = host.substring(0, colon);
        }
        String login = webSocketLifecycleService.getSavedLogin();
        String password = webSocketLifecycleService.getSavedPassword();
        return new WsCard(host, port, login == null ? "" : login,
                password != null && !password.isBlank());
    }

    public WsCard saveWs(String host, String port, String login, String password) {
        String cleanHost = host == null ? "" : host.trim();
        String cleanPort = port == null ? "" : port.trim();
        if (cleanHost.isBlank()) {
            throw new IllegalArgumentException("Укажите адрес WebSocket");
        }
        String address = cleanHost.startsWith("ws://") || cleanHost.startsWith("wss://")
                ? cleanHost
                : "ws://" + cleanHost + (cleanPort.isBlank() ? "" : ":" + cleanPort);
        webSocketLifecycleService.saveAddress(address);
        webSocketLifecycleService.saveLogin(login);
        if (password != null && !password.isBlank()) {
            webSocketLifecycleService.savePassword(password);
        }
        return wsCard();
    }

    private static HidDeviceTypeFilter parseMask(String name) {
        if (name == null || name.isBlank()) {
            return HidDeviceTypeFilter.ALL;
        }
        try {
            return HidDeviceTypeFilter.valueOf(name.trim().toUpperCase(java.util.Locale.ROOT));
        }
        catch (IllegalArgumentException e) {
            return HidDeviceTypeFilter.ALL;
        }
    }

    private int requireClientId(int tabNumber) {
        Integer clientId = tabService.getClientIdByTab(tabNumber);
        if (clientId == null || clientId < 0) {
            throw new NoSuchElementException("Вкладка " + tabNumber + " не создана");
        }
        return clientId;
    }
}
