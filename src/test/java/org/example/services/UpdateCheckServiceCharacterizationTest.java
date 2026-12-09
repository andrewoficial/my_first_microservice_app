package org.example.services;

import org.example.services.UpdateCheckService.Status;
import org.example.services.update.ProgramUpdater;
import org.example.services.properties.MyProperties;
import org.example.services.update.Release;
import org.example.services.update.SourceChangelog;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Characterization-тесты фоновой проверки обновлений программы. Сеть не используется:
 * ProgramUpdater подменяется моком, приватный runCheck вызывается напрямую.
 */
class UpdateCheckServiceCharacterizationTest {

    private static final long TWO_HOURS = 2L * 60L * 60L * 1000L;

    private static void setField(Object target, String name, Object value) throws Exception {
        Field field = UpdateCheckService.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    private static void runCheck(UpdateCheckService service, boolean force) throws Exception {
        Method method = UpdateCheckService.class.getDeclaredMethod("runCheck", boolean.class);
        method.setAccessible(true);
        method.invoke(service, force);
    }

    private static UpdateCheckService serviceWith(MyProperties properties, ProgramUpdater updater) throws Exception {
        UpdateCheckService service = new UpdateCheckService(properties);
        setField(service, "programUpdater", updater);
        return service;
    }

    private static MyProperties propertiesWithVersionAndOldCheck() {
        MyProperties properties = mock(MyProperties.class);
        when(properties.getVersion()).thenReturn("1.2.3");
        when(properties.getLastUpdateCheckEpochMs()).thenReturn(System.currentTimeMillis() - TWO_HOURS);
        return properties;
    }

    @Test
    @DisplayName("начальное состояние: IDLE, pending, без обновления")
    void initialState() {
        UpdateCheckService service = new UpdateCheckService(null);

        assertEquals(Status.IDLE, service.getStatus());
        assertEquals("", service.getLatestVersion());
        assertTrue(service.getChangelogs().isEmpty());
        assertTrue(service.isPending());
        assertFalse(service.hasUpdate());
    }

    @Test
    @DisplayName("успешная проверка с новой версией: UPDATE_AVAILABLE и запоминание времени")
    void updateAvailable() throws Exception {
        MyProperties properties = propertiesWithVersionAndOldCheck();
        ProgramUpdater updater = mock(ProgramUpdater.class);
        when(updater.getChangelogsSince("1.2.3")).thenReturn(List.of(
                new SourceChangelog("GitHub",
                        List.of(new Release("1.3.0", "новое", "https://host/app.jar")), null)));
        UpdateCheckService service = serviceWith(properties, updater);

        runCheck(service, false);

        assertEquals(Status.UPDATE_AVAILABLE, service.getStatus());
        assertEquals("1.3.0", service.getLatestVersion());
        assertEquals(1, service.getChangelogs().size());
        assertTrue(service.hasUpdate());
        assertFalse(service.isPending());
        verify(properties).setLastUpdateCheckEpochMs(anyLong());
    }

    @Test
    @DisplayName("успешная проверка без новых версий: UP_TO_DATE")
    void upToDate() throws Exception {
        MyProperties properties = propertiesWithVersionAndOldCheck();
        ProgramUpdater updater = mock(ProgramUpdater.class);
        when(updater.getChangelogsSince("1.2.3")).thenReturn(List.of(
                new SourceChangelog("GitHub", Collections.emptyList(), null)));
        UpdateCheckService service = serviceWith(properties, updater);

        runCheck(service, false);

        assertEquals(Status.UP_TO_DATE, service.getStatus());
        assertEquals("", service.getLatestVersion());
        assertFalse(service.hasUpdate());
        verify(properties).setLastUpdateCheckEpochMs(anyLong());
    }

    @Test
    @DisplayName("свежая успешная проверка пропускается, даже если updater вернул бы обновление")
    void recentCheckIsSkipped() throws Exception {
        MyProperties properties = mock(MyProperties.class);
        when(properties.getVersion()).thenReturn("1.2.3");
        when(properties.getLastUpdateCheckEpochMs()).thenReturn(System.currentTimeMillis());
        ProgramUpdater updater = mock(ProgramUpdater.class);
        UpdateCheckService service = serviceWith(properties, updater);

        runCheck(service, false);

        assertEquals(Status.UP_TO_DATE, service.getStatus());
        verify(updater, never()).getChangelogsSince(anyString());
        verify(properties, never()).setLastUpdateCheckEpochMs(anyLong());
    }

    @Test
    @DisplayName("force=true обходит часовой интервал")
    void forceBypassesInterval() throws Exception {
        MyProperties properties = mock(MyProperties.class);
        when(properties.getVersion()).thenReturn("1.2.3");
        when(properties.getLastUpdateCheckEpochMs()).thenReturn(System.currentTimeMillis());
        ProgramUpdater updater = mock(ProgramUpdater.class);
        when(updater.getChangelogsSince("1.2.3")).thenReturn(Collections.emptyList());
        UpdateCheckService service = serviceWith(properties, updater);

        runCheck(service, true);

        assertEquals(Status.UP_TO_DATE, service.getStatus());
        verify(updater).getChangelogsSince("1.2.3");
        verify(properties).setLastUpdateCheckEpochMs(anyLong());
    }

    @Test
    @DisplayName("пустая версия: FAILED без обращения к updater")
    void blankVersionFails() throws Exception {
        MyProperties properties = mock(MyProperties.class);
        when(properties.getVersion()).thenReturn("  ");
        ProgramUpdater updater = mock(ProgramUpdater.class);
        UpdateCheckService service = serviceWith(properties, updater);

        runCheck(service, false);

        assertEquals(Status.FAILED, service.getStatus());
        verify(updater, never()).getChangelogsSince(anyString());
    }

    @Test
    @DisplayName("null-версия и properties=null: FAILED")
    void nullPropertiesFails() throws Exception {
        UpdateCheckService service = serviceWith(null, mock(ProgramUpdater.class));

        runCheck(service, false);

        assertEquals(Status.FAILED, service.getStatus());
    }

    @Test
    @DisplayName("исключение updater: FAILED, списки очищены")
    void updaterFailure() throws Exception {
        MyProperties properties = propertiesWithVersionAndOldCheck();
        ProgramUpdater updater = mock(ProgramUpdater.class);
        when(updater.getChangelogsSince(anyString())).thenThrow(new IllegalStateException(" network down "));
        UpdateCheckService service = serviceWith(properties, updater);

        runCheck(service, false);

        assertEquals(Status.FAILED, service.getStatus());
        assertEquals("", service.getLatestVersion());
        assertTrue(service.getChangelogs().isEmpty());
        verify(properties, never()).setLastUpdateCheckEpochMs(anyLong());
    }

    @Test
    @DisplayName("null-результат updater трактуется как «обновлений нет»")
    void nullResultIsUpToDate() throws Exception {
        MyProperties properties = propertiesWithVersionAndOldCheck();
        ProgramUpdater updater = mock(ProgramUpdater.class);
        when(updater.getChangelogsSince(anyString())).thenReturn(null);
        UpdateCheckService service = serviceWith(properties, updater);

        runCheck(service, false);

        assertEquals(Status.UP_TO_DATE, service.getStatus());
        assertTrue(service.getChangelogs().isEmpty());
    }

    @Test
    @DisplayName("чангelog с ошибкой не считается обновлением, даже если есть релиз")
    void errorChangelogIsNotAnUpdate() throws Exception {
        MyProperties properties = propertiesWithVersionAndOldCheck();
        ProgramUpdater updater = mock(ProgramUpdater.class);
        when(updater.getChangelogsSince("1.2.3")).thenReturn(List.of(
                new SourceChangelog("GitHub", List.of(new Release("9.9.9", "", "")), "HTTP 500")));
        UpdateCheckService service = serviceWith(properties, updater);

        runCheck(service, false);

        assertEquals(Status.UP_TO_DATE, service.getStatus());
        assertFalse(service.hasUpdate());
    }
}
