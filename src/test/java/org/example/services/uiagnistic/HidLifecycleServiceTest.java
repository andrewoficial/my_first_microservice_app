package org.example.services.uiagnistic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import org.example.core.utilites.Constants;
import org.example.transport.hid.HidDeviceEntry;
import org.example.transport.hid.HidDeviceTypeFilter;
import org.example.transport.hid.HidPort;
import org.hid4java.HidDevice;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class HidLifecycleServiceTest {
    private static final int N_H0102 = 0x0102;
    private static final int N_H1234 = 0x1234;
    private static final int N_H5678 = 0x5678;
    private static final int N_H5754 = 0x5754;
    private static final int N_H9999 = 0x9999;
    private static final int N_HFF00 = 0xFF00;

    private HidPort hidPort;
    private HidLifecycleService service;

    @BeforeEach
    void setUp() {
        hidPort = mock(HidPort.class);
        service = new HidLifecycleService(hidPort);
    }

    @Test
    @DisplayName("refreshDevices: обновляет кэш и возвращает отфильтрованный список")
    void refreshDevicesDelegates() {
        HidDeviceEntry entry = mock(HidDeviceEntry.class);
        when(hidPort.listDevices(true, Constants.SupportedHidDeviceType.MULTIGASSENSE)).thenReturn(List.of(entry));

        List<HidDeviceEntry> result = service.refreshDevices(true, HidDeviceTypeFilter.MULTIGASSENSE);

        assertEquals(1, result.size());
        assertSame(entry, result.get(0));
        verify(hidPort).updateDevices();
        verify(hidPort).listDevices(true, Constants.SupportedHidDeviceType.MULTIGASSENSE);
    }

    @Test
    @DisplayName("refreshDevices: null-маска означает без фильтра по типу")
    void refreshDevicesNullMask() {
        when(hidPort.listDevices(false, null)).thenReturn(List.of());

        List<HidDeviceEntry> result = service.refreshDevices(false, null);

        assertTrue(result.isEmpty());
        verify(hidPort).updateDevices();
        verify(hidPort).listDevices(false, null);
    }

    @Test
    @DisplayName("selectDevice: передаёт выбранное устройство в HidPort")
    void selectDeviceDelegates() {
        HidDeviceEntry entry = mock(HidDeviceEntry.class);

        service.selectDevice(entry);

        verify(hidPort).setDevice(entry);
    }

    @Test
    @DisplayName("selectDevice: null очищает выбор")
    void selectDeviceNullClears() {
        service.selectDevice(null);

        verify(hidPort).setDevice((HidDeviceEntry) null);
    }

    @Test
    @DisplayName("getActiveDevice: возвращает текущее устройство из HidPort")
    void getActiveDeviceDelegates() {
        HidDeviceEntry entry = mock(HidDeviceEntry.class);
        when(hidPort.getActiveDevice()).thenReturn(entry);

        assertSame(entry, service.getActiveDevice());
    }

    @Test
    @DisplayName("scan: фильтрует по HEX VID/PID и отдаёт общие строки для Swing/Web")
    void scanFiltersByVendorAndProduct() {
        HidDeviceEntry match = mockEntry("path-1", N_H1234, N_H5754, "SN1");
        HidDeviceEntry other = mockEntry("path-2", N_H5678, N_H9999, null,
                Constants.SupportedHidDeviceType.UNKNOWN);
        when(hidPort.getAllDevices()).thenReturn(List.of(match, other));

        HidLifecycleService.HidScanResult result = service.scan("0x1234", "5754");

        verify(hidPort).updateDevices();
        assertEquals(2, result.total());
        assertEquals(1, result.devices().size());
        HidLifecycleService.HidDeviceRow row = result.devices().get(0);
        assertEquals("path-1", row.path());
        assertEquals(N_H1234, row.vendorId());
        assertEquals(N_H5754, row.productId());
        assertEquals("MGS", row.typeCode());
        assertEquals("MultigasSense", row.typeLabel());
        assertEquals("SN1", row.serialNumber());
        assertFalse(row.open());
    }

    @Test
    @DisplayName("scan: пустые фильтры показывают все устройства")
    void scanWithoutFiltersShowsAll() {
        HidDeviceEntry first = mockEntry("path-1", N_H1234, N_H5754, "SN1");
        HidDeviceEntry second = mockEntry("path-2", N_H5678, N_H9999, null,
                Constants.SupportedHidDeviceType.UNKNOWN);
        when(hidPort.getAllDevices()).thenReturn(List.of(first, second));

        HidLifecycleService.HidScanResult result = service.scan("", null);

        assertEquals(2, result.devices().size());
        assertEquals("HID", result.devices().get(1).typeCode());
        assertEquals("Неизвестный HID", result.devices().get(1).typeLabel());
    }

    @Test
    @DisplayName("info: отдаёт карточку устройства по стабильному пути")
    void infoByPathDelegates() {
        HidDeviceEntry entry = mockEntry("path-1", N_H1234, N_H5754, "SN1");
        HidDevice device = entry.getDevice();
        when(device.getUsage()).thenReturn(0x0001);
        when(device.getUsagePage()).thenReturn(N_HFF00);
        when(device.getInterfaceNumber()).thenReturn(2);
        when(device.getReleaseNumber()).thenReturn(N_H0102);
        when(device.getLastErrorMessage()).thenReturn("нет");
        when(hidPort.getAllDevices()).thenReturn(List.of(entry));

        HidLifecycleService.HidDeviceInfo info = service.info("path-1");

        assertEquals("path-1", info.path());
        assertEquals(N_H1234, info.vendorId());
        assertEquals(N_H5754, info.productId());
        assertEquals("MGS", info.typeCode());
        assertEquals("SN1", info.serialNumber());
        assertEquals(0x0001, info.usage());
        assertEquals(N_HFF00, info.usagePage());
        assertEquals(2, info.interfaceNumber());
        assertEquals(N_H0102, info.releaseNumber());
        assertEquals("нет", info.lastError());
    }

    @Test
    @DisplayName("findDevice: неизвестный путь — понятная ошибка")
    void findDeviceNotFound() {
        when(hidPort.getAllDevices()).thenReturn(List.of());

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> service.findDevice("missing"));

        assertTrue(error.getMessage().contains("missing"));
    }

    @Test
    @DisplayName("normalizeHexId: срезает 0x, пробелы и переводит в верхний регистр")
    void normalizeHexId() {
        assertEquals("1234", HidLifecycleService.normalizeHexId(" 0x1234 "));
        assertEquals("ABCD", HidLifecycleService.normalizeHexId("abcd"));
        assertEquals("", HidLifecycleService.normalizeHexId(null));
    }

    private static HidDeviceEntry mockEntry(String path, int vendorId, int productId, String serial) {
        return mockEntry(path, vendorId, productId, serial,
                Constants.SupportedHidDeviceType.MULTIGASSENSE);
    }

    private static HidDeviceEntry mockEntry(String path, int vendorId, int productId, String serial,
                                            Constants.SupportedHidDeviceType type) {
        HidDevice device = mock(HidDevice.class);
        when(device.getPath()).thenReturn(path);
        when(device.getVendorId()).thenReturn(vendorId);
        when(device.getProductId()).thenReturn(productId);
        when(device.getManufacturer()).thenReturn("ACME");
        when(device.getProduct()).thenReturn("Device " + path);
        when(device.isOpen()).thenReturn(false);

        HidDeviceEntry entry = mock(HidDeviceEntry.class);
        when(entry.getDevice()).thenReturn(device);
        when(entry.getPath()).thenReturn(path);
        when(entry.getVendorId()).thenReturn(vendorId);
        when(entry.getProductId()).thenReturn(productId);
        when(entry.getSerialNumber()).thenReturn(serial);
        when(entry.getDeviceType()).thenReturn(type);
        return entry;
    }
}
