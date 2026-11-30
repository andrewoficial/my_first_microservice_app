package org.example.services.transport.hid;

import org.hid4java.HidDevice;
import org.hid4java.HidServices;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Безопасная ветка без нативного hidapi: проверяем мастер-выключатель {@code hid.enabled}.
 * Режимы с включённым стеком проверяются на реальном компьютере.
 */
class HidDeviceScannerTest {

    @Test
    void disabledScannerIsNotEnabledAndReturnsEmpty() {
        HidDeviceScanner.Settings settings = mock(HidDeviceScanner.Settings.class);
        when(settings.isHidEnabled()).thenReturn(false);

        HidDeviceScanner scanner = new HidDeviceScanner(settings);

        assertFalse(scanner.isEnabled());
        assertTrue(scanner.scanAllHidDevices().isEmpty());
        verify(settings, never()).isShowAllHidDevices();
    }

    private static HidDeviceScanner scannerWithServices(HidServices services) throws Exception {
        HidDeviceScanner.Settings settings = mock(HidDeviceScanner.Settings.class);
        when(settings.isHidEnabled()).thenReturn(false);
        HidDeviceScanner scanner = new HidDeviceScanner(settings);
        Field field = HidDeviceScanner.class.getDeclaredField("hidServices");
        field.setAccessible(true);
        field.set(scanner, services);
        return scanner;
    }

    @Test
    @DisplayName("Включённый сканер в режиме showAll: ленивый start и каждый scan отдаёт список")
    void showAllUsesLazyManagedScan() throws Exception {
        HidDeviceScanner.Settings settings = mock(HidDeviceScanner.Settings.class);
        when(settings.isHidEnabled()).thenReturn(false);
        when(settings.isShowAllHidDevices()).thenReturn(true);
        HidDeviceScanner scanner = scannerWithServices(mock(HidServices.class));

        Field settingsField = HidDeviceScanner.class.getDeclaredField("settings");
        settingsField.setAccessible(true);
        settingsField.set(scanner, settings);

        HidServices services = (HidServices) scannerField(scanner);
        HidDevice device = mock(HidDevice.class);
        when(services.getAttachedHidDevices()).thenReturn(List.of(device));

        assertTrue(scanner.isEnabled());
        assertSame(device, scanner.scanAllHidDevices().get(0));
        assertSame(device, scanner.scanAllHidDevices().get(0));

        verify(services, times(1)).start();
        verify(services, times(2)).scan();
    }

    private static Object scannerField(HidDeviceScanner scanner) throws Exception {
        Field field = HidDeviceScanner.class.getDeclaredField("hidServices");
        field.setAccessible(true);
        return field.get(scanner);
    }

    @Test
    @DisplayName("isEnabled следует за внедрённым HidServices, даже если настройки выключены")
    void enabledFlagFollowsInjectedServices() throws Exception {
        HidServices services = mock(HidServices.class);
        HidDeviceScanner scanner = scannerWithServices(services);

        assertTrue(scanner.isEnabled());
        verify(services, never()).start();
    }
}
