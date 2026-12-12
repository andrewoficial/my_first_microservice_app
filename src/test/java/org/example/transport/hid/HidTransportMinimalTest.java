package org.example.transport.hid;

import static org.example.core.utilites.Constants.HidCommunication.MIKROSENSE_TARGET_PRODUCT_ID;
import static org.example.core.utilites.Constants.HidCommunication.MULTIGASSENSE_TARGET_PRODUCT_ID;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.lang.reflect.Field;
import java.util.List;

import org.example.core.utilites.Constants;
import org.hid4java.HidDevice;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Минимальная страховочная сетка HID-транспорта: только чистые данные и guard'ы,
 * без обращения к нативному hidapi (мастер-выключатель уже проверен в HidDeviceScannerTest).
 */
class HidTransportMinimalTest {
    private static final int VENDOR_ID = 0x1234;
    private static final int ABSENT_INDEX = 42;

    private static HidDeviceEntry entry(int productId, String path, String serialNumber) {
        HidDevice device = mock(HidDevice.class);
        when(device.getProductId()).thenReturn(productId);
        when(device.getVendorId()).thenReturn(VENDOR_ID);
        when(device.getPath()).thenReturn(path);
        when(device.getSerialNumber()).thenReturn(serialNumber);
        return new HidDeviceEntry(device);
    }

    @Test
    @DisplayName("HidDeviceTypeFilter: подпись и тип для комбобокса")
    void filterEnumLabelsAndTypes() {
        assertEquals("Все типы", HidDeviceTypeFilter.ALL.toString());
        assertNull(HidDeviceTypeFilter.ALL.getDeviceType());
        assertEquals(Constants.SupportedHidDeviceType.MULTIGASSENSE,
                HidDeviceTypeFilter.MULTIGASSENSE.getDeviceType());
        assertEquals(Constants.SupportedHidDeviceType.MIKROSENSE,
                HidDeviceTypeFilter.MIKROSENSE.getDeviceType());
        assertEquals("MultigasSense", HidDeviceTypeFilter.MULTIGASSENSE.toString());
        assertEquals("MikroSense", HidDeviceTypeFilter.MIKROSENSE.toString());
    }

    @Test
    @DisplayName("HidDeviceEntry: классификация productId по константам Multigas")
    void entryClassifiesKnownProductIds() {
        assertEquals(Constants.SupportedHidDeviceType.MULTIGASSENSE,
                HidDeviceEntry.classifyProductId(MULTIGASSENSE_TARGET_PRODUCT_ID));
        assertEquals(Constants.SupportedHidDeviceType.MIKROSENSE,
                HidDeviceEntry.classifyProductId(MIKROSENSE_TARGET_PRODUCT_ID));
        assertEquals(Constants.SupportedHidDeviceType.UNKNOWN, HidDeviceEntry.classifyProductId(1));

        assertTrue(entry(MULTIGASSENSE_TARGET_PRODUCT_ID, "p1", null).isKnown());
        assertTrue(entry(MIKROSENSE_TARGET_PRODUCT_ID, "p2", null).isKnown());
        assertFalse(entry(1, "p3", null).isKnown());
    }

    @Test
    @DisplayName("HidDeviceEntry: displayLabel — серийник, короткий путь или vid/pid")
    void entryDisplayLabel() {
        assertEquals("MGS SN-1", entry(MULTIGASSENSE_TARGET_PRODUCT_ID, "/dev/hidraw0", "SN-1").getDisplayLabel());
        assertEquals("MKRS hidraw0", entry(MIKROSENSE_TARGET_PRODUCT_ID, "/dev/hidraw0", "").getDisplayLabel());
        assertEquals("HID vid=0x1234 pid=0x0001 ?",
                entry(1, null, null).getDisplayLabel());
    }

    @Test
    @DisplayName("HidDeviceEntry: null device запрещён, equals/hashCode по path, toString = label")
    void entryIdentity() {
        NullPointerException ex = assertThrows(NullPointerException.class, () -> new HidDeviceEntry(null));
        assertEquals("device", ex.getMessage());

        HidDeviceEntry first = entry(MULTIGASSENSE_TARGET_PRODUCT_ID, "path-A", "SN");
        HidDeviceEntry second = entry(MIKROSENSE_TARGET_PRODUCT_ID, "path-A", null);
        HidDeviceEntry other = entry(MULTIGASSENSE_TARGET_PRODUCT_ID, "path-B", "SN");

        assertEquals(first, second);
        assertEquals(first.hashCode(), second.hashCode());
        assertNotEquals(first, other);
        assertSame(first.getDevice(), first.getDevice());
        assertEquals(first.getDisplayLabel(), first.toString());
    }

    @Test
    @DisplayName("HidPort: пустое начальное состояние, guard'ы setDevice и snapshot")
    void portInitialStateAndGuards() throws Exception {
        HidPort port = new HidPort();

        assertTrue(port.getAllDevices().isEmpty());
        assertTrue(port.snapshot().isEmpty());
        assertTrue(port.listDevices(true, null).isEmpty());
        assertTrue(port.listKnownDevices().isEmpty());
        assertEquals(-1, port.getActiveIndex());
        assertNull(port.getActiveDevice());

        port.setDevice(-1);
        port.setDevice(ABSENT_INDEX);
        port.setDevice((HidDeviceEntry) null);
        assertNull(port.getActiveDevice());
        assertEquals(-1, port.getActiveIndex());

        HidDeviceEntry unknown = entry(1, "not-in-list", null);
        port.setDevice(unknown);
        assertSame(unknown, port.getActiveDevice());
        assertEquals(-1, port.getActiveIndex());

        assertThrows(UnsupportedOperationException.class,
                () -> port.snapshot().add(unknown));
    }

    @Test
    @DisplayName("HidPort: фильтры списка и выбор по индексу (инъекция кэша без scanAllHidDevices)")
    void portFiltersAndSetByIndex() throws Exception {
        HidPort port = new HidPort();
        HidDeviceEntry mgs = entry(MULTIGASSENSE_TARGET_PRODUCT_ID, "mgs", "SN1");
        HidDeviceEntry mkrs = entry(MIKROSENSE_TARGET_PRODUCT_ID, "mkrs", "SN2");
        HidDeviceEntry unknown = entry(1, "other", null);

        Field devices = HidPort.class.getDeclaredField("devices");
        devices.setAccessible(true);
        devices.set(port, List.of(mgs, mkrs, unknown));

        assertEquals(List.of(mgs, mkrs), port.listDevices(true, null));
        assertEquals(List.of(mkrs), port.listDevices(false, Constants.SupportedHidDeviceType.MIKROSENSE));
        assertEquals(List.of(mgs, mkrs, unknown), port.listDevices(false,
                Constants.SupportedHidDeviceType.UNKNOWN));

        port.setDevice(2);
        assertSame(unknown, port.getActiveDevice());
        assertEquals(2, port.getActiveIndex());
        port.showAllDevices();
    }
}
