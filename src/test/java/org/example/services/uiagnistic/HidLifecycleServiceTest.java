package org.example.services.uiagnistic;

import org.example.services.transport.hid.HidDeviceEntry;
import org.example.services.transport.hid.HidDeviceTypeFilter;
import org.example.services.transport.hid.HidPort;
import org.example.utilites.Constants;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class HidLifecycleServiceTest {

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
}
