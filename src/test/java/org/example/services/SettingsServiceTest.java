package org.example.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.example.services.properties.MyProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Тесты SettingsService — сервисного сценария окна настроек.
 *
 * <p>Мок MyProperties: сервис не должен трогать файлы настроек в тестах.
 * Проверяются значения по умолчанию, нормализация порта и то, что выключенные
 * блоки логов не перезаписывают свои вложенные настройки.</p>
 */
public class SettingsServiceTest {
    private static final int N_100 = 100;
    private static final int N_1000 = 1000;
    private static final int N_150 = 150;
    private static final int N_3000 = 3000;

    private MyProperties properties;
    private SettingsService service;

    @BeforeEach
    public void setUp() {
        properties = mock(MyProperties.class);
        service = new SettingsService(properties);
    }

    // ------------------------------------------------------------------
    // Сервер / база данных
    // ------------------------------------------------------------------

    @Test
    @DisplayName("saveServerSettings: offline-режим принудительно включает H2")
    public void saveServerSettingsOfflineUsesH2() {
        SettingsService.ServerSettings saved = service.saveServerSettings(
                new SettingsService.ServerSettings("9090", true, "ignored", "user", "pass"));

        assertEquals("9090", saved.webPort());
        assertTrue(saved.offlineMode());
        assertEquals(SettingsService.H2_URL, saved.dbUrl());
        assertEquals(SettingsService.H2_LOGIN, saved.dbLogin());
        assertEquals("", saved.dbPassword());

        verify(properties).setDrv(SettingsService.H2_DRIVER);
        verify(properties).setUrl(SettingsService.H2_URL);
        verify(properties).setUsr(SettingsService.H2_LOGIN);
        verify(properties).setPwd("");
        verify(properties).setPrt("9090");
    }

    @Test
    @DisplayName("saveServerSettings: online-режим подставляет PostgreSQL по умолчанию")
    public void saveServerSettingsOnlineUsesPostgresDefaults() {
        SettingsService.ServerSettings saved = service.saveServerSettings(
                new SettingsService.ServerSettings("8080", false, "  ", "user", null));

        assertEquals(SettingsService.POSTGRES_URL, saved.dbUrl());
        assertEquals("user", saved.dbLogin());
        assertEquals("", saved.dbPassword());

        verify(properties).setDrv(SettingsService.POSTGRES_DRIVER);
        verify(properties).setUrl(SettingsService.POSTGRES_URL);
        verify(properties).setUsr("user");
        verify(properties).setPwd("");
    }

    @Test
    @DisplayName("saveServerSettings: null не падает и возвращает текущие значения")
    public void saveServerSettingsNullLoadsCurrent() {
        when(properties.getPrt()).thenReturn("8081");

        SettingsService.ServerSettings saved = service.saveServerSettings(null);

        assertEquals("8081", saved.webPort());
        verify(properties, never()).setPrt("8081");
    }

    @Test
    @DisplayName("normalizeWebPort: невалидные и крайние значения уходят в 8080")
    public void normalizeWebPortFallsBackToDefault() {
        assertEquals("8080", service.normalizeWebPort(null));
        assertEquals("8080", service.normalizeWebPort(""));
        assertEquals("8080", service.normalizeWebPort("80x"));
        assertEquals("8080", service.normalizeWebPort("0"));
        assertEquals("8080", service.normalizeWebPort("70000"));
        assertEquals("80", service.normalizeWebPort("80"));
        assertEquals("65535", service.normalizeWebPort("65535"));
    }

    @Test
    @DisplayName("isOfflineMode: драйвер H2 (в любом регистре) — offline")
    public void isOfflineModeDetectsH2() {
        when(properties.getDrv()).thenReturn("org.h2.Driver");
        assertTrue(service.isOfflineMode());

        when(properties.getDrv()).thenReturn("org.postgresql.Driver");
        assertFalse(service.isOfflineMode());
    }

    @Test
    @DisplayName("isOfflineMode: по умолчанию (пустой/незаданный драйвер) — offline, состояние запоминается")
    public void isOfflineModeDefaultsToOffline() {
        when(properties.getDrv()).thenReturn(null);
        assertTrue(service.isOfflineMode(), "null-драйвер → офлайн");

        when(properties.getDrv()).thenReturn("");
        assertTrue(service.isOfflineMode(), "пустой драйвер → офлайн");

        // состояние запоминается: сохранили online → галочка снята
        when(properties.getDrv()).thenReturn("org.postgresql.Driver");
        SettingsService.ServerSettings saved = service.saveServerSettings(
                new SettingsService.ServerSettings("8080", false, "", "user", "pass"));
        assertFalse(saved.offlineMode());
        assertFalse(service.isOfflineMode());

        // сохранили offline → драйвер записался как H2 → галочка снова стоит
        saved = service.saveServerSettings(
                new SettingsService.ServerSettings("8080", true, "", "user", "pass"));
        assertTrue(saved.offlineMode());
        when(properties.getDrv()).thenReturn(SettingsService.H2_DRIVER);
        assertTrue(service.isOfflineMode());
    }

    // ------------------------------------------------------------------
    // Опрос
    // ------------------------------------------------------------------

    @Test
    @DisplayName("savePollingSettings: выключенная синхронизация не трогает лимиты")
    public void savePollingSettingsDisabledOnlyFlipsFlag() {
        service.savePollingSettings(false, "100", "1000");

        verify(properties).setNeedSyncSavingAnswer(false);
        verify(properties, never()).setSyncSavingAnswerTimerLimitMS(N_100);
        verify(properties, never()).setSyncSavingAnswerWindowMS(N_1000);
    }

    @Test
    @DisplayName("savePollingSettings: корректные значения сохраняются")
    public void savePollingSettingsValid() {
        SettingsService.PollingSettings saved = service.savePollingSettings(true, " 150 ", "3000");

        assertEquals(N_150, saved.allowedDeltaMs());
        assertEquals(N_3000, saved.windowMs());
        verify(properties).setNeedSyncSavingAnswer(true);
        verify(properties).setSyncSavingAnswerTimerLimitMS(N_150);
        verify(properties).setSyncSavingAnswerWindowMS(N_3000);
    }

    @Test
    @DisplayName("savePollingSettings: нечисловые/нулевые значения дают понятную ошибку")
    public void savePollingSettingsInvalidThrows() {
        IllegalArgumentException nonNumeric = assertThrows(IllegalArgumentException.class,
                () -> service.savePollingSettings(true, "abc", "3000"));
        assertTrue(nonNumeric.getMessage().contains("Допустимая разница"));

        IllegalArgumentException zero = assertThrows(IllegalArgumentException.class,
                () -> service.savePollingSettings(true, "100", "0"));
        assertTrue(zero.getMessage().contains("Макс. время"));

        verify(properties, never()).setNeedSyncSavingAnswer(true);
    }

    // ------------------------------------------------------------------
    // Соединения и внешний вид
    // ------------------------------------------------------------------

    @Test
    @DisplayName("saveShowAllHidDevices: значение уходит в настройки")
    public void saveShowAllHidDevices() {
        service.saveShowAllHidDevices(true);
        verify(properties).setShowAllHidDevices(true);
    }

    @Test
    @DisplayName("saveHidStackEnabled/saveBleStackEnabled/saveBleScanOnStartup: значения уходят в настройки")
    public void saveConnectionStackSettings() {
        service.saveHidStackEnabled(false);
        verify(properties).setHidEnabled(false);

        service.saveBleStackEnabled(false);
        verify(properties).setBleEnabled(false);

        service.saveBleScanOnStartup(true);
        verify(properties).setBleScanOnStartup(true);
    }

    @Test
    @DisplayName("saveThemeKey: ключ темы уходит в настройки")
    public void saveThemeKey() {
        service.saveThemeKey("flatlaf");
        verify(properties).setGuiTheme("flatlaf");
    }

    // ------------------------------------------------------------------
    // Логи данных
    // ------------------------------------------------------------------

    @Test
    @DisplayName("saveLogSettings: выключенные логи не перезаписывают вложенные флаги")
    public void saveLogSettingsDisabledKeepsNestedValues() {
        SettingsService.DebugLogSettings debug = new SettingsService.DebugLogSettings(
                false, ";", true, true, true, true, true);
        SettingsService.NormalLogSettings normal = new SettingsService.NormalLogSettings(
                false, "|", true, true, true);

        service.saveLogSettings(new SettingsService.LogSettings(debug, normal));

        verify(properties).setDbgLogState(false);
        verify(properties).setCsvLogState(false);
        verify(properties, never()).setDbgLogSeparator(";");
        verify(properties, never()).setCsvLogSeparator("|");
    }

    @Test
    @DisplayName("saveLogSettings: включённые логи сохраняют разделители и флаги")
    public void saveLogSettingsEnabledSavesNestedValues() {
        SettingsService.DebugLogSettings debug = new SettingsService.DebugLogSettings(
                true, ";", true, false, true, false, true);
        SettingsService.NormalLogSettings normal = new SettingsService.NormalLogSettings(
                true, "|", true, false, true);

        service.saveLogSettings(new SettingsService.LogSettings(debug, normal));

        verify(properties).setDbgLogState(true);
        verify(properties).setDbgLogSeparator(";");
        verify(properties).setDbgLogOutputASCII(true);
        verify(properties).setDbgLogOutputHEX(false);
        verify(properties).setDbgLogInputParsed(true);
        verify(properties).setDbgLogInputASCII(false);
        verify(properties).setDbgLogInputHEX(true);

        verify(properties).setCsvLogState(true);
        verify(properties).setCsvLogSeparator("|");
        verify(properties).setCsvLogOutputASCII(true);
        verify(properties).setCsvLogInputParsed(false);
        verify(properties).setCsvLogInputASCII(true);
    }

    // ------------------------------------------------------------------
    // Обновление программы
    // ------------------------------------------------------------------

    @Test
    @DisplayName("saveUpdateSettings: null-поля превращаются в пустые строки")
    public void saveUpdateSettingsNormalizesNulls() {
        service.saveUpdateSettings(new SettingsService.UpdateSettings(
                null, "gh", null, null, "repo", null));

        verify(properties).setGitflicToken("");
        verify(properties).setGithubToken("gh");
        verify(properties).setGiteaToken("");
        verify(properties).setGitflicRepo("");
        verify(properties).setGithubRepo("repo");
        verify(properties).setGiteaRepo("");
    }

    @Test
    @DisplayName("loadUpdateSettings: читает значения из настроек")
    public void loadUpdateSettingsReadsValues() {
        when(properties.getGitflicToken()).thenReturn("gf");
        when(properties.getGithubToken()).thenReturn("gh");
        when(properties.getGiteaToken()).thenReturn("gt");
        when(properties.getGitflicRepo()).thenReturn("r1");
        when(properties.getGithubRepo()).thenReturn("r2");
        when(properties.getGiteaRepo()).thenReturn("r3");

        SettingsService.UpdateSettings settings = service.loadUpdateSettings();

        assertEquals("gf", settings.gitflicToken());
        assertEquals("gh", settings.githubToken());
        assertEquals("gt", settings.giteaToken());
        assertEquals("r1", settings.gitflicRepo());
        assertEquals("r2", settings.githubRepo());
        assertEquals("r3", settings.giteaRepo());
    }
}
