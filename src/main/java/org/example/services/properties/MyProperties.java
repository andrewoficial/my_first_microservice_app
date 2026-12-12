package org.example.services.properties;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;

import jakarta.annotation.PreDestroy;
import lombok.Getter;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import org.example.core.ConnectionType;
import org.example.core.MainLeftPanelState;
import org.example.core.MainLeftPanelStateCollection;
import org.example.protocols.BuiltInProtocolFactory;
import org.example.services.pooling.answers.AnswerStorage;
import org.example.transport.serial.BaudRatesList;
import org.example.transport.serial.DataBitsList;
import org.example.transport.serial.ParityList;
import org.example.transport.serial.StopBitsList;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
/**
 * Legacy singleton-мост настроек.
 *
 * <p>Хранение уже переведено на v2: {@link MyPropertiesFileHandler} читает
 * {@code config/configAccess.v2.properties}, legacy-файл используется только как
 * однократное семя миграции. Новый код должен получать настройки через DI, а не
 * через {@link #getInstance()}; сам класс остаётся ради совместимости до Фазы 3.</p>
 *
 * <p>Author: Andrew Kantser</p>
 * <p>Date: 2023 - 07 - 01</p>
 * <p>Refactored: 2025 - 01 - 05</p>
 *
 * @deprecated используйте v2-хранилище/внедрение зависимостей; статический
 * singleton будет удалён после переноса оставшихся вызовов на DI
 */
@Deprecated(since = "1.8.57", forRemoval = false)
@Slf4j
@Component
@ConfigurationProperties(prefix = "app")
public class MyProperties {
    private static final double D_100_0 = 100.0;
    private static final int N_10 = 10;
    private static final int N_100 = 100;
    private static final int N_1000 = 1000;
    private static final int N_100000 = 100000;
    private static final int N_6 = 6;
    private static final int N_64 = 64;
    private static final int N_999 = 999;
    private static final int N_999999 = 999999;
    private static final int N_99999999 = 99999999;

    private static MyProperties INSTANCE;

    @Getter
    private int tabCounter;

    @Getter
    private int portAcu10fd;

    @Getter
    private int speedAcu10fd;

    @Getter
    private int firstGasAcu10fd;

    @Getter
    private int secondGasAcu10fd;

    @Getter
    private double firstGasAcu10fdConcentration;

    @Getter
    private double secondGasAcu10fdConcentration;

    @Setter
    @Getter
    @Value("${app.version}")
    private String version;

    @Setter
    @Getter
    @Value("${app.title}")
    private String title;

    @Value("${fromSpringBooleanMarker}")
    private boolean fromSpring = false;

    @Getter
    private String drv = "";

    @Getter
    private String url = "";

    @Getter
    private String pwd = "";

    @Getter
    private String usr = "";

    @Getter
    private String prt = "";

    @Getter
    private String vegaAddress;

    @Getter
    private String vegaPassword;

    @Getter
    private String vegaLogin;

    private String updateSourceUrl = "";

    /** Epoch ms последней УСПЕШНОЙ проверки обновления программы (0 = ещё не проверяли). */
    private long lastUpdateCheckEpochMs = 0L;

    /** Epoch ms последней УСПЕШНОЙ проверки обновления лаунчера (0 = ещё не проверяли). */
    private long lastLauncherUpdateCheckEpochMs = 0L;

    private String gitflicToken = "";
    private String githubToken = "";
    private String giteaToken = "";
    private String gitflicRepo = "";
    private String githubRepo = "";
    private String giteaRepo = "";

    private String [] clientAssociationMarkers = new String[2];
    // Получается в результате атомизации полученных сообщений (например ответ содержит информацию о двух независимых
    // параметрах)
    private Integer [] clientAssociationID = new Integer[2];
    // Он же Гоша, он же Гоги, он же Жора, он же TabDev, tabN, номер вкладки
    private Integer [] tabNumber = new Integer[2];
    // Массив ( в той же последоватльности что и все массивы MainLeftPane) номеров вкладок

    @Getter
    private String[] ports = new String[2];

    private String logLevel;

    /** Выбранная тема интерфейса: "nimbus" или "flatlaf". */
    private String guiTheme = "nimbus";

    private boolean needSyncSavingAnswer = true;

    @Getter
    private int syncSavingAnswerTimerLimitMS = 1000; //1 sec

    @Getter
    private int syncSavingAnswerWindowMS = 100000; //100 sec

    // CSV Logging
    @Getter
    private boolean csvLogState = true;

    @Getter
    private String csvLogSeparator = ";";

    @Getter
    private boolean csvLogOutputASCII = false;

    @Getter
    private boolean csvLogInputASCII = false;

    @Getter
    private boolean csvLogInputParsed = false;

    @Getter
    private String guiLanguage = "";

    // TXT Logging
    @Getter
    private boolean dbgLogState = false;

    @Getter
    private String dbgLogSeparator = "\t";

    @Getter
    private boolean dbgLogOutputASCII = false;

    @Getter
    private boolean dbgLogOutputHEX = false;

    @Getter
    private boolean dbgLogInputASCII = false;

    @Getter
    private boolean dbgLogInputHEX = false;

    @Getter
    private boolean dbgLogInputParsed = false;

    // HID (hid4java)
    @Getter
    private boolean hidEnabled = true;

    @Getter
    private boolean showAllHidDevices = false;

    // BLE (elephant-ble)
    @Getter
    private boolean bleEnabled = true;

    @Getter
    private boolean bleScanOnStartup = false;

    @Getter
    private MainLeftPanelStateCollection leftPanelStateCollection;

    private final MyPropertiesFileHandler fileHandler = new MyPropertiesFileHandler();
    private MyPropertiesSettingsLoader settingsLoader;
    private java.util.Properties properties;

    // Приватный конструктор для Singleton (используется Spring'ом через рефлексию)
    private MyProperties() {
        log.info("Вызван приватный конструктор");
        initializeProperties();
        INSTANCE = this;
    }

    public static void restoreInstance(MyProperties instance) {
        INSTANCE = instance;
    }

    // Конструктор для Spring
    private AnswerStorage answerStorage;

    public MyProperties(boolean fromSpringContext, MainLeftPanelStateCollection mainLeftPanelStateCollection,
        AnswerStorage answerStorage) {
        this(fromSpringContext, mainLeftPanelStateCollection, answerStorage, null);
    }

    public MyProperties(
            boolean fromSpringContext,
            MainLeftPanelStateCollection mainLeftPanelStateCollection,
            AnswerStorage answerStorage,
            org.springframework.core.env.Environment environment) {
        log.info("Вызван публичный конструтор с параметром fromSpringContext " + fromSpringContext);
        if (fromSpringContext) {
            synchronized (MyProperties.class) {
                if (INSTANCE == null) {
                    leftPanelStateCollection = mainLeftPanelStateCollection;
                    this.answerStorage = answerStorage;
                    log.info("Задаю инстанс при запуске спринга");
                    initializeProperties();
                    INSTANCE = this;
                    log.info("Количество вкладок " + INSTANCE.getTabCounter());
                    log.info("activeProfile при запуске спринга: {}", resolveActiveProfile(environment));

                }
                else {
                    log.warn("Инстанс уже существует (динамический перезапуск?) ");
                    log.info("Количество вкладок " + INSTANCE.getTabCounter());
                    log.info("activeProfile (динамический перезапуск?): {}", resolveActiveProfile(environment));
                    leftPanelStateCollection = mainLeftPanelStateCollection;
                    this.answerStorage = answerStorage;
                }
            }
        }
        else {
            throw new IllegalStateException("Используйте метод getInstance() вне контекста Spring.");
        }
    }

    private static String resolveActiveProfile(org.springframework.core.env.Environment environment) {
        if (environment == null) {
            return "unknown";
        }
        String[] active = environment.getActiveProfiles();
        if (active.length > 0) {
            return String.join(",", active);
        }
        String[] defaults = environment.getDefaultProfiles();
        if (defaults.length > 0) {
            return "default:" + String.join(",", defaults);
        }
        return "unknown";
    }

    // Singleton вне Spring
    public static MyProperties getInstance() {
        if (INSTANCE == null) {
            synchronized (MyProperties.class) {
                if (INSTANCE == null) {
                    //log.warn("Вызван конструктор MyProperties вне Spring");
                    return null;
                    //На память и дароботку
                    // ReadMe нужно помещать в контекст спринга, потому что потом он создает свой. Получается две
                    // независимые сущности.
//                    log.info("Создаю инстанс при getInstance");
//                    MyProperties myProperties = new MyProperties();
//                    myProperties.initializeProperties();
//                    INSTANCE = myProperties;
//                    log.info("Количество вкладок " + INSTANCE.getTabCounter());

                }
            }
        }
        return INSTANCE;
    }

    @PreDestroy
    public void destroy() {
        log.info("Очистка Singleton при закрытии контекста");
        INSTANCE = null;
    }
    private void initializeProperties() {
        log.info("Инициализирую класс MyProperties");
        if (fileHandler.getSettingFile() == null) {
            log.error("Ошибка при работе с файлом настроек ");
            System.exit(1);
        }
        properties = fileHandler.loadPropertiesFromFile();
        settingsLoader = new MyPropertiesSettingsLoader(fileHandler, properties);

        logLevel = settingsLoader.getString("logLevel", "WARN");
        updateLogLevel(logLevel);
        guiTheme = settingsLoader.getString("guiTheme", "nimbus");
        tabNameLimit = settingsLoader.getInt("tabNameLimit",
            org.example.core.utilites.DeviceNameShortener.DEFAULT_TAB_NAME_LIMIT);
        needSyncSavingAnswer = settingsLoader.getBoolean("needSyncSavingAnswer", false);
        tabCounter = settingsLoader.getInt("tabCounter", 1);
        syncSavingAnswerTimerLimitMS = settingsLoader.getInt("syncSavingAnswerTimerLimitMS", N_1000);
        syncSavingAnswerWindowMS = settingsLoader.getInt("syncSavingAnswerWindowMS", N_100000);
        usr = settingsLoader.getString("usr", "user");
        pwd = settingsLoader.getString("pwd", "1234");
        prt = settingsLoader.getString("prt", "8075");
        url = settingsLoader.getString("url", "127.0.0.1");
        drv = settingsLoader.getString("drv", "jdbc:postgresql://");
        vegaLogin = settingsLoader.getString("vegaLogin", "root");
        vegaPassword = settingsLoader.getString("vegaPassword", "123");
        vegaAddress = settingsLoader.getString("vegaAddress", "ws://127.0.0.1:8002");
        updateSourceUrl = settingsLoader.getString("updateSourceUrl", "");
        lastUpdateCheckEpochMs = parseLongSafe(settingsLoader.getString("lastUpdateCheckEpochMs", "0"));
        lastLauncherUpdateCheckEpochMs = parseLongSafe(settingsLoader.getString("lastLauncherUpdateCheckEpochMs", "0"));
        gitflicToken = settingsLoader.getString("gitflicToken", "1d691a01-16a4-45df-b9c3-b9f24c6a8bfb");
        githubToken = settingsLoader.getString("githubToken", "");
        giteaToken = settingsLoader.getString("giteaToken", "");
        gitflicRepo = settingsLoader.getString("gitflicRepo", "https://gitflic.ru/project/andrewkantser/elephant-monitor/release?sort=TIME&direction=DESC");
        githubRepo = settingsLoader.getString("githubRepo", "https://api.github.com/repos/andrewoficial/my_first_microservice_app/releases?per_page=100");
        giteaRepo = settingsLoader.getString("giteaRepo", "");
        ports = settingsLoader.getStringArray("ports", "", tabCounter);
        clientAssociationMarkers = settingsLoader.getStringArray("clientAssociationMarkers", "", tabCounter);
        clientAssociationID = settingsLoader.getIntegerArray("clientAssociationID", 0, tabCounter);
        tabNumber = settingsLoader.getIntegerArray("tabNumber", 0, tabCounter);
        updatePairsState();

        // Load CSV settings
        csvLogState = settingsLoader.getBoolean("csvLogState", true);
        csvLogSeparator = settingsLoader.getString("csvLogSeparator", ";");
        guiLanguage = settingsLoader.getString("guiLanguage", "0");
        csvLogOutputASCII = settingsLoader.getBoolean("csvLogOutputASCII", false);
        csvLogInputASCII = settingsLoader.getBoolean("csvLogInputASCII", true);
        csvLogInputParsed = settingsLoader.getBoolean("csvLogInputParsed", false);

        // Load TXT settings
        dbgLogState = settingsLoader.getBoolean("dbgLogState", false);
        dbgLogSeparator = settingsLoader.getString("dbgLogSeparator", "\t");
        dbgLogOutputASCII = settingsLoader.getBoolean("dbgLogOutputASCII", false);
        dbgLogOutputHEX = settingsLoader.getBoolean("dbgLogOutputHEX", false);
        dbgLogInputASCII = settingsLoader.getBoolean("dbgLogInputASCII", false);
        dbgLogInputHEX = settingsLoader.getBoolean("dbgLogInputHEX", false);
        dbgLogInputParsed = settingsLoader.getBoolean("dbgLogInputParsed", false);

        // Load HID settings
        hidEnabled = settingsLoader.getBoolean("hid.enabled", true);
        showAllHidDevices = settingsLoader.getBoolean("showAllHidDevices", false);

        // Load BLE settings
        bleEnabled = settingsLoader.getBoolean("ble.enabled", true);
        bleScanOnStartup = settingsLoader.getBoolean("ble.scanOnStartup", false);

        //Load ACU10FD-MM
        portAcu10fd = settingsLoader.getInt("portAcu10fd", 0);
        speedAcu10fd = settingsLoader.getInt("speedAcu10fd", 0);
        firstGasAcu10fd = settingsLoader.getInt("firstGasAcu10fd", 0);
        secondGasAcu10fd = settingsLoader.getInt("secondGasAcu10fd", 0);
        firstGasAcu10fdConcentration = settingsLoader.getDouble("firstGasAcu10fdConcentration", D_100_0);
        secondGasAcu10fdConcentration = settingsLoader.getDouble("secondGasAcu10fdConcentration", 0.0);

        // Load Clients States
        updateLeftPanelStateCollectionClass();
    }

    public void setNeedSyncSavingAnswer(boolean state) {
        this.needSyncSavingAnswer = state;
        settingsLoader.setBoolean("needSyncSavingAnswer", state);
    }

    public void setSyncSavingAnswerTimerLimitMS(int value) {
        if (value < N_10 || value > N_999999) {
            log.warn("Передано значение меньше 10 и  больше 999999");
            return;
        }
        this.syncSavingAnswerTimerLimitMS = value;
        settingsLoader.setInt("syncSavingAnswerTimerLimitMS", value);
    }

    public void setSyncSavingAnswerTimerLimitMS(String value) {
        if (value == null || value.isEmpty()) {
            return;
        }
        int val = 0;
        try {
            val = Integer.parseInt(value);
        }
        catch (NumberFormatException exp) {
            log.warn("Передано неверное значение аргумента setSyncSavingAnswerTimerLimitMS" + exp.getMessage());
        }
        setSyncSavingAnswerTimerLimitMS(val);
    }

    public void setSyncSavingAnswerWindowMS(int value) {
        if (value < N_100 || value > N_99999999) {
            log.warn("Передано значение меньше 100 и  больше 99999999");
            return;
        }
        this.syncSavingAnswerWindowMS = value;
        settingsLoader.setInt("syncSavingAnswerWindowMS", value);
    }

    public void setSyncSavingAnswerWindowMS(String value) {
        if (value == null || value.isEmpty()) {
            return;
        }
        int val = 0;
        try {
            val = Integer.parseInt(value);
        }
        catch (NumberFormatException exp) {
            log.warn("Передано неверное значение аргумента setSyncSavingAnswerWindowMS" + exp.getMessage());
        }
        setSyncSavingAnswerWindowMS(val);
    }

    /**
     * Сохраняет связки «clientId ↔ идентификатор устройства» в те же ключи,
     * из которых они читаются при старте ({@code clientAssociationMarkers} —
     * идентификаторы, {@code clientAssociationID} — clientId вкладок).
     *
     * <p>Массивы пишутся одной операцией и сортируются по clientId, чтобы файл
     * был детерминированным. Пустые идентификаторы пропускаются.</p>
     */
    public void setIdentAndTabBounding(ConcurrentHashMap<Integer, String> pairs) {
        List<Integer> clientIds = (pairs == null)
                ? new ArrayList<>()
                : new ArrayList<>(pairs.keySet());
        clientIds.sort(Comparator.naturalOrder());

        List<String> identValues = new ArrayList<>(clientIds.size());
        List<String> idValues = new ArrayList<>(clientIds.size());
        for (Integer clientId : clientIds) {
            if (clientId == null) {
                continue;
            }
            String ident = pairs.get(clientId);
            if (ident == null || ident.isBlank()) {
                continue;
            }
            identValues.add(ident);
            idValues.add(String.valueOf(clientId));
        }

        clientAssociationMarkers = identValues.toArray(new String[0]);
        clientAssociationID = idValues.stream().map(Integer::valueOf).toArray(Integer[]::new);

        fileHandler.stageArray("clientAssociationMarkers", identValues);
        fileHandler.stageArray("clientAssociationID", idValues);
        properties.setProperty("clientAssociationMarkers", String.join(", ", identValues));
        properties.setProperty("clientAssociationID", String.join(", ", idValues));
        fileHandler.updateFileFromProperties(properties);
        log.debug("Обновлено значение ассоциаций идентификаторов и вкладок... ");
    }

    public void setPortForTab(String portName, int tabIdx) {
        if (portName == null || portName.isEmpty()) {
            log.warn("В метод сохранения ком-портов передано null название");
            return;
        }

        if (tabIdx < 0 || tabIdx > N_999) {
            log.warn("В метод сохранения ком-портов передано недопустимое значение номера вкладки");
            return;
        }

        if (ports == null) {
            ports = new String[Math.max(tabIdx + 1, 2)];
        }

        if (ports.length <= tabIdx) {
            ports = Arrays.copyOf(ports, tabIdx + 1);
            log.info("Произведено выравнивание длины сохраняемого массива к количеству вкладок");
        }

        for (int i = 0; i < ports.length; i++) {
            if (ports[i] == null || ports[i].isEmpty()) {
                ports[i] = "notOpen";
            }
        }

        ports[tabIdx] = portName;
        log.info("Для вкладки " + tabIdx + ". Обновлен ком порт на " + portName);

        settingsLoader.setStringArray("ports", ports, true);
    }

    public void setLogLevel(ch.qos.logback.classic.Level level) {
        this.logLevel = String.valueOf(level);
        properties.setProperty("logLevel", String.valueOf(level));
        fileHandler.updateFileFromProperties(properties);
        log.debug("Обновлено значение последнего logLevel: " + logLevel);
    }

    public void setTabCounter(int counter) {
        this.tabCounter = counter;
        properties.setProperty("tabCounter", String.valueOf(counter));
        fileHandler.updateFileFromProperties(properties);
        log.debug("Обновлено значение последнего tabCounter: " + logLevel);
    }

    public void setCsvLogState (boolean state) {
        settingsLoader.setBoolean("csvLogState", state);
        this.csvLogState = state;
    }

    public void setCsvLogSeparator(String separator) {
        if (separator == null || separator.isEmpty()) {
            log.warn("в setCsvLogSeparator не передан параметр разделителя");
            return;
        }
        this.csvLogSeparator = separator;
        settingsLoader.setString("csvLogSeparator", separator);
    }

    public void setPrt(String prt) {
        if (prt == null || prt.isEmpty()) {
            log.warn("в prt не передан параметр разделителя");
            return;
        }
        this.prt = prt;
        settingsLoader.setString("prt", prt);
    }

    public void setDrv(String value) {
        if (value == null || value.isBlank()) {
            log.warn("в setDrv не передан параметр драйвера");
            return;
        }
        this.drv = value;
        settingsLoader.setString("drv", value);
    }

    public void setUrl(String value) {
        if (value == null || value.isBlank()) {
            log.warn("в setUrl не передан параметр url");
            return;
        }
        this.url = value;
        settingsLoader.setString("url", value);
    }

    public void setUsr(String value) {
        if (value == null) {
            log.warn("в setUsr не передан параметр пользователя");
            return;
        }
        this.usr = value;
        // settingsLoader.setString rejects empty values; allow explicit empty username.
        properties.setProperty("usr", value);
        fileHandler.updateFileFromProperties(properties);
    }

    public void setPwd(String value) {
        if (value == null) {
            log.warn("в setPwd не передан параметр пароля");
            return;
        }
        this.pwd = value;
        // settingsLoader.setString rejects empty values; password may legitimately be empty (H2).
        properties.setProperty("pwd", value);
        fileHandler.updateFileFromProperties(properties);
    }

    public void setCsvLogOutputASCII (boolean state) {
        settingsLoader.setBoolean("csvLogOutputASCII", state);
        this.csvLogOutputASCII = state;
    }

    public void setCsvLogInputASCII (boolean state) {
        settingsLoader.setBoolean("csvLogInputASCII", state);
        this.csvLogInputASCII = state;
    }

    public void setCsvLogInputParsed (boolean state) {
        settingsLoader.setBoolean("csvLogInputParsed", state);
        this.csvLogInputParsed = state;
    }

    public void setDbgLogState(boolean state) {
        settingsLoader.setBoolean("dbgLogState", state);
        this.dbgLogState = state;
    }

    public void setDbgLogSeparator(String separator) {
        if (separator == null || separator.isEmpty()) {
            log.warn("в setDbgLogSeparator не передан параметр разделителя");
            return;
        }
        this.dbgLogSeparator = separator;
        settingsLoader.setString("dbgLogSeparator", separator);
    }

    public void setDbgLogOutputASCII(boolean state) {
        settingsLoader.setBoolean("dbgLogOutputASCII", state);
        this.dbgLogOutputASCII = state;
    }

    public void setDbgLogOutputHEX(boolean state) {
        settingsLoader.setBoolean("dbgLogOutputHEX", state);
        this.dbgLogOutputHEX = state;
    }

    public void setDbgLogInputASCII(boolean state) {
        settingsLoader.setBoolean("dbgLogInputASCII", state);
        this.dbgLogInputASCII = state;
    }

    public void setDbgLogInputHEX(boolean state) {
        settingsLoader.setBoolean("dbgLogInputHEX", state);
        this.dbgLogInputHEX = state;
    }

    public void setDbgLogInputParsed(boolean state) {
        settingsLoader.setBoolean("dbgLogInputParsed", state);
        this.dbgLogInputParsed = state;
    }

    public void setHidEnabled(boolean state) {
        settingsLoader.setBoolean("hid.enabled", state);
        this.hidEnabled = state;
    }

    public void setShowAllHidDevices(boolean state) {
        settingsLoader.setBoolean("showAllHidDevices", state);
        this.showAllHidDevices = state;
    }

    public void setBleEnabled(boolean state) {
        settingsLoader.setBoolean("ble.enabled", state);
        this.bleEnabled = state;
    }

    public void setBleScanOnStartup(boolean state) {
        settingsLoader.setBoolean("ble.scanOnStartup", state);
        this.bleScanOnStartup = state;
    }

    public void setVegaAddress(String adr) {
        if (adr == null || adr.isEmpty()) {
            log.warn("в setVegaAddress не передан адрес");
            return;
        }
        this.vegaAddress = adr;
        settingsLoader.setString("vegaAddress", adr);
    }

    public void setVegaPassword(String password) {
        if (password == null || password.isEmpty()) {
            log.warn("в setVegaPassword не передан пароль");
            return;
        }
        this.vegaPassword = password;
        settingsLoader.setString("vegaPassword", password);
    }

    public void setVegaLogin(String login) {
        if (login == null || login.isEmpty()) {
            log.warn("в setVegaPassword не передан пароль");
            return;
        }
        this.vegaLogin = login;
        settingsLoader.setString("vegaLogin", login);
    }

    /**
     * URL опционального источника обновлений заказчика (LAN / enterprise mirror).
     * Не путать со встроенными GitHub/GitFlic: это поле для офлайн-обновлений на предприятии.
     * Пустая строка = источник не используется. Формат пока GitHub-compatible JSON;
     * позже — явный выбор парсера (gitLike / jsonLike / …).
     */
    public String getUpdateSourceUrl() {
        return updateSourceUrl;
    }

    public void setUpdateSourceUrl(String value) {
        if (value == null) {
            value = "";
        }
        this.updateSourceUrl = value;
        settingsLoader.setString("updateSourceUrl", value);
    }

    /** Epoch ms последней успешной проверки обновления программы (0 = не проверяли). */
    public long getLastUpdateCheckEpochMs() {
        return lastUpdateCheckEpochMs;
    }

    public void setLastUpdateCheckEpochMs(long value) {
        this.lastUpdateCheckEpochMs = value;
        settingsLoader.setString("lastUpdateCheckEpochMs", String.valueOf(value));
    }

    /** Epoch ms последней успешной проверки обновления лаунчера (0 = не проверяли). */
    public long getLastLauncherUpdateCheckEpochMs() {
        return lastLauncherUpdateCheckEpochMs;
    }

    public void setLastLauncherUpdateCheckEpochMs(long value) {
        this.lastLauncherUpdateCheckEpochMs = value;
        settingsLoader.setString("lastLauncherUpdateCheckEpochMs", String.valueOf(value));
    }

    private static long parseLongSafe(String value) {
        try {
            return Long.parseLong(value);
        }
        catch (NumberFormatException e) {
            return 0L;
        }
    }

    /** Ключ выбранной темы интерфейса ("nimbus" / "flatlaf"). */
    public String getGuiTheme() {
        return guiTheme;
    }

    /** Лимит имени прибора при выводе во вкладку (v2-настройка {@code tabNameLimit}, по умолчанию 8). */
    @Getter
    private int tabNameLimit = org.example.core.utilites.DeviceNameShortener.DEFAULT_TAB_NAME_LIMIT;

    public void setTabNameLimit(int value) {
        int clamped = Math.max(N_6, Math.min(N_64, value));
        if (clamped != value) {
            log.warn("tabNameLimit " + value + " вне диапазона 6..64 — применено " + clamped);
        }
        this.tabNameLimit = clamped;
        settingsLoader.setInt("tabNameLimit", clamped);
    }

    public void setGuiTheme(String value) {
        if (value == null || value.isBlank()) {
            value = "nimbus";
        }
        this.guiTheme = value;
        settingsLoader.setString("guiTheme", value);
    }

    public String getGitflicToken() {
        return gitflicToken;
    }
    public void setGitflicToken(String value) {
        gitflicToken = value;
        settingsLoader.setString("gitflicToken", value);
    }

    public String getGithubToken() {
        return githubToken;
    }
    public void setGithubToken(String value) {
        githubToken = value;
        settingsLoader.setString("githubToken", value);
    }

    public String getGiteaToken() {
        return giteaToken;
    }
    public void setGiteaToken(String value) {
        giteaToken = value;
        settingsLoader.setString("giteaToken", value);
    }

    public String getGitflicRepo() {
        return gitflicRepo;
    }
    public void setGitflicRepo(String value) {
        gitflicRepo = value;
        settingsLoader.setString("gitflicRepo", value);
    }

    public String getGithubRepo() {
        return githubRepo;
    }
    public void setGithubRepo(String value) {
        githubRepo = value;
        settingsLoader.setString("githubRepo", value);
    }

    public String getGiteaRepo() {
        return giteaRepo;
    }
    public void setGiteaRepo(String value) {
        giteaRepo = value;
        settingsLoader.setString("giteaRepo", value);
    }

    public void setPortAcu10fd(int port) {
        this.portAcu10fd = port;
        properties.setProperty("portAcu10fd", String.valueOf(port));
        fileHandler.updateFileFromProperties(properties);
        log.debug("Обновлено значение порта для acu10fd : " + port);
    }

    public void setSpeedAcu10fd(int speed) {
        this.speedAcu10fd = speed;
        properties.setProperty("speedAcu10fd", String.valueOf(speed));
        fileHandler.updateFileFromProperties(properties);
        log.debug("Обновлено значение скорости для acu10fd : " + speed);
    }
    public void setFirstGasAcu10fd(int gas) {
        this.firstGasAcu10fd = gas;
        properties.setProperty("firstGasAcu10fd", String.valueOf(gas));
        fileHandler.updateFileFromProperties(properties);
        log.debug("Обновлено значение firstGasAcu10fd для acu10fd : " + gas);
    }

    public void setSecondGasAcu10fd(int gas) {
        this.secondGasAcu10fd = gas;
        properties.setProperty("secondGasAcu10fd", String.valueOf(gas));
        fileHandler.updateFileFromProperties(properties);
        log.debug("Обновлено значение secondGasAcu10fd для acu10fd : " + gas);
    }

    public void setFirstGasAcu10fdConcentration(double concentration) {
        this.firstGasAcu10fdConcentration = concentration;
        properties.setProperty("firstGasAcu10fdConcentration", String.valueOf(concentration));
        fileHandler.updateFileFromProperties(properties);
        log.debug("Обновлено значение firstGasAcu10fdConcentration для acu10fd : " + concentration);
    }

    public void setSecondGasAcu10fdConcentration(double concentration) {
        this.secondGasAcu10fdConcentration = concentration;
        properties.setProperty("secondGasAcu10fdConcentration", String.valueOf(concentration));
        fileHandler.updateFileFromProperties(properties);
        log.debug("Обновлено значение secondGasAcu10fdConcentration для acu10fd : " + concentration);
    }

    public ch.qos.logback.classic.Level getLogLevel() {
        return ch.qos.logback.classic.Level.toLevel(logLevel);
    }

    public boolean getNeedSyncSavingAnswer() {
        return needSyncSavingAnswer;
    }

    private void updateLogLevel(String newLevel) {
        ch.qos.logback.classic.Logger rootLogger =
            (ch.qos.logback.classic.Logger) org.slf4j.LoggerFactory.getLogger(
                org.slf4j.Logger.ROOT_LOGGER_NAME);
        rootLogger.setLevel(
            ch.qos.logback.classic.Level.toLevel(newLevel, ch.qos.logback.classic.Level.WARN));
    }

    private void updateLeftPanelStateCollectionClass() {
        if (leftPanelStateCollection == null) {
            log.error("Пересоздаю leftPanelStateCollection");
            leftPanelStateCollection = MainLeftPanelStateCollection.getInstance();
        }

        // Integer параметры
        Map<String, BiConsumer<Integer, Integer>> intSetters = Map.of(
                "baudRateCode", leftPanelStateCollection::setBaudRate,
                "stopBitsCode", leftPanelStateCollection::setStopBits,
                "dataBitsCode", leftPanelStateCollection::setDataBits,
                "parityBitCode", leftPanelStateCollection::setParityBits
        );

        // String параметры
        Map<String, BiConsumer<Integer, String>> stringSetters = Map.of(
                "command", leftPanelStateCollection::setCommandToSend,
                "prefix", leftPanelStateCollection::setPrefixToSend,
                "visibleName", leftPanelStateCollection::setVisibleName,
                "connectionType", (clientId, name) ->
                        leftPanelStateCollection.setConnectionType(clientId, ConnectionType.fromStoredName(name))
        );

        // Чтение параметров из настроек
        Map<String, Integer[]> intParams = loadIntegerParams(intSetters.keySet());
        Map<String, String[]> stringParams = loadStringParams(stringSetters.keySet());

        // Обработка параметров
        processParameters(intSetters, intParams);
        processParameters(stringSetters, stringParams);
        applyStoredProtocols();
        restoreStringEndian();
    }

    /** Терминатор строки хранится отдельно: -1/пусто = взять типовой у протокола. */
    private void restoreStringEndian() {
        if (tabNumber == null || leftPanelStateCollection == null) {
            return;
        }
        Integer[] codes = settingsLoader.getIntegerArray("stringEndian", -1, tabCounter);
        for (int i = 0; i < codes.length; i++) {
            if (codes[i] == null || codes[i] < 0) {
                continue;
            }
            int clientId = leftPanelStateCollection.findClientIdByTabNumber(tabNumber[i]);
            if (clientId != -1) {
                leftPanelStateCollection.setStringEndian(clientId, codes[i]);
            }
        }
    }

    /**
     * Протокол вкладки читается по имени ({@code protocol}).
     * {@code protocolCode} — только старые файлы, где имени нет.
     * Неизвестное имя не подменяется номером: после удаления протоколов номер указывает на другой прибор.
     */
    private void applyStoredProtocols() {
        if (tabNumber == null || leftPanelStateCollection == null) {
            return;
        }
        String[] names = splitStoredList(properties.getProperty("protocol"));
        String[] legacyCodes = splitStoredList(properties.getProperty("protocolCode"));
        int known = BuiltInProtocolFactory.size();
        for (int i = 0; i < tabNumber.length; i++) {
            int clientId = leftPanelStateCollection.findClientIdByTabNumber(tabNumber[i]);
            if (clientId == -1) {
                continue;
            }
            String name = i < names.length ? names[i] : "";
            int byName = BuiltInProtocolFactory.indexOfStoredName(name);
            if (byName >= 0) {
                leftPanelStateCollection.setProtocol(clientId, byName);
                continue;
            }
            if (name != null && !name.isBlank()) {
                log.warn("Сохранённый протокол '{}' не найден, вкладка tabNumber={}. "
                        + "Номер protocolCode не используется.", name, tabNumber[i]);
                continue;
            }
            if (i >= legacyCodes.length || legacyCodes[i] == null || legacyCodes[i].isBlank()) {
                continue;
            }
            try {
                int code = Integer.parseInt(legacyCodes[i].trim());
                if (code >= 0 && code < known) {
                    leftPanelStateCollection.setProtocol(clientId, code);
                }
                else {
                    log.warn("protocolCode {} вне списка протоколов, вкладка tabNumber={}", code, tabNumber[i]);
                }
            }
            catch (NumberFormatException e) {
                log.warn("protocolCode '{}' не число, вкладка tabNumber={}", legacyCodes[i], tabNumber[i]);
            }
        }
    }

    private static String[] splitStoredList(String raw) {
        if (raw == null || raw.isBlank()) {
            return new String[0];
        }
        return raw.split(", ");
    }

    private Map<String, Integer[]> loadIntegerParams(Set<String> keys) {
        Map<String, Integer[]> params = new LinkedHashMap<>();
        for (String key : keys) {
            params.put(key, settingsLoader.getIntegerArray(key, 0, tabCounter));
        }
        return params;
    }

    private Map<String, String[]> loadStringParams(Set<String> keys) {
        Map<String, String[]> params = new LinkedHashMap<>();
        for (String key : keys) {
            params.put(key, settingsLoader.getStringArray(key, "", tabCounter));
        }
        return params;
    }

    private <T> void processParameters(Map<String, BiConsumer<Integer, T>> setters, Map<String, T[]> params) {
        for (Map.Entry<String, BiConsumer<Integer, T>> entry : setters.entrySet()) {
            String paramName = entry.getKey();
            BiConsumer<Integer, T> setter = entry.getValue();
            T[] values = params.get(paramName);

            if (values != null) {
                for (int i = 0; i < values.length; i++) {
                    if (values[i] != null) {
                        // find* — без WARN: miss при загрузке файла нормален до первой пары
                        int clientId = leftPanelStateCollection.findClientIdByTabNumber(tabNumber[i]);

                        if (clientId == -1) {
                            clientId = leftPanelStateCollection.getNewRandomId();
                            MainLeftPanelState state = new MainLeftPanelState();
                            state.setClientId(clientId);
                            state.setTabNumber(tabNumber[i]);
                            // addPair сам пишет одну INFO «Создана связка…»
                            // (раньше: getClientId WARN + addPair→getClientId WARN = 2 ложных WARN на вкладку)
                            leftPanelStateCollection.addPairClientIdTabNumber(clientId, tabNumber[i]);
                            leftPanelStateCollection.addOrUpdateIdState(clientId, state);
                            log.info("MyProperties: вкладка из файла tabNumber={} → clientId={} (первое поле: {})",
                                    tabNumber[i], clientId, paramName);
                        }

                        setter.accept(clientId, values[i]);
                    }
                }
            }
        }
    }

    public void setLastLeftPanel(MainLeftPanelStateCollection leftPanStateInp) {
        if (leftPanStateInp == null) {
            throw new IllegalArgumentException("Переданный объект состояния левой панели не может быть null");
        }

        if (leftPanStateInp.isCollectionEmpty()) {
            throw new IllegalArgumentException("Переданный объект состояния левой панели "
                    + "должен содержать описание хотя бы одной вкладки");
        }

        this.leftPanelStateCollection = leftPanStateInp;

        // Собираем значения по вкладкам. В v2 они уйдут отдельными элементами,
        // поэтому запятая внутри command/prefix больше не разрежет список.
        String[] propertyKeys = {
            "clientId", "tabNumber", "protocol", "baudRate", "baudRateCode",
            "stopBits", "stopBitsCode", "dataBits", "dataBitsCode",
            "parityBit", "parityBitCode", "stringEndian",
            "command", "prefix", "visibleName", "connectionType"
        };
        Map<String, List<String>> propertyValues = new LinkedHashMap<>();
        for (String key : propertyKeys) {
            propertyValues.put(key, new ArrayList<>());
        }

        for (MainLeftPanelState state : leftPanStateInp.getIdTabStateAsList()) {
            propertyValues.get("clientId").add(String.valueOf(state.getClientId()));
            propertyValues.get("tabNumber").add(String.valueOf(state.getTabNumber()));
            propertyValues.get("protocol").add(BuiltInProtocolFactory.idAt(state.getProtocol()));

            propertyValues.get("baudRate").add(String.valueOf(BaudRatesList.getNameLikeArray(state.getBaudRate())));
            propertyValues.get("baudRateCode").add(String.valueOf(state.getBaudRate()));

            propertyValues.get("stopBits").add(String.valueOf(StopBitsList.getNameLikeArray(state.getStopBits())));
            propertyValues.get("stopBitsCode").add(String.valueOf(state.getStopBits()));

            propertyValues.get("dataBits").add(String.valueOf(DataBitsList.getNameLikeArray(state.getDataBits())));
            propertyValues.get("dataBitsCode").add(String.valueOf(state.getDataBits()));

            propertyValues.get("parityBit").add(String.valueOf(ParityList.getNameLikeArray(state.getParityBit())));
            propertyValues.get("parityBitCode").add(String.valueOf(state.getParityBit()));

            propertyValues.get("stringEndian").add(String.valueOf(state.getStringEndian()));

            propertyValues.get("command").add(String.valueOf(state.getCommand()));
            propertyValues.get("prefix").add(String.valueOf(state.getPrefix()));
            propertyValues.get("visibleName").add(String.valueOf(state.getVisibleName()));
            ConnectionType ct = state.getConnectionType() != null ? state.getConnectionType() : ConnectionType.COM;
            propertyValues.get("connectionType").add(ct.name());
        }

        // Плоская строка остаётся для legacy-совместимости и старых тестов;
        // точный список уходит в v2 через stageArray.
        propertyValues.forEach((key, values) -> {
            properties.setProperty(key, String.join(", ", values));
            fileHandler.stageArray(key, values);
        });
        // Номер протокола больше не источник правды: старый ключ убираем при следующей записи.
        properties.remove("protocolCode");

        fileHandler.updateFileFromProperties(properties);
        log.debug("Обновлено значение класса левой вкладки... ");
    }

    private String escapePropertyValue(String value) {
        return value.replace("\\", "\\\\")  //  \
                .replace("\n", "\\n")       //  перевод строки
                .replace("\r", "\\r")       //  возврат каретки
                .replace("\t", "\\t")       //  табуляцию
                .replace("=", "\\=")        //  =
                .replace(":", "\\:");       //  :
    }

    private void updatePairsState() {
        if (clientAssociationMarkers == null || clientAssociationID == null) {
            log.warn("Списки ассоциаций не загружены — связки вкладок не восстановлены");
            return;
        }
        if (answerStorage == null) {
            log.warn("AnswerStorage не задан — связки вкладок не восстановлены");
            return;
        }

        int count = Math.min(clientAssociationMarkers.length, clientAssociationID.length);
        if (clientAssociationMarkers.length != clientAssociationID.length) {
            // Исторические конфиги могли хранить массивы разной длины. Не теряем
            // валидные пары из общей части, обрабатываем только их.
            log.warn("Количество элементов в clientAssociationMarkers и clientAssociationID не совпадает. "
                    + "clientAssociationMarkers.length " + clientAssociationMarkers.length
                    + " clientAssociationID.length " + clientAssociationID.length
                    + ". Обрабатываю первые " + count);
        }

        // Регистрация связок в AnswerStorage
        for (int i = 0; i < count; i++) {
            String ident = clientAssociationMarkers[i];
            Integer clientId = clientAssociationID[i];

            if (ident == null || ident.isBlank()) {
                continue;
            }
            if (clientId == null || clientId < 0) {
                log.warn("Пропущен элемент с индексом " + i + ": идентификатор '" + ident +
                    "' имеет некорректный clientId.");
                continue;
            }

            answerStorage.registerDeviceTabPair(ident, clientId);
        }
    }

    public void setGuiLanguage(String code) {
        if (code == null || code.isEmpty()) {
            log.warn("в setGuiLanguage не передан параметр языка интерфейса");
            return;
        }
        this.guiLanguage = code;
        settingsLoader.setString("guiLanguage", code);
    }

}
