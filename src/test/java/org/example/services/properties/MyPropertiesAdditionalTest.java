package org.example.services.properties;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Properties;
import java.util.concurrent.ConcurrentHashMap;

import org.example.core.MainLeftPanelStateCollection;
import org.example.services.pooling.answers.AnswerStorage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Дополнительные characterization-тесты MyProperties. Как и в MyPropertiesTest,
 * используется CALLS_REAL_METHODS-мок: реальные методы исполняются, но файловый
 * handler подменён, поэтому config/*.properties не читаются и не перезаписываются.
 */
class MyPropertiesAdditionalTest {
    private static final double D_12_5 = 12.5;
    private static final double D_13_5 = 13.5;
    private static final long L_123 = 123L;
    private static final long L_456 = 456L;
    private static final int N_10 = 10;
    private static final int N_1000 = 1000;
    private static final int N_100000 = 100000;
    private static final int N_20 = 20;
    private static final int N_20000 = 20000;
    private static final int N_2500 = 2500;
    private static final int N_3 = 3;
    private static final int N_30 = 30;
    private static final int N_40 = 40;
    private static final int N_500 = 500;
    private static final int N_7 = 7;
    private static final int N_8 = 8;
    private static final int N_9600 = 9600;
    private static final int N_99 = 99;

    private MainLeftPanelStateCollection stateCollection;
    private MyPropertiesFileHandler fileHandler;
    private AnswerStorage answerStorage;
    private Properties properties;
    private MyProperties myProperties;
    private ch.qos.logback.classic.Level previousRootLevel;

    @BeforeEach
    void setUp() throws Exception {
        ch.qos.logback.classic.Logger root =
                (ch.qos.logback.classic.Logger) LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME);
        previousRootLevel = root.getLevel();

        stateCollection = MainLeftPanelStateCollection.getInstance();
        stateCollection.clearCollection();

        fileHandler = mock(MyPropertiesFileHandler.class);
        when(fileHandler.getSettingFile()).thenReturn(new File("configAccess-test.properties"));
        properties = new Properties();
        when(fileHandler.loadPropertiesFromFile()).thenReturn(properties);
        answerStorage = mock(AnswerStorage.class);

        myProperties = mock(MyProperties.class, Mockito.withSettings()
                .defaultAnswer(Mockito.CALLS_REAL_METHODS));
        setField("fileHandler", fileHandler);
        setField("answerStorage", answerStorage);
        setField("leftPanelStateCollection", stateCollection);
        setField("properties", properties);
        setField("settingsLoader", new MyPropertiesSettingsLoader(fileHandler, properties));
    }

    @AfterEach
    void tearDown() {
        stateCollection.clearCollection();
        ((ch.qos.logback.classic.Logger) LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME))
                .setLevel(previousRootLevel);
    }

    private void setField(String name, Object value) throws Exception {
        Field field = MyProperties.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(myProperties, value);
    }

    private void initialize() throws Exception {
        invokePrivate("initializeProperties");
    }

    private void invokePrivate(String methodName) throws Exception {
        Method method = MyProperties.class.getDeclaredMethod(methodName);
        method.setAccessible(true);
        try {
            method.invoke(myProperties);
        }
        catch (InvocationTargetException e) {
            Throwable cause = e.getCause();
            if (cause instanceof RuntimeException) {
                throw (RuntimeException) cause;
            }
            throw new AssertionError(cause);
        }
    }

    @Test
    @DisplayName("initializeProperties: значения из файла и связки вкладок регистрируются без записи на диск")
    void initializePropertiesLoadsValuesAndPairs() throws Exception {
        properties.setProperty("tabCounter", "2");
        properties.setProperty("logLevel", "INFO");
        properties.setProperty("guiTheme", "flatlaf");
        properties.setProperty("needSyncSavingAnswer", "false");
        properties.setProperty("syncSavingAnswerTimerLimitMS", "2500");
        properties.setProperty("syncSavingAnswerWindowMS", "20000");
        properties.setProperty("usr", "alice");
        properties.setProperty("pwd", "secret");
        properties.setProperty("prt", "9090");
        properties.setProperty("url", "example.host");
        properties.setProperty("drv", "jdbc:test");
        properties.setProperty("vegaLogin", "vega-user");
        properties.setProperty("vegaPassword", "vega-pwd");
        properties.setProperty("vegaAddress", "ws://host:8002");
        properties.setProperty("updateSourceUrl", "http://mirror/releases");
        properties.setProperty("lastUpdateCheckEpochMs", "123");
        properties.setProperty("lastLauncherUpdateCheckEpochMs", "456");
        properties.setProperty("gitflicToken", "gf-token");
        properties.setProperty("githubToken", "gh-token");
        properties.setProperty("giteaToken", "gt-token");
        properties.setProperty("gitflicRepo", "gf-repo");
        properties.setProperty("githubRepo", "gh-repo");
        properties.setProperty("giteaRepo", "gt-repo");
        properties.setProperty("ports", "COM1, COM2");
        properties.setProperty("clientAssociationMarkers", "devA, devB");
        properties.setProperty("clientAssociationID", "0, 1");
        properties.setProperty("tabNumber", "0, 1");
        properties.setProperty("command", "ginf, gdta");
        properties.setProperty("prefix", "/, #");
        properties.setProperty("visibleName", "DEVICE-A, DEVICE-B");
        properties.setProperty("connectionType", "TCP, COM");
        properties.setProperty("protocolCode", "0, 1");
        properties.setProperty("baudRateCode", "8, 9");
        properties.setProperty("stopBitsCode", "1, 1");
        properties.setProperty("dataBitsCode", "1, 1");
        properties.setProperty("parityBitCode", "2, 2");
        properties.setProperty("csvLogState", "true");
        properties.setProperty("csvLogSeparator", "|");
        properties.setProperty("csvLogOutputASCII", "true");
        properties.setProperty("csvLogInputASCII", "true");
        properties.setProperty("csvLogInputParsed", "true");
        properties.setProperty("dbgLogState", "true");
        properties.setProperty("dbgLogSeparator", ",");
        properties.setProperty("dbgLogOutputASCII", "true");
        properties.setProperty("dbgLogOutputHEX", "true");
        properties.setProperty("dbgLogInputASCII", "true");
        properties.setProperty("dbgLogInputHEX", "true");
        properties.setProperty("dbgLogInputParsed", "true");
        properties.setProperty("hid.enabled", "false");
        properties.setProperty("showAllHidDevices", "true");
        properties.setProperty("portAcu10fd", "3");
        properties.setProperty("speedAcu10fd", "9600");
        properties.setProperty("firstGasAcu10fd", "7");
        properties.setProperty("secondGasAcu10fd", "8");
        properties.setProperty("firstGasAcu10fdConcentration", "12.5");
        properties.setProperty("secondGasAcu10fdConcentration", "13.5");

        initialize();

        assertEquals(ch.qos.logback.classic.Level.INFO, myProperties.getLogLevel());
        assertEquals("flatlaf", myProperties.getGuiTheme());
        assertEquals(false, myProperties.getNeedSyncSavingAnswer());
        assertEquals(N_2500, myProperties.getSyncSavingAnswerTimerLimitMS());
        assertEquals(N_20000, myProperties.getSyncSavingAnswerWindowMS());
        assertEquals("alice", myProperties.getUsr());
        assertEquals("secret", myProperties.getPwd());
        assertEquals("9090", myProperties.getPrt());
        assertEquals("example.host", myProperties.getUrl());
        assertEquals("jdbc:test", myProperties.getDrv());
        assertEquals("vega-user", myProperties.getVegaLogin());
        assertEquals("vega-pwd", myProperties.getVegaPassword());
        assertEquals("ws://host:8002", myProperties.getVegaAddress());
        assertEquals("http://mirror/releases", myProperties.getUpdateSourceUrl());
        assertEquals(L_123, myProperties.getLastUpdateCheckEpochMs());
        assertEquals(L_456, myProperties.getLastLauncherUpdateCheckEpochMs());
        assertEquals("gf-token", myProperties.getGitflicToken());
        assertEquals("gh-token", myProperties.getGithubToken());
        assertEquals("gt-token", myProperties.getGiteaToken());
        assertEquals("gf-repo", myProperties.getGitflicRepo());
        assertEquals("gh-repo", myProperties.getGithubRepo());
        assertEquals("gt-repo", myProperties.getGiteaRepo());
        assertArrayEquals(new String[] {"COM1", "COM2"}, myProperties.getPorts());
        assertEquals(N_3, myProperties.getPortAcu10fd());
        assertEquals(N_9600, myProperties.getSpeedAcu10fd());
        assertEquals(N_7, myProperties.getFirstGasAcu10fd());
        assertEquals(N_8, myProperties.getSecondGasAcu10fd());
        assertEquals(D_12_5, myProperties.getFirstGasAcu10fdConcentration());
        assertEquals(D_13_5, myProperties.getSecondGasAcu10fdConcentration());
        assertEquals(true, myProperties.isCsvLogState());
        assertEquals("|", myProperties.getCsvLogSeparator());
        assertEquals(true, myProperties.isCsvLogOutputASCII());
        assertEquals(true, myProperties.isCsvLogInputASCII());
        assertEquals(true, myProperties.isCsvLogInputParsed());
        assertEquals(true, myProperties.isDbgLogState());
        assertEquals(",", myProperties.getDbgLogSeparator());
        assertEquals(true, myProperties.isDbgLogOutputASCII());
        assertEquals(true, myProperties.isDbgLogOutputHEX());
        assertEquals(true, myProperties.isDbgLogInputASCII());
        assertEquals(true, myProperties.isDbgLogInputHEX());
        assertEquals(true, myProperties.isDbgLogInputParsed());
        assertEquals(false, myProperties.isHidEnabled());
        assertEquals(true, myProperties.isShowAllHidDevices());

        verify(fileHandler).loadPropertiesFromFile();
        verify(answerStorage).registerDeviceTabPair("devA", 0);
        verify(answerStorage).registerDeviceTabPair("devB", 1);
        assertNotEquals(-1, stateCollection.getClientIdByTabNumber(0));
        assertNotEquals(-1, stateCollection.getClientIdByTabNumber(1));
    }

    @Test
    @DisplayName("initializeProperties: tabCounter больше числа пар не теряет связки")
    void initializePropertiesPadsAssociationArrays() throws Exception {
        properties.setProperty("tabCounter", "5");
        properties.setProperty("tabNumber", "0, 1, 2, 3, 4");
        properties.setProperty("clientAssociationMarkers", "devA, devB");
        properties.setProperty("clientAssociationID", "10, 20");

        initialize();

        verify(answerStorage).registerDeviceTabPair("devA", N_10);
        verify(answerStorage).registerDeviceTabPair("devB", N_20);
        verifyNoMoreInteractions(answerStorage);
    }

    @Test
    @DisplayName("initializeProperties: повреждённая timestamp-строка молча превращается в 0")
    void initializePropertiesBadTimestamp() throws Exception {
        properties.setProperty("lastUpdateCheckEpochMs", "не число");
        properties.setProperty("lastLauncherUpdateCheckEpochMs", "не число");
        properties.setProperty("tabCounter", "-1");

        assertThrows(IllegalArgumentException.class, this::initialize);
        assertEquals(0L, myProperties.getLastUpdateCheckEpochMs());
        assertEquals(0L, myProperties.getLastLauncherUpdateCheckEpochMs());
    }

    @Test
    @DisplayName("setSyncSavingAnswerWindowMS: валидное значение пишется в window (баг №21/23 исправлен)")
    void syncSavingAnswerWindowWritesWrongField() throws Exception {
        setField("syncSavingAnswerTimerLimitMS", N_1000);
        setField("syncSavingAnswerWindowMS", N_100000);

        myProperties.setSyncSavingAnswerWindowMS(N_500);

        assertEquals(N_500, myProperties.getSyncSavingAnswerWindowMS());
        assertEquals(N_1000, myProperties.getSyncSavingAnswerTimerLimitMS());
        assertEquals("500", properties.getProperty("syncSavingAnswerWindowMS"));
    }

    @Test
    @DisplayName("setSyncSavingAnswerWindowMS: null/пусто/мусор и границы не меняют состояние")
    void syncSavingAnswerWindowRejectsInvalidInput() throws Exception {
        setField("syncSavingAnswerTimerLimitMS", N_1000);
        setField("syncSavingAnswerWindowMS", N_100000);

        myProperties.setSyncSavingAnswerWindowMS((String) null);
        myProperties.setSyncSavingAnswerWindowMS("");
        myProperties.setSyncSavingAnswerWindowMS("мусор");
        myProperties.setSyncSavingAnswerWindowMS(N_99);

        assertEquals(N_1000, myProperties.getSyncSavingAnswerTimerLimitMS());
        assertEquals(N_100000, myProperties.getSyncSavingAnswerWindowMS());
        assertEquals(null, properties.getProperty("syncSavingAnswerWindowMS"));
    }

    @Test
    @DisplayName("setCsv/Dbg/Hid-сеттеры: значения сохраняются, пустые разделители игнорируются")
    void loggingAndHidSetters() {
        myProperties.setCsvLogState(true);
        myProperties.setCsvLogOutputASCII(true);
        myProperties.setCsvLogInputASCII(true);
        myProperties.setCsvLogInputParsed(true);
        myProperties.setDbgLogState(true);
        myProperties.setDbgLogOutputASCII(true);
        myProperties.setDbgLogOutputHEX(true);
        myProperties.setDbgLogInputASCII(true);
        myProperties.setDbgLogInputHEX(true);
        myProperties.setDbgLogInputParsed(true);
        myProperties.setHidEnabled(false);
        myProperties.setShowAllHidDevices(true);

        myProperties.setCsvLogSeparator(null);
        myProperties.setCsvLogSeparator("");
        myProperties.setCsvLogSeparator("|");
        myProperties.setDbgLogSeparator(null);
        myProperties.setDbgLogSeparator("");
        myProperties.setDbgLogSeparator(",");

        assertEquals(true, myProperties.isCsvLogState());
        assertEquals(true, myProperties.isCsvLogOutputASCII());
        assertEquals(true, myProperties.isCsvLogInputASCII());
        assertEquals(true, myProperties.isCsvLogInputParsed());
        assertEquals(true, myProperties.isDbgLogState());
        assertEquals(true, myProperties.isDbgLogOutputASCII());
        assertEquals(true, myProperties.isDbgLogOutputHEX());
        assertEquals(true, myProperties.isDbgLogInputASCII());
        assertEquals(true, myProperties.isDbgLogInputHEX());
        assertEquals(true, myProperties.isDbgLogInputParsed());
        assertEquals(false, myProperties.isHidEnabled());
        assertEquals(true, myProperties.isShowAllHidDevices());
        assertEquals("|", myProperties.getCsvLogSeparator());
        assertEquals(",", myProperties.getDbgLogSeparator());
        assertEquals("|", properties.getProperty("csvLogSeparator"));
        assertEquals(",", properties.getProperty("dbgLogSeparator"));
    }

    @Test
    @DisplayName("vetga/update/token-сеттеры: null/пусто игнорируются, updateSourceUrl(null) → пустая строка")
    void connectionAndTokenSetters() {
        myProperties.setPrt(null);
        myProperties.setPrt("");
        myProperties.setPrt("9090");
        myProperties.setVegaAddress(null);
        myProperties.setVegaAddress("ws://host");
        myProperties.setVegaPassword(null);
        myProperties.setVegaPassword("pwd");
        myProperties.setVegaLogin(null);
        myProperties.setVegaLogin("login");
        myProperties.setUpdateSourceUrl(null);
        myProperties.setLastLauncherUpdateCheckEpochMs(L_456);
        myProperties.setGitflicToken("gf");
        myProperties.setGithubToken("gh");
        myProperties.setGiteaToken("gt");
        myProperties.setGitflicRepo("gfr");
        myProperties.setGithubRepo("ghr");
        myProperties.setGiteaRepo("gtr");

        assertEquals("9090", myProperties.getPrt());
        assertEquals("ws://host", myProperties.getVegaAddress());
        assertEquals("pwd", myProperties.getVegaPassword());
        assertEquals("login", myProperties.getVegaLogin());
        assertEquals("", myProperties.getUpdateSourceUrl());
        // setString игнорирует пустое значение — в properties ключ остаётся отсутствующим
        assertEquals(null, properties.getProperty("updateSourceUrl"));
        assertEquals(L_456, myProperties.getLastLauncherUpdateCheckEpochMs());
        assertEquals("gf", myProperties.getGitflicToken());
        assertEquals("gh", myProperties.getGithubToken());
        assertEquals("gt", myProperties.getGiteaToken());
        assertEquals("gfr", myProperties.getGitflicRepo());
        assertEquals("ghr", myProperties.getGithubRepo());
        assertEquals("gtr", myProperties.getGiteaRepo());
    }

    @Test
    @DisplayName("ACU10FD-сеттеры сохраняют значения в properties")
    void acuSetters() {
        myProperties.setPortAcu10fd(N_3);
        myProperties.setSpeedAcu10fd(N_9600);
        myProperties.setFirstGasAcu10fd(N_7);
        myProperties.setSecondGasAcu10fd(N_8);
        myProperties.setFirstGasAcu10fdConcentration(D_12_5);
        myProperties.setSecondGasAcu10fdConcentration(D_13_5);

        assertEquals(N_3, myProperties.getPortAcu10fd());
        assertEquals(N_9600, myProperties.getSpeedAcu10fd());
        assertEquals(N_7, myProperties.getFirstGasAcu10fd());
        assertEquals(N_8, myProperties.getSecondGasAcu10fd());
        assertEquals(D_12_5, myProperties.getFirstGasAcu10fdConcentration());
        assertEquals(D_13_5, myProperties.getSecondGasAcu10fdConcentration());
        assertEquals("3", properties.getProperty("portAcu10fd"));
        assertEquals("9600", properties.getProperty("speedAcu10fd"));
        assertEquals("7", properties.getProperty("firstGasAcu10fd"));
        assertEquals("8", properties.getProperty("secondGasAcu10fd"));
        assertEquals("12.5", properties.getProperty("firstGasAcu10fdConcentration"));
        assertEquals("13.5", properties.getProperty("secondGasAcu10fdConcentration"));
    }

    @Test
    @DisplayName("setIdentAndTabBounding: пары пишутся в ключи, которые читает initializeProperties")
    void setIdentAndTabBounding() {
        ConcurrentHashMap<Integer, String> pairs = new ConcurrentHashMap<>();
        pairs.put(N_7, "dev");

        myProperties.setIdentAndTabBounding(pairs);

        // idents → clientAssociationMarkers, clientId → clientAssociationID
        assertEquals("dev", properties.getProperty("clientAssociationMarkers"));
        assertEquals("7", properties.getProperty("clientAssociationID"));
        verify(fileHandler).stageArray("clientAssociationMarkers", java.util.List.of("dev"));
        verify(fileHandler).stageArray("clientAssociationID", java.util.List.of("7"));
        verify(fileHandler).updateFileFromProperties(properties);
    }

    @Test
    @DisplayName("setIdentAndTabBounding: сортирует по clientId и пропускает пустые идентификаторы")
    void setIdentAndTabBoundingSortsAndSkipsBlanks() {
        ConcurrentHashMap<Integer, String> pairs = new ConcurrentHashMap<>();
        pairs.put(N_30, "devC");
        pairs.put(N_10, "devA");
        pairs.put(N_20, "  ");
        pairs.put(N_40, "devD");

        myProperties.setIdentAndTabBounding(pairs);

        assertEquals("devA, devC, devD", properties.getProperty("clientAssociationMarkers"));
        assertEquals("10, 30, 40", properties.getProperty("clientAssociationID"));
    }

    @Test
    @DisplayName("setIdentAndTabBounding: пустая карта очищает оба массива")
    void setIdentAndTabBoundingEmpty() {
        properties.setProperty("clientAssociationMarkers", "old");
        properties.setProperty("clientAssociationID", "1");

        myProperties.setIdentAndTabBounding(new ConcurrentHashMap<>());

        assertEquals("", properties.getProperty("clientAssociationMarkers"));
        assertEquals("", properties.getProperty("clientAssociationID"));
        verify(fileHandler).stageArray("clientAssociationMarkers", java.util.List.of());
        verify(fileHandler).stageArray("clientAssociationID", java.util.List.of());
    }

    @Test
    @DisplayName("updatePairsState: при разной длине массивов регистрирует общую часть, не теряя пары")
    void updatePairsStateHandlesLengthMismatch() throws Exception {
        setField("clientAssociationMarkers", new String[] {"devA", "devB", "devC"});
        setField("clientAssociationID", new Integer[] {N_10, N_20});

        invokePrivate("updatePairsState");

        verify(answerStorage).registerDeviceTabPair("devA", N_10);
        verify(answerStorage).registerDeviceTabPair("devB", N_20);
        verifyNoMoreInteractions(answerStorage);
    }

    @Test
    @DisplayName("updatePairsState: пустые ident и некорректные clientId не регистрируются")
    void updatePairsStateSkipsInvalidEntries() throws Exception {
        setField("clientAssociationMarkers", new String[] {"devA", "", "   ", "devB"});
        setField("clientAssociationID", new Integer[] {N_10, N_20, N_30, -1});

        invokePrivate("updatePairsState");

        verify(answerStorage).registerDeviceTabPair("devA", N_10);
        verifyNoMoreInteractions(answerStorage);
    }

    @Test
    @DisplayName("escapePropertyValue: приватный (ныне не используемый) хелпер экранирует служебные символы")
    void escapePropertyValue() throws Exception {
        Method method = MyProperties.class.getDeclaredMethod("escapePropertyValue", String.class);
        method.setAccessible(true);

        assertEquals("a\\\\b\\nc\\rd\\te\\=f\\:g",
                method.invoke(myProperties, "a\\b\nc\rd\te=f:g"));
    }

    @Test
    @DisplayName("updateLeftPanelStateCollectionClass: null-коллекция пересоздаётся через синглтон")
    void updateLeftPanelRecreatesCollection() throws Exception {
        setField("leftPanelStateCollection", null);
        setField("tabCounter", 1);
        setField("tabNumber", new Integer[] {0});

        Method method = MyProperties.class.getDeclaredMethod("updateLeftPanelStateCollectionClass");
        method.setAccessible(true);
        method.invoke(myProperties);

        Field field = MyProperties.class.getDeclaredField("leftPanelStateCollection");
        field.setAccessible(true);
        assertSame(stateCollection, field.get(myProperties));
        assertNotEquals(-1, stateCollection.getClientIdByTabNumber(0));
    }
}
