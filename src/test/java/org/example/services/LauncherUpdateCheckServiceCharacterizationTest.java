package org.example.services;

import org.example.services.LauncherUpdateCheckService.Status;
import org.example.services.properties.MyProperties;
import org.example.services.update.LauncherUpdater;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Characterization-тесты фоновой проверки лаунчера. LauncherUpdater подменяется моком,
 * сетевые запросы и чтение реального launcher.exe не выполняются.
 */
class LauncherUpdateCheckServiceCharacterizationTest {

    private static final long TWO_HOURS = 2L * 60L * 60L * 1000L;

    private static void setField(Object target, String name, Object value) throws Exception {
        Field field = LauncherUpdateCheckService.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    private static void runCheck(LauncherUpdateCheckService service, boolean force) throws Exception {
        Method method = LauncherUpdateCheckService.class.getDeclaredMethod("runCheck", boolean.class);
        method.setAccessible(true);
        method.invoke(service, force);
    }

    private static LauncherUpdater.CheckResult result(boolean updateAvailable, String error,
                                                      Path local, String localHash,
                                                      LauncherUpdater.LauncherReleaseInfo latest) throws Exception {
        Constructor<LauncherUpdater.CheckResult> constructor =
                LauncherUpdater.CheckResult.class.getDeclaredConstructor(boolean.class, boolean.class,
                        String.class, Path.class, String.class, LauncherUpdater.LauncherReleaseInfo.class);
        constructor.setAccessible(true);
        return constructor.newInstance(updateAvailable, error != null, error, local, localHash, latest);
    }

    private static LauncherUpdater.CheckResult failedResult(String error) throws Exception {
        Method method = LauncherUpdater.CheckResult.class.getDeclaredMethod("failed", String.class);
        method.setAccessible(true);
        return (LauncherUpdater.CheckResult) method.invoke(null, error);
    }

    private static LauncherUpdateCheckService serviceWith(MyProperties properties,
                                                          LauncherUpdater updater) throws Exception {
        LauncherUpdateCheckService service = new LauncherUpdateCheckService(properties);
        setField(service, "launcherUpdater", updater);
        return service;
    }

    private static MyProperties propertiesWithOldCheck() {
        MyProperties properties = mock(MyProperties.class);
        when(properties.getLastLauncherUpdateCheckEpochMs()).thenReturn(System.currentTimeMillis() - TWO_HOURS);
        return properties;
    }

    private static LauncherUpdater.LauncherReleaseInfo release() {
        return new LauncherUpdater.LauncherReleaseInfo("2.0.0", "notes",
                "https://host/launcher.exe", "launcher.exe", "sha256:abc");
    }

    @Test
    @DisplayName("начальное состояние: IDLE, pending, путь не определён")
    void initialState() {
        LauncherUpdateCheckService service = new LauncherUpdateCheckService(null);

        assertEquals(Status.IDLE, service.getStatus());
        assertEquals("", service.getLatestVersion());
        assertNull(service.getInstalledLauncher());
        assertTrue(service.isPending());
        assertFalse(service.hasUpdate());
    }

    @Test
    @DisplayName("доступно обновление: UPDATE_AVAILABLE, версия и путь запоминаются")
    void updateAvailable() throws Exception {
        MyProperties properties = propertiesWithOldCheck();
        Path local = Path.of("C:\\ElephantMonitor\\launcher.exe");
        LauncherUpdater updater = mock(LauncherUpdater.class);
        when(updater.checkForUpdate()).thenReturn(result(true, null, local, "hash", release()));
        LauncherUpdateCheckService service = serviceWith(properties, updater);

        runCheck(service, false);

        assertEquals(Status.UPDATE_AVAILABLE, service.getStatus());
        assertEquals("2.0.0", service.getLatestVersion());
        assertEquals(local, service.getInstalledLauncher());
        assertTrue(service.hasUpdate());
        verify(properties).setLastLauncherUpdateCheckEpochMs(anyLong());
    }

    @Test
    @DisplayName("обновления нет: UP_TO_DATE")
    void upToDate() throws Exception {
        MyProperties properties = propertiesWithOldCheck();
        LauncherUpdater updater = mock(LauncherUpdater.class);
        when(updater.checkForUpdate()).thenReturn(result(false, null, Path.of("launcher.exe"), "hash", release()));
        LauncherUpdateCheckService service = serviceWith(properties, updater);

        runCheck(service, false);

        assertEquals(Status.UP_TO_DATE, service.getStatus());
        assertEquals("2.0.0", service.getLatestVersion());
        assertFalse(service.hasUpdate());
        verify(properties).setLastLauncherUpdateCheckEpochMs(anyLong());
    }

    @Test
    @DisplayName("failed-результат: FAILED без записи времени успешной проверки")
    void failedResult() throws Exception {
        MyProperties properties = propertiesWithOldCheck();
        LauncherUpdater updater = mock(LauncherUpdater.class);
        when(updater.checkForUpdate()).thenReturn(failedResult("нет launcher.exe"));
        LauncherUpdateCheckService service = serviceWith(properties, updater);

        runCheck(service, false);

        assertEquals(Status.FAILED, service.getStatus());
        assertEquals("", service.getLatestVersion());
        assertNull(service.getInstalledLauncher());
        verify(properties, never()).setLastLauncherUpdateCheckEpochMs(anyLong());
    }

    @Test
    @DisplayName("свежая проверка пропускается")
    void recentCheckIsSkipped() throws Exception {
        MyProperties properties = mock(MyProperties.class);
        when(properties.getLastLauncherUpdateCheckEpochMs()).thenReturn(System.currentTimeMillis());
        LauncherUpdater updater = mock(LauncherUpdater.class);
        LauncherUpdateCheckService service = serviceWith(properties, updater);

        runCheck(service, false);

        assertEquals(Status.UP_TO_DATE, service.getStatus());
        verify(updater, never()).checkForUpdate();
    }

    @Test
    @DisplayName("force=true обходит часовой интервал")
    void forceBypassesInterval() throws Exception {
        MyProperties properties = mock(MyProperties.class);
        when(properties.getLastLauncherUpdateCheckEpochMs()).thenReturn(System.currentTimeMillis());
        LauncherUpdater updater = mock(LauncherUpdater.class);
        when(updater.checkForUpdate()).thenReturn(result(false, null, Path.of("launcher.exe"), "", null));
        LauncherUpdateCheckService service = serviceWith(properties, updater);

        runCheck(service, true);

        assertEquals(Status.UP_TO_DATE, service.getStatus());
        assertEquals("", service.getLatestVersion());
        verify(updater).checkForUpdate();
        verify(properties).setLastLauncherUpdateCheckEpochMs(anyLong());
    }

    @Test
    @DisplayName("результат без latest и без ошибки: UP_TO_DATE с пустой версией")
    void missingLatest() throws Exception {
        MyProperties properties = propertiesWithOldCheck();
        LauncherUpdater updater = mock(LauncherUpdater.class);
        when(updater.checkForUpdate()).thenReturn(result(false, null, Path.of("launcher.exe"), "", null));
        LauncherUpdateCheckService service = serviceWith(properties, updater);

        runCheck(service, false);

        assertEquals(Status.UP_TO_DATE, service.getStatus());
        assertEquals("", service.getLatestVersion());
    }

    @Test
    @DisplayName("исключение updater: FAILED, без обращения к properties")
    void updaterException() throws Exception {
        MyProperties properties = propertiesWithOldCheck();
        LauncherUpdater updater = mock(LauncherUpdater.class);
        when(updater.checkForUpdate()).thenThrow(new IllegalStateException("boom"));
        LauncherUpdateCheckService service = serviceWith(properties, updater);

        runCheck(service, false);

        assertEquals(Status.FAILED, service.getStatus());
        assertEquals("", service.getLatestVersion());
        verify(properties, never()).setLastLauncherUpdateCheckEpochMs(anyLong());
    }
}
