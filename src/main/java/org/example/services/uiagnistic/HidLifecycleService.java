package org.example.services.uiagnistic;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.transport.hid.HidDeviceEntry;
import org.example.transport.hid.HidDeviceTypeFilter;
import org.example.transport.hid.HidPort;
import org.example.core.utilites.Constants;
import org.hid4java.HidDevice;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * HID-аналог {@link SerialLifecycleService} для discovery/выбора устройства.
 * Опрос HID сейчас выполняется отдельным стеком, поэтому сервис отвечает
 * только за список устройств и текущий выбор.
 *
 * <p>Список/фильтр/карточка устройства — общий сценарий для Swing-окна
 * «HID-устройства» и веб-страницы: обе вьюхи получают одинаковый снимок,
 * а не сканируют hid4java каждая по-своему.</p>
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class HidLifecycleService {

    private final HidPort hidPort;

    /** Строка таблицы HID-устройств (общая модель для Swing и Web). */
    public record HidDeviceRow(String path, int vendorId, int productId,
                               String manufacturer, String product, String serialNumber,
                               String typeCode, String typeLabel, boolean open) {
    }

    /** Подробная карточка устройства (правый клик в Swing / «Информация» в вебе). */
    public record HidDeviceInfo(String path, String typeCode, String typeLabel,
                                int vendorId, int productId,
                                String manufacturer, String product, String serialNumber,
                                int usage, int usagePage, int interfaceNumber, int releaseNumber,
                                boolean open, String lastError) {
    }

    /** Снимок списка: сколько всего найдено и какие строки прошли фильтр. */
    public record HidScanResult(int total, List<HidDeviceRow> devices) {
    }

    public List<HidDeviceEntry> refreshDevices(boolean knownOnly, HidDeviceTypeFilter mask) {
        hidPort.updateDevices();
        Constants.SupportedHidDeviceType typeFilter = mask != null ? mask.getDeviceType() : null;
        List<HidDeviceEntry> devices = hidPort.listDevices(knownOnly, typeFilter);
        log.debug("HID refresh: {} item(s), knownOnly={}, mask={}", devices.size(), knownOnly, mask);
        return devices;
    }

    /**
     * Сканирует HID-шину и возвращает строки для таблицы.
     * Фильтры — HEX-строки VID/PID; пустое значение означает «любой».
     */
    public HidScanResult scan(String vendorFilter, String productFilter) {
        hidPort.updateDevices();
        List<HidDeviceEntry> all = hidPort.getAllDevices();
        String vendor = normalizeHexId(vendorFilter);
        String product = normalizeHexId(productFilter);

        List<HidDeviceRow> rows = new ArrayList<>();
        for (HidDeviceEntry entry : all) {
            if (entry != null && matches(entry, vendor, product)) {
                rows.add(row(entry));
            }
        }
        log.debug("HID scan: {} of {} device(s), vendor='{}', product='{}'",
                rows.size(), all.size(), vendor, product);
        return new HidScanResult(all.size(), List.copyOf(rows));
    }

    /**
     * Карточка устройства по пути. Путь — стабильный ключ между запросами
     * (в вебе список и карточка приходят разными вызовами).
     *
     * @throws IllegalArgumentException если устройство уже отключено
     */
    public HidDeviceInfo info(String path) {
        HidDeviceEntry entry = findDevice(path);
        HidDevice device = entry.getDevice();
        return new HidDeviceInfo(
                device.getPath(),
                typeCode(entry),
                typeLabel(entry),
                device.getVendorId(),
                device.getProductId(),
                device.getManufacturer(),
                device.getProduct(),
                entry.getSerialNumber(),
                device.getUsage(),
                device.getUsagePage(),
                device.getInterfaceNumber(),
                device.getReleaseNumber(),
                device.isOpen(),
                device.getLastErrorMessage()
        );
    }

    /**
     * Живой {@link HidDeviceEntry} по пути — для Swing-монитора, которому нужен
     * сам {@link HidDevice} для обмена. Сначала ищем в текущем кэше: так окно
     * получает тот же wrapper, который уже открыт/выбран, без лишнего скана.
     *
     * @throws IllegalArgumentException если устройство не найдено
     */
    public HidDeviceEntry findDevice(String path) {
        if (path == null || path.isBlank()) {
            throw new IllegalArgumentException("Не указан путь HID-устройства");
        }
        HidDeviceEntry cached = findByPath(hidPort.getAllDevices(), path);
        if (cached != null) {
            return cached;
        }
        hidPort.updateDevices();
        HidDeviceEntry refreshed = findByPath(hidPort.getAllDevices(), path);
        if (refreshed != null) {
            return refreshed;
        }
        throw new IllegalArgumentException("HID-устройство не найдено: " + path);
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

    private static HidDeviceRow row(HidDeviceEntry entry) {
        HidDevice device = entry.getDevice();
        return new HidDeviceRow(
                device.getPath(),
                device.getVendorId(),
                device.getProductId(),
                device.getManufacturer(),
                device.getProduct(),
                entry.getSerialNumber(),
                typeCode(entry),
                typeLabel(entry),
                device.isOpen()
        );
    }

    private static HidDeviceEntry findByPath(List<HidDeviceEntry> devices, String path) {
        for (HidDeviceEntry entry : devices) {
            if (entry != null && path.equals(entry.getPath())) {
                return entry;
            }
        }
        return null;
    }

    private static boolean matches(HidDeviceEntry entry, String vendor, String product) {
        String deviceVendor = String.format("%04X", entry.getVendorId());
        String deviceProduct = String.format("%04X", entry.getProductId());
        return (vendor.isEmpty() || deviceVendor.equals(vendor))
                && (product.isEmpty() || deviceProduct.equals(product));
    }

    static String normalizeHexId(String text) {
        String normalized = text == null ? "" : text.trim().toUpperCase(Locale.ROOT);
        return normalized.startsWith("0X") ? normalized.substring(2) : normalized;
    }

    private static String typeCode(HidDeviceEntry entry) {
        return switch (entry.getDeviceType()) {
            case MULTIGASSENSE -> "MGS";
            case MIKROSENSE -> "MKRS";
            case UNKNOWN -> "HID";
        };
    }

    private static String typeLabel(HidDeviceEntry entry) {
        return switch (entry.getDeviceType()) {
            case MULTIGASSENSE -> "MultigasSense";
            case MIKROSENSE -> "MikroSense";
            case UNKNOWN -> "Неизвестный HID";
        };
    }
}
