package org.example.services.properties;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Properties;

import org.example.core.ConnectionType;
import org.example.core.MainLeftPanelState;
import org.example.core.MainLeftPanelStateCollection;
import org.example.protocols.BuiltInProtocolFactory;
import org.example.transport.serial.DataBitsList;
import org.example.transport.serial.ParityList;
import org.example.transport.serial.StopBitsList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

/**
 * Тесты MyProperties: round-trip сохранения/загрузки вкладок левой панели и сеттеры настроек.
 * Реальный MyProperties не создать без файлового I/O (конструктор читает configAccess.properties
 * и делает System.exit при ошибке), поэтому инстанс создаётся как CALLS_REAL_METHODS-мок:
 * реальные методы исполняются, а fileHandler подменяется моком — файлы не трогаются.
 * Приватные поля и метод updateLeftPanelStateCollectionClass доступны через reflection.
 */
public class MyPropertiesTest {
    private static final long L_1234567890 = 1234567890L;
    private static final int N_1000 = 1000;
    private static final int N_200 = 200;
    private static final int N_2000 = 2000;
    private static final int N_3 = 3;
    private static final int N_4 = 4;
    private static final int N_5 = 5;
    private static final int N_50 = 50;
    private static final int N_500001 = 500001;
    private static final int N_500002 = 500002;
    private static final int N_8 = 8;
    private static final int N_9 = 9;

    private static final int CLIENT_ID = 500001;

    private MainLeftPanelStateCollection stateCollection;
    private MyPropertiesFileHandler fileHandler;
    private Properties properties;
    private MyProperties myProperties;

    @BeforeEach
    public void setUp() throws Exception {
        stateCollection = MainLeftPanelStateCollection.getInstance();
        stateCollection.clearCollection();

        fileHandler = mock(MyPropertiesFileHandler.class);
        when(fileHandler.getSettingFile()).thenReturn(new File("configAccess-test.properties"));
        properties = new Properties();

        myProperties = mock(MyProperties.class, Mockito.withSettings()
                .defaultAnswer(Mockito.CALLS_REAL_METHODS));
        setField(myProperties, "fileHandler", fileHandler);
        setField(myProperties, "properties", properties);
        setField(myProperties, "settingsLoader", new MyPropertiesSettingsLoader(fileHandler, properties));
        setField(myProperties, "leftPanelStateCollection", stateCollection);
    }

    @AfterEach
    public void tearDown() {
        stateCollection.clearCollection();
    }

    private static void setField(Object target, String name, Object value) throws Exception {
        Class<?> c = target.getClass();
        while (c != null) {
            try {
                Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                f.set(target, value);
                return;
            }
            catch (NoSuchFieldException e) {
                c = c.getSuperclass();
            }
        }
        throw new NoSuchFieldException(name);
    }

    private void invokeUpdateLeftPanel() throws Exception {
        Method m = MyProperties.class.getDeclaredMethod("updateLeftPanelStateCollectionClass");
        m.setAccessible(true);
        m.invoke(myProperties);
    }

    /** Регистрирует вкладку tabNumber с заданными настройками подключения. */
    private void addTab(int clientId, int tabNumber, int baudRateIndex, String command) {
        stateCollection.addPairClientIdTabNumber(clientId, tabNumber);
        MainLeftPanelState state = new MainLeftPanelState();
        state.setClientId(clientId);
        state.setTabNumber(tabNumber);
        stateCollection.addOrUpdateIdState(clientId, state);
        stateCollection.setBaudRate(clientId, baudRateIndex);
        stateCollection.setCommandToSend(clientId, command);
    }

    // ------------------------------------------------------------------
    // setLastLeftPanel: валидация
    // ------------------------------------------------------------------

    @Test
    @DisplayName("setLastLeftPanel: null и пустая коллекция — IllegalArgumentException, записи в файл нет")
    public void setLastLeftPanelRejectsEmptyInput() {
        assertThrows(IllegalArgumentException.class, () -> myProperties.setLastLeftPanel(null));

        MainLeftPanelStateCollection empty = MainLeftPanelStateCollection.getInstance();
        empty.clearCollection();
        assertThrows(IllegalArgumentException.class, () -> myProperties.setLastLeftPanel(empty));

        verify(fileHandler, never()).updateFileFromProperties(any());
    }

    // ------------------------------------------------------------------
    // setLastLeftPanel: запись одной вкладки
    // ------------------------------------------------------------------

    @Test
    @DisplayName("setLastLeftPanel: одна вкладка — коды и значения параметров в properties без хвостового разделителя")
    public void setLastLeftPanelWritesPropertiesForSingleTab() {
        addTab(CLIENT_ID, 0, N_8, "getTemp");
        stateCollection.setStopBits(CLIENT_ID, 1);
        stateCollection.setDataBits(CLIENT_ID, 1);
        stateCollection.setParityBits(CLIENT_ID, 2);
        stateCollection.setPrefixToSend(CLIENT_ID, "/");
        stateCollection.setDevName(CLIENT_ID, "ДМ-1");
        stateCollection.setProtocol(CLIENT_ID, 0);

        myProperties.setLastLeftPanel(stateCollection);

        assertEquals(String.valueOf(CLIENT_ID), properties.getProperty("clientId"));
        assertEquals("0", properties.getProperty("tabNumber"));
        assertEquals("8", properties.getProperty("baudRateCode"));
        assertEquals("9600", properties.getProperty("baudRate"));
        assertEquals("1", properties.getProperty("stopBitsCode"));
        assertEquals(String.valueOf(StopBitsList.getNameLikeArray(1)), properties.getProperty("stopBits"));
        assertEquals("1", properties.getProperty("dataBitsCode"));
        assertEquals(String.valueOf(DataBitsList.getNameLikeArray(1)), properties.getProperty("dataBits"));
        assertEquals("2", properties.getProperty("parityBitCode"));
        assertEquals(String.valueOf(ParityList.getNameLikeArray(2)), properties.getProperty("parityBit"));
        assertEquals(BuiltInProtocolFactory.idAt(0), properties.getProperty("protocol"));
        assertNull(properties.getProperty("protocolCode"));
        assertEquals("getTemp", properties.getProperty("command"));
        assertEquals("/", properties.getProperty("prefix"));
        assertEquals("ДМ-1", properties.getProperty("visibleName"));
        assertEquals("COM", properties.getProperty("connectionType"));
        // Разделитель ", " обрезается в конце — без висячей запятой
        assertFalse(properties.getProperty("clientId").endsWith(", "));
        // Файл настроек должен быть перезаписан
        verify(fileHandler).updateFileFromProperties(properties);
    }

    @Test
    @DisplayName("setLastLeftPanel: две вкладки — обе попадают в свойства, разделитель ', '")
    public void setLastLeftPanelWritesBothTabs() {
        addTab(N_500001, 0, N_8, "getTemp");
        addTab(N_500002, 1, N_9, "getPress");

        myProperties.setLastLeftPanel(stateCollection);

        // Порядок вкладок не гарантирован (ConcurrentHashMap) — сравниваем отсортированные массивы
        String[] ids = properties.getProperty("clientId").split(", ");
        Arrays.sort(ids);
        assertArrayEquals(new String[] {"500001", "500002"}, ids);

        String[] tabs = properties.getProperty("tabNumber").split(", ");
        Arrays.sort(tabs);
        assertArrayEquals(new String[] {"0", "1"}, tabs);

        String[] commands = properties.getProperty("command").split(", ");
        Arrays.sort(commands);
        assertArrayEquals(new String[] {"getPress", "getTemp"}, commands);

        String[] bauds = properties.getProperty("baudRateCode").split(", ");
        Arrays.sort(bauds);
        assertArrayEquals(new String[] {"8", "9"}, bauds);
    }

    /** Имитирует чтение tabNumber/tabCounter из файла при загрузке (как делает initializeProperties). */
    private void loadTabNumbersFromFile() throws Exception {
        String[] parts = properties.getProperty("tabNumber").split(", ");
        Integer[] loaded = new Integer[parts.length];
        for (int i = 0; i < parts.length; i++) {
            loaded[i] = Integer.parseInt(parts[i].trim());
        }
        setField(myProperties, "tabCounter", loaded.length);
        setField(myProperties, "tabNumber", loaded);
    }

    // ------------------------------------------------------------------
    // Round-trip: запись -> чтение в чистую коллекцию
    // ------------------------------------------------------------------

    @Test
    @DisplayName("Round-trip: сохранённая вкладка восстанавливается со всеми настройками "
            + "(clientId генерируется заново)")
    public void roundTripRestoresTabSettings() throws Exception {
        addTab(CLIENT_ID, 0, N_8, "getTemp");
        stateCollection.setStopBits(CLIENT_ID, 1);
        stateCollection.setDataBits(CLIENT_ID, 1);
        stateCollection.setParityBits(CLIENT_ID, 2);
        stateCollection.setPrefixToSend(CLIENT_ID, "/");
        stateCollection.setDevName(CLIENT_ID, "ДМ-1");
        myProperties.setLastLeftPanel(stateCollection);

        // Имитируем перезапуск: коллекция пуста, из файла прочитаны tabCounter и tabNumber
        stateCollection.clearCollection();
        loadTabNumbersFromFile();

        invokeUpdateLeftPanel();

        int clientId = stateCollection.getClientIdByTabNumber(0);
        assertNotEquals(-1, clientId);
        // clientId из properties не восстанавливается — генерируется заново (текущее поведение)
        assertNotEquals(CLIENT_ID, clientId);
        assertEquals(N_8, stateCollection.getBaudRate(clientId));
        // Из файла восстанавливаются только индексы (коды); числовые значения (9600)
        // не сохраняются и после загрузки равны 0 — их пересчитывает GUI (текущее поведение)
        assertEquals(0, stateCollection.getBaudRateValue(clientId));
        assertEquals(1, stateCollection.getStopBits(clientId));
        assertEquals(1, stateCollection.getDataBits(clientId));
        assertEquals(2, stateCollection.getParityBits(clientId));
        assertEquals(0, stateCollection.getProtocol(clientId));
        assertEquals("getTemp", stateCollection.getCommand(clientId));
        assertEquals("/", stateCollection.getPrefix(clientId));
        assertEquals("ДМ-1", stateCollection.getDevName(clientId));
        assertEquals(ConnectionType.COM, stateCollection.getConnectionType(clientId));
    }

    @Test
    @DisplayName("Round-trip: обе вкладки восстанавливаются, пары вкладка-команда не перемешиваются")
    public void roundTripRestoresBothTabs() throws Exception {
        addTab(N_500001, 0, N_8, "getTemp");
        addTab(N_500002, 1, N_9, "getPress");
        myProperties.setLastLeftPanel(stateCollection);

        stateCollection.clearCollection();
        loadTabNumbersFromFile();

        invokeUpdateLeftPanel();

        int c0 = stateCollection.getClientIdByTabNumber(0);
        int c1 = stateCollection.getClientIdByTabNumber(1);
        assertNotEquals(-1, c0);
        assertNotEquals(-1, c1);
        assertNotEquals(c0, c1);
        assertEquals("getTemp", stateCollection.getCommand(c0));
        assertEquals("getPress", stateCollection.getCommand(c1));
        assertEquals(N_9, stateCollection.getBaudRate(c1));
        // значение не восстанавливается из файла (только индекс) — см. roundTripRestoresTabSettings
        assertEquals(0, stateCollection.getBaudRateValue(c1));
    }

    @Test
    @DisplayName("Протокол хранится именем: устаревший protocolCode не перебивает имя")
    public void protocolRoundTripUsesNameNotStaleCode() throws Exception {
        int cubic = BuiltInProtocolFactory.indexOf("Sens_Cubic");
        int tt = BuiltInProtocolFactory.indexOf("TT5166");
        addTab(N_500001, 0, N_8, "getConc");
        addTab(N_500002, 1, N_9, "getTemp");
        stateCollection.setProtocol(N_500001, cubic);
        stateCollection.setProtocol(N_500002, tt);
        myProperties.setLastLeftPanel(stateCollection);

        assertEquals("Sens_Cubic, TT5166", properties.getProperty("protocol") == null
                ? null
                : sortedPair(properties.getProperty("protocol")));
        properties.setProperty("protocolCode", "0, 0");

        stateCollection.clearCollection();
        loadTabNumbersFromFile();
        invokeUpdateLeftPanel();

        int c0 = stateCollection.getClientIdByTabNumber(0);
        int c1 = stateCollection.getClientIdByTabNumber(1);
        assertEquals(cubic, stateCollection.getProtocol(c0));
        assertEquals(tt, stateCollection.getProtocol(c1));
    }

    @Test
    @DisplayName("Старый файл только с protocolCode читается по номеру")
    public void legacyProtocolCodeStillLoadsWhenNameMissing() throws Exception {
        addTab(CLIENT_ID, 0, N_8, "getTemp");
        stateCollection.setProtocol(CLIENT_ID, N_4);
        myProperties.setLastLeftPanel(stateCollection);
        properties.remove("protocol");
        properties.setProperty("protocolCode", "4");

        stateCollection.clearCollection();
        loadTabNumbersFromFile();
        invokeUpdateLeftPanel();

        int clientId = stateCollection.getClientIdByTabNumber(0);
        assertEquals(N_4, stateCollection.getProtocol(clientId));
    }

    @Test
    @DisplayName("Неизвестное имя протокола не подменяется устаревшим номером")
    public void unknownProtocolNameDoesNotFallBackToStaleCode() throws Exception {
        addTab(CLIENT_ID, 0, N_8, "getTemp");
        myProperties.setLastLeftPanel(stateCollection);
        properties.setProperty("protocol", "REMOVED_PROTO");
        properties.setProperty("protocolCode", "5");

        stateCollection.clearCollection();
        loadTabNumbersFromFile();
        invokeUpdateLeftPanel();

        int clientId = stateCollection.getClientIdByTabNumber(0);
        assertEquals(0, stateCollection.getProtocol(clientId));
    }

    /** Имена двух вкладок в порядке tabNumber 0, затем 1. Порядок записи карты не гарантирован. */
    private String sortedPair(String stored) {
        String[] parts = stored.split(", ");
        int t0 = -1;
        int t1 = -1;
        String[] tabs = properties.getProperty("tabNumber").split(", ");
        for (int i = 0; i < tabs.length; i++) {
            if ("0".equals(tabs[i])) {
                t0 = i;
            }
            if ("1".equals(tabs[i])) {
                t1 = i;
            }
        }
        return parts[t0] + ", " + parts[t1];
    }

    // ------------------------------------------------------------------
    // setPortForTab
    // ------------------------------------------------------------------

    @Test
    @DisplayName("setPortForTab: порт сохраняется, пустые ячейки заполняются 'notOpen'")
    public void setPortForTabStoresPortAndFillsGaps() {
        myProperties.setPortForTab("COM3", 0);

        assertArrayEquals(new String[] {"COM3", "notOpen"}, myProperties.getPorts());
        assertEquals("COM3, notOpen", properties.getProperty("ports"));
        verify(fileHandler).updateFileFromProperties(properties);
    }

    @Test
    @DisplayName("setPortForTab: null/пустое имя и недопустимый номер вкладки отклоняются")
    public void setPortForTabRejectsInvalidInput() {
        myProperties.setPortForTab("COM3", 0);

        myProperties.setPortForTab(null, 1);
        myProperties.setPortForTab("", 1);
        myProperties.setPortForTab("COM5", -1);
        myProperties.setPortForTab("COM5", N_2000);

        assertEquals("COM3, notOpen", properties.getProperty("ports"));
    }

    // ------------------------------------------------------------------
    // Сеттеры настроек, пишущие через settingsLoader
    // ------------------------------------------------------------------

    @Test
    @DisplayName("setGuiTheme: тема сохраняется, null/blank -> nimbus")
    public void setGuiThemeStoresValue() {
        myProperties.setGuiTheme("flatlaf");
        assertEquals("flatlaf", myProperties.getGuiTheme());
        assertEquals("flatlaf", properties.getProperty("guiTheme"));

        myProperties.setGuiTheme(null);
        assertEquals("nimbus", myProperties.getGuiTheme());
    }

    @Test
    @DisplayName("setLogLevel: уровень сохраняется в поле и в properties")
    public void setLogLevelStoresValue() {
        myProperties.setLogLevel(ch.qos.logback.classic.Level.DEBUG);

        assertEquals(ch.qos.logback.classic.Level.DEBUG, myProperties.getLogLevel());
        assertEquals("DEBUG", properties.getProperty("logLevel"));
    }

    @Test
    @DisplayName("setTabCounter: счётчик вкладок сохраняется")
    public void setTabCounterStoresValue() {
        myProperties.setTabCounter(N_3);

        assertEquals(N_3, myProperties.getTabCounter());
        assertEquals("3", properties.getProperty("tabCounter"));
    }

    @Test
    @DisplayName("setNeedSyncSavingAnswer: флаг сохраняется")
    public void setNeedSyncSavingAnswerStoresValue() {
        myProperties.setNeedSyncSavingAnswer(false);

        assertFalse(myProperties.getNeedSyncSavingAnswer());
        assertEquals("false", properties.getProperty("needSyncSavingAnswer"));
    }

    @Test
    @DisplayName("setSyncSavingAnswerTimerLimitMS: за границами 10..999999 значение не меняется")
    public void setSyncSavingAnswerTimerLimitRangeCheck() throws Exception {
        setField(myProperties, "syncSavingAnswerTimerLimitMS", N_1000);

        myProperties.setSyncSavingAnswerTimerLimitMS(N_5);
        assertEquals(N_1000, myProperties.getSyncSavingAnswerTimerLimitMS());

        myProperties.setSyncSavingAnswerTimerLimitMS(N_50);
        assertEquals(N_50, myProperties.getSyncSavingAnswerTimerLimitMS());

        myProperties.setSyncSavingAnswerTimerLimitMS("не число");
        assertEquals(N_50, myProperties.getSyncSavingAnswerTimerLimitMS());

        myProperties.setSyncSavingAnswerTimerLimitMS("200");
        assertEquals(N_200, myProperties.getSyncSavingAnswerTimerLimitMS());
    }

    @Test
    @DisplayName("setLastUpdateCheckEpochMs: отметка времени сохраняется")
    public void setLastUpdateCheckEpochMsStoresValue() {
        myProperties.setLastUpdateCheckEpochMs(L_1234567890);

        assertEquals(L_1234567890, myProperties.getLastUpdateCheckEpochMs());
        assertEquals("1234567890", properties.getProperty("lastUpdateCheckEpochMs"));
    }

    // ------------------------------------------------------------------
    // Разделитель ', ' — документируем известное ограничение (инвентаризация №1)
    // ------------------------------------------------------------------

    @Test
    @DisplayName("getStringArray: значение с ', ' режется не по вкладкам — известное ограничение разделителя")
    public void getStringArraySplitsOnCommaSpace() {
        properties.setProperty("command", "get, temp");

        String[] parsed = new MyPropertiesSettingsLoader(fileHandler, properties)
                .getStringArray("command", "", 1);

        // Команда, содержащая ", ", разбивается на два "значения" — кандидат на экранирование
        // (регресс #119: старое экранирование ломало чтение, поэтому просто убрано)
        assertArrayEquals(new String[] {"get", "temp"}, parsed);
    }
}
