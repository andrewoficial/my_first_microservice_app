package org.example.services;

import java.util.List;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.services.properties.MyProperties;
import org.example.services.settings.AppTheme;
import org.example.transport.ble.BleTransportService;
import org.example.transport.hid.HidDeviceScanner;
import org.hid4java.jna.HidApi;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Сценарий настроек приложения для обоих UI: Swing и Web.
 *
 * <p>Окна настроек больше не работают с {@link MyProperties} напрямую: они читают
 * и сохраняют значения через этот сервис. Здесь же живут значения по умолчанию,
 * нормализация порта и проверка ввода. Благодаря этому панель можно заменить
 * (например, на WebUI), не перенося в неё бизнес-правила.</p>
 *
 * <p>Сервис не импортирует Swing и не применяет тему оформления — это делает
 * конкретный UI. Логирование уровня — инфраструктурная настройка, поэтому
 * применяется здесь.</p>
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class SettingsService {
    private static final int N_65535 = 65535;

    public static final String DEFAULT_WEB_PORT = "8080";
    public static final String POSTGRES_DRIVER = "org.postgresql.Driver";
    public static final String POSTGRES_URL = "jdbc:postgresql://localhost:5432/elephant";
    public static final String H2_DRIVER = "org.h2.Driver";
    /**
     * Файловая H2, а не in-memory: пользователи, добавленные через панель
     * управления сервером, должны переживать перезапуск приложения.
     */
    public static final String H2_URL = "jdbc:h2:file:./data/elephant-monitor;AUTO_SERVER=TRUE";
    public static final String H2_LOGIN = "sa";

    private final MyProperties properties;

    // ------------------------------------------------------------------
    // Сервер / база данных
    // ------------------------------------------------------------------

    public record ServerSettings(
            String webPort,
            boolean offlineMode,
            String dbUrl,
            String dbLogin,
            String dbPassword
    ) {
    }

    public ServerSettings loadServerSettings() {
        boolean offline = isOfflineMode();
        return new ServerSettings(
                normalizeWebPort(properties.getPrt()),
                offline,
                offline ? H2_URL : defaultIfBlank(properties.getUrl(), POSTGRES_URL),
                offline ? H2_LOGIN : nullToEmpty(properties.getUsr()),
                offline ? "" : nullToEmpty(properties.getPwd())
        );
    }

    /**
     * Сохраняет настройки сервера и возвращает то, что реально записано
     * (порт и URL могли быть нормализованы).
     */
    public ServerSettings saveServerSettings(ServerSettings settings) {
        if (settings == null) {
            return loadServerSettings();
        }
        String webPort = normalizeWebPort(settings.webPort());
        if (settings.offlineMode()) {
            properties.setDrv(H2_DRIVER);
            properties.setUrl(H2_URL);
            properties.setUsr(H2_LOGIN);
            properties.setPwd("");
            properties.setPrt(webPort);
            return new ServerSettings(webPort, true, H2_URL, H2_LOGIN, "");
        }
        String dbUrl = defaultIfBlank(settings.dbUrl(), POSTGRES_URL);
        String dbLogin = nullToEmpty(settings.dbLogin());
        String dbPassword = nullToEmpty(settings.dbPassword());
        properties.setDrv(POSTGRES_DRIVER);
        properties.setUrl(dbUrl);
        properties.setUsr(dbLogin);
        properties.setPwd(dbPassword);
        properties.setPrt(webPort);
        return new ServerSettings(webPort, false, dbUrl, dbLogin, dbPassword);
    }

    public String normalizeWebPort(String value) {
        String port = value == null ? "" : value.trim();
        if (!port.matches("\\d{2,5}")) {
            return DEFAULT_WEB_PORT;
        }
        try {
            int portNumber = Integer.parseInt(port);
            return portNumber < 1 || portNumber > N_65535 ? DEFAULT_WEB_PORT : port;
        }
        catch (NumberFormatException e) {
            return DEFAULT_WEB_PORT;
        }
    }

    public boolean isOfflineMode() {
        String driver = properties.getDrv();
        // Дефолт — офлайн: пустой/незаданный драйвер (свежий конфиг) означает
        // встроенную H2; сохранённый Postgres переключает галочку в online.
        return driver == null || driver.isBlank() || driver.toLowerCase().contains("h2");
    }

    public String currentWebPort() {
        return normalizeWebPort(properties.getPrt());
    }

    // ------------------------------------------------------------------
    // Опрос
    // ------------------------------------------------------------------

    public record PollingSettings(boolean syncEnabled, int allowedDeltaMs, int windowMs) {
    }

    public PollingSettings loadPollingSettings() {
        return new PollingSettings(
                properties.getNeedSyncSavingAnswer(),
                properties.getSyncSavingAnswerTimerLimitMS(),
                properties.getSyncSavingAnswerWindowMS()
        );
    }

    public PollingSettings savePollingSettings(boolean syncEnabled,
                                               String allowedDeltaText,
                                               String windowText) {
        if (!syncEnabled) {
            properties.setNeedSyncSavingAnswer(false);
            return new PollingSettings(false,
                    properties.getSyncSavingAnswerTimerLimitMS(),
                    properties.getSyncSavingAnswerWindowMS());
        }
        int allowedDelta = requirePositiveInt(allowedDeltaText,
                "Допустимая разница в ответах (мс)");
        int window = requirePositiveInt(windowText,
                "Макс. время пропуска ответов (мс)");
        properties.setNeedSyncSavingAnswer(true);
        properties.setSyncSavingAnswerTimerLimitMS(allowedDelta);
        properties.setSyncSavingAnswerWindowMS(window);
        return new PollingSettings(true, allowedDelta, window);
    }

    // ------------------------------------------------------------------
    // Соединения
    // ------------------------------------------------------------------

    public boolean isShowAllHidDevices() {
        return properties.isShowAllHidDevices();
    }

    public void saveShowAllHidDevices(boolean showAll) {
        properties.setShowAllHidDevices(showAll);
    }

    /**
     * Мастер-выключатель HID-стека ({@code hid.enabled}): читается сканером
     * при первом обращении, поэтому смена применяется при следующем запуске.
     */
    public boolean isHidStackEnabled() {
        return properties.isHidEnabled();
    }

    public void saveHidStackEnabled(boolean enabled) {
        properties.setHidEnabled(enabled);
    }

    /**
     * Мастер-выключатель BLE-стека ({@code ble.enabled}): пока выключен,
     * нативное ядро не загружается даже при первом обращении.
     */
    public boolean isBleStackEnabled() {
        return properties.isBleEnabled();
    }

    public void saveBleStackEnabled(boolean enabled) {
        properties.setBleEnabled(enabled);
    }

    /** Фоновый BLE-скан при запуске приложения (наполняет кэш устройств). */
    public boolean isBleScanOnStartup() {
        return properties.isBleScanOnStartup();
    }

    public void saveBleScanOnStartup(boolean enabled) {
        properties.setBleScanOnStartup(enabled);
    }

    /**
     * Состояние BLE-стека одной строкой (для отображения в UI).
     * Логика совпадает с панелью настроек Swing: при выключенном стеке
     * важно, загружено ли ядро до выключения — оно выгрузится при перезапуске.
     */
    public String bleState() {
        if (!isBleStackEnabled()) {
            return BleTransportService.isCoreLoaded()
                    ? "Стек отключён — загруженное ядро будет выгружено после перезапуска."
                    : "Стек отключён — нативное ядро не загружается.";
        }
        return BleTransportService.describeCoreState() + ".";
    }

    /**
     * Состояние HID-стека одной строкой (для отображения в UI): версия hidapi
     * или причина, по которой стек ещё не инициализирован.
     */
    public String hidState() {
        if (!isHidStackEnabled()) {
            return "Стек отключён — hidapi не инициализируется.";
        }
        HidDeviceScanner scanner = HidDeviceScanner.getInstance();
        if (scanner.isEnabled()) {
            return "hidapi " + HidApi.getVersion() + " — стек инициализирован.";
        }
        // Сканер — singleton, созданный при выключенной настройке: перечитать нельзя
        return "Стек будет инициализирован при следующем запуске приложения.";
    }

    // ------------------------------------------------------------------
    // Внешний вид
    // ------------------------------------------------------------------

    /** Доступные темы для выпадающего списка (key — значение в настройках). */
    public List<AppTheme> themeOptions() {
        return List.of(AppTheme.values());
    }

    public String loadThemeKey() {
        return properties.getGuiTheme();
    }

    public void saveThemeKey(String themeKey) {
        properties.setGuiTheme(themeKey);
    }

    // ------------------------------------------------------------------
    // Отладка / уровень логирования
    // ------------------------------------------------------------------

    public Level loadLogLevel() {
        Logger rootLogger = (Logger) LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME);
        Level level = rootLogger.getLevel();
        if (level != null) {
            return level;
        }
        Level stored = properties.getLogLevel();
        return stored != null ? stored : Level.INFO;
    }

    public void applyLogLevel(Level level) {
        if (level == null) {
            return;
        }
        Logger rootLogger = (Logger) LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME);
        rootLogger.setLevel(level);
        properties.setLogLevel(level);
    }

    // ------------------------------------------------------------------
    // Логи данных
    // ------------------------------------------------------------------

    public record DebugLogSettings(
            boolean enabled,
            String separator,
            boolean outputAscii,
            boolean outputHex,
            boolean inputParsed,
            boolean inputAscii,
            boolean inputHex
    ) {
    }

    public record NormalLogSettings(
            boolean enabled,
            String separator,
            boolean outputAscii,
            boolean inputParsed,
            boolean inputAscii
    ) {
    }

    public record LogSettings(DebugLogSettings debug, NormalLogSettings normal) {
    }

    public LogSettings loadLogSettings() {
        return new LogSettings(
                new DebugLogSettings(
                        properties.isDbgLogState(),
                        properties.getDbgLogSeparator(),
                        properties.isDbgLogOutputASCII(),
                        properties.isDbgLogOutputHEX(),
                        properties.isDbgLogInputParsed(),
                        properties.isDbgLogInputASCII(),
                        properties.isDbgLogInputHEX()
                ),
                new NormalLogSettings(
                        properties.isCsvLogState(),
                        properties.getCsvLogSeparator(),
                        properties.isCsvLogOutputASCII(),
                        properties.isCsvLogInputParsed(),
                        properties.isCsvLogInputASCII()
                )
        );
    }

    public void saveLogSettings(LogSettings settings) {
        if (settings == null) {
            return;
        }
        DebugLogSettings debug = settings.debug();
        if (debug != null) {
            properties.setDbgLogState(debug.enabled());
            if (debug.enabled()) {
                properties.setDbgLogSeparator(debug.separator());
                properties.setDbgLogOutputASCII(debug.outputAscii());
                properties.setDbgLogOutputHEX(debug.outputHex());
                properties.setDbgLogInputParsed(debug.inputParsed());
                properties.setDbgLogInputASCII(debug.inputAscii());
                properties.setDbgLogInputHEX(debug.inputHex());
            }
        }
        NormalLogSettings normal = settings.normal();
        if (normal != null) {
            properties.setCsvLogState(normal.enabled());
            if (normal.enabled()) {
                properties.setCsvLogSeparator(normal.separator());
                properties.setCsvLogOutputASCII(normal.outputAscii());
                properties.setCsvLogInputParsed(normal.inputParsed());
                properties.setCsvLogInputASCII(normal.inputAscii());
            }
        }
        log.info("Настройки ведения логов сохранены");
    }

    // ------------------------------------------------------------------
    // Обновление программы
    // ------------------------------------------------------------------

    public record UpdateSettings(
            String gitflicToken,
            String githubToken,
            String giteaToken,
            String gitflicRepo,
            String githubRepo,
            String giteaRepo
    ) {
    }

    public UpdateSettings loadUpdateSettings() {
        return new UpdateSettings(
                properties.getGitflicToken(),
                properties.getGithubToken(),
                properties.getGiteaToken(),
                properties.getGitflicRepo(),
                properties.getGithubRepo(),
                properties.getGiteaRepo()
        );
    }

    public void saveUpdateSettings(UpdateSettings settings) {
        if (settings == null) {
            return;
        }
        properties.setGitflicToken(nullToEmpty(settings.gitflicToken()));
        properties.setGithubToken(nullToEmpty(settings.githubToken()));
        properties.setGiteaToken(nullToEmpty(settings.giteaToken()));
        properties.setGitflicRepo(nullToEmpty(settings.gitflicRepo()));
        properties.setGithubRepo(nullToEmpty(settings.githubRepo()));
        properties.setGiteaRepo(nullToEmpty(settings.giteaRepo()));
    }

    public String currentVersion() {
        return properties.getVersion();
    }

    // ------------------------------------------------------------------
    // Внутренние помощники
    // ------------------------------------------------------------------

    private static int requirePositiveInt(String raw, String title) {
        String value = raw == null ? "" : raw.trim();
        if (!value.matches("\\d+")) {
            throw new IllegalArgumentException(invalidValueMessage(value, title));
        }
        int parsed;
        try {
            parsed = Integer.parseInt(value);
        }
        catch (NumberFormatException e) {
            throw new IllegalArgumentException(invalidValueMessage(value, title));
        }
        if (parsed <= 0) {
            throw new IllegalArgumentException(invalidValueMessage(value, title));
        }
        return parsed;
    }

    private static String invalidValueMessage(String value, String title) {
        return "Некорректное значение \"" + value + "\" для поля \"" + title + "\".";
    }

    private static String defaultIfBlank(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value.trim();
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}
